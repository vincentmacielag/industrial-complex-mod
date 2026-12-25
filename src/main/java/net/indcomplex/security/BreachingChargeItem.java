package net.indcomplex.security;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class BreachingChargeItem extends Item {
    public BreachingChargeItem(Properties p) { super(p); }
    @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Right-click a door, gate, window, jail cell or vault door to plant it.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Blows 4 s later. Vault door: 2 charges blow it open.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Loud: 3 stars. Stand back.").withStyle(ChatFormatting.RED));
    }
}
