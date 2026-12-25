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
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Right-click placed charges to link them (up to 8), right-click in the air to fire them one after another, sneak + air to clear. */
public class RemoteDetonatorItem extends Item {
    public static final int MAX = 8, RANGE = 96;
    public RemoteDetonatorItem(Properties p) { super(p.stacksTo(1)); }

    static long[] links(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d == null ? new long[0] : d.copyTag().getLongArray("links");
    }
    static void setLinks(ItemStack s, long[] a) { CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putLongArray("links", a)); }

    @Override
    public InteractionResult useOn(UseOnContext c) {
        Level l = c.getLevel();
        if (!l.getBlockState(c.getClickedPos()).is(MineGear.BLAST_CHARGE.get())) return InteractionResult.PASS;
        if (!l.isClientSide && c.getPlayer() != null) {
            long[] a = links(c.getItemInHand());
            long k = c.getClickedPos().asLong();
            for (long x : a) if (x == k) { c.getPlayer().displayClientMessage(Component.literal("Charge already linked (" + a.length + "/" + MAX + ")"), true); return InteractionResult.SUCCESS; }
            if (a.length >= MAX) { c.getPlayer().displayClientMessage(Component.literal("Detonator full (" + MAX + " charges)"), true); return InteractionResult.SUCCESS; }
            long[] b = java.util.Arrays.copyOf(a, a.length + 1); b[a.length] = k;
            setLinks(c.getItemInHand(), b);
            l.playSound(null, c.getClickedPos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.8f, 1.6f);
            c.getPlayer().displayClientMessage(Component.literal("Charge linked (" + b.length + "/" + MAX + ")"), true);
        }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack st = p.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(st);
        long[] a = links(st);
        if (p.isShiftKeyDown()) { setLinks(st, new long[0]); p.displayClientMessage(Component.literal("Detonator cleared"), true); return InteractionResultHolder.success(st); }
        if (a.length == 0) { p.displayClientMessage(Component.literal("No charges linked: right-click a placed Blasting Charge"), true); return InteractionResultHolder.fail(st); }
        ServerLevel sl = (ServerLevel) level;
        int fired = 0, delay = 4;
        List<Long> keep = new ArrayList<>();
        for (long k : a) {
            BlockPos bp = BlockPos.of(k);
            if (bp.distSqr(p.blockPosition()) > RANGE * RANGE) { keep.add(k); continue; }
            if (sl.isLoaded(bp) && sl.getBlockState(bp).is(MineGear.BLAST_CHARGE.get())) {
                sl.scheduleTick(bp, MineGear.BLAST_CHARGE.get(), delay);
                delay += 6;   // chain: a blast every 0.3 s
                fired++;
            }
        }
        setLinks(st, keep.stream().mapToLong(Long::longValue).toArray());
        sl.playSound(null, p.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 1f, 0.8f);
        p.displayClientMessage(Component.literal(fired > 0 ? "FIRE IN THE HOLE: " + fired + " charge" + (fired > 1 ? "s" : "") : "No linked charge in range"), true);
        p.getCooldowns().addCooldown(this, 20);
        return InteractionResultHolder.success(st);
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Linked charges: " + links(s).length + "/" + MAX).withStyle(ChatFormatting.GOLD));
        tip.add(Component.literal("Right-click a Blasting Charge to link it.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Right-click in the air: fire the chain. Sneak: clear. Range " + RANGE + " blocks.").withStyle(ChatFormatting.GRAY));
    }
}
