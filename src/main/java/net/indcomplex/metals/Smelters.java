/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metals;

import net.indcomplex.machine.MachineType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class Smelters {
    private Smelters() {}

    public enum Kind {
        CRUCIBLE("crucible_furnace", "Crucible Furnace", MachineType.CRUCIBLE, 16, 1, 220, 1200),
        ARC("electric_arc_furnace", "Electric Arc Furnace", MachineType.ARC_FURNACE, 32, 2, 150, 9500),
        VACUUM("vacuum_induction_furnace", "Vacuum Induction Furnace", MachineType.VACUUM_FURNACE, 16, 3, 340, 75000);
        public final String id, display;
        public final MachineType type;
        /** Units per cycle. */
        public final int batch;
        public final int tier;
        /** Heat (burn ticks of fuel) used per unit smelted. A coal gives 1600. */
        public final int heatPerUnit;
        public final int price;
        Kind(String id, String display, MachineType type, int batch, int tier, int heat, int price) {
            this.id = id; this.display = display; this.type = type; this.batch = batch; this.tier = tier; this.heatPerUnit = heat; this.price = price;
        }
        public static Kind of(MachineType t) { for (Kind k : values()) if (k.type == t) return k; return CRUCIBLE; }
    }

    public static final List<SmeltRecipe> ALL = new ArrayList<>();

    @SafeVarargs
    private static Supplier<List<Item>> items(Supplier<? extends Item>... s) {
        return () -> { List<Item> out = new ArrayList<>(); for (var x : s) out.add(x.get()); return out; };
    }
    @SafeVarargs
    private static SmeltRecipe.In in(int n, Supplier<? extends Item>... s) { return new SmeltRecipe.In(items(s), n); }

    public static void init() {
        Supplier<Item> iron = () -> Items.IRON_INGOT;
        // ---- Crucible Furnace: cheap, slow. Beginner steel, aluminum and nickel (1 ore -> 1 ingot).
        add("steel_crucible", Kind.CRUCIBLE, List.of(in(1, iron)), Metals.steel(), 1, 480);
        add("aluminum_crucible", Kind.CRUCIBLE, List.of(in(1, Metals.rawAl(), Metals.oreAl(), Metals.deepAl(), Metals.redAl())), Metals.aluminum(), 1, 720);
        add("nickel_crucible", Kind.CRUCIBLE, List.of(in(1, Metals.rawNi(), Metals.oreNi(), Metals.deepNi())), Metals.nickel(), 1, 960);
        // ---- Electric Arc Furnace: fast and bulk, better yield (8 ore -> 9 ingots), also chromium.
        add("steel_arc", Kind.ARC, List.of(in(1, iron)), Metals.steel(), 1, 220);
        add("steel_block_arc", Kind.ARC, List.of(in(1, () -> Items.IRON_BLOCK)), Metals.steelBlock(), 1, 420);
        add("aluminum_arc", Kind.ARC, List.of(in(8, Metals.rawAl(), Metals.oreAl(), Metals.deepAl(), Metals.redAl())), Metals.aluminum(), 9, 320);
        add("nickel_arc", Kind.ARC, List.of(in(8, Metals.rawNi(), Metals.oreNi(), Metals.deepNi())), Metals.nickel(), 9, 520);
        add("chromium_arc", Kind.ARC, List.of(in(4, Metals.rawCr(), Metals.oreCr(), Metals.deepCr())), Metals.chromium(), 4, 560);
        // ---- Vacuum Induction Furnace: titanium and Inconel (nickel + chromium + iron).
        add("titanium_vacuum", Kind.VACUUM, List.of(in(1, Metals.rawTi(), Metals.oreTi(), Metals.deepTi())), Metals.titanium(), 1, 700);
        add("blend_vacuum", Kind.VACUUM, List.of(in(2, () -> net.indcomplex.material.Materials.INCONEL_BLEND.get())), Metals.inconel(), 1, 500);
        add("inconel_vacuum", Kind.VACUUM, List.of(in(2, Metals.nickel()), in(1, Metals.chromium()), in(1, iron)), Metals.inconel(), 2, 800);
    }

    private static void add(String id, Kind k, List<SmeltRecipe.In> in, Supplier<? extends Item> out, int n, int ticks) {
        ALL.add(new SmeltRecipe(id, k, in, out, n, ticks));
    }

    private static final java.util.Map<Kind, List<SmeltRecipe>> BY_KIND = new java.util.EnumMap<>(Kind.class);
    public static synchronized List<SmeltRecipe> forKind(Kind k) {
        return BY_KIND.computeIfAbsent(k, kk -> { List<SmeltRecipe> out = new ArrayList<>(); for (SmeltRecipe r : ALL) if (r.furnace() == kk) out.add(r); return java.util.Collections.unmodifiableList(out); });
    }

    public static boolean gridPowered(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) { return DEV_GRID || net.indcomplex.power.Power.gridPowered(level, pos); }
    public static volatile boolean DEV_GRID = false;
}
