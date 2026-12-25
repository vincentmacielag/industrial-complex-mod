/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage;

import com.mojang.authlib.GameProfile;
import net.indcomplex.business.BizData;
import net.indcomplex.core.Config;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.UUID;

/**
 * The one rule for work while the owner side is away (no owner or partner online). Account = "p:uuid" or "b:id".
 *
 * Without a hired Manager nothing works, as before. With one:
 *  - SPEED: the business works on a share of the shifts of SHIFT server ticks: AwayCap.rate (50%, 20% past the limit). Only ticks the server really ran
 *    count; there is no catch-up for time it was off.
 *    Day wages below run up at the same share: x rate x 2, which is the formula below at 50%.
 *  - WAGES: a unit of work done away costs twice the normal wage. For staff paid by the game day (24000 ticks):
 *    wage = dayWage x 2 x (awayTicks / 2) / 24000 = dayWage x awayTicks / 24000
 *    (awayTicks / 2 is the time worked, so the factor 2 is counted once). Staff paid per load or per trip get 2 x that pay.
 *  - Wages that cannot be paid: the staff wait. Money never goes below zero.
 */
public final class Away {
    private Away() {}
    public static final int SHIFT = 1200, DAY = 24000, WAGE_FACTOR = 2;
    /** Shorter absences get no summary at login (a relog). */
    private static final long SAY_FROM = 1200;

    public static boolean enabled() { return Lanes.on("offline") && Config.offlineWork(); }
    public static boolean on() { return enabled() && Crew.on(); }
    /** Lines other businesses (the refineries) add to the one login summary. */
    public static final java.util.List<java.util.function.BiFunction<MinecraftServer, UUID, java.util.List<String>>> EXTRA = new java.util.ArrayList<>();

    public static boolean hasManager(MinecraftServer s, String account) {
        return Roster.api.count(s, account, StaffRole.MANAGER) > 0;
    }

    /** The owner side is away and a manager runs the account (and its wages are covered). */
    public static boolean working(MinecraftServer s, String account) {
        if (!on() || Roster.api == null || Roster.api.boss(s, account) != null || !hasManager(s, account)) return false;
        ManageData.Account a = ManageData.get(s).accounts.get(account);
        return a != null && !a.waiting && AwayCap.open(s, account);
    }

    /** The share of the time in which an away account works. */
    public static boolean shift(MinecraftServer s, String account) {
        return forceShift != null ? forceShift : turn(s.overworld().getGameTime() / SHIFT, AwayCap.rate(s, account));
    }
    /** Is shift number n a working one at this share? Spread evenly; 0.5 = every other one. */
    static boolean turn(long n, double share) { return Math.ceil((n + 1) * share - 1e-9) > Math.ceil(n * share - 1e-9); }
    /** True while a manager's round runs for an owner who is away: no new commitments then. */
    public static boolean acting;
    /** Set only by the self-check, which steps the time by hand. */
    static Boolean forceShift;

    public static boolean onShift(MinecraftServer s, String account) { return working(s, account) && shift(s, account); }

    /** Cargo and mines write "biz:id" or the plain uuid. */
    public static String ofCargo(String id) { return id.startsWith("biz:") ? "b:" + id.substring(4) : "p:" + id; }

    public static String of(UUID owner, String biz) { return biz == null || biz.isEmpty() ? "p:" + owner : "b:" + biz; }

    /** The person an account's work runs as: himself, or a company's owner. Null: none known. */
    public static UUID owner(MinecraftServer s, String account) {
        UUID u = Crew.person(account);
        if (u != null) return u;
        BizData.Biz b = BizData.get(s).biz.get(Crew.bizId(account));
        if (b != null) for (var m : b.members.entrySet()) if (m.getValue() == BizData.OWNER) return m.getKey();
        return null;
    }

    /** A stand-in with the owner's id, for work that is written for a player. It is in no player list and is never saved. */
    public static FakePlayer standIn(MinecraftServer s, UUID id) {
        String name = net.indcomplex.economy.EconData.get(s).names.get(id);
        if ((name == null || name.isEmpty() || name.equals("Manager")) && s.getProfileCache() != null)
            name = s.getProfileCache().get(id).map(GameProfile::getName).orElse(null);
        return FakePlayerFactory.get(s.overworld(), new GameProfile(id, name == null ? "Manager" : name));
    }

    public static ServerPlayer standInFor(MinecraftServer s, UUID id) {
        if (!on() || s.getPlayerList().getPlayer(id) != null) return null;
        for (String account : ManageData.get(s).accounts.keySet())
            if (id.equals(owner(s, account)) && working(s, account)) return standIn(s, id);
        return null;
    }

