/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex;

import com.mojang.logging.LogUtils;
import net.indcomplex.core.ModSounds;
import net.indcomplex.core.Reg;
import net.indcomplex.material.Materials;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(IndComplex.MODID)
public class IndComplex {
    public static final String MODID = "indcomplex";
    public static final Logger LOG = LogUtils.getLogger();

    public IndComplex(IEventBus modBus, ModContainer container) {
        Materials.init();
        ModSounds.init();
        Modules.init(modBus, container);
        net.indcomplex.strategic.StrategicModule.init(modBus);
        Reg.init(modBus);
        net.indcomplex.core.VersionGate.init(modBus);
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.COMMON, net.indcomplex.core.Config.SPEC);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.indcomplex.dev.DevCommands::register);
        net.indcomplex.core.SlowTicks.init();
        net.indcomplex.orders.Orders.init();
        if (!net.neoforged.fml.loading.FMLEnvironment.production)
            modBus.addListener((net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent e) -> dumpIds());
        LOG.info("Industrial Complex loaded");
    }

    /** Dev only: list our registry ids so tools/gen_data.py can check for missing models/names. */
    private static void dumpIds() {
        try {
            StringBuilder sb = new StringBuilder();
            for (var e : net.minecraft.core.registries.BuiltInRegistries.ITEM.entrySet()) {
                var id = e.getKey().location();
                if (!id.getNamespace().equals(MODID)) continue;
                sb.append(e.getValue() instanceof net.minecraft.world.item.BlockItem ? "block " : "item ").append(id.getPath()).append('\n');
            }
            for (var e : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.entrySet())
                if (e.getKey().location().getNamespace().equals(MODID)) sb.append("entity ").append(e.getKey().location().getPath()).append('\n');
            java.nio.file.Files.writeString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("indcomplex_ids.txt"), sb.toString());
        } catch (Exception ex) { LOG.warn("id dump failed", ex); }
    }

}
