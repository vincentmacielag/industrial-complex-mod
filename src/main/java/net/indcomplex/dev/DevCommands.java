/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.dev;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.machine.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.LinkedHashMap;
import java.util.Map;

/** /indc showroom [pos] - places every machine in a row, loaded and running. /indc place <machine> <pos> */
public final class DevCommands {
    private DevCommands() {}

    /** Machine -> showcase job. */
    public static final Map<MachineType, String> SHOWCASE = new LinkedHashMap<>();
    static {
        SHOWCASE.put(MachineType.MANUAL_LATHE, "shaft");
        SHOWCASE.put(MachineType.CNC_LATHE, "nozzle");
        SHOWCASE.put(MachineType.MANUAL_MILL, "receiver");
        SHOWCASE.put(MachineType.CNC_MILL, "manifold");
        SHOWCASE.put(MachineType.FIVE_AXIS_MILL, "impeller");
        SHOWCASE.put(MachineType.LASER_CUTTER, "fin_set");
        SHOWCASE.put(MachineType.ASSEMBLY_BAY, "");
        SHOWCASE.put(MachineType.QUALITY_LAB, "");
        SHOWCASE.put(MachineType.BAR_FED_LATHE, "shaft");
        SHOWCASE.put(MachineType.HMC, "manifold");
        SHOWCASE.put(MachineType.LASER_CELL, "fin_set");
        SHOWCASE.put(MachineType.ROBOTIC_LINE, "");
    }

