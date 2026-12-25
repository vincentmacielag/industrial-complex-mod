/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.estate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class EstateData extends SavedData {
    /** What a trip left at a bay. The goods themselves stay in CargoData; this is only how much may be taken from there. */
    public static final class Delivery {
        public final String account; public final long bay; public final net.minecraft.world.item.ItemStack what; public int count;
        Delivery(String account, long bay, net.minecraft.world.item.ItemStack what, int count) {
            this.account = account; this.bay = bay; this.what = what.copyWithCount(1); this.count = count;
        }
    }

    public static final class Site {
        public int id;
        public String name = "";
        public final Set<Integer> claims = new LinkedHashSet<>();           // deed claim ids, never reused
        public final Map<Integer, String> company = new HashMap<>();        // ConstructData site id -> business id
        public final Set<Long> keep = new LinkedHashSet<>(), ship = new LinkedHashSet<>();   // container positions
        public final Map<String, Long> sent = new LinkedHashMap<>();        // item id -> the "ship out" chest that sends it
        public final Set<String> bought = new LinkedHashSet<>();
        public final Set<Integer> apart = new LinkedHashSet<>();            // building ids that trade only with their own company's warehouse
        public final List<Delivery> inbox = new ArrayList<>();              // trucked to a warehouse bay, not yet unloaded
        public final List<UUID> sorters = new ArrayList<>();                // hired IndustrialNpc ids
    }

    public final Map<Integer, Site> sites = new LinkedHashMap<>();
    private int nextId = 1;

    public static EstateData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(EstateData::new, EstateData::load), "indc_estate");
    }

    public Site create(String name) {
        Site s = new Site();
        s.id = nextId++; s.name = name; sites.put(s.id, s); setDirty();
        return s;
    }

    public Site holding(int claimId) {
        for (Site s : sites.values()) if (s.claims.contains(claimId)) return s;
        return null;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("next", nextId);
        ListTag l = new ListTag();
        for (Site s : sites.values()) {
            CompoundTag o = new CompoundTag();
            o.putInt("id", s.id); o.putString("name", s.name);
            o.putIntArray("claims", s.claims.stream().mapToInt(Integer::intValue).toArray());
            CompoundTag c = new CompoundTag();
            s.company.forEach((k, v) -> c.putString(String.valueOf(k), v));
            o.put("company", c);
            o.putLongArray("keep", s.keep.stream().mapToLong(Long::longValue).toArray());
            o.putLongArray("ship", s.ship.stream().mapToLong(Long::longValue).toArray());
            CompoundTag sent = new CompoundTag();
            s.sent.forEach(sent::putLong);
            o.put("sent", sent);
            o.putIntArray("apart", s.apart.stream().mapToInt(Integer::intValue).toArray());
            ListTag in = new ListTag();
            for (Delivery v : s.inbox) {
                CompoundTag x = new CompoundTag();
                x.putString("a", v.account); x.putLong("b", v.bay); x.putInt("n", v.count); x.put("i", v.what.save(reg));
                in.add(x);
            }
            o.put("inbox", in);
            ListTag u = new ListTag();
            for (UUID id : s.sorters) { CompoundTag x = new CompoundTag(); x.putUUID("u", id); u.add(x); }
            o.put("sorters", u);
            ListTag b = new ListTag();
            for (String k : s.bought) b.add(net.minecraft.nbt.StringTag.valueOf(k));
            o.put("bought", b);
            l.add(o);
        }
        t.put("sites", l);
        return t;
    }

    public static EstateData load(CompoundTag t, HolderLookup.Provider reg) {
        EstateData d = new EstateData();
        d.nextId = Math.max(1, t.getInt("next"));
        for (Tag x : t.getList("sites", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) x;
            Site s = new Site();
            s.id = o.getInt("id"); s.name = o.getString("name");
            for (int c : o.getIntArray("claims")) s.claims.add(c);
            CompoundTag c = o.getCompound("company");
            for (String k : c.getAllKeys()) s.company.put(Integer.parseInt(k), c.getString(k));
            for (long p : o.getLongArray("keep")) s.keep.add(p);
            for (long p : o.getLongArray("ship")) s.ship.add(p);
            CompoundTag sent = o.getCompound("sent");
            for (String k : sent.getAllKeys()) s.sent.put(k, sent.getLong(k));
            for (int b : o.getIntArray("apart")) s.apart.add(b);
            for (Tag v : o.getList("inbox", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) v;
                // an item that no longer parses only loses the note: the goods stay in the shipping company's stock
                net.minecraft.world.item.ItemStack.parse(reg, e.get("i")).ifPresent(i -> s.inbox.add(new Delivery(e.getString("a"), e.getLong("b"), i, e.getInt("n"))));
            }
            for (Tag u : o.getList("sorters", Tag.TAG_COMPOUND)) s.sorters.add(((CompoundTag) u).getUUID("u"));
            for (Tag k : o.getList("bought", Tag.TAG_STRING)) s.bought.add(k.getAsString());
            d.sites.put(s.id, s);
        }
        return d;
    }
}
