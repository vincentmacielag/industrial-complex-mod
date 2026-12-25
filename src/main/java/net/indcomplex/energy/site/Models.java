/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.site;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Live models of delivered parts in the laydown slots, drawn straight into the world (small: a few hundred blocks). u = along the part, v = across, y = up from the slot floor. */
final class Models {
    private Models() {}
    static final int[][] DIRS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    static final class Ctx {
        final ServerLevel lv; final BlockPos a; final int fx, fz;
        Ctx(ServerLevel lv, BlockPos a, int dir) { this.lv = lv; this.a = a; this.fx = DIRS[dir][0]; this.fz = DIRS[dir][1]; }
        BlockPos at(int u, int v, int y) { return new BlockPos(a.getX() + u * fx + v * -fz, a.getY() + y, a.getZ() + u * fz + v * fx); }
        void put(int u, int v, int y, Block b) { put(u, v, y, b.defaultBlockState()); }
        void put(int u, int v, int y, BlockState s) { lv.setBlock(at(u, v, y), s, 3); }
        void fill(int u1, int v1, int y1, int u2, int v2, int y2, Block b) { for (int u = u1; u <= u2; u++) for (int v = v1; v <= v2; v++) for (int y = y1; y <= y2; y++) put(u, v, y, b); }
        /** Cylinder along u. */
        void cylU(int u1, int u2, double cy, double r, Block b) {
            for (int y = (int) Math.floor(cy - r - 1); y <= Math.ceil(cy + r + 1); y++) for (int v = (int) Math.floor(-r - 1); v <= Math.ceil(r + 1); v++)
                if (Math.hypot(y - cy, v) <= r + 0.35) for (int u = u1; u <= u2; u++) put(u, v, y, b);
        }
        void discU(int u, double cy, double r, Block b) { cylU(u, u, cy, r, b); }
    }

