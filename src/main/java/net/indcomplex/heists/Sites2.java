/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.indcomplex.IndComplex;
import net.indcomplex.world.B;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerLevel;

import java.util.Locale;

/** Which design goes where, and the nation-specific names. */
public final class Sites2 {
    private Sites2() {}

    static void place(Heists.Pending p) {
        HeistData d = HeistData.get(p.lv().getServer());
        String n = p.nation();
        switch (p.kind()) {
            case "capital" -> {
                String key = "bank:" + n + ":capital:" + p.centre().getX() + "," + p.centre().getZ();
                boolean again = false;
                if (!d.keys.contains(key)) {
                    Design bank = bankFor(n);
                    int sq = Math.max(bank.sx(), bank.sz());
                    if (!siteLot(p, key, bank, sq, 10, 150, "bank")) again = true;
                }
                String ckey = "casino:" + n + ":" + p.centre().getX() + "," + p.centre().getZ();
                if ((n.equals("valemont") || n.equals("red_mesa")) && !d.keys.contains(ckey)) {
                    Design cas = n.equals("valemont") ? Casinos.valemont() : Casinos.redMesa();
                    int sq = Math.max(cas.sx(), cas.sz());
                    if (!siteLot(p, ckey, cas, sq, 88, 190, "casino")) again = true;
                }
                if (again) Heists.PENDING.add(p);
            }
            case "town", "port" -> {
                String key = "branch:" + n + ":" + p.centre().getX() + "," + p.centre().getZ();
                if (d.keys.contains(key)) return;
                Design b = branchFor(n, p.kind().equals("port"));
                int sq = Math.max(b.sx(), b.sz());
                Lots.Lot lot = Lots.find(p.lv(), p.centre(), sq, sq, 6, Math.max(20, p.radius()), Jobs.claimed, 3, false);
                if (lot == null) lot = Lots.find(p.lv(), p.centre(), sq, sq, 4, Math.max(40, p.radius() + 15), Jobs.claimed, 7, false);
                if (lot == null) lot = Lots.find(p.lv(), p.centre(), sq, sq, 4, Math.max(60, p.radius() + 30), Jobs.claimed, 14, false);
                if (lot == null) IndComplex.LOG.warn("heists: no branch lot found near {} {}", n, p.kind());
                else Jobs.queue(p.lv(), b, lot, sq, n, b.title(), key);
            }
            default -> { }
        }
    }

    private static final java.util.Map<String, Integer> STAGE = new java.util.HashMap<>();
    private static final java.util.Map<String, Long> SINCE = new java.util.HashMap<>();
    /** true = finished (placed or given up); false = look again later. */
    private static boolean siteLot(Heists.Pending p, String key, Design d, int sq, int minR, int maxR0, String what) {
        ServerLevel lv = p.lv();
        long now = lv.getServer().getTickCount();
        int st = STAGE.getOrDefault(key, 0);
        int cx = p.centre().getX(), cz = p.centre().getZ();
        int R = (st == 0 ? maxR0 : maxR0 + 100) + sq / 2 + 12;
        SINCE.putIfAbsent(key, now);
        boolean ready = net.indcomplex.core.ChunkGate.ready(lv, cx - R, cz - R, cx + R, cz + R);
        if (!ready && now - SINCE.get(key) < 2400) return false;
        // {slope, radius, 1 = keep off shore edges}; the last pass drops that rule: a bank by the water beats a capital without one
        int[][] passes = st == 0 ? new int[][]{{3, maxR0, 1}} : new int[][]{{6, maxR0 + 50, 1}, {14, maxR0 + 100, 1}, {14, maxR0 + 100, 0}};
        java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> taken = new java.util.ArrayList<>(Jobs.claimed);
        taken.addAll(owned(lv, cx, cz, maxR0 + 100 + sq));
        for (int i = 0; i < passes.length; i++) {
            Lots.Lot lot = Lots.find(lv, p.centre(), sq, sq, minR, passes[i][1], taken, passes[i][0], passes[i][2] == 1);
            if (lot != null) {
                IndComplex.LOG.info("heists: {} placed for {} capital at {},{} (search {} slope<={} radius<={})", what, p.nation(), lot.wx(), lot.wz(), st == 0 ? 1 : i + 2, passes[i][0], passes[i][1]);
                Jobs.queue(lv, d, lot, sq, p.nation(), d.title(), key);
                return true;
            }
        }
        if (st == 0) { STAGE.put(key, 1); SINCE.put(key, now); return false; }
        IndComplex.LOG.warn("heists: no {} lot found near {} capital", what, p.nation());
        return true;
    }

    /** Land a player owns is never built on (matters when a bank is added to a world that is already being played). */
    private static java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> owned(ServerLevel lv, int cx, int cz, int r) {
        java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> out = new java.util.ArrayList<>();
        if (lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) return out;
        net.indcomplex.property.PropertyData d = net.indcomplex.property.PropertyData.get(lv.getServer().overworld());
        java.util.List<net.indcomplex.property.Claim> all = new java.util.ArrayList<>(d.lots.values()); all.addAll(d.deeds); all.addAll(d.exts);
        for (net.indcomplex.property.Claim c : all) if (c.owner != null && c.x1 >= cx - r && c.x0 <= cx + r && c.z1 >= cz - r && c.z0 <= cz + r)
            out.add(new net.minecraft.world.level.levelgen.structure.BoundingBox(c.x0 - 3, lv.getMinBuildHeight(), c.z0 - 3, c.x1 + 3, lv.getMaxBuildHeight() - 1, c.z1 + 3));
        return out;
    }

