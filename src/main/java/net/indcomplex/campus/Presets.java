/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.campus;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import net.indcomplex.IndComplex;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

public final class Presets extends SimpleJsonResourceReloadListener {
    private static volatile Map<String, Preset> ALL = Map.of();

    Presets() { super(new Gson(), "campus_presets"); }

    @Override protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager rm, ProfilerFiller prof) {
        Map<String, Preset> out = new LinkedHashMap<>();
        for (var e : new TreeMap<>(files).entrySet()) {
            String id = e.getKey().getPath();
            try { out.put(id, Preset.read(id, e.getValue().getAsJsonObject())); }
            catch (Exception ex) { IndComplex.LOG.error("[campus] preset {} cannot be read: {}", e.getKey(), ex.toString()); }
        }
        ALL = out;
    }
    public static Collection<Preset> all() { return ALL.values(); }
    public static Preset get(String id) { return ALL.get(id); }
}
