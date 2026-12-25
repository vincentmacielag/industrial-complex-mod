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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    private static UUID sender(Env env, MineBook.Cfg c, String account, UUID actor) {
        return c.millBy != null && Mill.role(env.server, account, c.millBy) >= net.indcomplex.business.BizData.PARTNER ? c.millBy : actor;
    }

    static Mill.Quote quote(Env env, ServerLevel ow, MineBook.Cfg c, String account, UUID actor, MineSites.Site site, Map<String, Integer> want) {
        return Mill.quote(env.server, account, actor, offer(env, account, site, want), c.millChoice, dest(ow, c), new BlockPos(site.x, site.y, site.z), false);
    }

    /** Why the chosen container cannot take these ingots (with those already on the way to it), else null. */
    private static String targetProblem(Env env, ServerLevel ow, MineBook.Cfg c, String account, Map<String, Integer> out) {
        if (c.millToMe) return null;
        IItemHandler h = Ship.target(ow, account, Ship.claims(ow), c.millPos);
        if (h == null) return "The chosen container is gone.";
        Map<String, Integer> all = new LinkedHashMap<>(out);
        for (MillData.Order o : MillData.get(env.server).orders.values())
            if (o.destKind.equals("chest") && o.destPos == c.millPos) o.out.forEach((k, v) -> all.merge(k, v, Integer::sum));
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

    /** The words of the confirm window. */
    static String ask(Env env, MineBook.Cfg c, Mill.Quote q) {
        long raw = Ship.worth(env, q.take);
        return Mill.text(q.take) + " to the mill.\nBack to " + destText(c) + ": " + backText(q) + ", in " + time(q) + ".\n" + costText(q)
                + ".\n(Sold raw it would pay about " + Money.fmt(raw) + ".)";
    }

    /** As much of want as the chosen container takes, in ingots; all of want when it all fits or nothing does. */
    static Map<String, Integer> fit(Env env, ServerLevel ow, MineBook.Cfg c, String account, UUID actor, MineSites.Site site, Map<String, Integer> want) {
        if (c.millToMe || want.isEmpty()) return want;
        UUID by = sender(env, c, account, actor);
        Mill.Quote all = quote(env, ow, c, account, by, site, want);
        if (all.why != null || targetProblem(env, ow, c, account, all.out) == null) return want;
        Map<String, Integer> best = want;
        for (int lo = 1, hi = 63; lo <= hi; ) {
            int mid = (lo + hi) / 2;
            Map<String, Integer> part = new LinkedHashMap<>();
            for (var e : want.entrySet()) if (e.getValue() * (long) mid >= 64) part.put(e.getKey(), (int) (e.getValue() * (long) mid / 64));
            Mill.Quote q = quote(env, ow, c, account, by, site, part);
            if (q.why != null) lo = mid + 1;   // too little for an ingot
            else if (targetProblem(env, ow, c, account, q.out) == null) { best = part; lo = mid + 1; }
            else hi = mid - 1;
        }
        return best;
    }

    record Sent(boolean ok, String say) {}

    /**
     * Sends up to want of the warehouse's ore; 'want' is left holding what did not go. Nothing is taken and nothing charged
     * unless the order is booked. stamp -1 = no price check (the automatic loads).
     */
    static Sent send(Env env, ServerLevel ow, MineBook.Cfg c, String account, UUID actor, MineSites.Site site, Map<String, Integer> want, long stamp) {
        String stays = " The ore waits in the warehouse.";
        if (!Mill.on()) return new Sent(false, "The mill is closed on this server." + stays);
        UUID by = sender(env, c, account, actor);
        boolean gone = !c.millToMe && Ship.target(ow, account, Ship.claims(ow), c.millPos) == null;
        Map<String, Integer> now = gone ? want : fit(env, ow, c, account, actor, site, want);
        Mill.Quote q = quote(env, ow, c, account, by, site, now);
        String why = gone ? "The chosen container is gone." : q.why != null ? q.why : targetProblem(env, ow, c, account, q.out);
        if (why != null) return new Sent(false, "Not sent to the mill: " + why + stays);
        List<ItemStack> offer = offer(env, account, site, now);
        Map<String, Integer> had = new LinkedHashMap<>();
        for (ItemStack s : offer) had.merge(Prices.idOf(s.getItem()), s.getCount(), Integer::sum);
        Mill.Result r = Mill.send(env.server, account, by, offer, c.millChoice, dest(ow, c), new BlockPos(site.x, site.y, site.z), false, stamp);
        if (!r.ok()) return new Sent(false, "Not sent to the mill: " + r.why() + stays);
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
        took.forEach((k, v) -> want.merge(k, -v, Integer::sum));
        want.values().removeIf(v -> v <= 0);
        return new Sent(true, "Sent to the mill: " + backText(q) + " back to " + destText(c) + " in " + time(q) + " for " + Money.fmt(q.fee + q.delivery) + "."
                + (now != want ? " The container takes no more: the rest waits in the warehouse." : ""));
    }
}
