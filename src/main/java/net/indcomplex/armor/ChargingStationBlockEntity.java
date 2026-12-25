/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.armor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class ChargingStationBlockEntity extends BlockEntity {
    public static final int RATE = 30; // energy per tick
    private ItemStack slot = ItemStack.EMPTY;

    public ChargingStationBlockEntity(BlockPos pos, BlockState state) { super(Armor.STATION_BE.get(), pos, state); }

    public static boolean chargeable(ItemStack s) { return s.getItem() instanceof PowerCellItem || s.getItem() instanceof ExoChestItem; }
    public ItemStack slot() { return slot; }
    public void setSlot(ItemStack s) { slot = s; setChanged(); refreshState(false); }
    public ItemStack takeSlot() { ItemStack s = slot; slot = ItemStack.EMPTY; setChanged(); refreshState(false); return s; }

    private void refreshState(boolean charging) {
        if (level == null) return;
        int v = slot.isEmpty() ? 0 : charging ? 2 : 1;
        BlockState st = getBlockState();
        if (st.getValue(ChargingStationBlock.CELL) != v) level.setBlock(worldPosition, st.setValue(ChargingStationBlock.CELL, v), 3);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, ChargingStationBlockEntity be) {
        if (be.slot.isEmpty()) return;
        int e = Armor.energy(be.slot);
        boolean charging = e < Armor.MAX_ENERGY;
        if (charging) {
            Armor.setEnergy(be.slot, e + RATE);
            be.setChanged();
            if (level instanceof ServerLevel sl && level.getGameTime() % 10 == 0)
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 3, 0.2, 0.2, 0.2, 0.05);
            if (level.getGameTime() % 40 == 0) level.playSound(null, pos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.35f, 1.9f);
            if (Armor.energy(be.slot) >= Armor.MAX_ENERGY) level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.8f, 1.2f);
        }
        be.refreshState(charging);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (!slot.isEmpty()) tag.put("item", slot.save(reg));
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        slot = tag.contains("item") ? ItemStack.parse(reg, tag.getCompound("item")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
    }
}
