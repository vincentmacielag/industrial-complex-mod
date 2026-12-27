/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.render.big;

import net.indcomplex.client.space.render.Plume;
import net.indcomplex.space.Big;
import net.indcomplex.space.Flight;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Pose;
import net.minecraft.world.phys.Vec3;

/** What only the big rockets have: water deluge, steam, hot-staging fire, entry plasma, sonic cone, catch sparks. */
public final class BigFx {
    private BigFx() {}

    /** A soft round puff at a world position. */
    public interface Puff { void at(Vec3 where, double size, int argb); }

    private static int event(MissionProfile p, Flight f, String name) {
        for (MissionProfile.Event e : p.events(f)) if (e.name().equals(name)) return e.tick();
        return Integer.MIN_VALUE;
    }

    /** day: 0.25 night to 1 noon, for the colour of water and steam. */
    public static void draw(Puff puff, Flight f, MissionProfile p, double t, float day) {
        double mx = f.mountPos.getX() + 0.5, my = f.mountPos.getY(), mz = f.mountPos.getZ() + 0.5;
        if (Big.ASCENT.equals(f.profile)) {
            water(puff, t, mx, my, mz, day);
            steam(puff, p, f, t, mx, my, mz, day);
        }
        for (int i = 0; i < p.bodies(f); i++) cone(puff, p, f, i, t);
        int hot = Big.ASCENT.equals(f.profile) ? event(p, f, Big.HOT_STAGING) : Integer.MIN_VALUE;
        if (hot != Integer.MIN_VALUE && t >= hot && t < hot + 90) stagingCloud(puff, p, f, hot, t, day);
        int caught = event(p, f, Big.CATCH);
        if (caught != Integer.MIN_VALUE && t >= caught - 4 && t < caught + 30) sparks(puff, p, f, caught, t);
    }

    /** Soft puffs thrown out round the ring at hot staging; they stay where the two parted and thin out. */
    private static void stagingCloud(Puff puff, MissionProfile p, Flight f, int hot, double t, float day) {
        double age = t - hot;
        Pose q = p.poseAt(f, 1, t - Math.min(age, 40) * 0.2);
        double yaw = Math.toRadians(-q.yaw()), tip = Math.toRadians(q.pitch()), h = BigModel.BOOSTER - 1;
        double ux = Math.sin(tip) * Math.sin(yaw), uy = Math.cos(tip), uz = Math.sin(tip) * Math.cos(yaw);
        Vec3 ring = new Vec3(q.x() + ux * h, q.y() + uy * h, q.z() + uz * h);
        Vec3 up = new Vec3(ux, uy, uz), a = up.cross(new Vec3(0, 0, 1)).normalize(), b = up.cross(a).normalize();
        double fade = Math.max(0, 1 - age / 90);
        for (int k = 0; k < 34; k++) {
            double turn = Math.PI * 2 * hash(k + 1200), out = 2.6 + Math.sqrt(age) * (0.2 + 0.35 * hash(k + 1201));
            double along = (hash(k + 1202) - 0.7) * (2 + age * 0.12);
            Vec3 at = ring.add(a.scale(Math.cos(turn) * out)).add(b.scale(Math.sin(turn) * out)).add(up.scale(along));
            int rgb = age < 10 && k % 3 == 0 ? 0xFFC890 : grey(k % 2 == 0 ? 0xE4E0DA : 0xB8B4B0, Math.max(0.6f, day));
            puff.at(at, 1.3 + Math.sqrt(age) * 0.36 + hash(k + 1203), argb(70 * fade * Math.min(1, age / 5), rgb));
        }
    }

    /** The deck sprays water from just before ignition until the rocket is well clear. */
    private static void water(Puff puff, double t, double x, double y, double z, float day) {
        if (t < -80 || t > 200) return;
        float on = (float) Math.max(0, Math.min(1, Math.min((t + 80) / 40, (200 - t) / 60)));
        for (int k = 0; k < 90; k++) {
            double a = hash(k) * Math.PI * 2, life = frac((t + 4000) * (0.03 + 0.02 * hash(k + 1)) + hash(k + 2));
            double out = 2.2 + life * (2 + 6 * hash(k + 3));
            double up = 4.2 + life * (3 + 3 * hash(k + 4)) - life * life * 9;
            puff.at(new Vec3(x + Math.cos(a) * out, y + Math.max(0.3, up), z + Math.sin(a) * out), 0.3 + life * 0.9,
                    argb(170 * on * (1 - life * 0.7), grey(0xD6ECFF, day)));
        }
    }

