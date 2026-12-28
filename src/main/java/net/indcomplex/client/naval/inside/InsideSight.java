/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval.inside;

import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.WarShip;
import net.indcomplex.naval.inside.Inside;
import net.indcomplex.naval.inside.InsideAir;
import net.indcomplex.naval.inside.InsidePlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;

/** Which rooms of a ship can be seen from the camera: its own, then two steps through open doors, openings and ladder wells that are in view. */
public final class InsideSight {
    private InsideSight() {}
    static final int OUTSIDE = -1;
    private static final int STEPS = 2;
    private static final double WINDOWS = 16, FAR = 48;
    private static final double CAMERA_MARGIN = 0.30;

    // Tiny per-frame/per-tick cache so high-frequency callers (ClientLevel.doAnimateTick runs 667x/tick) are O(1)
    private static Object sealedCacheLevel;
    private static long sealedCacheTick = Long.MIN_VALUE;
    private static float sealedCachePt = Float.NaN;
    private static double sealedCacheX = Double.NaN, sealedCacheY = Double.NaN, sealedCacheZ = Double.NaN;
    private static boolean sealedCacheResult;

    /** The main camera is in a room of some ship. */
    public static boolean cameraInside() {
        Minecraft mc = Minecraft.getInstance();
        return mc.gameRenderer != null && cameraInside(mc.gameRenderer.getMainCamera().getPosition());
    }

