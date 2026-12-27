/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.staff;

import net.indcomplex.space.site.AssemblyCost;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.space.*;
import net.indcomplex.space.contracts.Payouts;
import net.indcomplex.space.flight.BigLaunch;
import net.indcomplex.space.flight.LaunchControl;
import net.indcomplex.space.site.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;

import java.util.*;

final class SpaceCrew {
    private SpaceCrew() {}

    static final int ROUND = 200, PAD_NEEDED = 2;
    /** Flight.extra mark: the crew started this countdown. */
    static final String CREW_FLIGHT = "crew", CREW_STOP = "crewStop";

    static boolean on() { return Lanes.on("manage") && Space.enabled() && (Lanes.on("space") || Big.on()); }

    // ------------------------------------------------------------------ records

    static CompoundTag bag(SpaceData d, String name) {
        CompoundTag all = d.bag("staff");
        CompoundTag t = all.getCompound(name);
        all.put(name, t);
        return t;
    }
    static boolean auto(SpaceData d, String account) { return !bag(d, "manual").getBoolean(account); }
    static void setAuto(SpaceData d, String account, boolean on) {
        if (on) bag(d, "manual").remove(account); else bag(d, "manual").putBoolean(account, true);
        d.changed();
    }
    static boolean held(SpaceData d, BlockPos mount) { return bag(d, "hold").getBoolean(Long.toString(mount.asLong())); }
    static void hold(SpaceData d, BlockPos mount, boolean hold) {
        if (hold) bag(d, "hold").putBoolean(Long.toString(mount.asLong()), true); else bag(d, "hold").remove(Long.toString(mount.asLong()));
        d.changed();
    }
    static String note(SpaceData d, String account) { return bag(d, "note").getString(account); }
    private static void note(SpaceData d, String account, String words) {
        if (words.equals(note(d, account))) return;
        if (words.isEmpty()) bag(d, "note").remove(account); else bag(d, "note").putString(account, words);
        d.changed();
    }

    /** The account's launch mounts, in a fixed order. */
    static List<BlockPos> mounts(SpaceData d, String account) {
        List<BlockPos> out = new ArrayList<>();
        for (SiteRec r : d.pieces()) if (r.piece().equals("launch_mount") && r.owner().equals(account)) out.add(r.pos());
        out.sort(Comparator.comparingLong(BlockPos::asLong));
        return out;
    }

    static int count(MinecraftServer s, String account, StaffRole role) { return Roster.api.count(s, account, role); }
    static boolean anyStaff(MinecraftServer s, String account) {
        return count(s, account, StaffRole.LAUNCH_DIRECTOR) > 0 || count(s, account, StaffRole.PAD_CREW) > 0 || count(s, account, StaffRole.FLIGHT_CONTROLLER) > 0;
    }
    /** Enough people for some hands-on step (round): from then on the crew takes its share. */
    static boolean works(MinecraftServer s, String account) {
        return count(s, account, StaffRole.PAD_CREW) >= PAD_NEEDED || count(s, account, StaffRole.FLIGHT_CONTROLLER) > 0;
    }
    static boolean fullCrew(MinecraftServer s, String account) {
        return count(s, account, StaffRole.PAD_CREW) >= PAD_NEEDED && count(s, account, StaffRole.FLIGHT_CONTROLLER) > 0;
    }

    /** A player has to ride along, or it goes with the Moon Base's cargo ship: never a job for the hired crew. */
    static boolean ownFlight(CompoundTag job) {
        String k = job == null ? "" : job.getString("kind");
        return net.indcomplex.moon2.Kinds.moon(k) || net.indcomplex.moon2.Kinds.ARGOSY_ORBIT.equals(k);
    }
    static boolean heavy(CompoundTag job) { return job != null && Big.HEAVY.equals(job.getString("kind")); }

    // ------------------------------------------------------------------ what comes next at one mount

    /** Something missing: n of an item; price = what buying all of it costs, 0 = it cannot be bought. */
    record Want(String id, int n, long price, String stage) {}

