/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.install;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.Plans;
import net.indcomplex.machine.MachineType;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Rooms {
    private Rooms() {}

    private static final Map<String, List<Spot>> CACHE = new ConcurrentHashMap<>();

    /** All spots of a building; a spot that found no room keeps u &lt; 0 and is never offered. Loads and reads no chunk. */
    public static List<Spot> spots(ServerLevel lv, String piece, int tier, int style) {
        List<Spot> own = Spots.of(piece, style);
        if (own.stream().noneMatch(Spot::auto)) return own;
        return CACHE.computeIfAbsent(piece + "|" + tier + "|" + style, k -> resolve(lv, Catalogue.piece(piece), tier, style, own));
    }

    private static List<Spot> resolve(ServerLevel lv, Catalogue.Piece p, int tier, int style, List<Spot> own) {
        Plans.Plan plan = p == null ? null : Plans.piece(lv, p, tier, style, 0, 0, 0, 0);
        BlockPos o = p == null ? null : Plans.world(p, tier, style, 0, 0, 0, 0, 0, 0, 0);
        if (plan == null || o == null) return own;
        Map<BlockPos, BlockState> cells = new HashMap<>();
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        Map<Long, Integer> top = new HashMap<>();
        for (var e : plan.blocks.entrySet()) {
            if (e.getValue().isAir() || e.getValue().is(Blocks.LIGHT)) continue;
            BlockPos q = e.getKey().subtract(o);
            cells.put(q, e.getValue());
            x0 = Math.min(x0, q.getX()); x1 = Math.max(x1, q.getX()); z0 = Math.min(z0, q.getZ()); z1 = Math.max(z1, q.getZ());
            top.merge(column(q.getX(), q.getZ()), q.getY(), Math::max);
        }
        List<Spot> out = new ArrayList<>(own);
        for (int i = 0; i < out.size(); i++) if (out.get(i).auto()) {
            Spot found = find(out.get(i), out, cells, top, x0, z0, x1, z1);
            if (found != null) out.set(i, found);
        }
        return List.copyOf(out);
    }

    private static long column(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    /** Roofed, floor under all of it, one block of room all round, no door within two, two blocks from the other spots. */
    private static Spot find(Spot t, List<Spot> all, Map<BlockPos, BlockState> cells, Map<Long, Integer> top, int x0, int z0, int x1, int z1) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        boolean roofed = t.item().endsWith(":satellite_assembly_station");   // 043: under the roof with all of it, not only its corner; the older machines keep the places they have in built houses
        for (int v = z0 + 2; v <= z1 - t.d() - 1; v++)
            at:
            for (int u = x0 + 2; u <= x1 - t.w() - 1; u++) {
                if (top.getOrDefault(column(u, v), 0) <= t.h()) continue;
                for (Spot s : all)
                    if (!s.auto() && u - 2 <= s.u() + s.w() - 1 && u + t.w() + 1 >= s.u() && v - 2 <= s.v() + s.d() - 1 && v + t.d() + 1 >= s.v()) continue at;
                for (int x = u; x < u + t.w(); x++) for (int z = v; z < v + t.d(); z++) {
                    if (roofed && top.getOrDefault(column(x, z), 0) <= t.h()) continue at;
                    if (!cells.containsKey(q.set(x, t.y() - 1, z))) continue at;
                    for (int y = t.y(); y < t.y() + t.h(); y++) if (cells.containsKey(q.set(x, y, z))) continue at;
                }
                for (int x = u - 2; x < u + t.w() + 2; x++) for (int z = v - 2; z < v + t.d() + 2; z++) {
                    BlockState b = cells.get(q.set(x, 1, z));
                    if (b == null) continue;
                    if (x >= u - 1 && x <= u + t.w() && z >= v - 1 && z <= v + t.d()) continue at;
                    if (BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath().contains("door")) continue at;
                }
                return new Spot(t.id(), t.item(), u, t.y(), v, t.w(), t.d(), t.h(), t.facing(), t.needed(), t.set(), t.any());
            }
        return null;
    }

    /** The machine size of an item, or null when it is a single block. */
    static MachineType type(String item) {
        String path = item.substring(item.indexOf(':') + 1);
        for (MachineType m : MachineType.values()) if (m.id.equals(path)) return m;
        return null;
    }
}
