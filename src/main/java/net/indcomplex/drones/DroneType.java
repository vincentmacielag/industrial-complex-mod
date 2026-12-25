/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.drones;

import net.indcomplex.printing.Printing;
import net.minecraft.world.item.Item;

/** The three flyable 3D-printed drones. Real size: 1 block = 1 m. Speeds in m/s, battery in ticks. */
public enum DroneType {
    //   product id            width height topSpeed climb range battery(s) health fixedWing zoomable
    QUAD("recon_quadcopter",   0.60f, 0.28f, 12f,  4.5f, 160, 6 * 60,  8f, false),
    FPV ("fpv_strike_drone",   0.32f, 0.16f, 25f, 10.0f, 120, 150,     3f, false),
    UAV ("recon_uav",          1.30f, 0.34f, 35f,  0f,   300, 10 * 60, 10f, true);

    public final String id;
    public final float width, height, topSpeed, climb, health;
    public final int range, batterySeconds;
    public final boolean fixedWing;

    DroneType(String id, float w, float h, float top, float climb, int range, int batterySeconds, float health, boolean fixedWing) {
        this.id = id; this.width = w; this.height = h; this.topSpeed = top; this.climb = climb; this.range = range;
        this.batterySeconds = batterySeconds; this.health = health; this.fixedWing = fixedWing;
    }

    public int batteryTicks() { return batterySeconds * 20; }

    public Item item() {
        return switch (this) { case QUAD -> Printing.QUADCOPTER.get(); case FPV -> Printing.FPV_DRONE.get(); case UAV -> Printing.RECON_UAV.get(); };
    }

    public String title() { return switch (this) { case QUAD -> "RECON QUAD"; case FPV -> "FPV STRIKE"; case UAV -> "RECON UAV"; }; }

    public static DroneType of(Item item) {
        for (DroneType t : values()) if (t.item() == item) return t;
        return null;
    }
    public static DroneType byOrdinal(int i) { DroneType[] v = values(); return v[Math.floorMod(i, v.length)]; }
}
