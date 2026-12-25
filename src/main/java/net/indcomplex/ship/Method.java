/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

/** The ways to get goods to a customer (or from the supplier to you). */
public enum Method {
    SELF("self", "Do it yourself"),
    DRONE("drone", "Cargo drone"),
    TRUCK("truck", "Truck pickup"),
    TRAIN("train", "Train freight"),
    HELI("heli", "Helicopter"),
    SHIP("ship", "Cargo ship"),
    AIR("air", "Air freight");   // contracts only, offered when nothing else arrives in time

    public final String id, label;
    Method(String id, String label) { this.id = id; this.label = label; }

    public static Method of(String s) {
        for (Method m : values()) if (m.id.equalsIgnoreCase(s) || m.name().equalsIgnoreCase(s)) return m;
        return null;
    }
}
