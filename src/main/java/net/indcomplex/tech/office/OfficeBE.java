/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech.office;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/** Keeps the computer item that was set down, who set it down, and which company each player last looked at. */
public class OfficeBE extends BlockEntity {
    private ItemStack stack = ItemStack.EMPTY;
    UUID owner;
    String ownerName = "";
    /** Player id -> company id ("" = all together). Only a convenience: rights are looked up fresh every time. */
    private final CompoundTag picks = new CompoundTag();

    public OfficeBE(BlockPos pos, BlockState state) { super(TechOffice.BE.get(), pos, state); }

    ItemStack stack() { return stack; }

    void set(ItemStack s, UUID who, String name) {
        stack = s; owner = who; ownerName = name; setChanged();
    }

    /** Hands the stack over and forgets it, so it can only come back once. */
    ItemStack take() {
        ItemStack s = stack;
        stack = ItemStack.EMPTY; setChanged();
        return s;
    }

    String pick(UUID who) { return picks.getString(who.toString()); }
    void pick(UUID who, String bizId) { picks.putString(who.toString(), bizId); setChanged(); }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (!stack.isEmpty()) tag.put("item", stack.save(reg));
        if (owner != null) tag.putUUID("owner", owner);
        tag.putString("ownerName", ownerName);
        tag.put("picks", picks.copy());
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        stack = tag.contains("item") ? ItemStack.parseOptional(reg, tag.getCompound("item")) : ItemStack.EMPTY;
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        ownerName = tag.getString("ownerName");
        for (String k : picks.getAllKeys().toArray(new String[0])) picks.remove(k);
        picks.merge(tag.getCompound("picks"));
    }
}
