/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.living.town;

import java.util.ArrayList;
import java.util.List;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.TownNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.phys.AABB;

/** "/indc check living_town": the plan of every place, and on a flat test world a whole place built on uneven ground. */
final class LivingTownCheck {
    private LivingTownCheck() {}

    private static final int X = 3000, Z = 3000;

    private static LivingLayout.Item shift(LivingLayout.Item i, int x, int z) {
        int[] f = i.full();
        return new LivingLayout.Item(i.type(), i.x0() - x, i.z0() - z, i.x1() - x, i.z1() - z,
                new int[]{f[0] - x, f[1] - z, f[2] - x, f[3] - z}, i.rot(), i.ox() - x, i.oz() - z, i.cross());
    }

    static void init() {
        Checks.add("living_town", r -> {
            if (!Lanes.on(LivingTowns.LANE)) { r.check("lane off, nothing to check", true); r.done(); return; }
            for (int n = 0; n < 64; n++) {
                boolean market = n % 2 == 1;
                int ox = n / 2 * 977, oz = n / 2 * 331;
                List<LivingLayout.Item> items = LivingLayout.town(ox, oz, market).stream()
                        .map(i -> shift(i, ox, oz)).toList();
                List<String> bad = new ArrayList<>();
                for (int i = 0; i < items.size(); i++) {
                    int[] a = items.get(i).full();
                    for (int j = i + 1; j < items.size(); j++) if (LivingLayout.overlap(a, items.get(j).full())) bad.add(i + "/" + j);
                    if (LivingLayout.overlap(a, new int[]{-48, -3, 48, 3}) || LivingLayout.overlap(a, new int[]{-3, -48, 3, 48})) bad.add(i + " on a street");
                    if (a[0] < -52 || a[1] < -52 || a[2] > 52 || a[3] > 52) bad.add(i + " outside");
                }
                if (n < 2 || !bad.isEmpty()) r.check("town plan " + (market ? "market" : "port") + " " + n + ": no plot on another, on a street or outside", bad.isEmpty(), bad);
            }
            List<String> bad = new ArrayList<>();
            for (LivingTowns.Place p : LivingTowns.places()) {
                if (p.towns().size() != 2 || p.lots().size() != 16 || p.steps() > 64) bad.add(p.id() + " towns " + p.towns().size() + " lots " + p.lots().size());
                for (LivingTowns.Lot l : p.lots()) {
                    int[] h = LivingTowns.homeBox(l);
                    if (l.ready() && (h[0] < l.box()[0] || h[2] > l.box()[2] || h[3] > l.box()[3])) bad.add(l.id() + " house larger than its lot");
                    if (LivingTowns.price(p.nation(), l) <= 0) bad.add(l.id() + " no price");
                }
            }
            r.check("places in living.json (" + LivingTowns.places().size() + "): two towns, sixteen lots, houses fit", bad.isEmpty(), bad);

            ServerLevel lv = r.server.overworld();
            if (!(lv.getChunkSource().getGenerator() instanceof FlatLevelSource)) { r.check("not a flat test world: nothing is built here", true); r.done(); return; }
            build(r, lv);
        });
    }

    private static void build(Checks.Report r, ServerLevel lv) {
        List<LivingTowns.Lot> lots = new ArrayList<>();
        int[][] size = {{16, 18}, {20, 24}, {28, 28}};
        int x = X + 80;          // the lots stand in a row east of the town
        for (int i = 0; i < 6; i++) {
            int s = i % 3;
            lots.add(new LivingTowns.Lot("lot_check_" + i, new int[]{x, Z - 40, x + size[s][0] - 1, Z - 40 + size[s][1] - 1}, i < 3, i % 4, s));
            x += size[s][0] + 6;
        }
        LivingTowns.Place pl = new LivingTowns.Place("check_" + lv.getGameTime(), "sunreach", List.of(new LivingTowns.Town(X, Z, false)), lots);
        int east = x;
        for (int cx = (X - 64) >> 4; cx <= east >> 4; cx++) for (int cz = (Z - 64) >> 4; cz <= (Z + 64) >> 4; cz++) lv.setChunkForced(cx, cz, true);
        r.after(100, () -> {
            // uneven ground: a two step rise east of the crossing
            int g = Builder.ground(lv, X, Z);
            for (int bx = X + 20; bx <= X + 52; bx++) for (int bz = Z - 52; bz <= Z + 52; bz++)
                for (int y = 1; y <= (bx < X + 34 ? 2 : 4); y++) lv.setBlock(new BlockPos(bx, g + y, bz), Blocks.DIRT.defaultBlockState(), 2);
            step(r, lv, pl, g, east, 0);
        });
    }

    private static void step(Checks.Report r, ServerLevel lv, LivingTowns.Place pl, int g, int east, int tries) {
        long done = LivingTowns.State.of(r.server).data.getCompound(pl.key()).getLong("done") | LivingTowns.refused(pl);
        if (Builder.pending() == 0 && !LivingTowns.register(lv)) {
            int i = 0;
            while (i < pl.steps() && (done >>> i & 1) != 0) i++;
            if (i < pl.steps()) LivingTowns.run(lv, pl, i);
            else { r.after(100, () -> finish(r, lv, pl, g, east)); return; }
        }
        if (tries > 1500) { r.check("the place was built within five minutes", false, Long.toBinaryString(done)); finish(r, lv, pl, g, east); return; }
        r.after(4, () -> step(r, lv, pl, g, east, tries + 1));
    }

    private static void finish(Checks.Report r, ServerLevel lv, LivingTowns.Place pl, int g, int east) {
        r.check("no plot was refused", LivingTowns.refused(pl) == 0, Long.toBinaryString(LivingTowns.refused(pl)));
        int people = lv.getEntitiesOfClass(TownNpc.class, new AABB(X - 60, g - 5, Z - 60, X + 60, g + 30, Z + 60)).size();
        r.check("residents and shop staff live in the town", people >= 8, people);
        int street = 0, gaps = 0;
        for (int bx = X - 46; bx <= X + 46; bx++) {
            int at = Integer.MIN_VALUE;
            for (int y = g + 8; y >= g - 2; y--) if (!lv.getBlockState(new BlockPos(bx, y, Z)).isAir()) { at = y; break; }
            if (street != 0 && Math.abs(at - street) > 1) gaps++;
            street = at;
        }
        r.check("the street climbs the rise one block at a time", gaps == 0, gaps);
        PropertyData pd = PropertyData.get(r.server.overworld());
        int sale = 0, bare = 0;
        List<Claim> mine = new ArrayList<>();
        for (Claim c : pd.exts) if (c.key.startsWith("lot_check_")) { mine.add(c); if (c.land) bare++; else sale++; }
        r.check("three ready houses and three bare lots are on sale", sale == 3 && bare == 3, sale + " built, " + bare + " bare");
        boolean cheaper = true;
        for (int s = 0; s < 3; s++) cheaper &= LivingTowns.price(pl.nation(), pl.lots().get(3 + s)) < LivingTowns.price(pl.nation(), pl.lots().get(s));
        r.check("bare land costs less than the house of the same size", cheaper);
        pd.exts.removeAll(mine);
        pd.setDirty();
        for (int cx = (X - 64) >> 4; cx <= east >> 4; cx++) for (int cz = (Z - 64) >> 4; cz <= (Z + 64) >> 4; cz++) lv.setChunkForced(cx, cz, false);
        r.done();
    }
}
