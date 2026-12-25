/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class Wear {
    private Wear() {}
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue ON;
    private static final ModConfigSpec.IntValue DUE;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("generators");
        ON = b.comment("Steam, gas and diesel generators need a service kit now and then. Overdue ones burn twice the fuel.").define("wear", false);
        DUE = b.comment("Running ticks between services (144000 = 2 real hours).").defineInRange("serviceTicks", 144000, 1200, 100000000);
        b.pop();
        SPEC = b.build();
    }
    public static void init() { ModList.get().getModContainerById("indcomplex").orElseThrow().registerConfig(ModConfig.Type.COMMON, SPEC, "indcomplex-power.toml"); }
    public static boolean on() { return SPEC.isLoaded() && ON.get() && net.indcomplex.core.Lanes.on("power"); }
    public static int due() { return DUE.get(); }
    public static boolean wears(Gen g) { return g == Gen.DIESEL || g == Gen.STEAM || g == Gen.GAS; }
    /** The item path of the service kit this generator takes. */
    public static String kit(Gen g) { return g == Gen.DIESEL ? "service_kit_s" : "service_kit_m"; }
    public static Item item(String path) { return BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id(path)); }
}
