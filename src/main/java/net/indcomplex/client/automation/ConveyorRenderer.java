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
import net.indcomplex.automation.ConveyorBE;
import net.indcomplex.automation.ConveyorBlock;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public class ConveyorRenderer implements BlockEntityRenderer<ConveyorBE> {
    private static final float ROOT2 = 1.4142f;
    public ConveyorRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(ConveyorBE be, float pt, PoseStack pose, MultiBufferSource bufs, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockState st = be.getBlockState();
        Direction f = st.getValue(ConveyorBlock.FACING);
        ConveyorBlock.Slope slope = st.getValue(ConveyorBlock.SLOPE);
        RenderCtx r = Gfx.begin(pose, bufs, light, f);

        // lateral feeders (another belt pointing into this one from the side) leave the rail open = corner look
        boolean openL = feeds(level, be, f.getClockWise()), openR = feeds(level, be, f.getCounterClockWise());
        float phase = ((level.getGameTime() + pt) * ConveyorBE.SPEED * 16f) % 4f;

        if (slope == ConveyorBlock.Slope.FLAT) body(r, 16, phase, openL, openR);
        else {
            for (float zz : new float[]{3f, 12f}) {
                float h = slope == ConveyorBlock.Slope.UP ? zz + 1.2f : 17.2f - zz;
                r.sprite("steel_bare").box(1, 0, zz - 1, 3, h, zz + 1).box(13, 0, zz - 1, 15, h, zz + 1);
                r.sprite("paint_dark").box(0.5f, 0, zz - 1.5f, 3.5f, 0.8f, zz + 1.5f).box(12.5f, 0, zz - 1.5f, 15.5f, 0.8f, zz + 1.5f);
            }
            r.push();
            if (slope == ConveyorBlock.Slope.UP) {
                r.translate(0, 1.5f, 0); r.rotate(0, -45, 0, 0, 0);
            } else {
                r.translate(0, 17.5f, 0); r.rotate(0, 45, 0, 0, 0);
            }
            r.pose.scale(1, 1, ROOT2);
            body(r, 16, phase, openL, openR);
            r.pop();
        }
        r.noTint().glow(false);

        // items
        int n = be.items.size();
        for (int i = 0; i < n; i++) {
            ConveyorBE.Entry e = be.items.get(i);
            float lim = i == 0 ? 1f : be.items.get(i - 1).pos - ConveyorBE.GAP;
            float p = Math.max(e.pos, Math.min(e.pos + ConveyorBE.SPEED * pt, lim));
            float z = p * 16f;
            float y = slope == ConveyorBlock.Slope.FLAT ? 5.3f : slope == ConveyorBlock.Slope.UP ? 5.3f + 16 * p : 21.3f - 16 * p;
            r.push().translate(8, y, z);
            if (slope == ConveyorBlock.Slope.UP) r.rotate(0, -45, 0, 0, 0);
            else if (slope == ConveyorBlock.Slope.DOWN) r.rotate(0, 45, 0, 0, 0);
            ItemStack s = e.stack;
            int show = Math.min(3, s.getCount());
            for (int k = 0; k < show; k++) {
                float ox = show == 1 ? 0 : (k - (show - 1) / 2f) * 3.4f, oy = k * 0.5f;
                Gfx.item(r, s, level, ox, oy + 1.2f, (k % 2) * 1.2f, 0.5f, 20f * k + 90f, true);
            }
            r.pop();
        }
        pose.popPose();
    }

    private static boolean feeds(Level level, ConveyorBE be, Direction side) {
        BlockState n = level.getBlockState(be.getBlockPos().relative(side));
        return n.getBlock() instanceof ConveyorBlock && n.getValue(ConveyorBlock.FACING) == side.getOpposite();
    }

    /** The belt itself in local coordinates (front = +z, length L). */
    private static void body(RenderCtx r, float L, float phase, boolean openL, boolean openR) {
        Mesh m = MeshDraw.pick("props");
        if (m != null) {
            boolean far = MeshDraw.far(r, 20);
            MeshDraw.part(r, m, far, "cv");
            MeshDraw.part(r, m, far, openL ? "cv_lo" : "cv_l");
            MeshDraw.part(r, m, far, openR ? "cv_ro" : "cv_r");
            cleats(r, L, phase);
            r.sprite("red_button").glow(true).box(0.6f, 5.6f, 1.2f, 1.2f, 6.2f, 2f);
            r.glow(false);
            return;
        }
        // frame
        r.sprite("paint_dark").box(1.5f, 0, 0, 14.5f, 2.6f, L);
        // support cross-members underneath
        r.sprite("cast_iron").box(0.5f, 0.6f, 2, 15.5f, 1.8f, 3.2f).box(0.5f, 0.6f, L - 3.2f, 15.5f, 1.8f, L - 2);
        // side rails (omitted where another belt feeds in)
        r.sprite("paint_yellow");
        if (!openL) r.box(0, 0, 0, 1.8f, 5.6f, L); else r.box(0, 0, 0, 1.8f, 5.6f, 3).box(0, 0, L - 3, 1.8f, 5.6f, L);
        if (!openR) r.box(14.2f, 0, 0, 16, 5.6f, L); else r.box(14.2f, 0, 0, 16, 5.6f, 3).box(14.2f, 0, L - 3, 16, 5.6f, L);
        r.sprite("steel_bare").box(0, 5.6f, 0, 1.8f, 6f, L, 2).box(14.2f, 5.6f, 0, 16, 6f, L, 2);
        // belt surface + moving cleats
        r.sprite("rubber_black").box(1.8f, 2.6f, 0, 14.2f, 4.3f, L);
        cleats(r, L, phase);
        // end rollers
        r.sprite("chrome").cylinder(0, 8, 3.4f, 1.6f, 1.7f, 12.4f, 10).cylinder(0, 8, 3.4f, L - 1.6f, 1.7f, 12.4f, 10);
        // motor drum on the output end + status LED
        r.sprite("paint_dark").box(5, 0.5f, L - 0.2f, 11, 2.4f, L + 0.001f, 8);
        r.sprite("red_button").glow(true).box(0.6f, 5.6f, 1.2f, 1.2f, 6.2f, 2f);
        r.glow(false);
    }

    private static void cleats(RenderCtx r, float L, float phase) {
        r.sprite("steel_bare");
        for (float z = phase - 4f; z < L; z += 4f) {
            float z0 = Math.max(0, z), z1 = Math.min(L, z + 1f);
            if (z1 > z0) r.box(2.1f, 4.3f, z0, 13.9f, 4.9f, z1);
        }
    }

    @Override public boolean shouldRenderOffScreen(ConveyorBE be) { return false; }
    @Override public AABB getRenderBoundingBox(ConveyorBE be) { return new AABB(be.getBlockPos()).inflate(0.2, 1.1, 0.2); }
}
