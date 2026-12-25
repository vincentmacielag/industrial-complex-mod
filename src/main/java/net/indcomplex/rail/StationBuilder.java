/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** One terminal: flattened pad, platform, canopy, ticket office with desks and clerk, buffer stops, lamps. Built in slices. */
final class StationBuilder {
    static final int A0 = -98, A1 = 100, L0 = -9, L1 = 22;
    /** r6 road fix: true while Rail.rebuildStation redoes a built station (no second clerk, the box is already reserved). */
    static boolean repair;
    final ServerLevel lv; final RailNet.Station st; final int cx, cz, ux, uz, lx, lz, level;
    int phase, col; boolean done;
    final BoundingBox box;
    private final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();

    StationBuilder(ServerLevel lv, RailNet.Station st, int railTopY) {
        this.lv = lv; this.st = st; cx = st.x; cz = st.z; ux = st.ux; uz = st.uz; lx = -uz * st.side; lz = ux * st.side; level = railTopY;
        int[] c1 = w(A0, L0), c2 = w(A1, L1);
        box = new BoundingBox(Math.min(c1[0], c2[0]), lv.getMinBuildHeight(), Math.min(c1[1], c2[1]), Math.max(c1[0], c2[0]), lv.getMaxBuildHeight(), Math.max(c1[1], c2[1]));
    }

    int[] w(int a, int l) { return new int[]{cx + ux * a + lx * l, cz + uz * a + lz * l}; }
    void set(int a, int l, int y, BlockState s) { int[] p = w(a, l); lv.setBlock(mp.set(p[0], y, p[1]), s, LineBuilder.FLAGS); }
    BlockState get(int a, int l, int y) { int[] p = w(a, l); return lv.getBlockState(mp.set(p[0], y, p[1])); }
    int ground(int a, int l) { int[] p = w(a, l); return lv.getHeight(Heightmap.Types.OCEAN_FLOOR, p[0], p[1]) - 1; }

    /** true once finished; false = call again next tick */
    boolean step() {
        if (done) return true;
        if (!ChunkGate.ready(lv, box.minX() - 2, box.minZ() - 2, box.maxX() + 2, box.maxZ() + 2)) return false;
        int groundY = level - 1;   // top solid block of the pad
        if (phase == 0) {
            int total = (A1 - A0 + 1) * (L1 - L0 + 1), n = 0;
            while (col < total && n < 420) {
                int a = A0 + col / (L1 - L0 + 1), l = L0 + col % (L1 - L0 + 1);
                col++;
                if (Math.abs(l) <= 3) continue;   // the track bed is built by the line builder
                int g = ground(a, l);
                BlockState top = Math.abs(a) < 55 && l >= 4 && l <= 7 ? Blocks.POLISHED_ANDESITE.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
                if (l >= 4 && l <= 7 && Math.abs(a) < 55 && l == 4) top = Blocks.YELLOW_TERRACOTTA.defaultBlockState();
                if (g < groundY) { for (int y = g + 1; y < groundY; y++) set(a, l, y, Blocks.DIRT.defaultBlockState()); n += groundY - g; }
                else if (g > groundY) { for (int y = g; y > groundY; y--) set(a, l, y, Blocks.AIR.defaultBlockState()); n += g - groundY; }
                set(a, l, groundY, top); n++;
                for (int y = groundY + 1; y <= groundY + 9; y++) if (!get(a, l, y).isAir()) { set(a, l, y, Blocks.AIR.defaultBlockState()); n++; }
            }
            if (col >= total) { phase = 1; col = 0; }
            return false;
        }
        structures(groundY);
        if (st.hub) townSide(groundY);
        if (!repair) Hooks.reservedAreas.add(box);
        st.built = true; done = true;
        return true;
    }

