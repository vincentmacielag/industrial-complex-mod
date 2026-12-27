/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import com.mojang.serialization.MapCodec;
import net.indcomplex.business.Business;
import net.indcomplex.compound.Compounds;
import net.indcomplex.core.Hooks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Heavy Phased-Array Naval Radar (5x5x4 plinth + lattice tower, 520m maritime & sea-skimming detection).
 * Automatically datalinks targets to friendly Coastal ASM Launchers, Shore Batteries, and friendly FleetShips within 250 blocks.
 */
public class HeavyNavalRadarBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<HeavyNavalRadarBlock> CODEC = simpleCodec(HeavyNavalRadarBlock::new);

    public HeavyNavalRadarBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override protected RenderShape getRenderShape(BlockState st) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.block(); }

    /** Validates 5x5x4 footprint on solid ground and owned/non-foreign land. "" = OK. */
    public static String whyCannotPlace(Level lv, BlockPos core, @Nullable UUID owner) {
        for (int y = 0; y < 4; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    // Keep full 5x5 base plinth at y=0, 3x3 plinth house at y=1..3
                    if (y > 0 && (Math.abs(x) > 1 || Math.abs(z) > 1)) continue;
                    BlockPos q = core.offset(x, y, z);
                    if (!lv.isLoaded(q)) return "Area not loaded.";
                    BlockState bs = lv.getBlockState(q);
                    if (!bs.isAir() && !(bs.canBeReplaced() && bs.getFluidState().isEmpty())) {
                        return "Needs a clear 5x5 base and 3x3x4 central clearance for the Heavy Naval Radar.";
                    }
                }
            }
        }
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                BlockPos q = core.offset(x, -1, z);
                if (!lv.getBlockState(q).isFaceSturdy(lv, q, Direction.UP)) {
                    return "Needs solid ground under the middle 3x3 blocks.";
                }
            }
        }
        if (lv instanceof ServerLevel sl && lv.dimension() == Level.OVERWORLD) {
            PropertyData pd = PropertyData.get(sl.getServer().overworld());
            Claim mine = pd.claimAt(core.getX(), core.getZ());
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    Claim c = pd.claimAt(core.getX() + x, core.getZ() + z);
                    if (c == null ? mine != null : c != mine && (owner == null || !c.isMember(owner))) {
                        return "5x5 footprint crosses onto land you do not own.";
                    }
                }
            }
        }
        return "";
    }

    @Override @Nullable public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Player p = ctx.getPlayer();
        String why = whyCannotPlace(ctx.getLevel(), ctx.getClickedPos(), p == null ? null : p.getUUID());
        if (!why.isEmpty()) {
            if (p instanceof ServerPlayer sp) sp.sendSystemMessage(Component.literal("[Heavy Naval Radar] " + why).withStyle(ChatFormatting.RED));
            return null;
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    public static void fillParts(Level lv, BlockPos core) {
        for (int y = 0; y < 4; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    if (y > 0 && (Math.abs(x) > 1 || Math.abs(z) > 1)) continue;
                    BlockPos off = new BlockPos(x, y, z);
                    lv.setBlock(core.offset(off), CoastalDefPart.stateAt(off), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    public static void clearParts(Level lv, BlockPos core) {
        for (int y = 0; y < 4; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    BlockPos q = core.offset(x, y, z);
                    if (lv.getBlockState(q).getBlock() instanceof CoastalDefPart) {
                        lv.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
        }
    }

    @Override public void setPlacedBy(Level lv, BlockPos pos, BlockState st, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(lv, pos, st, placer, stack);
        if (lv.isClientSide) return;
        fillParts(lv, pos);
        if (lv.getBlockEntity(pos) instanceof HeavyNavalRadarBE be && placer instanceof ServerPlayer sp) {
            be.owner = sp.getUUID();
            be.biz = Business.payerOf(sp);
            String nat = Hooks.nationAt.at((ServerLevel) lv, pos);
            be.nation = nat == null ? "" : nat;
            be.setChanged();
            be.registerActive((ServerLevel) lv);
            Compounds.register(be);
            be.sync();
            sp.sendSystemMessage(Component.literal("[Heavy Naval Radar] Online — 520m maritime & sea-skimming detection. Auto-datalinking targets to friendly Coastal ASM Launchers, Shore Batteries & Warships within 250m.")
                    .withStyle(ChatFormatting.GREEN));
        }
    }

    @Override protected void onRemove(BlockState st, Level lv, BlockPos pos, BlockState now, boolean moving) {
        if (!lv.isClientSide && !st.is(now.getBlock())) {
            clearParts(lv, pos);
            if (lv.getBlockEntity(pos) instanceof HeavyNavalRadarBE be && !be.noDrop && be.owner != null) {
                Block.popResource(lv, pos, new ItemStack(CoastalDefense.HEAVY_NAVAL_RADAR.get()));
            }
        }
        super.onRemove(st, lv, pos, now, moving);
    }

    @Override public BlockState playerWillDestroy(Level lv, BlockPos pos, BlockState st, Player p) {
        if (!lv.isClientSide && p.isCreative() && lv.getBlockEntity(pos) instanceof HeavyNavalRadarBE be) be.noDrop = true;
        return super.playerWillDestroy(lv, pos, st, p);
    }

    @Override protected InteractionResult useWithoutItem(BlockState st, Level lv, BlockPos pos, Player p, BlockHitResult hit) {
        if (lv.isClientSide) return InteractionResult.SUCCESS;
        if (!(lv.getBlockEntity(pos) instanceof HeavyNavalRadarBE be) || !(p instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!be.canControl(sp)) {
            sp.sendSystemMessage(Component.literal("[Heavy Naval Radar] Status: " + (be.active ? "Active" : "Standby") + " | Range: " + HeavyNavalRadarBE.RADAR_RANGE + "m").withStyle(ChatFormatting.GRAY));
            return InteractionResult.CONSUME;
        }
        if (sp.isShiftKeyDown() && sp.getMainHandItem().isEmpty()) {
            be.noDrop = true;
            lv.removeBlock(pos, false);
            if (!sp.isCreative()) {
                ItemStack item = new ItemStack(CoastalDefense.HEAVY_NAVAL_RADAR.get());
                if (!sp.addItem(item)) Block.popResource(lv, pos, item);
            }
            sp.sendSystemMessage(Component.literal("[Heavy Naval Radar] Picked up.").withStyle(ChatFormatting.GREEN));
            return InteractionResult.CONSUME;
        }
        be.active = !be.active;
        be.setChanged();
        be.sync();
        sp.sendSystemMessage(Component.literal("[Heavy Naval Radar] " + (be.active ? "Active" : "Standby")
                + " | Maritime Range: " + HeavyNavalRadarBE.RADAR_RANGE + "m | Datalink: " + HeavyNavalRadarBE.DATALINK_RANGE + "m"
                + " | Tracked Contacts: " + be.contacts
                + " (Shift-click empty hand to pick up)").withStyle(ChatFormatting.AQUA));
        return InteractionResult.CONSUME;
    }

    @Override @Nullable public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new HeavyNavalRadarBE(pos, state); }

    @Override @Nullable public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level lv, BlockState st, BlockEntityType<T> type) {
        if (type != CoastalDefense.HEAVY_RADAR_BE.get()) return null;
        return lv.isClientSide ? null : (l, p, s, b) -> HeavyNavalRadarBE.serverTick(l, p, s, (HeavyNavalRadarBE) b);
    }
}
