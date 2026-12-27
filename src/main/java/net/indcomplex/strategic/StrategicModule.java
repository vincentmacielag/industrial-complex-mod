/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import net.indcomplex.core.Reg;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Entry point for the SLBM / MIRV Ballistic Missile & Strategic Nuclear Strike module
 * (including automatic 1-real-time-hour nuclear blast zone reconstruction).
 * Wire with a single call: {@code StrategicModule.init(modBus);}
 */
public final class StrategicModule {
    private StrategicModule() {}

    public static final DeferredHolder<EntityType<?>, EntityType<SlbmEntity>> SLBM =
            Reg.ENTITIES.register("slbm_missile", () -> EntityType.Builder.<SlbmEntity>of(SlbmEntity::new, MobCategory.MISC)
                    .sized(1.4f, 3.2f)
                    .clientTrackingRange(64)
                    .updateInterval(1)
                    .fireImmune()
                    .build("slbm_missile"));

    public static final DeferredHolder<EntityType<?>, EntityType<MirvEntity>> MIRV =
            Reg.ENTITIES.register("mirv_warhead", () -> EntityType.Builder.<MirvEntity>of(MirvEntity::new, MobCategory.MISC)
                    .sized(0.9f, 1.6f)
                    .clientTrackingRange(64)
                    .updateInterval(1)
                    .fireImmune()
                    .build("mirv_warhead"));

    private static boolean initialized;

    public static void init(IEventBus modBus) {
        if (initialized) return;
        initialized = true;

        StrategicItems.init();
        StrategicSubCheck.init();
        modBus.addListener(SlbmNet::register);

        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            NukeRebuildData.tick(e.getServer());
            StrategicDiplomacy.tick(e.getServer());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> NukeRebuildData.clearRuntime());
        NeoForge.EVENT_BUS.addListener(StrategicCommands::register);
    }
}
