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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static net.indcomplex.property.Kit.*;
import static net.minecraft.world.level.block.Blocks.*;

final class ParkBuildings {
    private ParkBuildings() {}

    // ------------------------------------------------------------------ garage 12x12
    /**
     * A small brick garage: half-timbered gables under a slate roof with overhang and gutters, a tiled canopy over the sectional door, a
     * timber lean-to on the left, drive, path, planting and lamps; inside a marked service bay, a work bench wall, shelving and a desk.
     * The car space (x 2..9, z 2..8) and the door's way stay free.
     */
    static void garage(Blueprint bp) {
        int w = 12, d = 12, wh = 5;
        BlockState brick = mod("brick_red", BRICKS), pier = mod("brick_brown", BRICKS), trim = mod("concrete_panel", SMOOTH_STONE),
                plinth = STONE_BRICKS.defaultBlockState(), floor = mod("epoxy_floor", SMOOTH_STONE), drive = mod("ribbed_concrete", SMOOTH_STONE),
                walk = mod("sidewalk", SMOOTH_STONE), timber = mod("half_timber_plain", BIRCH_PLANKS), post = DARK_OAK_FENCE.defaultBlockState(),
                hedge = prop(AZALEA_LEAVES.defaultBlockState(), "persistent", "true"),
                flower = prop(FLOWERING_AZALEA_LEAVES.defaultBlockState(), "persistent", "true");

        // ground finished to the lot edge, and the whole volume cleared
        bp.fill(-3, 1, -3, w + 2, wh + 7, d + 2, AIR.defaultBlockState());
        bp.fill(-3, 0, -3, w + 2, 0, d + 2, GRASS_BLOCK.defaultBlockState());
        bp.fill(0, 0, 0, w - 1, 0, d - 1, plinth);
        bp.fill(1, 0, 1, w - 2, 0, d - 2, floor);
        bp.fill(3, 0, -3, 8, 0, -1, drive);
        bp.fill(4, 0, 0, 7, 0, 0, drive);
        bp.fill(w, 0, -3, w + 1, 0, 8, walk);
        bp.fill(-3, 0, 2, -1, 0, 9, GRAVEL.defaultBlockState());
        bp.fill(-1, 0, d, w, 0, d, GRAVEL.defaultBlockState());

        // walls: stone plinth, brick, pale band, brown pilasters standing proud of the front, sides and back
        bp.ring(0, 0, w - 1, d - 1, 1, wh, brick);
        bp.ring(0, 0, w - 1, d - 1, 1, 1, plinth);
        bp.ring(0, 0, w - 1, d - 1, wh, wh, trim);
        for (int x : new int[]{0, w - 1}) for (int z : new int[]{0, d - 1}) bp.fill(x, 1, z, x, wh, z, pier);
        for (int x : new int[]{3, 8}) bp.fill(x, 1, 0, x, 3, 0, pier);
        int[][] proud = {{0, -1}, {w - 1, -1}, {-1, 5}, {w, 9}, {4, d}, {7, d}};
        for (int[] q : proud) { bp.fill(q[0], 1, q[1], q[0], 3, q[1], pier); bp.set(q[0], 4, q[1], Buildings.slab(STONE_BRICK_SLAB, false)); }
        bp.fill(3, 4, 0, 8, 4, 0, trim);

        // the door, its controls, a tiled canopy and lamps
        garageDoor(bp, 4, 1, 0, 7, 3, 0, "white", N);
        keypad(bp, 3, 2, -1, N);
        button(bp, 8, 2, 1, S);
        wallLamp(bp, 3, 3, -1, N);
        wallLamp(bp, 8, 3, -1, N);
        Block tile = mod("roof_tile_slate_stairs", DEEPSLATE_TILE_STAIRS).getBlock();
        for (int x = 3; x <= 8; x++) bp.set(x, 4, -1, Buildings.stairs(tile, S, false));
        for (int x : new int[]{2, 9}) bp.set(x, 1, -2, mod("bollard", COBBLESTONE_WALL));

        // windows on all four sides
        for (int x : new int[]{1, 9}) {
            paneRect(bp, x, 2, 0, x + 1, 3, 0);
            for (int i = 0; i < 2; i++) { bp.set(x + i, 1, -1, Buildings.slab(STONE_BRICK_SLAB, true)); bp.set(x + i, 4, -1, Buildings.slab(STONE_BRICK_SLAB, true)); }
        }
        for (int z : new int[]{2, 7}) paneRect(bp, 0, 3, z, 0, 4, z + 1);
        paneRect(bp, w - 1, 2, 2, w - 1, 3, 3);
        for (int z = 2; z <= 3; z++) bp.set(w, 1, z, Buildings.slab(STONE_BRICK_SLAB, true));
        paneRect(bp, 1, 3, d - 1, 2, 4, d - 1);
        paneRect(bp, 9, 3, d - 1, 10, 4, d - 1);

        // side door under its own small canopy
        Buildings.door(bp, w - 1, 1, 6, DARK_OAK_DOOR, W, false);
        for (int z = 5; z <= 7; z++) bp.set(w, 4, z, Buildings.stairs(tile, W, false));
        wallLamp(bp, w, 3, 7, E);

        // roof: half-timbered gables, deep overhang, dark verge, gutters and downpipes
        BlockState roof = mod("roof_tile_slate_slab", DEEPSLATE_TILE_SLAB);
        gable(bp, w, d, wh, roof, timber);
        BlockState verge = mod("roof_tile_dark_slab", BLACKSTONE_SLAB);
        for (int x = -1; x <= w; x++) {
            int i = Math.min(x + 1, w - x);
            for (int z : new int[]{-1, d}) bp.set(x, wh + 1 + i / 2, z, prop(verge, "type", (i & 1) == 1 ? "top" : "bottom"));
        }
        for (int z : new int[]{0, d - 1}) {
            for (int x : new int[]{2, 9}) bp.fill(x, wh + 1, z, x, wh + 2, z, mod("half_timber_cross", DARK_OAK_PLANKS));
            bp.set(3, wh + 2, z, mod("half_timber_diag_r", BIRCH_PLANKS));
            bp.set(8, wh + 2, z, mod("half_timber_diag_l", BIRCH_PLANKS));
            bp.fill(5, wh + 2, z, 6, wh + 3, z, window(true));
        }
        BlockState gutter = prop(IRON_TRAPDOOR.defaultBlockState(), "half", "top");
        for (int z = 0; z < d; z++) if (z < 5 || z > 7) { bp.set(-1, wh, z, gutter); bp.set(w, wh, z, gutter); }
        for (int x : new int[]{-1, w}) bp.fill(x, 1, d - 1, x, wh - 1, d - 1, pane(IRON_BARS.defaultBlockState(), false));
        // the name sign: a dark board high in the gable, nothing in front of it
        bp.fill(3, wh + 1, 0, 8, wh + 1, 0, DARK_OAK_PLANKS.defaultBlockState());
        Buildings.board(bp, 3, wh + 1, 8, wh + 1, -1, N);
        // a brick flue through the right slope
        bp.fill(w - 3, wh + 2, d - 3, w - 3, wh + 6, d - 3, pier);
        bp.set(w - 3, wh + 7, d - 3, mod("chimney_pot", FLOWER_POT));

        // timber lean-to on the left: firewood, drums
        for (int z : new int[]{2, 9}) bp.fill(-3, 1, z, -3, 2, z, post);
        for (int z = 2; z <= 9; z++) {
            bp.set(-3, 3, z, prop(roof, "type", "bottom"));
            bp.set(-2, 3, z, prop(roof, "type", "top"));
            if (z != 5) bp.set(-1, 4, z, prop(roof, "type", "bottom"));
        }
        bp.set(-2, 1, 3, BARREL.defaultBlockState());
        for (int z = 5; z <= 6; z++) bp.set(-2, 1, z, mod("fuel_barrel", CAULDRON));
        for (int z = 7; z <= 8; z++) bp.set(-2, 1, z, prop(SPRUCE_LOG.defaultBlockState(), "axis", "x"));
        bp.set(-2, 2, 8, prop(SPRUCE_LOG.defaultBlockState(), "axis", "x"));

        // back: meter box, pipe, bins, lamp
        bp.set(6, 2, d, mod("substation_panel", IRON_BLOCK, "facing=south"));
        bp.fill(5, 1, d, 5, 3, d, pane(IRON_BARS.defaultBlockState(), true));
        bp.set(1, 1, d, COMPOSTER.defaultBlockState());
        bp.set(2, 1, d, COMPOSTER.defaultBlockState());
        wallLamp(bp, 8, 3, d, S);

        // planting, border and lamp posts
        for (int z = -1; z <= d + 2; z++) { if (z < 1 || z > 10) bp.set(-3, 1, z, hedge); bp.set(w + 2, 1, z, hedge); }
        for (int x = -2; x <= w + 1; x++) bp.set(x, 1, d + 2, Math.floorMod(x, 4) == 1 ? flower : hedge);
        for (int x : new int[]{0, 1, 10, 11}) bp.set(x, 1, -2, x == 1 || x == 10 ? flower : hedge);
        for (int x : new int[]{-2, w + 2}) { bp.fill(x, 1, -3, x, 3, -3, post); bp.set(x, 4, -3, LANTERN.defaultBlockState()); }

        // inside: a marked service bay flush in the floor (no steps), a king-post truss at each tie beam, tube and high-bay lights
        for (int x : new int[]{3, 8}) bp.fill(x, 0, 3, x, 0, 8, mod("hazard_stripe", YELLOW_CONCRETE));
        bp.fill(5, 0, 4, 6, 0, 7, mod("steel_panel", GRAY_CONCRETE));   // the lift plate, flush
        bp.fill(1, 0, 9, w - 2, 0, 9, mod("epoxy_line", YELLOW_CONCRETE, "axis=x"));
        BlockState beam = mod("steel_beam", DARK_OAK_LOG, "axis=x");
        for (int z : new int[]{3, 8}) {
            bp.fill(1, wh + 1, z, w - 2, wh + 1, z, beam);
            bp.fill(5, wh + 2, z, 6, wh + 3, z, post);
            for (int x : new int[]{3, 8}) bp.set(x, wh, z, Lamps.tube(true));
        }
        bp.fill(5, wh + 4, 1, 5, wh + 4, d - 2, mod("steel_beam", DARK_OAK_LOG, "axis=z"));
        bp.fill(5, wh + 1, 6, 5, wh + 3, 6, CHAIN.defaultBlockState());
        bp.set(5, wh, 6, Lamps.highbay()); bp.fill(5, wh + 1, 6, 5, wh + 3, 6, CHAIN.defaultBlockState());   // hung from the ridge beam
        wallLamp(bp, 1, 3, 6, E);
        wallLamp(bp, w - 2, 3, 4, W);

        // back wall: work bench with a tool board and shelves over it, tool cabinet, parts shelving, anvil
        storage(bp, "steel_shelving", 8, 1, d - 2, 2, 2, N);
        storage(bp, "storage_workbench", 5, 1, d - 2, 2, 1, N);
        storage(bp, "tool_cabinet", 4, 1, d - 2, 1, 2, N);
        for (int x = 5; x <= 7; x++) bp.set(x, 2, d - 2, mod("sign_board", AIR, "facing=north", "color=black", "part=" + (x == 5 ? "right" : x == 7 ? "left" : "middle")));
        storage(bp, "wall_shelf", 5, 3, d - 2, 1, 1, N);
        storage(bp, "wall_shelf", 6, 3, d - 2, 1, 1, N);
        bp.set(2, 1, d - 2, ANVIL.defaultBlockState());
        bp.set(1, 1, d - 2, CAULDRON.defaultBlockState());
        // left wall: shelving and drums
        storage(bp, "steel_shelving", 1, 1, 4, 1, 2, E);
        storage(bp, "steel_shelving", 1, 1, 5, 1, 2, E);
        bp.set(1, 1, 7, BARREL.defaultBlockState());
        bp.set(1, 1, 8, mod("fuel_barrel", CAULDRON));
        // desk corner at the front right
        bp.set(w - 2, 1, 1, Buildings.slab(SPRUCE_SLAB, true));
        bp.set(w - 2, 1, 2, Buildings.slab(SPRUCE_SLAB, true));
        bp.set(w - 2, 2, 1, LANTERN.defaultBlockState());
        bp.set(w - 3, 1, 2, Buildings.stairs(SPRUCE_STAIRS, W, false));
        storage(bp, "wall_shelf", w - 2, 3, 2, 1, 1, W);
    }

