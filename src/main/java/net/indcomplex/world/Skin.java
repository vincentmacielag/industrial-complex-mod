/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.look.Look;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.IdentityHashMap;
import java.util.Map;

public final class Skin {
    private Skin() {}

    private interface Rule { String id(Pal p, int y); }
    /** Palette of one nation: which painted wall stands for white/grey/blue/green/warm concrete, which brick and roof it uses. */
    private record Pal(String white, String grey, String blue, String green, String warm, String brick, String roof, String solid) {
        Pal(String white, String grey, String blue, String green, String warm, String brick, String roof) { this(white, grey, blue, green, warm, brick, roof, null); }
        /** regional wall: replaces the white/grey/warm plaster (null = painted plaster) */
    }

    private static final Pal DEFAULT = new Pal("white", "grey", "blue", "green", "terracotta", "red", "slate");
    private static final Map<String, Pal> PAL = Map.ofEntries(
            Map.entry("spawn", new Pal("white", "grey", "blue", "green", "cream", "red", "slate")),
            Map.entry("ostrand", new Pal("grey", "grey", "blue", "green", "terracotta", "red", "slate", "concrete_panel")),
            Map.entry("valemont", new Pal("white", "white", "blue", "blue", "cream", "buff", "roof_tile_orange")),
            Map.entry("red_mesa", new Pal("cream", "terracotta", "blue", "green", "terracotta", "brown", "roof_tin", "mud_plaster")),
            Map.entry("verdant", new Pal("white", "grey", "blue", "green", "cream", "brown", "roof_corrugated")),
            Map.entry("ironhaven", new Pal("grey", "grey", "blue", "blue", "grey", "red", "slate")),
            Map.entry("brinehold", new Pal("cream", "grey", "blue", "green", "terracotta", "brown", "roof_tin")),
            Map.entry("saltmarsh", new Pal("cream", "grey", "blue", "green", "cream", "buff", "roof_corrugated")),
            Map.entry("tarnfell", new Pal("white", "white", "blue", "green", "cream", "brown", "slate", "wood_dark_carved")),
            Map.entry("kaldera", new Pal("white", "grey", "terracotta", "green", "terracotta", "brown", "roof_tile_dark")),
            Map.entry("sunreach", new Pal("cream", "cream", "blue", "green", "terracotta", "red", "slate")),
            Map.entry("town", new Pal("white", "grey", "blue", "green", "cream", "red", "slate")),
            Map.entry("industry", new Pal("grey", "grey", "blue", "green", "terracotta", "red", "roof_corrugated")),
            Map.entry("desert", new Pal("cream", "cream", "blue", "green", "terracotta", "brown", "roof_tin", "plaster_worn")),
            Map.entry("dust_reckoning", new Pal("cream", "cream", "blue", "green", "terracotta", "brown", "roof_tin", "plaster_worn")));

    private static final Map<Block, Rule> RULES = new IdentityHashMap<>();
    private static final Map<Block, String> KIND = new IdentityHashMap<>();   // "full", "stairs", "slab": which family the vanilla block belongs to
    private static boolean ready;

    private static String wall(String name, int y) { return y == 1 ? "wall_" + name + "_base" : "wall_" + name; }

    private static void rule(Block b, Rule r) { RULES.put(b, r); }
    private static void family(Block full, Block stairs, Block slab, Rule r) {
        if (full != null) { RULES.put(full, r); }
        if (stairs != null) { RULES.put(stairs, (p, y) -> { String s = r.id(p, y); return s == null ? null : s + "_stairs"; }); }
        if (slab != null) { RULES.put(slab, (p, y) -> { String s = r.id(p, y); return s == null ? null : s + "_slab"; }); }
    }

