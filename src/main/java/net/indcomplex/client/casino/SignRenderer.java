/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.casino;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.casino.SignBE;
import net.indcomplex.casino.SignBlock;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;

/** The huge animated marquee sign on the casino roof and the hanging progressive-jackpot display. Everything is full-bright so it glows at night. */
public class SignRenderer implements BlockEntityRenderer<SignBE> {
    static final String T = "indcomplex:block/casino/";
    static final int FULL = LightTexture.FULL_BRIGHT;
    private final Font font;
    private PoseStack ps;
    private MultiBufferSource buf;

    public SignRenderer(BlockEntityRendererProvider.Context ctx) { this.font = ctx.getFont(); }

    @Override public int getViewDistance() { return 192; }
    @Override public boolean shouldRenderOffScreen(SignBE be) { return false; }   // frustum-tested on the 40x24 box below
    private boolean far;   // past 56 blocks: every 4th bulb, no letter outlines
    @Override public AABB getRenderBoundingBox(SignBE be) {
        BlockPos p = be.getBlockPos();
        return be.jackpot() ? new AABB(p).inflate(4, 3, 4) : new AABB(p).inflate(20, 12, 20).move(0, 8, 0);
    }

    @Override
    public void render(SignBE be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        far = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(be.getBlockPos())) > 56 * 56;
        Direction f = be.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        float now = be.getLevel().getGameTime() + pt;
        ps = pose; buf = buffers;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-f.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        RenderCtx c = new RenderCtx(pose, buffers, FULL);
        if (be.jackpot()) jackpot(c, now); else facade(c, now);
        pose.popPose();
    }

    /** Text on the sign plane; size in px of glyph height. Drawn in pixel coordinates. */
    void text(Component s, float cx, float cy, float z, float size, int color) {
        ps.pushPose();
        ps.translate(cx / 16f, cy / 16f, z / 16f);
        float sc = size / 9f / 16f;
        ps.scale(sc, -sc, sc);
        font.drawInBatch(s.getVisualOrderText(), -font.width(s) / 2f, -4.5f, color, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, FULL);
        ps.popPose();
    }
    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** Blocks -> px. Local x = along the sign (0 centre at block centre 8px), y up, z outwards. */
    void facade(RenderCtx c, float now) {
        long gt = (long) now;
        final float B = 16f, cx = 8f;
        float hw = 18 * B;                       // half width 18 blocks
        float y0 = 2 * B, y1 = 10.5f * B;        // panel bottom/top
        // struts down to the roof
        c.sprite(T + "gold_trim");
        for (int u : new int[]{-17, -9, 0, 9, 17}) c.box(cx + u * B - 4, -B, 2 * B - 4, cx + u * B + 4, y0, 2 * B + 4);
        c.sprite(T + "black_gloss").box(cx - hw - 4, -B, 2 * B - 6, cx + hw + 4, 2 * B, 2 * B + 6);
        // backboard
        c.sprite(T + "black_gloss").box(cx - hw, y0, 1.5f * B, cx + hw, y1, 2.5f * B);
        c.sprite(T + "cherrywood").tint(0xFF6A0A14).box(cx - hw + 6, y0 + 6, 2.5f * B, cx + hw - 6, y1 - 6, 2.5f * B + 1, 8).noTint();
        // double gold frame with chasing bulbs
        c.sprite(T + "gold_trim");
        c.box(cx - hw - 6, y0 - 6, 1.5f * B - 2, cx + hw + 6, y0 + 3, 2.5f * B + 6);
        c.box(cx - hw - 6, y1 - 3, 1.5f * B - 2, cx + hw + 6, y1 + 6, 2.5f * B + 6);
        c.box(cx - hw - 6, y0 - 6, 1.5f * B - 2, cx - hw + 3, y1 + 6, 2.5f * B + 6);
        c.box(cx + hw - 3, y0 - 6, 1.5f * B - 2, cx + hw + 6, y1 + 6, 2.5f * B + 6);
        float bz = 2.5f * B + 6.5f;
        int nx = 72, ny = 17;
        for (int i = 0; i <= nx; i++) {
            float x = cx - hw + (2 * hw) * i / nx;
            bulb(c, x, y0 - 1.5f, bz, i, gt, 0); bulb(c, x, y1 + 1.5f, bz, nx - i + 40, gt, 1);
        }
        for (int j = 1; j < ny; j++) {
            float y = y0 + (y1 - y0) * j / ny;
            bulb(c, cx - hw - 1.5f, y, bz, nx + j, gt, 0); bulb(c, cx + hw + 1.5f, y, bz, nx + ny - j + 60, gt, 1);
        }
        // letters
        float tz = 2.5f * B + 3;
        String name = "GOLDEN SPINDLE";
        float letterW = 31f;
        float totalW = name.length() * letterW;
        float tx = cx - totalW / 2 + letterW / 2;
        float nameY = y0 + (y1 - y0) * 0.60f;
        float nameSize = 46f;
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch == ' ') continue;
            float wave = 0.5f + 0.5f * (float) Math.sin(now * 0.12 - i * 0.55);
            int col = mix(0xFFD08A10, 0xFFFFF2A0, wave);
            Component comp = Component.literal(String.valueOf(ch)).withStyle(ChatFormatting.BOLD);
            float x = tx + i * letterW;
            // dark outline behind
            if (!far) for (int[] o : new int[][]{{-2, 0}, {2, 0}, {0, -2}, {0, 2}}) text(comp, x + o[0], nameY + o[1], tz - 1.2f, nameSize, 0xFF2A0508);
            text(comp, x, nameY, tz, nameSize, col);
        }
        // CASINO in red neon with flicker
        String sub = "C A S I N O";
        boolean flick = (gt / 3) % 17 != 0;
        for (int i = 0; i < sub.length(); i++) {
            char ch = sub.charAt(i);
            if (ch == ' ') continue;
            float wave = 0.5f + 0.5f * (float) Math.sin(now * 0.2 + i);
            int col = flick ? mix(0xFFFF1C2E, 0xFFFF8090, wave) : 0xFF601018;
            Component comp = Component.literal(String.valueOf(ch)).withStyle(ChatFormatting.BOLD);
            float x = cx + (i - sub.length() / 2f + 0.5f) * 33f;
            if (!far) for (int[] o : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) text(comp, x + o[0], y0 + (y1 - y0) * 0.25f + o[1], tz - 1.2f, 38f, 0xFF200406);
            text(comp, x, y0 + (y1 - y0) * 0.25f, tz, 38f, col);
        }
        // decorative gold rules above/below the name
        c.sprite(T + "gold_trim").glow(true);
        c.box(cx - 330, y0 + (y1 - y0) * 0.42f, tz - 1.5f, cx + 330, y0 + (y1 - y0) * 0.42f + 3, tz - 1.0f, 8);
        c.box(cx - 330, y0 + (y1 - y0) * 0.78f + 18, tz - 1.5f, cx + 330, y0 + (y1 - y0) * 0.78f + 21, tz - 1.0f, 8);
        c.glow(false);
        // spinning chip emblems at both ends
        for (int side : new int[]{-1, 1}) {
            float ex = cx + side * (hw - 2.2f * B), ey = y0 + (y1 - y0) * 0.5f;
            c.push();
            c.rotate(1, now * 5f * side, ex, ey, 2 * B);
            c.sprite(T + "gold_trim").glow(true).cylinder(2, ex, ey, 2 * B, 1.6f * B, 8, 20);
            c.sprite(T + "chip_100").cylinder(2, ex, ey, 2 * B, 1.35f * B, 9, 20);
            c.sprite(T + "gold_trim").cylinder(2, ex, ey, 2 * B, 0.65f * B, 10, 14);
            c.glow(false);
            for (int s2 = -1; s2 <= 1; s2 += 2) {
                ps.pushPose();
                ps.translate(ex / 16f, ey / 16f, (2 * B + s2 * 5.4f) / 16f);
                ps.mulPose(Axis.YP.rotationDegrees(s2 > 0 ? 0 : 180));
                float sc = 34f / 9f / 16f;
                ps.scale(sc, -sc, sc);
                font.drawInBatch("$", -font.width("$") / 2f, -4.5f, 0xFF2A1200, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, FULL);
                ps.popPose();
            }
            c.pop();
        }
        // crown: rays + diamonds
        for (int i = -6; i <= 6; i++) {
            float h = (i % 2 == 0 ? 2.5f : 1.4f) * B * (1 - Math.abs(i) * 0.06f);
            boolean on = ((gt / 3 + Math.abs(i)) % 6) < 3;
            c.sprite(T + "gold_trim").box(cx + i * 2.6f * B - 3, y1 + 6, 2 * B - 3, cx + i * 2.6f * B + 3, y1 + 6 + h, 2 * B + 3);
            c.sprite(T + "bulb").tint(on ? 0xFFFFFFFF : 0xFFFFC040).glow(true);
            c.box(cx + i * 2.6f * B - 5, y1 + 6 + h, 2 * B - 5, cx + i * 2.6f * B + 5, y1 + 6 + h + 10, 2 * B + 5).glow(false).noTint();
        }
        // lower marquee arrows
        for (int i = 0; i < 24; i++) {
            float x = cx - hw + 20 + i * ((2 * hw - 40) / 23f);
            boolean on = (i + gt / 3) % 4 < 2;
            c.sprite(T + "led_amber").tint(on ? 0xFFFFFFFF : 0xFF4A2A00).glow(on).box(x - 6, y0 + 12, 2.5f * B + 1, x + 6, y0 + 20, 2.5f * B + 3, 8);
            c.glow(false).noTint();
        }
        c.glow(false).noTint();
    }

    void bulb(RenderCtx c, float x, float y, float z, int idx, long gt, int dir) {
        if (far && (idx & 3) != 0) return;
        boolean on = ((idx - gt / 2) & 3) < 2;
        c.sprite(T + "bulb").tint(on ? ((idx & 1) == 0 ? 0xFFFFFFFF : 0xFFFFE070) : 0xFF6A4A10).glow(on);
        c.box(x - 2.2f, y - 2.2f, z - 2, x + 2.2f, y + 2.2f, z + 2.4f);
        c.glow(false).noTint();
    }

    /** Hanging progressive-jackpot display, visible from both sides. */
    void jackpot(RenderCtx c, float now) {
        long gt = (long) now;
        float cx = 8, W = 40, H = 16;
        c.sprite(T + "gold_trim");
        c.box(cx - W - 3, 4, 5, cx + W + 3, 4 + H * 2 + 6, 11);
        c.sprite(T + "black_gloss").box(cx - W, 7, 4.5f, cx + W, 4 + H * 2 + 3, 11.5f);
        for (int i = 0; i <= 14; i++) {
            float x = cx - W - 1 + (2 * W + 2) * i / 14f;
            boolean on = ((i - gt / 2) & 3) < 2;
            for (int side : new int[]{0, 1}) {
                c.sprite(T + "bulb").tint(on ? 0xFFFFFFFF : 0xFF6A4A10).glow(on);
                c.box(x - 1.3f, 4 + H * 2 + 3.5f, side == 0 ? 11.3f : 4.7f, x + 1.3f, 4 + H * 2 + 6, side == 0 ? 11.8f : 5.2f);
                c.box(x - 1.3f, 5, side == 0 ? 11.3f : 4.7f, x + 1.3f, 7.5f, side == 0 ? 11.8f : 5.2f);
            }
        }
        c.glow(false).noTint();
        String amt = "$" + net.indcomplex.casino.Chips.fmt(CasinoClient.jackpot);
        for (int side : new int[]{0, 1}) {
            ps.pushPose();
            if (side == 1) { ps.translate(1f, 0, 1f); ps.mulPose(Axis.YP.rotationDegrees(180)); }
            text(Component.literal("PROGRESSIVE JACKPOT").withStyle(ChatFormatting.BOLD), cx, 4 + H * 2 - 3, 12.2f, 9f, ((gt / 6) & 1) == 0 ? 0xFFFF3040 : 0xFFFFA0A8);
            text(Component.literal(amt).withStyle(ChatFormatting.BOLD), cx, 4 + H * 2 - 17, 12.2f, 15f, mix(0xFFFFC030, 0xFFFFFFFF, 0.5f + 0.5f * (float) Math.sin(now * 0.25)));
            ps.popPose();
        }
    }
}
