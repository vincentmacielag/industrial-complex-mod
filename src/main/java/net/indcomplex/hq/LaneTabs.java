/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq;

import net.indcomplex.business.BizData;
import net.indcomplex.cargo.CargoApi;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Money;
import net.indcomplex.haul.Haul;
import net.indcomplex.haul.HaulData;
import net.indcomplex.pharmalab.PharmaLab;
import net.indcomplex.space.Space;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

final class LaneTabs {
    private LaneTabs() {}

    static void register() {
        add("cargo", "cargo", Tab.CARGO, LaneTabs::cargo);
        add("haul", "haul", Tab.CARGO, LaneTabs::haul);
        add("pharma", "pharma", Tab.PHARMA, LaneTabs::pharma);
        add("space", "space", Tab.LAUNCHES, LaneTabs::space);
        add("datacenter", "tech", Tab.PRODUCTION, LaneTabs::dataCenters);
        add("warnings", "threat", Tab.DAMAGE, LaneTabs::warnings);
    }

    private static void add(String id, String lane, Tab tab, Function<ServerPlayer, List<Row>> rows) {
        Hq.register(new Provider() {
            @Override public String id() { return id; }
            @Override public Tab tab() { return tab; }
            @Override public boolean shown() { return lane.equals("tech") || Lanes.on(lane); }
            @Override public List<Row> rows(ServerPlayer p) { return shown() ? rows.apply(p) : List.of(); }
            @Override public Outcome act(ServerPlayer p, String action, CompoundTag args) { return Outcome.no("Nothing to do here."); }
        });
    }

    private static List<Row> warnings(ServerPlayer p) {
        List<Row> out = new ArrayList<>();
        for (var w : net.indcomplex.war.Warnings.of(p)) out.add(row("warn:" + w.site().key(), "Attack warning", "", w.words()));
        return out;
    }

    private static List<BizData.Biz> companiesOf(ServerPlayer p) {
        List<BizData.Biz> out = new ArrayList<>();
        for (BizData.Biz b : BizData.get(p.server).biz.values()) if (b.role(p.getUUID()) >= BizData.EMPLOYEE) out.add(b);
        return out;
    }

    private static Row row(String key, String title, String detail, String alert) { return new Row("", key, title, detail, alert, List.of()); }

    private static Row row(String key, String title, String detail, String alert, String account) {
        if (!Lanes.on("manage")) return row(key, title, detail, alert);
        CompoundTag args = new CompoundTag();
        args.putString("account", account);
        return new Row("", key, title, detail, alert, List.of(new Action("client:my", "Open in My businesses", args, false)));
    }

    private static List<Row> cargo(ServerPlayer p) {
        List<Row> out = new ArrayList<>();
        cargoAccount(p, out, p.getUUID().toString(), "Your shipping");
        for (BizData.Biz b : companiesOf(p)) cargoAccount(p, out, "biz:" + b.id, b.name + " shipping");
        return out;
    }

    private static void cargoAccount(ServerPlayer p, List<Row> out, String account, String title) {
        String my = account.startsWith("biz:") ? "b:" + account.substring(4) : "p:" + account;
        CargoApi.Summary s = CargoApi.summary(p.server, account);
        if (s.vehicles() == 0 && s.crew() == 0 && s.jobs() == 0 && s.attention().isEmpty()) return;
        out.add(row("cargo:" + account, title, s.vehicles() + " vehicles, " + s.crew() + " crew, " + s.jobs() + " jobs running. "
                + Money.fmt(s.earnedThisHour()) + " of " + Money.fmt(s.capPerHour()) + " earned this hour. Orders are given at a Dispatch Desk or in the Tablet app Shipping co..", "", my));
        int i = 0;
        for (String line : s.lines()) out.add(row("line:" + account + ":" + i++, title, line, ""));
        for (String line : s.attention()) out.add(row("alert:" + account + ":" + i++, title, "", line));
    }

    private static List<Row> haul(ServerPlayer p) {
        List<Row> out = new ArrayList<>();
        for (var e : HaulData.get(p.server).active.entrySet()) {
            HaulData.Job j = e.getValue();
            UUID me = p.getUUID();
            if (!me.equals(e.getKey()) && !net.indcomplex.business.Business.isMember(j.bizId, me)) continue;
            out.add(row("haul:" + j.id, me.equals(e.getKey()) ? "Your hauling load" : "A company hauling load",
                    j.tonnes + " t of " + j.goods + " from " + j.fromName + " to " + j.toName + ", pays " + Money.fmt(j.pay)
                            + (j.state == HaulData.LOADED ? ". Loaded." : ". Not loaded yet."), "",
                    j.bizId == null || j.bizId.isEmpty() ? "p:" + e.getKey() : "b:" + j.bizId));
        }
        return out;
    }

    private static List<Row> pharma(ServerPlayer p) {
        PharmaLab.Report r = PharmaLab.report(p.server, p.getUUID());
        if (r.machines() == 0 && r.released() == 0) return List.of();
        return List.of(row("labs", "Medicine lab", r.machines() + " lab machines, " + r.clean() + " meet the clean rule where the area is loaded. "
                + r.released() + " released lots on record.", "", "p:" + p.getUUID()));
    }

    private static List<Row> space(ServerPlayer p) {
        List<Row> out = new ArrayList<>();
        spaceAccount(p, out, "p:" + p.getUUID(), "Your space program");
        for (BizData.Biz b : companiesOf(p)) spaceAccount(p, out, "b:" + b.id, b.name + " space program");
        return out;
    }

    private static void spaceAccount(ServerPlayer p, List<Row> out, String account, String title) {
        int i = 0;
        for (String line : Space.summary(p.server, account)) out.add(row("space:" + account + ":" + i++, title, line, "", account));
    }

    private static List<Row> dataCenters(ServerPlayer p) {
        List<Row> out = new ArrayList<>();
        for (var l : net.indcomplex.datacenter.HqRows.of(p.server, p.getUUID(), companiesOf(p).stream().map(b -> b.id).toList()))
            out.add(row(l.key(), l.title(), l.detail(), l.alert(), l.account().isEmpty() ? "p:" + p.getUUID() : l.account()));
        return out;
    }
}