    /** act "" = nothing to do now; problem "" = nothing wrong. pad = a pad crew step, else the flight controller's. */
    record Step(String type, String act, String say, String problem, List<Want> wants, boolean pad) {
        static Step idle(String type, String say) { return new Step(type, "", say, "", List.of(), true); }
        static Step stop(String type, String problem) { return new Step(type, "", "", problem, List.of(), true); }
        static Step stop(String type, String problem, List<Want> wants) { return new Step(type, "", "", problem, wants, true); }
        static Step pad(String type, String act, String say) { return new Step(type, act, say, "", List.of(), true); }
    }

    private static int have(Container stock, String id) { return stock.countItem(Assembly.item(id)); }

    static final String UNLOADED = "The launch site is not loaded: the crew buys nothing and waits until someone is near.";

    /** What the pad crew pays for one part Atlas does not sell: dearer than any shop or order, 0 = no price at all. */
    static long supplyPrice(String id) {
        long base = Prices.base(id);
        return base <= 0 ? 0 : Math.round(base * Math.max(1.6, SpaceConfig.atlasMarkup() * 1.25));
    }

    private static boolean suppliable(List<Want> wants) { return wants.stream().allMatch(w -> supplyPrice(w.id()) > 0); }

    private static long supplyCost(List<Want> wants) {
        long total = 0;
        for (Want w : wants) total += supplyPrice(w.id()) * w.n();
        return total;
    }

    /** The pad crew buys parts into the chests by the mount; the next round fits them like anything the player put there. */
    static String supply(Hands hands, Container stock, List<Want> wants) {
        long slots = 0;
        for (Want w : wants) slots += (w.n() + Assembly.item(w.id()).getDefaultMaxStackSize() - 1) / Assembly.item(w.id()).getDefaultMaxStackSize();
        long free = 0;
        for (int i = 0; i < stock.getContainerSize(); i++) if (stock.getItem(i).isEmpty()) free++;
        if (free < slots) return "No room for the parts: put a chest by the mount (" + words(wants) + ").";
        if (!CrewDoor.charge(hands, supplyCost(wants), "Parts for the launch crew: " + words(wants))) return "The parts could not be bought.";
        int slot = 0;
        for (Want w : wants) {
            int left = w.n();
            while (left > 0 && slot < stock.getContainerSize()) {
                if (stock.getItem(slot).isEmpty()) {
                    var s = new net.minecraft.world.item.ItemStack(Assembly.item(w.id()));
                    s.setCount(Math.min(left, s.getMaxStackSize()));
                    left -= s.getCount();
                    stock.setItem(slot, s);
                }
                slot++;
            }
        }
        stock.setChanged();
        return "";
    }

    private static Step supplyStep(String type, List<Want> wants) {
        return new Step(type, "supply", "Buying " + words(wants) + " for $" + String.format("%,d", supplyCost(wants)) + ".", "", wants, true);
    }

    private static List<Want> shortOf(Container stock, Map<String, Integer> need) {
        List<Want> out = new ArrayList<>();
        for (var e : need.entrySet()) {
            int n = e.getValue() - have(stock, e.getKey());
            if (n > 0) out.add(new Want(e.getKey(), n, 0, "kit"));
        }
        return out;
    }

    static String words(List<Want> wants) {
        StringJoiner j = new StringJoiner(", ");
        for (Want w : wants) j.add(w.n() + " " + Assembly.itemName(w.id()));
        return j.toString();
    }