    // ------------------------------------------------------------------ small shop 20x16
    /**
     * A brick high-street shop the owner runs: two shop windows under striped awnings, a double door, a sign band; a sales floor with empty
     * shelving, a till and a free spot for the shop counter; a stock room behind with its own staff door.
     */
    static void shop(Blueprint bp) {
        int w = 20, d = 16, wh = 6;
        BlockState brick = mod("brick_red", BRICKS), pier = STONE_BRICKS.defaultBlockState(), band = mod("wall_green", GREEN_CONCRETE),
                stall = mod("wall_green_base", GREEN_CONCRETE), plaster = mod("wall_cream", SMOOTH_SANDSTONE), tile = mod("floor_tile", SMOOTH_STONE),
                stock = mod("epoxy_floor", SMOOTH_STONE), walk = mod("sidewalk", SMOOTH_STONE), glass = pane(mod("shop_window", GLASS_PANE), true);

        bp.fill(0, 0, 0, w - 1, 0, d - 1, pier);
        bp.fill(1, 0, 1, w - 2, 0, 10, tile);
        bp.fill(1, 0, 11, w - 2, 0, d - 2, stock);
        bp.fill(0, 0, -3, w - 1, 0, -1, walk);
        bp.fill(w, 0, 12, w + 2, 0, 14, mod("concrete_panel", SMOOTH_STONE));

        bp.ring(0, 0, w - 1, d - 1, 1, wh, brick);
        bp.ring(0, 0, w - 1, d - 1, 1, 1, pier);
        for (int x : new int[]{0, w - 1}) for (int z : new int[]{0, d - 1}) bp.fill(x, 1, z, x, wh, z, pier);

        // shop front: painted timber frame, display windows over a stall riser, recessed look from the piers standing forward
        bp.fill(1, 1, 0, w - 2, 5, 0, band);
        bp.fill(1, 1, 0, w - 2, 1, 0, stall);
        for (int x : new int[]{2, 12}) bp.fill(x, 2, 0, x + 5, 3, 0, glass);
        for (int x : new int[]{1, 8, 11, 18}) {
            bp.fill(x, 1, -1, x, 3, -1, mod("wall_pier_cap", STONE_BRICK_WALL));
            bp.fill(x, 1, -1, x, 3, -1, pier);
            bp.set(x, 4, -1, mod("wall_pier_cap", STONE_BRICK_SLAB));
        }
        Buildings.door(bp, 9, 1, 0, DARK_OAK_DOOR, S, false);
        Buildings.door(bp, 10, 1, 0, DARK_OAK_DOOR, S, true);
        bp.set(9, 3, 0, glass); bp.set(10, 3, 0, glass);
        for (int x = 2; x <= 7; x++) { bp.set(x, 4, -1, mod("awning_striped_red", RED_CARPET, "facing=north")); bp.set(x + 10, 4, -1, mod("awning_striped_red", RED_CARPET, "facing=north")); }
        // the name board over the door and the fascia
        bp.fill(5, 5, 0, 14, 5, 0, DARK_OAK_PLANKS.defaultBlockState());
        Buildings.board(bp, 5, 5, 14, 5, -1, N);
        for (int x : new int[]{1, 8, 11, 18}) wallLamp(bp, x, 3, -2, N);
        // string course and parapet
        bp.ring(0, 0, w - 1, d - 1, wh, wh, pier);
        bp.fill(0, wh + 1, 0, w - 1, wh + 1, d - 1, mod("concrete_panel", SMOOTH_STONE));   // a pale ceiling seen from inside
        bp.fill(1, wh + 2, 1, w - 2, wh + 2, d - 2, mod("roof_gravel", GRAVEL));
        bp.ring(0, 0, w - 1, d - 1, wh + 1, wh + 2, brick);
        bp.ring(0, 0, w - 1, d - 1, wh + 3, wh + 3, Buildings.slab(STONE_BRICK_SLAB, false));
        bp.ring(-1, -1, w, 0, wh, wh, AIR.defaultBlockState());
        for (int x = -1; x <= w; x++) bp.set(x, wh, -1, Buildings.stairs(STONE_BRICK_STAIRS, S, true));
        for (int z : new int[]{4, 8}) bp.fill(1, wh, z, w - 2, wh, z, mod("steel_beam", DARK_OAK_LOG, "axis=x"));
        // piers on the sides and the back, planters under the windows, a hedge and lamp posts to the lot edge
        for (int z : new int[]{5, 10}) for (int x : new int[]{-1, w}) { bp.fill(x, 1, z, x, wh - 1, z, pier); bp.set(x, wh, z, Buildings.slab(STONE_BRICK_SLAB, false)); }
        for (int x : new int[]{7, 12}) { bp.fill(x, 1, d, x, wh - 1, d, pier); bp.set(x, wh, d, Buildings.slab(STONE_BRICK_SLAB, false)); }
        for (int x : new int[]{3, 4, 5, 14, 15, 16}) bp.set(x, 1, -1, prop(x == 4 || x == 15 ? FLOWERING_AZALEA_LEAVES.defaultBlockState() : AZALEA_LEAVES.defaultBlockState(), "persistent", "true"));
        for (int x = -2; x <= w + 1; x++) bp.set(x, 1, d + 2, prop(AZALEA_LEAVES.defaultBlockState(), "persistent", "true"));
        for (int z = 1; z <= d + 1; z++) bp.set(-3, 1, z, prop(AZALEA_LEAVES.defaultBlockState(), "persistent", "true"));
        for (int x : new int[]{-2, w + 1}) { bp.fill(x, 1, -3, x, 3, -3, DARK_OAK_FENCE.defaultBlockState()); bp.set(x, 4, -3, LANTERN.defaultBlockState()); }

        // the raised middle of the parapet with a round attic window
        bp.fill(7, wh + 3, 0, 12, wh + 3, 0, brick);
        for (int x = 7; x <= 12; x++) bp.set(x, wh + 4, 0, Buildings.slab(STONE_BRICK_SLAB, false));
        Buildings.acUnit(bp, 14, wh + 2, 9);

        // side and back windows
        for (int z : new int[]{3, 7}) { paneRect(bp, 0, 4, z, 0, 5, z + 1); paneRect(bp, w - 1, 4, z, w - 1, 5, z + 1); }
        for (int x : new int[]{4, 14}) paneRect(bp, x, 4, d - 1, x + 1, 5, d - 1);

        // partition and stock room
        bp.fill(1, 1, 11, w - 2, wh, 11, plaster);
        bp.fill(1, 1, 11, w - 2, 1, 11, stall);
        for (int x : new int[]{1, 6, 13, 18}) bp.fill(x, 1, 11, x, wh, 11, mod("half_timber_plain", BIRCH_PLANKS));
        for (int x = 7; x <= 12; x++) for (int y = 2; y <= 3; y++) storage(bp, "wall_shelf", x, y, 10, 1, 1, N);   // behind the counter
        for (int x : new int[]{14, 15, 16, 17}) fixture(bp, "wall_display", x, 10, N);
        // the wall above: an upper shelf row, a glazed light band into the stock room, a painted frieze under the ceiling
        for (int x : new int[]{7, 8, 9, 10, 11, 12, 14, 15, 16, 17}) storage(bp, "wall_shelf", x, 4, 10, 1, 1, N);
        for (int x : new int[]{14, 15, 16, 17}) storage(bp, "wall_shelf", x, 3, 10, 1, 1, N);
        for (int[] r : new int[][]{{2, 5}, {7, 12}, {14, 17}}) paneRect(bp, r[0], 5, 11, r[1], 5, 11);
        bp.fill(1, wh, 11, w - 2, wh, 11, band);
        for (int x = 3; x <= 4; x++) bp.set(x, 3, 10, mod("sign_board", AIR, "facing=north", "color=green", "part=" + (x == 3 ? "right" : "left")));   // over the back room door
        bp.fill(3, 1, 11, 4, 2, 11, AIR.defaultBlockState());
        Buildings.door(bp, 3, 1, 11, OAK_DOOR, S, false);
        bp.set(4, 1, 11, plaster); bp.set(4, 2, 11, plaster);
        storage(bp, "pallet_rack", 6, 1, d - 2, 3, 4, N);
        storage(bp, "steel_shelving", 10, 1, d - 2, 2, 2, N);
        storage(bp, "storage_workbench", 13, 1, d - 2, 2, 1, N);
        storage(bp, "tool_cabinet", 16, 1, d - 2, 1, 2, N);
        // staff door to the yard (a storefront gets no garage door)
        Buildings.door(bp, w - 1, 1, 13, DARK_OAK_DOOR, W, false);
        wallLamp(bp, w, 3, 13, E);
        for (int x : new int[]{5, 14}) bp.set(x, wh, 13, Lamps.tube(true));

        // fittings: empty gondolas back to back, wall displays, a till; the owner's shop counter goes on the tile spot by the till
        for (int z = 4; z <= 8; z++) {
            fixture(bp, "store_shelf", 4, z, W); fixture(bp, "store_shelf", 5, z, E);
            fixture(bp, "store_shelf", 14, z, W); fixture(bp, "store_shelf", 15, z, E);
        }
        for (int z = 3; z <= 8; z++) { fixture(bp, "wall_display", 1, z, E); fixture(bp, "wall_display", w - 2, z, W); }
        for (int x = 3; x <= 6; x++) bp.set(x, 1, 1, mod("goods_table", AIR, "facing=north", "goods=empty"));
        for (int x = 13; x <= 16; x++) bp.set(x, 1, 1, mod("goods_table", AIR, "facing=north", "goods=empty"));
        for (int x = 8; x <= 12; x++) bp.set(x, 1, 9, mod("checkout_counter", SMOOTH_QUARTZ, "facing=north"));
        bp.set(10, 2, 9, mod("cash_register", AIR, "facing=north"));
        bp.set(8, 0, 9, mod("marble_light", SMOOTH_QUARTZ));
        for (int x : new int[]{2, 7, 12, 17}) for (int z : new int[]{2, 6}) bp.set(x, wh, z, mod("shop_pendant", LANTERN, "hanging=true"));
    }

