/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** The Black Ledger's state: locations, per-player rep / known locations / stash / jobs. */
public final class NetworkData extends SavedData {
    public record Loc(int id, String name, String kind, String nation, BlockPos pad) {}
    public final List<Loc> locs = new ArrayList<>();
    final Map<UUID, Integer> rep = new HashMap<>();
    final Map<UUID, Set<Integer>> known = new HashMap<>();
    final Map<UUID, NonNullList<ItemStack>> stash = new HashMap<>();
    final Map<UUID, Integer> lastLocker = new HashMap<>();
    /** smuggling job: dest loc id, deadline game time */
    final Map<UUID, long[]> jobs = new HashMap<>();
    public final Set<Long> hideoutKeys = new HashSet<>();

    public static NetworkData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(NetworkData::new, NetworkData::load, null), "indc_townlife_ledger");
    }
    public int rep(UUID id) { return rep.getOrDefault(id, 0); }
    public void setRep(UUID id, int r) { rep.put(id, Math.max(0, Math.min(100, r))); setDirty(); }
    public void addRep(UUID id, int d) { setRep(id, rep(id) + d); }
    public String rank(UUID id) { int r = rep(id); return r >= 70 ? "Made" : r >= 30 ? "Trusted" : r >= 10 ? "Associate" : "Stranger"; }
    public boolean member(UUID id) { return rep(id) >= 10; }

    public Loc add(String name, String kind, String nation, BlockPos pad) {
        for (Loc l : locs) if (l.pad.equals(pad)) return l;
        Loc l = new Loc(nextId(), name, kind, nation, pad); locs.add(l); setDirty(); return l;
    }
    /** not the list size: an entry can be taken off again */
    int nextId() { int n = 0; for (Loc l : locs) n = Math.max(n, l.id); return n + 1; }
    public void remove(Loc l) { if (locs.remove(l)) { for (Set<Integer> k : known.values()) k.remove(l.id); setDirty(); } }
    public Loc loc(int id) { for (Loc l : locs) if (l.id == id) return l; return null; }
    public Loc nearest(BlockPos p) { Loc b = null; double bd = 1e18; for (Loc l : locs) { double d = l.pad.distSqr(p); if (d < bd) { bd = d; b = l; } } return b; }
    public Loc at(BlockPos p, int r) { Loc l = nearest(p); return l != null && l.pad.distSqr(p) <= (long) r * r ? l : null; }
    public Set<Integer> known(UUID id) { return known.computeIfAbsent(id, k -> new TreeSet<>()); }
    public void learn(UUID id, int loc) { if (known(id).add(loc)) setDirty(); }

    public SimpleContainer container(UUID id) {
        NonNullList<ItemStack> items = stash.computeIfAbsent(id, k -> NonNullList.withSize(27, ItemStack.EMPTY));
        SimpleContainer c = new SimpleContainer(27);
        for (int i = 0; i < 27; i++) c.setItem(i, items.get(i));
        c.addListener(cc -> { for (int i = 0; i < 27; i++) items.set(i, cc.getItem(i)); setDirty(); });
        return c;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Loc x : locs) { CompoundTag c = new CompoundTag(); c.putInt("id", x.id); c.putString("n", x.name); c.putString("k", x.kind); c.putString("na", x.nation == null ? "" : x.nation); c.putLong("p", x.pad.asLong()); l.add(c); }
        t.put("locs", l);
        ListTag p = new ListTag();
        Set<UUID> all = new HashSet<>(rep.keySet()); all.addAll(known.keySet()); all.addAll(stash.keySet());
        for (UUID u : all) {
            CompoundTag c = new CompoundTag(); c.putUUID("u", u); c.putInt("rep", rep(u));
            c.putIntArray("known", known.getOrDefault(u, Set.of()).stream().mapToInt(i -> i).toArray());
            if (stash.containsKey(u)) { CompoundTag s = new CompoundTag(); ContainerHelper.saveAllItems(s, stash.get(u), reg); c.put("stash", s); }
            c.putInt("last", lastLocker.getOrDefault(u, 0));
            if (jobs.containsKey(u)) c.putLongArray("job", jobs.get(u));
            p.add(c);
        }
        t.put("players", p);
        t.putLongArray("hk", hideoutKeys.stream().mapToLong(i -> i).toArray());
        return t;
    }
    public static NetworkData load(CompoundTag t, HolderLookup.Provider reg) {
        NetworkData d = new NetworkData();
        for (Tag x : t.getList("locs", 10)) { CompoundTag c = (CompoundTag) x; d.locs.add(new Loc(c.getInt("id"), c.getString("n"), c.getString("k"), c.getString("na").isEmpty() ? null : c.getString("na"), BlockPos.of(c.getLong("p")))); }
        for (Tag x : t.getList("players", 10)) {
            CompoundTag c = (CompoundTag) x; UUID u = c.getUUID("u");
            d.rep.put(u, c.getInt("rep"));
            Set<Integer> k = new TreeSet<>(); for (int i : c.getIntArray("known")) k.add(i); d.known.put(u, k);
            if (c.contains("stash")) { NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY); ContainerHelper.loadAllItems(c.getCompound("stash"), items, reg); d.stash.put(u, items); }
            d.lastLocker.put(u, c.getInt("last"));
            if (c.contains("job")) d.jobs.put(u, c.getLongArray("job"));
        }
        for (long l : t.getLongArray("hk")) d.hideoutKeys.add(l);
        return d;
    }
}
