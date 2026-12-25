/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.indcomplex.storage.ExportDockBE;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

public class ExportDockBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 14, 16);

    public ExportDockBlock(Properties p) {
        super(p.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) { return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @SuppressWarnings("deprecation")
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ExportDockBE(pos, state); }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide && placer instanceof Player && level.getBlockEntity(pos) instanceof ExportDockBE be) be.placedBy(placer.getUUID());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this)) level.invalidateCapabilities(pos);
        super.onRemove(state, level, pos, now, moved);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer p)) return InteractionResult.PASS;
        if (level.getBlockEntity(pos) instanceof ExportDockBE be) be.usedBy(p.getUUID());
        interact(p, pos);
        return InteractionResult.CONSUME;
    }

    public static void interact(ServerPlayer p, BlockPos pos) {
        ContractBoard b = ContractBoard.get(p.server);
        long now = Bank.now(p.server);
        ContractBoard.Contract mine = null, loaded = null; boolean mineHere = false;   // several exports won: the one whose goods you carry goes first, then the nearest deadline
        for (var c : b.contracts) {
            if (c.kind != ContractBoard.EXPORT || !p.getUUID().equals(c.winner)) continue;
            if (c.state == ContractBoard.S_AWARDED) {
                boolean here = Contracts.count(p, c.item, c.minGrade) > 0;
                if (mine == null || (here != mineHere ? here : c.deliverBy < mine.deliverBy)) { mine = c; mineHere = here; }
            }
            if (c.state == ContractBoard.S_LOADED && BlockPos.of(c.dock).equals(pos)) loaded = c;
        }
        if (mine == null) {
            if (loaded != null) bar(p, "Export #" + loaded.id + " loaded: " + loaded.qty + "x " + Prices.nice(loaded.item) + ". Ship departs soon (fallback in " + mins(loaded.closeAt - now) + ").", ChatFormatting.AQUA);
            else bar(p, "Export Dock: win a Bluewater Shipping export contract on the market first.", ChatFormatting.GRAY);
            return;
        }
        int need = mine.qty - mine.delivered;
        int have = Contracts.count(p, mine.item, mine.minGrade);
        int n = Math.min(need, have);
        if (n <= 0 && Contracts.onlyUsed(p, mine.item, mine.minGrade, 1)) { bar(p, Contracts.USED, ChatFormatting.RED); return; }
        if (n > 0) {
            mine.own += Contracts.take(p, mine.item, mine.minGrade, n);
            Bank.cash(p);
        }
        if (load(b, mine, pos, Math.max(0, n), now)) {
            bar(p, "Export #" + mine.id + " fully loaded! Paid when the next cargo ship leaves (fallback in " + mins(ContractBoard.DAY) + ").", ChatFormatting.GREEN);
            return;
        }
        bar(p, "Export #" + mine.id + ": " + mine.delivered + " / " + mine.qty + " " + Prices.nice(mine.item) + (n > 0 ? "  (+" + n + ")" : "  (bring more)")
                + "  |  deadline " + mins(mine.deliverBy - now), n > 0 ? ChatFormatting.YELLOW : ChatFormatting.RED);
    }

    /** Put {@code n} goods (already taken from whoever brought them) on a contract at this dock. True when that completes it. */
    private static boolean load(ContractBoard b, ContractBoard.Contract c, BlockPos pos, int n, long now) {
        c.dock = pos.asLong();
        c.delivered += n;
        boolean full = c.delivered >= c.qty;
        if (full) {
            c.state = ContractBoard.S_LOADED;
            c.closeAt = now + ContractBoard.DAY;   // fallback payout if no cargo ship comes
        }
        b.setDirty();
        if (full) net.indcomplex.freight.DockShow.full(c.dock);
        return full;
    }

    private static ContractBoard.Contract wanting(ContractBoard b, BlockPos pos, ItemStack stack, java.util.UUID placer, java.util.UUID lastUser) {
        java.util.List<ContractBoard.Contract> open = new java.util.ArrayList<>();
        for (var c : b.contracts) {
            if (c.kind != ContractBoard.EXPORT || c.state != ContractBoard.S_AWARDED || c.winner == null || c.delivered >= c.qty) continue;
            if (placer != null ? !placer.equals(c.winner) : c.dock != pos.asLong()) continue;
            open.add(c);
        }
        if (placer == null && open.stream().map(c -> c.winner).distinct().count() > 1) open.removeIf(c -> !c.winner.equals(lastUser));
        ContractBoard.Contract best = null;
        for (var c : open) {
            if (!Contracts.matches(stack, c.item, c.minGrade)) continue;
            boolean here = c.dock == pos.asLong(), bestHere = best != null && best.dock == pos.asLong();
            if (best == null || (here != bestHere ? here : c.deliverBy < best.deliverBy)) best = c;
        }
        return best;
    }

    /** Loads as much of the stack as a contract still needs; returns the rest untouched. */
    public static ItemStack feed(net.minecraft.server.MinecraftServer server, BlockPos pos, ItemStack stack, boolean simulate, java.util.UUID placer, java.util.UUID lastUser) {
        if (stack.isEmpty()) return stack;
        ContractBoard b = ContractBoard.get(server);
        var c = wanting(b, pos, stack, placer, lastUser);
        if (c == null) return stack;
        int n = Math.min(c.qty - c.delivered, stack.getCount());
        ItemStack rest = stack.copyWithCount(stack.getCount() - n);
        if (simulate) return rest;
        if (net.indcomplex.clients.ClientMath.own(stack)) c.own += n;
        if (load(b, c, pos, n, Bank.now(server))) {
            var owner = server.getPlayerList().getPlayer(c.winner);
            if (owner != null) bar(owner, "Export #" + c.id + " fully loaded! Paid when the next cargo ship leaves (fallback in " + mins(ContractBoard.DAY) + ").", ChatFormatting.GREEN);
        }
        return rest;
    }

    private static String mins(long ticks) { long m = Math.max(0, ticks / 1200); return m + " min"; }
    private static void bar(ServerPlayer p, String s, ChatFormatting f) { p.displayClientMessage(Component.literal(s).withStyle(f), true); }
}