    private static void fixture(Blueprint bp, String id, int x, int z, Direction front) {
        for (int y = 0; y < 2; y++) bp.set(x, 1 + y, z, mod(id, AIR, "facing=" + front.getSerializedName(), "half=" + (y == 0 ? "lower" : "upper"), "goods=empty"));
    }

    // ------------------------------------------------------------------ factory 40x32
    static void factory(Blueprint bp) {
        int w = 40, d = 32, wh = 11;
        BlockState brick = mod("industrial_brick", BRICKS), pier = mod("brick_brown", STONE_BRICKS), plinth = STONE_BRICKS.defaultBlockState(),
                trim = mod("concrete_panel", SMOOTH_STONE), dark = mod("steel_panel", GRAY_CONCRETE), floor = mod("floor_tile", SMOOTH_STONE),
                drive = mod("ribbed_concrete", SMOOTH_STONE);

        bp.fill(0, 0, 0, w - 1, 0, d - 1, plinth);
        bp.fill(1, 0, 1, w - 2, 0, d - 2, floor);
        for (int x : new int[]{16, 24}) bp.fill(x, 0, 1, x, 0, d - 7, mod("epoxy_line", YELLOW_CONCRETE, "axis=z"));
        bp.fill(17, 0, -3, 23, 0, 0, drive);
        bp.fill(24, 0, -3, w - 1, 0, -1, mod("sidewalk", SMOOTH_STONE));
        for (int x : new int[]{16, 24}) bp.fill(x, 1, -3, x, 1, -3, mod("bollard", COBBLESTONE_WALL));

        // brick shell with piers, tall steel windows between them
        bp.ring(0, 0, w - 1, d - 1, 1, wh, brick);
        bp.ring(0, 0, w - 1, d - 1, 1, 1, plinth);
        int[] px = {0, 6, 12, 16, 24, 27, 33, w - 1}, pz = {0, 6, 12, 18, 25, d - 1};
        for (int x : px) for (int z : new int[]{0, d - 1}) bp.fill(x, 1, z, x, wh, z, pier);
        for (int z : pz) for (int x : new int[]{0, w - 1}) bp.fill(x, 1, z, x, wh, z, pier);
        for (int x : new int[]{2, 8, 35}) { paneRect(bp, x, 3, 0, x + 2, 4, 0); paneRect(bp, x, 7, 0, x + 2, 9, 0); }
        for (int x : new int[]{13, 29}) paneRect(bp, x, 7, 0, x + 1, 9, 0);
        for (int z : new int[]{2, 8, 14, 20, 27}) for (int x : new int[]{0, w - 1}) paneRect(bp, x, 6, z, x, 9, z + 2);
        for (int x : new int[]{2, 14, 25, 35}) paneRect(bp, x, 8, d - 1, x + 2, 9, d - 1);
        bp.ring(0, 0, w - 1, d - 1, wh, wh, trim);
        bp.ring(0, 0, w - 1, d - 1, wh + 1, wh + 1, brick);

        // truck door, staff door, name board
        bp.fill(16, 6, 0, 24, 6, 0, trim);
        garageDoor(bp, 17, 1, 0, 23, 5, 0, "steel", N);
        keypad(bp, 16, 2, -1, N);
        button(bp, 24, 2, 1, S);
        bp.fill(17, 8, 0, 23, 9, 0, BLACK_CONCRETE.defaultBlockState());
        Buildings.board(bp, 17, 8, 23, 9, -1, N);
        for (int x : new int[]{16, 24}) { flood(bp, x, 6, -1, N); wallLamp(bp, x, 4, -1, N); }
        Buildings.door(bp, 30, 1, 0, DARK_OAK_DOOR, S, false);
        for (int x = 29; x <= 31; x++) bp.set(x, 3, -1, Buildings.slab(SMOOTH_STONE_SLAB, true));
        for (int x : new int[]{27, 33, 6}) wallLamp(bp, x, 4, -1, N);
        paneRect(bp, 34, 2, 0, 37, 3, 0);
        for (int x : new int[]{1, w - 2}) bp.fill(x, 1, -1, x, wh, -1, pane(IRON_BARS.defaultBlockState(), true));

        sawtooth(bp, w, d, wh, brick);

        // dock: raised floor along the back, a ledge outside, three sectional doors
        bp.fill(2, 1, d - 5, w - 3, 1, d - 2, SMOOTH_STONE.defaultBlockState());
        for (int x = 2; x <= w - 3; x++) bp.set(x, 1, d - 6, Buildings.stairs(STONE_BRICK_STAIRS, S, false));
        bp.fill(3, 1, d, w - 5, 1, d + 2, SMOOTH_STONE.defaultBlockState());
        for (int x = 3; x <= w - 5; x++) bp.set(x, 1, d + 2, (x % 4 < 2 ? YELLOW_CONCRETE : BLACK_CONCRETE).defaultBlockState());
        bp.set(w - 4, 1, d + 2, Buildings.stairs(STONE_BRICK_STAIRS, W, false));
        bp.set(w - 4, 1, d + 1, Buildings.stairs(STONE_BRICK_STAIRS, W, false));
        bp.set(w - 4, 1, d, Buildings.stairs(STONE_BRICK_STAIRS, W, false));
        for (int x : new int[]{7, 18, 29}) {
            bp.fill(x - 1, 2, d - 1, x + 5, 6, d - 1, dark);
            garageDoor(bp, x, 2, d - 1, x + 4, 5, d - 1, "steel", S);
            button(bp, x - 1, 3, d - 2, N);
            wallLamp(bp, x + 2, 7, d, S);
        }

        // chimney outside the right wall
        bp.fill(w, 1, d - 7, w + 2, wh + 9, d - 5, brick);
        bp.ring(w, d - 7, w + 2, d - 5, wh + 5, wh + 5, plinth);
        bp.set(w + 1, wh + 9, d - 6, AIR.defaultBlockState());
        bp.set(w + 1, wh + 8, d - 6, CAMPFIRE.defaultBlockState().setValue(net.minecraft.world.level.block.CampfireBlock.SIGNAL_FIRE, true));

        for (int x : new int[]{12, 28}) for (int z : new int[]{8, 17}) bp.fill(x, 1, z, x, wh, z, mod("steel_beam", IRON_BLOCK, "axis=y"));
        crane(bp, 3, w - 4, 3, d - 9, wh - 1, 14);
        Buildings.mezzanine(bp, 1, 2, 11, 10, 3);
        bp.set(6, 8, 6, Lamps.ceiling());
        bp.set(6, 9, 6, OAK_PLANKS.defaultBlockState());

        // racking: pallet racks down the right wall, bar stock, shelving and benches down the left
        for (int z : new int[]{3, 9, 14}) storage(bp, "pallet_rack", w - 2, 1, z, 3, 4, W);
        storage(bp, "bar_stock_rack", 1, 1, 13, 3, 2, E);
        storage(bp, "steel_shelving", 1, 1, 17, 2, 2, E);
        storage(bp, "storage_workbench", 1, 1, 20, 2, 1, E);
        storage(bp, "tool_cabinet", 1, 1, 23, 1, 2, E);
        for (int x : new int[]{3, w - 4}) for (int z : new int[]{12, 22}) wallLamp(bp, x < 9 ? 1 : w - 2, 5, z, x < 9 ? E : W);
        BlockState mark = mod("hazard_stripe", YELLOW_CONCRETE);
        for (int[] bay : new int[][]{{4, 14, 13, 23}, {26, 3, 35, 12}, {26, 15, 35, 23}}) {
            bp.fill(bay[0], 0, bay[1], bay[2], 0, bay[3], mod("wall_blue_base", BLUE_CONCRETE));      // blue border, pale machine pad, hazard edge
            bp.fill(bay[0] + 1, 0, bay[1] + 1, bay[2] - 1, 0, bay[3] - 1, mod("concrete_panel", SMOOTH_STONE));
            bp.fill(bay[0] + 1, 0, bay[1], bay[2] - 1, 0, bay[1], mark);
            storage(bp, "storage_workbench", bay[0] + 1, 1, bay[3], 2, 1, N);
            storage(bp, "tool_cabinet", bay[0] + 4, 1, bay[3], 1, 2, N);
        }
        for (int x : new int[]{3, 8}) storage(bp, "steel_shelving", x, 1, 1, 2, 2, S);
        for (int z : new int[]{19, 23}) storage(bp, "pallet_rack", w - 2, 1, z, 3, 4, W);
        // the office corner under the mezzanine: a glazed screen, desk, chair and files
        for (int x = 1; x <= 9; x++) if (x < 6 || x > 7) { bp.set(x, 1, 10, mod("concrete_panel", SMOOTH_STONE)); bp.set(x, 2, 10, window(true)); }
        for (int x = 3; x <= 4; x++) bp.set(x, 1, 6, Buildings.slab(SPRUCE_SLAB, true));
        bp.set(4, 2, 6, LANTERN.defaultBlockState()); bp.set(3, 1, 5, Buildings.stairs(SPRUCE_STAIRS, N, false));
        storage(bp, "steel_shelving", 1, 1, 4, 1, 2, E);
        for (int x = 3; x < w - 2; x += 6) for (int z = 4; z < d - 3; z += 6) for (int y : new int[]{4, wh - 2}) if (bp.get(x, y, z) == null || bp.get(x, y, z).isAir()) bp.set(x, y, z, LIGHT.defaultBlockState());
        for (int z : new int[]{5, 11, 17, 23}) for (int x : new int[]{1, w - 2}) if (x > 1 || z > 11) wallLamp(bp, x, 4, z, x == 1 ? E : W);
        for (int x : new int[]{9, 20, 31}) for (int z : new int[]{9, 19}) { bp.fill(x, 9, z, x, wh, z, CHAIN.defaultBlockState()); bp.set(x, 8, z, Lamps.highbay()); }
        for (int z = 26; z <= 27; z++) for (int x : new int[]{2, 3, 36, 37}) bp.set(x, 2, z - 1, BARREL.defaultBlockState());
        // lamps under the mezzanine
        for (int x : new int[]{4, 9}) for (int z : new int[]{4, 8}) bp.set(x, 4, z, Lamps.ceiling());
    }

