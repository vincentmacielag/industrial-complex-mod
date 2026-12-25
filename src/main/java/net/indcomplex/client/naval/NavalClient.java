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
            e.registerEntityRenderer(Naval.SHELL.get(), ShellRenderer::new);
        }
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e) { e.register(HORN); }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        private static int fireTimer;

        /** Pull the third-person camera back so the whole (real-size) ship is in view. */
        @SubscribeEvent public static void camDist(net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.getVehicle() instanceof ShipBase sb) {
                double len = sb.getBoundingBoxForCulling().getXsize() * 0.5;
                e.setDistance((float) Math.max(e.getDistance(), Math.min(60.0, 4.0 + len * 0.35)));
            }
        }

        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || !(mc.player.getVehicle() instanceof ShipBase ship)) { fireTimer = 0; return; }
            while (HORN.consumeClick()) PacketDistributor.sendToServer(new NavalNet.ShipAction(NavalNet.HORN));
            if (((ship instanceof PatrolBoat pb && pb.isGunner(mc.player)) || (ship instanceof net.indcomplex.naval.WarShip ws && ws.isGunner(mc.player))) && mc.screen == null && mc.options.keyUse.isDown()) {
                if (fireTimer-- <= 0) { fireTimer = 2; PacketDistributor.sendToServer(new NavalNet.ShipAction(NavalNet.FIRE)); }
            } else fireTimer = 0;
        }

        /** The gunner's right click is the trigger, not "use item". */
        @SubscribeEvent public static void interact(InputEvent.InteractionKeyMappingTriggered e) {
            Minecraft mc = Minecraft.getInstance();
            if (e.isUseItem() && mc.player != null && ((mc.player.getVehicle() instanceof PatrolBoat pb && pb.isGunner(mc.player)) || (mc.player.getVehicle() instanceof net.indcomplex.naval.WarShip ws && ws.isGunner(mc.player)))) {
                e.setCanceled(true); e.setSwingHand(false);
            }
        }
    }
}
