/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.indcomplex.material.Metal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Base for every multi-block controller block entity (production machines, launchers, launch pads...). */
public abstract class MultiblockBlockEntity extends BlockEntity {
    /** Client-side tick counter for animation. */
    public int clientTicks;

    protected MultiblockBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    public MachineType machineType() { return ((MultiblockControllerBlock) getBlockState().getBlock()).type; }
    public Direction facing() { return getBlockState().getValue(MultiblockControllerBlock.FACING); }

    /** Is the machine visibly working (spindle on, laser firing, arm moving)? */
    public abstract boolean animActive();
    /** Cycle progress 0..1 (client-interpolated). */
    public abstract float animProgress(float partialTick);
    /** Material being worked, for stock color and chips. May be null. */
    public Metal animMetal() { return null; }
    /** Seconds of animation time. */
    public float animTime(float partialTick) { return (clientTicks + partialTick) / 20f; }

    public void sync() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    private long listPaid;
    public void setListPaid(long v) { listPaid = v; sync(); }
    public long listPaid() { return listPaid; }

    @Override protected void applyImplicitComponents(DataComponentInput in) {
        super.applyImplicitComponents(in);
        listPaid = in.getOrDefault(ListPaid.LIST_PAID.get(), 0L);
    }
    @Override protected void collectImplicitComponents(net.minecraft.core.component.DataComponentMap.Builder b) {
        super.collectImplicitComponents(b);
        if (listPaid > 0) b.set(ListPaid.LIST_PAID.get(), listPaid);
    }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (listPaid > 0) tag.putLong("listPaid", listPaid);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        listPaid = tag.getLong("listPaid");
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg) { return saveWithoutMetadata(reg); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
