/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.core.Companies;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** World-wide contract board (shared by all players) and the player-to-player exchange listings. */
public final class ContractBoard extends SavedData {
    public static final long DAY = 24000L;
    public static final int BID = 0, QUICK = 1, ORBITAL = 2, EXPORT = 3;
    public static final int S_BIDDING = 0, S_AWARDED = 1, S_LOST = 2, S_DONE = 3, S_FAILED = 4, S_EXPIRED = 5, S_LOADED = 6;

    public static final class Contract {
        public int id, kind, qty, minGrade = -1, tier, state;
        public String issuer, item;
        public long budget, closeAt, deliverBy, endedAt, dock;
        public boolean rush;
        public long advanced;   // 043 yard: paid so far on a warship order (YardDeals)
        public boolean launchOnly;
        public int delivered;
        public int own;   // units handed over that carry the own-chips mark
        public String mark = "";
        public final Map<UUID, Long> bids = new LinkedHashMap<>();
        public final Map<UUID, String> bidderNames = new HashMap<>();
        public final Set<UUID> excused = new HashSet<>();
        public UUID winner;              // player winner, null if rival or none
        public String winnerName = "";   // player or rival company name
        public long winBid;

        CompoundTag save() {
            CompoundTag c = new CompoundTag();
            c.putInt("id", id); c.putInt("kind", kind); c.putInt("qty", qty); c.putInt("minG", minGrade); c.putInt("tier", tier); c.putInt("state", state);
            c.putString("issuer", issuer); c.putString("item", item);
            c.putLong("budget", budget); c.putLong("closeAt", closeAt); c.putLong("deliverBy", deliverBy); c.putLong("endedAt", endedAt); if (advanced != 0) c.putLong("advanced", advanced); c.putLong("dock", dock); c.putBoolean("rush", rush); c.putBoolean("launchOnly", launchOnly); c.putInt("deliv", delivered);
            ListTag b = new ListTag();
            for (var e : bids.entrySet()) {
                CompoundTag x = new CompoundTag(); x.putUUID("u", e.getKey()); x.putLong("v", e.getValue());
                x.putString("n", bidderNames.getOrDefault(e.getKey(), "")); b.add(x);
            }
            c.put("bids", b);
            c.putInt("own", own);
            if (!mark.isEmpty()) c.putString("mark", mark);
            c.putInt("ver", 2);
            ListTag ex = new ListTag();
            for (UUID u : excused) { CompoundTag x = new CompoundTag(); x.putUUID("u", u); ex.add(x); }
            c.put("excused", ex);
            if (winner != null) c.putUUID("winner", winner);
            c.putString("wname", winnerName); c.putLong("winBid", winBid);
            return c;
        }
        static Contract load(CompoundTag c) {
            Contract k = new Contract();
            k.id = c.getInt("id"); k.kind = c.getInt("kind"); k.qty = c.getInt("qty"); k.minGrade = c.getInt("minG"); k.tier = c.getInt("tier"); k.state = c.getInt("state");
            k.issuer = c.getString("issuer"); k.item = c.getString("item");
            k.budget = c.getLong("budget"); k.closeAt = c.getLong("closeAt"); k.deliverBy = c.getLong("deliverBy"); k.endedAt = c.getLong("endedAt"); k.dock = c.getLong("dock"); k.rush = c.getBoolean("rush"); k.delivered = c.getInt("deliv");
            for (Tag t : c.getList("bids", Tag.TAG_COMPOUND)) {
                CompoundTag x = (CompoundTag) t; UUID u = x.getUUID("u");
                k.bids.put(u, x.getLong("v")); k.bidderNames.put(u, x.getString("n"));
            }
            if (c.hasUUID("winner")) k.winner = c.getUUID("winner");
            k.winnerName = c.getString("wname"); k.winBid = c.getLong("winBid");
            k.launchOnly = c.getBoolean("launchOnly"); k.advanced = c.getLong("advanced");
            k.own = c.getInt("own");
            k.mark = c.getString("mark");
            for (Tag t : c.getList("excused", Tag.TAG_COMPOUND)) k.excused.add(((CompoundTag) t).getUUID("u"));
            if (!c.contains("ver") && OrderPay.special(k.item)) {   // saved by an older version
                if (k.state == S_AWARDED && k.winner != null) k.excused.add(k.winner);
                if (k.state == S_BIDDING) k.excused.addAll(k.bids.keySet());
            }
            if (c.getInt("ver") < 2 && (k.item.equals("indcomplex:sam_launcher") || k.item.equals("indcomplex:radar_dish"))) {   // 042: taken before their recipe changed
                if (k.state == S_AWARDED && k.winner != null) k.excused.add(k.winner);
                if (k.state == S_BIDDING) k.excused.addAll(k.bids.keySet());
            }
            return k;
        }
    }

    public static final class Listing {
        public int id;
        public UUID seller;
        public String sellerName = "";
        public ItemStack stack = ItemStack.EMPTY;
        public long price;
        public long listedAt;
    }

