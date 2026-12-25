/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.IndComplex;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class NationStall {
    private NationStall() {}

    /** nation -> {stripe A, stripe B, wood} */
    private static String[] palette(String nation) {
        return switch (nation) {
            case "ostrand" -> new String[]{"blue", "white", "dark_oak"};
            case "valemont" -> new String[]{"green", "white", "oak"};
            case "red_mesa" -> new String[]{"red", "orange", "acacia"};
            case "verdant" -> new String[]{"lime", "yellow", "jungle"};
            case "ironhaven" -> new String[]{"gray", "red", "spruce"};
            case "brinehold" -> new String[]{"cyan", "white", "spruce"};
            case "saltmarsh" -> new String[]{"light_blue", "white", "mangrove"};
            case "sunreach" -> new String[]{"orange", "white", "birch"};
            case "kaldera" -> new String[]{"black", "orange", "dark_oak"};
            case "tarnfell" -> new String[]{"purple", "light_gray", "spruce"};
            default -> new String[]{"brown", "white", "oak"};
        };
    }

    private static final String[] WARES = {"food", "boxes", "outdoor", "tools", "steel", "clothing"};

    /** f = from the old seller's cell (x,y,z) into the stall. */
    public static void draw(Arch.Put put, String nation, int x, int y, int z, Direction f, int salt) {
        draw(put, palette(nation), WARES[Math.floorMod(salt, WARES.length)], WARES[Math.floorMod(salt + 3, WARES.length)], x, y, z, f);
    }

    /** p = {stripe A, stripe B, wood}. */
    static void draw(Arch.Put put, String[] p, String goods, String other, int x, int y, int z, Direction f) {
        Direction street = f.getOpposite();
        for (int u = -2; u <= 2; u++) for (int v = 1; v <= 3; v++) for (int dy = 0; dy <= 4; dy++) set(put, x, y + dy, z, f, u, v, mc("air"));
        BlockState post = mc(p[2] + "_fence");
        for (int u : new int[]{-2, 2}) for (int v : new int[]{1, 3}) for (int dy = 0; dy <= 3; dy++) set(put, x, y + dy, z, f, u, v, post);
        set(put, x, y, z, f, -1, 1, fx("goods_bin", street, goods));
        set(put, x, y, z, f, 0, 1, fx("checkout_counter", street, null));
        set(put, x, y + 1, z, f, 0, 1, fx("cash_register", street, null));
        set(put, x, y, z, f, 1, 1, fx("display_case", street, other));
        Direction in = f.getClockWise();   // +u
        set(put, x, y, z, f, -2, 2, fx("goods_stack", in, goods));
        set(put, x, y, z, f, 2, 2, mc("barrel"));
        for (int u = -1; u <= 1; u++) {
            BlockState shelf = fx("store_shelf", street, u == 0 ? other : goods);
            set(put, x, y, z, f, u, 3, with(shelf, "half", "lower"));
            set(put, x, y + 1, z, f, u, 3, with(shelf, "half", "upper"));
        }
        for (int u = -2; u <= 2; u++) {
            BlockState wool = mc(((u & 1) == 0 ? p[0] : p[1]) + "_wool");
            set(put, x, y + 3, z, f, u, 1, u == 0 ? fx("goods_sign", street, goods) : wool);   // front valance with the goods picture
            for (int v = 1; v <= 3; v++) set(put, x, y + 4, z, f, u, v, wool);
        }
    }

    private static void set(Arch.Put put, int x, int y, int z, Direction f, int u, int v, BlockState s) {
        Direction r = f.getClockWise();
        put.set(x + r.getStepX() * u + f.getStepX() * v, y, z + r.getStepZ() * u + f.getStepZ() * v, s);
    }

    static BlockState mc(String id) { return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(id)).defaultBlockState(); }

    static BlockState fx(String id, Direction facing, String goods) {
        BlockState st = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, id)).defaultBlockState();
        st = with(st, "facing", facing.getName());
        return goods == null ? st : with(st, "goods", goods);
    }

    static BlockState with(BlockState st, String name, String value) {
        Property<?> p = st.getBlock().getStateDefinition().getProperty(name);
        return p == null ? st : withValue(st, p, value);
    }

    private static <T extends Comparable<T>> BlockState withValue(BlockState st, Property<T> p, String value) {
        return p.getValue(value).map(v -> st.setValue(p, v)).orElse(st);
    }
}
