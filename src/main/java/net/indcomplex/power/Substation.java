/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.indcomplex.core.Hooks;
import net.indcomplex.world.Lamps;
import net.indcomplex.world.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** The "substation" lot (11x11): fenced yard with two transformers, a small control room with the town's control panel, a lit TOWN POWER sign. Front = south before rotation. */
public final class Substation {
    private Substation() {}
    public static void register() {
        Hooks.siteSizes.put("substation", 11);
        Hooks.siteBuilders.put("substation", Substation::build);
    }

    private static final class B {
        final ServerLevel l; final BlockPos c; final Rotation rot; final int y;
        B(ServerLevel l, BlockPos c, Rotation rot) {
            this.l = l; this.c = c; this.rot = rot;
            int by = c.getY();
            if (l.getBlockState(c).isAir() && !l.getBlockState(c.below()).isAir()) by--;
            this.y = by;
        }
        BlockPos at(int lx, int dy, int lz) { return c.offset(new BlockPos(lx, 0, lz).rotate(rot).getX(), 0, new BlockPos(lx, 0, lz).rotate(rot).getZ()).atY(y + dy); }
        void put(int lx, int dy, int lz, BlockState s) { l.setBlock(at(lx, dy, lz), s.rotate(rot), 3); }
        void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int d = y0; d <= y1; d++) put(x, d, z, s);
        }
        Direction dir(Direction d) { return rot.rotate(d); }
    }

    public static void build(ServerLevel level, BlockPos centre, Rotation rot, String nation, String name) {
        B b = new B(level, centre, rot);
        BlockState air = Blocks.AIR.defaultBlockState();
        // clear and pave
        b.fill(-5, 1, -5, 5, 8, 5, air);
        b.fill(-5, 0, -5, 5, 0, 5, Blocks.STONE_BRICKS.defaultBlockState());
        b.fill(-4, 0, 1, 4, 0, 4, Blocks.GRAVEL.defaultBlockState());
        b.fill(-1, 0, 1, 1, 0, 5, Blocks.POLISHED_ANDESITE.defaultBlockState());
        // fence: iron bars with stone posts, gate gap at the front
        for (int i = -5; i <= 5; i++) for (int[] e : new int[][]{{i, -5}, {i, 5}, {-5, i}, {5, i}}) {
            if (e[1] == 5 && e[0] >= -1 && e[0] <= 1) continue;
            boolean post = (Math.abs(e[0]) == 5 && Math.abs(e[1]) == 5) || ((e[0] + e[1]) % 5 == 0 && (Math.abs(e[0]) == 5 || Math.abs(e[1]) == 5));
            b.put(e[0], 1, e[1], post ? Blocks.STONE_BRICK_WALL.defaultBlockState() : Blocks.IRON_BARS.defaultBlockState());
            b.put(e[0], 2, e[1], post ? Blocks.STONE_BRICK_WALL.defaultBlockState() : Blocks.IRON_BARS.defaultBlockState());
        }
        b.put(-2, 1, 5, Blocks.STONE_BRICK_WALL.defaultBlockState()); b.put(-2, 2, 5, Blocks.STONE_BRICK_WALL.defaultBlockState()); b.put(-2, 3, 5, Blocks.STONE_BRICK_WALL.defaultBlockState());
        b.put(2, 1, 5, Blocks.STONE_BRICK_WALL.defaultBlockState()); b.put(2, 2, 5, Blocks.STONE_BRICK_WALL.defaultBlockState()); b.put(2, 3, 5, Blocks.STONE_BRICK_WALL.defaultBlockState());
        // control room: shell x -2..2, z -4..-1, walls 1..3, flat roof at 4
        b.fill(-2, 1, -4, 2, 3, -1, Blocks.STONE_BRICKS.defaultBlockState());
        b.fill(-1, 1, -3, 1, 3, -2, air);
        b.fill(-2, 4, -4, 2, 4, -1, Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, net.minecraft.world.level.block.state.properties.SlabType.DOUBLE));
        b.fill(-2, 0, -4, 2, 0, -1, Blocks.SMOOTH_STONE.defaultBlockState());
        b.put(-2, 2, -3, Blocks.GLASS_PANE.defaultBlockState()); b.put(2, 2, -3, Blocks.GLASS_PANE.defaultBlockState());
        b.put(-2, 2, -2, Blocks.GLASS_PANE.defaultBlockState()); b.put(2, 2, -2, Blocks.GLASS_PANE.defaultBlockState());
        // door in the front wall (opens south)
        BlockState door = Blocks.IRON_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        b.put(0, 1, -1, door.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
        b.put(0, 2, -1, door.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        b.put(0, 1, 0, Blocks.STONE_BUTTON.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, net.minecraft.world.level.block.state.properties.AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        // control panel on the back wall inside, a bench of "equipment" beside it
        BlockPos panel = b.at(0, 1, -3);
        b.put(0, 1, -3, Power.SUBSTATION_PANEL.get().defaultBlockState());
        b.put(-1, 1, -3, Blocks.IRON_BLOCK.defaultBlockState()); b.put(1, 1, -3, Blocks.IRON_BLOCK.defaultBlockState());
        b.put(0, 2, -3, Blocks.LIGHTNING_ROD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        b.put(-1, 1, -2, Blocks.COPPER_BLOCK.defaultBlockState()); b.put(1, 1, -2, Blocks.COPPER_BLOCK.defaultBlockState());
        // transformers on both sides of the room: iron body, copper top, rods and bars
        for (int sx : new int[]{-4, 3}) {
            b.fill(sx, 1, -3, sx + 1, 2, -2, Blocks.IRON_BLOCK.defaultBlockState());
            b.fill(sx, 3, -3, sx + 1, 3, -2, Blocks.WAXED_COPPER_BLOCK.defaultBlockState());
            b.put(sx, 4, -3, Blocks.LIGHTNING_ROD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
            b.put(sx + 1, 4, -2, Blocks.LIGHTNING_ROD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
            b.put(sx, 1, -1, Blocks.IRON_BARS.defaultBlockState()); b.put(sx + 1, 1, -1, Blocks.IRON_BARS.defaultBlockState());
            b.put(sx, 1, -4, Blocks.IRON_BARS.defaultBlockState()); b.put(sx + 1, 1, -4, Blocks.IRON_BARS.defaultBlockState());
        }
        // lights: one inside, flood lamps on the front wall, a street light on each front corner
        b.put(0, 3, -2, Lamps.ceiling());
        b.put(-2, 3, 0, Lamps.wall(b.dir(Direction.SOUTH))); b.put(2, 3, 0, Lamps.wall(b.dir(Direction.SOUTH)));
        b.put(-1, 4, -1, Lamps.flood(b.dir(Direction.SOUTH)));
        b.put(1, 4, -1, Lamps.flood(b.dir(Direction.SOUTH)));
        Lamps.street((p, s) -> level.setBlock(p, s, 3), b.at(-4, 1, 4), b.dir(Direction.SOUTH));
        Lamps.street((p, s) -> level.setBlock(p, s, 3), b.at(4, 1, 4), b.dir(Direction.SOUTH));
        // sign over the door
        Direction front = b.dir(Direction.SOUTH);
        BlockPos sp = b.at(0, 3, -1);
        Sites.label(level, sp.getX() + 0.5 + front.getStepX() * 0.56, sp.getY() + 0.5, sp.getZ() + 0.5 + front.getStepZ() * 0.56, front, 0.85f, "TOWN POWER", 0xFFD34A);
        String n = Hooks.nationAt.at(level, centre);
        TownGrid.get(level).add(panel, n != null ? n : (nation == null ? "" : nation));
        net.indcomplex.IndComplex.LOG.info("power: substation built at {} for {}", panel.toShortString(), n != null ? n : nation);
    }
}
