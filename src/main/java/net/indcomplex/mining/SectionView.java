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
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** One page of a warehouse section as a chest: the live list of the shipping company's store, never a copy of it. */
final class SectionView implements Container {
    private static final int PAGE = 54;
    private final CargoData data;
    private final String account, key;
    private final List<ItemStack> list;
    private final int page;
    private final Vec3 at;

    private SectionView(CargoData data, String account, String key, int page, Vec3 at) {
        this.data = data; this.account = account; this.key = key; this.page = page; this.at = at;
        this.list = data.store(account, key);
    }

    /** Opens the section for the player and returns the page shown (the number wraps round). */
    static int open(ServerPlayer p, String account, MineSites.Site s, int page) {
        CargoData data = CargoData.get(p.server);
        String key = OreApi.key(s.id);
        int size = Math.max(OreApi.capacity(key), data.store(account, key).size());
        int pages = (size + PAGE - 1) / PAGE, n = Math.floorMod(page, pages);
        SectionView v = new SectionView(data, account, key, n, p.position());
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> ChestMenu.sixRows(id, inv, v),
                Component.literal(s.name + " warehouse " + (n + 1) + "/" + pages + " (sneak-click: next)")));
        return n;
    }

    private int index(int slot) { return page * PAGE + slot; }

    @Override public int getContainerSize() { return PAGE; }
    @Override public boolean isEmpty() { for (int i = 0; i < PAGE; i++) if (!getItem(i).isEmpty()) return false; return true; }
    @Override public ItemStack getItem(int slot) { int i = index(slot); return i < list.size() ? list.get(i) : ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int n) {
        ItemStack s = getItem(slot);
        if (s.isEmpty() || n <= 0) return ItemStack.EMPTY;
        ItemStack out = s.split(n);
        setChanged();
        return out;
    }
    @Override public ItemStack removeItemNoUpdate(int slot) {
        ItemStack s = getItem(slot);
        if (!s.isEmpty()) { list.set(index(slot), ItemStack.EMPTY); setChanged(); }
        return s;
    }
    @Override public void setItem(int slot, ItemStack stack) {
        int i = index(slot);
        if (i >= list.size()) {
            if (stack.isEmpty()) return;
            while (list.size() <= i) list.add(ItemStack.EMPTY);
        }
        list.set(i, stack);
        setChanged();
    }
    @Override public void setChanged() { data.setDirty(); }
    @Override public boolean stillValid(Player p) {
        var stores = data.stores.get(account);
        if (stores == null || stores.get(key) != list || p.position().distanceToSqr(at) > 144 || !(p instanceof ServerPlayer sp)) return false;
        return OreWork.mayTake(sp.server, account, p.getUUID());
    }
    @Override public void clearContent() { list.clear(); setChanged(); }
}
