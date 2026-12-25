/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import java.util.LinkedHashMap;
import java.util.Map;

/** Flight plans by id. Registered in common code (client and server both need them). */
public final class Profiles {
    private Profiles() {}
    public static final String HOP = "cricket_hop", ORBIT = "heron_orbit", STATIC_FIRE = "static_fire";
    private static final Map<String, MissionProfile> ALL = new LinkedHashMap<>();
    public static synchronized void register(String id, MissionProfile p) { ALL.put(id, p); }
    public static MissionProfile get(String id) { return ALL.get(id); }
    public static java.util.Set<String> ids() { return ALL.keySet(); }
}
