/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.indcomplex.core.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Runs a missile certification test: fire tactical missiles at the targets around the range.
 * Tier N: hit N different targets with at most N+1 missiles (within 12 minutes). Passing grants cert_missile_N.
 */
public class RangeConsoleBlockEntity extends BlockEntity {
    public static final int TIME_LIMIT = 12 * 60 * 20, RANGE = 260;
    public int tier = 1;
    public boolean running;
    /** 0 idle, 1 running, 2 passed, 3 failed (drives the console screen colour) */
    public int status;
    private UUID owner;
    private final List<BlockPos> targets = new ArrayList<>();
    private final Set<BlockPos> hits = new HashSet<>();
    private int fired, timeLeft;
    public int clientTicks;

    public RangeConsoleBlockEntity(BlockPos pos, BlockState state) { super(Defense.CONSOLE_BE.get(), pos, state); }

    public static String describe(int tier) { return "hit " + tier + " target" + (tier > 1 ? "s" : "") + " with " + (tier + 1) + " missiles"; }
    public String summary() { return hits.size() + "/" + tier + " hit, " + fired + "/" + (tier + 1) + " missiles"; }
    public void cycleTier() { tier = tier % 3 + 1; sync(); }
    public static int certLevel(ServerPlayer p) {
        for (int t = 3; t >= 1; t--) if (Perks.get(p.server).has(p.getUUID(), "cert_missile_" + t)) return t;
        return 0;
    }

    public void start(ServerPlayer p) {
        int have = certLevel(p);
        if (tier > have + 1) { p.displayClientMessage(Component.literal("Pass tier " + (tier - 1) + " first (cert_missile_" + (tier - 1) + ")."), true); return; }
        List<BlockPos> t = Range.targetsNear(level, worldPosition, RANGE);
        if (t.size() < tier) { p.displayClientMessage(Component.literal("Tier " + tier + " needs " + tier + " range targets within " + RANGE + " blocks (found " + t.size() + ")."), true); return; }
        targets.clear(); targets.addAll(t); hits.clear();
        for (BlockPos tp : targets) if (level.getBlockEntity(tp) instanceof RangeTargetBlockEntity te) te.setHit(false);
        owner = p.getUUID(); fired = 0; timeLeft = TIME_LIMIT; running = true; status = 1;
        Range.ACTIVE.add(this);
        p.sendSystemMessage(Component.literal("Range hot. Tier " + tier + ": " + describe(tier) + ". " + t.size() + " targets in range. Fire when ready."));
        sync();
    }

    public void onImpact(Vec3 at, UUID shooter) {
        if (!running || !shooter.equals(owner)) return;
        fired++;
        ServerPlayer p = ((ServerLevel) level).getServer().getPlayerList().getPlayer(owner);
        for (BlockPos tp : targets) {
            if (hits.contains(tp) || !(level.getBlockEntity(tp) instanceof RangeTargetBlockEntity te)) continue;
            double r = te.kind().radius;
            if (Math.hypot(at.x - (tp.getX() + 0.5), at.z - (tp.getZ() + 0.5)) <= r && Math.abs(at.y - tp.getY()) < 14) {
                hits.add(tp); te.setHit(true);
                if (p != null) p.sendSystemMessage(Component.literal("HIT: " + te.kind().label + "  (" + hits.size() + "/" + tier + ")"));
            }
        }
        if (hits.size() >= tier) finish(true, null);
        else if (fired >= tier + 1) finish(false, "Out of missiles for this test.");
        else if (p != null) p.sendSystemMessage(Component.literal("Impact " + (hits.size() > 0 ? "" : "missed all targets. ") + summary()));
    }

    public void finish(boolean pass, String why) {
        running = false; Range.ACTIVE.remove(this); status = pass ? 2 : 3;
        ServerPlayer p = owner == null ? null : ((ServerLevel) level).getServer().getPlayerList().getPlayer(owner);
        if (pass && owner != null) {
            Perks.get(((ServerLevel) level).getServer()).add(owner, "cert_missile_" + tier);
            if (p != null) { Perks.sync(p); p.sendSystemMessage(Component.literal("TEST PASSED. Certification cert_missile_" + tier + " granted (" + summary() + ").")); }
            level.playSound(null, worldPosition, ModSounds.CONTRACT_WIN.get(), SoundSource.BLOCKS, 1f, 1f);
        } else if (p != null) p.sendSystemMessage(Component.literal("TEST FAILED. " + why));
        sync();
    }

    public static void serverTick(Level l, BlockPos pos, BlockState st, RangeConsoleBlockEntity be) {
        if (be.running) {
            Range.ACTIVE.add(be);
            if (--be.timeLeft <= 0) be.finish(false, "Time limit reached.");
        } else if (be.status == 1) { be.status = 0; be.sync(); }
        else if (be.status >= 2 && l.getGameTime() % 600 == 0) { be.status = 0; be.sync(); }
    }
    public static void clientTick(Level l, BlockPos pos, BlockState st, RangeConsoleBlockEntity be) { be.clientTicks++; }

    @Override public void setRemoved() { Range.ACTIVE.remove(this); super.setRemoved(); }
    private void sync() { setChanged(); if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3); }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putInt("tier", tier); t.putInt("status", running ? 1 : status); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); tier = Math.max(1, t.getInt("tier")); status = t.getInt("status"); running = false; }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = saveWithoutMetadata(r); t.putInt("status", running ? 1 : status); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
