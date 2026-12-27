/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.crime;

import net.indcomplex.core.ModSounds;
import net.indcomplex.factions.Soldier;
import net.indcomplex.security.SecItems;
import net.indcomplex.security.Wanted;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.*;
import org.joml.Vector3f;

import java.util.*;

/**
 * An armed crook of "The Dust Reckoning" (desert insurgents, faction "dust") or of the crime syndicate ("syndicate").
 * Not a nation soldier and not an Ironclad guard: hitting one never raises an alarm. Fires a hitscan rifle.
 * role: raider (hunts armed players and nation soldiers), toll (checkpoint: takes a toll, peaceful unless provoked or you are armed up close),
 * thief (syndicate: robs a shop and runs).
 */
public class Insurgent extends PathfinderMob {
    public static final EntityDataAccessor<String> FACTION = SynchedEntityData.defineId(Insurgent.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> ROLE = SynchedEntityData.defineId(Insurgent.class, EntityDataSerializers.STRING);
    public static final String DUST = "dust_reckoning", SYNDICATE = "syndicate";
    public static final String TAG = "indc_insurgent";

    public int eventId = -1;            // crime event this crook belongs to (-1 = camp or free)
    public long campCentre;             // camp centre (BlockPos long) when a camp resident
    public int campSlot = -1;
    public boolean aggroAll;            // attacks any player in range
    public long tollPaidUntil;          // game time until a toll payer is left alone
    private final Map<UUID, Long> provoked = new HashMap<>();
    private int shotCd, burst;
    private BlockPos home;

    public Insurgent(EntityType<? extends PathfinderMob> t, Level l) {
        super(t, l);
        xpReward = 6;
        for (EquipmentSlot s : EquipmentSlot.values()) setDropChance(s, 0f);
        addTag(TAG);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.FOLLOW_RANGE, 44)
                .add(Attributes.ARMOR, 4).add(Attributes.KNOCKBACK_RESISTANCE, 0.25).add(Attributes.ATTACK_DAMAGE, 3);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(FACTION, DUST).define(ROLE, "raider");
    }
    public String faction() { return entityData.get(FACTION); }
    public String role() { return entityData.get(ROLE); }
    public boolean isDust() { return DUST.equals(faction()); }

    public void setup(String faction, String role, BlockPos home) {
        entityData.set(FACTION, faction); entityData.set(ROLE, role);
        this.home = home;
        boolean d = DUST.equals(faction);
        String[] first = d ? new String[]{"Khalid", "Sahr", "Dune", "Rasul", "Tamsin", "Orrin", "Zeph", "Hadar", "Kesh", "Sirra"} : new String[]{"Vic", "Tony", "Marco", "Sal", "Nico", "Dante", "Rocco", "Lou", "Gino", "Fritz"};
        String nm = first[random.nextInt(first.length)];
        String title = role.equals("toll") ? (d ? "Dust Toll Keeper" : "Syndicate Collector") : role.equals("thief") ? (d ? "Dust Thief" : "Syndicate Thief") : (d ? "Dust Raider" : "Syndicate Thug");
        setCustomName(Component.literal(nm + " (" + title + ")").withStyle(d ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        setCustomNameVisible(false);
        setItemSlot(EquipmentSlot.MAINHAND, rifle());
        if (home != null) restrictTo(home, role.equals("raider") ? 22 : 10);
    }
    static ItemStack rifle() {
        var it = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.parse("indcomplex:guard_rifle"));
        return it.isPresent() ? new ItemStack(it.get()) : new ItemStack(net.minecraft.world.item.Items.CROSSBOW);
    }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor l, DifficultyInstance d, MobSpawnType t, SpawnGroupData g) {
        SpawnGroupData r = super.finalizeSpawn(l, d, t, g);
        if (getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) setItemSlot(EquipmentSlot.MAINHAND, rifle());
        return r;
    }

