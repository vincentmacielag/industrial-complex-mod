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

import static net.indcomplex.machine.MachineType.*;

final class FamilyModels {
    private FamilyModels() {}

    static void init() {
        MachineModel manLathe = new MachineModels.ManualLathe(), cncLathe = new MachineModels.CncLathe(), manMill = new MachineModels.ManualMill(),
                cncMill = new MachineModels.CncMill(false), five = new MachineModels.CncMill(true), laser = new MachineModels.Laser();
        reg(BENCH_LATHE, new Scaled(manLathe, 0.5f, 1, BENCH_LATHE, null));
        reg(BENCH_MILL, new Scaled(manMill, 0.5f, 2, BENCH_MILL, null));
        reg(TOOLROOM_LATHE, new FamilyModels3.Lathe(FamilyModels3.TOOLROOM, TOOLROOM_LATHE));
        reg(GANG_LATHE, new FamilyModels3.Lathe(FamilyModels3.GANG, GANG_LATHE));
        reg(SWISS_LATHE, new FamilyModels3.Lathe(FamilyModels3.SWISS, SWISS_LATHE));
        reg(LATHE_15, new FamilyModels3.Lathe(FamilyModels3.FIFTEEN, LATHE_15));
        reg(BIG_BORE_LATHE, new FamilyModels3.Lathe(FamilyModels3.BIG, BIG_BORE_LATHE));
        reg(DRILL_TAP, new FamilyModels2.DrillTap());
        reg(MILL_50, new FamilyModels2.Mill50());
        reg(GANTRY_MILL, new GantryMill((MachineModels.CncMill) cncMill, new Scaled(cncMill, 1.67f, 2, GANTRY_MILL, (r, be, pt) -> hoist(r, be, pt, 80, 76))));
        reg(FIVE_AXIS_SMALL, new FamilyModels2.FiveAxis(false));
        reg(FIVE_AXIS_LARGE, new FamilyModels2.FiveAxis(true));
        reg(COMPACT_LASER, new FamilyModels2.CompactLaser());
        reg(VTL, new Vtl());
        reg(PLASMA_TABLE, new Gantry(true));
        reg(WATERJET, new Gantry(false));
        reg(WIRE_EDM, new FamilyModels2.WireEdm());
        reg(SINKER_EDM, new FamilyModels2.SinkerEdm());
        reg(SURFACE_GRINDER, new SurfaceGrinder());
        reg(CYL_GRINDER, new CylGrinder());
        reg(PRESS_BRAKE, new PressBrake());
        reg(FORGING_PRESS, new ForgePress());
        reg(BAND_SAW, new BandSaw());
        reg(GEAR_HOBBER, new Hobber());
        reg(TUBE_BENDER, new TubeBender());
        reg(WELD_CELL, new WeldCell());
        reg(HEAT_OVEN, new Oven());
        reg(CNC_ROUTER, new Router());
        reg(INJECTION_MOLDER, new Molder());
        net.indcomplex.client.machine.store.StoreClient.registerApp();
    }
    private static void reg(MachineType t, MachineModel m) { MachineModels.register(t, m); }

    interface Extra { void draw(RenderCtx r, MultiblockBlockEntity be, float pt); }

