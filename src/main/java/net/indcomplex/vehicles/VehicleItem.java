/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Supplier;

/** Places a vehicle on the ground where you look. A wrecked vehicle comes back as an item with its reduced hull health. */
public class VehicleItem extends Item {
    private final Supplier<? extends EntityType<? extends VehicleBase>> type;
    public VehicleItem(Supplier<? extends EntityType<? extends VehicleBase>> type, Properties p) { super(p.stacksTo(1)); this.type = type; }

    public static float storedHealth(ItemStack st) {
        var cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return -1;
        var t = cd.copyTag();
        return t.contains("Health") ? t.getFloat("Health") : -1;
    }

    @Override public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        float h = storedHealth(st);
        if (h >= 0) tip.add(Component.literal("Hull " + (int) h).withStyle(h < 40 ? ChatFormatting.RED : ChatFormatting.GRAY));
        tip.add(Component.translatableWithFallback("tip.indcomplex.vehicle_repair", "Repair with steel plates").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
        if (hit.getType() == HitResult.Type.MISS) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            VehicleBase v = type.get().create(level);
            if (v == null) return InteractionResultHolder.fail(stack);
            Vec3 p = hit.getLocation();
            v.moveTo(p.x, p.y + 0.05, p.z, player.getYRot(), 0);
            for (int i = 0; i < 4 && !level.noCollision(v, v.getBoundingBox().deflate(0.05)); i++) v.moveTo(p.x, v.getY() + 0.5, p.z, player.getYRot(), 0);
            if (!level.noCollision(v, v.getBoundingBox().deflate(0.05))) return InteractionResultHolder.fail(stack);
            float h = storedHealth(stack);
            if (h >= 0) v.setHealth(h);
            v.onPlaced(player);
            var data = stack.get(DataComponents.CUSTOM_DATA);
            if (data != null && data.copyTag().getBoolean("Army")) v.addTag(VehicleBase.ARMY_TAG);
            v.defenseOrigin = net.indcomplex.defense.industry.DefenseOrigin.originOf(stack);
            level.addFreshEntity(v);
            level.gameEvent(player, GameEvent.ENTITY_PLACE, p);
            if (!player.getAbilities().instabuild) stack.shrink(1);
        }
        player.awardStat(net.minecraft.stats.Stats.ITEM_USED.get(this));
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
