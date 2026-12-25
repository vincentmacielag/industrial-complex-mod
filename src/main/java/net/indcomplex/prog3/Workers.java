/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.prog3;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Money;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.*;

/** Worker training and the foreman. Kept in the worker's own saved data (NeoForge persistent data). */
public final class Workers {
    private Workers() {}

    public static final String[] GRADES = {"New", "Trained", "Skilled", "Expert", "Master"};
    static final int[] UNITS = {0, 200, 600, 1500, 3000};
    static final long[] COURSE = {0, 1_000, 4_000, 12_000, 30_000};
    static final long COURSE_TICKS = 24_000, FOREMAN_FEE = 5_000;
    static final int SECTION = 6, RANGE = 24;

    /** A machinist seen at a machine in the last few seconds. */
    private record At(UUID npc, int grade, long time) {}
    private static final Map<Long, At> AT = new HashMap<>();
    private static final Map<UUID, Map<UUID, Long>> SECTIONS = new HashMap<>();

    static void clear() { AT.clear(); SECTIONS.clear(); }

    static CompoundTag tag(IndustrialNpc n) {
        CompoundTag all = n.getPersistentData();
        if (!all.contains("prog3", 10)) all.put("prog3", new CompoundTag());
        return all.getCompound("prog3");
    }

    static boolean trainable(IndustrialNpc n) {
        return n.isHired() && switch (n.role()) { case "machinist", "loader", "hauler", "salesperson", "welder", "aircraft_tech" -> true; default -> false; };
    }

    static int gradeFor(double units, int course) {
        int g = 0;
        while (g < 4 && units >= UNITS[g + 1]) g++;
        return Math.max(g, Math.min(4, course));
    }

    public static int grade(IndustrialNpc n) {
        CompoundTag t = n.getPersistentData().getCompound("prog3");
        return gradeFor(t.getDouble("units"), t.getInt("grade"));
    }

    /** With a foreman's section one grade higher. */
    static int acting(IndustrialNpc n) {
        if (!Careers.on()) return 0;
        return Math.min(4, grade(n) + (inSection(n) ? 1 : 0));
    }

    public static boolean foreman(IndustrialNpc n) { return n.getPersistentData().getCompound("prog3").getBoolean("foreman"); }

    static boolean inSection(IndustrialNpc n) {
        long now = n.level().getGameTime();
        for (var sec : SECTIONS.values()) { Long t = sec.get(n.getUUID()); if (t != null && now - t < 100) return true; }
        return false;
    }

    static void work(IndustrialNpc n, int units) {
        if (!Careers.on() || !trainable(n)) return;
        CompoundTag t = tag(n);
        int was = grade(n);
        t.putDouble("units", t.getDouble("units") + units * (inSection(n) ? 1.5 : 1));
        if (grade(n) > was) tell(n, n.npcName() + " is now " + GRADES[grade(n)] + ".");
    }

    private static void tell(IndustrialNpc n, String msg) {
        var s = n.getServer();
        if (s != null && n.owner() != null) net.indcomplex.progress.Progress.tell(s, n.owner(), msg);
    }

    /** Called from the worker's own tick, once a second. */
    public static void tick(IndustrialNpc n, ServerLevel sl) {
        if (!n.isHired()) return;
        boolean trained = n.getPersistentData().contains("prog3", 10);
        int g = acting(n);
        var speed = n.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            var id = net.indcomplex.core.Reg.id("careers_walk");
            speed.removeModifier(id);
            if (g > 0 && n.role().equals("hauler")) speed.addTransientModifier(new AttributeModifier(id, 0.05 * g, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
        BlockPos m = n.machinePos();
        if (m != null && !n.isPaused() && n.distanceToSqr(m.getX() + .5, m.getY(), m.getZ() + .5) < 64) AT.put(m.asLong(), new At(n.getUUID(), g, sl.getGameTime()));
        if (!Careers.on()) return;
        boolean holds = !n.getMainHandItem().isEmpty();
        if (holds) tag(n).putBoolean("holds", true);
        else if (trained && tag(n).getBoolean("holds")) { tag(n).putBoolean("holds", false); work(n, 1); }
        if (trained) {
            CompoundTag t = tag(n);
            if (t.getLong("courseEnd") > 0 && sl.getGameTime() >= t.getLong("courseEnd")) {
                t.putInt("grade", t.getInt("courseGrade"));
                t.remove("courseEnd");
                tell(n, n.npcName() + " finished the course: " + GRADES[grade(n)] + ".");
            }
        }
        if (foreman(n) && !n.isPaused()) lead(n, sl);
    }

    private static void lead(IndustrialNpc f, ServerLevel sl) {
        Map<UUID, Long> sec = SECTIONS.computeIfAbsent(f.getUUID(), k -> new HashMap<>());
        sec.values().removeIf(t -> sl.getGameTime() - t >= 100 || sl.getGameTime() < t);
        for (IndustrialNpc w : sl.getEntitiesOfClass(IndustrialNpc.class, f.getBoundingBox().inflate(RANGE))) {
            if (w == f || !trainable(w) || foreman(w) || !Objects.equals(w.owner(), f.owner())) continue;
            if (sec.containsKey(w.getUUID()) || sec.size() < SECTION && !inSection(w)) sec.put(w.getUUID(), sl.getGameTime());
            if (sec.containsKey(w.getUUID()) && sl.getGameTime() % 1200 < 20 && w.machinePos() != null) insert(sl, w.machinePos());
        }
    }

    /** An empty insert slot is filled from a chest within 4 blocks of the machine. One item moves, nothing is made. */
    static boolean insert(ServerLevel sl, BlockPos machine) {
        if (!net.indcomplex.core.ChunkGate.has(sl, machine) || !(sl.getBlockEntity(machine) instanceof ProductionMachineBlockEntity be)) return false;
        if (!be.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty() || be.job() == null || be.job().insertLevel() <= 0) return false;
        for (BlockPos p : BlockPos.betweenClosed(machine.offset(-4, -1, -4), machine.offset(4, 2, 4))) {
            BlockEntity c = sl.getBlockEntity(p);
            if (c == null || c instanceof ProductionMachineBlockEntity || !(c instanceof net.minecraft.world.Container)) continue;
            IItemHandler h = sl.getCapability(Capabilities.ItemHandler.BLOCK, p, null);
            if (h == null) continue;
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack st = h.extractItem(i, 1, true);
                if (st.isEmpty() || !be.inv.isItemValid(ProductionMachineBlockEntity.INSERT, st)) continue;
                be.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, h.extractItem(i, 1, false));
                return true;
            }
        }
        return false;
    }

