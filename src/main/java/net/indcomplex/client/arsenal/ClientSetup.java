/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.arsenal;

import net.indcomplex.IndComplex;
import net.indcomplex.arsenal.Arsenal;
import net.indcomplex.core.Reg;
import net.indcomplex.defense.DefItems;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.List;

/** Mod-bus client wiring of the arsenal module. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("gun_hud"), GunHud::render); }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerBlockEntityRenderer(Arsenal.RACK_BE.get(), GunRackRenderer::new); }

    @SubscribeEvent
    public static void ext(RegisterClientExtensionsEvent e) {
        IClientItemExtensions twoHanded = new IClientItemExtensions() {
            @Override public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                return hand == InteractionHand.MAIN_HAND ? (NpcGunPose.oneHanded(stack) ? PlayerGunPose.PISTOL : PlayerGunPose.LONG).getValue() : null;
            }
        };
        List<Item> items = new ArrayList<>();
        DefItems.GUNS.values().forEach(d -> items.add(d.get()));
        items.add(DefItems.RPG_LAUNCHER.get());
        items.add(DefItems.SAM_LAUNCHER.get());
        e.registerItem(twoHanded, items.toArray(new Item[0]));
    }
}
