/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.garrison;

import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.*;

/** Ammo counted by item type, up to {@link #CAPACITY} items. Ammo runners take from here; hoppers and pipes can feed it. */
public class AmmoDumpBE extends BlockEntity implements CompoundDevice {
    public static final int CAPACITY = 20000;
    public final Map<Item, Integer> stock = new LinkedHashMap<>();
    private UUID owner;
    private String link = "";

    public AmmoDumpBE(BlockPos p, BlockState st) { super(Garrison.DUMP_BE.get(), p, st); }

    public static boolean isAmmo(ItemStack s) {
        if (s.isEmpty() || !s.getComponentsPatch().isEmpty()) return false;
        String n = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        return n.contains("ammo") || n.endsWith("_shell") || n.endsWith("_shells") || n.endsWith("_rocket") || n.endsWith("_missile") || n.endsWith("_round");
    }
    public int total() { int n = 0; for (int v : stock.values()) n += v; return n; }
    public int put(Item it, int n) {
        int k = Math.max(0, Math.min(n, CAPACITY - total()));
        if (k > 0) { stock.merge(it, k, Integer::sum); setChanged(); }
        return k;
    }
    public int take(Item it, int n) {
        int have = stock.getOrDefault(it, 0), k = Math.max(0, Math.min(n, have));
        if (k > 0) { if (have == k) stock.remove(it); else stock.put(it, have - k); setChanged(); }
        return k;
    }

    public void setOwner(UUID o) { owner = o; setChanged(); }
    public boolean mayUse(ServerPlayer p) {
        return p.getUUID().equals(owner) || (level instanceof ServerLevel sl && owner != null && Compounds.ownTerritory(sl, worldPosition, p.getUUID())) || p.hasPermissions(2) || net.indcomplex.property.CompanyLand.member(level, worldPosition, p.getUUID());
    }

    // ---- CompoundDevice
    @Override public UUID owner() { return owner; }
    @Override public ServerLevel deviceLevel() { return (ServerLevel) level; }
    @Override public BlockPos devicePos() { return worldPosition; }
    @Override public String kind() { return "ammo_dump"; }
    @Override public String linkId() { return link; }
    @Override public void setLinkId(String id) { link = id == null ? "" : id; setChanged(); }
    @Override public int defenseValue() { return 0; }

    @Override public void onLoad() { super.onLoad(); if (level instanceof ServerLevel) Compounds.register(this); }
    @Override public void setRemoved() { if (level instanceof ServerLevel) Compounds.unregister(this); super.setRemoved(); }
    @Override public void onChunkUnloaded() { if (level instanceof ServerLevel) Compounds.unregister(this); super.onChunkUnloaded(); }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.saveAdditional(t, reg);
        if (owner != null) t.putUUID("Owner", owner);
        t.putString("Link", link);
        CompoundTag s = new CompoundTag(); stock.forEach((k, v) -> s.putInt(BuiltInRegistries.ITEM.getKey(k).toString(), v)); t.put("Stock", s);
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.loadAdditional(t, reg);
        owner = t.hasUUID("Owner") ? t.getUUID("Owner") : null;
        link = t.getString("Link");
        stock.clear();
        CompoundTag s = t.getCompound("Stock");
        for (String k : s.getAllKeys()) { Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(k)); if (it != Items.AIR) stock.put(it, s.getInt(k)); }
    }

    /** Insert-only view for hoppers and pipes. */
    public IItemHandler input() {
        return new IItemHandler() {
            @Override public int getSlots() { return 1; }
            @Override public ItemStack getStackInSlot(int i) { return ItemStack.EMPTY; }
            @Override public ItemStack insertItem(int i, ItemStack s, boolean sim) {
                if (!isAmmo(s)) return s;
                int k = Math.max(0, Math.min(s.getCount(), CAPACITY - total()));
                if (!sim) put(s.getItem(), k);
                return k == s.getCount() ? ItemStack.EMPTY : s.copyWithCount(s.getCount() - k);
            }
            @Override public ItemStack extractItem(int i, int n, boolean sim) { return ItemStack.EMPTY; }
            @Override public int getSlotLimit(int i) { return 64; }
            @Override public boolean isItemValid(int i, ItemStack s) { return isAmmo(s); }
        };
    }
}
