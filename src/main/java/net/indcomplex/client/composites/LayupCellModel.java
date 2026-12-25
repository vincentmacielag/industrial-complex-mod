/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.composites;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;

import static net.indcomplex.client.composites.CompositeModels.*;

/**
 * Composite layup cell (48 x 32 x 32 px): CNC ply cutter (gantry + oscillating knife over a vacuum table, carbon roll unrolling) on the left,
 * layup table with a mold on the right, robot arm between them picking each cut ply and laying it, vacuum bag + hose at the end.
 */
final class LayupCellModel implements MachineModel {
    static final int PLIES = 6;
    static final float ARM_X = 27, ARM_Z = 16, SHOULDER_Y = 15, L = 10;
    static final float XC = 8f;      // cut line
    static final float PLY_LEN = 9f; // x length of a ply
    static final float TABLE_TOP = 13f;

    @Override public int effect() { return 2; }
    @Override public net.minecraft.sounds.SoundEvent loopSound() { return net.minecraft.sounds.SoundEvents.PISTON_EXTEND; }

    @Override
    public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean act = be.animActive();
        float p = act ? be.animProgress(pt) : 0f;
        float time = be.animTime(pt);
        float bagPhase = act ? sm(.90f, .97f, p) : 0f;
        float cyc = Math.min(.9999f, p / .9f) * PLIES;           // plies are laid over the first 90%, then bag
        int ply = act ? Math.min(PLIES - 1, (int) cyc) : 0;
        float u = act ? (p >= .9f ? 1f : cyc - (int) cyc) : 0f;
        int laid = act ? (p >= .9f ? PLIES : ply + (u >= .85f ? 1 : 0)) : 0;

        // ---- stage timeline for the cutter + arm
        float fe = XC;                  // sheet front edge
        float gx = 18f, cz = 16f;       // gantry x, carriage z
        boolean cutting = false;
        boolean plyOnTable = false;     // cut ply lying on the table, waiting for the arm
        boolean plyInHand = false;
        float armYaw = 180f, armD = 14.5f, armH = 8f;
        float used = (ply + u * .5f) / PLIES;
        if (act && p < .9f) {
            if (u < .25f) { fe = XC + PLY_LEN * sm(0, .25f, u); }
            else if (u < .55f) {
                fe = XC + PLY_LEN;
                float v = (u - .25f) / .30f;
                gx = v < .2f ? lerp(18f, XC - 1.5f, sm(0, .2f, v)) : v < .8f ? XC - 1.5f : lerp(XC - 1.5f, 18f, sm(.8f, 1f, v));
                cz = v < .2f ? 7f : v < .8f ? lerp(7f, 25f, (v - .2f) / .6f) : 25f;
                cutting = v > .2f && v < .8f;
                if (v >= .8f) fe = XC;
                else if (v > .2f) fe = XC + PLY_LEN;   // still joined until the knife is through (shown by cutLine below)
            } else { fe = XC; }
            if (u >= .5f && u < .62f) plyOnTable = true;
            else if (u >= .62f && u < .85f) plyInHand = true;
            // arm
            if (u < .55f) { armYaw = 180; armD = 14.5f; armH = 8; }
            else if (u < .62f) { float k = sm(.55f, .62f, u); armH = lerp(8f, -.2f, k); }
            else if (u < .68f) { armH = lerp(-.2f, 8f, sm(.62f, .68f, u)); }
            else if (u < .80f) { float k = sm(.68f, .80f, u); armYaw = lerp(180f, 0f, k); armD = lerp(14.5f, 13f, k); armH = 8f; }
            else if (u < .85f) { armYaw = 0; armD = 13f; armH = lerp(8f, 2.2f + .3f * ply, sm(.80f, .85f, u)); }
            else { float k = sm(.85f, 1f, u); armYaw = lerp(0f, 180f, k); armD = lerp(13f, 14.5f, k); armH = lerp(2.2f + .3f * ply, 8f, Math.min(1f, k * 3f)); }
        } else if (act) { armYaw = 0; armD = 13f; armH = 9f; }
        else { armYaw = 180; armD = 14.5f; armH = 8f; }
        if (!act) { fe = XC + PLY_LEN * .45f; }

