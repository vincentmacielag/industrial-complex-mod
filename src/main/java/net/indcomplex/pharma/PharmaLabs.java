/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.map.NationMap;
import net.indcomplex.pharma.PharmaWire.Marks;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.indcomplex.underworld.Fac;
import net.indcomplex.underworld.Hot;
import net.indcomplex.underworld.Underworld;
import net.indcomplex.underworld.UwData;
import net.indcomplex.world.Lamps;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Faction drug labs: small shacks with guards, stash crates (street meds + diverted pharma goods), a fence desk and a street dealer. Each is an underworld site of kind "drug_lab". */
public final class PharmaLabs {
    private PharmaLabs() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    public static final int LAB_W = 15, LAB_D = 13;
    private static final Random RNG = new Random();
    static final String[] LAB_FACTIONS = {"sol_negro", "black_ledger", "iron_street", "tidewater"};
    static final int[][] GUARD_POSTS = {{3, 1, 12}, {11, 1, 12}, {7, 1, 0}, {7, 1, 6}};

    public static Marks marks() {
        Marks m = new Marks();
        m.add("dealer", 5, 1, 8, S).add("fence_desk", 9, 1, 8, S);
        m.add("goods_crate", 3, 1, 4, E).add("goods_crate", 3, 1, 6, E).add("goods_crate", 11, 1, 4, W).add("cash_crate", 11, 1, 6, W);
        for (int[] g : GUARD_POSTS) m.add("guard", g[0], g[1], g[2], S, "lab");
        return m;
    }

    public static void shell(Plot p, Fac f) {
        Block floor = Blocks.GRAVEL, wall = Blocks.SPRUCE_PLANKS, base = Blocks.COBBLESTONE;
        p.fill(0, 0, 0, LAB_W - 1, 0, LAB_D - 1, floor);
        p.fill(2, 0, 2, 12, 0, 10, Blocks.SMOOTH_STONE);
        p.walls(2, 1, 2, 12, 4, 10, wall);
        p.walls(2, 1, 2, 12, 1, 10, base);
        p.fill(1, 5, 1, 13, 5, 11, Blocks.DARK_OAK_SLAB); p.fill(2, 5, 2, 12, 5, 10, Blocks.DARK_OAK_PLANKS);
        p.set(7, 6, 5, Blocks.IRON_BARS); p.set(7, 7, 5, Blocks.IRON_BARS); p.set(8, 6, 5, Blocks.IRON_BARS);     // vent stack
        p.air(7, 1, 10); p.air(7, 2, 10); p.door(7, 1, 10, Blocks.SPRUCE_DOOR, S, false);
        for (int x : new int[]{4, 10}) { p.set(x, 2, 10, Blocks.IRON_BARS); p.set(x, 3, 10, Blocks.IRON_BARS); }
        p.fill(2, 3, 6, 2, 3, 7, Blocks.IRON_BARS); p.fill(12, 3, 6, 12, 3, 7, Blocks.IRON_BARS);
        // brewing bench, cauldrons, barrels, tanks
        for (int x = 5; x <= 9; x += 2) { p.set(x, 1, 3, Blocks.SMOOTH_STONE_SLAB); p.set(x, 2, 3, Blocks.BREWING_STAND); }
        p.set(6, 1, 5, Blocks.CAULDRON); p.set(8, 1, 5, Blocks.CAULDRON);
        p.set(4, 1, 3, Blocks.BARREL); p.set(10, 1, 3, Blocks.BARREL);
        p.fill(3, 1, 9, 3, 2, 9, Blocks.IRON_BLOCK); p.set(3, 3, 9, Blocks.GLASS);
        p.set(7, 4, 6, Lamps.ceiling()); p.set(4, 4, 8, Lamps.ceiling()); p.set(10, 4, 8, Lamps.ceiling());
        p.set(7, 4, 11, Lamps.wall(S));
        // yard: chain-link fence with a gate, accent stripe so it reads as that faction's
        for (int x = 0; x < LAB_W; x++) { if (x < 6 || x > 8) { p.set(x, 1, LAB_D - 1, Blocks.IRON_BARS); p.set(x, 2, LAB_D - 1, Blocks.IRON_BARS); } }
        for (int z = 0; z < LAB_D; z++) for (int x : new int[]{0, LAB_W - 1}) { p.set(x, 1, z, Blocks.IRON_BARS); p.set(x, 2, z, Blocks.IRON_BARS); }
        p.fill(2, 4, 10, 12, 4, 10, f.accent() == null ? Blocks.GRAY_CONCRETE : f.accent());
        p.set(1, 1, 11, Blocks.BARREL); p.set(13, 1, 11, Blocks.BARREL); p.set(12, 1, 12, Blocks.COBWEB.defaultBlockState());
    }

