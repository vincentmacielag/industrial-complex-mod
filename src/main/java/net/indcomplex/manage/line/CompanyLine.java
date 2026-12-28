/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.manage.line;

import net.indcomplex.business.BizData;
import net.indcomplex.company.CompanyOrders;
import net.indcomplex.company.CompanyTypes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.OrderPay;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.manage.StaffLine;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.ship.ShipCrateBE;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;

import java.util.ArrayList;
import java.util.List;

public final class CompanyLine extends StaffLine {
    public CompanyLine() { super("companyorders", "Company orders"); }

    @Override public boolean on() { return super.on() && net.indcomplex.core.Lanes.on("company"); }

    @Override public boolean runs(ServerPlayer p, String account) {
        String id = Crew.bizId(account);
        return !id.isEmpty() && Crew.role(p.server, account, p.getUUID()) >= 0 && !CompanyTypes.byId(CompanyTypes.typeOf(p.server, id)).items().isEmpty();
    }

    private static String key(String account, CompanyOrders.Offer o) { return Crew.bizId(account) + "|" + o.day + "|" + o.n; }

    /** The shipping crate the account's robots fill, when its chunk is loaded. */
    private static Container crate(ServerPlayer p, String account) {
        ManageData d = ManageData.get(p.server);
        BlockPos at = OrderManager.get(p.server).crateOf(p.getUUID());
        if (at == null) {
            java.util.UUID owner = net.indcomplex.manage.Away.owner(p.server, account);
            if (owner != null) at = OrderManager.get(p.server).crateOf(owner);
        }
        if (at != null && Crew.role(p.server, account, p.getUUID()) >= BizData.PARTNER) {
            Long old = d.crates.put(account, at.asLong());
            if (old == null || old != at.asLong()) d.setDirty();
        }
        Long saved = d.crates.get(account);
        if (saved == null) return null;
        ServerLevel lv = p.server.overworld();
        BlockPos pos = BlockPos.of(saved);
        return lv.isLoaded(pos) && lv.getBlockEntity(pos) instanceof ShipCrateBE box ? box : null;
    }

