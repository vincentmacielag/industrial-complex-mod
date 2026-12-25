/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.aero;

import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.core.ModSounds;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Models of the eight aerospace machines. Engines and airframes are drawn piece by piece from the selected job's stage and progress. */
final class AeroModels {
    private AeroModels() {}

    static void registerAll() {
        MachineModels.register(MachineType.DSX_CASTING_CELL, new Casting());
        MachineModels.register(MachineType.TBC_COATING_BOOTH, new Coating());
        MachineModels.register(MachineType.AEROSTRUCTURE_HALL, new Hall());
        MachineModels.register(MachineType.JET_ENGINE_ASSEMBLY_STAND, new JetStand());
        MachineModels.register(MachineType.ROCKET_ENGINE_ASSEMBLY_CELL, new RocketCell());
        MachineModels.register(MachineType.ENGINE_TEST_CELL, new TestCell());
        MachineModels.register(MachineType.STATIC_FIRE_STAND, new FireStand());
        MachineModels.register(MachineType.AIRCRAFT_FINAL_ASSEMBLY_JIG, new Jig());
    }

    // ---------------------------------------------------------------------------------------------------- helpers
    static void floor(RenderCtx r, float w, float d) {
        r.sprite("concrete").noTint().box(1, 0, 1, w - 1, 2, d - 1);
        r.sprite("warning_stripes").noTint().box(1, 2, 1, w - 1, 2.4f, 3).box(1, 2, d - 3, w - 1, 2.4f, d - 1);
    }
    static void post(RenderCtx r, float x, float z, float h) { r.sprite("paint_yellow").noTint().box(x - 2, 2, z - 2, x + 2, h, z + 2); }
    static void spawn(MultiblockBlockEntity be, ParticleOptions p, float x, float y, float z, double vx, double vy, double vz) {
        var lv = be.getLevel();
        if (lv == null) return;
        Vec3 w = MachineModels.toWorld(be.getBlockPos(), be.facing(), be.machineType(), x, y, z);
        lv.addParticle(p, w.x, w.y, w.z, vx, vy, vz);
    }
    static Vec3 dir(MultiblockBlockEntity be, float dx, float dz) {
        Vec3 a = MachineModels.toWorld(be.getBlockPos(), be.facing(), be.machineType(), 0, 0, 0), b = MachineModels.toWorld(be.getBlockPos(), be.facing(), be.machineType(), dx, 0, dz);
        Vec3 d = b.subtract(a);
        return d.lengthSqr() < 1e-6 ? Vec3.ZERO : d.normalize();
    }
    /** The mesh for this machine (null = box drawing); also tells the shared engine pieces whether they are far away. */
    static Mesh pick(MultiblockBlockEntity be, String name) { AeroGfx.farNow = MeshDraw.far(be.getBlockPos()); return MeshDraw.pick(name); }
    static void body(RenderCtx r, Mesh mesh) { MeshDraw.part(r, mesh, AeroGfx.farNow, "body"); }
    /** One unit airframe piece of aero_parts.icm, moved to (x, y, z) and stretched to size. */
    static void piece(RenderCtx r, Mesh parts, String name, int colour, float x, float y, float z, float sx, float sy, float sz) {
        r.push().translate(x, y, z);
        r.pose.scale(sx, sy, sz);
        MeshDraw.part(r, parts, AeroGfx.farNow, name, colour, false);
        r.pop();
    }
    static float shake(MultiblockBlockEntity be, float pt, float amp, int salt) { return amp * Mth.sin((be.clientTicks + pt) * (2.3f + salt * 0.7f) + salt * 1.9f); }
    static void screen(RenderCtx r, float x0, float y0, float x1, float y1, float z) { AeroGfx.fitW = x1 - x0 - 3; r.sprite("control_screen").glow(true).noTint().box(x0, y0, z, x1, y1, z + 0.6f, 8); r.glow(false); }
    static void beacon(RenderCtx r, boolean on, float x, float y, float z) {
        r.sprite("paint_dark").noTint().box(x - 1, y, z - 1, x + 1, y + 6, z + 1);
        r.sprite(on ? "flame" : "paint_red").glow(on).noTint().box(x - 1.4f, y + 6, z - 1.4f, x + 1.4f, y + 9, z + 1.4f); r.glow(false);
    }

