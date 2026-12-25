/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.defense;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.util.Mth;

public final class BallisticModel {
    private BallisticModel() {}
    static final String MESH = "ballistic_missile";
    /** the missile axis lies this far above the erector hinge */
    static final float UP = 4;

    /** Erector, clamps and missile inside the turned boom; load: 0 empty, 1 tactical, 2 anti-ship. */
    static void onTruck(RenderCtx r, Mesh mesh, boolean far, int load, float elev) {
        r.push().translate(LauncherModel.HX, LauncherModel.HY + UP, LauncherModel.HZ);
        MeshDraw.part(r, mesh, far, "erector");
        float open = load == 0 ? 55 : 55 * Mth.clamp((elev - 82) / 8, 0, 1);   // the clamps let go when it stands
        MeshDraw.spun(r, mesh, far, "clamp_l", 2, -open, 13.4f, -5, 0);
        MeshDraw.spun(r, mesh, far, "clamp_r", 2, open, -13.4f, -5, 0);
        if (load > 0) MeshDraw.part(r, mesh, far, load == 2 ? "antiship" : "tactical");
        r.pop();
    }

    /** In flight: engine at the local origin, nose +z, 11 m long. False = no mesh, the caller draws its old missile. */
    public static boolean fly(RenderCtx r, boolean antiShip, float time) {
        Mesh mesh = MeshDraw.pick(MESH);
        if (mesh == null) return false;
        MeshDraw.part(r, mesh, MeshDraw.far(r, 60), antiShip ? "antiship" : "tactical");
        r.push().translate(0, 0, -3).pose.scale(0.62f, 0.62f, 1);
        MissileModel.bigPlume(r, 1f, time, 1f);
        r.pop();
        return true;
    }
}
