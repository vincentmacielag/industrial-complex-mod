/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Reg;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.Map;

public final class ListPaid {
    private ListPaid() {}

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> LIST_PAID =
            Reg.COMPONENTS.registerComponentType("list_paid", b -> b.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));

    /** List prices before the rise. Order pay bonus and rated power still use these. */
    private static final Map<MachineType, Long> OLD = new java.util.EnumMap<>(Map.of(
            MachineType.CRYSTAL_PULLER, 60_000L, MachineType.WAFER_LINE, 48_000L, MachineType.WAFER_SAW, 90_000L,
            MachineType.LITHOGRAPHY_CELL, 220_000L, MachineType.PROCESS_CLUSTER, 180_000L, MachineType.ASSEMBLY_TEST_LINE, 90_000L,
            MachineType.EUV_SCANNER, 2_500_000L, MachineType.SMT_LINE, 40_000L, MachineType.COMPUTER_LINE, 70_000L,
            MachineType.BURN_IN_RACK, 55_000L));

    static {
        OLD.put(MachineType.DRILL_TAP, 12_500L);
        OLD.put(MachineType.LATHE_15, 14_500L);
        OLD.put(MachineType.CYL_GRINDER, 18_000L);
        OLD.put(MachineType.FIVE_AXIS_SMALL, 19_000L);
        OLD.put(MachineType.GEAR_HOBBER, 21_000L);
        OLD.put(MachineType.INJECTION_MOLDER, 24_000L);
        OLD.put(MachineType.SINKER_EDM, 26_000L);
        OLD.put(MachineType.FORGING_PRESS, 28_000L);
        OLD.put(MachineType.FIVE_AXIS_MILL, 28_000L);
        OLD.put(MachineType.WELD_CELL, 42_000L);
        OLD.put(MachineType.VACUUM_FURNACE, 48_000L);
        OLD.put(MachineType.VTL, 48_000L);
        OLD.put(MachineType.BIG_BORE_LATHE, 62_000L);
        OLD.put(MachineType.FIVE_AXIS_LARGE, 72_000L);
        OLD.put(MachineType.METAL_PRINTER, 85_000L);
        OLD.put(MachineType.BAR_FED_LATHE, 90_000L);
        OLD.put(MachineType.LASER_CELL, 110_000L);
        OLD.put(MachineType.HMC, 120_000L);
        OLD.put(MachineType.GANTRY_MILL, 130_000L);
        OLD.put(MachineType.ROBOTIC_LINE, 200_000L);
        OLD.put(MachineType.VEHICLE_LINE, 90_000L);
    }

    private static long oldSpindle(ItemStack s) {
        String id = s.isEmpty() ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        return id.equals("spindle_upgrade_2") ? 1_400 : id.equals("spindle_upgrade_3") ? 3_000 : 0;
    }

    /** A spindle II or III from before the rise: its buyer keeps the old share too, so it sells for what it always did. */
    public static boolean oldSpindleStack(ItemStack s) { return oldSpindle(s) > 0 && !s.has(LIST_PAID.get()); }

    private static final Map<MachineType, Long> OIL_OLD = Map.of(MachineType.PUMPJACK, 900L, MachineType.REFINERY, 1_400L);

    private static Long before(MachineType t) { return OLD.containsKey(t) ? OLD.get(t) : OIL_OLD.get(t); }

    public static void init() {}

    public static long old(MachineType t) { return OLD.getOrDefault(t, (long) t.price); }

    private static MachineType repriced(ItemStack s) {
        return s.getItem() instanceof BlockItem b && b.getBlock() instanceof MultiblockControllerBlock m && before(m.type) != null ? m.type : null;
    }

    public static boolean covers(ItemStack s) { return repriced(s) != null || s.has(net.indcomplex.plants.Plants.BUILD.get()); }

    /** The list price this one stack is worth: listNow, or less for a repriced machine bought at a lower price. */
    public static long base(ItemStack s, long listNow) {
        String built = s.get(net.indcomplex.plants.Plants.BUILD.get());
        if (built != null && s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof MultiblockControllerBlock mc)
            return Math.min(listNow, net.indcomplex.plants.Build.partsValue(mc.type, built));
        MachineType t = repriced(s);
        long spindle = oldSpindle(s);
        if (t == null && spindle == 0) return listNow;
        Long paid = s.get(LIST_PAID.get());
        return Math.min(listNow, paid != null ? paid : t != null ? before(t) : spindle);
    }

    /** The same for a placed machine that is known only by its type id: paid 0 = bought before the price rise. */
    public static long worth(String typeId, long paid, long listNow) {
        for (MachineType t : MachineType.values()) if (before(t) != null && t.id.equals(typeId)) return Math.min(listNow, paid > 0 ? paid : before(t));
        return listNow;
    }

    /** Marks a machine that was just bought at today's list price. Anything else is left as it is. */
    public static ItemStack stamp(ItemStack s) { return stamp(s, Long.MAX_VALUE); }

    /** The same for a shop that charged "paid" for one: a day's discount or a sale never counts as list price. */
    public static ItemStack stamp(ItemStack s, long paid) {
        MachineType t = repriced(s);
        if (t != null) s.set(LIST_PAID.get(), Math.min(t.price, paid));
        else if (oldSpindle(s) > 0) s.set(LIST_PAID.get(), Math.min(net.indcomplex.economy.Prices.base(net.indcomplex.economy.Prices.idOf(s.getItem())), paid));
        return s;
    }
}
