/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

public final class DockBuilder {
    private DockBuilder() {}
    static final int F = 2 | 16;
    static final int RANGE = 230;

    static final class Job {
        final DockDef d; DockPlan plan; long[] keys; int colI, keyI; int cx, cy, cz; boolean clearInit; boolean turbo; int stage; long started; long nanos, maxNanos; int ticks;
        Job(DockDef d, boolean turbo) { this.d = d; this.turbo = turbo; }
    }
    static final Map<String, Job> JOBS = new HashMap<>();

    static boolean mapWorld(ServerLevel ow) { return net.indcomplex.map.NationMap.mapMode; }

    /** Every tick of the server: start jobs for nearby unbuilt docks (once a second), advance the running ones. */
    static void tick(ServerLevel ow, DockData data) {
        if (!mapWorld(ow)) return;
        if (ow.getGameTime() % 20 == 3 && !ow.players().isEmpty()) {
            for (DockDef d : DockDef.list()) {
                if (d.dynamic) continue;
                DockData.State st = data.st(d.id);
                if (st.built || st.skipped || JOBS.containsKey(d.id) || JOBS.size() >= 1) continue;
                BlockPos c = d.center(64);
                for (ServerPlayer p : ow.players()) {
                    double dx = p.getX() - c.getX(), dz = p.getZ() - c.getZ();
                    if (dx * dx + dz * dz < (double) RANGE * RANGE) { start(ow, data, d, false); break; }
                }
            }
        }
        for (var it = JOBS.values().iterator(); it.hasNext(); ) {
            Job j = it.next();
            long t0 = System.nanoTime();
            try { if (step(ow, data, j)) it.remove(); }
            catch (ChunkGate.OutOfTime e) { /* try again next tick */ }
            catch (Exception e) { IndComplex.LOG.error("drydock build failed: " + j.d.id, e); giveUp(ow, data, j.d, "the site could not be built"); it.remove(); }
            long dt = System.nanoTime() - t0; j.nanos += dt; j.ticks++; if (dt > j.maxNanos) j.maxNanos = dt;
        }
    }

    static boolean start(ServerLevel ow, DockData data, DockDef d, boolean turbo) {
        if (turbo) DockBlend.force(d.id);   // r7-blend: grade the land round the dock into the terrain (DockBlend.java)
        if (JOBS.containsKey(d.id)) return false;
        DockData.State st = data.st(d.id);
        String why = conflict(ow, d);
        if (why != null) { IndComplex.LOG.warn("drydock {} skipped: {}", d.id, why); giveUp(ow, data, d, "that land is already taken"); return false; }
        JOBS.put(d.id, new Job(d, turbo));
        IndComplex.LOG.info("drydock {}: build started", d.id);
        return true;
    }

    /** This world gets no such dock: off the For Sale list and the map at once, and whoever walked up to it is told in one line. */
    static void giveUp(ServerLevel ow, DockData data, DockDef d, String why) {
        data.st(d.id).skipped = true; data.setDirty();
        net.indcomplex.economy.OrderPay.docksChanged();
        tellNear(ow, d, "[Shipyard] The " + d.name + " can't be built: " + why + ". It is no longer for sale.");
        net.indcomplex.property.PropertyNet.yardGone(ow, d.id);
    }

    private static void tellNear(ServerLevel ow, DockDef d, String line) {
        BlockPos c = d.center(64);
        for (ServerPlayer p : ow.players()) {
            double dx = p.getX() - c.getX(), dz = p.getZ() - c.getZ();
            if (dx * dx + dz * dz < 600.0 * 600.0) p.sendSystemMessage(net.minecraft.network.chat.Component.literal(line));
        }
    }

    /** Never build over land somebody owns or that another module reserved. */
    static String conflict(ServerLevel ow, DockDef d) {
        PropertyData pd = PropertyData.get(ow.getServer().overworld());
        int[] b = d.bounds();
        for (int x = b[0]; x <= b[2]; x += 8) for (int z = b[1]; z <= b[3]; z += 8) {
            Claim c = pd.claimAt(x, z);
            if (c != null && !(c.kind == Claim.Kind.EXT && c.key.equals(d.id))) return "claimed land at " + x + "," + z;
        }
        try { if (Hooks.planned(d.box(0, 255))) return "reserved area"; } catch (Exception ignored) {}
        return null;
    }

