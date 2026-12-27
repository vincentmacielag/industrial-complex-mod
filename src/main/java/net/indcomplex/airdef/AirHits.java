/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.aviation.CivilPlane;
import net.indcomplex.vehicles.AttackHeli;
import net.indcomplex.vehicles.HeavyLift;
import net.indcomplex.vehicles.TransportHeli;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.world.entity.Entity;

/** 043: a missile hit counts. How many hits bring an aircraft down is set here, not in its health: the damage of one hit follows from it. The guide shows the same numbers. */
public final class AirHits {
    private AirHits() {}

    /** Hits needed from full health. */
    public static int needed(boolean battery, Entity e) {
        boolean liner = e instanceof CivilPlane.Liner;
        if (battery) return liner || e instanceof HeavyLift ? 2 : 1;
        return liner ? 4 : e instanceof TransportHeli || e instanceof AttackHeli || e instanceof HeavyLift || e instanceof CivilPlane.Biz ? 2 : 1;
    }
    /** Damage of one hit before the armour of the craft; what is no vehicle takes the flat figure. */
    public static float damage(boolean battery, Entity e) {
        float flat = battery ? AirDef.BATTERY_DAMAGE : AirDef.SAM_DAMAGE;
        return e instanceof VehicleBase v ? Math.max(flat, v.maxHealth() / needed(battery, v) / Math.max(0.05f, v.armor()) * 1.01f) : flat;
    }
}
