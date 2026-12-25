/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import net.indcomplex.core.Checks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.*;

final class MapCheck {
    private MapCheck() {}

    static void init() {
        Checks.add("map", r -> {
            ServerLevel ow = r.server.overworld();
            ServerPlayer p = FakePlayerFactory.getMinecraft(ow);
            NationMap m = NationMap.get();
            r.check("the map data has sites and nations", !m.sites.isEmpty() && !m.nationIds.isEmpty());
            int chunks = ow.getChunkSource().getLoadedChunksCount(), failed = MapLayers.failures();
            Set<String> allOn = new HashSet<>();
            for (MapLayers.Layer l : MapLayers.layers()) {
                if (!l.onByDefault()) allOn.add(l.id());
                if (!MapLayers.fed(l.id())) continue;
                List<MapLayers.Mark> marks = MapLayers.marks(p, l.id());
                Set<String> ids = new HashSet<>();
                String twice = "";
                for (MapLayers.Mark k : marks) if (!ids.add(k.id)) twice = k.id;
                r.check("layer " + l.id() + ": " + marks.size() + " marks, no id twice", twice.isEmpty(), twice);
                r.check("layer " + l.id() + ": every mark has a name and lies on the map",
                        marks.stream().allMatch(k -> !k.name.isBlank() && Math.abs(k.x) <= NationMap.BORDER * 2 && Math.abs(k.z) <= NationMap.BORDER * 2),
                        marks.stream().filter(k -> k.name.isBlank() || Math.abs(k.x) > NationMap.BORDER * 2 || Math.abs(k.z) > NationMap.BORDER * 2).map(k -> k.id).findFirst().orElse(""));
            }
            r.check("no provider failed", MapLayers.failures() == failed);
            r.check("asking the layers loaded no chunk", ow.getChunkSource().getLoadedChunksCount() <= chunks, ow.getChunkSource().getLoadedChunksCount() - chunks);
            Map<String, Integer> sent = new HashMap<>();
            CompoundTag all = MapNet.snapshot(p, allOn, sent);
            int full = bytes(all), again = bytes(MapNet.snapshot(p, allOn, sent));
            r.check("one full answer with every layer on is under 200 kB (" + full + " bytes)", full < 200_000, full);
            r.check("an unchanged answer is small (" + again + " bytes)", again < 20_000, again);
            r.check("the 13 new areas are listed", Areas.all().size() == 13, Areas.all().size());
            String wrong = "";
            for (Areas.Area a : Areas.all()) {
                NationMap.Site site = m.byId.get("area_" + a.id());
                int[] f = a.rect("airport.fp");
                if (site == null || site.landmass() != a.landmass() || m.heightAt(site.x(), site.z()) != a.y()
                        || m.heightAt(f[0], f[1]) != a.y() || m.heightAt(f[2], f[3]) != a.y()) wrong += a.id() + " ";
            }
            r.check("every new area has its site and flat ground at its middle and airstrip", wrong.isEmpty(), wrong);
            r.done();
        });
    }

    private static int bytes(CompoundTag t) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        NbtIo.write(t, new DataOutputStream(b));
        return b.size();
    }
}
