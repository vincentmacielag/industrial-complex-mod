/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.prog3;

import net.indcomplex.business.Business;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/**
 * Bank loans as store credit. One fee, fixed when you borrow. No interest, no due date, nothing is ever taken from you.
 * Paid back out of 20% of pay and sales, and all dividends and property or construction refunds.
 */
public final class Loans {
    private Loans() {}

    static final long[] CAP = {5_000, 15_000, 50_000, 150_000, 400_000};
    private static final Map<UUID, Long> ASKED = new HashMap<>();   // amount shown to the player, waiting for Confirm

    static void clear() { ASKED.clear(); }

    /** The construction planner's charge has the firm's name as its reason: it says so just before charging. */
    private static boolean building;
    public static void building() { building = true; }

    static int score(int rep, long orders, int fails, int repaid) {
        long v = 550 + Math.min(120, rep) + 3 * Math.min(40, orders) - 25L * Math.min(8, fails) + 40L * Math.min(3, repaid);
        return (int) Math.max(300, Math.min(850, v));
    }

    static long limit(int tier, int score) {
        double share = Math.max(0.4, Math.min(1, (score - 300) / 550.0));
        return score < 450 ? 0 : Math.round(CAP[tier] * share / 100) * 100;
    }

    /** Fee in percent; -1 = refused. */
    static int fee(int score) { return score >= 750 ? 5 : score >= 650 ? 8 : score >= 550 ? 12 : score >= 450 ? 18 : -1; }

    static CompoundTag rec(MinecraftServer s, UUID u) { return Careers.Store.sub(Careers.Store.get(s).player(u), "loan"); }
    public static long owed(MinecraftServer s, UUID u) { return Careers.Store.get(s).player(u).getCompound("loan").getLong("owed"); }
    static long credit(MinecraftServer s, UUID u) { return Careers.Store.get(s).player(u).getCompound("loan").getLong("credit"); }

    static int scoreOf(MinecraftServer s, UUID u) {
        return score(EconData.get(s).rep(u), Careers.shopFact(s, u, "orders"), Careers.Store.get(s).player(u).getInt("fails"), rec(s, u).getInt("repaid"));
    }

    static boolean open(MinecraftServer s, UUID u) { return Careers.shopFact(s, u, "orders") >= 3 || EconData.get(s).rep(u) >= 12; }

    /** First press: shows the cost. Second press (confirm): borrows. */
    static String ask(ServerPlayer p, long amount) {
        var s = p.server;
        UUID u = p.getUUID();
        if (owed(s, u) > 0) return "Pay off the loan you have first.";
        if (!open(s, u)) return "The bank lends after 3 delivered orders or 12 reputation.";
        int sc = scoreOf(s, u), pct = fee(sc);
        long max = limit(EconData.get(s).tier(u), sc);
        if (pct < 0 || amount <= 0 || amount > max) return "The bank will not lend that.";
        long f = Math.round(amount * pct / 100.0);
        ASKED.put(u, amount);
        return "Borrow " + Money.fmt(amount) + " store credit, pay back " + Money.fmt(amount + f) + " (one fee " + Money.fmt(f) + "). Press Confirm.";
    }

    static long asked(UUID u) { return ASKED.getOrDefault(u, 0L); }

    static String confirm(ServerPlayer p) {
        Long amount = ASKED.remove(p.getUUID());
        if (amount == null) return "Choose an amount first.";
        String check = ask(p, amount);
        if (ASKED.remove(p.getUUID()) == null) return check;
        take(p.server, p.getUUID(), amount, Math.round(amount * fee(scoreOf(p.server, p.getUUID())) / 100.0));
        return "You have " + Money.fmt(amount) + " store credit. It pays first when you buy supplies, property, land or construction yourself.";
    }

    static void take(MinecraftServer s, UUID u, long amount, long fee) {
        CompoundTag t = rec(s, u);
        t.putLong("credit", amount);
        t.putLong("owed", amount + fee);
        Careers.Store.get(s).setDirty();
    }

