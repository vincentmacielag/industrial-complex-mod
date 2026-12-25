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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Incremental G-code material-removal simulator (GAME SIMULATION - not a real cut).
 * Lathe: tool x = radius. Mill: tool x,y measured from the stock's minimum corner. See {@link ToolState}.
 */
public final class Simulator {
    private static final double TAN59 = Math.tan(Math.toRadians(59));
    private static final double RELIEF = 0.7;     // tool back-clearance slope (OD turning / boring)

    private final MachineKind kind;
    private final StockSpec stock;
    private final ToolTable tools;
    private final ProgramParser.Result path;
    private final LatheProfile lathe;
    private final MillHeightfield mill;
    private final List<String> warnings = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();

    // stepping state
    private int seg = 1;
    private double segOff = 0, dist = 0;
    private double cx, cy, cz;
    private boolean lastCutting = false;
    private boolean lastRapid = false, lastSpindle = false;
    private int lastTool = 1;

    // geometry caches
    private final double dz, cellX, cellY, sampleSpacing;

    public Simulator(MachineKind kind, String programText) { this(kind, programText, null, null); }

    public Simulator(MachineKind kind, String programText, StockSpec stockOverride, ToolTable toolsOverride) {
        this.kind = kind;
        String text = programText == null ? "" : programText;
        StockSpec s = stockOverride != null ? stockOverride : StockSpec.parse(text, kind);
        if (s.kind != kind) throw new IllegalArgumentException("stock kind does not match machine kind");
        this.stock = s;
        this.tools = toolsOverride != null ? toolsOverride : ToolTable.parse(text, kind);
        if (stockOverride == null && s.inferred) warnings.add("No (STOCK ...) header: stock inferred from toolpath as " + s);
        this.path = ProgramParser.parse(text, kind, s);
        for (String w : path.warnings) addWarning(w);
        errors.addAll(path.errors);
        if (kind == MachineKind.LATHE) {
            lathe = new LatheProfile(s.diameterMm, s.lengthMm);
            mill = null;
            dz = s.lengthMm / LatheProfile.N;
            cellX = cellY = 0;
            sampleSpacing = Math.max(0.05, Math.min(0.25, dz * 0.5));
        } else {
            lathe = null;
            mill = new MillHeightfield(s.sizeXMm, s.sizeYMm, s.sizeZMm);
            dz = 0;
            cellX = s.sizeXMm / MillHeightfield.N;
            cellY = s.sizeYMm / MillHeightfield.N;
            sampleSpacing = GUtil.clamp(0.8 * Math.min(cellX, cellY), 0.1, 2.0);
        }
        // tools used but not defined
        Set<Integer> used = new HashSet<>();
        for (int i = 1; i < path.n; i++) used.add((int) path.tool[i]);
        for (int t : used) if (!tools.has(t)) addWarning("Tool T" + t + " is not defined, using T1");
        if (path.n <= 1) addWarning("Program contains no moves");
        cx = path.x[0]; cy = path.y[0]; cz = path.z[0];
    }

    // ------------------------------------------------------------------ public API
    public MachineKind kind() { return kind; }
    public StockSpec stock() { return stock; }
    public ToolTable toolTable() { return tools; }
    public LatheProfile latheProfile() { return lathe; }
    public MillHeightfield millHeightfield() { return mill; }
    public SimResult result() { return kind == MachineKind.LATHE ? lathe : mill; }

    public List<String> warnings() { return warnings; }
    public List<String> errors() { return errors; }
    public double totalPathMm() { return path.total(); }
    public boolean done() { return seg >= path.n; }
    public double progress() {
        double t = path.total();
        if (t <= 0 || done()) return 1.0;
        return Math.min(1.0, dist / t);
    }
    /** Source line of the segment currently being executed (1-based), or 0. */
    public int currentLine() { return path.n > 1 ? path.line[Math.min(seg, path.n - 1)] : 0; }

    public ToolState tool() {
        return new ToolState(cx, cy, cz, lastTool, lastSpindle, lastRapid, lastCutting);
    }

    /** Advances the tool by travelMm along the path, cutting as it goes. Returns true while the program is still running. */
    public boolean step(double travelMm) {
        lastCutting = false;
        double remaining = travelMm;
        while (remaining > 0 && seg < path.n) {
            double segLen = path.cum[seg] - path.cum[seg - 1];
            double left = segLen - segOff;
            double adv = Math.min(remaining, left);
            if (adv > 0) {
                double t0 = segLen > 0 ? segOff / segLen : 0, t1 = segLen > 0 ? (segOff + adv) / segLen : 1;
                if (stretch(seg, t0, t1)) lastCutting = true;
            }
            segOff += adv; remaining -= adv; dist += adv;
            if (segOff >= segLen - 1e-12) { seg++; segOff = 0; }
        }
        if (seg >= path.n && path.n > 0) {
            int s = path.n - 1;
            cx = path.x[s]; cy = path.y[s]; cz = path.z[s];
        }
        return !done();
    }

