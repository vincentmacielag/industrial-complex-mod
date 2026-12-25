package net.indcomplex.client.mesh;

import net.indcomplex.IndComplex;

/** For test pictures and frame cost only; driven by the autotest line "mesh ...". Nothing here changes a normal game. */
public final class MeshDebug {
    private MeshDebug() {}

    /** old: draw the box model for comparison. demo: meshed machines pose as running at one fixed moment. */
    public static boolean old, demo;
    static long vertices;
    private static long draws, nanos;

    public static void drawn(long startNanos) { nanos += System.nanoTime() - startNanos; draws++; }

    public static void step(String arg) {
        switch (arg.trim().split("\\s+")[0]) {
            case "old" -> old = true;
            case "new" -> old = false;
            case "demo" -> demo = true;
            case "reset" -> draws = nanos = vertices = 0;
            case "report" -> IndComplex.LOG.info("autotest: mesh {}: {} draws, {} ms per draw on the CPU, {} mesh vertices per draw", arg.substring(6).trim(),
                    draws, String.format(java.util.Locale.ROOT, "%.3f", draws == 0 ? 0 : nanos / 1e6 / draws), draws == 0 ? 0 : vertices / draws);
            default -> IndComplex.LOG.warn("autotest: mesh {}: unknown", arg);
        }
    }
}
