/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class AirUnitBE extends BlockEntity {
    /** loaded canisters; bit order = canister order, so the emptied one is the one that fired */
    public int canisters;
    /** degrees the launcher box / array looks at; the renderer eases toward it */
    public float aimYaw, aimPitch;
    public AirTypes.State state = AirTypes.State.ASLEEP;
    /** counts up with every launch: a change starts the flash and smoke */
    public int fired;
    /** client only: ticks since the last launch */
    public int since = 1000;
    /** 043: optional owning nation id for military/naval base air defense on unclaimed land */
    public String nation = "";
    private boolean seen;
    /** 043 defense_industry: preserved across place -> save -> load -> break */
    public String defenseOrigin = "";

    public AirUnitBE(BlockPos p, BlockState s) { super(AirDefBlocks.UNIT_BE.get(), p, s); }

    /** Client: the launch clock. Server: a unit without a record (put there by a tool, or an older save) signs itself on. The rest is AirDefServer. */
    void tick() {
        if (level == null) return;
        if (level.isClientSide) { if (since < 1000) since++; return; }
        if (level.getGameTime() % 20 == 3 && getBlockState().getBlock() instanceof AirBigBlock b && b.what.unit() != null)
            AirDefServer.added((net.minecraft.server.level.ServerLevel) level, worldPosition, b.what.unit());
    }

    /** Server: as many canisters full as rounds are loaded. The highest full one fires first. */
    void show(int rounds, AirTypes.State now, float yaw, float pitch) {
        int c = canisters;
        while (Integer.bitCount(c) > rounds) c &= ~Integer.highestOneBit(c);
        while (Integer.bitCount(c) < rounds) c |= Integer.lowestOneBit(~c);
        if (c == canisters && now == state && Math.abs(yaw - aimYaw) < 0.5f && Math.abs(pitch - aimPitch) < 0.5f) return;
        canisters = c; state = now; aimYaw = yaw; aimPitch = pitch;
        sync();
    }

    /** Server: changed fields go to everybody who sees the block. Call only when something changed. */
    void sync() { setChanged(); if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2); }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (!defenseOrigin.isEmpty()) t.putString(net.indcomplex.defense.industry.DefenseOrigin.NBT_ORIGIN, defenseOrigin);
        if (nation != null && !nation.isEmpty()) t.putString("nation", nation);
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        defenseOrigin = t.getString(net.indcomplex.defense.industry.DefenseOrigin.NBT_ORIGIN);
        nation = t.getString("nation");
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag t = new CompoundTag();
        t.putInt("c", canisters); t.putFloat("y", aimYaw); t.putFloat("p", aimPitch); t.putInt("s", state.ordinal()); t.putInt("f", fired);
        if (nation != null && !nation.isEmpty()) t.putString("n", nation);
        return t;
    }
    @Override public void handleUpdateTag(CompoundTag t, HolderLookup.Provider r) {
        canisters = t.getInt("c"); aimYaw = t.getFloat("y"); aimPitch = t.getFloat("p"); state = AirTypes.at(AirTypes.State.values(), t.getInt("s"));
        if (seen && t.getInt("f") != fired) since = 0;
        seen = true;
        fired = t.getInt("f");
        nation = t.getString("n");
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(net.minecraft.network.Connection c, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) { handleUpdateTag(pkt.getTag(), r); }
}
