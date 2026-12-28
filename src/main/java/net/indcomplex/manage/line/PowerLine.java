/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.manage.line;

import net.indcomplex.economy.Money;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.StaffLine;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.power.Gen;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.power.PowerBiz;
import net.indcomplex.power.PowerGrid;
import net.indcomplex.power.TownPower;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

public final class PowerLine extends StaffLine {
    public PowerLine() { super("power", "Power"); }

    private record Prop(CompoundTag t, Claim claim) {}

    private static List<Prop> props(ServerPlayer p, String account) {
        String biz = Crew.bizId(account);
        if (biz.isEmpty() && !p.getUUID().equals(Crew.person(account))) return List.of();
        List<Claim> claims = PropertyData.get(p.server.overworld()).accessibleBy(p.getUUID()).stream().filter(c -> (c.company() ? c.biz : "").equals(biz)).toList();
        if (claims.isEmpty()) return List.of();
        List<Prop> out = new ArrayList<>();
        for (Tag x : TownPower.snapshot(p).getList("props", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            for (Claim c : claims) if (TownPower.key(c).equals(t.getString("key"))) { out.add(new Prop(t, c)); break; }
        }
        return out;
    }

    // 040 parity2: below - a power station: its people, fuel, sales and pause
    @Override protected List<StaffRole> roles() { return List.of(StaffRole.POWER_OPERATOR, StaffRole.FUEL_BUYER); }   // switched off or land sold: rows() leaves only the hired ones, to let them go

    @Override public List<Row> rows(ServerPlayer p, String account, Page page) {
        List<Row> out = super.rows(p, account, page);
        if (page == Page.STAFF && stations(p, account).isEmpty())   // no generators: no jobs to offer, only people already hired
            out.removeIf(r -> r.key().startsWith("staff:") && Roster.api.count(p.server, account, StaffRole.valueOf(r.key().substring(6))) == 0);
        return out;
    }

    private static List<Claim> stations(ServerPlayer p, String account) {
        if (!PowerBiz.on() || !PowerBiz.get(p.server).any()) return List.of();
        return props(p, account).stream().map(Prop::claim).filter(c -> !PowerBiz.get(p.server).on(c).isEmpty()).toList();
    }

    private static Action here(Claim c, String id, String label, String k, String v, String ask) {
        CompoundTag t = new CompoundTag();
        t.putString("key", TownPower.key(c));
        t.putInt("x", c.center(64).getX()); t.putInt("z", c.center(64).getZ());   // says which land it is on
        if (!k.isEmpty()) t.putString(k, v);
        if (!ask.isEmpty()) t.putString("ask", ask);
        return new Action(id, label, t, !ask.isEmpty());
    }

    /** What the station does now, for the first line of its page: green = selling. */
    public record Now(boolean green, Row row) {}
    public static Now now(ServerPlayer p, String account, List<Claim> land) {
        if (!PowerBiz.on()) return null;
        PowerBiz d = PowerBiz.get(p.server);
        Now first = null;
        for (Claim c : land) {
            if (d.on(c).isEmpty()) continue;
            var k = d.of(c);
            boolean operator = Roster.api.count(p.server, account, StaffRole.POWER_OPERATOR) > 0;
            Row r;
            if (k.paused) r = line("Power sales are paused", "The generators run on for your own machines. Switch them off to save fuel.", here(c, "sellon", "Start again", "", "", ""));
            else if (!operator) {
                CompoundTag t = new CompoundTag();
                t.putString("role", StaffRole.POWER_OPERATOR.name());
                r = line("Nobody sells the power", "A Power Station Operator sells what is left over to the town and fills the generators from the chests.",
                        new Action("hire", "Hire: " + Money.fmt(StaffRole.POWER_OPERATOR.wage) + " a day", t, true));
            } else if (k.kw > 0) return new Now(true, line("Selling " + k.kw + " kW, about " + Money.fmt((long) k.kw * PowerBiz.PAY) + " an hour", "Paid once a minute.", new Action[0]));
            else r = line(k.why.isEmpty() ? "The first sale comes within a minute" : k.why, k.fuel, new Action[0]);
            if (first == null) first = new Now(false, r);
        }
        return first;
    }

    private static Row line(String title, String detail, Action... a) { return new Row("power", "status", title, detail, "", List.of(a)); }

    private static String time(int ticks) { int min = ticks / 1200; return min >= 120 ? min / 60 + " h" : min + " min"; }

    /** One generator: how long its fuel lasts, and the buttons for fuel and the switch. */
    private void gen(ServerPlayer p, Claim c, BlockPos pos, List<Row> out) {
        var ow = p.server.overworld();
        List<Action> a = new ArrayList<>();
        String name = "Generator at " + pos.getX() + ", " + pos.getZ(), words;
        CompoundTag at = new CompoundTag();
        at.putString("key", TownPower.key(c)); at.putLong("pos", pos.asLong());
        if (ow.isLoaded(pos) && ow.getBlockEntity(pos) instanceof GeneratorBE be) {
            name = net.minecraft.network.chat.Component.translatable("block.indcomplex." + be.gen.type.id).getString() + " at " + pos.getX() + ", " + pos.getZ();
            words = !be.enabled ? "Switched off." : be.running ? "Running" + (be.gen.free ? "." : ", fuel for " + time(be.gen == Gen.STEAM ? Math.min(be.fuel, be.water) : be.fuel) + ".")
                    : be.gen.free ? "Waiting for sun or wind." : "Stopped: it needs fuel" + (be.gen == Gen.STEAM && !be.pump ? " and water." : ".");
            if (be.pump) words += " Water: pump installed.";
            if (!be.gen.free && be.fuel < be.gen.cap * 3L / 4) {
                PowerBiz.Fill f = PowerBiz.fill(p, c, be);
                if (f != null) {
                    CompoundTag t = at.copy();
                    t.putLong("shown", f.price());
                    t.putString("ask", "Buy " + f.n() + " " + net.indcomplex.economy.Prices.nice(net.indcomplex.economy.Prices.idOf(f.item())) + " for " + Money.fmt(f.price()) + "? It goes straight into the tank.");
                    a.add(new Action("fuel", "Refuel: " + Money.fmt(f.price()), t, true));
                } else if (be.fuel < be.gen.cap / 4) {
                    CompoundTag t = at.copy();
                    t.putString("why", "No shop you know sells its fuel today. It burns: " + be.gen.fuelText + ". Right-click it with the fuel, or put it in a chest within 5 blocks for the operator.");
                    a.add(new Action("client:why", "Refuel", t, false));
                }
            }
            if (be.gen == Gen.STEAM && !be.pump && net.indcomplex.power.TurbinePump.on()) {   // 043
                CompoundTag t = at.copy();
                t.putLong("shown", net.indcomplex.power.TurbinePump.PRICE);
                t.putString("ask", "Install a water pump for " + Money.fmt(net.indcomplex.power.TurbinePump.PRICE) + "? It keeps the boiler full for good, no buckets.");
                a.add(new Action("pump", "Water pump: " + Money.fmt(net.indcomplex.power.TurbinePump.PRICE), t, true));
            }
            a.add(new Action(be.enabled ? "genoff" : "genon", be.enabled ? "Switch off" : "Switch on", at.copy(), false));
        } else {
            var r = net.indcomplex.turnkey.power.SiteData.get(ow).gens.get(pos.asLong());
            words = r == null ? "Not loaded: it stands still until somebody is near." : r.running ? "Runs, as last seen." : "Did not run when last seen.";
        }
        a.add(show(pos));
        out.add(row("gen" + pos.asLong(), name, words, "", a));
    }

    private void station(ServerPlayer p, Claim c, List<Row> out) {
        PowerBiz d = PowerBiz.get(p.server);
        var k = d.of(c);
        out.add(row("sell" + TownPower.key(c), k.paused ? "Paused" : k.kw > 0 ? "Selling " + k.kw + " kW to the town" : "Selling power: nothing now",
                (k.paused ? "Nothing is sold and no fuel is bought. " : k.why.isEmpty() ? "" : k.why + ". ") + Money.fmt(PowerBiz.PAY) + " for a kW an hour, for what your own machines leave over. At most " + PowerBiz.MOST + " kW for one owner.", "",
                List.of(k.paused ? here(c, "sellon", "Start again", "", "", "") : here(c, "selloff", "Pause sales", "", "", ""))).asGoing(k.kw > 0));
        List<Action> a = new ArrayList<>();
        for (long b : PowerBiz.BUDGETS) if (b != k.budget) a.add(here(c, "fuelmax", b == 0 ? "Off" : "Up to " + Money.fmt(b), "to", String.valueOf(b), ""));
        boolean buyer = Roster.api.count(p.server, acc(c), StaffRole.FUEL_BUYER) > 0;
        out.add(row("fuel" + TownPower.key(c), "Buying fuel: " + (k.budget == 0 ? "off" : "up to " + Money.fmt(k.budget) + " a game day"),
                k.budget == 0 ? "The operator fills the generators from chests within 5 blocks, or press Refuel." : !buyer ? "Hire a Fuel Buyer on the Staff tab: nobody buys yet."
                        : "Bought when a tank is under a quarter. Used today: " + Money.fmt(k.spentDay == net.indcomplex.economy.Bank.day(p.server) ? k.spent : 0) + "." + (k.fuel.isEmpty() ? "" : " Last try: " + k.fuel + "."), "", a));
    }

    private static String acc(Claim c) { return net.indcomplex.manage.Away.of(c.owner, c.company() ? c.biz : ""); }

    @Override public boolean runs(ServerPlayer p, String account) { return !props(p, account).isEmpty() || Roster.api.count(p.server, account, StaffRole.POWER_OPERATOR) + Roster.api.count(p.server, account, StaffRole.FUEL_BUYER) > 0; }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        var gens = PowerGrid.gensOf(p.server.overworld());
        for (Prop x : props(p, account)) {
            CompoundTag t = x.t();
            boolean on = t.getBoolean("on"), sub = t.getBoolean("sub");
            int left = Math.max(t.getInt("free"), t.getInt("paid"));
            out.add(row(t.getString("key"), t.getString("name"), (on ? "Town power on, " + left + (left == 1 ? " day left. " : " days left. ") : "Town power off. ")
                            + Money.fmt(t.getLong("fee")) + " a day" + (sub ? ", ordered." : "."), "",
                    List.of(sub ? sure("off", "Cancel power", "key", t.getString("key")) : button("on", "Order power", "key", t.getString("key")))));
            if (PowerBiz.on()) {
                List<BlockPos> at = PowerBiz.get(p.server).on(x.claim());
                if (!at.isEmpty()) station(p, x.claim(), out);
                for (BlockPos g : at) gen(p, x.claim(), g, out);
            }
            for (var g : gens)
                if (PowerBiz.on() && PowerBiz.get(p.server).on(x.claim()).contains(g.pos())) continue;
                else if (x.claim().contains(g.pos().getX(), g.pos().getZ()))
                    out.add(row("gen" + g.pos().asLong(), "Generator at " + g.pos().getX() + ", " + g.pos().getZ(), g.running() ? "Running." : "Stopped: it needs fuel or a switch.", "", List.of(show(g.pos()))));   // 040 parity: the button also says which land it is on
        }
    }

