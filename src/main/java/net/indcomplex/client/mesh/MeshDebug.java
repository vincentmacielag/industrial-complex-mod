/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.mesh;

import net.indcomplex.IndComplex;

/** For test pictures and frame cost only; driven by the autotest line "mesh ...". Nothing here changes a normal game. */
public final class MeshDebug {
    private MeshDebug() {}

    /** old: draw the box model for comparison. demo: meshed machines pose as running at one fixed moment. */
    public static boolean old, demo, plain;
    /** off: without the baked shade, for comparison. */
    public static boolean shade = true;
    static long vertices;
    private static long draws, nanos;

    public static void drawn(long startNanos) { nanos += System.nanoTime() - startNanos; draws++; }

    public static void step(String arg) {
        switch (arg.trim().split("\\s+")[0]) {
            case "old" -> old = true;
            case "new" -> old = false;
            case "plain" -> plain = true;    // flat colours, without the painted skins
            case "skin" -> plain = false;
            case "demo" -> demo = true;
            case "shade" -> shade = !arg.contains("off");
            case "reset" -> draws = nanos = vertices = 0;
            case "report" -> IndComplex.LOG.info("autotest: mesh {}: {} draws, {} ms per draw on the CPU, {} mesh vertices per draw", arg.substring(6).trim(),
                    draws, String.format(java.util.Locale.ROOT, "%.3f", draws == 0 ? 0 : nanos / 1e6 / draws), draws == 0 ? 0 : vertices / draws);
            default -> IndComplex.LOG.warn("autotest: mesh {}: unknown", arg);
        }
    }
}
