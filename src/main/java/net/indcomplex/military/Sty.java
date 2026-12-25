/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.military;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/** Per-nation look of bases and outposts. */
final class Sty {
    final String id;
    BlockState wall, wall2, trim, roof, pave, apron, hangA, hangB, frame, hesco1, hesco2, flagA, flagB, post, pane, crate;
    BlockState[] ground;
    Block roofStair = Blocks.STONE_BRICK_STAIRS, door = Blocks.IRON_DOOR;
    boolean camo, stilts;
    Sty(String id) { this.id = id; }
    static BlockState s(Block b) { return b.defaultBlockState(); }

    static final Map<String, Sty> ALL = new HashMap<>();
    static Sty get(String n) { if (ALL.isEmpty()) init(); return ALL.getOrDefault(n, ALL.get("ostrand")); }
    private static void init() {
        Sty o = new Sty("ostrand");
        o.wall = B.CLG; o.wall2 = B.BRICKS; o.trim = B.CG; o.roof = B.CG; o.pave = B.CLG; o.apron = B.CLG; o.hangA = B.CG; o.hangB = B.CLG; o.frame = B.DEEP_P;
        o.hesco1 = B.SANDSTONE; o.hesco2 = B.CUT_SAND; o.flagA = B.RED_WOOL; o.flagB = B.YELLOW_WOOL; o.post = B.CG; o.pane = B.GRAY_PANE; o.crate = B.DARK_PLANKS;
        o.ground = new BlockState[]{s(Blocks.SNOW_BLOCK), s(Blocks.SNOW_BLOCK), B.GRAVEL, B.COARSE}; o.roofStair = Blocks.DEEPSLATE_TILE_STAIRS;
        ALL.put(o.id, o);
        Sty v = new Sty("valemont");
        v.wall = B.QUARTZ; v.wall2 = B.SMOOTH_QUARTZ; v.trim = B.CBL; v.roof = B.CW; v.pave = B.CLG; v.apron = B.CW; v.hangA = B.CW; v.hangB = B.CLB; v.frame = B.QUARTZ_PIL;
        v.hesco1 = B.CUT_SAND; v.hesco2 = B.SANDSTONE; v.flagA = B.BLUE_WOOL; v.flagB = B.WHITE_WOOL; v.post = B.QUARTZ_PIL; v.pane = B.LB_PANE; v.crate = B.OAK_PLANKS;
        v.ground = new BlockState[]{B.GRASS, B.GRASS, B.GRASS, B.COARSE}; v.roofStair = Blocks.QUARTZ_STAIRS;
        ALL.put(v.id, v);
        Sty r = new Sty("red_mesa");
        r.wall = B.TERRACOTTA; r.wall2 = B.ORANGE_TERRA; r.trim = B.RAW_IRON; r.roof = B.BROWN_TERRA; r.pave = B.CG; r.apron = B.SANDSTONE; r.hangA = B.EXP_CUT; r.hangB = B.WEA_CUT; r.frame = B.RAW_IRON;
        r.hesco1 = B.CUT_SAND; r.hesco2 = B.SANDSTONE; r.flagA = B.ORANGE_WOOL; r.flagB = B.BLACK_WOOL; r.post = B.RAW_IRON; r.pane = B.ORANGE_PANE; r.crate = B.DARK_PLANKS;
        r.ground = new BlockState[]{B.RED_SAND, B.RED_SAND, B.COARSE, B.ORANGE_TERRA}; r.roofStair = Blocks.MUD_BRICK_STAIRS;
        ALL.put(r.id, r);
        Sty g = new Sty("verdant");
        g.wall = s(Blocks.JUNGLE_PLANKS); g.wall2 = B.STONE_BR_M; g.trim = B.SPRUCE_LOG; g.roof = s(Blocks.MOSS_BLOCK); g.pave = B.CG; g.apron = B.CLG; g.hangA = s(Blocks.MOSS_BLOCK); g.hangB = B.GREEN_TERRA; g.frame = B.SPRUCE_LOG;
        g.hesco1 = B.COARSE; g.hesco2 = B.PODZOL; g.flagA = B.GREEN_WOOL; g.flagB = B.WHITE_WOOL; g.post = B.SPRUCE_LOG; g.pane = B.GRAY_PANE; g.crate = B.SPRUCE_PLANKS; g.camo = true;
        g.ground = new BlockState[]{B.GRASS, B.GRASS, B.PODZOL, B.COARSE}; g.roofStair = Blocks.SPRUCE_STAIRS; g.door = Blocks.SPRUCE_DOOR;
        ALL.put(g.id, g);
        Sty i = new Sty("ironhaven");
        i.wall = B.DEEP_BR; i.wall2 = B.DEEP_P; i.trim = B.IRON; i.roof = B.DEEP_T; i.pave = B.CG; i.apron = B.AND_P; i.hangA = B.DEEP_T; i.hangB = B.DEEP_BR; i.frame = B.IRON;
        i.hesco1 = B.ANDESITE; i.hesco2 = B.AND_P; i.flagA = B.CYAN_WOOL; i.flagB = B.WHITE_WOOL; i.post = B.DEEP_P; i.pane = B.GRAY_PANE; i.crate = B.DARK_PLANKS;
        i.ground = new BlockState[]{B.GRAVEL, B.ANDESITE, B.STONE, B.GRAVEL}; i.roofStair = Blocks.DEEPSLATE_TILE_STAIRS;
        ALL.put(i.id, i);
        Sty b = new Sty("brinehold");
        b.wall = B.DARK_PLANKS; b.wall2 = B.COBBLE; b.trim = B.DARK_LOG; b.roof = B.SPRUCE_PLANKS; b.pave = B.CG; b.apron = B.CUT_SAND; b.hangA = B.DARK_PLANKS; b.hangB = B.SPRUCE_PLANKS; b.frame = B.DARK_LOG;
        b.hesco1 = B.SANDSTONE; b.hesco2 = B.CUT_SAND; b.flagA = s(Blocks.PURPLE_WOOL); b.flagB = B.BLACK_WOOL; b.post = B.DARK_LOG; b.pane = B.GRAY_PANE; b.crate = B.OAK_PLANKS;
        b.ground = new BlockState[]{B.SAND, B.SAND, B.GRASS, B.COARSE}; b.roofStair = Blocks.DARK_OAK_STAIRS; b.door = Blocks.DARK_OAK_DOOR;
        ALL.put(b.id, b);
        Sty m = new Sty("saltmarsh");
        m.wall = s(Blocks.MANGROVE_PLANKS); m.wall2 = B.MUD_BR; m.trim = s(Blocks.MANGROVE_LOG); m.roof = B.SPRUCE_PLANKS; m.pave = B.CG; m.apron = s(Blocks.MANGROVE_PLANKS); m.hangA = s(Blocks.MANGROVE_PLANKS); m.hangB = B.SPRUCE_PLANKS;
        m.frame = s(Blocks.MANGROVE_LOG); m.hesco1 = B.PACKED_MUD; m.hesco2 = B.MUD_BR; m.flagA = s(Blocks.GREEN_WOOL); m.flagB = B.YELLOW_WOOL; m.post = s(Blocks.MANGROVE_LOG); m.pane = B.GRAY_PANE; m.crate = B.SPRUCE_PLANKS;
        m.stilts = true; m.ground = new BlockState[]{s(Blocks.MUD), s(Blocks.MUD), B.PACKED_MUD, B.GRASS}; m.roofStair = Blocks.MANGROVE_STAIRS; m.door = Blocks.MANGROVE_DOOR;
        ALL.put(m.id, m);
        Sty t = new Sty("tarnfell");
        t.wall = B.STONE_BR; t.wall2 = s(Blocks.SPRUCE_PLANKS); t.trim = B.DEEP_P; t.roof = B.DEEP_T; t.pave = B.CLG; t.apron = B.AND_P; t.hangA = B.CLG; t.hangB = B.CG; t.frame = B.DEEP_P;
        t.hesco1 = B.ANDESITE; t.hesco2 = B.AND_P; t.flagA = B.WHITE_WOOL; t.flagB = B.CYAN_WOOL; t.post = B.DEEP_P; t.pane = B.GRAY_PANE; t.crate = B.SPRUCE_PLANKS;
        t.ground = new BlockState[]{B.STONE}; t.roofStair = Blocks.DEEPSLATE_TILE_STAIRS; t.door = Blocks.SPRUCE_DOOR;
        ALL.put(t.id, t);
        Sty k = new Sty("kaldera");
        k.wall = B.BASALT; k.wall2 = B.BS_BR; k.trim = B.CO; k.roof = B.CG; k.pave = B.CG; k.apron = B.BS_P; k.hangA = B.CG; k.hangB = B.CO; k.frame = B.BS_P;
        k.hesco1 = B.BS; k.hesco2 = B.BS_P; k.flagA = B.ORANGE_WOOL; k.flagB = B.BLACK_WOOL; k.post = B.BS_P; k.pane = B.ORANGE_PANE; k.crate = B.DARK_PLANKS;
        k.ground = new BlockState[]{s(Blocks.DEEPSLATE)}; k.roofStair = Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS;
        ALL.put(k.id, k);
        Sty u = new Sty("sunreach");
        u.wall = B.CW; u.wall2 = B.CUT_SAND; u.trim = B.CO; u.roof = B.CUT_SAND; u.pave = B.CLG; u.apron = B.CUT_SAND; u.hangA = B.CW; u.hangB = B.CY; u.frame = B.CUT_SAND;
        u.hesco1 = B.CUT_SAND; u.hesco2 = B.SANDSTONE; u.flagA = B.YELLOW_WOOL; u.flagB = B.CYAN_WOOL; u.post = B.QUARTZ_PIL; u.pane = B.LB_PANE; u.crate = B.OAK_PLANKS;
        u.ground = new BlockState[]{B.GRASS}; u.roofStair = Blocks.SMOOTH_SANDSTONE_STAIRS;
        ALL.put(u.id, u);
    }
}
