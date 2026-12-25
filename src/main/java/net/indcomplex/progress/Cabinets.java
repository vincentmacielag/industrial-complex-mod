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
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.UUID;

/** The Records Cabinet: nine drawers for tools, samples and certificates. Also the certificate item. */
public final class Cabinets {
    private Cabinets() {}

    static final DeferredBlock<CabinetBlock> CABINET = Reg.BLOCKS.register("records_cabinet", () -> new CabinetBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(2.0f).sound(SoundType.METAL)));
    static final DeferredItem<Item> ITEM = Reg.item("records_cabinet", p -> new BlockItem(CABINET.get(), p), new Item.Properties(), Reg.Tab.PARTS);
    static final DeferredItem<Item> CERTIFICATE = Reg.item("mark_certificate", Item::new, new Item.Properties().stacksTo(1), Reg.Tab.PARTS);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CabinetBE>> BE = Reg.BLOCK_ENTITIES.register("records_cabinet",
            () -> BlockEntityType.Builder.of(CabinetBE::new, CABINET.get()).build(null));

    static void init() {}

    static CabinetBE near(ServerPlayer p) {
        CompoundTag t = ProgressData.get(p.server).player(p.getUUID());
        if (!t.contains("cabinet")) return null;
        BlockPos pos = BlockPos.of(t.getLong("cabinet"));
        if (!t.getString("cabinetDim").equals(p.level().dimension().location().toString()) || pos.distToCenterSqr(p.position()) > 100) return null;
        return p.level().getBlockEntity(pos) instanceof CabinetBE be && be.mayUse(p) ? be : null;
    }

    static void open(ServerPlayer p) {
        CabinetBE be = near(p);
        if (be != null) p.openMenu(be);
    }

    public static class CabinetBlock extends HorizontalDirectionalBlock implements EntityBlock {
        CabinetBlock(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override protected com.mojang.serialization.MapCodec<CabinetBlock> codec() { return simpleCodec(CabinetBlock::new); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CabinetBE(pos, state); }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity who, ItemStack stack) {
            if (level.getBlockEntity(pos) instanceof CabinetBE be && who instanceof Player) { be.owner = who.getUUID(); be.setChanged(); }
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack held, BlockState s, Level level, BlockPos pos, Player pl, InteractionHand hand, BlockHitResult hit) {
            if (held.isEmpty() || held.get(net.indcomplex.machine.Machines.GRADE.get()) == null && !net.indcomplex.economy.Prices.idOf(held.getItem()).matches("indcomplex:(digital_caliper|micrometer|dial_indicator)"))
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (level.isClientSide) return ItemInteractionResult.SUCCESS;
            if (!(level.getBlockEntity(pos) instanceof CabinetBE be) || !be.mayUse(pl)) { pl.displayClientMessage(Component.literal("That is not your cabinet."), true); return ItemInteractionResult.CONSUME; }
            for (int i = 0; i < be.getContainerSize(); i++) {
                if (!be.getItem(i).isEmpty()) continue;
                be.setItem(i, pl.getAbilities().instabuild ? held.copy() : held.split(held.getCount()));
                pl.displayClientMessage(Component.literal("Put in the cabinet."), true);
                return ItemInteractionResult.CONSUME;
            }
            pl.displayClientMessage(Component.literal("The drawers are full."), true);
            return ItemInteractionResult.CONSUME;
        }

        @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!(pl instanceof ServerPlayer p) || !(level.getBlockEntity(pos) instanceof CabinetBE be)) return InteractionResult.PASS;
            if (!be.mayUse(p)) { p.displayClientMessage(Component.literal("That is not your cabinet."), true); return InteractionResult.CONSUME; }
            if (!Progress.on()) { p.openMenu(be); return InteractionResult.CONSUME; }   // switched off: only drawers, nothing is trapped
            ProgressData d = ProgressData.get(p.server);
            d.player(p.getUUID()).putLong("cabinet", pos.asLong());
            d.player(p.getUUID()).putString("cabinetDim", level.dimension().location().toString());
            d.setDirty();
            ProgressNet.open(p, "marks");
            return InteractionResult.CONSUME;
        }

        @Override protected void onRemove(BlockState s, Level level, BlockPos pos, BlockState now, boolean moved) {
            Containers.dropContentsOnDestroy(s, now, level, pos);
            super.onRemove(s, level, pos, now, moved);
        }
    }

    public static class CabinetBE extends BaseContainerBlockEntity {
        UUID owner;
        private NonNullList<ItemStack> items = NonNullList.withSize(9, ItemStack.EMPTY);

        CabinetBE(BlockPos pos, BlockState state) { super(BE.get(), pos, state); }

        boolean mayUse(Player p) {
            return owner == null || owner.equals(p.getUUID()) || p instanceof ServerPlayer sp && ProgressData.members(sp.server, owner).contains(p.getUUID());
        }

        @Override public boolean canOpen(Player p) { return mayUse(p); }
        @Override public int getContainerSize() { return 9; }
        @Override protected NonNullList<ItemStack> getItems() { return items; }
        @Override protected void setItems(NonNullList<ItemStack> l) { items = l; }
        @Override protected Component getDefaultName() { return Component.translatable("block.indcomplex.records_cabinet"); }
        @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) { return new ChestMenu(MenuType.GENERIC_9x1, id, inv, this, 1); }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            ContainerHelper.saveAllItems(tag, items, reg);
            if (owner != null) tag.putUUID("owner", owner);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            items = NonNullList.withSize(9, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, items, reg);
            if (tag.hasUUID("owner")) owner = tag.getUUID("owner");
        }
    }
}
