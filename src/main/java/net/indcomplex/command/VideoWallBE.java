/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.command;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.power.PowerGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which console a panel shows, and (only in the bottom left panel of a picture) what to draw. The picture is worked out every two
 * seconds and only while somebody is near; it is sent only when it changed. It is never saved.
 */
public class VideoWallBE extends BlockEntity {
    public BlockPos console;
    public CompoundTag view = new CompoundTag();

    public VideoWallBE(BlockPos pos, BlockState state) { super(Command.WALL_BE.get(), pos, state); }

    public static Direction right(BlockState s) { return s.getValue(VideoWallBlock.FACING).getOpposite().getClockWise(); }

    private boolean same(BlockGetter l, BlockPos p, Direction facing) {
        BlockState s = l.getBlockState(p);
        return s.getBlock() instanceof VideoWallBlock && s.getValue(VideoWallBlock.FACING) == facing
                && l.getBlockEntity(p) instanceof VideoWallBE o && java.util.Objects.equals(o.console, console);
    }

    /** {width, height} of the picture this panel draws, or null when another panel draws over it. */
    public int[] picture() {
        if (level == null || !(getBlockState().getBlock() instanceof VideoWallBlock)) return null;
        Direction facing = getBlockState().getValue(VideoWallBlock.FACING), right = right(getBlockState());
        if (same(level, worldPosition.relative(right.getOpposite()), facing) || same(level, worldPosition.below(), facing)) return null;
        int w = 1, h = 1;
        while (w < VideoWallBlock.MAX_W && same(level, worldPosition.relative(right, w), facing)) w++;
        rows:
        while (h < VideoWallBlock.MAX_H) {
            for (int i = 0; i < w; i++) if (!same(level, worldPosition.above(h).relative(right, i), facing)) break rows;
            h++;
        }
        return new int[]{w, h};
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, VideoWallBE be) {
        if (!(level instanceof ServerLevel lv) || (lv.getGameTime() + pos.asLong()) % 40 != 0) return;
        if (!lv.hasNearbyAlivePlayer(pos.getX(), pos.getY(), pos.getZ(), 48) || be.picture() == null) return;
        CompoundTag now = Command.on() ? be.look(lv) : off(new CompoundTag(), "Switched off on this server");
        if (now.equals(be.view)) return;
        be.view = now;
        lv.sendBlockUpdated(pos, state, state, 2);
    }

    CompoundTag look(ServerLevel lv) {
        CompoundTag t = new CompoundTag();
        if (console == null) return off(t, "Not set to a console");
        if (!ChunkGate.has(lv, console)) return off(t, "Console not loaded");
        if (!(lv.getBlockEntity(console) instanceof CommandConsoleBE be)) return off(t, "No console");
        Site site = Site.of(lv, console, be.owner);
        if (site.claim == null) return off(t, "The console has to stand on your own land");
        if (!site.contains(worldPosition)) return off(t, "Not on the console's site");
        if (!CommandServer.powered(site) || !PowerGrid.powered(lv, worldPosition)) return off(t, "No power");
        ListTag lines = new ListTag();
        int busy = 0, machines = 0, running = 0, open = 0;
        for (ProductionMachineBlockEntity m : site.blockEntities(ProductionMachineBlockEntity.class)) { machines++; if (m.running()) busy++; }
        for (GeneratorBE g : site.blockEntities(GeneratorBE.class)) if (g.running) running++;
        for (var o : CommandStatus.ordersOf(site, site.claim.company() ? null : site.owner)) if (!o.state.over()) open++;
        CommandData.Post post = CommandData.get(lv.getServer()).find(lv, console);
        lines.add(StringTag.valueOf("Power: " + running + " generators" + (PowerGrid.townPowered(lv, console) ? " and town power" : "")));
        lines.add(StringTag.valueOf("Machines: " + busy + " of " + machines + " working"));
        if (!site.claim.company()) lines.add(StringTag.valueOf("Open orders: " + open));
        lines.add(StringTag.valueOf("Guards here: " + CommandStatus.guardSpots(site).size()));
        lines.add(StringTag.valueOf("Sentries and guns: " + CommandStatus.devicesOf(site).size()));
        t.putString("title", site.name());
        t.putBoolean("locked", post != null && post.locked);
        t.put("lines", lines);
        t.put("map", CommandMap.build(site));
        return t;
    }
    private static CompoundTag off(CompoundTag t, String why) { t.putString("off", why); return t; }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (console != null) tag.putLong("console", console.asLong());
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        console = tag.contains("console") ? BlockPos.of(tag.getLong("console")) : null;
        if (tag.contains("view")) view = tag.getCompound("view");
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag t = saveWithoutMetadata(reg);
        t.put("view", view);
        return t;
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
