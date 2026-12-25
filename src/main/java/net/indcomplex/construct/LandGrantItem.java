/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.construct;

import net.indcomplex.core.Hooks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.LandDeedItem;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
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

import java.util.ArrayList;
import java.util.List;

/** Claims the 3x3 chunks around you at once: enough room for a compound. */
public class LandGrantItem extends Item {
    public LandGrantItem(Properties p) { super(p); }

    /** Claims the chunks of the square that are not yours yet. @return null on success, else why not. */
    public static String claim(ServerPlayer p, ChunkPos from, int lo, int hi, boolean free) {
        ServerLevel ow = p.server.overworld();
        PropertyData d = PropertyData.get(ow);
        List<ChunkPos> want = new ArrayList<>();
        long price = 0; int held = 0;
        for (Claim c : d.deeds) if (p.getUUID().equals(c.owner) && !net.indcomplex.landsale.Land.isParcel(ow, c)) held++;
        for (int dx = lo; dx <= hi; dx++) for (int dz = lo; dz <= hi; dz++) {
            ChunkPos cp = new ChunkPos(from.x + dx, from.z + dz);
            Claim there = d.claimAt(cp.getMinBlockX(), cp.getMinBlockZ());
            if (there != null && there.kind == Claim.Kind.DEED && there.isMember(p.getUUID())) continue;
            String why = LandDeedItem.check(ow, d, p, cp.x, cp.z);
            // the operator demo may claim next to town; nobody may take another owner's land
            if (why != null && (!free || there != null)) return "Chunk " + cp.x + ", " + cp.z + ": " + why;
            want.add(cp);
            price += LandDeedItem.landPrice(LandDeedItem.distToTown(ow, cp.x, cp.z));
        }
        if (want.isEmpty()) return "All of this land is already yours.";
        if (!free && held + want.size() > LandDeedItem.maxDeeds()) return "That would be more than your " + LandDeedItem.maxDeeds() + " land claims.";
        if (!free && !Hooks.charge.charge(p, price, "Land grant")) return "The land here costs " + Jobs.money(price) + ". You can't afford it.";
        String biz = free ? "" : net.indcomplex.business.Business.takePaid(p);   // paid with the company account: the land is the company's
        for (ChunkPos cp : want) {
            Claim c = new Claim(Claim.Kind.DEED, d.nextDeed++);
            c.x0 = cp.getMinBlockX(); c.z0 = cp.getMinBlockZ(); c.x1 = cp.getMaxBlockX(); c.z1 = cp.getMaxBlockZ();
            c.owner = p.getUUID(); c.ownerName = p.getGameProfile().getName(); c.paid = free ? 0 : LandDeedItem.landPrice(LandDeedItem.distToTown(ow, cp.x, cp.z)); c.business = ""; c.biz = biz;
            d.deeds.add(c);
        }
        d.setDirty();
        p.sendSystemMessage(Component.literal("Claimed " + want.size() + " chunks" + (free ? "." : " for " + Jobs.money(price) + ".")).withStyle(ChatFormatting.GREEN));
        return null;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        String why = level != sp.server.overworld() ? "Land grants only work in the overworld." : claim(sp, new ChunkPos(sp.blockPosition()), -1, 1, false);
        if (why != null) { sp.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), false); return InteractionResultHolder.fail(stack); }
        stack.shrink(1);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Right-click in the wilderness to claim the 3 x 3 chunks around you (48 x 48 blocks).").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Land price per chunk as for a land deed. Chunks you own already are free.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
