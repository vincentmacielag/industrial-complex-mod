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

/** Saved war state per player: cooldowns, last raids, the one agreed war, proposals, truces, the restore ledger and offline devices. */
public final class WarData extends SavedData {
    /** An agreed war. state: 0 warning (starts at startAt), 1 running, 2 waiting for the player's answer to surrender terms. */
    public static final class War {
        public String source = "", kind = "nation";   // kind: nation | crime
        public int state, wavesDone, stageIdx;
        public long startAt, offerAt;
        public boolean stage3Beaten;
        CompoundTag save() { CompoundTag t = new CompoundTag(); t.putString("s", source); t.putString("k", kind); t.putInt("st", state); t.putInt("wd", wavesDone); t.putInt("si", stageIdx); t.putLong("sa", startAt); t.putLong("oa", offerAt); t.putBoolean("b3", stage3Beaten); return t; }
        static War load(CompoundTag t) { War w = new War(); w.source = t.getString("s"); w.kind = t.getString("k"); w.state = t.getInt("st"); w.wavesDone = t.getInt("wd"); w.stageIdx = t.getInt("si"); w.startAt = t.getLong("sa"); w.offerAt = t.getLong("oa"); w.stage3Beaten = t.getBoolean("b3"); return w; }
    }
    public record Proposal(String source, String kind, long expires) {}
    /** One broken fortification block: where, and what it was. */
    public record Entry(long pos, CompoundTag state) {}

    public static final class P {
        public final Map<String, Long> cooldown = new HashMap<>();   // source -> game time it may raid again
        public final Map<String, Long> lastRaid = new HashMap<>();   // source -> game time of its last raid
        public final Map<String, Long> truce = new HashMap<>();      // source -> game time the truce ends
        public final List<Proposal> proposals = new ArrayList<>();
        public War war;
        public long lastRollDay = -1;
        public long repairBill;
        public final List<Entry> ledger = new ArrayList<>();
        public final List<Long> offline = new ArrayList<>();         // device positions set offline by a raid
        public long surrenderCash; public String surrenderText = "";
        public int wins, losses;
        public int mark = -1;                                        // ledger size when the running raid began (-1 = none running)
        public final List<String> history = new ArrayList<>();
        public final List<Long> forced = new ArrayList<>();          // chunks this raid force-loaded
        public final Set<Long> posts = new HashSet<>();              // placed command posts
        // 043 war: below (war/Campaign)
        public Camp camp;                                            // the one conflict with a country
        public long lastAttack = -1, countryDay = -1;                // online tick of the last attack; day of the last roll
        public final Map<String, Long> pledge = new HashMap<>(), leave = new HashMap<>();   // promise to a nation -> day it ends
        public final Set<String> warned = new HashSet<>();           // not saved: told once to leave the country
    }
    public final Map<UUID, P> players = new HashMap<>();
    public P of(UUID id) { return players.computeIfAbsent(id, k -> new P()); }

