/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.drones;

import com.mojang.blaze3d.platform.InputConstants;
import net.indcomplex.IndComplex;
import net.indcomplex.drones.DroneEntity;
import net.indcomplex.drones.DroneNet;
import net.indcomplex.drones.DroneType;
import net.indcomplex.drones.Drones;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** Client side of the drones: camera switch, input packets, key, zoom, marking, sounds. */
public final class DroneClient {
    private DroneClient() {}
    public static final KeyMapping EXIT = new KeyMapping("key.indcomplex.drone_exit", InputConstants.KEY_V, "key.categories.indcomplex");
    public static final KeyMapping VIEW = new KeyMapping("key.indcomplex.drone_view", InputConstants.KEY_C, "key.categories.indcomplex");
    /** chase camera behind the drone (to see how it flies) instead of the lens view */
    public static boolean chase;

    /** the drone whose camera we are looking through, or null */
    public static DroneEntity drone;
    private static int pendingId = -1, pendingTicks;
    public static float zoom = 1f;
    private static boolean actionNext;
    private static final Map<Integer, Integer> MARKS = new HashMap<>();   // entity id -> expiry (client tick)
    private static final Set<Integer> SOUNDED = new HashSet<>();
    public static int lastReason, reasonTicks;
    public static int tick;

    public static boolean active() { return drone != null && !drone.isRemoved(); }

    public static void onView(DroneNet.View v) {
        Minecraft mc = Minecraft.getInstance();
        if (v.entityId() < 0) { leave(v.reason()); return; }
        pendingId = v.entityId(); pendingTicks = 40;
        tryEnter(mc);
    }

    private static void tryEnter(Minecraft mc) {
        if (mc.level == null || mc.player == null || pendingId < 0) return;
        Entity e = mc.level.getEntity(pendingId);
        if (!(e instanceof DroneEntity d)) return;
        pendingId = -1;
        drone = d; zoom = 1f; lastReason = 0; chase = false;
        Drones.log("CAMERA ON " + d.droneType() + " (client)");
        mc.setCameraEntity(d);
        mc.player.setYRot(d.getYRot()); mc.player.yRotO = d.getYRot();
        float p = d.droneType().fixedWing ? d.getXRot() : 0f;
        mc.player.setXRot(p); mc.player.xRotO = p;
        prevCam = mc.options.getCameraType();
        mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
    }

    private static net.minecraft.client.CameraType prevCam = net.minecraft.client.CameraType.FIRST_PERSON;

    public static void leave(int reason) {
        Minecraft mc = Minecraft.getInstance();
        boolean was = drone != null;
        if (was) Drones.log("CAMERA OFF reason=" + reason + " (client)");
        drone = null; pendingId = -1;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (was) mc.options.setCameraType(prevCam);
        if (was && reason > 0) {
            lastReason = reason; reasonTicks = 70;
            String m = switch (reason) {
                case 1 -> "Signal lost: out of range"; case 2 -> "You were hurt: back in your body"; case 3 -> "Drone landed"; case 4 -> "Drone lost"; default -> "";
            };
            if (!m.isEmpty() && mc.player != null) mc.player.displayClientMessage(Component.literal(m), true);
        }
    }