    /** Steam and smoke rolling far out from the mount once the engines are lit. */
    private static void steam(Puff puff, MissionProfile p, Flight f, double t, double x, double y, double z, float day) {
        if (t < 0 || t > 800) return;
        Pose q = p.poseAt(f, 0, Math.min(t, 400));
        float fade = (float) Math.max(0, Math.min(1, Math.min(t / 30, (800 - t) / 380)));
        for (int k = 0; k < 110; k++) {
            double a = hash(k + 500) * Math.PI * 2, wave = frac(t * (0.006 + 0.004 * hash(k + 501)) + hash(k + 502));
            if (t < 60 && wave > t / 60) continue;
            double out = 4 + Math.sqrt(wave) * (14 + 26 * hash(k + 503));
            double up = 0.6 + wave * wave * 16 * hash(k + 504);
            int colour = grey(q.lit() != 0 && wave < 0.12 ? 0xFFD8B0 : k % 3 == 0 ? 0xC9C5BE : 0xEBE9E6, day);
            puff.at(new Vec3(x + Math.cos(a) * out, y + up, z + Math.sin(a) * out), 2.2 + wave * 6.5, argb(170 * fade * (1 - wave * 0.85), colour));
        }
    }

    /** Quads on one flying body, in its own frame: hot-staging fire out of the booster's vented ring. */
    public static void onBody(Plume.Quads q, Flight f, MissionProfile p, int i, double t) {
        String model = p.model(f, i);
        int hot = Big.ASCENT.equals(f.profile) ? event(p, f, Big.HOT_STAGING) : Integer.MIN_VALUE;
        if (("anvil_booster".equals(model) || "anvil_stack".equals(model)) && hot != Integer.MIN_VALUE && t >= hot && t < hot + 50) hotStage(q, t - hot);
    }

    /**
     * The ship lights while still on the booster: a white core between the two, and thick tongues of fire that come out of
     * the slots of the ring and are bent back down along the booster.
     */
    private static void hotStage(Plume.Quads q, double age) {
        double fade = Math.min(1, (50 - age) / 20), grow = Math.min(1, age / 8), y0 = BigModel.BOOSTER - 0.9;
        // the bright core in the ring and above it
        for (int skin = 0; skin < 3; skin++) {
            double r = 2.7 + skin * 0.45;
            band(q, r * 0.6, y0 + 2.6, r, y0 + 0.4, argb(0, 0xFFD080), argb((200 - 55 * skin) * fade, skin == 0 ? 0xFFF8E0 : 0xFFB050));
            band(q, r, y0 + 0.4, r * 1.05, y0 - 2.2 - skin, argb((200 - 55 * skin) * fade, skin == 0 ? 0xFFF8E0 : 0xFFB050), argb(0, 0xFF6820));
        }
        for (int k = 0; k < 11; k++) {
            double a = Math.PI * 2 * (k + 0.5 * hash(k + 710)) / 11, flick = 0.75 + 0.25 * hash(k + 700 + (long) age / 3 * 97);
            double len = (2.4 + 2.2 * hash(k + 701)) * grow * flick + 0.4, drop = (3.5 + 4 * hash(k + 702)) * grow * flick;
            for (int layer = 0; layer < 2; layer++) {
                double[] last = null;
                int lastColour = 0;
                for (int n = 0; n <= 8; n++) {
                    double u = n / 8.0, out = 2.5 + Math.sin(u * Math.PI / 2) * len;
                    double wide = (layer == 0 ? 1.35 : 0.62) * (0.5 + 1.3 * u) * (1 - 0.6 * u * u);
                    double[] here = {Math.sin(a) * out, y0 - u * u * drop + Math.sin(u * 3) * 0.4, Math.cos(a) * out, wide};
                    int rgb = layer == 1 ? (u < 0.4 ? 0xFFF4C8 : 0xFFB848) : u < 0.35 ? 0xFFA838 : u < 0.7 ? 0xF06820 : 0x903820;
                    int colour = argb((layer == 0 ? 150 : 190) * fade * (1 - u) * (layer == 0 ? 1 : 1 - u), rgb);
                    if (last != null) {
                        tongue(q, last, here, lastColour, colour, a);
                    }
                    last = here;
                    lastColour = colour;
                }
            }
        }
    }

