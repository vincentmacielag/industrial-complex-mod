/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.indcomplex.core.Companies;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** One place for town time and opening hours. Day tick 0 = 6:00. Other modules: Hours.isOpen(level, "shop") / Hours.isOpen(level, "gas"). */
public final class Hours {
    private Hours() {}
    /** Kinds that never close. Add more with open24h(...). */
    private static final Set<String> ALWAYS = ConcurrentHashMap.newKeySet();
    static {
        ALWAYS.addAll(Set.of("online", "casino", "bar", "ledger", "gas", "police", "hospital", "military", "security", "port", "gov"));
    }
    public static void open24h(String kind) { ALWAYS.add(kind); }
    /** Shop day: 6:00 to 20:00. */
    public static final int OPEN_TICK = 0, CLOSE_TICK = 14000;

    public static long tod(Level l) { return Math.floorMod(l.getDayTime(), 24000L); }
    public static int hour(long tod) { return (int) (((tod / 1000L) + 6) % 24); }
    public static int minute(long tod) { return (int) ((tod % 1000L) * 60L / 1000L); }
    public static String clock(long tod) { return String.format("%d:%02d", hour(tod), minute(tod)); }
    public static String clock(Level l) { return clock(tod(l)); }

    /** Night for town life (same meaning as the old default: lights on, residents home). */
    public static boolean isNight(Level l) {
        if (l.dimensionType().hasFixedTime()) return false;
        long t = tod(l); return t >= 13000L && t < 23000L;
    }
    public static boolean isDusk(Level l) { long t = tod(l); return t >= 11500L && t < 13500L; }
    public static boolean isDawn(Level l) { long t = tod(l); return t >= 22500L || t < 600L; }

    /** Is a kind of place open now? kinds: shop (default), service, bank, plus the 24 h kinds (online, casino, bar, ledger, gas, police...). */
    public static boolean isOpen(Level l, String kind) {
        if (kind == null || ALWAYS.contains(kind)) return true;
        if (l.dimensionType().hasFixedTime()) return true;
        long t = tod(l);
        return t >= OPEN_TICK && t < CLOSE_TICK;
    }
    public static String opensAt() { return "6:00"; }

    /** Is the NPC trade for this company id open? Companies of kinds that never close, ledger, nation quartermasters, casino, gas, police stay open. */
    public static boolean companyOpen(Level l, String company) {
        if (company == null || company.isEmpty()) return true;
        String c = company.toLowerCase();
        if (c.startsWith("ledger") || c.contains("casino") || c.equals("golden_spindle") || c.startsWith("gas") || c.contains("gas_station") || c.contains("fuel") || c.contains("police")
                || c.equals("ironclad_security") || c.equals("port_authority") || c.equals("bluewater_shipping") || c.contains("bar") && !c.contains("barrel")) return true;
        if (net.indcomplex.factions.Nation.get(company) != null) return true;
        return isOpen(l, "shop");
    }
    public static String displayName(String company) {
        var c = Companies.get(company);
        if (c != null) return c.name();
        String s = company;
        int i = s.indexOf('_');
        String tail = i >= 0 ? s.substring(i + 1) : s;
        return Character.toUpperCase(tail.charAt(0)) + tail.substring(1).replace('_', ' ');
    }
    public static void sayClosed(ServerPlayer p, String who) {
        p.sendSystemMessage(Component.literal(who + ": Closed - opens at " + opensAt() + " (it is " + clock(p.level()) + ")."));
        p.displayClientMessage(Component.literal("Closed - opens at " + opensAt()), true);
    }
}
