/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.Prices;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.Claim;
import net.indcomplex.property.Property;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyNet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/**
 * "/indc check mines" on the land itself. The points that only read run everywhere. With INDC_MINEPROOF=1 in the server's environment
 * (a test copy of the world only: it builds every site) every mine and quarry is loaded, built and bought, and {@link #FULL} get the whole
 * round with a test player who really places and breaks blocks. The full ones stay owned until the next run, which proves the restart.
 */
final class MineProof {
    private MineProof() {}

    static final String[] FULL = {"valemont_mine", "quarry_2"};
    private static final UUID OWNER = new UUID(0x1dc, 1), STRANGER = new UUID(0x1dc, 2);

    static void run(Checks.Report r) {
        MineSites.all().forEach(s -> reads(r, s));
        if (!"1".equals(System.getenv("INDC_MINEPROOF")) || !NationMap.mapMode) {
            r.check("on the land: not run (needs the nations map and INDC_MINEPROOF=1 on a test copy)", true);
            r.done();
            return;
        }
        ServerLevel ow = r.server.overworld();
        boolean again = OreData.get(r.server).hasAccess(OWNER.toString(), FULL[0]);
        r.check(again ? "second start: looking at what the first one left" : "first start on this copy", true);
        List<MineSites.Site> todo = new ArrayList<>(MineSites.all());
        if (!again) press(r, ow, MineSites.byId("quarry_1"), () -> next(r, ow, todo, false));
        else next(r, ow, todo, true);
    }

