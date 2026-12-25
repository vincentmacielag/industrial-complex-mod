/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.drones;

import net.indcomplex.core.Hooks;
import net.indcomplex.machine.PartItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** A finished printed drone. It still sells to buyers and contracts, and also deploys: right-click a block (the UAV is hand launched). */
public class DroneItem extends PartItem {
    /** full recharge while carried: 5 minutes */
    public static final int RECHARGE_TICKS = 5 * 60 * 20;
    public final DroneType type;

    public DroneItem(DroneType type, Properties p) { super(null, p.stacksTo(16)); this.type = type; }

    public static float battery(ItemStack s) { Float f = s.get(Drones.BATTERY.get()); return f == null ? 1f : Mth.clamp(f, 0f, 1f); }
    public static void setBattery(ItemStack s, float b) {
        b = Mth.clamp(b, 0f, 1f);
        if (b >= 0.999f) s.remove(Drones.BATTERY.get()); else s.set(Drones.BATTERY.get(), b);
    }

    @Override
    public InteractionResult useOn(UseOnContext c) {
        Player p = c.getPlayer();
        if (p == null) return InteractionResult.PASS;
        if (type.fixedWing) return launchUav(c.getLevel(), p, c.getHand());
        if (c.getLevel().isClientSide) return InteractionResult.SUCCESS;
        ServerLevel sl = (ServerLevel) c.getLevel();
        ItemStack st = c.getItemInHand();
        if (!Hooks.canBuild.can(p, c.getClickedPos())) { p.displayClientMessage(Component.literal("You can't deploy a drone here"), true); return InteractionResult.FAIL; }
        Vec3 at = Vec3.atBottomCenterOf(c.getClickedPos().relative(c.getClickedFace()));
        if (c.getClickedFace() == net.minecraft.core.Direction.DOWN) at = at.add(0, -type.height, 0);
        DroneEntity d = new DroneEntity(Drones.DRONE.get(), sl);
        d.setup(type, p, battery(st));
        d.moveTo(at.x, at.y + 0.02, at.z, p.getYRot(), 0);
        d.setLanded(true);
        if (!sl.noCollision(d, d.getBoundingBox())) { p.displayClientMessage(Component.literal("No room to deploy"), true); return InteractionResult.FAIL; }
        sl.addFreshEntity(d);
        Drones.log("DEPLOY " + type + " at " + d.blockPosition().toShortString() + " bat=" + Math.round(battery(st) * 100) + "%");
        if (!p.getAbilities().instabuild) st.shrink(1);
        p.displayClientMessage(Component.literal("Drone deployed: right-click it to fly. Sneak + right-click (empty hand) to pick up."), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack st = p.getItemInHand(hand);
        if (type.fixedWing) {
            InteractionResult r = launchUav(level, p, hand);
            return r == InteractionResult.SUCCESS || r == InteractionResult.CONSUME ? InteractionResultHolder.sidedSuccess(st, level.isClientSide) : InteractionResultHolder.pass(st);
        }
        return InteractionResultHolder.pass(st);
    }

    private InteractionResult launchUav(Level level, Player p, InteractionHand hand) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        ItemStack st = p.getItemInHand(hand);
        if (battery(st) < 0.08f) { p.displayClientMessage(Component.literal("Battery too low to launch: keep it in your inventory to recharge"), true); return InteractionResult.FAIL; }
        ServerLevel sl = (ServerLevel) level;
        Vec3 look = p.getLookAngle();
        Vec3 at = p.getEyePosition().add(look.scale(1.4)).add(0, -0.3, 0);
        DroneEntity d = new DroneEntity(Drones.DRONE.get(), sl);
        d.setup(type, p, battery(st));
        d.moveTo(at.x, at.y, at.z, p.getYRot(), Mth.clamp(p.getXRot(), -10f, 10f));
        if (!sl.noCollision(d, d.getBoundingBox())) { p.displayClientMessage(Component.literal("No room to launch"), true); return InteractionResult.FAIL; }
        d.launch();
        sl.addFreshEntity(d);
        if (!p.getAbilities().instabuild) st.shrink(1);
        if (p instanceof net.minecraft.server.level.ServerPlayer sp) DroneControl.enter(sp, d);
        return InteractionResult.CONSUME;
    }

    /** server: recharge once a second while the drone sits in a player's inventory */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || !(entity instanceof Player) || entity.tickCount % 20 != 0) return;
        float b = battery(stack);
        if (b < 1f) setBattery(stack, b + 20f / RECHARGE_TICKS);
    }

    @Override public boolean isBarVisible(ItemStack s) { return battery(s) < 0.999f; }
    @Override public int getBarWidth(ItemStack s) { return Math.round(13f * battery(s)); }
    @Override public int getBarColor(ItemStack s) { float b = battery(s); return b < 0.2f ? 0xFF4433 : b < 0.5f ? 0xFFCC33 : 0x55FF77; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        super.appendHoverText(stack, ctx, tip, flag);
        float b = battery(stack);
        int pct = Math.round(b * 100);
        tip.add(Component.literal("Battery: " + pct + "%").withStyle(b < 0.2f ? ChatFormatting.RED : b < 0.5f ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
        if (b < 0.999f) tip.add(Component.literal("Recharging in your inventory: full in " + Math.max(1, Math.round((1f - b) * RECHARGE_TICKS / 1200f)) + " min").withStyle(ChatFormatting.DARK_GRAY));
        else tip.add(Component.literal("Fully charged (a full charge takes 5 min in your inventory)").withStyle(ChatFormatting.DARK_GRAY));
        String line = switch (type) {
            case QUAD -> "Hovering camera drone. ~6 min flight, range 160 m. Left-click marks what you look at, scroll zooms.";
            case FPV -> "Fast one-shot kamikaze. ~2.5 min flight, range 120 m. Left-click or a hard hit detonates (no block damage).";
            case UAV -> "Fixed-wing recon plane, hand launched. 15-35 m/s, ~10 min flight, range 300 m. A/D bank, mouse pitches, W/S throttle.";
        };
        tip.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal(type.fixedWing ? "Right-click to throw it and take the controls." : "Right-click a block to deploy; right-click the drone to fly. Sneak + right-click picks it up.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
