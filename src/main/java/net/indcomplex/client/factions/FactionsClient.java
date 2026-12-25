/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.factions;

import net.indcomplex.IndComplex;
import net.indcomplex.factions.Factions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FactionsClient {
    private FactionsClient() {}
    public static final ModelLayerLocation GEAR = new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, "soldier_gear"), "main");

    @SubscribeEvent static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerEntityRenderer(Factions.SOLDIER.get(), SoldierRenderer::new); }
    @SubscribeEvent static void layers(EntityRenderersEvent.RegisterLayerDefinitions e) { e.registerLayerDefinition(GEAR, GearLayer::definition); }

    public static void state(CompoundTag tag) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DiplomacyScreen s) { s.apply(tag); return; }
        if (tag.getBoolean("open")) { DiplomacyScreen s = new DiplomacyScreen(); mc.setScreen(s); s.apply(tag); }
    }
}
