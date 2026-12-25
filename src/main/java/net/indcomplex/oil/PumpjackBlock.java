/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import com.mojang.serialization.MapCodec;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class PumpjackBlock extends MultiblockControllerBlock {
    public PumpjackBlock(Properties p) { super(MachineType.PUMPJACK, p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(PumpjackBlock::new); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PumpjackBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        return level.isClientSide ? createTickerHelper(t, Oil.PUMP_BE.get(), PumpjackBlockEntity::clientTick)
                : createTickerHelper(t, Oil.PUMP_BE.get(), PumpjackBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity by, net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (by != null && level instanceof net.minecraft.server.level.ServerLevel lv) net.indcomplex.oil.site.PumpMove.changed(lv, pos, pos);
        if (level instanceof net.minecraft.server.level.ServerLevel lv && by instanceof Player p && net.indcomplex.oil.site.OilLand.refineryGround(lv, pos))
            p.displayClientMessage(Component.literal("This is the refinery ground, use the field. A pumpjack here gets no sure oil and stops the builders."), false);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PumpjackBlockEntity be) {
            if (be.npc) { player.displayClientMessage(Component.literal("This well belongs to the field operator."), true); return InteractionResult.CONSUME; }
            if (be.buf == 0 && level instanceof net.minecraft.server.level.ServerLevel lv && net.indcomplex.oil.site.OilLand.feeds(lv, pos)) {
                be.refreshRich();
                player.displayClientMessage(Component.literal("Pumpjack: sends " + net.indcomplex.oil.site.OilLand.SITE_PUMP + " barrels of crude every " + (be.ticksPerBarrel() / 20) + " s straight to this oil plot's tanks."), true);
                return InteractionResult.CONSUME;
            }
            if (player.isShiftKeyDown() || be.buf == 0) {
                be.refreshRich();
                player.displayClientMessage(Component.literal("Pumpjack: " + (be.rich >= 0.2 ? "oil field " + OilField.label(be.rich) + ", 1 barrel / " + (be.ticksPerBarrel() / 20) + " s"
                        : "NO OIL under this well (survey first)") + ". Tank " + be.buf + "/" + PumpjackBlockEntity.MAX_BUF + " barrels"), true);
            } else {
                int n = be.buf; be.buf = 0; be.sync();
                Barrels.give(player, Barrels.Kind.CRUDE, n);
                player.displayClientMessage(Component.literal("Took " + n + " barrel" + (n > 1 ? "s" : "") + " of crude"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A field operator's well gives nothing when broken, by hand, through a filler cell, by a drill or by an explosion. */
    @Override
    protected java.util.List<net.minecraft.world.item.ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        if (params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY) instanceof PumpjackBlockEntity p && p.npc)
            return java.util.List.of();
        return super.getDrops(state, params);
    }

    @Override
    protected void dropContents(Level level, BlockPos pos, BlockEntity be) {
        if (level instanceof net.minecraft.server.level.ServerLevel lv) net.indcomplex.oil.site.OilLand.removed(lv, pos);
        if (be instanceof PumpjackBlockEntity p && p.buf > 0 && !p.npc)
            net.minecraft.world.Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, new net.minecraft.world.item.ItemStack(Oil.CRUDE_ITEM.get(), p.buf));
    }
}
