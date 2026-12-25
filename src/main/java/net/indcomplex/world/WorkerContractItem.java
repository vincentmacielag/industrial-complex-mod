/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.core.Hooks;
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

import java.util.List;

/** Contract for a loader, hauler, salesperson or guard. Use on a chest (or the ground for a guard) to hire. */
public class WorkerContractItem extends Item {
    final String role;
    public WorkerContractItem(Properties p, String role) { super(p.stacksTo(16)); this.role = role; }

    @Override public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getLevel() instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        Player player = ctx.getPlayer();
        BlockPos clicked = ctx.getClickedPos();
        BlockPos spawn = clicked.relative(ctx.getClickedFace());
        java.util.UUID owner = player == null ? null : player.getUUID();
        long day = net.indcomplex.core.Days.of(sl);
        if (role.equals("guard")) {
            var g = Hooks.spawnGuard.spawn(sl, spawn, owner, "property");
            if (g == null) {
                IndustrialNpc n = World.NPC.get().create(sl);
                if (n == null) return InteractionResult.FAIL;
                n.moveTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0, 0);
                n.setup("ironclad_security", "guard", "soldier", null, spawn);
                n.hireWorker(owner, day, spawn);
                sl.addFreshEntity(n);
            }
            if (player != null) player.displayClientMessage(Component.literal("Guard hired. They stay near here and hold their fire until provoked."), false);
        } else {
            IndustrialNpc n = World.NPC.get().create(sl);
            if (n == null) return InteractionResult.FAIL;
            n.moveTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0, 0);
            n.setup("machinist_union", role, role.equals("salesperson") ? "salesperson" : "machinist", null, spawn);
            n.hireWorker(owner, day, spawn);
            sl.addFreshEntity(n);
            if (player != null) player.displayClientMessage(Component.literal(n.npcName() + " hired as " + role + " ($" + n.wage() + "/day). "
                    + n.npcName() + " is waiting: " + n.routeSteps()).withStyle(ChatFormatting.GOLD), false);
        }
        if (player != null && !player.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal(switch (role) {
            case "loader" -> "Use anywhere to hire: moves stock between chests and machines once you set the route with a Task Clipboard.";
            case "hauler" -> "Use anywhere to hire: carries stacks any distance once you set the route with a Task Clipboard.";
            case "salesperson" -> "Use anywhere to hire: once you pick its chest with a Task Clipboard, sells what is in it at market price minus a " + WorldConfig.SALES_CUT.get() + "% cut.";
            default -> "Use on the ground: a guard defends the area.";
        }).withStyle(ChatFormatting.GRAY));
    }
}
