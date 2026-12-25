/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.*;

/**
 * {@link MapSites#standing} in slices, for a site too big to read in one tick: the same test, column by column. With all=true it reads every
 * column and counts everything that stands there (for the op check), else it ends at the first block. Reads only; the chunks should be loaded.
 */
public final class SiteScan {
    private final ServerLevel ow;
    private final int x0, z0, x1, z1, floor;
    /** read again at every slice: the for-sale boards go up as soon as the chunks are there, also in the middle of a look */
    private final java.util.function.Supplier<Set<Long>> ourBoards;
    private Set<Long> boards;
    private final boolean all, rocks;
    private final List<int[]> ours;
    private int x, z;
    private boolean done;
    private BlockPos first;
    private String firstName;
    /** block id to {count, lowest x, y, z, highest x, y, z} */
    private final Map<String, int[]> found = new TreeMap<>();
    private final List<String> entities = new ArrayList<>();

    public SiteScan(ServerLevel ow, int x0, int z0, int x1, int z1, int y, java.util.function.Supplier<Set<Long>> ourBoards, boolean all, boolean rocks) {
        this.ow = ow; this.x0 = x0; this.z0 = z0; this.x1 = x1; this.z1 = z1; this.ourBoards = ourBoards; this.all = all; this.rocks = rocks;
        this.floor = Math.max(ow.getMinBuildHeight(), y - 4);
        this.x = x0; this.z = z0;
        this.done = !NationMap.mapMode;
        this.ours = done ? List.of() : SiteCheck.ours(ow, x0, z0, x1, z1);
    }

    /** Reads columns until the deadline (System.nanoTime), at least one. True when there is nothing left to read. */
    public boolean step(long deadline) {
        boards = ourBoards.get();
        while (!done) {
            column(x, z);
            if (first != null && !all) done = true;
            else if (++z > z1) { z = z0; if (++x > x1) done = true; }
            if (System.nanoTime() >= deadline) break;
        }
        return done;
    }

    private void column(int cx, int cz) {
        ow.getChunk(cx >> 4, cz >> 4);
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < 64; i++) {
            BlockPos p = net.indcomplex.aviation.AirCheck.foreign(ow, cx, cz, floor, (s, at) -> seen.contains(at.asLong())
                    || SiteCheck.ROAD.contains(SiteCheck.path(s)) && SiteCheck.near(ours, cx, cz) || boards.contains(at.asLong()) && SiteCheck.path(s).contains("sign")
                    || rocks && s.is(Blocks.MOSSY_COBBLESTONE) && (ow.getChunk(cx >> 4, cz >> 4).getInhabitedTime() < 1200 || wild(at)));   // nobody has been here: it is the world's own rock
            if (p == null) return;
            var state = ow.getBlockState(p);
            if (first == null) { first = p; firstName = SiteCheck.path(state).replace('_', ' '); }
            if (!all) return;
            seen.add(p.asLong());
            int[] f = found.computeIfAbsent(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),
                    k -> new int[]{0, p.getX(), p.getY(), p.getZ(), p.getX(), p.getY(), p.getZ()});
            f[0]++;
            for (int k = 0; k < 3; k++) {
                int v = k == 0 ? p.getX() : k == 1 ? p.getY() : p.getZ();
                f[1 + k] = Math.min(f[1 + k], v); f[4 + k] = Math.max(f[4 + k], v);
            }
            BlockEntity be = state.hasBlockEntity() ? ow.getBlockEntity(p) : null;
            if (be != null && entities.size() < 40) {
                int items = 0;
                if (be instanceof Container c && !(be instanceof net.minecraft.world.RandomizableContainer r && r.getLootTable() != null))
                    for (int k = 0; k < c.getContainerSize(); k++) items += c.getItem(k).getCount();
                entities.add(BuiltInRegistries.BLOCK.getKey(state.getBlock()) + " at " + p.getX() + " " + p.getY() + " " + p.getZ() + " items=" + items);
            }
        }
    }

    /** Nothing but air, land and rock within two blocks. */
    private boolean wild(BlockPos p) {
        for (BlockPos n : BlockPos.betweenClosed(p.offset(-2, -2, -2), p.offset(2, 2, 2))) {
            var s = ow.getBlockState(n);
            if (!s.isAir() && !net.indcomplex.world.Natural.natural(s) && !net.indcomplex.world.Natural.rock(s)) return false;
        }
        return true;
    }

    public boolean clear() { return done && first == null; }
    /** "oak planks at x y z" for the first block found; null when none. */
    public String at() { return first == null ? null : firstName + " at " + first.getX() + " " + first.getY() + " " + first.getZ(); }

    /** Everything found (all=true): one line per block kind with its box, then the block entities. */
    public List<String> tally() {
        List<String> out = new ArrayList<>();
        found.forEach((id, f) -> out.add(id + " x" + f[0] + " in " + f[1] + " " + f[2] + " " + f[3] + " .. " + f[4] + " " + f[5] + " " + f[6]));
        out.addAll(entities);
        return out;
    }
}
