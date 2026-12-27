/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.datacenter;

import net.indcomplex.economy.Money;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class HqRows {
    private HqRows() {}

    public record Line(String key, String title, String detail, String alert, String account) {}

    public static List<Line> of(MinecraftServer s, UUID player, List<String> companyIds) {
        List<Line> out = new ArrayList<>();
        var all = Hosting.sites(s);
        DcData data = DcData.get(s);
        add(out, all.get(player), data.rentals.get(player), "Your data center", "");
        for (String biz : companyIds) {
            UUID key = UUID.nameUUIDFromBytes(("indc-company:" + biz).getBytes(java.nio.charset.StandardCharsets.UTF_8));   // as Hosting.key
            String name = net.indcomplex.business.Business.nameOf(biz);
            add(out, all.get(key), data.rentals.get(key), (name == null ? "Company" : name) + " data center", "b:" + biz);
        }
        return out;
    }

    private static void add(List<Line> out, List<Hosting.Site> sites, List<Rentals.Rental> rentals, String title, String account) {
        if (sites == null) return;
        long rentDay = Rentals.dailyTotal(rentals);
        int tenants = rentals == null ? 0 : rentals.size();
        for (Hosting.Site c : sites) {
            BlockPos at = BlockPos.of(c.key);
            String rentStr = tenants > 0 ? ", " + tenants + " hosting tenant" + (tenants == 1 ? "" : "s") + " (" + Money.fmt(rentDay) + "/day)" : "";
            String detail = c.cooled + " servers working, " + Money.fmt((long) c.net()) + "/hr" + rentStr + ", at " + at.getX() + ", " + at.getZ() + ".";
            String alert = c.away ? "Its generator is in an unloaded area: no pay until someone is there."
                    : !c.power && c.load > 0 ? "A data center has no power."
                    : c.cooled == 0 ? "No server is working: check the network switch, broken servers and cooling at the racks."
                    : c.hot ? "A data center is too warm: add cooling." : "";
            out.add(new Line("dc:" + c.key, title, detail, alert, account));
        }
    }
}
