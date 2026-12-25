/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.indcomplex.IndComplex;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Hq {
    private Hq() {}
    private static final Map<String, Provider> PROVIDERS = new LinkedHashMap<>();

    /** Call from your module init. The same id replaces. */
    public static void register(Provider p) { PROVIDERS.put(p.id(), p); }
    /** The headquarters switch: the config of this package and features.lanesOff. */
    static boolean on() { return net.indcomplex.core.Lanes.on("hq") && HqConfig.headquarters(); }
    public static Provider provider(String id) { return PROVIDERS.get(id); }

    public static List<Tab> tabs() {
        List<Tab> out = new ArrayList<>();
        out.add(Tab.ATTENTION);
        for (Tab t : Tab.values()) if (t != Tab.ATTENTION && PROVIDERS.values().stream().anyMatch(p -> p.tab() == t && p.shown())) out.add(t);
        return out;
    }

    /** ATTENTION = every provider's rows that have an alert. A provider that fails is logged and left out. */
    public static List<Row> rows(ServerPlayer p, Tab tab) {
        List<Row> out = new ArrayList<>();
        for (Provider pr : PROVIDERS.values()) {
            if (tab != Tab.ATTENTION && pr.tab() != tab) continue;
            try {
                for (Row r : pr.rows(p)) if (tab != Tab.ATTENTION || !r.alert().isEmpty()) out.add(r.from(pr.id()));
            } catch (Exception e) { IndComplex.LOG.error("[hq] provider {} cannot list its rows", pr.id(), e); }
        }
        return out;
    }

    public static Outcome act(ServerPlayer p, String provider, String action, CompoundTag args) {
        if (!on()) return Outcome.no(HqConfig.OFF);
        Provider pr = PROVIDERS.get(provider);
        if (pr == null) return Outcome.no("That part of the headquarters is not installed.");
        return pr.act(p, action, args);
    }
}
