/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gcode;

/** Common face of the two machining results. */
public interface SimResult {
    /** Compact serialisation: version byte, kind byte, stock dims, quantised data. */
    byte[] encode();
    /** True when no material is left in the finished part. */
    boolean isEmpty();
    MachineKind kind();
}
