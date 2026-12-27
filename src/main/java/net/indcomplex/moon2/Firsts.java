/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moon2;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.contracts.Payouts;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** First flights: news for everybody, one reward, and the first footprint. */
public final class Firsts {
    private Firsts() {}

    public static final long CARGO_REWARD = 25_000, CREW_REWARD = 50000;

    /**
     * True once per owner AND once per person who flew it, so founding another company never earns the same first twice.
     * The same bag the other space firsts use, so a renamed or closed company keeps them.
     */
    static boolean take(CompoundTag bag, String owner, UUID who, String key) {
        CompoundTag mine = bag.getCompound(owner);
        String pk = who == null ? "" : "person:" + who;
        CompoundTag person = bag.getCompound(pk);
        if (mine.getBoolean(key) || who != null && person.getBoolean(key)) return false;
        mine.putBoolean(key, true);
        bag.put(owner, mine);
        if (who != null) { person.putBoolean(key, true); bag.put(pk, person); }
        return true;
    }

    private static boolean first(MinecraftServer s, String owner, UUID who, String key, String words, long reward) {
        SpaceData d = SpaceData.get(s);
        if (d.broken() || owner.isEmpty() || !take(d.bag(SpaceData.BAG_FIRSTS), owner, who, key)) return false;
        d.changed();
        Component news = Component.literal(OwnerKey.name(s, owner) + " " + words + ".");
        for (ServerPlayer p : s.getPlayerList().getPlayers()) p.sendSystemMessage(Component.literal("[Space] ").append(news));
        try { Hooks.postNews.post(s.overworld(), "space", news, s.overworld().getSharedSpawnPos()); }
        catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("space: news not posted", ex); }
        if (reward > 0) {
            Payouts.award(s, owner, reward);
            for (ServerPlayer p : OwnerKey.online(s, owner))
                p.sendSystemMessage(Component.literal("[Space] First-flight reward: " + Money.fmt(reward) + " (paid under the hourly space pay limit)."));
        }
        return true;
    }

    public static void crewInOrbit(MinecraftServer s, String owner, UUID who) {
        if (Moon2.on()) first(s, owner, who, "crew_orbit", "put its first crew in orbit", 0);
    }

    /** A cargo flight is down. flight = the base's transit record. */
    public static void cargoLanded(MinecraftServer s, String owner, CompoundTag flight) {
        if (flight.getBoolean("gov")) Payouts.moonJob(s, owner, Kinds.MOON_CARGO);
        if (!Moon2.on()) return;
        Visuals.arrived(s, owner);
        first(s, owner, flight.hasUUID("by") ? flight.getUUID("by") : null, "moon_cargo", "landed its first cargo ship on the Moon", CARGO_REWARD);
    }

    /** A player has flown to the Moon and touched down. */
    public static void crewLanded(ServerPlayer p, String owner, BlockPos at, int jobId, boolean argosy) {
        boolean job = Payouts.moonLanding(p.server, owner, jobId, argosy);
        if (!Moon2.on()) return;
        first(p.server, owner, p.getUUID(), "moon_crew", "landed its first crew on the Moon", job ? 0 : CREW_REWARD);     // a landing a government paid for is not paid twice
        footprint(p, owner, at);
    }

    private static void footprint(ServerPlayer p, String owner, BlockPos at) {
        ServerLevel moon = p.server.getLevel(MoonTravel.MOON);
        if (moon == null || owner.isEmpty()) return;
        Moon2Data d = Moon2Data.get(p.server);
        if (d.bag("footOf").getBoolean(owner)) return;
        int n = d.bag("feet").getAllKeys().size();
        for (int i = 0; i < 40; i++) {
            BlockPos spot = at.offset(1 + (i + n) % 5, 0, 2 + (i + n) / 5 % 8);
            if (!moon.getBlockState(spot).isAir() || !moon.getBlockState(spot.below()).isSolid()) continue;
            moon.setBlock(spot, Moon2.FOOTPRINT.get().defaultBlockState(), 3);
            CompoundTag t = new CompoundTag();
            t.putString("name", OwnerKey.name(p.server, owner));
            t.putString("who", p.getGameProfile().getName());
            t.putLong("day", Bank.day(p.server));
            d.bag("feet").put(Moon2Data.at(moon, spot), t);
            d.bag("footOf").putBoolean(owner, true);
            d.setDirty();
            p.sendSystemMessage(Component.literal("Your first footprint is marked beside you."));
            return;
        }
    }
}