    /** The parts not yet on the rocket records that this job needs, with what Atlas Aerospace asks for those it sells. */
    static List<Want> missingParts(MinecraftServer s, SpaceData d, BlockPos mount, String owner, String type, CompoundTag job) {
        List<Want> out = new ArrayList<>();
        Vehicle v = Assembly.find(d, mount, owner);
        if (Big.ANVIL.equals(type)) {
            want(out, v, v == null ? Big.ANVIL_KIT : Assembly.built(v) ? Map.of() : Big.ANVIL_KIT, false, "kit");
            Vehicle ship = Assembly.shipFor(d, mount, owner);
            want(out, ship, ship != null && Assembly.built(ship) ? Map.of() : Big.ARGOSY_KIT, false, "ship");
            return out;
        }
        want(out, v, v != null && Assembly.built(v) ? Map.of() : Kits.HERON_BOOSTER, false, "kit");
        want(out, v, Kits.HERON_UPPER, true, "upper");
        String sat = job == null ? "" : job.getString("sat");
        if (!sat.isEmpty()) want(out, v, Map.of(sat, 1), true, "sat");
        return out;
    }
    private static void want(List<Want> out, Vehicle v, Map<String, Integer> need, boolean upper, String stage) {
        for (var e : need.entrySet()) {
            int has = v == null ? 0 : upper ? Assembly.have(v.upper, v.upperBought, e.getKey()) : Assembly.have(v.delivered, v.bought, e.getKey());
            int n = e.getValue() - has;
            if (n > 0) out.add(new Want(e.getKey(), n, Math.max(0, Assembly.atlasPrice(e.getKey())) * n, stage));
        }
    }

    /** Propellant not yet in the tanks, with its list price. */
    static List<Want> missingFuel(Vehicle v) {
        List<Want> out = new ArrayList<>();
        for (var e : Kits.propellant(v.type).entrySet()) {
            int has = e.getKey().equals(Kits.OXYGEN) ? v.oxygen : e.getKey().equals(Kits.KEROSENE) ? v.kerosene : Big.methane(v);
            int n = e.getValue() - has;
            if (n > 0) out.add(new Want(e.getKey(), n, Prices.base(e.getKey()) * n, "fuel"));
        }
        return out;
    }

    /** "" when the pieces around the mount are all there (and the catch tower for the big rocket). */
    private static String siteProblem(SpaceData d, BlockPos mount, String owner, String type) {
        if (mount.getY() > SiteNumbers.MOUNT_MAX_Y) return "This mount is too high: put it at height " + SiteNumbers.MOUNT_MAX_Y + " or lower.";
        if (Big.ANVIL.equals(type)) {
            String tower = Tower.problem(d, mount, owner);
            if (!tower.isEmpty()) return tower;
        }
        for (Assembly.Need n : Assembly.needs(d, mount, owner, type))
            if (!n.ok()) return "Missing: " + n.need() + " " + n.label() + " " + n.text() + " (Hartmann Machine Tools).";
        return "";
    }

