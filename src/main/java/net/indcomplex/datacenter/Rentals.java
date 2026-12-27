/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.datacenter;

import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Nation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Server Capacity Rental / Hosting Contracts: rent slices of live, cooled server racks to NPC Companies
 * and Countries for strong recurring daily payouts per in-game day (24,000 ticks).
 */
public final class Rentals {
    private Rentals() {}

    public static final int MAX_RENTALS = 4;
    public static final int MAX_MISSES = 3;
    public static final long MAX_DAILY_PAYOUT = 95_000L;

    public record Offer(
            String id,
            String title,
            String tenant,
            boolean country,
            String nationId,
            int minStanding,
            int compute,
            int storage,
            int ai,
            boolean ups,
            int days,
            int minSla,
            long dailyPay,
            String summary) {
        public int totalServers() { return compute + storage + ai; }
        public boolean available() { return ai == 0 || DataCenter.CHIPS; }
    }

    public static final List<Offer> OFFERS = List.of(
            // --- NPC Companies ---
            new Offer("meridian_erp", "Meridian Cloud ERP", "Meridian Motors", false, "", -100,
                    2, 0, 0, false, 7, 90, 4_800L, "Dedicated compute cluster for dealer & factory ERP."),
            new Offer("bluewater_logistics", "Bluewater Fleet Telemetry", "Bluewater Shipping", false, "", -100,
                    2, 2, 0, false, 10, 92, 9_200L, "Real-time cargo manifests & vessel route tracking."),
            new Offer("tarnfell_clearing", "Tarnfell Vault Clearing", "Tarnfell Private Bank", false, "", -100,
                    4, 2, 0, true, 10, 98, 15_600L, "High-availability banking ledger (UPS required)."),
            new Offer("atlas_cfd", "Atlas Flight Sim Grid", "Atlas Aerospace", false, "", -100,
                    6, 2, 0, false, 12, 95, 19_500L, "Aerodynamic CFD & avionics simulation workloads."),
            new Offer("fdpa_ai_cluster", "FDPA Tactical AI Compute", "FDPA Defense", false, "", -100,
                    2, 0, 2, true, 10, 95, 26_000L, "Defense neural inference & radar classification."),

            // --- Countries (standing unlocks + up to +25% bonus) ---
            new Offer("verdant_commerce", "Verdant Commerce Mesh", "Verdant Free States", true, "verdant", -20,
                    4, 0, 0, false, 10, 90, 8_800L, "Regional customs & river-trade compute exchange."),
            new Offer("sunreach_research", "Sunreach Orbital Grid", "Sunreach Federation", true, "sunreach", 0,
                    4, 2, 0, false, 12, 95, 16_500L, "Orbital telemetry & deep-space modeling cluster."),
            new Offer("ostrand_state", "Ostrand State Compute", "Ostrand Union", true, "ostrand", 0,
                    4, 4, 0, false, 12, 94, 18_500L, "Heavy industrial logistics & state archive hosting."),
            new Offer("valemont_cloud", "Valemont Defense Cloud", "Valemont Republic", true, "valemont", 10,
                    8, 4, 0, true, 14, 97, 29_500L, "Sovereign cloud & naval command infrastructure."),
            new Offer("valemont_ai_gov", "Valemont Sovereign AI", "Valemont Republic", true, "valemont", 20,
                    4, 0, 4, true, 14, 96, 38_000L, "Top-tier national AI research & strategic defense core.")
    );

    public static final class Rental {
        public final Offer offer;
        public long lockedDailyPay;
        public int daysLeft;
        public int dayTicks;
        public int upTicks;
        public int misses;
        public long totalEarned;
        public boolean faulted;
        public String faultReason = "";

        public Rental(Offer offer, long lockedDailyPay) {
            this.offer = offer;
            this.lockedDailyPay = lockedDailyPay;
            this.daysLeft = offer.days();
        }

        public int slaPct() {
            return dayTicks <= 0 ? 100 : (int) Math.min(100, Math.round(upTicks * 100.0 / dayTicks));
        }

