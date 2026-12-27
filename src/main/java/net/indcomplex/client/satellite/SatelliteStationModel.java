/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.satellite;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

public final class SatelliteStationModel implements MachineModel {
    private static final float SX = 31, SZ = 34, FLOOR = 2.5f;
    /** When each step is on the satellite; the arm brings it just before. */
    private static final float[] STEP = {0.04f, 0.22f, 0.42f, 0.60f, 0.80f};

    @Override public int effect() { return 2; }   // no metal chips in a clean room

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        String id = "";
        boolean on = be.animActive(), done = false;
        float p = on ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0;
        if (be instanceof ProductionMachineBlockEntity m) {
            if (m.job() != null) id = path(m.job().output().get().getDefaultInstance());
            if (!on) for (int i = 0; i < m.inv.getSlots(); i++) {
                String s = path(m.inv.getStackInSlot(i));
                if (net.indcomplex.satellite.Satellites.is(s)) { id = s; done = true; break; }
            }
            if (!on && !done && m.progressTicks() > 0) p = be.animProgress(pt);   // held in the middle: it stays as far as it is
        }
        if (id.isEmpty()) id = "comms_satellite";
        if (MeshDebug.demo) { on = true; p = 0.7f; }
        cell(r, id, done ? 1 : p, on, done, be.animTime(pt));
    }

    private static String path(ItemStack s) { return s.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(); }

    static void cell(RenderCtx r, String id, float p, boolean on, boolean done, float time) {
        int build = done ? 5 : 0;
        if (!done) for (float s : STEP) if (p >= s) build++;
        room(r, on);
        // turntable with the stand
        r.sprite("paint_dark").noTint().cylinder(1, SX, FLOOR + 0.3f, SZ, 13.5f, 0.6f, 28);
        r.sprite("paint_yellow").cylinder(1, SX, FLOOR + 0.45f, SZ, 12.4f, 0.5f, 28);
        r.sprite("steel_bare").cylinder(1, SX, FLOOR + 0.6f, SZ, 11.8f, 0.5f, 28);
        r.push().translate(SX, FLOOR + 0.85f, SZ).rotate(1, on ? time * 5 % 360 : 0, 0, 0, 0);
        SatelliteModels.draw(r, id, build, 0, true);
        r.pop();
        shelf(r, build);
        testBench(r, on, build, p, done, time);
        arm(r, p, on, build);
        // operator's desk outside the glass
        r.sprite("paint_light").noTint().box(59, FLOOR, 57, 77, 15, 63).sprite("paint_dark").box(58.5f, 15, 56.5f, 77.5f, 16, 63.5f);
        r.sprite("vent_grille").box(61, 4, 63, 75, 8, 63.2f);
        r.sprite("paint_dark").box(66.5f, 16, 58.6f, 69.5f, 19, 59.6f).box(60, 19, 58.6f, 76, 30, 60);
        r.sprite("control_screen").glow(true).box(60.8f, 19.8f, 60, 75.2f, 29.2f, 60.15f, 8).glow(false);
        r.sprite("paint_white").box(63, 16, 60.6f, 73, 16.5f, 63).sprite("red_button").box(74.6f, 16, 61, 76.2f, 17, 62.6f);
        lamp(r, 77, 54, 61, on);
        r.noTint().glow(false);
    }

    private static void lamp(RenderCtx r, float x, float y, float z, boolean on) {
        r.sprite("paint_green").glow(on).tint(on ? 0xFF55FF55 : 0xFF335533).box(x - 0.9f, y - 2, z + 1, x + 0.9f, y, z + 2.6f);
        r.sprite("paint_yellow").glow(!on).tint(!on ? 0xFFFFC020 : 0xFF665010).box(x - 0.9f, y - 4.2f, z + 1, x + 0.9f, y - 2.2f, z + 2.6f);
        r.noTint().glow(false);
    }

    /** Raised floor, white frame, glass walls, strip curtain pushed aside, filter roof with lamps. */
    private static void room(RenderCtx r, boolean on) {
        r.sprite("paint_dark").noTint().box(0.5f, 0, 0.5f, 79.5f, 1.2f, 63.5f);
        r.sprite("paint_white").tint(0xFFE6EAEE).box(1, 1.2f, 1, 79, FLOOR, 63);
        r.sprite("paint_light").tint(0xFFC4CCD4);
        for (int i = 1; i < 5; i++) r.box(i * 16 - 0.15f, FLOOR, 1, i * 16 + 0.15f, FLOOR + 0.05f, 63);
        for (int i = 1; i < 4; i++) r.box(1, FLOOR, i * 16 - 0.15f, 79, FLOOR + 0.05f, i * 16 + 0.15f);
        r.sprite("warning_stripes").noTint().box(5, 0.6f, 63, 55, FLOOR + 0.08f, 63.6f);
        // posts and rails
        r.sprite("paint_white").tint(0xFFF4F6F8);
        for (float x : new float[]{1, 76.5f}) for (float z : new float[]{1, 60.5f}) r.box(x, FLOOR, z, x + 2.5f, 54, z + 2.5f);
        r.box(55, FLOOR, 60.5f, 57.5f, 54, 63).box(38.8f, FLOOR, 1, 41.2f, 54, 2.8f).box(1, FLOOR, 31, 2.8f, 54, 33).box(77.2f, FLOOR, 31, 79, 54, 33);
        r.box(1, 51, 1, 79, 54, 3).box(1, 51, 61, 79, 54, 63).box(1, 51, 3, 3, 54, 61).box(77, 51, 3, 79, 54, 61);
        // lower wall panels, sills
        r.sprite("paint_light").tint(0xFFDDE3E8).box(3.5f, FLOOR, 1.4f, 76.5f, 14, 2.4f).box(1.4f, FLOOR, 3.5f, 2.4f, 14, 60.5f).box(77.6f, FLOOR, 3.5f, 78.6f, 14, 60.5f);
        r.sprite("chrome").noTint().box(3.5f, 14, 1.2f, 76.5f, 14.8f, 2.8f).box(1.2f, 14, 3.5f, 2.8f, 14.8f, 60.5f).box(77.2f, 14, 3.5f, 78.8f, 14.8f, 60.5f);
        r.sprite("paint_blue").box(3.5f, 9.6f, 1.2f, 76.5f, 10.8f, 1.4f).box(1.2f, 9.6f, 3.5f, 1.4f, 10.8f, 60.5f).box(78.6f, 9.6f, 3.5f, 78.8f, 10.8f, 60.5f);
        r.sprite("vent_grille");                                                      // the air leaves low down
        for (int i = 0; i < 4; i++) r.box(7 + i * 18, 3.6f, 1.2f, 17 + i * 18, 7.6f, 1.45f).box(1.2f, 3.6f, 6 + i * 14, 1.45f, 7.6f, 14 + i * 14).box(78.55f, 3.6f, 6 + i * 14, 78.8f, 7.6f, 14 + i * 14);
        // roof: frame, lamps below, fan filter boxes above
        r.sprite("paint_white").tint(0xFFF4F6F8).box(0.6f, 54, 0.6f, 79.4f, 57, 63.4f);
        r.sprite("paint_blue").noTint().box(0.5f, 55, 63.4f, 79.5f, 56, 63.6f).box(0.5f, 55, 0.4f, 79.5f, 56, 0.6f).box(0.4f, 55, 0.5f, 0.6f, 56, 63.5f).box(79.4f, 55, 0.5f, 79.6f, 56, 63.5f);
        for (int i = 0; i < 3; i++) for (int k = 0; k < 2; k++) {
            float x = 4 + i * 25, z = 5 + k * 29;
            r.sprite("paint_light").tint(0xFFD6DCE2).box(x, 57, z, x + 22, 62, z + 25);
            r.sprite("paint_dark").noTint().cylinder(1, x + 11, 62.2f, z + 12.5f, 8.6f, 0.6f, 20);
            r.sprite("vent_grille").cylinder(1, x + 11, 62.6f, z + 12.5f, 7.8f, 0.4f, 20);
            r.sprite("steel_bare").cylinder(1, x + 11, 63, z + 12.5f, 1.6f, 0.6f, 12);
            for (int g = 0; g < 4; g++) { r.push().rotate(1, g * 45, x + 11, 0, z + 12.5f); r.box(x + 2.6f, 62.8f, z + 12.2f, x + 19.4f, 63.1f, z + 12.8f); r.pop(); }
            r.sprite("grating").box(x + 1, 53.6f, z + 1, x + 21, 54, z + 17);
            r.sprite("paint_white").glow(true).tint(0xFFFFFFFF).box(x + 1, 53.4f, z + 19, x + 21, 54, z + 23);
            r.glow(false);
        }
        // glass last
        r.sprite("glass").tint(0xFFD8F0FF).box(3.5f, 14.8f, 1.8f, 38.8f, 51, 2.1f).box(41.2f, 14.8f, 1.8f, 76.5f, 51, 2.1f)
                .box(1.8f, 14.8f, 3.5f, 2.1f, 51, 31).box(1.8f, 14.8f, 33, 2.1f, 51, 60.5f).box(77.9f, 14.8f, 3.5f, 78.2f, 51, 31).box(77.9f, 14.8f, 33, 78.2f, 51, 60.5f)
                .box(57.5f, FLOOR, 61.6f, 76.5f, 51, 61.9f);
        for (int i = 0; i < 6; i++) r.box(3.8f + i * 1.3f, FLOOR + 0.4f, 60.6f + (i % 2) * 1, 4.8f + i * 1.3f, 51, 60.9f + (i % 2) * 1);   // strip curtain, open
        r.noTint();
    }

    /** Back wall shelf: what is still to be fitted lies here and goes away step by step. */
    private static void shelf(RenderCtx r, int build) {
        r.sprite("chrome").noTint();
        for (float x : new float[]{5, 22.5f, 40}) r.box(x, FLOOR, 4, x + 0.8f, 34, 4.8f).box(x, FLOOR, 11, x + 0.8f, 34, 11.8f);
        for (float y : new float[]{9, 20, 31}) r.box(5, y, 4, 40.8f, y + 0.7f, 11.8f);
        r.sprite("paint_blue");
        for (int i = 0; i < 5; i++) r.box(6.4f + i * 6.8f, 9.7f, 5, 12 + i * 6.8f, 13, 11);
        r.sprite("paint_yellow");
        for (int i = 0; i < 3; i++) r.box(6.4f + i * 5, 31.7f, 5.4f, 10.4f + i * 5, 34, 10.6f);
        if (build < 2) { r.sprite("paint_dark").box(7, 20.7f, 5.4f, 12, 24, 10.4f); r.sprite("control_panel").box(13, 20.7f, 5.4f, 17, 23.6f, 10.4f); }
        if (build < 3) for (int i = 0; i < 3; i++) r.sprite("chrome").cylinder(1, 20 + i * 3.8f, 22.6f, 8, 1.7f, 3.8f, 12);
        if (build < 4) for (int i = 0; i < 2; i++) r.sprite("solar_array").box(24 + i * 0.9f, 31.7f, 5 + i, 38, 43.6f, 5.4f + i);
        if (build < 5) { r.sprite("paint_white").cone(1, 35.5f, 21.5f, 8, 1, 3.6f, 1.6f, 16); r.sprite("copper_coil").cylinder(1, 35.5f, 22, 8, 0.5f, 2.6f, 8); }
    }

    /** Test rack with screens on the right wall and the cable to the satellite while it is tested. */
    private static void testBench(RenderCtx r, boolean on, int build, float p, boolean done, float time) {
        r.sprite("paint_dark").noTint().box(66, FLOOR, 5, 77, 44, 22);
        r.sprite("paint_light").box(65.6f, FLOOR, 5.4f, 66, 43.6f, 21.6f, 0b010000);
        for (int i = 0; i < 3; i++) {
            float y = 8 + i * 11.5f;
            r.sprite("control_panel").box(65.2f, y, 6.4f, 65.7f, y + 3, 20.6f);
            r.sprite("control_screen").glow(on || done).box(65.2f, y + 3.8f, 6.4f, 65.6f, y + 10, 20.6f, 0b010000).glow(false);
        }
        boolean test = build == 5 && on;
        boolean ok = done || test && ((int) (time * 3) & 1) == 0;
        for (int i = 0; i < 5; i++) {
            boolean lit = done || on && i < build;
            r.sprite("paint_green").glow(lit).tint(lit ? 0xFF55FF66 : 0xFF2C4A30).box(65, 44.5f, 7 + i * 2.8f, 67, 46, 8.8f + i * 2.8f);
        }
        r.sprite("paint_red").glow(ok).tint(ok ? 0xFF66FF88 : 0xFF5A2222).box(69, 44, 12, 73, 46.6f, 15).noTint().glow(false);
        if (test) {
            r.sprite("rubber_black").cylinder(0, 54, FLOOR + 0.6f, 22.5f, 0.5f, 24, 8).cylinder(2, 42.2f, FLOOR + 0.6f, 26, 0.5f, 7, 8);
            r.sprite("copper_coil").cylinder(0, 54, FLOOR + 0.6f, 24, 0.4f, 24, 8);
        }
        // tool trolley
        r.sprite("paint_red").noTint().box(63, FLOOR + 2, 34, 75, 14, 42).sprite("chrome");
        for (int i = 0; i < 3; i++) r.box(62.7f, 6 + i * 3.4f, 36, 63, 6.6f + i * 3.4f, 40);
        r.sprite("rubber_black").box(62.6f, 14, 33.6f, 75.4f, 14.7f, 42.4f);
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) r.cylinder(0, 64.5f + x * 9, FLOOR + 1, 35.4f + z * 5.2f, 1, 1, 10);
        r.sprite("steel_bare").box(65, 14.7f, 36, 70, 15.3f, 36.8f).box(66, 14.7f, 39, 72, 15.2f, 39.6f);
    }

    /** White six-axis arm on a pedestal behind the turntable. It swings to the shelf for each part and back to the satellite. */
    private static void arm(RenderCtx r, float p, boolean on, int build) {
        float reach = 0;                                                             // 0 over the shelf, 1 at the satellite
        boolean holds = false;
        if (on) for (float s : STEP) {
            float d = p - s;
            if (d > -0.08f && d <= 0) { reach = Math.max(reach, 1 + d / 0.08f); holds = true; }
            else if (d > 0 && d < 0.07f) reach = Math.max(reach, 1 - Math.max(0, d - 0.03f) / 0.04f);
        }
        reach = reach * reach * (3 - 2 * reach);
        float bx = 52, bz = 15;
        r.sprite("paint_dark").noTint().cylinder(1, bx, FLOOR + 0.6f, bz, 5, 1.2f, 18);
        r.sprite("paint_white").tint(0xFFF4F6F8).cylinder(1, bx, FLOOR + 5.2f, bz, 3.6f, 8, 16);
        r.push().rotate(1, -104 + reach * 56, bx, 0, bz);                                // local +z = where it points
        r.translate(bx, FLOOR + 9.2f, bz);
        r.sprite("paint_blue").noTint().cylinder(1, 0, 0.8f, 0, 3.9f, 1.6f, 16);
        r.sprite("paint_white").tint(0xFFF4F6F8).box(-2.6f, 1.6f, -2.6f, 2.6f, 5, 2.6f);
        r.sprite("paint_blue").noTint().cylinder(0, 0, 5.4f, 0, 2.5f, 6.4f, 14);
        r.translate(0, 5.4f, 0);
        float a = -22 + reach * 50, b = 118 - reach * 38;
        r.push().rotate(0, a, 0, 0, 0);
        r.sprite("paint_white").tint(0xFFF4F6F8).box(-1.7f, 0, -1.7f, 1.7f, 19, 1.7f);
        r.sprite("rubber_black").noTint().cylinder(1, 2.1f, 9.5f, 0.4f, 0.4f, 17, 6);
        r.translate(0, 19, 0);
        r.sprite("paint_blue").cylinder(0, 0, 0, 0, 2.2f, 5.4f, 14);
        r.rotate(0, b, 0, 0, 0);
        r.sprite("paint_white").tint(0xFFF4F6F8).box(-1.3f, 0, -1.3f, 1.3f, 12.5f, 1.3f);
        r.sprite("steel_bare").noTint().cylinder(1, 0, 13, 0, 1.1f, 1.4f, 12);
        r.sprite("paint_dark").box(-1.8f, 13.6f, -0.5f, 1.8f, 14.4f, 0.5f).box(-1.8f, 14.4f, -0.4f, -1.2f, 16.2f, 0.4f).box(1.2f, 14.4f, -0.4f, 1.8f, 16.2f, 0.4f);
        if (holds) switch (build) {
            case 0 -> r.sprite("steel_bare").box(-3, 15.4f, -0.4f, 3, 16.4f, 0.4f);
            case 1 -> r.sprite("control_panel").box(-1.2f, 14.8f, -1.6f, 1.2f, 17.2f, 1.6f);
            case 2 -> r.sprite("chrome").cylinder(1, 0, 16, 0, 1.3f, 3, 12);
            case 3 -> r.sprite("solar_array").box(-3.6f, 15.4f, -0.2f, 3.6f, 22, 0.2f);
            default -> r.sprite("paint_white").cone(1, 0, 16, 0, 0.6f, 3, 1.4f, 16);
        }
        r.pop(); r.pop();
    }

    @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{SX, 22, SZ + 6}; }

    // ------------------------------------------------------------------ for the picture tool
    static void lookEmpty(RenderCtx r) { cell(r, "comms_satellite", 0, false, false, 0); }
    static void lookHalf(RenderCtx r) { cell(r, "gps_satellite", 0.57f, true, false, 0); }
    static void lookDone(RenderCtx r) { cell(r, "comms_satellite", 1, false, true, 0); }
}
