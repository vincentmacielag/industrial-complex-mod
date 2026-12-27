/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.airdef.AirTypes.Contact;
import net.indcomplex.airdef.AirTypes.Side;
import net.indcomplex.airdef.AirTypes.State;
import net.indcomplex.airdef.AirTypes.Unit;
import net.indcomplex.business.Business;
import net.indcomplex.command.Site;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.defense.TacticalMissileEntity;
import net.indcomplex.military.Gear;
import net.indcomplex.military.Mil;
import net.indcomplex.naval.ShipMissileEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.vehicles.JetMissile;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class AirContacts {
    private AirContacts() {}
    static final int PAIRS = 40, FRESH = 60;

    /** One flying thing of the overworld. */
    static final class Track {
        final Entity e; final boolean missile;
        UUID owner; Vec3 aim;          // missiles: who fired it and where it comes down, when known
        Track(Entity e, boolean missile) { this.e = e; this.missile = missile; }
        boolean gone() { return e.isRemoved() || e instanceof VehicleBase v && v.health() <= 0; }
    }
    /** A contact of one holder: by = radar -> game time it last saw it. */
    static final class Seen {
        Contact c; final Track t; final Map<Long, Long> by = new HashMap<>();
        /** rounds since the last hit; a crew that missed twice asks first. again = when it tries once more because nobody answered, 0 = not. */
        int shots; long again; boolean alarmed; long askAgain;
        boolean missed(long now) { return shots >= 2 && (again == 0 || now < again); }
        /** when a launcher could fire at it for the first time; 0 = not yet */
        long since;
        Seen(Track t) { this.t = t; }
    }
    static final class Ask { long rec, until; int entity; }
    /** Everything of one holder that is not saved. */
    static final class Net {
        final String holder;
        final Map<Integer, Seen> seen = new LinkedHashMap<>();
        List<Claim> land = List.of(); long landAt = Long.MIN_VALUE, lastAlarm = Long.MIN_VALUE;
        Ask ask;
        Net(String h) { holder = h; }

        /** The holder's land, looked up again every 5 seconds. */
        List<Claim> land(ServerLevel lv, boolean now) {
            long t = lv.getGameTime();
            if (!now && landAt != Long.MIN_VALUE && t - landAt < 100 && t >= landAt) return land;
            landAt = t;
            PropertyData d = PropertyData.get(lv);
            List<Claim> out = new ArrayList<>();
            for (var all : List.of(d.lots.values(), d.deeds, d.exts)) for (Claim c : all) if (c.owner != null && holder.equals(Site.holding(c))) out.add(c);
            return land = out;
        }
        double landDist(ServerLevel lv, double x, double z) {
            if (holder.startsWith("n:")) {
                double best = 1e9;
                for (AirDefData.Rec r : AirDefData.get(lv.getServer()).units.values()) {
                    if (!holder.equals(r.holder)) continue;
                    net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.of(r.pos);
                    best = Math.min(best, Math.hypot(bp.getX() - x, bp.getZ() - z));
                }
                return best;
            }
            double best = 1e9;
            for (Claim c : land(lv, false)) {
                double dx = Math.max(0, Math.max(c.x0 - x, x - c.x1 - 1)), dz = Math.max(0, Math.max(c.z0 - z, z - c.z1 - 1));
                best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
            }
            return best;
        }
    }

    static final Map<Integer, Track> TRACKED = new LinkedHashMap<>();
    static final Map<String, Net> NETS = new HashMap<>();
    private record Pair(long radar, int entity) {}
    private static final ArrayDeque<Pair> QUEUE = new ArrayDeque<>();

    static void clear() { TRACKED.clear(); NETS.clear(); QUEUE.clear(); }
    static Net net(String holder) { return NETS.computeIfAbsent(holder, Net::new); }

    static boolean missile(Entity e) { return e instanceof JetMissile || e instanceof TacticalMissileEntity || e instanceof ShipMissileEntity; }
    static void joined(Entity e) {
        if (!(e.level() instanceof ServerLevel lv) || lv != lv.getServer().overworld()) return;
        boolean m = missile(e);
        if (m || Gear.isAircraft(e) || e instanceof net.indcomplex.aviation.CivilPlane || e instanceof net.indcomplex.law.PoliceHeli) TRACKED.put(e.getId(), new Track(e, m));
    }
    static void left(Entity e) {
        Track t = TRACKED.get(e.getId());
        if (t == null || t.e != e) return;
        TRACKED.remove(e.getId());
        if (e.getRemovalReason() != null && e.getRemovalReason().shouldDestroy()) for (Net n : NETS.values()) n.seen.remove(e.getId());
    }

    // ------------------------------------------------------------------ the sweep
    static void tick(ServerLevel lv, AirDefData d) {
        long now = lv.getGameTime();
        for (int i = 0; i < PAIRS && !QUEUE.isEmpty(); i++) {
            Pair p = QUEUE.poll();
            AirDefData.Rec r = d.units.get(p.radar);
            Track t = TRACKED.get(p.entity);
            if (r != null && t != null && !t.gone() && looks(r) && sees(lv, r, t.e)) note(lv, r, t);
        }
        if (now % AirDef.SWEEP_TICKS != 0) return;
        for (Net n : NETS.values()) n.seen.values().removeIf(s -> s.t.gone() || now - s.c.seen() > AirDef.LOST_TICKS);
        if (!QUEUE.isEmpty() || TRACKED.isEmpty() || !AirDef.on()) return;
        TRACKED.values().removeIf(t -> t.e.isRemoved());
        for (AirDefData.Rec r : d.units.values()) if (looks(r)) for (Track t : TRACKED.values()) if (reaches(r, t.e)) QUEUE.add(new Pair(r.pos, t.e.getId()));
    }

    /** Radars that work, and SAM launchers, which look for themselves close by. */
    static boolean looks(AirDefData.Rec r) {
        if (r.holder.isEmpty() || r.state == State.ASLEEP) return false;
        return r.unit == Unit.SAM || r.unit.radar() && r.state == State.READY;
    }
    static double hard(Entity e) { return e.getTags().contains("indcomplex_stealth") ? AirDef.STEALTH : 1; }
    static double hard(AirDefData.Rec r, Entity e) {
        return e.getTags().contains("indcomplex_stealth") ? (r.unit.eastern() ? AirDef.STOLB_STEALTH : AirDef.STEALTH) : 1;
    }
    static boolean parked(Entity e) { return !missile(e) && e.onGround() && e.getDeltaMovement().lengthSqr() < 0.0004; }

    static int range(Unit u) { return switch (u) { case DISH -> AirDef.DISH_RANGE; case ARRAY -> AirDef.ARRAY_RANGE; case STATION -> RadarStation.RANGE; case STOLB_RADAR -> AirDef.STOLB_RADAR_RANGE; default -> AirDef.SAM_RANGE; }; }
    /** Range and sector only. Eastern Stolb radar has shorter range, narrower sector, weaker stealth detection and poor low-altitude range. */
    static boolean reaches(AirDefData.Rec r, Entity e) {
        Vec3 eye = AirDefServer.live(r).eye(r);
        double range = range(r.unit) * hard(r, e);
        if (r.unit == Unit.STOLB_RADAR && e.getY() - eye.y < AirDef.STOLB_LOW_ALT) range *= AirDef.STOLB_LOW_MUL;
        if (e.position().distanceToSqr(eye) > range * range) return false;
        float half = AirTypes.half(r.unit, r.half);
        if (Float.isNaN(half)) return true;
        float to = (float) (Mth.atan2(eye.x - e.getX(), e.getZ() - eye.z) * Mth.RAD_TO_DEG);
        return Math.abs(Mth.wrapDegrees(to - AirDefServer.live(r).facing(r))) <= half;
    }
    /** An array-like radar whose range covers it but that looks another way. */
    static boolean aside(AirDefData.Rec r, Entity e) {
        if (Float.isNaN(AirTypes.half(r.unit, r.half))) return false;
        Vec3 eye = AirDefServer.live(r).eye(r);
        double range = range(r.unit) * hard(r, e);
        if (r.unit == Unit.STOLB_RADAR && e.getY() - eye.y < AirDef.STOLB_LOW_ALT) range *= AirDef.STOLB_LOW_MUL;
        return e.position().distanceToSqr(eye) <= range * range && !reaches(r, e);
    }
    static boolean sees(ServerLevel lv, AirDefData.Rec r, Entity e) {
        return !parked(e) && reaches(r, e) && clear(lv, AirDefServer.live(r).eye(r), e.getBoundingBox().getCenter());
    }
    /** Ground between the two, a look every 16 blocks. Land that is not loaded counts as clear. */
    static boolean clear(ServerLevel lv, Vec3 a, Vec3 b) {
        double len = Math.hypot(b.x - a.x, b.z - a.z);
        for (double s = 16; s < len - 4; s += 16) {
            Vec3 p = a.lerp(b, s / len);
            int x = Mth.floor(p.x), z = Mth.floor(p.z);
            if (ChunkGate.hasBlock(lv, x, z) && lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) > p.y) return false;
        }
        return true;
    }

    /** This radar has just seen it. */
    static void note(ServerLevel lv, AirDefData.Rec r, Track t) {
        Net n = net(r.holder);
        Side side = side(lv, n, t);
        Seen s = n.seen.get(t.e.getId());
        if (s == null || s.t != t) {
            if (n.seen.size() >= AirDef.MAX_CONTACTS) {   // full: a threat pushes out something harmless
                Integer out = threat(side) ? n.seen.entrySet().stream().filter(x -> !threat(x.getValue().c.side())).map(Map.Entry::getKey).findFirst().orElse(null) : null;
                if (out == null) return;
                n.seen.remove(out);
            }
            s = new Seen(t);
            n.seen.put(t.e.getId(), s);
        }
        long now = lv.getGameTime();
        s.by.put(r.pos, now);
        Vec3 v = t.e.getDeltaMovement();
        float head = v.horizontalDistanceSqr() > 1e-4 ? (float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG) : t.e.getYRot();
        s.c = new Contact(t.e.getId(), name(t.e), side, t.e.getX(), t.e.getY(), t.e.getZ(), head, (float) v.length(), now);
        if (threat(side) && !s.alarmed) { s.alarmed = true; AirDefServer.alarm(lv, n, s); }
    }
    static boolean threat(Side s) { return s == Side.ENEMY || s == Side.MISSILE; }
    static String name(Entity e) { return e.getType().getDescription().getString(); }

    // ------------------------------------------------------------------ whose side
    /** First match wins. When in doubt it is something that is never shot by itself. */
    static Side side(ServerLevel lv, Net n, Track t) {
        Entity e = t.e;
        if (n.holder.startsWith("n:")) return nationSide(lv, n, t, n.holder.substring(2));
        if (t.missile) {
            source(t);
            if (friend(lv, n, t.owner, "")) return Side.FRIEND;
            return coming(lv, n, t) ? Side.MISSILE : Side.OTHER;
        }
        if (e instanceof net.indcomplex.aviation.CivilPlane || e instanceof net.indcomplex.law.PoliceHeli || e.getTags().contains("indc_charter")
                || e.getTags().contains("indc_ship")) return Side.CIVIL;   // the freight helicopter of the Ship page
        boolean manned = false, ours = false;
        for (Entity p : e.getIndirectPassengers()) {
            if (p instanceof Player who) { manned = true; ours |= friend(lv, n, who.getUUID(), who.getGameProfile().getName()); }
            else if (p instanceof net.minecraft.world.entity.LivingEntity && !hostile(lv, n, p)) return Side.CIVIL;
        }
        if (ours) return Side.FRIEND;
        if (manned) return Side.OTHER;
        CompoundTag own = e.getPersistentData();
        if (own.hasUUID(net.indcomplex.ship.heli.Heli.PLACER) && friend(lv, n, own.getUUID(net.indcomplex.ship.heli.Heli.PLACER), "")) return Side.FRIEND;
        return hostile(lv, n, e) ? Side.ENEMY : Side.OTHER;
    }

    /** A raider, or armed forces of a nation that is hostile to an owner who is online now. */
    private static boolean hostile(ServerLevel lv, Net n, Entity e) {
        if (e.getTags().contains("indc_raider")) return true;
        String nation = e instanceof VehicleBase v && v.npcPatrol ? v.faction() : e instanceof net.indcomplex.factions.Soldier s && s.armed() ? s.nation() : "";
        if (nation == null || nation.isEmpty()) return false;
        for (Claim c : n.land(lv, false)) { ServerPlayer o = AirDefServer.online(lv.getServer(), c.owner); if (o != null) return Mil.hostile(o, nation); }
        return false;
    }

    /** Owner, land member, company member, guest of the place, or on the friends list. */
    static boolean friend(ServerLevel lv, Net n, UUID who, String name) {
        if (who == null) return false;
        if (n.holder.equals("p:" + who) || n.holder.startsWith("c:") && Business.isMember(n.holder.substring(2), who)) return true;
        Set<UUID> hand = AirDefData.get(lv.getServer()).friends.get(n.holder);
        if (hand != null && hand.contains(who)) return true;
        for (Claim c : n.land(lv, false)) {
            if (c.isMember(who) || Business.canUse(who, c.owner)) return true;
            if (!name.isEmpty()) {
                Set<String> guests = net.indcomplex.fort.FortData.get(lv).guests.get(c.owner);
                if (guests != null) for (String g : guests) if (g.equalsIgnoreCase(name)) return true;
            }
        }
        return false;
    }

    /** Who fired it. */
    private static void source(Track t) {
        if (t.owner != null) return;
        if (t.e instanceof ShipMissileEntity s) t.owner = s.shooter;
        else if (t.e instanceof JetMissile j) t.owner = j.owner();
        else if (t.aim == null) {
            CompoundTag tag = t.e.saveWithoutId(new CompoundTag());
            t.aim = new Vec3(tag.getDouble("tx"), tag.getDouble("ty"), tag.getDouble("tz"));
            if (tag.hasUUID("owner")) t.owner = tag.getUUID("owner");
        }
    }

    /** Does it cross the holder's land within 10 seconds when it flies straight on, or is it aimed at it? */
    static boolean coming(ServerLevel lv, Net n, Track t) {
        Vec3 p = t.e.position(), v = t.e.getDeltaMovement();
        for (Claim c : n.land(lv, false)) {
            if (t.aim != null && c.contains(Mth.floor(t.aim.x), Mth.floor(t.aim.z))) return true;
            double from = 0, to = 200;
            double[] at = {p.x, p.z}, by = {v.x, v.z}, lo = {c.x0, c.z0}, hi = {c.x1 + 1, c.z1 + 1};
            for (int i = 0; i < 2; i++) {
                if (Math.abs(by[i]) < 1e-6) { if (at[i] < lo[i] || at[i] > hi[i]) to = -1; continue; }
                double a = (lo[i] - at[i]) / by[i], b = (hi[i] - at[i]) / by[i];
                from = Math.max(from, Math.min(a, b)); to = Math.min(to, Math.max(a, b));
            }
            if (from <= to) return true;
        }
        return false;
    }

    /** 043: IFF rules for nation-owned military & naval base air defense networks ("n:<nation>"). */
    private static Side nationSide(ServerLevel lv, Net n, Track t, String nat) {
        Entity e = t.e;
        if (t.missile) {
            if (e instanceof ShipMissileEntity sm && nat.equals(sm.faction)) return Side.FRIEND;
            source(t);
            if (t.owner != null) {
                ServerPlayer sp = AirDefServer.online(lv.getServer(), t.owner);
                if (sp != null && !Mil.hostile(sp, nat)) return Side.FRIEND;
            }
            return n.landDist(lv, e.getX(), e.getZ()) <= AirDef.ENGAGE_ZONE ? Side.MISSILE : Side.OTHER;
        }
        if (e instanceof net.indcomplex.aviation.CivilPlane || e instanceof net.indcomplex.law.PoliceHeli || e.getTags().contains("indc_charter")
                || e.getTags().contains("indc_ship")) return Side.CIVIL;
        for (Entity p : e.getIndirectPassengers()) {
            if (p instanceof ServerPlayer sp) return Mil.hostile(sp, nat) ? Side.ENEMY : Side.FRIEND;
            if (p instanceof Player) return Side.FRIEND;
        }
        if (e.getTags().contains("indc_raider")) return Side.ENEMY;
        if (e instanceof VehicleBase v && v.npcPatrol) {
            String f = v.faction();
            if (f == null || f.isEmpty() || nat.equals(f)) return Side.FRIEND;
            int myBloc = net.indcomplex.factions.Sides.bloc(nat), theirBloc = net.indcomplex.factions.Sides.bloc(f);
            if (myBloc != 0 && myBloc == theirBloc) return Side.FRIEND;
            return Side.ENEMY;
        }
        return Side.OTHER;
    }
}