    public final List<Contract> contracts = new ArrayList<>();
    public final List<Listing> listings = new ArrayList<>();
    public int nextId = 1, nextListing = 1;
    public long lastDay = -1;
    /** Ship and aircraft places held empty after a player win: the real time (epoch ms) each one opens again. */
    public final List<Long> shipWaits = new ArrayList<>(), airWaits = new ArrayList<>(), fabWaits = new ArrayList<>(), drugWaits = new ArrayList<>(), airdefWaits = new ArrayList<>();
    /** Set after loading and on a new day: Contracts.fill adds the missing orders over the next ticks. Not saved. */
    public transient boolean filling = true;

    public static ContractBoard get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ContractBoard::new, ContractBoard::load, null), "indc_contracts");
    }

    public Contract find(int id) { for (Contract c : contracts) if (c.id == id) return c; return null; }
    public Listing findListing(int id) { for (Listing l : listings) if (l.id == id) return l; return null; }

    /** Rival shops bid 0.72-1.0 x budget, deterministic per contract. Returns company id -> bid. */
    public static Map<String, Long> rivalBids(Contract c) {
        List<String> rivals = new ArrayList<>();
        for (Companies.Company co : Companies.ALL.values()) if (co.kind() == Companies.Kind.RIVAL) rivals.add(co.id());
        Random r = new Random(c.id * 7717L + c.budget);
        Collections.shuffle(rivals, r);
        int n = 2 + r.nextInt(3);
        Map<String, Long> out = new LinkedHashMap<>();
        long floor = Math.min(c.budget, c.launchOnly ? OrderPay.shipFloor(c.item, c.qty) : 0);   // no rival builds a ship for less than the harbour pays
        for (int i = 0; i < n && i < rivals.size(); i++) out.put(rivals.get(i), Math.max(Math.max(1, floor), Math.round(c.budget * (0.72 + 0.28 * r.nextDouble()))));
        return net.indcomplex.prog3.Rivals.named(c, out);
    }

    // ---- save / load
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag cl = new ListTag(); for (Contract c : contracts) cl.add(c.save());
        tag.put("contracts", cl);
        ListTag ll = new ListTag();
        for (Listing l : listings) {
            CompoundTag x = new CompoundTag();
            x.putInt("id", l.id); x.putUUID("seller", l.seller); x.putString("sn", l.sellerName);
            x.putLong("price", l.price); x.putLong("at", l.listedAt);
            x.put("stack", l.stack.save(reg));
            ll.add(x);
        }
        tag.put("listings", ll);
        tag.putInt("nextId", nextId); tag.putInt("nextListing", nextListing); tag.putLong("lastDay", lastDay);
        tag.putLongArray("shipWaits", shipWaits); tag.putLongArray("airWaits", airWaits); tag.putLongArray("fabWaits", fabWaits); tag.putLongArray("drugWaits", drugWaits); tag.putLongArray("airdefWaits", airdefWaits);
        return tag;
    }
    public static ContractBoard load(CompoundTag tag, HolderLookup.Provider reg) {
        ContractBoard b = new ContractBoard();
        for (Tag t : tag.getList("contracts", Tag.TAG_COMPOUND)) b.contracts.add(Contract.load((CompoundTag) t));
        int old = 0, acc = 0;
        StringBuilder accepted = new StringBuilder();
        for (Tag t : tag.getList("contracts", Tag.TAG_COMPOUND)) if (!((CompoundTag) t).contains("ver")) old++;
        if (old > 0) {
            for (Contract c : b.contracts) if (c.state == S_AWARDED || c.state == S_LOADED) {
                acc++;
                accepted.append(" #").append(c.id).append(' ').append(c.item).append(" x").append(c.qty).append(c.state == S_LOADED ? " loaded;" : " awarded;");
            }
            net.indcomplex.IndComplex.LOG.info("orders: upgraded {} from an older version, accepted {}:{}", old, acc, acc == 0 ? " none" : accepted.toString());
            b.setDirty();
        }
        StringBuilder switched = new StringBuilder();
        for (Contract c : b.contracts) if (Contracts.toHandIn(c)) switched.append(" #").append(c.id).append(' ').append(c.item).append(c.state == S_AWARDED ? " won;" : " open;");
        if (!switched.isEmpty()) {
            net.indcomplex.IndComplex.LOG.info("orders: switched from orbital to hand-in:{}", switched);
            b.setDirty();
        }
        for (Tag t : tag.getList("listings", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) t;
            Listing l = new Listing();
            l.id = x.getInt("id"); l.seller = x.getUUID("seller"); l.sellerName = x.getString("sn");
            l.price = x.getLong("price"); l.listedAt = x.getLong("at");
            l.stack = ItemStack.parseOptional(reg, x.getCompound("stack"));
            b.listings.add(l);
        }
        b.nextId = tag.getInt("nextId"); b.nextListing = tag.getInt("nextListing"); b.lastDay = tag.getLong("lastDay");
        for (long t : tag.getLongArray("shipWaits")) b.shipWaits.add(t);
        for (long t : tag.getLongArray("airWaits")) b.airWaits.add(t);
        for (long t : tag.getLongArray("fabWaits")) b.fabWaits.add(t);   // empty in older saves
        for (long t : tag.getLongArray("drugWaits")) b.drugWaits.add(t);
        for (long t : tag.getLongArray("airdefWaits")) b.airdefWaits.add(t);   // 042: empty in older saves
        if (b.nextId < 1) b.nextId = 1;
        if (b.nextListing < 1) b.nextListing = 1;
        return b;
    }
}
