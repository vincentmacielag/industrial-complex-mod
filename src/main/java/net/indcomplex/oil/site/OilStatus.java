/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.Lanes;
import net.minecraft.server.MinecraftServer;

public final class OilStatus {
    private OilStatus() {}

    public static final int GOOD = 0, PART = 1, STOPPED = 2;
    /** where the line's button goes: the desk's tabs, or the Machines screen; NONE = no button */
    public static final int NONE = -1, BARRELS = 0, SHIPPING = 1, PEOPLE = 2, BUY = 3, MACHINES = 4;

    public record Line(int state, String text, int fix) {}

    public static Line of(MinecraftServer server, RefinerySite s) {
        if (!Lanes.on("oil")) return new Line(STOPPED, "Not earning: the oil business is switched off on this server.", NONE);
        if (!s.facility) return Facility.ordered(server, s.plot)
                ? new Line(STOPPED, "Not earning yet: the refinery building is being built. Stay near the plot.", NONE)
                : new Line(STOPPED, "Not earning: there is no refinery building. Order it first.", BUY);
        OilPlantData.Plant pl = OilPlantData.get(server).plant(s.plot);
        long now = server.overworld().getGameTime();

        // crude out of the ground, and the unit that starts everything
        if (!s.units.containsValue(UnitKind.CRUDE_UNIT))
            return stop(server, s, "no Main Refinery Unit stands on an orange spot.", BUY);
        if (OilUnits.active(s, pl, UnitKind.CRUDE_UNIT, now).isEmpty()) {
            if (s.units.entrySet().stream().allMatch(e -> e.getValue() != UnitKind.CRUDE_UNIT || pl.off.contains(e.getKey())))
                return stop(server, s, "the Main Refinery Unit is switched off.", MACHINES);
            return stop(server, s, "nothing is refined. " + person(server, s, Role.REFINERY_OPERATOR), PEOPLE);
        }
        if (pl.limit[Product.REFINED.ordinal()] >= 0 && OilUnits.room(s, pl, Product.REFINED) == 0 && s.amount(Product.REFINED) < s.capacity(Product.REFINED))
            return stop(server, s, "the refined oil you asked for is there. Raise that amount.", MACHINES);

        // tanks to barrels to the depot
        int depot = sum(s.depot);
        if (depot >= RefinerySite.DEPOT_CAP) return stop(server, s, "the barrel depot is full. " + cap(selling(server, s)), s.shipping == RefinerySite.Shipping.STAFF_SELLS ? BARRELS : SHIPPING);
        if (!s.units.containsValue(UnitKind.FILLER)) return stop(server, s, "no Barrel Filler stands on the white spot.", BUY);
        if (OilUnits.active(s, pl, UnitKind.FILLER, now).isEmpty())
            return stop(server, s, "nothing is put in barrels. " + person(server, s, Role.BARREL_FILLER), PEOPLE);
        if (!s.staff.contains(Role.DEPOT_LOADER))
            return stop(server, s, "filled barrels stay at the filler. " + person(server, s, Role.DEPOT_LOADER), PEOPLE);

        // depot to money
        if (s.shipping != RefinerySite.Shipping.STAFF_SELLS) return stop(server, s, selling(server, s), SHIPPING);
        if (!s.staff.contains(Role.DRIVER)) return stop(server, s, "nobody sells your barrels. " + person(server, s, Role.DRIVER), PEOPLE);
        // an empty crude tank alone is normal: the unit takes it all in the step it comes up
        if (depot == 0 && s.amount(Product.CRUDE) == 0 && (s.pumpjacks.isEmpty() || s.pumpedLast == 0))
            return s.pumpjacks.isEmpty() ? stop(server, s, "no pumpjack brings crude oil up.", BUY)
                    : stop(server, s, "waiting for crude oil from the pumpjacks.", NONE);
        String driver = OilStaff.status(server, s, Role.DRIVER);
        if (depot > 0 && driver.startsWith("Waiting: today")) return new Line(PART, "Earned what it can today. " + cap(driver.substring(9)), BARRELS);
        return new Line(GOOD, "Earning: the driver sells your barrels as they arrive.", NONE);
    }

    /** Why finished barrels are not sold by themselves. */
    private static String selling(MinecraftServer server, RefinerySite s) {
        return switch (s.shipping) {
            case STAFF_SELLS -> s.staff.contains(Role.DRIVER) ? "wait for the driver, or sell on the Barrels tab." : "sell on the Barrels tab, or hire the Shipping Driver.";
            case KEEP -> "finished barrels are kept in the depot, not sold.";
            case OWN_COMPANY -> {
                String missing = OilPickup.missing(server, s);
                String only = "barrels are not sold: your trucks only store them";
                if (!missing.isEmpty()) yield only + ", and " + (missing.equals(OilPickup.NO_TRUCK) ? "you have no truck."
                        : missing.equals(OilPickup.NO_DRIVER) ? "you have no truck driver (Shipping co)." : "no port or airport is in reach.");
                // a full load waits: say what the last try was told
                yield OilPickup.waiting(s) >= OilPickup.LEAST ? only + ". " + OilPickup.note(server, s)
                        : only + "; they come at " + OilPickup.LEAST + " barrels (" + OilPickup.waiting(s) + " now).";
            }
        };
    }

    private static String person(MinecraftServer server, RefinerySite s, Role r) {
        return r.title + ": " + OilStaff.status(server, s, r);
    }

    private static Line stop(MinecraftServer server, RefinerySite s, String why, int fix) {
        String pipe = OilStaff.pipeLine(s);
        if (!pipe.isEmpty())
            return new Line(PART, "Only spare crude sells (" + OilLand.money(s.pipeLast * (72_000L / OilSiteModule.EVERY) * OilStaff.PIPE_PRICE) + " an hour). " + cap(why), fix);
        return new Line(STOPPED, "Not earning: " + why, fix);
    }

    private static String cap(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private static int sum(int[] a) { int n = 0; for (int x : a) n += x; return n; }
}
