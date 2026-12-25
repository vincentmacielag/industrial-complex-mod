/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight;

import net.indcomplex.IndComplex;
import net.indcomplex.space.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/**
 * Moves every running flight on by game time and fires its events once. No chunks, no entities, no player needed after
 * ignition. Everything a flight needs is in its record, so a restart carries on where it stopped.
 */
public final class FlightTick {
    private FlightTick() {}
    private static final int KEEP_DONE = 20;
    /** A countdown nobody is watching stops after this many ticks. */
    private static final int ALONE_TICKS = 100;
    private static final Map<UUID, Integer> alone = new HashMap<>();

    public static void tick(MinecraftServer s) {
        SpaceData d = SpaceData.get(s);
        if (d.broken()) return;
        long now = s.overworld().getGameTime();
        for (Flight f : new ArrayList<>(d.flights.values())) {
            if (!f.active()) continue;
            try { step(s, d, f, now - f.startTick, true); }
            catch (Throwable ex) { IndComplex.LOG.error("space flight {} could not be moved on", f.id, ex); }
        }
    }

    /** One flight, t ticks after ignition. tell = false: the self-check, which must not reach the listeners. */
    public static void replay(SpaceData d, Flight f, long t) { if (t >= 0) step(null, d, f, t, false); }

    static void step(MinecraftServer s, SpaceData d, Flight f, long t, boolean tell) {
        MissionProfile p = Profiles.get(f.profile);
        if (p == null) return;   // unknown plan (older jar): leave the record alone
        if (t < 0) {
            if (f.vehicleIds.isEmpty() || watched(s, d, f)) { alone.remove(f.id); return; }
            if (alone.merge(f.id, 1, Integer::sum) >= ALONE_TICKS) {
                alone.remove(f.id);
                LaunchControl.standDown(d, f);
                report(f, List.of("The countdown was stopped because nobody was at the site. Nothing was used up."));
                if (tell) Space.fire(s, f, "abort");
            }
            return;
        }
        alone.remove(f.id);
        if (f.state == Flight.State.COUNTDOWN) { f.state = Flight.State.FLYING; d.changed(); }
        reveal(d, f, t);
        List<MissionProfile.Event> ev = p.events(f);
        while (f.fired < ev.size() && ev.get(f.fired).tick() <= t) {
            MissionProfile.Event e = ev.get(f.fired++);
            happen(d, f, e.name());
            d.changed();
            if (tell) Space.fire(s, f, e.name());
            if (!f.active()) break;
        }
    }

    /** A countdown needs one of the owners near the mount (or at one of their consoles). */
    private static boolean watched(MinecraftServer s, SpaceData d, Flight f) {
        for (ServerPlayer p : OwnerKey.online(s, f.owner)) {
            if (p.serverLevel() != s.overworld()) continue;
            if (p.blockPosition().closerThan(f.mountPos, LaunchControl.ALONE)) return true;
            for (SiteRec r : d.pieces())
                if (r.piece().equals("flight_console") && r.owner().equals(f.owner) && p.blockPosition().closerThan(r.pos(), 16)) return true;
        }
        return false;
    }

    /** Tells the record (and so the clients) about what goes wrong, when it goes wrong and not before. */
    private static void reveal(SpaceData d, Flight f, long t) {
        CompoundTag o = f.outcome, r = f.reveal;
        String fail = o.getString("fail");
        if (!fail.isEmpty() && !r.contains("fail") && t >= o.getInt("failAt")) {
            r.putString("fail", fail); r.putInt("failAt", o.getInt("failAt"));
            d.changed();
        }
        int out = o.contains("out") ? o.getInt("out") : -1;
        boolean earlier = fail.isEmpty() || fail.equals("hard") || fail.equals("miss") || o.getInt("outAt") < o.getInt("failAt");
        if (out > 0 && earlier && !r.contains("out") && t >= o.getInt("outAt")) {
            r.putInt("out", out); r.putInt("outAt", o.getInt("outAt"));
            d.changed();
        }
    }

    private static void happen(SpaceData d, Flight f, String event) {
        if (Big.isProfile(f.profile)) {
            if (event.equals("abort")) LaunchControl.standDown(d, f);
            net.indcomplex.space.flight.big.BigFlight.happen(d, f, event);
            if (event.equals("done")) prune(d, f.owner);
            return;
        }
        switch (event) {
            case "liftoff" -> useUp(d, f);
            case "abort" -> {
                LaunchControl.standDown(d, f);
                report(f, Outcome.report("abort", LaunchControl.odds(f)));
            }
            case "ascent_fail" -> { lose(d, f); report(f, Outcome.report("ascent", LaunchControl.odds(f))); }
            case "booster_lost" -> { lose(d, f); report(f, Outcome.report(f.reveal.getString("fail"), LaunchControl.odds(f))); }
            case "done" -> finish(d, f);
            default -> {}
        }
    }

    /** At liftoff the propellant and the upper stage are gone for good. */
    private static void useUp(SpaceData d, Flight f) {
        for (UUID id : f.vehicleIds) {
            Vehicle v = d.vehicles.get(id);
            if (v == null) continue;
            var need = Kits.propellant(v.type);
            v.oxygen = Math.max(0, v.oxygen - need.get(Kits.OXYGEN));
            v.kerosene = Math.max(0, v.kerosene - need.get(Kits.KEROSENE));
            v.upper = new ListTag();
            v.upperBought = new CompoundTag();
        }
    }
    /** The booster is destroyed: its record goes, so the mount is free for a new one. */
    private static void lose(SpaceData d, Flight f) {
        for (UUID id : f.vehicleIds) d.vehicles.remove(id);
    }
    private static void report(Flight f, List<String> lines) {
        ListTag l = new ListTag();
        for (String x : lines) l.add(StringTag.valueOf(x));
        f.reveal.put("report", l);
    }

    private static void finish(SpaceData d, Flight f) {
        String fail = f.reveal.getString("fail");
        f.state = fail.equals("ascent") ? Flight.State.FAILED : Flight.State.DONE;
        boolean test = f.profile.equals(Profiles.STATIC_FIRE);
        for (UUID id : f.vehicleIds) {
            Vehicle v = d.vehicles.get(id);
            if (v == null || v.state != Vehicle.State.FLYING) continue;
            if (test) {
                v.state = LaunchControl.before(f);
                v.staticFired = true;
                report(f, List.of("Static fire passed: the engines are checked for the next launch."));
                continue;
            }
            v.state = Vehicle.State.NEEDS_SERVICE;
            v.flights++; v.goodLandings++;
            v.serviced = false; v.staticFired = net.indcomplex.progress.Effects.ofKey(net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer(), v.owner, "r4b");
            v.restPos = f.padPos;
            report(f, List.of("Good landing. Service it on the mount before the next flight."));
        }
        prune(d, f.owner);
    }

    private static void prune(SpaceData d, String owner) {
        List<Flight> old = new ArrayList<>();
        for (Flight f : d.flights.values()) if (!f.active() && f.owner.equals(owner)) old.add(f);
        old.sort(Comparator.comparingLong(f -> f.startTick));
        for (int i = 0; i < old.size() - KEEP_DONE; i++) d.flights.remove(old.get(i).id);
    }
}
