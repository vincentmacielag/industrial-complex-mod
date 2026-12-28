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
import java.util.List;
import java.util.Map;
import net.indcomplex.business.BizData;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.company.CompanyData;
import net.indcomplex.company.CompanyMove;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.group.GroupMoney;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

final class CompanyPage {
    private CompanyPage() {}

    private static Row row(String key, String title, String detail, Action... a) { return new Row(Places.BUY, key, title, detail, "", List.of(a)); }

    private static Action open(Places.Place q) {
        CompoundTag a = new CompoundTag();
        a.putString("key", q.key);
        return new Action("client:place", "Open", a, false);
    }

    static Map<String, List<Row>> groups(ServerPlayer p, String account, String page) {
        Map<String, List<Row>> out = new LinkedHashMap<>();
        if (!Places.on()) return out;
        BizData bd = BizData.get(p.server);
        List<Places.Place> mine = Places.list(p).stream().filter(q -> account.startsWith("p:")
                ? (q.account.startsWith("p:") || q.account.startsWith("b:") && !bd.biz.containsKey(q.account.substring(2)))
                : q.account.equals(account)).toList();
        switch (page) {
            case "JOBS" -> {
                List<Row> rows = new ArrayList<>();
                for (Places.Place q : mine) {
                    List<String> work = new ArrayList<>();
                    for (Order o : CampusData.get(p.server).orders.values())
                        if (o.open() && q.claims.stream().anyMatch(o::on)) work.add("Building order " + o.id);
                    int coming = Places.waiting(p, q).size();
                    if (coming > 0) work.add(coming + (coming == 1 ? " machine on the way" : " machines on the way"));
                    if (!work.isEmpty()) rows.add(row("work" + q.key, q.name, String.join(", ", work) + ".", open(q)));
                }
                if (!rows.isEmpty()) out.put("At the facilities", rows);
            }
            case "NEEDS" -> {
                for (Places.Place q : mine) {
                    Map<String, List<Row>> held = new LinkedHashMap<>();
                    List<Row> rows = new ArrayList<>();
                    if (q.shop != null) for (int i = 0; i < q.shop.stock.size(); i++) rows.add(row("stock" + q.key + i, q.shop.stock.get(i), ""));
                    else PlaceStock.add(p, q, held, PlantDesk.stock(p, q, held));
                    // the buttons of a facility's rows work on its own page, so only the words are taken
                    held.values().forEach(list -> list.forEach(r -> rows.add(r.withActions(List.of()))));
                    rows.add(0, row("at" + q.key, "This facility", rows.isEmpty() ? "Nothing is stored here." : "", open(q)));
                    out.put(q.name, rows);
                }
            }
            case "STAFF" -> {
                List<Row> rows = new ArrayList<>();
                for (Places.Place q : mine) {
                    List<String> crews = new ArrayList<>();
                    long day = 0;
                    if (Floor.on()) for (var plant : (q.plant != null ? new net.indcomplex.chips.FabRole.Plant[]{q.plant} : net.indcomplex.chips.FabRole.Plant.values())) {
                        var team = Floor.team(p, q, plant);
                        if (team.isEmpty()) continue;
                        crews.add(plant.title + " crew " + team.size() + " of " + plant.roles().size());
                        for (var r : team.keySet()) day += r.wage;
                    }
                    int hands = 0;
                    for (var n : net.indcomplex.orders.Triggers.hired(p.server)) {
                        boolean hiredByUs = n.owner() != null && (p.getUUID().equals(n.owner())
                                || (q.account.startsWith("b:") && net.indcomplex.manage.Crew.role(p.server, q.account, n.owner()) >= BizData.EMPLOYEE));
                        if (net.indcomplex.chips.FabRole.of(n.role()) == null && hiredByUs && n.machinePos() != null
                                && q.in(n.machinePos().getX(), n.machinePos().getZ())) hands++;
                    }
                    if (hands > 0) crews.add(hands + (hands == 1 ? " machine operator" : " machine operators"));
                    rows.add(row("crew" + q.key, q.name, crews.isEmpty() ? "No factory crew or machine operator seen here."
                            : String.join(", ", crews) + (day > 0 ? ". Crew wages " + Money.fmt(day) + " a game day." : "."), open(q)));
                }
                if (!rows.isEmpty()) out.put("At the facilities", rows);
            }
            case "MONEY" -> {
                List<Row> rows = new ArrayList<>();
                long sum = 0;
                for (Places.Place q : mine) {
                    long t = Places.today(p, q);
                    if (t > 0) sum += t;
                    rows.add(row("earn" + q.key, q.name, t >= 0 ? "Earned today " + Money.fmt(t)
                            : "No separate record: its sales are counted for the whole account.", open(q)));
                }
                if (!rows.isEmpty()) {
                    rows.add(row("earnsum", "Shops, mines and refineries today: " + Money.fmt(sum), "Factories have no record of their own."));
                    out.put("Facilities", rows);
                }
                List<Row> move = move(p, account);
                if (!move.isEmpty()) out.put("Move money", move);
            }
            default -> {}
        }
        return out;
    }

    private static List<Row> move(ServerPlayer p, String account) {
        List<Row> out = new ArrayList<>();
        BizData bd = BizData.get(p.server);
        BizData.Biz from = account.startsWith("b:") ? bd.biz.get(account.substring(2)) : null;
        if (from == null || from.role(p.getUUID()) < BizData.OWNER) return out;
        for (BizData.Biz to : bd.biz.values()) {
            if (to == from || to.role(p.getUUID()) < 0) continue;
            String no = GroupMoney.blockOneSided(bd, CompanyData.get(p.server), p.getUUID(), from.id, to.id);
            CompoundTag a = new CompoundTag();
            Action b;
            if (no != null) { a.putString("why", no); b = new Action("client:why", "Move money", a, false); }
            else { a.putString("do", "money"); b = new Action("client:type", "Move money", a, false); }
            out.add(row("to:" + to.id, "To " + to.name, "From " + from.name + " (" + Money.fmt(from.balance) + ").", b));
        }
        CompoundTag bank = new CompoundTag();
        bank.putString("app", "business");
        bank.putString("cid", from.id);
        out.add(row("bank", "Your own money and " + from.name, "Put money in or take it out in Company bank. It opens on " + from.name + ".",
                new Action("client:app", "Company bank", bank, false)));
        return out;
    }

    /** The same two checks as the Companies screen's "Move money". */
    static Outcome money(ServerPlayer p, String account, String to, long amount) {
        BizData bd = BizData.get(p.server);
        if (!account.startsWith("b:")) return Outcome.no("Open the company that the money leaves.");
        if (!net.indcomplex.company.CompanyModule.on()) return Outcome.no(net.indcomplex.company.CompanyModule.OFF);
        String from = account.substring(2);
        String no = GroupMoney.blockOneSided(bd, CompanyData.get(p.server), p.getUUID(), from, to);
        if (no == null) no = CompanyMove.money(bd, p.getUUID(), from, to, amount, Bank.day(p.server));
        return no != null ? Outcome.no(no) : Outcome.yes(Money.fmt(amount) + " moved to " + bd.biz.get(to).name + ". Partners of that company now share it.");
    }
}
