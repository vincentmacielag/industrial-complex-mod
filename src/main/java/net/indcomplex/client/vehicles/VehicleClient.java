/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.vehicles;

import com.mojang.blaze3d.platform.InputConstants;
import net.indcomplex.IndComplex;
import net.indcomplex.vehicles.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of the vehicles: renderers, keys, the input packet. */
public final class VehicleClient {
    private VehicleClient() {}
    public static final String CAT = "key.categories.indcomplex";
    public static final KeyMapping HORN = new KeyMapping("key.indcomplex.vehicle_horn", InputConstants.KEY_H, CAT);
    public static final KeyMapping UP = new KeyMapping("key.indcomplex.vehicle_up", InputConstants.KEY_R, CAT);
    public static final KeyMapping DOWN = new KeyMapping("key.indcomplex.vehicle_down", InputConstants.KEY_F, CAT);
    public static final KeyMapping ACTION = new KeyMapping("key.indcomplex.vehicle_action", InputConstants.KEY_G, CAT);
    public static final KeyMapping MISSILE = new KeyMapping("key.indcomplex.vehicle_missile", InputConstants.KEY_V, CAT);
    public static final KeyMapping OPTICS_ZOOM = new KeyMapping("key.indcomplex.vehicle_zoom", InputConstants.KEY_Z, CAT);

    private static int lastFlags = -1, sendTimer;
    private static float lastThrottle = -1;

    static void installHooks() {
        VehicleHooks.startEngine = v -> Minecraft.getInstance().getSoundManager().play(new VehicleEngineSound(v));
        VehicleHooks.nearCameraTest = v -> {
            Minecraft mc = Minecraft.getInstance();
            return mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(v.position()) < 64 * 64;
        };
        VehicleHooks.localInput = VehicleClient::readKeys;
    }

    private static boolean isPilotSeat(VehicleBase v, net.minecraft.world.entity.Entity p) { return v.getPassengers().indexOf(p) == 0; }

    // 043 jets: a short tap between two ticks counts too
    private static int fireTap, missileTap;
    /** The real button: a gun in the hand switches the attack key itself off. */
    private static boolean held(KeyMapping k) {
        long win = Minecraft.getInstance().getWindow().getWindow();
        InputConstants.Key c = k.getKey();
        return k.isDown() || (c.getType() == InputConstants.Type.MOUSE ? org.lwjgl.glfw.GLFW.glfwGetMouseButton(win, c.getValue()) == org.lwjgl.glfw.GLFW.GLFW_PRESS
                : c.getValue() > 0 && InputConstants.isKeyDown(win, c.getValue()));
    }

    /** held keys as input bits */
    private static int flagsFor(VehicleBase v, Minecraft mc) {
        if (mc.screen != null) return 0;
        int f = 0;
        boolean pilot = isPilotSeat(v, mc.player);
        if (HORN.isDown() && pilot) f |= VehicleBase.IN_HORN;
        if (UP.isDown()) f |= VehicleBase.IN_UP;
        if (DOWN.isDown()) f |= VehicleBase.IN_DOWN;
        if (ACTION.isDown()) f |= VehicleBase.IN_ACTION;
        if (MISSILE.isDown() || missileTap > 0) f |= VehicleBase.IN_MISSILE;
        if (mc.options.keySprint.isDown()) f |= VehicleBase.IN_BOOST;
        if (mc.options.keyJump.isDown()) { f |= VehicleBase.IN_BRAKE; if (v instanceof Helicopter) f |= VehicleBase.IN_UP; }
        boolean gunner = v.gunnerSeat(v.getPassengers().indexOf(mc.player));
        if (gunner && (mc.options.keyUse.isDown() || held(mc.options.keyAttack) || fireTap > 0)) f |= VehicleBase.IN_FIRE;   // 043: either mouse button fires gun/autocannon/laser
        return f;
    }

