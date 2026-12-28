/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.indcomplex.client.naval.inside.InsideSight;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Suppresses underwater ambient particles (ParticleTypes.UNDERWATER) and WATER_AMBIENT sounds while the camera is inside a sealed ship/submarine hull. */
@Mixin(ClientLevel.class)
abstract class InsideFluidTickMixin {
    @WrapWithCondition(
            method = "doAnimateTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/material/FluidState;animateTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"
            )
    )
    private boolean indcomplex$noUnderwaterAmbientInSealedHull(
            FluidState state,
            Level level,
            BlockPos pos,
            RandomSource random
    ) {
        return !state.is(FluidTags.WATER) || !InsideSight.cameraInSealedHull();
    }
}
