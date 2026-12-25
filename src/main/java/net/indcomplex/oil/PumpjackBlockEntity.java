/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Pumps crude out of an oil deposit into an internal tank (16 barrels) and pushes it into touching storage tanks / chests. */
public class PumpjackBlockEntity extends MultiblockBlockEntity {
    public static final int MAX_BUF = 16, STROKE_TICKS = 100;
    public int buf, progress;
    public boolean running, npc;
    public double rich;
    private int timer;
    private List<BlockPos> nb;
    /** client: stroke phase 0..1, advanced while running (smooth start/stop) */
    public float phase, lastPhase, speed;

    public PumpjackBlockEntity(BlockPos pos, BlockState state) { super(Oil.PUMP_BE.get(), pos, state); }

    @Override public boolean animActive() { return running; }
    @Override public float animProgress(float pt) { return lastPhase + (phase - lastPhase) * pt; }
    public float stroke(float pt) { float p = lastPhase + (phase - lastPhase) * pt; return p - (float) Math.floor(p); }

    public int ticksPerBarrel() { return ticksPerBarrel(rich); }
    public static int ticksPerBarrel(double rich) { return (int) (700 / (0.35 + rich * 1.65)); }
    /** on a sold oil plot: the site collects the oil (not saved, looked up again) */
    private boolean onSite;
    private boolean siteRoom;
    private void lookForSite() {
        onSite = level instanceof net.minecraft.server.level.ServerLevel lv && net.indcomplex.oil.site.OilLand.feeds(lv, worldPosition);
        siteRoom = onSite && net.indcomplex.oil.site.OilLand.room((net.minecraft.server.level.ServerLevel) level, this);
    }

    public void refreshRich() { if (level != null) rich = OilField.richnessAt(level, worldPosition.getX(), worldPosition.getZ()); }

    public static void clientTick(Level level, BlockPos pos, BlockState state, PumpjackBlockEntity be) {
        be.clientTicks++;
        be.lastPhase = be.phase;
        be.speed += ((be.running ? 1f : 0f) - be.speed) * 0.04f;       // spin up / coast down
        if (be.speed > 0.01f) be.phase += be.speed / STROKE_TICKS;
        if (be.running) net.indcomplex.client.machine.MachineEffects.clientTick(be);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PumpjackBlockEntity be) {
        if (be.nb == null) { be.nb = Barrels.around(pos, be.facing(), MachineType.PUMPJACK); be.refreshRich(); }
        boolean was = be.running; int wasBuf = be.buf;
        if (!be.npc && be.timer % 200 == 0) be.lookForSite();
        if (!be.npc && be.onSite) {
            be.timer++;
            boolean run = be.rich >= 0.2 && be.siteRoom;
            if (run != be.running || wasBuf != be.buf) { be.running = run; be.sync(); }
            return;
        }
        if (be.npc) be.running = true;
        else {
            if (++be.timer % 200 == 0) be.refreshRich();
            be.running = be.rich >= 0.2 && be.buf < MAX_BUF;
            if (be.running && ++be.progress >= be.ticksPerBarrel()) { be.progress = 0; be.buf++; }
            if (be.buf > 0 && be.timer % 40 == 0) be.buf -= Barrels.push(level, be.nb, Barrels.Kind.CRUDE, be.buf);
        }
        if (was != be.running || wasBuf != be.buf) be.sync();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("buf", buf); tag.putInt("progress", progress); tag.putBoolean("running", running); tag.putBoolean("npc", npc);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        buf = tag.getInt("buf"); progress = tag.getInt("progress"); running = tag.getBoolean("running"); npc = tag.getBoolean("npc");
    }
}
