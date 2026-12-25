/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Builds sites one 16x16 column slice per tick (the same deterministic design is replayed per slice with a clipped Canvas). */
public final class Jobs {
    private Jobs() {}

    static final class Job {
        ServerLevel lv; Design d; int wx, wy, wz; Rotation rot; long seed; String nation, name, kind, key;
        BoundingBox foot; List<BoundingBox> slices = new ArrayList<>(); int i; final Design.Rec rec = new Design.Rec();
        int gateWait; boolean gated;
    }
    static final ArrayDeque<Job> Q = new ArrayDeque<>();
    static final List<BoundingBox> claimed = new ArrayList<>();

    public static boolean busy() { return !Q.isEmpty(); }
    public static int queued() { return Q.size(); }

    /** Claim the footprint now (so townlife / military / other lots keep out) and queue the build. */
    public static void queue(ServerLevel lv, Design d, Lots.Lot lot, int sq, String nation, String name, String key) {
        Rotation rot = Lots.rotFor(lot.front());
        boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        int ww = sw ? d.sz() : d.sx(), wd = sw ? d.sx() : d.sz();
        Job j = new Job();
        j.lv = lv; j.d = d; j.rot = rot; j.nation = nation; j.name = name; j.kind = d.kind(); j.key = key;
        j.wx = lot.wx() + (sq - ww) / 2; j.wz = lot.wz() + (sq - wd) / 2; j.wy = lot.baseY();
        j.seed = (long) j.wx * 341873128712L + (long) j.wz * 132897987541L + d.id().hashCode();
        j.foot = new BoundingBox(j.wx, j.wy - 10, j.wz, j.wx + ww - 1, j.wy + 60, j.wz + wd - 1);
        int GM = net.indcomplex.core.Ground.MARGIN;
        for (int cx = (j.wx - GM) >> 4; cx <= (j.wx + ww - 1 + GM) >> 4; cx++) for (int cz = (j.wz - GM) >> 4; cz <= (j.wz + wd - 1 + GM) >> 4; cz++)
            j.slices.add(new BoundingBox(Math.max(cx << 4, j.wx - GM), j.foot.minY(), Math.max(cz << 4, j.wz - GM), Math.min((cx << 4) + 15, j.wx + ww - 1 + GM), j.foot.maxY(), Math.min((cz << 4) + 15, j.wz + wd - 1 + GM)));
        Hooks.reservedAreas.add(j.foot); claimed.add(j.foot);
        HeistData data = HeistData.get(lv.getServer());
        data.keys.add(key);
        data.sites.add(new HeistData.Site(d.kind(), nation, name, new BlockPos(j.wx + ww / 2, j.wy, j.wz + wd / 2), j.foot));
        data.setDirty();
        Q.add(j);
        IndComplex.LOG.info("heists: queued {} '{}' at {},{},{} facing {}", d.id(), name, j.wx, j.wy, j.wz, lot.front());
    }

    public static void tick(MinecraftServer server) {
        Job j = Q.peek();
        if (j == null) return;
        int gm = net.indcomplex.core.Ground.MARGIN + 16;
        if ((!j.gated || j.i % 100 == 0) && !net.indcomplex.core.ChunkGate.ready(j.lv, j.foot.minX() - gm, j.foot.minZ() - gm, j.foot.maxX() + gm, j.foot.maxZ() + gm)
                && !j.gated && ++j.gateWait < 1200) return;
        j.gated = true;
        try {
            if (j.i < j.slices.size()) {
                BoundingBox clip = j.slices.get(j.i++);
                Canvas c = new Canvas(j.lv, clip, j.wx, j.wy, j.wz, j.d.sx(), j.d.sz(), j.rot, j.seed);
                if (c.isEmpty()) c.skirt();
                else {
                    j.d.paint().accept(c, j.rec);
                    c.finish();
                    GuardPosts.currentSite = j.name;
                    Sites.spawnNpcs(j.lv, c);
                    for (Canvas.GuardSpawn g : c.guards) Hooks.spawnGuard.spawn(j.lv, g.pos(), null, g.post());
                    GuardPosts.currentSite = "";
                }
            } else {
                finish(j);
                Q.poll();
            }
        } catch (Exception ex) {
            IndComplex.LOG.error("heists: build of {} failed", j.name, ex);
            Q.poll();
        }
    }

    /** Vault doors and game blocks, after every slice. */
    static void finish(Job j) {
        Canvas f = new Canvas(j.lv, j.foot, j.wx, j.wy, j.wz, j.d.sx(), j.d.sz(), j.rot, j.seed);
        for (Design.Rec.Late l : j.rec.late) {
            if (l.door3()) {
                if (l.f().getAxis() == Direction.Axis.Z) f.clear(l.x() - 1, l.y(), l.z(), l.x() + 1, l.y() + 2, l.z());
                else f.clear(l.x(), l.y(), l.z() - 1, l.x(), l.y() + 2, l.z() + 1);
            }
            f.regBlock(l.x(), l.y(), l.z(), l.id(), l.f());
        }
        f.finish();
        try { net.indcomplex.security.HeistUpgrade.scanBox(j.lv, j.foot); } catch (Exception ex) { IndComplex.LOG.warn("heists: upgrade hook failed", ex); }
        IndComplex.LOG.info("heists: finished {} '{}' ({} late blocks)", j.d.id(), j.name, j.rec.late.size());
    }
}
