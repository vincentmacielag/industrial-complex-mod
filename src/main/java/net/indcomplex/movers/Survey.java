/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.movers;

import net.indcomplex.armor.ChargingStationBlockEntity;
import net.indcomplex.automation.*;
import net.indcomplex.business.BizData;
import net.indcomplex.business.ShopCounterBE;
import net.indcomplex.cnc.DesktopCncBlockEntity;
import net.indcomplex.cnc.DisplayStandBlockEntity;
import net.indcomplex.computer.ShopComputerBE;
import net.indcomplex.licensing.LicData;
import net.indcomplex.machine.*;
import net.indcomplex.metals.SmelterBlockEntity;
import net.indcomplex.oil.RefineryBlockEntity;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.storage.StorageBE;
import net.indcomplex.storage.StorageBlock;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** What stands on a claim, what the movers take and what stays, with the reason. */
final class Survey {
    /** One thing: unit = how it travels, stay = why it cannot (null = it can). group: linked things are ticked together. */
    static final class Found {
        CompoundTag unit;
        String stay;
        int group;
        String key() { return unit.getString("key"); }
    }

    private Survey() {}

    // ---------------------------------------------------------------- claims
    static String claimRef(Claim c) { return c.kind.name() + ":" + c.id; }

    static Claim claim(MinecraftServer s, String ref) {
        int i = ref.indexOf(':');
        if (i < 0) return null;
        try { return PropertyData.get(s.overworld()).find(Claim.Kind.valueOf(ref.substring(0, i)), Integer.parseInt(ref.substring(i + 1))); }
        catch (IllegalArgumentException e) { return null; }
    }

    static String ownerKey(Claim c) { return c.company() ? "biz:" + c.biz : "p:" + c.owner; }

    /** The claim's owner; for company property only the company's Owner rank. Partners cannot. */
    static boolean may(MinecraftServer s, UUID who, Claim c) {
        if (c == null || c.owner == null) return false;
        if (!c.company()) return c.owner.equals(who);
        BizData.Biz b = BizData.get(s).biz.get(c.biz);
        return b != null && b.role(who) == BizData.OWNER;
    }

    static List<Claim> claimsOf(MinecraftServer s, UUID who) {
        PropertyData d = PropertyData.get(s.overworld());
        List<Claim> out = new ArrayList<>();
        for (Claim c : d.lots.values()) if (may(s, who, c)) out.add(c);
        for (Claim c : d.exts) if (may(s, who, c)) out.add(c);
        for (Claim c : d.deeds) if (may(s, who, c)) out.add(c);
        return out;
    }

    /** Why this claim cannot be moved from or into right now, or null. */
    static String notReady(Claim c) {
        if (c.kind == Claim.Kind.LOT && !c.built) return "the building is not finished";
        return null;
    }

    static int floor(MinecraftServer s, Claim c) {
        if (c.kind == Claim.Kind.LOT) return PropertyData.get(s.overworld()).groundY + 1;
        return c.kind == Claim.Kind.EXT ? measured(s.overworld(), c) : Integer.MIN_VALUE;
    }

