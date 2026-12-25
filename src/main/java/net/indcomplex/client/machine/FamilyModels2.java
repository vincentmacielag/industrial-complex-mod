/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.machine;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.util.Mth;

final class FamilyModels2 {
    private FamilyModels2() {}

    static float t(MultiblockBlockEntity be, float pt) { return be.animTime(pt); }
    static String metal(MultiblockBlockEntity be) { return MachineModels.metalSprite(be.animMetal()); }
    static final int WATER = 0xFF3A86D8;

    /** Walls with an open front window (frame + glass), accent stripes, roof. winTop/winBot in pixels. */
    static void enclosure(RenderCtx r, float x0, float z0, float x1, float z1, float h, float winBot, float winTop, float sideSill) {
        r.sprite("rubber_black").noTint().box(x0, 0, z0, x1, 1.5f, z1);
        r.sprite("paint_light").noTint().box(x0, 1.5f, z0, x1, winBot, z1);                       // lower cabinet
        r.sprite("paint_blue").noTint().box(x0, winBot - 1.5f, z1 - .1f, x1, winBot, z1 + .25f, 8);  // accent stripe
        r.sprite("paint_light").noTint().box(x0, winBot, z0, x1, winTop, z0 + 2)                   // back
                .box(x0, winBot, z0 + 2, x0 + sideSill, winTop, z1 - 2).box(x1 - sideSill, winBot, z0 + 2, x1, winTop, z1 - 2)
                .box(x0, winTop, z0, x1, h, z1);                                                    // sides + roof band
        r.sprite("paint_blue").noTint().box(x0, winTop, z1 - .1f, x1, winTop + 1.5f, z1 + .25f, 8);
        r.sprite("paint_dark").noTint().box(x0 + sideSill, winBot, z1 - 1.2f, x0 + sideSill + 1, winTop, z1)   // window frame
                .box(x1 - sideSill - 1, winBot, z1 - 1.2f, x1 - sideSill, winTop, z1);
        r.sprite("glass").tint(0xFF9FC4DC).box(x0 + sideSill + 1, winBot, z1 - .8f, x1 - sideSill - 1, winTop, z1 - .4f);
        r.sprite("chrome").noTint().box((x0 + x1) / 2 - 3, winBot + 3, z1 - .4f, (x0 + x1) / 2 - 2, winTop - 3, z1 + .6f);
        r.noTint();
    }
    static void floorOf(RenderCtx r, float x0, float z0, float x1, float z1, float y) { r.sprite("steel_bare").noTint().box(x0, y, z0, x1, y + 1, z1); }
    /** The lit screen on a mesh pendant placed like {@link #pendant} (tools/mesh/machining.py). */
    static void pendantScreen(RenderCtx r, float x, float y, float z) {
        r.sprite("control_screen").glow(true).noTint().box(x, y + 9, z + 2, x + 6, y + 15, z + 2.2f, 8);
        r.glow(false);
    }
    static void pendant(RenderCtx r, float x, float y, float z) {
        r.sprite("paint_dark").noTint().box(x, y, z, x + 1.5f, y + 8, z + 1.5f);
        r.box(x - 1, y + 8, z - 2, x + 7, y + 16, z + 2);
        r.sprite("control_screen").glow(true).box(x, y + 9, z + 2, x + 6, y + 15, z + 2.2f, 8);
        r.glow(false).noTint();
    }
    static void stock(RenderCtx r, MultiblockBlockEntity be, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(metal(be)).noTint().box(x0, y0, z0, x1, y1, z1);
    }
    /** A tool drum: a flat disc of pockets with tools sticking out of its rim. axis 0/2 horizontal wheel, 1 flat. */
    static void drum(RenderCtx r, int axis, float cx, float cy, float cz, float rad, float len, int pockets, float angle) {
        r.sprite("paint_dark").noTint();
        if (axis == 2) r.cylinder(2, cx, cy, cz, rad, len, 16); else if (axis == 0) r.cylinder(0, cx, cy, cz, rad, len, 16); else r.cylinder(1, cx, cy, cz, rad, len, 16);
        for (int i = 0; i < pockets; i++) {
            float a = (angle + i * 360f / pockets) * Mth.DEG_TO_RAD, px = Mth.cos(a) * (rad + 0.8f), py = Mth.sin(a) * (rad + 0.8f);
            r.sprite("chrome");
            if (axis == 2) r.box(cx + px - .9f, cy + py - .9f, cz - len / 2 - .6f, cx + px + .9f, cy + py + .9f, cz + len / 2 + .6f);
            else if (axis == 0) r.box(cx - len / 2 - .6f, cy + px - .9f, cz + py - .9f, cx + len / 2 + .6f, cy + px + .9f, cz + py + .9f);
            else r.box(cx + px - .9f, cy - len / 2 - .6f, cz + py - .9f, cx + px + .9f, cy + len / 2 + .6f, cz + py + .9f);
        }
        r.noTint();
    }

