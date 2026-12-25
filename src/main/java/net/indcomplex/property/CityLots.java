/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.indcomplex.IndComplex;
import net.indcomplex.factions.FactionData;
import net.indcomplex.world.plan.Plan;
import net.indcomplex.world.plan.PlanBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;

public final class CityLots {
    private CityLots() {}
    /** Register the extra lots of one plan town. rot/size/seed/x0/z0/baseY exactly as Factions.place used them. */
    public static int apply(ServerLevel lv, String nation, Plan plan, int cx, int cz, int x0, int baseY, int z0, int size, Rotation rot, String region) {
        if (plan == null) return 0;
        int n = 0, k = 0;
        PropertyData d = PropertyData.get(lv.getServer().overworld());
        for (Plan.Bld b : plan.buildings) {
            if (b.sale() || !b.func().isEmpty() || !b.shop().isEmpty()) continue;
            String kind = b.use().equals("shop") ? "shop" : b.use().equals("office") ? "office" : null;
            if (kind == null) continue;
            int[] wd = PlanBuilder.sizeOf(nation, b);
            Direction f = PlanBuilder.dirOf(b.front());
            boolean ns = f.getAxis() == Direction.Axis.Z;
            int ex = ns ? wd[0] : wd[1], ez = ns ? wd[1] : wd[0];
            int lx0 = b.x(), lz0 = b.z(), lx1 = b.x() + ex - 1, lz1 = b.z() + ez - 1;
            BlockPos a = pos(x0, baseY, z0, size, rot, lx0, 0, lz0), c = pos(x0, baseY, z0, size, rot, lx1, 9, lz1);
            // the FOR SALE board: one block out from the front wall, beside the door (a corner of the facade)
            int sx = f == Direction.EAST ? lx1 + 1 : f == Direction.WEST ? lx0 - 1 : lx0 + 1;
            int sz = f == Direction.SOUTH ? lz1 + 1 : f == Direction.NORTH ? lz0 - 1 : lz0 + 1;
            BlockPos sign = pos(x0, baseY, z0, size, rot, sx, 1, sz);
            String id = nation + "_" + cx + "_" + cz + "_b" + (k++);
            boolean isNew = d.exts.stream().noneMatch(q -> q.key.equals(id));
            long cost = LotPrice.of(nation, kind, wd[0] * wd[1], LotPrice.BUILT);
            Claim old = d.exts.stream().filter(q -> q.key.equals(id)).findFirst().orElse(null);
            if (old != null && old.owner != null) {   // an owned lot keeps everything its owner bought, price included
                IndComplex.LOG.info("lots: {} is owned by {}: left alone (would be {} at ${}, is {} at ${})", id, old.ownerName, kind, cost, old.lotKind, old.price);
                continue;
            }
            if (old != null && !old.lotKind.equals(kind)) { old.lotKind = kind; d.setDirty(); }
            PropertyExt.register(lv, id, a, c, kind, cost, region);
            PropertyExt.building(lv, id, Math.abs(c.getX() - a.getX()) + 1, Math.abs(c.getZ() - a.getZ()) + 1);   // bigger than the claim only where it could not grow
            if (isNew) for (Claim q : d.exts) if (q.key.equals(id)) { q.signPos = sign.asLong(); q.presetSign = true; d.setDirty(); n++; }
        }
        return n;
    }

