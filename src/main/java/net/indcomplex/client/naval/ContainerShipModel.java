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
import net.indcomplex.naval.NpcShip;
import net.minecraft.util.Mth;

/** Bluewater container ship: 20 blocks long, 6 wide, 5 bays x 4 columns of stacked colored containers, stern bridge. Bow +z. */
public final class ContainerShipModel {
    private ContainerShipModel() {}
    static final float DECK = 36f;
    static final String[] SPR = {"paint_red", "paint_blue", "paint_yellow", "paint_green", "paint_white", "paint_navy", "paint_olive"};
    static final int[] TINT = {0xFFD0705E, 0xFF6C94E0, 0xFFE8C860, 0xFF9CCB92, 0xFFE8E8E8, 0xFF7A8CB8, 0xFFC8A060};

    /** plain box colours for the mesh, same order as SPR */
    static final int[] BOX = {0xFFB5483C, 0xFF3A66B0, 0xFFD8A72E, 0xFF5C8A56, 0xFFD8DCDC, 0xFF3A4A66, 0xFF8A7A40};

    static float half(float z) {
        if (z < -148) return Mth.lerp((z + 160f) / 12f, 38f, 46f);
        if (z <= 72) return 46f;
        float t = Math.min(1f, (z - 72) / 88f);
        return Math.max(1.2f, 46f * (float) Math.pow(1 - Math.pow(t, 1.8), 0.55));
    }
    static float top(float z) { return DECK + 8f * ShipHull.smooth(100f, 130f, z); }

    /** One 20ft container: body plus dark end doors and top frame. */
    static void container(RenderCtx r, float x, float y, float z, int idx) {
        int c = idx % SPR.length;
        float w = 9f, h = 13.6f, l = 19f;
        r.sprite(SPR[c]).tint(TINT[c]).box(x - w, y, z - l, x + w, y + h, z + l);
        r.sprite("rubber_black").noTint().box(x - w + 1, y + h, z - l + 1, x + w - 1, y + h + 0.4f, z + l - 1, 2);
        r.sprite("vent_grille").noTint().box(x - w + 1, y + 1, z + l, x + w - 1, y + h - 1, z + l + 0.15f, 8).box(x - w + 1, y + 1, z - l - 0.15f, x + w - 1, y + h - 1, z - l, 4);
        r.sprite("steel_bare").box(x - w - 0.05f, y, z - l, x - w, y + 0.8f, z + l, 16).box(x + w, y, z - l, x + w + 0.05f, y + 0.8f, z + l, 32);
    }

    private static final float[] SLOT_Z = {-24.0f, -17.7f, -10.2f, -3.9f, 3.6f, 9.9f, 17.4f, 23.7f, 31.3f};
    private static final float[] COL_X = {-4.2f, -1.4f, 1.4f, 4.2f};

