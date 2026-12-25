/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MakesIndex;
import net.indcomplex.metals.SmeltRecipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.fml.ModList;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The manual: hand written how-to topics (howto.json) plus one page per item and block made from the registries, recipes,
 * machine jobs, smelter recipes, shops and drops. Common code (no client classes): the Tablet builds it when the Guide
 * opens, "/guide check" builds the same thing on the server and reports what is missing.
 */
public final class GuideIndex {
    private GuideIndex() {}

    public record Row(String text, String link, String wp, int style) {
        public static final int TEXT = 0, HEAD = 1, DIM = 2;
    }
    public static final class Page {
        public final String key, title, section;
        /** item whose icon the page shows, or null */
        public final Item icon;
        /** waypoint key of the page's main place, "" = none */
        public final String wp;
        public final List<Row> rows;
        public final String titleLc, hay;
        Page(String key, String title, String section, Item icon, String wp, List<Row> rows, String extra) {
            this.key = key; this.title = title; this.section = section; this.icon = icon; this.wp = wp; this.rows = rows;
            this.titleLc = title.toLowerCase(Locale.ROOT);
            StringBuilder sb = new StringBuilder(titleLc).append(' ').append(extra.toLowerCase(Locale.ROOT));
            for (Row r : rows) sb.append(' ').append(r.text().toLowerCase(Locale.ROOT));
            this.hay = sb.toString();
        }
    }
    public static final class Book {
        /** section titles in order */
        public final List<String> sections = new ArrayList<>();
        public final Map<String, List<Page>> bySection = new HashMap<>();
        public final Map<String, Page> byKey = new LinkedHashMap<>();
        /** items that have a page but no way to get them (should be empty) */
        public final List<String> noSource = new ArrayList<>();
        final Map<String, List<String>> synonyms = new LinkedHashMap<>();

        void add(Page p) {
            if (byKey.putIfAbsent(p.key, p) != null) return;
            bySection.computeIfAbsent(p.section, s -> new ArrayList<>()).add(p);
        }
        /** Best matches first. Every word of the query (or an everyday word for it) has to appear. */
        public List<Page> search(String query) {
            String q = query.trim().toLowerCase(Locale.ROOT);
            if (q.isEmpty()) return List.of();
            Set<String> boosted = new HashSet<>();
            List<String> whole = synonyms.get(q);
            if (whole != null) boosted.addAll(whole);
            String[] words = q.split("\\s+");
            if (whole == null) for (String w : words) { List<String> l = synonyms.get(w); if (l != null) boosted.addAll(l); }
            List<Object[]> hits = new ArrayList<>();
            for (Page p : byKey.values()) {
                boolean all = true;
                for (String w : words) if (!p.hay.contains(w)) { all = false; break; }
                boolean syn = boosted.contains(p.key);
                if (!all && !syn) continue;
                int score = syn ? 200 : 0;
                if (p.titleLc.equals(q)) score += 300;
                else if (p.titleLc.startsWith(q)) score += 120;
                else if (p.titleLc.contains(q)) score += 80;
                else { int n = 0; for (String w : words) if (p.titleLc.contains(w)) n++; score += n * 20; }
                if (p.key.startsWith("topic:")) score += 40;
                hits.add(new Object[]{p, score});
            }
            hits.sort((a, b) -> {
                int c = Integer.compare((int) b[1], (int) a[1]);
                return c != 0 ? c : ((Page) a[0]).title.compareToIgnoreCase(((Page) b[0]).title);
            });
            List<Page> out = new ArrayList<>(hits.size());
            for (Object[] h : hits) out.add((Page) h[0]);
            return out;
        }
    }

    // ------------------------------------------------------------------ data files

