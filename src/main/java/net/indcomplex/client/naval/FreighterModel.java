/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.CargoFreighter;
import net.minecraft.util.Mth;

/** Pixel model of the bulk/container freighter (bow +z, left +x, keel y = 0, deck y = 28.8). */
public final class FreighterModel {
    private FreighterModel() {}
    static final float DECK = 28.8f;

    static float half(float z) {
        if (z < -96) return Mth.lerp((z + 112f) / 16f, 24f, 32f);
        if (z <= 58) return 32f;
        float t = Math.min(1f, (z - 58) / 54f);
        return Math.max(1.2f, 32f * (float) Math.pow(1 - Math.pow(t, 1.8), 0.55));
    }
    static float top(float z) { return DECK + 9f * ShipHull.smooth(72f, 98f, z); }

    private static void container(RenderCtx r, float x, float y, float z, String sprite, int tint, float len) {
        float w = 9f, h = 14f, l = len / 2f;
        r.sprite(sprite).tint(tint).box(x - w, y, z - l, x + w, y + h, z + l);
        // corrugation ribs on both long sides, end doors and corner posts
        r.sprite("rubber_black").tint(0xFF555555);
        for (float rz = z - l + 3; rz < z + l - 2; rz += 4.5f) {
            r.box(x - w - 0.2f, y + 1.2f, rz, x - w, y + h - 1.2f, rz + 0.8f, 16).box(x + w, y + 1.2f, rz, x + w + 0.2f, y + h - 1.2f, rz + 0.8f, 32);
        }
        r.sprite("steel_bare").noTint();
        r.box(x - w, y, z - l, x + w, y + 1f, z + l, 0b111100).box(x - w, y + h - 1f, z - l, x + w, y + h, z + l, 0b111100);
        r.sprite("vent_grille").box(x - w + 1, y + 1, z + l, x + w - 1, y + h - 1, z + l + 0.2f, 8);
        r.noTint();
    }

    private static final float[][] STACKS = {{-2.0f, 7.54f, -3.7f}, {2.0f, 7.54f, -3.7f}, {-2.0f, 7.54f, 10.1f}, {2.0f, 7.54f, 10.1f}};

    public static void render(CargoFreighter b, RenderCtx r, float pt) {
        float time = b.tickCount + pt;
        boolean hurt = b.hurtFlash > 0;
        Mesh mesh = MeshDraw.pick("ship_freighter");
        if (mesh != null) {
            boolean far = ShipRenderer.far(b, 25);
            r.push().scale(2);
            MeshDraw.part(r, mesh, far, "body", hurt ? 0xFFFFE6DE : 0xFFFFFFFF, false);
            r.pop();
            for (int i = 0; i < b.stacks() && i < STACKS.length; i++) for (int lv = 0; lv < 3; lv++) {
                r.push();
                r.pose.translate(STACKS[i][0], STACKS[i][1] + lv * 2.61f, STACKS[i][2]);
                r.scale(2);
                MeshDraw.part(r, mesh, far, "box", ContainerShipModel.BOX[(i + lv) % 4], false);
                r.pop();
            }
            r.push();
            r.pose.translate(0, 19.60f, -15.0f);
            r.pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(time * 9f));
            r.scale(2);
            MeshDraw.part(r, mesh, far, "radar");
            r.pop();
            r.noTint().glow(false);
            net.indcomplex.client.naval.inside.InsideDraw.draw(b, r, pt);
            return;
        }
        ShipHull.F step = z -> z < -96 ? 4f : z < 58 ? Math.min(24f, 58 - z) : 4f;
        ShipHull.F half = FreighterModel::half;
        float Z0 = -112, Z1 = 112;

        // ---- hull
        r.sprite("paint_red").tint(0xFF8E3A34);
        ShipHull.layer(r, Z0, Z1, step, half, 0.74f, z -> 0f, z -> 10f, true);
        ShipHull.layer(r, Z0, Z1, step, half, 0.92f, z -> 10f, z -> 12.8f, false);
        r.sprite("paint_white").noTint();
        ShipHull.layer(r, Z0, Z1, step, half, 0.97f, z -> 12.8f, z -> 14.6f, false);
        r.sprite("paint_dark").tint(hurt ? 0xFFFF8070 : 0xFF3E4A5E);
        ShipHull.layer(r, Z0, Z1, step, half, 1.0f, z -> 14.6f, z -> top(z) - 1.2f, false);
        r.sprite("steel_bare").tint(0xFF50705A);
        ShipHull.deck(r, Z0, Z1, step, half, 0.985f, FreighterModel::top, 1.2f);
        r.sprite("paint_dark").tint(hurt ? 0xFFFF8070 : 0xFF3E4A5E);
        ShipHull.bulwark(r, Z0 + 4, Z1 - 4, step, half, 0.985f, FreighterModel::top, 5f, 1.6f);
        // bow bulwark across the forecastle + stern rail
        r.box(-5, top(104) , 100, 5, top(104) + 5f, 101.5f, 0b111110);
        r.sprite("paint_white").noTint().box(-31.5f, 18, 14, -31.6f, 24, 15, 0); // (hull number placeholder, no faces)
        // stern transom plating + rudder post
        r.sprite("paint_dark").tint(0xFF3E4A5E).box(-24, 1, -112.6f, 24, top(-112) - 1.2f, -112, 4);
        r.sprite("paint_red").tint(0xFF8E3A34).box(-1.2f, 0, -117f, 1.2f, 12, -112);
        r.noTint();

