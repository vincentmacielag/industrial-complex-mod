/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.shipyard;

import net.indcomplex.IndComplex;
import net.indcomplex.world.Blend;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** r7-blend: for every built drydock near a player (or forced by /indc drydock build) the land round the dock is graded into the terrain by the shared Blend kit,
 *  then a street ties the yard road to the nearest existing road. Runs by itself (own tick), resumable per chunk, cheap once finished. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class DockBlend {
    private DockBlend() {}
    private static final Map<String, Blend.Spec> SPEC = new HashMap<>();
    private static final Map<String, Blend.Road> TIE = new HashMap<>();
    private static final Set<String> FORCE = new HashSet<>(), FINISHED = new HashSet<>();

    static void force(String id) { FORCE.add(id); FINISHED.remove(id); }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (!Blend.enabled || !net.indcomplex.map.NationMap.mapMode) return;
        ServerLevel ow = e.getServer().overworld();
        if (ow.players().isEmpty() && FORCE.isEmpty()) return;
        long tc = e.getServer().getTickCount();
        if (tc % 2 != 0) return;
        DockData data = DockData.get(ow);
        for (DockDef d : DockDef.list()) {
            if (FINISHED.contains(d.id) || !data.st(d.id).built) continue;
            boolean near = FORCE.contains(d.id);
            if (!near) { BlockPos c = d.center(64); for (ServerPlayer p : ow.players()) { double dx = p.getX() - c.getX(), dz = p.getZ() - c.getZ(); if (dx * dx + dz * dz < 300.0 * 300.0) { near = true; break; } } }
            if (!near) continue;
            int[] b = d.bounds();
            Blend.Spec sp = SPEC.computeIfAbsent(d.id, k -> new Blend.Spec(d.id, b[0], b[1], b[2], b[3], DockBuilder.deckY(ow)).width(8, 56).edge(Blend.Edge.FENCE).skip(net.indcomplex.living.road.LivingRoads::covers).seed(d.id.hashCode()));
            if (tc % 20 == 4) Blend.request(ow, sp);
            if (!Blend.tick(ow, sp, 2_500_000L)) continue;
            Blend.Road r = TIE.computeIfAbsent(d.id, k -> {
                BlockPos s = d.at(d.u0(), d.hw + 6, DockBuilder.deckY(ow));   // the back end of the yard road
                return new Blend.Road(d.id, s.getX(), s.getY(), s.getZ(), 120).avoid((x, z) -> x >= b[0] - 2 && x <= b[2] + 2 && z >= b[1] - 2 && z <= b[3] + 2);
            });
            Blend.Status st = Blend.tie(ow, r, 2_500_000L);
            if (st == Blend.Status.DONE || st == Blend.Status.NONE) { FINISHED.add(d.id); FORCE.remove(d.id); }
        }
    }
}