    private static Order making(ServerPlayer p, String account, CompanyOrders.Offer o) {
        Integer id = ManageData.get(p.server).made.get(key(account, o));
        Order x = id == null ? null : OrderManager.get(p.server).order(id);
        return x != null && !x.state.over() ? x : null;
    }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        Container crate = crate(p, account);
        long day = Bank.day(p.server);
        for (CompanyOrders.Offer o : CompanyOrders.open(p.server, Crew.bizId(account))) {
            if (o.done) continue;
            String item = Prices.nice(o.item);
            int mine = CompanyOrders.count(p.getInventory(), o.item), boxed = CompanyOrders.count(crate, o.item);
            Order x = making(p, account, o);
            List<Action> a = new ArrayList<>();
            CompoundTag t = new CompoundTag();
            t.putLong("day", o.day);
            t.putInt("n", o.n);
            if (mine + boxed >= o.qty) a.add(new Action("fill", "Hand in", t, false));
            else if (x == null) a.add(new Action("make", "Make with robots", t, false));
            if (x != null) a.add(sure("stop", "Cancel robot order", "oid", x.id));
            long days = o.day + CompanyOrders.DAYS_OPEN - day;
            out.add(row("co" + o.day + "-" + o.n, o.qty + "x " + item + " for " + Money.fmt(o.pay),
                    mine + " with you, " + boxed + " in the shipping crate. " + days + (days == 1 ? " game day left." : " game days left.")
                            + (x == null ? "" : " Robots: " + x.state.name().toLowerCase(java.util.Locale.ROOT) + (x.note.isEmpty() ? "" : " - " + x.note)), "", a)
                    .asGoing(x != null && !x.paused && x.state != Order.State.BLOCKED));
        }
        if (out.isEmpty()) out.add(row("none", "No company order open", "New ones come each game day.", "", List.of()));
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        for (CompanyOrders.Offer o : CompanyOrders.open(p.server, Crew.bizId(account))) {
            Order x = making(p, account, o);
            if (x != null && x.state == Order.State.BLOCKED && !x.paused)
                out.add(row("cow" + x.id, "Company order waits: " + o.qty + "x " + Prices.nice(o.item), x.note,
                        "A company order is waiting: " + (x.note.isEmpty() ? "open it at a computer to see why." : x.note),
                        List.of(button("buy", net.indcomplex.managerbuy.PartsNow.label(p, x.id), "oid", x.id), sure("stop", "Cancel robot order", "oid", x.id))));
        }
    }

    private static CompanyOrders.Offer offer(ServerPlayer p, String account, CompoundTag args) {
        for (CompanyOrders.Offer o : CompanyOrders.open(p.server, Crew.bizId(account))) if (o.day == args.getLong("day") && o.n == args.getInt("n") && !o.done) return o;
        return null;
    }

    /** A robot order for what the offer still needs. null = it cannot be made. */
    private static Order make(ServerPlayer p, String account, CompanyOrders.Offer o, int n) {
        Order x = OrderManager.get(p.server).create(p.getUUID(), Order.MANUAL, -1, o.item, n);
        if (x == null) {
            java.util.UUID owner = net.indcomplex.manage.Away.owner(p.server, account);
            if (owner != null && !owner.equals(p.getUUID()))
                x = OrderManager.get(p.server).create(owner, Order.MANUAL, -1, o.item, n);
        }
        if (x == null) return null;
        ManageData d = ManageData.get(p.server);
        d.made.put(key(account, o), x.id);
        d.setDirty();
        return x;
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        OrderManager m = OrderManager.get(p.server);
        if (args.contains("oid")) {
            int id = args.getInt("oid");
            ManageData d = ManageData.get(p.server);
            boolean ours = d.made.entrySet().stream().anyMatch(e -> e.getValue() == id && e.getKey().startsWith(Crew.bizId(account) + "|"));
            if (!ours) return Outcome.no("That order is already finished.");
            if (action.equals("buy") && net.indcomplex.managerbuy.PartsNow.on() && m.order(id) != null) { var said = net.indcomplex.managerbuy.PartsNow.press(p, m.order(id)); return said.ok() ? Outcome.yes(said.text()) : Outcome.no(said.text()); }
            if (action.equals("buy")) { m.setBuyMissing(id, true); return Outcome.yes("Missing parts will be bought."); }
            if (action.equals("stop")) { m.cancel(id); return Outcome.yes("Robot order cancelled."); }
        }
        CompanyOrders.Offer o = offer(p, account, args);
        if (o == null) return Outcome.no("That order is no longer open.");
        if (action.equals("make")) {
            if (making(p, account, o) != null) return Outcome.no("Your robots are already making it.");
            return make(p, account, o, o.qty) != null ? Outcome.yes("Your robots are making it. Hand it in when it is in the shipping crate.")
                    : Outcome.no("No robot can make it: you need a tending robot and machines that make it.");
        }
        if (action.equals("fill")) {
            List<Container> from = new ArrayList<>();
            Container crate = crate(p, account);
            if (crate != null) from.add(crate);
            from.add(p.getInventory());
            String why = CompanyOrders.fill(p, Crew.bizId(account), o.day, o.n, from);
            return why == null ? Outcome.yes("Order filled. " + Money.fmt(o.pay) + " is in the company's account.") : Outcome.no(why);
        }
        return super.press(p, account, action, args);
    }

    @Override public boolean work(ServerPlayer boss, String account) {
        if (!on() || !runs(boss, account) || Roster.api.count(boss.server, account, StaffRole.MANAGER) == 0) return false;
        if (Crew.role(boss.server, account, boss.getUUID()) < BizData.PARTNER || CompanyOrders.filledEnoughToday(boss.server, boss.getUUID())) return false;
        ManageData d = ManageData.get(boss.server);
        Container crate = crate(boss, account);
        boolean busy = false;
        var offers = CompanyOrders.open(boss.server, Crew.bizId(account));
        d.made.keySet().removeIf(k -> k.startsWith(Crew.bizId(account) + "|") && offers.stream().noneMatch(o -> !o.done && key(account, o).equals(k)));
        for (CompanyOrders.Offer o : offers) {
            if (o.done || !d.made.containsKey(key(account, o))) continue;
            if (making(boss, account, o) != null) { busy = true; continue; }
            if (crate == null) continue;
            if (CompanyOrders.fill(boss, Crew.bizId(account), o.day, o.n, List.of(crate)) == null) {
                d.made.remove(key(account, o));
                d.log(account, "Manager handed in " + o.qty + "x " + Prices.nice(o.item) + " for " + Money.fmt(o.pay));
                return true;
            }
            if (CompanyOrders.count(crate, o.item) >= o.qty) continue;   // still there: never made a second time
            d.made.remove(key(account, o));   // the goods are gone or the robot order was cancelled: it may be made again
            d.setDirty();
        }
        if (busy || (crate == null && !OrderManager.get(boss.server).hasCrate(boss))) return false;
        for (CompanyOrders.Offer o : offers) {
            if (o.done || d.made.containsKey(key(account, o)) || !OrderPay.equipped(boss.server, boss, o.item)) continue;
            if (make(boss, account, o, o.qty) == null) continue;
            d.log(account, "Manager started " + o.qty + "x " + Prices.nice(o.item) + " for a company order");
            return true;
        }
        return false;
    }
}
