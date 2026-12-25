/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight.big;

/**
 * Where the Anvil and the Argosy are at every tick, in blocks around one mount. Plain Java with no game classes, so it can
 * be dumped and plotted outside the game.
 * <p>
 * Coordinates: along = blocks from the mount's axis AWAY from the tower (the tower is at along = -distance, so a body that
 * stays at along >= 0 can never come nearer to the tower than it stands), up = blocks above where a rocket stands on the
 * mount. Every channel is a smooth curve through its keys that never overshoots them, so there are no jumps.
 * <p>
 * Lengths: booster {@link #BOOSTER_LEN}, ship {@link #SHIP_LEN}; the ship's origin sits on the booster's top.
 * Engine bits (Pose.lit): booster 0-2 centre, 3-12 inner ring (10), 13-32 outer ring (20); ship 0-2 sea level, 3-5 vacuum.
 */
public final class BigPath {
    private BigPath() {}

    public static final double BOOSTER_LEN = 40, SHIP_LEN = 30;
    /** Height above a body's origin of the pins the arms catch. */
    public static final double BOOSTER_PIN = 37, SHIP_PIN = 22;
    /** The arms ride this far above the tower's base block (Tower section 7 starts at 70). */
    public static final double ARM_AT = 72;

    public static final long CENTRE3 = 0x7L, INNER13 = 0x1FFFL, ALL33 = 0x1FFFFFFFFL, SHIP6 = 0x3FL, SHIP3 = 0x7L;

    /** ASCENT = broke up high in the air (also on the way home), MISS = came down short of the tower, HARD = struck the arms. */
    public static final int FINE = 0, ABORT = 1, ASCENT = 2, MISS = 3, HARD = 4;
    /** A hard catch ends this many ticks before the catch would have happened. */
    public static final int HARD_EARLY = 30;

    // ascent, ticks since ignition
    public static final int LIFTOFF = 80, MAX_Q = 520, MECO = 900, HOT = 920, SEP = 940, BOOSTBACK = 1040, BOOSTBACK_END = 1400,
            ARMS_OPEN = 2250, LAND = 2350, ARMS_CLOSE = 2750, CATCH = 2800, LOWER = 2840, LOWERED = 3040, IN_ORBIT = 3100,
            DEPLOY = 3400, ASCENT_DONE = 3700, CRASH = 2620;
    // return, ticks since the deorbit burn
    public static final int DEORBIT_END = 80, ENTRY = 300, ENTRY_END = 1300, R_ARMS_OPEN = 1500, FLIP = 1700, FLIP_END = 1790,
            R_ARMS_CLOSE = 2050, R_CATCH = 2100, R_LOWER = 2140, R_LOWERED = 2320, RETURN_DONE = 2460, R_CRASH = 1900;
    /** Where the arms stand open again and ride back up after lowering: ticks after the body is down. */
    public static final int ARM_OPENING = 40, ARM_RIDE = 100;

    /** One body: place of its origin, tilt from upright, burning engines, grid fins and flaps 0..1, shown, HUD numbers. */
    public record At(double along, double up, double pitch, long lit, double fins, double flaps, boolean visible, double altM, double speedMs) {}

    // ------------------------------------------------------------------ smooth curves
    private static final double AUTO = Double.NaN;

