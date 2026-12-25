/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.war;

import net.minecraft.server.level.ServerPlayer;

import java.util.*;

public final class Warnings {
    private Warnings() {}

    /** One site under warning. words = one plain sentence with the time left. */
    public record Warning(Facilities.Facility site, String words) {}

    private static final Map<String, Facilities.Facility> UP = new LinkedHashMap<>();

    static final ThreatHooks.Alerts STORE = new ThreatHooks.Alerts() {
        @Override public void warn(ServerPlayer p, Facilities.Facility f, String text, long attackAtGameTime) { UP.put(f.key(), f); }
        @Override public void clear(ServerPlayer p, Facilities.Facility f) { UP.remove(f.key()); }
    };

    static void clearAll() { UP.clear(); }

    public static List<Warning> of(ServerPlayer p) {
        List<Warning> out = new ArrayList<>();
        if (!Threat.attacksOn()) return out;
        ThreatData data = ThreatData.get(p.server);
        for (Facilities.Facility f : UP.values()) {
            if (!f.member(p.getUUID()) || p.server.getPlayerList().getPlayer(f.owner()) == null) continue;
            ThreatData.P t = data.players.get(f.owner());
            if (t == null || t.coming == null || !t.coming.site.equals(f.key())) continue;
            int ticks = t.coming.warn;
            String when = ticks < 0 ? "is attacking" : "reaches it in " + (ticks >= 1200 ? "about " + (ticks + 1199) / 1200 + " min" : "under a minute");
            out.add(new Warning(f, Director.nameOf(t.coming.source) + " " + when + " (your " + f.type().words + " at " + f.centreX() + ", " + f.centreZ() + ")."));
        }
        return out;
    }
}