    static void grow(ServerLevel lv, String nation, Plan plan, int x0, int baseY, int z0, int size, Rotation rot, int[] tally) {
        if (plan == null) return;
        PropertyData d = PropertyData.get(lv.getServer().overworld());
        for (Plan.Bld b : plan.buildings) {
            boolean city = !b.sale() && b.func().isEmpty() && b.shop().isEmpty() && (b.use().equals("shop") || b.use().equals("office"));
            if (!b.sale() && !city) continue;
            int[] was = PlanBuilder.sizeOf("tarnfell", b);
            Direction f = PlanBuilder.dirOf(b.front());
            if (city && f.getAxis() != Direction.Axis.Z) was = new int[]{was[1], was[0]};   // house lots were never turned
            int[] now = PlanBuilder.lotSize(nation, b);
            int[] o = box(x0, baseY, z0, size, rot, b.x(), b.z(), was), n = box(x0, baseY, z0, size, rot, b.x(), b.z(), now);
            if (java.util.Arrays.equals(o, n)) continue;
            Claim c = null;
            for (Claim q : d.exts) if (q.x0 == o[0] && q.z0 == o[1] && q.x1 == o[2] && q.z1 == o[3]) { c = q; break; }
            if (c == null) continue;
            if (c.owner != null && !(n[0] <= o[0] && n[1] <= o[1] && n[2] >= o[2] && n[3] >= o[3])) {
                tally[2]++; IndComplex.LOG.info("lot sizes: sold lot {} left as it is (the real building is narrower one way: {}x{} for {}x{})", c.key, n[2] - n[0] + 1, n[3] - n[1] + 1, o[2] - o[0] + 1, o[3] - o[1] + 1);
                continue;
            }
            Claim hit = overlap(d, c, n);
            if (hit != null) { tally[3]++; IndComplex.LOG.warn("lot sizes: {} not grown, it would overlap {} {}", c.key, hit.kind, hit.kind == Claim.Kind.EXT ? hit.key : "#" + hit.id); continue; }
            c.x0 = n[0]; c.z0 = n[1]; c.x1 = n[2]; c.z1 = n[3];
            tally[0]++;
            if (c.owner != null) { tally[1]++; IndComplex.LOG.info("lot sizes: sold lot {} grown to the whole building", c.key); }
            else if (city && c.presetSign) {
                int[] wd = PlanBuilder.lotSize(nation, b);
                int lx1 = b.x() + wd[0] - 1, lz1 = b.z() + wd[1] - 1;
                int sx = f == Direction.EAST ? lx1 + 1 : f == Direction.WEST ? b.x() - 1 : b.x() + 1;
                int sz = f == Direction.SOUTH ? lz1 + 1 : f == Direction.NORTH ? b.z() - 1 : b.z() + 1;
                BlockPos sign = pos(x0, baseY, z0, size, rot, sx, 1, sz), old = BlockPos.of(c.signPos);
                if (!sign.equals(old)) {
                    if (c.signPlaced) {   // take the old board down, PropertyExt.tick puts the new one up
                        lv.getChunk(old.getX() >> 4, old.getZ() >> 4);
                        if (lv.getBlockState(old).is(Property.FOR_SALE_SIGN.get())) lv.setBlock(old, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        c.signPlaced = false;
                    }
                    c.signPos = sign.asLong();
                }
            }
            d.setDirty();
        }
    }
    private static int[] box(int x0, int y, int z0, int size, Rotation rot, int lx, int lz, int[] wd) {
        BlockPos a = pos(x0, y, z0, size, rot, lx, 0, lz), c = pos(x0, y, z0, size, rot, lx + wd[0] - 1, 0, lz + wd[1] - 1);
        return new int[]{Math.min(a.getX(), c.getX()), Math.min(a.getZ(), c.getZ()), Math.max(a.getX(), c.getX()), Math.max(a.getZ(), c.getZ())};
    }
    private static Claim overlap(PropertyData d, Claim self, int[] b) {
        for (java.util.Collection<Claim> l : java.util.List.of(d.lots.values(), d.deeds, d.exts))
            for (Claim q : l) if (q != self && q.x0 <= b[2] && b[0] <= q.x1 && q.z0 <= b[3] && b[1] <= q.z1) return q;
        return null;
    }
    /** How many pairs of claims share a column (0 is right). */
    private static int overlaps(PropertyData d) {
        java.util.List<Claim> all = new java.util.ArrayList<>(d.lots.values()); all.addAll(d.deeds); all.addAll(d.exts);
        int n = 0;
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++) { Claim a = all.get(i), q = all.get(j); if (a.x0 <= q.x1 && q.x0 <= a.x1 && a.z0 <= q.z1 && q.z0 <= a.z1) n++; }
        return n;
    }

