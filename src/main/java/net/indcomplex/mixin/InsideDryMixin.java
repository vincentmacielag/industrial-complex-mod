/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mixin;

import net.indcomplex.naval.inside.InsideAir;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

@Mixin(Entity.class)
abstract class InsideDryMixin {
    @Shadow protected boolean wasTouchingWater;
    @Shadow protected boolean wasEyeInWater;
    @Shadow @Final private Set<TagKey<Fluid>> fluidOnEyes;

    @Inject(method = "updateInWaterStateAndDoWaterCurrentPushing", at = @At("HEAD"), cancellable = true)
    private void indcomplex$dry(CallbackInfo ci) {
        if (!InsideAir.in((Entity) (Object) this)) return;
        wasTouchingWater = false;
        ci.cancel();
    }
    @Inject(method = "updateFluidOnEyes", at = @At("RETURN"))
    private void indcomplex$dryEyes(CallbackInfo ci) {
        if (!InsideAir.in((Entity) (Object) this)) return;
        wasEyeInWater = false;
        fluidOnEyes.clear();
    }
    @Inject(method = "isEyeInFluid", at = @At("HEAD"), cancellable = true)
    private void indcomplex$notEyeInFluid(TagKey<Fluid> tag, CallbackInfoReturnable<Boolean> cir) {
        if (InsideAir.in((Entity) (Object) this)) cir.setReturnValue(false);
    }
}
