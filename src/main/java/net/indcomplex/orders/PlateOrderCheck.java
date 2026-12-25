/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.orders;

import net.indcomplex.economy.Prices;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.PlateMill;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;

import java.util.HashSet;
import java.util.List;

public final class PlateOrderCheck {
    private PlateOrderCheck() {}

    public static boolean run(boolean mill) {
        Item vise = Prices.item("indcomplex:precision_vise");
        Item plate = Materials.PLATE.get(Metal.STEEL).get(), ingot = Materials.INGOT.get(Metal.STEEL).get();
        Planner.Spot s = new Planner.Spot();
        s.pos = BlockPos.ZERO; s.type = MachineType.PLATE_MILL; s.reachable = true;
        s.jobs.add(PlateMill.jobId(Metal.STEEL));
        Planner.Result r = Planner.plan(0, vise, 1, -1, new Planner.Ledger(), mill ? List.of(s) : List.of(), new HashSet<>());
        return mill ? !r.missing.containsKey(plate) && r.missing.containsKey(ingot) : r.missing.containsKey(plate) && !r.noMachine.containsKey(plate);
    }
}
