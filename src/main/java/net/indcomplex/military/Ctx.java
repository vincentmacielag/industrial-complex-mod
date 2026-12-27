/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.military;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** One site build: a painter, a palette, the registered site record and a list of time-sliced steps. */
final class Ctx {
    final ServerLevel lv; final MilData.Site site; final Canvas c; final Sty s; final String nation;
    final List<Runnable> steps;
    Canvas skirt;
    int[] gate;
    Ctx(ServerLevel lv, MilData.Site site, Canvas c, Sty s) { this(lv, site, c, s, new ArrayList<>()); }
    Ctx(ServerLevel lv, MilData.Site site, Canvas c, Sty s, List<Runnable> steps) { this.steps = steps; this.lv = lv; this.site = site; this.c = c; this.s = s; this.nation = site.nation; }
    void step(Runnable r) { steps.add(() -> { r.run(); c.finish(); }); }
    BlockPos at(int x, int y, int z) { return c.pos(x, y, z); }
    private MilData.Slot slot(int x, int y, int z, String kind, String arg, boolean patrol, float yaw) {
        MilData.Slot sl = new MilData.Slot(); sl.pos = at(x, y, z); sl.kind = kind; sl.arg = arg; sl.patrol = patrol; sl.yaw = yaw; site.slots.add(sl); return sl;
    }
    void soldier(int x, int y, int z, String rank) { slot(x, y, z, "soldier", rank, false, (c.hash(x, y, z) % 4) * 90f); }
    void soldiers(int y, String rank, int... xz) { for (int i = 0; i + 1 < xz.length; i += 2) soldier(xz[i], y, xz[i + 1], rank); }
    void atcController(int x, int y, int z, int facingDeg) {
        float yaw = (facingDeg + (c.rot.ordinal() * 90)) % 360;
        slot(x, y, z, "atc", "atc_controller", false, yaw);
    }
    /** yawLocal: 0 faces local +z (south), 90 = -x(west)... converted by rotation. */
    void vehicle(int x, int y, int z, String type, boolean patrol, int facingDeg) {
        float yaw = (facingDeg + (c.rot.ordinal() * 90)) % 360;
        slot(x, y, z, "vehicle", type, patrol, yaw);
    }
    void alarmLamp(int x, int y, int z) { c.set(x, y, z, B.REDSTONE_LAMP); site.alarmLamps.add(at(x, y, z)); }
    void floodLamp(int x, int y, int z) { c.set(x, y, z, Blocks.REDSTONE_LAMP.defaultBlockState()); site.floodLamps.add(at(x, y, z)); }
    BlockState stripe(int i) { return (i & 1) == 0 ? B.CR : B.CW; }
    /** Barrier arm: open = raised against the post at (x, z); closed = lying across the road from x to x+len-1. */
    void gateArm(int x, int z, int len, int yClosed) { gateArm(x, z, len, yClosed, false); }
    void gateArm(int x, int z, int len, int yClosed, boolean alongZ) {
        for (int i = 0; i < len; i++) { site.gateClosed.add(at(x + (alongZ ? 0 : i), yClosed, z + (alongZ ? i : 0))); }
        for (int y = 2; y <= 2 + 3; y++) site.gateOpen.add(at(x, y, z));
        for (BlockPos p : site.gateOpen) lv.setBlock(p, stripe(p.getY()), 2);
    }
    /** A context painting a sub-rectangle of this one (local origin ox,oz; size sw x sd), sharing the step queue and site. */
    Ctx sub(int ox, int oz, int sw, int sd) {
        BlockPos[] k = {at(ox, 0, oz), at(ox + sw - 1, 0, oz), at(ox, 0, oz + sd - 1), at(ox + sw - 1, 0, oz + sd - 1)};
        int mx = Integer.MAX_VALUE, mz = Integer.MAX_VALUE;
        for (BlockPos p : k) { mx = Math.min(mx, p.getX()); mz = Math.min(mz, p.getZ()); }
        Canvas n = new Canvas(lv, c.clip, mx, c.wy, mz, sw, sd, c.rot, c.seed + 77);
        return new Ctx(lv, site, n, s, steps);
    }
}
