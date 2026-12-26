/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.airdef;

import net.indcomplex.IndComplex;
import net.indcomplex.airdef.AirBigBlock;
import net.indcomplex.airdef.AirDefBlocks;
import net.indcomplex.airdef.AirDefNet;
import net.indcomplex.airdef.AirFillerBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AirDefClient {
    private AirDefClient() {}
    private static boolean asked;
    /** the same for a station, until when (ms) */
    private static long station;
    /** number of the spots page that is open: every question carries it and only answers with it count */
    private static int page;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        NeoForge.EVENT_BUS.addListener(AirDefClient::draw);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut ev) -> marks = new CompoundTag());
        e.enqueueWork(() -> AirDefNet.clientHandler = (kind, data) -> Minecraft.getInstance().execute(() -> show(kind, data)));
    }
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerBlockEntityRenderer(AirDefBlocks.WALL_BE.get(), WallDisplayRenderer::new); }

    // ------------------------------------------------------------------ the numbers out on the land, for two minutes after the page was open
    private static CompoundTag marks = new CompoundTag();
    private static long marked;
    static int picked;
    private static void draw(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || mc.level == null || mc.level.dimension() != Level.OVERWORLD || System.currentTimeMillis() - marked > 120_000) return;
        ListTag l = marks.getList("list", Tag.TAG_COMPOUND);
        if (l.isEmpty()) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer vc = buf.getBuffer(RenderType.lines());
        for (Tag t : l) {
            CompoundTag c = (CompoundTag) t;
            double x = c.getInt("x") + 0.5, y = c.getInt("y") + 1.05, z = c.getInt("z") + 0.5;
            if (!c.getString("state").equals("free") || cam.distanceToSqr(x, y, z) > 160 * 160) continue;
            boolean me = c.getInt("n") == picked;
            float r = me ? 1f : 0.3f, g = me ? 0.85f : 0.87f, b = me ? 0.2f : 0.5f;
            for (double h = 0; h < (me ? 0.35 : 0.1); h += 0.12) LevelRenderer.renderLineBox(ps, vc, x - 8.5, y + h, z - 8.5, x + 8.5, y + h, z + 8.5, r, g, b, 1f);
            Direction f = Direction.from2DDataValue(c.getInt("f"));   // the way it will look
            double fx = f.getStepX(), fz = f.getStepZ();
            line(ps, vc, x, y, z, x + fx * 7, y, z + fz * 7, r, g, b);
            for (int s = -1; s < 2; s += 2) line(ps, vc, x + fx * 7, y, z + fz * 7, x + fx * 5 + fz * s * 1.5, y, z + fz * 5 + fx * s * 1.5, r, g, b);
        }
        buf.endBatch(RenderType.lines());
        for (Tag t : l) {
            CompoundTag c = (CompoundTag) t;
            double x = c.getInt("x") + 0.5, y = c.getInt("y") + 3.5, z = c.getInt("z") + 0.5;
            if (!c.getString("state").equals("free") || cam.distanceToSqr(x, y, z) > 160 * 160) continue;
            ps.pushPose();
            ps.translate(x, y, z);
            ps.mulPose(e.getCamera().rotation());
            ps.scale(0.2f, -0.2f, 0.2f);
            String s = String.valueOf(c.getInt("n"));
            mc.font.drawInBatch(s, -mc.font.width(s) / 2f, -4, c.getInt("n") == picked ? 0xFFFFD93A : 0xFF4ADE80, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0x60000000, LightTexture.FULL_BRIGHT);
            ps.popPose();
        }
        buf.endBatch();
        ps.popPose();
    }
    private static void line(PoseStack ps, VertexConsumer vc, double x0, double y0, double z0, double x1, double y1, double z1, float r, float g, float b) {
        Vec3 n = new Vec3(x1 - x0, y1 - y0, z1 - z0).normalize();
        vc.addVertex(ps.last(), (float) x0, (float) y0, (float) z0).setColor(r, g, b, 1f).setNormal(ps.last(), (float) n.x, (float) n.y, (float) n.z);
        vc.addVertex(ps.last(), (float) x1, (float) y1, (float) z1).setColor(r, g, b, 1f).setNormal(ps.last(), (float) n.x, (float) n.y, (float) n.z);
    }

    private static void show(String kind, CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (kind.equals("scope")) {
            if (mc.screen instanceof AirDefScreen s) s.apply(data);
            else if (data.getBoolean("open") && (mc.screen == null || System.currentTimeMillis() < station)) { station = 0; AirDefScreen s = new AirDefScreen(data.contains("station") ? BlockPos.of(data.getLong("station")) : looking(mc)); mc.setScreen(s); s.apply(data); }
        } else if (kind.equals("spots")) {
            if (data.getInt("q") != page) return;
            marks = data; marked = System.currentTimeMillis();
            if (mc.screen instanceof AirSpotsScreen s) s.apply(data);
            else if (asked) { AirSpotsScreen s = new AirSpotsScreen(mc.screen); mc.setScreen(s); s.apply(data); }
            asked = false;
        }
    }

    private static BlockPos looking(Minecraft mc) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || mc.level == null) return BlockPos.ZERO;
        BlockPos p = hit.getBlockPos();
        if (mc.level.getBlockEntity(p) instanceof AirFillerBlock.BE f && f.controller() != null) p = f.controller();
        return mc.level.getBlockState(p).getBlock() instanceof AirBigBlock ? p : BlockPos.ZERO;
    }

    /** From the Sites page: the numbered spots of that piece of land. */
    public static void openSpots(int claim) {
        CompoundTag t = new CompoundTag();
        t.putInt("claim", claim);
        open(t);
    }
    public static void openHere(int claim) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos best = null;
        if (mc.player != null && mc.level != null) for (BlockPos q : BlockPos.betweenClosed(mc.player.blockPosition().offset(-7, -3, -7), mc.player.blockPosition().offset(7, 3, 7)))
            if (mc.level.getBlockState(q).is(AirDefBlocks.STATION.get()) && mc.player.distanceToSqr(Vec3.atCenterOf(q)) < 60 && (best == null || mc.player.distanceToSqr(Vec3.atCenterOf(q)) < mc.player.distanceToSqr(Vec3.atCenterOf(best)))) best = q.immutable();
        if (best == null) { openSpots(claim); return; }
        station = System.currentTimeMillis() + 5000;
        send(best, "open", new CompoundTag());
    }
    /** From a control station: the land it stands on. */
    static void openSpotsAt(BlockPos at) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", at.getX()); t.putInt("z", at.getZ());
        open(t);
    }
    private static void open(CompoundTag t) { asked = true; page++; ask("spots", t); }
    static void ask(String action, CompoundTag t) { t.putInt("q", page); send(BlockPos.ZERO, action, t); }
    static void send(BlockPos station, String action, CompoundTag t) { PacketDistributor.sendToServer(new AirDefNet.Req(station, action, t)); }
}
