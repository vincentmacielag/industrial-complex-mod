/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.indcomplex.vehicles2.V2;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Shared vehicle plumbing: health + repair, seats, damage, wreck drop, multiplayer lerp, input flags, client visual state. */
public abstract class VehicleBase extends Entity {
    protected static final EntityDataAccessor<Float> HEALTH = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.FLOAT);
    protected static final EntityDataAccessor<Integer> FLAGS = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.INT);
    protected static final EntityDataAccessor<Float> THROTTLE = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.FLOAT);
    protected static final EntityDataAccessor<String> FACTION = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.STRING);
    protected static final EntityDataAccessor<Integer> NUM = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.INT);
    protected static final EntityDataAccessor<Float> AIM_YAW = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.FLOAT);
    protected static final EntityDataAccessor<Float> AIM_PITCH = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.FLOAT);
    protected static final EntityDataAccessor<Float> FUEL = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.FLOAT);
    protected static final EntityDataAccessor<Integer> DMG = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.INT);
    protected static final EntityDataAccessor<Integer> AMMO = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.INT);
    protected static final EntityDataAccessor<Integer> AMMO2 = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.INT);
    protected static final EntityDataAccessor<String> MODEL_ID = SynchedEntityData.defineId(VehicleBase.class, EntityDataSerializers.STRING);
    public static final int F_ENGINE = 1, F_DOORS = 4, F_GEAR = 8, F_AB = 16, F_FIRE = 32, F_BURN = 64;

    /** client -> server input bits */
    public static final int IN_FIRE = 1, IN_MISSILE = 2, IN_HORN = 4, IN_UP = 8, IN_DOWN = 16, IN_ACTION = 32, IN_BOOST = 64, IN_BRAKE = 128;

    private int lerpSteps;
    private double lerpX, lerpY, lerpZ, lerpYRot, lerpXRot;
    private int hornCooldown;
    public int hurtFlash;
    /** dev/AI drive inputs for an unmanned vehicle (server) */
    public float aiFwd, aiSteer, aiPitch;
    /** server: latest input bits and throttle from the driver; client (local driver): same values for local physics */
    public int inFlags, prevInFlags;
    public float inThrottle;

    // client render state
    public float visSpeed, prevVisSpeed, wheelAngle, prevWheelAngle, steerVis, prevSteerVis;
    public float pitchVis, prevPitchVis, rollVis, prevRollVis, bobVis, prevBobVis, pitchVel, rollVel, bobVel;
    public float rotorAngle, prevRotorAngle, rotorSpeed, gearProg = 1, prevGearProg = 1, recoil, prevRecoil;
    public float turretYaw, prevTurretYaw, gunPitch, prevGunPitch, doorProg, prevDoorProg;
    private boolean soundStarted;
    protected double lastVisSpeedSigned;
    protected Vec3 prevMotionVec = Vec3.ZERO;

    protected VehicleBase(EntityType<?> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
        double[][] ps = partSpec();
        if (ps != null) { parts = new VehiclePart[ps.length]; for (int i = 0; i < ps.length; i++) parts[i] = new VehiclePart(this, (float) ps[i][0], (float) ps[i][1], (float) ps[i][2]); }
    }
    /** uniform scale applied to the pixel-modelled geometry (and to model-space offsets); 1 block = 1 m */
    public float modelScale() { return 1f; }
    /** long vehicles: {zOffsetBlocks, width, height} hit/click segments (null = single box). Must not use instance state. */
    /** third-person camera distance (~0.8 x length) */
    public float cameraDistance() { return 4.0f + modelScale() * 1.5f; }
    protected double[][] partSpec() { return null; }
    protected VehiclePart[] parts;
    @Override public boolean isMultipartEntity() { return parts != null; }
    @Override public net.neoforged.neoforge.entity.PartEntity<?>[] getParts() { return parts; }
    @Override public void setId(int id) { super.setId(id); if (parts != null) for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1); }
    protected void movePartsNow() {
        if (parts == null) return;
        for (VehiclePart p : parts) { Vec3 w = position().add(new Vec3(0, 0, p.off).yRot(-getYRot() * Mth.DEG_TO_RAD)); p.setPos(w.x, w.y, w.z); p.xo = p.xOld = w.x; p.zo = p.zOld = w.z; p.yo = p.yOld = w.y; }
    }

    // ------------------------------------------------------------ tuning
    public abstract float maxHealth();
    public abstract double maxSpeed();
    public abstract int maxSeats();
    /** Seat position (blocks) in model space (x left+, y up, z forward+): where the passenger's feet are. */
    protected abstract Vec3 seatOffset(int i);
    /** seat feet position in metres (model offset times scale), for the first-person cockpit frame */
    public Vec3 seatPos(int i) { return seatOffset(Math.max(0, Math.min(i, maxSeats() - 1))).scale(modelScale()); }
    public abstract Item vehicleItem();
    /** damage multiplier (1 = normal, 0.25 = armored) */
    public float armor() { return 1f; }
    public double cullRadius() { return 3.0; }
    /** third person distance in blocks */
    public float chaseDistance() { return Math.max(cameraDistance(), (float) (cullRadius() * 1.9 + 5)); }
    /** false: first person draws the vehicle itself instead of the car cockpit frame */
    public boolean cockpitFrame() { return true; }
    public float engineSoundPitch() { return 0.7f; }
    public boolean boardable() { return true; }
    public boolean ownsStorage() { return false; }
    public Container storage() { return null; }
    public boolean controlsByPlayer() { return true; }
    public float hornPitch() { return 1.7f; }
    /** false: the fuel pump and the jerrycan leave it alone (battery vehicles) */
    public boolean takesFuel() { return true; }
    public String fuelName() { return "FUEL"; }
    public net.minecraft.sounds.SoundEvent engineSound() { return ModSounds.BOAT_ENGINE_LOOP.get(); }
    /** extra seat/driver permissions */
    protected boolean driverSeatIsPlayerOnly() { return true; }

    // ------------------------------------------------------------ data
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(HEALTH, maxHealth()); b.define(FLAGS, 0); b.define(THROTTLE, 0f);
        b.define(FACTION, ""); b.define(NUM, 0); b.define(AIM_YAW, 0f); b.define(AIM_PITCH, 0f);
        b.define(FUEL, V2.capacity(this)); b.define(DMG, 0); b.define(AMMO, V2.maxAmmo(this)); b.define(AMMO2, V2.maxAmmo2(this));
        b.define(MODEL_ID, "");
    }
    public float burnAcc;
    public float fuel() { return entityData.get(FUEL); }
    public float fuelCap() { return V2.capacity(this); }
    public void setFuel(float f) { f = Mth.clamp(f, 0, fuelCap()); if (Math.abs(f - entityData.get(FUEL)) > 0.001f) entityData.set(FUEL, f); }
    public int dmg() { return entityData.get(DMG); }
    public boolean hasDmg(int bit) { return (entityData.get(DMG) & bit) != 0; }
    public void setDmg(int bits) { if (bits != entityData.get(DMG)) entityData.set(DMG, bits); }
    public int ammo() { return entityData.get(AMMO); }
    public int ammo2() { return entityData.get(AMMO2); }
    public void setAmmo(int a) { a = Mth.clamp(a, 0, Math.max(0, V2.maxAmmo(this))); if (a != entityData.get(AMMO)) entityData.set(AMMO, a); }
    public void setAmmo2(int a) { a = Mth.clamp(a, 0, Math.max(0, V2.maxAmmo2(this))); if (a != entityData.get(AMMO2)) entityData.set(AMMO2, a); }
    /** refill every magazine (ammo crate); aircraft with missile racks also reload them */
    public void rearmAll() { setAmmo(V2.maxAmmo(this)); setAmmo2(V2.maxAmmo2(this)); }
    /** a player drives it: only then does it burn fuel (NPC vehicles never need fuel) */
    public boolean needsFuel() { return getControllingPassenger() instanceof Player; }
    public boolean burning() { return flag(F_BURN); }
    /** engine not producing power: out of fuel, destroyed engine, or burning */
    public boolean engineOut() { return (needsFuel() && fuel() <= 0.01f) || hasDmg(V2.ENG_DEAD) || hasDmg(V2.ROTOR) || burning(); }
    /** 0..1 power factor of a damaged engine (stutters now and then) */
    public float enginePower() {
        if (engineOut()) return 0f;
        if (hasDmg(V2.ENG)) return (tickCount % 150) < 22 ? 0f : 0.55f;
        return 1f;
    }
    private int burnTicks;
    public float health() { return entityData.get(HEALTH); }
    public void setHealth(float h) { entityData.set(HEALTH, Mth.clamp(h, 0, maxHealth())); }
    public int flags() { return entityData.get(FLAGS); }
    public boolean flag(int f) { return (flags() & f) != 0; }
    public void setFlag(int f, boolean on) {
        int cur = entityData.get(FLAGS);
        int n = on ? cur | f : cur & ~f;
        if (n != cur) entityData.set(FLAGS, n);
    }
    // ------------------------------------------------------------ factions / NPC crews (added for the army vehicles)
    /** nation this vehicle belongs to ("" = a normal player vehicle) */
    public String faction() { return entityData.get(FACTION); }
    public String modelId() { return entityData.get(MODEL_ID); }
    public void setModelId(String id) { entityData.set(MODEL_ID, id == null ? "" : id); }
    public int markNumber() { return entityData.get(NUM); }
    public static final String STOLEN_TAG = "indcomplex_stolen";
    public boolean isStolen() { return getTags().contains(STOLEN_TAG); }
    /** an NPC army vehicle nobody has stolen yet: NPC-driven, hotwire to take it */
    public boolean isLocked() { return !faction().isEmpty() && !isStolen() && !owned; }
    public boolean owned;
    public String defenseOrigin = "";   // 043 defense_industry: preserved across place -> drive -> save -> load -> packUp
    public void setFaction(String f, int num) { entityData.set(FACTION, f == null ? "" : f); entityData.set(NUM, num); }
    /** faction paint colour (ARGB) or 0 */
    public int markColor() { return isLocked() ? Hooks.factionColor.argb(faction()) | 0xFF000000 : 0; }
    public float aimYaw() { return entityData.get(AIM_YAW); }
    public float aimPitch() { return entityData.get(AIM_PITCH); }
    protected void setAim(float yaw, float pitch) { entityData.set(AIM_YAW, yaw); entityData.set(AIM_PITCH, pitch); }
    /** true if this passenger seat controls a weapon (its client sends the fire bits) */
    public boolean gunnerSeat(int seat) { return false; }

    public String factionName() { String f = faction(); return f.isEmpty() ? f : Character.toUpperCase(f.charAt(0)) + f.substring(1).replace('_', ' '); }
    public boolean npcPatrol;
    public Vec3 warGoal; public java.util.function.Predicate<LivingEntity> warHostile;
    public void warOrders(Vec3 goal, java.util.function.Predicate<LivingEntity> hostile) {
        warGoal = goal; warHostile = hostile; npcPatrol = true;
        if (patrolKind() == 0) { wps.clear(); wps.add(goal); wpi = 0; } else startPatrol(goal);
    }
    protected final java.util.List<Vec3> wps = new java.util.ArrayList<>();
    protected int wpi;
    protected java.util.UUID attackerId;
    protected long attackerTime;
    protected Entity npcTarget;
    /** set by a heavy-lift helicopter while it carries this vehicle */
    public int slungBy;
    /** 0 ground, 1 helicopter, 2 jet */
    protected int patrolKind() { return 0; }
    protected double npcRange() { return 45; }
    protected boolean chasesTarget() { return false; }
    /** can this unit shoot at / chase a stolen vehicle? */
    protected boolean canEngageVehicles() { return chasesTarget(); }
    protected double patrolAltitude() { return 25; }
    /** NPC fire control: called every tick while a hostile player is in range */
    protected void npcCombat(Entity target) {}

    /** NPC patrol loop around c (ground: r=22 circle, helicopter: r=40 orbit, jet: 220x100 racetrack) */
    public void startPatrol(Vec3 c) {
        npcPatrol = true; wps.clear(); wpi = 0;
        int k = patrolKind();
        if (k == 2) {
            double[][] p = {{-110, -50}, {110, -50}, {110, 50}, {-110, 50}};
            for (double[] q : p) wps.add(c.add(q[0], 0, q[1]));
        } else {
            double r = k == 1 ? 40 : 22;
            for (int i = 0; i < 8; i++) { double a = i * Math.PI / 4; wps.add(c.add(Math.cos(a) * r, 0, Math.sin(a) * r)); }
        }
    }
    public java.util.UUID lastAttacker() { return attackerId; }   // 043 war
    public void markHostile(Player p) { attackerId = p.getUUID(); attackerTime = level().getGameTime(); }

    protected Entity findTarget() {
        if (!(level() instanceof ServerLevel)) return null;
        if (warHostile != null) {
            Entity wb = null; double wd = Double.MAX_VALUE;
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(npcRange()), x -> (Entity) x != this && x.isAlive() && !hasPassenger(x) && warHostile.test(x))) {
                double d = le.distanceToSqr(this); if (d < wd) { wd = d; wb = le; }
            }
            return wb;
        }
        Entity best = null; double bd = Double.MAX_VALUE;
        // stolen vehicles of our own nation: engage out to 128; ground units only chase ground vehicles
        for (VehicleBase vb : level().getEntitiesOfClass(VehicleBase.class, getBoundingBox().inflate(128), x -> x != this && x.isStolen() && faction().equals(x.faction()))) {
            if (patrolKind() == 0 && !(vb instanceof LandVehicle)) continue;
            if (!canEngageVehicles()) continue;
            double d = vb.distanceToSqr(this);
            if (d < bd) { bd = d; best = vb; }
        }
        for (Player p : level().getEntitiesOfClass(Player.class, getBoundingBox().inflate(npcRange()), pl -> !pl.isSpectator() && pl.isAlive() && !net.indcomplex.rules.Rules.isSpared(pl))) {
            boolean hostile = attackerId != null && attackerId.equals(p.getUUID()) && level().getGameTime() - attackerTime < 2400;
            if (!hostile && p instanceof ServerPlayer sp) hostile = Hooks.standing.get(sp, faction()) <= -40;
            if (!hostile || hasPassenger(p)) continue;
            double d = p.distanceToSqr(this);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    private void npcTick() {
        if (tickCount % 10 == 0) npcTarget = findTarget();
        double lim = npcTarget instanceof VehicleBase ? 200 : npcRange() * 1.2;
        if (npcTarget != null && (!npcTarget.isAlive() || npcTarget.distanceToSqr(this) > lim * lim)) npcTarget = null;
        if (npcTarget != null) npcCombat(npcTarget);
        Vec3 goal = null; double goalY = 0; double arrive = 6;
        int k = patrolKind();
        if (npcTarget != null && npcPatrol && (chasesTarget() || (k == 0 && npcTarget instanceof LandVehicle && canEngageVehicles()))) { goal = npcTarget.position(); goalY = npcTarget.getY() + (k == 2 ? 30 : 14); arrive = 0; }
        else if (npcPatrol && !wps.isEmpty()) {
            goal = wps.get(wpi);
            double ddx = goal.x - getX(), ddz = goal.z - getZ();
            if (ddx * ddx + ddz * ddz < (k == 2 ? 30 : k == 1 ? 10 : 6) * (k == 2 ? 30 : k == 1 ? 10 : 6)) { wpi = (wpi + 1) % wps.size(); goal = wps.get(wpi); }
            goalY = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, Mth.floor(goal.x), Mth.floor(goal.z)) + patrolAltitude();
        }
        if (goal == null) { aiFwd = 0; aiSteer = 0; aiPitch = 0; return; }
        double dx = goal.x - getX(), dz = goal.z - getZ();
        float diff = Mth.wrapDegrees((float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG) - getYRot());
        if (k == 0) {
            aiSteer = Mth.clamp(-diff / 18f, -1f, 1f);
            aiFwd = Math.abs(diff) > 70 ? 0.15f : 0.4f;
            if (npcTarget != null && npcTarget.distanceToSqr(this) < 30 * 30) aiFwd = 0;
            if (warGoal != null && dx * dx + dz * dz < 18 * 18) aiFwd = 0;
        } else if (k == 1) {
            aiSteer = Mth.clamp(-diff / 20f, -1f, 1f);
            aiFwd = Math.abs(diff) > 45 ? 0.05f : 0.45f;
            if (npcTarget != null && Math.sqrt(dx * dx + dz * dz) < 28) aiFwd = 0;
            aiPitch = Mth.clamp((float) (goalY - getY()) * 0.25f, -1f, 1f);
        } else {
            aiSteer = Mth.clamp(diff / 3f, -1.2f, 1.2f);
            aiFwd = 0.75f;
            int ahead = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                    Mth.floor(getX() - Math.sin(getYRot() * Mth.DEG_TO_RAD) * 40), Mth.floor(getZ() + Math.cos(getYRot() * Mth.DEG_TO_RAD) * 40));
            goalY = Math.max(goalY, ahead + 22);
            aiPitch = Mth.clamp((float) (getY() - goalY) * 0.3f, -22f, 20f);
        }
    }

    public float syncedThrottle() { return entityData.get(THROTTLE); }
    public void setSyncedThrottle(float t) { if (Math.abs(entityData.get(THROTTLE) - t) > 0.01f) entityData.set(THROTTLE, t); }

    @Override protected void readAdditionalSaveData(CompoundTag t) {
        if (t.contains("Health")) entityData.set(HEALTH, t.getFloat("Health"));
        if (t.contains("Flags")) entityData.set(FLAGS, t.getInt("Flags") & (F_DOORS));
        owned = t.getBoolean("Owned");
        defenseOrigin = t.getString(net.indcomplex.defense.industry.DefenseOrigin.NBT_ORIGIN);
        if (t.contains("Fuel")) entityData.set(FUEL, t.getFloat("Fuel"));
        if (t.contains("Dmg")) entityData.set(DMG, t.getInt("Dmg"));
        if (t.contains("Ammo")) { entityData.set(AMMO, t.getInt("Ammo")); entityData.set(AMMO2, t.getInt("Ammo2")); }
        if (t.contains("Faction")) { setFaction(t.getString("Faction"), t.getInt("Num")); if (t.getBoolean("Patrol") && !isStolen() && !owned) startPatrol(position()); }
        if (t.contains("ModelId")) setModelId(t.getString("ModelId"));
        if (modelId().isEmpty()) {
            for (String tag : getTags()) {
                if (tag.startsWith("indc_air:")) { setModelId(tag.substring(9)); break; }
                if (tag.startsWith("indc_ground:")) { setModelId(tag.substring(12)); break; }
            }
            if (modelId().isEmpty() && this instanceof Fighter f && getTags().contains(Fighter.DISPLAY_TAG) && level() instanceof net.minecraft.server.level.ServerLevel sl) {
                net.indcomplex.world.ParkedJets.assignDoctrine(sl, f);
            }
        }
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        t.putFloat("Health", health());
        t.putInt("Flags", flags());
        t.putBoolean("Owned", owned);
        if (!defenseOrigin.isEmpty()) t.putString(net.indcomplex.defense.industry.DefenseOrigin.NBT_ORIGIN, defenseOrigin);
        t.putFloat("Fuel", fuel()); t.putInt("Dmg", dmg()); t.putInt("Ammo", ammo()); t.putInt("Ammo2", ammo2());
        t.putString("Faction", faction()); t.putInt("Num", markNumber()); t.putBoolean("Patrol", npcPatrol);
        if (!modelId().isEmpty()) t.putString("ModelId", modelId());
    }

    // ------------------------------------------------------------ plumbing
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isEffectiveAi() { return !level().isClientSide; }
    @Override public boolean fireImmune() { return true; }
    @Override protected Component getTypeName() { return Component.translatable(vehicleItem().getDescriptionId()); }
    @Override public ItemStack getPickResult() { return new ItemStack(vehicleItem()); }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(cullRadius()); }
    @Override public boolean causeFallDamage(float f, float m, DamageSource s) { return false; }
    @Override protected void checkFallDamage(double y, boolean onGround, BlockState st, BlockPos pos) { fallDistance = 0; }
    @Override public boolean canCollideWith(Entity e) { return e.canBeCollidedWith() && !isPassengerOfSameVehicle(e); }
    @Override public void push(Entity e) { if (e instanceof VehicleBase && e.getBoundingBox().minY < getBoundingBox().maxY) super.push(e); }

    @Override protected boolean canAddPassenger(Entity p) { return getPassengers().size() < maxSeats(); }
    @Override public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof Player p && controlsByPlayer() ? p : null;
    }
    protected int seatOf(Entity e) { return getPassengers().indexOf(e); }
    @Override protected Vec3 getPassengerAttachmentPoint(Entity e, EntityDimensions dims, float scale) {
        int i = Math.max(0, seatOf(e));
        Vec3 o = seatOffset(Math.min(i, maxSeats() - 1)).scale(modelScale());
        Vec3 r = o.yRot(-getYRot() * Mth.DEG_TO_RAD);
        return seatIsCushion() ? r.add(0, seatLift() + e.getVehicleAttachmentPoint(this).y, 0) : r;
    }
    public double seatLift() { return 0.6875 * (modelScale() - 1); }
    public boolean seatIsCushion() { return true; }
    @Override protected void positionRider(Entity p, Entity.MoveFunction cb) {
        super.positionRider(p, cb);
        if (p instanceof LivingEntity && getPassengers().indexOf(p) == 0) p.setYBodyRot(getYRot());
    }
    @Override public void onPassengerTurned(Entity e) { if (!keepPassengerFree(e)) e.setYBodyRot(getYRot()); }
    /** passengers that keep their own facing (turret gunner) */
    protected boolean keepPassengerFree(Entity e) { return false; }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity l) {
        double w = getBbWidth() * 0.5 + 0.9;
        double yr = -getYRot() * Mth.DEG_TO_RAD;
        int idx = Math.max(0, getPassengers().indexOf(l));
        for (int k = 0; k < 4; k++) {
            double side = ((idx + k) % 2 == 0 ? 1 : -1);
            Vec3 o = new Vec3(side * w, 0, (k / 2) * 1.2).yRot((float) yr);
            Vec3 pos = position().add(o);
            for (double dy : new double[]{0, 1, -1}) {
                AABB box = l.getBoundingBox().move(pos.x - l.getX(), pos.y + dy - l.getY(), pos.z - l.getZ());
                if (level().noCollision(l, box) && !level().noCollision(l, box.move(0, -0.6, 0).inflate(-0.2, 0, -0.2)))
                    return new Vec3(pos.x, pos.y + dy, pos.z);
            }
        }
        return new Vec3(getX(), getBoundingBox().maxY + 0.1, getZ());
    }

    @Override protected void removePassenger(Entity p) {
        super.removePassenger(p);
        if (!level().isClientSide && getPassengers().isEmpty()) { inFlags = 0; setFlag(F_FIRE, false); setFlag(F_AB, false); }
    }

    // ------------------------------------------------------------ stealing (hotwire) and keeping it
    private java.util.UUID hotwirer; private int hotwireTicks; private Vec3 hotwireFrom; private float hotwireHp;
    private Vec3 theftPoint; private int escapeTicks; private java.util.UUID thief;
    public static final int HOTWIRE_TICKS = 80;

    /** dev/test: fire the main weapon as if an NPC (overridden by armed vehicles) */
    public void devFire() {}
    private boolean devHot;
    public void devHotwire(ServerPlayer p) { devHot = true; startHotwire(p); }
    private boolean crook() { return net.indcomplex.underworld.Gang.is(this) || net.indcomplex.underworld.Gang.crew(faction()); }
    private void startHotwire(ServerPlayer p) {
        if (hotwirer != null) return;
        hotwirer = p.getUUID(); hotwireTicks = 0; hotwireFrom = p.position(); hotwireHp = p.getHealth();
        if (!crook()) { net.indcomplex.security.Wanted.because(p, faction().equals("ironclad") ? "you broke into an Ironclad Security vehicle" : "you broke into an army vehicle"); Hooks.alarm.raise((ServerLevel) level(), blockPosition(), p, 64); }
        p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.hotwire_start", "Hotwiring the %s... stay close", factionName()), true);
    }
    private void cancelHotwire(String why) {
        if (hotwirer == null) return;
        if (level() instanceof ServerLevel sl && sl.getServer().getPlayerList().getPlayer(hotwirer) instanceof ServerPlayer p)
            p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.hotwire_fail", "Hotwire interrupted (%s)", why), true);
        hotwirer = null; hotwireTicks = 0;
    }
    private void stealTick() {
        if (!(level() instanceof ServerLevel sl)) return;
        if (hotwirer != null) {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(hotwirer);
            if (p == null || !p.isAlive() || !isLocked()) { hotwirer = null; return; }
            if (!devHot && p.position().distanceToSqr(hotwireFrom) > 4) { cancelHotwire("moved away"); return; }
            if (p.getHealth() < hotwireHp - 0.01f) { cancelHotwire("you were hit"); return; }
            hotwireHp = p.getHealth();
            hotwireTicks++;
            if (hotwireTicks % 4 == 0) {
                int n = hotwireTicks * 12 / HOTWIRE_TICKS;
                p.displayClientMessage(Component.literal("Hotwiring  [" + "|".repeat(n) + "-".repeat(12 - n) + "]  " + hotwireTicks * 100 / HOTWIRE_TICKS + "%"), true);
            }
            if (hotwireTicks >= HOTWIRE_TICKS) {
                hotwirer = null; theftPoint = position(); thief = p.getUUID(); escapeTicks = 0;
                addTag(STOLEN_TAG); npcPatrol = false; npcTarget = null; aiFwd = 0; aiSteer = 0; aiPitch = 0;
                String type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath();
                for (Hooks.VehicleStolen l : Hooks.vehicleStolen) l.on(sl, this, faction(), type, p);
                p.startRiding(this);
                p.displayClientMessage(crook() ? Component.literal("Hotwired! No crime: it belonged to criminals.") : Component.translatableWithFallback("msg.indcomplex.hotwire_done", "Hotwired! The %s Army will come for it.", factionName()), true);
            }
        }
        if (isStolen() && tickCount % 20 == 0) {
            if (theftPoint == null) theftPoint = position();
            boolean far = position().distanceToSqr(theftPoint) > 400 * 400;
            if (far) for (VehicleBase o : level().getEntitiesOfClass(VehicleBase.class, getBoundingBox().inflate(400, 400, 400), x -> x != this && x.npcPatrol && faction().equals(x.faction()) && !x.isStolen())) { far = false; break; }
            escapeTicks = far ? escapeTicks + 20 : 0;
            if (escapeTicks >= 3600) {
                removeTag(STOLEN_TAG); owned = true; escapeTicks = 0;
                ServerPlayer p = thief == null ? null : sl.getServer().getPlayerList().getPlayer(thief);
                if (p != null) p.sendSystemMessage(Component.translatableWithFallback("msg.indcomplex.got_away", "You got away with the %s", getTypeName()));
            }
        }
    }

    // ------------------------------------------------------------ shared weapon helpers
    private int ammoShots;
    /** one round of the main magazine per shot; an empty magazine is refilled from rifle ammo in the shooter's inventory (`perItem` rounds each). creative / NPC = free. false = out of ammo */
    protected boolean consumeAmmo(Player p, int perItem) {
        if (p == null || p.getAbilities().instabuild || isLocked()) return true;
        if (V2.maxAmmo(this) > 0) {
            if (ammo() > 0) { setAmmo(ammo() - 1); return true; }
            if (V2.takeRifleAmmo(this, p, perItem)) { setAmmo(ammo() - 1); return true; }
            p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.no_ammo", "Out of rifle ammo"), true); return false;
        }
        net.minecraft.world.item.Item ammo = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", "rifle_ammo")).orElse(null);
        if (ammo == null) return true;
        if (ammoShots <= 0) {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++)
                if (p.getInventory().getItem(i).is(ammo)) { p.getInventory().getItem(i).shrink(1); ammoShots = perItem; break; }
            if (ammoShots <= 0) { p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.no_ammo", "Out of rifle ammo"), true); return false; }
        }
        ammoShots--;
        return true;
    }
    /** hitscan bullet with tracer; shooter null = NPC crew. Returns the hit point. */
    protected Vec3 hitscan(Vec3 from, Vec3 dir, double range, float dmg, Player shooter, float pitch) {
        if (!(level() instanceof ServerLevel sl)) return from;
        Vec3 to = from.add(dir.scale(range));
        net.minecraft.world.phys.BlockHitResult bh = sl.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this));
        Vec3 end = bh.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? to : bh.getLocation();
        String fac = faction();
        net.minecraft.world.phys.EntityHitResult eh = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(this, from, end, new AABB(from, end).inflate(1.0),
                e -> e.isPickable() && !e.isSpectator() && e != this && !(e instanceof VehiclePart vp0 && vp0.getParent() == this) && e.getRootVehicle() != getRootVehicle() && e != shooter
                        && !(e instanceof VehicleBase vb && !fac.isEmpty() && fac.equals(vb.faction()) && !vb.isStolen()), range * range);
        if (eh != null) {
            end = eh.getLocation();
            Entity t = eh.getEntity();
            t.hurt(shooter != null ? sl.damageSources().playerAttack(shooter) : sl.damageSources().generic(), dmg);
            if (t instanceof LivingEntity le) le.invulnerableTime = 0;
            sl.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 4, 0.1, 0.1, 0.1, 0.1);
        } else if (bh.getType() != net.minecraft.world.phys.HitResult.Type.MISS) sl.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 3, 0.05, 0.05, 0.05, 0.01);
        double len = end.subtract(from).length();
        Vec3 n = end.subtract(from).normalize();
        net.minecraft.core.particles.DustParticleOptions dust = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1f, 0.85f, 0.3f), 0.8f);
        for (double d = 0.8; d < len; d += 2.0) { Vec3 p = from.add(n.scale(d)); sl.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0); }
        sl.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 2, 0.05, 0.05, 0.05, 0.01);
        sl.playSound(null, from.x, from.y, from.z, ModSounds.GUN_RIFLE.get(), SoundSource.NEUTRAL, 1.5f, pitch + random.nextFloat() * 0.1f);
        return end;
    }
    /** model-space offset (blocks) to world position */
    protected Vec3 toWorld(double x, double y, double z) { return position().add(new Vec3(x, y, z).scale(modelScale()).yRot(-getYRot() * Mth.DEG_TO_RAD)); }

    // ------------------------------------------------------------ damage
    @Override public boolean isInvulnerableTo(DamageSource s) {
        return super.isInvulnerableTo(s) || s.is(DamageTypeTags.IS_FALL) || s.is(DamageTypeTags.IS_DROWNING)
                || (s.getEntity() != null && hasPassenger(s.getEntity())) || s.is(DamageTypeTags.IS_FIRE)
                || s.is(DamageTypeTags.IS_FREEZING);
    }
    @Override public boolean hurt(DamageSource s, float amount) {
        if (isRemoved()) return true;
        if (level().isClientSide) return true;
        if (isInvulnerableTo(s)) return false;
        if (burning() && !(s.getEntity() instanceof Player cp && cp.getAbilities().instabuild)) return true;
        hurtFlash = 8;
        cancelHotwire("alarm");
        level().broadcastEntityEvent(this, (byte) 2);
        if (s.getEntity() instanceof Player p) { markHostile(p); onAttackedBy(p); }
        if (s.getEntity() instanceof Player p && p.getAbilities().instabuild) { ejectPassengers(); discard(); return true; }
        setHealth(health() - amount * armor());
        V2.onHit(this, s, amount * armor());
        playSound(SoundEvents.ANVIL_LAND, 0.3f, 1.4f + random.nextFloat() * 0.3f);
        if (health() < maxHealth() * 0.4f && level() instanceof ServerLevel sl)
            sl.sendParticles(ParticleTypes.SMOKE, getX(), getY() + getBbHeight(), getZ(), 4, 0.3, 0.1, 0.3, 0.02);
        if (health() <= 0) wreck();
        return true;
    }
    protected void onAttackedBy(Player p) {}
    @Override public void handleEntityEvent(byte id) { if (id == 2) hurtFlash = 8; else super.handleEntityEvent(id); }

    /** apply collision damage (aircraft crash, hard hits) */
    public void crashDamage(float amount) {
        if (level().isClientSide || isRemoved()) return;
        if (burning()) { if (amount > 5) explode(); return; }
        hurtFlash = 8;
        setHealth(health() - amount);
        playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.5f, 1.4f);
        if (health() <= 0) wreck();
    }

    protected void wreck() {
        if (!(level() instanceof ServerLevel sl)) return;
        if (burning()) { explode(); return; }
        setHealth(0); setFlag(F_BURN, true); setFlag(F_ENGINE, false); setFlag(F_FIRE, false); setFlag(F_AB, false);
        burnTicks = 80 + random.nextInt(40);
        ejectPassengers(); inFlags = 0;
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 20, 0.8, 0.5, 0.8, 0.04);
        sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 1, getZ(), 14, 0.7, 0.4, 0.7, 0.05);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 0.9f, 1.3f);
    }
    protected void explode() {
        if (!(level() instanceof ServerLevel sl)) return;
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 40, 1.5, 0.8, 1.5, 0.05);
        sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 1.4f, 1f);
        ejectPassengers();
        dropContents(sl);
        ItemStack drop = wreckStack();
        if (!drop.isEmpty()) { var left = spawnAtLocation(drop); if (left != null && drop.getItem() == vehicleItem()) left.setUnlimitedLifetime(); }
        discard();
    }
    /** The vehicle item that drops when destroyed: comes back at 25% hull, so a loss is a repair job, not a free item. */
    protected ItemStack wreckStack() {
        if (getTags().contains("indc_raider")) return net.indcomplex.war.War.salvageFor(this);
        if (getTags().contains("indc_ship")) return ItemStack.EMPTY;   // a delivery scene's prop, nobody's vehicle
        if (!faction().isEmpty() && !owned) return net.indcomplex.war.War.salvageFor(this);   // an army's, or stolen and still chased: shooting it up is no way to pocket it
        if (getTags().contains("indc_reg") || getTags().contains("indc_charter")) return ItemStack.EMPTY;
        ItemStack st = new ItemStack(vehicleItem());
        if (st.isEmpty()) return st;
        stampHealth(st, maxHealth() * 0.25f);
        return st;
    }
    public static final String ARMY_TAG = "indc_army";
    public void stampHealth(ItemStack st, float hp) {
        CompoundTag t = new CompoundTag();
        t.putFloat("Health", hp);
        if (!faction().isEmpty() || getTags().contains(ARMY_TAG)) t.putBoolean("Army", true);
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        if (!defenseOrigin.isEmpty()) net.indcomplex.defense.industry.DefenseOrigin.stamp(st, defenseOrigin);
    }
    protected void dropContents(ServerLevel sl) {
        Container c = storage();
        if (c == null) return;
        for (int i = 0; i < c.getContainerSize(); i++) { if (!c.getItem(i).isEmpty()) spawnAtLocation(c.getItem(i)); c.setItem(i, ItemStack.EMPTY); }
    }
    /** shift + empty-hand right click: pack the vehicle back into its item (keeps hull health) */
    protected boolean packUp(Player player) {
        if (getPassengers().size() > 0 || vehicleItem() == null || getPickResult().isEmpty()) return false;
        if (getTags().contains("indc_ship") || getTags().contains("indc_charter")) return false;
        if (getTags().contains("indc_reg")) {
            if (!level().isClientSide) player.displayClientMessage(Component.literal("Registered helicopter: store it at its flight terminal"), true);
            return true;
        }
        if (!faction().isEmpty() && !owned) {   // an army vehicle: only one you hotwired AND got away with packs
            if (!level().isClientSide) player.displayClientMessage(isStolen()
                    ? Component.translatableWithFallback("msg.indcomplex.pack_chased", "Shake them off first")
                    : Component.translatableWithFallback("msg.indcomplex.pack_locked", "Hotwire it first"), true);
            return true;
        }
        Container c = storage();
        if (c != null) for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) { player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.vehicle_not_empty", "Empty the storage first"), true); return true; }
        if (!level().isClientSide) {
            ItemStack st = new ItemStack(vehicleItem());
            stampHealth(st, health());
            if (!player.getInventory().add(st)) spawnAtLocation(st);
            discard();
        }
        return true;
    }

    // ------------------------------------------------------------ interaction
    @Override public InteractionResult interactAt(Player player, Vec3 vec, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        InteractionResult r4 = V2.interact(this, player, hand, held);
        if (r4 != null) return r4;
        var plate = Materials.PLATE.get(Metal.STEEL);
        if (plate != null && held.is(plate.get())) {
            if (health() >= maxHealth()) return InteractionResult.PASS;
            if (!level().isClientSide) {
                setHealth(health() + maxHealth() * 0.25f);
                if (!player.getAbilities().instabuild) held.shrink(1);
                playSound(SoundEvents.ANVIL_USE, 0.6f, 1.2f);
                player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.vehicle_repaired", "Repaired: %s/%s",
                        (int) health(), (int) maxHealth()), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!faction().isEmpty() && (owned || isStolen()) && Vehicles.isPaintKit(held)) {
            if (!level().isClientSide) {
                addTag(ARMY_TAG); setFaction("", 0); owned = true; removeTag(STOLEN_TAG);
                if (!player.getAbilities().instabuild) held.shrink(1);
                playSound(SoundEvents.BRUSH_GENERIC, 1f, 1f);
                player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.repainted", "Markings stripped"), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        double yr = getYRot() * Mth.DEG_TO_RAD;
        Vec3 local = new Vec3(vec.x * Math.cos(yr) + vec.z * Math.sin(yr), vec.y, -vec.x * Math.sin(yr) + vec.z * Math.cos(yr));
        return useVehicle(player, hand, local);
    }
    /** @param local hit point in model space (blocks from the vehicle origin, x left+, z forward+) */
    protected InteractionResult useVehicle(Player player, InteractionHand hand, Vec3 local) {
        if (player.isSecondaryUseActive() && player.getItemInHand(hand).isEmpty())
            return packUp(player) ? InteractionResult.sidedSuccess(level().isClientSide) : InteractionResult.PASS;
        if (player.isSecondaryUseActive()) return InteractionResult.PASS;
        return board(player);
    }
    protected InteractionResult board(Player player) {
        if (!boardable() || burning()) return InteractionResult.PASS;
        if (isLocked()) {
            if (!level().isClientSide && player instanceof ServerPlayer sp) startHotwire(sp);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!level().isClientSide) return player.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
        return InteractionResult.SUCCESS;
    }

    // ------------------------------------------------------------ input from the driver's client
    public void applyInput(ServerPlayer p, int flags, float throttle) {
        int idx = getPassengers().indexOf(p);
        if (idx < 0) return;
        if (idx != 0) { seatInput(p, idx, flags); return; }
        prevInFlags = inFlags;
        inFlags = flags;
        inThrottle = throttle; setSyncedThrottle(throttle); setFlag(F_AB, (flags & IN_BOOST) != 0 && !engineOut());
        int edge = flags & ~prevInFlags;
        if ((edge & IN_HORN) != 0) horn();
        onInputEdges(p, edge);
    }
    /** controls from a non-driver seat (turret gunner) */
    protected void seatInput(ServerPlayer p, int seat, int flags) {}
    protected void onInputEdges(ServerPlayer p, int edges) {}
    public void onPlaced(Player p) {}

    public void horn() {
        if (hornCooldown > 0 || level().isClientSide) return;
        hornCooldown = 20;
        level().playSound(null, getX(), getY(), getZ(), ModSounds.SHIP_HORN.get(), SoundSource.NEUTRAL, 1.4f, hornPitch());
    }

    // ------------------------------------------------------------ multiplayer lerp (same scheme as vanilla boats)
    @Override public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (distanceToSqr(x, y, z) > 64 * 64) { moveTo(x, y, z, yRot, xRot); lerpSteps = 0; return; }   // a jump: gliding stops in chunks the client has dropped
        lerpX = x; lerpY = y; lerpZ = z; lerpYRot = yRot; lerpXRot = xRot; lerpSteps = 10;
    }
    @Override public double lerpTargetX() { return lerpSteps > 0 ? lerpX : getX(); }
    @Override public double lerpTargetY() { return lerpSteps > 0 ? lerpY : getY(); }
    @Override public double lerpTargetZ() { return lerpSteps > 0 ? lerpZ : getZ(); }
    @Override public float lerpTargetXRot() { return lerpSteps > 0 ? (float) lerpXRot : getXRot(); }
    @Override public float lerpTargetYRot() { return lerpSteps > 0 ? (float) lerpYRot : getYRot(); }
    private void tickLerp() {
        if (isControlledByLocalInstance()) { lerpSteps = 0; syncPacketPositionCodec(getX(), getY(), getZ()); }
        if (lerpSteps > 0) { lerpPositionAndRotationStep(lerpSteps, lerpX, lerpY, lerpZ, lerpYRot, lerpXRot); lerpSteps--; }
    }

    // ------------------------------------------------------------ tick
    protected int hurtTick() { return hornCooldown; }
    @Override public void tick() {
        if (hornCooldown > 0) hornCooldown--;
        if (hurtFlash > 0) hurtFlash--;
        super.tick();
        tickLerp();
        if (!level().isClientSide) serverTick();
        if (slungBy != 0) { setDeltaMovement(Vec3.ZERO); }
        else if (isControlledByLocalInstance()) {
            readLocalInput();
            Vec3 before = position();
            physics();
            afterMove(before);
        } else {
            setDeltaMovement(Vec3.ZERO);
        }
        if (level().isClientSide) clientVisuals();
        movePartsNow();
    }
    private void shoveMobs() {
        double sp = Math.hypot(getX() - xo, getZ() - zo);
        if (sp < 0.08) return;
        double nx = (getX() - xo) / sp, nz = (getZ() - zo) / sp;
        for (LivingEntity m : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.3, 0, 0.3), m -> !(m instanceof Player) && !isPassengerOfSameVehicle(m) && !m.isPassenger())) {
            double side = ((m.getX() - getX()) * -nz + (m.getZ() - getZ()) * nx) >= 0 ? 1 : -1;
            m.push(nx * 0.4 * Math.min(sp, 1) - nz * side * 0.5, 0.25, nz * 0.4 * Math.min(sp, 1) + nx * side * 0.5);
            m.hurtMarked = true;
        }
    }
    @Override public void move(MoverType t, Vec3 m) {
        if (t == MoverType.PLAYER) m = new Vec3(m.x, Math.abs(m.y) < 1.0E-4 ? 0 : m.y + 1.0E-6, m.z);
        super.move(t, m);
    }
    protected void serverTick() {
        shoveMobs();
        boolean driver = getControllingPassenger() != null;
        if (isLocked() && !driver) npcTick();
        stealTick();
        setFlag(F_ENGINE, (driver || aiFwd != 0 || aiDriven()) && !engineOut());
        if (burning()) { if (--burnTicks <= 0) explode(); }
        else if (health() <= 0 && tickCount > 5) wreck();
        V2.tick(this);
    }
    protected boolean aiDriven() { return false; }
    protected void afterMove(Vec3 before) {}

    /** forward/steer/aux for the controlling instance (local player keys, or AI). Sets fields used by physics(). */
    public float curFwd, curSteer;
    protected void readLocalInput() {
        LivingEntity d = getControllingPassenger();
        if (level().isClientSide && d instanceof Player p && p.isLocalPlayer()) {
            curFwd = p.zza; curSteer = p.xxa;
            VehicleHooks.localInput.accept(this);
        } else if (!level().isClientSide && d == null) {
            curFwd = aiFwd; curSteer = aiSteer;
            aiUpdate();
        } else { curFwd = 0; curSteer = 0; }
        V2.filterControls(this);
    }
    protected void aiUpdate() {}
    protected abstract void physics();

    // ------------------------------------------------------------ client visuals
    protected void clientVisuals() {
        prevVisSpeed = visSpeed; prevWheelAngle = wheelAngle; prevSteerVis = steerVis; prevPitchVis = pitchVis; prevRollVis = rollVis;
        prevBobVis = bobVis; prevRotorAngle = rotorAngle; prevGearProg = gearProg; prevRecoil = recoil; prevTurretYaw = turretYaw;
        prevGunPitch = gunPitch; prevDoorProg = doorProg;
        Vec3 mv = new Vec3(getX() - xo, getY() - yo, getZ() - zo);
        double hx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), hz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
        double signed = mv.x * hx + mv.z * hz;
        visSpeed += (float) (Math.abs(signed) - visSpeed) * 0.35f;
        float accel = (float) (signed - lastVisSpeedSigned);
        lastVisSpeedSigned = signed;
        float yawRate = Mth.wrapDegrees(getYRot() - yRotO);
        visualTick(signed, accel, yawRate, mv);
        V2.clientFx(this);
        recoil = Math.max(0, recoil - 0.18f);
        doorProg += ((flag(F_DOORS) ? 1 : 0) - doorProg) * 0.12f;
        gearProg += ((flag(F_GEAR) ? 1 : 0) - gearProg) * 0.12f;
        if (!soundStarted && flag(F_ENGINE) && VehicleHooks.nearCamera(this)) {
            soundStarted = true;
            VehicleHooks.startEngine.accept(this);
        }
        if (!flag(F_ENGINE)) soundStarted = false;
    }
    /** spring suspension state (pitch from accel/climb, roll from turning, bounce) */
    protected void visualTick(double signedSpeed, float accel, float yawRate, Vec3 mv) {
        float wantP = (float) Mth.clamp(-accel * 60, -4, 4);
        float wantR = Mth.clamp(-yawRate * (float) Math.abs(signedSpeed) * 4f, -6, 6);
        pitchVel += (wantP - pitchVis) * 0.18f - pitchVel * 0.30f; pitchVis += pitchVel;
        rollVel += (wantR - rollVis) * 0.18f - rollVel * 0.30f; rollVis += rollVel;
        bobVel += (-bobVis) * 0.22f - bobVel * 0.28f;
        if (onGround() && mv.y > 0.05) bobVel -= (float) mv.y * 1.2f;
        bobVis += bobVel;
        if (flag(F_ENGINE)) bobVis += Mth.sin(tickCount * 1.9f) * 0.012f;
    }
}
