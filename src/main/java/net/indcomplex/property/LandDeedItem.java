/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.List;

/** Right-click in the wilderness to claim the 16x16 chunk you stand in. You pay a land price that falls with distance from town. */
public class LandDeedItem extends Item {
    public static int maxDeeds() { return net.indcomplex.world.WorldConfig.MAX_DEED_CHUNKS.get(); }
    public LandDeedItem(Properties p) { super(p); }

    /** Price per chunk: dearest next to town, cheaper further out. */
    public static long landPrice(double dist) { return Math.max(300, Math.min(2400, Math.round((2400 - dist * 1.5) / 50.0) * 50)); }

    /** @return null if the chunk can be claimed, else the reason. */
    public static String check(ServerLevel ow, PropertyData d, Player p, int cx, int cz) {
        int x0 = cx * 16, z0 = cz * 16;
        BlockPos town = Hooks.townCenter.get(ow);
        double dist = Math.sqrt((x0 + 8 - town.getX()) * (double) (x0 + 8 - town.getX()) + (z0 + 8 - town.getZ()) * (double) (z0 + 8 - town.getZ()));
        if (net.indcomplex.prog3.Projects.onSite(x0, z0, x0 + 15, z0 + 15)) return "That land is a company project site.";
        if (dist < 140) return "Too close to town: the Industrial Exchange owns the land around it.";
        if (d.parkState != PropertyData.STATE_NONE && x0 + 15 >= d.ox + ParkLayout.X_MIN - 16 && x0 <= d.ox + ParkLayout.X_MAX + 16
                && z0 + 15 >= d.oz + ParkLayout.Z_MIN - 16 && z0 <= d.oz + ParkLayout.Z_MAX + 16) return "That land belongs to the Industrial Park. Buy a lot there.";
        for (Claim c : d.deeds) if (c.contains(x0, z0)) return c.owner != null && c.owner.equals(p.getUUID()) ? "You already own this chunk." : "Someone already owns this chunk (" + c.ownerLabel() + ").";
        String hard = net.indcomplex.landsale.Overlap.deed(ow, cx, cz, p.getUUID()); if (hard != null) return hard;
        int mine = 0;
        for (Claim c : d.deeds) if (p.getUUID().equals(c.owner) && !net.indcomplex.landsale.Land.isParcel(ow, c)) mine++;
        if (mine >= maxDeeds()) return "You already hold " + maxDeeds() + " land claims.";
        return null;
    }

    public static double distToTown(ServerLevel ow, int cx, int cz) {
        BlockPos town = Hooks.townCenter.get(ow);
        return Math.sqrt(Math.pow(cx * 16 + 8 - town.getX(), 2) + Math.pow(cz * 16 + 8 - town.getZ(), 2));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        ServerLevel ow = sp.server.overworld();
        if (level != ow) { sp.displayClientMessage(Component.literal("Land deeds only work in the overworld.").withStyle(ChatFormatting.RED), true); return InteractionResultHolder.fail(stack); }
        PropertyData d = PropertyData.get(ow);
        ChunkPos cp = new ChunkPos(sp.blockPosition());
        String why = check(ow, d, sp, cp.x, cp.z);
        if (why != null) { sp.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), true); return InteractionResultHolder.fail(stack); }
        long price = landPrice(distToTown(ow, cp.x, cp.z));
        if (!Hooks.charge.charge(sp, price, "Land claim")) {
            sp.displayClientMessage(Component.literal("Land price here: " + String.format("$%,d", price) + ". You can't afford it.").withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        Claim c = new Claim(Claim.Kind.DEED, d.nextDeed++);
        c.x0 = cp.getMinBlockX(); c.z0 = cp.getMinBlockZ(); c.x1 = cp.getMaxBlockX(); c.z1 = cp.getMaxBlockZ();
        c.owner = sp.getUUID(); c.ownerName = sp.getGameProfile().getName(); c.paid = price; c.business = ""; c.biz = net.indcomplex.business.Business.takePaid(sp);
        d.deeds.add(c); d.setDirty();
        stack.shrink(1);
        sp.displayClientMessage(Component.literal("Claimed chunk " + cp.x + ", " + cp.z + " for " + String.format("$%,d", price) + ". Only you and your partners can build here.").withStyle(ChatFormatting.GREEN), false);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Right-click in the wilderness to claim the 16x16 chunk you stand in.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Land price: $2,400 near town, falling to $300 far out.").withStyle(ChatFormatting.DARK_GRAY));
        tip.add(Component.literal("Sell claims back at 85% from the Realty desk.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
