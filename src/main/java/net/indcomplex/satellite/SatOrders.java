/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.satellite;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.JobGate;
import net.indcomplex.economy.OrderSlots;
import net.indcomplex.economy.Prices;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Orders for finished satellites: build one or two and hand them in, no launch. Flying one yourself stays the bigger orbital order. */
public final class SatOrders {
    private SatOrders() {}

    /** Customer id to what it buys. */
    private static final Map<String, List<String>> BUYS = Map.of(
            "civil_orbit", List.of("comms_satellite", "gps_satellite", "recon_satellite"),
            "lumen_relay", List.of("comms_satellite"),
            "stratus_weather", List.of("recon_satellite"),
            "terrafold_mapping", List.of("gps_satellite", "recon_satellite"));
    /** Open at one time, one per customer. */
    public static final int WANT = 4;

    static void init() {
        Companies.register("civil_orbit", "Civil Orbit Administration", Companies.Kind.ISSUER, "gov_officer", "government orders for finished satellites");
        Companies.register("lumen_relay", "Lumen Relay Telecom", Companies.Kind.ISSUER, "exec", "orders for communication satellites");
        Companies.register("stratus_weather", "Stratus Weather Bureau", Companies.Kind.ISSUER, "gov_officer", "orders for weather observation satellites");
        Companies.register("terrafold_mapping", "Terrafold Mapping", Companies.Kind.ISSUER, "exec", "orders for mapping and positioning satellites");
    }

    public static boolean is(String issuer) { return issuer != null && BUYS.containsKey(issuer); }

    private static boolean open(ContractBoard b, String issuer) {
        for (var c : b.contracts) if (c.state == ContractBoard.S_BIDDING && c.issuer.equals(issuer)) return true;
        return false;
    }
    /** An order is missing on the board. */
    public static boolean shortOf(ContractBoard b) {
        if (Lanes.on(Satellites.LANE)) for (String u : BUYS.keySet()) if (!open(b, u)) return true;
        return false;
    }
    /** {customer, item} of each order to add now. */
    public static List<String[]> missing(ContractBoard b, Random r) {
        List<String[]> out = new ArrayList<>();
        if (!Lanes.on(Satellites.LANE)) return out;
        List<String> ids = new ArrayList<>(BUYS.keySet());
        Collections.sort(ids);
        for (String u : ids) if (!open(b, u)) { List<String> l = BUYS.get(u); out.add(new String[]{u, Prices.ind(l.get(r.nextInt(l.size())))}); }
        return out;
    }

    /** "" or why this player cannot build it yet: the station, then the reputation its jobs ask for. */
    public static String need(MinecraftServer s, ServerPlayer p, ContractBoard.Contract c) {
        if (p.getUUID().equals(c.winner) || c.bids.containsKey(p.getUUID())) return "";
        String machine = OrderSlots.needFor(s, p, c.item);
        int want = JobGate.repFor(Prices.path(c.item)), have = EconData.get(s).rep(p.getUUID());
        return !machine.isEmpty() || have >= want ? machine : "Needs reputation " + want + " to build it (you have " + have + ")";
    }
}
