/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.flight;

import net.indcomplex.core.Lanes;
import net.indcomplex.space.*;
import net.indcomplex.space.site.Assembly;
import net.indcomplex.space.site.SiteNumbers;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The launch buttons: poll, GO, abort, engine test. Nothing is used up here: propellant and the Heron's upper stage are
 * taken at liftoff (FlightTick), so an abort loses nothing. The caller checks how far the player stands from the screen.
 */
public final class LaunchControl implements SpaceApi.Launch {
    /** Horizontal distances come from SiteNumbers, so the flight code and the mount screen always agree. */
    static final int PAD_MIN = SiteNumbers.PAD_MIN, PAD_MAX = SiteNumbers.PAD_MAX, SITE = SiteNumbers.RANGE, TEST_SITE = SiteNumbers.TEST_TANK, ALONE = 96;
    static final int PER_OWNER = 1, PER_SERVER = 2;
    private static final String OFF = "Rockets are switched off on this server right now.";
    private static final String BROKEN = "The space records could not be read, so nothing can launch. Tell the server owner to look at the log.";

    static boolean open() { return Space.enabled() && Lanes.on("space"); }

    static String vehicleName(Vehicle v) {
        if (v.name.isEmpty() && Big.isBig(v.type)) return Assembly.typeName(v.type);
        return !v.name.isEmpty() ? v.name : Kits.HERON.equals(v.type) ? "Heron" : "Cricket";
    }

    @Override public String poll(ServerPlayer p, BlockPos mount) {
        if (!open() && !Big.on()) return OFF;
        SpaceData d = SpaceData.get(p.server);
        if (d.broken()) return BROKEN;
        Vehicle v = d.vehicleOnMount(mount);
        if (v == null) return "There is no rocket on this mount: open the mount and choose one.";
        if (!OwnerKey.isMember(v.owner, p.getUUID())) return "This rocket belongs to " + OwnerKey.name(p.server, v.owner) + ".";
        return ready(p.server, d, v);
    }

    /** Everything a launch needs, apart from who presses the button. "" = good to go. */
    static String ready(MinecraftServer s, SpaceData d, Vehicle v) {
        if (Big.isBig(v.type)) return BigLaunch.ready(s, d, v);
        if (!open()) return OFF;
        SiteRec m = d.piece(v.mountPos);
        if (m == null || !m.piece().equals("launch_mount")) return "The launch mount under this rocket is gone: place a Launch Mount here again.";
        if (!m.owner().equals(v.owner)) return "This mount no longer stands on your land: buy the land back, or build a mount on your own land.";
        String busy = busy(s, d, v, false);
        if (!busy.isEmpty()) return busy;
        if (Kits.HERON.equals(v.type)) {
            var up = Outcome.missing(Kits.HERON_UPPER, v.upper, v.upperBought);
            if (!up.isEmpty()) return "The upper stage is missing " + Outcome.names(up) + ": put it on or buy it on the mount screen, under Parts.";
        }
        String fuel = fuel(v);
        if (!fuel.isEmpty()) return fuel;
        BlockPos pad = pad(d, v.owner, v.mountPos);
        if (pad == null) return "There is no landing pad for this mount: place your own Landing Pad " + PAD_MIN + " to " + PAD_MAX + " blocks away (sold by Hartmann Machine Tools).";
        if (Kits.HERON.equals(v.type)) {
            for (String[] need : new String[][] {{"flight_console", "Flight Console"}, {"tracking_dish", "Tracking Dish"}, {"propellant_tank", "Propellant Tank"}})
                if (count(d, v.owner, need[0], v.mountPos, SITE) < 1)
                    return "A Heron launch needs your own " + need[1] + " within " + SITE + " blocks of the mount (sold by Hartmann Machine Tools).";
        }
        return limits(d, v.owner);
    }

