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
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.FabMade;
import net.indcomplex.economy.OrderPay;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.*;
import net.indcomplex.metals.Smelters;
import net.indcomplex.pharmalab.PharmaLab;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

/**
 * "/indc check fab": silicon, the imports at Volt & Wire, and the saw, the scanner and the two EUV chip jobs run on real
 * machines high up in empty air, which it clears again. The scanner must refuse to start without a roof and an air unit.
 */
final class FabCheck {
    private FabCheck() {}

    private static final BlockPos SAW = new BlockPos(2000, 250, 2100), SCAN = new BlockPos(2040, 250, 2100),
            PACK = new BlockPos(2080, 250, 2100), CMM = new BlockPos(2112, 250, 2100);
    private static final List<BlockPos> AT = List.of(SAW, SCAN, PACK, CMM);
    private static final List<MachineType> TYPES = List.of(MachineType.WAFER_SAW, MachineType.EUV_SCANNER,
            MachineType.ASSEMBLY_TEST_LINE, MachineType.QUALITY_LAB);
    private static final List<String> JOB_IDS = List.of("sawn_wafer_saw", "processor_euv_wafer", "ai_euv_wafer", "processor_chip_euv", "ai_chip_euv");

    static void register() { Checks.add("fab", FabCheck::run); }

    private static String key(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()).toString(); }

    private static void tables(Checks.Report r) {
        for (String id : JOB_IDS) {
            Job j = Jobs.get(id);
            if (!r.check("job exists: " + id, j != null)) continue;
            for (Job.Input in : j.inputs()) {
                ItemStack[] alt = in.ingredient().getItems();
                boolean ok = alt.length > 0 && alt[0].getItem() != Items.AIR && !alt[0].is(Items.BARRIER);
                r.check("input exists and is priced for " + id, ok && Prices.priced(key(alt[0])), ok ? alt[0] : "nothing");
            }
            String out = BuiltInRegistries.ITEM.getKey(j.output().get()).toString();
            r.check("output is priced: " + id, Prices.priced(out), out + " " + Prices.base(out));
        }
        List<String> order = new ArrayList<>();
        for (Job j : Jobs.all()) order.add(j.id());
        r.check("the old jobs come first, so no price moved", order.indexOf("sawn_wafer") < order.indexOf("sawn_wafer_saw")
                && order.indexOf("processor_chip") < order.indexOf("processor_chip_euv") && order.indexOf("ai_chip") < order.indexOf("ai_chip_euv"));
        for (String c : new String[]{"processor_chip", "ai_chip", "accelerator_card"}) {
            String id = Prices.ind(c);
            long ask = Catalog.unit("volt_wire", id, 1, 64);
            r.check("Volt & Wire sells " + c + " above what any buyer pays", ask > 0 && ask > Prices.topBid(id, 1), ask + " / " + Prices.topBid(id, 1));
            r.check("its orders keep the full fee: " + c, FabLane.keepsFee(id));
        }
        r.check("an AI chip order still wants fab chips", OrderPay.orderBonus(Prices.ind("ai_chip")) > 0, OrderPay.orderBonus(Prices.ind("ai_chip")));
        r.check("Volt & Wire sells tin cartridges", Catalog.unit("volt_wire", Prices.ind("tin_cartridge"), 1, 16) > 0);
        r.check("raw silicon exists and is priced", Silicon.RAW.get() != Items.AIR && Prices.priced("indcomplex:raw_silicon"), Prices.base("indcomplex:raw_silicon"));
        r.check("robot orders name the old way until the new machine is there",
                !FabLane.planned("processor_chip_euv", true, id -> false, id -> 0) && !FabLane.planned("sawn_wafer_saw", true, id -> false, id -> 0)
                        && FabLane.planned("processor_chip_euv", true, id -> id.equals("processor_euv_wafer"), id -> 0)
                        && FabLane.planned("ai_chip_euv", true, id -> false, id -> 4) && FabLane.planned("sawn_wafer", true, id -> false, id -> 0));
        r.check("silk touched silicon ore goes in the Arc Furnace", Smelters.ALL.stream().anyMatch(s -> s.id().equals("raw_silicon_arc")
                && s.inputs().get(0).matches(new ItemStack(Silicon.ORE.get())) && s.inputs().get(0).matches(new ItemStack(Silicon.DEEPSLATE_ORE.get()))));
        r.check("the Arc Furnace refines raw silicon", Smelters.ALL.stream().anyMatch(s -> s.id().equals("raw_silicon_arc")));
    }

    private static void run(Checks.Report r) {
        if (!FabLane.on() || !net.indcomplex.core.Lanes.on("chips")) { r.check("fab or chips is switched off on this server: nothing to check", true); r.done(); return; }
        tables(r);
        ServerLevel l = r.server.overworld();
        for (BlockPos o : AT) force(l, o, true);
        boolean clean = PharmaLab.on();
        r.after(20, () -> {
            boolean empty = true;   // never on top of something somebody built up there
            for (int i = 0; i < AT.size(); i++) for (BlockPos p : Multiblock.cells(AT.get(i), Direction.SOUTH, TYPES.get(i))) empty &= l.getBlockState(p).isAir();
            empty &= l.getBlockState(SCAN.above(7)).isAir() && l.getBlockState(SCAN.above(8)).isAir();
            if (!r.check("test space is empty", empty)) { for (BlockPos o : AT) force(l, o, false); r.done(); return; }
            for (int i = 0; i < AT.size(); i++) r.check("placed " + TYPES.get(i).id, DevCommands.place(l, AT.get(i), Direction.SOUTH, TYPES.get(i)));
            load(l, SAW, "sawn_wafer_saw");
            r.after(10, () -> {
                status(r, l, SAW, "the saw without power says so", ProductionMachineBlockEntity.Status.NO_POWER);
                Chips.powerFree = true;
                load(l, SCAN, "processor_euv_wafer");
            });
            r.after(30, () -> {
                if (clean) status(r, l, SCAN, "the scanner will not start outside a clean room", ProductionMachineBlockEntity.Status.NOT_CLEAN);
                l.setBlock(SCAN.above(7), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                l.setBlock(SCAN.above(8), PharmaLab.AIR_UNIT.get().defaultBlockState(), 3);
            });
            int step = 180;   // the clean answer is kept for 5 seconds
            step = job(r, l, step, SAW, "sawn_wafer_saw");
            step = job(r, l, step, SCAN, "processor_euv_wafer");
            step = job(r, l, step, SCAN, "ai_euv_wafer");
            step = job(r, l, step, PACK, "processor_chip_euv");
            step = job(r, l, step, PACK, "ai_chip_euv");
            r.after(step, () -> {
                ProductionMachineBlockEntity cmm = machine(l, CMM);
                if (cmm == null) return;
                ItemStack wafers = new ItemStack(ChipJobs.lookup("ai_euv_wafer"), 4);
                wafers.set(Machines.GRADE.get(), 1);
                cmm.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[0], wafers);
                cmm.toggleRunning();
            });
            r.after(step + 100, () -> {
                ProductionMachineBlockEntity cmm = machine(l, CMM);
                ItemStack out = cmm == null ? ItemStack.EMPTY : cmm.inv.getStackInSlot(ProductionMachineBlockEntity.OUT0);
                r.check("the Quality Lab inspects EUV wafers", out.getCount() == 4 && Boolean.TRUE.equals(out.get(Machines.INSPECTED.get())), out);
                Chips.powerFree = false;
                for (int i = 0; i < AT.size(); i++) {
                    ProductionMachineBlockEntity be = machine(l, AT.get(i));
                    if (be != null) { be.remoteStop(); clear(be); }
                    for (BlockPos p : Multiblock.cells(AT.get(i), Direction.SOUTH, TYPES.get(i))) l.removeBlock(p, false);
                    force(l, AT.get(i), false);
                }
                l.removeBlock(SCAN.above(7), false);
                l.removeBlock(SCAN.above(8), false);
                r.done();
            });
        });
    }

    private static int job(Checks.Report r, ServerLevel l, int step, BlockPos o, String id) {
        r.after(step, () -> {
            ProductionMachineBlockEntity be = machine(l, o);
            if (be != null) { be.remoteStop(); clear(be); load(l, o, id); }
        });
        r.after(step + 6, () -> { ProductionMachineBlockEntity be = machine(l, o); if (be == null) return; be.devFinish(); for (int s : ProductionMachineBlockEntity.STOCK) be.inv.setStackInSlot(s, ItemStack.EMPTY); });   // no second run: a machine in a run keeps its job
        r.after(step + 12, () -> {
            ProductionMachineBlockEntity be = machine(l, o);
            Job j = Jobs.get(id);
            int made = 0;
            ItemStack first = ItemStack.EMPTY;
            if (be != null) for (int s = ProductionMachineBlockEntity.OUT0; s < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; s++) {
                ItemStack st = be.inv.getStackInSlot(s);
                if (st.getItem() != j.output().get()) continue;
                made += st.getCount();
                first = st;
            }
            r.check("machine makes " + j.outCount() + " from " + id, made >= j.outCount(), made + (be == null ? " no machine" : " " + be.status() + " short of " + j.inputs().stream().filter(in -> be.count(in) < in.count()).map(in -> be.count(in) + "/" + in.count() + " " + java.util.Arrays.toString(in.ingredient().getItems())).toList()));
            if (FabMade.job(j)) r.check("marked as made in a fab: " + id, FabMade.made(first), first);
            if (be != null) be.remoteStop();
        });
        return step + 20;
    }

    private static void load(ServerLevel l, BlockPos o, String job) {
        ProductionMachineBlockEntity be = machine(l, o);
        if (be != null) DevCommands.load(be, job);
    }

    private static void status(Checks.Report r, ServerLevel l, BlockPos o, String what, ProductionMachineBlockEntity.Status want) {
        ProductionMachineBlockEntity be = machine(l, o);
        r.check(what, be != null && be.status() == want, be == null ? "no machine" : be.status());
    }

    private static void clear(ProductionMachineBlockEntity be) {
        for (int i = 0; i < be.inv.getSlots(); i++) be.inv.setStackInSlot(i, ItemStack.EMPTY);
    }

    private static void force(ServerLevel l, BlockPos o, boolean on) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) l.setChunkForced((o.getX() >> 4) + dx, (o.getZ() >> 4) + dz, on);
    }

    private static ProductionMachineBlockEntity machine(ServerLevel l, BlockPos p) {
        return l.getBlockEntity(p) instanceof ProductionMachineBlockEntity be ? be : null;
    }
}
