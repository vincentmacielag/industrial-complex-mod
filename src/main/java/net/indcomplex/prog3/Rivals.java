/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.prog3;

import net.indcomplex.core.Companies;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.ContractSections;
import net.indcomplex.economy.Money;
import net.indcomplex.progress.Levels;
import net.indcomplex.progress.ProgressData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** The five rival shops: what each is good at, the score between you, and buying one out. Their bids are not changed. */
public final class Rivals {
    private Rivals() {}

    static final String[] IDS = {"hartwell_machining", "precision_dynamics", "blackrock_fab", "kessler_sons", "ironside_aero"};
    private static final String[][] GOOD_AT = {{"machine", "materials"}, {"electronics", "pharma"}, {"vehicles", "defense"}, {"materials", "ships"}, {"aircraft", "aerospace"}};
    /** Who takes over a bought shop's place at the bid table. */
    private static final String[] NEXT = {"Tallow Creek Tool", "Orrin Forge Works", "Sable Ridge Precision", "Quillon Brothers", "Fenwick Jig and Die",
            "Marlow Point Fabrication", "Bracken Hill Machine", "Castine Gearworks", "Dunmore Millworks", "Pell and Varga"};
    static final long PRICE = 150_000, WINS = 8, PERIOD = 24_000;
    /** size 1..5 by how often each has beaten players; kept here because bidding code has no server */
    private static final int[] SIZE = {1, 1, 1, 1, 1};

    static CompoundTag rec(MinecraftServer s, String id) { return Careers.Store.sub(Careers.Store.sub(Careers.Store.get(s).root, "rivals"), id); }
    static int size(MinecraftServer s, String id) { return 1 + Math.min(4, rec(s, id).getInt("beat") / 5); }

    static void load(MinecraftServer s) { for (int i = 0; i < IDS.length; i++) SIZE[i] = size(s, IDS[i]); }

    static int index(String id) { return Arrays.asList(IDS).indexOf(id); }

    static boolean specialty(int i, String section) { return Arrays.asList(GOOD_AT[i]).contains(section); }

    public static Map<String, Long> named(ContractBoard.Contract c, Map<String, Long> bids) {
        if (!Careers.on()) return bids;
        String section = ContractSections.of(c.item);
        List<Integer> pool = new ArrayList<>(List.of(0, 1, 2, 3, 4));
        Random r = new Random(c.id * 31L + 7);
        Map<String, Long> out = new LinkedHashMap<>();
        for (var e : bids.entrySet()) {
            long amount = e.getValue();
            if (index(e.getKey()) < 0) { out.put(e.getKey(), amount); continue; }
            double total = 0;
            for (int i : pool) total += weight(i, section);
            double roll = r.nextDouble() * total;
            int pick = pool.get(pool.size() - 1);
            for (int i : pool) { roll -= weight(i, section); if (roll <= 0) { pick = i; break; } }
            pool.remove(Integer.valueOf(pick));
            out.put(IDS[pick], amount);
        }
        return out;
    }

    private static double weight(int i, String section) { return (specialty(i, section) ? 3 : 1) * (1 + 0.2 * (SIZE[i] - 1)); }

    public static void closed(MinecraftServer s, ContractBoard.Contract c, UUID player, String rival, Set<String> bidding) {
        if (!Careers.on() || c.bids.isEmpty()) return;
        Careers.Store d = Careers.Store.get(s);
        if (player != null) {
            for (String id : bidding) if (index(id) >= 0) rec(s, id).putInt("lost", rec(s, id).getInt("lost") + 1);
            d.player(player).putInt("rivalWins", d.player(player).getInt("rivalWins") + 1);
        } else if (index(rival) >= 0) {
            rec(s, rival).putInt("beat", rec(s, rival).getInt("beat") + 1);
            SIZE[index(rival)] = size(s, rival);
        }
        d.setDirty();
    }

    /** The name on the door: a bought shop's place is taken by a new one. */
    public static String name(MinecraftServer s, String id, String was) {
        if (!Careers.on() || index(id) < 0) return was;
        int gen = rec(s, id).getInt("gen");
        if (gen == 0) return Companies.get(id) != null ? Companies.get(id).name() : was;
        return NEXT[(gen - 1 + index(id) * 2) % NEXT.length];
    }

