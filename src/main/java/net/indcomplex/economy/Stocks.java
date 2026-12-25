/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.indcomplex.core.Companies;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Daily stock market update, dividends and trading. */
public final class Stocks {
    private Stocks() {}
    public static final double FEE = 0.01, DIVIDEND = 0.004;
    /** Dividends are paid on this much of one player's shares at most. */
    public static final long DIVIDEND_CAP = 5_000_000;
    static long dividend(double holdings) { return Math.round(Math.min(holdings, DIVIDEND_CAP) * DIVIDEND); }

    /** Called from the server tick; advances the market one day at a time (max 5 catch-up days). */
    public static void tick(MinecraftServer s, long day) {
        StockData sd = StockData.get(s);
        if (sd.lastDay < 0) { sd.lastDay = day - 1; sd.setDirty(); }
        int steps = 0;
        while (sd.lastDay < day && steps++ < 5) {
            long d = sd.lastDay + 1;
            Map<String, Integer> aw = new HashMap<>(Contracts.AWARDS);
            Contracts.AWARDS.clear();
            sd.newDay(s, d, aw);
            dividends(s, sd, d);
            var ev = MarketEvents.startingOn(d);
            if (ev != null && d == day) MarketAnnounce.event(s, ev);
            if (d == day) net.indcomplex.news.News.marketDay(s, sd, d, ev);
        }
        if (sd.lastDay < day) { sd.lastDay = day; sd.setDirty(); }
    }

    public static void dividends(MinecraftServer s, StockData sd, long day) {
        for (var e : sd.held.entrySet()) {
            double total = 0;
            for (var h : e.getValue().entrySet()) total += sd.price(h.getKey()) * h.getValue();
            long pay = dividend(total);
            if (pay >= 1) Bank.pay(s, e.getKey(), pay, "Dividends");
        }
    }

    public static String buy(ServerPlayer p, String id, int n) {
        if (!StockData.listed(id)) return "Not a listed company.";
        StockData sd = StockData.get(p.server);
        n = Math.max(1, Math.min(100000, n));
        long cost = (long) Math.ceil(sd.price(id) * n * (1 + FEE));
        if (!Bank.charge(p, cost, "Bought " + n + " " + StockData.ticker(id))) return "Not enough money: need " + Money.fmt(cost) + ".";
        sd.held.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).merge(id, (long) n, Long::sum);
        sd.setDirty();
        return null;
    }
    public static String sell(ServerPlayer p, String id, int n) {
        if (!StockData.listed(id)) return "Not a listed company.";
        StockData sd = StockData.get(p.server);
        long have = sd.shares(p.getUUID(), id);
        if (n <= 0) n = (int) Math.min(have, 100000);
        if (have < n || n < 1) return "You don't own that many shares.";
        long pay = Math.round(sd.price(id) * n * (1 - FEE));
        sd.held.get(p.getUUID()).merge(id, (long) -n, Long::sum);
        sd.setDirty();
        Bank.deposit(p, pay, "Sold " + n + " " + StockData.ticker(id));
        return null;
    }
}
