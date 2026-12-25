/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight;

/**
 * The Heron's flight, computed once at real scale by stepping the equations of motion (2D: downrange x and height h, round planet,
 * exponential air). Plain Java with no game classes, so it can be dumped and checked outside the game, and server, renderer,
 * feed and replay all get the same numbers.
 * <p>
 * Booster: 9 engines, 430 t of kerosene and liquid oxygen, 20 t empty, 3.66 m wide. Upper stage: 1 engine, 62 t, 3.5 t empty.
 * Mission time T is in real seconds from liftoff; the game plays it compressed (see {@link #mission(double)}).
 */
public final class HeronPath {
    public static final double G0 = 9.80665, RE = 6_371_000;
    static final double THRUST_SL = 7_600e3, THRUST_VAC = 8_200e3, ISP_SL = 282, ISP_VAC = 311;
    static final double BOOSTER_PROP = 430e3, BOOSTER_DRY = 20e3, UPPER_PROP = 62e3, UPPER_DRY = 3.5e3, FAIRING = 1.5e3, PAYLOAD = 2e3;
    static final double UPPER_THRUST = 500e3, UPPER_ISP = 348;
    static final double AREA = 10.5, CD_UP = 0.4, CD_DOWN = 2.0;
    static final double KICK_DEG = 4.2, MECO_PROP_LEFT = 74e3;
    public static final double ORBIT_H = 200_000;
    static final double DT = 0.05, SAMPLE = 0.25;
    static final int END_S = 660;

    /** Booster (and the whole stack before separation) and upper stage: {x, h, vx, vh} every SAMPLE seconds. */
    private final double[][] booster = new double[(int) (END_S / SAMPLE) + 1][], upper = new double[(int) (END_S / SAMPLE) + 1][];
    public double tMaxQ, maxQ, tMeco, tSep, tUpper, tBoost, tBoostEnd, tFins, tEntry, tEntryEnd, tLand, tLegs, tTouch, tFairing, tSeco, tDeploy;
    public double vxTarget, boosterPropLeft, upperPropLeft;
    private double[] sep;   // state and booster propellant at separation: x, h, vx, vh, prop
    private double landX, landH, landVx, landVh;

    private static HeronPath instance;
    public static synchronized HeronPath get() { if (instance == null) instance = new HeronPath(); return instance; }

