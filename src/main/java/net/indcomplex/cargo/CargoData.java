/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cargo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/**
 * Everything the shipping company owns, saved as "indc_carrier". Accounts are a player UUID as text, or "biz:&lt;id&gt;".
 * Goods are only ever here or in a player's inventory: store (warehouse or Loading Bay) to job (aboard) to store.
 */
public final class CargoData extends SavedData {
    public static final String NAME = "indc_carrier";
    /** Loading Bay store key. Every other store key is a place id. */
    public static final String BAY = "bay";
    /** A Loading Bay key: "bay" (no island yet), "bay@x,z" (the goods of one island) or a bay's own place id "bay:x,y,z". */
    public static boolean isBayKey(String key) { return key.equals(BAY) || key.startsWith("bay@") || key.startsWith("bay:"); }
    /** block to island, so hired workers asking slot by slot do not search the map each time */
    private final Map<Long, Integer> islands = new HashMap<>();

    public static final class Vehicle {
        public int id;
        public String account = "", place = "", status = "";
        public VehicleType type;
        public int condition = 100;
        public boolean autoRepair = true, hauling, sailEmpty = true;
        public final List<String> route = new ArrayList<>();
        /** who set hauling or the route: pays for the trips */
        public UUID setBy;
        public long paid;
        public CompoundTag item = new CompoundTag();
    }

    public static final class Crew {
        public int id;
        public String account = "", role = "", name = "";
    }

    public static final class Job {
        public int id, vehicle, crew, loader, loads;
        /** NPC firm: carrier = this job's own firm (CARRIED), or the one that takes the goods on after this truck trip (with then = where to). */
        public String carrier = "", then = "";
        public long carryFee;
        public JobKind kind;
        public String account = "", from = "", to = "", offer = "", cargo = "", status = "", home = "";
        public UUID dispatcher, boss;
        public Step step = Step.LOAD;
        public long stepStart, stepEnd, sentAt, due, arrives, pay, cost, escrow;
        /** planned ticks and costs per step: index = Step.ordinal() */
        public final long[] ticks = new long[Step.values().length], costs = new long[Step.values().length];
        public boolean storm, breakdown, turned, late, paid;
        /** a shipment with a truck leg at the far end: the port or airport it goes through there ("" = none), and that leg's part of the fee */
        public String via = "";
        public long doorFee;
        /** the port call fee of this job has been paid out */
        public boolean called;
        public final List<ItemStack> aboard = new ArrayList<>();
    }

    /** Profit over the hourly cap: paid out when that hour has come. */
    public static final class Held {
        public UUID boss;
        public String account = "", why = "";
        public long hour, amount;
    }

    public int nextId = 1;
    public final Map<Integer, Vehicle> vehicles = new LinkedHashMap<>();
    public final Map<Integer, Crew> crew = new LinkedHashMap<>();
    public final Map<Integer, Job> jobs = new LinkedHashMap<>();
    /** account to store key to slots */
    public final Map<String, Map<String, List<ItemStack>>> stores = new LinkedHashMap<>();
    public final Map<String, Set<String>> berths = new HashMap<>();
    public final Map<String, Set<Long>> bays = new HashMap<>();
    /** offer id to the game day it was taken */
    public final Map<String, Long> taken = new HashMap<>();
    /** person to (game hour to profit already counted in it) */
    public final Map<UUID, Map<Long, Long>> ledger = new HashMap<>();
    public final List<Held> held = new ArrayList<>();
    /** closed business account to the player it went to */
    public final Map<String, UUID> closed = new HashMap<>();
    /** business account to an owner seen last (in case a business vanishes without telling) */
    public final Map<String, UUID> owners = new HashMap<>();
    /** items that no longer parse (a removed mod): kept, never dropped */
    private final ListTag unreadable = new ListTag();

