/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage.line;

import net.indcomplex.company.CompanyTypes;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Line;
import net.indcomplex.hq.my.Lines;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.StaffLine;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class HowLine extends StaffLine {
    public HowLine() { super("how", "How to start"); }

    @Override public boolean runs(ServerPlayer p, String account) {
        String id = Crew.bizId(account);
        if (id.isEmpty() || Crew.role(p.server, account, p.getUUID()) < 0 || CompanyTypes.typeOf(p.server, id).equals("holding")) return false;
        var biz = net.indcomplex.business.BizData.get(p.server).biz.get(id);
        if (biz == null || biz.holding) return false;
        for (Line l : Lines.all()) {
            if (l == this || l.id().equals("office") || l.id().equals("shop") || l.id().equals("pharma")) continue;
            if (l.runs(p, account) && !l.id().equals("companyorders")) return false;
        }
        return true;
    }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        String words = switch (CompanyTypes.typeOf(p.server, Crew.bizId(account))) {
            case "shipping" -> "Buy a vehicle in the Tablet app Shipping co. while paying as this company. It then shows here; hire a manager to book its trips.";
            case "space" -> "Put down a Launch Mount and its site pieces (sold by Hartmann Machine Tools) on this company's land. Then hire the launch crew here.";
            case "marine" -> "Buy a dry dock at its yard while paying as this company. It then shows here as Shipyard.";
            case "energy" -> "Company orders below need machines and a tending robot. Own property adds a Town power section here.";
            case "" -> "Buy a truck (Tablet app Shipping co.), a mine plot, data center racks or a dry dock while paying as this company. Each adds its own section here.";
            default -> "Get the machines that make the company orders, a tending robot and a shipping crate, then hire a manager on the Staff page.";
        };
        out.add(row("how", "How to start", words, "", List.of()));
    }
}
