/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.indcomplex.core.Reg;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class SecEntities {
    private SecEntities() {}
    public static final DeferredHolder<EntityType<?>, EntityType<SecurityGuard>> GUARD = Reg.ENTITIES.register("security_guard",
            () -> EntityType.Builder.of(SecurityGuard::new, MobCategory.MISC).sized(0.6f, 1.95f).eyeHeight(1.74f)
                    .clientTrackingRange(10).build("security_guard"));
}
