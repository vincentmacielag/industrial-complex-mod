/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.crew;

import net.indcomplex.economy.Prices;
import net.indcomplex.moon2.Kinds;
import net.indcomplex.space.Big;
import net.indcomplex.space.Kits;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.SpaceConfig;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MountCrew {
    private MountCrew() {}
    public static final String CAPSULE = "indcomplex:crew_capsule", LANDER = "indcomplex:moon_lander";
    private static final int RANGE = 48;

    /** The crew gantry that serves this mount: the one with people or a capsule on it first, else the nearest. Null = none. */
    public static BlockPos gantry(MinecraftServer s, BlockPos mount, String owner) {
        if (owner.isEmpty()) return null;
        ServerLevel lv = s.overworld();
        TripData d = TripData.get(s);
        SpaceData space = SpaceData.get(s);
        java.util.Set<BlockPos> all = new java.util.LinkedHashSet<>(d.gantries.keySet());
        // one that nobody has opened yet is not in the records: look at the blocks
        for (int cx = mount.getX() - RANGE >> 4; cx <= mount.getX() + RANGE >> 4; cx++)
            for (int cz = mount.getZ() - RANGE >> 4; cz <= mount.getZ() + RANGE >> 4; cz++) {
                LevelChunk c = lv.getChunkSource().getChunkNow(cx, cz);
                if (c == null) continue;
                LevelChunkSection[] sec = c.getSections();
                for (int i = 0; i < sec.length; i++) {
                    if (sec[i].hasOnlyAir() || !sec[i].maybeHas(b -> b.is(CrewInit.GANTRY.get()))) continue;
                    int y0 = c.getSectionYFromSectionIndex(i) << 4;
                    for (int k = 0; k < 4096; k++)
                        if (sec[i].getBlockState(k & 15, k >> 8, k >> 4 & 15).is(CrewInit.GANTRY.get()))
                            all.add(new BlockPos((cx << 4) + (k & 15), y0 + (k >> 8), (cz << 4) + (k >> 4 & 15)));
                }
            }
        BlockPos best = null;
        double at = 1e9;
        for (BlockPos g : all) {
            if (g.distSqr(mount) > RANGE * RANGE || !OwnerKey.of(lv, g).equals(owner) || !mount.equals(Trip.mountFor(space, g, owner))) continue;
            TripData.Gantry x = d.gantries.get(g);
            double rank = Math.sqrt(g.distSqr(mount)) - (x == null ? 0 : (x.seats.isEmpty() ? 0 : 2000) + (x.capsule.isEmpty() && x.deck.isEmpty() ? 0 : 1000));
            if (rank < at) { at = rank; best = g; }
        }
        return best;
    }

    /** Capsules this flight needs, and how many are fitted. */
    public static int need(boolean big) { return big ? Trip.ARGOSY_CAPSULES : 1; }
    public static int have(TripData.Gantry g, boolean big) { return g == null ? 0 : big ? g.deck.size() : g.capsule.isEmpty() ? 0 : 1; }
    public static TripData.Gantry at(MinecraftServer s, BlockPos gantry) { return gantry == null ? null : TripData.get(s).gantries.get(gantry); }

    /** A finished capsule from Atlas Aerospace: the same markup as its rocket parts, well above what making one costs and what anybody pays for one. */
    public static long price() {
        long base = Prices.base(CAPSULE);
        return base <= 0 ? 0 : Math.round(base * Math.max(1.5, SpaceConfig.atlasMarkup()));
    }

    /** Puts paid capsules straight into the gantry: real items, so they can be taken out again. The caller has checked and charged. */
    public static void fitBought(MinecraftServer s, BlockPos gantry, boolean big, int n) {
        TripData d = TripData.get(s);
        TripData.Gantry g = d.gantry(gantry);
        for (int i = 0; i < n; i++) {
            CompoundTag t = (CompoundTag) new ItemStack(CrewInit.CAPSULE.get()).save(s.registryAccess());
            if (big) g.deck.add(t); else g.capsule = t;
        }
        d.due = true;
        d.setDirty();
        SpaceData.get(s).changed();
    }

    /** Accepted crew jobs that need a real player aboard: the Argosy's to orbit, and every one to the Moon. "" or why this launch would earn nothing. */
    public static String unpaid(ServerPlayer p, BlockPos mount, String owner, boolean big, String kind) {
        if (Trip.on() && !big && Kinds.stack(kind)) return "The accepted job is not paid on this rocket: it flies on an Anvil with an Argosy.";
        if (!Trip.on() || !Kinds.crewMoon(kind) && !(big && Kinds.crewOrbit(kind))) return "";
        BlockPos at = gantry(p.server, mount, owner);
        TripData.Gantry g = at(p.server, at);
        if (have(g, big) < need(big)) return "The crew job is not paid without " + (big ? "the crew cabin: fit " + Trip.ARGOSY_CAPSULES + " Crew Capsules at the Crew Gantry." : "a Crew Capsule: fit one at the Crew Gantry.");
        if (g.seats.isEmpty()) return "The crew job pays only with a player aboard: press Board on the mount, or invite one.";
        for (UUID u : g.seats) {
            ServerPlayer q = u.equals(p.getUUID()) ? p : p.server.getPlayerList().getPlayer(u);
            if (q != null && q.isAlive() && !q.isSpectator() && q.level() == p.server.overworld() && q.blockPosition().distSqr(at) <= RANGE * RANGE) return "";
        }
        return "The crew job is not paid like this: whoever has a seat must stay within " + RANGE + " blocks of the Crew Gantry until liftoff.";
    }

    // ------------------------------------------------------------------ seats
    private static final Map<UUID, Long> ASKED = new HashMap<>();

    public static String invite(ServerPlayer p, BlockPos mount, BlockPos gantry, UUID who) {
        ServerPlayer q = p.server.getPlayerList().getPlayer(who);
        if (gantry == null) return "There is no Crew Gantry by this mount.";
        String no = Trip.may(p, gantry);
        if (!no.isEmpty()) return no;
        if (q == null || q.level() != p.server.overworld() || q.blockPosition().distSqr(mount) > 64 * 64) return "That player is not near the mount any more.";
        TripData d = TripData.get(p.server);
        TripData.Gantry g = d.gantry(gantry);
        if (g.seats.contains(who)) return q.getScoreboardName() + " already has a seat.";
        long now = p.server.getTickCount(), last = ASKED.getOrDefault(who, -10_000L);
        if (now >= last && now - last < 200) return q.getScoreboardName() + " was asked just now: wait a few seconds.";
        ASKED.put(who, now);
        g.guests.add(who);
        d.setDirty();
        q.sendSystemMessage(Component.literal(p.getScoreboardName() + " asks you along on a rocket flight to orbit. ").append(Component.literal("[Take a seat]")
                .withStyle(x -> x.withColor(ChatFormatting.GREEN).withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,
                        "/moontrip seat " + gantry.getX() + " " + gantry.getY() + " " + gantry.getZ())))));
        return q.getScoreboardName() + " was asked. The seat is taken when he presses Take a seat in his chat.";
    }

    static String takeSeat(ServerPlayer p, BlockPos gantry) {
        TripData d = TripData.get(p.server);
        TripData.Gantry g = d.gantries.get(gantry);
        if (!Trip.on() || g == null || !g.guests.contains(p.getUUID()) && !Trip.may(p, gantry).isEmpty()) return "Nobody has asked you along on this flight.";
        if (p.level() != p.server.overworld() || p.blockPosition().distSqr(gantry) > RANGE * RANGE) return "Come within " + RANGE + " blocks of the gantry first.";
        if (g.seats.contains(p.getUUID())) return "You already have a seat.";
        String said = Trip.seat(p, gantry, g);
        SpaceData.get(p.server).changed();
        return said;
    }

    public static List<ServerPlayer> near(ServerPlayer p, BlockPos mount, TripData.Gantry g) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer q : p.server.getPlayerList().getPlayers())
            if (q != p && q.level() == p.server.overworld() && !q.isSpectator() && q.blockPosition().distSqr(mount) <= 64 * 64 && (g == null || !g.seats.contains(q.getUUID()))) out.add(q);
        return out;
    }
    public static String name(MinecraftServer s, UUID u) {
        ServerPlayer q = s.getPlayerList().getPlayer(u);
        return q != null ? q.getScoreboardName() : s.getProfileCache() == null ? "a player" : s.getProfileCache().get(u).map(com.mojang.authlib.GameProfile::getName).orElse("a player");
    }

    /** The Moon side of the gantry for this player: {oxygen, needed, methane, needed}. */
    public static int[] moonLoad(ServerPlayer p, TripData.Gantry g, boolean big) {
        int k = big ? Trip.ARGOSY_FUEL : 1;
        return new int[] {g == null ? 0 : g.oxygen, Trip.oxygenNeed(p.server, p.getUUID()) * k, g == null ? 0 : g.methane, Trip.methaneNeed(p.server, p.getUUID()) * k};
    }
    public static boolean big(Vehicle v) { return Big.isBig(v.type); }
    public static boolean heron(Vehicle v) { return Kits.HERON.equals(v.type); }
}
