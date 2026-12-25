/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;

/** Four trophy blocks. No price and no recipe: they are only given for goals. The nameplate is the item's name. */
public final class Trophies {
    private Trophies() {}

    static final List<DeferredBlock<TrophyBlock>> BLOCKS = new ArrayList<>();
    static final List<DeferredItem<Item>> ITEMS = new ArrayList<>();
    static DeferredHolder<BlockEntityType<?>, BlockEntityType<TrophyBE>> BE;

    static {
        for (String tier : new String[] {"bronze", "silver", "gold", "platinum"}) {
            DeferredBlock<TrophyBlock> b = Reg.BLOCKS.register("trophy_" + tier, () -> new TrophyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(0.8f).sound(SoundType.METAL).noOcclusion()));
            BLOCKS.add(b);
            ITEMS.add(Reg.item("trophy_" + tier, p -> new BlockItem(b.get(), p), new Item.Properties().stacksTo(1), Reg.Tab.PARTS));
        }
        BE = Reg.BLOCK_ENTITIES.register("trophy", () -> BlockEntityType.Builder.of(TrophyBE::new,
                BLOCKS.stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));
    }

    static void init() {}

    static Item item(int tier) { return ITEMS.get(tier).get(); }

    public static class TrophyBlock extends Block implements EntityBlock {
        private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 15, 12);

        TrophyBlock(Properties p) { super(p); }

        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new TrophyBE(pos, state); }

        @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof TrophyBE be)
                pl.displayClientMessage(be.getDisplayName(), true);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** The item's custom name is kept in the block entity's own components and copied back by the loot table. */
    public static class TrophyBE extends BlockEntity implements Nameable {
        TrophyBE(BlockPos pos, BlockState state) { super(BE.get(), pos, state); }

        @Override public net.minecraft.network.chat.Component getName() {
            var n = components().get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
            return n != null ? n : getBlockState().getBlock().getName();
        }
    }
}
