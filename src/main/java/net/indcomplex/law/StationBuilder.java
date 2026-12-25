/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import net.indcomplex.core.Hooks;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.indcomplex.townlife.TownData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.item.DyeColor;

final class StationBuilder {
    private StationBuilder() {}
    static final int W = 49, D = 26;
    private static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, WE = Direction.WEST;

    static boolean build(ServerLevel lv, BlockPos at, int rot, BlockPos center, String nation, int extraSlope) {
        Plot probe = new Plot(lv, at.getX(), 0, at.getZ(), rot, 1);
        int ax = probe.wx(0, 0), az = probe.wz(0, 0), bx = probe.wx(W - 1, D - 1), bz = probe.wz(W - 1, D - 1);
        BoundingBox lot = new BoundingBox(Math.min(ax, bx), -64, Math.min(az, bz), Math.max(ax, bx), 320, Math.max(az, bz));
        BoundingBox claim = Stations.lotBox(lv, at, rot, 6);
        if (Hooks.reserved(claim) || TownData.get(lv).overlaps(claim) || net.indcomplex.core.Planned.taken(lv, claim)) return false;
        Builder.Site site = Builder.checkRect(lv, lot.minX() - 1, lot.minZ() - 1, lot.maxX() + 1, lot.maxZ() + 1, 3 + extraSlope);
        if (site == null) return false;
        TownData.get(lv).addBox(claim);
        Hooks.reservedAreas.add(claim);
        int baseY = site.baseY();
        Plot p = new Plot(lv, at.getX(), baseY, at.getZ(), rot, at.getX() * 31L + at.getZ());
        net.minecraft.nbt.CompoundTag spec = new net.minecraft.nbt.CompoundTag();
        spec.putString("t", "station"); spec.putLong("at", at.asLong()); spec.putInt("by", baseY); spec.putInt("rot", rot);
        if (nation != null) spec.putString("nation", nation);
        Plot plan = plot(lv, spec);
        // the skirt and the approach read the ground, so they are kept as a block list, not made again
        int pre = plan.pre.size(), ops = plan.ops.size();
        skirt(lv, plan, lot, baseY);
        approach(lv, plan, center, lot);
        Builder.writeOps(spec, "pre", plan.pre.subList(pre, plan.pre.size()));
        Builder.writeOps(spec, "ops", plan.ops.subList(ops, plan.ops.size()));
        Builder.submit(lv, plan, lot, spec);
        return true;
    }
    /** The station itself from its record; a saved skirt and approach are added when there are any. */
    static Plot plot(ServerLevel lv, net.minecraft.nbt.CompoundTag s) {
        BlockPos at = BlockPos.of(s.getLong("at"));
        String nation = s.contains("nation") ? s.getString("nation") : null;
        Plot p = new Plot(lv, at.getX(), s.getInt("by"), at.getZ(), s.getInt("rot"), at.getX() * 31L + at.getZ());
        LawData data = LawData.get(lv.getServer());
        LawData.Station st = new LawData.Station();
        st.id = Stations.nextId(data);
        String nm = nation == null ? "Spawn Town" : cap(nation);
        st.name = nm + " Police Station"; st.nation = nation == null ? "" : nation;
        layout(p, st);
        if (s.contains("pre")) Builder.readOps(lv, s, "pre", p.pre);
        if (s.contains("ops")) Builder.readOps(lv, s, "ops", p.ops);
        p.then(() -> {
            if (data.stations.stream().noneMatch(o -> o == st || st.front != null && st.front.equals(o.front))) {
                st.id = Stations.nextId(data);
                data.stations.add(st); data.setDirty();
            }
            net.indcomplex.IndComplex.LOG.info("law: police station '{}' built at {}", st.name, st.front);
        });
        return p;
    }
    static String cap(String s) { StringBuilder b = new StringBuilder(); for (String w : s.split("_")) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' '); return b.toString().trim(); }

    // ------------------------------------------------------------------ the building
    static void layout(Plot p, LawData.Station st) {
        Block BR = Blocks.BRICKS, QZ = Blocks.SMOOTH_QUARTZ, BLUE = Blocks.BLUE_CONCRETE, WHITE = Blocks.WHITE_CONCRETE;
        // ---- ground
        p.fill(0, 0, 0, W - 1, 0, D - 1, Blocks.GRASS_BLOCK);
        p.fill(0, 0, 0, 31, 0, 3, Blocks.POLISHED_ANDESITE);                    // sidewalk
        p.fill(0, 0, 0, 31, 0, 0, Blocks.STONE_BRICKS);                        // curb line
        p.fill(2, 0, 18, 31, 0, 24, Blocks.GRAVEL);                            // rear yard
        p.fill(32, 0, 0, 48, 0, 24, Blocks.GRAY_CONCRETE);                     // parking lot
        for (int x : new int[]{35, 39, 43, 47}) { for (int z = 5; z <= 9; z++) p.set(x, 0, z, WHITE); for (int z = 15; z <= 19; z++) p.set(x, 0, z, WHITE); }
        for (int x = 36; x <= 46; x += 4) { p.set(x + 1, 0, 4, WHITE); p.set(x + 1, 0, 14, WHITE); }
        // ---- building floors (ground floor)
        p.checker(3, 5, 14, 16, 0, Blocks.POLISHED_ANDESITE, Blocks.SMOOTH_STONE);
        p.fill(16, 0, 5, 30, 0, 16, Blocks.POLISHED_DEEPSLATE);
        p.fill(2, 0, 4, 31, 0, 4, Blocks.POLISHED_ANDESITE);
        p.fill(8, 1, 5, 9, 1, 9, Blocks.LIGHT_BLUE_CARPET);
        // ---- shell: first floor brick, blue band, second floor quartz, roof
        p.walls(2, 1, 4, 31, 4, 17, BR);
        p.walls(2, 5, 4, 31, 5, 17, BLUE);
        p.walls(2, 6, 4, 31, 8, 17, QZ);
        p.fill(2, 9, 4, 31, 9, 17, Blocks.POLISHED_ANDESITE);                   // roof surface (also second-floor ceiling)
        p.fill(3, 5, 5, 30, 5, 16, QZ);                                         // second-floor slab
        for (int x = 2; x <= 31; x += 1) { p.set(x, 10, 4, Blocks.STONE_BRICK_WALL); p.set(x, 10, 17, Blocks.STONE_BRICK_WALL); }
        for (int z = 4; z <= 17; z++) { p.set(2, 10, z, Blocks.STONE_BRICK_WALL); p.set(31, 10, z, Blocks.STONE_BRICK_WALL); }
        for (int x = 2; x <= 31; x += 7) { p.pillar(x, 1, 4, 4, QZ); p.pillar(x, 1, 4, 17, QZ); }                    // corner/rhythm pilasters
        p.fill(2, 9, 4, 31, 9, 4, Blocks.STONE_BRICKS); p.fill(2, 9, 17, 31, 9, 17, Blocks.STONE_BRICKS);
        // ---- windows
        int[] wx = {4, 5, 12, 13, 17, 18, 22, 23, 27, 28};
        for (int x : wx) { for (int y = 2; y <= 3; y++) p.set(x, y, 4, Blocks.GLASS_PANE); for (int y = 7; y <= 8; y++) p.set(x, y, 4, Blocks.GLASS_PANE); }
        for (int x : new int[]{8, 9}) for (int y = 7; y <= 8; y++) p.set(x, y, 4, Blocks.GLASS_PANE);
        for (int z : new int[]{7, 8, 12, 13}) { for (int y = 2; y <= 3; y++) { p.set(2, y, z, Blocks.GLASS_PANE); } for (int y = 7; y <= 8; y++) { p.set(2, y, z, Blocks.GLASS_PANE); p.set(31, y, z, Blocks.GLASS_PANE); } }
        for (int x : new int[]{5, 6, 10, 11, 14, 15, 19, 20, 24, 25, 28, 29}) for (int y = 7; y <= 8; y++) p.set(x, y, 17, Blocks.GLASS_PANE);
        for (int x : new int[]{17, 21, 25, 29}) { p.set(x, 3, 17, Blocks.IRON_BARS); p.set(x, 4, 17, Blocks.IRON_BARS); }   // barred slit above each cell
        // ---- entrance: double doors, transom, canopy, lights, signs
        p.air(8, 1, 4); p.air(9, 1, 4); p.air(8, 2, 4); p.air(9, 2, 4);
        p.door(8, 1, 4, Blocks.OAK_DOOR, N, false); p.door(9, 1, 4, Blocks.OAK_DOOR, N, false);
        for (int x : new int[]{8, 9}) p.set(x, 3, 4, Blocks.GLASS_PANE);
        p.fill(5, 4, 1, 12, 4, 3, BLUE);                                           // canopy
        p.fill(5, 3, 1, 5, 1, 1, QZ); p.fill(12, 1, 1, 12, 3, 1, QZ);
        p.soulLantern(7, 3, 3, true); p.soulLantern(10, 3, 3, true);
        p.set(6, 5, 3, Blocks.SEA_LANTERN); p.set(11, 5, 3, Blocks.SEA_LANTERN);
        p.wallSign(8, 5, 3, N, Blocks.OAK_WALL_SIGN, "", "POLICE", "", "");
        p.wallSign(9, 5, 3, N, Blocks.OAK_WALL_SIGN, "", "STATION", "", "");
        p.wallSign(7, 2, 3, N, Blocks.OAK_WALL_SIGN, "", "ENTRANCE", "", "");
        Direction toStreet = N;
        BlockState board = LawBlocks.BOARD.get().defaultBlockState().setValue(LawBlocks.WantedBoardBlock.FACING, toStreet);
        p.set(15, 1, 1, board); p.set(23, 1, 1, board); p.set(1, 1, 2, board);
        for (int x : new int[]{1, 16, 30}) { p.pillar(x, 1, 3, 2, Blocks.COBBLESTONE_WALL); p.set(x, 4, 2, Blocks.COBBLESTONE_WALL); p.lantern(x, 5, 2, false); }
        for (int x : new int[]{34, 46}) { p.pillar(x, 1, 4, 2, Blocks.COBBLESTONE_WALL); p.lantern(x, 5, 2, false); }
        for (int x : new int[]{3, 13, 20, 27}) { p.set(x, 1, 3, Blocks.POTTED_FERN); }
        // ---- lobby (x 3..14, z 5..16)
        for (int x = 3; x <= 14; x++) p.set(x, 5, 5, QZ);
        for (int x : new int[]{6, 11}) for (int z : new int[]{7, 13}) p.set(x, 5, z, Blocks.SEA_LANTERN);
        for (int x = 4; x <= 11; x++) { p.set(x, 1, 9, QZ); p.slab(x, 2, 9, Blocks.QUARTZ_SLAB, false); }
        p.set(12, 1, 9, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, N).setValue(FenceGateBlock.OPEN, false));
        p.set(3, 1, 9, QZ);
        for (int z = 5; z <= 7; z++) p.chair(3, 1, z, Blocks.STONE_BRICK_STAIRS, E);
        p.chair(14, 1, 5, Blocks.STONE_BRICK_STAIRS, WE); p.chair(14, 1, 6, Blocks.STONE_BRICK_STAIRS, WE);
        p.set(3, 2, 8, board.setValue(LawBlocks.WantedBoardBlock.FACING, E));
        p.set(14, 1, 7, Blocks.POTTED_FERN);
        // staff area behind the counter
        p.fill(4, 1, 15, 11, 1, 15, Blocks.SPRUCE_PLANKS); p.fill(4, 2, 15, 11, 2, 15, Blocks.AIR);
        for (int x : new int[]{5, 9}) { p.table(x, 1, 12, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_PRESSURE_PLATE); p.set(x, 2, 12, Blocks.SPRUCE_PRESSURE_PLATE); p.chair(x, 1, 13, Blocks.SPRUCE_STAIRS, N); }
        p.set(4, 1, 16, Blocks.BOOKSHELF); p.set(4, 2, 16, Blocks.BOOKSHELF); p.set(5, 1, 16, Blocks.BOOKSHELF); p.set(5, 2, 16, Blocks.BOOKSHELF);
        p.chest(11, 1, 16, N);
        p.wallSign(6, 3, 5, S, Blocks.OAK_WALL_SIGN, "FRONT DESK", "Fines  Bail", "Reports", "");
        // ---- stairs to the second floor (x = 3, z 11..15)
        for (int i = 0; i < 5; i++) {
            for (int y = 1; y < 1 + i; y++) p.set(3, y, 11 + i, Blocks.STONE_BRICKS);
            p.stair(3, 1 + i, 11 + i, Blocks.STONE_BRICK_STAIRS, N, false);
        }
        p.air(3, 5, 13); p.air(3, 5, 14);
        // ---- wing: wall between lobby and jail, doorway, corridor
        p.fill(15, 1, 5, 15, 4, 16, Blocks.STONE_BRICKS);
        p.air(15, 1, 7); p.air(15, 2, 7); p.door(15, 1, 7, Blocks.OAK_DOOR, E, false);
        p.fill(16, 1, 5, 30, 4, 16, Blocks.AIR);
        p.fill(16, 5, 5, 30, 5, 16, Blocks.STONE_BRICKS);
        for (int x : new int[]{18, 24, 30}) p.set(x, 5, 7, Blocks.SEA_LANTERN);
        for (int x : new int[]{17, 25}) { p.set(x, 1, 5, Blocks.POTTED_FERN); }
        p.table(28, 1, 6, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_PRESSURE_PLATE); p.chair(28, 1, 7, Blocks.SPRUCE_STAIRS, N);
        p.wallSign(22, 3, 5, S, Blocks.OAK_WALL_SIGN, "HOLDING", "CELLS", "", "");
        // bar line + cells
        int[] cx = {17, 21, 25, 29};
        p.fill(16, 1, 10, 30, 4, 10, Blocks.IRON_BARS);
        for (int x : new int[]{19, 23, 27, 31}) p.fill(x, 1, 10, x, 4, 16, Blocks.STONE_BRICKS);
        p.fill(15, 1, 10, 15, 4, 16, Blocks.STONE_BRICKS);
        BlockState low = LawBlocks.CELL_DOOR.get().defaultBlockState().setValue(LawBlocks.CellDoorBlock.FACING, N);
        BlockState up = low.setValue(LawBlocks.CellDoorBlock.HALF, DoubleBlockHalf.UPPER);
        for (int i = 0; i < 4; i++) {
            int c = cx[i];
            p.set(c, 1, 10, low); p.set(c, 2, 10, up);
            p.fill(c - 1, 1, 11, c + 1, 4, 16, Blocks.AIR);
            p.fill(c - 1, 0, 11, c + 1, 0, 16, Blocks.POLISHED_DEEPSLATE);
            p.bed(c - 1, 1, 15, S, DyeColor.WHITE);
            p.set(c + 1, 1, 16, Blocks.CAULDRON);
            p.set(c, 2, 16, LawBlocks.INTERCOM.get().defaultBlockState().setValue(LawBlocks.IntercomBlock.FACING, N));
            p.lantern(c, 4, 13, true);
            p.set(c, 3, 10, Blocks.IRON_BARS); p.set(c, 4, 10, Blocks.IRON_BARS);
            LawData.Cell cell = new LawData.Cell();
            cell.spawn = p.wp(c, 1, 13); cell.doors.add(p.wp(c, 1, 10)); cell.intercom = p.wp(c, 2, 16);
            st.cells.add(cell);
        }
        // ---- second floor: corridor + offices
        p.fill(3, 6, 5, 30, 8, 16, Blocks.AIR);
        p.fill(11, 6, 5, 11, 8, 16, QZ); p.fill(21, 6, 5, 21, 8, 16, QZ);
        p.fill(3, 6, 10, 10, 8, 10, QZ); p.fill(12, 6, 10, 20, 8, 10, QZ); p.fill(22, 6, 10, 30, 8, 10, QZ);
        for (int x : new int[]{6, 16, 26}) { p.air(x, 6, 10); p.air(x, 7, 10); p.door(x, 6, 10, Blocks.OAK_DOOR, N, false); }
        for (int x : new int[]{7, 16, 26}) { p.table(x, 6, 13, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_PRESSURE_PLATE); p.set(x, 7, 13, Blocks.SPRUCE_PRESSURE_PLATE); p.chair(x, 6, 14, Blocks.SPRUCE_STAIRS, N); p.lantern(x, 8, 12, true); }
        for (int x : new int[]{4, 12, 22}) { p.set(x, 6, 16, Blocks.BOOKSHELF); p.set(x, 7, 16, Blocks.BOOKSHELF); }
        for (int x : new int[]{6, 16, 26}) p.lantern(x, 8, 7, true);
        p.fill(3, 6, 5, 30, 6, 5, Blocks.AIR);
        p.set(3, 6, 15, Blocks.AIR);
        p.set(3, 6, 15, Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, N));
        // roof ladder
        for (int y = 6; y <= 9; y++) p.set(30, y, 16, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, N));
        p.air(30, 9, 16);
        for (int y = 6; y <= 9; y++) p.set(30, y, 16, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, N));
        // ---- helipad on the roof (centre 24,11)
        int pcx = 24, pcz = 11;
        for (int x = pcx - 6; x <= pcx + 6; x++) for (int z = pcz - 6; z <= pcz + 6; z++) {
            double d = Math.hypot(x - pcx, z - pcz);
            if (d > 5.6) continue;
            Block b = d > 4.5 ? WHITE : BLUE;
            if (d <= 4.5 && ((Math.abs(x - pcx) == 2 && Math.abs(z - pcz) <= 3) || (z == pcz && Math.abs(x - pcx) <= 2))) b = WHITE;      // the H
            p.set(x, 9, z, b);
        }
        for (int k = 0; k < 8; k++) { double a = k * Math.PI / 4; p.set(pcx + (int) Math.round(Math.cos(a) * 5.0), 9, pcz + (int) Math.round(Math.sin(a) * 5.0), Blocks.SEA_LANTERN); }
        // ---- rear yard fence + gate
        for (int x = 1; x <= 32; x++) p.set(x, 1, 25, Blocks.IRON_BARS);
        for (int z = 18; z <= 25; z++) { p.set(1, 1, z, Blocks.IRON_BARS); p.set(32, 1, z, Blocks.IRON_BARS); }
        for (int x : new int[]{1, 32}) for (int z : new int[]{18, 25}) { p.pillar(x, 1, 3, z, Blocks.STONE_BRICK_WALL); p.lantern(x, 4, z, false); }
        p.set(8, 1, 17, Blocks.AIR); p.set(8, 2, 17, Blocks.AIR); p.door(8, 1, 17, Blocks.OAK_DOOR, S, false);
        p.set(8, 0, 18, Blocks.STONE_BRICKS);
        // ---- parking lot: poles with lamps, bay records
        for (int x : new int[]{37, 45}) for (int z : new int[]{12, 22}) { p.pillar(x, 1, 5, z, Blocks.COBBLESTONE_WALL); p.lantern(x, 6, z, false); }
        int[] bayX = {37, 41, 45};
        for (int row = 0; row < 2; row++) for (int bx : bayX) {
            int bz = row == 0 ? 7 : 17;
            st.bays.add(p.wp(bx, 1, bz));
            Direction face = row == 0 ? N : S;
            st.bayYaw.add(p.wd(face).toYRot());
        }
        st.front = p.wp(8, 1, 2);
        st.desk = p.wp(7, 1, 11);
        st.pad = p.wp(pcx, 10, pcz);
        st.padYaw = p.wd(N).toYRot();
    }

    // ------------------------------------------------------------------ terrain blending
    /** Grades 7 blocks of terrain around the lot from lot level out to natural ground, so there is no pit, island or dirt wall. */
    static void skirt(ServerLevel lv, Plot p, BoundingBox lot, int baseY) {
        int M = 7;
        for (int x = lot.minX() - M; x <= lot.maxX() + M; x++) for (int z = lot.minZ() - M; z <= lot.maxZ() + M; z++) {
            int dx = Math.max(Math.max(lot.minX() - x, x - lot.maxX()), 0), dz = Math.max(Math.max(lot.minZ() - z, z - lot.maxZ()), 0);
            int d = Math.max(dx, dz);
            if (d == 0) continue;
            if (!net.indcomplex.core.ChunkGate.hasChunk(lv, x >> 4, z >> 4)) continue;
            int g = Builder.ground(lv, x, z);
            if (g == Integer.MIN_VALUE || Math.abs(g - baseY) > 12) continue;
            int target = Math.round(baseY + (g - baseY) * Math.min(1f, d / (float) (M)));
            if (target == g) continue;
            BlockState top = lv.getBlockState(new BlockPos(x, g, z));
            if (!Builder.class.getName().isEmpty() && !top.is(BlockTags.DIRT) && !top.is(BlockTags.SAND) && top.getBlock() != Blocks.GRAVEL && top.getBlock() != Blocks.SNOW_BLOCK) top = Blocks.GRASS_BLOCK.defaultBlockState();
            BlockState dirt = Blocks.DIRT.defaultBlockState();
            if (target > g) {
                for (int y = g; y < target; y++) p.ops.add(new Plot.Op(new BlockPos(x, y, z), y == g ? dirt : dirt, null));
                p.ops.add(new Plot.Op(new BlockPos(x, target, z), top, null));
            } else {
                for (int y = target + 1; y <= g + 4; y++) { BlockState s = lv.getBlockState(new BlockPos(x, y, z)); if (!s.isAir()) p.ops.add(new Plot.Op(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), null)); }
                p.ops.add(new Plot.Op(new BlockPos(x, target, z), top, null));
            }
        }
    }
    /** A 3-wide gravel approach from the parking drive toward the town centre until it meets a road block. */
    static void approach(ServerLevel lv, Plot p, BlockPos center, BoundingBox lot) {
        BlockPos s = p.wp(40, 0, -1);
        double dx = center.getX() - s.getX(), dz = center.getZ() - s.getZ(), len = Math.sqrt(dx * dx + dz * dz);
        if (len < 4) return;
        dx /= len; dz /= len;
        double px = -dz, pz = dx;
        for (int k = 0; k < Math.min(90, len); k++) {
            int cx = Mth.floor(s.getX() + 0.5 + dx * k), cz = Mth.floor(s.getZ() + 0.5 + dz * k);
            boolean hitRoad = false;
            for (int w = -1; w <= 1; w++) {
                int x = Mth.floor(cx + px * w + 0.0), z = Mth.floor(cz + pz * w + 0.0);
                if (x >= lot.minX() - 7 && x <= lot.maxX() + 7 && z >= lot.minZ() - 7 && z <= lot.maxZ() + 7 && !(x >= lot.minX() && x <= lot.maxX() && z >= lot.minZ() && z <= lot.maxZ())) { /* inside the skirt: keep going */ }
                if (!net.indcomplex.core.ChunkGate.hasChunk(lv, x >> 4, z >> 4)) return;
                int g = Builder.ground(lv, x, z);
                if (g == Integer.MIN_VALUE) { if (w == 0) return; continue; }
                BlockState gs = lv.getBlockState(new BlockPos(x, g, z));
                if (Law.isRoad(gs) && !gs.is(Blocks.STONE) && !gs.is(Blocks.ANDESITE) && k > 8) hitRoad = true;
                if (x >= lot.minX() && x <= lot.maxX() && z >= lot.minZ() && z <= lot.maxZ()) continue;
                p.ops.add(new Plot.Op(new BlockPos(x, g, z), (w == 0 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState(), null));
                for (int y = g + 1; y <= g + 3; y++) { BlockState a = lv.getBlockState(new BlockPos(x, y, z)); if (!a.isAir() && (a.canBeReplaced() || a.is(BlockTags.LEAVES) || a.is(BlockTags.LOGS))) p.ops.add(new Plot.Op(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), null)); }
            }
            if (hitRoad) return;
        }
    }
}
