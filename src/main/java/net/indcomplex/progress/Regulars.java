/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.clients.ClientOrders;
import net.indcomplex.clients.Customers;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Regular customers: trust with the order board's companies. The electronics customers keep their own trust in the clients package. */
public final class Regulars {
    private Regulars() {}

    public static final String[] LEVELS = {"New", "Known", "Regular", "Preferred", "Partner"};
    static final int[] NEED = {0, 20, 60, 140, 280};
    static final int[] BONUS = {0, 2, 4, 6, 8};
    static final int MISSED = 25, OFFERS = 3, DEALS = 3;
    static final long HOUR = 72_000, DEADLINE = 72_000;
    static final double REPEAT = 0.86;
    public static final String[] ISSUERS = {"meridian_motors", "northgate_arms", "atlas_aerospace", "helix_propulsion", "fdpa", "port_authority",
            "orbital_launch_services", "ironvale_defense", "bluewater_shipping"};

    public static int level(int trust) {
        int l = 0;
        while (l < 4 && trust >= NEED[l + 1]) l++;
        return l;
    }

    static String name(String issuer) { var c = Companies.get(issuer); return c != null ? c.name() : issuer; }

    private static CompoundTag rec(ProgressData d, UUID u, String issuer) { return ProgressData.sub(ProgressData.sub(d.player(u), "trust"), issuer); }

    static int trust(ProgressData d, Set<UUID> who, String issuer) {
        int v = 0;
        for (UUID u : who) v = Math.max(v, rec(d, u, issuer).getInt("t"));
        return v;
    }

    static void change(ProgressData d, Set<UUID> who, String issuer, int by) {
        int v = Math.max(0, Math.min(1000, trust(d, who, issuer) + by));
        for (UUID u : who) rec(d, u, issuer).putInt("t", v);
        d.setDirty();
    }

    static boolean hasRegular(MinecraftServer s, Set<UUID> who) {
        ProgressData d = ProgressData.get(s);
        for (UUID u : who) {
            CompoundTag t = d.player(u).getCompound("trust");
            for (String k : t.getAllKeys()) if (t.getCompound(k).getInt("t") >= NEED[2]) return true;
        }
        return false;
    }

    /** Something a customer may ask for again: not sold in any shop, not a ship, launch, weapon or a special order slot. */
    static boolean repeatable(MinecraftServer s, String item) {
        return item.startsWith("indcomplex:") && Prices.priced(item) && !Lanes.hidden(item) && !ContractSections.of(item).equals("defense")
                && Contracts.plainOrder(item) && PriceRules.cheapest(item, Bank.day(s)) == 0;
    }

    /** Money on top of the agreed price: the trust bonus, and the completion bonus on the last delivery of a standing deal. */
    public static long extra(MinecraftServer s, ContractBoard.Contract c, UUID winner) {
        if (!Progress.on() || winner == null || c.kind == ContractBoard.QUICK || !c.mark.isEmpty() || Customers.is(c.issuer)) return 0;
        try {
            ProgressData d = ProgressData.get(s);
            long more = 0;
            CompoundTag deal = d.root.getCompound("deals").getCompound(Integer.toString(c.id));
            if (PriceRules.cheapest(c.item, Bank.day(s)) == 0)   // bought in a shop and sold on: no bonus, or it could pay
                more += Math.round(Math.min(c.winBid, c.budget) * BONUS[level(trust(d, ProgressData.members(s, winner), c.issuer))] / 100.0);
            int rounds = deal.getInt("rounds");
            if (rounds > 1 && deal.getInt("round") >= rounds) more += Math.round(deal.getLong("price") * rounds * (rounds >= 8 ? 0.10 : 0.06));
            return more;
        } catch (Exception e) {
            net.indcomplex.IndComplex.LOG.error("progress: bonus for #{}: {}", c.id, e.toString(), e);
            return 0;
        }
    }

