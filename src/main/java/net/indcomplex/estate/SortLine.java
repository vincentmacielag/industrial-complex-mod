/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.estate;

import net.indcomplex.economy.Money;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Line;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SortLine implements Line {
    @Override public String id() { return "sites"; }
    @Override public String label() { return "Plots and sorters"; }
    @Override public boolean on() { return Estate.on(); }
    @Override public boolean runs(ServerPlayer p, String account) { return !sites(p, account).isEmpty(); }

    /** The sites of this account that have a facility or a sorter. */
    static List<EstateData.Site> sites(ServerPlayer p, String account) {
        List<EstateData.Site> out = new ArrayList<>();
        if (!Estate.on()) return out;
        ServerLevel ow = p.server.overworld();
        boolean own = account.equals("p:" + p.getUUID());
        String biz = account.startsWith("b:") ? account.substring(2) : null;
        for (EstateData.Site s : EstateData.get(p.server).sites.values()) {
            if (own ? !p.getUUID().equals(Sorters.owner(p.server, s)) : biz == null || !s.company.containsValue(biz)) continue;
            if (!s.sorters.isEmpty() || !Estate.buildings(ow, s).isEmpty()) out.add(s);
        }
        return out;
    }

    @Override public List<Row> rows(ServerPlayer p, String account, Page page) {
        List<Row> out = new ArrayList<>();
        ServerLevel ow = p.server.overworld();
        boolean own = account.equals("p:" + p.getUUID());
        int wage = net.indcomplex.shop.ShopServer.wage("sorter");
        for (EstateData.Site s : sites(p, account)) {
            var blds = Estate.buildings(ow, s);
            int crew = s.sorters.size(), buildings = blds.size();
            String name = s.name;
            if (name.isEmpty()) {
                String what = !blds.isEmpty() ? Estate.buildingName(blds.get(0)) + (blds.size() > 1 ? " +" + (blds.size() - 1) : "") : (own ? "Land" : "Shared land");
                int bx = !blds.isEmpty() ? blds.get(0).cx : 0, bz = !blds.isEmpty() ? blds.get(0).cz : 0;
                if (blds.isEmpty() && !s.claims.isEmpty()) {
                    var areas = Estate.areas(ow, s);
                    if (!areas.isEmpty()) { bx = areas.get(0).cx(); bz = areas.get(0).cz(); }
                }
                name = what + " · " + net.indcomplex.hq.my.Places.where(bx, bz);
            }
            CompoundTag at = new CompoundTag();
            at.putInt("claim", s.claims.isEmpty() ? 0 : s.claims.iterator().next());
            List<Action> open = own ? List.of(new Action("client:site", "Open", at, false)) : List.of();
            switch (page) {
                case JOBS -> {
                    boolean busy = false;
                    for (UUID u : s.sorters) if (ow.getEntity(u) instanceof IndustrialNpc n && !n.isPaused()) busy = true;
                    out.add(new Row(id(), "site:" + s.id, name, buildings + (buildings == 1 ? " facility, " : " facilities, ") + crew + (crew == 1 ? " sorter" : " sorters"), "", open).asGoing(busy));
                }
                case NEEDS -> {
                    if (crew == 0) out.add(new Row(id(), "need:" + s.id, name, "No sorter: nothing is moved between its chests and machines.", "", open));
                }
                case STAFF -> {
                    CompoundTag site = new CompoundTag();
                    site.putInt("site", s.id);
                    if (own) out.add(new Row(id(), "hire:" + s.id, name, "Sorter, " + Money.fmt(wage) + " per game day, " + crew + " of " + Sorters.MAX, "",
                            crew < Sorters.MAX ? List.of(new Action("hire", "Hire", site, false)) : List.of()));
                    for (UUID u : s.sorters) {
                        IndustrialNpc n = ow.getEntity(u) instanceof IndustrialNpc x ? x : null;
                        CompoundTag who = new CompoundTag();
                        who.putString("who", u.toString());
                        out.add(new Row(id(), "man:" + u, n == null ? "Sorter" : n.npcName(), n == null ? "Away: the plot is not loaded." : Sorters.status(n), "",
                                own && n != null ? List.of(new Action("fire", "Fire", who, true)) : List.of()));
                    }
                }
                case MONEY -> out.add(new Row(id(), "pay:" + s.id, name, crew + " sorters, " + Money.fmt((long) wage * crew) + " per game day, paid by the land owner", "", List.of()));
            }
        }
        return out;
    }

    @Override public Outcome act(ServerPlayer p, String account, String action, CompoundTag args) {
        if (!on()) return Outcome.no("Sorters are switched off on this server.");
        if (!account.equals("p:" + p.getUUID())) return Outcome.no("Only the land owner hires and fires sorters.");
        if (action.equals("hire")) return Sorters.hire(p, args.getInt("site"));
        if (action.equals("fire")) {
            for (EstateData.Site s : sites(p, account)) for (UUID u : s.sorters) {
                if (!u.toString().equals(args.getString("who"))) continue;
                var ow = p.server.overworld();
                if (!(ow.getEntity(u) instanceof IndustrialNpc)) {
                    for (int cid : s.claims) {
                        var cl = net.indcomplex.property.PropertyData.get(ow).find(net.indcomplex.property.Claim.Kind.DEED, cid);
                        if (cl != null) { net.indcomplex.core.ChunkGate.loadBriefly(ow, new net.minecraft.core.BlockPos((cl.x0 + cl.x1) / 2, 64, (cl.z0 + cl.z1) / 2)); break; }
                    }
                }
                if (!(ow.getEntity(u) instanceof IndustrialNpc n)) return Outcome.no("Go to the plot first: it isn't loaded.");
                String who = n.npcName();
                n.fire(p);
                var seen = net.indcomplex.shop.ShopRegistry.get(p.server).last.get(p.getUUID());   // as the Shop floor app's Fire does
                if (seen != null) seen.remove(u.toString());
                return Outcome.yes(who + " let go.");
            }
            return Outcome.no("That is not your sorter.");
        }
        return Outcome.no("That button does nothing here.");
    }
}
