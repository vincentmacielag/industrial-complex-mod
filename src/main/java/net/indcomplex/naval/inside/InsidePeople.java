/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import net.indcomplex.naval.DeckPhysics;
import net.indcomplex.naval.FleetData;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.InsideHook;
import net.indcomplex.naval.ShipGeo;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

public final class InsidePeople {
    private InsidePeople() {}
    private static final String AT = "IndcAboard", BERTH = "IndcBerth";
    private static final TicketType<ChunkPos> TICKET = TicketType.create("indcomplex_ship_home", java.util.Comparator.comparingLong(ChunkPos::toLong), 40);
    private static final int WAIT = 300;

    /** Dry land of everybody in the game: x, y, z, dimension. */
    private static final Map<UUID, CompoundTag> LAND = new HashMap<>();
    private static final Map<UUID, int[]> COMING = new HashMap<>();

    /** Once a second for a ship: writes down who is aboard and where. */
    static void aboard(Inside in) {
        FleetShip s = in.fleetShip();
        if (s == null) return;
        ShipGeo g = s.geo();
        if (g == null) return;
        boolean any = false;
        double r = g.halfLen + 3;
        for (Player q : s.level().getEntitiesOfClass(Player.class, new AABB(s.getX() - r, s.getY(), s.getZ() - r, s.getX() + r, s.getY() + g.maxY + 6, s.getZ() + r))) if (q instanceof ServerPlayer p && !p.isSpectator() && !COMING.containsKey(p.getUUID())) any |= mark(in, g, p);
        if (any) InsideHook.seen(s);
    }
    static boolean mark(Inside in, ShipGeo g, ServerPlayer p) {
        Vec3 l = DeckPhysics.local(in.ship, p.position());
        boolean rides = p.getVehicle() == in.ship;
        if (!rides && !InsideHook.aboard(g, new double[]{l.x, l.y, l.z}) || p.isPassenger() && !rides) return false;
        CompoundTag t = new CompoundTag(), was = p.getPersistentData().getCompound(AT);
        t.putUUID("ship", in.ship.getUUID()); t.putDouble("x", l.x); t.putDouble("y", l.y); t.putDouble("z", l.z); t.putString("dim", dim(p.serverLevel()));
        CompoundTag land = LAND.get(p.getUUID());
        t.put("land", land != null ? land : was.getCompound("land"));
        t.putInt("t", p.tickCount);
        p.getPersistentData().put(AT, t);
        return true;
    }
    static String dim(ServerLevel l) { return l.dimension().location().toString(); }

