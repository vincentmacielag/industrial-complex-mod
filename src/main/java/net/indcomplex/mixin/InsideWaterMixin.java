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
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Inside a sealed ship/submarine hull below the waterline, skip the world's translucent terrain pass so exterior ocean water never floods through the interior. */
@Mixin(LevelRenderer.class)
abstract class InsideWaterMixin {
    @WrapWithCondition(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"
            )
    )
    private boolean indcomplex$skipTranslucentInSealedHull(
            LevelRenderer instance,
            RenderType type,
            double x,
            double y,
            double z,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix
    ) {
        return type != RenderType.translucent() || !InsideSight.cameraInSealedHull();
    }
}