        /** Advances ticks; returns payout if a game day (24,000 ticks) completed, else 0. */
        public double work(int ticks, boolean up, String reason, double dailyCapRoom) {
            dayTicks += ticks;
            if (up) {
                upTicks += ticks;
                faulted = false;
                faultReason = "";
            } else {
                faulted = true;
                faultReason = reason;
            }
            if (dayTicks < Wear.DAY) return 0;
            double pay = 0;
            if (upTicks <= 0) {
                misses++;
            } else {
                boolean met = upTicks * 100L >= (long) dayTicks * offer.minSla();
                double capped = Math.min(lockedDailyPay, Math.max(0, dailyCapRoom));
                if (met) {
                    pay = capped;
                } else {
                    pay = Math.floor(capped * (upTicks / (double) dayTicks) * 0.5);
                    misses++;
                }
            }
            totalEarned += Math.round(pay);
            daysLeft--;
            dayTicks = 0;
            upTicks = 0;
            return pay;
        }

        public boolean over() { return daysLeft <= 0 || misses >= MAX_MISSES; }
    }

    public static Offer offer(String id) {
        for (Offer o : OFFERS) if (o.id().equals(id) && o.available()) return o;
        return null;
    }

    public static Offer offerAny(String id) {
        for (Offer o : OFFERS) if (o.id().equals(id)) return o;
        return null;
    }

    public static int standing(ServerPlayer p, Offer o) {
        if (!o.country() || o.nationId().isEmpty() || p == null) return 0;
        return Hooks.standing.get(p, o.nationId());
    }

    /** Exact daily payout per in-game day, including Country standing bonus (up to +25% at 100 standing). */
    public static long effectiveDailyPay(Offer o, int standing) {
        if (!o.country()) return o.dailyPay();
        double mult = 1.0 + Math.max(0, Math.min(100, standing)) * 0.0025;
        return Math.round(o.dailyPay() * mult);
    }

    public static String tenantLabel(Offer o) {
        if (!o.country()) return o.tenant();
        Nation n = Nation.get(o.nationId());
        return n != null ? n.name() : o.tenant();
    }

    /** Returns {compute, storage, ai, total} allocated across active rentals. */
    public static int[] allocated(List<Rental> rentals) {
        int c = 0, s = 0, a = 0;
        if (rentals != null) {
            for (Rental r : rentals) {
                c += r.offer.compute();
                s += r.offer.storage();
                a += r.offer.ai();
            }
        }
        return new int[]{c, s, a, c + s + a};
    }

    /** Checks if the owner can sign this offer right now. Returns null if OK, or a plain-English reason. */
    public static String canSign(ServerPlayer p, List<Hosting.Site> sites, List<Rental> mine, Offer o) {
        if (o == null || !o.available()) return "That hosting contract is not available.";
        if (mine.stream().anyMatch(r -> r.offer.id().equals(o.id()))) return "Already active.";
        if (mine.size() >= MAX_RENTALS) return "Max " + MAX_RENTALS + " active hosting contracts reached.";
        if (o.country()) {
            int st = standing(p, o);
            if (st < o.minStanding())
                return "Needs " + o.minStanding() + " standing with " + tenantLabel(o) + " (you have " + st + ").";
        }
        int[] cap = Hosting.cooledBreakdown(sites);
        int[] alloc = allocated(mine);
        int freeC = Math.max(0, cap[0] - alloc[0]);
        int freeS = Math.max(0, cap[1] - alloc[1]);
        int freeA = Math.max(0, cap[2] - alloc[2]);
        boolean hasUps = cap[3] > 0;

        if (freeC < o.compute()) {
            int need = o.compute() - freeC;
            return "Needs " + need + " more free cooled Compute server" + (need == 1 ? "" : "s") + ".";
        }
        if (freeS < o.storage()) {
            int need = o.storage() - freeS;
            return "Needs " + need + " more free cooled Storage server" + (need == 1 ? "" : "s") + ".";
        }
        if (freeA < o.ai()) {
            int need = o.ai() - freeA;
            return "Needs " + need + " more free cooled AI server" + (need == 1 ? "" : "s") + ".";
        }
        if (o.ups() && !hasUps) return "Requires a UPS Unit covering your server load.";
        return null;
    }

