/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles2;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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

import java.util.List;

/** 20 L fuel can. Fill at a pump (paid) or a fuel barrel (free), pour into any vehicle by right-clicking it. */
public class JerrycanItem extends Item {
    public static final int CAP = 20;
    public JerrycanItem(Properties p) { super(p.stacksTo(1)); }

    public static int litres(ItemStack s) {
        CustomData cd = s.get(DataComponents.CUSTOM_DATA);
        return cd == null ? 0 : cd.copyTag().getInt("fuel");
    }
    public static void set(ItemStack s, int l) {
        CompoundTag t = new CompoundTag(); t.putInt("fuel", Math.max(0, Math.min(CAP, l)));
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }
    @Override public boolean isBarVisible(ItemStack s) { return true; }
    @Override public int getBarWidth(ItemStack s) { return Math.round(13f * litres(s) / CAP); }
    @Override public int getBarColor(ItemStack s) { return 0xE8A020; }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
        t.add(Component.literal(litres(s) + " / " + CAP + " L").withStyle(net.minecraft.ChatFormatting.GOLD));
        t.add(Component.translatableWithFallback("tip.indcomplex.jerrycan", "Fill at a fuel pump or barrel. Right-click a vehicle to pour.").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    /** right-click a fuel barrel block: free refill */
    @Override public InteractionResult useOn(UseOnContext c) {
        Level l = c.getLevel();
        var id = BuiltInRegistries.BLOCK.getKey(l.getBlockState(c.getClickedPos()).getBlock());
        if (id.getNamespace().equals("indcomplex") && (id.getPath().equals("fuel_barrel") || id.getPath().contains("fuel_tank"))) {
            ItemStack s = c.getItemInHand();
            if (litres(s) >= CAP) return InteractionResult.sidedSuccess(l.isClientSide);
            if (!l.isClientSide) {
                set(s, CAP);
                l.playSound(null, c.getClickedPos(), SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.8f, 0.7f);
                if (c.getPlayer() != null) c.getPlayer().displayClientMessage(Component.literal("Jerrycan filled: " + CAP + " L"), true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
        return InteractionResult.PASS;
    }

    /** empty can + a fuel barrel in the inventory: decant (1 barrel = 200 L = up to 10 cans) */
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player p, InteractionHand h) {
        ItemStack s = p.getItemInHand(h);
        if (litres(s) >= CAP) return InteractionResultHolder.pass(s);
        Item barrel = V2.item("fuel_barrel");
        if (barrel == null) return InteractionResultHolder.pass(s);
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack b = p.getInventory().getItem(i);
            if (!b.is(barrel)) continue;
            if (!l.isClientSide) {
                int pool = 200, filled = 0;
                for (int j = 0; j < p.getInventory().getContainerSize() && pool > 0; j++) {
                    ItemStack c = p.getInventory().getItem(j);
                    if (c.getItem() instanceof JerrycanItem && litres(c) < CAP) { int add = Math.min(pool, CAP - litres(c)); set(c, litres(c) + add); pool -= add; filled++; }
                }
                if (!p.getAbilities().instabuild) b.shrink(1);
                l.playSound(null, p.blockPosition(), SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 0.8f, 0.6f);
                p.displayClientMessage(Component.literal("Decanted a barrel into " + filled + " can(s)"), true);
            }
            return InteractionResultHolder.sidedSuccess(s, l.isClientSide);
        }
        return InteractionResultHolder.pass(s);
    }
}
