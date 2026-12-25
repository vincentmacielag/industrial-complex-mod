/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/** The claim desk of a mine or quarry claim: its stockpile, tool rack and the place to hire miners and set robots to work. */
public class MineDeskBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public MineDeskBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(MineDeskBlock::new); }
    /** Entity blocks are invisible unless they say otherwise (the desk was a see-through hole in the floor). */
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new MineDeskBE(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != Mining.DESK_BE.get() ? null : (l, p, s, be) -> ((MineDeskBE) be).serverTick((ServerLevel) l);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (held.is(Mining.ROBOT.get()) && level.getBlockEntity(pos) instanceof MineDeskBE be && player instanceof ServerPlayer sp) {
            String why = be.access(player);
            if (why == null && !OreWork.runs(sp.server, be.claim(), sp.getUUID())) why = "Only the owner (or a partner of the company) can set robots to work.";
            if (why == null && !OreApi.on()) why = "Mines and quarries are switched off on this server.";
            if (why != null) { player.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), true); return ItemInteractionResult.CONSUME; }
            OreData.Plot p = OreWork.record(sp.server, be.claim());
            be.migrate(p);
            if (p.robots >= OreWork.MAX_ROBOTS) { player.displayClientMessage(Component.literal("This claim already runs " + OreWork.MAX_ROBOTS + " robots.").withStyle(ChatFormatting.RED), true); return ItemInteractionResult.CONSUME; }
            if (!player.getAbilities().instabuild) held.shrink(1);
            p.robots++; be.setChanged();
            player.displayClientMessage(Component.literal("Mining robot set to work (" + p.robots + "/" + OreWork.MAX_ROBOTS + "). It needs one battery pack in the desk per 6 robot-days."), false);
            return ItemInteractionResult.CONSUME;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof MineDeskBE be) || !(player instanceof ServerPlayer sp)) return InteractionResult.CONSUME;
        var c = be.claim();
        MineSites.Site site = c == null ? null : OreWork.siteOfPad(c.key);
        String why = be.access(player);
        if (why != null) {
            player.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), false);
            if (site != null && c.owner == null && OreApi.on()) {
                sp.sendSystemMessage(OreWork.link("[Rent this plot: " + OreWork.money(OreApi.rentPerDay(site)) + " per game day]", "/indmine rent " + c.key));
                if (OreWork.companyAccount(sp.server, sp.getUUID()) != null) sp.sendSystemMessage(OreWork.link("[Rent it for your company]", "/indmine rent " + c.key + " company"));
                if (!OreApi.hasAccess(sp.server, sp.getUUID().toString(), site.id)) OreWork.offer(sp, site);
            }
            return InteractionResult.CONSUME;
        }
        OreData.Plot p = OreWork.record(sp.server, c);
        if (OreApi.on()) be.migrate(p);
        if (net.indcomplex.minemgmt.MineMgmt.on()) { net.indcomplex.minemgmt.MineNet.open(sp, c, pos); return InteractionResult.CONSUME; }
        sp.sendSystemMessage(Component.literal(OreWork.statusLine(p, site)));
        String at = " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
        var line = OreWork.link("[Hire a miner]", "/indmine hire" + at).append(" ")
                .append(OreWork.link("[Let a miner go]", "/indmine dismiss" + at)).append(" ")
                .append(OreWork.link("[Take a robot back]", "/indmine robot" + at)).append(" ")
                .append(OreWork.link("[Warehouse section]", "/indmine store " + site.id + (c.company() ? " company" : "")));
        if (p.rented) line.append(" ").append(OreWork.link("[Stop renting]", "/indmine stop " + c.key));
        sp.sendSystemMessage(line);
        if (OreData.get(sp.server).shedRefused.contains(site.id)) OreWork.say(sp, "No warehouse building stands here: use [Warehouse section] near the site, or a truck.");
        sp.openMenu(be);
        return InteractionResult.CONSUME;
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof MineDeskBE be) net.minecraft.world.Containers.dropContents(level, pos, be.ownItems());
        super.onRemove(state, level, pos, newState, moved);
    }
}
