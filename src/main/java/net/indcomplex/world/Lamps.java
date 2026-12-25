/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class Lamps {
    private Lamps() {}

    /** Flat square panel under a ceiling. Goes in the top AIR cell of the room, directly under the ceiling block. */
    public static BlockState ceiling() { return lamp("light_panel", Direction.DOWN, false); }
    /** Long tube under a ceiling (top air cell). alongX: tube runs east-west. */
    public static BlockState tube(boolean alongX) { return lamp("light_tube", Direction.DOWN, alongX); }
    /** Big hanging hall lamp for rooms 6+ high (top air cell). */
    public static BlockState highbay() { return lamp("light_highbay", Direction.DOWN, false); }
    /** Lamp on a wall; away = the direction it points, away from the wall block behind it. */
    public static BlockState wall(Direction away) { return lamp("light_wall", away, false); }
    /** Flood light on a wall or under a canopy; away = the direction it points. */
    public static BlockState flood(Direction away) { return lamp("light_flood", away, false); }
    /** Neon strip (shop fronts, casino). */
    public static BlockState neon(Direction away, boolean alt) { return lamp("light_neon", away, alt); }

    /** Street light, 7 high, on solid ground: base = first air block. Needs 7 free blocks above the ground. set = your canvas' place call. */
    public static void street(BiConsumer<BlockPos, BlockState> set, BlockPos base, Direction facing) {
        Block b = find("street_light");
        if (b == null) {
            for (int i = 0; i < 6; i++) set.accept(base.above(i), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
            set.accept(base.above(6), Blocks.SEA_LANTERN.defaultBlockState());
            return;
        }
        for (int i = 0; i < 7; i++) {
            BlockState s = with(with(b.defaultBlockState(), "part", i == 0 ? "base" : i == 6 ? "head" : "pole"), "facing", facing.getSerializedName());
            set.accept(base.above(i), with(s, "lit", "true"));
        }
    }

    private static BlockState lamp(String id, Direction facing, boolean alt) {
        Block b = find(id);
        if (b == null) return Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, facing);
        return with(with(with(b.defaultBlockState(), "facing", facing.getSerializedName()), "alt", Boolean.toString(alt)), "lit", "true");
    }
    private static Block find(String id) { return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", id)).orElse(null); }
    private static BlockState with(BlockState s, String prop, String value) {
        Property<?> p = s.getBlock().getStateDefinition().getProperty(prop);
        return p == null ? s : set(s, p, value);
    }
    private static <T extends Comparable<T>> BlockState set(BlockState s, Property<T> p, String value) {
        return p.getValue(value).map(v -> s.setValue(p, v)).orElse(s);
    }
}
