package net.indcomplex.vehicles2;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Field repair tool: hold right-click on a damaged vehicle (the work itself is in {@link V2#interact}). */
public class WrenchItem extends Item {
    public WrenchItem(Properties p) { super(p.stacksTo(1).durability(400)); }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
        t.add(Component.translatableWithFallback("tip.indcomplex.wrench1", "Hold right-click on a vehicle to repair it.").withStyle(net.minecraft.ChatFormatting.GRAY));
        t.add(Component.translatableWithFallback("tip.indcomplex.wrench2", "Broken tracks, rotors and engines need a steel plate.").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
    }
}