    /** A curve through keys {tick, value[, slope per tick]}: cubic, continuous in value and speed, no overshoot. */
    static final class Track {
        private final double[] t, v, m;
        Track(double[]... keys) {
            int n = keys.length;
            t = new double[n]; v = new double[n]; m = new double[n];
            for (int i = 0; i < n; i++) { t[i] = keys[i][0]; v[i] = keys[i][1]; }
            for (int i = 0; i < n; i++) {
                if (keys[i].length > 2 && !Double.isNaN(keys[i][2])) { m[i] = keys[i][2]; continue; }
                if (i == 0 || i == n - 1) { m[i] = 0; continue; }
                double h0 = t[i] - t[i - 1], h1 = t[i + 1] - t[i], a = (v[i] - v[i - 1]) / h0, b = (v[i + 1] - v[i]) / h1;
                double w1 = 2 * h1 + h0, w2 = h1 + 2 * h0;
                m[i] = a * b <= 0 ? 0 : (w1 + w2) / (w1 / a + w2 / b);
            }
        }
        double at(double x) {
            int n = t.length;
            if (x <= t[0]) return v[0];
            if (x >= t[n - 1]) return v[n - 1];
            int i = 0;
            while (x > t[i + 1]) i++;
            double h = t[i + 1] - t[i], u = (x - t[i]) / h, u2 = u * u, u3 = u2 * u;
            return v[i] * (2 * u3 - 3 * u2 + 1) + m[i] * h * (u3 - 2 * u2 + u) + v[i + 1] * (-2 * u3 + 3 * u2) + m[i + 1] * h * (u3 - u2);
        }
        double slope(double x) { return (at(x + 0.5) - at(x - 0.5)); }
        /** A key that carries on exactly from this curve at tick x. */
        double[] from(double x) { return new double[] {x, at(x), slope(x)}; }
    }
    private static double[] k(double t, double v) { return new double[] {t, v, AUTO}; }
    private static double[] k(double t, double v, double slope) { return new double[] {t, v, slope}; }

    static double smooth(double x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }
    private static double sin(double deg) { return Math.sin(Math.toRadians(deg)); }
    private static double cos(double deg) { return Math.cos(Math.toRadians(deg)); }

    // ------------------------------------------------------------------ ascent: the stack, then the booster and the ship
    private static final Track STACK_ALONG = new Track(k(0, 0, 0), k(LIFTOFF, 0, 0), k(320, 0, 0), k(440, 12), k(MAX_Q, 40), k(700, 200), k(MECO, 500), k(SEP, 560));
    private static final Track STACK_UP = new Track(k(0, 0, 0), k(LIFTOFF, 0, 0), k(200, 16), k(320, 80), k(440, 200), k(MAX_Q, 320), k(700, 700), k(MECO, 1300), k(SEP, 1420));
    private static final Track STACK_PITCH = new Track(k(0, 0, 0), k(320, 0, 0), k(MAX_Q, 14), k(700, 32), k(MECO, 48), k(SEP, 50, 0));
    private static final Track STACK_ALT = new Track(k(0, 0, 0), k(LIFTOFF, 0, 0), k(200, 250), k(320, 1500), k(MAX_Q, 12_000), k(700, 32_000), k(MECO, 68_000), k(SEP, 73_000));
    private static final Track STACK_SPEED = new Track(k(0, 0, 0), k(LIFTOFF, 0, 0), k(200, 60), k(320, 160), k(MAX_Q, 430), k(700, 1100), k(MECO, 2300, 0), k(SEP, 2290));

    private static final Track BOOSTER_ALT = new Track(STACK_ALT.from(SEP), k(1300, 105_000, 0), k(1800, 60_000), k(2100, 14_000), k(LAND, 2200), k(2550, 420), k(CATCH, 60, 0), k(LOWER, 60, 0), k(LOWERED, 0, 0));
    private static final Track BOOSTER_SPEED = new Track(STACK_SPEED.from(SEP), k(BOOSTBACK, 2100), k(1220, 700), k(BOOSTBACK_END, 1150), k(1800, 1300), k(2100, 700), k(LAND, 320), k(2550, 90), k(CATCH, 0, 0));
    private static final Track SHIP_ALT = new Track(STACK_ALT.from(SEP), k(1300, 110_000), k(1900, 165_000), k(2500, 200_000), k(IN_ORBIT, 210_000, 0), k(ASCENT_DONE, 210_000, 0));
    private static final Track SHIP_SPEED = new Track(STACK_SPEED.from(SEP), k(1300, 2900), k(1900, 4200), k(2500, 5900), k(IN_ORBIT, 7750, 0), k(ASCENT_DONE, 7750, 0));