    /** Three saw teeth over the flat roof: glass facing the front, corrugated slope falling to the back, steel tie beams with high-bay lamps. */
    static void sawtooth(Blueprint bp, int w, int d, int wh, BlockState wall) {
        BlockState sheet = mod("corrugated_metal_galvanized_slab", SMOOTH_STONE_SLAB), beam = mod("steel_beam", IRON_BLOCK, "axis=x");
        int bay = (d - 2) / 3;
        for (int t = 0; t < 3; t++) {
            int z0 = 1 + t * bay, z1 = t == 2 ? d - 2 : z0 + bay - 1;
            for (int z = z0; z <= z1; z++) {
                int halves = 8 - (z - z0) * 6 / Math.max(1, z1 - z0);
                int y = wh + 1 + halves / 2;
                for (int x = 0; x < w; x++) bp.set(x, y, z, prop(sheet, "type", (halves & 1) == 1 ? "top" : "bottom"));
                for (int x : new int[]{0, w - 1}) {
                    bp.fill(x, wh + 2, z, x, y - 1, z, wall);
                    if ((halves & 1) == 1) bp.set(x, y, z, prop(sheet, "type", "double"));
                }
            }
            paneRect(bp, 1, wh + 2, z0, w - 2, wh + 4, z0);
            for (int x = 0; x < w; x += 13) bp.fill(x, wh + 2, z0, x, wh + 4, z0, mod("steel_beam", IRON_BLOCK, "axis=y"));
            bp.fill(1, wh + 1, z0, w - 2, wh + 1, z0, beam);
            int zm = (z0 + z1) / 2;
            bp.fill(1, wh + 1, zm, w - 2, wh + 1, zm, beam);
            for (int x = 6; x < w - 3; x += 9) bp.set(x, wh, zm, Lamps.highbay());
        }
    }