    /** A piece of a tongue of fire: widened round the ring and across it, so it has body from every side. */
    private static void tongue(Plume.Quads q, double[] a, double[] b, int ca, int cb, double turn) {
        double tx = Math.cos(turn), tz = -Math.sin(turn);
        double[][] ways = {{tx, 0, tz}, {0, 0.7, 0}};
        for (double[] w : ways) {
            float[] xyz = {(float) (a[0] - w[0] * a[3]), (float) (a[1] - w[1] * a[3]), (float) (a[2] - w[2] * a[3]),
                    (float) (a[0] + w[0] * a[3]), (float) (a[1] + w[1] * a[3]), (float) (a[2] + w[2] * a[3]),
                    (float) (b[0] + w[0] * b[3]), (float) (b[1] + w[1] * b[3]), (float) (b[2] + w[2] * b[3]),
                    (float) (b[0] - w[0] * b[3]), (float) (b[1] - w[1] * b[3]), (float) (b[2] - w[2] * b[3])};
            both(q, xyz, new int[] {ca, ca, cb, cb});
        }
    }

    /** Both faces of a quad, glowing. */
    private static void both(Plume.Quads q, float[] xyz, int[] colours) {
        q.quad(xyz, colours, true);
        float[] back = new float[12];
        int[] c = new int[4];
        for (int k = 0; k < 4; k++) { System.arraycopy(xyz, (3 - k) * 3, back, k * 3, 3); c[k] = colours[3 - k]; }
        q.quad(back, c, true);
    }

