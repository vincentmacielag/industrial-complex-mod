/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.power.PowerGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class AirPropBE extends BlockEntity {
    /** synced: the screens are lit */
    public boolean lit;
    public AirPropBE(BlockPos p, BlockState s) { super(AirDefBlocks.PROP_BE.get(), p, s); }

    /** Stations only: every 2 s, each at its own tick, and only while somebody can see it. */
    void serverTick(ServerLevel lv) {
        if ((lv.getGameTime() + Math.floorMod(worldPosition.hashCode(), 40)) % 40 != 0) return;
        if (!lv.hasNearbyAlivePlayer(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, 64)) return;
        boolean now = AirDef.on() && PowerGrid.powered(lv, worldPosition);
        if (now == lit) return;
        lit = now;
        lv.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); t.putBoolean("lit", lit); return t; }
    @Override public void handleUpdateTag(CompoundTag t, HolderLookup.Provider r) { lit = t.getBoolean("lit"); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection c, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) { handleUpdateTag(pkt.getTag(), r); }
}
