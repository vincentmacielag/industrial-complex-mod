/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.core.Companies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** The Industrial Exchange: spawn town, 112 x 104. Local origin = north-west corner; plaza centre (56,52). */
final class Town {
    private Town() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    static final int CX = 56, CZ = 52;
    /** Local z of the centre line of the road that leaves the plaza to the west, between the market hall and the bank. */
    static final int WEST_ROAD_Z = 35;

    /** Where players spawn: north end of the plaza, facing south, so the whole town is in view. */
    static BlockPos spawnPoint(BlockPos center) { return center.offset(0, 1, -18); }

    static String[] lines(String name) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : name.split(" ")) {
            if (cur.length() > 0 && cur.length() + 1 + w.length() > 15) { out.add(cur.toString()); cur = new StringBuilder(); }
            if (cur.length() > 0) cur.append(' ');
            cur.append(w);
        }
        if (cur.length() > 0) out.add(cur.toString());
        while (out.size() < 4) out.add("");
        return out.subList(0, 4).toArray(new String[0]);
    }

    /**
     * An entrance in a straight wall, one letter per cell: P = post, G = glass, D = door leaf (always two side by side). The opening is exactly as
     * big as the doors: glass above them, a lintel at height `top`, posts at the sides and nothing in the way in front or behind.
     * alongX: the wall runs along x at z = line, starting at x = from (otherwise the other way round). out = the way you leave the building.
     */
    static void front(Canvas c, boolean alongX, int line, int from, String plan, Direction out, Block door, BlockState post, BlockState lintel, BlockState glass, int top) {
        for (int i = 0; i < plan.length(); i++) {
            int x = alongX ? from + i : line, z = alongX ? line : from + i;
            char ch = plan.charAt(i);
            if (ch == 'P') { c.fill(x, 1, z, x, top, z, post); continue; }
            c.fill(x, 1, z, x, top, z, glass);
            c.set(x, top, z, lintel);
            if (ch != 'D') continue;
            for (int s = -1; s <= 1; s += 2) { int fx = x + out.getStepX() * s, fz = z + out.getStepZ() * s; c.fill(fx, 1, fz, fx, 2, fz, B.AIR); }
            c.door(x, 1, z, door, out.getOpposite());
        }
    }
    /** A slab awning over an entrance with a lantern under each end. */
    static void awning(Canvas c, boolean alongX, int line, int from, int len, Direction out, int y, int depth, Block slab) {
        for (int i = 0; i < len; i++) for (int d = 1; d <= depth; d++) {
            int x = (alongX ? from + i : line) + out.getStepX() * d, z = (alongX ? line : from + i) + out.getStepZ() * d;
            c.slab(x, y, z, slab, false);
            if (d == 1 && (i == 0 || i == len - 1)) c.set(x, y - 1, z, Lamps.flood(Direction.DOWN));
        }
    }

    static final int GOLD = 0xFFD75E;
    /** Centre of the reserved 11x11 substation lot (set while the town is recorded). */
    static volatile BlockPos substationAt;

    static void lit(Canvas c, int x1, int z1, int x2, int z2, int y) {
        c.fill(x1, y, z1, x2, y, z2, B.CW);
        BlockState lamp = y >= 7 ? Lamps.highbay() : Lamps.ceiling();
        for (int z = z1 + 2; z <= z2 - 1; z += 5) for (int x = x1 + 2; x <= x2 - 1; x += 5) c.set(x, y - 1, z, lamp);
    }


    /** Stall by the fountain that buys anything you dig, chop, farm or loot in normal Minecraft. */
    static void materialsStall030(Canvas c) {
        final int x1 = 42, x2 = 48, z1 = 44, z2 = 48;
        for (int x : new int[]{x1, x2}) for (int z : new int[]{z1, z2}) c.fill(x, 1, z, x, 3, z, B.DARK_LOG);
        for (int x = x1 + 1; x < x2; x++) { c.set(x, 1, z1, Blocks.BARREL.defaultBlockState()); c.slab(x, 2, z1, Blocks.DARK_OAK_SLAB, false); }
        for (int z = z1 + 1; z < z2; z++) { c.set(x1, 1, z, B.DARK_PLANKS); c.set(x2, 1, z, B.DARK_PLANKS); }
        Block[] low = {Blocks.RAW_IRON_BLOCK, Blocks.OAK_LOG, Blocks.COBBLESTONE, Blocks.HAY_BLOCK, Blocks.RAW_COPPER_BLOCK}, high = {Blocks.IRON_ORE, Blocks.OAK_LOG, Blocks.STONE, Blocks.PUMPKIN, Blocks.COAL_ORE};
        for (int i = 0; i < 5; i++) { c.set(x1 + 1 + i, 1, z2, low[i].defaultBlockState()); c.set(x1 + 1 + i, 2, z2, high[i].defaultBlockState()); }
        for (int x = x1 - 1; x <= x2 + 1; x++) c.fill(x, 4, z1 - 1, x, 4, z2, ((x & 1) == 0 ? Blocks.GREEN_WOOL : Blocks.WHITE_WOOL).defaultBlockState());
        c.fill(x1 - 1, 5, z1 - 1, x2 + 1, 5, z1 - 1, B.DARK_PLANKS); c.fill(x2 + 1, 5, z1, x2 + 1, 5, z2, B.DARK_PLANKS);
        for (int x : new int[]{x1 + 1, x2 - 1}) c.set(x, 3, z1 + 1, Lamps.flood(Direction.DOWN));
        c.label(45.5, 5.14, z1 - 1.06, N, 2.8f, "WE BUY MATERIALS", GOLD); c.label(x2 + 2.06, 5.14, 46, E, 2.8f, "SELL HERE", GOLD);
        c.sign(44, 1, z1 - 1, N, Blocks.OAK_WALL_SIGN, "Ore, stone, wood,", "crops, meat,", "mob drops:", "cash on the spot"); c.sign(46, 1, z1 - 1, N, Blocks.OAK_WALL_SIGN, "Got a Tablet?", "Market > SELL", "works anywhere", "");
        c.npc(45, 1, z1 + 1, "miners_exchange", "salesperson");
    }
    static void materialsStall(Canvas c) {
        final int x1 = 42, x2 = 48, z1 = 44, z2 = 48;
        for (int x : new int[]{x1, x2}) for (int z : new int[]{z1, z2}) c.fill(x, 1, z, x, 3, z, B.DARK_LOG);
        c.set(x1 + 1, 1, z1, NationStall.fx("goods_bin", N, "steel")); c.set(x1 + 2, 1, z1, NationStall.fx("display_case", N, "parts"));
        c.set(x1 + 3, 1, z1, NationStall.fx("checkout_counter", N, null)); c.set(x1 + 3, 2, z1, NationStall.fx("cash_register", N, null));
        c.set(x1 + 4, 1, z1, NationStall.fx("checkout_counter", N, null)); c.set(x1 + 5, 1, z1, NationStall.fx("goods_bin", N, "boxes"));
        for (int z = z1 + 1; z < z2; z++) { c.set(x1, 1, z, NationStall.fx("goods_stack", E, z % 2 == 0 ? "steel" : "boxes")); c.set(x2, 1, z, NationStall.fx("goods_stack", W, z % 2 == 0 ? "parts" : "steel")); }
        for (int x = x1 + 1; x < x2; x++) {
            BlockState shelf = NationStall.fx("store_shelf", N, x % 2 == 0 ? "steel" : "parts");
            c.set(x, 1, z2, NationStall.with(shelf, "half", "lower")); c.set(x, 2, z2, NationStall.with(shelf, "half", "upper"));
        }
        for (int x = x1 - 1; x <= x2 + 1; x++) c.fill(x, 4, z1 - 1, x, 4, z2, ((x & 1) == 0 ? Blocks.GREEN_WOOL : Blocks.WHITE_WOOL).defaultBlockState());
        c.fill(x1 - 1, 5, z1 - 1, x2 + 1, 5, z1 - 1, B.DARK_PLANKS); c.fill(x2 + 1, 5, z1, x2 + 1, 5, z2, B.DARK_PLANKS);
        for (int x : new int[]{x1 + 1, x2 - 1}) c.set(x, 3, z1 + 1, Lamps.flood(Direction.DOWN));
        c.label(45.5, 5.14, z1 - 1.06, N, 2.8f, "WE BUY MATERIALS", GOLD); c.label(x2 + 2.06, 5.14, 46, E, 2.8f, "SELL HERE", GOLD);
        c.sign(44, 1, z1 - 1, N, Blocks.OAK_WALL_SIGN, "Ore, stone, wood,", "crops, meat,", "mob drops:", "cash on the spot"); c.sign(46, 1, z1 - 1, N, Blocks.OAK_WALL_SIGN, "Got a Tablet?", "Market > SELL", "works anywhere", "");
        c.npc(45, 1, z1 + 1, "miners_exchange", "salesperson");
    }

    static void build(Canvas c) {
        final int WD = 112, D = 104;
        c.pendants = true;                       // lamps on chains in the high halls, never lit floor tiles
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.GRASS);
        // ---------------------------------------------------------- grounds
        for (int x = 3; x < WD - 3; x += 9) { Kit.tree(c, x, 3, 5 + c.hash(x, 1, 1) % 3); if (x + 4 < 49 || x + 4 > 63) Kit.tree(c, x + 4, D - 3, 5 + c.hash(x, 2, 2) % 3); }
        for (int z = 12; z < D - 6; z += 11) { if (z != 34) Kit.tree(c, 2, z, 5); if (z > 40) Kit.tree(c, WD - 3, z, 5); }
        Kit.flowers(c, 0, 0, WD - 1, 5);
        // main avenue + plaza
        c.fillPick(52, 0, 31, 60, 0, D - 1, B.AND_P, B.ANDESITE, B.SMOOTH, B.AND_P, B.CLG);
        c.fill(52, 0, 31, 52, 0, D - 1, B.STONE_BR); c.fill(60, 0, 31, 60, 0, D - 1, B.STONE_BR);
        c.shape(34, 0, 33, 78, 0, 71, (x, y, z) -> {
            boolean border = x == 34 || x == 78 || z == 33 || z == 71;
            if (border) return B.STONE_BR;
            return ((x / 2 + z / 2) & 1) == 0 ? B.DIO_P : B.AND_P;
        });
        // spur paths to the buildings
        c.fill(27, 0, 47, 33, 0, 51, B.PATH); c.fill(79, 0, 47, 85, 0, 51, B.PATH);
        c.fill(34, 0, 72, 51, 0, 75, B.PATH); c.fill(61, 0, 72, 83, 0, 75, B.PATH);
        c.fill(29, 0, 65, 33, 0, 73, B.PATH);                                          // forecourt of the machine store, open to the plaza
        c.fill(77, 0, 76, 82, 0, 77, B.PATH);                                          // to the machinists' hall
        c.fill(0, 0, 31, 92, 0, 32, B.PATH);
        // west road: plaza -> town edge, carried on by SpawnRoads to the houses and the casino
        c.fill(0, 0, WEST_ROAD_Z - 2, 33, 0, WEST_ROAD_Z + 2, B.CG);
        for (int x = 1; x <= 32; x += 4) c.fill(x, 0, WEST_ROAD_Z, x + 1, 0, WEST_ROAD_Z, B.CY);
        // east road: plaza -> along the market hall -> gate of the Industrial Park
        c.fill(79, 0, 33, 109, 0, 37, B.CG);
        for (int x = 80; x <= 100; x += 4) c.fill(x, 0, 35, x + 1, 0, 35, B.CY);
        c.fill(103, 0, 9, 109, 0, 37, B.CG); c.fill(103, 0, 9, WD - 1, 0, 15, B.CG);
        for (int z = 17; z <= 33; z += 4) c.fill(106, 0, z, 106, 0, z + 1, B.CY);
        for (int z = 18; z <= 34; z += 8) Kit.lamp(c, 102, z, 4);
        Arch.Put put = (x, y, z, st) -> c.set(x, y, z, st);
        // stepped fountain (own build, same look as the kit's: three round tiers, water spouting from a small bowl, no white pillar)
        c.cyl(CX, CZ, 6.5, 0, 1, B.STONE_BR); c.cyl(CX, CZ, 5.5, 1, 1, B.WATER);
        c.cyl(CX, CZ, 4.5, 1, 2, B.STONE_BR); c.cyl(CX, CZ, 3.5, 2, 2, B.WATER);
        c.cyl(CX, CZ, 2.2, 2, 3, B.STONE_BR); c.cyl(CX, CZ, 1.4, 3, 3, B.WATER);
        c.fill(CX, 3, CZ, CX, 4, CZ, B.STONE_BR); c.set(CX, 5, CZ, B.WATER);
        for (int[] d : new int[][]{{6, 0}, {-6, 0}, {0, 6}, {0, -6}}) c.set(CX + d[0], 2, CZ + d[1], Lamps.flood(Direction.UP));
        plazaShops(c);
        Arch.prop(put, "spawn", "cafe", 37, 0, 58, N, 31); Arch.prop(put, "spawn", "cafe", 68, 0, 58, N, 32);
        for (int[] t : new int[][]{{36, 44}, {73, 44}, {36, 64}, {73, 64}, {47, 40}, {63, 40}}) Arch.prop(put, "spawn", "planter_tree", t[0], 0, t[1], N, t[0] * 7 + t[1]);
        for (int a = 0; a < 8; a++) { if (a >= 1 && a <= 3) continue;   // no posts between the fountain and the direction boards
            int bx = CX + (int) Math.round(Math.cos(a * Math.PI / 4) * 8.5), bz = CZ + (int) Math.round(Math.sin(a * Math.PI / 4) * 8.5); Kit.lamp(c, bx, bz, 5); }
        Defense.flag(c, CX + 12, CZ - 14, 9);   // Spawn Town flag on the plaza
        // welcome sign and banner poles at the spawn side
        c.fill(CX - 4, 1, 66, CX - 4, 5, 66, B.DARK_LOG); c.fill(CX + 4, 1, 66, CX + 4, 5, 66, B.DARK_LOG); c.fill(CX - 4, 5, 66, CX + 4, 5, 66, B.DARK_PLANKS);
        c.sign(CX, 5, 67, S, Blocks.DARK_OAK_WALL_SIGN, "INDUSTRIAL", "EXCHANGE", "Est. 1998", "");
        c.sign(CX, 5, 65, N, Blocks.DARK_OAK_WALL_SIGN, "Welcome to the", "INDUSTRIAL", "EXCHANGE", "");
        c.fill(CX - 4, 6, 66, CX + 4, 6, 66, B.DARK_PLANKS);
        c.label(CX + 0.5, 6.12, 65.94, N, 3f, "\u2191 TRAIN STATION \u2191", GOLD); c.label(CX + 0.5, 6.12, 67.06, S, 3f, "TOWN CENTRE", GOLD);
        // which way to what: two boards beside the gate, readable from the spawn point and from the avenue
        for (int x : new int[]{45, 62}) {
            for (int px : new int[]{x, x + 5}) c.fill(px, 1, 66, px, 2, 66, B.DARK_FENCE);
            c.fill(x, 3, 66, x + 5, 5, 66, B.DARK_PLANKS);
        }
        c.label(48, 3.38, 65.94, N, 2.1f, "MACHINE STORE \u2192\nBANK \u2192\nREAL ESTATE \u2192\nHOUSES, CASINO \u2192", GOLD);
        c.label(65, 3.38, 65.94, N, 2.1f, "\u2190 CONTRACTS\n\u2190 SECURITY\n\u2190 MACHINISTS\n\u2190 INDUSTRIAL PARK", GOLD);
        c.label(48, 3.38, 67.06, S, 2.1f, "\u2190 MACHINE STORE\n\u2190 BANK\n\u2190 REAL ESTATE\n\u2190 HOUSES, CASINO", GOLD);
        c.label(65, 3.38, 67.06, S, 2.1f, "CONTRACTS \u2192\nSECURITY \u2192\nMACHINISTS \u2192\nINDUSTRIAL PARK \u2192", GOLD);
        // names on the buildings
        c.label(32, 10.4, 72.94, N, 4.4f, "MACHINE STORE", GOLD);
        c.label(32.06, 9.1, 49.5, E, 3.4f, "BANK", GOLD);
        c.label(80.94, 7.1, 49.5, W, 3.2f, "CONTRACT OFFICE", GOLD);
        c.label(25.06, 6.1, 67, E, 2.8f, "REAL ESTATE", GOLD);
        c.label(82.94, 7.4, 67, W, 3.6f, "SECURITY", GOLD);
        c.label(80, 7.06, 77.94, N, 2.6f, "MACHINISTS", GOLD);
        for (int x : new int[]{CX - 3, CX + 3}) { c.banner(x, 4, 67, S, Blocks.ORANGE_WALL_BANNER); c.banner(x, 4, 65, N, Blocks.ORANGE_WALL_BANNER); }
        // plaza benches, lamps, planters
        for (int[] t : new int[][]{{40, 40}, {72, 40}, {40, 66}, {72, 66}, {40, 52}, {72, 52}}) {
            c.fill(t[0], 1, t[1], t[0], 1, t[1], B.DARK_FENCE);
            c.stair(t[0] - 1, 1, t[1], Blocks.SPRUCE_STAIRS, E, false); c.stair(t[0] + 1, 1, t[1], Blocks.SPRUCE_STAIRS, W, false);
            c.set(t[0] - 2, 1, t[1], B.DARK_FENCE); c.set(t[0] + 2, 1, t[1], B.DARK_FENCE);
            c.set(t[0] + 3, 1, t[1], Blocks.FLOWER_POT.defaultBlockState());
        }
        for (int x = 36; x <= 76; x += 8) { Kit.lamp(c, x, x == 36 ? 39 : 34, 5); Kit.lamp(c, x, 70, 5); }
        for (int x = 4; x <= 32; x += 9) Kit.lamp(c, x, 32, 4);
        for (int z = 76; z < D - 3; z += 8) { Kit.lamp(c, 51, z, 5); Kit.lamp(c, 61, z, 5); }

        // north: the west spur and the east road go on into the north district (see NorthDistrict)
        c.fill(5, 0, 0, 11, 0, 34, B.CG); for (int z = 1; z <= 31; z += 4) c.fill(8, 0, z, 8, 0, z + 1, B.CY);
        c.fill(103, 0, 0, 109, 0, 9, B.CG); for (int z = 1; z <= 7; z += 4) c.fill(106, 0, z, 106, 0, z + 1, B.CY);
        for (int z = 6; z <= 30; z += 12) { Kit.lamp(c, 4, z, 5); Kit.lamp(c, 12, z, 5); }
        for (int px : new int[]{3, 13}) c.fill(px, 1, 22, px, 5, 22, B.DARK_LOG);
        c.fill(3, 6, 22, 13, 6, 22, B.DARK_PLANKS); c.fill(3, 7, 22, 13, 7, 22, B.DARK_PLANKS);
        c.label(8.5, 6.6, 22.06, S, 2.1f, "NORTH DISTRICT\nSHOPS  DINER  CLINIC", GOLD); c.label(8.5, 6.6, 21.94, N, 2.1f, "TOWN CENTRE", GOLD);
        materialsStall(c);
        marketHall(c);
        bank(c);
        contractOffice(c);
        showroom(c);
        machinistsHall(c);
        realtyOffice(c);
        securityOffice(c);
        // ---------------------------------------------------------- for-sale lots
        lot(c, 40, 78, 50, 92, "LOT A");
        lot(c, 62, 78, 71, 92, "LOT B");
        lot(c, 62, 94, 71, 103, "LOT C");
        c.fill(100, 0, 3, 110, 0, 13, B.AND_P); Kit.fenceBox(c, 100, 3, 110, 13, 1); c.fill(104, 1, 13, 106, 1, 13, B.AIR);
        c.fill(104, 0, 14, 106, 0, 20, B.PATH);
        substationAt = c.pos(105, 0, 8);
    }

    // ================================================================= MARKET HALL
    /** The 11 merchants of the hall, in the order of the template's `merchant` marks (idx 0..10). Same companies, roles and shops as the old hand-built hall. */
    static final String[] MARKET_IDS = {"skyline_metals", "keystone_steel", "great_lakes_steel", "bauxite_bay", "northfield_titanium", "apex_superalloys",
            "sparrow_tooling", "volt_wire", "redline_chemical", "rustys_salvage", "bayside_shipyard"};
    /** Town-local corner of the hall template (market_hall.nbt, 83 x 25, front south, no mirroring). */
    static final int MARKET_X = 15, MARKET_Z = 6;

    static void plazaShops(Canvas c) {
        plazaPaving(c);
        c.clear(36, 1, 35, 78, 5, 37);
        Arch.Put put = (x, y, z, st) -> c.set(x, y, z, st);
        Arch.Placed pl = Arch.landmark(put, "spawn", "plaza_shops", 36, 0, 35, S);
        if (pl == null) { net.indcomplex.IndComplex.LOG.error("plaza shops template missing"); return; }
        String[] who = {"trailhead_outfitters", "greenfield_farms", "bedrock_builders", "ridgeway_fuel"};
        int[] at = {39, 47, 67, 75};
        for (int i = 0; i < who.length; i++) c.npcFacing(at[i], 1, 36, who[i], "salesperson", S);
        for (Canvas.Label l : pl.labels()) c.label(l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
    }
    /** The plaza's own paving under the shop strip (the same pattern as the square around it). */
    static void plazaPaving(Canvas c) {
        c.shape(36, 0, 35, 78, 0, 37, (x, y, z) -> x == 78 ? B.STONE_BR : ((x / 2 + z / 2) & 1) == 0 ? B.DIO_P : B.AND_P);
    }
    /** Releases up to 0.2.x: four five-wide stalls with a dealer who sold nothing. Only for SafeSwap. */
    static void plazaStalls026(Canvas c) {
        plazaPaving(c);
        Arch.Put put = (x, y, z, st) -> c.set(x, y, z, st);
        int[] stallX = {38, 45, 67, 74};
        for (int i = 0; i < stallX.length; i++) {
            Arch.prop(put, "spawn", "stall", stallX[i], 0, 35, S, 20 + i);
            c.npcFacing(stallX[i] + 2, 1, 36, "market_stalls", "dealer", S);
        }
    }

    static void marketHall(Canvas c) { marketHall(c, "market_hall"); }
    static void marketHall(Canvas c, String template) {
        Arch.Put put = (x, y, z, st) -> c.set(x, y, z, st);
        // BLEND: footprint x 15..97, z 6..30 (town local), ground level y=0 (the town's own floor layer)
        Arch.Placed pl = Arch.landmark(put, "spawn", template, MARKET_X, 0, MARKET_Z, S);
        if (pl == null) { net.indcomplex.IndComplex.LOG.error("market hall template missing: spawn/{}", template); return; }
        int m = 0;
        for (var mk : pl.marks()) {
            int x = mk.pos().getX(), y = mk.pos().getY(), z = mk.pos().getZ();
            switch (mk.kind()) {
                case "merchant" -> { if (m < MARKET_IDS.length) c.npcFacing(x, y, z, MARKET_IDS[m], "merchant", mk.facing()); m++; }
                case "sign" -> {
                    if (x - MARKET_X == 41) c.sign(x, y, z, mk.facing(), Blocks.DARK_OAK_WALL_SIGN, "MARKET HALL", "Metal, tooling,", "chemicals, salvage", "");
                    else c.sign(x, y, z, mk.facing(), Blocks.DARK_OAK_WALL_SIGN, "SUPPLIERS", "", "", "");
                }
                default -> { }   // door / clerk: informational (the kiosk clerk is not spawned)
            }
        }
        for (Canvas.Label l : pl.labels()) c.label(l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
    }

    // ================================================================= BANK
    static void bank(Canvas c) {
        final int x1 = 6, x2 = 26, z1 = 38, z2 = 60, h = 9;
        Kit.hall(c, x1, z1, x2, z2, h, B.STONE_BR, B.DEEP_BR, B.QUARTZ_PIL, B.GLASS_PANE, 4, 6);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, B.QUARTZ_BR);
        Kit.flatRoof(c, x1 - 1, z1 - 1, x2 + 1, z2 + 1, h + 1, B.DEEP_T, B.DEEP_BR);
        lit(c, x1 + 1, z1 + 1, x2 - 1, z2 - 1, 5);
        c.fill(14, h + 2, 46, 18, h + 8, 50, B.STONE_BR);
        c.fill(15, h + 5, 46, 17, h + 6, 46, B.GLASS); c.fill(15, h + 5, 50, 17, h + 6, 50, B.GLASS);
        c.fill(13, h + 9, 45, 19, h + 9, 51, B.DEEP_T); c.fill(15, h + 10, 47, 17, h + 11, 49, B.DEEP_T); c.set(16, h + 12, 48, B.LIGHTNING_ROD);
        // portico on the plaza side (east)
        c.fill(x2 + 1, 0, 42, x2 + 5, 0, 56, B.QUARTZ);
        for (int z : new int[]{42, 46, 52, 56}) { c.fill(x2 + 5, 1, z, x2 + 5, 7, z, B.QUARTZ_PIL); }
        c.fill(x2 + 1, 8, 42, x2 + 5, 8, 56, B.QUARTZ); c.fill(x2 + 1, 9, 42, x2 + 5, 9, 56, B.DEEP_T);
        front(c, false, x2, 46, "PDDPDDP", E, Blocks.DARK_OAK_DOOR, B.QUARTZ_PIL, B.QUARTZ, B.GLASS_PANE, 4);
        for (int z : new int[]{44, 54}) c.set(x2 + 3, 7, z, Lamps.flood(Direction.DOWN));
        c.sign(x2 + 6, 7, 49, E, Blocks.DARK_OAK_WALL_SIGN, "FIRST", "INDUSTRIAL", "BANK", "");
        c.fill(x2 + 5, 7, 49, x2 + 5, 7, 49, B.QUARTZ);
        c.banner(x2 + 6, 5, 44, E, Blocks.BLUE_WALL_BANNER); c.banner(x2 + 6, 5, 54, E, Blocks.BLUE_WALL_BANNER);
        for (int z = 42; z <= 56; z += 14) c.set(x2 + 6, 1, z, Lamps.flood(Direction.UP));
        // interior: one unbroken teller counter with glass windows, clerks behind it facing the door, a red carpet from the door to the counter
        for (int z = 41; z <= 57; z++) {
            c.set(18, 1, z, B.QUARTZ); c.slab(18, 2, z, Blocks.SPRUCE_SLAB, false);
            boolean win = (z >= 44 && z <= 45) || (z >= 48 && z <= 50) || (z >= 53 && z <= 54);
            if (!win) c.set(18, 4, z, B.GLASS_PANE);          // clerks' faces stay visible from the door
            c.set(18, 5, z, z >= 45 && z <= 53 ? B.DARK_PLANKS : B.QUARTZ);
        }
        c.label(18.94, 5.5, 49.5, E, 1.7f, "TELLERS", GOLD);
        c.fill(19, 1, 47, 25, 1, 51, Blocks.RED_CARPET.defaultBlockState());
        for (int x = 20; x <= 24; x += 2) { c.stair(x, 1, 40, Blocks.SPRUCE_STAIRS, N, false); c.stair(x, 1, 58, Blocks.SPRUCE_STAIRS, S, false); }
        c.set(25, 1, 40, Blocks.FLOWER_POT.defaultBlockState()); c.set(25, 1, 58, Blocks.FLOWER_POT.defaultBlockState());
        c.set(23, 1, 43, B.LECTERN); c.set(23, 1, 55, B.LECTERN);
        c.sign(25, 3, z1 + 1, S, Blocks.OAK_WALL_SIGN, "Deposits", "& Withdrawals:", "ask at a", "teller window");
        c.fill(8, 1, 40, 12, 5, 58, B.IRON);
        c.fill(9, 1, 41, 11, 4, 57, B.AIR);
        c.fill(9, 1, 41, 11, 1, 57, B.GOLD);
        // vault room behind the counter: one door, shelves, secured crates, cameras, alarm, guards
        c.fill(12, 1, 47, 12, 4, 51, B.IRON);
        c.fill(12, 1, 49, 12, 2, 49, B.AIR);
        boolean vd = c.regBlock(12, 1, 49, "indcomplex:vault_door", E);
        if (!vd) c.fill(12, 1, 49, 12, 2, 49, B.IRON_BARS);
        c.fill(9, 1, 41, 11, 4, 57, B.AIR);
        for (int z = 41; z <= 57; z++) c.set(9, 1, z, B.GOLD);   // floor stripe
        for (int z : new int[]{43, 46, 52, 55}) {
            boolean ok = c.regBlock(10, 1, z, "indcomplex:vault_shelf", E);
            if (!ok) c.set(10, 1, z, B.CHEST);
            if (!c.regBlock(11, 1, z, "indcomplex:secured_crate", E)) c.set(11, 1, z, B.CHEST);
        }
        c.regBlock(9, 4, 49, "indcomplex:security_camera", E);
        c.regBlock(11, 4, 44, "indcomplex:security_camera", S);
        c.regBlock(11, 4, 54, "indcomplex:security_camera", N);
        c.regBlock(13, 4, 49, "indcomplex:alarm_siren", W);
        c.regBlock(15, 5, 45, "indcomplex:alarm_siren", E);
        c.guard(14, 1, 47, "bank"); c.guard(14, 1, 51, "bank"); c.guard(23, 1, 46, "bank");
        c.sign(13, 3, 49, E, Blocks.OAK_WALL_SIGN, "VAULT", "Staff only", "", "");
        c.npcFacing(17, 1, 49, "industrial_bank", "banker", E);
        c.npcFacing(17, 1, 44, "industrial_bank", "clerk", E);
        c.npcFacing(17, 1, 54, "industrial_bank", "clerk", E);
    }

    // ================================================================= CONTRACT OFFICE
    static void contractOffice(Canvas c) {
        final int x1 = 86, x2 = 106, z1 = 38, z2 = 60, h = 8;
        Kit.hall(c, x1, z1, x2, z2, h, B.CW, B.CLG, B.CG, B.LB_PANE, 4, 6);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, B.SMOOTH);
        Kit.gableX(c, x1, z1, x2, z2, h + 1, Blocks.STONE_BRICK_STAIRS, B.STONE_BR, B.CW, B.CG);
        lit(c, x1 + 1, z1 + 1, x2 - 1, z2 - 1, 5);
        c.fill(x1 - 5, 0, 42, x1 - 1, 0, 56, B.QUARTZ);
        for (int z : new int[]{42, 46, 52, 56}) c.fill(x1 - 5, 1, z, x1 - 5, 6, z, B.QUARTZ_PIL);
        c.fill(x1 - 5, 7, 42, x1 - 1, 7, 56, B.CG);
        front(c, false, x1, 46, "PDDPDDP", W, Blocks.DARK_OAK_DOOR, B.CG, B.CG, B.LB_PANE, 4);
        for (int z : new int[]{44, 54}) c.set(x1 - 3, 6, z, Lamps.flood(Direction.DOWN));
        c.sign(x1 - 6, 6, 49, W, Blocks.DARK_OAK_WALL_SIGN, "CONTRACT", "OFFICE", "Government & industry", "");
        c.fill(x1 - 5, 6, 49, x1 - 5, 6, 49, B.CG);
        Defense.flag(c, x1 - 8, 60, 10);
        // desks: one per issuing company
        String[] iss = {"fdpa", "atlas_aerospace", "northgate_arms", "helix_propulsion", "meridian_motors", "orbital_launch_services", "port_authority", "bluewater_shipping", "ironvale_defense"};
        for (int i = 0; i < iss.length; i++) {
            int z = 40 + i * 2;
            Companies.Company co = Companies.get(iss[i]);
            for (int x = 94; x <= 96; x++) { c.set(x, 1, z, B.SPRUCE_PLANKS); c.slab(x, 2, z, Blocks.SPRUCE_SLAB, false); }
            c.set(93, 1, z, B.LECTERN);
            c.npcFacing(98, 1, z, iss[i], iss[i].equals("fdpa") ? "officer" : "exec", W);
            c.sign(99, 3, z, W, Blocks.OAK_WALL_SIGN, lines(co == null ? iss[i] : co.name()));
        }
        c.fill(100, 1, 40, 100, 3, 59, B.OAK_PLANKS);
        c.fill(100, 4, 40, 100, 4, 59, B.GLASS_PANE);
        c.npcFacing(90, 1, 49, "fdpa", "guard", "soldier", E);
        c.fill(87, 1, 45, 92, 1, 47, Blocks.RED_CARPET.defaultBlockState());
        c.stair(88, 1, 40, Blocks.SPRUCE_STAIRS, S, false); c.stair(89, 1, 40, Blocks.SPRUCE_STAIRS, S, false);
        c.stair(88, 1, 58, Blocks.SPRUCE_STAIRS, N, false); c.stair(89, 1, 58, Blocks.SPRUCE_STAIRS, N, false);
        c.sign(x1 + 1, 3, 46, E, Blocks.OAK_WALL_SIGN, "CONTRACT OFFICE", "Pick a desk and", "ask for work", "");
    }

    // ================================================================= REALTY + SECURITY
    static void realtyOffice(Canvas c) {
        final int x1 = 6, x2 = 24, z1 = 62, z2 = 72, h = 6;
        Kit.hall(c, x1, z1, x2, z2, h, B.CW, B.CLG, B.CG, B.GLASS_PANE, 3, 4);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, B.OAK_PLANKS);
        Kit.gableX(c, x1, z1, x2, z2, h + 1, Blocks.BRICK_STAIRS, B.STONE_BR, B.CW, B.CG);
        lit(c, x1 + 1, z1 + 1, x2 - 1, z2 - 1, 5);
        c.fill(x2 + 1, 0, 65, 33, 0, 68, B.PATH);
        front(c, false, x2, 65, "PDDP", E, Blocks.OAK_DOOR, B.CG, B.CG, B.GLASS_PANE, 3);
        awning(c, false, x2, 64, 6, E, 4, 2, Blocks.BRICK_SLAB);
        c.sign(x2 + 1, 5, 66, E, Blocks.OAK_WALL_SIGN, "CORNERSTONE", "REALTY", "Lots & buildings", "");
        c.banner(x2 + 1, 5, 63, E, Blocks.ORANGE_WALL_BANNER); c.banner(x2 + 1, 5, 70, E, Blocks.ORANGE_WALL_BANNER);
        for (int z = 63; z <= 71; z++) { if (z == 67) continue; c.set(12, 1, z, B.SPRUCE_PLANKS); c.slab(12, 2, z, Blocks.SPRUCE_SLAB, false); }
        c.set(12, 1, 67, B.SPRUCE_PLANKS);
        if (!c.regBlock(12, 2, 67, "indcomplex:realty_desk", E)) { c.set(12, 2, 67, B.LECTERN); }
        c.npcFacing(10, 1, 67, "cornerstone_realty", "agent", E);
        c.fill(13, 1, 65, 23, 1, 68, Blocks.RED_CARPET.defaultBlockState());
        for (int z : new int[]{63, 71}) { c.set(8, 1, z, B.BOOKSHELF); c.set(8, 2, z, B.BOOKSHELF); c.set(7, 1, z, B.BOOKSHELF); c.set(7, 2, z, B.BOOKSHELF); }
        for (int z = 63; z <= 71; z += 8) c.set(22, 1, z, Blocks.FLOWER_POT.defaultBlockState());
        c.stair(16, 1, 62, Blocks.SPRUCE_STAIRS, S, false); c.stair(17, 1, 62, Blocks.SPRUCE_STAIRS, S, false);
        c.stair(16, 1, 72 - 1, Blocks.SPRUCE_STAIRS, N, false); c.stair(17, 1, 72 - 1, Blocks.SPRUCE_STAIRS, N, false);
        c.sign(9, 2, 63, E, Blocks.OAK_WALL_SIGN, "CORNERSTONE", "REALTY", "Ask at the desk", "");
        c.sign(x1, 4, 67, E, Blocks.OAK_WALL_SIGN, "Lots A, B, C:", "ask inside", "", "");
    }

    static void securityOffice(Canvas c) {
        final int x1 = 84, x2 = 102, z1 = 62, z2 = 72, h = 6;
        Kit.hall(c, x1, z1, x2, z2, h, B.CLG, B.CG, B.CG, B.GLASS_PANE, 3, 4);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, B.SMOOTH);
        Kit.flatRoof(c, x1 - 1, z1 - 1, x2 + 1, z2 + 1, h + 1, B.DEEP_T, B.DEEP_BR);
        c.fill(79, 0, 65, x1 - 1, 0, 68, B.PATH);
        front(c, false, x1, 65, "PDDP", W, Blocks.DARK_OAK_DOOR, B.CG, B.CG, B.GLASS_PANE, 3);
        awning(c, false, x1, 64, 6, W, 4, 2, Blocks.DEEPSLATE_TILE_SLAB);
        c.sign(x1 - 1, 5, 66, W, Blocks.DARK_OAK_WALL_SIGN, "IRONCLAD", "SECURITY", "Guards for hire", "");
        for (int z = 63; z <= 71; z++) { c.set(90, 1, z, B.DARK_PLANKS); c.slab(90, 2, z, Blocks.DARK_OAK_SLAB, false); }
        c.npcFacing(92, 1, 67, "ironclad_security", "officer", "soldier", W);
        c.npcFacing(92, 1, 64, "ironclad_security", "guard", "soldier", W);
        c.fill(86, 1, 65, 89, 1, 68, Blocks.GRAY_CARPET.defaultBlockState());
        c.sign(101, 3, 68, W, Blocks.DARK_OAK_WALL_SIGN, "IRONCLAD", "Hire guards here", "", "");
        c.set(86, 1, 63, Blocks.FLOWER_POT.defaultBlockState()); c.set(86, 1, 71, Blocks.FLOWER_POT.defaultBlockState());
        c.stair(87, 1, 62, Blocks.DARK_OAK_STAIRS, S, false); c.stair(88, 1, 62, Blocks.DARK_OAK_STAIRS, S, false);
        c.guard(98, 1, 64, "property"); c.guard(98, 1, 70, "property");
        c.set(100, 1, 63, B.IRON_BARS); c.set(100, 2, 63, B.IRON_BARS);
        lit(c, x1 + 1, z1 + 1, x2 - 1, z2 - 1, 5);
        c.fill(x1 + 1, 1, z2 - 1, x2 - 1, 3, z2 - 1, B.CBK);   // the one dark accent: the back wall
    }

    // ================================================================= HIDDEN FENCE HIDEOUT (worldgen)
    static void hideout(Canvas c) {
        Kit.pad(c, 0, 0, 33, 29, B.GRASS);
        for (int x = 2; x < 33; x += 9) { Kit.tree(c, x, 2, 5); Kit.tree(c, x + 4, 27, 5); }
        for (int z = 8; z < 28; z += 10) { Kit.tree(c, 2, z, 5); Kit.tree(c, 31, z, 5); }
        // ramshackle cabin: spruce + cobble, lean-to roof
        c.walls(10, 1, 9, 24, 4, 19, B.DARK_LOG);
        c.fill(11, 0, 10, 23, 0, 18, B.OAK_PLANKS);
        c.fill(9, 5, 8, 25, 5, 20, B.DARK_PLANKS);
        c.fill(9, 6, 8, 25, 6, 20, B.COBBLE);
        c.clear(16, 1, 9, 17, 3, 9); c.door(16, 1, 9, Blocks.SPRUCE_DOOR, N);
        c.fill(13, 2, 9, 13, 3, 9, B.GLASS_PANE); c.fill(20, 2, 9, 20, 3, 9, B.GLASS_PANE);
        Kit.barrel(c, 12, 1, 11); c.set(12, 1, 12, B.CHEST); c.set(22, 1, 11, B.CHEST); c.set(22, 1, 13, B.CHEST);
        for (int x = 18; x <= 22; x++) { c.set(x, 1, 17, B.DARK_PLANKS); c.slab(x, 2, 17, Blocks.DARK_OAK_SLAB, false); }
        if (!c.regBlock(20, 2, 16, "indcomplex:fence_desk", S)) c.set(20, 2, 16, B.LECTERN);
        c.set(14, 4, 18, Lamps.flood(Direction.UP));
        c.npc(19, 1, 15, "rustys_salvage", "fence", "salvage_dealer");
        // junk: crates, tires, a wreck
        Kit.crate(c, 5, 1, 6); Kit.crate(c, 6, 1, 6); Kit.crate(c, 28, 1, 24); Kit.barrel(c, 29, 1, 22); Kit.barrel(c, 4, 1, 22);
        Kit.pile(c, 7, 22, 3, 2, 7, B.COBBLE, B.GRAVEL, B.DARK_PLANKS);
        c.fill(26, 1, 8, 28, 2, 10, B.IRON_BARS);
        c.sign(15, 3, 8, N, Blocks.SPRUCE_WALL_SIGN, "NO", "TRESPASSING", "", "");
    }

    // ================================================================= HARTMANN SHOWROOM
    static void showroom(Canvas c) {
        final int x1 = 4, x2 = 38, z1 = 74, z2 = 100, h = 9;
        Kit.hall(c, x1, z1, x2, z2, h, B.CW, B.CG, B.CG, B.LB_GLASS, 3, 7);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, B.SMOOTH);
        c.shape(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, (x, y, z) -> (x + z) % 2 == 0 ? B.CLG : B.SMOOTH);
        // big glass front facing the plaza
        c.fill(x1 + 1, 1, z1, x2 - 1, 7, z1, B.LB_GLASS);
        for (int x = x1; x <= x2; x += 6) c.fill(x, 1, z1, x, h, z1, B.CG);
        // the way in is at the corner of the plaza (it used to face the back of the realty office)
        front(c, true, z1, 29, "PGDDGP", N, Blocks.DARK_OAK_DOOR, B.CG, B.CY, B.LB_GLASS, 4);
        awning(c, true, z1, 28, 8, N, 5, 2, Blocks.CUT_COPPER_SLAB);
        c.fill(x1, h, z1, x2, h, z1, B.CG);
        lit(c, x1 + 1, z1 + 1, x2 - 1, z2 - 1, 6);
        c.fill(x1 - 1, h + 1, z1 - 1, x2 + 1, h + 1, z2 + 1, B.CG);
        c.walls(x1 - 1, h + 2, z1 - 1, x2 + 1, h + 2, z2 + 1, B.CLG);
        for (int x = x1 + 3; x < x2; x += 8) for (int z = z1 + 4; z < z2; z += 8) c.fill(x, h + 1, z, x + 3, h + 1, z + 3, B.LB_GLASS);
        for (int x = 31; x <= 32; x++) c.sign(x, 7, z1 - 1, N, Blocks.BIRCH_WALL_SIGN, "HARTMANN", "MACHINE STORE", "lathes, mills,", "CNC machines");
        c.banner(29, 8, z1 - 1, N, Blocks.CYAN_WALL_BANNER); c.banner(34, 8, z1 - 1, N, Blocks.CYAN_WALL_BANNER);
        String[] rowA = {"bench_lathe", "swiss_lathe", "lathe_15", "mill_50_taper"};
        String[] rowB = {"five_axis_small", "wire_edm", "press_brake", "weld_cell"};
        String[] nameA = {"BENCH LATHE", "SWISS LATHE", "15\" LATHE", "50-TAPER MILL"};
        String[] nameB = {"5-AXIS MILL", "WIRE EDM", "PRESS BRAKE", "WELD CELL"};
        int[] xa = {10, 18, 27, 35};
        for (int i = 0; i < 4; i++) {
            for (int r = 0; r < 2; r++) {
                int zc = r == 0 ? 78 : 91; String nm = r == 0 ? nameA[i] : nameB[i];
                c.fill(xa[i] - 2, 0, zc - 1, xa[i] + 2, 0, zc + 2, B.CY);                       // pad 5 x 4
                c.machine(xa[i], 1, zc, N, r == 0 ? rowA[i] : rowB[i]);
                c.set(xa[i], 1, zc + 3, B.OAK_PLANKS); c.slab(xa[i], 2, zc + 3, Blocks.SPRUCE_SLAB, false);   // price stand
                c.label(xa[i], 2.9, zc + 2.75, S, 1.1f, nm + "\nHARTMANN", GOLD);
            }
        }
        c.npcFacing(24, 1, 87, "hartmann_machine_tools", "dealer", N);
        hartmannDesk(c);
        c.fill(x1 + 1, 0, 84, x2 - 1, 0, 84, B.CY);
    }

    static void hartmannDesk(Canvas c) {
        for (int x = 22; x <= 26; x++) c.set(x, 1, 86, NationStall.fx(x == 22 || x == 26 ? "display_case" : "checkout_counter", N, x == 22 || x == 26 ? "tools" : null));
        c.set(23, 2, 86, NationStall.fx("cash_register", N, null));
        for (int z = 82; z <= 88; z++) {
            for (int side = 0; side < 2; side++) {
                int x = side == 0 ? 5 : 37; Direction f = side == 0 ? E : W; String g = z % 3 == 0 ? "parts" : "tools";
                BlockState st = NationStall.fx("wall_display", f, g);
                c.set(x, 1, z, NationStall.with(st, "half", "lower")); c.set(x, 2, z, NationStall.with(st, "half", "upper"));
            }
        }
        for (int[] p : new int[][]{{5, 98}, {6, 98}, {36, 98}, {37, 98}, {5, 76}, {37, 76}}) c.set(p[0], 1, p[1], NationStall.fx("goods_stack", N, "steel"));
    }

    // ================================================================= MACHINISTS HALL
    static void machinistsHall(Canvas c) {
        final int x1 = 76, x2 = 108, z1 = 78, z2 = 100, h = 7;
        Kit.hall(c, x1, z1, x2, z2, h, B.BRICKS, B.STONE_BR, B.DARK_LOG, B.GLASS_PANE, 3, 5);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, B.OAK_PLANKS);
        Kit.gableX(c, x1, z1, x2, z2, h + 1, Blocks.BRICK_STAIRS, B.BRICKS, B.BRICKS, B.DARK_PLANKS);
        lit(c, x1 + 1, z1 + 1, x2 - 1, z2 - 1, 5);
        front(c, true, z1, 77, "PGDDGP", N, Blocks.SPRUCE_DOOR, B.DARK_LOG, B.DARK_PLANKS, B.GLASS_PANE, 4);
        awning(c, true, z1, 76, 8, N, 5, 2, Blocks.DARK_OAK_SLAB);
        for (int x = 79; x <= 80; x++) c.sign(x, 6, z1 - 1, N, Blocks.DARK_OAK_WALL_SIGN, "MACHINISTS'", "HALL", "Hire a machinist", "");
        c.banner(77, 7, z1 - 1, N, Blocks.GRAY_WALL_BANNER); c.banner(82, 7, z1 - 1, N, Blocks.GRAY_WALL_BANNER);
        for (int x = 86; x <= 98; x++) { c.set(x, 1, 84, B.DARK_PLANKS); c.slab(x, 2, 84, Blocks.SPRUCE_SLAB, false); }
        c.fill(79, 1, 79, 80, 1, 83, Blocks.RED_CARPET.defaultBlockState());
        c.fill(81, 1, 83, 85, 1, 83, Blocks.RED_CARPET.defaultBlockState());
        c.fill(84, 3, 86, 100, 4, 86, B.STRIPPED_DARK);                                   // sign board behind the clerks
        c.label(92.0, 3.5, 85.94, N, 3.2f, "HIRE MACHINISTS HERE", GOLD);
        c.npcFacing(90, 1, 85, "machinist_union", "union", N);
        c.npcFacing(94, 1, 85, "machinist_union", "union", N);
        // job board on the east wall
        for (int z = 86; z <= 93; z++) c.fill(106, 1, z, 106, 4, z, B.DARK_PLANKS);
        c.label(105.94, 5.1, 89.5, W, 2.0f, "JOB BOARD", GOLD);
        c.fill(106, 5, 86, 106, 5, 93, B.STRIPPED_DARK);
        c.sign(105, 3, 87, W, Blocks.OAK_WALL_SIGN, "HOW TO HIRE", "Talk to the", "union rep at", "the counter");
        c.sign(105, 3, 89, W, Blocks.OAK_WALL_SIGN, "You can hire:", "machinist, loader", "hauler, salesperson", "or a guard");
        c.sign(105, 3, 91, W, Blocks.OAK_WALL_SIGN, "Wages are paid", "every day from", "your bank", "balance");
        c.sign(105, 3, 93, W, Blocks.OAK_WALL_SIGN, "Task Clipboard:", "$20 at the", "counter, tells", "workers what to do");
        // work bays along the south wall: machine, tool chest, bench, machinist in front facing the machine
        String[] bay = {"manual_lathe", "manual_mill", "cnc_lathe", "cnc_mill"};
        for (int i = 0; i < 4; i++) {
            int bx = 82 + i * 7;
            c.fill(bx - 2, 0, 94, bx + 2, 0, 98, B.CY);                                    // yellow floor square
            c.fill(bx - 2, 0, 94, bx + 2, 0, 94, B.CG); c.fill(bx - 2, 0, 98, bx + 2, 0, 98, B.CG);
            c.fill(bx - 2, 0, 94, bx - 2, 0, 98, B.CG); c.fill(bx + 2, 0, 94, bx + 2, 0, 98, B.CG);
            c.machine(bx, 1, 98, N, bay[i]);
            c.set(bx + 2, 1, 99, B.CHEST); c.set(bx - 2, 1, 99, B.CRAFTING);
            c.npcFacing(bx, 1, 96, "machinist_union", "machinist", S);
        }
        // reference shelves on the north wall east of the door
        for (int x = 90; x <= 104; x += 5) c.fill(x, 1, z1 + 1, x + 2, 2, z1 + 1, B.BOOKSHELF);
        // waiting benches facing the counter + two plants; lockers on the west wall
        for (int z = 87; z <= 91; z += 2) c.stair(79, 1, z, Blocks.SPRUCE_STAIRS, E, false);
        c.set(79, 1, 93, Blocks.FLOWER_POT.defaultBlockState()); c.set(79, 1, 86, Blocks.FLOWER_POT.defaultBlockState());
        for (int z = 90; z <= 98; z += 2) { c.set(77, 1, z, B.BARREL); c.set(77, 2, z, B.BARREL); }
        // chimney + gear emblem
        Kit.chimney(c, 104, 82, 1.6, 14, B.BRICKS, B.CG, 5, true);
    }

    // ================================================================= FOR SALE LOT
    static void lot(Canvas c, int x1, int z1, int x2, int z2, String name) {
        c.fill(x1, 0, z1, x2, 0, z2, B.GRASS);
        Kit.fenceBox(c, x1, z1, x2, z2, 1);
        int gx = (x1 + x2) / 2;
        c.fill(gx, 1, z1, gx + 1, 1, z1, B.AIR);
        c.fill(gx, 0, z1, gx + 1, 0, z1, B.PATH);
        c.standingSign(x1 + 2, 1, z1 + 2, 0, Blocks.OAK_SIGN, "FOR SALE", name, "Ask at the", "Contract Office");
        Kit.lamp(c, x1 + 1, z2 - 1, 4);
    }
}
