/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.OrderPay;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Machines;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** Certified orders: two places for every mark somebody holds. Only mark holders bid, only inspected parts are taken, handed in by hand. */
public final class Certified {
    private Certified() {}

    private record Item(String path, int min, int max, String issuer) {}
    private record Kind(String mark, long fee, int tier, List<Item> items) {}

    private static final List<Kind> KINDS = List.of(
            new Kind("quality", 18_750, 2, List.of(new Item("shaft", 4, 12, "meridian_motors"), new Item("gear", 4, 10, "meridian_motors"), new Item("bearing_ring", 4, 8, "meridian_motors"),
                    new Item("hardened_shaft", 2, 6, "meridian_motors"), new Item("die_insert", 2, 4, "hartmann_machine_tools"))),
            new Kind("flight", 51_200, 3, List.of(new Item("turbine_disk", 1, 3, "helix_propulsion"), new Item("impeller", 1, 3, "helix_propulsion"), new Item("wing_spar", 1, 2, "atlas_aerospace"),
                    new Item("nozzle", 1, 4, "helix_propulsion"), new Item("gimbal_mount", 1, 3, "atlas_aerospace"))),
            new Kind("clinical", 22_500, 2, List.of(new Item("knee_implant", 1, 3, "meridian_pharma"), new Item("titanium_fixation_pin", 2, 6, "meridian_pharma"))),
            new Kind("reactor", 57_600, 3, List.of(new Item("pressure_vessel", 1, 2, "helix_propulsion"), new Item("turbine_main_shaft", 1, 1, "helix_propulsion"))));

    static final int PLACES = 2, WINS_PER_HOUR = 2;
    static final long REFILL = 36_000, HOUR = 72_000;

    public static String markName(String mark) { var m = Marks.get(mark); return m == null ? mark : m.name(); }

    private static boolean sold(String id, long day) {
        for (String sup : Catalog.suppliers()) if (!sup.equals("rustys_salvage") && Catalog.sells(sup, id, day)) return true;
        return false;
    }

    /** Every 200 ticks: keeps the places of held marks filled. A place that was won stays empty for 30 minutes. */
    static void pass(MinecraftServer s) {
        ContractBoard b = ContractBoard.get(s);
        ProgressData d = ProgressData.get(s);
        long now = Bank.now(s);
        CompoundTag players = d.root.getCompound("players");
        Random r = new Random();
        for (Kind k : KINDS) {
            boolean held = false;
            for (String u : players.getAllKeys()) if (players.getCompound(u).getCompound("marks").contains(k.mark())) { held = true; break; }
            if (!held) continue;
            int have = 0;
            long[] wait = d.root.getLongArray("certWait_" + k.mark());
            for (long w : wait) if (now < w) have++;
            Set<String> taken = new HashSet<>();
            for (var c : b.contracts) if (c.state == ContractBoard.S_BIDDING && c.mark.equals(k.mark())) { have++; taken.add(c.item); }
            List<Item> pool = new ArrayList<>(k.items());
            Collections.shuffle(pool, r);
            for (Item it : pool) {
                String id = Prices.ind(it.path());
                if (have >= PLACES) break;
                if (taken.contains(id) || !Prices.priced(id) || !Contracts.graded(id) || sold(id, now / ContractBoard.DAY)) continue;
                ContractBoard.Contract c = new ContractBoard.Contract();
                c.id = b.nextId++;
                c.kind = ContractBoard.BID; c.item = id; c.issuer = it.issuer(); c.tier = k.tier(); c.mark = k.mark(); c.minGrade = 1;
                c.qty = it.min() + r.nextInt(it.max() - it.min() + 1);
                c.budget = Math.round((Prices.base(id) * c.qty * (1.35 + 0.55 * r.nextDouble()) + k.fee() + OrderPay.extra(id)) / 100.0) * 100;
                c.state = ContractBoard.S_BIDDING;
                c.closeAt = now + ContractBoard.DAY;
                c.deliverBy = c.closeAt + 6 * ContractBoard.DAY;
                b.contracts.add(c);
                b.setDirty();
                have++;
            }
        }
    }

    private static int recentWins(MinecraftServer s, UUID u) {
        int n = 0;
        for (long t : ProgressData.get(s).player(u).getLongArray("certWins")) if (Bank.now(s) - t < HOUR) n++;
        return n;
    }

    /** At the close of a certified order: false = this shop has had its wins for the hour. */
    public static boolean mayWin(MinecraftServer s, UUID u) { return recentWins(s, u) < WINS_PER_HOUR; }

    public static void won(MinecraftServer s, ContractBoard.Contract c) {
        ProgressData d = ProgressData.get(s);
        long now = Bank.now(s);
        for (UUID u : ProgressData.members(s, c.winner)) {
            long[] old = Arrays.stream(d.player(u).getLongArray("certWins")).filter(t -> now - t < HOUR).toArray();
            long[] next = Arrays.copyOf(old, old.length + 1);
            next[old.length] = now;
            d.player(u).putLongArray("certWins", next);
        }
        long[] wait = Arrays.stream(d.root.getLongArray("certWait_" + c.mark)).filter(t -> t > now).toArray();
        long[] w = Arrays.copyOf(wait, wait.length + 1);
        w[wait.length] = now + REFILL;
        d.root.putLongArray("certWait_" + c.mark, w);
        d.setDirty();
    }

    /** null = may bid. */
    public static String refuseBid(ServerPlayer p, ContractBoard.Contract c) {
        if (c.mark.isEmpty()) return null;
        if (!Progress.on()) return "Certified orders are switched off.";
        if (!Marks.has(p.server, p.getUUID(), c.mark)) return "Needs the " + markName(c.mark) + " (Progress app, Marks).";
        if (!mayWin(p.server, p.getUUID())) return "Your shop has won " + WINS_PER_HOUR + " certified orders this hour. Try again later.";
        return null;
    }

    private static boolean counts(ItemStack s, ContractBoard.Contract c) {
        return Contracts.matches(s, c.item, c.minGrade) && Boolean.TRUE.equals(s.get(Machines.INSPECTED.get()));
    }

    /** Inspected parts the player carries. */
    public static int count(ServerPlayer p, ContractBoard.Contract c) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (counts(p.getInventory().getItem(i), c)) n += p.getInventory().getItem(i).getCount();
        return n;
    }

    public static void take(ServerPlayer p, ContractBoard.Contract c) {
        int left = c.qty;
        for (int i = 0; i < p.getInventory().getContainerSize() && left > 0; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!counts(s, c)) continue;
            int t = Math.min(left, s.getCount());
            s.shrink(t);
            left -= t;
        }
    }
}