    static void clear(ServerLevel lv, BlockPos anchor, int dir) {
        Ctx c = new Ctx(lv, anchor, dir);
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int u = 0; u <= 12; u++) for (int v = -3; v <= 3; v++) for (int y = 0; y <= 8; y++) { BlockPos p = c.at(u, v, y); if (!lv.getBlockState(p).isAir()) lv.setBlock(p, air, 3); }
    }

    /** kind from the part id. */
    static String family(String id) {
        String s = id.toLowerCase();
        if (s.contains("transformer") || s.contains("switchgear")) return "transformer";
        if (s.contains("stator")) return "stator";
        if (s.contains("rotor") || s.contains("shaft") || s.contains("bearing")) return "rotor";
        if (s.contains("blade") || s.contains("runner") || s.contains("nozzle")) return "blades";
        if (s.contains("casing") || s.contains("vessel") || s.contains("boiler") || s.contains("condenser") || s.contains("exchanger") || s.contains("steam_generator") || s.contains("pump") || s.contains("valve") || s.contains("radiator") || s.contains("fan") || s.contains("hub") || s.contains("gearbox") || s.contains("tower") || s.contains("penstock")) return "casing";
        return "crate";
    }

    static void place(ServerLevel lv, BlockPos anchor, int dir, String kind, int size) {
        clear(lv, anchor, dir);
        Ctx c = new Ctx(lv, anchor, dir);
        size = Math.max(0, Math.min(2, size));
        switch (kind) {
            case "rotor" -> rotor(c, size);
            case "stator" -> stator(c, size);
            case "transformer" -> transformer(c, size);
            case "blades" -> blades(c, size);
            case "casing" -> casing(c, size);
            default -> crates(c, size);
        }
    }

    static void rotor(Ctx c, int size) {
        int len = new int[]{5, 8, 11}[size]; double r = new double[]{1.0, 1.4, 1.8}[size];
        for (int u : new int[]{1, len - 2}) { c.fill(u - 1, -2, 0, u + 1, 2, 0, Blocks.POLISHED_ANDESITE); c.fill(u - 1, -1, 1, u + 1, 1, 1, Blocks.STONE_BRICKS); c.put(u - 1, 0, 2, Blocks.STONE_BRICK_STAIRS.defaultBlockState()); c.put(u + 1, 0, 2, Blocks.STONE_BRICK_STAIRS.defaultBlockState()); }
        double cy = 3 + r - 0.2;
        c.cylU(0, len, cy, 0.9, Blocks.IRON_BLOCK);
        for (int u = 1; u < len; u += 2) c.discU(u, cy, r + 1.2, (u / 2) % 2 == 0 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.IRON_BLOCK);
        c.cylU(len, len + 1, cy, 0.6, Blocks.GRAY_CONCRETE);
    }
    static void stator(Ctx c, int size) {
        int len = new int[]{4, 5, 6}[size]; double r = new double[]{2.0, 2.6, 3.2}[size];
        double cy = 1 + r + 0.5;
        for (int u : new int[]{0, len - 1}) { c.fill(u, -2, 0, u, 2, 1, Blocks.POLISHED_ANDESITE); }
        c.cylU(0, len - 1, cy, r, Blocks.COPPER_BLOCK);
        c.cylU(0, len - 1, cy, r - 1.2, Blocks.AIR);
        for (int u = 0; u < len; u += 2) c.discU(u, cy, r + 0.6, Blocks.EXPOSED_COPPER);
        c.cylU(0, len - 1, cy, r - 1.2, Blocks.AIR);
    }
    static void transformer(Ctx c, int size) {
        int w = 4 + size, hgt = 3 + size;
        c.fill(0, -2, 0, w, 2, 0, Blocks.POLISHED_ANDESITE);
        c.fill(1, -1, 1, w - 1, 1, hgt, Blocks.GRAY_CONCRETE);
        for (int u = 1; u < w; u++) for (int y = 1; y <= hgt - 1; y++) { c.put(u, -2, y, Blocks.IRON_BARS); c.put(u, 2, y, Blocks.IRON_BARS); }
        for (int i = -1; i <= 1; i++) { c.put(w / 2, i, hgt + 1, Blocks.POLISHED_ANDESITE); c.put(w / 2, i, hgt + 2, Blocks.LIGHTNING_ROD); }
        c.put(0, 0, 1, Blocks.AIR);
    }
    static void blades(Ctx c, int size) {
        int rows = 2 + size, len = new int[]{4, 6, 8}[size];
        c.fill(0, -2, 0, len, 2, 0, Blocks.POLISHED_ANDESITE);
        for (int u : new int[]{0, len}) { c.fill(u, -2, 1, u, 2, 1 + rows, Blocks.IRON_BARS); c.fill(u, -2, 1, u, -2, 1 + rows, Blocks.IRON_BLOCK); c.fill(u, 2, 1, u, 2, 1 + rows, Blocks.IRON_BLOCK); }
        for (int r = 0; r < rows; r++) for (int u = 1; u < len; u++) for (int v = -1; v <= 1; v++) c.put(u, v, 1 + r, ((u + v + r) & 1) == 0 ? Blocks.POLISHED_DEEPSLATE_SLAB : Blocks.SMOOTH_STONE_SLAB);
    }
    static void casing(Ctx c, int size) {
        int len = new int[]{5, 8, 10}[size]; double r = new double[]{2.0, 2.6, 3.2}[size];
        double cy = 1 + r;
        c.fill(0, -2, 0, len, 2, 0, Blocks.POLISHED_ANDESITE);
        for (int u = 0; u <= len; u++) for (int v = (int) -r - 1; v <= r + 1; v++) for (int y = 1; y <= r * 2 + 2; y++) {
            double d = Math.hypot(y - cy, v);
            if (d <= r + 0.4 && d > r - 0.9 && y >= cy) c.put(u, v, y, (u % 3 == 0) ? Blocks.IRON_BLOCK : Blocks.LIGHT_GRAY_CONCRETE);
        }
        c.fill(0, (int) -r, 1, len, (int) -r, (int) cy, Blocks.GRAY_CONCRETE); c.fill(0, (int) r, 1, len, (int) r, (int) cy, Blocks.GRAY_CONCRETE);
        for (int u = 1; u < len; u += 3) { c.put(u, (int) -r - 1, (int) cy, Blocks.IRON_BLOCK); c.put(u, (int) r + 1, (int) cy, Blocks.IRON_BLOCK); }
    }
    static void crates(Ctx c, int size) {
        int n = 2 + size * 2;
        c.fill(0, -2, 0, n + 1, 2, 0, Blocks.SPRUCE_PLANKS);
        for (int i = 0; i < n; i++) { c.put(1 + i % 3 * 2, -1 + (i / 3) * 2, 1, Blocks.BARREL); if (i % 2 == 0) c.put(1 + i % 3 * 2, -1 + (i / 3) * 2, 2, Blocks.CHEST); }
    }
}
