/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gcode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ProgramWizard {
    private ProgramWizard() {}

    private static final String BANNER = "(GAME SIMULATION ONLY - NOT FOR A REAL MACHINE)";

    // ================================================================== templates
    public static List<String> templateNames(MachineKind kind) {
        if (kind == MachineKind.LATHE)
            return Arrays.asList("Chess pawn", "Chess rook", "Knob", "Stepped shaft", "Ring", "Bullet", "Rocket");
        return Arrays.asList("Engrave text", "Rect pocket", "Star pocket", "Gear", "Nameplate");
    }

    /** Builds a program from a template name and string params (all optional, sane defaults). */
    public static String generate(String templateName, Map<String, String> params) {
        Map<String, String> p = new HashMap<>();
        if (params != null) for (Map.Entry<String, String> e : params.entrySet()) p.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
        String key = templateName == null ? "" : templateName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        switch (key) {
            case "chesspawn": case "pawn": return chessPawn();
            case "chessrook": case "rook": return chessRook();
            case "knob": return knob(num(p, "dia", num(p, "diameter", 24)));
            case "steppedshaft": case "shaft": return steppedShaft(list(p.get("sections"), new double[]{8, 12, 12, 14, 16, 14, 20, 10}));
            case "ring": return ring(num(p, "od", 22), num(p, "id", 14), num(p, "width", 8));
            case "bullet": return bullet();
            case "rocket": case "rocketmodel": return rocketModel();
            case "engravetext": case "text": return engraveText(p.getOrDefault("text", "HELLO"));
            case "rectpocket": case "pocket": return rectPocket(num(p, "w", 30), num(p, "h", 20), num(p, "depth", 4));
            case "starpocket": case "star":
                return starPocket((int) num(p, "points", 5), num(p, "outerr", 18), num(p, "innerr", 8), num(p, "depth", 3));
            case "gear": case "gearprofile":
                return gearProfile((int) num(p, "teeth", 16), num(p, "module", 2), num(p, "thickness", 5));
            case "nameplate": return nameplate(p.getOrDefault("text", "INDC"));
            default: throw new IllegalArgumentException("unknown template: " + templateName);
        }
    }

    private static double num(Map<String, String> p, String k, double def) {
        String s = p.get(k);
        if (s == null || s.trim().isEmpty()) return def;
        try { return Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return def; }
    }

    private static double[] list(String s, double[] def) {
        if (s == null || s.trim().isEmpty()) return def;
        String[] parts = s.split("[,;x\\s]+");
        List<Double> out = new ArrayList<>();
        for (String x : parts) { try { if (!x.isEmpty()) out.add(Double.parseDouble(x)); } catch (NumberFormatException ignored) { } }
        if (out.size() < 2) return def;
        double[] d = new double[out.size() & ~1];
        for (int i = 0; i < d.length; i++) d[i] = out.get(i);
        return d;
    }

    static String f(double v) {
        String s = String.format(Locale.ROOT, "%.3f", v);
        if (s.indexOf('.') >= 0) { s = s.replaceAll("0+$", ""); if (s.endsWith(".")) s = s.substring(0, s.length() - 1); }
        if (s.equals("-0") || s.isEmpty()) s = "0";
        return s;
    }

    // ================================================================== LATHE
    /** Revolve profile in (z, r) coordinates, z <= 0, built from lines and arcs, tip first. */
    private static final class Prof {
        final List<double[]> segs = new ArrayList<>(); // {type 0 line/1 arc, z, r, cz, cr, ccw}
        double sz, sr, z, r;
        Prof start(double z0, double r0) { sz = z = z0; sr = r = r0; return this; }
        Prof line(double z2, double r2) { segs.add(new double[]{0, z2, r2, 0, 0, 0}); z = z2; r = r2; return this; }
        Prof arcC(double z2, double r2, double cz, double cr, boolean ccw) {
            segs.add(new double[]{1, z2, r2, cz, cr, ccw ? 1 : 0}); z = z2; r = r2; return this;
        }
        /** Minor arc of radius R (ccw: centre to the left of the chord, as G3 in the (z,r) plane). */
        Prof arcR(double z2, double r2, double R, boolean ccw) {
            double dx = z2 - z, dy = r2 - r, d = Math.hypot(dx, dy);
            double h = Math.sqrt(Math.max(0, R * R - d * d / 4));
            double ux = -dy / d, uy = dx / d, sg = ccw ? 1 : -1;
            return arcC(z2, r2, z + dx / 2 + sg * ux * h, r + dy / 2 + sg * uy * h, ccw);
        }
        List<double[]> sample(double chord) {
            List<double[]> pts = new ArrayList<>();
            double pz = sz, pr = sr;
            pts.add(new double[]{pz, pr});
            for (double[] s : segs) {
                if (s[0] == 0) { pts.add(new double[]{s[1], s[2]}); }
                else {
                    double cz = s[3], cr = s[4]; boolean ccw = s[5] > 0;
                    double rad = Math.hypot(pz - cz, pr - cr);
                    double a0 = Math.atan2(pr - cr, pz - cz), a1 = Math.atan2(s[2] - cr, s[1] - cz);
                    double sw = a1 - a0;
                    if (ccw) { while (sw <= 1e-9) sw += 2 * Math.PI; } else { while (sw >= -1e-9) sw -= 2 * Math.PI; }
                    int n = Math.max(2, (int) Math.ceil(Math.abs(sw) * rad / chord));
                    for (int i = 1; i < n; i++) {
                        double a = a0 + sw * i / n;
                        pts.add(new double[]{cz + rad * Math.cos(a), cr + rad * Math.sin(a)});
                    }
                    pts.add(new double[]{s[1], s[2]});
                }
                pz = s[1]; pr = s[2];
            }
            return pts;
        }
    }

    private static final String LATHE_TOOLS =
            "(T1 OD TURNING NOSE R0.4)\n(T2 GROOVE PART-OFF D2.0)\n(T3 DRILL D6.0)\n(T4 BORING BAR)\n";

    private static StringBuilder latheHeader(String title, double D, double L, String toolOverrides) {
        StringBuilder sb = new StringBuilder();
        sb.append("(STOCK D").append(f(D)).append(" L").append(f(L)).append(")\n");
        sb.append("(").append(title).append(")\n").append(BANNER).append('\n');
        sb.append(LATHE_TOOLS);
        if (toolOverrides != null) sb.append(toolOverrides);
        sb.append("G21 G18 G90 G7 G95 G97\n");
        sb.append("G0 X").append(f(D + 4)).append(" Z5\n");
        return sb;
    }

    /** Contour-parallel roughing + finish pass along the profile (imaginary-tip path, no nose comp). */
    private static void latheTurn(StringBuilder sb, double D, Prof p, double doc, double fRough, double fFinish) {
        double R = D / 2;
        List<double[]> pts = p.sample(0.6);
        double rmin = 1e9;
        for (double[] q : pts) rmin = Math.min(rmin, q[1]);
        double allow = 0.25;
        int K = Math.max(0, (int) Math.ceil((R - rmin - allow) / doc));
        sb.append("T0101 (OD TURNING TOOL)\nM3 S2500\n(ROUGHING - contour parallel, ").append(f(doc)).append(" mm per pass)\n");
        for (int k = K; k >= 0; k--) {
            double o = allow + k * doc;
            List<double[]> path = new ArrayList<>();
            for (double[] q : pts) path.add(new double[]{q[0], Math.min(R, q[1] + o)});
            List<double[]> c = new ArrayList<>();
            for (int i = 0; i < path.size(); i++) {
                boolean cl = path.get(i)[1] >= R - 1e-6;
                boolean prevCl = i > 0 && path.get(i - 1)[1] >= R - 1e-6;
                boolean nextCl = i + 1 < path.size() && path.get(i + 1)[1] >= R - 1e-6;
                if (cl && prevCl && nextCl) continue;
                c.add(path.get(i));
            }
            if (c.size() < 2) continue;
            boolean any = false;
            for (double[] q : c) if (q[1] < R - 1e-6) { any = true; break; }
            if (!any) continue;
            sb.append("G0 X").append(f(2 * c.get(0)[1])).append(" Z2\n");
            boolean first = true;
            for (double[] q : c) {
                sb.append("G1 X").append(f(2 * q[1])).append(" Z").append(f(q[0]));
                if (first) { sb.append(" F").append(f(fRough)); first = false; }
                sb.append('\n');
            }
            sb.append("G0 X").append(f(D + 2)).append('\n').append("G0 Z2\n");
        }
        sb.append("(FINISH PASS - true arcs)\nS3000\nG0 X").append(f(2 * p.sr)).append(" Z2\n");
        sb.append("G1 Z").append(f(p.sz)).append(" F").append(f(fFinish)).append('\n');
        double pz = p.sz, pr = p.sr;
        for (double[] s : p.segs) {
            if (s[0] == 0) sb.append("G1 X").append(f(2 * s[2])).append(" Z").append(f(s[1])).append('\n');
            else sb.append(s[5] > 0 ? "G3" : "G2").append(" X").append(f(2 * s[2])).append(" Z").append(f(s[1]))
                    .append(" I").append(f(s[4] - pr)).append(" K").append(f(s[3] - pz)).append('\n');
            pz = s[1]; pr = s[2];
        }
        sb.append("G0 X").append(f(D + 2)).append('\n').append("G0 Z2\n");
    }

    private static void latheGroove(StringBuilder sb, double D, double zRef, double rBottom, String why) {
        sb.append("(GROOVE - ").append(why).append(")\nT0202 (GROOVING TOOL)\nM3 S1500\nG0 X").append(f(D + 2)).append("\nG0 Z").append(f(zRef)).append('\n');
        sb.append("G1 X").append(f(2 * rBottom)).append(" F0.03\nG4 P0.3\nG0 X").append(f(D + 2)).append('\n');
    }

    private static void lathePartOff(StringBuilder sb, double D, double partLen) {
        sb.append("(PART OFF)\nT0202 (PART-OFF TOOL)\nM3 S1500\nG0 X").append(f(D + 2)).append("\nG0 Z").append(f(-partLen)).append('\n');
        sb.append("G1 X0 F0.04\nG0 X").append(f(D + 2)).append("\nG0 Z5\nM5\nM30\n");
    }

    private static String latheJob(String title, double D, Prof p, double partLen, String grooves) {
        double L = partLen + 6;
        StringBuilder sb = latheHeader(title, D, L, null);
        latheTurn(sb, D, p, 1.2, 0.15, 0.06);
        if (grooves != null) sb.append(grooves);
        lathePartOff(sb, D, partLen);
        return sb.toString();
    }

    public static String chessPawn() {
        Prof p = new Prof().start(0, 0)
                .arcR(-7.08, 3.69, 4.5, true)      // ball head
                .line(-8.9, 2.5).line(-9.8, 2.5)   // neck
                .line(-9.8, 5.5).line(-11.4, 5.5)  // collar
                .line(-14.5, 3.6)                  // collar underside (back clearance)
                .line(-27.0, 7.0)                  // waist
                .arcR(-30.0, 9.0, 4.5, false)      // base flare
                .line(-34.0, 9.0);
        return latheJob("CHESS PAWN - 34 mm tall, 18 mm base", 22, p, 34, null);
    }

    public static String chessRook() {
        Prof p = new Prof().start(0, 0)
                .line(0, 5.8).line(-0.6, 6.4).line(-5.0, 6.4)   // crown
                .line(-8.5, 4.3)                                  // crown underside cone
                .line(-21.5, 5.4)                                 // tower
                .arcR(-26.5, 8.4, 6.0, false)                     // base flare
                .line(-30.0, 8.4);
        StringBuilder g = new StringBuilder();
        latheGroove(g, 20, -1.8, 5.7, "battlement band under the crown top");
        latheGroove(g, 20, -4.9, 5.7, "second band");
        return latheJob("CHESS ROOK - 30 mm tall", 20, p, 30, g.toString());
    }

    public static String knob(double dia) {
        dia = Math.max(8, dia);
        double R = dia / 2, f = 0.25 * R, grip = 0.55 * dia, r1 = 0.65 * R, r2 = 0.35 * R;
        double z1 = -(f + grip), z2 = z1 - (R - r1) / 0.6, z3 = z2 - (r1 - r2) / 0.6, z4 = z3 - 0.5 * dia;
        Prof p = new Prof().start(0, 0).line(0, R - f).arcR(-f, R, f, true)
                .line(z1, R).line(z2, r1).line(z3, r2).line(z4, r2);
        StringBuilder g = new StringBuilder();
        latheGroove(g, dia + 2, -(f + 1.5), R - 0.8, "grip ring");
        return latheJob("KNOB - " + f(dia) + " mm dia with fillet, grip ring and stem", dia + 2, p, -z4, g.toString());
    }

    /** Pairs of (diameter, length) from the tip toward the chuck. Diameter decreases toward the chuck get a cone. */
    public static String steppedShaft(double... diasAndLengths) {
        if (diasAndLengths == null || diasAndLengths.length < 2) diasAndLengths = new double[]{8, 12, 12, 14, 16, 14, 20, 10};
        int n = diasAndLengths.length / 2;
        double maxD = 0, total = 0;
        for (int i = 0; i < n; i++) { maxD = Math.max(maxD, diasAndLengths[2 * i]); total += diasAndLengths[2 * i + 1]; }
        Prof p = new Prof().start(0, 0);
        double z = 0, r0 = diasAndLengths[0] / 2;
        p.line(0, Math.max(0, r0 - 0.5)).line(-0.5, r0);
        for (int i = 0; i < n; i++) {
            double r = diasAndLengths[2 * i] / 2, len = diasAndLengths[2 * i + 1];
            double zEnd = z - len;
            boolean last = i == n - 1;
            if (!last) {
                double rn = diasAndLengths[2 * i + 2] / 2;
                if (rn > r) { p.line(zEnd, r).line(zEnd, rn); }
                else if (rn < r) {
                    double cone = Math.min(len - 0.1, (r - rn) / 0.6);
                    p.line(zEnd + cone, r).line(zEnd, rn);
                } else p.line(zEnd, r);
            } else p.line(zEnd, r);
            z = zEnd;
        }
        return latheJob("STEPPED SHAFT - " + n + " steps, total length " + f(total) + " mm", maxD + 2, p, total, null);
    }

    public static String ring(double od, double id, double width) {
        od = Math.max(10, od); width = Math.max(2, width);
        id = Math.max(3, Math.min(id, od - 3));
        double D = od + 2, R = od / 2, fil = Math.min(0.6, width / 4);
        double L = width + 6;
        double dd = id <= 8 ? id : Math.min(6.0, id - 2);
        String ov = "(T3 DRILL D" + f(dd) + ")\n";
        Prof p = new Prof().start(0, 0).line(0, R - fil).arcR(-fil, R, fil, true).line(-width, R);
        StringBuilder sb = latheHeader("RING - OD " + f(od) + " ID " + f(id) + " width " + f(width), D, L, ov);
        latheTurn(sb, D, p, 1.2, 0.15, 0.06);
        double depth = width + 3.2;
        sb.append("(DRILL - pecking)\nT0303 (DRILL)\nM3 S1800\nG0 X0 Z2\n");
        double prev = 0;
        while (prev < depth - 1e-6) {
            double next = Math.min(depth, prev + 5);
            if (prev > 0) sb.append("G0 Z").append(f(-(prev - 0.5))).append('\n');
            sb.append("G1 Z").append(f(-next)).append(" F0.08\nG0 Z2\n");
            prev = next;
        }
        if (id > dd + 0.01) {
            sb.append("(BORE to ").append(f(id)).append(" mm)\nT0404 (BORING BAR)\nM3 S2200\n");
            double rb = dd / 2, rEnd = id / 2;
            double zEnd = -(width + 2.4);
            while (rb < rEnd - 1e-6) {
                rb = Math.min(rEnd, rb + 0.5);
                sb.append("G0 X").append(f(2 * rb)).append(" Z2\nG1 Z").append(f(zEnd)).append(" F0.06\n");
                sb.append("G1 X").append(f(2 * (rb - 0.3))).append("\nG0 Z2\n");
            }
        }
        lathePartOff(sb, D, width);
        return sb.toString();
    }

    public static String bullet() {
        Prof p = new Prof().start(0, 0)
                .arcR(-12, 4.0, 20.0, true)     // ogive nose
                .line(-18, 4.0)                 // bullet shank
                .line(-18, 4.6).line(-22, 4.6)  // case neck
                .line(-26, 6.2)                 // shoulder
                .line(-43, 6.2)                 // body
                .line(-43, 6.5).line(-45, 6.5); // rim
        StringBuilder g = new StringBuilder();
        latheGroove(g, 14, -41, 5.2, "extractor groove");
        return latheJob("DECORATIVE DISPLAY BULLET - profile only, 45 mm", 14, p, 45, g.toString());
    }

    public static String rocketModel() {
        Prof p = new Prof().start(0, 0)
                .arcR(-16, 5, 28.1, true)       // ogive nose cone
                .line(-34, 5)                   // body tube
                .line(-36.5, 3.5).line(-37.5, 3.5)  // boat-tail into nozzle throat
                .arcR(-44, 6.6, 7.0, false)     // bell nozzle
                .line(-44, 7.4).line(-46, 7.4); // aft ring
        StringBuilder g = new StringBuilder();
        latheGroove(g, 16, -24, 4.6, "stage band");
        return latheJob("MODEL ROCKET - 46 mm, revolved profile", 16, p, 46, g.toString());
    }

    // ================================================================== MILL
    private static final class MB {
        final StringBuilder sb = new StringBuilder();
        double x, y;
        void ln(String s) { sb.append(s).append('\n'); }
        void rapid(double nx, double ny) { ln("G0 X" + f(nx) + " Y" + f(ny)); x = nx; y = ny; }
        void feed(double nx, double ny) { ln("G1 X" + f(nx) + " Y" + f(ny)); x = nx; y = ny; }
        void arc(boolean ccw, double nx, double ny, double cx, double cy) {
            ln((ccw ? "G3" : "G2") + " X" + f(nx) + " Y" + f(ny) + " I" + f(cx - x) + " J" + f(cy - y));
            x = nx; y = ny;
        }
        public String toString() { return sb.toString(); }
    }

    private static MB millHeader(String title, double sx, double sy, double sz, String extraTools) {
        MB m = new MB();
        m.ln("(STOCK X" + f(sx) + " Y" + f(sy) + " Z" + f(sz) + " ORIGIN CENTER)");
        m.ln("(" + title + ")");
        m.ln(BANNER);
        m.ln("(T1 D6.0 FLAT 6 mm flat endmill)");
        m.ln("(T2 D3.0 FLAT 3 mm flat endmill)");
        m.ln("(T3 D1.0 ENGRAVER 1 mm engraver)");
        m.ln("(T4 D10.0 FACE 10 mm face mill)");
        m.ln("(T5 D6.0 BALL 6 mm ball endmill)");
        if (extraTools != null) m.ln(extraTools);
        m.ln("G21 G17 G90 G94");
        m.ln("G0 Z25");
        return m;
    }

    private static void millEnd(MB m) { m.ln("G0 Z25"); m.ln("M5"); m.ln("M30"); }

    // ---- single-stroke font (cells 4 wide x 6 tall; strokes separated by ';')
    private static final Map<Character, String> FONT = new HashMap<>();
    static {
        String[][] g = {
            {"A", "0,0 0,4 2,6 4,4 4,0;0,3 4,3"}, {"B", "0,0 0,6 3,6 4,5 4,4 3,3 0,3;3,3 4,2 4,1 3,0 0,0"},
            {"C", "4,5 3,6 1,6 0,5 0,1 1,0 3,0 4,1"}, {"D", "0,0 0,6 2,6 4,4 4,2 2,0 0,0"},
            {"E", "4,6 0,6 0,0 4,0;0,3 3,3"}, {"F", "4,6 0,6 0,0;0,3 3,3"},
            {"G", "4,5 3,6 1,6 0,5 0,1 1,0 3,0 4,1 4,3 2,3"}, {"H", "0,0 0,6;4,0 4,6;0,3 4,3"},
            {"I", "1,6 3,6;2,6 2,0;1,0 3,0"}, {"J", "4,6 4,1 3,0 1,0 0,1"},
            {"K", "0,0 0,6;4,6 0,3 4,0"}, {"L", "0,6 0,0 4,0"}, {"M", "0,0 0,6 2,3 4,6 4,0"},
            {"N", "0,0 0,6 4,0 4,6"}, {"O", "1,0 0,1 0,5 1,6 3,6 4,5 4,1 3,0 1,0"},
            {"P", "0,0 0,6 3,6 4,5 4,4 3,3 0,3"}, {"Q", "1,0 0,1 0,5 1,6 3,6 4,5 4,1 3,0 1,0;2,2 4,0"},
            {"R", "0,0 0,6 3,6 4,5 4,4 3,3 0,3;2,3 4,0"},
            {"S", "4,5 3,6 1,6 0,5 0,4 1,3 3,3 4,2 4,1 3,0 1,0 0,1"}, {"T", "0,6 4,6;2,6 2,0"},
            {"U", "0,6 0,1 1,0 3,0 4,1 4,6"}, {"V", "0,6 2,0 4,6"}, {"W", "0,6 1,0 2,3 3,0 4,6"},
            {"X", "0,0 4,6;0,6 4,0"}, {"Y", "0,6 2,3 4,6;2,3 2,0"}, {"Z", "0,6 4,6 0,0 4,0"},
            {"0", "1,0 0,1 0,5 1,6 3,6 4,5 4,1 3,0 1,0;1,1 3,5"}, {"1", "1,5 2,6 2,0;1,0 3,0"},
            {"2", "0,5 1,6 3,6 4,5 4,4 0,0 4,0"}, {"3", "0,5 1,6 3,6 4,5 4,4 3,3 1,3;3,3 4,2 4,1 3,0 1,0 0,1"},
            {"4", "3,0 3,6 0,2 4,2"}, {"5", "4,6 0,6 0,3 3,3 4,2 4,1 3,0 0,0"},
            {"6", "4,5 3,6 1,6 0,5 0,1 1,0 3,0 4,1 4,2 3,3 0,3"}, {"7", "0,6 4,6 1,0"},
            {"8", "1,3 0,4 0,5 1,6 3,6 4,5 4,4 3,3 1,3 0,2 0,1 1,0 3,0 4,1 4,2 3,3"},
            {"9", "0,1 1,0 3,0 4,1 4,5 3,6 1,6 0,5 0,4 1,3 4,3"},
            {"-", "0,3 4,3"}, {".", "1.5,0 2.5,0 2.5,1 1.5,1 1.5,0"}, {" ", ""},
        };
        for (String[] e : g) FONT.put(e[0].charAt(0), e[1]);
    }

    private static String cleanText(String t) {
        StringBuilder b = new StringBuilder();
        for (char c : (t == null ? "" : t).toUpperCase(Locale.ROOT).toCharArray()) b.append(FONT.containsKey(c) ? c : ' ');
        String s = b.toString().trim();
        return s.isEmpty() ? "HI" : s;
    }

    /** Engraves text centred at (cx,cy) with T3, auto-scaled to fit maxW x maxH. */
    private static void engrave(MB m, String text, double cx, double cy, double maxW, double maxH, double depth) {
        int n = text.length();
        double units = 5.0 * n - 1;
        double s = Math.min(Math.min(maxW / units, maxH / 6.0), 2.5);
        double x0 = cx - s * units / 2, y0 = cy - 3 * s;
        m.ln("(ENGRAVING - " + n + " characters, " + f(6 * s) + " mm tall)");
        m.ln("T3 M6");
        m.ln("S12000 M3");
        for (int i = 0; i < n; i++) {
            String strokes = FONT.get(text.charAt(i));
            if (strokes == null || strokes.isEmpty()) continue;
            for (String st : strokes.split(";")) {
                String[] pts = st.trim().split("\\s+");
                boolean first = true;
                for (String pt : pts) {
                    String[] xy = pt.split(",");
                    double px = x0 + s * (5.0 * i + Double.parseDouble(xy[0])), py = y0 + s * Double.parseDouble(xy[1]);
                    if (first) {
                        m.ln("G0 Z1");
                        m.rapid(px, py);
                        m.ln("G1 Z" + f(-depth) + " F100");
                        m.ln("F300");
                        first = false;
                    } else m.feed(px, py);
                }
                m.ln("G0 Z1");
            }
        }
    }

    public static String engraveText(String text) {
        text = cleanText(text);
        double sx = Math.max(50, Math.min(120, Math.ceil(text.length() * 8 + 16)));
        double sy = 28, sz = 5;
        MB m = millHeader("ENGRAVED TEXT PLATE", sx, sy, sz, null);
        engrave(m, text, 0, 0, sx - 14, sy - 12, 0.5);
        millEnd(m);
        return m.toString();
    }

    public static String nameplate(String text) {
        text = cleanText(text);
        double sx = Math.max(70, Math.min(120, Math.ceil(text.length() * 9 + 30)));
        double sy = 36, sz = 6;
        MB m = millHeader("NAMEPLATE - border groove and engraved text", sx, sy, sz, null);
        double hx = sx / 2 - 5, hy = sy / 2 - 5;
        m.ln("(BORDER GROOVE - 3 mm flat, 0.8 deep)");
        m.ln("T2 M6");
        m.ln("S10000 M3");
        m.ln("G0 Z2");
        m.rapid(-hx, -hy);
        m.ln("G1 Z-0.8 F150");
        m.ln("F500");
        m.feed(hx, -hy); m.feed(hx, hy); m.feed(-hx, hy); m.feed(-hx, -hy);
        m.ln("G0 Z2");
        engrave(m, text, 0, 0, sx - 30, sy - 22, 0.5);
        millEnd(m);
        return m.toString();
    }

    /** Concentric rectangle rings out from the centre; one Z level. */
    private static void rectRings(MB m, double hxMax, double hyMax, double step, double z) {
        m.ln("G1 X0 Y0");
        m.ln("G1 Z" + f(z) + " F150");
        m.ln("F600");
        m.x = 0; m.y = 0;
        int n = Math.max(1, (int) Math.ceil(Math.max(hxMax, hyMax) / step));
        for (int k = 1; k <= n; k++) {
            double hx = Math.min(hxMax, k * step), hy = Math.min(hyMax, k * step);
            m.feed(-hx, -hy); m.feed(hx, -hy); m.feed(hx, hy); m.feed(-hx, hy); m.feed(-hx, -hy);
        }
    }

    public static String rectPocket(double w, double h, double depth) {
        w = Math.max(6, w); h = Math.max(6, h); depth = Math.max(0.5, depth);
        double sx = Math.ceil(Math.max(50, w + 20)), sy = Math.ceil(Math.max(40, h + 20)), sz = Math.ceil(depth + 4);
        boolean big = Math.min(w, h) >= 12;
        double D = big ? 6 : 3;
        MB m = millHeader("RECTANGULAR POCKET " + f(w) + " x " + f(h) + " x " + f(depth) + " deep", sx, sy, sz, null);
        m.ln("T" + (big ? 1 : 2) + " M6");
        m.ln("S10000 M3");
        double step = 0.7 * D;
        double hx = w / 2 - D / 2, hy = h / 2 - D / 2;
        m.ln("G0 X0 Y0");
        m.ln("G0 Z2");
        m.ln("(ROUGHING - 2 mm steps, 0.2 mm left on walls and floor)");
        double rough = depth - 0.2, z = 0;
        while (z > -rough + 1e-6) {
            z = Math.max(-rough, z - 2.0);
            rectRings(m, hx - 0.2, hy - 0.2, step, z);
            m.ln("G1 X0 Y0");
        }
        m.ln("(FINISH - full depth, exact walls)");
        rectRings(m, hx, hy, step, -depth);
        m.ln("G1 X0 Y0");
        millEnd(m);
        return m.toString();
    }

    public static String starPocket(int points, double outerR, double innerR, double depth) {
        points = Math.max(3, Math.min(12, points));
        outerR = Math.max(6, outerR); innerR = Math.max(2, Math.min(innerR, outerR - 1)); depth = Math.max(0.5, depth);
        double rt = 1.5;
        double sx = Math.ceil(2 * outerR + 16), sy = sx, sz = Math.ceil(depth + 4);
        int nv = 2 * points;
        double[][] v = new double[nv][2];
        for (int i = 0; i < nv; i++) {
            double a = Math.PI / 2 + i * Math.PI / points, r = i % 2 == 0 ? outerR : innerR;
            v[i][0] = r * Math.cos(a); v[i][1] = r * Math.sin(a);
        }
        double[][] off = new double[nv][2];
        double maxR = 0;
        for (int i = 0; i < nv; i++) {
            double[] p0 = v[(i + nv - 1) % nv], p1 = v[i], p2 = v[(i + 1) % nv];
            double d1x = p1[0] - p0[0], d1y = p1[1] - p0[1], l1 = Math.hypot(d1x, d1y);
            double d2x = p2[0] - p1[0], d2y = p2[1] - p1[1], l2 = Math.hypot(d2x, d2y);
            double n1x = -d1y / l1, n1y = d1x / l1, n2x = -d2y / l2, n2y = d2x / l2;
            double k = rt / (1 + n1x * n2x + n1y * n2y);
            off[i][0] = p1[0] + k * (n1x + n2x); off[i][1] = p1[1] + k * (n1y + n2y);
            maxR = Math.max(maxR, Math.hypot(off[i][0], off[i][1]));
        }
        MB m = millHeader("STAR POCKET " + points + " points, R" + f(outerR) + "/R" + f(innerR) + ", " + f(depth) + " deep", sx, sy, sz, null);
        m.ln("T2 M6");
        m.ln("S10000 M3");
        m.ln("G0 X0 Y0");
        m.ln("G0 Z2");
        int rings = Math.max(1, (int) Math.ceil(maxR / (0.7 * 3.0)));
        double z = 0;
        while (z > -depth + 1e-6) {
            z = Math.max(-depth, z - 1.5);
            m.ln("(LEVEL Z" + f(z) + ")");
            m.ln("G1 X0 Y0");
            m.ln("G1 Z" + f(z) + " F120");
            m.ln("F450");
            for (int j = 1; j <= rings; j++) {
                double fs = (double) j / rings;
                m.feed(off[0][0] * fs, off[0][1] * fs);
                for (int i = 1; i <= nv; i++) m.feed(off[i % nv][0] * fs, off[i % nv][1] * fs);
            }
        }
        m.ln("G1 X0 Y0");
        millEnd(m);
        return m.toString();
    }

    private static double inv(double a) { return Math.tan(a) - a; }

    public static String gearProfile(int teeth, double module, double thickness) {
        teeth = Math.max(8, Math.min(60, teeth)); module = Math.max(0.8, module); thickness = Math.max(1, thickness);
        double rp = module * teeth / 2, rtip = rp + module, rf = rp - 1.25 * module;
        double alpha = Math.toRadians(20), rb = rp * Math.cos(alpha);
        double th0 = Math.PI / (2 * teeth);
        int M = 6;
        int base = rf < rb ? 1 : 0;
        double[] rr = new double[M + 1 + base], th = new double[M + 1 + base];
        double rs = Math.max(rf, rb);
        if (base == 1) rr[0] = rf;
        for (int j = 0; j <= M; j++) rr[base + j] = rs + (rtip - rs) * j / M;
        for (int j = 0; j < rr.length; j++) {
            double r = Math.max(rr[j], rb);
            double a = Math.acos(Math.min(1, rb / r));
            th[j] = Math.max(0.01, th0 + inv(alpha) - inv(a));
        }
        int NP = rr.length;
        double rootGap = 2 * Math.PI * rf / teeth - 2 * rf * th[0];
        double D; int tn; String tdef = null;
        if (rootGap >= 6.8) { D = 6; tn = 1; }
        else if (rootGap >= 3.4) { D = 3; tn = 2; }
        else { D = 1.5; tn = 6; tdef = "(T6 D1.5 FLAT 1.5 mm flat endmill)"; }
        double rt = D / 2;
        double side = Math.ceil(2 * (rtip + D + 5));
        MB m = millHeader("SPUR GEAR " + teeth + " teeth, module " + f(module) + ", " + f(thickness) + " thick", side, side, thickness, tdef);
        double doc = D >= 6 ? 3.0 : (D >= 3 ? 1.5 : 0.8);
        double through = thickness + 0.2;
        m.ln("T" + tn + " M6");
        m.ln("S" + (D >= 6 ? 9000 : 12000) + " M3");
        double bore = Math.max(Math.max(rp * 0.5, 2 * rt + 1.5), 4);
        double rc = bore / 2 - rt;
        m.ln("(CENTRE BORE dia " + f(bore) + ")");
        m.ln("G0 X0 Y0");
        m.ln("G0 Z2");
        double z = 0;
        while (z > -through + 1e-6) {
            z = Math.max(-through, z - doc);
            m.ln("G1 X0 Y0");
            m.ln("G1 Z" + f(z) + " F100");
            if (rc > 0.05) {
                m.ln("G1 X" + f(rc) + " Y0 F300");
                m.x = rc; m.y = 0;
                m.arc(true, rc, 0, 0, 0);
            }
        }
        m.ln("G1 X0 Y0");
        m.ln("G0 Z2");
        double rootOff = rf + rt;
        double[][] sL = new double[teeth][];
        List<List<double[]>> leftPts = new ArrayList<>(), rightPts = new ArrayList<>();
        double[][] cornerL = new double[teeth][], cornerR = new double[teeth][];
        double[][] q2 = new double[teeth][], q3 = new double[teeth][];
        double[][] eR = new double[teeth][];
        for (int k = 0; k < teeth; k++) {
            double phi = 2 * Math.PI * k / teeth;
            double[][] pl = new double[NP][2], pr = new double[NP][2];
            for (int j = 0; j < NP; j++) {
                pl[j][0] = rr[j] * Math.cos(phi - th[j]); pl[j][1] = rr[j] * Math.sin(phi - th[j]);
                pr[j][0] = rr[j] * Math.cos(phi + th[j]); pr[j][1] = rr[j] * Math.sin(phi + th[j]);
            }
            double[][] ol = offsetPath(pl, false, rt), orr = offsetPath(pr, true, rt);
            int jl = 0;
            while (jl < NP && Math.hypot(ol[jl][0], ol[jl][1]) < rootOff) jl++;
            double[] s;
            if (jl == 0) s = ol[0];
            else if (jl >= NP) s = ol[NP - 1];
            else s = cross(ol[jl - 1], ol[jl], rootOff);
            sL[k] = s;
            List<double[]> lp = new ArrayList<>();
            for (int j = Math.min(jl, NP - 1); j < NP; j++) lp.add(ol[j]);
            leftPts.add(lp);
            int jr = NP - 1;
            while (jr >= 0 && Math.hypot(orr[jr][0], orr[jr][1]) >= rootOff) jr--;
            double[] e;
            if (jr == NP - 1) e = orr[NP - 1];
            else if (jr < 0) e = orr[0];
            else e = cross(orr[jr + 1], orr[jr], rootOff);
            eR[k] = e;
            List<double[]> rp2 = new ArrayList<>();
            for (int j = NP - 1; j > jr && j >= 0; j--) rp2.add(orr[j]);
            rightPts.add(rp2);
            cornerL[k] = pl[NP - 1]; cornerR[k] = pr[NP - 1];
            double aL = Math.atan2(pl[NP - 1][1], pl[NP - 1][0]), aR = Math.atan2(pr[NP - 1][1], pr[NP - 1][0]);
            q2[k] = new double[]{cornerL[k][0] + rt * Math.cos(aL), cornerL[k][1] + rt * Math.sin(aL)};
            q3[k] = new double[]{cornerR[k][0] + rt * Math.cos(aR), cornerR[k][1] + rt * Math.sin(aR)};
        }
        m.ln("(OUTER CONTOUR - through, " + f(doc) + " mm per level)");
        z = 0;
        double[] st = sL[0];
        m.rapid(st[0], st[1]);
        while (z > -through + 1e-6) {
            z = Math.max(-through, z - doc);
            m.ln("G1 Z" + f(z) + " F100");
            m.ln("F450");
            m.x = st[0]; m.y = st[1];
            for (int k = 0; k < teeth; k++) {
                List<double[]> lp = leftPts.get(k);
                for (int i = 0; i < lp.size(); i++) {
                    double[] p = lp.get(i);
                    if (Math.hypot(p[0] - m.x, p[1] - m.y) < 1e-4) continue;
                    m.feed(p[0], p[1]);
                }
                m.arc(true, q2[k][0], q2[k][1], cornerL[k][0], cornerL[k][1]);
                m.arc(true, q3[k][0], q3[k][1], 0, 0);
                List<double[]> rp2 = rightPts.get(k);
                if (!rp2.isEmpty()) {
                    double[] first = rp2.get(0);
                    m.arc(true, first[0], first[1], cornerR[k][0], cornerR[k][1]);
                    for (int i = 1; i < rp2.size(); i++) m.feed(rp2.get(i)[0], rp2.get(i)[1]);
                }
                double[] e = eR[k];
                if (Math.hypot(e[0] - m.x, e[1] - m.y) > 1e-4) m.feed(e[0], e[1]);
                double[] nxt = sL[(k + 1) % teeth];
                double diff = Math.atan2(nxt[1], nxt[0]) - Math.atan2(m.y, m.x);
                while (diff < -Math.PI) diff += 2 * Math.PI;
                while (diff > Math.PI) diff -= 2 * Math.PI;
                if (diff > 0 && diff < Math.PI / 2) m.arc(true, nxt[0], nxt[1], 0, 0);
                else m.feed(nxt[0], nxt[1]);
            }
        }
        m.ln("G0 Z25");
        m.ln("M5");
        m.ln("M30");
        return m.toString();
    }

    /** Offsets a polyline to the right-hand side of its travel direction by d; output keeps the input index order. */
    private static double[][] offsetPath(double[][] p, boolean reverse, double d) {
        int n = p.length;
        double[][] out = new double[n][2];
        for (int i = 0; i < n; i++) {
            double[] a = p[Math.max(0, i - 1)], b = p[Math.min(n - 1, i + 1)];
            double tx = b[0] - a[0], ty = b[1] - a[1];
            if (reverse) { tx = -tx; ty = -ty; }
            double l = Math.hypot(tx, ty);
            if (l < 1e-12) { out[i][0] = p[i][0]; out[i][1] = p[i][1]; continue; }
            out[i][0] = p[i][0] + d * ty / l; out[i][1] = p[i][1] - d * tx / l;
        }
        return out;
    }

    /** Point on segment a-b where |p| = rad (linear interpolation, then projected onto the circle). */
    private static double[] cross(double[] a, double[] b, double rad) {
        double ra = Math.hypot(a[0], a[1]), rb = Math.hypot(b[0], b[1]);
        double t = Math.abs(rb - ra) < 1e-12 ? 0 : (rad - ra) / (rb - ra);
        t = Math.max(0, Math.min(1, t));
        double x = a[0] + (b[0] - a[0]) * t, y = a[1] + (b[1] - a[1]) * t;
        double l = Math.hypot(x, y);
        return new double[]{x * rad / l, y * rad / l};
    }
}
