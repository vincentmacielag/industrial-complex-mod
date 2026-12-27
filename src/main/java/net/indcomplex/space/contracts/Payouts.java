/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.contracts;

import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.defense.Perks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Money;
import net.indcomplex.space.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** Flight events to money, and everything that has to wait until somebody is online. All state is in SpaceData bags. */
public final class Payouts {
    private Payouts() {}
    static final String BAG_PENDING = "pending";
    /** Flight.extra: the satellite item that flew. */
    static final String SAT_KEY = "moneySat";

    static boolean on() { return Space.enabled() && Lanes.on("space"); }

    // ------------------------------------------------------------------ flight events

    static void event(MinecraftServer s, Flight f, String event) {
        if (f.vehicleIds.isEmpty()) return;   // a test flight from the dev command: no pay, no firsts
        SpaceData d = SpaceData.get(s);
        if (d.broken()) return;
        boolean orbit = Profiles.ORBIT.equals(f.profile);
        if (Big.isProfile(f.profile)) {
            boolean up = Big.ASCENT.equals(f.profile);
            switch (event) {
                case "ignition" -> { if (up) attach(d, f); }
                case "deploy" -> { if (up) deploy(s, d, f); }
                case "ascent_fail", "ship_lost" -> { if (up) failed(s, d, f); }
                case "done" -> { if (up) report(d, f); }
                default -> {}
            }
            return;
        }
        switch (event) {
            case "ignition" -> { if (orbit) ignition(s, d, f); }
            case "liftoff" -> { if (orbit) capsule(s, d, f); }
            case "deploy" -> { if (orbit) deploy(s, d, f); }
            case "ascent_fail" -> { if (orbit) failed(s, d, f); }
            case "booster_down" -> { if (orbit) landed(s, d, f); else first(s, d, f, "hop", "flew its first rocket hop"); }
            case "done" -> report(d, f);
            default -> {}
        }
    }

    private static void attach(SpaceData d, Flight f) {
        CompoundTag a = Offers.accepted(d.bag(SpaceData.BAG_OFFERS), f.owner);
        f.offerId = a != null && Offers.isHeavy(a) ? a.getInt("id") : 0;
        d.changed();
    }
    /** A Heavy job is flown by a stack and by nothing else; every other job never by a stack. */
    private static boolean suits(CompoundTag offer, Flight f) {
        String kind = offer.getString("kind");
        if (net.indcomplex.moon2.Kinds.moon(kind) || net.indcomplex.moon2.Kinds.ARGOSY_ORBIT.equals(kind) || net.indcomplex.moon2.Kinds.CREW_ORBIT.equals(kind) && !f.reveal.getBoolean("capsule")) return false;
        return Offers.isHeavy(offer) == Big.ASCENT.equals(f.profile);
    }

    /** Money for something that is not a launch: it waits with the space pay, under the same hourly limit. */
    public static void award(MinecraftServer s, String owner, long amount) {
        SpaceData d = SpaceData.get(s);
        if (d.broken() || amount <= 0) return;
        Ledger.add(d.bag(SpaceData.BAG_OWED), owner, amount);
        d.changed();
        pay(s, d);
    }
    /** The accepted cargo job's pod goes aboard a cargo flight: from now it neither lapses nor can be given up. */
    public static boolean board(MinecraftServer s, String owner) {
        SpaceData d = SpaceData.get(s);
        CompoundTag a = d.broken() ? null : Offers.accepted(d.bag(SpaceData.BAG_OFFERS), owner);
        if (a == null || !net.indcomplex.moon2.Kinds.MOON_CARGO.equals(a.getString("kind")) || a.getBoolean("flying")) return false;
        a.putBoolean("flying", true);
        d.changed();
        return true;
    }
    /** A Moon job is done: paid once, because the job leaves the list before the money is booked. */
    public static boolean moonJob(MinecraftServer s, String owner, String kind) {
        SpaceData d = SpaceData.get(s);
        CompoundTag a = d.broken() ? null : Offers.accepted(d.bag(SpaceData.BAG_OFFERS), owner);
        if (a == null || !kind.equals(a.getString("kind"))) return false;
        CompoundTag job = a.copy();
        Offers.remove(d.bag(SpaceData.BAG_OFFERS), owner, job.getInt("id"));
        Ledger.add(d.bag(SpaceData.BAG_OWED), owner, job.getLong("pay"));
        net.indcomplex.space.staff.SpaceShares.book(d, owner, job);
        boolean orbit = net.indcomplex.moon2.Kinds.crewOrbit(kind);   // an Argosy crew's orbit job
        standing(d, job.getUUID("by"), job.getString("nation"), 2, orbit ? "astronauts flown to orbit" : "Moon job done");
        tell(s, owner, (orbit ? "Astronauts delivered to orbit for the " : "Moon job done for the ") + job.getString("customer") + ": " + Money.fmt(job.getLong("pay")) + " earned.");
        d.changed();
        pay(s, d);
        return true;
    }

