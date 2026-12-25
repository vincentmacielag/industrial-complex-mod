/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.Sizing;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@EventBusSubscriber(modid = IndComplex.MODID)
public final class FoundationCheck {
    private FoundationCheck() {}

    static {
        Checks.add("foundation", r -> {
            List<String> in = new ArrayList<>(), out = new ArrayList<>(), twice = new ArrayList<>();
            look(in, out, twice);
            r.check("every job input exists and has a price", in.isEmpty(), in);
            r.check("every job output exists and has a price", out.isEmpty(), out);
            r.check("no job id twice", twice.isEmpty(), twice);
            List<String> none = noMachine();
            r.check("every job can be made", none.isEmpty(), none);
            List<String> imports = new ArrayList<>(List.of("logic_chip", "memory_chip", "power_chip"));
            if (net.indcomplex.core.Lanes.on("fab")) imports.addAll(List.of("processor_chip", "ai_chip", "accelerator_card"));
            for (String chip : imports) {
                String id = Prices.ind(chip);
                long day = 1, ask = Catalog.unit("volt_wire", id, day, 64);
                r.check("Volt & Wire sells " + chip + " above what any buyer pays", ask > 0 && ask > Prices.topBid(id, day), ask + " / " + Prices.topBid(id, day));
            }
            r.done();
        });
    }

    private static final Set<String> OLD_UNMAKEABLE = Set.of();

    /** Ids of jobs that no machine can run: wrong tier, wrong machine, or too big for every machine of that kind. */
    private static List<String> noMachine() {
        List<String> none = new ArrayList<>();
        for (Job j : Jobs.all()) {
            boolean any = false;
            for (MachineType t : MachineType.values()) if (t.canRun(j) && Sizing.fits(t, j)) { any = true; break; }
            if (!any && !OLD_UNMAKEABLE.contains(j.id())) none.add(j.id() + " (" + j.kind() + " tier " + j.minTier() + ")");
        }
        return none;
    }

    private static void look(List<String> in, List<String> out, List<String> twice) {
        Set<String> ids = new HashSet<>();
        for (Job j : Jobs.forPricing()) {
            if (!ids.add(j.id())) twice.add(j.id());
            var made = j.output().get();
            if (made == Items.AIR || made == Items.BARRIER || !Prices.priced(Prices.idOf(made))) out.add(j.id());
            for (Job.Input i : j.inputs()) {
                ItemStack[] items = i.ingredient().getItems();
                if (items.length == 0 || items[0].is(Items.BARRIER) || !Prices.priced(Prices.idOf(items[0].getItem()))) {
                    in.add(j.id() + " needs " + (items.length == 0 ? "nothing that exists" : Prices.idOf(items[0].getItem())));
                }
            }
        }
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent e) {
        List<String> in = new ArrayList<>(), out = new ArrayList<>(), twice = new ArrayList<>();
        look(in, out, twice);
        if (!in.isEmpty() || !out.isEmpty() || !twice.isEmpty()) IndComplex.LOG.warn("job table: inputs without a price {}, outputs without a price {}, ids twice {}", in, out, twice);
        List<String> none = noMachine();
        if (!none.isEmpty()) IndComplex.LOG.warn("job table: jobs no machine can run {}", none);
    }
}
