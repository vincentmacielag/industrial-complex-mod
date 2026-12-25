/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.indcomplex.automation.Delivery;
import net.indcomplex.core.Hooks;
import net.indcomplex.naval.NavalData;
import net.indcomplex.naval.ShipSchedule;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** What you see: a real truck drives up, a real helicopter lands on the pad, stays a few seconds and leaves. Only when a player is near; otherwise shipments just run on their timer. */
final class Scenes {
    private Scenes() {}
    private static final List<Scene> LIST = new ArrayList<>();
    static void clear() { LIST.clear(); }

    private static final class Scene {
        ServerLevel lv; Entity e; boolean heli, train, pickup; Vec3 spot, dir, start; int t; double groundY;
        final List<Entity> cars = new ArrayList<>();   // train: loco + wagons (block displays)
        Entity crate;                                  // the crate carried in (pickup) or out (delivery) while it stands
        static final int IN = 120, STAY = 140, OUT = 120;
    }

    /** the shipment was just booked: show the pickup where it makes sense (only when a player is there) */
    static void pickup(ServerPlayer p, Method m, ShipData.Shipment s, BlockPos dronePad) { pickup(p, m, s, dronePad, p.serverLevel(), p.blockPosition(), p.position()); }
    /** The same where the goods stand: at = the block, spot = where the truck pulls up. */
    static void pickup(ServerPlayer p, Method m, ShipData.Shipment s, BlockPos dronePad, ServerLevel lv, BlockPos at, Vec3 spot) {
        if (p.serverLevel() != lv && m != Method.DRONE && m != Method.SHIP) return;   // nobody there to see it
        if (m == Method.TRUCK) { if (!net.indcomplex.core.Lanes.on("freight")) start(lv, false, spot, p, true); }
        else if (m == Method.HELI) { BlockPos pad = Ship.padFor(p, at); if (pad != null) start(lv, true, Vec3.atBottomCenterOf(pad), p, true); }
        else if (m == Method.TRAIN) { var st = Ship.stationNear(lv, at); if (st != null) startTrain(lv, st, p, true); }
        else if (m == Method.DRONE && dronePad != null) Delivery.launch(lv, dronePad, List.of(), true);
        else if (m == Method.SHIP) freighterAt(lv, at);
    }

    static void delivery(ServerLevel lv, Method m, BlockPos dest, ShipData.Shipment s, ServerPlayer p) {
        if (m == Method.TRUCK) { if (!net.indcomplex.core.Lanes.on("freight")) start(lv, false, Vec3.atBottomCenterOf(dest), p, false); }
        else if (m == Method.HELI) start(lv, true, Vec3.atBottomCenterOf(dest), p, false);
        else if (m == Method.TRAIN) { var st = Ship.stationNear(lv, dest); if (st != null) startTrain(lv, st, p, false); }
        else if (m == Method.SHIP) freighterAt(lv, dest);
    }

    /** a container ship comes in at the harbour nearest to pos (the naval module's own visit: arrives, docks, leaves) when somebody is there to see it */
    static void freighterAt(ServerLevel lv, BlockPos pos) {
        try {
            NavalData.Port port = NavalData.get(lv).nearest(pos, 160);
            if (port != null && port.hasLayout()) ShipSchedule.dispatch(lv, port, false);
        } catch (Throwable t) { net.indcomplex.IndComplex.LOG.warn("[ship] freighter scene skipped: {}", t.toString()); }
    }

