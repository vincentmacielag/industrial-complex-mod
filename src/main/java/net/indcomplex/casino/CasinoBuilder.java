/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the Golden Spindle resort. Local coords: origin = centre of the front facade at floor level,
 * +x = out the front (east), +z = south, +y = up. Hall x -52..-6, z -24..24; plaza/parking to x +46.
 */
public final class CasinoBuilder {
    private CasinoBuilder() {}

    private static BlockState s(Block b) { return b.defaultBlockState(); }
    private static final BlockState AIR = s(Blocks.AIR), BLACK = s(Blocks.BLACK_CONCRETE), RED = s(Blocks.RED_CONCRETE), GOLD = s(Blocks.GOLD_BLOCK),
            BSB = s(Blocks.POLISHED_BLACKSTONE_BRICKS), BSP = s(Blocks.POLISHED_BLACKSTONE), SEA = s(Blocks.SEA_LANTERN), SHROOM = s(Blocks.SHROOMLIGHT),
            GLASS = s(Blocks.GLASS), TGLASS = s(Blocks.TINTED_GLASS), REDW = s(Blocks.RED_WOOL), BLKW = s(Blocks.BLACK_WOOL), GLOW = s(Blocks.GLOWSTONE),
            QUARTZ = s(Blocks.QUARTZ_BLOCK), QPIL = s(Blocks.QUARTZ_PILLAR), SQUARTZ = s(Blocks.SMOOTH_QUARTZ), WHITEC = s(Blocks.WHITE_CONCRETE),
            YELLOWC = s(Blocks.YELLOW_CONCRETE), DARK_PLANK = s(Blocks.DARK_OAK_PLANKS), IRONB = s(Blocks.IRON_BARS),
            WATER = s(Blocks.WATER), DIRT = s(Blocks.DIRT), STONE = s(Blocks.STONE), GRASS = s(Blocks.GRASS_BLOCK), BOOKS = s(Blocks.BOOKSHELF),
            IRONBLK = s(Blocks.IRON_BLOCK), CHISELED = s(Blocks.CHISELED_POLISHED_BLACKSTONE),
            LAMP = s(Blocks.REDSTONE_LAMP).setValue(RedstoneLampBlock.LIT, true), GRAYC = s(Blocks.GRAY_CONCRETE), CYAN = s(Blocks.LIGHT_BLUE_CONCRETE),
            WALL = s(Blocks.POLISHED_BLACKSTONE_BRICK_WALL), CSLAB = s(Blocks.CUT_COPPER_SLAB);