    /** Template choice per nation: jungle lab in verdant, the desert lab everywhere else (until the harbour / town back-room labs are drawn). */
    static String[] labTemplate(String nation) {
        if ("verdant".equals(nation) && net.indcomplex.world.Arch.landmarkSize("verdant", "pharma_lab_jungle") != null) return new String[]{"verdant", "pharma_lab_jungle"};
        if (net.indcomplex.world.Arch.landmarkSize("dust_reckoning", "pharma_lab_desert") != null) return new String[]{"dust_reckoning", "pharma_lab_desert"};
        return null;
    }
    public static int[] labSize(String nation) { String[] t = labTemplate(nation); if (t == null) return new int[]{LAB_W, LAB_D}; return net.indcomplex.world.Arch.landmarkSize(t[0], t[1]); }

    /** Template marks (world space) -> lab function marks. */
    static List<PharmaWire.WMark> labMarks(net.indcomplex.world.Arch.Placed pl) {
        List<PharmaWire.WMark> o = new ArrayList<>();
        BlockPos stash = null;
        for (var m : pl.marks()) {
            Direction f = m.facing() == null ? S : m.facing();
            switch (m.kind()) {
                case "dealer" -> { o.add(new PharmaWire.WMark("dealer", m.pos(), f, "")); o.add(new PharmaWire.WMark("fence_desk", m.pos().relative(f.getClockWise()), f, "")); }
                case "clerk" -> o.add(new PharmaWire.WMark("guard", m.pos(), f, "lab"));
                case "stash" -> { stash = m.pos(); o.add(new PharmaWire.WMark("goods_crate", m.pos(), f, "")); }
                default -> { }
            }
        }
        if (stash != null) { o.add(new PharmaWire.WMark("goods_crate", stash.relative(S.getClockWise()), S, "")); o.add(new PharmaWire.WMark("cash_crate", stash.relative(S.getCounterClockWise()), S, "")); }
        if (pl.door() != null) { o.add(new PharmaWire.WMark("guard", pl.door().north(2), S, "lab")); }
        return o;
    }

    /** Build a drug lab for faction f; (ox, oy, oz) = lowest corner of the lot, oy = ground. nation picks the template. */
    public static UwData.Site build(ServerLevel lv, Fac f, int ox, int oy, int oz) { return build(lv, f, ox, oy, oz, null); }
    public static UwData.Site build(ServerLevel lv, Fac f, int ox, int oy, int oz, String nation) {
        UwData data = UwData.get(lv.getServer());
        Plot p = new Plot(lv, ox, oy, oz, 0, BlockPos.asLong(ox, oy, oz));
        UwData.Site s = new UwData.Site();
        Random r = new Random(BlockPos.asLong(ox, oy, oz));
        s.id = data.newId(); s.faction = f.id(); s.tier = 1; s.kind = "drug_lab"; s.city = false;
        String[] tp = labTemplate(nation);
        int W = LAB_W, D = LAB_D;
        boolean done = false;
        if (tp != null) {
            int[] sz = net.indcomplex.world.Arch.landmarkSize(tp[0], tp[1]); W = sz[0]; D = sz[1];
            p.fill(0, 0, 0, W - 1, 0, D - 1, Blocks.GRAVEL);
            var put = (net.indcomplex.world.Arch.Put) (x, y, z, st) -> p.ops.add(new Plot.Op(new BlockPos(x, y, z), st, null));
            var pl = net.indcomplex.world.Arch.landmark(put, tp[0], tp[1], ox, oy, oz, S);
            if (pl != null) {
                net.indcomplex.world.Blend.queue(lv, new net.indcomplex.world.Blend.Spec("pharma_lab_" + ox + "_" + oz, ox, oz, ox + W - 1, oz + D - 1, oy).width(5, 32).seed(ox * 31L + oz));   // grade the land round the lab
                PharmaWire.wireWorld(p, labMarks(pl), "uw_site_" + s.id, pos -> {
                    UwData.Crate c = new UwData.Crate(); c.pos = pos.asLong(); s.crates.add(c);
                });
                for (var m : pl.marks()) if (m.kind().equals("stash")) { long k = m.pos().relative(S.getCounterClockWise()).asLong(); for (UwData.Crate c : s.crates) if (c.pos == k) c.cash = true; }
                done = true;
            }
        }
        if (!done) {
            shell(p, f);
            PharmaWire.wire(p, marks(), "uw_site_" + s.id, pos -> { UwData.Crate c = new UwData.Crate(); c.pos = pos.asLong(); s.crates.add(c); });
            for (PharmaWire.Mark m : marks().of("cash_crate")) { long k = p.wp(m.x(), m.y(), m.z()).asLong(); for (UwData.Crate c : s.crates) if (c.pos == k) c.cash = true; }
            // BLEND: fallback shell
            W = LAB_W; D = LAB_D;
        }
        s.centre = new BlockPos(ox + W / 2, oy + 1, oz + D / 2).asLong(); s.radius = 11;
        s.goodsPot = 24000 + r.nextInt(14000); s.cashPot = 3000 + r.nextInt(2500);
        s.guards = 0;   // underworld leaves guards alone; PharmaLabs.upkeep tops them up
        s.name = f.name() + " drug lab";
        data.sites.add(s); data.setDirty();
        PharmaData pd = PharmaData.get(lv.getServer()); pd.labs.add(s.id); pd.setDirty();
        BoundingBox box = new BoundingBox(ox - 1, oy - 3, oz - 1, ox + W, oy + 16, oz + D);
        Hooks.reservedAreas.add(box);
        PharmaData.Placed pl2 = new PharmaData.Placed(); pl2.kind = "lab"; pl2.centre = s.centre; pl2.hasBox = true;
        pl2.box = new int[]{box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()}; pd.placed.add(pl2);
        Builder.submit(lv, p, box);
        IndComplex.LOG.info("pharma: {} at {} {} {} ({})", s.name, ox, oy, oz, tp != null && done ? tp[1] : "shell");
        return s;
    }

