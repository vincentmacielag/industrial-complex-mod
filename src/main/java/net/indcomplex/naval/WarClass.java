/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.naval;

/** Warship classes. Dimensions in blocks, model space: x = left, y = up from keel, z = forward (bow). */
public enum WarClass {
    //            id         len  half  draft deck  hp   speed accel turn  pref seats
    PATROL  ("patrol",     9f, 1.3f, 0.7f, 1.3f,  70f, 0.55, 0.020, 3.0, 34, 0),
    CORVETTE("corvette",  20f, 2.1f, 1.2f, 2.0f, 160f, 0.34, 0.008, 1.6, 42, 0),
    FRIGATE ("frigate",   32f, 2.9f, 1.5f, 2.4f, 280f, 0.28, 0.006, 1.2, 50, 0),
    DESTROYER("destroyer",44f, 3.6f, 1.8f, 2.8f, 420f, 0.26, 0.005, 0.9, 58, 0),
    GUNBOAT ("gunboat",   14f, 1.9f, 1.0f, 1.8f, 180f, 0.42, 0.012, 2.2, 40, 4);

    public static final int GUN = 0, ROCKET = 1, MG = 2;
    /** A weapon mount: type, position (blocks, model space), rest yaw (deg, 0 = forward). */
    public record Mount(int type, float x, float y, float z) {
        public float restYaw() { return z >= 0 ? 0f : 180f; }
    }

    public final String id;
    /** Real-size factor: model/design units -> blocks (1 block = 1 m). */
    public final float k;
    public final float len, half, draft, deck, hp;
    public final double speed, accel, turn;
    public final int prefRange, seats;
    public final Mount[] mounts;

    WarClass(String id, float len, float half, float draft, float deck, float hp, double speed, double accel, double turn, int pref, int seats) {
        float kk = switch (id) { case "patrol" -> 2.0f; case "corvette" -> 3.5f; case "frigate" -> 2.6f; case "destroyer" -> 2.5f; default -> 2.1f; };
        this.k = kk;
        this.id = id; this.len = len * kk; this.half = half * kk; this.draft = draft * kk; this.deck = deck * kk; this.hp = hp;
        this.speed = speed; this.accel = accel; this.turn = turn; this.prefRange = switch (id) { case "patrol" -> 45; case "corvette" -> 75; case "frigate" -> 90; case "destroyer" -> 100; default -> 60; }; this.seats = seats;
        Mount[] raw = switch (id) {
            case "patrol" -> new Mount[]{ new Mount(MG, 0, 1.5f, 2.9f) };
            case "corvette" -> new Mount[]{ new Mount(GUN, 0, 2.0f, 6.2f), new Mount(MG, 1.45f, 3.7f, -0.4f), new Mount(MG, -1.45f, 3.7f, -0.4f) };
            case "frigate" -> new Mount[]{ new Mount(GUN, 0, 2.4f, 10.6f), new Mount(GUN, 0, 2.4f, -9.2f), new Mount(ROCKET, 0, 4.9f, -1.0f),
                    new Mount(MG, 2.0f, 4.0f, 4.0f) };
            case "destroyer" -> new Mount[]{ new Mount(GUN, 0, 2.8f, 15.4f), new Mount(GUN, 0, 4.5f, 11.4f), new Mount(GUN, 0, 2.8f, -13.0f),
                    new Mount(ROCKET, 0, 3.4f, -4.6f), new Mount(MG, 2.4f, 5.6f, 2.0f), new Mount(MG, -2.4f, 5.6f, 2.0f) };
            default -> new Mount[]{ new Mount(GUN, 0, 1.8f, 3.4f), new Mount(MG, 0, 2.4f, -4.2f) };
        };
        this.mounts = new Mount[raw.length];
        for (int i = 0; i < raw.length; i++) this.mounts[i] = new Mount(raw[i].type(), raw[i].x() * kk, raw[i].y() * kk, raw[i].z() * kk);
    }
    /** Funnel top (blocks, model space) where smoke rises when damaged. */
    public static float[] funnel(WarClass c) {
        float[] f = funnel0(c); return new float[]{f[0] * c.k, f[1] * c.k, f[2] * c.k};
    }
    private static float[] funnel0(WarClass c) {
        return switch (c) {
            case PATROL -> new float[]{0, 2.6f, -2.2f};
            case CORVETTE -> new float[]{0, 5.5f, -3.5f};
            case FRIGATE -> new float[]{0, 7.3f, -5.4f};
            case DESTROYER -> new float[]{0, 7.6f, -2.5f};
            default -> new float[]{0, 3.6f, -3.3f};
        };
    }
    public boolean player() { return this == GUNBOAT; }
    public static WarClass byId(String s) { for (WarClass c : values()) if (c.id.equals(s)) return c; return CORVETTE; }
    public static WarClass byIndex(int i) { WarClass[] v = values(); return v[Math.floorMod(i, v.length)]; }
    public float hitBeam(float z) { float t = Math.abs(z) / (len * 0.5f); return t < 0.55f ? half : half * Math.max(0.1f, 1f - (t - 0.55f) / 0.45f * 0.92f); }
}
