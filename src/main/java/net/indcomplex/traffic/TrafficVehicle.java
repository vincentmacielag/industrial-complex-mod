/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.traffic;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.security.Wanted;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

import java.util.List;
import java.util.UUID;

public class TrafficVehicle extends Entity {
    public static final String TAG = "indc_traffic";
    static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(TrafficVehicle.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Byte> FLAGS = SynchedEntityData.defineId(TrafficVehicle.class, EntityDataSerializers.BYTE);
    static final EntityDataAccessor<Float> HEALTH = SynchedEntityData.defineId(TrafficVehicle.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<String> NATION = SynchedEntityData.defineId(TrafficVehicle.class, EntityDataSerializers.STRING);
    public static final int F_BRAKE = 1, F_LIGHTS = 2, F_HORN = 4, F_FLEE = 8, F_NODRIVER = 16;

    public final int kind;
    private TrafficPart[] parts = new TrafficPart[0];

    // server state
    Route route; double s, speed; int age;
    long convoyId; int unit;
    int blocked, fleeTicks, hornCd, blockedByBlock, passThroughTicks, freeDriveTicks;
    boolean reversedOnce;
    double personal = 0.92 + Math.random() * 0.16, lane = 1.15, gap = 999, y0 = Double.NaN;
    boolean gapIsLiving, gapIsTraffic;
    long lastWanted; UUID attacker; long attackedAt;
    int looted;
    public boolean show;
    public float visYaw, visYawO, visPitch, visPitchO, spin, spinO, steer, steerO, art, artO, hurtFlash, vspeed;
    private float lastYaw;

    public TrafficVehicle(EntityType<?> type, Level level, int kind) {
        super(type, level);
        this.kind = kind;
        this.noPhysics = true;
        setNoGravity(true);
        float[] off = Kinds.partOffsets(kind);
        float w = Math.min(2.6f, Math.max(2.0f, Kinds.WID[kind])), h = Kinds.HGT[kind];
        parts = new TrafficPart[off.length];
        for (int i = 0; i < off.length; i++) parts[i] = new TrafficPart(this, off[i], w, h);
        if (level.isClientSide) { visYaw = visYawO = getYRot(); }
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(COLOR, 0xFFC4452B).define(FLAGS, (byte) 0).define(HEALTH, 60f).define(NATION, "");
    }
    public int color() { return entityData.get(COLOR); }
    /** Paint of a picture-only truck the shipping scenes draw (never added to a world). */
    public void showColor(int argb) { entityData.set(COLOR, argb); }
    public String nation() { return entityData.get(NATION); }
    public float health() { return entityData.get(HEALTH); }
    public boolean flag(int f) { return (entityData.get(FLAGS) & f) != 0; }
    public void setFlag(int f, boolean on) { byte b = entityData.get(FLAGS); byte n = (byte) (on ? b | f : b & ~f); if (n != b) entityData.set(FLAGS, n); }
    public boolean isConvoy() { return convoyId != 0; }

    public static final java.util.Set<TrafficVehicle> ALL = java.util.concurrent.ConcurrentHashMap.newKeySet();
    @Override public void onAddedToLevel() { super.onAddedToLevel(); if (!level().isClientSide) ALL.add(this); }
    @Override public void onRemovedFromLevel() { super.onRemovedFromLevel(); ALL.remove(this); }
    public void setHp(float h) { entityData.set(HEALTH, h); }
    @Override public boolean isMultipartEntity() { return parts.length > 0; }
    @Override public PartEntity<?>[] getParts() { return parts; }
    @Override public void setId(int id) { super.setId(id); for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1); }
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(Kinds.LEN[kind] * 0.5 + 1.5); }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isInvulnerableTo(DamageSource s) { return super.isInvulnerableTo(s) || s.is(net.minecraft.tags.DamageTypeTags.IS_FIRE) || s.is(net.minecraft.tags.DamageTypeTags.IS_FALL); }

    static double laneForWidth(float width) {
        if (width <= 0) return 1.15;
        if (width <= 4f) return 0.75;
        if (width <= 6f) return 0.95;
        return 1.15;
    }

