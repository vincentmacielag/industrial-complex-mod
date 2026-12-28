/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.minemgmt;

import net.indcomplex.cargo.Env;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.mill.Mill;
import net.indcomplex.mill.MillData;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

final class MillShip {
    private MillShip() {}

    static boolean millable(String id) { return Mill.spec(new ItemStack(Prices.item(id))) != null; }

    /** The mill takes it: of 'all', only what it accepts. */
    static Map<String, Integer> accepted(Map<String, Integer> all) {
        Map<String, Integer> m = new LinkedHashMap<>(all);
        m.keySet().removeIf(id -> !millable(id));
        return m;
    }

    /** Warehouse ore selected for milling: only items marked for the mill when auto-mill is active, else all loose millable ore. */
    static Map<String, Integer> selectedStock(Env env, MineBook.Cfg c, String account, MineSites.Site site, Collection<String> knownMillable) {
        if (c.anyAutoMill(knownMillable)) {
            Map<String, Integer> m = accepted(Ship.stock(env, account, site));
            m.keySet().removeIf(id -> !c.goesToMill(id));
            return m;
        }
        return accepted(MineOps.loose(env, c, account, site));
    }

    /** Copies of up to want.get(id) of the warehouse's ore: the warehouse itself is not touched. */
    private static List<ItemStack> offer(Env env, String account, MineSites.Site site, Map<String, Integer> want) {
        Map<String, Integer> need = new LinkedHashMap<>(want);
        List<ItemStack> l = new ArrayList<>();
        for (ItemStack s : env.data.store(account, OreApi.key(site.id))) {
            if (!Ship.goods(s) || Mill.spec(s) == null) continue;
            String id = Prices.idOf(s.getItem());
            int n = Math.min(s.getCount(), need.getOrDefault(id, 0));
            if (n <= 0) continue;
            l.add(s.copyWithCount(n));
            need.merge(id, -n, Integer::sum);
        }
        return l;
    }

    static Mill.Dest dest(ServerLevel ow, MineBook.Cfg c) { return c.millToMe ? Mill.Dest.me() : Mill.Dest.chest(ow, BlockPos.of(c.millPos)); }

    static Mill.Dest dest(ServerLevel ow, MineBook.MillRoute r) { return r.toMe ? Mill.Dest.me() : Mill.Dest.chest(ow, BlockPos.of(r.pos)); }

    private static UUID sender(Env env, MineBook.Cfg c, String account, UUID actor) {
        if (c.millBy != null && env.role(account, c.millBy) >= net.indcomplex.business.BizData.PARTNER) return c.millBy;
        if (actor != null && env.role(account, actor) >= net.indcomplex.business.BizData.PARTNER) return actor;
        UUID who = env.person(account, actor);
        return who != null ? who : actor;
    }

    static Mill.Quote quote(Env env, ServerLevel ow, MineBook.Cfg c, String account, UUID actor, MineSites.Site site, Map<String, Integer> want) {
        return Mill.quote(env.server, account, actor, offer(env, account, site, want), c.millChoice, dest(ow, c), new BlockPos(site.x, site.y, site.z), false);
    }

    static Mill.Quote quoteRoute(Env env, ServerLevel ow, MineBook.MillRoute r, String account, UUID actor, MineSites.Site site, Map<String, Integer> want) {
        return Mill.quote(env.server, account, actor, offer(env, account, site, want), r.choice, dest(ow, r), new BlockPos(site.x, site.y, site.z), false);
    }