    /** Signs a rental contract. Returns null on success, or an error message. */
    public static String sign(ServerPlayer p, UUID owner, List<Hosting.Site> sites, String offerId) {
        Offer o = offer(offerId);
        DcData data = DcData.get(p.server);
        List<Rental> mine = data.rentals.computeIfAbsent(owner, k -> new ArrayList<>());
        String why = canSign(p, sites, mine, o);
        if (why != null) return why;
        long pay = effectiveDailyPay(o, standing(p, o));
        mine.add(new Rental(o, pay));
        data.setDirty();
        return null;
    }

    public static boolean cancel(MinecraftServer server, UUID owner, String offerId) {
        DcData data = DcData.get(server);
        List<Rental> mine = data.rentals.get(owner);
        if (mine == null || !mine.removeIf(r -> r.offer.id().equals(offerId))) return false;
        data.setDirty();
        return true;
    }

    /**
     * Advances an owner's active rentals over {@code ticks}. Each rental claims its slice of live cooled & powered
     * servers in order; if cooling fails or power drops, that rental pauses cleanly (no payout, no server loss).
     */
    public static double step(List<Rental> rentals, List<Hosting.Site> sites, int ticks) {
        if (rentals == null || rentals.isEmpty()) return 0;
        int[] cap = Hosting.cooledBreakdown(sites);
        int c = cap[0], s = cap[1], a = cap[2];
        boolean hasUps = cap[3] > 0;
        boolean anyPower = sites.stream().anyMatch(x -> x.power && x.paused != 1);
        boolean anyHot = sites.stream().anyMatch(x -> x.hot && x.paused != 1);

        double room = MAX_DAILY_PAYOUT;
        double payout = 0;
        for (Rental r : rentals) {
            Offer o = r.offer;
            boolean okServers = c >= o.compute() && s >= o.storage() && a >= o.ai();
            boolean okUps = !o.ups() || hasUps;
            boolean up = okServers && okUps;
            String reason = "";
            if (up) {
                c -= o.compute();
                s -= o.storage();
                a -= o.ai();
            } else if (!anyPower) {
                reason = "No power";
            } else if (anyHot) {
                reason = "Cooling insufficient";
            } else if (!okUps) {
                reason = "UPS missing or overloaded";
            } else {
                reason = "Not enough active servers";
            }
            double dayPay = r.work(ticks, up, reason, room);
            payout += dayPay;
            room = Math.max(0, room - dayPay);
        }
        rentals.removeIf(Rental::over);
        return payout;
    }

    public static long dailyTotal(List<Rental> rentals) {
        if (rentals == null || rentals.isEmpty()) return 0;
        long sum = 0;
        for (Rental r : rentals) if (!r.faulted) sum += r.lockedDailyPay;
        return Math.min(MAX_DAILY_PAYOUT, sum);
    }

    static ListTag save(Map<UUID, List<Rental>> all) {
        ListTag out = new ListTag();
        all.forEach((owner, list) -> {
            for (Rental r : list) {
                CompoundTag t = new CompoundTag();
                t.putUUID("o", owner);
                t.putString("id", r.offer.id());
                t.putLong("pay", r.lockedDailyPay);
                t.putInt("days", r.daysLeft);
                t.putInt("dt", r.dayTicks);
                t.putInt("ut", r.upTicks);
                t.putInt("miss", r.misses);
                t.putLong("earned", r.totalEarned);
                t.putBoolean("fault", r.faulted);
                if (!r.faultReason.isEmpty()) t.putString("why", r.faultReason);
                out.add(t);
            }
        });
        return out;
    }

    static void load(ListTag list, Map<UUID, List<Rental>> into) {
        for (Tag raw : list) {
            CompoundTag t = (CompoundTag) raw;
            Offer o = offerAny(t.getString("id"));
            if (o == null) continue;
            long pay = t.contains("pay") ? t.getLong("pay") : o.dailyPay();
            Rental r = new Rental(o, pay);
            r.daysLeft = t.getInt("days");
            r.dayTicks = t.getInt("dt");
            r.upTicks = t.getInt("ut");
            r.misses = t.getInt("miss");
            r.totalEarned = t.getLong("earned");
            r.faulted = t.getBoolean("fault");
            r.faultReason = t.getString("why");
            into.computeIfAbsent(t.getUUID("o"), k -> new ArrayList<>()).add(r);
        }
    }
}
