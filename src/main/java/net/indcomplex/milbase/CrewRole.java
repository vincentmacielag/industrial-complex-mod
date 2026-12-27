/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

/** Hired people of a control center. id is the staff kind saved in the garrison roster and tickets. */
public enum CrewRole {
    RADAR("crew_radar", "Radar operator", 2500, 250, 2, "Watches the radar picture. Needed for automatic fire."),
    BATTERY("crew_battery", "Battery operator", 3000, 300, 3, "Works the launchers. Needed for automatic fire."),
    OFFICER("crew_officer", "Watch officer", 5000, 450, 1, "Warns you, shortens the reaction and orders reloads from your ammo dumps."),
    /** 043: walks and carries; the person is a garrison.AmmoRunner */
    LOADER("crew_loader", "Missile loader", 2000, 200, 3, "Carts missiles from your store to the launchers and loads them. Also brings ammo to your guns.");
    public final String id, label, does;
    public final int hire, wage, max;
    CrewRole(String id, String label, int hire, int wage, int max, String does) { this.id = id; this.label = label; this.hire = hire; this.wage = wage; this.max = max; this.does = does; }
    public static CrewRole of(String id) { for (CrewRole r : values()) if (r.id.equals(id)) return r; return null; }
}
