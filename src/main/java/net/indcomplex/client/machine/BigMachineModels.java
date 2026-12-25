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
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import static net.indcomplex.client.machine.MachineModels.*;

/** Tier-4 production cells: bigger machines with built-in feeders and more parts per cycle. Model space in pixels. */
final class BigMachineModels {
    private BigMachineModels() {}

    static void init() {
        register(MachineType.BAR_FED_LATHE, new BarFedLathe());
        register(MachineType.HMC, new Hmc());
        register(MachineType.LASER_CELL, new LaserCell());
        register(MachineType.ROBOTIC_LINE, new RoboticLine());
    }

    static ItemStack product(MultiblockBlockEntity be) {
        if (be instanceof ProductionMachineBlockEntity m) {
            if (m.job() != null) return m.job().result();
            return m.displayStock();
        }
        return ItemStack.EMPTY;
    }
    static float smooth(float u) { u = Mth.clamp(u, 0, 1); return u * u * (3 - 2 * u); }

    // ------------------------------------------------------------------ twin-spindle bar-fed lathe (5x2x2)
    static final class BarFedLathe implements MachineModel {
        static final float AY = 20, AZ = 15, XS = 41, XE = 52, R0 = 2.6f, RF = 1.5f, PARK = 59, STUB = 1.5f, PART_X = XS + STUB;

