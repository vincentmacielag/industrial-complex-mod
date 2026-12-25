/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.cargo.CargoData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

public class MineDeskBE extends RandomizableContainerBlockEntity {
    private NonNullList<ItemStack> items = NonNullList.withSize(54, ItemStack.EMPTY);
    public String siteId = "", padId = "";
    private final List<UUID> miners = new ArrayList<>();
    private int robots, robotDays;
    private boolean moved;

    public MineDeskBE(BlockPos pos, BlockState state) { super(Mining.DESK_BE.get(), pos, state); }
    @Override protected Component getDefaultName() { return Component.translatable("container.indcomplex.mine_desk"); }
    @Override protected NonNullList<ItemStack> getItems() {
        OreData.Plot p = moved ? plot() : null;
        return p == null ? items : p.rack;
    }
    @Override protected void setItems(NonNullList<ItemStack> l) { items = l; }
    @Override public int getContainerSize() { return 54; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) { return ChestMenu.sixRows(id, inv, this); }
    @Override public void setChanged() {
        super.setChanged();
        if (level instanceof ServerLevel sl) OreData.get(sl.getServer()).setDirty();
    }
    /** What this block itself holds (not the plot's rack): the only thing that may drop if the desk is broken. */
    NonNullList<ItemStack> ownItems() { return items; }

    private OreData.Plot plot() {
        Claim c = claim();
        return c == null || c.owner == null ? null : OreData.get(((ServerLevel) level).getServer()).plots.get(c.key);
    }

    /** The claim this desk sits on (null if none registered). */
    Claim claim() {
        if (!(level instanceof ServerLevel sl)) return null;
        Claim c = PropertyData.get(sl.getServer().overworld()).claimAt(worldPosition.getX(), worldPosition.getZ());
        return OreWork.mineClaim(c) ? c : null;
    }

    /** null = the player may open the desk, else the reason. */
    String access(Player p) {
        Claim c = claim();
        if (c == null) return "This desk belongs to no claim.";
        if (c.owner == null) return "This claim is for sale: $" + c.price + " (Tablet > Property).";
        if (!c.isMember(p.getUUID())) return "This claim belongs to " + c.ownerLabel() + ".";
        return null;
    }

    void serverTick(ServerLevel sl) {
        if (moved || !OreApi.on() || sl.getGameTime() % 100 != 11) return;
        Claim c = claim();
        if (c != null && c.owner != null) migrate(OreWork.record(sl.getServer(), c));
    }

    /** An old desk hands everything to the plot's record, once: tools and batteries stay in the rack, ore goes to the warehouse, workers carry on. */
    void migrate(OreData.Plot p) {
        if (moved || p == null || !(level instanceof ServerLevel sl)) return;
        unpackLootTable(null);
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty()) continue;
            boolean keep = i < 9 || BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().equals("battery_pack");
            if (keep && p.rack.get(i).isEmpty()) p.rack.set(i, s.copy());
            else CargoData.get(sl.getServer()).insert(p.account, OreApi.key(p.site), s.copy(), Integer.MAX_VALUE);
            items.set(i, ItemStack.EMPTY);
        }
        for (UUID u : miners) if (!p.miners.contains(u)) p.miners.add(u);
        p.robots += robots;
        p.robotDays += robotDays;
        miners.clear();
        robots = robotDays = 0;
        moved = true;
        setChanged();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (!trySaveLootTable(tag)) ContainerHelper.saveAllItems(tag, items, reg);
        tag.putString("site", siteId); tag.putString("pad", padId); tag.putBoolean("moved", moved);
        tag.putInt("robots", robots); tag.putInt("rdays", robotDays);
        ListTag l = new ListTag(); for (UUID u : miners) l.add(NbtUtils.createUUID(u)); tag.put("miners", l);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        items = NonNullList.withSize(54, ItemStack.EMPTY);
        if (!tryLoadLootTable(tag)) ContainerHelper.loadAllItems(tag, items, reg);
        siteId = tag.getString("site"); padId = tag.getString("pad"); moved = tag.getBoolean("moved");
        robots = tag.getInt("robots"); robotDays = tag.getInt("rdays");
        miners.clear();
        for (Tag t : tag.getList("miners", Tag.TAG_INT_ARRAY)) miners.add(NbtUtils.loadUUID(t));
    }
}
