/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import com.mojang.serialization.MapCodec;
import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.sentry.GunRoom;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 043 milbases: full-size 5x5x4 coastal defense Shore Battery (with BIG=false backwards compatibility for legacy 1x1 harbor placements).
 * Hooks into naval/AirDef radar for 320-block anti-ship fire control and launches real ShellProjectiles.
 */
public class ShoreBattery extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<ShoreBattery> CODEC = simpleCodec(ShoreBattery::new);
    public static final BooleanProperty BIG = BooleanProperty.create("big");

    public ShoreBattery(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(BIG, false));
    }

    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, BIG); }
    @Override protected RenderShape getRenderShape(BlockState st) { return RenderShape.ENTITYBLOCK_ANIMATED; }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(BIG) ? GunRoom.Form.FIVE.cell(0, 0, 0) : Shapes.block();
    }

    /** Check whether a full 5x5x4 shore battery can be placed centered on core. "" = OK. */
    public static String whyCannotPlace(Level lv, BlockPos core, @Nullable UUID owner) {
        for (int y = 0; y < GunRoom.Form.FIVE.h; y++) {
            for (int x = -GunRoom.Form.FIVE.r; x <= GunRoom.Form.FIVE.r; x++) {
                for (int z = -GunRoom.Form.FIVE.r; z <= GunRoom.Form.FIVE.r; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    if (GunRoom.Form.FIVE.cell(x, y, z).isEmpty()) continue;
                    BlockPos q = core.offset(x, y, z);
                    if (!lv.isLoaded(q)) return "Area not loaded.";
                    BlockState bs = lv.getBlockState(q);
                    if (!bs.isAir() && !(bs.canBeReplaced() && bs.getFluidState().isEmpty())) {
                        return "Needs a clear 5x5x4 area around the turret.";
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
            if (p instanceof ServerPlayer sp) sp.sendSystemMessage(Component.literal("[Shore Battery] " + why).withStyle(ChatFormatting.RED));
            return null;
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()).setValue(BIG, true);
    }

    @Override public void setPlacedBy(Level lv, BlockPos pos, BlockState st, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(lv, pos, st, placer, stack);
        if (lv.isClientSide) return;
        if (st.getValue(BIG)) fillParts(lv, pos);
        if (lv.getBlockEntity(pos) instanceof ShoreBatteryBE be && placer instanceof ServerPlayer sp) {
            be.owner = sp.getUUID();
            be.biz = Business.payerOf(sp);
            String nat = Hooks.nationAt.at((ServerLevel) lv, pos);
            be.nation = nat == null ? "" : nat;
            be.aimYaw = st.getValue(FACING).toYRot();
            be.setChanged();
            net.indcomplex.compound.Compounds.register(be);
            be.refreshLinks((ServerLevel) lv);
            be.sync();
            sp.sendSystemMessage(Component.literal("[Shore Battery] Full-size 5-inch coastal battery deployed. "
                    + (be.hasRadar ? "Radar linked (" + ShoreBatteryBE.RADAR_RANGE + "m range)." : "Local fire control (" + ShoreBatteryBE.BASE_RANGE + "m; link a friendly radar within 256m for " + ShoreBatteryBE.RADAR_RANGE + "m).")
                    + " Load with 5-inch or Cannon Shells.").withStyle(ChatFormatting.GREEN));
        }
    }

    public static void fillParts(Level lv, BlockPos core) {
        for (int y = 0; y < GunRoom.Form.FIVE.h; y++) {
            for (int x = -GunRoom.Form.FIVE.r; x <= GunRoom.Form.FIVE.r; x++) {
                for (int z = -GunRoom.Form.FIVE.r; z <= GunRoom.Form.FIVE.r; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    if (GunRoom.Form.FIVE.cell(x, y, z).isEmpty()) continue;
                    BlockPos off = new BlockPos(x, y, z);
                    lv.setBlock(core.offset(off), ShoreBatteryPart.stateAt(off), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    public static void clearParts(Level lv, BlockPos core) {
        for (int y = 0; y < GunRoom.Form.FIVE.h; y++) {
            for (int x = -GunRoom.Form.FIVE.r; x <= GunRoom.Form.FIVE.r; x++) {
                for (int z = -GunRoom.Form.FIVE.r; z <= GunRoom.Form.FIVE.r; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    if (GunRoom.Form.FIVE.cell(x, y, z).isEmpty()) continue;
                    BlockPos q = core.offset(x, y, z);
                    if (lv.getBlockState(q).getBlock() instanceof ShoreBatteryPart) {
                        lv.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
        }
    }

    @Override protected void onRemove(BlockState st, Level lv, BlockPos pos, BlockState now, boolean moving) {
        if (!lv.isClientSide && !st.is(now.getBlock())) {
            if (st.getValue(BIG)) clearParts(lv, pos);
            if (lv.getBlockEntity(pos) instanceof ShoreBatteryBE be && !be.noDrop && be.isPlayerOwned() && be.ammo > 0) {
                Block.popResource(lv, pos, new ItemStack(net.indcomplex.naval.Naval.CANNON_SHELL.get(), be.ammo));
            }
        }
        super.onRemove(st, lv, pos, now, moving);
    }

    @Override public BlockState playerWillDestroy(Level lv, BlockPos pos, BlockState st, Player p) {
        if (!lv.isClientSide && p.isCreative() && lv.getBlockEntity(pos) instanceof ShoreBatteryBE be) be.noDrop = true;
        return super.playerWillDestroy(lv, pos, st, p);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState st, Level lv, BlockPos pos, Player p, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty() || !ShoreBatteryBE.isShellItem(stack.getItem())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (lv.isClientSide) return ItemInteractionResult.SUCCESS;
        if (lv.getBlockEntity(pos) instanceof ShoreBatteryBE be && p instanceof ServerPlayer sp) {
            if (!be.canControl(sp)) {
                sp.sendSystemMessage(Component.literal("[Shore Battery] You do not control this battery.").withStyle(ChatFormatting.RED));
                return ItemInteractionResult.CONSUME;
            }
            int take = be.addAmmo(stack.getItem(), stack.getCount());
            if (take > 0) {
                if (!sp.isCreative()) stack.shrink(take);
                sp.sendSystemMessage(Component.literal("[Shore Battery] Loaded " + take + " shells (" + be.ammo + "/" + ShoreBatteryBE.MAX_AMMO + ").").withStyle(ChatFormatting.GREEN));
            } else {
                sp.sendSystemMessage(Component.literal("[Shore Battery] Magazine is full (" + be.ammo + "/" + ShoreBatteryBE.MAX_AMMO + ").").withStyle(ChatFormatting.YELLOW));
            }
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override protected InteractionResult useWithoutItem(BlockState st, Level lv, BlockPos pos, Player p, BlockHitResult hit) {
        if (lv.isClientSide) return InteractionResult.SUCCESS;
        if (!(lv.getBlockEntity(pos) instanceof ShoreBatteryBE be) || !(p instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!be.canControl(sp)) {
            sp.sendSystemMessage(Component.literal("[Shore Battery] Mode: " + be.modeLabel() + " | Range: " + be.effectiveRange() + "m" + (be.hasRadar ? " (Radar linked)" : " (Local)")).withStyle(ChatFormatting.GRAY));
            return InteractionResult.CONSUME;
        }
        // Shift + right-click with empty hand: clean pickup
        if (sp.isShiftKeyDown() && sp.getMainHandItem().isEmpty()) {
            be.noDrop = true;
            int shells = be.ammo;
            be.ammo = 0;
            lv.removeBlock(pos, false);
            if (!sp.isCreative()) {
                ItemStack bat = new ItemStack(Factions.BATTERY.get());
                if (!sp.addItem(bat)) Block.popResource(lv, pos, bat);
                if (shells > 0) {
                    ItemStack am = new ItemStack(net.indcomplex.naval.Naval.CANNON_SHELL.get(), shells);
                    if (!sp.addItem(am)) Block.popResource(lv, pos, am);
                }
            }
            sp.sendSystemMessage(Component.literal("[Shore Battery] Picked up.").withStyle(ChatFormatting.GREEN));
            return InteractionResult.CONSUME;
        }
        be.mode = (be.mode + 1) % 3;
        be.refreshLinks((ServerLevel) lv);
        be.setChanged();
        be.sync();
        sp.sendSystemMessage(Component.literal("[Shore Battery] Mode: " + be.modeLabel()
                + " | Range: " + be.effectiveRange() + "m" + (be.hasRadar ? " (Radar linked)" : " (Local)")
                + " | Ammo: " + (be.isPlayerOwned() ? be.ammo + "/" + ShoreBatteryBE.MAX_AMMO : "Unlimited")
                + " (Shift-click empty hand to pick up)").withStyle(ChatFormatting.AQUA));
        return InteractionResult.CONSUME;
    }

    @Override @Nullable public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ShoreBatteryBE(pos, state); }

    @Override @Nullable public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level lv, BlockState st, BlockEntityType<T> type) {
        if (type != Factions.BATTERY_BE.get()) return null;
        return lv.isClientSide
                ? (l, p, s, b) -> ShoreBatteryBE.clientTick(l, p, s, (ShoreBatteryBE) b)
                : (l, p, s, b) -> ShoreBatteryBE.serverTick(l, p, s, (ShoreBatteryBE) b);
    }
}