    public static void register(RegisterCommandsEvent e) { register(e.getDispatcher()); }

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("jobaudit").executes(c -> jobAudit(c.getSource())))
                .then(Commands.literal("slotcheck").executes(c -> slotCheck(c.getSource())))
                .then(Commands.literal("contractpay").executes(c -> net.indcomplex.economy.Contracts.payAudit(c.getSource())))
                .then(Commands.literal("contractboard").executes(c -> net.indcomplex.economy.Contracts.boardAudit(c.getSource())))
                .then(Commands.literal("orderpay").executes(c -> net.indcomplex.economy.OrderPay.report(c.getSource())))
                .then(Commands.literal("shiporder").then(Commands.argument("ship", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .executes(c -> net.indcomplex.economy.OrderPay.testOrder(c.getSource().getPlayerOrException(), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "ship")))))
                .then(Commands.literal("moneyloop").executes(c -> MoneyLoop.run(c.getSource())))
                .then(Commands.literal("dooraudit").executes(c -> DoorAudit.run(c.getSource(), 96))
                        .then(Commands.argument("radius", com.mojang.brigadier.arguments.IntegerArgumentType.integer(8, 200))
                                .executes(c -> DoorAudit.run(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("doorview").then(Commands.argument("x", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).then(Commands.argument("z", com.mojang.brigadier.arguments.IntegerArgumentType.integer())
                        .executes(c -> DoorAudit.view(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "x"), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "z"), null))
                        .then(Commands.argument("filter", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .executes(c -> DoorAudit.view(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "x"), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "z"), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "filter")))))))
                .then(Commands.literal("planeshow").then(Commands.argument("airport", StringArgumentType.word()).then(Commands.argument("plane", StringArgumentType.word())
                        .then(Commands.argument("doing", StringArgumentType.word()).executes(c -> {
                            String m = net.indcomplex.cargo.PlaneShow.test(c.getSource().getLevel(), StringArgumentType.getString(c, "airport"),
                                    StringArgumentType.getString(c, "plane").equals("jet"), StringArgumentType.getString(c, "doing"));
                            c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(m), false);
                            return 1;
                        })))))
                .then(Commands.literal("showroom")
                        .executes(c -> showroom(c.getSource(), BlockPos.containing(c.getSource().getPosition()).offset(0, 0, -4)))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> showroom(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos")))))
                .then(Commands.literal("place").then(Commands.argument("machine", StringArgumentType.word())
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            MachineType t = MachineType.valueOf(StringArgumentType.getString(c, "machine").toUpperCase());
                            place(c.getSource().getLevel(), BlockPosArgument.getLoadedBlockPos(c, "pos"), Direction.SOUTH, t);
                            return 1;
                        })))));
    }

    /** Place a machine (controller + filler cells) without an item. */
    public static boolean place(ServerLevel level, BlockPos origin, Direction facing, MachineType t) {
        var holder = Machines.PRODUCTION.get(t);
        if (holder == null) return false;
        for (BlockPos p : Multiblock.cells(origin, facing, t)) {
            BlockPos c = level.getBlockEntity(p) instanceof MachinePartBlockEntity part ? part.controller() : p;
            if (c != null && level.getBlockEntity(c) instanceof ProductionMachineBlockEntity old)
                for (int i = 0; i < old.inv.getSlots(); i++) old.inv.setStackInSlot(i, ItemStack.EMPTY);
        }
        for (BlockPos p : Multiblock.cells(origin, facing, t)) level.removeBlock(p, false);
        BlockState st = holder.get().defaultBlockState().setValue(MultiblockControllerBlock.FACING, facing);
        level.setBlock(origin, st, 3);
        holder.get().setPlacedBy(level, origin, st, null, ItemStack.EMPTY);
        return true;
    }

    static int showroom(CommandSourceStack src, BlockPos origin) {
        ServerLevel level = src.getLevel();
        int x = 0, n = 0;
        for (var e : SHOWCASE.entrySet()) {
            MachineType t = e.getKey();
            BlockPos o = origin.offset(x, 0, 0);
            if (place(level, o, Direction.SOUTH, t) && level.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) {
                load(be, e.getValue());
                n++;
            }
            x += t.w + 2;
        }
        int count = n;
        src.sendSuccess(() -> Component.literal("Showroom: placed " + count + " machines, loaded and running"), true);
        return n;
    }

    /** Fill inputs for a job, add the right insert and start on repeat. */
    public static void load(ProductionMachineBlockEntity be, String jobId) {
        if (be.isLab()) {
            String[] parts = {"shaft", "receiver", "nozzle"};
            for (int i = 0; i < parts.length; i++) {
                ItemStack s = new ItemStack(Parts.get(parts[i]).get(), 16);
                s.set(Machines.GRADE.get(), i % 3);
                be.inv.setStackInSlot(i, s);
            }
            be.toggleRunning();
            return;
        }
        var list = be.jobs();
        Job job = jobId.isEmpty() ? (list.isEmpty() ? null : list.get(0)) : Jobs.get(jobId);
        if (job == null) return;
        be.selectJob(list.indexOf(job));
        int slot = 0;
        for (Job.Input in : job.inputs()) {
            ItemStack[] items = in.ingredient().getItems();
            if (items.length == 0) continue;
            for (int left = in.count(), put = 0; put == 0 || left > 0 && slot < ProductionMachineBlockEntity.STOCK.length; put++) {   // more than one stack where one is not enough
                int n = Math.min(64, items[0].getMaxStackSize());
                be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[slot++], items[0].copyWithCount(n));
                left -= n;
            }
        }
        be.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, new ItemStack(switch (job.insertLevel()) {
            case 2 -> Machines.CERAMIC_INSERT.get(); case 3 -> Machines.CBN_INSERT.get(); default -> Machines.CARBIDE_INSERT.get(); }));
        be.toggleRunning();
    }

    /** Dev: stock slots one piece of every job needs, with the real stack sizes. */
    static int slotCheck(CommandSourceStack src) {
        int n = 0, over6 = 0, over = 0, max = 0;
        StringBuilder sb = new StringBuilder();
        for (Job j : Jobs.all()) {
            n++;
            int need = 0;
            for (Job.Input in : j.inputs()) {
                int size = 64;
                for (ItemStack s : in.ingredient().getItems()) size = Math.min(size, s.getMaxStackSize());
                need += (in.count() + size - 1) / size;
            }
            max = Math.max(max, need);
            if (need > 6) over6++;
            if (need > 6 || j.id().equals("shaft") || j.id().equals("welding_robot")) {
                MachineType m = null;   // the cheapest machine that may run it
                for (MachineType t : MachineType.values())
                    if (Machines.PRODUCTION.get(t) != null && Jobs.forMachine(t).contains(j) && net.indcomplex.machine.brand.Sizing.fits(t, j) && (m == null || t.price < m.price)) m = t;
                sb.append("JOB ").append(j.id()).append(' ').append(m == null ? "none" : m.name()).append(' ').append(need).append(' ').append(j.ticks()).append(' ').append(j.insertLevel())
                        .append(' ').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(j.output().get())).append(' ').append(j.outCount());
                for (Job.Input in : j.inputs()) {
                    ItemStack s = in.ingredient().getItems()[0];
                    sb.append(' ').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem())).append('*').append(in.count()).append('*').append(s.getMaxStackSize());
                }
                if (m != null) {
                    var cells = Multiblock.cells(net.minecraft.core.BlockPos.ZERO, Direction.SOUTH, m);
                    int got = 0;
                    for (BlockPos p : Multiblock.neighbors(net.minecraft.core.BlockPos.ZERO, Direction.SOUTH, m))
                        if (p.getY() == 0 && got < 4) { sb.append(" @").append(p.getX()).append(',').append(p.getZ()); got++; }
                    for (BlockPos p : cells) sb.append(" #").append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ());
                }
                sb.append('\n');
            }
            if (need > ProductionMachineBlockEntity.STOCK.length) over++;
        }
        String head = "slotcheck: jobs=" + n + " over6=" + over6 + " max=" + max + " overSlots=" + over;
        net.indcomplex.IndComplex.LOG.info("{}\n{}", head, sb);
        src.sendSuccess(() -> Component.literal(head), false);
        return over;
    }

    /** Dev: every job's output value vs the cheapest priced inputs -> run/job_audit.txt (balance check; machine time not counted). */
    static int jobAudit(CommandSourceStack src) {
        StringBuilder sb = new StringBuilder("job\toutput\tvalue\tinputs_cost\tmargin\tratio\tflags\n");
        int n = 0, loss = 0, unpriced = 0;
        for (net.indcomplex.machine.Job j : net.indcomplex.machine.Jobs.all()) {
            n++;
            String out = net.indcomplex.economy.Prices.idOf(j.output().get());
            long value = net.indcomplex.economy.Prices.base(out) * j.outCount(), cost = 0;
            StringBuilder flags = new StringBuilder();
            for (net.indcomplex.machine.Job.Input in : j.inputs()) {
                long best = Long.MAX_VALUE;
                for (net.minecraft.world.item.ItemStack st : in.ingredient().getItems()) {
                    long pr = net.indcomplex.economy.Prices.base(net.indcomplex.economy.Prices.idOf(st.getItem()));
                    if (pr > 0) best = Math.min(best, pr);
                }
                if (best == Long.MAX_VALUE) { flags.append("unpriced-input "); unpriced++; } else cost += best * in.count();
            }
            if (value <= 0) flags.append("unpriced-output ");
            else if (cost > value) { flags.append("LOSS "); loss++; }
            sb.append(j.id()).append('\t').append(out).append(" x").append(j.outCount()).append('\t').append(value).append('\t').append(cost)
              .append('\t').append(value - cost).append('\t').append(cost > 0 ? String.format("%.2f", value / (double) cost) : "-").append('\t').append(flags).append('\n');
        }
        StringBuilder jd = new StringBuilder("job\tkind\tminTier\tticks\toutId\toutCount\tmetal\tgraded\tinputs\n");
        for (net.indcomplex.machine.Job j : net.indcomplex.machine.Jobs.all()) {
            StringBuilder ins = new StringBuilder();
            for (net.indcomplex.machine.Job.Input in : j.inputs()) {
                net.minecraft.world.item.ItemStack[] its = in.ingredient().getItems();
                if (its.length == 0) continue;
                String iid = net.indcomplex.economy.Prices.idOf(its[0].getItem());
                ins.append(iid).append('=').append(in.count()).append('@').append(net.indcomplex.economy.Prices.base(iid)).append(';');
            }
            jd.append(j.id()).append('\t').append(j.kind()).append('\t').append(j.minTier()).append('\t').append(j.ticks()).append('\t')
              .append(net.indcomplex.economy.Prices.idOf(j.output().get())).append('\t').append(j.outCount()).append('\t').append(j.metal()).append('\t').append(j.graded()).append('\t').append(ins).append('\n');
        }
        StringBuilder pd = new StringBuilder("id\tcat\tbase\n");
        for (String id : net.indcomplex.economy.Prices.allIds()) pd.append(id).append('\t').append(net.indcomplex.economy.Prices.cat(id)).append('\t').append(net.indcomplex.economy.Prices.base(id)).append('\n');
        try {
            java.nio.file.Files.writeString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("bal_jobs.txt"), jd.toString());
            java.nio.file.Files.writeString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("bal_prices.txt"), pd.toString());
        } catch (java.io.IOException ex) { src.sendFailure(Component.literal("jobaudit dump: " + ex.getMessage())); }
        try { java.nio.file.Files.writeString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("job_audit.txt"), sb.toString()); }
        catch (java.io.IOException ex) { src.sendFailure(Component.literal("jobaudit: " + ex.getMessage())); return 0; }
        final int fn = n, fl = loss, fu = unpriced;
        src.sendSuccess(() -> Component.literal("jobaudit: " + fn + " jobs, " + fl + " lose money, " + fu + " unpriced inputs -> run/job_audit.txt"), false);
        return 1;
    }
}
