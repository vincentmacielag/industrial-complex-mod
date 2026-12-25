package net.indcomplex.metals;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.List;
import java.util.function.Supplier;

/**
 * One smelter recipe, per unit. A cycle smelts up to the furnace's batch size of units at once.
 * @param ticks time of a full cycle (a smaller batch takes a bit less)
 */
public record SmeltRecipe(String id, Smelters.Kind furnace, List<In> inputs, Supplier<? extends Item> output, int outCount, int ticks) {

    /** One input: any of these items, this many per unit. */
    public static final class In {
        private final Supplier<List<Item>> items;
        private Ingredient cached;
        private List<Item> list;
        public final int count;
        public In(Supplier<List<Item>> items, int count) { this.items = items; this.count = count; }
        public List<Item> items() { if (list == null) list = items.get(); return list; }
        public boolean matches(ItemStack s) { return !s.isEmpty() && items().contains(s.getItem()); }
        public ItemStack icon(long tick) { return new ItemStack(items().get((int) ((tick / 30) % items().size())), count); }
    }

    public ItemStack icon() { return new ItemStack(output.get(), outCount); }
}
