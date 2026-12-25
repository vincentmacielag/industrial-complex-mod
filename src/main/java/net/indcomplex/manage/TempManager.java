/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage;

import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

public final class TempManager {
    private TempManager() {}
    /** Accounts of other businesses (the refineries) that run without a manager. */
    public static final List<Function<MinecraftServer, List<String>>> EXTRA = new ArrayList<>();

    public static boolean active(MinecraftServer s, String account) { return OfflineData.get(s).temps.containsKey(account); }

    /** Once ever; accounts made later never get one. */
    static void grant(MinecraftServer s) {
        OfflineData d = OfflineData.get(s);
        if (d.granted || !Away.on()) return;
        d.granted = true;
        d.setDirty();
        List<String> who = new ArrayList<>();
        for (var e : ManageData.get(s).accounts.entrySet())
            if (!e.getValue().staff.isEmpty() && e.getValue().staff.stream().noneMatch(h -> h.role.equals(StaffRole.MANAGER.name()))) who.add(e.getKey());
        for (var x : EXTRA) who.addAll(x.apply(s));
        for (String account : who) give(s, account);
    }

    public static void give(MinecraftServer s, String account) {
        if (Away.owner(s, account) == null) return;
        OfflineData d = OfflineData.get(s);
        OfflineData.Temp t = new OfflineData.Temp();
        t.floor = Crew.balance(s, account);
        d.temps.putIfAbsent(account, t);
        d.setDirty();
    }

    /** For the self-checks. */
    public static void drop(MinecraftServer s, String account) {
        if (OfflineData.get(s).temps.remove(account) != null) OfflineData.get(s).setDirty();
    }

    /** What the stand-in's account holds above what it had. */
    public static long free(MinecraftServer s, String account) {
        OfflineData.Temp t = OfflineData.get(s).temps.get(account);
        return t == null ? Long.MAX_VALUE : Math.max(0, Crew.balance(s, account) - t.floor);
    }

    /** True: this payment by the away business would take the account below what it had. */
    public static boolean refuses(MinecraftServer s, String account, long amount) {
        return active(s, account) && Roster.api.boss(s, account) == null && amount > free(s, account);
    }

    /** A wage that waits for earnings. */
    public static void owe(MinecraftServer s, String account, long amount) {
        OfflineData d = OfflineData.get(s);
        OfflineData.Temp t = d.temps.get(account);
        if (t != null) { t.owed += amount; d.setDirty(); }
    }

    /** Pays what waits, out of what is above the floor. Returns what was paid. */
    public static long payOwed(MinecraftServer s, String account) {
        OfflineData d = OfflineData.get(s);
        OfflineData.Temp t = d.temps.get(account);
        if (t == null) return 0;
        long pay = Math.min(t.owed, free(s, account));
        if (pay <= 0) return 0;
        boolean[] ok = new boolean[1];
        Away.quietly(s, account, () -> ok[0] = Crew.debit(s, account, pay, "Wages for work while you were away (stand-in manager)"));
        if (!ok[0]) return 0;
        t.owed -= pay;
        d.setDirty();
        return pay;
    }

    static void leaving(MinecraftServer s, UUID who) {
        OfflineData d = OfflineData.get(s);
        d.temps.forEach((account, t) -> {
            if (who.equals(Away.owner(s, account))) { t.floor = Crew.balance(s, account); d.setDirty(); }
        });
    }

    /** The owner is back: the last of the wages that the earnings cover are paid, the rest is dropped, and the stand-in goes. */
    static boolean leave(MinecraftServer s, UUID who) {
        OfflineData d = OfflineData.get(s);
        boolean any = false;
        for (String account : new ArrayList<>(d.temps.keySet())) {
            if (!who.equals(Away.owner(s, account))) continue;
            ManageData.Account a = ManageData.get(s).accounts.get(account);
            if (a != null) {
                Away.settle(s, account, a);
                a.accrued = 0; a.awayTicks = 0; a.newDayWage = 0; a.waiting = false;
                ManageData.get(s).setDirty();
            }
            for (var x : LEAVING) x.accept(s, account);
            d.temps.remove(account);
            d.setDirty();
            any = true;
        }
        return any;
    }

    public static final List<java.util.function.BiConsumer<MinecraftServer, String>> LEAVING = new ArrayList<>();
}
