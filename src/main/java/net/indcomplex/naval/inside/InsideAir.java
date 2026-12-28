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
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.ShipBase;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Who is in a room of a ship right now: never in water, lit by the lamps. The mixins InsideDryMixin and InsideLightMixin ask here for every entity, so it is one map lookup. */
public final class InsideAir {
    private InsideAir() {}
    private record In(int shipId, int until, int light) {}
    private static final Map<Integer, In> CLIENT = new ConcurrentHashMap<>(), SERVER = new ConcurrentHashMap<>();
    private static final double ENTITY_MARGIN = 0.25;

    private static Map<Integer, In> map(Entity e) { return e.level().isClientSide ? CLIENT : SERVER; }

    /** The entity stands in a room of a ship (or rides a submarine). */
    public static boolean in(Entity e) {
        if (e.getVehicle() instanceof FleetShip fs && fs.cls().isSub()) return true;
        if (light(e) >= 0) return true;
        // Tick-order race safeguard: if the player/passenger ticked before the ship's InsideAir.mark() ran,
        // probe nearby ships once and cache immediately so zero wet ticks or splashes ever leak through.
        if ((e instanceof Player || e.getVehicle() instanceof ShipBase) && touchingOrInWater(e)) {
            Map<Integer, In> m = map(e);
            In cur = m.get(e.getId());
            if (cur != null && cur.shipId == -1 && cur.until >= e.tickCount && cur.until <= e.tickCount + 40) {
                return false;
            }
            return probeNearby(e, m);
        }
        return false;
    }

    /** Lamp light 0..15 of the room somebody is in, -1 = not in a room. */
    public static int light(Entity e) {
        Map<Integer, In> m = map(e);
        if (m.isEmpty()) return -1;
        In i = m.get(e.getId());
        return i == null || i.until < e.tickCount || i.until > e.tickCount + 40 ? -1 : i.light;
    }

    private static boolean touchingOrInWater(Entity e) {
        if (e.isInWater() || e.isInFluidType()) return true;
        return e.level().getFluidState(e.blockPosition()).is(FluidTags.WATER)
                || e.level().getFluidState(BlockPos.containing(e.getX(), e.getEyeY(), e.getZ())).is(FluidTags.WATER);
    }

    private static boolean probeNearby(Entity e, Map<Integer, In> m) {
        if (e.getVehicle() instanceof ShipBase sb && !sb.sinking()) {
            Inside in = sb.inside();
            InsideSolids g = in == null ? null : in.solids();
            if (g != null) {
                Vec3 l = DeckPhysics.local(sb, e.position());
                int r = probeRoom(g.plan, l, e);
                if (r >= 0) {
                    m.put(e.getId(), new In(sb.getId(), e.tickCount + 8, light(g.plan.rooms.get(r).kind)));
                    return true;
                }
            }
        }
        for (ShipBase sb : e.level().getEntitiesOfClass(ShipBase.class, e.getBoundingBox().inflate(80))) {
            if (sb.sinking()) continue;
            Inside in = sb.inside();
            InsideSolids g = in == null ? null : in.solids();
            if (g == null) continue;
            Vec3 l = DeckPhysics.local(sb, e.position());
            int r = probeRoom(g.plan, l, e);
            if (r >= 0) {
                m.put(e.getId(), new In(sb.getId(), e.tickCount + 8, light(g.plan.rooms.get(r).kind)));
                return true;
            }
        }
        m.put(e.getId(), new In(-1, e.tickCount + 4, -1));
        return false;
    }

    static void mark(Inside s, InsideSolids g) {
        Map<Integer, In> m = map(s.ship);
        double r = s.ship.insideLength() / 2 + 4;
        AABB box = new AABB(s.ship.getX() - r, s.ship.getY() - 2, s.ship.getZ() - r, s.ship.getX() + r, s.ship.getY() + s.ship.insideHeight() + 2, s.ship.getZ() + r);
        // Always update players & passengers every tick so submarine/below-waterline interiors NEVER flicker wet!
        for (Entity e : s.ship.getPassengers()) one(s, g, m, e);
        for (var p : s.ship.level().players()) if (box.contains(p.position())) one(s, g, m, p);
        if (s.ship.tickCount % 5 != 0) return;
        for (Entity e : s.ship.level().getEntities(s.ship, box, e -> (e instanceof LivingEntity && !(e instanceof Player)) || e instanceof ItemEntity)) one(s, g, m, e);
    }

