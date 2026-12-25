/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.vehicles;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;

/** Shared drawing of the aircraft meshes (tools/mesh/aircraft.py): far version, control surfaces, wheels, crew, stores, blades. */
public final class AirMesh {
    private AirMesh() {}
    private static final Quaternionf Q = new Quaternionf();   // render thread only
    private static final int WHITE = 0xFFFFFFFF;

    public static Mesh get(String name) { return MeshDraw.pick(name); }
    private static Mesh bits() { return MeshDraw.pick("air_bits"); }

    /** Large aircraft keep the near version longer: the change should not be seen. */
    public static boolean far(Entity e, double radius) {
        if (Minecraft.getInstance() == null) return false;   // headless pictures
        double d = 26 + radius * 2;
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(e.getX(), e.getY(), e.getZ()) > d * d;
    }

    public static void part(RenderCtx r, Mesh m, boolean far, String name) { MeshDraw.part(r, m, far, name); }
    public static void part(RenderCtx r, Mesh m, boolean far, String name, int colour, boolean glow) { MeshDraw.part(r, m, far, name, colour, glow); }

    /** Part turned by deg about the line through (px, py, pz) along (ax, ay, az). */
    public static void turn(RenderCtx r, Mesh m, boolean far, String name, float deg, float px, float py, float pz, float ax, float ay, float az) {
        float k = Mth.invSqrt(ax * ax + ay * ay + az * az);
        r.push().translate(px, py, pz);
        r.pose.mulPose(Q.rotationAxis(deg * Mth.DEG_TO_RAD, ax * k, ay * k, az * k));
        r.translate(-px, -py, -pz);
        MeshDraw.part(r, m, far, name);
        r.pop();
    }

    /** Flap, aileron or elevator: the hinge runs from (x0, y0, z0) to (x1, y1, z1) on the left side, s = -1 draws the right one. + = trailing edge up. */
    public static void surface(RenderCtx r, Mesh m, boolean far, String left, String right, int s, float deg, float x0, float y0, float z0, float x1, float y1, float z1) {
        turn(r, m, far, s > 0 ? left : right, deg, x0 * s, y0, z0, x1 - x0, s * (y1 - y0), s * (z1 - z0));
    }

    public static void wheel(RenderCtx r, boolean far, float x, float y, float z, float rad, float spin) {
        Mesh b = bits();
        if (b == null) { Mdl.wheel(r, x, y, z, rad, rad * 0.65f, spin, 0, x < 0 ? -1 : 1, 0xFFB0B4BA); return; }
        r.push().translate(x, y, z).rotate(0, spin, 0, 0, 0).scale(rad / 4f);
        MeshDraw.part(r, b, far, "wheel");
        r.pop();
    }

    /** Seated crew member; y = cushion top. False when there is no mesh. */
    public static boolean crew(RenderCtx r, float x, float y, float z) {
        Mesh b = bits();
        if (b == null) return false;
        r.push().translate(x, y, z);
        MeshDraw.part(r, b, MeshDraw.far(r, 32), "crew");
        r.pop();
        return true;
    }

    static boolean store(RenderCtx r, String name) {
        Mesh b = bits();
        if (b == null) return false;
        MeshDraw.part(r, b, MeshDraw.far(r, 32), name);
        return true;
    }

    /** The faction's shield on both sides: foot of the shield at (x, y, z), scale 1 = 5.6 px tall. */
    public static void badge(RenderCtx r, float x, float y, float z, float scale, int colour) {
        Mesh b = bits();
        if (b == null) return;
        for (int s = -1; s <= 1; s += 2) {
            r.push().translate(x * s, y, z);
            if (s < 0) r.rotate(1, 180, 0, 0, 0);
            r.scale(scale);
            MeshDraw.part(r, b, false, "badge_back");
            MeshDraw.part(r, b, false, "badge", colour, false);
            r.pop();
        }
    }