    /** Booster centre after separation. c = height of the booster's origin when the arms hold it. */
    private static Track[] booster(double c) {
        double half = BOOSTER_LEN / 2;
        double[] a0 = {SEP, STACK_ALONG.at(SEP) + half * sin(50), STACK_ALONG.slope(SEP)};
        double[] u0 = {SEP, STACK_UP.at(SEP) + half * cos(50), STACK_UP.slope(SEP)};
        Track along = new Track(a0, k(BOOSTBACK, 700), k(1180, 760, 0), k(BOOSTBACK_END, 690), k(1700, 470), k(2100, 190),
                k(LAND, 70), k(2550, 20), k(2680, 5), k(CATCH, 0, 0), k(ASCENT_DONE, 0, 0));
        Track up = new Track(u0, k(BOOSTBACK, 1650), k(1300, 1840, 0), k(1700, 1450), k(2100, 750), k(LAND, c + half + 290), k(2550, c + half + 70),
                k(2680, c + half + 17), k(CATCH, c + half, 0), k(LOWER, c + half, 0), k(LOWERED, half, 0), k(ASCENT_DONE, half, 0));
        Track pitch = new Track(k(SEP, 50, 0), k(BOOSTBACK + 30, -90, 0), k(BOOSTBACK_END, -90, 0), k(1650, 12), k(1850, 24, 0),
                k(2100, 20), k(LAND, 12), k(2550, 8), k(2680, 3), k(CATCH, 0, 0), k(ASCENT_DONE, 0, 0));
        return new Track[] {along, up, pitch};
    }

    /** Ship centre after separation; before it, it rides on the stack. */
    private static Track[] ship() {
        double mid = BOOSTER_LEN + SHIP_LEN / 2;
        double[] a0 = {SEP, STACK_ALONG.at(SEP) + mid * sin(50), STACK_ALONG.slope(SEP)};
        double[] u0 = {SEP, STACK_UP.at(SEP) + mid * cos(50), STACK_UP.slope(SEP)};
        Track along = new Track(a0, k(1100, 1150), k(1600, 2700), k(2300, 4700), k(IN_ORBIT, 7000, 2.8), k(ASCENT_DONE, 8600, 2.6));
        Track up = new Track(u0, k(1100, 2150), k(1600, 2950), k(2300, 3300), k(IN_ORBIT, 3400, 0), k(ASCENT_DONE, 3400, 0));
        Track pitch = new Track(k(SEP, 50, 0), k(1100, 58), k(1600, 72), k(2300, 84), k(IN_ORBIT, 90, 0), k(ASCENT_DONE, 90, 0));
        return new Track[] {along, up, pitch};
    }

    /** Ignition ripples from the middle out. */
    private static long liftMask(double t) { return t < 0 ? 0 : t < 12 ? CENTRE3 : t < 24 ? INNER13 : ALL33; }

    private static At stackAt(double t, long lit) {
        return new At(STACK_ALONG.at(t), STACK_UP.at(t), STACK_PITCH.at(t), lit, 0, 0, true, STACK_ALT.at(t), STACK_SPEED.at(t));
    }

    /**
     * Ascent body at tick t: 0 the stack, 1 the booster, 2 the ship. fail: FINE, ABORT, ASCENT, MISS or HARD from tick failAt on;
     * out = engine number that stopped (or -1) from tick outAt; c = booster's origin height in the arms.
     */
    public static At ascent(int body, double t, int fail, int failAt, int out, int outAt, double c) {
        boolean broke = fail == ASCENT && t >= failAt, pad = fail == ABORT;
        if (broke) t = failAt;
        if (pad) t = Math.min(t, 0);
        long lost = out > 0 && t >= outAt ? ~(1L << out) : -1L;
        boolean apart = t >= SEP;
        At a;
        if (!apart) {
            long lit = t < MECO ? liftMask(t) & lost : CENTRE3;
            if (body == 0) a = stackAt(t, lit);
            else {
                double p = STACK_PITCH.at(t), off = body == 2 ? BOOSTER_LEN : 0;
                a = new At(STACK_ALONG.at(t) + off * sin(p), STACK_UP.at(t) + off * cos(p), p, body == 2 && t >= HOT ? SHIP6 : 0, 0, 0, false,
                        STACK_ALT.at(t), STACK_SPEED.at(t));
            }
        } else if (body == 1) a = boosterAt(t, fail, failAt, c);
        else {
            Track[] s = ship();
            double p = s[2].at(t), half = SHIP_LEN / 2;
            a = new At(s[0].at(t) - half * sin(p), s[1].at(t) - half * cos(p), p, t < IN_ORBIT ? SHIP6 : 0, 0, 0, true, SHIP_ALT.at(t), SHIP_SPEED.at(t));
            // body 0 is hidden now; it eases over to the ship so a camera on it does not jump
            if (body == 0) {
                double q = smooth((t - SEP) / 200.0);
                a = new At(STACK_ALONG.at(SEP) + (a.along() - STACK_ALONG.at(SEP)) * q + (1 - q) * s[0].slope(SEP) * (t - SEP),
                        STACK_UP.at(SEP) + (a.up() - STACK_UP.at(SEP)) * q + (1 - q) * s[1].slope(SEP) * (t - SEP), p, a.lit(), 0, 0, false, a.altM(), a.speedMs());
            }
        }
        if (broke) return new At(a.along(), a.up(), a.pitch(), 0, a.fins(), a.flaps(), false, a.altM(), 0);
        if (pad) return new At(a.along(), a.up(), a.pitch(), 0, a.fins(), a.flaps(), a.visible(), 0, 0);
        return a;
    }

