/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.traffic;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class Traffic {
    private Traffic() {}
    public static final DeferredHolder<SoundEvent, SoundEvent> HORN = Reg.sound("car_horn");
    @SuppressWarnings("unchecked")
    public static final DeferredHolder<EntityType<?>, EntityType<TrafficVehicle>>[] TYPES = new DeferredHolder[Kinds.COUNT];
    static {
        for (int k = 0; k < Kinds.COUNT; k++) {
            final int kk = k;
            float w = Math.min(2.6f, Math.max(2.0f, Kinds.WID[k])), h = Kinds.HGT[k];
            TYPES[k] = Reg.ENTITIES.register(Kinds.ID[k], () -> EntityType.Builder.<TrafficVehicle>of((t, l) -> new TrafficVehicle(t, l, kk), MobCategory.MISC)
                    .sized(w, h).clientTrackingRange(16).updateInterval(1).fireImmune().build(Kinds.ID[kk]));
        }
    }

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(Traffic::onTick);
        NeoForge.EVENT_BUS.addListener(TrafficCommands::register);
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            Hooks.roadAhead = (lv, pos, yaw, dist) -> {
                try { return RoadNet.get(lv).ahead(pos.getX() + 0.5, pos.getZ() + 0.5, yaw, dist); } catch (Exception ex) { return null; }
            };
            Hooks.nationSupply = n -> {
                MinecraftServer s = SERVER;
                return s == null || n == null ? 1.0 : TrafficData.get(s.overworld()).supplyOf(n);
            };
            SERVER = e.getServer();
            IndComplex.LOG.info("traffic: ready (roads {}, convoys {})", RoadNet.get(e.getServer().overworld()).roads.size(), TrafficData.get(e.getServer().overworld()).convoys.size());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { SERVER = null; TrafficVehicle.ALL.clear(); TrafficManager.reset(); });
    }
    static volatile MinecraftServer SERVER;

    private static void onTick(ServerTickEvent.Post e) { TrafficManager.tick(e.getServer()); }
}
