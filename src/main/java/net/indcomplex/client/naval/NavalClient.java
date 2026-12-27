/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import com.mojang.blaze3d.platform.InputConstants;
import net.indcomplex.IndComplex;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.NavalNet;
import net.indcomplex.naval.PatrolBoat;
import net.indcomplex.naval.ShipBase;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class NavalClient {
    private NavalClient() {}
    public static final KeyMapping HORN = new KeyMapping("key.indcomplex.ship_horn", InputConstants.KEY_H, "key.categories.indcomplex");
    public static final KeyMapping DROP_SONOBUOY = new KeyMapping("key.indcomplex.drop_sonobuoy", InputConstants.KEY_B, "key.categories.indcomplex");

    /** Called from ShipBase on the client when a driver is aboard. */
    public static void startEngine(ShipBase ship) {
        Minecraft.getInstance().getSoundManager().play(new ShipEngineSound(ship));
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(Naval.PATROL_BOAT.get(), ShipRenderer::patrol);
            e.registerEntityRenderer(Naval.CARGO_FREIGHTER.get(), ShipRenderer::freighter);
            e.registerEntityRenderer(Naval.NPC_SHIP.get(), ShipRenderer::container);
            e.registerEntityRenderer(Naval.CRANE_RIG.get(), CraneRigRenderer::new);
            e.registerEntityRenderer(Naval.WARSHIP.get(), ShipRenderer::warship);
            e.registerEntityRenderer(Naval.GUNBOAT.get(), ShipRenderer::warship);
            e.registerEntityRenderer(Naval.FLEET_SHIP.get(), FleetModel::renderer);   // 043
            e.registerEntityRenderer(Naval.SHELL.get(), ShellRenderer::new);
            e.registerEntityRenderer(Naval.FLEET_MISSILE.get(), FleetMissileRenderer::new);   // 043
            e.registerEntityRenderer(Naval.TARGET_DRONE.get(), FleetMissileRenderer::new);
            e.registerEntityRenderer(Naval.NAVAL_HELI.get(), NavalHeliRenderer::new);   // 043 fleet ops
            e.registerEntityRenderer(Naval.RHIB.get(), SmallBoatModels::rhibRenderer);
            e.registerEntityRenderer(Naval.LIFE_RAFT.get(), SmallBoatModels::raftRenderer);
            e.registerEntityRenderer(Naval.SONOBUOY.get(), SonobuoyRenderer::new);
        }
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e) { e.register(HORN); e.register(DROP_SONOBUOY); }
        @SubscribeEvent public static void layers(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent e) {
            e.registerAboveAll(net.indcomplex.core.Reg.id("ship_inside_prompt"), net.indcomplex.client.naval.inside.InsideDraw::hudPrompt);
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        private static int fireTimer;

        @SubscribeEvent public static void blockOverlay(net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent e) {
            if (e.getOverlayType() == net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent.OverlayType.WATER
                    && net.indcomplex.client.naval.inside.InsideSight.cameraInside()) {
                e.setCanceled(true);
            }
        }

        /** Pull the third-person camera back so the whole (real-size) ship is in view. */
        @SubscribeEvent public static void camDist(net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.getVehicle() instanceof ShipBase sb) {
                double len = sb.getBoundingBoxForCulling().getXsize() * 0.5;
                e.setDistance((float) Math.max(e.getDistance(), Math.min(len > 100 ? 75.0 : 60.0, 4.0 + len * (len > 100 ? 0.65 : 0.35))));
            }
        }

        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) { fireTimer = 0; return; }
            if (mc.player.getVehicle() instanceof net.indcomplex.naval.NavalHeli) {
                float up = 0f;
                if (mc.screen == null) {
                    if (mc.options.keyJump.isDown()) up += 1f;
                    if (mc.options.keySprint.isDown()) up -= 1f;
                }
                boolean fire = mc.screen == null && (mc.options.keyAttack.isDown() || net.indcomplex.client.vehicles.VehicleClient.MISSILE.isDown());
                PacketDistributor.sendToServer(new NavalNet.HeliInput(up, fire));
                if (mc.screen == null) {
                    while (DROP_SONOBUOY.consumeClick()) {
                        PacketDistributor.sendToServer(new net.indcomplex.naval.ShipOpsNet.Op(net.indcomplex.naval.ShipOpsNet.HELI_SONOBUOY, 0, 0, 0, 0, 0, 0));
                    }
                }
                fireTimer = 0;
                return;
            }
            if (!(mc.player.getVehicle() instanceof ShipBase ship)) { fireTimer = 0; return; }
            while (HORN.consumeClick()) PacketDistributor.sendToServer(new NavalNet.ShipAction(NavalNet.HORN));
            if (((ship instanceof PatrolBoat pb && pb.isGunner(mc.player))
                    || (ship instanceof net.indcomplex.naval.RhibEntity rh && rh.isGunner(mc.player))
                    || (ship instanceof net.indcomplex.naval.WarShip ws && ws.isGunner(mc.player))) && mc.screen == null && mc.options.keyUse.isDown()) {
                if (fireTimer-- <= 0) { fireTimer = 2; PacketDistributor.sendToServer(new NavalNet.ShipAction(NavalNet.FIRE)); }
            } else fireTimer = 0;
        }

        /** The gunner's right click is the trigger, not "use item". */
        @SubscribeEvent public static void interact(InputEvent.InteractionKeyMappingTriggered e) {
            Minecraft mc = Minecraft.getInstance();
            // 043: direct reliable interaction with doors, hatches, stations, and roller bays on big ships (even when world blocks/water/mobs sit behind a ship wall)
            if (e.isUseItem() && mc.player != null && mc.level != null && !mc.player.isPassenger() && !mc.player.isSpectator()
                    && !mc.player.isSecondaryUseActive() && e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) {
                for (var sb : mc.level.getEntitiesOfClass(ShipBase.class, mc.player.getBoundingBox().inflate(120))) {
                    int at;
                    if (sb instanceof net.indcomplex.naval.FleetShip f) at = f.looksAt(mc.player);
                    else if (sb.inside() != null) at = sb.inside().looks(mc.player);
                    else continue;
                    if (at != -1 && at != net.indcomplex.naval.inside.Inside.NOTHING && at != net.indcomplex.naval.inside.Inside.PASS) {
                        PacketDistributor.sendToServer(new net.indcomplex.naval.inside.InsideNet.Click(sb.getId()));
                        e.setCanceled(true);
                        e.setSwingHand(true);
                        return;
                    }
                }
            }
            if (e.isUseItem() && mc.player != null && ((mc.player.getVehicle() instanceof PatrolBoat pb && pb.isGunner(mc.player))
                    || (mc.player.getVehicle() instanceof net.indcomplex.naval.RhibEntity rh && rh.isGunner(mc.player))
                    || (mc.player.getVehicle() instanceof net.indcomplex.naval.WarShip ws && ws.isGunner(mc.player)))) {
                e.setCanceled(true); e.setSwingHand(false);
            }
        }
    }
}
