package net.indcomplex.gcode;

/** Common face of the two machining results. */
public interface SimResult {
    /** Compact serialisation: version byte, kind byte, stock dims, quantised data. */
    byte[] encode();
    /** True when no material is left in the finished part. */
    boolean isEmpty();
    MachineKind kind();
}