    public static CargoData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(CargoData::new, CargoData::load, null), NAME);
    }

    // ------------------------------------------------------------------ stores
    public List<ItemStack> store(String account, String key) { return raw(account, key(account, key)); }

    private List<ItemStack> raw(String account, String key) {
        return stores.computeIfAbsent(account, a -> new LinkedHashMap<>()).computeIfAbsent(key, k -> new ArrayList<>());
    }

    // Loading Bays: one store per island. The key names a block on the island, not the island's number, which a new map may change.
    private int island(BlockPos p) {
        return islands.computeIfAbsent(BlockPos.asLong(p.getX(), 0, p.getZ()), k -> Places.bay(p).landmass());
    }

    private static BlockPos anchor(String key) {
        String[] a = key.substring(4).split(",");
        return new BlockPos(Integer.parseInt(a[0]), 0, Integer.parseInt(a[1]));
    }

    public String key(String account, String key) {
        if (!isBayKey(key)) return key;
        adopt(account);
        BlockPos at = key.startsWith("bay:") ? Places.bayPos(key) : key.startsWith("bay@") ? anchor(key) : null;
        if (at == null) {
            List<BlockPos> l = bayList(account);
            if (l.isEmpty()) return BAY;
            at = l.get(0);
        }
        return islandKey(account, at);
    }

    private String islandKey(String account, BlockPos at) {
        int land = island(at);
        String found = null;
        Map<String, List<ItemStack>> m = stores.get(account);
        if (m != null) for (String k : new ArrayList<>(m.keySet())) {
            if (!k.startsWith("bay@") || island(anchor(k)) != land) continue;
            if (found == null) found = k;
            else { move(account, m.remove(k), found); setDirty(); }   // two stores now on one island (a new bridge or map)
        }
        return found != null ? found : "bay@" + at.getX() + "," + at.getZ();
    }

    /** A save from before the stores were per island: the shared goods go to the island of the first bay, once there is one. */
    public void adopt(String account) {
        Map<String, List<ItemStack>> m = stores.get(account);
        if (m == null || !m.containsKey(BAY)) return;
        List<BlockPos> l = bayList(account);
        if (l.isEmpty()) return;
        String to = islandKey(account, l.get(0));
        move(account, m.remove(BAY), to);
        setDirty();
    }

    /** All of one list into a store of this account; may stand over capacity, nothing is dropped. */
    private void move(String account, List<ItemStack> from, String to) {
        List<ItemStack> l = raw(account, to);
        if (l.isEmpty()) l.addAll(from);
        else for (ItemStack s : from) add(l, s, Integer.MAX_VALUE);
    }

    /** 043: up to n plain ones of a kind out of any store of this account; empty = there is none. */
    public ItemStack pull(String account, net.minecraft.world.item.Item it, int n) {
        for (List<ItemStack> l : stores.getOrDefault(account, Map.of()).values()) for (int i = 0; i < l.size(); i++) {
            ItemStack s = l.get(i);
            if (n <= 0 || !s.is(it) || !s.getComponentsPatch().isEmpty()) continue;
            ItemStack out = s.split(n);
            if (s.isEmpty()) l.remove(i);
            setDirty();
            return out;
        }
        return ItemStack.EMPTY;
    }

    /** Stacks in use. */
    public int used(String account, String key) {
        int n = 0;
        for (ItemStack s : store(account, key)) if (!s.isEmpty()) n++;
        return n;
    }

    /** Puts as much of the stack as fits into cap slots and shrinks it by that much. */
    public void insert(String account, String key, ItemStack stack, int cap) {
        if (stack.isEmpty()) return;
        List<ItemStack> l = store(account, key);
        int before = stack.getCount();
        add(l, stack, cap);
        if (stack.isEmpty() || stack.getCount() != before) setDirty();
    }

    private static void add(List<ItemStack> l, ItemStack stack, int cap) {
        for (ItemStack s : l) {
            if (stack.isEmpty()) break;
            if (s.isEmpty() || !ItemStack.isSameItemSameComponents(s, stack)) continue;
            int n = Math.min(stack.getCount(), s.getMaxStackSize() - s.getCount());
            if (n > 0) { s.grow(n); stack.shrink(n); }
        }
        for (int i = 0; i < l.size() && !stack.isEmpty(); i++) if (l.get(i).isEmpty()) l.set(i, stack.split(Math.min(stack.getCount(), stack.getMaxStackSize())));
        while (!stack.isEmpty() && l.size() < cap) l.add(stack.split(Math.min(stack.getCount(), stack.getMaxStackSize())));
    }

    // ------------------------------------------------------------------ a closed business hands everything to its closing owner
    public void handOver(String bizAccount, UUID owner) {
        String to = owner.toString();
        adopt(bizAccount);
        closed.put(bizAccount, owner);
        owners.remove(bizAccount);
        for (Vehicle v : vehicles.values()) if (v.account.equals(bizAccount)) { v.account = to; v.setBy = owner; }
        for (Crew c : crew.values()) if (c.account.equals(bizAccount)) c.account = to;
        for (Job j : jobs.values()) if (j.account.equals(bizAccount)) { j.account = to; j.dispatcher = owner; }
        for (Held h : held) if (h.account.equals(bizAccount)) h.account = to;
        Map<String, List<ItemStack>> m = stores.remove(bizAccount);
        if (m != null) for (var e : m.entrySet())
            for (ItemStack s : e.getValue()) insert(to, e.getKey(), s.copy(), Integer.MAX_VALUE);   // may stand over capacity: nothing is dropped
        Set<String> b = berths.remove(bizAccount);
        if (b != null) berths.computeIfAbsent(to, k -> new HashSet<>()).addAll(b);
        Set<Long> bb = bays.remove(bizAccount);
        if (bb != null) bays.computeIfAbsent(to, k -> new HashSet<>()).addAll(bb);
        setDirty();
    }

    // ------------------------------------------------------------------ save and load
    private static CompoundTag stackTag(ItemStack s, int slot, HolderLookup.Provider reg) {
        CompoundTag c = new CompoundTag();
        c.putInt("slot", slot);
        c.put("item", s.save(reg));
        return c;
    }

    private static ListTag strings(Collection<String> l) {
        ListTag t = new ListTag();
        for (String s : l) t.add(StringTag.valueOf(s));
        return t;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        tag.putInt("next", nextId);
        ListTag vl = new ListTag();
        for (Vehicle v : vehicles.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", v.id); c.putString("acc", v.account); c.putString("type", v.type.id); c.putString("place", v.place); c.putString("status", v.status);
            c.putInt("cond", v.condition); c.putLong("paid", v.paid); c.putBoolean("repair", v.autoRepair); c.putBoolean("haul", v.hauling); c.putBoolean("empty", v.sailEmpty);
            c.put("route", strings(v.route));
            if (v.setBy != null) c.putUUID("by", v.setBy);
            c.put("item", v.item.copy());
            vl.add(c);
        }
        tag.put("vehicles", vl);
        ListTag cl = new ListTag();
        for (Crew m : crew.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", m.id); c.putString("acc", m.account); c.putString("role", m.role); c.putString("name", m.name);
            cl.add(c);
        }
        tag.put("crew", cl);
        ListTag jl = new ListTag();
        for (Job j : jobs.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", j.id); c.putInt("veh", j.vehicle); c.putInt("crew", j.crew); c.putInt("loads", j.loads); c.putString("kind", j.kind.name());
            c.putString("acc", j.account); c.putString("from", j.from); c.putString("to", j.to); c.putString("offer", j.offer); c.putString("cargo", j.cargo);
            c.putString("status", j.status); c.putString("home", j.home); c.putInt("loader", j.loader); c.putString("carrier", j.carrier); c.putString("then", j.then); c.putLong("fee", j.carryFee);
            c.putString("via", j.via); c.putLong("door", j.doorFee);
            c.putUUID("disp", j.dispatcher); c.putUUID("boss", j.boss);
            c.putString("step", j.step.name());
            c.putLong("s0", j.stepStart); c.putLong("s1", j.stepEnd); c.putLong("sent", j.sentAt); c.putLong("due", j.due); c.putLong("arr", j.arrives);
            c.putLong("pay", j.pay); c.putLong("cost", j.cost); c.putLong("escrow", j.escrow);
            c.putLongArray("ticks", j.ticks.clone()); c.putLongArray("costs", j.costs.clone());
            c.putBoolean("storm", j.storm); c.putBoolean("broke", j.breakdown); c.putBoolean("turned", j.turned); c.putBoolean("late", j.late); c.putBoolean("paid", j.paid); c.putBoolean("called", j.called);
            ListTag al = new ListTag();
            int i = 0;
            for (ItemStack s : j.aboard) if (!s.isEmpty()) al.add(stackTag(s, i++, reg));
            c.put("aboard", al);
            jl.add(c);
        }
        tag.put("jobs", jl);
        ListTag sl = new ListTag();
        for (var a : stores.entrySet()) for (var k : a.getValue().entrySet()) {
            ListTag il = new ListTag();
            List<ItemStack> l = k.getValue();
            for (int i = 0; i < l.size(); i++) if (!l.get(i).isEmpty()) il.add(stackTag(l.get(i), i, reg));
            if (il.isEmpty()) continue;
            CompoundTag c = new CompoundTag();
            c.putString("acc", a.getKey()); c.putString("key", k.getKey()); c.put("items", il);
            sl.add(c);
        }
        tag.put("stores", sl);
        CompoundTag bt = new CompoundTag();
        for (var e : berths.entrySet()) bt.put(e.getKey(), strings(e.getValue()));
        tag.put("berths", bt);
        CompoundTag by = new CompoundTag();
        for (var e : bays.entrySet()) by.putLongArray(e.getKey(), e.getValue().stream().mapToLong(Long::longValue).toArray());
        tag.put("bays", by);
        CompoundTag tk = new CompoundTag();
        for (var e : taken.entrySet()) tk.putLong(e.getKey(), e.getValue());
        tag.put("taken", tk);
        CompoundTag lg = new CompoundTag();
        for (var e : ledger.entrySet()) {
            CompoundTag c = new CompoundTag();
            for (var h : e.getValue().entrySet()) c.putLong(Long.toString(h.getKey()), h.getValue());
            lg.put(e.getKey().toString(), c);
        }
        tag.put("ledger", lg);
        ListTag hl = new ListTag();
        for (Held h : held) {
            CompoundTag c = new CompoundTag();
            c.putUUID("boss", h.boss); c.putString("acc", h.account); c.putString("why", h.why); c.putLong("hour", h.hour); c.putLong("amt", h.amount);
            hl.add(c);
        }
        tag.put("held", hl);
        CompoundTag cd = new CompoundTag();
        for (var e : closed.entrySet()) cd.putUUID(e.getKey(), e.getValue());
        tag.put("closed", cd);
        CompoundTag ow = new CompoundTag();
        for (var e : owners.entrySet()) ow.putUUID(e.getKey(), e.getValue());
        tag.put("owners", ow);
        tag.put("unreadable", unreadable.copy());
        return tag;
    }

    private ItemStack read(CompoundTag c, HolderLookup.Provider reg) {
        ItemStack s = ItemStack.parse(reg, c.getCompound("item")).orElse(ItemStack.EMPTY);
        if (s.isEmpty()) unreadable.add(c.copy());
        return s;
    }

    public static CargoData load(CompoundTag tag, HolderLookup.Provider reg) {
        CargoData d = new CargoData();
        d.nextId = Math.max(1, tag.getInt("next"));
        for (Tag t : tag.getList("unreadable", Tag.TAG_COMPOUND)) d.unreadable.add(t.copy());
        for (Tag t : tag.getList("vehicles", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Vehicle v = new Vehicle();
            v.type = VehicleType.of(c.getString("type"));
            if (v.type == null) continue;
            v.id = c.getInt("id"); v.account = c.getString("acc"); v.place = c.getString("place"); v.status = c.getString("status");
            v.paid = c.getLong("paid"); v.condition = c.getInt("cond"); v.autoRepair = c.getBoolean("repair"); v.hauling = c.getBoolean("haul"); v.sailEmpty = c.getBoolean("empty");
            for (Tag s : c.getList("route", Tag.TAG_STRING)) v.route.add(s.getAsString());
            if (c.hasUUID("by")) v.setBy = c.getUUID("by");
            v.item = c.getCompound("item").copy();
            d.vehicles.put(v.id, v);
        }
        for (Tag t : tag.getList("crew", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Crew m = new Crew();
            m.id = c.getInt("id"); m.account = c.getString("acc"); m.role = c.getString("role"); m.name = c.getString("name");
            d.crew.put(m.id, m);
        }
        for (Tag t : tag.getList("jobs", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Job j = new Job();
            j.id = c.getInt("id"); j.vehicle = c.getInt("veh"); j.crew = c.getInt("crew"); j.loads = c.getInt("loads"); j.kind = JobKind.valueOf(c.getString("kind"));
            j.account = c.getString("acc"); j.from = c.getString("from"); j.to = c.getString("to"); j.offer = c.getString("offer"); j.cargo = c.getString("cargo");
            j.status = c.getString("status"); j.home = c.getString("home"); j.loader = c.getInt("loader"); j.carrier = c.getString("carrier"); j.then = c.getString("then"); j.carryFee = c.getLong("fee");
            j.via = c.getString("via"); j.doorFee = c.getLong("door");
            j.dispatcher = c.getUUID("disp"); j.boss = c.getUUID("boss");
            j.step = Step.valueOf(c.getString("step"));
            j.stepStart = c.getLong("s0"); j.stepEnd = c.getLong("s1"); j.sentAt = c.getLong("sent"); j.due = c.getLong("due"); j.arrives = c.getLong("arr");
            j.pay = c.getLong("pay"); j.cost = c.getLong("cost"); j.escrow = c.getLong("escrow");
            long[] a = c.getLongArray("ticks"), b = c.getLongArray("costs");
            System.arraycopy(a, 0, j.ticks, 0, Math.min(a.length, j.ticks.length));
            System.arraycopy(b, 0, j.costs, 0, Math.min(b.length, j.costs.length));
            j.storm = c.getBoolean("storm"); j.breakdown = c.getBoolean("broke"); j.turned = c.getBoolean("turned"); j.late = c.getBoolean("late"); j.paid = c.getBoolean("paid"); j.called = c.getBoolean("called");
            for (Tag s : c.getList("aboard", Tag.TAG_COMPOUND)) {
                ItemStack st = d.read((CompoundTag) s, reg);
                if (!st.isEmpty()) j.aboard.add(st);
            }
            d.jobs.put(j.id, j);
        }
        for (Tag t : tag.getList("stores", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            List<ItemStack> l = d.raw(c.getString("acc"), c.getString("key"));
            for (Tag s : c.getList("items", Tag.TAG_COMPOUND)) {
                ItemStack st = d.read((CompoundTag) s, reg);
                if (st.isEmpty()) continue;
                int slot = ((CompoundTag) s).getInt("slot");
                while (l.size() <= slot) l.add(ItemStack.EMPTY);
                l.set(slot, st);
            }
        }
        CompoundTag bt = tag.getCompound("berths");
        for (String k : bt.getAllKeys()) for (Tag s : bt.getList(k, Tag.TAG_STRING)) d.berths.computeIfAbsent(k, x -> new HashSet<>()).add(s.getAsString());
        CompoundTag by = tag.getCompound("bays");
        for (String k : by.getAllKeys()) for (long p : by.getLongArray(k)) d.bays.computeIfAbsent(k, x -> new HashSet<>()).add(p);
        CompoundTag tk = tag.getCompound("taken");
        for (String k : tk.getAllKeys()) d.taken.put(k, tk.getLong(k));
        CompoundTag lg = tag.getCompound("ledger");
        for (String k : lg.getAllKeys()) {
            CompoundTag c = lg.getCompound(k);
            Map<Long, Long> m = new HashMap<>();
            for (String h : c.getAllKeys()) m.put(Long.parseLong(h), c.getLong(h));
            d.ledger.put(UUID.fromString(k), m);
        }
        for (Tag t : tag.getList("held", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Held h = new Held();
            h.boss = c.getUUID("boss"); h.account = c.getString("acc"); h.why = c.getString("why"); h.hour = c.getLong("hour"); h.amount = c.getLong("amt");
            d.held.add(h);
        }
        CompoundTag cd = tag.getCompound("closed");
        for (String k : cd.getAllKeys()) d.closed.put(k, cd.getUUID(k));
        CompoundTag ow = tag.getCompound("owners");
        for (String k : ow.getAllKeys()) d.owners.put(k, ow.getUUID(k));
        return d;
    }

    /** Loading Bay positions of an account. */
    public List<BlockPos> bayList(String account) {
        List<BlockPos> l = new ArrayList<>();
        for (long p : bays.getOrDefault(account, Set.of())) l.add(BlockPos.of(p));
        l.sort(Comparator.naturalOrder());
        return l;
    }
}
