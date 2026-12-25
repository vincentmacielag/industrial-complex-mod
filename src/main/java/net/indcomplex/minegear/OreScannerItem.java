/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** Right-click: lists the ore around you (name, count, nearest distance and direction). Costs a little charge from a Power Cell in your inventory. */
public class OreScannerItem extends Item {
    public static final int R = 14, COST = 150;
    public OreScannerItem(Properties p) { super(p.stacksTo(1)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack st = p.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(st);
        if (!PowerUse.drain(p, COST)) { p.displayClientMessage(Component.literal("Scanner needs a charged Power Cell in your inventory"), true); return InteractionResultHolder.fail(st); }
        Map<String, int[]> count = new LinkedHashMap<>();
        Map<String, BlockPos> near = new HashMap<>();
        Map<String, Double> nearD = new HashMap<>();
        BlockPos c = p.blockPosition();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -R; dx <= R; dx++) for (int dy = -R; dy <= R; dy++) for (int dz = -R; dz <= R; dz++) {
            m.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
            BlockState s = level.getBlockState(m);
            if (s.isAir() || !MineBlast.isOre(s) || s.getBlock().getDescriptionId().contains("raw_")) continue;
            String name = s.getBlock().getName().getString();
            count.computeIfAbsent(name, k -> new int[1])[0]++;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < nearD.getOrDefault(name, 1e9)) { nearD.put(name, d); near.put(name, m.immutable()); }
        }
        level.playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.5f, 2.0f);
        if (count.isEmpty()) {
            p.sendSystemMessage(Component.literal("Ore scan (" + R + " blocks): nothing here.").withStyle(ChatFormatting.GRAY));
        } else {
            p.sendSystemMessage(Component.literal("Ore scan (" + R + " blocks):").withStyle(ChatFormatting.GOLD));
            count.entrySet().stream().sorted((a, b) -> Double.compare(nearD.get(a.getKey()), nearD.get(b.getKey()))).limit(8).forEach(e -> {
                BlockPos n = near.get(e.getKey());
                int dx = n.getX() - c.getX(), dy = n.getY() - c.getY(), dz = n.getZ() - c.getZ();
                String dir = (dz < -1 ? "N" : dz > 1 ? "S" : "") + (dx > 1 ? "E" : dx < -1 ? "W" : "");
                p.sendSystemMessage(Component.literal(" " + e.getValue()[0] + "x " + e.getKey() + ": nearest " + Math.round(nearD.get(e.getKey())) + " blocks "
                        + (dir.isEmpty() ? "" : dir + " ") + (dy > 1 ? Math.abs(dy) + " up" : dy < -1 ? Math.abs(dy) + " down" : "level")).withStyle(ChatFormatting.YELLOW));
            });
        }
        p.getCooldowns().addCooldown(this, 40);
        return InteractionResultHolder.success(st);
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Right-click: scan " + R + " blocks around you for ore.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Uses " + COST + " charge from a Power Cell in your inventory.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
