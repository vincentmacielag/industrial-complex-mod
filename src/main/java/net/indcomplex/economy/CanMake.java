/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

public final class CanMake {
    private CanMake() {}

    public static Set<String> items(MinecraftServer s, ServerPlayer p) {
        Set<String> types = new HashSet<>();
        ShopRegistry reg = ShopRegistry.get(s);
        for (ShopRegistry.Rec r : reg.recs.values())
            if (!types.contains(r.snap.getString("typeId")) && reg.mayUse(s, p, r)) types.add(r.snap.getString("typeId"));
        Set<String> out = new HashSet<>();
        for (MachineType m : MachineType.values()) {
            if (!types.contains(m.id)) continue;
            List<Job> jobs = Jobs.forMachine(m);
            if (jobs != null) for (Job j : jobs) if (Sizing.fits(m, j)) out.add(Prices.idOf(j.output().get()));
        }
        return out;
    }
}
