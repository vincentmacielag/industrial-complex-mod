/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech.factory;

import net.indcomplex.datacenter.DcBlock;
import net.indcomplex.datacenter.DcData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.tech.Tech;
import net.indcomplex.tech.TechNumbers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Coolant distribution unit: front towards the player who places it. */
public final class CoolingBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    CoolingBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }

    @Override protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel lv && lv.dimension() == Level.OVERWORLD) CoolingData.get(lv.getServer()).put(pos);
    }

    @Override protected void onRemove(BlockState s, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this) && level instanceof ServerLevel lv && lv.dimension() == Level.OVERWORLD) CoolingData.get(lv.getServer()).remove(pos);
        super.onRemove(s, level, pos, now, moved);
    }

    /** Right click: what this block does here, in words. */
    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel lv && player instanceof ServerPlayer p) {
            for (Component line : report(lv, pos)) p.displayClientMessage(line, false);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static Component say(String key, Object... args) { return Component.translatable("tech.indcomplex.cool." + key, args); }

    private java.util.List<Component> report(ServerLevel lv, BlockPos pos) {
        java.util.List<Component> out = new java.util.ArrayList<>();
        out.add(say("unit", TechNumbers.CDU_SERVES, (int) TechNumbers.CDU_COOLER_KW, (int) TechFactory.ROOM_COOLER_KW));
        if (!Tech.on()) { out.add(say("off")); return out; }
        if (lv.dimension() != Level.OVERWORLD) { out.add(say("no_land")); return out; }
        CoolingData.get(lv.getServer()).put(pos);   // a block placed by a tool that skipped onPlace counts from now
        Claim c = PropertyData.get(lv).claimAt(pos.getX(), pos.getZ());
        if (c == null || c.owner == null) { out.add(say("no_land")); return out; }
        int units = TechFactory.count(lv, c);
        int coolers = 0;
        for (var e : DcData.get(lv.getServer()).nodes.entrySet())
            if (e.getValue().kind() == DcBlock.Kind.COOLER
                    && PropertyData.get(lv).claimAt(BlockPos.getX(e.getKey()), BlockPos.getZ(e.getKey())) == c) coolers++;
        out.add(say("here", units, coolers, (int) TechFactory.extra(units, coolers)));
        if (coolers == 0) out.add(say("need_cooler"));
        return out;
    }
}
