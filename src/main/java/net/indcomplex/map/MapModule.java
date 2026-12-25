/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class MapModule {
    private MapModule() {}
    private static void needPictures() {
        for (String f : new String[]{"height.png", "biome.png", "nation.png"})
            if (MapModule.class.getClassLoader().getResource("data/indcomplex/nations_map/" + f) == null) {
                String v = net.neoforged.fml.ModList.get().getModContainerById(net.indcomplex.IndComplex.MODID).map(c -> c.getModInfo().getVersion().toString()).orElse("?");
                String say = "map pictures missing: indcomplex-" + v + "-oldbuildings.jar not in mods (" + f + ")";
                net.indcomplex.IndComplex.LOG.error(say);
                throw new IllegalStateException(say);
            }
    }
    private static void needClientClasses() {
        if (MapModule.class.getClassLoader().getResource("net/indcomplex/client/ClientSetup.class") != null) return;
        String v = net.neoforged.fml.ModList.get().getModContainerById(net.indcomplex.IndComplex.MODID).map(c -> c.getModInfo().getVersion().toString()).orElse("?");
        net.indcomplex.IndComplex.LOG.error("client jar missing: upload indcomplex-" + v + "-client.jar");
    }
    public static void init(IEventBus modBus) {
        MapNet.init(modBus);
        MapSources.init();
        MapPlaces.init();   // maptrue
        MapTrueCheck.init();
        MapCheck.init();
        net.indcomplex.core.Checks.add("mapjoin", r -> { net.indcomplex.ship.MapJoinCheck.run(r); r.done(); });
        needClientClasses();
        needPictures();
        DeferredRegister<com.mojang.serialization.MapCodec<? extends net.minecraft.world.level.biome.BiomeSource>> bs = DeferredRegister.create(Registries.BIOME_SOURCE, net.indcomplex.IndComplex.MODID);
        bs.register("nations_map", () -> NationsBiomeSource.CODEC);
        bs.register(modBus);
        DeferredRegister<com.mojang.serialization.MapCodec<? extends net.minecraft.world.level.levelgen.DensityFunction>> df = DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, net.indcomplex.IndComplex.MODID);
        df.register("nations_height", () -> MapHeightFunction.KEY.codec());
        df.register(modBus);
    }
}