        // ---- hatch coamings + covers
        for (float[] h : new float[][]{{-60, -8}, {2, 54}}) {
            float z0 = h[0], z1 = h[1];
            r.sprite("paint_olive").noTint().box(-24, DECK, z0, 24, DECK + 5f, z0 + 1.5f).box(-24, DECK, z1 - 1.5f, 24, DECK + 5f, z1)
                    .box(-24, DECK, z0, -22.5f, DECK + 5f, z1).box(22.5f, DECK, z0, 24, DECK + 5f, z1);
            r.sprite("steel_bare").tint(0xFF6A7C6E).box(-22.5f, DECK + 3f, z0 + 1.5f, 22.5f, DECK + 4.2f, z1 - 1.5f);
            r.sprite("rubber_black").noTint();
            for (float zz = z0 + 14; zz < z1 - 4; zz += 13) r.box(-22.5f, DECK + 4.2f, zz, 22.5f, DECK + 4.5f, zz + 0.8f, 2);
            r.noTint();
        }
        // ---- containers on deck (shown when the hold has cargo)
        int stacks = b.stacks();
        String[] spr = {"paint_red", "paint_blue", "paint_yellow", "paint_green"};
        int[] tint = {0xFFC96A5A, 0xFF7098E0, 0xFFE8C860, 0xFFB8D8B0};
        float[][] pos = {{-11.5f, -34}, {11.5f, -34}, {-11.5f, 28}, {11.5f, 28}};
        for (int i = 0; i < stacks && i < 4; i++) {
            float bx = pos[i][0], bz = pos[i][1], by = DECK + 4.5f;
            container(r, bx, by, bz, spr[i], tint[i], 40f);
            container(r, bx, by + 14.2f, bz, spr[(i + 1) % 4], tint[(i + 1) % 4], 40f);
            container(r, bx, by + 28.4f, bz, spr[(i + 2) % 4], tint[(i + 2) % 4], 40f);
        }

