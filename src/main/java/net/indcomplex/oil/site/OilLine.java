/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.Lanes;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Line;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

public final class OilLine implements Line {
    @Override public String id() { return "oil"; }
    @Override public String label() { return "Oil refinery"; }
    @Override public boolean on() { return Lanes.on("oil"); }

    private static String account(RefinerySite s) { return s.biz.isEmpty() ? "p:" + s.owner : "b:" + s.biz; }

    private static List<RefinerySite> sites(ServerPlayer p, String account) {
        List<RefinerySite> out = new ArrayList<>();
        for (RefinerySite s : OilSites.get(p.server).sites.values())
            if (account(s).equals(account) && OilStaff.member(p, s)) out.add(s);
        return out;
    }

    @Override public boolean runs(ServerPlayer p, String account) { return !sites(p, account).isEmpty(); }

    private static String where(RefinerySite s) {
        OilPlots.Plot pl = OilPlots.plot(s.plot);
        if (pl == null) return s.plot;
        String c = pl.country().replace('_', ' ');
        return c.isEmpty() ? s.plot : Character.toUpperCase(c.charAt(0)) + c.substring(1);
    }

    private static java.util.Optional<Action> sellAll(ServerPlayer p, RefinerySite s) {
        long[] all = OilStaff.everything(p.server, s);
        return all[0] <= 0 ? java.util.Optional.empty() : java.util.Optional.of(act("sell", "Sell everything: " + all[0] + " for " + money(all[1]), s, false));
    }

    private static Action act(String id, String label, RefinerySite s, boolean confirm) {
        CompoundTag t = new CompoundTag();
        t.putString("plot", s.plot);
        return new Action(id, label, t, confirm);
    }

    private static Action hire(String id, String label, RefinerySite s, Role r) {
        CompoundTag t = new CompoundTag();
        t.putString("plot", s.plot);
        t.putString("role", r.name());
        return new Action(id, label, t, id.equals("fire"));
    }

    /** The control desk in the control building, plan cell 16,186; before the building stands, the plot's gate. */
    private static Action showMe(ServerPlayer p, RefinerySite s) {
        OilPlots.Plot pl = OilPlots.plot(s.plot);
        int floor = OilPlantData.get(p.server).plant(s.plot).floor;
        BlockPos at = !s.facility ? pl.at(103, 205, p.getBlockY()) : pl.at(16, 186, floor == OilPlantData.NONE ? p.getBlockY() : floor + 1);
        CompoundTag t = new CompoundTag();
        t.putInt("x", at.getX()); t.putInt("y", at.getY()); t.putInt("z", at.getZ());
        return new Action("showme", s.facility ? "Show me" : "Show the plot", t, false);
    }

    private Row row(String key, String title, String detail, String alert, List<Action> actions) {
        return new Row(id(), key, title, detail, alert, actions);
    }

    private static String money(long v) { return OilLand.money(v); }

