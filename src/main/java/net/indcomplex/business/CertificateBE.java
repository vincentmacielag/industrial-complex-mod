/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.business;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class CertificateBE extends BlockEntity {
    public String bizName = "";
    public String icon = "", type = "";
    public int color, color2;
    public CertificateBE(BlockPos pos, BlockState st) { super(Business.CERT_BE.get(), pos, st); }
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); write(t); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); bizName = t.getString("bizname"); icon = t.getString("icon"); type = t.getString("type"); color = t.getInt("col"); color2 = t.getInt("col2"); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); write(t); return t; }
    private void write(CompoundTag t) {
        t.putString("bizname", bizName);
        if (!icon.isEmpty()) { t.putString("icon", icon); t.putString("type", type); t.putInt("col", color); t.putInt("col2", color2); }
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
