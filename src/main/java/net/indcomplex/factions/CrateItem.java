/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.ChatFormatting;

import java.util.List;

/** A sealed contraband crate: carries destination nation, deadline and reward in its custom data. */
public class CrateItem extends Item {
    public CrateItem(Properties p) { super(p.stacksTo(1)); }

    public static ItemStack make(String dest, int x, int z, long deadline, int reward, String from) {
        ItemStack s = new ItemStack(Factions.CRATE.get());
        CompoundTag t = new CompoundTag();
        t.putString("dest", dest); t.putInt("x", x); t.putInt("z", z); t.putLong("deadline", deadline); t.putInt("reward", reward); t.putString("from", from);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return s;
    }
    public static CompoundTag tag(ItemStack s) { CustomData d = s.get(DataComponents.CUSTOM_DATA); return d == null ? new CompoundTag() : d.copyTag(); }
    public static ItemStack carrying(ServerPlayer p) {
        for (ItemStack s : p.getInventory().items) if (s.getItem() instanceof CrateItem) return s;
        return null;
    }

    @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> out, TooltipFlag f) {
        CompoundTag t = tag(s);
        Nation n = Nation.get(t.getString("dest"));
        out.add(Component.literal("Sealed - do not open").withStyle(ChatFormatting.DARK_RED));
        if (n != null) {
            out.add(Component.literal("Deliver to: ").withStyle(ChatFormatting.GRAY).append(n.label()));
            out.add(Component.literal("Any officer at their outposts or capital").withStyle(ChatFormatting.DARK_GRAY));
        }
        out.add(Component.literal("Pays $" + t.getInt("reward") + " on delivery").withStyle(ChatFormatting.GREEN));
    }
}