    /** The one next thing for this mount. job = the accepted job the crew may work on, or null. Changes nothing. */
    static Step plan(ServerPlayer boss, SpaceData d, BlockPos mount, String owner, CompoundTag job, Container stock) {
        MinecraftServer s = boss.server;
        boolean thunder = s.overworld().isThundering();
        Vehicle v = Assembly.find(d, mount, owner);
        Vehicle orbit = Big.on() ? BigLaunch.inOrbit(d, mount, owner) : null;
        if (orbit != null && !orbit.mountPos.equals(mount)) orbit = null;
        boolean stack = v != null ? Big.ANVIL.equals(v.type) : Assembly.shipStands(d, mount, owner) || heavy(job) || orbit != null;
        String type = stack ? Big.ANVIL : Kits.HERON;
        if (d.activeFlightAt(mount) != null) return Step.idle(type, "A countdown or flight is running.");
        if (v != null && !stack && !Kits.HERON.equals(v.type) && v.state != Vehicle.State.NEEDS_SERVICE)
            return Step.idle(type, "A Cricket stands here: the crew does not fly it.");
        if (stack) {
            Tower t = Tower.find(d, mount, owner);
            if (t != null && t.damaged()) {
                List<Want> w = shortOf(stock, TowerDamage.REPAIR);
                return w.isEmpty() ? Step.pad(type, "repair", "Straightening the catch arms.")
                        : suppliable(w) ? supplyStep(type, w)
                        : Step.stop(type, "The tower is damaged and no flight goes until it is repaired. Put in a chest by the mount: " + words(w) + ".", w);
            }
        }
        if (orbit != null) {
            if (thunder) return Step.stop(type, "Thunderstorm: the ship stays in orbit until it passes.");
            String no = BigLaunch.returnPoll(boss, mount);
            return no.isEmpty() ? new Step(type, "return", "Bringing the Argosy home.", "", List.of(), false) : Step.stop(type, no);
        }
        List<Vehicle> here = new ArrayList<>();
        if (v != null) here.add(v);
        Vehicle ship = stack ? Big.ship(d, mount, owner) : null;
        if (ship != null && !Big.inOrbit(ship)) here.add(ship);
        long now = s.overworld().getGameTime();
        for (Vehicle x : here) {
            if (x.readyAt > now) continue;
            if (x.state == Vehicle.State.NEEDS_SERVICE && x.readyAt <= 0) {
                List<Want> w = shortOf(stock, Kits.SERVICE);
                return w.isEmpty() ? Step.pad(type, "service", "Servicing the " + Assembly.typeName(x.type) + ".")
                        : suppliable(w) ? supplyStep(type, w)
                        : Step.stop(type, "Service needs these in a chest by the mount: " + words(w) + ".", w);
            }
        }
        for (Vehicle x : here) if (x.readyAt > 0) return Step.idle(type, "Waiting for the build or service of the " + Assembly.typeName(x.type) + ".");
        if (job == null) {
            boolean build = v != null && v.state == Vehicle.State.BUILDING && Assembly.boosterComplete(v) && (stack || Assembly.upperComplete(v));
            if (build && stack && unpaid(v, ship) > 0) return Step.stop(type, ownBuild(unpaid(v, ship)));
            return build ? Step.pad(type, "build", "Starting the assembly.") : Step.idle(type, v == null ? "Empty mount: waiting for a job." : "Waiting for a job.");
        }
        if (ownFlight(job)) return Step.idle(type, net.indcomplex.moon2.Kinds.MOON_CARGO.equals(job.getString("kind")) ? "This job goes with a cargo flight from the Moon Base Console." : "This job pays only with a player aboard: fly it yourself.");
        String set = net.indcomplex.space.site.Mission.chosen(d, mount, owner);
        if (!stack && !set.isEmpty() && !net.indcomplex.space.site.Mission.flies(set, job)) return Step.idle(type, "This mount is set to another kind of flight than the accepted job: the crew waits.");
        if (stack != heavy(job)) return Step.idle(type, heavy(job) ? "The Heavy job flies from the big rocket's mount." : "This job flies on a Heron.");
        if (!(stack ? Big.on() : Assembly.on())) return Step.stop(type, stack ? Big.OFF : Assembly.OFF);
        String site = siteProblem(d, mount, owner, type);
        if (!site.isEmpty()) return Step.stop(type, site);
        List<Want> missing = missingParts(s, d, mount, owner, type, job);
        if (!missing.isEmpty()) {
            for (Want w : missing) if (have(stock, w.id()) > 0) return Step.pad(type, "deliver", "Fitting parts from the site's chests.");
            // nothing is bought while a part that only a chest can supply is missing: that job could not fly
            List<Want> unsold = missing.stream().filter(w -> w.price() <= 0).toList();
            if (!unsold.isEmpty())
                return suppliable(unsold) ? supplyStep(type, unsold) : Step.stop(type, "Missing parts, put them in a chest by the mount: " + words(unsold) + ".", unsold);
            Want w = missing.get(0);
            return new Step(type, "order", "Ordering " + w.n() + " " + Assembly.itemName(w.id()) + " from Atlas Aerospace.", "", missing, true);
        }
        if (!stack) {
            String sat = Assembly.stackedSatellite(v);
            if (!sat.isEmpty() && !sat.equals(job.getString("sat")))
                return Step.stop(type, "A " + Assembly.itemName(sat) + " no job asks for is on the rocket: take it back on the mount screen, under Parts.");
        }
        if (v == null) return Step.stop(type, "There is no booster on this mount.");
        if (stack && unpaid(v, ship) > 0) return Step.stop(type, ownBuild(unpaid(v, ship)));
        for (Vehicle x : here) if (x.state == Vehicle.State.BUILDING) return Step.pad(type, "build", "Starting the assembly.");
        List<Want> fuel = missingFuel(v);
        if (!fuel.isEmpty()) {
            for (Want w : fuel) if (have(stock, w.id()) > 0) return Step.pad(type, "load", "Loading propellant from the site's chests.");
            if (fuel.stream().anyMatch(w -> w.price() <= 0)) return Step.stop(type, "Propellant is missing: " + words(fuel) + ".", fuel);
            return new Step(type, "buyfuel", "Buying propellant.", "", fuel, true);
        }
        for (Vehicle x : here) if (!x.serviced || x.state != Vehicle.State.READY)
            return Step.stop(type, "The " + Assembly.typeName(x.type) + " is not fit to fly: it has not been serviced.");
        if (!v.staticFired) return Step.pad(type, "test", "Static fire before the launch.");
        String no = Assembly.launchProblem(s, d, mount, owner);
        if (no.isEmpty()) no = net.indcomplex.space.SpaceApi.launch.poll(boss, mount);
        if (no.isEmpty() && thunder) no = "Thunderstorm: the launch waits until it passes.";
        return no.isEmpty() ? new Step(type, "go", "Launching.", "", List.of(), false) : Step.stop(type, no);
    }