    /** Overhead crane: steel runways along z, a yellow bridge across x with a trolley and hook. */
    static void crane(Blueprint bp, int xa, int xb, int za, int zb, int y, int bridgeZ) {
        BlockState run = mod("steel_beam", IRON_BLOCK, "axis=z"), yellow = YELLOW_CONCRETE.defaultBlockState();
        for (int z = za; z <= zb; z++) { bp.set(xa, y, z, run); bp.set(xb, y, z, run); }
        for (int x = xa + 1; x < xb; x++) bp.set(x, y, bridgeZ, yellow);
        for (int x : new int[]{xa, xb}) bp.fill(x, y - 1, bridgeZ - 1, x, y - 1, bridgeZ + 1, GRAY_CONCRETE.defaultBlockState());
        int tx = (xa + xb) / 2 + 2;
        bp.fill(tx - 1, y - 1, bridgeZ, tx + 1, y - 1, bridgeZ, GRAY_CONCRETE.defaultBlockState());
        for (int i = 2; i <= 4; i++) bp.set(tx, y - i, bridgeZ, CHAIN.defaultBlockState());
        bp.set(tx, y - 5, bridgeZ, HOPPER.defaultBlockState());
    }

    /**
     * Gable roof of half slabs, ridge running front to back, one block of overhang all round. The two gable ends are filled with `wall`.
     * Rises half a block per block, starting just above the walls (wh).
     */
    static void gable(Blueprint bp, int w, int d, int wh, BlockState slab, BlockState wall) {
        for (int x = -1; x <= w; x++) {
            int i = Math.min(x + 1, w - x);
            int y = wh + 1 + i / 2;
            boolean top = (i & 1) == 1;
            for (int z = -1; z <= d; z++) {
                // over a wall a top slab is doubled, so no slit shows between the wall and the roof
                boolean shut = top && (x == 0 || x == w - 1 || z == 0 || z == d - 1) && x >= 0 && x < w && z >= 0 && z < d;
                bp.set(x, y, z, prop(slab, "type", shut ? "double" : top ? "top" : "bottom"));
            }
            if (x >= 0 && x < w) for (int gy = wh + 1; gy < y; gy++) { bp.set(x, gy, 0, wall); bp.set(x, gy, d - 1, wall); }
        }
    }