        /** Cycle: bar feed, rough+finish turning, sub-spindle pick-up, part-off, sub-spindle pulls the part away. */
        static final class St {
            int phase = -1; float feedEnd = XE, subFace = PARK, toolX = XE + 3, toolR = R0 + 2; boolean toolOn; Turn turn;
        }
        St state(MultiblockBlockEntity be, float pt) {
            St s = new St();
            if (!be.animActive()) return s;
            float p = be.animProgress(pt);
            if (p < 0.08f) { s.phase = 0; s.feedEnd = Mth.lerp(p / 0.08f, PART_X, XE); }
            else if (p < 0.62f) {
                s.phase = 1; s.turn = new Turn(true, (p - 0.08f) / 0.54f, XS, XE, R0, RF, 4);
                s.toolX = s.turn.toolX; s.toolR = s.turn.toolR; s.toolOn = !s.turn.retract;
            } else if (p < 0.72f) { s.phase = 2; s.subFace = Mth.lerp(smooth((p - 0.62f) / 0.1f), PARK, XE); }
            else if (p < 0.82f) {
                s.phase = 3; s.subFace = XE; float u = (p - 0.72f) / 0.1f;
                s.toolX = PART_X; s.toolR = Mth.lerp(u, RF + 1.5f, 0.2f); s.toolOn = u > 0.15f;
            } else { s.phase = 4; s.subFace = Mth.lerp(smooth((p - 0.82f) / 0.18f), XE, PARK); }
            return s;
        }
        static void jaws(RenderCtx r, float x0, float x1, float rad) {
            for (int i = 0; i < 3; i++) { r.push().rotate(0, i * 120, 0, AY, AZ); r.box(x0, AY + rad, AZ - .7f, x1, AY + rad + 1.8f, AZ + .7f); r.pop(); }
        }
        /** The bar in the main spindle as far as the cycle has cut it (drawn inside the spindle's turn, sprite already set). */
        static void stock(RenderCtx r, St s) {
            switch (s.phase) {
                case 0 -> r.cylinder(0, (XS + s.feedEnd) / 2, AY, AZ, R0, s.feedEnd - XS, 10);
                case 1 -> s.turn.drawStock(r, XS, XE, R0, AY, AZ);
                case 2 -> r.cylinder(0, (XS + XE) / 2, AY, AZ, RF, XE - XS, 10);
                case 3 -> {
                    float g0 = PART_X - 0.3f, g1 = PART_X + 0.3f;
                    r.cylinder(0, (XS + g0) / 2, AY, AZ, RF, g0 - XS, 10)
                     .cylinder(0, PART_X, AY, AZ, Math.max(0.15f, s.toolR), 0.6f, 10)
                     .cylinder(0, (g1 + XE) / 2, AY, AZ, RF, XE - g1, 10);
                }
                case 4 -> r.cylinder(0, (XS + PART_X) / 2, AY, AZ, RF, PART_X - XS, 10);
                default -> r.cylinder(0, (XS + XE) / 2, AY, AZ, R0, XE - XS, 10);
            }
        }
        private void drawMesh(MultiblockBlockEntity be, RenderCtx r, float pt, Mesh mesh, St s, String metal) {
            boolean far = MeshDraw.far(be.getBlockPos());
            MeshDraw.part(r, mesh, far, "body");
            r.sprite(metal).noTint();
            for (int i = 0; i < 4; i++) r.cylinder(0, 13, 13.3f + i * 0.35f, 17.8f + i * 1.3f, 0.6f, 20, 8);
            MeshDraw.moved(r, mesh, far, "pusher", be.animActive() ? 4 + 18 * be.animProgress(pt) : 4, 0, 0);
            float a = spin(be, pt, 1800), sf = s.subFace, tx = s.toolX, tz = AZ + s.toolR;
            r.push().rotate(0, a, 0, AY, AZ);
            MeshDraw.part(r, mesh, far, "chuck");
            r.sprite(metal).noTint();
            stock(r, s);
            r.pop();
            MeshDraw.moved(r, mesh, far, "subslide", sf, 0, 0);
            r.push().rotate(0, -a, 0, AY, AZ);
            MeshDraw.moved(r, mesh, far, "subchuck", sf, 0, 0);
            if (s.phase == 4) { r.sprite(metal).noTint(); r.cylinder(0, sf - (XE - PART_X) / 2, AY, AZ, RF, XE - PART_X, 10); }
            r.pop();
            MeshDraw.moved(r, mesh, far, "saddle", tx, 0, 0);
            r.push().translate(tx, 0, tz);
            MeshDraw.part(r, mesh, far, "slide");
            MeshDraw.spun(r, mesh, far, "turret", 2, s.phase == 3 ? 45 : 0, 0, AY, 7);
            MeshDraw.part(r, mesh, far, s.phase == 3 ? "blade" : "tool");
            r.pop();
            if (be instanceof ProductionMachineBlockEntity m && m.running()) item(r, product(be), 64.5f, 15, 15, 0.45f, 30, be, r.light());
            screen(r, be, 73.5f, 21, 78.5f, 28, 29);
            MeshDraw.lamps(r, mesh, far, be instanceof ProductionMachineBlockEntity m && m.running());
            MeshDraw.part(r, mesh, far, "glass");
            r.noTint();
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            int light = 0xFFE4E8EC, accent = 0xFFE8A417;
            St s = state(be, pt);
            String metal = metalSprite(be.animMetal());
            Mesh mesh = MeshDraw.pick("barlathe");
            if (mesh != null) { drawMesh(be, r, pt, mesh, s, metal); return; }
            // ---- bar feeder: cabinet, magazine of bars, feed channel, pusher
            r.sprite("rubber_black").box(0.5f, 0, 8.5f, 25.5f, 0.8f, 23.5f);
            r.sprite("paint_light").tint(light).box(1, 0.8f, 9, 25, 11, 23);
            r.sprite("paint_yellow").tint(accent).box(1, 10.5f, 8.8f, 25, 11.5f, 23.2f);
            r.noTint().sprite("paint_dark").box(2, 11.5f, 17, 24, 12.5f, 23).box(2, 11.5f, 21.5f, 3, 17, 23).box(23, 11.5f, 21.5f, 24, 17, 23);
            r.sprite(metal);
            for (int i = 0; i < 4; i++) r.cylinder(0, 13, 13.3f + i * 0.35f, 17.8f + i * 1.3f, 0.6f, 20, 8);
            r.sprite("paint_dark").box(4, 11.5f, AZ - 1, 6, AY - 1, AZ + 1).box(19, 11.5f, AZ - 1, 21, AY - 1, AZ + 1);
            r.sprite("steel_bare").cylinder(0, 21.5f, AY, AZ, 1.6f, 37, 10);
            float pusher = be.animActive() ? 4 + 18 * be.animProgress(pt) : 4;
            r.sprite("paint_yellow").tint(accent).box(pusher - 1.5f, AY + 1.4f, AZ - 1, pusher + 1.5f, AY + 3, AZ + 1);
            r.noTint();
            // ---- enclosure x 26..72
            float X0 = 26, X1 = 72;
            r.sprite("rubber_black").box(X0, 0, 2, X1, 1, 31);
            r.sprite("paint_light").tint(light).box(X0, 1, 2, X1, 12, 31);
            r.sprite("paint_yellow").tint(accent).box(X0, 11, 30.9f, X1, 12, 31.2f, 8);
            r.sprite("paint_light").tint(light).box(X0, 12, 2, X1, 31, 4).box(X0, 12, 4, X0 + 2, AY - 2.5f, 30).box(X0, AY + 2.5f, 4, X0 + 2, 31, 30)
                    .box(X0, 12, 4, X0 + 2, 31, AZ - 2.5f).box(X0, 12, AZ + 2.5f, X0 + 2, 31, 30)
                    .box(X1 - 2, 12, 4, X1, 31, 30).box(X0, 29, 4, X1, 31, 30).box(X0 + 2, 12, 28, X1 - 2, 15, 30).box(X0 + 2, 27, 28, X1 - 2, 29, 30);
            r.sprite("paint_yellow").tint(accent).box(X0, 29, 29.8f, X1, 30, 30.2f, 8);
            r.noTint().sprite("vent_grille").box(X1, 16, 8, X1 + 0.05f, 26, 22, 32);
            r.sprite("paint_dark").box(X0 + 2, 15, 28.5f, X0 + 3, 27, 29.5f).box(49, 15, 28.5f, 50, 27, 29.5f).box(X1 - 3, 15, 28.5f, X1 - 2, 27, 29.5f);
            r.sprite("chrome").box(47, 18, 29.5f, 48, 24, 30.5f).box(51, 18, 29.5f, 52, 24, 30.5f);
            // interior: bed, main headstock, sub-spindle rails
            r.sprite("steel_bare").box(X0 + 2, 12, 4, X1 - 2, 13, 28);
            r.sprite("cast_iron").box(X0 + 3, 13, 6, X1 - 3, 16, 26);
            r.sprite("paint_dark").box(X0 + 2, 13, 6, 37, 27.5f, 24);
            r.sprite("chrome").box(43, 16, 7, X1 - 3, 16.6f, 8.2f).box(43, 16, 21.8f, X1 - 3, 16.6f, 23);
            // main spindle + bar stock (spinning)
            float a = spin(be, pt, 1800);
            r.push().rotate(0, a, 0, AY, AZ);
            r.sprite("chrome").cylinder(0, 39, AY, AZ, 4.4f, 4, 12);
            r.sprite("paint_dark"); jaws(r, 40.5f, 42, 2.4f);
            r.sprite(metal);
            stock(r, s);
            r.pop();
            // sub-spindle on its slide (counter-rotating), carries the finished part away
            float sf = s.subFace;
            r.sprite("paint_dark").box(sf + 3, 16.6f, 7, sf + 10, 27.5f, 23);
            r.push().rotate(0, -a, 0, AY, AZ);
            r.sprite("chrome").cylinder(0, sf + 1.5f, AY, AZ, 3.4f, 3, 12);
            r.sprite("paint_dark"); jaws(r, sf - 1, sf, 1.6f);
            if (s.phase == 4) r.sprite(metal).cylinder(0, sf - (XE - PART_X) / 2, AY, AZ, RF, XE - PART_X, 10);
            r.pop();
            // turret on the cross slide
            float tx = s.toolX, tz = AZ + s.toolR;
            r.sprite("cast_iron").box(tx - 4, 16, 18, tx + 4, 17.5f, 27);
            r.sprite("paint_dark").box(tx - 3, 17.5f, tz + 4, tx + 3, AY - 2, tz + 10);
            r.push().rotate(2, s.phase == 3 ? 45 : 0, tx, AY, tz + 7);
            r.sprite("paint_light").tint(light).cylinder(2, tx, AY, tz + 7, 4.5f, 4, 8);
            r.noTint().sprite("steel_bare");
            for (int i = 0; i < 8; i++) { r.push().rotate(2, i * 45, tx, AY, tz + 7); r.box(tx - 1, AY + 4, tz + 5.5f, tx + 1, AY + 5.5f, tz + 8.5f); r.pop(); }
            r.pop();
            if (s.phase == 3) r.sprite("steel_bare").box(tx - .2f, AY - .8f, tz, tx + .2f, AY + .8f, tz + 5);   // parting blade
            else r.sprite("steel_bare").box(tx - .5f, AY - .5f, tz, tx + .5f, AY + .5f, tz + 5);
            r.sprite("paint_blue").tint(0xFF3A6FB0).cylinder(0, tx + 2, AY + 3, tz + 1, 0.35f, 3, 6);
            r.noTint();
            // parts catcher + bin, pendant, chip conveyor, light stack
            r.sprite("steel_bare").box(60, 13, 9, 69, 14, 21);
            if (be instanceof ProductionMachineBlockEntity m && m.running()) item(r, product(be), 64.5f, 15, 15, 0.45f, 30, be, r.light());
            r.sprite("paint_light").tint(light).box(72.5f, 1, 22, 79.5f, 30, 29);
            r.noTint();
            screen(r, be, 73.5f, 21, 78.5f, 28, 29);
            r.sprite("control_panel").box(73.5f, 13, 29, 78.5f, 20, 29.2f, 8);
            r.sprite("red_button").box(75, 8, 29, 77.5f, 10.5f, 29.4f);
            r.sprite("paint_dark").box(72.5f, 1, 4, 79.5f, 9, 14).box(74.5f, 9, 4, 79.5f, 16, 9);
            lightStack(r, be, 67, 31, 26);
            r.sprite("glass").box(X0 + 3, 15, 28.8f, X1 - 3, 27, 29.2f);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            St s = state(be, pt);
            return s.toolOn ? new float[]{s.toolX, AY, AZ + s.toolR} : null;
        }
    }

