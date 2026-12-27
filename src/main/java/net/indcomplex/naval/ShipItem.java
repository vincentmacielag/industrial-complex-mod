/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Supplier;

/** Places a ship on the water (or ground) where you look, like a boat item. */
public class ShipItem extends Item {
    private final Supplier<? extends EntityType<? extends ShipBase>> type;
    public ShipItem(Supplier<? extends EntityType<? extends ShipBase>> type, Properties p) { super(p.stacksTo(1)); this.type = type; }

    @Override public void appendHoverText(ItemStack st, TooltipContext ctx, java.util.List<net.minecraft.network.chat.Component> tip, net.minecraft.world.item.TooltipFlag flag) {
        tip.add(net.minecraft.network.chat.Component.literal("Made on: " + net.indcomplex.machine.MakesIndex.whereMade(this, 2)).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.ANY);
        if (hit.getType() == HitResult.Type.MISS) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            ShipBase ship = type.get().create(level);
            if (ship == null) return InteractionResultHolder.fail(stack);
            Vec3 p = hit.getLocation();
            boolean water = level.getFluidState(hit.getBlockPos()).is(net.minecraft.tags.FluidTags.WATER);
            ship.moveTo(p.x, water ? p.y - 0.3 : p.y + 0.1, p.z, player.getYRot(), 0);
            if (!level.noCollision(ship, ship.getBoundingBox().deflate(0.05))) {
                // lift out of a shore block if needed
                ship.moveTo(p.x, p.y + 1.0, p.z, player.getYRot(), 0);
                if (!level.noCollision(ship, ship.getBoundingBox().deflate(0.05))) return InteractionResultHolder.fail(stack);
            }
            ship.setOwner(player.getUUID(), "");
            level.addFreshEntity(ship);
            level.gameEvent(player, GameEvent.ENTITY_PLACE, p);
            if (!player.getAbilities().instabuild) stack.shrink(1);
        }
        player.awardStat(net.minecraft.stats.Stats.ITEM_USED.get(this));
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
