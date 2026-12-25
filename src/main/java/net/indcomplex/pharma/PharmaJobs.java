/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.indcomplex.aero.AeroPartItem;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Contracts;
import net.indcomplex.machine.*;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredItem;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;

/** Reads indcomplex_pharma_jobs.txt (same 13-column format as the aero file): pharma equipment, intermediates, jobs, contract pool, issuer bids. */
public final class PharmaJobs {
    private PharmaJobs() {}
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();
    public record Row(String id, String name, String kind, String contract, double k) {}
    public static final List<Row> ROWS = new ArrayList<>();
    private static final Map<String, String[]> POOL = new LinkedHashMap<>();
    public static final String[] ISSUERS = {"halvorsen_biologics", "meridian_pharma", "calloway_therapeutics", "kestrel_biosciences"};

    static Item lookup(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }
    static Metal metal(String c) {
        return switch (c) { case "AL" -> Metal.ALUMINUM; case "TI" -> Metal.TITANIUM; case "NI" -> Metal.NICKEL; case "IN" -> Metal.INCONEL; default -> Metal.STEEL; };
    }

    static void load() {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(PharmaJobs.class.getResourceAsStream("/indcomplex_pharma_jobs.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) { if (line.isBlank() || line.startsWith("#")) continue; row(line.split("\\|", -1)); }
        } catch (Exception e) { throw new IllegalStateException("pharma jobs file", e); }
    }

    private static void row(String[] f) {
        String id = f[0], name = f[1];
        MachineType.Kind kind = MachineType.Kind.valueOf(f[2]);
        int tier = Integer.parseInt(f[3]);
        PartSize size = PartSize.valueOf(f[4]);
        int out = Integer.parseInt(f[5]);
        float secs = Float.parseFloat(f[6]);
        Metal m = metal(f[7]);
        String mat = f[8];
        DeferredItem<Item> it = Reg.item(id, p -> new AeroPartItem(mat, p), new Item.Properties(), Reg.Tab.PARTS);
        Parts.ALL.put(id, it); ITEMS.put(id, it);
        List<Job.Input> ins = new ArrayList<>();
        for (String t : f[9].split(",")) {
            String[] a = t.split(":");
            int n = Integer.parseInt(a[2]);
            Supplier<Ingredient> sup = switch (a[0]) {
                case "ingot" -> { Metal mm = metal(a[1]); yield () -> Ingredient.of(Materials.INGOT.get(mm).get()); }
                case "plate" -> { Metal mm = metal(a[1]); yield () -> Ingredient.of(Materials.PLATE.get(mm).get()); }
                default -> { String pid = a[1]; yield () -> Ingredient.of(lookup(pid)); }
            };
            ins.add(new Job.Input(sup, n));
        }
        Jobs.register(new Job(id, it, out, kind, tier, ins, Math.round(secs * 20), m, true));
        Sizing.job(id, size);
        double k = Double.parseDouble(f[11]);
        if (k != 1.0) PharmaPay.K.put(id, k);
        if (!f[12].equals("-")) POOL.put(id, f[12].split(":"));
        ROWS.add(new Row(id, name, f[2], f[12], k));
    }

    /** Medication recipes (call after Meds.init + load). Legal meds: injection moulder (tier 2) from a sealed med batch + packaging. Street grade: Assembly Bay, cut from legal meds + a batch (sells only to dealers / fences). */
    static void meds() {
        record R(String id, int out, int secs, String... ins) {}
        List<R> legal = List.of(
            new R("painkillers", 8, 8, "part:sealed_med_batch:1", "plate:AL:1"),
            new R("antidote", 4, 10, "part:sealed_med_batch:1", "plate:AL:1"),
            new R("night_eye_drops", 4, 10, "part:sealed_med_batch:1", "plate:AL:1"),
            new R("quick_heal", 4, 12, "part:sealed_med_batch:1", "plate:AL:1", "part:spring_kit:1"),
            new R("adrenaline_shot", 3, 14, "part:sealed_med_batch:1", "plate:AL:1", "part:spring_kit:1"),
            new R("stim_shot", 3, 16, "part:sealed_med_batch:2", "plate:AL:1", "part:spring_kit:1"),
            new R("trauma_kit", 1, 20, "part:sealed_med_batch:2", "plate:AL:2", "part:body_panel:1"));
        for (R r : legal) medJob(r.id(), r.out(), r.secs(), MachineType.Kind.PHARMA, 2, r.ins());
        medJob("street_adrenaline", 2, 14, MachineType.Kind.PHARMA, 1, "reg:adrenaline_shot:2", "part:sealed_med_batch:1");
        medJob("combat_stims", 2, 16, MachineType.Kind.PHARMA, 1, "reg:stim_shot:2", "part:sealed_med_batch:1");
        medJob("black_tar", 1, 20, MachineType.Kind.PHARMA, 1, "reg:trauma_kit:1", "part:sealed_med_batch:2");
    }
    private static void medJob(String id, int out, int secs, MachineType.Kind kind, int tier, String... ins) {
        var it = Meds.ITEMS.get(id);
        List<Job.Input> li = new ArrayList<>();
        for (String t : ins) {
            String[] a = t.split(":"); int n = Integer.parseInt(a[2]);
            Supplier<Ingredient> sup = switch (a[0]) {
                case "plate" -> { Metal mm = metal(a[1]); yield () -> Ingredient.of(Materials.PLATE.get(mm).get()); }
                default -> { String pid = a[1]; yield () -> Ingredient.of(lookup(pid)); }
            };
            li.add(new Job.Input(sup, n));
        }
        Jobs.register(new Job(id, it, out, kind, tier, li, secs * 20, Metal.STEEL, false));
        Sizing.job(id, PartSize.S);
    }

    private static final Object[][] MED_ORDERS = {{"painkillers", 0, 24, 64}, {"antidote", 0, 16, 32}, {"night_eye_drops", 1, 16, 32},
            {"quick_heal", 1, 12, 24}, {"adrenaline_shot", 2, 9, 18}, {"stim_shot", 2, 9, 18}, {"trauma_kit", 3, 4, 10}};

    /** Contract pool + issuer bids. */
    static void economy() {
        for (var e : POOL.entrySet()) {
            String[] c = e.getValue();
            Contracts.addPool(e.getKey(), Integer.parseInt(c[2]), Integer.parseInt(c[3]), c[0], Integer.parseInt(c[1]), c.length > 4 ? Integer.parseInt(c[4]) : -1);
        }
        for (Object[] m : MED_ORDERS) Contracts.addPool((String) m[0], (Integer) m[2], (Integer) m[3], "meridian_pharma", (Integer) m[1], net.indcomplex.economy.PharmaOrders.MIN_GRADE);
        // pharma companies buy finished legal meds in bulk; dealers buy street grade (a pharmacy sells them, see Pharma.init)
        Shops.BUYERS.merge("meridian_pharma", (item, day) -> item.startsWith("indcomplex:") && Meds.LEGAL.contains(item.substring(11)) ? 0.7 : 0, (a, b) -> (item, day) -> Math.max(a.of(item, day), b.of(item, day)));
        Shops.BUYERS.merge("street_dealers", (item, day) -> item.startsWith("indcomplex:") && Meds.STREET.contains(item.substring(11)) ? 0.5 : 0, (a, b) -> (item, day) -> Math.max(a.of(item, day), b.of(item, day)));
        for (String co : ISSUERS) {
            Shops.Factor mine = (item, day) -> {
                if (!item.startsWith("indcomplex:") || !ITEMS.containsKey(item.substring(11))) return 0;
                double k = PharmaPay.K.getOrDefault(item.substring(11), 1.0);
                String[] c = POOL.get(item.substring(11));
                return k * (c != null && c[0].equals(co) ? 1.0 : 0.9);
            };
            Shops.BUYERS.merge(co, mine, (a, b) -> (item, day) -> Math.max(a.of(item, day), b.of(item, day)));
        }
    }
}