    /** Assembly still to be paid: a hired crew never starts that, a person presses Build. */
    private static long unpaid(Vehicle booster, Vehicle ship) {
        return (booster == null ? 0 : AssemblyCost.due(booster)) + (ship == null || Big.inOrbit(ship) ? 0 : AssemblyCost.due(ship));
    }
    private static String ownBuild(long due) {
        return "Assembly costs $" + String.format("%,d", due) + " and the crew does not pay it: build it on the mount screen yourself.";
    }

    // ------------------------------------------------------------------ taking a job

    /** "" when the crew could fly this offer from this mount with what is there and a purchase inside the budget. Changes nothing. */
    static String canFly(MinecraftServer s, SpaceData d, BlockPos mount, String owner, CompoundTag offer, Container stock) {
        Vehicle v = Assembly.find(d, mount, owner);
        String type = heavy(offer) ? Big.ANVIL : Kits.HERON;
        if (held(d, mount)) return "The crew is told to leave this mount alone.";
        if (v != null && !type.equals(v.type)) return "Another rocket stands on this mount.";
        if (heavy(offer) && (v == null || !Assembly.built(v))) return "The big rocket is not built yet.";
        if (!(heavy(offer) ? Big.on() : Assembly.on())) return heavy(offer) ? Big.OFF : Assembly.OFF;
        if (heavy(offer)) {
            Vehicle ship = Assembly.shipFor(d, mount, owner);
            if (ship == null) ship = net.indcomplex.space.flight.BigLaunch.inOrbit(d, mount, owner);
            long due = ship == null ? AssemblyCost.price(Big.ARGOSY) : AssemblyCost.due(ship);
            if (due > 0) return ownBuild(due);
        }
        String site = siteProblem(d, mount, owner, type);
        if (!site.isEmpty()) return site;
        long cost = 0;
        if (v != null && v.state == Vehicle.State.NEEDS_SERVICE && v.readyAt <= 0) {
            List<Want> w = shortOf(stock, Kits.SERVICE);
            if (!suppliable(w)) return "Service needs " + words(w) + " in a chest by the mount.";
            cost += supplyCost(w);
        }
        List<Want> short_ = new ArrayList<>();
        for (Want w : missingParts(s, d, mount, owner, type, offer)) {
            if (have(stock, w.id()) >= w.n()) continue;
            int n = w.n() - have(stock, w.id());
            if (w.price() > 0) cost += w.price() / w.n() * n;
            else if (supplyPrice(w.id()) > 0) cost += supplyPrice(w.id()) * n;
            else short_.add(w);
        }
        if (!short_.isEmpty()) return "Parts are missing: " + words(short_) + ".";
        if (v != null) for (Want w : missingFuel(v)) cost += w.price();
        else for (var e : Kits.propellant(type).entrySet()) cost += Prices.base(e.getKey()) * e.getValue();
        // what is left of today's spending limit: a job the crew cannot buy for would only run out of time
        return cost > net.indcomplex.manage.Crew.room(s, owner)
                ? "Parts and propellant cost $" + String.format("%,d", cost) + ", over today's spending limit: raise it, or press Accept yourself." : "";
    }

