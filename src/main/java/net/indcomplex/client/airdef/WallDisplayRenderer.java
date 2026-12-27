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
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.indcomplex.airdef.AirDef;
import net.indcomplex.airdef.AirTypes;
import net.indcomplex.airdef.WallDisplayBE;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class WallDisplayRenderer implements BlockEntityRenderer<WallDisplayBE> {
    private static final int DOTS = 64, W = 13 * DOTS * 2 / 3, H = 4 * DOTS, IN = 12, MAP = W * 5 / 8;
    private static final float BIG = 1.5f;
    private static final int DARK = 0xFF07090C, BG = 0xFF05100C, BAR = 0xFF0A1A14, TEXT = 0xFFD5F5E3, GOOD = 0xFF4DF09A, DIM = 0xFF6FA58A, BAD = 0xFFFF6B5E, WARN = 0xFFFBBF24;
    private static final int[] COLOR = {0xFF4ADE80, 0xFFE5E7EB, 0xFFFACC15, 0xFFF87171, 0xFFFF3B3B};
    private static final int CELLS = 48;
    private final Font font;
    private static final class Ground { long made; int r; final List<int[]> runs = new ArrayList<>(); }
    private final Map<WallDisplayBE, Ground> grounds = new WeakHashMap<>();

    public WallDisplayRenderer(BlockEntityRendererProvider.Context ctx) { font = ctx.getFont(); }

    @Override public void render(WallDisplayBE be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
        if (be.getLevel() == null || !be.getBlockState().hasProperty(HorizontalDirectionalBlock.FACING)) return;
        Direction f = be.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        pose.pushPose();
        RenderCtx r = new RenderCtx(pose, buf, LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(f).above()));
        AirDefModels.toFront(r, be.getBlockState());
        AirDefModels.wallFrame(r, !be.view.contains("off") && be.view.contains("r"));
        pose.translate(-6.5, 6, AirDefModels.WALL_Z / 16f + 0.004);
        pose.scale(BIG / DOTS, -BIG / DOTS, 1f / DOTS);
        Matrix4f m = pose.last().pose();
        CompoundTag v = be.view;
        boolean dark = v.contains("off") || !v.contains("r");
        rect(buf, m, IN, IN, W - IN, H - IN, 0, dark ? DARK : BG);
        if (dark) {
            String why = v.getString("off");
            if (!why.isEmpty()) text(buf, m, why, (W - font.width(why) * 2.4f) / 2, H / 2f - 10, 2.4f, DIM);
        } else {
            picture(be, buf, m, v);
            side(buf, m, v);
        }
        pose.popPose();
    }

    private void picture(WallDisplayBE be, MultiBufferSource buf, Matrix4f m, CompoundTag v) {
        int r = Math.max(50, v.getInt("r")), x0 = IN, y0 = IN, x1 = MAP - 4, y1 = H - IN;
        float cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f, s = (y1 - y0) / 2f / r;
        Ground g = ground(be, r);
        float cell = 2f * r / CELLS * s;
        for (int[] run : g.runs) rect(buf, m, cx - r * s + run[0] * cell, cy - r * s + run[1] * cell, cx - r * s + run[2] * cell, cy - r * s + (run[1] + 1) * cell, 0.2f, run[3]);
        for (int i = 1; i <= 2; i++) ring(buf, m, cx, cy, r * s * i / 2, 0, Float.NaN, 0xFF1D5A3E, x0, y0, x1, y1);
        ListTag units = v.getList("units", Tag.TAG_COMPOUND);
        for (Tag t : units) {
            CompoundTag u = (CompoundTag) t;
            int[] d = u.getIntArray("d");
            AirTypes.Unit kind = AirTypes.at(AirTypes.Unit.values(), u.getInt("u"));
            float ux = cx + d[0] * s, uy = cy + d[1] * s;
            boolean on = working(u);
            if (kind.radar()) {
                int rng = kind == AirTypes.Unit.STATION ? net.indcomplex.airdef.RadarStation.RANGE : kind == AirTypes.Unit.ARRAY ? AirDef.ARRAY_RANGE : kind == AirTypes.Unit.STOLB_RADAR ? AirDef.STOLB_RADAR_RANGE : AirDef.DISH_RANGE;
                ring(buf, m, ux, uy, rng * s, u.getInt("f"), AirTypes.half(kind, u.getInt("x")), on ? 0xFF2FA574 : 0xFF3A4440, x0, y0, x1, y1);
            }
            if (inside(ux, uy, 4, x0, y0, x1, y1)) rect(buf, m, ux - 4, uy - 4, ux + 4, uy + 4, 0.7f, !on ? 0xFF6B7280 : kind.radar() ? 0xFF38BDF8 : 0xFFFB923C);
        }
        int[] dots = v.getIntArray("dots");
        for (int i = 0; i + 3 < dots.length; i += 4) {
            float dx = cx + dots[i] * s, dy = cy + dots[i + 1] * s;
            if (!inside(dx, dy, 7, x0, y0, x1, y1)) continue;
            boolean old = dots[i + 2] >= 8;
            int c = COLOR[dots[i + 2] % 8 % 5];
            if (dots[i + 2] == AirTypes.Side.MISSILE.ordinal() && System.currentTimeMillis() / 300 % 2 == 0) continue;
            rect(buf, m, dx - 6, dy - 6, dx + 6, dy + 6, 0.9f, c);
            if (old) rect(buf, m, dx - 4, dy - 4, dx + 4, dy + 4, 1.0f, BG);
        }
    }

    private static boolean working(CompoundTag u) { AirTypes.State s = AirTypes.at(AirTypes.State.values(), u.getInt("s")); return s == AirTypes.State.READY || s == AirTypes.State.RELOADING || s == AirTypes.State.COOLING; }
    private static boolean inside(float x, float y, float r, int x0, int y0, int x1, int y1) { return x - r >= x0 && x + r <= x1 && y - r >= y0 && y + r <= y1; }

    private void side(MultiBufferSource buf, Matrix4f m, CompoundTag v) {
        int x = MAP + 4, w = W - IN - x;
        int[] dots = v.getIntArray("dots");
        int bad = 0;
        for (int i = 0; i + 3 < dots.length; i += 4) if (dots[i + 2] == AirTypes.Side.ENEMY.ordinal() || dots[i + 2] == AirTypes.Side.MISSILE.ordinal()) bad++;
        rect(buf, m, x, IN, W - IN, IN + 26, 0.3f, bad > 0 ? BAD : BAR);
        fit(buf, m, bad > 0 ? bad + (bad == 1 ? " THREAT" : " THREATS") : dots.length == 0 ? "SKY CLEAR" : "NO THREAT", x + 5, IN + 5, 2f, w - 10, bad > 0 ? BG : GOOD);
        ListTag units = v.getList("units", Tag.TAG_COMPOUND);
        float y = IN + 32;
        if (units.isEmpty()) { fit(buf, m, "No radar yet", x + 5, y, 1.6f, w - 10, DIM); fit(buf, m, "Buy one at a station", x + 5, y + 18, 1.4f, w - 10, DIM); }
        int room = 8;
        for (int i = 0; i < Math.min(units.size(), units.size() > room ? room - 1 : room); i++) {
            CompoundTag u = units.getCompound(i);
            AirTypes.State s = AirTypes.at(AirTypes.State.values(), u.getInt("s"));
            boolean radar = AirTypes.at(AirTypes.Unit.values(), u.getInt("u")).radar();
            String state = switch (s) { case READY -> radar ? "OK" : "Ready"; case NO_POWER -> "No power"; case NO_RADAR -> "No radar"; case EMPTY -> "Empty"; case RELOADING -> "Loading"; case COOLING -> "Wait"; case OFF -> "Off"; case ASLEEP -> "Asleep"; case NO_CREW -> "No crew"; };
            int c = s == AirTypes.State.READY ? GOOD : s == AirTypes.State.RELOADING || s == AirTypes.State.COOLING ? WARN : s == AirTypes.State.OFF || s == AirTypes.State.ASLEEP ? DIM : BAD;
            if (i % 2 == 0) rect(buf, m, x, y - 3, W - IN, y + 17, 0.2f, BAR);
            float sw = font.width(state) * 1.5f;
            text(buf, m, state, W - IN - 5 - sw, y, 1.5f, c);
            fit(buf, m, u.getString("n") + (radar ? "" : " " + u.getInt("r") + "/" + u.getInt("x")), x + 5, y, 1.5f, w - 16 - sw, TEXT);
            y += 20;
        }
        if (units.size() > room) fit(buf, m, "and " + (units.size() - room + 1) + " more", x + 5, y, 1.5f, w - 10, DIM);
        fit(buf, m, v.getBoolean("quiet") ? "Alarm: off" : "Alarm: on", x + 5, H - IN - 17, 1.5f, w - 10, v.getBoolean("quiet") ? WARN : DIM);
    }

    /** The ground as runs of one colour, from the chunks this game already holds; the rest stays dark. Looked at again every 10 seconds. */
    private Ground ground(WallDisplayBE be, int r) {
        Level l = be.getLevel();
        Ground g = grounds.computeIfAbsent(be, k -> new Ground());
        if (g.r == r && l.getGameTime() - g.made < 200) return g;
        g.r = r; g.made = l.getGameTime(); g.runs.clear();
        BlockPos o = be.getBlockPos();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = 0; z < CELLS; z++) {
            int from = 0, was = 0;
            for (int x = 0; x <= CELLS; x++) {
                int c = 0;
                if (x < CELLS) {
                    int bx = o.getX() - r + (2 * x + 1) * r / CELLS, bz = o.getZ() - r + (2 * z + 1) * r / CELLS;
                    if (l.getChunkSource().hasChunk(bx >> 4, bz >> 4)) {
                        int y = l.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) - 1;
                        MapColor k = l.getBlockState(p.set(bx, y, bz)).getMapColor(l, p);
                        c = k == MapColor.WATER ? 0xFF14405E : k == MapColor.GRASS || k == MapColor.PLANT ? 0xFF10351F : 0xFF22503A;
                    }
                }
                if (c != was) { if (was != 0) g.runs.add(new int[]{from, z, x, was}); was = c; from = x; }
            }
        }
        return g;
    }

    private static void ring(MultiBufferSource buf, Matrix4f m, float x, float y, float r, float yaw, float half, int c, int x0, int y0, int x1, int y1) {
        boolean all = Float.isNaN(half) || Float.isNaN(yaw);
        double from = all ? 0 : yaw - half, span = all ? 360 : 2 * half;
        int n = all ? 72 : 30;
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(from + span * i / n);
            float px = x - (float) Math.sin(a) * r, py = y + (float) Math.cos(a) * r;
            if (inside(px, py, 1.5f, x0, y0, x1, y1)) rect(buf, m, px - 1.5f, py - 1.5f, px + 1.5f, py + 1.5f, 0.5f, c);
        }
        if (!all) for (int e = 0; e < 2; e++) for (int i = 1; i < 30; i++) {
            double a = Math.toRadians(from + span * e);
            float px = x - (float) Math.sin(a) * r * i / 30, py = y + (float) Math.cos(a) * r * i / 30;
            if (inside(px, py, 1, x0, y0, x1, y1)) rect(buf, m, px - 1, py - 1, px + 1, py + 1, 0.5f, c);
        }
    }

    private void fit(MultiBufferSource buf, Matrix4f m, String s, float x, float y, float k, float w, int c) { text(buf, m, s, x, y, Math.min(k, w / Math.max(1, font.width(s))), c); }
    private void text(MultiBufferSource buf, Matrix4f m, String s, float x, float y, float k, int c) {
        font.drawInBatch(s, 0, 0, c, false, new Matrix4f(m).translate(x, y, 1.2f).scale(k, k, 1), buf, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
    }
    private static void rect(MultiBufferSource buf, Matrix4f m, float x0, float y0, float x1, float y1, float z, int c) {
        VertexConsumer v = buf.getBuffer(RenderType.textBackground());
        v.addVertex(m, x0, y0, z).setColor(c).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x0, y1, z).setColor(c).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x1, y1, z).setColor(c).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x1, y0, z).setColor(c).setLight(LightTexture.FULL_BRIGHT);
    }

    @Override public AABB getRenderBoundingBox(WallDisplayBE be) { return new AABB(be.getBlockPos()).expandTowards(13, 6, 13); }
    @Override public int getViewDistance() { return 48; }
}