    /** An Argosy reached orbit with people aboard: its own crew job, or a Heron's that was taken before. Called once a flight (Trip.crewFlew). */
    public static void argosyOrbit(MinecraftServer s, Flight f) {
        if (f.paid || !moonJob(s, f.owner, net.indcomplex.moon2.Kinds.ARGOSY_ORBIT) && !moonJob(s, f.owner, net.indcomplex.moon2.Kinds.CREW_ORBIT)) return;
        f.paid = true;
        f.extra.putBoolean("crewPaid", true);
    }
    public static boolean moonLanding(MinecraftServer s, String owner, int jobId, boolean argosy) {
        SpaceData d = SpaceData.get(s);
        CompoundTag a = d.broken() || jobId == 0 ? null : Offers.accepted(d.bag(SpaceData.BAG_OFFERS), owner);
        if (a == null || a.getInt("id") != jobId) return false;
        String kind = a.getString("kind");
        return net.indcomplex.moon2.Kinds.crewMoon(kind) && (argosy || !net.indcomplex.moon2.Kinds.ARGOSY_MOON.equals(kind)) && moonJob(s, owner, kind);
    }

    /** An offer or job as the screens show it: with "cost" (what flying it uses up, and "staff", the hired crew's share, in it), "keep" (pay less cost) and "group" (its rocket). */
    public static CompoundTag view(MinecraftServer s, String owner, UUID who, CompoundTag offer) {
        CompoundTag e = offer.copy();
        long moon = Offers.moonLoad(net.indcomplex.space.crew.Trip.oxygenNeed(s, who), net.indcomplex.space.crew.Trip.methaneNeed(s, who));
        long staff = net.indcomplex.space.staff.SpaceShares.of(s, owner, offer);
        long cost = Offers.cost(offer, moon, net.indcomplex.moonbase.Base.fee(s, owner)) + staff;
        e.putLong("staff", staff);
        e.putLong("cost", cost);
        e.putLong("keep", offer.getLong("pay") - cost);
        e.putString("group", net.indcomplex.moon2.Kinds.group(offer.getString("kind")));
        return e;
    }

    /** A capsule taken off the gantry before the rocket has left the ground does not fly, so its crew job is not flown either. */
    private static void capsule(MinecraftServer s, SpaceData d, Flight f) {
        if (!f.reveal.getBoolean("capsule") || net.indcomplex.moon2.Capsules.fitted(s, f.mountPos, f.owner)) return;
        f.reveal.putBoolean("capsule", false);
        d.changed();
    }

    /** Fired before liftoff, while the upper stage (with its satellite) is still on the rocket's record. */
    private static void ignition(MinecraftServer s, SpaceData d, Flight f) {
        capsule(s, d, f);
        for (UUID id : f.vehicleIds) {
            Vehicle v = d.vehicles.get(id);
            if (v != null) { String sat = satItem(v); f.extra.putString(SAT_KEY, sat); f.reveal.putString("sat", sat.substring(sat.indexOf(':') + 1)); }   // 043: which one is seen flying
        }
        d.changed();
    }

    /** The satellite ITEM stacked on this rocket, "" if none. One bought from Atlas is not an item. */
    static String satItem(Vehicle v) {
        String sat = "";
        for (Tag t : v.upper) {
            String id = ((CompoundTag) t).getString("id");
            for (String k : Offers.SATS) if (k.equals(id)) sat = id;
        }
        return sat;
    }

