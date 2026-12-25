/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.indcomplex.machine.MachineType;

/** The six generator tiers: how far they reach and what they burn. */
public enum Gen {
    PORTABLE(MachineType.GEN_PORTABLE, 16, "Coal, charcoal, wood or a jerrycan", 24000, false),
    DIESEL(MachineType.GEN_DIESEL, 32, "Gasoline barrel or jerrycan", 48000, false),
    SOLAR(MachineType.GEN_SOLAR, 24, "Sunlight (add Battery Banks next to it for the night)", 0, true),
    WIND(MachineType.GEN_WIND, 40, "Wind: needs open sky above, no fuel", 0, true),
    STEAM(MachineType.GEN_STEAM, 64, "Water buckets + coal, wood or gasoline barrels", 72000, false),
    GAS(MachineType.GEN_GAS, 96, "Gasoline barrels or jet fuel barrels", 144000, false),
    REACTOR(MachineType.GEN_REACTOR, 128, "Reactor fuel assemblies", 576000, false),
    FUSION(MachineType.GEN_FUSION, 192, "Fusion fuel cells", 576000, false);

    public final MachineType type;
    public final int range;
    public final String fuelText;
    public final int cap;          // fuel tank in ticks of running time
    public final boolean free;     // no fuel
    Gen(MachineType t, int range, String fuelText, int cap, boolean free) { this.type = t; this.range = range; this.fuelText = fuelText; this.cap = cap; this.free = free; }

    public static Gen of(MachineType t) {
        for (Gen g : values()) if (g.type == t) return g;
        return null;
    }

    /** How many ticks of running one item gives this generator (0 = not accepted). */
    public int burnTicks(net.minecraft.world.item.ItemStack s) {
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
        boolean barrel = id.equals("indcomplex:fuel_barrel"), jet = id.equals("indcomplex:jet_fuel_barrel");
        int vanilla = s.getBurnTime(null);
        if (this == REACTOR) return id.equals("indcomplex:reactor_fuel_assembly") ? 144000 : 0;
        if (this == FUSION) return id.equals("indcomplex:fusion_fuel_cell") ? 144000 : 0;
        return switch (this) {
            case PORTABLE -> vanilla > 0 && !s.hasCraftingRemainingItem() ? vanilla * 2 : barrel ? 24000 : 0;
            case DIESEL -> barrel ? 24000 : jet ? 30000 : 0;
            case STEAM -> barrel ? 36000 : vanilla > 0 && !s.hasCraftingRemainingItem() ? vanilla * 3 : 0;
            case GAS -> barrel ? 36000 : jet ? 60000 : 0;
            default -> 0;
        };
    }
    /** Ticks per litre in a jerrycan. */
    public int litreTicks() { return this == DIESEL ? 700 : this == PORTABLE ? 600 : this == GAS ? 900 : this == STEAM ? 900 : 0; }
}
