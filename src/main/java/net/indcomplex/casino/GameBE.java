/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/** State of one casino game block: animation start, results, cards. The renderer derives every animation from game time + this state. */
public class GameBE extends BlockEntity {
    public static final int SLOT_DUR = 84, ROUL_DUR = 180, CRAPS_DUR = 56;
    public static final int[] SLOT_BETS = {1, 5, 25, 100};

    // ---- display state (synced to clients)
    public long t0 = -1_000_000;
    public int[] v = new int[8];
    public int[] pc = new int[0], dc = new int[0];
    public long[] pct = new long[0], dct = new long[0];
    public boolean hole, win;
    public int bet = 5, phase, holdMask;
    public int[] hist = new int[0];
    public String userName = "";
    // ---- server-only state
    public UUID user;
    public long userAt;
    public UUID payUser;
    public long payAmt, payAt;
    public String payMsg = "";
    public boolean payWin;
    public int[] shoe = new int[0];
    public long busyUntil;
    public int passAmt;

    public GameBE(BlockPos pos, BlockState st) { super(Casino.GAME_BE.get(), pos, st); }

    public GameKind kind() { return getBlockState().getBlock() instanceof GameBlock g ? g.kind : GameKind.SLOT; }
    public Direction facing() { return getBlockState().getValue(GameBlock.FACING); }

    /** True while an animation or a round is still playing out. */
    public boolean busy() {
        if (level == null) return false;
        long now = level.getGameTime();
        return switch (kind()) {
            case SLOT -> now < t0 + SLOT_DUR;
            case ROULETTE -> now < t0 + ROUL_DUR;
            case CRAPS -> now < t0 + CRAPS_DUR;
            default -> now < busyUntil;
        } || payUser != null;
    }

    public void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    // ------------------------------------------------------------------ use
    public void interact(ServerPlayer p) {
        if (!CasinoConfig.enabled()) { p.displayClientMessage(Component.literal("The Golden Spindle is closed.").withStyle(ChatFormatting.RED), true); return; }
        GameKind k = kind();
        if (k == GameKind.CASHIER) { CasinoNet.open(p, this); return; }
        if (k == GameKind.SLOT) {
            if (p.isShiftKeyDown()) {
                int i = 0;
                for (int j = 0; j < SLOT_BETS.length; j++) if (SLOT_BETS[j] == bet) i = j;
                bet = SLOT_BETS[(i + 1) % SLOT_BETS.length];
                sync();
                p.displayClientMessage(Component.literal("Bet set to $" + bet + "  (sneak + click to change, click to pull)").withStyle(ChatFormatting.GOLD), true);
                level.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.6f, 1.4f);
                return;
            }
            Games.slotSpin(this, p);
            return;
        }
        if (taken(p)) { p.displayClientMessage(Component.literal("Someone is already playing here.").withStyle(ChatFormatting.RED), true); return; }
        user = p.getUUID(); userAt = level.getGameTime(); userName = p.getGameProfile().getName();
        CasinoNet.open(p, this);
    }

    public boolean taken(ServerPlayer p) {
        if (user == null || user.equals(p.getUUID())) return false;
        ServerPlayer o = p.server.getPlayerList().getPlayer(user);
        if (o == null || o.level() != level || o.distanceToSqr(worldPosition.getCenter()) > 144 || level.getGameTime() - userAt > 6000) { user = null; return false; }
        return true;
    }

    // ------------------------------------------------------------------ pending payout
    public void schedule(ServerPlayer p, long amount, int delay, String msg, boolean won) {
        payUser = p.getUUID(); payAmt = amount; payAt = level.getGameTime() + Math.max(1, delay); payMsg = msg; payWin = won;
        setChanged();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState st, GameBE be) {
        if (be.payUser == null || level.getGameTime() < be.payAt) return;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(be.payUser);
        if (p == null) return; // wait for them to come back
        be.payUser = null;
        if (be.payAmt > 0) {
            Chips.give(p, be.payAmt);
            CasinoData.get(p.server).addNet(p.getUUID(), Games.day(level), be.payAmt);
            level.playSound(null, pos, net.indcomplex.core.ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 0.8f, 1f);
        }
        be.win = be.payWin;
        Component m = Component.literal(be.payMsg).withStyle(be.payWin ? ChatFormatting.GOLD : ChatFormatting.GRAY);
        p.displayClientMessage(m, true);
        if (be.payWin) p.sendSystemMessage(Component.literal("[Casino] " + be.payMsg).withStyle(ChatFormatting.GOLD));
        be.sync();
        CasinoNet.result(p, be, be.payMsg);
    }

    // ------------------------------------------------------------------ nbt
    private void writeDisplay(CompoundTag t) {
        t.putLong("t0", t0);
        t.putIntArray("v", v);
        t.putIntArray("pc", pc); t.putLongArray("pct", pct);
        t.putIntArray("dc", dc); t.putLongArray("dct", dct);
        t.putBoolean("hole", hole); t.putBoolean("win", win);
        t.putInt("bet", bet); t.putInt("phase", phase); t.putInt("hold", holdMask);
        t.putIntArray("hist", hist);
        t.putString("user", userName);
    }
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.saveAdditional(t, reg);
        writeDisplay(t);
        t.putIntArray("shoe", shoe);
        t.putInt("pass", passAmt);
        t.putLong("busy", busyUntil);
        if (payUser != null) { t.putUUID("payUser", payUser); t.putLong("payAmt", payAmt); t.putLong("payAt", payAt); t.putString("payMsg", payMsg); t.putBoolean("payWin", payWin); }
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.loadAdditional(t, reg);
        t0 = t.getLong("t0");
        int[] vv = t.getIntArray("v");
        v = new int[8];
        System.arraycopy(vv, 0, v, 0, Math.min(8, vv.length));
        pc = t.getIntArray("pc"); pct = t.getLongArray("pct"); dc = t.getIntArray("dc"); dct = t.getLongArray("dct");
        hole = t.getBoolean("hole"); win = t.getBoolean("win");
        bet = t.contains("bet") ? t.getInt("bet") : 5; phase = t.getInt("phase"); holdMask = t.getInt("hold");
        hist = t.getIntArray("hist");
        userName = t.getString("user");
        shoe = t.getIntArray("shoe"); passAmt = t.getInt("pass"); busyUntil = t.getLong("busy");
        if (t.hasUUID("payUser")) { payUser = t.getUUID("payUser"); payAmt = t.getLong("payAmt"); payAt = t.getLong("payAt"); payMsg = t.getString("payMsg"); payWin = t.getBoolean("payWin"); }
        else payUser = null;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg) { CompoundTag t = new CompoundTag(); writeDisplay(t); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

}
