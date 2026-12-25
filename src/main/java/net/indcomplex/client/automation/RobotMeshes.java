/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.automation;

import net.indcomplex.automation.RobotArmBE;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;

/** Mesh drawings (tools/mesh/robots.py) of the shop robots and their stands. Each returns false when there is no mesh to use; the box drawing follows then. */
final class RobotMeshes {
    private RobotMeshes() {}
    private static final int DARK = 0xFF1C2418;

    static boolean agv(RenderCtx r, float wheel, float time, float bat, boolean charge, boolean lit) {
        Mesh m = MeshDraw.pick("robots");
        if (m == null) return false;
        boolean far = MeshDraw.far(r, 28);
        MeshDraw.part(r, m, far, "ag");
        for (int i = 0; i < 4; i++) {
            r.push().translate(i % 2 == 0 ? 1.2f : 14.8f, 2.6f, i < 2 ? 3.6f : 12.4f).rotate(0, wheel, 0, 0, 0);
            MeshDraw.part(r, m, far, "ag_wheel");
            r.pop();
        }
        r.push().translate(8, 15.9f, 2.4f).rotate(1, time * 40f, 0, 0, 0);
        MeshDraw.part(r, m, far, "ag_lidar");
        r.pop();
        r.sprite("paint_white").glow(true).tint(0xFFFFF4D0).box(2.4f, 4.6f, 15.3f, 4.6f, 5.6f, 15.75f).box(11.4f, 4.6f, 15.3f, 13.6f, 5.6f, 15.75f);
        int col = bat < 0.25f ? 0xFFFF4433 : bat < 0.5f ? 0xFFFFCC33 : 0xFF55FF77;
        for (int i = 0; i < 4; i++) {
            boolean on = bat > i * 0.25f + 0.05f;
            r.sprite("paint_green").tint(on ? col : DARK).glow(on).box(13.9f, 6.1f, 6.2f + i, 14.35f, 7.1f, 6.9f + i);
        }
        r.sprite("paint_yellow").tint(charge ? (lit ? 0xFF66AAFF : 0xFF223355) : lit ? 0xFFFFC030 : 0xFF6A5A20).glow(lit).cylinder(1, 11.6f, 9.8f, 2.4f, 0.8f, 1.8f, 10);
        r.noTint().glow(false);
        return true;
    }

    static boolean shop(RenderCtx r, float swing, float armR, float armL, float bat, boolean lit) {
        Mesh m = MeshDraw.pick("robots");
        if (m == null) return false;
        boolean far = MeshDraw.far(r, 28);
        MeshDraw.part(r, m, far, "sr");
        limbs(r, m, far, "sr", 2.5f, 14, swing, 5.8f, 23.2f, armR, armL);
        r.sprite("control_screen").glow(true).box(6.0f, 19.6f, 10.5f, 10f, 22.8f, 10.65f, 8).glow(false);
        for (int i = 0; i < 4; i++) {
            boolean on = bat > i * 0.25f + 0.05f;
            r.sprite("paint_green").tint(on ? (bat < 0.25f ? 0xFFFF4433 : 0xFF55FF77) : DARK).glow(on).box(6.1f + i, 18.4f, 10.5f, 6.8f + i, 19.2f, 10.65f, 8);
        }
        r.sprite("glass").tint(bat < 0.25f ? 0xFFFF5533 : 0xFF55CCFF).glow(true).box(5.9f, 28.4f, 11f, 10.1f, 29.9f, 11.12f, 8);
        r.sprite("red_button").tint(lit ? 0xFFFF7733 : 0xFF552211).glow(lit).cylinder(1, 8, 35.7f, 8, 0.7f, 1.0f, 8);
        r.noTint().glow(false);
        return true;
    }

    /** Two legs and two arms that swing about x at the hip and the shoulder. */
    private static void limbs(RenderCtx r, Mesh m, boolean far, String name, float hipX, float hipY, float swing, float armX, float armY, float armR, float armL) {
        String leg = name.equals("sr") ? "sr_leg" : "hu_leg", arm = name.equals("sr") ? "sr_arm" : "hu_arm";
        for (int s = -1; s <= 1; s += 2) {
            r.push().translate(8 + s * hipX, hipY, 8).rotate(0, swing * s, 0, 0, 0);
            MeshDraw.part(r, m, far, leg);
            r.pop();
            r.push().translate(8 + s * armX, armY, 8).rotate(0, s < 0 ? armR : armL, 0, 0, 0);
            MeshDraw.part(r, m, far, arm);
            r.pop();
        }
    }

    static boolean humanoid(RenderCtx r, float swing, float armR, float armL, int glow) {
        Mesh m = MeshDraw.pick("robots");
        if (m == null) return false;
        boolean far = MeshDraw.far(r, 28);
        MeshDraw.part(r, m, far, "hu");
        limbs(r, m, far, "hu", 2.5f, 14, swing, 5.5f, 23.8f, armR, armL);
        r.sprite("paint_white").tint(glow).glow(true).box(6.6f, 21.6f, 10.6f, 9.4f, 22.6f, 11.1f, 8).box(6.5f, 28.7f, 10.7f, 9.5f, 29.5f, 10.95f, 8).noTint().glow(false);
        return true;
    }