    static long price(MinecraftServer s, String id) { return PRICE * size(s, id); }

    static List<CompoundTag> owned(MinecraftServer s, UUID u) {
        List<CompoundTag> out = new ArrayList<>();
        CompoundTag o = Careers.Store.sub(Careers.Store.get(s).root, "owned");
        for (String k : o.getAllKeys()) if (o.getCompound(k).getUUID("owner").equals(u)) out.add(o.getCompound(k));
        return out;
    }

    static int wins(MinecraftServer s, UUID u) { return Careers.Store.get(s).player(u).getInt("rivalWins"); }

    /** Null = it may be bought, else why not. */
    static String why(MinecraftServer s, UUID u) {
        if (Levels.level(s, u) < 3) return "Needs company level 3 (Factory).";
        if (wins(s, u) < WINS) return "Win " + WINS + " bids first (" + wins(s, u) + " so far).";
        if (Loans.owed(s, u) > 0) return "Pay off your loan first.";
        if (owned(s, u).size() >= 5) return "You own five already.";
        return null;
    }

    static String buy(ServerPlayer p, String id) {
        var s = p.server;
        if (index(id) < 0) return "No such shop.";
        String no = why(s, p.getUUID());
        if (no != null) return no;
        long price = price(s, id);
        String was = name(s, id, id);
        if (!Careers.payOwn(p, price, "Buyout: " + was)) return was + " costs " + Money.fmt(price) + " of your own money.";
        acquire(s, p.getUUID(), id, price);
        return "You bought " + was + " for " + Money.fmt(price) + ". " + name(s, id, id) + " opens in its place.";
    }

    static void acquire(MinecraftServer s, UUID u, String id, long price) {
        Careers.Store d = Careers.Store.get(s);
        CompoundTag o = new CompoundTag();
        o.putUUID("owner", u);
        o.putString("rival", id);
        o.putString("name", name(s, id, id));
        o.putLong("price", price);
        int n = rec(s, id).getInt("gen");
        Careers.Store.sub(d.root, "owned").put(id + "." + n, o);
        CompoundTag r = rec(s, id);
        r.putInt("gen", n + 1); r.putInt("beat", 0); r.putInt("lost", 0);
        SIZE[index(id)] = 1;
        d.setDirty();
    }

    static long incomePer(CompoundTag owned) { return Math.round(owned.getLong("price") * 0.005); }

    /** Every 40 ticks: the clock of a bought shop runs while its owner is online. */
    static void pay(MinecraftServer s) {
        for (ServerPlayer p : s.getPlayerList().getPlayers())
            for (CompoundTag o : owned(s, p.getUUID())) {
                long clock = o.getLong("clock") + 40;
                if (clock >= PERIOD) {
                    clock = 0;
                    long pay = Careers.capped(s, p.getUUID(), incomePer(o));
                    if (pay > 0) Bank.pay(s, p.getUUID(), pay, "Rival income: " + o.getString("name"));
                }
                o.putLong("clock", clock);
                Careers.Store.get(s).setDirty();
            }
    }

    /** A delivery in a bought shop's line of work: its old customers trust you a bit more. */
    static void delivered(MinecraftServer s, UUID u, ContractBoard.Contract c) {
        String section = ContractSections.of(c.item);
        for (CompoundTag o : owned(s, u))
            if (specialty(index(o.getString("rival")), section)) {
                ProgressData d = ProgressData.get(s);
                for (UUID m : ProgressData.members(s, u)) {
                    CompoundTag p = d.player(m);
                    CompoundTag all = p.getCompound("trust"); p.put("trust", all);
                    CompoundTag t = all.getCompound(c.issuer); all.put(c.issuer, t);
                    t.putInt("t", Math.min(1000, t.getInt("t") + 2));
                }
                d.setDirty();
                return;
            }
    }

    static String goodAt(int i) { return GOOD_AT[i][0] + " and " + GOOD_AT[i][1]; }
}