    /** Why the chosen container cannot take these ingots (with those already on the way to it and any reserved in this batch), else null. */
    private static String targetProblem(Env env, ServerLevel ow, boolean toMe, long pos, String account, Map<String, Integer> out, Map<String, Integer> extraReserved) {
        if (toMe) return null;
        IItemHandler h = Ship.target(ow, account, Ship.claims(ow), pos);
        if (h == null) return "The chosen container is gone.";
        Map<String, Integer> all = new LinkedHashMap<>(out);
        if (extraReserved != null) extraReserved.forEach((k, v) -> all.merge(k, v, Integer::sum));
        for (MillData.Order o : MillData.get(env.server).orders.values())
            if (o.destKind.equals("chest") && o.destPos == pos) o.out.forEach((k, v) -> all.merge(k, v, Integer::sum));
        List<ItemStack> slots = new ArrayList<>();
        for (int i = 0; i < h.getSlots(); i++) slots.add(h.getStackInSlot(i).copy());
        for (var e : all.entrySet()) {
            ItemStack one = new ItemStack(Prices.item(e.getKey()));
            int left = e.getValue();
            for (int i = 0; i < slots.size() && left > 0; i++) {
                ItemStack s = slots.get(i);
                if (!h.isItemValid(i, one)) continue;
                int max = Math.min(h.getSlotLimit(i), one.getMaxStackSize());
                if (s.isEmpty()) { int n = Math.min(left, max); slots.set(i, one.copyWithCount(n)); left -= n; }
                else if (ItemStack.isSameItemSameComponents(s, one)) { int n = Math.max(0, Math.min(left, max - s.getCount())); s.grow(n); left -= n; }
            }
            if (left > 0) return "The chosen container is full.";
        }
        return null;
    }

    static String backText(Mill.Quote q) { return Mill.text(q.out); }

    static String costText(Mill.Quote q) {
        return "Fee " + Money.fmt(q.fee) + " + delivery " + Money.fmt(q.delivery) + (q.cash != q.fee + q.delivery ? ", " + Money.fmt(q.cash) + " to pay after your mill credit" : "");
    }

    static String time(Mill.Quote q) { return "about " + Math.max(1, Math.round(q.ticks / 1200.0)) + " min"; }

    static String destText(MineBook.Cfg c) { return c.millToMe ? "you" : c.millName; }

    static String destText(MineBook.MillRoute r) { return r.toMe ? "you" : (r.name.isEmpty() ? "your container" : r.name); }

    static String choiceText(String choice) { return choice == null || choice.isEmpty() ? "same metal" : Mill.nice(choice); }

    /** The words of the confirm window. */
    static String ask(Env env, MineBook.Cfg c, Mill.Quote q) {
        return askRoute(env, new MineBook.MillRoute(c.millChoice, c.millToMe, c.millPos, c.millName), q);
    }

    static String askRoute(Env env, MineBook.MillRoute r, Mill.Quote q) {
        long raw = Ship.worth(env, q.take);
        return Mill.text(q.take) + " to the mill.\nBack to " + destText(r) + ": " + backText(q) + ", in " + time(q) + ".\n" + costText(q)
                + ".\n(Sold raw it would pay about " + Money.fmt(raw) + ".)";
    }

    /** Grouping key for batching ores sharing the same ingot choice and destination into one mill order. */
    record RouteKey(String choice, boolean toMe, long pos) {
        RouteKey {
            choice = choice == null ? "" : choice;
            if (toMe) pos = 0L;
        }
        static RouteKey of(MineBook.MillRoute r) { return new RouteKey(r.choice, r.toMe, r.pos); }
    }

    static final class Group {
        final RouteKey key;
        final MineBook.MillRoute route;
        final Map<String, Integer> want;
        final Map<String, Integer> fits;
        final Mill.Quote quote;
        final String problem;

        Group(RouteKey key, MineBook.MillRoute route, Map<String, Integer> want, Map<String, Integer> fits, Mill.Quote quote, String problem) {
            this.key = key;
            this.route = route;
            this.want = want;
            this.fits = fits;
            this.quote = quote;
            this.problem = problem;
        }

        boolean sendable() { return problem == null && quote != null && quote.why == null; }
    }

    static final class Plan {
        final List<Group> groups;
        final List<Group> sendable;
        final long totalFee, totalDelivery, totalCash;
        final int maxTicks;

