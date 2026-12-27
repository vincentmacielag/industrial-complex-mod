/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.tank;

import net.indcomplex.core.DamageTypes;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.machine.Parts;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.indcomplex.vehicles.LandVehicle;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.VehicleHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class TankEntity extends LandVehicle {
    public static final String STOLEN_TAG = "indcomplex_stolen";
    private static final EntityDataAccessor<Float> T_YAW = SynchedEntityData.defineId(TankEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> G_PITCH = SynchedEntityData.defineId(TankEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<String> FACTION = SynchedEntityData.defineId(TankEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> NUMBER = SynchedEntityData.defineId(TankEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> WRECKED = SynchedEntityData.defineId(TankEntity.class, EntityDataSerializers.BOOLEAN);

    public static final int MAIN_RELOAD = 80, NPC_RELOAD = 110;
    public static final float MAX_SLEW = 3.2f, MAX_PITCH_RATE = 1.6f, GUN_MIN = -8f, GUN_MAX = 20f;

    // server state
    private float tyaw, gpitch;
    private boolean turretInit;
    private int bitsSeat0, bitsSeat1, mainCd, mgCd, shotsSinceAmmo, wreckTimer, npcTargetTimer, stuck, wp;
    private boolean npc, patrol;
    private BlockPos center = BlockPos.ZERO;
    private final List<Vec3> route = new ArrayList<>();
    private final Set<UUID> attackers = new HashSet<>();
    private Entity target;
    private Vec3 lastPos = Vec3.ZERO;
    private double speedCap = 1;
    private float curMult = 1f;

    // client visuals
    public float trackL, trackR, prevTrackL, prevTrackR, ctYaw, prevCtYaw, gunRec, prevGunRec;
    public int flash;
    private boolean visInit;

    private final TankPart[] parts = new TankPart[2];
    private DamageSource lastSrc; private int lastSrcTick = -1;

    public TankEntity(EntityType<?> type, Level level) {
        super(type, level);
        parts[0] = new TankPart(this); parts[1] = new TankPart(this);
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    }
    @Override public void setId(int id) {
        super.setId(id);
        if (parts != null) for (int i = 0; i < parts.length; i++) if (parts[i] != null) parts[i].setId(id + i + 1);
    }
    @Override public boolean isMultipartEntity() { return true; }
    @Override public net.neoforged.neoforge.entity.PartEntity<?>[] getParts() { return parts; }
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(6.0, 1.5, 6.0); }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 220.0 * 220.0; }
    @Override public void tick() {
        super.tick();
        double yaw = Math.toRadians(getYRot());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        for (int i = 0; i < 2; i++) {
            double o = i == 0 ? 2.5 : -2.5;
            TankPart p = parts[i];
            p.xo = p.xOld = p.getX(); p.yo = p.yOld = p.getY(); p.zo = p.zOld = p.getZ();
            p.setPos(getX() + fx * o, getY(), getZ() + fz * o);
        }
    }
    /** resolves hull segments to the owning tank (for shot filters) */
    public static Entity owner(Entity e) { return e instanceof net.neoforged.neoforge.entity.PartEntity<?> pe ? pe.getParent() : e; }

    // ------------------------------------------------------------ tuning
    @Override public float maxHealth() { return 600; }
    @Override public float armor() { return curMult; }
    @Override public double maxSpeed() { return 0.5 * speedCap; }
    @Override public double accel() { return 0.011; }
    @Override public double turnRate() { return 2.4; }
    @Override public float wheelRadiusPx() { return 6.5f; }
    @Override public float stepHeight() { return 1.15f; }
    @Override public int maxSeats() { return 2; }
    @Override public Item vehicleItem() {
        String m = modelId();
        if (!m.isEmpty()) {
            var it = net.indcomplex.defense.industry.DefenseItems.UNITS.get(m);
            if (it != null) return it.get();
        }
        return Tank.TANK_ITEM.get();
    }
    @Override public float engineSoundPitch() { return 0.4f; }
    @Override public float hornPitch() { return 0.8f; }
    @Override public double cullRadius() { return 6.0; }
    @Override public boolean boardable() { return !isWrecked(); }
    @Override protected boolean keepPassengerFree(Entity e) { return true; }
    @Override protected Component getTypeName() { return Component.translatableWithFallback("entity.indcomplex.tank", "Battle Tank"); }

    /** driver in the hull front hatch, gunner in the turret ring */
    @Override protected Vec3 seatOffset(int i) { return i == 0 ? new Vec3(0, 1.1, 2.3) : new Vec3(-0.45, 1.85, -0.3); }
    @Override public boolean shouldRiderSit() { return false; }
    @Override public boolean seatIsCushion() { return false; }   // hatch seats were placed by eye

    // ------------------------------------------------------------ data
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(T_YAW, 0f); b.define(G_PITCH, 0f); b.define(FACTION, ""); b.define(NUMBER, 0); b.define(WRECKED, false);
    }
    public String faction() { return entityData.get(FACTION); }
    public int number() { return entityData.get(NUMBER); }
    public boolean isWrecked() { return entityData.get(WRECKED); }
    public float syncedTurretYaw() { return entityData.get(T_YAW); }
    public float syncedGunPitch() { return entityData.get(G_PITCH); }
    public boolean isNpcDriven() { return npc && getPassengers().isEmpty() && !isWrecked(); }

    @Override public void warOrders(Vec3 goal, java.util.function.Predicate<LivingEntity> hostile) {
        warGoal = goal; warHostile = hostile; npc = true; patrol = true; route.clear(); route.add(goal); wp = 0;
    }
    public void makeNpc(String faction, boolean patrol, BlockPos at) {
        npc = true; this.patrol = patrol; center = at;
        entityData.set(FACTION, faction == null ? "" : faction);
        entityData.set(NUMBER, 100 + random.nextInt(900));
        tyaw = getYRot(); turretInit = true; entityData.set(T_YAW, tyaw);
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        npc = t.getBoolean("Npc"); patrol = t.getBoolean("Patrol");
        entityData.set(FACTION, t.getString("Faction")); entityData.set(NUMBER, t.getInt("Number"));
        entityData.set(WRECKED, t.getBoolean("Wrecked")); wreckTimer = t.getInt("WreckTimer");
        center = new BlockPos(t.getInt("Cx"), t.getInt("Cy"), t.getInt("Cz"));
        if (t.contains("TYaw")) { tyaw = t.getFloat("TYaw"); turretInit = true; entityData.set(T_YAW, tyaw); }
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putBoolean("Npc", npc); t.putBoolean("Patrol", patrol); t.putString("Faction", faction()); t.putInt("Number", number());
        t.putBoolean("Wrecked", isWrecked()); t.putInt("WreckTimer", wreckTimer);
        t.putInt("Cx", center.getX()); t.putInt("Cy", center.getY()); t.putInt("Cz", center.getZ());
        t.putFloat("TYaw", tyaw);
    }

    // ------------------------------------------------------------ input
    public void setGunBits(ServerPlayer p, int bits) {
        int i = getPassengers().indexOf(p);
        if (i == 0) bitsSeat0 = bits; else if (i == 1) bitsSeat1 = bits;
    }
    /** the rider who aims and fires: the second seat if occupied, else the driver */
    public Player gunnerPlayer() {
        var ps = getPassengers();
        if (ps.size() >= 2 && ps.get(1) instanceof Player p) return p;
        if (ps.size() == 1 && ps.get(0) instanceof Player p) return p;
        return null;
    }
    public boolean isGunnerSeat(Entity e) {
        var ps = getPassengers();
        return ps.size() >= 2 ? ps.get(1) == e : ps.size() == 1 && ps.get(0) == e;
    }
    private int gunBits() { return getPassengers().size() >= 2 ? bitsSeat1 : bitsSeat0; }

    // ------------------------------------------------------------ damage
    private static float multFor(DamageSource s) {
        if (DamageTypes.isBullet(s)) return 0.1f;
        if (s.getDirectEntity() instanceof AbstractArrow) return 0.1f;
        return 1f;
    }
    @Override public boolean hurt(DamageSource s, float amount) {
        if (isWrecked()) {
            if (!level().isClientSide && s.getEntity() instanceof Player p && p.getAbilities().instabuild) discard();
            return false;
        }
        if (s == lastSrc && tickCount == lastSrcTick) return false;   // an explosion also hits the hull segments: count it once
        lastSrc = s; lastSrcTick = tickCount;
        curMult = multFor(s);
        try { return super.hurt(s, amount); } finally { curMult = 1f; }
    }
    @Override protected void onAttackedBy(Player p) {
        if (npc && getPassengers().isEmpty() && p instanceof ServerPlayer sp) {
            if (attackers.add(p.getUUID())) Hooks.standing.add(sp, faction(), -8, "attacked a tank");
        }
    }

    @Override public InteractionResult interactAt(Player player, Vec3 vec, InteractionHand hand) {
        if (isWrecked()) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        var ti = Materials.PLATE.get(Metal.TITANIUM);
        if (ti != null && held.is(ti.get())) {
            if (health() >= maxHealth()) return InteractionResult.PASS;
            if (!level().isClientSide) {
                setHealth(health() + maxHealth() * 0.4f);
                if (!player.getAbilities().instabuild) held.shrink(1);
                playSound(SoundEvents.ANVIL_USE, 0.6f, 1.0f);
                player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.vehicle_repaired", "Repaired: %s/%s", (int) health(), (int) maxHealth()), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.interactAt(player, vec, hand);
    }

    @Override protected void wreck() {
        if (isWrecked() || !(level() instanceof ServerLevel sl)) return;
        entityData.set(WRECKED, true);
        setHealth(0);
        ejectPassengers();
        aiFwd = 0; aiSteer = 0; inFlags = 0; bitsSeat0 = bitsSeat1 = 0;
        wreckTimer = 6000;
        setFlag(F_ENGINE, false); setFlag(F_FIRE, false);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1.5, getZ(), 2, 0.8, 0.3, 0.8, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.5, getZ(), 60, 1.8, 1.0, 1.8, 0.06);
        sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 1.3, getZ(), 40, 1.6, 0.6, 1.6, 0.04);
        sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 2.0f, 0.8f);
        // scrap + sometimes parts
        var ingot = Materials.INGOT.get(Metal.STEEL);
        if (ingot != null) spawnAtLocation(new ItemStack(ingot.get(), 6 + random.nextInt(7)));
        var nug = Materials.NUGGET.get(Metal.STEEL);
        if (nug != null) spawnAtLocation(new ItemStack(nug.get(), 8 + random.nextInt(9)));
        var ti = Materials.PLATE.get(Metal.TITANIUM);
        if (ti != null && random.nextFloat() < 0.5f) spawnAtLocation(new ItemStack(ti.get(), 1 + random.nextInt(4)));
        String[] extra = {"gear", "hull_plate", "bushing", "shaft"};
        for (String id : extra) { var p = Parts.get(id); if (p != null && random.nextFloat() < 0.35f) spawnAtLocation(new ItemStack(p.get(), 1 + random.nextInt(2))); }
        if (random.nextFloat() < 0.4f) spawnAtLocation(new ItemStack(net.indcomplex.vehicles.Vehicles.VEHICLE_ENGINE.get(), 1));
        if (random.nextFloat() < 0.5f) spawnAtLocation(new ItemStack(Parts.CIRCUIT_BOARD.get(), 1 + random.nextInt(3)));
    }

    // ------------------------------------------------------------ movement
    @Override protected void drive(float fwd, float steer, boolean brake) {
        if (isWrecked()) { fwd = 0; steer = 0; brake = true; }
        Vec3 v = getDeltaMovement();
        float yaw = getYRot();
        double hx = -Math.sin(yaw * Mth.DEG_TO_RAD), hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        double s = v.x * hx + v.z * hz;
        double lx = v.x - hx * s, lz = v.z - hz * s;
        double max = maxSpeed();
        boolean grounded = onGround();
        double g = grounded ? 1 : 0.1;
        if (brake) s *= grounded ? 0.75 : 0.99;
        else if (fwd > 0) s += accel() * g * (s < 0 ? 2.5 : 1.0 - Math.max(0, s / max) * 0.5);
        else if (fwd < 0) s -= accel() * g * (s > 0 ? 2.5 : 0.8);
        else s *= grounded ? 0.93 : 0.995;
        if (Math.abs(s) < 0.004 && fwd == 0) s = 0;
        s = Mth.clamp(s, -max * 0.45, max);
        double grip = grounded ? 0.2 : 0.97;
        lx *= grip; lz *= grip;
        double spd = Math.abs(s) / 0.5;
        float turn = (float) (-steer * turnRate() * (1.0 - 0.4 * Math.min(1.0, spd)));
        if (grounded) { yaw += turn; setYRot(yaw); }
        steerTarget = Mth.clamp(-steer, -1, 1);
        hx = -Math.sin(yaw * Mth.DEG_TO_RAD); hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        double vy = grounded ? Math.min(v.y, 0) - 0.04 : (v.y - 0.06) * 0.98;
        if (isInWater()) vy = Math.max(v.y, -0.05) * 0.8 + 0.02;
        setDeltaMovement(hx * s + lx, vy, hz * s + lz);
    }

    /** push through leaves and plants only: breaks them just ahead of the hull, nothing else */
    private void crushFoliage(ServerLevel sl) {
        Vec3 d = getDeltaMovement();
        if (d.horizontalDistanceSqr() < 0.0004) return;
        Vec3 f = new Vec3(d.x, 0, d.z).normalize();
        AABB box = getBoundingBox().move(f.scale(1.5)).inflate(0.1, 0, 0.1);
        BlockPos.betweenClosedStream(BlockPos.containing(box.minX, box.minY + 0.15, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ)).forEach(pos -> {
            BlockState st = sl.getBlockState(pos);
            if (st.isAir()) return;
            if (!(st.is(BlockTags.LEAVES) || st.is(BlockTags.FLOWERS) || st.is(BlockTags.SAPLINGS) || st.is(BlockTags.REPLACEABLE_BY_TREES)
                    || st.is(Blocks.SHORT_GRASS) || st.is(Blocks.TALL_GRASS) || st.is(Blocks.FERN) || st.is(Blocks.LARGE_FERN) || st.is(Blocks.SWEET_BERRY_BUSH))) return;
            if (Hooks.protectedArea.is(sl, pos)) return;
            sl.destroyBlock(pos, false);
        });
    }

    // ------------------------------------------------------------ server tick
    @Override protected boolean aiDriven() { return isNpcDriven() && (patrol || target != null); }

    @Override protected void serverTick() {
        super.serverTick();
        if (!(level() instanceof ServerLevel sl)) return;
        if (!turretInit) { tyaw = getYRot(); turretInit = true; entityData.set(T_YAW, tyaw); }
        if (mainCd > 0) mainCd--;
        if (mgCd > 0) mgCd--;
        if (isWrecked()) {
            setFlag(F_ENGINE, false); setFlag(F_FIRE, false);
            if (--wreckTimer <= 0) discard();
            return;
        }
        if (!getTags().contains("indc_raider")) crushFoliage(sl);
        Player gp = gunnerPlayer();
        float wantYaw = tyaw, wantPitch = gpitch;
        if (gp != null) {
            wantYaw = gp.getYRot(); wantPitch = Mth.clamp(-gp.getXRot(), GUN_MIN, GUN_MAX);
            target = null;
        } else if (isNpcDriven()) {
            if (--npcTargetTimer <= 0) { npcTargetTimer = 10; target = pickTarget(sl); }
            else if (target != null && target.isRemoved()) target = null;
            if (target != null) {
                Vec3 muzzle = muzzlePos(tyaw, gpitch), tc = targetCenter(target);
                double dx = tc.x - muzzle.x, dz = tc.z - muzzle.z, hd = Math.sqrt(dx * dx + dz * dz);
                wantYaw = (float) (Math.atan2(-dx, dz) * Mth.RAD_TO_DEG);
                double t = hd / 2.6;
                wantPitch = Mth.clamp((float) Math.toDegrees(Math.atan2(tc.y - muzzle.y + 0.5 * TankShell.GRAVITY * t * t, Math.max(1, hd))), GUN_MIN, GUN_MAX);
            }
        }
        float dyaw = Mth.wrapDegrees(wantYaw - tyaw);
        tyaw = Mth.wrapDegrees(tyaw + Mth.clamp(dyaw, -MAX_SLEW, MAX_SLEW));
        gpitch += Mth.clamp(wantPitch - gpitch, -MAX_PITCH_RATE, MAX_PITCH_RATE);
        if (Math.abs(Mth.wrapDegrees(entityData.get(T_YAW) - tyaw)) > 0.01f) entityData.set(T_YAW, tyaw);
        if (Math.abs(entityData.get(G_PITCH) - gpitch) > 0.01f) entityData.set(G_PITCH, gpitch);
        boolean aimed = Math.abs(Mth.wrapDegrees(wantYaw - tyaw)) < 2.5f && Math.abs(wantPitch - gpitch) < 2.5f;

        boolean mg = false;
        if (gp instanceof ServerPlayer sp) {
            int b = gunBits();
            if ((b & 1) != 0) fireMain(sp);
            if ((b & 2) != 0 && mgCd <= 0) { fireMg(sp); mg = true; }
        } else if (isNpcDriven() && target != null && aimed) {
            double dist = targetCenter(target).distanceTo(position());
            if (clearShot(sl, target)) {
                if (dist > 10 && dist < 75 && mainCd <= 0) fireMain(null);
                if (dist < 48 && mgCd <= 0) { fireMg(null); mg = true; }
            }
        }
        setFlag(F_FIRE, mg);
        speedCap = isNpcDriven() ? (target != null ? 0.75 : 0.5) : 1;
    }

    public Vec3 turretPivot() { return position().add(new Vec3(0, 1.625, -0.25).yRot(-getYRot() * Mth.DEG_TO_RAD)); }
    /** barrel tip for a turret yaw (world) and elevation */
    public Vec3 muzzlePos(float turretYawWorld, float pitchUp) {
        Vec3 trunnion = turretPivot().add(new Vec3(0, 0.5, 1.25).yRot(-turretYawWorld * Mth.DEG_TO_RAD));
        return trunnion.add(Vec3.directionFromRotation(-pitchUp, turretYawWorld).scale(5.0));
    }
    private Vec3 targetCenter(Entity e) { Entity r = e.getRootVehicle(); return r.getBoundingBox().getCenter(); }

    // ------------------------------------------------------------ NPC brain
    public static boolean hostileTo(ServerPlayer p, String faction, Entity tank) {
        if (p.isSpectator() || p.getAbilities().instabuild || net.indcomplex.rules.Rules.isSpared(p)) return false;
        if (tank instanceof TankEntity t && t.attackers.contains(p.getUUID())) return true;
        return !faction.isEmpty() && Hooks.standing.get(p, faction) <= -40;
    }
    private Entity pickTarget(ServerLevel sl) {
        Entity best = null; double bd = Double.MAX_VALUE;
        if (warHostile != null) {
            for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(70), x -> (Entity) x != this && x.isAlive() && warHostile.test(x))) {
                double d = le.distanceToSqr(this); if (d < bd && sightTo(sl, le)) { bd = d; best = le; }
            }
            return best;
        }
        String fac = faction();
        for (ServerPlayer p : sl.players()) {
            double d = p.distanceToSqr(this);
            if (d > 70 * 70 || d >= bd || !hostileTo(p, fac, this)) continue;
            if (!sightTo(sl, p)) continue;
            best = p; bd = d;
        }
        // chase a stolen vehicle of our faction within ~128 blocks
        if (best == null) {
            for (VehicleBase v : sl.getEntitiesOfClass(VehicleBase.class, getBoundingBox().inflate(128))) {
                if (v == this || v.isRemoved() || !v.getTags().contains(STOLEN_TAG)) continue;
                boolean ours = v instanceof TankEntity t ? t.faction().equals(fac) : v.getTags().contains("indcomplex_faction_" + fac);
                if (!ours) continue;
                double d = v.distanceToSqr(this);
                if (d < bd) { best = v; bd = d; }
            }
        }
        return best;
    }
    private boolean sightTo(ServerLevel sl, Entity e) {
        Vec3 from = position().add(0, 2.4, 0), to = targetCenter(e);
        BlockHitResult h = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return h.getType() == HitResult.Type.MISS || h.getLocation().distanceToSqr(to) < 4;
    }
    private boolean clearShot(ServerLevel sl, Entity e) {
        Vec3 from = muzzlePos(tyaw, gpitch), to = targetCenter(e);
        BlockHitResult h = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return h.getType() == HitResult.Type.MISS || h.getLocation().distanceToSqr(to) < 9;
    }

    @Override protected void aiUpdate() {
        aiFwd = 0; aiSteer = 0;
        if (!isNpcDriven()) return;
        Vec3 goal = null; boolean chase = false;
        if (target != null) {
            Vec3 tc = targetCenter(target);
            double d = tc.distanceTo(position());
            if (d > 38) { goal = tc; chase = true; }
            else if (d < 14) { aiFwd = -1; return; }
            else return; // hold and shoot
        } else if (patrol) {
            if (route.isEmpty()) {
                int n = 5; double r = 18 + random.nextInt(10), a0 = random.nextDouble() * 6.28;
                for (int i = 0; i < n; i++) route.add(new Vec3(center.getX() + Math.cos(a0 + i * 6.28 / n) * r, center.getY(), center.getZ() + Math.sin(a0 + i * 6.28 / n) * r));
            }
            goal = route.get(wp % route.size());
            if (goal.subtract(position()).multiply(1, 0, 1).length() < 4) { wp++; goal = route.get(wp % route.size()); }
        }
        if (goal == null) return;
        Vec3 d = goal.subtract(position());
        float want = (float) (Math.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        float diff = Mth.wrapDegrees(want - getYRot());
        aiSteer = -Mth.clamp(diff / 18f, -1f, 1f);
        aiFwd = Math.abs(diff) < 40 ? 1 : 0;
        if (tickCount % 40 == 0) {
            if (position().distanceToSqr(lastPos) < 1.0 && aiFwd > 0) { stuck++; if (stuck > 2) { wp++; stuck = 0; if (chase) aiSteer = 1; } } else stuck = 0;
            lastPos = position();
        }
    }

    // ------------------------------------------------------------ guns
    private void say(Player p, String key, String fallback) { if (p != null) p.displayClientMessage(Component.translatableWithFallback(key, fallback), true); }

    public void fireMain(ServerPlayer gunner) {
        if (mainCd > 0 || isWrecked() || !(level() instanceof ServerLevel sl)) return;
        if (gunner != null && !gunner.getAbilities().instabuild && !isLocked()) {
            if (ammo2() > 0) setAmmo2(ammo2() - 1);
            else {
                int slot = -1;
                for (int i = 0; i < gunner.getInventory().getContainerSize(); i++) if (gunner.getInventory().getItem(i).is(Tank.TANK_SHELL.get())) { slot = i; break; }
                if (slot < 0) { say(gunner, "msg.indcomplex.tank_no_shells", "Out of tank shells"); mainCd = 10; return; }
                gunner.getInventory().getItem(slot).shrink(1);
            }
        }
        mainCd = gunner != null ? MAIN_RELOAD : NPC_RELOAD;
        Vec3 dir = Vec3.directionFromRotation(-gpitch, tyaw);
        Vec3 muzzle = muzzlePos(tyaw, gpitch);
        TankShell shell = Tank.SHELL.get().create(sl);
        if (shell != null) {
            shell.moveTo(muzzle.x, muzzle.y, muzzle.z, 0, 0);
            shell.setup(this, gunner, dir, 2.6);
            sl.addFreshEntity(shell);
        }
        // blast: flash, fireball, smoke ring, dust kicked up round the hull
        sl.sendParticles(ParticleTypes.FLASH, muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.EXPLOSION, muzzle.x + dir.x, muzzle.y + dir.y, muzzle.z + dir.z, 2, 0.3, 0.3, 0.3, 0);
        sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 24, 0.15, 0.15, 0.15, 0.25);
        Vec3 right = dir.cross(new Vec3(0, 1, 0)).normalize(), up = right.cross(dir).normalize();
        for (int i = 0; i < 20; i++) {
            double a = i * Math.PI * 2 / 20;
            Vec3 out = right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 vel = out.scale(0.22).add(dir.scale(0.25));
            sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, muzzle.x + dir.x * 0.6, muzzle.y + dir.y * 0.6, muzzle.z + dir.z * 0.6, 0, vel.x, vel.y + 0.01, vel.z, 1.0);
        }
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 14, 0.25, 0.25, 0.25, 0.08);
        BlockState below = sl.getBlockState(blockPosition().below());
        if (below.isAir()) below = sl.getBlockState(blockPosition().below(2));
        if (!below.isAir()) sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), getX(), getY() + 0.2, getZ(), 70, 2.6, 0.15, 2.6, 0.35);
        sl.sendParticles(ParticleTypes.CLOUD, getX() - dir.x * 1.5, getY() + 0.4, getZ() - dir.z * 1.5, 24, 2.2, 0.1, 2.2, 0.05);
        sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 2.2f, 1.35f);
        sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, ModSounds.GUN_RAIL.get(), SoundSource.NEUTRAL, 2.0f, 0.55f);
        // the hull rocks back
        setDeltaMovement(getDeltaMovement().add(dir.x * -0.02, 0, dir.z * -0.02));
        level().broadcastEntityEvent(this, (byte) 10);
    }

    /** coax MG: hitscan tracer, bullet damage type */
    public void fireMg(ServerPlayer gunner) {
        if (mgCd > 0 || !(level() instanceof ServerLevel sl)) return;
        if (gunner != null && !consumeAmmo(gunner, 10)) { mgCd = 10; return; }
        mgCd = 2;
        Vec3 dir = Vec3.directionFromRotation(-gpitch, tyaw);
        Vec3 side = dir.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 from = muzzlePos(tyaw, gpitch).subtract(dir.scale(2.4)).add(side.scale(0.45)).add(0, -0.05, 0);
        if (gunner == null) dir = dir.add((random.nextDouble() - 0.5) * 0.03, (random.nextDouble() - 0.5) * 0.03, (random.nextDouble() - 0.5) * 0.03).normalize();
        Vec3 to = from.add(dir.scale(80));
        BlockHitResult bh = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        final boolean isNpc = gunner == null; final String fac = faction();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(this, from, end, new AABB(from, end).inflate(1.0),
                e -> e.isPickable() && !e.isSpectator() && owner(e) != this && e.getRootVehicle() != this
                        && !(isNpc && e instanceof ServerPlayer p && !hostileTo(p, fac, this))
                        && !(isNpc && owner(e) instanceof TankEntity o && o.faction().equals(fac)), 6400.0);
        Entity shooter = gunner != null ? gunner : this;
        if (eh != null) {
            end = eh.getLocation();
            Entity t = eh.getEntity();
            t.hurt(DamageTypes.bullet(sl, shooter, this), net.indcomplex.core.Dmg.gun(5.0f, gunner instanceof net.minecraft.world.entity.player.Player));
            if (t instanceof LivingEntity le) le.invulnerableTime = 0;
            sl.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 4, 0.1, 0.1, 0.1, 0.1);
        } else if (bh.getType() != HitResult.Type.MISS) {
            BlockState st = sl.getBlockState(bh.getBlockPos());
            if (!st.isAir()) sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), end.x, end.y, end.z, 4, 0.08, 0.08, 0.08, 0.05);
        }
        double len = end.subtract(from).length();
        Vec3 step = end.subtract(from).normalize();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(1f, 0.85f, 0.3f), 0.7f);
        for (double d = 1; d < len; d += 2.2) { Vec3 p = from.add(step.scale(d)); sl.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0); }
        sl.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 1, 0.03, 0.03, 0.03, 0.01);
        if (tickCount % 2 == 0) sl.playSound(null, from.x, from.y, from.z, ModSounds.GUN_RIFLE.get(), SoundSource.NEUTRAL, 1.3f, 0.6f + random.nextFloat() * 0.1f);
    }

    // ------------------------------------------------------------ client visuals
    @Override public void handleEntityEvent(byte id) {
        if (id == 10) { gunRec = 1f; flash = 3; recoil = 1f; pitchVel -= 1.5f; bobVel -= 0.03f; rollVel += (random.nextFloat() - 0.5f) * 0.8f; }
        else super.handleEntityEvent(id);
    }

    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        super.visualTick(signed, accel, yawRate, mv);
        prevTrackL = trackL; prevTrackR = trackR; prevCtYaw = ctYaw; prevGunRec = gunRec;
        float half = 1.55f * yawRate * Mth.DEG_TO_RAD;
        trackL += (float) signed + half;
        trackR += (float) signed - half;
        float target = syncedTurretYaw();
        if (!visInit) { ctYaw = prevCtYaw = target; gunPitch = prevGunPitch = syncedGunPitch(); visInit = true; }
        float d = Mth.wrapDegrees(target - ctYaw);
        ctYaw += Math.abs(d) < 0.05f ? d : d * 0.55f;
        gunPitch += (syncedGunPitch() - gunPitch) * 0.55f;
        gunRec = Math.max(0, gunRec - 0.055f);
        if (flash > 0) flash--;
        clientParticles(signed, yawRate);
    }

    private void clientParticles(double signed, float yawRate) {
        Level lv = level();
        if (!lv.isClientSide || !VehicleHooks.nearCamera(this)) return;
        double yr = -getYRot() * Mth.DEG_TO_RAD;
        boolean wrecked = isWrecked();
        float hp = health() / maxHealth();
        if (flag(F_ENGINE) && !wrecked) {
            // exhaust: two stacks at the rear, thicker when accelerating
            for (int s = -1; s <= 1; s += 2) {
                Vec3 p = position().add(new Vec3(s * 0.95, 1.75, -3.65).yRot((float) yr));
                if (tickCount % 2 == 0) lv.addParticle(ParticleTypes.SMOKE, p.x, p.y, p.z, 0, 0.03 + Math.abs(signed) * 0.2, 0);
                if (Math.abs(signed) > 0.15 && tickCount % 3 == 0) lv.addParticle(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 0, 0.04, 0);
            }
        }
        // track dust
        double mvSpeed = Math.abs(signed) + Math.abs(yawRate) * 0.02;
        if (onGround() && mvSpeed > 0.06 && !wrecked) {
            BlockState below = lv.getBlockState(blockPosition().below());
            if (!below.isAir()) {
                int n = mvSpeed > 0.3 ? 3 : mvSpeed > 0.15 ? 2 : 1;
                for (int i = 0; i < n; i++) for (int s = -1; s <= 1; s += 2) {
                    double z = -3.4 + random.nextDouble() * 1.2;
                    Vec3 p = position().add(new Vec3(s * 1.6, 0.1, z).yRot((float) yr));
                    Vec3 back = new Vec3(0, 0, signed >= 0 ? -1 : 1).yRot((float) yr).scale(0.06);
                    lv.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, below), p.x, p.y, p.z, back.x + (random.nextDouble() - 0.5) * 0.1, 0.12 + random.nextDouble() * 0.1, back.z + (random.nextDouble() - 0.5) * 0.1);
                    if (mvSpeed > 0.2 && tickCount % 2 == 0) lv.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.x, p.y + 0.2, p.z, back.x, 0.02, back.z);
                }
            }
        }
        // damage states: smoke at 50%, fire at 25%, burnt wreck at 0
        Vec3 deck = position().add(new Vec3(0, 1.9, -2.2).yRot((float) yr));
        if (wrecked) {
            if (tickCount % 2 == 0) lv.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, deck.x, deck.y + 0.5, deck.z, 0, 0.05, 0);
            if (tickCount % 3 == 0) lv.addParticle(ParticleTypes.FLAME, deck.x + (random.nextDouble() - 0.5), deck.y, deck.z + (random.nextDouble() - 0.5), 0, 0.03, 0);
            if (tickCount % 5 == 0) lv.addParticle(ParticleTypes.LARGE_SMOKE, getX() + (random.nextDouble() - 0.5) * 2, getY() + 2.2, getZ() + (random.nextDouble() - 0.5) * 2, 0, 0.05, 0);
        } else if (hp <= 0.25f) {
            lv.addParticle(ParticleTypes.FLAME, deck.x + (random.nextDouble() - 0.5) * 0.8, deck.y, deck.z + (random.nextDouble() - 0.5) * 0.8, 0, 0.03, 0);
            if (tickCount % 2 == 0) lv.addParticle(ParticleTypes.LARGE_SMOKE, deck.x, deck.y + 0.2, deck.z, 0, 0.06, 0);
            if (tickCount % 4 == 0) lv.addParticle(ParticleTypes.LAVA, deck.x, deck.y, deck.z, 0, 0, 0);
        } else if (hp <= 0.5f) {
            if (tickCount % 2 == 0) lv.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, deck.x, deck.y, deck.z, 0, 0.05, 0);
        }
    }
}
