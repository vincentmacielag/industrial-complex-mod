/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import com.google.gson.*;
import net.indcomplex.world.Arch;

import java.io.InputStreamReader;
import java.util.*;

public final class Catalogue {
    private Catalogue() {}
    public record Firm(String id, String name, String skin, boolean facilities, boolean fort, double mult, double speed, String blurb) {}
    /** styles = nations whose template index has this building (empty for Industrial Park tiers and fort pieces). sizes[i] = {w, d, h} for styles[i] (one row when no styles). */
    public record Piece(String id, String label, String group, boolean fort, String tier, String tpl, List<String> styles, int[][] sizes, long[] base, String[] tierNames) {
        public int tiers() { return base.length; }
        public int[] size(int style) { return sizes[Math.max(0, Math.min(style, sizes.length - 1))]; }
    }
    public record Wall(String id, String label, long[] perCell, int[] heights, String[] tiers) {}

    public static final String[] NATIONS = {"brinehold", "dust_reckoning", "ironhaven", "kaldera", "ostmark", "ostrand", "red_mesa", "saltmarsh", "sunreach", "tarnfell", "valemont", "verdant", "neutral"};
    static List<Firm> FIRMS = new ArrayList<>();
    static final Map<String, Piece> PIECES = new LinkedHashMap<>();
    static final Map<String, Wall> WALLS = new LinkedHashMap<>();
    static long[] gatePrice = {800, 1800, 4500};
    static double upgradeFactor = 1.15, refund = 0.9;
    static boolean loaded;