    // ------------------------------------------------------------------ loot
    public static List<ItemStack> loot(Fac f, long val, Random rnd) {
        List<ItemStack> out = new ArrayList<>();
        long sum = 0; String from = f == null ? "" : f.id();
        for (int i = 0; i < 9 && sum < val; i++) {
            int roll = rnd.nextInt(10);
            if (roll < 5) {
                String id = Meds.STREET.get(rnd.nextInt(Meds.STREET.size())); int n = 1 + rnd.nextInt(3);
                out.add(new ItemStack(Meds.ITEMS.get(id).get(), n)); sum += Meds.PRICE.get(id) * n;
            } else if (roll < 8) { out.add(Hot.make("rx_stock", 1 + rnd.nextInt(2), from)); sum += 1800 * (out.get(out.size() - 1).getCount()); }
            else { out.add(Hot.make("pharma", 1, from)); sum += 4800; }
        }
        if (out.isEmpty()) out.add(Hot.make("rx_stock", 1, from));
        return out;
    }

    // ------------------------------------------------------------------ street dealer
    static void openDealer(ServerPlayer sp, BlockPos pos) {
        UwData d = UwData.get(sp.getServer());
        UwData.Site s = d.siteNear(pos, 40);
        if (s == null || !"drug_lab".equals(s.kind)) { sp.displayClientMessage(Component.literal("\"I don't know you.\"").withStyle(ChatFormatting.GRAY), true); return; }
        Underworld.discover(sp, s);
        int st = Underworld.standing(sp, s.faction);
        if (st < -14) { sp.displayClientMessage(Component.literal("\"Not selling to you. Get lost.\" (standing " + st + ": you need to be at least neutral)").withStyle(ChatFormatting.RED), true); return; }
        Hooks.openMarket.open(sp, "street_dealers", true);
    }

