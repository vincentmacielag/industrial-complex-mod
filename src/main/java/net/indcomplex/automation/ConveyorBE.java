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
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;

/** Belt segment. Items are trays (up to 4 of one kind) moving 0..1 along the belt; the client simulates the same motion between syncs. */
public class ConveyorBE extends BlockEntity {
    public static final float SPEED = 0.06f, GAP = 0.27f;
    public static final int TRAY = 4;

    public static final class Entry {
        public ItemStack stack;
        public float pos;
        Entry(ItemStack s, float p) { stack = s; pos = p; }
    }

    public final List<Entry> items = new ArrayList<>();

    public ConveyorBE(BlockPos pos, BlockState state) { super(Automation.CONVEYOR_BE.get(), pos, state); }

    public Direction facing() { return getBlockState().getValue(ConveyorBlock.FACING); }
    public ConveyorBlock.Slope slope() { return getBlockState().getValue(ConveyorBlock.SLOPE); }

    public boolean free(float start) {
        if (items.size() >= 4) return false;
        for (Entry e : items) if (Math.abs(e.pos - start) < GAP) return false;
        return true;
    }

    /** Add up to one tray. Returns the leftover. */
    public ItemStack insert(ItemStack st, float start, boolean sim) {
        if (st.isEmpty() || !free(start)) return st;
        int n = Math.min(st.getCount(), TRAY);
        if (!sim) {
            items.add(new Entry(st.copyWithCount(n), start));
            items.sort((a, b) -> Float.compare(b.pos, a.pos));
            sync();
        }
        return st.getCount() == n ? ItemStack.EMPTY : st.copyWithCount(st.getCount() - n);
    }

    public void sync() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    // ---------------- ticking ----------------
    public static void tick(Level level, BlockPos pos, BlockState state, ConveyorBE be) {
        be.move();
        if (level.isClientSide) return;
        long t = level.getGameTime() + pos.hashCode();
        if (!be.items.isEmpty() && be.items.get(0).pos >= 0.999f && t % 4 == 0) be.output();
        if (t % 6 == 0 && be.free(0f)) be.pullBack();
        if (t % 5 == 0 && be.free(0.5f)) be.absorbEntities();
    }

    private void move() {
        for (int i = 0; i < items.size(); i++) {
            Entry e = items.get(i);
            float lim = i == 0 ? 1f : items.get(i - 1).pos - GAP;
            float np = Math.min(e.pos + SPEED, lim);
            if (np > e.pos) e.pos = np;
        }
    }

