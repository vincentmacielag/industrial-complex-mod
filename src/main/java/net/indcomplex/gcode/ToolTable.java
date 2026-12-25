/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gcode;

import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tool definitions (defaults plus overrides read from program comments). */
public final class ToolTable {
    public enum Type { FLAT, BALL, ENGRAVER, FACE, OD, GROOVE, DRILL, BORE }

    public static final class Tool {
        public final int number;
        public Type type;
        /** Mill: cutter diameter. Lathe: groove/part-off width (GROOVE), drill diameter (DRILL). */
        public double diameter;
        /** Lathe nose radius (OD, BORE). */
        public double noseRadius;
        public String name;

        public Tool(int number, Type type, double diameter, double noseRadius, String name) {
            this.number = number; this.type = type; this.diameter = diameter;
            this.noseRadius = noseRadius; this.name = name;
        }

        /** Diameter actually used for removal (an engraver counts as a 0.5x flat). */
        public double effectiveDiameter() { return type == Type.ENGRAVER ? diameter * 0.5 : diameter; }
        public double effectiveRadius() { return effectiveDiameter() * 0.5; }
        public boolean isBall() { return type == Type.BALL; }

        @Override public String toString() { return "T" + number + " " + type + " D" + diameter + " " + name; }
    }

    private final MachineKind kind;
    private final Map<Integer, Tool> tools = new TreeMap<>();

    public ToolTable(MachineKind kind) { this.kind = kind; }

    public MachineKind kind() { return kind; }

    public static ToolTable defaults(MachineKind kind) {
        ToolTable t = new ToolTable(kind);
        if (kind == MachineKind.LATHE) {
            t.put(new Tool(1, Type.OD, 0, 0.4, "OD turning"));
            t.put(new Tool(2, Type.GROOVE, 2.0, 0, "Grooving/parting 2.0 wide"));
            t.put(new Tool(3, Type.DRILL, 6.0, 0, "Drill 6.0 on centerline"));
            t.put(new Tool(4, Type.BORE, 0, 0.2, "Boring bar"));
        } else {
            t.put(new Tool(1, Type.FLAT, 6.0, 0, "6 mm flat endmill"));
            t.put(new Tool(2, Type.FLAT, 3.0, 0, "3 mm flat endmill"));
            t.put(new Tool(3, Type.ENGRAVER, 1.0, 0, "1 mm engraver"));
            t.put(new Tool(4, Type.FACE, 10.0, 0, "10 mm face mill"));
            t.put(new Tool(5, Type.BALL, 6.0, 0, "6 mm ball endmill"));
        }
        return t;
    }

    public void put(Tool t) { tools.put(t.number, t); }
    public Tool get(int n) { return tools.get(n); }
    public boolean has(int n) { return tools.containsKey(n); }
    public Collection<Tool> tools() { return tools.values(); }

    /** Defaults for the kind plus overrides parsed from comments such as (T2 D3.0 FLAT), (TOOL 1 DIA 6.35). */
    public static ToolTable parse(String programText, MachineKind kind) {
        ToolTable tt = defaults(kind);
        for (String c : GUtil.comments(programText)) tt.applyComment(c);
        return tt;
    }

    private static final Pattern TOOLNUM = Pattern.compile("(?:\\bTOOL\\s*[#:=]?\\s*(\\d+)|\\bT\\s*(\\d+)\\b)");
    private static final Pattern DIA = Pattern.compile("(?:\\bDIA(?:METER)?|\\bD)\\s*[=:]?\\s*" + GUtil.NUM);
    private static final Pattern MMD = Pattern.compile(GUtil.NUM + "\\s*MM\\b");
    private static final Pattern WID = Pattern.compile("\\bW(?:IDTH)?\\s*[=:]?\\s*" + GUtil.NUM);
    private static final Pattern NOSE = Pattern.compile("(?:\\bNOSE\\s*R?|\\bR)\\s*[=:]?\\s*" + GUtil.NUM);

    void applyComment(String c) {
        String u = c.toUpperCase();
        if (u.contains("STOCK")) return;
        Matcher m = TOOLNUM.matcher(u);
        if (!m.find()) return;
        int n;
        try { n = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2)); } catch (Exception e) { return; }
        if (n < 0 || n > 99) return;
        String rest = u.substring(m.end());

        Double dia = null;
        Matcher d = DIA.matcher(rest);
        if (d.find()) dia = parseD(d.group(1));
        else { Matcher mm = MMD.matcher(rest); if (mm.find()) dia = parseD(mm.group(1)); }
        Double wid = null;
        Matcher w = WID.matcher(rest);
        if (w.find()) wid = parseD(w.group(1));
        Double nose = null;
        if (kind == MachineKind.LATHE) {
            Matcher r = NOSE.matcher(rest);
            if (r.find()) nose = parseD(r.group(1));
        }
        Type type = keyword(rest);
        if (dia == null && wid == null && nose == null && type == null) return;

        Tool t = tools.get(n);
        if (t == null) {
            if (kind == MachineKind.LATHE) t = new Tool(n, type != null ? type : Type.OD, 0, 0.4, "T" + n);
            else t = new Tool(n, type != null ? type : Type.FLAT, 6.0, 0, "T" + n);
            tools.put(n, t);
        } else if (type != null) {
            t.type = type;
        }
        t.name = c.trim();
        if (kind == MachineKind.LATHE) {
            if (type == Type.GROOVE && t.diameter <= 0) t.diameter = 2.0;
            if (type == Type.DRILL && t.diameter <= 0) t.diameter = 6.0;
            if ((t.type == Type.GROOVE || t.type == Type.DRILL)) {
                if (wid != null && t.type == Type.GROOVE) t.diameter = wid;
                else if (dia != null) t.diameter = dia;
            }
            if (nose != null && (t.type == Type.OD || t.type == Type.BORE)) t.noseRadius = nose;
        } else {
            if (dia != null && dia > 0) t.diameter = dia;
        }
    }

    private static Double parseD(String s) {
        try { double v = Double.parseDouble(s); return v >= 0 ? v : null; } catch (Exception e) { return null; }
    }

    private Type keyword(String u) {
        if (kind == MachineKind.MILL) {
            if (u.contains("BALL")) return Type.BALL;
            if (u.contains("ENGRAV") || u.contains("V-BIT") || u.contains("VBIT") || u.contains("CHAMFER")) return Type.ENGRAVER;
            if (u.contains("FACE")) return Type.FACE;
            if (u.contains("FLAT") || u.contains("END MILL") || u.contains("ENDMILL") || u.contains("DRILL")) return Type.FLAT;
            return null;
        }
        if (u.contains("DRILL")) return Type.DRILL;
        if (u.contains("GROOV") || u.contains("PART") || u.contains("CUT-OFF") || u.contains("CUTOFF")) return Type.GROOVE;
        if (u.contains("BORING") || Pattern.compile("\\bBORE\\b").matcher(u).find()) return Type.BORE;
        if (Pattern.compile("\\bOD\\b").matcher(u).find() || u.contains("TURN")) return Type.OD;
        return null;
    }
}