    /** Industrial arm: column, shoulder, forearm, tool. Fills out[] with the tool tip (model px). */
    static void arm(RenderCtx r, Mesh mesh, float x, float y, float z, float t, float reach, float[] out) {
        float a = Mth.sin(t) * 40, b = 35 + Mth.sin(t * 1.7f) * 25;
        float ey = y + 5 + reach * 0.55f;
        if (mesh != null) {
            boolean far = AeroGfx.farNow;
            r.push().translate(x, y, z);
            MeshDraw.part(r, mesh, far, "arm_base");
            r.push().rotate(1, a, 0, 0, 0);
            MeshDraw.part(r, mesh, far, "arm_upper");
            MeshDraw.spun(r, mesh, far, "arm_fore", 2, b, 0, ey - y, 0);
            r.pop().pop();
        } else {
        r.sprite("paint_yellow").noTint().cylinder(1, x, y + 3, z, 4, 6, 8);
        r.push().rotate(1, a, x, y, z);
        r.sprite("paint_yellow").noTint().box(x - 2.5f, y + 5, z - 2.5f, x + 2.5f, y + 5 + reach * 0.55f, z + 2.5f);
        r.push().rotate(2, b, x, ey, z);
        r.sprite("paint_dark").noTint().box(x - 2f, ey, z - 2f, x + 2f, ey + reach * 0.5f, z + 2f);
        r.sprite("chrome").noTint().box(x - 0.7f, ey + reach * 0.5f, z - 0.7f, x + 0.7f, ey + reach * 0.5f + 5, z + 0.7f);
        r.pop().pop();
        }
        double ra = Math.toRadians(a), rb = Math.toRadians(b);
        float lx = (float) (-Math.sin(rb) * (reach * 0.5f + 5)), ly = (float) (Math.cos(rb) * (reach * 0.5f + 5));
        float dx = lx;
        out[0] = x + (float) (dx * Math.cos(ra)); out[1] = ey + ly; out[2] = z + (float) (-dx * Math.sin(ra));
    }