    public static synchronized void reload() { loaded = false; load(); }
    public static synchronized void load() {
        if (loaded) return;
        loaded = true; FIRMS.clear(); PIECES.clear(); WALLS.clear();
        try (var in = Catalogue.class.getClassLoader().getResourceAsStream("data/indcomplex/construct/catalogue.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in)).getAsJsonObject();
            for (JsonElement e : root.getAsJsonArray("firms")) { JsonObject o = e.getAsJsonObject();
                FIRMS.add(new Firm(o.get("id").getAsString(), o.get("name").getAsString(), o.get("skin").getAsString(), o.get("facilities").getAsBoolean(), o.get("fort").getAsBoolean(), o.get("mult").getAsDouble(), o.get("speed").getAsDouble(), o.get("blurb").getAsString())); }
            for (JsonElement e : root.getAsJsonArray("facilities")) { JsonObject o = e.getAsJsonObject();
                String id = o.get("id").getAsString(), label = o.get("label").getAsString(), group = o.get("group").getAsString(); long base = o.get("base").getAsLong();
                if (o.has("code")) {   // finished launch sites: the blocks come from space/civil/SpacePlans
                    String code = o.get("code").getAsString();
                    PIECES.put(id, new Piece(id, label, group, false, "", code, List.of(), new int[][]{net.indcomplex.space.civil.SpacePlans.size(code.substring(6))}, new long[]{base}, new String[]{label}));
                } else
                if (o.has("tier")) {
                    net.indcomplex.property.Tier t = net.indcomplex.property.Tier.byId(o.get("tier").getAsString());
                    PIECES.put(id, new Piece(id, label, group, false, t.id, "", List.of(), new int[][]{{t.w, t.d, t.wh + 3}}, new long[]{base}, new String[]{label}));
                } else addTemplate(id, label, group, o.get("tpl").getAsString(), base);
            }
            for (JsonElement e : root.getAsJsonArray("scan")) { JsonObject o = e.getAsJsonObject(); String prefix = o.get("prefix").getAsString(), group = o.get("group").getAsString();
                TreeSet<String> names = new TreeSet<>();
                for (String n : NATIONS) for (Arch.Choice c : Arch.choices(n, "landmark")) if (c.name().startsWith(prefix)) names.add(c.name());
                for (String n : names) addTemplate(n, nice(n), group, n, 0);
            }
            for (JsonElement e : root.getAsJsonArray("fort")) { JsonObject o = e.getAsJsonObject();
                JsonArray pr = o.getAsJsonArray("prices"), tn = o.getAsJsonArray("tiers"); long[] b = new long[pr.size()]; String[] names = new String[pr.size()];
                for (int i = 0; i < b.length; i++) { b[i] = pr.get(i).getAsLong(); names[i] = tn.get(i).getAsString(); }
                int w = o.get("w").getAsInt(), d = o.get("d").getAsInt();
                PIECES.put(o.get("id").getAsString(), new Piece(o.get("id").getAsString(), o.get("label").getAsString(), "Fortifications", true, "", "", List.of(), new int[][]{{w, d, 12}}, b, names));
            }
            for (JsonElement e : root.getAsJsonArray("walls")) { JsonObject o = e.getAsJsonObject();
                JsonArray pc = o.getAsJsonArray("perCell"), hs = o.getAsJsonArray("heights"), tn = o.getAsJsonArray("tiers");
                long[] p = new long[3]; int[] h = new int[3]; String[] t = new String[3];
                for (int i = 0; i < 3; i++) { p[i] = pc.get(i).getAsLong(); h[i] = hs.get(i).getAsInt(); t[i] = tn.get(i).getAsString(); }
                WALLS.put(o.get("id").getAsString(), new Wall(o.get("id").getAsString(), o.get("label").getAsString(), p, h, t));
            }
            JsonArray gp = root.getAsJsonArray("gatePrice"); for (int i = 0; i < 3; i++) gatePrice[i] = gp.get(i).getAsLong();
            upgradeFactor = root.get("upgradeFactor").getAsDouble(); refund = root.get("refund").getAsDouble();
            Halls.addTo(PIECES);
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.error("construct catalogue failed to load", ex); }
    }

    private static void addTemplate(String id, String label, String group, String tpl, long base) {
        List<String> styles = new ArrayList<>(); List<int[]> sizes = new ArrayList<>();
        for (String n : NATIONS) for (Arch.Choice c : Arch.choices(n, "landmark")) if (c.name().equals(tpl)) { styles.add(n); sizes.add(new int[]{c.w(), c.d(), Math.max(4, c.h())}); }
        if (styles.isEmpty()) return;   // template not published yet: the entry appears by itself once it is
        long b = base > 0 ? base : Math.round((double) sizes.get(0)[0] * sizes.get(0)[1] * sizes.get(0)[2] * 12 / 100.0) * 100;
        PIECES.put(id, new Piece(id, label, group, false, "", tpl, styles, sizes.toArray(new int[0][]), new long[]{b}, new String[]{label}));
    }
    static String nice(String id) { StringBuilder sb = new StringBuilder(); for (String w : id.split("_")) if (!w.isEmpty()) sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' '); return sb.toString().trim(); }

    public static List<Firm> firms() { load(); return FIRMS; }
    public static Firm firm(String id) { for (Firm f : firms()) if (f.id().equals(id)) return f; return null; }
    public static Collection<Piece> pieces() { load(); return PIECES.values(); }
    public static Piece piece(String id) { load(); return PIECES.get(id); }
    /** false = an older building: no longer listed for new orders. Its id, plan and price stay, so what was ordered or built keeps working. */
    public static boolean offered(String id) { return !id.equals("estate_chip_factory"); }

