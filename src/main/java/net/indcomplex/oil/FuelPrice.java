/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.Nation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.List;

/** The live fuel price. Everything else (pumps, station signs, market, clerks) reads {@link #perBarrel} / {@link #perLitre}. */
public final class FuelPrice {
    private FuelPrice() {}
    public static final int BASE_BARREL = 100, LITRES_PER_BARREL = 159;

    private static int wars;           // cached number of active war pairs (refreshed on the server tick)
    private static double lastPrice = -1; private static long lastCheck;

    /** Event multiplier for a day: shock +45% (3 days, ~12%), glut -25% (3 days, ~8%), daily noise +-8%. */
    public static double eventMult(long day) {
        if (forcedUntil > 0 && lastCheck < forcedUntil) return 1.6;
        double m = 1.0 + (Prices.rnd(day, "oil", "noise") - 0.5) * 0.16;
        for (long d = day - 2; d <= day; d++) {
            double r = Prices.rnd(d, "oil", "shock");
            if (r < 0.12) { m *= 1.45; break; }
            if (r > 0.92) { m *= 0.75; break; }
        }
        return m;
    }
    public static double warMult() { return 1.0 + Math.min(0.40, wars * 0.10); }
    public static String situation(Level l) {
        double e = eventMult(day(l));
        if (e > 1.3) return "oil shock"; if (e < 0.85) return "oil glut"; if (wars > 0) return wars + " war" + (wars > 1 ? "s" : "") + " on";
        return "steady";
    }
    public static long day(Level l) { return net.indcomplex.core.Days.of(l); }

    /** Barrel price for a given day (used by the market factors, which only know the day). */
    public static double barrelAtDay(long day) { return BASE_BARREL * eventMult(day) * warMult(); }
    /** Price of one barrel of fuel in credits right now. */
    public static int perBarrel(Level l) { return Math.max(20, (int) Math.round(BASE_BARREL * eventMult(day(l)) * warMult())); }
    /** Price per litre in credits (a barrel = 159 L). */
    public static double perLitre(Level l) { return perBarrel(l) / (double) LITRES_PER_BARREL; }
    public static String perLitreText(Level l) { return String.format("%.2f", perLitre(l)); }
    /** Crude is ~40% of the fuel price. */
    public static int crudeBarrel(Level l) { return Math.max(8, (int) Math.round(perBarrel(l) * 0.42)); }
    public static int jetBarrel(Level l) { return (int) Math.round(perBarrel(l) * 1.35); }

    static long forcedUntil;
    /** Dev: pretend an oil shock for two minutes (for testing the news and the sign). */
    public static void forceShock(ServerLevel lv) { forcedUntil = lv.getServer().getTickCount() + 2400; }

    static void countWars() {
        List<Nation> ns = Nation.list();
        int c = 0;
        for (int i = 0; i < ns.size(); i++) for (int j = i + 1; j < ns.size(); j++)
            if (Hooks.atWar.at(ns.get(i).id(), ns.get(j).id())) c++;
        wars = c;
    }

    /** Server tick: refresh the war count and post news on a big price move. */
    public static void tick(ServerLevel lv) {
        long t = lv.getServer().getTickCount();
        if (t - lastCheck < 400) return;
        lastCheck = t;
        countWars();
        double p = perBarrel(lv);
        if (lastPrice > 0 && Math.abs(p / lastPrice - 1) >= 0.12) {
            boolean up = p > lastPrice;
            String why = situation(lv);
            Hooks.postNews.post(lv, "oil", Component.literal("Fuel " + (up ? "jumps" : "drops") + " to " + perLitreText(lv) + " cr/L (" + why + ")"), null);
        }
        lastPrice = p;
    }
}
