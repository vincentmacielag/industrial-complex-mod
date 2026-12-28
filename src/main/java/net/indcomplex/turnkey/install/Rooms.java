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
        // Always resolve required ("needed") spots before optional ones so optional machines never starve core slots
        for (boolean wantNeeded : new boolean[]{true, false}) {
            for (int i = 0; i < out.size(); i++) {
                Spot s = out.get(i);
                if (s.auto() && s.needed() == wantNeeded) {
                    Spot found = findAny(s, out, cells, top, x0, z0, x1, z1);
                    if (found != null) out.set(i, found);
                }
            }
        }
        return List.copyOf(out);
    }

    private static long column(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    /**
     * Tries the default generous layout first (keeping existing buildings deterministic), then 90-degree rotation,
     * then tighter wall/spot clearance so compact shops, labs and full plant packages always find clean floor space.
     */
    private static Spot findAny(Spot t, List<Spot> all, Map<BlockPos, BlockState> cells, Map<Long, Integer> top, int x0, int z0, int x1, int z1) {
        Spot s = find(t, all, cells, top, x0, z0, x1, z1, t.w(), t.d(), t.facing(), 2, 1);
        if (s != null) return s;
        if (t.w() != t.d()) {
            s = find(t, all, cells, top, x0, z0, x1, z1, t.d(), t.w(), rot90(t.facing()), 2, 1);
            if (s != null) return s;
        }
        s = find(t, all, cells, top, x0, z0, x1, z1, t.w(), t.d(), t.facing(), 1, 0);
        if (s != null) return s;
        if (t.w() != t.d()) {
            s = find(t, all, cells, top, x0, z0, x1, z1, t.d(), t.w(), rot90(t.facing()), 1, 0);
            if (s != null) return s;
        }
        return null;
    }

    private static String rot90(String f) {
        return switch (f) { case "south" -> "east"; case "east" -> "north"; case "north" -> "west"; default -> "south"; };
    }

    /** Roofed, floor under all of it, clear of walls/doors and other spots. */
    private static Spot find(Spot t, List<Spot> all, Map<BlockPos, BlockState> cells, Map<Long, Integer> top,
                             int x0, int z0, int x1, int z1, int w, int d, String facing, int spotPad, int wallPad) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        boolean roofed = t.item().endsWith(":satellite_assembly_station");
        int pad = Math.max(1, wallPad);
        for (int v = z0 + pad; v <= z1 - d - pad + 1; v++)
            at:
            for (int u = x0 + pad; u <= x1 - w - pad + 1; u++) {
                if (top.getOrDefault(column(u, v), 0) < t.y() + t.h()) continue;
                for (Spot s : all)
                    if (!s.auto() && s.y() == t.y() && u - spotPad <= s.u() + s.w() - 1 && u + w + spotPad - 1 >= s.u()
                            && v - spotPad <= s.v() + s.d() - 1 && v + d + spotPad - 1 >= s.v()) continue at;
                for (int x = u; x < u + w; x++) for (int z = v; z < v + d; z++) {
                    if (roofed && top.getOrDefault(column(x, z), 0) < t.y() + t.h()) continue at;
                    BlockState floor = cells.get(q.set(x, t.y() - 1, z));
                    if (floor == null || !floor.isFaceSturdy(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO, net.minecraft.core.Direction.UP)) continue at;
                    for (int y = t.y(); y < t.y() + t.h(); y++) if (cells.containsKey(q.set(x, y, z))) continue at;
                }
                int doorPad = wallPad > 0 ? 2 : 1;
                for (int x = u - doorPad; x < u + w + doorPad; x++) for (int z = v - doorPad; z < v + d + doorPad; z++) {
                    BlockState b = cells.get(q.set(x, t.y(), z));
                    if (b == null) continue;
                    if (wallPad > 0 && x >= u - wallPad && x <= u + w - 1 + wallPad && z >= v - wallPad && z <= v + d - 1 + wallPad) continue at;
                    if (BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath().contains("door")) continue at;
                }
                return new Spot(t.id(), t.item(), u, t.y(), v, w, d, t.h(), facing, t.needed(), t.set(), t.any());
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
