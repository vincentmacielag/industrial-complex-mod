/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.command;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.indcomplex.command.CommandMap;
import net.indcomplex.command.VideoWallBE;
import net.indcomplex.command.VideoWallBlock;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Draws the site's status and map across a rectangle of wall panels. 96 dots to a block. */
public class VideoWallRenderer implements BlockEntityRenderer<VideoWallBE> {
    private static final int DOTS = 96, BG = 0xFF05100C, BAR = 0xFF0A1A14, TEXT = 0xFFD5F5E3, GOOD = 0xFF4DF09A, DIM = 0xFF6FA58A, BAD = 0xFFFF6B5E;
    private final Font font;

    public VideoWallRenderer(BlockEntityRendererProvider.Context ctx) { font = ctx.getFont(); }

    @Override public void render(VideoWallBE be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
        int[] size = be.picture();
        if (size == null) return;
        int w = size[0] * DOTS, h = size[1] * DOTS;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-be.getBlockState().getValue(VideoWallBlock.FACING).toYRot()));
        pose.translate(-0.5, -0.5 + size[1], -0.5 + 3 / 16f + 0.004);
        pose.scale(1f / DOTS, -1f / DOTS, 1f / DOTS);
        Matrix4f m = pose.last().pose();
        CompoundTag v = be.view;
        rect(buf, m, 2, 2, w - 2, h - 2, 0, BG);
        if (v.contains("off") || !v.contains("title")) {
            String why = v.contains("off") ? v.getString("off") : "Starting";
            // as large as the picture allows, up to three times, with what to do when nobody has set the panel yet
            java.util.List<String> say = why.equals("Not set to a console") ? java.util.List.of(why, "Right-click your console with a Network Key, then this panel") : java.util.List.of(why);
            float k = Math.max(1f, Math.min(3f, (w - 8) / 110f));
            java.util.List<net.minecraft.util.FormattedCharSequence> rows = new java.util.ArrayList<>();
            for (String one : say) rows.addAll(font.split(net.minecraft.network.chat.Component.literal(one), (int) ((w - 8) / k)));
            float ty = Math.max(3, (h - rows.size() * 10 * k) / 2f);
            Matrix4f big = new Matrix4f(m).translate(0, 0, 1f).scale(k, k, 1);
            for (var row : rows) {
                if (ty + 9 * k > h - 2) break;
                font.drawInBatch(row, (w - font.width(row) * k) / 2f / k, ty / k, DIM, false, big, buf, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
                ty += 10 * k;
            }
            pose.popPose();
            return;
        }
        boolean locked = v.getBoolean("locked");
        String title = v.getString("title");
        CompoundTag map = v.getCompound("map");
        if (size[0] < 2 && size[1] < 2) {
            int bar = head(buf, m, locked ? "LOCKDOWN" : shortName(title), w, 2f, locked);
            map(be, buf, m, map, 4, bar + 3, w - 8, h - bar - 7);
            pose.popPose();
            return;
        }
        int bar = head(buf, m, locked ? "LOCKDOWN" : title, w, Math.min(2.6f, h / 80f), locked);
        List<Row> rows = rows(v.getList("lines", Tag.TAG_STRING), map, locked);
        int top = bar + 4;
        if (size[0] >= 2) {
            int colW = (int) (w * 0.66f);
            stats(buf, m, rows, 6, top, colW - 10, h - top - 3);
            int mx = colW + 4, mw = w - mx - 6, mh = Math.min(mw, h - top - 4);
            List<Integer> kinds = kinds(map);
            // the legend takes what is left under the map, and at least four entries of it
            float lk = Math.max(1f, Math.min(2f, mw / 66f));
            int room = Math.min(kinds.size(), 5) * (int) (10 * lk);
            mh = Math.max(40, Math.min(mh, h - top - 6 - room));
            map(be, buf, m, map, mx, top, mw, mh);
            float ly = top + mh + 3;
            for (int t : kinds) {
                if (ly + 8 * lk > h - 2) break;
                rect(buf, m, mx, ly + 1, mx + 6 * lk, ly + 1 + 6 * lk, 0.6f, CommandMap.COLORS[t]);
                big(buf, m, LEGEND[t], mx + 8 * lk, ly, lk, TEXT);
                ly += 10 * lk;
            }
        } else {
            int half = (h - top) / 2;
            stats(buf, m, rows, 4, top, w - 8, half);
            map(be, buf, m, map, 4, top + half + 2, w - 8, h - top - half - 6);
        }
        pose.popPose();
    }

    private static final String[] LEGEND = {"Console", "Machine", "Power", "Robot", "Guard", "Gun", "Door", "Siren"};
    private record Row(String label, String value, int color) {}

    private static String shortName(String title) {
        int at = title.lastIndexOf(" at ");
        return at > 0 ? title.substring(0, at) : title;
    }

    private int head(MultiBufferSource buf, Matrix4f m, String s, int w, float want, boolean locked) {
        float k = Math.max(1f, Math.min(want, (w - 12f) / Math.max(1, font.width(s))));
        int end = 6 + (int) (10 * k);
        rect(buf, m, 2, 2, w - 2, end, 0.3f, locked ? BAD : BAR);
        String say = fit(s, (int) ((w - 12) / k));
        big(buf, m, say, (w - font.width(say) * k) / 2f, 5, k, locked ? BG : GOOD);
        return end;
    }

    /** The lines the server sent, as name and value, plus the linked doors counted off the map. */
    private static List<Row> rows(ListTag lines, CompoundTag map, boolean locked) {
        List<Row> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.getString(i);
            int c = line.indexOf(": ");
            if (c < 0) continue;
            String key = line.substring(0, c), val = line.substring(c + 2);
            switch (key) {
                case "Power" -> {
                    boolean town = val.contains("town power"), none = val.startsWith("0 ");
                    out.add(new Row("Power", town ? "Town" : val.substring(0, Math.max(0, val.indexOf(' '))) + " gen", none && !town ? BAD : GOOD));
                }
                case "Machines" -> {
                    String[] p = val.split(" ");
                    boolean still = p.length > 2 && p[0].equals("0") && !p[2].equals("0");
                    out.add(new Row("Machines", p.length > 2 ? p[0] + "/" + p[2] : val, still ? BAD : TEXT));
                }
                case "Open orders" -> out.add(new Row("Orders", val, TEXT));
                case "Guards here" -> out.add(new Row("Guards", val, TEXT));
                case "Sentries and guns" -> out.add(new Row("Sentries", val, TEXT));
                default -> out.add(new Row(key, val, TEXT));
            }
        }
        int doors = 0;
        int[] points = map.getIntArray("points");
        for (int i = 0; i + 2 < points.length; i += 3) if (points[i + 2] == CommandMap.DOOR) doors++;
        out.add(new Row("Doors", locked ? "LOCKED" : Integer.toString(doors), locked ? BAD : TEXT));
        return out;
    }

    /** Names on the left, values on the right, spread over the whole height. */
    private void stats(MultiBufferSource buf, Matrix4f m, List<Row> rows, int x, int y, int w, int h) {
        if (rows.isEmpty()) return;
        int widest = 1;
        for (Row r : rows) widest = Math.max(widest, font.width(r.label()) + 5 + font.width(r.value()));
        float k = Math.max(1f, Math.min(Math.min(3.4f, (float) w / widest), h / (rows.size() * 9.5f)));
        if (k < 1.6f && w >= 1.6f * widest) k = 1.6f;   // a wall one block high shows fewer lines, not smaller ones
        int fits = Math.max(1, Math.min(rows.size(), (int) ((h + 1.5f * k) / (9.5f * k))));
        float step = Math.min((float) h / fits, 16 * k);
        for (int i = 0; i < fits; i++) {
            Row r = rows.get(i);
            float ry = y + i * step + Math.max(0, (step - 8 * k) / 2);
            if (i % 2 == 0) rect(buf, m, x - 3, y + i * step, x + w + 3, y + (i + 1) * step, 0.2f, BAR);
            big(buf, m, r.label(), x, ry, k, DIM);
            big(buf, m, r.value(), x + w - font.width(r.value()) * k, ry, k, r.color());
        }
    }

    private static List<Integer> kinds(CompoundTag map) {
        int[] points = map.getIntArray("points");
        boolean[] seen = new boolean[LEGEND.length];
        for (int i = 0; i + 2 < points.length; i += 3) seen[points[i + 2]] = true;
        List<Integer> out = new ArrayList<>();
        // what somebody looks for first
        for (int t : new int[]{CommandMap.GUARD, CommandMap.DOOR, CommandMap.DEFENCE, CommandMap.MACHINE, CommandMap.CONSOLE, CommandMap.ROBOT, CommandMap.SIREN, CommandMap.GENERATOR})
            if (seen[t]) out.add(t);
        return out;
    }

    /** The ground of the site as runs of one colour, worked out from the chunks this game already holds. */
    private static final class Ground {
        long made;
        String key;
        final List<int[]> runs = new ArrayList<>();   // {x0, z0, x1, colour}, in blocks from the corner of the picture
    }
    private final Map<VideoWallBE, Ground> grounds = new WeakHashMap<>();

    private Ground ground(VideoWallBE be, int[] b, int[] boxes) {
        net.minecraft.world.level.Level level = be.getLevel();
        Ground g = grounds.computeIfAbsent(be, x -> new Ground());
        String key = java.util.Arrays.toString(boxes);
        if (key.equals(g.key) && level.getGameTime() - g.made < 200) return g;
        g.key = key; g.made = level.getGameTime(); g.runs.clear();
        int bw = b[2] - b[0] + 1, bh = b[3] - b[1] + 1;
        int step = Math.max(1, (Math.max(bw, bh) + 39) / 40), nx = (bw + step - 1) / step, nz = (bh + step - 1) / step;
        int[] top = new int[nx * nz], kind = new int[nx * nz];
        Map<Integer, Integer> count = new HashMap<>();
        net.minecraft.core.BlockPos.MutableBlockPos p = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int cz = 0; cz < nz; cz++)
            for (int cx = 0; cx < nx; cx++) {
                int x = b[0] + cx * step + step / 2, z = b[1] + cz * step + step / 2, i = cz * nx + cx;
                if (!inside(boxes, x, z) || !level.hasChunk(x >> 4, z >> 4)) continue;
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                var colour = level.getBlockState(p.set(x, y, z)).getMapColor(level, p);
                top[i] = y;
                kind[i] = colour == MapColor.WATER ? 3 : colour == MapColor.GRASS || colour == MapColor.PLANT ? 1 : 2;
                count.merge(y, 1, Integer::sum);
            }
        int floor = 0, most = 0;
        for (var e : count.entrySet()) if (e.getValue() > most) { most = e.getValue(); floor = e.getKey(); }
        for (int cz = 0; cz < nz; cz++) {
            int from = 0, was = 0;
            for (int cx = 0; cx <= nx; cx++) {
                int colour = 0;
                if (cx < nx) {
                    int i = cz * nx + cx, up = top[i] - floor;
                    if (kind[i] == 3) colour = 0xFF14405E;
                    else if (kind[i] != 0) colour = up >= 3 ? 0xFF63C08A : up >= 1 ? 0xFF35855A : kind[i] == 1 ? 0xFF10351F : 0xFF22503A;
                }
                if (colour != was) {
                    if (was != 0) g.runs.add(new int[]{from * step, cz * step, Math.min(bw, cx * step), was});
                    was = colour; from = cx;
                }
            }
        }
        return g;
    }

    private static boolean inside(int[] boxes, int x, int z) {
        for (int i = 0; i + 3 < boxes.length; i += 4)
            if (x >= boxes[i] && z >= boxes[i + 1] && x <= boxes[i + 2] && z <= boxes[i + 3]) return true;
        return false;
    }

    private void map(VideoWallBE be, MultiBufferSource buf, Matrix4f m, CompoundTag map, int x, int y, int w, int h) {
        int[] b = map.getIntArray("bounds"), boxes = map.getIntArray("boxes"), points = map.getIntArray("points");
        if (b.length < 4 || w < 12 || h < 12) return;
        int bw = Math.max(1, b[2] - b[0] + 1), bh = Math.max(1, b[3] - b[1] + 1);
        float s = Math.min((float) w / bw, (float) h / bh);
        float ox = x + (w - bw * s) / 2, oy = y + (h - bh * s) / 2;
        Ground g = ground(be, b, boxes);
        int step = Math.max(1, (Math.max(bw, bh) + 39) / 40);
        for (int[] r : g.runs)
            rect(buf, m, ox + r[0] * s, oy + r[1] * s, ox + r[2] * s, oy + Math.min(bh, r[1] + step) * s, 0.3f, r[3]);
        for (int i = 0; i + 3 < boxes.length; i += 4) {
            float ax = ox + (boxes[i] - b[0]) * s, ay = oy + (boxes[i + 1] - b[1]) * s;
            float bx = ox + (boxes[i + 2] + 1 - b[0]) * s, by = oy + (boxes[i + 3] + 1 - b[1]) * s;
            rect(buf, m, ax, ay, bx, ay + 1.5f, 0.5f, GOOD);
            rect(buf, m, ax, by - 1.5f, bx, by, 0.5f, GOOD);
            rect(buf, m, ax, ay, ax + 1.5f, by, 0.5f, GOOD);
            rect(buf, m, bx - 1.5f, ay, bx, by, 0.5f, GOOD);
        }
        float r = Math.max(3f, Math.min(6f, w / 30f));
        for (int i = points.length - 3; i >= 0; i -= 3) {
            float cx = ox + (points[i] + 0.5f - b[0]) * s, cy = oy + (points[i + 1] + 0.5f - b[1]) * s;
            rect(buf, m, cx - r - 1, cy - r - 1, cx + r + 1, cy + r + 1, 0.6f, BG);
            rect(buf, m, cx - r, cy - r, cx + r, cy + r, 0.8f, CommandMap.COLORS[points[i + 2]]);
        }
    }

    private void big(MultiBufferSource buf, Matrix4f m, String s, float x, float y, float k, int color) {
        font.drawInBatch(s, 0, 0, color, false, new Matrix4f(m).translate(x, y, 1f).scale(k, k, 1), buf, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
    }

    private String fit(String s, int w) { return font.plainSubstrByWidth(s, Math.max(0, w)); }
    private static void rect(MultiBufferSource buf, Matrix4f m, float x0, float y0, float x1, float y1, float z, int c) {
        VertexConsumer v = buf.getBuffer(RenderType.textBackground());
        v.addVertex(m, x0, y0, z).setColor(c).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x0, y1, z).setColor(c).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x1, y1, z).setColor(c).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x1, y0, z).setColor(c).setLight(LightTexture.FULL_BRIGHT);
    }

    @Override public AABB getRenderBoundingBox(VideoWallBE be) { return new AABB(be.getBlockPos()).inflate(VideoWallBlock.MAX_W, VideoWallBlock.MAX_H, VideoWallBlock.MAX_W); }
    @Override public int getViewDistance() { return 48; }
}
