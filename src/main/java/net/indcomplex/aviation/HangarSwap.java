/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import net.indcomplex.world.Arch;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.arch.Tpl;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class HangarSwap {
    private HangarSwap() {}

    /** @return how many buildings were put on SafeSwap's list */
    public static int register(ServerLevel ow) {
        int n = 0, unbuilt = 0;
        var built = AirData.get(ow.getServer());
        int fresh = 0;
        for (Ap a : Airports.all()) {
            if (a.isPark()) continue;   // never stood with older buildings
            int i = 0;
            for (AirLayout.Bld b : Airports.lay(a).lotBlds) {
                i++;
                String file = b.nation() + "/landmark/" + b.name() + ".nbt";
                var pad = Airports.lay(a).wasBare.get(b);
                String key = (pad != null ? "lot031air:" : "lot030air:") + a.id + "_" + b.name() + "_" + i;
                int version = pad != null ? 1 : 2;
                if (pad == null && !Tpl.hasOld("arch_old030", file)) continue;
                if (!stands(built, a, b)) {   // not built yet: the airport builder draws the new one
                    SafeSwap.done(ow, key, version);
                    unbuilt++; continue;
                }
                // /indc air place takes only an airport of which nothing stands, and older jars neither know placements nor keep them in the save:
                // whatever stands of a placed airport was drawn new. An airport without that proof stays on the swap list.
                if (built.placed.containsKey(a.id)) {
                    SafeSwap.done(ow, key, version);
                    fresh++; continue;
                }
                int h = Arch.landmarkSize(b.nation(), b.name()).length > 2 ? Arch.landmarkSize(b.nation(), b.name())[2] : 40;
                SafeSwap.Frame frame = new SafeSwap.Frame(b.x(), a.g(), b.z(), b.ex(), b.ez(), Rotation.NONE);
                BoundingBox box = new BoundingBox(b.x(), a.g(), b.z(), b.x() + b.ex() - 1, a.g() + h, b.z() + b.ez() - 1);
                SafeSwap.add(ow, key, version, box, pad != null ? SafeSwap.plan(frame, onPad(b, a.town, built.of(a.id)), bare(b, a.g(), pad))
                        : SafeSwap.plan(frame, draw(b, a.town, null), draw(b, a.town, "arch_old030"), draw(b, a.town, "arch_old030r")));
                n++;
            }
        }
        net.indcomplex.IndComplex.LOG.info("lot swap: airport buildings: {} standing, {} not built yet, {} built new", n, unbuilt, fresh);
        return n;
    }

    /**
     * The airport builder is about to draw this chunk: a lot building none of whose chunks stands yet is the current one from here on, so
     * there is nothing to swap at a later start. One that was begun by an older jar (some chunk of it stands) is left on the list.
     */
    static void drawnNew(ServerLevel lv, AirData d, Ap a, AirLayout lay, int cx, int cz) {
        if (a.isPark()) return;
        int i = 0;
        for (AirLayout.Bld b : lay.lotBlds) {
            i++;
            if (b.x() >> 4 > cx || b.x() + b.ex() - 1 >> 4 < cx || b.z() >> 4 > cz || b.z() + b.ez() - 1 >> 4 < cz || stands(d, a, b)) continue;
            boolean pad = lay.wasBare.containsKey(b);
            SafeSwap.done(lv.getServer().overworld(), (pad ? "lot031air:" : "lot030air:") + a.id + "_" + b.name() + "_" + i, pad ? 1 : 2);
        }
    }

    private static boolean stands(AirData d, Ap a, AirLayout.Bld b) {
        var chunks = d.of(a.id);
        for (int x = b.x() >> 4; x <= b.x() + b.ex() - 1 >> 4; x++) for (int z = b.z() >> 4; z <= b.z() + b.ez() - 1 >> 4; z++)
            if (chunks.contains(net.minecraft.world.level.ChunkPos.asLong(x, z))) return true;
        return false;
    }

    private static SafeSwap.Plan bare(AirLayout.Bld b, int g, java.util.List<AirLayout.Op> pad) {
        return (Canvas c) -> { for (AirLayout.Op o : pad) c.fill(o.x0() - b.x(), o.y0() - g, o.z0() - b.z(), o.x1() - b.x(), o.y1() - g, o.z1() - b.z(), o.s()); };
    }

    /**
     * The building on such a lot, block for block what a new world gets (no nation recolouring), with its clerk where the airport builder
     * will not come by again (that chunk is built already).
     */
    private static SafeSwap.Plan onPad(AirLayout.Bld b, String town, it.unimi.dsi.fastutil.longs.LongSet builtChunks) {
        return (Canvas c) -> {
            var placed = Arch.landmark(c::set, b.nation(), b.name(), 0, 0, 0, b.front());
            if (placed == null) return;
            for (var l : b.pl().labels()) c.labels.add(new Canvas.Label(l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text().replace("$TOWN", town), l.color()));   // world places already
            for (var m : placed.marks()) {
                var p = m.pos();
                if (m.kind().equals("clerk") && builtChunks.contains(net.minecraft.world.level.ChunkPos.asLong(c.pos(p.getX(), p.getY(), p.getZ()))))
                    c.npcFacing(p.getX(), p.getY(), p.getZ(), "port_authority", "clerk", m.facing());
            }
        };
    }

    /** Lettering of the old templates; SafeSwap takes down signs with these words. */
    private static final String[] OLD_SIGNS = {"HANGAR No.1", "No.1 BAY ASSEMBLY", "No.2 BAY ASSEMBLY", "No.3 BAY ASSEMBLY", "ENGINE TEST SITE", "TEST CELL 1", "CONTROL", "DANGER", "NO ENTRY"};

    private static SafeSwap.Plan draw(AirLayout.Bld b, String town, String folder) {
        return (Canvas c) -> {
            c.skin = b.nation();
            Tpl.oldFolder = folder;
            try { Arch.landmark(c::set, b.nation(), b.name(), 0, 0, 0, b.front()); }
            finally { Tpl.oldFolder = null; }
            if (folder == null) for (var l : b.pl().labels()) c.labels.add(new Canvas.Label(l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text().replace("$TOWN", town), l.color()));
            else for (String t : OLD_SIGNS) c.labels.add(new Canvas.Label(b.x(), 0, b.z(), net.minecraft.core.Direction.SOUTH, 1f, t, 0));
        };
    }
}
