/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.airdef;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.IndComplex;
import net.indcomplex.airdef.AirTypes;
import net.indcomplex.airdef.RadarForm;
import net.indcomplex.airdef.RadarStation;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Map;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RadarStationRenderer implements BlockEntityRenderer<RadarStation.BE> {
    /** blocks from the middle of the building: beyond NEAR the version with few faces, within ROOMS also the inside */
    private static final float NEAR = 72, ROOMS = 42;
    private static final String[] COURSE = {"b0", "b1", "b2", "b3"};
    private static boolean listening;

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(RadarStation.BE_TYPE.get(), RadarStationRenderer::new);
        if (!listening) {
            listening = true;
            NeoForge.EVENT_BUS.addListener((RenderHighlightEvent.Block x) -> {   // no box of steps on the smooth wall
                var lv = Minecraft.getInstance().level;
                if (lv != null && lv.getBlockState(x.getTarget().getBlockPos()).is(RadarStation.SHELL.get())) x.setCanceled(true);
            });
        }
    }
    private RadarStationRenderer(BlockEntityRendererProvider.Context c) {}

    @Override public void render(RadarStation.BE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        Level lv = be.getLevel();
        RadarForm form = be.form();
        Mesh m = Meshes.get("radar_" + form.id);
        if (lv == null || m == null) return;
        RadarForm.Data d = form.data();
        BlockPos at = be.getBlockPos();
        Vec3 eye = form.world(at, be.facing(), d.eye.x, d.eye.y, d.eye.z);
        int out = LevelRenderer.getLightColor(lv, BlockPos.containing(eye));
        RenderCtx c = new RenderCtx(ps, buf, out);
        c.push().translate(8, 0, 8).rotate(1, -be.facing().toYRot(), 0, 0, 0).translate(-16 * d.coreX, 0, -16 * d.coreZ);
        boolean far = MeshDraw.far(c, NEAR);
        for (int i = 0; i < Math.min(be.bands, COURSE.length); i++) MeshDraw.part(c, m, far, COURSE[i]);
        if (be.bands > 0) MeshDraw.part(c, m, far, "dome");
        if (be.bands >= d.bands.length) {
            boolean on = be.state != AirTypes.State.OFF && be.state != AirTypes.State.NO_POWER && be.state != AirTypes.State.ASLEEP, blink = on && lv.getGameTime() % 40 < 22;
            MeshDraw.part(c, m, false, "lamp", blink ? 0xFFFF3020 : 0xFF6A2018, blink);
        }
        if (be.bands > 0 && !MeshDraw.far(c, ROOMS)) for (Map.Entry<String, Vec3> r : d.rooms.entrySet()) {
            Vec3 p = form.world(at, be.facing(), r.getValue().x, r.getValue().y, r.getValue().z);
            MeshDraw.part(new RenderCtx(ps, buf, LevelRenderer.getLightColor(lv, BlockPos.containing(p))), m, false, r.getKey());
        }
        c.pop();
    }
    /** The core stands inside: the walls must not vanish when it is behind you. */
    @Override public boolean shouldRenderOffScreen(RadarStation.BE be) { return true; }
    @Override public AABB getRenderBoundingBox(RadarStation.BE be) {
        int[] p = be.form().plot(be.getBlockPos(), be.facing());
        int y = be.getBlockPos().getY();
        return new AABB(p[0], y - 1, p[1], p[2] + 1, y + 36, p[3] + 1);
    }
    @Override public int getViewDistance() { return 768; }
}
