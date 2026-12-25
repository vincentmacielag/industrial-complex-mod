/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.CraneRig;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Gantry crane trolley + spreader working the container ship: ship -> quay, then quay -> ship. Seaward = +z locally. */
public class CraneRigRenderer extends EntityRenderer<CraneRig> {
    public CraneRigRenderer(EntityRendererProvider.Context c) { super(c); }
    @Override public ResourceLocation getTextureLocation(CraneRig e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
    @Override public boolean shouldRender(CraneRig e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return net.indcomplex.client.Cull.visible(e, f, x, y, z, 48, 400); }

    private static float sm(float a, float b, float x) { float t = Mth.clamp((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); }

    @Override
    public void render(CraneRig e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        float tt = (e.tickCount + pt);
        int cycle = (int) (tt / CraneRig.CYCLE);
        float f = (tt % CraneRig.CYCLE) / CraneRig.CYCLE;
        // keyframes: u (blocks seaward of the crane origin), drop (blocks below boom), cargo?
        float[][] k = {{0f, 16, 6f}, {0.10f, 16, 6f}, {0.20f, 16, 17f}, {0.25f, 16, 17f}, {0.35f, 16, 8f}, {0.55f, 3, 8f},
                {0.65f, 3, 19f}, {0.70f, 3, 19f}, {0.80f, 3, 8f}, {1.0f, 16, 6f}};
        float u = 16, drop = 6f;
        for (int i = 0; i < k.length - 1; i++) if (f >= k[i][0] && f <= k[i + 1][0]) {
            float s = sm(k[i][0], k[i + 1][0], f);
            u = Mth.lerp(s, k[i][1], k[i + 1][1]); drop = Mth.lerp(s, k[i][2], k[i + 1][2]); break;
        }
        boolean cargo = f >= 0.25f && f < 0.70f;
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        RenderCtx r = new RenderCtx(ps, buf, light);
        final float S = 2.6f; ps.scale(S, S, S);
        float z = u * 16f / S;
        r.noTint().sprite("paint_dark").box(-9, -10, z - 12, 9, -3, z + 12);
        r.sprite("paint_yellow").box(-10, -4, z - 13, 10, -1.5f, z + 13).box(-11, -10, z - 13, -9, -3, z + 13).box(9, -10, z - 13, 11, -3, z + 13);
        r.sprite("control_screen").glow(true).box(-3, -9, z + 12.1f, 3, -6, z + 12.3f, 8).glow(false);
        float sy = -drop * 16f / S;
        // cables
        r.sprite("steel_bare");
        for (float cx : new float[]{-6, 6}) for (float cz : new float[]{-12, 12}) r.box(cx - 0.3f, sy, z + cz * 0.5f - 0.3f, cx + 0.3f, -10, z + cz * 0.5f + 0.3f);
        // head block on the cables, trolley wheels and a caged cab under the trolley
        r.sprite("paint_dark").box(-7, sy + 0.4f, z - 7, 7, sy + 3.2f, z + 7);
        r.sprite("paint_yellow").box(-7.6f, sy + 1f, z - 7.6f, 7.6f, sy + 2f, z + 7.6f, 0b111100);
        r.sprite("rubber_black");
        for (int q = -1; q <= 1; q += 2) for (int w = -1; w <= 1; w += 2) r.box(q * 9.6f - 1, -1.5f, z + w * 10 - 1.4f, q * 9.6f + 1, 0.6f, z + w * 10 + 1.4f);
        r.sprite("glass").tint(0xFF6A8EA8).box(-3.4f, -9.4f, z + 12f, 3.4f, -5.4f, z + 12.6f).noTint();
        // spreader frame
        r.sprite("paint_yellow").box(-9, sy - 1.6f, z - 20, 9, sy, z + 20);
        r.sprite("paint_dark").box(-9.5f, sy - 4f, z - 20.5f, -8, sy - 1.6f, z - 17).box(8, sy - 4f, z - 20.5f, 9.5f, sy - 1.6f, z - 17)
                .box(-9.5f, sy - 4f, z + 17, -8, sy - 1.6f, z + 20.5f).box(8, sy - 4f, z + 17, 9.5f, sy - 1.6f, z + 20.5f);
        if (cargo) {
            int c = (cycle * 3 + 1) % ContainerShipModel.SPR.length;
            var mesh = net.indcomplex.client.mesh.MeshDraw.pick("ship_box");
            if (mesh != null) {
                r.push().translate(0, sy - 15.6f, z);
                net.indcomplex.client.mesh.MeshDraw.part(r, mesh, net.indcomplex.client.mesh.MeshDraw.far(r, 60), "box", ContainerShipModel.BOX[c], false);
                r.pop();
            } else {
            r.sprite(ContainerShipModel.SPR[c]).tint(ContainerShipModel.TINT[c]).box(-9, sy - 15.6f, z - 19, 9, sy - 2f, z + 19);
            r.sprite("vent_grille").noTint().box(-8, sy - 14.5f, z + 19, 8, sy - 3f, z + 19.15f, 8);
            }
        }
        ps.popPose();
        super.render(e, yaw, pt, ps, buf, light);
    }
}
