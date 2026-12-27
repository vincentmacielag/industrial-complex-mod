/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.flight;

import net.indcomplex.space.site.AssemblyCost;
import net.indcomplex.space.*;
import net.indcomplex.space.flight.big.BigOutcome;
import net.indcomplex.space.flight.big.BigPath;
import net.indcomplex.space.site.Assembly;
import net.indcomplex.space.site.Tower;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

public final class BigLaunch {
    private BigLaunch() {}
    private static final String BROKEN = "The space records could not be read, so nothing can launch. Tell the server owner to look at the log.";

    // ------------------------------------------------------------------ odds
    private static Outcome.Odds odds(int grade, boolean fired, boolean serviced, boolean thunder, int landings, int tech) {
        return new Outcome.Odds(true, grade, fired, serviced, thunder, landings, tech);
    }
    /** The stack: the worst engine of both rockets counts. */
    static Outcome.Odds ascentOdds(MinecraftServer s, Vehicle booster, Vehicle ship) {
        int grade = Math.max(Assembly.worstGrade(booster), ship == null ? 0 : Assembly.worstGrade(ship));
        return odds(grade, booster.staticFired, booster.serviced, s.overworld().isThundering(), booster.goodLandings, Outcome.tech(s, booster.owner, false));
    }
    /** The ship in orbit: it was tested with the stack; what can still change is the weather. */
    static Outcome.Odds returnOdds(MinecraftServer s, Vehicle ship) {
        return odds(Assembly.worstGrade(ship), true, ship.serviced, s.overworld().isThundering(), ship.goodLandings, Outcome.tech(s, ship.owner, true));
    }
    /** Every part of the number, shown before the button is pressed. */
    static List<String> oddsLines(Outcome.Odds o, boolean home) {
        List<String> l = new ArrayList<>();
        l.add((home ? "Ship catch chance: " : "Booster catch chance: ") + Outcome.pct(o.landing()) + " (a perfect one starts at 97%).");
        if (o.grade() == 1) l.add("  -2%: your worst rocket engine is grade B.");
        if (o.grade() >= 2) l.add("  -10%: a rocket engine is grade C.");
        if (!o.staticFired()) l.add("  -15%: no static fire. Press Static fire first.");
        if (!o.serviced()) l.add("  -10%: not serviced since the last flight.");
        if (o.thunder()) l.add("  -8%: thunderstorm. Wait for it to pass.");
        if (o.goodLandings() > 0) l.add("  +" + Outcome.pct(0.005 * Math.min(5, o.goodLandings())) + ": caught " + o.goodLandings() + (o.goodLandings() == 1 ? " time" : " times") + " before.");
        l.addAll(Outcome.research(o.tech()));
        if (!home && o.engineFailure() > 0) l.add("Chance of an engine failure that ends the flight: " + Outcome.pct(o.engineFailure())
                + " (about 4 in 10 of those shut down on the pad and nothing is lost).");
        return l;
    }

    // ------------------------------------------------------------------ the stack
    /** Everything a stack launch needs, apart from who presses the button. "" = good to go. */
    static String ready(MinecraftServer s, SpaceData d, Vehicle v) {
        if (!Big.on()) return Big.OFF;
        SiteRec m = d.piece(v.mountPos);
        if (m == null || !m.piece().equals("launch_mount")) return "The launch mount under this rocket is gone: place a Launch Mount here again.";
        if (!m.owner().equals(v.owner)) return "This mount no longer stands on your land: buy the land back, or build a mount on your own land.";
        String busy = LaunchControl.busy(s, d, v, false);
        if (!busy.isEmpty()) return busy;
        Vehicle ship = Big.ship(d, v.mountPos, v.owner);
        if (ship == null) return "The stack needs its Argosy ship: build one on this mount.";
        if (Big.inOrbit(ship)) return "Your Argosy is still in orbit: bring it home before the next launch.";
        String sb = LaunchControl.busy(s, d, ship, false);
        if (!sb.isEmpty()) return "Argosy: " + sb;
        if (ship.state != Vehicle.State.READY) return "The Argosy is not ready: finish it or service it first.";
        if (!v.staticFired) return "The stack needs a passed static fire first: press Static fire.";
        String fuel = fuel(v);
        if (!fuel.isEmpty()) return fuel;
        for (Assembly.Need n : Assembly.needs(d, v.mountPos, v.owner, Big.ANVIL))
            if (!n.ok()) return "Missing: " + n.label() + " (" + n.text() + ").";
        Tower t = Tower.find(d, v.mountPos, v.owner);
        if (t == null || !t.complete()) return "The catch tower is not complete: 8 Tower Sections in one column with 2 Catch Arms at the top.";
        return LaunchControl.limits(d, v.owner);
    }

