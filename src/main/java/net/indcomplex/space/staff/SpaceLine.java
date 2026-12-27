/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.staff;

import net.indcomplex.business.BizData;
import net.indcomplex.economy.Bank;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Line;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.space.*;
import net.indcomplex.space.contracts.Payouts;
import net.indcomplex.space.site.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

final class SpaceLine implements Line {
    private static final StaffRole[] ROLES = {StaffRole.LAUNCH_DIRECTOR, StaffRole.PAD_CREW, StaffRole.FLIGHT_CONTROLLER};

    static int wanted(StaffRole r) { return r == StaffRole.PAD_CREW ? SpaceCrew.PAD_NEEDED : 1; }

    @Override public String id() { return "space"; }
    @Override public String label() { return "Space"; }
    @Override public boolean on() { return SpaceCrew.on(); }

    @Override public boolean runs(ServerPlayer p, String account) {
        SpaceData d = SpaceData.get(p.server);
        return !d.broken() && (!SpaceCrew.mounts(d, account).isEmpty() || !d.vehiclesOf(account).isEmpty() || SpaceCrew.anyStaff(p.server, account));
    }

    private static String money(long n) { return "$" + String.format("%,d", n); }

    private static CompoundTag at(BlockPos pos) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", pos.getX()); t.putInt("y", pos.getY()); t.putInt("z", pos.getZ());
        return t;
    }
    private static Action act(String id, String label, CompoundTag args) { return new Action(id, label, args, false); }
    private static Action ask(String id, String label, CompoundTag args) { return new Action(id, label, args, true); }
    private static Row row(String key, String title, String detail, String alert, Action... actions) {
        return new Row("", key, title, detail, alert, List.of(actions));
    }
    private static String where(BlockPos p) { return "Launch Mount at " + p.getX() + ", " + p.getZ(); }

    private static String job(CompoundTag o) {
        String kind = o.getString("kind");
        return o.getString("customer") + ": " + (Big.HEAVY.equals(kind) ? "Heavy deploy" : "own".equals(kind) ? "your own satellite" : net.indcomplex.moon2.Kinds.crew(kind) || net.indcomplex.moon2.Kinds.moon(kind) ? net.indcomplex.moon2.Kinds.words(kind) : kind + " satellite");
    }

    @Override public List<Row> rows(ServerPlayer p, String account, Page page) {
        List<Row> out = new ArrayList<>();
        SpaceData d = SpaceData.get(p.server);
        if (d.broken() || !OwnerKey.isMember(account, p.getUUID())) return out;
        switch (page) {
            case JOBS -> jobs(p, d, account, out);
            case NEEDS -> needs(p, d, account, out);
            case STAFF -> staff(p, d, account, out);
            case MONEY -> money(p, d, account, out);
        }
        if (!decides(p.server, account, p.getUUID())) out.replaceAll(r -> r.withActions(r.actions().stream().filter(x -> x.id().equals("showme")).toList()));
        return out;
    }

    private void jobs(ServerPlayer p, SpaceData d, String account, List<Row> out) {
        MinecraftServer s = p.server;
        boolean auto = SpaceCrew.auto(d, account);
        if (SpaceCrew.count(s, account, StaffRole.LAUNCH_DIRECTOR) > 0) out.add(row("auto", "Automatic launches: " + (auto ? "on" : "off"),
                auto ? "Your Launch Director takes launch jobs himself. The Office switch 'Automatic: off' stops this too." : "Launch jobs wait for you to press Accept.", "", act("auto", auto ? "Turn off" : "Turn on", new CompoundTag())));
        CompoundTag a = Payouts.acceptedJob(d, account);
        if (a != null) {
            boolean self = a.getBoolean("self"), crew = SpaceCrew.anyStaff(s, account) && SpaceCrew.fullCrew(s, account);
            int days = Payouts.daysLeft(s, a);
            String who = self ? "You fly it yourself." : crew ? "The crew works on it." : "Nobody is on it: hire the whole launch crew, or fly it yourself.";
            // "staff" and "myself" read as a job nobody is on; "resume" and "self" are the same buttons on a job somebody has
            List<Action> buttons = new ArrayList<>();
            if (self) buttons.add(act("resume", "Crew does it", new CompoundTag()));
            else if (crew) buttons.add(act("self", "I fly it", new CompoundTag()));
            else { buttons.add(act("staff", "Crew does it", new CompoundTag())); buttons.add(act("myself", "I fly it", new CompoundTag())); }
            buttons.add(ask("cancel", "Cancel", new CompoundTag()));
            out.add(new Row("", "job", job(a), (a.getLong("pay") > 0 ? "Pays " + money(a.getLong("pay")) + ". " : "No pay. ")
                    + (days < 0 ? "" : days + (days == 1 ? " game day left. " : " game days left. ")) + who, "", buttons).asGoing(!self && crew));
        } else {
            for (Tag t : SpaceApi.money.offers(p, account)) {
                CompoundTag o = (CompoundTag) t;
                if (o.getLong("fee") <= 0 || o.contains("no")) continue;
                CompoundTag args = new CompoundTag();
                args.putInt("id", o.getInt("id"));
                out.add(row("offer" + o.getInt("id"), job(o), "Pays " + money(o.getLong("pay")) + ", costs about " + money(o.getLong("cost")) + (o.getLong("staff") > 0 ? " with the crew's share" : "") + ", you keep " + money(o.getLong("keep")) + ". " + o.getString("supply"), "", act("accept", "Accept", args)));
            }
        }
        for (BlockPos mount : SpaceCrew.mounts(d, account)) {
            boolean held = SpaceCrew.held(d, mount);
            CompoundTag mine = a == null || a.getBoolean("self") ? null : a;
            boolean loaded = SiteStock.loaded(s.overworld(), mount);
            SpaceCrew.Step step = loaded ? SpaceCrew.plan(p, d, mount, account, mine, SiteStock.at(s.overworld(), mount, account))
                    : SpaceCrew.Step.idle(Kits.HERON, SpaceCrew.UNLOADED);
            String say = held ? "The crew leaves this mount alone until you press Crew does it." : !step.say().isEmpty() ? step.say() : step.problem();
            Action show = act("showme", "Show me", at(mount));
            out.add(held ? row("mount" + mount.asLong(), where(mount), say, "", act("resume", "Crew does it", at(mount)), show)
                    : row("mount" + mount.asLong(), where(mount), say, mine != null ? step.problem() : "", show).asGoing(!step.act().isEmpty() && SpaceCrew.anyStaff(s, account)));
        }
    }

    private void needs(ServerPlayer p, SpaceData d, String account, List<Row> out) {
        MinecraftServer s = p.server;
        if (SpaceCrew.mounts(d, account).isEmpty()) return;
        boolean any = SpaceCrew.anyStaff(s, account);
        for (StaffRole r : ROLES) {
            int short_ = wanted(r) - SpaceCrew.count(s, account, r);
            if (short_ <= 0) continue;
            CompoundTag args = new CompoundTag();
            args.putString("role", r.name());
            out.add(row("hire" + r.name(), short_ + " " + r.title, money(r.wage) + " a game day each. Without the whole crew the launch work stays with you.",
                    any ? "The launch crew is not complete." : "", act("hire", "Hire " + r.title, args)));
        }
        String note = SpaceCrew.note(d, account);
        if (any && !note.isEmpty()) out.add(row("note", "Launch crew", note, note));
        CompoundTag a = Payouts.acceptedJob(d, account);
        String payer = OwnerKey.isBiz(account) ? "the company" : "you";
        boolean padCrew = SpaceCrew.count(s, account, StaffRole.PAD_CREW) >= SpaceCrew.PAD_NEEDED;
        for (BlockPos mount : SpaceCrew.mounts(d, account)) {
            if (!SiteStock.loaded(s.overworld(), mount)) { out.add(row("far" + mount.asLong(), where(mount), SpaceCrew.UNLOADED, "", act("showme", "Show me", at(mount)))); continue; }
            SiteStock stock = SiteStock.at(s.overworld(), mount, account);
            SpaceCrew.Step step = SpaceCrew.plan(p, d, mount, account, a, stock);
            Action show = act("showme", "Show me", at(mount));
            if (!step.problem().isEmpty()) out.add(row("problem" + mount.asLong(), where(mount), step.problem(), step.problem(), show));
            for (SpaceCrew.Want w : step.wants()) {
                String title = w.n() + " " + Assembly.itemName(w.id());
                long supply = w.price() > 0 || !padCrew ? 0 : SpaceCrew.supplyPrice(w.id()) * w.n();
                if (supply > 0) {
                    CompoundTag args = at(mount);
                    args.putString("id", w.id()); args.putInt("n", w.n()); args.putLong("price", supply);
                    out.add(row("sup" + mount.asLong() + w.id() + w.stage(), title, money(supply) + " from the pad crew's suppliers, into the chests by the " + where(mount) + ".",
                            "", ask("supply", "Buy for " + money(supply) + " (paid by " + payer + ")", args)));
                } else if (w.price() > 0) {
                    CompoundTag args = at(mount);
                    args.putString("id", w.id()); args.putString("s", w.stage()); args.putString("type", step.type());
                    args.putLong("price", w.price());
                    out.add(row("buy" + mount.asLong() + w.id() + w.stage(), title, money(w.price()) + " from Atlas Aerospace. " + where(mount) + ".",
                            "", ask("buy", "Buy for " + money(w.price()) + " (paid by " + payer + ")", args)));
                } else out.add(row("want" + mount.asLong() + w.id() + w.stage(), title, "Not sold by order: make it and put it in a chest by the " + where(mount) + ".", "", show));
            }
        }
    }

    private void staff(ServerPlayer p, SpaceData d, String account, List<Row> out) {
        MinecraftServer s = p.server;
        if (SpaceCrew.mounts(d, account).isEmpty() && !SpaceCrew.anyStaff(s, account)) return;
        for (StaffRole r : ROLES) {
            int n = SpaceCrew.count(s, account, r);
            String does = r == StaffRole.LAUNCH_DIRECTOR ? "Takes launch jobs and picks the mount."
                    : r == StaffRole.PAD_CREW ? "Orders parts, builds, services, fuels and test fires from the chests by the mount."
                    : "Gives the go, stops a countdown and brings the ship home.";
            CompoundTag args = new CompoundTag();
            args.putString("role", r.name());
            List<Action> actions = new ArrayList<>();
            if (n < wanted(r)) actions.add(act("hire", "Hire", args));
            if (n > 0) actions.add(ask("fire", "Fire", args));
            out.add(new Row("", "role" + r.name(), r.title + ": " + n + " of " + wanted(r), money(r.wage) + " a game day each. " + does, "", actions));
        }
        out.add(row("share", "Share of each launch fee", "The crew takes " + SpaceShares.CREW_PERCENT + "% of the fee of a job it worked on; a Manager who accepted it takes "
                + SpaceShares.MANAGER_PERCENT + "% if a Manager was hired when it was accepted. Parts and propellant are bought within the daily spending limit.", ""));
    }

    private void money(ServerPlayer p, SpaceData d, String account, List<Row> out) {
        MinecraftServer s = p.server;
        CompoundTag a = Payouts.acceptedJob(d, account);
        if (a != null && a.getLong("pay") > 0) {
            long cut = SpaceShares.of(s, account, a);
            out.add(row("next", "Next launch pays " + money(a.getLong("pay")), cut > 0 ? "Of that the staff take " + money(cut) + "." : "No staff share.", ""));
        }
        long waiting = Payouts.waiting(d, account);
        if (waiting > 0) out.add(row("held", "Pay waiting: " + money(waiting), "It follows within the hourly limit while a member is online.", ""));
        long due = SpaceCrew.bag(d, "share").getLong(account);
        if (due > 0) out.add(row("due", "Staff share still to come out: " + money(due), "Taken as the waiting pay arrives.", ""));
        int i = 0;
        for (String line : Payouts.summaryLines(s, account)) out.add(row("sum" + i++, "Space", line, ""));
    }

    /** Owner or partner: an employee of a company may look and buy, not accept, hire or order the crew about. */
    static boolean decides(MinecraftServer s, String account, java.util.UUID who) {
        if (!OwnerKey.isMember(account, who)) return false;
        if (!OwnerKey.isBiz(account)) return true;
        BizData.Biz b = BizData.get(s).biz.get(OwnerKey.bizId(account));
        return b != null && b.role(who) >= BizData.PARTNER;
    }

    private static BlockPos pos(CompoundTag args) { return new BlockPos(args.getInt("x"), args.getInt("y"), args.getInt("z")); }

    private static StaffRole role(String name) {
        for (StaffRole r : ROLES) if (r.name().equals(name)) return r;
        return null;
    }

    @Override public Outcome act(ServerPlayer p, String account, String action, CompoundTag args) {
        SpaceData d = SpaceData.get(p.server);
        if (d.broken()) return Outcome.no("The space records could not be read, so nothing can be changed.");
        if (!OwnerKey.isMember(account, p.getUUID())) return Outcome.no("This belongs to " + OwnerKey.name(p.server, account) + ".");
        boolean mount = args.contains("x") && SpaceCrew.mounts(d, account).contains(pos(args));
        if (action.equals("showme")) {
            if (!mount) return Outcome.no("That mount is gone.");
            BlockPos at = pos(args);
            return Outcome.yes("The Launch Mount is at " + at.getX() + ", " + at.getY() + ", " + at.getZ() + ".");
        }
        if (!decides(p.server, account, p.getUUID())) return Outcome.no("Only the owner or a partner can do that.");
        // bought by and paid for the account whose page is open, whatever the presser is paying as
        if (action.equals("buy")) return mount ? net.indcomplex.manage.Crew.as(p, account, () -> buy(p, d, account, args)) : Outcome.no("That mount is gone.");
        if (action.equals("supply")) return mount ? net.indcomplex.manage.Crew.as(p, account, () -> supply(p, account, args)) : Outcome.no("That mount is gone.");
        CompoundTag a = Payouts.acceptedJob(d, account);
        switch (action) {
            case "accept" -> {
                String no = SpaceApi.money.accept(p, account, args.getInt("id"));
                return no.isEmpty() ? Outcome.yes("Job accepted.") : Outcome.no(no);
            }
            case "cancel" -> {
                String no = Payouts.giveUp(p, account);
                return no.isEmpty() ? Outcome.yes("Job given up.") : Outcome.no(no);
            }
            case "staff", "resume" -> {
                if (!SpaceCrew.anyStaff(p.server, account)) return Outcome.no("Nobody is hired yet: hire the launch crew on the Staff page.");
                for (BlockPos at : SpaceCrew.mounts(d, account)) if (!args.contains("x") || at.equals(pos(args))) SpaceCrew.hold(d, at, false);
                if (a != null && !args.contains("x")) a.remove("self");
                d.changed();
                return Outcome.yes("The crew takes it from here.");
            }
            case "myself", "self" -> {
                if (a == null) return Outcome.no("There is no job.");
                a.putBoolean("self", true);
                d.changed();
                return Outcome.yes("The crew stays off this job.");
            }
            case "auto" -> {
                SpaceCrew.setAuto(d, account, !SpaceCrew.auto(d, account));
                return Outcome.yes("Automatic is " + (SpaceCrew.auto(d, account) ? "on." : "off."));
            }
            case "hire", "fire" -> {
                StaffRole r = role(args.getString("role"));
                if (r == null) return Outcome.no("There is no such job here.");
                String no = action.equals("hire") ? Roster.api.hire(p, account, r) : Roster.api.fire(p, account, r);
                return no == null ? Outcome.yes(r.title + (action.equals("hire") ? " hired." : " let go.")) : Outcome.no(no);
            }
            default -> { return Outcome.no("That button does nothing here."); }
        }
    }

    private Outcome supply(ServerPlayer p, String account, CompoundTag args) {
        BlockPos at = pos(args);
        String id = args.getString("id");
        int n = args.getInt("n");
        if (!SiteStock.loaded(p.server.overworld(), at)) return Outcome.no(SpaceCrew.UNLOADED);
        if (SpaceCrew.count(p.server, account, StaffRole.PAD_CREW) < SpaceCrew.PAD_NEEDED) return Outcome.no("Hire the pad crew first.");
        if (n < 1 || n > 64 || SpaceCrew.supplyPrice(id) <= 0 || SpaceCrew.supplyPrice(id) * n != args.getLong("price")) return Outcome.no("That is no longer needed at this price.");
        Hands hands = new Hands(p.server, p.getInventory(), (amount, why) -> Bank.charge(p, amount, why));
        List<SpaceCrew.Want> want = List.of(new SpaceCrew.Want(id, n, args.getLong("price"), "kit"));
        String no = SpaceCrew.supply(hands, SiteStock.at(p.server.overworld(), at, account), want);
        return no.isEmpty() ? Outcome.yes("Bought into the chests: " + SpaceCrew.words(want) + ".") : Outcome.no(no);
    }

    /** The mount screen's Order button (or the propellant), from anywhere: the presser pays, at the price shown. */
    private Outcome buy(ServerPlayer p, SpaceData d, String account, CompoundTag args) {
        BlockPos at = pos(args);
        if (d.activeFlightAt(at) != null) return Outcome.no("Not during a countdown or flight.");
        String id = args.getString("id"), stage = args.getString("s"), type = args.getString("type");
        Hands hands = new Hands(p.server, p.getInventory(), (amount, why) -> Bank.charge(p, amount, why));
        if (stage.equals("fuel")) {
            Vehicle v = Assembly.find(d, at, account);
            List<SpaceCrew.Want> wants = v == null ? List.of() : SpaceCrew.missingFuel(v).stream().filter(w -> w.id().equals(id) && w.price() == args.getLong("price")).toList();
            if (wants.isEmpty()) return Outcome.no("That is no longer needed at this price.");
            String no = SpaceCrew.buyFuel(hands, d, v, wants);
            return no.isEmpty() ? Outcome.yes("Bought and loaded " + SpaceCrew.words(wants) + ".") : Outcome.no("You can't afford it.");
        }
        CompoundTag a = Payouts.acceptedJob(d, account);
        for (SpaceCrew.Want w : SpaceCrew.missingParts(p.server, d, at, account, type, a)) {
            if (!w.id().equals(id) || !w.stage().equals(stage)) continue;
            if (w.price() != args.getLong("price")) break;
            String said = CrewDoor.run(hands, at, account, type, "order", id, stage);
            return said.startsWith("Atlas Aerospace fitted") ? Outcome.yes(said) : Outcome.no(said);
        }
        return Outcome.no("That is no longer needed at this price.");
    }
}
