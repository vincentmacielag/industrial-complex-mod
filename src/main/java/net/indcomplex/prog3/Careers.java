/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.prog3;

import net.indcomplex.business.BizData;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.progress.Progress;
import net.indcomplex.progress.ProgressData;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.UUID;

public final class Careers {
    private Careers() {}

    public static boolean on() { return Progress.on() && Lanes.on("careers"); }

    public static void init(IEventBus modBus) {
        Projects.init();
        modBus.addListener(Net::register);
        CareerCheck.register();
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> { Workers.clear(); Loans.clear(); Projects.clear(); Rivals.load(e.getServer()); });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            Projects.tick(e.getServer());
            if (on() && e.getServer().getTickCount() % 40 == 23) { Projects.pay(e.getServer()); Rivals.pay(e.getServer()); }
        });
        NeoForge.EVENT_BUS.addListener((PlayerContainerEvent.Open e) -> Skills.opened(e));
    }

    public static final class Store extends SavedData {
        public CompoundTag root = new CompoundTag();

        public static Store get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Store::new, (t, r) -> { Store d = new Store(); d.root = t.copy(); return d; }, null), "indc_careers");
        }

        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) { tag.merge(root); return tag; }

        static CompoundTag sub(CompoundTag t, String key) {
            if (!t.contains(key, 10)) t.put(key, new CompoundTag());
            return t.getCompound(key);
        }

        public CompoundTag player(UUID u) { return sub(sub(root, "players"), u.toString()); }
    }

    /** Permits and buyouts are paid from your own money, never a company's: what they earn and refund is yours alone. */
    static boolean payOwn(ServerPlayer p, long amount, String reason) {
        var d = net.indcomplex.economy.EconData.get(p.server);
        if (d.balance(p.getUUID()) < amount) return false;
        d.add(p.getUUID(), -amount, reason, net.indcomplex.economy.Bank.day(p.server));
        return true;
    }

    /** Facts version 1 of Progress keeps (money, orders). */
    static long shopFact(MinecraftServer s, UUID u, String key) { return ProgressData.get(s).best(ProgressData.members(s, u), key); }

    static boolean partners(MinecraftServer s, UUID a, UUID b) { return ProgressData.members(s, a).contains(b); }

    /** Passive income (projects, bought rivals) is capped at $80,000 per real hour of play per owner. Returns what may be paid now. */
    static long capped(MinecraftServer s, UUID owner, long want) {
        Store d = Store.get(s);
        CompoundTag c = Store.sub(Store.sub(d.root, "cap"), owner.toString());
        long now = s.overworld().getGameTime();
        if (now - c.getLong("from") >= 72_000 || now < c.getLong("from")) { c.putLong("from", now); c.putLong("paid", 0); }
        long ok = Math.max(0, Math.min(want, 80_000 - c.getLong("paid")));
        c.putLong("paid", c.getLong("paid") + ok);
        d.setDirty();
        return ok;
    }

    /** A free trophy of the version 1 kind (0 bronze .. 3 platinum). Null = given. */
    static String trophy(ServerPlayer p, int tier, String what) {
        String id = "trophy_" + new String[] {"bronze", "silver", "gold", "platinum"}[tier];
        String name = what + " - " + p.getGameProfile().getName();
        for (var box : java.util.List.of(p.getInventory(), p.getEnderChestInventory()))
            for (int i = 0; i < box.getContainerSize(); i++) {
                Component n = box.getItem(i).get(DataComponents.CUSTOM_NAME);
                if (n != null && n.getString().equals(name)) return "You already carry that trophy.";
            }
        ItemStack st = new ItemStack(BuiltInRegistries.ITEM.get(Reg.id(id)));
        if (st.isEmpty()) return "Trophies are not in this build.";
        st.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return p.getInventory().add(st) ? "Trophy added to your inventory. Place it anywhere." : "Your inventory is full.";
    }
}