    static String fuel(Vehicle v) {
        int ox = Big.STACK_OXYGEN - v.oxygen, ch4 = Big.STACK_METHANE - Big.methane(v);
        if (ox <= 0 && ch4 <= 0) return "";
        List<String> l = new ArrayList<>();
        if (ox > 0) l.add(ox + " Liquid Oxygen");
        if (ch4 > 0) l.add(ch4 + " Liquid Methane");
        return "Not fuelled: load " + String.join(" and ", l) + " on the mount screen (Bedrock Builders sells both).";
    }

    /** Called by LaunchControl.go after its poll. */
    static String go(ServerPlayer p, SpaceData d, Vehicle v, BlockPos mount) {
        Vehicle ship = Big.ship(d, mount, v.owner);
        Tower tower = Tower.find(d, mount, v.owner);
        if (ship == null || tower == null) return "The stack or its tower is gone.";
        Flight f = LaunchControl.flight(p, v, Big.ASCENT, mount, tower.base());
        f.vehicleIds.add(ship.id);
        Outcome.Odds o = ascentOdds(p.server, v, ship);
        f.outcome = BigOutcome.ascent(o, f.seed);
        f.extra.putDouble("chance", o.landing());
        CompoundTag offer = SpaceApi.money.accepted(p.server, v.owner);
        if (!offer.isEmpty() && Big.HEAVY.equals(offer.getString("kind"))) {
            f.offerId = offer.getInt("id");
            f.payload = Big.HEAVY;
        }
        ship.state = Vehicle.State.FLYING;
        ship.readyAt = 0;
        ship.restPos = null;
        LaunchControl.begin(p.server, d, v, f);
        return "";
    }

    private static String cash(long v) { return "$" + String.format("%,d", v); }

    /** The mount screen's lines while nothing is flying. */
    static List<String> stackLines(MinecraftServer s, SpaceData d, Vehicle v) {
        List<String> l = new ArrayList<>();
        Vehicle ship = Big.ship(d, v.mountPos, v.owner);
        String no = ready(s, d, v);
        l.add(no.isEmpty() ? "The Anvil and Argosy stack is good to go." : no);
        l.add("At stake, parts and assembly: Anvil " + cash(AssemblyCost.value(Big.ANVIL)) + ", Argosy " + cash(AssemblyCost.value(Big.ARGOSY))
                + ", propellant " + cash(Outcome.value(Big.propellant(Big.ANVIL))) + " a flight. Nothing else is used up.");
        l.addAll(oddsLines(ascentOdds(s, v, ship), false));
        CompoundTag offer = SpaceApi.money.accepted(s, v.owner);
        if (offer.isEmpty() || !Big.HEAVY.equals(offer.getString("kind")))
            l.add(net.indcomplex.moon2.Kinds.crewOrbit(offer.getString("kind")) ? "Crew job accepted: it pays when a player rides the Argosy to orbit."
                    : net.indcomplex.moon2.Kinds.crewMoon(offer.getString("kind")) ? "Crew job accepted: it pays when a player of yours lands on the Moon."
                    : "No job for this rocket accepted: this flight earns nothing. Accept one at your Flight Console.");
        else for (var x : SpaceApi.money.quote(s, v.owner).getList("lines", net.minecraft.nbt.Tag.TAG_STRING)) l.add(x.getAsString());
        return l;
    }

    // ------------------------------------------------------------------ bringing the ship home
    /** The owner's ship in orbit that may come to this mount (homed here, or its own mount is gone), or null. */
    public static Vehicle inOrbit(SpaceData d, BlockPos mount, String owner) {
        Vehicle stray = null;
        for (Vehicle v : d.vehicles.values()) {
            if (!Big.isShip(v) || !v.owner.equals(owner) || !Big.inOrbit(v)) continue;
            if (v.mountPos.equals(mount)) return v;
            SiteRec m = d.piece(v.mountPos);
            if (m == null || !m.piece().equals("launch_mount") || !m.owner().equals(owner)) stray = v;
        }
        return stray;
    }

