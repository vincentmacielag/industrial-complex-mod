/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.core.Lanes;
import net.indcomplex.datacenter.Hosting;
import net.indcomplex.estate.EstateData;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Row;
import net.indcomplex.manage.Crew;
import net.indcomplex.minemgmt.MineBook;
import net.indcomplex.minemgmt.Ship;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.indcomplex.mining.OreData;
import net.indcomplex.oil.site.OilSites;
import net.indcomplex.oil.site.Product;
import net.indcomplex.oil.site.RefinerySite;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.ShipTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

final class PlaceStock {
    private PlaceStock() {}

    static void add(ServerPlayer p, Places.Place q, Map<String, List<Row>> out, boolean seen) {
        mines(p, q, out);
        refinery(p, q, out);
        dock(p, q, out);
        dataCentre(p, q, out);
        land(p, q, out, seen);
    }

    // ------------------------------------------------------------------ mines and quarries
    private static void mines(ServerPlayer p, Places.Place q, Map<String, List<Row>> out) {
        Set<String> mine = new LinkedHashSet<>(), seen = new LinkedHashSet<>();
        for (String a : Places.accounts(p)) mine.add(Crew.cargoId(a));
        OreData ore = OreData.get(p.server);
        CargoData data = CargoData.get(p.server);
        for (String pad : q.tokens) {
            OreData.Plot plot = ore.plots.get(pad);
            if (plot == null || !mine.contains(plot.account)) continue;
            MineSites.Site site = MineSites.byId(plot.site);
            if (site == null) continue;
            String key = OreApi.key(site.id);
            MineBook.Cfg cfg = MineBook.get(p.server).plots.get(pad);
            List<Row> rows = new ArrayList<>();
            if (seen.add(plot.account + "|" + key)) {
                int used = data.used(plot.account, key), cap = OreApi.capacity(key);
                CompoundTag a = new CompoundTag();
                a.putString("pad", pad);
                Action page = new Action("client:mine", "Open mine page", a, false);
                rows.add(row("full" + pad, "Warehouse: " + used + " of " + cap + " stacks full", "Keep, sell, deliver or mill it on the mine page.",
                        used >= cap ? "Full: the crew has stopped." : "", page));
                Map<String, Integer> goods = new LinkedHashMap<>(), other = new LinkedHashMap<>();
                for (ItemStack s : data.store(plot.account, key))
                    if (!s.isEmpty()) (Ship.goods(s) ? goods : other).merge(s.getHoverName().getString(), s.getCount(), Integer::sum);
                goods.forEach((name, n) -> rows.add(row("ore" + pad + name, num(n) + " x " + name, "", "")));
                other.forEach((name, n) -> rows.add(row("other" + pad + name, num(n) + " x " + name, "Supplies in the warehouse: not sold with the ore.", "")));
                if (goods.isEmpty()) rows.add(row("noore" + pad, "No ore or stone in the warehouse", "What the crew brings up shows here.", ""));
                onTheRoad(data, plot.account, Set.of(key), "road" + pad, rows);
            }
            if (cfg != null && cfg.account.equals(plot.account)) {
                if (!cfg.owed.isEmpty()) rows.add(row("owed" + pad, "Waiting to be delivered" + (cfg.targetName.isEmpty() ? "" : " to " + cfg.targetName),
                        list(cfg.owed), ""));
                if (!cfg.toMill.isEmpty()) rows.add(row("mill" + pad, "Waiting to go to the mill", list(cfg.toMill), ""));
            }
            if (!rows.isEmpty()) out.computeIfAbsent("Held at " + site.name, k -> new ArrayList<>()).addAll(rows);
        }
    }

    private static String list(Map<String, Integer> m) {
        StringBuilder b = new StringBuilder();
        m.forEach((id, n) -> b.append(b.length() == 0 ? "" : ", ").append(num(n)).append(" x ").append(itemName(id)));
        return b.toString();
    }

