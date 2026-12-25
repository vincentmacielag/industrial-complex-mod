/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.armor;

/** Client copy of the suit ability state (cooldown end times in game ticks), filled by SuitAbilities.SuitSync. Plain statics, safe on both sides. */
public final class SuitClientState {
    private SuitClientState() {}
    public static volatile boolean active, on = true, dblUsed;
    public static volatile long jump, dbl, slam, missile, blaster, grenade;
    public static volatile int sel;
    /** Jump-charge ticks while the jump key is held on the ground (0..24); set by the client key handler. */
    public static volatile int charge;

    static void apply(SuitAbilities.SuitSync p) {
        active = (p.flags() & 1) != 0; on = (p.flags() & 2) != 0; dblUsed = (p.flags() & 4) != 0;
        sel = (p.flags() >> 3) & 3; grenade = p.grenade();
        jump = p.jump(); dbl = p.dbl(); slam = p.slam(); missile = p.missile(); blaster = p.blaster();
    }
}
