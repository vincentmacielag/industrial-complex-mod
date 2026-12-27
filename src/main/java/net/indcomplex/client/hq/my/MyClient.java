/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.hq.my;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.hq.my.MyNet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MyClient {
    private MyClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        MyNet.clientHandler = d -> Minecraft.getInstance().execute(() -> snapshot(d));
        e.enqueueWork(() -> TabletApps.add(1, "mybusinesses", "My Company", 0xFFB7791F,
                () -> new ItemStack(Items.WRITABLE_BOOK), () -> open(new CompoundTag()), () -> 0));
    }

    private static void snapshot(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MyScreen s) s.apply(d);
        else if (d.getBoolean("open")) { MyScreen s = new MyScreen(d); mc.setScreen(s); s.apply(d); }
        else if (d.contains("no") && mc.player != null) mc.player.displayClientMessage(Component.literal(d.getString("no")), false);
    }

    /** where = {} (tablet), {desk} or {computer}; account may be set to open that company at once. */
    private static void open(CompoundTag where) {
        MyScreen s = new MyScreen(where);
        Minecraft.getInstance().setScreen(s);
        s.ask();
    }

    static void newCompany(CompoundTag where) {
        CompoundTag keep = where.copy();
        net.indcomplex.client.business.CompaniesScreen.openRegister(id -> {
            CompoundTag t = keep.copy();
            if (!id.isEmpty()) t.putString("account", "b:" + id);
            open(t);
        });
    }

    public static void fromComputer(BlockPos pos) {
        CompoundTag t = new CompoundTag();
        t.putLong("computer", pos.asLong());
        open(t);
    }

    public static void fromDesk(long desk, String account) {
        CompoundTag t = new CompoundTag();
        t.putLong("desk", desk);
        if (!account.isEmpty()) t.putString("account", account);
        open(t);
    }

    public static CompoundTag back;

    public static void reopen() {
        CompoundTag where = back;
        back = null;
        if (where != null) open(where);
    }

    /** 043 chain: straight to one facility's page, or a company's page without a key. */
    public static void openPlace(String account, String key, String page) {
        MyScreen s = new MyScreen(new CompoundTag());
        Minecraft.getInstance().setScreen(s);
        s.jump(key, account, page);
    }

    static void send(String action, CompoundTag data) { PacketDistributor.sendToServer(new MyNet.Req(action, data)); }
}