    /** Every "find:..." waypoint key the manual uses. */
    static Set<String> findKeys() {
        if (findKeys == null) {
            Set<String> out = new LinkedHashSet<>();
            JsonObject places = read("places.json");
            for (JsonElement e : arr(places, "places")) if (str(e.getAsJsonObject(), "wp").startsWith("find:")) out.add(str(e.getAsJsonObject(), "wp"));
            if (places.has("companies")) for (var e : places.getAsJsonObject("companies").entrySet())
                if (e.getValue().getAsString().startsWith("find:")) out.add(e.getValue().getAsString());
            for (var n : net.indcomplex.factions.Nation.list()) out.add("find:" + n.name() + " capital");
            findKeys = out;
        }
        return findKeys;
    }
    private static Set<String> findKeys;

    /** Name of the key bound to "key.indcomplex.<id>"; the client replaces this with the player's real binding. */
    public static java.util.function.UnaryOperator<String> keyName = id -> id;
    public static final String KEY_PREFIX = "key.indcomplex.";

    public static JsonObject read(String file) {
        try (var in = GuideIndex.class.getResourceAsStream("/assets/indcomplex/guide/" + file)) {
            if (in == null) { IndComplex.LOG.warn("guide: missing {}", file); return new JsonObject(); }
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) { IndComplex.LOG.warn("guide: cannot read {}: {}", file, e.toString()); return new JsonObject(); }
    }
    private static JsonArray arr(JsonObject o, String k) { return o.has(k) ? o.getAsJsonArray(k) : new JsonArray(); }
    private static String str(JsonObject o, String k) { return o.has(k) ? o.get(k).getAsString() : ""; }

    private record Extra(Pattern match, String get, String what, String wp, boolean hidden) {}
    private static final Pattern TOKEN = Pattern.compile("\\{(item|co|price|cmd|app|key|machine):([^}]*)}");

