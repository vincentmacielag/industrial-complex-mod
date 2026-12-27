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
import net.indcomplex.machine.Parts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Shared ship physics: arcade water floating, throttle/steer, health, seats, multiplayer lerp. */
public abstract class ShipBase extends Entity {
    protected static final EntityDataAccessor<Float> HEALTH = SynchedEntityData.defineId(ShipBase.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(ShipBase.class, EntityDataSerializers.OPTIONAL_UUID);

    private int lerpSteps;
    private double lerpX, lerpY, lerpZ, lerpYRot, lerpXRot;
    private int hornCooldown;
    public int hurtFlash;

    // client-only render state
    public float visSpeed, prevVisSpeed, tiltPitch, prevTiltPitch, tiltRoll, prevTiltRoll, propAngle, prevPropAngle, turnVis;
    public float waveTime;
    private boolean soundStarted;

    /** hit segments (NeoForge PartEntity), follow the ship pose each tick; ids are parent+1+i so client and server agree */
    public final ShipPart[] parts;
    public final DeckPhysics.State deck = new DeckPhysics.State();

    protected ShipBase(EntityType<?> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
        parts = new ShipPart[partPool()];
        for (int i = 0; i < parts.length; i++) parts[i] = new ShipPart(this);
        fixPartIds();
    }
    /** how many hit segments this ship type can own (0 = none) */
    protected int partPool() { return 0; }
    /** walkable geometry in the ship frame, or null if this ship (right now) can't be walked on */
    public ShipGeo geo() { return null; }
    public boolean walkable() { return geo() != null; }
    public net.indcomplex.naval.inside.Inside inside() { return null; }
    public long inDoors() { return 0L; }
    public void inDoors(long bits) {}
    public boolean sinking() { return false; }
    public boolean burning() { return false; }
    public int crewVis() { return 0; }
    public void crewVis(int bits) {}
    public CompoundTag inSeats() { return new CompoundTag(); }
    public void inSeats(CompoundTag t) {}
    public int door(int i) { return 0; }
    public float insideLength() { ShipGeo g = geo(); return g != null ? g.halfLen * 2f : (float) (halfLength() * 2.0); }
    public float insideHeight() { ShipGeo g = geo(); return g != null ? g.maxY : 10f; }
    public float healthFrac() { return maxHealth() > 0f ? health() / maxHealth() : 1f; }
    /** dock gangway: 0 none, +1 on the left flank, -1 on the right; deck height and quay height in the ship frame */
    public int gangSide() { return 0; }
    public float gangTop() { return 0; }
    public float quayTop() { return 0; }
    private void fixPartIds() {
        for (int i = 0; i < parts.length; i++) parts[i].setId(getId() + 1 + i);
        if (parts.length > 0) ENTITY_COUNTER.accumulateAndGet(getId() + parts.length + 1, Math::max);
    }
    @Override public void setId(int id) { super.setId(id); if (parts != null) fixPartIds(); }
    @Override public boolean isMultipartEntity() { return parts.length > 0; }
    @Override public net.neoforged.neoforge.entity.PartEntity<?>[] getParts() { return parts; }

    // ---------------------------------------------------------------- tuning (per ship)
    public abstract float maxHealth();
    public abstract double maxSpeed();
    public abstract double accel();
    public abstract double turnRate();
    protected abstract double draft();
    public abstract int maxSeats();
    /** Seat position in blocks, model space (x left+, y up, z forward+), for seat index i. */
    protected abstract Vec3 seatOffset(int i);
    public abstract net.minecraft.world.item.Item shipItem();
    protected abstract int wreckPlates();
    /** length used to sample the water line (blocks, bow to stern half-length). */
    protected double halfLength() { return 2.0; }
    public float hornPitch() { return 1f; }
    /** Extra render roll / pitch (degrees), e.g. a sinking list. */
    public float extraRoll(float pt) { return 0f; }
    public float extraPitch(float pt) { return 0f; }

    // ---------------------------------------------------------------- data
    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(HEALTH, maxHealth()).define(OWNER, Optional.empty()); }
    public float health() { return entityData.get(HEALTH); }
    public void setHealth(float h) { entityData.set(HEALTH, Mth.clamp(h, 0, maxHealth())); }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        if (t.hasUUID("Owner")) { company = t.getString("OwnerCo"); entityData.set(OWNER, Optional.of(t.getUUID("Owner"))); }
        if (t.contains("Health")) entityData.set(HEALTH, t.getFloat("Health"));
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        t.putFloat("Health", health());
        if (owned()) { t.putUUID("Owner", owner()); if (!company.isEmpty()) t.putString("OwnerCo", company); }
    }

    private String company = "";
    private UUID wheelOk;   // the driver who was let through last
    public UUID owner() { return entityData == null ? null : entityData.get(OWNER).orElse(null); }
    public String company() { return company; }
    public boolean owned() { return owner() != null; }
    public void setOwner(UUID who, String company) {
        this.company = company == null ? "" : company;
        entityData.set(OWNER, Optional.of(who));
        wheelOk = null;
    }
    protected static boolean isOwnerKey(EntityDataAccessor<?> key) { return OWNER.equals(key); }
    /** A stranger may ride along behind somebody of the crew, never alone. */
    private boolean mayBoard(Player p) {
        return !owned() || level().isClientSide || NavyRules.mayUse(this, p) || getFirstPassenger() instanceof Player d && NavyRules.mayUse(this, d);
    }
    /** The wheel falls to whoever sits first: put a stranger off. */
    private void guardWheel() {
        if (!owned() || !(getFirstPassenger() instanceof Player d)) { wheelOk = null; return; }
        if (d.getUUID().equals(wheelOk) && tickCount % 100 != 0) return;
        if (NavyRules.allowed(this, d)) wheelOk = d.getUUID(); else d.stopRiding();
    }

    // ---------------------------------------------------------------- misc entity plumbing
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return true; }
    @Override public boolean isPushable() { return true; }
    @Override public boolean isEffectiveAi() { return !level().isClientSide; }
    @Override public boolean fireImmune() { return true; }
    @Override protected Component getTypeName() { return Component.translatable(shipItem().getDescriptionId()); }
    @Override public ItemStack getPickResult() { return new ItemStack(shipItem()); }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(halfLength() + 1.5); }
    @Override public boolean causeFallDamage(float f, float m, DamageSource s) { return false; }
    @Override protected void checkFallDamage(double y, boolean onGround, BlockState st, BlockPos pos) { fallDistance = 0; }
    @Override public boolean canCollideWith(Entity e) { return (e.canBeCollidedWith() || e.isPushable()) && !isPassengerOfSameVehicle(e); }
    @Override public boolean hasExactlyOnePlayerPassenger() {
        return super.hasExactlyOnePlayerPassenger() && (!owned() || getPassengers().stream().anyMatch(p -> p.getUUID().equals(owner())));
    }
    @Override public void push(Entity e) { if (e instanceof ShipBase) { if (e.getBoundingBox().minY < getBoundingBox().maxY) super.push(e); } }

    @Override protected boolean canAddPassenger(Entity p) { return getPassengers().size() < maxSeats() && (!(p instanceof Player q) || mayBoard(q)); }
    @Override public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof LivingEntity l ? l : super.getControllingPassenger();
    }
    @Override protected Vec3 getPassengerAttachmentPoint(Entity e, EntityDimensions dims, float scale) {
        int i = Math.max(0, getPassengers().indexOf(e));
        Vec3 o = seatOffset(Math.min(i, maxSeats() - 1));
        return o.yRot(-getYRot() * Mth.DEG_TO_RAD);
    }
    @Override protected void positionRider(Entity p, Entity.MoveFunction cb) {
        super.positionRider(p, cb);
        if (p instanceof LivingEntity && getPassengers().indexOf(p) == 0) {
            p.setYBodyRot(getYRot());
        }
    }
    @Override public void onPassengerTurned(Entity e) { if (getPassengers().indexOf(e) != 1 || !(this instanceof PatrolBoat)) e.setYBodyRot(getYRot()); }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity l) {
        return new Vec3(getX(), getBoundingBox().maxY + 0.05, getZ());
    }

    // ---------------------------------------------------------------- damage
    @Override public boolean isInvulnerableTo(DamageSource s) {
        return super.isInvulnerableTo(s) || s.is(DamageTypeTags.IS_FALL) || s.is(DamageTypeTags.IS_DROWNING)
                || (s.getEntity() != null && hasPassenger(s.getEntity())) || s.is(DamageTypeTags.IS_FIRE);
    }
    @Override public boolean hurt(DamageSource s, float amount) {
        if (isRemoved()) return true;
        if (level().isClientSide) return true;
        if (isInvulnerableTo(s)) return false;
        hurtFlash = 8;
        level().broadcastEntityEvent(this, (byte) 2);
        if (s.getEntity() instanceof Player p && p.getAbilities().instabuild) { ejectPassengers(); discard(); return true; }
        setHealth(health() - amount);
        playSound(SoundEvents.ANVIL_LAND, 0.3f, 1.4f + random.nextFloat() * 0.3f);
        if (health() <= 0) wreck();
        return true;
    }
    public void takeShellHit(float dmg, String shooterFaction, UUID shooter) { hurt(level().damageSources().explosion(null, null), dmg); }
    @Override public void handleEntityEvent(byte id) { if (id == 2) hurtFlash = 8; else super.handleEntityEvent(id); }

    protected void wreck() {
        if (!(level() instanceof ServerLevel sl)) return;
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 40, 1.5, 0.8, 1.5, 0.05);
        sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 1.4f, 1f);
        ejectPassengers();
        onWreck(sl);
        var plates = Parts.get("hull_plate");
        if (plates != null) spawnAtLocation(new ItemStack(plates.get(), wreckPlates() / 2 + random.nextInt(wreckPlates() / 2 + 1)));
        discard();
    }
    protected void onWreck(ServerLevel sl) {}

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        var plates = Parts.get("hull_plate");
        if (plates != null && held.is(plates.get())) {
            if (health() >= maxHealth()) return InteractionResult.PASS;
            if (!level().isClientSide) {
                setHealth(health() + maxHealth() * 0.25f);
                if (!player.getAbilities().instabuild) held.shrink(1);
                playSound(SoundEvents.ANVIL_USE, 0.6f, 1.2f);
                player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.ship_repaired", "Hull repaired: %s/%s",
                        (int) health(), (int) maxHealth()), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return interactBoard(player, hand);
    }
    protected InteractionResult interactBoard(Player player, InteractionHand hand) {
        if (player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (!level().isClientSide && !mayBoard(player)) { NavyRules.allowed(this, player); return InteractionResult.CONSUME; }
        if (!level().isClientSide) return player.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
        return InteractionResult.SUCCESS;
    }

    // ---------------------------------------------------------------- horn
    public void horn(Player who) {
        if (hornCooldown > 0 || level().isClientSide) return;
        hornCooldown = 30;
        level().playSound(null, getX(), getY(), getZ(), ModSounds.SHIP_HORN.get(), SoundSource.NEUTRAL, 3.0f, hornPitch());
    }

    // ---------------------------------------------------------------- multiplayer lerp (same scheme as vanilla boats)
    @Override public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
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

    // ---------------------------------------------------------------- water
    /** Water surface height (absolute y) at x,z near this ship's height, or NaN. */
    private boolean loadedAt(double x, double z) {
        return !(level() instanceof net.minecraft.server.level.ServerLevel sl) || sl.getChunkSource().getChunkNow(Mth.floor(x) >> 4, Mth.floor(z) >> 4) != null;
    }
    /** Dry land there; a place that isn't loaded counts as open water. */
    protected boolean landAt(double x, double z) { return loadedAt(x, z) && Double.isNaN(surfaceAt(x, z)); }

    protected double surfaceAt(double x, double z) {
        if (!loadedAt(x, z)) return Double.NaN;   // never wait for a chunk on the server tick
        int bx = Mth.floor(x), bz = Mth.floor(z);
        int y = Mth.floor(getY() + 2.5);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(bx, y, bz);
        for (int i = 0; i < 9; i++) {
            FluidState fs = level().getFluidState(p);
            if (fs.is(FluidTags.WATER)) {
                // climb to top of this water column (we may start inside deep water)
                int guard = 0;
                while (guard++ < 6 && level().getFluidState(p.above()).is(FluidTags.WATER)) p.move(0, 1, 0);
                return p.getY() + level().getFluidState(p).getHeight(level(), p);
            }
            p.move(0, -1, 0);
        }
        return Double.NaN;
    }

    protected double targetY() {
        double c = surfaceAt(getX(), getZ());
        if (Double.isNaN(c)) return Double.NaN;
        double sx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), sz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
        double h = halfLength() * 0.5, sum = c; int n = 1;
        double f = surfaceAt(getX() + sx * h, getZ() + sz * h), b = surfaceAt(getX() - sx * h, getZ() - sz * h);
        if (!Double.isNaN(f)) { sum += f; n++; }
        if (!Double.isNaN(b)) { sum += b; n++; }
        return sum / n - draft();
    }

    /** Dev/test: throttle for an unmanned ship (set by /naval drive). */
    public float aiFwd, aiSteer;

    // ---------------------------------------------------------------- tick
    @Override public void tick() {
        if (hornCooldown > 0) hornCooldown--;
        if (hurtFlash > 0) hurtFlash--;
        super.tick();
        if (!level().isClientSide) guardWheel();
        tickLerp();
        if (isControlledByLocalInstance()) {
            float fwd = 0, steer = 0;
            LivingEntity d = getControllingPassenger();
            if (level().isClientSide && d instanceof Player p && p.isLocalPlayer()) { fwd = p.zza; steer = p.xxa; }
            else if (!level().isClientSide && d == null) { fwd = aiFwd; steer = aiSteer; }
            drive(fwd, steer);
            Vec3 before = position();
            move(MoverType.SELF, getDeltaMovement());
            afterMove(before);
        } else {
            setDeltaMovement(Vec3.ZERO);
        }
        if (level().isClientSide) clientTick();
        DeckPhysics.tick(this);
    }

    protected void afterMove(Vec3 before) {}

    protected void drive(float fwd, float steer) {
        Vec3 v = getDeltaMovement();
        double target = targetY();
        boolean wet = !Double.isNaN(target);
        float yaw = getYRot();
        double hx = -Math.sin(yaw * Mth.DEG_TO_RAD), hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        double s = v.x * hx + v.z * hz;
        double lx = v.x - hx * s, lz = v.z - hz * s;
        double max = maxSpeed();
        if (fwd > 0) s += accel() * (wet ? 1 : 0.15);
        else if (fwd < 0) s -= (s > 0 ? accel() * 1.6 : accel() * 0.55) * (wet ? 1 : 0.15);
        s *= fwd == 0 ? (wet ? 0.972 : 0.85) : 0.996;
        s = Mth.clamp(s, -max * 0.4, max);
        double grip = wet ? 0.87 : 0.6;
        lx *= grip; lz *= grip;
        double spd = Math.abs(s) / max;
        float turn = (float) (-steer * turnRate() * Math.min(1.0, 0.2 + spd * 1.6) * (s < -0.02 ? -1 : 1));
        yaw += turn;
        setYRot(yaw);
        turnVis = turn;
        hx = -Math.sin(yaw * Mth.DEG_TO_RAD); hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        double vy;
        if (wet) { vy = Mth.clamp((target - getY()) * 0.4, -0.3, 0.3); }
        else vy = (v.y - 0.06) * 0.98;
        setDeltaMovement(hx * s + lx, vy, hz * s + lz);
        if (horizontalCollision) { Vec3 d = getDeltaMovement(); setDeltaMovement(d.x * 0.6, d.y, d.z * 0.6); }
    }

    // ---------------------------------------------------------------- client visuals
    public boolean engineOn() { return getControllingPassenger() != null; }
    protected void clientTick() {
        prevVisSpeed = visSpeed; prevTiltPitch = tiltPitch; prevTiltRoll = tiltRoll; prevPropAngle = propAngle;
        double dx = getX() - xo, dz = getZ() - zo;
        double sp = Math.sqrt(dx * dx + dz * dz);
        visSpeed += (float) (sp - visSpeed) * 0.35f;
        waveTime += 1;
        float frac = (float) Mth.clamp(visSpeed / maxSpeed(), 0, 1.2);
        float yawRate = Mth.wrapDegrees(getYRot() - yRotO);
        float wantPitch = frac * 5.5f - (frac > 0.5f ? (frac - 0.5f) * 3f : 0);
        float wantRoll = Mth.clamp(yawRate * frac * 1.4f, -14, 14);
        tiltPitch += (wantPitch - tiltPitch) * 0.15f;
        tiltRoll += (wantRoll - tiltRoll) * 0.12f;
        propAngle += visSpeed * 140f + (engineOn() ? 40f : 0f);
        if (!soundStarted || tickCount % 20 == 0) {
            if (engineOn() && (!soundStarted)) {
                soundStarted = true;
                net.indcomplex.client.naval.NavalClient.startEngine(this);
            }
        }
        if (!engineOn()) soundStarted = false;
        wake(frac);
    }
    protected void wake(float frac) {
        if (frac < 0.12f || !isInWater() && Double.isNaN(surfaceAt(getX(), getZ()))) return;
        double w = surfaceAt(getX(), getZ());
        if (Double.isNaN(w)) return;
        double hx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), hz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
        double lx = hz, lz = -hx; // left vector
        int n = 1 + (int) (frac * 3);
        for (int i = 0; i < n; i++) {
            double side = (random.nextBoolean() ? 1 : -1);
            double sternD = -halfLength() * 0.75 - random.nextDouble();
            double bowD = halfLength() * 0.8;
            level().addParticle(ParticleTypes.SPLASH, getX() + hx * sternD + lx * side * (0.6 + random.nextDouble() * 0.8), w + 0.1,
                    getZ() + hz * sternD + lz * side * (0.6 + random.nextDouble() * 0.8), -hx * 0.1, 0.1, -hz * 0.1);
            level().addParticle(ParticleTypes.BUBBLE_POP, getX() + hx * sternD + lx * (random.nextDouble() - 0.5), w + 0.05,
                    getZ() + hz * sternD + lz * (random.nextDouble() - 0.5), 0, 0.02, 0);
            level().addParticle(ParticleTypes.FISHING, getX() + hx * (sternD - 1) + lx * (random.nextDouble() - 0.5) * 2.2, w + 0.02,
                    getZ() + hz * (sternD - 1) + lz * (random.nextDouble() - 0.5) * 2.2, 0, 0, 0);
            if (frac > 0.35f)
                level().addParticle(ParticleTypes.SPLASH, getX() + hx * bowD + lx * side * (0.5 + random.nextDouble() * 0.5), w + 0.2,
                        getZ() + hz * bowD + lz * side * (0.5 + random.nextDouble() * 0.5), lx * side * 0.2, 0.2 + frac * 0.2, lz * side * 0.2);
        }
        if (frac > 0.5f && random.nextInt(3) == 0)
            level().addParticle(ParticleTypes.CLOUD, getX() - hx * halfLength() * 0.9, w + 0.3, getZ() - hz * halfLength() * 0.9, 0, 0.02, 0);
    }

    /** Players standing on this ship's deck ride along (client authoritative for players, server for everything else). */
    protected void carry(Vec3 delta) {
        if (delta.horizontalDistanceSqr() < 1e-8 && Math.abs(delta.y) < 1e-6) return;
        AABB deck = getBoundingBox().inflate(-0.05, 0, -0.05);
        AABB zone = new AABB(deck.minX, deck.maxY - 0.1, deck.minZ, deck.maxX, deck.maxY + 0.6, deck.maxZ);
        List<Entity> list = level().getEntities(this, zone, e -> !e.isPassenger() && !(e instanceof ShipBase) && e.onGround() && !e.noPhysics);
        for (Entity e : list) {
            if (e instanceof Player p) { if (level().isClientSide && p.isLocalPlayer()) p.move(MoverType.SHULKER_BOX, new Vec3(delta.x, 0, delta.z)); }
            else if (!level().isClientSide) e.move(MoverType.SHULKER_BOX, new Vec3(delta.x, 0, delta.z));
        }
    }
}
