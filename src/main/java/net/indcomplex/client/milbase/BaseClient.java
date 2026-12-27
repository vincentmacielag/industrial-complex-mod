/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.milbase;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.milbase.BaseNet;
import net.indcomplex.milbase.Weapon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;

/** 042 milbase, client: the Tablet app "Base", its last answer from the server, and today's weapon prices for the purchase screens. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BaseClient {
    private BaseClient() {}
    static CompoundTag last = new CompoundTag();
    private static final Map<Weapon, long[]> PRICES = new EnumMap<>(Weapon.class);
    private static final Deque<BaseNet.Req> OUT = new ArrayDeque<>();
    private static int gap;
    /** ticks in which an "open" answer is only read for its prices */
    private static int quiet;
    private static int refresh;
    static void refresh(CompoundTag t) { refresh = 60; send("open", t); }

    @SubscribeEvent public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            BaseNet.clientState = BaseClient::state;
            TabletApps.add(34, "base", "Base", 0xFF7C2D12, () -> new ItemStack(net.indcomplex.war.War.COMMAND_POST.get()), () -> open(""), () -> 0);
            NeoForge.EVENT_BUS.addListener(SpotMarks::render);
            NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post t) -> tick());
            NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut t) -> { last = new CompoundTag(); PRICES.clear(); OUT.clear(); quiet = 0; SpotMarks.until = 0; });
        });
    }

    private static void tick() {
        if (quiet > 0) quiet--;
        if (refresh > 0) refresh--;
        if (gap > 0) { gap--; return; }
        if (OUT.isEmpty() || Minecraft.getInstance().getConnection() == null) return;
        PacketDistributor.sendToServer(OUT.poll());
        gap = 7;
    }

    public static void open(String site) {
        CompoundTag t = new CompoundTag();
        t.putString("site", site);
        quiet = 0; refresh = 0;
        send("open", t);
    }
    /** 043: the page Automation of this site. */
    public static void openAuto(String site) {
        CompoundTag t = new CompoundTag();
        t.putString("site", site);
        refresh = 0;
        send("auto.open", t);
    }
    static void send(String action, CompoundTag t) { if (OUT.size() < 6) OUT.add(new BaseNet.Req(action, t)); }

    /** Asks for today's weapon prices without opening the page. */
    static void prices() {
        if (quiet > 0) return;
        CompoundTag t = new CompoundTag();
        t.putString("site", "");
        send("open", t);
        quiet = 100;
    }
    /** Today's price as last heard; -1 = not known yet. */
    public static long price(Weapon w, boolean load) {
        if (w == null || w == Weapon.NONE) return 0;
        long[] p = PRICES.get(w);
        return p == null ? -1 : p[0] + (load ? p[1] : 0);
    }

    /** The price list as the server sends it with the base page ("shop") and with the Builders and Defenses data ("weapons"). */
    public static void learn(net.minecraft.nbt.ListTag shop) {
        for (Tag x : shop) {
            CompoundTag c = (CompoundTag) x;
            Weapon w = Weapon.of(c.getString("weapon"));
            if (w != null) PRICES.put(w, new long[]{c.getLong("price"), c.getLong("load")});
        }
    }
    private static void state(CompoundTag t) {
        learn(t.getList("shop", Tag.TAG_COMPOUND));
        Minecraft mc = Minecraft.getInstance();
        Screen now = mc.screen;
        if (now instanceof BaseScreen s) { refresh = 0; last = t; s.update(t); return; }
        boolean auto = t.getString("page").equals("auto");
        if (!auto && refresh > 0) { refresh = 0; return; }
        if (!auto && quiet > 0 && t.getBoolean("open")) { quiet = 0; return; }
        last = t;
        if (t.getBoolean("open")) { BaseScreen s = new BaseScreen(t); s.auto = auto; mc.setScreen(s); }
    }
}
