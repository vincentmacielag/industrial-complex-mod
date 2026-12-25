/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gcode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Raw stock. Header comments are always millimetres: (STOCK D25 L40) or (STOCK X50 Y50 Z12 ORIGIN CENTER).
 * Mill program coordinates: CENTER = X0Y0 at stock centre; CORNER = X0Y0 at the top-left corner of the top face
 * (stock spans X 0..sizeX, Y -sizeY..0). Z0 is always the top face (lathe: the stock face).
 */
public final class StockSpec {
    public enum Origin { CENTER, CORNER }

    public final MachineKind kind;
    public final double diameterMm, lengthMm;
    public final double sizeXMm, sizeYMm, sizeZMm;
    public final Origin origin;
    /** Program coordinates of the stock's minimum X/Y corner (mill). */
    public final double xMinMm, yMinMm;
    /** True when the stock was inferred from the toolpath instead of read from a header. */
    public final boolean inferred;

    private StockSpec(MachineKind kind, double d, double l, double sx, double sy, double sz,
                      Origin o, double xMin, double yMin, boolean inferred) {
        this.kind = kind; this.diameterMm = d; this.lengthMm = l;
        this.sizeXMm = sx; this.sizeYMm = sy; this.sizeZMm = sz;
        this.origin = o; this.xMinMm = xMin; this.yMinMm = yMin; this.inferred = inferred;
    }

    public static StockSpec lathe(double diameterMm, double lengthMm) {
        return new StockSpec(MachineKind.LATHE, diameterMm, lengthMm, 0, 0, 0, Origin.CENTER, 0, 0, false);
    }

    public static StockSpec mill(double sx, double sy, double sz, Origin origin) {
        double xm = origin == Origin.CENTER ? -sx / 2 : 0;
        double ym = origin == Origin.CENTER ? -sy / 2 : -sy;
        return new StockSpec(MachineKind.MILL, 0, 0, sx, sy, sz, origin, xm, ym, false);
    }

    static StockSpec inferredLathe(double d, double l) {
        return new StockSpec(MachineKind.LATHE, d, l, 0, 0, 0, Origin.CENTER, 0, 0, true);
    }

    static StockSpec inferredMill(double sx, double sy, double sz, double xMin, double yMin) {
        return new StockSpec(MachineKind.MILL, 0, 0, sx, sy, sz, Origin.CENTER, xMin, yMin, true);
    }

    public double radiusMm() { return diameterMm * 0.5; }

    private static final String N = GUtil.NUM;

    private static Double find(String u, String regex) {
        Matcher m = Pattern.compile(regex).matcher(u);
        if (!m.find()) return null;
        try { return Double.parseDouble(m.group(1)); } catch (Exception e) { return null; }
    }

    /** Reads the (STOCK ...) header; if absent or invalid, infers stock from the toolpath extents plus a margin. */
    public static StockSpec parse(String programText, MachineKind kind) {
        for (String c : GUtil.comments(programText)) {
            String u = c.toUpperCase();
            if (!Pattern.compile("\\bSTOCK\\b").matcher(u).find()) continue;
            if (kind == MachineKind.LATHE) {
                Double d = find(u, "\\bD(?:IA\\w*)?\\s*[=:]?\\s*" + N);
                Double l = find(u, "\\bL(?:EN\\w*)?\\s*[=:]?\\s*" + N);
                if (d != null && l != null && d > 0 && l > 0) return lathe(d, l);
            } else {
                Double x = find(u, "\\bX\\s*[=:]?\\s*" + N);
                Double y = find(u, "\\bY\\s*[=:]?\\s*" + N);
                Double z = find(u, "\\bZ\\s*[=:]?\\s*" + N);
                if (x != null && y != null && z != null && x > 0 && y > 0 && z > 0) {
                    Origin o = u.contains("CORNER") ? Origin.CORNER : Origin.CENTER;
                    return mill(x, y, z, o);
                }
            }
        }
        return infer(programText, kind);
    }

    private static StockSpec infer(String text, MachineKind kind) {
        StockSpec prov = kind == MachineKind.LATHE ? lathe(100, 100) : mill(200, 200, 50, Origin.CENTER);
        ProgramParser.Result r = ProgramParser.parse(text, kind, prov);
        if (kind == MachineKind.LATHE) {
            if (!r.anyFeed) return inferredLathe(25, 40);
            double d = Math.ceil(2 * Math.max(Math.abs(r.maxX), Math.abs(r.minX)) + 2);
            double l = Math.ceil(Math.max(5, -r.minZ + 3));
            return inferredLathe(Math.max(d, 4), l);
        }
        if (!r.anyFeed) return inferredMill(50, 50, 10, -25, -25);
        double margin = 5;
        double sx = Math.ceil(r.maxX - r.minX + 2 * margin);
        double sy = Math.ceil(r.maxY - r.minY + 2 * margin);
        double sz = Math.max(4, Math.ceil(-r.minZ + 2));
        return inferredMill(sx, sy, sz, r.minX - margin, r.minY - margin);
    }

    @Override public String toString() {
        return kind == MachineKind.LATHE ? String.format("STOCK D%.2f L%.2f", diameterMm, lengthMm)
                : String.format("STOCK X%.2f Y%.2f Z%.2f %s", sizeXMm, sizeYMm, sizeZMm, origin);
    }
}