    private void output() {
        Entry e = items.get(0);
        Direction f = facing();
        BlockPos ahead = worldPosition.relative(f);
        List<BlockPos> targets = new ArrayList<>(2);
        ConveyorBlock.Slope sl = slope();
        if (sl == ConveyorBlock.Slope.UP) targets.add(ahead.above());
        else {
            targets.add(ahead);
            if (sl == ConveyorBlock.Slope.FLAT) {
                BlockState b = level.getBlockState(ahead.below());
                if (b.getBlock() instanceof ConveyorBlock && b.getValue(ConveyorBlock.SLOPE) == ConveyorBlock.Slope.DOWN) targets.add(ahead.below());
            }
        }
        boolean anyHandler = false;
        for (BlockPos t : targets) {
            IItemHandler h = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, t, f.getOpposite());
            if (h == null) continue;
            anyHandler = true;
            ItemStack rem = ItemHandlerHelper.insertItem(h, e.stack, false);
            if (rem.getCount() < e.stack.getCount()) {
                if (rem.isEmpty()) items.remove(0); else e.stack = rem;
                sync();
                return;
            }
        }
        if (!anyHandler) {
            BlockPos t0 = targets.get(0);
            if (level.getBlockState(t0).getCollisionShape(level, t0).isEmpty() && level.getBlockState(t0).getFluidState().isEmpty()) {
                Vec3 c = Vec3.atCenterOf(worldPosition).add(f.getStepX() * 0.62, -0.1 + (sl == ConveyorBlock.Slope.UP ? 1 : 0), f.getStepZ() * 0.62);
                ItemEntity ie = new ItemEntity(level, c.x, c.y, c.z, e.stack.copy(), f.getStepX() * 0.12, 0.08, f.getStepZ() * 0.12);
                ie.setPickUpDelay(25);
                level.addFreshEntity(ie);
                items.remove(0);
                sync();
            }
        }
    }

    private void pullBack() {
        Direction f = facing();
        BlockPos bp = worldPosition.relative(f.getOpposite());
        if (level.getBlockState(bp).getBlock() instanceof ConveyorBlock) return;
        IItemHandler h = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, bp, f);
        if (h == null) return;
        for (int s = 0; s < h.getSlots(); s++) {
            ItemStack ex = h.extractItem(s, TRAY, true);
            if (ex.isEmpty()) continue;
            ItemStack real = h.extractItem(s, ex.getCount(), false);
            if (real.isEmpty()) continue;
            items.add(new Entry(real, 0f));
            items.sort((a, b) -> Float.compare(b.pos, a.pos));
            sync();
            return;
        }
    }

    private void absorbEntities() {
        AABB box = new AABB(worldPosition).expandTowards(0, 0.45, 0).inflate(-0.05, 0, -0.05);
        Direction f = facing();
        for (ItemEntity ie : level.getEntitiesOfClass(ItemEntity.class, box)) {
            if (ie.getItem().isEmpty() || ie.hasPickUpDelay()) continue;
            double along = (ie.getX() - worldPosition.getX() - 0.5) * f.getStepX() + (ie.getZ() - worldPosition.getZ() - 0.5) * f.getStepZ();
            float start = (float) Math.max(0.05, Math.min(0.9, along + 0.5));
            if (!free(start)) continue;
            ItemStack rem = insert(ie.getItem(), start, false);
            if (rem.isEmpty()) ie.discard(); else ie.setItem(rem);
            return;
        }
    }

    // ---------------- capability ----------------
    public IItemHandler handlerFor(Direction side) {
        return new IItemHandler() {
            @Override public int getSlots() { return 1; }
            @Override public ItemStack getStackInSlot(int s) { return items.isEmpty() ? ItemStack.EMPTY : items.get(0).stack; }
            @Override public ItemStack insertItem(int s, ItemStack st, boolean sim) {
                Direction f = facing();
                if (side == f) return st;
                float start = side == null || side == f.getOpposite() ? 0f : 0.45f;
                return insert(st, start, sim);
            }
            @Override public ItemStack extractItem(int s, int amt, boolean sim) {
                if (items.isEmpty() || items.get(0).pos < 0.5f) return ItemStack.EMPTY;
                Entry e = items.get(0);
                int n = Math.min(amt, e.stack.getCount());
                ItemStack out = e.stack.copyWithCount(n);
                if (!sim) {
                    e.stack.shrink(n);
                    if (e.stack.isEmpty()) items.remove(0);
                    sync();
                }
                return out;
            }
            @Override public int getSlotLimit(int s) { return TRAY; }
            @Override public boolean isItemValid(int s, ItemStack st) { return true; }
        };
    }

    // ---------------- save / sync ----------------
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        ListTag l = new ListTag();
        for (Entry e : items) {
            CompoundTag c = new CompoundTag();
            c.put("s", e.stack.save(reg));
            c.putFloat("p", e.pos);
            l.add(c);
        }
        tag.put("items", l);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        items.clear();
        ListTag l = tag.getList("items", 10);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            ItemStack s = ItemStack.parse(reg, c.getCompound("s")).orElse(ItemStack.EMPTY);
            if (!s.isEmpty()) items.add(new Entry(s, c.getFloat("p")));
        }
        items.sort((a, b) -> Float.compare(b.pos, a.pos));
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg) { return saveWithoutMetadata(reg); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
