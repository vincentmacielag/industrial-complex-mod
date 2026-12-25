/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.IndComplex;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.minemgmt.Ship;
import net.indcomplex.minemgmt.Supply;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.UUID;

/**
 * /indc check minebal: game days of work driven through the server's own work steps, the day's load sold the way the page
 * sells it, miner wages really paid, battery packs and jackhammer wear at shop price. Three game days are one real hour.
 * No saturation is carried from one day to the next. "hour" is three days each on its own (what the crew can do, held under a
 * CNC shop's upper range); "played" is the three days in one real hour of one owner, where the hourly limit stops the work.
 */
public final class MineBalCheck {
    private MineBalCheck() {}

    /** A CNC shop's upper range, per real hour: no plot's full crew may reach it. */
    static final long CNC_TOP = 150_000;

    private record Day(double sales, double wages, double supplies, int stacks, long value, String status) {
        double net() { return sales - wages - supplies; }
    }

    private static Day day(MinecraftServer server, MineSites.Site s, int miners, int robots, boolean tools, long n, OreData shared) {
        UUID u = UUID.nameUUIDFromBytes(("minebal " + s.id + miners + tools + (shared == null ? n : -1)).getBytes());
        String acc = u.toString(), key = OreApi.key(s.id);
        CargoData cargo = CargoData.get(server);
        // from the start of a real hour, so that three days are all in one
        long now = (server.overworld().getGameTime() / 72_000 + 1) * 72_000 + n * OreWork.DAY;
        Env env = new Env(server, cargo) {
            @Override public boolean anyOnline(String account) { return true; }
            @Override public long now() { return now; }
        };
        OreData d = shared != null ? shared : new OreData();   // a scratch book: the server's own plots and hourly limits are not touched
        OreData.Plot p = new OreData.Plot();
        p.pad = s.pads().get(0).id(); p.site = s.id; p.account = acc; p.payer = u;
        for (int i = 0; i < miners; i++) p.miners.add(UUID.randomUUID());
        p.robots = robots;
        if (tools) p.rack.set(0, new ItemStack(Supply.tool()));
        p.rack.set(9, new ItemStack(Supply.battery(), 16));
        EconData econ = EconData.get(server);
        econ.add(u, 100_000 - econ.balance(u), "check", 0);
        cargo.store(acc, key).clear();
        MineBridge.workDay(env, d, p, s);
        double wages = 100_000 - econ.balance(u);
        ItemStack tool = p.rack.get(0);
        double supplies = robots / 6.0 * Supply.price(server, u, Supply.battery())
                + (tools ? (double) tool.getDamageValue() / tool.getMaxDamage() * Supply.price(server, u, Supply.tool()) : 0);
        Map<String, Integer> load = Ship.stock(env, acc, s);
        int stacks = cargo.used(acc, key);
        long value = 0;
        for (var e : load.entrySet()) value += Prices.base(e.getKey()) * e.getValue();
        double sales = Ship.sell(env, acc, s, load, false);
        cargo.stores.remove(acc);
        cargo.setDirty();
        econ.add(u, -econ.balance(u), "check", 0);
        return new Day(sales, wages, supplies, stacks, value, p.status);
    }

    /** Logs one game day and the hour of three, and returns {net of the hour, value of the hour, most stacks in a day, 1 if every day ran}. */
    private static double[] hour(MinecraftServer server, String name, MineSites.Site s, int miners, int robots, boolean tools) {
        double net = 0, value = 0, stacks = 0, ran = 1;
        for (int n = 0; n < 3; n++) {
            Day x = day(server, s, miners, robots, tools, n, null);
            net += x.net(); value += x.value(); stacks = Math.max(stacks, x.stacks());
            if (!x.status().isEmpty()) ran = 0;
            if (n == 0) IndComplex.LOG.info("minebal;day;{};{};sales {};wages {};supplies {};net {};stacks {}", name, s.id, Math.round(x.sales()), Math.round(x.wages()),
                    Math.round(x.supplies()), Math.round(x.net()), x.stacks());
        }
        IndComplex.LOG.info("minebal;hour;{};{};net {};value {}", name, s.id, Math.round(net), Math.round(value));
        OreData book = new OreData();
        double played = 0;
        for (int n = 0; n < 3; n++) played += day(server, s, miners, robots, tools, n, book).net();
        IndComplex.LOG.info("minebal;played;{};{};net {}", name, s.id, Math.round(played));
        return new double[]{net, value, stacks, ran, played};
    }

    public static void register() {
        Checks.add("minebal", r -> {
            boolean small = false;
            for (MineSites.Site s : MineSites.all()) {
                double[] h = hour(r.server, "full", s, OreWork.MAX_MINERS, OreWork.MAX_ROBOTS, true);
                String got = Math.round(h[0]) + " a real hour, " + (int) h[2] + " stacks a day";
                r.check(s.id + ": a full crew's day is mined, fits the warehouse", h[3] == 1 && h[2] <= OreApi.capacity(OreApi.key(s.id)), got);
                r.check(s.id + ": a full crew with jackhammers never beats a CNC shop's upper range", h[0] < CNC_TOP, got);
                if (s.quarry()) r.check(s.id + ": a full crew nets $45,000 to $100,000 a real hour", h[0] >= 45_000 && h[0] <= 100_000, got);
                else r.check(s.id + ": a full crew nets $10,000 to $100,000 a real hour", h[0] >= 10_000 && h[0] <= 100_000, got);
                if (s.quarry() && s.claimPrice() == 80_000 && !small) {
                    small = true;
                    double[] few = hour(r.server, "small", s, 3, 2, false);
                    r.check(s.id + ": 3 miners and 2 robots without tools still earn", few[0] > 0, Math.round(few[0]) + " a real hour");
                }
            }
            r.check("the $80,000 quarry was measured", small);
            r.done();
        });
    }
}
