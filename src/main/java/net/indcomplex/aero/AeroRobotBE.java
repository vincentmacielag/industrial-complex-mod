/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aero;

import net.indcomplex.machine.MachineType.Kind;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The robot's state: which machine it works on, whether it is working right now (the arm animates) and whether it starts idle jobs by itself. */
public class AeroRobotBE extends BlockEntity {
    public boolean auto = true, active;
    public BlockPos target;
    public int clientTicks;
    private long lastScan;

    public AeroRobotBE(BlockPos pos, BlockState state) { super(AeroRobots.BE.get(), pos, state); }
    public boolean welding() { return getBlockState().getBlock() instanceof AeroRobotBlock b && b.welding; }
    void sync() { setChanged(); if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3); }

    public static void tick(Level l, BlockPos p, BlockState s, AeroRobotBE be) {
        if (l.isClientSide) { be.clientTicks++; return; }
        long now = l.getGameTime();
        if ((now + p.hashCode()) % 20 != 0) return;
        if (be.target == null || now - be.lastScan > 200 || !(l.getBlockEntity(be.target) instanceof ProductionMachineBlockEntity)) { be.target = be.find(l); be.lastScan = now; }
        boolean act = false;
        if (be.target != null && l.getBlockEntity(be.target) instanceof ProductionMachineBlockEntity m) {
            Kind k = m.machineType().kind;
            boolean ok = be.welding() ? AeroBoost.weldWork(k) : AeroBoost.techWork(k);
            if (ok) {
                long[] r = AeroBoost.ROBOTS.computeIfAbsent(be.target.asLong(), x -> new long[]{-1000, -1000});
                r[be.welding() ? 0 : 1] = now;
                if (be.auto && !m.running() && m.job() != null && m.status() == ProductionMachineBlockEntity.Status.IDLE) m.remoteRun(m.job().id(), -1);
                act = m.running() && m.inProcess();
            }
        }
        if (act != be.active) { be.active = act; be.sync(); }
    }

    private BlockPos find(Level l) {
        BlockPos best = null; double bd = 1e9;
        for (BlockPos q : BlockPos.betweenClosed(worldPosition.offset(-7, -3, -7), worldPosition.offset(7, 6, 7))) {
            if (!(l.getBlockState(q).getBlock() instanceof MultiblockControllerBlock)) continue;
            if (!(l.getBlockEntity(q) instanceof ProductionMachineBlockEntity m)) continue;
            Kind k = m.machineType().kind;
            if (!(welding() ? AeroBoost.weldWork(k) : AeroBoost.techWork(k))) continue;
            double d = q.distSqr(worldPosition);
            if (d < bd) { bd = d; best = q.immutable(); }
        }
        return best;
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putBoolean("auto", auto); t.putBoolean("active", active); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); auto = !t.contains("auto") || t.getBoolean("auto"); active = t.getBoolean("active"); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); saveAdditional(t, r); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
