/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.aviation.AirCheck;
import net.indcomplex.map.MapState;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Looks at a map site's land before it is built the first time: the builders do not look, and would flatten whatever stands there. */
final class SiteCheck {
    private SiteCheck() {}
    /** what our roads, district streets and their lamps are made of: left out of the check, but only beside a built road or on district ground */
    static final Set<String> ROAD = Set.of("dirt_path", "gravel", "stone", "cobblestone", "cobblestone_slab", "mossy_cobblestone", "stone_bricks", "stone_brick_slab", "stone_brick_wall",
            "spruce_planks", "spruce_slab", "spruce_fence", "stripped_spruce_log", "lantern", "street_light", "gray_concrete", "light_gray_concrete", "white_concrete", "black_concrete",
            "yellow_concrete", "polished_andesite", "smooth_stone", "polished_blackstone_wall", "asphalt", "sidewalk");
    /** blocks to each side of a road's line, and round a district's ground */
    private static final int BESIDE = 8;

    /** The first block on {x0, z0, x1, z1} (ground level y) that neither the world generator nor a road or district of ours put there; null when the land is free. */
    static BlockPos blocked(ServerLevel ow, int x0, int z0, int x1, int z1, int y) {
        return blocked(ow, x0, z0, x1, z1, y, java.util.Set.of());
    }

    static BlockPos blocked(ServerLevel ow, int x0, int z0, int x1, int z1, int y, java.util.Set<Long> boards) {
        return blocked(ow, x0, z0, x1, z1, y, boards, (s, p) -> false);
    }

    static BlockPos blocked(ServerLevel ow, int x0, int z0, int x1, int z1, int y, java.util.Set<Long> boards,
                            java.util.function.BiPredicate<BlockState, BlockPos> also) {
        List<int[]> ours = ours(ow, x0, z0, x1, z1);
        int floor = Math.max(ow.getMinBuildHeight(), y - 4);
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            ow.getChunk(cx, cz);   // an unloaded column reads as empty
            for (int x = Math.max(x0, cx << 4); x <= Math.min(x1, (cx << 4) + 15); x++) for (int z = Math.max(z0, cz << 4); z <= Math.min(z1, (cz << 4) + 15); z++) {
                int px = x, pz = z;
                BlockPos bad = AirCheck.foreign(ow, x, z, floor, (s, p) -> ROAD.contains(path(s)) && near(ours, px, pz) || boards.contains(p.asLong()) && path(s).contains("sign") || also.test(s, p));
                if (bad != null) return bad;
            }
        }
        return null;
    }

    static String path(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(); }

    /** Segments {ax, az, bx, bz} of built roads and district rectangles {x0, z0, x1, z1, 0} that come near the rectangle. */
    static List<int[]> ours(ServerLevel ow, int x0, int z0, int x1, int z1) {
        List<int[]> out = new ArrayList<>();
        MapState st = MapState.get(ow);
        for (NationMap.Line r : NationMap.get().roads) {
            if (!st.built.contains(r.id())) continue;
            List<int[]> poly = MapSites.polyFor(ow, r);
            if (poly == null) continue;
            for (int i = 1; i < poly.size(); i++) {
                int[] a = poly.get(i - 1), b = poly.get(i);
                if (Math.min(a[0], b[0]) - BESIDE <= x1 && Math.max(a[0], b[0]) + BESIDE >= x0 && Math.min(a[1], b[1]) - BESIDE <= z1 && Math.max(a[1], b[1]) + BESIDE >= z0)
                    out.add(new int[]{a[0], a[1], b[0], b[1]});
            }
        }
        try (var in = SiteCheck.class.getResourceAsStream("/data/indcomplex/plot_districts.json")) {
            for (JsonElement el : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray()) {
                JsonObject d = el.getAsJsonObject();
                List<JsonElement> rects = new ArrayList<>();
                rects.add(d.get("area"));
                for (String k : new String[]{"conns", "old_conns"}) if (d.has(k)) d.getAsJsonArray(k).forEach(rects::add);
                for (JsonElement e : rects) {
                    JsonArray a = e.getAsJsonArray();
                    int[] q = {a.get(0).getAsInt() - BESIDE, a.get(1).getAsInt() - BESIDE, a.get(2).getAsInt() + BESIDE, a.get(3).getAsInt() + BESIDE, 0};
                    if (q[0] <= x1 && q[2] >= x0 && q[1] <= z1 && q[3] >= z0) out.add(q);
                }
            }
        } catch (Exception ex) { IndComplex.LOG.error("map sites: district list not read", ex); }
        return out;
    }

    static boolean near(List<int[]> ours, int x, int z) {
        for (int[] s : ours) {
            if (s.length == 5) { if (x >= s[0] && x <= s[2] && z >= s[1] && z <= s[3]) return true; continue; }
            double dx = s[2] - s[0], dz = s[3] - s[1], len = dx * dx + dz * dz;
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - s[0]) * dx + (z - s[1]) * dz) / len));
            double ex = x - s[0] - t * dx, ez = z - s[1] - t * dz;
            if (ex * ex + ez * ez <= BESIDE * BESIDE) return true;
        }
        return false;
    }
}
