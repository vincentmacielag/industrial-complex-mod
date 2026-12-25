/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech.products;

import net.indcomplex.aero.AeroPartItem;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.FabMade;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.OrderPay;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.indcomplex.tech.Tech;
import net.indcomplex.tech.TechNumbers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

public final class TechProducts {
    private TechProducts() {}

    /** Items made here, in registration order. The cooling units are blocks and belong to TechFactory. */
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();
    public static final List<String> PRODUCTS = List.of("boxed_cpu", "ram_kit", "graphics_card", "laptop", "gaming_desktop", "workstation", "loaded_server_rack");
    public static final List<String> METAL = List.of("cold_plate", "water_block", "radiator", "rack_rails");

    private static Item lookup(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.indexOf(':') < 0 ? "indcomplex:" + id : id));
    }
    private static Job.Input in(String id, int n) { return new Job.Input(() -> Ingredient.of(lookup(id)), n); }
    private static void job(String id, MachineType.Kind kind, int tier, PartSize size, int out, int secs, Job.Input... ins) {
        Jobs.register(new Job(id, () -> lookup(id), out, kind, tier, List.of(ins), secs * 20, null, true));
        Sizing.job(id, size);
    }

    public static void init(IEventBus modBus) {
        for (String id : PRODUCTS) ITEMS.put(id, Reg.item(id, p -> new AeroPartItem("Electronics", p), new Item.Properties(), Reg.Tab.PARTS));
        for (String id : METAL) ITEMS.put(id, Reg.item(id, p -> new AeroPartItem("Metal", p), new Item.Properties(), Reg.Tab.PARTS));

        MachineType.Kind EL = MachineType.Kind.ELECTRONICS, PC = MachineType.Kind.PCLINE, BURN = MachineType.Kind.BURNIN;
        MachineType.Kind MILL = MachineType.Kind.MILLING, BEND = MachineType.Kind.BEND, WELD = MachineType.Kind.WELD;
        String copper = "minecraft:copper_ingot";
        // machine shop: metal work and cooling
        job("cold_plate", MILL, 2, PartSize.S, 2, TechNumbers.COLD_PLATE_S, in("aluminum_plate", 1), in(copper, 4));
        job("water_block", MILL, 2, PartSize.S, 1, TechNumbers.WATER_BLOCK_S, in("cold_plate", 1), in(copper, 2), in("plastic_housing", 1));
        job("radiator", BEND, 1, PartSize.M, 1, TechNumbers.RADIATOR_S, in("aluminum_plate", 4), in(copper, 6));
        job("rack_rails", BEND, 1, PartSize.M, 4, TechNumbers.RAILS_S, in("steel_plate", 1));
        job("coolant_unit", WELD, 2, PartSize.M, 1, TechNumbers.CDU_S, in("cooling_pump_s", 2), in("radiator", 2), in("water_block", 4),
                in("formed_chassis", 1), in("circuit_board", 2));
        // tech company: electronics
        job("boxed_cpu", EL, 3, PartSize.S, 1, TechNumbers.CPU_S, in("processor_chip", 1), in("heat_sink", 1), in("pc_fan", 1), in("plastic_housing", 1));
        job("ram_kit", EL, 2, PartSize.S, 1, TechNumbers.RAM_S, in("memory_module", 2), in("heat_sink", 1), in("plastic_housing", 1));
        job("graphics_card", EL, 3, PartSize.S, 1, TechNumbers.GPU_S, in("processor_chip", 1), in("memory_chip", 4), in("circuit_board", 2),
                in("power_chip", 2), in("capacitor_set", 2), in("heat_sink", 2), in("pc_fan", 2));
        job("laptop", PC, 3, PartSize.M, 1, TechNumbers.LAPTOP_S, in("motherboard", 1), in("boxed_cpu", 1), in("ram_kit", 1), in("storage_drive", 1),
                in("display_panel", 1), in("keyboard", 1), in("battery_pack", 1), in("plastic_housing", 2));
        job("gaming_desktop", PC, 3, PartSize.M, 1, TechNumbers.GAMING_S, in("computer_case", 1), in("motherboard", 1), in("boxed_cpu", 1),
                in("graphics_card", 1), in("ram_kit", 2), in("storage_drive", 2), in("power_supply", 1), in("cpu_cooler", 1));
        job("workstation", BURN, 3, PartSize.M, 1, TechNumbers.WORKSTATION_S, in("computer_case", 1), in("motherboard", 1), in("boxed_cpu", 2),
                in("graphics_card", 2), in("ram_kit", 4), in("storage_drive", 4), in("power_supply", 2), in("water_block", 2));
        job("loaded_server_rack", BURN, 3, PartSize.M, 1, TechNumbers.LOADED_RACK_S, in("server_rack", 1), in("compute_server", 4),
                in("network_switch", 1), in("rack_rails", 4), in("patch_cable", 8));

        buyer("meridian_motors", TechNumbers.PRODUCT_BUY, "boxed_cpu", "ram_kit", "graphics_card", "laptop", "gaming_desktop");
        buyer("atlas_aerospace", TechNumbers.BIG_BUY, "workstation", "loaded_server_rack");
        buyer("meridian_motors", TechNumbers.METAL_BUY, "cold_plate", "water_block", "radiator", "rack_rails", "coolant_unit");
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent e) -> orders());   // the server's config is loaded by now
    }

    private static boolean ordersIn;

    private static void orders() {
        if (ordersIn || !Tech.on()) return;
        ordersIn = true;
        Contracts.addPool("boxed_cpu", 4, 12, "meridian_motors", 2, -1);
        Contracts.addPool("ram_kit", 8, 24, "meridian_motors", 1, -1);
        Contracts.addPool("graphics_card", 2, 8, "meridian_motors", 3, -1);
        Contracts.addPool("laptop", 2, 6, "meridian_motors", 2, -1);
        Contracts.addPool("gaming_desktop", 1, 4, "meridian_motors", 2, -1);
        Contracts.addPool("workstation", 1, 3, "atlas_aerospace", 3, -1);
        Contracts.addPool("loaded_server_rack", 1, 2, "atlas_aerospace", 3, -1);
        Contracts.addPool("radiator", 8, 16, "meridian_motors", 1, -1);
        Contracts.addPool("water_block", 8, 16, "meridian_motors", 1, -1);
        Contracts.addPool("cold_plate", 16, 32, "meridian_motors", 1, -1);
        Contracts.addPool("rack_rails", 16, 48, "meridian_motors", 0, -1);
        Contracts.addPool("coolant_unit", 1, 4, "atlas_aerospace", 2, -1);
        // Bluewater bulk exports
        Contracts.addExport("ram_kit", 24, 48, 2);
        Contracts.addExport("graphics_card", 8, 16, 3);
        Contracts.addExport("laptop", 6, 12, 3);
        Contracts.addExport("radiator", 24, 48, 1);
        Contracts.addExport("water_block", 24, 48, 1);
        Contracts.addExport("boxed_cpu", 16, 32, 3);
        Contracts.addExport("gaming_desktop", 4, 8, 3);
        Contracts.addExport("workstation", 2, 4, 3);
        Contracts.addExport("loaded_server_rack", 2, 3, 3);
    }

    private static void buyer(String company, double f, String... paths) {
        Set<String> s = new HashSet<>();
        for (String p : paths) s.add("indcomplex:" + p);
        Shops.BUYERS.merge(company, (id, d) -> s.contains(id) ? f : 0, (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    /**
     * Products: every item has a job whose parts and product are priced and that a machine runs, a buyer pays for it, no shop sells it,
     * it gets no equipment bonus, and chips fit, bought or from a fab. Then every job is run once on a real machine,
     * high up in empty air, and cleared again.
     */
    public static void check(Checks.Report r, Runnable done) {
        List<String> all = new ArrayList<>(PRODUCTS);
        all.addAll(METAL);
        all.add("coolant_unit");
        long day = Bank.now(r.server) / ContractBoard.DAY;
        Map<Job, MachineType> run = new LinkedHashMap<>();
        for (String path : all) {
            String id = "indcomplex:" + path;
            Job j = Jobs.get(path);
            if (!r.check("job exists: " + path, j != null)) continue;
            for (Job.Input in : j.inputs()) {
                ItemStack[] alt = in.ingredient().getItems();
                boolean ok = alt.length > 0 && !alt[0].isEmpty() && !alt[0].is(Items.BARRIER)
                        && Prices.priced(BuiltInRegistries.ITEM.getKey(alt[0].getItem()).toString());
                r.check("part exists and is priced for " + path, ok, ok ? "" : in.ingredient());
                if (ok && FabMade.item(BuiltInRegistries.ITEM.getKey(alt[0].getItem()).toString()) && (path.equals("boxed_cpu") || path.equals("graphics_card")))
                    r.check("bought chips fit, own chips too (035b fab): " + path, in.ingredient().test(new ItemStack(alt[0].getItem()))
                            && in.ingredient().test(marked(alt[0].getItem())));
            }
            r.check("priced: " + path, Prices.priced(id));
            r.check("a buyer pays for it: " + path, !Prices.bids(id, day, ItemStack.EMPTY, "").isEmpty());
            r.check("no shop sells it: " + path, OrderPay.soldBy(id).isEmpty(), OrderPay.soldBy(id));
            r.check("no equipment bonus on orders: " + path, OrderPay.orderBonus(id) == 0, OrderPay.orderBonus(id));
            MachineType on = null;
            for (MachineType m : MachineType.values()) if (m.canRun(j) && Sizing.fits(m, j) && (on == null || m.price < on.price)) on = m;
            if (r.check("a machine can run it: " + path, on != null)) run.put(j, on);
        }
        List<String> bulk = List.of("laptop", "gaming_desktop", "workstation", "loaded_server_rack", "graphics_card");
        var samples = Contracts.exportSamples(r.server, bulk.stream().map(Prices::ind).toList());
        for (String path : bulk) {
            long[] v = samples.get(Prices.ind(path));
            r.check("bulk export orders ask for at least one: " + path, v[0] > 0 && v[1] >= v[0], v[1] + " over " + v[0] + " orders");
        }
        runJobs(r, new ArrayList<>(run.entrySet()), done);
    }

    private static ItemStack marked(Item chip) {
        ItemStack s = new ItemStack(chip);
        s.set(Machines.GRADE.get(), FabMade.MADE);
        return s;
    }

    private static final BlockPos AT = new BlockPos(2400, 250, 2400);

    private static void force(ServerLevel l, boolean on) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) l.setChunkForced((AT.getX() >> 4) + x, (AT.getZ() >> 4) + z, on);
    }

    private static void runJobs(Checks.Report r, List<Map.Entry<Job, MachineType>> run, Runnable done) {
        ServerLevel l = r.server.overworld();
        force(l, true);
        boolean empty = true;   // never on top of something somebody built up there
        for (var e : run) for (BlockPos p : Multiblock.cells(AT, Direction.SOUTH, e.getValue())) empty &= l.getBlockState(p).isAir();
        if (!r.check("test space for the machines is empty", empty, AT.toShortString())) {
            force(l, false);
            done.run();
            return;
        }
        int step = 20;
        for (var e : run) {
            Job j = e.getKey();
            MachineType type = e.getValue();
            r.after(step, () -> {
                DevCommands.place(l, AT, Direction.SOUTH, type);
                if (l.getBlockEntity(AT) instanceof ProductionMachineBlockEntity be) {
                    DevCommands.load(be, j.id());
                }
            });
            r.after(step + 4, () -> { if (l.getBlockEntity(AT) instanceof ProductionMachineBlockEntity be) be.devFinish(); });
            r.after(step + 8, () -> {
                int got = 0;
                String status = "no machine";
                if (l.getBlockEntity(AT) instanceof ProductionMachineBlockEntity be) {
                    for (int s = ProductionMachineBlockEntity.OUT0; s < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; s++) {
                        ItemStack st = be.inv.getStackInSlot(s);
                        if (st.getItem() == j.output().get()) got += st.getCount();
                    }
                    status = be.status().toString();
                    be.remoteStop();
                    for (int s = 0; s < be.inv.getSlots(); s++) be.inv.setStackInSlot(s, ItemStack.EMPTY);
                }
                r.check(type.id + " makes " + j.id(), got >= j.outCount(), status);
            });
            step += 12;
        }
        r.after(step, () -> {
            for (var type : MachineType.values()) if (run.stream().anyMatch(e -> e.getValue() == type))
                for (BlockPos p : Multiblock.cells(AT, Direction.SOUTH, type)) l.removeBlock(p, false);
            force(l, false);
            done.run();
        });
    }
}