    // ------------------------------------------------------------------ what happened while away
    /** Money that came into an account while its owner side was away. */
    public static void earned(MinecraftServer s, String account, long amount) {
        if (!quiet) AwayCap.count(s, account, amount);   // quiet work is counted as a whole, by quietly
        booked(s, account, amount);
    }

    /** For the login line only: money that {@link #quietly} has counted already. */
    public static void booked(MinecraftServer s, String account, long amount) {
        ManageData d = ManageData.get(s);
        ManageData.Account a = d.accounts.get(account);
        if (a == null || Roster.api.boss(s, account) != null) return;
        a.awayIn += amount;
        d.setDirty();
    }

    /** Wages paid for work done while away (outside the day wages, which are counted here already). */
    public static void paid(MinecraftServer s, String account, long amount) {
        ManageData d = ManageData.get(s);
        ManageData.Account a = d.accounts.get(account);
        if (a == null || Roster.api.boss(s, account) != null) return;
        a.awayWages += amount;
        d.setDirty();
    }

    /** Why something did not run; each reason is told once at the next login. */
    public static void stopped(MinecraftServer s, String account, String why) {
        ManageData d = ManageData.get(s);
        ManageData.Account a = d.accounts.get(account);
        if (a == null || a.why.contains(why) || a.why.size() >= 4) return;
        a.why.add(why);
        d.setDirty();
    }

    private static long awayWage(ManageData.Hire h) {
        try {
            StaffRole r = StaffRole.valueOf(h.role);
            return r != StaffRole.COURIER && r != StaffRole.LAUNCH_DIRECTOR && r != StaffRole.FLIGHT_CONTROLLER && r != StaffRole.PAD_CREW ? r.wage : 0;
        } catch (IllegalArgumentException e) { return 0; }   // a newer job waits
    }

    private static long dayWages(ManageData.Account a) {
        long sum = 0;
        for (ManageData.Hire h : a.staff) sum += awayWage(h);
        return sum;
    }

    /**
     * The owner side is back. A game day that began while it was away was not charged as a day wage (the away ticks were): the
     * rest of that day is worked online and paid now, at the normal wage. So leaving over the change of day saves nothing.
     */
    static void back(MinecraftServer s, String account, ManageData.Account a) {
        if (a.newDayWage <= 0) return;
        long now = s.overworld().getDayTime();
        long due = a.newDay == net.indcomplex.core.Days.of(s.overworld()) ? a.newDayWage * (DAY - now % DAY) / DAY : 0;
        a.newDayWage = 0;
        if (!Crew.debit(s, account, due, "Wages: the rest of today")) a.accrued += due * DAY;
        ManageData.get(s).setDirty();
    }

    // ------------------------------------------------------------------ the money history is not flooded
    /** While set, no line is added to a money history (EconData.log, BizData.Biz.note). The books and balances count as ever. */
    public static boolean quiet;

    /** Work booked for an account that is away: no history lines; what it changed is written as one line at the next login. */
    public static void quietly(MinecraftServer s, String account, Runnable work) {
        if (quiet) { work.run(); return; }
        long before = Crew.balance(s, account);
        quiet = true;
        try { work.run(); }
        finally {
            quiet = false;
            long net = Crew.balance(s, account) - before;
            AwayCap.count(s, account, net);
            ManageData.Account a = ManageData.get(s).accounts.get(account);
            if (a != null) { a.awayNet += net; ManageData.get(s).setDirty(); }
        }
    }

    private static void history(MinecraftServer s, String account, long change) {
        String line = "D" + net.indcomplex.economy.Bank.day(s) + "  " + (change >= 0 ? "+" : "-") + Money.fmt(Math.abs(change)) + "  Staff business while you were away (sales less costs)";
        UUID u = Crew.person(account);
        if (u != null) net.indcomplex.economy.EconData.get(s).log(u, line);
        else {
            BizData.Biz b = BizData.get(s).biz.get(Crew.bizId(account));
            if (b != null) { b.note(line); BizData.get(s).setDirty(); }
        }
    }

