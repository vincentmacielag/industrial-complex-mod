/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** The Ledger's front buildings (shop on the street, hidden back room with transfer pad) and wilderness hideouts. */
final class LedgerSites {
    private LedgerSites() {}
    static final Direction N = Plot.N, S = Plot.S, E = Plot.E, W = Plot.W;

    static void front(Plot p, Style.Set set, int type, String town) {
        Style.Variant v = set.pick(p.h(2, 7));
        int w = 17, d = 19, xd = 8;
        String[][] sign = {{"BROKER'S", "PAWN & LOAN"}, {"SUDS &", "BUBBLES"}, {"MARSH & SONS", "AUTO GARAGE"}, {"CLUB", "VELVET"}};
        Houses.shell(p, v, w, d, 1);
        Houses.shopFront(p, v, w, xd, sign[type][0], sign[type][1]);
        Houses.flatRoof(p, v, w, d, 1);
        Houses.awning(p, 1, w - 2, 4, type == 3 ? net.minecraft.world.item.DyeColor.BLACK : type == 2 ? net.minecraft.world.item.DyeColor.YELLOW : net.minecraft.world.item.DyeColor.RED, net.minecraft.world.item.DyeColor.WHITE);
        for (int z = -3; z <= -1; z++) for (int x = -1; x <= w; x++) p.set(x, 0, z, set.walk());
        p.set(-1, 1, -2, set.lampPost()); p.set(-1, 2, -2, set.lampPost()); p.set(-1, 3, -2, Blocks.LANTERN); p.set(w, 1, -2, set.lampPost()); p.set(w, 2, -2, set.lampPost()); p.set(w, 3, -2, Blocks.LANTERN);
        // ---- shop room (z 1..9)
        p.checker(1, 1, w - 2, 9, 0, type == 3 ? Blocks.BLACK_CONCRETE : Blocks.POLISHED_ANDESITE, type == 3 ? Blocks.PURPLE_CONCRETE : Blocks.STONE);
        p.lantern(4, 3, 4, true); p.lantern(12, 3, 4, true); p.lantern(8, 3, 7, true);
        switch (type) {
            case 0 -> {      // pawn: counter, glass cases, shelves of junk
                for (int x = 3; x <= 13; x++) { p.set(x, 1, 3, v.planks()); p.set(x, 2, 3, x % 2 == 0 ? Blocks.GLASS : Blocks.GLASS_PANE); }
                for (int x = 1; x <= w - 2; x++) { p.set(x, 1, 9, Blocks.BOOKSHELF); p.set(x, 2, 9, p.h(x, 2) % 3 == 0 ? Blocks.BARREL : Blocks.BOOKSHELF); }
                p.set(2, 1, 6, Blocks.ANVIL); p.chest(14, 1, 6, W); p.set(14, 1, 7, Blocks.BARREL);
            }
            case 1 -> {
                for (int z = 2; z <= 8; z++) { p.set(1, 1, z, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, E)); p.set(1, 2, z, Blocks.QUARTZ_SLAB); p.set(w - 2, 1, z, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, W)); p.set(w - 2, 2, z, Blocks.QUARTZ_SLAB); }
                for (int x = 6; x <= 10; x++) { p.set(x, 1, 5, v.fence()); p.slab(x, 2, 5, Blocks.QUARTZ_SLAB, false); }
                p.set(5, 1, 8, Blocks.CAULDRON); p.set(11, 1, 8, Blocks.BARREL);
                for (int x = 3; x <= 13; x += 2) p.set(x, 3, 9, Blocks.HOPPER);
            }
            case 2 -> {      // garage: car on a lift, tool wall, tyres
                for (int x = 2; x <= 7; x++) { p.set(x, 1, 4, Blocks.GRAY_CONCRETE); p.set(x, 1, 5, Blocks.GRAY_CONCRETE); p.set(x, 2, 4, x == 7 ? Blocks.GLASS : Blocks.GRAY_CONCRETE); p.set(x, 2, 5, x == 2 ? Blocks.REDSTONE_LAMP : Blocks.GRAY_CONCRETE); }
                for (int x = 3; x <= 5; x++) { p.set(x, 3, 4, Blocks.GRAY_CONCRETE); p.set(x, 3, 5, Blocks.GRAY_CONCRETE); }
                p.set(2, 1, 3, Blocks.BLACK_CONCRETE); p.set(7, 1, 3, Blocks.BLACK_CONCRETE); p.set(2, 1, 6, Blocks.BLACK_CONCRETE); p.set(7, 1, 6, Blocks.BLACK_CONCRETE);
                for (int x = 1; x <= w - 2; x++) { p.set(x, 1, 9, Blocks.SMOKER.defaultBlockState().setValue(SmokerBlock.FACING, N)); p.set(x, 2, 9, x % 3 == 0 ? Blocks.IRON_BARS : Blocks.BARREL); }
                p.set(12, 1, 3, Blocks.ANVIL); p.set(13, 1, 3, Blocks.GRINDSTONE); p.set(14, 1, 3, Blocks.SMITHING_TABLE); p.set(12, 1, 6, Blocks.BARREL);
            }
            default -> {     // nightclub: stage, neon, bar
                p.fill(2, 1, 8, 14, 1, 9, Blocks.POLISHED_BLACKSTONE); p.fill(4, 2, 9, 12, 3, 9, Blocks.BLACK_CONCRETE);
                for (int x = 4; x <= 12; x += 2) p.set(x, 4 - 1, 8, Blocks.SEA_LANTERN);
                for (int x = 1; x <= 4; x++) { p.set(x, 1, 2, v.planks()); p.slab(x, 2, 2, v.slab(), false); }
                for (int x = 12; x <= 15; x++) { p.set(x, 1, 2, v.planks()); p.slab(x, 2, 2, v.slab(), false); }
                p.fill(5, 0, 3, 11, 0, 7, Blocks.PURPLE_STAINED_GLASS); p.fill(5, -1, 3, 11, -1, 7, Blocks.SEA_LANTERN);
                for (int x = 2; x <= 14; x += 4) { p.chair(x, 1, 5, v.stairs(), S); p.set(x + 1, 1, 5, v.fence()); p.set(x + 1, 2, 5, Blocks.OAK_PRESSURE_PLATE); }
            }
        }
        p.set(xd - 2, 1, 1, v.planks()); p.set(xd - 1, 1, 1, v.planks()); p.set(xd, 1, 1, v.planks());
        p.slab(xd - 2, 2, 1, v.slab(), false); p.slab(xd - 1, 2, 1, v.slab(), false); p.slab(xd, 2, 1, v.slab(), false);
        p.npc(xd - 1, 1, 2, "clerk", "town_05", null);
        // ---- partition + secret door (z=10): bookshelves across, one is the door
        for (int x = 1; x <= w - 2; x++) for (int y = 1; y <= 3; y++) p.set(x, y, 10, y == 3 ? v.planks() : Blocks.BOOKSHELF);
        for (int y = 1; y <= 2; y++) p.set(3, y, 10, Ledger.DOOR.get());
        p.set(2, 1, 9, Blocks.BARREL);
        // ---- back room (z 11..17): dark floor, soul lanterns, van bay, pad, lockers, desks
        p.fill(1, 0, 11, w - 2, 0, d - 2, Blocks.POLISHED_BLACKSTONE_BRICKS);
        for (int x = 1; x <= w - 2; x++) for (int z = 11; z <= d - 2; z++) { if ((x + z) % 2 == 0) p.set(x, 0, z, Blocks.POLISHED_DEEPSLATE); }
        p.fill(1, 4, 11, w - 2, 4, d - 2, v.base());
        for (int x : new int[]{3, 8, 13}) for (int z : new int[]{13, 16}) p.soulLantern(x, 3, z, true);
        // warm ceiling lights so the back room isn't a cave (shroomlight panels flush in the ceiling)
        for (int x : new int[]{3, 6, 9, 12}) for (int z : new int[]{12, 15}) p.set(x, 4, z, Blocks.SHROOMLIGHT);
        for (int z = 11; z <= d - 2; z++) { p.set(1, 1, z, Blocks.AIR); }
        // van (black, 5 long) in the east bay facing the pad
        for (int x = 9; x <= 14; x++) for (int z = 12; z <= 14; z++) { p.set(x, 2, z, Blocks.BLACK_CONCRETE); if (x <= 13) p.set(x, 3, z, Blocks.BLACK_CONCRETE); }
        p.set(14, 3, 12, Blocks.BLACK_STAINED_GLASS); p.set(14, 3, 13, Blocks.BLACK_STAINED_GLASS); p.set(14, 3, 14, Blocks.BLACK_STAINED_GLASS);
        for (int z = 12; z <= 14; z += 2) for (int x : new int[]{10, 13}) p.set(x, 1, z, Blocks.COAL_BLOCK);
        p.set(9, 3, 12, Blocks.GRAY_CONCRETE); p.set(9, 3, 14, Blocks.GRAY_CONCRETE);
        p.set(15, 2, 12, Blocks.SEA_LANTERN); p.set(15, 2, 14, Blocks.SEA_LANTERN);
        p.set(8, 2, 13, Blocks.IRON_TRAPDOOR);
        p.wallSign(8, 3, 13, W, Blocks.OAK_WALL_SIGN, "", "THE VAN", "", "");
        // transfer pad (3x2 striped apron, pad block at (11,0,15))
        for (int x = 9; x <= 13; x++) for (int z = 15; z <= 16; z++) p.set(x, 0, z, (x + z) % 2 == 0 ? Blocks.YELLOW_CONCRETE : Blocks.BLACK_CONCRETE);
        p.set(11, 0, 15, Ledger.PAD.get());
        p.wallSign(11, 2, d - 1, N, Blocks.OAK_WALL_SIGN, "TRANSFER", "Step on the", "yellow plate", "");
        // lockers (west wall) + fixer desk + fence desk + launderer + dealer
        p.set(1, 1, 12, Ledger.LOCKER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, E)); p.set(1, 2, 12, Blocks.IRON_BLOCK);
        p.set(1, 1, 13, Ledger.LOCKER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, E)); p.set(1, 2, 13, Blocks.IRON_BLOCK);
        p.wallSign(1, 3, 13, E, Blocks.OAK_WALL_SIGN, "", "LOCKERS", "Members only", "");
        for (int x = 3; x <= 5; x++) { p.set(x, 1, 16, Blocks.DARK_OAK_PLANKS); } p.set(4, 2, 16, Blocks.LECTERN);
        p.npc(4, 1, 15, "fixer", "ledger_1", null); p.lantern(4, 2, 17, false);
        // fence desk
        Block fd = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("indcomplex:fence_desk"));
        if (fd != Blocks.AIR) p.set(7, 1, 16, fd.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, N)); else p.set(7, 1, 16, Blocks.DARK_OAK_PLANKS);
        p.npc(7, 1, 15, "fence", "ledger_2", null);
        // launderer counter
        for (int z = 11; z <= 12; z++) { p.set(6, 1, z, Blocks.SMOKER.defaultBlockState().setValue(SmokerBlock.FACING, E)); }
        p.npc(5, 1, 12, "launderer", "ledger_3", null);
        // dealer rack
        for (int z = 15; z <= 17; z++) { p.set(15, 1, z, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, W)); p.set(15, 2, z, Blocks.IRON_BARS); p.set(15, 3, z, Blocks.IRON_BARS); }
        p.npc(14, 1, 17, "dealer", "ledger_4", null);
        p.npc(7, 1, 13, "smuggler", "ledger_2", null);
        p.npc(2, 1, 11, "enforcer", "ledger_1", null); p.npc(14, 1, 11, "enforcer", "ledger_3", null); p.npc(9, 1, 11, "lookout", "ledger_4", null);
        Houses.rugFill(p, 3, 12, 8, 14, 1);
        p.wallSign(9, 2, 11, S, Blocks.OAK_WALL_SIGN, "No entry", "past this wall", "", "");
    }

    // ------------------------------------------------------------------ hideout
    static void hideout(Plot p) {
        int s = 29;
        // ground
        for (int x = 0; x < s; x++) for (int z = 0; z < s; z++) p.set(x, 0, z, (x * 7 + z * 13) % 5 == 0 ? Blocks.COARSE_DIRT : (x + z) % 4 == 0 ? Blocks.DIRT_PATH : Blocks.GRAVEL);
        // fence: cobble wall + iron bars, gate gap at the south (z=28), x=12..16
        for (int i = 0; i < s; i++) for (int[] e : new int[][]{{i, 0}, {i, s - 1}, {0, i}, {s - 1, i}}) {
            boolean gate = e[1] == s - 1 && e[0] >= 12 && e[0] <= 16;
            if (gate) continue;
            p.set(e[0], 1, e[1], Blocks.COBBLESTONE_WALL); p.set(e[0], 2, e[1], Blocks.IRON_BARS); p.set(e[0], 3, e[1], Blocks.IRON_BARS);
            if (i % 6 == 0) { p.set(e[0], 1, e[1], Blocks.COBBLESTONE); p.set(e[0], 2, e[1], Blocks.COBBLESTONE); p.set(e[0], 3, e[1], Blocks.COBBLESTONE); p.set(e[0], 4, e[1], Blocks.LANTERN); }
        }
        for (int x : new int[]{11, 17}) { for (int y = 1; y <= 4; y++) p.set(x, y, s - 1, Blocks.STONE_BRICKS); p.set(x, 5, s - 1, Blocks.LANTERN); }
        p.wallSign(12, 3, s - 2, N, Blocks.OAK_WALL_SIGN, "PRIVATE", "Members only", "", "");
        // shacks
        shack(p, 2, 3, 8, 7, true); shack(p, 19, 3, 8, 7, false);
        // chop shop garage 12x7 at (2, 17), open to the east (toward the yard)
        chopShop(p, 2, 18);
        // shipping container with the pad (x 9..19, z 12..16 interior), entrance south side
        container(p);
        // watchtower at (24,22)
        tower(p, 23, 21);
        // campfire corner
        p.set(15, 1, 22, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        for (int[] c : new int[][]{{13, 22, 0}, {17, 22, 1}, {15, 20, 2}}) p.chair(c[0], 1, c[1], Blocks.SPRUCE_STAIRS, c[2] == 0 ? E : c[2] == 1 ? W : S);
        // crates, barrels
        for (int[] c : new int[][]{{9, 25}, {10, 25}, {9, 26}, {20, 25}, {21, 25}, {26, 12}, {26, 13}, {5, 12}}) { p.set(c[0], 1, c[1], p.h(c[0], c[1]) % 2 == 0 ? Blocks.BARREL : Blocks.OAK_PLANKS); }
        p.set(9, 2, 25, Blocks.BARREL); p.set(21, 2, 25, Blocks.CHEST);
        p.npc(14, 1, 26, "thug", "ledger_1", null); p.npc(12, 1, 22, "thug", "ledger_3", null); p.npc(22, 1, 15, "thug", "ledger_2", null); p.npc(14, 1, 10, "thug", "ledger_4", null);
        p.npc(13, 1, 18, "fence", "ledger_2", null); p.npc(16, 1, 18, "launderer", "ledger_3", null);
        p.npc(24, 9, 22, "lookout", "ledger_3", null);
    }
    static void shack(Plot p, int x0, int z0, int w, int d, boolean bunks) {
        p.fill(x0, 0, z0, x0 + w - 1, 0, z0 + d - 1, Blocks.SPRUCE_PLANKS);
        for (int y = 1; y <= 3; y++) for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) {
            boolean edge = x == 0 || z == 0 || x == w - 1 || z == d - 1;
            if (!edge) continue;
            boolean corner = (x == 0 || x == w - 1) && (z == 0 || z == d - 1);
            p.set(x0 + x, y, z0 + z, corner ? Blocks.STRIPPED_SPRUCE_LOG : (y == 1 ? Blocks.SPRUCE_PLANKS : Blocks.OAK_PLANKS));
        }
        for (int x = 2; x < w - 2; x += 3) { p.set(x0 + x, 2, z0, Blocks.GLASS_PANE); p.set(x0 + x, 2, z0 + d - 1, Blocks.GLASS_PANE); }
        p.clear(x0 + w / 2, 1, z0 + d - 1, x0 + w / 2, 2, z0 + d - 1); p.door(x0 + w / 2, 1, z0 + d - 1, Blocks.SPRUCE_DOOR, S, false);
        for (int x = -1; x <= w; x++) for (int z = -1; z <= d; z++) {
            boolean e = x == -1 || x == w || z == -1 || z == d;
            p.slab(x0 + x, 4, z0 + z, e ? Blocks.SMOOTH_STONE_SLAB : Blocks.SMOOTH_STONE_SLAB, false);
        }
        p.fill(x0, 4, z0, x0 + w - 1, 4, z0 + d - 1, Blocks.IRON_BLOCK);
        p.lantern(x0 + w / 2, 3, z0 + 2, true);
        if (bunks) { p.bed(x0 + 1, 1, z0 + 2, S, net.minecraft.world.item.DyeColor.GRAY); p.bed(x0 + 3, 1, z0 + 2, S, net.minecraft.world.item.DyeColor.GRAY); p.set(x0 + 5, 1, z0 + 1, Blocks.BARREL); p.set(x0 + 6, 1, z0 + 1, Blocks.CRAFTING_TABLE); }
        else { for (int x = 1; x < w - 1; x++) { p.set(x0 + x, 1, z0 + 1, Blocks.BARREL); } p.chest(x0 + 1, 1, z0 + d - 2, E); p.set(x0 + 2, 1, z0 + 3, Blocks.SMITHING_TABLE); p.set(x0 + 5, 1, z0 + 4, Blocks.ANVIL); }
    }
    static void chopShop(Plot p, int x0, int z0) {
        int w = 11, d = 8;
        p.fill(x0, 0, z0, x0 + w - 1, 0, z0 + d - 1, Blocks.SMOOTH_STONE);
        for (int y = 1; y <= 3; y++) for (int z = 0; z < d; z++) { p.set(x0, y, z0 + z, Blocks.POLISHED_ANDESITE); }
        for (int y = 1; y <= 3; y++) for (int x = 0; x < w; x++) { p.set(x0 + x, y, z0, Blocks.POLISHED_ANDESITE); p.set(x0 + x, y, z0 + d - 1, y == 2 && x % 3 == 1 ? Blocks.IRON_BARS : Blocks.POLISHED_ANDESITE); }
        for (int x = -1; x <= w; x++) for (int z = -1; z <= d; z++) p.set(x0 + x, 4, z0 + z, Blocks.IRON_BLOCK);
        // car on blocks (open south-wall bay, car sits in the middle)
        for (int x = 3; x <= 8; x++) for (int z = 2; z <= 4; z++) { p.set(x0 + x, 2, z0 + z, Blocks.LIGHT_GRAY_CONCRETE); }
        for (int x = 4; x <= 7; x++) for (int z = 2; z <= 4; z++) p.set(x0 + x, 3, z0 + z, x == 4 || x == 7 ? Blocks.GLASS : Blocks.LIGHT_GRAY_CONCRETE);
        for (int x : new int[]{3, 8}) for (int z : new int[]{2, 4}) p.set(x0 + x, 1, z0 + z, Blocks.AIR);   // wheels removed: car on jack stands
        for (int x : new int[]{3, 8}) for (int z : new int[]{2, 4}) p.set(x0 + x, 1, z0 + z, Blocks.COBBLESTONE_WALL);
        p.set(x0 + 1, 1, z0 + 1, Blocks.BLACK_CONCRETE); p.set(x0 + 1, 2, z0 + 1, Blocks.BLACK_CONCRETE); p.set(x0 + 1, 1, z0 + 2, Blocks.BLACK_CONCRETE);
        p.set(x0 + 9, 1, z0 + 1, Blocks.ANVIL); p.set(x0 + 9, 1, z0 + 2, Blocks.GRINDSTONE); p.set(x0 + 9, 1, z0 + 3, Blocks.BARREL);
        p.lantern(x0 + 5, 3, z0 + 3, true);
        p.clear(x0 + 4, 1, z0 + d - 1, x0 + 6, 3, z0 + d - 1);   // open bay
        p.wallSign(x0 + 5, 3, z0 - 1 + 0, N, Blocks.OAK_WALL_SIGN, "", "CHOP SHOP", "", "");
    }
    static void container(Plot p) {
        int x0 = 8, z0 = 11, w = 12, d = 6;
        for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) p.set(x0 + x, 0, z0 + z, Blocks.BLACK_CONCRETE);
        for (int y = 1; y <= 3; y++) for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) {
            boolean edge = x == 0 || z == 0 || x == w - 1 || z == d - 1;
            if (!edge) continue;
            boolean rib = x % 2 == 0;
            p.set(x0 + x, y, z0 + z, (x == 0 || x == w - 1) && y > 0 && false ? Blocks.AIR : rib ? Blocks.BLUE_CONCRETE : Blocks.LIGHT_BLUE_CONCRETE);
        }
        for (int x = -0; x < w; x++) for (int z = 0; z < d; z++) p.set(x0 + x, 4, z0 + z, Blocks.IRON_BLOCK);
        p.clear(x0 + 3, 1, z0 + d - 1, x0 + 5, 3, z0 + d - 1);     // open doorway at the south side
        p.clear(x0 + 1, 1, z0 + 1, x0 + w - 2, 3, z0 + d - 2);
        for (int x = 1; x < w - 1; x++) for (int z = 1; z < d - 1; z++) p.set(x0 + x, 0, z0 + z, (x + z) % 2 == 0 ? Blocks.POLISHED_BLACKSTONE : Blocks.POLISHED_DEEPSLATE);
        p.soulLantern(x0 + 3, 3, z0 + 3, true); p.soulLantern(x0 + 8, 3, z0 + 3, true);
        p.set(13, 0, 13, Ledger.PAD.get());
    }
    static void tower(Plot p, int x0, int z0) {
        for (int y = 1; y <= 8; y++) for (int dx : new int[]{0, 3}) for (int dz : new int[]{0, 3}) p.set(x0 + dx, y, z0 + dz, Blocks.SPRUCE_LOG);
        for (int y : new int[]{3, 6}) for (int i = 0; i <= 3; i++) { p.set(x0 + i, y, z0, Blocks.SPRUCE_FENCE); p.set(x0 + i, y, z0 + 3, Blocks.SPRUCE_FENCE); p.set(x0, y, z0 + i, Blocks.SPRUCE_FENCE); p.set(x0 + 3, y, z0 + i, Blocks.SPRUCE_FENCE); }
        for (int x = -1; x <= 4; x++) for (int z = -1; z <= 4; z++) p.set(x0 + x, 8, z0 + z, Blocks.SPRUCE_PLANKS);
        for (int i = 0; i <= 3; i++) for (int[] e : new int[][]{{-1, i}, {4, i}, {i, -1}, {i, 4}}) p.set(x0 + e[0], 9, z0 + e[1], Blocks.SPRUCE_FENCE);
        for (int x = -1; x <= 4; x++) for (int z = -1; z <= 4; z++) if ((x == -1 || x == 4 || z == -1 || z == 4)) p.set(x0 + x, 9, z0 + z, Blocks.SPRUCE_FENCE);
        for (int y = 1; y <= 8; y++) p.set(x0 + 1, y, z0 + 4 - 4 + 0, Blocks.AIR);
        for (int y = 1; y <= 8; y++) p.set(x0 + 1, y, z0 + 4, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, N));
        p.set(x0 + 1, 8, z0 + 4, Blocks.AIR);
        for (int y = 9; y <= 9; y++) for (int dx : new int[]{-1, 4}) for (int dz : new int[]{-1, 4}) { for (int k = 1; k <= 3; k++) p.set(x0 + dx, y + k, z0 + dz, Blocks.SPRUCE_FENCE); }
        for (int x = -2; x <= 5; x++) for (int z = -2; z <= 5; z++) p.slab(x0 + x, 13, z0 + z, Blocks.SMOOTH_STONE_SLAB, false);
        p.fill(x0 - 1, 12, z0 - 1, x0 + 4, 12, z0 + 4, Blocks.AIR);
        p.lantern(x0 + 1, 12 , z0 + 1, true);
    }
}