    /**
     * The one place pay is earned. Marks the flight paid and the job used before anything is added to the waiting pay,
     * all in the same saved data. Returns the job as it was, or null if this flight earns nothing (any more).
     */
    static CompoundTag settle(CompoundTag offers, CompoundTag owed, Flight f) {
        if (f.paid || f.offerId == 0) return null;
        CompoundTag a = Offers.find(offers, f.owner, f.offerId);
        if (a == null || !Offers.ACCEPTED.equals(a.getString("state")) || !suits(a, f)) return null;
        f.paid = true;
        CompoundTag was = a.copy();
        Offers.remove(offers, f.owner, f.offerId);
        Ledger.add(owed, f.owner, was.getLong("pay"));
        return was;
    }

    private static void deploy(MinecraftServer s, SpaceData d, Flight f) {
        CompoundTag job = settle(d.bag(SpaceData.BAG_OFFERS), d.bag(SpaceData.BAG_OWED), f);
        boolean crewed = job != null && net.indcomplex.moon2.Kinds.CREW_ORBIT.equals(job.getString("kind"));
        if (!crewed && !f.reveal.getBoolean("capsule")) first(s, d, f, "orbit", "put its first satellite in orbit");
        if (job == null) return;
        net.indcomplex.space.staff.SpaceShares.book(d, f.owner, job);
        String kind = job.getString("kind"), sat = f.extra.getString(SAT_KEY);
        if (crewed) {
            standing(d, job.getUUID("by"), job.getString("nation"), 2, "astronauts flown to orbit");
            tell(s, f.owner, "Astronauts delivered to orbit for the " + job.getString("customer") + ": " + Money.fmt(job.getLong("pay")) + " earned.");
            net.indcomplex.moon2.Firsts.crewInOrbit(s, f.owner, f.launcher);
        } else if (Offers.OWN.equals(kind)) {
            if (sat.equals(job.getString("sat"))) own(s, d, f, sat);
            else tell(s, f.owner, "The satellite was supplied by Atlas Aerospace, so it gives no bonus and fills no order of yours; next time carry one you made or bought as an item.");
        } else {
            standing(d, job.getUUID("by"), job.getString("nation"), 2, "satellite delivered");
            satellite(s, d, f, kind, job.getString("customer"));
            tell(s, f.owner, "Satellite deployed for the " + job.getString("customer") + ": " + Money.fmt(job.getLong("pay")) + " earned.");
        }
        d.changed();
        pay(s, d);
    }

