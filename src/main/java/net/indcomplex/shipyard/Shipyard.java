/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.shipyard;

import net.indcomplex.core.Reg;
import net.indcomplex.map.NationMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

public final class Shipyard {
    private Shipyard() {}
    public static final DeferredBlock<ProjectBoardBlock> BOARD = Reg.BLOCKS.register("ship_project_board",
            () -> new ProjectBoardBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(3f, 20f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> BOARD_ITEM = Reg.item("ship_project_board", p -> new BlockItem(BOARD.get(), p), Reg.Tab.ECONOMY);

    public static void init(IEventBus modBus) {
        ShipParts.init();
        net.indcomplex.core.Checks.add("dockback", DockBackCheck::run);
        NeoForge.EVENT_BUS.addListener(Shipyard::tick);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, (net.neoforged.neoforge.event.server.ServerStartedEvent e) -> DockDef.settle(e.getServer().overworld()));
        NeoForge.EVENT_BUS.addListener(ShipyardCommands::register);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> DockBuilder.JOBS.clear());
    }

    private static void tick(ServerTickEvent.Post e) {
        if (!NationMap.mapMode) return;
        ServerLevel lv = e.getServer().overworld();
        long t = e.getServer().getTickCount();
        if (lv.players().isEmpty() && DockBuilder.JOBS.isEmpty()) return;
        DockData data = DockData.get(lv);
        DockBuilder.tick(lv, data);
        for (DockDef d : DockDef.list()) {
            DockData.State st = data.st(d.id);
            if (!st.built || !near(lv, d)) continue;
            DockOps.phaseTick(lv, d, data, st);
            if (t % 20 == 2) {
                if (DockOps.active(st)) DockOps.progress(lv, d, data, st);
                Welders.wages(lv, d, data, st);
            }
            if (t % 10 == 2) Welders.crew(lv, d, st, t);
        }
        if (t % 200 == 77) for (DockDef d : DockDef.list()) {           // keep the lot registered (older worlds / reload)
            DockData.State st = data.st(d.id);
            if (st.built && DockBuilder.claimOf(lv, d) == null && near(lv, d)) DockBuilder.register(lv, d);
        }
    }

    static boolean near(ServerLevel lv, DockDef d) {
        var c = d.center(64);
        for (var p : lv.players()) { double dx = p.getX() - c.getX(), dz = p.getZ() - c.getZ(); if (dx * dx + dz * dz < 260.0 * 260.0) return true; }
        return false;
    }
}
