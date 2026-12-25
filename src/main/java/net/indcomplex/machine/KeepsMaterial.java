package net.indcomplex.machine;

import net.minecraft.world.item.ItemStack;

public interface KeepsMaterial {
    /** Everything it holds, the material of the work in hand included. It gives none of it a second time. */
    java.util.List<ItemStack> takeContents();
}
