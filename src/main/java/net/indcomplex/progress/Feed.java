/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.IndComplex;
import net.indcomplex.cnc.DesktopCncBlockEntity;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.Set;
import java.util.UUID;

/** The one event feed. Listeners only record; money is never moved here. A fault here must never stop a machine or a delivery. */
public final class Feed {
    private Feed() {}

    public enum Type { PART_MADE, INSPECTED, PRINTED, ORDER_DONE, ORDER_FAILED }

    /** grade: 0 = A, 1 = B, 2 = C, -1 = none. */
    public record Ev(Type type, UUID owner, int count, long money, int grade, ContractBoard.Contract contract) {}

    static void safe(Runnable r) {
        try { r.run(); } catch (Exception e) { IndComplex.LOG.error("progress: {}", e.toString(), e); }
    }

    public static void post(MinecraftServer s, Ev e) {
        if (!Progress.on() || e.owner() == null) return;
        safe(() -> handle(s, e));
        safe(() -> net.indcomplex.prog3.Skills.event(s, e));
    }

    private static void handle(MinecraftServer s, Ev e) {
        ProgressData d = ProgressData.get(s);
        Set<UUID> who = ProgressData.members(s, e.owner());
        switch (e.type()) {
            case PART_MADE -> {
                d.add(who, "parts", e.count());
                if (e.grade() == 0) for (UUID u : who) d.player(u).putBoolean("madeA", true);
            }
            case PRINTED -> d.add(who, "prints", e.count());
            case INSPECTED -> {   // kept quietly, for certifications in a later version
                for (UUID u : who) {
                    CompoundTag p = d.player(u);
                    int[] old = p.getIntArray("grades");
                    int n = Math.min(100, old.length + Math.min(100, e.count()));
                    int[] ring = new int[n];
                    for (int i = 0; i < n; i++) { int back = n - 1 - i; ring[i] = back < e.count() ? e.grade() : old[old.length - 1 - (back - e.count())]; }
                    p.put("grades", new IntArrayTag(ring));
                    p.putLong("inspected", p.getLong("inspected") + e.count());
                }
                d.setDirty();
            }
            case ORDER_DONE -> {
                d.add(who, "money", e.money());
                d.add(who, "orders", 1);
                if (!e.contract().mark.isEmpty()) for (UUID u : who) d.player(u).putBoolean("certified", true);
                Regulars.delivered(s, who, e.contract());
                Levels.refresh(s, e.owner(), false);
            }
            case ORDER_FAILED -> Regulars.failed(s, who, e.contract());
        }
    }

    private static UUID ownerOf(ProductionMachineBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel sl)) return null;
        var r = ShopRegistry.get(sl.getServer()).recs.get(sl.dimension().location() + "|" + be.getBlockPos().asLong());
        return r == null ? null : r.owner;
    }

    private static void machine(ProductionMachineBlockEntity be, Type type, ItemStack out) {
        if (!(be.getLevel() instanceof ServerLevel sl)) return;
        safe(() -> {
            Integer g = out.get(Machines.GRADE.get());
            post(sl.getServer(), new Ev(type, ownerOf(be), out.getCount(), 0, g == null ? -1 : g, null));
        });
    }
    public static void partMade(ProductionMachineBlockEntity be, ItemStack out) { machine(be, Type.PART_MADE, out); }
    public static void inspected(ProductionMachineBlockEntity be, ItemStack out) {
        machine(be, Type.INSPECTED, out);
        if (be.getLevel() instanceof ServerLevel sl) safe(() -> Marks.stamp(sl.getServer(), ownerOf(be), out));
    }

    /** A desktop CNC has no owner: the nearest player within 16 blocks gets the print. */
    public static void printed(DesktopCncBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel sl)) return;
        var pos = be.getBlockPos();
        var p = sl.getNearestPlayer(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 16, false);
        if (p != null) post(sl.getServer(), new Ev(Type.PRINTED, p.getUUID(), 1, 0, -1, null));
    }

    public static void done(MinecraftServer s, ContractBoard.Contract c, long pay) { post(s, new Ev(Type.ORDER_DONE, c.winner, c.qty, pay, -1, c)); }
    public static void failed(MinecraftServer s, ContractBoard.Contract c) { post(s, new Ev(Type.ORDER_FAILED, c.winner, c.qty, 0, -1, c)); }
}