    public static String itemId(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString(); }
    private static Item itemById(String path) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, path)); }
    private static String name(Item i) { return i.getDescription().getString(); }
    private static String money(long v) { return "$" + String.format(Locale.US, "%,d", v); }

    /** Replaces {item:x} {co:x} {price:x} {cmd:x} {app:x} {key:x} {machine:x} (name, size and price of a machine). Unknown ones stay visible so the check finds them. */
    private static String fill(String s, List<String> unknown) {
        Matcher m = TOKEN.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String kind = m.group(1), arg = m.group(2), v = null;
            switch (kind) {
                case "item" -> { Item i = itemById(arg); if (i != net.minecraft.world.item.Items.AIR) v = name(i); }
                case "co" -> { var c = Companies.get(arg); if (c != null) v = c.name(); }
                case "price" -> { long b = Prices.base("indcomplex:" + arg); if (b > 0) v = money(b); }
                case "machine" -> { for (MachineType t : MachineType.values()) if (t.id.equals(arg)) v = t.display + " (" + t.w + " x " + t.d + " x " + t.h + " blocks, " + money(t.price) + ")"; }
                case "cmd" -> v = "/" + arg;
                case "app" -> v = arg;
                case "key" -> v = keyName.apply(KEY_PREFIX + arg);
            }
            if (v == null) { unknown.add(m.group()); v = m.group(); }
            m.appendReplacement(sb, Matcher.quoteReplacement(v));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    // ------------------------------------------------------------------ build

    private static final class Info {
        final List<Row> get = new ArrayList<>(), uses = new ArrayList<>();
        final Set<Item> usedIn = new LinkedHashSet<>();
        String wp = "";
    }

    public static Book build(RecipeManager rm, HolderLookup.Provider reg, long day, List<String> problems) {
        Book book = new Book();
        List<String> unknown = new ArrayList<>();

        List<Extra> extras = new ArrayList<>();
        JsonObject ex = read("extras.json");
        for (JsonElement e : arr(ex, "items")) {
            JsonObject j = e.getAsJsonObject();
            extras.add(new Extra(Pattern.compile(str(j, "match")), str(j, "get"), str(j, "what"), str(j, "wp"), j.has("hidden")));
        }
        JsonObject places = read("places.json");
        Map<String, String> companyWp = new HashMap<>();
        if (places.has("companies")) for (var e : places.getAsJsonObject("companies").entrySet()) companyWp.put(e.getKey(), e.getValue().getAsString());

        Map<Item, Info> infos = new LinkedHashMap<>();
        for (var e : BuiltInRegistries.ITEM.entrySet())
            if (e.getKey().location().getNamespace().equals(IndComplex.MODID)) infos.put(e.getValue(), new Info());

        recipes(rm, reg, infos);
        jobs(infos);
        smelting(infos);
        drops(infos);
        sellers(infos, day, companyWp);

        // hand written topics first, so their sections come before the item lists
        JsonObject how = read("howto.json");
        for (JsonElement s : arr(how, "sections")) book.sections.add(s.getAsString());
        List<JsonElement> topics = new ArrayList<>();
        arr(how, "topics").forEach(topics::add);
        arr(read("estate.json"), "topics").forEach(topics::add);
        for (JsonElement e : topics) {
            JsonObject j = e.getAsJsonObject();
            String id = str(j, "id"), where = str(j, "where");
            if (net.indcomplex.core.Lanes.hidden("topic:" + id)) continue;
            List<Row> rows = new ArrayList<>();
            for (JsonElement b : arr(j, "body")) {
                String raw = b.getAsString();
                String link = null;
                Matcher m = TOKEN.matcher(raw);
                if (m.find() && m.group(1).equals("item")) link = "indcomplex:" + m.group(2);
                rows.add(new Row(fill(raw, unknown), link, null, Row.TEXT));
            }
            for (JsonElement see : arr(j, "see")) if (!net.indcomplex.core.Lanes.hidden("topic:" + see.getAsString())) rows.add(new Row("", "topic:" + see.getAsString(), null, Row.DIM));
            book.add(new Page("topic:" + id, str(j, "title"), str(j, "section"), null, where.equals("none") ? "" : where, rows, str(j, "tags")));
        }
        // "see also" rows get the title of the topic they point to
        for (Page p : book.byKey.values()) for (int i = 0; i < p.rows.size(); i++) {
            Row r = p.rows.get(i);
            if (!r.text().isEmpty() || r.link() == null) continue;
            Page to = book.byKey.get(r.link());
            if (to == null) unknown.add("see:" + r.link());
            p.rows.set(i, new Row("See also: " + (to == null ? r.link() : to.title), r.link(), null, Row.DIM));
        }

        for (JsonElement e : arr(places, "places")) {
            JsonObject j = e.getAsJsonObject();
            List<Row> rows = new ArrayList<>();
            rows.add(new Row(fill(str(j, "text"), unknown), null, null, Row.TEXT));
            for (var c : companyWp.entrySet()) if (c.getValue().equals(str(j, "wp")) && Companies.get(c.getKey()) != null)
                rows.add(new Row("Here: " + Companies.get(c.getKey()).name() + " - " + Companies.get(c.getKey()).sells(), null, null, Row.DIM));
            book.add(new Page("place:" + str(j, "id"), str(j, "title"), "Places", null, str(j, "wp"), rows, str(j, "tags")));
        }
        for (var n : net.indcomplex.factions.Nation.list()) {
            List<Row> rows = new ArrayList<>();
            rows.add(new Row(n.blurb(), null, null, Row.TEXT));
            rows.add(new Row("Led by " + n.leader() + ". Your standing with them is on the Tablet's Nations page.", null, null, Row.DIM));
            book.add(new Page("place:cap_" + n.id(), n.name() + " capital", "Places", null, "find:" + n.name() + " capital", rows, "nation capital city " + n.adjective()));
        }
        if (!book.sections.contains("Places")) book.sections.add("Places");

        JsonObject tips = read("tips.json");
        JsonObject tipMap = tips.has("tips") ? tips.getAsJsonObject("tips") : new JsonObject();
        List<Map.Entry<Item, Info>> sorted = new ArrayList<>(infos.entrySet());
        sorted.sort(Comparator.comparing(e -> name(e.getKey()), String.CASE_INSENSITIVE_ORDER));
        Map<String, List<Page>> groups = new LinkedHashMap<>();
        for (String g : GROUPS) groups.put(g, new ArrayList<>());
        for (var en : sorted) {
            Item item = en.getKey();
            Info in = en.getValue();
            String id = itemId(item), path = Prices.path(id);
            String what = str(tipMap, path), wp = in.wp;
            boolean hidden = false;
            for (Extra x : extras) {
                if (!x.match().matcher(path).matches()) continue;
                if (x.hidden()) hidden = true;
                if (what.isEmpty() && !x.what().isEmpty()) what = fill(x.what(), unknown);
                if (!x.get().isEmpty()) in.get.add(new Row(fill(x.get(), unknown), null, x.wp().isEmpty() ? null : x.wp(), Row.TEXT));
                if (wp.isEmpty()) wp = x.wp();
            }
            if (hidden) continue;
            if (what.isEmpty()) what = describe(item, id, in);
            List<Row> rows = new ArrayList<>();
            rows.add(new Row(what, null, null, Row.TEXT));
            rows.add(new Row("How to get it", null, null, Row.HEAD));
            if (in.get.isEmpty()) { book.noSource.add(id); rows.add(new Row("Not sold or crafted: it comes from the world or an event.", null, null, Row.DIM)); }
            rows.addAll(in.get);
            if (!in.usedIn.isEmpty() || !in.uses.isEmpty()) {
                rows.add(new Row("What it is used for", null, null, Row.HEAD));
                rows.addAll(in.uses);
                int n = 0;
                for (Item out : in.usedIn) {
                    if (n++ == 14) { rows.add(new Row("... and " + (in.usedIn.size() - 14) + " more things", null, null, Row.DIM)); break; }
                    rows.add(new Row("Used to make " + name(out), itemId(out), null, Row.TEXT));
                }
            }
            String group = group(item, id);
            groups.get(group).add(new Page(id, name(item), group, item, wp, rows, path.replace('_', ' ') + " " + group));
        }
        for (var g : groups.entrySet()) {
            if (g.getValue().isEmpty()) continue;
            book.sections.add(g.getKey());
            g.getValue().forEach(book::add);
        }

        JsonObject syn = read("synonyms.json");
        for (var e : syn.entrySet()) {
            List<String> l = new ArrayList<>();
            for (JsonElement v : e.getValue().getAsJsonArray()) {
                String key = v.getAsString();
                if (!book.byKey.containsKey(key)) unknown.add("synonym " + e.getKey() + " -> " + key);
                l.add(key);
            }
            book.synonyms.put(e.getKey(), l);
        }
        if (problems != null) for (String u : unknown) problems.add("unknown reference " + u);
        return book;
    }

    private static final String[] GROUPS = {"Items: machines", "Items: materials", "Items: parts", "Items: tools and tooling", "Items: weapons and armor",
            "Items: blocks", "Items: food and medicine", "Items: other"};

    private static String group(Item item, String id) {
        if (MakesIndex.typeOf(item) != null) return "Items: machines";
        if (item instanceof ArmorItem) return "Items: weapons and armor";
        ItemStack s = new ItemStack(item);
        if (s.has(net.minecraft.core.component.DataComponents.FOOD)) return "Items: food and medicine";
        String cat = Prices.cat(id);
        if (cat.equals(Prices.METAL) || cat.equals(Prices.MATERIAL)) return "Items: materials";
        if (cat.equals(Prices.PART) || cat.equals(Prices.BOUGHT)) return "Items: parts";
        if (cat.equals(Prices.TOOLING)) return "Items: tools and tooling";
        if (item instanceof BlockItem) return "Items: blocks";
        String cls = item.getClass().getName();
        if (cls.startsWith("net.indcomplex.arms.") || cls.startsWith("net.indcomplex.arsenal.") || cls.startsWith("net.indcomplex.military.")
                || cls.startsWith("net.indcomplex.armor.")) return "Items: weapons and armor";
        return "Items: other";
    }

    private static String describe(Item item, String id, Info in) {
        MachineType t = MakesIndex.typeOf(item);
        if (t != null) {
            String makes = MakesIndex.makes(t, 4);
            return "A machine (tier " + t.tier + ")" + (makes.isEmpty() ? "." : " that makes " + makes + ".");
        }
        ItemStack s = new ItemStack(item);
        var food = s.get(net.minecraft.core.component.DataComponents.FOOD);
        if (food != null) return "Food: fills " + food.nutrition() + " hunger points.";
        if (item instanceof ArmorItem a) return "Armor you wear: " + a.getDefense() + " armor points.";
        String cat = Prices.cat(id);
        if (cat.equals(Prices.METAL)) return "Metal stock: raw material that machines cut into parts.";
        if (cat.equals(Prices.MATERIAL)) return "A raw material.";
        if (cat.equals(Prices.TOOLING)) return "Tooling that machines use up while they work.";
        if (cat.equals(Prices.PART) || cat.equals(Prices.BOUGHT)) {
            if (!in.usedIn.isEmpty()) return "A part used to build " + name(in.usedIn.iterator().next()) + (in.usedIn.size() > 1 ? " and other things." : ".");
            return "A finished part you can sell or deliver on a contract.";
        }
        if (item instanceof BlockItem) return "A block you can place.";
        if (!in.usedIn.isEmpty()) return "Used to make " + name(in.usedIn.iterator().next()) + (in.usedIn.size() > 1 ? " and other things." : ".");
        if (s.getMaxStackSize() == 1) return "A piece of gear: hold it to use it.";
        return "An item you can carry, trade or store.";
    }

    private static String list(Map<Item, Integer> in) {
        StringBuilder sb = new StringBuilder();
        for (var e : in.entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getValue()).append("x ").append(name(e.getKey()));
        }
        return sb.toString();
    }
    private static void used(Map<Item, Info> infos, Item in, Item out) {
        Info i = infos.get(in);
        if (i != null && in != out) i.usedIn.add(out);
    }

    private static void recipes(RecipeManager rm, HolderLookup.Provider reg, Map<Item, Info> infos) {
        Map<Item, Integer> count = new HashMap<>();
        for (RecipeHolder<?> h : rm.getRecipes()) {
            Recipe<?> r = h.value();
            ItemStack out;
            try { out = r.getResultItem(reg); } catch (Exception e) { continue; }
            if (out == null || out.isEmpty()) continue;
            Map<Item, Integer> ins = new LinkedHashMap<>();
            for (Ingredient g : r.getIngredients()) {
                ItemStack[] s = g.getItems();
                if (s.length == 0) continue;
                ins.merge(s[0].getItem(), 1, Integer::sum);
                for (ItemStack alt : s) used(infos, alt.getItem(), out.getItem());
            }
            Info i = infos.get(out.getItem());
            if (i == null || count.merge(out.getItem(), 1, Integer::sum) > 3) continue;
            String at = r.getType() == RecipeType.STONECUTTING ? "Stonecutter" : r.getType() == RecipeType.SMELTING ? "Furnace"
                    : r.getType() == RecipeType.BLASTING ? "Blast furnace" : "Crafting table";
            i.get.add(new Row(at + (out.getCount() > 1 ? " (makes " + out.getCount() + ")" : "") + ": " + list(ins), null, null, Row.TEXT));
        }
    }

    private static void jobs(Map<Item, Info> infos) {
        Map<Item, Integer> count = new HashMap<>();
        for (Job j : Jobs.all()) {
            Item out;
            Map<Item, Integer> ins = new LinkedHashMap<>();
            try {
                out = j.output().get();
                for (Job.Input in : j.inputs()) {
                    ItemStack[] s = in.ingredient().getItems();
                    if (s.length == 0) continue;
                    ins.merge(s[0].getItem(), in.count(), Integer::sum);
                    for (ItemStack alt : s) used(infos, alt.getItem(), out);
                }
            } catch (Exception e) { continue; }
            Info i = infos.get(out);
            if (i == null || count.merge(out, 1, Integer::sum) > 3) continue;
            String on = MakesIndex.madeOn(out, 3);
            if (on.isEmpty()) continue;
            i.get.add(new Row("Machine job" + (j.outCount() > 1 ? " (makes " + j.outCount() + ")" : "") + " on " + on + (ins.isEmpty() ? "" : ": " + list(ins)), null, null, Row.TEXT));
        }
        // ships have no machine job: they are built in a drydock
        for (var e : infos.entrySet()) if (e.getKey() instanceof net.indcomplex.naval.ShipItem && MakesIndex.madeOn(e.getKey(), 1).isEmpty())
            e.getValue().get.add(new Row("Built in a shipyard: pick it on the project board, bring the parts and hire welders.", "topic:drydocks", null, Row.TEXT));
        // a machine page links to what it makes
        for (var e : infos.entrySet()) {
            MachineType t = MakesIndex.typeOf(e.getKey());
            if (t == null) continue;
            List<Item> l = MakesIndex.itemsFor(t);
            for (int k = 0; k < Math.min(12, l.size()); k++) e.getValue().uses.add(new Row("Makes " + name(l.get(k)), itemId(l.get(k)), null, Row.TEXT));
            if (l.size() > 12) e.getValue().uses.add(new Row("... and " + (l.size() - 12) + " more jobs (see the machine screen)", null, null, Row.DIM));
        }
    }

    private static void smelting(Map<Item, Info> infos) {
        for (SmeltRecipe r : net.indcomplex.metals.Smelters.ALL) {
            Item out = r.output().get();
            Map<Item, Integer> ins = new LinkedHashMap<>();
            for (SmeltRecipe.In in : r.inputs()) {
                if (in.items().isEmpty()) continue;
                ins.merge(in.items().get(0), in.count, Integer::sum);
                for (Item alt : in.items()) used(infos, alt, out);
            }
            Info i = infos.get(out);
            if (i != null) i.get.add(new Row("Smelt in the " + r.furnace().display + (r.outCount() > 1 ? " (makes " + r.outCount() + ")" : "") + ": " + list(ins), null, null, Row.TEXT));
        }
    }

    /** Block loot tables read from the mod file: only drops that are not the block itself are interesting. */
    private static void drops(Map<Item, Info> infos) {
        var file = ModList.get().getModFileById(IndComplex.MODID);
        if (file == null) return;
        Pattern name = Pattern.compile("\"name\"\\s*:\\s*\"(indcomplex:[a-z0-9_]+)\"");
        Map<Item, List<Item>> from = new LinkedHashMap<>();
        for (var b : BuiltInRegistries.BLOCK.entrySet()) {
            var id = b.getKey().location();
            if (!id.getNamespace().equals(IndComplex.MODID)) continue;
            Path p = file.getFile().findResource("data", IndComplex.MODID, "loot_table", "blocks", id.getPath() + ".json");
            if (!Files.exists(p)) continue;
            try (Reader in = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                StringWriterLite s = new StringWriterLite(in);
                Matcher m = name.matcher(s.text);
                Item block = b.getValue().asItem();
                while (m.find()) {
                    Item drop = BuiltInRegistries.ITEM.get(ResourceLocation.parse(m.group(1)));
                    if (drop != block && infos.containsKey(drop)) from.computeIfAbsent(drop, k -> new ArrayList<>()).add(block);
                }
            } catch (Exception e) { IndComplex.LOG.warn("guide: loot table {}: {}", id, e.toString()); }
        }
        for (var e : from.entrySet()) {
            Set<String> blocks = new LinkedHashSet<>();
            for (Item b : e.getValue()) if (b != net.minecraft.world.item.Items.AIR && blocks.size() < 4) blocks.add(name(b));
            if (!blocks.isEmpty()) infos.get(e.getKey()).get.add(new Row("Break " + String.join(", ", blocks) + " (found in the world)", null, null, Row.TEXT));
        }
    }
    private static final class StringWriterLite {
        final String text;
        StringWriterLite(Reader in) throws java.io.IOException {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[2048];
            for (int n; (n = in.read(buf)) > 0; ) sb.append(buf, 0, n);
            text = sb.toString();
        }
    }

    private static void sellers(Map<Item, Info> infos, long day, Map<String, String> companyWp) {
        List<String> sups = Catalog.suppliers();
        EconData nobody = new EconData();   // isKnown with nobody met = sells online to everyone
        UUID me = new UUID(0, 0);
        for (var e : infos.entrySet()) {
            String id = itemId(e.getKey());
            if (!Prices.priced(id)) continue;
            record Offer(String sup, long price) {}
            List<Offer> offers = new ArrayList<>();
            for (String sup : sups) {
                if (sup.equals("rustys_salvage") || sup.startsWith("test_")) continue;
                double mk;
                try { mk = Catalog.markup(sup, id, day); } catch (Exception x) { continue; }
                if (mk > 0) offers.add(new Offer(sup, net.indcomplex.economy.PriceRules.ASKS.getOrDefault(id, Math.max(1, Math.round(Prices.base(id) * mk)))));
            }
            offers.sort(Comparator.comparingLong(Offer::price));
            Info in = e.getValue();
            List<Row> rows = new ArrayList<>();
            for (int k = 0; k < offers.size(); k++) {
                if (k == 6) { rows.add(new Row("... and " + (offers.size() - 6) + " more shops", null, null, Row.DIM)); break; }
                String sup = offers.get(k).sup();
                Companies.Company co = Companies.get(sup);
                if (co == null) continue;
                String wp = companyWp.get(sup);
                if (wp != null && wp.isEmpty()) wp = null;
                String where = Shops.IN_PERSON_ONLY.contains(sup) ? "in person only" : nobody.isKnown(me, sup) ? "Tablet > Market" : "in person, then also Tablet > Market";
                rows.add(new Row("Buy at " + co.name() + ", about " + money(offers.get(k).price()) + " (" + where + ")", null, wp, Row.TEXT));
                if (in.wp.isEmpty() && wp != null) in.wp = wp;
            }
            in.get.addAll(0, rows);
        }
    }

    // ------------------------------------------------------------------ check

    /** What "/guide check" reports. Empty = good. */
    public static List<String> check(RecipeManager rm, HolderLookup.Provider reg) {
        List<String> out = new ArrayList<>();
        Book b = build(rm, reg, 0, out);
        for (String id : b.noSource) if (!net.indcomplex.core.Lanes.hidden(id)) out.add("no way to get " + id + " (add it to guide/extras.json)");   // a switched-off feature sells none of its goods
        for (var e : BuiltInRegistries.ITEM.entrySet()) {
            if (!e.getKey().location().getNamespace().equals(IndComplex.MODID)) continue;
            String n = name(e.getValue());
            if (n.startsWith("item.") || n.startsWith("block.")) out.add("no name for " + e.getKey().location());
        }
        // every supplier that sells something must be reachable: online for everyone, or a physical seller
        JsonObject places = read("places.json");
        JsonObject physical = places.has("companies") ? places.getAsJsonObject("companies") : new JsonObject();
        EconData nobody = new EconData();
        UUID me = new UUID(0, 0);
        for (String sup : Catalog.suppliers()) {
            Companies.Company co = Companies.get(sup);
            if (co.kind() != Companies.Kind.SUPPLIER || sup.startsWith("test_")) continue;
            boolean sells = false;
            for (String id : Prices.allIds()) if (Catalog.sells(sup, id, 0)) { sells = true; break; }
            if (sells && !physical.has(sup) && !nobody.isKnown(me, sup)) out.add("supplier " + sup + " sells things but has no physical seller and is not online for everyone");
        }
        return out;
    }
}
