/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mixin;

import net.indcomplex.client.naval.inside.InsideSight;
import net.minecraft.client.Camera;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
abstract class InsideCameraMixin {
    @Inject(method = "getFluidInCamera", at = @At("HEAD"), cancellable = true)
    private void indcomplex$dryCamera(CallbackInfoReturnable<FogType> cir) {
        if (InsideSight.cameraInside(((Camera) (Object) this).getPosition())) {
            cir.setReturnValue(FogType.NONE);
        }
    }

    @Inject(method = "getBlockAtCamera", at = @At("HEAD"), cancellable = true)
    private void indcomplex$dryCameraBlock(CallbackInfoReturnable<BlockState> cir) {
        if (InsideSight.cameraInside(((Camera) (Object) this).getPosition())) {
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
        }
    }
}
