/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mixin;

import net.indcomplex.space.site.PieceHull;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sneaking on a launch deck: the deck counts as ground, so the player can walk there and does not step off its edge. */
@Mixin(Player.class)
public abstract class PieceHullEdgeMixin {
    @Inject(method = "canFallAtLeast(DDF)Z", at = @At("RETURN"), cancellable = true)
    private void indcomplex$onDrawnPart(double x, double z, float distance, CallbackInfoReturnable<Boolean> r) {
        Player me = (Player) (Object) this;
        if (!r.getReturnValueZ() || !me.level().isClientSide) return;
        AABB b = me.getBoundingBox();
        if (!PieceHull.near.apply(new AABB(b.minX + x, b.minY - distance - 1.0E-5, b.minZ + z, b.maxX + x, b.minY, b.maxZ + z)).isEmpty()) r.setReturnValue(false);
    }
}
