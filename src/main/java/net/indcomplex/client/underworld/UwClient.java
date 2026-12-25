/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.underworld;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.underworld.Underworld;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Client side of the underworld: the Tablet "Underworld" app and the discovered-site pins the minimap draws. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class UwClient {
    private UwClient() {}
    public record Pin(String name, int x, int z, int color, String glyph) {}
    private static volatile List<Pin> PINS = List.of();
    public static List<Pin> pins() { return PINS; }

    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> TabletApps.add(36, "underworld", "Crime", 0xFF7F1D1D,
                () -> new ItemStack(Items.WITHER_SKELETON_SKULL),
                () -> PacketDistributor.sendToServer(new Underworld.Act("open", "")), () -> 0));
    }

    public static void state(CompoundTag t) {
        List<Pin> l = new ArrayList<>();
        var ss = t.getList("s", Tag.TAG_COMPOUND);
        for (int i = 0; i < ss.size(); i++) { CompoundTag c = ss.getCompound(i); l.add(new Pin(c.getString("n"), c.getInt("x"), c.getInt("z"), c.getInt("color"), c.getString("glyph"))); }
        PINS = l;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof UwScreen s) { s.apply(t); return; }
        if (t.getBoolean("open")) { UwScreen s = new UwScreen(); mc.setScreen(s); s.apply(t); }
    }
}
