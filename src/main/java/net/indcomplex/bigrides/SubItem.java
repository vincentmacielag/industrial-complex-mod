/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.VehicleItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Supplier;

/** The submarine sets down on water as well as on the ground. */
public class SubItem extends VehicleItem {
    private final Supplier<? extends EntityType<? extends VehicleBase>> type;

    public SubItem(Supplier<? extends EntityType<? extends VehicleBase>> type, Properties p) { super(type, p); this.type = type; }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && !Bigrides.on()) {
            player.displayClientMessage(Component.literal(Bigrides.OFF), true);
            return InteractionResultHolder.fail(stack);
        }
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() == HitResult.Type.MISS || level.getFluidState(hit.getBlockPos()).isEmpty()) return super.use(level, player, hand);
        if (!level.isClientSide) {
            VehicleBase v = type.get().create(level);
            if (v == null) return InteractionResultHolder.fail(stack);
            Vec3 p = hit.getLocation();
            v.moveTo(p.x, p.y - 1.2, p.z, player.getYRot(), 0);
            if (!level.noCollision(v, v.getBoundingBox().deflate(0.05))) v.moveTo(p.x, p.y, p.z, player.getYRot(), 0);
            if (!level.noCollision(v, v.getBoundingBox().deflate(0.05))) return InteractionResultHolder.fail(stack);
            float h = storedHealth(stack);
            if (h >= 0) v.setHealth(h);
            v.onPlaced(player);
            level.addFreshEntity(v);
            if (!player.getAbilities().instabuild) stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
