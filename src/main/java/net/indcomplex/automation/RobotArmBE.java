/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** Robot arm: pick a stack from the source, swing, place it in the target. One cycle = 64 ticks. */
public class RobotArmBE extends BlockEntity {
    public static final int CYCLE = 64, GRAB_T = 16, PLACE_T = 46;
    public static final double REACH = 4.2;

    public BlockPos src, tgt;
    public ItemStack filter = ItemStack.EMPTY;
    public ItemStack held = ItemStack.EMPTY;
    /** Ticks into the current cycle, -1 = idle. Ticked on both sides, resynced by the server. */
    public int t = -1;
    private int idleCd, pendSlot, pendCount;

    public RobotArmBE(BlockPos pos, BlockState state) { super(Automation.ARM_BE.get(), pos, state); }

    public void sync() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, RobotArmBE be) {
        if (level.isClientSide) {
            if (be.t >= 0 && ++be.t >= CYCLE) be.t = -1;
            return;
        }
        if (be.t < 0) {
            if (!be.held.isEmpty()) { if (--be.idleCd <= 0) { be.idleCd = 12; be.place(); } return; }
            if (--be.idleCd <= 0) { be.idleCd = 12; be.tryStart(); }
            return;
        }
        be.t++;
        if (be.t == GRAB_T) be.grab();
        else if (be.t == PLACE_T) be.place();
        if (be.t >= CYCLE) { be.t = -1; be.idleCd = 0; be.sync(); }
    }

    private boolean matches(ItemStack s) { return filter.isEmpty() || ItemStack.isSameItemSameComponents(filter, s); }

    private void tryStart() {
        if (src == null || tgt == null || !net.indcomplex.core.ChunkGate.has(level, src) || !net.indcomplex.core.ChunkGate.has(level, tgt)) return;
        IItemHandler sh = Links.handler(level, src), th = Links.handler(level, tgt);
        if (sh == null || th == null) return;
        for (int s = 0; s < sh.getSlots(); s++) {
            ItemStack sim = sh.extractItem(s, 64, true);
            if (sim.isEmpty() || !matches(sim)) continue;
            ItemStack rem = ItemHandlerHelper.insertItem(th, sim.copy(), true);
            int moved = sim.getCount() - rem.getCount();
            if (moved <= 0) continue;
            pendSlot = s; pendCount = moved;
            t = 0;
            sync();
            return;
        }
    }

    private void grab() {
        IItemHandler sh = Links.handler(level, src);
        ItemStack got = sh == null ? ItemStack.EMPTY : sh.extractItem(pendSlot, pendCount, false);
        if (got.isEmpty()) { t = CYCLE - 1; sync(); return; }
        held = got;
        level.playSound(null, worldPosition, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.35f, 1.6f);
        sync();
    }

    private void place() {
        if (held.isEmpty()) return;
        IItemHandler th = Links.handler(level, tgt);
        ItemStack rem = th == null ? held : ItemHandlerHelper.insertItem(th, held, false);
        if (!rem.isEmpty()) {
            IItemHandler sh = Links.handler(level, src);
            if (sh != null) rem = ItemHandlerHelper.insertItem(sh, rem, false);
        }
        if (!rem.isEmpty()) {   // no room on either side: keep it in the gripper and try again
            if (rem.getCount() != held.getCount()) { held = rem; sync(); }
            return;
        }
        held = ItemStack.EMPTY;
        level.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.3f, 1.8f);
        sync();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (src != null) tag.putLong("src", src.asLong());
        if (tgt != null) tag.putLong("tgt", tgt.asLong());
        if (!filter.isEmpty()) tag.put("filter", filter.save(reg));
        if (!held.isEmpty()) tag.put("held", held.save(reg));
        tag.putInt("t", t);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        src = tag.contains("src") ? BlockPos.of(tag.getLong("src")) : null;
        tgt = tag.contains("tgt") ? BlockPos.of(tag.getLong("tgt")) : null;
        filter = tag.contains("filter") ? ItemStack.parse(reg, tag.getCompound("filter")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        held = tag.contains("held") ? ItemStack.parse(reg, tag.getCompound("held")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        t = tag.getInt("t");
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg) { return saveWithoutMetadata(reg); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
