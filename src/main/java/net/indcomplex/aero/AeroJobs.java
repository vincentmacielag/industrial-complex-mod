/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aero;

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

/** Reads indcomplex_aero_jobs.txt: registers every aerospace part / engine / airframe item, its job, size, contract pool entry and issuer bid. */
public final class AeroJobs {
    private AeroJobs() {}
    /** Product items made by this module (not the "=existing" outputs), in file order. */
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();
    public static final Set<String> CERTIFIED = new HashSet<>();
    /** Job id -> {group, stage, variant} for the engine/airframe build display (see client/aero). */
    public record Stage(String group, int stage, String variant) {}
    public static final Map<String, Stage> STAGES = new HashMap<>();
    public record Row(String id, String name, String kind, String contract, double k, boolean existing) {}
    public static final List<Row> ROWS = new ArrayList<>();
    private static final Map<String, String[]> POOL = new LinkedHashMap<>();   // item id -> contract fields

    static Item lookup(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }
    static Metal metal(String c) {
        return switch (c) { case "ST" -> Metal.STEEL; case "AL" -> Metal.ALUMINUM; case "TI" -> Metal.TITANIUM; case "NI" -> Metal.NICKEL; case "IN" -> Metal.INCONEL; default -> Metal.STEEL; };
    }

    static void load() {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(AeroJobs.class.getResourceAsStream("/indcomplex_aero_jobs.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                row(line.split("\\|", -1));
            }
        } catch (Exception e) { throw new IllegalStateException("aero jobs file", e); }
        stages();
    }

    private static void row(String[] f) {
        String id = f[0], name = f[1];
        MachineType.Kind kind = MachineType.Kind.valueOf(f[2]);
        int tier = Integer.parseInt(f[3]);
        PartSize size = PartSize.valueOf(f[4]);
        int out = Integer.parseInt(f[5]);
        float secs = Float.parseFloat(f[6]);
        Metal m = metal(f[7]);
        boolean existing = name.startsWith("=");
        Supplier<? extends Item> output;
        if (existing) { String path = name.substring(1); output = () -> lookup(path); }
        else {
            String mat = f[8];
            DeferredItem<Item> it = Reg.item(id, p -> new AeroPartItem(mat, p), new Item.Properties(), Reg.Tab.PARTS);
            Parts.ALL.put(id, it); ITEMS.put(id, it); output = it;
        }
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
        Jobs.register(new Job(id, output, out, kind, tier, ins, Math.round(secs * 20), m, true));
        Sizing.job(id, size);
        if (!f[10].isEmpty()) {
            List<MachineType> only = new ArrayList<>();
            for (String s : f[10].split("\\+")) only.add(MachineType.valueOf(s));
            Sizing.only(id, only.toArray(new MachineType[0]));
        }
        double k = Double.parseDouble(f[11]);
        String outId = existing ? name.substring(1) : id;
        if (k != 1.0 && !existing) AeroPay.K.put(id, k);
        if (id.endsWith("_engine") && kind == MachineType.Kind.TEST || kind == MachineType.Kind.FIRE) CERTIFIED.add(id);
        if (!f[12].equals("-")) POOL.put(id, f[12].split(":"));
        ROWS.add(new Row(id, name, f[2], f[12], k, existing));
    }

    private static void stages() {
        String[][] s = {
                {"jet_rotor_assembly", "jet", "1", "core"}, {"core_assembly", "jet", "2", "core"},
                {"turbofan_ti_untested", "jet", "3", "turbofan_ti"}, {"turbofan_cf_untested", "jet", "3", "turbofan_cf"}, {"turbojet_untested", "jet", "3", "turbojet"},
                {"thrust_chamber_assembly", "rocket", "1", "heavy"}, {"rocket_powerhead", "rocket", "2", "heavy"},
                {"heavy_rocket_untested", "rocket", "3", "heavy"}, {"vacuum_rocket_untested", "rocket", "3", "vacuum"},
                {"airframe_structure", "air", "1", "airliner"}, {"airframe_systems", "air", "2", "airliner"},
                {"business_jet", "air", "3", "business"}, {"airliner", "air", "3", "airliner"}, {"transport_aircraft", "air", "3", "transport"},
                {"jig_fighter_jet", "air", "3", "fighter"}, {"jig_civil_plane", "air", "3", "business"}, {"jig_private_jet", "air", "3", "business"}, {"jig_passenger_airliner", "air", "3", "airliner"}, {"jig_stealth_jet", "air", "3", "stealth"},
                {"turbofan_ti_engine", "test", "1", "turbofan_ti"}, {"turbofan_cf_engine", "test", "1", "turbofan_cf"}, {"turbojet_engine", "test", "1", "turbojet"},
                {"heavy_rocket_engine", "fire", "1", "heavy"}, {"vacuum_rocket_engine", "fire", "1", "vacuum"}};
        for (String[] r : s) STAGES.put(r[0], new Stage(r[1], Integer.parseInt(r[2]), r[3]));
    }

    /** Called when the game is set up (after every item is registered): contract pool + issuer bids. */
    static void economy() {
        for (var e : POOL.entrySet()) {
            String[] c = e.getValue();
            Contracts.addPool(e.getKey(), Integer.parseInt(c[2]), Integer.parseInt(c[3]), c[0], Integer.parseInt(c[1]), c.length > 4 ? Integer.parseInt(c[4]) : -1);
        }
        for (String co : new String[]{"atlas_aerospace", "helix_propulsion", "ironvale_defense", "orbital_launch_services"}) {
            Shops.Factor mine = (item, day) -> item.startsWith("indcomplex:") && AeroPay.K.containsKey(item.substring(11)) ? AeroPay.K.get(item.substring(11)) * (co.equals("atlas_aerospace") ? 1.0 : 0.9) : 0;
            Shops.BUYERS.merge(co, mine, (a, b) -> (item, day) -> Math.max(a.of(item, day), b.of(item, day)));
        }
    }
}