    // ------------------------------------------------------------------ realty office and gate
    /** The park's realty office, front to the south: buff brick, big front windows under a blue striped awning, one tiled floor. */
    static Blueprint office(BlockPos originMin, Block deskBlock) {
        int w = ParkLayout.OFF_W, d = ParkLayout.OFF_D, wh = 5;
        Blueprint bp = new Blueprint(w, d, wh + 4, Tier.MARGIN, originMin, Direction.SOUTH);
        BlockState brick = mod("brick_buff", BRICKS), pier = mod("brick_brown", BRICKS), plinth = STONE_BRICKS.defaultBlockState(), frame = mod("wall_blue_base", DARK_OAK_PLANKS);
        bp.fill(0, 0, 0, w - 1, 0, d - 1, plinth);
        bp.fill(1, 0, 1, w - 2, 0, d - 2, mod("floor_tile", SMOOTH_STONE));
        bp.fill(4, 0, -3, 13, 0, -1, mod("sidewalk", POLISHED_ANDESITE));
        bp.ring(0, 0, w - 1, d - 1, 1, wh, brick);
        bp.ring(0, 0, w - 1, d - 1, 1, 1, plinth);
        for (int x : new int[]{0, 5, 12, w - 1}) for (int z : new int[]{0, d - 1}) bp.fill(x, 1, z, x, wh, z, pier);
        bp.fill(1, 1, 0, w - 2, wh, 0, frame);
        for (int x : new int[]{0, 6, 11, w - 1}) bp.fill(x, 1, 0, x, wh, 0, pier);
        for (int x : new int[]{1, 12}) paneRect(bp, x, 2, 0, x + 4, 3, 0);
        Buildings.door(bp, 8, 1, 0, DARK_OAK_DOOR, S, false); Buildings.door(bp, 9, 1, 0, DARK_OAK_DOOR, S, true);
        for (int x = 1; x <= w - 2; x++) if (x < 6 || x > 11) bp.set(x, 4, -1, mod("awning_striped_blue", BLUE_CARPET, "facing=north"));
        for (int x : new int[]{6, 11}) wallLamp(bp, x, 3, -1, N);
        for (int z : new int[]{3, 7}) { paneRect(bp, 0, 3, z, 0, 4, z + 1); paneRect(bp, w - 1, 3, z, w - 1, 4, z + 1); }
        for (int x : new int[]{2, 14}) paneRect(bp, x, 3, d - 1, x + 1, 4, d - 1);
        bp.fill(0, wh + 1, 0, w - 1, wh + 1, d - 1, mod("roof_gravel", GRAVEL));
        bp.ring(-1, -1, w, d, wh + 1, wh + 1, Buildings.slab(STONE_BRICK_SLAB, true));
        bp.ring(0, 0, w - 1, d - 1, wh + 2, wh + 2, Buildings.slab(STONE_BRICK_SLAB, false));
        bp.fill(6, wh + 2, 0, 11, wh + 2, 0, brick);
        for (int x = 6; x <= 11; x++) bp.set(x, wh + 3, 0, Buildings.slab(STONE_BRICK_SLAB, false));
        // reception: desk with a counter either side, waiting chairs, map table, files along the back
        bp.set(8, 1, 5, Buildings.face(deskBlock, N));
        for (int x : new int[]{7, 9}) bp.set(x, 1, 5, mod("checkout_counter", SPRUCE_PLANKS, "facing=north"));
        bp.set(8, 1, 7, Buildings.stairs(OAK_STAIRS, S, false));
        for (int x = 2; x <= 4; x++) bp.set(x, 1, 3, Buildings.stairs(DARK_OAK_STAIRS, S, false));
        bp.set(w - 3, 1, 4, CARTOGRAPHY_TABLE); bp.set(w - 5, 1, 4, LECTERN);
        for (int x = 2; x <= w - 3; x++) { bp.set(x, 1, d - 2, BOOKSHELF); if (x > 5 && x < 12) bp.set(x, 2, d - 2, BOOKSHELF); }
        bp.set(w - 2, 1, 8, CHEST);
        for (int x : new int[]{4, 13}) for (int z : new int[]{3, 8}) bp.set(x, wh, z, Lamps.ceiling());
        Buildings.sign(bp, 8, wh, -1, N, 2);
        return bp;
    }

    /** Park entrance gate across the entry road: local x = 3 deep, local z = 13 across. Brick piers, a panel beam, lamps. */
    static Blueprint gate(BlockPos originMin) {
        Blueprint bp = new Blueprint(3, 13, 12, 2, originMin, Direction.NORTH);
        BlockState brick = mod("industrial_brick", BRICKS), plinth = STONE_BRICKS.defaultBlockState(), beam = mod("steel_panel", BLACK_CONCRETE), stone = mod("concrete_panel", SMOOTH_STONE);
        for (int z : new int[]{0, 1, 11, 12}) { bp.fill(0, 0, z, 2, 9, z, brick); bp.fill(0, 0, z, 2, 1, z, plinth); bp.fill(0, 10, z, 2, 10, z, Buildings.slab(STONE_BRICK_SLAB, false)); }
        bp.fill(0, 7, 2, 2, 7, 10, stone);
        bp.fill(0, 8, 2, 2, 8, 10, beam);
        bp.fill(0, 9, 2, 2, 9, 10, stone);
        bp.fill(1, 10, 2, 1, 10, 10, Buildings.slab(STONE_BRICK_SLAB, false));
        for (int z : new int[]{1, 11}) { wallLamp(bp, -1, 4, z, W); wallLamp(bp, 3, 4, z, E); }
        for (int z : new int[]{3, 9}) { flood(bp, -1, 9, z, W); }
        Buildings.sign(bp, -1, 8, 5, W, 10); Buildings.sign(bp, -1, 8, 6, W, 11); Buildings.sign(bp, -1, 8, 7, W, 12);
        return bp;
    }

