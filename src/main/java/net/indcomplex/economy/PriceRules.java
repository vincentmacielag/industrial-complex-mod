/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.indcomplex.composites.CompShop;
import net.indcomplex.core.Shops;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.indcomplex.machine.brand.Brand;
import net.indcomplex.machine.brand.Brands;
import net.minecraft.world.item.ItemStack;

public final class PriceRules {
    private PriceRules() {}

    /** What a shop or dealer asks. The asking price only: Prices.base, the value that orders and counters work from, stays. */
    public static final Map<String, Long> ASKS = buildAsks();
    private static Map<String, Long> buildAsks() {
        Map<String, Long> m = new java.util.LinkedHashMap<>();
        net.indcomplex.defense.industry.DefenseBase.ASK_P.forEach((k, v) -> m.put("indcomplex:" + k, v));
        m.put("indcomplex:passenger_airliner", 5_500_000L);
        m.put("indcomplex:private_jet", 900_000L);
        m.put("indcomplex:civil_plane", 85_000L);
        m.put("indcomplex:drill_rig", 16_500L);
        m.put("indcomplex:jackhammer", 2_600L);
        m.put("indcomplex:ore_scanner", 1_500L);
        m.put("indcomplex:sam_launcher", 90_000L);   // 042 airdef: above the 75,000 of a numbered spot, even with every discount
        m.put("indcomplex:coastal_asm_launcher", 680_000L);
        m.put("indcomplex:coastal_asm_launcher_e", 490_000L);
        m.put("indcomplex:heavy_naval_radar", 540_000L);
        return java.util.Collections.unmodifiableMap(m);
    }

    /** The most anyone pays for something a shop sells, in percent: of list at a counter, and of today's cheapest shop price everywhere. */
    public static final int COUNTER_PERCENT = 85;

    private static final Map<String, Boolean> SOLD = new HashMap<>();

    /** Does any shop, dealer or market sell it (on any day)? */
    public static synchronized boolean shopSells(String id) {
        Boolean had = SOLD.get(id);
        if (had != null) return had;
        boolean sold = net.indcomplex.composites.CompShop.DAILY.containsKey(id) || OrderPay.soldBy(id).stream().anyMatch(s -> !s.startsWith("test_"));
        SOLD.put(id, sold);
        return sold;
    }

    /**
     * What one is worth to someone who buys it at list (counter customers, hired salespeople, a nation's parts desk).
     * List price, but never more than a dealer asks for the same thing: the small plane costs $85,000 there and is listed higher.
     */
    public static long value(String id) {
        long base = Prices.base(id);
        Long ask = ASKS.get(id);
        return ask != null && ask < base && shopSells(id) ? ask : base;
    }

    /** The same for one real stack: a machine of a cheaper brand is worth what that brand's dealer asks, not the plain list price. */
    public static long value(ItemStack stack) {
        String id = Prices.idOf(stack.getItem());
        long value = net.indcomplex.machine.ListPaid.base(stack, value(id));
        value = Math.round(Prices.usedValue(stack, value));
        Brand brand = Brands.of(stack);
        return brand.price < 1 ? Math.min(value, brand.priceOf(net.indcomplex.machine.ListPaid.base(stack, Prices.base(id)))) : value;
    }

    private static final Map<String, Long> CHEAP = new HashMap<>();
    private static long cheapDay = Long.MIN_VALUE;
    private static Object cheapServer;

    static synchronized void forget() { CHEAP.clear(); version++; }

    private static long version;
    /** Goes up whenever the shop prices above are thrown away: anything worked out from them is stale then. */
    public static synchronized long version() { return version; }

    /** The cheapest any shop asks for one on this day (bulk price, before any in-person discount); 0 = no shop sells it. */
    public static synchronized long cheapest(String id, long day) {
        Object server = ServerLifecycleHooks.getCurrentServer();
        if (day != cheapDay || server != cheapServer) { CHEAP.clear(); cheapDay = day; cheapServer = server; version++; }
        Long had = CHEAP.get(id);
        if (had != null) return had;
        Set<String> shops = new LinkedHashSet<>(Catalog.suppliers());
        shops.addAll(Shops.SELLERS.keySet());
        long best = 0;
        Shops.FULL_SHELF.set(true);
        try {
            for (String s : shops) {
                if (s.startsWith("test_")) continue;
                long u = Catalog.unit(s, id, day, 64);
                if (u > 0 && (best == 0 || u < best)) best = u;
            }
        } finally { Shops.FULL_SHELF.set(false); }
        // the Aerolite shelf reads "not sold" once it is bought out: it still counts for the rest of the day
        if (CompShop.DAILY.containsKey(id)) {
            long u = Math.max(1, Math.round(Prices.base(id) * Prices.fluct(day, CompShop.COMPANY, id) * Prices.bulk(64)));
            if (best == 0 || u < best) best = u;
        }
        CHEAP.put(id, best);
        return best;
    }

    /** The most a shop, a counter customer or a hired salesperson pays for one: 85% of today's cheapest shop price. No limit for what no shop sells. */
    public static double cap(String id, long day) {
        long c = cheapest(id, day);
        return c > 0 ? c * COUNTER_PERCENT / 100.0 : Double.MAX_VALUE;
    }

    /** The same for one real stack: a cheaper brand's machine is also held to what its own dealer asks. */
    public static double cap(ItemStack stack, long day) {
        String id = Prices.idOf(stack.getItem());
        double cap = cap(id, day);
        Brand brand = Brands.of(stack);
        return (brand.price < 1 || net.indcomplex.machine.ListPaid.covers(stack)) && cap < Double.MAX_VALUE ? Math.min(cap, value(stack) * COUNTER_PERCENT / 100.0) : cap;
    }

    /** A buyer's flat whole-dollar price for one, held to the cap (0 = not worth a dollar to them). */
    public static int capped(ItemStack stack, int pay) {
        var server = ServerLifecycleHooks.getCurrentServer();
        return server == null || pay <= 0 ? pay : (int) Math.min(pay, Math.floor(cap(stack, Bank.day(server)) + 1e-6));
    }

    /** The price a screen or a new counter listing may suggest: never above what the item costs to buy today. */
    public static long suggested(String id, long wanted, long day) {
        long c = cheapest(id, day);
        return c > 0 ? Math.min(wanted, c) : wanted;
    }

    /** What a passing customer really pays at a counter for this stack listed at this price. */
    public static long counterPays(ItemStack stack, long listed) {
        if (net.indcomplex.managerbuy.Supplies.isImport(stack)) return 0;   // 043 defense_industry: imported/parts-desk parts never sell over a counter
        var server = ServerLifecycleHooks.getCurrentServer();
        long pays = shopSells(Prices.idOf(stack.getItem())) || net.indcomplex.machine.ListPaid.covers(stack) || Prices.usedMilitary(stack) ? Math.min(listed, value(stack) * COUNTER_PERCENT / 100) : listed;
        if (server != null) pays = (long) Math.min(pays, Math.floor(cap(stack, Bank.day(server)) + 1e-6));
        return Math.max(1, pays);
    }
}
