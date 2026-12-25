package net.indcomplex.heists;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.indcomplex.security.SecItems;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

/** Heists content: casino plaque rack (vault shelf for plaques) and the plaques themselves. */
public final class HBlocks {
    private HBlocks() {}

    public static final DeferredBlock<PlaqueRackBlock> PLAQUE_RACK = Reg.BLOCKS.register("plaque_rack",
            () -> new PlaqueRackBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.NETHERITE_BLOCK).noOcclusion().pushReaction(PushReaction.BLOCK).noLootTable()));
    public static DeferredItem<SecItems.LootItem> CASINO_PLAQUE;

    static void init() {
        CASINO_PLAQUE = Reg.item("casino_plaque", p -> new SecItems.LootItem(p, 10000, "Casino plaque"), new Item.Properties().stacksTo(16), Tab.ECONOMY);
        Reg.item("plaque_rack", p -> new BlockItem(PLAQUE_RACK.get(), p), Tab.ECONOMY);
    }
}