    private static String checkHome(MinecraftServer s, SpaceData d, BlockPos mount, String owner) {
        if (!Big.on()) return Big.OFF;
        SiteRec m = d.piece(mount);
        if (m == null || !m.piece().equals("launch_mount") || !m.owner().equals(owner)) return "The ship needs your own Launch Mount to come back to.";
        Vehicle ship = inOrbit(d, mount, owner);
        if (ship == null) return "You have no ship in orbit that can come to this mount.";
        if (net.indcomplex.space.crew.Trip.crewAboard(s, ship.id)) return "Your crew is still aboard the Argosy: it comes home when the last of them does.";
        Vehicle here = Assembly.find(d, mount, owner);
        if (here != null && !Big.ANVIL.equals(here.type)) return "Another rocket stands on this mount: take it off first.";
        if (here != null && !Assembly.built(here)) return "A half-built booster is on this mount: finish it or take it apart first.";
        Vehicle other = Big.ship(d, mount, owner);
        if (other != null && other != ship) return "Another Argosy is on this mount: take it apart first.";
        Tower t = Tower.find(d, mount, owner);
        if (t == null || !t.complete()) return "The catch tower is not complete: 8 Tower Sections in one column with 2 Catch Arms at the top.";
        if (d.activeFlightAt(mount) != null) return "A launch or engine test is running here: wait for it to finish.";
        return LaunchControl.limits(d, owner);
    }

    /** "" = the ship can be brought home to this mount now, else one sentence. Changes nothing. */
    public static String returnPoll(ServerPlayer p, BlockPos mount) {
        SpaceData d = SpaceData.get(p.server);
        if (d.broken()) return BROKEN;
        String owner = OwnerKey.of(p.server.overworld(), mount);
        if (!OwnerKey.isMember(owner, p.getUUID())) return "This launch mount is not on your land.";
        return checkHome(p.server, d, mount, owner);
    }

    /** The button. There is no countdown: the deorbit burn starts at once and cannot be called back. "" = on its way. */
    public static String returnShip(ServerPlayer p, BlockPos mount) {
        String no = returnPoll(p, mount);
        if (!no.isEmpty()) return no;
        SpaceData d = SpaceData.get(p.server);
        String owner = OwnerKey.of(p.server.overworld(), mount);
        Vehicle ship = inOrbit(d, mount, owner);
        Vehicle booster = Assembly.find(d, mount, owner);
        Flight f = LaunchControl.flight(p, ship, Big.RETURN, mount, Tower.find(d, mount, owner).base());
        f.startTick = p.server.overworld().getGameTime();
        Outcome.Odds o = returnOdds(p.server, ship);
        f.outcome = BigOutcome.descent(o, f.seed);
        f.extra.putDouble("chance", o.landing());
        f.reveal.putBoolean("onBooster", booster != null && Assembly.built(booster));
        ship.mountPos = mount.immutable();
        ship.extra.remove("orbit");
        LaunchControl.begin(p.server, d, ship, f);
        Space.fire(p.server, f, "countdown");
        return "";
    }

    /** What the screen shows before the button: empty when this mount has no ship in orbit. */
    public static List<String> returnLines(MinecraftServer s, SpaceData d, BlockPos mount, String owner) {
        List<String> l = new ArrayList<>();
        Vehicle ship = inOrbit(d, mount, owner);
        if (ship == null) return l;
        String no = checkHome(s, d, mount, owner);
        l.add(no.isEmpty() ? "Argosy in orbit: right-click the Launch Mount and press Bring ship home." : "Argosy in orbit. " + no);
        l.add("At stake: Argosy " + cash(AssemblyCost.value(Big.ARGOSY)) + " with its assembly (lost if it breaks up or misses).");
        l.addAll(oddsLines(returnOdds(s, ship), true));
        l.add("The flight home takes about " + BigPath.RETURN_DONE / 20 / 60 + " minutes and cannot be stopped.");
        return l;
    }
}
