/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

import net.indcomplex.moonbase.Moonbase;
import net.indcomplex.space.Flight;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.Profiles;
import net.indcomplex.space.Space;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.contracts.Payouts;
import net.indcomplex.space.crew.Trip;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** A station module goes up on a Heron from the crew gantry's mount and then earns in orbit. */
public final class Station {
    private Station() {}

    public static final int MOST = 4, DAY = 24000;
    public static final long PAY = 3000;

    static void init() {
        Space.LISTENERS.add(Station::event);
        NeoForge.EVENT_BUS.addListener(Station::tick);
        // a company that closes or changes hands takes its station along
        OwnerKey.RENAMES.add((from, to) -> {
            MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (s != null) rename(s, from, to);
        });
    }

    private static String key(BlockPos p) { return Long.toString(p.asLong()); }

    public static int count(MinecraftServer s, String owner) { return Moon2Data.get(s).bag("stations").getCompound(owner).getInt("n"); }

    /** the gantry screen's lines */
    public static String status(MinecraftServer s, BlockPos gantry, String owner) {
        boolean loaded = Moon2Data.get(s).bag("stationLoad").contains(key(gantry));
        return "Station: " + count(s, owner) + " of " + MOST + " modules in orbit, each pays $" + PAY + " a game day with a member online."
                + (loaded ? " One module is loaded for the next Heron launch." : "");
    }
    public static boolean loaded(MinecraftServer s, BlockPos gantry) { return Moon2Data.get(s).bag("stationLoad").contains(key(gantry)); }

    /** gantry buttons; the gantry rights are checked by the caller */
    public static String act(ServerPlayer p, BlockPos gantry, String owner, String act) {
        if (!Moon2.on()) return "This is switched off on this server right now.";
        Moon2Data d = Moon2Data.get(p.server);
        CompoundTag loads = d.bag("stationLoad");
        if (act.equals("station_back")) {
            if (!loads.contains(key(gantry))) return "No station module is loaded here.";
            ItemStack st = ItemStack.parse(p.registryAccess(), loads.getCompound(key(gantry))).orElse(ItemStack.EMPTY);
            if (st.isEmpty()) return "The module cannot be read by this version; it stays on the gantry.";
            // no drop on the ground: an item lying in the world is not written with the player and the data
            if (!p.getInventory().add(st)) return "Make room in your inventory first.";
            loads.remove(key(gantry));
            d.setDirty();
            Trip.itemsMoved(p.server);
            return "You took the station module back.";
        }
        if (loads.contains(key(gantry))) return "A module is already loaded: launch a Heron to send it up.";
        if (count(p.server, owner) >= MOST) return "Your station is complete (" + MOST + " modules).";
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.is(Moonbase.STATION.get())) continue;
            loads.put(key(gantry), st.copyWithCount(1).save(p.registryAccess()));
            st.shrink(1);
            d.setDirty();
            Trip.itemsMoved(p.server);
            return "Station module loaded. Launch a Heron from the mount; it reaches orbit with the upper stage.";
        }
        return "Carry a Space Station Module.";
    }

    /** the gantry block is gone */
    public static void gantryGone(ServerLevel lv, BlockPos gantry) {
        Moon2Data d = Moon2Data.get(lv.getServer());
        CompoundTag loads = d.bag("stationLoad");
        if (!loads.contains(key(gantry))) return;
        ItemStack st = ItemStack.parse(lv.registryAccess(), loads.getCompound(key(gantry))).orElse(ItemStack.EMPTY);
        if (st.isEmpty()) return;
        loads.remove(key(gantry));
        d.setDirty();
        Block.popResource(lv, gantry, st);
    }

    private static void event(MinecraftServer s, Flight f, String event) {
        if (!Moon2.on() || !Profiles.ORBIT.equals(f.profile) || !event.equals("deploy")) return;
        Moon2Data d = Moon2Data.get(s);
        SpaceData space = SpaceData.get(s);
        CompoundTag loads = d.bag("stationLoad");
        for (String k : new java.util.ArrayList<>(loads.getAllKeys())) {
            BlockPos g = BlockPos.of(Long.parseLong(k));
            if (!f.mountPos.equals(Trip.mountFor(space, g, f.owner)) || !OwnerKey.of(s.overworld(), g).equals(f.owner)) continue;
            if (count(s, f.owner) >= MOST) return;
            loads.remove(k);
            CompoundTag all = d.bag("stations"), mine = all.getCompound(f.owner);
            mine.putInt("n", mine.getInt("n") + 1);
            all.put(f.owner, mine);
            d.setDirty();
            for (ServerPlayer p : OwnerKey.online(s, f.owner))
                p.sendSystemMessage(Component.literal("[Space] Your station module is in orbit and earning. Look out of the capsule window to see it."));
            return;
        }
    }

    /** Pay is earned only while a member is online, a day of it at a time. */
    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer();
        if (s.getTickCount() % 200 != 33 || !Moon2.on()) return;
        Moon2Data d = Moon2Data.get(s);
        CompoundTag all = d.bag("stations");
        for (String owner : all.getAllKeys()) {
            CompoundTag mine = all.getCompound(owner);
            if (mine.getInt("n") <= 0 || OwnerKey.online(s, owner).isEmpty()) continue;
            long t = mine.getLong("t") + 200L * mine.getInt("n");
            if (t >= DAY) {
                long days = t / DAY;
                t -= days * DAY;
                Payouts.award(s, owner, days * PAY);
            }
            mine.putLong("t", t);
            d.setDirty();
        }
    }

    static void rename(MinecraftServer s, String from, String to) {
        Moon2Data d = Moon2Data.get(s);
        CompoundTag ships = d.bag("cargo");   // the landed cargo ship goes with the base
        if (ships.contains(from) && !ships.contains(to)) { ships.put(to, ships.getCompound(from)); ships.remove(from); d.setDirty(); }
        CompoundTag all = d.bag("stations");
        if (!all.contains(from)) return;
        CompoundTag mine = all.getCompound(to);
        mine.putInt("n", mine.getInt("n") + all.getCompound(from).getInt("n"));
        all.put(to, mine);
        all.remove(from);
        d.setDirty();
    }
}