    // ------------------------------------------------------------------ creation
    public static TrafficVehicle spawn(ServerLevel sl, int kind, Route route, double s, int color, String nation, long convoyId, int unit) {
        EntityType<?> t = Traffic.TYPES[kind].get();
        TrafficVehicle v = new TrafficVehicle(t, sl, kind);
        v.route = route; v.s = s; v.convoyId = convoyId; v.unit = unit;
        if (route != null && route.n >= 2) {
            double[] sp = new double[3]; route.pos(s, sp);
            RoadNet net = RoadNet.get(sl);
            RoadNet.Hit h = net.nearest(sp[0], sp[2], 6, -1, true, false);
            if (h != null) v.lane = laneForWidth(net.roads.get(h.road()).width);
        }
        v.entityData.set(COLOR, color); v.entityData.set(NATION, nation == null ? "" : nation);
        v.entityData.set(HEALTH, Kinds.HP[kind]);
        v.addTag(TAG);
        v.place(true);
        v.lastYawInit();
        sl.addFreshEntity(v);
        return v;
    }
    private void lastYawInit() { setYRot(route.yaw(s)); yRotO = getYRot(); }

    // ------------------------------------------------------------------ tick
    @Override public void tick() {
        super.tick();
        if (level().isClientSide) clientTick(); else serverTick();
        updateParts();
    }

    private void updateParts() {
        if (parts.length == 0) return;
        if (!level().isClientSide && route != null && route.n >= 2 && s >= 0) {
            double[] pp = new double[3];
            for (TrafficPart p : parts) {
                double ps = s + p.off;
                double wx, wy, wz;
                if (ps >= 0 && ps <= route.len) {
                    route.pos(ps, pp);
                    float py = route.yaw(ps);
                    double prx = -Math.cos(py * Mth.DEG_TO_RAD), prz = -Math.sin(py * Mth.DEG_TO_RAD);
                    wx = pp[0] + prx * lane; wy = pp[1]; wz = pp[2] + prz * lane;
                } else {
                    double clamped = Mth.clamp(ps, 0, route.len);
                    double extra = ps - clamped;
                    route.pos(clamped, pp);
                    float py = route.yaw(clamped);
                    double pfx = -Math.sin(py * Mth.DEG_TO_RAD), pfz = Math.cos(py * Mth.DEG_TO_RAD);
                    double prx = -Math.cos(py * Mth.DEG_TO_RAD), prz = -Math.sin(py * Mth.DEG_TO_RAD);
                    wx = pp[0] + prx * lane + pfx * extra;
                    wy = pp[1];
                    wz = pp[2] + prz * lane + pfz * extra;
                }
                p.setPos(wx, wy, wz); p.xo = p.xOld = wx; p.yo = p.yOld = wy; p.zo = p.zOld = wz;
            }
            return;
        }
        for (TrafficPart p : parts) {
            Vec3 w = position().add(new Vec3(0, 0, p.off).yRot(-getYRot() * Mth.DEG_TO_RAD));
            p.setPos(w.x, w.y, w.z); p.xo = p.xOld = w.x; p.yo = p.yOld = w.y; p.zo = p.zOld = w.z;
        }
    }

