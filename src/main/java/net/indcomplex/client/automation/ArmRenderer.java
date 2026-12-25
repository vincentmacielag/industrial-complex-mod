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
import net.indcomplex.automation.RobotArmBE;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** 6-axis-looking arm: turntable, shoulder, elbow, wrist roll/pitch, gripper. Two-link IK follows pick -> swing -> place keyframes. */
public class ArmRenderer implements BlockEntityRenderer<RobotArmBE> {
    private static final float L = 30f, SH_Y = 19f;
    private static final float[] KT = {0, 8, 16, 24, 36, 46, 54, 64};

    public ArmRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(RobotArmBE be, float pt, PoseStack pose, MultiBufferSource bufs, int light, int overlay) {
        pose.pushPose();
        RenderCtx r = new RenderCtx(pose, bufs, light);
        BlockPos o = be.getBlockPos();
        float time = be.t < 0 ? -1 : Math.min(RobotArmBE.CYCLE, be.t + pt);
        long gt = be.getLevel() == null ? 0 : be.getLevel().getGameTime();

        // wrist targets (px, block-local, world axes)
        float[] home = {8, 41, 13 + (float) Math.sin((gt + pt) * 0.05) * 0.6f};
        float[][] key = new float[8][];
        float[] s = top(be.src, o, 0), sh = top(be.src, o, 15), t = top(be.tgt, o, 0), th = top(be.tgt, o, 15);
        key[0] = home; key[1] = sh; key[2] = s; key[3] = sh; key[4] = th; key[5] = t; key[6] = th; key[7] = home;
        if (be.src == null || be.tgt == null) { key[1] = key[2] = key[3] = key[4] = key[5] = key[6] = home; }

        float[] w;
        if (time < 0) w = home;
        else {
            int i = 0;
            while (i < 6 && time > KT[i + 1]) i++;
            float u = Gfx.smooth(time, KT[i], KT[i + 1]);
            w = new float[]{key[i][0] + (key[i + 1][0] - key[i][0]) * u, key[i][1] + (key[i + 1][1] - key[i][1]) * u, key[i][2] + (key[i + 1][2] - key[i][2]) * u};
        }
        float open = time < 0 ? (be.held.isEmpty() ? 0.35f : 0f)
                : Math.max(0f, Math.min(1f, 1f - Gfx.smooth(time, 13, 18) + Gfx.smooth(time, 45, 50)));
        if (time >= 0 && time > 56) open = Math.max(0, 1 - Gfx.smooth(time, 56, 64)) * 0.6f;

        // IK
        float dx = w[0] - 8, dz = w[2] - 8, dy = w[1] - SH_Y;
        float hr = (float) Math.sqrt(dx * dx + dz * dz);
        float yaw = hr < 0.5f ? 0 : (float) Math.toDegrees(Math.atan2(dx, dz));
        float d = Math.max(10f, Math.min(2 * L - 0.6f, (float) Math.sqrt(hr * hr + dy * dy)));
        double base = Math.atan2(dy, Math.max(hr, 0.01f)), a = Math.acos(d / (2 * L));
        float th1 = (float) Math.toDegrees(base + a), th2 = (float) Math.toDegrees(base - a);

        if (RobotMeshes.arm(r, yaw, th1, th2, open, be)) { pose.popPose(); return; }
        // ---- base: floor plate, pedestal
        r.sprite("paint_dark").box(1, 0, 1, 15, 3, 15);
        r.sprite("cast_iron").box(2, 3, 2, 14, 5, 14);
        r.sprite("steel_bare");
        for (float[] b : new float[][]{{2.2f, 2.2f}, {12.4f, 2.2f}, {2.2f, 12.4f}, {12.4f, 12.4f}}) r.box(b[0], 3, b[1], b[0] + 1.4f, 3.9f, b[1] + 1.4f);
        r.sprite("paint_yellow").cylinder(1, 8, 8, 8, 5.6f, 8, 14);          // pedestal drum, y 4..12
        r.sprite("warning_stripes").cylinder(1, 8, 4.6f, 8, 5.8f, 1.2f, 14);
        r.sprite("paint_dark").cylinder(1, 8, 12.5f, 8, 6f, 1.0f, 14);

        // ---- turntable + arm
        r.push().translate(8, 13, 8);
        r.rotate(1, yaw, 0, 0, 0);
        r.sprite("paint_yellow").box(-4.5f, 0, -4.5f, 4.5f, 6, 4.5f);       // turret
        r.sprite("paint_dark").box(-5.2f, 2.2f, -1.8f, -4.4f, 4.4f, 1.8f).box(4.4f, 2.2f, -1.8f, 5.2f, 4.4f, 1.8f);
        r.sprite("red_button").glow(true).box(-1, 4.8f, 4.4f, 1, 5.6f, 4.9f).glow(false);
        // shoulder joint at (0, SH_Y-13, 0)
        r.translate(0, SH_Y - 13, 0);
        r.sprite("cast_iron").cylinder(0, 0, 0, 0, 3.8f, 10f, 12);
        r.sprite("chrome").cylinder(0, 0, 0, 0, 1.8f, 11.2f, 10);
        r.push();
        r.rotate(0, -th1, 0, 0, 0);
        link(r, L, 5.2f, 4.2f);
        r.translate(0, 0, L);
        // elbow
        r.sprite("cast_iron").cylinder(0, 0, 0, 0, 3.4f, 8.4f, 12);
        r.sprite("chrome").cylinder(0, 0, 0, 0, 1.6f, 9.4f, 10);
        r.rotate(0, -(th2 - th1), 0, 0, 0);
        link(r, L - 4, 4.2f, 3.4f);
        r.translate(0, 0, L - 4);
        // wrist 1 (pitch to vertical)
        r.sprite("cast_iron").cylinder(0, 0, 0, 0, 2.7f, 6.4f, 10);
        r.rotate(0, 90 + th2, 0, 0, 0);
        // wrist 2 roll + flange
        r.sprite("paint_yellow").box(-2.2f, -2.2f, 0, 2.2f, 2.2f, 4);
        r.sprite("chrome").cylinder(2, 0, 0, 4.4f, 2.5f, 1.2f, 10);
        // gripper (palm, two fingers)
        r.sprite("paint_dark").box(-3.2f, -1.6f, 5, 3.2f, 1.6f, 6.8f);
        float fing = 1.0f + open * 1.7f;
        r.sprite("steel_bare");
        r.box(-fing - 1.0f, -1.2f, 6.8f, -fing, 1.2f, 11.4f).box(fing, -1.2f, 6.8f, fing + 1.0f, 1.2f, 11.4f);
        r.sprite("rubber_black").box(-fing - 0.2f, -1.0f, 9.8f, -fing, 1.0f, 11.4f).box(fing, -1.0f, 9.8f, fing + 0.2f, 1.0f, 11.4f);
        // held item at the grip point
        if (!be.held.isEmpty()) {
            r.push().translate(0, 0, 10.2f);
            r.pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
            Gfx.item(r, be.held, be.getLevel(), 0, 0, 0, 0.62f, 0, false);
            r.pop();
        }
        r.pop();
        r.pop();
        pose.popPose();
    }

