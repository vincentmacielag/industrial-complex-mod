/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.clients;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class ClientData extends SavedData {
    /** Something a customer offers one seller, not yet accepted. */
    public static final class Offer {
        public String item = "";
        public int qty, rounds = 1;
        public long price, expires;   // price: one delivery
    }
    /** An awarded customer contract being watched until it ends. */
    public static final class Run {
        public String seller = "", customer = "";
        public UUID who;
        public boolean direct;
        public int round = 1, rounds = 1;
        public String account = "";
        public boolean managed;       // a hired manager took it
        public long price;   // one delivery, as agreed (the contract's own figure can grow by an express bonus)
    }

    public final Map<String, Integer> trust = new HashMap<>(), delivered = new HashMap<>(), made = new HashMap<>();   // keys "seller|customer"
    public final Map<String, Long> cool = new HashMap<>();
    public final Map<String, Offer> offers = new HashMap<>();
    public final Map<Integer, Run> runs = new LinkedHashMap<>();
    public final Map<UUID, String> sellers = new HashMap<>();   // the seller each player last traded as

    public static ClientData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(ClientData::new, ClientData::load), "indc_clients");
    }

    private static CompoundTag nums(Map<String, ? extends Number> m) {
        CompoundTag t = new CompoundTag();
        m.forEach((k, v) -> t.putLong(k, v.longValue()));
        return t;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        tag.put("trust", nums(trust)); tag.put("delivered", nums(delivered)); tag.put("made", nums(made)); tag.put("cool", nums(cool));
        CompoundTag os = new CompoundTag();
        offers.forEach((k, o) -> {
            CompoundTag c = new CompoundTag();
            c.putString("item", o.item); c.putInt("qty", o.qty); c.putInt("rounds", o.rounds); c.putLong("price", o.price); c.putLong("expires", o.expires);
            os.put(k, c);
        });
        tag.put("offers", os);
        ListTag rs = new ListTag();
        runs.forEach((id, r) -> {
            CompoundTag c = new CompoundTag();
            c.putInt("cid", id); c.putString("seller", r.seller); c.putString("customer", r.customer); c.putUUID("who", r.who);
            c.putBoolean("direct", r.direct); c.putInt("round", r.round); c.putInt("rounds", r.rounds); c.putLong("price", r.price);
            c.putString("account", r.account); c.putBoolean("managed", r.managed);
            rs.add(c);
        });
        tag.put("runs", rs);
        CompoundTag ss = new CompoundTag();
        sellers.forEach((u, s) -> ss.putString(u.toString(), s));
        tag.put("sellers", ss);
        return tag;
    }

    public static ClientData load(CompoundTag tag, HolderLookup.Provider reg) {
        ClientData d = new ClientData();
        for (String k : tag.getCompound("trust").getAllKeys()) d.trust.put(k, (int) tag.getCompound("trust").getLong(k));
        for (String k : tag.getCompound("delivered").getAllKeys()) d.delivered.put(k, (int) tag.getCompound("delivered").getLong(k));
        for (String k : tag.getCompound("made").getAllKeys()) d.made.put(k, (int) tag.getCompound("made").getLong(k));
        for (String k : tag.getCompound("cool").getAllKeys()) d.cool.put(k, tag.getCompound("cool").getLong(k));
        for (String k : tag.getCompound("offers").getAllKeys()) {
            CompoundTag c = tag.getCompound("offers").getCompound(k);
            Offer o = new Offer();
            o.item = c.getString("item"); o.qty = c.getInt("qty"); o.rounds = c.getInt("rounds"); o.price = c.getLong("price"); o.expires = c.getLong("expires");
            d.offers.put(k, o);
        }
        for (Tag t : tag.getList("runs", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Run r = new Run();
            r.seller = c.getString("seller"); r.customer = c.getString("customer"); r.who = c.getUUID("who");
            r.direct = c.getBoolean("direct"); r.round = c.getInt("round"); r.rounds = c.getInt("rounds"); r.price = c.getLong("price");
            r.account = c.getString("account"); r.managed = c.getBoolean("managed");
            d.runs.put(c.getInt("cid"), r);
        }
        for (String k : tag.getCompound("sellers").getAllKeys()) d.sellers.put(UUID.fromString(k), tag.getCompound("sellers").getString(k));
        return d;
    }
}
