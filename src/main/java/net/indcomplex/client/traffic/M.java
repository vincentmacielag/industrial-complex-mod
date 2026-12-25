/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.traffic;

import net.indcomplex.client.mesh.VehicleMeshes;
import net.indcomplex.client.model.RenderCtx;

/** Pixel-model helpers for the traffic vehicles (16 px = 1 block; x left+, y up, z forward+). */
final class M {
    private M() {}
    static final String PAINT = "paint_white", DARK = "paint_dark", CHROME = "chrome", STEEL = "steel_bare", GLASS = "glass", GRILLE = "vent_grille",
            RUBBER = "rubber_black", WARN = "warning_stripes", CAST = "cast_iron", CARBON = "carbon";
    static final String TIRE = "indcomplex:block/vehicle/tire", CAMO = "indcomplex:block/vehicle/camo_olive", ARMOR = "indcomplex:block/vehicle/armor_plate",
            RIBBED = "indcomplex:block/vehicle/ribbed", SEAT = "indcomplex:block/vehicle/seat", PANEL = "indcomplex:block/vehicle/panel_light";
    static final int GLASS_TINT = 0xFF35505E, INTERIOR = 0xFF1B1E24, SKIN = 0xFFC8A078;

    static void box(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) { r.sprite(spr).tint(tint).box(x0, y0, z0, x1, y1, z1); }
    static void boxM(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        box(r, spr, tint, x0, y0, z0, x1, y1, z1); box(r, spr, tint, -x0, y0, z0, -x1, y1, z1);
    }
    static void cyl(RenderCtx r, String spr, int tint, int axis, float cx, float cy, float cz, float rad, float len, int sides) { r.sprite(spr).tint(tint).cylinder(axis, cx, cy, cz, rad, len, sides); }
    static void lamp(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(PAINT).tint(tint).glow(true).box(x0, y0, z0, x1, y1, z1); r.glow(false);
    }
    static void glass(RenderCtx r, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(GLASS).tint(GLASS_TINT).box(x0, y0, z0, x1, y1, z1);
    }
    /** sloped glass pane: thin slab of height h (along its slope), pivoted at its bottom edge and leaned by `lean` degrees (+ = top leans toward -z) */
    static void slope(RenderCtx r, int tint, float x0, float x1, float y, float z, float h, float lean, String spr) {
        r.push().rotate(0, lean, 0, y, z);
        r.sprite(spr).tint(tint).box(x0, y, z - 0.35f, x1, y + h, z + 0.35f);
        r.pop();
    }
    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }
    static int shade(int c, float f) {
        return 0xFF000000 | Math.min(255, (int) (((c >> 16) & 255) * f)) << 16 | Math.min(255, (int) (((c >> 8) & 255) * f)) << 8 | Math.min(255, (int) ((c & 255) * f));
    }

    /** tyre + hub that spins and steers; out = +1 for a wheel on the left (x+) side, -1 right; dual = twin tyres */
    static void wheel(RenderCtx r, float x, float y, float z, float rad, float w, float spin, float steer, int out, boolean dual) {
        if (VehicleMeshes.wheel(r, rad > 7.5f ? rad == 8.8f || w == 8 ? "wheel_army" : "wheel_truck" : rad > 6.3f ? "wheel_off" : w > 6 ? "wheel_sport" : "wheel_car", rad > 7.5f ? 8.4f : rad > 6.3f ? 6.6f : w > 6 ? 5.6f : 5.4f,
                x, y, z, rad, spin, steer, out, dual)) return;
        r.push().translate(x, y, z);
        r.rotate(1, steer, 0, 0, 0);
        r.rotate(0, spin, 0, 0, 0);
        r.noTint().sprite(TIRE).cylinder(0, 0, 0, 0, rad, w, 14);
        for (int i = 0; i < 14; i++) {
            r.push().rotate(0, i * (360f / 14), 0, 0, 0);
            r.sprite(TIRE).tint(0xFFB0B0B8).box(-w / 2 - 0.05f, rad - 0.25f, -rad * 0.14f, w / 2 + 0.05f, rad + 0.45f, rad * 0.14f);
            r.pop();
        }
        float ox = out * (w / 2 + 0.12f);
        r.sprite(CHROME).tint(0xFFC8CCD2).cylinder(0, ox * 0.6f, 0, 0, rad * 0.56f, w * 0.9f, 10);
        r.sprite(STEEL).tint(0xFF707880).cylinder(0, ox, 0, 0, rad * 0.22f, 0.7f, 8);
        for (int i = 0; i < 5; i++) {
            r.push().rotate(0, i * 72f, 0, 0, 0);
            r.sprite(STEEL).tint(0xFF50565E).box(ox - 0.35f, rad * 0.3f, -0.45f, ox + 0.35f, rad * 0.44f, 0.45f);
            r.pop();
        }
        if (dual) { r.noTint().sprite(TIRE).cylinder(0, -out * (w + 0.4f), 0, 0, rad, w, 14); }
        r.pop();
        r.noTint();
    }
    /** night headlight cone */
    static void beam(RenderCtx r, float x, float y, float z, float len, float spread) {
        r.push().sprite(GLASS).tint(0x90FFF0B0).glow(true);
        for (int i = 0; i < 3; i++) r.cone(2, x, y, z + len / 2, 0.8f + i * 0.5f, spread * (0.45f + i * 0.28f), len, 10);
        r.glow(false).pop().noTint();
    }
    /** a seated NPC: torso, head, hair; x = seat centre, y = seat top, z = seat centre */
    public static boolean hidePeople;
    static void person(RenderCtx r, int seed, float x, float y, float z, boolean driver) {
        if (hidePeople) return;
        int[] shirts = {0xFF3F5FA0, 0xFFA04040, 0xFF4A7A52, 0xFFD0C060, 0xFF707680, 0xFF8A5A9A};
        int[] hair = {0xFF2A1E14, 0xFF5A3A1E, 0xFF1A1A1E, 0xFFB09050};
        int sh = shirts[Math.floorMod(seed, shirts.length)], hr = hair[Math.floorMod(seed >> 3, hair.length)];
        box(r, PAINT, sh, x - 3, y + 0.5f, z - 2.2f, x + 3, y + 8.5f, z + 1.6f);
        box(r, PAINT, mix(sh, 0xFF202428, 0.55f), x - 3, y, z - 1, x + 3, y + 2.2f, z + 5.5f);
        box(r, PAINT, SKIN, x - 2, y + 8.5f, z - 1.8f, x + 2, y + 12f, z + 1.8f);
        box(r, PAINT, hr, x - 2.2f, y + 11f, z - 2.1f, x + 2.2f, y + 12.6f, z + 1.9f);
        if (driver) {
            box(r, PAINT, SKIN, x - 2.6f, y + 4.5f, z + 2f, x - 1.2f, y + 6.2f, z + 7f);
            box(r, PAINT, SKIN, x + 1.2f, y + 4.5f, z + 2f, x + 2.6f, y + 6.2f, z + 7f);
        }
    }
    static void wheelRod(RenderCtx r, float x, float y, float z) {
        r.push().rotate(0, -28, 0, y, z);
        cyl(r, DARK, 0xFF202226, 2, x, y, z, 3.4f, 0.8f, 10);
        r.pop();
    }
    static void head(RenderCtx r, boolean on, float x0, float y0, float z, float x1, float y1) {
        lamp(r, on ? 0xFFFFFFE8 : 0xFFD8DCE0, x0, y0, z, x1, y1, z + 0.7f);
    }
    static void tail(RenderCtx r, boolean brake, boolean night, float x0, float y0, float z, float x1, float y1) {
        int c = brake ? 0xFFFF2A20 : night ? 0xFFC01810 : 0xFF6A1410;
        if (brake || night) lamp(r, c, x0, y0, z - 0.7f, x1, y1, z); else box(r, PAINT, c, x0, y0, z - 0.7f, x1, y1, z);
    }
}
