/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.staff;

import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.site.SiteNumbers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class SiteStock implements Container {
    private record Slot(Container in, int slot) {}
    private final List<Slot> slots = new ArrayList<>();
    private final List<Container> boxes = new ArrayList<>();

    static SiteStock at(ServerLevel lv, BlockPos mount, String owner) {
        SiteStock stock = new SiteStock();
        int r = SiteNumbers.RANGE;
        List<BlockEntity> found = new ArrayList<>();
        for (int cx = (mount.getX() - r) >> 4; cx <= (mount.getX() + r) >> 4; cx++)
            for (int cz = (mount.getZ() - r) >> 4; cz <= (mount.getZ() + r) >> 4; cz++) {
                var chunk = lv.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity || be instanceof ShulkerBoxBlockEntity)) continue;
                    BlockPos p = be.getBlockPos();
                    if (Math.hypot(p.getX() - mount.getX(), p.getZ() - mount.getZ()) <= r && OwnerKey.of(lv, p).equals(owner)) found.add(be);
                }
            }
        found.sort(Comparator.comparingLong(be -> be.getBlockPos().asLong()));
        for (BlockEntity be : found) stock.add((Container) be);
        return stock;
    }

    /** Is the whole area the chests are looked for in loaded? If not, an empty stock means nothing: buy and launch nothing. */
    static boolean loaded(ServerLevel lv, BlockPos mount) {
        int r = SiteNumbers.RANGE;
        for (int cx = (mount.getX() - r) >> 4; cx <= (mount.getX() + r) >> 4; cx++)
            for (int cz = (mount.getZ() - r) >> 4; cz <= (mount.getZ() + r) >> 4; cz++)
                if (lv.getChunkSource().getChunkNow(cx, cz) == null) return false;
        return true;
    }

    void add(Container c) {
        boxes.add(c);
        for (int i = 0; i < c.getContainerSize(); i++) slots.add(new Slot(c, i));
    }

    @Override public int getContainerSize() { return slots.size(); }
    @Override public boolean isEmpty() { return boxes.stream().allMatch(Container::isEmpty); }
    @Override public ItemStack getItem(int i) { return slots.get(i).in().getItem(slots.get(i).slot()); }
    @Override public ItemStack removeItem(int i, int n) { return slots.get(i).in().removeItem(slots.get(i).slot(), n); }
    @Override public ItemStack removeItemNoUpdate(int i) { return slots.get(i).in().removeItemNoUpdate(slots.get(i).slot()); }
    @Override public void setItem(int i, ItemStack s) { slots.get(i).in().setItem(slots.get(i).slot(), s); }
    @Override public void setChanged() { boxes.forEach(Container::setChanged); }
    @Override public boolean stillValid(Player p) { return false; }
    @Override public void clearContent() {}
}
