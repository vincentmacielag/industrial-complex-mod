/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.render.big;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.core.Lanes;

final class TowerMesh {
    private TowerMesh() {}

    /** Arm and ram lengths as modelled; stretched to the real ones. */
    private static final float ARM = 180, RAM = 32;

    static boolean draw(RenderCtx r, TowerModel.State s) {
        if (!Lanes.on("mesh") || MeshDebug.old) return false;
        Mesh m = Meshes.get("tower");
        if (m == null) return false;
        boolean far = BigMesh.far(r, 110);
        if (s.sections() > 0) MeshDraw.part(r, m, far, "base");
        for (int i = 0; i < s.sections(); i++) {
            r.push().translate(0, i * TowerModel.SECTION, 0);
            MeshDraw.part(r, m, far, "section");
            MeshDraw.part(r, m, far, "lamp", 0xFFFFFFFF, true);
            r.pop();
        }
        if (s.sections() < 8) return true;
        float top = s.sections() * TowerModel.SECTION;
        r.push().translate(0, top, 0);
        MeshDraw.part(r, m, far, "crown");
        boolean on = s.time() % 1.4f < 0.7f;
        MeshDraw.part(r, m, far, "beacon", on ? 0xFFFF3428 : 0xFF5A1612, on);
        r.pop();
        if (s.arms() > 0) {
            float cy = Math.max(64, Math.min(top - 40, s.cy()));
            r.push().translate(0, cy, 0);
            MeshDraw.part(r, m, far, "carriage");
            r.pop();
            TowerModel.cables(r, cy, top);
            arm(r, m, far, 1, s, cy);
            if (s.arms() > 1) arm(r, m, far, -1, s, cy);
        }
        return true;
    }

    private static void arm(RenderCtx r, Mesh m, boolean far, int side, TowerModel.State s, float cy) {
        if (s.bent() && side > 0) { TowerModel.arm(r, side, s, cy); r.noTint(); return; }
        float hx = TowerModel.hingeX(s.reach(), s.closed()), hz = TowerModel.HALF + 8;
        float len = (s.reach() - hz) / (float) Math.cos(Math.toRadians(s.closed())) + 60;
        r.push().translate(side * hx, cy, hz);
        MeshDraw.part(r, m, far, "hinge");
        r.rotate(1, side * s.angle(), 0, 0, 0);
        r.pose.scale(1, 1, len / ARM);
        MeshDraw.part(r, m, far, "arm");
        r.pop();
        double a = Math.toRadians(s.angle());
        float along = Math.min(len * 0.34f, 60);
        float ex = side * (hx + (float) Math.sin(a) * along), ez = hz + (float) Math.cos(a) * along;
        float bx = side * 8, bz = hz + 2, mx = (ex + bx) / 2, mz = (ez + bz) / 2;
        piston(r, m, far, "ram", bx, cy - 30, bz, mx, cy - 24, mz);
        piston(r, m, far, "rod", mx, cy - 24, mz, ex, cy - 18, ez);
    }

    private static void piston(RenderCtx r, Mesh m, boolean far, String part, float x0, float y0, float z0, float x1, float y1, float z1) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.01f) return;
        r.push().translate(x0, y0, z0);
        r.rotate(1, (float) Math.toDegrees(Math.atan2(dx, dz)), 0, 0, 0);
        r.rotate(0, (float) -Math.toDegrees(Math.asin(dy / len)), 0, 0, 0);
        r.pose.scale(1, 1, len / RAM);
        MeshDraw.part(r, m, far, part);
        r.pop();
    }
}