    // ---------------------------------------------------------------------------------------------------- DSX casting
    static final class Casting implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = on ? be.animProgress(pt) : 0;
            Mesh mesh = pick(be, "casting");
            if (mesh != null) {
                body(r, mesh);
                MeshDraw.part(r, mesh, AeroGfx.farNow, "heater", on ? 0xFFFFA040 : 0xFF70503C, on);
                MeshDraw.moved(r, mesh, AeroGfx.farNow, "mould", 0, 13 + 8 * p, 0);
                MeshDraw.part(r, mesh, AeroGfx.farNow, "glass");
                beacon(r, on, 6.5f, 32, 39);
                return;
            }
            r.sprite("paint_dark").noTint().box(2, 0, 2, 62, 36, 46);
            r.sprite("steel_bare").noTint().box(2, 36, 2, 62, 40, 46);
            r.sprite("glass").tint(0x80A0B8C8).box(10, 10, 46, 54, 30, 46.8f, 8);
            r.sprite("flame").glow(on).tint(on ? 0xFFFFA040 : 0xFF703010).box(12, 12, 45, 52, 28, 45.4f, 8); r.glow(false).noTint();
            float y = 12 + 22 * p;
            r.sprite("firebrick").noTint().cylinder(1, 32, 20, 24, 9, 22, 10);
            r.sprite("chrome").noTint().box(30.5f, y, 22.5f, 33.5f, y + 14, 25.5f);
            r.sprite("copper_coil").noTint().cylinder(1, 32, 24, 24, 11, 4, 12).cylinder(1, 32, 32, 24, 11, 4, 12);
            r.sprite("paint_red").noTint().box(52, 0, 4, 60, 30, 12);
            r.sprite("control_panel").noTint().box(4, 14, 46, 9, 32, 47);
            beacon(r, on, 56, 40, 40);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { if (be.clientTicks % 8 == 0) spawn(be, ParticleTypes.SMOKE, 32, 44, 24, 0, 0.04, 0); return null; }
        @Override public int effect() { return 2; }
        @Override public SoundEvent loopSound() { return ModSounds.SPINDLE_LOOP.get(); }
    }

    // ---------------------------------------------------------------------------------------------------- TBC coating
    static final class Coating implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float t = be.animTime(pt);
            Mesh mesh = pick(be, "tbc_coating_booth");
            if (mesh != null) { meshBooth(r, mesh, on, t); return; }
            r.sprite("paint_light").noTint().box(2, 0, 2, 46, 28, 30);
            r.sprite("glass").tint(0x70B0C8D8).box(8, 6, 30, 40, 24, 30.8f, 8);
            r.sprite("chrome").noTint().cylinder(1, 24, 6, 14, 6, 2, 12);
            r.push().rotate(1, on ? t * 90 : 0, 24, 0, 14);
            r.sprite("steel_bare").tint(0xFFC0C8D4).box(22, 8, 12, 26, 18, 16).noTint();
            r.pop();
            float gx = on ? 24 + 10 * Mth.sin(t * 2.2f) : 34;
            r.sprite("paint_dark").noTint().box(gx - 2, 14, 6, gx + 2, 18, 12);
            r.sprite("chrome").noTint().box(gx - 0.6f, 15, 12, gx + 0.6f, 17, 18);
            if (on) { r.sprite("glass").glow(true).tint(0x90FFF4D0); r.cone(2, gx, 16, 19, 1, 6, 8, 8); r.glow(false).noTint(); }
            r.sprite("paint_green").noTint().box(40, 28, 24, 46, 32, 30);
        }
        private void meshBooth(RenderCtx r, Mesh mesh, boolean on, float t) {
            long start = System.nanoTime();
            boolean far = AeroGfx.farNow;
            body(r, mesh);
            MeshDraw.lamps(r, mesh, far, on);
            MeshDraw.spun(r, mesh, far, "table", 1, on ? t * 90 : 0, 24, 0, 22);
            float gx = 24 + (on ? 7 * Mth.sin(t * 2.2f) : 7);                 // the box drawing's sweep, kept inside the narrower booth
            MeshDraw.moved(r, mesh, far, "gun", gx - 24, 0, 0);
            MeshDraw.part(r, mesh, far, "glass");
            if (on) { r.sprite("glass").glow(true).tint(0x90FFF4D0); r.cone(2, gx, 16, 19, 1, 6, 8, 8); r.glow(false).noTint(); }
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { if (be.clientTicks % 3 == 0) spawn(be, ParticleTypes.WHITE_ASH, 24, 16, 20, 0, 0.01, 0); return null; }
        @Override public int effect() { return 2; }
    }

    // ---------------------------------------------------------------------------------------------------- Aerostructure hall
    static final class Hall implements MachineModel {
        final float[] tip = new float[3];
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = on ? be.animProgress(pt) : 0, t = be.animTime(pt);
            Mesh mesh = pick(be, "hall");
            float bx = on ? 20 + 88 * (0.5f + 0.5f * Mth.sin(t * 0.6f)) : 64;
            if (mesh != null) { body(r, mesh); MeshDraw.moved(r, mesh, AeroGfx.farNow, "bridge", bx, 0, 0); }
            else {
                floor(r, 128, 96);
                for (float x : new float[]{6, 122}) for (float z : new float[]{6, 90}) post(r, x, z, 70);
                r.sprite("paint_yellow").noTint().box(4, 68, 4, 124, 72, 9).box(4, 68, 87, 124, 72, 92);
                r.sprite("paint_dark").noTint().box(12, 14, 20, 116, 20, 76);
                for (int i = 0; i < 7; i++) r.sprite("steel_bare").noTint().box(18 + i * 14, 20, 24, 20 + i * 14, 30, 72);
            }
            float w = 96 * (on ? p : 0.15f);
            r.sprite("paint_light").tint(0xFFD8DEE6).box(14, 30, 26, 14 + Math.max(w, 2), 31.6f, 70);
            r.sprite("chrome").noTint();
            for (int i = 0; i < 12; i++) if (i * 8 < w) r.box(14 + i * 8, 31.6f, 27, 14.8f + i * 8, 32, 69);
            if (mesh == null) r.sprite("paint_dark").noTint().box(bx - 4, 60, 8, bx + 4, 68, 88);
            arm(r, mesh, bx, 40, 30, on ? t * 1.3f : 0, 22, tip);
            arm(r, mesh, bx, 40, 66, on ? t * 1.3f + 2f : 1f, 22, new float[3]);
            if (mesh == null) {
                r.sprite("steel_bare").tint(0xFFD0D4DC).box(100, 2, 4, 124, 10, 24).noTint();
                r.sprite("paint_white").noTint().cylinder(0, 108, 10, 80, 8, 24, 12);
            }
            screen(r, 4, 8, 44, 24, 90);
            AeroGfx.text(r, on ? "RIVETING " + (int) (p * 100) + "%" : "READY", 6, 21, 90.8f, 0.9f, on ? 0xFFFFC040 : 0xFF66FF99);
            beacon(r, on, 118, 2, 84);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{tip[0], tip[1], tip[2]}; }
        @Override public int effect() { return 1; }
    }

    // ---------------------------------------------------------------------------------------------------- Jet engine assembly stand
    static final class JetStand implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float t = be.animTime(pt);
            Mesh mesh = pick(be, "jetstand");
            float tx = on ? 72 + 38 * Mth.sin(t * 0.45f) : 72;
            if (mesh != null) { body(r, mesh); MeshDraw.moved(r, mesh, AeroGfx.farNow, "trolley", tx, 0, 0); }
            else {
                floor(r, 144, 80);
                r.sprite("paint_dark").noTint().box(20, 2, 30, 124, 6, 50);
                for (float x : new float[]{34, 72, 110}) { r.sprite("paint_yellow").noTint().box(x - 3, 6, 34, x + 3, 22, 46); r.sprite("steel_bare").noTint().box(x - 5, 22, 36, x + 5, 24, 44); }
                for (float x : new float[]{6, 138}) for (float z : new float[]{8, 72}) post(r, x, z, 74);
                r.sprite("paint_dark").noTint().box(4, 72, 5, 140, 76, 10).box(4, 72, 70, 140, 76, 75);
                r.sprite("paint_dark").noTint().box(tx - 4, 68, 8, tx + 4, 72, 72);
                r.sprite("paint_red").noTint().box(tx - 3, 64, 36, tx + 3, 68, 44);
                r.sprite("pipe_steel").noTint().box(tx - 0.4f, 52, 39.6f, tx + 0.4f, 64, 40.4f);
                r.sprite("chrome").noTint().box(tx - 2, 49, 38, tx + 2, 52, 42);
            }
            float lvl = AeroGfx.level(be, pt, "jet", AeroGfx.JET_BOUNDS);
            String var = AeroGfx.variant(be, "turbofan_ti");
            r.push().translate(72, 35, 40);
            AeroGfx.jet(r, lvl, var, on ? t * 220 : 0, true);
            r.pop();
            if (mesh == null) r.sprite("paint_light").noTint().box(116, 6, 60, 140, 34, 76);
            screen(r, 118, 18, 138, 32, 76);
            var st = AeroGfx.stage(be);
            String s = st == null ? "SELECT STAGE" : switch (st.stage()) { case 1 -> "ROTOR"; case 2 -> "GAS CORE"; default -> "ENGINE"; };
            AeroGfx.text(r, s, 119, 28, 76.8f, 0.9f, 0xFF66FF99);
            AeroGfx.text(r, on ? "BUILD " + (int) (be.animProgress(pt) * 100) + "%" : "IDLE", 119, 22, 76.8f, 0.9f, on ? 0xFFFFC040 : 0xFFAAAAAA);
            beacon(r, on, 10, 6, 66);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{72, 36, 40}; }
        @Override public int effect() { return 1; }
    }

    // ---------------------------------------------------------------------------------------------------- Rocket engine assembly cell
    static final class RocketCell implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float t = be.animTime(pt);
            Mesh mesh = pick(be, "rocketcell");
            float tx = on ? 56 + 24 * Mth.sin(t * 0.4f) : 56;
            if (mesh != null) { body(r, mesh); MeshDraw.moved(r, mesh, AeroGfx.farNow, "bridge", tx, 0, 0); }
            else {
                floor(r, 112, 112);
                r.sprite("paint_dark").noTint().box(30, 2, 30, 82, 6, 82);
                for (float x : new float[]{6, 106}) for (float z : new float[]{6, 106}) post(r, x, z, 124);
                r.sprite("paint_yellow").noTint().box(4, 120, 4, 108, 124, 8).box(4, 120, 104, 108, 124, 108).box(4, 120, 4, 8, 124, 108).box(104, 120, 4, 108, 124, 108);
                r.sprite("grating").noTint().box(8, 46, 8, 104, 48, 22).box(8, 46, 90, 104, 48, 104);
                r.sprite("paint_dark").noTint().box(tx - 4, 116, 8, tx + 4, 120, 104);
                r.sprite("pipe_steel").noTint().box(tx - 0.4f, 100, 55.6f, tx + 0.4f, 116, 56.4f);
                r.sprite("chrome").noTint().box(tx - 2, 97, 54, tx + 2, 100, 58);
            }
            float lvl = AeroGfx.level(be, pt, "rocket", AeroGfx.ROCKET_BOUNDS);
            String var = AeroGfx.variant(be, "heavy");
            if (mesh == null) r.sprite("paint_dark").noTint().box(8, 70, 54, 44, 74, 58).box(68, 70, 54, 104, 74, 58);
            r.push().translate(56, 72, 56);
            AeroGfx.rocket(r, lvl, var, t * 40);
            r.pop();
            if (mesh == null) r.sprite("paint_light").noTint().box(80, 6, 84, 108, 36, 104);
            screen(r, 82, 14, 106, 34, 104);
            var st = AeroGfx.stage(be);
            AeroGfx.text(r, st == null ? "SELECT STAGE" : switch (st.stage()) { case 1 -> "CHAMBER"; case 2 -> "POWERHEAD"; default -> var.toUpperCase(); }, 83, 30, 104.8f, 0.8f, 0xFF66FF99);
            AeroGfx.text(r, on ? "BUILD " + (int) (be.animProgress(pt) * 100) + "%" : "IDLE", 83, 22, 104.8f, 0.8f, on ? 0xFFFFC040 : 0xFFAAAAAA);
            beacon(r, on, 8, 6, 100);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{56, 72, 56}; }
        @Override public int effect() { return 1; }
    }

    // ---------------------------------------------------------------------------------------------------- Engine test cell
    static final class TestCell implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = on ? be.animProgress(pt) : 0, th = AeroGfx.thrust(p), t = be.animTime(pt);
            String var = AeroGfx.variant(be, "turbofan_ti");
            Mesh mesh = pick(be, "testcell");
            if (mesh != null) body(r, mesh);
            else {
                floor(r, 176, 112);
                r.sprite("concrete").noTint().box(2, 2, 2, 174, 40, 8).box(2, 2, 2, 8, 40, 76).box(168, 2, 2, 174, 40, 76);
                r.sprite("firebrick").noTint(); r.push().rotate(2, -30, 150, 10, 40); r.box(146, 10, 12, 152, 62, 74); r.pop();
                r.sprite("grating").noTint().box(10, 2, 8, 140, 3, 72);
                r.sprite("paint_yellow").noTint().box(30, 3, 26, 120, 8, 30).box(30, 3, 54, 120, 8, 58);
                for (float x : new float[]{44, 106}) r.sprite("paint_dark").noTint().box(x - 3, 8, 24, x + 3, 24, 60);
                r.sprite("red_button").noTint().box(20, 12, 40, 28, 18, 46);
            }
            float jx = shake(be, pt, 0.5f * th, 1), jy = shake(be, pt, 0.5f * th, 2);
            r.push().translate(72 + jx, 38 + jy, 42).scale(1.2f);
            AeroGfx.jet(r, 5f, var, on ? t * (200 + 700 * th) : 0, true);
            if (on) AeroGfx.flame(r, 0, 66, 0, 0, 8, 2.5f, 22, th, t * 9);
            r.pop();
            if (mesh == null) {
                r.sprite("paint_light").noTint().box(10, 2, 80, 70, 36, 108);
                r.sprite("glass").tint(0x80A0C0D0).box(14, 18, 108, 66, 32, 108.8f, 8);
                r.sprite("paint_dark").noTint().box(72, 2, 90, 170, 56, 108);
            }
            screen(r, 76, 24, 166, 52, 108);
            float kn = th * (var.equals("turbojet") ? 180 : var.contains("cf") ? 360 : 380);
            int egt = (int) (420 + 520 * th);
            AeroGfx.text(r, "TEST CELL  " + var.toUpperCase(), 79, 50, 108.9f, 1.1f, 0xFF66FF99);
            AeroGfx.text(r, String.format("THRUST %4d kN", (int) kn), 79, 44.5f, 108.9f, 1.0f, 0xFFFFFFFF);
            AeroGfx.text(r, String.format("EGT    %4d C", egt), 79, 39, 108.9f, 1.0f, egt > 900 ? 0xFFFF6040 : 0xFFFFFFFF);
            AeroGfx.text(r, String.format("N1     %3d %%", (int) (th * 100)), 79, 33.5f, 108.9f, 1.0f, 0xFFFFFFFF);
            boolean pass = on && p > 0.95f;
            AeroGfx.text(r, pass ? "RESULT: PASS - CERTIFIED" : on ? (p < 0.25f ? "SPOOL UP" : p > 0.92f ? "SPOOL DOWN" : "RUN AT MAX POWER") : "READY", 79, 28, 108.9f, 1.0f, pass ? 0xFF55FF55 : 0xFFFFC040);
            beacon(r, on, 160, 2, 100);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            float th = AeroGfx.thrust(be.animProgress(0));
            if (th < 0.05f || be.getLevel() == null) return null;
            Vec3 d = dir(be, 1, 0);
            var rnd = be.getLevel().random;
            for (int i = 0; i < 1 + (int) (3 * th); i++) {
                spawn(be, ParticleTypes.FLAME, 128 + rnd.nextInt(10), 40, 42, d.x * 0.9 * th, 0.02, d.z * 0.9 * th);
                if (rnd.nextInt(3) == 0) spawn(be, ParticleTypes.LARGE_SMOKE, 140, 44, 42, d.x * 0.4, 0.05, d.z * 0.4);
            }
            return null;
        }
        @Override public int effect() { return 2; }
        @Override public SoundEvent loopSound() { return ModSounds.BOAT_ENGINE_LOOP.get(); }
    }

    // ---------------------------------------------------------------------------------------------------- Static fire stand
    static final class FireStand implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = on ? be.animProgress(pt) : 0, th = AeroGfx.thrust(p), t = be.animTime(pt);
            String var = AeroGfx.variant(be, "heavy");
            Mesh mesh = pick(be, "firestand");
            if (mesh != null) body(r, mesh);
            else {
                floor(r, 112, 112);
                r.sprite("firebrick").noTint().box(24, 2, 24, 88, 8, 88);
                r.sprite("concrete").noTint().cone(1, 56, 16, 56, 26, 3, 16, 4);
                for (float x : new float[]{8, 104}) for (float z : new float[]{8, 104}) r.sprite("paint_yellow").noTint().box(x - 3, 2, z - 3, x + 3, 250, z + 3);
                for (float y : new float[]{60, 120, 180, 240}) r.sprite("paint_dark").noTint().box(5, y, 5, 107, y + 4, 9).box(5, y, 103, 107, y + 4, 107).box(5, y, 5, 9, y + 4, 107).box(103, y, 5, 107, y + 4, 107);
                r.sprite("grating").noTint().box(9, 176, 9, 103, 178, 103);
                r.sprite("paint_dark").noTint().box(30, 188, 30, 82, 196, 82);
                r.sprite("red_button").noTint().box(50, 196, 50, 62, 200, 62);
            }
            float jx = shake(be, pt, 0.7f * th, 3), jz = shake(be, pt, 0.7f * th, 4);
            r.push().translate(56 + jx, 160, 56 + jz);
            if (mesh != null) MeshDraw.part(r, mesh, AeroGfx.farNow, "tank");
            else r.sprite("paint_yellow").noTint().cylinder(1, 0, 30, 0, 14, 36, 14);
            AeroGfx.rocket(r, 4f, var, 0);
            float len = var.equals("vacuum") ? 56 : 38;
            if (on) AeroGfx.flame(r, 1, 0, -12 - len + 2, 0, var.equals("vacuum") ? 30 : 20, 5, 150, th, t * 11);
            r.pop();
            if (mesh == null) r.sprite("paint_dark").noTint().box(30, 20, 108, 82, 60, 110);
            screen(r, 32, 22, 80, 58, 110);
            float kn = th * (var.equals("vacuum") ? 1100 : 2200);
            AeroGfx.text(r, "STATIC FIRE " + var.toUpperCase(), 34, 52, 110.7f, 0.9f, 0xFF66FF99);
            AeroGfx.text(r, String.format("THRUST %4d kN", (int) kn), 34, 45, 110.7f, 0.9f, 0xFFFFFFFF);
            AeroGfx.text(r, String.format("Pc     %3d bar", (int) (th * 240)), 34, 39, 110.7f, 0.9f, 0xFFFFFFFF);
            AeroGfx.text(r, String.format("MFLOW  %3d kg/s", (int) (th * (var.equals("vacuum") ? 330 : 680))), 34, 33, 110.7f, 0.9f, 0xFFFFFFFF);
            boolean pass = on && p > 0.95f;
            AeroGfx.text(r, pass ? "PASS - CERTIFIED" : on ? (p < 0.25f ? "IGNITION / RAMP" : p > 0.92f ? "CUTOFF" : "MAIN STAGE") : "READY", 34, 26, 110.7f, 0.9f, pass ? 0xFF55FF55 : 0xFFFFC040);
            beacon(r, on, 92, 2, 96);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            float th = AeroGfx.thrust(be.animProgress(0));
            if (th < 0.05f || be.getLevel() == null) return null;
            var rnd = be.getLevel().random;
            for (int i = 0; i < 2 + (int) (5 * th); i++) {
                spawn(be, ParticleTypes.FLAME, 56 + rnd.nextInt(30) - 15, 14, 56 + rnd.nextInt(30) - 15, (rnd.nextDouble() - 0.5) * 0.5 * th, 0.05, (rnd.nextDouble() - 0.5) * 0.5 * th);
                if (rnd.nextInt(2) == 0) spawn(be, ParticleTypes.CLOUD, 56 + rnd.nextInt(20) - 10, 10, 56 + rnd.nextInt(20) - 10, (rnd.nextDouble() - 0.5) * 0.7 * th, 0.08 * th, (rnd.nextDouble() - 0.5) * 0.7 * th);
            }
            return null;
        }
        @Override public int effect() { return 2; }
        @Override public SoundEvent loopSound() { return ModSounds.BOAT_ENGINE_LOOP.get(); }
    }

    // ---------------------------------------------------------------------------------------------------- Aircraft final assembly jig
    static final class Jig implements MachineModel {
        final float[] tip = new float[3];
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float t = be.animTime(pt);
            Mesh mesh = pick(be, "jig"), parts = mesh == null ? null : MeshDraw.pick("aero_parts");
            if (parts == null) mesh = null;
            if (mesh != null) body(r, mesh);
            else {
                floor(r, 240, 176);
                for (float x : new float[]{6, 234}) for (float z : new float[]{6, 170}) post(r, x, z, 90);
                r.sprite("paint_yellow").noTint().box(4, 88, 4, 236, 92, 9).box(4, 88, 167, 236, 92, 172);
                r.sprite("paint_dark").noTint().box(4, 88, 4, 9, 92, 172).box(231, 88, 4, 236, 92, 172);
            }
            float lvl = AeroGfx.level(be, pt, "air", AeroGfx.AIR_BOUNDS);
            String var = AeroGfx.variant(be, "airliner");
            float L, R, span, sweep, yb = 40, cz = 88;
            boolean jet = var.equals("fighter") || var.equals("stealth");
            switch (var) {
                case "business" -> { L = 150; R = 11; span = 50; sweep = 20; }
                case "transport" -> { L = 220; R = 17; span = 78; sweep = 8; }
                case "fighter", "stealth" -> { L = 130; R = 8; span = 38; sweep = 52; }
                default -> { L = 190; R = 14; span = 70; sweep = 28; }
            }
            float x0 = 120 - L / 2;
            int skin = var.equals("stealth") ? 0xFF3A3E46 : var.equals("fighter") ? 0xFF8A9098 : 0xFFF2F4F8;
            for (int i = 0; i < 5; i++) {
                float x = x0 + 18 + i * (L - 36) / 4f;
                if (mesh == null) { r.sprite("paint_dark").noTint().box(x - 3, 2, cz - 12, x + 3, yb - R, cz + 12); continue; }
                piece(r, parts, "a_saddle", 0xFFFFFFFF, x, yb, cz, 1, R, R);
                r.sprite("paint_dark").noTint().box(x - 3.5f, 2, cz - R * 0.75f, x + 3.5f, 3.4f, cz + R * 0.75f);
                r.sprite("paint_yellow").box(x - 1.6f, 3.4f, cz - R * 0.5f, x + 1.6f, yb - R * 1.36f, cz - R * 0.5f + 2)
                 .box(x - 1.6f, 3.4f, cz + R * 0.5f - 2, x + 1.6f, yb - R * 1.36f, cz + R * 0.5f);
            }
            for (int i = 0; i < 4; i++) {
                float f = AeroGfx.ins(lvl, i * 0.3f, i * 0.3f + 0.3f);
                if (f <= 0) continue;
                float sl = L / 4f, x = x0 + sl * (i + 0.5f);
                r.push().translate(0, (1 - f) * 40, 0);
                float rr = i == 3 ? R * 0.75f : i == 0 && jet ? R * 0.8f : R;
                if (mesh == null) {
                    r.sprite("paint_white").tint(skin).cylinder(0, x, yb, cz, rr, sl - 0.6f, 16);
                    r.sprite("chrome").noTint().cylinder(0, x - sl / 2f, yb, cz, rr + 0.3f, 1.0f, 16);
                } else {
                    piece(r, parts, i == 3 ? "a_tail" : "a_fus", skin, x, yb, cz, sl - (i == 3 ? 0 : 0.6f), i == 3 ? R : rr, i == 3 ? R : rr);
                    piece(r, parts, "a_joint", 0xFFFFFFFF, x - sl / 2f, yb, cz, 1, (i == 3 ? R : rr) + 0.3f, (i == 3 ? R : rr) + 0.3f);
                }
                r.pop();
            }
            float f = AeroGfx.ins(lvl, 1.2f, 1.7f);
            if (f > 0) {
                float wx = x0 + L * (jet ? 0.55f : 0.42f), chord = jet ? 40 : 26;
                for (int s = -1; s <= 1; s += 2) {
                    r.push().translate(0, (1 - f) * 40, 0).rotate(1, -s * sweep, wx, yb, cz);
                    float zs = cz + s * R * 0.6f, ze = cz + s * (R * 0.6f + span * f);
                    if (mesh == null) r.sprite("paint_white").tint(skin).box(wx - chord * 0.5f, yb - R * 0.35f, Math.min(zs, ze), wx + chord * 0.5f, yb - R * 0.35f + 2.4f, Math.max(zs, ze));
                    else piece(r, parts, s > 0 ? "a_wing_r" : "a_wing_l", skin, wx, yb - R * 0.35f, zs, chord, 2.4f, span * f);
                    r.pop();
                }
            }
            f = AeroGfx.ins(lvl, 1.7f, 2.0f);
            if (f > 0) {
                float tx = x0 + L - 8;
                r.push().translate(0, (1 - f) * 40, 0);
                if (mesh == null) {
                    r.sprite("paint_white").tint(skin).box(tx - 10, yb + R * 0.4f, cz - 1, tx + 4, yb + R + 14, cz + 1);
                    if (jet) r.box(tx - 8, yb, cz - 14, tx - 2, yb + 1.8f, cz + 14); else r.box(tx - 8, yb + 1, cz - 20, tx - 1, yb + 2.6f, cz + 20);
                } else {
                    piece(r, parts, "a_fin", skin, tx + 1, yb + R * 0.4f, cz, 12, R * 0.6f + 14, 2);
                    float reach = jet ? 14 : 20;
                    piece(r, parts, "a_wing_r", skin, tx - 5, yb + 1, cz, jet ? 6 : 7, 1.6f, reach);
                    piece(r, parts, "a_wing_l", skin, tx - 5, yb + 1, cz, jet ? 6 : 7, 1.6f, reach);
                }
                r.pop();
            }
            f = AeroGfx.ins(lvl, 2.0f, 2.4f);
            if (f > 0) {
                r.push().translate(0, (1 - f) * 30, 0);
                for (float[] g : new float[][]{{x0 + L * 0.2f, cz}, {x0 + L * 0.5f, cz - 8}, {x0 + L * 0.5f, cz + 8}}) {
                    if (mesh == null) {
                        r.sprite("steel_bare").noTint().box(g[0] - 1, yb - R - 12, g[1] - 1, g[0] + 1, yb - R, g[1] + 1);
                        r.sprite("rubber_black").box(g[0] - 3, yb - R - 18, g[1] - 2, g[0] + 3, yb - R - 12, g[1] + 2);
                    } else piece(r, parts, "a_gear", 0xFFFFFFFF, g[0], yb - R, g[1], 1, 1, 1);
                }
                r.pop();
            }
            f = AeroGfx.ins(lvl, 2.4f, 2.7f);
            if (f > 0) {
                float nr = jet ? R * 0.8f : R;
                r.push().translate(-(1 - f) * 30, 0, 0);
                if (mesh == null) r.sprite("paint_white").tint(skin).cone(0, x0 - 7, yb, cz, 1.5f, nr, 14, 14);
                else {
                    piece(r, parts, "a_nose", skin, x0, yb, cz, 14, nr, nr);
                    if (!jet) piece(r, parts, "a_canopy", 0xFFFFFFFF, x0 - 7, yb + R * 0.52f, cz, 8, R * 0.3f, R * 0.5f);
                }
                r.pop();
            }
            f = AeroGfx.ins(lvl, 2.7f, 3.5f);
            if (f > 0 && mesh != null) {
                if (jet) piece(r, parts, "a_canopy", 0xFFFFFFFF, x0 + 21, yb + R * 0.7f, cz, 18, R * 0.3f + 1.8f, 3);
                else for (int i = 0, n = (int) (14 * f); i < n; i++) {
                    float x = x0 + 24 + i * (L - 70) / 14f;
                    piece(r, parts, "a_window", 0xFFFFFFFF, x, yb + 2, cz - R + 0.4f, 1, 1, 1);
                    piece(r, parts, "a_window", 0xFFFFFFFF, x, yb + 2, cz + R - 0.4f, 1, 1, 1);
                }
            } else if (f > 0) {
                r.sprite("glass").tint(0xFF203040);
                if (jet) r.box(x0 + 12, yb + R * 0.6f, cz - 3, x0 + 30, yb + R + 1.5f, cz + 3);
                else for (int i = 0, n = (int) (14 * f); i < n; i++) { float x = x0 + 24 + i * (L - 70) / 14f; r.box(x, yb + 2, cz - R - 0.3f, x + 3, yb + 5, cz - R + 0.3f); r.box(x, yb + 2, cz + R - 0.3f, x + 3, yb + 5, cz + R + 0.3f); }
                r.noTint();
            }
            f = AeroGfx.ins(lvl, 3.5f, 4.3f);
            if (f > 0) {
                r.push().translate(0, (1 - f) * 40, 0);
                float[] zs = var.equals("transport") ? new float[]{cz - 58, cz - 30, cz + 30, cz + 58} : jet ? new float[]{cz - 5, cz + 5} : new float[]{cz - 32, cz + 32};
                for (float z : zs) {
                    float ex = jet ? x0 + L - 18 : x0 + L * 0.42f - 8, ey = jet ? yb : yb - R * 0.35f - 7;
                    if (mesh == null) {
                        r.sprite("chrome").noTint().cylinder(0, ex, ey, z, jet ? 4.2f : 6.2f, jet ? 34 : 24, 12);
                        r.sprite("steel_bare").tint(0xFF707880).cone(0, ex + (jet ? 20 : 14), ey, z, jet ? 4 : 5.2f, 3, 6, 12); r.noTint();
                    } else {
                        piece(r, parts, "a_nacelle", skin, ex + (jet ? 3 : 2), ey, z, jet ? 40 : 28, jet ? 4.2f : 6.2f, jet ? 4.2f : 6.2f);
                        if (!jet) r.sprite("steel_bare").noTint().box(ex, ey + 5.4f, z - 0.6f, ex + 14, yb - R * 0.35f + 0.6f, z + 0.6f);
                    }
                }
                r.pop();
            }
            f = AeroGfx.ins(lvl, 4.3f, 4.8f);
            if (f > 0 && !var.equals("stealth")) r.sprite("paint_blue").noTint().box(x0 + 8, yb - 1, cz - R - 0.5f, x0 + 8 + (L - 16) * f, yb + 1, cz - R + 0.1f).box(x0 + 8, yb - 1, cz + R - 0.1f, x0 + 8 + (L - 16) * f, yb + 1, cz + R + 0.5f);
            float ax = on ? 120 + 80 * Mth.sin(t * 0.3f) : 120;
            if (mesh == null) r.sprite("paint_dark").noTint().box(ax - 4, 82, 6, ax + 4, 90, 170);
            else MeshDraw.moved(r, mesh, AeroGfx.farNow, "bridge", ax, 0, 0);
            arm(r, mesh, ax, 56, 28, on ? t * 1.2f : 0, 26, tip);
            arm(r, mesh, ax, 56, 148, on ? t * 1.2f + 2.2f : 1f, 26, new float[3]);
            if (mesh == null) r.sprite("paint_light").noTint().box(10, 2, 150, 60, 30, 170);
            screen(r, 14, 12, 56, 28, 170);
            var st = AeroGfx.stage(be);
            AeroGfx.text(r, st == null ? "SELECT STAGE" : switch (st.stage()) { case 1 -> "STRUCTURE JOIN"; case 2 -> "SYSTEMS FIT-OUT"; default -> "FINAL: " + var.toUpperCase(); }, 16, 23, 170.8f, 1.0f, 0xFF66FF99);
            AeroGfx.text(r, on ? "ASSEMBLY " + (int) (be.animProgress(pt) * 100) + "%" : "IDLE", 16, 17, 170.8f, 1.0f, on ? 0xFFFFC040 : 0xFFAAAAAA);
            beacon(r, on, 220, 2, 160);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{tip[0], tip[1], tip[2]}; }
        @Override public int effect() { return 1; }
    }
}
