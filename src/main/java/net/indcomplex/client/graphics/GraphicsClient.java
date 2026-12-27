/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.graphics;

import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.nio.file.Files;
import java.nio.file.Path;

/** The Tablet's "Graphics" app and the one-time note about shader packs. */
@EventBusSubscriber(modid = "indcomplex", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GraphicsClient {
    private GraphicsClient() {}
    private static int calm;
    private static boolean told;

    private static Path seen() { return FMLPaths.CONFIGDIR.get().resolve("indcomplex_graphics_note_seen.txt"); }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> TabletApps.add(90, "graphics", "Graphics", 0xFF0E7490, () -> new ItemStack(Items.PAINTING), GraphicsClient::open, () -> 0));
        // test runs have no one to read it
        told = System.getProperty("indcomplex.autotest") != null || Files.exists(seen());
        if (!told) NeoForge.EVENT_BUS.addListener(GraphicsClient::tick);
    }

    /** Shown once, five quiet seconds after entering a world. */
    private static void tick(ClientTickEvent.Post e) {
        if (told) return;
        Minecraft mc = Minecraft.getInstance();
        calm = mc.level != null && mc.player != null && mc.screen == null ? calm + 1 : 0;
        if (calm > 100) { told = true; mc.setScreen(new GraphicsNote()); }
    }

    /** The note was closed, in whatever way: it does not come back. */
    static void done() {
        told = true;
        try { Files.writeString(seen(), "The note about shader packs was shown. Delete this file to see it again.\n"); } catch (java.io.IOException ex) { net.indcomplex.IndComplex.LOG.warn("Graphics: {}", ex.toString()); }
    }

    static void open() { Minecraft.getInstance().setScreen(new GraphicsScreen()); }

    public static void test(String what) {
        if (what.equals("note") || what.equals("notice")) Minecraft.getInstance().setScreen(new GraphicsNote());
        else open();
    }
}
