/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.ship;

import net.indcomplex.ship.heli.HeliMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FlightClient {
    private FlightClient() {}
    private static boolean asked;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> net.indcomplex.client.news.TabletApps.add(62, "flights", "Flights", 0xFF0369A1,
                () -> new net.minecraft.world.item.ItemStack(net.indcomplex.ship.heli.Heli.TERMINAL_BLOCK.get()), () -> open(new CompoundTag()), () -> 0));
        HeliMenu.handler = t -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof FlightScreen s) s.apply(t);
            else if (t.getBoolean("quiet")) return;   // a late refresh never reopens a closed screen
            else if (mc.screen == null || asked) { FlightScreen s = new FlightScreen(); mc.setScreen(s); s.apply(t); }
            asked = false;
        };
    }

    /** from a row of My businesses: the plot at that spot */
    public static void openAt(int x, int z) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", x); t.putInt("z", z);
        open(t);
    }

    /** from the Sites page: that parcel */
    public static void openParcel(int claim) {
        CompoundTag t = new CompoundTag();
        t.putInt("parcel", claim);
        open(t);
    }

    private static void open(CompoundTag t) {
        asked = true;
        send("open", t);
    }

    static void send(String action, CompoundTag t) { PacketDistributor.sendToServer(new HeliMenu.Req(action, t)); }
}
