/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.business;

import net.indcomplex.IndComplex;
import net.indcomplex.business.BizNet;
import net.indcomplex.business.Business;
import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BizClient {
    private BizClient() {}
    /** Papers waiting for this player's signature (the Tablet badge). */
    public static int pending;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> TabletApps.add(25, "business", "Company bank", 0xFF2563EB,
                () -> new ItemStack(Business.COUNTER_ITEM.get()), BizClient::openApp, () -> pending));
        e.enqueueWork(() -> TabletApps.add(26, "companies", "Companies", 0xFF0F766E,
                () -> new ItemStack(Business.CERTIFICATE.get()), CompaniesScreen::openApp, () -> 0));
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Business.COUNTER_BE.get(), ShopRenderer::new);
        e.registerBlockEntityRenderer(Business.CERT_BE.get(), CertificateRenderer::new);
    }

    public static void openApp() {
        Minecraft.getInstance().setScreen(new BizScreen(new CompoundTag()));
        send("refresh", new CompoundTag());
    }

    public static void companies(CompoundTag t) { CompaniesScreen.state(t); }

    public static void send(String action, CompoundTag args) { PacketDistributor.sendToServer(new BizNet.Act(action, args)); }

    public static void state(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        String kind = t.getString("kind");
        if (kind.equals("badge")) { pending = t.getInt("n"); return; }
        if (kind.equals("biz")) {
            if (mc.screen instanceof BizScreen s) s.update(t); else mc.setScreen(new BizScreen(t));
        } else if (kind.equals("shop")) {
            if (mc.screen instanceof ShopScreen s) s.update(t); else mc.setScreen(new ShopScreen(t));
        }
    }
}
