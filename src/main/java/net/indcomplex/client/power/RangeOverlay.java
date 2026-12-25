/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.power;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.indcomplex.IndComplex;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.power.Gen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Draws a generator's reach as three glowing rings (a sphere outline): while its screen is open, and for the generator item you hold. */
@EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT)
public final class RangeOverlay {
    private RangeOverlay() {}
    private static BlockPos pos;
    private static net.minecraft.world.level.Level shownIn; private static int range; private static boolean on; private static long until;

    public static void show(BlockPos p, int r, boolean running) { pos = p; shownIn = Minecraft.getInstance().level; range = r; on = running; until = System.currentTimeMillis() + 20000; }
    public static void update(BlockPos p, boolean running) { if (p.equals(pos)) { on = running; until = Math.max(until, System.currentTimeMillis() + 4000); } }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource bs = mc.renderBuffers().bufferSource();
        VertexConsumer vc = bs.getBuffer(RenderType.lines());
        PoseStack ps = e.getPoseStack();
        boolean any = false;
        if (pos != null && mc.level == shownIn && System.currentTimeMillis() < until) { rings(ps, vc, cam, Vec3.atCenterOf(pos), range, on ? 0.35f : 0.95f, on ? 0.9f : 0.7f, on ? 0.45f : 0.2f); any = true; }
        // holding a generator item: show the range around the block you are looking at
        Gen held = null;
        for (var hand : net.minecraft.world.InteractionHand.values()) {
            var st = mc.player.getItemInHand(hand);
            if (st.getItem() instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock() instanceof MultiblockControllerBlock mb) { held = Gen.of(mb.type); if (held != null) break; }
        }
        if (held != null && mc.hitResult instanceof BlockHitResult bh && bh.getType() == HitResult.Type.BLOCK) {
            rings(ps, vc, cam, Vec3.atCenterOf(bh.getBlockPos().relative(bh.getDirection())), held.range, 0.5f, 0.8f, 1f); any = true;
        }
        if (any) bs.endBatch(RenderType.lines());
    }

    private static void rings(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 c, float r, float cr, float cg, float cb) {
        var pose = ps.last();
        int seg = r > 40 ? 96 : 64;
        posts(ps, vc, cam, c, r, cr, cg, cb);
        for (int axis = 0; axis < 3; axis++) {
            for (int i = 0; i < seg; i++) {
                double a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
                double[] p0 = pt(axis, a0, r), p1 = pt(axis, a1, r);
                float x0 = (float) (c.x + p0[0] - cam.x), y0 = (float) (c.y + p0[1] - cam.y), z0 = (float) (c.z + p0[2] - cam.z);
                float x1 = (float) (c.x + p1[0] - cam.x), y1 = (float) (c.y + p1[1] - cam.y), z1 = (float) (c.z + p1[2] - cam.z);
                float nx = x1 - x0, ny = y1 - y0, nz = z1 - z0, l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (l < 1e-5f) continue;
                nx /= l; ny /= l; nz /= l;
                vc.addVertex(pose, x0, y0, z0).setColor(cr, cg, cb, 0.9f).setNormal(pose, nx, ny, nz);
                vc.addVertex(pose, x1, y1, z1).setColor(cr, cg, cb, 0.9f).setNormal(pose, nx, ny, nz);
            }
        }
    }
    /** Tall posts around the ring on the ground, so the reach is easy to see from outside and inside. */
    private static void posts(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 c, float r, float cr, float cg, float cb) {
        var pose = ps.last();
        int n = r > 40 ? 48 : 32;
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            float x = (float) (c.x + Math.cos(a) * r - cam.x), z = (float) (c.z + Math.sin(a) * r - cam.z), y0 = (float) (c.y - 0.5 - cam.y);
            vc.addVertex(pose, x, y0, z).setColor(cr, cg, cb, 0.9f).setNormal(pose, 0, 1, 0);
            vc.addVertex(pose, x, y0 + 5f, z).setColor(cr, cg, cb, 0.9f).setNormal(pose, 0, 1, 0);
        }
    }
    private static double[] pt(int axis, double a, float r) {
        double c = Math.cos(a) * r, s = Math.sin(a) * r;
        return axis == 0 ? new double[]{c, 0, s} : axis == 1 ? new double[]{c, s, 0} : new double[]{0, c, s};
    }
}
