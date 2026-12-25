/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.vehicles;

import net.indcomplex.IndComplex;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class RideCamera {
    private RideCamera() {}
    private static boolean riding;
    private static CameraType saved;

    public static boolean isRideable(Entity e) { return e instanceof VehicleBase || e instanceof ShipBase; }

    /** local player rides this vehicle and looks through first person: hide the body, draw only a cockpit frame */
    public static boolean firstPersonRider(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getVehicle() == e && e instanceof VehicleBase && mc.options.getCameraType().isFirstPerson();
    }

    /** chase distance in blocks for the whole vehicle to be in view */
    public static float distanceFor(Entity e) {
        if (e instanceof VehicleBase v) return v.chaseDistance();
        if (e instanceof ShipBase sb) {
            double len = sb.getBoundingBoxForCulling().getXsize() * 0.5;
            return (float) Math.min(60.0, 5.0 + len * 0.9);
        }
        return 4f;
    }

    // ---- chase camera pivot: over the vehicle instead of the driver's head, and tilted down when the ground would push the camera into the hull
    private static float lift;
    private static java.lang.reflect.Method setPos;

    private static Vec3 pivot(VehicleBase v, Entity rider, float pt) {
        Vec3 eye = rider.getEyePosition(pt), at = v.getPosition(pt);
        Vec3 top = new Vec3(at.x, Math.max(eye.y, at.y + v.getBbHeight() + 0.6) + Math.min(6, distanceFor(v) * 0.2), at.z);
        Vec3 at2 = clear(v, eye, top) > 0.98 ? top : eye;
        for (int i = 0; i < 8 && buried(v, at2); i++) at2 = at2.add(0, 1, 0);
        return at2;
    }
    private static boolean buried(Entity v, Vec3 p) {
        net.minecraft.core.BlockPos b = net.minecraft.core.BlockPos.containing(p);
        var shape = v.level().getBlockState(b).getVisualShape(v.level(), b, net.minecraft.world.phys.shapes.CollisionContext.of(v));
        return !shape.isEmpty() && shape.bounds().move(b).inflate(0.1).contains(p);
    }
    /** free part (0..1) of the straight line a -> b */
    private static double clear(Entity v, Vec3 a, Vec3 b) {
        HitResult h = v.level().clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, v));
        double len = a.distanceTo(b);
        return h.getType() == HitResult.Type.MISS || len < 0.01 ? 1 : h.getLocation().distanceTo(a) / len;
    }
    private static VehicleBase chased() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.getCameraEntity() == mc.player && !mc.options.getCameraType().isFirstPerson() && mc.player.getVehicle() instanceof VehicleBase v ? v : null;
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            boolean now = mc.player != null && isRideable(mc.player.getVehicle());
            if (now && !riding) {
                saved = mc.options.getCameraType();
                if (saved.isFirstPerson()) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            } else if (!now && riding && saved != null) {
                mc.options.setCameraType(saved);
                saved = null;
            }
            riding = now;
        }
        @SubscribeEvent public static void angles(ViewportEvent.ComputeCameraAngles e) {
            VehicleBase v = chased();
            if (v == null) { lift = 0; return; }
            Minecraft mc = Minecraft.getInstance();
            boolean front = mc.options.getCameraType().isMirrored();
            float pt = (float) e.getPartialTick(), pitch = front ? -e.getPitch() : e.getPitch(), yaw = front ? e.getYaw() + 180 : e.getYaw();
            Vec3 from = pivot(v, mc.player, pt);
            double d = distanceFor(v);
            float need = 0, best = 0; double most = -1;
            for (float a = 0; a <= 60 && pitch + a <= 85; a += 3) {
                double c = clear(v, from, from.subtract(Vec3.directionFromRotation(pitch + a, yaw).scale(d)));
                if (c > most + 0.02) { most = c; best = a; }
                if (c > 0.8) break;
            }
            need = best;
            lift = Mth.lerp(0.12f, lift, need);
            if (lift > 0.05f) e.setPitch(front ? -(pitch + lift) : pitch + lift);
        }
        @SubscribeEvent public static void dist(CalculateDetachedCameraDistanceEvent e) {
            Minecraft mc = Minecraft.getInstance();
            VehicleBase v = chased();
            if (v != null) try {
                if (setPos == null) { setPos = net.minecraft.client.Camera.class.getDeclaredMethod("setPosition", Vec3.class); setPos.setAccessible(true); }
                setPos.invoke(e.getCamera(), pivot(v, mc.player, e.getCamera().getPartialTickTime()));
            } catch (ReflectiveOperationException | RuntimeException ex) { net.indcomplex.IndComplex.LOG.debug("chase camera pivot not available", ex); }
            if (mc.player != null && isRideable(mc.player.getVehicle())) e.setDistance(Math.max(e.getDistance(), distanceFor(mc.player.getVehicle())));
        }
    }
}
