/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.mesh;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Loads assets/indcomplex/mesh/NAME.icm once and keeps it until resources reload. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class Meshes {
    private Meshes() {}

    private static final Map<String, Optional<Mesh>> CACHE = new HashMap<>();

    /** Null when the file is missing or broken (logged once): the caller then draws the old way. */
    public static Mesh get(String name) {
        Optional<Mesh> m = CACHE.get(name);
        if (m == null) CACHE.put(name, m = load(name));
        return m.orElse(null);
    }

    private static Optional<Mesh> load(String name) {
        try (var in = new DataInputStream(new BufferedInputStream(
                Minecraft.getInstance().getResourceManager().getResourceOrThrow(Reg.id("mesh/" + name + ".icm")).open()))) {
            return Optional.of(Mesh.read(in));
        } catch (Exception e) {
            IndComplex.LOG.error("mesh {} could not be loaded, drawing the old model", name, e);
            return Optional.empty();
        }
    }

    @SubscribeEvent
    public static void reload(RegisterClientReloadListenersEvent e) {
        e.registerReloadListener((ResourceManagerReloadListener) rm -> CACHE.clear());
    }
}
