/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Task clipboard: right-click a hired worker to select it (click it with the clipboard to pause); click blocks to set where it works. */
public class TaskClipboardItem extends Item {
    static final Map<UUID, UUID> SELECTED = new ConcurrentHashMap<>();
    public TaskClipboardItem(Properties p) { super(p.stacksTo(1)); }

    static BlockPos controllerAt(ServerLevel sl, BlockPos pos) {
        BlockEntity be = sl.getBlockEntity(pos);
        if (be instanceof net.indcomplex.machine.ProductionMachineBlockEntity) return pos;
        if (be instanceof net.indcomplex.machine.MachinePartBlockEntity part && part.controller() != null) return part.controller();
        return null;
    }

    @Override public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getLevel() instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        if (!(ctx.getPlayer() instanceof ServerPlayer sp)) return InteractionResult.PASS;
        UUID id = SELECTED.get(sp.getUUID());
        IndustrialNpc npc = id == null ? null : sl.getEntity(id) instanceof IndustrialNpc n ? n : null;
        if (npc == null || !sp.getUUID().equals(npc.owner())) {
            sp.displayClientMessage(Component.literal("Right-click one of your hired workers first.").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        sp.displayClientMessage(Component.literal(npc.assign(ctx.getClickedPos(), sl)), false);
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Right-click a worker to select it, then sneak + right-click chests/machines.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Pickup first, delivery second. Click a working worker with this to pause.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