    // ------------------------------------------------------------------ marking (quad)
    private static void mark(Minecraft mc) {
        if (!active() || drone.droneType() != DroneType.QUAD || mc.level == null || mc.player == null) return;
        Vec3 from = drone.getEyePosition(1f);
        Vec3 look = mc.player.getViewVector(1f);
        Vec3 to = from.add(look.scale(160));
        HitResult blk = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, drone));
        double maxD = blk.getType() == HitResult.Type.MISS ? 160 * 160 : blk.getLocation().distanceToSqr(from);
        Entity best = null; double bd = maxD;
        for (Entity e : mc.level.getEntities(drone, new AABB(from, to).inflate(2), x -> x != drone && !(x instanceof DroneEntity) && !x.isSpectator() && x != mc.player && x.isPickable())) {
            double tol = 0.25 + from.distanceTo(e.position()) * 0.01;
            var hit = e.getBoundingBox().inflate(tol).clip(from, to);
            if (hit.isPresent()) { double d = from.distanceToSqr(hit.get()); if (d < bd) { bd = d; best = e; } }
        }
        if (best != null) {
            MARKS.put(best.getId(), tick + 200);
            best.setGlowingTag(true);
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), 1.6f, 0.9f));
            mc.player.displayClientMessage(Component.literal("Marked: " + best.getDisplayName().getString() + " (10 s)"), true);
        } else mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), 1.2f, 0.5f));
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerEntityRenderer(Drones.DRONE.get(), DroneRenderer::new); }
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e) { e.register(EXIT); e.register(VIEW); }
        @SubscribeEvent public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(net.indcomplex.core.Reg.id("drone_hud"), DroneHud::render); }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            tick++;
            if (mc.level == null || mc.player == null) { drone = null; MARKS.clear(); SOUNDED.clear(); return; }
            if (reasonTicks > 0) reasonTicks--;
            // start rotor sounds for every drone that has synced its type
            for (Entity en : mc.level.entitiesForRendering()) {
                if (en instanceof DroneEntity d && d.tickCount >= 3 && SOUNDED.add(d.getId())) mc.getSoundManager().play(new DroneSound(d));
            }
            if (SOUNDED.size() > 64) SOUNDED.removeIf(id -> mc.level.getEntity(id) == null);
            // marks
            for (Iterator<Map.Entry<Integer, Integer>> it = MARKS.entrySet().iterator(); it.hasNext(); ) {
                var en = it.next();
                Entity m = mc.level.getEntity(en.getKey());
                if (m == null) { it.remove(); continue; }
                if (tick >= en.getValue()) { m.setGlowingTag(false); it.remove(); } else m.setGlowingTag(true);
            }
            if (pendingId >= 0) { if (--pendingTicks <= 0) pendingId = -1; else tryEnter(mc); }
            if (drone == null) return;
            if (drone.isRemoved()) { leave(4); return; }
            if (tick % 20 == 0) Drones.log("CAM " + drone.droneType() + " pos=" + Math.round(drone.getX()) + "," + Math.round(drone.getY()) + "," + Math.round(drone.getZ())
                    + " spd=" + Math.round(drone.speedMs) + "m/s bat=" + Math.round(drone.battery() * 100) + "% dist=" + Math.round(drone.distanceTo(mc.player)) + " bank=" + Math.round(drone.bank()) + " pit=" + Math.round(drone.getXRot()));
            if (mc.getCameraEntity() != drone) mc.setCameraEntity(drone);
            // the body stands still
            mc.player.xxa = 0; mc.player.zza = 0; mc.player.setJumping(false);
            while (EXIT.consumeClick()) { PacketDistributor.sendToServer(new DroneNet.Exit()); leave(5); return; }
            while (VIEW.consumeClick()) {
                chase = !chase;
                mc.options.setCameraType(chase ? net.minecraft.client.CameraType.THIRD_PERSON_BACK : net.minecraft.client.CameraType.FIRST_PERSON);
            }
            boolean free = mc.screen == null;
            float fwd = 0, str = 0, up = 0;
            if (free) {
                fwd = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
                str = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
                up = (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0);
            }
            int flags = actionNext ? 1 : 0; actionNext = false;
            PacketDistributor.sendToServer(new DroneNet.Input(fwd, str, up, mc.player.getYRot(), mc.player.getXRot(), flags));
        }

        /** left-click is the drone's action; nothing else (breaking blocks, using items) works while flying */
        @SubscribeEvent public static void interact(InputEvent.InteractionKeyMappingTriggered e) {
            if (!active()) return;
            e.setCanceled(true); e.setSwingHand(false);
            if (e.isAttack()) { actionNext = true; mark(Minecraft.getInstance()); }
        }

        @SubscribeEvent public static void scroll(InputEvent.MouseScrollingEvent e) {
            if (!active() || Minecraft.getInstance().screen != null) return;
            e.setCanceled(true);
            if (drone.droneType() == DroneType.QUAD) zoom = Mth.clamp(zoom * (float) Math.pow(1.25, e.getScrollDeltaY()), 1f, 8f);
        }

        @SubscribeEvent public static void angles(ViewportEvent.ComputeCameraAngles e) {
            if (!active() || e.getCamera().getEntity() != drone) return;
            Minecraft mc = Minecraft.getInstance();
            float pt = (float) e.getPartialTick();
            if (drone.droneType().fixedWing) {
                e.setYaw(drone.getViewYRot(pt)); e.setPitch(drone.getViewXRot(pt));
                e.setRoll(-Mth.lerp(pt, drone.bankO, drone.bankCur) * 0.9f);
            } else {
                e.setYaw(mc.player.getViewYRot(pt)); e.setPitch(mc.player.getViewXRot(pt));
                e.setRoll(0);
            }
        }

        @SubscribeEvent public static void fov(ViewportEvent.ComputeFov e) {
            if (!active() || e.getCamera().getEntity() != drone) return;
            double base = e.getFOV();
            switch (drone.droneType()) {
                case QUAD -> e.setFOV(Math.max(8, base / zoom));
                case FPV -> e.setFOV(Math.max(base, 105));
                case UAV -> e.setFOV(base);
            }
        }

        /** F5 while flying: a chase view just behind the drone (used for the third-person flight shots) */
        @SubscribeEvent public static void chase(net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent e) {
            if (!active() || e.getCamera().getEntity() != drone) return;
            e.setDistance(switch (drone.droneType()) { case QUAD -> 1.7f; case FPV -> 1.0f; case UAV -> 4.5f; });
        }

        /** no first-person hand while looking through the drone's lens */
        @SubscribeEvent public static void noHand(RenderHandEvent e) { if (active()) e.setCanceled(true); }

        @SubscribeEvent public static void noCrosshair(RenderGuiLayerEvent.Pre e) {
            if (active() && e.getName().equals(VanillaGuiLayers.CROSSHAIR)) e.setCanceled(true);
        }
    }
}
