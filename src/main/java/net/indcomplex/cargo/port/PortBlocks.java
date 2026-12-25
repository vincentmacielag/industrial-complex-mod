/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.port;

import com.mojang.serialization.MapCodec;
import net.indcomplex.cargo.Cargo;
import net.indcomplex.cargo.CargoEngine;
import net.indcomplex.cargo.CargoPrices;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;

/** The Port Office, and the plain pieces for building a harbour: pier deck, port shed, dock crane. */
public final class PortBlocks {
    private PortBlocks() {}

    public static final DeferredBlock<OfficeBlock> OFFICE = Reg.BLOCKS.register("port_office", () -> new OfficeBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5f, 6.0f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<PieceBlock> PIER = piece("cargo_pier", MapColor.WOOD, SoundType.WOOD);
    public static final DeferredBlock<PieceBlock> SHED = piece("cargo_shed", MapColor.METAL, SoundType.METAL);
    public static final DeferredBlock<PieceBlock> CRANE = piece("cargo_crane", MapColor.COLOR_YELLOW, SoundType.METAL);

    private static DeferredBlock<PieceBlock> piece(String id, MapColor colour, SoundType sound) {
        return Reg.BLOCKS.register(id, () -> new PieceBlock(BlockBehaviour.Properties.of().mapColor(colour).strength(2.0f, 4.0f).sound(sound).noOcclusion()));
    }

    static {
        Reg.item("port_office", p -> new BlockItem(OFFICE.get(), p), Reg.Tab.ECONOMY);
        Reg.item("cargo_pier", p -> new BlockItem(PIER.get(), p), Reg.Tab.ECONOMY);
        Reg.item("cargo_shed", p -> new BlockItem(SHED.get(), p), Reg.Tab.ECONOMY);
        Reg.item("cargo_crane", p -> new BlockItem(CRANE.get(), p), Reg.Tab.ECONOMY);
    }

    /** Registers (by touching the class) and prices the four blocks. Harbor Supply Co. sells them, see CargoBlocks. */
    static void init() {
        Shops.price("indcomplex:port_office", CargoPrices.PORT_OFFICE, Shops.GEAR);
        Shops.price("indcomplex:cargo_pier", CargoPrices.PORT_PIER, Shops.GEAR);
        Shops.price("indcomplex:cargo_shed", CargoPrices.PORT_SHED, Shops.GEAR);
        Shops.price("indcomplex:cargo_crane", CargoPrices.PORT_CRANE, Shops.GEAR);
    }

    public static class PieceBlock extends HorizontalDirectionalBlock {
        public static final MapCodec<PieceBlock> CODEC = simpleCodec(PieceBlock::new);
        public PieceBlock(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    }

    public static class OfficeBlock extends PieceBlock {
        public OfficeBlock(Properties p) { super(p); }

        @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
            if (level.isClientSide || !(pl instanceof ServerPlayer p)) return InteractionResult.sidedSuccess(level.isClientSide);
            if (level != p.server.overworld()) { PortModule.say(p, "Ports only work in the overworld."); return InteractionResult.CONSUME; }
            PortData.Port port = PortModule.ops(p.server).at(pos);
            if (port == null) { PortModule.survey(p, pos); return InteractionResult.CONSUME; }
            CargoEngine g = Cargo.engine(p.server);
            if (g.env.role(port.account, p.getUUID()) < 0) PortModule.say(p, "This port belongs to " + g.env.name(port.account) + ".");
            else PortModule.say(p, port.name + " of " + g.env.name(port.account) + ": " + g.data.used(port.account, port.id) + " of "
                    + g.capacity(port.account, port.id) + " stacks stored. Right-click with a stack to store it; send and take out at a Dispatch Desk.");
            return InteractionResult.CONSUME;
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos, Player pl, InteractionHand hand, BlockHitResult hit) {
            if (stack.isEmpty() || pl.isShiftKeyDown()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide && pl instanceof ServerPlayer p && level == p.server.overworld()) {
                PortData.Port port = PortModule.ops(p.server).at(pos);
                if (port == null) PortModule.say(p, "The port is not open yet. Right-click with an empty hand to survey the spot.");
                else PortModule.say(p, Cargo.engine(p.server).put(port.account, p.getUUID(), port.id, stack).message());
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override protected void onRemove(BlockState s, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && level instanceof ServerLevel sl && sl == sl.getServer().overworld()) {
                PortOps ops = PortModule.ops(sl.getServer());
                PortData.Port port = ops.at(pos);
                if (port != null) ops.close(port, "the Port Office was removed");
            }
            super.onRemove(s, level, pos, now, moved);
        }
    }
}
