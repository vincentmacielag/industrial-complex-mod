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
import net.indcomplex.economy.Money;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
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
            else if (Minecraft.getInstance().screen instanceof SpotScreen s) s.got(data);
        });
        NeoForge.EVENT_BUS.addListener(InstallClient::draw);
        NeoForge.EVENT_BUS.addListener(InstallClient::name);
        NeoForge.EVENT_BUS.addListener(InstallClient::use);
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

    private static CompoundTag aimed() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || marks.isEmpty() || !overworld()) return null;
        Vec3 from = mc.player.getEyePosition(), to = from.add(mc.player.getViewVector(1f).scale(8));
        var hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        double most = hit.getType() == HitResult.Type.MISS ? 64 : hit.getLocation().distanceToSqr(from) + 0.2;
        CompoundTag best = null;
        for (Tag t : marks) {
            CompoundTag m = (CompoundTag) t;
            AABB b = box(m);
            b = new AABB(b.minX, b.minY, b.minZ, b.maxX, b.minY + 1, b.maxZ);
            double d = b.contains(from) ? 0 : b.clip(from, to).map(from::distanceToSqr).orElse(1e9);
            if (d < most) { most = d; best = m; }
        }
        return best;
    }
    static String item(CompoundTag m) { return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(m.getString("item"))).getName().getString(); }

    private static void name(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || mc.player.tickCount % 10 != 0) return;
        CompoundTag m = aimed();
        if (m == null) return;
        mc.player.displayClientMessage(Component.literal(m.getInt("k") == 2 ? item(m) + " goes here. It is paid, the crew installs it."
                : (m.getBoolean("needed") ? "" : "Optional: ") + item(m) + " goes here. Right-click to buy it, " + Money.fmt(m.getLong("price"))), true);
    }

    /** Right-click on an empty spot: the small window. The item itself in hand is placed, and doors, chests and machines behind the spot still open. */
    private static void use(InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance();
        if (!e.isUseItem() || mc.player == null || mc.screen != null || mc.player.isSecondaryUseActive() || mc.hitResult instanceof EntityHitResult) return;
        CompoundTag m = aimed();
        if (m == null) return;
        String want = m.getString("item");
        for (InteractionHand h : InteractionHand.values())
            if (mc.player.getItemInHand(h).getItem() instanceof BlockItem b) {
                String has = BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString();
                if (has.equals(want) || has.startsWith("indcomplex:gen_") && want.startsWith("indcomplex:gen_")) return;
            }
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            var st = mc.level.getBlockState(hit.getBlockPos());
            if (st.hasBlockEntity() || st.getMenuProvider(mc.level, hit.getBlockPos()) != null || st.hasProperty(BlockStateProperties.OPEN) || st.hasProperty(BlockStateProperties.POWERED)) return;
        }
        e.setSwingHand(false);
        e.setCanceled(true);
        if (e.getHand() == InteractionHand.MAIN_HAND) mc.setScreen(new SpotScreen(m));
    }
}