    private static At boosterAt(double t, int fail, int failAt, double c) {
        Track[] b = booster(c);
        double half = BOOSTER_LEN / 2;
        double along, up, pitch, alt = BOOSTER_ALT.at(t), speed = BOOSTER_SPEED.at(t);
        long lit = 0;
        boolean visible = true;
        if (fail == MISS && t > failAt) {
            // waves off and comes down well clear of the tower
            along = new Track(b[0].from(failAt), k(failAt + 130, 52, 0), k(CRASH, 50, 0)).at(t);
            up = new Track(b[1].from(failAt), k(failAt + 130, c + half + 60), k(CRASH, -4 + half * 0.8, -1.6), k(CRASH + 40, 2, 0)).at(t);
            pitch = new Track(b[2].from(failAt), k(CRASH - 60, 24), k(CRASH, 34, 0.5), k(CRASH + 40, 90, 0)).at(t);
            double s = smooth((t - failAt) / (double) (CRASH - failAt));
            alt = BOOSTER_ALT.at(failAt) * (1 - s);
            speed = BOOSTER_SPEED.at(failAt) + (90 - BOOSTER_SPEED.at(failAt)) * s;
            if (t < CRASH - 90) lit = CENTRE3;
            if (t >= CRASH) speed = 0;
            visible = t <= CRASH;   // then the explosion (booster_lost)
        } else {
            along = b[0].at(t); up = b[1].at(t); pitch = b[2].at(t);
            if (t < BOOSTBACK) lit = CENTRE3;
            else if (t < BOOSTBACK_END) lit = INNER13;
            else if (t >= LAND && t < LAND + 120) lit = INNER13;
            else if (t >= LAND + 120 && t < CATCH) lit = CENTRE3;
        }
        if (fail == HARD && t >= failAt) { lit = 0; speed = 0; visible = false; }
        return new At(along - half * sin(pitch), up - half * cos(pitch), pitch, lit, smooth((t - SEP) / 60.0), 0, visible, alt, speed);
    }

    // ------------------------------------------------------------------ return: the ship alone
    private static final Track R_ALT = new Track(k(0, 210_000, 0), k(ENTRY, 120_000), k(700, 70_000), k(ENTRY_END, 25_000), k(FLIP, 1500), k(FLIP_END, 900), k(1960, 250), k(R_CATCH, 60, 0), k(R_LOWER, 60, 0), k(R_LOWERED, 0, 0));
    private static final Track R_SPEED = new Track(k(0, 7750, 0), k(ENTRY, 7500), k(700, 5200), k(ENTRY_END, 900), k(FLIP, 90), k(FLIP_END, 110), k(1960, 45), k(R_CATCH, 0, 0));

