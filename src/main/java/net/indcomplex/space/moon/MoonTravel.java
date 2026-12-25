/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.moon;

import net.indcomplex.core.Reg;
import net.indcomplex.space.crew.Trip;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

public final class MoonTravel {
    private MoonTravel() {}

    public enum Where { EARTH, ORBIT, MOON }

    public static final ResourceKey<Level> MOON = ResourceKey.create(Registries.DIMENSION, Reg.id("moon"));
    public static final ResourceKey<Level> ORBIT = ResourceKey.create(Registries.DIMENSION, Reg.id("orbit"));
    /** Top solid block of the landing plain is GROUND; feet are at GROUND + 1. */
    public static final int GROUND = 64, FLAT = 48;
    public static final BlockPos SITE = new BlockPos(100_000, GROUND + 1, 100_000);
    public static final BlockPos LANDER = SITE.offset(4, 0, 0);

    public static Where where(Entity e) {
        return e.level().dimension() == MOON ? Where.MOON : e.level().dimension() == ORBIT ? Where.ORBIT : Where.EARTH;
    }

    public static boolean arrive(ServerPlayer p) { return Trip.toMoon(p); }

    public static void leave(ServerPlayer p) { Trip.home(p, ""); }
}