    @Override public List<Row> rows(ServerPlayer p, String account, Page page) {
        List<Row> out = new ArrayList<>();
        for (RefinerySite s : sites(p, account)) {
            if (OilPlots.plot(s.plot) == null) continue;
            boolean boss = OilStaff.manages(p, s);
            String k = s.plot + ":", name = where(s);
            int depot = 0;
            for (int n : s.depot) depot += n;
            List<Action> site = new ArrayList<>();
            site.add(act("desk", "Refinery screen", s, false));
            site.add(showMe(p, s));
            switch (page) {
                case JOBS -> {
                    StringBuilder tanks = new StringBuilder();
                    for (Product q : Product.values())
                        if (s.amount(q) >= RefinerySite.MB) tanks.append(OilStaff.name(q)).append(' ').append(s.amount(q) / RefinerySite.MB).append(", ");
                    if (boss && s.facility && depot > 0) sellAll(p, s).ifPresent(x -> site.add(0, x));
                    String detail = !s.facility ? "No refinery building yet." : "In tanks (barrels): " + (tanks.isEmpty() ? "nothing, " : tanks) + "depot " + depot + ", pumpjacks " + s.pumpjacks.size();
                    if (!OilStaff.pipeLine(s).isEmpty()) detail += ". " + OilStaff.pipeLine(s);
                    Row r = row(k + "site", name + " refinery", detail, depot >= RefinerySite.DEPOT_CAP ? "The barrel depot is full." : "", site);
                    out.add(r.asGoing(s.facility && !s.units.isEmpty() && s.staff.contains(Role.REFINERY_OPERATOR)));
                }
                case NEEDS -> {
                    if (!s.facility) {
                        boolean building = Facility.ordered(p.server, s.plot);
                        out.add(row(k + "building", name + ": refinery building", building ? "The builders are at work: " + Facility.percent(p.server, s.plot) + "% built. Stay near the plot."
                                : "Order it on the refinery screen while standing on the plot: " + money(Facility.price(p.server, s.plot)), "", site));
                    }
                    for (UnitKind u : UnitKind.values()) {
                        int have, all;
                        if (u == UnitKind.TANK) { have = s.tanks.size(); all = RefinerySite.TANKS; }
                        else {
                            have = (int) s.units.values().stream().filter(x -> x == u).count();
                            all = (int) OilPlots.spots().stream().filter(x -> x.kind() == u).count();
                        }
                        if (have >= all) continue;
                        String alert = s.facility && u == UnitKind.CRUDE_UNIT && have == 0 ? name + ": no Main Refinery Unit yet." : "";
                        out.add(row(k + u.name(), name + ": " + u.title + "  " + have + " of " + all,
                                money(u.price) + " each, or installed for " + money(OilInstall.each(u.ordinal())) + " on the refinery screen", alert, site));
                    }
                    if (s.pumpjacks.size() < OilInstall.maxPumps())
                        out.add(row(k + "pumps", name + ": pumpjacks  " + s.pumpjacks.size() + " of " + OilInstall.maxPumps(), "Installed: " + money(OilInstall.each(OilInstall.PUMP)) + " each. 8 already keep two Main Refinery Units fed."
                                + (net.indcomplex.core.Lanes.on("pumps") ? " Surplus crude is sold by pipeline." : ""),
                                s.facility && s.pumpjacks.isEmpty() ? name + ": no pumpjack feeds the refinery." : "", site));
                    if (!s.due.isEmpty())
                        out.add(row(k + "due", name + ": " + s.due.size() + " pieces paid, not set up yet", "Set up when the building stands and you are near enough", "", site));
                }
                case STAFF -> {
                    if (!s.facility) { out.add(row(k + "nostaff", name + ": nobody to hire yet", "Hire once the refinery building stands.", "", site)); break; }
                    StaffData.Crew c = StaffData.get(p.server).crew(s.plot);
                    boolean missing = false;
                    if (!c.has(Role.MANAGER)) out.add(row(k + "nomanager", name + ": no Site Manager", "Hire a Site Manager to keep earning while you are offline", "", List.of()));
                    for (Role r : Role.values()) {
                        boolean has = c.has(r);
                        missing |= !has;
                        List<Action> a = boss ? List.of(has ? hire("fire", "Fire", s, r) : hire("hire", "Hire", s, r)) : List.of();
                        String status = OilStaff.status(p.server, s, r);
                        out.add(row(k + r.name(), name + ": " + r.title, money(r.wage) + " a game day. " + status,
                                has && c.waits(r) ? r.title + " waits for pay." : "", a));
                    }
                    if (boss && missing) out.add(row(k + "all", name + ": everyone missing", "Hires every empty job at once", "", List.of(act("hireall", "Hire everyone", s, false))));
                }
                case MONEY -> {
                    StaffData.Crew c = StaffData.get(p.server).crew(s.plot);
                    long wages = 0, value = 0;
                    for (Role r : Role.values()) if (c.has(r)) wages += r.wage;
                    for (Product q : Product.values()) value += s.depot[q.ordinal()] * OilStaff.unitPrice(q, 1.0);
                    out.add(row(k + "wages", name + ": wages " + money(wages) + " a game day", c.has(Role.MANAGER) ? "When you leave the site keeps running (your Site Manager): slower, wages doubled" : "When you leave the site STOPS: hire a Site Manager", "", List.of()));
                    out.add(row(k + "sales", name + ": " + depot + " barrels in the depot", "About " + money(value) + " at usual prices."
                            + (c.lastSale.isEmpty() ? "" : " Last load: " + c.lastSale + "."), "", boss && depot > 0 ? sellAll(p, s).stream().toList() : List.of()));
                }
            }
        }
        return out;
    }

    @Override public Outcome act(ServerPlayer p, String account, String action, CompoundTag args) {
        if (!on()) return Outcome.no("The oil business is switched off on this server.");
        RefinerySite s = null;
        for (RefinerySite x : sites(p, account)) if (x.plot.equals(args.getString("plot"))) s = x;
        if (s == null) return Outcome.no("That is not your refinery.");
        if (action.equals("desk")) { DeskServer.open(p, s.plot); return Outcome.yes("Refinery screen."); }
        if (!OilStaff.manages(p, s)) return Outcome.no("Only the owner or a partner can do that.");
        Role role = null;
        for (Role r : Role.values()) if (r.name().equals(args.getString("role"))) role = r;
        Outcome o = switch (action) {
            case "hire" -> {
                if (role == null) yield Outcome.no("No such job here.");
                String why = OilStaff.hire(p, s, role);
                yield why == null ? Outcome.yes("Hired the " + role.title + ". He is at work.") : Outcome.no(why);
            }
            case "fire" -> {
                if (role == null) yield Outcome.no("No such job here.");
                OilStaff.fire(p.server, s, role);
                yield Outcome.yes("Let the " + role.title + " go. Nothing is lost.");
            }
            case "hireall" -> Outcome.yes(OilStaff.hireAll(p, s));
            case "sell" -> {
                String say = DeskServer.sale(p.server, s, -1);
                yield say.startsWith("Sold") ? Outcome.yes(say) : Outcome.no(say);
            }
            default -> Outcome.no("That button does nothing here.");
        };
        OilSites.get(p.server).setDirty();
        return o;
    }
}