    private static synchronized void init() {
        if (ready) return;
        // ---- ground layer (street level and floors, y <= 0)
        rule(Blocks.GRAY_CONCRETE, (p, y) -> y <= 0 ? (p == INDUSTRY ? "epoxy_floor" : "asphalt") : null);
        rule(Blocks.YELLOW_CONCRETE, (p, y) -> y <= 0 ? "road_yellow" : null);
        rule(Blocks.WHITE_CONCRETE, (p, y) -> y <= 0 ? "road_white" : p.solid != null && !p.solid.startsWith("wood") ? p.solid : wall(p.white, y));
        rule(Blocks.LIGHT_GRAY_CONCRETE, (p, y) -> y <= 0 ? "sidewalk" : p.solid != null && !p.solid.startsWith("wood") ? p.solid : wall(p.grey, y));
        rule(Blocks.POLISHED_ANDESITE, (p, y) -> y <= 0 ? "sidewalk" : null);
        rule(Blocks.SMOOTH_STONE, (p, y) -> y <= 0 ? "sidewalk" : null);
        rule(Blocks.OAK_PLANKS, (p, y) -> y == 0 ? "parquet" : null);
        rule(Blocks.QUARTZ_BLOCK, (p, y) -> y == 0 ? "marble_light" : null);
        rule(Blocks.SMOOTH_QUARTZ, (p, y) -> y == 0 ? "marble_light" : null);
        // ---- walls (y > 0): the concretes become painted plaster with a darker base strip on the first row
        rule(Blocks.LIGHT_BLUE_CONCRETE, (p, y) -> y <= 0 ? null : wall(p.blue, y));
        rule(Blocks.BLUE_CONCRETE, (p, y) -> y <= 0 ? null : wall(p.blue, y));
        rule(Blocks.CYAN_CONCRETE, (p, y) -> y <= 0 ? null : wall(p.blue, y));
        rule(Blocks.GREEN_CONCRETE, (p, y) -> y <= 0 ? null : wall(p.green, y));
        rule(Blocks.LIME_CONCRETE, (p, y) -> y <= 0 ? null : wall(p.green, y));
        rule(Blocks.RED_CONCRETE, (p, y) -> y <= 0 ? null : p.solid != null && !p.solid.startsWith("wood") ? p.solid : wall(p.warm, y));
        rule(Blocks.DARK_OAK_PLANKS, (p, y) -> y > 0 && p.solid != null && p.solid.startsWith("wood") ? p.solid : null);
        rule(Blocks.SPRUCE_PLANKS, (p, y) -> y > 0 && p.solid != null && p.solid.startsWith("wood") ? p.solid : null);
        rule(Blocks.ORANGE_CONCRETE, (p, y) -> y <= 0 ? null : wall(p.warm, y));
        // ---- brick, roofs
        family(Blocks.BRICKS, Blocks.BRICK_STAIRS, Blocks.BRICK_SLAB, (p, y) -> "brick_" + p.brick);
        family(Blocks.MUD_BRICKS, Blocks.MUD_BRICK_STAIRS, Blocks.MUD_BRICK_SLAB, (p, y) -> "mud_brick");
        family(Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, (p, y) -> y >= 3 ? (p.roof.equals("slate") ? "roof_slate" : p.roof) : null);
        rule(Blocks.GRAVEL, (p, y) -> y >= 3 ? "roof_gravel" : null);
        // ---- desert plaster
        rule(Blocks.SMOOTH_SANDSTONE, (p, y) -> "plaster_worn".equals(p.solid) && y > 0 ? "plaster_worn" : null);
        ready = true;
    }
    private static final Pal INDUSTRY = PAL.get("industry"), DESERT = PAL.get("desert");

    public static boolean enabled() {
        try { return !WorldConfig.SPEC.isLoaded() || WorldConfig.CUSTOM_BUILDING_BLOCKS.get(); } catch (Exception e) { return true; }
    }

    /** Swap with the height unknown (treated as wall height). */
    public static BlockState of(BlockState vanilla, String nation, String kind) { return of(vanilla, nation, kind, 2); }

    public static BlockState of(BlockState vanilla, String nation, String kind, int y) {
        if (nation == null || vanilla == null) return vanilla;
        if (!ready) init();
        Rule r = RULES.get(vanilla.getBlock());
        if (r == null || !enabled()) return vanilla;
        String id = r.id(PAL.getOrDefault(nation, DEFAULT), y);
        if (id == null) return vanilla;
        Block nb = Look.get(id);
        if (nb == null) return vanilla;
        BlockState out = nb.defaultBlockState();
        for (Property<?> pr : vanilla.getProperties()) out = copy(vanilla, out, pr);
        return out;
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> p) {
        if (!to.hasProperty(p)) return to;
        return to.setValue(p, from.getValue(p));
    }
}
