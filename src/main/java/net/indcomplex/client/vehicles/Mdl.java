/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.vehicles;

import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.vehicles.VehicleBase;

/** Small modelling helpers shared by the vehicle models (pixels; x left+, y up, z forward+). */
final class Mdl {
    private Mdl() {}
    static final String PAINT = "paint_white", DARK = "paint_dark", CHROME = "chrome", STEEL = "steel_bare", CARBON = "carbon", GLASS = "glass",
            RUBBER = "rubber_black", GRILLE = "vent_grille", IRON = "cast_iron", WOOD = "deck_wood", FLAME = "flame", RED = "paint_red",
            YELLOW = "paint_yellow", WARN = "warning_stripes";
    static final String TIRE = "indcomplex:block/vehicle/tire", CAMO = "indcomplex:block/vehicle/camo_olive", CAMO_GRAY = "indcomplex:block/vehicle/camo_gray",
            PANEL = "indcomplex:block/vehicle/panel_light", ARMOR = "indcomplex:block/vehicle/armor_plate", RIBBED = "indcomplex:block/vehicle/ribbed",
            SHIELD = "indcomplex:block/vehicle/shield", GOLD = "indcomplex:block/vehicle/gold", SEAT = "indcomplex:block/vehicle/seat";

    static RenderCtx box(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        return r.sprite(spr).tint(tint).box(x0, y0, z0, x1, y1, z1);
    }
    /** box plus its mirror image across x = 0 */
    static void boxM(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        box(r, spr, tint, x0, y0, z0, x1, y1, z1);
        box(r, spr, tint, -x0, y0, z0, -x1, y1, z1);
    }
    static void cyl(RenderCtx r, String spr, int tint, int axis, float cx, float cy, float cz, float rad, float len, int sides) {
        r.sprite(spr).tint(tint).cylinder(axis, cx, cy, cz, rad, len, sides);
    }
    static void cone(RenderCtx r, String spr, int tint, int axis, float cx, float cy, float cz, float r0, float r1, float len, int sides) {
        r.sprite(spr).tint(tint).cone(axis, cx, cy, cz, r0, r1, len, sides);
    }
    static void lamp(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(PAINT).tint(tint).glow(true).box(x0, y0, z0, x1, y1, z1);
        r.glow(false);
    }
    /** a tinted translucent glass pane stacked a few times so it reads as glass without hiding what is behind it */
    static void glass(RenderCtx r, int tint, int layers, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(GLASS).tint(tint);
        for (int i = 0; i < layers; i++) { float e = i * 0.02f; r.box(x0 - e, y0 - e, z0 - e, x1 + e, y1 + e, z1 + e); }
    }
    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t),
            bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }
    static int shade(int c, float f) {
        return 0xFF000000 | Math.min(255, (int) (((c >> 16) & 255) * f)) << 16 | Math.min(255, (int) (((c >> 8) & 255) * f)) << 8 | Math.min(255, (int) ((c & 255) * f));
    }

    /**
     * Tyre + hub that really spins and steers. (x,y,z) = wheel centre; out = +1 if the wheel is on the left (x>0) side.
     */
    static void wheel(RenderCtx r, float x, float y, float z, float rad, float w, float spin, float steer, int out, int hub) {
        r.push().translate(x, y, z);
        r.rotate(1, steer, 0, 0, 0);
        r.rotate(0, spin, 0, 0, 0);
        r.noTint().sprite(TIRE).cylinder(0, 0, 0, 0, rad, w, 14);
        // tread blocks round the circumference make the spin visible
        for (int i = 0; i < 14; i++) {
            r.push().rotate(0, i * (360f / 14), 0, 0, 0);
            r.sprite(TIRE).tint(0xFFB0B0B8).box(-w / 2 - 0.05f, rad - 0.25f, -rad * 0.14f, w / 2 + 0.05f, rad + 0.55f, rad * 0.14f);
            r.pop();
        }
        float ox = out * (w / 2 + 0.15f);
        r.sprite(CHROME).tint(hub).cylinder(0, ox * 0.6f, 0, 0, rad * 0.58f, w * 0.9f, 10);
        r.sprite(STEEL).tint(0xFF707880).cylinder(0, ox, 0, 0, rad * 0.22f, 0.7f, 8);
        for (int i = 0; i < 5; i++) {
            r.push().rotate(0, i * 72f, 0, 0, 0);
            r.sprite(STEEL).tint(0xFF50565E).box(ox - 0.4f, rad * 0.34f, -0.5f, ox + 0.4f, rad * 0.44f, 0.5f);
            r.pop();
        }
        r.pop();
        r.noTint();
    }

    /** soft translucent headlight beam (night). */
    static void beam(RenderCtx r, float x, float y, float z, float len, float spread) {
        r.push().sprite(GLASS).tint(0xFFFFF0B0).glow(true);
        for (int i = 0; i < 3; i++) r.cone(2, x, y, z + len / 2, 0.8f + i * 0.5f, spread * (0.45f + i * 0.28f), len, 10);
        r.glow(false).pop().noTint();
    }

    static int palette(int id) {
        int[] c = {0xFFC4452B, 0xFF2F6DB5, 0xFFE8E9EC, 0xFF3F8A52, 0xFF2E3238, 0xFFE0A81E};
        return c[Math.floorMod(id, c.length)];
    }

    // ------------------------------------------------------------ shared aircraft helpers
    interface Prof { float at(float t); }
    /** smooth tapered body along z built from many chamfered slices (octagon-ish cross sections) */
    static void fuselage(RenderCtx r, String spr, int tint, float z0, float z1, int n, Prof hw, Prof top, Prof bot, float ch) {
        for (int i = 0; i < n; i++) {
            float t = (i + 0.5f) / n, za = z0 + (z1 - z0) * i / n, zb = z0 + (z1 - z0) * (i + 1) / n + 0.02f;
            float w = hw.at(t), y0 = bot.at(t), y1 = top.at(t), c = Math.min(ch, Math.min(w * 0.5f, (y1 - y0) * 0.4f));
            box(r, spr, tint, -w, y0 + c, za, w, y1 - c, zb);
            box(r, spr, tint, -(w - c), y1 - c, za, w - c, y1, zb);
            box(r, spr, tint, -(w - c), y0, za, w - c, y0 + c, zb);
        }
    }
    static float lerp(float a, float b, float t) { return a + (b - a) * Math.max(0, Math.min(1, t)); }

    private static final String[] DIG = {"111101101101111", "010110010010111", "111001111100111", "111001111001111", "101101111001001",
            "111100111001111", "111100111101111", "111001001001001", "111101111101111", "111101111001111"};
    /** two-digit tail number painted on a vertical side (side +1 = left/x+, -1 = right/x-); (x,y,z) = top-left of the first digit */
    static void number(RenderCtx r, int num, int tint, float x, float y, float z, float px, int side) {
        String s = String.format("%02d", Math.floorMod(num, 100));
        for (int ci = 0; ci < 2; ci++) {
            String g = DIG[s.charAt(ci) - '0'];
            for (int row = 0; row < 5; row++) for (int col = 0; col < 3; col++) {
                if (g.charAt(row * 3 + col) != '1') continue;
                float u = (ci * 4 + col) * px;
                float zz = side > 0 ? z - u - px : z + u;
                box(r, PAINT, tint, x, y - (row + 1) * px, zz, x + side * 0.45f, y - row * px, zz + px);
            }
        }
    }
    static int mk(VehicleBase v, int def) { int c = v.markColor(); return c != 0 ? c : def; }
    /** faction paint is applied: tail numbers on both sides */
    static void markNumber(RenderCtx r, VehicleBase v, float x, float y, float z, float px) {
        if (v.faction().isEmpty()) return;
        number(r, v.markNumber(), 0xFFF0F0F0, x, y, z, px, 1);
        number(r, v.markNumber(), 0xFFF0F0F0, -x, y, z, px, -1);
    }
    /** seated crew figure (NPC army vehicles with nobody aboard); y = cushion top */
    static void pilot(RenderCtx r, float x, float y, float z, int suit) {
        if (AirMesh.crew(r, x, y, z)) return;
        box(r, PAINT, suit, x - 3, y + 1, z - 2.5f, x + 3, y + 11, z + 1.5f);
        box(r, PAINT, suit, x - 3, y, z, x + 3, y + 2.5f, z + 7);
        box(r, PAINT, 0xFFC8A078, x - 2, y + 11, z - 2, x + 2, y + 14, z + 2);
        box(r, PAINT, 0xFF50565E, x - 2.6f, y + 12.5f, z - 2.6f, x + 2.6f, y + 16, z + 2.4f);
        box(r, GLASS, 0xFF202830, x - 2.2f, y + 12.2f, z + 2.4f, x + 2.2f, y + 14.6f, z + 2.9f);
    }
    /** red (left/x+) and green (right) navigation lights + a white strobe on top; on while the engine runs */
    static void navLights(RenderCtx r, VehicleBase v, float time, float x, float y, float z, float sy, float sz) {
        boolean on = v.flag(VehicleBase.F_ENGINE);
        lamp(r, on ? 0xFFFF2020 : 0xFF5A1010, x - 0.9f, y - 0.9f, z - 0.9f, x + 0.9f, y + 0.9f, z + 0.9f);
        lamp(r, on ? 0xFF20FF50 : 0xFF105A20, -x - 0.9f, y - 0.9f, z - 0.9f, -x + 0.9f, y + 0.9f, z + 0.9f);
        boolean strobe = on && ((int) time % 24) < 3;
        lamp(r, strobe ? 0xFFFFFFFF : 0xFF707070, -1, sy, sz - 1, 1, sy + 1.6f, sz + 1);
    }
    static VehicleBase cur;
    static void rotor(RenderCtx r, float rot, float spool, float y, float z, int blades, float len, float chord, int bladeCol, boolean reverse) {
        boolean hit = cur != null && cur.hasDmg(net.indcomplex.vehicles2.V2.ROTOR);
        r.push().translate(0, y, z).rotate(1, reverse ? rot : -rot, 0, 0, 0);
        cyl(r, STEEL, 0xFF404348, 1, 0, 0, 0, 2.8f, 2.6f, 8);
        for (int i = 0; i < blades; i++) {
            if (hit && (i % 2 == 1)) continue;   // blades sheared off
            if (hit) { r.push().rotate(1, i * 360f / blades, 0, 0, 0); box(r, DARK, 0xFFFFFFFF, 2, -0.5f, -chord / 2, len * 0.55f, 0.5f, chord / 2); r.pop(); continue; }
            r.push().rotate(1, i * 360f / blades, 0, 0, 0);
            box(r, DARK, 0xFFFFFFFF, 2, -0.5f, -chord / 2, len, 0.5f, chord / 2);
            box(r, YELLOW, 0xFFFFFFFF, len - 6, -0.55f, -chord / 2 - 0.05f, len, 0.55f, chord / 2 + 0.05f);
            r.pop();
        }
        r.pop();
        if (spool > 0.5f) {
            r.sprite(GLASS).tint(((int) (Math.min(1, (spool - 0.5f) * 2f) * 64) << 24) | 0x20242C).cylinder(1, 0, y - 0.4f, z, len, 0.3f, 28);
            r.noTint();
        }
    }
    static void tailRotor(RenderCtx r, float rot, float x, float y, float z, float len) {
        if (cur != null && cur.hasDmg(net.indcomplex.vehicles2.V2.TAIL)) {
            r.push().translate(x, y, z);
            cyl(r, STEEL, 0xFF404348, 0, 0, 0, 0, 1.1f, 1.5f, 6);
            r.push().rotate(0, 35, 0, 0, 0); box(r, DARK, 0xFFFFFFFF, -0.4f, -0.6f, -len * 0.35f, 0.4f, 0.6f, len * 0.3f); r.pop();
            r.pop();
            return;
        }
        r.push().translate(x, y, z).rotate(0, rot * 2.6f, 0, 0, 0);
        cyl(r, STEEL, 0xFF404348, 0, 0, 0, 0, 1.1f, 1.5f, 6);
        for (int i = 0; i < 2; i++) { r.push().rotate(0, i * 90f, 0, 0, 0); box(r, DARK, 0xFFFFFFFF, -0.4f, -0.6f, -len, 0.4f, 0.6f, len); r.pop(); }
        r.pop();
    }
}
