/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import net.indcomplex.core.Reg;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class CrimeEntities {
    private CrimeEntities() {}
    public static final DeferredHolder<EntityType<?>, EntityType<Insurgent>> INSURGENT = Reg.ENTITIES.register("insurgent",
            () -> EntityType.Builder.<Insurgent>of(Insurgent::new, MobCategory.MISC).sized(0.6f, 1.95f).eyeHeight(1.74f).clientTrackingRange(10).build("insurgent"));
}
