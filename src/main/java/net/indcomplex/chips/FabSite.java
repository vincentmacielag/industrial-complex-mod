/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chips;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType.Kind;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.managerbuy.Supplies;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/**
 * 043: what a chip fab uses up, made on its own machines by its own crew from plain material. Orders take these jobs only where such a
 * machine is worked by somebody (Planner); else the supply is bought as before. They set no price and are nobody's "usual" way to make
 * an item (Jobs.site), so prices, order pay and the workshop jobs stay as they were. Each takes material worth more than what it makes sells for.
 * (Epoxy and substrates, which workshops make for sale anyway: a few dollars less on some days, never as good as the workshop's own job.)
 */
public final class FabSite {
    private FabSite() {}

    /** Self-check only: orders as if these jobs were not there. */
    public static volatile boolean offForCheck;
    public static boolean on() { return !offForCheck && Lanes.on("chips"); }

    private static void onSite(String id, String product, Kind kind, int out, int secs, Object... in) {
        List<Job.Input> ins = new ArrayList<>();
        for (int i = 0; i < in.length; i += 2) {
            String item = (String) in[i];
            ins.add(new Job.Input(() -> net.minecraft.world.item.crafting.Ingredient.of(Prices.item(item)), (Integer) in[i + 1]));
        }
        Jobs.site(new Job(id, () -> ChipJobs.lookup(product), out, kind, 3, List.copyOf(ins), secs * 20, null, false));
        Sizing.job(id, PartSize.S);
    }

    static void init() {
        // Crystal Grower
        onSite("silicon_fab", "metallurgical_silicon", Kind.CRYSTAL, 2, 6, "minecraft:quartz", 8, "minecraft:coal", 4);
        onSite("silicon_ore_fab", "metallurgical_silicon", Kind.CRYSTAL, 2, 6, "indcomplex:raw_silicon", 3, "minecraft:coal", 2);
        onSite("quartz_crucible_fab", "quartz_crucible", Kind.CRYSTAL, 1, 15, "minecraft:quartz", 12);
        onSite("uhp_water_fab", "uhp_water", Kind.WAFER, 8, 8, "minecraft:ice", 8, "minecraft:coal", 4);
        onSite("fab_chemicals_fab", "fab_chemicals", Kind.WAFER, 8, 10, "minecraft:slime_ball", 6, "minecraft:redstone", 8);
        onSite("mask_blank_fab", "mask_blank", Kind.WAFER, 2, 10, "minecraft:quartz", 12, "indcomplex:aluminum_ingot", 7);
        // Lithography Engineer
        onSite("photoresist_fab", "photoresist", Kind.LITHO, 4, 8, "minecraft:slime_ball", 8, "minecraft:coal", 6);
        onSite("tin_cartridge_fab", "tin_cartridge", Kind.LITHO, 1, 20, "minecraft:copper_ingot", 16, "minecraft:redstone", 40);
        // Thin Film Engineer
        onSite("process_gas_fab", "process_gas", Kind.THINFILM, 4, 8, "minecraft:coal", 8, "minecraft:redstone", 10);
        onSite("sputter_target_fab", "sputter_target", Kind.THINFILM, 2, 20, "minecraft:copper_ingot", 6, "indcomplex:aluminum_ingot", 5);
        // Test Technician
        onSite("solder_reel_fab", "solder_reel", Kind.PACK, 4, 8, "minecraft:copper_ingot", 8, "minecraft:gold_nugget", 4);
        onSite("lead_frame_fab", "lead_frame", Kind.PACK, 16, 10, "minecraft:copper_ingot", 4);
        onSite("epoxy_resin_fab", "epoxy_resin", Kind.PACK, 1, 12, "minecraft:slime_ball", 8, "minecraft:coal", 42);
        onSite("package_substrate_fab", "package_substrate", Kind.PACK, 8, 14, "minecraft:copper_ingot", 8, "indcomplex:epoxy_resin", 1, "minecraft:coal", 22);
        Checks.add("fabsource", FabSite::sources);
        Checks.add("fabmake", net.indcomplex.hq.my.FabMakeCheck::start);
    }

