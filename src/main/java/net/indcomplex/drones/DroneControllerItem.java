/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.drones;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/** Handheld controller. Use it on one of your drones to link it; right-click in the air to take the controls of the linked drone from anywhere in range. */
public class DroneControllerItem extends Item {
    public DroneControllerItem(Properties p) { super(p.stacksTo(1)); }

    /** called from DroneEntity.interact when the player holds a controller */
    public static boolean linkAndFly(ServerPlayer sp, ItemStack stack, DroneEntity d) {
        stack.set(Drones.LINK.get(), d.getUUID().toString());
        sp.displayClientMessage(Component.literal("Controller linked to your " + d.droneType().title().toLowerCase()), true);
        return true;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack st = p.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.sidedSuccess(st, true);
        String l = st.get(Drones.LINK.get());
        UUID id = l == null ? null : Drones.parse(l);
        ServerPlayer sp = (ServerPlayer) p;
        if (id == null) { sp.displayClientMessage(Component.literal("Not linked: right-click one of your drones with the controller"), true); return InteractionResultHolder.consume(st); }
        Entity e = ((ServerLevel) level).getEntity(id);
        if (!(e instanceof DroneEntity d) || !d.isAlive()) { sp.displayClientMessage(Component.literal("Linked drone is not in range (or is gone)"), true); return InteractionResultHolder.consume(st); }
        DroneControl.tryEnter(sp, d);
        return InteractionResultHolder.consume(st);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Right-click one of your deployed drones to link it.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Right-click in the air to take the controls of the linked drone (if it is in range).").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal(stack.get(Drones.LINK.get()) != null ? "Linked" : "Not linked").withStyle(ChatFormatting.DARK_GRAY));
    }
}
