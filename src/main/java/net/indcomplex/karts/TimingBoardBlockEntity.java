/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** Holds the lines written on the board; the records themselves live in {@link TrackData}. */
public class TimingBoardBlockEntity extends BlockEntity {
    public List<String> lines = new ArrayList<>(List.of("LAP RECORDS", "No gates yet"));

    public TimingBoardBlockEntity(BlockPos p, BlockState s) { super(Karts.BOARD_BE.get(), p, s); }

    static List<String> lines(TrackData.Track t, int perVehicle) {
        List<String> out = new ArrayList<>();
        out.add("LAP RECORDS");
        if (t == null || t.gates.size() < 2) {
            out.add(t == null || t.gates.isEmpty() ? "No gates yet" : "Add a checkpoint");
            return out;
        }
        if (t.best.isEmpty()) out.add("No laps yet");
        for (var e : t.best.entrySet()) {
            String vehicle = BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey())).getName(net.minecraft.world.item.ItemStack.EMPTY).getString();
            out.add(vehicle);
            int i = 1;
            for (TrackData.Rec r : e.getValue()) {
                if (i > perVehicle) break;
                out.add(i++ + ". " + r.name() + "  " + LapRules.time(r.millis()));
            }
        }
        return out;
    }

    /** rewrite the board of this track, if it is loaded */
    static void refresh(MinecraftServer server, TrackData.Track t) {
        ServerLevel l = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.dim)));
        if (l != null && l.isLoaded(t.board) && l.getBlockEntity(t.board) instanceof TimingBoardBlockEntity be) be.show(lines(t, 5));
    }

    private void show(List<String> l) {
        lines = l;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    private ListTag write() {
        ListTag list = new ListTag();
        for (String s : lines) list.add(StringTag.valueOf(s));
        return list;
    }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) { super.saveAdditional(tag, reg); tag.put("lines", write()); }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        if (!tag.contains("lines")) return;
        List<String> l = new ArrayList<>();
        for (Tag t : tag.getList("lines", Tag.TAG_STRING)) l.add(t.getAsString());
        lines = l;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg) { CompoundTag t = new CompoundTag(); t.put("lines", write()); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