    private static At at(ServerLevel sl, ProductionMachineBlockEntity be) {
        At a = AT.get(be.getBlockPos().asLong());
        return a != null && sl.getGameTime() - a.time() < 100 && sl.getGameTime() >= a.time() ? a : null;
    }

    static boolean tended(ServerLevel sl, ProductionMachineBlockEntity be) { return at(sl, be) != null; }

    static double speed(ServerLevel sl, ProductionMachineBlockEntity be) {
        At a = at(sl, be);
        return a == null ? 0 : 0.03 * a.grade();
    }

    static void cycle(ServerLevel sl, ProductionMachineBlockEntity be) {
        At a = at(sl, be);
        if (a != null && sl.getEntity(a.npc()) instanceof IndustrialNpc n) work(n, 1);
    }

    public static int trip(IndustrialNpc n) { return 16 + 8 * acting(n); }
    public static int round(IndustrialNpc n) { return 64 + 16 * acting(n); }
    public static void moved(IndustrialNpc n) { work(n, 1); }
    public static void sold(IndustrialNpc n, int items) { if (items > 0) work(n, 1); }
    public static int wageMult(IndustrialNpc n) { return Careers.on() && foreman(n) ? 2 : 1; }

    public static String note(IndustrialNpc n) {
        if (!Careers.on() || !trainable(n)) return "";
        int g = grade(n);
        String s = g > 0 ? " " + GRADES[g] + " (training is lost if fired)." : "";
        if (foreman(n)) s += " Foreman, leading " + SECTIONS.getOrDefault(n.getUUID(), Map.of()).size() + " of " + SECTION + ".";
        return s + " Train in Tablet > Progress > Crew.";
    }

    /** The player's own workers that are loaded now. */
    static List<IndustrialNpc> mine(ServerPlayer p) {
        List<IndustrialNpc> out = new ArrayList<>();
        for (ServerLevel l : p.server.getAllLevels())
            for (var e : l.getAllEntities())
                if (e instanceof IndustrialNpc n && !n.isRemoved() && p.getUUID().equals(n.owner()) && trainable(n)) out.add(n);
        out.sort(Comparator.comparing(IndustrialNpc::npcName));
        return out;
    }

    private static IndustrialNpc own(ServerPlayer p, String id) {
        for (IndustrialNpc n : mine(p)) if (n.getStringUUID().equals(id)) return n;
        return null;
    }

    static String course(ServerPlayer p, String id) {
        IndustrialNpc n = own(p, id);
        if (n == null) return "That worker is not yours or not loaded.";
        int g = grade(n);
        if (g >= 4) return n.npcName() + " is already a Master.";
        if (tag(n).getLong("courseEnd") > 0) return n.npcName() + " is already on a course.";
        long price = COURSE[g + 1];
        if (!Hooks.charge.charge(p, price, "Course: " + n.npcName())) return "The course costs " + Money.fmt(price) + ".";
        tag(n).putInt("courseGrade", g + 1);
        tag(n).putLong("courseEnd", p.serverLevel().getServer().overworld().getGameTime() + COURSE_TICKS);
        return n.npcName() + " starts the " + GRADES[g + 1] + " course: 20 minutes, " + Money.fmt(price) + ".";
    }

    static String promote(ServerPlayer p, String id) {
        IndustrialNpc n = own(p, id);
        if (n == null) return "That worker is not yours or not loaded.";
        if (foreman(n)) { tag(n).putBoolean("foreman", false); SECTIONS.remove(n.getUUID()); return n.npcName() + " is no longer a foreman (normal wage again)."; }
        if (grade(n) < 2) return "A foreman must be Skilled or better.";
        if (!Hooks.charge.charge(p, FOREMAN_FEE, "Foreman: " + n.npcName())) return "Making a foreman costs " + Money.fmt(FOREMAN_FEE) + ".";
        tag(n).putBoolean("foreman", true);
        return n.npcName() + " is a foreman: leads up to " + SECTION + " of your workers within " + RANGE + " blocks. Wage is now " + Money.fmt(2L * n.wage() / wageMult(n)) + " a day.";
    }
}