    /** entities of an earlier run (saved with the world) are removed again: a scene never outlives its server */
    static void onJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || spawning) return;
        if (e.getEntity().getTags().contains("indc_ship") && LIST.stream().noneMatch(sc -> sc.e == e.getEntity())) e.setCanceled(true);
    }
    static void stopAll() { for (Scene sc : LIST) killScene(sc); LIST.clear(); }
    private static boolean spawning;

    private static void start(ServerLevel lv, boolean heli, Vec3 spot, ServerPlayer near, boolean pickup) {
        if (LIST.size() >= 3 || near.distanceToSqr(spot) > 90 * 90) return;
        Scene sc = new Scene();
        sc.lv = lv; sc.heli = heli; sc.pickup = pickup;
        double ang = lv.random.nextDouble() * Math.PI * 2;
        sc.dir = new Vec3(Math.cos(ang), 0, Math.sin(ang));
        // the truck parks beside the drop spot, the helicopter lands on it
        sc.spot = heli ? spot : spot.add(sc.dir.scale(-7).add(-sc.dir.z * 4, 0, sc.dir.x * 4));
        sc.start = sc.spot.add(sc.dir.scale(heli ? -70 : -55));
        sc.groundY = spot.y;
        Entity e;
        spawning = true;
        try { e = Hooks.spawnVehicle.spawn(lv, BlockPos.containing(sc.start), heli ? "transport_helicopter" : "pickup_truck", "", false); } finally { spawning = false; }
        if (e == null) return;
        e.addTag("indc_ship");
        sc.e = e;
        sc.crate = display(lv, spot, "indcomplex:ship_crate", 0.9f, 0.9f, 0.9f, 0f);
        LIST.add(sc);
        place(sc, sc.start, 0);
    }

    // ------------------------------------------------------------------ the freight train: block-display cars that roll along the station track
    private static void startTrain(ServerLevel lv, net.indcomplex.rail.RailNet.Station st, ServerPlayer near, boolean pickup) {
        Vec3 c = new Vec3(st.x + 0.5, st.y + 1.0, st.z + 0.5);
        if (LIST.size() >= 3 || near.distanceToSqr(c) > 110 * 110) return;
        Scene sc = new Scene();
        sc.lv = lv; sc.train = true; sc.pickup = pickup;
        sc.dir = new Vec3(st.ux, 0, st.uz).normalize();
        sc.spot = c; sc.start = c.add(sc.dir.scale(-95)); sc.groundY = c.y;
        float yaw = (float) (Mth.atan2(-sc.dir.x, sc.dir.z) * Mth.RAD_TO_DEG);
        // loco first (black body, red nose, dark roof), then three wagons
        sc.cars.add(display(lv, sc.start, "minecraft:black_concrete", 2.2f, 2.4f, 7f, yaw));
        sc.cars.add(display(lv, sc.start, "minecraft:red_concrete", 2.0f, 1.0f, 1.0f, yaw));
        sc.cars.add(display(lv, sc.start, "minecraft:gray_concrete", 2.4f, 0.3f, 7.4f, yaw));
        for (int i = 0; i < 3; i++) {
            sc.cars.add(display(lv, sc.start, i == 1 ? "minecraft:blue_concrete" : "minecraft:brown_concrete", 2.2f, 2.2f, 7f, yaw));
            sc.cars.add(display(lv, sc.start, "minecraft:gray_concrete", 2.4f, 0.25f, 7.4f, yaw));
        }
        sc.crate = display(lv, c, "indcomplex:ship_crate", 0.9f, 0.9f, 0.9f, 0f);
        LIST.add(sc);
        placeTrain(sc, sc.start);
    }
    /** car index -> distance behind the loco (centre to centre) and the extra height (roofs ride on top) */
    private static void placeTrain(Scene sc, Vec3 head) {
        float yaw = (float) (Mth.atan2(-sc.dir.x, sc.dir.z) * Mth.RAD_TO_DEG);
        double[] back = {0, 0, 0, 8, 8, 16, 16, 24, 24};
        double[] up = {0.45, 0.6, 2.85, 0.45, 2.65, 0.45, 2.65, 0.45, 2.65};
        for (int i = 0; i < sc.cars.size() && i < back.length; i++) {
            Entity e = sc.cars.get(i);
            if (e == null) continue;
            double off = back[i] - (i == 1 ? -3.8 : 0);   // nose block sits at the front of the loco
            Vec3 p = head.subtract(sc.dir.scale(off));
            e.moveTo(p.x, head.y + up[i] - 0.45, p.z, yaw, 0);
        }
    }

    /** Display entity made from NBT (works the same on a dedicated server): a block scaled to a box centred on its position. */
    private static Entity display(ServerLevel lv, Vec3 at, String block, float sx, float sy, float sz, float yaw) {
        CompoundTag t = new CompoundTag();
        t.putString("id", "minecraft:block_display");
        CompoundTag bs = new CompoundTag(); bs.putString("Name", block); t.put("block_state", bs);
        CompoundTag tr = new CompoundTag();
        ListTag scale = new ListTag(); scale.add(FloatTag.valueOf(sx)); scale.add(FloatTag.valueOf(sy)); scale.add(FloatTag.valueOf(sz));
        ListTag tl = new ListTag(); tl.add(FloatTag.valueOf(-sx / 2)); tl.add(FloatTag.valueOf(0)); tl.add(FloatTag.valueOf(-sz / 2));
        ListTag q1 = new ListTag(), q2 = new ListTag();
        for (float f : new float[]{0, 0, 0, 1}) { q1.add(FloatTag.valueOf(f)); q2.add(FloatTag.valueOf(f)); }
        tr.put("scale", scale); tr.put("translation", tl); tr.put("left_rotation", q1); tr.put("right_rotation", q2);
        t.put("transformation", tr);
        t.putInt("teleport_duration", 3);
        ListTag pos = new ListTag(); pos.add(DoubleTag.valueOf(at.x)); pos.add(DoubleTag.valueOf(at.y)); pos.add(DoubleTag.valueOf(at.z)); t.put("Pos", pos);
        ListTag rot = new ListTag(); rot.add(FloatTag.valueOf(yaw)); rot.add(FloatTag.valueOf(0)); t.put("Rotation", rot);
        spawning = true;
        try {
            Entity e = EntityType.loadEntityRecursive(t, lv, x -> x);
            if (e == null) return null;
            e.addTag("indc_ship"); e.setNoGravity(true);
            lv.addFreshEntity(e);
            return e;
        } catch (Throwable ex) { net.indcomplex.IndComplex.LOG.warn("[ship] display failed: {}", ex.toString()); return null; }
        finally { spawning = false; }
    }

    private static void killScene(Scene sc) {
        if (sc.e != null) sc.e.discard();
        if (sc.crate != null) sc.crate.discard();
        for (Entity c : sc.cars) if (c != null) c.discard();
    }

    private static double ground(ServerLevel lv, double x, double z, double dflt) {
        if (!net.indcomplex.core.ChunkGate.has(lv, BlockPos.containing(x, 64, z))) return dflt;
        return lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
    }

    private static void place(Scene sc, Vec3 pos, double lift) {
        float yaw = (float) (Mth.atan2(-sc.dir.x, sc.dir.z) * Mth.RAD_TO_DEG);
        sc.e.setNoGravity(true);
        sc.e.setDeltaMovement(Vec3.ZERO);
        sc.e.moveTo(pos.x, pos.y + lift, pos.z, yaw, 0);
    }

    static void tick(MinecraftServer sv) {
        if (LIST.isEmpty()) return;
        for (var it = LIST.iterator(); it.hasNext(); ) {
            Scene sc = it.next();
            boolean gone = sc.train ? sc.cars.isEmpty() || sc.cars.get(0) == null || sc.cars.get(0).isRemoved() : sc.e == null || sc.e.isRemoved() || sc.e.level() != sc.lv;
            if (gone) { killScene(sc); it.remove(); continue; }
            sc.t++;
            int t = sc.t;
            Vec3 pos;
            double lift = 0;
            double span = sc.train ? 95 : 70;
            if (t <= Scene.IN) {
                double u = t / (double) Scene.IN, k = 1 - (1 - u) * (1 - u);   // slows down as it arrives
                pos = sc.start.lerp(sc.spot, k);
                if (sc.heli) lift = 1.0 + 38 * (1 - k);
            } else if (t <= Scene.IN + Scene.STAY) {
                pos = sc.spot; if (sc.heli) lift = 1.0;
            } else if (t <= Scene.IN + Scene.STAY + Scene.OUT) {
                double u = (t - Scene.IN - Scene.STAY) / (double) Scene.OUT, k = u * u;
                pos = sc.spot.add(sc.dir.scale(span * k));
                if (sc.heli) lift = 1.0 + 40 * k;
            } else { killScene(sc); it.remove(); continue; }
            if (sc.train) placeTrain(sc, pos);
            else {
                double gy = sc.heli ? sc.spot.y : ground(sc.lv, pos.x, pos.z, sc.groundY);
                place(sc, new Vec3(pos.x, gy, pos.z), lift);
            }
            // loading: a crate is carried between the ground beside the vehicle and its load bed while it stands
            int ls = Scene.IN + 25, le = Scene.IN + Scene.STAY - 25;
            if (sc.crate != null) {
                if (t >= ls && t <= le) {
                    double u = (t - ls) / (double) (le - ls);
                    double k = sc.pickup ? u : 1 - u;
                    Vec3 side = new Vec3(-sc.dir.z, 0, sc.dir.x).scale(sc.train ? 3.6 : 3.2);
                    Vec3 from = sc.spot.add(side).add(0, 0.05, 0);
                    Vec3 bed = sc.spot.add(0, sc.train ? 3.0 : sc.heli ? 2.4 : 1.7, 0);
                    Vec3 cp = from.lerp(bed, k); cp = cp.add(0, Math.sin(k * Math.PI) * 1.0, 0);
                    sc.crate.moveTo(cp.x, cp.y, cp.z, 0, 0);
                    if (t == ls) sc.lv.playSound(null, from.x, from.y, from.z, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 1f, 1f);
                } else if (t == le + 1) sc.lv.playSound(null, sc.spot.x, sc.spot.y, sc.spot.z, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 1f, 1f);
                else if (t < ls || t > le + 1) sc.crate.moveTo(sc.spot.x, sc.spot.y - 40, sc.spot.z, 0, 0);   // parked out of sight (underground) until it is needed
            }
            // when the player left the area the scene just ends
            if (t % 40 == 0 && sc.lv.getNearestPlayer(sc.spot.x, sc.spot.y, sc.spot.z, 160, false) == null) { killScene(sc); it.remove(); }
        }
    }
}