    /** one line on the Builders screen: what the piece is for; "" = none (the firm's own words are shown) */
    public static String note(String id) {
        if (id.startsWith("estate_warehouse_")) return "Larger sorting hall for a site. You fit it out.";
        if (id.startsWith("estate_jet_")) return "Jet engine hall for a site. You fit it out.";
        if (id.startsWith("estate_aircraft_")) return "Large aircraft assembly hall. You fit it out.";
        if (id.startsWith("pharma_")) return "Pharma building only: no equipment comes with it.";
        return switch (id) {
            case "med_works" -> "Pharma factory. Can come fitted out.";
            case "hq_small", "hq_medium", "hq_large" -> "Company offices.";
            case "warehouse" -> "Small store. Can come fitted out.";
            case "gatehouse" -> "Guard house for the way in.";
            case "parking" -> "Parking for a site.";
            case "power_yard" -> "Yard for your generators.";
            case "garage", "shop", "workshop" -> "Small works building for your machines.";
            case "factory" -> "General machine shop.";
            case "complex" -> "Biggest general plant. Stands in for an Industrial Complex lot.";
            case "test_site" -> "Jet test cell and static fire stand ground.";
            case "hangar" -> "Aircraft hall. Can come with two assembly jigs.";
            case "aerospace_works" -> "Very large plant. Airframe and engine lines can come with it.";
            case "space_hop_site" -> "Small rocket hops only.";
            case "space_orbit_site" -> "Ready Heron pad: mount, landing pad, tank, console.";
            case "space_test_site" -> "Rocket engine pad. You add the stand.";
            case "space_mission_control" -> "Ready launch desk with screens.";
            case "space_catch_tower" -> "Add-on: catch arms for a launch tower.";
            case "launch_control" -> "Launch Site offices and assembly. No working consoles.";
            case "launch_test" -> "Launch Site part: engine test ground.";
            case "launch_heron" -> "Launch Site part: the Heron pad. Equipment sold apart.";
            case "launch_anvil" -> "Launch Site part: tower and arms for the larger Anvil.";
            case "launch_ground" -> "Flat ground kept free for the Anvil add-on.";
            case "launch_power" -> "Launch Site part: room for three generators.";
            case "command_center_hall" -> "Air defense control room. Buy it furnished under Fit out; opens numbered spots for radars and missile launchers.";
            case "chip_fab_shell" -> "Chip making hall with room for the whole chip line.";
            case "computer_factory" -> "Computer assembly hall.";
            case "data_hall" -> "Hall for server racks.";
            case "hospital" -> "Hospital building.";
            case "vehicle_hall" -> "Hall with big doors and a yard for trucks and tanks.";
            case "estate_yard" -> "Yard for a shipping company.";
            case "estate_rocket_factory" -> "Tall hall for rocket engines.";
            default -> "";
        };
    }

    public static Collection<Wall> walls() { load(); return WALLS.values(); }
    public static Wall wall(String id) { load(); return WALLS.get(id); }

    private static long round(double v) { return Math.max(10, Math.round(v / 10.0) * 10L); }
    public static long price(Firm f, Piece p, int tier) { return round(p.base()[Math.min(tier, p.tiers() - 1)] * f.mult()); }
    public static long wallPerCell(Firm f, Wall w, int tier) { return round(w.perCell()[tier] * f.mult()); }
    public static long gateBase(int tier) { return gatePrice[tier]; }   // 042 milsite
    public static long gatePrice(Firm f, int tier) { return round(gatePrice[tier] * f.mult()); }
    /** Paid upgrade from one tier to a higher one: the price difference plus 15 % for tearing out the old work. */
    public static long upgradePrice(Firm f, Piece p, int from, int to) { return round(Math.max(0, price(f, p, to) - price(f, p, from)) * upgradeFactor); }
    public static long upgradeWallPerCell(Firm f, Wall w, int from, int to) { return round(Math.max(0, wallPerCell(f, w, to) - wallPerCell(f, w, from)) * upgradeFactor); }
    public static long refund(long paid) { return Math.round(paid * refund); }
    /** Cancel money for a job with this many of its steps done: the refund share of the part not built yet. */
    public static long refund(long paid, int done, int steps) {
        return steps <= 0 ? refund(paid) : Math.round(paid * refund * Math.max(0, steps - done) / steps);
    }
    /** The same, less the list price of the sold pieces that are already up and stay with the player. */
    public static long refund(long paid, int done, int steps, long keptList) { return Math.max(0, refund(paid, done, steps) - keptList); }
}
