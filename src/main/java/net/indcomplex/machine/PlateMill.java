/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.List;

public final class PlateMill {
    private PlateMill() {}

    public static final Metal[] METALS = {Metal.STEEL, Metal.ALUMINUM, Metal.TITANIUM, Metal.INCONEL};
    private static final int[] SECS = {8, 6, 12, 16};

    public static String jobId(Metal m) { return "roll_" + m.id + "_plate"; }

    static boolean off(MachineType t) { return t.kind == MachineType.Kind.ROLL && !net.indcomplex.core.Lanes.on("platemill"); }

    /** Plate the mill rolls. */
    public static boolean rolled(net.minecraft.world.item.Item it) {
        for (Metal m : METALS) if (Materials.PLATE.get(m).get() == it) return true;
        return false;
    }

    public static void init() {
        for (int i = 0; i < METALS.length; i++) {
            Metal m = METALS[i];
            // not graded: a rolled plate stacks with bought and crafted plate
            Jobs.register(new Job(jobId(m), () -> Materials.PLATE.get(m).get(), 1, MachineType.Kind.ROLL, 1,
                    List.of(new Job.Input(() -> Ingredient.of(Materials.INGOT.get(m).get()), 2)), SECS[i] * 20, m, false));
        }
        PlateMillCheck.register();
    }
}
