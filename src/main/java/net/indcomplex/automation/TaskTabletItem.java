/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/**
 * Task tablet. Click a robot arm / AGV / shop robot to select it, then click containers:
 * shift+click = source / pick-up (A), click = target / drop-off (B), click a machine = machine to tend, click a dock = home dock.
 */
public class TaskTabletItem extends Info.InfoItem {
    public TaskTabletItem(Properties p) { super("task_tablet", p.stacksTo(1)); }

    static CompoundTag data(ItemStack s) { return s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag(); }
    static void put(ItemStack s, CompoundTag t) { s.set(DataComponents.CUSTOM_DATA, CustomData.of(t)); }

    public static void selectEntity(ItemStack s, AutomatonEntity e) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", "ent"); t.putUUID("ent", e.getUUID()); t.putString("name", e.label());
        put(s, t);
    }

    public static void selectArm(ItemStack s, BlockPos p) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", "arm"); t.putLong("pos", p.asLong()); t.putString("name", "Robot arm " + Links.fmt(p));
        put(s, t);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player p = ctx.getPlayer();
        if (level.isClientSide || p == null) return InteractionResult.SUCCESS;
        BlockPos pos = ctx.getClickedPos();
        CompoundTag d = data(stack);
        String kind = d.getString("kind");
        boolean sneak = p.isShiftKeyDown();

        if (level.getBlockEntity(pos) instanceof RobotArmBE) {
            if (!net.indcomplex.core.Hooks.canBuild.can(p, pos)) return deny(p);
            selectArm(stack, pos);
            say(p, Component.translatable("message.indcomplex.tablet_arm_selected"));
            return InteractionResult.CONSUME;
        }
        if (kind.equals("arm")) {
            BlockPos ap = BlockPos.of(d.getLong("pos"));
            if (!(level.getBlockEntity(ap) instanceof RobotArmBE arm)) { say(p, Component.translatable("message.indcomplex.tablet_arm_gone")); put(stack, new CompoundTag()); return InteractionResult.CONSUME; }
            if (!net.indcomplex.core.Hooks.canBuild.can(p, pos)) return deny(p);
            if (Math.sqrt(ap.distSqr(pos)) > RobotArmBE.REACH) { say(p, Component.translatable("message.indcomplex.tablet_too_far")); return InteractionResult.CONSUME; }
            if (Links.handler(level, pos) == null) { say(p, Component.translatable("message.indcomplex.robot_not_container")); return InteractionResult.CONSUME; }
            if (sneak) arm.src = pos.immutable(); else arm.tgt = pos.immutable();
            arm.sync();
            say(p, Component.translatable(sneak ? "message.indcomplex.arm_src_set" : "message.indcomplex.arm_tgt_set", Links.fmt(pos)));
            return InteractionResult.CONSUME;
        }
        if (kind.equals("ent")) {
            Entity e = ((ServerLevel) level).getEntity(d.getUUID("ent"));
            if (!(e instanceof AutomatonEntity a)) { say(p, Component.translatable("message.indcomplex.tablet_robot_gone")); put(stack, new CompoundTag()); return InteractionResult.CONSUME; }
            if (!a.mayControl(p)) return InteractionResult.CONSUME;
            if (!net.indcomplex.core.Hooks.canBuild.can(p, pos)) return deny(p);
            say(p, a.configure(p, pos, sneak));
            return InteractionResult.CONSUME;
        }
        say(p, Component.translatable("message.indcomplex.tablet_hint"));
        return InteractionResult.CONSUME;
    }

    private static InteractionResult deny(Player p) {
        say(p, Component.translatable("message.indcomplex.not_yours"));
        return InteractionResult.CONSUME;
    }

    private static void say(Player p, Component c) { p.displayClientMessage(c, true); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack stack = p.getItemInHand(hand);
        if (!level.isClientSide) {
            CompoundTag d = data(stack);
            if (p.isShiftKeyDown()) {
                put(stack, new CompoundTag());
                say(p, Component.translatable("message.indcomplex.tablet_cleared"));
            } else if (d.getString("kind").equals("ent") && p instanceof ServerPlayer sp) {
                Entity e = ((ServerLevel) level).getEntity(d.getUUID("ent"));
                if (e instanceof AutomatonEntity a && a.mayControl(p)) AutomationNet.openScreen(sp, a);
                else say(p, Component.translatable("message.indcomplex.tablet_robot_gone"));
            } else say(p, Component.translatable("message.indcomplex.tablet_hint"));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
        super.appendHoverText(s, c, t, f);
        CompoundTag d = data(s);
        if (!d.getString("kind").isEmpty()) t.add(Component.translatable("tooltip.indcomplex.task_tablet.linked", d.getString("name")).withStyle(ChatFormatting.GREEN));
    }
}
