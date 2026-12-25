/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Company share prices (daily history) and player holdings. */
public final class StockData extends SavedData {
    public static final String[] LISTED = {"skyline_metals", "keystone_steel", "bauxite_bay", "northfield_titanium", "apex_superalloys",
            "hartmann_machine_tools", "volt_wire", "redline_chemical", "atlas_aerospace", "northgate_arms", "helix_propulsion",
            "meridian_motors", "orbital_launch_services", "bluewater_shipping", "skyfield_robotics", "ironvale_defense"};
    public static final String[] TICKER = {"SKYM", "KEYS", "BXBY", "NTHF", "APEX", "HRTM", "VOLT", "REDL", "ATLS", "NGAR", "HELX", "MRDN", "OLSV", "BLUW", "SKYF", "IRVL"};
    private static final int[] START = {42, 38, 31, 66, 84, 57, 29, 47, 112, 61, 96, 35, 140, 53, 72, 88};
    public static final int HISTORY = 20;

    public final Map<String, List<Double>> hist = new LinkedHashMap<>();
    public final Map<UUID, Map<String, Long>> held = new HashMap<>();
    public long lastDay = -1;

    public static StockData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(StockData::new, StockData::load, null), "indc_stocks");
    }
    public static String ticker(String id) { for (int i = 0; i < LISTED.length; i++) if (LISTED[i].equals(id)) return TICKER[i]; return "?"; }
    public static boolean listed(String id) { for (String l : LISTED) if (l.equals(id)) return true; return false; }

    private void ensure() {
        for (int i = 0; i < LISTED.length; i++) if (!hist.containsKey(LISTED[i])) { List<Double> l = new ArrayList<>(); l.add((double) START[i]); hist.put(LISTED[i], l); }
    }
    public double price(String id) { ensure(); List<Double> l = hist.get(id); return l == null ? 0 : l.get(l.size() - 1); }
    public long shares(UUID u, String id) { return held.getOrDefault(u, Map.of()).getOrDefault(id, 0L); }

    /** Advance one day: random walk + contract awards today + events. Returns nothing; dividends handled by caller. */
    public void newDay(MinecraftServer s, long day, Map<String, Integer> awardsToday) {
        ensure();
        Random r = new Random(day * 4099L + 5);
        for (String id : LISTED) {
            List<Double> l = hist.get(id);
            double p = l.get(l.size() - 1);
            double move = (r.nextDouble() - 0.5) * 0.07 + 0.002;
            move += 0.012 * Math.min(4, awardsToday.getOrDefault(id, 0));
            if (id.equals("keystone_steel") && MarketEvents.has(day, MarketEvents.Type.STEEL_STRIKE)) move += 0.035;
            if ((id.equals("northgate_arms") || id.equals("helix_propulsion") || id.equals("ironvale_defense")) && MarketEvents.has(day, MarketEvents.Type.DEFENSE_BOOST)) move += 0.04;
            if (id.equals("bluewater_shipping") && MarketEvents.has(day, MarketEvents.Type.PORT_CLOSURE)) move -= 0.05;
            if (id.equals("meridian_motors") && MarketEvents.has(day, MarketEvents.Type.RUSH_ORDERS)) move += 0.03;
            if (id.equals(MarketEvents.saleSupplier(day))) move -= 0.02;
            // gentle pull back toward the starting price so nothing runs away
            double start = START[Arrays.asList(LISTED).indexOf(id)];
            move += (start - p) / start * 0.03;
            p = Math.max(start * 0.3, Math.min(start * 4, p * (1 + move)));
            l.add(Math.round(p * 100) / 100.0);
            while (l.size() > HISTORY) l.remove(0);
        }
        lastDay = day;
        setDirty();
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag hl = new ListTag();
        for (var e : hist.entrySet()) {
            CompoundTag c = new CompoundTag(); c.putString("id", e.getKey());
            ListTag v = new ListTag(); for (double d : e.getValue()) v.add(DoubleTag.valueOf(d));
            c.put("v", v); hl.add(c);
        }
        tag.put("hist", hl);
        ListTag pl = new ListTag();
        for (var e : held.entrySet()) {
            CompoundTag c = new CompoundTag(); c.putUUID("u", e.getKey());
            CompoundTag m = new CompoundTag(); for (var h : e.getValue().entrySet()) if (h.getValue() > 0) m.putLong(h.getKey(), h.getValue());
            c.put("m", m); pl.add(c);
        }
        tag.put("held", pl);
        tag.putLong("lastDay", lastDay);
        return tag;
    }
    public static StockData load(CompoundTag tag, HolderLookup.Provider reg) {
        StockData d = new StockData();
        for (Tag t : tag.getList("hist", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t; List<Double> l = new ArrayList<>();
            for (Tag v : c.getList("v", Tag.TAG_DOUBLE)) l.add(((DoubleTag) v).getAsDouble());
            d.hist.put(c.getString("id"), l);
        }
        for (Tag t : tag.getList("held", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t; Map<String, Long> m = new HashMap<>();
            CompoundTag mm = c.getCompound("m"); for (String k : mm.getAllKeys()) m.put(k, mm.getLong(k));
            d.held.put(c.getUUID("u"), m);
        }
        d.lastDay = tag.getLong("lastDay");
        return d;
    }
}
