/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine.brand;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.machine.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.*;

final class MachineCommands {
    private MachineCommands() {}

    static void register(RegisterCommandsEvent e) {
        var d = e.getDispatcher();
        var word = StringArgumentType.word();
        d.register(Commands.literal("indcm").requires(s -> s.hasPermission(2))
                .then(Commands.literal("brandrow").then(Commands.argument("machine", word).then(Commands.argument("job", word).executes(c -> brandRow(c.getSource(), StringArgumentType.getString(c, "machine"), StringArgumentType.getString(c, "job"))))))
                .then(Commands.literal("report").executes(c -> report(c.getSource())))
                .then(Commands.literal("rowscan").then(Commands.argument("machine", word).executes(c -> rowScan(c.getSource(), StringArgumentType.getString(c, "machine")))))
                .then(Commands.literal("brandcycle").executes(c -> brandCycle(c.getSource())))
                .then(Commands.literal("everyrun").then(Commands.argument("ticks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 200000)).executes(c -> everyRun(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "ticks")))))
                .then(Commands.literal("brandrun").then(Commands.argument("ticks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 200000)).executes(c -> brandRun(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "ticks")))))
                .then(Commands.literal("sizetest").then(Commands.argument("machine", word).executes(c -> sizeTest(c.getSource(), StringArgumentType.getString(c, "machine")))))
                .then(Commands.literal("audit").executes(c -> audit(c.getSource())))
                .then(Commands.literal("open").executes(c -> { MachineNet.open(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("show").then(Commands.argument("machine", word).executes(c -> show(c.getSource(), StringArgumentType.getString(c, "machine"), ""))
                        .then(Commands.argument("brand", word).executes(c -> show(c.getSource(), StringArgumentType.getString(c, "machine"), StringArgumentType.getString(c, "brand"))))))
                .then(Commands.literal("brands").then(Commands.argument("machine", word).executes(c -> brands(c.getSource(), StringArgumentType.getString(c, "machine")))))
                .then(Commands.literal("showroom").executes(c -> showroom(c.getSource(), "", true)).then(Commands.argument("brand", word).executes(c -> showroom(c.getSource(), StringArgumentType.getString(c, "brand"), true))))
                .then(Commands.literal("showroomoff").executes(c -> showroom(c.getSource(), "", false)))
                .then(Commands.literal("give").then(Commands.argument("machine", word).then(Commands.argument("brand", word).executes(c -> give(c.getSource(), StringArgumentType.getString(c, "machine"), StringArgumentType.getString(c, "brand")))))));
    }

    static MachineType type(String id) { for (MachineType t : MachineType.values()) if (t.id.equals(id) || t.name().equalsIgnoreCase(id)) return t; return null; }
    static String job(MachineType t) { var l = Specs.jobs(t); if (l.isEmpty()) return ""; return l.get(Math.min(l.size() - 1, l.size() > 3 ? 2 : 0)).id(); }

    static boolean put(ServerLevel level, BlockPos o, Direction f, MachineType t, String brand, boolean run) {
        if (!DevCommands.place(level, o, f, t)) return false;
        if (level.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) {
            be.setBrand(brand);
            if (run) DevCommands.load(be, job(t));
        }
        return true;
    }

    static int show(CommandSourceStack s, String id, String brand) {
        MachineType t = type(id);
        if (t == null) { s.sendFailure(Component.literal("Unknown machine " + id)); return 0; }
        ServerPlayer p = s.getPlayer();
        BlockPos o = (p == null ? BlockPos.containing(s.getPosition()) : p.blockPosition()).offset(3, 0, 3);
        put(s.getLevel(), o, Direction.SOUTH, t, brand, true);
        s.sendSuccess(() -> Component.literal("Placed " + t.display + " at " + o.toShortString()), false);
        return 1;
    }

    static int brands(CommandSourceStack s, String id) {
        MachineType t = type(id);
        if (t == null) { s.sendFailure(Component.literal("Unknown machine " + id)); return 0; }
        ServerPlayer p = s.getPlayer();
        BlockPos o = (p == null ? BlockPos.containing(s.getPosition()) : p.blockPosition()).offset(3, 0, 3);
        int x = 0;
        for (Brand b : Brand.values()) { put(s.getLevel(), o.offset(x, 0, 0), Direction.SOUTH, t, b.plain() ? "" : b.id, true); x += t.w + 1; }
        s.sendSuccess(() -> Component.literal("Placed all brands of " + t.display + " from " + o.toShortString()), false);
        return 1;
    }

    /** One machine per 24 x 24 spot, 6 per row, starting 3 blocks east/south of the caller; run=false leaves them idle. */
    static int showroom(CommandSourceStack s, String brand, boolean run) {
        ServerPlayer p = s.getPlayer();
        BlockPos o = (p == null ? BlockPos.containing(s.getPosition()) : p.blockPosition()).offset(3, 0, 3);
        int n = 0;
        boolean on = false;
        for (MachineType t : MachineType.values()) {
            if (t == MachineType.METAL_PRINTER) { on = true; continue; }
            if (!on) continue;
            put(s.getLevel(), o.offset((n % 6) * 24, 0, (n / 6) * 24), Direction.SOUTH, t, brand, run);
            n++;
        }
        int fn = n;
        s.sendSuccess(() -> Component.literal("Placed " + fn + " new machines from " + o.toShortString() + (run ? " running" : " idle")), false);
        return n;
    }

    static final List<BlockPos> ROW = new ArrayList<>();

    /** A row of the same machine and job in plain + every brand, all started: the report command then shows what each one made. */
    static int brandRow(CommandSourceStack s, String id, String jobId) {
        MachineType t = type(id);
        if (t == null || Jobs.get(jobId) == null) { s.sendFailure(Component.literal("Unknown machine or job")); return 0; }
        ServerPlayer p = s.getPlayer();
        BlockPos o = (p == null ? BlockPos.containing(s.getPosition()) : p.blockPosition()).offset(3, 0, 3);
        ROW.clear();
        int x = 0;
        for (Brand b : Brand.values()) {
            BlockPos at = o.offset(x, 0, 0);
            if (DevCommands.place(s.getLevel(), at, Direction.SOUTH, t) && s.getLevel().getBlockEntity(at) instanceof ProductionMachineBlockEntity be) {
                be.setBrand(b.plain() ? "" : b.id);
                DevCommands.load(be, jobId);
                for (int i = 0; i < ProductionMachineBlockEntity.UP_N; i++) be.inv.setStackInSlot(ProductionMachineBlockEntity.UP0 + i, ItemStack.EMPTY);
                be.inv.setStackInSlot(ProductionMachineBlockEntity.UP0, new ItemStack(Machines.UPGRADES.get(MachineItems.Upgrade.SPINDLE_3).get()));   // same on every machine: x3 speed so enough cycles run
                ItemStack first = be.inv.getStackInSlot(0);
                if (!first.isEmpty()) for (int i : ProductionMachineBlockEntity.STOCK) if (i > 0 && be.inv.getStackInSlot(i).isEmpty() && Jobs.get(jobId).inputs().size() == 1) be.inv.setStackInSlot(i, first.copy());
                ROW.add(at);
            }
            x += t.w + 1;
        }
        s.sendSuccess(() -> Component.literal("brandrow: " + ROW.size() + " machines running " + jobId), false);
        return 1;
    }

    /** Ticks every machine of the last brandrow N times in one go (no waiting), then reports. Same ticks for every brand = fair comparison. */
    static int brandRun(CommandSourceStack s, int ticks) {
        for (BlockPos at : ROW) {
            if (!(s.getLevel().getBlockEntity(at) instanceof ProductionMachineBlockEntity be)) continue;
            var st = s.getLevel().getBlockState(at);
            for (int i = 0; i < ticks; i++) ProductionMachineBlockEntity.serverTick(s.getLevel(), at, st, be);
        }
        return report(s);
    }

    /** One part on every new machine: places each, loads the first job that fits its size limit, ticks N times, logs what came out. */
    static int everyRun(CommandSourceStack s, int ticks) {
        StringBuilder sb = new StringBuilder();
        BlockPos o0 = BlockPos.containing(s.getPosition()).offset(3, 0, 3);
        int x = 0, ok = 0, total = 0;
        boolean after = false;
        for (MachineType t : MachineType.values()) {
            if (t == MachineType.METAL_PRINTER) { after = true; continue; }
            if (!after) continue;
            total++;
            BlockPos at = o0.offset(x, 0, 0);
            x += t.w + 2;
            if (!DevCommands.place(s.getLevel(), at, Direction.SOUTH, t) || !(s.getLevel().getBlockEntity(at) instanceof ProductionMachineBlockEntity be)) { sb.append(t.id).append("  PLACE FAILED\n"); continue; }
            Job pick = null;
            for (Job j : be.jobs()) if (Sizing.fits(t, j) && j.insertLevel() >= 0) { pick = j; break; }
            if (pick == null) { sb.append(String.format("%-20s NO JOB THAT FITS\n", t.id)); continue; }
            DevCommands.load(be, pick.id());
            var st = s.getLevel().getBlockState(at);
            for (int i = 0; i < ticks; i++) ProductionMachineBlockEntity.serverTick(s.getLevel(), at, st, be);
            int parts = 0;
            for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) parts += be.inv.getStackInSlot(i).getCount();
            if (parts > 0) ok++;
            sb.append(String.format("%-20s job=%-22s parts=%d status=%s%n", t.id, pick.id(), parts, be.status()));
        }
        sb.append("machines that made a part: ").append(ok).append(" of ").append(total).append("\n");
        try { java.nio.file.Files.writeString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("every_run.txt"), sb.toString()); } catch (java.io.IOException ex) { /* logged below */ }
        net.indcomplex.IndComplex.LOG.info("indcm everyrun:\n{}", sb);
        return ok;
    }

    /** After a restart: rebuild the row positions the way brandrow laid them out (no placing), then report what the loaded world holds. */
    static int rowScan(CommandSourceStack s, String machineId) {
        MachineType t = byId(machineId);
        if (t == null) return 0;
        BlockPos o = BlockPos.containing(s.getPosition()).offset(3, 0, 3);
        ROW.clear();
        int x = 0;
        for (Brand b : Brand.values()) { ROW.add(o.offset(x, 0, 0)); x += t.w + 1; }
        return report(s);
    }

    /** Break each machine of the row (loot is evaluated with its block entity), put the drop back with the item's components, compare brands. */
    static int brandCycle(CommandSourceStack s) {
        ServerLevel lv = s.getLevel();
        int same = 0, total = 0;
        StringBuilder sb = new StringBuilder();
        for (BlockPos at : new ArrayList<>(ROW)) {
            if (!(lv.getBlockEntity(at) instanceof ProductionMachineBlockEntity be)) continue;
            total++;
            String before = be.brand().plain() ? "plain" : be.brand().id;
            var st = lv.getBlockState(at);
            Direction f = st.getValue(net.indcomplex.machine.MultiblockControllerBlock.FACING);
            MachineType t = be.machineType();
            List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(st, lv, at, be);
            ItemStack stack = drops.isEmpty() ? ItemStack.EMPTY : drops.get(0);
            String onItem = stack.isEmpty() ? "(no drop)" : stack.getOrDefault(Brands.BRAND.get(), "");
            for (BlockPos p : Multiblock.cells(at, f, t)) lv.removeBlock(p, false);
            lv.setBlock(at, st, 3);
            if (lv.getBlockEntity(at) instanceof ProductionMachineBlockEntity nb) {
                nb.applyComponentsFromItemStack(stack);
                ((net.indcomplex.machine.MultiblockControllerBlock) st.getBlock()).setPlacedBy(lv, at, st, null, stack);
                String after = nb.brand().plain() ? "plain" : nb.brand().id;
                boolean ok = after.equals(before);
                if (ok) same++;
                sb.append(String.format("%-9s drop-brand=%-9s after-place=%-9s %s%n", before, onItem.isEmpty() ? "plain" : onItem, after, ok ? "KEPT" : "LOST"));
            }
        }
        sb.append("brand kept after break + place: ").append(same).append(" of ").append(total).append("\n");
        net.indcomplex.IndComplex.LOG.info("indcm brandcycle:\n{}", sb);
        return same;
    }

    private static MachineType byId(String id) { for (MachineType t : MachineType.values()) if (t.id.equals(id)) return t; return null; }

    /** Logs, per machine of the last brandrow (or any placed machine nearby), the brand, status, outputs with grades and insert wear. */
    static int report(CommandSourceStack s) {
        StringBuilder sb = new StringBuilder();
        for (BlockPos at : ROW) {
            if (!(s.getLevel().getBlockEntity(at) instanceof ProductionMachineBlockEntity be)) continue;
            int parts = 0; int[] gr = new int[3]; int cycles = 0;
            for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
                ItemStack st = be.inv.getStackInSlot(i);
                if (st.isEmpty()) continue;
                parts += st.getCount();
                Integer g = st.get(Machines.GRADE.get());
                gr[g == null ? 1 : Math.max(0, Math.min(2, g))] += st.getCount();
            }
            ItemStack ins = be.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT);
            sb.append(String.format("%-8s %-14s status=%s parts=%d  gradeA=%d gradeB=%d gradeC=%d  insertDamage=%d  speedMult=%.2f\n",
                    be.brand().plain() ? "plain" : be.brand().id, be.machineType().id, be.status(), parts, gr[0], gr[1], gr[2], ins.isEmpty() ? -1 : ins.getDamageValue(), be.speedMult()));
        }
        String out = sb.toString();
        try { java.nio.file.Files.writeString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("brand_report.txt"), out); } catch (java.io.IOException ex) { /* shown below */ }
        net.indcomplex.IndComplex.LOG.info("indcm report:\n{}", out);
        s.sendSuccess(() -> Component.literal("indcm report written to run/brand_report.txt"), false);
        return 1;
    }

    /** Puts a job that is too big for the machine into a machine and logs the status the screen shows. */
    static int sizeTest(CommandSourceStack s, String id) {
        MachineType t = type(id);
        if (t == null) { s.sendFailure(Component.literal("Unknown machine")); return 0; }
        Job big = null;
        for (Job j : Specs.jobs(t)) if (!Sizing.fits(t, j)) { big = j; break; }
        if (big == null) { s.sendFailure(Component.literal(t.id + ": every listed job fits")); return 0; }
        ServerPlayer p = s.getPlayer();
        BlockPos o = (p == null ? BlockPos.containing(s.getPosition()) : p.blockPosition()).offset(3, 0, 3);
        if (DevCommands.place(s.getLevel(), o, Direction.SOUTH, t) && s.getLevel().getBlockEntity(o) instanceof ProductionMachineBlockEntity be) {
            DevCommands.load(be, big.id());
            ROW.clear(); ROW.add(o);
        }
        String why = Sizing.why(t, big);
        net.indcomplex.IndComplex.LOG.info("indcm sizetest: {} job {} (size {}, machine limit {}) -> {}", t.id, big.id(), Sizing.of(big), Sizing.max(t), why);
        s.sendSuccess(() -> Component.literal(why), false);
        return 1;
    }

    static int give(CommandSourceStack s, String id, String brand) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        MachineType t = type(id);
        if (t == null) { s.sendFailure(Component.literal("Unknown machine " + id)); return 0; }
        ItemStack st = Brands.stack(t, Brand.of(brand));
        s.getPlayerOrException().getInventory().add(st);
        return 1;
    }

    /** Checks the promise "nothing makeable today becomes impossible" and lists what each machine can do. Result in run/machines_audit.txt. */
    static int audit(CommandSourceStack s) {
        Set<String> fresh = new HashSet<>(MoreParts.IDS);
        List<MachineType> old = new ArrayList<>();
        for (MachineType t : MachineType.values()) { if (t == MachineType.METAL_PRINTER) break; if (t.kind.production()) old.add(t); }
        StringBuilder sb = new StringBuilder();
        int lost = 0, oldPairs = 0;
        for (MachineType t : old) {
            for (Job j : Jobs.all()) {
                if (fresh.contains(j.id())) continue;
                boolean wasOk = j.kind() == t.kind && j.minTier() <= t.tier;
                if (!wasOk) continue;
                oldPairs++;
                if (!t.canRun(j) || !Sizing.fits(t, j)) { lost++; sb.append("LOST\t").append(t.id).append('\t').append(j.id()).append('\t').append(Sizing.of(j)).append(" > ").append(Sizing.max(t)).append('\n'); }
            }
        }
        int newJobs = fresh.size(), unreachable = 0;
        for (String id : fresh) {
            Job j = Jobs.get(id);
            boolean any = false;
            for (MachineType t : MachineType.values()) if (t.canRun(j) && Sizing.fits(t, j)) { any = true; break; }
            if (!any) { unreachable++; sb.append("NO MACHINE\t").append(id).append('\n'); }
        }
        sb.append("\nmachine\tsize limit\tjobs\tbest at\n");
        for (MachineType t : Specs.catalog()) {
            int fit = 0, big = 0;
            for (Job j : Specs.jobs(t)) { if (Sizing.fits(t, j)) fit++; else big++; }
            sb.append(t.id).append('\t').append(Sizing.max(t)).append('\t').append(fit).append(" (+").append(big).append(" too big)\t").append(Specs.bestAt(t, Brand.PLAIN)).append('\n');
        }
        try { java.nio.file.Files.writeString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("machines_audit.txt"), sb.toString()); } catch (java.io.IOException ex) { /* chat line still shows the result */ }
        int fl = lost, fo = oldPairs, fu = unreachable;
        s.sendSuccess(() -> Component.literal("indcm audit: " + fo + " old machine+job pairs, " + fl + " lost; " + newJobs + " new jobs, " + fu + " with no machine -> run/machines_audit.txt"), false);
        return 1;
    }
}
