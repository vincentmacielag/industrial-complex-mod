/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.manage;

import net.indcomplex.core.Config;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.my.Roster;
import net.minecraft.server.MinecraftServer;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

public final class AwayCap {
    private AwayCap() {}
    /** account -> the size of a sale that waits: no work (and no wages) until it fits. Found again after a restart. */
    private static final Map<String, Long> NEED = new HashMap<>();
    /** Set only by the self-checks. */
    static Long forceHour;
    public static Long forceLimit;

    static void clear() { NEED.clear(); }

    public static long limit() { return forceLimit != null ? forceLimit : Config.offlineDailyLimit(); }

    private static long hour() { return forceHour != null ? forceHour : System.currentTimeMillis() / 3_600_000L; }

    /** The whole hour 24 hours back still counts, so the window is never shorter than 24 hours. */
    private static long sum(OfflineData d, String key) {
        TreeMap<Long, Long> m = d.earned.get(key);
        if (m == null) return 0;
        long n = 0;
        for (long v : m.tailMap(hour() - 24, true).values()) n += v;
        return n;
    }

    /** No hard stop, a slower speed past the limit. */
    public static boolean slower() { return net.indcomplex.core.Lanes.on("offrate"); }

    /** The away speed below the limit, as a share of the online speed. */
    public static double base() { return slower() ? Config.offlineRate() : 0.5; }

    /** Was the limit earned in the last 24 hours? */
    public static boolean past(MinecraftServer s, String account) { return limit() > 0 && left(s, account) <= 0; }

    /** The away speed of this account now. */
    public static double rate(MinecraftServer s, String account) { return slower() && past(s, account) ? Config.offlineRateAfter() : base(); }

    /** What may still be sold while away: without end unless the limit is a hard one. */
    public static long room(MinecraftServer s, String account) { return slower() ? Long.MAX_VALUE : left(s, account); }

    /** How far the count is from the limit. */
    static long left(MinecraftServer s, String account) {
        long limit = limit();
        if (limit <= 0) return Long.MAX_VALUE;
        OfflineData d = OfflineData.get(s);
        UUID who = Away.owner(s, account);
        return limit - Math.max(sum(d, "a:" + account), who == null ? 0 : sum(d, "u:" + who));
    }

    /** For the self-checks. */
    public static void forget(MinecraftServer s, String account, UUID who) {
        OfflineData d = OfflineData.get(s);
        d.earned.remove("a:" + account);
        d.earned.remove("u:" + who);
        d.hit.remove(who);
        NEED.remove(account);
        d.setDirty();
    }

    /** May work go on for this account? */
    public static boolean open(MinecraftServer s, String account) {
        if (slower()) return true;
        long room = room(s, account);
        Long need = NEED.get(account);
        if (room <= 0 || need != null && room < need) {
            hit(s, account);
            return false;
        }
        NEED.remove(account);
        return true;
    }

    /** May this sale be made now? True with the owner side online. False: keep it for later, whole. */
    public static boolean fits(MinecraftServer s, String account, long amount) {
        if (slower() || Roster.api.boss(s, account) != null) return true;
        if (amount <= room(s, account)) return true;
        hit(s, account);
        if (amount <= limit()) NEED.put(account, amount);   // a sale bigger than the whole limit waits for the owner; other work goes on
        return false;
    }

    public static void hit(MinecraftServer s, String account) {
        UUID who = Away.owner(s, account);
        OfflineData d = OfflineData.get(s);
        if (who != null && d.hit.add(who)) d.setDirty();
    }

    /** Net money of work done away (costs negative). */
    public static void count(MinecraftServer s, String account, long net) {
        if (net == 0 || limit() <= 0 || Roster.api.boss(s, account) != null) return;
        OfflineData d = OfflineData.get(s);
        UUID who = Away.owner(s, account);
        add(d, "a:" + account, net);
        if (who != null) add(d, "u:" + who, net);
        d.setDirty();
        if (slower() && past(s, account)) hit(s, account);
    }

    private static void add(OfflineData d, String key, long net) {
        TreeMap<Long, Long> m = d.earned.computeIfAbsent(key, k -> new TreeMap<>());
        m.headMap(hour() - 24, false).clear();
        m.merge(hour(), net, Long::sum);
    }

    /** The login sentence, once; "" = the limit was not reached. */
    static String told(MinecraftServer s, UUID who) {
        OfflineData d = OfflineData.get(s);
        if (!d.hit.remove(who)) return "";
        d.setDirty();
        if (slower()) return "Offline earning passed " + Money.fmt(limit()) + " in 24 hours; past that your businesses work at "
                + Math.round(Config.offlineRateAfter() * 100) + "% of online speed instead of " + Math.round(base() * 100) + "%.";
        return "Offline earning reached its limit of " + Money.fmt(limit()) + " in 24 hours, so work paused.";
    }
}