    // ------------------------------------------------------------------ industrial complex 64x48
    /** 64x48 complex: two halls linked by a glazed bridge, rail spur, helipad, lobby, cranes. */
    static void complex(Blueprint bp) {
        int w = 64, d = 48, wh = 11;
        BlockState wall = mod("precast_panel", LIGHT_GRAY_CONCRETE), pil = mod("concrete_panel", GRAY_CONCRETE), base = mod("industrial_brick", BRICKS),
                dark = mod("steel_panel", GRAY_CONCRETE), floor = mod("floor_tile", SMOOTH_STONE);
        Buildings.hall(bp, 0, 0, 29, d - 1, wh, SMOOTH_STONE, GRAY_CONCRETE, LIGHT_GRAY_CONCRETE, GRAY_CONCRETE, SMOOTH_STONE, STONE_BRICKS, 6, 3, 8, LIGHT_BLUE_STAINED_GLASS_PANE);
        skinHall(bp, 0, 29, d, wh, wall, pil, base, floor);
        Buildings.hall(bp, 34, 0, w - 1, d - 1, wh, SMOOTH_STONE, GRAY_CONCRETE, LIGHT_GRAY_CONCRETE, GRAY_CONCRETE, SMOOTH_STONE, STONE_BRICKS, 6, 3, 8, LIGHT_BLUE_STAINED_GLASS_PANE);
        skinHall(bp, 34, w - 1, d, wh, wall, pil, base, floor);
        // courtyard + glazed bridge between the halls
        bp.fill(30, 0, 0, 33, 0, d - 1, POLISHED_ANDESITE);
        bp.fill(30, 0, 20, 33, 0, 27, GRAY_CONCRETE);
        for (int x = 30; x <= 33; x++) for (int y = 1; y <= 4; y++) { bp.set(x, y, 20, GLASS_PANE); bp.set(x, y, 27, GLASS_PANE); }
        for (int z = 20; z <= 27; z++) for (int x = 30; x <= 33; x++) bp.set(x, 5, z, GLASS);
        for (int z : new int[]{20, 27}) for (int x : new int[]{30, 33}) bp.fill(x, 1, z, x, 5, z, GRAY_CONCRETE);
        for (int z = 22; z <= 25; z++) for (int y = 1; y <= 3; y++) { bp.set(29, y, z, AIR.defaultBlockState()); bp.set(34, y, z, AIR.defaultBlockState()); }
        // lobby on hall A front
        bp.fill(12, 1, 0, 17, 9, 0, AIR.defaultBlockState());
        bp.fill(11, 1, 0, 11, 9, 0, GRAY_CONCRETE); bp.fill(18, 1, 0, 18, 9, 0, GRAY_CONCRETE);
        Buildings.door(bp, 14, 1, 0, DARK_OAK_DOOR, S, false); Buildings.door(bp, 15, 1, 0, DARK_OAK_DOOR, S, true);
        bp.fill(12, 1, 0, 13, 3, 0, GLASS); bp.fill(16, 1, 0, 17, 3, 0, GLASS);
        for (int x = 12; x <= 17; x++) { bp.set(x, 4, 0, GRAY_CONCRETE); for (int y = 5; y <= 8; y++) bp.set(x, y, 0, GLASS); bp.set(x, 9, 0, GRAY_CONCRETE); }
        for (int x = 10; x <= 19; x++) for (int z = -3; z <= -1; z++) bp.set(x, 5, z, Buildings.slab(STONE_BRICK_SLAB, true));
        for (int x : new int[]{10, 19}) bp.fill(x, 1, -3, x, 4, -3, GRAY_CONCRETE);
        bp.fill(10, 10, 0, 19, 11, 0, BLACK_CONCRETE);
        Buildings.board(bp, 10, 10, 19, 11, -1, N);
        // truck doors on both halls
        for (int x0 : new int[]{21, 44}) {
            bp.fill(x0 - 1, 1, 0, x0 + 7, 7, 0, pil);
            bp.fill(x0 - 1, 8, 0, x0 + 7, 8, 0, dark);
            garageDoor(bp, x0, 1, 0, x0 + 6, 5, 0, "steel", N);
            keypad(bp, x0 - 1, 2, -1, N);
            button(bp, x0 + 7, 2, 1, S);
            flood(bp, x0 - 1, 7, -1, N); flood(bp, x0 + 7, 7, -1, N);
            bp.fill(x0, 0, -3, x0 + 6, 0, -1, mod("ribbed_concrete", GRAY_CONCRETE));
            for (int x : new int[]{x0 - 1, x0 + 7}) { bp.set(x, 1, -2, mod("bollard", COBBLESTONE_WALL)); bp.fill(x, 0, 1, x, 0, 34, mod("epoxy_line", YELLOW_CONCRETE, "axis=z")); }
        }
                bp.fill(10, 0, -3, 19, 0, -1, POLISHED_ANDESITE);
                // rear dock on hall B
        for (int x = 36; x <= w - 5; x++) { for (int z = d; z <= d + 2; z++) bp.set(x, 1, z, SMOOTH_STONE); bp.set(x, 1, d + 2, (x & 1) == 0 ? YELLOW_CONCRETE : BLACK_CONCRETE); }
        for (int x = 36; x <= w - 3; x++) { for (int z = d - 5; z <= d - 2; z++) bp.set(x, 1, z, SMOOTH_STONE); bp.set(x, 1, d - 6, Buildings.stairs(STONE_BRICK_STAIRS, S, false)); }
        for (int x : new int[]{38, 46, 54}) {
            bp.fill(x - 1, 2, d - 1, x + 4, 6, d - 1, dark);
            garageDoor(bp, x, 2, d - 1, x + 3, 5, d - 1, "steel", S);
            button(bp, x - 1, 3, d - 2, N);
            wallLamp(bp, x + 1, 7, d, S);
            bp.set(x - 1, 2, d + 2, BLACK_CONCRETE); bp.set(x + 4, 2, d + 2, BLACK_CONCRETE);
        }
        // rail spur east of hall B
        for (int z = -3; z <= d + 2; z++) for (int x = w; x <= w + 2; x++) bp.set(x, 0, z, GRAVEL);
        for (int z = 6; z <= d - 8; z += 14) {
            bp.fill(w - 1, 1, z, w - 1, 6, z + 5, dark);
            garageDoor(bp, w - 1, 1, z, w - 1, 5, z + 5, "steel", E);
            button(bp, w - 2, 2, z + 6, W);
            for (int zz = z; zz <= z + 5; zz++) bp.set(w, 0, zz, (zz & 1) == 0 ? YELLOW_CONCRETE : BLACK_CONCRETE);
        }
        for (int z = -2; z <= d + 1; z++) bp.set(w + 1, 1, z, Buildings.with(RAIL.defaultBlockState(), BlockStateProperties.RAIL_SHAPE, RailShape.NORTH_SOUTH));
        for (int z = -3; z <= d + 2; z += 5) bp.set(w + 2, 1, z, OAK_FENCE);
        bp.set(w + 1, 1, d + 2, IRON_BLOCK); bp.set(w + 1, 2, d + 2, RED_CONCRETE); bp.set(w + 1, 1, -3, IRON_BLOCK); bp.set(w + 1, 2, -3, RED_CONCRETE);
        // helipad on hall A roof
        int cx = 14, cz = 30, ry = wh + 2;
        bp.fill(cx - 6, ry, cz - 6, cx + 6, ry, cz + 6, GRAY_CONCRETE);
        for (int a = 0; a < 360; a += 3) {
            int rx = cx + (int) Math.round(Math.cos(Math.toRadians(a)) * 5.4), rz = cz + (int) Math.round(Math.sin(Math.toRadians(a)) * 5.4);
            bp.set(rx, ry, rz, YELLOW_CONCRETE);
        }
        for (int z = cz - 3; z <= cz + 3; z++) { bp.set(cx - 2, ry, z, WHITE_CONCRETE); bp.set(cx + 2, ry, z, WHITE_CONCRETE); }
        for (int x = cx - 2; x <= cx + 2; x++) bp.set(x, ry, cz, WHITE_CONCRETE);
        for (int[] c : new int[][]{{-6, -6}, {6, -6}, {-6, 6}, {6, 6}, {0, -6}, {0, 6}, {-6, 0}, {6, 0}}) bp.set(cx + c[0], ry, cz + c[1], SEA_LANTERN);
        for (int y = 1; y <= wh + 2; y++) bp.set(30, y, 6, Buildings.ladder(E));
        // a shaped roof line: a stone cornice all round each hall, raised pier heads, a tower over the lobby and gate piers on the drive
        BlockState cap = Buildings.slab(STONE_BRICK_SLAB, true);
        for (int[] h : new int[][]{{0, 29}, {34, w - 1}}) {
            bp.ring(h[0] - 1, -1, h[1] + 1, d, wh + 1, wh + 1, cap);
            for (int x = h[0]; x <= h[1]; x += 6) for (int z : new int[]{0, d - 1}) { bp.fill(x, wh + 2, z, x, wh + 3, z, pil); bp.set(x, wh + 4, z, Buildings.slab(STONE_BRICK_SLAB, false)); }
        }
        bp.fill(10, wh + 1, 0, 19, wh + 4, 0, base);
        bp.fill(12, wh + 2, 0, 17, wh + 3, 0, window(true));
        for (int x : new int[]{10, 19}) bp.fill(x, wh + 1, 0, x, wh + 5, 0, pil);
        bp.ring(9, -1, 20, 0, wh + 5, wh + 5, cap);
        for (int x : new int[]{20, 29, 43, 52}) { bp.fill(x, 1, -3, x, 3, -3, base); bp.set(x, 4, -3, Buildings.slab(STONE_BRICK_SLAB, false)); bp.set(x, 5, -3, LANTERN.defaultBlockState()); }
        // interior
        for (int x : new int[]{8, 15, 22, 42, 49, 56}) for (int z = 6; z < d - 4; z += 8) { bp.fill(x, 9, z, x, wh, z, CHAIN.defaultBlockState()); bp.set(x, 8, z, Lamps.highbay()); }
        for (int z = 6; z < d - 4; z += 12) { wallLamp(bp, 1, 6, z, E); wallLamp(bp, 28, 6, z, W); wallLamp(bp, 35, 6, z, E); }   // on the piers, not the glass
        for (int x = 3; x < w - 2; x += 6) if (x < 29 || x > 34) for (int z = 4; z < d - 3; z += 6) for (int y : new int[]{4, wh - 2, wh}) if (bp.get(x, y, z) == null || bp.get(x, y, z).isAir()) bp.set(x, y, z, LIGHT.defaultBlockState());
        // marked floor zones: blue machine bays in both halls, yellow storage strips along the racking, a green assembly zone at the back of hall B
        for (int[] b : new int[][]{{3, 14, 12, 23}, {3, 27, 12, 40}, {14, 14, 19, 23}, {14, 27, 19, 40}, {37, 6, 41, 18}, {37, 22, 41, 34}, {53, 6, 61, 18}, {53, 22, 61, 34}})
            zone(bp, b[0], b[1], b[2], b[3], mod("wall_blue_base", BLUE_CONCRETE), mod("concrete_panel", SMOOTH_STONE));
        for (int[] b : new int[][]{{1, 13, 2, 34}, {35, 13, 36, 34}}) bp.fill(b[0], 0, b[1], b[2], 0, b[3], mod("hazard_stripe", YELLOW_CONCRETE));
        zone(bp, 53, 36, 61, 41, mod("wall_green", GREEN_CONCRETE), mod("concrete_panel", SMOOTH_STONE));
        for (int[] b : new int[][]{{3, 23}, {3, 40}, {14, 23}, {14, 40}, {37, 18}, {37, 34}, {57, 18}, {57, 34}}) storage(bp, "storage_workbench", b[0] + 1, 1, b[1], 2, 1, N);
        for (int x : new int[]{9, 20, 41, 49, 58}) for (int z = 10; z <= 38; z += 14) bp.fill(x, 1, z, x, wh, z, mod("steel_beam", IRON_BLOCK, "axis=y"));
        ParkBuildings.crane(bp, 38, w - 3, 3, d - 9, wh - 1, 20);
        ParkBuildings.crane(bp, 2, 27, 3, d - 9, wh - 1, 36);
        for (int x : new int[]{5, 13, 21, 39, 47, 55}) for (int z = 4; z < d - 4; z += 8) bp.set(x, wh, z, Lamps.highbay());
        // under the roof of both halls: pale girders and rows of lit ceiling panels, so it reads as a roof from inside
        for (int z = 10; z < d - 3; z += 8) for (int[] h : new int[][]{{1, 28}, {35, w - 2}})
            for (int x = h[0]; x <= h[1]; x++) if (bp.get(x, wh, z) == null || bp.get(x, wh, z).isAir() || bp.get(x, wh, z).is(LIGHT)) bp.set(x, wh, z, mod("steel_beam", IRON_BLOCK, "axis=x"));
        for (int z = 4; z < d - 3; z += 4) for (int x : new int[]{3, 4, 10, 11, 17, 18, 24, 25, 38, 39, 45, 46, 52, 53, 59, 60})
            if ((z - 10) % 8 != 0 && (bp.get(x, wh, z) == null || bp.get(x, wh, z).isAir() || bp.get(x, wh, z).is(LIGHT))) bp.set(x, wh, z, Lamps.ceiling());
        for (int z = 14; z <= 30; z += 6) { storage(bp, "pallet_rack", 1, 1, z, 3, 4, E); storage(bp, "pallet_rack", 35, 1, z, 3, 4, E); }
        Buildings.mezzanine(bp, 1, 2, 10, 10, 3);
        for (int[] u : new int[][]{{38, 6}, {56, 30}, {4, 6}}) Buildings.acUnit(bp, u[0], wh + 2, u[1]);
        for (int y = wh + 2; y <= wh + 9; y++) bp.set(22, y, 3, IRON_BARS);
        for (int x = 23; x <= 25; x++) for (int y = wh + 8; y <= wh + 9; y++) bp.set(x, y, 3, y == wh + 8 ? WHITE_TERRACOTTA : BLUE_TERRACOTTA);
        for (int x : new int[]{0, 6, 40}) wallLamp(bp, x, 5, -1, N);   // on the front piers: a lamp on the glass drops off
    }