    /** The height people walk on: the level with the most open floor, floor under a roof counting four times. The lowest wins a tie. */
    private static int measured(ServerLevel lv, Claim c) {
        int best = c.y0 + 1, most = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = c.y0; y <= Math.min(c.y1 - 1, c.y0 + 14); y++) {
            int n = 0;
            for (int x = c.x0; x <= c.x1; x++)
                for (int z = c.z0; z <= c.z1; z++) {
                    if (!lv.isLoaded(p.set(x, y, z))) continue;
                    BlockState at = lv.getBlockState(p);
                    if (!at.isAir() && !at.hasBlockEntity()) continue;
                    boolean roof = !lv.canSeeSky(p.set(x, y + 1, z));
                    p.set(x, y - 1, z);
                    BlockState under = lv.getBlockState(p);
                    if (!under.hasBlockEntity() && under.isFaceSturdy(lv, p, net.minecraft.core.Direction.UP)) n += roof ? 4 : 1;
                }
            if (n > most) { most = n; best = y; }
        }
        return best;
    }

    static boolean inside(Claim c, BlockPos p) {
        if (p.getX() < c.x0 || p.getX() > c.x1 || p.getZ() < c.z0 || p.getZ() > c.z1) return false;
        return c.kind != Claim.Kind.EXT || p.getY() >= c.y0 && p.getY() <= c.y1;
    }

    static boolean ready(ServerLevel lv, Claim c) {
        if (!net.indcomplex.core.ChunkGate.ready(lv, c.x0 - 16, c.z0 - 16, c.x1 + 16, c.z1 + 16)) return false;
        for (int x = (c.x0 - 16) >> 4; x <= (c.x1 + 16) >> 4; x++)
            for (int z = (c.z0 - 16) >> 4; z <= (c.z1 + 16) >> 4; z++)
                if (!lv.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
        return true;
    }

    // ---------------------------------------------------------------- the survey
    static List<Found> scan(MinecraftServer s, Claim c, UUID hirer) {
        ServerLevel lv = s.overworld();
        List<Found> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        List<BlockPos> bes = new ArrayList<>();
        for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++)
            for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++)
                for (BlockPos p : lv.getChunk(cx, cz).getBlockEntitiesPos()) if (inside(c, p)) bes.add(p);
        bes.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
        for (BlockPos p : bes) {
            if (seen.contains(p)) continue;
            BlockEntity be = lv.getBlockEntity(p);
            if (be == null || be instanceof MachinePartBlockEntity) continue;
            Found f = block(s, lv, c, hirer, p, be, seen);
            if (f != null) out.add(f);
        }
        entities(s, lv, c, hirer, out);
        group(out);
        return out;
    }

    private static boolean member(MinecraftServer s, Claim c, UUID hirer, UUID who) {
        if (who == null || who.equals(hirer)) return true;
        if (!c.company()) return false;
        BizData.Biz b = BizData.get(s).biz.get(c.biz);
        return b != null && b.role(who) >= 0;
    }

    private static boolean handled(BlockEntity be) {
        return be instanceof ProductionMachineBlockEntity || be instanceof SmelterBlockEntity || be instanceof RefineryBlockEntity || be instanceof GeneratorBE
                || be instanceof StorageBE || be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity || be instanceof PartBinBE
                || be instanceof RobotArmBE || be instanceof ConveyorBE || be instanceof ChargingStationBlockEntity || be instanceof DockBE
                || be instanceof DronePadBE || be instanceof ShopCounterBE || be instanceof ShopComputerBE || be instanceof DisplayStandBlockEntity
                || be instanceof DesktopCncBlockEntity || be instanceof net.indcomplex.ship.ShipCrateBE;
    }

    private static Found block(MinecraftServer s, ServerLevel lv, Claim c, UUID hirer, BlockPos at, BlockEntity be, Set<BlockPos> seen) {
        if (net.indcomplex.npclaunch.Company.owned(be.getBlockState())) return null;   // an NPC company's: never moved
        boolean known = handled(be);
        // other things with block entities are the building (signs, lights, boards): say nothing about them
        if (!known && !(be instanceof MultiblockBlockEntity) && !(be instanceof Container) && !(be instanceof net.indcomplex.storage.ExportDockBE)) return null;
        BlockState st = be.getBlockState();
        BlockPos origin = at;
        List<BlockPos> cells = new ArrayList<>();
        cells.add(at);
        Direction facing = st.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? st.getValue(BlockStateProperties.HORIZONTAL_FACING) : null;
        if (be instanceof MultiblockBlockEntity m) {
            for (BlockPos q : Multiblock.cells(at, m.facing(), m.machineType()))
                if (!q.equals(at) && lv.getBlockEntity(q) instanceof MachinePartBlockEntity part && at.equals(part.controller())) cells.add(q);
        } else if (be instanceof StorageBE && st.getBlock() instanceof StorageBlock sb) {
            for (int k = 1; k < sb.cells(); k++) {
                BlockPos q = sb.cell(at, st.getValue(StorageBlock.FACING), k);
                if (lv.getBlockState(q).is(sb)) cells.add(q);
            }
        } else if (be instanceof ChestBlockEntity && st.getBlock() instanceof ChestBlock && st.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos q = at.relative(ChestBlock.getConnectedDirection(st));
            if (lv.getBlockState(q).is(st.getBlock())) cells.add(q);
        }
        if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            BlockPos q = st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? at.above() : at.below();
            if (lv.getBlockState(q).is(st.getBlock())) cells.add(q);
        }
        seen.addAll(cells);

        Found f = new Found();
        CompoundTag u = f.unit = new CompoundTag();
        u.putString("key", "b" + origin.asLong());
        u.putString("kind", "block");
        u.putString("label", st.getBlock().getName().getString());
        u.putString("type", be instanceof MultiblockBlockEntity ? "machine" : be instanceof Container || be instanceof ShopCounterBE ? "storage" : "other");
        u.putInt("facing", facing == null ? -1 : facing.get2DDataValue());
        u.putLong("pos", origin.asLong());

        if (!known) f.stay = be instanceof MultiblockBlockEntity ? "built for this site" : "movers don't handle this yet";
        for (BlockPos q : cells) {
            if (f.stay != null) break;
            if (!inside(c, q)) f.stay = "sticks out of your property";
            else if (mounted(lv, q, cells)) f.stay = "something is mounted on it";
            else if (lv.getBlockEntity(q) instanceof RandomizableContainer r && r.getLootTable() != null) f.stay = "locked, never opened";
        }

        ListTag cl = new ListTag();
        int items = 0;
        for (BlockPos q : cells) {
            CompoundTag cell = new CompoundTag();
            cell.putLong("p", q.asLong());
            BlockState qs = lv.getBlockState(q);
            cell.put("state", net.minecraft.nbt.NbtUtils.writeBlockState(qs));
            BlockEntity qb = lv.getBlockEntity(q);
            if (qb instanceof MachinePartBlockEntity) cell.putBoolean("part", true);
            if (qb != null) {
                CompoundTag n = qb.saveWithFullMetadata(lv.registryAccess());
                if (qb instanceof ProductionMachineBlockEntity) n.putLong("savedAt", 0);   // the time on the truck is not catch-up time
                cell.put("be", n);
            }
            cl.add(cell);
            if (qb instanceof Container box) for (int i = 0; i < box.getContainerSize(); i++) items += box.getItem(i).getCount();
            if (qb instanceof ProductionMachineBlockEntity m) for (int i = 0; i < m.inv.getSlots(); i++) items += m.inv.getStackInSlot(i).getCount();
        }
        u.put("cells", cl);
        u.putInt("items", items);

        // whose it is
        String dim = lv.dimension().location().toString();
        ShopRegistry.Rec rec = ShopRegistry.get(s).recs.get(dim + "|" + origin.asLong());
        UUID placedBy = be instanceof ShopCounterBE k ? k.owner : be instanceof DronePadBE d ? d.owner : be instanceof ShopComputerBE pc ? pc.owner : be instanceof net.indcomplex.ship.ShipCrateBE sc ? sc.owner
                : rec != null ? rec.owner : null;
        if (f.stay == null && !member(s, c, hirer, placedBy)) f.stay = "belongs to someone else";
        if (rec != null) {
            CompoundTag r = new CompoundTag();
            r.putString("dim", rec.dim);
            if (rec.owner != null) r.putUUID("owner", rec.owner);
            r.putLong("seen", rec.seen);
            r.putBoolean("paused", rec.paused);
            r.put("snap", rec.snap.copy());
            ListTag q = new ListTag();
            for (String j : rec.queue) q.add(StringTag.valueOf(j));
            r.put("queue", q);
            u.put("shop", r);
        }
        UUID lic = LicData.get(s).holders.get(licKey(lv, origin));
        if (lic != null) u.putUUID("lic", lic);
        if (be instanceof DronePadBE d && d.owner != null) u.putUUID("pad", d.owner);
        if (f.stay == null && be instanceof DronePadBE d && d.inbound > 0) f.stay = "a delivery is on its way to it";
        if (f.stay == null && be instanceof net.indcomplex.ship.ShipCrateBE)
            for (var sh : net.indcomplex.ship.ShipData.get(s).list)
                if (sh.dest == origin.asLong() && sh.stage != net.indcomplex.ship.ShipData.ARRIVED) f.stay = "a delivery is on its way to it";
        if (f.stay == null && net.indcomplex.managerbuy.SupplyData.awaits(s, origin)) f.stay = "supplies are on their way to it";
        return f;
    }

    static String licKey(ServerLevel lv, BlockPos p) { return lv.dimension().location() + "|" + p.getX() + "," + p.getY() + "," + p.getZ(); }

    private static boolean mounted(ServerLevel lv, BlockPos p, List<BlockPos> own) {
        for (Direction d : Direction.values()) {
            BlockPos q = p.relative(d);
            if (own.contains(q)) continue;
            Block b = lv.getBlockState(q).getBlock();
            if (b instanceof FaceAttachedHorizontalDirectionalBlock || b instanceof BaseTorchBlock || b instanceof SignBlock
                    || b instanceof AbstractBannerBlock || b instanceof LadderBlock || d == Direction.UP && (b instanceof CarpetBlock || b instanceof FallingBlock))
                return true;
        }
        return !lv.getEntitiesOfClass(HangingEntity.class, new AABB(p).inflate(0.1)).isEmpty();
    }

    // ---------------------------------------------------------------- robots and workers
    private static void entities(MinecraftServer s, ServerLevel lv, Claim c, UUID hirer, List<Found> out) {
        AABB box = new AABB(c.x0, lv.getMinBuildHeight(), c.z0, c.x1 + 1, lv.getMaxBuildHeight(), c.z1 + 1);
        for (Entity e : lv.getEntities((Entity) null, box, e -> e.isAlive() && (e instanceof AutomatonEntity || e instanceof IndustrialNpc w && w.isHired()))) {
            if (!inside(c, e.blockPosition())) continue;
            UUID owner = e instanceof AutomatonEntity a ? a.owner : ((IndustrialNpc) e).owner();
            Found f = new Found();
            CompoundTag u = f.unit = new CompoundTag();
            u.putString("key", "e" + e.getUUID());
            u.putString("kind", "entity");
            u.putString("type", "crew");
            u.putString("label", e.getName().getString());
            u.putUUID("id", e.getUUID());
            u.putLong("pos", e.blockPosition().asLong());
            CompoundTag n = new CompoundTag();
            e.saveAsPassenger(n);
            u.put("nbt", n);
            u.putInt("items", 0);
            if (!member(s, c, hirer, owner)) f.stay = "belongs to someone else";
            else if (e instanceof IndustrialNpc w && !Set.of("machinist", "loader", "hauler", "salesperson").contains(w.role())) f.stay = "works for this site";
            else if (e.isPassenger() || e.isVehicle()) f.stay = "is riding something";
            out.add(f);
        }
        // a worker or robot that is somewhere else and works at a machine here: the machine stays, or it would quit
        for (Entity e : lv.getAllEntities()) {
            if (!(e instanceof IndustrialNpc w) || !w.isHired() || w.machinePos() == null || inside(c, w.blockPosition()) || !inside(c, w.machinePos())) continue;
            for (Found f : out) if (f.unit.getLong("pos") == w.machinePos().asLong() && f.stay == null) f.stay = w.npcName() + " works here and is away";
        }
    }

    /** Positions of other things this unit points at. */
    static List<BlockPos> refs(CompoundTag u) {
        List<BlockPos> r = new ArrayList<>();
        if (u.getString("kind").equals("entity")) {
            CompoundTag n = u.getCompound("nbt");
            for (String k : new String[]{"a", "b", "dock", "autoAt", "Machine", "Src", "Dst", "From"}) if (n.contains(k)) r.add(BlockPos.of(n.getLong(k)));
            for (var t : n.getList("machines", 4)) r.add(BlockPos.of(((net.minecraft.nbt.LongTag) t).getAsLong()));
        } else {
            for (var t : u.getList("cells", 10)) {
                CompoundTag n = ((CompoundTag) t).getCompound("be");
                for (String k : new String[]{"src", "tgt"}) if (n.contains(k)) r.add(BlockPos.of(n.getLong(k)));
            }
        }
        return r;
    }

    static Set<BlockPos> cellsOf(CompoundTag u) {
        Set<BlockPos> r = new HashSet<>();
        for (var t : u.getList("cells", 10)) r.add(BlockPos.of(((CompoundTag) t).getLong("p")));
        return r;
    }

    private static void group(List<Found> all) {
        Map<BlockPos, Integer> at = new HashMap<>();
        for (int i = 0; i < all.size(); i++) { all.get(i).group = i; for (BlockPos p : cellsOf(all.get(i).unit)) at.put(p, i); }
        for (boolean again = true; again; ) {
            again = false;
            for (Found f : all) for (BlockPos p : refs(f.unit)) {
                Integer j = at.get(p);
                if (j == null) continue;
                Found o = all.get(j);
                if (o.group == f.group) continue;
                int low = Math.min(o.group, f.group), high = Math.max(o.group, f.group);
                for (Found x : all) if (x.group == high) x.group = low;
                again = true;
            }
        }
        for (Found f : all) if (f.stay != null && f.unit.getString("kind").equals("entity"))
            for (BlockPos p : refs(f.unit)) { Integer j = at.get(p); if (j != null && all.get(j).stay == null) all.get(j).stay = f.unit.getString("label") + " (stays) works on it"; }
    }

    // ---------------------------------------------------------------- price and time
    static long[] price(List<CompoundTag> units, double distance) {
        int m = 0, st = 0, crew = 0;
        for (CompoundTag u : units) switch (u.getString("type")) { case "machine" -> m++; case "crew" -> crew++; default -> st++; }
        int loads = Math.max(1, (int) Math.ceil((3 * m + st + crew) / 20.0));
        long fee = Math.round(500 + 150 * m + 40 * st + 60 * crew + loads * distance * 0.25);
        fee = Math.round(Math.max(750, Math.min(20000, fee)) / 50.0) * 50;
        long secs = Math.max(60, Math.min(300, Math.round(30 + 20 * loads + distance / 25)));
        return new long[]{fee, secs};
    }
}