    /** Pays the whole dollars of day wages run up so far; what cannot be paid stays owed. */
    static boolean settle(MinecraftServer s, String account, ManageData.Account a) {
        long due = a.accrued / DAY;
        if (due <= 0) return true;
        // a stand-in's wages come out of earnings only; the rest stays owed
        due = Math.min(due, TempManager.free(s, account));
        if (due <= 0) return true;
        if (!Crew.debit(s, account, due, "Wages for work while you were away (manager's shift)")) return false;
        a.accrued -= due * DAY;
        a.awayTicks = 0;
        a.awayWages += due;
        AwayCap.count(s, account, -due);
        ManageData.get(s).setDirty();
        return true;
    }

    /**
     * Books one round of {@code ticks} without an owner: the staff's wages run up and are taken once per 24000 ticks.
     * True = the staff are at work (the caller still only acts on a shift).
     */
    static boolean book(MinecraftServer s, String account, ManageData.Account a, int ticks) {
        ManageData d = ManageData.get(s);
        a.awayTotal += ticks;
        d.setDirty();
        if (!on()) return false;
        if (!hasManager(s, account)) {
            if (!a.staff.isEmpty()) stopped(s, account, "you have no Manager, so your staff did not work");
            return false;
        }
        if (!AwayCap.open(s, account)) return false;   // at the limit: no work and no wages
        boolean temp = TempManager.active(s, account);
        boolean own = a.staff.stream().anyMatch(h -> h.role.equals(StaffRole.MANAGER.name()));
        long more = (dayWages(a) + (temp && !own ? StaffRole.MANAGER.wage : 0)) * ticks, today = net.indcomplex.core.Days.of(s.overworld());
        more = Math.round(more * AwayCap.rate(s, account) * WAGE_FACTOR);   // wages follow the speed
        if (a.awayTicks >= DAY) settle(s, account, a);
        // never work that could not be paid for
        a.waiting = !temp && Crew.balance(s, account) < (a.accrued + more) / DAY;
        if (a.waiting) {
            stopped(s, account, "the account could not pay the wages, so the staff waited");
            return false;
        }
        a.accrued += more;
        a.awayTicks += ticks;
        // a day that begins while away is paid by the line above, not as a day wage too (see back)
        for (ManageData.Hire h : a.staff) {
            long wage = awayWage(h);
            if (h.lastDay == today || wage == 0) continue;
            h.lastDay = today;
            if (a.newDay != today) { a.newDay = today; a.newDayWage = 0; }
            a.newDayWage += wage;
        }
        return true;
    }

    public static void init() {
        AwayClock.init();
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer)) {
                String text = summary(p.server, p.getUUID());
                if (!text.isEmpty()) p.sendSystemMessage(Component.literal(text));
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer)) TempManager.leaving(p.server, p.getUUID());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> TempManager.grant(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> AwayCap.clear());
    }

    /** One message over all of this owner's businesses, and the counters start again. "" = nothing to tell. */
    static String summary(MinecraftServer s, UUID who) {
        ManageData d = ManageData.get(s);
        boolean stoodIn = TempManager.leave(s, who);
        long ticks = 0, in = 0, wages = 0;
        java.util.Set<String> why = new java.util.LinkedHashSet<>();
        for (var e : d.accounts.entrySet()) {
            ManageData.Account a = e.getValue();
            if (a.awayTotal == 0 || !who.equals(owner(s, e.getKey()))) continue;
            back(s, e.getKey(), a);
            settle(s, e.getKey(), a);
            if (a.awayNet != 0) history(s, e.getKey(), a.awayNet);
            a.awayNet = 0;
            ticks = Math.max(ticks, a.awayTotal);
            in += a.awayIn; wages += a.awayWages;
            why.addAll(a.why);
            a.awayTotal = 0; a.awayIn = 0; a.awayWages = 0; a.waiting = false; a.why.clear();
            d.setDirty();
        }
        java.util.List<String> more = new java.util.ArrayList<>();
        for (var x : EXTRA) more.addAll(x.apply(s, who));
        String cap = AwayCap.told(s, who);
        if (!cap.isEmpty()) more.add(cap);
        if (stoodIn) more.add("Your temporary stand-in manager has left: hire a permanent one on the Staff page (Manager) or the refinery's People page (Site Manager).");
        String staff = ticks < SAY_FROM || in == 0 && wages == 0 && why.isEmpty() ? ""
                : " (" + ticks / 1200 + " min of server time): earned " + Money.fmt(in) + ", wages " + Money.fmt(wages) + "."
                + (why.isEmpty() ? "" : " Stopped: " + String.join("; ", why) + ".");
        if (staff.isEmpty() && more.isEmpty()) return "";
        return "[Staff] While you were away" + (staff.isEmpty() ? "." : staff) + (more.isEmpty() ? "" : " " + String.join(" ", more));
    }
}
