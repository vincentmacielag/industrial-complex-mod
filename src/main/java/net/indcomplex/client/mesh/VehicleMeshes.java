/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.mesh;

import net.indcomplex.client.model.RenderCtx;

/** Road vehicles from tools/mesh/cars.py and trucks.py: parts NAME_paint, NAME_body, NAME_head, NAME_tail, NAME_glass and shared wheels. */
public final class VehicleMeshes {
    private VehicleMeshes() {}

    /** Beyond this many blocks a vehicle is drawn in its far version. */
    private static final float FAR = 26;

    /** The mesh file of a vehicle, or null: draw the boxes. */
    public static Mesh cars() { return MeshDraw.pick("cars"); }
    public static Mesh trucks() { return MeshDraw.pick("trucks"); }

    public static boolean far(RenderCtx r) { return MeshDraw.far(r, FAR); }

    private record Names(String paint, String body, String head, String tail, String glass) {}
    private static final java.util.Map<String, Names> NAMES = new java.util.HashMap<>();   // no new texts every frame
    private static Names names(String n) {
        Names p = NAMES.get(n);
        if (p == null) NAMES.put(n, p = new Names(n + "_paint", n + "_body", n + "_head", n + "_tail", n + "_glass"));
        return p;
    }

    /** Body, paint and lamps in col. night = head and tail lamps lit, brake = tail lamps bright. */
    public static void body(RenderCtx r, Mesh m, String n, int col, boolean night, boolean brake) {
        boolean far = far(r);
        Names p = names(n);
        MeshDraw.part(r, m, far, p.paint, col, false);
        MeshDraw.part(r, m, far, p.body);
        MeshDraw.part(r, m, far, p.head, night ? 0xFFFFFFE8 : 0xFFDDE4EA, night);
        MeshDraw.part(r, m, far, p.tail, brake ? 0xFFFF2A20 : night ? 0xFFC01810 : 0xFF8A1712, brake || night);
    }

    /** Windows last, so what sits inside shows through them. */
    public static void glass(RenderCtx r, Mesh m, String n) { MeshDraw.part(r, m, far(r), names(n).glass); }

    /** Motorcycles, race car, jet ski, coaster car, karts and the submarine (tools/mesh/rides.py), or null: draw the boxes. */
    public static Mesh rides() { return MeshDraw.pick("rides"); }

    /** A wheel part of `m` in its own size at (x, y, z); out = +1 on the left (x+) side. */
    public static void turning(RenderCtx r, Mesh m, boolean far, String part, float x, float y, float z, float spin, float steer, int out) {
        r.push().translate(x, y, z);
        if (steer != 0) r.rotate(1, steer, 0, 0, 0);
        if (out < 0) r.rotate(1, 180, 0, 0, 0);
        r.rotate(0, spin * out, 0, 0, 0);
        MeshDraw.part(r, m, far, part);
        r.pop();
    }

    /** One wheel that spins and steers; rad / base = its size, out = +1 on the left (x+) side, dual = twin tyres. False: no mesh. */
    public static boolean wheel(RenderCtx r, String kind, float base, float x, float y, float z, float rad, float spin, float steer, int out, boolean dual) {
        Mesh m = cars();
        if (m == null) return false;
        r.push().translate(x, y, z);
        if (steer != 0) r.rotate(1, steer, 0, 0, 0);
        if (out < 0) r.rotate(1, 180, 0, 0, 0);
        r.rotate(0, spin * out, 0, 0, 0);
        r.scale(rad / base);
        boolean far = far(r);
        MeshDraw.part(r, m, far, kind);
        if (dual) MeshDraw.moved(r, m, true, kind, -7.6f, 0, 0);
        r.pop();
        return true;
    }
}