    private static void own(MinecraftServer s, SpaceData d, Flight f, String sat) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(sat));
        String perk = Perks.perkFor(item);
        if (perk != null) {
            for (UUID u : people(s, f)) {
                Perks.get(s).add(u, perk);
                ServerPlayer p = s.getPlayerList().getPlayer(u);
                if (p != null) Perks.sync(p);
            }
        }
        satellite(s, d, f, Offers.satName(sat), "yours");
        CompoundTag e = new CompoundTag();
        e.putString("owner", f.owner);
        if (f.launcher != null) e.putUUID("launcher", f.launcher);
        e.putString("item", sat);
        ListTag q = pending(d, "orbit");
        q.add(e);
        tell(s, f.owner, "Your " + Offers.satName(sat) + " is in orbit; its bonus is on: " + Offers.bonus(sat));
    }

    private static void failed(MinecraftServer s, SpaceData d, Flight f) {
        CompoundTag bag = d.bag(SpaceData.BAG_OFFERS);
        CompoundTag a = f.offerId == 0 ? null : Offers.find(bag, f.owner, f.offerId);
        if (a == null || !Offers.ACCEPTED.equals(a.getString("state")) || !suits(a, f)) return;
        if (!Offers.OWN.equals(a.getString("kind"))) standing(d, a.getUUID("by"), a.getString("nation"), -2, "satellite lost in launch");
        Offers.remove(bag, f.owner, f.offerId);
        d.changed();
        tell(s, f.owner, (net.indcomplex.moon2.Kinds.CREW_ORBIT.equals(a.getString("kind"))
                ? "The astronauts escaped in the capsule, so that job pays nothing" : "The satellite was lost with the rocket, so that job pays nothing")
                + "; test-fire the engines before a launch to avoid this.");
    }

    private static void landed(MinecraftServer s, SpaceData d, Flight f) {
        first(s, d, f, "landing", "landed a rocket booster for the first time");
        for (UUID id : f.vehicleIds) {
            Vehicle v = d.vehicles.get(id);
            if (v != null && v.flights >= 1) first(s, d, f, "reflight", "flew a used booster again and landed it");
        }
    }

    private static void first(MinecraftServer s, SpaceData d, Flight f, String key, String words) {
        CompoundTag all = d.bag(SpaceData.BAG_FIRSTS);
        CompoundTag mine = all.getCompound(f.owner);
        if (mine.getBoolean(key)) return;
        mine.putBoolean(key, true);
        all.put(f.owner, mine);
        d.changed();
        Component news = Component.literal(OwnerKey.name(s, f.owner) + " " + words + ".");
        for (ServerPlayer p : OwnerKey.online(s, f.owner)) p.sendSystemMessage(Component.literal("[Space] ").append(news));
        try { Hooks.postNews.post(s.overworld(), "space", news, f.mountPos); }
        catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("space: news not posted", ex); }
    }

    /** Adds the pay line to the flight's report (a list of lines, written by the flight code). */
    private static void report(SpaceData d, Flight f) {
        if (!f.paid) return;
        boolean crew = f.extra.getBoolean("crewPaid") || net.indcomplex.moon2.Kinds.CREW_ORBIT.equals(f.payload);
        ListTag l = f.reveal.getList("report", Tag.TAG_STRING);
        l.add(StringTag.valueOf(crew
                ? "The astronauts are in orbit and paid for." : "The customer's satellite is deployed and paid for."));
        f.reveal.put("report", l);
        d.changed();
    }

    // ------------------------------------------------------------------ satellites

    private static void satellite(MinecraftServer s, SpaceData d, Flight f, String type, String customer) {
        CompoundTag all = d.bag(SpaceData.BAG_SATELLITES);
        ListTag l = all.getList(f.owner, Tag.TAG_COMPOUND);
        CompoundTag e = new CompoundTag();
        e.putString("type", type);
        e.putString("name", customer);
        e.putLong("day", Bank.day(s));
        e.putUUID("flight", f.id);
        l.add(e);
        while (l.size() > 100) l.remove(0);
        all.put(f.owner, l);
    }

    // ------------------------------------------------------------------ people

    /** Everyone who gets a satellite's bonus: the launcher and the company's members, or the owner. */
    private static Set<UUID> people(MinecraftServer s, Flight f) {
        Set<UUID> out = new LinkedHashSet<>();
        if (f.launcher != null) out.add(f.launcher);
        if (OwnerKey.isBiz(f.owner)) {
            var b = BizData.get(s).biz.get(OwnerKey.bizId(f.owner));
            if (b != null) out.addAll(b.members.keySet());
        } else {
            UUID o = OwnerKey.player(f.owner);
            if (o != null) out.add(o);
        }
        return out;
    }

    static void tell(MinecraftServer s, String owner, String words) {
        for (ServerPlayer p : OwnerKey.online(s, owner)) p.sendSystemMessage(Component.literal("[Space] " + words));
    }

    private static ListTag pending(SpaceData d, String key) {
        CompoundTag bag = d.bag(BAG_PENDING);
        ListTag l = bag.getList(key, Tag.TAG_COMPOUND);
        bag.put(key, l);
        return l;
    }

    static void standing(SpaceData d, UUID who, String nation, int delta, String why) {
        CompoundTag e = new CompoundTag();
        e.putUUID("who", who);
        e.putString("nation", nation);
        e.putInt("delta", delta);
        e.putString("why", why);
        pending(d, "standing").add(e);
        d.changed();
    }

    // ------------------------------------------------------------------ the clock

    static void tick(MinecraftServer s) {
        SpaceData d = SpaceData.get(s);
        if (d.broken()) return;
        if (on()) expire(s, d);
        else hold(s, d);
        flushStanding(s, d);
        flushOrbit(s, d);
        pay(s, d);
    }

    private static boolean flown(MinecraftServer s, SpaceData d, String owner, int offerId) {
        CompoundTag a = Offers.find(d.bag(SpaceData.BAG_OFFERS), owner, offerId);
        for (Flight f : d.flights.values()) if (f.active() && f.owner.equals(owner) && (f.offerId == offerId
                || a != null && (Offers.isStack(a) || net.indcomplex.moon2.Kinds.crew(a.getString("kind"))) && Big.ASCENT.equals(f.profile))) return true;
        // a Moon crew that left with this job is still on its way
        for (var e : net.indcomplex.space.crew.TripData.get(s).away.entrySet())
            if (offerId > 0 && e.getValue().job == offerId && !e.getValue().leaving && net.indcomplex.space.crew.Trip.who(s, e.getKey()) != null) return true;
        return false;
    }

    /** While rockets are switched off nobody can fly, so the clock of a taken job does not run. */
    private static void hold(MinecraftServer s, SpaceData d) {
        CompoundTag bag = d.bag(SpaceData.BAG_OFFERS);
        long today = Bank.day(s);
        for (String owner : new ArrayList<>(bag.getCompound("owners").getAllKeys())) {
            CompoundTag a = Offers.accepted(bag, owner);
            if (a == null || a.getLong("acceptedDay") == today) continue;
            a.putLong("acceptedDay", today);
            a.remove("awayTicks");
            d.changed();
        }
    }

    /** Game days this job has run: the time its owner was away does not count (manage.AwayClock). */
    private static long daysTaken(MinecraftServer s, CompoundTag a) {
        return (Bank.now(s) - a.getLong("awayTicks")) / net.indcomplex.economy.ContractBoard.DAY - a.getLong("acceptedDay");
    }

    public static int expireDays() { return Offers.EXPIRE_DAYS; }

    public interface Taken { boolean change(UUID by, CompoundTag job, String key); }

    /** Every taken job that has a clock and was not flown yet. */
    public static void eachTaken(MinecraftServer s, Taken t) {
        SpaceData d = SpaceData.get(s);
        CompoundTag bag = d.bag(SpaceData.BAG_OFFERS);
        for (String owner : new ArrayList<>(bag.getCompound("owners").getAllKeys())) {
            CompoundTag a = Offers.accepted(bag, owner);
            if (a == null || Offers.OWN.equals(a.getString("kind")) || !a.hasUUID("by") || flown(s, d, owner, a.getInt("id"))) continue;
            if (t.change(a.getUUID("by"), a, owner + "#" + a.getInt("id"))) d.changed();
        }
    }

    /** For "/indc check offline" only: a taken job of this owner, and its removal. */
    public static CompoundTag checkJob(SpaceData d, String owner, UUID by, long acceptedDay) {
        CompoundTag bag = d.bag(SpaceData.BAG_OFFERS), a = new CompoundTag();
        a.putInt("id", -77);
        a.putString("state", Offers.ACCEPTED);
        a.putString("kind", "check");
        a.putString("nation", "");
        a.putString("customer", "check");
        a.putLong("acceptedDay", acceptedDay);
        a.putUUID("by", by);
        var list = Offers.list(bag, owner);
        list.add(a);
        Offers.owner(bag, owner).put("list", list);
        return a;
    }

    public static void checkDrop(SpaceData d, String owner) { d.bag(SpaceData.BAG_OFFERS).getCompound("owners").remove(owner); }

    private static void expire(MinecraftServer s, SpaceData d) {
        CompoundTag bag = d.bag(SpaceData.BAG_OFFERS);
        for (String owner : new ArrayList<>(bag.getCompound("owners").getAllKeys())) {
            CompoundTag a = Offers.accepted(bag, owner);
            if (a == null || Offers.OWN.equals(a.getString("kind"))) continue;
            if (a.getBoolean("flying")) continue;
            if (net.indcomplex.moon2.Kinds.moon(a.getString("kind")) && !net.indcomplex.moon2.Moon2.on()) {
                if (a.getLong("acceptedDay") != Bank.day(s)) { a.putLong("acceptedDay", Bank.day(s)); d.changed(); }
                continue;
            }
            if (Offers.isStack(a) && !Big.on()) {
                if (a.getLong("acceptedDay") != Bank.day(s)) { a.putLong("acceptedDay", Bank.day(s)); a.remove("awayTicks"); d.changed(); }
                continue;
            }
            if (daysTaken(s, a) < Offers.EXPIRE_DAYS || flown(s, d, owner, a.getInt("id"))) continue;
            standing(d, a.getUUID("by"), a.getString("nation"), -2, "space job ran out of time");
            Offers.remove(bag, owner, a.getInt("id"));
            d.changed();
            tell(s, owner, "The job for the " + a.getString("customer") + " ran out of time; take a new one at the flight console.");
        }
    }

    private static void flushStanding(MinecraftServer s, SpaceData d) {
        if (d.bag(BAG_PENDING).getList("standing", Tag.TAG_COMPOUND).isEmpty()) return;
        for (Iterator<Tag> it = pending(d, "standing").iterator(); it.hasNext(); ) {
            CompoundTag e = (CompoundTag) it.next();
            ServerPlayer p = s.getPlayerList().getPlayer(e.getUUID("who"));
            if (p == null) continue;
            it.remove();
            d.setDirty();
            Hooks.standing.add(p, e.getString("nation"), e.getInt("delta"), e.getString("why"));
        }
    }

    /** The existing orbital order hook, once per own satellite, for whoever holds the order (else the launcher). */
    private static void flushOrbit(MinecraftServer s, SpaceData d) {
        if (d.bag(BAG_PENDING).getList("orbit", Tag.TAG_COMPOUND).isEmpty()) return;
        for (Iterator<Tag> it = pending(d, "orbit").iterator(); it.hasNext(); ) {
            CompoundTag e = (CompoundTag) it.next();
            String owner = e.getString("owner"), item = e.getString("item");
            UUID to = e.hasUUID("launcher") ? e.getUUID("launcher") : OwnerKey.player(owner);
            for (var c : ContractBoard.get(s).contracts)
                if ((c.kind == ContractBoard.ORBITAL || net.indcomplex.satellite.Retired.handIn(s, c.id)) && c.state == ContractBoard.S_AWARDED && c.item.equals(item)
                        && c.winner != null && OwnerKey.isMember(owner, c.winner)) { to = c.winner; break; }
            ServerPlayer p = to == null ? null : s.getPlayerList().getPlayer(to);
            if (p == null) continue;
            it.remove();
            d.setDirty();
            Hooks.payloadOrbited.onOrbit(p, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item))));
        }
    }

    /** Pay for a launch order: it waits with the satellite pay, under the same hourly limit. False = records unreadable, pay it directly. */
    public static boolean limited(ServerPlayer p, long amount) {
        SpaceData d = SpaceData.get(p.server);
        if (d.broken()) return false;
        Ledger.add(d.bag(SpaceData.BAG_OWED), "p:" + p.getUUID(), amount);
        d.changed();
        pay(p.server, d);
        return true;
    }

    /** Sends waiting pay, up to the hourly cap, to owners with a member online. */
    static void pay(MinecraftServer s, SpaceData d) {
        CompoundTag owed = d.bag(SpaceData.BAG_OWED);
        if (owed.isEmpty()) return;
        long now = System.currentTimeMillis(), cap = SpaceConfig.hourCap();
        for (String owner : new ArrayList<>(owed.getAllKeys())) {
            List<ServerPlayer> here = OwnerKey.online(s, owner);
            if (here.isEmpty()) continue;
            boolean biz = OwnerKey.isBiz(owner);
            if (biz && Business.nameOf(OwnerKey.bizId(owner)) == null) continue;   // closed: it moves to the last owner first
            UUID person = OwnerKey.player(owner);
            if (!biz && person == null) continue;
            long amount = Ledger.take(owed, d.bag(SpaceData.BAG_WINDOW), owner, OwnerKey.person(s, owner), now, cap);
            if (amount <= 0) continue;
            d.setDirty();
            ServerPlayer p = biz ? here.get(0) : s.getPlayerList().getPlayer(person);
            if (biz) {
                if (!Business.payCompany(OwnerKey.bizId(owner), p, amount, "Space: satellite pay")) { Ledger.add(owed, owner, amount); continue; }
            } else if (p != null) Hooks.deposit.deposit(p, amount, "Space: satellite pay");
            else Bank.pay(s, person, amount, "Space: satellite pay");   // a partner is online, the owner is not
            long left = Ledger.owed(owed, owner);
            net.indcomplex.space.staff.SpaceShares.release(s, d, owner, amount, left);
            tell(s, owner, "Space pay received: " + Money.fmt(amount) + (left > 0 ? "; " + Money.fmt(left) + " more follows in the next hour (hourly limit)." : "."));
        }
    }

    // ------------------------------------------------------------------ a closed company's records

    static void rename(SpaceData d, String from, String to) {
        CompoundTag owed = d.bag(SpaceData.BAG_OWED);
        if (owed.contains(from)) { Ledger.add(owed, to, owed.getLong(from)); owed.remove(from); }
        move(d.bag(SpaceData.BAG_WINDOW), from, to);
        net.indcomplex.space.staff.SpaceShares.rename(d, from, to);
        move(d.bag(SpaceData.BAG_SATELLITES), from, to);
        CompoundTag firsts = d.bag(SpaceData.BAG_FIRSTS);
        if (firsts.contains(from)) { firsts.put(to, firsts.getCompound(to).merge(firsts.getCompound(from))); firsts.remove(from); }
        CompoundTag offers = d.bag(SpaceData.BAG_OFFERS);
        CompoundTag a = Offers.accepted(offers, from);
        if (a != null && Offers.accepted(offers, to) == null) Offers.list(offers, to).add(a.copy());
        offers.getCompound("owners").remove(from);
        for (Tag t : pending(d, "orbit")) if (from.equals(((CompoundTag) t).getString("owner"))) ((CompoundTag) t).putString("owner", to);
        d.changed();
    }
    private static void move(CompoundTag bag, String from, String to) {
        if (!bag.contains(from)) return;
        ListTag l = bag.getList(to, Tag.TAG_COMPOUND);
        for (Tag t : bag.getList(from, Tag.TAG_COMPOUND)) l.add(t.copy());
        bag.put(to, l);
        bag.remove(from);
    }

    public static CompoundTag acceptedJob(SpaceData d, String owner) { return Offers.accepted(d.bag(SpaceData.BAG_OFFERS), owner); }
    /** Game days before this taken job lapses; -1 = it never does. */
    public static int daysLeft(MinecraftServer s, CompoundTag job) {
        return Offers.OWN.equals(job.getString("kind")) ? -1 : (int) Math.max(0, Offers.EXPIRE_DAYS - daysTaken(s, job));
    }
    public static long waiting(SpaceData d, String owner) { return Ledger.owed(d.bag(SpaceData.BAG_OWED), owner); }
    /** "" = given up. The same as the console's button, with the same loss of standing. */
    public static String giveUp(ServerPlayer p, String owner) { return new Desk().drop(p, owner); }

    // ------------------------------------------------------------------ for the headquarters

    /** Jobs, satellites and this hour's pay of one owner, one plain line each. */
    public static List<String> summaryLines(MinecraftServer s, String owner) {
        SpaceData d = SpaceData.get(s);
        List<String> out = new ArrayList<>();
        if (d.broken()) return out;
        CompoundTag a = Offers.accepted(d.bag(SpaceData.BAG_OFFERS), owner);
        if (a != null) out.add(Offers.OWN.equals(a.getString("kind"))
                ? "Next launch: your own " + Offers.satName(a.getString("sat")) + "."
                : "Government job: " + a.getString("customer") + ", " + net.indcomplex.moon2.Kinds.words(a.getString("kind")) + (Offers.isHeavy(a) ? "" : net.indcomplex.moon2.Kinds.crew(a.getString("kind")) || net.indcomplex.moon2.Kinds.moon(a.getString("kind")) ? "" : " satellite") + ", pays " + Money.fmt(a.getLong("pay")) + ".");
        int sats = d.bag(SpaceData.BAG_SATELLITES).getList(owner, Tag.TAG_COMPOUND).size();
        if (sats > 0) out.add(sats + (sats == 1 ? " satellite launched." : " satellites launched."));
        long used = Ledger.used(d.bag(SpaceData.BAG_WINDOW), OwnerKey.person(s, owner), System.currentTimeMillis());
        if (used > 0) out.add("Space pay in the last hour: " + Money.fmt(used) + " of " + Money.fmt(SpaceConfig.hourCap()) + ".");
        return out;
    }
}
