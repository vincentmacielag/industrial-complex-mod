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
import net.indcomplex.power.PowerGrid;
import net.indcomplex.power.TownPower;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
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
        List<Claim> claims = PropertyData.get(p.server.overworld()).ownedBy(p.getUUID()).stream().filter(c -> (c.biz == null ? "" : c.biz).equals(biz)).toList();
        if (claims.isEmpty()) return List.of();
        List<Prop> out = new ArrayList<>();
        for (Tag x : TownPower.snapshot(p).getList("props", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            for (Claim c : claims) if (TownPower.key(c).equals(t.getString("key"))) { out.add(new Prop(t, c)); break; }
        }
        return out;
    }

    @Override public boolean runs(ServerPlayer p, String account) { return !props(p, account).isEmpty(); }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        var gens = PowerGrid.gensOf(p.server.overworld());
        for (Prop x : props(p, account)) {
            CompoundTag t = x.t();
            boolean on = t.getBoolean("on"), sub = t.getBoolean("sub");
            int left = Math.max(t.getInt("free"), t.getInt("paid"));
            out.add(row(t.getString("key"), t.getString("name"), (on ? "Town power on, " + left + (left == 1 ? " day left. " : " days left. ") : "Town power off. ")
                            + Money.fmt(t.getLong("fee")) + " a day" + (sub ? ", ordered." : "."), "",
                    List.of(sub ? sure("off", "Cancel power", "key", t.getString("key")) : button("on", "Order power", "key", t.getString("key")))));
            for (var g : gens)
                if (x.claim().contains(g.pos().getX(), g.pos().getZ()))
                    out.add(row("gen" + g.pos().asLong(), "Generator at " + g.pos().getX() + ", " + g.pos().getZ(), g.running() ? "Running." : "Stopped: it needs fuel or a switch.", "", List.of()));
        }
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        for (Prop x : props(p, account)) {
            CompoundTag t = x.t();
            if (t.getBoolean("on")) continue;
            out.add(row(t.getString("key"), t.getString("name") + " has no town power", Money.fmt(t.getLong("fee")) + " a day.", "A property has no town power.",
                    t.getBoolean("sub") ? List.of() : List.of(button("on", "Order power", "key", t.getString("key")))));
        }
    }

    @Override protected void money(ServerPlayer p, String account, List<Row> out) {
        long bill = 0;
        for (Prop x : props(p, account)) if (x.t().getBoolean("sub")) bill += x.t().getLong("fee");
        out.add(row("bill", "Town power bill " + Money.fmt(bill) + " a day", "Charged to the owner (or the company he pays as), as in the Town power app.", "", List.<Action>of()));
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        if (!action.equals("on") && !action.equals("off")) return super.press(p, account, action, args);
        for (Prop x : props(p, account)) {
            if (!x.t().getString("key").equals(args.getString("key"))) continue;
            TownPower.setSubscribed(p, args.getString("key"), action.equals("on"));
            return Outcome.yes(action.equals("on") ? "Town power ordered." : "Town power cancelled. It runs until the paid day ends.");
        }
        return Outcome.no("That property is not yours.");
    }
}
