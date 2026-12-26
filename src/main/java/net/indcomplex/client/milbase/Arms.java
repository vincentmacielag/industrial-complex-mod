/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.milbase;

import net.indcomplex.milbase.SpotKind;
import net.indcomplex.milbase.Weapon;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The weapons picked for buildings that are still to be ordered (Builders and Defenses). Kept on the client; the server prices them again. */
public final class Arms {
    /** building ("" in the Builders app, "f:cellX,cellZ" on the Defenses screen) -> spot id -> weapon */
    private final Map<String, Map<String, Weapon>> picks = new LinkedHashMap<>();
    public boolean load = true;

    /** A spot of a piece that takes a weapon, as the server offers it. */
    public record Spot(String id, String label, SpotKind kind) {}
    /** offer = [{id, label, kind}] from the Builders or Defenses data; empty with the service off. */
    public static List<Spot> spots(ListTag offer) {
        List<Spot> out = new java.util.ArrayList<>();
        for (Tag t : offer) { CompoundTag c = (CompoundTag) t; out.add(new Spot(c.getString("id"), c.getString("label"), SpotKind.valueOf(c.getString("kind")))); }
        return out;
    }
    public Weapon get(String building, String spot) { return picks.getOrDefault(building, Map.of()).getOrDefault(spot, Weapon.NONE); }
    public void set(String building, String spot, Weapon w) {
        Map<String, Weapon> m = picks.computeIfAbsent(building, k -> new LinkedHashMap<>());
        if (w == Weapon.NONE) m.remove(spot); else m.put(spot, w);
        if (m.isEmpty()) picks.remove(building);
    }
    public int count(String building) { return picks.getOrDefault(building, Map.of()).size(); }
    public boolean isEmpty() { return picks.isEmpty(); }
    public void clear() { picks.clear(); }
    /** Forgets buildings, and spots of them, that are no longer picked. still = building -> its spots now. */
    public void keep(Map<String, List<Spot>> still) {
        picks.keySet().retainAll(still.keySet());
        picks.forEach((b, m) -> m.keySet().removeIf(id -> still.get(b).stream().noneMatch(l -> l.id().equals(id))));
        picks.values().removeIf(Map::isEmpty);
    }
    /** Weapons, installation and first loads at today's prices; -1 while a price is not known. */
    public long total() {
        long n = 0;
        for (Map<String, Weapon> m : picks.values()) for (Weapon w : m.values()) { long p = BaseClient.price(w, load); if (p < 0) return -1; n += p; }
        return n;
    }
    /** Writes mounts [{spot, weapon}], load and mountPrice (what was shown) into an order. spot = its id, with "f:cellX,cellZ/" before it on the Defenses screen. Never without a known price. */
    public void write(CompoundTag order) {
        if (picks.isEmpty() || total() < 0) return;
        ListTag l = new ListTag();
        picks.forEach((b, m) -> m.forEach((spot, w) -> {
            CompoundTag c = new CompoundTag();
            c.putString("spot", b.isEmpty() ? spot : b + "/" + spot); c.putString("weapon", w.name());
            l.add(c);
        }));
        order.put("mounts", l);
        order.putBoolean("load", load);
        order.putLong("mountPrice", total());
    }
}
