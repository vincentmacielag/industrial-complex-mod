/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.machine.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/** Use on a production machine to hire a machinist who tends it. */
public class MachinistContractItem extends Item {
    public MachinistContractItem(Properties p) { super(p.stacksTo(16)); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getLevel() instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        Player player = ctx.getPlayer();
        BlockEntity be = sl.getBlockEntity(ctx.getClickedPos());
        BlockPos controller = null;
        if (be instanceof ProductionMachineBlockEntity) controller = be.getBlockPos();
        else if (be instanceof MachinePartBlockEntity part && part.controller() != null) controller = part.controller();
        if (controller == null || !(sl.getBlockEntity(controller) instanceof ProductionMachineBlockEntity m)) {
            if (player != null) player.displayClientMessage(Component.literal("Use the contract on a production machine.").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        for (IndustrialNpc n : sl.getEntitiesOfClass(IndustrialNpc.class, new net.minecraft.world.phys.AABB(controller).inflate(24)))
            if (controller.equals(n.machinePos())) {
                if (player != null) player.displayClientMessage(Component.literal("This machine already has a machinist.").withStyle(ChatFormatting.RED), true);
                return InteractionResult.FAIL;
            }
        IndustrialNpc npc = World.NPC.get().create(sl);
        if (npc == null) return InteractionResult.FAIL;
        BlockPos spot = Multiblock.cell(controller, m.facing(), m.machineType().w / 2, 0, -1);
        npc.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, m.facing().toYRot(), 0);
        npc.setup("machinist_union", "machinist", "machinist", null, controller);
        npc.hire(controller, player == null ? null : player.getUUID(), net.indcomplex.core.Days.of(sl));
        sl.addFreshEntity(npc);
        if (player != null) {
            player.displayClientMessage(Component.literal(npc.npcName() + " hired for $" + WorldConfig.MACHINIST_WAGE.get() + " per day. Put stock and a chest next to the machine."), false);
            if (!player.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        }
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Use on a production machine to hire a machinist.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Feeds stock from chests beside the machine and stores parts. $" + WorldConfig.MACHINIST_WAGE.get() + "/day.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
