/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.clients.avionics;

import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class AvionicsGoods {
    private AvionicsGoods() {}

    /** The three customers this list names. They are invented; the order code defines them under these ids. */
    public static final String AIRCRAFT = "larkwing_avionics", SPACE = "tessaly_orbital", DEFENSE = "wrenfield_defense";
    public static final String AIRCRAFT_NAME = "Larkwing Avionics", SPACE_NAME = "Tessaly Orbital", DEFENSE_NAME = "Wrenfield Defense Electronics";

    /** small / big = suggested units in a small and a large order. */
    public record Good(String id, int small, int big, List<String> buyers) {
        public long listPrice() { return Prices.base("indcomplex:" + id); }

        /** Parts and supplies for one unit, at list price (one step down: chips count their wafers). */
        public long materialCost() {
            Job j = Jobs.get(id);
            if (j == null) return 0;
            double sum = 0;
            for (Job.Input in : j.inputs()) {
                ItemStack[] alt = in.ingredient().getItems();
                if (alt.length > 0) sum += Prices.base(BuiltInRegistries.ITEM.getKey(alt[0].getItem()).toString()) * (double) in.count();
            }
            return Math.round(sum / j.outCount());
        }

        /** Machine seconds for one unit over the whole chain made in the fab and on the electronics line. */
        public int machineSeconds() { return (int) Math.round(seconds(id)); }
    }

    /** Other parts (boards, enclosures, plain chips) count as stock and add no time. */
    private static double seconds(String id) {
        Job j = Jobs.get(id);
        if (j == null) return 0;
        double s = j.ticks() / 20.0;
        for (Job.Input in : j.inputs()) {
            ItemStack[] alt = in.ingredient().getItems();
            if (alt.length == 0) continue;
            String p = BuiltInRegistries.ITEM.getKey(alt[0].getItem()).getPath();
            if (Avionics.ITEMS.containsKey(p) || net.indcomplex.chips.ChipJobs.ITEMS.containsKey(p)) s += seconds(p) * in.count();
        }
        return s / j.outCount();
    }

    public static final List<Good> ALL = List.of(
            new Good("rad_processor_chip", 16, 128, List.of(SPACE, DEFENSE)),
            new Good("rad_memory_chip", 32, 256, List.of(SPACE, DEFENSE)),
            new Good("signal_chip", 32, 256, List.of(AIRCRAFT, SPACE, DEFENSE)),
            new Good("hightemp_power_chip", 32, 320, List.of(AIRCRAFT)),
            new Good("inertial_sensor_chip", 32, 256, List.of(AIRCRAFT, DEFENSE)),
            new Good("crypto_chip", 24, 192, List.of(SPACE, DEFENSE)),
            new Good("flight_computer", 4, 24, List.of(AIRCRAFT, SPACE)),
            new Good("engine_control_unit", 8, 48, List.of(AIRCRAFT)),
            new Good("inertial_nav_unit", 4, 24, List.of(AIRCRAFT, SPACE)),
            new Good("star_tracker", 2, 16, List.of(SPACE)),
            new Good("satcom_unit", 4, 24, List.of(SPACE, DEFENSE)),
            new Good("encrypted_radio", 8, 48, List.of(DEFENSE, AIRCRAFT)));
}
