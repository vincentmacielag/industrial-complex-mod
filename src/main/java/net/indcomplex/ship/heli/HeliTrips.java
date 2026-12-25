/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship.heli;

import net.indcomplex.aviation.Airports;
import net.indcomplex.aviation.Flights;
import net.indcomplex.business.Business;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.Outcome;
import net.indcomplex.ship.DropSpots;
import net.indcomplex.ship.ShipData;
import net.indcomplex.ship.Travel;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.world.phys.AABB;
import net.indcomplex.vehicles.Helicopter;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class HeliTrips {
    private HeliTrips() {}

    public enum Phase { APPROACH, BOARD, DEPART, CRUISE, ARRIVE, UNLOAD, LEAVE }
    public static final int WAIT = 3600, LEAD = 100, FAR = 300, HOP = 150, CALL_RANGE = 100;
    private static final double SPEED = 0.75;

    public record Dest(long key, String name, BlockPos pos, boolean stop) {}

    static final class Trip {
        int fare;                        // 0 = nothing owed for what is left
        int heli = -1;                   // -1 = charter
        UUID ent, pilot, booker;
        Phase phase = Phase.APPROACH;
        int t, lost, ready;
        boolean dropOff;
        long ferry;                      // part of the open fare that brought your own helicopter to the pickup
        Dest dest;                       // null = not chosen yet
        BlockPos pickup, land, from;     // from = where riders and helicopter go back to
        Vec3 goal;
        final Set<UUID> riders = new LinkedHashSet<>();
        final Set<UUID> guests = new HashSet<>();
        boolean air() { return phase == Phase.DEPART || phase == Phase.CRUISE || phase == Phase.ARRIVE; }
    }

    static final List<Trip> TRIPS = new ArrayList<>();
    static final Map<UUID, ServerPlayer> TEST = new HashMap<>();   // the self-check's stand-in players
    private static boolean moving;                                 // we are taking riders off ourselves

    static ServerPlayer player(MinecraftServer sv, UUID u) {
        ServerPlayer p = TEST.get(u);
        return p != null ? p : sv.getPlayerList().getPlayer(u);
    }

    static boolean live(Entity e) {
        for (Trip t : TRIPS) if (e.getUUID().equals(t.ent) || e.getUUID().equals(t.pilot)) return true;
        return false;
    }

    static boolean headingTo(BlockPos pad, int exceptHeli) {
        for (Trip t : TRIPS) {
            if (exceptHeli > 0 && t.heli == exceptHeli) continue;
            if (pad.equals(t.land) && t.phase != Phase.LEAVE) return true;
            if (t.dest != null && !t.dest.stop() && t.dest.key() == pad.asLong()) return true;
        }
        return false;
    }

    static boolean landed(int heli) { Trip t = of(heli); return t != null && t.phase == Phase.BOARD; }
    static boolean sittingOn(BlockPos pad) { for (Trip t : TRIPS) if (t.phase == Phase.BOARD && pad.equals(t.pickup)) return true; return false; }

    static Trip waiting(UUID booker) {
        for (Trip t : TRIPS) if (t.booker.equals(booker) && t.phase == Phase.BOARD && t.dest == null) return t;
        return null;
    }
    static Trip of(int heli) { for (Trip t : TRIPS) if (t.heli == heli) return t; return null; }
    static Trip booked(UUID booker) { for (Trip t : TRIPS) if (t.booker.equals(booker) && t.phase != Phase.LEAVE) return t; return null; }

    // ------------------------------------------------------------------ prices and places
    public static long charterPrice(double d) { return Math.min(5000, Math.round((600 + 0.20 * d) / 5.0) * 5); }
    public static long pilotPrice(double d) { return Math.min(1500, Math.round((200 + 0.05 * d) / 5.0) * 5); }
    public static float litres(double d) { return (float) Math.ceil(10 + d * 0.04); }
    public static int seconds(double d) { return d < FAR ? (int) (d / SPEED / 20) + 15 : Flights.duration(d) / 20 + 2 * (int) (HOP / SPEED / 20) + 10; }

    static double dist(BlockPos a, BlockPos b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }

    static List<Dest> destinations(ServerPlayer p, BlockPos origin) {
        MinecraftServer sv = p.server;
        ShipData d = ShipData.get(sv);
        List<Dest> out = new ArrayList<>();
        Set<Long> pads = new LinkedHashSet<>();
        for (ShipData.Pad pad : d.pads) pads.add(pad.pos());
        pads.addAll(d.lotPads.values());
        for (long l : pads) {
            BlockPos at = BlockPos.of(l);
            if (dist(at, origin) < 30 || !Heli.mayUsePad(p, at)) continue;
            out.add(new Dest(l, "Pad at " + at.getX() + ", " + at.getZ(), at, false));
        }
        for (Dest s : stops(sv)) if (dist(s.pos(), origin) >= 30) out.add(s);
        out.sort(Comparator.comparingDouble(x -> dist(x.pos(), origin)));
        return out;
    }

    /** open airfields and harbours, each at its counter */
    static List<Dest> stops(MinecraftServer sv) {
        List<Dest> out = new ArrayList<>();
        for (ShipData.Stop s : ShipData.get(sv).stops) {
            if (!(s.kind.equals("airfield") && Airports.flies(sv, s) || s.kind.equals("harbour"))) continue;
            BlockPos at = s.counter == Long.MIN_VALUE ? s.at() : BlockPos.of(s.counter);
            out.add(new Dest(s.pos, s.name + (s.kind.equals("airfield") ? " (airfield)" : " (harbour)"), at, true));
        }
        return out;
    }

    static Dest stopNear(ServerPlayer p) {
        Dest best = null;
        for (Dest s : stops(p.server))
            if (dist(s.pos(), p.blockPosition()) <= CALL_RANGE && (best == null || s.pos().distSqr(p.blockPosition()) < best.pos().distSqr(p.blockPosition()))) best = s;
        return best;
    }

    static boolean isStop(MinecraftServer sv, BlockPos at) { return stops(sv).stream().anyMatch(s -> s.pos().equals(at)); }

    /** blocks your own helicopter flies for a booking: to the pickup, then on; only the second part once it waits there */
    static double pilotLeg(MinecraftServer sv, FlightData.Heli h, BlockPos pickup, BlockPos dest) {
        Trip t = of(h.id);
        if (t != null) return dist(t.pickup, dest);
        Helicopter e = Heli.entity(sv, h);
        return dist(e != null ? e.blockPosition() : BlockPos.of(h.home), pickup) + dist(pickup, dest);
    }

    static String cannotFly(ServerPlayer p) {
        if (!Heli.on()) return "Helicopters are switched off on this server.";
        if (p.level() != p.server.overworld()) return "Helicopters only fly in the overworld.";
        if (Hooks.isWanted.is(p)) return "You are wanted: no flights while the police are after you.";
        if (Travel.inFight(p)) return "You are in a fight: wait until it is over.";
        if (Travel.travelling(p.getUUID())) return "You are already travelling.";
        return null;
    }

    // ------------------------------------------------------------------ booking
    private static String openFare(ServerPlayer p, Trip t, String company, long amount, String label) {
        Heli.Paid paid = Heli.pay(p, company, amount, label);
        if (paid.error() != null) return paid.error();
        FlightData d = FlightData.get(p.server);
        int id = d.nextFare++;
        d.fares.put(id, new FlightData.Fare(id, p.getUUID(), paid.biz(), amount, label, t.heli, t.from == null ? 0 : t.from.asLong(), new ArrayList<>(t.riders)));
        d.setDirty();
        t.fare = id;
        return null;
    }

    static Outcome charter(ServerPlayer p, BlockPos pickup, Dest dest) {
        String no = cannotFly(p);
        if (no != null) return Outcome.no(no);
        if (dest == null) return Outcome.no("That destination is gone.");
        if (booked(p.getUUID()) != null) return Outcome.no("You already have a flight booked.");
        if (!isStop(p.server, pickup) && Heli.padBusy(p.server, pickup, -1)) return Outcome.no("The pad is taken.");
        if (dist(p.blockPosition(), pickup) > CALL_RANGE) return Outcome.no("Stand within " + CALL_RANGE + " blocks of where it picks you up.");
        if (!dest.stop() && Heli.padBusy(p.server, dest.pos(), -1)) return Outcome.no("The pad you are flying to is taken.");
        Trip t = new Trip();
        t.booker = p.getUUID(); t.dest = dest; t.pickup = pickup; t.from = pickup;
        String err = openFare(p, t, "", charterPrice(dist(pickup, dest.pos())), "Charter flight to " + dest.name());
        if (err != null) return Outcome.no(err);
        come(p, t, null);
        return Outcome.yes("A helicopter is on its way. Get in when it lands.");
    }

    static final int FRIEND = 16;

    /** the booker's one button: this player may get into the booked helicopter too */
    static Outcome invite(ServerPlayer p, UUID friend) {
        Trip t = booked(p.getUUID());
        if (t == null || t.air() || t.phase == Phase.LEAVE) return Outcome.no("You have no flight waiting to take off.");
        ServerPlayer f = player(p.server, friend);
        if (f == null || f == p || f.level() != p.level() || f.distanceTo(p) > FRIEND) return Outcome.no("Your friend has to stand next to you.");
        if (!t.guests.add(friend)) return Outcome.no("Already asked.");
        Heli.say(f, p.getGameProfile().getName() + " asked you along on a flight. Get into the helicopter before they do.", net.minecraft.ChatFormatting.GREEN);
        return Outcome.yes(f.getGameProfile().getName() + " may get in. Wait for them before you board: it leaves 6 seconds after you.");
    }

    /** your own helicopter and hired pilot: come here (dest null), drop it off, or take me to dest */
    static Outcome pilot(ServerPlayer p, FlightData.Heli h, BlockPos pickup, Dest dest, boolean dropOff) {
        String no = cannotFly(p);
        if (no != null) return Outcome.no(no);
        MinecraftServer sv = p.server;
        FlightData d = FlightData.get(sv);
        if (!d.pilots.contains(Heli.account(h))) return Outcome.no("Hire a pilot first.");
        if (h.state.equals(FlightData.WRECKED)) return Outcome.no("It is wrecked: recover it at a terminal.");
        Trip t = of(h.id);
        if (t != null) {
            if (dest == null || t.phase != Phase.BOARD || t.dest != null || !t.booker.equals(p.getUUID())) return Outcome.no("That helicopter is already on a flight.");
            double far = dist(t.pickup, dest.pos());
            if (Heli.fuelOf(sv, h) < litres(far)) return Outcome.no("Not enough fuel: it needs " + (int) litres(far) + " litres.");
            if (!dest.stop() && Heli.padBusy(sv, dest.pos(), h.id)) return Outcome.no("The pad you are flying to is taken.");
            String err = openFare(p, t, h.biz, pilotPrice(far), "Pilot flight to " + dest.name());
            if (err != null) return Outcome.no(err);
            t.dest = dest; t.t = 0; t.ferry = 0;
            return Outcome.yes("The pilot will take off when you are aboard.");
        }
        if (booked(p.getUUID()) != null) return Outcome.no("You already have a flight booked.");
        if (dist(p.blockPosition(), pickup) > CALL_RANGE) return Outcome.no("Stand within " + CALL_RANGE + " blocks of the pad.");
        if (Heli.padBusy(sv, pickup, h.id)) return Outcome.no("The pad is taken.");
        Helicopter e = Heli.entity(sv, h);
        if (Heli.doomed(e)) return Outcome.no("It is on fire.");
        if (Heli.aloft(e)) return Outcome.no(Heli.ALOFT);
        if (e != null && Heli.inUse(e, h)) return Outcome.no("Someone is sitting in it.");
        if (e != null) Heli.read(h, e);
        BlockPos was = e != null ? e.blockPosition() : BlockPos.of(h.home);
        if (dest == null && e != null && was.distSqr(pickup) < 36) return Outcome.no("It is already on this pad.");
        double far = dest == null ? dist(was, pickup) : pilotLeg(sv, h, pickup, dest.pos());
        if (h.fuel < litres(far)) return Outcome.no("Not enough fuel: it needs " + (int) litres(far) + " litres. Refuel at a terminal.");
        if (dest != null && !dest.stop() && Heli.padBusy(sv, dest.pos(), h.id)) return Outcome.no("The pad you are flying to is taken.");
        t = new Trip();
        t.heli = h.id; t.booker = p.getUUID(); t.dest = dest; t.pickup = pickup; t.dropOff = dropOff;
        t.from = h.state.equals(FlightData.OUT) ? was : BlockPos.of(h.home);
        String err = openFare(p, t, h.biz, pilotPrice(far), dest == null ? "Pilot call-out" : "Pilot flight to " + dest.name());
        if (err != null) return Outcome.no(err);
        t.ferry = dest != null && !(e != null && was.distSqr(pickup) < 36) && t.from.distSqr(pickup) >= 36 ? pilotPrice(dist(was, pickup)) : 0;
        h.home = t.from.asLong();
        h.fuel = Math.max(1, h.fuel - litres(dist(was, pickup)));
        if (e != null) e.ejectPassengers();   // only strangers can still be in it
        come(p, t, h);
        return Outcome.yes(dropOff ? "The pilot is bringing it to the pad." : "The pilot is on the way to the pad.");
    }

    /** puts the helicopter in the air a way off and lets it fly in */
    private static void come(ServerPlayer p, Trip t, FlightData.Heli h) {
        MinecraftServer sv = p.server;
        ServerLevel ow = sv.overworld();
        BlockPos towards = t.dest != null ? t.dest.pos() : p.blockPosition();
        double dx = towards.getX() - t.pickup.getX(), dz = towards.getZ() - t.pickup.getZ(), n = Math.hypot(dx, dz);
        if (n < 1) { dx = 1; dz = 0; n = 1; }
        int lead = LEAD;
        BlockPos start;
        do {
            start = t.pickup.offset((int) (dx / n * lead), 25, (int) (dz / n * lead));
            lead -= 20;
        } while (lead >= 0 && !ChunkGate.hasChunk(ow, start.getX() >> 4, start.getZ() >> 4));
        start = start.atY(Math.max(start.getY(), ow.getHeight(Heightmap.Types.MOTION_BLOCKING, start.getX(), start.getZ()) + 12));
        TRIPS.add(t);
        Helicopter e;
        if (h == null) {
            e = Heli.create(ow, start);
            e.addTag(Heli.CHARTER);
            t.ent = e.getUUID();
            ow.addFreshEntity(e);
            e.setFuel(Heli.TANK);
        } else if ((e = Heli.entity(sv, h)) != null && e.blockPosition().distSqr(t.pickup) < 36) {
            // it already stands on this pad: the pilot just climbs in
            FlightData d = FlightData.get(sv);
            h.state = FlightData.FLYING; d.setDirty();
            t.ent = e.getUUID();
            start = e.blockPosition();
            t.phase = Phase.BOARD;
        } else {
            FlightData d = FlightData.get(sv);
            Heli.discard(sv, d, h);   // the new entity's id is not known to the trip yet
            e = Heli.create(ow, start);
            e.addTag(Heli.REG);
            e.getPersistentData().putInt("indc_heli", h.id);
            e.getPersistentData().putInt("indc_gen", h.gen);
            e.setHealth(h.health); e.setFuel(h.fuel); e.setDmg(h.damage);
            h.entity = e.getUUID(); h.state = FlightData.FLYING; d.setDirty();
            t.ent = e.getUUID();
            ow.addFreshEntity(e);
        }
        e.setScripted(true);
        Entity npc = Hooks.spawnNpc.spawn(ow, start, "charter_air", "pilot");
        if (npc != null) {
            npc.addTag(Heli.PILOT_TAG);
            t.pilot = npc.getUUID();
            if (npc instanceof net.minecraft.world.entity.Mob m) { m.setNoAi(true); m.setInvulnerable(true); m.setPersistenceRequired(); }
            npc.startRiding(e, true);
        }
        t.land = t.phase == Phase.BOARD ? e.blockPosition() : landing(ow, t.pickup, h == null && isStop(sv, t.pickup), e);
        t.goal = Vec3.atBottomCenterOf(t.land);
    }

    /** the pad itself when its air is clear; else (or for a counter) the nearest flat open ground with no vehicle or other booking on it */
    static BlockPos landing(ServerLevel ow, BlockPos want, boolean counter, Entity self) {
        ow.getChunk(want.getX() >> 4, want.getZ() >> 4);
        if (!counter && open(ow, want, 1)) return want;
        for (int room : counter ? new int[]{5, 3} : new int[]{3})
            for (int r = counter ? 8 : 4; r <= (room == 5 ? 64 : 40); r += 4)
                for (int dx = -r; dx <= r; dx += 4) for (int dz = -r; dz <= r; dz += 4) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = want.getX() + dx, z = want.getZ() + dz;
                    BlockPos p = new BlockPos(x, ow.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
                    if (room == 5 && Math.abs(p.getY() - want.getY()) > 4) continue;
                    if (open(ow, p, room) && !ow.getBlockState(p.below()).getFluidState().isSource() && !crowded(ow, p, self)) return p;
                }
        return safeNear(ow, want, 16);
    }

    /** a parked vehicle (planes are long) or another helicopter's landing spot too near to set down here */
    static boolean crowded(ServerLevel ow, BlockPos p, Entity self) {
        double x = p.getX() + .5, z = p.getZ() + .5;
        for (var v : ow.getEntitiesOfClass(VehicleBase.class, new AABB(p).inflate(16, 8, 16), v -> v != self && !v.isRemoved()))
            if (Math.hypot(v.getX() - x, v.getZ() - z) < (v instanceof Fighter ? 16 : 8)) return true;
        for (Trip o : TRIPS)
            if (o.land != null && (self == null || !self.getUUID().equals(o.ent)) && Math.hypot(o.land.getX() + .5 - x, o.land.getZ() + .5 - z) < 8) return true;
        return false;
    }

    private static BlockPos safeNear(ServerLevel ow, BlockPos want, int r) {
        BlockPos at = DropSpots.groundNear(ow, want, r);
        return open(ow, at, 0) || !at.equals(want) ? at : want.atY(ow.getHeight(Heightmap.Types.MOTION_BLOCKING, want.getX(), want.getZ()));
    }

    private static boolean open(ServerLevel ow, BlockPos p, int r) {
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (!ow.getBlockState(p.offset(x, -1, z)).blocksMotion()) return false;
            for (int y = 0; y <= 6; y++) if (ow.getBlockState(p.offset(x, y, z)).blocksMotion()) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ flying
    private static int clear(ServerLevel ow, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        return ChunkGate.hasChunk(ow, bx >> 4, bz >> 4) ? ow.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) : ow.getMinBuildHeight();
    }

    /** one tick towards the goal: climb, cross, then straight down. true when standing on it */
    static boolean step(ServerLevel ow, Entity e, Vec3 g) {
        double dx = g.x - e.getX(), dz = g.z - e.getZ(), h = Math.hypot(dx, dz), x = e.getX(), y = e.getY(), z = e.getZ();
        float yaw = e.getYRot();
        if (h > 0.6) {
            double ux = dx / h, uz = dz / h;
            int top = clear(ow, x, z);
            for (int a = 4; a <= 20 && a < h - 4; a += 4) top = Math.max(top, clear(ow, x + ux * a, z + uz * a));
            double want = Math.max(top + 8, g.y + 10);
            double sp = y < want - 3 ? 0.08 : Math.min(SPEED, h * 0.06 + 0.08);
            x += ux * sp; z += uz * sp;
            y += Mth.clamp(want - y, -0.25, 0.4);
            float to = (float) (Mth.atan2(-ux, uz) * Mth.RAD_TO_DEG);
            yaw += Mth.clamp(Mth.wrapDegrees(to - yaw), -4f, 4f);
        } else {
            x = g.x; z = g.z;
            y += Mth.clamp(g.y - y, -Math.max(0.1, Math.min(0.3, (y - g.y) * 0.08)), 0.3);
        }
        e.setPos(x, y, z);
        e.setYRot(yaw);
        e.setDeltaMovement(Vec3.ZERO);
        e.hasImpulse = true;
        return h <= 0.6 && Math.abs(y - g.y) < 0.02;
    }

    private static List<ServerPlayer> aboard(Entity e) {
        List<ServerPlayer> out = new ArrayList<>();
        for (Entity r : e.getPassengers()) if (r instanceof ServerPlayer p && p.isAlive()) out.add(p);
        return out;
    }

    private static void off(Entity rider) { moving = true; try { rider.stopRiding(); } finally { moving = false; } }

    static void stepAside(Helicopter e, Vec3 ground, List<ServerPlayer> there) {
        for (ServerPlayer p : there) {
            if (p.isSpectator() || p.getVehicle() != null) continue;
            Vec3 to = e.beside(p, ground, true);
            if (to != null) p.teleportTo(to.x, to.y, to.z);
        }
    }

    private static void tell(MinecraftServer sv, Trip t, String s) {
        for (UUID u : t.riders.isEmpty() ? Set.of(t.booker) : t.riders) {
            ServerPlayer p = player(sv, u);
            if (p != null) p.displayClientMessage(Component.literal(s), true);
        }
    }

    static void onTick(ServerTickEvent.Post ev) {
        MinecraftServer sv = ev.getServer();
        if (sv.getTickCount() % 200 == 31) Heli.sweepSites(sv);
        if (sv.getTickCount() % 5 == 3) Heli.watchParked(sv);
        for (Trip t : new ArrayList<>(TRIPS)) {
            try { tick(sv, t); }
            catch (Exception ex) {
                net.indcomplex.IndComplex.LOG.error("[heli] flight failed", ex);
                fail(sv, t, "something went wrong", false);
            }
        }
    }

    static void tick(MinecraftServer sv, Trip t) {
        if (!TRIPS.contains(t)) return;
        ServerLevel ow = sv.overworld();
        if (!Heli.on()) { fail(sv, t, "helicopters were switched off", false); return; }
        Entity found = ow.getEntity(t.ent);
        if (found instanceof Helicopter e0 && (e0.burning() || e0.health() <= 0)) { fail(sv, t, "the helicopter was shot down", true); return; }
        if (!(found instanceof Helicopter e) || e.isRemoved()) {
            if (++t.lost > 100) fail(sv, t, "the helicopter was lost", false);
            return;
        }
        t.lost = 0;
        e.setScripted(true);
        if (t.heli < 0) e.setFuel(Heli.TANK);
        t.t++;
        ServerPlayer booker = player(sv, t.booker);
        List<ServerPlayer> ps = aboard(e);
        if (t.air() && !t.riders.isEmpty()) {
            if (ps.isEmpty()) { fail(sv, t, "nobody was left aboard", false); return; }
            t.riders.retainAll(ps.stream().map(Entity::getUUID).toList());
        }
        if ((t.phase == Phase.APPROACH || t.phase == Phase.ARRIVE) && t.goal.distanceToSqr(e.position()) < 9)
            stepAside(e, t.goal, ow.getEntitiesOfClass(ServerPlayer.class, new net.minecraft.world.phys.AABB(t.goal, t.goal).inflate(1.9, 0.5, 1.9).expandTowards(0, 2, 0)));
        switch (t.phase) {
            case APPROACH -> {
                if (step(ow, e, t.goal)) {
                    if (t.dropOff) { deliver(sv, t); park(sv, t, e, "Your helicopter is on the pad. It is yours to fly."); return; }
                    if (t.dest == null) deliver(sv, t);   // the call-out is done; the flight from here is paid on its own
                    t.phase = Phase.BOARD; t.t = 0;
                    tell(sv, t, "The helicopter has landed. Get in.");
                } else if (t.t > 2400) fail(sv, t, "it could not reach the pad", false);
            }
            case BOARD -> {
                if (booker == null) { keepCallOut(sv, t); fail(sv, t, "you left", false); return; }
                boolean in = booker.getVehicle() == e;
                if (in && t.dest != null) {
                    t.ready++;
                    if (t.ready % 20 == 0) tell(sv, t, "Taking off in " + Math.max(0, 6 - t.ready / 20) + " s");
                    if (t.ready >= 120) depart(sv, t, e, ps);
                } else {
                    t.ready = 0;
                    if (in && t.t % 60 == 0) tell(sv, t, "Pick where to fly: open the terminal, the tablet or /indc heli");
                    if (t.t > WAIT) {
                        if (t.heli >= 0 && t.dest == null && !in) park(sv, t, e, "The pilot has gone. Your helicopter stays on the pad.");
                        else if (!in) { keepCallOut(sv, t); fail(sv, t, "you did not get in", false); }
                        else park(sv, t, e, "The pilot has gone. Your helicopter stays on the pad.");
                    }
                }
            }
            case DEPART -> {
                if (step(ow, e, t.goal) || far(t) && Math.hypot(e.getX() - t.goal.x, e.getZ() - t.goal.z) < 3) {
                    if (far(t)) { t.phase = Phase.CRUISE; t.t = 0; }
                    else { t.phase = Phase.ARRIVE; t.t = 0; }
                }
            }
            case CRUISE -> {
                int dur = Flights.duration(dist(t.pickup, t.dest.pos()));
                if (t.t % 20 == 1) tell(sv, t, "Cruising to " + t.dest.name() + ", " + Math.max(1, (dur - t.t) / 20 + 1) + " s to go");
                if (t.t == Math.max(1, dur - 20)) for (ServerPlayer p : ps) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
                if (t.t >= dur) jump(sv, t, e, ps);
            }
            case ARRIVE -> {
                // the vehicles round a far airfield load after the spot was picked: looked at again on the way in
                if (t.dest.stop() && t.t % 20 == 10 && crowded(ow, t.land, e)) { t.land = landing(ow, t.dest.pos(), true, e); t.goal = Vec3.atBottomCenterOf(t.land); }
                if (step(ow, e, t.goal)) {
                    deliver(sv, t);
                    t.phase = Phase.UNLOAD; t.t = 0;
                    tell(sv, t, "You have arrived at " + t.dest.name() + ".");
                    t.from = t.land; t.riders.clear();   // they are there: nothing sends them back
                } else if (t.t > 3600) fail(sv, t, "it could not land", false);
            }
            case UNLOAD -> {
                if (t.t >= 100 || t.t > 20 && ps.isEmpty()) {
                    if (t.heli >= 0) park(sv, t, e, "The pilot has left. Your helicopter is here.");
                    else {
                        for (ServerPlayer p : ps) off(p);
                        t.phase = Phase.LEAVE; t.t = 0;
                        t.goal = e.position().add(80, 30, 0);
                    }
                }
            }
            case LEAVE -> {
                for (ServerPlayer p : ps) off(p);
                step(ow, e, t.goal);
                if (t.t > 200) end(sv, t, e);
            }
        }
    }

    private static boolean far(Trip t) { return t.dest != null && dist(t.pickup, t.dest.pos()) >= FAR; }

    private static void depart(MinecraftServer sv, Trip t, Helicopter e, List<ServerPlayer> ps) {
        ServerLevel ow = sv.overworld();
        double far = dist(t.pickup, t.dest.pos());
        t.riders.clear();
        for (ServerPlayer p : ps) t.riders.add(p.getUUID());
        FlightData d = FlightData.get(sv);
        if (t.heli >= 0) {
            FlightData.Heli h = d.helis.get(t.heli);
            h.state = FlightData.FLYING; h.fuel = Math.max(1, e.fuel() - litres(far)); h.home = t.pickup.asLong();
            e.setFuel(h.fuel);
        }
        t.from = t.pickup;
        FlightData.Fare f = d.fares.get(t.fare);
        if (f != null) d.fares.put(f.id(), new FlightData.Fare(f.id(), f.payer(), f.biz(), f.amount(), f.label(), f.heli(), t.from.asLong(), new ArrayList<>(t.riders)));
        d.setDirty();
        t.phase = Phase.DEPART; t.t = 0;
        BlockPos to = t.dest.pos();
        if (far >= FAR) {
            double ux = (to.getX() - t.pickup.getX()) / far, uz = (to.getZ() - t.pickup.getZ()) / far;
            t.goal = e.position().add(ux * HOP, 20, uz * HOP);
            t.land = null;
        } else {
            t.land = landing(ow, to, t.dest.stop(), e);
            t.goal = Vec3.atBottomCenterOf(t.land);
        }
    }

    /** skips the middle: helicopter and riders are moved to a short way off the destination */
    private static void jump(MinecraftServer sv, Trip t, Helicopter e, List<ServerPlayer> ps) {
        ServerLevel ow = sv.overworld();
        BlockPos to = t.dest.pos();
        double far = dist(t.pickup, to), ux = (to.getX() - t.pickup.getX()) / far, uz = (to.getZ() - t.pickup.getZ()) / far;
        int x = to.getX() - (int) (ux * HOP), z = to.getZ() - (int) (uz * HOP);
        ow.getChunk(x >> 4, z >> 4);
        double y = Math.max(ow.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), to.getY()) + 25;
        t.land = landing(ow, to, t.dest.stop(), e);
        List<Entity> seats = new ArrayList<>(e.getPassengers());
        for (Entity r : seats) off(r);
        e.moveTo(x + .5, y, z + .5, e.getYRot(), 0);
        for (Entity r : seats) {
            if (r instanceof ServerPlayer p) p.teleportTo(ow, x + .5, y, z + .5, p.getYRot(), 0f);
            else r.moveTo(x + .5, y, z + .5);
            moving = true;   // putting them back is not boarding
            try { r.startRiding(e, true); } finally { moving = false; }
        }
        t.goal = Vec3.atBottomCenterOf(t.land);
        t.phase = Phase.ARRIVE; t.t = 0;
    }

    private static void deliver(MinecraftServer sv, Trip t) {
        FlightData d = FlightData.get(sv);
        if (d.fares.remove(t.fare) != null) d.setDirty();
        t.fare = 0;
    }

    private static void dropPilot(MinecraftServer sv, Trip t) {
        Entity npc = t.pilot == null ? null : sv.overworld().getEntity(t.pilot);
        if (npc != null) { off(npc); npc.discard(); }
        t.pilot = null;
    }

    /** your own helicopter stays where it stands */
    private static void park(MinecraftServer sv, Trip t, Helicopter e, String say) {
        TRIPS.remove(t);
        dropPilot(sv, t);
        e.setScripted(false);
        for (ServerPlayer p : aboard(e)) off(p);
        FlightData d = FlightData.get(sv);
        FlightData.Heli h = d.helis.get(t.heli);
        if (h != null) {
            Heli.read(h, e);
            h.state = FlightData.OUT;
            h.home = e.blockPosition().asLong();
            if (t.land != null && t.land.distSqr(e.blockPosition()) < 4) h.home = t.land.asLong();
            d.setDirty();
        }
        deliver(sv, t);
        ServerPlayer p = player(sv, t.booker);
        if (p != null) Heli.say(p, say, ChatFormatting.GREEN);
    }

    private static void end(MinecraftServer sv, Trip t, Entity e) {
        TRIPS.remove(t);
        dropPilot(sv, t);
        e.ejectPassengers();
        e.discard();
    }

    /** pays one fare back, once: the record goes first */
    static boolean refund(MinecraftServer sv, int fare, String why) {
        FlightData d = FlightData.get(sv);
        FlightData.Fare f = d.fares.remove(fare);
        if (f == null) return false;
        d.setDirty();
        Heli.giveBack(sv, f.payer(), f.biz(), f.amount(), "Refund: " + f.label());
        String line = f.label() + " was cancelled (" + why + "): " + Money.fmt(f.amount()) + " went back.";
        ServerPlayer p = player(sv, f.payer());
        if (p != null) Heli.say(p, line, ChatFormatting.YELLOW);
        else d.note(f.payer(), line);
        return true;
    }

    /** the booker calls it off before take-off: what is not used up yet goes back */
    static Outcome cancel(ServerPlayer p) {
        Trip t = booked(p.getUUID());
        if (t == null || t.air()) return Outcome.no("You have no flight that can still be cancelled.");
        keepCallOut(p.server, t);
        fail(p.server, t, "you cancelled", false);
        return Outcome.yes("The flight is cancelled.");
    }

    private static void keepCallOut(MinecraftServer sv, Trip t) {
        if (t.ferry <= 0 || t.phase != Phase.BOARD) return;
        FlightData d = FlightData.get(sv);
        FlightData.Fare f = d.fares.get(t.fare);
        long kept = t.ferry;
        t.ferry = 0;
        if (f == null) return;
        if (f.amount() <= kept) { d.fares.remove(f.id()); t.fare = 0; }
        else d.fares.put(f.id(), new FlightData.Fare(f.id(), f.payer(), f.biz(), f.amount() - kept, f.label(), f.heli(), f.from(), f.riders()));
        d.setDirty();
    }

    /** ends a flight that does not arrive: money back, riders on the ground, your own helicopter back in the store */
    static void fail(MinecraftServer sv, Trip t, String why, boolean wrecked) {
        if (!TRIPS.remove(t)) return;
        ServerLevel ow = sv.overworld();
        if (!refund(sv, t.fare, why)) {
            ServerPlayer p = player(sv, t.booker);
            if (p != null) Heli.say(p, "The flight ended: " + why + ".", ChatFormatting.YELLOW);
        }
        Entity e = ow.getEntity(t.ent);
        Set<UUID> riders = new LinkedHashSet<>(t.riders);
        if (e != null) for (ServerPlayer p : aboard(e)) riders.add(p.getUUID());
        for (UUID u : riders) {
            ServerPlayer p = player(sv, u);
            if (p == null || !p.isAlive()) continue;
            off(p);
            if (t.air() || wrecked) setDown(ow, p, t.from);
        }
        dropPilot(sv, t);
        FlightData d = FlightData.get(sv);
        FlightData.Heli h = t.heli < 0 ? null : d.helis.get(t.heli);
        if (h != null && !wrecked && t.phase == Phase.BOARD && e instanceof Helicopter x && !x.isRemoved()) {
            // never took off: it stays where it stands
            Heli.read(h, x); x.setScripted(false);
            h.state = FlightData.OUT; h.home = x.blockPosition().asLong(); d.setDirty();
        } else if (h != null) {
            if (e instanceof Helicopter x && !x.isRemoved()) { Heli.read(h, x); x.setScripted(false); }
            h.state = wrecked || h.state.equals(FlightData.WRECKED) ? FlightData.WRECKED : FlightData.STORED;
            if (h.state.equals(FlightData.WRECKED)) { h.health = 0; h.gen++; h.entity = null; if (e != null) e.discard(); }
            else { h.home = t.from.asLong(); Heli.discard(sv, d, h); }
            d.setDirty();
        } else if (e != null) { e.ejectPassengers(); e.discard(); }
    }

    private static void setDown(ServerLevel ow, ServerPlayer p, BlockPos at) {
        ow.getChunk(at.getX() >> 4, at.getZ() >> 4);
        BlockPos to = safeNear(ow, at.offset(3, 0, 3), 14);
        p.teleportTo(ow, to.getX() + .5, to.getY(), to.getZ() + .5, p.getYRot(), 0f);
        p.resetFallDistance();
    }

    // ------------------------------------------------------------------ people coming and going
    static String mayNotBoard(ServerPlayer p, Helicopter e) {
        FlightData d = FlightData.get(p.server);
        FlightData.Heli h = e.getTags().contains(Heli.REG) ? d.helis.get(e.getPersistentData().getInt("indc_heli")) : null;
        if (h != null && Heli.controls(p, h)) return null;
        for (Trip t : TRIPS) {
            if (!e.getUUID().equals(t.ent)) continue;
            boolean theirs = p.getUUID().equals(t.booker) || t.guests.contains(p.getUUID()) || Business.canUse(p.getUUID(), t.booker) || !isStop(p.server, t.pickup) && Heli.mayUsePad(p, t.pickup);
            return theirs && t.phase != Phase.LEAVE ? null : "Someone else booked this flight.";
        }
        if (h == null || e.getFirstPassenger() instanceof ServerPlayer x && Heli.controls(x, h)) return null;
        return "That is someone else's helicopter.";
    }

    static void onMount(EntityMountEvent ev) {
        if (moving || !(ev.getEntityMounting() instanceof ServerPlayer p)) return;
        if (ev.isMounting()) {
            if (!(ev.getEntityBeingMounted() instanceof Helicopter e) || e.level().isClientSide) return;
            String no = mayNotBoard(p, e);
            if (no != null) { ev.setCanceled(true); p.displayClientMessage(Component.literal(no), true); }
            else if (e.getType() == Vehicles.HELI.get() && e.getPassengers().isEmpty() && !e.getPersistentData().hasUUID(Heli.FLEW))
                e.getPersistentData().putUUID(Heli.FLEW, p.getUUID());
            return;
        }
        if (!p.isAlive() || p.hasDisconnected()) return;
        for (Trip t : TRIPS)
            if (t.air() && ev.getEntityBeingMounted() != null && ev.getEntityBeingMounted().getUUID().equals(t.ent) && !ev.getEntityBeingMounted().isRemoved()
                    && ev.getEntityBeingMounted() instanceof Helicopter h && !h.burning()) {
                ev.setCanceled(true);
                p.displayClientMessage(Component.literal("You cannot get out in the air."), true);
                return;
            }
    }

    static void onLogout(PlayerEvent.PlayerLoggedOutEvent ev) {
        if (!(ev.getEntity() instanceof ServerPlayer p)) return;
        for (Trip t : new ArrayList<>(TRIPS)) {
            if (p.getVehicle() != null && p.getVehicle().getUUID().equals(t.ent)) {
                off(p);
                if (t.air()) {
                    t.riders.remove(p.getUUID());
                    p.moveTo(t.from.getX() + 3.5, t.from.getY(), t.from.getZ() + 3.5);
                    FlightData.get(p.server).ground.put(p.getUUID(), t.from.asLong());
                    FlightData.get(p.server).setDirty();
                    if (t.riders.isEmpty()) fail(p.server, t, "nobody was left aboard", false);
                }
            }
            if (t.booker.equals(p.getUUID()) && !t.air() && t.dest != null && t.phase != Phase.UNLOAD && t.phase != Phase.LEAVE) { keepCallOut(p.server, t); fail(p.server, t, "you left", false); }
        }
    }

    static void onLogin(PlayerEvent.PlayerLoggedInEvent ev) {
        if (!(ev.getEntity() instanceof ServerPlayer p)) return;
        FlightData d = FlightData.get(p.server);
        Long at = d.ground.remove(p.getUUID());
        if (at != null) { setDown(p.server.overworld(), p, BlockPos.of(at)); d.setDirty(); }
        String n = d.notes.remove(p.getUUID());
        if (n != null) { for (String line : n.split("\n")) Heli.say(p, line, ChatFormatting.YELLOW); d.setDirty(); }
    }

    /** after a stop or a crash nothing is in the air: every open fare goes back, flying helicopters are in the store */
    static void restore(MinecraftServer sv) {
        FlightData d = FlightData.get(sv);
        for (FlightData.Fare f : new ArrayList<>(d.fares.values())) {
            for (UUID u : f.riders()) if (f.from() != 0) d.ground.put(u, f.from());
            refund(sv, f.id(), "the server restarted");
        }
        for (FlightData.Heli h : d.helis.values()) if (h.state.equals(FlightData.FLYING)) { h.state = FlightData.STORED; h.gen++; h.entity = null; }
        d.setDirty();
    }

    static void onStarted(ServerStartedEvent ev) { TRIPS.clear(); restore(ev.getServer()); }
    static void onStopped(ServerStoppedEvent ev) { TRIPS.clear(); TEST.clear(); HeliMenu.SPOTS.clear(); PadJob.stopped(); }
}