    /** Main rotor from the parts "hub" and "blade" (one blade along +x from the mast); a shot-up rotor keeps the old stubs. */
    public static void rotor(RenderCtx r, Mesh m, boolean far, float rot, float spool, float y, float z, int blades, float len, float chord, boolean reverse) {
        if (Mdl.cur != null && Mdl.cur.hasDmg(net.indcomplex.vehicles2.V2.ROTOR)) { Mdl.rotor(r, rot, spool, y, z, blades, len, chord, 0, reverse); return; }
        r.push().translate(0, y, z).rotate(1, reverse ? rot : -rot, 0, 0, 0);
        MeshDraw.part(r, m, far, "hub");
        for (int i = 0; i < blades; i++) {
            r.push().rotate(1, i * 360f / blades, 0, 0, 0);
            MeshDraw.part(r, m, far, "blade");
            r.pop();
        }
        r.pop();
    }

    /** The see-through disc of a fast rotor: drawn after everything else. */
    static void disc(RenderCtx r, float spool, float y, float z, float len) {
        if (spool <= 0.5f) return;
        r.sprite("glass").tint(((int) (Math.min(1, (spool - 0.5f) * 2f) * 64) << 24) | 0x20242C).cylinder(1, 0, y - 0.4f, z, len, 0.3f, 28);
        r.noTint();
    }

    public static void tail(RenderCtx r, Mesh m, boolean far, float rot, float x, float y, float z, float len) {
        if (Mdl.cur != null && Mdl.cur.hasDmg(net.indcomplex.vehicles2.V2.TAIL)) { Mdl.tailRotor(r, rot, x, y, z, len); return; }
        r.push().translate(x, y, z).rotate(0, rot * 2.6f, 0, 0, 0);
        MeshDraw.part(r, m, far, "tailrotor");
        r.pop();
    }

    /** Afterburner or dry flame behind a nozzle at (x, y, z) with radius rad. */
    static void flame(RenderCtx r, float x, float y, float z, float rad, float power, boolean ab, float time) {
        if (power <= 0.1f) return;
        float L = ab ? rad * 6.4f + (float) Math.sin(time * 1.9f + x) * rad : rad + power * rad * 1.3f;
        r.glow(true);
        Mdl.cone(r, Mdl.FLAME, ab ? 0xFFFF8828 : 0xFFFFB060, 2, x, y, z - L / 2, 0.2f, rad, L, 12);
        Mdl.cone(r, Mdl.FLAME, 0xFFFFF0B0, 2, x, y, z - L * 0.3f, 0.15f, rad * 0.58f, L * 0.6f, 8);
        if (ab) for (int i = 0; i < 3; i++) {   // shock diamonds
            float q = z - L * (0.2f + i * 0.2f), w = rad * (0.5f - i * 0.11f);
            Mdl.cone(r, Mdl.PAINT, 0xFFFFF8E0, 2, x, y, q - 0.8f, 0.05f, w, 1.6f, 8);
            Mdl.cone(r, Mdl.PAINT, 0xFFFFF8E0, 2, x, y, q + 0.8f, w, 0.05f, 1.6f, 8);
        }
        r.glow(false).noTint();
    }
    static int burn(float power) { return power > 0.05f ? Mdl.mix(0xFFB04818, 0xFFFFC070, Math.min(1, power)) : 0xFF2A2420; }

    /** Small position lights (red left, green right) and a white strobe on the back; lit while the engine runs. */
    public static void nav(RenderCtx r, VehicleBase v, float time, float x, float y, float z, float sy, float sz) {
        boolean on = v.flag(VehicleBase.F_ENGINE), strobe = on && ((int) time % 24) < 3;
        Mdl.lamp(r, on ? 0xFFFF2020 : 0xFF7A2020, x - 0.5f, y - 0.45f, z - 1, x + 0.5f, y + 0.45f, z + 1);
        Mdl.lamp(r, on ? 0xFF20FF50 : 0xFF207A38, -x - 0.5f, y - 0.45f, z - 1, -x + 0.5f, y + 0.45f, z + 1);
        Mdl.lamp(r, strobe ? 0xFFFFFFFF : 0xFF8A8A8A, -0.45f, sy, sz - 0.8f, 0.45f, sy + 0.7f, sz + 0.8f);
    }

    /** Formation strips: soft green light while the engine runs, plain paint else. */
    static void strips(RenderCtx r, Mesh m, boolean far, VehicleBase v) {
        boolean on = v.flag(VehicleBase.F_ENGINE);
        MeshDraw.part(r, m, far, "form", on ? 0xFFC8F080 : 0xFFA8B498, on);
    }
}
