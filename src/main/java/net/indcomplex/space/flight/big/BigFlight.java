/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight.big;

import net.indcomplex.space.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

import java.util.UUID;

/**
 * What an event of a big flight does to the records. FlightTick hands every event of Big.ASCENT and Big.RETURN here
 * instead of to the Heron rules: each one runs once, also over a restart (Flight.fired is saved with the records, and each
 * change below does nothing when it has already been made). "abort" is stood down by FlightTick itself.
 */
public final class BigFlight {
    private BigFlight() {}

    public static void happen(SpaceData d, Flight f, String event) {
        switch (event) {
            case "liftoff" -> takePropellant(d, f);
            case "abort" -> report(f, "The computer shut the engines down before liftoff. Nothing was lost.",
                    "Test fire the stack on the mount before you try again, and use grade A or B engines.");
            case "ascent_fail" -> {
                remove(d, f, Big.ANVIL); remove(d, f, Big.ARGOSY);
                report(f, "The stack broke up on the way up. The Anvil, the Argosy, the load and the propellant are gone.",
                        rebuild(Big.ANVIL, Big.ARGOSY),
                        "Cause: an engine fault. Grade A or B engines and a static fire make this less likely.");
            }
            case "booster_lost" -> {
                remove(d, f, Big.ANVIL);
                report(f, (f.reveal.getString("fail").equals("hard") ? "The booster struck the tower arms" : "The booster missed the tower")
                                + " and was destroyed. The ship goes on: the load still reaches orbit.",
                        chanceLine("catch", f) + " Build a new Anvil on the mount.", rebuild(Big.ANVIL));
            }
            case Big.SHIP_LOST -> {
                remove(d, f, Big.ARGOSY);
                report(f, switch (f.reveal.getString("fail")) {
                            case "ascent" -> "The ship broke up during entry.";
                            case "hard" -> "The ship struck the tower arms and was destroyed.";
                            default -> "The ship missed the flip and was destroyed.";
                        },
                        chanceLine("return", f) + " Build a new Argosy on the mount.", rebuild(Big.ARGOSY));
            }
            case "done" -> finish(d, f);
            default -> {}
        }
    }

    private static String rebuild(String... types) {
        long sum = 0;
        for (String t : types) sum += net.indcomplex.space.site.AssemblyCost.value(t);
        return "Lost: $" + String.format("%,d", sum) + " in parts and assembly.";
    }

    private static String chanceLine(String what, Flight f) {
        return "The " + what + " chance was " + Math.round(f.extra.getDouble("chance") * 1000) / 10.0 + "%.";
    }

    /** The stack's propellant is in the Anvil's record. */
    private static void takePropellant(SpaceData d, Flight f) {
        for (UUID id : f.vehicleIds) {
            Vehicle v = d.vehicles.get(id);
            if (v == null || !Big.ANVIL.equals(v.type) || f.extra.getBoolean("fuelTaken")) continue;
            f.extra.putBoolean("fuelTaken", true);
            v.oxygen = Math.max(0, v.oxygen - Big.STACK_OXYGEN);
            Big.setMethane(v, Big.methane(v) - Big.STACK_METHANE);
        }
    }

    private static Vehicle of(SpaceData d, Flight f, String type) {
        for (UUID id : f.vehicleIds) {
            Vehicle v = d.vehicles.get(id);
            if (v != null && type.equals(v.type)) return v;
        }
        return null;
    }
    private static void remove(SpaceData d, Flight f, String type) {
        Vehicle v = of(d, f, type);
        if (v != null) d.vehicles.remove(v.id);
    }

    private static void finish(SpaceData d, Flight f) {
        boolean ascent = Big.ASCENT.equals(f.profile);
        String fail = f.reveal.getString("fail");
        f.state = fail.equals("ascent") ? Flight.State.FAILED : Flight.State.DONE;
        Vehicle booster = of(d, f, Big.ANVIL), ship = of(d, f, Big.ARGOSY);
        if (ascent) {
            if (booster != null && booster.state == Vehicle.State.FLYING) {
                caught(booster);
                report(f, "The tower caught the booster. Service it on the mount before the next flight.");
            }
            if (ship != null && ship.state == Vehicle.State.FLYING) {
                Big.setInOrbit(ship, true);
                report(f, "The Argosy is in orbit. Bring it home when you are ready.");
            }
        } else if (ship != null && ship.state == Vehicle.State.FLYING) {
            ship.extra.remove("orbit");
            caught(ship);
            report(f, "The tower caught the ship. Service it before the next flight.");
        }
    }

    /** Back on the mount, waiting for its service. */
    private static void caught(Vehicle v) {
        v.state = Vehicle.State.NEEDS_SERVICE;
        v.flights++; v.goodLandings++;
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        v.serviced = false; v.staticFired = server != null && net.indcomplex.progress.Effects.ofKey(server, v.owner, "r4b");
        v.restPos = null;
        v.readyAt = 0;
    }

    /** Adds lines to the report the screens show. */
    private static void report(Flight f, String... lines) {
        ListTag l = f.reveal.getList("report", net.minecraft.nbt.Tag.TAG_STRING);
        for (String x : lines) l.add(StringTag.valueOf(x));
        f.reveal.put("report", l);
    }

    /** Once per owner; true the first time. Kept in the same bag as the other firsts. */
    static boolean first(SpaceData d, String owner, String key) {
        CompoundTag all = d.bag(SpaceData.BAG_FIRSTS), mine = all.getCompound(owner);
        if (mine.getBoolean(key)) return false;
        mine.putBoolean(key, true);
        all.put(owner, mine);
        d.changed();
        return true;
    }
}
