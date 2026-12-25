package net.indcomplex.storage;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class StorageItem extends BlockItem {
    public StorageItem(StorageBlock block, Properties p) { super(block, p); }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        super.appendHoverText(s, c, tip, f);
        StorageBlock b = (StorageBlock) getBlock();
        tip.add(Component.translatable("tooltip.indcomplex.storage.slots", b.slots).withStyle(ChatFormatting.GRAY));
        if (b.cells() > 1) tip.add(Component.translatable("tooltip.indcomplex.storage.size", b.width(), b.height()).withStyle(ChatFormatting.DARK_GRAY));
    }
}
