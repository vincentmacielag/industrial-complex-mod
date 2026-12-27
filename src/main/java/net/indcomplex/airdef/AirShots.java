/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.airdef.AirContacts.Net;
import net.indcomplex.airdef.AirContacts.Seen;
import net.indcomplex.airdef.AirContacts.Track;
import net.indcomplex.airdef.AirTypes.Mode;
import net.indcomplex.airdef.AirTypes.Side;
import net.indcomplex.airdef.AirTypes.State;
import net.indcomplex.airdef.AirTypes.Unit;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.military.Gear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class AirShots {
    private AirShots() {}

    static final class Shot {
        AirDefData.Rec from; String holder; int entity; UUID target, shooter; boolean hand;
        Vec3 pos, dir = new Vec3(0, 1, 0); int age; float damage; InterceptorEntity pic;
        /** waits = ordered, the box still turns: the round is in its tube and counted there. manned = a player was aboard when it was ordered. */
        boolean waits = true, manned; int turned;
    }
    /** A round announced to a pilot who may still turn away. */
    static final class Pending { AirDefData.Rec rec; int entity; UUID shooter; long until; }

    static final List<Shot> SHOTS = new ArrayList<>();
    static final List<Pending> PENDING = new ArrayList<>();
    static final String FIRED = "It turns to the target and fires.";
    private static final int TURN_MAX = 90;
    static void clear() { SHOTS.clear(); PENDING.clear(); }

    static String mayFire(ServerLevel lv, Net n, Entity target, ServerPlayer shooter, boolean byHand, boolean atHit) {
        if (!AirDef.on()) return AirDef.OFF_TEXT;
        Track t = target == null ? null : AirContacts.TRACKED.get(target.getId());
        if (t == null || t.e != target || t.gone()) return "It is gone.";
        Side side = AirContacts.side(lv, n, t);
        if (side == Side.FRIEND) return t.missile ? "That is a friendly missile." : "A friend is flying that.";
        if (side == Side.CIVIL) return "Civil aircraft are never fired at.";
        if (AirContacts.parked(target)) return "It is parked on the ground.";
        double off = n.landDist(lv, target.getX(), target.getZ());
        if (AirContacts.threat(side)) {
            if (!byHand && !atHit && off > AirDef.ENGAGE_ZONE) return "It is too far from your land.";
            return "";
        }
        if (t.missile) return "That missile is not coming at your land.";
        if (!byHand) return "Only you can decide that by hand.";
        if (shooter == null) return "Nobody is left to answer for that shot.";
        if (!lv.getServer().isPvpAllowed()) return "Players cannot hurt each other on this server.";
        for (Entity p : target.getIndirectPassengers()) if (p instanceof Player who && net.indcomplex.rules.Rules.isSpared(who)) return "The pilot has only just come back to life.";
        if (Hooks.protectedArea.is(lv, target.blockPosition())) return "It is over protected ground.";
        if (off > AirDef.PLAYER_ZONE) return "It is more than " + AirDef.PLAYER_ZONE + " blocks away from your land.";
        return "";
    }

    /** "" = this launcher can reach it now, by range and by what its radar sees. */
    static String reach(ServerLevel lv, AirDefData.Rec r, Seen s) {
        AirDefData d = AirDefData.get(lv.getServer());
        AirDefData.Rec radar = d.units.get(r.radar);
        boolean linked = radar != null && AirDefServer.works(radar) && radar.holder.equals(r.holder);
        long now = lv.getGameTime();
        boolean byRadar = linked && now - s.by.getOrDefault(radar.pos, -1000L) <= AirContacts.FRESH && AirContacts.reaches(radar, s.t.e),
                byEye = r.unit == Unit.SAM && now - s.by.getOrDefault(r.pos, -1000L) <= AirContacts.FRESH;
        if (r.unit == Unit.BATTERY && !linked) return "The battery has no working array radar or radar station.";
        if (r.unit == Unit.STOLB && !linked) return "The Stolb battery has no working Stolb radar.";
        if (!byRadar && !byEye && linked && AirContacts.aside(radar, s.t.e)) return "It is outside the sector " + AirDefServer.label(d, radar) + " looks at." + (radar.unit.arrayLike() ? " Press Turn at that radar and click toward it." : " A radar station cannot be turned.");
        if (!byRadar && !byEye) return "Its radar does not see that right now.";
        double hard = AirContacts.hard(r, s.t.e);
        double max = hard * (r.unit == Unit.STOLB ? AirDef.STOLB_RANGE : r.unit == Unit.BATTERY ? AirDef.BATTERY_RANGE : byRadar ? AirDef.SAM_LINKED_RANGE : AirDef.SAM_RANGE);
        double min = r.unit == Unit.STOLB ? AirDef.STOLB_MIN : r.unit == Unit.BATTERY ? AirDef.BATTERY_MIN : AirDef.SAM_MIN;
        double far = s.t.e.position().distanceTo(AirDefServer.live(r).eye(r));
        return far > max ? "It is out of range: " + Math.round(far) + " of " + Math.round(max) + " blocks." : far < min ? "It is too close to the launcher." : "";
    }

    // ------------------------------------------------------------------ Ask me and Automatic, once a second
    static void think(ServerLevel lv, AirDefData d) {
        long now = lv.getGameTime();
        for (Net n : AirContacts.NETS.values()) if (n.ask != null && (now > n.ask.until || !n.seen.containsKey(n.ask.entity))) {
            Seen s = n.seen.get(n.ask.entity);
            if (s != null) { s.askAgain = now + 600; if (s.shots >= 2) s.again = s.askAgain; }
            n.ask = null;
        }
        for (AirDefData.Rec r : d.units.values()) {
            if (r.unit.radar() || r.state == State.ASLEEP || r.holder.isEmpty() || AirDefServer.live(r).held || !AirDefServer.awake(lv, r)) continue;
            Net n = AirContacts.NETS.get(r.holder);
            if (n == null || n.seen.isEmpty()) continue;
            Seen best = null; double bd = 1e18;
            for (Seen s : n.seen.values()) {
                if (!AirContacts.threat(s.c.side()) || !reach(lv, r, s).isEmpty() || !mayFire(lv, n, s.t.e, null, false, false).isEmpty()) continue;
                double x = s.t.e.position().distanceTo(AirDefServer.live(r).eye(r)) - (s.t.missile ? 10000 : 0) + (r.mode == Mode.AUTO && s.missed(now) ? 1e6 : 0);   // what it keeps missing comes last
                if (x < bd) { bd = x; best = s; }
            }
            if (best == null) continue;
            if (best.since == 0) best.since = now;
            AirDefServer.aim(lv, r, best.t.e, false);
            if (r.state != State.READY || r.mode == Mode.HOLD || inAir(best.t.e)) continue;
            boolean crew = r.mode == Mode.AUTO && AirCrew.onDuty(lv, r);
            if (r.unit == Unit.STOLB && stolbInAir(r.holder) >= AirDef.STOLB_MAX_TARGETS) continue;
            int react = AirCrew.reaction(lv, r, best.t.missile);
            if (r.unit == Unit.STOLB) react = react * 3 / 2;   // Eastern Stolb: 1.5x slower reaction/lock
            if (crew && !best.missed(now)) { if (now - best.since >= react) {
                if (best.shots >= 2) { best.shots = 0; best.again = 0; }
                launch(lv, r, best.t.e, null, false);
            } }
            else if (n.ask == null && now >= best.askAgain) {
                AirContacts.Ask a = new AirContacts.Ask();
                a.rec = r.pos; a.entity = best.c.entity(); a.until = now + 200;
                n.ask = a;
                String line = AirDefServer.label(d, r) + ": " + (crew ? "missed twice. " : "") + best.c.name() + ", " + (best.t.missile ? "missile" : "enemy") + ", " + Math.round(best.t.e.position().distanceTo(AirDefServer.live(r).eye(r)))
                        + " blocks away. Fire? Answer at an air defense station within 10 seconds.";
                for (ServerPlayer p : AirDefServer.members(lv.getServer(), r.holder)) AirDefServer.say(p, line, false);
            }
        }
    }
    private static boolean inAir(Entity e) { for (Shot s : SHOTS) if (s.target.equals(e.getUUID())) return true; return false; }
    private static int stolbInAir(String holder) { int n = 0; for (Shot s : SHOTS) if (s.from.unit == Unit.STOLB && s.holder.equals(holder)) n++; return n; }

    // ------------------------------------------------------------------ launch
    static String launch(ServerLevel lv, AirDefData.Rec r, Entity target, ServerPlayer shooter, boolean hand) {
        if (SHOTS.size() >= AirDef.MAX_SHOTS) return "Too many missiles are in the air already.";
        if (r.rounds <= 0) return "It is empty.";
        AirDefServer.Live live = AirDefServer.live(r);
        if (live.held) return "It is turning to its target.";
        live.held = true;
        r.state = State.COOLING;
        Shot s = new Shot();
        s.from = r; s.holder = r.holder; s.entity = target.getId(); s.target = target.getUUID(); s.shooter = shooter == null ? null : shooter.getUUID(); s.hand = hand;
        s.damage = AirHits.damage(r.unit.longRange(), target);
        s.pos = live.eye(r);
        s.manned = manned(target);
        SHOTS.add(s);
        Seen seen = AirContacts.net(r.holder).seen.get(target.getId());
        if (seen != null) seen.shots++;
        AirDefServer.aim(lv, r, target, false);
        return "";
    }
    private static boolean manned(Entity e) { for (Entity p : e.getIndirectPassengers()) if (p instanceof Player) return true; return false; }

    /** One tick of a round that waits for its box. False = called back: it never left. */
    private static boolean leave(ServerLevel lv, AirDefData d, Shot s) {
        AirDefData.Rec r = s.from;
        Track t = AirContacts.TRACKED.get(s.entity);
        Net n = AirContacts.net(s.holder);
        Seen seen = n.seen.get(s.entity);
        ServerPlayer shooter = s.shooter == null ? null : AirDefServer.online(lv.getServer(), s.shooter);
        String why = d.units.get(r.pos) != r || !r.holder.equals(s.holder) ? "The launcher is gone." : !AirDefServer.awake(lv, r) ? "Nobody is near it: that launcher is asleep."
                : t == null || !t.e.getUUID().equals(s.target) || seen == null ? "It is gone." : !s.manned && manned(t.e) ? "Somebody has just got in." : r.rounds <= 0 ? "It is empty."
                : mayFire(lv, n, t.e, shooter, s.hand, false);
        if (why.isEmpty() && !s.hand && (r.mode != Mode.AUTO || !AirCrew.onDuty(lv, r))) why = "The crew has left its stations.";   // the launcher asks now
        if (why.isEmpty()) why = reach(lv, r, seen);
        AirDefServer.Live live = AirDefServer.live(r);
        if (!why.isEmpty()) {
            back(s);
            if (shooter != null) AirDefServer.say(shooter, "No shot. " + why, false);
            return false;
        }
        if (!AirDefServer.aimed(lv, r) && ++s.turned < TURN_MAX) { if (s.turned % 4 == 0) AirDefServer.aim(lv, r, t.e, false); return true; }
        s.waits = false;
        r.rounds--;
        live.held = false;
        live.ready = lv.getGameTime() + (r.unit == Unit.STOLB ? AirDef.STOLB_COOLDOWN : r.unit == Unit.BATTERY ? AirDef.BATTERY_COOLDOWN : AirDef.SAM_COOLDOWN);
        r.state = r.rounds <= 0 ? r.queued > 0 ? State.RELOADING : State.EMPTY : State.COOLING;
        d.setDirty();
        if (r.rounds <= 0) AirCrew.officer(lv, r.holder, "last" + r.pos, AirDefServer.label(d, r) + " has fired its last round." + (r.queued > 0 ? " It is being reloaded." : ""));
        Vec3[] m = AirDefServer.mouth(lv, r, r.rounds);   // the highest full tube fires
        s.pos = m[0]; s.dir = m[1];
        AirDefServer.aim(lv, r, t.e, true);
        away(lv, r, s);
        show(lv, s);
        return true;
    }
    private static void back(Shot s) {
        AirDefServer.live(s.from).held = false;
        Seen seen = AirContacts.net(s.holder).seen.get(s.entity);
        if (seen != null && seen.shots > 0) seen.shots--;
    }
    private static void away(ServerLevel lv, AirDefData.Rec r, Shot s) {
        BlockPos at = BlockPos.of(r.pos);
        lv.playSound(null, s.pos.x, s.pos.y, s.pos.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.HOSTILE, r.unit.longRange() ? 5f : 3f, r.unit == Unit.STOLB ? 0.85f : 1f);
        lv.sendParticles(ParticleTypes.FLASH, s.pos.x, s.pos.y, s.pos.z, 1, 0, 0, 0, 0);
        lv.sendParticles(ParticleTypes.FLAME, s.pos.x, s.pos.y, s.pos.z, 20, 0.3, 0.3, 0.3, 0.08);
        lv.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, s.pos.x, at.getY() + 0.4, s.pos.z, r.unit.longRange() ? 60 : 24, 2.5, 0.2, 2.5, 0.05);
        lv.sendParticles(ParticleTypes.CLOUD, s.pos.x, at.getY() + 0.3, s.pos.z, 30, 2, 0.1, 2, 0.15);
    }

    static String announce(ServerLevel lv, AirDefData.Rec r, Entity target, ServerPlayer shooter) {
        for (Pending p : PENDING) if (p.rec == r) return "That launcher is already waiting for a warned pilot.";
        Pending p = new Pending();
        p.rec = r; p.entity = target.getId(); p.shooter = shooter.getUUID(); p.until = lv.getGameTime() + AirDef.WARN_TICKS;
        PENDING.add(p);
        return "The pilot is warned. The missile leaves in 10 seconds if he does not turn away.";
    }
    /** Back to Hold, switched off, broken: a waiting round stays in its launcher. */
    static void cancel(AirDefData.Rec r) {
        PENDING.removeIf(p -> p.rec == r);
        SHOTS.removeIf(s -> { if (!s.waits || s.from != r) return false; back(s); return true; });
    }

    // ------------------------------------------------------------------ every tick
    static void tick(ServerLevel lv, AirDefData d) {
        long now = lv.getGameTime();
        for (Pending p : List.copyOf(PENDING)) {
            Entity e = lv.getEntity(p.entity);
            if (now < p.until) {
                if (e != null && now % 20 == 0) for (Entity who : e.getIndirectPassengers()) if (who instanceof ServerPlayer sp) {
                    AirDefServer.say(sp, "MISSILE WARNING: turn away from this land, " + (p.until - now) / 20 + " s", true);
                    sp.playNotifySound(SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 1f, 1.8f);
                }
                if (now % 5 != 0) continue;
            }
            ServerPlayer shooter = AirDefServer.online(lv.getServer(), p.shooter);
            Net n = AirContacts.net(p.rec.holder);
            Seen s = n.seen.get(p.entity);
            String why = e == null || s == null ? "It is gone." : d.units.get(p.rec.pos) != p.rec ? "The launcher is gone." : mayFire(lv, n, e, shooter, true, false);
            if (why.isEmpty() && now >= p.until) {
                why = !AirDefServer.awake(lv, p.rec) ? "Nobody is near it: that launcher is asleep." : AirDefServer.refusal(p.rec);
                if (why.isEmpty()) why = reach(lv, p.rec, s);
                if (why.isEmpty()) why = launch(lv, p.rec, e, shooter, true);
                PENDING.remove(p);
            } else if (!why.isEmpty()) PENDING.remove(p);
            else continue;
            if (shooter != null) AirDefServer.say(shooter, why.isEmpty() ? FIRED : "No shot. " + why, false);
        }
        for (Shot s : List.copyOf(SHOTS)) if (SHOTS.contains(s) && !(s.waits ? leave(lv, d, s) : fly(lv, s))) { SHOTS.remove(s); if (s.pic != null) s.pic.discard(); }
    }

    /** One tick of flight; false = it is over. */
    private static boolean fly(ServerLevel lv, Shot s) {
        Track t = AirContacts.TRACKED.get(s.entity);
        boolean live = t != null && t.e.getUUID().equals(s.target) && !t.gone();
        if (++s.age > 260 || !live) { burst(lv, s.pos, false); return false; }
        double speed = s.from.unit == Unit.STOLB ? Math.min(AirDef.STOLB_SPEED, 0.7 + s.age * 0.12) : Math.min(4.6, 0.7 + s.age * 0.1);
        boolean free = s.age > (s.from.unit == Unit.STOLB ? 12 : s.from.unit == Unit.BATTERY ? 8 : 5);   // vertical cold-launch climb for Stolb
        Vec3 aim = net.indcomplex.aircombat.AirRules.aim(s, s.pos, speed, t.e, s.from.unit == Unit.STOLB ? AirDef.STOLB_MISS_MUL : 1.0), want = aim.subtract(s.pos);
        if (free) s.dir = want.length() < 14 ? want.normalize() : s.dir.scale(0.8).add(want.normalize().scale(0.2)).normalize();
        Vec3 to = s.pos.add(s.dir.scale(speed));
        if (free && near(s.pos, to, aim) < 3 + t.e.getBbWidth() / 2) { if (net.indcomplex.aircombat.AirRules.misses(s)) burst(lv, s.pos, false); else hit(lv, s, t); return false; }   // 043 jets: some miss by themselves
        if (free && ChunkGate.hasBlock(lv, (int) Math.floor(s.pos.x), (int) Math.floor(s.pos.z)) && ChunkGate.hasBlock(lv, (int) Math.floor(to.x), (int) Math.floor(to.z))) {
            HitResult h = lv.clip(new ClipContext(s.pos, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
            if (h.getType() != HitResult.Type.MISS) { burst(lv, h.getLocation(), false); return false; }
        }
        s.pos = to;
        show(lv, s);
        return true;
    }
    private static double near(Vec3 a, Vec3 b, Vec3 p) {
        Vec3 d = b.subtract(a);
        double k = d.lengthSqr() < 1e-6 ? 0 : Math.max(0, Math.min(1, p.subtract(a).dot(d) / d.lengthSqr()));
        return a.add(d.scale(k)).distanceTo(p);
    }
    /** The picture exists only where entities tick; the flight goes on without it. */
    private static void show(ServerLevel lv, Shot s) {
        if (s.pic != null && s.pic.isRemoved()) s.pic = null;
        if (!lv.isPositionEntityTicking(BlockPos.containing(s.pos))) { if (s.pic != null) { s.pic.discard(); s.pic = null; } return; }
        if (s.pic == null) {
            InterceptorEntity e = AirDefBlocks.SHOT.get().create(lv);
            if (e == null) return;
            e.fly(s.pos, s.dir);
            if (lv.addFreshEntity(e)) s.pic = e;
        } else s.pic.fly(s.pos, s.dir);
    }

    private static void hit(ServerLevel lv, Shot s, Track t) {
        ServerPlayer shooter = s.shooter == null ? null : AirDefServer.online(lv.getServer(), s.shooter);
        boolean ok = s.from.holder.equals(s.holder) && (s.manned || !manned(t.e)) && mayFire(lv, AirContacts.net(s.holder), t.e, shooter, s.hand, true).isEmpty();
        burst(lv, ok ? t.e.getBoundingBox().getCenter() : s.pos, ok);
        if (!ok) return;
        if (t.missile) { t.e.discard(); return; }
        Seen seen = AirContacts.net(s.holder).seen.get(s.entity);
        if (t.e.hurt(lv.damageSources().explosion(s.pic, shooter), s.damage) && seen != null) { seen.shots = 0; seen.again = 0; }   // strong craft take several rounds
    }
    /** Never breaks a block and hurts nobody by itself. */
    private static void burst(ServerLevel lv, Vec3 at, boolean big) {
        if (!ChunkGate.hasBlock(lv, (int) Math.floor(at.x), (int) Math.floor(at.z))) return;
        lv.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, big ? 2 : 1, 0.5, 0.5, 0.5, 0);
        lv.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 20, 1, 1, 1, 0.05);
        lv.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.HOSTILE, big ? 5f : 3f, 1f);
    }
    static Gear.TurretBE turret(ServerLevel lv, AirDefData.Rec r) { return lv.getBlockEntity(BlockPos.of(r.pos)) instanceof Gear.TurretBE b ? b : null; }
}