    static void delivered(MinecraftServer s, Set<UUID> who, ContractBoard.Contract c) {
        ProgressData d = ProgressData.get(s);
        if (c.kind == ContractBoard.ORBITAL) for (UUID u : who) d.player(u).putBoolean("orbit", true);
        CompoundTag deal = d.root.getCompound("deals").getCompound(Integer.toString(c.id));
        if (deal.getInt("rounds") > 1 && deal.getInt("round") >= deal.getInt("rounds")) for (UUID u : who) d.player(u).putBoolean("dealDone", true);
        if (Customers.is(c.issuer)) return;
        int before = trust(d, who, c.issuer), gain = 10;
        if (c.kind == ContractBoard.QUICK) {   // small jobs: at most 12 trust an hour
            long hour = s.overworld().getGameTime() / HOUR;
            CompoundTag mine = d.player(c.winner);
            if (mine.getLong("quickHour") != hour) { mine.putLong("quickHour", hour); mine.putInt("quickN", 0); }
            gain = Math.min(3, 12 - mine.getInt("quickN"));
            mine.putInt("quickN", mine.getInt("quickN") + gain);
        }
        change(d, who, c.issuer, gain);
        if (c.kind == ContractBoard.BID && repeatable(s, c.item)) {
            for (UUID u : who) {
                CompoundTag r = rec(d, u, c.issuer);
                ListTag last = r.getList("last", 10), keep = new ListTag();
                CompoundTag n = new CompoundTag();
                n.putString("item", c.item); n.putInt("qty", c.qty); n.putInt("tier", c.tier); n.putBoolean("graded", Contracts.graded(c.item));
                keep.add(n);
                for (int i = 0; i < last.size() && keep.size() < 3; i++) if (!last.getCompound(i).getString("item").equals(c.item)) keep.add(last.get(i).copy());
                r.put("last", keep);
            }
        }
        int was = level(before), is = level(trust(d, who, c.issuer));
        if (is > was) for (UUID u : who)
            Progress.tell(s, u, name(c.issuer) + ": you are now " + LEVELS[is] + " (+" + BONUS[is] + "% on their orders).");
    }

    static void failed(MinecraftServer s, Set<UUID> who, ContractBoard.Contract c) {
        // nobody of the shop online: no trust is taken while it could not have delivered
        if (Customers.is(c.issuer) || who.stream().noneMatch(u -> s.getPlayerList().getPlayer(u) != null)) return;
        change(ProgressData.get(s), who, c.issuer, -MISSED);
    }

    static CompoundTag shop(ProgressData d, String seller) { return ProgressData.sub(ProgressData.sub(d.root, "shops"), seller); }

    private static int running(ProgressData d, String seller) {
        CompoundTag deals = d.root.getCompound("deals");
        int n = 0;
        for (String k : deals.getAllKeys()) if (deals.getCompound(k).getString("seller").equals(seller)) n++;
        return n;
    }

