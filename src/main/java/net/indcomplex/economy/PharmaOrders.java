/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.SpecialJobs;
import net.indcomplex.pharma.Meds;
import net.indcomplex.pharma.PharmaJobs;

import java.util.HashSet;
import java.util.Set;

public final class PharmaOrders {
    private PharmaOrders() {}
    /** A clean room puts this grade on medicine; shop and loot medicine has none. Medicine orders ask for MIN or better. */
    public static final int MADE = 1, MIN_GRADE = 2;
    public static final String ONLY_NEW = "Clean room made only: medicine from your Pharma Clean Room counts. "
            + "Shop, loot and older medicine has no mark: keep it, use it or sell it.";

    private static Set<String> equipment;

    private static String path(String item) { return item.substring(item.indexOf(':') + 1); }

    public static boolean medicine(String item) { return Meds.LEGAL.contains(path(item)) && (item.indexOf(':') < 0 || item.startsWith("indcomplex:")); }

    private static synchronized Set<String> equipment() {
        if (equipment == null) {
            equipment = new HashSet<>();
            for (var r : PharmaJobs.ROWS) if (r.kind().equals(MachineType.Kind.PHARMA.name()) && SpecialJobs.LEFT_BAY.contains(r.id())) equipment.add(r.id());
        }
        return equipment;
    }

    /** Medicine, or pharma equipment only a clean room builds. */
    public static boolean cleanRoom(String item) { return medicine(item) || item.startsWith("indcomplex:") && equipment().contains(path(item)); }
}
