/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.machine.store;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.MachineNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public final class StoreClient {
    private StoreClient() {}
    static long balance;
    static String message = "";
    static boolean messageOk = true;

    public static void registerApp() {
        TabletApps.add(25, "machines", "Machines", 0xFF0E7490,
                () -> { var it = Machines.MACHINE_ITEMS.get(MachineType.CNC_LATHE); return it == null ? ItemStack.EMPTY : new ItemStack(it.get()); },
                StoreClient::openScreen, () -> 0);
    }

    public static void openScreen() {
        message = "";
        Minecraft.getInstance().setScreen(new CatalogScreen());
        sync();
    }

    static void sync() { PacketDistributor.sendToServer(new MachineNet.Act("sync", new CompoundTag())); }

    public static void buy(String machine, String brand) {
        CompoundTag t = new CompoundTag();
        t.putString("machine", machine);
        t.putString("brand", brand);
        PacketDistributor.sendToServer(new MachineNet.Act("buy", t));
    }

    public static void state(CompoundTag t) {
        balance = t.getLong("bal");
        String m = t.getString("msg");
        if (!m.isEmpty()) { message = m; messageOk = t.getBoolean("ok"); }
        if (t.getBoolean("open") && !(Minecraft.getInstance().screen instanceof CatalogScreen)) Minecraft.getInstance().setScreen(new CatalogScreen());
    }
}
