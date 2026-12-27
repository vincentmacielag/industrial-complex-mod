/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.ModSounds;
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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class NavalHeli extends Entity {
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(NavalHeli.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> HEALTH = SynchedEntityData.defineId(NavalHeli.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> FUEL = SynchedEntityData.defineId(NavalHeli.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> FOLD = SynchedEntityData.defineId(NavalHeli.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> ORDER = SynchedEntityData.defineId(NavalHeli.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> AI_PILOT = SynchedEntityData.defineId(NavalHeli.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(NavalHeli.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Float> BALL_YAW = SynchedEntityData.defineId(NavalHeli.class, EntityDataSerializers.FLOAT);

    public static final double MAX_SPEED = 0.86;
    public static final int RADAR_RANGE = 280;
    public static final int MAX_SEATS = 4;

    // Server state
    private UUID shipId;
    private String company = "";
    private int bayIdx;
    private int orderX, orderZ;
    private int destY = 66;
    private String destName = "";
    private int charterPhase; // 0=takeoff, 1=cruise/transit, 2=approach, 3=landed
    private int transitTicks;
    private int ammo = 16;
    private int sonobuoys = 6;
    private int fireCd, buoyCd;
    private float orbitAngle;
    private int lerpSteps;
    private double lerpX, lerpY, lerpZ, lerpYRot, lerpXRot;
    // Client-sent pilot vertical input (-1 descend, 0 hover, +1 climb)
    private float pilotUp;

    // Client visual state
    public float rotorAngle, prevRotorAngle, rotorSpeed = 28f;
    public float pitchVis, prevPitchVis, rollVis, prevRollVis;
    public float doorOpen, prevDoorOpen;
    public int hurtFlash;

    public NavalHeli(EntityType<? extends NavalHeli> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
    }

    public void configure(FleetShip parent, int bay, ShipHangar.HeliKind kind, float hp, float fuel, int ord, int ox, int oz, boolean ai) {
        this.shipId = parent.getUUID();
        this.bayIdx = bay;
        this.company = parent.company();
        this.orderX = ox;
        this.orderZ = oz;
        entityData.set(KIND, kind.ordinal());
        entityData.set(HEALTH, Mth.clamp(hp, 10f, 100f));
        entityData.set(FUEL, Mth.clamp(fuel, 50f, 1000f));
        entityData.set(FOLD, 0f);
        entityData.set(ORDER, Mth.clamp(ord, ShipHangar.ORD_PATROL, ShipHangar.ORD_CHARTER_WAIT));
        entityData.set(AI_PILOT, ai);
        if (parent.owner() != null) entityData.set(OWNER, Optional.of(parent.owner()));
    }

    public void configureCharter(String name, int y) {
        this.destName = name == null ? "Friendly Pad" : name;
        this.destY = Math.max(64, y);
        this.charterPhase = 0;
        this.transitTicks = 0;
    }

    public String destName() { return destName; }
    public int charterPhase() { return charterPhase; }

    public void setMission(int ord, int ox, int oz) {
        entityData.set(ORDER, Mth.clamp(ord, ShipHangar.ORD_PATROL, ShipHangar.ORD_CHARTER_WAIT));
        entityData.set(AI_PILOT, true);
        if (ord == ShipHangar.ORD_SCOUT || ord == ShipHangar.ORD_CHARTER) { orderX = ox; orderZ = oz; }
        if (ord == ShipHangar.ORD_RTB || ord == ShipHangar.ORD_CHARTER) transitTicks = 0;
    }

    public void setPilotInput(float up) { this.pilotUp = Mth.clamp(up, -1f, 1f); }

    public int kindIdx() { return entityData.get(KIND); }
    public ShipHangar.HeliKind kind() { return ShipHangar.HeliKind.byIndex(kindIdx()); }
    public float health() { return entityData.get(HEALTH); }
    public float fuel() { return entityData.get(FUEL); }
    public float fold() { return entityData.get(FOLD); }
    public int order() { return entityData.get(ORDER); }
    public boolean aiPilot() { return entityData.get(AI_PILOT); }
    public UUID owner() { return entityData.get(OWNER).orElse(null); }
    public UUID shipId() { return shipId; }
    public int bayIndex() { return bayIdx; }
    public float ballYaw() { return entityData.get(BALL_YAW); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(KIND, 0).define(HEALTH, 100f).define(FUEL, 1000f).define(FOLD, 0f)
                .define(ORDER, ShipHangar.ORD_PATROL).define(AI_PILOT, true)
                .define(OWNER, Optional.empty()).define(BALL_YAW, 0f);
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        t.putInt("Kind", kindIdx());
        t.putFloat("Hp", health());
        t.putFloat("Fuel", fuel());
        t.putInt("Ord", order());
        t.putBoolean("Ai", aiPilot());
        t.putInt("Bay", bayIdx);
        t.putInt("Ox", orderX);
        t.putInt("Oz", orderZ);
        t.putInt("Dy", destY);
        t.putString("Dn", destName);
        t.putInt("Cp", charterPhase);
        t.putInt("Ammo", ammo);
        t.putInt("Buoys", sonobuoys);
        t.putString("Co", company);
        if (owner() != null) t.putUUID("Owner", owner());
        if (shipId != null) t.putUUID("Ship", shipId);
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) {
        entityData.set(KIND, t.getInt("Kind"));
        entityData.set(HEALTH, t.contains("Hp") ? t.getFloat("Hp") : 100f);
        entityData.set(FUEL, t.contains("Fuel") ? t.getFloat("Fuel") : 1000f);
        entityData.set(ORDER, t.getInt("Ord"));
        entityData.set(AI_PILOT, t.getBoolean("Ai"));
        bayIdx = t.getInt("Bay");
        orderX = t.getInt("Ox");
        orderZ = t.getInt("Oz");
        destY = t.contains("Dy") ? t.getInt("Dy") : 66;
        destName = t.getString("Dn");
        charterPhase = t.getInt("Cp");
        ammo = t.contains("Ammo") ? t.getInt("Ammo") : 16;
        sonobuoys = t.contains("Buoys") ? t.getInt("Buoys") : 6;
        company = t.getString("Co");
        if (t.hasUUID("Owner")) entityData.set(OWNER, Optional.of(t.getUUID("Owner")));
        shipId = t.hasUUID("Ship") ? t.getUUID("Ship") : null;
    }

    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(7.5); }
    @Override protected Component getTypeName() { return Component.literal("Naval Helicopter (" + kind().name + ")"); }

    private boolean mayPilot(Player p) {
        UUID o = owner();
        if (o == null || o.equals(p.getUUID())) return true;
        return net.indcomplex.business.Business.isMember(company, p.getUUID())
                || (p.getServer() != null && NavyRules.friend(p.getServer(), o, p.getUUID()));
    }

    @Override protected boolean canAddPassenger(Entity e) {
        return getPassengers().size() < MAX_SEATS && (!(e instanceof Player p) || level().isClientSide || mayPilot(p) || !getPassengers().isEmpty());
    }

    @Override public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof Player p ? p : null;
    }

    @Override protected Vec3 getPassengerAttachmentPoint(Entity e, net.minecraft.world.entity.EntityDimensions dims, float scale) {
        int i = Math.max(0, getPassengers().indexOf(e));
        Vec3 off = switch (i) {
            case 0 -> new Vec3(0.38, 0.35, 1.45);
            case 1 -> new Vec3(-0.38, 0.35, 1.45);
            case 2 -> new Vec3(0.45, 0.30, 0.15);
            default -> new Vec3(-0.45, 0.30, 0.15);
        };
        return off.yRot(-getYRot() * Mth.DEG_TO_RAD);
    }

    @Override public InteractionResult interact(Player p, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level().isClientSide) {
            if (!mayPilot(p)) {
                p.displayClientMessage(Component.literal("This helicopter belongs to another fleet."), true);
                return InteractionResult.CONSUME;
            }
            // Sneak + right-click while close to parent ship flight deck -> fold & stow; away from ship -> return to ship!
            if (p.isSecondaryUseActive() && level() instanceof ServerLevel lv) {
                FleetShip parent = parentShip(lv);
                if (parent != null && position().distanceTo(parent.ops.hangar.deckWorld(bayIdx)) < 12.0) {
                    ejectPassengers();
                    parent.ops.hangar.landed(this);
                    p.displayClientMessage(Component.literal("Stowing " + kind().name + " in the hangar."), true);
                    return InteractionResult.CONSUME;
                }
                if (parent != null) {
                    setMission(ShipHangar.ORD_RTB, 0, 0);
                    p.displayClientMessage(Component.literal(kind().name + " ordered back to ship! Right-click to ride back or let pilot fly solo."), false);
                    return InteractionResult.CONSUME;
                }
            }
            if (p.startRiding(this)) {
                int ord = order();
                if (aiPilot() && (ord == ShipHangar.ORD_CHARTER || ord == ShipHangar.ORD_RTB)) {
                    p.displayClientMessage(Component.literal("Aboard " + kind().name + " — Naval Aviator is flying."), true);
                } else {
                    entityData.set(AI_PILOT, false);
                    if (ord == ShipHangar.ORD_CHARTER_WAIT) entityData.set(ORDER, ShipHangar.ORD_PATROL);
                    p.displayClientMessage(Component.literal("Flying " + kind().name + " (Space/Ctrl climb/descend, WASD move, Left-click/V fire, B sonobuoy)."), true);
                }
                return InteractionResult.CONSUME;
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    public FleetShip parentShip(ServerLevel lv) {
        if (shipId == null) return null;
        Entity e = lv.getEntity(shipId);
        return e instanceof FleetShip f && !f.isRemoved() && !f.sinking() ? f : null;
    }

    // ---------------------------------------------------------------- damage
    @Override public boolean isInvulnerableTo(DamageSource s) {
        return super.isInvulnerableTo(s) || s.is(DamageTypeTags.IS_FALL) || s.is(DamageTypeTags.IS_DROWNING)
                || (s.getEntity() != null && hasPassenger(s.getEntity()));
    }

    @Override public boolean hurt(DamageSource s, float amount) {
        if (isRemoved() || level().isClientSide) return true;
        if (isInvulnerableTo(s)) return false;
        hurtFlash = 8;
        level().broadcastEntityEvent(this, (byte) 2);
        if (s.getEntity() instanceof Player p && p.getAbilities().instabuild) { destroyHeli(); return true; }
        float nh = Math.max(0f, health() - amount);
        entityData.set(HEALTH, nh);
        playSound(SoundEvents.ANVIL_LAND, 0.4f, 1.4f);
        if (nh <= 0f) destroyHeli();
        else if (nh < 35f && aiPilot()) entityData.set(ORDER, ShipHangar.ORD_RTB);
        return true;
    }

    private void destroyHeli() {
        if (level() instanceof ServerLevel lv) {
            NavalWar.fx(lv, ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
            NavalWar.fx(lv, ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 20, 1.0, 0.6, 1.0, 0.05);
            lv.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 2.0f, 1.1f);
            FleetShip parent = parentShip(lv);
            if (parent != null) parent.ops.hangar.heliDestroyed(bayIdx);
        }
        ejectPassengers();
        discard();
    }

    @Override public void handleEntityEvent(byte id) { if (id == 2) hurtFlash = 8; else super.handleEntityEvent(id); }

    // ---------------------------------------------------------------- lerp
    @Override public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        lerpX = x; lerpY = y; lerpZ = z; lerpYRot = yRot; lerpXRot = xRot; lerpSteps = 8;
    }
    @Override public double lerpTargetX() { return lerpSteps > 0 ? lerpX : getX(); }
    @Override public double lerpTargetY() { return lerpSteps > 0 ? lerpY : getY(); }
    @Override public double lerpTargetZ() { return lerpSteps > 0 ? lerpZ : getZ(); }
    @Override public float lerpTargetXRot() { return lerpSteps > 0 ? (float) lerpXRot : getXRot(); }
    @Override public float lerpTargetYRot() { return lerpSteps > 0 ? (float) lerpYRot : getYRot(); }

    // ---------------------------------------------------------------- tick
    @Override public void tick() {
        if (hurtFlash > 0) hurtFlash--;
        if (fireCd > 0) fireCd--;
        if (buoyCd > 0) buoyCd--;
        super.tick();
        if (level().isClientSide) {
            if (lerpSteps > 0) { lerpPositionAndRotationStep(lerpSteps, lerpX, lerpY, lerpZ, lerpYRot, lerpXRot); lerpSteps--; }
            clientTick();
            return;
        }
        ServerLevel lv = (ServerLevel) level();
        Player pilot = getControllingPassenger() instanceof Player p ? p : null;
        boolean aiCharter = aiPilot() && (order() == ShipHangar.ORD_CHARTER || order() == ShipHangar.ORD_CHARTER_WAIT || order() == ShipHangar.ORD_RTB);
        if (pilot != null && !aiCharter) {
            playerFlightTick(lv, pilot);
        } else {
            aiTick(lv);
        }
        // Fuel burn while flying (idle charter pad wait burns no fuel)
        if (order() != ShipHangar.ORD_CHARTER_WAIT && (getDeltaMovement().lengthSqr() > 0.002 || !onGround())) {
            float nf = Math.max(0f, fuel() - 0.18f);
            entityData.set(FUEL, nf);
            if (nf < 200f && aiPilot() && order() != ShipHangar.ORD_RTB && order() != ShipHangar.ORD_CHARTER) {
                entityData.set(ORDER, ShipHangar.ORD_RTB);
            }
        }
        // Rescue life raft occupants if hovering low right above a friendly life raft!
        if (tickCount % 15 == 0 && getPassengers().size() < MAX_SEATS) {
            for (LifeRaftEntity raft : lv.getEntitiesOfClass(LifeRaftEntity.class, getBoundingBox().inflate(6, 8, 6))) {
                if (raft.getPassengers().isEmpty()) continue;
                for (Entity occ : List.copyOf(raft.getPassengers())) {
                    if (occ instanceof Player pl && (owner() == null || NavyRules.friend(lv.getServer(), owner(), pl.getUUID()))) {
                        pl.stopRiding();
                        pl.startRiding(this);
                        pl.displayClientMessage(Component.literal("Picked up from life raft by " + kind().name + "!"), true);
                        break;
                    }
                }
            }
        }
    }

    private void playerFlightTick(ServerLevel lv, Player pilot) {
        float yaw = getYRot();
        float dy = Mth.wrapDegrees(pilot.getYRot() - yaw);
        yaw += Mth.clamp(dy, -4.5f, 4.5f);
        setYRot(yaw);
        double hx = -Math.sin(yaw * Mth.DEG_TO_RAD), hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        double lx = hz, lz = -hx;
        Vec3 v = getDeltaMovement();
        double vf = v.x * hx + v.z * hz, vl = v.x * lx + v.z * lz;
        vf += (pilot.zza * MAX_SPEED - vf) * 0.08;
        vl += (pilot.xxa * MAX_SPEED * 0.65 - vl) * 0.08;
        double vy = v.y + (pilotUp * 0.42 - v.y) * 0.14;
        setDeltaMovement(hx * vf + lx * vl, vy, hz * vf + lz * vl);
        move(MoverType.SELF, getDeltaMovement());
        // Don't sink into water
        double surface = waterFloor(lv, getX(), getZ());
        if (getY() < surface + 0.5) {
            setPos(getX(), surface + 0.5, getZ());
            if (getDeltaMovement().y < 0) setDeltaMovement(getDeltaMovement().x, 0, getDeltaMovement().z);
        }
        // Auto-stow hint when touching down on parent ship aft deck
        FleetShip parent = parentShip(lv);
        if (parent != null && tickCount % 20 == 0 && position().distanceTo(parent.ops.hangar.deckWorld(bayIdx)) < 8.5 && getDeltaMovement().horizontalDistance() < 0.15) {
            pilot.displayClientMessage(Component.literal("Over flight deck — dismount and sneak+right-click (or Hangar tab) to stow."), true);
        }
    }

    private void aiTick(ServerLevel lv) {
        FleetShip parent = parentShip(lv);
        int ord = order();
        Vec3 goal;
        double cruiseAlt = waterFloor(lv, getX(), getZ()) + 26.0;

        if (ord == ShipHangar.ORD_CHARTER_WAIT) {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (ord == ShipHangar.ORD_CHARTER) {
            charterTick(lv);
            return;
        }
        if (ord == ShipHangar.ORD_RTB && parent != null) {
            Vec3 pad = parent.ops.hangar.deckWorld(bayIdx);
            double horiz = Math.hypot(pad.x - getX(), pad.z - getZ());
            if (horiz > 180.0 && ++transitTicks > 35) {
                Vec3 approach = pad.add(0, 18.0, 0).add(new Vec3(getX() - pad.x, 0, getZ() - pad.z).normalize().scale(34.0));
                teleportWithPassengers(lv, approach.x, approach.y, approach.z, (float) (Mth.atan2(-(pad.x - approach.x), pad.z - approach.z) * Mth.RAD_TO_DEG));
                notifyPassengers("[Flight Deck] Cleared to land on aft flight deck.");
                transitTicks = 0;
                return;
            }
            if (horiz < 6.0 && Math.abs(getY() - pad.y) < 3.5) {
                // Gently set riding players onto the ship's aft flight deck before stowing!
                for (Entity occ : List.copyOf(getPassengers())) {
                    occ.stopRiding();
                    if (occ instanceof ServerPlayer sp) {
                        sp.teleportTo(lv, pad.x, pad.y + 0.5, pad.z, sp.getYRot(), sp.getXRot());
                        sp.displayClientMessage(Component.literal("Back aboard! Stowing " + kind().name + " in the hangar."), false);
                    }
                }
                parent.ops.hangar.landed(this);
                return;
            }
            // Approach pad smoothly: stay above deck until within 16 blocks, then descend straight onto pad
            double targetY = horiz > 16.0 ? Math.max(pad.y + 14.0, cruiseAlt) : pad.y + Math.max(0.1, horiz * 0.55);
            goal = new Vec3(pad.x, targetY, pad.z);
        } else if (ord == ShipHangar.ORD_SCOUT) {
            orbitAngle = (orbitAngle + 1.8f) % 360f;
            double a = orbitAngle * Mth.DEG_TO_RAD;
            double gx = orderX + Math.cos(a) * 52.0, gz = orderZ + Math.sin(a) * 52.0;
            goal = new Vec3(gx, waterFloor(lv, gx, gz) + 30.0, gz);
        } else if (ord == ShipHangar.ORD_ATTACK && parent != null) {
            Entity tgt = findHostile(lv, parent);
            if (tgt == null || ammo <= 0) {
                if (ammo <= 0) entityData.set(ORDER, ShipHangar.ORD_RTB);
                orbitAngle = (orbitAngle + 2.2f) % 360f;
                double a = orbitAngle * Mth.DEG_TO_RAD;
                goal = new Vec3(parent.getX() + Math.cos(a) * 80.0, cruiseAlt, parent.getZ() + Math.sin(a) * 80.0);
            } else {
                orbitAngle = (orbitAngle + 2.8f) % 360f;
                double a = orbitAngle * Mth.DEG_TO_RAD;
                goal = new Vec3(tgt.getX() + Math.cos(a) * 55.0, tgt.getY() + 24.0, tgt.getZ() + Math.sin(a) * 55.0);
                // Aim FLIR ball & fire light rocket/cannon if legal
                double dx = tgt.getX() - getX(), dz = tgt.getZ() - getZ();
                entityData.set(BALL_YAW, Mth.wrapDegrees((float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG) - getYRot()));
                if (fireCd <= 0 && ShipOps.on() && position().distanceTo(tgt.position()) < 110.0) {
                    fireAt(lv, tgt, owner());
                }
            }
        } else if (ord == ShipHangar.ORD_ESCORT && parent != null) {
            Vec3 ahead = DeckPhysics.world(parent, 22.0, parent.cls().deck + 20.0, 28.0);
            goal = ahead;
            Entity tgt = findHostile(lv, parent);
            if (tgt != null && tgt.distanceTo(parent) < 120.0 && fireCd <= 0 && ammo > 0 && ShipOps.on()) {
                fireAt(lv, tgt, owner());
            }
        } else {
            // PATROL around parent ship (or current area if parent is gone)
            double cx = parent != null ? parent.getX() : getX();
            double cz = parent != null ? parent.getZ() : getZ();
            orbitAngle = (orbitAngle + 1.6f) % 360f;
            double a = orbitAngle * Mth.DEG_TO_RAD;
            goal = new Vec3(cx + Math.cos(a) * 95.0, cruiseAlt, cz + Math.sin(a) * 95.0);
        }

        Vec3 delta = goal.subtract(position());
        double hd = delta.horizontalDistance();
        if (hd > 1.5) {
            float wantYaw = (float) (Mth.atan2(-delta.x, delta.z) * Mth.RAD_TO_DEG);
            setYRot(getYRot() + Mth.clamp(Mth.wrapDegrees(wantYaw - getYRot()), -4.2f, 4.2f));
        }
        double spd = Math.min(MAX_SPEED * 0.82, hd * 0.08 + 0.08);
        Vec3 wantVel = hd > 0.4
                ? new Vec3(delta.x / hd * spd, Mth.clamp(delta.y * 0.12, -0.35, 0.35), delta.z / hd * spd)
                : new Vec3(0, Mth.clamp(delta.y * 0.12, -0.25, 0.25), 0);
        setDeltaMovement(getDeltaMovement().lerp(wantVel, 0.14));
        move(MoverType.SELF, getDeltaMovement());
    }

    /** Autonomous Naval Aviator charter flight: liftoff -> cruise/fast-transit -> ATC clearance -> smooth pad landing. */
    private void charterTick(ServerLevel lv) {
        transitTicks++;
        double tx = orderX + 0.5, tz = orderZ + 0.5;
        double dx = tx - getX(), dz = tz - getZ();
        double horiz = Math.hypot(dx, dz);
        double floor = waterFloor(lv, getX(), getZ());

        if (charterPhase == 0) {
            // Smooth vertical liftoff from flight deck
            double liftAlt = Math.max(floor + 20.0, getY() + 2.0);
            float wantYaw = horiz > 1.0 ? (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG) : getYRot();
            setYRot(getYRot() + Mth.clamp(Mth.wrapDegrees(wantYaw - getYRot()), -4.0f, 4.0f));
            setDeltaMovement(getDeltaMovement().lerp(new Vec3(0, 0.36, 0), 0.18));
            move(MoverType.SELF, getDeltaMovement());
            if (transitTicks >= 26 || getY() >= floor + 18.0) {
                charterPhase = 1;
                transitTicks = 0;
            }
            return;
        }

        if (charterPhase == 1) {
            // Fast-transit jump for long-range destinations (> 180 blocks) onto final approach with ATC clearance
            if (horiz > 180.0 && transitTicks > 38) {
                lv.getChunk(orderX >> 4, orderZ >> 4);
                double landY = Math.max(destY, waterFloor(lv, tx, tz));
                double inv = 1.0 / Math.max(1.0, horiz);
                double ax = tx - dx * inv * 36.0, az = tz - dz * inv * 36.0;
                float approachYaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
                teleportWithPassengers(lv, ax, landY + 18.0, az, approachYaw);
                notifyPassengers("[ATC] " + destName + " tower: Cleared to land on pad/apron.");
                charterPhase = 2;
                transitTicks = 0;
                return;
            }
            if (horiz <= 44.0) {
                notifyPassengers("[ATC] " + destName + " tower: Cleared to land on pad/apron.");
                charterPhase = 2;
                transitTicks = 0;
                return;
            }
            double cruiseAlt = Math.max(floor + 24.0, destY + 22.0);
            steerTowards(new Vec3(tx, cruiseAlt, tz), MAX_SPEED * 0.92);
            return;
        }

        // Phase 2: Final approach and smooth touchdown on the pad
        lv.getChunk(orderX >> 4, orderZ >> 4);
        double landY = Math.max(destY, waterFloor(lv, tx, tz));
        if (horiz < 2.8 && Math.abs(getY() - (landY + 0.15)) < 2.2) {
            setPos(tx, landY + 0.12, tz);
            setDeltaMovement(Vec3.ZERO);
            entityData.set(ORDER, ShipHangar.ORD_CHARTER_WAIT);
            charterPhase = 3;
            lv.playSound(null, tx, landY, tz, SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 0.9f, 0.7f);
            notifyPassengers("Touchdown at " + destName + "! Dismount when ready — Sneak+Right-click heli to order return to ship.");
            return;
        }
        double targetY = horiz > 14.0 ? landY + Math.min(18.0, horiz * 0.45) : landY + Math.max(0.12, horiz * 0.28);
        steerTowards(new Vec3(tx, targetY, tz), Math.min(MAX_SPEED * 0.75, horiz * 0.08 + 0.10));
    }

    private void steerTowards(Vec3 goal, double maxSpd) {
        Vec3 delta = goal.subtract(position());
        double hd = delta.horizontalDistance();
        if (hd > 1.0) {
            float wantYaw = (float) (Mth.atan2(-delta.x, delta.z) * Mth.RAD_TO_DEG);
            setYRot(getYRot() + Mth.clamp(Mth.wrapDegrees(wantYaw - getYRot()), -4.5f, 4.5f));
        }
        double spd = Math.min(maxSpd, hd * 0.09 + 0.08);
        Vec3 wantVel = hd > 0.35
                ? new Vec3(delta.x / hd * spd, Mth.clamp(delta.y * 0.14, -0.35, 0.35), delta.z / hd * spd)
                : new Vec3(0, Mth.clamp(delta.y * 0.16, -0.25, 0.25), 0);
        setDeltaMovement(getDeltaMovement().lerp(wantVel, 0.16));
        move(MoverType.SELF, getDeltaMovement());
    }

    private void teleportWithPassengers(ServerLevel lv, double x, double y, double z, float yaw) {
        List<Entity> riders = new ArrayList<>(getPassengers());
        setPos(x, y, z);
        setYRot(yaw);
        setDeltaMovement(Vec3.ZERO);
        for (Entity occ : riders) {
            if (occ instanceof ServerPlayer sp) {
                sp.connection.teleport(x, y + 0.35, z, yaw, sp.getXRot());
                sp.setPos(x, y + 0.35, z);
            } else {
                occ.setPos(x, y + 0.35, z);
            }
        }
    }

    private void notifyPassengers(String msg) {
        for (Entity occ : getPassengers()) {
            if (occ instanceof Player p) p.displayClientMessage(Component.literal(msg), false);
        }
    }

    private Entity findHostile(ServerLevel lv, FleetShip parent) {
        // Prefer parent ship's selected hostile target, otherwise nearest raider/hostile warship
        ShipOps.Contact chosen = parent.ops.seen.get(parent.ops.target);
        if (chosen != null && chosen.side == ShipOps.HOSTILE && chosen.kind == ShipOps.SEA && !chosen.e.isRemoved()
                && chosen.e instanceof WarShip w && !w.playerShip() && !w.sinking()) return w;
        WarShip best = null; double bd = 1e9;
        for (WarShip w : lv.getEntitiesOfClass(WarShip.class, getBoundingBox().inflate(200, 60, 200))) {
            if (w.playerShip() || w.sinking() || w.isRemoved()) continue;
            if (parent.ops.side(w) != ShipOps.HOSTILE) continue;
            double d = w.distanceToSqr(this);
            if (d < bd) { bd = d; best = w; }
        }
        return best;
    }

    /** Fire one light naval helicopter rocket/shell at a target (or straight ahead when player triggers). */
    public void firePlayer(ServerPlayer pilot) {
        if (!ShipOps.on() || fireCd > 0 || ammo <= 0 || !(level() instanceof ServerLevel lv)) return;
        if (!mayPilot(pilot)) return;
        fireCd = 18;
        ammo--;
        Vec3 dir = pilot.getLookAngle();
        Vec3 pos = position().add(0, 0.6, 0).add(dir.scale(2.8));
        ShellProjectile sp = Naval.SHELL.get().create(lv);
        if (sp == null) return;
        sp.setKind(ShellProjectile.ROCKET);
        sp.damage = 28f;
        sp.gravity = 0.006;
        sp.faction = "player";
        sp.shooter = pilot.getUUID();
        sp.fromShip = shipId;
        sp.setPos(pos);
        sp.setDeltaMovement(dir.scale(2.2));
        lv.addFreshEntity(sp);
        lv.playSound(null, pos.x, pos.y, pos.z, ModSounds.ROCKET_LAUNCH.get(), SoundSource.PLAYERS, 2.2f, 1.2f);
    }

    private void fireAt(ServerLevel lv, Entity tgt, UUID by) {
        if (ammo <= 0) return;
        fireCd = 34;
        ammo--;
        Vec3 from = position().add(0, 0.5, 0);
        Vec3 to = tgt.getBoundingBox().getCenter();
        Vec3 dir = to.subtract(from).normalize();
        ShellProjectile sp = Naval.SHELL.get().create(lv);
        if (sp == null) return;
        sp.setKind(ShellProjectile.ROCKET);
        sp.damage = 26f;
        sp.gravity = 0.005;
        sp.faction = "player";
        sp.shooter = by;
        sp.fromShip = shipId;
        sp.setPos(from.add(dir.scale(2.6)));
        sp.setDeltaMovement(dir.scale(2.1));
        lv.addFreshEntity(sp);
        lv.playSound(null, from.x, from.y, from.z, ModSounds.ROCKET_LAUNCH.get(), SoundSource.NEUTRAL, 2.0f, 1.15f);
    }

    /** Drops an ASW acoustic sonobuoy from this helicopter into the ocean below. */
    public void dropSonobuoy(ServerPlayer pilot) {
        if (buoyCd > 0 || !(level() instanceof ServerLevel lv) || !mayPilot(pilot)) return;
        boolean usedRack = false;
        if (sonobuoys > 0) {
            sonobuoys--;
            usedRack = true;
        } else if (!pilot.getAbilities().instabuild) {
            boolean found = false;
            for (int i = 0; i < pilot.getInventory().getContainerSize(); i++) {
                var st = pilot.getInventory().getItem(i);
                if (st.is(Naval.SONOBUOY_ITEM.get())) { st.shrink(1); found = true; break; }
            }
            if (!found) {
                pilot.displayClientMessage(Component.literal("Out of sonobuoys! Return to ship to reload or carry Sonobuoy items."), true);
                buoyCd = 15;
                return;
            }
        }
        buoyCd = 24;
        SonobuoyEntity buoy = Naval.SONOBUOY.get().create(lv);
        if (buoy == null) return;
        Vec3 at = position().add(0, -1.2, 0);
        buoy.moveTo(at.x, at.y, at.z, getYRot(), 0f);
        buoy.setDeltaMovement(getDeltaMovement().x * 0.25, -0.35, getDeltaMovement().z * 0.25);
        buoy.configure(owner() != null ? owner() : pilot.getUUID(), company, "player");
        if (!lv.addFreshEntity(buoy)) return;
        lv.playSound(null, at.x, at.y, at.z, SoundEvents.DISPENSER_LAUNCH, SoundSource.PLAYERS, 1.4f, 0.85f);
        pilot.displayClientMessage(Component.literal("ASW Sonobuoy dropped! (" + (usedRack ? sonobuoys + " left in rack" : "from inventory") + ")"), true);
    }

    /** Airborne radar sweep: returns visible ships/aircraft/missiles within RADAR_RANGE blocks of this helicopter. */
    public List<Entity> scanContacts(ServerLevel lv, FleetShip parent) {
        List<Entity> out = new ArrayList<>();
        AABB box = new AABB(position(), position()).inflate(RADAR_RANGE, 200, RADAR_RANGE);
        for (Entity e : lv.getEntities(parent, box, x -> x != this && !x.isRemoved()
                && !(x instanceof FleetShip fs && fs.submerged())
                && (ShipOps.missile(x) || (x instanceof ShipBase b && ShipMissiles.afloat(b)) || ShipOps.flies(x)))) {
            if (Math.hypot(e.getX() - getX(), e.getZ() - getZ()) <= RADAR_RANGE) out.add(e);
        }
        return out;
    }

    private static double waterFloor(ServerLevel lv, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (lv.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return 63.0;
        return Math.max(lv.getSeaLevel(), lv.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz));
    }

    private void clientTick() {
        prevRotorAngle = rotorAngle;
        prevPitchVis = pitchVis;
        prevRollVis = rollVis;
        prevDoorOpen = doorOpen;
        float wantSpin = fold() > 0.05f ? 0f : order() == ShipHangar.ORD_CHARTER_WAIT ? 12f : 38f;
        rotorSpeed += (wantSpin - rotorSpeed) * 0.08f;
        rotorAngle = (rotorAngle + rotorSpeed) % 360f;
        double dx = getX() - xo, dz = getZ() - zo;
        double hx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), hz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
        double vf = dx * hx + dz * hz, vl = dx * hz - dz * hx;
        pitchVis += ((float) Mth.clamp(vf * 20.0, -14, 16) - pitchVis) * 0.14f;
        rollVis += ((float) Mth.clamp(-vl * 24.0, -16, 16) - rollVis) * 0.14f;
        doorOpen += ((getPassengers().size() > 1 ? 1f : 0f) - doorOpen) * 0.12f;
        // Rotor downwash spray when low over water
        if (rotorSpeed > 22f && tickCount % 3 == 0) {
            BlockPos below = blockPosition().below(4);
            if (!level().getFluidState(below).isEmpty()) {
                double a = random.nextDouble() * Math.PI * 2;
                level().addParticle(ParticleTypes.SPLASH, getX() + Math.cos(a) * 3.0, below.getY() + 1.0, getZ() + Math.sin(a) * 3.0, Math.cos(a) * 0.2, 0.1, Math.sin(a) * 0.2);
            }
        }
    }
}