    /** One offer taken, the best paid the crew can fly. "" = took one. */
    private static String takeJob(ServerPlayer boss, SpaceData d, String account) {
        List<CompoundTag> offers = new ArrayList<>();
        for (Tag t : net.indcomplex.space.SpaceApi.money.offers(boss, account)) offers.add((CompoundTag) t);
        offers.removeIf(o -> o.getLong("fee") <= 0 || o.contains("no") || ownFlight(o));
        offers.sort(Comparator.comparingLong((CompoundTag o) -> o.getLong("fee")).reversed());
        String why = "";
        for (CompoundTag o : offers) for (BlockPos mount : mounts(d, account)) {
            String no = !SiteStock.loaded(boss.server.overworld(), mount) ? UNLOADED
                    : canFly(boss.server, d, mount, account, o, SiteStock.at(boss.server.overworld(), mount, account));
            if (!no.isEmpty()) { if (why.isEmpty()) why = "No job taken. " + no; continue; }
            String said = net.indcomplex.space.SpaceApi.money.accept(boss, account, o.getInt("id"));
            if (!said.isEmpty()) return said;
            CompoundTag a = Payouts.acceptedJob(d, account);
            if (a != null && count(boss.server, account, StaffRole.MANAGER) > 0) a.putBoolean(SpaceShares.BY_MANAGER, true);
            d.changed();
            return "";
        }
        return why;
    }

    // ------------------------------------------------------------------ the round

    /** At most one action for this account. */
    static void round(MinecraftServer s, SpaceData d, String account) {
        if (!anyStaff(s, account)) return;
        ServerPlayer boss = Roster.api.boss(s, account);
        if (boss == null) return;
        for (var f : d.flightsOf(account)) if (f.active()) return;
        CompoundTag job = Payouts.acceptedJob(d, account);
        if (job != null && note(d, account).startsWith("No job taken")) note(d, account, "");
        // the Office switch stops the launch crew too
        if (job == null && auto(d, account) && net.indcomplex.manage.ManageData.get(s).peek(account).auto && count(s, account, StaffRole.LAUNCH_DIRECTOR) > 0 && fullCrew(s, account)) {
            note(d, account, takeJob(boss, d, account));
            if (Payouts.acceptedJob(d, account) != null) return;
        }
        if (job != null && job.getBoolean("self")) job = null;
        for (BlockPos mount : mounts(d, account)) {
            if (held(d, mount) || !SiteStock.loaded(s.overworld(), mount)) continue;
            SiteStock stock = SiteStock.at(s.overworld(), mount, account);
            Step step = plan(boss, d, mount, account, job, stock);
            if (step.act().isEmpty()) continue;
            if (step.pad() ? count(s, account, StaffRole.PAD_CREW) < PAD_NEEDED : count(s, account, StaffRole.FLIGHT_CONTROLLER) < 1) continue;
            run(boss, d, account, mount, step, stock, job);
            return;
        }
    }

