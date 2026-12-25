/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.*;

public final class MakesIndex {
    private MakesIndex() {}

    private static Map<Item, List<MachineType>> BY_ITEM;
    private static final Map<MachineType, List<Item>> BY_MACHINE = new EnumMap<>(MachineType.class);
    private static int builtFor = -1;

    private static synchronized void build() {
        int n = Jobs.all().size();
        if (builtFor == n && BY_ITEM != null) return;
        Map<Item, List<MachineType>> m = new LinkedHashMap<>();
        BY_MACHINE.clear();
        for (Job j : Jobs.all()) {
            Item out;
            try { out = j.output().get(); } catch (Throwable t) { continue; }
            if (out == null) continue;
            for (MachineType t : MachineType.values()) if (t.canRun(j)) {
                List<MachineType> l = m.computeIfAbsent(out, k -> new ArrayList<>());
                if (!l.contains(t)) l.add(t);
                List<Item> mi = BY_MACHINE.computeIfAbsent(t, k -> new ArrayList<>());
                if (!mi.contains(out)) mi.add(out);
            }
        }
        // cheapest / simplest machine first
        for (List<MachineType> l : m.values()) l.sort(Comparator.comparingInt((MachineType t) -> t.tier).thenComparingInt(t -> t.price));
        BY_ITEM = m; builtFor = n;
    }

    /** Machines that can make this item, simplest/cheapest first (empty if no machine job makes it). */
    public static List<MachineType> machinesFor(Item item) { build(); return BY_ITEM.getOrDefault(item, List.of()); }

    /** Items this machine can make, in job order. */
    public static List<Item> itemsFor(MachineType t) { build(); return BY_MACHINE.getOrDefault(t, List.of()); }

    /** The machine type if this item is a machine, else null. */
    public static MachineType typeOf(Item item) {
        if (item instanceof MultiblockItem mi && mi.getBlock() instanceof MultiblockControllerBlock mb) return mb.type;
        return null;
    }

    /** "CNC Machining Center, Manual Knee Mill or Bench Mill (+9 more)", or "" if no machine makes it. */
    public static String madeOn(Item item, int max) {
        List<MachineType> l = machinesFor(item);
        if (l.isEmpty()) return "";
        int n = Math.min(max, l.size());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(i == n - 1 && l.size() == n ? " or " : ", ");
            sb.append(l.get(i).display);
        }
        if (l.size() > n) sb.append(" (+").append(l.size() - n).append(" more)");
        return sb.toString();
    }

    /** {@link #madeOn}, plus the places that are not machines: ships are only built in a dry dock. */
    public static String whereMade(Item item, int max) {
        String m = madeOn(item, max);
        return !m.isEmpty() ? m : item instanceof net.indcomplex.naval.ShipItem ? "Shipyard" : "";
    }

    /** "Sleeve, Shaft, Gear (+12 more)" or "" (generators say electricity). max<=0 = full list. */
    public static String makes(MachineType t, int max) {
        if (t.name().startsWith("GEN_")) return "electricity";
        List<Item> l = itemsFor(t);
        if (l.isEmpty()) return "";
        int n = max <= 0 ? l.size() : Math.min(max, l.size());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) { if (i > 0) sb.append(", "); sb.append(new ItemStack(l.get(i)).getHoverName().getString()); }
        if (l.size() > n) sb.append(" (+").append(l.size() - n).append(" more)");
        String lot = net.indcomplex.aero.AeroGate.needText(t);
        return lot == null ? sb.toString() : sb + ". " + lot;
    }
}
