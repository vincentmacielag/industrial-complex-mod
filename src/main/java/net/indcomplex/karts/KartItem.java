/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.VehicleItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;

import java.util.List;
import java.util.function.Supplier;

public class KartItem extends VehicleItem {
    private final boolean electric;

    public KartItem(Supplier<? extends EntityType<? extends VehicleBase>> type, boolean electric, Properties p) {
        super(type, p);
        this.electric = electric;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide && !Karts.on()) {
            player.displayClientMessage(Component.literal(Karts.OFF), true);
            return InteractionResultHolder.fail(player.getItemInHand(hand));
        }
        return super.use(level, player, hand);
    }

    @Override public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        super.appendHoverText(st, ctx, tip, flag);
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd != null && cd.copyTag().contains("Fuel")) {
            int f = Math.round(cd.copyTag().getFloat("Fuel"));
            tip.add(Component.literal(electric ? "Charge " + f + "%" : "Fuel " + f + " of 8 L").withStyle(ChatFormatting.GOLD));
        }
        tip.add(Component.literal(electric ? "Charges next to a Charging Station" : "Fill at a fuel pump or with a jerrycan")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
