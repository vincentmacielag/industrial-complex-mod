/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class DamageData extends SavedData {
    /** OPEN = not paid, QUEUED = paid or free and waiting to be placed, HELD = the player changed that part. Saved by NAME. */
    public enum Status { OPEN, QUEUED, HELD }

    public static final class Item {
        public long pos;
        public CompoundTag state = new CompoundTag();   // the whole block state at the moment of breaking
        public long fight;
        public boolean onClaim;
        public Status status = Status.OPEN;
        public long paid;                               // returned to the payer if the entry is dropped
        public String payer = "";                       // company id, or "" for the player
        public int pct;                                 // 043 milbases: 0 = default repairPercent(), >0 = cheap base repair rate (e.g. 15)
        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("p", pos); t.put("s", state); t.putLong("f", fight); t.putBoolean("c", onClaim);
            t.putString("st", status.name()); t.putLong("m", paid); t.putString("by", payer);
            if (pct > 0) t.putInt("pc", pct);
            return t;
        }
        static Item load(CompoundTag t) {
            Item i = new Item();
            i.pos = t.getLong("p"); i.state = t.getCompound("s"); i.fight = t.getLong("f"); i.onClaim = t.getBoolean("c");
            for (Status v : Status.values()) if (v.name().equals(t.getString("st"))) i.status = v;
            i.paid = t.getLong("m"); i.payer = t.getString("by");
            i.pct = t.getInt("pc");
            return i;
        }
    }
    public record Fight(long id, String who, long gameDay) {}

    public static final class Owner {
        public final List<Item> items = new ArrayList<>();
        public final Map<Long, Fight> fights = new LinkedHashMap<>();
        public long autoLimit;          // repair by itself if a fight's bill is at most this (0 = off)
        public boolean ownBlocks;       // use matching fort blocks from storage first
        public boolean startAtEnd = true;
    }
    public final Map<UUID, Owner> owners = new LinkedHashMap<>();
    public long nextFight = 1;
    public Owner of(UUID id) { return owners.computeIfAbsent(id, k -> new Owner()); }

    public static DamageData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(DamageData::new, DamageData::load, null), "indcomplex_damage");
    }

    static DamageData load(CompoundTag t, HolderLookup.Provider r) {
        DamageData d = new DamageData();
        d.nextFight = Math.max(1, t.getLong("next"));
        CompoundTag all = t.getCompound("o");
        for (String k : all.getAllKeys()) {
            UUID id; try { id = UUID.fromString(k); } catch (IllegalArgumentException e) { continue; }
            CompoundTag c = all.getCompound(k); Owner o = d.of(id);
            for (Tag x : c.getList("i", Tag.TAG_COMPOUND)) o.items.add(Item.load((CompoundTag) x));
            for (Tag x : c.getList("f", Tag.TAG_COMPOUND)) { CompoundTag q = (CompoundTag) x; o.fights.put(q.getLong("id"), new Fight(q.getLong("id"), q.getString("who"), q.getLong("day"))); }
            o.autoLimit = c.getLong("auto"); o.ownBlocks = c.getBoolean("own"); o.startAtEnd = !c.contains("start") || c.getBoolean("start");
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        CompoundTag all = new CompoundTag();
        owners.forEach((id, o) -> {
            CompoundTag c = new CompoundTag();
            ListTag items = new ListTag(); for (Item i : o.items) items.add(i.save()); c.put("i", items);
            ListTag fights = new ListTag(); for (Fight f : o.fights.values()) { CompoundTag q = new CompoundTag(); q.putLong("id", f.id()); q.putString("who", f.who()); q.putLong("day", f.gameDay()); fights.add(q); } c.put("f", fights);
            c.putLong("auto", o.autoLimit); c.putBoolean("own", o.ownBlocks); c.putBoolean("start", o.startAtEnd);
            all.put(id.toString(), c);
        });
        t.put("o", all); t.putLong("next", nextFight);
        return t;
    }
}
