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
import net.indcomplex.IndComplex;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.CoastalAsmBE;
import net.indcomplex.naval.CoastalAsmBlock;
import net.indcomplex.naval.CoastalDefense;
import net.indcomplex.naval.HeavyNavalRadarBE;
import net.indcomplex.naval.HeavyNavalRadarBlock;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * 3D BlockEntityRenderers for the Coastal Anti-Ship Missile Launchers (Western LRASM & Eastern)
 * and the Heavy Phased-Array Naval Radar using our skinned navy_coast_truck_w.icm and navy_coast_radar.icm meshes.
 */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CoastalDefenseRenderer {
    private CoastalDefenseRenderer() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(CoastalDefense.COASTAL_ASM_BE.get(), AsmR::new);
        e.registerBlockEntityRenderer(CoastalDefense.HEAVY_RADAR_BE.get(), RadarR::new);
    }

    /** Coastal Anti-Ship Launcher truck (navy_coast_truck_w.icm at 2x = real block scale; Eastern uses olive-drab camo tint). */
    static final class AsmR implements BlockEntityRenderer<CoastalAsmBE> {
        AsmR(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public void render(CoastalAsmBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int ov) {
            if (be.getLevel() == null) return;
            BlockState st = be.getBlockState();
            Direction f = st.hasProperty(CoastalAsmBlock.FACING) ? st.getValue(CoastalAsmBlock.FACING) : Direction.NORTH;
            boolean eastern = be.isEastern();
            int tint = eastern ? 0xFF7B8E66 : 0xFFFFFFFF;
            float tiltDeg = be.active ? 24f : 2f;

            RenderCtx c = new RenderCtx(ps, buf, light);
            ps.pushPose();
            c.translate(8, 0, 8).rotate(1, -f.toYRot(), 0, 0, 0);
            Mesh m = MeshDraw.pick("navy_coast_truck_w");
            if (m != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                c.push().scale(2f);
                MeshDraw.part(c, m, far, "body", tint, false);
                // Pack pivots at (0, 1.56, -2.56) in real blocks -> * 8 px in 2x-scaled icm space
                c.push().translate(0, 1.56f * 8f, -2.56f * 8f).rotate(0, -tiltDeg, 0, 0, 0);
                MeshDraw.part(c, m, far, "pack", tint, false);
                c.pop();
                // Hydraulic lifting rams from (-1.62, 1.36) to elevated pack beam
                float tRad = tiltDeg * Mth.DEG_TO_RAD;
                float hz = -2.56f + 2.3f * Mth.cos(tRad) - 0.04f * Mth.sin(tRad);
                float hy = 1.56f + 2.3f * Mth.sin(tRad) + 0.04f * Mth.cos(tRad);
                float ramDeg = (float) Math.toDegrees(Math.atan2(hy - 1.36f, hz - (-1.62f)));
                for (int s : new int[]{-1, 1}) {
                    c.push().translate(s * 0.2f * 8f, 1.36f * 8f, -1.62f * 8f).rotate(0, -ramDeg, 0, 0, 0);
                    MeshDraw.part(c, m, far, "ram", tint, false);
                    c.pop();
                }
                c.pop();
            } else {
                c.sprite("paint_light").tint(tint).box(-18, 8, -44, 18, 26, 44);
                c.sprite("paint_dark").box(-14, 26, -38, 14, 46, 26);
                c.noTint();
            }
            ps.popPose();
        }

        @Override public AABB getRenderBoundingBox(CoastalAsmBE be) { return new AABB(be.getBlockPos()).inflate(6, 5, 6); }
        @Override public int getViewDistance() { return 180; }
        @Override public boolean shouldRender(CoastalAsmBE be, Vec3 cam) { return be.getBlockPos().getCenter().closerThan(cam, 180); }
    }

    /** Heavy Phased-Array Naval Radar tower (navy_coast_radar.icm at 2x = real 5x5x14 block scale, spinning bar antenna). */
    static final class RadarR implements BlockEntityRenderer<HeavyNavalRadarBE> {
        RadarR(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public void render(HeavyNavalRadarBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int ov) {
            if (be.getLevel() == null) return;
            BlockState st = be.getBlockState();
            Direction f = st.hasProperty(HeavyNavalRadarBlock.FACING) ? st.getValue(HeavyNavalRadarBlock.FACING) : Direction.NORTH;
            float spin = be.active ? ((be.getLevel().getGameTime() + pt) * 3.2f) % 360f : 0f;

            RenderCtx c = new RenderCtx(ps, buf, light);
            ps.pushPose();
            c.translate(8, 0, 8).rotate(1, -f.toYRot(), 0, 0, 0);
            Mesh m = MeshDraw.pick("navy_coast_radar");
            if (m != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                c.push().scale(2f);
                MeshDraw.part(c, m, far, "body");
                // Radar antenna mounts at (0, 12.64, 0) in real blocks -> * 8 px in 2x-scaled icm space
                c.push().translate(0, 12.64f * 8f, 0).rotate(1, spin, 0, 0, 0);
                MeshDraw.part(c, m, far, "radar");
                c.pop();
                c.pop();
            } else {
                c.sprite("concrete").box(-36, 0, -36, 36, 52, 36);
                c.sprite("steel_bare").box(-16, 52, -16, 16, 184, 16);
                c.push().translate(0, 200, 0).rotate(1, spin, 0, 0, 0);
                c.sprite("paint_white").box(-36, 0, -6, 36, 16, 6);
                c.pop();
            }
            ps.popPose();
        }

        @Override public AABB getRenderBoundingBox(HeavyNavalRadarBE be) { return new AABB(be.getBlockPos()).inflate(6, 16, 6); }
        @Override public int getViewDistance() { return 200; }
        @Override public boolean shouldRender(HeavyNavalRadarBE be, Vec3 cam) { return be.getBlockPos().getCenter().closerThan(cam, 200); }
    }
}
