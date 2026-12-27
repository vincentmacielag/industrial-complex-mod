/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.indcomplex.aircombat.AirRules;
import net.indcomplex.core.Dmg;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.naval.ShipBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

public class Apc extends LandVehicle {
    private static final EntityDataAccessor<Integer> MISSILE_CD = SynchedEntityData.defineId(Apc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MISSILE_POD = SynchedEntityData.defineId(Apc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MISSILE_RELOAD = SynchedEntityData.defineId(Apc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LOCK_TARGET = SynchedEntityData.defineId(Apc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LOCK_PROG = SynchedEntityData.defineId(Apc.class, EntityDataSerializers.INT);

    public static final int LOCK_NEED = 16;          // 0.8 s to solid ATGM / SAM lock
    public static final int POD_RELOAD_TICKS = 60;   // 3.0 s per missile reload into ready pod

    private int gunFlags, fireCooldown, missileCooldown, missileReload, lockTargetId = -1, lockTicks;
    private boolean podInit;

    public Apc(EntityType<?> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(MISSILE_CD, 0);
        b.define(MISSILE_POD, 0);
        b.define(MISSILE_RELOAD, 0);
        b.define(LOCK_TARGET, -1);
        b.define(LOCK_PROG, 0);
    }

    @Override public void setModelId(String id) {
        super.setModelId(id);
        if (!level().isClientSide && hasMissiles() && !podInit) {
            entityData.set(MISSILE_POD, maxMissilePod());
            podInit = true;
        }
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("MissilePod")) {
            entityData.set(MISSILE_POD, Mth.clamp(t.getInt("MissilePod"), 0, Math.max(0, maxMissilePod())));
            podInit = true;
        } else if (hasMissiles()) {
            entityData.set(MISSILE_POD, maxMissilePod());
            podInit = true;
        }
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (hasMissiles()) t.putInt("MissilePod", missilePod());
    }

    @Override public void rearmAll() {
        super.rearmAll();
        if (hasMissiles()) {
            entityData.set(MISSILE_POD, maxMissilePod());
            missileReload = 0;
            entityData.set(MISSILE_RELOAD, 0);
            podInit = true;
        }
    }

    public int missileCd() { return entityData.get(MISSILE_CD); }
    public int missilePod() { return entityData.get(MISSILE_POD); }
    public int missileReloadTicks() { return entityData.get(MISSILE_RELOAD); }
    public int lockTargetId() { return entityData.get(LOCK_TARGET); }
    public int lockProgress() { return entityData.get(LOCK_PROG); }
    public boolean isTargetLocked() { return lockTargetId() >= 0 && lockProgress() >= LOCK_NEED; }

    @Override public float maxHealth() { return 220; }
    @Override public float armor() { return 0.3f; }
    @Override public double maxSpeed() { return 0.5; }
    @Override public double accel() { return 0.015; }
    @Override public double turnRate() { return 2.8; }
    @Override public float wheelRadiusPx() { return 7f; }
    @Override public float stepHeight() { return 1.3f; }
    @Override public int maxSeats() { return 6; }
    @Override public Item vehicleItem() {
        String m = modelId();
        if (!m.isEmpty()) {
            var it = net.indcomplex.defense.industry.DefenseItems.UNITS.get(m);
            if (it != null) return it.get();
        }
        return Vehicles.APC_ITEM.get();
    }
    @Override public float engineSoundPitch() { return 0.5f; }
    @Override public float hornPitch() { return 1.2f; }
    @Override public float modelScale() { return 1.15f; }
    @Override public double cullRadius() { return 5.0; }
    @Override protected boolean keepPassengerFree(Entity e) { int idx = getPassengers().indexOf(e); return idx == 1 || (idx == 0 && getPassengers().size() == 1); }

    /** driver front-left, gunner in the turret hatch, four troops on the rear benches */
    @Override protected Vec3 seatOffset(int i) {
        return switch (i) {
            case 0 -> new Vec3(0.45, 0.2, 2.55);
            case 1 -> new Vec3(0, 1.0, 0.2);
            case 2 -> new Vec3(0.78, 0.06, -1.1);
            case 3 -> new Vec3(-0.78, 0.06, -1.1);
            case 4 -> new Vec3(0.78, 0.06, -2.2);
            default -> new Vec3(-0.78, 0.06, -2.2);
        };
    }
    @Override public boolean gunnerSeat(int seat) { return seat == 1 || (seat == 0 && getPassengers().size() == 1); }
    @Override protected boolean canEngageVehicles() { return true; }
    @Override protected double npcRange() { return 50; }
    private int npcCd;
    @Override protected void npcCombat(Entity t) {
        Vec3 to = t.position().add(0, t.getBbHeight() * 0.5, 0).subtract(turretPivot());
        double d = to.length();
        if (d > 55 || d < 2) return;
        Vec3 dir = to.normalize();
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG), pitch = (float) -(Math.asin(dir.y) * Mth.RAD_TO_DEG);
        setAim(Mth.wrapDegrees(yaw - getYRot()), pitch);
        if (npcCd > 0) { npcCd--; return; }
        npcCd = 7;
        setFlag(F_FIRE, true);
        hitscan(turretPivot().add(dir.scale(2.4)), dir, 70, 3f, null, 0.75f);
        level().broadcastEntityEvent(this, (byte) 9);
    }
    public Vec3 turretPivot() { return position().add(new Vec3(0, 2.25, 0.2).scale(modelScale()).yRot(-getYRot() * Mth.DEG_TO_RAD)); }

    @Override protected void seatInput(ServerPlayer p, int seat, int flags) {
        if (seat == 1 || (seat == 0 && getPassengers().size() == 1)) gunFlags = flags;
    }

    public boolean isIfv() {
        String m = modelId();
        return "ifv_w".equals(m) || "ifv_e".equals(m) || m.contains("ifv") || m.contains("bradley") || m.contains("bmp");
    }
    public boolean isShorad() {
        String m = modelId();
        return "shorad_w".equals(m) || "shorad_e".equals(m) || m.contains("shorad");
    }
    public boolean isMrap() {
        String m = modelId();
        return "mrap_w".equals(m) || "mrap_e".equals(m) || m.contains("mrap");
    }
    public boolean isAtgmEquipped() { return isIfv(); }
    public boolean hasMissiles() { return isIfv() || isShorad(); }
    public boolean isLaser() { return "laser_w".equals(modelId()); }
    public int maxMissilePod() { return isShorad() ? 4 : (isIfv() ? 2 : 0); }

    public String primaryWeaponName() {
        String m = modelId();
        if (isLaser()) return "50KW DE-LASER";
        if (isMrap()) return "12.7MM HMG";
        if ("ifv_w".equals(m) || m.contains("bradley")) return "25MM BUSHMASTER HE";
        if ("ifv_e".equals(m) || m.contains("bmp")) return "30MM 2A72 HE";
        if (isShorad()) return "30MM AA HE";
        return "25MM AUTOCANNON HE";
    }

    public String missileWeaponName() {
        String m = modelId();
        if ("ifv_w".equals(m) || m.contains("bradley")) return "TOW-2B ATGM";
        if (isIfv()) return "9M117 ATGM";
        if ("shorad_w".equals(m)) return "STINGER SAM";
        if (isShorad()) return "9M335 SAM";
        return "";
    }

    @Override protected void serverTick() {
        super.serverTick();
        if (!podInit && hasMissiles()) {
            entityData.set(MISSILE_POD, maxMissilePod());
            podInit = true;
        }
        if (fireCooldown > 0) fireCooldown--;
        if (missileCooldown > 0) {
            missileCooldown--;
            entityData.set(MISSILE_CD, missileCooldown);
        } else if (entityData.get(MISSILE_CD) != 0) {
            entityData.set(MISSILE_CD, 0);
        }
        if (hasMissiles()) {
            int maxPod = maxMissilePod();
            int curPod = missilePod();
            if (curPod < maxPod) {
                if (missileReload <= 0) missileReload = POD_RELOAD_TICKS;
                else if (--missileReload <= 0) {
                    entityData.set(MISSILE_POD, curPod + 1);
                    if (curPod + 1 < maxPod) missileReload = POD_RELOAD_TICKS;
                }
            } else {
                missileReload = 0;
            }
            if (entityData.get(MISSILE_RELOAD) != missileReload) entityData.set(MISSILE_RELOAD, missileReload);
        }

        ServerPlayer g = null;
        int flags = 0;
        if (getPassengers().size() >= 2 && getPassengers().get(1) instanceof ServerPlayer p1) { g = p1; flags = gunFlags; }
        else if (!getPassengers().isEmpty() && getPassengers().get(0) instanceof ServerPlayer p0) { g = p0; flags = inFlags | gunFlags; }
        if (g == null) {
            gunFlags = 0;
            clearLock();
            if (fireCooldown <= 0 && npcCd <= 0) setFlag(F_FIRE, false);
            return;
        }
        if (hasMissiles() && level() instanceof ServerLevel sl) updateLock(sl, g);
        else clearLock();

        if ((flags & IN_FIRE) != 0) fire(g);
        if ((flags & (IN_MISSILE | IN_UP)) != 0) fireMissile(g);
        setFlag(F_FIRE, (flags & IN_FIRE) != 0 && fireCooldown > 0);
    }

    private void clearLock() {
        if (lockTargetId != -1 || lockTicks != 0) {
            lockTargetId = -1;
            lockTicks = 0;
            entityData.set(LOCK_TARGET, -1);
            entityData.set(LOCK_PROG, 0);
        }
    }

    private void updateLock(ServerLevel sl, ServerPlayer gunner) {
        Vec3 eye = gunner.getEyePosition();
        Vec3 dir = gunner.getLookAngle().normalize();
        boolean shorad = isShorad();
        Entity best = null;
        double bestScore = 0.962;   // ~15.8 deg half-cone
        Set<Entity> checked = new HashSet<>();
        for (Entity cand : sl.getEntities(this, new AABB(eye, eye).inflate(180),
                e -> e.isAlive() && e.isPickable() && !e.isSpectator() && !hasPassenger(e) && e != gunner)) {
            Entity root = Dmg.root(cand);
            if (root == this || root == gunner || !checked.add(root)) continue;
            if (!(root instanceof VehicleBase || root instanceof ShipBase || root instanceof LivingEntity)) continue;
            if (AirRules.friend(gunner, root)) continue;
            Vec3 center = root.getBoundingBox().getCenter();
            Vec3 to = center.subtract(eye);
            double d = to.length();
            if (d < 6 || d > 180) continue;
            double dot = to.normalize().dot(dir);
            double score = dot;
            if (root.getId() == lockTargetId) score += 0.012;   // hysteresis to keep current lock stable
            if (shorad && AirRules.aircraft(root)) score += 0.015;
            else if (!shorad && (root instanceof VehicleBase || root instanceof ShipBase)) score += 0.010;
            if (score > bestScore && AirRules.clear(sl, eye, center, this)) {
                bestScore = score;
                best = root;
            }
        }
        if (best != null) {
            if (best.getId() == lockTargetId) {
                lockTicks = Math.min(LOCK_NEED, lockTicks + 1);
            } else {
                lockTargetId = best.getId();
                lockTicks = 1;
            }
            if (entityData.get(LOCK_TARGET) != lockTargetId) entityData.set(LOCK_TARGET, lockTargetId);
            if (entityData.get(LOCK_PROG) != lockTicks) entityData.set(LOCK_PROG, lockTicks);
        } else {
            clearLock();
        }
    }

    public void fireMissile(ServerPlayer gunner) {
        if (!hasMissiles() || missileCooldown > 0 || !(level() instanceof ServerLevel sl)) return;
        boolean free = gunner.getAbilities().instabuild;
        int pod = missilePod();
        if (!free && pod <= 0) return;

        missileCooldown = 20;
        entityData.set(MISSILE_CD, missileCooldown);
        if (!free) {
            entityData.set(MISSILE_POD, Math.max(0, pod - 1));
            if (missileReload <= 0) {
                missileReload = POD_RELOAD_TICKS;
                entityData.set(MISSILE_RELOAD, missileReload);
            }
        }

        Vec3 dir = gunner.getLookAngle().normalize();
        Vec3 right = dir.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 from = turretPivot().add(dir.scale(2.2)).add(right.scale(isIfv() ? 0.9 : 0.7)).add(0, 0.45, 0);

        JetMissile m = Vehicles.JET_MISSILE.get().create(sl);
        if (m == null) return;
        m.moveTo(from.x, from.y, from.z, gunner.getYRot(), gunner.getXRot());
        m.setOwner(gunner);
        m.setCarrier(this);

        // Use currently locked target if valid, else quick tight-cone check
        Entity lock = null;
        if (lockTargetId >= 0 && lockTicks >= LOCK_NEED / 2) {
            Entity cand = sl.getEntity(lockTargetId);
            if (cand != null && cand.isAlive() && !AirRules.friend(gunner, cand)) lock = cand;
        }
        if (lock == null) {
            double best = 0.975;
            for (Entity cand : sl.getEntities(this, new AABB(from, from).inflate(180),
                    e -> e.isAlive() && e.isPickable() && !e.isSpectator() && !hasPassenger(e) && e != gunner)) {
                Entity root = Dmg.root(cand);
                if (root == this || root == gunner || AirRules.friend(gunner, root)) continue;
                if (!(root instanceof VehicleBase || root instanceof ShipBase || root instanceof LivingEntity)) continue;
                Vec3 to = root.getBoundingBox().getCenter().subtract(from);
                double d = to.length();
                if (d < 6 || d > 180) continue;
                double dot = to.normalize().dot(dir);
                if (dot > best && AirRules.clear(sl, from, root.getBoundingBox().getCenter(), this)) {
                    best = dot;
                    lock = root;
                }
            }
        }

        if (isAtgmEquipped()) {
            String mid = modelId();
            boolean usBradley = "ifv_w".equals(mid) || mid.contains("bradley") || mid.contains("us");
            float directDmg = usBradley ? 88.0f : 72.0f;   // US TOW-2B hits hardest (65-90 anti-armor range)
            float blastPower = usBradley ? 3.0f : 2.6f;
            m.configureAtgm(directDmg, blastPower, gunner);
            m.shoot(dir, 1.45);
            if (lock != null) m.setAtgmTarget(lock);
        } else {
            m.setPower(3.2f);
            m.shoot(dir, 2.2);
            if (lock != null) m.setHoming(lock);
        }

        sl.addFreshEntity(m);
        // Launch flash and backblast smoke
        sl.sendParticles(ParticleTypes.FLASH, from.x, from.y, from.z, 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 10, 0.15, 0.15, 0.15, 0.08);
        Vec3 back = from.subtract(dir.scale(1.6));
        sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, back.x, back.y, back.z, 10, 0.25, 0.2, 0.25, 0.04);
        sl.playSound(null, from.x, from.y, from.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.NEUTRAL, 1.5f, isAtgmEquipped() ? 0.95f : 1.25f);
        level().broadcastEntityEvent(this, (byte) 9);
    }

    @Override public void horn() { super.horn(); }

    public void fire(ServerPlayer gunner) {
        if (fireCooldown > 0 || !(level() instanceof ServerLevel sl)) return;
        boolean laser = isLaser();
        boolean mrap = isMrap();
        boolean heavyAc = !laser && !mrap;
        if (!laser && !consumeAmmo(gunner, 8)) { fireCooldown = 10; return; }
        fireCooldown = laser ? 4 : (heavyAc ? 4 : 3);
        Vec3 dir = gunner.getLookAngle().normalize();
        Vec3 from = turretPivot().add(dir.scale(2.4));
        double range = laser ? 140 : 112;
        Vec3 to = from.add(dir.scale(range));
        BlockHitResult bh = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, gunner));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(gunner, from, end, new AABB(from, end).inflate(laser ? 1.5 : 1.0),
                e -> e.isPickable() && !e.isSpectator() && e != this && !(e instanceof VehiclePart vp && vp.getParent() == this)
                        && e.getRootVehicle() != getRootVehicle() && !hasPassenger(e) && e != gunner, range * range);
        if (eh != null) {
            end = eh.getLocation();
            Entity t = eh.getEntity();
            Entity root = Dmg.root(t);
            float dmg = laser ? 20.0f : Dmg.gun(heavyAc ? 10.0f : 7.5f, true);
            t.hurt(sl.damageSources().playerAttack(gunner), dmg);
            if (laser && t instanceof JetMissile) t.discard();
            if (t instanceof LivingEntity le) le.invulnerableTime = 0;
            sl.sendParticles(laser ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.CRIT, end.x, end.y, end.z, 8, 0.15, 0.15, 0.15, 0.15);
            if (!laser) autocannonSplash(sl, gunner, end, root, heavyAc);
        } else if (bh.getType() != HitResult.Type.MISS) {
            if (laser) {
                sl.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 3, 0.05, 0.05, 0.05, 0.01);
            } else {
                Vec3 blastPos = Dmg.off(bh, 0.35);
                autocannonSplash(sl, gunner, blastPos, null, heavyAc);
                autocannonBreakBlocks(sl, gunner, bh, dir, heavyAc);
            }
        }
        double len = end.subtract(from).length();
        Vec3 step = len > 1e-4 ? end.subtract(from).normalize() : dir;
        DustParticleOptions dust = laser
                ? new DustParticleOptions(new Vector3f(0.15f, 0.95f, 1.0f), 1.1f)
                : new DustParticleOptions(new Vector3f(1f, 0.78f, 0.22f), heavyAc ? 0.95f : 0.75f);
        for (double d = 0.5; d < len; d += (laser ? 1.2 : 1.6)) {
            Vec3 p = from.add(step.scale(d));
            sl.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        sl.sendParticles(laser ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.FLAME, from.x, from.y, from.z, 3, 0.06, 0.06, 0.06, 0.01);
        sl.playSound(null, from.x, from.y, from.z, laser ? SoundEvents.BEACON_ACTIVATE : ModSounds.GUN_RIFLE.get(), SoundSource.NEUTRAL, 1.5f, laser ? 1.8f : 0.72f + random.nextFloat() * 0.1f);
        level().broadcastEntityEvent(this, (byte) 9);
    }

    private void autocannonSplash(ServerLevel sl, ServerPlayer gunner, Vec3 center, Entity directRoot, boolean heavyAc) {
        String mid = modelId();
        double radius = heavyAc ? (("ifv_e".equals(mid) || "shorad_e".equals(mid)) ? 3.2 : 3.0) : 1.8;
        float maxDmg = Dmg.gun(heavyAc ? 7.5f : 3.0f, true);
        Set<Entity> seen = new HashSet<>();
        if (directRoot != null) seen.add(directRoot);
        for (Entity cand : sl.getEntities(this, new AABB(center, center).inflate(radius),
                e -> e.isAlive() && e.isPickable() && !e.isSpectator() && e != gunner && !hasPassenger(e))) {
            Entity root = Dmg.root(cand);
            if (root == this || root == gunner || !seen.add(root)) continue;
            if (AirRules.friend(gunner, root)) continue;
            if (Hooks.protectedArea.is(sl, root.blockPosition())) continue;
            AABB bb = cand.getBoundingBox();
            double cx = Mth.clamp(center.x, bb.minX, bb.maxX);
            double cy = Mth.clamp(center.y, bb.minY, bb.maxY);
            double cz = Mth.clamp(center.z, bb.minZ, bb.maxZ);
            double dist = Math.sqrt((center.x - cx) * (center.x - cx) + (center.y - cy) * (center.y - cy) + (center.z - cz) * (center.z - cz));
            if (dist >= radius) continue;
            float falloff = (float) (1.0 - dist / radius);
            float splashDmg = maxDmg * falloff;
            if (splashDmg > 0.5f) {
                root.hurt(sl.damageSources().explosion(this, gunner), splashDmg);
                if (root instanceof LivingEntity le) le.invulnerableTime = 0;
            }
        }
        if (heavyAc) {
            sl.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z, 1, 0.15, 0.15, 0.15, 0);
            sl.sendParticles(ParticleTypes.FLAME, center.x, center.y, center.z, 6, 0.3, 0.3, 0.3, 0.08);
            sl.sendParticles(ParticleTypes.SMOKE, center.x, center.y, center.z, 8, 0.35, 0.35, 0.35, 0.04);
            sl.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 0.7f, 1.55f + random.nextFloat() * 0.25f);
        } else {
            sl.sendParticles(ParticleTypes.SMOKE, center.x, center.y, center.z, 4, 0.15, 0.15, 0.15, 0.02);
            sl.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z, 4, 0.15, 0.15, 0.15, 0.1);
        }
    }

    /** Autocannon light block destruction: destroys 1-2 soft/medium blocks (0 <= hardness <= 4.0f), strictly respecting claims & protected areas. */
    private void autocannonBreakBlocks(ServerLevel sl, ServerPlayer gunner, BlockHitResult bh, Vec3 dir, boolean heavyAc) {
        if (gunner == null) return;
        float maxHardness = heavyAc ? 4.0f : 1.5f;
        BlockPos hitPos = bh.getBlockPos();
        int broken = 0;
        if (tryBreakAutocannonBlock(sl, hitPos, gunner, maxHardness)) broken++;
        if (!heavyAc) return;

        Direction shotDir = Direction.getNearest(dir.x, dir.y, dir.z);
        Direction face = bh.getDirection();
        Direction[] order = new Direction[6];
        order[0] = shotDir;
        int idx = 1;
        for (Direction d : Direction.values()) {
            if (d != shotDir && d != face && idx < 6) order[idx++] = d;
        }
        if (idx < 6) order[idx] = face;
        // Pick a random perpendicular/penetration neighbor first so holes look organic
        int start = random.nextInt(Math.max(1, idx));
        for (int k = 0; k < idx && broken < 2; k++) {
            Direction d = order[(start + k) % idx];
            if (d == null) continue;
            if (tryBreakAutocannonBlock(sl, hitPos.relative(d), gunner, maxHardness)) {
                broken++;
                break;
            }
        }
    }

    private static boolean tryBreakAutocannonBlock(ServerLevel sl, BlockPos pos, ServerPlayer gunner, float maxHardness) {
        if (Hooks.protectedArea.is(sl, pos)) return false;
        if (!Hooks.canBuild.can(gunner, pos)) return false;
        if (sl.getBlockEntity(pos) != null) return false;
        BlockState st = sl.getBlockState(pos);
        if (st.isAir() || !st.getFluidState().isEmpty()) return false;
        float hardness = st.getDestroySpeed(sl, pos);
        if (hardness < 0f || hardness > maxHardness) return false;
        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 10, 0.35, 0.35, 0.35, 0.12);
        sl.destroyBlock(pos, false);
        return true;
    }

    @Override public void handleEntityEvent(byte id) { if (id == 9) recoil = 1f; else super.handleEntityEvent(id); }

    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        super.visualTick(signed, accel, yawRate, mv);
        Entity g = getPassengers().size() > 1 ? getPassengers().get(1) : (!getPassengers().isEmpty() ? getPassengers().get(0) : null);
        if (g != null) {
            turretYaw = Mth.wrapDegrees(g.getYRot() - getYRot());
            gunPitch = Mth.clamp(g.getXRot(), -65f, 25f);
        } else { turretYaw += (aimYaw() - turretYaw) * 0.2f; gunPitch += (Mth.clamp(aimPitch(), -65f, 25f) - gunPitch) * 0.2f; }
        float d = turretYaw - prevTurretYaw;
        if (d > 180) prevTurretYaw += 360; else if (d < -180) prevTurretYaw -= 360;
    }
}