    /** An existing model drawn at another scale, front-aligned to the new footprint. */
    static final class Scaled implements MachineModel {
        final MachineModel base; final float s, zShift; final Extra extra;
        Scaled(MachineModel base, float s, int baseDepthBlocks, MachineType t, Extra extra) {
            this.base = base; this.s = s; this.extra = extra;
            this.zShift = 16f * t.d - 16f * baseDepthBlocks * s;
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            r.push().translate(0, 0, zShift).scale(s);
            base.render(be, r, pt);
            r.pop();
            r.noTint().glow(false);
            if (extra != null) extra.draw(r, be, pt);
            r.noTint().glow(false);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            float[] p = base.cutPoint(be, pt);
            return p == null ? null : new float[]{p[0] * s, p[1] * s, p[2] * s + zShift};
        }
        @Override public int effect() { return base.effect(); }
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return base.loopSound(); }
    }

    static float t(MultiblockBlockEntity be, float pt) { return be.animTime(pt); }
    static float wave(MultiblockBlockEntity be, float pt, float period) { return be.animActive() ? Mth.sin(t(be, pt) * 6.2832f / period) : 0; }

    // ---- extras for scaled models
    /** Swiss lathe: a bar feeder tube and magazine on the right, bar slowly feeding in. */
    static void barFeeder(RenderCtx r, MultiblockBlockEntity be, float pt) {
        float adv = be.animActive() ? (t(be, pt) * 0.8f % 3) : 0;
        r.noTint().sprite("paint_dark").box(36, 2, 14, 64, 4, 24);
        r.sprite("chrome").cylinder(0, 50, 11, 19, 1.6f, 28, 8);
        r.sprite("steel_bare").cylinder(0, 50 - adv, 11, 19, 1.0f, 30, 8);
        r.sprite("paint_dark").box(40, 4, 14, 41, 9, 24).box(58, 4, 14, 59, 9, 24);
        r.sprite("paint_yellow").box(54, 4, 15, 62, 10, 23);
        r.noTint();
    }
    /** Gang-tool lathe: a tool plate with a row of tools in front of the chuck, the tool in use steps forward. */
    static void gangPlate(RenderCtx r, MultiblockBlockEntity be, float pt) {
        int sel = be.animActive() ? (int) (t(be, pt) / 2 % 5) : 0;
        r.noTint().sprite("cast_iron").box(8, 10, 5, 34, 12, 12);
        r.sprite("paint_dark").box(8, 12, 5, 34, 14, 12);
        for (int i = 0; i < 5; i++) {
            float up = i == sel ? 1.5f : 0;
            r.sprite("chrome").box(10 + i * 5, 14, 6, 12.5f + i * 5, 17 + up, 8);
            r.sprite("steel_bare").box(10.5f + i * 5, 17 + up, 6.2f, 12 + i * 5, 18 + up, 7.8f);
        }
        r.noTint();
    }
    /** Heavy machines: an overhead hoist rail with trolley and hook, as a visible sign of the weight class. */
    static void hoist(RenderCtx r, MultiblockBlockEntity be, float pt, float w, float topY) {
        float tx = 10 + 8 * (be.animActive() ? 0.5f + 0.5f * wave(be, pt, 12) : 0);
        r.noTint().sprite("paint_yellow").box(0, topY - 3, 1, w, topY, 4).box(0, topY - 3, 1, 2, topY, 14);
        r.sprite("steel_bare").box(tx, topY - 5, 1, tx + 6, topY - 3, 4);
        r.sprite("chrome").cylinder(1, tx + 3, topY - 12, 2.5f, 0.3f, 14, 4);
        r.sprite("paint_dark").box(tx + 1.5f, topY - 20, 1.2f, tx + 4.5f, topY - 17, 3.8f);
        r.noTint();
    }

    // ---- common bits
    /** The lit screen on a mesh console (tools/mesh/heavy_shop.py console), same place as panel(). */
    static void meshScreen(RenderCtx r, float x, float y, float z) {
        r.sprite("control_screen").glow(true).box(x + 1, y + 3.5f, z + 3, x + 6, y + 8.5f, z + 3.2f, 8);
        r.glow(false).noTint();
    }
    static void cabinet(RenderCtx r, float x0, float z0, float x1, float z1, float h, int body) {
        r.sprite("rubber_black").noTint().box(x0, 0, z0, x1, 1, z1);
        r.sprite("paint_light").tint(body).box(x0, 1, z0, x1, h, z1);
        r.noTint();
    }
    static void panel(RenderCtx r, float x, float y, float z) {
        r.sprite("paint_dark").noTint().box(x, y, z, x + 7, y + 9, z + 3);
        r.sprite("control_screen").glow(true).box(x + 1, y + 3.5f, z + 3, x + 6, y + 8.5f, z + 3.2f, 8);
        r.glow(false).sprite("red_button").box(x + 5, y + 1, z + 3, x + 6.4f, y + 2.4f, z + 3.3f);
        r.noTint();
    }
    static String metal(MultiblockBlockEntity be) { return MachineModels.metalSprite(be.animMetal()); }

    // =============================================================== gantry bridge mill
    /** The mesh bridge mill (table in z, saddle in x, ram down); without the mesh, the scaled machining centre as before. */
    static final class GantryMill implements MachineModel {
        final MachineModels.CncMill path; final MachineModel boxes;
        GantryMill(MachineModels.CncMill path, MachineModel boxes) { this.path = path; this.boxes = boxes; }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh m = MeshDraw.pick("gantry_mill");
            if (m == null) { boxes.render(be, r, pt); return; }
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : t(be, pt);
            float[] s = MeshDebug.demo ? new float[]{1.5f, -1, 1} : path.state(be, pt);
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            r.push().translate(0, 0, s[1] * 1.67f);
            MeshDraw.part(r, m, far, "table");
            r.sprite(metal(be)).noTint().box(31, 18, 35, 49, 22.3f, 49);
            r.pop();
            r.push().translate(-s[0] * 1.67f, 0, 0);
            MeshDraw.part(r, m, far, "saddle");
            r.translate(0, on ? -s[2] * 1.67f : 3, 0);
            MeshDraw.part(r, m, far, "ram");
            MeshDraw.spun(r, m, far, "spindle", 1, on ? t * 2400 % 360 : 0, 40, 0, 46.5f);
            r.pop();
            MeshDraw.spun(r, m, far, "drum", 2, on ? t * 14 % 360 : 0, 72, 30, 46);
            MeshDraw.moved(r, m, far, "trolley", 10 + 8 * (on ? 0.5f + 0.5f * Mth.sin(t * 6.2832f / 12) : 0), 0, 0);
            FamilyModels2.pendantScreen(r, 7, 14, 72);
            r.noTint();
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            if (MeshDraw.pick("gantry_mill") == null) return boxes.cutPoint(be, pt);
            float[] s = path.state(be, pt);
            return new float[]{40 - s[0] * 1.67f, 22.3f, 46.5f};
        }
    }

    // =============================================================== VTL
    static final class Vtl implements MachineModel {
        static final float CX = 22, CZ = 28;
        float rad(MultiblockBlockEntity be, float pt) { return be.animActive() ? 12 - 7 * ((be.animProgress(pt) * 3) % 1f) : 12; }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mesh = MeshDraw.pick("vertical_turning_lathe");
            if (mesh != null) {
                long start = System.nanoTime();
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                boolean on = be.animActive();
                float a = on ? t(be, pt) * 400 % 360 : 0;
                MeshDraw.spun(r, mesh, far, "table", 1, a, 28.5f, 0, 21);
                MeshDraw.moved(r, mesh, far, "ram", rad(be, pt) - 12, 0, on ? 0.5f + 0.5f * wave(be, pt, 6) : 0);
                r.push().rotate(1, a, 28.5f, 0, 21);
                r.sprite(metal(be)).noTint().cylinder(1, 28.5f, 27.5f, 21, 12, 6, 16).cylinder(1, 28.5f, 31, 21, 8, 2, 14);
                r.pop();
                MeshDraw.lamps(r, mesh, far, on);
                meshScreen(r, 38, 8, 44);
                r.noTint().glow(false);
                MeshDebug.drawn(start);
                return;
            }
            int body = 0xFF5C7A96;
            cabinet(r, 2, 2, 46, 46, 14, body);
            r.sprite("paint_light").tint(body).box(8, 14, 8, 36, 22, 36);
            r.sprite("cast_iron").noTint().cylinder(1, CX, 22.5f, CZ, 13.5f, 2, 16);
            float a = be.animActive() ? t(be, pt) * 400 % 360 : 0;
            r.push().rotate(1, a, CX, 0, CZ);
            r.sprite("chrome").cylinder(1, CX, 24.5f, CZ, 2.5f, 2, 8);
            r.sprite("paint_dark");
            for (int i = 0; i < 4; i++) { r.push().rotate(1, i * 90, CX, 0, CZ); r.box(CX + 10, 23.5f, CZ - 1.4f, CX + 13.5f, 27, CZ + 1.4f); r.pop(); }
            r.sprite(metal(be)).cylinder(1, CX, 27.5f, CZ, 12, 6, 16).cylinder(1, CX, 31f, CZ, 8, 2, 14);
            r.pop();
            r.sprite("paint_light").tint(body).box(34, 14, 4, 46, 58, 14);
            r.noTint().sprite("cast_iron").box(8, 46, 4, 46, 52, 12);
            float tx = CX + 3 + (rad(be, pt) - 5);
            float dz = be.animActive() ? 0.5f + 0.5f * wave(be, pt, 6) : 0;
            r.sprite("paint_dark").box(tx - 4, 36, 4 + dz, tx + 4, 52, 14 + dz);
            r.sprite("chrome").box(tx - 1.5f, 33, 7, tx + 1.5f, 36, 11);
            r.sprite("steel_bare").box(tx - .6f, 32, 8, tx + .6f, 33.5f, 10);
            r.sprite("paint_yellow").box(2, 14, 2, 3, 30, 46).box(45, 14, 2, 46, 30, 46);
            r.sprite("glass").box(3, 14, 46, 45, 30, 46.4f);
            panel(r, 38, 8, 46.4f);
            MachineModels.lightStack(r, be, 6, 58, 6);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{CX + 3 + (rad(be, pt) - 5), 32, 9}; }
    }

    // =============================================================== plasma table / waterjet
    static final class Gantry implements MachineModel {
        final boolean plasma;
        Gantry(boolean plasma) { this.plasma = plasma; }
        float[] pos(MultiblockBlockEntity be, float pt) {
            if (!be.animActive()) return new float[]{0.3f, 0.5f};
            return new float[]{Mth.sin(t(be, pt) * 0.9f) * .5f + .5f, Mth.sin(t(be, pt) * 2.3f) * .5f + .5f};
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mesh = MeshDraw.pick(plasma ? "plasma_table" : "waterjet");
            if (mesh != null) {
                long start = System.nanoTime();
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                boolean on = be.animActive();
                float[] uv = pos(be, pt);
                float dx = uv[0] * 40, dz = uv[1] * 22, x = 8.5f + dx, z = 12 + dz;
                MeshDraw.moved(r, mesh, far, "bridge", dx, 0, 0);
                MeshDraw.moved(r, mesh, far, "head", dx, 0, dz);
                r.sprite(metal(be)).noTint().box(10, 17, 10, 54, 18, 38);
                if (on && plasma) r.sprite("flame").glow(true).tint(0xFFB0D8FF).box(x - .5f, 17.2f, z - .9f, x + .5f, 18, z + .9f);
                else if (on) r.sprite("glass").glow(true).tint(0xFFBFE6FF).box(x - .3f, 12.5f, z - .25f, x + .3f, 17.6f, z + .25f);
                r.glow(false);
                MeshDraw.lamps(r, mesh, far, on);
                meshScreen(r, 50, 3, 44.5f);
                r.noTint().glow(false);
                MeshDebug.drawn(start);
                return;
            }
            boolean on = be.animActive();
            float[] uv = pos(be, pt);
            float bx = 10 + uv[0] * 40, cz = 12 + uv[1] * 22;
            int body = plasma ? 0xFF8A8F96 : 0xFF3A6FB0;
            r.sprite("paint_dark").noTint().box(2, 0, 4, 62, 3, 44);
            r.sprite("paint_light").tint(body).box(2, 3, 4, 6, 18, 44).box(58, 3, 4, 62, 18, 44).box(6, 3, 4, 58, 18, 7).box(6, 3, 41, 58, 18, 44);
            if (plasma) r.sprite("rust").noTint().box(6, 4, 7, 58, 12, 41);
            else r.sprite("glass").tint(0xFF4A90D0).box(6, 4, 7, 58, 15, 41);
            r.noTint().sprite("grating").box(6, 15.5f, 7, 58, 17, 41);
            r.sprite(metal(be)).box(10, 17, 10, 54, 18, 38);
            r.sprite("paint_yellow").box(bx - 3, 3, 1, bx, 24, 4).box(bx - 3, 3, 44, bx, 24, 47);
            r.sprite("paint_light").tint(body).box(bx - 4, 22, 1, bx + 1, 28, 47);
            r.noTint().sprite("chrome").box(bx - 4.2f, 27, 2, bx - 3.8f, 28, 46);
            r.sprite("paint_dark").box(bx - 5.5f, 21, cz - 3, bx + 2.5f, 28, cz + 3);
            r.sprite("chrome").cylinder(1, bx - 1.5f, 19.5f, cz, 1.1f, 4, 8);
            if (plasma) {
                r.sprite("copper_coil").box(bx - 2.2f, 17.9f, cz - .7f, bx - .8f, 18.7f, cz + .7f);
                if (on) r.sprite("flame").glow(true).tint(0xFFB0D8FF).box(bx - 2f, 17.2f, cz - .9f, bx - 1f, 18f, cz + .9f);
            } else {
                r.sprite("paint_blue").tint(0xFF9CC8FF).box(bx - 1.9f, 17.6f, cz - .4f, bx - 1.1f, 19, cz + .4f);
                if (on) r.sprite("glass").glow(true).tint(0xFFBFE6FF).box(bx - 1.8f, 12.5f, cz - .25f, bx - 1.2f, 17.6f, cz + .25f);
            }
            r.glow(false).noTint();
            if (plasma) r.sprite("paint_red").tint(0xFFC03030).box(2, 0, 44.5f, 14, 14, 48);
            else { r.sprite("paint_blue").tint(0xFF2F4F7F).box(2, 0, 44.5f, 20, 12, 48); r.noTint().sprite("chrome").cylinder(0, 11, 14, 46.2f, 2, 16, 8); }
            r.noTint();
            panel(r, 50, 3, 44.5f);
            MachineModels.lightStack(r, be, 58, 18, 2);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { float[] uv = pos(be, pt); return new float[]{10 + uv[0] * 40 - 1.5f, 17.5f, 12 + uv[1] * 22}; }
        @Override public int effect() { return 1; }
    }

    // =============================================================== wire EDM
    static final class WireEdm implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            float wx = on ? 3 * Mth.sin(t(be, pt) * 1.7f) : 0, wz = on ? 2.5f * Mth.sin(t(be, pt) * 2.9f) : 0;
            cabinet(r, 1, 1, 23, 31, 14, 0xFFE4E8EC);
            r.sprite("steel_bare").noTint().box(2, 14, 8, 22, 15, 30);
            r.sprite("glass").tint(0xFF4A90D0).box(4, 15, 10, 20, 21, 28);
            r.push().translate(wx, 0, wz);
            r.sprite(metal(be)).noTint().box(9, 15, 16, 15, 19, 22);
            r.pop();
            r.sprite("paint_light").tint(0xFFE4E8EC).box(2, 14, 2, 8, 30, 8).box(2, 26, 2, 22, 31, 8);
            r.sprite("paint_dark").noTint().box(11, 22, 17.5f, 13, 26, 20.5f);
            r.sprite("chrome").box(11.4f, 24, 18, 12.6f, 25, 19.2f);
            r.sprite("steel_bare").cylinder(1, 12, 20, 19, 0.3f, 12, 4);
            if (on) r.sprite("flame").glow(true).tint(0xFFFFF0A0).box(11.2f, 17.5f, 18.4f, 12.8f, 18.5f, 19.6f).glow(false);
            float a = on ? t(be, pt) * 120 : 0;
            r.push().rotate(0, a, 5, 20, 5);
            r.sprite("copper_coil").noTint().cylinder(0, 5, 20, 5, 3.4f, 3, 10);
            r.pop();
            r.sprite("paint_dark").noTint().box(24, 1, 22, 31, 14, 31);
            r.sprite("control_panel").box(24.5f, 8, 31, 30.5f, 13, 31.2f, 8);
            panel(r, 24, 14, 24);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{12, 18, 19}; }
        @Override public int effect() { return 1; }
    }

    // =============================================================== sinker EDM
    static final class SinkerEdm implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            float dip = on ? 0.5f + 0.5f * Mth.sin(t(be, pt) * 3f) : 0;
            cabinet(r, 2, 2, 24, 30, 12, 0xFFD9DDE3);
            r.sprite("paint_dark").noTint().box(2, 12, 2, 24, 14, 30);
            r.sprite("glass").tint(0xFF4A90D0).box(4, 14, 10, 22, 21, 28);
            r.sprite(metal(be)).noTint().box(8, 14.5f, 15, 18, 18.5f, 23);
            r.sprite("paint_light").tint(0xFFD9DDE3).box(4, 14, 2, 22, 31, 8);
            r.sprite("cast_iron").noTint().box(4, 30, 2, 22, 33, 26);
            r.sprite("chrome").box(11, 24 - 6 * dip + 4, 17, 13, 30, 19);
            r.sprite("copper_coil").box(10, 20 - 6 * dip + 1, 16.5f, 14, 24 - 6 * dip + 3.5f, 20.5f);
            if (on && dip > 0.6f) r.sprite("flame").glow(true).tint(0xFFFFE090).box(9, 18.6f, 16, 15, 19.2f, 21).glow(false);
            r.noTint().sprite("paint_dark").box(24, 1, 8, 30, 20, 26);
            r.sprite("control_panel").box(24.5f, 8, 26, 29.5f, 14, 26.2f, 8);
            panel(r, 24, 20, 14);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{12, 19, 20}; }
        @Override public int effect() { return 1; }
    }

    // =============================================================== surface grinder
    static final class SurfaceGrinder implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mesh = MeshDraw.pick("surface_grinder");
            if (mesh != null) {
                long start = System.nanoTime();
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                boolean on = be.animActive();
                float tx = on ? 5 * Mth.sin(t(be, pt) * 1.6f) : 0;
                MeshDraw.moved(r, mesh, far, "table", tx, 0, 0);
                r.sprite(metal(be)).noTint().box(11 + tx, 14.5f, 16, 21 + tx, 15.5f, 22);
                MeshDraw.spun(r, mesh, far, "wheel", 2, on ? t(be, pt) * 900 % 360 : 0, 16, 19.5f, 0);
                meshScreen(r, 22, 1, 28);
                r.noTint().glow(false);
                MeshDebug.drawn(start);
                return;
            }
            boolean on = be.animActive();
            float tx = on ? 5 * Mth.sin(t(be, pt) * 1.6f) : 0;
            cabinet(r, 2, 4, 30, 28, 10, 0xFF6D8F72);
            r.sprite("cast_iron").noTint().box(3, 10, 6, 29, 12, 26);
            r.push().translate(tx, 0, 0);
            r.sprite("chrome").box(5, 12, 9, 27, 13, 23);
            r.sprite("paint_dark").box(8, 13, 11, 24, 14.5f, 21);
            r.sprite(metal(be)).box(11, 14.5f, 13, 21, 15.5f, 19);
            r.pop();
            r.sprite("paint_light").tint(0xFF6D8F72).box(20, 12, 24, 28, 32, 30);
            r.noTint().sprite("cast_iron").box(6, 24, 12, 28, 30, 26).box(10, 20, 16, 22, 24, 22);
            float a = on ? t(be, pt) * 900 : 0;
            r.push().rotate(0, a, 16, 17.5f, 19);
            r.sprite("laser_bed").cylinder(0, 16, 17.5f, 19, 3.5f, 2, 14);
            r.pop();
            r.sprite("paint_dark").box(6, 21, 13, 11, 24, 17);
            panel(r, 22, 1, 28);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{16, 15.5f, 19}; }
        @Override public int effect() { return 1; }
    }

    // =============================================================== cylindrical grinder
    static final class CylGrinder implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mesh = MeshDraw.pick("cylindrical_grinder");
            if (mesh != null) {
                long start = System.nanoTime();
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                boolean on = be.animActive();
                float tx = on ? 6 * Mth.sin(t(be, pt) * 1.4f) : 0, in = on ? 1.2f * Mth.sin(t(be, pt) * 0.5f) : 0;
                float a = on ? t(be, pt) * 500 % 360 : 0;
                MeshDraw.moved(r, mesh, far, "table", tx, 0, 0);
                r.push().translate(tx, 0, 0);
                MeshDraw.spun(r, mesh, far, "dog", 0, a, 0, 22, 14);
                r.push().rotate(0, a, 23.2f, 22, 14);
                r.sprite(metal(be)).noTint().cylinder(0, 23.2f, 22, 14, 2, 15.6f, 10);
                r.pop();
                r.pop();
                MeshDraw.moved(r, mesh, far, "head", 0, 0, in);
                r.push().translate(0, 0, in);
                MeshDraw.spun(r, mesh, far, "wheel", 0, on ? t(be, pt) * 800 % 360 : 0, 25, 21, 20);
                r.pop();
                meshScreen(r, 38, 12, 27);
                r.noTint().glow(false);
                MeshDebug.drawn(start);
                return;
            }
            boolean on = be.animActive();
            float tx = on ? 6 * Mth.sin(t(be, pt) * 1.4f) : 0, in = on ? 1.2f * Mth.sin(t(be, pt) * 0.5f) : 0;
            cabinet(r, 1, 2, 47, 30, 12, 0xFF8FA0B2);
            r.sprite("cast_iron").noTint().box(2, 12, 4, 46, 15, 26);
            r.push().translate(tx, 0, 0);
            r.sprite("paint_light").tint(0xFF8FA0B2).box(5, 15, 8, 14, 21, 20).box(32, 15, 8, 40, 20, 20);
            float a = on ? t(be, pt) * 500 : 0;
            r.push().rotate(0, a, 24, 22, 14);
            r.sprite(metal(be)).noTint().cylinder(0, 24, 22, 14, 2, 20, 10);
            r.sprite("paint_dark").box(15, 20.5f, 12.5f, 17.5f, 23.5f, 15.5f);
            r.pop();
            r.pop();
            r.sprite("cast_iron").noTint().box(14, 15, 20 + in, 36, 17, 29 + in);
            r.sprite("paint_light").tint(0xFF8FA0B2).box(16, 17, 22 + in, 34, 27, 29 + in);
            float wa = on ? t(be, pt) * 800 : 0;
            r.push().rotate(0, wa, 25, 21, 20 + in);
            r.sprite("laser_bed").noTint().cylinder(0, 25, 21, 20 + in, 5, 4, 14);
            r.pop();
            r.sprite("chrome").cylinder(2, 25, 21, 23 + in, 0.7f, 6, 6);
            panel(r, 38, 12, 28);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{25, 22, 18}; }
        @Override public int effect() { return 1; }
    }

    // =============================================================== press brake
    static final class PressBrake implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mesh = MeshDraw.pick("press_brake");
            if (mesh != null) {
                long start = System.nanoTime();
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                float k = be.animActive() ? 0.5f + 0.5f * Mth.sin(t(be, pt) * 2.2f) : 0;
                MeshDraw.moved(r, mesh, far, "ram", 0, -5 * k, 0);
                r.sprite(metal(be)).noTint();
                r.push().rotate(0, -18 * k, 24, 15.7f, 16); r.box(10, 15.7f, 16, 38, 16.3f, 21.5f); r.pop();
                r.push().rotate(0, 18 * k, 24, 15.7f, 16); r.box(10, 15.7f, 10.5f, 38, 16.3f, 16); r.pop();
                meshScreen(r, 2, 18, 26);
                r.noTint().glow(false);
                MeshDebug.drawn(start);
                return;
            }
            boolean on = be.animActive();
            float k = on ? 0.5f + 0.5f * Mth.sin(t(be, pt) * 2.2f) : 0;
            float ramY = 25 - 9 * k;
            r.sprite("paint_yellow").box(2, 0, 6, 7, 30, 26).box(41, 0, 6, 46, 30, 26);
            r.noTint().sprite("rubber_black").box(1, 0, 5, 8, 1, 27).box(40, 0, 5, 47, 1, 27);
            r.sprite("cast_iron").box(7, 9, 8, 41, 13, 24);
            r.sprite("steel_bare").box(7, 13, 14, 41, 15, 18);
            r.sprite("paint_dark").box(7, 15, 14, 41, 15.6f, 15.4f).box(7, 15, 16.6f, 41, 15.6f, 18);
            float fold = k * 28;
            r.sprite(metal(be));
            r.push().rotate(2, -fold, 24, 15.7f, 16); r.box(10, 15.7f, 14.5f, 24, 16.3f, 17.5f); r.pop();
            r.push().rotate(2, fold, 24, 15.7f, 16); r.box(24, 15.7f, 14.5f, 38, 16.3f, 17.5f); r.pop();
            r.sprite("paint_light").box(7, ramY, 12, 41, ramY + 6, 20);
            r.sprite("chrome").box(7, ramY - 6, 15, 41, ramY, 17);
            r.sprite("paint_dark").box(7, 29, 8, 41, 33, 24);
            r.sprite("chrome").cylinder(1, 14, 28 - (9 * k) / 2, 16, 1.2f, 4 + 9 * k, 8).cylinder(1, 34, 28 - (9 * k) / 2, 16, 1.2f, 4 + 9 * k, 8);
            r.sprite("paint_red").box(8, 10, 4, 10, 18, 8).box(38, 10, 4, 40, 18, 8);
            r.sprite("paint_dark").box(22, 0, 28, 28, 2, 32);
            panel(r, 8, 18, 26);
        }
        @Override public int effect() { return 2; }
    }

    // =============================================================== forging press
    static final class ForgePress implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mesh = MeshDraw.pick("forging_press");
            if (mesh != null) {
                long start = System.nanoTime();
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                boolean on = be.animActive();
                float k = on ? 0.5f + 0.5f * Mth.sin(t(be, pt) * 1.5f - 1.2f) : 0;
                float drop = 20.5f * k, top = 45.5f - drop, bh = 8 - 5.5f * k;
                MeshDraw.moved(r, mesh, far, "ram", 0, -drop, 0);
                if (top < 44) r.sprite("chrome").noTint().cylinder(1, 24, (top + 44) / 2, 24, 3.4f, 44 - top, 12);
                r.sprite("flame").glow(on).tint(on ? 0xFFFF8A20 : 0xFF703010).box(18 - 2 * k, 13, 19 - 1.5f * k, 30 + 2 * k, 13 + bh, 29 + 1.5f * k);
                r.glow(false);
                MeshDraw.lamps(r, mesh, far, on);
                meshScreen(r, 6, 10, 42);
                r.noTint().glow(false);
                MeshDebug.drawn(start);
                return;
            }
            boolean on = be.animActive();
            float k = on ? 0.5f + 0.5f * Mth.sin(t(be, pt) * 1.5f - 1.2f) : 0;
            float platenY = 40 - 14 * k;
            r.sprite("concrete").noTint().box(2, 0, 2, 46, 4, 46);
            r.sprite("paint_dark").box(4, 4, 6, 44, 10, 42);
            for (int sx = 0; sx < 2; sx++) for (int sz = 0; sz < 2; sz++)
                r.sprite("chrome").cylinder(1, 9 + sx * 30, 34, 11 + sz * 26, 2, 54, 8);
            r.sprite("paint_light").tint(0xFF4B5563).box(5, 52, 6, 43, 62, 42);
            r.sprite("chrome").noTint().cylinder(1, 24, 47 - 7 * k, 24, 4, 12 + 14 * k, 12);
            r.sprite("paint_dark").box(10, platenY, 12, 38, platenY + 5, 36);
            r.sprite("steel_bare").box(15, platenY - 3, 17, 33, platenY, 31);
            r.sprite("steel_bare").box(14, 10, 16, 34, 13, 32);
            float bh = 8 - 5.5f * k;
            r.sprite("flame").glow(on).tint(on ? 0xFFFF8A20 : 0xFF703010).box(18 - 2 * k, 13, 19 - 1.5f * k, 30 + 2 * k, 13 + bh, 29 + 1.5f * k).glow(false).noTint();
            r.sprite("pipe_red").cylinder(2, 24, 57, 44, 1.2f, 10, 6).cylinder(0, 10, 12, 43, 1.2f, 12, 6);
            r.sprite("paint_blue").box(36, 4, 42, 44, 18, 47);
            panel(r, 6, 10, 42);
            MachineModels.lightStack(r, be, 40, 62, 38);
        }
        @Override public int effect() { return 2; }
    }

    // =============================================================== band saw / cold saw
    static final class BandSaw implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("shops");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                float k = be.animActive() ? (be.animProgress(pt) * 3) % 1f : 0;
                MeshDraw.part(r, mm, far, "bs");
                r.sprite(metal(be)).box(1, 8.3f, 6, 13.4f, 10.3f, 10).noTint();
                r.push().rotate(2, -38 * (1 - k), 25, 13, 11);
                MeshDraw.part(r, mm, far, "bs_head");
                r.pop();
                return;
            }
            boolean on = be.animActive();
            float k = on ? (be.animProgress(pt) * 3) % 1f : 0;
            float ang = 38 * (1 - k);
            cabinet(r, 1, 1, 31, 15, 7, 0xFFE0A32B);
            r.sprite("steel_bare").noTint().box(2, 7, 4, 30, 8, 12);
            r.sprite("paint_dark").box(14, 8, 3, 18, 12, 13);
            r.sprite(metal(be)).box(4, 8, 6, 14, 10, 10);
            r.sprite("paint_light").tint(0xFFE0A32B).box(22, 7, 8, 28, 13, 14);
            r.push().rotate(2, -ang, 25, 13, 11);
            r.sprite("paint_light").tint(0xFFE0A32B).box(8, 12, 7, 27, 16, 15);
            r.sprite("paint_dark").noTint().cylinder(2, 10, 12, 11, 3.2f, 1.4f, 10).cylinder(2, 25, 12, 11, 3.2f, 1.4f, 10);
            r.sprite("steel_bare").box(10, 8.6f, 10.7f, 25, 8.9f, 11.3f);
            r.pop();
            r.sprite("paint_dark").noTint().box(26, 1, 1, 31, 6, 4);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{11, 9, 8}; }
    }

    // =============================================================== gear hobber
    static final class Hobber implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mesh = MeshDraw.pick("gear_hobber");
            if (mesh != null) {
                long start = System.nanoTime();
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                boolean on = be.animActive();
                float wa = on ? -t(be, pt) * 90 % 360 : 0;
                MeshDraw.spun(r, mesh, far, "hob", 0, on ? t(be, pt) * 700 % 360 : 0, 0, 19, 14.5f);
                MeshDraw.spun(r, mesh, far, "spindle", 1, wa, 14, 0, 21.5f);
                r.push().rotate(1, wa, 14, 0, 21.5f);
                r.sprite(metal(be)).noTint().cylinder(1, 14, 18, 21.5f, 3.6f, 3.2f, 16);
                for (int i = 0; i < 8 && !far; i++) { r.push().rotate(1, i * 45, 14, 0, 21.5f); r.box(17.3f, 16.4f, 21, 18.3f, 19.6f, 22); r.pop(); }
                r.pop();
                meshScreen(r, 2, 10, 28);
                r.noTint().glow(false);
                MeshDebug.drawn(start);
                return;
            }
            boolean on = be.animActive();
            cabinet(r, 2, 2, 30, 30, 10, 0xFF8A6F4A);
            r.sprite("cast_iron").noTint().box(3, 10, 6, 29, 12, 28);
            r.sprite("paint_light").tint(0xFF8A6F4A).box(20, 12, 20, 29, 30, 29).box(12, 18, 16, 28, 26, 28);
            float a = on ? t(be, pt) * 700 : 0;
            r.push().rotate(0, a, 15, 21, 18);
            r.sprite("chrome").noTint().cylinder(0, 15, 21, 18, 2.6f, 9, 12);
            r.sprite("steel_bare").cylinder(0, 15, 21, 18, 3.2f, 1.2f, 12).cylinder(0, 12.5f, 21, 18, 3.2f, 1.2f, 12).cylinder(0, 17.5f, 21, 18, 3.2f, 1.2f, 12);
            r.pop();
            r.sprite("cast_iron").noTint().box(8, 12, 12, 20, 14, 24);
            float wa = on ? -t(be, pt) * 90 : 0;
            r.push().rotate(1, wa, 14, 0, 17.5f);
            r.sprite("chrome").cylinder(1, 14, 15, 17.5f, 1, 6, 8);
            r.sprite(metal(be)).cylinder(1, 14, 17, 17.5f, 3.6f, 3, 16);
            r.sprite("steel_bare").cylinder(1, 14, 17, 17.5f, 4.2f, 1, 12);
            r.pop();
            panel(r, 2, 10, 30);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{14, 19, 17.5f}; }
    }

    // =============================================================== tube bender
    static final class TubeBender implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("shops");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                float k = be.animActive() ? (be.animProgress(pt) * 2 % 1f) : 0, bend = Math.min(1, k * 1.6f) * 70;
                MeshDraw.part(r, mm, far, "tb");
                r.sprite(metal(be)).cylinder(0, 22.5f, 9, 8, 1.5f, 27, 12);
                r.push().rotate(1, -bend, 36, 9, 13);
                r.cylinder(0, 41, 9, 8, 1.5f, 10, 12).noTint();
                MeshDraw.part(r, mm, far, "tb_arm");
                r.pop();
                r.sprite("control_screen").glow(true).box(39.9f, 8, 15.8f, 45.1f, 13.2f, 16, 8).glow(false);
                return;
            }
            boolean on = be.animActive();
            float k = on ? (be.animProgress(pt) * 2 % 1f) : 0;
            float bend = on ? Math.min(1, k * 1.6f) * 70 : 0;
            r.sprite("rubber_black").noTint().box(0, 0, 2, 48, 1, 14);
            r.sprite("paint_light").tint(0xFF9AA8B8).box(1, 1, 3, 47, 5, 13);
            r.noTint().sprite("steel_bare").box(1, 5, 5, 40, 6, 11);
            r.sprite("chrome").box(1, 6, 7.5f, 40, 6.6f, 8.5f);
            r.sprite("paint_dark").box(2, 6, 4, 10, 11, 12);
            float px = 36, pz = 8, py = 9;
            r.sprite(metal(be)).cylinder(0, 22, py, pz, 1.5f, 28, 8);
            r.push().rotate(1, -bend, px, py, pz + 5);
            r.cylinder(0, px + 5, py, pz, 1.5f, 10, 8);
            r.pop();
            r.sprite("chrome").cylinder(1, px, py, pz + 5, 5, 4, 14);
            r.push().rotate(1, -bend, px, py, pz + 5);
            r.sprite("paint_red").box(px, py - 2, pz + 3, px + 14, py + 2, pz + 7);
            r.pop();
            r.sprite("paint_dark").noTint().box(36, 1, 13.2f, 47, 10, 15.8f);
            panel(r, 39, 5, 15.8f);
        }
        @Override public int effect() { return 2; }
    }

    // =============================================================== robot welding cell
    static final class WeldCell implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("shops");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                boolean o = be.animActive();
                float s = t(be, pt);
                MeshDraw.part(r, mm, far, "wc");
                // the arm works over the table: turned to it, elbow bent down
                r.push().rotate(1, 90 + (o ? 8 * Mth.sin(s * 0.6f) : 0), 14, 0, 22);
                MeshDraw.part(r, mm, far, "wc_turn");
                r.push().rotate(0, o ? 4 * Mth.sin(s * 1.1f) : -14, 14, 14, 22);
                MeshDraw.part(r, mm, far, "wc_upper");
                r.push().rotate(0, o ? 13 + 4 * Mth.sin(s * 1.7f + 1) : 8, 14, 30, 22);
                MeshDraw.part(r, mm, far, "wc_fore");
                r.pop().pop().pop();
                r.push().rotate(1, o ? s * 20 : 0, 38, 0, 23);
                MeshDraw.part(r, mm, far, "wc_table");
                r.sprite(metal(be)).box(32.6f, 12.4f, 17, 43.4f, 14, 29).box(35, 14, 20, 41, 24, 26).noTint();
                r.pop();
                if (o && ((int) (s * 12) % 3) != 0) r.sprite("flame").glow(true).tint(0xFFD8F0FF).box(37, 24, 21.6f, 39.5f, 25.6f, 24.4f).glow(false).noTint();
                r.sprite("control_screen").glow(true).box(4, 17.4f, 39, 9.2f, 22.2f, 39.2f, 8).glow(false);
                MachineModels.lightStack(r, be, 42, 3, 38);
                r.sprite("glass").tint(0xFFE08A20).box(2.4f, 5.6f, 45.8f, 45.2f, 39.4f, 46.1f, 8 | 4).noTint();
                return;
            }
            boolean on = be.animActive();
            float tm = t(be, pt);
            r.sprite("concrete").noTint().box(1, 0, 1, 47, 2, 47);
            r.sprite("warning_stripes").box(1, 2, 1, 47, 3, 2).box(1, 2, 46, 47, 3, 47);
            r.sprite("paint_yellow");
            for (int i = 0; i <= 3; i++) r.box(2 + i * 14, 2, 45.5f, 4 + i * 14, 40, 47.5f);
            r.sprite("glass").tint(0xFFE08A20).box(4, 8, 46, 46, 38, 46.6f);
            r.noTint().sprite("paint_dark").box(1, 38, 45, 47, 42, 48);
            float sh = on ? 25 * Mth.sin(tm * 1.1f) : 0, el = on ? 20 * Mth.sin(tm * 1.7f + 1) : 0, tu = on ? 30 * Mth.sin(tm * 0.6f) : 0;
            r.sprite("paint_dark").box(6, 2, 14, 22, 8, 30);
            r.push().rotate(1, tu, 14, 0, 22);
            r.sprite("paint_yellow").tint(0xFFE08A20).cylinder(1, 14, 11, 22, 6, 6, 12);
            r.push().rotate(0, sh, 14, 14, 22);
            r.box(11, 12, 19, 17, 30, 25);
            r.push().rotate(0, el, 14, 30, 22);
            r.box(11.5f, 28, 19.5f, 16.5f, 34, 25.5f);
            r.box(12, 30, 20, 16, 31.5f, 40);
            r.noTint().sprite("paint_dark").box(12.5f, 30.5f, 38, 15.5f, 34, 42);
            r.sprite("chrome").box(13.4f, 32f, 41.5f, 14.6f, 33f, 46);
            r.pop(); r.pop(); r.pop();
            r.sprite("paint_dark").box(30, 2, 14, 46, 12, 32);
            float pa = on ? tm * 20 : 0;
            r.push().rotate(1, pa, 38, 0, 23);
            r.sprite(metal(be)).box(32, 12, 16, 44, 14, 30).box(35, 14, 20, 41, 24, 26);
            r.pop();
            if (on && ((int) (tm * 12) % 3) != 0) r.sprite("flame").glow(true).tint(0xFFD8F0FF).box(37, 24, 21, 39.5f, 26, 25).glow(false).noTint();
            r.sprite("paint_dark").noTint().box(2, 2, 36, 10, 14, 44);
            panel(r, 3, 14, 36);
            MachineModels.lightStack(r, be, 42, 3, 38);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{38, 25, 23}; }
        @Override public int effect() { return 1; }
    }

    // =============================================================== heat-treat oven
    static final class Oven implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("shops");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                boolean o = be.animActive();
                MeshDraw.part(r, mm, far, "ov");
                r.sprite("copper_coil").glow(o).tint(o ? 0xFFFF6030 : 0xFF7A4A3A);
                for (int i = 0; i < 4; i++) r.cylinder(2, 4.8f, 6.5f + i * 4, 18, 0.5f, 22, 6).cylinder(2, 27.2f, 6.5f + i * 4, 18, 0.5f, 22, 6);
                r.sprite(metal(be)).tint(o ? 0xFFFFA040 : 0xFFFFFFFF).box(9, 10, 20, 14, 14, 26).box(17, 10, 21, 23, 13, 27).box(11, 16, 20, 21, 19, 26).glow(false).noTint();
                r.push().rotate(1, o ? 0 : -95, 2, 0, 31.6f);
                MeshDraw.part(r, mm, far, "ov_door");
                r.sprite("glass").glow(o).tint(o ? 0xFFFF9A40 : 0xFF5A3A2A).box(7.4f, 8.8f, 33.35f, 24.6f, 17, 33.5f, 8).glow(false).noTint();
                r.pop();
                r.sprite("control_screen").glow(true).box(3.8f, 23.2f, 31.9f, 12, 26.4f, 32.1f, 8).glow(false);
                return;
            }
            boolean on = be.animActive();
            r.sprite("rubber_black").noTint().box(1, 0, 1, 31, 1, 31);
            r.sprite("paint_light").tint(0xFF9E5A3A).box(1, 1, 3, 31, 28, 31);
            r.noTint().sprite("vent_grille").box(1, 22, 2.9f, 31, 27, 3, 4);
            // interior glimpse: element coils, rack with parts, visible through the open door
            r.sprite("firebrick").box(3, 3, 25, 29, 21, 31);
            r.sprite("copper_coil").glow(on).tint(on ? 0xFFFF6030 : 0xFF7A4A3A).box(4, 4, 25, 6, 20, 31).box(26, 4, 25, 28, 20, 31).glow(false).noTint();
            r.sprite("steel_bare").box(8, 9, 25, 24, 10, 31).box(8, 15, 25, 24, 16, 31);
            r.sprite(metal(be)).glow(on).tint(on ? 0xFFFFA040 : 0xFFFFFFFF).box(10, 10, 26, 14, 14, 30).box(17, 10, 27, 22, 13, 30).box(11, 16, 26, 21, 19, 30).glow(false).noTint();
            float open = on ? 0 : 95;
            r.push().rotate(1, -open, 2, 0, 31.6f);
            r.sprite("cast_iron").noTint().box(2, 3, 31, 30, 22, 33);
            r.sprite("glass").glow(on).tint(on ? 0xFFFF9A40 : 0xFF5A3A2A).box(7, 8, 33, 25, 17, 33.2f).glow(false).noTint();
            r.sprite("chrome").box(26.5f, 11, 33, 28, 14, 35);
            r.pop();
            r.sprite("pipe_steel").noTint().cylinder(1, 25, 29, 12, 2.5f, 2, 8);
            r.sprite("paint_dark").box(3, 23, 31.5f, 12, 27, 32);
            r.sprite("control_screen").glow(true).box(4, 24, 32, 11, 26.5f, 32.2f, 8).glow(false);
        }
        @Override public int effect() { return 2; }
    }

    // =============================================================== CNC router
    static final class Router implements MachineModel {
        float[] pos(MultiblockBlockEntity be, float pt) {
            if (!be.animActive()) return new float[]{0.5f, 0.5f};
            float p = be.animProgress(pt) * 6;
            int row = (int) p; float u = p - row; if (row % 2 == 1) u = 1 - u;
            return new float[]{u, Math.min(1, row / 5f)};
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("shops");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                float[] q = pos(be, pt);
                float x = 12 + q[0] * 38, z = 12 + q[1] * 20;
                MeshDraw.part(r, mm, far, "ro");
                MeshDraw.moved(r, mm, far, "ro_gan", x, 0, 0);
                MeshDraw.moved(r, mm, far, "ro_head", x, 0, z);
                r.push().rotate(1, be.animActive() ? t(be, pt) * 1500 : 0, x - 5.6f, 0, z);
                r.sprite("steel_bare").cylinder(1, x - 5.6f, 15.6f, z, 0.45f, 2.6f, 6);
                r.pop();
                r.sprite("control_screen").glow(true).box(56.4f, 6, 48.9f, 62.4f, 11, 49.1f, 8).glow(false);
                return;
            }
            boolean on = be.animActive();
            float[] uv = pos(be, pt);
            float gx = 12 + uv[0] * 38, cz = 12 + uv[1] * 20;
            r.sprite("paint_dark").noTint().box(1, 0, 2, 63, 3, 46);
            r.sprite("paint_green").tint(0xFF4F7A55).box(1, 3, 2, 5, 14, 46).box(59, 3, 2, 63, 14, 46).box(5, 3, 2, 59, 14, 5).box(5, 3, 43, 59, 14, 46);
            r.noTint().sprite("concrete").box(5, 3, 5, 59, 12, 43);
            r.sprite("vent_grille").box(5, 12, 5, 59, 13, 43, 2);
            r.sprite("deck_wood").box(8, 13, 8, 56, 14.5f, 40);
            r.sprite("paint_green").tint(0xFF4F7A55).box(gx - 3, 14, 3, gx, 24, 6).box(gx - 3, 14, 42, gx, 24, 45);
            r.box(gx - 4, 22, 3, gx + 1, 28, 45);
            r.noTint().sprite("chrome").box(gx - 4.2f, 27, 4, gx - 3.8f, 28, 44);
            r.sprite("paint_dark").box(gx - 6, 18, cz - 4, gx + 3, 28, cz + 4);
            float a = on ? t(be, pt) * 1500 : 0;
            r.cylinder(1, gx - 1.5f, 22, cz, 2.6f, 5, 10);
            r.push().rotate(1, a, gx - 1.5f, 0, cz);
            r.sprite("chrome").cylinder(1, gx - 1.5f, 17, cz, 1.2f, 3, 8);
            r.sprite("steel_bare").cylinder(1, gx - 1.5f, 15.2f, cz, 0.45f, 3, 6);
            r.pop();
            r.sprite("rubber_black").cylinder(1, gx - 1.5f, 17.5f, cz, 2.4f, 2.5f, 10);
            r.sprite("pipe_yellow").cylinder(2, gx - 1.5f, 20, cz - 8, 1.1f, 8, 6);
            panel(r, 56, 3, 46);
            r.sprite("paint_red").noTint().box(2, 0, 44, 10, 10, 48);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { float[] uv = pos(be, pt); return new float[]{12 + uv[0] * 38 - (MeshDraw.pick("shops") != null ? 5.6f : 1.5f), 14.6f, 12 + uv[1] * 20}; }
    }

    // =============================================================== injection molder
    static final class Molder implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mesh = MeshDraw.pick("injection_molder");
            if (mesh != null) {
                long start = System.nanoTime();
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                boolean on = be.animActive();
                float cyc = on ? (t(be, pt) * 0.6f) % 1f : 0;
                float open = on ? (cyc < 0.5f ? 0 : Mth.sin((cyc - 0.5f) * 3.1416f * 2) * 5f) : 0;
                float x = 37 + Math.max(0, open) * 1.2f;
                MeshDraw.part(r, mesh, far, "bands", on ? 0xFFFF7A40 : 0xFF8A5A3A, on);
                MeshDraw.moved(r, mesh, far, "platen", x - 37, 0, 0);
                r.sprite("chrome").noTint().cylinder(0, (x + 44) / 2, 17, 16, 1.3f, 44 - x, 8);
                if (on && open > 1.5f) r.sprite("paint_white").box(31.1f, 12 - open, 15, 32.3f, 14 - open, 17);
                meshScreen(r, 2, 12, 24.5f);
                r.noTint().glow(false);
                MeshDebug.drawn(start);
                return;
            }
            boolean on = be.animActive();
            float cyc = on ? (t(be, pt) * 0.6f) % 1f : 0;
            float open = on ? (cyc < 0.5f ? 0 : Mth.sin((cyc - 0.5f) * 3.1416f * 2) * 5f) : 0;
            r.sprite("rubber_black").noTint().box(1, 0, 6, 47, 1, 26);
            r.sprite("paint_light").tint(0xFF3A8A7A).box(1, 1, 8, 47, 9, 24);
            r.sprite("paint_blue").tint(0xFF1F5F55).box(1, 9, 8, 47, 10, 24);
            r.sprite("paint_dark").noTint().box(2, 10, 13, 6, 20, 19);
            r.sprite("steel_bare").cylinder(0, 14, 15, 16, 2.4f, 16, 10);
            r.sprite("copper_coil").glow(on).tint(on ? 0xFFFF7A40 : 0xFF8A5A3A);
            for (int i = 0; i < 3; i++) r.cylinder(0, 10 + i * 4, 15, 16, 2.9f, 2, 10);
            r.glow(false).noTint().sprite("paint_yellow").tint(0xFFE3A21F).box(11, 17, 13, 17, 21, 19);
            r.sprite("pipe_steel").noTint().cylinder(1, 14, 24, 16, 2.4f, 7, 8);
            r.sprite("cast_iron").box(25, 10, 12, 28, 24, 20);
            r.sprite("chrome").cylinder(0, 36, 12, 12.5f, 0.8f, 20, 6).cylinder(0, 36, 22, 12.5f, 0.8f, 20, 6).cylinder(0, 36, 12, 19.5f, 0.8f, 20, 6).cylinder(0, 36, 22, 19.5f, 0.8f, 20, 6);
            r.sprite("steel_bare").box(28, 12, 14, 31, 22, 18);
            r.push().translate(open * 2, 0, 0);
            r.sprite("steel_bare").box(31, 12, 14, 34, 22, 18);
            r.sprite("cast_iron").box(34, 10, 12, 37, 24, 20);
            r.pop();
            r.sprite("cast_iron").box(43, 10, 12, 46, 24, 20);
            r.sprite("chrome").cylinder(0, 40.5f, 17, 16, 1.4f, 7 + open * 2, 8);
            if (on && open > 1) r.sprite("paint_white").box(32, 12 - open, 15, 33.2f, 14 - open, 17);
            r.sprite("paint_dark").box(1, 1, 24, 9, 12, 29);
            panel(r, 2, 12, 24.5f);
        }
        @Override public int effect() { return 2; }
    }
}