        // ---- superstructure (stern)
        float t = DECK;
        r.sprite("paint_white").noTint().box(-27, t, -104, 27, t + 16, -64);
        r.sprite("paint_white").box(-23, t + 16, -102, 23, t + 32, -70);
        r.sprite("paint_light").tint(0xFFB0B4BC).box(-27.5f, t + 15.2f, -104.5f, 27.5f, t + 16.4f, -63.5f).noTint();
        // windows: bands on each deck house
        r.sprite("glass");
        for (int s = -1; s <= 1; s += 2) {
            for (float z = -98; z < -68; z += 8) {
                r.box(s * 27f - 0.1f, t + 6, z, s * 27f + 0.1f, t + 11, z + 5, 16 | 32);
            }
            for (float z = -96; z < -74; z += 8) r.box(s * 23f - 0.1f, t + 22, z, s * 23f + 0.1f, t + 27, z + 5, 16 | 32);
        }
        for (float x = -22; x < 22; x += 8) { r.box(x, t + 6, -64.1f, x + 5, t + 11, -63.9f, 4 | 8); r.box(x, t + 22, -70.1f, x + 5, t + 27, -69.9f, 4 | 8); }
        r.noTint();
        r.sprite("paint_dark").box(-3, t, -64.3f, 3, t + 10, -63.7f, 8);
        // wheelhouse + bridge wings
        float bt = t + 32;
        r.sprite("paint_white").box(-23, bt, -100, 23, bt + 2, -76).box(-21, bt, -99, 21, bt + 12, -77);
        r.sprite("paint_white").box(-34, bt, -90, 34, bt + 1.2f, -84).box(-34, bt + 1.2f, -90, 34, bt + 3.5f, -89.4f)
                .box(-34, bt + 1.2f, -84.6f, 34, bt + 3.5f, -84);
        r.sprite("glass");
        r.box(-21.2f, bt + 3, -97, -20.8f, bt + 10, -78).box(20.8f, bt + 3, -97, 21.2f, bt + 10, -78);
        r.push().rotate(0, -14, 0, bt + 2, -77);
        r.box(-21, bt + 2.5f, -77.3f, 21, bt + 11, -76.8f, 4 | 8);
        r.pop();
        r.box(-20, bt + 3, -99.4f, 20, bt + 10, -99f, 4 | 8);
        r.noTint();
        r.sprite("paint_white").box(-24, bt + 12, -102, 24, bt + 14, -74);
        r.sprite("control_panel").box(-18, bt + 2, -82.5f, 18, bt + 5, -79.5f);
        r.sprite("control_screen").glow(true).box(-12, bt + 5, -82f, -4, bt + 7.2f, -80f).box(4, bt + 5, -82f, 12, bt + 7.2f, -80f).glow(false);
        // bridge seats
        for (float x : new float[]{-8.8f, 8.8f}) {
            r.sprite("paint_dark").box(x - 4.5f, bt, -90, x + 4.5f, bt + 4, -83).box(x - 4.5f, bt + 4, -91.2f, x + 4.5f, bt + 13, -90);
        }
        // mast + radar + funnel
        r.sprite("steel_bare").cylinder(1, 0, bt + 25, -88, 1.2f, 22, 8);
        r.push().rotate(1, time * 9f, 0, bt + 37f, -88);
        r.sprite("paint_dark").box(-11, bt + 36f, -88.9f, 11, bt + 37.8f, -87.1f);
        r.pop();
        r.sprite("paint_red").glow(true).box(-1, bt + 36, -89f, 1, bt + 39, -87f).glow(false);
        r.sprite("paint_blue").noTint().cone(1, 0, t + 46, -94, 10, 8, 30, 12).cone(1, 0, t + 66, -94, 8, 8, 10, 12);
        r.sprite("paint_white").cylinder(1, 0, t + 52, -94, 10.1f, 5, 12);
        r.sprite("carbon").cone(1, 0, t + 73, -94, 8.1f, 7.4f, 4, 12);
        // lifeboats on davits
        for (int s = -1; s <= 1; s += 2) {
            r.sprite("paint_yellow").tint(0xFFFF8A2A).box(s * 31f - 3.5f, t + 17, -98, s * 31f + 3.5f, t + 22, -80)
                    .box(s * 31f - 2f, t + 22, -95, s * 31f + 2f, t + 24, -83).noTint();
            r.sprite("steel_bare").box(s * 27.5f, t + 16, -97, s * 28.5f, t + 28, -96).box(s * 27.5f, t + 16, -82, s * 28.5f, t + 28, -81)
                    .box(s * 27.5f, t + 27f, -97, s * 33f, t + 28, -96).box(s * 27.5f, t + 27f, -82, s * 33f, t + 28, -81);
        }

        // ---- foredeck: mast, windlass, bollards, anchor
        r.sprite("steel_bare").noTint().cylinder(1, 0, top(66) + 20, 66, 1.4f, 40, 8);
        r.sprite("steel_bare").box(-9, top(66) + 28, 65.3f, 9, top(66) + 29, 66.7f);
        r.sprite("paint_white").glow(true).box(-1, top(66) + 40, 65, 1, top(66) + 42, 67).glow(false);
        float ft = top(90);
        r.sprite("paint_dark").tint(0xFF3E4A5E).cylinder(0, 0, ft + 3, 92, 3f, 22, 8).noTint();
        r.sprite("chrome").box(-12, ft, 84, -8, ft + 6, 100).box(8, ft, 84, 12, ft + 6, 100);
        for (float z : new float[]{-76f, -30f, 20f, 60f, 100f}) for (int s = -1; s <= 1; s += 2) {
            float w = half(z) * 0.985f - 3.5f;
            r.sprite("paint_dark").cylinder(1, s * w, top(z) + 3, z, 1.7f, 6, 6).box(s * w - 3, top(z) + 5.6f, z - 1, s * w + 3, top(z) + 6.8f, z + 1);
        }
        // anchors on the bow flare
        for (int s = -1; s <= 1; s += 2) {
            float w = half(96) * 0.985f;
            r.sprite("carbon").box(s * (w - 1) - 2f, top(96) - 12, 95, s * (w - 1) + 2f, top(96) - 4, 99).box(s * (w - 1) - 0.8f, top(96) - 18, 95.5f, s * (w - 1) + 0.8f, top(96) - 12, 98.5f);
        }
        // ---- deck cranes (two derricks between the hatches)
        for (int s = -1; s <= 1; s += 2) {
            float cx = s * 27f;
            r.sprite("paint_yellow").noTint().cylinder(1, cx, DECK + 7, -34, 3, 14, 8);
            r.sprite("paint_yellow");
            r.push().rotate(0, -38, cx, DECK + 14, -34);
            r.box(cx - 1.6f, DECK + 14, -34 - 1.6f, cx + 1.6f, DECK + 14 + 40, -34 + 1.6f);
            r.pop();
            r.sprite("steel_bare").box(cx - 0.3f, DECK + 24, -22, cx + 0.3f, DECK + 44, -21.4f);
        }
        r.noTint().glow(false);
    }
}
