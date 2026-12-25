/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

/**
 * The one price function for everything sold at a fixed price (nation estates, town, capital and house lots, pad shops and
 * warehouses, plot districts): LotPrice.of(nation, kind, floor area, BUILT or LAND) = area x building class x nation factor.
 * Land is at {@link #LAND} of the finished rate; only complex land is dearer per block than some finished kinds, and no finished building that large is cheaper. Park lots (Tier) keep their own
 * prices: what a park owner paid and gets back must not change. Plain Java on purpose: tools/lot_price_check.py runs main().
 */
public final class LotPrice {
    private LotPrice() {}
    public static final double BUILT = 1.0, LAND = 0.3;
    private static final long FLOOR = 1000, LAND_FLOOR = 500;

    /** Dollars per block of floor; workshop, factory and complex are the park tiers' rates (workshop 30000/672 ...). */
    public static double rate(String kind) {
        return switch (kind) {
            case "shop" -> 33.0;      // was 9000/320 with a $5,000 floor that made every small shop cost the same; this keeps their average
            case "office" -> 30.5;    // the same for offices
            case "workshop" -> 30000.0 / 672;
            case "warehouse" -> 60.0;
            case "factory" -> 110000.0 / 1280;
            case "house" -> 250.0;   // keeps the average house at the old flat $40,000
            case "complex" -> 900000.0 / 3072;
            default -> 60.0;
        };
    }
    /** The kinds whose price is this function of their size; drydocks, airport buildings and mine claims have their own. */
    public static boolean priced(String kind) {
        return switch (kind) { case "shop", "office", "workshop", "warehouse", "factory", "house", "complex" -> true; default -> false; };
    }
    /** Location: how dear the nation is. */
    public static double nation(String n) {
        return switch (n) {
            case "ostrand", "tarnfell" -> 1.5; case "valemont" -> 1.4; case "ironhaven" -> 1.35; case "kaldera" -> 1.1; case "sunreach", "verdant" -> 1.0;
            case "brinehold" -> 0.9; case "red_mesa" -> 0.8; default -> 0.85;
        };
    }
    public static long of(String nation, String kind, int area, double finish) {
        return Math.max(finish < BUILT ? LAND_FLOOR : FLOOR, Math.round(area * rate(kind) * finish * nation(nation) / 100.0) * 100);
    }

    /** True when this price is the bare-land price of that lot (no building): listings and boards then say so. */
    public static boolean landOnly(String nation, String kind, int area, long price) {
        return price == of(nation, kind, area, LAND) && price < of(nation, kind, area, BUILT);
    }

    /** Lots saved before 0.4 carry no "land" mark: bare land was the price at half rate, floor $2,500, to $500. Used once, on load. */
    public static boolean oldLandOnly(String nation, String kind, int area, long price) {
        double r = switch (kind) { case "shop", "office" -> 9000.0 / 320; case "workshop", "factory", "complex" -> rate(kind); default -> 60.0; };
        long land = Math.max(2500, Math.round(area * r * 0.5 * nation(nation) / 500.0) * 500);
        long built = Math.max(5000, Math.round(area * r * nation(nation) / 500.0) * 500);
        return price == land && price < built;
    }

    /**
     * The one floor area a lot is priced and shown by: bare land by the lot, a finished building by the building (bw x bd;
     * 0 = it fills the lot). Registering, the one-time reprice and relisting after a sell-back all come to this.
     */
    public static int floor(boolean land, int lotArea, int bw, int bd) { return !land && bw > 0 && bd > 0 ? bw * bd : lotArea; }
    public static long list(String nation, String kind, boolean land, int lotArea, int bw, int bd) {
        return of(nation, kind, floor(land, lotArea, bw, bd), land ? LAND : BUILT);
    }

    // ------------------------------------------------------------------ check
    private record Lot(String what, String kind, int area, double finish) {}

    /** Fails (exit 1) when a smaller or plainer lot of a kind costs more than a better one in the same nation. */
    public static void main(String[] args) {
        String[] nations = {"ostrand", "valemont", "ironhaven", "tarnfell", "kaldera", "sunreach", "verdant", "brinehold", "red_mesa", "saltmarsh"};
        java.util.List<Lot> lots = new java.util.ArrayList<>();
        for (String k : new String[]{"shop", "office", "workshop", "warehouse", "factory", "house", "complex"})
            for (int a : new int[]{90, 144, 156, 320, 672, 780, 840, 1280, 3072}) for (double f : new double[]{LAND, BUILT}) lots.add(new Lot("sample", k, a, f));
        boolean broken = args.length > 0 && args[0].equals("--break");   // proves the check can fail
        int bad = 0, pairs = 0;
        for (String n : nations) for (Lot a : lots) for (Lot b : lots) {
            if (!a.kind.equals(b.kind) || a.area > b.area || a.finish > b.finish) continue;
            long pa = of(n, a.kind, a.area, a.finish), pb = of(n, b.kind, b.area, b.finish);
            if (broken && a.finish == LAND && a.area == 672) pa *= 3;
            pairs++;
            if (pa > pb && ++bad <= 10) System.out.println("FAIL " + n + " " + a.kind + ": " + a.area + " blocks finish " + a.finish + " costs $" + pa + ", " + b.area + " blocks finish " + b.finish + " only $" + pb);
        }
        // bare land must be clearly cheaper than the same lot with a building on it
        for (String n : nations) for (Lot a : lots) {
            if (a.finish != LAND) continue;
            long land = of(n, a.kind, a.area, LAND), built = of(n, a.kind, a.area, BUILT);
            pairs++;
            if (land * 10 > built * 7 && ++bad <= 10) System.out.println("FAIL " + n + " " + a.kind + " " + a.area + " blocks: bare land $" + land + " is not clearly below built $" + built);
        }
        // what a lot is registered at (building area) == what it is relisted at (its claim: lot box + stored building size)
        // {building w, d, lot w, d, bare land}
        int[][] sellers = {{30, 26, 31, 28, 0}, {27, 26, 31, 28, 0}, {26, 26, 31, 28, 0}, {42, 38, 44, 44, 0}, {32, 26, 32, 26, 1}, {12, 12, 12, 12, 0}, {31, 28, 31, 28, 0}, {44, 44, 44, 44, 1}};
        for (String n : nations) for (String k : new String[]{"shop", "office", "workshop", "warehouse", "factory", "house", "complex"}) for (int[] s : sellers) {
            boolean land = s[4] == 1, whole = s[0] * s[1] == s[2] * s[3];
            long registered = of(n, k, s[0] * s[1], land ? LAND : BUILT);
            long relisted = list(n, k, land, s[2] * s[3], whole ? 0 : s[0], whole || broken ? 0 : s[1]);
            pairs++;
            if (registered != relisted && ++bad <= 10) System.out.println("FAIL " + n + " " + k + " " + s[0] + "x" + s[1] + " on " + s[2] + "x" + s[3] + ": registered $" + registered + ", relisted $" + relisted);
        }
        System.out.println("lot prices: " + pairs + " pairs checked, " + bad + " wrong");
        if (args.length == 0) for (String n : nations) System.out.println("  " + n + ": workshop estate 30x26 $" + list(n, "workshop", false, 868, 30, 26) + ", workshop plot 30x28 $" + of(n, "workshop", 840, LAND)
                + ", factory plot 32x26 $" + of(n, "factory", 832, LAND) + ", office 14x10 $" + of(n, "office", 140, BUILT) + ", shop plot 12x12 $" + of(n, "shop", 144, LAND));
        System.exit(bad == 0 ? 0 : 1);
    }
}
