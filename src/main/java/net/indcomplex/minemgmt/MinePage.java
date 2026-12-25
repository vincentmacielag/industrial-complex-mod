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
import java.util.ArrayList;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.mining.MineBridge;
import net.indcomplex.mining.MineSites;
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
        if (view.equals("pick")) pick(p, plot, site, cfg, cards);
        else if (view.equals("mill")) mill(p, env, plot, site, cfg, cards);
        else page(p, c, env, plot, site, cfg, cards);
        if (!runs) for (int i = 0; i < cards.size(); i++) {   // a member who may not spend sees the page without the buttons
            ListTag b = cards.getCompound(i).getList("buttons", 10);
            b.removeIf(t -> !((CompoundTag) t).getString("id").equals("back"));
        }
        return out;
    }

    private static void pick(ServerPlayer p, OreData.Plot plot, MineSites.Site site, MineBook.Cfg cfg, ListTag cards) {
        Card head = new Card("Deliver to a facility you own", GOLD)
                .line("Chests, barrels, part bins and loading bays on your land. A carrier takes each load there for a fee.", DIM);
        head.button("back", "Back to the mine", PLAIN);
        cards.add(head.t);
        Seen seen = seen(p, plot, site);
        int usual = usualStacks(plot, site, cfg);
        Env env = new Env(p.server, CargoData.get(p.server));
        for (Ship.Target t : seen.list) {
            long fee = Ship.fee(usual, Ship.away(site, t.pos()));
            Card k = new Card(t.name(), cfg.hasTarget && cfg.target == t.pos() ? GREEN : PLAIN)
                    .line(t.away() + " blocks away, about " + Money.fmt(fee) + " per load of " + usual + " stacks", DIM);
            CompoundTag b = k.button("target", "Deliver here", GREEN);
            args(b).putLong("pos", t.pos());
            args(b).putString("name", t.name());
            b.putString("ask", "Deliver each load to " + t.name() + "? About " + Money.fmt(fee) + " per load, paid from the plot owner's account.");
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

    /** The containers on the account's land, looked up at most every five seconds. */
    private static Seen seen(ServerPlayer p, OreData.Plot plot, MineSites.Site site) {
        long now = p.server.getTickCount();
        String cacheKey = plot.account + "|" + site.id;
        Seen seen = TARGETS.get(cacheKey);
        if (seen == null || now - seen.tick > 100) {
            int[] w = OreApi.warehouse(site);
            var ow = p.server.overworld();
            seen = new Seen(now, Ship.targets(ow, plot.account, Ship.claims(ow), w[0], w[1]));
            TARGETS.put(cacheKey, seen);
        }
        return seen;
    }

    /** The "Send to the mill" page: which ingots, where to, then each load or the whole warehouse now. */
    private static void mill(ServerPlayer p, Env env, OreData.Plot plot, MineSites.Site site, MineBook.Cfg cfg, ListTag cards) {
        var ow = p.server.overworld();
        Map<String, Integer> all = MillShip.accepted(MineOps.loose(env, cfg, plot.account, site));
        Card head = new Card("Send to the mill", GOLD)
                .line("The mill turns ore and raw metal into ingots for 3% of their value plus delivery ($15 and $1 a stack per km). Stone, coal and gems stay here.", DIM);
        head.button("back", "Back to the mine", PLAIN);
        cards.add(head.t);

        Card what = new Card("1. Which ingots: " + (cfg.millChoice.isEmpty() ? "same metal" : Mill.nice(cfg.millChoice)), PLAIN);
        args(what.button("millingot", "Same metal", cfg.millChoice.isEmpty() ? GREEN : PLAIN)).putString("id", "");
        for (String id : Mill.ingots(p.server, p.getUUID()))
            args(what.button("millingot", Mill.nice(id).replace(" Ingot", ""), id.equals(cfg.millChoice) ? GREEN : PLAIN)).putString("id", id);
        cards.add(what.t);

        Card to = new Card("2. Ingots go to: " + MillShip.destText(cfg), PLAIN);
        to.button("millto", "To me", cfg.millToMe ? GREEN : PLAIN);
        Seen seen = seen(p, plot, site);
        for (Ship.Target t : seen.list.subList(0, Math.min(8, seen.list.size()))) {
            CompoundTag b = to.button("millto", t.name(), !cfg.millToMe && cfg.millPos == t.pos() ? GREEN : PLAIN);
            args(b).putLong("pos", t.pos());
        }
        cards.add(to.t);

        Card go = new Card("3. Send", cfg.mode == MineBook.MILL ? GREEN : PLAIN);
        Map<String, Integer> usual = MillShip.accepted(cfg.last);
        usual.replaceAll((k, v) -> Math.min(v, all.getOrDefault(k, v)));
        Mill.Quote one = usual.isEmpty() ? null : Mill.quote(p.server, plot.account, p.getUUID(), stacksOf(usual), cfg.millChoice, MillShip.dest(ow, cfg),
                new BlockPos(site.x, site.y, site.z), false);
        String load = one == null ? "Fee and delivery show once a load with ore has come up." : one.why != null ? "A load like the last one: " + one.why
                : "A load like the last one: " + MillShip.backText(one) + " back in " + MillShip.time(one) + ". " + MillShip.costText(one) + ".";
        go.line(load, one != null && one.why != null ? RED : PLAIN);
        CompoundTag auto = go.button("millauto", cfg.mode == MineBook.MILL ? "Each load: on" : "Send each load", cfg.mode == MineBook.MILL ? GREEN : GOLD);
        if (cfg.mode != MineBook.MILL)
            auto.putString("ask", "Send each new load to the mill, ingots to " + MillShip.destText(cfg) + "?\n" + load);
        Map<String, Integer> fits = MillShip.fit(env, ow, cfg, plot.account, p.getUUID(), site, all);
        if (all.isEmpty()) go.line("No ore for the mill in the warehouse.", DIM);
        else {
            Mill.Quote q = MillShip.quote(env, ow, cfg, plot.account, p.getUUID(), site, fits);
            if (q.why != null) go.line("Whole warehouse: " + q.why, RED);
            else {
                CompoundTag now = go.button("millnow", "Send now", GREEN);
                args(now).putLong("stamp", q.stamp());
                now.putString("ask", "Send now?\n" + MillShip.ask(env, cfg, q));
                go.line((fits == all ? "Whole warehouse now: " : "What the container takes now: ") + MillShip.backText(q) + " back in " + MillShip.time(q) + ". " + MillShip.costText(q) + ".", PLAIN);
            }
        }
        cards.add(go.t);
        var orders = Mill.status(p.server, plot.account);
        if (!orders.isEmpty()) {
            Card o = new Card("At the mill", PLAIN);
            for (var s : orders.subList(0, Math.min(5, orders.size())))
                o.line(s.text() + ": " + s.state() + (s.secondsLeft() > 0 ? ", " + minutes(s.secondsLeft() * 20L) : ""), DIM);
            cards.add(o.t);
        }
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

        Card ore = new Card("What happens with the ore", GOLD);
        if (cfg.mode == MineBook.DELIVER) {
            ore.line("Each load goes to " + cfg.targetName + ".", PLAIN)
                    .line("Carrier fee about " + Money.fmt(Ship.fee(usualStacks(plot, site, cfg), Ship.away(site, cfg.target))) + " per load.", DIM);
            String dear = dearer(env, plot, site, cfg, Ship.fee(usualStacks(plot, site, cfg), Ship.away(site, cfg.target)));
            if (!dear.isEmpty()) ore.line(dear, RED);
        } else if (cfg.mode == MineBook.MILL) {
            ore.line("Ore goes to the mill (" + (cfg.millChoice.isEmpty() ? "same metal" : Mill.nice(cfg.millChoice)) + "); ingots to " + MillShip.destText(cfg) + ". Stone, coal and gems stay here.", PLAIN);
        } else ore.line(cfg.mode == MineBook.SELL ? "Each load is sold as it comes up, to the best buyer (less when the market is flooded)."
                : "Each load stays in your warehouse section here.", PLAIN);
        args(ore.button("mode", "Keep", cfg.mode == MineBook.KEEP ? GREEN : PLAIN)).putInt("m", MineBook.KEEP);
        args(ore.button("mode", "Sell each load", cfg.mode == MineBook.SELL ? GREEN : PLAIN)).putInt("m", MineBook.SELL);
        ore.button("pick", cfg.mode == MineBook.DELIVER ? "Change facility" : "Deliver to...", cfg.mode == MineBook.DELIVER ? GREEN : PLAIN);
        if (Mill.on()) ore.button("mill", "Send to the mill", cfg.mode == MineBook.MILL ? GREEN : PLAIN);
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
            if (cfg.hasTarget) {
                long fee = Ship.fee(Ship.stacks(loose), Ship.away(site, cfg.target));
                w.button("delivernow", "Deliver now", GOLD).putString("ask", "Take " + Ship.stacks(loose) + " stacks to " + cfg.targetName + " for " + Money.fmt(fee) + " (less if not all fits)?");
            }
        }
        w.button("store", "Open warehouse", PLAIN);
        cards.add(w.t);
        for (var e : stock.entrySet()) {
            Card i = new Card(e.getValue() + " x " + Prices.nice(e.getKey()), PLAIN)
                    .line("Sells for " + Money.fmt(MineOps.quote(env, plot.account, site, Map.of(e.getKey(), e.getValue()))), DIM);
            i.t.putString("icon", e.getKey());
            int own = cfg.items.getOrDefault(e.getKey(), -1);
            String[] names = {"Keep", "Sell", "Deliver", "Mill"};
            if (cfg.mode == MineBook.MILL && own < 0 && !MillShip.millable(e.getKey())) i.line("The mill does not take this: it stays here.", DIM);
            args(i.button("item", own < 0 ? "Same as plot" : "Always " + names[own].toLowerCase(java.util.Locale.ROOT), own < 0 ? PLAIN : GOLD)).putString("id", e.getKey());
            cards.add(i.t);
        }
        if (plot.rented) {
            Card rent = new Card("Rented plot", PLAIN).line(Money.fmt(OreApi.rentPerDay(site)) + " per game day while you or your company are online.", DIM);
            rent.button("stoprent", "Stop renting", RED).putString("ask", "Stop renting? Miners leave; robots and tools come to you; the ore stays yours.");
            cards.add(rent.t);
        }
    }
}
