/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.VehicleItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Supplier;

public class RideItem extends VehicleItem {
    private final int tank;
    /** set down on water instead of on the ground */
    private final boolean water;

    public RideItem(Supplier<? extends EntityType<? extends VehicleBase>> type, int tank, Properties p) { this(type, tank, false, p); }

    public RideItem(Supplier<? extends EntityType<? extends VehicleBase>> type, int tank, boolean water, Properties p) {
        super(type, p);
        this.tank = tank;
        this.water = water;
        this.kind = type;
    }
    private final Supplier<? extends EntityType<? extends VehicleBase>> kind;

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide && !Rides.on()) {
            player.displayClientMessage(Component.literal(Rides.OFF), true);
            return InteractionResultHolder.fail(player.getItemInHand(hand));
        }
        if (!water) return super.use(level, player, hand);
        ItemStack stack = player.getItemInHand(hand);
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() == HitResult.Type.MISS) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            VehicleBase v = kind.get().create(level);
            if (v == null) return InteractionResultHolder.fail(stack);
            Vec3 p = hit.getLocation();
            v.moveTo(p.x, p.y + 0.05, p.z, player.getYRot(), 0);
            if (!level.noCollision(v, v.getBoundingBox().deflate(0.05))) return InteractionResultHolder.fail(stack);
            float h = storedHealth(stack);
            if (h >= 0) v.setHealth(h);
            v.onPlaced(player);
            level.addFreshEntity(v);
            if (!player.getAbilities().instabuild) stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        super.appendHoverText(st, ctx, tip, flag);
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd != null && cd.copyTag().contains("Fuel"))
            tip.add(Component.literal("Fuel " + Math.round(cd.copyTag().getFloat("Fuel")) + " of " + tank + " L").withStyle(ChatFormatting.GOLD));
        if (cd != null && cd.copyTag().contains("Paint"))
            tip.add(Component.literal("Painted " + net.minecraft.world.item.DyeColor.byId(cd.copyTag().getInt("Paint")).getName().replace('_', ' ')).withStyle(ChatFormatting.GRAY));
        if (cd != null && cd.copyTag().getFloat("Tyres") > 0)
            tip.add(Component.literal("Tyres " + Math.round((1 - cd.copyTag().getFloat("Tyres")) * 100) + "%").withStyle(ChatFormatting.GRAY));
        String how = switch (BuiltInRegistries.ITEM.getKey(this).getPath()) {
            case "motorcycle", "dirt_bike" -> "Boost: wheelie. Right-click it with a dye to paint it";
            case "race_car" -> "Pit: 4 Kart Tires on it. Sneak + gold ingot: hire price";
            case "jet_ski" -> "Beached? Right-click it to push it back in";
            default -> null;
        };
        if (how != null) tip.add(Component.literal(how).withStyle(ChatFormatting.DARK_GRAY));
        tip.add(Component.literal("Fill at a fuel pump or with a jerrycan").withStyle(ChatFormatting.DARK_GRAY));
    }
}
