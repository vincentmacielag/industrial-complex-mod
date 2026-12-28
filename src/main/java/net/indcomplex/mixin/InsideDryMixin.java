/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mixin;

import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import net.indcomplex.naval.inside.InsideAir;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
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
    @Shadow protected Object2DoubleMap<TagKey<Fluid>> fluidHeight;
    @Shadow protected Object2DoubleMap<FluidType> forgeFluidTypeHeight;
    @Shadow private FluidType forgeFluidTypeOnEyes;
    @Shadow public abstract void setSwimming(boolean swimming);

    @Inject(method = "updateInWaterStateAndDoFluidPushing", at = @At("HEAD"), cancellable = true)
    private void indcomplex$dry(CallbackInfoReturnable<Boolean> cir) {
        if (!InsideAir.in((Entity) (Object) this)) return;
        wasTouchingWater = false;
        fluidHeight.clear();
        forgeFluidTypeHeight.clear();
        cir.setReturnValue(false);
    }

    @Inject(method = "updateFluidOnEyes", at = @At("HEAD"), cancellable = true)
    private void indcomplex$dryEyes(CallbackInfo ci) {
        if (!InsideAir.in((Entity) (Object) this)) return;
        wasEyeInWater = false;
        fluidOnEyes.clear();
        forgeFluidTypeOnEyes = NeoForgeMod.EMPTY_TYPE.value();
        ci.cancel();
    }

    @Inject(method = "isEyeInFluid", at = @At("HEAD"), cancellable = true)
    private void indcomplex$notEyeInFluid(TagKey<Fluid> tag, CallbackInfoReturnable<Boolean> cir) {
        if (InsideAir.in((Entity) (Object) this)) cir.setReturnValue(false);
    }

    @Inject(method = "getEyeInFluidType", at = @At("HEAD"), cancellable = true)
    private void indcomplex$notEyeInFluidType(CallbackInfoReturnable<FluidType> cir) {
        if (InsideAir.in((Entity) (Object) this)) cir.setReturnValue(NeoForgeMod.EMPTY_TYPE.value());
    }

    @Inject(method = "updateSwimming", at = @At("HEAD"), cancellable = true)
    private void indcomplex$noSwimInside(CallbackInfo ci) {
        if (!InsideAir.in((Entity) (Object) this)) return;
        setSwimming(false);
        ci.cancel();
    }
}
