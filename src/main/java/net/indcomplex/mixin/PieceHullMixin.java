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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.ArrayList;
import java.util.List;

/** Launch mounts, tanks and towers are drawn far bigger than their block: a player's own steps stop at the drawn parts. Other creatures as before. */
@Mixin(Entity.class)
public abstract class PieceHullMixin {
    @ModifyVariable(method = "collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;", at = @At("STORE"), ordinal = 0)
    private List<VoxelShape> indcomplex$drawnParts(List<VoxelShape> found, Vec3 step) {
        Entity me = (Entity) (Object) this;
        if (!(me instanceof Player) || !me.level().isClientSide) return found;
        List<AABB> parts = PieceHull.near.apply(me.getBoundingBox().expandTowards(step).inflate(1.0));
        if (parts.isEmpty()) return found;
        List<VoxelShape> all = new ArrayList<>(found);
        for (AABB b : parts) all.add(Shapes.create(b));
        return all;
    }
}
