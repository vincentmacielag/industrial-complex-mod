/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.minemgmt;

import net.indcomplex.mill.Mill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.mining.MineBridge;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.Mining;
import net.indcomplex.mining.OreApi;
import net.indcomplex.mining.OreData;
import net.indcomplex.mining.OreWork;
import net.indcomplex.property.Claim;
import net.indcomplex.shop.ShopServer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MinePage {
    private MinePage() {}

    /** Colours of a text line, a card stripe or a button. */
    public static final int PLAIN = 0, DIM = 1, GREEN = 2, RED = 3, GOLD = 4;

    private record Seen(long tick, List<Ship.Target> list) {}
    private static final Map<String, Seen> TARGETS = new HashMap<>();

    static void clear() { TARGETS.clear(); }

    private static final class Card {
        final CompoundTag t = new CompoundTag();
        final ListTag lines = new ListTag(), buttons = new ListTag();
        Card(String head, int stripe) {
            t.putString("head", head);
            t.putInt("stripe", stripe);
            t.put("lines", lines);
            t.put("buttons", buttons);
        }
        Card line(String text, int colour) {
            CompoundTag l = new CompoundTag();
            l.putString("t", text);
            l.putInt("c", colour);
            lines.add(l);
            return this;
        }
        CompoundTag button(String id, String label, int tint) {
            CompoundTag b = new CompoundTag();
            b.putString("id", id);
            b.putString("label", label);
            b.putInt("tint", tint);
            b.put("args", new CompoundTag());
            buttons.add(b);
            return b;
        }
    }

    private static CompoundTag args(CompoundTag button) { return button.getCompound("args"); }

    private static String minutes(long ticks) {
        long s = Math.max(0, ticks) / 20;
        return s < 60 ? "under a minute" : s / 60 + " min";
    }

    private static String items(Map<String, Integer> m, int most) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (var e : m.entrySet()) {
            if (n++ == most) { b.append(", and ").append(m.size() - most).append(" more kinds"); break; }
            if (b.length() > 0) b.append(", ");
            b.append(e.getValue()).append(' ').append(Prices.nice(e.getKey()));
        }
        return b.toString();
    }

    public static String title(Claim c, MineSites.Site site) {
        int at = c.key.lastIndexOf("_p");
        String n = at < 0 ? "" : c.key.substring(at + 2);
        return site.name + " - plot " + n;
    }

    /** Why the plot stands still (red), or partly (gold), with the button that mends it. */
    private static Card status(ServerPlayer p, Env env, OreData.Plot plot, MineSites.Site site, MineBook.Cfg cfg) {
        String key = OreApi.key(site.id);
        long wage = ShopServer.wage("miner");
        Card k;
        if (plot.miners.isEmpty() && plot.robots == 0) {
            k = new Card("Stopped: nobody works here", RED).line("Hire a miner or set a mining robot to work.", DIM);
            k.button("hire", "+ Miner", GREEN);
        } else if (env.data.used(plot.account, key) >= OreApi.capacity(key) || plot.status.equals(MineBridge.FULL)) {
            k = new Card("Stopped: the warehouse is full", RED).line("Sell the stock, or have it delivered to a facility of yours.", DIM);
            k.button("sellnow", "Sell now", GREEN);
            k.button("pick", "Deliver to...", GOLD);
        } else if (plot.status.equals(MineBridge.LIMIT)) {
            k = new Card("Stopped: hourly limit reached", RED).line("Mines bring up at most " + Money.fmt(OreApi.HOUR_CAP)
                    + " of ore per real hour and person. It goes on by itself in the next hour.", DIM);
        } else if (!plot.miners.isEmpty() && env.balance(plot.account) < wage) {
            k = new Card(plot.robots > 0 ? "Partly stopped: miners not paid" : "Stopped: wages not paid", plot.robots > 0 ? GOLD : RED)
                    .line("A miner costs " + Money.fmt(wage) + " a game day. Put money in the account at a bank; they start again by themselves.", DIM);
        } else if (plot.robots > 0 && Supply.packs(plot) == 0 && (plot.robotDays >= 6 || plot.status.equals(MineBridge.BATTERY))) {
            k = new Card(plot.miners.isEmpty() ? "Stopped: robots need a battery pack" : "Partly stopped: robots need a battery pack", plot.miners.isEmpty() ? RED : GOLD)
                    .line("One pack runs a robot for 6 game days.", DIM);
            k.button("battery", "Buy 1 pack: " + Money.fmt(Supply.price(p.server, p.getUUID(), Supply.battery())), GREEN);
            if (!cfg.supply) k.button("supply", "Keep it supplied", GOLD);
        } else {
            k = new Card("Working", GREEN).line("Ore comes up while you or a partner are online.", DIM);
        }
        if (!cfg.problem.isEmpty()) k.line(cfg.problem, RED);
        return k;
    }

    public static CompoundTag state(ServerPlayer p, Claim c, String view, String say, boolean ok) {
        CompoundTag out = new CompoundTag();
        ListTag cards = new ListTag();
        out.put("cards", cards);
        out.putString("pad", c == null ? "" : c.key);
        out.putString("view", view);
        out.putString("say", say);
        out.putBoolean("ok", ok);
        MineSites.Site site = c == null ? null : MineBridge.siteOfPad(c.key);
        if (site == null || c.owner == null || !c.isMember(p.getUUID())) { out.putString("no", say.isEmpty() ? "That plot is not yours." : say); return out; }
        OreData.Plot plot = MineBridge.record(p.server, c);
        Env env = new Env(p.server, CargoData.get(p.server));
        MineBook.Cfg cfg = MineBook.get(p.server).cfg(plot.pad, plot.account);
        out.putString("title", title(c, site));
        boolean runs = MineBridge.runs(p.server, c, p.getUUID());
        out.putString("money", runs ? c.ownerLabel() + ": " + Money.fmt(env.balance(plot.account)) : "");
        if (view.equals("pick") || view.startsWith("pick:")) pick(p, plot, site, cfg, view.startsWith("pick:") ? view.substring(5) : "", cards);
        else if (view.equals("mill")) mill(p, env, plot, site, cfg, cards);
        else if (view.startsWith("millroute:") && view.length() > 10) millRoute(p, env, plot, site, cfg, view.substring(10), cards);
        else page(p, c, env, plot, site, cfg, cards);
        if (!runs) for (int i = 0; i < cards.size(); i++) {   // a member who may not spend sees the page without the buttons
            ListTag b = cards.getCompound(i).getList("buttons", 10);
            b.removeIf(t -> !((CompoundTag) t).getString("id").equals("back"));
        }
        return out;
    }

    /** Every material known for this plot: stock, last load, configured routes/modes, and the site's ore/rock profile. */
    static List<String> knownItems(Env env, MineBook.Cfg cfg, String account, MineSites.Site site, boolean millableOnly) {
        Set<String> all = new LinkedHashSet<>();
        all.addAll(Ship.stock(env, account, site).keySet());
        all.addAll(cfg.last.keySet());
        all.addAll(cfg.items.keySet());
        all.addAll(cfg.millRoutes.keySet());
        all.addAll(cfg.deliverRoutes.keySet());
        all.addAll(cfg.toMill.keySet());
        all.addAll(cfg.owed.keySet());
        if (site != null) {
            for (Object[] e : MineSites.PROFILES.getOrDefault(site.profile, List.of())) {
                String raw = MineSites.RAW.get((String) e[0]);
                if (raw != null) all.add(raw);
            }
            if (site.quarry()) {
                for (String k : new String[]{"gold", "titanium", "diamond"}) {
                    String raw = MineSites.RAW.get(k);
                    if (raw != null) all.add(raw);
                }
                if (site.rock != null) all.add(Mining.rockItem(site.rock));
            } else {
                if (site.rare != null && !site.rare.isEmpty()) {
                    String raw = MineSites.RAW.get(site.rare);
                    if (raw != null) all.add(raw);
                }
                all.add("minecraft:cobblestone");
            }
        }
        List<String> out = new ArrayList<>();
        for (String id : all) {
            if (id == null || id.isEmpty()) continue;
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) continue;
            if (millableOnly && !MillShip.millable(id)) continue;
            out.add(id);
        }
        return out;
    }

    private static String modeName(int m) {
        return switch (m) {
            case MineBook.SELL -> "Sell";
            case MineBook.DELIVER -> "Deliver";
            case MineBook.MILL -> "Mill";
            default -> "Keep";
        };
    }

    private static void pick(ServerPlayer p, OreData.Plot plot, MineSites.Site site, MineBook.Cfg cfg, String itemId, ListTag cards) {
        boolean perItem = !itemId.isEmpty();
        Card head = new Card(perItem ? "Deliver " + Prices.nice(itemId) + " to a facility you own" : "Deliver to a facility you own", GOLD)
                .line(perItem ? "Pick a container on your land for " + Prices.nice(itemId) + ". Other materials keep their own routes."
                        : "Chests, barrels, part bins and loading bays on your land. A carrier takes each load there for a fee.", DIM);
        if (perItem) head.t.putString("icon", itemId);
        head.button("back", "Back to the mine", PLAIN);
        if (perItem && cfg.deliverRoutes.containsKey(itemId)) {
            args(head.button("delivclear", "Use plot default", GOLD)).putString("id", itemId);
        }
        cards.add(head.t);
        Seen seen = seen(p, plot, site);
        int usual = usualStacks(plot, site, cfg);
        Env env = new Env(p.server, CargoData.get(p.server));
        MineBook.DeliverRoute current = perItem ? cfg.deliverRoute(itemId) : (cfg.hasTarget ? new MineBook.DeliverRoute(cfg.target, cfg.targetName) : null);
        for (Ship.Target t : seen.list) {
            long fee = Ship.fee(usual, Ship.away(site, t.pos()));
            Card k = new Card(t.name(), current != null && current.pos == t.pos() ? GREEN : PLAIN)
                    .line(t.away() + " blocks away, about " + Money.fmt(fee) + " per load of " + usual + " stacks", DIM);
            CompoundTag b = k.button("target", "Deliver here", GREEN);
            args(b).putLong("pos", t.pos());
            args(b).putString("name", t.name());
            if (perItem) args(b).putString("item", itemId);
            b.putString("ask", (perItem ? "Deliver " + Prices.nice(itemId) : "Deliver each load") + " to " + t.name()
                    + "? About " + Money.fmt(fee) + " per load, paid from the plot owner's account.");
            String dear = dearer(env, plot, site, cfg, fee);
            if (!dear.isEmpty()) {
                k.line(dear, RED);
                b.putString("ask", b.getString("ask") + " " + dear);
            }
            cards.add(k.t);
        }
        if (seen.list.isEmpty()) cards.add(new Card("No container found", RED)
                .line("Buy land or a building (Tablet > Property), put a chest or a loading bay on it, then come back.", DIM).t);
    }

    /** The containers on the account's (and player's companies') land, refreshed every second so newly placed bins appear immediately. */
    private static Seen seen(ServerPlayer p, OreData.Plot plot, MineSites.Site site) {
        long now = p.server.getTickCount();
        BlockPos near = p.blockPosition();
        String cacheKey = plot.account + "|" + site.id + "|" + (near.getX() >> 4) + "," + (near.getZ() >> 4);
        Seen seen = TARGETS.get(cacheKey);
        if (seen == null || seen.list.isEmpty() || now - seen.tick > 20) {
            if (TARGETS.size() > 64) TARGETS.clear();
            int[] w = OreApi.warehouse(site);
            var ow = p.server.overworld();
            seen = new Seen(now, Ship.targets(ow, plot.account, Ship.claims(ow), w[0], w[1], near));
            TARGETS.put(cacheKey, seen);
        }
        return seen;
    }

    /** The "Send to the mill" page: multi-select materials, per-material routes, defaults, and Send now. */
    private static void mill(ServerPlayer p, Env env, OreData.Plot plot, MineSites.Site site, MineBook.Cfg cfg, ListTag cards) {
        var ow = p.server.overworld();
        List<String> millables = knownItems(env, cfg, plot.account, site, true);
        Map<String, Integer> stock = Ship.stock(env, plot.account, site);
        List<String> selectedIds = new ArrayList<>();
        for (String id : millables) if (cfg.goesToMill(id)) selectedIds.add(id);

        Card head = new Card("Send to the mill", GOLD)
                .line("The mill turns ore and raw metal into ingots for 3% of their value plus delivery ($15 and $1 a stack per km). Stone, coal and gems stay here.", DIM);
        head.button("back", "Back to the mine", PLAIN);
        cards.add(head.t);

        Card sel = new Card("1. Select materials to mill (" + selectedIds.size() + " of " + millables.size() + ")", selectedIds.isEmpty() ? PLAIN : GREEN)
                .line("Pick which ores go to the mill. Ores sharing an ingot and destination batch into one delivery fee.", DIM);
        for (String id : millables) {
            boolean on = cfg.goesToMill(id);
            int qty = stock.getOrDefault(id, 0);
            args(sel.button("milltoggle", (on ? "[x] " : "[ ] ") + Prices.nice(id) + " (" + qty + ")", on ? GREEN : PLAIN)).putString("id", id);
        }
        if (selectedIds.size() < millables.size()) sel.button("millall", "Select all", GOLD);
        if (!selectedIds.isEmpty() || cfg.mode == MineBook.MILL) sel.button("milloff", "Deselect all", PLAIN);
        cards.add(sel.t);

        for (String id : selectedIds) {
            MineBook.MillRoute r = cfg.millRoute(id);
            boolean custom = cfg.millRoutes.containsKey(id);
            int qty = stock.getOrDefault(id, 0);
            Card mc = new Card(Prices.nice(id) + " (" + qty + " in warehouse)", custom ? GOLD : GREEN)
                    .line("Ingots: " + MillShip.choiceText(r.choice) + " -> To: " + MillShip.destText(r) + (custom ? " [custom]" : " (default)"), PLAIN);
            mc.t.putString("icon", id);
            args(mc.button("millroute", "Change ingot / place", GOLD)).putString("id", id);
            args(mc.button("milltoggle", "Deselect", PLAIN)).putString("id", id);
            if (custom) args(mc.button("millclear", "Use default", PLAIN)).putString("id", id);
            cards.add(mc.t);
        }

        Card what = new Card("Default ingots: " + MillShip.choiceText(cfg.millChoice), PLAIN)
                .line("Used by selected materials without a custom route.", DIM);
        args(what.button("millingot", "Same metal", cfg.millChoice.isEmpty() ? GREEN : PLAIN)).putString("id", "");
        for (String id : Mill.ingots(p.server, p.getUUID()))
            args(what.button("millingot", Mill.nice(id).replace(" Ingot", ""), id.equals(cfg.millChoice) ? GREEN : PLAIN)).putString("id", id);
        cards.add(what.t);

        Card to = new Card("Default destination: " + MillShip.destText(cfg), PLAIN);
        to.button("millto", "To me", cfg.millToMe ? GREEN : PLAIN);
        Seen seen = seen(p, plot, site);
        for (Ship.Target t : seen.list.subList(0, Math.min(24, seen.list.size()))) {
            CompoundTag b = to.button("millto", t.name(), !cfg.millToMe && cfg.millPos == t.pos() ? GREEN : PLAIN);
            args(b).putLong("pos", t.pos());
        }
        cards.add(to.t);

        boolean autoOn = cfg.anyAutoMill(millables);
        Card go = new Card("Send", autoOn ? GREEN : PLAIN);
        Map<String, Integer> usual = MillShip.accepted(cfg.last);
        if (autoOn) usual.keySet().removeIf(id -> !cfg.goesToMill(id));
        String load;
        boolean loadErr = false;
        if (usual.isEmpty()) {
            load = "Fee and delivery show once a load with ore has come up.";
        } else {
            Map<MillShip.RouteKey, Map<String, Integer>> ug = new LinkedHashMap<>();
            Map<MillShip.RouteKey, MineBook.MillRoute> ur = new LinkedHashMap<>();
            usual.forEach((k, v) -> {
                MineBook.MillRoute r = cfg.millRoute(k);
                MillShip.RouteKey rk = MillShip.RouteKey.of(r);
                ug.computeIfAbsent(rk, x -> new LinkedHashMap<>()).put(k, v);
                ur.putIfAbsent(rk, r);
            });
            if (ug.size() == 1) {
                MineBook.MillRoute r = ur.values().iterator().next();
                Mill.Quote one = Mill.quote(p.server, plot.account, p.getUUID(), stacksOf(usual), r.choice, MillShip.dest(ow, r),
                        new BlockPos(site.x, site.y, site.z), false);
                loadErr = one.why != null;
                load = one.why != null ? "A load like the last one: " + one.why
                        : "A load like the last one: " + MillShip.backText(one) + " back in " + MillShip.time(one) + ". " + MillShip.costText(one) + ".";
            } else {
                long totFee = 0, totDel = 0;
                int okGroups = 0;
                for (var e : ug.entrySet()) {
                    MineBook.MillRoute r = ur.get(e.getKey());
                    Mill.Quote one = Mill.quote(p.server, plot.account, p.getUUID(), stacksOf(e.getValue()), r.choice, MillShip.dest(ow, r),
                            new BlockPos(site.x, site.y, site.z), false);
                    if (one.why == null) { totFee += one.fee; totDel += one.delivery; okGroups++; }
                }
                load = okGroups > 0 ? "A load like the last one (" + okGroups + " routes): Fee " + Money.fmt(totFee) + " + delivery " + Money.fmt(totDel) + "."
                        : "A load like the last one has too little ore per route for an ingot.";
            }
        }
        go.line(load, loadErr ? RED : PLAIN);
        CompoundTag auto = go.button("millauto", cfg.mode == MineBook.MILL ? "Each load: on" : "Send each load", cfg.mode == MineBook.MILL ? GREEN : GOLD);
        if (cfg.mode != MineBook.MILL)
            auto.putString("ask", "Send each new load to the mill, ingots to " + MillShip.destText(cfg) + "?\n" + load);

        Map<String, Integer> selected = MillShip.selectedStock(env, cfg, plot.account, site, millables);
        if (selected.isEmpty()) go.line(autoOn ? "No selected ore for the mill in the warehouse." : "No ore for the mill in the warehouse.", DIM);
        else {
            MillShip.Plan plan = MillShip.plan(env, ow, cfg, plot.account, p.getUUID(), site, selected);
            if (plan.sendable.isEmpty()) go.line("Cannot send now: " + (plan.groups.isEmpty() ? "No ore for the mill." : plan.groups.get(0).problem), RED);
            else {
                CompoundTag now = go.button("millnow", plan.sendable.size() > 1 ? "Send now (" + plan.sendable.size() + " orders)" : "Send now", GREEN);
                args(now).putLong("stamp", plan.stamp());
                now.putString("ask", "Send now?\n" + plan.ask(env));
                if (plan.sendable.size() == 1) {
                    MillShip.Group g = plan.sendable.get(0);
                    go.line((g.fits == g.want ? "Whole warehouse now: " : "What the container takes now: ") + MillShip.backText(g.quote) + " back in " + MillShip.time(g.quote) + ". " + MillShip.costText(g.quote) + ".", PLAIN);
                } else {
                    for (MillShip.Group g : plan.sendable)
                        go.line(Mill.text(g.quote.take) + " -> " + MillShip.backText(g.quote) + " to " + MillShip.destText(g.route) + " (" + MillShip.costText(g.quote) + ")", PLAIN);
                    for (MillShip.Group g : plan.groups) if (!g.sendable())
                        go.line("Skipped (" + Mill.text(g.want) + "): " + g.problem, RED);
                    go.line("Total: Fee " + Money.fmt(plan.totalFee) + " + delivery " + Money.fmt(plan.totalDelivery) + ".", GOLD);
                }
            }
        }
        cards.add(go.t);
        var orders = Mill.status(p.server, plot.account);
        if (!orders.isEmpty()) {
            Card o = new Card("At the mill", PLAIN);
            for (var s : orders.subList(0, Math.min(8, orders.size())))
                o.line(s.text() + ": " + s.state() + (s.secondsLeft() > 0 ? ", " + minutes(s.secondsLeft() * 20L) : ""), DIM);
            cards.add(o.t);
        }
    }

    /** Per-material Mill Route editor ("millroute:<itemId>"). */
    private static void millRoute(ServerPlayer p, Env env, OreData.Plot plot, MineSites.Site site, MineBook.Cfg cfg, String itemId, ListTag cards) {
        var ow = p.server.overworld();
        MineBook.MillRoute r = cfg.millRoute(itemId);
        boolean custom = cfg.millRoutes.containsKey(itemId);
        boolean goes = cfg.goesToMill(itemId);

        Card head = new Card("Mill route: " + Prices.nice(itemId), GOLD);
        head.t.putString("icon", itemId);
        head.line(goes ? ("Milling ON: " + MillShip.choiceText(r.choice) + " -> " + MillShip.destText(r) + (custom ? " [custom]" : " (plot default)"))
                : ("Current mode: " + modeName(cfg.mode(itemId)) + ". Picking an ingot or destination switches milling on."), goes ? GREEN : DIM);
        head.button("back", "Back to mill", PLAIN);
        CompoundTag bKeep = head.button("itemmode", "Keep", cfg.mode(itemId) == MineBook.KEEP ? GREEN : PLAIN);
        args(bKeep).putString("id", itemId); args(bKeep).putInt("m", MineBook.KEEP);
        CompoundTag bSell = head.button("itemmode", "Sell", cfg.mode(itemId) == MineBook.SELL ? GREEN : PLAIN);
        args(bSell).putString("id", itemId); args(bSell).putInt("m", MineBook.SELL);
        args(head.button("pick", "Deliver raw...", cfg.mode(itemId) == MineBook.DELIVER ? GREEN : PLAIN)).putString("id", itemId);
        if (custom) args(head.button("millclear", "Use plot default", PLAIN)).putString("id", itemId);
        cards.add(head.t);

        Card ing = new Card("1. Ingots for " + Prices.nice(itemId) + ": " + MillShip.choiceText(r.choice), PLAIN);
        CompoundTag sameBtn = ing.button("millingot", "Same metal", r.choice.isEmpty() ? GREEN : PLAIN);
        args(sameBtn).putString("item", itemId); args(sameBtn).putString("id", "");
        for (String id : Mill.ingots(p.server, p.getUUID())) {
            CompoundTag b = ing.button("millingot", Mill.nice(id).replace(" Ingot", ""), id.equals(r.choice) ? GREEN : PLAIN);
            args(b).putString("item", itemId);
            args(b).putString("id", id);
        }
        cards.add(ing.t);

        Card dest = new Card("2. Destination for " + Prices.nice(itemId) + ": " + MillShip.destText(r), PLAIN);
        CompoundTag meBtn = dest.button("millto", "To me", r.toMe ? GREEN : PLAIN);
        args(meBtn).putString("item", itemId);
        Seen seen = seen(p, plot, site);
        for (Ship.Target t : seen.list.subList(0, Math.min(24, seen.list.size()))) {
            CompoundTag b = dest.button("millto", t.name(), !r.toMe && r.pos == t.pos() ? GREEN : PLAIN);
            args(b).putString("item", itemId);
            args(b).putLong("pos", t.pos());
        }
        cards.add(dest.t);

        int qty = Ship.stock(env, plot.account, site).getOrDefault(itemId, 0);
        Card nowCard = new Card("3. Send " + Prices.nice(itemId) + " now", PLAIN);
        if (qty <= 0) {
            nowCard.line("None in warehouse right now. This route applies to future loads.", DIM);
        } else {
            MillShip.Plan single = MillShip.plan(env, ow, cfg, plot.account, p.getUUID(), site, Map.of(itemId, qty));
            if (single.sendable.isEmpty()) {
                nowCard.line(single.groups.isEmpty() ? "The mill does not take this." : single.groups.get(0).problem, RED);
            } else {
                MillShip.Group g = single.sendable.get(0);
                nowCard.line(qty + " in warehouse -> " + MillShip.backText(g.quote) + " to " + MillShip.destText(r) + " in " + MillShip.time(g.quote) + ". " + MillShip.costText(g.quote) + ".", PLAIN);
                CompoundTag b = nowCard.button("millnow", "Send " + Prices.nice(itemId) + " now", GREEN);
                args(b).putString("item", itemId);
                args(b).putLong("stamp", single.stamp());
                b.putString("ask", "Send now?\n" + single.ask(env));
            }
        }
        cards.add(nowCard.t);
    }

    private static List<ItemStack> stacksOf(Map<String, Integer> m) {
        List<ItemStack> l = new ArrayList<>();
        m.forEach((k, v) -> l.add(new ItemStack(Prices.item(k), v)));
        return l;
    }

    /** A warning when the carrier costs more than what it carries (judged by the last load, else by the stock); else "". */
    private static String dearer(Env env, OreData.Plot plot, MineSites.Site site, MineBook.Cfg cfg, long fee) {
        Map<String, Integer> m = cfg.last.isEmpty() ? Ship.stock(env, plot.account, site) : cfg.last;
        if (m.isEmpty()) return "";
        long worth = Ship.worth(env, m);
        return fee > worth ? "That is more than " + (cfg.last.isEmpty() ? "the stock" : "a load") + " sells for (about " + Money.fmt(worth) + ")." : "";
    }

    /** About how many stacks one day's load is. */
    private static int usualStacks(OreData.Plot plot, MineSites.Site site, MineBook.Cfg cfg) {
        if (!cfg.last.isEmpty()) return Ship.stacks(cfg.last);
        long n = perDay(plot, site);
        return (int) Math.max(1, (n + 63) / 64 + Math.min(n, 4));
    }

    private static long perDay(OreData.Plot plot, MineSites.Site site) {
        return Math.round((plot.miners.size() * MineBridge.perMiner(site) + plot.robots * MineBridge.perRobot(site)) * MineBridge.toolMult(plot));
    }

    private static void page(ServerPlayer p, Claim c, Env env, OreData.Plot plot, MineSites.Site site, MineBook.Cfg cfg, ListTag cards) {
        cards.add(status(p, env, plot, site, cfg).t);
        long wage = ShopServer.wage("miner");

        Card m = new Card("Miners: " + plot.miners.size() + " of " + OreWork.MAX_MINERS, PLAIN)
                .line("Wages " + Money.fmt(wage * plot.miners.size()) + " per game day (" + Money.fmt(wage) + " each).", DIM);
        if (!plot.miners.isEmpty()) m.button("dismiss", "- Miner", PLAIN);
        if (plot.miners.size() < OreWork.MAX_MINERS) {
            m.button("hire", "+ Miner", GREEN);
            m.button("fillminers", "Fill all", GREEN);
        }
        cards.add(m.t);

        int have = MineOps.robotsCarried(p), free = OreWork.MAX_ROBOTS - plot.robots;
        long price = MineOps.robotPrice(p);
        Card r = new Card("Mining robots: " + plot.robots + " of " + OreWork.MAX_ROBOTS, PLAIN)
                .line("No wages. You carry " + have + "; a new one costs " + Money.fmt(price) + ".", DIM);
        if (plot.robots > 0) r.button("unrobot", "- Robot", PLAIN);
        if (free > 0) {
            CompoundTag one = r.button("robot", have > 0 ? "+ Robot" : "Buy a robot", GREEN);
            if (have == 0) {
                args(one).putLong("price", price);
                one.putString("ask", "Buy one mining robot for " + Money.fmt(price) + " and set it to work?");
            }
            CompoundTag all = r.button("fillrobots", "Fill all", GREEN);
            int buy = free - Math.min(free, have);
            if (buy > 0) {
                args(all).putLong("price", price * buy);
                all.putString("ask", "Set " + free + " more robots to work: " + Math.min(free, have) + " of yours and " + buy + " bought for " + Money.fmt(price * buy) + "?");
            }
        }
        cards.add(r.t);

        double mult = MineBridge.toolMult(plot);
        Card o = new Card("Output: about " + perDay(plot, site) + " items per game day", PLAIN);
        if (!plot.miners.isEmpty() || plot.robots > 0) o.line("Next load in " + minutes(OreWork.DAY - plot.progress) + " of your online time.", PLAIN);
        o.line(cfg.last.isEmpty() ? "No load has come up yet." : "Last load (" + minutes(env.now() - cfg.lastAt) + " ago): " + items(cfg.last, 4), DIM);
        if (!cfg.note.isEmpty()) o.line(cfg.note, cfg.note.contains("wait") || cfg.note.contains("not paid") ? RED : GREEN);
        cards.add(o.t);

        StringBuilder tools = new StringBuilder();
        for (int i = 0; i < 9; i++) {
            ItemStack s = plot.rack.get(i);
            if (s.isEmpty()) continue;
            if (tools.length() > 0) tools.append(", ");
            tools.append(s.getHoverName().getString());
            if (s.isDamageableItem()) tools.append(" (").append(100 * (s.getMaxDamage() - s.getDamageValue()) / Math.max(1, s.getMaxDamage())).append("% left)");
        }
        int lasts = Supply.lasts(plot), packs = Supply.packs(plot);
        Card s = new Card("Supplies", cfg.supply ? GREEN : PLAIN)
                .line("Battery packs: " + packs + " in the desk" + (lasts < 0 ? "." : ", lasts " + lasts + (lasts == 1 ? " game day." : " game days.")), lasts == 0 ? RED : PLAIN)
                .line("Tools: " + (tools.length() == 0 ? "none" : tools) + ". Bonus x" + String.format("%.1f", mult) + ".", PLAIN)
                .line("A jackhammer makes the crew dig 2.5 times as much.", mult < 2 && !plot.miners.isEmpty() ? GOLD : DIM)
                .line("Keep it supplied buys at shop price, at most " + Money.fmt(cfg.limit) + " a game day"
                        + (cfg.spent > 0 && cfg.day == env.now() / OreWork.DAY ? " (" + Money.fmt(cfg.spent) + " spent today)" : "") + ".", DIM);
        s.button("supply", "Keep it supplied: " + (cfg.supply ? "On" : "Off"), cfg.supply ? GREEN : PLAIN);
        args(s.button("limit", "Limit -", PLAIN)).putInt("d", -1);
        args(s.button("limit", "Limit +", PLAIN)).putInt("d", 1);
        s.button("tools", "Buy tools too: " + (cfg.tools ? "On" : "Off"), cfg.tools ? GREEN : PLAIN);
        s.button("battery", "Buy 1 pack: " + Money.fmt(Supply.price(p.server, p.getUUID(), Supply.battery())), PLAIN);
        s.button("rack", "Open tool rack", PLAIN);
        cards.add(s.t);

        List<String> knownAll = knownItems(env, cfg, plot.account, site, false);
        List<String> knownMill = knownItems(env, cfg, plot.account, site, true);
        Card ore = new Card("What happens with the ore", GOLD);
        if (cfg.mode == MineBook.DELIVER) {
            ore.line("Each load goes to " + cfg.targetName + ".", PLAIN)
                    .line("Carrier fee about " + Money.fmt(Ship.fee(usualStacks(plot, site, cfg), Ship.away(site, cfg.target))) + " per load.", DIM);
            String dear = dearer(env, plot, site, cfg, Ship.fee(usualStacks(plot, site, cfg), Ship.away(site, cfg.target)));
            if (!dear.isEmpty()) ore.line(dear, RED);
        } else if (cfg.mode == MineBook.MILL) {
            ore.line("Ore goes to the mill (" + MillShip.choiceText(cfg.millChoice) + "); ingots to " + MillShip.destText(cfg) + ". Stone, coal and gems stay here.", PLAIN);
        } else ore.line(cfg.mode == MineBook.SELL ? "Each load is sold as it comes up, to the best buyer (less when the market is flooded)."
                : "Each load stays in your warehouse section here.", PLAIN);
        int customMill = 0, customDeliv = 0, customOther = 0;
        for (String id : knownAll) {
            boolean hasOverride = cfg.items.containsKey(id) || cfg.millRoutes.containsKey(id) || cfg.deliverRoutes.containsKey(id);
            if (!hasOverride) continue;
            int em = cfg.mode(id);
            if (em == MineBook.MILL && MillShip.millable(id)) customMill++;
            else if (em == MineBook.DELIVER && cfg.deliverRoute(id) != null) customDeliv++;
            else customOther++;
        }
        if (customMill + customDeliv + customOther > 0) {
            List<String> parts = new ArrayList<>();
            if (customMill > 0) parts.add(customMill + " to mill");
            if (customDeliv > 0) parts.add(customDeliv + " to facility");
            if (customOther > 0) parts.add(customOther + " other");
            ore.line("Custom material routes: " + String.join(", ", parts) + ".", GOLD);
        }
        args(ore.button("mode", "Keep", cfg.mode == MineBook.KEEP ? GREEN : PLAIN)).putInt("m", MineBook.KEEP);
        args(ore.button("mode", "Sell each load", cfg.mode == MineBook.SELL ? GREEN : PLAIN)).putInt("m", MineBook.SELL);
        ore.button("pick", cfg.mode == MineBook.DELIVER ? "Change facility" : "Deliver to...", cfg.mode == MineBook.DELIVER ? GREEN : PLAIN);
        if (Mill.on()) ore.button("mill", "Send to the mill", cfg.anyAutoMill(knownMill) ? GREEN : PLAIN);
        if (!cfg.owed.isEmpty()) ore.line("Waiting for the facility: " + items(cfg.owed, 3), GOLD);
        if (!cfg.toMill.isEmpty()) ore.line("Waiting for the mill: " + items(cfg.toMill, 3), GOLD);
        cards.add(ore.t);

        String key = OreApi.key(site.id);
        Map<String, Integer> stock = Ship.stock(env, plot.account, site), loose = MineOps.loose(env, cfg, plot.account, site);
        int used = env.data.used(plot.account, key), cap = OreApi.capacity(key);
        long value = MineOps.quote(env, plot.account, site, stock), sale = MineOps.quote(env, plot.account, site, loose);
        Card w = new Card("Warehouse: " + used + " of " + cap + " stacks", used >= cap ? RED : PLAIN)
                .line(stock.isEmpty() ? "No ore or rock in store." : "Sells for about " + Money.fmt(value) + " now.", DIM);
        w.t.putFloat("bar", Math.min(1f, used / (float) Math.max(1, cap)));
        if (!loose.isEmpty()) {
            w.button("sellnow", "Sell now", GREEN).putString("ask", "Sell " + items(loose, 3) + " for about " + Money.fmt(sale) + "?");
            if (cfg.hasTarget || !cfg.deliverRoutes.isEmpty()) {
                Map<Long, Map<String, Integer>> byPos = new LinkedHashMap<>();
                Map<Long, String> names = new LinkedHashMap<>();
                for (var e : loose.entrySet()) {
                    MineBook.DeliverRoute dr = cfg.deliverRoute(e.getKey());
                    if (dr == null) continue;
                    byPos.computeIfAbsent(dr.pos, x -> new LinkedHashMap<>()).put(e.getKey(), e.getValue());
                    names.putIfAbsent(dr.pos, dr.name);
                }
                if (!byPos.isEmpty()) {
                    int totStacks = 0;
                    long totFee = 0;
                    for (var e : byPos.entrySet()) {
                        int st = Ship.stacks(e.getValue());
                        totStacks += st;
                        totFee += Ship.fee(st, Ship.away(site, e.getKey()));
                    }
                    String where = byPos.size() == 1 ? names.values().iterator().next() : byPos.size() + " containers";
                    w.button("delivernow", "Deliver now", GOLD).putString("ask", "Take " + totStacks + " stacks to " + where + " for " + Money.fmt(totFee) + " (less if not all fits)?");
                }
            }
        }
        w.button("store", "Open warehouse", PLAIN);
        cards.add(w.t);
        for (String id : knownAll) {
            int qty = stock.getOrDefault(id, 0);
            int eff = cfg.mode(id);
            boolean millable = MillShip.millable(id);
            boolean custom = cfg.items.containsKey(id) || cfg.millRoutes.containsKey(id) || cfg.deliverRoutes.containsKey(id);
            Card i = new Card(qty + " x " + Prices.nice(id), custom ? GOLD : PLAIN);
            i.t.putString("icon", id);
            i.line(qty > 0 ? "Sells for " + Money.fmt(MineOps.quote(env, plot.account, site, Map.of(id, qty))) : "None in warehouse right now.", DIM);
            if (eff == MineBook.MILL && !millable) {
                i.line("The mill does not take this: it stays here.", DIM);
            } else if (eff == MineBook.MILL) {
                MineBook.MillRoute mr = cfg.millRoute(id);
                i.line("Mill -> " + MillShip.choiceText(mr.choice) + " -> " + MillShip.destText(mr) + (cfg.millRoutes.containsKey(id) || cfg.items.containsKey(id) ? " [custom]" : " (default)"), PLAIN);
            } else if (eff == MineBook.DELIVER) {
                MineBook.DeliverRoute dr = cfg.deliverRoute(id);
                if (dr != null) i.line("Deliver raw -> " + dr.name + (cfg.deliverRoutes.containsKey(id) || cfg.items.containsKey(id) ? " [custom]" : " (default)"), PLAIN);
                else i.line("Deliver raw (pick a container).", RED);
            } else {
                i.line((eff == MineBook.SELL ? "Sell each load" : "Keep in warehouse") + (custom ? " [custom]" : " (plot default)"), PLAIN);
            }
            CompoundTag bKeep = i.button("itemmode", "Keep", eff == MineBook.KEEP ? GREEN : PLAIN);
            args(bKeep).putString("id", id); args(bKeep).putInt("m", MineBook.KEEP);
            CompoundTag bSell = i.button("itemmode", "Sell", eff == MineBook.SELL ? GREEN : PLAIN);
            args(bSell).putString("id", id); args(bSell).putInt("m", MineBook.SELL);
            args(i.button("pick", "Deliver...", eff == MineBook.DELIVER ? GREEN : PLAIN)).putString("id", id);
            if (Mill.on() && millable) args(i.button("millroute", "Mill route...", eff == MineBook.MILL ? GREEN : PLAIN)).putString("id", id);
            if (custom) args(i.button("itemclear", "Reset", PLAIN)).putString("id", id);
            cards.add(i.t);
        }
        if (plot.rented) {
            Card rent = new Card("Rented plot", PLAIN).line(Money.fmt(OreApi.rentPerDay(site)) + " per game day while you or your company are online.", DIM);
            rent.button("stoprent", "Stop renting", RED).putString("ask", "Stop renting? Miners leave; robots and tools come to you; the ore stays yours.");
            cards.add(rent.t);
        }
    }
}
