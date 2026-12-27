/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Dmg;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.defense.DefConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Anti-ship missile: leaves its tube, comes down to just above the water, flies to the ship it was fired at and hits it hard.
 * Anything else takes little. It never loads a chunk (it ends where the world does not run) and is not saved.
 */
public class ShipMissileEntity extends Entity {
    public static final int LIFE = 950;
    public static final float DAMAGE = 110f;
    private static final double CRUISE = 2.45, LOW = 2.6;

    public String faction = "";
    public UUID shooter, fromShip;       // shooter = the player who fired it, may be null
    private UUID target;
    private Vec3 aim = Vec3.ZERO;        // the last known place of the target
    private int life;
    private int maxLife = LIFE;
    private float dmgMul = 1.0f, evadeMul = 1.0f;
    private double speedMul = 1.0;
    private boolean groundMode = false;

    public void setDoctrine(float dmgMul, double speedMul, float evadeMul) {
        this.dmgMul = dmgMul; this.speedMul = speedMul; this.evadeMul = evadeMul;
    }
    public void setMaxLife(int ticks) { this.maxLife = Math.max(LIFE, ticks); }
    public float evadeMul() { return evadeMul; }

    public ShipMissileEntity(EntityType<? extends ShipMissileEntity> type, Level level) { super(type, level); noPhysics = true; }

    void launch(Vec3 from, Vec3 dir, ShipBase t, Vec3 at) {
        target = t == null ? null : t.getUUID();
        groundMode = false;
        aim = at;
        setPos(from);
        face(dir.normalize().scale(0.55));
        yRotO = getYRot(); xRotO = getXRot();
    }

    void launchEntity(Vec3 from, Vec3 dir, Entity t, Vec3 at) {
        target = t == null ? null : t.getUUID();
        groundMode = !(t instanceof ShipBase);
        aim = at;
        setPos(from);
        face(dir.normalize().scale(0.55));
        yRotO = getYRot(); xRotO = getXRot();
    }

    public UUID targetId() { return target; }

