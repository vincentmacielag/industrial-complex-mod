/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Money;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public final class DeskServer {
    private DeskServer() {}

    public static void open(ServerPlayer p, String plot) { send(p, plot, "", true); }

    private static List<RefinerySite> sites(ServerPlayer p) {
        List<RefinerySite> l = new ArrayList<>();
        for (RefinerySite s : OilSites.get(p.server).sites.values()) if (OilStaff.member(p, s)) l.add(s);
        return l;
    }

    /** plot -> game time of the last sale pressed at its desk: a double click sells one load, not two */
    static final java.util.Map<String, Long> SOLD_AT = new java.util.HashMap<>();
    private static final int SALE_GAP = 10;

    static void act(ServerPlayer p, String action, CompoundTag d) {
        String plot = d.getString("plot");
        if (action.equals("open")) { send(p, plot, "", d.getBoolean("first")); return; }
        RefinerySite s = OilSites.get(p.server).sites.get(plot);
        if (s == null || !OilStaff.member(p, s)) { send(p, "", "That is not your refinery.", false); return; }
        send(p, plot, apply(p, s, action, d), false);
    }

    /** One action on one site; returns the sentence to show. */
    static String apply(ServerPlayer p, RefinerySite s, String action, CompoundTag d) {
        if (!Lanes.on("oil") && !action.equals("take") && !action.equals("move"))
            return "The oil business is switched off on this server. Your site is safe.";
        if (action.equals("take")) {
            Product pr = product(d.getInt("product"));
            if (!OilStaff.atSite(p, s)) return "Go to the refinery gate to take barrels.";
            if (s.depot[pr.ordinal()] == 0) return "There is no " + OilStaff.name(pr) + " in the depot.";
            int n = OilStaff.collect(p, s, pr, 64);
            return n > 0 ? "Took " + n + " barrels of " + OilStaff.name(pr) + "." : "No room in your inventory.";
        }
        if (action.equals("move")) {
            int n = OilStaff.load(s);
            if (n > 0) OilSites.get(p.server).setDirty();
            return n > 0 ? "Moved " + n + " barrels to the depot." : "No filled barrels are waiting.";
        }
        if (!OilStaff.manages(p, s)) return "Only the owner (or a partner of the company) can do that.";
        Role role = Role.values()[Math.floorMod(d.getInt("role"), Role.values().length)];
        String say = switch (action) {
            case "hire" -> {
                String why = OilStaff.hire(p, s, role);
                yield why == null ? "Hired the " + role.title + ". He is at work." : why;
            }
            case "fire" -> { OilStaff.fire(p.server, s, role); yield "Let the " + role.title + " go. Nothing is lost."; }
            case "hireall" -> OilStaff.hireAll(p, s);
            case "ship" -> {
                RefinerySite.Shipping[] v = RefinerySite.Shipping.values();
                int to = d.contains("to") ? d.getInt("to") : -1;
                if (to < 0 || to >= v.length) yield "Choose one of the three.";
                s.shipping = v[to];
                yield switch (s.shipping) {
                    case STAFF_SELLS -> "The Shipping Driver sells your barrels.";
                    case KEEP -> "Barrels stay in the depot. They are not sold.";
                    case OWN_COMPANY -> "Depot barrels go: your trucks store them at a port or airport. They are not sold.";
                };
            }
            case "jet" -> {
                s.jetShare = Math.max(0, Math.min(100, s.jetShare + (d.getBoolean("up") ? 10 : -10)));
                yield "Jet units may take " + s.jetShare + "% of new diesel.";
            }
            case "sell" -> sale(p.server, s, d.contains("mask") ? d.getInt("mask") : -1);
            case "order" -> {
                if (s.facility) yield "The refinery building is already ordered.";
                String look = Facility.LOOKS[Math.floorMod(d.getInt("look"), Facility.LOOKS.length)];
                int[] want = d.getIntArray("want");
                // building and equipment are one order: refuse before anything is taken when either would be refused
                if (want.length > 0) {
                    String no = OilInstall.blocked(p, s, Facility.price(p.server, s.plot), OilInstall.total(s, want), d.getLong("shown"));
                    if (no != null) yield no;
                }
                String why = Facility.order(p, s, look);
                if (why != null) yield why;
                String go = "Ordered. Stay near the plot until they finish.";
                yield want.length > 0 ? go + " " + OilInstall.buy(p, s, want, d.getLong("shown")) : go;
            }
            case "equip" -> equip(p, s, d);
            case "cancel" -> Facility.cancel(p, s);
            case "tank" -> {
                int free = OilInstall.freeTank(s);
                if (free < 0) yield "All " + RefinerySite.TANKS + " tanks are ordered or paid for.";
                if (d.contains("shown") && UnitKind.TANK.price > d.getLong("shown")) yield "The price changed. Look at it again.";
                Product pr = product(d.getInt("product"));
                String why = Facility.orderTank(p, s, free, pr);
                yield why == null ? "Tank " + (free + 1) + " for " + OilStaff.name(pr) + " is ordered." : why;
            }
            default -> "";
        };
        OilSites.get(p.server).setDirty();
        return say;
    }

    /** One press of a sell button. Only the ticked products come from the client; amounts, prices and limits are counted here. */
    static String sale(net.minecraft.server.MinecraftServer server, RefinerySite s, int mask) {
        long now = server.overworld().getGameTime();
        Long last = SOLD_AT.get(s.plot);
        if (last != null && now >= last && now - last < SALE_GAP) return "That sale is done. Wait a moment before the next one.";
        int held = 0;
        for (Product q : Product.values()) if ((mask & 1 << q.ordinal()) != 0) held += s.depot[q.ordinal()];
        if (held == 0) return "Nothing to sell: none of that is in the depot.";
        if (OilStaff.sellTicked(server, s, mask) == 0) return "Today's sales limit is reached for that. More sells tomorrow.";
        SOLD_AT.put(s.plot, now);
        return "Sold " + StaffData.get(server).crew(s.plot).lastSale + ".";
    }

    /** Buys what is on the wish, then names what now stands. The money and every refusal are OilInstall's. */
    private static String equip(ServerPlayer p, RefinerySite s, CompoundTag d) {
        int k = Math.floorMod(d.getInt("kind"), OilInstall.KINDS);
        int before = have(s, k);
        int[] want = d.getIntArray("want");
        String say = OilInstall.buy(p, s, want, d.getLong("shown"));
        int more = have(s, k) - before;
        if (more == 1 && want.length > k && want[k] == 1) return OilInstall.NAMES[k] + " " + (before + 1) + " is set up.";
        if (more > 1 && k == OilInstall.PUMP && want[k] == more) return more + " pumpjacks are set up.";
        return say;
    }

    private static int have(RefinerySite s, int kind) {
        if (kind == OilInstall.PUMP) return s.pumpjacks.size();
        if (kind == OilInstall.TANK) return s.tanks.size();
        int n = 0;
        for (OilPlots.Spot sp : OilPlots.spots()) if (sp.kind().ordinal() == kind && s.units.containsKey(sp.id())) n++;
        return n;
    }

    private static int most(int kind) {
        if (kind == OilInstall.PUMP) return OilInstall.maxPumps();
        if (kind == OilInstall.TANK) return RefinerySite.TANKS;
        int n = 0;
        for (OilPlots.Spot sp : OilPlots.spots()) if (sp.kind().ordinal() == kind) n++;
        return n;
    }

    private static String what(int kind) {
        if (kind == OilInstall.PUMP) return "Pumps crude out of the ground";
        UnitKind u = UnitKind.values()[kind];
        if (kind == OilInstall.TANK) return "Holds " + String.format("%,d", UnitKind.TANK_BARRELS) + " barrels";
        String an = String.format("%,d", u.perHour) + " an hour";
        return u.in == null ? "Fills barrels, " + an : "Makes " + OilStaff.name(u.out) + ", " + an;
    }

    /** Why this kind cannot be bought now, for its row; "" = it can. Money is checked against the price on the screen. */
    private static String blockedWhy(ServerPlayer p, RefinerySite s, int kind, int free, int waiting) {
        if (!Lanes.on("oil")) return "The oil business is switched off on this server.";
        if (!OilStaff.manages(p, s)) return "Only the owner or a company partner can buy.";
        boolean tank = kind == OilInstall.TANK;
        if (!tank && !net.indcomplex.turnkey.Turnkey.on()) return net.indcomplex.turnkey.Turnkey.OFF;
        if (free <= 0) return waiting > 0 ? "All places filled or paid for." : "All places filled.";
        if (!s.facility && !Facility.ordered(p.server, s.plot)) return "Order the refinery building first.";
        if (tank && !s.facility) return "Tanks can be ordered once the building stands.";
        if (!tank && s.facility) {
            String why = why(p.server, s, kind);
            if (!why.isEmpty()) return why;
        }
        long each = tank ? UnitKind.TANK.price : OilInstall.each(kind);
        net.indcomplex.business.BizData.Biz b = s.biz.isEmpty() ? null : net.indcomplex.business.BizData.get(p.server).biz.get(s.biz);
        String over = b == null || OilInstall.funds(p.server, s) < each ? null : OilInstall.overLimit(b, p.getUUID(), each);
        return over == null ? "" : over;
    }

    /** "" = it can be set up now, else the place that is in the way (the check OilInstall makes before it takes money). */
    private static String why(net.minecraft.server.MinecraftServer server, RefinerySite s, int kind) { return OilInstall.why(server, s, kind); }

    private static Product product(int i) { return Product.values()[Math.floorMod(i, Product.values().length)]; }

    private static void send(ServerPlayer p, String plot, String say, boolean first) {
        CompoundTag t = new CompoundTag();
        t.putString("say", say);
        t.putBoolean("first", first);
        List<RefinerySite> mine = sites(p);
        RefinerySite s = null;
        for (RefinerySite x : mine) if (x.plot.equals(plot)) s = x;
        if (s == null && !mine.isEmpty()) s = mine.get(0);
        if (s != null) {
            t.putString("plot", s.plot);
            t.putString("name", title(s.plot));
            ListTag plots = new ListTag();
            for (RefinerySite x : mine) plots.add(net.minecraft.nbt.StringTag.valueOf(x.plot));
            t.put("plots", plots);
            t.putBoolean("facility", s.facility);
            t.putBoolean("manages", OilStaff.manages(p, s));
            t.putInt("ship", s.shipping.ordinal());
            t.putString("warehouse", OilPickup.warehouse(p.server, s));
            t.putInt("barrel", OilPlantData.get(p.server).plant(s.plot).barrel);
            t.putString("truckMissing", OilPickup.missing(p.server, s));
            t.putString("truckNote", OilPickup.note(p.server, s));
            OilStatus.Line now = OilStatus.of(p.server, s);
            t.putString("verdict", now.text());
            t.putInt("vState", now.state());
            t.putInt("vFix", now.fix());
            t.putInt("most", OilStaff.LOAD);
            t.putBoolean("driver", StaffData.get(p.server).crew(s.plot).has(Role.DRIVER));
            t.putLong("driverWage", Role.DRIVER.wage);
            t.putInt("percent", Facility.percent(p.server, s.plot));
            t.putString("oldLook", Facility.oldLook(p.server, s.plot));
            t.putLong("tankPrice", UnitKind.TANK.price);
            t.putInt("jet", s.jetShare);
            t.putLong("buildPrice", Facility.price(p.server, s.plot));
            t.putBoolean("building", !s.facility && Facility.ordered(p.server, s.plot));
            t.putLong("back", Facility.cancelBack(p.server, s.plot));
            t.putBoolean("turnkey", net.indcomplex.turnkey.Turnkey.on());
            t.putInt("due", s.due.size());
            if (OilStaff.manages(p, s)) {
                t.putLong("funds", OilInstall.funds(p.server, s));
                t.putBoolean("company", !s.biz.isEmpty());
            }
            ListTag kinds = new ListTag();
            for (int k = 0; k < OilInstall.KINDS; k++) {
                CompoundTag x = new CompoundTag();
                boolean tank = k == OilInstall.TANK;
                int have = have(s, k), most = most(k), free = OilInstall.free(s, k), waiting = Math.max(0, most - have - free);
                x.putString("name", OilInstall.NAMES[k]);
                x.putString("what", what(k));
                x.putLong("each", tank ? UnitKind.TANK.price : OilInstall.each(k));
                x.putLong("installed", OilInstall.each(k));
                x.putInt("have", have);
                x.putInt("max", most);
                x.putInt("free", free);
                x.putInt("waiting", waiting);
                x.putBoolean("tank", tank);
                x.putBoolean("pump", k == OilInstall.PUMP);
                x.putString("why", blockedWhy(p, s, k, free, waiting));
                x.putInt("start", OilInstall.START[k]);
                kinds.add(x);
            }
            t.put("kinds", kinds);
            t.putInt("pumpjacks", s.pumpjacks.size());
            t.putInt("pumpMax", OilInstall.maxPumps());
            t.putInt("tanks", s.tanks.size());
            StaffData.Crew c = StaffData.get(p.server).crew(s.plot);
            ListTag roles = new ListTag();
            for (Role r : Role.values()) {
                CompoundTag x = new CompoundTag();
                x.putString("title", r.title + " - " + Money.fmt(r.wage) + " a day");
                x.putString("status", OilStaff.status(p.server, s, r));
                x.putBoolean("hired", c.has(r));
                roles.add(x);
            }
            t.put("roles", roles);
            t.putBoolean("noManager", !c.has(Role.MANAGER));
            ListTag stock = new ListTag();
            for (Product pr : Product.values()) {
                CompoundTag x = new CompoundTag();
                x.putString("name", OilStaff.name(pr));
                x.putLong("tank", s.amount(pr) / RefinerySite.MB);
                x.putLong("cap", s.capacity(pr) / RefinerySite.MB);
                x.putInt("filler", s.atFiller[pr.ordinal()]);
                x.putInt("depot", s.depot[pr.ordinal()]);
                x.putLong("price", OilStaff.price(p.server, pr));
                x.putInt("left", OilSites.get(p.server).left(s.owner, pr, net.indcomplex.economy.Bank.day(p.server)));
                stock.add(x);
            }
            t.put("stock", stock);
        }
        PacketDistributor.sendToPlayer(p, new DeskNet.View(t));
    }

    private static String title(String plot) {
        OilPlots.Plot pl = OilPlots.plot(plot);
        if (pl == null) return plot;
        StringBuilder b = new StringBuilder();
        for (String w : pl.country().split("_")) if (!w.isEmpty()) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        return b + "refinery";
    }
}