    private static void band(Plume.Quads q, double r0, double y0, double r1, double y1, int top, int end) {
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * i / 24, b = Math.PI * 2 * (i + 1) / 24;
            both(q, new float[] {(float) (Math.sin(a) * r0), (float) y0, (float) (Math.cos(a) * r0), (float) (Math.sin(b) * r0), (float) y0, (float) (Math.cos(b) * r0),
                    (float) (Math.sin(b) * r1), (float) y1, (float) (Math.cos(b) * r1), (float) (Math.sin(a) * r1), (float) y1, (float) (Math.cos(a) * r1)},
                    new int[] {top, top, end, end});
        }
    }

    /** 0 to 1: how hard the air is burning on the returning ship. */
    public static double plasmaPower(Flight f, MissionProfile p, double t) {
        if (!Big.RETURN.equals(f.profile)) return 0;
        int entry = event(p, f, Big.ENTRY), out = event(p, f, "entry_end"), lost = event(p, f, Big.SHIP_LOST);
        int end = out != Integer.MIN_VALUE ? out : lost;
        if (entry == Integer.MIN_VALUE || t < entry || t >= end) return 0;
        return Math.max(0, Math.min(1, Math.min((t - entry) / 120.0, (end - t) / 160.0 + (out == Integer.MIN_VALUE ? 1 : 0))));
    }

    /**
     * Entry heating. Blocks in the ship's own frame: +y to the nose, +z the belly; the air comes from +z and leaves towards
     * -z. eye = the camera in that frame. The heat on tiles and flaps is a coat that covers what it lies on (add = false), so
     * the hull never looks like glass; so is the glow beside the ship; only the trail behind it is added light. Nothing here
     * writes depth and nothing is drawn twice: the ship itself, drawn before, hides what is behind it.
     */
    public static void plasma(Plume.Quads q, Flight f, MissionProfile p, int i, double t, org.joml.Vector3f eye) {
        if (!"argosy_ship".equals(p.model(f, i))) return;
        double power = plasmaPower(f, p, t);
        if (power <= 0.01) return;
        double[] e = {eye.x, eye.y, eye.z};
        double fold = Math.toRadians((1 - Math.max(0, Math.min(1, p.poseAt(f, i, t).flaps()))) * 68);
        // Far off one depth step is more than a block (the long lens looks from a kilometre away). So everything that lies on the
        // ship is drawn a little nearer along the line of sight: it stays on the same spot of the picture and never flickers.
        double nearer = 1 - Math.min(0.002, 0.0005 + eye.length() * 1e-6);
        coat(slid(q, e, nearer), power, fold, t, e);
        halo(slid(q, e, 1 + 3 / Math.max(8, eye.length())), power, t, e);      // behind the flaps in the same way, or they look like glass
        rims(slid(q, e, nearer), power, fold, e);
        trail(q, power, t, e);
    }

    /** Moves every quad along the line of sight: same place in the picture, another depth. */
    private static Plume.Quads slid(Plume.Quads q, double[] e, double k) {
        return (xyz, argb, add) -> {
            for (int i = 0; i < 12; i++) xyz[i] = (float) (e[i % 3] + (xyz[i] - e[i % 3]) * k);
            q.quad(xyz, argb, add);
        };
    }

    /** How far the coat stands off the tiles. */
    private static final double LIFT = 0.1;

    /** The glowing tiles: belly half of the hull from skirt to nose, brighter towards the outline so it runs into the halo, and the front of the flaps. */
    private static void coat(Plume.Quads q, double power, double fold, double t, double[] e) {
        int rows = 44, cols = 30;
        double half = Math.toRadians(112), y0 = 0.25, y1 = 30.1;
        float[][] at = new float[(rows + 1) * (cols + 1)][];
        int[] col = new int[at.length];
        boolean[] seen = new boolean[at.length];
        for (int i = 0; i <= rows; i++) for (int j = 0; j <= cols; j++) {
            double y = y0 + (y1 - y0) * i / rows, th = -half + 2 * half * j / cols, r = hullAt(y) + LIFT, slope = (hullAt(y) - hullAt(y - 0.15)) / 0.15;
            double x = Math.sin(th) * r, z = Math.cos(th) * r, dx = e[0] - x, dy = e[1] - y, dz = e[2] - z;
            double face = (Math.sin(th) * dx - slope * dy + Math.cos(th) * dz) / Math.sqrt((1 + slope * slope) * (dx * dx + dy * dy + dz * dz));
            double ends = smooth((y - y0) / 3.2) * (0.35 + 0.65 * smooth((y1 - y) / 3.5)), limb = Math.pow(1 - Math.max(0, Math.min(1, face)), 3);
            double h = Math.pow(Math.max(0, Math.cos(th * Math.PI / 2 / half)), 1.15) * (0.6 + 0.26 * noise(th * 1.5, y * 0.2, t * 0.1) + 0.12 * noise(th * 7, y * 1.1, 5))
                    + 0.45 * limb * smooth((half - Math.abs(th)) / 0.5);
            h *= ends * (0.5 + 0.5 * power);
            int n = i * (cols + 1) + j;
            at[n] = new float[] {(float) x, (float) y, (float) z};
            seen[n] = face > 0;
            col[n] = argb(212 * smooth(h * 1.9) * Math.min(1, power * 1.6), heat(h));
        }
        for (int i = 0; i < rows; i++) for (int j = 0; j < cols; j++) {
            int n = i * (cols + 1) + j;
            int[] corner = {n, n + 1, n + cols + 2, n + cols + 1};
            if (!seen[n] && !seen[n + 1] && !seen[n + cols + 2] && !seen[n + cols + 1]) continue;      // the far side
            float[] xyz = new float[12];
            int[] c = new int[4];
            for (int k = 0; k < 4; k++) { System.arraycopy(at[corner[k]], 0, xyz, k * 3, 3); c[k] = col[corner[k]]; }
            q.quad(xyz, c, false);
        }
        int across = 5;
        for (int side = -1; side <= 1; side += 2)
            for (float[][] line : new float[][][] {BigModel.AFT_FLAP, BigModel.FORE_FLAP}) {
                int steps = (line.length - 1) * 3;
                double[][][] p = new double[steps + 1][across + 1][];
                int[][] c = new int[steps + 1][across + 1];
                for (int i = 0; i <= steps; i++) for (int j = 0; j <= across; j++) {
                    double[] o = outline(line, i / 3.0);
                    double u = j / (double) across;
                    p[i][j] = flap(side, fold, o[0], 3 + (o[1] - 3) * u);
                    double k = (0.3 + 0.7 * smooth(Math.min(i, steps - i) / 2.0)) * (0.7 + 0.5 * noise(o[0] * 0.05, u * 2 + side, t * 0.1)) * smooth(front(side, fold, p[i][j], e) / 0.45) * clear(p[i][j], e);
                    c[i][j] = argb(200 * k * smooth((u + 0.35) / 1.1) * Math.min(1, power * 1.3), heat((0.28 + 0.42 * u) * (0.6 + 0.4 * power)));
                }
                for (int i = 0; i < steps; i++) for (int j = 0; j < across; j++)
                    q.quad(quad(p[i][j], p[i][j + 1], p[i + 1][j + 1], p[i + 1][j]), new int[] {c[i][j], c[i][j + 1], c[i + 1][j + 1], c[i + 1][j]}, false);
            }
    }

    /**
     * The hot air in front of the belly, seen edge on: a band that starts where the camera sees the outline of the hull, goes
     * straight out from it and only ever gets fainter. The two sides meet at the nose, so there is no gap there.
     * It covers instead of adding light: added orange turns white in front of a blue sky.
     */
    private static void halo(Plume.Quads q, double power, double t, double[] e) {
        double[] off = {0, 0.35, 0.9, 1.7, 2.9, 4.6}, light = {190, 150, 95, 48, 17, 0};
        int[] rgb = {0xFFB868, 0xFFA050, 0xFF7C38, 0xF05840, 0xC03C68, 0x7030A0};
        int half = 20;
        double away = Math.max(0.01, Math.hypot(e[0], e[2])), turn = Math.atan2(e[0], e[2]), open = smooth((1 - (hullAt(10) + LIFT) / away) * 12);
        if (open <= 0) return;
        double top = 29.9;
        if (Math.abs(rim(top, e, away)) > 1) {      // seen from ahead or behind, the outline closes below the tip
            double low = 20;
            for (int k = 0; k < 24; k++) { double m = (low + top) / 2; if (Math.abs(rim(m, e, away)) > 1) top = m; else low = m; }
            top = low;
        }
        java.util.List<double[]> path = new java.util.ArrayList<>();
        for (int side = -1; side <= 1; side += 2) for (int n = 0; n <= 2 * half; n++) {
            int i = side < 0 ? n : 2 * half - n;
            double u = i / (double) half - 1, y = u <= 0 ? 20 + 19.8 * u : 20 + (top - 20) * (1 - (1 - u) * (1 - u));
            double slope = (hullAt(y) - hullAt(y - 0.15)) / 0.15, len = Math.sqrt(1 + slope * slope), r = hullAt(y) + LIFT;
            double th = turn + side * Math.acos(Math.max(-1, Math.min(1, rim(y, e, away))));
            double k = smooth((Math.cos(th) / len + 0.75) / 1.35) * smooth((y - 0.2) / 4) * (0.45 + 0.55 * smooth((31 - y) / 3.5)) * (0.75 + 0.5 * noise(y * 0.3, side * smooth((30 - y) / 6), t * 0.15)) * power * open;
            double[] here = {Math.sin(th) * r, y, Math.cos(th) * r, Math.sin(th) / len, -slope / len, Math.cos(th) / len, k};
            if (side > 0 && n == 0) {      // round the tip
                double[] a = path.get(path.size() - 1);
                for (int f = 1; f < 8; f++) {
                    double w = f / 8.0, x = a[3] + (here[3] - a[3]) * w, up = a[4] + (here[4] - a[4]) * w + 2 * w * (1 - w), z = a[5] + (here[5] - a[5]) * w, l = Math.max(1e-6, Math.sqrt(x * x + up * up + z * z));
                    path.add(new double[] {a[0] + (here[0] - a[0]) * w, y, a[2] + (here[2] - a[2]) * w, x / l, up / l, z / l, a[6] + (k - a[6]) * w});
                }
            }
            path.add(here);
        }
        for (int i = 1; i < path.size(); i++) for (int l = 0; l + 1 < off.length; l++) {
            double[] a = path.get(i - 1), b = path.get(i);
            q.quad(quad(out(a, off[l]), out(b, off[l]), out(b, off[l + 1]), out(a, off[l + 1])),
                    new int[] {argb(light[l] * a[6], rgb[l]), argb(light[l] * b[6], rgb[l]), argb(light[l + 1] * b[6], rgb[l + 1]), argb(light[l + 1] * a[6], rgb[l + 1])}, false);
        }
    }

    /** A soft rim off the edge of every flap; seen edge on it fades away instead of turning into a line. */
    private static void rims(Plume.Quads q, double power, double fold, double[] e) {
        for (int side = -1; side <= 1; side += 2)
            for (float[][] line : new float[][][] {BigModel.AFT_FLAP, BigModel.FORE_FLAP}) {
                int steps = (line.length - 1) * 3;
                double[] a = null, b = null, c = null;
                int c0 = 0, c1 = 0, none = argb(0, 0xFF5820);
                for (int i = 0; i <= steps; i++) {
                    double[] o = outline(line, i / 3.0), in = flap(side, fold, o[0], o[1]), mid = flap(side, fold, o[0], o[1] + 5), end = flap(side, fold, o[0], o[1] + 15);
                    double k = 120 * power * smooth(Math.min(i, steps - i) / 2.5) * smooth(Math.abs(front(side, fold, in, e)) / 0.45) * clear(in, e);
                    int n0 = argb(k, 0xFFB060), n1 = argb(k * 0.35, 0xFF7438);
                    if (a != null) {
                        q.quad(quad(a, in, mid, b), new int[] {c0, n0, n1, c1}, false);
                        q.quad(quad(b, mid, end, c), new int[] {c1, n1, none, none}, false);
                    }
                    a = in; b = mid; c = end; c0 = n0; c1 = n1;
                }
            }
    }

    /** Where the outline of the hull lies at height y as seen from e: the cosine of its angle from the camera, beyond 1 = none there. */
    private static double rim(double y, double[] e, double away) {
        double slope = (hullAt(y) - hullAt(y - 0.15)) / 0.15;
        return (hullAt(y) + LIFT + slope * (e[1] - y)) / away;
    }
    /** A flap's outline at step k (whole = its corners): height and width in pixels. */
    private static double[] outline(float[][] line, double k) {
        int i = Math.min(line.length - 2, (int) k);
        return new double[] {line[i][0] + (line[i + 1][0] - line[i][0]) * (k - i), line[i][1] + (line[i + 1][1] - line[i][1]) * (k - i)};
    }
    /** How squarely the tiled front of a flap faces the camera: 1 full on, 0 edge on, below 0 from behind. */
    private static double front(int side, double fold, double[] p, double[] e) {
        double x = e[0] - p[0], y = e[1] - p[1], z = e[2] - p[2];
        return (side * Math.sin(fold) * x + Math.cos(fold) * z) / Math.max(1e-6, Math.sqrt(x * x + y * y + z * z));
    }
    /** 0 when the hull stands between this point and the camera, 1 when it is in plain view. */
    private static double clear(double[] m, double[] e) {
        double vx = e[0] - m[0], vz = e[2] - m[2], flat = Math.max(1e-6, vx * vx + vz * vz), reach = -(m[0] * vx + m[2] * vz) / flat, level = m[1] + (e[1] - m[1]) * reach;
        if (reach <= 0 || reach > 1 || level < 0 || level > 30.5) return 1;
        return smooth((Math.abs(m[0] * vz - m[2] * vx) / Math.sqrt(flat) / Math.max(0.3, hullAt(level)) - 0.85) / 0.2);
    }

    /** The burning air behind the ship: soft strands that leave both flanks, always turned to the camera, and torn-off sparks. */
    private static void trail(Plume.Quads q, double power, double t, double[] e) {
        int thin = 30, wide = 14, steps = 10;
        double[] stop = {0, 0xFFD080, 0.2, 0xFF8A34, 0.42, 0xF0502C, 0.68, 0xB03460, 1, 0x4C2C98};
        for (int side = -1; side <= 1; side += 2) for (int s = 0; s < thin + wide; s++) {
            boolean broad = s >= thin;
            double share = broad ? (s - thin + 0.5) / wide : (s + hash(s * 7 + side + 1700)) / thin, y0 = 0.9 + 28.6 * share;
            double r = hullAt(y0) + 0.12, th = Math.toRadians(86 + 16 * hash(s * 5 + side + 1800)), seed = s * 3.7 + side * 41;
            double len = (12 + 15 * noise(y0 * 0.21 + side * 3.3, t * 0.045, 2)) * (0.4 + 0.6 * power) * (broad ? 1 : 0.7 + 0.5 * hash(s + 1900));
            double size = broad ? 1.9 : 0.3 + 0.45 * hash(s + 2000), ends = smooth(y0 / 3) * smooth((31.5 - y0) / 4);
            double[][] mid = new double[steps + 1][];
            for (int n = 0; n <= steps; n++) {
                double k = n / (double) steps;
                double x = Math.sin(th) * r * (1 + 0.12 * Math.sin(Math.PI * k) - 0.75 * smooth(k)) + (noise(seed, k * 3 - t * 0.11, 9) - 0.5) * 2.4 * k;
                mid[n] = new double[] {side * x, y0 + (13 - y0) * 0.22 * k, Math.cos(th) * r - k * len};
            }
            double[] l0 = null, r0 = null;
            int c0 = 0;
            for (int n = 0; n <= steps; n++) {
                double k = n / (double) steps;
                double[] a = mid[Math.max(0, n - 1)], b = mid[Math.min(steps, n + 1)], m = mid[n];
                double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], vx = e[0] - m[0], vy = e[1] - m[1], vz = e[2] - m[2];
                double wx = dy * vz - dz * vy, wy = dz * vx - dx * vz, wz = dx * vy - dy * vx, w = Math.max(1e-6, Math.sqrt(wx * wx + wy * wy + wz * wz));
                double g = size * (0.4 + 1.4 * k) / w, near = Math.sqrt(vx * vx + vy * vy + vz * vz);
                int rgb = 0;
                for (int c = 2; c < stop.length; c += 2)
                    if (k <= stop[c]) { rgb = mix((int) stop[c - 1], (int) stop[c + 1], (k - stop[c - 2]) / (stop[c] - stop[c - 2])); break; }
                double shade = (broad ? 60 : 105) * power * ends * smooth(k / 0.15) * Math.pow(1 - k, 1.35) * (0.35 + 1.3 * noise(k * 3.2 - t * 0.16, seed, 4)) * smooth((near - 1) / 4)
                        * smooth((w / Math.max(1e-6, near * Math.sqrt(dx * dx + dy * dy + dz * dz)) - 0.16) / 0.3);      // looked at along its length a strand is only a blot
                // a strand that passes in front of the hull is left out softly: the sheltered side stays dark and solid
                double flat = vx * vx + vz * vz, reach = -(m[0] * vx + m[2] * vz) / Math.max(1e-6, flat), miss = Math.abs(m[0] * vz - m[2] * vx) / Math.sqrt(Math.max(1e-6, flat));
                double level = m[1] + vy * reach, over = reach < 0 && level > -1 && level < 31 ? smooth((miss / (Math.max(0.6, hullAt(level)) + 1.5 * smooth((11 - level) / 3)) - 0.75) / 0.6) : 1;
                shade *= 0.12 + 0.88 * over;
                int c1 = argb(shade, rgb);
                double[] l1 = {m[0] - wx * g, m[1] - wy * g, m[2] - wz * g}, r1 = {m[0] + wx * g, m[1] + wy * g, m[2] + wz * g};
                if (n > 0) {
                    q.quad(quad(l0, mid[n - 1], m, l1), new int[] {c0 & 0xFFFFFF, c0, c1, c1 & 0xFFFFFF}, true);
                    q.quad(quad(mid[n - 1], r0, r1, m), new int[] {c0, c0 & 0xFFFFFF, c1 & 0xFFFFFF, c1}, true);
                }
                l0 = l1; r0 = r1; c0 = c1;
            }
        }
        for (int k = 0; k < 60; k++) {
            double life = (t * (0.035 + 0.03 * hash(k + 1400)) + hash(k + 1401)) % 1.0;
            double y = 31 * hash(k + 1402), side = (hash(k + 1403) - 0.5) * 2;
            double x = side * (hullAt(y) * (1 - life * 0.6) + 0.4), z = -life * (6 + 14 * hash(k + 1404)), r = 0.09 * (1 - life * 0.6);
            int c = argb(235 * power * (1 - life), life < 0.35 ? 0xFFF4C0 : 0xFF9030), none = argb(0, 0xFF5010);
            q.quad(quad(new double[] {x - r, y, z}, new double[] {x, y - r, z}, new double[] {x, y, z - 1.2}, new double[] {x, y + r, z}), new int[] {c, c, none, c}, true);
        }
    }

    /** The colour of hot tiles, 0 dull red to 1 near white. */
    private static int heat(double h) {
        double[] stop = {0, 0x4A1410, 0.2, 0x9C2410, 0.42, 0xF0581C, 0.65, 0xFF9A3C, 0.86, 0xFFCC78, 1.05, 0xFFF0C8};
        for (int c = 2; c < stop.length; c += 2)
            if (h <= stop[c]) return mix((int) stop[c - 1], (int) stop[c + 1], (h - stop[c - 2]) / (stop[c] - stop[c - 2]));
        return (int) stop[stop.length - 1];
    }
    private static double[] out(double[] at, double d) { return new double[] {at[0] + at[3] * d, at[1] + at[4] * d, at[2] + at[5] * d}; }
    /** A point just in front of a flap: y up the hull and d out from the hinge in pixels (as BigModel.at), in blocks. */
    private static double[] flap(int side, double fold, double y, double d) {
        double cos = Math.cos(fold), sin = Math.sin(fold), z = 3.1;
        return new double[] {side * (BigModel.hull((float) y) - 1.2 + d * cos + z * sin) / 16, y / 16, (-d * sin + z * cos) / 16};
    }

    private static double smooth(double k) { k = Math.max(0, Math.min(1, k)); return k * k * (3 - 2 * k); }

    /** Smooth random noise 0 to 1: no period that can be seen. */
    private static double noise(double x, double y, double z) {
        long i = (long) Math.floor(x), j = (long) Math.floor(y), k = (long) Math.floor(z);
        double fx = smooth(x - i), fy = smooth(y - j), fz = smooth(z - k), out = 0;
        for (int c = 0; c < 8; c++) {
            int a = c & 1, b = c >> 1 & 1, d = c >> 2;
            out += hash((i + a) * 73856093L ^ (j + b) * 19349663L ^ (k + d) * 83492791L) * (a == 1 ? fx : 1 - fx) * (b == 1 ? fy : 1 - fy) * (d == 1 ? fz : 1 - fz);
        }
        return out;
    }

    private static double hullAt(double y) { return BigModel.hull((float) (Math.min(30, Math.max(0, y)) * 16)) / 16.0; }
    private static float[] quad(double[] a, double[] b, double[] c, double[] d) {
        return new float[] {(float) a[0], (float) a[1], (float) a[2], (float) b[0], (float) b[1], (float) b[2],
                (float) c[0], (float) c[1], (float) c[2], (float) d[0], (float) d[1], (float) d[2]};
    }
    private static int mix(int a, int b, double k) {
        int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k);
        int g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * k);
        return r << 16 | g << 8 | bl;
    }

    /** A vapour ring round a body dropping back through the speed of sound. */
    private static void cone(Puff puff, MissionProfile p, Flight f, int i, double t) {
        Pose q = p.poseAt(f, i, t);
        if (!q.visible() || q.altM() > 20000 || q.speedMs() > 380 || q.speedMs() < 310) return;
        if (p.poseAt(f, i, t - 4).speedMs() <= q.speedMs()) return;              // only on the way down
        double k = 1 - Math.abs(q.speedMs() - 345) / 35;
        String model = p.model(f, i);
        double h = BigModel.height(model) * 0.55;
        for (int j = 0; j < 24; j++) {
            double a = Math.PI * 2 * j / 24;
            puff.at(new Vec3(q.x() + Math.cos(a) * 4.6, q.y() + h + (hash(j) - 0.5), q.z() + Math.sin(a) * 4.6), 1.4, argb(130 * k, 0xF4F8FF));
        }
    }

    private static void sparks(Puff puff, MissionProfile p, Flight f, int caught, double t) {
        boolean back = Big.RETURN.equals(f.profile);
        int body = back ? 0 : 1;
        Pose q = p.poseAt(f, body, caught);
        double pin = (back ? BigModel.SHIP_PIN : BigModel.BOOSTER_PIN) / 16.0, yaw = Math.toRadians(-q.yaw()), age = t - caught + 4;
        for (int s = -1; s <= 1; s += 2) {
            Vec3 at = new Vec3(q.x() + s * 2.8 * Math.cos(yaw), q.y() + pin, q.z() - s * 2.8 * Math.sin(yaw));
            for (int k = 0; k < 9; k++) {
                Vec3 dir = new Vec3(hash(k + 900) - 0.5, hash(k + 901) * 0.4, hash(k + 902) - 0.5);
                puff.at(at.add(dir.scale(age * 0.35)).add(0, -age * age * 0.004, 0), 0.14, argb(255 * (1 - age / 34), 0xFFD060));
            }
        }
    }

    private static int argb(double a, int rgb) { return (int) Math.max(0, Math.min(255, a)) << 24 | rgb; }
    private static int grey(int rgb, float day) {
        int r = (int) ((rgb >> 16 & 255) * day), g = (int) ((rgb >> 8 & 255) * day), b = (int) ((rgb & 255) * day);
        return r << 16 | g << 8 | b;
    }
    private static double frac(double x) { return x - Math.floor(x); }
    private static double hash(long n) {
        long h = n * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h >>> 11) * 0x1.0p-53;
    }
}