    private HeronPath() {
        ascent();
        // aim the flip-back burn so the fall ends over the pad
        double lo = -3000, hi = 0;
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            double[] r = descent(mid, false);
            double miss = r[0] + r[2] * r[4] / 2;   // where a steady sideways brake would end
            if (miss > 0) hi = mid; else lo = mid;
        }
        vxTarget = (lo + hi) / 2;
        descent(vxTarget, true);
        orbit();
        buildClock();
    }

    static double air(double h) { return h > 120_000 ? 0 : 1.225 * Math.exp(-Math.max(0, h) / 8_500); }
    private static double gravity(double h) { double k = RE / (RE + h); return G0 * k * k; }

    /** One step. ax, ah: thrust plus drag acceleration (m/s2); gravity and the planet's curve are added here. */
    private static void step(double[] s, double ax, double ah) {
        double r = RE + s[1];
        double dvx = ax - s[2] * s[3] / r, dvh = ah - gravity(s[1]) + s[2] * s[2] / r;
        s[2] += dvx * DT; s[3] += dvh * DT;
        s[0] += s[2] * DT; s[1] += s[3] * DT;
    }
    private static void put(double[][] a, double t, double[] s) {
        int i = (int) Math.round(t / SAMPLE);
        if (i >= 0 && i < a.length && a[i] == null && Math.abs(t - i * SAMPLE) < DT / 2) a[i] = new double[] {s[0], s[1], s[2], s[3]};
    }

    private void ascent() {
        double[] s = {0, 0, 0, 0};
        double prop = BOOSTER_PROP, t = 0;
        double over = BOOSTER_DRY + UPPER_PROP + UPPER_DRY + FAIRING + PAYLOAD;
        put(booster, 0, s);
        while (prop > MECO_PROP_LEFT && t < 250) {
            double m = over + prop, v = Math.hypot(s[2], s[3]), rho = air(s[1]);
            double vac = 1 - rho / 1.225;
            double thrust = THRUST_SL + (THRUST_VAC - THRUST_SL) * vac, isp = ISP_SL + (ISP_VAC - ISP_SL) * vac;
            double throttle = t > 45 && t < 72 ? 0.72 : 1;                  // throttle bucket through max-q
            throttle = Math.min(throttle, 3.6 * G0 * m / thrust);           // keep the load under 3.6 g
            double tilt = 0;                                                 // from straight up, toward downrange
            if (t > 9) {
                double kick = Math.toRadians(KICK_DEG) * Math.min(1, (t - 9) / 5);
                double path = v > 1 ? Math.atan2(s[2], s[3]) : 0;
                tilt = t < 14 ? kick : Math.max(path, kick);                 // then a gravity turn: thrust along the path
            }
            double drag = 0.5 * rho * v * v * CD_UP * AREA / m;
            double a = thrust * throttle / m;
            step(s, a * Math.sin(tilt) - (v > 0 ? drag * s[2] / v : 0), a * Math.cos(tilt) - (v > 0 ? drag * s[3] / v : 0));
            prop -= thrust * throttle / (isp * G0) * DT;
            t = Math.round((t + DT) / DT) * DT;
            double q = 0.5 * air(s[1]) * (s[2] * s[2] + s[3] * s[3]);
            if (q > maxQ) { maxQ = q; tMaxQ = t; }
            put(booster, t, s);
        }
        tMeco = t; tSep = t + 3; tUpper = t + 8;
        while (t < tSep - DT / 2) { step(s, 0, 0); t = Math.round((t + DT) / DT) * DT; put(booster, t, s); }
        sep = new double[] {s[0], s[1], s[2], s[3], prop};
    }

    /** From separation down to the start of the landing burn. Returns {x, h, vx, vh, burn seconds}. */
    private double[] descent(double target, boolean keep) {
        double[] s = {sep[0], sep[1], sep[2], sep[3]};
        double prop = sep[4], t = tSep, flipEnd = tSep + 14;
        double entryStart = 0, entryEnd = 0, boostEnd = 0;
        int phase = 0;   // 0 flip, 1 boostback, 2 coast, 3 entry burn, 4 fall
        while (t < 640) {
            double m = BOOSTER_DRY + Math.max(0, prop), v = Math.hypot(s[2], s[3]), rho = air(s[1]);
            double drag = 0.5 * rho * v * v * CD_DOWN * AREA / m;
            double ax = v > 0 ? -drag * s[2] / v : 0, ah = v > 0 ? -drag * s[3] / v : 0;
            double thrust = 0;
            if (phase == 0 && t >= flipEnd) phase = 1;
            if (phase == 1) {
                if (s[2] <= target) { phase = 2; boostEnd = t; }
                else { thrust = THRUST_VAC * 3 / 9; ax -= thrust / m; }
            }
            if (phase == 2 && s[3] < 0 && s[1] < 55_000) { phase = 3; entryStart = t; }
            if (phase == 3) {
                if (v <= 750 || t - entryStart > 30) { phase = 4; entryEnd = t; }
                else { thrust = THRUST_VAC * 3 / 9 * 0.85; ax -= thrust / m * s[2] / v; ah -= thrust / m * s[3] / v; }
            }
            if ((phase == 4 || phase == 2) && s[3] < 0 && s[1] < 2_600 && s[1] <= s[3] * s[3] / (2 * 19.0)) break;   // one-engine burn: 19 m/s2 of braking
            step(s, ax, ah);
            prop -= thrust / (ISP_VAC * G0) * DT;
            t = Math.round((t + DT) / DT) * DT;
            if (keep) put(booster, t, s);
        }
        double vd = Math.max(1, -s[3]), burn = 2 * s[1] / vd;
        if (keep) {
            tBoost = flipEnd; tBoostEnd = boostEnd; tFins = boostEnd + 10; tEntry = entryStart; tEntryEnd = entryEnd;
            tLand = t; tTouch = t + burn; tLegs = tTouch - 4;
            landX = s[0]; landH = s[1]; landVx = s[2]; landVh = s[3];
            // landing burn mass: engine at about (19 + g) m/s2
            boosterPropLeft = prop - (BOOSTER_DRY + Math.max(0, prop)) * (1 - Math.exp(-(19 + G0) * burn / (ISP_SL * G0)));
        }
        return new double[] {s[0], s[1], s[2], s[3], burn};
    }

    private void orbit() {
        double[] s = {sep[0], sep[1], sep[2], sep[3]};
        double prop = UPPER_PROP, t = tSep;
        double vOrbit = Math.sqrt(G0 * RE * RE / (RE + ORBIT_H));
        boolean fairing = true, cut = false;
        for (int i = 0; i * SAMPLE <= tSep; i++) upper[i] = booster[i];
        while (t < END_S - DT) {
            double ax = 0, ah = 0;
            if (t >= tUpper && !cut) {
                double m = UPPER_DRY + prop + (fairing ? FAIRING : 0) + PAYLOAD, a = UPPER_THRUST / m;
                double tgo = Math.max(25, (vOrbit - s[2]) / (a * 1.15));                 // time left to orbital speed
                double wantV = 6 * (ORBIT_H - s[1]) / (tgo * tgo) - 4 * s[3] / tgo;      // reach 200 km flying level
                double need = wantV + gravity(s[1]) - s[2] * s[2] / (RE + s[1]);
                double sin = Math.max(-0.4, Math.min(0.75, need / a));
                ah = a * sin; ax = a * Math.sqrt(1 - sin * sin);
                prop -= UPPER_THRUST / (UPPER_ISP * G0) * DT;
                if (s[2] >= vOrbit) { cut = true; tSeco = t; tDeploy = t + 25; ax = 0; ah = 0; }
            }
            if (cut) { s[3] *= 1 - DT / 8; ah = gravity(s[1]) - s[2] * s[2] / (RE + s[1]); }   // settled in orbit
            step(s, ax, ah);
            t = Math.round((t + DT) / DT) * DT;
            if (fairing && s[1] > 110_000 && t > tUpper + 20) { fairing = false; tFairing = t; }
            put(upper, t, s);
        }
        upperPropLeft = prop;
    }

    /** {x, h, vx, vh} of the stack or booster at mission time T. */
    public double[] booster(double T) {
        if (T <= 0) return new double[] {0, 0, 0, 0};
        if (T >= tTouch) return new double[] {0, 0, 0, 0};
        if (T > tLand) {
            double d = tTouch - tLand, u = (T - tLand) / d;
            double h = landH * (1 - u) * (1 - u), vh = landVh * (1 - u);            // steady braking to a stop
            double[] x = hermite(landX, landVx, d, u);
            return new double[] {x[0], h, x[1], vh};
        }
        return at(booster, T, tLand, new double[] {landX, landH, landVx, landVh});
    }
    /** {x, h, vx, vh} of the upper stage. */
    public double[] upper(double T) { return T <= tSep ? booster(T) : at(upper, T, END_S, null); }

    /** From (x0, v0) to rest at 0 over d seconds, at u in 0..1: {x, v}. */
    private static double[] hermite(double x0, double v0, double d, double u) {
        double u2 = u * u, u3 = u2 * u;
        double x = x0 * (2 * u3 - 3 * u2 + 1) + v0 * d * (u3 - 2 * u2 + u);
        double v = (x0 * (6 * u2 - 6 * u) + v0 * d * (3 * u2 - 4 * u + 1)) / d;
        return new double[] {x, v};
    }
    private static double[] at(double[][] a, double T, double end, double[] last) {
        T = Math.min(T, END_S - SAMPLE);
        int i = (int) (T / SAMPLE);
        double t0 = i * SAMPLE, t1 = t0 + SAMPLE;
        double[] p = a[i], q = i + 1 < a.length ? a[i + 1] : null;
        if (q == null || (last != null && t1 > end)) { q = last != null ? last : p; t1 = last != null ? end : t1; }
        if (p == null) p = q;
        double k = t1 > t0 ? Math.max(0, Math.min(1, (T - t0) / (t1 - t0))) : 0;
        double[] o = new double[4];
        for (int j = 0; j < 4; j++) o[j] = p[j] + (q[j] - p[j]) * k;
        return o;
    }

    // ---- the game clock: ticks since ignition <-> mission seconds, smooth (monotone cubic), about 3 minutes in all ----
    private double[] kt, kT, km;
    public static final int LIFTOFF_TICK = 40, DONE_TICK = 3600;

    private void buildClock() {
        double burn = Math.round((tTouch - tLand) * 20);
        kt = new double[] {0, LIFTOFF_TICK, 280, 560, 880, 1000, 1300, 1800, 2040, 2400, 2400 + burn, 2900, 3200, DONE_TICK};
        kT = new double[] {-2, 0, 12, tMaxQ, tMeco, tUpper, tBoostEnd, tEntry, tEntryEnd, tLand, tTouch, tSeco, tDeploy, tDeploy + 40};
        int n = kt.length;
        double[] d = new double[n - 1];
        for (int i = 0; i < n - 1; i++) d[i] = (kT[i + 1] - kT[i]) / (kt[i + 1] - kt[i]);
        km = new double[n];
        km[0] = d[0]; km[n - 1] = d[n - 2];
        for (int i = 1; i < n - 1; i++) {
            double h0 = kt[i] - kt[i - 1], h1 = kt[i + 1] - kt[i], w1 = 2 * h1 + h0, w2 = h1 + 2 * h0;
            km[i] = (w1 + w2) / (w1 / d[i - 1] + w2 / d[i]);
        }
        maxQTick = tick(tMaxQ); mecoTick = tick(tMeco); sepTick = tick(tSep); upperTick = tick(tUpper); flipTick = tick(tSep + 1);
        boostTick = tick(tBoost); boostEndTick = tick(tBoostEnd); finsTick = tick(tFins); entryTick = tick(tEntry); entryEndTick = tick(tEntryEnd);
        landTick = tick(tLand); legsTick = tick(tLegs); touchTick = tick(tTouch); fairingTick = tick(tFairing); secoTick = tick(tSeco); deployTick = tick(tDeploy);
    }
    public int maxQTick, mecoTick, sepTick, upperTick, flipTick, boostTick, boostEndTick, finsTick, entryTick, entryEndTick,
            landTick, legsTick, touchTick, fairingTick, secoTick, deployTick;
    /** Mission seconds at game tick t. */
    public double mission(double t) {
        int n = kt.length;
        if (t <= 0) return kT[0];
        if (t >= kt[n - 1]) return kT[n - 1];
        int i = 0;
        while (t > kt[i + 1]) i++;
        double h = kt[i + 1] - kt[i], u = (t - kt[i]) / h, u2 = u * u, u3 = u2 * u;
        return kT[i] * (2 * u3 - 3 * u2 + 1) + km[i] * h * (u3 - 2 * u2 + u) + kT[i + 1] * (-2 * u3 + 3 * u2) + km[i + 1] * h * (u3 - u2);
    }
    /** Game tick of mission time T. */
    public int tick(double T) {
        double lo = 0, hi = DONE_TICK;
        for (int i = 0; i < 40; i++) { double m = (lo + hi) / 2; if (mission(m) < T) lo = m; else hi = m; }
        return (int) Math.round(hi);
    }

    // ---- what is drawn: real metres squeezed into blocks (1 to 1 near the ground) ----
    public static double blocksUp(double h) { return 300 * Math.log1p(Math.max(0, h) / 300); }
    public static double blocksAlong(double x) { return Math.signum(x) * 300 * Math.log1p(Math.abs(x) / 300); }

    // ---- the five drawn bodies ----
    public static final int STACK = 0, BOOSTER = 1, UPPER = 2, FAIRING_LEFT = 3, FAIRING_RIGHT = 4;
    /** How a flight can go wrong. Only what has happened is ever passed in. */
    public static final int FINE = 0, PAD_ABORT = 1, BREAKUP = 2, HARD = 3, MISS = 4;
    /** Where the booster's top is (the upper stage sits on it) and where the fairing starts, in blocks above the engines. */
    public static final double UPPER_AT = 27, FAIRING_AT = 33;
    static final int ALL_ENGINES = 0x1FF, THREE = 1 | 1 << 1 | 1 << 5;

    /**
     * One body at game tick t: {blocks downrange, blocks up, blocks sideways, tilt from upright toward downrange (degrees),
     * lit engine mask, legs 0..1, grid fins 0..1, visible 0/1, HUD altitude (m), HUD speed (m/s), how far the base has
     * moved from the mount to the landing pad 0..1}. Hidden bodies still have a sensible place (cameras may follow them).
     */
    public double[] body(int body, double t, int fail, int failAt, int engineOut, int engineOutAt) {
        boolean broke = fail == BREAKUP && t >= failAt;
        if (broke) t = failAt;
        if (fail == PAD_ABORT) t = Math.min(t, 0);
        double T = mission(t);
        boolean separated = t >= sepTick;
        boolean isUpper = body >= UPPER || (body == STACK && separated);
        double[] s = isUpper ? upper(T) : booster(T);
        double x = s[0], h = s[1], vx = s[2], vh = s[3];
        double pitch = isUpper || !separated ? path(vx, vh) : boosterPitch(t, T);
        double along = blocksAlong(x), up = blocksUp(h), side = 0, blend = 0, legs = 0, fins = 0, lit = 0;
        boolean visible = true;
        if (body == STACK) visible = !separated;
        else if (body == BOOSTER) visible = separated;
        else visible = separated && t < fairingTick + 200 || body == UPPER && separated;

        if (body == BOOSTER) {
            blend = smooth((t - boostTick) / (double) (landTick - boostTick));
            legs = smooth((t - legsTick) / 60.0);
            fins = smooth((t - finsTick) / 40.0);
            if ((t >= boostTick && t < boostEndTick) || (t >= entryTick && t < entryEndTick)) lit = THREE;
            if (t >= landTick && t < touchTick) lit = 1;
            if (fail == MISS) side = 18 * smooth((t - landTick) / (double) (touchTick - landTick));
            if ((fail == MISS || fail == HARD) && t > touchTick) {          // topples where it came down
                pitch = 90 * smooth((t - touchTick) / 30.0);
                if (t > touchTick + 100) visible = false;
            }
        } else if (body == UPPER) {
            if (t >= upperTick && t < secoTick) lit = 1;
        } else if (body == STACK) {
            if (!separated && t >= 0 && t < mecoTick) lit = ALL_ENGINES & ~(engineOut > 0 && t >= engineOutAt ? 1 << engineOut : 0);
            if (separated && t >= upperTick && t < secoTick) lit = 1;
        }
        // places along the rocket's own axis
        double off = 0;
        if (body == UPPER) off = UPPER_AT + 40 * smooth((t - sepTick) / 200.0);
        else if (body == STACK && separated) off = (UPPER_AT + 40) * smooth((t - sepTick) / 200.0);   // the chase camera eases over
        else if (body == FAIRING_LEFT || body == FAIRING_RIGHT) {
            off = separated ? FAIRING_AT + 40 * smooth((t - sepTick) / 200.0) : FAIRING_AT;
            if (t > fairingTick) {
                double u = t - fairingTick;
                off -= 0.0015 * u * u;
                side = (body == FAIRING_LEFT ? -1 : 1) * 0.12 * u;
            }
        }
        double rad = Math.toRadians(isUpper || !separated ? pitch : 0);
        along += off * Math.sin(rad); up += off * Math.cos(rad);
        if (broke) { visible = false; lit = 0; }
        if (fail == PAD_ABORT) lit = 0;
        return new double[] {along, up, side, pitch, lit, legs, fins, visible ? 1 : 0, Math.max(0, h), Math.hypot(vx, vh), blend};
    }
    /** Tilt of the path from straight up, in degrees. */
    private static double path(double vx, double vh) { return Math.hypot(vx, vh) < 3 ? 0 : Math.toDegrees(Math.atan2(vx, vh)); }
    /** Flip after separation, nose back for the boostback, engines first for the fall, upright to land. */
    private double boosterPitch(double t, double T) {
        double[] a = booster(mission(sepTick));
        double start = path(a[2], a[3]);
        if (t < boostTick) return start + (-90 - start) * smooth((t - sepTick) / (double) (boostTick - sepTick));
        double[] e = booster(tEntry);
        double entry = Math.toDegrees(Math.atan2(-e[2], -e[3]));
        if (t < entryTick) return -90 + (entry + 90) * smooth((t - boostEndTick) / 150.0);
        double[] s = booster(Math.min(T, tLand));
        double back = Math.toDegrees(Math.atan2(-s[2], Math.max(1, -s[3])));
        if (t < landTick) return back;
        return back * (1 - smooth((t - landTick) / (0.6 * (touchTick - landTick))));
    }
    public static double smooth(double k) { k = Math.max(0, Math.min(1, k)); return k * k * (3 - 2 * k); }
}
