/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chips;

import net.indcomplex.core.Lanes;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.FabMade;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

public final class Chips {
    private Chips() {}

    public static void init(IEventBus modBus) {
        ChipJobs.items();
        Silicon.init();
        ChipJobs.smelting();
        ChipJobs.jobs();
        FabLane.init();
        FabSite.init();   // 043: the fab's own supplies
        Shops.BUYERS.merge("meridian_motors", (id, d) -> id.equals("indcomplex:silicon_wafer") ? 0.8 : 0, (a, b) -> (i, d) -> Math.max(a.of(i, d), b.of(i, d)));
        ChipCheck.register();
        FabCheck.register();
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent e) -> orders());   // the server's config is loaded by now
    }

    private static boolean ordersIn;

    /** Chip orders only take chips marked as made in a fab; wafers cannot be bought, so theirs need no mark. */
    private static void orders() {
        if (ordersIn || !Lanes.on("chips")) return;
        ordersIn = true;
        Contracts.addPool("silicon_wafer", 64, 128, "meridian_motors", 2, -1);
        Contracts.addPool("logic_chip", 128, 256, "meridian_motors", 1, FabMade.MIN_GRADE);
        Contracts.addPool("power_chip", 64, 128, "meridian_motors", 2, FabMade.MIN_GRADE);
        Contracts.addPool("memory_chip", 48, 144, "meridian_motors", 2, FabMade.MIN_GRADE);
        Contracts.addPool("processor_chip", 16, 48, "atlas_aerospace", 3, FabMade.MIN_GRADE);
        Contracts.addPool("ai_chip", 8, 16, "meridian_motors", 3, FabMade.MIN_GRADE);
    }

    /** Self-check only: run fab machines without a generator or town power. */
    static volatile boolean powerFree;
    public static boolean powerFree() { return powerFree; }   // 043: the satellite station asks too
    public static boolean powerForCheck(boolean on) { boolean was = powerFree; powerFree = on; return was; }
    /** Self-check only: the switch turned off while a machine is working. */
    static volatile boolean offForCheck;

    /** Why a chip fab machine may not start here (switched off, or no power), or null. The older machines are never held. */
    public static ProductionMachineBlockEntity.Status held(Level level, BlockPos pos, MachineType t) {
        if (!fabKind(t.kind)) return null;
        if (offForCheck || !Lanes.on("chips")) return ProductionMachineBlockEntity.Status.SWITCHED_OFF;
        if ((t.kind == MachineType.Kind.SLICE || t.kind == MachineType.Kind.EUV) && !FabLane.on()) return ProductionMachineBlockEntity.Status.SWITCHED_OFF;
        if (powerFree || net.indcomplex.power.Power.gridPowered(level, pos)) return null;
        return ProductionMachineBlockEntity.Status.NO_POWER;
    }

    public static boolean fabKind(MachineType.Kind k) {
        return k == MachineType.Kind.CRYSTAL || k == MachineType.Kind.WAFER || k == MachineType.Kind.LITHO
                || k == MachineType.Kind.THINFILM || k == MachineType.Kind.PACK
                || k == MachineType.Kind.SLICE || k == MachineType.Kind.EUV;
    }
}