    private static void zone(Blueprint bp, int x0, int z0, int x1, int z1, BlockState border, BlockState pad) {
        bp.fill(x0, 0, z0, x1, 0, z1, border);
        bp.fill(x0 + 1, 0, z0 + 1, x1 - 1, 0, z1 - 1, pad);
    }

    /** Lay the complex's materials over the hall shell: panel walls on a brick base, concrete piers, one floor. */
    private static void skinHall(Blueprint bp, int x0, int x1, int d, int wh, BlockState wall, BlockState pil, BlockState base, BlockState floor) {
        bp.fill(x0 + 1, 0, 1, x1 - 1, 0, d - 2, floor);
        for (int x = x0; x <= x1; x++) for (int z : new int[]{0, d - 1}) skinColumn(bp, x, z, (x - x0) % 6 == 0 || x == x1, wh, wall, pil, base);
        for (int z = 1; z < d - 1; z++) for (int x : new int[]{x0, x1}) skinColumn(bp, x, z, z % 6 == 0, wh, wall, pil, base);
    }
    private static void skinColumn(Blueprint bp, int x, int z, boolean pier, int wh, BlockState wall, BlockState pil, BlockState base) {
        for (int y = 1; y <= wh; y++) {
            BlockState s = bp.get(x, y, z);
            if (s != null && s.is(LIGHT_BLUE_STAINED_GLASS_PANE)) bp.set(x, y, z, window(z == 0 || z == bp.d - 1));
            else bp.set(x, y, z, pier ? pil : y <= 2 ? base : wall);
        }
    }
}
