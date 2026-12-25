/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.cargo.Cargo;
import net.indcomplex.cargo.CargoEngine;
import net.indcomplex.cargo.Carrier;
import net.indcomplex.cargo.Place;
import net.indcomplex.cargo.Places;
import net.indcomplex.cargo.Result;
import net.indcomplex.core.Lanes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class OilPickup {
    private OilPickup() {}

    /** fewer barrels than this wait for more: a trip costs money */
    public static final int LEAST = 64;
    private static final Product[] BEST_FIRST = {Product.JET, Product.DIESEL, Product.GASOLINE, Product.REFINED, Product.CRUDE};
    static final String NO_TRUCK = "Missing: you have no truck.", NO_DRIVER = "Missing: a truck driver (hire one in Shipping co).";
    private static final Map<String, String> NOTES = new HashMap<>();

    /** How the pickup stands, in plain words: what is missing first, never empty. */
    public static String note(MinecraftServer server, RefinerySite s) {
        String missing = missing(server, s);
        if (!missing.isEmpty()) return missing;
        int n = waiting(s);
        return NOTES.getOrDefault(s.plot, n < LEAST ? "Waiting: trucks come at " + LEAST + " barrels in the depot (" + n + " now)." : "A truck is due.");
    }

    static int waiting(RefinerySite s) {
        int n = 0;
        for (int x : s.depot) n += x;
        return n;
    }

    /** How full the warehouse is that the trucks take the barrels to. */
    static String warehouse(MinecraftServer server, RefinerySite s) {
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null) return "";
        CargoEngine g = Cargo.engine(server);
        String from = Places.bayId(plot.at(103, 205, 64)), account = account(s);
        Place to = g.hub(from, Carrier.LINE, "");
        if (to == null) to = g.hub(from, Carrier.AIRFIRM, "");
        if (to == null) return "no port or airport in reach";
        return to.name() + " (" + g.data.used(account, to.id()) + "/" + g.capacity(account, to.id()) + " stacks used)";
    }

    /** What stops any pickup, "" when nothing obvious is missing. */
    static String missing(MinecraftServer server, RefinerySite s) {
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null) return "";
        CargoEngine g = Cargo.engine(server);
        String from = Places.bayId(plot.at(103, 205, 64)), account = account(s);
        if (g.data.vehicles.values().stream().noneMatch(v -> v.account.equals(account) && v.type.mode == net.indcomplex.cargo.Mode.TRUCK))
            return NO_TRUCK;
        if (g.data.crew.values().stream().noneMatch(c -> c.account.equals(account) && c.role.equals("driver"))) return NO_DRIVER;
        if (g.hub(from, Carrier.LINE, "") == null && g.hub(from, Carrier.AIRFIRM, "") == null) return "Missing: a port or airport in reach.";
        return "";
    }

    private static String account(RefinerySite s) { return s.biz.isEmpty() ? s.owner.toString() : "biz:" + s.biz; }

    /** away = the owner side is offline: the trip writes no history line, it goes into the one summary. */
    static void run(MinecraftServer server, RefinerySite s, boolean away) {
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null || !Lanes.on("oil") || s.shipping != RefinerySite.Shipping.OWN_COMPANY) { NOTES.remove(s.plot); return; }
        if (waiting(s) < LEAST) { NOTES.remove(s.plot); return; }
        List<ItemStack> goods = new ArrayList<>();
        int[] offered = new int[Product.values().length];
        for (Product p : BEST_FIRST) {
            Item item = OilStaff.item(p);
            int most = new ItemStack(item).getMaxStackSize();
            for (int left = s.depot[p.ordinal()]; left > 0 && goods.size() < CargoEngine.OWN_STACKS; left -= most) {
                ItemStack st = new ItemStack(item, Math.min(left, most));
                goods.add(st);
                offered[p.ordinal()] += st.getCount();
            }
        }
        CargoEngine g = Cargo.engine(server);
        String account = account(s);
        java.util.UUID who = g.env.person(account, OilStaff.actor(server, s));
        Result[] got = new Result[1];
        long had = g.env.balance(account);
        Runnable trip = () -> got[0] = g.pickup(account, who, plot.at(103, 205, 64), goods);
        if (away) {
            g.awayTrip = true;
            try { OilStaff.unlogged(server, s, trip); }
            finally { g.awayTrip = false; }
        } else trip.run();
        Result r = got[0];
        for (ItemStack left : goods)
            for (Product p : Product.values()) if (left.is(OilStaff.item(p))) offered[p.ordinal()] -= left.getCount();
        if (r.ok()) for (Product p : Product.values()) {
            int n = s.takeDepot(p, offered[p.ordinal()]);
            if (away) s.awayShipped += n;
        }
        if (away) s.awayTrips += had - g.env.balance(account);
        String before = NOTES.put(s.plot, r.message());
        if (!r.ok() && before == null) OilStaff.tell(server, s, "Your shipping company has not picked up: " + r.message());
        OilSites.get(server).setDirty();
    }
}