    /** Looks only: fired by the Missile Launcher truck, so it is drawn as the big missile. */
    private static final EntityDataAccessor<Boolean> TRUCK = SynchedEntityData.defineId(ShipMissileEntity.class, EntityDataSerializers.BOOLEAN);
    public boolean fromTruck() { return entityData.get(TRUCK); }
    void setFromTruck() { entityData.set(TRUCK, true); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(TRUCK, false); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return false; }
    @Override public boolean isAttackable() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 1200 * 1200; }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(fromTruck() ? 7 : 4); }

    private void face(Vec3 v) {
        setDeltaMovement(v);
        setYRot((float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG));
        setXRot((float) (Mth.atan2(-v.y, v.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) { trail(); return; }
        ServerLevel sl = (ServerLevel) level();
        if (++life > maxLife) { splash(sl); return; }
        Entity raw = target != null ? sl.getEntity(target) : null;
        ShipBase t = raw instanceof ShipBase s && ShipMissiles.afloat(s) ? s : null;
        Entity gTgt = t == null && raw != null && raw.isAlive() && !raw.isRemoved() ? raw : null;
        if (t != null) aim = centre(t);
        else if (gTgt != null) aim = gTgt.getBoundingBox().getCenter();
        else {
            target = null;
            if (!groundMode && life > 20 && life % 10 == 0 && aim.distanceToSqr(position()) < 120 * 120) {   // the ship is gone: another enemy close to that place
                ShipBase n = ShipMissiles.nearest(sl, aim, 40, this::enemy);
                if (n != null) { target = n.getUUID(); aim = centre(n); t = n; }
            }
        }
        Vec3 pos = position(), v = steer(sl, pos, t != null || gTgt != null), to = pos.add(v);
        if (!ChunkGate.hasBlock(sl, Mth.floor(to.x), Mth.floor(to.z)) || !sl.isPositionEntityTicking(BlockPos.containing(to))) { discard(); return; }
        if (life > 5 && collide(sl, pos, to)) return;
        face(v);
        setPos(to);
        if (life % 14 == 0) sl.playSound(null, to.x, to.y, to.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 1.6f, 0.55f);
        if (t instanceof WarShip w && life > 14 && life % 5 == 0) ShipMissiles.closeIn(sl, w, this);
    }

    private static Vec3 centre(ShipBase s) {
        double up = s instanceof WarShip w ? w.cls().deck * 0.85 : s.getBbHeight() * 0.5;
        return s.position().add(0, up, 0);
    }

    /** Next movement: straight out of the tube, then low over the water, at the end straight at the ship. */
    private Vec3 steer(ServerLevel sl, Vec3 pos, boolean locked) {
        Vec3 v = getDeltaMovement();
        double speed = Math.min(CRUISE * speedMul, v.length() + 0.14 * speedMul);
        Vec3 dir = v.normalize();
        if (life <= 8) return dir.scale(speed);
        Vec3 d = aim.subtract(pos);
        double hd = d.horizontalDistance();
        if (!locked && hd < 4) life = Math.max(life, maxLife - 8);   // nothing there: it falls into the sea
        Vec3 want;
        if (hd < (groundMode ? 32 : 24) || !locked && life > maxLife - 9) want = !locked && hd < 6 ? new Vec3(dir.x, -0.7, dir.z).normalize() : d.normalize();
        else {
            double cruiseAlt = groundMode ? 6.5 : LOW;
            int ax = Mth.floor(pos.x + dir.x * 11), az = Mth.floor(pos.z + dir.z * 11);
            double floor = ChunkGate.hasBlock(sl, ax, az) ? sl.getHeight(Heightmap.Types.MOTION_BLOCKING, ax, az) : pos.y - cruiseAlt;
            if (groundMode) {
                int ax2 = Mth.floor(pos.x + dir.x * 22), az2 = Mth.floor(pos.z + dir.z * 22);
                if (ChunkGate.hasBlock(sl, ax2, az2)) floor = Math.max(floor, sl.getHeight(Heightmap.Types.MOTION_BLOCKING, ax2, az2));
            }
            double vy = Mth.clamp((floor + cruiseAlt - pos.y) * 0.11, -0.42, 0.46);
            want = new Vec3(d.x / hd, vy, d.z / hd).normalize();
        }
        double max = (life < 30 ? 10 : hd < 24 ? 9 : 5) * Mth.DEG_TO_RAD;   // turns to the side and up / down on their own, so a turn never dips it into the sea
        double yaw = Mth.atan2(dir.x, dir.z), turn = Mth.atan2(want.x, want.z) - yaw;
        if (turn > Math.PI) turn -= 2 * Math.PI; else if (turn < -Math.PI) turn += 2 * Math.PI;
        double climb = Math.asin(Mth.clamp(dir.y, -1, 1)), lift = Math.asin(Mth.clamp(want.y, -1, 1)) - climb;
        yaw += Mth.clamp(turn, -max, max);
        climb += Mth.clamp(lift, -max, max);
        want = new Vec3(Math.sin(yaw) * Math.cos(climb), Math.sin(climb), Math.cos(yaw) * Math.cos(climb));
        return want.scale(speed);
    }

    /** Ships it may hit: the one it was fired at, and enemies in the way. Own side, neutral ships and freighters are flown over. */
    boolean enemy(ShipBase s) {
        if (s instanceof NpcShip || s.getUUID().equals(fromShip)) return false;
        if (s.getUUID().equals(target)) return true;
        String f = NavalWar.factionOf(s);
        if (f == null || f.equals(faction)) return false;
        return NavalWar.atWar(faction, f);
    }

    private boolean collide(ServerLevel sl, Vec3 from, Vec3 to) {
        var ships = sl.getEntitiesOfClass(ShipBase.class, new AABB(from, to).inflate(48, 14, 48), s -> ShipMissiles.afloat(s) && enemy(s));
        for (int k = 1; k <= 3 && !ships.isEmpty(); k++) {
            Vec3 p = from.lerp(to, k / 3.0);
            for (ShipBase s : ships) {
                if (s instanceof WarShip w ? !w.shellHit(p) : s.geo() != null ? DeckPhysics.distToHull(s, p) > 0.4 : !s.getBoundingBox().inflate(0.6).contains(p)) continue;
                setPos(p);
                blast(sl, p);
                float dmg = Math.min(Dmg.gun(DAMAGE * dmgMul, shooter != null), s.maxHealth() * 0.6f);   // no ship goes down from one hit
                if (s instanceof FleetShip f) f.takeHitAt(dmg, p, faction, shooter);
                else s.takeShellHit(dmg, faction, shooter);
                discard();
                return true;
            }
        }
        if (groundMode) {
            var grounds = sl.getEntities(this, new AABB(from, to).inflate(3.0), e -> e.isAlive() && (e instanceof net.indcomplex.vehicles.VehicleBase || e instanceof LivingEntity) && !(e instanceof ShipBase));
            for (Entity ge : grounds) {
                if (ge.getUUID().equals(shooter)) continue;
                if (ge.getBoundingBox().inflate(1.2).clip(from, to).isPresent() || ge.position().distanceToSqr(to) < 6.25) {
                    land(sl, ge.getBoundingBox().getCenter());
                    return true;
                }
            }
        }
        var fs = sl.getFluidState(BlockPos.containing(to));
        if (fs.is(FluidTags.WATER)) { setPos(to); splash(sl); return true; }
        var bh = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (bh.getType() == HitResult.Type.MISS) return false;
        land(sl, Dmg.off(bh, 0.4));
        return true;
    }

    /** Hits ground or a building: the block rule of the tactical missile (config, protected areas; claims are kept by their own guard), and a small hole. */
    void land(ServerLevel sl, Vec3 p) {
        setPos(p);
        boolean blocks = DefConfig.MISSILE_BLOCK_DAMAGE.get() && !Hooks.protectedArea.is(sl, BlockPos.containing(p))
                && (shooter != null || sl.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING));
        Entity own = shooter == null ? null : sl.getPlayerByUUID(shooter);
        if (blocks) sl.explode(own, Explosion.getDefaultDamageSource(sl, own), new ExplosionDamageCalculator() {
            @Override public boolean shouldDamageEntity(Explosion x, Entity e) { return false; }   // blast() does that, and spares its own side
            @Override public float getKnockbackMultiplier(Entity e) { return 0f; }
        }, p.x, p.y, p.z, 1.8f, false, Level.ExplosionInteraction.BLOCK);
        blast(sl, p);
        discard();
    }

    private void blast(ServerLevel sl, Vec3 p) {
        NavalWar.fx(sl, ParticleTypes.EXPLOSION_EMITTER, p.x, p.y, p.z, 2, 0.8, 0.5, 0.8, 0);
        NavalWar.fx(sl, ParticleTypes.FLAME, p.x, p.y, p.z, 34, 1.2, 0.9, 1.2, 0.16);
        NavalWar.fx(sl, ParticleTypes.LARGE_SMOKE, p.x, p.y + 0.8, p.z, 34, 1.4, 1.1, 1.4, 0.07);
        NavalWar.fx(sl, ParticleTypes.LAVA, p.x, p.y, p.z, 12, 0.8, 0.5, 0.8, 0.2);
        sl.playSound(null, p.x, p.y, p.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.HOSTILE, 5f, 0.85f + random.nextFloat() * 0.1f);
        var owned = sl.dimension() == Level.OVERWORLD ? net.indcomplex.property.PropertyData.get(sl) : null;
        double blastR = groundMode ? 9.0 : 4.0;
        for (net.indcomplex.vehicles.VehicleBase vb : sl.getEntitiesOfClass(net.indcomplex.vehicles.VehicleBase.class, new AABB(p, p).inflate(blastR), Entity::isAlive)) {
            double d = vb.getBoundingBox().getCenter().distanceTo(p);
            if (d < blastR) {
                float vDmg = (float) (DAMAGE * dmgMul * (groundMode ? 0.85 : 0.45) * (1.0 - d / (blastR + 1.5)));
                vb.hurt(sl.damageSources().explosion(null, shooter == null ? null : sl.getPlayerByUUID(shooter)), vDmg);
            }
        }
        for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, new AABB(p, p).inflate(blastR), LivingEntity::isAlive)) {
            if (le.getUUID().equals(shooter) || le.getVehicle() instanceof ShipBase sb && faction.equals(NavalWar.factionOf(sb))) continue;
            // owned land: armour stands, pets and staff there stay unharmed
            if (!(le instanceof net.minecraft.world.entity.player.Player) && !(le instanceof net.minecraft.world.entity.monster.Enemy)
                    && !(le instanceof net.indcomplex.factions.Soldier) && !le.getTags().contains("indc_raider")
                    && owned != null && net.indcomplex.property.Protection.protectedPos(owned, le.blockPosition())) continue;
            double d = le.position().add(0, le.getBbHeight() * 0.5, 0).distanceTo(p);
            if (d < blastR) le.hurt(sl.damageSources().explosion(null, shooter == null ? null : sl.getPlayerByUUID(shooter)), (float) ((groundMode ? 36.0 * dmgMul : 14.0) * (1 - d / blastR)));
        }
    }

    private void splash(ServerLevel sl) {
        for (int h = 0; h < 7; h++) NavalWar.fx(sl, ParticleTypes.SPLASH, getX(), getY() + h, getZ(), 14, 0.7, 0.3, 0.7, 0.2);
        NavalWar.fx(sl, ParticleTypes.CLOUD, getX(), getY() + 1, getZ(), 10, 0.8, 0.8, 0.8, 0.03);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 3f, 0.6f);
        discard();
    }

    /** Hit by the close-in guns of the ship: breaks up in the air. */
    void shotDown(ServerLevel sl) {
        NavalWar.fx(sl, ParticleTypes.EXPLOSION, getX(), getY(), getZ(), 3, 0.5, 0.5, 0.5, 0);
        NavalWar.fx(sl, ParticleTypes.FLAME, getX(), getY(), getZ(), 14, 0.5, 0.5, 0.5, 0.12);
        NavalWar.fx(sl, ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 12, 0.6, 0.6, 0.6, 0.05);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2.5f, 1.3f);
        discard();
    }

    private void trail() {
        Vec3 d = Vec3.directionFromRotation(getXRot(), getYRot());
        double k = fromTruck() ? 5.8 : 2.4;
        if (tickCount < 8) for (int i = 0; i < 4; i++)
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, getX() - d.x * k, getY() - d.y * k, getZ() - d.z * k,
                    -d.x * 0.12 + random.nextGaussian() * 0.05, 0.02, -d.z * 0.12 + random.nextGaussian() * 0.05);
        for (int i = 0; i < 3; i++) {
            double b = k + i * 0.45;
            level().addParticle(i == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.LARGE_SMOKE, true, getX() - d.x * b, getY() - d.y * b, getZ() - d.z * b, 0, 0.012, 0);
        }
        level().addParticle(ParticleTypes.FLAME, true, getX() - d.x * k, getY() - d.y * k, getZ() - d.z * k, -d.x * 0.12, -d.y * 0.12, -d.z * 0.12);
    }
}