    private void structures(int g) {
        BlockState brick = Blocks.STONE_BRICKS.defaultBlockState(), plank = Blocks.SPRUCE_PLANKS.defaultBlockState(), dark = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        // buffer stops at the dead end (a = -74), and a gravel apron
        for (int l = -2; l <= 2; l++) for (int a = -92; a <= -89; a++) {
            if (a == -92 || Math.abs(l) == 2) set(a, l, level, Blocks.IRON_BLOCK.defaultBlockState());
            if (a == -92) set(a, l, level + 1, l == 0 ? Blocks.RED_CONCRETE.defaultBlockState() : Blocks.IRON_BLOCK.defaultBlockState());
        }
        set(-92, 0, level + 2, Blocks.REDSTONE_LAMP.defaultBlockState());
        // canopy posts + roof over the platform
        for (int a = -40; a <= 40; a += 8) {
            for (int y = 1; y <= 5; y++) set(a, 7, g + y, Blocks.DARK_OAK_FENCE.defaultBlockState());
            set(a, 7, g + 6, Blocks.DARK_OAK_LOG.defaultBlockState());
            set(a, 7, g + 4, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
        }
        for (int a = -42; a <= 42; a++) for (int l = 3; l <= 8; l++) {
            BlockState roof = l == 3 || l == 8 ? Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM) : Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
            set(a, l, g + 6, roof);
            if (l == 5 && a % 8 == 0) set(a, l, g + 5, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        }
        for (int a = -42; a <= 42; a += 2) { set(a, 3, g + 5, Blocks.DARK_OAK_FENCE.defaultBlockState()); }
        // benches
        for (int a = -30; a <= 30; a += 15) { set(a, 7, g + 1, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, dir(0, -1))); set(a + 1, 7, g + 1, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, dir(0, -1))); }
        // office building behind the platform (a -12..12, l 10..17), open arcade toward the platform
        for (int a = -12; a <= 12; a++) for (int l = 10; l <= 17; l++) {
            boolean wall = a == -12 || a == 12 || l == 10 || l == 17;
            set(a, l, g, Blocks.SMOOTH_STONE.defaultBlockState());
            for (int y = 1; y <= 4; y++) {
                BlockState s = Blocks.AIR.defaultBlockState();
                if (wall) {
                    s = y == 1 ? Blocks.STONE_BRICKS.defaultBlockState() : y == 4 ? dark : (Math.abs(a) % 4 == 2 || l == 17 ? brick : Blocks.GLASS_PANE.defaultBlockState());
                    if (y == 4) s = dark;
                    if (l == 10 && Math.abs(a) <= 1 && y <= 3) s = Blocks.AIR.defaultBlockState();   // doorway
                    if (l == 10 && Math.abs(a) > 1 && Math.abs(a) < 12 && (y == 2 || y == 3) && Math.abs(a) % 4 != 2) s = Blocks.GLASS.defaultBlockState();
                    if (a == -12 || a == 12) { if (y == 2 || y == 3) s = (l % 4 == 2) ? brick : Blocks.GLASS.defaultBlockState(); }
                }
                set(a, l, g + y, s);
            }
            set(a, l, g + 5, Math.abs(a) >= 11 || l <= 11 || l >= 16 ? Blocks.STONE_BRICK_SLAB.defaultBlockState() : Blocks.DARK_OAK_SLAB.defaultBlockState());
        }
        for (int a = -13; a <= 13; a++) for (int l : new int[]{9, 18}) set(a, l, g + 5, Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, dir(0, l == 9 ? 1 : -1)));
        set(0, 10, g + 4, Blocks.SPRUCE_PLANKS.defaultBlockState());
        // interior: desks facing the door, lights, clerk
        set(-6, 12, g + 1, RailBlocks.TICKET_DESK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, dir(0, -1)));
        set(6, 12, g + 1, RailBlocks.FREIGHT_DESK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, dir(0, -1)));
        for (int a : new int[]{-8, 0, 8}) set(a, 14, g + 4, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        for (int a = -5; a <= 5; a++) if (Math.abs(a) > 1) set(a, 16, g + 1, Blocks.SPRUCE_PLANKS.defaultBlockState());
        // station-name sign over the door
        int[] sp = w(0, 9);
        BlockPos signPos = new BlockPos(sp[0], g + 4, sp[1]);
        Direction face = dir(0, 1);
        lv.setBlock(signPos, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, dir(0, -1)), 3);
        // (wall signs need a support behind: put a plank behind it)
        lv.setBlock(signPos.relative(dir(0, -1).getOpposite()), Blocks.DARK_OAK_PLANKS.defaultBlockState(), 3);
        if (lv.getBlockEntity(signPos) instanceof SignBlockEntity sb) {
            var txt = sb.getFrontText().setMessage(0, Component.literal("--- STATION ---")).setMessage(1, Component.literal(st.name)).setMessage(2, Component.literal(st.nation.isEmpty() ? "" : "(" + st.nation + ")"));
            sb.setText(txt, true); sb.setChanged();
        }
        int[] cl = w(0, 14);
        st.office = new BlockPos(cl[0], g + 1, cl[1]);
        if (!repair) try { Hooks.spawnNpc.spawn(lv, st.office, null, "clerk"); } catch (Throwable ignored) { }
        // street lamps along the footpath side and ends
        for (int a = -60; a <= 60; a += 20) for (int l : new int[]{-5, 20}) lamp(a, l, g);
    }

    /** The spawn town's station: you walk in from the town side (l = 17), under a big sign and a clock; the track bed is there before the first line. */
    private void townSide(int g) {
        BlockState brick = Blocks.STONE_BRICKS.defaultBlockState(), air = Blocks.AIR.defaultBlockState(), dark = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        for (int a = A0; a <= A1; a++) for (int l = -3; l <= 3; l++) {
            int[] p = w(a, l); int gr = ground(a, l);
            for (int y = gr + 1; y < g; y++) set(a, l, y, Blocks.DIRT.defaultBlockState());
            for (int y = Math.max(gr, g + 9); y > g; y--) if (!(a >= -92 && a <= -89) && !get(a, l, y).isAir()) set(a, l, y, air);
            set(a, l, g, Blocks.GRAVEL.defaultBlockState());
        }
        // the way through: archway 3 wide in the town-side wall, windows left and right of it
        for (int a = -10; a <= 10; a++) for (int y = 2; y <= 3; y++) if (Math.abs(a) > 2 && Math.abs(a) % 4 != 2) set(a, 17, g + y, Blocks.GLASS.defaultBlockState());
        for (int a = -5; a <= 5; a++) if (Math.abs(a) <= 2) for (int y = 1; y <= 3; y++) set(a, 16, g + y, air);
        for (int a = -1; a <= 1; a++) for (int y = 1; y <= 3; y++) set(a, 17, g + y, air);
        for (int s = -1; s <= 1; s += 2) for (int y = 1; y <= 4; y++) set(2 * s, 17, g + y, Blocks.POLISHED_ANDESITE.defaultBlockState());
        // front wall above the roof line, with the clock and the name
        for (int a = -8; a <= 8; a++) for (int y = 5; y <= 9; y++) if (y <= 8 || Math.abs(a) <= 3) set(a, 17, g + y, y == 8 && Math.abs(a) > 3 || y == 9 ? Blocks.POLISHED_ANDESITE.defaultBlockState() : brick);
        for (int a = -8; a <= 8; a++) for (int y = 5; y <= 7; y++) set(a, 16, g + y, dark);
        for (int a = -9; a <= 9; a++) if (!get(a, 18, g + 5).isAir()) set(a, 18, g + 5, air);
        int[] f = w(0, 18); Direction out = dir(0, 1);
        double fx = f[0] + 0.5 - out.getStepX() * 0.44, fz = f[1] + 0.5 - out.getStepZ() * 0.44;
        net.indcomplex.world.Sites.label(lv, fx, g + 6.15, fz, out, 5.2f, "TRAIN STATION", 0xFFD75E);
        // paved forecourt with lamps and benches
        for (int a = -13; a <= 13; a++) for (int l = 18; l <= 22; l++) set(a, l, g, (Math.abs(a) == 13 || l == 22 ? Blocks.STONE_BRICKS : Blocks.SMOOTH_STONE).defaultBlockState());
        for (int s = -1; s <= 1; s += 2) {
            lamp(5 * s, 19, g); lamp(12 * s, 21, g);
            for (int k = 7; k <= 9; k++) set(k * s, 18, g + 1, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, dir(0, -1)));
        }
        int[] c1 = w(-13, 9), c2 = w(13, 18);
        net.indcomplex.world.AutoLight.run(lv, Math.min(c1[0], c2[0]), Math.min(c1[1], c2[1]), Math.max(c1[0], c2[0]), Math.max(c1[1], c2[1]), g, false);
        int[] b1 = w(A0, L0), b2 = w(A1, L1); int m = net.indcomplex.core.Ground.MARGIN;
        int x1 = Math.min(b1[0], b2[0]), x2 = Math.max(b1[0], b2[0]), z1 = Math.min(b1[1], b2[1]), z2 = Math.max(b1[1], b2[1]);
        new net.indcomplex.core.Ground.Blend(lv, new BoundingBox(x1 - m, lv.getMinBuildHeight(), z1 - m, x2 + m, lv.getMaxBuildHeight() - 1, z2 + m), g).ring(x1, z1, x2, z2);
    }

    private void lamp(int a, int l, int g) {
        var blk = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse("indcomplex:street_lamp"));
        if (blk.isPresent() && blk.get() != Blocks.AIR) { set(a, l, g + 1, blk.get().defaultBlockState()); return; }
        for (int y = 1; y <= 4; y++) set(a, l, g + y, Blocks.COBBLESTONE_WALL.defaultBlockState());
        set(a, l, g + 5, Blocks.LANTERN.defaultBlockState());
    }

    /** world direction for a local vector (da along, dl lateral) */
    private Direction dir(int da, int dl) {
        int x = ux * da + lx * dl, z = uz * da + lz * dl;
        return Direction.fromDelta(x, 0, z) == null ? Direction.NORTH : Direction.fromDelta(x, 0, z);
    }
}