    // =============================================================== drill-tap center: open C-frame, quill pecking, umbrella tool carousel
    static final class DrillTap implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("shops");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                boolean o = be.animActive();
                float s = t(be, pt);
                MeshDraw.part(r, mm, far, "dt");
                r.push().translate(o ? 2.5f * Mth.sin(s * 1.3f) : 0, 0, o ? 1.5f * Mth.sin(s * 2.1f) : 0);
                MeshDraw.part(r, mm, far, "dt_table");
                stock(r, be, 13, 15.8f, 19, 19, 19.4f, 24);
                r.pop();
                MeshDraw.moved(r, mm, far, "dt_quill", 0, 3 - (o ? Math.abs(Mth.sin(s * 4f)) * 3.4f : 0), 0);
                r.push().translate(26, 0, 16).rotate(1, o ? s * 30 % 360 : 0, 0, 0, 0).translate(-26, 0, -16);
                MeshDraw.part(r, mm, far, "dt_car");
                r.pop();
                r.sprite("control_screen").glow(true).box(24, 15.4f, 32.9f, 30.2f, 24.4f, 33.1f, 8).glow(false);
                MachineModels.lightStack(r, be, 4, 27.4f, 5);
                MeshDraw.part(r, mm, far, "dt_glass");
                return;
            }
            boolean on = be.animActive();
            float tx = on ? 2.5f * Mth.sin(t(be, pt) * 1.3f) : 0, tz = on ? 1.5f * Mth.sin(t(be, pt) * 2.1f) : 0;
            float peck = on ? Math.abs(Mth.sin(t(be, pt) * 4f)) * 4 : 0;
            r.sprite("rubber_black").noTint().box(2, 0, 3, 30, 1.5f, 31);
            r.sprite("paint_light").noTint().box(2, 1.5f, 3, 30, 11, 31);
            r.sprite("paint_blue").noTint().box(2, 9.5f, 31 - .1f, 30, 11, 31.25f, 8);
            // C-frame column and head
            r.sprite("paint_light").noTint().box(9, 11, 3, 23, 30, 11);
            r.sprite("paint_dark").noTint().box(7, 24, 8, 25, 31, 22);
            // table on cross slides
            r.sprite("cast_iron").noTint().box(5, 11, 14, 27, 12.5f, 29);
            r.push().translate(tx, 0, tz);
            r.sprite("cast_iron").box(7, 12.5f, 15, 25, 14, 28);
            r.sprite("paint_dark").box(11, 14, 18, 21, 17, 25);
            stock(r, be, 13, 17, 19, 19, 19.5f, 24);
            r.pop();
            // quill + drill/tap
            r.sprite("chrome").noTint().cylinder(1, 16, 22 - peck * .4f, 16, 2.4f, 4, 8);
            r.sprite("steel_bare").cylinder(1, 16, 19.5f - peck, 16, .45f, 5, 6);
            // umbrella carousel on the right of the head
            drum(r, 1, 26, 28, 16, 4.2f, 1.6f, 6, on ? t(be, pt) * 30 % 360 : 0);
            r.sprite("paint_dark").noTint().box(24, 25, 15, 28, 27, 17);
            // splash guard: sliding glass, open at the top
            r.sprite("glass").tint(0xFF9FC4DC).box(4, 12.5f, 30.4f, 28, 22, 30.8f);
            r.sprite("paint_dark").noTint().box(4, 12.5f, 30.2f, 5, 22, 31).box(27, 12.5f, 30.2f, 28, 22, 31);
            pendant(r, 24.5f, 11, 25);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{16, 19.5f, 21}; }
    }

    // =============================================================== 50-taper machining center: big enclosure, side tool magazine
    static final class Mill50 implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            Mesh m = MeshDraw.pick("mill50");
            if (m != null) { mesh(be, r, m, pt); return; }
            enclosure(r, 3, 4, 61, 46, 52, 14, 46, 4);
            floorOf(r, 7, 5, 57, 45, 14);
            float tx = on ? 4 * Mth.sin(t(be, pt) * 0.9f) : 0, tz = on ? 3 * Mth.sin(t(be, pt) * 1.9f) : 0;
            r.sprite("cast_iron").noTint().box(18, 15, 10, 46, 18, 40);
            r.push().translate(tx, 0, tz);
            r.sprite("cast_iron").box(22, 18, 14, 42, 20, 36);
            r.sprite("paint_dark").box(26, 20, 18, 38, 24, 32);
            stock(r, be, 28, 24, 20, 36, 28, 30);
            r.pop();
            // column + spindle head
            r.sprite("paint_dark").noTint().box(26, 15, 5, 38, 50, 14);
            float hy = on ? 33 + 2 * Mth.sin(t(be, pt) * 3f) : 36;
            r.sprite("paint_light").noTint().box(24, hy, 8, 40, hy + 12, 30);
            r.sprite("chrome").cylinder(1, 32, hy - 1, 25, 3.4f, 3, 10);
            r.sprite("steel_bare").cylinder(1, 32, hy - 5, 25, .9f, 7, 8);
            // tool magazine drum on the left side, outside the cabinet
            r.sprite("paint_dark").noTint().box(2, 52, 14, 8, 53.5f, 30);
            r.sprite("paint_light").noTint().box(0, 48, 20, 4, 52, 24);
            drum(r, 2, 7, 53, 22, 8.5f, 4, 14, on ? t(be, pt) * 14 % 360 : 0);
            pendant(r, 55, 14, 47);
            r.sprite("paint_yellow").noTint().box(3, 46, 4, 61, 47, 5);
            MachineModels.lightStack(r, be, 56, 52, 8);
        }
        private void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : t(be, pt);
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            r.push().translate(on ? 4 * Mth.sin(t * 0.9f) : 0, 0, on ? 3 * Mth.sin(t * 1.9f) : 0);
            MeshDraw.part(r, m, far, "table");
            stock(r, be, 28, 21.4f, 20.5f, 36, 27, 29.5f);
            r.pop();
            r.push().translate(0, on ? -3 + 2 * Mth.sin(t * 3f) : 0, 0);
            MeshDraw.part(r, m, far, "head");
            MeshDraw.spun(r, m, far, "spindle", 1, on ? t * 2400 % 360 : 0, 32, 0, 25);
            r.pop();
            MeshDraw.spun(r, m, far, "drum", 2, on ? t * 14 % 360 : 0, 7, 53, 22);
            pendantScreen(r, 55, 14, 47);
            MeshDraw.part(r, m, far, "glass");
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{32, 28, 25}; }
    }

    // =============================================================== 5-axis: trunnion cradle visible behind a big window
    static final class FiveAxis implements MachineModel {
        final boolean large;
        FiveAxis(boolean large) { this.large = large; }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            float k = large ? 2 : 1;
            float X0 = 2 * k, X1 = 30 * k, Z0 = 3 * k, Z1 = 31 * k, H = 30 * k;
            Mesh m = MeshDraw.pick(large ? "five_large" : "five_axis_small");
            if (m != null) { if (large) mesh(be, r, m, pt); else small(be, r, m, pt); return; }
            enclosure(r, X0, Z0, X1, Z1, H, 8 * k, 26 * k, 3 * k);
            floorOf(r, X0 + 3 * k, Z0 + 1, X1 - 3 * k, Z1 - 2, 8 * k);
            float cx = 16 * k, cz = 17 * k;
            r.sprite("cast_iron").noTint().box(cx - 11 * k, 9 * k, cz - 6 * k, cx + 11 * k, 11 * k, cz + 6 * k);
            r.sprite("paint_light").noTint().box(cx - 11 * k, 11 * k, cz - 3 * k, cx - 8 * k, 20 * k, cz + 3 * k).box(cx + 8 * k, 11 * k, cz - 3 * k, cx + 11 * k, 20 * k, cz + 3 * k);
            r.sprite("paint_blue").noTint().box(cx - 11 * k, 17 * k, cz - 3 * k - .1f, cx - 8 * k, 18 * k, cz + 3 * k + .1f, 3).box(cx + 8 * k, 17 * k, cz - 3 * k - .1f, cx + 11 * k, 18 * k, cz + 3 * k + .1f, 3);
            float tilt = on ? Mth.sin(t(be, pt) * 0.8f) * 35 : 12;
            r.push().rotate(2, tilt, cx, 16 * k, cz);
            r.sprite("cast_iron").noTint().cylinder(0, cx, 16 * k, cz, 1.6f * k, 18 * k, 8);
            r.sprite("paint_dark").box(cx - 7 * k, 14.5f * k, cz - 5 * k, cx + 7 * k, 16 * k, cz + 5 * k);
            float c = on ? t(be, pt) * 40 % 360 : 0;
            r.push().rotate(1, c, cx, 0, cz);
            r.sprite("chrome").cylinder(1, cx, 16.6f * k, cz, 4.5f * k, 1.2f * k, 14);
            r.sprite("paint_dark").box(cx - 2.2f * k, 17.2f * k, cz - 2.2f * k, cx + 2.2f * k, 18.2f * k, cz + 2.2f * k);
            r.sprite(metal(be)).noTint().cylinder(1, cx, 19.5f * k, cz, 2f * k, 2.6f * k, 10);
            r.pop(); r.pop();
            // spindle head from the top
            r.sprite("paint_dark").noTint().box(cx - 4 * k, 22 * k, Z0 + 2, cx + 4 * k, H - 1, cz + 5 * k);
            r.sprite("chrome").noTint().cylinder(1, cx, 21 * k, cz, 2f * k, 3, 8);
            r.sprite("steel_bare").cylinder(1, cx, 19.6f * k, cz, .5f * k, 2.4f * k, 6);
            if (large) {
                // pallet changer and tool drum on the left, bigger window step
                r.sprite("paint_dark").noTint().box(-6, 0, 18, X0, 12, 46);
                r.sprite("chrome").cylinder(1, -2, 12.6f, 32, 6.5f, 1.2f, 14);
                r.sprite("paint_blue").noTint().box(-6, 11, 18, X0, 12, 46, 2);
                drum(r, 2, 16 * k, H + 4, Z0 + 8, 6f, 4, 12, on ? t(be, pt) * 14 % 360 : 0);
            } else {
                r.sprite("paint_blue").noTint().box(X0, H, Z0, X1, H + 2, Z1, 2);
            }
            pendant(r, X1 - 7 * k, 8 * k - 1, Z1 + .5f);
            MachineModels.lightStack(r, be, X1 - 4, H + (large ? 8 : 1), Z0 + 6);
        }
        private void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : t(be, pt);
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            r.push().rotate(2, on ? Mth.sin(t * 0.8f) * 35 : 12, 32, 32, 34);
            MeshDraw.part(r, m, far, "cradle");
            r.push().rotate(1, on ? t * 40 % 360 : 0, 32, 0, 34);
            MeshDraw.part(r, m, far, "platter");
            r.sprite(metal(be)).noTint().cylinder(1, 32, 39, 34, 3.4f, 5.2f, 16);
            r.pop().pop();
            MeshDraw.spun(r, m, far, "spindle", 1, on ? t * 2400 % 360 : 0, 32, 0, 34);
            MeshDraw.spun(r, m, far, "drum", 2, on ? t * 14 % 360 : 0, 32, 66, 14);
            pendantScreen(r, 46, 15, 62.5f);
            MeshDraw.part(r, m, far, "glass");
            MeshDebug.drawn(start);
        }
        /** tools/mesh/enclosures.py "five_axis_small". */
        private void small(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : t(be, pt);
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            r.push().rotate(2, on ? Mth.sin(t * 0.8f) * 35 : 12, 16, 16, 17);
            MeshDraw.part(r, m, far, "cradle");
            r.push().rotate(1, on ? t * 40 % 360 : 0, 16, 0, 17);
            MeshDraw.part(r, m, far, "platter");
            r.sprite(metal(be)).noTint().cylinder(1, 16, 19.7f, 17, 2, 2.6f, 12);
            r.pop().pop();
            MeshDraw.spun(r, m, far, "spindle", 1, on ? t * 2400 % 360 : 0, 16, 0, 17);
            pendantScreen(r, 23, 7, 28.6f);
            MeshDraw.part(r, m, far, "glass");
            r.noTint();
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { float k = large ? 2 : 1; return new float[]{16 * k, 20 * k, 17 * k}; }
    }

    // =============================================================== wire EDM: water tank, upper+lower guides, wire spool and take-up
    static final class WireEdm implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            float wx = on ? 3 * Mth.sin(t(be, pt) * 1.7f) : 0, wz = on ? 2 * Mth.sin(t(be, pt) * 2.9f) : 0;
            Mesh m = MeshDraw.pick("wire_edm");
            if (m != null) { mesh(be, r, m, pt); return; }
            r.sprite("rubber_black").noTint().box(1, 0, 2, 31, 1.5f, 31);
            r.sprite("paint_light").noTint().box(1, 1.5f, 2, 25, 12, 31);
            r.sprite("paint_blue").noTint().box(1, 10, 31 - .1f, 25, 11.5f, 31.25f, 8);
            // work tank with water
            r.sprite("steel_bare").noTint().box(3, 12, 8, 23, 13, 29);
            r.sprite("glass").tint(WATER).box(3, 13, 8, 23, 22, 9).box(3, 13, 28, 23, 22, 29).box(3, 13, 9, 4, 22, 28).box(22, 13, 9, 23, 22, 28);
            r.sprite("glass").tint(0xFF2F78C8).box(4, 13, 9, 22, 18, 28);
            r.sprite("paint_dark").noTint().box(3, 21.5f, 8, 23, 22.5f, 9).box(3, 21.5f, 28, 23, 22.5f, 29);
            // workpiece moving on the table in the water
            r.push().translate(wx, 0, wz);
            r.sprite("cast_iron").noTint().box(8, 13, 14, 18, 14, 24);
            stock(r, be, 10, 14, 16, 16, 17.5f, 22);
            r.pop();
            // column, upper arm with the wire head
            r.sprite("paint_light").noTint().box(1, 12, 2, 8, 31, 9);
            r.sprite("paint_light").noTint().box(1, 25, 2, 25, 31, 10).box(11, 22, 10, 19, 31, 24);
            r.sprite("paint_blue").noTint().box(1, 24, 2, 8, 25, 9.2f, 2);
            r.sprite("chrome").noTint().box(12.2f, 20.6f, 18, 13.8f, 22, 19.4f);               // upper guide
            r.sprite("chrome").noTint().box(12.2f, 14, 18, 13.8f, 15, 19.4f);                   // lower guide, in the tank
            // the wire itself, in a straight vertical run through the part
            r.push().translate(wx * 0, 0, 0);
            r.sprite("steel_bare").noTint().cylinder(1, 13, 17.8f, 18.7f, .22f, 7, 4);
            r.pop();
            if (on) r.sprite("flame").glow(true).tint(0xFFFFF0A0).box(12.4f, 16.5f, 18.1f, 13.6f, 17.5f, 19.3f).glow(false);
            // wire spool on top, take-up bin on the left
            float a = on ? t(be, pt) * 80 : 0;
            r.push().rotate(2, a, 5, 28, 8);
            r.sprite("copper_coil").noTint().cylinder(2, 5, 28, 8, 3.4f, 3, 12);
            r.pop();
            r.sprite("steel_bare").noTint().box(5, 24.6f, 7.2f, 6, 28, 8.8f);
            r.sprite("paint_dark").noTint().box(8, 28.6f, 7, 14, 29.3f, 9).box(13.4f, 22, 17.5f, 14.4f, 29.3f, 20);
            r.sprite("paint_dark").noTint().box(1, 1.5f, 31, 9, 8, 33);
            // dielectric reservoir on the right, water level visible
            r.sprite("paint_dark").noTint().box(25, 1, 3, 31, 15, 16);
            r.sprite("glass").tint(WATER).box(25.5f, 4, 3.5f, 30.5f, 13, 15.5f);
            r.sprite("paint_dark").noTint().box(25, 1, 17, 31, 20, 31);
            r.sprite("control_panel").box(25.5f, 8, 31, 30.5f, 17, 31.2f, 8);
            pendant(r, 25.5f, 20, 24);
            r.noTint();
        }
        /** tools/mesh/enclosures.py "wire_edm"; water, work and spark stay drawn here. */
        private void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : t(be, pt);
            float wx = on ? 3 * Mth.sin(t * 1.7f) : 0, wz = on ? 2 * Mth.sin(t * 2.9f) : 0;
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            MeshDraw.moved(r, m, far, "work", wx, 0, wz);
            r.push().translate(wx, 0, wz);
            stock(r, be, 10, 14.6f, 16, 16, 17.5f, 22);
            r.pop();
            if (on) r.sprite("flame").glow(true).tint(0xFFFFF0A0).box(12.4f, 16.5f, 18.1f, 13.6f, 17.5f, 19.3f).glow(false);
            MeshDraw.spun(r, m, far, "spool", 2, on ? t * 80 % 360 : 0, 5, 28, 11);
            r.sprite("glass").tint(WATER).box(4, 14, 8.6f, 22, 20.5f, 9).box(4, 14, 28, 22, 20.5f, 28.4f).box(3.4f, 14, 9, 3.8f, 20.5f, 28)
                    .box(22.2f, 14, 9, 22.6f, 20.5f, 28).box(4, 19.6f, 9, 22, 20, 28);
            pendantScreen(r, 24.6f, 15, 24);
            r.noTint();
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{13, 17.5f, 18.7f}; }
        @Override public int effect() { return 1; }
    }

    // =============================================================== sinker EDM: tall ram head over a dielectric tank
    static final class SinkerEdm implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            float dip = on ? 0.5f + 0.5f * Mth.sin(t(be, pt) * 3f) : 0;
            Mesh m = MeshDraw.pick("sinker_edm");
            if (m != null) { mesh(be, r, m, pt); return; }
            r.sprite("rubber_black").noTint().box(2, 0, 2, 30, 1.5f, 31);
            r.sprite("paint_light").noTint().box(2, 1.5f, 2, 30, 10, 31);
            r.sprite("paint_blue").noTint().box(2, 8.5f, 31 - .1f, 30, 10, 31.25f, 8);
            // open work tank, raised walls, oil level
            r.sprite("paint_dark").noTint().box(4, 10, 9, 24, 12, 29);
            r.sprite("glass").tint(0xFFC8A040).box(4, 12, 9, 24, 21, 10).box(4, 12, 28, 24, 21, 29).box(4, 12, 10, 5, 21, 28).box(23, 12, 10, 24, 21, 28);
            r.sprite("glass").tint(0xFFB8903A).box(5, 12, 10, 23, 17, 28);
            stock(r, be, 9, 12, 16, 19, 15, 24);
            // column at the back and the ram head
            r.sprite("paint_light").noTint().box(6, 10, 2, 22, 33, 9);
            r.sprite("paint_blue").noTint().box(6, 31, 2, 22, 32, 9.2f, 2);
            r.sprite("cast_iron").noTint().box(7, 22, 8, 21, 31, 24);
            r.sprite("paint_dark").noTint().box(11, 19 - dip * 5 + 6, 14, 17, 22 + 6 - dip * 5, 20);
            r.sprite("chrome").noTint().box(13, 16 - dip * 5 + 2, 16, 15, 19 - dip * 5 + 5, 18);
            r.sprite("copper_coil").noTint().box(12.5f, 15.5f - dip * 5 + 1, 15.5f, 15.5f, 18.2f - dip * 5 + 1, 18.5f);
            if (on && dip > 0.6f) r.sprite("flame").glow(true).tint(0xFFFFE090).box(11, 15, 15, 17, 15.8f, 19).glow(false);
            // oil reservoir and generator on the right
            r.sprite("paint_dark").noTint().box(24, 1, 3, 30, 20, 10);
            r.sprite("glass").tint(0xFFC8A040).box(24.5f, 3, 3.5f, 29.5f, 15, 9.5f);
            r.sprite("paint_light").noTint().box(24, 1, 12, 30, 26, 30);
            r.sprite("control_panel").box(24.5f, 10, 30, 29.5f, 19, 30.2f, 8);
            pendant(r, 25, 26, 20);
            r.noTint();
        }
        /** tools/mesh/enclosures.py "sinker_edm"; oil, work and spark stay drawn here. */
        private void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : t(be, pt);
            float dip = on ? 0.5f + 0.5f * Mth.sin(t * 3f) : 0;
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            MeshDraw.moved(r, m, far, "ram", 0, -dip * 5, 0);
            stock(r, be, 9, 12.6f, 16, 19, 15, 24);
            if (on && dip > 0.6f) r.sprite("flame").glow(true).tint(0xFFFFE090).box(11, 15, 15, 17, 15.8f, 19).glow(false);
            r.sprite("glass").tint(0xFFC8A040).box(5.2f, 12, 9.4f, 22.8f, 20, 9.8f).box(5.2f, 12, 28.2f, 22.8f, 20, 28.6f)
                    .box(4.4f, 12, 10, 4.8f, 20, 28).box(23.2f, 12, 10, 23.6f, 20, 28).box(5, 16.6f, 10, 23, 17, 28);
            pendantScreen(r, 24.6f, 14, 28.5f);
            r.noTint();
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{14, 17, 17}; }
        @Override public int effect() { return 1; }
    }

    // =============================================================== compact fiber laser: small cabinet with a tinted lid, exhaust duct
    static final class CompactLaser implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("shops");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                boolean o = be.animActive();
                float hx = 6 + (o ? .5f + .5f * Mth.sin(t(be, pt) * 1.4f) : .3f) * 16, hz = 5 + (o ? .5f + .5f * Mth.sin(t(be, pt) * 2.6f) : .5f) * 7;
                MeshDraw.part(r, mm, far, "cl");
                stock(r, be, 5, 9, 4, 23, 9.4f, 13);
                MeshDraw.moved(r, mm, far, "cl_beam", 0, 0, hz);
                MeshDraw.moved(r, mm, far, "cl_head", hx, 0, hz);
                if (o) r.sprite("flame").glow(true).tint(0xFFFFB060).box(hx - .4f, 9.4f, hz - .4f, hx + .4f, 9.9f, hz + .4f).glow(false).noTint();
                r.sprite("control_screen").glow(true).box(26.4f, 2.9f, 15.04f, 30.4f, 6.3f, 15.2f, 8).glow(false);
                MeshDraw.part(r, mm, far, "cl_lid");
                return;
            }
            boolean on = be.animActive();
            float u = on ? .5f + .5f * Mth.sin(t(be, pt) * 1.4f) : .3f, v = on ? .5f + .5f * Mth.sin(t(be, pt) * 2.6f) : .5f;
            r.sprite("rubber_black").noTint().box(1, 0, 1, 31, 1.5f, 15);
            r.sprite("paint_light").noTint().box(1, 1.5f, 1, 31, 8, 15);
            r.sprite("paint_blue").noTint().box(1, 6.5f, 15 - .1f, 31, 8, 15.25f, 8);
            r.sprite("steel_bare").noTint().box(3, 8, 3, 25, 9, 14);
            r.sprite(metal(be)).noTint().box(5, 9, 4, 23, 9.8f, 13);
            r.sprite("paint_dark").noTint().box(1, 8, 1, 3, 13, 15).box(25, 8, 1, 27, 13, 15);
            // gantry rail and laser head
            float hx = 6 + u * 16, hz = 5 + v * 7;
            r.sprite("paint_dark").noTint().box(3, 12, hz - 1.3f, 25, 13, hz + 1.3f);
            r.sprite("chrome").noTint().box(hx - 1.5f, 10, hz - 1.5f, hx + 1.5f, 12, hz + 1.5f);
            r.sprite("copper_coil").noTint().box(hx - .5f, 9.3f, hz - .5f, hx + .5f, 10, hz + .5f);
            if (on) r.sprite("flame").glow(true).tint(0xFFFFB060).box(hx - .6f, 9.6f, hz - .6f, hx + .6f, 10.2f, hz + .6f).glow(false);
            // tinted lid, hinged at the back
            r.sprite("glass").tint(0xFFE8A030).box(3, 13, 2, 25, 13.6f, 15);
            r.sprite("paint_dark").noTint().box(3, 13, 14.4f, 25, 14.2f, 15);
            // exhaust duct and chiller
            r.sprite("paint_dark").noTint().cylinder(1, 29, 14, 6, 1.9f, 12, 8);
            r.sprite("paint_light").noTint().box(27, 8, 1, 31, 13, 4);
            r.sprite("control_screen").glow(true).box(26.5f, 3, 15, 30.5f, 6, 15.2f, 8).glow(false);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            float u = be.animActive() ? .5f + .5f * Mth.sin(t(be, pt) * 1.4f) : .3f, v = be.animActive() ? .5f + .5f * Mth.sin(t(be, pt) * 2.6f) : .5f;
            return new float[]{6 + u * 16, 9.8f, 5 + v * 7};
        }
        @Override public int effect() { return 1; }
    }
}
