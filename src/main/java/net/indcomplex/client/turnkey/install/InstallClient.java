/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.turnkey.install;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.indcomplex.IndComplex;
import net.indcomplex.turnkey.install.InstallNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class InstallClient {
    private InstallClient() {}

    private static ListTag marks = new ListTag();

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        InstallNet.clientHandler = (kind, data) -> Minecraft.getInstance().execute(() -> {
            if (kind.equals("marks")) marks = data.getList("marks", Tag.TAG_COMPOUND);
            else if (Minecraft.getInstance().screen instanceof EquipScreen s) s.got(data);
        });
        NeoForge.EVENT_BUS.addListener(InstallClient::draw);
        NeoForge.EVENT_BUS.addListener(InstallClient::name);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut ev) -> marks = new ListTag());
    }

    private static boolean overworld() {
        var level = Minecraft.getInstance().level;
        return level != null && level.dimension() == Level.OVERWORLD;
    }
    private static AABB box(CompoundTag m) {
        BlockPos a = BlockPos.of(m.getLong("a")), b = BlockPos.of(m.getLong("b"));
        return new AABB(a.getX(), a.getY(), a.getZ(), b.getX() + 1, b.getY() + 1, b.getZ() + 1);
    }

    /** A thin frame on the floor and four short corner posts: yellow needed, grey optional, blue paid for. */
    private static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || marks.isEmpty() || !overworld()) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        for (Tag t : marks) {
            CompoundTag m = (CompoundTag) t;
            AABB b = box(m);
            int k = m.getInt("k");
            float r = k == 0 ? 1f : k == 1 ? 0.65f : 0.3f, gr = k == 0 ? 0.8f : k == 1 ? 0.65f : 0.6f, bl = k == 0 ? 0.1f : k == 1 ? 0.65f : 1f;
            double y = b.minY + 0.02;
            LevelRenderer.renderLineBox(ps, vc, b.minX + 0.05, y, b.minZ + 0.05, b.maxX - 0.05, y + 0.02, b.maxZ - 0.05, r, gr, bl, 1f);
            for (double x : new double[]{b.minX + 0.05, b.maxX - 0.05}) for (double z : new double[]{b.minZ + 0.05, b.maxZ - 0.05})
                LevelRenderer.renderLineBox(ps, vc, x, y, z, x, y + 0.6, z, r, gr, bl, 1f);
        }
        ps.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static void name(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || marks.isEmpty() || !overworld() || mc.player.tickCount % 10 != 0) return;
        Vec3 from = mc.player.getEyePosition(), to = from.add(mc.player.getViewVector(1f).scale(8));
        for (Tag t : marks) {
            CompoundTag m = (CompoundTag) t;
            // the lowest layer only, or a tall spot would name itself from half the hall
            AABB b = box(m);
            if (new AABB(b.minX, b.minY, b.minZ, b.maxX, b.minY + 1, b.maxZ).clip(from, to).isEmpty()) continue;
            String item = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(m.getString("item"))).getName().getString();
            mc.player.displayClientMessage(Component.literal(m.getInt("k") == 2 ? "Spot for the " + item + ": paid for, the crew installs it"
                    : "Spot for " + item + ": place it by hand or buy it on the Equipment page (Sites)"), true);
            return;
        }
    }
}