    private static void one(Inside s, InsideSolids g, Map<Integer, In> m, Entity e) {
        int shipId = s.ship.getId();
        Vec3 l = DeckPhysics.local(s.ship, e.position());
        int r = probeRoom(g.plan, l, e);
        if (r >= 0) {
            m.put(e.getId(), new In(shipId, e.tickCount + 8, light(g.plan.rooms.get(r).kind)));
        } else if (e.getVehicle() == s.ship && s.ship instanceof FleetShip fs && fs.cls().isSub()) {
            m.put(e.getId(), new In(shipId, e.tickCount + 8, 11));
        } else {
            // Only clear entries belonging to THIS ship so nearby ships within 70m never clobber each other.
            m.computeIfPresent(e.getId(), (id, cur) -> cur.shipId == shipId ? null : cur);
        }
    }

    private static int probeRoom(InsidePlan plan, Vec3 l, Entity e) {
        int r = roomAtMargin(plan, l.x, l.y + 0.1, l.z, ENTITY_MARGIN);
        if (r < 0) r = roomAtMargin(plan, l.x, l.y + 0.8, l.z, ENTITY_MARGIN);
        if (r < 0) r = roomAtMargin(plan, l.x, l.y + e.getEyeHeight(), l.z, ENTITY_MARGIN);
        return r;
    }

    /**
     * Room index at (x, y, z) in ship-local frame with tolerance margin {@code m} over rooms,
     * doors/sills, hatch wells, and steep ladders. Returns -1 if outside.
     */
    public static int roomAtMargin(InsidePlan plan, double x, double y, double z, double m) {
        int exact = plan.roomAt(x, y, z);
        if (exact >= 0) return exact;
        for (InsidePlan.Room r : plan.rooms) {
            if (inBox(r.box, x, y, z, m)) {
                for (float[] c : r.cells) {
                    if (inBox(c, x, y, z, m)) return r.index;
                }
            }
        }
        for (InsidePlan.Door d : plan.doors) {
            float[] h = d.hole();
            if (d.type().equals("hatch")) {
                double top = d.b() >= 0 ? h[4] + m : h[4] + 0.02;
                if (x >= h[0] - m && x <= h[3] + m && z >= h[2] - m && z <= h[5] + m && y >= h[1] - m && y <= top) {
                    return d.a();
                }
            } else if (inBox(h, x, y, z, m)) {
                return d.a();
            }
        }
        for (InsidePlan.Ladder l : plan.ladders) {
            double top = l.b() >= 0 ? l.y1() + m : l.y1() + 0.02;
            float[] w = l.well();
            if (w.length == 4) {
                double bot = (l.a() >= 0 && l.a() < plan.rooms.size() ? Math.min(l.y0(), plan.rooms.get(l.a()).box[4]) : l.y0()) - m;
                if (x >= w[0] - m && x <= w[2] + m && z >= w[1] - m && z <= w[3] + m && y >= bot && y <= top) {
                    return l.a();
                }
            } else {
                double hw = l.w() * 0.5 + m;
                double zMin = Math.min(l.z0(), l.z1()) - 0.3 - m;
                double zMax = Math.max(l.z0(), l.z1()) + 0.3 + m;
                if (Math.abs(x - l.x()) <= hw && z >= zMin && z <= zMax && y >= l.y0() - m && y <= top) {
                    return l.a();
                }
            }
        }
        return -1;
    }

    private static boolean inBox(float[] b, double x, double y, double z, double m) {
        return x >= b[0] - m && x <= b[3] + m && y >= b[1] - m && y <= b[4] + m && z >= b[2] - m && z <= b[5] + m;
    }

    /** Lamp light of a kind of room, by day and night the same. */
    public static int light(String kind) {
        return switch (kind) {
            case "bridge", "wing" -> 11;
            case "passage", "lobby", "hangar", "boat", "store", "bow", "gun" -> 12;
            case "cic" -> 7;
            case "radio" -> 8;
            default -> 13;
        };
    }
}
