/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.drones;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Reg;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.UUID;

/** Flyable 3D-printed drones: quadcopter, FPV strike drone, fixed-wing recon UAV. Remote controlled through a camera view. */
public final class Drones {
    private Drones() {}

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> BATTERY =
            Reg.COMPONENTS.registerComponentType("drone_battery", b -> b.persistent(Codec.FLOAT).networkSynchronized(ByteBufCodecs.FLOAT));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> LINK =
            Reg.COMPONENTS.registerComponentType("drone_link", b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));

    public static final DeferredHolder<EntityType<?>, EntityType<DroneEntity>> DRONE = Reg.ENTITIES.register("drone",
            () -> EntityType.Builder.<DroneEntity>of(DroneEntity::new, MobCategory.MISC).sized(0.6f, 0.28f).fireImmune()
                    .clientTrackingRange(20).updateInterval(1).build("drone"));

    public static final DeferredHolder<SoundEvent, SoundEvent> BUZZ = Reg.sound("drone_buzz"), PROP = Reg.sound("drone_prop");

    public static final DeferredItem<DroneControllerItem> CONTROLLER = Reg.item("drone_controller", DroneControllerItem::new, Reg.Tab.DEFENSE);

    public static void init(IEventBus modBus) {
        modBus.addListener(DroneNet::register);
        NeoForge.EVENT_BUS.register(DroneControl.class);
    }

    public static void log(String s) { if (System.getProperty("indcomplex.autotest") != null) net.indcomplex.IndComplex.LOG.info("autotest: drones " + s); }

    public static UUID parse(String s) { try { return UUID.fromString(s); } catch (Exception e) { return null; } }
}