    /** Cheapest anybody gets one today: a big order, in person. No shop: the metal wholesaler. 0 = not for sale. */
    private static double low(String id, long day) {
        double best = 0;
        for (String s : Catalog.suppliers()) { double u = Catalog.unit(s, id, day, 64) * 0.95; if (u > 0 && (best == 0 || u < best)) best = u; }
        return best > 0 ? best : Supplies.wholesale(id, day);
    }

    /** What the Market asks for a small lot today, 0 = no shop on the Market has it. */
    private static double usual(String id, long day) {
        double best = 0;
        for (String s : Catalog.suppliers()) {
            if (net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(s)) continue;
            double u = Catalog.unit(s, id, day, 16);
            if (u > 0 && (best == 0 || u < best)) best = u;
        }
        return best > 0 ? best : Supplies.wholesale(id, day);
    }

    private static String id(Job.Input in) { return Prices.idOf(in.ingredient().getItems()[0].getItem()); }

    /** One of these jobs' material: bought on the Market, or made by another of them, or (raw silicon) mined. */
    public static boolean raw(Item i, long day) { return usual(Prices.idOf(i), day) > 0; }

    /** "/indc check fabsource": every material has a source on every day, no job needs its own product, making is cheaper than buying and never pays by itself. */
    private static void sources(Checks.Report r) {
        List<Job> jobs = Jobs.SITE.stream().map(Jobs::get).toList();
        Map<String, Job> by = new HashMap<>();
        for (Job j : jobs) by.putIfAbsent(Prices.idOf(j.output().get()), j);
        for (String s : ChipJobs.SUPPLIES) r.check("made on site: " + s, by.containsKey(s));
        for (String s : List.of("metallurgical_silicon", "epoxy_resin", "package_substrate", "quartz_crucible", "sputter_target", "lead_frame"))
            r.check("made on site: " + s, by.containsKey("indcomplex:" + s));
        final int days = 120;
        for (Job j : jobs) {
            String out = Prices.idOf(j.output().get());
            r.check(j.id() + ": a fab machine and a crew member for it", Chips.fabKind(j.kind())
                    && FabRole.Plant.CHIP.roles().stream().anyMatch(x -> x.kinds.contains(j.kind())));
            r.check(j.id() + ": no other way to make it moved", Jobs.producing(j.output().get()).map(x -> !Jobs.SITE.contains(x.id())).orElse(true));
            Set<String> seen = new HashSet<>();
            r.check(j.id() + ": never needs its own product", !needs(j, out, by, seen), seen);
            boolean ore = j.id().equals("silicon_ore_fab");
            String none = "", loop = "";
            double made = 0, bought = 0, gain = 0;
            Job shopJob = Jobs.producing(j.output().get()).orElse(null);
            for (long d = 0; d < days; d++) {
                double low = 0;
                for (Job.Input in : j.inputs()) {
                    String i = id(in);
                    Job step = by.get(i);
                    double u = usual(i, d), l = low(i, d);
                    if (step != null) {
                        double a = 0, b = 0;
                        for (Job.Input x : step.inputs()) { a += usual(id(x), d) * x.count() / step.outCount(); b += low(id(x), d) * x.count() / step.outCount(); }
                        u = a; l = l > 0 ? Math.min(l, b) : b;
                    } else if (ore && i.equals("indcomplex:raw_silicon")) { u = Prices.base(i); l = Prices.topAny(i, d); }   // mined: what the ore itself sells for
                    if (u <= 0) none += " " + i + " day " + d;
                    made += u * in.count() / j.outCount();
                    low += l * in.count() / j.outCount();
                }
                double shop = usual(out, d), pays = Prices.topAny(out, d);
                bought += shop > 0 ? shop : Prices.base(out) * 1.5;
                // what workshops make for sale anyway may gain a little on a sale day, but never as much as the workshop job does
                double work = 0;
                if (shopJob != null) for (Job.Input x : shopJob.inputs()) work += Math.max(low(id(x), d), 0) * x.count() / shopJob.outCount();
                boolean fine = work > 0 && low >= work && pays - low <= pays * 0.08;
                gain = Math.max(gain, pays - low);
                if (pays > low && !fine && loop.length() < 200) loop += String.format(Locale.ROOT, " day %d: pays %.2f, material %.2f;", d, pays, low);
            }
            r.check(j.id() + ": every material is for sale on each of " + days + " days", none.isEmpty(), none);
            r.check(j.id() + ": it does not pay by itself, on the cheapest day too", loop.isEmpty(), loop);
            r.check(j.id() + ": cheaper than buying", made < bought, made / days + " / " + bought / days);
            net.indcomplex.IndComplex.LOG.info(String.format(Locale.ROOT, "fabsource %s | %s | made %.2f | bought %.2f%s | most gain on any day %.2f | list %d", out, j.kind(), made / days, bought / days,
                    usual(out, 1) > 0 ? "" : " (import, 1.5x list)", gain, Prices.base(out)));
        }
        // no such machine: the supply itself is what is missing, not its material
        try {
            Class<?> planner = Class.forName("net.indcomplex.orders.Planner"), ledger = Class.forName("net.indcomplex.orders.Planner$Ledger");
            var made = ledger.getDeclaredConstructor(); made.setAccessible(true);
            var plan = Arrays.stream(planner.getDeclaredMethods()).filter(m -> m.getName().equals("plan")).findFirst().orElseThrow(); plan.setAccessible(true);
            Object res = plan.invoke(null, 1, ChipJobs.lookup("ai_chip"), 2, -1, made.newInstance(), new ArrayList<>(), new HashSet<BlockPos>());
            var f = res.getClass().getDeclaredField("missing"); f.setAccessible(true);
            Map<?, ?> missing = (Map<?, ?>) f.get(res);
            r.check("without the machines a fab supply is bought, not its material", missing.containsKey(ChipJobs.lookup("photoresist")) && missing.containsKey(ChipJobs.lookup("process_gas"))
                    && missing.containsKey(ChipJobs.lookup("metallurgical_silicon")) && !missing.containsKey(Prices.item("minecraft:redstone")), missing);
        } catch (ReflectiveOperationException e) { r.check("the planner can be asked", false, e); }
        // the standard building, in every look: each machine a chip needs has its place, the lab too
        for (int style : net.indcomplex.construct.Looks.of("chip_fab_shell")) {
            Set<net.indcomplex.machine.MachineType> fab = standard(style);
            r.check("the Chip Fab building, look " + style + ", has a place for a CMM Quality Lab", fab.contains(net.indcomplex.machine.MachineType.QUALITY_LAB), fab);
        }
        net.indcomplex.orders.SpareCheck.run(r, standard(0));
        r.done();
    }

    /** The machines the Chip Fab building has a needed place for, generators left out. */
    public static Set<net.indcomplex.machine.MachineType> standard(int style) {
        Set<net.indcomplex.machine.MachineType> out = new LinkedHashSet<>();
        for (var t : net.indcomplex.turnkey.Spots.of("chip_fab_shell", style)) if (t.needed() && !t.generator())
            for (var m : net.indcomplex.machine.MachineType.values()) if (t.item().equals("indcomplex:" + m.id)) out.add(m);
        return out;
    }

    private static boolean needs(Job j, String out, Map<String, Job> by, Set<String> seen) {
        for (Job.Input in : j.inputs()) for (ItemStack s : in.ingredient().getItems()) {
            String i = Prices.idOf(s.getItem());
            if (i.equals(out)) return true;
            if (seen.add(i) && by.containsKey(i) && needs(by.get(i), out, by, seen)) return true;
        }
        return false;
    }
}
