/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.fort;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public class FortData extends SavedData {
    /** Saved by name. */
    public enum State { BUILDING, DONE, CANCELLED }

    /** One spot (or inside piece) of an order. */
    public static final class Item {
        public int number;                       // ring spot number, 0 = inside piece
        public int cellX, cellZ, from, to, floorY, tier;
        public FortGrid.Choice choice = FortGrid.Choice.NONE;
        public String wall = "";                 // construct catalogue wall id: fence, twall, hesco
        public long price;
        /** planned blocks in build order; state[i] indexes the order's palette; placed = how many are in the world */
        public long[] pos = new long[0];
        public int[] state = new int[0];
        public int placed;
        public boolean built;
        /** closed gate leaves; the recorded gate job that opens them (0 = none yet) */
        public long[] gate = new long[0];
        public int site;
        /** where a gun or a guard stands: kind -> positions */
        public final Map<String, long[]> marks = new LinkedHashMap<>();

        /** What a cancel pays back for this item: nothing once built, else the price minus the placed share. */
        public long unbuilt() {
            if (built) return 0;
            if (pos.length == 0) return price;
            int p = Math.max(0, Math.min(placed, pos.length));
            return price - (price * p + pos.length - 1) / pos.length;
        }
    }

    public static final class Order {
        public int id, claim, depth;             // depth: 0 outer ring, 1 one cell in
        public UUID owner;
        public String firm = "";
        public String payer;
        public State state = State.BUILDING;
        public long price, refunded;
        public boolean free;
        public int next, elapsed;                // the stepper: item being built, ticks spent on it
        public final List<Item> items = new ArrayList<>();
        /** block states as NbtUtils.writeBlockState tags */
        public final ListTag palette = new ListTag();

        public long total() { return items.stream().mapToLong(i -> i.price).sum(); }
        public long unbuilt() { return free || state != State.BUILDING ? 0 : Math.min(price, items.stream().mapToLong(Item::unbuilt).sum()); }
        /** Stops a running order. Returns the money to pay back; 0 the second time, when done, or for a free order. */
        public long cancel() {
            if (state != State.BUILDING) return 0;
            long back = unbuilt();
            refunded = back;
            state = State.CANCELLED;
            return back;
        }
    }

    public int nextId = 1;
    public final Map<Integer, Order> orders = new LinkedHashMap<>();
    /** per land owner: player names the guards leave alone */
    public final Map<UUID, Set<String>> guests = new LinkedHashMap<>();

    public static FortData get(ServerLevel any) {
        return any.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(FortData::new, FortData::load), "indcomplex_fort");
    }

    /** The order of this owner that is still building, or null. One at a time. */
    public Order running(UUID owner) {
        for (Order o : orders.values()) if (o.state == State.BUILDING && o.owner.equals(owner)) return o;
        return null;
    }

    /** Stores a new order and gives it its id. false (nothing stored, do not charge) when one is still building. */
    public boolean add(Order o) {
        if (running(o.owner) != null) return false;
        o.id = nextId++;
        orders.put(o.id, o);
        setDirty();
        return true;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("nextId", nextId);
        ListTag all = new ListTag();
        for (Order o : orders.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", o.id); c.putInt("claim", o.claim); c.putInt("depth", o.depth); c.putUUID("owner", o.owner);
            c.putString("firm", o.firm); if (o.payer != null) c.putString("payer", o.payer); c.putString("state", o.state.name());
            c.putLong("price", o.price); c.putLong("refunded", o.refunded); c.putBoolean("free", o.free);
            c.putInt("next", o.next); c.putInt("elapsed", o.elapsed);
            c.put("pal", o.palette.copy());
            ListTag items = new ListTag();
            for (Item i : o.items) {
                CompoundTag k = new CompoundTag();
                k.putIntArray("n", new int[]{i.number, i.cellX, i.cellZ, i.from, i.to, i.floorY, i.tier, i.placed});
                k.putString("choice", i.choice.name()); k.putString("wall", i.wall);
                k.putLong("price", i.price); k.putBoolean("built", i.built);
                k.putLongArray("pos", i.pos.clone()); k.putIntArray("st", i.state.clone());
                k.putLongArray("gate", i.gate.clone()); k.putInt("site", i.site);
                CompoundTag m = new CompoundTag(); i.marks.forEach((n, v) -> m.putLongArray(n, v.clone())); k.put("marks", m);
                items.add(k);
            }
            c.put("items", items);
            all.add(c);
        }
        t.put("orders", all);
        CompoundTag g = new CompoundTag();
        guests.forEach((who, names) -> {
            ListTag l = new ListTag();
            for (String n : names) l.add(StringTag.valueOf(n));
            g.put(who.toString(), l);
        });
        t.put("guests", g);
        return t;
    }

    public static FortData load(CompoundTag t, HolderLookup.Provider reg) {
        FortData d = new FortData();
        d.nextId = Math.max(1, t.getInt("nextId"));
        for (Tag x : t.getList("orders", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Order o = new Order();
            o.id = c.getInt("id"); o.claim = c.getInt("claim"); o.depth = c.getInt("depth"); o.owner = c.getUUID("owner");
            o.firm = c.getString("firm"); if (c.contains("payer")) o.payer = c.getString("payer"); o.state = State.valueOf(c.getString("state"));
            o.price = c.getLong("price"); o.refunded = c.getLong("refunded"); o.free = c.getBoolean("free");
            o.next = c.getInt("next"); o.elapsed = c.getInt("elapsed");
            for (Tag p : c.getList("pal", Tag.TAG_COMPOUND)) o.palette.add(p.copy());
            for (Tag y : c.getList("items", Tag.TAG_COMPOUND)) {
                CompoundTag k = (CompoundTag) y;
                Item i = new Item();
                int[] n = k.getIntArray("n");
                i.number = n[0]; i.cellX = n[1]; i.cellZ = n[2]; i.from = n[3]; i.to = n[4]; i.floorY = n[5]; i.tier = n[6]; i.placed = n[7];
                i.choice = FortGrid.Choice.valueOf(k.getString("choice")); i.wall = k.getString("wall");
                i.price = k.getLong("price"); i.built = k.getBoolean("built");
                i.pos = k.getLongArray("pos"); i.state = k.getIntArray("st");
                i.gate = k.getLongArray("gate"); i.site = k.getInt("site");
                CompoundTag m = k.getCompound("marks");
                for (String name : m.getAllKeys()) i.marks.put(name, m.getLongArray(name));
                o.items.add(i);
            }
            d.orders.put(o.id, o);
            d.nextId = Math.max(d.nextId, o.id + 1);
        }
        CompoundTag g = t.getCompound("guests");
        for (String who : g.getAllKeys()) {
            Set<String> names = new LinkedHashSet<>();
            for (Tag n : g.getList(who, Tag.TAG_STRING)) names.add(n.getAsString());
            d.guests.put(UUID.fromString(who), names);
        }
        return d;
    }
}