    private static void link(RenderCtx r, float len, float w, float w2) {
        r.sprite("paint_yellow").box(-w / 2, -w / 2, 0, w / 2, w / 2, len);
        r.sprite("paint_dark").box(-w / 2 - 0.35f, -1.2f, 3, -w / 2, 1.2f, len - 3).box(w / 2, -1.2f, 3, w / 2 + 0.35f, 1.2f, len - 3);
        r.sprite("steel_bare").box(-w2 / 2, w / 2, 2, w2 / 2, w / 2 + 0.5f, len - 2);
        // cable harness
        r.sprite("rubber_black").box(w / 2 - 1.2f, -w / 2 - 0.6f, 2, w / 2 - 0.3f, -w / 2, len - 1);
    }

    /** Wrist target for gripper tip above the container at `p`: tip height = top + dyOff + 2, wrist 9 above. */
    private static float[] top(BlockPos p, BlockPos o, float lift) {
        if (p == null) return new float[]{8, 41, 13};
        float x = (p.getX() - o.getX()) * 16 + 8, z = (p.getZ() - o.getZ()) * 16 + 8, y = (p.getY() - o.getY()) * 16 + 15;
        return new float[]{x, y + 11 + lift, z};
    }

    @Override public AABB getRenderBoundingBox(RobotArmBE be) { return new AABB(be.getBlockPos()).inflate(5, 4, 5); }
}