    private void clientTick() {
        double dx = getX() - xo, dz = getZ() - zo, dy = getY() - yo;
        double d = Math.hypot(dx, dz);
        vspeed = (float) d * 20f;
        age++;
        spinO = spin; steerO = steer; visYawO = visYaw; visPitchO = visPitch; artO = art;
        // forward direction sign: moving along the heading
        double fx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), fz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
        double sgn = dx * fx + dz * fz >= 0 ? 1 : -1;
        spin += (float) (sgn * d / Kinds.WHEEL[kind] * Mth.RAD_TO_DEG);
        float dyaw = Mth.wrapDegrees(getYRot() - visYaw);
        visYaw += dyaw;
        steer = Mth.lerp(0.35f, steer, Mth.clamp(dyaw * 5f, -28, 28));
        art = Mth.lerp(0.12f, art, Mth.clamp(-dyaw * 7f, -28, 28));
        float pitch = d > 0.02 ? (float) (-Math.atan2(dy, d) * Mth.RAD_TO_DEG) : visPitch;
        visPitch = Mth.lerp(0.25f, visPitch, Mth.clamp(pitch, -20, 20));
        if (hurtFlash > 0) hurtFlash--;
        // smoke / fire from damage
        float hp = health() / Kinds.HP[kind];
        if (hp < 0.5f && age % (hp < 0.25f ? 2 : 4) == 0) {
            Vec3 f = new Vec3(0, 0, Kinds.LEN[kind] * 0.38).yRot(-getYRot() * Mth.DEG_TO_RAD);
            level().addParticle(hp < 0.25f ? ParticleTypes.FLAME : ParticleTypes.LARGE_SMOKE, getX() + f.x, getY() + Kinds.HGT[kind] * 0.55, getZ() + f.z, 0, 0.06, 0);
            if (hp < 0.25f) level().addParticle(ParticleTypes.LARGE_SMOKE, getX() + f.x, getY() + Kinds.HGT[kind] * 0.7, getZ() + f.z, 0, 0.09, 0);
        }
    }
    @Override public void handleEntityEvent(byte id) { if (id == 2) hurtFlash = 6; else super.handleEntityEvent(id); }

    private void serverTick() {
        ServerLevel sl = (ServerLevel) level();
        if (show) return;
        age++;
        if (route == null || route.n < 2) { discard(); return; }
        if (age % 20 == 7) {
            if (!isConvoy() && sl.getNearestPlayer(this, 200) == null) { discard(); return; }
            setFlag(F_LIGHTS, Hooks.townNight.test(sl));
        }
        if (hornCd > 0) hornCd--;
        if (age % 6 == 0) setFlag(F_HORN, false);
        if (fleeTicks > 0) { fleeTicks--; if (fleeTicks == 0) setFlag(F_FLEE, false); }
        if (isConvoy()) puppetTick(sl); else freeTick(sl);
        if (isRemoved()) return;
        float hp = health() / Kinds.HP[kind];
        if (hp < 0.5f && age % 5 == 0) sl.sendParticles(ParticleTypes.SMOKE, getX(), getY() + Kinds.HGT[kind], getZ(), 2, 0.4, 0.1, 0.4, 0.02);
        if (age % 2 == 0) crashCheck(sl);
    }

    private void freeTick(ServerLevel sl) {
        double dt = 0.05;
        if (passThroughTicks > 0) passThroughTicks--;
        if (age % 3 == 0) scan(sl);
        if (isRemoved()) return;
        double cruise = cruise();
        if (fleeTicks > 0) cruise *= 1.45;
        double safe = gap > 90 ? 99 : Math.sqrt(2 * 6.5 * Math.max(0, gap - 2.0));
        double target = Math.min(cruise, safe);
        if (gap < 2.2) target = 0;
        boolean braking = target < speed - 0.4 || (target < 0.2 && speed < 0.6);
        if (speed < target) speed = Math.min(target, speed + 2.6 * dt); else speed = Math.max(target, speed - (braking ? 8.5 : 3.0) * dt);
        setFlag(F_BRAKE, braking || speed < 0.1);
        // stuck behind something
        if (speed < 0.15 && gap < 10) {
            blocked++;
            freeDriveTicks = 0;
            if (gapIsLiving && blocked >= 30 && hornCd == 0) { horn(sl); hornCd = 70; }
            if (blocked >= 60 && gapIsTraffic && !gapIsLiving && blockedByBlock == 0 && passThroughTicks == 0) {
                passThroughTicks = 80;
                blocked = 0;
                gap = 999;
            } else if (blocked > 20 * 10) {
                if (reversedOnce) { discard(); return; }
                reversedOnce = true;
                reverseRoute(sl);
                return;
            }
        } else {
            blocked = Math.max(0, blocked - 2);
            if (speed > 2.5) {
                freeDriveTicks++;
                if (freeDriveTicks > 20) reversedOnce = false;
            } else {
                freeDriveTicks = 0;
            }
        }
        s += speed * dt;
        if (s > route.len - 30 && (age % 10 == 0 || s >= route.len - 1)) extend(sl);
        if (isRemoved()) return;
        if (s >= route.len - 1) {
            handleRoadEnd(sl);
            return;
        }
        place(false);
    }

    /** one tick of a convoy puppet: the abstract convoy moves, this vehicle shows it */
    private void puppetTick(ServerLevel sl) {
        TrafficData d = TrafficData.get(sl);
        TrafficData.Convoy c = d.byId(convoyId);
        if (c == null || c.arrived || !c.alive(unit)) { discard(); return; }
        route = c.route; s = c.s - c.offset(unit); speed = c.speed;
        if (c.ent.length > unit) c.ent[unit] = getUUID();
        boolean lead = true;
        for (int i = 0; i < unit; i++) {
            if (!c.alive(i)) continue;
            Entity prev = (c.ent != null && i < c.ent.length && c.ent[i] != null) ? sl.getEntity(c.ent[i]) : null;
            if (prev != null && !prev.isRemoved()) { lead = false; break; }
        }
        if (lead && age % 3 == 0) { scan(sl); c.gap = gap; c.gapT = sl.getGameTime(); }
        setFlag(F_BRAKE, c.speed < 0.3 || sl.getGameTime() < c.holdUntil);
        if (s < 0) { setPos(route.first()[0], route.first()[1] - 40, route.first()[2]); return; }   // not on the road yet
        place(false);
        // raiders shoot the convoy, the escort shoots back, the escort punishes attackers
        long now = sl.getGameTime();
        if (!c.raiders.isEmpty() && (age + unit * 5) % 20 == 0) {
            LivingEntity near = null; double bd = 45 * 45;
            for (java.util.Iterator<UUID> it = c.raiders.iterator(); it.hasNext(); ) {
                Entity e = sl.getEntity(it.next());
                if (!(e instanceof LivingEntity le) || !le.isAlive()) { it.remove(); continue; }
                double dd = le.distanceToSqr(this);
                if (dd < bd) { bd = dd; near = le; }
            }
            if (near != null) {
                tracer(sl, near.position().add(0, 1.2, 0), position().add(0, 1.3, 0), kind == Kinds.ESCORT ? false : true);
                hurtInternal(kind == Kinds.ESCORT ? 1.6f : 2.4f, null);
                if (kind == Kinds.ESCORT && !isRemoved()) { tracer(sl, position().add(0, 2.4, 0), near.position().add(0, 1.2, 0), true); near.hurt(sl.damageSources().generic(), 5.5f); }
            }
        }
        if (kind == Kinds.ESCORT && c.hostileTo != null && now < c.hostileUntil && age % 22 == 0) {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(c.hostileTo);
            if (p != null && p.serverLevel() == sl && p.isAlive() && p.distanceToSqr(this) < 50 * 50 && !p.getAbilities().instabuild) {
                tracer(sl, position().add(0, 2.4, 0), p.position().add(0, 1.2, 0), true);
                p.hurt(sl.damageSources().generic(), 2.5f);
            }
        }
    }

    private void tracer(ServerLevel sl, Vec3 from, Vec3 to, boolean sound) {
        Vec3 dv = to.subtract(from); int n = (int) Math.min(14, dv.length() / 2.5);
        for (int i = 0; i < n; i++) { Vec3 q = from.add(dv.scale(i / (double) n)); sl.sendParticles(ParticleTypes.CRIT, q.x, q.y, q.z, 1, 0, 0, 0, 0); }
        if (sound) sl.playSound(null, from.x, from.y, from.z, ModSounds.GUN_RIFLE.get(), SoundSource.HOSTILE, 0.9f, 1.15f);
    }

    private double cruise() {
        double v = Kinds.SPEED[kind] * personal;
        byte f = route.flagAt(s);
        if ((f & Route.STREET) != 0) v = Math.min(v, 7.5 * personal);
        if ((f & Route.BRIDGE) != 0) v *= 0.8;
        v *= Mth.clamp(1.0 - route.bend(s) / 95.0, 0.25, 1.0);
        double[] a = new double[3], b = new double[3];
        route.pos(s, a); route.pos(s + 8, b);
        if (b[1] - a[1] > 0.6) v *= 0.8;
        if (kind >= Kinds.BOX) v *= 0.95;
        return v;
    }

    private void place(boolean first) {
        double[] p = new double[3];
        route.pos(s, p);
        float ry = route.yaw(s);
        double rx = -Math.cos(ry * Mth.DEG_TO_RAD), rz = -Math.sin(ry * Mth.DEG_TO_RAD);
        double x = p[0] + rx * lane, z = p[2] + rz * lane, y = p[1];
        if (Double.isNaN(y0) || first) y0 = y;
        else y0 = Math.abs(y - y0) > 3 ? y : y0 + (y - y0) * 0.35;
        setPos(x, y0, z);
        float cur = getYRot();
        if (first) setYRot(ry);
        else setYRot(cur + Mth.clamp(Mth.wrapDegrees(ry - cur), -6f, 6f));
        setXRot(0);
    }

    /** longer route: continue on the road at the end of the current one (random turns at junctions) */
    private void extend(ServerLevel sl) {
        RoadNet net = RoadNet.get(sl);
        double[] e = route.last();
        RoadNet.Hit h = net.nearest(e[0], e[2], 8, -1, true, true);
        if (h == null) {
            if (s >= route.len - 1) handleRoadEnd(sl);
            return;
        }
        RoadNet.Road r = net.roads.get(h.road());
        float hy = route.yaw(route.len);
        float ry = r.yawAt(h.d());
        int dir = Math.abs(Mth.wrapDegrees(hy - ry)) < 90 ? 1 : -1;
        Route ext = net.wander(r, h.d(), dir, 450, TrafficData.RNG);
        if (ext.n < 2 || ext.len < 15) {
            if (s >= route.len - 1) handleRoadEnd(sl);
            return;
        }
        Route nr = route.tail(Math.max(0, s - 12));
        double tailLen = nr.len;
        nr.addAll(ext);
        if (nr.len - tailLen < 15) {
            if (s >= route.len - 1) handleRoadEnd(sl);
            return;
        }
        s = Math.min(s, 12);
        lane = lane + (laneForWidth(r.width) - lane) * 0.5;
        route = nr;
    }

    private void handleRoadEnd(ServerLevel sl) {
        if (reversedOnce) { discard(); return; }
        reversedOnce = true;
        reverseRoute(sl);
    }

    private void reverseRoute(ServerLevel sl) {
        RoadNet net = RoadNet.get(sl);
        RoadNet.Hit h = net.nearest(getX(), getZ(), 12, -1, true, true);
        if (h == null) h = net.nearest(getX(), getZ(), 12, -1, true, false);
        if (h == null) { discard(); return; }
        RoadNet.Road r = net.roads.get(h.road());
        int dir = Math.abs(Mth.wrapDegrees(getYRot() - r.yawAt(h.d()))) < 90 ? -1 : 1;
        route = net.wander(r, h.d(), dir, 450, TrafficData.RNG); s = 0; speed = 0;
        if (route.n < 2 || route.len < 6) { discard(); return; }
        lane = laneForWidth(r.width);
        gap = 999; blocked = 0; blockedByBlock = 0; passThroughTicks = 0; freeDriveTicks = 0;
        place(true);
        setYRot(route.yaw(0));
        yRotO = getYRot();
    }

    static boolean hasFullBlockObstacle(ServerLevel sl, double cx, double yMin, double yMax, double cz, double halfXZ) {
        int x0 = Mth.floor(cx - halfXZ), x1 = Mth.floor(cx + halfXZ);
        int y0 = Mth.floor(yMin), y1 = Mth.floor(yMax);
        int z0 = Mth.floor(cz - halfXZ), z1 = Mth.floor(cz + halfXZ);
        BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = y0; y <= y1; y++) {
                    bp.set(x, y, z);
                    if (!sl.isLoaded(bp)) continue;
                    BlockState st = sl.getBlockState(bp);
                    if (st.isAir() || st.is(BlockTags.LEAVES)) continue;
                    if (st.isCollisionShapeFullBlock(sl, bp)) return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ what is in front of me
    private void scan(ServerLevel sl) {
        double L = Kinds.LEN[kind], W = Kinds.WID[kind];
        double range = L / 2 + 9 + speed * 1.8;
        double yaw = getYRot() * Mth.DEG_TO_RAD, fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double mx = getX() + fx * range * 0.5, mz = getZ() + fz * range * 0.5;
        double rad = range * 0.5 + 3;
        AABB box = new AABB(mx - rad, getY() - 1.7, mz - rad, mx + rad, getY() + 2.2, mz + rad);
        double best = 999; boolean living = false, traffic = false;
        List<Entity> es = sl.getEntities(this, box, e -> !e.isRemoved() && !e.isSpectator() && e != this
                && !(e instanceof WaterAnimal) && !(e instanceof AmbientCreature)
                && Math.abs(e.getY() - getY()) <= 1.6
                && (e instanceof LivingEntity || e instanceof VehicleBase || e instanceof TrafficVehicle || e instanceof TrafficPart)
                && !(e instanceof TrafficPart tp && tp.getParent() == this));
        for (Entity e : es) {
            double dx = e.getX() - getX(), dz = e.getZ() - getZ();
            double fwd = dx * fx + dz * fz, lat = dx * rx + dz * rz;
            if (fwd <= 0) continue;
            double ew = Math.max(e.getBbWidth(), 1.2) / 2;
            double limit = W / 2 + 0.5 + ew;
            boolean emptyParkedVb = false;
            TrafficVehicle other = e instanceof TrafficVehicle tv ? tv : e instanceof TrafficPart tp ? tp.getParent() : null;
            if (other != null) {
                if (passThroughTicks > 0 && other.speed < 0.3) continue; // break nose-to-nose traffic jams cleanly without ping-ponging blocked
                double ofx = -Math.sin(other.getYRot() * Mth.DEG_TO_RAD), ofz = Math.cos(other.getYRot() * Mth.DEG_TO_RAD);
                double dot = ofx * fx + ofz * fz;
                if (dot < 0.5) limit = Math.min(limit, 0.85 + (W - 1.8) * 0.22);
                else if (other.convoyId != 0 && convoyId != 0 && other.convoyId == convoyId) continue;
            } else if (e instanceof VehicleBase vb) {
                boolean occupied = vb.getControllingPassenger() != null || !vb.getPassengers().isEmpty();
                boolean moving = vb.getDeltaMovement().horizontalDistanceSqr() > 0.0009;
                if (!occupied && !moving) {
                    emptyParkedVb = true;
                    limit = W * 0.45;
                }
            } else if (e instanceof LivingEntity) {
                limit = W * 0.5 + 0.25;
            }
            if (Math.abs(lat) > limit) continue;
            double g = fwd - L / 2 - ew;
            if (g < best) {
                best = g;
                living = e instanceof LivingEntity || (e instanceof VehicleBase && !emptyParkedVb);
                traffic = other != null;
            }
        }
        // blocks in the way (player walls, fallen trees) — follow the route spline and test ONLY full-cube solid blocks
        boolean blk = false;
        double[] pp = new double[3];
        for (double d : new double[]{L / 2 + 2.2, L / 2 + 5.5}) {
            double bx, by0, by1, bz;
            if (route != null && route.n >= 2) {
                double sd = Mth.clamp(s + d, 0, route.len);
                route.pos(sd, pp);
                float py = route.yaw(sd);
                double prx = -Math.cos(py * Mth.DEG_TO_RAD), prz = -Math.sin(py * Mth.DEG_TO_RAD);
                bx = pp[0] + prx * lane;
                bz = pp[2] + prz * lane;
                by0 = pp[1] + 0.9;
                by1 = pp[1] + 1.8;
            } else {
                bx = getX() + fx * d;
                bz = getZ() + fz * d;
                by0 = getY() + 0.9;
                by1 = getY() + 1.8;
            }
            if (hasFullBlockObstacle(sl, bx, by0, by1, bz, 0.45)) { best = Math.min(best, d - L / 2 - 0.6); blk = true; break; }
        }
        blockedByBlock = blk ? blockedByBlock + 3 : 0;
        gap = best; gapIsLiving = living; gapIsTraffic = traffic;
        if (blockedByBlock > 60 && speed < 0.3 && !isConvoy()) {
            blockedByBlock = 0;
            if (reversedOnce) { discard(); return; }
            reversedOnce = true;
            reverseRoute(sl);
        }
    }

    private void horn(ServerLevel sl) {
        setFlag(F_HORN, true);
        sl.playSound(null, getX(), getY() + 1, getZ(), Traffic.HORN.get(), SoundSource.NEUTRAL, 1.3f, kind >= Kinds.BOX ? 0.75f : 1f + (kind == Kinds.HATCH ? 0.18f : 0f));
    }

    // ------------------------------------------------------------------ crashes with player vehicles
    private void crashCheck(ServerLevel sl) {
        if (isRemoved()) return;
        AABB main = getBoundingBox();
        crashBox(sl, main);
        for (TrafficPart p : parts) crashBox(sl, p.getBoundingBox());
    }
    private void crashBox(ServerLevel sl, AABB box) {
        List<VehicleBase> vs = sl.getEntitiesOfClass(VehicleBase.class, box.inflate(0.2), v -> !v.isRemoved());
        for (VehicleBase v : vs) {
            double rel = v.getDeltaMovement().horizontalDistance() * 20;
            if (v.getControllingPassenger() == null && rel < 3) continue;
            if (rel < 2.0) continue;
            long now = sl.getGameTime();
            if (v.hurtFlash > 0) continue;
            float dmg = (float) Mth.clamp(rel * 2.4, 4, 90);
            v.crashDamage(Math.min(dmg * 0.45f, 25f));
            ServerPlayer driver = v.getControllingPassenger() instanceof ServerPlayer sp ? sp : null;
            Vec3 push = v.getDeltaMovement().multiply(1, 0, 1);
            if (push.lengthSqr() > 1e-4) v.setDeltaMovement(push.scale(0.35));
            attacker = driver != null ? driver.getUUID() : attacker; attackedAt = now;
            hurtInternal(dmg, driver);
            speed *= 0.3;
            if (!isConvoy()) fleeNow(sl);
            return;
        }
    }

    // ------------------------------------------------------------------ damage
    @Override public boolean hurt(DamageSource src, float amount) {
        if (level().isClientSide || isRemoved() || show || isInvulnerableTo(src)) return false;
        Entity a = src.getEntity();
        ServerPlayer p = a instanceof ServerPlayer sp ? sp : null;
        if (p != null && p.getAbilities().instabuild && p.isShiftKeyDown()) { discard(); return true; }
        hurtInternal(amount, p);
        return true;
    }

    void hurtInternal(float amount, ServerPlayer culprit) {
        if (!(level() instanceof ServerLevel sl) || isRemoved()) return;
        level().broadcastEntityEvent(this, (byte) 2);
        float hp = health() - amount;
        entityData.set(HEALTH, Math.max(0, hp));
        playSound(SoundEvents.ANVIL_LAND, 0.4f, 1.3f + random.nextFloat() * 0.3f);
        if (isConvoy()) {
            TrafficData.Convoy c = TrafficData.get(sl).byId(convoyId);
            if (c != null && unit < c.hp.length) {
                c.hp[unit] = Math.max(0.01f, hp);
                if (culprit != null) { c.hostileTo = culprit.getUUID(); c.hostileUntil = sl.getGameTime() + 20 * 40; c.holdUntil = Math.max(c.holdUntil, sl.getGameTime() + 20 * 4); }
            }
        } else if (culprit != null) {
            fleeNow(sl);
            long now = sl.getGameTime();
            if (now - lastWanted > 100) { lastWanted = now; crime(sl, culprit); }
            attacker = culprit.getUUID(); attackedAt = now;
        }
        if (hp <= 0) wreck(sl, culprit != null ? culprit : attackerPlayer(sl));
    }
    private ServerPlayer attackerPlayer(ServerLevel sl) {
        return attacker != null && sl.getGameTime() - attackedAt < 400 ? sl.getServer().getPlayerList().getPlayer(attacker) : null;
    }
    private void fleeNow(ServerLevel sl) {
        fleeTicks = 20 * 14; setFlag(F_FLEE, true);
        if (hornCd == 0) { horn(sl); hornCd = 25; }
    }
    private void crime(ServerLevel sl, ServerPlayer p) {
        try { Wanted.raise(p, 0, 1, "you attacked a civilian vehicle"); } catch (Throwable t) { net.indcomplex.IndComplex.LOG.warn("traffic: wanted failed", t); }
        p.displayClientMessage(Component.literal("Witnesses saw you attack a civilian vehicle.").withStyle(ChatFormatting.RED), true);
    }

    private void wreck(ServerLevel sl, ServerPlayer killer) {
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.2, getZ(), 40, 1.5, 0.8, 1.5, 0.05);
        sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 0.8, getZ(), 24, 1.2, 0.5, 1.2, 0.04);
        sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 1.3f, 1f);
        if (isConvoy()) {
            TrafficData d = TrafficData.get(sl);
            TrafficData.Convoy c = d.byId(convoyId);
            if (c != null) d.unitDestroyed(sl, c, unit, killer, position());
            if (Kinds.military(kind)) TrafficData.dropLoot(sl, position(), kind == Kinds.MIL_TRUCK);
        } else if (killer != null) {
            Hooks.postNews.post(sl, "crime", Component.literal(killer.getGameProfile().getName() + " wrecked a civilian " + Kinds.NAME[kind].toLowerCase()), blockPosition());
        }
        discard();
    }

    // ------------------------------------------------------------------ clicks
    @Override public InteractionResult interact(Player pl, InteractionHand hand) {
        if (level().isClientSide || !(pl instanceof ServerPlayer p) || !isConvoy()) return InteractionResult.PASS;
        ServerLevel sl = (ServerLevel) level();
        TrafficData d = TrafficData.get(sl);
        TrafficData.Convoy c = d.byId(convoyId);
        if (c == null) return InteractionResult.PASS;
        String nat = TrafficData.nationName(c.nation);
        if (kind == Kinds.ESCORT) {
            if (c.contract != null) {
                p.displayClientMessage(Component.literal(c.contract.equals(p.getUUID()) ? "You are escorting this convoy to " + c.dest + "." : "This convoy already has an escort contract."), true);
            } else if (c.s > c.route.len * 0.6) {
                p.displayClientMessage(Component.literal("Too late: the convoy is almost there."), true);
            } else {
                c.contract = p.getUUID(); c.reward = 2500 + 300 * c.trucks(); c.contractNear = sl.getGameTime();
                d.setDirty();
                p.sendSystemMessage(Component.literal(nat + " escort contract: protect " + c.trucks() + " trucks to " + c.dest + ". $" + (c.reward + 120 * (c.trucks() - 1)) + " on arrival. Raiders may ambush on the way.").withStyle(ChatFormatting.GOLD));
            }
            return InteractionResult.SUCCESS;
        }
        if (kind == Kinds.MIL_TRUCK && p.isShiftKeyDown()) {
            if (looted >= 2) { p.displayClientMessage(Component.literal("Nothing left to grab."), true); return InteractionResult.SUCCESS; }
            looted++;
            TrafficData.dropLoot(sl, p.position(), false);
            if (!c.test) d.addSupply(c.nation, -0.03);
            Hooks.standing.add(p, c.nation, -4, "robbed convoy");
            c.hostileTo = p.getUUID(); c.hostileUntil = sl.getGameTime() + 20 * 40;
            c.holdUntil = Math.max(c.holdUntil, sl.getGameTime() + 20 * 4);
            p.displayClientMessage(Component.literal("You grab a crate from the " + nat + " supply truck."), true);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override public net.minecraft.world.item.ItemStack getPickResult() { return net.minecraft.world.item.ItemStack.EMPTY; }
}