    // ------------------------------------------------------------------ upkeep + placement
    static void upkeep(MinecraftServer srv, ServerLevel lv) {
        PharmaData pd = PharmaData.get(srv); UwData d = UwData.get(srv);
        for (UwData.Site s : d.sites) {
            if (!"drug_lab".equals(s.kind) || !pd.labs.contains(s.id)) continue;
            BlockPos c = s.pos();
            if (!ChunkGate.has(lv, c)) continue;
            boolean near = false; for (ServerPlayer p : lv.players()) if (p.distanceToSqr(c.getX(), c.getY(), c.getZ()) < 90 * 90) near = true;
            if (!near) continue;
            String tag = "uw_site_" + s.id;
            int have = lv.getEntitiesOfClass(SecurityGuard.class, new AABB(c).inflate(s.radius + 16, 14, s.radius + 16), g -> g.getTags().contains(tag) && g.isAlive()).size();
            if (have >= 3 || s.nextRestock > lv.getGameTime() && have > 0) continue;
            int[][] yard = {{-5, 8}, {5, 8}, {0, 9}, {-8, 2}, {8, 2}};   // outside the lab, centre-relative; y from the real ground
            List<int[]> posts = new ArrayList<>(Arrays.asList(yard)); Collections.shuffle(posts, RNG);
            for (int i = 0; i < posts.size() && have < 4; i++, have++) {
                int gx = c.getX() + posts.get(i)[0], gz = c.getZ() + posts.get(i)[1];
                BlockPos q = new BlockPos(gx, lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz), gz);
                try { var e = net.indcomplex.security.LooseGuards.spawn(lv, q, "lab"); if (e != null) e.addTag(tag); } catch (Exception ignored) { }
            }
        }
        if (Builder.pending() <= 1) try { placeNear(srv, lv, pd, d); } catch (Exception ex) { IndComplex.LOG.warn("pharma: lab placement failed", ex); }
    }

    private static void placeNear(MinecraftServer srv, ServerLevel lv, PharmaData pd, UwData d) {
        for (ServerPlayer pl : lv.players()) {
            if (pl.isSpectator()) continue;
            int labsNear = 0; BlockPos pp = pl.blockPosition();
            for (UwData.Site s : d.sites) if ("drug_lab".equals(s.kind)) { double dx = s.pos().getX() - pp.getX(), dz = s.pos().getZ() - pp.getZ(); if (dx * dx + dz * dz < 600.0 * 600.0) labsNear++; }
            if (labsNear >= 2) continue;
            double ang = RNG.nextDouble() * Math.PI * 2, dist = 70 + RNG.nextDouble() * 60;
            int cx = (int) Math.round(pl.getX() + Math.cos(ang) * dist), cz = (int) Math.round(pl.getZ() + Math.sin(ang) * dist);
            if (NationMap.active(lv)) {
                for (NationMap.Site st : NationMap.get().sites) if (Math.hypot(st.x() - cx, st.z() - cz) - Math.max(st.w(), st.d()) / 2.0 < 100) return;
                if (nearLine(lv, cx, cz, 45)) return;
            }
            String nation0 = Hooks.nationAt.at(lv, new BlockPos(cx, lv.getSeaLevel(), cz)); int[] lsz = labSize(nation0); final int LW = lsz[0], LD = lsz[1];
            int ox = cx - LW / 2, oz = cz - LD / 2;
            for (int a = (ox - 4) >> 4; a <= (ox + LW + 4) >> 4; a++) for (int b = (oz - 4) >> 4; b <= (oz + LD + 4) >> 4; b++) if (!ChunkGate.hasChunk(lv, a, b)) return;
            for (UwData.Site s : d.sites) { double dx = s.pos().getX() - cx, dz = s.pos().getZ() - cz; if (dx * dx + dz * dz < 160.0 * 160.0) return; }
            BoundingBox fp = new BoundingBox(ox - 2, lv.getMinBuildHeight(), oz - 2, ox + LW + 2, lv.getMaxBuildHeight(), oz + LD + 2);
            if (Hooks.reserved(fp) || net.indcomplex.core.Planned.onLand(fp) || net.indcomplex.core.Planned.taken(lv, fp) || net.indcomplex.underworld.KeepOut.near(lv, fp)) return;
            Integer by = PharmaBuild.groundMedian(lv, ox, oz, LW, LD, 3);
            if (by == null) return;
            String nation = nation0;
            List<Fac> cands = new ArrayList<>();
            for (String id : LAB_FACTIONS) { Fac f = Fac.get(id); if (f == null) continue; if (nation != null) for (String h : f.home()) if (h.equals(nation)) cands.add(f); }
            if (cands.isEmpty()) for (String id : LAB_FACTIONS) if (Fac.get(id) != null) cands.add(Fac.get(id));
            build(lv, cands.get(RNG.nextInt(cands.size())), ox, by, oz, nation);
            return;
        }
    }

    static boolean nearLine(ServerLevel lv, int x, int z, int r) {
        NationMap m = NationMap.get();
        for (var lines : List.of(m.roads, m.rails())) for (NationMap.Line l : lines) {
            int[][] pts = l.pts(); if (pts == null) continue;
            for (int i = 0; i + 1 < pts.length; i++) {
                int[] a = pts[i], b = pts[i + 1];
                if (Math.max(a[0], b[0]) < x - r || Math.min(a[0], b[0]) > x + r || Math.max(a[1], b[1]) < z - r || Math.min(a[1], b[1]) > z + r) continue;
                double dx = b[0] - a[0], dz = b[1] - a[1], len2 = dx * dx + dz * dz;
                double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / len2));
                double px = a[0] + t * dx - x, pz = a[1] + t * dz - z;
                if (px * px + pz * pz < (double) r * r) return true;
            }
        }
        return false;
    }
}