    @Override public boolean removeWhenFarAway(double d) { return eventId >= 0; }
    @Override public boolean canPickUpLoot() { return false; }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.PLAYER_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.PLAYER_DEATH; }

    // ------------------------------------------------------------------ targeting
    static boolean armed(Player p) {
        ItemStack s = p.getMainHandItem();
        return s.getItem() instanceof net.indcomplex.defense.GunItem;
    }
    public void provoke(Player p) { provoked.put(p.getUUID(), level().getGameTime() + 2400); }
    boolean angryAt(Player p) { return provoked.getOrDefault(p.getUUID(), 0L) > level().getGameTime(); }

    /** In a fight right now, with anyone or with this player. */
    public boolean fighting(Player p) { return getTarget() != null || angryAt(p); }
    public boolean menace() { return isAlive() && !role().equals("toll") && !getTags().contains("dsrt_f"); }

    boolean shouldAttack(LivingEntity e) {
        if (level().isClientSide || !e.isAlive()) return false;
        if (e instanceof Soldier) return isDust() && !role().equals("toll");          // the insurgents fight nation troops
        if (!(e instanceof Player p) || p.isCreative() || p.isSpectator()) return false;
        if (angryAt(p)) return true;
        if (role().equals("toll")) return armed(p) && distanceToSqr(p) < 12 * 12 && tollPaidUntil < level().getGameTime();
        if (aggroAll && distanceToSqr(p) < 40 * 40) return true;
        if (!isDust() && !aggroAll) return false;                                      // syndicate only fights when robbing or provoked
        double d = distanceToSqr(p);
        return d < 18 * 18 || (armed(p) && d < 34 * 34);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new FireGoal());
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.45, 0.004f));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 10f));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 6, true, false, this::shouldAttack));
    }

    @Override public boolean hurt(DamageSource src, float amt) {
        if (src.getEntity() instanceof Insurgent) return false;
        boolean r = super.hurt(src, amt);
        if (r && src.getEntity() instanceof Player p && !level().isClientSide) {
            provoke(p);
            if (getTarget() == null) setTarget(p);
            for (Insurgent o : level().getEntitiesOfClass(Insurgent.class, getBoundingBox().inflate(22), o -> o != this && o.faction().equals(faction()))) { o.provoke(p); if (o.getTarget() == null) o.setTarget(p); }
        } else if (r && !level().isClientSide && src.getEntity() instanceof LivingEntity le && getTarget() == null) setTarget(le);
        return r;
    }

    @Override public void die(DamageSource src) {
        super.die(src);
        if (level() instanceof ServerLevel sl) {
            if (campCentre != 0L && campSlot >= 0) Camp.died(sl, campCentre, campSlot);
            if (src.getEntity() instanceof ServerPlayer p) Events.killed(sl, this, p);
        }
    }

    @Override protected void dropCustomDeathLoot(ServerLevel l, DamageSource s, boolean recentlyHit) {
        super.dropCustomDeathLoot(l, s, recentlyHit);
        if (random.nextFloat() < 0.65f) spawnAtLocation(SecItems.cash(120 + random.nextInt(380)));
        if (getTags().contains("loaded")) { spawnAtLocation(Jewelry.stolen(Jewelry.GEM.get(), 1)); spawnAtLocation(Jewelry.stolen(Jewelry.WATCH.get(), 1)); }
        else if (!isDust() && role().equals("thief") && random.nextFloat() < 0.5f) spawnAtLocation(Jewelry.stolen(random.nextBoolean() ? Jewelry.RING.get() : Jewelry.WATCH.get(), 1));
    }

    @Override public void aiStep() {
        super.aiStep();
        if (level().isClientSide) return;
        if (tickCount == 5 && eventId >= 0 && !Events.isActive(eventId)) { discard(); return; }
        long gt = level().getGameTime();
        provoked.values().removeIf(v -> v < gt);
        LivingEntity t = getTarget();
        if (t != null && (!t.isAlive() || distanceToSqr(t) > 60 * 60 || (t instanceof Player p && (p.isCreative() || p.isSpectator())))) setTarget(null);
    }

    @Override protected InteractionResult mobInteract(Player p, InteractionHand h) {
        if (level().isClientSide || !(p instanceof ServerPlayer sp) || h != InteractionHand.MAIN_HAND) return InteractionResult.sidedSuccess(level().isClientSide);
        if (role().equals("toll")) {
            long gt = level().getGameTime();
            if (tollPaidUntil > gt) { sp.displayClientMessage(Component.literal("\"You're paid up. Drive on.\"").withStyle(ChatFormatting.GRAY), true); return InteractionResult.CONSUME; }
            if (angryAt(sp)) return InteractionResult.CONSUME;
            if (net.indcomplex.core.Hooks.charge.charge(sp, 200, "Roadside toll")) {
                tollPaidUntil = gt + 6000;
                sp.displayClientMessage(Component.literal("Toll paid ($200). \"Safe travels.\"").withStyle(ChatFormatting.GREEN), true);
            } else sp.displayClientMessage(Component.literal("\"Toll is $200. No money, no road.\"").withStyle(ChatFormatting.RED), true);
        } else {
            sp.displayClientMessage(Component.literal(isDust() ? "\"Keep walking, stranger.\"" : "\"Mind your own business.\"").withStyle(ChatFormatting.GRAY), true);
        }
        return InteractionResult.CONSUME;
    }

    @Override public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putString("Fac", faction()); t.putString("Role", role()); t.putInt("Ev", eventId); t.putLong("Camp", campCentre); t.putInt("Slot", campSlot); t.putBoolean("Aggro", aggroAll);
        if (home != null) t.putLong("Home", home.asLong());
    }
    @Override public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        eventId = t.getInt("Ev"); campCentre = t.getLong("Camp"); campSlot = t.contains("Slot") ? t.getInt("Slot") : -1; aggroAll = t.getBoolean("Aggro");
        home = t.contains("Home") ? BlockPos.of(t.getLong("Home")) : null;
        if (t.contains("Fac")) { entityData.set(FACTION, t.getString("Fac")); entityData.set(ROLE, t.getString("Role")); if (home != null) restrictTo(home, 22); }
        addTag(TAG);
    }

    // ------------------------------------------------------------------ shooting
    void shoot(LivingEntity t) {
        if (!(level() instanceof ServerLevel sl)) return;
        double spread = 1.9 * (t.getDeltaMovement().horizontalDistanceSqr() > 0.01 ? 1.6 : 1.0);
        Vec3 eye = getEyePosition().add(getLookAngle().scale(0.5)).add(0, -0.15, 0);
        Vec3 aim = new Vec3(t.getX(), t.getY() + t.getBbHeight() * 0.62, t.getZ());
        Vec3 dir = aim.subtract(eye).normalize();
        double sp = Math.toRadians(spread);
        dir = dir.add(random.nextGaussian() * sp, random.nextGaussian() * sp * 0.6, random.nextGaussian() * sp).normalize();
        Vec3 end = eye.add(dir.scale(56));
        BlockHitResult bh = sl.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 stop = bh.getType() == HitResult.Type.MISS ? end : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(sl, this, eye, stop, new AABB(eye, stop).inflate(1.0),
                e -> e instanceof LivingEntity le && le != this && le.isAlive() && !(le instanceof Insurgent) && !e.isSpectator());
        if (eh != null) {
            stop = eh.getLocation();
            if (eh.getEntity() instanceof LivingEntity le) { le.hurt(damageSources().mobAttack(this), 4.5f); le.invulnerableTime = 0; }
        }
        double len = stop.distanceTo(eye);
        DustParticleOptions tr = new DustParticleOptions(new Vector3f(1f, 0.88f, 0.45f), 0.7f);
        for (double d = 1.2; d < len; d += 1.4) { Vec3 pt = eye.add(dir.scale(d)); sl.sendParticles(tr, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0); }
        sl.sendParticles(ParticleTypes.FLAME, eye.x + dir.x * .3, eye.y + dir.y * .3, eye.z + dir.z * .3, 2, .03, .03, .03, .01);
        sl.playSound(null, getX(), getY(), getZ(), ModSounds.GUN_RIFLE.get(), SoundSource.HOSTILE, 2.0f, 0.9f + random.nextFloat() * 0.2f);
        swing(InteractionHand.MAIN_HAND);
    }

    private class FireGoal extends Goal {
        int strafe = 1, strafeT, los;
        FireGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { LivingEntity t = getTarget(); return t != null && t.isAlive(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { setAggressive(true); shotCd = 14; burst = 0; }
        @Override public void stop() { setAggressive(false); getNavigation().stop(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() {
            LivingEntity t = getTarget();
            if (t == null) return;
            double d = distanceTo(t);
            boolean see = hasLineOfSight(t);
            los = see ? los + 1 : 0;
            getLookControl().setLookAt(t, 40, 40);
            if (d > 24 || !see) { if (tickCount % 10 == 0 || getNavigation().isDone()) getNavigation().moveTo(t, 1.1); }
            else if (d < 8) { Vec3 away = position().subtract(t.position()).normalize().scale(5).add(position()); getNavigation().moveTo(away.x, away.y, away.z, 1.1); }
            else {
                if (--strafeT <= 0) { strafe = -strafe; strafeT = 18 + random.nextInt(24); }
                Vec3 f = t.position().subtract(position()).normalize();
                Vec3 to = position().add(new Vec3(-f.z, 0, f.x).scale(3 * strafe));
                getNavigation().moveTo(to.x, to.y, to.z, 1.0);
            }
            if (see && los > 14 && d < 42 && --shotCd <= 0) { shoot(t); burst++; shotCd = burst % 3 == 0 ? 26 + random.nextInt(14) : 10; }
        }
    }
}