    public static WarData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(WarData::new, WarData::load, null), "indcomplex_war");
    }

    static WarData load(CompoundTag t, HolderLookup.Provider r) {
        WarData d = new WarData();
        CompoundTag pl = t.getCompound("p");
        for (String k : pl.getAllKeys()) {
            UUID id; try { id = UUID.fromString(k); } catch (IllegalArgumentException e) { continue; }
            CompoundTag c = pl.getCompound(k); P p = new P();
            for (String n : c.getCompound("cd").getAllKeys()) p.cooldown.put(n, c.getCompound("cd").getLong(n));
            for (String n : c.getCompound("lr").getAllKeys()) p.lastRaid.put(n, c.getCompound("lr").getLong(n));
            for (String n : c.getCompound("tr").getAllKeys()) p.truce.put(n, c.getCompound("tr").getLong(n));
            for (Tag x : c.getList("pr", Tag.TAG_COMPOUND)) { CompoundTag q = (CompoundTag) x; p.proposals.add(new Proposal(q.getString("s"), q.getString("k"), q.getLong("e"))); }
            if (c.contains("war")) p.war = War.load(c.getCompound("war"));
            p.lastRollDay = c.contains("day") ? c.getLong("day") : -1; p.repairBill = c.getLong("bill");
            for (Tag x : c.getList("led", Tag.TAG_COMPOUND)) { CompoundTag q = (CompoundTag) x; p.ledger.add(new Entry(q.getLong("p"), q.getCompound("s"))); }
            for (long l : c.getLongArray("off")) p.offline.add(l);
            p.surrenderCash = c.getLong("scash"); p.surrenderText = c.getString("stext"); p.wins = c.getInt("w"); p.losses = c.getInt("l");
            p.mark = c.contains("mark") ? c.getInt("mark") : -1;
            for (Tag x : c.getList("hist", Tag.TAG_STRING)) p.history.add(x.getAsString());
            for (long l : c.getLongArray("fc")) p.forced.add(l);
            for (long l : c.getLongArray("posts")) p.posts.add(l);
            if (c.contains("camp")) p.camp = Camp.load(c.getCompound("camp"), r);
            p.lastAttack = c.contains("la") ? c.getLong("la") : -1; p.countryDay = c.contains("cday") ? c.getLong("cday") : -1;
            for (String n : c.getCompound("pg").getAllKeys()) p.pledge.put(n, c.getCompound("pg").getLong(n));
            for (String n : c.getCompound("pv").getAllKeys()) p.leave.put(n, c.getCompound("pv").getLong(n));
            d.players.put(id, p);
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        CompoundTag pl = new CompoundTag();
        for (var e : players.entrySet()) {
            P p = e.getValue(); CompoundTag c = new CompoundTag();
            CompoundTag a = new CompoundTag(), b = new CompoundTag(), tr = new CompoundTag();
            p.cooldown.forEach(a::putLong); p.lastRaid.forEach(b::putLong); p.truce.forEach(tr::putLong);
            c.put("cd", a); c.put("lr", b); c.put("tr", tr);
            ListTag pr = new ListTag(); for (Proposal x : p.proposals) { CompoundTag q = new CompoundTag(); q.putString("s", x.source()); q.putString("k", x.kind()); q.putLong("e", x.expires()); pr.add(q); } c.put("pr", pr);
            if (p.war != null) c.put("war", p.war.save());
            c.putLong("day", p.lastRollDay); c.putLong("bill", p.repairBill);
            ListTag led = new ListTag(); for (Entry x : p.ledger) { CompoundTag q = new CompoundTag(); q.putLong("p", x.pos()); q.put("s", x.state()); led.add(q); } c.put("led", led);
            long[] off = new long[p.offline.size()]; for (int i = 0; i < off.length; i++) off[i] = p.offline.get(i); c.putLongArray("off", off);
            c.putLong("scash", p.surrenderCash); c.putString("stext", p.surrenderText); c.putInt("w", p.wins); c.putInt("l", p.losses);
            c.putInt("mark", p.mark);
            ListTag hi = new ListTag(); for (String h : p.history) hi.add(net.minecraft.nbt.StringTag.valueOf(h)); c.put("hist", hi);
            c.putLongArray("fc", p.forced.stream().mapToLong(Long::longValue).toArray());
            c.putLongArray("posts", p.posts.stream().mapToLong(Long::longValue).toArray());
            if (p.camp != null) c.put("camp", p.camp.save(r));
            CompoundTag pg = new CompoundTag(), pv = new CompoundTag(); p.pledge.forEach(pg::putLong); p.leave.forEach(pv::putLong);
            c.putLong("la", p.lastAttack); c.putLong("cday", p.countryDay); c.put("pg", pg); c.put("pv", pv);
            pl.put(e.getKey().toString(), c);
        }
        t.put("p", pl);
        return t;
    }
}
