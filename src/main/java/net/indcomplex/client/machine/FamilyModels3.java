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
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.util.Mth;

final class FamilyModels3 {
    private FamilyModels3() {}

    static final int TOOLROOM = 0, GANG = 1, SWISS = 2, FIFTEEN = 3, BIG = 4;

    static final class Lathe implements MachineModel {
        final int style; final float W, D, H;
        float by, ay, az, chR, chLen, hsW, hsH, hsD, tailW, tailH, carLen, x0, x1;

        Lathe(int style, MachineType t) {
            this.style = style; W = 16f * t.w; D = 16f * t.d; H = 16f * t.h;
            switch (style) {
                case TOOLROOM -> { by = 11; ay = 20; az = 15; chR = 5; hsW = 9; hsH = 13; hsD = 18; tailW = 5; tailH = 8; carLen = 8; x0 = 2; x1 = W - 2; }
                case GANG -> { by = 9; ay = 18; az = 14; chR = 5.2f; hsW = 10; hsH = 13; hsD = 18; tailW = 4; tailH = 7; carLen = 8; x0 = 2; x1 = W - 2; }
                case SWISS -> { by = 9; ay = 19; az = 14; chR = 3.6f; hsW = 12; hsH = 11; hsD = 14; tailW = 0; tailH = 0; carLen = 6; x0 = 2; x1 = 40; }
                case FIFTEEN -> { by = 14; ay = 26; az = 24; chR = 7.5f; hsW = 13; hsH = 18; hsD = 26; tailW = 8; tailH = 12; carLen = 12; x0 = 5; x1 = W - 5; }
                default -> { by = 17; ay = 34; az = 30; chR = 14; hsW = 17; hsH = 26; hsD = 38; tailW = 11; tailH = 18; carLen = 16; x0 = 4; x1 = W - 4; }
            }
            chLen = style == BIG ? 6 : style == FIFTEEN ? 4 : 3;
        }

