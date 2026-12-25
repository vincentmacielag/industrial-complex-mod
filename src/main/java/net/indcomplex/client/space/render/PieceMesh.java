/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.render;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;

final class PieceMesh {
    private PieceMesh() {}

    static boolean draw(RenderCtx r, String piece, PieceModel.State s, boolean far) {
        String name = switch (piece) {
            case "launch_mount" -> "pad_mount";
            case "landing_pad" -> "pad_landing";
            case "flight_console" -> "pad_console";
            case "propellant_tank" -> "pad_tank";
            case "flame_deflector" -> "pad_deflector";
            default -> null;
        };
        Mesh m = name == null ? null : MeshDraw.pick(name);
        if (m == null) return false;
        long start = System.nanoTime();
        r.noTint().glow(false);
        r.push().translate(8, 0, 8);
        MeshDraw.part(r, m, far, "body");
        switch (piece) {
            case "launch_mount" -> mount(r, m, far, s);
            case "landing_pad" -> {
                boolean pulse = s.lamp() != PieceModel.AMBER || (s.time() % 0.8f) < 0.5f;
                for (int i = 0; i < 12; i++) {
                    r.push().rotate(1, 30 * i + 15, 0, 0, 0).translate(0, 0, 83);
                    lamp(r, m, far, "lamp", s.lamp(), pulse);
                    r.pop();
                }
            }
            case "flight_console" -> {
                for (int i = -1; i <= 1; i++) {
                    r.push().rotate(1, -i * 18, i * 15, 0, 4).translate(i * 15, 0, 4);
                    MeshDraw.part(r, m, far, "monitor");
                    r.sprite("control_screen").glow(true).noTint().box(-6.6f, 18.8f, -0.4f, 6.6f, 28.2f, 0);
                    r.glow(false);
                    r.pop();
                }
                for (int i = 0; i < 6; i++) {
                    r.push().translate(-15 + i * 6, 17, -7);
                    lamp(r, m, far, "lamp", i % 3 == 0 ? PieceModel.RED : i % 3 == 1 ? PieceModel.AMBER : PieceModel.GREEN,
                            !s.busy() || ((s.time() * 3 + i) % 2) < 1);
                    r.pop();
                }
            }
            case "propellant_tank" -> {
                if (s.venting()) MeshDraw.part(r, m, far, "frost");
                lamp(r, m, far, "beacon", PieceModel.RED, (s.time() % 2f) < 1);
            }
            default -> { }
        }
        r.pop();
        MeshDebug.drawn(start);
        return true;
    }

    private static void mount(RenderCtx r, Mesh m, boolean far, PieceModel.State s) {
        lamp(r, m, far, "beacon", PieceModel.RED, (s.time() % 1.4f) < 0.7f);
        float grip = s.holds() > 0 ? s.holds() + 0.6f : 17;
        for (int i = 0; i < 4; i++) {
            float wide = s.holds() > 30 ? 14 : 0, tip = grip - wide;
            r.push().rotate(1, i * 90, 0, 0, 0).translate(0, 0, wide);
            MeshDraw.part(r, m, far, "clamp_base");
            r.rotate(0, 38 * s.clamp(), 0, 70, 33);
            MeshDraw.part(r, m, far, "clamp_post");
            r.translate(0, 0, tip);
            MeshDraw.part(r, m, far, "clamp_jaw");
            r.pose.scale(1, 1, (30 - tip) / 10f);
            MeshDraw.part(r, m, far, "clamp_link");
            r.pop();
        }
    }

    private static void lamp(RenderCtx r, Mesh m, boolean far, String part, int argb, boolean on) {
        MeshDraw.part(r, m, far, part, on ? argb : 0xFF000000 | VehicleModel.mix(argb & 0xFFFFFF, 0, 0.65f), on);
    }
}
