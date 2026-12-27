/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.indcomplex.airdef.AirDef;
import net.indcomplex.airdef.AirSupply;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.property.Claim;
import net.indcomplex.storage.StorageBE;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 043: where the loaders get missiles: every ammo dump of the site, and its racks, crates and chests that have held missiles, unless they are named "keep" or "private". Loaded land only. */
public final class AmmoStores {
    private AmmoStores() {}
    /** How far a store may be from the weapon it feeds. */
    public static final int REACH = 96;

    public record Store(ServerLevel lv, BlockPos at) {
        private AmmoDumpBE dump() { return ChunkGate.has(lv, at) && lv.getBlockEntity(at) instanceof AmmoDumpBE b ? b : null; }
        private Container box() { return ChunkGate.has(lv, at) && lv.getBlockEntity(at) instanceof BaseContainerBlockEntity b && AmmoStores.box(b) ? b : null; }
        public boolean isDump() { return dump() != null; }
        public boolean there() { return dump() != null || box() != null; }
        public int have(Item it) {
            AmmoDumpBE d = dump();
            if (d != null) return d.stock.getOrDefault(it, 0);
            Container c = box();
            int n = 0;
            if (c != null && AirSupply.isMissile(it)) for (int i = 0; i < c.getContainerSize(); i++) if (good(c.getItem(i), it)) n += c.getItem(i).getCount();
            return n;
        }
        /** Up to n of one kind with the same mark. */
        public ItemStack take(Item it, int n) {
            AmmoDumpBE d = dump();
            if (d != null) return d.takeStack(it, n, true);
            Container c = box();
            if (c != null && AirSupply.isMissile(it)) for (int i = 0; i < c.getContainerSize(); i++) if (good(c.getItem(i), it)) { ItemStack s = c.removeItem(i, n); c.setChanged(); return s; }
            return ItemStack.EMPTY;
        }
        /** Puts in what fits and shrinks the stack by it. */
        public void put(ItemStack s) {
            AmmoDumpBE d = dump();
            if (d != null) { s.shrink(d.putStack(s)); return; }
            Container c = box();
            if (c == null) return;
            for (int pass = 0; pass < 2; pass++) for (int i = 0; i < c.getContainerSize() && !s.isEmpty(); i++) {
                ItemStack x = c.getItem(i);
                if (pass == 0 ? !x.isEmpty() && ItemStack.isSameItemSameComponents(x, s) && x.getCount() < x.getMaxStackSize() : x.isEmpty() && c.canPlaceItem(i, s)) {
                    int k = Math.min(s.getCount(), s.getMaxStackSize() - x.getCount());
                    c.setItem(i, s.copyWithCount(x.getCount() + k));
                    s.shrink(k);
                }
            }
            c.setChanged();
        }
        public double far(BlockPos p) { return Math.sqrt(at.distSqr(p)); }
        public String name() { return isDump() ? "Ammo Dump" : ChunkGate.has(lv, at) ? lv.getBlockState(at).getBlock().getName().getString() : "store"; }
        private static boolean good(ItemStack s, Item it) { return s.is(it) && (s.getComponentsPatch().isEmpty() || AirDef.isUsed(s)); }
    }

    private static boolean box(BaseContainerBlockEntity b) {
        if (!(b instanceof StorageBE || b instanceof ChestBlockEntity || b instanceof BarrelBlockEntity)) return false;
        if (b.getCustomName() != null) for (String w : b.getCustomName().getString().toLowerCase(Locale.ROOT).split("[^a-z]+")) if (w.equals("keep") || w.equals("private")) return false;
        return true;
    }

    private record Found(long at, List<BlockPos> boxes) {}
    private static final Map<String, Found> CACHE = new HashMap<>();
    static void clear() { CACHE.clear(); }

    /** Racks, crates and chests on this land, looked for once in five seconds in loaded chunks. */
    public static List<Store> boxes(ServerLevel lv, GuardSites.Site site) {
        long now = lv.getGameTime();
        Found f = CACHE.get(site.key());
        if (f == null || now < f.at || now - f.at >= 100) {
            if (CACHE.size() > 500) CACHE.clear();
            List<BlockPos> l = new ArrayList<>();
            for (Claim c : site.land()) for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) {
                var chunk = lv.getChunkSource().getChunkNow(cx, cz);
                if (chunk != null) for (var e : chunk.getBlockEntities().entrySet())
                    if (e.getValue() instanceof BaseContainerBlockEntity b && (b instanceof StorageBE || b instanceof ChestBlockEntity || b instanceof BarrelBlockEntity) && site.contains(e.getKey()) && !l.contains(e.getKey())) l.add(e.getKey().immutable());
            }
            CACHE.put(site.key(), f = new Found(now, l));
        }
        List<Store> out = new ArrayList<>();
        // shelves and chests of the furniture are no missile store until somebody puts one in
        var known = net.indcomplex.milbase.Supply.racks(lv.getServer());
        for (BlockPos p : f.boxes) { Store s = new Store(lv, p); if (!s.there()) continue; if (known.contains(p.asLong())) out.add(s); else if (s.have(AirSupply.missile(false)) + s.have(AirSupply.missile(true)) > 0) { net.indcomplex.milbase.Supply.rack(lv.getServer(), p); out.add(s); } }
        return out;
    }
    public static List<Store> dumps(ServerLevel lv, GuardSites.Site site) {
        List<Store> out = new ArrayList<>();
        for (CompoundDevice d : Compounds.all(lv)) if (d instanceof AmmoDumpBE b && site.contains(b.getBlockPos()) && b.owner() != null && GuardSites.shares(site, b.owner())) out.add(new Store(lv, b.getBlockPos()));
        return out;
    }
    /** Everything on this site: the dumps first. */
    public static List<Store> of(ServerLevel lv, GuardSites.Site site) {
        List<Store> out = dumps(lv, site);
        out.addAll(boxes(lv, site));
        return out;
    }
    public static int have(List<Store> l, Item it) { int n = 0; for (Store s : l) n += s.have(it); return n; }
}
