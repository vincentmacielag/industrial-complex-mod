/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.moon2;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.moon2.Moon2Net;
import net.indcomplex.moon2.Visuals;
import net.indcomplex.space.moon.MoonTravel;
import net.indcomplex.client.graphics.PackDraw;
import net.indcomplex.client.graphics.Packs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Draws the landed and landing ships, the station out of the cabin window and the names over flags, as the server last listed them. */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class Moon2Client {
    private Moon2Client() {}

    private static CompoundTag scene = new CompoundTag();
    private static Object sceneLevel;
    private static long heard;
    private static MultiBufferSource.BufferSource own;
    private static final int[] COLORS = {0xFFD8443A, 0xFF2F6FD0, 0xFF2E9E57, 0xFFE0A020, 0xFF8A4FC0, 0xFF1FA0A8, 0xFFE06A20, 0xFF40485A};

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        Moon2Net.scene = t -> {
            scene = t;
            sceneLevel = Minecraft.getInstance().level;
            heard = System.currentTimeMillis();
        };
        NeoForge.EVENT_BUS.addListener(Moon2Client::level);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut x) -> scene = new CompoundTag());
    }

    private static void level(RenderLevelStageEvent e) {
        boolean packed = Packs.active();
        if (!PackDraw.solidStage(e.getStage())) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != sceneLevel || System.currentTimeMillis() - heard > 4000) return;
        ListTag ships = scene.getList("ships", Tag.TAG_COMPOUND), flags = scene.getList("flags", Tag.TAG_COMPOUND);
        if (ships.isEmpty() && flags.isEmpty()) return;
        if (own == null) own = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 18));
        MultiBufferSource buffers = packed ? PackDraw.SCENE : own;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        // moon time does not run: ships are timed by the game time, the same in every dimension
        double now = mc.level.getGameTime() + partial;
        for (Tag x : ships) {
            CompoundTag s = (CompoundTag) x;
            BlockPos at = BlockPos.of(s.getLong("p"));
            int kind = s.getInt("kind");
            double fall = 0, rise = 0;
            if (kind == Visuals.CARGO) {
                double left = s.getLong("land") - now, gone = now - (s.getLong("leave") - Visuals.FALL_TICKS);
                if (left > 0) fall = Math.min(1, left / Visuals.FALL_TICKS);
                if (s.getLong("leave") > 0 && gone > 0) rise = Math.min(1, gone / Visuals.FALL_TICKS);
            }
            double up = 90 * (fall * fall + rise * rise);
            pose.pushPose();
            pose.translate(at.getX() + 0.5 - cam.x, at.getY() + up - cam.y, at.getZ() + 0.5 - cam.z);
            RenderCtx r = new RenderCtx(pose, buffers, light(mc, at.above(14)));
            if (kind == Visuals.STATION) ShipModel.station(r, Math.max(1, s.getInt("n")), (float) (now / 40));
            else if (kind == Visuals.LANDER) ShipModel.lander(r);
            else if (kind == Visuals.ARGOSY) ShipModel.argosy(r);
            else ShipModel.cargo(r, fall > 0 || rise > 0, (float) now);
            pose.popPose();
        }
        for (Tag x : flags) {
            CompoundTag f = (CompoundTag) x;
            BlockPos at = BlockPos.of(f.getLong("p"));
            int rgb = COLORS[Math.floorMod(f.getInt("color"), COLORS.length)];
            pose.pushPose();
            pose.translate(at.getX() + 0.5 - cam.x, at.getY() - cam.y, at.getZ() + 0.5 - cam.z);
            ShipModel.flag(new RenderCtx(pose, buffers, light(mc, at.above())), rgb);
            pose.translate(0, 3.35, 0);
            pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            pose.scale(0.025f, -0.025f, 0.025f);
            String name = f.getString("name");
            mc.font.drawInBatch(name, -mc.font.width(name) / 2f, 0, 0xFFFFFFFF, false, pose.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0x60000000, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        if (packed) PackDraw.SCENE.drawSolid(); else own.endBatch();
    }

    private static int light(Minecraft mc, BlockPos p) {
        if (mc.level.dimension() == MoonTravel.ORBIT || !mc.level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) return LightTexture.pack(8, 15);
        int l = LevelRenderer.getLightColor(mc.level, p);
        return LightTexture.pack(Math.max(6, LightTexture.block(l)), LightTexture.sky(l));
    }
}
