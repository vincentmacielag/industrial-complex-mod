/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Everything in transit, saved with the world: goods are never lost on restart, logout or unloaded chunks. */
public final class ShipData extends SavedData {
    public static final int HELD = 0, TRANSIT = 1, ARRIVED = 2, CARRY = 3;   // CARRY = the owner carries it on foot

    public static final class Shipment {
        public int id, stage, kind;           // kind 0 = purchase, 1 = contract
        public UUID owner; public String ownerName = "";
        public String method = "", title = "", from = "";
        public final List<ItemStack> items = new ArrayList<>();
        public long created, eta, fee, value, pay, depart;   // depart = game time the freight train leaves (0 = n/a)
        public int dist, secs, contractId = -1;
        public long contractDeliverBy;
        public double bonus;
        public boolean cod;   // the fee was not paid at booking: it comes out of the contract's pay
        public boolean insured = true, robbed, sceneDone;
        public long dest = Long.MIN_VALUE;    // BlockPos.asLong, MIN_VALUE = none
        public String destName = "";
        public long origin = Long.MIN_VALUE;   // where the goods start (purchase: the market; contract: the pickup spot)
        public String originName = "";
        public BlockPos originPos() { return origin == Long.MIN_VALUE ? null : BlockPos.of(origin); }

        public int count() { int n = 0; for (ItemStack s : items) n += s.getCount(); return n; }
        public BlockPos destPos() { return dest == Long.MIN_VALUE ? null : BlockPos.of(dest); }

        CompoundTag save(HolderLookup.Provider reg) {
            CompoundTag t = new CompoundTag();
            t.putInt("id", id); t.putInt("stage", stage); t.putInt("kind", kind); t.putUUID("o", owner); t.putString("on", ownerName);
            t.putString("m", method); t.putString("title", title); t.putString("from", from);
            ListTag l = new ListTag(); for (ItemStack s : items) l.add(s.save(reg)); t.put("items", l);
            t.putLong("created", created); t.putLong("eta", eta); t.putLong("fee", fee); t.putLong("value", value); t.putLong("pay", pay);
            t.putInt("dist", dist); t.putInt("secs", secs); t.putInt("cid", contractId); t.putLong("cdb", contractDeliverBy);
            t.putDouble("bonus", bonus); t.putBoolean("cod", cod); t.putBoolean("ins", insured); t.putBoolean("rob", robbed); t.putBoolean("scene", sceneDone);
            t.putLong("dest", dest); t.putString("dn", destName); t.putLong("orig", origin); t.putLong("dep", depart); t.putString("on2", originName);
            return t;
        }
        static Shipment load(CompoundTag t, HolderLookup.Provider reg) {
            Shipment s = new Shipment();
            s.id = t.getInt("id"); s.stage = t.getInt("stage"); s.kind = t.getInt("kind"); s.owner = t.getUUID("o"); s.ownerName = t.getString("on");
            s.method = t.getString("m"); s.title = t.getString("title"); s.from = t.getString("from");
            for (Tag x : t.getList("items", Tag.TAG_COMPOUND)) { ItemStack st = ItemStack.parseOptional(reg, (CompoundTag) x); if (!st.isEmpty()) s.items.add(st); }
            s.created = t.getLong("created"); s.eta = t.getLong("eta"); s.fee = t.getLong("fee"); s.value = t.getLong("value"); s.pay = t.getLong("pay");
            s.dist = t.getInt("dist"); s.secs = t.getInt("secs"); s.contractId = t.getInt("cid"); s.contractDeliverBy = t.getLong("cdb");
            s.bonus = t.getDouble("bonus"); s.cod = t.getBoolean("cod"); s.insured = t.getBoolean("ins"); s.robbed = t.getBoolean("rob"); s.sceneDone = t.getBoolean("scene");
            s.dest = t.getLong("dest"); s.destName = t.getString("dn");
            s.depart = t.getLong("dep"); s.origin = t.contains("orig") ? t.getLong("orig") : Long.MIN_VALUE; s.originName = t.getString("on2");
            return s;
        }
    }

    public record Pad(long pos, UUID owner, String name) {}
    /** A place where people can buy a ticket or goods can be handed to a ship: kind "harbour", "airfield" or "market". counter = the Ticket Counter block (MIN_VALUE = not built yet). */
    public static final class Stop {
        public long pos; public String name, nation, kind; public long counter = Long.MIN_VALUE;
        public Stop(long pos, String name, String nation, String kind) { this.pos = pos; this.name = name; this.nation = nation; this.kind = kind; }
        public BlockPos at() { return BlockPos.of(pos); }
    }
    public final List<Stop> stops = new ArrayList<>();

