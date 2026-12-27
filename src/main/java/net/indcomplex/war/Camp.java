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
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.*;

public final class Camp {
    public static final int WARNED = 1, ULTIMATUM = 2, STRIKES = 3, WAR = 4;
    public String enemy = "", why = "", ally = "", helper = "";
    public int stage = WARNED;
    /** until = the next step of a warning or ultimatum; next = the next strike; battle = the next fight at sea or in the air. */
    public long since, until, next, battle, lastFight, lastOffer;
    public long demand;
    public int held, lost, paused;
    // full war
    public double score;
    public int sunk, shot, bases, shipsLost, planesLost, prisoners, ships, planes, allyShips, allyPlanes;
    public long costs, day;
    public final Map<Integer, Integer> kills = new HashMap<>();   // enemy base id -> soldiers beaten there; -1 = knocked out
    public final List<String> log = new ArrayList<>();
    public final List<ItemStack> gear = new ArrayList<>();    // lost ships, back only by treaty
    public Terms draft = new Terms(), offer;

    public static final class Terms {
        public long money; public int stop, days = 7; public boolean free, gear;
        CompoundTag save() { CompoundTag t = new CompoundTag(); t.putLong("m", money); t.putInt("s", stop); t.putInt("d", days); t.putBoolean("f", free); t.putBoolean("g", gear); return t; }
        static Terms load(CompoundTag t) { Terms x = new Terms(); x.money = t.getLong("m"); x.stop = t.getInt("s"); x.days = Math.max(3, t.getInt("d")); x.free = t.getBoolean("f"); x.gear = t.getBoolean("g"); return x; }
    }

    boolean war() { return stage == WAR; }
    boolean against(String nation) { return war() && nation != null && !nation.isEmpty() && (nation.equals(enemy) || nation.equals(ally)); }
    void note(String s) { log.add(0, s); while (log.size() > 40) log.remove(log.size() - 1); }

    CompoundTag save(HolderLookup.Provider r) {
        CompoundTag t = new CompoundTag();
        t.putString("e", enemy); t.putString("w", why); t.putString("al", ally); t.putString("he", helper); t.putInt("st", stage);
        t.putLong("si", since); t.putLong("un", until); t.putLong("ne", next); t.putLong("ba", battle); t.putLong("lf", lastFight); t.putLong("lo", lastOffer); t.putLong("dem", demand);
        t.putIntArray("n", new int[]{held, lost, paused, sunk, shot, bases, shipsLost, planesLost, prisoners, ships, planes, allyShips, allyPlanes});
        t.putDouble("sc", score); t.putLong("co", costs); t.putLong("day", day);
        int[] k = new int[kills.size() * 2]; int i = 0;
        for (var e : kills.entrySet()) { k[i++] = e.getKey(); k[i++] = e.getValue(); }
        t.putIntArray("k", k);
        ListTag l = new ListTag(); for (String s : log) l.add(StringTag.valueOf(s)); t.put("log", l);
        ListTag g = new ListTag(); for (ItemStack s : gear) if (!s.isEmpty()) g.add(s.save(r)); t.put("gear", g);
        t.put("dr", draft.save()); if (offer != null) t.put("of", offer.save());
        return t;
    }
    static Camp load(CompoundTag t, HolderLookup.Provider r) {
        Camp c = new Camp();
        c.enemy = t.getString("e"); c.why = t.getString("w"); c.ally = t.getString("al"); c.helper = t.getString("he"); c.stage = t.getInt("st");
        c.since = t.getLong("si"); c.until = t.getLong("un"); c.next = t.getLong("ne"); c.battle = t.getLong("ba"); c.lastFight = t.getLong("lf"); c.lastOffer = t.getLong("lo"); c.demand = t.getLong("dem");
        int[] n = Arrays.copyOf(t.getIntArray("n"), 13);
        c.held = n[0]; c.lost = n[1]; c.paused = n[2]; c.sunk = n[3]; c.shot = n[4]; c.bases = n[5]; c.shipsLost = n[6]; c.planesLost = n[7]; c.prisoners = n[8];
        c.ships = n[9]; c.planes = n[10]; c.allyShips = n[11]; c.allyPlanes = n[12];
        c.score = t.getDouble("sc"); c.costs = t.getLong("co"); c.day = t.getLong("day");
        int[] k = t.getIntArray("k"); for (int i = 0; i + 1 < k.length; i += 2) c.kills.put(k[i], k[i + 1]);
        for (Tag x : t.getList("log", Tag.TAG_STRING)) c.log.add(x.getAsString());
        for (Tag x : t.getList("gear", Tag.TAG_COMPOUND)) ItemStack.parse(r, x).ifPresent(c.gear::add);
        c.draft = Terms.load(t.getCompound("dr")); if (t.contains("of")) c.offer = Terms.load(t.getCompound("of"));
        return c;
    }
}