    // ------------------------------------------------------------------ horizontal machining center + pallet pool (5x3x3)
    static final class Hmc implements MachineModel {
        static final float CX = 31, CZ = 24, HALF = 3, PART = 1.8f, FACE_X = CX - HALF - PART;
        /** {B angle, tool tip x, y, z, cutting}. Four tombstone faces per cycle, two parts per face = 8 parts. */
        float[] state(MultiblockBlockEntity be, float pt) {
            float rest = FACE_X - 6;
            if (!be.animActive()) return new float[]{0, rest, 26, CZ, 0};
            float p = Math.min(be.animProgress(pt), 0.9999f) * 4; int k = (int) p; float u = p - k;
            if (u < 0.15f) return new float[]{(k - 1 + smooth(u / 0.15f)) * 90, rest, 26, CZ, 0};
            float[] pk = pocket((u - 0.15f) / 0.85f, 1, 6);
            return new float[]{k * 90, FACE_X, Mth.lerp(pk[1], 17f, 31f), Mth.lerp(pk[0], CZ - 2.2f, CZ + 2.2f), 1};
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            int body = 0xFFE8EAEC, navy = 0xFF24365E, yellow = 0xFFF2C230;
            float W = 50, F = 48, H = 46;
            Mesh m = MeshDraw.pick("hmc");
            if (m != null) { mesh(be, r, m, pt); return; }
            float[] s = state(be, pt);
            r.sprite("rubber_black").box(0, 0, 2, W, 1, F);
            r.sprite("paint_light").tint(body).box(0, 1, 2, W, 10, F);
            r.sprite("paint_blue").tint(navy).box(0, 9, F - .1f, W, 10, F + .2f, 8);
            r.sprite("paint_light").tint(body).box(0, 10, 2, W, H, 4).box(0, 10, 4, 2, H, F - 2).box(W - 2, 10, 4, W, H, F - 2)
                    .box(0, H - 2, 4, W, H, F - 2).box(2, 10, F - 2, W - 2, 13, F).box(2, 40, F - 2, W - 2, H - 2, F);
            r.sprite("paint_blue").tint(navy).box(0, H - 2, F - .2f, W, H - 1, F + .2f, 8);
            r.noTint().sprite("vent_grille").box(-0.05f, 24, 12, 0, 36, 30, 16);
            r.sprite("paint_dark").box(2, 13, F - 1.5f, 3, 40, F - .5f).box(W - 3, 13, F - 1.5f, W - 2, 40, F - .5f).box(W / 2 - .5f, 13, F - 1.5f, W / 2 + .5f, 40, F - .5f);
            r.sprite("chrome").box(W / 2 - 3, 22, F - .5f, W / 2 - 2, 30, F + .5f).box(W / 2 + 2, 22, F - .5f, W / 2 + 3, 30, F + .5f);
            r.sprite("steel_bare").box(2, 10, 4, W - 2, 11, F - 2);
            // chain tool magazine (back left)
            r.sprite("paint_light").tint(body).box(3, 11, 5, 12, 44, 10.5f);
            r.noTint().sprite("chrome");
            for (int i = 0; i < 10; i++) r.cylinder(2, 7.5f, 13.5f + i * 3, 11, 1.0f, 1.2f, 6);
            // column + spindle head (moves Y/Z), ram extends in X
            float tipX = s[1], ty = s[2], tz = s[3], nose = tipX - 4.5f;
            r.sprite("paint_dark").box(3, 11, 12, 11, 44, 36);
            r.sprite("chrome").box(11, 12, 13, 11.6f, 43, 14).box(11, 12, 34, 11.6f, 43, 35);
            r.sprite("paint_light").tint(body).box(11.6f, ty - 4.5f, tz - 4.5f, nose - 2, ty + 4.5f, tz + 4.5f);
            r.noTint();
            float a = spin(be, pt, 2400);
            r.push().rotate(0, a, 0, ty, tz);
            r.sprite("chrome").cylinder(0, nose - 1, ty, tz, 2.4f, 2, 10);
            r.sprite("steel_bare").cylinder(0, tipX - 2.25f, ty, tz, 0.7f, 4.5f, 6);
            r.pop();
            r.sprite("paint_blue").tint(0xFF3A6FB0).cylinder(0, nose - 1, ty + 3.2f, tz + 2.5f, 0.35f, 4, 6);
            r.noTint();
            // rotary table (B axis), pallet, tombstone with 8 parts
            r.sprite("cast_iron").box(19, 11, 13, 43, 14, 35);
            r.push().rotate(1, s[0], CX, 0, CZ);
            r.sprite("steel_bare").box(CX - 8, 14, CZ - 8, CX + 8, 15.5f, CZ + 8);
            r.sprite("paint_dark").box(CX - HALF, 15.5f, CZ - HALF, CX + HALF, 33, CZ + HALF);
            for (int f = 0; f < 4; f++) {
                r.push().rotate(1, f * 90, CX, 0, CZ);
                r.sprite(metalSprite(be.animMetal()))
                        .box(CX - HALF - PART, 16.5f, CZ - 2.5f, CX - HALF, 21.5f, CZ + 2.5f)
                        .box(CX - HALF - PART, 26.5f, CZ - 2.5f, CX - HALF, 31.5f, CZ + 2.5f);
                r.sprite("paint_dark").box(CX - HALF - PART - .4f, 23.5f, CZ - 1, CX - HALF, 24.5f, CZ + 1);  // clamp
                r.pop();
            }
            r.pop();
            // pendant
            r.sprite("paint_light").tint(body).box(W + .5f, 6, F - 9, W + 7.5f, H - 6, F - 1);
            r.noTint();
            screen(r, be, W + 1.5f, H - 16, W + 6.5f, H - 8, F - 1);
            r.sprite("control_panel").box(W + 1.5f, H - 26, F - 1, W + 6.5f, H - 18, F - .8f, 8);
            r.sprite("red_button").box(W + 2.5f, H - 31, F - 1, W + 5, H - 28.5f, F - .6f);
            // pallet pool: 2 levels x 2 bays + stacker crane
            float P0 = 58, P1 = 80;
            r.sprite("paint_dark");
            for (float px : new float[]{P0, P1 - 2}) for (float pz : new float[]{6, 40}) r.box(px, 0, pz, px + 2, 44, pz + 2);
            r.box(P0, 43, 6, P1, 44.5f, 8).box(P0, 43, 40, P1, 44.5f, 42);
            r.sprite("chrome").box(59, 0.5f, 6, 65, 1.2f, 42);
            String metal = metalSprite(be.animMetal());
            for (int lv = 0; lv < 2; lv++) {
                float y = 12 + lv * 16;
                r.sprite("paint_yellow").tint(yellow).box(66, y - 1.5f, 8, 80, y, 40);
                r.noTint();
                for (int bay = 0; bay < 2; bay++) {
                    float z0 = 9 + bay * 17;
                    r.sprite("steel_bare").box(67, y, z0, 79, y + 1, z0 + 13);
                    r.sprite("paint_dark").box(71.5f, y + 1, z0 + 5, 74.5f, y + 10, z0 + 8);
                    r.sprite(metal).box(70, y + 1.5f, z0 + 5.2f, 71.5f, y + 4.8f, z0 + 7.8f).box(70, y + 6, z0 + 5.2f, 71.5f, y + 9.3f, z0 + 7.8f);
                }
            }
            float t = be.animTime(pt), on = be.animActive() ? 1 : 0;
            float cz = 24 + on * Mth.sin(t * 0.7f) * 10, cy = 20 + on * Mth.sin(t * 0.43f) * 8;
            r.sprite("paint_yellow").tint(yellow).box(60, 1.2f, cz - 1.5f, 64, 44, cz + 1.5f);
            r.noTint().sprite("paint_dark").box(59, cy, cz - 6, 66, cy + 1.5f, cz + 6);
            r.sprite("steel_bare").box(59.5f, cy + 1.5f, cz - 5, 65.5f, cy + 2.5f, cz + 5);
            r.sprite(metal).box(61.5f, cy + 2.5f, cz - 1.5f, 63.5f, cy + 5.5f, cz + 1.5f);
            lightStack(r, be, W - 4, H, F - 4);
            r.sprite("glass").box(3, 13, F - 1.2f, W - 3, 40, F - .8f);
            r.noTint();
        }
        /** tools/mesh/machining.py "hmc": the same motions as the box drawing; workpieces stay boxes (they take the metal's sprite). */
        private void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : be.animTime(pt);
            float[] s = MeshDebug.demo ? new float[]{90, FACE_X, 24, CZ, 1} : state(be, pt);
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            float tipX = s[1], ty = s[2], tz = s[3];
            r.push().translate(0, ty - 26, tz - CZ);
            MeshDraw.part(r, m, far, "carriage");
            r.translate(tipX - FACE_X, 0, 0);
            MeshDraw.part(r, m, far, "ram");
            MeshDraw.spun(r, m, far, "spindle", 0, on ? t * 2400 % 360 : 0, 0, 26, CZ);
            r.pop();
            String metal = metalSprite(be.animMetal());
            r.push().rotate(1, s[0], CX, 0, CZ);
            MeshDraw.part(r, m, far, "table");
            for (int f = 0; f < 4; f++) {
                r.push().rotate(1, f * 90, CX, 0, CZ);
                r.sprite(metal).noTint().box(CX - HALF - PART, 16.5f, CZ - 2.5f, CX - HALF, 21.5f, CZ + 2.5f)
                        .box(CX - HALF - PART, 26.5f, CZ - 2.5f, CX - HALF, 31.5f, CZ + 2.5f);
                r.sprite("paint_dark").box(CX - HALF - PART - .4f, 23.5f, CZ - 1, CX - HALF, 24.5f, CZ + 1);
                r.pop();
            }
            r.pop();
            float cz = 24 + (on ? Mth.sin(t * 0.7f) * 10 : 0), cy = 20 + (on ? Mth.sin(t * 0.43f) * 8 : 0);
            MeshDraw.moved(r, m, far, "mast", 0, 0, cz - 24);
            MeshDraw.moved(r, m, far, "fork", 0, cy - 20, cz - 24);
            r.sprite(metal).noTint().box(61.5f, cy + 2.5f, cz - 1.5f, 63.5f, cy + 5.5f, cz + 1.5f);
            for (int lv = 0; lv < 2; lv++) for (int bay = 0; bay < 2; bay++) {
                float y = 12 + lv * 16, z0 = 9 + bay * 17;
                r.box(70, y + 1.5f, z0 + 5.2f, 71.5f, y + 4.8f, z0 + 7.8f).box(70, y + 6, z0 + 5.2f, 71.5f, y + 9.3f, z0 + 7.8f);
            }
            screen(r, be, 51.5f, 30, 56.5f, 38, 47.2f);
            MeshDraw.part(r, m, far, "glass");
            r.noTint();
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            float[] s = state(be, pt);
            return s[4] > 0 ? new float[]{s[1], s[2], s[3]} : null;
        }
    }

    // ------------------------------------------------------------------ enclosed laser cell + sheet tower (5x3x3)
    static final class LaserCell implements MachineModel {
        static final float S = 1.15f, OX = 27 - 25 * S, OZ = 24 - 16 * S, SHEET_TOP = 13.1f;
        static final int[] TINTS = {0xFFC2C8D0, 0xFFE2E6EA, 0xFFB4AEA4, 0xFFA6A894, 0xFFD08A5C};
        /** {x, z, beam on}. First 8% of the cycle the sheet slides in from the tower. */
        float[] head(MultiblockBlockEntity be, float pt) {
            float[] rest = {8 * S + OX, 16 * S + OZ, 0};
            if (!be.animActive()) return rest;
            float p = be.animProgress(pt);
            if (p < 0.08f) return rest;
            float[] h = Laser.at((p - 0.08f) / 0.92f);
            return new float[]{h[0] * S + OX, h[1] * S + OZ, h[2]};
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            int light = 0xFFE4E8EC, yellow = 0xFFF2C230;
            float W = 54, F = 47, H = 36;
            boolean on = be.animActive();
            float p = on ? be.animProgress(pt) : 1;
            Mesh mesh = MeshDraw.pick("laser_cell");
            if (mesh != null) { meshCell(be, r, pt, mesh, on, p); return; }
            // booth
            r.sprite("rubber_black").box(0, 0, 3, W, 1, F);
            r.sprite("paint_light").tint(light).box(0, 1, 3, W, 9, F);
            r.sprite("paint_yellow").tint(yellow).box(0, 8.5f, F - .1f, W, 9.5f, F + .2f, 8);
            r.sprite("paint_light").tint(light).box(0, 9, 3, W, H, 5).box(0, 9, 5, 2, H, F - 2)
                    .box(W - 2, 9, 5, W, 12, F - 2).box(W - 2, 14.5f, 5, W, H, F - 2)
                    .box(0, H - 2, 5, W, H, F - 2).box(2, 9, F - 2, W - 2, 13, F).box(2, 31, F - 2, W - 2, H - 2, F)
                    .box(2, 13, F - 2, 6, 31, F).box(W - 6, 13, F - 2, W - 2, 31, F);
            r.sprite("paint_yellow").tint(yellow).box(0, H - 2, F - .2f, W, H - 1, F + .2f, 8);
            r.noTint().sprite("vent_grille").box(-0.05f, 16, 12, 0, 28, 36, 16);
            // fume extraction on the roof
            r.sprite("steel_bare").cylinder(1, 10, H + 2.5f, 12, 2.5f, 5, 10).cylinder(2, 10, H + 5, 8, 2.5f, 8, 10);
            r.sprite("paint_dark").box(30, H, 8, 44, H + 6, 18);
            // bed, slats, sheet (slides in from the tower)
            r.sprite("paint_dark").box(4, 9, 7, W - 4, 12, F - 5);
            r.sprite("laser_bed").box(5, 12, 8, W - 5, 12.6f, F - 6, 2);
            float slide = on && p < 0.08f ? (1 - p / 0.08f) * 46 : 0;
            r.sprite("steel_bare").tint(Laser.sheetTint(be.animMetal())).box(7 + slide, 12.6f, 10, 47 + slide, SHEET_TOP, 38);
            if (on && p >= 0.08f) Laser.kerf(r, (p - 0.08f) / 0.92f, SHEET_TOP, S, OX, OZ);
            r.noTint();
            // gantry + cutting head
            float[] h = head(be, pt);
            float gx = h[0], hz = h[1];
            r.sprite("chrome").box(4, 14, 6, W - 4, 15, 7).box(4, 14, F - 6, W - 4, 15, F - 5);
            r.sprite("paint_yellow").tint(yellow).box(gx - 3, 15, 5.5f, gx + 3, 20, F - 4.5f);
            r.box(gx - 3.5f, 12, 5, gx + 3.5f, 16, 7.5f).box(gx - 3.5f, 12, F - 6.5f, gx + 3.5f, 16, F - 4);
            r.noTint().sprite("paint_dark").box(gx - 2, 14.5f, hz - 2, gx + 2, 21, hz + 2);
            r.sprite("chrome").cylinder(1, gx, 14, hz, 0.8f, 1.2f, 6);
            if (on && h[2] > 0 && (be.clientTicks / 2) % 7 != 0)
                r.sprite("paint_red").tint(0xFFFF5030).glow(true).box(gx - .25f, SHEET_TOP, hz - .25f, gx + .25f, 13.4f, hz + .25f);
            r.noTint().glow(false);
            // operator panel on the front pillar
            screen(r, be, W - 5.5f, 23, W - 2.5f, 29.5f, F);
            r.sprite("control_panel").box(W - 5.5f, 15, F, W - 2.5f, 21.5f, F + .2f, 8);
            // sheet tower: frame, drawers with sheet stacks, loader beam
            float T0 = 56, T1 = 80;
            r.sprite("paint_dark");
            for (float px : new float[]{T0, T1 - 2}) for (float pz : new float[]{8, 40}) r.box(px, 0, pz, px + 2, 46, pz + 2);
            r.box(T0, 45, 8, T1, 46.5f, 10).box(T0, 45, 40, T1, 46.5f, 42).box(T0, 45, 10, T0 + 2, 46.5f, 40).box(T1 - 2, 45, 10, T1, 46.5f, 40);
            for (int i = 0; i < 7; i++) {
                float y = 4 + i * 5.6f;
                r.sprite("paint_yellow").tint(yellow).box(T0 + 2, y, 10, T1 - 2, y + 1, 40);
                r.sprite("steel_bare").tint(TINTS[i % 5]).box(T0 + 3, y + 1, 11, T1 - 3, y + 1 + 0.4f * (2 + i % 3), 39);
            }
            float t = be.animTime(pt);
            float ly = 6 + (on ? (0.5f + 0.5f * Mth.sin(t * 0.6f)) * 32 : 0);
            r.sprite("paint_light").tint(light).box(T0 - 1.5f, ly, 9, T0 + 1, ly + 2, 41);
            r.noTint().sprite("rubber_black");
            for (int i = 0; i < 4; i++) r.cylinder(1, T0 - .25f, ly - .4f, 13 + i * 8, 0.9f, 0.8f, 8);
            lightStack(r, be, W - 6, H, F - 7);
            r.sprite("glass").tint(0xFF4E7A58).box(6, 13, F - 1.2f, W - 6, 31, F - .8f);
            r.noTint();
        }
        /** tools/mesh/cells.py: gantry built at x 27, head at (27, z 24), loader at y 6; sheet, kerf and spot as in the box drawing. */
        private void meshCell(MultiblockBlockEntity be, RenderCtx r, float pt, Mesh mesh, boolean on, float p) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos());
            MeshDraw.part(r, mesh, far, "body");
            MeshDraw.lamps(r, mesh, far, on);
            float slide = on && p < 0.08f ? (1 - p / 0.08f) * 46 : 0;
            r.sprite("steel_bare").tint(Laser.sheetTint(be.animMetal())).box(7 + slide, 12.6f, 10, 47 + slide, SHEET_TOP, 38);
            if (on && p >= 0.08f) Laser.kerf(r, (p - 0.08f) / 0.92f, SHEET_TOP, S, OX, OZ);
            r.noTint();
            float[] h = head(be, pt);
            MeshDraw.moved(r, mesh, far, "gantry", h[0] - 27, 0, 0);
            MeshDraw.moved(r, mesh, far, "head", h[0] - 27, 0, h[1] - 24);
            if (on && h[2] > 0 && (be.clientTicks / 2) % 7 != 0)
                r.sprite("paint_red").tint(0xFFFF5030).glow(true).box(h[0] - .25f, SHEET_TOP, h[1] - .25f, h[0] + .25f, 13.6f, h[1] + .25f);
            r.noTint().glow(false);
            screen(r, be, 48.5f, 23, 51.5f, 29.5f, 47.05f);
            r.sprite("control_panel").box(48.5f, 15, 47, 51.5f, 21.5f, 47.25f, 8);
            MeshDraw.moved(r, mesh, far, "lift", 0, on ? (0.5f + 0.5f * Mth.sin(be.animTime(pt) * 0.6f)) * 32 : 0, 0);
            MeshDraw.part(r, mesh, far, "glass");
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { float[] h = head(be, pt); return h[2] > 0 ? new float[]{h[0], 13.2f, h[1]} : null; }
        @Override public int effect() { return 1; }
    }

    // ------------------------------------------------------------------ robotic assembly line (6x3x2)
    static final class RoboticLine implements MachineModel {
        static final float BELT_Y = 10, BZ0 = 20, BZ1 = 28;
        static final float[] STATIONS = {20, 40, 60, 80};
        static final AssemblyBay BAY = new AssemblyBay();
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            int yellow = 0xFFF2B21E;
            float t = be.animTime(pt), on = be.animActive() ? 1 : 0;
            Mesh mesh = MeshDraw.pick("robotline");
            boolean far = mesh != null && MeshDraw.far(be.getBlockPos());
            float shift = (on * t * 3f) % 6;
            if (mesh != null) {
                MeshDraw.part(r, mesh, far, "body");
                for (float x = 5 + shift; x < 91; x += 6) MeshDraw.moved(r, mesh, far, "cleat", x, 0, 0);
            } else {
                r.sprite("concrete").box(0, 0, 0, 96, 1, 48, 0b111110);
                r.sprite("warning_stripes").box(0, 1, 0, 96, 1.1f, 2, 2).box(0, 1, 46, 96, 1.1f, 48, 2).box(0, 1, 2, 2, 1.1f, 46, 2).box(94, 1, 2, 96, 1.1f, 46, 2);
                // conveyor: legs, rails, belt, end rollers, moving cleats
                r.sprite("paint_dark");
                for (float x = 8; x <= 88; x += 16) {
                    r.box(x, 1, BZ0 + .5f, x + 1.5f, BELT_Y - 1, BZ0 + 1.5f).box(x, 1, BZ1 - 1.5f, x + 1.5f, BELT_Y - 1, BZ1 - .5f)
                     .box(x, 3, BZ0 + 1.5f, x + 1.5f, 4, BZ1 - 1.5f);
                }
                r.sprite("steel_bare").box(4, BELT_Y - 1.5f, BZ0, 92, BELT_Y + .4f, BZ0 + 1).box(4, BELT_Y - 1.5f, BZ1 - 1, 92, BELT_Y + .4f, BZ1);
                r.sprite("rubber_black").box(4, BELT_Y - 1, BZ0 + 1, 92, BELT_Y - .2f, BZ1 - 1);
                r.sprite("chrome").cylinder(2, 4, BELT_Y - .6f, (BZ0 + BZ1) / 2, 0.9f, BZ1 - BZ0 - 2, 8).cylinder(2, 92, BELT_Y - .6f, (BZ0 + BZ1) / 2, 0.9f, BZ1 - BZ0 - 2, 8);
                r.sprite("paint_dark");
                for (float x = 5 + shift; x < 91; x += 6) r.box(x, BELT_Y - .2f, BZ0 + 1, x + .6f, BELT_Y, BZ1 - 1);
            }
            // products riding the belt
            ItemStack prod = product(be);
            if (!prod.isEmpty() && be instanceof ProductionMachineBlockEntity m && (m.running() || be.animActive())) {
                float off = (on * t * 3f) % 20;
                for (float x = 8 + off; x < 90; x += 20) item(r, prod, x, BELT_Y + 2.2f, (BZ0 + BZ1) / 2, 0.55f, 0, be, r.light());
            }
            // four robot cells, alternating back / front
            for (int i = 0; i < 4; i++) {
                float sx = STATIONS[i]; boolean back = i % 2 == 0;
                float bz = back ? 11 : 37, ph = i * 1.7f;
                float yaw = (back ? -90 : 90) + on * Mth.sin(t * 1.2f + ph) * 25, sh = -35 + on * Mth.sin(t * 2f + ph) * 12, el = 75 + on * Mth.cos(t * 1.6f + ph) * 18;
                if (mesh == null) {
                    r.sprite("paint_dark").noTint().box(sx - 3, 1, bz - 3, sx + 3, 2, bz + 3);
                    BAY.arm(r, sx, bz, yaw, sh, el);
                    continue;
                }
                r.push().translate(sx, 0, bz);
                MeshDraw.part(r, mesh, far, "bay_base");
                r.push().rotate(1, yaw, 0, 0, 0);
                MeshDraw.part(r, mesh, far, "bay_turn");
                r.push().rotate(2, sh, 0, 8, 0);
                MeshDraw.part(r, mesh, far, "bay_upper");
                MeshDraw.spun(r, mesh, far, "bay_fore", 2, el, 0, 18, 0);
                r.pop().pop().pop();
            }
            if (mesh == null) {
                // safety fence along the back + ends, light curtains at the front
                r.sprite("paint_yellow").tint(yellow);
                for (float x = 3; x <= 93; x += 15) r.box(x, 1, 3, x + 1, 22, 4);
                r.box(3, 21, 3, 94, 22, 4).box(3, 8, 3, 94, 8.6f, 4).box(3, 1, 4, 4, 22, 17).box(93, 1, 4, 94, 22, 17);
                r.noTint().sprite("vent_grille").box(4, 1, 3.3f, 93, 21, 3.7f, 12).box(3.3f, 1, 4, 3.7f, 21, 17, 48).box(93.3f, 1, 4, 93.7f, 21, 17, 48);
                // light-curtain pairs in front of the two front robots
                for (int i = 1; i < 4; i += 2) {
                    float sx = STATIONS[i];
                    r.sprite("paint_yellow").tint(yellow).box(sx - 9, 1, 44, sx - 7.5f, 13, 45.5f).box(sx + 7.5f, 1, 44, sx + 9, 13, 45.5f);
                    r.sprite("paint_red").tint(0xFFFF3030).glow(true).box(sx - 7.5f, 2, 44.5f, sx - 7.3f, 12, 45, 32).box(sx + 7.3f, 2, 44.5f, sx + 7.5f, 12, 45, 16);
                    r.noTint().glow(false);
                }
                // infeed crates and outfeed pallet
                r.sprite("paint_blue").tint(0xFF3A6FB0).box(1.5f, 1, 30, 8, 6, 36);
                r.sprite("paint_red").tint(0xFFB03030).box(1.5f, 6, 30.5f, 7.5f, 10, 35.5f);
                r.sprite("paint_olive").tint(0xFF6B7A3A).box(1.5f, 1, 37, 8, 5, 43);
                r.noTint().sprite("deck_wood").box(87, 1, 31, 95, 2.2f, 43);
            }
            if (!prod.isEmpty() && be instanceof ProductionMachineBlockEntity m2 && m2.running()) item(r, prod, 91, 4, 37, 0.7f, 20, be, r.light());
            // control station (back right, outside the fence)
            r.sprite("paint_light").tint(0xFFE4E8EC).box(84, 1, 5, 92, 14, 11);
            r.noTint();
            screen(r, be, 85, 9, 91, 13.5f, 11);
            lightStack(r, be, 89.5f, 14, 6);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            if (!be.animActive()) return null;
            int k = Math.min(3, (int) (be.animProgress(pt) * 4));
            return new float[]{STATIONS[k], BELT_Y + 2, (BZ0 + BZ1) / 2};
        }
        @Override public int effect() { return 1; }
    }
}
