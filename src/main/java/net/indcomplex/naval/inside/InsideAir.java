/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import net.indcomplex.naval.DeckPhysics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Who is in a room of a ship right now: never in water, lit by the lamps. The mixins InsideDryMixin and InsideLightMixin ask here for every entity, so it is one map lookup. */
public final class InsideAir {
    private InsideAir() {}
    private record In(int until, int light) {}
    private static final Map<Integer, In> CLIENT = new ConcurrentHashMap<>(), SERVER = new ConcurrentHashMap<>();

    private static Map<Integer, In> map(Entity e) { return e.level().isClientSide ? CLIENT : SERVER; }
    /** The entity stands in a room of a ship. */
    public static boolean in(Entity e) { return light(e) >= 0; }
    /** Lamp light 0..15 of the room somebody is in, -1 = not in a room. */
    public static int light(Entity e) {
        Map<Integer, In> m = map(e);
        if (m.isEmpty()) return -1;
        In i = m.get(e.getId());
        return i == null || i.until < e.tickCount || i.until > e.tickCount + 40 ? -1 : i.light;
    }

    static void mark(Inside s, InsideSolids g) {
        Map<Integer, In> m = map(s.ship);
        double r = s.ship.insideLength() / 2 + 4;
        AABB box = new AABB(s.ship.getX() - r, s.ship.getY() - 2, s.ship.getZ() - r, s.ship.getX() + r, s.ship.getY() + s.ship.insideHeight() + 2, s.ship.getZ() + r);
        // Always update players & passengers every tick so submarine/below-waterline interiors NEVER flicker wet!
        for (Entity e : s.ship.getPassengers()) one(s, g, m, e);
        for (var p : s.ship.level().players()) if (box.contains(p.position())) one(s, g, m, p);
        if (s.ship.tickCount % 5 != 0) return;
        for (Entity e : s.ship.level().getEntities(s.ship, box, e -> (e instanceof LivingEntity && !(e instanceof net.minecraft.world.entity.player.Player)) || e instanceof ItemEntity)) one(s, g, m, e);
    }
    private static void one(Inside s, InsideSolids g, Map<Integer, In> m, Entity e) {
        Vec3 l = DeckPhysics.local(s.ship, e.position());
        int r = g.plan.roomAt(l.x, l.y + 0.1, l.z);
        if (r < 0) r = g.plan.roomAt(l.x, l.y + 0.8, l.z);
        if (r >= 0) m.put(e.getId(), new In(e.tickCount + 8, light(g.plan.rooms.get(r).kind))); else m.remove(e.getId());
    }

    /** Lamp light of a kind of room, by day and night the same. */
    public static int light(String kind) {
        return switch (kind) { case "passage", "lobby", "wing", "hangar", "boat", "store", "bow", "gun" -> 12; case "cic" -> 7; case "radio" -> 8; default -> 13; };
    }
}
