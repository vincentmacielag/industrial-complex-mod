/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.oil;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.PumpjackBlockEntity;

/**
 * Real-size conventional pumpjack on a 3 x 9 m skid (48 x 144 px, front/wellhead at z = 144): A-frame Sampson post, walking beam with a
 * horse head over the wellhead, gearbox with two cranks and counterweights, pitman arms, polished rod, stuffing box and wellhead valves.
 * The beam angle is solved from the crank angle (pitman length fixed), so the linkage really closes.
 */
public final class PumpjackModel implements MachineModel {
    static final float PX = 72, PY = 80;            // beam pivot (z, y)
    static final float R = 52;                      // horse head radius
    static final float CZ = 33, CY = 24, RC = 10.8f, L = 57;   // crank centre, crank radius, pitman length
    static final float LR = 36;                     // beam rear arm
    static final float WZ = PX + R;                 // wellhead z

    @Override public net.minecraft.sounds.SoundEvent loopSound() { return Oil.PUMPJACK_LOOP.get(); }
    @Override public int effect() { return 2; }

    /** Beam angle (degrees, + = horse head down) for a crank angle (radians). */
    static float solve(float phi) {
        float pz = CZ + RC * (float) Math.cos(phi), py = CY + RC * (float) Math.sin(phi);
        float lo = -35, hi = 35;
        for (int i = 0; i < 22; i++) {
            float m = (lo + hi) / 2, a = (float) Math.toRadians(m);
            float bz = PX - LR * (float) Math.cos(a), by = PY + LR * (float) Math.sin(a);
            float d = (float) Math.hypot(bz - pz, by - py) - L;
            if (d > 0) hi = m; else lo = m;
        }
        return (lo + hi) / 2;
    }

