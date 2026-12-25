/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.company;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizData.Biz;
import net.indcomplex.business.BizOps;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.CostFloor;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.OrderPay;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.MakesIndex;
import net.indcomplex.machine.Machines;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public final class CompanyOrders {
    private CompanyOrders() {}

    public static final int PER_DAY = 3, DAYS_OPEN = 3, DONE_PER_PLAYER_PER_DAY = 2;
    public static final long GOODS_VALUE = 6000, BASE_FEE = 250;
    public static final double PAY_FACTOR = 1.5;
    /** Medicines that only count after the quality lab has passed them as grade A or B. */
    private static final Set<String> NEEDS_QC = Set.of("allergy_tablets", "rehydration_salts", "saline_vials", "vaccine_vials", "injector_pens");

    public static final class Offer {
        public int n;            // number of the offer within its day
        public long day, pay;
        public String item = "";
        public int qty;
        public boolean done;
    }

    static boolean eligible(String path, long day) {
        String id = Prices.ind(path);
        Item it = Prices.item(id);
        return it != Items.AIR && Prices.priced(id) && OrderPay.soldBy(id).isEmpty() && CostFloor.of(id, day) == 0 && !MakesIndex.machinesFor(it).isEmpty();
    }

    static List<String> items(String type, long day) {
        List<String> out = new ArrayList<>();
        for (String p : CompanyTypes.byId(type).items()) if (eligible(p, day)) out.add(p);
        return out;
    }

    /** The open offers of a company: each day brings new ones, each stays for a few days. The same seed gives the same offers. */
    static List<Offer> offers(CompanyData cd, long worldSeed, String bizId, long day) {
        List<Offer> l = cd.orders.computeIfAbsent(bizId, k -> new ArrayList<>());
        if (l.removeIf(o -> o.day <= day - DAYS_OPEN || o.day > day)) cd.setDirty();
        String type = cd.type(bizId);
        if (CompanyTypes.byId(type).items().isEmpty()) return l;
        List<String> pool = null;
        for (long d = Math.max(0, day - DAYS_OPEN + 1); d <= day; d++) {
            final long dd = d;
            if (l.stream().anyMatch(o -> o.day == dd)) continue;
            if (pool == null) pool = items(type, day);
            if (pool.isEmpty()) break;
            Random rnd = new Random(worldSeed * 31 + bizId.hashCode() * 1_000_003L + d);
            for (int n = 0; n < PER_DAY; n++) {
                Offer o = new Offer();
                o.n = n; o.day = d; o.item = Prices.ind(pool.get(rnd.nextInt(pool.size())));
                long base = Prices.base(o.item);
                int cap = new ItemStack(Prices.item(o.item)).getMaxStackSize() > 1 ? 64 : 16;
                o.qty = (int) Math.max(1, Math.min(cap, GOODS_VALUE / base));
                o.pay = Math.round(base * o.qty * PAY_FACTOR) + BASE_FEE;
                l.add(o);
            }
            cd.setDirty();
        }
        return l;
    }

    private static boolean counts(ItemStack s, String item) {
        if (!Contracts.matches(s, item, -1)) return false;
        if (!NEEDS_QC.contains(Prices.path(item))) return true;
        Integer g = s.get(Machines.GRADE.get());
        return Boolean.TRUE.equals(s.get(Machines.INSPECTED.get())) && g != null && g <= 1;
    }

    static int have(ServerPlayer p, String item) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) { ItemStack s = p.getInventory().getItem(i); if (counts(s, item)) n += s.getCount(); }
        return n;
    }

    static int doneToday(CompanyData cd, UUID u, long day) {
        long[] d = cd.done.get(u);
        return d == null || d[0] != day ? 0 : (int) d[1];
    }

    /** Hand in one order from the inventory. The goods go, the company gets the money. null = done. */
    static String handIn(BizData bd, CompanyData cd, ServerPlayer p, String bizId, long offerDay, int n, long day) {
        return handIn(bd, cd, p, bizId, offerDay, n, day, List.of(p.getInventory()));
    }

    private static String handIn(BizData bd, CompanyData cd, ServerPlayer p, String bizId, long offerDay, int n, long day, List<net.minecraft.world.Container> from) {
        UUID u = p.getUUID();
        Biz b = bd.biz.get(bizId);
        if (b == null || b.role(u) < 0) return "You are not in that company.";
        Offer o = null;
        for (Offer x : cd.orders.getOrDefault(bizId, List.of())) if (x.day == offerDay && x.n == n) o = x;
        if (o == null || o.day <= day - DAYS_OPEN) return "That order is no longer open.";
        if (o.done) return "That order is already filled.";
        if (doneToday(cd, u, day) >= DONE_PER_PLAYER_PER_DAY) return "You can fill " + DONE_PER_PLAYER_PER_DAY + " company orders a day. Come back tomorrow.";
        int have = 0;
        for (var box : from) have += count(box, o.item);
        if (have < o.qty) return "There are " + have + " of " + o.qty + " " + Prices.nice(o.item) + " ready"
                + (NEEDS_QC.contains(Prices.path(o.item)) ? " that passed the quality lab with grade A or B." : ".");
        int left = o.qty;
        for (var box : from) {
            for (int i = 0; i < box.getContainerSize() && left > 0; i++) {
                ItemStack s = box.getItem(i);
                if (!counts(s, o.item)) continue;
                int t = Math.min(left, s.getCount());
                s.shrink(t); left -= t;
            }
            box.setChanged();
        }
        o.done = true;
        cd.done.put(u, new long[]{day, doneToday(cd, u, day) + 1});
        cd.setDirty();
        BizOps.income(bd, b, u, o.pay, "Company order: " + o.qty + "x " + Prices.nice(o.item), day);
        return null;
    }

    public static List<Offer> open(net.minecraft.server.MinecraftServer s, String bizId) {
        return offers(CompanyData.get(s), s.overworld().getSeed(), bizId, net.indcomplex.economy.Bank.day(s));
    }
    public static boolean stillOpen(Offer o, long day) { return o.day > day - DAYS_OPEN; }
    public static boolean filledEnoughToday(net.minecraft.server.MinecraftServer s, UUID u) {
        return doneToday(CompanyData.get(s), u, net.indcomplex.economy.Bank.day(s)) >= DONE_PER_PLAYER_PER_DAY;
    }
    public static int count(net.minecraft.world.Container box, String item) {
        int n = 0;
        for (int i = 0; box != null && i < box.getContainerSize(); i++) { ItemStack s = box.getItem(i); if (counts(s, item)) n += s.getCount(); }
        return n;
    }
    public static String fill(ServerPlayer p, String bizId, long offerDay, int n, List<net.minecraft.world.Container> from) {
        var s = p.server;
        return handIn(BizData.get(s), CompanyData.get(s), p, bizId, offerDay, n, net.indcomplex.economy.Bank.day(s), from);
    }

    static String line(Offer o) { return o.qty + "x " + Prices.nice(o.item) + " for " + Money.fmt(o.pay); }
}
