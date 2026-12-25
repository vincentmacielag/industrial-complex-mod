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

import java.util.*;

/** Random market events, derived deterministically from the day number so they need no saved state. Each lasts 2 days. */
public final class MarketEvents {
    private MarketEvents() {}
    public enum Type { STEEL_STRIKE, RUSH_ORDERS, PORT_CLOSURE, DEFENSE_BOOST, SUPPLIER_SALE }
    public record Event(Type type, long start, String arg) {
        public String title() {
            return switch (type) {
                case STEEL_STRIKE -> "Steel strike: steel prices up 35%";
                case RUSH_ORDERS -> "Rush orders: double pay, short deadlines";
                case PORT_CLOSURE -> "Port closure: online shipping +15%";
                case DEFENSE_BOOST -> "Defense budget boost: FDPA pays more";
                case SUPPLIER_SALE -> Companies.get(arg) == null ? "Supplier sale" : Companies.get(arg).name() + " sale: 20% off";
            };
        }
    }
    public static final int LENGTH = 2;

    /** Event that STARTS on this day, or null (about 45% of days). */
    public static Event startingOn(long day) {
        if (day < 1) return null;
        Random r = new Random(day * 7753L + 11);
        if (r.nextDouble() > 0.45) return null;
        Type t = Type.values()[r.nextInt(Type.values().length)];
        String arg = "";
        if (t == Type.SUPPLIER_SALE) { List<String> s = Catalog.suppliers(); arg = s.get(r.nextInt(s.size())); }
        return new Event(t, day, arg);
    }
    public static List<Event> active(long day) {
        List<Event> out = new ArrayList<>();
        for (long d = day; d > day - LENGTH; d--) { Event e = startingOn(d); if (e != null) out.add(e); }
        return out;
    }
    public static boolean has(long day, Type t) { for (Event e : active(day)) if (e.type() == t) return true; return false; }
    /** Multiplier on what suppliers charge. */
    public static double askMult(String sup, String id, long day) {
        double m = 1.0;
        if (has(day, Type.STEEL_STRIKE) && Prices.metalOf(id) == net.indcomplex.material.Metal.STEEL) m *= 1.35;
        if (sup.equals(saleSupplier(day))) m *= 0.80;
        return m;
    }
    /** Multiplier on what a buyer pays. */
    public static double bidMult(String company, String id, String cat, long day) {
        double m = 1.0;
        if (has(day, Type.STEEL_STRIKE) && Prices.metalOf(id) == net.indcomplex.material.Metal.STEEL) m *= 1.25;
        if (has(day, Type.DEFENSE_BOOST) && (company.equals("fdpa") || company.equals("northgate_arms") || company.equals("ironvale_defense"))) m *= 1.20;
        return m;
    }
    public static String saleSupplier(long day) { for (Event e : active(day)) if (e.type() == Type.SUPPLIER_SALE) return e.arg(); return ""; }
}