    /** The given camera position is inside a room, doorway/sill, or hatch/ladder well of some ship (with 0.30m margin). */
    public static boolean cameraInside(Vec3 pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || pos == null || !net.indcomplex.core.Lanes.on(net.indcomplex.naval.inside.InsideSolids.LANE)) return false;
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        for (ShipBase s : mc.level.getEntitiesOfClass(ShipBase.class, new AABB(pos, pos).inflate(140))) {
            Inside in = s.inside();
            if (in == null || s.sinking()) continue;
            InsidePlan p = in.plan();
            if (p == null) continue;
            Vec3 l = local(s, pos, pt);
            if (InsideAir.roomAtMargin(p, l.x, l.y, l.z, CAMERA_MARGIN) >= 0) return true;
        }
        return false;
    }

    /**
     * True when the camera is inside a sealed ship/submarine hull where exterior ocean water must never be drawn:
     * any compartment of a submarine, or any windowless below-waterline compartment of a surface ship.
     */
    public static boolean cameraInSealedHull() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameRenderer == null || !net.indcomplex.core.Lanes.on(net.indcomplex.naval.inside.InsideSolids.LANE)) return false;
        Vec3 pos = mc.gameRenderer.getMainCamera().getPosition();
        long tick = mc.level.getGameTime();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        if (mc.level == sealedCacheLevel && tick == sealedCacheTick && pt == sealedCachePt && pos.x == sealedCacheX && pos.y == sealedCacheY && pos.z == sealedCacheZ) {
            return sealedCacheResult;
        }
        boolean sealed = false;
        for (ShipBase s : mc.level.getEntitiesOfClass(ShipBase.class, new AABB(pos, pos).inflate(140))) {
            Inside in = s.inside();
            if (in == null || s.sinking()) continue;
            InsidePlan p = in.plan();
            if (p == null) continue;
            Vec3 l = local(s, pos, pt);
            int r = InsideAir.roomAtMargin(p, l.x, l.y, l.z, CAMERA_MARGIN);
            if (r < 0) continue;
            if (s instanceof WarShip ws && ws.cls().isSub()) {
                sealed = true;
                break;
            }
            if (!p.windowRoom.contains(r)) {
                InsidePlan.Room rm = p.rooms.get(r);
                if (mc.level.getFluidState(BlockPos.containing(pos)).is(FluidTags.WATER)
                        || mc.level.getFluidState(BlockPos.containing(pos.x, s.getY() + rm.box[1] + 0.5, pos.z)).is(FluidTags.WATER)) {
                    sealed = true;
                    break;
                }
            }
        }
        sealedCacheLevel = mc.level;
        sealedCacheTick = tick;
        sealedCachePt = pt;
        sealedCacheX = pos.x;
        sealedCacheY = pos.y;
        sealedCacheZ = pos.z;
        sealedCacheResult = sealed;
        return sealed;
    }
    /** World to ship frame, where the ship is drawn now. */
    static Vec3 local(ShipBase s, Vec3 w, float pt) {
        double x = w.x - Mth.lerp(pt, s.xo, s.getX()), y = w.y - Mth.lerp(pt, s.yo, s.getY()), z = w.z - Mth.lerp(pt, s.zo, s.getZ()), a = Mth.rotLerp(pt, s.yRotO, s.getYRot()) * Mth.DEG_TO_RAD, c = Math.cos(a), n = Math.sin(a);
        return new Vec3(x * c + z * n, y, -x * n + z * c);
    }

    /** steps[room] = steps from the camera + 1, 0 = not seen. Returns the room of the camera, OUTSIDE = in none. */
    static int look(ShipBase s, InsidePlan p, Vec3 cam, float pt, int[] steps) {
        int here = p.roomAt(cam.x, cam.y, cam.z);
        Frustum f = Minecraft.getInstance().levelRenderer.getFrustum();
        ArrayDeque<Integer> q = new ArrayDeque<>();
        if (here >= 0) { steps[here] = 1; q.add(here); }
        else {
            for (InsidePlan.Door d : p.doors) if (d.b() < 0 && steps[d.a()] == 0 && ajar(s, d) && dist(d.hole(), cam) < FAR && sees(s, f, d.hole(), pt)) { steps[d.a()] = 1; q.add(d.a()); }
            for (int i = 0; i < p.windows.size(); i++) { int r = p.windowRoom.get(i); if (steps[r] == 0 && dist(p.windows.get(i), cam) < WINDOWS) { steps[r] = STEPS + 1; } }
        }
        while (!q.isEmpty()) {
            int r = q.poll();
            if (steps[r] > STEPS) continue;
            for (InsidePlan.Door d : p.doors) {
                int o = d.a() == r ? d.b() : d.b() == r ? d.a() : -1;
                if (o < 0 || steps[o] != 0 || d.type().equals("hatch") || !ajar(s, d) || !sees(s, f, d.hole(), pt)) continue;
                steps[o] = steps[r] + 1; q.add(o);
            }
            for (InsidePlan.Ladder l : p.ladders) {
                int o = l.a() == r ? l.b() : l.b() == r ? l.a() : -1;
                if (o < 0 || o == r || steps[o] != 0) continue;
                float[] w = l.well();
                float[] b = w.length == 4 ? new float[]{w[0], l.y1() - 0.4f, w[1], w[2], l.y1() + 0.1f, w[3]} : new float[]{l.x() - l.w(), l.y0(), Math.min(l.z0(), l.z1()) - 0.3f, l.x() + l.w(), l.y1() + 2, Math.max(l.z0(), l.z1()) + 0.3f};
                if (!sees(s, f, b, pt)) continue;
                steps[o] = steps[r] + 1; q.add(o);
            }
        }
        return here;
    }
    static boolean ajar(ShipBase s, InsidePlan.Door d) { Inside in = s.inside(); return in != null && (d.closes() ? in.swing[d.bit()] > 0.01f || in.open(d) : in.open(d)); }
    static double dist(float[] b, Vec3 c) {
        double x = Math.max(0, Math.max(b[0] - c.x, c.x - b[3])), y = Math.max(0, Math.max(b[1] - c.y, c.y - b[4])), z = Math.max(0, Math.max(b[2] - c.z, c.z - b[5]));
        return Math.sqrt(x * x + y * y + z * z);
    }
    static boolean sees(ShipBase s, Frustum f, float[] b, float pt) {
        double a = Mth.rotLerp(pt, s.yRotO, s.getYRot()) * Mth.DEG_TO_RAD, c = Math.cos(a), n = Math.sin(a), x0 = 1e9, x1 = -1e9, z0 = 1e9, z1 = -1e9;
        for (int k = 0; k < 4; k++) {
            double lx = (k & 1) == 0 ? b[0] : b[3], lz = (k & 2) == 0 ? b[2] : b[5], x = lx * c - lz * n, z = lx * n + lz * c;
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); z0 = Math.min(z0, z); z1 = Math.max(z1, z);
        }
        double sx = Mth.lerp(pt, s.xo, s.getX()), sy = Mth.lerp(pt, s.yo, s.getY()), sz = Mth.lerp(pt, s.zo, s.getZ());
        return f.isVisible(new AABB(sx + x0 - 0.2, sy + b[1] - 0.2, sz + z0 - 0.2, sx + x1 + 0.2, sy + b[4] + 0.2, sz + z1 + 0.2));
    }
}
