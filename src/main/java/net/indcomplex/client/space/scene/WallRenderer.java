/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.scene;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.space.*;
import net.indcomplex.space.console.WallBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The wall panel: status card and ground track. The lower left panel of a group (up to 4 x 3) draws the whole picture. */
public class WallRenderer implements BlockEntityRenderer<WallBlock.Entity> {
    private static final int PX = 64, FULL = 0xF000F0;

    public WallRenderer(BlockEntityRendererProvider.Context c) {}

    private static boolean screen(Level lv, BlockPos p, Direction facing) {
        BlockState s = lv.getBlockState(p);
        return s.getBlock() instanceof WallBlock && s.getValue(WallBlock.FACING) == facing;
    }

    @Override public AABB getRenderBoundingBox(WallBlock.Entity be) { return new AABB(be.getBlockPos()).inflate(4); }

    @Override public void render(WallBlock.Entity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level lv = be.getLevel();
        if (lv == null || !(be.getBlockState().getBlock() instanceof WallBlock)) return;
        BlockPos at = be.getBlockPos();
        Direction facing = be.getBlockState().getValue(WallBlock.FACING), right = facing.getCounterClockWise();
        int left = 0, below = 0;
        while (left < 32 && screen(lv, at.relative(right, -left - 1), facing)) left++;
        while (below < 32 && screen(lv, at.below(below + 1), facing)) below++;
        if (left % 4 != 0 || below % 3 != 0) return;
        int wide = 1, tall = 1;
        while (wide < 4 && screen(lv, at.relative(right, wide), facing)) wide++;
        grow:
        while (tall < 3) {
            for (int i = 0; i < wide; i++) if (!screen(lv, at.relative(right, i).above(tall), facing)) break grow;
            tall++;
        }

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(-0.5, -0.5 + tall, -0.5 + 3 / 16.0 + 0.004);
        pose.scale(1f / PX, -1f / PX, 1f / PX);
        picture(at, wide * PX, tall * PX, pose, buffers);
        pose.popPose();
    }

    private void picture(BlockPos at, int w, int h, PoseStack pose, MultiBufferSource buffers) {
        SiteRec me = SpaceClient.PIECES.get(at);
        String owner = me == null ? "" : me.owner();
        long now = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
        List<Flight> mine = new ArrayList<>();
        for (Flight f : SpaceClient.FLIGHTS.values()) if (f.owner.equals(owner)) mine.add(f);

        List<String> lines = new ArrayList<>();
        Flight live = mine.isEmpty() ? null : mine.get(0);
        if (owner.isEmpty()) lines.add("Put this on your own land.");
        else if (live != null) {
            MissionProfile p = Profiles.get(live.profile);
            double t = SpaceClient.time(live, 0);
            lines.add("LAUNCH " + clock(t));
            if (p != null) {
                String event = "Countdown";
                for (MissionProfile.Event e : p.events(live)) if (e.tick() <= t) event = e.label();
                lines.add(event);
                Pose q = p.poseAt(live, 0, t);
                lines.add(String.format(Locale.ROOT, "%.0f m/s", q.speedMs()));
                lines.add(q.altM() < 1000 ? String.format(Locale.ROOT, "%.0f m up", q.altM()) : String.format(Locale.ROOT, "%.1f km up", q.altM() / 1000));
            }
        } else {
            lines.add("NO LAUNCH");
            for (Vehicle v : SpaceClient.VEHICLES.values()) {
                if (lines.size() >= 5 || !v.owner.equals(owner)) continue;
                String n = v.name.isEmpty() ? (Kits.HERON.equals(v.type) ? "Heron" : "Cricket") : v.name;
                lines.add(n + ": " + v.state.name().toLowerCase(Locale.ROOT).replace('_', ' '));
            }
            if (lines.size() == 1) lines.add("No rocket yet.");
        }

        fill(pose, buffers, 1, 1, w - 1, h - 1, 0, 0xFF07121C);
        fill(pose, buffers, 1, 1, w - 1, 9, 0.1f, 0xFF12486B);
        text(pose, buffers, "FLIGHT STATUS", 3, 2, w - 6, 0xFFFFFFFF);
        Font font = Minecraft.getInstance().font;
        boolean sideBySide = w >= h * 2 && w >= 128;
        int textW = sideBySide ? Math.min(w / 2, 90) : w - 6;
        int y = 12;
        for (String s : lines) {
            if (y + font.lineHeight > h - 2) break;
            y = text(pose, buffers, s, 3, y, textW, 0xFFBFE6FF);
        }
        int mx = sideBySide ? textW + 6 : 3, my = sideBySide ? 12 : y + 2;
        int mw = w - mx - 3, mh = Math.min(h - my - 3, mw / 2);
        if (mh >= 14) MapArt.draw(new MapArt.Painter() {
            private float z = 0.1f;
            @Override public void fill(float x0, float y0, float x1, float y1, int argb) {
                // later shapes sit a hair in front so they never flicker
                z = Math.min(0.6f, z + 0.0006f);
                WallRenderer.fill(pose, buffers, x0, y0, x1, y1, z, argb);
            }
        }, mx, my, mw, mh, mine, now);
    }

    private static String clock(double t) {
        long s = (long) Math.floor(t / 20.0);
        long a = Math.abs(s);
        return (s < 0 ? "T-" : "T+") + String.format(Locale.ROOT, "%02d:%02d", a / 60, a % 60);
    }

    /** One line, shrunk if it is too wide. Returns the y of the next line. */
    private static int text(PoseStack pose, MultiBufferSource buffers, String s, int x, int y, int max, int colour) {
        Font font = Minecraft.getInstance().font;
        float k = Math.min(1f, max / (float) Math.max(1, font.width(s)));
        pose.pushPose();
        pose.translate(x, y, 0.8f);
        pose.scale(k, k, 1);
        font.drawInBatch(s, 0, 0, colour, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, FULL);
        pose.popPose();
        return y + 9;
    }

    private static void fill(PoseStack pose, MultiBufferSource buffers, float x0, float y0, float x1, float y1, float z, int argb) {
        VertexConsumer v = buffers.getBuffer(RenderType.textBackground());
        Matrix4f m = pose.last().pose();
        v.addVertex(m, x0, y0, z).setColor(argb).setLight(FULL);
        v.addVertex(m, x0, y1, z).setColor(argb).setLight(FULL);
        v.addVertex(m, x1, y1, z).setColor(argb).setLight(FULL);
        v.addVertex(m, x1, y0, z).setColor(argb).setLight(FULL);
    }
}