        float trav(MultiblockBlockEntity be, float pt) { return be.animActive() ? 0.5f + 0.5f * Mth.sin(be.animTime(pt) * 0.9f) : 0.25f; }
        float hsEnd() { return x0 + hsW + (style == SWISS ? 0 : 0); }
        float chFace() { return hsEnd() + chLen; }
        float tailStart() { return tailW > 0 ? x1 - tailW - 2 : x1 - 2; }
        float carX(MultiblockBlockEntity be, float pt) {
            float a = chFace() + 4, b = tailStart() - carLen - 4;
            return a + trav(be, pt) * Math.max(1, b - a);
        }

        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            if (style == TOOLROOM && MeshDraw.pick("shops") != null) return new float[]{15.5f + trav(be, pt) * 5, ay, az + chR * 0.42f};
            return new float[]{carX(be, pt) + carLen / 2, ay, az + chR * 0.45f};
        }

        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh m = switch (style) {
                case GANG -> MeshDraw.pick("gang_tool_lathe");
                case SWISS -> MeshDraw.pick("swiss_lathe");
                case FIFTEEN -> MeshDraw.pick("lathe_15");
                case BIG -> MeshDraw.pick("big_bore_lathe");
                default -> null;
            };
            if (m != null) { mesh(be, r, m, pt); return; }
            Mesh mm = style == TOOLROOM ? MeshDraw.pick("shops") : null;
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                float tool = 15.5f + trav(be, pt) * 5;
                MeshDraw.part(r, mm, far, "tl");
                r.push().translate(11, ay, az).rotate(0, be.animActive() ? be.animTime(pt) * 260f % 360 : 0, 0, 0, 0);
                MeshDraw.part(r, mm, far, "tl_chuck");
                r.pop();
                r.sprite(FamilyModels2.metal(be)).noTint().cylinder(0, 18, ay, az, chR * 0.42f, 8.4f, 12);
                MeshDraw.moved(r, mm, far, "tl_car", tool, 0, 0);
                r.sprite("control_screen").glow(true).box(20.8f, 14, 30.4f, 27.2f, 22.6f, 30.6f, 8).glow(false);
                MachineModels.lightStack(r, be, 27, 29.4f, 6);
                MeshDraw.part(r, mm, far, "tl_glass");
                return;
            }
            boolean on = be.animActive();
            float spin = on ? be.animTime(pt) * 260f : 0;
            float cx = carX(be, pt);
            float workR = chR * 0.42f;
            // ---- base / enclosure per size
            switch (style) {
                case TOOLROOM -> {
                    r.sprite("rubber_black").noTint().box(1, 0, 4, 5, 1, 28).box(W - 5, 0, 4, W - 1, 1, 28);
                    r.sprite("paint_light").noTint().box(2, 1, 6, 8, by, 26).box(W - 8, 1, 6, W - 2, by, 26);   // legs
                    r.sprite("steel_bare").noTint().box(8, 3, 8, W - 8, 4.5f, 24);                              // chip tray
                    r.sprite("paint_blue").noTint().box(2, by - 1.5f, 26 - .1f, 8, by, 26.25f, 8).box(W - 8, by - 1.5f, 26 - .1f, W - 2, by, 26.25f, 8);
                }
                case GANG -> {
                    r.sprite("rubber_black").noTint().box(1, 0, 3, W - 1, 1.5f, 29);
                    r.sprite("paint_light").noTint().box(2, 1.5f, 4, W - 2, by, 28);
                    r.sprite("paint_blue").noTint().box(2, by - 1.5f, 28 - .1f, W - 2, by, 28.25f, 8);
                    r.sprite("paint_light").noTint().box(2, by, 3, 4, 27, 28).box(W - 4, by, 3, W - 2, 27, 28).box(2, by, 3, W - 2, 27, 5)  // open front, back + sides
                            .box(2, 27, 3, W - 2, 30, 28);
                    r.sprite("paint_blue").noTint().box(2, 27, 28 - .1f, W - 2, 28.5f, 28.25f, 8);
                }
                case SWISS -> {
                    r.sprite("rubber_black").noTint().box(1, 0, 3, 42, 1.5f, 29);
                    r.sprite("paint_light").noTint().box(2, 1.5f, 4, 41, by, 28);
                    r.sprite("paint_blue").noTint().box(2, by - 1.5f, 28 - .1f, 41, by, 28.25f, 8);
                    r.sprite("paint_light").noTint().box(2, by, 4, 4, 27, 28).box(2, by, 4, 41, 27, 6).box(2, 27, 4, 41, 30, 28);
                    r.sprite("paint_blue").noTint().box(2, 27, 28 - .1f, 41, 28.5f, 28.25f, 8);
                    // short glass door on the left half only, the right half is the sliding headstock
                    r.sprite("glass").tint(0xFF9FC4DC).box(5, by, 27.4f, 20, 26, 27.8f);
                    r.sprite("paint_dark").noTint().box(5, by, 27.2f, 6, 26, 28).box(19, by, 27.2f, 20, 26, 28);
                }
                case FIFTEEN -> {
                    FamilyModels2.enclosure(r, 2, 4, W - 2, D - 2, H - 4, 12, 40, 4);
                    r.sprite("paint_dark").noTint().box(2, H - 4, 4, W - 2, H - 3, D - 2);
                    // turret drum on the roof, chip conveyor out of the right side, coolant tank
                    FamilyModels2.drum(r, 0, 20, H - 3 + 6, 24, 6, 5, 10, on ? be.animTime(pt) * 20 % 360 : 0);
                    r.sprite("steel_bare").noTint().box(W - 2, 5, 14, W + 0, 9, 34);
                    r.sprite("paint_dark").noTint().box(W - 8, 2, 38, W - 2, 10, 46);
                    r.sprite("paint_blue").noTint().box(W - 8, 7, 46 - .1f, W - 2, 8.2f, 46.25f, 8);
                }
                default -> {
                    r.sprite("rubber_black").noTint().box(1, 0, 10, 9, 1.5f, 42).box(W - 9, 0, 10, W - 1, 1.5f, 42);
                    r.sprite("paint_light").noTint().box(2, 1.5f, 12, 8, by, 40).box(W - 8, 1.5f, 12, W - 2, by, 40)           // heavy legs
                            .box(W / 2 - 3, 1.5f, 16, W / 2 + 3, by, 36);
                    r.sprite("paint_yellow").noTint().box(2, by - 2, 40 - .1f, 8, by, 40.25f, 8).box(W - 8, by - 2, 40 - .1f, W - 2, by, 40.25f, 8);
                    r.sprite("steel_bare").noTint().box(8, 4, 14, W - 8, 6, 38);
                    // chip pan in front
                    r.sprite("paint_dark").noTint().box(14, 1.5f, 42, W - 14, 5, 60).box(14, 5, 59, W - 14, 6, 60);
                    FamilyModels.hoist(r, be, pt, W - 4, H - 2);
                }
            }
            // ---- bed with ways (the real lathe skeleton)
            float bz0 = az - hsD / 2 + 1, bz1 = az + hsD / 2 + (style == BIG ? 6 : 2);
            r.sprite("cast_iron").noTint().box(x0, by - 3, bz0, x1, by, bz1);
            r.sprite("steel_bare").noTint().box(x0 + hsW, by, az - hsD * 0.3f, x1, by + 0.8f, az - hsD * 0.3f + 2.2f)
                    .box(x0 + hsW, by, az + hsD * 0.15f, x1, by + 0.8f, az + hsD * 0.15f + 2.2f);
            r.sprite("chrome").noTint().cylinder(0, (x0 + x1) / 2 + hsW / 2, by + 2.4f, bz1 - 1.5f, 0.7f, x1 - x0 - hsW, 6);
            if (style == SWISS) {
                float slide = on ? 3 * Mth.sin(be.animTime(pt) * 0.9f) : 0;      // headstock slides along the bar
                r.push().translate(slide, 0, 0);
                r.sprite("paint_light").noTint().box(x1 - hsW - 10, by, az - hsD / 2, x1 - 10, by + hsH, az + hsD / 2);
                r.sprite("paint_dark").noTint().box(x1 - hsW - 10, by + hsH, az - hsD / 2 + 2, x1 - 10, by + hsH + 2, az + hsD / 2 - 2);
                r.sprite("chrome").noTint().cylinder(0, x1 - 6, ay, az, 2.4f, 12, 10);                              // collet nose
                r.pop();
            } else {
                r.sprite("paint_light").noTint().box(x0, by, az - hsD / 2, hsEnd(), by + hsH, az + hsD / 2);
                r.sprite("paint_dark").noTint().box(x0, by + hsH, az - hsD / 2 + 2, hsEnd(), by + hsH + 2, az + hsD / 2 - 2);
                r.sprite("paint_dark").noTint().box(x0 + 2, by + 3, az + hsD / 2, x0 + 7, by + 7, az + hsD / 2 + 0.6f);   // gear cover plate
            }
            if (style != SWISS) {
                // chuck with turning jaws
                float fx = chFace();
                r.sprite("chrome").noTint().cylinder(0, hsEnd() + chLen / 2, ay, az, chR, chLen, style == BIG ? 8 : 12);
                r.push().rotate(0, spin, hsEnd(), ay, az);
                int jaws = style == BIG ? 4 : 3;
                for (int k = 0; k < jaws; k++) {
                    r.push().rotate(0, k * 360f / jaws, hsEnd(), ay, az);
                    r.sprite("paint_dark").noTint().box(fx, ay + workR + 0.4f, az - chR * 0.16f, fx + chR * 0.35f, ay + chR - 0.6f, az + chR * 0.16f);
                    r.pop();
                }
                r.pop();
                // workpiece
                float wl = tailStart() - fx - (tailW > 0 ? 3 : 0) - 1;
                if (style == GANG) wl = 14;
                r.sprite(FamilyModels2.metal(be)).noTint().cylinder(0, fx + wl / 2, ay, az, workR, wl, 10);
            } else {
                // guide bushing block at the left end of the work area, the bar runs through it, tools comb around it
                float slide = on ? 3 * Mth.sin(be.animTime(pt) * 0.9f) : 0;
                r.sprite("paint_dark").noTint().box(11, by, az - 6, 19, ay + 5, az + 6);
                r.sprite("chrome").noTint().cylinder(0, 20, ay, az, 2.6f, 3, 10);                                  // guide bushing
                r.sprite(FamilyModels2.metal(be)).noTint().cylinder(0, 20 + (x1 - 20 - 6 + slide) / 2, ay, az, workR, x1 - 26 + slide, 8);
                for (int k = 0; k < 4; k++) {                                                                      // tool comb
                    r.sprite("steel_bare").noTint().box(8 + k * 2.6f, ay - 3 + (k % 2) * 6, az + 3.5f + k * 0.4f, 9.4f + k * 2.6f, ay - 1.5f + (k % 2) * 6, az + 9);
                }
                // bar feeder on the right: tube, magazine, bar rack, yellow guard
                float adv = on ? be.animTime(pt) * 0.8f % 3 : 0;
                r.sprite("paint_dark").noTint().box(41, 2, 10, W - 1, 4, 24);
                r.sprite("chrome").noTint().cylinder(0, 41 + (W - 1 - 41) / 2, ay, az, 1.8f, W - 42, 10);
                r.sprite(FamilyModels2.metal(be)).noTint().cylinder(0, 41 + (W - 1 - 41) / 2 - adv, ay, az, 1.0f, W - 40, 8);
                r.sprite("paint_dark").noTint().box(44, 4, 10, 45, 17, 24).box(W - 6, 4, 10, W - 5, 17, 24);
                r.sprite("paint_yellow").noTint().box(47, 4, 11, W - 8, 8, 23);
                r.sprite("paint_light").noTint().box(41, 4, 12, 43, 15, 22);
            }
            // ---- carriage: saddle, cross slide, compound, tool post (gang: plate of tools instead)
            if (style == GANG) {
                float px = chFace() + 1;
                int sel = on ? (int) (be.animTime(pt) / 2 % 5) : 0;
                r.sprite("cast_iron").noTint().box(px, by, az + 3, W - 8, by + 2.5f, az + 12);
                r.sprite("paint_dark").noTint().box(px, by + 2.5f, az + 3, W - 8, by + 5, az + 11);
                for (int k = 0; k < 6; k++) {
                    float up = k == sel ? 1.5f : 0;
                    r.sprite("chrome").noTint().box(px + 2 + k * 5, by + 5, az + 3.5f, px + 4.5f + k * 5, by + 8 + up, az + 6);
                    r.sprite("steel_bare").noTint().box(px + 2.5f + k * 5, by + 8 + up, az + 3.5f, px + 4 + k * 5, ay - workR - 0.2f + 0f, az + 5.5f);
                }
            } else if (style != SWISS) {
                float sz = az + chR * 0.15f;
                r.sprite("paint_light").noTint().box(cx, by, sz - 2, cx + carLen, by + 3.5f, sz + hsD * 0.55f);          // saddle
                r.sprite("paint_dark").noTint().box(cx + 1, by + 3.5f, sz + 1, cx + carLen - 1, by + 5.5f, sz + hsD * 0.5f - 2);   // cross slide
                r.sprite("paint_blue").noTint().box(cx + 1, by + 3.5f, sz + hsD * 0.55f - 0.1f, cx + carLen - 1, by + 4.8f, sz + hsD * 0.55f + 0.2f, 8);
                float tz = az + workR + 1.4f;
                r.sprite("steel_bare").noTint().box(cx + carLen / 2 - 1.8f, by + 5.5f, tz - 1.5f, cx + carLen / 2 + 1.8f, ay + 1.5f, tz + 3.5f);    // tool post
                r.sprite("chrome").noTint().box(cx + carLen / 2 - 0.6f, ay - 0.6f, az + workR - 0.2f, cx + carLen / 2 + 0.6f, ay + 0.3f, tz + 0.6f);   // insert
            } else {
                r.sprite("steel_bare").noTint().box(cx - 6 + 6, ay - 0.6f, az + 1, cx + 2, ay + 0.3f, az + workR + 0.2f);
            }
            // ---- tailstock (barrel + live centre)
            if (tailW > 0) {
                float tx0 = tailStart();
                r.sprite("paint_light").noTint().box(tx0, by, az - 4, tx0 + tailW, by + tailH, az + 5);
                r.sprite("paint_dark").noTint().box(tx0, by + tailH, az - 3, tx0 + tailW, by + tailH + 1.4f, az + 4);
                r.sprite("chrome").noTint().cylinder(0, tx0 - 1.5f, ay, az, 1.6f + chR * 0.06f, 4, 8);
                r.sprite("steel_bare").noTint().cylinder(0, tx0 - 4, ay, az, 0.7f, 2, 6);
                r.sprite("paint_dark").noTint().box(tx0 + tailW - 1, ay - 1.4f, az - 1.4f, tx0 + tailW + 1.8f, ay + 1.4f, az + 1.4f);   // handwheel
            }
            // ---- style extras
            switch (style) {
                case TOOLROOM -> {
                    r.sprite("glass").tint(0xFF9FC4DC).box(10, by + 5, 26.6f, 26, by + 17, 27f);
                    r.sprite("paint_dark").noTint().box(10, by + 5, 26.4f, 11, by + 17, 27.2f).box(25, by + 5, 26.4f, 26, by + 17, 27.2f).box(10, by + 17, 26.4f, 26, by + 18, 27.2f);
                    FamilyModels2.pendant(r, W - 12, by + 1, 26);
                }
                case GANG -> {
                    r.sprite("glass").tint(0xFF9FC4DC).box(5, by + 4, 28.2f, W - 5, 26, 28.6f);
                    r.sprite("paint_dark").noTint().box(5, by + 4, 28, 6, 26, 28.8f).box(W - 6, by + 4, 28, W - 5, 26, 28.8f);
                    FamilyModels2.pendant(r, W - 4, 4, 22);
                }
                case SWISS -> FamilyModels2.pendant(r, 35, by + 0.5f, 28);
                case FIFTEEN -> {
                    FamilyModels2.pendant(r, W - 2, 8, 36);
                    r.sprite("steel_bare").noTint().box(20, 33, 14, 44, 34, 18);   // work light bar
                }
                default -> {
                    // steady rest holding the work, 4-jaw look
                    float sx = (chFace() + tailStart()) / 2 + 4;
                    r.sprite("paint_dark").noTint().box(sx, by, az - 13, sx + 4, by + 3, az + 14).box(sx, ay - 11, az - 3, sx + 4, ay + 11, az + 3);
                    r.sprite("chrome").noTint().cylinder(0, sx + 2, ay, az, 3.4f, 4, 10);
                    r.sprite("paint_blue").noTint().box(chFace() + 2, ay + 4, az + 24, chFace() + 7, ay + 8, az + 24.3f);
                    FamilyModels2.pendant(r, W - 18, by + 2, 52);
                }
            }
            r.noTint();
        }

        /** tools/mesh/enclosures.py: the same moving parts at the same places as the boxes above. */
        private void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : be.animTime(pt);
            float spin = on ? t * 260f % 360 : 0, slide = on ? 3 * Mth.sin(t * 0.9f) : 0;
            float cx = carX(be, pt), workR = chR * 0.42f, fx = chFace();
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            if (style != SWISS) {
                MeshDraw.spun(r, m, far, "chuck", 0, spin, hsEnd(), ay, az);
                float wl = style == GANG ? 14 : tailStart() - fx - 4;
                r.sprite(FamilyModels2.metal(be)).noTint().cylinder(0, fx + wl / 2, ay, az, workR, wl, 12);
            } else {
                MeshDraw.moved(r, m, far, "headstock", slide, 0, 0);
                r.sprite(FamilyModels2.metal(be)).noTint().cylinder(0, 20 + (x1 - 26 + slide) / 2, ay, az, workR, x1 - 26 + slide, 8);
            }
            if (style == GANG) {
                int sel = on ? (int) (t / 2 % 5) : 0;
                for (int k = 0; k < 6; k++) MeshDraw.moved(r, m, far, "tool", k * 4.6f, k == sel ? 1.5f : 0, 0);
                FamilyModels2.pendantScreen(r, 40.2f, 4, 29);
            } else {
                MeshDraw.moved(r, m, far, "carriage", cx - (chFace() + 4), 0, 0);
            }
            if (style == SWISS) FamilyModels2.pendantScreen(r, 35, 9.5f, 28);
            if (style == FIFTEEN) {
                MeshDraw.spun(r, m, far, "drum", 0, on ? t * 20 % 360 : 0, 37, 34.5f, 15);
                FamilyModels2.pendantScreen(r, 56, 14, 44.6f);
            }
            if (style == BIG) {
                MeshDraw.moved(r, m, far, "hoist", on ? 4 + 4 * Mth.sin(t * 6.2832f / 12) : 0, 0, 0);
                FamilyModels2.pendantScreen(r, 62, 19, 52);
            }
            MeshDraw.part(r, m, far, "glass");
            r.noTint();
            MeshDebug.drawn(start);
        }
    }
}