    /** Decimated toolpath for a GUI preview: rows of {x, y, z, rapidFlag(0/1)} in the same coordinates as {@link #tool()}. */
    public List<double[]> previewPolyline(int maxPoints) {
        List<double[]> out = new ArrayList<>();
        int n = path.n;
        if (n == 0 || maxPoints <= 0) return out;
        if (maxPoints < 2) maxPoints = 2;
        int stride = Math.max(1, (int) Math.ceil((double) n / maxPoints));
        List<Integer> idx = new ArrayList<>();
        for (;;) {
            idx.clear();
            for (int i = 0; i < n; i++) {
                boolean take = i == 0 || i == n - 1 || i % stride == 0
                        || (i > 0 && (path.flags[i] & ProgramParser.F_RAPID) != (path.flags[i - 1] & ProgramParser.F_RAPID));
                if (take) idx.add(i);
            }
            if (idx.size() <= maxPoints || stride >= n) break;
            stride *= 2;
        }
        while (idx.size() > maxPoints) idx.remove(idx.size() / 2);
        for (int i : idx)
            out.add(new double[]{path.x[i], path.y[i], path.z[i], i > 0 && (path.flags[i] & ProgramParser.F_RAPID) != 0 ? 1 : 0});
        return out;
    }

    // ------------------------------------------------------------------ internals
    private void addWarning(String w) {
        if (warnings.size() < 300 && seen.add(w)) warnings.add(w);
    }

    private ToolTable.Tool toolFor(int n) {
        ToolTable.Tool t = tools.get(n);
        return t != null ? t : tools.get(1);
    }

    /** Sample the sub-segment [t0,t1] of segment s. Returns true if material was removed. */
    private boolean stretch(int s, double t0, double t1) {
        double ax = path.x[s - 1], ay = path.y[s - 1], az = path.z[s - 1];
        double bx = path.x[s], by = path.y[s], bz = path.z[s];
        double len = (t1 - t0) * (path.cum[s] - path.cum[s - 1]);
        int ns = Math.max(1, (int) Math.ceil(len / sampleSpacing));
        int flags = path.flags[s];
        boolean rapid = (flags & ProgramParser.F_RAPID) != 0, spindle = (flags & ProgramParser.F_SPINDLE) != 0;
        int tn = path.tool[s];
        ToolTable.Tool tl = toolFor(tn);
        boolean cut = false;
        double px = cx, py = cy, pz = cz;
        for (int k = 1; k <= ns; k++) {
            double f = t0 + (t1 - t0) * k / ns;
            px = ax + (bx - ax) * f; py = ay + (by - ay) * f; pz = az + (bz - az) * f;
            if (tl == null) continue;
            if (!spindle) {
                if (wouldCut(px, py, pz, tl)) addWarning("L" + path.line[s] + ": tool T" + tn + " contacts stock with spindle OFF (crash), no material removed");
            } else if (apply(px, py, pz, tl, true)) {
                cut = true;
                if (rapid) addWarning("L" + path.line[s] + ": G0 rapid into stock");
            }
        }
        cx = px; cy = py; cz = pz;
        lastRapid = rapid; lastSpindle = spindle; lastTool = tn;
        return cut;
    }

    private boolean wouldCut(double x, double y, double z, ToolTable.Tool t) { return apply(x, y, z, t, false); }

    private boolean apply(double x, double y, double z, ToolTable.Tool t, boolean commit) {
        return kind == MachineKind.LATHE ? cutLathe(x, z, t, commit) : cutMill(x, y, z, t, commit);
    }

