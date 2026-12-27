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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class ThreatData extends SavedData {
    /** One stack taken from a container. left = online ticks until the police bring it back free; price = buy it back now. */
    public static final class Held {
        public ItemStack stack = ItemStack.EMPTY;
        /** Kept only if the stack could not be read (item from a mod that is gone): saved again unchanged. */
        CompoundTag raw;
        public String source = "";
        public long price, left;
    }
    public static final class Damage {
        public long price, left;       // left = online ticks until it repairs itself
        public String name = "";
        public boolean chest;          // 043 milbases: true = buried storage container (contents untouched)
    }
    /** One attack that is coming. warn = online ticks left of the warning; 0 = not warned yet (warn again first). */
    public static final class Coming {
        public String source = "", site = "";
        public int warn, strength;   // strength 0 = the site's own number
        public boolean test;
    }

    public static final class P {
        public long online;                 // total online ticks counted by the scheduler
        public long next = -1;              // online tick of the next attack (-1 = not set)
        public Coming coming;
        public final Map<Long, Damage> damaged = new LinkedHashMap<>();
        public final List<Held> held = new ArrayList<>();
        /** site key -> (device or guard -> {points, position}) as last seen loaded. */
        public final Map<String, Map<String, long[]>> seen = new HashMap<>();
    }
    public final Map<UUID, P> players = new LinkedHashMap<>();
    public long lastPlayerWarDay = -100;
    public P of(UUID id) { return players.computeIfAbsent(id, k -> new P()); }

    /** Whose damaged machine stands here, or null. */
    public P damagedAt(long pos) {
        for (P p : players.values()) if (p.damaged.containsKey(pos)) return p;
        return null;
    }

    public static ThreatData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ThreatData::new, ThreatData::load, null), "indcomplex_threat");
    }

    static ThreatData load(CompoundTag t, HolderLookup.Provider reg) {
        ThreatData d = new ThreatData();
        d.lastPlayerWarDay = t.contains("war") ? t.getLong("war") : -100;
        CompoundTag all = t.getCompound("p");
        for (String k : all.getAllKeys()) {
            UUID id; try { id = UUID.fromString(k); } catch (IllegalArgumentException e) { continue; }
            CompoundTag c = all.getCompound(k); P p = d.of(id);
            p.online = c.getLong("on"); p.next = c.contains("next") ? c.getLong("next") : -1;
            if (c.contains("coming")) {
                CompoundTag q = c.getCompound("coming"); Coming x = new Coming();
                x.source = q.getString("s"); x.site = q.getString("at"); x.warn = q.getInt("w"); x.test = q.getBoolean("t"); x.strength = q.getInt("str");
                p.coming = x;
            }
            for (Tag raw : c.getList("dmg", Tag.TAG_COMPOUND)) {
                CompoundTag q = (CompoundTag) raw; Damage x = new Damage();
                x.price = q.getLong("m"); x.left = q.getLong("l"); x.name = q.getString("n"); x.chest = q.getBoolean("ch");
                p.damaged.put(q.getLong("p"), x);
            }
            for (Tag raw : c.getList("held", Tag.TAG_COMPOUND)) {
                CompoundTag q = (CompoundTag) raw; Held h = new Held();
                h.source = q.getString("s"); h.price = q.getLong("m"); h.left = q.getLong("l");
                h.stack = ItemStack.parse(reg, q.getCompound("i")).orElse(ItemStack.EMPTY);
                if (h.stack.isEmpty()) h.raw = q.getCompound("i");
                p.held.add(h);
            }
            CompoundTag seen = c.getCompound("seen");
            for (String site : seen.getAllKeys()) {
                CompoundTag q = seen.getCompound(site); Map<String, long[]> m = new HashMap<>();
                for (String dev : q.getAllKeys()) m.put(dev, q.getLongArray(dev));
                p.seen.put(site, m);
            }
        }
        return d;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putLong("war", lastPlayerWarDay);
        CompoundTag all = new CompoundTag();
        players.forEach((id, p) -> {
            CompoundTag c = new CompoundTag();
            c.putLong("on", p.online); c.putLong("next", p.next);
            if (p.coming != null) {
                CompoundTag q = new CompoundTag();
                q.putString("s", p.coming.source); q.putString("at", p.coming.site); q.putInt("w", p.coming.warn); q.putInt("str", p.coming.strength); q.putBoolean("t", p.coming.test);
                c.put("coming", q);
            }
            ListTag dmg = new ListTag();
            p.damaged.forEach((pos, x) -> { CompoundTag q = new CompoundTag(); q.putLong("p", pos); q.putLong("m", x.price); q.putLong("l", x.left); q.putString("n", x.name); if (x.chest) q.putBoolean("ch", true); dmg.add(q); });
            c.put("dmg", dmg);
            ListTag held = new ListTag();
            for (Held h : p.held) {
                if (h.stack.isEmpty() && h.raw == null) continue;
                CompoundTag q = new CompoundTag();
                q.putString("s", h.source); q.putLong("m", h.price); q.putLong("l", h.left);
                q.put("i", h.stack.isEmpty() ? h.raw : h.stack.save(reg));
                held.add(q);
            }
            c.put("held", held);
            CompoundTag seen = new CompoundTag();
            p.seen.forEach((site, m) -> { CompoundTag q = new CompoundTag(); m.forEach(q::putLongArray); seen.put(site, q); });
            c.put("seen", seen);
            all.put(id.toString(), c);
        });
        t.put("p", all);
        return t;
    }
}
