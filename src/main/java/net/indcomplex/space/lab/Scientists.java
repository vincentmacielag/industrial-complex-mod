/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.lab;

import net.indcomplex.economy.Bank;
import net.indcomplex.moonbase.Base;
import net.indcomplex.moonbase.Moonbase;
import net.indcomplex.space.OwnerKey;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Hired scientists of a base. In the finished Laboratory they analyse the samples in the base store, also when nobody is on the Moon (a member has to be in
 * the game). While the base is loaded they also carry goods between the store and the machines near it. They are paid per result, before they start on it.
 */
public final class Scientists {
    private Scientists() {}
    public static final int MOST = 2, RESULT_TICKS = 4800, REACH = 48;
    public static final long PAY = 60;

    public static String staff(ServerPlayer p, CompoundTag b, boolean hire) {
        if (!Lab.on()) return Lab.OFF;
        int n = b.getInt("sci");
        if (!hire) {
            if (n <= 0) return "No scientist to let go.";
            b.putInt("sci", n - 1);
            return "Let go.";
        }
        if (!Base.finished(b, "lab")) return "Build a Laboratory module first.";
        if (n >= MOST) return "The laboratory has room for " + MOST + " scientists.";
        b.putInt("sci", n + 1);
        b.putUUID("sciHirer", p.getUUID());
        return "Hired. You pay $" + PAY + " for each result, nothing while there is no work.";
    }

    public static String text(MinecraftServer s, CompoundTag b) {
        int n = b.getInt("sci");
        String t = "Scientists " + n + "/" + MOST + " at $" + PAY + " a result.";
        if (!Base.finished(b, "lab")) return t + " They need a finished Laboratory.";
        if (n == 0) return t + " They turn samples and Data Cartridges from the base store into Moon Data.";
        if (!Base.powered(b)) return t + " Waiting for power.";
        String wait = b.getString("sciWait");
        return t + (b.contains("sciGives") ? " Busy, " + (Math.max(0, b.getInt("sciLeft")) / n + 1199) / 1200 + " min left." : wait.isEmpty() ? "" : " " + wait);
    }

    /** 100 ticks with a member in the game */
    public static void work(MinecraftServer s, String key, CompoundTag b) {
        int n = b.getInt("sci");
        if (n <= 0 || !Lab.on() || !Base.powered(b) || !Base.finished(b, "lab")) return;
        tend(s, b);
        if (b.contains("sciGives")) {
            b.putInt("sciLeft", b.getInt("sciLeft") - 100 * n);
            if (b.getInt("sciLeft") > 0) return;
            ItemStack out = new ItemStack(Lab.DATA.get(), b.getInt("sciGives"));
            int had = out.getCount();
            Base.stash(b, out, s);
            if (!out.isEmpty()) {   // no room: keep what is left for the next try
                b.putInt("sciGives", out.getCount());
                b.putString("sciWait", "The base store is full.");
                if (had != out.getCount()) b.putInt("sciLeft", 0);
                return;
            }
            b.remove("sciGives");
        }
        begin(s, key, b);
    }
    private static void begin(MinecraftServer s, String key, CompoundTag b) {
        Item cart = Lab.CARTRIDGE.get();
        if (Base.stored(b, cart) < 1) { b.putString("sciWait", "Waiting for Data Cartridges in the store."); return; }
        boolean spent = false;
        for (String id : Lab.SAMPLES) {
            Item it = Lab.find(id);
            if (it == null) continue;
            ItemStack st = new ItemStack(it);
            String who = Soil.who(s, key, "");
            int need = Soil.need(s, who, st);
            if (need == 0) { spent = true; continue; }
            if (Base.stored(b, it) < need) continue;
            if (b.hasUUID("sciHirer") && !net.indcomplex.space.OwnerKey.isMember(key, b.getUUID("sciHirer"))) { b.putString("sciWait", "Whoever hired them has left. Let one go and hire again."); return; }
            ServerPlayer boss = b.hasUUID("sciHirer") ? s.getPlayerList().getPlayer(b.getUUID("sciHirer")) : null;
            if (boss == null) { b.putString("sciWait", "Waiting for whoever hired them to be in the game."); return; }
            if (!Bank.charge(boss, PAY, "Moon scientist, one result")) { b.putString("sciWait", "Waiting for pay."); return; }
            Base.draw(b, it, need, s);
            Base.draw(b, cart, 1, s);
            if (Soil.loose(st)) Soil.count(s, who);
            b.putInt("sciGives", Lab.worth(st));
            b.putInt("sciLeft", RESULT_TICKS);
            b.putString("sciWait", "");
            return;
        }
        b.putString("sciWait", spent ? Soil.DONE : "Waiting for samples in the store.");
    }

    /** results of the loaded machines into the store, and their supplies out of it (never samples: those go to the laboratory) */
    private static void tend(MinecraftServer s, CompoundTag b) {
        if (!b.contains("y") || LabBE.LOADED.isEmpty()) return;
        BlockPos at = Base.site(b);
        for (LabBE be : List.copyOf(LabBE.LOADED)) {
            BlockPos p = be.getBlockPos();
            if (be.getLevel() == null || be.isRemoved() || be.getLevel().dimension() != Moonbase.MOON || !be.kind().runs()
                    || Math.abs(p.getX() - at.getX()) > REACH || Math.abs(p.getZ() - at.getZ()) > REACH) continue;
            for (int i = LabBE.IN; i < LabBE.SLOTS; i++) {
                ItemStack st = be.items.getStackInSlot(i).copy();
                if (st.isEmpty()) continue;
                Base.stash(b, st, s);
                be.items.setStackInSlot(i, st);
            }
            Item[] want = switch (be.kind()) {
                case SEISMO, SCOPE -> new Item[]{Lab.CARTRIDGE.get()};
                case DRILL -> new Item[]{Lab.TUBE.get()};
                case ELECTRO -> new Item[]{net.indcomplex.moon2.Moon2.ICE.get().asItem()};
                case PRINTER -> new Item[]{Lab.WATER.get()};
                default -> new Item[0];
            };
            for (Item it : want) {
                int goal = it == Lab.CARTRIDGE.get() || it == Lab.TUBE.get() ? 2 : 8, miss = goal - be.count(it);
                if (miss <= 0) continue;
                int room = miss - be.put(new ItemStack(it, miss), true).getCount();
                int got = room <= 0 ? 0 : Base.draw(b, it, room, s);
                if (got > 0) be.put(new ItemStack(it, got), false);
            }
        }
    }
}
