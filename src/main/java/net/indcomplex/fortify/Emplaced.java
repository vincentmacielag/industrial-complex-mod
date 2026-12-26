/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.fortify;

import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.compound.Mannable;
import net.indcomplex.core.DamageTypes;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.defense.Defense;
import net.indcomplex.defense.GunType;
import net.indcomplex.factions.Soldier;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.tank.TankEntity;
import net.indcomplex.vehicles.VehicleBase;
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
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.*;

/**
 * The shared mounted weapon (placeable .50, .30, recoilless, TOW, Spike). Right-click to man it, sneak + right-click for the
 * ammo screen. A hired guard can crew it (Mannable); the Spike can also run on its own.
 */
public class Emplaced extends Entity implements Mannable, CompoundDevice {
    public static final EntityDataAccessor<Integer> AMMO = SynchedEntityData.defineId(Emplaced.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Integer> HEAT = SynchedEntityData.defineId(Emplaced.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Float> AIM_YAW = SynchedEntityData.defineId(Emplaced.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> AIM_PITCH = SynchedEntityData.defineId(Emplaced.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Boolean> JAM = SynchedEntityData.defineId(Emplaced.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Boolean> AUTO = SynchedEntityData.defineId(Emplaced.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Integer> RELOAD = SynchedEntityData.defineId(Emplaced.class, EntityDataSerializers.INT);
    // 042 milbase: below (set up by the installers on a stand, so that it shoots over a parapet or through a bunker slit)
    public static final EntityDataAccessor<Boolean> RAISED = SynchedEntityData.defineId(Emplaced.class, EntityDataSerializers.BOOLEAN);
    public static final double STAND = 0.5;
    public static final int JAM_HEAT = 100, OK_HEAT = 40;
    public static final float UP = -35f, DOWN = 22f, VEHICLE_MUL = 2.5f, RANGE = 170f;

    @Nullable private UUID owner;
    private String link = "";
    @Nullable private Mob crew;
    @Nullable private Entity target;
    private long nextShot, lastFired, lastLog;

    public Emplaced(EntityType<?> t, Level l) { super(t, l); }

    public Gun gun() { return Gun.of(getType()); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(AMMO, 0); b.define(HEAT, 0); b.define(AIM_YAW, 0f); b.define(AIM_PITCH, 0f);
        b.define(JAM, false); b.define(AUTO, true); b.define(RELOAD, 0); b.define(RAISED, false);
    }
    public boolean raised() { return entityData.get(RAISED); }
    /** Puts it on its stand; the cell it stands in stays the same. */
    public void raise() { if (!raised()) { entityData.set(RAISED, true); setPos(getX(), getY() + STAND, getZ()); } }
    public int ammo() { return entityData.get(AMMO); }
    public int heat() { return entityData.get(HEAT); }
    public int reloading() { return entityData.get(RELOAD); }
    public boolean jammed() { return entityData.get(JAM); }
    public boolean auto() { return entityData.get(AUTO); }
    public void setAmmo(int n) { entityData.set(AMMO, Mth.clamp(n, 0, gun().max)); }
    public void place(@Nullable UUID who, int rounds) {
        owner = who; setAmmo(rounds);
        entityData.set(AIM_YAW, getYRot());
    }

    // ------------------------------------------------------------------ entity
    @Override public boolean isPickable() { return true; }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override protected boolean canAddPassenger(Entity e) { return getPassengers().isEmpty(); }
    @Override public ItemStack getPickResult() { return new ItemStack(Fortify.gunItem(gun())); }
    @Override protected Vec3 getPassengerAttachmentPoint(Entity e, EntityDimensions d, float scale) { return new Vec3(0, raised() ? 0.15 - STAND : 0.15, -0.85); }
    @Override public LivingEntity getControllingPassenger() { return getFirstPassenger() instanceof LivingEntity le ? le : null; }
    @Override public void onPassengerTurned(Entity e) { clamp(e); }
    @Override protected void positionRider(Entity e, MoveFunction f) { super.positionRider(e, f); clamp(e); }
    private void clamp(Entity e) {
        e.setYBodyRot(getYRot());
        float rel = Mth.wrapDegrees(e.getYRot() - getYRot());
        float c = Mth.clamp(rel, -gun().arc, gun().arc);
        e.yRotO += c - rel; e.setYRot(e.getYRot() + c - rel);
        float pc = Mth.clamp(e.getXRot(), UP, DOWN);
        e.xRotO += pc - e.getXRot(); e.setXRot(pc);
        e.setYHeadRot(e.getYRot());
    }

    @Override public void onAddedToLevel() { super.onAddedToLevel(); if (level() instanceof ServerLevel) Compounds.register(this); }
    @Override public void onRemovedFromLevel() { if (level() instanceof ServerLevel) Compounds.unregister(this); super.onRemovedFromLevel(); }

    public boolean mayUse(Player p) {
        if (owner == null || owner.equals(p.getUUID()) || p.hasPermissions(2) || net.indcomplex.property.CompanyLand.shared(level(), blockPosition(), owner, p.getUUID())) return true;
        return level() instanceof ServerLevel sl && Compounds.ownTerritory(sl, blockPosition(), p.getUUID());
    }

    @Override public InteractionResult interact(Player p, InteractionHand hand) {
        ItemStack st = p.getItemInHand(hand);
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(p instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!mayUse(p)) { p.displayClientMessage(Component.literal("This gun belongs to someone else."), true); return InteractionResult.CONSUME; }
        if (per(st.getItem()) > 0) {
            int used = addAmmo(st.getItem(), st.getCount());
            if (used == 0) p.displayClientMessage(Component.literal(gun().title + " is full."), true);
            else {
                if (!p.isCreative()) st.shrink(used);
                p.displayClientMessage(Component.literal("Loaded: " + ammo() + " rounds."), true);
                level().playSound(null, getX(), getY(), getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.8f, 1.5f);
            }
        } else if (p.isShiftKeyDown()) {
            PacketDistributor.sendToPlayer(sp, new FortifyNet.Open(getId()));
        } else man(sp);
        return InteractionResult.CONSUME;
    }

    /** The player takes the gun; a guard at the post is relieved. */
    public void man(ServerPlayer p) {
        if (!getPassengers().isEmpty() || !mayUse(p)) return;
        if (owner == null) owner = p.getUUID();
        crew = null; target = null;
        p.startRiding(this);
        p.displayClientMessage(Component.literal("Manning the " + gun().title + ". Left-click to fire, sneak to dismount."), true);
    }

    public void pickUp(ServerPlayer p) {
        if (!getPassengers().isEmpty() || !mayUse(p) || isRemoved()) return;
        ItemStack back = packed();
        if (!p.addItem(back)) spawnAtLocation(back);
        discard();
    }
    private ItemStack packed() {
        ItemStack back = new ItemStack(Fortify.gunItem(gun()));
        back.set(Defense.MAG.get(), ammo());
        return back;
    }
    public void toggleAuto() { if (gun() == Gun.SPIKE) { entityData.set(AUTO, !auto()); target = null; } }

    // ------------------------------------------------------------------ ammo
    /** Rounds in one of this item, 0 = the gun does not take it. */
    public int per(Item it) {
        for (Fortify.Ammo a : Fortify.ammo(gun())) if (a.item().get() == it) return a.rounds();
        return 0;
    }
    @Override public List<Item> ammoTypes() {
        List<Item> out = new ArrayList<>();
        for (Fortify.Ammo a : Fortify.ammo(gun())) out.add(a.item().get().asItem());
        return out;
    }
    @Override public int ammoSpace(Item it) { int p = per(it); return p <= 0 ? 0 : (gun().max - ammo()) / p; }
    @Override public int addAmmo(Item it, int count) {
        int n = Math.max(0, Math.min(count, ammoSpace(it)));
        if (n > 0) setAmmo(ammo() + n * per(it));
        return n;
    }
    @Override public float ammoFill() { return ammo() / (float) gun().max; }

    /** Load from a player's inventory (ammo screen button and dry trigger). */
    public int loadFrom(Player p) {
        int taken = 0;
        for (ItemStack s : p.getInventory().items) {
            if (s.isEmpty() || per(s.getItem()) == 0) continue;
            int n = addAmmo(s.getItem(), s.getCount());
            if (n > 0) { if (!p.isCreative()) s.shrink(n); taken += n; }
        }
        return taken;
    }

    // ------------------------------------------------------------------ compound
    @Override public UUID owner() { return owner; }
    @Override public ServerLevel deviceLevel() { return (ServerLevel) level(); }
    @Override public BlockPos devicePos() { return blockPosition(); }
    @Override public String kind() { return gun().kind; }
    @Override public String linkId() { return link; }
    @Override public void setLinkId(String id) { link = id == null ? "" : id; }
    @Override public int defenseValue() { return gun().defense + (crew != null && gun().defense == 2 ? 2 : 0); }
    @Override public boolean working() { return !isRemoved() && ammo() > 0 && !knockedOut(); }
    /** Shot out in a raid: dead until the raid is over. */
    private boolean knockedOut() { return level() instanceof ServerLevel sl && net.indcomplex.war.War.isOffline(sl, blockPosition()); }

    @Override public boolean wantsCrew() { return !isRemoved() && crew == null && getPassengers().isEmpty(); }
    @Override public Mob crew() { return crew; }
    @Override public void setCrew(@Nullable Mob m) { if (m == null || getPassengers().isEmpty()) { crew = m; target = null; } }
    @Override public Vec3 crewSpot() { return position().add(Vec3.directionFromRotation(0, getYRot()).scale(-1.0)).add(0, raised() ? -STAND : 0, 0); }

    // ------------------------------------------------------------------ tick
    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) return;
        if (tickCount % 20 == 0 && sl.getBlockState(blockPosition().below()).getCollisionShape(sl, blockPosition().below()).isEmpty()
                && sl.getBlockState(blockPosition()).getCollisionShape(sl, blockPosition()).isEmpty()) {
            var left = spawnAtLocation(packed()); if (left != null) left.setUnlimitedLifetime();
            discard(); return;
        }
        int h = heat();
        if (h > 0) entityData.set(HEAT, Math.max(0, h - (sl.getGameTime() - lastFired > 6 ? 2 : 1)));
        if (jammed() && heat() < OK_HEAT) entityData.set(JAM, false);
        if (heat() > 70 && tickCount % 4 == 0) sl.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.9, getZ(), 1, 0.1, 0.05, 0.1, 0.01);
        if (reloading() > 0) {
            entityData.set(RELOAD, reloading() - 1);
            if (reloading() == 0) sl.playSound(null, getX(), getY(), getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 0.8f, 1.3f);
        }
        if (crew != null && (!crew.isAlive() || crew.level() != sl || crew.distanceToSqr(crewSpot()) > 16)) crew = null;
        Entity rider = getFirstPassenger();
        if (rider != null) { entityData.set(AIM_YAW, rider.getYRot()); entityData.set(AIM_PITCH, rider.getXRot()); return; }
        if (crew != null || (gun() == Gun.SPIKE && auto() && owner != null)) npcAim(sl);
    }

    private void npcAim(ServerLevel sl) {
        if (ammo() <= 0 || knockedOut()) { target = null; return; }
        if (tickCount % 10 == 0 && (target == null || !valid(sl, target))) target = findTarget(sl);
        if (target == null) return;
        if (!target.isAlive() || target.isRemoved() || target instanceof VehicleBase wreck && wreck.health() <= 0) { target = null; return; }
        Vec3 d = center(target).subtract(muzzleBase());
        if (gun() == Gun.RECOILLESS) { double n = d.length() / 3.5; d = d.add(0, 0.006 * n * (n + 1), 0); }   // hold over: the shell drops 0.012 more each tick (RocketEntity)
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        float cy = entityData.get(AIM_YAW), cp = entityData.get(AIM_PITCH);
        float dy = Mth.wrapDegrees(yaw - cy), dp = Mth.clamp(pitch, UP, DOWN) - cp;
        float ny = cy + Mth.clamp(dy, -gun().turn, gun().turn), np = cp + Mth.clamp(dp, -gun().turn, gun().turn);
        entityData.set(AIM_YAW, ny); entityData.set(AIM_PITCH, np);
        if (crew != null) { crew.setYRot(ny); crew.setYHeadRot(ny); crew.setXRot(np); }
        if (Math.abs(Mth.wrapDegrees(yaw - ny)) < 3f && Math.abs(pitch - np) < 6f && sl.getGameTime() >= nextShot && reloading() == 0 && !jammed() && clearOfPeople(sl))
            shoot(sl, null, d.normalize());
    }
    // 042 milbase: below
    /** A gunner holds fire while a bystander is in or close to the line, or near where a rocket would go off. */
    private boolean clearOfPeople(ServerLevel sl) {
        Vec3 from = muzzleBase(), to = center(target);
        double near = gun().mg() ? 0.9 : 1.5, blast = gun().mg() ? 0 : 6;
        for (Entity e : sl.getEntities(this, new AABB(from, to).inflate(Math.max(near, blast) + 1), x -> x != crew && x != target && x.isAlive() && !x.isSpectator() && !raider(x) && net.indcomplex.garrison.HiredGuard.bystander(x)))
            if (net.indcomplex.garrison.HiredGuard.inLine(e, from, to, near) || blast > 0 && e.distanceToSqr(to) < blast * blast) return false;
        return true;
    }

    private Vec3 muzzleBase() { return new Vec3(getX(), getY() + 0.95, getZ()); }
    static Vec3 center(Entity e) { AABB b = e.getBoundingBox(); return new Vec3((b.minX + b.maxX) / 2, b.minY + (b.maxY - b.minY) * 0.55, (b.minZ + b.maxZ) / 2); }

    private boolean inArc(Entity e) {
        Vec3 d = center(e).subtract(muzzleBase());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        return Math.abs(Mth.wrapDegrees(yaw - getYRot())) <= gun().arc && pitch >= UP - 10 && pitch <= DOWN + 5;
    }
    private boolean los(ServerLevel sl, Entity e) {
        return sl.clip(new ClipContext(muzzleBase(), center(e), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }
    private boolean valid(ServerLevel sl, Entity e) {
        if (!e.isAlive() || e.isRemoved() || e.distanceToSqr(this) > (double) gun().range * gun().range) return false;
        if (gun().vehiclesOnly() && !(e instanceof VehicleBase)) return false;
        if (e instanceof VehicleBase v) {
            if (gun().mg() && v instanceof TankEntity) return false;                    // bullets bounce off a tank
            if (gun() == Gun.SPIKE && crew == null && net.indcomplex.military.Gear.isAircraft(v) && !v.onGround()) return false;
        }
        return hostile(sl, e) && inArc(e) && los(sl, e);
    }

    /** Never shot at, never splashed: owner, crew, the owner's guards and vehicles they ride. */
    boolean friendly(Entity e) {
        e = net.indcomplex.core.Dmg.root(e);
        if (e == this || e == crew || e instanceof Emplaced || e == getFirstPassenger()) return true;
        if (owner != null && owner.equals(e.getUUID())) return true;
        if (e instanceof Player p && net.indcomplex.property.CompanyLand.member(level(), blockPosition(), p.getUUID())) return true;
        if (e instanceof SecurityGuard g && g.getOwnerId() != null && net.indcomplex.property.CompanyLand.member(level(), blockPosition(), g.getOwnerId())) return true;
        if (e instanceof Player p) return owner != null && level() instanceof ServerLevel sl && Compounds.ownTerritory(sl, blockPosition(), p.getUUID());
        if (e instanceof SecurityGuard g) return owner != null && owner.equals(g.getOwnerId());
        if (e instanceof OwnableEntity o && o.getOwnerUUID() != null) return true;
        for (Entity r : e.getPassengers()) if (r != this && friendly(r)) return true;
        return false;
    }

    private boolean raider(Entity e) {
        for (String t : e.getTags()) if (t.startsWith("indc_raid")) return true;
        return false;
    }

    private boolean hostile(ServerLevel sl, Entity e) {
        if (e.isSpectator() || e instanceof Player || friendly(e)) return false;
        if (raider(e)) return !(e instanceof VehicleBase v0 && v0.health() <= 0);
        ServerPlayer op = owner == null ? null : sl.getServer().getPlayerList().getPlayer(owner);
        if (e instanceof VehicleBase v) {
            if (v.health() <= 0) return false;
            for (Entity r : v.getPassengers()) if (!(r instanceof Player) && hostile(sl, r)) return true;
            if (op == null) return false;
            if (v instanceof TankEntity t && !t.getPassengers().isEmpty() && TankEntity.hostileTo(op, t.faction(), t)) return true;
            return v.npcPatrol && Hooks.standing.get(op, v.faction()) <= -40;
        }
        if (e instanceof Enemy && e instanceof LivingEntity) return true;
        if (e instanceof Mob m && m.getTarget() != null) {
            LivingEntity t = m.getTarget();
            if (owner != null && owner.equals(t.getUUID())) return true;
            return t instanceof SecurityGuard g && owner != null && owner.equals(g.getOwnerId());
        }
        return e instanceof Soldier s && op != null && s.getTarget() == op;
    }

    @Nullable private Entity findTarget(ServerLevel sl) {
        int r = gun().range;
        AABB box = getBoundingBox().inflate(r, 48, r);
        Class<? extends Entity> cls = gun().vehiclesOnly() ? VehicleBase.class : Entity.class;
        Entity best = null; double bd = 1e18;
        for (Entity e : sl.getEntitiesOfClass(cls, box, x -> x instanceof LivingEntity || x instanceof VehicleBase)) {
            double score = e.distanceToSqr(this);
            if (!gun().mg() && e instanceof VehicleBase) score -= 1e9;                 // launchers take vehicles first
            if (score < bd && valid(sl, e)) { bd = score; best = e; }
        }
        return best;
    }

    // ------------------------------------------------------------------ firing
    /** Called by the arsenal Fire packet while a player rides this gun. */
    public boolean fire(ServerPlayer p) {
        ServerLevel sl = p.serverLevel();
        long now = sl.getGameTime();
        if (now < nextShot || getFirstPassenger() != p) return false;
        if (knockedOut()) { p.displayClientMessage(Component.literal("Knocked out until the raid is over."), true); nextShot = now + 10; return false; }
        if (jammed()) { if (now % 20 == 0) p.displayClientMessage(Component.literal("Barrel too hot, wait to cool."), true); return false; }
        if (reloading() > 0) return false;
        if (ammo() <= 0) {
            loadFrom(p);
            if (ammo() <= 0) {
                p.displayClientMessage(Component.literal("Out of ammo. Sneak + right-click the gun to load it."), true);
                nextShot = now + 10;
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6f, 1.6f);
                return false;
            }
        }
        shoot(sl, p, p.getLookAngle());
        return true;
    }

    /** One round. p = the player on the gun, null = NPC crew or auto. */
    private void shoot(ServerLevel sl, @Nullable ServerPlayer p, Vec3 look) {
        Gun g = gun();
        setAmmo(ammo() - 1);
        lastFired = sl.getGameTime();
        Vec3 from = muzzleBase().add(look.scale(1.5));
        if (g.mg()) {
            nextShot = lastFired + (p == null ? g.delay + 2 : g.delay);
            int h = heat() + (g == Gun.MG50 ? 4 : 2);
            entityData.set(HEAT, Math.min(120, h));
            if (h >= JAM_HEAT) {
                entityData.set(JAM, true);
                if (p != null) p.displayClientMessage(Component.literal("OVERHEAT"), true);
                sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.9, getZ(), 8, 0.2, 0.2, 0.2, 0.02);
            }
            ray(sl, p, from, look);
            if (g == Gun.MG50) sl.playSound(null, getX(), getY(), getZ(), GunType.AMR.sound(), SoundSource.PLAYERS, 1.4f, 0.55f + random.nextFloat() * 0.06f);
            else sl.playSound(null, getX(), getY(), getZ(), GunType.ASSAULT.sound(), SoundSource.PLAYERS, 1.2f, 0.8f + random.nextFloat() * 0.06f);
        } else {
            nextShot = lastFired + 10;
            entityData.set(RELOAD, g.reload);
            Vec3 dir = p != null ? look : look.add(random.nextGaussian() * 0.012, random.nextGaussian() * 0.012, random.nextGaussian() * 0.012).normalize();
            RocketEntity.launch(sl, this, p != null ? p : crew, p, p == null ? target : g == Gun.SPIKE ? lock(sl, p) : null, from, dir);
            Vec3 back = muzzleBase().subtract(look.scale(1.4));
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, back.x, back.y, back.z, 20, 0.4, 0.2, 0.4, 0.05);
            sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.PLAYERS, g == Gun.RECOILLESS ? 1.0f : 0.5f, 1.6f);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 2f, 0.6f);
            Fortify.log("fire {} at {} ammo={} by {}", g.kind, blockPosition().toShortString(), ammo(), p != null ? "player" : crew != null ? "crew" : "auto");
        }
        sl.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 2, 0.05, 0.05, 0.05, 0.01);
        sl.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 1, 0.03, 0.03, 0.03, 0.02);
    }

    /** Manual Spike shot: the vehicle nearest the crosshair (within 8 degrees) is locked. */
    @Nullable private Entity lock(ServerLevel sl, ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Entity best = null; double bc = Math.cos(Math.toRadians(8));
        for (VehicleBase v : sl.getEntitiesOfClass(VehicleBase.class, getBoundingBox().inflate(gun().range), x -> x.health() > 0 && !friendly(x))) {
            double c = center(v).subtract(eye).normalize().dot(look);
            if (c > bc && los(sl, v)) { bc = c; best = v; }
        }
        return best;
    }

    private void ray(ServerLevel level, @Nullable ServerPlayer p, Vec3 from, Vec3 look) {
        double spread = p != null ? 0.010 : 0.022;                                     // NPC gunners shoot worse than you
        Vec3 dir = look.add(random.nextGaussian() * spread, random.nextGaussian() * spread, random.nextGaussian() * spread).normalize();
        Entity shooter = p != null ? p : crew;
        Vec3 eye = p != null ? p.getEyePosition() : muzzleBase();
        Vec3 end = eye.add(dir.scale(RANGE));
        BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 stop = bh.getType() == HitResult.Type.MISS ? end : bh.getLocation();
        List<Entity> order = new ArrayList<>();
        Map<Entity, Vec3> pts = new HashMap<>();
        for (Entity e : level.getEntities(this, new AABB(eye, stop).inflate(1.0), x -> !x.isSpectator() && x.isPickable()
                && (p != null ? x != p && x != crew : !friendly(x) && !(x instanceof Player)))) {
            Optional<Vec3> c = e.getBoundingBox().inflate(Math.max(0.1, e.getPickRadius()) + 0.05).clip(eye, stop);
            if (c.isPresent()) { order.add(e); pts.put(e, c.get()); }
        }
        order.sort(Comparator.comparingDouble(e -> eye.distanceToSqr(pts.get(e))));
        int n = 0; Vec3 tracerEnd = stop;
        for (Entity e : order) {
            if (p == null && e != target && !raider(e) && net.indcomplex.garrison.HiredGuard.bystander(e)) { tracerEnd = pts.get(e); break; }   // 042 milbase: a stray round of a gunner never hurts a bystander
            double dist = eye.distanceTo(pts.get(e));
            float dmg = gun().damage * (float) (1 - 0.3 * Mth.clamp((dist - RANGE * 0.45) / (RANGE * 0.55), 0, 1))
                    * (net.indcomplex.core.Dmg.isVehicle(e) ? VEHICLE_MUL : 1f);
            e.invulnerableTime = 0;
            e.hurt(DamageTypes.bullet(level, shooter, shooter), dmg);
            Vec3 pt = pts.get(e);
            level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, pt.x, pt.y, pt.z, 2, 0.12, 0.12, 0.12, 0.15);
            if (level.getGameTime() - lastLog >= 20) { lastLog = level.getGameTime(); Fortify.log("hit {} -> {} dmg={}", gun().kind, EntityType.getKey(net.indcomplex.core.Dmg.root(e).getType()), dmg); }
            if (++n >= (gun() == Gun.MG50 ? 3 : 1)) { tracerEnd = pt; break; }
        }
        double len = from.distanceTo(tracerEnd);
        var dust = new net.minecraft.core.particles.DustParticleOptions(new Vector3f(1f, 0.8f, 0.4f), 0.7f);
        for (double d = 0; d < len; d += 1.6) { Vec3 q = from.add(dir.scale(d)); level.sendParticles(dust, q.x, q.y, q.z, 1, 0, 0, 0, 0); }
        if (bh.getType() == HitResult.Type.BLOCK && n == 0) {
            Vec3 l = bh.getLocation();
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(bh.getBlockPos())), l.x, l.y, l.z, 8, 0.1, 0.1, 0.1, 0.06);
        }
    }

    // ------------------------------------------------------------------ save
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        setAmmo(t.getInt("ammo")); entityData.set(HEAT, t.getInt("heat")); entityData.set(RELOAD, t.getInt("reload"));
        if (t.hasUUID("owner")) owner = t.getUUID("owner");
        link = t.getString("link"); entityData.set(RAISED, t.getBoolean("raised"));
        if (t.contains("auto")) entityData.set(AUTO, t.getBoolean("auto"));
        entityData.set(AIM_YAW, getYRot());
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        t.putInt("ammo", ammo()); t.putInt("heat", heat()); t.putInt("reload", reloading());
        if (owner != null) t.putUUID("owner", owner);
        t.putString("link", link); t.putBoolean("auto", auto()); if (raised()) t.putBoolean("raised", true);
    }
}
