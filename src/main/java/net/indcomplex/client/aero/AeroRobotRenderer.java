/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.aero;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.aero.AeroRobotBE;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;

/** Draws the welding / aircraft assembly robot arm on top of its base block; it swings and glows while the machine it serves is working. */
public class AeroRobotRenderer implements BlockEntityRenderer<AeroRobotBE> {
    public AeroRobotRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(AeroRobotBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        RenderCtx r = new RenderCtx(ps, buf, light);
        boolean weld = be.welding(), on = be.active;
        float t = (be.clientTicks + pt) / 20f;
        float a = on ? Mth.sin(t * 2.1f) * 55 : 0, b = on ? 40 + Mth.sin(t * 3.3f) * 30 : 55;
        Mesh m = MeshDraw.pick("props");
        if (m != null) {
            boolean far = MeshDraw.far(r, 26);
            int paint = weld ? 0xFFF2B21E : 0xFFFFFFFF;
            MeshDraw.part(r, m, far, "rob_base");
            r.push().rotate(1, a, 8, 3, 8);
            MeshDraw.part(r, m, far, "rob_turn", paint, false);
            MeshDraw.part(r, m, far, "rob_turn_d");
            r.push().rotate(2, b, 8, 21, 8);
            MeshDraw.part(r, m, far, "rob_fore", paint, false);
            MeshDraw.part(r, m, far, "rob_fore_d");
            MeshDraw.part(r, m, far, weld ? "rob_weld" : "rob_rivet");
            if (on) r.sprite(weld ? "flame" : "glass").glow(true).tint(weld ? 0xFFB0D8FF : 0xFFFFE080).box(7.5f, 35.2f, 7.5f, 8.5f, 36.6f, 8.5f).glow(false).noTint();
            r.pop().pop();
            return;
        }
        r.sprite("paint_dark").noTint().box(2, 0, 2, 14, 3, 14);
        r.sprite(weld ? "paint_yellow" : "paint_white").noTint().cylinder(1, 8, 6, 8, 4, 6, 10);
        r.push().rotate(1, a, 8, 3, 8);
        r.sprite(weld ? "paint_yellow" : "paint_white").noTint().box(6, 9, 6, 10, 21, 10);
        r.push().rotate(2, b, 8, 21, 8);
        r.sprite("paint_dark").noTint().box(6.5f, 21, 6.5f, 9.5f, 31, 9.5f);
        r.sprite("chrome").noTint().box(7.4f, 31, 7.4f, 8.6f, 35, 8.6f);
        if (on) r.sprite(weld ? "flame" : "glass").glow(true).tint(weld ? 0xFFB0D8FF : 0xFFFFE080).box(7.2f, 35, 7.2f, 8.8f, 37, 8.8f).glow(false).noTint();
        r.pop().pop();
        r.sprite("control_panel").noTint().box(11, 3, 3, 14, 9, 4);
    }

    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(AeroRobotBE be) {
        return new net.minecraft.world.phys.AABB(be.getBlockPos()).expandTowards(0, 2.5, 0).inflate(1);
    }
}
