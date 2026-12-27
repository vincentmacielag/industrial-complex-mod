/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.power;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * Who has power. No wires: a running generator powers everything within its range, and owned property with paid town power is powered.
 * Generators live in a runtime map (they register when they tick); lights live in a saved set per level (LightData) and are re-checked
 * a few at a time every tick, plus right away when a generator, switch or light changes.
 */
public final class PowerGrid {
    private PowerGrid() {}

    public record GenInfo(BlockPos pos, int range, boolean running, int tier) {}
    private static final Map<ResourceKey<Level>, Map<Long, GenInfo>> GENS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Integer> CURSOR = new HashMap<>();

    public static void reset() { GENS.clear(); CURSOR.clear(); NIGHT.clear(); SWEEP.clear(); TurbinePump.reset(); }

    private static Map<Long, GenInfo> gens(ServerLevel l) { return GENS.computeIfAbsent(l.dimension(), k -> new HashMap<>()); }

    public static void addGen(ServerLevel l, GeneratorBE be) {
        gens(l).put(be.getBlockPos().asLong(), new GenInfo(be.getBlockPos(), be.range(), be.running, be.gen.ordinal()));
        refreshAround(l, be.getBlockPos(), be.range());
        net.indcomplex.turnkey.power.SitePower.seen(l, be);
    }
    public static void removeGen(ServerLevel l, BlockPos pos, int range) {
        gens(l).remove(pos.asLong());
        refreshAround(l, pos, range);
        net.indcomplex.turnkey.power.SitePower.removed(l, pos);
    }
    public static void genChanged(ServerLevel l, GeneratorBE be) {
        gens(l).put(be.getBlockPos().asLong(), new GenInfo(be.getBlockPos(), be.range(), be.running, be.gen.ordinal()));
        refreshAround(l, be.getBlockPos(), be.range());
        net.indcomplex.turnkey.power.SitePower.seen(l, be);
    }
    public static Collection<GenInfo> gensOf(ServerLevel l) { return gens(l).values(); }
    /** A site generator in an unloaded chunk has used up its fuel: it stops counting for its range too. */
    public static void ranOut(ServerLevel l, BlockPos pos) {
        GenInfo g = gens(l).get(pos.asLong());
        if (g == null || !g.running()) return;
        gens(l).put(pos.asLong(), new GenInfo(g.pos(), g.range(), false, g.tier()));
        refreshAround(l, pos, g.range());
    }

    /** The best (longest range) running generator covering pos, or null. */
    public static GenInfo generatorFor(ServerLevel l, BlockPos pos) {
        GenInfo best = null;
        for (GenInfo g : gens(l).values()) {
            if (!g.running()) continue;
            if (g.pos().distSqr(pos) <= (double) g.range() * g.range() && (best == null || g.range() > best.range())) best = g;
        }
        return best;
    }
    /** True when a running generator reaches pos or the property here has town power. */
    public static boolean powered(ServerLevel l, BlockPos pos) {
        if (generatorFor(l, pos) != null) return true;
        if (net.indcomplex.turnkey.power.SitePower.covered(l, pos)) return true;
        return townPowered(l, pos);
    }
    public static boolean townPowered(ServerLevel l, BlockPos pos) {
        if (!TownGrid.on(l, pos)) return false;               // blackout: only generators work
        if (Hooks.protectedArea.is(l, pos)) return true;      // the spawn town pays its own bills
        return TownPower.powered(l, pos);
    }

    // ------------------------------------------------------------------ lights
    /** What this light block should look like right now. */
    public static boolean wants(ServerLevel l, BlockPos pos, BlockState s) {
        if (s.getBlock() instanceof StreetLightBlock) {
            if (s.getValue(StreetLightBlock.PART) != StreetLightBlock.Part.HEAD) return false;
            if (!Hooks.townNight.test(l)) return false;           // on at dusk, off in the morning
            if (s.getValue(StreetLightBlock.OFF)) return false;
            if (generatorFor(l, pos) != null) return true;
            if (net.indcomplex.turnkey.power.SitePower.covered(l, pos)) return true;
            // a town's own lights come on at night with the town grid; your own need power
            return LightData.get(l).isCivic(pos) ? TownGrid.on(l, pos) : townPowered(l, pos);
        }
        if (s.getBlock() instanceof LightBlock lb) {
            if (s.getValue(LightBlock.OFF)) return false;
            if (generatorFor(l, pos) != null) return true;
            if (net.indcomplex.turnkey.power.SitePower.covered(l, pos)) return true;
            return LightData.get(l).isCivic(pos) ? TownGrid.on(l, pos) : townPowered(l, pos);
        }
        return false;
    }

