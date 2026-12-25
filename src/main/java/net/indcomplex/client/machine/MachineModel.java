/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.machine;

import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;

/** Draws one machine type in model space: x right [0,W], y up [0,H], z toward the front [0,D] (pixels). */
public interface MachineModel {
    void render(MultiblockBlockEntity be, RenderCtx r, float pt);
    /** Where chips/sparks come from, model-space pixels; null = no particles. */
    default float[] cutPoint(MultiblockBlockEntity be, float pt) { return null; }
    /** Particle style: 0 chips, 1 sparks (laser), 2 none. */
    default int effect() { return 0; }
    /** Looping sound while the machine runs; null = spindle (laser cutter: laser hum). Printers/ovens return their own. */
    default net.minecraft.sounds.SoundEvent loopSound() { return null; }
}
