/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.chips;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;

/**
 * Lumarc EUV Scanner, 11 x 5 x 5: from the left the light source (a vacuum vessel where a laser hits falling tin droplets and
 * makes a violet plasma), the mirror optics with the zigzag beam, the mask stage on top, the two wafer stages below that swap
 * places, a robot that loads from the pods, and the overhead pod rail.
 */
public final class EuvModel extends FabModel {
    private static final int VIOLET = 0xFFB878FF, HOT = 0xFFF4E4FF, AMBER = 0xFFFFB020;

    @Override String mesh() { return "euv"; }

    /** The mesh (tools/mesh/euv.py), moved and coloured the same way as the box drawing below. */
    @Override void poseMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        // tin droplets and plasma
        for (int k = 0; k < 4; k++) {
            r.push().translate(0, 41.6f - ((on ? t * 14 : 0) + k * 3.6f) % 14.4f, 0);
            MeshDraw.part(r, m, far, "drop", 0xFFD8E0F0, on);
            r.pop();
        }
        float beat = on ? 0.5f + 0.5f * (float) Math.sin(t * 17) : 0;
        float rad = on ? 3 + 1.8f * beat : 3.2f;
        disc(r, m, far, 50.5f, rad, on ? VIOLET : 0xFF6E48A0, on);
        if (on) {
            disc(r, m, far, 51.0f, rad * 0.45f, HOT, true);
            for (int i = 0; i < 4; i++) {
                r.push().translate(28, 34, 50.9f).rotate(2, i * 45 + t * 40, 0, 0, 0);
                r.pose.scale(6.4f + beat * 1.4f, 1, 1);
                MeshDraw.part(r, m, far, "ray", VIOLET, true);
                r.pop();
            }
        }
        // the light path through the mirrors
        float thick = on ? 1.2f + 0.3f * (float) Math.sin(t * 17) : 0.9f;
        int ray = on ? VIOLET : 0xFF8A68C0;
        float[][] path = {{56, 34}, {66, 34}, {78, 52}, {88, 30}, {98, 52}, {107, 34}, {100, 22}};
        for (int i = 1; i < path.length; i++) {
            float dx = path[i][0] - path[i - 1][0], dy = path[i][1] - path[i - 1][1];
            r.push().translate(path[i - 1][0], path[i - 1][1], 36).rotate(2, (float) Math.toDegrees(Math.atan2(dy, dx)), 0, 0, 0);
            r.pose.scale((float) Math.hypot(dx, dy), thick, thick);
            MeshDraw.part(r, m, far, "beam", ray, on);
            r.pop();
        }
        r.push().translate(on ? 9 * (float) Math.sin(t * 6) : 0, 0, 0);
        MeshDraw.part(r, m, far, "mask");
        r.pop();
        // the two wafer stages that swap places
        float phase = on ? (t * 0.22f) % 1 : 0;
        float turn = phase < 0.8f ? 0 : (phase - 0.8f) / 0.2f;
        float a = (((int) (on ? t * 0.22f : 0)) % 2 + turn) * (float) Math.PI;
        for (int s = 0; s < 2; s++) {
            float ang = a + s * (float) Math.PI;
            boolean exposing = on && turn == 0 && Math.cos(ang) > 0.9f;
            float jx = exposing ? 2.2f * (float) Math.sin(t * 9) : 0;
            r.push().translate(84 + 16 * (float) Math.cos(ang) + jx, 0, 42 - 13 * (float) Math.sin(ang));
            MeshDraw.part(r, m, far, "wstage");
            MeshDraw.part(r, m, far, "wafer", s == 0 ? 0xFF9C80C0 : 0xFF8890A8, false);
            if (exposing) MeshDraw.part(r, m, far, "expose", HOT, true);
            r.pop();
        }
        // loader arm, pods and cassettes
        r.push().rotate(1, -(on ? 90 - 90 * (float) Math.cos(t * 1.7f) : 0), 134, 0, 40);
        MeshDraw.part(r, m, far, "arm");
        r.pop();
        int done = Math.round(p * 8);
        meshCassette(r, m, far, 155, 20, 19, 8 - done, 0xFFC0C8E0);
        meshCassette(r, m, far, 155, 20, 43, done, 0xFF9C80C0);
        MeshDraw.part(r, m, far, "pods");
        float x = 16 + 130 * (on ? 0.5f - 0.5f * (float) Math.cos(t * 0.8f) : 1);
        r.push().translate(x, 0, 0);
        MeshDraw.part(r, m, far, "oht");
        MeshDraw.part(r, m, far, "oht_wafer", 0xFFC0C8E0, false);
        MeshDraw.part(r, m, far, "oht_glass");
        r.pop();
        MeshDraw.part(r, m, far, "lamps");
        meshLamps(r, m, far, on);
        screen(r, 138, 34, 68, p, on);
        MeshDraw.part(r, m, far, "glass");
    }

    /** The unit plasma disc at the source window, radius rad. */
    private static void disc(RenderCtx r, Mesh m, boolean far, float z, float rad, int colour, boolean glow) {
        r.push().translate(28, 34, z);
        r.pose.scale(rad, rad, 1);
        MeshDraw.part(r, m, far, "plasma", colour, glow);
        r.pop();
    }

    @Override void draw(RenderCtx r, boolean on, float p, float t) {
        floor(r, 176, 80);
        shellBack(r, 176, 80, 80);
        service(r);
        source(r, on, t);
        optics(r, on, t);
        stages(r, on, t);
        loader(r, on, p, t);
        rail(r, on, t);
        // amber lithography lamps under the ceiling
        r.sprite("chrome").glow(true).tint(AMBER);
        for (float x = 12; x < 160; x += 30) r.box(x, 70.6f, 12, x + 18, 71.8f, 16).box(x, 70.6f, 62, x + 18, 71.8f, 66);
        r.glow(false).noTint();
        screen(r, 138, 34, 68, p, on);
        r.sprite("paint_dark").noTint().box(143, 2.4f, 66, 145, 34, 67.6f);
        stackLight(r, 172, 75, 77, on);
        shellFront(r, 176, 80, 80);
    }

    /** Laser cabinet, beam duct, the source vessel with its window, the tin droplet generator. */
    private void source(RenderCtx r, boolean on, float t) {
        r.sprite("steel_bare").noTint().box(12, 2.4f, 16, 40, 16, 52);
        // drive laser: a long cabinet and the fat duct up into the back of the vessel
        r.sprite("paint_dark").noTint().box(6, 2.4f, 56, 46, 14, 70);
        r.sprite("vent_grille").noTint().box(10, 5, 70, 24, 11, 70.4f).box(28, 5, 70, 42, 11, 70.4f);
        r.sprite("paint_yellow").noTint().cylinder(1, 11, 26, 63, 3.4f, 24, 12).cylinder(2, 11, 36, 48, 3.4f, 32, 12).cylinder(0, 15, 36, 33, 3.4f, 8, 12);
        r.sprite("chrome").noTint().cylinder(2, 11, 36, 62, 4.2f, 2, 12).cylinder(2, 11, 36, 40, 4.2f, 2, 12);
        // vacuum vessel: a fat drum with domed ends, flanges bolted round the window
        r.sprite("chrome").tint(0xFFB8C0CC).cylinder(2, 28, 34, 30, 17, 30, 20).cone(2, 28, 34, 47, 17, 13, 4, 20).cone(2, 28, 34, 13, 13, 17, 4, 20);
        r.sprite("steel_bare").noTint().cylinder(2, 28, 34, 45.6f, 18, 1.6f, 20).cylinder(2, 28, 34, 15.4f, 18, 1.6f, 20);
        r.cylinder(2, 28, 34, 49.6f, 11.6f, 1.4f, 20);
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI / 5;
            float bx = 28 + (float) Math.cos(a) * 10.2f, by = 34 + (float) Math.sin(a) * 10.2f;
            r.sprite("paint_dark").noTint().box(bx - 0.8f, by - 0.8f, 50.2f, bx + 0.8f, by + 0.8f, 51.2f);
        }
        r.sprite("chrome").tint(0xFF2A1848);
        disc(r, 28, 34, 8.8f, 50, 50.5f);
        // tin droplets fall past the laser focus
        r.sprite("chrome").tint(0xFFD8E0F0).glow(on);
        for (int k = 0; k < 4; k++) {
            float y = 41.6f - ((on ? t * 14 : 0) + k * 3.6f) % 14.4f;
            r.box(27.5f, y, 50.6f, 28.5f, y + 1.4f, 51);
        }
        // the plasma: a pulsing violet ball with rays
        float beat = on ? 0.5f + 0.5f * (float) Math.sin(t * 17) : 0;
        float rad = on ? 3 + 1.8f * beat : 1.2f;
        r.sprite("chrome").glow(on).tint(on ? VIOLET : 0xFF6E48A0);
        disc(r, 28, 34, on ? rad : 3.2f, 50.5f, 51);
        if (on) {
            r.tint(HOT);
            disc(r, 28, 34, rad * 0.45f, 51, 51.2f);
            r.tint(VIOLET);
            for (int i = 0; i < 4; i++) {
                r.push().rotate(2, i * 45 + t * 40, 28, 34, 51);
                r.box(28 - 6.4f - beat * 1.4f, 33.8f, 50.9f, 28 + 6.4f + beat * 1.4f, 34.2f, 51.1f);
                r.pop();
            }
        }
        r.glow(false).noTint();
        // tin generator on top and vacuum pumps below
        r.sprite("steel_bare").noTint().cylinder(1, 28, 53, 30, 4.4f, 5, 12);
        r.sprite("paint_dark").noTint().cylinder(1, 28, 59, 30, 3, 7, 12);
        r.sprite("chrome").tint(VIOLET).cylinder(1, 28, 58, 30, 3.2f, 1.4f, 12);
        r.sprite("pipe_steel").noTint().cylinder(1, 17, 18, 46, 3, 8, 10).cylinder(1, 39, 18, 46, 3, 8, 10);
    }

    /** The outside of the back wall: power and laser cabinets, service doors, gas and water lines. */
    private void service(RenderCtx r) {
        for (int i = 0; i < 4; i++) {
            float x = 14 + i * 26;
            r.sprite("paint_dark").noTint().box(x, 2.4f, 0.4f, x + 20, 40, 2);
            r.sprite("paint_light").noTint().box(x + 1, 4, 0.2f, x + 9.6f, 38, 0.4f).box(x + 10.4f, 4, 0.2f, x + 19, 38, 0.4f);
            r.sprite("vent_grille").noTint().box(x + 2.4f, 6, 0, x + 8, 14, 0.2f).box(x + 12, 6, 0, x + 17.6f, 14, 0.2f);
            r.sprite("chrome").noTint().box(x + 8, 20, 0, x + 9, 26, 0.2f).box(x + 11, 20, 0, x + 12, 26, 0.2f);
        }
        r.sprite("pipe_steel").noTint().box(10, 46, 0.4f, 166, 48.4f, 2);
        r.sprite("pipe_yellow").noTint().box(10, 52, 0.4f, 166, 54.4f, 2);
        r.sprite("pipe_red").noTint().box(10, 58, 0.4f, 166, 60.4f, 2);
        r.sprite("pipe_steel").noTint().box(124, 2.4f, 0.4f, 127, 60.4f, 2).box(132, 2.4f, 0.4f, 135, 54.4f, 2);
        r.sprite("warning_stripes").noTint().box(144, 14, 0.6f, 162, 34, 2);
    }

    /** A segment of the light path in the x/y plane at depth z. */
    private static void beam(RenderCtx r, float x0, float y0, float x1, float y1, float z, float half) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0), ang = (float) Math.toDegrees(Math.atan2(y1 - y0, x1 - x0));
        r.push().rotate(2, ang, x0, y0, z);
        r.box(x0, y0 - half, z - half, x0 + len, y0 + half, z + half);
        r.pop();
    }

    /** The mirror tunnel, cut open at the front, and the mask stage on top of it. */
    private void optics(RenderCtx r, boolean on, float t) {
        // tube from the source, then the optics tower: back wall, floor, roof, side posts, the front left open
        r.sprite("steel_bare").noTint().cylinder(0, 50, 34, 30, 6, 12, 14);
        r.sprite("chrome").noTint().cylinder(0, 45, 34, 30, 7.4f, 1.6f, 14).cylinder(0, 55, 34, 30, 7.4f, 1.6f, 14);
        r.sprite("paint_white").noTint().box(56, 22, 14, 116, 58, 20).box(56, 22, 20, 116, 26, 48).box(56, 56, 20, 116, 60, 48);
        r.box(56, 26, 20, 59, 56, 46).box(113, 26, 20, 116, 56, 46);
        r.sprite("paint_dark").noTint().box(59, 26, 20, 113, 56, 20.4f);
        r.sprite("paint_blue").noTint().box(56, 57, 48, 116, 59, 48.4f).box(56, 23, 48, 116, 25, 48.4f);
        // mirrors, each tilted the way it folds the light
        float[][] m = {{66, 34, -30}, {78, 52, 2}, {88, 30, 0}, {98, 52, -2}, {107, 34, 30}};
        for (float[] k : m) {
            r.push().rotate(2, k[2], k[0], k[1], 34);
            float out = k[1] > 40 ? 1.2f : -3.2f;
            r.sprite("paint_dark").noTint().box(k[0] - 5, k[1] + out, 28, k[0] + 5, k[1] + out + 2, 40);
            r.sprite("chrome").tint(0xFFD8E8FF).box(k[0] - 4.4f, k[1] + out + (out > 0 ? -0.8f : 2), 28.6f, k[0] + 4.4f, k[1] + out + (out > 0 ? 0 : 2.8f), 39.4f);
            r.pop();
            // its mount on the back wall
            r.sprite("steel_bare").noTint().box(k[0] - 1.4f, k[1] + (k[1] > 40 ? 1 : -3), 20, k[0] + 1.4f, k[1] + (k[1] > 40 ? 3 : -1), 30);
        }
        {   // the light path: faint at rest, bright while it exposes
            float half = on ? 0.6f + 0.15f * (float) Math.sin(t * 17) : 0.45f;
            r.sprite("chrome").glow(on).tint(on ? VIOLET : 0xFF8A68C0);
            beam(r, 56, 34, 66, 34, 36, half);
            beam(r, 66, 34, 78, 52, 36, half);
            beam(r, 78, 52, 88, 30, 36, half);
            beam(r, 88, 30, 98, 52, 36, half);
            beam(r, 98, 52, 107, 34, 36, half);
            beam(r, 107, 34, 100, 22, 36, half);
            r.glow(false).noTint();
        }
        // mask stage: a rail on the roof, the reticle shuttles to and fro
        r.sprite("steel_bare").noTint().box(62, 60, 22, 110, 61.6f, 26).box(62, 60, 40, 110, 61.6f, 44);
        float x = 78 + (on ? 9 * (float) Math.sin(t * 6) : 0);
        r.sprite("paint_dark").noTint().box(x, 61.6f, 21, x + 16, 64, 45);
        r.sprite("chrome").tint(0xFF9C80C0).box(x + 3, 64, 26, x + 13, 64.6f, 40);
        r.sprite("pipe_steel").noTint().cylinder(1, 60, 65, 17, 1.6f, 10, 8).cylinder(0, 72, 69, 17, 1.6f, 24, 8);
    }

    /** Granite base with the two wafer stages: one is measured while the other is exposed, then they swap. */
    private void stages(RenderCtx r, boolean on, float t) {
        r.sprite("paint_dark").noTint().box(54, 2.4f, 16, 122, 12, 68);
        r.sprite("concrete").tint(0xFF70747C).box(56, 12, 18, 120, 16, 66);
        r.noTint().sprite("chrome").box(58, 16, 22, 118, 16.8f, 24).box(58, 16, 60, 118, 16.8f, 62);
        // the last mirror and its lens column down to the wafer
        r.sprite("paint_white").noTint().cylinder(1, 100, 23.6f, 36, 5.4f, 5, 16);
        float phase = on ? (t * 0.22f) % 1 : 0;
        float turn = phase < 0.8f ? 0 : (phase - 0.8f) / 0.2f;   // a quick swap after each wafer pair
        float a = (((int) (on ? t * 0.22f : 0)) % 2 + turn) * (float) Math.PI;
        for (int s = 0; s < 2; s++) {
            float ang = a + s * (float) Math.PI;
            float cx = 84 + 16 * (float) Math.cos(ang), cz = 42 - 13 * (float) Math.sin(ang);
            boolean exposing = on && turn == 0 && Math.cos(ang) > 0.9f;
            float jx = exposing ? 2.2f * (float) Math.sin(t * 9) : 0;
            r.sprite("paint_white").noTint().box(cx - 9 + jx, 16, cz - 9, cx + 9 + jx, 20, cz + 9);
            r.sprite("paint_blue").noTint().box(cx - 9 + jx, 17.4f, cz + 9, cx + 9 + jx, 19, cz + 9.4f);
            wafer(r, cx + jx, 20.4f, cz, 7, s == 0 ? 0xFF9C80C0 : 0xFF8890A8);
            if (exposing) {
                r.sprite("chrome").glow(true).tint(HOT).box(cx + jx - 4, 20.7f, cz - 0.4f, cx + jx + 4, 20.9f, cz + 0.4f);
                r.glow(false).noTint();
            }
        }
    }

    /** Pods on the load ports and the arm that takes wafers from them to the stages. */
    private void loader(RenderCtx r, boolean on, float p, float t) {
        // arm: turntable, column, two links, the fork with a wafer
        r.sprite("steel_bare").noTint().box(126, 2.4f, 32, 142, 14, 48);
        r.sprite("paint_dark").noTint().cylinder(1, 134, 16, 40, 6, 4, 14);
        float swing = on ? 90 - 90 * (float) Math.cos(t * 1.7f) : 0;
        r.push().rotate(1, -swing, 134, 0, 40);
        r.sprite("paint_yellow").noTint().cylinder(1, 134, 22, 40, 2.6f, 8, 10).box(134, 25, 38, 146, 27.4f, 42);
        r.cylinder(1, 146, 28, 40, 2.4f, 4, 10);
        r.sprite("chrome").noTint().box(134, 29, 39, 146, 30.6f, 41);
        r.sprite("paint_dark").noTint().box(127, 29.4f, 38.4f, 135, 30, 41.6f);
        wafer(r, 130, 30.4f, 40, 5, 0xFFC0C8E0);
        r.pop();
        // two load ports with their pods: bare wafers left to take, exposed ones filling up
        r.sprite("paint_white").noTint().box(150, 2.4f, 12, 170, 20, 62);
        r.sprite("paint_dark").noTint().box(150, 14, 62, 170, 18, 62.4f);
        for (int i = 0; i < 2; i++) {
            float z = 16 + i * 24;
            cassette(r, 155, 20, z + 3, i == 0 ? 8 - Math.round(p * 8) : Math.round(p * 8), i == 0 ? 0xFFC0C8E0 : 0xFF9C80C0);
            r.sprite("paint_blue").tint(0xFF303844).box(153, 29, z + 1, 167, 30.6f, z + 14);
            r.sprite("glass").noTint().box(153.4f, 20, z + 1.4f, 166.6f, 29, z + 13.6f, FRONT | WEST | EAST);
        }
    }

    /** Overhead rail with a pod that travels the length of the machine. */
    private void rail(RenderCtx r, boolean on, float t) {
        r.sprite("steel_bare").noTint().box(4, 68, 55, 172, 69.6f, 56.4f).box(4, 68, 59.6f, 172, 69.6f, 61);
        for (float x = 8; x < 170; x += 40) r.box(x, 69.6f, 57, x + 1.4f, 72, 59);
        float x = 16 + 130 * (on ? 0.5f - 0.5f * (float) Math.cos(t * 0.8f) : 1);
        r.sprite("paint_yellow").noTint().box(x, 65, 54, x + 16, 68, 62);
        r.sprite("chrome").noTint().box(x + 7, 63, 57.4f, x + 9, 65, 58.6f);
        r.sprite("paint_dark").noTint().box(x + 2, 55, 53, x + 14, 56.4f, 63).box(x + 2, 61.6f, 53, x + 14, 63, 63);
        r.box(x + 2, 56.4f, 53, x + 14, 61.6f, 54);
        r.sprite("glass").noTint().box(x + 2.4f, 56.4f, 54, x + 13.6f, 61.6f, 62.6f, FRONT | WEST | EAST);
        wafer(r, x + 8, 59, 58, 4.4f, 0xFFC0C8E0);
    }
}
