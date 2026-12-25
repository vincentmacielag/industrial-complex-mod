/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cars;

import net.indcomplex.core.Reg;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.EnumMap;
import java.util.Map;

public final class Cars {
    private Cars() {}
    public static final Map<CarKind, DeferredHolder<EntityType<?>, EntityType<CivilianCar>>> TYPES = new EnumMap<>(CarKind.class);
    public static final Map<CarKind, DeferredItem<CarItem>> ITEMS = new EnumMap<>(CarKind.class);
    static {
        for (CarKind k : CarKind.values()) {
            String id = "car_" + k.id;
            TYPES.put(k, Reg.ENTITIES.register(id, () -> EntityType.Builder.<CivilianCar>of((t, l) -> CivilianCar.create(castType(t), l, k), MobCategory.MISC)
                    .sized(k.bbW, k.bbH).clientTrackingRange(16).updateInterval(2).fireImmune().build(id)));
            ITEMS.put(k, Reg.item(id, p -> new CarItem(k, p), Reg.Tab.MACHINES));
        }
    }
    @SuppressWarnings("unchecked") private static EntityType<CivilianCar> castType(EntityType<?> t) { return (EntityType<CivilianCar>) t; }

    public static void init(IEventBus modBus) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(CarCommands::register);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(CarFence::onRightClick);
        CarDealer.init();
        net.indcomplex.core.Companies.register("roadline_motors", "Roadline Motors", net.indcomplex.core.Companies.Kind.SUPPLIER, "salesperson",
                "new cars delivered to you: hatchback, sedan, pickup, van, box truck, sports car");
        net.indcomplex.core.Shops.SELLERS.put("roadline_motors", (id, day) -> {
            String p = id.startsWith("indcomplex:car_") ? id.substring(15) : "";
            for (CarKind k : CarKind.values()) if (k.price > 0 && k.id.equals(p)) return 1.0;
            return 0;
        });
    }
}
