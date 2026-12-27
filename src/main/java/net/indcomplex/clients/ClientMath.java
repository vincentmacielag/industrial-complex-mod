/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.clients;

import net.indcomplex.economy.FabMade;
import net.indcomplex.economy.PriceRules;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.*;

public final class ClientMath {
    private ClientMath() {}

    public static final double STD = 2.0, OWN = 2.4, FLOOR = 1.2, BOOST = 1.5, UNDER_SHOP = 0.85, HONEST = 250_000;

    static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }
    private static String key(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString(); }

    private static Job jobFor(String id) {
        Job j = id.startsWith("indcomplex:") ? Jobs.get(id.substring(11)) : null;
        if (j == null || !key(j.output().get()).equals(id)) j = Jobs.producing(item(id)).orElse(null);
        return j != null && j.kind() == net.indcomplex.machine.MachineType.Kind.ROLL ? null : j;
    }
    private static String inputId(Job.Input in) {
        ItemStack[] alt = in.ingredient().getItems();
        return alt.length == 0 ? null : key(alt[0].getItem());
    }

    // ---- what a shop's parts cost ----

    /** The least it costs to get one from shop parts without a chip fab; null = it cannot be done without one. */
    public static synchronized Double shopCost(String id, long day) {
        PriceRules.cheapest(id, day);   // moves the shop prices on to this day first
        long at = PriceRules.version();
        if (at != costAt) { COST.clear(); costAt = at; }
        if (!COST.containsKey(id)) COST.put(id, shopCost(id, day, new HashSet<>()));
        return COST.get(id);
    }

    /** Only whole answers are kept: inside the chain the result depends on the path that led there. */
    private static final Map<String, Double> COST = new HashMap<>(), SLOWEST = new HashMap<>();
    private static long costAt = -1;
    private static Object slowData;

    private static Double shopCost(String id, long day, Set<String> path) {
        long shop = PriceRules.cheapest(id, day);
        if (FabMade.item(id)) return shop > 0 ? (double) shop : null;
        Job j = path.size() < 12 && path.add(id) ? jobFor(id) : null;
        Double made = null;
        if (j != null) {
            double sum = 0;
            boolean can = true;
            for (Job.Input in : j.inputs()) {
                String sub = inputId(in);
                Double c = sub == null ? null : shopCost(sub, day, path);
                if (c == null) { can = false; break; }
                sum += c * in.count();
            }
            if (can) made = sum / j.outCount();
            path.remove(id);
        }
        if (shop > 0) return made == null ? (double) shop : Math.min(shop, made);
        if (j != null) return made;
        path.remove(id);
        return (double) Math.max(1, Prices.base(id));   // vanilla and raw things
    }

    /** The most one unit may pay when its parts come from a shop: the parts plus HONEST dollars an hour of machine time. */
    static double honestUnit(String id, double cost) { return cost + HONEST * bottleneck(id) / 3600; }

    /** What one unit pays in a customer order, before the own-chips top-up and the trust bonus. */
    public static double stdUnit(String id, long day, boolean fabOnly) {
        double list = Prices.base(id), unit = STD * list;
        if (fabOnly) return unit;
        long shop = PriceRules.cheapest(id, day);
        // a shop sells it finished: stay under that price, or buying and selling on would pay
        if (shop > 0) return Math.min(unit, UNDER_SHOP * shop);
        Double cost = shopCost(id, day);
        if (cost != null && machineMade(id)) unit = Math.min(unit, Math.max(FLOOR * list, honestUnit(id, cost)));
        return unit;
    }

    /** A new order of the ordinary board in the electronics section: 1.5 times what it was, under the same two guards. */
    public static long boosted(long budget, String id, int qty, boolean fabOnly, long day) {
        double want = budget * BOOST;
        if (!fabOnly) {
            long shop = PriceRules.cheapest(id, day);
            Double cost = shop > 0 ? null : shopCost(id, day);
            if (shop > 0) want = Math.min(want, UNDER_SHOP * shop * qty);
            else if (cost != null && machineMade(id)) want = Math.min(want, honestUnit(id, cost) * qty);
        }
        return Math.max(budget, Math.round(want / 10) * 10);
    }

    /**
     * The money on top of the winning price for `own` of the `qty` units made with the seller's own chips. It scales with the
     * bid: bidding the whole budget brings OWN times list, bidding half of it brings half of that.
     */
    public static long ownTopUp(String id, int qty, long budget, long winBid, int own) {
        int n = Math.min(own, qty);
        if (n <= 0 || qty <= 0 || budget <= 0) return 0;
        double more = Math.max(0, OWN * Prices.base(id) * qty / budget - 1);
        return Math.round(winBid * more * n / qty);
    }

    // ---- own chips ----

    private static Set<String> electronic;

    /** An item that only comes from chips: a chip, or something every job of which uses one. */
    static synchronized boolean chipBearing(String id) {
        if (electronic == null) {
            Map<String, List<Job>> by = new HashMap<>();
            for (Job j : Jobs.all()) by.computeIfAbsent(key(j.output().get()), k -> new ArrayList<>()).add(j);
            Set<String> set = new HashSet<>();
            for (String c : FabMade.CHIPS) set.add("indcomplex:" + c);
            for (boolean more = true; more; ) {
                more = false;
                for (var e : by.entrySet()) {
                    if (set.contains(e.getKey())) continue;
                    boolean all = e.getValue().stream().allMatch(j -> j.inputs().stream().anyMatch(in -> set.contains(String.valueOf(inputId(in)))));
                    if (all) more |= set.add(e.getKey());
                }
            }
            electronic = set;
        }
        return electronic.contains(id);
    }

    static synchronized void reset() { electronic = null; COST.clear(); SLOWEST.clear(); }

    public static boolean own(ItemStack s) { return s.has(Clients.OWN_CHIPS.get()) || FabMade.made(s); }

    /** Made from these: at least one own-chip part, and nothing that needs a chip but has no mark. */
    public static boolean ownFrom(List<ItemStack> used) {
        boolean any = false;
        for (ItemStack s : used) {
            if (own(s)) any = true;
            else if (chipBearing(key(s.getItem()))) return false;
        }
        return any;
    }

    // ---- machine time and materials ----

    /** False for goods crafted by hand. */
    public static boolean machineMade(String id) { return jobFor(id) != null; }

    /** Machine seconds per unit, by kind of machine, over the whole chain at base speed. */
    public static Map<MachineType.Kind, Double> seconds(String id) {
        Map<MachineType.Kind, Double> out = new EnumMap<>(MachineType.Kind.class);
        walk(id, 1, out, null, new HashSet<>());
        return out;
    }

    /** Seconds per unit at the slowest machine of the chain: one of each machine makes 3600 / this an hour. */
    public static synchronized double bottleneck(String id) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        Object data = server == null ? null : server.getRecipeManager();   // a new one after every data reload
        if (data != slowData) { SLOWEST.clear(); slowData = data; }
        Double had = SLOWEST.get(id);
        if (had == null) SLOWEST.put(id, had = slowest(id));
        return had;
    }

    private static double slowest(String id) { return seconds(id).values().stream().mapToDouble(d -> d).max().orElse(1); }

    /** Self-check: the job index and the kept answers against a plain scan and a fresh working out. Returns what differs. */
    static List<String> audit(long day) {
        List<String> bad = new ArrayList<>();
        List<Item> outs = new ArrayList<>();
        List<Job> jobs = new ArrayList<>(Jobs.all());
        jobs.removeIf(j -> Jobs.SITE.contains(j.id()));   // 043: a fab's own supplies are nobody's usual job
        for (Job j : jobs) outs.add(j.output().get());
        for (Item item : BuiltInRegistries.ITEM) {
            int i = 0;
            while (i < outs.size() && outs.get(i) != item) i++;
            if (Jobs.producing(item).orElse(null) != (i < outs.size() ? jobs.get(i) : null)) bad.add("job " + key(item));
        }
        for (String id : Prices.allIds()) {
            for (int twice = 0; twice < 2; twice++) {
                if (!Objects.equals(shopCost(id, day), shopCost(id, day, new HashSet<>()))) bad.add("shop cost " + id);
                if (bottleneck(id) != slowest(id)) bad.add("bottleneck " + id);
            }
        }
        return bad;
    }

    /** Bought supplies for one unit at list price. */
    public static double materials(String id) {
        double[] sum = {0};
        walk(id, 1, new EnumMap<>(MachineType.Kind.class), sum, new HashSet<>());
        return sum[0];
    }

    private static void walk(String id, double n, Map<MachineType.Kind, Double> secs, double[] leaf, Set<String> path) {
        Job j = path.size() < 14 && !path.contains(id) ? jobFor(id) : null;
        if (j == null) {
            if (leaf != null) leaf[0] += n * Prices.base(id);
            return;
        }
        path.add(id);
        double runs = n / j.outCount();
        secs.merge(j.kind(), runs * j.ticks() / 20.0, Double::sum);
        for (Job.Input in : j.inputs()) {
            String sub = inputId(in);
            if (sub != null) walk(sub, runs * in.count(), secs, leaf, path);
        }
        path.remove(id);
    }
}
