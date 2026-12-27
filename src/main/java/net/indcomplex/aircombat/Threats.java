/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aircombat;

import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Threats {
    private Threats() {}
    private static final class T { long locking = -99, locked = -99; final List<AirRules.Guide> missiles = new ArrayList<>(); }
    private static final Map<Integer, T> ALL = new HashMap<>();

    static void clear() { ALL.clear(); }
    private static T of(Entity e) { return ALL.computeIfAbsent(e.getId(), k -> new T()); }

    /** A seeker looks at e this tick. */
    public static void seen(Entity e, boolean locked) { T t = of(e); long now = e.level().getGameTime(); t.locking = now; if (locked) t.locked = now; }
    static void launched(Entity e, AirRules.Guide g) { of(e).missiles.add(g); }

    static List<AirRules.Guide> missiles(Entity e) {
        T t = ALL.get(e.getId());
        if (t == null) return List.of();
        t.missiles.removeIf(g -> g.gone() || g.lost() || g.fooled());
        return t.missiles;
    }
    /** 0 nothing, 1 somebody is locking, 2 locked, 3 a missile is coming */
    public static int level(Entity e) {
        T t = ALL.get(e.getId());
        if (t == null) return 0;
        long now = e.level().getGameTime();
        return !missiles(e).isEmpty() ? 3 : now - t.locked <= 6 ? 2 : now - t.locking <= 6 ? 1 : 0;
    }
    /** Distance of the nearest missile, or -1. */
    public static double nearest(Entity e) {
        double d = -1;
        for (AirRules.Guide g : missiles(e)) { double x = g.distance(e); if (d < 0 || x < d) d = x; }
        return d;
    }
    /** Ticks until the first missile arrives, or a big number. */
    static double arrives(Entity e) {
        double d = 9999;
        for (AirRules.Guide g : missiles(e)) d = Math.min(d, eta(g, e));
        return d;
    }
    static double eta(AirRules.Guide g, Entity e) { return g.distance(e) / Math.max(0.5, g.speed()); }

    static void sweep(long now) { ALL.values().removeIf(t -> now - t.locking > 100 && t.missiles.stream().allMatch(AirRules.Guide::gone)); }
}
