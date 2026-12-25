/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metrology;

import net.indcomplex.machine.Job;

/** The check dimension of a part: nominal and tolerance per kind of job, the part's true size by grade, what a gauge reads. Whole micrometres, pure. */
public final class Drawing {
    private Drawing() {}

    /** tolerance and nominal, both in micrometres */
    public record Spec(int tol, int nominal, String label) {}

    public static Spec of(Job job, String item) {
        String kind = job.kind().name();
        int tol; double lo, hi;
        switch (kind) {
            case "GRIND" -> { tol = 10; lo = 6; hi = 24.5; }
            case "TURNING" -> { tol = 100; lo = 8; hi = 60; }
            case "MILLING", "EDM", "GEAR" -> { tol = 100; lo = 20; hi = 120; }
            case "BEND", "FORGE", "PLASMA", "WELD", "TUBE", "SAW" -> { tol = 500; lo = 40; hi = 140; }
            default -> { tol = 200; lo = 30; hi = 140; }
        }
        int steps = (int) Math.round((hi - lo) / 0.5) + 1;
        int nominal = (int) Math.round((lo + 0.5 * Math.floorMod(item.hashCode(), steps)) * 1000);
        if (item.endsWith(":knee_implant")) { tol = 25; nominal = 18000; }
        return new Spec(tol, nominal, (kind.equals("GRIND") || kind.equals("TURNING")) ? "Shaft: check diameter" : "Check dimension");
    }

    /** Grade A holds a quarter of the tolerance, B half, C is well out. The same stack always measures the same part. */
    public static int trueSize(Spec s, int grade, long seed) {
        var r = new java.util.Random(seed);
        double lo = grade == 0 ? 0 : grade == 1 ? 0.25 : 1.6, hi = grade == 0 ? 0.25 : grade == 1 ? 0.5 : 2.2;
        int dev = (int) Math.round((lo + (hi - lo) * r.nextDouble()) * s.tol());
        return s.nominal() + (r.nextBoolean() ? dev : -dev);
    }

    /** What the gauge shows: true size plus its own error (fixed per player and tool, so reading again cannot average it out), rounded to its step. */
    public static int reading(int size, int u, int step, long seed) {
        int err = new java.util.Random(seed).nextInt(2 * u + 1) - u;
        return Math.round((size + err) / (float) step) * step;
    }

    public static final int PASS = 1, FAIL = 2, CLOSE = 3, CANNOT = 4;

    /** Guard-banded: inside tolerance by more than the gauge's uncertainty, or outside it by more. */
    public static int verdict(Spec s, int reading, int u) {
        if (s.tol() < 2 * u) return CANNOT;
        int d = Math.abs(reading - s.nominal());
        return d <= s.tol() - u ? PASS : d > s.tol() + u ? FAIL : CLOSE;
    }
}
