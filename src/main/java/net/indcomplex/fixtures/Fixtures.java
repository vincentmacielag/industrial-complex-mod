/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fixtures;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static net.indcomplex.fixtures.Shapes4.box;

public final class Fixtures {
    private Fixtures() {}
    public static final Map<String, DeferredBlock<? extends Block>> BLOCKS = new LinkedHashMap<>();
    private static final List<DeferredItem<?>> ITEMS = new ArrayList<>();

    private static boolean never(BlockState s, BlockGetter l, BlockPos p) { return false; }

    private static BlockBehaviour.Properties props(boolean wood, int light) {
        BlockBehaviour.Properties p = BlockBehaviour.Properties.of().strength(1.5f, 3f).sound(wood ? SoundType.WOOD : SoundType.METAL).noOcclusion()
                .isValidSpawn((s, l, q, e) -> false).isRedstoneConductor(Fixtures::never).isSuffocating(Fixtures::never).isViewBlocking(Fixtures::never);
        if (light > 0) p = p.lightLevel(s -> light);
        return p;
    }

    private static void add(String id, BlockBehaviour.Properties p, String hint, Function<BlockBehaviour.Properties, Block> make) {
        DeferredBlock<Block> b = Reg.BLOCKS.register(id, () -> make.apply(p));
        BLOCKS.put(id, b);
        DeferredItem<BlockItem> it = Reg.ITEMS.register(id, () -> new BlockItem(b.get(), new Item.Properties()) {
            @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> lines, TooltipFlag f) {
                if (hint != null) lines.add(Component.translatable(hint).withStyle(net.minecraft.ChatFormatting.GRAY));
            }
        });
        ITEMS.add(it);
    }

    public static void init(IEventBus modBus) {
        String goods = "fixtures.indcomplex.hint", color = "fixtures.indcomplex.hint_color";
        add("store_shelf", props(false, 0), goods, p -> new TallGoodsBlock(p, new Shapes4(box(0, 0, 3, 16, 16, 16)), new Shapes4(box(0, 0, 5, 16, 14, 16))));
        add("wall_display", props(false, 0), goods, p -> new TallGoodsBlock(p, new Shapes4(box(0, 0, 9, 16, 5, 16), box(0, 5, 13, 16, 16, 16)), new Shapes4(box(0, 0, 12.5, 16, 16, 16))));
        add("fridge_case", props(false, 7), goods, p -> new FridgeBlock(p, new Shapes4(box(0, 0, 1, 16, 16, 16))));
        add("display_case", props(false, 0), goods, p -> new GoodsBlock(p, new Shapes4(box(0, 0, 1, 16, 15.5, 15))));
        add("goods_table", props(true, 0), goods, p -> new GoodsBlock(p, new Shapes4(box(0, 0, 1, 16, 10, 15))));
        add("goods_bin", props(true, 0), goods, p -> new GoodsBlock(p, new Shapes4(box(0, 0, 1, 16, 9, 15))));
        add("goods_stack", props(true, 0), goods, p -> new GoodsBlock(p, new Shapes4(box(0, 0, 1, 16, 13, 15))));
        add("checkout_counter", props(true, 0), null, p -> new FixtureBlock(p, new Shapes4(box(0, 0, 0, 16, 16, 16))));
        add("checkout_counter_corner", props(true, 0), null, p -> new CounterCornerBlock(p, new Shapes4(box(0, 0, 0, 16, 16, 16))));
        add("cash_register", props(false, 0), null, p -> new FixtureBlock(p, new Shapes4(box(2, 0, 3, 14, 6, 13), box(5.5, 6, 9.5, 13.5, 13, 12))));
        add("clothes_rail", props(false, 0), null, p -> new TallBlock(p, new Shapes4(box(0, 0, 5, 16, 16, 11)), new Shapes4(box(0, 0, 5, 16, 11.5, 11))));
        add("shopping_baskets", props(false, 0), null, p -> new FixtureBlock(p, new Shapes4(box(2.5, 0, 3.5, 13.5, 9, 12.5))));
        add("machine_plinth", props(false, 0), null, p -> new FixtureBlock(p, new Shapes4(box(0, 0, 0, 16, 3, 16))));
        add("sign_board", props(true, 0), color, p -> new SignBoardBlock(p, new Shapes4(box(0, 0, 13.5, 16, 16, 16))));
        add("goods_sign", props(true, 0).noCollission(), goods, p -> new GoodsBlock(p, new Shapes4(box(0, 0, 7, 16, 16, 9))));
        add("market_directory", props(false, 7), null, p -> new DirectoryBlock(p, new Shapes4(box(0, 0, 6, 16, 16, 10))));
        add("shop_pendant", props(false, 15), null, PendantBlock::new);
        add("track_light", props(false, 13), null, TrackLightBlock::new);
        Shops.price("indcomplex:store_shelf", 9, Shops.BLOCK);
        Shops.price("indcomplex:wall_display", 8, Shops.BLOCK);
        Shops.price("indcomplex:fridge_case", 24, Shops.BLOCK);
        Shops.price("indcomplex:display_case", 10, Shops.BLOCK);
        Shops.price("indcomplex:goods_table", 5, Shops.BLOCK);
        Shops.price("indcomplex:goods_bin", 5, Shops.BLOCK);
        Shops.price("indcomplex:goods_stack", 6, Shops.BLOCK);
        Shops.price("indcomplex:checkout_counter", 6, Shops.BLOCK);
        Shops.price("indcomplex:checkout_counter_corner", 6, Shops.BLOCK);
        Shops.price("indcomplex:cash_register", 18, Shops.BLOCK);
        Shops.price("indcomplex:clothes_rail", 8, Shops.BLOCK);
        Shops.price("indcomplex:shopping_baskets", 3, Shops.BLOCK);
        Shops.price("indcomplex:machine_plinth", 4, Shops.BLOCK);
        Shops.price("indcomplex:sign_board", 4, Shops.BLOCK);
        Shops.price("indcomplex:goods_sign", 6, Shops.BLOCK);
        Shops.price("indcomplex:market_directory", 14, Shops.BLOCK);
        Shops.price("indcomplex:shop_pendant", 7, Shops.BLOCK);
        Shops.price("indcomplex:track_light", 7, Shops.BLOCK);
        Reg.TABS.register("fixtures", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.indcomplex.fixtures"))
                .icon(() -> new ItemStack(BLOCKS.get("store_shelf").get()))
                .displayItems((params, out) -> { for (DeferredItem<?> i : ITEMS) out.accept(i.get()); })
                .build());
        modBus.addListener(Directory::register);
    }

    /** The block for an id, or null. */
    public static Block get(String id) {
        DeferredBlock<? extends Block> b = BLOCKS.get(id);
        return b == null || !b.isBound() ? null : b.get();
    }
}
