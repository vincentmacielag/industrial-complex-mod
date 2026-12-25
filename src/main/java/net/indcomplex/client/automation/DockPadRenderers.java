/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.automation;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.automation.ChargingDockBlock;
import net.indcomplex.automation.DockBE;
import net.indcomplex.automation.DronePadBE;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

public final class DockPadRenderers {
    private DockPadRenderers() {}

    public static class Dock implements BlockEntityRenderer<DockBE> {
        public Dock(BlockEntityRendererProvider.Context c) {}
        @Override public void render(DockBE be, float pt, PoseStack pose, MultiBufferSource bufs, int light, int ov) {
            RenderCtx r = Gfx.begin(pose, bufs, light, be.getBlockState().getValue(ChargingDockBlock.FACING));
            boolean on = be.getBlockState().getValue(ChargingDockBlock.CHARGING);
            long gt = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
            if (RobotMeshes.dock(r, 0.5f + 0.5f * (float) Math.sin((gt + pt) * 0.3), on)) { pose.popPose(); return; }
            // floor plate
            r.sprite("paint_dark").box(1, 0, 1, 15, 2, 15);
            r.sprite("warning_stripes").box(1, 0, 14.2f, 15, 2.05f, 15).box(1, 0, 1, 15, 2.05f, 1.8f);
            // charging contacts (copper) on the plate
            r.sprite("copper_coil").box(4, 2, 7, 6.5f, 2.35f, 12).box(9.5f, 2, 7, 12, 2.35f, 12);
            r.sprite("steel_bare").box(6.5f, 2, 9, 9.5f, 2.2f, 10);
            // back post with display
            r.sprite("paint_blue").box(3, 2, 1.5f, 13, 17, 4.5f);
            r.sprite("paint_dark").box(3.6f, 14, 4.5f, 12.4f, 16.4f, 4.7f);
            r.sprite("control_screen").glow(true).box(4.2f, 9, 4.5f, 11.8f, 13.6f, 4.8f).glow(false);
            // status bar
            float pulse = 0.5f + 0.5f * (float) Math.sin((gt + pt) * 0.3);
            int col = on ? ((int) (120 + 135 * pulse) << 8 | 0xFF000000 | 0x3040) : 0xFF1A3A1A;
            r.sprite("paint_green").tint(on ? 0xFF55FF88 : 0xFF227733).glow(true).box(4.4f, 6.5f, 4.5f, 11.6f, 7.8f, 4.9f);
            if (on) r.tint(0xFFFFFFFF).glow(true).box(4.4f, 6.5f, 4.5f, 4.4f + 7.2f * Math.min(1, 0.3f + pulse * 0.7f), 7.8f, 4.95f);
            r.noTint().glow(false);
            r.sprite("chrome").box(5, 3, 4.5f, 11, 5.5f, 5f);
            // beacon
            r.sprite("paint_yellow").tint(on ? 0xFF66AAFF : 0xFF665522).glow(on).box(7, 17, 2.4f, 9, 18.6f, 3.6f);
            r.noTint().glow(false);
            pose.popPose();
        }
    }

    public static class Pad implements BlockEntityRenderer<DronePadBE> {
        public Pad(BlockEntityRendererProvider.Context c) {}
        @Override public void render(DronePadBE be, float pt, PoseStack pose, MultiBufferSource bufs, int light, int ov) {
            pose.pushPose();
            RenderCtx r = new RenderCtx(pose, bufs, light);
            long gt = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
            if (RobotMeshes.pad(r, be.drones, be.inbound > 0, be.inbound <= 0 || (gt / 10) % 2 == 0)) { pose.popPose(); return; }
            r.sprite("concrete").box(0, 0, 0, 16, 2.4f, 16);
            r.sprite("paint_dark").box(1.2f, 2.4f, 1.2f, 14.8f, 2.7f, 14.8f);
            // yellow ring + H
            r.sprite("paint_yellow");
            r.box(2, 2.7f, 2, 14, 2.85f, 3).box(2, 2.7f, 13, 14, 2.85f, 14).box(2, 2.7f, 3, 3, 2.85f, 13).box(13, 2.7f, 3, 14, 2.85f, 13);
            r.box(5, 2.7f, 5, 6.4f, 2.95f, 11).box(9.6f, 2.7f, 5, 11, 2.95f, 11).box(6.4f, 2.7f, 7.4f, 9.6f, 2.95f, 8.6f);
            // solar skin + control box
            r.sprite("solar_blue").box(0.2f, 2.4f, 0.2f, 1.2f, 2.65f, 15.8f).box(14.8f, 2.4f, 0.2f, 15.8f, 2.65f, 15.8f);
            r.sprite("paint_dark").box(-0.0f, 2.4f, 6.5f, 0.1f, 2.5f, 9.5f);
            // corner lamps
            boolean blink = ((gt / 10) % 2) == 0;
            boolean busy = be.inbound > 0;
            for (float[] c : new float[][]{{0.8f, 0.8f}, {14.2f, 0.8f}, {0.8f, 14.2f}, {14.2f, 14.2f}}) {
                boolean on = busy ? blink : true;
                r.sprite("red_button").tint(busy ? 0xFFFFAA33 : 0xFF33DD66).glow(on).box(c[0], 2.4f, c[1], c[0] + 1, 3.4f, c[1] + 1);
            }
            // docked spare drones: small parked quad-rotors on the pad corners
            for (int i = 0; i < Math.min(3, be.drones); i++) {
                float px = 3.2f + i * 4f;
                r.sprite("paint_white").box(px, 3.1f, 11.6f, px + 3, 4.4f, 14.4f);
                r.sprite("paint_dark").box(px - 0.6f, 4.4f, 11.2f, px + 3.6f, 4.6f, 11.6f).box(px - 0.6f, 4.4f, 14.4f, px + 3.6f, 4.6f, 14.8f);
                r.sprite("paint_blue").box(px + 0.8f, 4.4f, 12.4f, px + 2.2f, 4.9f, 13.6f);
            }
            r.noTint().glow(false);
            pose.popPose();
        }
    }
}
