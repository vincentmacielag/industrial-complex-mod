/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import net.indcomplex.core.Reg;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class LawEntities {
    private LawEntities() {}
    public static final DeferredHolder<EntityType<?>, EntityType<PoliceOfficer>> OFFICER = Reg.ENTITIES.register("police_officer",
            () -> EntityType.Builder.of(PoliceOfficer::new, MobCategory.MISC).sized(0.6f, 1.95f).eyeHeight(1.74f).clientTrackingRange(10).build("police_officer"));
    /** Cruiser / SWAT van: real size (sedan 4.9 x 1.9 x 1.5 m). The hit box is square, so 2.1 x 1.6. */
    public static final DeferredHolder<EntityType<?>, EntityType<PoliceCar>> CAR = Reg.ENTITIES.register("police_car",
            () -> EntityType.Builder.<PoliceCar>of(PoliceCar::new, MobCategory.MISC).sized(2.1f, 1.7f).clientTrackingRange(16).updateInterval(2).fireImmune().build("police_car"));
    /** Light police helicopter (cabin hit box; the tail boom is two PartEntity segments). */
    public static final DeferredHolder<EntityType<?>, EntityType<PoliceHeli>> HELI = Reg.ENTITIES.register("police_helicopter",
            () -> EntityType.Builder.<PoliceHeli>of(PoliceHeli::new, MobCategory.MISC).sized(3.0f, 3.0f).clientTrackingRange(32).updateInterval(2).fireImmune().build("police_helicopter"));
}
