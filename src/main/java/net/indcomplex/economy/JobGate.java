/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import java.util.Map;

public final class JobGate {
    private JobGate() {}
    private static final Map<String, Integer> REP = Map.ofEntries(
            Map.entry("armored_truck", 30), Map.entry("patrol_boat", 40), Map.entry("apc", 60), Map.entry("tactical_missile", 70),
            Map.entry("cargo_freighter", 90), Map.entry("anti_ship_missile", 90),
            Map.entry("helicopter", 100), Map.entry("transport_helicopter", 105), Map.entry("attack_helicopter", 115),
            Map.entry("heavy_lift_helicopter", 190), Map.entry("fighter_jet", 230), Map.entry("tank", 285), Map.entry("gunboat", 285),
            Map.entry("stealth_jet", 400),
            Map.entry("interceptor_missile", 90), Map.entry("missile_battery", 230), Map.entry("array_radar", 230),   // 042 airdef
            Map.entry("rocket_engine", 450), Map.entry("recon_satellite", 500), Map.entry("comms_satellite", 560),
            Map.entry("gps_satellite", 620), Map.entry("orbital_rocket", 700));

    /** Rep points needed to run the job producing this item (0 = open). */
    public static int repFor(String outputPath) { return REP.getOrDefault(outputPath, 0); }
    public static int repFor(net.minecraft.world.item.Item out) {
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(out).getPath();
        return repFor(id);
    }
    public static String tierName(int rep) { return EconData.TIER_NAMES[EconData.tierOf(rep)]; }
}
