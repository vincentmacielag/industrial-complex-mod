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
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public final class WallDisplayBE extends BlockEntity {
    public CompoundTag view = new CompoundTag();
    public WallDisplayBE(BlockPos p, BlockState s) { super(AirDefBlocks.WALL_BE.get(), p, s); }

    void serverTick(ServerLevel lv) {
        if ((lv.getGameTime() + worldPosition.asLong()) % 20 != 0) return;
        if (!lv.hasNearbyAlivePlayer(worldPosition.getX() + 0.5, worldPosition.getY() + 2, worldPosition.getZ() + 0.5, 48)) return;
        CompoundTag now = look(lv);
        if (now.equals(view)) return;
        view = now;
        lv.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    CompoundTag look(ServerLevel lv) {
        CompoundTag t = new CompoundTag();
        String holder = lv == lv.getServer().overworld() ? AirDefServer.holder(lv, worldPosition) : "";
        if (!AirDef.on()) t.putString("off", "Switched off on this server");
        else if (!net.indcomplex.power.PowerGrid.powered(lv, worldPosition)) t.putString("off", "");
        else if (holder.isEmpty()) t.putString("off", "Works on your own land only");
        if (t.contains("off")) return t;
        List<AirTypes.View> units = AirDefServer.units(lv.getServer(), holder);
        List<AirTypes.Contact> seen = AirDefServer.contacts(lv.getServer(), holder);
        int r = AirDef.DISH_RANGE;
        ListTag l = new ListTag();
        for (AirTypes.View v : units) {
            BlockPos at = BlockPos.of(v.pos());
            int dx = at.getX() - worldPosition.getX(), dz = at.getZ() - worldPosition.getZ();
            if (Math.max(Math.abs(dx), Math.abs(dz)) < 2000) r = Math.max(r, Math.max(Math.abs(dx), Math.abs(dz)) + AirMap.reach(v));
            CompoundTag c = new CompoundTag();
            c.putString("n", AirSpots.label(units, v)); c.putInt("s", v.state().ordinal()); c.putInt("m", v.mode().ordinal());
            c.putInt("r", v.rounds()); c.putInt("x", v.max()); c.putIntArray("d", new int[]{dx, dz}); c.putInt("f", Math.round(v.facing())); c.putInt("u", v.unit().ordinal());
            l.add(c);
        }
        t.put("units", l);
        long tick = lv.getServer().overworld().getGameTime();
        int[] dots = new int[seen.size() * 4];
        for (int i = 0; i < seen.size(); i++) {
            AirTypes.Contact c = seen.get(i);
            dots[4 * i] = (int) c.x() - worldPosition.getX(); dots[4 * i + 1] = (int) c.z() - worldPosition.getZ();
            dots[4 * i + 2] = c.side().ordinal() + (tick - c.seen() > 2 * AirDef.SWEEP_TICKS ? 8 : 0); dots[4 * i + 3] = Math.round(c.heading());
        }
        t.putIntArray("dots", dots);
        t.putInt("r", Math.min(1000, r));
        t.putBoolean("quiet", AirDefData.get(lv.getServer()).quiet.contains(holder));
        return t;
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); t.put("view", view); return t; }
    @Override public void handleUpdateTag(CompoundTag t, HolderLookup.Provider r) { view = t.getCompound("view"); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(net.minecraft.network.Connection c, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) { handleUpdateTag(pkt.getTag(), r); }
}
