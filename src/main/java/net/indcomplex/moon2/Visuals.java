/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

import net.indcomplex.moonbase.Base;
import net.indcomplex.moonbase.Tubes;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.crew.CrewInit;
import net.indcomplex.space.crew.Trip;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** What is drawn around a player on the Moon or in orbit, and the solid insides of the landed ships. */
public final class Visuals {
    private Visuals() {}

    public static final int LANDER = 0, CARGO = 1, STATION = 2, ARGOSY = 3;
    public static final int FALL_TICKS = 300, WAIT_TICKS = 600;
    private static final int NEAR = 224;

    static void init() { NeoForge.EVENT_BUS.addListener(Visuals::tick); }

    /** the centre of the big lander: the control block stands at the foot of its hatch, on the west side */
    public static BlockPos landerCentre() { return MoonTravel.LANDER.offset(3, 0, 0); }

    /** a cargo ship has touched down in the records: show it coming down when somebody is there to see */
    static void arrived(MinecraftServer s, String owner) {
        Moon2Data d = Moon2Data.get(s);
        CompoundTag all = d.bag("cargo"), c = all.getCompound(owner);
        c.putBoolean("pending", true);
        all.put(owner, c);
        d.setDirty();
    }

    private static BlockPos ground(ServerLevel lv, BlockPos p) {
        if (!lv.hasChunkAt(p)) return null;
        return new BlockPos(p.getX(), lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()), p.getZ());
    }

    /** solid 5 x 5 (corners off) up to the nose; only air is filled, so nothing anyone placed is touched */
    static void shell(ServerLevel lv, BlockPos c, int height) {
        // never close round somebody: tried again when the space is empty
        if (!lv.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(c.getX() - 2, c.getY(), c.getZ() - 2,
                c.getX() + 3, c.getY() + height, c.getZ() + 3), e -> !e.isSpectator()).isEmpty()) return;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (Math.abs(x) == 2 && Math.abs(z) == 2) continue;
            for (int y = 0; y < height; y++) {
                BlockPos p = c.offset(x, y, z);
                if (lv.getBlockState(p).isAir()) lv.setBlock(p, Moon2.SHELL.get().defaultBlockState(), 2);
            }
        }
    }

    /** for the self-check of the Moon trip */
    public static void shellCheck(ServerLevel lv, BlockPos c, int height) { shell(lv, c, height); }

    private static CompoundTag ship(int kind, BlockPos at, long land, long leave) {
        CompoundTag t = new CompoundTag();
        t.putInt("kind", kind);
        t.putLong("p", at.asLong());
        t.putLong("land", land);
        t.putLong("leave", leave);
        return t;
    }

    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer();
        if (s.getTickCount() % 20 != 13) return;
        ServerLevel moon = s.getLevel(MoonTravel.MOON);
        ServerLevel orbit = s.getLevel(MoonTravel.ORBIT);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            ListTag ships = new ListTag(), flags = new ListTag();
            if (Moon2.on() && moon != null && p.level() == moon) moonScene(s, moon, p, ships, flags);
            if (Moon2.on() && orbit != null && p.level() == orbit) {
                var away = net.indcomplex.space.crew.TripData.get(s).away.get(p.getUUID());
                if (away != null) {
                    int n = Station.count(s, OwnerKey.of(s.overworld(), away.gantry));
                    if (n > 0) { CompoundTag t = ship(STATION, Trip.CABIN.offset(22, 1, 0), 0, 0); t.putInt("n", n); ships.add(t); }
                }
            }
            if (p.level() == moon || p.level() == orbit) Moon2Net.send(p, ships, flags);
        }
    }

    private static void moonScene(MinecraftServer s, ServerLevel moon, ServerPlayer p, ListTag ships, ListTag flags) {
        long now = s.overworld().getGameTime();
        Moon2Data d = Moon2Data.get(s);
        // the big lander stands wherever its control block does
        BlockPos l = MoonTravel.LANDER;
        if (Math.abs(p.getX() - l.getX()) < NEAR && Math.abs(p.getZ() - l.getZ()) < NEAR && moon.hasChunkAt(l)
                && moon.getBlockState(l).is(CrewInit.DESCENT.get())) {
            BlockPos c = landerCentre();
            if (moon.getBlockState(c.above(2)).isAir()) shell(moon, c, 13);
            ships.add(ship(LANDER, c, 0, 0));
        }
        // an Argosy stands wherever its crew landed it
        java.util.Set<BlockPos> parked = new java.util.HashSet<>();
        for (var a : net.indcomplex.space.crew.TripData.get(s).away.values()) {
            BlockPos at = a.shipAt;
            if (at == null || !parked.add(at) || Math.abs(p.getX() - at.getX()) > NEAR || Math.abs(p.getZ() - at.getZ()) > NEAR || !moon.hasChunkAt(at)) continue;
            BlockPos c = at.offset(3, 0, 0);
            if (moon.getBlockState(c.above(2)).isAir()) shell(moon, c, 31);
            ships.add(ship(ARGOSY, c, 0, 0));
        }
        for (String owner : Base.owners(s)) {
            CompoundTag b = Base.record(s, owner);
            BlockPos site = Base.site(b);
            if (Math.abs(p.getX() - site.getX()) > NEAR || Math.abs(p.getZ() - site.getZ()) > NEAR) continue;
            Tubes.ensure(moon, b);
            CompoundTag all = d.bag("cargo"), c = all.getCompound(owner);
            all.put(owner, c);
            if (c.getBoolean("pending") && now >= c.getLong("leave")) {
                boolean first = !c.contains("at");
                BlockPos spot = ground(moon, site.offset(-30, 0, first ? 0 : 14));
                if (spot != null) {
                    c.putBoolean("pending", false);
                    c.putLong(first ? "at" : "next", spot.asLong());
                    c.putLong(first ? "land" : "nextLand", now + FALL_TICKS);
                    if (!first) c.putLong("leave", now + 2L * FALL_TICKS + WAIT_TICKS);
                    d.setDirty();
                    if (OwnerKey.isMember(owner, p.getUUID()))
                        p.sendSystemMessage(Component.literal("Your cargo ship is coming down west of the base."));
                }
            }
            if (c.contains("at")) {
                BlockPos at = BlockPos.of(c.getLong("at"));
                ships.add(ship(CARGO, at, c.getLong("land"), 0));
                if (now >= c.getLong("land") && moon.hasChunkAt(at) && moon.getBlockState(at.above(2)).isAir()) shell(moon, at, 8);
            }
            if (c.contains("next") && now < c.getLong("leave"))
                ships.add(ship(CARGO, BlockPos.of(c.getLong("next")), c.getLong("nextLand"), c.getLong("leave")));
        }
        String dim = MoonTravel.MOON.location().getPath() + "|";
        CompoundTag planted = d.bag("flags");
        for (String k : planted.getAllKeys()) {
            if (!k.startsWith(dim)) continue;
            BlockPos at = BlockPos.of(Long.parseLong(k.substring(dim.length())));
            if (at.distSqr(p.blockPosition()) > (double) NEAR * NEAR) continue;
            CompoundTag t = new CompoundTag();
            t.putLong("p", at.asLong());
            t.putString("name", planted.getCompound(k).getString("name"));
            t.putInt("color", planted.getCompound(k).getString("owner").hashCode());
            flags.add(t);
        }
    }
}
