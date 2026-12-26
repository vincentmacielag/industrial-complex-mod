/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.garrison;

import net.indcomplex.IndComplex;
import net.indcomplex.client.arsenal.NpcGunPose;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.core.Reg;
import net.indcomplex.garrison.AmmoRunner;
import net.indcomplex.garrison.Garrison;
import net.indcomplex.garrison.GarrisonNet;
import net.indcomplex.security.SecurityGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GarrisonClient {
    private GarrisonClient() {}

    @SubscribeEvent public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> TabletApps.add(33, "security", "Security", 0xFF3F5D2A, () -> new net.minecraft.world.item.ItemStack(Items.SHIELD), () -> {
            CompoundTag t = new CompoundTag(); t.putString("a", "view"); t.putBoolean("open", true);
            PacketDistributor.sendToServer(new GarrisonNet.Act(t));
        }, () -> 0));
    }

    // sitesec: below
    /** The one button on a site's own page: the Security screen, on that site. */
    public static void openFor(CompoundTag where) {
        where.putString("a", "view");
        where.putBoolean("open", true);
        PacketDistributor.sendToServer(new GarrisonNet.Act(where));
    }

    public static void onState(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof GarrisonScreen s && s.isDump() == t.getString("view").equals("dump")) s.update(t);
        else if (t.getBoolean("open")) mc.setScreen(new GarrisonScreen(t));
    }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Garrison.GUARD.get(), GuardR::new);
        e.registerEntityRenderer(Garrison.RUNNER.get(), RunnerR::new);
        e.registerEntityRenderer(net.indcomplex.milbase.Crew.MEMBER.get(), net.indcomplex.client.milbase.CrewRenderer::new);
    }

    /** The Ironclad guard look plus the armor the player paid for. */
    static final class GuardR extends net.indcomplex.client.security.GuardRenderer {
        GuardR(EntityRendererProvider.Context c) {
            super(c);
            addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(c.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                    new HumanoidArmorModel<>(c.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), c.getModelManager()));
        }
    }

    static final class RunnerR extends MobRenderer<AmmoRunner, PlayerModel<AmmoRunner>> {
        private static final ResourceLocation SKIN = Reg.id("textures/entity/security_guard.png");
        RunnerR(EntityRendererProvider.Context c) {
            super(c, new PlayerModel<>(c.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
            addLayer(new ItemInHandLayer<>(this, c.getItemInHandRenderer()));
            addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(c.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                    new HumanoidArmorModel<>(c.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), c.getModelManager()));
        }
        @Override public ResourceLocation getTextureLocation(AmmoRunner r) { return SKIN; }
    }
}