    private static boolean step(ServerLevel ow, DockData data, Job j) {
        DockDef d = j.d; int[] bb = d.bounds();
        if (j.plan == null) {
            if (!ChunkGate.ready(ow, bb[0] - 2, bb[1] - 2, bb[2] + 2, bb[3] + 2)) return false;
            // before the first block: the same look as for a map site. A build the server stopped half way is not looked at again.
            DockData.State st = data.st(d.id);
            if (!st.checked) {
                for (int[] c : d.clear)
                    for (BlockPos q : BlockPos.betweenClosed(c[0], c[1], c[2], c[3], c[4], c[5]))
                        if (net.indcomplex.world.Natural.rock(ow.getBlockState(q))) ow.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
                String at = net.indcomplex.factions.MapSites.standing(ow, bb[0], bb[1], bb[2], bb[3], deckY(ow) - 1);
                if (at != null) {
                    IndComplex.LOG.warn("drydock {} skipped: {} stands on its land, nothing changed (ship orders go to the other docks)", d.id, at);
                    giveUp(ow, data, d, "something already stands on its land");
                    return true;
                }
                net.indcomplex.world.Fresh.clear(ow, bb[0], bb[1], bb[2], bb[3]);
                st.checked = true; data.setDirty();
            }
            j.plan = new DockPlan(d, ow); j.plan.generate(ow); j.keys = j.plan.sortedKeys(); j.started = ow.getGameTime();
            IndComplex.LOG.info("drydock {}: plan ready ({} columns, {} detail blocks)", d.id, j.plan.cols.size(), j.keys.length);
            return false;
        }
        if (ow.getGameTime() % 10 == 0 && !ChunkGate.ready(ow, bb[0] - 2, bb[1] - 2, bb[2] + 2, bb[3] + 2)) return false;
        DockPlan p = j.plan;
        int budget = j.turbo ? 40000 : 6000, skips = 0;
        final long dl = System.nanoTime() + (j.turbo ? 25_000_000L : 3_000_000L);   // time cap per tick: the build never costs more than ~3 ms of a normal tick
        if (j.stage == 0) {
            while (j.colI < p.cols.size() && budget > 0 && System.nanoTime() < dl) {
                int[] c = p.cols.get(j.colI);
                if (!ChunkGate.hasBlock(ow, c[0], c[1])) return false;
                BlockState s = p.pal.get(c[4]);
                BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
                for (int y = c[2]; y <= c[3]; y++) { mp.set(c[0], y, c[1]); if (ow.getBlockState(mp) != s) { ow.setBlock(mp, s, F); budget--; } else skips++; }
                budget--; j.colI++;
            }
            if (j.colI >= p.cols.size()) { j.stage = 1; j.cx = p.clears.get(0)[0]; j.cz = p.clears.get(0)[1]; j.cy = p.clears.get(0)[4]; }
        }
        if (j.stage == 1 && budget > 0) {
            int[] c = p.clears.get(0);
            int guard = 0;
            while (budget > 0 && guard++ < 60000 && ((guard & 63) != 0 || System.nanoTime() < dl)) {
                if (!ChunkGate.hasBlock(ow, j.cx, j.cz)) return false;
                BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos(j.cx, j.cy, j.cz);
                if (!ow.getBlockState(mp).isAir()) { ow.setBlock(mp, Blocks.AIR.defaultBlockState(), F); budget--; } else if (++skips % 24 == 0) budget--;
                if (++j.cy > c[5]) { j.cy = c[4]; if (++j.cz > c[3]) { j.cz = c[1]; if (++j.cx > c[2]) { j.stage = 2; break; } } }
            }
        }
        if (j.stage == 2 && budget > 0) {
            while (j.keyI < j.keys.length && budget > 0 && System.nanoTime() < dl) {
                long k = j.keys[j.keyI];
                int x = DockPlan.kx(k), z = DockPlan.kz(k);
                if (!ChunkGate.hasBlock(ow, x, z)) return false;
                BlockPos pos = new BlockPos(x, DockPlan.ky(k), z);
                BlockState s = p.blocks.get(k);
                if (ow.getBlockState(pos) != s) { ow.setBlock(pos, s, F); budget--; } else skips++;
                j.keyI++;
            }
            if (j.keyI >= j.keys.length) j.stage = 3;
        }
        if (j.stage == 3) {
            DockData.State st = data.st(d.id);
            st.built = true; st.board = p.boardPos.asLong(); data.setDirty();
            net.indcomplex.world.SafeSwap.done(ow, "lot030dock:" + d.id, 1);   // built with today's hall: DockSwap must not queue it after a restart
            register(ow, d);
            spawnStaff(ow, d, p);
            for (var l : p.labels) net.indcomplex.world.Sites.label(ow, l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
            tellNear(ow, d, "[Shipyard] " + d.name + " is ready.");
            IndComplex.LOG.info("drydock {}: built in {} ticks; build tick avg {} ms max {} ms over {} ticks", d.id, ow.getGameTime() - j.started, String.format("%.2f", j.nanos / 1e6 / Math.max(1, j.ticks)), String.format("%.2f", j.maxNanos / 1e6), j.ticks);
            return true;
        }
        return false;
    }

    /** foreman and clerks stand on the template marks (kept in place, invulnerable, tagged so a rebuild does not double them) */
    static void spawnStaff(ServerLevel ow, DockDef d, DockPlan p) {
        String tag = "indc_dockstaff_" + d.id;
        for (var m : p.staff) {
            boolean fore = m.kind().equals("foreman"), clerk = m.kind().equals("clerk");
            if (!fore && !clerk) continue;
            BlockPos pos = m.pos();
            if (!ChunkGate.has(ow, pos)) continue;
            boolean have = false;
            for (var e : ow.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(pos).inflate(0.8), e -> e.getTags().contains(tag))) have = true;
            if (have) continue;
            var e = net.indcomplex.core.Hooks.spawnNpc.spawn(ow, pos, "bayside_shipyard", fore ? "foreman" : "clerk");
            if (!(e instanceof net.minecraft.world.entity.Mob mm)) continue;
            mm.addTag(tag); mm.setNoAi(true); mm.setPersistenceRequired(); mm.setInvulnerable(true);
            try { net.indcomplex.people.People.look(mm, d.nation, fore ? "worker" : "clerk"); } catch (Throwable ignored) {}
            mm.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, m.facing().toYRot(), 0);
        }
    }

    static int deckY(ServerLevel ow) { return ChunkGate.sea(ow) + 2; }

    /** Registers (or refreshes) the FOR SALE lot of a built dock. Safe to call again: the owner is kept. */
    static void register(ServerLevel ow, DockDef d) {
        DockData data = DockData.get(ow); DockData.State st = data.st(d.id);
        int deck = deckY(ow), hw = d.hw;
        int[] bb = d.bounds();
        PropertyExt.register(ow, d.id, new BlockPos(bb[0], deck - DockDef.DEPTH - 2, bb[1]), new BlockPos(bb[2], deck + 40, bb[3]), "drydock", d.price, d.nation);
        PropertyData pd = PropertyData.get(ow.getServer().overworld());
        for (Claim c : pd.exts) if (c.key.equals(d.id) && !c.signPlaced && !c.presetSign) {
            c.signPos = d.at(-6, -(hw + 6), deck + 1).asLong(); c.presetSign = true; pd.setDirty();
        }
        if (!st.registered) { st.registered = true; data.setDirty(); }
    }

    public static Claim claimOf(ServerLevel ow, DockDef d) {
        PropertyData pd = PropertyData.get(ow.getServer().overworld());
        for (Claim c : pd.exts) if (c.key.equals(d.id)) return c;
        return null;
    }
}