    static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer();
        if (s.getTickCount() % 20 == 0) for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (COMING.containsKey(p.getUUID())) continue;
            CompoundTag t = p.getPersistentData();
            if (t.contains(AT)) { int d = p.tickCount - t.getCompound(AT).getInt("t"); if (d > 45 || d < 0) t.remove(AT); }
            else if (p.onGround() && !p.isInWater() && !p.isPassenger() && !p.isNoGravity()) LAND.put(p.getUUID(), land(p));
        }
        for (Iterator<Map.Entry<UUID, int[]>> it = COMING.entrySet().iterator(); it.hasNext(); ) {
            var c = it.next();
            ServerPlayer p = s.getPlayerList().getPlayer(c.getKey());
            if (p == null || home(p, c.getValue()[0]++)) it.remove();
        }
    }
    static CompoundTag land(ServerPlayer p) { CompoundTag t = new CompoundTag(); t.putDouble("x", p.getX()); t.putDouble("y", p.getY()); t.putDouble("z", p.getZ()); t.putString("dim", dim(p.serverLevel())); return t; }

    static void joined(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p && p.getPersistentData().contains(AT)) COMING.put(p.getUUID(), new int[1]); }
    static void left(PlayerEvent.PlayerLoggedOutEvent e) {
        UUID u = e.getEntity().getUUID();
        if (!COMING.containsKey(u) && e.getEntity() instanceof ServerPlayer p) for (FleetShip s : p.serverLevel().getEntitiesOfClass(FleetShip.class, p.getBoundingBox().inflate(80, 40, 80))) {
            InsidePlan plan = s.inside.plan();
            if (plan == null || s.geo() == null) continue;
            if (s.inside.stations.lies(p)) s.inside.stations.rise(p);
            if (mark(s.inside, s.geo(), p)) break;
        }
        COMING.remove(u); LAND.remove(u);
    }
    static void reborn(PlayerEvent.PlayerRespawnEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.isEndConquered()) return;
        CompoundTag b = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(BERTH);
        if (!b.hasUUID("ship")) return;
        for (ServerLevel l : p.server.getAllLevels()) if (l.getEntity(b.getUUID("ship")) instanceof FleetShip s && s.geo() != null && s.inside.on() && net.indcomplex.naval.NavyRules.mayUse(s, p)) { put(p, s, new Vec3(b.getDouble("x"), b.getDouble("y"), b.getDouble("z"))); return; }
    }
    static void berth(Inside in, ServerPlayer p) {
        CompoundTag keep = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG), b = new CompoundTag();
        double[] at = in.stations.stoodAt(p);
        if (at == null) return;
        b.putUUID("ship", in.ship.getUUID()); b.putDouble("x", at[0]); b.putDouble("y", at[1]); b.putDouble("z", at[2]);
        keep.put(BERTH, b);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, keep);
    }

    static boolean home(ServerPlayer p, int tries) {
        CompoundTag t = p.getPersistentData().getCompound(AT);
        if (!t.hasUUID("ship")) return true;
        ServerLevel l = null;
        for (ServerLevel x : p.server.getAllLevels()) if (dim(x).equals(t.getString("dim"))) l = x;
        UUID id = t.getUUID("ship");
        if (l != null && l.getEntity(id) instanceof FleetShip s && !s.isRemoved() && !s.sinking() && s.geo() != null) {
            put(p, s, new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z")));
            return true;
        }
        FleetData.Row row = l == null ? null : FleetData.get(p.server).ships.get(id);
        if (row != null && tries < WAIT) {
            if (tries % 10 == 0) { ChunkPos c = new ChunkPos(new BlockPos(row.x(), 0, row.z())); l.getChunkSource().addRegionTicket(TICKET, c, 5, c); }
            return false;
        }
        p.setNoGravity(false);
        p.fallDistance = 0;
        p.getPersistentData().remove(AT);
        CompoundTag d = t.getCompound("land");
        if (d.contains("x")) for (ServerLevel x : p.server.getAllLevels()) if (dim(x).equals(d.getString("dim"))) {
            p.teleportTo(x, d.getDouble("x"), d.getDouble("y") + 0.1, d.getDouble("z"), p.getYRot(), p.getXRot());
            p.setPos(d.getDouble("x"), d.getDouble("y") + 0.1, d.getDouble("z"));
        }
        if (!d.contains("x") && p.isInWater()) { BlockPos b = p.serverLevel().getSharedSpawnPos(); p.teleportTo(p.serverLevel(), b.getX() + 0.5, p.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, b.getX(), b.getZ()), b.getZ() + 0.5, 0, 0); }
        InsideStations.say(p, "ship_gone");
        return true;
    }
    private static void put(ServerPlayer p, FleetShip s, Vec3 l) {
        Vec3 w = DeckPhysics.world(s, l.x, l.y + 0.05, l.z);
        p.stopRiding();
        p.teleportTo((ServerLevel) s.level(), w.x, w.y, w.z, p.getYRot(), p.getXRot());
        p.setPos(w.x, w.y, w.z);
        p.setNoGravity(true);   // as DeckPhysics does for everybody on a deck
        p.fallDistance = 0;
    }

    static void sinking(FleetShip s) {
        InsideSolids g = s.inside.solids();
        if (g == null) return;
        s.inside.stations.riseAll();
        s.ejectPassengers();
        double r = s.fleet().length / 2 + 2;
        int n = 0;
        for (Entity e : s.level().getEntities(s, new AABB(s.getX() - r, s.getY(), s.getZ() - r, s.getX() + r, s.getY() + s.fleet().height, s.getZ() + r), e -> e instanceof LivingEntity && !e.isPassenger())) {
            Vec3 l = DeckPhysics.local(s, e.position());
            if (e instanceof ServerPlayer p) p.setNoGravity(false);   // nothing holds them up from now on
            if (!g.indoors(new double[]{l.x, l.y, l.z})) continue;
            float[] x = s.fleet().exit;
            Vec3 w = DeckPhysics.world(s, x[0] + (n % 5 - 2) * 0.7, x[1] + 0.1, x[2] + 0.4 + n / 5 % 6 * 0.7);
            n++;
            if (e instanceof ServerPlayer p) { p.teleportTo((ServerLevel) s.level(), w.x, w.y, w.z, p.getYRot(), p.getXRot()); p.setPos(w.x, w.y, w.z); InsideStations.say(p, "sinking"); }
            else e.setPos(w.x, w.y, w.z);
            e.fallDistance = 0;
        }
    }
}
