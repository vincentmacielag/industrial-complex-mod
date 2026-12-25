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

/** Turns crude barrels into fuel (or jet fuel) barrels: 1 : 1, 20 s per barrel (30 s for jet). Pulls crude from / pushes product into touching tanks. */
public class RefineryBlockEntity extends MultiblockBlockEntity implements net.indcomplex.machine.KeepsMaterial {
    public static final int IN_CAP = 32, OUT_CAP = 64;
    public int crude, fuel, jetOut, progress;
    public boolean jet, running;
    private int timer;
    private List<BlockPos> nb;
    public float speed, phase;

    public RefineryBlockEntity(BlockPos pos, BlockState state) { super(Oil.REF_BE.get(), pos, state); }
    public int cycle() { return jet ? 600 : 400; }

    /** the barrels inside; a second call gives nothing */
    @Override public java.util.List<net.minecraft.world.item.ItemStack> takeContents() {
        java.util.List<net.minecraft.world.item.ItemStack> out = new java.util.ArrayList<>();
        stacks(out, Oil.CRUDE_ITEM.get(), crude); stacks(out, Oil.FUEL_ITEM.get(), fuel); stacks(out, Oil.JET_ITEM.get(), jetOut);
        crude = 0; fuel = 0; jetOut = 0; progress = 0;
        if (!out.isEmpty()) setChanged();
        return out;
    }
    private static void stacks(java.util.List<net.minecraft.world.item.ItemStack> to, net.minecraft.world.item.Item it, int n) {
        for (int max = new net.minecraft.world.item.ItemStack(it).getMaxStackSize(); n > 0; n -= max) to.add(new net.minecraft.world.item.ItemStack(it, Math.min(n, max)));
    }

    @Override public boolean animActive() { return running; }
    @Override public float animProgress(float pt) { return progress / (float) cycle(); }

    public static void clientTick(Level level, BlockPos pos, BlockState state, RefineryBlockEntity be) {
        be.clientTicks++;
        be.speed += ((be.running ? 1f : 0f) - be.speed) * 0.03f;
        be.phase += be.speed;
        if (be.running) net.indcomplex.client.machine.MachineEffects.clientTick(be);
        net.indcomplex.client.oil.OilClient.refineryFx(level, be);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RefineryBlockEntity be) {
        if (be.nb == null) be.nb = Barrels.around(pos, be.facing(), MachineType.REFINERY);
        boolean was = be.running; int c0 = be.crude, f0 = be.fuel, j0 = be.jetOut;
        be.timer++;
        if (be.timer % 20 == 0) {
            if (be.crude < IN_CAP) be.crude += Barrels.pull(level, be.nb, Barrels.Kind.CRUDE, IN_CAP - be.crude);
            if (be.fuel > 0) be.fuel -= Barrels.push(level, be.nb, Barrels.Kind.FUEL, be.fuel);
            if (be.jetOut > 0) be.jetOut -= Barrels.push(level, be.nb, Barrels.Kind.JET, be.jetOut);
        }
        int outRoom = be.jet ? OUT_CAP - be.jetOut : OUT_CAP - be.fuel;
        be.running = be.crude > 0 && outRoom > 0;
        if (be.running && ++be.progress >= be.cycle()) {
            be.progress = 0; be.crude--;
            if (be.jet) be.jetOut++; else be.fuel++;
        }
        if (!be.running && be.progress > 0 && be.crude == 0) be.progress = 0;
        if (was != be.running || c0 != be.crude || f0 != be.fuel || j0 != be.jetOut) be.sync();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("crude", crude); tag.putInt("fuel", fuel); tag.putInt("jetOut", jetOut); tag.putInt("progress", progress);
        tag.putBoolean("jet", jet); tag.putBoolean("running", running);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        crude = tag.getInt("crude"); fuel = tag.getInt("fuel"); jetOut = tag.getInt("jetOut"); progress = tag.getInt("progress");
        jet = tag.getBoolean("jet"); running = tag.getBoolean("running");
    }
}
