/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.law;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.indcomplex.core.Reg;
import net.indcomplex.law.LawBlocks;
import net.indcomplex.law.LawNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

import java.util.List;

public class BoardRenderer implements BlockEntityRenderer<LawBlocks.WantedBoardBE> {
    private static final ResourceLocation PAPER = Reg.id("textures/block/law/paper.png");
    private final Font font;
    public BoardRenderer(BlockEntityRendererProvider.Context c) { this.font = c.getFont(); }
    @Override public int getViewDistance() { return 48; }

    @Override
    public void render(LawBlocks.WantedBoardBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        BlockState st = be.getBlockState();
        if (!(st.getBlock() instanceof LawBlocks.WantedBoardBlock)) return;
        var f = st.getValue(LawBlocks.WantedBoardBlock.FACING);
        List<LawNet.Poster> list = ClientLaw.posters;
        long t = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
        ps.pushPose();
        ps.translate(0.5, 0.5, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-f.toYRot()));
        float z = 0.125f + 0.004f;                           // front plane of the board in the local frame
        int lt = light;
        // paper sheet
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutout(PAPER));
        quad(vc, ps, -0.44f, -0.44f, 0.44f, 0.44f, z, 0, 0, 1, 1, lt);
        if (list.isEmpty()) {
            text(ps, buf, "WANTED", 0, 0.3f, z + 0.003f, 0.0165f, 0xFF6A1010, lt);
            text(ps, buf, "No fugitives", 0, 0.0f, z + 0.003f, 0.0085f, 0xFF3A2A18, lt);
            text(ps, buf, "right now", 0, -0.1f, z + 0.003f, 0.0085f, 0xFF3A2A18, lt);
        } else {
            LawNet.Poster p = list.get((int) ((t / 100) % list.size()));
            text(ps, buf, "WANTED", 0, 0.43f, z + 0.003f, 0.015f, 0xFF6A1010, lt);
            ResourceLocation skin = skinOf(p);
            VertexConsumer sk = buf.getBuffer(RenderType.entityCutout(skin));
            quad(sk, ps, -0.195f, -0.12f, 0.195f, 0.27f, z + 0.002f, 8 / 64f, 8 / 64f, 16 / 64f, 16 / 64f, lt);
            quad(sk, ps, -0.21f, -0.135f, 0.21f, 0.285f, z + 0.0035f, 40 / 64f, 8 / 64f, 48 / 64f, 16 / 64f, lt);
            String name = p.name().length() > 14 ? p.name().substring(0, 14) : p.name();
            text(ps, buf, "\u2605".repeat(Math.max(1, p.stars())), 0, -0.165f, z + 0.003f, 0.011f, 0xFFB01818, lt);
            text(ps, buf, name, 0, -0.26f, z + 0.003f, 0.0095f, 0xFF201008, lt);
            text(ps, buf, "REWARD $" + p.reward(), 0, -0.36f, z + 0.003f, 0.0078f, 0xFF2A4A14, lt);
        }
        ps.popPose();
    }

    private ResourceLocation skinOf(LawNet.Poster p) {
        Minecraft mc = Minecraft.getInstance();
        PlayerInfo pi = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p.id());
        return pi != null ? pi.getSkin().texture() : DefaultPlayerSkin.get(p.id()).texture();
    }

    private void text(PoseStack ps, MultiBufferSource buf, String s, float cx, float y, float z, float scale, int color, int light) {
        ps.pushPose();
        ps.translate(cx, y, z);
        ps.scale(scale, -scale, scale);
        float w = font.width(s);
        font.drawInBatch(s, -w / 2f, 0, color, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, light);
        ps.popPose();
    }

    /** front-facing quad (viewer on +z looking toward -z): x to the viewer's right, y up. */
    private static void quad(VertexConsumer vc, PoseStack ps, float x0, float y0, float x1, float y1, float z, float u0, float v0, float u1, float v1, int light) {
        Matrix4f m = ps.last().pose();
        vc.addVertex(m, x0, y0, z).setColor(255, 255, 255, 255).setUv(u0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(ps.last(), 0, 0, 1);
        vc.addVertex(m, x1, y0, z).setColor(255, 255, 255, 255).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(ps.last(), 0, 0, 1);
        vc.addVertex(m, x1, y1, z).setColor(255, 255, 255, 255).setUv(u1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(ps.last(), 0, 0, 1);
        vc.addVertex(m, x0, y1, z).setColor(255, 255, 255, 255).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(ps.last(), 0, 0, 1);
    }
}
