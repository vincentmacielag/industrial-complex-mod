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
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class BigMesh {
    private BigMesh() {}

    static boolean draw(RenderCtx r, String model, BigModel.Art a) {
        if (!Lanes.on("mesh") || MeshDebug.old) return false;
        Mesh booster = Meshes.get("anvil"), ship = Meshes.get("argosy");
        if (booster == null || ship == null) return false;
        boolean far = far(r, 130);
        switch (model) {
            case "anvil_booster" -> booster(r, booster, far, a);
            case "argosy_ship" -> ship(r, ship, far, a);
            case "anvil_stack" -> {
                booster(r, booster, far, a);
                r.push().translate(0, BigModel.BOOSTER * 16, 0);
                ship(r, ship, far, new BigModel.Art(0, a.flaps(), 0, a.soot() * 0.3f, 0, -1));
                r.pop();
            }
            default -> { }
        }
        return true;
    }

    /** True beyond this many blocks. Read from the pose (camera space), so it needs no Minecraft calls. */
    public static boolean far(RenderCtx r, float blocks) {
        Matrix4f m = r.pose.last().pose();
        Vector3f at = m.getTranslation(new Vector3f()), scale = m.getScale(new Vector3f());
        return at.length() > blocks * scale.x;
    }

    /** Paint multiplier for a sooted part, k 0 clean to 1. */
    private static int soot(float k) {
        k = Math.max(0, Math.min(1, k));
        return 0xFF000000 | (int) (255 - k * (255 - 0x5E)) << 16 | (int) (255 - k * (255 - 0x54)) << 8 | (int) (255 - k * (255 - 0x4A));
    }

    /** The hull's height bands, sooted most at the bottom. */
    private static void skin(RenderCtx r, Mesh m, boolean far, int bands, float y0, float soot, float sootTo) {
        for (int i = 0; i < bands; i++) {
            float k = soot * Math.max(0, Math.min(1, 1.1f - (i * 96 + 48) / (sootTo - y0)));
            MeshDraw.part(r, m, far, "skin" + i, soot(k), false);
        }
    }

    private static void bell(RenderCtx r, Mesh m, boolean far, String name, float[] e, boolean lit) {
        r.push().translate(e[0], 0, e[1]);
        MeshDraw.part(r, m, far, name);
        MeshDraw.part(r, m, far, name + "_in", lit ? 0xFFFFD9A0 : 0xFF3E2C28, lit);
        r.pop();
    }

    private static void booster(RenderCtx r, Mesh m, boolean far, BigModel.Art a) {
        float[][] e = BigModel.engines("anvil_booster");
        for (int i = 0; i < e.length; i++) bell(r, m, far, "bell", e[i], (a.lit() >> i & 1) != 0);
        float soot = a.soot();
        MeshDraw.part(r, m, far, "base");
        MeshDraw.part(r, m, far, "aft", soot(soot), false);
        skin(r, m, far, 6, 52, soot, 260);
        MeshDraw.part(r, m, far, "body", soot(soot * 0.4f), false);
        if (soot < 0.05f) MeshDraw.part(r, m, far, "frost");
        MeshDraw.part(r, m, far, "ring", soot(soot * 0.6f), false);
        for (int i = 0; i < 4; i++) {                                  // grid fins: axis and hinge as in BigModel.gridFin
            float tilt = a.fins() * (i < 2 ? 1 : -1);
            r.push().rotate(1, 45 + i * 90, 0, 0, 0);
            MeshDraw.part(r, m, far, "finroot");
            r.translate(0, 618, BigModel.R).rotate(0, Math.max(-1, Math.min(1, tilt)) * 22, 0, 0, 6);
            MeshDraw.part(r, m, far, "fin");
            r.pop();
        }
        BigModel.boosterMarks(r, a);
        r.noTint().glow(false);
    }

    private static void ship(RenderCtx r, Mesh m, boolean far, BigModel.Art a) {
        float[][] e = BigModel.engines("argosy_ship");
        for (int i = 0; i < e.length; i++) bell(r, m, far, i < 3 ? "bell_sea" : "bell_vac", e[i], (a.lit() >> i & 1) != 0);
        float soot = a.soot();
        MeshDraw.part(r, m, far, "base");
        MeshDraw.part(r, m, far, "aft", soot(soot), false);
        skin(r, m, far, 4, 8, soot, 120);
        MeshDraw.part(r, m, far, "body", soot(soot * 0.3f), false);
        if (soot < 0.05f) MeshDraw.part(r, m, far, "frost");
        MeshDraw.part(r, m, far, "felt");
        MeshDraw.part(r, m, far, "tiles");
        BigModel.shipMarks(r, a);
        BigModel.flaps(r, a);
        r.noTint().glow(false);
    }
}
