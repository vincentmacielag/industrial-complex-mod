/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Saved garrison state: the roster (so staff in unloaded chunks still count), dismissals waiting for a chunk to load,
 *  dead staff waiting for a respawn (game-time stamped) and each owner's barracks. */
public final class GarrisonData extends SavedData {
    public static final class Ticket {
        public UUID owner; public String kind = "guard"; public long readyAt; public String name = ""; public CompoundTag profile = new CompoundTag();
        // sitesec: below
        /** hire price already taken for a first report (0 = a replacement, whose fee is taken when it reports) */
        public long paid;
        /** also the new entity's id, so one ticket can never make two people */
        public UUID id = UUID.randomUUID();
        public net.minecraft.core.BlockPos anchor() {
            return net.minecraft.core.BlockPos.of(profile.getLong(profile.contains("site") ? "site" : profile.contains("home") ? "home" : "deathAt"));
        }
        CompoundTag save() { CompoundTag t = new CompoundTag(); t.putUUID("o", owner); t.putString("k", kind); t.putLong("r", readyAt); t.putString("n", name); t.put("p", profile); t.putLong("paid", paid); t.putUUID("id", id); return t; }
        static Ticket load(CompoundTag t) { Ticket k = new Ticket(); k.owner = t.getUUID("o"); k.kind = t.getString("k"); k.readyAt = t.getLong("r"); k.name = t.getString("n"); k.profile = t.getCompound("p"); k.paid = t.getLong("paid"); if (t.hasUUID("id")) k.id = t.getUUID("id"); return k; }
    }
    public final List<Ticket> tickets = new ArrayList<>();
    /** owner -> barracks positions */
    public final Map<UUID, Set<Long>> barracks = new HashMap<>();
    /** staff entity id -> {o owner, k kind, n name, w wage, l line} */
    public final Map<UUID, CompoundTag> roster = new LinkedHashMap<>();
    /** dismissed while unloaded: discarded when the entity next ticks */
    public final Set<UUID> dismissed = new HashSet<>();

    public static GarrisonData get(ServerLevel any) {
        return any.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(GarrisonData::new, GarrisonData::load), "indcomplex_garrison");
    }

    public void note(UUID id, Staff s) {
        CompoundTag t = new CompoundTag();
        t.putUUID("o", s.ownerId()); t.putString("k", s.kind()); t.putString("n", s.rosterName()); t.putInt("w", s.wage()); t.putString("l", s.line());
        if (s.anchor() != null) t.putLong("s", s.anchor().asLong());   // sitesec
        if (s.idle()) t.putBoolean("idle", true);   // milbase
        if (!t.equals(roster.get(id))) { roster.put(id, t); setDirty(); }
    }
    public void forget(UUID id) { if (roster.remove(id) != null) setDirty(); }
    /** Hired people of one owner, including the ones waiting for a respawn. */
    public int staffCount(UUID owner) {
        int n = 0;
        for (CompoundTag t : roster.values()) if (owner.equals(t.getUUID("o"))) n++;
        for (Ticket t : tickets) if (owner.equals(t.owner)) n++;
        return n;
    }
    public int wagesPerDay(UUID owner) {
        int n = 0;
        for (CompoundTag t : roster.values()) if (owner.equals(t.getUUID("o"))) n += t.getInt("w");
        return n;
    }

    public void addBarracks(UUID o, BlockPos p) { if (barracks.computeIfAbsent(o, k -> new LinkedHashSet<>()).add(p.asLong())) setDirty(); }
    public void removeBarracks(BlockPos p) { for (Set<Long> s : barracks.values()) if (s.remove(p.asLong())) setDirty(); }
    /** The owner's barracks closest to a point that is loaded and still a barracks block, or null. */
    public BlockPos barracksFor(ServerLevel lv, UUID owner, BlockPos near) {
        BlockPos best = null; double bd = Double.MAX_VALUE;
        for (long l : new ArrayList<>(barracks.getOrDefault(owner, Set.of()))) {
            BlockPos p = BlockPos.of(l);
            if (!lv.isLoaded(p)) continue;
            if (!(lv.getBlockState(p).getBlock() instanceof BarracksBlock)) { removeBarracks(p); continue; }
            double d = p.distSqr(near);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }
    public int barracksCount(UUID owner) { return barracks.getOrDefault(owner, Set.of()).size(); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag(); for (Ticket k : tickets) l.add(k.save()); t.put("tickets", l);
        ListTag b = new ListTag();
        for (var e : barracks.entrySet()) { CompoundTag c = new CompoundTag(); c.putUUID("o", e.getKey()); c.putLongArray("p", e.getValue().stream().mapToLong(Long::longValue).toArray()); b.add(c); }
        t.put("barracks", b);
        ListTag r = new ListTag(); for (var e : roster.entrySet()) { CompoundTag c = e.getValue().copy(); c.putUUID("id", e.getKey()); r.add(c); } t.put("roster", r);
        ListTag d = new ListTag(); for (UUID id : dismissed) { CompoundTag c = new CompoundTag(); c.putUUID("id", id); d.add(c); } t.put("dismissed", d);
        return t;
    }
    public static GarrisonData load(CompoundTag t, HolderLookup.Provider reg) {
        GarrisonData d = new GarrisonData();
        for (Tag x : t.getList("tickets", Tag.TAG_COMPOUND)) d.tickets.add(Ticket.load((CompoundTag) x));
        for (Tag x : t.getList("barracks", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; Set<Long> s = new LinkedHashSet<>(); for (long p : c.getLongArray("p")) s.add(p); d.barracks.put(c.getUUID("o"), s); }
        for (Tag x : t.getList("roster", Tag.TAG_COMPOUND)) { CompoundTag c = ((CompoundTag) x).copy(); UUID id = c.getUUID("id"); c.remove("id"); d.roster.put(id, c); }
        for (Tag x : t.getList("dismissed", Tag.TAG_COMPOUND)) d.dismissed.add(((CompoundTag) x).getUUID("id"));
        return d;
    }
}
