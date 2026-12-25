/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.indcomplex.world.Lamps;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

final class Kit {
    private Kit() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    /** indcomplex block by id with "key=value" properties; fallback when the block does not exist. */
    static BlockState mod(String id, Block fallback, String... props) {
        Block b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", id)).orElse(null);
        BlockState s = (b == null ? fallback : b).defaultBlockState();
        for (String kv : props) { int i = kv.indexOf('='); s = prop(s, kv.substring(0, i), kv.substring(i + 1)); }
        return s;
    }
    static BlockState prop(BlockState s, String name, String value) {
        Property<?> p = s.getBlock().getStateDefinition().getProperty(name);
        return p == null ? s : set(s, p, value);
    }
    private static <T extends Comparable<T>> BlockState set(BlockState s, Property<T> p, String v) { return p.getValue(v).map(x -> s.setValue(p, x)).orElse(s); }

    /** A pane (glass, steel window, iron bars) already connected along the wall it stands in. */
    static BlockState pane(BlockState s, boolean alongX) {
        return alongX ? prop(prop(s, "east", "true"), "west", "true") : prop(prop(s, "north", "true"), "south", "true");
    }
    static BlockState window(boolean alongX) { return pane(mod("steel_window", Blocks.GLASS_PANE), alongX); }

    static void paneRect(Blueprint bp, int x0, int y0, int z0, int x1, int y1, int z1) {
        boolean alongX = z0 == z1;
        bp.fill(x0, y0, z0, x1, y1, z1, window(alongX));
    }

    static void garageDoor(Blueprint bp, int x0, int y0, int z0, int x1, int y1, int z1, String type, Direction out) {
        boolean alongX = out.getAxis() == Direction.Axis.Z;
        net.indcomplex.doors.GarageDoors.place((x, y, z, state) -> bp.set(x, y, z, state), x0, y0, z0, alongX ? x1 - x0 + 1 : z1 - z0 + 1, y1 - y0 + 1, out, type, false);
    }
    static void button(Blueprint bp, int x, int y, int z, Direction side) {
        bp.set(x, y, z, mod("garage_door_button", Blocks.AIR, "facing=" + side.getSerializedName()));
    }
    static void keypad(Blueprint bp, int x, int y, int z, Direction side) {
        bp.set(x, y, z, mod("garage_door_keypad", Blocks.AIR, "facing=" + side.getSerializedName()));
    }

    static void storage(Blueprint bp, String id, int x0, int y0, int z0, int w, int h, Direction front) {
        // left to right for the viewer: front north -> viewer looks south -> left is +x; south -> -x; west -> looks east -> left is -z; east -> +z
        for (int col = 0; col < w; col++) for (int row = 0; row < h; row++) {
            int x = x0, z = z0;
            if (front == N) x = x0 + w - 1 - col;
            else if (front == S) x = x0 + col;
            else if (front == W) z = z0 + col;
            else z = z0 + w - 1 - col;
            BlockState s = mod(id, Blocks.AIR, "facing=" + front.getSerializedName(), "fill=0");
            if (s.isAir()) continue;
            if (w * h > 1) s = prop(s, "part", Integer.toString(col + row * w));
            bp.set(x, y0 + row, z, s);
        }
    }

    /** Blocks that need the block behind or above them first. */
    static boolean hangs(BlockState s) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        return id.getNamespace().equals("indcomplex") && (id.getPath().startsWith("garage_door_") || id.getPath().equals("wall_shelf")
                || id.getPath().equals("sign_board") || id.getPath().equals("goods_sign"));
    }

    static void wallLamp(Blueprint bp, int x, int y, int z, Direction away) { bp.set(x, y, z, Lamps.wall(away)); }
    static void flood(Blueprint bp, int x, int y, int z, Direction away) { bp.set(x, y, z, Lamps.flood(away)); }
}
