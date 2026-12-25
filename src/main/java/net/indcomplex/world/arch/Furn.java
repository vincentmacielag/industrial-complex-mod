/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.arch;

import java.util.Random;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Interior furniture by use. Canonical frame: front wall low v, back wall high v = d-1. */
final class Furn {
    static final Direction OUT = Direction.SOUTH, IN = Direction.NORTH, E = Direction.EAST, W = Direction.WEST;
    final House h; final Buf b; final int w, d, fv, y; final boolean[][] used; final Random r; final int f;
    final String planks; final BlockState plank;

    static void furnish(House h, int f) { new Furn(h, f).run(); }

    Furn(House h, int f) {
        this.h = h; this.b = h.b; this.w = h.w; this.d = h.d; this.f = f; this.fv = h.fvOf(f); this.y = 4 * f + 1; r = new Random(h.hashCode() * 31L + f * 7919L + h.w * 13 + h.d);
        used = new boolean[w][d];
        String nat = h.nation;
        planks = nat.equals("tarnfell") || nat.equals("ironhaven") ? "spruce" : nat.equals("kaldera") || nat.equals("sunreach") ? "dark_oak" : nat.equals("saltmarsh") ? "mangrove" : nat.equals("verdant") || nat.equals("brinehold") ? "jungle" : nat.equals("red_mesa") || nat.equals("dust_reckoning") ? "acacia" : "oak";
        plank = Buf.bs(planks + "_planks");
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) used[u][v] = u < 1 || u > w - 2 || v <= fv + 1 || v >= d - 1;
        if (f >= 1 || h.hasStairsUp(f)) { for (int v = d - 6; v <= d - 2; v++) used[h.su][v] = true; int s2 = h.su == 1 ? 2 : w - 3; used[s2][d - 2] = true; used[s2][d - 3] = true; used[s2][d - 4] = true; }
        if (f == 0) for (int u = h.dc - 1; u <= h.dc + 1; u++) for (int v = fv + 1; v <= fv + 4; v++) used[u][v] = true;
    }

    boolean free(int u, int v) { return u >= 0 && v >= 0 && u < w && v < d && !used[u][v]; }
    void use(int u, int v) { used[u][v] = true; }
    BlockState tag(String n) { return Buf.bs(n); }

    void run() {
        String use = h.use; int ground = f;
        switch (use) {
            case "shop" -> { if (f == 0) shop(); else storage(); }
            case "cafe" -> { if (f == 0) cafe(); else dining2(); }
            case "office" -> office();
            case "warehouse" -> warehouse();
            case "workshop" -> workshop();
            case "inn" -> { if (f == 0) inn(); else rooms(); }
            case "flat" -> flat();
            default -> home();
        }
        // plants in free corners
        for (int i = 0; i < 2; i++) { int u = r.nextBoolean() ? 1 : w - 2, v = d - 2 - r.nextInt(2); if (free(u, v) && (u != h.su)) { b.set(u, v, y, tag(h.st.potted[r.nextInt(h.st.potted.length)])); use(u, v); } }
    }

    // ---- primitives
    void bed(int u, int v, Direction headDir, String color) {
        int hu = u + headDir.getStepX(), hv = v - headDir.getStepZ(); // canonical: IN (NORTH) = +v
        if (!free(u, v) || !free(hu, hv)) return;
        Block bed = Buf.blk(color + "_bed");
        b.set(u, v, y, bed.defaultBlockState().setValue(BedBlock.FACING, headDir).setValue(BedBlock.PART, BedPart.FOOT));
        b.set(hu, hv, y, bed.defaultBlockState().setValue(BedBlock.FACING, headDir).setValue(BedBlock.PART, BedPart.HEAD));
        use(u, v); use(hu, hv);
    }
    void chair(int u, int v, Direction back) { if (!free(u, v)) return; b.set(u, v, y, Buf.stair(Buf.blk(planks + "_stairs"), back, false)); use(u, v); }
    void table(int u, int v) { if (!free(u, v)) return; b.set(u, v, y, Buf.bs(planks + "_fence")); b.set(u, v, y + 1, Buf.bs(planks + "_pressure_plate")); use(u, v); }
    void tableSet(int u, int v) { // 1 table and chairs on the free sides
        table(u, v); chair(u + 1, v, E); chair(u - 1, v, W); chair(u, v + 1, IN); chair(u, v - 1, OUT);
    }
    void rug(int u0, int v0, int u1, int v1, String color) { for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) if (u >= 1 && u <= w - 2 && v > fv && v < d - 1 && b.empty(u, v, y) && !(u == h.su && v >= d - 6)) b.set(u, v, y, Buf.bs(color + "_carpet")); }
    void barrel(int u, int v, int hgt) { if (!free(u, v)) return; for (int i = 0; i < hgt; i++) b.set(u, v, y + i, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, i == hgt - 1 ? Direction.UP : OUT)); use(u, v); }
    void shelf(int u, int v, int hgt) { if (!free(u, v)) return; for (int i = 0; i < hgt; i++) b.set(u, v, y + i, Blocks.BOOKSHELF.defaultBlockState()); use(u, v); }
    void block(int u, int v, String name) { if (!free(u, v)) return; b.set(u, v, y, tag(name)); use(u, v); }
    void furnace(int u, int v, String kind, Direction face) { if (!free(u, v)) return; b.set(u, v, y, Buf.blk(kind).defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, face)); use(u, v); }
    void counterRow(int u0, int u1, int v) { for (int u = u0; u <= u1; u++) if (free(u, v)) { b.set(u, v, y, h.st.counter); use(u, v); } }

    // ---- uses
    void kitchen(int u0, int v) { // along back wall
        int dir = u0 + 3 < w - 1 ? 1 : -1;
        furnace(u0, v, "furnace", OUT); block(u0 + dir, v, planks + "_planks"); if (free(u0 + 2 * dir, v)) { b.set(u0 + 2 * dir, v, y, Blocks.CRAFTING_TABLE.defaultBlockState()); use(u0 + 2 * dir, v); }
        if (free(u0 + 3 * dir, v)) { b.set(u0 + 3 * dir, v, y, Blocks.CAULDRON.defaultBlockState()); use(u0 + 3 * dir, v); }
        for (int i = 1; i <= 2; i++) if (b.empty(u0 + i * dir, v, y + 1) && b.solid(u0 + i * dir, v, y)) b.set(u0 + i * dir, v, y + 1, tag(h.st.potted[r.nextInt(h.st.potted.length)]));
    }
    void home() {
        boolean left = h.su == 1; int far = left ? w - 5 : 3;
        if (f == 0) { kitchen(left ? w - 5 : 2, d - 2); tableSet(left ? 3 : w - 4, fv + 4 + (d > 11 ? 1 : 0)); rug(left ? 2 : w - 5, fv + 3, left ? 4 : w - 3, fv + 6 + (d > 11 ? 1 : 0), "red");
            shelf(left ? 2 : w - 3, d - 2, 2); if (d > 10) { shelf(left ? w - 2 : 1, fv + 3, 2); shelf(left ? w - 2 : 1, fv + 4, 2); } }
        else { bed(left ? w - 3 : 2, d - 3, IN, new String[]{"red", "blue", "green", "white"}[r.nextInt(4)]); if (w >= 9) bed(left ? w - 6 : 5, d - 3, IN, new String[]{"cyan", "pink", "orange"}[r.nextInt(3)]);
            barrel(left ? w - 2 : 1, fv + 3, 2); barrel(left ? w - 2 : 1, fv + 4, 2); tableSet(left ? 3 : w - 4, fv + 4); rug(2, fv + 3, w - 3, fv + 5, "gray"); shelf(left ? 2 : w - 3, d - 2, 2); }
    }
    void flat() { home(); if (f > 0 && w >= 9) { shelf(w / 2, d - 2, 2); } }
    void shop() {
        int cv = fv + 5 > d - 4 ? fv + 4 : fv + 5; int gapU = h.su == 1 ? w - 3 : 1; // walk-behind gap away from stairs
        int u0 = h.su == 1 ? 2 : 3, u1 = h.su == 1 ? w - 4 : w - 3; if (h.su == 1) { u0 = 2; } for (int u = 2; u <= w - 3; u++) { if (h.su == 1 ? u > w - 4 : u < 3) continue; if (free(u, cv) || u == h.dc) { b.set(u, cv, y, h.st.counter); used[u][cv] = true; if (u % 2 == 0) b.set(u, cv, y + 1, tag(h.st.potted[r.nextInt(h.st.potted.length)])); } }
        for (int u = 2; u <= w - 3; u++) { shelf(u, d - 2, 2); if (u % 3 == 0 && free(u, d - 3)) { barrel(u, d - 3, 1); } }
        for (int v = fv + 3; v <= cv - 2; v += 2) { barrel(1, v, 2); barrel(w - 2, v, 1); }
        rug(h.dc - 1, fv + 2, h.dc + 1, cv - 1, "red");
    }
    void storage() { for (int u = 2; u <= w - 3; u += 2) for (int v = fv + 3; v <= d - 3; v += 3) barrel(u, v, 1 + r.nextInt(2)); }
    void cafe() {
        int rows = 0; for (int v = fv + 3; v <= d - 5; v += 3) { rows++; for (int u = 3; u <= w - 4; u += 4) tableSet(u, v); }
        counterRow(2, w - 3, d - 2); for (int u = 2; u <= w - 3; u++) if (b.solid(u, d - 2, y)) b.set(u, d - 2, y + 1, u % 2 == 0 ? tag("potted_azalea_bush") : Blocks.AIR.defaultBlockState());
        for (int u = 3; u <= w - 4; u += 2) if (free(u, d - 3)) { }
        rug(2, fv + 2, w - 3, fv + 2, "white");
    }
    void dining2() { for (int u = 3; u <= w - 4; u += 4) tableSet(u, fv + 4); rug(2, fv + 3, w - 3, fv + 5, "orange"); shelf(2, d - 2, 2); }
    void office() {
        for (int v = fv + 3; v <= d - 3; v += 3) for (int u = 2; u <= w - 3; u += 3) { if (!free(u, v) || !free(u + 1, v)) continue; b.set(u, v, y, h.st.counter); b.set(u + 1, v, y, h.st.counter); use(u, v); use(u + 1, v);
            b.set(u, v, y + 1, Buf.trap(Buf.blk("iron_trapdoor"), OUT, true, false)); chair(u, v - 1 > fv + 1 ? v - 1 : v + 1, v - 1 > fv + 1 ? OUT : IN); }
        for (int u = 2; u <= w - 3; u++) if (free(u, d - 2)) { b.set(u, d - 2, y, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, OUT)); b.set(u, d - 2, y + 1, u % 2 == 0 ? Buf.bs("potted_fern") : Blocks.AIR.defaultBlockState()); use(u, d - 2); }
        rug(2, fv + 2, w - 3, fv + 2, "light_gray");
    }
    void warehouse() {
        for (int u = 2; u <= w - 3; u++) { if (u == w / 2 || u == w / 2 + 1 || u == w / 2 - 1) continue; for (int v = fv + 3; v <= d - 2; v += 2) { if (!free(u, v)) continue; int hh = 1 + r.nextInt(3); barrel(u, v, hh); } }
    }
    void workshop() {
        String[] bench = {"crafting_table", "anvil", "grindstone", "smithing_table", "blast_furnace", "fletching_table", "stonecutter", "loom"};
        int i = 0; for (int v = fv + 3; v <= d - 2; v += 2) { String n = bench[(i++) % bench.length]; if (free(1, v)) { b.set(1, v, y, tag(n)); use(1, v); } if (free(w - 2, v)) { String n2 = bench[(i++) % bench.length]; if (n2.equals("blast_furnace")) b.set(w - 2, v, y, Blocks.BLAST_FURNACE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, W)); else b.set(w - 2, v, y, tag(n2)); use(w - 2, v); } }
        for (int u = 3; u <= w - 4; u += 3) { int v = fv + 4 + (u % 2); if (free(u, v) && free(u + 1, v)) { b.set(u, v, y, h.st.counter); b.set(u + 1, v, y, h.st.counter); use(u, v); use(u + 1, v); } }
        for (int u = 2; u <= w - 3; u++) barrel(u, d - 2, 1 + (u % 2));
    }
    void inn() {
        counterRow(2, w - 3 - (h.su == 1 ? 0 : 0), d - 3); for (int u = 2; u <= w - 3; u += 2) if (b.solid(u, d - 3, y)) b.set(u, d - 3, y + 1, tag("potted_dandelion"));
        for (int u = 3; u <= w - 4; u += 4) for (int v = fv + 3; v <= d - 6; v += 3) tableSet(u, v);
        for (int u = 2; u <= w - 3; u++) barrel(u, d - 2, 1);
        rug(h.dc - 1, fv + 2, h.dc + 1, fv + 5, "red");
    }
    void rooms() {
        for (int u = 2; u <= w - 3; u += 3) { bed(u, d - 3, IN, new String[]{"red", "blue", "green", "white", "orange"}[r.nextInt(5)]); barrel(u + 1, d - 2, 1); }
        for (int v = fv + 3; v <= d - 6; v += 3) { barrel(1, v, 2); barrel(w - 2, v, 1); }
        rug(3, fv + 3, w - 4, fv + 4, "brown");
    }
}
