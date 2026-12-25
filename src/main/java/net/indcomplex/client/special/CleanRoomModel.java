/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.special;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;

/**
 * Pharma Clean Room, 6 x 5 x 4: glass room with a white frame and coved floor, filter units on the ceiling, an airlock
 * at the front and a steel line inside (mixing vessel, filler, capper, tray conveyor). The batch builds up on the output table.
 */
public final class CleanRoomModel implements MachineModel {
    private static final int FRONT = 8, BACK = 4, WEST = 16, EAST = 32;
    private static final int VIALS = 0, BLISTERS = 1, EQUIPMENT = 2;

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float p = on ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0, t = on ? be.animTime(pt) : 0;
        int kind = product(be);
        floor(r);
        backWall(r);
        r.push().translate(27, 0, 0); vessel(r, p, t, on); r.pop();   // back middle, seen over the line
        productLine(r);
        r.push().translate(-62, 0, 0); cabinet(r, on); r.pop();       // back left, behind the airlock
        bench(r);
        conveyor(r, t, kind);
        filler(r, t, on);
        capper(r, t, on);
        output(r, kind, p);
        frame(r);
        airlock(r, on);
        ceiling(r);
        screen(r, p, on);
        stack(r, on);
        glass(r);   // last, so the line shows through
    }

    @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return null; }
    @Override public int effect() { return 2; }

    private static int product(MultiblockBlockEntity be) {
        Job j = be instanceof ProductionMachineBlockEntity pm ? pm.job() : null;
        if (j == null) return VIALS;
        String id = j.id();
        for (String s : new String[]{"tablet_press", "blister_packer", "centrifuge", "chromatography", "bioreactor", "lyophilizer", "air_handler", "filling_line", "filter_bank"})
            if (id.contains(s)) return EQUIPMENT;
        return id.contains("painkiller") || id.contains("black_tar") || id.contains("trauma") ? BLISTERS : VIALS;
    }

    private static void floor(RenderCtx r) {
        r.sprite("concrete").noTint().box(1, 0, 1, 95, 1.6f, 79);
        r.sprite("paint_light").tint(0xFFC4DCE0).box(3.5f, 1.6f, 3.5f, 92.5f, 2.4f, 66.5f);
        // coved skirting
        r.sprite("paint_white").noTint();
        r.push().rotate(0, 45, 0, 2.4f, 7).box(7, 1.9f, 2.6f, 89, 2.4f, 7).pop();
        r.push().rotate(0, -45, 0, 2.4f, 63).box(34, 1.9f, 63, 89, 2.4f, 67.4f).pop();
        r.push().rotate(2, -45, 7, 2.4f, 0).box(2.6f, 1.9f, 7, 7, 2.4f, 63).pop();
        r.push().rotate(2, 45, 89, 2.4f, 0).box(89, 1.9f, 7, 93.4f, 2.4f, 63).pop();
        // yellow stand-off line round the line
        r.sprite("paint_yellow").noTint().box(7, 2.4f, 51, 62, 2.6f, 52.2f).box(62, 2.4f, 65, 90, 2.6f, 66).box(62, 2.4f, 52.2f, 63.2f, 2.6f, 66);
    }

    private static void backWall(RenderCtx r) {
        r.sprite("paint_white").noTint().box(4, 2, 2.5f, 92, 55, 3.6f);
        r.sprite("paint_light").noTint();
        for (float x : new float[]{26, 48, 70}) r.box(x, 9, 3.6f, x + 0.6f, 52, 4);
        r.sprite("vent_grille").noTint();
        for (float x : new float[]{32, 54, 76}) r.box(x, 6, 3.6f, x + 12, 13, 4.2f);
    }

    /** Stainless mixing vessel with agitator motor, level tube and the overhead product line to the filler. */
    private static void vessel(RenderCtx r, float p, float t, boolean on) {
        r.sprite("steel_bare").noTint();
        for (float x : new float[]{10, 24}) for (float z : new float[]{10, 24}) r.box(x, 2.4f, z, x + 2, 18, z + 2);
        r.sprite("chrome").noTint().cone(1, 18, 14, 18, 3, 10, 6, 14).cylinder(1, 18, 28, 18, 10, 22, 14);
        r.sprite("steel_bare").noTint().cylinder(1, 18, 21, 18, 10.5f, 1.4f, 14).cylinder(1, 18, 35, 18, 10.5f, 1.4f, 14);
        r.cylinder(1, 18, 40, 18, 10.8f, 2, 14);
        r.sprite("paint_blue").noTint().cylinder(1, 18, 44, 18, 4, 6, 10);
        r.sprite("paint_dark").noTint().cylinder(1, 18, 47.6f, 18, 4.4f, 1.2f, 10);
        r.push().rotate(1, t * 400, 18, 0, 18);
        r.sprite("paint_yellow").noTint().box(14, 48.2f, 17.2f, 22, 49, 18.8f);
        r.pop();
        // level tube: liquid drops as the batch is filled off
        float lv = 22 + (on ? 14 * (1 - 0.75f * p) : 12);
        r.sprite("paint_dark").noTint().box(19.6f, 20, 26.8f, 22.4f, 21.6f, 29).box(19.6f, 36.4f, 26.8f, 22.4f, 38, 29);
        r.sprite("paint_white").tint(0xFF48D0C0).box(20.3f, 21.6f, 27.4f, 21.7f, Math.min(36.4f, lv), 28.6f);
        r.noTint();
    }

    /** Product pipe from the vessel lid to the filler's header jar. */
    private static void productLine(RenderCtx r) {
        r.sprite("pipe_steel").noTint().box(40, 41, 19, 42, 46, 21).box(40, 44, 21, 42, 46, 37).box(40.2f, 43.5f, 35.2f, 41.8f, 44, 36.8f);
    }

    /** Freeze-dryer cabinet with portholes. */
    private static void cabinet(RenderCtx r, boolean on) {
        r.sprite("steel_bare").noTint().box(70, 2.4f, 5, 89, 40, 18);
        r.sprite("chrome").noTint().box(71, 8, 18, 79, 36, 18.8f).box(80, 8, 18, 88, 36, 18.8f);
        for (float x : new float[]{75, 84}) {
            r.sprite("paint_dark").noTint().cylinder(2, x, 28, 19, 3, 0.6f, 10);
            r.sprite("paint_white").glow(on).tint(on ? 0xFF90E8FF : 0xFF4A6470).cylinder(2, x, 28, 19.5f, 2.1f, 0.5f, 10);
            r.glow(false).noTint();
        }
        r.sprite("paint_dark").noTint().box(77.4f, 16, 18.8f, 78.4f, 22, 19.8f).box(80.6f, 16, 18.8f, 81.6f, 22, 19.8f);
    }

    /** Steel prep bench with reagent bottles, back right. */
    private static void bench(RenderCtx r) {
        r.sprite("steel_bare").noTint().box(64, 16, 5, 90, 18, 15);
        for (float x : new float[]{65, 87}) for (float z : new float[]{6, 12}) r.box(x, 2.4f, z, x + 2, 16, z + 2);
        int[] c = {0xFFB06A20, 0xFFE8EEF4, 0xFF4A90D8, 0xFFB06A20, 0xFFE8EEF4};
        for (int i = 0; i < 5; i++) {
            float x = 67 + i * 5;
            r.sprite("paint_white").tint(c[i]).cylinder(1, x, 21, 10, 1.8f, 6, 8);
            r.sprite("paint_dark").noTint().cylinder(1, x, 24.6f, 10, 1, 1.2f, 6);
        }
    }

    private static void conveyor(RenderCtx r, float t, int kind) {
        r.sprite("steel_bare").noTint();
        for (float x : new float[]{9, 34, 61}) for (float z : new float[]{35.5f, 44.5f}) r.box(x, 2.4f, z, x + 2, 16, z + 2);
        r.box(8, 16, 35, 64, 19, 47);
        r.sprite("rubber_black").noTint().box(9, 19, 36.2f, 63, 20, 45.8f);
        r.sprite("chrome").noTint().box(8, 19, 34.6f, 64, 22, 36).box(8, 19, 46, 64, 22, 47.4f);
        r.cylinder(2, 8, 18, 41, 2, 11, 8).cylinder(2, 64, 18, 41, 2, 11, 8);
        r.sprite("paint_dark").noTint();
        for (float x = 10 + (t * 8) % 6; x < 62; x += 6) r.box(x, 20, 36.4f, x + 0.8f, 20.2f, 45.6f);
        r.sprite("paint_blue").noTint().box(56, 10, 41, 63, 16, 46);   // drive motor under the frame
        for (int k = 0; k < 3; k++) tray(r, 10 + (k * 18 + 3 + t * 8) % 52, kind);
    }

    /** One tray on the belt; what is on it changes as it passes the filler (x 41) and the capper (x 55). */
    private static void tray(RenderCtx r, float x, int kind) {
        float c = x + 4.5f;
        boolean filled = c > 41, closed = c > 55;
        r.sprite("chrome").noTint().box(x, 20.2f, 37.4f, x + 9, 21, 44.6f);
        if (kind == EQUIPMENT) {
            r.sprite("steel_bare").noTint().cylinder(1, x + 2.6f, 22, 41, 2, 2, 8).box(x + 5, 21, 39, x + 8, 23, 43);
            return;
        }
        for (float dx : new float[]{2.4f, 6.6f}) for (float z : new float[]{39.2f, 42.8f}) {
            if (kind == BLISTERS) {
                r.sprite("paint_light").noTint().box(x + dx - 1.6f, 21, z - 1.4f, x + dx + 1.6f, 21.6f, z + 1.4f);
                if (filled) r.sprite(closed ? "chrome" : "paint_white").tint(closed ? 0xFFFFFFFF : 0xFFF07848).box(x + dx - 1.1f, 21.6f, z - 0.9f, x + dx + 1.1f, 22.3f, z + 0.9f);
            } else {
                r.sprite("paint_white").tint(filled ? 0xFF48D0C0 : 0xFFD8ECF4).cylinder(1, x + dx, 23, z, 1.3f, 4, 8);
                if (closed) r.sprite("paint_red").noTint().cylinder(1, x + dx, 25.6f, z, 1.0f, 1.2f, 8);
            }
        }
        r.noTint();
    }

    private static void gantry(RenderCtx r, float x0, float x1) {
        r.sprite("steel_bare").noTint();
        r.box(x0, 2.4f, 31.5f, x0 + 2, 34, 33.5f).box(x1 - 2, 2.4f, 31.5f, x1, 34, 33.5f);
        r.sprite("paint_white").noTint().box(x0 - 0.5f, 34, 31, x1 + 0.5f, 37.5f, 45);
        r.sprite("paint_blue").noTint().box(x0 + 0.5f, 34.6f, 45, x1 - 0.5f, 36.8f, 45.5f);
    }

    private static void filler(RenderCtx r, float t, boolean on) {
        gantry(r, 36, 46);
        float dip = on ? 2.5f * (0.5f + 0.5f * (float) Math.sin(t * 6)) : 0;
        for (float x : new float[]{39, 43}) for (float z : new float[]{39.2f, 42.8f}) {
            r.sprite("chrome").noTint().box(x - 0.4f, 28.5f - dip, z - 0.4f, x + 0.4f, 34, z + 0.4f);
            r.sprite("paint_dark").noTint().box(x - 0.8f, 31.5f, z - 0.8f, x + 0.8f, 33, z + 0.8f);
        }
        r.sprite("paint_white").tint(0xFF48D0C0).cylinder(1, 41, 40, 36, 2.6f, 5, 8);   // header jar
        r.noTint().sprite("paint_dark").cylinder(1, 41, 43, 36, 1.8f, 1, 8);
    }

    private static void capper(RenderCtx r, float t, boolean on) {
        gantry(r, 50, 60);
        float dip = on ? 2 * (0.5f + 0.5f * (float) Math.sin(t * 5 + 2)) : 0;
        r.sprite("chrome").noTint().box(54.2f, 30 - dip, 40.2f, 55.8f, 34, 41.8f);
        r.push().rotate(1, t * 500, 55, 0, 41);
        r.sprite("paint_dark").noTint().cylinder(1, 55, 29.2f - dip, 41, 3, 1.8f, 8);
        r.sprite("paint_yellow").noTint().box(51.6f, 30.1f - dip, 40.4f, 58.4f, 30.8f - dip, 41.6f);
        r.pop();
        r.sprite("paint_blue").noTint().cylinder(1, 55, 40.5f, 37, 3, 6, 10);   // cap bowl
        r.sprite("paint_red").noTint().cylinder(1, 55, 43.8f, 37, 2.4f, 0.8f, 10);
    }

    /** Output table at the front right: the batch (or the equipment skid) appears piece by piece with the job's progress. */
    private static void output(RenderCtx r, int kind, float p) {
        r.sprite("steel_bare").noTint().box(66, 17, 36, 89, 19, 62);
        for (float x : new float[]{67, 86}) for (float z : new float[]{37, 59}) r.box(x, 2.4f, z, x + 2, 17, z + 2);
        r.box(69, 8, 38, 86, 9, 59);
        if (kind == EQUIPMENT) { skid(r, p); return; }
        if (kind == BLISTERS) {
            r.sprite("paint_blue").noTint().box(68, 19, 39, 87, 19.6f, 60);
            int n = Math.round(p * 18);
            for (int i = 0; i < n; i++) {
                float x = 69 + (i % 3) * 6, z = 40 + (i / 3 % 2) * 10, y = 19.6f + (i / 6) * 2;
                r.sprite("chrome").noTint().box(x, y, z, x + 5, y + 1.2f, z + 8.5f);
                if (i + 6 >= n) {   // only the top pack of a stack shows its tablets
                    r.sprite("paint_white").tint(0xFFF07848);
                    for (int a = 0; a < 2; a++) for (int b = 0; b < 3; b++) r.box(x + 0.9f + a * 2.2f, y + 1.2f, z + 1 + b * 2.5f, x + 2.1f + a * 2.2f, y + 1.9f, z + 2.4f + b * 2.5f);
                    r.noTint();
                }
            }
            return;
        }
        r.sprite("paint_blue").noTint().box(68, 19, 39, 87, 20.5f, 60);
        int n = Math.round(p * 20);
        for (int i = 0; i < n; i++) {
            float x = 70 + (i % 4) * 5, z = 41.5f + (i / 4) * 4;
            r.sprite("paint_white").tint(0xFF48D0C0).cylinder(1, x, 23.5f, z, 1.6f, 6, 8);
            r.sprite("paint_white").tint(0xFFE4F2F8).cylinder(1, x, 27, z, 1.3f, 1, 8);
            r.sprite("paint_red").noTint().cylinder(1, x, 28.2f, z, 1.5f, 1.4f, 8);
        }
        r.noTint();
    }

    private static void skid(RenderCtx r, float p) {
        if (p > 0.02f) r.sprite("paint_dark").noTint().box(68, 19, 39, 87, 21, 60);
        if (p > 0.14f) { r.sprite("steel_bare").noTint(); for (float x : new float[]{69, 84.5f}) for (float z : new float[]{40, 57.5f}) r.box(x, 21, z, x + 1.5f, 33, z + 1.5f); }
        if (p > 0.30f) r.sprite("chrome").noTint().cylinder(1, 75, 27, 49, 5, 12, 12);
        if (p > 0.45f) r.sprite("chrome").noTint().cylinder(1, 75, 34, 49, 5.6f, 2, 12).sprite("steel_bare").cylinder(1, 75, 36, 49, 2, 2, 8);
        if (p > 0.58f) r.sprite("paint_blue").noTint().box(80.5f, 21, 44, 85.5f, 27, 54).sprite("paint_dark").cylinder(2, 83, 24, 55, 2, 2, 8);
        if (p > 0.72f) r.sprite("pipe_steel").noTint().box(79, 30, 48, 83, 31.4f, 49.4f).box(82, 27, 48, 83.4f, 30, 49.4f);
        if (p > 0.85f) r.sprite("paint_white").noTint().box(69.5f, 24, 56, 76, 32, 58).sprite("control_screen").glow(true).box(70.5f, 27, 58, 75, 31, 58.3f, FRONT).glow(false);
        if (p > 0.96f) r.sprite("steel_bare").noTint().box(68.5f, 33, 39.5f, 86.5f, 34.2f, 59.5f);
    }

    /** White frame: posts, kick rails, head rails and the ring beam under the ceiling. */
    private static void frame(RenderCtx r) {
        r.sprite("paint_white").noTint();
        for (float x : new float[]{2, 32, 62, 92}) r.box(x, 1.6f, 66, x + 2, 55, 68);
        for (float x : new float[]{2, 92}) r.box(x, 1.6f, 2, x + 2, 55, 4).box(x, 1.6f, 34, x + 2, 55, 36);
        for (float[] s : new float[][]{{4, 32}, {34, 62}, {64, 92}}) r.box(s[0], 1.6f, 66.4f, s[1], 7, 67.6f).box(s[0], 51, 66.4f, s[1], 55, 67.6f);
        for (float x : new float[]{2.4f, 92.4f}) for (float[] s : new float[][]{{4, 34}, {36, 66}}) r.box(x, 1.6f, s[0], x + 1.2f, 7, s[1]).box(x, 51, s[0], x + 1.2f, 55, s[1]);
        r.box(2, 55, 66, 94, 58, 68).box(2, 55, 2, 94, 58, 4).box(2, 55, 4, 4, 58, 66).box(92, 55, 4, 94, 58, 66);
    }

    /** Gowning airlock standing out from the front left, with the interlock lamp over its door. */
    private static void airlock(RenderCtx r, boolean on) {
        r.sprite("paint_light").tint(0xFF9AB8C0).box(8, 1.6f, 68, 28, 2.4f, 76);
        r.sprite("paint_white").noTint();
        for (float x : new float[]{6, 28}) r.box(x, 1.6f, 76, x + 2, 40, 78);
        for (float x : new float[]{6.4f, 28.4f}) r.box(x, 1.6f, 68, x + 1.2f, 6, 76);
        r.box(6, 40, 68, 30, 43, 78);                                  // roof
        r.box(8, 34, 76.4f, 28, 40, 77.6f);                            // header
        r.box(11, 1.6f, 76.2f, 12.6f, 34, 77.8f).box(23.4f, 1.6f, 76.2f, 25, 34, 77.8f);   // jambs
        r.sprite("paint_light").noTint().box(12.8f, 2.4f, 76.6f, 23.2f, 11, 77.4f).box(12.8f, 30, 76.6f, 23.2f, 33.8f, 77.4f);
        r.box(12.8f, 11, 76.6f, 14.2f, 30, 77.4f).box(21.8f, 11, 76.6f, 23.2f, 30, 77.4f);   // door leaf
        r.sprite("chrome").noTint().box(20.4f, 16, 77.4f, 21.4f, 24, 78.6f);
        // inner door in the room wall
        r.sprite("paint_light").noTint().box(11, 7, 66.8f, 12.4f, 34, 67.4f).box(23.6f, 7, 66.8f, 25, 34, 67.4f).box(11, 34, 66.8f, 25, 35.6f, 67.4f);
        r.sprite("paint_dark").noTint().box(14, 35.4f, 77.6f, 22, 39, 78.2f);
        r.sprite("paint_white").glow(true).tint(on ? 0xFFFF4040 : 0xFF40E060).box(15, 36.2f, 78.2f, 21, 38.2f, 78.5f);
        r.glow(false).noTint();
    }

    private static void ceiling(RenderCtx r) {
        r.sprite("paint_light").noTint().box(4, 55, 4, 92, 56.5f, 66);
        for (float x : new float[]{9, 38, 67}) for (float z : new float[]{9, 41}) {
            r.sprite("paint_white").noTint().box(x, 56.5f, z, x + 20, 60.5f, z + 20);
            r.sprite("vent_grille").noTint().box(x + 3, 60.5f, z + 3, x + 17, 61, z + 17);
            r.sprite("paint_white").glow(true).noTint().box(x + 1, 54, z + 8, x + 19, 55, z + 12);
            r.glow(false);
        }
        r.sprite("pipe_steel").noTint().cylinder(0, 48, 59.5f, 35, 3, 84, 10);
        for (float x : new float[]{19, 48, 77}) r.box(x - 2.5f, 57.5f, 29, x + 2.5f, 60, 41);
    }

    private static final int[] SEGMENTS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};

    /** HMI over the airlock: percentage in seven-segment digits and a progress bar. Drawn from boxes so it reads at a distance. */
    private static void screen(RenderCtx r, float p, boolean on) {
        r.push().translate(-31, 1, 0);
        r.sprite("paint_dark").noTint().box(37, 42, 67.6f, 61, 54, 69);
        r.sprite("paint_dark").glow(true).tint(0xFF203830).box(38, 43, 69, 60, 53, 69.4f, FRONT);
        int pct = (int) (p * 100);
        int col = on ? 0xFFFFC040 : 0xFF66FF99;
        r.sprite("paint_white").tint(col);
        float x = 51;
        int v = pct;
        do { digit(r, x, 45.5f, SEGMENTS[v % 10]); v /= 10; x -= 5; } while (v > 0);
        // percent sign
        r.box(55.6f, 50, 69.4f, 57, 51.4f, 69.7f).box(57.8f, 45.5f, 69.4f, 59.2f, 46.9f, 69.7f);
        r.push().rotate(2, -32, 57.4f, 48.4f, 0).box(57, 45.6f, 69.4f, 57.8f, 51.2f, 69.7f).pop();
        r.box(40, 43, 69.4f, 40 + Math.max(0.6f, 18 * p), 44.2f, 69.7f);
        r.glow(false).noTint();
        r.pop();
    }

    private static void digit(RenderCtx r, float x, float y, int s) {
        float z0 = 69.4f, z1 = 69.7f;
        if ((s & 1) != 0) r.box(x + 0.8f, y + 5.2f, z0, x + 2.8f, y + 6, z1);
        if ((s & 2) != 0) r.box(x + 2.8f, y + 3.4f, z0, x + 3.6f, y + 5.2f, z1);
        if ((s & 4) != 0) r.box(x + 2.8f, y + 0.8f, z0, x + 3.6f, y + 2.6f, z1);
        if ((s & 8) != 0) r.box(x + 0.8f, y, z0, x + 2.8f, y + 0.8f, z1);
        if ((s & 16) != 0) r.box(x, y + 0.8f, z0, x + 0.8f, y + 2.6f, z1);
        if ((s & 32) != 0) r.box(x, y + 3.4f, z0, x + 0.8f, y + 5.2f, z1);
        if ((s & 64) != 0) r.box(x + 0.8f, y + 2.6f, z0, x + 2.8f, y + 3.4f, z1);
    }

    private static void stack(RenderCtx r, boolean on) {
        r.sprite("paint_dark").noTint().box(87, 58, 65, 89, 59, 67);
        r.sprite("paint_green").glow(on).tint(on ? 0xFF55FF55 : 0xFF335533).box(86.5f, 59, 64.5f, 89.5f, 60.6f, 67.5f);
        r.sprite("paint_yellow").glow(!on).tint(!on ? 0xFFFFC020 : 0xFF665010).box(86.5f, 60.6f, 64.5f, 89.5f, 62.2f, 67.5f);
        r.sprite("paint_red").glow(false).tint(0xFF662222).box(86.5f, 62.2f, 64.5f, 89.5f, 63.8f, 67.5f);
        r.noTint();
    }

    /** Panes: outer face only, inset from the frame. */
    private static void glass(RenderCtx r) {
        r.sprite("glass").noTint();
        for (float[] s : new float[][]{{4, 32}, {34, 62}, {64, 92}}) r.box(s[0], 7, 66.9f, s[1], 51, 67.1f, FRONT);
        for (float[] s : new float[][]{{4, 34}, {36, 66}}) r.box(2.9f, 7, s[0], 3.1f, 51, s[1], WEST).box(92.9f, 7, s[0], 93.1f, 51, s[1], EAST);
        r.box(6.9f, 6, 68, 7.1f, 40, 76, WEST).box(28.9f, 6, 68, 29.1f, 40, 76, EAST);
        r.box(8, 2.4f, 76.9f, 11, 34, 77.1f, FRONT).box(25, 2.4f, 76.9f, 28, 34, 77.1f, FRONT).box(14.2f, 11, 76.9f, 21.8f, 30, 77.1f, FRONT);
    }
}