    /** test = engine test: a built Heron booster may be fired while its next upper stage is still missing. */
    static String busy(MinecraftServer s, SpaceData d, Vehicle v, boolean test) {
        for (Flight f : d.flights.values())
            if (f.active() && f.vehicleIds.contains(v.id)) return "This rocket is already counting down or flying: wait for it to finish.";
        if (v.state == Vehicle.State.FLYING) return "This rocket is still out flying.";
        long left = (v.readyAt - s.overworld().getGameTime() + 19) / 20;
        if (left > 0) return "The crew is still working on this rocket: ready in " + clock(left) + ".";
        if (v.state == Vehicle.State.BUILDING && !(test && Assembly.built(v))) return "This rocket is not finished: put the missing parts on (mount screen, Parts) and wait for the crew to stack them.";
        return "";
    }
    private static String fuel(Vehicle v) {
        if (Big.ANVIL.equals(v.type)) return BigLaunch.fuel(v);
        var need = Kits.propellant(v.type);
        int ox = need.get(Kits.OXYGEN) - v.oxygen, ker = need.get(Kits.KEROSENE) - v.kerosene;
        if (ox <= 0 && ker <= 0) return "";
        List<String> l = new ArrayList<>();
        if (ox > 0) l.add(ox + " Liquid Oxygen (sold by Bedrock Builders)");
        if (ker > 0) l.add(ker + " Jet Fuel Barrel");
        return "Not fuelled: load " + String.join(" and ", l) + " on the mount screen.";
    }
    static String limits(SpaceData d, String owner) {
        int mine = 0, all = 0;
        for (Flight f : d.flights.values())
            if (f.active()) { all++; if (f.owner.equals(owner)) mine++; }
        if (mine >= PER_OWNER) return "Your other launch or engine test is still running: wait for it to finish.";
        if (all >= PER_SERVER) return "Two launches are already running on this server: wait a few minutes for one to finish.";
        return "";
    }

    private static double flat(BlockPos a, BlockPos b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }
    /** The owner's nearest landing pad that is far enough from the mount, or null. */
    static BlockPos pad(SpaceData d, String owner, BlockPos mount) {
        BlockPos best = null;
        for (SiteRec r : d.pieces()) {
            if (!r.piece().equals("landing_pad") || !r.owner().equals(owner)) continue;
            double dist = flat(r.pos(), mount);
            if (dist >= PAD_MIN && dist <= PAD_MAX && (best == null || dist < flat(best, mount))) best = r.pos();
        }
        return best;
    }
    static int count(SpaceData d, String owner, String piece, BlockPos at, int radius) {
        int n = 0;
        for (SiteRec r : d.pieces())
            if (r.piece().equals(piece) && r.owner().equals(owner) && flat(r.pos(), at) <= radius) n++;
        return n;
    }

    @Override public String go(ServerPlayer p, BlockPos mount) {
        String no = poll(p, mount);
        if (!no.isEmpty()) return no;
        SpaceData d = SpaceData.get(p.server);
        Vehicle v = d.vehicleOnMount(mount);
        if (v != null && Big.isBig(v.type)) return BigLaunch.go(p, d, v, mount);
        boolean heron = Kits.HERON.equals(v.type);
        Flight f = flight(p, v, heron ? Profiles.ORBIT : Profiles.HOP, mount, pad(d, v.owner, mount));
        f.outcome = Outcome.draw(Outcome.odds(p.server, v), f.seed);
        saveOdds(f, Outcome.odds(p.server, v));
        if (heron) {
            CompoundTag offer = SpaceApi.money.accepted(p.server, v.owner);
            if (net.indcomplex.moon2.Kinds.stack(offer.getString("kind"))) offer = new CompoundTag();
            if (net.indcomplex.moon2.Kinds.moon(offer.getString("kind"))) offer = new CompoundTag();
            // a job this mount is not set to fly stays open (space/site/Mission)
            if (!net.indcomplex.space.site.Mission.flies(net.indcomplex.space.site.Mission.chosen(d, mount, v.owner), offer)) offer = new CompoundTag();
            if (net.indcomplex.moon2.Capsules.on(p.server, v.mountPos, v.owner)) f.reveal.putBoolean("capsule", true);
            if (!offer.isEmpty()) {
                f.offerId = offer.getInt("id");
                f.payload = offer.getString("sat").isEmpty() ? offer.getString("kind") : offer.getString("sat");
            }
        }
        begin(p.server, d, v, f);
        return "";
    }

