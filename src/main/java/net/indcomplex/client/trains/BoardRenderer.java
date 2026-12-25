/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.trains;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.rail.Boards;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** The departure board: amber/green/red letters, full bright, drawn in front of the dark panel (13 x 5 blocks). Readable from about 25 blocks. */
public class BoardRenderer implements BlockEntityRenderer<Boards.BoardEntity> {
    static final int AMBER = 0xFFFFB000, GREEN = 0xFF4DFF88, RED = 0xFFFF5A4A, WHITE = 0xFFE8F0FF, DIM = 0xFF9A7A20;
    private final Font font;
    public BoardRenderer(BlockEntityRendererProvider.Context ctx) { font = ctx.getFont(); }

    @Override public int getViewDistance() { return 96; }
    @Override public boolean shouldRenderOffScreen(Boards.BoardEntity be) { return true; }
    @Override public AABB getRenderBoundingBox(Boards.BoardEntity be) { return new AABB(be.getBlockPos()).inflate(8, 4, 8); }

    @Override
    public void render(Boards.BoardEntity be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
        if (be.getLevel() == null) return;
        Direction f = be.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-f.toYRot()));
        // front face of the board block is +z now; the panel is 13 wide and 5 tall around the block's centre
        float s = 0.045f;
        pose.translate(0, 0, 0.5 + 0.02);
        pose.scale(s, -s, s);
        long dt = be.getLevel().getDayTime();
        int mins = (int) (((dt % 24000) * 0.06 + 360) % 1440);
        String clk = String.format("%02d:%02d", mins / 60, mins % 60);
        float left = -140f, top = -2.5f / s + 1f;      // panel half width 6.5 blocks = 144 px
        Matrix4f m = pose.last().pose();
        int FB = LightTexture.FULL_BRIGHT;
        String title = be.name.isEmpty() ? "DEPARTURES" : be.name.toUpperCase();
        font.drawInBatch(title, left, top, AMBER, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
        font.drawInBatch(clk, 140 - font.width(clk) * 1.6f / 1.6f, top, WHITE, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
        float y = top + 12;
        font.drawInBatch("TIME", left, y, DIM, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
        font.drawInBatch("DESTINATION", left + 40, y, DIM, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
        font.drawInBatch("PLAT", left + 150, y, DIM, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
        font.drawInBatch("STATUS", left + 182, y, DIM, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
        y += 13;
        for (String row : be.rows) {
            String[] p = row.split("\\|");
            if (p.length < 5) continue;
            int col = switch (p[4]) { case "1" -> GREEN; case "2" -> RED; default -> AMBER; };
            boolean fr = p.length > 5 && p[5].equals("1");
            font.drawInBatch(p[0], left, y, AMBER, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
            String dest = (fr ? "[F] " : "") + p[1];
            if (dest.length() > 18) dest = dest.substring(0, 18);
            font.drawInBatch(dest, left + 40, y, WHITE, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
            font.drawInBatch(p[2], left + 156, y, AMBER, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
            font.drawInBatch(p[3], left + 182, y, col, false, m, buf, Font.DisplayMode.NORMAL, 0, FB);
            y += 12;
        }
        pose.popPose();
    }
}
