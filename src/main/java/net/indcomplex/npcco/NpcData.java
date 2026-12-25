/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.npcco;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

final class NpcData extends SavedData {
    /** A facility that was begun: ground = its ground block, done = finished. */
    static final class Built { int ground, dx, dz; boolean done, wild; }
    static final class Order { UUID who; String company, item; int qty; long readyAt; }

    final Map<String, Built> built = new HashMap<>();
    final List<Order> orders = new ArrayList<>();

    static NpcData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(NpcData::new, NpcData::load), "indcomplex_npcco");
    }

    private static NpcData load(CompoundTag t, HolderLookup.Provider reg) {
        NpcData d = new NpcData();
        for (Tag x : t.getList("built", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Built b = new Built();
            b.ground = c.getInt("y"); b.done = c.getBoolean("done");
            b.dx = c.getInt("dx"); b.dz = c.getInt("dz"); b.wild = c.getBoolean("wild");
            d.built.put(c.getString("key"), b);
        }
        for (Tag x : t.getList("orders", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Order o = new Order();
            o.who = c.getUUID("who"); o.company = c.getString("co"); o.item = c.getString("item"); o.qty = c.getInt("qty"); o.readyAt = c.getLong("at");
            d.orders.add(o);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag b = new ListTag();
        built.forEach((k, v) -> { CompoundTag c = new CompoundTag(); c.putString("key", k); c.putInt("y", v.ground); c.putBoolean("done", v.done); c.putInt("dx", v.dx); c.putInt("dz", v.dz); c.putBoolean("wild", v.wild); b.add(c); });
        t.put("built", b);
        ListTag l = new ListTag();
        for (Order o : orders) {
            CompoundTag c = new CompoundTag();
            c.putUUID("who", o.who); c.putString("co", o.company); c.putString("item", o.item); c.putInt("qty", o.qty); c.putLong("at", o.readyAt);
            l.add(c);
        }
        t.put("orders", l);
        return t;
    }
}
