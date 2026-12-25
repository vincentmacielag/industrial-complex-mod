/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage;

import net.indcomplex.economy.Money;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Line;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

public abstract class StaffLine implements Line {
    private final String id, label;

    protected StaffLine(String id, String label) { this.id = id; this.label = label; }

    @Override public String id() { return id; }
    @Override public String label() { return label; }
    @Override public boolean on() { return Crew.on(); }

    /** The jobs this line hires. */
    protected List<StaffRole> roles() { return List.of(); }
    protected abstract void jobs(ServerPlayer p, String account, List<Row> out);
    protected void needs(ServerPlayer p, String account, List<Row> out) {}
    protected void money(ServerPlayer p, String account, List<Row> out) {}
    /** Everything but hire and fire. Rights are already checked (owner or partner). */
    protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) { return Outcome.no("That button does nothing here."); }
    /** One action of the staff, or nothing. boss is online. True = something was done. */
    public boolean work(ServerPlayer boss, String account) { return false; }
    /** Timers of running jobs: ticks of work since the last round. */
    public void timers(ServerPlayer boss, String account, long ticks) {}

    /** Does this work go on with a manager while the owner is away? */
    public boolean away() { return true; }

    /** The line's own people, under the Staff page's hire rows. */
    protected void staff(ServerPlayer p, String account, List<Row> out) {}

    @Override public List<Row> rows(ServerPlayer p, String account, Page page) {
        List<Row> out = new ArrayList<>();
        int rank = Crew.role(p.server, account, p.getUUID());
        if (rank < 0) return out;
        switch (page) {
            case JOBS -> jobs(p, account, out);
            case NEEDS -> needs(p, account, out);
            case MONEY -> money(p, account, out);
            case STAFF -> {
                for (StaffRole r : roles()) {
                    int n = Roster.api.count(p.server, account, r);
                    CompoundTag t = new CompoundTag();
                    t.putString("role", r.name());
                    List<Action> a = new ArrayList<>();
                    if (n < Crew.max(r)) a.add(new Action("hire", "Hire", t, true));
                    if (n > 0) a.add(new Action("fire", "Fire", t, true));
                    String does = r != StaffRole.MANAGER ? "" : n > 0
                            ? ". While you are away he runs things at " + Math.round(AwayCap.base() * 100) + "% speed; all wages are double per work done"
                            : ". Without a Manager everything stops when you leave. With one it runs at " + Math.round(AwayCap.base() * 100) + "% speed, at double wages per work done";
                    out.add(row("staff:" + r.name(), r.title + (n > 0 ? "  x" + n : ""), Money.fmt(r.wage) + " per game day each, starts at once" + does, "", a));
                }
                staff(p, account, out);
            }
        }
        // an employee looks, only the owner or a partner orders: no buttons that would only be refused
        if (rank < net.indcomplex.business.BizData.PARTNER) out.replaceAll(r -> r.withActions(r.actions().stream().filter(x -> x.id().equals("showme")).toList()));
        return out;
    }

    @Override public Outcome act(ServerPlayer p, String account, String action, CompoundTag args) {
        if (!on()) return Outcome.no("Staff are switched off on this server.");
        if (Crew.role(p.server, account, p.getUUID()) < net.indcomplex.business.BizData.PARTNER) return Outcome.no("Only the owner or a partner can do that.");
        if ((action.equals("hire") || action.equals("fire")) && args.contains("role")) {   // a line's own Fire button (miner, welder) has no role
            StaffRole r = null;
            for (StaffRole x : roles()) if (x.name().equals(args.getString("role"))) r = x;
            if (r == null) return Outcome.no("No such job here.");
            String why = action.equals("hire") ? Roster.api.hire(p, account, r) : Roster.api.fire(p, account, r);
            if (why != null) return Outcome.no(why);
            return Outcome.yes(action.equals("hire") ? r.title + " hired. " + Money.fmt(r.wage) + " per game day." : r.title + " let go.");
        }
        return press(p, account, action, args);
    }

    protected Row row(String key, String title, String detail, String alert, List<Action> actions) {
        return new Row(id, key, title, detail, alert, actions);
    }

    protected static Action button(String action, String label, String arg, Object value) {
        CompoundTag t = new CompoundTag();
        if (value instanceof Integer i) t.putInt(arg, i); else t.putString(arg, String.valueOf(value));
        return new Action(action, label, t, false);
    }

    /** The same, but the screen asks "sure?" first. */
    protected static Action sure(String action, String label, String arg, Object value) {
        Action a = button(action, label, arg, value);
        return new Action(a.id(), a.label(), a.args(), true);
    }
}