    @Override
    public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
        if (!(be0 instanceof PumpjackBlockEntity be)) return;
        float st = be.stroke(pt);
        float phi = (float) (st * Math.PI * 2);
        float alpha = solve(phi);                      // degrees
        float ar = (float) Math.toRadians(alpha);
        Mesh m = MeshDraw.pick("oil");
        if (m != null) { mesh(r, m, be, phi, alpha, ar); return; }
        // ------------------------------------------------------------ pad + skid
        r.sprite("concrete").box(0, 0, 0, 48, 2, 144, 0b111110);
        r.sprite("rust").box(0, 2, 0, 48, 2.2f, 1, 0b111110);
        r.sprite("paint_dark").box(10, 2, 6, 15, 7, 112).box(33, 2, 6, 38, 7, 112);
        for (int z : new int[]{8, 30, 50, 72, 94, 110}) r.sprite("paint_dark").box(10, 3, z, 38, 6, z + 3);
        r.sprite("steel_bare").box(9.4f, 7, 6, 15.6f, 7.8f, 112).box(32.4f, 7, 6, 38.6f, 7.8f, 112);
        // ------------------------------------------------------------ gearbox, motor, belt guard
        r.sprite("paint_green").box(16, 7, 24, 32, 26, 44);
        r.sprite("paint_dark").box(15, 7, 23, 33, 9, 45).box(15, 24, 23, 33, 26, 45);
        r.sprite("vent_grille").box(18, 12, 44, 30, 20, 44.3f);
        r.sprite("chrome").cylinder(0, 24, CY, CZ, 2.2f, 44, 10);                  // crank shaft
        r.sprite("paint_navy").cylinder(0, 24, 14, 11, 6.5f, 16, 14);              // motor
        r.sprite("paint_navy").box(18, 7, 6, 30, 9, 17);
        r.sprite("steel_bare").cylinder(0, 24, 14, 20, 1.5f, 24, 8);
        r.sprite("vent_grille").cylinder(0, 24, 14, 3.5f, 6.8f, 2, 14);
        float sheave = st * 360 * 7;                                                // motor sheave spokes
        r.sprite("steel_bare").cylinder(0, 33.5f, 14, 20, 4.6f, 2, 14);
        r.push().rotate(0, -sheave, 0, 14, 20).sprite("paint_dark").box(33, 13.4f, 15.6f, 34.4f, 14.6f, 24.4f).box(33, 9.6f, 19.4f, 34.4f, 18.4f, 20.6f).pop();
        r.sprite("paint_dark").box(30, 9, 18, 36, 22, 36);                          // belt guard
        r.sprite("grating").box(36, 10, 19, 36.4f, 21, 35);
        r.sprite("paint_red").box(20, 26, 36, 28, 33, 40).sprite("control_panel").box(21, 27, 40, 27, 32, 40.2f);   // control box
        // ------------------------------------------------------------ Sampson post (two A-frames) and bearing saddle
        for (int s = 0; s < 2; s++) {
            float x0 = s == 0 ? 13 : 30;
            float legLen = (float) Math.hypot(26, PY - 6), tilt = (float) Math.toDegrees(Math.atan2(26, PY - 6));
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                float cz = PX + sgn * 13, cy = 6 + (PY - 6) / 2;
                r.push().rotate(0, -sgn * tilt, 0, cy, cz).sprite("paint_blue").box(x0, cy - legLen / 2, cz - 2.6f, x0 + 5, cy + legLen / 2, cz + 2.6f).pop();
            }
            r.sprite("paint_dark").box(x0 - 0.5f, 2, PX - 31, x0 + 5.5f, 7, PX - 22).box(x0 - 0.5f, 2, PX + 22, x0 + 5.5f, 7, PX + 31);
        }
        r.sprite("paint_blue").box(13, 32, PX - 11, 35, 35, PX + 11);                                // cross braces
        r.sprite("paint_blue").box(13, 52, PX - 6.5f, 35, 55, PX + 6.5f);
        r.sprite("paint_dark").box(12, PY - 6, PX - 7, 36, PY - 2, PX + 7).box(18, PY - 5, PX - 5, 30, PY + 7, PX + 5);
        r.sprite("chrome").cylinder(0, 24, PY, PX, 3.4f, 24, 12);
        // ------------------------------------------------------------ walking beam + horse head + equalizer (rotate about the pivot)
        r.push().rotate(0, alpha, 0, PY, PX);
        r.sprite("paint_yellow").box(21, PY - 5, PX - LR, 27, PY + 5, PX + R * 0.55f);
        r.sprite("paint_yellow").box(19.8f, PY + 4.2f, PX - LR, 28.2f, PY + 5.6f, PX + R * 0.55f).box(19.8f, PY - 5.6f, PX - LR, 28.2f, PY - 4.2f, PX + R * 0.55f);
        for (float a = -26; a < 25; a += 4.6f) {                                                      // horse head fan
            float rad = (float) Math.toRadians(a), mid = 33;
            float cz = PX + (float) Math.cos(rad) * mid, cy = PY + (float) Math.sin(rad) * mid;
            r.push().rotate(0, -a, 0, cy, cz);
            r.sprite("paint_yellow").box(21, cy - 5.2f, cz - 19, 27, cy + 5.2f, cz + 19);
            r.sprite("paint_dark").box(19.4f, cy - 5.2f, cz + 15, 28.6f, cy + 5.2f, cz + 19.6f);       // outer rim (the cable groove)
            r.pop();
        }
        r.sprite("paint_dark").box(8, PY - 2.5f, PX - LR - 1.5f, 40, PY + 2.5f, PX - LR + 1.5f);       // equalizer bar
        r.pop();
        // ------------------------------------------------------------ cranks, counterweights, pitman arms
        float pz = CZ + RC * (float) Math.cos(phi), py = CY + RC * (float) Math.sin(phi);
        float bz = PX - LR * (float) Math.cos(ar), by = PY + LR * (float) Math.sin(ar);
        float pl = (float) Math.hypot(bz - pz, by - py), pang = (float) Math.toDegrees(Math.atan2(bz - pz, by - py));
        for (int s = 0; s < 2; s++) {
            float x0 = s == 0 ? 5 : 38, x1 = x0 + 5;
            r.push().rotate(0, -(float) Math.toDegrees(phi), 0, CY, CZ);
            r.sprite("paint_dark").box(x0, CY - 3.2f, CZ - 21, x1, CY + 3.2f, CZ + RC + 2);                  // crank arm + weight carrier
            r.sprite("cast_iron").box(x0 - 0.8f, CY - 9, CZ - 24, x1 + 0.8f, CY + 9, CZ - 12);                // counterweight
            r.sprite("paint_red").box(x0 - 0.8f, CY - 9, CZ - 24.6f, x1 + 0.8f, CY + 9, CZ - 24);
            r.pop();
            float pxm = s == 0 ? 3.6f : 43.4f;
            r.sprite("chrome").cylinder(0, s == 0 ? 9 : 41, py, pz, 1.9f, 14, 8);                            // crank pin
            r.push().rotate(0, pang, 0, (py + by) / 2, (pz + bz) / 2);
            float cy2 = (py + by) / 2, cz2 = (pz + bz) / 2;
            r.sprite("steel_bare").box(s == 0 ? 6.4f : 38.6f, cy2 - pl / 2 - 1, cz2 - 1.8f, s == 0 ? 9.6f : 41.6f, cy2 + pl / 2 + 1, cz2 + 1.8f);
            r.pop();
        }
        // ------------------------------------------------------------ wellhead, polished rod, bridle
        float rodY = 46 - R * ar;                                                // clamp height (head down = rod down)
        r.sprite("paint_dark").box(14, 2, WZ - 10, 34, 3, WZ + 10);
        r.sprite("steel_bare").cylinder(1, 24, 9, WZ, 5, 14, 12);                // casing
        r.sprite("paint_red").cylinder(1, 24, 3.4f, WZ, 7, 2.4f, 12).cylinder(1, 24, 17, WZ, 6.2f, 2.4f, 12);
        r.sprite("pipe_red").box(10, 11, WZ - 2, 38, 15, WZ + 2);               // tee + flow line out both sides
        r.sprite("paint_red").cylinder(0, 10, 13, WZ, 3.6f, 3, 10).cylinder(0, 38, 13, WZ, 3.6f, 3, 10);
        r.sprite("red_button").cylinder(1, 10, 17, WZ, 3.2f, 1, 8);
        r.sprite("steel_bare").cylinder(1, 24, 22, WZ, 3.6f, 8, 10);              // stuffing box
        r.sprite("chrome").cylinder(1, 24, (rodY + 21) / 2, WZ, 1.2f, rodY - 21, 8);   // polished rod
        r.sprite("paint_dark").box(16, rodY, WZ - 2, 32, rodY + 3, WZ + 2);     // carrier bar
        r.sprite("chrome").box(19, rodY + 3, WZ - 0.5f, 20, PY, WZ + 0.5f).box(28, rodY + 3, WZ - 0.5f, 29, PY, WZ + 0.5f);   // bridle cables
        // safety rail around the wellhead
        r.sprite("paint_yellow").box(8, 3, WZ + 12, 40, 4, WZ + 13).box(8, 8, WZ + 12, 40, 9, WZ + 13);
        for (int x : new int[]{8, 24, 40}) r.sprite("paint_yellow").box(x - 0.5f, 3, WZ + 12, x + 0.5f, 10, WZ + 13);
    }

    /** the same linkage from tools/mesh/oil.py */
    private static void mesh(RenderCtx r, Mesh m, PumpjackBlockEntity be, float phi, float alpha, float ar) {
        boolean far = MeshDraw.far(be.getBlockPos());
        MeshDraw.part(r, m, far, "pj");
        r.push().rotate(0, alpha, 0, PY, PX);
        MeshDraw.part(r, m, far, "pj_beam");
        r.pop();
        r.push().rotate(0, -(float) Math.toDegrees(phi), 0, CY, CZ);
        MeshDraw.part(r, m, far, "pj_crank");
        r.pop();
        float pz = CZ + RC * (float) Math.cos(phi), py = CY + RC * (float) Math.sin(phi);
        float bz = PX - LR * (float) Math.cos(ar), by = PY + LR * (float) Math.sin(ar);
        r.push().translate(0, (py + by) / 2, (pz + bz) / 2).rotate(0, (float) Math.toDegrees(Math.atan2(bz - pz, by - py)), 0, 0, 0);
        MeshDraw.part(r, m, far, "pj_pitman");
        r.pop();
        float rodY = 46 - R * ar, head = PY + R * (float) Math.sin(-ar);
        r.noTint().sprite("chrome").cylinder(1, 24, (rodY + 25) / 2, WZ, 1.2f, rodY - 25, 8);
        MeshDraw.moved(r, m, far, "pj_bar", 0, rodY, WZ);
        r.sprite("paint_dark").box(19, rodY + 3, WZ - 0.4f, 19.8f, Math.max(PY, head), WZ + 0.4f).box(28.2f, rodY + 3, WZ - 0.4f, 29, Math.max(PY, head), WZ + 0.4f);
    }
}
