/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/**
 * No dark rooms. Runs over a finished building, works out how far its own lamps reach (walls stop light, like in the game) and hangs another
 * lamp wherever a roofed floor would stay below MIN. Rooms with a normal ceiling get a lantern on a chain, very high halls get a lit floor tile.
 */
public final class AutoLight {
    private AutoLight() {}
    static final int MIN = 8;
    private static final int UP = 60;

    public static int run(WorldGenLevel lv, int x1, int z1, int x2, int z2, int floorY, boolean pendants) { return new Pass(lv, lv::getBlockState, (p, s) -> lv.setBlock(p, s, 2), Integer.MIN_VALUE, x1, z1, x2, z2, floorY, pendants).go(); }
    public static int run(WorldGenLevel lv, java.util.function.Function<BlockPos, BlockState> get, java.util.function.BiConsumer<BlockPos, BlockState> put, int topY, int x1, int z1, int x2, int z2, int floorY, boolean pendants) { return new Pass(lv, get, put, topY, x1, z1, x2, z2, floorY, pendants).go(); }

    private static final class Pass {
        final WorldGenLevel lv; final int x1, z1, y1, w, d, h; final boolean pendants;
        final java.util.function.Function<BlockPos, BlockState> get; final java.util.function.BiConsumer<BlockPos, BlockState> put;
        final BlockState[] st; final byte[] light; final boolean[] open, roofed;
        /** Owned lots and deeds that reach into this area: no lamp is hung in their columns. */
        final java.util.List<net.indcomplex.property.Claim> owned = new java.util.ArrayList<>();
        int[] queue = new int[4096]; int head, tail;
        final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        Pass(WorldGenLevel lv, java.util.function.Function<BlockPos, BlockState> get, java.util.function.BiConsumer<BlockPos, BlockState> put, int topY, int x1, int z1, int x2, int z2, int floorY, boolean pendants) {
            this.get = get; this.put = put;
            this.lv = lv; this.x1 = x1; this.z1 = z1; this.y1 = floorY; w = x2 - x1 + 1; d = z2 - z1 + 1; this.pendants = pendants;
            var type = lv instanceof net.minecraft.server.level.ServerLevel ? net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE : net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG;
            int top = floorY;
            if (topY != Integer.MIN_VALUE) top = Math.max(top, topY);
            else for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) top = Math.max(top, lv.getHeight(type, x, z));
            h = Math.max(0, Math.min(UP, top - floorY + 1));
            int n = h < 4 ? 0 : w * d * h;
            // Server thread only. A deferred site runs this on its recorder thread and writes into its buffer, which BuildSlices
            // places around owned land itself; world generation has no owned land yet.
            if (lv instanceof net.minecraft.server.level.ServerLevel sl && sl.dimension() == net.minecraft.world.level.Level.OVERWORLD && sl.getServer().isSameThread()) {
                var pd = net.indcomplex.property.PropertyData.get(sl);
                var all = new java.util.ArrayList<>(pd.lots.values()); all.addAll(pd.deeds); all.addAll(pd.exts);
                for (var c : all) if (c.owner != null && c.x1 >= x1 && c.x0 <= x2 && c.z1 >= z1 && c.z0 <= z2) owned.add(c);
            }
            st = new BlockState[n]; light = new byte[n]; open = new boolean[n]; roofed = new boolean[n];
        }
        int idx(int x, int y, int z) { return x + w * (z + d * y); }
        BlockPos at(int x, int y, int z) { return m.set(x1 + x, y1 + y, z1 + z); }

