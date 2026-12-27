/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.defense;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.defense.*;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

/** Models for the test range props and the engine test stand (block-local pixels, front = +z). */
public final class PropModels {
    private PropModels() {}

    public static class Renderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
        interface Draw<T> { void draw(T be, RenderCtx r, float pt); }
        private final Draw<T> draw; private final double grow;
        Renderer(Draw<T> d, double grow) { this.draw = d; this.grow = grow; }
        @Override public void render(T be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
            if (be.getLevel() == null) return;
            int l2 = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above());
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-be.getBlockState().getValue(PropBlock.FACING).toYRot()));
            pose.translate(-0.5, 0, -0.5);
            draw.draw(be, new RenderCtx(pose, buf, l2), pt);
            pose.popPose();
        }
        @Override public boolean shouldRenderOffScreen(T be) { return true; }
        @Override public int getViewDistance() { return 128; }
        @Override public AABB getRenderBoundingBox(T be) { return new AABB(be.getBlockPos()).inflate(grow).expandTowards(0, 2, 0); }
    }

    public static Renderer<RangeTargetBlockEntity> target(BlockEntityRendererProvider.Context c) {
        return new Renderer<>((be, r, pt) -> {
            switch (be.kind()) { case BOARD -> board(be, r, pt); case HULK -> hulk(be, r, pt); case RADAR -> radar(be, r, pt); }
            r.noTint().glow(false);
        }, 3);
    }
    public static Renderer<RangeConsoleBlockEntity> console(BlockEntityRendererProvider.Context c) { return new Renderer<>(PropModels::console, 2); }
    public static Renderer<EngineStandBlockEntity> stand(BlockEntityRendererProvider.Context c) { return new Renderer<>(PropModels::stand, 6); }

    // ---------------------------------------------------------------- target board
    static void board(RangeTargetBlockEntity be, RenderCtx r, float pt) {
        Mesh m = MeshDraw.pick("props");
        boolean far = MeshDraw.far(r, 32);
        if (m != null) MeshDraw.part(r, m, far, "tb_base");
        else {
            r.sprite("concrete").box(1, 0, 3, 15, 2, 13);
            r.sprite("paint_dark").box(2, 2, 4, 4, 12, 6).box(12, 2, 4, 14, 12, 6);
        }
        float fall = be.hit ? Math.min(1f, (be.sinceHit + pt) / 14f) : 0f;
        r.push().rotate(0, -78 * fall * fall, 8, 12, 5);
        float cx = 8, cy = 23;
        if (m != null) MeshDraw.part(r, m, far, "tb");
        else {
        r.sprite("deck_wood").box(-5, 11, 5, 21, 35, 7.2f);
        r.sprite("paint_dark").box(-5.6f, 11, 4.6f, -4.4f, 35, 7.6f).box(20.4f, 11, 4.6f, 21.6f, 35, 7.6f).box(-5, 34.4f, 4.6f, 21, 35.6f, 7.6f).box(-5, 10.4f, 4.6f, 21, 11.6f, 7.6f);
        r.sprite("paint_white").box(cx - 10, cy - 10, 7.2f, cx + 10, cy + 10, 7.35f);
        r.sprite("paint_red").box(cx - 8, cy - 8, 7.35f, cx + 8, cy + 8, 7.5f);
        r.sprite("paint_white").box(cx - 6, cy - 6, 7.5f, cx + 6, cy + 6, 7.65f);
        r.sprite("paint_red").box(cx - 4, cy - 4, 7.65f, cx + 4, cy + 4, 7.8f);
        r.sprite("paint_yellow").box(cx - 2, cy - 2, 7.8f, cx + 2, cy + 2, 7.95f);
        }
        if (be.hit) {
            r.sprite("carbon").box(cx - 3, cy - 1, 7.96f, cx + 1, cy + 3, 8.05f).box(cx + 4, cy - 6, 7.96f, cx + 7, cy - 3, 8.05f).box(cx - 8, cy + 3, 7.96f, cx - 6, cy + 5, 8.05f);
            r.sprite("carbon").box(-2, 30, 7.2f, 3, 35, 7.3f);
        }
        r.pop();
        r.noTint();
    }

    // ---------------------------------------------------------------- old tank hulk (rusted, ~3 blocks long)
    static void hulk(RangeTargetBlockEntity be, RenderCtx r, float pt) {
        int rust = be.hit ? 0xFF4A423C : 0xFF8F5B3A, rust2 = be.hit ? 0xFF35302C : 0xFF6E4A33;
        Mesh m = MeshDraw.pick("props");
        if (m != null) {
            boolean far = MeshDraw.far(r, 36);
            MeshDraw.part(r, m, far, "hk_c");
            MeshDraw.part(r, m, far, "hk1", rust, false);
            MeshDraw.part(r, m, far, "hk2", rust2, false);
            r.push().rotate(1, 24, 8, 0, 5);
            MeshDraw.part(r, m, far, "hk_t", rust, false);
            MeshDraw.part(r, m, far, "hk_t2", rust2, false);
            r.push().rotate(0, be.hit ? -14 : -4, 8, 17.5f, 10);
            MeshDraw.part(r, m, far, "hk_g", rust, false);
            r.pop().pop();
            burn(be, r, pt);
            return;
        }
        r.sprite("concrete").box(-10, 0, -12, 26, 1, 30);
        // tracks
        for (int s = 0; s < 2; s++) {
            float x0 = s == 0 ? -7 : 17, x1 = x0 + 6;
            r.sprite("cast_iron").tint(rust2).box(x0, 2, -14, x1, 9, 28);
            r.box(x0, 1, -11, x1, 2, 25).box(x0, 9, -12, x1, 10.2f, 26);
            r.sprite("steel_bare").tint(rust);
            for (int i = 0; i < 6; i++) r.cylinder(0, s == 0 ? x0 - 0.2f : x1 + 0.2f, 5.5f, -10 + i * 7f, 3.2f, 0.5f, 10);
            r.sprite("cast_iron").tint(0xFF3A332E);
            for (int i = 0; i < 14; i++) r.box(x0 - 0.1f, 8.6f, -13 + i * 2.8f, x1 + 0.1f, 9.4f, -12.2f + i * 2.8f);
        }
        // hull + glacis + rear deck
        r.sprite("paint_olive").tint(rust).box(-1, 6, -12, 17, 14, 26);
        r.box(-1, 14, 20, 17, 16, 26).box(-1, 14, -12, 17, 15.5f, -3);
        r.push().rotate(0, 38, 8, 12, 26);                // sloped front plate
        r.box(-1, 12, 26, 17, 13.6f, 34.5f);
        r.pop();
        r.sprite("steel_bare").tint(rust2).box(-1.4f, 14, -4, 17.4f, 14.6f, 20);
        // turret, traversed a bit, with a gun that has been bent
        r.push().rotate(1, 24, 8, 0, 5);
        r.sprite("paint_olive").tint(rust).cylinder(1, 8, 17, 5, 7.6f, 6, 12);
        r.box(2, 14.5f, -5, 14, 20, 0);
        r.sprite("cast_iron").tint(rust2).cylinder(1, 8, 20.2f, 5, 6.4f, 1.3f, 12);
        r.sprite("steel_bare").tint(rust2).cylinder(1, 11.2f, 21.5f, 4, 2.4f, 1.6f, 8);
        r.sprite("steel_bare").tint(rust).push().rotate(0, be.hit ? -14 : -4, 8, 17.5f, 10).cylinder(2, 8, 17.5f, 25, 1.3f, 30, 8).cylinder(2, 8, 17.5f, 38.5f, 1.8f, 3, 8).pop();
        r.sprite("cast_iron").tint(rust2).box(6, 15.5f, 10, 10, 19.5f, 14);
        r.pop();
        burn(be, r, pt);
    }

    private static void burn(RangeTargetBlockEntity be, RenderCtx r, float pt) {
        if (be.hit) {
            r.noTint().sprite("carbon").box(0, 14.7f, 2, 5, 15f, 8).box(11, 14.7f, -9, 15, 15f, -4);
            float f = 0.7f + 0.3f * Mth.sin((be.clientTicks + pt) * 0.7f);
            r.sprite("flame").glow(be.sinceHit < 900).tint(0xFFFF8030).cone(1, 8, 21, -2, 4f * f, 0.4f, 10f * f, 8);
            r.noTint().glow(false);
        }
        r.noTint();
    }

    // ---------------------------------------------------------------- radar reflector on a tripod
    static void radar(RangeTargetBlockEntity be, RenderCtx r, float pt) {
        float t = (be.clientTicks + pt);
        float tilt = be.hit ? Math.min(1f, (be.sinceHit + pt) / 20f) * 24f : 0f;
        Mesh m = MeshDraw.pick("props");
        boolean far = MeshDraw.far(r, 36);
        if (m != null) {
            MeshDraw.part(r, m, far, "rr_c");
            r.push().rotate(2, tilt, 8, 2, 8);
            MeshDraw.part(r, m, far, "rr");
            r.push().rotate(1, be.hit ? 0 : t * 4f, 8, 0, 8);
            MeshDraw.part(r, m, far, "rr_top");
            r.pop();
        } else {
        r.sprite("concrete").box(2, 0, 2, 14, 2, 14);
        r.push().rotate(2, tilt, 8, 2, 8);
        r.sprite("paint_dark");
        for (int i = 0; i < 3; i++) {
            r.push().rotate(1, i * 120 + 20, 8, 0, 8);
            r.push().rotate(0, 24, 8, 2, 8).box(7.3f, 2, 8f, 8.7f, 20, 9.4f).pop();
            r.pop();
        }
        r.sprite("steel_bare").cylinder(1, 8, 20, 8, 1.1f, 36, 8);
        r.sprite("paint_red").tint(0xFFD03030).cylinder(1, 8, 36, 8, 1.3f, 2, 8);
        r.noTint().push().rotate(1, be.hit ? 0 : t * 4f, 8, 0, 8);
        // corner reflector: three orthogonal plates, tilted so the cube corner faces up-front
        r.push().rotate(0, 35, 8, 40, 8).rotate(1, 45, 8, 40, 8);
        r.sprite("chrome").box(-2, 40, -2, 18, 40.6f, 18).box(-2, 40, -2, -1.4f, 60, 18).box(-2, 40, -2, 18, 60, -1.4f);
        r.sprite("steel_bare").box(-2, 59.6f, -2, 18, 60.2f, -1.4f).box(-2, 59.6f, -2, -1.4f, 60.2f, 18);
        r.pop().pop();
        r.sprite("paint_dark").box(7, 18, 7, 9, 22, 9);
        }
        r.pop();
        if (be.hit) {
            r.sprite("flame").glow(true).tint(0xFFFFE070).cone(1, 8, 22, 8, 0.2f, 1.4f, 4f, 6);
            r.noTint().glow(false);
        }
        r.noTint();
    }

    // ---------------------------------------------------------------- range console
    static void console(RangeConsoleBlockEntity be, RenderCtx r, float pt) {
        // concrete pad + bolted anchor plates
        r.sprite("concrete").box(0, 0, 1, 16, 1.4f, 15);
        r.sprite("cast_iron").box(1.0f, 1.4f, 2.0f, 3.2f, 1.9f, 4.2f).box(12.8f, 1.4f, 2.0f, 15.0f, 1.9f, 4.2f)
                .box(1.0f, 1.4f, 11.8f, 3.2f, 1.9f, 14.0f).box(12.8f, 1.4f, 11.8f, 15.0f, 1.9f, 14.0f);
        // welded tubular steel frame: four corner posts + cross rails
        r.sprite("steel_bare").tint(0xFF6B7278)
                .box(1.5f, 1.9f, 2.5f, 2.6f, 12.2f, 3.6f).box(13.4f, 1.9f, 2.5f, 14.5f, 12.2f, 3.6f)
                .box(1.5f, 1.9f, 12.4f, 2.6f, 12.2f, 13.5f).box(13.4f, 1.9f, 12.4f, 14.5f, 12.2f, 13.5f)
                .box(2.6f, 2.4f, 2.6f, 13.4f, 3.2f, 3.5f).box(2.6f, 2.4f, 12.5f, 13.4f, 3.2f, 13.4f)
                .box(1.6f, 2.4f, 3.6f, 2.5f, 3.2f, 12.4f).box(13.5f, 2.4f, 3.6f, 14.4f, 3.2f, 12.4f);
        // recessed electronics cabinet inside the welded frame + vent louvers + cable conduit
        r.noTint().sprite("paint_olive").box(2.4f, 3.2f, 3.4f, 13.6f, 11.8f, 12.6f);
        r.sprite("paint_dark").box(3.2f, 4.0f, 12.4f, 12.8f, 10.6f, 12.85f);
        r.sprite("vent_grille").box(3.6f, 4.4f, 12.8f, 12.4f, 7.6f, 13.0f, 8)
                .box(2.2f, 4.6f, 5.0f, 2.5f, 10.0f, 11.0f, 16)
                .box(13.5f, 4.6f, 5.0f, 13.8f, 10.0f, 11.0f, 32);
        r.sprite("chrome").box(11.4f, 8.4f, 12.85f, 12.2f, 9.8f, 13.2f);   // cabinet latch handle
        r.sprite("rubber_black").cylinder(1, 14.2f, 6.0f, 6.2f, 0.45f, 9.2f, 6);
        // sloped console desk top + lip
        r.sprite("paint_olive").box(1.2f, 11.8f, 2.2f, 14.8f, 13.2f, 14.2f);
        r.sprite("paint_dark").box(1.2f, 13.2f, 13.6f, 14.8f, 13.7f, 14.3f);   // wrist rest / front bumper
        // hooded angled dual-monitor shroud (main status + telemetry screen)
        r.push().rotate(0, -55, 8, 13.2f, 8.8f);
        r.sprite("paint_dark").box(2.0f, 13.2f, 8.2f, 14.0f, 14.2f, 17.8f);
        // sun hood rim around the screens
        r.sprite("paint_olive").box(1.8f, 14.2f, 8.2f, 14.2f, 15.2f, 8.7f)
                .box(1.8f, 14.2f, 8.2f, 2.3f, 15.0f, 17.8f).box(13.7f, 14.2f, 8.2f, 14.2f, 15.0f, 17.8f)
                .box(1.8f, 14.2f, 17.3f, 14.2f, 15.4f, 17.8f);
        int col = switch (be.status) { case 1 -> 0xFFFFB030; case 2 -> 0xFF50FF80; case 3 -> 0xFFFF4848; default -> 0xFF50B0FF; };
        r.sprite("control_screen").tint(col).glow(true).box(2.8f, 14.2f, 9.2f, 9.8f, 14.38f, 16.6f);
        r.sprite("control_screen").tint(be.status == 3 ? 0xFFFF7050 : 0xFF68E8C8).glow(true).box(10.3f, 14.2f, 9.2f, 13.2f, 14.38f, 13.4f);
        r.noTint().glow(false);
        // miniature rotary dials below secondary screen
        r.sprite("steel_bare").cylinder(1, 11.0f, 14.45f, 15.2f, 0.55f, 0.5f, 8).cylinder(1, 12.6f, 14.45f, 15.2f, 0.55f, 0.5f, 8);
        r.pop();
        // tactile key cluster, mini joystick, guarded red button, and tier status lamps
        r.sprite("paint_dark").box(2.2f, 13.2f, 9.8f, 13.8f, 13.6f, 13.5f);
        r.sprite("control_panel").box(2.6f, 13.55f, 10.2f, 8.6f, 13.85f, 13.1f);
        r.sprite("paint_light");
        for (int row = 0; row < 2; row++) for (int k = 0; k < 4; k++) {
            r.box(3.0f + k * 1.35f, 13.85f, 10.6f + row * 1.2f, 4.0f + k * 1.35f, 14.12f, 11.4f + row * 1.2f);
        }
        // mini target-slew joystick
        r.sprite("rubber_black").cylinder(1, 9.6f, 13.8f, 12.0f, 0.55f, 0.5f, 8);
        r.sprite("steel_bare").cylinder(1, 9.6f, 14.5f, 12.0f, 0.22f, 1.3f, 6);
        r.sprite("paint_dark").cylinder(1, 9.6f, 15.2f, 12.0f, 0.42f, 0.6f, 8);
        // guarded red arm/fire switch
        r.sprite("paint_yellow").box(10.9f, 13.6f, 10.6f, 13.2f, 14.0f, 13.0f);
        r.sprite("red_button").glow(be.status == 1).box(11.3f, 14.0f, 11.0f, 12.8f, 14.6f, 12.6f).glow(false);
        for (int i = 0; i < 3; i++) {
            boolean on = be.tier > i;
            r.sprite(on ? "paint_green" : "paint_dark").glow(on).box(3.0f + i * 2.0f, 13.25f, 8.8f, 4.4f + i * 2.0f, 13.7f, 9.6f).glow(false);
        }
        // braced radio mast + dish + blinking beacon
        r.sprite("steel_bare").cylinder(1, 3.0f, 19.6f, 4.0f, 0.48f, 12.8f, 8);
        r.sprite("paint_dark").box(2.2f, 13.2f, 3.2f, 3.8f, 14.8f, 4.8f);
        r.sprite("chrome").push().rotate(1, (be.clientTicks + pt) * 2.2f, 3, 0, 4).cone(2, 3, 24.8f, 4, 0.5f, 3.2f, 2.2f, 10).pop();
        r.sprite("paint_red").glow(be.clientTicks % 40 < 12).cylinder(1, 3.0f, 26.5f, 4.0f, 0.45f, 1.0f, 8).glow(false);
        r.noTint();
    }

    // ---------------------------------------------------------------- engine test stand
    static void stand(EngineStandBlockEntity be, RenderCtx r, float pt) {
        float str = be.strength(), t = (be.clientTicks + pt) / 20f;
        boolean firing = be.phase == EngineStandBlockEntity.BURN && str > 0.02f;
        // slab, blast wall behind, flame trench in front
        r.sprite("concrete").box(-22, 0, -14, 38, 2, 90, 0b111110);
        r.sprite("warning_stripes").box(-22, 2, -14, 38, 2.1f, -12, 2).box(-22, 2, 88, 38, 2.1f, 90, 2);
        r.sprite("concrete").box(-18, 2, -14, 34, 34, -6);
        r.sprite("paint_dark").box(-18, 30, -14.4f, 34, 34.6f, -5.6f);
        r.sprite("carbon").box(1, 2.1f, 34, 15, 2.5f, 88, 2);
        r.sprite("cast_iron").push().rotate(0, 28, 8, 2.5f, 72).box(0, 2.5f, 72, 16, 4f, 94).pop();
        // engine mount frame: two portals + thrust beam
        r.sprite("paint_yellow");
        for (float fz : new float[]{0f, 14f}) {
            r.box(-9, 2, fz, -6, 34, fz + 3).box(22, 2, fz, 25, 34, fz + 3).box(-9, 31, fz, 25, 34, fz + 3);
        }
        r.sprite("steel_bare").box(-6, 2, 1, -5, 31, 2).box(24, 2, 1, 25, 31, 2);
        r.sprite("paint_dark").box(-9, 15, 0, 25, 17.5f, 17);                         // thrust table
        r.sprite("steel_bare").box(2, 17.5f, 5, 14, 19.5f, 12);                       // load cell
        r.sprite("paint_red").box(5, 19.5f, 6, 11, 21, 11);
        // the engine (hidden after a failure)
        if (be.hasEngine() && !be.exploded) {
            float sh = firing ? str * 0.5f : 0f;
            r.push().translate(Mth.sin(t * 90) * sh * 0.5f, Mth.cos(t * 80) * sh * 0.5f, 0);
            float ay = 27;
            r.sprite("cast_iron").cylinder(2, 8, ay, 4, 6.5f, 10, 14);                // turbopump
            r.sprite("copper_coil").cylinder(2, 8, ay + 7, 2, 2f, 6, 8).cylinder(2, 14.5f, ay + 2, 3, 1.6f, 5, 8);
            r.sprite("paint_dark").cylinder(2, 8, ay, 12.5f, 4.4f, 5, 14);            // combustion chamber
            r.sprite("steel_bare").cylinder(2, 8, ay, 16.5f, 5f, 1.2f, 14);
            r.sprite("chrome").cone(2, 8, ay, 24, 4.6f, 8.6f, 16, 16);                // bell
            r.sprite("carbon").cone(2, 8, ay, 24, 4.0f, 8.0f, 16.3f, 16);
            r.sprite("steel_bare").box(2, ay - 9, 1, 14, ay - 6.2f, 14);
            r.pop();
            if (firing) plume(r, 8, ay, 32f, str, t);
        } else if (be.exploded) {
            r.sprite("carbon").box(0, 19.5f, 3, 16, 21, 14).box(3, 21, 6, 9, 23, 10);
        }
        // propellant tanks + plumbing
        r.sprite("paint_white").cylinder(1, 30, 20, 30, 5.4f, 36, 14).cone(1, 30, 39.5f, 30, 5.4f, 1.5f, 3.5f, 14);
        r.sprite("paint_yellow").cylinder(1, -16, 15, 30, 4.6f, 26, 14).cone(1, -16, 29, 30, 4.6f, 1.5f, 3f, 14);
        r.sprite("steel_bare").box(-16, 3, 29.6f, 8, 4, 30.4f).box(8, 3, 29.6f, 8.8f, 24, 30.4f).box(8, 23.2f, 10, 8.8f, 24, 30.4f);
        r.sprite("steel_bare").box(30, 2, 20, 31, 3, 25).box(8, 3, 24, 31, 4, 25);
        // control bunker with windows (left) and cameras
        r.sprite("concrete").box(-22, 2, 34, -8, 20, 56);
        r.sprite("glass").box(-8.3f, 11, 38, -8, 17, 52);
        r.sprite("paint_dark").box(-8.5f, 10, 37.5f, -7.6f, 18, 38).box(-8.5f, 10, 52, -7.6f, 18, 52.5f);
        r.sprite("control_screen").glow(true).box(-8.1f, 12, 42, -7.9f, 15, 47).glow(false);
        r.sprite("steel_bare").box(-14, 20, 44, -13, 28, 45).sprite("paint_dark").box(-15, 28, 42, -12, 31, 48);
        // thrust readout board on the wall
        r.sprite("paint_dark").box(24, 38, -4.2f, 34, 46, -3.8f);
        float f = Mth.clamp(be.thrust / 190f, 0, 1);
        r.sprite("paint_green").glow(true).box(25, 40, -3.7f, 25 + 8 * f, 44, -3.5f).glow(false);
        r.noTint();
    }

    static void plume(RenderCtx r, float cx, float cy, float cz0, float s, float t) {
        float fl = 1f + 0.12f * Mth.sin(t * 70) + 0.07f * Mth.sin(t * 111 + 1);
        float len = (22f + 62f * s) * fl;
        r.sprite("flame").glow(true).tint(0xFFFF6A10).cone(2, cx, cy, cz0 + len / 2, 8.4f * (0.6f + 0.4f * s), 2.2f, len, 14);
        r.tint(0xFFFFC040).cone(2, cx, cy, cz0 + len * 0.4f, 7.2f * (0.6f + 0.4f * s), 1.6f, len * 0.8f, 14);
        r.tint(0xFFFFF4C8).cone(2, cx, cy, cz0 + len * 0.28f, 5.4f * (0.6f + 0.4f * s), 1f, len * 0.56f, 12);
        // shock diamonds
        r.tint(0xFFFFFFFF);
        for (int i = 0; i < 4; i++) { float dz = cz0 + 8 + i * len * 0.16f; float w = 3.2f * (1 - i * 0.18f); r.cone(2, cx, cy, dz, w * 0.4f, w, 3, 8).cone(2, cx, cy, dz + 3, w, w * 0.3f, 3.5f, 8); }
        r.noTint().glow(false);
    }
}
