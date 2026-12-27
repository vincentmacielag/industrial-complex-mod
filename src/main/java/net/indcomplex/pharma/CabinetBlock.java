/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.pharma;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.indcomplex.security.SecItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Locked pharma storage: drug cabinet (pharmacy back room), lab fridge and data safe (HQ vault), till. Cut open with bolt cutters or a thermal drill. */
public class CabinetBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<CabinetBlock> CODEC = simpleCodec(p -> new CabinetBlock(p, Kind.DRUG));
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    public enum Kind { DRUG, FRIDGE, SAFE, TILL }
    public final Kind kind;
    public CabinetBlock(Properties p, Kind k) { super(p); this.kind = k; registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, OPEN); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }

    /** ticks to cut with the given tool (-1 = this tool does not work) */
    public int cutTicks(ItemStack tool) {
        boolean drill = tool.is(SecItems.THERMAL_DRILL.get()), cutters = tool.is(SecItems.BOLT_CUTTERS.get());
        return switch (kind) {
            case DRUG -> drill ? 60 : cutters ? 80 : -1;
            case FRIDGE -> drill ? 120 : -1;
            case SAFE -> drill ? 160 : -1;
            case TILL -> 0;
        };
    }
    String need() { return switch (kind) { case DRUG -> "bolt cutters or a thermal drill"; case FRIDGE -> "a thermal drill"; case SAFE -> "a thermal drill"; case TILL -> "nothing"; }; }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos p, Player pl, InteractionHand h, BlockHitResult hit) {
        if (cutTicks(stack) < 0 || kind == Kind.TILL) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (l.isClientSide) return ItemInteractionResult.SUCCESS;
        if (pl instanceof ServerPlayer sp && l instanceof ServerLevel sl) {
            if (check(sl, p, s)) PharmaTick.startCut(sp, p, h, kind == Kind.DRUG ? 1 : 2);
            else sp.displayClientMessage(Component.literal("Already emptied. It refills in about " + PharmaTick.minutesLeft(sl, p) + " min.").withStyle(ChatFormatting.GRAY), true);
        }
        return ItemInteractionResult.CONSUME;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide || !(pl instanceof ServerPlayer sp) || !(l instanceof ServerLevel sl)) return InteractionResult.sidedSuccess(l.isClientSide);
        if (!check(sl, p, s)) { sp.displayClientMessage(Component.literal("Empty. It is restocked in about " + PharmaTick.minutesLeft(sl, p) + " min.").withStyle(ChatFormatting.GRAY), true); return InteractionResult.CONSUME; }
        if (kind == Kind.TILL) { open(sl, p, sp); return InteractionResult.CONSUME; }
        sp.displayClientMessage(Component.literal("Locked. Hold " + need() + " on it. Opening it sounds the alarm.").withStyle(ChatFormatting.GOLD), true);
        return InteractionResult.CONSUME;
    }

    /** true if it is closed (full), refilling it first when its restock time has passed */
    boolean check(ServerLevel l, BlockPos p, BlockState s) {
        if (!s.getValue(OPEN)) return true;
        PharmaData d = PharmaData.get(l.getServer());
        Long due = d.restock.get(p.asLong());
        if (due == null || l.getGameTime() >= due) { d.restock.remove(p.asLong()); d.setDirty(); l.setBlock(p, s.setValue(OPEN, false), 3); return true; }
        return false;
    }

    /** Called when the cut finishes (or at once for a till). */
    public void open(ServerLevel l, BlockPos p, ServerPlayer pl) {
        BlockState s = l.getBlockState(p);
        if (!(s.getBlock() instanceof CabinetBlock) || s.getValue(OPEN)) return;
        PharmaData d = PharmaData.get(l.getServer());
        boolean hq = d.hqAt(p) != null;
        l.setBlock(p, s.setValue(OPEN, true), 3);
        d.restock.put(p.asLong(), l.getGameTime() + (hq ? 72000L : 36000L)); d.setDirty();
        Direction f = s.getValue(FACING);
        for (ItemStack it : PharmaLoot.roll(kind, hq, l.random)) Block.popResourceFromFace(l, p, f, it);
        l.playSound(null, p, kind == Kind.TILL ? net.indcomplex.core.ModSounds.CASH_REGISTER.get() : net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.7f);
        int stars = hq ? 3 : kind == Kind.TILL ? 1 : 2;
        net.indcomplex.security.Wanted.because(pl, "you robbed a drug store or lab");
        net.indcomplex.security.Alarms.raise(l, p, pl, hq ? 80 : 40, true, stars);
        net.indcomplex.security.Wanted.raise(pl, stars, 1);
        pl.displayClientMessage(Component.literal(kind == Kind.TILL ? "Till emptied." : "Opened. The alarm is going off.").withStyle(ChatFormatting.RED), true);
        try { if (hq || kind != Kind.TILL) Hooks.postNews.post(l, "crime", Component.literal(hq ? "Break-in at a pharmaceutical lab: drug stock and research data stolen" : "Pharmacy robbed: controlled drugs taken"), p); } catch (Exception ignored) { }
    }
}