    /** One online clock per shop: offers are made and standing deals move on. Every 40 ticks. */
    static void pass(MinecraftServer s) {
        ProgressData d = ProgressData.get(s);
        Set<String> seen = new HashSet<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            String seller = ClientOrders.seller(p);
            if (!seen.add(seller)) continue;
            CompoundTag sh = shop(d, seller);
            sh.putLong("clock", sh.getLong("clock") + 40);
            d.setDirty();
            if (sh.getList("offers", 10).size() < OFFERS && sh.getLong("clock") >= sh.getLong("next") && offer(s, d, p.getUUID(), seller, new Random()))
                sh.putLong("next", sh.getLong("clock") + HOUR);
        }
        settle(s);
    }

    /** Adds one offer from a company that counts this shop as a Regular or better. */
    static boolean offer(MinecraftServer s, ProgressData d, UUID who, String seller, Random r) {
        Set<UUID> m = ProgressData.members(s, who);
        CompoundTag sh = shop(d, seller);
        ListTag offers = sh.getList("offers", 10);
        List<CompoundTag> pick = new ArrayList<>();
        for (String issuer : ISSUERS) {
            int l = level(trust(d, m, issuer));
            if (l < 2) continue;
            for (UUID u : m) for (var t : rec(d, u, issuer).getList("last", 10)) {
                CompoundTag last = (CompoundTag) t;
                String item = last.getString("item");
                boolean dup = false;
                for (int i = 0; i < offers.size(); i++) if (offers.getCompound(i).getString("item").equals(item)) dup = true;
                if (dup || !repeatable(s, item)) continue;
                CompoundTag o = last.copy();
                o.putString("issuer", issuer);
                // a standing deal needs a graded item: every piece must be B or better
                o.putInt("rounds", last.getBoolean("graded") && l >= 3 && r.nextBoolean() ? (l >= 4 ? 8 : 4) : 1);
                pick.add(o);
            }
        }
        if (pick.isEmpty()) return false;
        CompoundTag o = pick.get(r.nextInt(pick.size()));
        o.putLong("price", price(s, o.getString("item"), o.getInt("qty"), o.getInt("tier")));
        int id = d.root.getInt("nextOffer") + 1;
        d.root.putInt("nextOffer", id);
        o.putInt("id", id);
        offers.add(o);
        sh.put("offers", offers);
        d.setDirty();
        return true;
    }

    static long price(MinecraftServer s, String item, int qty, int tier) {
        return Math.max(5, Math.round(REPEAT * Contracts.freshBudget(item, qty, tier, Bank.now(s))));
    }

    /** null = done. Takes a standing order on, or throws it away. An employee may not commit the company. */
    static String take(ServerPlayer p, int id, boolean accept) {
        if (!Progress.on()) return "Progress is switched off.";
        MinecraftServer s = p.server;
        ProgressData d = ProgressData.get(s);
        String seller = ClientOrders.seller(p);
        if (!mayCommit(p, seller)) return "Only a partner or the owner can do that for the company.";
        CompoundTag sh = shop(d, seller);
        ListTag offers = sh.getList("offers", 10);
        for (int i = 0; i < offers.size(); i++) {
            CompoundTag o = offers.getCompound(i);
            if (o.getInt("id") != id) continue;
            if (accept) {
                if (running(d, seller) >= DEALS) return "You already run " + DEALS + " customer orders. Finish one first.";
                String biz = Business.payerOf(p);
                award(s, d, seller, p.getUUID(), biz.isEmpty() ? p.getGameProfile().getName() : Business.nameOf(biz), o, 1);
            }
            offers.remove(i);
            sh.putLong("next", sh.getLong("clock") + HOUR);
            d.setDirty();
            return null;
        }
        return "That offer is gone.";
    }

    static boolean mayCommit(ServerPlayer p, String seller) {
        if (!seller.startsWith("biz:")) return true;
        var b = BizData.get(p.server).biz.get(seller.substring(4));
        return b != null && b.role(p.getUUID()) >= BizData.PARTNER;
    }

    /** A normal awarded bid contract, so hand-in, ships, robots and managers work unchanged. */
    private static ContractBoard.Contract award(MinecraftServer s, ProgressData d, String seller, UUID who, String name, CompoundTag o, int round) {
        ContractBoard b = ContractBoard.get(s);
        long now = Bank.now(s);
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = b.nextId++;
        c.kind = ContractBoard.BID;
        c.item = o.getString("item"); c.qty = o.getInt("qty"); c.tier = o.getInt("tier"); c.issuer = o.getString("issuer");
        c.budget = c.winBid = o.getLong("price");
        c.minGrade = o.getInt("rounds") > 1 ? 1 : -1;
        c.state = ContractBoard.S_AWARDED; c.winner = who; c.winnerName = name;
        c.closeAt = now; c.deliverBy = now + DEADLINE;
        b.contracts.add(c);
        b.setDirty();
        CompoundTag deal = o.copy();
        deal.putString("seller", seller); deal.putUUID("who", who); deal.putString("name", name); deal.putInt("round", round);
        ProgressData.sub(d.root, "deals").put(Integer.toString(c.id), deal);
        d.setDirty();
        return c;
    }

    /** Null = cancelled. Free before the first delivery, after that it costs trust. */
    static String cancel(ServerPlayer p, int cid) {
        MinecraftServer s = p.server;
        ProgressData d = ProgressData.get(s);
        CompoundTag deal = d.root.getCompound("deals").getCompound(Integer.toString(cid));
        ContractBoard b = ContractBoard.get(s);
        ContractBoard.Contract c = b.find(cid);
        if (c == null || deal.isEmpty() || c.state != ContractBoard.S_AWARDED) return "That order is gone.";
        String seller = deal.getString("seller");
        if (!seller.equals(ClientOrders.seller(p)) || !mayCommit(p, seller)) return "That order is not yours to cancel.";
        if (deal.getInt("round") > 1) change(d, ProgressData.members(s, deal.getUUID("who")), c.issuer, -MISSED);
        c.state = ContractBoard.S_EXPIRED; c.endedAt = Bank.now(s);
        b.setDirty();
        d.root.getCompound("deals").remove(Integer.toString(cid));
        d.setDirty();
        return null;
    }

    /** Stops the clock of an offline shop, and starts the next delivery of a standing deal. */
    static void settle(MinecraftServer s) {
        ProgressData d = ProgressData.get(s);
        CompoundTag deals = d.root.getCompound("deals");
        ContractBoard b = ContractBoard.get(s);
        for (String k : new ArrayList<>(deals.getAllKeys())) {
            CompoundTag deal = deals.getCompound(k);
            ContractBoard.Contract c = b.find(Integer.parseInt(k));
            if (c != null && c.state == ContractBoard.S_AWARDED) {
                if (ProgressData.members(s, deal.getUUID("who")).stream().noneMatch(u -> s.getPlayerList().getPlayer(u) != null)) { c.deliverBy += 40; b.setDirty(); }
                continue;
            }
            deals.remove(k);
            d.setDirty();
            if (Progress.on() && c != null && c.state == ContractBoard.S_DONE && deal.getInt("round") < deal.getInt("rounds")) {
                var n = award(s, d, deal.getString("seller"), deal.getUUID("who"), deal.getString("name"), deal, deal.getInt("round") + 1);
                Bank.tell(s, deal.getUUID("who"), "Standing deal with " + name(c.issuer) + ": delivery " + (deal.getInt("round") + 1) + " of " + deal.getInt("rounds")
                        + " is contract #" + n.id + " (" + n.qty + "x " + Prices.nice(n.item) + ", " + Money.fmt(n.winBid) + ").", false);
            }
        }
    }
}