        Mesh mm = MeshDraw.pick("shops");
        if (mm != null) {
            boolean far = MeshDraw.far(be.getBlockPos());
            MeshDraw.part(r, mm, far, "lu");
            // fabric: roll, web to the guide roller, sheet on the bed, the cut ply
            float rad = 3.6f - 1.5f * clamp(used), ay = 17.5f - rad, web = (float) Math.toDegrees(Math.atan2(ay - 14.9f, 3.1f));
            r.sprite("paint_white").tint(0xFFD9C9A5).cylinder(2, 3.5f, 17.5f, 16, 1.5f, 17.6f, 12);
            r.sprite("carbon").noTint().cylinder(2, 3.5f, 17.5f, 16, rad, 16.4f, 20);
            r.push().rotate(2, -web, 3.7f, ay, 0).box(3.7f, ay - .2f, 7.2f, 3.7f + (float) Math.hypot(3.1f, ay - 14.9f), ay + .2f, 24.8f).pop();
            if (fe > 7.5f) r.box(6.8f, 13.03f, 7.2f, fe, 13.35f, 24.8f);
            if (plyOnTable) r.box(XC + .3f, 13.03f, 7.2f, XC + PLY_LEN, 13.35f, 24.8f);
            // knife bridge
            MeshDraw.moved(r, mm, far, "lu_gan", gx, 0, 0);
            MeshDraw.moved(r, mm, far, "lu_car", gx, 0, cz);
            float up = cutting ? (float) Math.sin(time * 70f) * 0.9f : 1;
            r.sprite("steel_bare").tint(0xFFE4E8F0).box(gx + 1.55f, 13.3f + up, cz - .5f, gx + 1.85f, 16.6f, cz + .5f);
            r.sprite("paint_red").glow(act).tint(act ? 0xFFFF5A44 : 0xFF6A2A24).cylinder(1, gx + 2.6f, 26.6f, 15.8f, 0.8f, 1.8f, 10).glow(false).noTint();
            // plies on the mould, then the bag
            for (int i = 0; i < laid; i++) r.sprite("carbon").tint(0xFF34353C).cylinder(2, 40, 14.2f, 16, 5.3f + .3f * i, 17.5f, 24);
            if (bagPhase > 0) {
                r.sprite("glass").tint(0x7A9FD4F0).push().translate(0, (1 - bagPhase) * 10f, 0);
                r.cylinder(2, 40, 14.2f, 16, 6.7f + .3f * laid - .5f * bagPhase, 21f, 20).pop();
                r.sprite("paint_yellow").noTint().box(33.6f, 13.0f, 5, 34.6f, 13.7f, 27).box(45.4f, 13.0f, 5, 46.4f, 13.7f, 27);
            }
            boolean pump = bagPhase > .5f;
            r.sprite("paint_green").glow(pump).tint(pump ? 0xFF55FF55 : 0xFF2F5530).cylinder(1, 45.6f, 8.3f, 28.7f, 0.8f, 0.7f, 8).glow(false).noTint();
            // arm
            float reach = (float) Math.min(Math.hypot(armD, armH), 2 * L - .05f), lift = (float) Math.atan2(armH, armD), q = (float) Math.acos(reach / (2 * L));
            float a1 = (float) Math.toDegrees(lift + q), a2 = (float) Math.toDegrees(lift - q);
            r.push().translate(ARM_X, SHOULDER_Y, ARM_Z);
            r.pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(armYaw));
            MeshDraw.part(r, mm, far, "lu_sh");
            r.push().rotate(2, a1, 0, 0, 0);
            MeshDraw.part(r, mm, far, "lu_a1");
            r.translate(L, 0, 0).rotate(2, a2 - a1, 0, 0, 0);
            MeshDraw.part(r, mm, far, "lu_a2");
            r.translate(L, 0, 0).rotate(2, -a2, 0, 0, 0);
            MeshDraw.part(r, mm, far, "lu_wr");
            if (plyInHand) r.sprite("carbon").tint(0xFF2C2D34).box(-PLY_LEN / 2f, -4.35f, -8f, PLY_LEN / 2f, -4.0f, 8f).noTint();
            r.pop().pop();
            // operator screen
            r.sprite("control_screen").glow(true).box(22.3f, 11.8f, 30.47f, 30.7f, 18.2f, 30.6f, 8);
            r.sprite("paint_green").tint(0xFF55FF77).box(23, 12.5f, 30.6f, 23.02f + 7 * (act ? p : 0), 13.6f, 30.7f, 8).glow(false).noTint();
            return;
        }
        cutterTable(r, time, act);
        roll(r, used, fe, act, plyOnTable, u);
        gantry(r, gx, cz, time, cutting, act);
        layupTable(r, laid, ply, bagPhase, act, time, p);
        robot(r, armYaw, armD, armH, plyInHand, act);
        hmi(r, act, p);
    }

    // ------------------------------------------------------------------ cutter table + vacuum box
    private void cutterTable(RenderCtx r, float time, boolean act) {
        r.sprite("paint_dark").noTint();
        for (float x : new float[]{1.5f, 20.5f}) for (float z : new float[]{3.5f, 26.5f}) r.box(x, 0, z, x + 2, 11, z + 2);
        r.box(2, 2.5f, 4, 22, 3.5f, 28);
        r.sprite("paint_blue");
        r.box(4, 3.5f, 7, 20, 9.5f, 25);                         // vacuum plenum
        r.sprite("vent_grille").box(4.1f, 5, 25, 19.9f, 9, 25.2f, 8);
        r.sprite("paint_dark");
        r.box(1, 9.8f, 3, 23, 11, 29);
        r.sprite("vent_grille").noTint();
        r.box(1.3f, 11, 3.3f, 22.7f, 13, 28.7f);                  // perforated vacuum bed
        r.sprite("steel_bare").tint(0xFF9AA2B0);
        r.box(.5f, 11, 2.5f, 1.3f, 13.4f, 29.5f); r.box(22.7f, 11, 2.5f, 23.5f, 13.4f, 29.5f);
        r.box(.5f, 11, 2.5f, 23.5f, 13.4f, 3.3f); r.box(.5f, 11, 28.7f, 23.5f, 13.4f, 29.5f);
        // vacuum fan on the plenum (side), spinning
        float fan = act ? time * 600f : 0;
        r.sprite("chrome").noTint();
        r.cylinder(2, 12, 6.5f, 25.4f, 2.8f, 0.6f, 10);
        r.push().rotate(2, fan, 12, 6.5f, 0);
        r.box(8.8f, 6.1f, 25.7f, 15.2f, 6.9f, 26.1f); r.box(11.6f, 3.3f, 25.7f, 12.4f, 9.7f, 26.1f);
        r.pop();
        // hose from plenum down to a pump
        r.sprite("rubber_black").cylinder(2, 4, 5, 28, 1.4f, 4, 8);
        r.sprite("paint_dark");
        r.noTint();
    }

    // ------------------------------------------------------------------ roll and sheet
    private void roll(RenderCtx r, float used, float fe, boolean act, boolean plyOnTable, float u) {
        float rad = 3.6f - 1.5f * clamp(used);
        float axleY = 17.5f;
        r.sprite("paint_yellow").noTint();
        r.box(1.5f, 11, 2.5f, 5.5f, 20.5f, 4.5f); r.box(1.5f, 11, 27.5f, 5.5f, 20.5f, 29.5f);
        r.sprite("chrome");
        r.cylinder(2, 3.5f, axleY, 16, 1.0f, 26, 8);
        r.sprite("paint_white").tint(0xFFD9C9A5);
        r.cylinder(2, 3.5f, axleY, 16, 1.5f, 17.6f, 10);          // cardboard core
        r.sprite("carbon").noTint();
        r.cylinder(2, 3.5f, axleY, 16, rad, 16.4f, 16);           // the fabric roll
        // guide roller + the fabric leaving the roll
        r.sprite("chrome").cylinder(2, 6.8f, 14.2f, 16, .9f, 18, 8);
        r.sprite("carbon");
        float ax = 3.5f + .2f, ay = axleY - rad, bx = 6.8f, by = 14.9f;
        float ang = (float) Math.toDegrees(Math.atan2(ay - by, bx - ax));
        float len = (float) Math.hypot(bx - ax, ay - by);
        r.push().rotate(2, -ang, ax, ay, 0).box(ax, ay - .2f, 7.2f, ax + len, ay + .2f, 24.8f).pop();
        // sheet on the table, from the guide roller to the front edge
        float x1 = fe;
        if (x1 > 7.5f) r.box(6.8f, 13.0f, 7.2f, x1, 13.45f, 24.8f);
        if (plyOnTable) r.box(XC + .3f, 13.0f, 7.2f, XC + PLY_LEN, 13.45f, 24.8f);
        r.noTint();
    }

    // ------------------------------------------------------------------ gantry with oscillating knife
    private void gantry(RenderCtx r, float gx, float cz, float time, boolean cutting, boolean act) {
        // rails already part of the table frame; bridge
        r.sprite("paint_yellow").noTint();
        r.box(gx, 11.5f, .8f, gx + 3.4f, 24, 3.0f);
        r.box(gx, 11.5f, 29f, gx + 3.4f, 24, 31.2f);
        r.box(gx - .4f, 22.4f, .8f, gx + 3.8f, 25.2f, 31.2f);
        r.sprite("paint_dark");
        r.box(gx - .5f, 10.6f, .4f, gx + 3.9f, 11.6f, 3.4f); r.box(gx - .5f, 10.6f, 28.6f, gx + 3.9f, 11.6f, 31.6f);
        // carriage + head
        r.sprite("paint_dark");
        r.box(gx - .8f, 19.6f, cz - 3, gx + 4.2f, 22.6f, cz + 3);
        r.sprite("chrome");
        r.box(gx + .6f, 16.4f, cz - 1, gx + 2.8f, 19.6f, cz + 1);
        float osc = cutting ? (float) Math.sin(time * 70f) * 0.9f : 0f;
        r.sprite("steel_bare").tint(0xFFE4E8F0);
        float bx = gx + 1.7f;
        r.box(bx - .15f, 13.3f + osc + (cutting ? 0 : 1.0f), cz - .8f, bx + .15f, 16.6f, cz + .8f);
        if (cutting) {
            r.sprite("paint_yellow").glow(true).tint(0xFFFFE070);
            r.box(bx - .5f, 13.3f, cz - .3f, bx + .5f, 13.8f, cz + .3f);
            r.glow(false);
        }
        // beacon
        r.sprite("paint_red").glow(act).tint(act ? 0xFFFF5A44 : 0xFF6A2A24).box(gx + 1, 25.2f, 15, gx + 2.4f, 27.2f, 16.6f);
        r.glow(false).noTint();
    }

    // ------------------------------------------------------------------ layup table, mold, bag, hose
    private void layupTable(RenderCtx r, int laid, int ply, float bag, boolean act, float time, float p) {
        r.sprite("paint_dark").noTint();
        for (float x : new float[]{33.5f, 44.5f}) for (float z : new float[]{4.5f, 25.5f}) r.box(x, 0, z, x + 2, 11, z + 2);
        r.box(34, 2.5f, 5, 46, 3.5f, 27);
        r.box(33, 9.8f, 4, 47, 11, 28);
        r.sprite("paint_olive").noTint();
        r.box(33, 11, 4, 47, 13, 28);
        r.sprite("steel_bare").tint(0xFFA8B0BC);
        r.box(32.6f, 11, 3.6f, 47.4f, 13.4f, 4.4f); r.box(32.6f, 11, 27.6f, 47.4f, 13.4f, 28.4f);
        // mold tool: curved half-barrel
        r.sprite("paint_blue").noTint();
        r.box(35, 13.0f, 6, 45, 14.2f, 26);
        r.sprite("steel_bare").tint(0xFF6B7380);
        r.cylinder(2, 40, 14.2f, 16, 5.0f, 19.5f, 18);
        // laid plies
        r.sprite("carbon").tint(0xFF34353C);
        float rad = 5.0f;
        for (int i = 0; i < laid; i++) { rad += .3f; r.cylinder(2, 40, 14.2f, 16, rad, 17.5f, 18); }
        // vacuum bag settles over the part at the end
        float top = 6.2f + 0.3f * laid;
        if (bag > 0f) {
            float lift = (1 - bag) * 10f;
            r.sprite("glass").tint(0x7A9FD4F0);
            r.push().translate(0, lift, 0);
            r.cylinder(2, 40, 14.2f, 16, top + .5f - .5f * bag, 21f, 18);
            r.pop();
            r.sprite("paint_yellow").noTint();
            r.box(33.6f, 13.0f, 5, 35, 13.9f, 27); r.box(45, 13.0f, 5, 46.4f, 13.9f, 27);
        }
        // vacuum hose + pump under the table
        r.sprite("rubber_black").noTint();
        float sag = bag > 0 ? 0f : 0.4f;
        r.cylinder(2, 40, 14.5f, 28.6f, .9f, 2.4f, 8);
        r.cylinder(1, 40, 9.5f, 29.8f, .9f, 9f, 8);
        r.cylinder(0, 42.5f, 5f, 29.8f, .9f, 6f, 8);
        r.sprite("paint_dark").box(44, 2, 26.5f, 48, 8, 31);
        float pulse = bag > 0.5f ? (float) (Math.sin(time * 12) * .5 + .5) : 0;
        r.sprite("paint_green").glow(bag > .5f).tint(bag > .5f ? 0xFF55FF55 : 0xFF2F5530).box(45, 8, 27.5f, 47, 9.2f, 29);
        r.sprite("chrome").glow(false).noTint().box(44.5f, 4 + pulse, 26f, 47.5f, 5 + pulse, 26.4f);
        r.noTint();
    }

    // ------------------------------------------------------------------ robot arm
    private void robot(RenderCtx r, float yaw, float d, float h, boolean plyInHand, boolean act) {
        r.sprite("paint_dark").noTint();
        r.box(ARM_X - 4.5f, 0, ARM_Z - 4.5f, ARM_X + 4.5f, 2, ARM_Z + 4.5f);
        r.sprite("warning_stripes").box(ARM_X - 4.5f, 2, ARM_Z - 4.5f, ARM_X + 4.5f, 3, ARM_Z + 4.5f);
        r.sprite("paint_yellow");
        r.box(ARM_X - 3, 3, ARM_Z - 3, ARM_X + 3, 12, ARM_Z + 3);
        r.sprite("paint_dark").cylinder(1, ARM_X, 12.6f, ARM_Z, 3.6f, 1.2f, 12);
        // IK in the arm plane
        float D = (float) Math.min(Math.hypot(d, h), 2 * L - .05f);
        float base = (float) Math.atan2(h, d);
        float q = (float) Math.acos(D / (2 * L));
        float a1 = (float) Math.toDegrees(base + q), a2 = (float) Math.toDegrees(base - q);
        r.push().translate(ARM_X, SHOULDER_Y, ARM_Z);
        r.pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(yaw));
        r.sprite("paint_yellow").noTint();
        r.box(-2.2f, -3.6f, -2.8f, 2.2f, 1.6f, 2.8f);            // shoulder housing
        r.sprite("chrome").cylinder(2, 0, 0, 0, 2.2f, 5.8f, 12);
        r.push().rotate(2, a1, 0, 0, 0);
        r.sprite("paint_yellow").box(0, -1.4f, -1.3f, L, 1.4f, 1.3f);
        r.sprite("paint_dark").box(1.5f, -1.5f, -1.4f, 2.5f, 1.5f, 1.4f);
        r.translate(L, 0, 0);
        r.sprite("chrome").cylinder(2, 0, 0, 0, 1.8f, 4.6f, 10);
        r.rotate(2, a2 - a1, 0, 0, 0);
        r.sprite("paint_yellow").box(0, -1.0f, -1.0f, L, 1.0f, 1.0f);
        r.translate(L, 0, 0);
        r.sprite("chrome").cylinder(2, 0, 0, 0, 1.3f, 3.6f, 10);
        r.rotate(2, -a2, 0, 0, 0);
        // wrist, stem, suction pad (always pointing down)
        r.sprite("paint_dark").box(-1.0f, -1.6f, -1.0f, 1.0f, 0, 1.0f);
        r.sprite("chrome").box(-.4f, -3.4f, -.4f, .4f, -1.6f, .4f);
        r.sprite("rubber_black").box(-3.0f, -4.0f, -4.6f, 3.0f, -3.4f, 4.6f);
        if (plyInHand) {
            r.sprite("carbon").tint(0xFF2C2D34);
            r.box(-PLY_LEN / 2f, -4.35f, -8f, PLY_LEN / 2f, -4.0f, 8f);
        }
        r.pop().pop();
        r.noTint();
    }

    // ------------------------------------------------------------------ HMI
    private void hmi(RenderCtx r, boolean act, float p) {
        r.sprite("paint_dark").noTint();
        r.box(24.5f, 0, 27, 28.5f, 11, 30);
        r.box(21.5f, 11, 26.5f, 31.5f, 19, 30.5f);
        r.sprite("control_screen").glow(true).box(22.3f, 11.8f, 30.5f, 30.7f, 18.2f, 30.8f);
        // progress bar + status
        r.sprite("paint_dark").glow(false).box(23, 12.5f, 30.8f, 30, 13.6f, 31.0f);
        r.sprite("paint_green").glow(true).tint(0xFF55FF77).box(23, 12.5f, 30.9f, 23 + 7 * (act ? p : 0), 13.6f, 31.15f);
        for (int i = 0; i < 6; i++) {
            boolean on = act && p >= i / 6f;
            r.sprite("paint_white").glow(on).tint(on ? 0xFF9FD8FF : 0xFF3A4A5A).box(23 + i * 1.2f, 15, 30.9f, 23.8f + i * 1.2f, 17.4f, 31.1f);
        }
        r.glow(false).noTint();
        r.sprite("red_button").box(29.8f, 9.2f, 29.6f, 31.2f, 10.6f, 30.4f);
    }
}