    private static void run(ServerPlayer boss, SpaceData d, String account, BlockPos mount, Step step, SiteStock stock, CompoundTag job) {
        MinecraftServer s = boss.server;
        long[] refused = {0};
        Hands hands = new Hands(s, stock, (amount, why) -> {
            boolean paid = Roster.api.spend(s, account, amount, why);
            if (!paid) refused[0] = amount;
            return paid;
        });
        String said = "";
        switch (step.act()) {
            case "return" -> said = BigLaunch.returnShip(boss, mount);
            case "go" -> said = net.indcomplex.space.SpaceApi.launch.go(boss, mount);
            case "test" -> {
                Vehicle v = Assembly.find(d, mount, account);
                if (v != null) said = net.indcomplex.space.SpaceApi.launch.testFire(boss, v.id, mount);
            }
            case "buyfuel" -> said = buyFuel(hands, d, Assembly.find(d, mount, account), step.wants());
            case "supply" -> said = supply(hands, stock, step.wants());
            case "order" -> {
                Want w = step.wants().get(0);
                said = refusal(CrewDoor.run(hands, mount, account, step.type(), "order", w.id(), w.stage()));
            }
            default -> said = refusal(CrewDoor.run(hands, mount, account, step.type(), step.act(), "", ""));
        }
        if (step.act().equals("go") || step.act().equals("return")) {
            var f = d.activeFlightAt(mount);
            if (said.isEmpty() && f != null) f.extra.putBoolean(CREW_FLIGHT, true);
        }
        if (refused[0] > 0) said = "The crew could not spend $" + String.format("%,d", refused[0])
                + ": it is over today's spending limit, or the account cannot pay. Raise the limit or buy it yourself.";
        note(d, account, said);
        // the crew's share is for a job it really worked on: hands-on steps, not ordering and carrying, and never one it cannot fly
        if (said.isEmpty() && job != null && !ownFlight(job) && java.util.Set.of("build", "service", "load", "test", "go").contains(step.act())) job.putBoolean(SpaceShares.CREWED, true);
        d.changed();
    }

    /** The mount's answer when it did not do it, else "". Its own success sentences start one of these ways. */
    static String refusal(String said) {
        for (String done : new String[] {"Delivered ", "Atlas Aerospace fitted ", "Assembly ", "Service started", "Loaded ", "The catch arms are straight"})
            if (said.startsWith(done)) return "";
        return said;
    }

    /** All missing propellant at list price, straight into the tanks. */
    static String buyFuel(Hands hands, SpaceData d, Vehicle v, List<Want> wants) {
        if (v == null || v.state == Vehicle.State.FLYING || wants.isEmpty()) return "There is nothing to fuel.";
        long total = 0;
        for (Want w : wants) total += w.price();
        if (!CrewDoor.charge(hands, total, "Bedrock Builders: " + words(wants))) return "The propellant could not be bought.";
        for (Want w : wants) {
            if (w.id().equals(Kits.OXYGEN)) v.oxygen += w.n();
            else if (w.id().equals(Kits.KEROSENE)) v.kerosene += w.n();
            else Big.setMethane(v, Big.methane(v) + w.n());
        }
        d.vehicles.put(v.id, v);
        d.changed();
        return "";
    }

    // ------------------------------------------------------------------ safe stops

    /** True when a countdown the crew started must not go on. */
    static boolean mustStop(boolean laneOn, boolean bossHere, boolean crewThere, boolean thunder, boolean siteOurs) {
        return !laneOn || !bossHere || !crewThere || thunder || !siteOurs;
    }

    static void watch(MinecraftServer s, SpaceData d) {
        long now = s.overworld().getGameTime();
        for (var f : List.copyOf(d.flights.values())) {
            if (!f.active() || !f.extra.getBoolean(CREW_FLIGHT) || now >= f.startTick) continue;
            SiteRec m = d.piece(f.mountPos);
            if (mustStop(on(), Roster.api.boss(s, f.owner) != null, count(s, f.owner, StaffRole.FLIGHT_CONTROLLER) > 0,
                    s.overworld().isThundering(), m != null && m.owner().equals(f.owner))) {
                f.extra.putBoolean(CREW_STOP, true);      // our own stop: it must not switch the mount to hold
                note(d, f.owner, "The crew stopped a countdown: the weather, the site or the staff were no longer right. Nothing was lost.");
                LaunchControl.standDownCrew(s, d, f);
            }
        }
    }
}