    /** one traveller's fare while the flight is in the air: it goes back to whoever paid unless the traveller lands */
    public record Fare(UUID who, UUID payer, String biz, long amount, String to) {}
    public final List<Fare> fares = new ArrayList<>();
    public final Map<UUID, String> fareNotes = new HashMap<>();   // refund lines for players who were not there to read them

    public final List<Shipment> list = new ArrayList<>();
    public final List<Pad> pads = new ArrayList<>();
    public final Map<UUID, String> auto = new HashMap<>();   // big purchases: default method per player ("" = ask)
    public final Map<Integer, Long> lotPads = new HashMap<>();   // park lot id -> landing spot of its roof helipad
    public int nextId = 1;

    public static ShipData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ShipData::new, ShipData::load, null), "indc_shipping");
    }
    public Shipment find(int id) { for (Shipment s : list) if (s.id == id) return s; return null; }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag(); for (Shipment s : list) l.add(s.save(reg)); tag.put("list", l);
        ListTag p = new ListTag();
        for (Pad d : pads) { CompoundTag c = new CompoundTag(); c.putLong("p", d.pos()); c.putUUID("o", d.owner()); c.putString("n", d.name()); p.add(c); }
        tag.put("pads", p);
        CompoundTag a = new CompoundTag(); for (var e : auto.entrySet()) a.putString(e.getKey().toString(), e.getValue()); tag.put("auto", a);
        CompoundTag lp = new CompoundTag(); for (var e : lotPads.entrySet()) lp.putLong("" + e.getKey(), e.getValue()); tag.put("lotpads", lp);
        ListTag sl = new ListTag();
        for (Stop st : stops) { CompoundTag c = new CompoundTag(); c.putLong("p", st.pos); c.putString("n", st.name); c.putString("na", st.nation); c.putString("k", st.kind); c.putLong("c", st.counter); sl.add(c); }
        tag.put("stops", sl);
        ListTag fl = new ListTag();
        for (Fare x : fares) { CompoundTag c = new CompoundTag(); c.putUUID("w", x.who()); c.putUUID("p", x.payer()); c.putString("b", x.biz()); c.putLong("a", x.amount()); c.putString("t", x.to()); fl.add(c); }
        tag.put("fares", fl);
        CompoundTag fn = new CompoundTag(); for (var e : fareNotes.entrySet()) fn.putString(e.getKey().toString(), e.getValue()); tag.put("farenotes", fn);
        tag.putInt("next", nextId);
        return tag;
    }
    public static ShipData load(CompoundTag tag, HolderLookup.Provider reg) {
        ShipData d = new ShipData();
        for (Tag x : tag.getList("list", Tag.TAG_COMPOUND)) { try { d.list.add(Shipment.load((CompoundTag) x, reg)); } catch (Exception ignored) { } }
        for (Tag x : tag.getList("pads", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; d.pads.add(new Pad(c.getLong("p"), c.getUUID("o"), c.getString("n"))); }
        CompoundTag a = tag.getCompound("auto");
        for (String k : a.getAllKeys()) { try { d.auto.put(UUID.fromString(k), a.getString(k)); } catch (Exception ignored) { } }
        CompoundTag lp = tag.getCompound("lotpads"); for (String k : lp.getAllKeys()) { try { d.lotPads.put(Integer.parseInt(k), lp.getLong(k)); } catch (Exception ignored) { } }
        for (Tag x : tag.getList("stops", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; Stop st = new Stop(c.getLong("p"), c.getString("n"), c.getString("na"), c.getString("k")); st.counter = c.contains("c") ? c.getLong("c") : Long.MIN_VALUE; d.stops.add(st); }
        for (Tag x : tag.getList("fares", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; d.fares.add(new Fare(c.getUUID("w"), c.getUUID("p"), c.getString("b"), c.getLong("a"), c.getString("t"))); }
        CompoundTag fn = tag.getCompound("farenotes"); for (String k : fn.getAllKeys()) { try { d.fareNotes.put(UUID.fromString(k), fn.getString(k)); } catch (Exception ignored) { } }
        d.nextId = Math.max(1, tag.getInt("next"));
        return d;
    }
}
