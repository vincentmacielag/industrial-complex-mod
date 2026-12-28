/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.clients;

import net.indcomplex.computer.ComputerServer;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.manage.StaffLine;
import net.indcomplex.manage.line.OrderLine;
import net.indcomplex.orders.OrderManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class CustomerLine extends StaffLine {
    private static final int AT_ONCE = 2;

    public CustomerLine() { super("clients", "Electronics customers"); }

    @Override public boolean on() { return Clients.on() && Crew.on(); }

    private static String seller(String account) {
        return Crew.person(account) != null ? Crew.person(account).toString() : "biz:" + Crew.bizId(account);
    }

    @Override public boolean runs(ServerPlayer p, String account) {
        if (Crew.role(p.server, account, p.getUUID()) < 0) return false;
        // a person's account is that person's trust; nobody else's
        if (Crew.person(account) != null && !p.getUUID().equals(Crew.person(account))) return false;
        String seller = seller(account);
        ClientData d = ClientData.get(p.server);
        return d.trust.keySet().stream().anyMatch(k -> k.startsWith(seller + "|")) || d.runs.values().stream().anyMatch(r -> r.seller.equals(seller));
    }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        ClientData d = ClientData.get(p.server);
        String seller = seller(account);
        int running = ClientOrders.running(d, seller), limit = ClientOrders.limit(d, seller);
        out.add(row("clients", "Direct orders: " + running + " of " + limit + " running", "Running ones are with the workshop orders. All companies: Contracts tab, Customers.", "", List.of()));
        for (String id : Customers.ALL.keySet()) {
            var o = Crew.as(p, account, () -> ClientOrders.offer(p.server, p, seller, id));
            if (o == null) continue;
            String need = Crew.as(p, account, () -> ClientOrders.need(p.server, p, o.item));
            CompoundTag args = new CompoundTag();
            args.putString("customer", id);
            var accept = List.of(new net.indcomplex.hq.Action("accept", "Accept", args, true));
            out.add(row("offer:" + id, o.qty + "x " + Prices.nice(o.item) + " - " + Customers.ALL.get(id).name(),
                    Money.fmt(o.price) + (o.rounds > 1 ? " a delivery, " + o.rounds + " deliveries" : "") + ". Deliver within "
                            + ClientOrders.deadline(p.server, seller, o.item, o.qty) / 1200 + " min." + (need.isEmpty() ? "" : " " + need + "."),
                    "", need.isEmpty() && running < limit ? accept : List.of()));
        }
    }

    @Override protected void staff(ServerPlayer p, String account, List<Row> out) {
        out.add(row("clients:staff", "Manager and customers", "A hired manager accepts one-off direct orders your robots can make and ship, at most "
                + AT_ONCE + " at once. Standing deals stay yours to accept.", "", List.of()));
    }

    /** null = accepted for the account. */
    private String take(ServerPlayer p, String account, String customer, boolean managed) {
        ClientData d = ClientData.get(p.server);
        String why = Crew.as(p, account, () -> ClientOrders.accept(p.server, p, seller(account), p.getUUID(), p.getGameProfile().getName(), customer));
        if (why != null) return why;
        int newest = -1;
        for (var e : d.runs.entrySet()) if (e.getValue().direct && e.getValue().seller.equals(seller(account)) && e.getValue().customer.equals(customer)) newest = Math.max(newest, e.getKey());
        if (newest >= 0) ClientOrders.mark(p.server, newest, d.runs.get(newest), account, managed);
        return null;
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        if (!action.equals("accept")) return super.press(p, account, action, args);
        if (Crew.person(account) != null && !p.getUUID().equals(Crew.person(account))) return Outcome.no("That is not your account.");
        String why = take(p, account, args.getString("customer"), false);
        return why == null ? Outcome.yes("Order accepted. It is in your contracts.") : Outcome.no(why);
    }

    @Override public boolean work(ServerPlayer boss, String account) {
        if (!Clients.on() || Roster.api.count(boss.server, account, StaffRole.MANAGER) == 0) return false;
        // allow owner or co-op partner to run when hands (robots or hired crew) are available
        if (Crew.role(boss.server, account, boss.getUUID()) < net.indcomplex.business.BizData.PARTNER) return false;
        if (!OrderManager.get(boss.server).hasHands(boss.getUUID())) return false;
        ClientData d = ClientData.get(boss.server);
        String seller = seller(account);
        if (ClientOrders.running(d, seller) >= ClientOrders.limit(d, seller)) return false;
        if (d.runs.values().stream().filter(r -> r.managed && r.account.equals(account)).count() >= AT_ONCE) return false;
        for (String id : Customers.ALL.keySet()) {
            var o = Crew.as(boss, account, () -> ClientOrders.offer(boss.server, boss, seller, id));
            if (o == null || o.rounds > 1 || !ComputerServer.orderable(o.item)) continue;
            if (!Crew.as(boss, account, () -> ClientOrders.need(boss.server, boss, o.item)).isEmpty()) continue;
            var made = new net.indcomplex.economy.ContractBoard.Contract();
            made.item = o.item;
            if (!OrderLine.ready.test(boss, made)) return false;   // nowhere to ship from
            String what = o.qty + "x " + Prices.nice(o.item);
            long price = o.price;
            if (take(boss, account, id, true) != null) continue;
            ManageData m = ManageData.get(boss.server);
            m.log(account, "Manager took " + what + " for " + Customers.ALL.get(id).name() + " (" + Money.fmt(price) + ")");
            return true;
        }
        return false;
    }
}