    /** Takes up to `amount` off the debt. */
    private static void paid(MinecraftServer s, UUID u, long amount) {
        CompoundTag t = rec(s, u);
        long left = t.getLong("owed") - amount;
        t.putLong("owed", Math.max(0, left));
        if (left <= 0) { t.putInt("repaid", t.getInt("repaid") + 1); Bank.tell(s, u, "Your bank loan is paid off.", false); }
        Careers.Store.get(s).setDirty();
    }

    static String repay(ServerPlayer p, long want) {
        var s = p.server;
        UUID u = p.getUUID();
        EconData d = EconData.get(s);
        long pay = Math.min(Math.min(want, owed(s, u)), d.balance(u));
        if (pay <= 0) return "You have no money of your own to pay with.";
        d.add(u, -pay, "Loan repayment", Bank.day(s));
        paid(s, u, pay);
        return "Paid " + Money.fmt(pay) + ". " + Money.fmt(owed(s, u)) + " left.";
    }

    /** Unused credit goes back and comes off the debt. The fee stays. */
    static String giveBack(ServerPlayer p) {
        long c = credit(p.server, p.getUUID());
        if (c <= 0) return "There is no unused credit.";
        rec(p.server, p.getUUID()).putLong("credit", 0);
        paid(p.server, p.getUUID(), c);
        return "Returned " + Money.fmt(c) + " of unused credit.";
    }

    /** Percent of an income that goes to the loan, by its reason. */
    public static int share(String reason) {
        if (reason == null) return 0;
        if (reason.startsWith("Dividends") || reason.startsWith("Property sale") || reason.startsWith("Construction cancelled")) return 100;
        for (String r : new String[] {"Contract #", "Contract bonus", "Export #", "Sales by ", "Shop sale", "Exchange sale", "Sold ", "Space: satellite pay", "Hosting", "Ship sale", "Project income", "Rival income"})
            if (reason.startsWith(r)) return 20;
        return 0;
    }

    public static long income(MinecraftServer s, UUID u, long amount, String reason) {
        if (amount <= 0 || !Careers.on()) return amount;
        long owed = owed(s, u);
        if (owed <= 0) return amount;
        long take = Math.min(owed, amount * share(reason) / 100);
        if (take <= 0) return amount;
        // pay that goes to a company you only belong to is its money, not yours; your own company's counts
        ServerPlayer p = s.getPlayerList().getPlayer(u);
        var biz = p == null ? null : Business.active(p);
        if (biz != null && biz.incomeToBiz && biz.members.getOrDefault(u, -1) != net.indcomplex.business.BizData.OWNER) return amount;
        rec(s, u).putLong("credit", Math.min(credit(s, u), owed - take));
        paid(s, u, take);
        return amount - take;
    }

    /** True for purchases credit may pay: supplies, property, land and construction. Never exchange, shares, casino or transfers. */
    static boolean buys(String reason) {
        if (reason == null) return false;
        for (String r : new String[] {"Bought ", "Property: ", "Land deed", "Land claim", "Land parcel", "Land grant", "Automation module", "Chest for machine"})
            if (reason.startsWith(r)) return true;
        return false;
    }

    /**
     * Called first thing by Bank.charge. Null = not a credit matter, charge as always. Otherwise whether it was paid:
     * credit pays first, own money the rest.
     */
    public static Boolean charge(ServerPlayer p, long amount, String reason) {
        boolean build = building;
        building = false;
        if (amount <= 0 || !Careers.on() || !build && !buys(reason) || Business.active(p) != null) return null;
        long c = credit(p.server, p.getUUID());
        if (c <= 0) return null;
        EconData d = EconData.get(p.server);
        long use = Math.min(c, amount);
        if (d.balance(p.getUUID()) < amount - use) return false;
        rec(p.server, p.getUUID()).putLong("credit", c - use);
        Careers.Store.get(p.server).setDirty();
        if (amount > use) d.add(p.getUUID(), -(amount - use), reason, Bank.day(p.server));
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Bank] " + Money.fmt(use) + " paid with loan credit, " + Money.fmt(c - use) + " left."));
        return true;
    }
}