    public static void evalLight(ServerLevel l, BlockPos pos) {
        if (!net.indcomplex.core.ChunkGate.around(l, pos)) return;
        BlockState s = l.getBlockState(pos);
        if (!(s.getBlock() instanceof LightBlock) && !(s.getBlock() instanceof StreetLightBlock)) { LightData.get(l).remove(pos); return; }
        boolean on = wants(l, pos, s);
        if (s.getValue(LightBlock.LIT) != on) l.setBlock(pos, s.setValue(LightBlock.LIT, on), 3);
        if (s.getBlock() instanceof StreetLightBlock) {   // the whole pole glows, so the ground under it is at level 15
            for (BlockPos q = pos.below(); ; q = q.below()) {
                BlockState b = l.getBlockState(q);
                if (!(b.getBlock() instanceof StreetLightBlock)) break;
                if (b.getValue(LightBlock.LIT) != on) l.setBlock(q, b.setValue(LightBlock.LIT, on), 3);
            }
        }
    }

    /** Re-check every light within r of pos now (generator turned on/off, switch, new owner...). */
    public static void refreshAround(ServerLevel l, BlockPos pos, int r) {
        LightData d = LightData.get(l);
        double r2 = (double) r * r + 4;
        for (long k : d.snapshot()) {
            BlockPos p = BlockPos.of(k);
            if (p.distSqr(pos) <= r2) evalLight(l, p);
        }
    }

    private static final Map<ResourceKey<Level>, Boolean> NIGHT = new HashMap<>();
    private static final Map<ResourceKey<Level>, Integer> SWEEP = new HashMap<>();
    private static int seenVersion = 0;
    public static long perfNanos, perfTicks, perfLights, perfMax;

    /** Every server tick: 6 lights per level, or 40 right after dusk / dawn / a blackout change (a sweep over every light in loaded chunks). */
    public static void tick(MinecraftServer server) {
        long t0 = System.nanoTime();
        boolean ver = seenVersion != TownGrid.version;
        seenVersion = TownGrid.version;
        for (ServerLevel l : server.getAllLevels()) {
            LightData d = LightData.peek(l);
            if (d == null || d.size() == 0) continue;
            boolean night = Hooks.townNight.test(l);
            Boolean was = NIGHT.put(l.dimension(), night);
            if ((was != null && was != night) || ver) SWEEP.put(l.dimension(), d.size());
            long[] a = d.snapshot();
            int c = CURSOR.getOrDefault(l.dimension(), 0);
            int left = SWEEP.getOrDefault(l.dimension(), 0);
            // unloaded chunks cost next to nothing: look at many entries, switch at most 40 real lamps per tick
            int look = Math.min(a.length, left > 0 ? 600 : 30), real = left > 0 ? 40 : 6, n = 0;
            for (int did = 0; n < look && did < real; n++) { BlockPos q = BlockPos.of(a[(c + n) % a.length]); if (net.indcomplex.core.ChunkGate.around(l, q)) { evalLight(l, q); did++; } }
            if (left > 0) SWEEP.put(l.dimension(), Math.max(0, left - n));
            perfLights += n;
            CURSOR.put(l.dimension(), (c + n) % Math.max(1, a.length));
        }
        long dt = System.nanoTime() - t0; perfNanos += dt; perfTicks++; if (dt > perfMax) perfMax = dt;
    }

    /** How many lights within r of pos are lit right now (generator screen: "powering N"). */
    public static int countLights(ServerLevel l, BlockPos pos, int r) {
        int n = 0; double r2 = (double) r * r;
        for (long k : LightData.get(l).snapshot()) {
            BlockPos p = BlockPos.of(k);
            if (p.distSqr(pos) > r2 || !net.indcomplex.core.ChunkGate.has(l, p)) continue;
            BlockState st = l.getBlockState(p);
            if ((st.getBlock() instanceof LightBlock || st.getBlock() instanceof StreetLightBlock) && st.getValue(LightBlock.LIT)) n++;
        }
        return n;
    }

    public static float machineBonus(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel l)) return 1f;
        return powered(l, pos) ? 1.10f : 1f;
    }
}