    /** called from the vehicle's own tick (controlling instance): feed keys and the persistent throttle */
    private static void readKeys(VehicleBase v) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || v.getControllingPassenger() != mc.player) return;
        v.inFlags = flagsFor(v, mc);
        if (v instanceof Fighter) {
            float t = v.inThrottle;
            if (mc.screen == null) {
                if (mc.options.keyUp.isDown()) t += 0.02f;
                if (mc.options.keyDown.isDown()) t -= 0.03f;
            }
            v.inThrottle = Mth.clamp(t, 0, 1);
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(Vehicles.PICKUP.get(), VehicleRenderer::pickup);
            e.registerEntityRenderer(Vehicles.FORKLIFT.get(), VehicleRenderer::forklift);
            e.registerEntityRenderer(Vehicles.CASH_TRUCK.get(), VehicleRenderer::cash);
            e.registerEntityRenderer(Vehicles.APC.get(), VehicleRenderer::apc);
            e.registerEntityRenderer(Vehicles.JET.get(), VehicleRenderer::jet);
            e.registerEntityRenderer(Vehicles.HELI.get(), VehicleRenderer::heli);
            e.registerEntityRenderer(Vehicles.ATTACK_HELI.get(), VehicleRenderer::heli);
            e.registerEntityRenderer(Vehicles.TRANSPORT_HELI.get(), VehicleRenderer::heli);
            e.registerEntityRenderer(Vehicles.HEAVY_HELI.get(), VehicleRenderer::heli);
            e.registerEntityRenderer(Vehicles.STEALTH.get(), VehicleRenderer::stealth);
            e.registerEntityRenderer(Vehicles.JET_MISSILE.get(), MissileRenderer::new);
            installHooks();
        }
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e) { e.register(HORN); e.register(UP); e.register(DOWN); e.register(ACTION); e.register(MISSILE); e.register(OPTICS_ZOOM); }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        /** third person: pull the camera back in proportion to the vehicle length */
        @SubscribeEvent public static void camDist(net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.getVehicle() instanceof VehicleBase v) e.setDistance(Math.max(e.getDistance(), v.cameraDistance()));
        }
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (fireTap > 0) fireTap--;
            if (missileTap > 0) missileTap--;
            while (MISSILE.consumeClick()) missileTap = 3;
            if (mc.player != null && mc.player.getVehicle() instanceof Apc apc && apc.hasMissiles()) {
                while (UP.consumeClick()) missileTap = 3;   // R also fires ground vehicle ATGMs/SAMs
            }
            if (mc.player == null || !(mc.player.getVehicle() instanceof VehicleBase v)) { lastFlags = -1; return; }
            int f = flagsFor(v, mc);
            float thr = v.inThrottle;
            if (isPilotSeat(v, mc.player) && v.getControllingPassenger() == mc.player) f = v.inFlags | (f & (VehicleBase.IN_HORN | VehicleBase.IN_MISSILE | VehicleBase.IN_FIRE));
            if (f != lastFlags || Math.abs(thr - lastThrottle) > 0.004f || ++sendTimer >= 10) {
                sendTimer = 0; lastFlags = f; lastThrottle = thr;
                PacketDistributor.sendToServer(new VehicleNet.Input(f, thr));
            }
        }

        /** right click is the trigger for jet pilots and APC gunners, not "use item" */
        @SubscribeEvent public static void interact(InputEvent.InteractionKeyMappingTriggered e) {
            Minecraft mc = Minecraft.getInstance();
            if (!(e.isUseItem() || e.isAttack()) || mc.player == null || !(mc.player.getVehicle() instanceof VehicleBase v)) return;
            if (e.isAttack() && !(v instanceof Fighter || v instanceof Apc)) return;
            int seat = v.getPassengers().indexOf(mc.player);
            if (v.gunnerSeat(seat)) { fireTap = 3; e.setCanceled(true); e.setSwingHand(false); }
        }
    }
}