    private static net.indcomplex.hq.Action show(net.minecraft.core.BlockPos at) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", at.getX()); t.putInt("y", at.getY()); t.putInt("z", at.getZ());
        return new net.indcomplex.hq.Action("showme", "Show me", t, false);
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        for (Prop x : props(p, account)) {
            CompoundTag t = x.t();
            if (t.getBoolean("on")) continue;
            if (PowerBiz.on() && net.indcomplex.turnkey.power.SitePower.covered(p.server.overworld(), x.claim())) continue;
            out.add(row(t.getString("key"), t.getString("name") + " has no town power", Money.fmt(t.getLong("fee")) + " a day.", "A property has no town power.",
                    t.getBoolean("sub") ? List.of() : List.of(button("on", "Order power", "key", t.getString("key")))));
        }
    }

    @Override protected void money(ServerPlayer p, String account, List<Row> out) {
        long bill = 0;
        for (Prop x : props(p, account)) if (x.t().getBoolean("sub")) bill += x.t().getLong("fee");
        if (PowerBiz.on()) for (Claim c : stations(p, account)) {   // 040 parity2
            var k = PowerBiz.get(p.server).of(c);
            out.add(row("earned" + TownPower.key(c), "Power sold: " + Money.fmt(k.sold) + " so far", "Fuel bought: " + Money.fmt(k.bought) + ". Wages are on the Staff tab.", "", List.of(show(c.center(64)))));
        }
        out.add(row("bill", "Town power bill " + Money.fmt(bill) + " a day", "Charged to the owner (or the company he pays as), as in the Town power app.", "", List.<Action>of()));
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        // 040 parity2: below
        if (List.of("sellon", "selloff", "fuelmax", "fuel", "pump", "genon", "genoff").contains(action)) {
            Claim c = stations(p, account).stream().filter(x -> TownPower.key(x).equals(args.getString("key"))).findFirst().orElse(null);
            if (c == null) return Outcome.no("That property is not yours.");
            PowerBiz d = PowerBiz.get(p.server);
            var k = d.of(c);
            d.setDirty();
            BlockPos pos = BlockPos.of(args.getLong("pos"));
            if (args.contains("pos") && !d.on(c).contains(pos)) return Outcome.no("That generator is gone.");
            switch (action) {
                case "sellon", "selloff" -> { k.paused = action.equals("selloff"); k.kw = 0; k.why = ""; return Outcome.yes(k.paused ? "Paused. Nothing is sold and no fuel is bought." : "Selling again within a minute."); }
                case "fuelmax" -> {
                    for (long b : PowerBiz.BUDGETS) if (String.valueOf(b).equals(args.getString("to"))) { k.budget = b; k.fuel = ""; return Outcome.yes(b == 0 ? "No fuel is bought by itself." : "Fuel is bought for up to " + Money.fmt(b) + " a game day."); }
                    return Outcome.no("No such amount.");
                }
                case "pump" -> {
                    p.server.overworld().getChunk(pos);
                    String why = net.indcomplex.power.TurbinePump.install(p, p.server.overworld(), pos, false, args.getLong("shown"));
                    return why.isEmpty() ? Outcome.yes("Water pump installed. The boiler stays full.") : Outcome.no(why);
                }
                case "fuel" -> { String why = PowerBiz.refill(p, c, pos, args.getLong("shown")); return why == null ? Outcome.yes("Refuelled.") : Outcome.no(why); }
                default -> { String why = PowerBiz.turn(p, c, pos, action.equals("genon")); return why == null ? Outcome.yes(action.equals("genon") ? "Switched on." : "Switched off. It burns no fuel now.") : Outcome.no(why); }
            }
        }
        if (!action.equals("on") && !action.equals("off")) return super.press(p, account, action, args);
        for (Prop x : props(p, account)) {
            if (!x.t().getString("key").equals(args.getString("key"))) continue;
            TownPower.setSubscribed(p, args.getString("key"), action.equals("on"));
            return Outcome.yes(action.equals("on") ? "Town power ordered." : "Town power cancelled. It runs until the paid day ends.");
        }
        return Outcome.no("That property is not yours.");
    }
}