    static BlockPos pos(int wx, int wy, int wz, int s, Rotation rot, int x, int y, int z) {
        int X = wx + switch (rot) { case NONE -> x; case CLOCKWISE_90 -> s - 1 - z; case CLOCKWISE_180 -> s - 1 - x; case COUNTERCLOCKWISE_90 -> z; };
        int Z = wz + switch (rot) { case NONE -> z; case CLOCKWISE_90 -> x; case CLOCKWISE_180 -> s - 1 - z; case COUNTERCLOCKWISE_90 -> s - 1 - x; };
        return new BlockPos(X, wy + y, Z);
    }

    static int startTicks = -1;
    /** Ten seconds after the server starts (the map and faction data are loaded by then). */
    static void tick(MinecraftServer s) {
        if (startTicks < 0 || ++startTicks < 200) return;
        startTicks = -1;
        long t0 = System.nanoTime(); retrofit(s);
        long t1 = System.nanoTime(); PlotDistricts.registerAll(s);
        long t2 = System.nanoTime(); net.indcomplex.factions.Estate.swapOld(s);
        long t3 = System.nanoTime(); PadLots.swapOld(s, (n, k, a) -> LotPrice.of(n, k, a, LotPrice.BUILT));
        long t4 = System.nanoTime(); PropertyExt.reprice(s);
        long t5 = System.nanoTime();
        net.indcomplex.IndComplex.LOG.info("perf: lot start-up pass ms: retrofit {}, districts {}, estates {}, pads {}, prices {}",
                (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000, (t3 - t2) / 1_000_000, (t4 - t3) / 1_000_000, (t5 - t4) / 1_000_000);
    }

    public static void retrofit(MinecraftServer server) {
        try {
            if (!net.indcomplex.map.NationMap.mapMode) return;
            ServerLevel ow = server.overworld();
            FactionData fd = FactionData.get(ow);
            int sites = 0, added = 0;
            int[] tally = new int[4];
            int before = overlaps(PropertyData.get(ow));
            for (FactionData.Site s : new java.util.ArrayList<>(fd.sites)) {
                net.indcomplex.map.NationMap.Site ms = net.indcomplex.map.NationMap.get().siteAt(s.x(), s.z(), 2);
                if (ms == null) continue;
                String findKind; int size;
                if (ms.kind().equals("capital")) { findKind = "capital"; size = net.indcomplex.factions.Factions.citySize(); }
                else if (ms.kind().equals("town")) { findKind = "town"; size = net.indcomplex.factions.Factions.townSize(); }
                else continue;
                long seed = (long) s.x() * 341873128712L + s.z() * 132897987541L + s.nation().hashCode();
                Plan plan = PlanBuilder.find(s.nation(), findKind, size, seed, PlanBuilder.mapHarbour(s.x(), s.z()));
                Rotation rot = net.indcomplex.factions.Factions.rotOf(ms.rot());
                grow(ow, s.nation(), plan, s.x() - size / 2, s.y(), s.z() - size / 2, size, rot, tally);
                added += apply(ow, s.nation(), plan, s.x(), s.z(), s.x() - size / 2, s.y(), s.z() - size / 2, size, rot, s.nation());
                sites++;
            }
            IndComplex.LOG.info("lot sizes: {} claims grown to their building ({} of them sold), {} sold left, {} left for overlap; overlapping claim pairs {} before, {} after", tally[0], tally[1], tally[2], tally[3], before, overlaps(PropertyData.get(ow)));
            IndComplex.LOG.info("city lots: checked {} built towns, {} new shop/workshop lots", sites, added);
            long day = net.indcomplex.core.Days.of(ow);
            IndComplex.LOG.info("market check: sedan sold online={} backpack={}", net.indcomplex.economy.Catalog.sells("roadline_motors", "indcomplex:car_sedan", day), net.indcomplex.economy.Catalog.sells("trailhead_outfitters", "indcomplex:backpack", day));
        } catch (Exception e) { IndComplex.LOG.warn("city lots retrofit failed", e); }
    }
}