    static Flight flight(ServerPlayer p, Vehicle v, String profile, BlockPos at, BlockPos pad) {
        Flight f = new Flight();
        f.owner = v.owner; f.profile = profile; f.mountPos = at; f.padPos = pad;
        f.startTick = p.server.overworld().getGameTime() + Flight.COUNTDOWN_TICKS;
        f.seed = p.getRandom().nextLong();
        f.launcher = p.getUUID();
        f.vehicleIds.add(v.id);
        f.reveal.putString("vehicle", v.type);
        if (!pad.equals(at)) f.reveal.putDouble("padTop", net.indcomplex.space.site.SiteNumbers.padTop(p.server.overworld(), pad));
        return f;
    }
    /** Kept with the flight so the report afterwards names what the odds really were. */
    private static void saveOdds(Flight f, Outcome.Odds o) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("heron", o.heron()); t.putInt("grade", o.grade()); t.putBoolean("fired", o.staticFired());
        t.putBoolean("serviced", o.serviced()); t.putBoolean("thunder", o.thunder()); t.putInt("landings", o.goodLandings()); t.putInt("tech", o.tech());
        f.extra.put("odds", t);
    }
    static Outcome.Odds odds(Flight f) {
        CompoundTag t = f.extra.getCompound("odds");
        return new Outcome.Odds(t.getBoolean("heron"), t.getInt("grade"), t.getBoolean("fired"), t.getBoolean("serviced"), t.getBoolean("thunder"), t.getInt("landings"), t.getInt("tech"));
    }

    static void begin(MinecraftServer s, SpaceData d, Vehicle v, Flight f) {
        f.extra.putString("before", v.state.name());
        v.state = Vehicle.State.FLYING;
        v.readyAt = 0;
        if (!f.profile.equals(Profiles.STATIC_FIRE)) v.restPos = null;   // a booster left on the pad is moved back to the mount
        d.flights.put(f.id, f);
        d.changed();
    }

    static Vehicle.State before(Flight f) {
        String b = f.extra.getString("before");
        for (Vehicle.State x : Vehicle.State.values()) if (x.name().equals(b) && x != Vehicle.State.FLYING) return x;
        return Vehicle.State.READY;
    }

    /** Ends a flight before anything was used up: the rocket goes back to how it was. */
    static void standDown(SpaceData d, Flight f) {
        f.state = Flight.State.ABORTED;
        for (UUID id : f.vehicleIds) {
            Vehicle v = d.vehicles.get(id);
            if (v == null || v.state != Vehicle.State.FLYING) continue;
            v.state = Big.isShip(v) ? Vehicle.State.READY : before(f);    // "before" is the booster's; the ship had to be ready
        }
        d.changed();
    }

    public static void standDownCrew(MinecraftServer s, SpaceData d, Flight f) {
        if (!f.active() || s.overworld().getGameTime() >= f.startTick) return;
        standDown(d, f);
        Space.fire(s, f, "abort");
    }

    @Override public String abort(ServerPlayer p, BlockPos mount) {
        SpaceData d = SpaceData.get(p.server);
        if (d.broken()) return BROKEN;
        Flight f = d.activeFlightAt(mount);
        if (f == null) return "There is no countdown to stop.";
        if (!OwnerKey.isMember(f.owner, p.getUUID()) && !p.hasPermissions(2)) return "This countdown belongs to " + OwnerKey.name(p.server, f.owner) + ".";
        if (p.server.overworld().getGameTime() >= f.startTick) return "The engines have already lit: it cannot be stopped now.";
        standDown(d, f);
        Space.fire(p.server, f, "abort");
        return "";
    }

    @Override public String testFire(ServerPlayer p, UUID vehicle, BlockPos at) {
        if (!open() && !Big.on()) return OFF;
        SpaceData d = SpaceData.get(p.server);
        if (d.broken()) return BROKEN;
        Vehicle v = vehicle == null ? null : d.vehicles.get(vehicle);
        if (v == null) return "Pick a rocket to test: build a Cricket or a Heron on a launch mount first.";
        if (!OwnerKey.isMember(v.owner, p.getUUID())) return "This rocket belongs to " + OwnerKey.name(p.server, v.owner) + ".";
        if (Big.ARGOSY.equals(v.type)) return "The Argosy is tested with its booster: test fire the Anvil.";
        if (Big.ANVIL.equals(v.type) ? !Big.on() : !open()) return OFF;
        String busy = busy(p.server, d, v, true);
        if (!busy.isEmpty()) return busy;
        String fuel = fuel(v);
        if (!fuel.isEmpty()) return fuel + " A test burns a few seconds and keeps the load.";
        SiteRec here = d.piece(at);
        boolean onMount = at.equals(v.mountPos) && here != null && here.piece().equals("launch_mount");
        if (!onMount && (count(d, v.owner, "flame_deflector", at, TEST_SITE) < 2 || count(d, v.owner, "propellant_tank", at, TEST_SITE) < 1))
            return "An engine test site needs 2 of your own Flame Deflectors and 1 Propellant Tank within " + TEST_SITE + " blocks (sold by Hartmann Machine Tools).";
        if (d.activeFlightAt(at) != null) return "A test or launch is already running here.";
        String limit = limits(d, v.owner);
        if (!limit.isEmpty()) return limit;
        Flight f = flight(p, v, Profiles.STATIC_FIRE, at, at);
        f.reveal.putBoolean("onMount", onMount);
        if (Big.ANVIL.equals(v.type)) {
            // the ship is in the test only when it really stands on this booster: built, on the mount, not in orbit
            Vehicle ship = onMount ? Big.ship(d, v.mountPos, v.owner) : null;
            f.reveal.putBoolean("upper", ship != null && (ship.state == Vehicle.State.READY || ship.state == Vehicle.State.NEEDS_SERVICE));
            var tower = onMount ? net.indcomplex.space.site.Tower.find(d, v.mountPos, v.owner) : null;
            if (tower != null)          // the same stand yaw the client uses for the standing stack
                f.reveal.putFloat("yaw", (float) Math.toDegrees(Math.atan2(-(v.mountPos.getX() - tower.base().getX()), v.mountPos.getZ() - tower.base().getZ())));
        } else
        f.reveal.putBoolean("upper", Kits.HERON.equals(v.type) && Outcome.missing(Kits.HERON_UPPER, v.upper, v.upperBought).isEmpty());
        begin(p.server, d, v, f);
        return "";
    }

    static String clock(long seconds) { return seconds >= 60 ? seconds / 60 + " min " + seconds % 60 + " s" : seconds + " s"; }

    @Override public CompoundTag status(MinecraftServer s, BlockPos mount) {
        CompoundTag t = new CompoundTag();
        List<String> l = new ArrayList<>();
        SpaceData d = SpaceData.get(s);
        Flight f = d.broken() ? null : d.activeFlightAt(mount);
        if (d.broken()) l.add(BROKEN);
        else if (f != null) {
            long now = s.overworld().getGameTime() - f.startTick;
            t.putInt("t", (int) now);
            t.putBoolean("running", true);
            l.add(now < 0 ? "Countdown: T-" + (-now + 19) / 20 + " s. Abort is possible until ignition." : "T+" + clock(now / 20));
            MissionProfile plan = Profiles.get(f.profile);
            if (plan != null)
                for (MissionProfile.Event e : plan.events(f))
                    if (e.tick() <= now) l.add(e.label());
        } else {
            Vehicle v = d.vehicleOnMount(mount);
            SiteRec mountHere = d.piece(mount);
            String who = v != null ? v.owner : mountHere == null ? "" : mountHere.owner();
            if (v != null && Big.ANVIL.equals(v.type)) { l.addAll(BigLaunch.stackLines(s, d, v)); v = null; }
            if (!who.isEmpty()) l.addAll(BigLaunch.returnLines(s, d, mount, who));
            if (v != null && !Big.isBig(v.type)) {
                String no = open() ? ready(s, d, v) : OFF;
                if (no.isEmpty()) no = Assembly.launchProblem(s, d, mount, v.owner);   // the same site rules GO is checked against
                l.add(no.isEmpty() ? vehicleName(v) + " is good to go." : no);
                boolean heron = Kits.HERON.equals(v.type);
                long fuel = Outcome.value(Kits.propellant(v.type));
                if (heron) {
                    l.add("At stake: booster $" + Outcome.value(Kits.HERON_BOOSTER) + " (lost if the flight fails or the landing does).");
                    l.add("Used up on every flight: upper stage and fairing $" + Outcome.value(Kits.HERON_UPPER) + ", propellant $" + fuel + ".");
                    CompoundTag offer = SpaceApi.money.accepted(s, v.owner);
                    if (offer.isEmpty()) l.add("No government job accepted: this flight earns nothing. Accept one at your Flight Console.");
                    for (var x : SpaceApi.money.quote(s, v.owner).getList("lines", net.minecraft.nbt.Tag.TAG_STRING)) l.add(x.getAsString());
                } else l.add("Each hop uses $" + fuel + " of propellant. The Cricket earns nothing: it is for the fun and the practice.");
                l.addAll(heron ? 3 : 2, Outcome.odds(s, v).lines());                  // after the stake, so that is on screen first
            }
            Flight last = null;
            for (Flight x : d.flights.values())
                if (!x.active() && x.mountPos.equals(mount) && (last == null || x.startTick > last.startTick)) last = x;
            if (last != null)
                for (var x : last.reveal.getList("report", net.minecraft.nbt.Tag.TAG_STRING)) l.add("Last time: " + x.getAsString());
        }
        ListTag out = new ListTag();
        for (String line : l) out.add(StringTag.valueOf(line));
        t.put("lines", out);
        return t;
    }
}
