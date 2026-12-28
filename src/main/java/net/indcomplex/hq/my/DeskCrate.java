/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Slot;
import net.indcomplex.chips.FabRole.Plant;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Action;
import net.indcomplex.campus.Account;
import net.indcomplex.hq.my.DeskData.Desk;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Sites;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.turnkey.Placed;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.install.Rooms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** 040 leadfix: a facility's own Shipping Crate: which one it is, and the button that sets one up beside the machines. */
final class DeskCrate {
    private DeskCrate() {}

    private static final String ID = "indcomplex:ship_crate";
    private static final int REACH = 9;

    static long price() { return Prices.base(ID); }

    /** Safely parses a desk's plant name, or null when untyped (single-plant plot). */
    static Plant plantOf(Desk d) {
        if (d == null || d.plant == null || d.plant.isEmpty()) return null;
        try { return Plant.valueOf(d.plant); } catch (IllegalArgumentException e) { return null; }
    }

    /** Collects every Plant with machines inside the desk box, mapped to their machine positions. */
    static Map<Plant, List<BlockPos>> plantMachines(MinecraftServer s, int[] box) {
        Map<Plant, List<BlockPos>> byPlant = new EnumMap<>(Plant.class);
        if (box == null || box.length != 4 || box[2] < box[0] || box[3] < box[1]) return byPlant;
        for (Plant pl : Plant.values()) {
            List<ShopRegistry.Rec> recs = net.indcomplex.chips.FabCrew.machines(s, pl, box[0], box[1], box[2], box[3]);
            if (recs.isEmpty()) continue;
            List<BlockPos> pos = new ArrayList<>(recs.size());
            for (ShopRegistry.Rec r : recs) pos.add(r.pos);
            byPlant.put(pl, pos);
        }
        return byPlant;
    }

    /** Returns which plant in {@code byPlant} has the machine closest to {@code cratePos}, or null if empty. */
    static Plant closestPlant(BlockPos cratePos, Map<Plant, List<BlockPos>> byPlant) {
        Plant best = null;
        double bestDist = Double.MAX_VALUE;
        for (var e : byPlant.entrySet()) {
            for (BlockPos m : e.getValue()) {
                double d2 = m.distSqr(cratePos);
                if (d2 < bestDist) {
                    bestDist = d2;
                    best = e.getKey();
                }
            }
        }
        return best;
    }

    /**
     * True when this crate belongs to {@code plant} on a multi-plant mega-deed.
     * Single-plant plots (plant == null or fewer than 2 plants with machines in box) return true (100% unchanged).
     */
    static boolean belongsToPlant(BlockPos cratePos, Plant plant, Map<Plant, List<BlockPos>> byPlant) {
        if (plant == null || byPlant.size() < 2) return true;
        List<BlockPos> mine = byPlant.get(plant);
        if (mine == null || mine.isEmpty()) return false;
        return closestPlant(cratePos, byPlant) == plant;
    }

    /** The facility's crate this player's goods can go into, in reach of one of its machines; only = this one or none (-1 = the nearest). One that is not loaded is taken only by that name. */
    static BlockPos near(MinecraftServer s, Desk d, UUID who, long only) {
        return near(s, d, who, only, null);
    }

