/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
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
 * Mobile Coastal Anti-Ship Missile Launcher block (Western LRASM/JASSM or Eastern equivalent).
 * Occupies a 3x5x3 footprint aligned with its facing, rendered via skinned navy_coast_truck_w.icm mesh.
 */
public class CoastalAsmBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<CoastalAsmBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            propertiesCodec(),
            Codec.BOOL.fieldOf("eastern").forGetter(b -> b.eastern)
    ).apply(i, CoastalAsmBlock::new));

    public final boolean eastern;

    public CoastalAsmBlock(Properties p, boolean eastern) {
        super(p);
        this.eastern = eastern;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override protected RenderShape getRenderShape(BlockState st) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.block(); }

    public static int rx(Direction f) { return f.getAxis() == Direction.Axis.Z ? 1 : 2; }
    public static int rz(Direction f) { return f.getAxis() == Direction.Axis.Z ? 2 : 1; }

    /** Validates clear 3x5x3 truck footprint on solid ground and owned/non-foreign land. "" = OK. */
    public static String whyCannotPlace(Level lv, BlockPos core, Direction facing, @Nullable UUID owner) {
        int xr = rx(facing), zr = rz(facing);
        for (int y = 0; y < 3; y++) {
            for (int x = -xr; x <= xr; x++) {
                for (int z = -zr; z <= zr; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    BlockPos q = core.offset(x, y, z);
                    if (!lv.isLoaded(q)) return "Area not loaded.";
                    BlockState bs = lv.getBlockState(q);
                    if (!bs.isAir() && !(bs.canBeReplaced() && bs.getFluidState().isEmpty())) {
                        return "Needs a clear 3x5x3 area for the Coastal Anti-Ship Launcher.";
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
            for (int x = -xr; x <= xr; x++) {
                for (int z = -zr; z <= zr; z++) {
                    Claim c = pd.claimAt(core.getX() + x, core.getZ() + z);
                    if (c == null ? mine != null : c != mine && (owner == null || !c.isMember(owner))) {
                        return "Launcher footprint crosses onto land you do not own.";
                    }
                }
            }
        }
        return "";
    }

    @Override @Nullable public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Player p = ctx.getPlayer();
        Direction f = ctx.getHorizontalDirection().getOpposite();
        String why = whyCannotPlace(ctx.getLevel(), ctx.getClickedPos(), f, p == null ? null : p.getUUID());
        if (!why.isEmpty()) {
            if (p instanceof ServerPlayer sp) sp.sendSystemMessage(Component.literal("[" + label() + "] " + why).withStyle(ChatFormatting.RED));
            return null;
        }
        return defaultBlockState().setValue(FACING, f);
    }

    public String label() { return eastern ? "Eastern Coastal ASM Launcher" : "LRASM Coastal Anti-Ship Launcher"; }

    public static void fillParts(Level lv, BlockPos core, Direction facing) {
        int xr = rx(facing), zr = rz(facing);
        for (int y = 0; y < 3; y++) {
            for (int x = -xr; x <= xr; x++) {
                for (int z = -zr; z <= zr; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    BlockPos off = new BlockPos(x, y, z);
                    lv.setBlock(core.offset(off), CoastalDefPart.stateAt(off), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    public static void clearParts(Level lv, BlockPos core, Direction facing) {
        int xr = rx(facing), zr = rz(facing);
        for (int y = 0; y < 3; y++) {
            for (int x = -xr; x <= xr; x++) {
                for (int z = -zr; z <= zr; z++) {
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
        fillParts(lv, pos, st.getValue(FACING));
        if (lv.getBlockEntity(pos) instanceof CoastalAsmBE be && placer instanceof ServerPlayer sp) {
            be.owner = sp.getUUID();
            be.biz = Business.payerOf(sp);
            String nat = Hooks.nationAt.at((ServerLevel) lv, pos);
            be.nation = nat == null ? "" : nat;
            be.setChanged();
            Compounds.register(be);
            be.refreshLinks((ServerLevel) lv);
            be.sync();
            sp.sendSystemMessage(Component.literal("[" + label() + "] Deployed. "
                    + (be.hasRadar ? "Heavy Naval Radar linked (" + be.effectiveRange() + "m OTH range)."
                    : "Standalone (" + be.effectiveRange() + "m; place a Heavy Naval Radar within 250m for " + be.radarRange() + "m).")
                    + " Load with Anti-Ship Missiles.").withStyle(ChatFormatting.GREEN));
        }
    }

    @Override protected void onRemove(BlockState st, Level lv, BlockPos pos, BlockState now, boolean moving) {
        if (!lv.isClientSide && !st.is(now.getBlock())) {
            clearParts(lv, pos, st.getValue(FACING));
            if (lv.getBlockEntity(pos) instanceof CoastalAsmBE be && !be.noDrop && be.owner != null) {
                Block.popResource(lv, pos, new ItemStack(this));
                if (be.ammo > 0) Block.popResource(lv, pos, new ItemStack(Naval.ANTI_SHIP_MISSILE.get(), be.ammo));
            }
        }
        super.onRemove(st, lv, pos, now, moving);
    }

    @Override public BlockState playerWillDestroy(Level lv, BlockPos pos, BlockState st, Player p) {
        if (!lv.isClientSide && p.isCreative() && lv.getBlockEntity(pos) instanceof CoastalAsmBE be) be.noDrop = true;
        return super.playerWillDestroy(lv, pos, st, p);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState st, Level lv, BlockPos pos, Player p, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty() || !CoastalAsmBE.isMissileItem(stack.getItem())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (lv.isClientSide) return ItemInteractionResult.SUCCESS;
        if (lv.getBlockEntity(pos) instanceof CoastalAsmBE be && p instanceof ServerPlayer sp) {
            if (!be.canControl(sp)) {
                sp.sendSystemMessage(Component.literal("[" + label() + "] You do not control this launcher.").withStyle(ChatFormatting.RED));
                return ItemInteractionResult.CONSUME;
            }
            int take = be.addAmmo(stack.getItem(), stack.getCount());
            if (take > 0) {
                if (!sp.isCreative()) stack.shrink(take);
                sp.sendSystemMessage(Component.literal("[" + label() + "] Loaded " + take + " Anti-Ship Missile(s) (" + be.ammo + "/" + be.maxAmmo() + ").").withStyle(ChatFormatting.GREEN));
            } else {
                sp.sendSystemMessage(Component.literal("[" + label() + "] Canisters full (" + be.ammo + "/" + be.maxAmmo() + ").").withStyle(ChatFormatting.YELLOW));
            }
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override protected InteractionResult useWithoutItem(BlockState st, Level lv, BlockPos pos, Player p, BlockHitResult hit) {
        if (lv.isClientSide) return InteractionResult.SUCCESS;
        if (!(lv.getBlockEntity(pos) instanceof CoastalAsmBE be) || !(p instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!be.canControl(sp)) {
            sp.sendSystemMessage(Component.literal("[" + label() + "] Status: " + (be.active ? "Active" : "Standby") + " | Range: " + be.effectiveRange() + "m").withStyle(ChatFormatting.GRAY));
            return InteractionResult.CONSUME;
        }
        if (sp.isShiftKeyDown() && sp.getMainHandItem().isEmpty()) {
            be.noDrop = true;
            int missiles = be.ammo;
            be.ammo = 0;
            lv.removeBlock(pos, false);
            if (!sp.isCreative()) {
                ItemStack item = new ItemStack(this);
                if (!sp.addItem(item)) Block.popResource(lv, pos, item);
                if (missiles > 0) {
                    ItemStack am = new ItemStack(Naval.ANTI_SHIP_MISSILE.get(), missiles);
                    if (!sp.addItem(am)) Block.popResource(lv, pos, am);
                }
            }
            sp.sendSystemMessage(Component.literal("[" + label() + "] Picked up.").withStyle(ChatFormatting.GREEN));
            return InteractionResult.CONSUME;
        }
        be.active = !be.active;
        be.refreshLinks((ServerLevel) lv);
        be.setChanged();
        be.sync();
        sp.sendSystemMessage(Component.literal("[" + label() + "] " + (be.active ? "Active (Hostile Warships)" : "Standby")
                + " | Range: " + be.effectiveRange() + "m" + (be.hasRadar ? " (Heavy Radar OTH)" : " (Standalone)")
                + " | Missiles: " + be.ammo + "/" + be.maxAmmo()
                + " (Shift-click empty hand to pick up)").withStyle(ChatFormatting.AQUA));
        return InteractionResult.CONSUME;
    }

    @Override @Nullable public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CoastalAsmBE(pos, state); }

    @Override @Nullable public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level lv, BlockState st, BlockEntityType<T> type) {
        if (type != CoastalDefense.COASTAL_ASM_BE.get()) return null;
        return lv.isClientSide ? null : (l, p, s, b) -> CoastalAsmBE.serverTick(l, p, s, (CoastalAsmBE) b);
    }
}