    /** Ship centre and tilt (positive = nose toward the tower, belly down). c = origin height in the arms, down = where it is set. */
    private static Track[] home(double c, double down) {
        double half = SHIP_LEN / 2;
        Track along = new Track(k(0, 3400, -3.5), k(ENTRY, 2300), k(700, 1150), k(ENTRY_END, 280), k(FLIP, 70), k(FLIP_END, 48),
                k(1960, 12), k(2040, 2), k(R_CATCH, 0, 0), k(RETURN_DONE, 0, 0));
        Track up = new Track(k(0, 3400, 0), k(ENTRY, 3000), k(700, 2100), k(ENTRY_END, 950), k(FLIP, c + half + 240), k(FLIP_END, c + half + 165),
                k(1960, c + half + 40), k(2040, c + half + 9), k(R_CATCH, c + half, 0), k(R_LOWER, c + half, 0), k(R_LOWERED, down + half, 0), k(RETURN_DONE, down + half, 0));
        Track pitch = new Track(k(0, 78, 0), k(ENTRY, 62), k(700, 64), k(ENTRY_END, 80), k(FLIP, 88, 0), k(FLIP_END, -7, 0), k(1960, -7), k(2040, -2), k(R_CATCH, 0, 0), k(RETURN_DONE, 0, 0));
        return new Track[] {along, up, pitch};
    }

    /** The ship coming home at tick t. fail: FINE, ASCENT (entry breakup), MISS or HARD from tick failAt on. */
    public static At descent(double t, int fail, int failAt, double c, double down) {
        boolean burnt = (fail == ASCENT || fail == HARD) && t >= failAt;
        if (burnt) t = failAt;
        Track[] s = home(c, down);
        double half = SHIP_LEN / 2;
        double along, up, pitch, alt = R_ALT.at(t), speed = R_SPEED.at(t), flaps;
        long lit = 0;
        boolean visible = true;
        if (fail == MISS && t > failAt) {
            // the flip does not happen: it stays flat and comes down well clear of the tower
            along = new Track(s[0].from(failAt), k(R_CRASH, 58, 0)).at(t);
            up = new Track(s[1].from(failAt), k(R_CRASH, 3, -1.4), k(R_CRASH + 10, 2, 0)).at(t);
            pitch = new Track(s[2].from(failAt), k(R_CRASH, 90, 0)).at(t);
            double q = smooth((t - failAt) / (double) (R_CRASH - failAt));
            alt = R_ALT.at(failAt) * (1 - q);
            speed = t >= R_CRASH ? 0 : R_SPEED.at(failAt);
            flaps = 1;
            visible = t <= R_CRASH;
        } else {
            along = s[0].at(t); up = s[1].at(t); pitch = s[2].at(t);
            if (t < DEORBIT_END) lit = SHIP3;
            else if (t >= FLIP && t < R_CATCH) lit = SHIP3;
            flaps = t < FLIP ? smooth((t - (ENTRY - 80)) / 60.0) : 1 - smooth((t - FLIP) / (double) (FLIP_END - FLIP));
        }
        At a = new At(along - half * sin(pitch), up - half * cos(pitch), pitch, lit, 0, flaps, visible, alt, speed);
        return burnt ? new At(a.along(), a.up(), a.pitch(), 0, 0, a.flaps(), false, a.altM(), 0) : a;
    }

    // ------------------------------------------------------------------ the arms
    /**
     * 0..1 closed, and the arm height above the mount's standing point. t = ticks of this flight; c = the caught body's origin
     * height in the arms, pin = its pin height, down = where it is set, parked = the arms' resting height.
     */
    public static double[] arms(double t, boolean returning, int fail, int failAt, double c, double pin, double down, double parked) {
        boolean caught = fail == FINE;
        int close = returning ? R_ARMS_CLOSE : ARMS_CLOSE, at = returning ? R_CATCH : CATCH, low = returning ? R_LOWER : LOWER, end = returning ? R_LOWERED : LOWERED;
        double shut = caught ? smooth((t - close) / (double) (at - close)) * (1 - smooth((t - end) / (double) ARM_OPENING)) : 0;
        // a hard catch: the arms were closing when it struck them, and swing open again
        if (fail == HARD) shut = smooth((Math.min(t, failAt) - close) / (double) (at - close)) * (1 - smooth((t - failAt) / (double) ARM_OPENING));
        double height = parked;   // parked is the catching height: c + pin
        if (caught && t > at) {
            height = new Track(k(at, c, 0), k(low, c, 0), k(end, down, 0)).at(t) + pin;
            if (t > end + ARM_OPENING) height += (parked - (down + pin)) * smooth((t - end - ARM_OPENING) / (double) ARM_RIDE);
        }
        return new double[] {shut, height};
    }
}
