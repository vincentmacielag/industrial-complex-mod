/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.energy.PlantLink;
import net.indcomplex.energy.PlantType;
import net.indcomplex.economy.Prices;
import net.indcomplex.energy.site.PlantSites;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;

import java.util.*;

public final class PowerParts {
    private PowerParts() {}

    public static void init(IEventBus modBus) {
        for (int s = 0; s < 3; s++) {   // a service kit has no plant buyer: machine shops take it, like the other kits
            String id = "indcomplex:service_kit_" + "sml".charAt(s);
            Shops.BUYERS.merge("meridian_motors", (item, day) -> item.equals(id) ? 0.88 : 0, (a, b) -> (item, day) -> Math.max(a.of(item, day), b.of(item, day)));
        }
        Sizing.job("core_barrel_l", PartSize.XL);
        Sizing.only("core_barrel_l", MachineType.BIG_BORE_LATHE);
        net.indcomplex.power.Wear.init();
        Checks.add("power", PowerParts::check);
    }

    /** Loss and doubling first: what sits in a Coil Winder is the same after a save and a load (a restart). Nothing is placed in the world. */
    private static void keeps(Checks.Report r) {
        var reg = r.server.registryAccess();
        var state = net.indcomplex.machine.Machines.PRODUCTION.get(MachineType.COIL_WINDER).get().defaultBlockState();
        var a = new net.indcomplex.machine.ProductionMachineBlockEntity(BlockPos.ZERO, state);
        for (int i = 0; i < a.inv.getSlots(); i++)
            a.inv.setStackInSlot(i, new ItemStack(BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id("stator_m")), 1 + i % 8));
        var b = new net.indcomplex.machine.ProductionMachineBlockEntity(BlockPos.ZERO, state);
        b.loadWithComponents(a.saveWithoutMetadata(reg), reg);
        List<Integer> off = new ArrayList<>();
        for (int i = 0; i < a.inv.getSlots(); i++) if (!ItemStack.matches(a.inv.getStackInSlot(i), b.inv.getStackInSlot(i))) off.add(i);
        r.check("a Coil Winder holds the same items after a save and a load, none lost, none doubled", off.isEmpty() && a.inv.getSlots() == b.inv.getSlots(), off);
    }

    private static void check(Checks.Report r) {
        keeps(r);
        orders(r);
        List<String> noJob = new ArrayList<>(), noPrice = new ArrayList<>(), noName = new ArrayList<>(), badInput = new ArrayList<>();
        for (Set<String> fams : PartData.MORE.values()) for (String f : fams) if (!PartData.FAMILY.containsKey(f)) badInput.add("plant list: " + f);
        Set<String> ids = new LinkedHashSet<>();
        for (PartData.Family f : PartData.FAMILIES) for (PartData.Size s : f.sizes()) if (f.id().equals("service_kit") || PartData.MORE.values().stream().anyMatch(x -> x.contains(f.id()))) ids.add(s.id());
        for (String id : ids) {
            var item = BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id(id));
            var job = Jobs.producing(item);
            if (job.isEmpty()) { noJob.add(id); continue; }
            if (Prices.base("indcomplex:" + id) <= 0) noPrice.add(id);
            if (!Language.getInstance().has("item.indcomplex." + id)) noName.add(id);
            for (Job.Input in : job.get().inputs()) {
                ItemStack[] alt = in.ingredient().getItems();
                if (alt.length == 0 || alt[0].isEmpty()) { badInput.add(id + " (empty input)"); continue; }
                String k = BuiltInRegistries.ITEM.getKey(alt[0].getItem()).toString();
                if (Prices.base(k) <= 0) badInput.add(id + " <- " + k);
            }
        }
        r.check("84 new parts are listed", ids.size() == 84, ids.size());
        r.check("every new part has a job", noJob.isEmpty(), noJob);
        List<String> noMachine = new ArrayList<>();
        for (String id : ids) Jobs.producing(BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id(id))).ifPresent(j -> {
            if (Arrays.stream(MachineType.values()).noneMatch(t -> t.canRun(j) && Sizing.fits(t, j))) noMachine.add(id);
        });
        for (Job j : Jobs.all()) if (j.id().startsWith("coil_") && Arrays.stream(MachineType.values()).noneMatch(t -> t.canRun(j) && Sizing.fits(t, j))) noMachine.add(j.id());
        r.check("every new job has a machine that can run it and takes its size", noMachine.isEmpty(), noMachine);
        r.check("every new part has a price", noPrice.isEmpty(), noPrice);
        r.check("every new part has a name", noName.isEmpty(), noName);
        r.check("every input of the new parts exists and has a price", badInput.isEmpty(), badInput);
        List<String> noKit = new ArrayList<>();
        for (var e : PartData.MORE.entrySet()) {
            Set<String> groups = new HashSet<>();
            for (String f : e.getValue()) if (PartData.FAMILY.containsKey(f)) groups.add(PartData.FAMILY.get(f).group());
            if (!groups.contains("spares") || !groups.contains("major")) noKit.add(e.getKey());
        }
        r.check("every plant type has new spares and new big parts to order", PartData.MORE.size() == 9 && noKit.isEmpty(), PartData.MORE.size() + " " + noKit);
        List<String> coil = new ArrayList<>();
        for (String id : PartData.COIL_ALSO) {
            var item = BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id(id));
            var first = Jobs.producing(item);
            if (first.isEmpty() || first.get().kind() == MachineType.Kind.COIL) coil.add(id + " lost its old machine");
            if (Jobs.all().stream().noneMatch(j -> j.id().equals("coil_" + id))) coil.add(id + " has no winder job");
        }
        r.check("stators, rotors and transformers keep their machine and can also be coil wound", coil.isEmpty() && PartData.COIL_ALSO.size() == 6, coil);
        for (Job j : Jobs.all()) if (j.kind() == MachineType.Kind.COIL && !MachineType.COIL_WINDER.canRun(j)) coil.add(j.id());
        r.check("the Coil Winder runs every coil job", coil.isEmpty(), coil);
        r.check("every part a hit plant can ask for is one it buys", PlantSites.vitalNotBought().isEmpty(), PlantSites.vitalNotBought());
        r.check("an urgent repair takes the named part", PlantSites.fixes("gas_blade_set_m", "gas_blade_set"));
        r.check("an urgent repair refuses another part", !PlantSites.fixes("stator_m", "generator_rotor"));
        r.check("a need saved by an older version can still be repaired", PlantSites.fixes("generator_rotor_m", "gas_turbine_rotor_old"));
        r.check("wear on your own generators is off unless the server turns it on", !net.indcomplex.power.Wear.on());
        r.done();
    }

    /** New-part orders on a market of its own (nothing in the world is touched), through a save and a load. */
    private static void orders(Checks.Report r) {
        var reg = r.server.registryAccess();
        PlantMarket m = new PlantMarket();
        List<String> bad = new ArrayList<>();
        int made = 0;
        for (PlantType t : PlantType.values()) for (int x = 1; x <= 2; x++) {
            PlantMarket.Order o = m.makeNew(new PlantLink.Plant("check_" + t.id, "none", t, BlockPos.ZERO, BlockPos.ZERO), x, 0, new Random(t.ordinal() * 7L + x));
            if (o == null || o.item.isEmpty()) { bad.add(t.id + " has no order " + x); continue; }
            made++;
            for (int i = 0; i < o.item.size(); i++) if (o.unit.get(i) <= 0) bad.add(o.item.get(i) + " pays nothing");
        }
        r.check("every plant type can order new spares and new big parts, all with a price", bad.isEmpty() && made == 18, made + " " + bad);
        CompoundTag saved = m.save(new CompoundTag(), reg);
        CompoundTag again = PlantMarket.load(saved, reg).save(new CompoundTag(), reg);
        r.check("new orders are the same after a save and a load", saved.getList("orders", Tag.TAG_COMPOUND).equals(again.getList("orders", Tag.TAG_COMPOUND)));
    }
}