    private static void mesh(NpcShip b, RenderCtx r, Mesh m, boolean far, float time, float pt) {
        int hullTint = b.hurtFlash > 0 ? 0xFFFFE6DE : 0xFFFFFFFF;
        r.push().scale(2);
        MeshDraw.part(r, m, far, "body", hullTint, false);
        r.pop();
        // True 1:1 metre 20ft ISO container stacks (matches ShipGeo.npc)
        int seed = b.getId() * 31 + 7;
        float load = b.looted() ? 0.55f : 1f;
        for (int slot = 0; slot < SLOT_Z.length; slot++) for (int col = 0; col < COL_X.length; col++) {
            int hsh = (seed + slot * 13 + col * 7) * 2654435761L > 0 ? (seed + slot * 13 + col * 7) : -(seed + slot * 13 + col * 7);
            int hgt = 2 + (Math.abs(hsh * 2654435) >> 4) % 3;
            if (slot == 0 || slot == SLOT_Z.length - 1) hgt = Math.min(hgt, 3);
            hgt = Math.max(1, Math.round(hgt * load));
            for (int lv = 0; lv < hgt; lv++) {
                r.push();
                r.pose.translate(COL_X[col], 7.50f + lv * 2.61f, SLOT_Z[slot]);
                r.scale(2);
                MeshDraw.part(r, m, far, "box", BOX[(seed + slot * 5 + col * 3 + lv * 2 + (Math.abs(hsh) % 5)) % BOX.length], false);
                r.pop();
            }
        }
        spin(r, m, far, "radar", 26.75f, -35.8f, time * 8f);
        spin(r, m, far, "radar2", 24.0f, -35.2f, time * -15f);
        r.noTint().glow(false);
        net.indcomplex.client.naval.inside.InsideDraw.draw(b, r, pt);
    }
    private static void spin(RenderCtx r, Mesh m, boolean far, String part, float y, float z, float deg) {
        r.push();
        r.pose.translate(0, y, z);
        r.pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(deg));
        r.scale(2);
        MeshDraw.part(r, m, far, part);
        r.pop();
    }

    public static void render(NpcShip b, RenderCtx r, float pt) {
        float time = b.tickCount + pt;
        Mesh mesh = MeshDraw.pick("ship_box");
        if (mesh != null) { mesh(b, r, mesh, ShipRenderer.far(b, 50), time, pt); return; }
        ShipHull.F step = z -> z < -148 ? 4f : z < 72 ? Math.min(28f, 72 - z) : 5f;
        ShipHull.F half = ContainerShipModel::half;
        float Z0 = -160, Z1 = 160;
        r.sprite("paint_red").tint(0xFF8E3A34);
        ShipHull.layer(r, Z0, Z1, step, half, 0.74f, z -> 0f, z -> 14f, true);
        ShipHull.layer(r, Z0, Z1, step, half, 0.92f, z -> 14f, z -> 18f, false);
        r.sprite("paint_white").noTint();
        ShipHull.layer(r, Z0, Z1, step, half, 0.97f, z -> 18f, z -> 20.5f, false);
        r.sprite("paint_navy").tint(0xFF2E3C58);
        ShipHull.layer(r, Z0, Z1, step, half, 1.0f, z -> 20.5f, z -> top(z) - 1.4f, false);
        r.sprite("steel_bare").tint(0xFF5C6E60);
        ShipHull.deck(r, Z0, Z1, step, half, 0.985f, ContainerShipModel::top, 1.4f);
        r.sprite("paint_navy").tint(0xFF2E3C58);
        ShipHull.bulwark(r, Z0 + 6, Z1 - 6, step, half, 0.985f, ContainerShipModel::top, 5f, 1.6f);
        r.sprite("paint_navy").tint(0xFF2E3C58).box(-38, 1, -160.6f, 38, top(-158) - 1.4f, -160, 4);
        r.sprite("paint_red").tint(0xFF8E3A34).box(-1.4f, 0, -165f, 1.4f, 16, -160);
        r.noTint();
        // hull ID stripe + draft marks
        r.sprite("paint_white").box(46.05f, 30, -40, 46.1f, 34, 40, 32).box(-46.1f, 30, -40, -46.05f, 34, 40, 16);

        // ---- container stacks (heights from a hash of this ship's id, so each ship looks different)
        float[] bayZ = {-68f, -28f, 12f, 52f, 92f};
        float[] colX = {-28.5f, -9.5f, 9.5f, 28.5f};
        int seed = b.getId() * 31 + 7;
        float load = b.looted() ? 0.55f : 1f;
        for (int bay = 0; bay < 5; bay++) for (int col = 0; col < 4; col++) {
            int hsh = (seed + bay * 13 + col * 7) * 2654435761L > 0 ? (seed + bay * 13 + col * 7) : -(seed + bay * 13 + col * 7);
            int hgt = 2 + (Math.abs(hsh * 2654435) >> 4) % 3;               // 2..4 high
            if (bay == 0) hgt = Math.min(hgt, 3);
            hgt = Math.max(1, Math.round(hgt * load));
            for (int lv = 0; lv < hgt; lv++) container(r, colX[col], DECK + lv * 13.9f, bayZ[bay], seed + bay * 5 + col * 3 + lv * 2 + (Math.abs(hsh) % 5));
        }
        // lashing posts at bay ends
        r.sprite("steel_bare").noTint();
        for (float z : new float[]{-48f, -8f, 32f, 72f}) for (float x : new float[]{-38.5f, 0f, 38.5f}) r.box(x - 0.5f, DECK, z - 0.5f, x + 0.5f, DECK + 22f, z + 0.5f);

        // ---- bridge superstructure (stern)
        float t = DECK;
        r.sprite("paint_white").noTint().box(-40, t, -152, 40, t + 18, -112);
        r.box(-36, t + 18, -150, 36, t + 36, -116).box(-32, t + 36, -148, 32, t + 52, -120);
        r.sprite("paint_light").tint(0xFFB0B4BC).box(-40.5f, t + 17.2f, -152.5f, 40.5f, t + 18.4f, -111.5f).box(-36.5f, t + 35.2f, -150.5f, 36.5f, t + 36.4f, -115.5f).noTint();
        r.sprite("glass");
        for (int s = -1; s <= 1; s += 2) {
            for (float z = -146; z < -118; z += 9) r.box(s * 40f - 0.1f, t + 7, z, s * 40f + 0.1f, t + 13, z + 6, 16 | 32);
            for (float z = -144; z < -120; z += 9) r.box(s * 36f - 0.1f, t + 25, z, s * 36f + 0.1f, t + 31, z + 6, 16 | 32);
        }
        for (float x = -34; x < 34; x += 10) { r.box(x, t + 7, -112.1f, x + 6, t + 13, -111.9f, 8); r.box(x, t + 25, -116.1f, x + 6, t + 31, -115.9f, 8); }
        // wheelhouse (bridge deck with wide windows and wings)
        float bt = t + 52;
        r.sprite("paint_white").box(-48, bt, -146, 48, bt + 1.5f, -128).box(-34, bt, -148, 34, bt + 14, -122);
        r.sprite("glass").box(-34.2f, bt + 4, -146, 34.2f, bt + 11, -123.5f, 16 | 32);
        r.push().rotate(0, -12, 0, bt + 3, -122f);
        r.box(-33, bt + 3.5f, -122.4f, 33, bt + 12, -121.8f, 8 | 4);
        r.pop();
        r.sprite("paint_white").box(-36, bt + 14, -150, 36, bt + 16, -120);
        r.sprite("control_screen").glow(true).box(-14, bt + 4, -133f, -4, bt + 7f, -131f).box(4, bt + 4, -133f, 14, bt + 7f, -131f).glow(false);
        // mast + radars
        r.sprite("steel_bare").noTint().box(-1.2f, bt + 16, -139, 1.2f, bt + 46, -136.6f);
        r.push().rotate(1, time * 8f, 0, bt + 48, -138);
        r.sprite("paint_dark").box(-12, bt + 46, -138.9f, 12, bt + 48, -137.1f);
        r.pop();
        r.sprite("paint_red").glow(true).box(-1.2f, bt + 46, -139.2f, 1.2f, bt + 50, -136.4f).glow(false);
        r.sprite("steel_bare").box(-18, bt + 30, -139, 18, bt + 31, -137.5f);
        // funnel
        r.sprite("paint_blue").noTint().cone(1, 0, t + 70, -136, 14, 12, 38, 14);
        r.sprite("paint_white").cylinder(1, 0, t + 62, -136, 14.1f, 6, 14);
        r.sprite("carbon").cone(1, 0, t + 91, -136, 12.1f, 11.4f, 5, 14);

        // ---- foredeck: forecastle, bollards, windlass, mast
        float ft = top(120);
        r.sprite("paint_dark").tint(0xFF3E4A5E).cylinder(0, 0, ft + 4, 122, 4f, 26, 8).noTint();
        r.sprite("chrome").box(-14, ft, 108, -9, ft + 7, 124).box(9, ft, 108, 14, ft + 7, 124);
        r.sprite("steel_bare").cylinder(1, 0, ft + 26, 136, 1.4f, 52, 8);
        r.sprite("paint_white").glow(true).box(-1, ft + 50, 135, 1, ft + 52, 137).glow(false);
        for (float z : new float[]{-100f, -60f, -10f, 40f, 90f, 130f}) for (int s = -1; s <= 1; s += 2) {
            float w = half(z) * 0.985f - 4f;
            r.sprite("paint_dark").cylinder(1, s * w, top(z) + 3, z, 1.7f, 6, 6);
        }
        r.noTint().glow(false);
    }
}
