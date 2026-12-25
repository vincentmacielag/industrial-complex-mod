/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** maptrue: how roads and names are put on a map. No Minecraft types, so tools/map/MapPicture.java draws with the same code. */
public final class MapPaint {
    private MapPaint() {}

    public static final int HIGHWAY = 0, ROAD = 1, STREET = 2;

    public interface Pen { void line(double x0, double y0, double x1, double y1, double thick, int color); }

    /** Each road is {kind, x, z, x, z, ...} in blocks; screen = o + block * scale; only what touches the view box is drawn. */
    public static void roads(Pen pen, List<int[]> roads, double scale, double ox, double oz, double minX, double minY, double maxX, double maxY) {
        boolean close = scale * 1000 >= 45;
        for (int[] r : roads) {
            int kind = r[0];
            if (kind == STREET && !close) continue;
            double thick = kind == HIGHWAY ? clamp(scale * 16, 1.0, 4) : kind == ROAD ? clamp(scale * 8, 0.7, 2.5) : clamp(scale * 6, 0.6, 2);
            int color = kind == HIGHWAY ? 0xFF2F2D28 : kind == ROAD ? 0xFF54492F : 0xFF6B6B66;
            for (int i = 1; i + 3 < r.length; i += 2) {
                double x0 = ox + r[i] * scale, y0 = oz + r[i + 1] * scale, x1 = ox + r[i + 2] * scale, y1 = oz + r[i + 3] * scale;
                clipped(pen, x0, y0, x1, y1, thick, color, minX, minY, maxX, maxY);
            }
        }
    }

    /** Only the part inside the box is drawn (Liang-Barsky): not every map screen cuts off what runs out of its picture. */
    private static void clipped(Pen pen, double x0, double y0, double x1, double y1, double thick, int color, double minX, double minY, double maxX, double maxY) {
        double dx = x1 - x0, dy = y1 - y0, a = 0, b = 1;
        double[] p = {-dx, dx, -dy, dy}, q = {x0 - minX, maxX - x0, y0 - minY, maxY - y0};
        for (int i = 0; i < 4; i++) {
            if (p[i] == 0) { if (q[i] < 0) return; continue; }
            double t = q[i] / p[i];
            if (p[i] < 0) a = Math.max(a, t); else b = Math.min(b, t);
            if (a > b) return;
        }
        pen.line(x0 + a * dx, y0 + a * dy, x0 + b * dx, y0 + b * dy, thick, color);
    }

    private static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }

    /** A name at its symbol. rank 0 = picked (always shown), 1 = first, 2 = the rest. */
    public record Name(int px, int py, String text, int rank) {}

    public record Placed(String line, int x, int y, int rank) {}

    private static final int WIDE = 120;

    /** Names that do not cover each other and are never cut: a long name takes two lines; right, left, below or above the symbol; else left out. */
    public static List<Placed> names(List<Name> names, ToIntFunction<String> width, int x0, int y0, int x1, int y1) {
        List<Placed> out = new ArrayList<>();
        List<int[]> taken = new ArrayList<>();
        for (int rank = 0; rank < 3; rank++) for (Name n : names) {
            if (n.rank() != rank || n.px() < x0 || n.px() > x1 || n.py() < y0 || n.py() > y1) continue;
            List<String> lines = wrap(n.text(), width);
            int w = 0;
            for (String s : lines) w = Math.max(w, width.applyAsInt(s));
            int h = lines.size() * 9;
            int[][] at = {{n.px() + 6, n.py() - 4}, {n.px() - 6 - w, n.py() - 4}, {n.px() - w / 2, n.py() + 6}, {n.px() - w / 2, n.py() - 6 - h}};
            int[] spot = null;
            for (int[] a : at) {
                if (a[0] < x0 + 1 || a[0] + w > x1 - 1 || a[1] < y0 + 1 || a[1] + h > y1 - 1) continue;
                boolean free = true;
                for (int[] o : taken) if (a[0] - 1 < o[2] && o[0] < a[0] + w + 1 && a[1] - 1 < o[3] && o[1] < a[1] + h) { free = false; break; }
                if (free) { spot = a; break; }
            }
            if (spot == null) {
                if (rank != 0) continue;
                spot = new int[]{Math.max(x0 + 1, Math.min(x1 - 1 - w, n.px() + 6)), Math.max(y0 + 1, Math.min(y1 - 1 - h, n.py() - 4))};
            }
            taken.add(new int[]{spot[0] - 1, spot[1] - 1, spot[0] + w + 1, spot[1] + h});
            for (int i = 0; i < lines.size(); i++) out.add(new Placed(lines.get(i), spot[0], spot[1] + i * 9, rank));
        }
        return out;
    }

    static List<String> wrap(String s, ToIntFunction<String> width) {
        if (width.applyAsInt(s) <= WIDE) return List.of(s);
        int best = -1;
        for (int i = s.indexOf(' '); i >= 0; i = s.indexOf(' ', i + 1))
            if (best < 0 || Math.abs(i - s.length() / 2) < Math.abs(best - s.length() / 2)) best = i;
        return best < 0 ? List.of(s) : List.of(s.substring(0, best), s.substring(best + 1));
    }
}
