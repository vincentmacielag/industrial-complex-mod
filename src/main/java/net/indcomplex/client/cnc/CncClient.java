/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import net.indcomplex.IndComplex;
import net.indcomplex.cnc.Cnc;
import net.indcomplex.gcode.MachineKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/** Client registrations for the CNC module (renderers, screens, item renderer, hooks). */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CncClient {
    private CncClient() {}
    private static PartItemRenderer partRenderer;

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Cnc.DESKTOP_BE.get(), DesktopCncRenderer::new);
        e.registerBlockEntityRenderer(Cnc.STAND_BE.get(), StandRenderer::new);
    }

    @SubscribeEvent
    public static void screens(RegisterMenuScreensEvent e) { e.register(Cnc.MENU.get(), CncScreen::new); }

    @SubscribeEvent
    public static void items(RegisterClientExtensionsEvent e) {
        e.registerItem(new IClientItemExtensions() {
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (partRenderer == null) partRenderer = new PartItemRenderer();
                return partRenderer;
            }
        }, Cnc.MACHINED_PART.get());
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            Cnc.OPEN_EDITOR = p -> Minecraft.getInstance().setScreen(new EditorScreen(
                    "MILL".equalsIgnoreCase(p.kind()) ? MachineKind.MILL : MachineKind.LATHE, p.name(), p.text(),
                    p.mode() == 1 ? EditorScreen.Mode.HAND : p.mode() == 2 ? EditorScreen.Mode.MACHINE : EditorScreen.Mode.FREE, p.pos()));
            Cnc.OPEN_CARD_EDITOR = (hand, stack) -> {
                var pd = stack.get(Cnc.PROGRAM.get());
                MachineKind k = pd != null && "MILL".equalsIgnoreCase(pd.kind()) ? MachineKind.MILL : MachineKind.LATHE;
                Minecraft.getInstance().setScreen(new EditorScreen(k, pd != null ? pd.name() : "program",
                        pd != null ? pd.text() : "", EditorScreen.Mode.HAND, BlockPos.ZERO));
            };
            Cnc.CLIENT_TICK = CncEffects::tick;
        });
    }
}