    /** Plant-aware crate lookup: measures distance to this plant's machines (falling back to all machines only on single-plant plots) and never hijacks another plant's crate on multi-plant claims. */
    static BlockPos near(MinecraftServer s, Desk d, UUID who, long only, Plant plant) {
        if (d.crates.isEmpty()) return null;
        ServerLevel ow = s.overworld();
        Claim home = PlantDesk.home(s, d);
        if (home == null) return null;
        if (plant == null) plant = plantOf(d);
        Map<Plant, List<BlockPos>> byPlant = plant != null ? plantMachines(s, d.box) : Map.of();
        boolean multiPlant = plant != null && byPlant.size() >= 2;
        List<ShopRegistry.Rec> targets = new ArrayList<>();
        if (plant != null && d.box != null && d.box.length == 4) {
            targets.addAll(net.indcomplex.chips.FabCrew.machines(s, plant, d.box[0], d.box[1], d.box[2], d.box[3]));
        }
        if (targets.isEmpty() && !multiPlant && d.box != null && d.box.length == 4) {
            for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) {
                if ("minecraft:overworld".equals(r.dim) && r.pos.getX() >= d.box[0] && r.pos.getZ() >= d.box[1]
                        && r.pos.getX() <= d.box[2] && r.pos.getZ() <= d.box[3]) targets.add(r);
            }
        }
        BlockPos best = null;
        boolean bestRoom = false;
        double far = Double.MAX_VALUE;
        for (long k : d.crates.keySet()) {
            if (only != -1 && k != only) continue;
            BlockPos at = BlockPos.of(k);
            if (multiPlant && only == -1 && !belongsToPlant(at, plant, byPlant)) continue;
            boolean loaded = ChunkGate.has(ow, at);
            if (!loaded && only == -1) continue;
            boolean room = true;
            if (loaded) {
                if (!(ow.getBlockEntity(at) instanceof ShipCrateBE c && PlantDesk.ours(s, c, home) && net.indcomplex.business.Business.canUse(who, c.owner))) continue;
                room = hasRoom(c);
            }
            for (ShopRegistry.Rec r : targets) {
                if (!reaches(ow, at, r.pos)) continue;
                double far2 = r.pos.distSqr(at);
                if (best == null || (room && !bestRoom) || (room == bestRoom && far2 < far)) {
                    far = far2;
                    best = at;
                    bestRoom = room;
                }
            }
        }
        return best;
    }

    private static boolean hasRoom(ShipCrateBE c) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            var st = c.getItem(i);
            if (st.isEmpty() || st.getCount() < st.getMaxStackSize()) return true;
        }
        return false;
    }

    /** As the planner counts storage: anywhere on the machine's own plot, else within its range. */
    private static boolean reaches(ServerLevel lv, BlockPos crate, BlockPos machine) {
        if (crate.closerThan(machine, OrderManager.RANGE)) return true;
        Claim c = PropertyData.get(lv).claimAt(machine.getX(), machine.getZ());
        return c != null && c == PropertyData.get(lv).claimAt(crate.getX(), crate.getZ());
    }

    static Action button(Places.Place q, Desk d, MinecraftServer s) {
        long cost = price();
        String payer = Payer.name(s, q.account);
        CompoundTag a = new CompoundTag();
        a.putLong("shown", cost);
        a.putString("ask", "Set up a Shipping Crate beside the machines for " + Money.fmt(cost) + "? Paid from " + payer + ".");
        return new Action("desk:crate", "Set up a crate here, " + Money.fmt(cost) + " - " + payer, a, true);
    }

    /** "" = one crate stands and is paid, else why not; then nothing was placed and nothing paid. Rights to the desk were checked before. */
    static String put(ServerPlayer p, Places.Place q, Desk d, long shown) {
        MinecraftServer s = p.server;
        ServerLevel ow = s.overworld();
        Claim home = PlantDesk.home(s, d);
        long cost = price();
        if (home == null || !home.isMember(p.getUUID())) return "This land is not yours any more.";
        if (cost <= 0) return "Shipping Crates are not sold on this server.";
        if (cost > shown) return "The price changed. Look at the page again.";
        PlantDesk.scan(s, d);
        List<ShopRegistry.Rec> macs = machines(p, q);
        for (long k : d.crates.keySet()) for (ShopRegistry.Rec r : macs) {
            boolean close = q.plant != null ? BlockPos.of(k).closerThan(r.pos, OrderManager.RANGE) : reaches(ow, BlockPos.of(k), r.pos);
            if (close) return "A Shipping Crate already stands by the machines, at " + BlockPos.of(k).getX() + ", " + BlockPos.of(k).getZ() + ".";
        }
        if (macs.isEmpty()) return "No machine of yours stands here yet. Set up a machine first.";
        List<MultiblockBlockEntity> at = new ArrayList<>();
        for (ShopRegistry.Rec r : macs) if (ChunkGate.has(ow, r.pos) && ow.getBlockEntity(r.pos) instanceof MultiblockBlockEntity m) at.add(m);
        if (at.isEmpty()) return "Nobody is near the machines. Go there and press again.";
        if (!Payer.within(p, cost)) return "That is more than you may spend for the company.";
        if (Hooks.balance.balance(p) < cost) return "Not enough money: a Shipping Crate costs " + Money.fmt(cost) + ".";
        BlockPos to = spot(ow, home, at);
        if (to == null) return "No free ground beside the machines on this land. Clear a spot with room to stand next to it, then press again.";
        ow.setBlock(to, Ship.CRATE.get().defaultBlockState(), 3);
        if (!(ow.getBlockEntity(to) instanceof ShipCrateBE c)) {
            if (ow.getBlockState(to).is(Ship.CRATE.get())) ow.setBlock(to, Blocks.AIR.defaultBlockState(), 3);
            return "The crate could not be set up there. Nothing was paid.";
        }
        if (Account.charge(p, cost, "Shipping Crate at " + to.getX() + ", " + to.getZ()) == null) {
            ow.setBlock(to, Blocks.AIR.defaultBlockState(), 3);
            return "The account could not pay " + Money.fmt(cost) + ". No crate was set up.";
        }
        c.owner = home.company() ? p.getUUID() : home.owner;
        c.ownerName = home.company() || home.owner.equals(p.getUUID()) ? p.getGameProfile().getName() : home.ownerName;
        c.setChanged();
        Sites.put(ow, to, c.owner);
        return "";
    }

    private static List<ShopRegistry.Rec> machines(ServerPlayer p, Places.Place q) {
        if (q.plant != null) {
            List<ShopRegistry.Rec> own = Floor.machines(p, q, q.plant);
            if (!own.isEmpty()) return own;
        }
        List<ShopRegistry.Rec> out = new ArrayList<>();
        for (Plant x : Plant.values()) for (ShopRegistry.Rec r : Floor.machines(p, q, x)) if (!out.contains(r)) out.add(r);
        if (!out.isEmpty()) return out;
        // a workshop with other machines has this page too
        int[] l = Floor.land(p, q);
        for (ShopRegistry.Rec r : ShopRegistry.get(p.server).recs.values())
            if ("minecraft:overworld".equals(r.dim) && r.pos.getX() >= l[0] && r.pos.getZ() >= l[1] && r.pos.getX() <= l[2] && r.pos.getZ() <= l[3] && ShopRegistry.mayUse(p.server, p, r)) out.add(r);
        return out;
    }

    /** Free ground on the land, nearest to a machine: first where people still get past on all sides, then where one can at least stand beside it. */
    private static BlockPos spot(ServerLevel lv, Claim home, List<MultiblockBlockEntity> machines) {
        List<int[]> boxes = kept(lv, home);
        Set<BlockPos> fronts = new HashSet<>();
        for (MultiblockBlockEntity m : machines) for (int i = 0; i < m.machineType().w; i++) for (int k = 1; k <= 2; k++) fronts.add(Multiblock.cell(m.getBlockPos(), m.facing(), i, 0, -k));
        for (int dy : new int[]{0, 1, -1}) for (int open : new int[]{6, 1}) for (MultiblockBlockEntity m : machines) {   // on the machines' own floor first
            BlockPos lo = m.getBlockPos(), hi = lo;
            for (BlockPos c : Multiblock.cells(m.getBlockPos(), m.facing(), m.machineType())) { lo = BlockPos.min(lo, c); hi = BlockPos.max(hi, c); }
            BlockPos best = null;
            double near = Double.MAX_VALUE;
            for (int x = lo.getX() - REACH; x <= hi.getX() + REACH; x++) for (int z = lo.getZ() - REACH; z <= hi.getZ() + REACH; z++) {
                double dx = Math.max(Math.max(lo.getX() - x, x - hi.getX()), 0), dz = Math.max(Math.max(lo.getZ() - z, z - hi.getZ()), 0), dist = dx * dx + dz * dz;
                if (dist == 0 || dist >= near) continue;
                BlockPos b = new BlockPos(x, lo.getY() + dy, z);
                if (fronts.contains(b) || !free(lv, home, boxes, b, open)) continue;
                near = dist;
                best = b;
            }
            if (best != null) return best;
        }
        return null;
    }

    private static boolean mine(ServerLevel lv, Claim home, BlockPos b) {
        Claim c = PropertyData.get(lv).claimAt(b.getX(), b.getZ());
        return c != null && Objects.equals(c.owner, home.owner) && Objects.equals(c.biz, home.biz);
    }

    private static boolean free(ServerLevel lv, Claim home, List<int[]> kept, BlockPos b, int open) {
        if (!ChunkGate.has(lv, b) || !lv.getBlockState(b).isAir() || !lv.getBlockState(b.above()).isAir()) return false;
        BlockState floor = lv.getBlockState(b.below());
        if (!floor.isFaceSturdy(lv, b.below(), Direction.UP) || floor.hasBlockEntity() || !mine(lv, home, b)) return false;
        for (int[] k : kept) if (b.getX() >= k[0] && b.getX() <= k[2] && b.getZ() >= k[1] && b.getZ() <= k[3]) return false;
        int stand = 0;
        boolean beside = false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            BlockPos n = b.offset(dx, 0, dz);
            if (!ChunkGate.has(lv, n)) return false;
            BlockState st = lv.getBlockState(n);
            if (st.getBlock() instanceof DoorBlock || st.getBlock() instanceof FenceGateBlock) return false;
            boolean walk = st.getCollisionShape(lv, n).isEmpty() && st.getFluidState().isEmpty() && lv.getBlockState(n.above()).getCollisionShape(lv, n.above()).isEmpty()
                    && !lv.getBlockState(n.below()).getCollisionShape(lv, n.below()).isEmpty();
            if (walk) stand++;
            beside |= walk && (dx == 0 || dz == 0);
        }
        return beside && stand >= open && lv.getEntitiesOfClass(LivingEntity.class, new AABB(b)).isEmpty();
    }

    /** Ground that is spoken for: spots of machines still to come, and buildings still to be put up. */
    private static List<int[]> kept(ServerLevel lv, Claim home) {
        List<int[]> out = new ArrayList<>();
        for (ConstructData.Site c : ConstructData.get(lv).sites.values()) {
            if (c.wall || !mine(lv, home, new BlockPos(c.cx, 0, c.cz))) continue;
            if (!c.done) { out.add(new int[]{c.x0b, c.z0b, c.x1b, c.z1b}); continue; }
            Catalogue.Piece piece = Catalogue.piece(c.what);
            if (piece == null || Spots.of(c.what, c.style).isEmpty()) continue;
            for (Spot t : Rooms.spots(lv, c.what, c.tier, c.style)) {
                Placed at = t.auto() ? null : Spots.place(piece, c.id, c.tier, c.style, c.rot, c.cx, c.cz, c.floorY, t);
                if (at != null) out.add(new int[]{at.min().getX(), at.min().getZ(), at.max().getX(), at.max().getZ()});
            }
        }
        for (var o : CampusData.get(lv.getServer()).orders.values()) if (o.open()) for (Slot t : o.slots)
            if (t.state != Slot.State.DONE && t.state != Slot.State.SKIPPED && (t.kind.equals("building") || t.kind.equals("block"))) out.add(new int[]{t.x0, t.z0, t.x1, t.z1});
        return out;
    }
}
