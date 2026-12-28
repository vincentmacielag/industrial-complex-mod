/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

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
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class FleetShip extends WarShip {
    private static final EntityDataAccessor<Integer> DOORS = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.INT);     // 4 bits per door (0..7): steps that are open
    private static final EntityDataAccessor<Integer> DOORS_HI = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.INT);  // 4 bits per door (8..15)
    private static final EntityDataAccessor<Long> LIDS = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.LONG);        // bit per cell
    private static final EntityDataAccessor<Integer> AIR = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.INT);        // what the launcher and deck guns point at, -1 = as the front gun
    private static final EntityDataAccessor<Integer> FIRES = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> IN_DOORS = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.LONG);     // the doors inside, see naval/inside
    private static final EntityDataAccessor<Integer> CREW_VIS = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.INT);     // bitmask of visible uniformed crew roles (bits 0..6)
    private static final EntityDataAccessor<CompoundTag> IN_SEATS = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> HANGAR_VIS = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Float> DC_DRAFT = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DC_LIST = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SUB_DEPTH = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> TARGET_DEPTH = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> ACTIVE_SONAR = SynchedEntityData.defineId(FleetShip.class, EntityDataSerializers.BOOLEAN);
    private static final double REACH = 6;
    public static final int SEATS = 8;
    /** Set by the client while its player looks through the gun sight. */
    public static boolean sight;
    public final ShipOps ops = new ShipOps(this);
    public final net.indcomplex.naval.inside.Inside inside = new net.indcomplex.naval.inside.Inside(this);
    @Override public net.indcomplex.naval.inside.Inside inside() { return inside; }
    @Override public float insideLength() { return fleet().length; }
    @Override public float insideHeight() { return fleet().height; }
    @Override public long inDoors() { return entityData.get(IN_DOORS); }
    @Override public void inDoors(long bits) { entityData.set(IN_DOORS, bits); }
    @Override public int crewVis() { return entityData.get(CREW_VIS); }
    @Override public void crewVis(int bits) { entityData.set(CREW_VIS, bits); }
    @Override public CompoundTag inSeats() { return entityData.get(IN_SEATS); }
    @Override public void inSeats(CompoundTag t) { entityData.set(IN_SEATS, t); }
    /** Whoever has a station stands at it. */
    @Override public boolean shouldRiderSit() { return !inside.on(); }

    /** Client: position of every moving part now and one tick ago (angle, or 0..1 along its path). */
    public float[] part = {}, partO = {};
    private float rudder;
    private List<ShipBase> near = List.of();
    private int nearIn;
    private boolean emergencyBlow;
    private float seabedClearance = 40f;
    private float divePitch, divePitchO;

    public FleetShip(EntityType<? extends FleetShip> type, Level level) { super(type, level); }

    public FleetGeo fleet() { FleetGeo g = cls().fleet; return g == null ? WarClass.FFG_W.fleet : g; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(DOORS, 0).define(DOORS_HI, 0).define(LIDS, 0L).define(AIR, -1).define(FIRES, 0)
                .define(IN_DOORS, 0L).define(CREW_VIS, 0).define(IN_SEATS, new CompoundTag())
                .define(HANGAR_VIS, new CompoundTag()).define(DC_DRAFT, 0f).define(DC_LIST, 0f)
                .define(SUB_DEPTH, 0f).define(TARGET_DEPTH, 0f).define(ACTIVE_SONAR, false);
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Doors", entityData.get(DOORS));
        int hi = entityData.get(DOORS_HI);
        if (hi != 0) t.putInt("DoorsHi", hi);
        t.putLong("Lids", lids());
        if (cls().isSub()) {
            t.putFloat("SubDepth", subDepth());
            t.putFloat("TargetDepth", targetDepth());
        }
        if (activeSonar()) t.putBoolean("ActiveSonar", true);
        ops.save(t);
        inside.save(t);
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(DOORS, t.getInt("Doors"));
        entityData.set(DOORS_HI, t.getInt("DoorsHi"));
        entityData.set(LIDS, t.getLong("Lids"));
        int maxD = cls().maxDiveDepth();
        entityData.set(SUB_DEPTH, Mth.clamp(t.getFloat("SubDepth"), 0f, maxD));
        entityData.set(TARGET_DEPTH, Mth.clamp(t.getFloat("TargetDepth"), 0f, maxD));
        entityData.set(ACTIVE_SONAR, t.getBoolean("ActiveSonar"));
        ops.load(t);
        inside.load(t);
    }

    // ---------------------------------------------------------------- shape
    @Override public ShipGeo geo() {
        if (entityData == null || sinking()) return null;
        int open = 0;
        for (int i = 0; i < fleet().doors.size(); i++) if (door(i) > 0) open |= 1 << i;
        return fleet().geo(open);
    }
    @Override public int maxSeats() { return SEATS; }
    @Override protected Vec3 seatOffset(int i) {
        Vec3 in = i < getPassengers().size() ? inside.seat(getPassengers().get(i), i) : null;
        if (in != null) return in.add(0, getPassengers().get(i).getVehicleAttachmentPoint(this).y, 0);
        float[][] a = fleet().seats; float[] s = a[Math.min(i, a.length - 1)];
        return i < a.length ? new Vec3(s[0], s[1], s[2]) : new Vec3(i == 2 ? 1.6 : (i % 3 - 1) * 1.6, s[1], s[2] - (i == 2 ? 0 : 1.4 * (i / 3)));
    }
    @Override public LivingEntity getControllingPassenger() { return null; }
    @Override public boolean isGunner(net.minecraft.world.entity.Entity e) { return false; }
    @Override public boolean canBeRiddenUnderFluidType(net.neoforged.neoforge.fluids.FluidType type, net.minecraft.world.entity.Entity rider) {
        return cls().isSub() || super.canBeRiddenUnderFluidType(type, rider);
    }
    @Override public boolean engineOn() { return !getPassengers().isEmpty() || visSpeed > 0.02; }
    @Override protected void addPassenger(net.minecraft.world.entity.Entity e) { super.addPassenger(e); if (e instanceof ServerPlayer p) ops.joined(p); }
    @Override protected void removePassenger(net.minecraft.world.entity.Entity e) { super.removePassenger(e); if (!level().isClientSide) ops.left(e); }
    void airAim(int id) { entityData.set(AIR, id); }
    public boolean burning() { return entityData.get(FIRES) > 0; }
    void fires(int n) { entityData.set(FIRES, n); }
    void setHangarVis(CompoundTag t) { entityData.set(HANGAR_VIS, t); }
    public CompoundTag hangarVis() { return entityData == null ? new CompoundTag() : entityData.get(HANGAR_VIS); }
    void setDcState(float extraDraft, float listDeg) { entityData.set(DC_DRAFT, extraDraft); entityData.set(DC_LIST, listDeg); }

    // ---------------------------------------------------------------- submarine ballast, depth & sonar state
    public float subDepth() { return entityData == null ? 0f : entityData.get(SUB_DEPTH); }
    public float targetDepth() { return entityData == null ? 0f : entityData.get(TARGET_DEPTH); }
    public boolean activeSonar() { return entityData != null && entityData.get(ACTIVE_SONAR); }
    public boolean submerged() { return cls().isSub() && subDepth() > 2.5f; }
    public boolean atPeriscopeDepth() { return cls().isSub() && subDepth() > 2.5f && subDepth() <= 7.0f; }
    public float seabedClearance() { return seabedClearance; }
    public void setTargetDepth(float depth, boolean blow) {
        if (!cls().isSub()) return;
        float clamped = Mth.clamp(depth, 0f, cls().maxDiveDepth());
        entityData.set(TARGET_DEPTH, clamped);
        emergencyBlow = blow && clamped <= 0.1f;
    }
    public void setActiveSonar(boolean on) { entityData.set(ACTIVE_SONAR, on); }

    /** Offline protection (PLAN_FLEET #6): while owner & company are offline and nobody is aboard, ship cannot be sunk. */
    public boolean offlineProtected() {
        if (!owned() || !(level() instanceof ServerLevel lv) || !getPassengers().isEmpty()) return false;
        return !FleetOrders.ownerOnline(lv, this);
    }

    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource src, float amount) {
        if (!level().isClientSide && offlineProtected() && !(src.getEntity() instanceof Player p && p.getAbilities().instabuild)) return false;
        return super.hurt(src, amount);
    }

    /** Impact with known world position: damages the physical watertight compartment struck. */
    public void takeHitAt(float dmg, Vec3 worldPos, String by, java.util.UUID who) {
        if (!level().isClientSide && offlineProtected()) return;
        super.takeShellHit(dmg, by, who);
        if (!level().isClientSide && !sinking()) ops.hitAt(dmg, worldPos != null ? DeckPhysics.local(this, worldPos) : null);
    }

    @Override public void takeShellHit(float dmg, String by, java.util.UUID who) {
        if (!level().isClientSide && offlineProtected()) return;
        super.takeShellHit(dmg, by, who);
        if (!level().isClientSide && !sinking()) ops.hit(dmg);
    }

    @Override protected void onStartSinking() {
        if (!level().isClientSide) ops.hangar.onShipSink();
    }

    @Override public double maxSpeed() { return super.maxSpeed() * (ops == null ? 1.0 : ops.dc.engineFactor()); }
    @Override public double turnRate() { return super.turnRate() * (ops == null ? 1.0 : ops.dc.steerFactor()); }
    @Override protected double draft() { return super.draft() + (entityData == null ? 0.0 : entityData.get(DC_DRAFT)); }
    @Override public float extraRoll(float pt) { return super.extraRoll(pt) + (entityData == null ? 0f : entityData.get(DC_LIST)); }
    @Override public float extraPitch(float pt) { return super.extraPitch(pt) + Mth.lerp(pt, divePitchO, divePitch); }

    @Override protected double surfaceAt(double x, double z) {
        if (!cls().isSub()) return super.surfaceAt(x, z);
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (level() instanceof ServerLevel sl && sl.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return Double.NaN;
        int y = Mth.floor(getY() + cls().draft + 1.5);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(bx, y, bz);
        for (int i = 0; i < 12; i++) {
            FluidState fs = level().getFluidState(p);
            if (fs.is(FluidTags.WATER)) {
                int guard = 0;
                int limit = cls().maxDiveDepth() + 28;
                while (guard++ < limit && level().getFluidState(p.above()).is(FluidTags.WATER)) p.move(0, 1, 0);
                return p.getY() + level().getFluidState(p).getHeight(level(), p);
            }
            p.move(0, -1, 0);
        }
        return Double.NaN;
    }

    /** Probes seabed clearance under keel so a diving submarine never clips into the ocean floor or shallow ports. */
    private float waterClearance(double surfY) {
        double r = getYRot() * Mth.DEG_TO_RAD, sx = -Math.sin(r), sz = Math.cos(r);
        double h = halfLength() * 0.45;
        int probeMax = cls().maxDiveDepth() + (int) Math.ceil(draft()) + 8;
        int minCol = probeMax;
        boolean anyLoaded = false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int k = -1; k <= 1; k++) {
            int bx = Mth.floor(getX() + sx * h * k), bz = Mth.floor(getZ() + sz * h * k);
            if (level() instanceof ServerLevel sl && sl.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) continue;
            anyLoaded = true;
            p.set(bx, Mth.floor(surfY - 0.5), bz);
            int col = 0;
            while (col < probeMax && p.getY() > level().getMinBuildHeight()) {
                if (!level().getFluidState(p).is(FluidTags.WATER) || level().getBlockState(p).blocksMotion()) break;
                col++;
                p.move(0, -1, 0);
            }
            if (col < minCol) minCol = col;
        }
        if (!anyLoaded) return cls().maxDiveDepth();
        float safeMax = Math.max(0f, (float) (minCol - draft() - 1.5));
        seabedClearance = Math.max(0f, (float) (minCol - draft() - subDepth()));
        return Math.min(cls().maxDiveDepth(), safeMax);
    }

    @Override protected double targetY() {
        if (!cls().isSub()) return super.targetY();
        double c = surfaceAt(getX(), getZ());
        if (Double.isNaN(c)) return Double.NaN;
        double sx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), sz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
        double h = halfLength() * 0.5, sum = c;
        int n = 1;
        double f = surfaceAt(getX() + sx * h, getZ() + sz * h), b = surfaceAt(getX() - sx * h, getZ() - sz * h);
        if (!Double.isNaN(f)) { sum += f; n++; }
        if (!Double.isNaN(b)) { sum += b; n++; }
        double surf = sum / n;
        float maxSafe = waterClearance(surf);
        float effDepth = Math.min(subDepth(), maxSafe);
        return surf - draft() - effDepth;
    }
    /** Eye of the gun sight: just over the barrel, in front of the gun house. */
    public Vec3 gunEye() { for (float[] g : fleet().guns) if (g[0] == 0) return DeckPhysics.world(this, g[1], g[2] + 1.5, g[3] + 0.6); return position().add(0, 12, 0); }
    double way() { return speed(); }
    double free = 1000;

    // ---------------------------------------------------------------- the station desks on the foredeck
    /** Desk of a station: middle at deck level. Keeps 0..6 identical; places 7..9 cleanly along the foredeck wings. */
    public float[] desk(int i) {
        float[] e = fleet().exit;
        if (cls().half < 6.0f) {
            float span = Math.max(2.0f, cls().half - 0.9f);
            float dx = -span + (2f * span * i) / Math.max(1, ShipOps.TABS - 1);
            return new float[]{dx, e[1], e[2] - 0.3f};
        }
        if (i < 4) return new float[]{-4.5f + 1.1f * i, e[1], e[2] - 0.3f};
        if (i < 7) return new float[]{1.2f + 1.1f * (i - 4), e[1], e[2] - 0.3f};
        return switch (i) {
            case 7 -> new float[]{4.5f, e[1], e[2] - 0.3f};
            case 8 -> new float[]{-5.6f, e[1], e[2] - 0.3f};
            case 9 -> new float[]{5.6f, e[1], e[2] - 0.3f};
            default -> new float[]{-6.7f, e[1], e[2] - 0.3f};
        };
    }
    private Vec3 exit() { float[] e = fleet().exit; return DeckPhysics.world(this, e[0], e[1] + 0.05, e[2]); }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity l) { Vec3 b = level().isClientSide ? null : ops.back(l); return b != null ? DeckPhysics.world(this, b.x, b.y + 0.05, b.z) : exit(); }
    @Override public AABB getBoundingBoxForCulling() { float h = fleet().length / 2 + 4; return new AABB(getX() - h, getY() - 1, getZ() - h, getX() + h, getY() + fleet().height + 14, getZ() + h); }
    @Override public boolean shellHit(Vec3 p) {
        Vec3 l = DeckPhysics.local(this, p);
        for (float[] b : fleet().geo(0).hits) if (l.x > b[0] - 0.4 && l.x < b[3] + 0.4 && l.y > b[1] - 0.4 && l.y < b[4] + 0.4 && l.z > b[2] - 0.4 && l.z < b[5] + 0.4) return true;
        return false;
    }

    // ---------------------------------------------------------------- doors, cells, boarding
    public int door(int i) {
        if (i < 0 || i >= 16) return 0;
        return (i < 8 ? entityData.get(DOORS) : entityData.get(DOORS_HI)) >> (i & 7) * 4 & 15;
    }
    void setDoor(int i, int steps) {
        if (i < 0 || i >= fleet().doors.size() || i >= 16) return;
        int sh = (i & 7) * 4, v = Mth.clamp(steps, 0, fleet().doors.get(i).stages());
        var key = i < 8 ? DOORS : DOORS_HI;
        entityData.set(key, entityData.get(key) & ~(15 << sh) | v << sh);
    }
    public long lids() { return entityData.get(LIDS); }
    void setLids(long mask) { entityData.set(LIDS, fleet().lids >= 64 ? mask : mask & (1L << fleet().lids) - 1); }

    /** What the player looks at: number of the door, -2 = the cells, -10 - n = desk of station n, -1 = none of them. */
    public int looksAt(Player p) {
        int in = inside.looks(p);
        if (in != net.indcomplex.naval.inside.Inside.PASS) return in;
        Vec3 a = DeckPhysics.local(this, p.getEyePosition()), b = DeckPhysics.local(this, p.getEyePosition().add(p.getViewVector(1).scale(REACH)));
        FleetGeo f = fleet();
        for (int i = 0; i < ShipOps.TABS; i++) { float[] d = desk(i); if (hit(new float[]{d[0] - 0.3f, d[1], d[2] - 0.2f, d[0] + 0.3f, d[1] + 1.35f, d[2] + 0.25f}, a, b)) return -10 - i; }
        for (float[] g : f.guns) if (g[0] == 0 && hit(new float[]{g[1] - 1.6f, g[2] - 2, g[3] - 2.2f, g[1] + 1.6f, g[2] + 1, g[3] + 2}, a, b)) return -10 - ShipOps.GUN;
        for (int i = 0; i < f.doors.size(); i++) if (hit(f.doors.get(i).box(), a, b)) return i;
        for (float[] l : f.lidBox) if (hit(l, a, b)) return -2;
        return -1;
    }
    private static boolean hit(float[] b, Vec3 from, Vec3 to) { return new AABB(b[0], b[1], b[2], b[3], b[4], b[5]).inflate(0.25).clip(from, to).isPresent(); }

    @Override public InteractionResult interact(Player p, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && !sinking() && !p.isSecondaryUseActive()) {
            int at = looksAt(p);
            if (at <= net.indcomplex.naval.inside.Inside.NOTHING) return inside.use(p, hand, at);
            if (at <= -10) { if (p instanceof ServerPlayer sp) ops.open(sp, -10 - at); return InteractionResult.sidedSuccess(level().isClientSide); }
            if (at == -2 && !p.getMainHandItem().isEmpty()) at = -1;   // doors open with anything in the hand, the cells only with an empty one
            if (at != -1) {
                if (!level().isClientSide && NavyRules.allowed(this, p)) {
                    if (at == -2) setLids(lids() == 0 ? -1L : 0L);
                    else setDoor(at, (door(at) + 1) % (fleet().doors.get(at).stages() + 1));
                    level().playSound(null, p.blockPosition(), SoundEvents.PISTON_EXTEND, net.minecraft.sounds.SoundSource.NEUTRAL, 0.8f, 0.6f);
                }
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
        }
        return super.interact(p, hand);
    }
    /** From the water or a pier: empty hand = to the wheel, sneaking = onto the deck. Aboard, the hand must be empty, so tools and blocks keep working. */
    @Override protected InteractionResult interactBoard(Player p, InteractionHand hand) {
        ShipGeo g = geo();
        if (g == null) return InteractionResult.PASS;
        Vec3 l = DeckPhysics.local(this, p.position());
        boolean aboard = DeckPhysics.inGravZone(g, new double[]{l.x, l.y, l.z});
        if (p.isSecondaryUseActive()) {
            if (aboard || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (p instanceof ServerPlayer sp) { Vec3 e = exit(); sp.teleportTo((ServerLevel) level(), e.x, e.y, e.z, sp.getYRot(), sp.getXRot()); }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (aboard && !p.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        InteractionResult r = super.interactBoard(p, hand);
        if (r == InteractionResult.CONSUME && p.getVehicle() == this) {
            if (aboard) ops.remember(p, l); else ops.back(p);
            p.displayClientMessage(Component.translatable(p instanceof ServerPlayer q && ops.holder(ShipOps.HELM) == q ? "msg.indcomplex.fleet.wheel" : "msg.indcomplex.fleet.gunner"), true);
        }
        return r;
    }

    /** The hit box next to the player: what a click on a door is sent for when the game's own aim finds none (it loses the box somebody stands in when another one is 3 to 4 blocks ahead). */
    public ShipPart partAt(Player p) {
        ShipPart best = null;
        double d = 9;
        for (ShipPart q : parts) if (q.active()) { double x = q.getBoundingBox().distanceToSqr(p.getEyePosition()); if (x < d) { d = x; best = q; } }
        return best;
    }

    // ---------------------------------------------------------------- sailing
    /** Speed ahead (+) or astern in blocks a tick. */
    private double speed() { double a = getYRot() * Mth.DEG_TO_RAD; Vec3 v = getDeltaMovement(); return -v.x * Math.sin(a) + v.z * Math.cos(a); }

    @Override protected void drive(float fwd, float steer) {
        double target = targetY(), s = speed(), max = maxSpeed(), a = accel();
        boolean wet = !Double.isNaN(target);
        if (!wet) fwd = 0;
        if (Math.abs(s) <= 0.01) free = 1000;
        if (fwd > 0) s += s < 0 ? a * 2 : a * (1.15 - s / max);
        else if (fwd < 0) s -= s > 0 ? a * 2 : a * 0.6;
        else s *= 0.994;
        if (fwd == 0 && Math.abs(s) < 0.003) s = 0;
        s = Mth.clamp(s, -max * 0.3, max);
        if (s > 0.01 || s < -0.01) { free = room(s > 0 ? 1 : -1, s); double lim = Math.sqrt(2 * a * 2.2 * Math.max(0, free - 1)) + 0.015; if (Math.abs(s) > lim) s = Math.signum(s) * Math.max(lim, Math.abs(s) - 0.02); }
        rudder += Mth.clamp(steer - rudder, -0.05f, 0.05f);
        double way = Math.min(1, Math.abs(s) / max * 1.7);
        float was = getYRot(), turn = (float) (-rudder * turnRate() * (way < 0.15 ? 0.15 : way) * (s < -0.02 ? -1 : 1));
        if (!wet) turn = 0;
        if (Math.abs(turn) > 1e-4) { setYRot(was + turn); if (blocked(getX(), getZ(), getYRot(), was)) { setYRot(was); turn = 0; } }
        turnVis = turn;
        double r = getYRot() * Mth.DEG_TO_RAD;
        double maxVy = cls().isSub() ? (emergencyBlow ? 0.52 : 0.25) : 0.2;
        double vy = wet ? Mth.clamp((target - getY()) * (cls().isSub() ? 0.28 : 0.2), -maxVy, maxVy) : Math.max(-0.5, (getDeltaMovement().y - 0.06) * 0.98);
        setDeltaMovement(-Math.sin(r) * s, vy, Math.cos(r) * s);
    }
    private double room(int dir, double s) {
        double need = s * s / (4.4 * accel()) + 6, r = getYRot() * Mth.DEG_TO_RAD, c = Math.cos(r), sn = Math.sin(r);
        ShipGeo g = ShipGeo.war(cls());
        for (double d = 1; d < need; d += 2) for (int k = -1; k <= 1; k++) {
            double lz = dir * (g.halfLen + d), lx = k * g.half.at(0) * 0.8, x = getX() + lx * c - lz * sn, z = getZ() + lx * sn + lz * c;
            if (solidAt(x, z) || inShip(x, z)) return d - 1;
        }
        return 1000;
    }
    @Override int aground(double x, double z, float yaw) {
        int n = super.aground(x, z, yaw);
        if (ships().isEmpty()) return n;
        ShipGeo g = ShipGeo.war(cls());
        double r = yaw * Mth.DEG_TO_RAD, c = Math.cos(r), s = Math.sin(r);
        for (float lz = -g.halfLen; lz < g.halfLen + 2; lz += 2) for (int k = -1; k <= 1; k++) { double lx = k * g.half.at(lz), u = Math.min(lz, g.halfLen); if (inShip(x + lx * c - u * s, z + lx * s + u * c)) n++; }
        return n;
    }
    private List<ShipBase> ships() {
        if (nearIn <= 0) {
            nearIn = 10;
            near = level().getEntitiesOfClass(ShipBase.class, getBoundingBox().inflate(fleet().length + 70, 20, fleet().length + 70), o -> o != this && !o.isRemoved() && o.geo() != null);
        }
        return near;
    }
    private boolean inShip(double x, double z) {
        for (ShipBase o : ships()) {
            ShipGeo g = o.isRemoved() ? null : o.geo();
            if (g == null) continue;
            Vec3 l = DeckPhysics.local(o, new Vec3(x, o.getY(), z));
            if (g.distToFootprint(l.x, l.z) < 0.3) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- tick
    /** /indc ship aim: turns the guns without a gunner. */
    void trial(boolean on, float yaw, float pitch) { ops.gunYaw = yaw; ops.gunPitch = pitch; ops.gunCd = 1200; aim(on, yaw, pitch); }
    @Override protected void gunboatAim() {}   // ShipOps.gunTick

    @Override public void tick() {
        nearIn--;
        if (!level().isClientSide && !sinking()) {
            if (cls().isSub()) subServerTick();
            if (owned()) ops.tick();
        }
        super.tick();
        inside.tick();
        if (!(level() instanceof ServerLevel l) || isRemoved()) return;
        if (tickCount % 100 == 1 && owned() && !sinking()) FleetData.get(l.getServer()).seen(this);
    }

    private void subServerTick() {
        double surf = surfaceAt(getX(), getZ());
        float maxSafe = Double.isNaN(surf) ? 0f : waterClearance(surf);
        float want = Math.min(targetDepth(), maxSafe);
        float cur = subDepth();
        float rate = emergencyBlow ? 0.45f : 0.18f;
        float next = cur + Mth.clamp(want - cur, -rate, rate);
        if (Math.abs(next - cur) > 1e-4f) {
            entityData.set(SUB_DEPTH, next);
            if (level() instanceof ServerLevel sl && (emergencyBlow || tickCount % 4 == 0)) {
                int cnt = emergencyBlow ? 12 : 4;
                NavalWar.fx(sl, ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + cls().deck, getZ(), cnt, cls().half * 0.6, 0.4, cls().len * 0.25, 0.06);
                if (emergencyBlow && !Double.isNaN(surf) && next < 6.0f) {
                    NavalWar.fx(sl, ParticleTypes.SPLASH, getX(), surf + 0.3, getZ(), 16, cls().half, 0.4, cls().len * 0.3, 0.2);
                }
            }
        }
        if (emergencyBlow && next <= 0.2f) emergencyBlow = false;
        // Guarantee dry breathing air for everyone aboard or walking inside submarine compartments (even when surfaced!)
        if (level() instanceof ServerLevel sl) {
            for (var e : getPassengers()) if (e instanceof LivingEntity le) le.setAirSupply(le.getMaxAirSupply());
            double rad = insideLength() * 0.55 + 2.0;
            boolean anyPlayer = !getPassengers().isEmpty();
            for (Player p : sl.getEntitiesOfClass(Player.class, new AABB(getX() - rad, getY() - 2, getZ() - rad, getX() + rad, getY() + insideHeight() + 2, getZ() + rad))) {
                anyPlayer = true;
                if (p.getVehicle() == this || inside.roomOf(p) >= 0) p.setAirSupply(p.getMaxAirSupply());
            }
            // Trim ocean kelp/seagrass/sea pickles intersecting interior rooms so underwater plants never poke through the submarine deck
            if (anyPlayer && tickCount % 5 == 0) {
                var plan = inside.plan();
                if (plan != null) {
                    double yawRad = getYRot() * Mth.DEG_TO_RAD, ca = Math.cos(yawRad), sa = Math.sin(yawRad);
                    net.minecraft.core.BlockPos.MutableBlockPos mp = new net.minecraft.core.BlockPos.MutableBlockPos();
                    for (var rm : plan.rooms) {
                        for (int lx = Mth.floor(rm.box[0]); lx <= Mth.ceil(rm.box[3]); lx++) {
                            for (int lz = Mth.floor(rm.box[2]); lz <= Mth.ceil(rm.box[5]); lz++) {
                                double wx = getX() + lx * ca - lz * sa, wz = getZ() + lx * sa + lz * ca;
                                int bx = Mth.floor(wx), bz = Mth.floor(wz);
                                if (!net.indcomplex.core.ChunkGate.hasBlock(sl, bx, bz)) continue;
                                for (int ly = Mth.floor(rm.box[1]); ly <= Mth.ceil(rm.box[4]); ly++) {
                                    mp.set(bx, Mth.floor(getY() + ly), bz);
                                    var st = sl.getBlockState(mp);
                                    if (st.is(net.minecraft.world.level.block.Blocks.KELP) || st.is(net.minecraft.world.level.block.Blocks.KELP_PLANT)
                                            || st.is(net.minecraft.world.level.block.Blocks.SEAGRASS) || st.is(net.minecraft.world.level.block.Blocks.TALL_SEAGRASS)
                                            || st.is(net.minecraft.world.level.block.Blocks.SEA_PICKLE)) {
                                        sl.setBlock(mp, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Override protected void wake(float frac) {
        if (cls().isSub() && subDepth() > 3.5f) {
            if (frac < 0.15f) return;
            double hx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), hz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
            double stern = -halfLength() * 0.85;
            level().addParticle(ParticleTypes.BUBBLE_POP, getX() + hx * stern + (random.nextDouble() - 0.5) * 1.4,
                    getY() + cls().draft * 0.55, getZ() + hz * stern + (random.nextDouble() - 0.5) * 1.4, 0, 0.03, 0);
            return;
        }
        super.wake(frac);
    }
    @Override public void remove(RemovalReason why) {
        if (why.shouldDestroy() && level() instanceof ServerLevel l) FleetData.get(l.getServer()).gone(getUUID());
        super.remove(why);
    }

    // ---------------------------------------------------------------- client: the moving parts
    @Override protected void clientTick() {
        super.clientTick();
        divePitchO = divePitch;
        float wantDivePitch = cls().isSub() ? Mth.clamp((subDepth() - targetDepth()) * 1.6f, -9f, 11f) : 0f;
        divePitch += (wantDivePitch - divePitch) * 0.12f;
        flames();
        List<FleetGeo.Elem> rig = fleet().rig;
        if (part.length != rig.size()) { part = new float[rig.size()]; for (int i = 0; i < part.length; i++) part[i] = want(rig.get(i), i, true); partO = part.clone(); }
        partO = part.clone();
        for (int i = 0; i < part.length; i++) {
            FleetGeo.Elem e = rig.get(i);
            if (e.spin != 0) { if (e.spin < 200) { part[i] += e.spin * 0.3f; if (part[i] > 360) { part[i] -= 360; partO[i] -= 360; } } continue; }
            float step = e.door >= 0 || e.lid >= 0 ? Math.abs(e.open - e.closed) / (e.lid >= 0 ? 20 : e.keys != null ? 80 : 50) : e.role == FleetGeo.Role.GUN ? 1.6f : 2.5f;
            part[i] += Mth.clamp(want(e, i, false) - part[i], -step, step);
        }
    }
    private void flames() {
        int n = entityData.get(FIRES);
        if (n <= 0 || sinking() || level().getNearestPlayer(this, 220) == null) return;
        for (int i = 0; i < n; i++) {
            Vec3 p = DeckPhysics.world(this, new double[]{2, -3, 3, -2}[i] + random.nextGaussian(), new double[]{fleet().deck + 6, fleet().deck + 2, fleet().deck + 7, fleet().deck + 1}[i], new double[]{-6, -14, 8, -30}[i] + random.nextGaussian() * 2);
            level().addParticle(net.minecraft.core.particles.ParticleTypes.FLAME, true, p.x, p.y, p.z, 0, 0.05, 0);
            level().addParticle(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, p.x, p.y + 0.6, p.z, 0.02, 0.1, 0);
        }
    }
    private float want(FleetGeo.Elem e, int i, boolean now) {
        List<FleetGeo.Elem> rig = fleet().rig;
        if (e.lid >= 0) return (lids() >> e.lid & 1) == 1 ? e.open : e.closed;
        if (e.door >= 0) {
            boolean open = door(e.door) > e.stage;
            if (now) return open ? e.open : e.closed;
            if (open && e.after >= 0 && Math.abs(part[e.after] - rig.get(e.after).open) > 1e-3) return part[i];             // the door first, then the boat
            if (!open) for (int k = 0; k < rig.size(); k++) { FleetGeo.Elem o = rig.get(k); if (o.door == e.door && o.stage == e.stage + 1 && Math.abs(part[k] - o.closed) > 1e-3) return part[i]; }   // and back the other way round
            return open ? e.open : e.closed;
        }
        if (e.role.ordinal() >= FleetGeo.Role.SMALL.ordinal() && !sinking() && entityData.get(AIR) >= 0 && level().getEntity(entityData.get(AIR)) instanceof net.minecraft.world.entity.Entity t) {
            FleetGeo.Elem b = e.parent < 0 ? e : rig.get(e.parent);
            Vec3 l = DeckPhysics.local(this, t.getBoundingBox().getCenter());
            double x = l.x - b.at[0], y = l.y - b.at[1] - 1.5, z = l.z - b.at[2];
            if (e.role == FleetGeo.Role.SMALL_UP || e.role == FleetGeo.Role.LAUNCHER_UP) return Mth.clamp((float) (Mth.atan2(y, Math.hypot(x, z)) * Mth.RAD_TO_DEG), e.lo, e.hi);
            float v = Mth.wrapDegrees((float) (Mth.atan2(x, z) * Mth.RAD_TO_DEG) - e.yaw);
            return v < e.lo || v > e.hi ? e.rest : v;
        }
        if (e.role == FleetGeo.Role.NONE || !engaged() || sinking()) return e.rest;
        return switch (e.role) {
            case GUN, SMALL, LAUNCHER -> { float v = Mth.wrapDegrees(-(aimYaw() - getYRot()) - e.yaw); yield v < e.lo || v > e.hi ? e.role == FleetGeo.Role.GUN ? Mth.clamp(v, e.lo, e.hi) : e.rest : v; }
            case LAUNCHER_UP -> Mth.clamp(Math.max(12, -aimPitch()), e.lo, e.hi);
            default -> Mth.clamp(-aimPitch(), e.lo, e.hi);
        };
    }
}
