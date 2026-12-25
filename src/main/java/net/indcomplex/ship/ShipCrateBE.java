/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

public class ShipCrateBE extends RandomizableContainerBlockEntity {
    private NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
    public UUID owner;
    public String ownerName = "";
    public String method = "";     // auto-ship method id, "" = off
    private int tick;

    public ShipCrateBE(BlockPos pos, BlockState state) { super(Ship.CRATE_BE.get(), pos, state); }

    @Override protected Component getDefaultName() { return Component.literal("Shipping Crate"); }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> l) { items = l; }
    @Override public int getContainerSize() { return 27; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) { return ChestMenu.threeRows(id, inv, this); }

    public boolean mayUse(ServerPlayer p) { return owner == null || Ship.canUse(p, owner) || p.hasPermissions(2) || net.indcomplex.property.CompanyLand.member(level, worldPosition, p.getUUID()); }

    private static final String[] ORDER = {"", "truck", "train", "heli", "drone", "ship"};

    /** Every auto-ship setting in pressing order, the current one in brackets. */
    static String choices(String current) {
        StringBuilder b = new StringBuilder();
        for (String k : ORDER) {
            String name = k.isEmpty() ? "off" : Method.of(k).label;
            b.append(b.isEmpty() ? "" : " / ").append(k.equals(current) ? "[" + name + "]" : name);
        }
        return b.toString();
    }

    public void cycleMethod() {
        int i = 0; for (int k = 0; k < ORDER.length; k++) if (ORDER[k].equals(method)) i = k;
        method = ORDER[(i + 1) % ORDER.length];
        setChanged();
    }

    /** every 5 s: if auto-ship is on and this crate holds all the goods of one of the owner's awarded contracts, ship it. */
    public void serverTick() {
        if (method.isEmpty() || owner == null || level == null || ++tick < 100) return;
        tick = 0;
        Ship.crateAuto(this);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (!trySaveLootTable(tag)) ContainerHelper.saveAllItems(tag, items, reg);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putString("on", ownerName); tag.putString("m", method);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        items = NonNullList.withSize(27, ItemStack.EMPTY);
        if (!tryLoadLootTable(tag)) ContainerHelper.loadAllItems(tag, items, reg);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        ownerName = tag.getString("on"); method = tag.getString("m");
    }
}
