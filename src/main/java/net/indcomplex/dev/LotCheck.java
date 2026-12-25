/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.dev;

import net.indcomplex.living.town.LivingTowns;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.aviation.AirLots;
import net.indcomplex.aviation.Ap;
import net.indcomplex.factions.Estate;
import net.indcomplex.property.Claim;
import net.indcomplex.property.FinishedPlan;
import net.indcomplex.property.FinishedPlan.Rect;
import net.indcomplex.property.FinishedPlan.Site;
import net.indcomplex.property.LotPrice;
import net.indcomplex.property.PropertyExt;
import net.indcomplex.property.Tier;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.world.Arch;
import net.indcomplex.world.NationArt;
import net.indcomplex.world.arch.Tpl;
import net.indcomplex.world.plan.Plan;
import net.indcomplex.world.plan.PlanBuilder;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class LotCheck {
    private LotCheck() {}

    /** Every file that registers a lot for sale, how often, and what this check does about its lots. */
    private static final Map<String, int[]> SELLERS = new LinkedHashMap<>();
    private static final Map<String, String> SELLER_NOTE = new LinkedHashMap<>();
    private static void seller(String file, int calls, String note) { SELLERS.put(file, new int[]{calls, 0}); SELLER_NOTE.put(file, note); }
    static {
        seller("living/town/LivingTowns.java", 1, "living town lots: checked (living.json; houses are drawn by code, the rest is land)");
        seller("aviation/Airports.java", 1, "airport lots: checked (AirLots)");
        seller("property/CityLots.java", 1, "city shops and offices: checked (plans)");
        seller("world/plan/PlanBuilder.java", 1, "plan houses for sale: checked (plans)");
        seller("factions/Estate.java", 1, "estate workshop: checked (workshops designs)");
        seller("shipyard/DockBuilder.java", 1, "drydocks: checked (drydocks.json)");
        seller("factions/Factions.java", 1, "hands on the lots of the drawing (Estate, PlanBuilder, Towns)");
        seller("factions/Canvas.java", 1, "copies lots of a sub-canvas");
        seller("property/PropertyCommands.java", 1, "test command");
        seller("factions/Towns.java", 4, "LAND or drawn by code: land plots, pad shops/warehouses (PadLots), empty shells");
        seller("property/PlotDistricts.java", 1, "LAND: factory and workshop plots sold bare");
        seller("mining/Mining.java", 1, "LAND: mine and quarry claims");
        seller("property/ParkLayout.java", 5, "LAND: the Industrial Park lots (the list itself)");
    }

    /** Lots sold without a design file on purpose. */
    private static final String[] ALLOWED = {
            "Industrial Park lots (ParkLayout): land, the buyer orders the building",
            "plot districts (plot_districts.json): factory and workshop land",
            "mine and quarry claims: land",
            "town land plots (Towns.landPlot, Towns.plot): land",
            "town pad shops and warehouses (PadLots): drawn by code for every nation, no design file",
            "empty shells (Towns.shell): drawn by code, sold empty"};

    private static final List<String> BAD = new ArrayList<>();
    private static int checked;

    /** What a buyer gets, from the designs: w x d is the building, or the plot when it is land. */
    private record Sale(String nation, String kind, boolean land, int w, int d, long price, String where) {
        int area() { return w * d; }
        @Override public String toString() { return where + " " + kind + " " + w + "x" + d + " $" + price; }
    }
    private static final List<Sale> SALES = new ArrayList<>();
    private static void sale(String nation, String kind, boolean land, int w, int d, long price, String where) { SALES.add(new Sale(nation, kind, land, w, d, price, where)); }

    public static void main(String[] args) throws IOException {
        Path src = Path.of(args[0]);
        Set<String> nations = new TreeSet<>();
        Map<String, Set<String>> sites = mapSites(nations);

        Ap[] airports = new Gson().fromJson(reader("data/indcomplex/airports.json"), Ap[].class);
        List<Ap> sites_ = new ArrayList<>(Arrays.asList(airports));
        sites_.addAll(Arrays.asList(new Gson().fromJson(reader("data/indcomplex/airparks.json"), Ap[].class)));
        for (Ap a : sites_) {
            if (!a.park) continue;
            if (a.isPark() && (!a.id.equals(a.nation + "_park") || Arrays.stream(airports).noneMatch(q -> q.park && q.id.equals(a.nation + "_intl"))))
                BAD.add(a.id + ": a park is <nation>_park and needs that nation's airport with a park");
            for (AirLots.Spec s : a.isPark() ? AirLots.HALF : AirLots.PARK) {
                String where = a.id + "_" + s.id() + " (" + a.nation + " " + s.design() + " " + s.w() + "x" + s.d() + ")";
                checked++;
                String folder = AirLots.design(a.nation, s);
                if (folder == null) { BAD.add(where + ": no design of that size, the lot would be sold as a bare pad"); continue; }
                filled(where, folder, "landmark", s.design());
            }
        }

        // the living towns' lots: a ready one must hold its house (drawn by code), the others are sold as land
        for (var pl : LivingTowns.parse(JsonParser.parseReader(reader("data/indcomplex/nations_map/living.json")).getAsJsonObject()))
            for (var lot : pl.lots()) {
                checked++;
                int[] b = lot.box(), h = lot.ready() ? LivingTowns.homeBox(lot) : b;
                if (h[2] < h[0] || h[3] < h[1] || h[0] < b[0] || h[1] < b[1] || h[2] > b[2] || h[3] > b[3])
                    BAD.add(lot.id() + " (living town lot): " + (lot.ready() ? "its house does not fit the lot" : "empty box"));
            }

        // the estate quarter's finished workshop
        for (var e : sites.entrySet()) {
            if (!e.getValue().contains("estate")) continue;
            String nation = e.getKey(), folder = NationArt.landmarks(nation), where = nation + " estate workshop";
            checked++;
            int[] sz = Arch.landmarkSize("workshops", folder);
            if (sz == null) { BAD.add(where + ": no design workshops/" + folder + ", a bare shell would be sold as the finished workshop"); continue; }
            if (Estate.AT_X + sz[0] - 1 > Estate.LOT_X1 || Estate.AT_Z + sz[1] - 1 > Estate.LOT_Z1)
                BAD.add(where + ": design " + sz[0] + "x" + sz[1] + " does not fit its lot");
            filled(where, "workshops", "landmark", folder);
            sale(nation, "workshop", false, sz[0], sz[1], LotPrice.of(nation, "workshop", sz[0] * sz[1], LotPrice.BUILT), "estate");
            sale(nation, "factory", true, 32, 26, LotPrice.of(nation, "factory", 32 * 26, LotPrice.LAND), "estate");
            for (int i = 0; i < 5; i++) {
                String k = i % 2 == 0 ? "shop" : "warehouse";
                sale(nation, k, false, 12, 12, LotPrice.of(nation, k, 144, LotPrice.BUILT), "estate pad " + i);
            }
        }

        cityLots();   // finished factories, warehouses and workshops on the district lots (NationFactory)

        // town plans: houses for sale, and the city shops and offices
        for (String nation : nations) for (String kind : new String[]{"capital", "town", "colony", "hamlet", "outpost"}) for (Plan p : Plan.variants(nation, kind)) {
            for (Plan.Bld b : p.buildings) {
                boolean city = !b.sale() && b.func().isEmpty() && b.shop().isEmpty() && (b.use().equals("shop") || b.use().equals("office"))
                        && (kind.equals("capital") || kind.equals("town"));
                if (!b.sale() && !city) continue;
                String where = "plan " + nation + "/" + kind + "_" + p.variant + " " + b.use() + " " + b.name() + " at " + b.x() + "," + b.z();
                checked++;
                if (Arch.choices(nation, b.use()).stream().noneMatch(c -> c.name().equals(b.name()))) BAD.add(where + ": no design, the lot gets a guessed size");
                else {
                    filled(where, nation, b.use(), b.name());
                    int[] wd = PlanBuilder.sizeOf(nation, b);
                    if (b.sale()) sale(nation, "house", false, wd[0], wd[1], 40000L, b.name());   // PlanBuilder's flat house price
                    else sale(nation, b.use(), false, wd[0], wd[1], LotPrice.of(nation, b.use(), wd[0] * wd[1], LotPrice.BUILT), b.name());
                }
            }
        }

        // drydocks
        for (DockDef d : DockDef.list()) {
            String[][] parts = {{"dock_hall_" + d.size, "" + d.HL, "" + d.HW}, {"dock_office", null, null}, {"dock_crane", null, null}};
            for (String[] part : parts) {
                String where = d.id + " (" + d.nation + " drydock " + part[0] + ")";
                checked++;
                int[] sz = Arch.landmarkSize(d.nation, part[0]);
                if (sz == null) { BAD.add(where + ": no design"); continue; }
                if (part[1] != null && (sz[0] > Integer.parseInt(part[1]) || sz[1] > Integer.parseInt(part[2])))
                    BAD.add(where + ": design " + sz[0] + "x" + sz[1] + " is larger than its place " + part[1] + "x" + part[2]);
                filled(where, d.nation, "landmark", part[0]);
            }
        }

        oldEstates(sites);
        sellers(src);
        values();
        System.out.println("lot check: " + checked + " lots and dock parts over " + nations.size() + " nations, " + BAD.size() + " bad. Land sold as land on purpose:");
        for (String a : ALLOWED) System.out.println("  allowed: " + a);
        if (!BAD.isEmpty()) {
            for (String b : BAD) System.out.println("  BAD " + b);
            System.exit(1);
        }
    }

    /** A district lot as plot_districts.json has it. */
    private record Plot(Rect lot, int signX, int signZ) {}

    /**
     * Every finished building of finished_lots.json, on every lot it may go to and in every order: it fits its claim (eaves too), claims keep a
     * free block to each other and stay off road, walk and entry, the entrance faces the road, and every city has each kind whose design is here.
     */
    private static void cityLots() throws IOException {
        Set<String> designs = new TreeSet<>();
        for (String folder : new String[]{"factories", "warehouses", "workshops"})
            try (Reader r = reader("data/indcomplex/arch/" + folder + ".json")) {
                for (JsonElement e : JsonParser.parseReader(r).getAsJsonArray()) designs.add(folder + "/" + e.getAsJsonObject().get("name").getAsString());
            }
        Map<String, Integer> done = new TreeMap<>();
        List<String> missing = new ArrayList<>();
        try (Reader r = reader("data/indcomplex/plot_districts.json")) {
            for (JsonElement de : JsonParser.parseReader(r).getAsJsonArray()) {
                JsonObject d = de.getAsJsonObject();
                String id = d.get("id").getAsString(), nation = d.get("nation").getAsString();
                List<Plot> plots = new ArrayList<>();
                for (JsonElement pe : d.getAsJsonArray("plots")) {
                    int[] p = nums(pe.getAsJsonObject(), "r"), s = nums(pe.getAsJsonObject(), "sign");
                    plots.add(new Plot(new Rect(p[0], p[1], p[2], p[3]), s[0], s[1]));
                }
                List<Rect> never = new ArrayList<>();
                for (String k : new String[]{"road", "walk", "entry"}) { int[] p = nums(d, k); never.add(new Rect(p[0], p[1], p[2], p[3])); }
                Map<String, Site> here = new TreeMap<>();
                for (Site s : FinishedPlan.sites()) if (s.district().equals(id)) here.put(s.kind(), s);
                for (String kind : new String[]{"factory", "warehouse", "workshop"}) {
                    Site s = here.get(kind);
                    if (s == null) { BAD.add(id + ": no " + kind + " in finished_lots.json"); continue; }
                    if (!s.nation().equals(nation)) BAD.add(id + " " + kind + ": listed for " + s.nation() + ", the district is " + nation);
                    checked++;
                    if (!designs.contains(s.folder() + "/" + s.art())) { missing.add(nation + " " + kind); continue; }
                    if (design(s, plots, never, nation)) done.merge(kind, 1, Integer::sum);
                }
                claims(id, here, designs, plots, never);
            }
        }
        System.out.println("city lots: finished designs in " + done + " cities; no design yet: " + (missing.isEmpty() ? "none" : String.join(", ", missing)));
    }

    /** One city's building of one kind: the design itself, and every lot it may take. */
    private static boolean design(Site s, List<Plot> plots, List<Rect> never, String nation) {
        String what = nation + " finished " + s.kind();
        int[] tpl = Arch.landmarkSize(s.folder(), s.art());
        Tpl.Cells cells = Tpl.cells(s.folder(), s.art());
        if (tpl == null || cells == null || cells.at().isEmpty()) { BAD.add(what + ": design " + s.folder() + "/" + s.art() + " missing or empty"); return false; }
        if (s.kind().equals("warehouse")) {   // the listed size sets the price: it is the outer walls, without eaves, buttresses and yard
            int[] wd = walls(cells);
            if (wd[0] != s.w() || wd[1] != s.d()) BAD.add(what + ": listed " + s.w() + "x" + s.d() + " in finished_lots.json, the walls of the design measure " + wd[0] + "x" + wd[1]);
        }
        boolean gate = false, door = false;
        int top = 0;
        for (int i = 0; i < cells.at().size(); i++) {
            int[] p = cells.at().get(i); String b = cells.id().get(i);
            top = Math.max(top, p[1]);
            if (p[2] >= tpl[1] / 2) { if (b.contains("garage_door")) gate = true; else if (b.endsWith("_door")) door = true; }
        }
        if (!gate || !door) BAD.add(what + ": no " + (gate ? "entrance door" : "garage door") + " in the front half (+z) of the design");
        if (top > 40) BAD.add(what + ": " + top + " blocks high, the build box ends at 40");
        for (int n = 0; n < s.count(); n++) {
            FinishedPlan.Copy look = FinishedPlan.look(s, n);
            boolean any = look.swap().isEmpty();
            for (var w : look.swap().entrySet()) {
                any |= cells.id().contains(full(w.getKey()));
                String to = full(w.getValue());
                if (to.startsWith("indcomplex:") && LotCheck.class.getClassLoader().getResource("assets/indcomplex/blockstates/" + to.substring(11) + ".json") == null)
                    BAD.add(what + ": palette swap to a block that does not exist, " + to);
            }
            if (!any) BAD.add(what + " no. " + (n + 1) + ": its palette swap names no block of the design");
            if (n > 0) {
                FinishedPlan.Copy first = FinishedPlan.look(s, 0);
                if (look.swap().isEmpty() || look.mirror() == first.mirror() || Objects.equals(look.sign(), first.sign()))
                    BAD.add(what + " no. " + (n + 1) + ": needs to be mirrored, in other materials and under another name than the first");
            }
        }
        boolean ok = true;
        for (int i : s.lots()) {
            Plot p = plots.get(i);
            String at = what + " on " + s.lot(i);
            Direction front = FinishedPlan.front(p.lot, p.signX, p.signZ);
            Rect road = never.get(0);
            boolean northSouth = road.z1() - road.z0() > road.x1() - road.x0();
            Direction street = northSouth ? (road.x1() < p.lot.x0() ? Direction.WEST : Direction.EAST) : (road.z1() < p.lot.z0() ? Direction.NORTH : Direction.SOUTH);
            if (front != street) BAD.add(at + ": faces " + front + ", the road is " + street);
            List<Rect> others = new ArrayList<>();
            for (Plot q : plots) if (q != p) others.add(q.lot);
            FinishedPlan.Fit fit = FinishedPlan.fit(p.lot, front, tpl[0], tpl[1], s.keep(), others, never);
            if (fit == null) { BAD.add(at + ": does not fit the lot"); ok = false; continue; }
            // only a design listed with "keep" (workshops, eaves over the lot line) may claim more than its lot
            if (Arrays.stream(s.keep()).allMatch(k -> k == 0) && !fit.claim().equals(p.lot)) BAD.add(at + ": reaches beyond the lot");
            for (boolean mirror : new boolean[]{false, true}) {
                int out = 0, high = 0;
                for (int k = 0; k < cells.at().size(); k++) {
                    int[] c = cells.at().get(k);
                    int lx = mirror ? tpl[0] - 1 - c[0] : c[0];
                    Rect w = FinishedPlan.world(tpl[0], tpl[1], front, lx, c[2], lx, c[2]);
                    int x = fit.ox() + w.x0(), z = fit.oz() + w.z0();
                    // a workshop's yard may be cut off (fences, garden walls, planting); nothing else of any building may
                    if (!fit.claim().contains(x, z) && !(s.kind().equals("workshop") && yard(cells.id().get(k), c[1]))) { out++; high = Math.max(high, c[1]); }
                }
                if (out > 0)
                    BAD.add(at + (mirror ? " mirrored" : "") + ": " + out + " blocks of the design up to " + high + " high are outside the claim");
            }
            sale(nation, s.kind(), false, s.w(), s.d(), LotPrice.list(nation, s.kind(), false, (p.lot.x1() - p.lot.x0() + 1) * (p.lot.z1() - p.lot.z0() + 1), s.w(), s.d()), "city lot p" + (i + 1));
        }
        return ok;
    }

    /** Width and depth of the outer walls 3 blocks up: the outermost lines that carry at least 55 % of the longest one's full blocks. */
    private static int[] walls(Tpl.Cells cells) {
        List<Map<Integer, Integer>> lines = List.of(new TreeMap<>(), new TreeMap<>());
        for (int i = 0; i < cells.at().size(); i++) {
            int[] p = cells.at().get(i);
            String n = cells.id().get(i); n = n.substring(n.indexOf(':') + 1);
            if (p[1] != 3 || (!n.contains("garage_door") && THIN.matcher(n).find())) continue;
            lines.get(0).merge(p[0], 1, Integer::sum); lines.get(1).merge(p[2], 1, Integer::sum);
        }
        int[] out = new int[2];
        for (int a = 0; a < 2; a++) {
            int most = lines.get(a).values().stream().mapToInt(v -> v).max().orElse(0);
            int[] full = lines.get(a).entrySet().stream().filter(e -> e.getValue() >= 0.55 * most).mapToInt(Map.Entry::getKey).toArray();
            out[a] = full.length == 0 ? 0 : full[full.length - 1] - full[0] + 1;
        }
        return out;
    }
    private static final Pattern THIN = Pattern.compile("(fence|_wall|_pane|_bars|door|trapdoor|_slab|_stairs|lantern|torch|_leaves|_carpet|chain|ladder|_rod|button|_sign|^potted_|^light$|lamp|vine|banner|scaffolding)$|^potted_");

    /** Every order in which a city's lots can be taken: no two claims closer than one free block (lots that did not grow are 4 apart anyway). */
    private static void claims(String id, Map<String, Site> here, Set<String> designs, List<Plot> plots, List<Rect> never) {
        List<List<int[]>> orders = new ArrayList<>();   // {lot, width, depth} steps
        List<int[]> start = new ArrayList<>();
        for (Site s : here.values()) if (designs.contains(s.folder() + "/" + s.art())) orders(s, start, 0, orders);
        Set<String> bad = new TreeSet<>();
        for (List<int[]> order : orders) {
            Site s = here.values().stream().filter(x -> x.lots().length > 0 && x.kind().equals(KINDS[order.get(0)[1]])).findFirst().orElseThrow();
            int[] tpl = Arch.landmarkSize(s.folder(), s.art());
            if (tpl == null) continue;
            List<Rect> claims = new ArrayList<>();
            for (Plot p : plots) claims.add(p.lot);
            for (int[] step : order) {
                Plot p = plots.get(step[0]);
                List<Rect> others = new ArrayList<>(claims); others.remove(step[0]);
                FinishedPlan.Fit fit = FinishedPlan.fit(p.lot, FinishedPlan.front(p.lot, p.signX, p.signZ), tpl[0], tpl[1], s.keep(), others, never);
                if (fit == null) { bad.add(id + " " + s.kind() + " on p" + (step[0] + 1) + ": no room once its neighbour has grown"); break; }
                claims.set(step[0], fit.claim());
            }
            for (int i = 0; i < claims.size(); i++) for (int j = i + 1; j < claims.size(); j++)
                if (claims.get(i).grown(1).meets(claims.get(j))) bad.add(id + ": claims of p" + (i + 1) + " and p" + (j + 1) + " touch or overlap");
        }
        BAD.addAll(bad);
    }

    private static final String[] KINDS = {"factory", "warehouse", "workshop"};
    private static void orders(Site s, List<int[]> taken, int n, List<List<int[]>> out) {
        if (n == s.count()) { out.add(new ArrayList<>(taken)); return; }
        for (int i : s.lots()) {
            if (taken.stream().anyMatch(t -> t[0] == i)) continue;
            taken.add(new int[]{i, Arrays.asList(KINDS).indexOf(s.kind())});
            orders(s, taken, n + 1, out);
            taken.remove(taken.size() - 1);
        }
    }

    private static boolean yard(String id, int y) {
        String n = id.substring(id.indexOf(':') + 1);
        return y <= 1 || n.endsWith("fence") || n.endsWith("_wall") || n.endsWith("leaves") || n.startsWith("moss") || n.startsWith("potted") || n.equals("lantern");
    }
    private static String full(String id) { return id.indexOf(':') < 0 ? "minecraft:" + id : id; }
    private static int[] nums(JsonObject o, String key) {
        var a = o.getAsJsonArray(key); int[] r = new int[a.size()];
        for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsInt();
        return r;
    }

    /**
     * The value rules of tools/lot_value.py over the designs: WARN ONLY until the new factories, workshops and warehouses are in. Town land
     * plots, plot districts and claims are not listed here; lot_value.py reads the whole list from a world.
     */
    private static void values() {
        for (Tier t : Tier.values()) sale("park", t.id, false, t.w, t.d, t.basePrice, "park");
        Map<String, List<String>> warn = new TreeMap<>();
        Map<String, List<Sale>> by = new TreeMap<>();
        for (Sale s : SALES) by.computeIfAbsent(s.nation, k -> new ArrayList<>()).add(s);
        by.forEach((nation, mine) -> {
            List<Sale> done = mine.stream().filter(s -> !s.land).toList();
            Set<String> seen = new HashSet<>();
            for (Sale a : done)
                done.stream().filter(b -> b.kind.equals(a.kind) && b.area() > a.area() && b.price < a.price).findFirst().ifPresent(b -> {
                    if (seen.add(a.kind)) warn(warn, "1 smaller finished building dearer than a bigger one", nation + ": " + a + " > " + b);
                });
            if (!nation.equals("park")) for (Sale a : done) {
                if (a.kind.equals("factory") && (a.area() < Tier.FACTORY.w * Tier.FACTORY.d || done.stream().anyMatch(b -> b.kind.equals("workshop") && b.area() > a.area())))
                    warn(warn, "2 finished factory smaller than a workshop or than spawn's", nation + ": " + a);
                if (a.kind.equals("workshop") && a.area() <= Tier.WORKSHOP.w * Tier.WORKSHOP.d)
                    warn(warn, "4 finished workshop not bigger than spawn's 28x24", nation + ": " + a);
            }
            for (Sale a : mine) if (a.land) done.stream().filter(b -> b.kind.equals(a.kind) && b.area() >= a.area() && b.price <= a.price).findFirst()
                    .ifPresent(b -> warn(warn, "3 bare land costs as much as a finished building that size", nation + ": " + a + " >= " + b));
            int shop = done.stream().filter(s -> s.kind.equals("shop")).mapToInt(Sale::area).max().orElse(0);
            done.stream().filter(s -> s.kind.equals("warehouse") && s.area() <= shop).findFirst()
                    .ifPresent(a -> warn(warn, "5 warehouse not bigger than a shop", nation + ": " + a + ", biggest shop " + shop + " blocks"));
        });
        for (Sale a : SALES) if (a.where.startsWith("city lot")) for (Sale b : SALES)
            if (!b.land && b.nation.equals(a.nation) && b.kind.equals(a.kind) && (a.area() < b.area() && a.price > b.price || a.area() > b.area() && a.price < b.price))
                BAD.add("price: " + a.nation + " " + a + " against " + b);
        System.out.println("value check (warnings only, over the designs): " + warn.values().stream().mapToInt(List::size).sum() + " warnings");
        warn.forEach((rule, rows) -> {
            System.out.println("  WARN " + rule + ": " + rows.size());
            rows.forEach(r -> System.out.println("    " + r));
        });
    }

    private static void warn(Map<String, List<String>> out, String rule, String line) { out.computeIfAbsent(rule, k -> new ArrayList<>()).add(line); }

    private static void filled(String where, String folder, String use, String name) {
        int n = Tpl.filled(folder, use, name);
        if (n <= 0) BAD.add(where + ": design file " + (n < 0 ? "missing" : "empty"));
    }

    private static Reader reader(String path) {
        return new InputStreamReader(Objects.requireNonNull(LotCheck.class.getClassLoader().getResourceAsStream(path), path), StandardCharsets.UTF_8);
    }

    /** nation -> the kinds of places the map gives it */
    private static Map<String, Set<String>> mapSites(Set<String> nations) throws IOException {
        Map<String, Set<String>> out = new TreeMap<>();
        try (Reader r = reader("data/indcomplex/nations_map/map.json")) {
            for (JsonElement e : JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("sites")) {
                JsonObject o = e.getAsJsonObject();
                out.computeIfAbsent(o.get("nation").getAsString(), k -> new TreeSet<>()).add(o.get("kind").getAsString());
            }
        }
        nations.addAll(out.keySet());
        return out;
    }

    private static Claim old(String key, String nation, String kind, int w, int d, boolean owned) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", "EXT"); t.putString("key", key); t.putString("region", nation); t.putString("lotKind", kind);
        t.putInt("x0", -40); t.putInt("z0", 100); t.putInt("x1", -40 + w - 1); t.putInt("z1", 100 + d - 1); t.putLong("price", 1);
        if (owned) t.putUUID("owner", new UUID(1, 2));
        return Claim.load(t);
    }

    /** Old estate workshops are priced by their building; nothing else gets a building size. */
    private static void oldEstates(Map<String, Set<String>> sites) {
        for (var e : sites.entrySet()) {
            if (!e.getValue().contains("estate")) continue;
            String n = e.getKey(), at = n + "_100_-200_";
            int[] s = Arch.landmarkSize("workshops", NationArt.landmarks(n));
            if (s == null) continue;   // reported above
            for (boolean turned : new boolean[]{false, true}) {
                Claim c = old(at + "1", n, "workshop", turned ? 28 : 31, turned ? 31 : 28, false);
                long price = PropertyExt.listPrice(c), want = LotPrice.of(n, "workshop", s[0] * s[1], LotPrice.BUILT);
                if (price != want || c.bw != (turned ? s[1] : s[0]) || c.bd != (turned ? s[0] : s[1]))
                    BAD.add(n + " estate workshop saved by 0.3.1" + (turned ? ", turned" : "") + ": $" + price + " and " + c.bw + "x" + c.bd + ", wanted $" + want + " for " + s[0] + "x" + s[1]);
            }
            for (Claim c : new Claim[]{old(at + "1", n, "workshop", 31, 28, true), old(at + "2", n, "shop", 12, 12, false), old(at + "6", n, "warehouse", 12, 12, false),
                    old(at + "0", n, "factory", 32, 26, false), old(at + "1", n, "workshop", 16, 14, false), old("intl_" + n + "_1", n, "workshop", 31, 28, false)}) {
                PropertyExt.listPrice(c);
                if (c.bw != 0 || c.bd != 0) BAD.add(c.key + " " + c.lotKind + (c.owner != null ? " (owned)" : "") + " is not an unsold estate workshop but got a building size");
            }
        }
    }

    /** No lot seller may be missing from the list above. */
    private static void sellers(Path src) throws IOException {
        Pattern call = Pattern.compile("PropertyExt\\.register\\(|registerLot\\.register\\(|new (Canvas\\.)?LotSpec\\(");
        try (Stream<Path> files = Files.walk(src)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java") && !p.endsWith("LotCheck.java")).toList()) {
                String rel = src.relativize(f).toString().replace('\\', '/');
                int n = 0;
                for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) if (!line.strip().startsWith("//") && !line.strip().startsWith("*")) {
                    var m = call.matcher(line); while (m.find()) n++;
                }
                int[] known = SELLERS.get(rel);
                if (n == 0) continue;
                if (known == null) BAD.add(rel + " registers lots and this check does not cover it");
                else if (known[0] != n) BAD.add(rel + " registers lots " + n + " times, the check knows " + known[0] + " (" + SELLER_NOTE.get(rel) + ")");
            }
        }
    }
}