    /** The points that change nothing and need no land. */
    private static void reads(Checks.Report r, MineSites.Site s) {
        StringBuilder bad = new StringBuilder();
        for (Object[] e : MineSites.PROFILES.getOrDefault(s.profile, List.of())) {
            String raw = MineSites.RAW.get((String) e[0]);
            if (raw == null || !BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(raw))) bad.append(e[0]).append(" has no item; ");
            else if (Prices.bids(raw, Bank.day(r.server), ItemStack.EMPTY, "").isEmpty()) bad.append("nobody buys ").append(raw).append("; ");
        }
        r.check(s.id + ": every ore of its list is an item with a buyer", bad.length() == 0, bad);
        List<MineSites.Pad> pads = s.pads();
        boolean fine = !pads.isEmpty();
        for (int i = 0; i < pads.size(); i++) for (int j = 0; j < i; j++) {
            MineSites.Pad a = pads.get(i), b = pads.get(j);
            fine &= a.x1() < b.x0() || b.x1() < a.x0() || a.z1() < b.z0() || b.z1() < a.z0();
        }
        r.check(s.id + ": plots do not overlap", fine);
        if (NationMap.mapMode) {
            String no = net.indcomplex.cargo.CargoCheck.mineHaul(r.server, s.id);
            if (no != null && s.kind.equals("quarry") && no.startsWith("no port")) r.check(s.id + ": no port on its island, ore goes by hand or a Loading Bay there", true);
            else r.check(s.id + ": the haulage firm takes a load from the warehouse", no == null, no);
        }
    }

    private static ServerPlayer fake(ServerLevel ow, UUID id, String name) {
        ServerPlayer p = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(id, name));
        p.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        return p;
    }

    private static void money(ServerPlayer p, long to) {
        long now = Bank.balance(p);
        if (now != to) Bank.pay(p.server, p.getUUID(), to - now, "mine check");
    }

    private static Claim claim(ServerLevel ow, String pad) {
        for (Claim c : PropertyData.get(ow).exts) if (c.key.equals(pad)) return c;
        return null;
    }

    private static void giveBack(ServerLevel ow, ServerPlayer p, MineSites.Site s, Claim c) {
        OreWork.release(ow.getServer(), c.key, p);
        c.owner = null; c.ownerName = ""; c.business = ""; c.biz = ""; c.paid = 0; c.partners.clear();
        PropertyData.get(ow).setDirty();
        OreData.get(ow.getServer()).revoke(p.getUUID().toString(), s.id);
        var stores = CargoData.get(ow.getServer()).stores.get(p.getUUID().toString());
        if (stores != null) stores.remove(OreApi.key(s.id));
        p.getInventory().clearContent();
        net.indcomplex.property.PropertyExt.refresh(ow, c);
    }

    /** One press on land that is not loaded yet: the plot is bought by itself. */
    private static void press(Checks.Report r, ServerLevel ow, MineSites.Site s, Runnable then) {
        ServerPlayer p = fake(ow, OWNER, "IndcMineOwner");
        Claim c = claim(ow, s.pads().get(0).id());
        if (!r.check(s.id + ": its first plot is registered and unsold", c != null && c.owner == null)) { then.run(); return; }
        money(p, 1_000_000);
        p.setPos(s.x, s.y + 2, s.z);
        OreData.get(r.server).grant(OWNER.toString(), s.id);
        String said = PropertyNet.buyExt(p, ow, PropertyData.get(ow), c);
        boolean waited = MineSale.LOADING.equals(said);
        int[] left = {240};
        Runnable[] look = new Runnable[1];
        look[0] = () -> {
            if (c.owner == null && --left[0] > 0 && waited) { r.after(10, look[0]); return; }
            r.check(s.id + ": one press buys the plot, also before the land has loaded", OWNER.equals(c.owner) && Bank.balance(p) == 1_000_000 - c.price,
                    said + " / owner " + c.owner + ", paid " + (1_000_000 - Bank.balance(p)) + (waited ? " after waiting" : " at once"));
            giveBack(ow, p, s, c);
            money(p, 0);
            then.run();
        };
        look[0].run();
    }

    private static int[] area(MineSites.Site s) {
        int[] b = s.bounds(), l = MineShed.lot(s);
        return new int[]{Math.min(b[0], l[0]) - 32, Math.min(b[1], l[1]) - 32, Math.max(b[2], l[2]) + 32, Math.max(b[3], l[3]) + 32};
    }

    private static void next(Checks.Report r, ServerLevel ow, List<MineSites.Site> todo, boolean again) {
        if (todo.isEmpty()) { r.done(); return; }
        MineSites.Site s = todo.remove(0);
        if (again && !List.of(FULL).contains(s.id)) { next(r, ow, todo, again); return; }
        int[] a = area(s), left = {120};
        Runnable[] wait = new Runnable[1];
        wait[0] = () -> {
            if (!ChunkGate.ready(ow, a[0], a[1], a[2], a[3])) {
                if (--left[0] > 0) r.after(10, wait[0]);
                else { r.check(s.id + ": its land loads within a minute", false); next(r, ow, todo, again); }
                return;
            }
            try {
                if (again) after(r, ow, s);
                else build(r, ow, s);
            } catch (Exception e) {
                net.indcomplex.IndComplex.LOG.error("mine check {}", s.id, e);
                r.check(s.id + ": checked without an error", false, e);
                next(r, ow, todo, again);
                return;
            }
            if (again) { next(r, ow, todo, again); return; }
            int[] boards = {0};
            Runnable[] sell = new Runnable[1];
            sell[0] = () -> {
                ChunkGate.ready(ow, a[0], a[1], a[2], a[3]);
                boolean all = true;
                for (MineSites.Pad pad : s.pads()) { Claim c = claim(ow, pad.id()); all &= c != null && c.signPlaced && ow.getBlockState(BlockPos.of(c.signPos)).is(Property.FOR_SALE_SIGN.get()); }
                if (!all && boards[0]++ < 12) { r.after(10, sell[0]); return; }
                r.check(s.id + ": a sale board stands for every plot", all);
                try { sale(r, ow, s); }
                catch (Exception e) {
                    net.indcomplex.IndComplex.LOG.error("mine check {}", s.id, e);
                    r.check(s.id + ": bought without an error", false, e);
                }
                next(r, ow, todo, again);
            };
            r.after(10, sell[0]);
        };
        wait[0].run();
    }

    /** Looks at the land as it was, builds the site and looks again. */
    private static void build(Checks.Report r, ServerLevel ow, MineSites.Site s) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int wet = 0, lo = 999, hi = -999, n = 0;
        for (MineSites.Pad pad : s.pads()) for (int x = pad.x0(); x <= pad.x1(); x++) for (int z = pad.z0(); z <= pad.z1(); z++) {
            int top = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, floor = ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
            if (!ow.getFluidState(m.set(x, top, z)).isEmpty()) wet++;
            lo = Math.min(lo, floor); hi = Math.max(hi, floor); n++;
        }
        MineBuilder.Data data = MineBuilder.Data.get(ow);
        boolean built = data.complete.contains(s.id) || !data.done.getOrDefault(s.id, Set.of()).isEmpty();
        String at = built ? null : MineSale.lookNow(ow, s);
        r.check(s.id + ": nothing stands on its land (no road, town or building)", at == null, at);
        r.check(s.id + ": plots are on land, ground " + lo + ".." + hi + " for a floor at " + s.y + ", " + wet + " of " + n + " columns under water", wet == 0);
        MineBuilder.forceBuild(ow, s);
        int holes = 0, fluid = 0, desks = 0;
        for (MineSites.Pad pad : s.pads()) {
            for (int x = pad.x0(); x <= pad.x1(); x++) for (int z = pad.z0(); z <= pad.z1(); z++) {
                if (!ow.getBlockState(m.set(x, pad.y() - 1, z)).blocksMotion()) holes++;
                if (!ow.getFluidState(m.set(x, pad.y(), z)).isEmpty() || !ow.getFluidState(m.set(x, pad.y() + 1, z)).isEmpty()) fluid++;
            }
            if (ow.getBlockState(m.set((pad.x0() + pad.x1()) / 2, pad.y(), (pad.z0() + pad.z1()) / 2)).is(Mining.DESK.get())) desks++;
        }
        r.check(s.id + ": every plot is solid, level, dry and has its claim desk", holes == 0 && fluid == 0 && desks == s.pads().size(), holes + " holes, " + fluid + " wet, desks " + desks);
        Map<String, Integer> ore = ores(ow, s);
        StringBuilder few = new StringBuilder();
        int total = 0;
        for (Object[] e : MineSites.PROFILES.getOrDefault(s.profile, List.of())) {
            String id = MineSites.ORES.get((String) e[0]);
            int got = ore.getOrDefault(id, 0);
            total += got;
            if (got < 12) few.append(e[0]).append(' ').append(got).append("; ");
        }
        r.check(s.id + ": the " + (s.quarry() ? "pit" : "tunnels") + " hold every ore of its list, " + total + " blocks " + ore, few.length() == 0 && total >= 300, few + " total " + total);
        Boolean shed = MineShed.verdict(ow, OreData.get(ow.getServer()), s);
        net.indcomplex.IndComplex.LOG.info("mine check: {} warehouse building {}", s.id, shed);
        if (Boolean.TRUE.equals(shed)) {
            OreData d = OreData.get(ow.getServer());
            d.looks.putIfAbsent(s.id, Math.floorMod(s.id.hashCode(), MineShed.LOOKS.length));
            MineShed.work(ow, d, s);
            int[] w = OreApi.warehouse(s);
            boolean counter = false;
            for (int k = -2; k <= 3; k++) counter |= ow.getBlockState(m.set(w[0], MineShed.y(s) + k, w[1])).is(Mining.COUNTER.get());
            r.check(s.id + ": the warehouse building stands with its ore counter", counter, d.shedChunks.contains(s.id + "|done"));
        }
    }

    private static Map<String, Integer> ores(ServerLevel ow, MineSites.Site s) {
        Map<String, Integer> out = new TreeMap<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int[] p = s.w(s.quarry() ? -s.a : -2, s.quarry() ? -s.b : -40), q = s.w(s.quarry() ? s.a : 104, s.quarry() ? s.b : 40);
        int y0 = s.quarry() ? s.rim - s.depth - 8 : s.y1 - 32, y1 = s.quarry() ? s.rim : s.y1 + 8;
        for (int x = Math.min(p[0], q[0]); x <= Math.max(p[0], q[0]); x++) for (int z = Math.min(p[1], q[1]); z <= Math.max(p[1], q[1]); z++) for (int y = y0; y <= y1; y++) {
            BlockState st = ow.getBlockState(m.set(x, y, z));
            if (st.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)) out.merge(BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString(), 1, Integer::sum);
        }
        return out;
    }

    private static void sale(Checks.Report r, ServerLevel ow, MineSites.Site s) {
        ServerPlayer p = fake(ow, OWNER, "IndcMineOwner"), other = fake(ow, STRANGER, "IndcMineStranger");
        Claim c = claim(ow, s.pads().get(0).id());
        if (!r.check(s.id + ": the first plot is registered in " + s.nation + " and unsold", c != null && c.owner == null && s.nation.equals(c.region) && c.price == s.claimPrice(),
                c == null ? "no claim" : c.region + " " + c.price + " " + c.owner)) return;
        List<net.indcomplex.map.MapLayers.Mark> marks = new ArrayList<>();
        MineMap.marks(ow.getServer(), marks::add);
        r.check(s.id + ": on the Tablet's map by name", marks.stream().anyMatch(k -> k.name.equals(s.name)));
        int standing = net.indcomplex.core.Hooks.standing.get(p, s.nation);
        r.check(s.id + ": no war with a new player, so no standing is asked (his is " + standing + ")", OreWork.warBlock(p, s.nation) == null, OreWork.warBlock(p, s.nation));
        money(p, 1_000_000);
        p.setPos(c.x0 + 2.5, s.pads().get(0).y(), c.z0 + 2.5);
        long access = OreApi.accessPrice(s);
        String got = OreWork.buyAccess(p, s.id, 0, false);
        r.check(s.id + ": one press buys site access for " + access, OreApi.hasAccess(ow.getServer(), OWNER.toString(), s.id) && Bank.balance(p) == 1_000_000 - access, got);
        String said = PropertyNet.buyExt(p, ow, PropertyData.get(ow), c);
        r.check(s.id + ": one press buys a plot for " + c.price, OWNER.equals(c.owner) && Bank.balance(p) == 1_000_000 - access - c.price, said);
        BlockPos spot = new BlockPos(c.x0 + 3, s.pads().get(0).y() - 1, c.z0 + 3);
        other.setPos(spot.getX() + 0.5, spot.getY() + 1, spot.getZ() + 2.5);
        BlockState was = ow.getBlockState(spot);
        boolean broke = other.gameMode.destroyBlock(spot);
        place(other, ow, spot);
        r.check(s.id + ": another player can neither dig nor build on it", !broke && ow.getBlockState(spot) == was && ow.getBlockState(spot.above()).isAir(),
                broke + " " + ow.getBlockState(spot.above()));
        if (List.of(FULL).contains(s.id)) { round(r, ow, s, p, c); return; }
        giveBack(ow, p, s, c);
        money(p, 0);
    }

    private static void place(ServerPlayer p, ServerLevel ow, BlockPos on) {
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE, 4));
        p.gameMode.useItemOn(p, ow, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on).add(0, 0.5, 0), Direction.UP, on, false));
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private static BlockPos dug(Claim c, int y) { return new BlockPos(c.x0 + 5, y - 1, c.z0 + 5); }
    private static BlockPos put(Claim c, int y) { return new BlockPos(c.x0 + 3, y, c.z0 + 3); }

    /** The whole round at one mine and one quarry, as the owner. */
    private static void round(Checks.Report r, ServerLevel ow, MineSites.Site s, ServerPlayer p, Claim c) {
        int y = s.pads().get(0).y();
        p.setPos(c.x0 + 4.5, y, c.z0 + 4.5);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
        boolean broke = p.gameMode.destroyBlock(dug(c, y));
        r.check(s.id + ": the owner digs on his plot", broke && ow.getBlockState(dug(c, y)).isAir());
        place(p, ow, put(c, y).below());
        r.check(s.id + ": the owner builds on his plot", ow.getBlockState(put(c, y)).is(Blocks.COBBLESTONE), ow.getBlockState(put(c, y)));
        BlockPos ore = firstOre(ow, s);
        if (r.check(s.id + ": an ore block to mine is found", ore != null)) {
            var block = ow.getBlockState(ore).getBlock();
            p.setPos(ore.getX() + 0.5, ore.getY() + 1, ore.getZ() + 0.5);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
            boolean got = p.gameMode.destroyBlock(ore);
            var drops = ow.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(ore).inflate(1.5));
            r.check(s.id + ": a player breaks " + BuiltInRegistries.BLOCK.getKey(block) + " and it drops", got && ow.getBlockState(ore).isAir() && !drops.isEmpty(), got + " " + drops.size());
            drops.forEach(net.minecraft.world.entity.Entity::discard);
        }
        p.setPos(c.x0 + 4.5, y, c.z0 + 4.5);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        String hired = OreWork.hire(p, c);
        OreData.Plot plot = OreData.get(ow.getServer()).plots.get(c.key);
        if (!r.check(s.id + ": a miner is hired at the plot", plot != null && plot.miners.size() == 1, hired)) return;
        for (int i = 0; i < OreWork.DAY / OreWork.STEP; i++) OreWork.step(plot);
        plot.progress = 0;
        long before = Bank.balance(p);
        OreWork.period(new Env(ow.getServer(), CargoData.get(ow.getServer())), OreData.get(ow.getServer()), plot, s);
        int stored = CargoData.get(ow.getServer()).used(OWNER.toString(), OreApi.key(s.id));
        r.check(s.id + ": a day's work reaches the warehouse and the wage is paid once", stored > 0 && Bank.balance(p) < before, plot.lastOut + " items, " + plot.status + ", paid " + (before - Bank.balance(p)));
        ItemStack raw = ItemStack.EMPTY;
        for (ItemStack st : CargoData.get(ow.getServer()).store(OWNER.toString(), OreApi.key(s.id))) if (!st.isEmpty()) { raw = st.copy(); break; }
        p.getInventory().clearContent();
        p.getInventory().setItem(9, raw);
        before = Bank.balance(p);
        if (!raw.isEmpty()) EconNet.sellSlot(p, 9);
        r.check(s.id + ": ore from the warehouse sells for money", Bank.balance(p) > before, raw + " " + (Bank.balance(p) - before));
    }

    private static BlockPos firstOre(ServerLevel ow, MineSites.Site s) {
        int[] p = s.w(s.quarry() ? -s.a : 30, s.quarry() ? -s.b : -20), q = s.w(s.quarry() ? s.a : 80, s.quarry() ? s.b : 20);
        int y0 = s.quarry() ? s.rim - s.depth - 6 : s.y1 - 1, y1 = s.quarry() ? s.rim : s.y1 + 6;
        for (int y = y1; y >= y0; y--) for (int x = Math.min(p[0], q[0]); x <= Math.max(p[0], q[0]); x++) for (int z = Math.min(p[1], q[1]); z <= Math.max(p[1], q[1]); z++) {
            BlockPos at = new BlockPos(x, y, z);
            if (ow.getBlockState(at).is(net.neoforged.neoforge.common.Tags.Blocks.ORES)) return at;
        }
        return null;
    }

    /** After a restart: the plot, the miner, the ore and the player's own blocks are as they were left. Then everything is handed back. */
    private static void after(Checks.Report r, ServerLevel ow, MineSites.Site s) {
        ServerPlayer p = fake(ow, OWNER, "IndcMineOwner");
        Claim c = claim(ow, s.pads().get(0).id());
        OreData.Plot plot = OreData.get(ow.getServer()).plots.get(s.pads().get(0).id());
        int stored = CargoData.get(ow.getServer()).used(OWNER.toString(), OreApi.key(s.id));
        r.check(s.id + ": after a restart the plot, access, miner and ore are still his", c != null && OWNER.equals(c.owner) && OreApi.hasAccess(ow.getServer(), OWNER.toString(), s.id)
                && plot != null && plot.miners.size() == 1 && stored > 0, (c == null ? "no claim" : c.owner) + " " + (plot == null ? "no plot" : plot.miners.size()) + " " + stored);
        if (c == null) return;
        int y = s.pads().get(0).y();
        MineBuilder.Data data = MineBuilder.Data.get(ow);
        r.check(s.id + ": after a restart his block stands, his hole is open and the site is not built again",
                ow.getBlockState(put(c, y)).is(Blocks.COBBLESTONE) && ow.getBlockState(dug(c, y)).isAir()
                        && (data.complete.contains(s.id) || data.done.getOrDefault(s.id, Set.of()).containsAll(MineBuilder.chunks(s))),
                ow.getBlockState(put(c, y)) + " " + ow.getBlockState(dug(c, y)));
        giveBack(ow, p, s, c);
        money(p, 0);
    }
}
