/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.NoStructures;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;

public final class LandModule {
    private LandModule() {}
    public static void init(IEventBus modBus) {
        modBus.addListener(LandNet::register);
        NoStructures.reserve(LandModule::boughtLand);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, (LevelEvent.Load e) -> {
            if (e.getLevel() instanceof ServerLevel s && s.dimension() == Level.OVERWORLD) NoStructures.changed();
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> LandEdges.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { ChunkLook.clear(); Overlap.clear(); LandEdges.clear(); });
    }

    /** No village or mill may start on a bought parcel. */
    private static List<int[]> boughtLand() {
        List<int[]> out = new ArrayList<>();
        MinecraftServer s = ServerLifecycleHooks.getCurrentServer();
        if (s == null || s.overworld() == null) return out;
        LandData land = LandData.get(s);
        for (Claim c : PropertyData.get(s.overworld()).deeds) if (land.isParcel(c.id)) out.add(new int[]{c.x0, c.z0, c.x1, c.z1});
        return out;
    }
}
