/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import net.indcomplex.construct.ConstructData.Site;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.estate.EstateData;
import net.indcomplex.landsale.LandData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/**
 * /indc check ground: a made-up bumpy hill with trees over two plots. The Computer Factory goes up on it once as before there was ground work
 * (what stays behind is counted), is then cleaned up with the free button, and gets its drive. A second hall goes up beside it, at the border, with
 * the ground work. Every look of every building is searched for bare earth over a room.
 */
final class GroundCheck {
    private GroundCheck() {}

    private static final int AT = 61_008, W = 96, OUT = 20, LOW = 3, HIGH = 44;
    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000421");

    private static int f0;
    private static void note(String s) { net.indcomplex.IndComplex.LOG.info("CHECK ground NOTE {}", s); }
    /** the made-up hill: a slope to the north east, steps, and bumps */
    private static int hill(int x, int z) {
        int u = x - AT, v = z - AT;
        return f0 + 12 + Math.floorDiv(u, 14) - Math.floorDiv(v, 24) + (Math.floorMod(u * 7 + v * 13, 11) == 0 ? 1 : 0) - (Math.floorMod(u * 5 + v * 3, 17) == 0 ? 1 : 0);
    }

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        ceilings(r);
        int cx0 = AT - OUT >> 4, cx1 = AT + W + OUT >> 4, cz1 = AT + 2 * W + OUT >> 4;
        for (int x = cx0; x <= cx1; x++) for (int z = cx0; z <= cz1; z++) lv.setChunkForced(x, z, true);
        r.after(80, () -> new Trial(r, lv).start());
    }

    /** Every piece, tier, style and look: nothing green over a room. */
    private static void ceilings(Checks.Report r) {
        int n = 0, bad = 0, decked = 0;
        String first = "";
        for (Catalogue.Piece p : Catalogue.pieces()) for (int tier = 0; tier < p.tiers(); tier++) {
            List<Integer> styles = new ArrayList<>(Looks.of(p.id()));
            for (int i = 0; i < Math.max(1, p.styles().size()); i++) styles.add(i);
            for (int style : styles) {
                Plans.Local l = Plans.local(p, tier, style);
                if (l == null) continue;
                n++;
                if (!l.was.isEmpty()) { decked++; note("deck under the green roof of " + p.id() + " style " + style + ": " + l.was.size()); }
                for (var e : l.b.entrySet()) if (e.getKey().getY() > 0 && Plans.green(e.getValue()) && Plans.seen(l.b.get(e.getKey().below()))) { if (bad++ == 0) first = p.id() + " " + style + " " + e.getKey(); }
            }
        }
        r.check("no grass, moss or earth over a room in any of the " + n + " buildings and looks", bad == 0 && n > 60 && decked > 0, bad + " cells, first " + first + ", decked " + decked);
    }

    static final class Trial {
        final Checks.Report r;
        final ServerLevel lv;
        final ServerPlayer p;
        final Claim a = new Claim(Claim.Kind.DEED, -4210), b = new Claim(Claim.Kind.DEED, -4211), shared = new Claim(Claim.Kind.DEED, -4212);
        net.indcomplex.campus.Order order;
        final BlockState[] saved = new BlockState[(W + 2 * OUT) * (2 * W + 2 * OUT) * (LOW + HIGH)];
        final Map<BlockPos, BlockState> his = new LinkedHashMap<>();
        BlockState[] foreign;
        int y0;
        Site one, two;

        Trial(Checks.Report r, ServerLevel lv) {
            this.r = r; this.lv = lv;
            p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "GroundCheck"));
        }

        void set(BlockPos q, BlockState s) { lv.setBlock(q, s, 2 | 16); }
        void each(java.util.function.BiConsumer<Integer, BlockPos> f) {
            int i = 0;
            for (int x = AT - OUT; x < AT + W + OUT; x++) for (int z = AT - OUT; z < AT + 2 * W + OUT; z++) for (int y = 0; y < LOW + HIGH; y++) f.accept(i++, new BlockPos(x, y0 + y, z));
        }
        static boolean owned(BlockPos q) { return q.getX() >= AT && q.getX() < AT + W && q.getZ() >= AT && q.getZ() < AT + 2 * W; }

        void guard(Runnable step) {
            try { step.run(); } catch (Throwable t) { net.indcomplex.IndComplex.LOG.error("ground check", t); r.check("the ground check ran without an error", false, t.toString()); end(); }
        }

        void start() { guard(() -> {
            f0 = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, AT + 48, AT + 96) - 1;
            y0 = f0 + 1 - LOW;
            each((i, q) -> saved[i] = lv.getBlockState(q));
            each((i, q) -> {
                int h = hill(q.getX(), q.getZ()), y = q.getY();
                if (y > f0) set(q, (y < h ? Blocks.DIRT : y == h ? Blocks.GRASS_BLOCK : y == h + 1 && Math.floorMod(q.getX() * 3 + q.getZ() * 5, 7) == 0 ? Blocks.SHORT_GRASS : Blocks.AIR).defaultBlockState());
            });
            for (int x = AT + 4; x < AT + W; x += 13) for (int z = AT + 5; z < AT + 2 * W; z += 11) tree(x, z);
            GroundWork.trial = GroundCheck::hill;
            a.x0 = AT; a.z0 = AT; a.x1 = AT + W - 1; a.z1 = AT + W - 1;
            b.x0 = AT; b.z0 = AT + W; b.x1 = AT + W - 1; b.z1 = AT + 2 * W - 1;
            for (Claim c : List.of(a, b)) { c.owner = ID; c.ownerName = "GroundCheck"; PropertyData.get(lv).deeds.add(c); }
            shared.x0 = AT + W; shared.z0 = AT; shared.x1 = AT + W + OUT; shared.z1 = AT + W - 1; shared.owner = UUID.fromString("00000000-0000-4000-8000-000000000422"); shared.ownerName = "Other"; shared.partners.put(ID, "GroundCheck");
            PropertyData.get(lv).deeds.add(shared);
            EstateData ed = EstateData.get(r.server);
            for (Claim c : List.of(a, b)) ed.create("").claims.add(c.id);
            foreign = foreign();
            // as before there was ground work
            GroundWork.off = true;
            var res = Jobs.order(p, firm(), "computer_factory", 0, Looks.number("campus"), 0, AT + 70, AT + 72, true, false);
            GroundWork.off = false;
            if (!r.check("the Computer Factory is ordered on the bumpy hill", res.error() == null, res.error())) { end(); return; }
            one = res.site();
            GroundWork.off = true;
            one.duration = 200;
            r.after(110, () -> guard(this::half));
        }); }

        void half() {
            write("1_old_half");
            int doors = 0, shut = 0;
            for (var e : one.record) if (e.getValue().getBlock() instanceof DoorBlock) { doors++; if (natural(lv.getBlockState(e.getKey()))) shut++; }
            note("OLD, walls going up: " + shut + " of " + doors + " door cells still hold earth or grass");
            r.check("the fault is reproduced: earth stands in door openings while the walls go up", shut > 0, shut);
            wait(one, () -> {
                GroundWork.off = false;
                // the roof as it was before the deck
                Plans.Plan plan = Plans.piece(lv, Catalogue.piece(one.what), 0, one.style, 0, one.cx, one.cz, one.floorY);
                for (var e : plan.was.entrySet()) {
                    int i = one.pos.indexOf(e.getKey());
                    set(e.getKey(), e.getValue() == null ? Blocks.AIR.defaultBlockState() : e.getValue());
                    if (e.getValue() == null || (e.getKey().getZ() & 1) != 0) { one.pos.remove(i);   // every second row as the site builders leave it: green, but not in the list
                        one.state.remove(i); } else one.state.set(i, e.getValue());
                }
                one.next = one.pos.size();
                int[] was = look(one, false);
                note("OLD, finished: " + was[0] + " natural blocks inside, " + was[1] + " of " + was[2] + " doors cannot be reached, " + was[3] + " of " + was[4] + " spots along the walls not at floor height, green ceiling cells " + was[5]);
                r.check("the fault is reproduced: the land stands against the walls and the ceiling is green", was[3] > 100 && was[5] > 400, was[3] + " spots, " + was[5] + " cells");
                write("2_old_done");
                things(one);
                hidden(one);
                long money = EconData.get(r.server).balance(ID);
                var res = Jobs.clean(p, one.id);
                r.check("the free button is taken", res.error() == null && res.price() == 0 && one.cleaning == 2, res.error());
                r.check("a second press says why not", !Jobs.clean(p, one.id).error().isEmpty());
                tidy(one, () -> {
                    r.check("the clean-up costs nothing", EconData.get(r.server).balance(ID) == money);
                    good(one, "cleaned up");
                    r.check("the crew is gone and nothing is left to do", one.crew.isEmpty() && GroundWork.cannot(lv, one).isEmpty());
                    write("3_cleaned");
                    int again = changes(() -> { one.cleaning = 1; GroundWork.now(lv, one, false); });
                    r.check("a second clean-up changes nothing", again == 0, again);
                    r.check("the order beside it was still there", net.indcomplex.campus.Campus.covers(r.server, order.x0, order.z0));
                    net.indcomplex.campus.CampusCheck.order(r.server, order, false);
                    second();
                });
            });
        }

        /** The new way: beside the first building, near the west border, on the slope. */
        void second() {
            rough();
            var res = Jobs.order(p, firm(), "data_hall", 0, Looks.number("campus"), 0, AT + 30, AT + W + 30, true, false);
            if (!r.check("a second hall is ordered beside it, over a stone hill, a lava pool with a stone rim and a wild bee nest", res.error() == null, res.error())) { end(); return; }
            r.check("the price is the list price as before", Catalogue.price(Catalogue.firm(firm()), Catalogue.piece("data_hall"), 0) == Math.round(185_000 * Catalogue.firm(firm()).mult() / 10.0) * 10);
            two = res.site();
            two.duration = 300;
            boolean[] seen = {false};
            Runnable[] poll = new Runnable[1];
            poll[0] = () -> guard(() -> {
                if (two.next == 0) { r.after(5, poll[0]); return; }
                // walls: no earth in any opening once the first solid block is placed
                if (!seen[0]) {
                    int k = two.next - 1;
                    if (two.state.get(k).isAir()) { r.after(1, poll[0]); return; }
                    seen[0] = true;
                    int left = 0;
                    String what = "";
                    for (int x = two.x0b; x <= two.x1b; x++) for (int z = two.z0b; z <= two.z1b; z++) for (int y = two.floorY + 1; y < two.floorY + 12; y++) if (natural(lv.getBlockState(new BlockPos(x, y, z))) && !(lv.getFluidState(new BlockPos(x, y, z)).getAmount() > 0 && !lv.getFluidState(new BlockPos(x, y, z)).isSource()) && left++ < 4)   // water still running off goes by itself
                        {
                        BlockPos q = new BlockPos(x, y, z);
                        what += " " + lv.getBlockState(q) + " at " + (x - AT) + ", floor+" + (y - two.floorY) + ", " + (z - AT - W) + " nature " + (hill(x, z) - y) + " list " + two.pos.indexOf(q) + "/" + two.pos.lastIndexOf(q) + " of " + k
                                + " to " + (two.pos.contains(q) ? two.state.get(two.pos.lastIndexOf(q)) : "-");
                    }
                    r.check("the ground is clear before the first wall goes up", left == 0, left + what);
                    write("5_new_ground");
                }
                wait(two, () -> tidy(two, () -> { good(two, "new hall"); wet(); good(one, "first building beside it"); write("6_new_done"); last(); }));
            });
            r.after(5, poll[0]);
        }

        void last() {
            int bad = 0;
            String first = "";
            for (var e : his.entrySet()) if (lv.getBlockState(e.getKey()).getBlock() != e.getValue().getBlock() && bad++ == 0) first = e.getKey().toShortString() + " " + e.getValue();
            r.check("everything he placed and the pond stay (" + his.size() + " blocks)", bad == 0, bad + " " + first);
            BlockState[] now = foreign();
            int diff = 0;
            String where = "";
            for (int i = 0; i < now.length; i++) if (now[i] != foreign[i] && !(green(now[i]) && green(foreign[i])) && diff++ < 4) where += foreign[i].getBlock() + " to " + now[i].getBlock() + "  ";
            r.check("nothing past the border was touched", diff == 0, diff + " " + where);
            net.indcomplex.land.DriveCheck.twoPlots(r, lv, a, b, one, List.of(one, two), AT + 89, hill(AT, AT + 89) + 1, p, firm(), () -> guard(this::after));
        }

        void after() {
            write("7_drive");
            ConstructData back = ConstructData.load(ConstructData.get(lv).save(new net.minecraft.nbt.CompoundTag(), lv.registryAccess()), lv.registryAccess());
            r.check("the ground work is saved with the building", back.sites.get(one.id).tidied && back.sites.get(one.id).cleaning == 0);
            end();
        }

        void wait(Site s, Runnable then) { if (s.done) guard(then); else r.after(10, () -> wait(s, then)); }
        void tidy(Site s, Runnable then) { if (s.cleaning == 0) guard(then); else r.after(10, () -> tidy(s, then)); }

        int changes(Runnable run) {
            BlockState[] was = new BlockState[saved.length];
            each((i, q) -> was[i] = lv.getBlockState(q));
            run.run();
            int[] n = {0};
            each((i, q) -> { if (was[i] != lv.getBlockState(q)) n[0]++; });
            return n[0];
        }

        void things(Site s) {
            int x = s.x0b - 6, z = s.z0b + 4;
            for (int i = 0; i < 3; i++) put(new BlockPos(x, hill(x, z + i) + 1, z + i), Blocks.OAK_PLANKS.defaultBlockState());
            put(new BlockPos(x, hill(x, z + 6) + 1, z + 6), Blocks.CHEST.defaultBlockState());
            put(new BlockPos(x + 3, hill(x + 3, z + 9) + 1, z + 9), Blocks.STONE.defaultBlockState());
            put(new BlockPos(x, hill(x, z + 12) + 1, z + 12), Blocks.OAK_SAPLING.defaultBlockState());
            for (int i = 1; i <= 2; i++) put(new BlockPos(x + 1, hill(x + 1, z + 15) + i, z + 15), Blocks.DIRT.defaultBlockState());
            for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) put(new BlockPos(x - 1 + i, hill(x - 1 + i, z + 20 + j), z + 20 + j), Blocks.WATER.defaultBlockState());
        }
        void hidden(Site s) {
            order = net.indcomplex.campus.CampusCheck.waiting(-4299, shared.id, shared.owner, s.x1b - 14, s.z0b - 6, s.x1b - 10, s.z0b - 2);
            net.indcomplex.campus.CampusCheck.order(r.server, order, true);
            for (int x = order.x0; x <= order.x1; x++) for (int z = order.z0; z <= order.z1; z++) mark(new BlockPos(x, hill(x, z), z), lv.getBlockState(new BlockPos(x, hill(x, z), z)));
            BlockPos moss = one.pos.get(0);
            for (int i = 0; i < one.pos.size(); i++) if (one.state.get(i).is(Blocks.MOSS_BLOCK)) moss = one.pos.get(i);
            r.check("a running order of the site builders replaces the bare moss it laid before the update", net.indcomplex.campus.CampusCheck.oldGreen(lv, order, moss), moss);
            int roofs = 0, paths = 0;
            for (int x = s.x0b + 2; x < s.x1b; x++) for (int z = s.z0b - 8; z < s.z0b; z++) {
                BlockPos q = new BlockPos(x, hill(x, z), z);
                if (!lv.getBlockState(q).is(Blocks.GRASS_BLOCK) || !lv.getBlockState(q.above()).canBeReplaced() || near(q, 3)) continue;
                int k = s.z0b - z - 3;
                if (k >= 0 && roofs < 3 && q.getY() - s.floorY - k >= 1) { mark(q.below(), Blocks.BRICKS.defaultBlockState()); mark(q, lv.getBlockState(q)); roofs++; }
                else if (k <= 0 && paths < 3 && roofs > 0) { mark(q, Blocks.ANDESITE.defaultBlockState()); paths++; }
            }
            int stacks = 0;
            BlockPos low = null;
            for (int x = s.x0b + 3; x < s.x1b - 2; x++) for (int z = s.z0b + 3; z < s.z1b - 2; z++) {
                BlockPos q = new BlockPos(x, s.floorY, z);
                if (!lv.getBlockState(q).isAir() && !lv.getBlockState(q.below()).isAir() && (low == null || hill(x, z) < hill(low.getX(), low.getZ()))) low = q;
                if (stacks == 3 || hill(x, z) <= s.floorY || near(q, 2) || !lv.getBlockState(q.above()).isAir() || !lv.getBlockState(q.above(2)).isAir() || !lv.getBlockState(q.above(3)).isAir()) continue;
                Block of = stacks == 0 ? Blocks.OBSIDIAN : stacks == 1 ? Blocks.TERRACOTTA : Blocks.IRON_ORE;
                for (int y = 1; y <= 3; y++) mark(q.above(y), of.defaultBlockState());
                stacks++;
            }
            for (int y = 1; y <= 4; y++) mark(low.below(y), Blocks.AIR.defaultBlockState());
            r.check("the hidden things are set", roofs == 3 && paths == 3 && stacks == 3 && hill(low.getX(), low.getZ()) < s.floorY - 1, roofs + " " + paths + " " + stacks + " " + (s.floorY - hill(low.getX(), low.getZ())));
        }
        void mark(BlockPos q, BlockState s) { set(q, s); his.put(q, s); }
        boolean near(BlockPos q, int d) { return his.keySet().stream().anyMatch(h -> Math.abs(h.getX() - q.getX()) <= d && Math.abs(h.getZ() - q.getZ()) <= d); }

        int px1, pz0;
        /** Rough natural land where the second hall goes, and what still has to stop an order. */
        void rough() {
            Plans.Plan plan = Plans.piece(lv, Catalogue.piece("data_hall"), 0, Looks.number("campus"), 0, AT + 30, AT + W + 30, f0 + 12);
            px1 = plan.x1; pz0 = plan.z0;
            int z0 = AT + W + 28;
            for (int x = AT + 22; x < AT + 27; x++) for (int z = z0; z < z0 + 5; z++) for (int y = 12; y > -4; y--) set(new BlockPos(x, hill(x, z) + y, z), (y > 0 ? Blocks.AIR : Blocks.STONE).defaultBlockState());
            for (int at : new int[]{AT + 32, px1 - 1}) for (int x = at - 1; x <= at + 3; x++) for (int z = z0; z < z0 + 5; z++) {
                boolean rim = x == at - 1 || x == at + 3 || z == z0 || z == z0 + 4;
                for (int y = 12; y > -2; y--) set(new BlockPos(x, hill(x, z) + y, z), (y > 0 ? Blocks.AIR : !rim ? Blocks.LAVA : y == 0 ? Blocks.STONE : Blocks.DIRT).defaultBlockState());
            }
            boolean nest = false;
            for (int x = plan.x0 + 2; x < plan.x1 - 2 && !nest; x++) for (int z = plan.z0 + 2; z < plan.z1 - 2 && !nest; z++)
                if (lv.getBlockState(new BlockPos(x, hill(x, z) + 2, z)).is(Blocks.OAK_LOG)) { set(new BlockPos(x + 1, hill(x, z) + 2, z), Blocks.BEE_NEST.defaultBlockState()); nest = true; }
            r.check("a wild bee nest hangs in the way", nest);
            for (int x = AT + 40; x < AT + 44; x++) for (int z = z0; z < z0 + 4; z++) for (int y = 12; y > -3; y--) set(new BlockPos(x, hill(x, z) + y, z), (y > 0 ? Blocks.AIR : Blocks.WATER).defaultBlockState());
            BlockPos[] pile = new BlockPos[3];
            for (int i = 0; i < 3; i++) { pile[i] = new BlockPos(AT + 47, hill(AT + 47, z0) + 1 + i, z0); set(pile[i], Blocks.STONE.defaultBlockState()); }
            set(pile[0].below(), Blocks.STONE.defaultBlockState());
            var ask = Jobs.order(p, firm(), "data_hall", 0, Looks.number("campus"), 0, AT + 30, AT + W + 30, true, false);
            r.check("raw stone that may be his is asked about, with number and button", ask.error() != null && ask.ask() != null && ask.ask().contains("3 x Stone") && ask.ask().contains("Clear it and build"), ask.error());
            Jobs.sure = true;
            var yes = Jobs.order(p, firm(), "data_hall", 0, Looks.number("campus"), 0, AT + 30, AT + W + 30, true, false);
            Jobs.sure = false;
            r.check("his yes is taken", yes.error() == null, yes.error());
            if (yes.site() != null) {
                List<BlockState> had = yes.site().pos.stream().map(lv::getBlockState).toList();
                Jobs.apply(lv, yes.site(), yes.site().pos.size() / 50);
                r.check("the crew takes the stone away then", lv.getBlockState(pile[1]).getBlock() != Blocks.STONE || !yes.site().pos.contains(pile[1]) || yes.site().pos.indexOf(pile[1]) >= yes.site().next, lv.getBlockState(pile[1]));
                Jobs.cleanup(lv, yes.site()); ConstructData.get(lv).sites.remove(yes.site().id);
                for (int i = yes.site().next - 1; i >= 0; i--) set(yes.site().pos.get(i), had.get(i));
            }
            for (BlockPos q : pile) set(q, Blocks.AIR.defaultBlockState());
            set(pile[0].below(), Blocks.GRASS_BLOCK.defaultBlockState());
            refused(Blocks.COBBLESTONE, 1, "a cobblestone wall");
            refused(Blocks.ANDESITE, 0, "a stone path in the grass");
            refused(Blocks.CHEST, 1, "a row of chests");
        }
        void refused(Block b, int up, String name) {
            Map<BlockPos, BlockState> was = new LinkedHashMap<>();
            for (int x = px1 - 1; x > px1 - 16 && was.size() < 3; x--) {   // the high side: there the ground has to go
                BlockPos q = new BlockPos(x, hill(x, pz0 + 2) + up, pz0 + 2);
                if (up == 0 && !lv.getBlockState(q).is(Blocks.GRASS_BLOCK) || !lv.getBlockState(q.above(up == 0 ? 1 : 0)).canBeReplaced()) continue;
                was.put(q, lv.getBlockState(q)); set(q, b.defaultBlockState());
            }
            var res = Jobs.order(p, firm(), "data_hall", 0, Looks.number("campus"), 0, AT + 30, AT + W + 30, true, false);
            r.check(name + " still stops the order, with number and name", res.error() != null && res.error().contains("3 x " + b.getName().getString()), res.error());
            was.forEach(this::set);
        }
        void wet() {
            int n = 0;
            for (int x = two.x0b; x <= two.x1b + 3; x++) for (int z = two.z0b; z <= two.z1b; z++) for (int y = two.floorY - 6; y < two.floorY + 20; y++) if (lv.getBlockState(new BlockPos(x, y, z)).is(Blocks.LAVA) || lv.getBlockState(new BlockPos(x, y, z)).is(Blocks.WATER) || lv.getBlockState(new BlockPos(x, y, z)).is(Blocks.BEE_NEST)) n++;
            r.check("no lava, no water and no bee nest in the new hall or beside its wall", n == 0, n);
        }
        void put(BlockPos q, BlockState s) {
            // its spot is bare first
            for (int y = q.getY(); y < q.getY() + 12; y++) if (!his.containsKey(q.atY(y))) set(q.atY(y), Blocks.AIR.defaultBlockState());
            set(q, s); his.put(q, s);
        }

        void tree(int x, int z) {
            int h = hill(x, z);
            for (int y = h + 3; y <= h + 6; y++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                BlockPos q = new BlockPos(x + dx, y, z + dz);
                if (Math.abs(dx) + Math.abs(dz) < 4 && owned(q) && lv.getBlockState(q).isAir()) set(q, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
            }
            for (int y = h + 1; y <= h + 5; y++) set(new BlockPos(x, y, z), Blocks.OAK_LOG.defaultBlockState());
        }

        /** grass grows over bare earth and back by itself */
        static boolean green(BlockState s) { return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT); }
        static boolean natural(BlockState s) { return !s.isAir() && (net.indcomplex.campus.Ground.earth(s) || net.indcomplex.campus.Ground.soft(s)); }

        /** {natural blocks inside, doors not reached, doors, spots at the wall not level, such spots, green ceiling cells}. */
        int[] look(Site s, boolean tell) {
            Map<BlockPos, BlockState> plan = new HashMap<>();
            for (int i = 0; i < s.pos.size(); i++) plan.put(s.pos.get(i), s.state.get(i));
            int in = 0, green = 0, off = 0, spots = 0;
            for (int x = s.x0b; x <= s.x1b; x++) for (int z = s.z0b; z <= s.z1b; z++) for (int y = s.floorY + 1; y < s.floorY + 30; y++) {
                BlockPos q = new BlockPos(x, y, z);
                BlockState now = lv.getBlockState(q);
                if (!his.containsKey(q) && natural(now) && (!plan.containsKey(q) || plan.get(q).getBlock() != now.getBlock())) in++;
                if (Plans.green(now) && Plans.seen(lv.getBlockState(q.below()))) green++;
            }
            for (int x = s.x0b - 3; x <= s.x1b + 3; x++) for (int z = s.z0b - 3; z <= s.z1b + 3; z++) {
                BlockPos q = new BlockPos(x, s.floorY, z);
                if (x >= s.x0b && x <= s.x1b && z >= s.z0b && z <= s.z1b || !owned(q)) continue;
                if (his.keySet().stream().anyMatch(h -> Math.abs(h.getX() - q.getX()) <= 1 && Math.abs(h.getZ() - q.getZ()) <= 1)) continue;
                spots++;
                if (!lv.getBlockState(q).isFaceSturdy(lv, q, Direction.UP) || lv.getBlockState(q.above()).blocksMotion() || lv.getBlockState(q.above(2)).blocksMotion()) { off++; if (tell && off < 6) note("not level: " + q.toShortString() + " " + lv.getBlockState(q) + " under " + lv.getBlockState(q.above()) + lv.getBlockState(q.above(2)) + ", below " + lv.getBlockState(q.below()) + " hill " + hill(x, z)); }
            }
            // on foot from outside: one block up, three down, doors open
            Set<BlockPos> seen = new HashSet<>();
            ArrayDeque<BlockPos> todo = new ArrayDeque<>();
            for (int x : new int[]{s.x0b - 15, s.x0b - 14}) for (int z = s.z0b; z <= s.z1b; z++) if (x > AT) {
                BlockPos q = new BlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                if (seen.add(q)) todo.add(q);
            }
            for (int x = s.x0b; x <= s.x1b; x++) { int z = s.z0b - 14; if (z < AT) break; BlockPos q = new BlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z); if (seen.add(q)) todo.add(q); }
            while (!todo.isEmpty()) {
                BlockPos at = todo.poll();
                for (Direction dir : Direction.Plane.HORIZONTAL) for (int dy = 1; dy >= -3; dy--) {
                    BlockPos q = at.relative(dir).above(dy);
                    if (q.getX() < s.x0b - 18 || q.getX() > s.x1b + 18 || q.getZ() < s.z0b - 18 || q.getZ() > s.z1b + 18) continue;
                    if (q.getX() >= s.x0b && q.getX() <= s.x1b && q.getZ() >= s.z0b && q.getZ() <= s.z1b && lv.getBlockState(at).getBlock() instanceof DoorBlock) continue;   // from outside only
                    if (!walk(q) || !walk(q.above()) || walk(q.below()) || dy > 0 && !walk(at.above(2))) continue;
                    if (seen.add(q)) todo.add(q);
                    break;
                }
            }
            int doors = 0, blind = 0;
            String which = "";
            for (var e : plan.entrySet()) {
                BlockPos q = e.getKey();
                BlockState st = e.getValue();
                boolean truck = GroundWork.truckDoor(st), door = st.getBlock() instanceof DoorBlock;
                if (!truck && !door || q.getY() != s.floorY + 1) continue;
                int w = q.getX() - s.x0b, o = s.x1b - q.getX(), n = q.getZ() - s.z0b, u = s.z1b - q.getZ(), m = Math.min(Math.min(w, o), Math.min(n, u));
                Direction out = m == u ? Direction.SOUTH : m == n ? Direction.NORTH : m == w ? Direction.WEST : Direction.EAST;
                boolean outer = m <= 8;
                for (int i = 1; i <= m && outer; i++) { BlockState t = plan.get(q.relative(out, i)); outer = t == null || !t.blocksMotion() && !(t.getBlock() instanceof DoorBlock); }
                if (!outer) continue;   // a door between two rooms
                doors++;
                boolean ok = door ? seen.contains(q) : Direction.Plane.HORIZONTAL.stream().anyMatch(dir -> seen.contains(q.relative(dir)));
                if (!ok) { blind++; which += q.toShortString() + " "; }
            }
            if (tell && blind > 0) note("doors not reached: " + which);
            return new int[]{in, blind, doors, off, spots, green};
        }
        boolean walk(BlockPos q) {
            BlockState s = lv.getBlockState(q);
            return s.getBlock() instanceof DoorBlock || s.getCollisionShape(lv, q).isEmpty() || s.getCollisionShape(lv, q).max(Direction.Axis.Y) <= 0.2;
        }

        void good(Site s, String name) {
            int[] n = look(s, true);
            r.check(name + ": no natural block inside", n[0] == 0, n[0]);
            r.check(name + ": every door can be reached on foot", n[1] == 0 && n[2] > 0, n[1] + " of " + n[2]);
            r.check(name + ": the strip along the walls is level with the floor", n[3] == 0 && n[4] > 100, n[3] + " of " + n[4]);
            r.check(name + ": no green ceiling", n[5] == 0, n[5]);
            int high = 0;
            String steps = "";
            for (int x = s.x0b - 14; x <= s.x1b + 14; x++) for (int z = s.z0b - 14; z <= s.z1b + 14; z++) for (int[] o : new int[][]{{1, 0}, {0, 1}}) {
                BlockPos q = new BlockPos(x, 0, z), t = new BlockPos(x + o[0], 0, z + o[1]);
                if (!owned(q) || !owned(t) || inside(q) || inside(t) || his.keySet().stream().anyMatch(h -> Math.abs(h.getX() - q.getX()) <= 3 && Math.abs(h.getZ() - q.getZ()) <= 3)) continue;
                int g = grass(x, z), k = grass(x + o[0], z + o[1]);
                if (Math.abs(hill(x, z) - hill(t.getX(), t.getZ())) > 1) continue;   // nature's own step
                if (g != Integer.MIN_VALUE && k != Integer.MIN_VALUE && Math.abs(g - k) > 1 && high++ < 6) steps += x + "," + z + " " + g + "/" + k + "  ";
            }
            r.check(name + ": the land meets it in single steps", high == 0, high + " " + steps);
            int hole = 0;
            for (int x = s.x0b; x <= s.x1b; x++) for (int z = s.z0b; z <= s.z1b; z++) if (lv.getBlockState(new BlockPos(x, s.floorY - 1, z)).isAir() && !his.containsKey(new BlockPos(x, s.floorY - 1, z))) hole++;
            r.check(name + ": no hole under the floor", hole == 0, hole);
        }
        boolean inside(BlockPos q) { for (Site s : new Site[]{one, two}) if (s != null && q.getX() >= s.x0b && q.getX() <= s.x1b && q.getZ() >= s.z0b && q.getZ() <= s.z1b) return true; return false; }
        int grass(int x, int z) {
            int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            Block b = lv.getBlockState(new BlockPos(x, y, z)).getBlock();
            return b == Blocks.GRASS_BLOCK || b == Blocks.DIRT ? y : Integer.MIN_VALUE;
        }

        BlockState[] foreign() {
            List<BlockState> l = new ArrayList<>();
            each((i, q) -> { if (!owned(q)) l.add(lv.getBlockState(q)); });
            return l.toArray(new BlockState[0]);
        }

        static String firm() { for (Catalogue.Firm f : Catalogue.firms()) if (f.facilities()) return f.id(); return ""; }

        /** The place as it stands, for tools/ground_pictures.py; only where the folder indc_ground was made. */
        void write(String name) {
            java.nio.file.Path dir = java.nio.file.Path.of("indc_ground");
            if (!Boolean.getBoolean("indc.groundpictures") && !java.nio.file.Files.isDirectory(dir)) return;
            try {
                java.nio.file.Files.createDirectories(dir);
                Map<BlockPos, BlockState> m = new LinkedHashMap<>();
                each((i, q) -> { if (q.getX() >= AT - 4 && q.getX() < AT + W + 4 && q.getZ() >= AT + 30 && q.getZ() < AT + W + 60 && q.getY() > f0 + 4) m.put(q, lv.getBlockState(q)); });
                BuildlistCheck.write(dir.resolve(name + ".json"), m);
                note("picture " + name + " floor " + (one.floorY - f0 - 5));
            } catch (Exception e) { note("no picture: " + e); }
        }

        void end() {
            GroundWork.trial = null; GroundWork.off = false;
            try {
                ConstructData live = ConstructData.get(lv);
                for (Site s : new ArrayList<>(live.sites.values())) if (ID.equals(s.owner)) { Jobs.cleanup(lv, s); live.sites.remove(s.id); }
                live.setDirty();
                PropertyData.get(lv).deeds.removeAll(List.of(a, b, shared));
                if (order != null) net.indcomplex.campus.CampusCheck.order(r.server, order, false);
                EstateData ed = EstateData.get(r.server);
                for (Claim c : List.of(a, b)) { var s = ed.holding(c.id); if (s != null) ed.sites.values().remove(s); }
                ed.setDirty();
                each((i, q) -> { if (saved[i] != null && lv.getBlockState(q) != saved[i]) set(q, saved[i]); });
                for (int x = AT - OUT >> 4; x <= AT + W + OUT >> 4; x++) for (int z = AT - OUT >> 4; z <= AT + 2 * W + OUT >> 4; z++) lv.setChunkForced(x, z, false);
            } finally { r.done(); }
        }
    }
}
