/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;

import java.util.List;

/** /indc check combroad: a drive round a house to a road, a refusal where there is no way, and the tidy pass. Cleans up after itself. */
final class CombRoadCheck {
    private CombRoadCheck() {}

    static void init() {
        Checks.add("heldroads", r -> {
            // data only: every site with roads on the map has one that may be built, and no line runs through a capital or base that is not its own
            var map = net.indcomplex.map.NationMap.get();
            java.util.Set<String> held = new java.util.HashSet<>();
            try (var in = CombRoadCheck.class.getResourceAsStream("/data/indcomplex/nations_map/held_roads.json")) {
                held.addAll(com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("held").keySet());
            } catch (Exception ex) { r.check("held_roads.json is read", false); }
            r.check("only road_7 stays held " + held, held.equals(java.util.Set.of("road_7")));
            java.util.Map<String, Boolean> open = new java.util.HashMap<>();
            for (var line : map.roads) for (String end : List.of(line.a(), line.b())) open.merge(end, !held.contains(line.id()), Boolean::logicalOr);
            var none = map.sites.stream().filter(s -> open.containsKey(s.id()) && !open.get(s.id())).map(s -> s.id()).toList();
            r.check("no site with map roads is left without an open one " + none, none.isEmpty());
            java.util.List<String> through = new java.util.ArrayList<>();
            for (var line : map.roads) for (var s : map.sites) {
                if (!(s.kind().equals("capital") || s.kind().equals("base")) || s.id().equals(line.a()) || s.id().equals(line.b())) continue;
                for (int i = 0; i + 1 < line.pts().length; i++) {
                    int[] a = line.pts()[i], b = line.pts()[i + 1];
                    int n = Math.max(1, Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])) / 8);
                    for (int k = 0; k <= n; k++) {
                        int x = a[0] + (b[0] - a[0]) * k / n, z = a[1] + (b[1] - a[1]) * k / n;
                        if (Math.abs(x - s.x()) < s.w() / 2 - 8 && Math.abs(z - s.z()) < s.d() / 2 - 8 && !through.contains(line.id() + " " + s.id())) through.add(line.id() + " " + s.id());
                    }
                }
            }
            r.check("no road line runs through another road's capital or base " + through, through.isEmpty());
            ServerLevel lv = r.server.overworld();
            int x0 = 4200, z0 = 4000, y = 100;
            for (int cx = (x0 - 16) >> 4; cx <= (x0 + 32) >> 4; cx++) for (int cz = (z0 - 16) >> 4; cz <= (z0 + 16) >> 4; cz++) lv.getChunk(cx, cz);
            var ballast = net.indcomplex.rail.RailBlocks.BALLAST.get();
            for (int x = x0 - 2; x <= x0 + 12; x++) for (int z = z0 - 3; z <= z0 + 3; z++) lv.setBlock(new BlockPos(x, y + 40, z), ballast.defaultBlockState(), 2);
            java.util.List<int[]> tiles = new java.util.ArrayList<>();
            for (int x = x0; x <= x0 + 10; x++) tiles.add(new int[]{x, z0});
            int n = CombRoad.paveTiles(lv, tiles);
            r.check("ballast under the road is paved, three wide (" + n + ")", n == 39 && !lv.getBlockState(new BlockPos(x0 + 5, y + 40, z0 + 1)).is(ballast));
            r.check("ballast beside the road stays", lv.getBlockState(new BlockPos(x0 + 5, y + 40, z0 + 2)).is(ballast));
            for (int x = x0 - 2; x <= x0 + 12; x++) for (int z = z0 - 3; z <= z0 + 3; z++) lv.setBlock(new BlockPos(x, y + 40, z), Blocks.AIR.defaultBlockState(), 2);
            r.done();
        });
        Checks.add("combroad", r -> {
            ServerLevel lv = r.server.overworld();
            int x0 = 4000, z0 = 4000, y = 100;
            for (int cx = (x0 - 32) >> 4; cx <= (x0 + 96) >> 4; cx++) for (int cz = (z0 - 32) >> 4; cz <= (z0 + 96) >> 4; cz++) { lv.getChunk(cx, cz); lv.setChunkForced(cx, cz, true); }
            // a flat floating stage: grass, a house in the way, a road line along x = x0 + 60
            for (int x = x0 - 6; x <= x0 + 70; x++) for (int z = z0 - 6; z <= z0 + 46; z++) { lv.setBlock(new BlockPos(x, y - 1, z), Blocks.STONE.defaultBlockState(), 2); lv.setBlock(new BlockPos(x, y, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2); }
            for (int z = z0 - 6; z <= z0 + 46; z++) for (int a = -2; a <= 2; a++) lv.setBlock(new BlockPos(x0 + 60 + a, y, z), Blocks.GRAVEL.defaultBlockState(), 2);
            for (int x = x0 + 24; x <= x0 + 32; x++) for (int z = z0 + 8; z <= z0 + 32; z++) lv.setBlock(new BlockPos(x, y + 4, z), Blocks.BRICKS.defaultBlockState(), 2);
            BlockPos chest = new BlockPos(x0 + 40, y + 1, z0 + 2);
            lv.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
            List<List<int[]>> roads = List.of(List.of(new int[]{x0 + 60, z0 - 6}, new int[]{x0 + 60, z0 + 46}));
            var s = new CombRoad.Search(lv, x0, z0 + 20, null, roads, List.of());
            while (!s.step(System.nanoTime() + CombRoad.BUDGET_NS)) { }
            r.check("a way to the road is found", s.result != null);
            if (s.result != null) {
                var l = new CombRoad.Lay(lv, CombRoad.dense(s.result), false, roads);
                while (!l.step(System.nanoTime() + CombRoad.BUDGET_NS)) { }
                r.check("the drive is laid: " + l.fail + ", " + l.changed + " blocks", l.fail == null && l.changed > 100);
                boolean house = true, road = true;
                for (int x = x0 + 24; x <= x0 + 32; x++) for (int z = z0 + 8; z <= z0 + 32; z++) house &= lv.getBlockState(new BlockPos(x, y + 4, z)).is(Blocks.BRICKS) && lv.getBlockState(new BlockPos(x, y, z)).is(Blocks.GRASS_BLOCK);
                for (int[] p : CombRoad.dense(s.result)) road &= !lv.getBlockState(new BlockPos(p[0], y, p[1])).is(Blocks.GRASS_BLOCK) && lv.getBlockState(new BlockPos(p[0], y + 1, p[1])).getCollisionShape(lv, new BlockPos(p[0], y + 1, p[1])).isEmpty();
                r.check("the house is not touched", house);
                r.check("the whole line is road, nothing on it", road);
                r.check("the chest is still there", lv.getBlockState(chest).is(Blocks.CHEST));
            }
            var blocked = new CombRoad.Lay(lv, CombRoad.dense(List.of(new int[]{x0 + 10, z0 + 20}, new int[]{x0 + 50, z0 + 20})), false, roads);
            while (!blocked.step(System.nanoTime() + CombRoad.BUDGET_NS)) { }
            r.check("a line through the house is refused whole", blocked.fail != null && blocked.changed == 0);
            var was = net.indcomplex.core.Hooks.claimed;
            net.indcomplex.core.Hooks.claimed = box -> box.maxX() >= x0 + 12 && box.minX() <= x0 + 14;
            var claimed = new CombRoad.Lay(lv, CombRoad.dense(List.of(new int[]{x0, z0 + 40}, new int[]{x0 + 30, z0 + 40})), false, roads);
            while (!claimed.step(System.nanoTime() + CombRoad.BUDGET_NS)) { }
            net.indcomplex.core.Hooks.claimed = was;
            r.check("a line across claimed land is refused whole", claimed.fail != null && claimed.changed == 0);
            // tidy: a hanging vine, grass over nothing, a lamp on nothing
            BlockPos vine = new BlockPos(x0 + 3, y + 6, z0 + 3), tuft = new BlockPos(x0 + 5, y + 3, z0 + 3), kept = new BlockPos(x0 + 7, y + 1, z0 + 3);
            lv.setBlock(vine, Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH, true), 2);
            lv.setBlock(tuft, Blocks.SHORT_GRASS.defaultBlockState(), 2);
            lv.setBlock(kept, Blocks.SHORT_GRASS.defaultBlockState(), 2);
            CombRoad.tidy(lv, x0 >> 4, z0 >> 4, false, roads);
            r.check("the hanging vine is gone", lv.getBlockState(vine).isAir());
            r.check("the floating tuft is gone", lv.getBlockState(tuft).isAir());
            r.check("grass on the ground stays", lv.getBlockState(kept).is(Blocks.SHORT_GRASS));
            lv.setBlock(chest, Blocks.AIR.defaultBlockState(), 2);
            for (int x = x0 - 8; x <= x0 + 72; x++) for (int z = z0 - 8; z <= z0 + 48; z++) for (int yy = y - 1; yy <= y + 8; yy++) if (!lv.getBlockState(new BlockPos(x, yy, z)).isAir()) lv.setBlock(new BlockPos(x, yy, z), Blocks.AIR.defaultBlockState(), 2);
            for (int cx = (x0 - 32) >> 4; cx <= (x0 + 96) >> 4; cx++) for (int cz = (z0 - 32) >> 4; cz <= (z0 + 96) >> 4; cz++) lv.setChunkForced(cx, cz, false);
            r.done();
        });
    }
}
