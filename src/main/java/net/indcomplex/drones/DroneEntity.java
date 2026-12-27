/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.drones;

import net.indcomplex.core.Hooks;
import net.indcomplex.printing.Printing;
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
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A deployed printed drone (one entity class, three types). Server-authoritative: the pilot sends keys + look angles every tick
 * (DroneNet.Input), the server integrates the flight. The camera switch and HUD live in client/drones.
 * Real size: quad 0.6 m, FPV 0.3 m, UAV 3 m wingspan (hitbox smaller, culling box covers the model).
 */
public class DroneEntity extends Entity {
    static final EntityDataAccessor<Integer> D_TYPE = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Float> D_BAT = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Boolean> D_LANDED = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Boolean> D_PILOTED = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Float> D_ROLL = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Float> D_THRUST = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Float> D_THROTTLE = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Integer> D_RANGE = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Boolean> D_RETURN = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);

    public UUID owner;
    private UUID pilot;
    private Vec3 home = Vec3.ZERO;
    private float health = 8f;
    private Vec3 vel = Vec3.ZERO;
    private float speed;          // UAV airspeed, m/s
    private double holdAlt;
    private boolean rangeReturn;
    private int idleTicks;
    // input (server)
    private float inFwd, inStr, inUp, inYaw, inPitch;
    private boolean actionPending;
    private int lastInputTick = -100;
    // client
    public float propSpin, propSpinO;
    public double speedMs;
    private double lastCx, lastCy, lastCz;
    public int hurtTime;
    public float bankO, bankCur;

    public DroneEntity(EntityType<?> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(D_TYPE, 0).define(D_BAT, 1f).define(D_LANDED, false).define(D_PILOTED, false).define(D_ROLL, 0f).define(D_THRUST, 0f)
                .define(D_THROTTLE, 0.5f).define(D_RANGE, 160).define(D_RETURN, false);
    }

    // ------------------------------------------------------------------ accessors
    public DroneType droneType() { return DroneType.byOrdinal(entityData.get(D_TYPE)); }
    public float battery() { return entityData.get(D_BAT); }
    public void setBattery(float b) { entityData.set(D_BAT, Mth.clamp(b, 0f, 1f)); }
    public boolean isLanded() { return entityData.get(D_LANDED); }
    public void setLanded(boolean b) { entityData.set(D_LANDED, b); }
    public boolean isPiloted() { return entityData.get(D_PILOTED); }
    public float bank() { return entityData.get(D_ROLL); }
    public float thrust() { return entityData.get(D_THRUST); }
    public float throttle() { return entityData.get(D_THROTTLE); }
    public int range() { return entityData.get(D_RANGE); }
    public boolean autoReturn() { return entityData.get(D_RETURN); }
    public UUID pilot() { return pilot; }
    public void setPilot(UUID id) {
        pilot = id; idleTicks = 0;
        if (id != null) holdAlt = getY();
        entityData.set(D_PILOTED, id != null);
    }

    public void setup(DroneType t, Player owner, float battery) {
        entityData.set(D_TYPE, t.ordinal());
        this.owner = owner.getUUID();
        this.home = owner.position();
        health = t.health;
        entityData.set(D_RANGE, t.range);
        setBattery(battery);
        setSpeedStart(t);
    }
    private void setSpeedStart(DroneType t) { speed = t.fixedWing ? 20f : 0f; }
    /** hand launch (UAV): fly forward at once */
    public void launch() {
        setLanded(false); speed = 22f; holdAlt = getY();
        vel = calculateViewVector(getXRot(), getYRot()).scale(speed / 20.0);
    }

    public void setInput(float fwd, float str, float up, float yaw, float pitch, boolean action) {
        inFwd = Mth.clamp(fwd, -1, 1); inStr = Mth.clamp(str, -1, 1); inUp = Mth.clamp(up, -1, 1);
        inYaw = yaw; inPitch = Mth.clamp(pitch, -90, 90);
        if (action) actionPending = true;
        lastInputTick = tickCount;
    }

    @Override public EntityDimensions getDimensions(Pose pose) {
        DroneType t = droneType();
        return EntityDimensions.fixed(t.width, t.height).withEyeHeight(t.height * 0.55f);
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (D_TYPE.equals(key)) refreshDimensions();
    }

    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isNoGravity() { return true; }
    @Override public float getPickRadius() { return droneType() == DroneType.FPV ? 0.12f : 0.06f; }
    @Override public boolean isIgnoringBlockTriggers() { return false; }
    /** the model is wider than the hitbox (UAV wingspan 3 m): cull on a box that covers all of it */
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(droneType().fixedWing ? 2.2 : 0.9); }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 160 * 160; }

    // ------------------------------------------------------------------ helpers
    private Player ownerPlayer() { return owner == null ? null : level().getPlayerByUUID(owner); }
    public double distanceToHome() {
        Player o = ownerPlayer();
        return position().distanceTo(o != null ? o.position() : home);
    }
    private ServerPlayer pilotPlayer() {
        if (pilot == null || !(level() instanceof ServerLevel sl)) return null;
        return sl.getServer().getPlayerList().getPlayer(pilot);
    }
    private int effectiveRange(ServerLevel sl) {
        var pl = sl.getServer().getPlayerList();
        // drones never load chunks: they must stay inside the view ring and inside the entity-ticking (simulation) ring
        int ring = Math.min((pl.getViewDistance() - 2) * 16, (pl.getSimulationDistance() - 1) * 16);
        if (droneType().fixedWing) ring -= 48;   // a plane cannot stop: leave room for the turn back home before it leaves the ticking area
        return Math.min(droneType().range, Math.max(48, ring));
    }
    private double groundY() { return level().getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(getX()), Mth.floor(getZ())); }
    private static float approachAngle(float cur, float tgt, float max) { return cur + Mth.clamp(Mth.wrapDegrees(tgt - cur), -max, max); }

    public ItemStack toItem(float battery) {
        ItemStack s = new ItemStack(droneType().item());
        DroneItem.setBattery(s, battery);
        return s;
    }

    @Override public Component getTypeName() { return droneType().item().getDescription(); }

    // ------------------------------------------------------------------ interaction
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        boolean mine = owner != null && owner.equals(player.getUUID());
        if (level().isClientSide) return mine ? InteractionResult.SUCCESS : InteractionResult.PASS;
        ServerPlayer sp = (ServerPlayer) player;
        if (!mine && !(owner != null && net.indcomplex.property.CompanyLand.shared(level(), blockPosition(), owner, sp.getUUID()))) { sp.displayClientMessage(Component.literal("That is not your drone"), true); return InteractionResult.CONSUME; }
        ItemStack held = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (held.isEmpty()) { pickUp(sp); return InteractionResult.CONSUME; }
            return InteractionResult.PASS;
        }
        if (held.getItem() instanceof DroneControllerItem) DroneControllerItem.linkAndFly(sp, held, this);
        DroneControl.tryEnter(sp, this);
        return InteractionResult.CONSUME;
    }

    private void pickUp(ServerPlayer sp) {
        if (pilot != null && !pilot.equals(sp.getUUID())) return;
        Drones.log("PICKUP " + droneType() + " bat=" + Math.round(battery() * 100) + "%");
        ItemStack s = toItem(battery());
        if (!sp.getInventory().add(s)) sp.drop(s, false);
        sp.displayClientMessage(Component.literal("Picked up: battery " + Math.round(battery() * 100) + "%"), true);
        discard();
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (level().isClientSide || isRemoved()) return false;
        if (src.getEntity() != null && src.getEntity().getUUID().equals(owner) && src.getDirectEntity() == src.getEntity()) return false; // no accidental punching
        if (src.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) return false;
        health -= amount;
        level().broadcastEntityEvent(this, (byte) 2);
        if (health <= 0) shotDown(src.getEntity());
        return true;
    }
    @Override public void handleEntityEvent(byte id) { if (id == 2) hurtTime = 8; else super.handleEntityEvent(id); }

    // ------------------------------------------------------------------ the end of a drone
    private void effects(boolean big) {
        if (!(level() instanceof ServerLevel sl)) return;
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.1, getZ(), big ? 14 : 8, 0.25, 0.1, 0.25, 0.02);
        sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 0.1, getZ(), 6, 0.15, 0.05, 0.15, 0.03);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 0.5f, 1.7f);
    }
    private void releasePilot(int reason) { ServerPlayer p = pilotPlayer(); if (p != null) DroneControl.exit(p, reason); else pilot = null; }

    /** shot down / crashed: drops as its item with 0 battery (scrap for the single-use FPV) */
    public void shotDown(Entity by) {
        if (!(level() instanceof ServerLevel sl) || isRemoved()) return;
        Drones.log("SHOT DOWN " + droneType() + " by " + (by == null ? "?" : by.getName().getString()));
        effects(true);
        releasePilot(4);
        ItemStack drop = droneType() == DroneType.FPV ? new ItemStack(Printing.DRONE_FRAME.get()) : toItem(0f);
        sl.addFreshEntity(new ItemEntity(sl, getX(), getY() + 0.1, getZ(), drop));
        Player o = ownerPlayer();
        if (o != null) o.displayClientMessage(Component.literal("Your " + droneType().title().toLowerCase() + " was lost"), true);
        discard();
    }

    /** FPV: explode (hurts entities within ~3 m, breaks NO blocks). Inside a protected area it just drops dead. */
    public void detonate() {
        if (!(level() instanceof ServerLevel sl) || isRemoved()) return;
        if (Hooks.protectedArea.is(sl, blockPosition())) {
            Drones.log("FPV in protected area: dropped dead, no explosion");
            effects(false);
            releasePilot(4);
            sl.addFreshEntity(new ItemEntity(sl, getX(), getY() + 0.1, getZ(), new ItemStack(Printing.DRONE_FRAME.get())));
            Player o = ownerPlayer();
            if (o != null) o.displayClientMessage(Component.literal("Protected area: the FPV drone's charge is locked out and it drops dead"), true);
            discard();
            return;
        }
        Drones.log("FPV DETONATE at " + blockPosition().toShortString());
        Player o = ownerPlayer();
        java.util.List<LivingEntity> victims = !(o instanceof ServerPlayer by) ? java.util.List.of()
                : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(3.5), e -> net.indcomplex.security.CrimeVictim.is(e, by));
        if (o instanceof ServerPlayer by)
            for (var i : sl.getEntitiesOfClass(net.indcomplex.crime.Insurgent.class, getBoundingBox().inflate(3.5))) i.provoke(by);
        releasePilot(4);
        Vec3 p = position();
        sl.explode(this, sl.damageSources().explosion(this, o), net.indcomplex.core.Dmg.calc(this, o), p.x, p.y + 0.1, p.z, 1.5f, false, Level.ExplosionInteraction.NONE);
        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION, p.x, p.y + 0.3, p.z, 6, 0.8, 0.5, 0.8, 0.0);
        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, p.x, p.y + 0.3, p.z, 40, 0.5, 0.4, 0.5, 0.08);
        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, p.x, p.y + 0.5, p.z, 25, 0.6, 0.5, 0.6, 0.04);
        if (o instanceof ServerPlayer by && victims.stream().anyMatch(v -> !((v instanceof net.indcomplex.security.SecurityGuard || v instanceof net.indcomplex.law.PoliceOfficer) && v.isAlive() && net.indcomplex.security.CrimeVictim.stray(v, by)))) {
            net.indcomplex.security.Wanted.because(by, "your drone blew up beside people");
            Hooks.alarm.raise(sl, blockPosition(), o, 24);
        }
        for (LivingEntity v : sl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(p, p).inflate(6)))
            if (!(v instanceof Player)) Drones.log("FPV blast victim " + v.getType().getDescriptionId() + " dist=" + Math.round(v.position().distanceTo(p) * 10) / 10.0 + " m health=" + v.getHealth() + (v.isAlive() ? "" : " DEAD"));
        discard();
    }

    private void crash() {
        if (!(level() instanceof ServerLevel sl)) return;
        Drones.log("CRASH " + droneType() + " speed=" + Math.round(speed) + " pitch=" + Math.round(getXRot()) + " roll=" + Math.round(bank()));
        effects(true);
        releasePilot(4);
        sl.addFreshEntity(new ItemEntity(sl, getX(), getY() + 0.1, getZ(), toItem(0f)));
        Player o = ownerPlayer();
        if (o != null) o.displayClientMessage(Component.literal("Your recon UAV crashed (land it slowly, nose level, wings level)"), true);
        discard();
    }

    private void landNow() {
        Drones.log("LANDED " + droneType() + " at " + blockPosition().toShortString() + " speed=" + Math.round(speed) + " pitch=" + Math.round(getXRot()) + " roll=" + Math.round(bank()));
        setLanded(true); vel = Vec3.ZERO; speed = 0; entityData.set(D_ROLL, 0f); setXRot(0); entityData.set(D_THRUST, 0f);
        ServerPlayer p = pilotPlayer();
        if (p != null) { p.displayClientMessage(Component.literal(droneType().fixedWing ? "Landed. Sneak + right-click to pick it up" : "Landed"), true); DroneControl.exit(p, 3); }
    }

    @Override public void remove(RemovalReason reason) {
        if (!level().isClientSide && pilot != null) releasePilot(4);
        super.remove(reason);
    }

    // ------------------------------------------------------------------ flight
    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) { clientTick(); return; }
        serverTick();
    }

    private void clientTick() {
        if (tickCount > 1) {
            double dx = getX() - lastCx, dy = getY() - lastCy, dz = getZ() - lastCz;
            speedMs = Mth.lerp(0.5, speedMs, Math.sqrt(dx * dx + dy * dy + dz * dz) * 20.0);
        }
        lastCx = getX(); lastCy = getY(); lastCz = getZ();
        propSpinO = propSpin;
        bankO = bankCur; bankCur = bank();
        float th = thrust();
        if (!isLanded()) propSpin += 55f + th * 95f;
        if (hurtTime > 0) hurtTime--;
    }

    private void serverTick() {
        ServerLevel sl = (ServerLevel) level();
        DroneType t = droneType();
        int range = effectiveRange(sl);
        if (range != range()) entityData.set(D_RANGE, range);
        ServerPlayer pp = pilotPlayer();
        if (pilot != null && (pp == null || DroneControl.droneOf(pp) != this)) { pilot = null; entityData.set(D_PILOTED, false); pp = null; }
        boolean piloted = pp != null;
        boolean fresh = piloted && tickCount - lastInputTick < 8;
        double dist = distanceToHome();
        if (piloted && dist > range) {   // range limit: hover (quads) / turn for home (UAV) and drop the pilot back into their body
            pp.displayClientMessage(Component.literal("Signal lost: out of range"), true);
            DroneControl.exit(pp, 1);
            piloted = false; fresh = false;
            if (t.fixedWing) rangeReturn = true;
        }
        if (rangeReturn && dist < range * 0.7) rangeReturn = false;
        boolean powered = battery() > 0.0005f;
        boolean low = powered && battery() < 0.15f;
        boolean returning = t.fixedWing && (rangeReturn || low) && !isLanded();
        if (returning != autoReturn()) entityData.set(D_RETURN, returning);
        if (!fresh) { inFwd = inStr = inUp = 0; }
        boolean action = actionPending; actionPending = false;
        if (action && t == DroneType.FPV && piloted) { detonate(); return; }

        if (!isLanded() && powered) setBattery(battery() - 1f / t.batteryTicks());
        if (!powered && piloted && isLanded()) DroneControl.exit(pp, 3);

        if (t.fixedWing) tickUav(fresh, powered, returning); else tickQuad(t, fresh, powered, piloted);
        float th = isLanded() ? 0f : t.fixedWing ? Mth.clamp(speed / 35f, 0.2f, 1f) : Mth.clamp(0.3f + (float) (vel.length() * 20.0 / t.topSpeed) * 0.7f + Math.max(0, inUp) * 0.2f, 0.3f, 1f);
        if (!powered && !isLanded()) th *= 0.15f;
        if (Math.abs(th - thrust()) > 0.03f) entityData.set(D_THRUST, th);
        setDeltaMovement(vel);
    }

    // ---- quad + FPV: velocity flight, hover when sticks are released
    private void tickQuad(DroneType t, boolean fresh, boolean powered, boolean piloted) {
        boolean fpv = t == DroneType.FPV;
        float yawT = fresh ? inYaw : getYRot();
        if (isLanded()) {
            vel = Vec3.ZERO;
            if (fresh) setYRot(approachAngle(getYRot(), yawT, 20f));
            if (fresh && powered && (inUp > 0.1f || Math.abs(inFwd) + Math.abs(inStr) > 0.1f)) { setLanded(false); setPos(getX(), getY() + 0.05, getZ()); }
            else return;
        }
        setYRot(approachAngle(getYRot(), yawT, fpv ? 45f : 16f));
        if (fresh) setXRot(approachAngle(getXRot(), Mth.clamp(inPitch, -85, 85), fpv ? 40f : 25f));
        else setXRot(approachAngle(getXRot(), 0, 4f));
        if (!piloted && !isLanded()) idleTicks++; else idleTicks = 0;
        double sp = t.topSpeed / 20.0;
        Vec3 target;
        if (!powered) target = new Vec3(vel.x * 0.92, -2.6 / 20.0, vel.z * 0.92);
        else if (!fresh) target = new Vec3(0, idleTicks > 600 ? -1.6 / 20.0 : 0, 0);
        else {
            float yr = getYRot() * Mth.DEG_TO_RAD;
            Vec3 f = fpv ? calculateViewVector(getXRot(), getYRot()) : new Vec3(-Mth.sin(yr), 0, Mth.cos(yr));
            Vec3 l = new Vec3(Mth.cos(yr), 0, Mth.sin(yr));
            Vec3 h = f.scale(inFwd).add(l.scale(inStr));
            if (h.lengthSqr() > 1) h = h.normalize();
            target = h.scale(sp).add(0, inUp * t.climb / 20.0, 0);
        }
        double k = fpv ? 0.22 : 0.12;
        Vec3 before = position();
        Vec3 want = vel.add(target.subtract(vel).scale(k));
        double impact = want.length() * 20.0;
        vel = want;
        move(MoverType.SELF, vel);
        Vec3 moved = position().subtract(before);
        boolean hit = horizontalCollision || verticalCollision;
        if (Math.abs(moved.x - vel.x) > 1e-4) vel = new Vec3(0, vel.y, vel.z);
        if (Math.abs(moved.z - vel.z) > 1e-4) vel = new Vec3(vel.x, vel.y, 0);
        if (Math.abs(moved.y - vel.y) > 1e-4) vel = new Vec3(vel.x, 0, vel.z);
        if (fpv && !isRemoved()) {
            boolean thing = false;
            if (impact > 8) {
                AABB box = getBoundingBox().minmax(getBoundingBox().move(moved.reverse())).inflate(0.35);   // swept path: 25 m/s is 1.25 m per tick, so never tunnel through a target
                for (Entity e : level().getEntities(this, box, e -> e != this && e.isAlive() && !(e instanceof ItemEntity) && !(e instanceof DroneEntity)
                        && !e.getUUID().equals(owner) && (e instanceof LivingEntity || e.isPickable()))) { thing = true; break; }
            }
            if ((hit && impact > 7) || thing) { detonate(); return; }
        }
        if (!isRemoved() && onGround() && (!fresh || (inUp <= 0.05f && Math.abs(inFwd) + Math.abs(inStr) < 0.1f) || !powered)) landNow();
    }

    // ---- fixed-wing UAV: always flying 15-35 m/s, banks to turn, lands by flying slowly into flat ground
    private void tickUav(boolean fresh, boolean powered, boolean returning) {
        if (isLanded()) { vel = Vec3.ZERO; return; }
        float yaw = getYRot(), pitch = getXRot(), roll = bank();
        float rollT, pitchT, thr = throttle();
        Player o = ownerPlayer();
        Vec3 homePos = o != null ? o.position() : home;
        double agl = getY() - groundY();
        boolean flare = false;
        if (!powered) { rollT = 0; pitchT = 11f; thr = 0; flare = true; }
        else if (returning) {
            double dx = homePos.x - getX(), dz = homePos.z - getZ(), d = Math.hypot(dx, dz);
            float want = (float) Math.toDegrees(Math.atan2(-dx, dz));
            rollT = Mth.clamp(-Mth.wrapDegrees(want - yaw) * 1.2f, -50f, 50f);
            if (d > 35) { pitchT = Mth.clamp((float) ((getY() - (homePos.y + 14)) * 0.5), -14f, 14f); thr = 0.45f; }
            else {
                double gy = level().getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(homePos.x), Mth.floor(homePos.z));
                pitchT = Mth.clamp((float) Math.toDegrees(Math.atan2(getY() - gy - 0.6, Math.max(d, 3))), 5f, 14f); thr = 0; flare = true;
            }
        } else if (fresh) {
            rollT = inStr * 55f;
            pitchT = Mth.clamp(inPitch, -42f, 42f);
            thr = Mth.clamp(thr + inFwd * 0.012f, 0f, 1f);
            flare = thr < 0.12f;
        } else { // nobody flying: loiter in a lazy circle, hold altitude
            rollT = 20f;
            pitchT = Mth.clamp((float) ((getY() - holdAlt) * 0.7), -12f, 12f);
        }
        if (flare) rollT = Mth.clamp(rollT, -(float) Math.max(4.0, agl * 3.0), (float) Math.max(4.0, agl * 3.0));   // wings level for the touchdown
        if (Math.abs(thr - throttle()) > 0.005f) entityData.set(D_THROTTLE, thr);
        double minSp = (flare && agl < 8) ? 6.0 : (powered ? 15.0 : 6.0);
        double tgt = !powered ? 7.5 : (flare && agl < 8) ? 6.5 + agl * 0.8 : 15.0 + thr * 20.0 + pitch * 0.12;
        tgt = Mth.clamp(tgt, minSp, 40.0);
        speed += (float) ((tgt - speed) * 0.06);
        roll += (rollT - roll) * 0.10f;
        pitch += (pitchT - pitch) * 0.12f;
        yaw -= (float) (Math.toDegrees(9.81 * Math.tan(Math.toRadians(roll)) / Math.max(speed, 8f)) / 20.0);
        setRot(yaw, pitch);
        entityData.set(D_ROLL, roll);
        vel = calculateViewVector(pitch, yaw).scale(speed / 20.0);
        move(MoverType.SELF, vel);
        if (verticalCollision || horizontalCollision) {
            boolean soft = verticalCollision && !horizontalCollision && onGround() && speed <= 13.5f && Math.abs(roll) < 28f && pitch > -8f && pitch < 32f;
            if (soft) landNow(); else crash();
        }
    }

    // ------------------------------------------------------------------ save
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(D_TYPE, tag.getInt("type"));
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        setBattery(tag.contains("bat") ? tag.getFloat("bat") : 1f);
        setLanded(tag.getBoolean("landed"));
        health = tag.contains("hp") ? tag.getFloat("hp") : droneType().health;
        home = new Vec3(tag.getDouble("hx"), tag.getDouble("hy"), tag.getDouble("hz"));
        speed = tag.getFloat("spd"); holdAlt = tag.contains("hold") ? tag.getDouble("hold") : getY();
        entityData.set(D_THROTTLE, tag.contains("thr") ? tag.getFloat("thr") : 0.5f);
        entityData.set(D_ROLL, tag.getFloat("roll"));
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("type", droneType().ordinal());
        if (owner != null) tag.putUUID("owner", owner);
        tag.putFloat("bat", battery()); tag.putBoolean("landed", isLanded()); tag.putFloat("hp", health);
        tag.putDouble("hx", home.x); tag.putDouble("hy", home.y); tag.putDouble("hz", home.z);
        tag.putFloat("spd", speed); tag.putDouble("hold", holdAlt); tag.putFloat("thr", throttle()); tag.putFloat("roll", bank());
    }
}