    private static final class P {
        final ServerLevel lv; final int ox, oy, oz;
        final List<BlockPos> fix = new ArrayList<>();
        P(ServerLevel lv, BlockPos o) { this.lv = lv; ox = o.getX(); oy = o.getY(); oz = o.getZ(); }
        BlockPos at(int x, int y, int z) { return new BlockPos(ox + x, oy + y, oz + z); }
        void set(int x, int y, int z, BlockState st) {
            BlockPos p = at(x, y, z);
            lv.setBlock(p, st, 2);
            Block b = st.getBlock();
            if (b instanceof CrossCollisionBlock || b instanceof WallBlock) fix.add(p);
        }
        void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState st) {
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, st);
        }
        interface Fn { BlockState at(int x, int y, int z); }
        void shape(int x1, int y1, int z1, int x2, int y2, int z2, Fn f) {
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) { BlockState b = f.at(x, y, z); if (b != null) set(x, y, z, b); }
        }
        void slab(int x, int y, int z, BlockState base, boolean top) { set(x, y, z, base.setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM)); }
        void sign(int x, int y, int z, Direction facing, String... lines) {
            set(x, y, z, s(Blocks.DARK_OAK_WALL_SIGN).setValue(WallSignBlock.FACING, facing));
            if (lv.getBlockEntity(at(x, y, z)) instanceof SignBlockEntity sbe) {
                SignText t = new SignText();
                for (int i = 0; i < Math.min(4, lines.length); i++) t = t.setMessage(i, Component.literal(lines[i]));
                t = t.setColor(DyeColor.YELLOW).setHasGlowingText(true);
                sbe.setText(t, true); sbe.setText(t, false);
                sbe.setChanged();
            }
        }
        void finish() {
            for (BlockPos p : fix) {
                BlockState cur = lv.getBlockState(p);
                BlockState n = Block.updateFromNeighbourShapes(cur, lv, p);
                if (n != cur) lv.setBlock(p, n, 2);
            }
            fix.clear();
        }
        void npc(int x, int y, int z, String role) { try { Hooks.spawnNpc.spawn(lv, at(x, y, z), "golden_spindle", role); } catch (Exception ignored) {} }
        /** Place a game block so its footprint's min corner (in world-aligned cells) is at (minX,minZ). */
        void game(DeferredBlock<GameBlock> blk, Direction f, int minX, int y, int minZ) {
            GameKind k = blk.get().kind;
            // footprint extents after rotation
            boolean swap = f == Direction.WEST || f == Direction.EAST;
            int ex = swap ? k.d : k.w, ez = swap ? k.w : k.d;
            int px, pz;
            switch (f) {
                case WEST -> { px = minX; pz = minZ + ez - 1; }      // (lx,lz)->(-lz,lx): origin sits at max-x? see below fix
                case NORTH -> { px = minX + ex - 1; pz = minZ + ez - 1; }
                case EAST -> { px = minX + ex - 1; pz = minZ; }
                default -> { px = minX; pz = minZ; }
            }
            // verify by probing cells and shifting so min corner matches
            BlockPos probe = at(px, y, pz);
            int mnx = Integer.MAX_VALUE, mnz = Integer.MAX_VALUE;
            for (int xx = 0; xx < k.w; xx++) for (int zz = 0; zz < k.d; zz++) {
                BlockPos c = GameKind.cell(probe, f, xx, 0, zz);
                mnx = Math.min(mnx, c.getX()); mnz = Math.min(mnz, c.getZ());
            }
            BlockPos origin = probe.offset((ox + minX) - mnx, 0, (oz + minZ) - mnz);
            BlockState st = blk.get().defaultBlockState().setValue(GameBlock.FACING, f);
            for (int yy = 0; yy < k.h; yy++) for (int xx = 0; xx < k.w; xx++) for (int zz = 0; zz < k.d; zz++) lv.setBlock(GameKind.cell(origin, f, xx, yy, zz), AIR, 2);
            lv.setBlock(origin, st, 3);
            blk.get().placeFillers(lv, origin, st);
        }
        void stool(int x, int y, int z) { set(x, y, z, s(Blocks.DARK_OAK_FENCE)); set(x, y + 1, z, s(Blocks.RED_CARPET)); }
    }

    public static java.util.List<Runnable> steps(ServerLevel lv, BlockPos origin) {
        P p = new P(lv, origin);
        java.util.List<Runnable> l = new ArrayList<>();
        l.add(() -> { for (int cx = (origin.getX() - 64 - net.indcomplex.core.Ground.MARGIN) >> 4; cx <= (origin.getX() + 52 + net.indcomplex.core.Ground.MARGIN) >> 4; cx++)
            for (int cz = (origin.getZ() - 48 - net.indcomplex.core.Ground.MARGIN) >> 4; cz <= (origin.getZ() + 48 + net.indcomplex.core.Ground.MARGIN) >> 4; cz++) lv.getChunk(cx, cz); });
        for (int x = -62; x <= 50; x += 7) { int xa = x, xb = Math.min(50, x + 6); l.add(() -> terrainCols(p, xa, xb)); }
        l.add(() -> terrainBlend(p));
        l.add(t("plaza", () -> plaza(p))); l.add(t("shell", () -> shell(p))); l.add(t("facade", () -> facade(p))); l.add(t("canopy", () -> canopy(p))); l.add(t("towers", () -> towers(p))); l.add(t("interior", () -> interior(p))); l.add(t("sign", () -> sign(p)));
        l.add(t("finish", p::finish));
        l.add(t("vault", () -> net.indcomplex.heists.CasinoVault.build(lv, origin)));
        return l;
    }
    static Runnable t(String n, Runnable r) { return () -> { long s0 = System.nanoTime(); r.run(); long ms = (System.nanoTime() - s0) / 1_000_000; if (ms > 100) net.indcomplex.IndComplex.LOG.info("casino step {} took {} ms", n, ms); }; }

    public static void build(ServerLevel lv, BlockPos origin) {
        P p = new P(lv, origin);
        for (int cx = (origin.getX() - 64 - net.indcomplex.core.Ground.MARGIN) >> 4; cx <= (origin.getX() + 52 + net.indcomplex.core.Ground.MARGIN) >> 4; cx++)
            for (int cz = (origin.getZ() - 48 - net.indcomplex.core.Ground.MARGIN) >> 4; cz <= (origin.getZ() + 48 + net.indcomplex.core.Ground.MARGIN) >> 4; cz++) lv.getChunk(cx, cz);
        terrain(p);
        plaza(p);
        shell(p);
        facade(p);
        canopy(p);
        towers(p);
        interior(p);
        sign(p);
        p.finish();
        net.indcomplex.heists.CasinoVault.build(lv, origin); // heists: robbable count room + vault door + guards
    }

    // ---------------------------------------------------------------- terrain: level the pad
    private static void terrain(P p) { terrainCols(p, -62, 50); terrainBlend(p); }
    private static void terrainCols(P p, int xa, int xb) {
        for (int x = xa; x <= xb; x++) for (int z = -46; z <= 46; z++) {
            int wx = p.ox + x, wz = p.oz + z;
            for (int y = p.oy + 1; y <= p.oy + 40; y++) {
                BlockPos bp = new BlockPos(wx, y, wz);
                if (!p.lv.getBlockState(bp).isAir()) p.lv.setBlock(bp, AIR, 2);
            }
            p.lv.setBlock(new BlockPos(wx, p.oy, wz), DIRT, 2);
            for (int y = p.oy - 1; y > p.oy - 30; y--) {
                BlockPos bp = new BlockPos(wx, y, wz);
                BlockState st = p.lv.getBlockState(bp);
                if (st.canOcclude() && !st.is(net.minecraft.tags.BlockTags.LEAVES) && !st.is(net.minecraft.tags.BlockTags.LOGS)) break;
                p.lv.setBlock(bp, y > p.oy - 3 ? DIRT : STONE, 2);
            }
        }
    }
    private static void terrainBlend(P p) {
        int gm = net.indcomplex.core.Ground.MARGIN;
        new net.indcomplex.core.Ground.Blend(p.lv, new net.minecraft.world.level.levelgen.structure.BoundingBox(p.ox - 62 - gm, p.lv.getMinBuildHeight(), p.oz - 46 - gm, p.ox + 50 + gm, p.lv.getMaxBuildHeight() - 1, p.oz + 46 + gm), p.oy)
                .ring(p.ox - 62, p.oz - 46, p.ox + 50, p.oz + 46);
    }

    // ---------------------------------------------------------------- plaza, parking, fountain, lamps, palms
    private static void plaza(P p) {
        p.fill(-5, 0, -44, 46, 0, 44, BLACK);
        p.shape(-5, 0, -44, 46, 0, 44, (x, y, z) -> ((x * 7 + z * 3) % 11 == 0) ? GRAYC : null);
        p.fill(-62, 0, -46, -6, 0, 46, GRASS);
        p.fill(-5, 0, -46, 50, 0, -45, GRASS); p.fill(-5, 0, 45, 50, 0, 46, GRASS); p.fill(47, 0, -46, 50, 0, 46, GRASS);
        for (int z = 14; z <= 42; z += 4) { p.fill(36, 0, z, 44, 0, z, WHITEC); p.fill(36, 0, -z, 44, 0, -z, WHITEC); }
        for (int x = 14; x <= 46; x += 4) p.fill(x, 0, -8, x + 1, 0, -8, YELLOWC);
        // red carpet runway with gold edging
        p.fill(-5, 0, -3, 22, 0, 3, REDW);
        p.fill(-5, 0, -4, 22, 0, -4, GOLD); p.fill(-5, 0, 4, 22, 0, 4, GOLD);
        for (int x = -4; x <= 22; x += 2) { p.set(x, 0, -3, BLKW); p.set(x, 0, 3, BLKW); }
        fountain(p, 32, 0);
        for (int z : new int[]{-40, -28, -16, 16, 28, 40}) { lamp(p, 8, z); lamp(p, 44, z); }
        for (int z : new int[]{-36, -22, 22, 36}) palm(p, 4, z);
        for (int z : new int[]{-12, 12}) palm(p, 18, z);
        for (int z : new int[]{-30, -20, 20, 30}) palm(p, 47, z);
        for (int x = 2; x <= 20; x += 6) for (int zz : new int[]{-6, 6}) {
            p.fill(x, 1, zz, x, 2, zz, BSP); p.set(x, 3, zz, GOLD); p.set(x, 4, zz, SEA);
        }
    }
    private static void lamp(P p, int x, int z) {
        p.set(x, 0, z, BSP);
        for (int y = 1; y <= 7; y++) p.set(x, y, z, WALL);
        p.set(x, 8, z, GOLD); p.set(x, 9, z, SEA);
        p.set(x + 1, 8, z, WALL); p.set(x - 1, 8, z, WALL);
        p.set(x + 1, 7, z, s(Blocks.LANTERN).setValue(LanternBlock.HANGING, true)); p.set(x - 1, 7, z, s(Blocks.LANTERN).setValue(LanternBlock.HANGING, true));
    }
    private static void palm(P p, int x, int z) {
        p.set(x, 0, z, GRASS);
        BlockState log = s(Blocks.JUNGLE_LOG);
        BlockState lf = s(Blocks.JUNGLE_LEAVES).setValue(LeavesBlock.PERSISTENT, true);
        for (int y = 1; y <= 7; y++) p.set(x + (y > 5 ? 1 : 0), y, z, log);
        int cx = x + 1;
        for (int[] d : new int[][]{{1, 0}, {2, 0}, {-1, 0}, {-2, 0}, {0, 1}, {0, 2}, {0, -1}, {0, -2}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}}) {
            boolean diag = Math.abs(d[0]) + Math.abs(d[1]) == 2 && d[0] != 0 && d[1] != 0;
            int dist = Math.abs(d[0]) + Math.abs(d[1]);
            p.set(cx + d[0], dist >= 2 && !diag ? 7 : 8, z + d[1], lf);
            if (dist == 2 && !diag) p.set(cx + d[0] + Integer.signum(d[0]), 6, z + d[1] + Integer.signum(d[1]), lf);
        }
        p.set(cx, 8, z, lf); p.set(cx, 9, z, lf);
    }
    private static void fountain(P p, int cx, int cz) {
        double R = 7.5;
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
            double d = Math.sqrt(x * x + z * z);
            int px = cx + x, pz = cz + z;
            if (d <= R + 0.5) {
                boolean rim = d > R - 1.0;
                p.set(px, 0, pz, rim ? GOLD : CYAN);
                p.set(px, 1, pz, rim ? (d > R - 0.1 ? SQUARTZ : BSB) : WATER);
            }
            if (d <= 4.2 && d > 3.0) { p.set(px, 1, pz, d > 3.6 ? QUARTZ : SEA); p.set(px, 2, pz, SQUARTZ); }
        }
        for (int y = 1; y <= 5; y++) p.set(cx, y, cz, y == 5 ? GOLD : QPIL);
        p.set(cx, 6, cz, WATER); p.set(cx, 7, cz, SEA);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { p.set(cx + d[0], 3, cz + d[1], SQUARTZ); p.set(cx + d[0], 4, cz + d[1], WATER); }
    }

    // ---------------------------------------------------------------- hall shell
    private static void shell(P p) {
        p.shape(-52, 0, -24, -6, 0, 24, (x, y, z) -> {
            int mx = Math.floorMod(x, 4), mz = Math.floorMod(z, 4);
            if (mx == 2 && mz == 2) return GOLD;
            if (Math.abs(mx - 2) + Math.abs(mz - 2) <= 1) return REDW;
            return BLKW;
        });
        p.fill(-14, 0, -4, -6, 0, 4, REDW);
        p.fill(-14, 0, -4, -6, 0, -4, GOLD); p.fill(-14, 0, 4, -6, 0, 4, GOLD);
        p.shape(-52, 1, -24, -6, 11, 24, (x, y, z) -> {
            boolean wall = x == -52 || x == -6 || z == -24 || z == 24;
            if (!wall) return AIR;
            if (y <= 2) return BSP;
            if (y == 3) return GOLD;
            if (y >= 10) return y == 11 ? GOLD : BSP;
            return RED;
        });
        for (int z = -18; z <= 18; z += 6) for (int y = 1; y <= 10; y++) p.set(-51, y, z, y % 4 == 0 ? CHISELED : BSB);
        for (int x = -46; x <= -10; x += 6) for (int y = 1; y <= 10; y++) { p.set(x, y, -23, BSB); p.set(x, y, 23, BSB); }
        for (int z = -18; z <= 18; z += 6) p.set(-51, 7, z, SEA);
        for (int x = -46; x <= -10; x += 6) { p.set(x, 7, -23, SEA); p.set(x, 7, 23, SEA); }
        p.shape(-52, 12, -24, -6, 12, 24, (x, y, z) -> {
            if (Math.floorMod(x, 6) == 3 && Math.floorMod(z, 6) == 3) return SEA;
            if (Math.floorMod(x, 6) == 0 || Math.floorMod(z, 6) == 0) return GOLD;
            return BLACK;
        });
        p.fill(-52, 13, -24, -6, 13, 24, BSP);
        p.fill(-52, 14, -24, -6, 14, -24, BSB); p.fill(-52, 14, 24, -6, 14, 24, BSB); p.fill(-52, 14, -24, -52, 14, 24, BSB); p.fill(-6, 14, -24, -6, 14, 24, BSB);
        for (int[] c : new int[][]{{-45, -12}, {-45, 12}, {-30, 0}, {-30, -14}, {-30, 14}, {-18, 0}, {-12, 0}, {-38, 0}, {-22, -10}, {-22, 10}}) chandelier(p, c[0], c[1]);
    }
    private static void chandelier(P p, int x, int z) {
        for (int y = 11; y >= 9; y--) p.set(x, y, z, s(Blocks.CHAIN));
        p.set(x, 8, z, GOLD);
        p.set(x, 7, z, GLOW);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            p.set(x + d[0], 8, z + d[1], s(Blocks.END_ROD));
            p.set(x + d[0] * 2, 8, z + d[1] * 2, GOLD);
            p.set(x + d[0] * 2, 7, z + d[1] * 2, s(Blocks.LANTERN).setValue(LanternBlock.HANGING, true));
        }
    }

    // ---------------------------------------------------------------- facade
    private static void facade(P p) {
        for (int z = -24; z <= 24; z++) {
            boolean pil = Math.floorMod(z, 6) == 0 || Math.abs(z) == 24;
            for (int y = 1; y <= 12; y++) {
                if (Math.abs(z) <= 4 && y <= 8) continue; // entrance opening
                BlockState b;
                if (pil) b = (y == 4 || y == 8) ? CHISELED : GOLD;
                else if (y >= 2 && y <= 7) b = GLASS;
                else if (y == 9) b = ((z & 1) == 0) ? SHROOM : RED;
                else if (y == 11) b = BSB;
                else b = GOLD;
                p.set(-6, y, z, b);
                if (pil && (Math.abs(z) > 4 || y > 8)) p.set(-5, y, z, y == 12 ? GOLD : BSP);
            }
        }
        for (int y = 1; y <= 8; y++) { p.set(-6, y, -5, GOLD); p.set(-6, y, 5, GOLD); }
        for (int z = -5; z <= 5; z++) { p.set(-6, 9, z, SEA); p.set(-6, 8, z, GOLD); }
        for (int z = -4; z <= 4; z++) p.set(-7, 8, z, LAMP);
        // the way in: an open archway on the carpet in the middle, a pair of real doors on each side
        p.fill(-6, 1, -4, -6, 7, 4, AIR);
        p.fill(-6, 3, -4, -6, 7, 4, GLASS);
        p.fill(-6, 5, -4, -6, 5, 4, GOLD);
        for (int side : new int[]{-1, 1}) {
            for (int y = 1; y <= 7; y++) p.set(-6, y, side * 2, GOLD);
            p.fill(-6, 3, side * 3, -6, 3, side * 4, GOLD);
        }
        p.fill(-6, 1, -1, -6, 4, 1, AIR);
        frontDoors(p, -6, -4); frontDoors(p, -6, 3);
        p.fill(-7, 1, -4, -7, 2, 4, AIR); p.fill(-5, 1, -4, -5, 2, 4, AIR); // nothing may stand in front of or behind the doors
        p.sign(-5, 3, -6, Direction.EAST, "GOLDEN", "SPINDLE");
        p.sign(-5, 3, 6, Direction.EAST, "OPEN 24 HRS", "WELCOME");
        for (int z = -24; z <= 24; z += 3) p.set(-6, 15, z, SEA);
        for (int x = -51; x <= -7; x++) for (int side : new int[]{-1, 1}) {
            if (Math.floorMod(x, 6) == 2) for (int y = 1; y <= 12; y++) p.set(x, y, side * 25, y == 12 ? GOLD : BSP);
            p.set(x, 9, side * 24, ((x & 1) == 0) ? SHROOM : RED); p.set(x, 10, side * 24, GOLD);
        }
        for (int z = -24; z <= 24; z++) { p.set(-52, 9, z, ((z & 1) == 0) ? SHROOM : RED); p.set(-52, 10, z, GOLD); }
    }

    /** Two dark oak doors side by side at z and z + 1 in a wall that faces east. */
    private static void frontDoors(P p, int x, int z) {
        for (int i = 0; i < 2; i++) {
            // walking in you face west, so south is on your left: each leaf hinges on its own post
            BlockState d = s(Blocks.DARK_OAK_DOOR).setValue(DoorBlock.FACING, Direction.WEST).setValue(DoorBlock.HINGE, i == 0 ? net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT : net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT);
            p.set(x, 1, z + i, d.setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER));
            p.set(x, 2, z + i, d.setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        }
    }

    // ---------------------------------------------------------------- porte-cochere canopy
    private static void canopy(P p) {
        for (int x = -5; x <= 14; x++) for (int z = -11; z <= 11; z++) {
            boolean edge = x == 14 || Math.abs(z) == 11;
            p.set(x, 9, z, edge ? GOLD : ((Math.floorMod(x, 3) == 0 && Math.floorMod(z, 3) == 0) ? SEA : BLACK));
            p.set(x, 10, z, edge ? GOLD : (((x + z) & 1) == 0 ? RED : BSP));
        }
        for (int z = -10; z <= 10; z++) p.set(14, 8, z, (z & 1) == 0 ? SEA : GOLD);
        for (int x = -4; x <= 13; x++) { p.set(x, 8, 11, (x & 1) == 0 ? SEA : GOLD); p.set(x, 8, -11, (x & 1) == 0 ? SEA : GOLD); }
        for (int[] c : new int[][]{{14, -11}, {14, 11}, {14, -4}, {14, 4}}) {
            for (int y = 0; y <= 7; y++) p.set(c[0], y, c[1], y % 3 == 1 ? GOLD : BSP);
        }
        for (int x = 15; x <= 21; x += 3) { p.set(x, 0, -1, GOLD); p.set(x, 0, 1, GOLD); p.set(x + 1, 0, 0, GOLD); }
    }

    // ---------------------------------------------------------------- hotel towers
    private static void towers(P p) {
        for (int side : new int[]{-1, 1}) {
            int z1 = side < 0 ? -37 : 25, z2 = side < 0 ? -25 : 37;
            for (int x = -40; x <= -12; x++) for (int z = z1; z <= z2; z++) {
                boolean wall = x == -40 || x == -12 || z == z1 || z == z2;
                boolean corner = (x == -40 || x == -12) && (z == z1 || z == z2);
                for (int y = 0; y <= 27; y++) {
                    BlockState b;
                    if (y == 0) b = BSB;
                    else if (y % 4 == 0) b = wall ? GOLD : BSP;
                    else if (!wall) b = AIR;
                    else if (corner) b = BSP;
                    else {
                        int idx = (x + z + (y / 4)) & 3;
                        b = idx == 0 ? SEA : idx == 1 ? TGLASS : GLASS;
                        if (y % 4 == 3 && idx == 2) b = BSB;
                    }
                    p.set(x, y, z, b);
                }
                p.set(x, 28, z, wall ? GOLD : BSP);
                if (wall) p.set(x, 29, z, ((x + z) & 3) == 0 ? SEA : BSB);
            }
            int cz = (z1 + z2) / 2;
            for (int y = 29; y <= 34; y++) p.set(-26, y, cz, y >= 33 ? GOLD : BSP);
            p.set(-26, 35, cz, SEA); p.set(-26, 36, cz, LAMP);
            for (int y = 4; y <= 26; y++) p.set(-11, y, side < 0 ? -31 : 31, y % 3 == 0 ? SEA : GOLD);
            int hz = side * 24, tz = side * 25, cz2 = (z1 + z2) / 2;
            Direction wf = side < 0 ? Direction.NORTH : Direction.SOUTH;
            for (int x : new int[]{-26, -25}) {
                for (int y = 1; y <= 3; y++) p.set(x, y, tz, AIR);
                for (int y = 1; y <= 2; y++) p.set(x, y, hz, AIR);
                boolean first = side < 0 ? x == -26 : x == -25;
                BlockState d = s(Blocks.DARK_OAK_DOOR).setValue(DoorBlock.FACING, wf).setValue(DoorBlock.HINGE, first ? net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT : net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT);
                p.set(x, 1, hz, d.setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER));
                p.set(x, 2, hz, d.setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
            }
            p.set(-27, 3, hz, SEA); p.set(-24, 3, hz, SEA);
            for (int fy = 0; fy <= 24; fy += 4) {
                for (int x = -39; x <= -13; x++) for (int z = z1 + 1; z <= z2 - 1; z++) {
                    if (fy > 0 && x == -34 && z == (side < 0 ? z1 + 1 : z2 - 1)) { p.set(x, fy, z, AIR); continue; }
                    p.set(x, fy, z, ((x + z) & 1) == 0 ? REDW : BLKW);
                }
                for (int x : new int[]{-38, -32, -26, -20, -14}) for (int z : new int[]{z1 + 1, z2 - 1}) p.set(x, fy + 1, z, s(Blocks.LANTERN));
            }
            for (int y = 1; y <= 27; y++) {
                int lz = side < 0 ? z1 + 1 : z2 - 1;
                p.set(-34, y, side < 0 ? z1 : z2, y % 4 == 0 ? GOLD : BSP);   // solid backing in the outer wall
                p.set(-34, y, lz, s(Blocks.LADDER).setValue(LadderBlock.FACING, side < 0 ? Direction.SOUTH : Direction.NORTH));
            }
        }
    }

    // ---------------------------------------------------------------- interior
    private static void interior(P p) {
        // VIP room (back centre) x -51..-41, z -9..9
        p.shape(-51, 1, -9, -41, 9, 9, (x, y, z) -> {
            boolean wall = x == -41 || z == -9 || z == 9;
            if (!wall) return null;
            if (x == -41 && Math.abs(z) <= 1 && y <= 2) return null;
            if (y <= 2) return CHISELED;
            if (y == 3) return GOLD;
            if (y == 4) return BSB;
            return y == 9 ? GOLD : BSP;
        });
        p.shape(-51, 0, -8, -42, 0, 8, (x, y, z) -> ((x + z) & 1) == 0 ? REDW : BLKW);
        p.fill(-50, 10, -8, -42, 10, 8, GOLD);
        for (int z : new int[]{-6, -2, 2, 6}) p.set(-47, 10, z, SEA);
        for (int z = -1; z <= 1; z++) for (int y = 1; y <= 2; y++) p.set(-41, y, z, Casino.VIP_GATE.get().defaultBlockState());
        p.sign(-40, 3, 0, Direction.EAST, "V.I.P.", "LOUNGE", "$10,000 wagered");
        for (int z : new int[]{-2, 2}) { p.set(-40, 1, z, GOLD); p.set(-40, 2, z, GOLD); p.set(-40, 3, z, SEA); }
        p.game(Casino.POKER, Direction.EAST, -47, 1, -6);
        p.game(Casino.POKER, Direction.EAST, -47, 1, 4);
        p.game(Casino.BLACKJACK, Direction.EAST, -50, 1, -1);
        p.npc(-48, 1, -8, "dealer"); p.npc(-49, 1, 3, "dealer");

        // slot machines: back-to-back rows
        int[] zs = {-20, -19, -18, -17, -16, -15, -14, -13, -12, -11, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20};
        for (int z : zs) {
            p.game(Casino.SLOT, Direction.EAST, -50, 1, z); p.stool(-49, 1, z);
            p.game(Casino.SLOT, Direction.WEST, -45, 1, z); p.stool(-46, 1, z);
            p.game(Casino.SLOT, Direction.EAST, -44, 1, z); p.stool(-43, 1, z);
            p.game(Casino.SLOT, Direction.WEST, -38, 1, z); p.stool(-39, 1, z);
            p.game(Casino.SLOT, Direction.EAST, -37, 1, z); p.stool(-36, 1, z);
        }
        // jackpot display hanging above the aisle
        p.set(-39, 11, 0, s(Blocks.CHAIN)); p.set(-39, 10, 0, s(Blocks.CHAIN));
        p.set(-39, 9, 0, Casino.JACKPOT_DISPLAY.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
        // tables
        p.game(Casino.ROULETTE, Direction.EAST, -32, 1, -20);
        p.game(Casino.ROULETTE, Direction.EAST, -32, 1, 18);
        p.game(Casino.BLACKJACK, Direction.EAST, -32, 1, -12);
        p.game(Casino.BLACKJACK, Direction.EAST, -32, 1, 10);
        p.game(Casino.CRAPS, Direction.EAST, -32, 1, -1);
        p.game(Casino.BLACKJACK, Direction.EAST, -24, 1, -8);
        p.game(Casino.BLACKJACK, Direction.EAST, -24, 1, 6);
        p.npc(-33, 1, -18, "dealer"); p.npc(-33, 1, 19, "dealer"); p.npc(-33, 1, -11, "dealer"); p.npc(-33, 1, 11, "dealer"); p.npc(-33, 1, 0, "dealer");
        for (int z : new int[]{-16, -8, 8, 16}) p.stool(-27, 1, z);
        // cashier cage (north-east): counter at z=-16, x -23..-11
        for (int x = -23; x <= -11; x++) {
            p.set(x, 1, -16, BLACK); p.slab(x, 2, -16, CSLAB, false);
            for (int y = 3; y <= 5; y++) p.set(x, y, -16, IRONB);
            p.set(x, 6, -16, GOLD);
        }
        for (int y = 1; y <= 6; y++) for (int z = -22; z <= -16; z++) { p.set(-24, y, z, BSB); p.set(-10, y, z, BSB); }
        for (int x = -23; x <= -11; x++) { for (int z = -22; z <= -17; z++) { p.set(x, 0, z, GOLD); p.set(x, 7, z, BLACK); } p.fill(x, 1, -22, x, 3, -22, IRONBLK); }
        for (int x = -22; x <= -12; x += 2) p.set(x, 7, -19, SEA);
        for (int x : new int[]{-21, -17, -13}) { p.game(Casino.CASHIER, Direction.SOUTH, x, 1, -16); p.npc(x, 1, -19, "cashier"); }
        p.sign(-17, 8, -15, Direction.SOUTH, "CASHIER", "CHIPS IN", "CHIPS OUT");
        // bar (south side)
        for (int x = -30; x <= -12; x++) {
            p.set(x, 1, 16, DARK_PLANK); p.slab(x, 2, 16, CSLAB, false);
            p.set(x, 1, 22, BOOKS); p.set(x, 2, 22, BOOKS); p.set(x, 3, 22, DARK_PLANK);
            p.set(x, 4, 22, ((x & 1) == 0) ? s(Blocks.ORANGE_CANDLE) : s(Blocks.GREEN_CANDLE));
            p.set(x, 5, 22, BOOKS); p.set(x, 6, 22, ((x & 1) == 0) ? s(Blocks.LIGHT_BLUE_CANDLE) : s(Blocks.RED_CANDLE)); p.set(x, 7, 22, DARK_PLANK);
            p.set(x, 8, 22, SHROOM);
            p.stool(x, 1, 14);
        }
        p.sign(-21, 6, 15, Direction.NORTH, "THE GILDED", "SPINDLE BAR");
        p.npc(-21, 1, 18, "bartender");
        // lobby statues
        for (int zz : new int[]{-8, 8}) {
            p.fill(-10, 1, zz, -9, 1, zz + 1, BSP);
            for (int y = 2; y <= 7; y++) p.set(-10, y, zz, y == 5 ? GOLD : QPIL);
            p.set(-10, 8, zz, SEA);
        }
        // heists: the two company lobby "guard" NPCs are replaced by real security guards (see CasinoVault)
    }

    // ---------------------------------------------------------------- big roof sign anchor
    private static void sign(P p) {
        for (int z = -14; z <= 14; z++) { p.set(-8, 15, z, ((z & 1) == 0) ? GOLD : BSP); p.set(-9, 15, z, BSP); }
        p.set(-8, 16, 0, Casino.SIGN.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
    }
}