    // ------------------------------------------------------------------ lathe removal
    private boolean cutLathe(double xp, double zp, ToolTable.Tool t, boolean commit) {
        final float[] outer = lathe.outerRadius, inner = lathe.innerRadius;
        final double R = lathe.stockDiameterMm / 2;
        if (zp >= 0 && t.type != ToolTable.Type.GROOVE) return false;
        int iMax = (int) Math.floor(-zp / dz - 0.5);
        if (iMax >= LatheProfile.N) iMax = LatheProfile.N - 1;
        boolean changed = false;
        switch (t.type) {
            case GROOVE: {
                double w = t.diameter > 0 ? t.diameter : 2.0;
                if (xp >= R) return false;
                int lo = Math.max(0, (int) Math.ceil(-zp / dz - 0.5));
                int hi = Math.min(LatheProfile.N - 1, (int) Math.floor((w - zp) / dz - 0.5));
                double xc = Math.max(xp, 0);
                for (int i = lo; i <= hi; i++) {
                    if (xc < outer[i] - 1e-4) { changed = true; if (commit) outer[i] = (float) xc; }
                }
                if (commit && changed && hi >= lo && !lathe.isParted() && -zp > 0.01) {
                    boolean gone = true;
                    for (int i = lo; i <= hi && gone; i++) gone = outer[i] <= inner[i] + 0.02f || outer[i] < 0.05f;
                    if (gone) lathe.cutOffAt = (float) (-zp);
                }
                return changed;
            }
            case DRILL: {
                if (iMax < 0) return false;
                if (Math.abs(xp) > 0.6) {
                    if (commit && zp < -0.01) addWarning("Drill T" + t.number + " is off the centerline (X" + String.format(java.util.Locale.ROOT, "%.2f", xp * 2) + "), no hole made");
                    return false;
                }
                double rd = t.diameter / 2;
                for (int i = 0; i <= iMax; i++) {
                    double zi = -(i + 0.5) * dz;
                    double rad = Math.min(rd, (zi - zp) * TAN59);
                    if (rad > inner[i] + 1e-4) { changed = true; if (commit) inner[i] = (float) rad; }
                }
                return changed;
            }
            case BORE: {
                if (iMax < 0 || xp >= R) return false;
                double r = t.noseRadius > 0 ? t.noseRadius : 0.2;
                double xc = xp - r, zc = zp + r;
                for (int i = iMax; i >= 0; i--) {
                    double zi = -(i + 0.5) * dz;
                    double rho;
                    if (zi >= zc) { rho = xp - RELIEF * (zi - zc); if (rho <= 0) break; }
                    else { double e = zi - zc; rho = xc + Math.sqrt(Math.max(0, r * r - e * e)); }
                    if (rho > inner[i] + 1e-4) {
                        changed = true;
                        if (commit) {
                            if (inner[i] < 1e-4 && rho > 0.8) addWarning("Boring bar T" + t.number + " cutting solid material (no pilot hole drilled)");
                            inner[i] = (float) rho;
                        }
                    }
                }
                return changed;
            }
            default: { // OD turning
                if (iMax < 0 || xp >= R) return false;
                double r = t.noseRadius > 0 ? t.noseRadius : 0.4;
                double xc = xp + r, zc = zp + r;
                for (int i = iMax; i >= 0; i--) {
                    double zi = -(i + 0.5) * dz;
                    double rho;
                    if (zi >= zc) { rho = xp + RELIEF * (zi - zc); if (rho >= R) break; }
                    else { double e = zi - zc; rho = xc - Math.sqrt(Math.max(0, r * r - e * e)); }
                    if (rho < 0) rho = 0;
                    if (rho < outer[i] - 1e-4) { changed = true; if (commit) outer[i] = (float) rho; }
                }
                return changed;
            }
        }
    }

    // ------------------------------------------------------------------ mill removal
    private boolean cutMill(double x, double y, double z, ToolTable.Tool t, boolean commit) {
        if (z >= 0) return false;
        final int N = MillHeightfield.N;
        final float[] top = mill.top;
        final double sizeZ = mill.sizeZMm;
        final double r = Math.max(0.05, t.effectiveRadius());
        final boolean ball = t.isBall();
        final double reach = ball ? r : Math.max(r, 0.55 * Math.max(cellX, cellY));
        int i0 = Math.max(0, (int) Math.floor((x - reach) / cellX - 0.5));
        int i1 = Math.min(N - 1, (int) Math.ceil((x + reach) / cellX - 0.5));
        int j0 = Math.max(0, (int) Math.floor((y - reach) / cellY - 0.5));
        int j1 = Math.min(N - 1, (int) Math.ceil((y + reach) / cellY - 0.5));
        if (i0 > i1 || j0 > j1) return false;
        final double reach2 = reach * reach;
        final float flatTop = (float) Math.max(0, sizeZ + z);
        boolean changed = false;
        for (int j = j0; j <= j1; j++) {
            double dy = (j + 0.5) * cellY - y;
            double dy2 = dy * dy;
            if (dy2 > reach2) continue;
            int row = j * N;
            for (int i = i0; i <= i1; i++) {
                double dx = (i + 0.5) * cellX - x;
                double d2 = dx * dx + dy2;
                if (d2 > reach2) continue;
                float nt;
                if (ball) {
                    double h = z + r - Math.sqrt(Math.max(0, r * r - d2));
                    nt = (float) Math.max(0, Math.min(sizeZ, sizeZ + h));
                } else nt = flatTop;
                int idx = row + i;
                if (nt < top[idx] - 1e-4f) { changed = true; if (commit) top[idx] = nt; }
            }
        }
        return changed;
    }
}
