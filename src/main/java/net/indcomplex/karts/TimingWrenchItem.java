/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.*;

/**
 * Sets up a track: right-click the timing board, then each timing strip line in driving order (start and finish
 * line first). Sneak and right-click the board to take the gates off again.
 */
public class TimingWrenchItem extends Item {
    private static final int LINE_MAX = 24, REACH = 200;

    public TimingWrenchItem(Properties p) { super(p.stacksTo(1)); }

    @Override public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Right-click a timing board, then each gate in driving order").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("First gate is start and finish. Sneak on the board to reset").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override public InteractionResult onItemUseFirst(ItemStack st, UseOnContext c) {
        Level level = c.getLevel();
        BlockPos pos = c.getClickedPos();
        boolean board = level.getBlockState(pos).is(Karts.BOARD.get());
        boolean strip = level.getBlockState(pos).is(Karts.STRIP.get());
        if (!board && !strip) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel sl) || !(c.getPlayer() instanceof ServerPlayer p)) return InteractionResult.sidedSuccess(level.isClientSide);
        if (!Karts.on()) return say(p, Karts.OFF, ChatFormatting.RED);
        TrackData data = TrackData.get(sl.getServer());
        if (board) {
            TrackData.Track t = data.make(sl, pos);
            if (t.owner == null) t.owner = p.getUUID();
            t.active = true;
            data.changedLayout();
            if (!mayEdit(t, p)) return say(p, "This track belongs to someone else", ChatFormatting.RED);
            if (p.isSecondaryUseActive()) {
                t.gates.clear();
                t.rev++;
                t.best.clear();
                data.changedLayout();
                TimingBoardBlockEntity.refresh(sl.getServer(), t);
                say(p, "Gates and lap times of this track are cleared", ChatFormatting.YELLOW);
            } else say(p, "Track picked (" + t.gates.size() + " gates). Now right-click the gates in driving order", ChatFormatting.GREEN);
            CompoundTag tag = new CompoundTag();
            tag.putLong("board", pos.asLong());
            tag.putString("dim", level.dimension().location().toString());
            st.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            return InteractionResult.CONSUME;
        }
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = cd == null ? new CompoundTag() : cd.copyTag();
        if (!tag.getString("dim").equals(level.dimension().location().toString())) return say(p, "Right-click a timing board first", ChatFormatting.RED);
        BlockPos at = BlockPos.of(tag.getLong("board"));
        TrackData.Track t = data.track(TrackData.key(sl, at));
        if (t == null || !t.active) return say(p, "That timing board is gone", ChatFormatting.RED);
        if (!mayEdit(t, p)) return say(p, "This track belongs to someone else", ChatFormatting.RED);
        if (at.distSqr(pos) > REACH * REACH) return say(p, "Too far from its timing board", ChatFormatting.RED);
        String msg = addGate(sl, data, t, pos);
        if (msg != null) return say(p, msg, ChatFormatting.RED);
        int n = t.gates.size();
        return say(p, n == 1 ? "Start and finish line set" : "Checkpoint " + (n - 1) + " set", ChatFormatting.GREEN);
    }

    private static boolean mayEdit(TrackData.Track t, ServerPlayer p) { return t.owner == null || t.owner.equals(p.getUUID()) || p.hasPermissions(2); }

    private static InteractionResult say(ServerPlayer p, String s, ChatFormatting f) {
        p.displayClientMessage(Component.literal(s).withStyle(f), true);
        return InteractionResult.CONSUME;
    }

    /** takes the connected line of strips as the next gate; returns why not, or null. Old lap times go, the track changed. */
    static String addGate(ServerLevel l, TrackData data, TrackData.Track t, BlockPos start) {
        if (LapTimer.taken(data, t.dim, start)) return "That line is already a gate";
        if (t.gates.size() >= TrackData.MAX_GATES) return "A track can have " + TrackData.MAX_GATES + " gates";
        List<BlockPos> line = new ArrayList<>(List.of(start.immutable()));
        for (int i = 0; i < line.size() && line.size() < LINE_MAX; i++)
            for (Direction d : Direction.Plane.HORIZONTAL)
                for (int up = -1; up <= 1; up++) {
                    BlockPos q = line.get(i).relative(d).above(up);
                    if (line.size() < LINE_MAX && !line.contains(q) && l.getBlockState(q).is(Karts.STRIP.get()) && !LapTimer.taken(data, t.dim, q)) line.add(q);
                }
        t.gates.add(line.stream().mapToLong(BlockPos::asLong).toArray());
        t.rev++;
        t.best.clear();
        data.changedLayout();
        TimingBoardBlockEntity.refresh(l.getServer(), t);
        return null;
    }
}