        Plan(List<Group> groups) {
            this.groups = groups;
            this.sendable = new ArrayList<>();
            long fee = 0, del = 0, cash = 0;
            int ticks = 0;
            for (Group g : groups) {
                if (!g.sendable()) continue;
                sendable.add(g);
                fee += g.quote.fee;
                del += g.quote.delivery;
                cash += g.quote.cash;
                ticks = Math.max(ticks, g.quote.ticks);
            }
            this.totalFee = fee;
            this.totalDelivery = del;
            this.totalCash = cash;
            this.maxTicks = ticks;
        }

        /** Single sendable group returns its Quote.stamp() directly (bit-for-bit); 2+ groups combine stamps. */
        long stamp() {
            if (sendable.isEmpty()) return 0L;
            if (sendable.size() == 1) return sendable.get(0).quote.stamp();
            long h = 17L;
            for (Group g : sendable) {
                h = 31L * h + g.quote.stamp();
                h = 31L * h + Objects.hash(g.key.choice(), g.key.toMe(), g.key.pos());
            }
            return h & 0xFFFFFFFFL;
        }

        String ask(Env env) {
            if (sendable.isEmpty()) return "";
            if (sendable.size() == 1) return askRoute(env, sendable.get(0).route, sendable.get(0).quote);
            StringBuilder sb = new StringBuilder();
            long raw = 0;
            for (Group g : sendable) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(Mill.text(g.quote.take)).append(" -> ").append(backText(g.quote)).append(" to ").append(destText(g.route));
                raw += Ship.worth(env, g.quote.take);
            }
            sb.append("\nTotal: Fee ").append(Money.fmt(totalFee)).append(" + delivery ").append(Money.fmt(totalDelivery))
                    .append(" (").append(sendable.size()).append(" orders).");
            if (sendable.size() < groups.size()) sb.append("\nSkipped items wait in the warehouse.");
            sb.append("\n(Sold raw it would pay about ").append(Money.fmt(raw)).append(".)");
            return sb.toString();
        }
    }

    /** As much of want as the chosen container takes, in ingots; all of want when it all fits or nothing does. */
    static Map<String, Integer> fit(Env env, ServerLevel ow, MineBook.Cfg c, String account, UUID actor, MineSites.Site site, Map<String, Integer> want) {
        return fitRoute(env, ow, new MineBook.MillRoute(c.millChoice, c.millToMe, c.millPos, c.millName), c, account, actor, site, want, null);
    }

    static Map<String, Integer> fitRoute(Env env, ServerLevel ow, MineBook.MillRoute r, MineBook.Cfg c, String account, UUID actor,
                                         MineSites.Site site, Map<String, Integer> want, Map<String, Integer> extraReserved) {
        if (r.toMe || want.isEmpty()) return want;
        UUID by = sender(env, c, account, actor);
        Mill.Quote all = quoteRoute(env, ow, r, account, by, site, want);
        if (all.why != null || targetProblem(env, ow, r.toMe, r.pos, account, all.out, extraReserved) == null) return want;
        Map<String, Integer> best = want;
        for (int lo = 1, hi = 63; lo <= hi; ) {
            int mid = (lo + hi) / 2;
            Map<String, Integer> part = new LinkedHashMap<>();
            for (var e : want.entrySet()) if (e.getValue() * (long) mid >= 64) part.put(e.getKey(), (int) (e.getValue() * (long) mid / 64));
            Mill.Quote q = quoteRoute(env, ow, r, account, by, site, part);
            if (q.why != null) lo = mid + 1;   // too little for an ingot
            else if (targetProblem(env, ow, r.toMe, r.pos, account, q.out, extraReserved) == null) { best = part; lo = mid + 1; }
            else hi = mid - 1;
        }
        return best;
    }

    /** Groups want by each item's effective MillRoute and computes a batched preview plan, tracking container capacity across groups. */
    static Plan plan(Env env, ServerLevel ow, MineBook.Cfg c, String account, UUID actor, MineSites.Site site, Map<String, Integer> want) {
        Map<RouteKey, Map<String, Integer>> grouped = new LinkedHashMap<>();
        Map<RouteKey, MineBook.MillRoute> routes = new LinkedHashMap<>();
        for (var e : want.entrySet()) {
            if (e.getValue() <= 0 || !millable(e.getKey())) continue;
            MineBook.MillRoute r = c.millRoute(e.getKey());
            RouteKey k = RouteKey.of(r);
            grouped.computeIfAbsent(k, x -> new LinkedHashMap<>()).put(e.getKey(), e.getValue());
            routes.putIfAbsent(k, r);
        }
        UUID by = sender(env, c, account, actor);
        Map<Long, Map<String, Integer>> reservedByPos = new HashMap<>();
        List<Group> groups = new ArrayList<>();
        for (var e : grouped.entrySet()) {
            RouteKey key = e.getKey();
            MineBook.MillRoute r = routes.get(key);
            Map<String, Integer> gWant = e.getValue();
            boolean gone = !r.toMe && Ship.target(ow, account, Ship.claims(ow), r.pos) == null;
            Map<String, Integer> extra = r.toMe ? null : reservedByPos.get(r.pos);
            Map<String, Integer> fits = gone ? gWant : fitRoute(env, ow, r, c, account, actor, site, gWant, extra);
            Mill.Quote q = quoteRoute(env, ow, r, account, by, site, fits);
            String prob = gone ? "The chosen container is gone." : q.why != null ? q.why : targetProblem(env, ow, r.toMe, r.pos, account, q.out, extra);
            if (prob == null && !r.toMe) {
                Map<String, Integer> res = reservedByPos.computeIfAbsent(r.pos, p -> new LinkedHashMap<>());
                q.out.forEach((id, n) -> res.merge(id, n, Integer::sum));
            }
            groups.add(new Group(key, r, gWant, fits, q, prob));
        }
        return new Plan(groups);
    }

    record Sent(boolean ok, String say) {}

    /** Sends a single route group; mutates 'want' to leave only what did not go. */
    private static Sent sendOne(Env env, ServerLevel ow, MineBook.Cfg c, MineBook.MillRoute r, String account, UUID actor,
                                MineSites.Site site, Map<String, Integer> want, long stamp) {
        String stays = " The ore waits in the warehouse.";
        UUID by = sender(env, c, account, actor);
        boolean gone = !r.toMe && Ship.target(ow, account, Ship.claims(ow), r.pos) == null;
        Map<String, Integer> now = gone ? want : fitRoute(env, ow, r, c, account, actor, site, want, null);
        Mill.Quote q = quoteRoute(env, ow, r, account, by, site, now);
        String why = gone ? "The chosen container is gone." : q.why != null ? q.why : targetProblem(env, ow, r.toMe, r.pos, account, q.out, null);
        if (why != null) return new Sent(false, "Not sent to the mill: " + why + stays);
        List<ItemStack> offer = offer(env, account, site, now);
        Map<String, Integer> had = new LinkedHashMap<>();
        for (ItemStack s : offer) had.merge(Prices.idOf(s.getItem()), s.getCount(), Integer::sum);
        Mill.Result res = Mill.send(env.server, account, by, offer, r.choice, dest(ow, r), new BlockPos(site.x, site.y, site.z), false, stamp);
        if (!res.ok()) return new Sent(false, "Not sent to the mill: " + res.why() + stays);
        Map<String, Integer> took = new LinkedHashMap<>(had);
        for (ItemStack s : offer) if (!s.isEmpty()) took.merge(Prices.idOf(s.getItem()), -s.getCount(), Integer::sum);
        List<ItemStack> store = env.data.store(account, OreApi.key(site.id));
        Map<String, Integer> off = new LinkedHashMap<>(took);
        for (var it = store.iterator(); it.hasNext(); ) {
            ItemStack s = it.next();
            if (!Ship.goods(s)) continue;
            String id = Prices.idOf(s.getItem());
            int n = Math.min(s.getCount(), off.getOrDefault(id, 0));
            if (n <= 0) continue;
            s.shrink(n);
            off.merge(id, -n, Integer::sum);
            if (s.isEmpty()) it.remove();
        }
        env.data.setDirty();
        boolean partial = now != want;
        took.forEach((k, v) -> want.merge(k, -v, Integer::sum));
        want.values().removeIf(v -> v <= 0);
        return new Sent(true, "Sent to the mill: " + backText(q) + " back to " + destText(r) + " in " + time(q) + " for " + Money.fmt(q.fee + q.delivery) + "."
                + (partial ? " The container takes no more: the rest waits in the warehouse." : ""));
    }

    /**
     * Sends up to want of the warehouse's ore grouped by each item's MillRoute; 'want' is left holding what did not go.
     * Nothing is taken and nothing charged unless the order is booked. stamp -1 = no price check (the automatic loads).
     */
    static Sent send(Env env, ServerLevel ow, MineBook.Cfg c, String account, UUID actor, MineSites.Site site, Map<String, Integer> want, long stamp) {
        String stays = " The ore waits in the warehouse.";
        if (!Mill.on()) return new Sent(false, "The mill is closed on this server." + stays);
        Map<RouteKey, Map<String, Integer>> grouped = new LinkedHashMap<>();
        Map<RouteKey, MineBook.MillRoute> routes = new LinkedHashMap<>();
        for (var e : want.entrySet()) {
            if (e.getValue() <= 0 || !millable(e.getKey())) continue;
            MineBook.MillRoute r = c.millRoute(e.getKey());
            RouteKey k = RouteKey.of(r);
            grouped.computeIfAbsent(k, x -> new LinkedHashMap<>()).put(e.getKey(), e.getValue());
            routes.putIfAbsent(k, r);
        }
        if (grouped.isEmpty()) return new Sent(false, "Not sent to the mill: No ore or raw metal here." + stays);
        if (grouped.size() == 1) {
            RouteKey only = grouped.keySet().iterator().next();
            return sendOne(env, ow, c, routes.get(only), account, actor, site, want, stamp);
        }
        if (stamp >= 0) {
            Plan p = plan(env, ow, c, account, actor, site, want);
            if (p.sendable.isEmpty()) return new Sent(false, "Not sent to the mill: " + p.groups.get(0).problem + stays);
            if (p.stamp() != stamp) return new Sent(false, "Not sent to the mill: Prices changed. Check the new numbers." + stays);
        }
        List<String> okMsgs = new ArrayList<>(), failMsgs = new ArrayList<>();
        Map<String, Integer> remaining = new LinkedHashMap<>(want);
        for (var e : grouped.entrySet()) {
            MineBook.MillRoute r = routes.get(e.getKey());
            Map<String, Integer> gWant = new LinkedHashMap<>(e.getValue());
            Sent s = sendOne(env, ow, c, r, account, actor, site, gWant, -1L);
            for (String k : e.getValue().keySet()) {
                int left = gWant.getOrDefault(k, 0);
                if (left > 0) remaining.put(k, left); else remaining.remove(k);
            }
            if (s.ok()) okMsgs.add(s.say()); else failMsgs.add(s.say());
        }
        want.clear();
        want.putAll(remaining);
        want.values().removeIf(v -> v <= 0);
        if (okMsgs.isEmpty()) return new Sent(false, String.join(" ", failMsgs));
        String joined = String.join(" ", okMsgs);
        if (!failMsgs.isEmpty()) joined += " " + String.join(" ", failMsgs);
        return new Sent(true, joined);
    }
}
