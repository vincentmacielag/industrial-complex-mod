package net.indcomplex.security;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Right-click a vault door to clamp it on. The logic lives in VaultDoorBlock. */
public class ThermalDrillItem extends Item {
    public ThermalDrillItem(Properties p) { super(p); }
    @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Clamp onto a bank vault door.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Burns for " + (SecConfig.drillTicks() / 20) + " s. Sets off every alarm. Defend it.").withStyle(ChatFormatting.RED));
    }
}
