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
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No rain and no splashes around a camera that is in a room of a ship. */
@Mixin(LevelRenderer.class)
abstract class InsideRainMixin {
    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void indcomplex$noRain(LightTexture t, float pt, double x, double y, double z, CallbackInfo ci) { if (InsideSight.cameraInside()) ci.cancel(); }
    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void indcomplex$noSplash(Camera c, CallbackInfo ci) { if (InsideSight.cameraInside()) ci.cancel(); }
}