    private static final java.util.Set<String> RETRIED = new java.util.HashSet<>();
    static void retro(net.minecraft.server.MinecraftServer s) {
        if (!net.indcomplex.map.NationMap.mapMode || !HConfig.sites()) return;
        ServerLevel ow = s.overworld();
        HeistData d = HeistData.get(s);
        var built = net.indcomplex.map.MapState.get(ow).built;
        for (var st : net.indcomplex.map.NationMap.get().sitesOf("capital")) {
            String n = net.indcomplex.map.NationMap.known(st.nation()).toLowerCase(java.util.Locale.ROOT);
            if (!built.contains(st.id()) || d.keys.contains("bank:" + n + ":capital:" + st.x() + "," + st.z())) continue;
            if (!net.indcomplex.core.ChunkGate.hasBlock(ow, st.x(), st.z()) || !RETRIED.add(s.hashCode() + st.id())) continue;
            IndComplex.LOG.info("heists: {} has no bank yet, looking for a lot again", st.name());
            Heists.PENDING.add(new Heists.Pending(ow, new net.minecraft.core.BlockPos(st.x(), st.y(), st.z()), n, "capital", 0));
        }
    }

    static String nice(String n) {
        StringBuilder sb = new StringBuilder();
        for (String w : n.split("_")) { if (sb.length() > 0) sb.append(' '); sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)); }
        return sb.toString();
    }

    /** Capital bank per nation (three base designs: National, Savings & Loan, Trust). */
    public static Design bankFor(String n) {
        return switch (n) {
            case "ostrand" -> Banks.savings("bank_ostrand", "Ostrand State", "Savings Bank", B.BRICKS, B.DEEP_T, Blocks.BRICK_STAIRS, B.CW);
            case "valemont" -> Banks.national("bank_valemont", "Bank of", "Valemont", false);
            case "red_mesa" -> Banks.savings("bank_red_mesa", "Banco de", "Mesa", B.SANDSTONE, B.ORANGE_TERRA, Blocks.RED_SANDSTONE_STAIRS, B.ORANGE_TERRA);
            case "verdant" -> Banks.trust("bank_verdant", "Verdant", "Cooperative Trust", B.CG, B.CLM);
            case "ironhaven" -> Banks.national("bank_ironhaven", "Admiralty", "National Bank", true);
            case "brinehold" -> Banks.trust("bank_brinehold", "Brinehold Isles", "Trust", B.CCY, B.CLB);
            case "saltmarsh" -> Banks.savings("bank_saltmarsh", "Saltmarsh Factors'", "Savings", B.CW, B.DEEP_T, Blocks.STONE_BRICK_STAIRS, B.CLG);
            case "tarnfell" -> Banks.national("bank_tarnfell", "Tarnfell", "Private Bank", false);
            case "kaldera" -> Banks.trust("bank_kaldera", "Kaldera Combine", "Credit House", B.CG, B.CO);
            case "sunreach" -> Banks.savings("bank_sunreach", "Sunreach Federation", "Mutual Bank", B.CW, B.CO, Blocks.SMOOTH_SANDSTONE_STAIRS, B.CUT_SAND);
            default -> Banks.savings("bank_" + n, nice(n), "Savings Bank", B.BRICKS, B.DEEP_T, Blocks.BRICK_STAIRS, B.CW);
        };
    }

    public static Design branchFor(String n, boolean port) {
        if (n.equals("red_mesa")) return Banks.west("branch_red_mesa", "Mesa Town", "Bank & Trust");
        String l2 = port ? "Harbor Branch" : "Branch";
        return switch (n) {
            case "valemont" -> Banks.branch("branch_valemont", "Bank of Valemont", l2, B.QUARTZ_BR, B.DIO_P, Blocks.QUARTZ_STAIRS);
            case "ironhaven" -> Banks.branch("branch_ironhaven", "Admiralty Bank", l2, B.DEEP_BR, B.DEEP_T, Blocks.DEEPSLATE_BRICK_STAIRS);
            case "verdant" -> Banks.branch("branch_verdant", "Verdant Trust", l2, B.OAK_PLANKS, B.DARK_PLANKS, Blocks.SPRUCE_STAIRS);
            case "brinehold" -> Banks.branch("branch_brinehold", "Brinehold Trust", l2, B.CCY, B.DEEP_T, Blocks.STONE_BRICK_STAIRS);
            case "saltmarsh" -> Banks.branch("branch_saltmarsh", "Saltmarsh Factors", l2, B.CW, B.DEEP_T, Blocks.STONE_BRICK_STAIRS);
            case "tarnfell" -> Banks.branch("branch_tarnfell", "Tarnfell Bank", l2, B.STONE_BR, B.DEEP_T, Blocks.STONE_BRICK_STAIRS);
            case "kaldera" -> Banks.branch("branch_kaldera", "Combine Credit", l2, B.CG, B.CBK, Blocks.DEEPSLATE_TILE_STAIRS);
            case "sunreach" -> Banks.branch("branch_sunreach", "Federation Mutual", l2, B.CW, B.CO, Blocks.SMOOTH_SANDSTONE_STAIRS);
            default -> Banks.branch("branch_" + n, nice(n) + " Savings", l2, B.BRICKS, B.DEEP_T, Blocks.BRICK_STAIRS);
        };
    }
}
