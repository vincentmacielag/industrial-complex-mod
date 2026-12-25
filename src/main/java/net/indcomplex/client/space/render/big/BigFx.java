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

    /** Quads on one flying body, in its own frame: entry plasma on the ship, hot-staging fire out of the booster's vented ring. */
    public static void onBody(Plume.Quads q, Flight f, MissionProfile p, int i, double t) {
        String model = p.model(f, i);
        if ("argosy_ship".equals(model)) plasma(q, plasmaPower(f, p, t), p.poseAt(f, i, t).flaps(), t);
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
     * Entry heating: the light is on the belly. A white to orange skin over the tiles, a bright rim along the flap edges, the
     * bow shock as a thin bright edge standing just off the belly, and a few short soft wisps off the sides and flap tips.
     * Blocks in the ship's own frame: +y to the nose, +z the belly; the air comes from +z and leaves towards -z.
     */
    private static void plasma(Plume.Quads q, double power, double flaps, double t) {
        if (power <= 0.01) return;
        int rows = 30, cols = 16;
        double[][] skins = {{0.09, 122, 92}, {0.3, 68, 100}, {0.65, 34, 105}};
        int[][] colour = {{0xFFF2D0, 0xFF8830}, {0xFFB060, 0xFF5820}, {0xFF6840, 0xC02860}};
        for (int skin = 0; skin < 3; skin++) for (int i = 0; i < rows; i++) for (int j = 0; j < cols; j++) {
            double y0 = 0.1 + 29.9 * i / rows, y1 = 0.1 + 29.9 * (i + 1) / rows, half = skins[skin][2];
            double a = Math.toRadians(-half + 2 * half * j / cols), b = Math.toRadians(-half + 2 * half * (j + 1) / cols);
            float[] xyz = new float[12];
            int[] argb = new int[4];
            double[][] at = {{a, y0}, {b, y0}, {b, y1}, {a, y1}};
            for (int k = 0; k < 4; k++) {
                double th = at[k][0], y = at[k][1], r = hullAt(y) + skins[skin][0];
                xyz[k * 3] = (float) (Math.sin(th) * r);
                xyz[k * 3 + 1] = (float) y;
                xyz[k * 3 + 2] = (float) (Math.cos(th) * r);
                double side = Math.max(0, Math.cos(th * 90 / half)), ends = Math.min(1, Math.min((y + 0.5) / 2.5, (31 - y) / 2));
                double flick = 0.88 + 0.12 * Math.sin(t * 0.8 - y * 0.9 + skin * 2);
                argb[k] = argb(skins[skin][1] * power * Math.pow(side, 0.7) * ends * flick, mix(colour[skin][1], colour[skin][0], side * side));
            }
            both(q, xyz, argb);
        }
        // the bow shock: seen from the side, a bright line that stands off the belly and curls round the nose
        for (int i = 0; i < 36; i++) {
            double y0 = -0.4 + 31.6 * i / 36, y1 = -0.4 + 31.6 * (i + 1) / 36;
            double[][] layer = {{0.35, 0}, {0.9, 165}, {1.15, 120}, {2.1, 0}};
            int[] rgb = {0xFF7028, 0xFFF0C8, 0xFFA040, 0xD03868};
            for (int l = 0; l + 1 < layer.length; l++) {
                int c0 = argb(layer[l][1] * power * ends(y0), rgb[l]), c1 = argb(layer[l][1] * power * ends(y1), rgb[l]);
                int d0 = argb(layer[l + 1][1] * power * ends(y0), rgb[l + 1]), d1 = argb(layer[l + 1][1] * power * ends(y1), rgb[l + 1]);
                both(q, new float[] {0, (float) y0, (float) (shock(y0) + layer[l][0]), 0, (float) y1, (float) (shock(y1) + layer[l][0]),
                        0, (float) y1, (float) (shock(y1) + layer[l + 1][0]), 0, (float) y0, (float) (shock(y0) + layer[l + 1][0])},
                        new int[] {c0, c1, d1, d0});
            }
        }
        // a rim of fire along the outer edge of all four flaps
        double fold = Math.toRadians((1 - Math.max(0, Math.min(1, flaps))) * 68);
        for (int side = -1; side <= 1; side += 2)
            for (float[][] outline : new float[][][] {BigModel.AFT_FLAP, BigModel.FORE_FLAP})
                for (int i = 0; i + 1 < outline.length; i++) {
                    double[] p0 = edge(side, fold, outline[i], 0), p1 = edge(side, fold, outline[i + 1], 0);
                    double[] o0 = edge(side, fold, outline[i], 11), o1 = edge(side, fold, outline[i + 1], 11);
                    double[] i0 = edge(side, fold, outline[i], -7), i1 = edge(side, fold, outline[i + 1], -7);
                    int bright = argb(230 * power, 0xFFE8B0), none = argb(0, 0xFF5820);
                    both(q, quad(p0, p1, o1, o0), new int[] {bright, bright, none, none});
                    both(q, quad(i0, i1, p1, p0), new int[] {none, none, bright, bright});
                }
        // a few short, wide, soft wisps that leave the side edges and the flap tips, splaying out and clear of the back
        for (int side = -1; side <= 1; side += 2) for (int k = 0; k < 5; k++) {
            boolean tip = k >= 3;
            double y = tip ? (k == 3 ? 4.5 : 24.5) : 3 + 9.5 * k;
            double x = side * (tip ? hullAt(y) + (k == 3 ? 2.9 : 1.5) * Math.cos(fold) : hullAt(y) * 0.98);
            double beat = 0.8 + 0.2 * Math.sin(t * 0.6 + k * 2.1 + side);
            double len = (tip ? 4.2 : 3.2) * beat;
            double[] last = null;
            int lastColour = 0;
            for (int n = 0; n <= 6; n++) {
                double u = n / 6.0;
                double[] here = {x + side * u * len * 0.75 + Math.sin(t * 0.5 + k - u * 5) * u * 0.25, y - u * 1.2, 0.3 - u * len * 0.55, 0.45 + 1.1 * u};
                int c = argb(105 * power * (1 - u) * Math.min(1, 0.35 + u * 3), u < 0.3 ? 0xFFC880 : u < 0.65 ? 0xFF7040 : 0xB03878);
                if (last != null) {
                    both(q, quad(new double[] {last[0], last[1] - last[3], last[2]}, new double[] {here[0], here[1] - here[3], here[2]},
                            new double[] {here[0], here[1], here[2]}, new double[] {last[0], last[1], last[2]}), new int[] {argb(0, 0xFF5820), argb(0, 0xFF5820), c, lastColour});
                    both(q, quad(new double[] {last[0], last[1], last[2]}, new double[] {here[0], here[1], here[2]},
                            new double[] {here[0], here[1] + here[3], here[2]}, new double[] {last[0], last[1] + last[3], last[2]}), new int[] {lastColour, c, argb(0, 0xFF5820), argb(0, 0xFF5820)});
                }
                last = here;
                lastColour = c;
            }
        }
    }
    private static double hullAt(double y) { return BigModel.hull((float) (Math.min(30, Math.max(0, y)) * 16)) / 16.0; }
    private static double ends(double y) { return Math.max(0, Math.min(1, Math.min((y + 0.4) / 3, (31.2 - y) / 2))); }
    /** How far in front of the axis the shock stands at height y. */
    private static double shock(double y) { return y <= 30 ? hullAt(y) : Math.max(0, hullAt(30) - (y - 30) * 0.5); }
    /** A point of a flap outline {height, width} in pixels, moved out by more, turned with the flap; blocks. */
    private static double[] edge(int side, double fold, float[] at, double more) {
        double root = BigModel.hull(at[0]) - 1.2, d = at[1] + more;
        return new double[] {side * (root + d * Math.cos(fold)) / 16, at[0] / 16.0, (-d * Math.sin(fold) + 2.6 * Math.cos(fold)) / 16};
    }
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
