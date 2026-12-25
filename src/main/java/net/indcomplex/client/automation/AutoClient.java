/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.automation;

import net.indcomplex.IndComplex;
import net.indcomplex.automation.Automation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AutoClient {
    private AutoClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Automation.CONVEYOR_BE.get(), ConveyorRenderer::new);
        e.registerBlockEntityRenderer(Automation.PART_BIN_BE.get(), BinRenderer::new);
        e.registerBlockEntityRenderer(Automation.ARM_BE.get(), ArmRenderer::new);
        e.registerBlockEntityRenderer(Automation.DOCK_BE.get(), DockPadRenderers.Dock::new);
        e.registerBlockEntityRenderer(Automation.DRONE_PAD_BE.get(), DockPadRenderers.Pad::new);
        e.registerEntityRenderer(Automation.AGV.get(), RobotRenderers.Agv::new);
        e.registerEntityRenderer(Automation.SHOP_ROBOT.get(), RobotRenderers.Shop::new);
        e.registerEntityRenderer(Automation.DRONE.get(), RobotRenderers.Drone::new);
    }
}