    static boolean drone(RenderCtx r, float spin, boolean flying, boolean lit, boolean crate) {
        Mesh m = MeshDraw.pick("robots");
        if (m == null) return false;
        boolean far = MeshDraw.far(r, 40);
        MeshDraw.part(r, m, far, "dr");
        if (crate) MeshDraw.part(r, m, far, "dr_crate");
        r.sprite("red_button").glow(lit).tint(0xFFFF3030).box(4.9f, 5f, 4.2f, 5.4f, 5.7f, 5f).tint(0xFF30FF50).box(10.6f, 5f, 4.2f, 11.1f, 5.7f, 5f).noTint().glow(false);
        for (int i = 0; i < 4; i++) {
            float x = i % 2 == 0 ? 1.2f : 14.8f, z = i < 2 ? 1.2f : 14.8f;
            r.push().translate(x, 7.8f, z).rotate(1, (i % 2 == 0 ? 1 : -1) * spin + 40, 0, 0, 0);
            MeshDraw.part(r, m, far, "dr_prop");
            r.pop();
            if (flying) r.sprite("glass").tint(0x55CCDDFF).cylinder(1, x, 8.1f, z, 4.3f, 0.1f, 14).noTint();
        }
        return true;
    }

    /** Angles in degrees as worked out in ArmRenderer: turn about the base, upper arm and forearm above the horizontal. */
    static boolean arm(RenderCtx r, float yaw, float th1, float th2, float open, RobotArmBE be) {
        Mesh m = MeshDraw.pick("robots");
        if (m == null) return false;
        boolean far = MeshDraw.far(r, 32);
        MeshDraw.part(r, m, far, "ar");
        r.push().translate(8, 13, 8).rotate(1, yaw, 0, 0, 0);
        MeshDraw.part(r, m, far, "ar_turn");
        r.translate(0, 6, 0).rotate(0, -th1, 0, 0, 0);
        MeshDraw.part(r, m, far, "ar_l1");
        r.translate(0, 0, 30).rotate(0, th1 - th2, 0, 0, 0);
        MeshDraw.part(r, m, far, "ar_l2");
        r.translate(0, 0, 26).rotate(0, 90 + th2, 0, 0, 0);
        MeshDraw.part(r, m, far, "ar_wr");
        float f = 1.0f + open * 1.7f;
        MeshDraw.moved(r, m, far, "ar_f", f, 0, 0);
        r.push().rotate(2, 180, 0, 0, 0);
        MeshDraw.moved(r, m, far, "ar_f", f, 0, 0);
        r.pop();
        if (be != null && be.held != null && !be.held.isEmpty()) {
            r.push().translate(0, 0, 10.2f).rotate(0, -90, 0, 0, 0);
            Gfx.item(r, be.held, be.getLevel(), 0, 0, 0, 0.62f, 0, false);
            r.pop();
        }
        r.pop();
        return true;
    }

    static boolean dock(RenderCtx r, float pulse, boolean on) {
        Mesh m = MeshDraw.pick("robots");
        if (m == null) return false;
        MeshDraw.part(r, m, MeshDraw.far(r, 28), "dk");
        r.sprite("control_screen").glow(true).box(4.3f, 9, 4.62f, 11.7f, 14, 4.75f, 8);
        r.sprite("paint_green").tint(on ? 0xFF55FF88 : 0xFF227733).box(4.4f, 6.5f, 4.6f, 11.6f, 7.8f, 4.8f, 8);
        if (on) r.tint(0xFFFFFFFF).box(4.4f, 6.5f, 4.6f, 4.4f + 7.2f * Math.min(1, 0.3f + pulse * 0.7f), 7.8f, 4.85f, 8);
        r.sprite("paint_yellow").glow(on).tint(on ? 0xFF66AAFF : 0xFF665522).cylinder(1, 8, 18, 3, 1, 1.4f, 10).noTint().glow(false);
        return true;
    }

    static boolean pad(RenderCtx r, int drones, boolean busy, boolean lit) {
        Mesh m = MeshDraw.pick("robots");
        if (m == null) return false;
        boolean far = MeshDraw.far(r, 28);
        MeshDraw.part(r, m, far, "pd");
        r.sprite("red_button").tint(busy ? 0xFFFFAA33 : 0xFF33DD66).glow(lit);
        for (int i = 0; i < 4; i++) r.cylinder(1, i % 2 == 0 ? 1.3f : 14.7f, 3.1f, i < 2 ? 1.3f : 14.7f, 0.65f, 0.8f, 8);
        r.noTint().glow(false);
        for (int i = 0; i < Math.min(3, drones); i++) MeshDraw.moved(r, m, far, "pd_spare", 2.6f + i * 4f, 2.75f, 11.2f);
        return true;
    }

    static boolean bin(RenderCtx r) {
        Mesh m = MeshDraw.pick("robots");
        if (m == null) return false;
        MeshDraw.part(r, m, MeshDraw.far(r, 28), "bn");
        return true;
    }
}