        int go() {
            if (st.length == 0) return 0;
            for (int y = 0; y < h; y++) for (int z = 0; z < d; z++) { net.indcomplex.factions.BuildSlices.checkpoint(); for (int x = 0; x < w; x++) {
                int i = idx(x, y, z); BlockState s = get.apply(at(x, y, z)); st[i] = s;
                open[i] = s.isAir() || s.getCollisionShape(lv, m).isEmpty() && s.getFluidState().isEmpty();
            } }
            for (int z = 0; z < d; z++) for (int x = 0; x < w; x++) {
                boolean r = false;
                for (int y = h - 1; y >= 0; y--) { int i = idx(x, y, z); roofed[i] = r; if (!open[i] && !(st[i].getBlock() instanceof LeavesBlock)) r = true; }
            }
            for (int i = 0; i < st.length; i++) { int e = st[i].getLightEmission(); if (e > 0) { light[i] = (byte) e; push(i); } }
            spread();
            int lamps = 0;
            for (int y = 1; y < h - 1 && lamps < 600; y++) for (int z = 0; z < d; z++) for (int x = 0; x < w; x++) {
                if (!floor(x, y, z) || light[idx(x, y, z)] >= MIN) continue;
                if (lamp(x, y, z)) lamps++;
            }
            return lamps;
        }
        /** A cell someone can stand in, under a roof. */
        boolean floor(int x, int y, int z) {
            if (x < 0 || z < 0 || x >= w || z >= d || y < 1 || y >= h - 1) return false;
            int i = idx(x, y, z);
            return roofed[i] && open[i] && open[idx(x, y + 1, z)] && !open[idx(x, y - 1, z)] && !(st[idx(x, y - 1, z)].getBlock() instanceof LeavesBlock);
        }
        private static final int[][] OFF = {{2, 1}, {1, 2}, {-2, 1}, {-1, 2}, {1, 1}, {-1, 1}, {2, 0}, {0, 2}, {-2, 0}, {1, 0}, {0, 1}, {-1, 0}, {0, 0}};
        boolean lamp(int x, int y, int z) {
            for (int[] o : OFF) {
                int tx = x + o[0], tz = z + o[1];
                if (!floor(tx, y, tz) || !sees(x, y + 1, z, tx, tz)) continue;
                if (place(tx, y, tz)) return true;
            }
            return false;
        }
        boolean sees(int x, int y, int z, int tx, int tz) {
            for (int a = Math.min(x, tx); a <= Math.max(x, tx); a++) for (int b = Math.min(z, tz); b <= Math.max(z, tz); b++) if (!open[idx(a, y, b)]) return false;
            return true;
        }
        int hung;
        boolean place(int x, int y, int z) {
            int c = y + 2; while (c < h && st[idx(x, c, z)].isAir()) c++;
            if (c >= h) return false;
            for (var claim : owned) if (claim.contains(x1 + x, z1 + z)) return false;   // somebody's land: leave it as it is
            int room = c - y;
            if (room >= 3 && (room <= 8 || pendants) && (cube(x, c, z) || Block.canSupportCenter(lv, at(x, c, z), Direction.DOWN))) {
                set(x, c - 1, z, room >= 6 ? Lamps.highbay() : Lamps.ceiling());
                return true;
            }
            return false;
        }
        boolean cube(int x, int y, int z) { BlockState s = st[idx(x, y, z)]; return !s.hasBlockEntity() && s.isCollisionShapeFullBlock(lv, at(x, y, z)); }
        void set(int x, int y, int z, BlockState s) {
            int i = idx(x, y, z);
            put.accept(at(x, y, z).immutable(), s);
            st[i] = s;
            open[i] = s.getCollisionShape(lv, at(x, y, z)).isEmpty();
            int e = Math.max(s.getLightEmission(), s.is(Blocks.END_ROD) ? 14 : 0);
            if (e > light[i]) { light[i] = (byte) e; push(i); spread(); }
        }
        void push(int i) { if (tail == queue.length) { if (head > 0) { System.arraycopy(queue, head, queue, 0, tail - head); tail -= head; head = 0; } else queue = java.util.Arrays.copyOf(queue, queue.length * 2); } queue[tail++] = i; }
        void spread() {
            while (head < tail) {
                int i = queue[head++]; int l = light[i]; if (l <= 1) continue;
                int y = i / (w * d), r = i % (w * d), z = r / w, x = r % w;
                if (x > 0) step(i - 1, l); if (x < w - 1) step(i + 1, l);
                if (z > 0) step(i - w, l); if (z < d - 1) step(i + w, l);
                if (y > 0) step(i - w * d, l); if (y < h - 1) step(i + w * d, l);
            }
            head = tail = 0;
        }
        void step(int j, int l) {
            int y = j / (w * d), r = j % (w * d);
            int o = Math.max(1, st[j].getLightBlock(lv, at(r % w, y, r / w)));
            if (l - o > light[j]) { light[j] = (byte) (l - o); push(j); }
        }
    }
}