    /** The name of an item. (Install.itemName knows blocks only: raw iron came out as "Air".) */
    private static String itemName(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)).getDescription().getString();
    }

    private static String num(long n) { return String.format(java.util.Locale.US, "%,d", n); }

    /** Cargo runs of this account that are loading at or heading to one of these stores. */
    private static void onTheRoad(CargoData data, String account, Set<String> keys, String id, List<Row> rows) {
        for (CargoData.Job j : data.jobs.values()) {
            if (!j.account.equals(account) || !(keys.contains(j.from) || keys.contains(j.to))) continue;
            int n = 0;
            for (ItemStack s : j.aboard) n += s.getCount();
            if (n > 0) rows.add(row(id + j.id, num(n) + " items on a truck or ship", (keys.contains(j.to) ? "On the way here. " : "Sent from here. ") + j.status, ""));
        }
    }

    // ------------------------------------------------------------------ refinery
    private static void refinery(ServerPlayer p, Places.Place q, Map<String, List<Row>> out) {
        if (q.plot.isEmpty() || !Lanes.on("oil")) return;
        RefinerySite s = OilSites.get(p.server).sites.get(q.plot);
        if (s == null) return;
        List<Row> rows = new ArrayList<>();
        for (Product k : Product.values()) {
            long barrels = s.amount(k) / RefinerySite.MB;
            int filled = s.atFiller[k.ordinal()], depot = s.depot[k.ordinal()];
            if (barrels <= 0 && filled <= 0 && depot <= 0) continue;
            String name = itemName("indcomplex:" + k.item);
            rows.add(row(q.plot + "oil" + k.ordinal(), name + ": " + num(barrels) + " of " + num(s.capacity(k) / RefinerySite.MB) + " barrels in tanks",
                    filled <= 0 && depot <= 0 ? "" : num(filled) + " barrelled at the filler, " + num(depot) + " in the depot.", ""));
        }
        if (rows.isEmpty()) rows.add(row(q.plot + "dry", "The tanks and the depot are empty", "Crude and fuel show here once the pumpjacks and the refinery run.", ""));
        if (!s.due.isEmpty()) rows.add(row(q.plot + "due", "Equipment paid for and on its way: " + s.due.size(), "It is fitted by itself.", ""));
        out.put("In the tanks", rows);
    }

    // ------------------------------------------------------------------ shipping yard
    private static void dock(ServerPlayer p, Places.Place q, Map<String, List<Row>> out) {
        DockData docks = DockData.get(p.server.overworld());
        for (String id : q.tokens) {
            DockData.State st = docks.docks.get(id);
            if (st == null) continue;
            List<Row> rows = new ArrayList<>();
            ShipTypes.Type t = st.ship.isEmpty() ? null : ShipTypes.get(st.ship);
            if (t == null) rows.add(row(id + "slip", "Empty slip", "A ship being built and the parts delivered for it show here.", ""));
            else {
                boolean done = st.stage >= ShipTypes.STAGES;
                rows.add(row(id + "ship", t.label() + (done ? ": finished" : ": stage " + (st.stage + 1) + " of " + ShipTypes.STAGES),
                        done ? "Launch her at the dock." : "Deliver parts at the dock's project board.", ""));
                if (!done) t.stages().get(st.stage).need().forEach((part, n) -> rows.add(row(id + part,
                        itemName(part) + ": " + st.delivered.getOrDefault(part, 0) + " of " + n + " delivered", "", "")));
            }
            st.extras.forEach((part, n) -> rows.add(row(id + "x" + part, num(n) + " x " + itemName(part) + " fitted out", "", "")));
            out.put("At the dock", rows);
        }
    }

    // ------------------------------------------------------------------ data centre
    private static void dataCentre(ServerPlayer p, Places.Place q, Map<String, List<Row>> out) {
        var centres = Places.centres(p);
        List<Row> rows = new ArrayList<>();
        for (String a : Places.accounts(p))
            for (Hosting.Site d : centres.getOrDefault(Places.hostKey(a), List.of())) {
                BlockPos at = BlockPos.of(d.key);
                if (q.claim != null ? !q.in(at.getX(), at.getZ()) : !q.key.equals("d:" + d.key)) continue;
                rows.add(row("dc" + d.key, "Servers: " + d.compute + " compute, " + d.storage + " storage, " + d.ai + " AI",
                        d.coolers + " coolers. A data center holds no goods: its earnings show under Money.", ""));
            }
        if (!rows.isEmpty()) out.put("In the data center", rows);
    }

    // ------------------------------------------------------------------ warehouses, yards and factories on land
    private static void land(ServerPlayer p, Places.Place q, Map<String, List<Row>> out, boolean seen) {
        if (q.claim == null) return;
        String account = Crew.cargoId(q.account);
        CargoData data = CargoData.get(p.server);
        List<Row> rows = new ArrayList<>();
        Set<String> keys = new LinkedHashSet<>(), ids = new LinkedHashSet<>();
        boolean own = MyState.mine(p, q.account);   // a partner on one plot does not see the owner's whole store
        for (BlockPos bay : own ? data.bayList(account) : List.<BlockPos>of()) {
            if (!q.in(bay.getX(), bay.getZ())) continue;
            String id = net.indcomplex.cargo.Places.bayId(bay);
            ids.add(id);
            keys.add(data.key(account, id));
        }
        Map<String, Integer> held = new LinkedHashMap<>();
        for (String key : keys) for (ItemStack s : data.store(account, key))
            if (!s.isEmpty()) held.merge(s.getHoverName().getString(), s.getCount(), Integer::sum);
        held.forEach((name, n) -> rows.add(row("bay" + name, num(n) + " x " + name, "", "")));
        if (!keys.isEmpty() && held.isEmpty()) rows.add(row("baynone", "Nothing in the cargo store", "Goods sent to your Loading Bay here show up in this list.", ""));
        ids.addAll(keys);
        onTheRoad(data, account, ids, "landroad", rows);
        for (EstateData.Site site : EstateData.get(p.server).sites.values()) {
            if (!own || q.claims.stream().noneMatch(c -> c.kind == net.indcomplex.property.Claim.Kind.DEED && site.claims.contains(c.id))) continue;
            int i = 0;
            for (EstateData.Delivery d : site.inbox) {
                BlockPos bay = BlockPos.of(d.bay);
                if (d.account.equals(account) && q.in(bay.getX(), bay.getZ()))
                    rows.add(row("inbox" + site.id + ":" + i++, num(d.count) + " x " + d.what.getHoverName().getString() + " waiting to be unloaded",
                            "Trucked to the warehouse bay.", ""));
            }
        }
        if (!rows.isEmpty()) out.put(keys.isEmpty() ? "On the way" : "Cargo store (one for all your Loading Bays on this landmass)", rows);
        if (!seen) out.put("Chests and barrels", new ArrayList<>(List.of(row("chests", "What is in chests, barrels and part bins is only known there",
                "It is not saved with the place: go to " + q.x + ", " + q.z + " and open them."
                        + (own ? " Goods sent through a Loading Bay are listed on this page." : " The owner's cargo store is not shown to partners."),
                "", Places.showMe(p, q)))));
    }

    private static Row row(String key, String title, String detail, String alert, Action... a) {
        return new Row(Places.BUY, key, title, detail, alert, List.of(a));
    }
}
