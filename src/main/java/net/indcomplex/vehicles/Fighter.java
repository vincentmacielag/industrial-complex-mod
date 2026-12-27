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
import net.indcomplex.aircombat.JetSpec;
import net.indcomplex.core.Dmg;
import net.indcomplex.core.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class Fighter extends VehicleBase {
    protected static final EntityDataAccessor<Integer> MISSILES = SynchedEntityData.defineId(Fighter.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHIP_MISSILES = SynchedEntityData.defineId(Fighter.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FLARES = SynchedEntityData.defineId(Fighter.class, EntityDataSerializers.INT);   // 043 jets
    /** A jet that belongs to a base's scenery: nobody boards, packs, repairs or refuels it, and shooting it up gives nothing. */
    public static final String DISPLAY_TAG = "indc_display";
    public final net.indcomplex.aircombat.AirLock lock = new net.indcomplex.aircombat.AirLock(this);
    private int flareCd;
    public JetSpec spec() {
        for (String tag : getTags()) if (tag.startsWith("indc_air:")) {
            JetSpec s = JetSpec.FLEET.get(tag.substring(9));
            if (s != null) return s;
        }
        return JetSpec.FIGHTER;
    }
    public int maxFlares() { return maxMissiles() > 0 ? spec().flares() : 0; }
    public int flares() { return entityData.get(FLARES); }
    public void fillFlares() { entityData.set(FLARES, maxFlares()); }
    public boolean display() { return !level().isClientSide && getTags().contains(DISPLAY_TAG); }
    public double speed;
    private int cannonCd, shotsSinceAmmo;
    protected int missileCd;
    public float tailRoll;

    public Fighter(EntityType<?> type, Level level) { super(type, level); setFlag(F_GEAR, true); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(MISSILES, maxMissiles()); b.define(SHIP_MISSILES, 0); b.define(FLARES, maxFlares()); }
    public int maxShipMissiles() { return maxMissiles() > 0 ? 2 : 0; }
    public int shipMissiles() { return entityData.get(SHIP_MISSILES); }
    public int maxMissiles() { return spec().missiles(); }
    public int missiles() { return entityData.get(MISSILES); }

    @Override public float maxHealth() { return 100; }
    @Override public float armor() { return 0.8f; }
    @Override public double maxSpeed() { return spec().burner(); }
    @Override public int maxSeats() { return 1; }
    @Override public Item vehicleItem() {
        String m = modelId();
        if (!m.isEmpty()) {
            var it = net.indcomplex.defense.industry.DefenseItems.UNITS.get(m);
            if (it != null) return it.get();
        }
        return Vehicles.JET_ITEM.get();
    }
    @Override public float engineSoundPitch() { return 0.9f; }
    @Override public float hornPitch() { return 1.5f; }
    @Override public float modelScale() { return 2.85f; }
    @Override protected double[][] partSpec() { return new double[][]{{7.5, 1.8, 1.8}, {3.5, 2.4, 2.2}, {-0.5, 9.0, 1.6}, {-4.5, 2.4, 2.2}, {-8, 3.4, 2.0}}; }
    @Override public double cullRadius() { return 14.0; }
    @Override protected Vec3 seatOffset(int i) { return new Vec3(0, 0.28, 1.2); }
    @Override protected boolean aiDriven() { return aiFwd != 0; }
    @Override public boolean gunnerSeat(int seat) { return seat == 0; }
    @Override protected int patrolKind() { return 2; }
    @Override protected double npcRange() { return 150; }
    @Override protected boolean chasesTarget() { return true; }
    @Override protected double patrolAltitude() { return 55; }
    /** NPC jets spawn in the air on patrol */
    public void launchOnPatrol() { speed = 1.0; setFlag(F_GEAR, false); setDeltaMovement(nose().scale(1.0)); }
    @Override protected void npcCombat(net.minecraft.world.entity.Entity t) {
        Vec3 to = t.position().add(0, t.getBbHeight() * 0.5, 0).subtract(position());
        double d = to.length();
        if (d > 130 || d < 3) return;
        double cos = nose().dot(to.normalize());
        if (cos > 0.985 && d < 110) fireCannon(null);
        Entity air = t.getRootVehicle();
        boolean flies = AirRules.aircraft(air) && AirRules.flying(air);
        if (!flies) lock.drop();   // or the missile would go after the aircraft it had before
        boolean ok = flies ? lock.follow(air) : cos > 0.97;   // 043 jets: at aircraft they need a lock too
        if (ok && d > 35 && npcMissileCd <= 0 && missiles() > 0) { launchMissile(null); npcMissileCd = 160; }
    }
    /** For the check. */
    public void checkCombat(net.minecraft.world.entity.Entity t) { npcCombat(t); }
    private int npcMissileCd;
    private Vec3 lastAt;

    /** nose direction */
    public Vec3 nose() {
        float p = getXRot() * Mth.DEG_TO_RAD, y = getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(y) * Mth.cos(p), -Mth.sin(p), Mth.cos(y) * Mth.cos(p));
    }

    // ---------------------------------------------------------------- flight
    @Override protected void physics() {
        double throttle = getControllingPassenger() != null ? inThrottle : aiFwd;
        boolean ab = getControllingPassenger() != null ? (inFlags & IN_BOOST) != 0 : aiFwd > 1.5f;
        if (aiFwd > 1.5f || ab) throttle = 1;   // the burner key is full power too
        final double MAX = spec().dry(), AB_MAX = spec().burner(), ROTATE_SPEED = spec().rotate();
        boolean brake = (inFlags & IN_BRAKE) != 0 && getControllingPassenger() != null;
        double target = throttle * (ab ? AB_MAX : getControllingPassenger() == null ? Math.min(MAX, 1.7) : MAX);   // AI pilots cruise slower: they look only 40 blocks ahead
        double may = speed > 0.8 ? 0.8 + Math.max(0, roadAhead() - 16) * 0.04 : 9;   // 043 jets: never faster than the land loads
        target = Math.min(target, may);
        if (getControllingPassenger() != null && enginePower() <= 0f) speed *= 0.9988;
        else speed += (target - speed) * (target > speed ? (ab ? 0.02 : 0.011) : 0.012);
        if (brake) speed *= 0.965;
        if (speed > may) speed = Math.max(may, speed * 0.94);
        boolean grounded = onGround();
        double sinP = Mth.sin(getXRot() * Mth.DEG_TO_RAD);
        if (!grounded) speed += sinP * 0.012;
        if (grounded) speed *= (throttle > 0.05 ? 0.999 : 0.988);
        speed = Mth.clamp(speed, 0, AB_MAX);

        float dy, dp;
        LivingEntity d = getControllingPassenger();
        if (d != null) {
            dy = Mth.wrapDegrees(d.getYRot() - getYRot());
            dp = Mth.wrapDegrees(d.getXRot() - getXRot());
        } else {
            dy = aiSteer * 3f; dp = aiPitch - getXRot();
        }
        float f = (float) Mth.clamp(speed / 0.9, 0.25, 1.0);
        boolean flying = !grounded || speed > ROTATE_SPEED;
        if (grounded && speed < ROTATE_SPEED * 0.9) {
            // taxi: A/D steer, nose stays level
            float steer = d != null ? curSteer : aiSteer;
            setYRot(getYRot() - steer * 2.4f * (float) Mth.clamp(speed * 6, 0.25, 1.0));
            setXRot(getXRot() * 0.8f);
            if (d != null && Math.abs(curSteer) < 0.01 && speed > 0.3) setYRot(getYRot() + Mth.clamp(dy, -1.2f, 1.2f));
        } else {
            setYRot(getYRot() + Mth.clamp(dy, -3.6f * f, 3.6f * f));
            float np = getXRot() + Mth.clamp(dp, -2.6f * f, 2.6f * f);
            if (speed < ROTATE_SPEED && grounded) np = Math.max(np, 0);
            if (!grounded && speed < 0.42) np += (50 - np) * 0.04f; // stall: nose drops
            setXRot(Mth.clamp(np, -80, 85));
        }
        Vec3 nose = nose();
        double vy = nose.y * speed;
        if (!grounded) vy -= Math.max(0, 0.7 - speed) * 0.2; // sink when slow
        else if (!flying) vy = Math.min(vy, 0) - 0.05;
        Vec3 hv = new Vec3(nose.x, 0, nose.z);
        if (grounded && !flying) hv = new Vec3(-Mth.sin(getYRot() * Mth.DEG_TO_RAD), 0, Mth.cos(getYRot() * Mth.DEG_TO_RAD));
        else hv = new Vec3(nose.x, 0, nose.z);
        Vec3 delta = new Vec3(hv.x * speed, vy, hv.z * speed);
        double impact = delta.length();
        setDeltaMovement(delta);
        move(MoverType.SELF, delta);
        if (!level().isClientSide && (horizontalCollision && impact > 0.7)) { crashDamage((float) (impact * 38)); speed *= 0.35; }
        else if (horizontalCollision) speed *= 0.6;
        if (!level().isClientSide && verticalCollision && delta.y < -0.55 && !onGroundSoft(delta)) { crashDamage((float) (-delta.y * 40)); speed *= 0.6; }
    }
    /** Blocks ahead until the first chunk that is not there; far when there is none within 96. */
    private double roadAhead() {
        Vec3 v = getDeltaMovement(), at = position();
        double flat = Math.hypot(v.x, v.z);
        if (flat < 0.1) return 999;
        for (int d = 8; d <= 96; d += 8) if (!net.indcomplex.core.ChunkGate.hasBlock(level(), Mth.floor(at.x + v.x / flat * d), Mth.floor(at.z + v.z / flat * d))) return d - 8;
        return 999;
    }
    /** Where its hull stands, for a check of free space. */
    public java.util.List<AABB> hull() { movePartsNow(); java.util.List<AABB> l = new java.util.ArrayList<>(); if (parts != null) for (VehiclePart p : parts) l.add(p.getBoundingBox()); return l; }
    @Override public void onPlaced(Player p) { getPersistentData().putUUID(net.indcomplex.ship.heli.Heli.PLACER, p.getUUID()); }
    private boolean onGroundSoft(Vec3 d) { return getXRot() < 25 && d.y > -0.9 && flag(F_GEAR); }

    @Override protected void serverTick() {
        super.serverTick();
        if (cannonCd > 0) cannonCd--;
        if (npcMissileCd > 0) npcMissileCd--;
        if (flareCd > 0) flareCd--;
        if (getControllingPassenger() == null) defend();
        if (isLocked() && tickCount % 1200 == 600 && missiles() < maxMissiles()) { entityData.set(MISSILES, maxMissiles()); fillFlares(); }
        if (missileCd > 0) missileCd--;
        double sp = position().distanceTo(new Vec3(xo, yo, zo));
        if (lastAt != null) moved = Math.min(5, position().distanceTo(lastAt));
        lastAt = position();
        int alt = Mth.floor(getY()) - level().getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(getX()), Mth.floor(getZ()));
        setFlag(F_GEAR, onGround() || (alt < 9 && sp < 1.0));
        if (getControllingPassenger() != null && (inFlags & IN_FIRE) != 0) fireCannon(getControllingPassenger());
        else if (cannonCd <= 0) setFlag(F_FIRE, false);
    }
    @Override protected void aiUpdate() {
        if (aiFwd > 0 && net.indcomplex.aircombat.Threats.level(this) == 3) aiFwd = 2;   // runs from a missile
        curFwd = aiFwd; curSteer = aiSteer;
    }
    private double flareAt;
    /** An AI pilot: burner flag for the others to see, flares when a missile is close. */
    private void defend() {
        boolean flies = aiFwd > 0 && isLocked();
        setFlag(F_AB, flies && aiFwd > 1.5f);
        if (!flies) return;
        setSyncedThrottle(Mth.clamp(aiFwd, 0, 1));
        double eta = net.indcomplex.aircombat.AirCombat.arrives(this);
        if (eta > 200) { flareAt = 0; return; }
        if (flareAt == 0) flareAt = 6 + random.nextInt(50);   // some are too early or too late
        if (eta <= flareAt) { dropFlares(); flareAt = 0.5; }
    }
    /** One press: four flares and a cloud of glitter. */
    public boolean dropFlares() {
        if (flareCd > 0 || !(level() instanceof ServerLevel sl) || !net.indcomplex.core.Lanes.on("jets") || maxFlares() <= 0) return false;
        LivingEntity d = getControllingPassenger();
        boolean free = d instanceof Player p && p.getAbilities().instabuild;
        if (flares() <= 0 && !free) {
            if (d instanceof Player p) p.displayClientMessage(Component.literal("Out of flares. An ammo crate or loading ammunition refills them."), true);
            return false;
        }
        flareCd = 10;
        if (!free) entityData.set(FLARES, flares() - 1);
        net.indcomplex.aircombat.AirCombat.drop(sl, this, nose().scale(Math.max(speed, moved)));
        return true;
    }
    private double moved;

    @Override protected void onInputEdges(ServerPlayer p, int edges) {
        if ((edges & IN_MISSILE) != 0) launchMissile(p);
    }

    // ---------------------------------------------------------------- weapons
    private boolean useAmmo(Player p) {
        return consumeAmmo(p, 12);
    }
    @Override public void rearmAll() { super.rearmAll(); entityData.set(MISSILES, maxMissiles()); fillFlares(); }

    public static final double REACH = 170;
    @Override public void devFire() { fireCannon(null); }
    public void fireCannon(LivingEntity pilot) {
        if (cannonCd > 0 || !(level() instanceof ServerLevel sl)) return;
        if (pilot instanceof Player pl && !useAmmo(pl)) { cannonCd = 10; sl.playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.DISPENSER_FAIL, SoundSource.NEUTRAL, 1f, 1.2f); return; }
        cannonCd = pilot == null ? 5 : 2;
        setFlag(F_FIRE, true);
        Vec3 n = nose();
        Vec3 from = position().add(0, 0.55, 0).add(n.scale(4.0));
        Vec3 to = AirRules.loaded(sl, from, from.add(n.scale(REACH)));
        BlockHitResult bh = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        // 043 jets: the hull is made of parts with entities of their own; the old test let every shot end in the jet's own nose
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(sl, this, from, end, new AABB(from, end).inflate(1.5),
                e -> e.isPickable() && !e.isSpectator() && Dmg.root(e) != this && e.getRootVehicle() != this && !AirRules.friend(pilot, e), 0.7f);
        if (eh != null) {
            Entity t = eh.getEntity();
            end = t.getBoundingBox().inflate(0.7).clip(from, end).orElse(t.position());
            if (!net.indcomplex.core.Hooks.protectedArea.is(sl, t.blockPosition())) t.hurt(pilot instanceof Player pl ? sl.damageSources().playerAttack(pl) : sl.damageSources().generic(), net.indcomplex.core.Dmg.gun(pilot == null ? 3.0f : 6.0f, pilot instanceof Player));
            if (t instanceof LivingEntity le) le.invulnerableTime = 0;
            sl.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 4, 0.1, 0.1, 0.1, 0.1);
        } else if (bh.getType() != HitResult.Type.MISS) sl.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 3, 0.05, 0.05, 0.05, 0.01);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersNear(sl, null, from.x, from.y, from.z, 260, new net.indcomplex.aircombat.AirNet.Shot(getId(), from, end, eh != null));
        sl.playSound(null, from.x, from.y, from.z, ModSounds.GUN_RIFLE.get(), SoundSource.NEUTRAL, 1.8f, 1.35f + random.nextFloat() * 0.1f);
        level().broadcastEntityEvent(this, (byte) 9);
    }
    @Override public void handleEntityEvent(byte id) { if (id == 9) recoil = 1f; else super.handleEntityEvent(id); }

    public void launchMissile(LivingEntity pilot) {
        if (missileCd > 0 || !(level() instanceof ServerLevel sl)) return;
        Entity aim = lock.locked() ? lock.target() : null;
        if (aim == null && pilot instanceof ServerPlayer sp && shipMissiles() > 0 && launchShipMissile(sl, sp)) return;
        boolean free = (pilot instanceof Player p && p.getAbilities().instabuild) || pilot == null;
        if (missiles() <= 0 && !free) { if (pilot instanceof Player p) p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.no_missiles", "Out of missiles. Right-click the jet with a tactical missile to reload."), true); return; }
        missileCd = 25;
        if (!free) entityData.set(MISSILES, missiles() - 1);
        JetMissile m = Vehicles.JET_MISSILE.get().create(sl);
        if (m == null) return;
        Vec3 n = nose();
        double side = (missiles() % 2 == 0) ? 1.6 : -1.6;
        Vec3 pos = missileOrigin(side, n);
        m.moveTo(pos.x, pos.y, pos.z, getYRot(), getXRot());
        m.setOwner(pilot); m.setCarrier(this);
        double v = Math.max(1.9, Math.max(speed, moved) + 1.2);
        m.shoot(n, v); m.fast(v);
        if (aim != null) m.setHoming(aim);
        sl.addFreshEntity(m);
        if (pilot instanceof Player p) p.displayClientMessage(Component.literal(aim != null ? "Missile away, guided" : "No lock: it flies straight"), true);
        sl.playSound(null, pos.x, pos.y, pos.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.NEUTRAL, 1.6f, 1.2f);
    }

    /** Loaded anti-ship missiles are items someone paid for: they come back when the jet is packed or lost. */
    private void returnShipMissiles(Player to) {
        if (shipMissiles() <= 0) return;
        ItemStack st = new ItemStack(net.indcomplex.naval.Naval.ANTI_SHIP_MISSILE.get(), shipMissiles());
        entityData.set(SHIP_MISSILES, 0);
        if (to == null || !to.getInventory().add(st)) spawnAtLocation(st);
    }
    @Override protected void dropContents(ServerLevel sl) { super.dropContents(sl); returnShipMissiles(null); }
    @Override protected boolean packUp(Player player) {
        if (display()) return false;
        boolean done = super.packUp(player);
        if (done && isRemoved() && !level().isClientSide) returnShipMissiles(player);
        return done;
    }

    /** A warship in front of the nose: it gets an anti-ship missile. Anything else is left to the normal missiles. */
    private boolean launchShipMissile(ServerLevel sl, ServerPlayer p) {
        if (!net.indcomplex.naval.ShipMissiles.on()) return false;
        var t = net.indcomplex.naval.ShipMissiles.inView(sl, this, position().add(0, 0.5, 0), nose());
        if (t == null) return false;
        Vec3 n = nose();
        if (net.indcomplex.naval.ShipMissiles.fire(sl, missileOrigin(shipMissiles() % 2 == 0 ? 1.6 : -1.6, n).add(n.scale(speed * 2)), n, "player", p.getUUID(), null, t) == null) return false;
        missileCd = 25;
        if (!p.getAbilities().instabuild) entityData.set(SHIP_MISSILES, shipMissiles() - 1);
        p.displayClientMessage(Component.translatable("msg.indcomplex.shipmissile.away", t.getDisplayName(), shipMissiles(), maxShipMissiles()), true);
        return true;
    }

    protected Vec3 missileOrigin(double side, Vec3 n) {
        Vec3 left = new Vec3(Mth.cos(getYRot() * Mth.DEG_TO_RAD), 0, Mth.sin(getYRot() * Mth.DEG_TO_RAD));
        return position().add(0, 0.2 * modelScale(), 0).add(left.scale(side * modelScale() / 2.0)).add(n.scale(1.2 * modelScale()));
    }

    // ---- 043 jets: scenery
    @Override public boolean boardable() { return !display() && super.boardable(); }
    /** What a wreck of it would leave, for checks. */
    public ItemStack wreckLeft() { return wreckStack(); }
    @Override protected ItemStack wreckStack() { return display() ? ItemStack.EMPTY : super.wreckStack(); }
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource s, float amount) {
        return !(display() && net.indcomplex.core.Hooks.protectedArea.is((ServerLevel) level(), blockPosition())) && super.hurt(s, amount);
    }
    @Override public InteractionResult interactAt(Player player, Vec3 vec, InteractionHand hand) {
        if (display()) { if (hand == InteractionHand.MAIN_HAND) player.displayClientMessage(Component.literal("This jet belongs to the base. Its canopy is locked."), true); return InteractionResult.CONSUME; }
        return super.interactAt(player, vec, hand);
    }
    @Override protected InteractionResult useVehicle(Player player, InteractionHand hand, Vec3 local) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(net.indcomplex.naval.Naval.ANTI_SHIP_MISSILE.get()) && !player.isSecondaryUseActive() && shipMissiles() < maxShipMissiles() && net.indcomplex.naval.ShipMissiles.on()) {
            if (!level().isClientSide) {
                entityData.set(SHIP_MISSILES, shipMissiles() + 1);
                if (!player.getAbilities().instabuild) held.shrink(1);
                playSound(net.minecraft.sounds.SoundEvents.IRON_DOOR_CLOSE, 0.8f, 1.4f);
                player.displayClientMessage(Component.translatable("msg.indcomplex.shipmissile.loaded", shipMissiles(), maxShipMissiles()), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        Item tm = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", "tactical_missile")).orElse(null);
        if (tm != null && held.is(tm) && !player.isSecondaryUseActive()) {
            if (missiles() >= maxMissiles()) return InteractionResult.PASS;
            if (!level().isClientSide) {
                entityData.set(MISSILES, missiles() + 1);
                fillFlares();
                if (!player.getAbilities().instabuild) held.shrink(1);
                playSound(net.minecraft.sounds.SoundEvents.IRON_DOOR_CLOSE, 0.8f, 1.4f);
                player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.jet_missile_loaded", "Missile loaded: %s/%s", missiles(), maxMissiles()), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.useVehicle(player, hand, local);
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) { super.addAdditionalSaveData(t); t.putInt("Missiles", missiles()); t.putInt("ShipMissiles", shipMissiles()); t.putInt("Flares", flares()); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { super.readAdditionalSaveData(t); if (t.contains("Missiles")) entityData.set(MISSILES, t.getInt("Missiles")); if (t.contains("Flares")) entityData.set(FLARES, Mth.clamp(t.getInt("Flares"), 0, maxFlares())); entityData.set(SHIP_MISSILES, Mth.clamp(t.getInt("ShipMissiles"), 0, maxShipMissiles())); }

    // ---------------------------------------------------------------- visuals
    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        float want = Mth.clamp(yawRate * 7f, -75, 75);
        rollVel += (want - rollVis) * 0.12f - rollVel * 0.35f; rollVis += rollVel;
        // throttle for flame/sound
        pitchVis = (float) (mv.length());
        rotorAngle += pitchVis * 30f; // wheel spin reuse
        burnerO = burner; burner += ((afterburner() ? 1 : 0) - burner) * 0.22f;
    }
    /** 0..1 engine power for visuals */
    public float power() {
        if (getControllingPassenger() != null && isControlledByLocalInstance()) return afterburner() ? 1 : (float) Mth.clamp(inThrottle, 0, 1);
        return !flag(F_ENGINE) ? 0 : afterburner() ? 1 : getControllingPassenger() != null ? syncedThrottle() : Math.max(0.3f, syncedThrottle());
    }
    public boolean afterburner() {
        if (getControllingPassenger() != null && isControlledByLocalInstance() && level().isClientSide) return (inFlags & IN_BOOST) != 0 && flag(F_ENGINE) && enginePower() > 0;
        return flag(F_AB) && flag(F_ENGINE);
    }
    private float burner, burnerO;
    /** 0..1 how far the burner flame is out (client) */
    public float burnerVis(float pt) { return Mth.lerp(pt, burnerO, burner); }
}
