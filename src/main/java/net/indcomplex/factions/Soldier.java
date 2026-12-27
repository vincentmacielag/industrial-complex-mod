/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/** A nation's soldier / officer (quartermaster) / merchant. One humanoid entity, three looks. */
public class Soldier extends PathfinderMob {
    public static final EntityDataAccessor<String> NATION = SynchedEntityData.defineId(Soldier.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> ROLE = SynchedEntityData.defineId(Soldier.class, EntityDataSerializers.STRING);

    BlockPos home = BlockPos.ZERO;
    final List<BlockPos> route = new ArrayList<>();
    int routeIdx;
    int life = -1;
    int shotCd;
    String shop = "";

    public Soldier(EntityType<? extends Soldier> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCanPickUpLoot(false);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.FOLLOW_RANGE, 34)
                .add(Attributes.ARMOR, 6).add(Attributes.ATTACK_DAMAGE, 2).add(Attributes.KNOCKBACK_RESISTANCE, 0.3);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(NATION, "ostrand").define(ROLE, "trooper");
    }
    public String nation() { return entityData.get(NATION); }
    public String role() { return entityData.get(ROLE); }
    public boolean armed() { String r = role(); return r.equals("marine") || r.equals("trooper") || r.equals("guard") || r.equals("patrol"); }
    public boolean raider() { return getTags().contains("indc_raider"); }
    public Nation nationInfo() { return Nation.get(nation()); }

    /** role: trooper, guard, patrol, officer, merchant */
    public BlockPos post() { return home; }
    public boolean stallTrader(String nation) { return role().equals("merchant") && shop.isEmpty() && nation().equals(nation); }
    public void movePost(BlockPos p) { home = p; restrictTo(p, 1); teleportTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5); }

    public void setup(String nation, String role, BlockPos home, List<BlockPos> route, int life) {
        entityData.set(NATION, nation); entityData.set(ROLE, role);
        this.home = home; this.life = life;
        if (route != null) { this.route.clear(); this.route.addAll(route); }
        Nation n = Nation.get(nation);
        if (n != null) {
            String nm = n.names()[random.nextInt(n.names().length)];
            String rank = switch (role) { case "officer" -> "Quartermaster"; case "merchant" -> "Trader"; case "guard" -> "Guard"; case "patrol" -> "Sgt."; case "marine" -> "Marine"; default -> "Pvt."; };
            setCustomName(Component.literal(rank + " " + nm).withStyle(n.color()));
        }
        if (role.equals("officer")) getAttribute(Attributes.MAX_HEALTH).setBaseValue(50);
        setHealth(getMaxHealth());
        if (role.equals("guard") || role.equals("officer") || role.equals("merchant")) restrictTo(home, role.equals("guard") ? 6 : 4);
        equipDoctrineWeapon();
    }

    /** Equips armed soldiers with their country/alliance's authentic real-world service firearm. */
    private void equipDoctrineWeapon() {
        if (!armed()) return;
        if (!getMainHandItem().isEmpty()) return;
        var gt = FactionDoctrine.soldierWeapon(nation(), role(), Math.abs(getUUID().hashCode()));
        var reg = net.indcomplex.defense.DefItems.GUNS.get(gt);
        if (reg != null) {
            setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(reg.get()));
            setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0f);
        }
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new RifleGoal());
        goalSelector.addGoal(3, new RouteGoal());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.55));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 8, true, false, this::shouldAttack));
    }

    boolean shouldAttack(LivingEntity e) {
        if (!armed() || level().isClientSide) return false;
        if (getTags().contains("indc_ally")) return e.getTags().contains("indc_raider");
        if (raider()) return net.indcomplex.war.War.raiderTarget(this, e);
        if (e instanceof Soldier s) return s.armed() && !s.nation().equals(nation()) && Factions.atWar(nation(), s.nation());
        if (e instanceof ServerPlayer p) return Factions.hostileTo(this, p);
        return false;
    }

    @Override public boolean isAlliedTo(Entity other) {
        return other instanceof Soldier s && s.nation().equals(nation()) && sameSide(s) || super.isAlliedTo(other);
    }

    private boolean sameSide(Soldier s) { return s.getTags().contains("indc_ally") == getTags().contains("indc_ally"); }

    @Override public boolean hurt(DamageSource src, float amt) {
        Entity at = src.getEntity();
        if (at instanceof Soldier s && s.nation().equals(nation()) && sameSide(s)) return false;
        boolean r = super.hurt(src, amt);
        if (r && at instanceof LivingEntity le && !level().isClientSide && le.isAlive()) {
            if (armed()) setTarget(le);
            for (Soldier o : level().getEntitiesOfClass(Soldier.class, getBoundingBox().inflate(26), o -> o != this && o.armed() && o.nation().equals(nation()) && o.getTarget() == null && net.indcomplex.underworld.Gang.of(o).equals(net.indcomplex.underworld.Gang.of(this))))   // crimeguards: a gang gunman raises no real soldiers
                o.setTarget(le);
            if (at instanceof ServerPlayer sp && !raider() && !net.indcomplex.underworld.Gang.is(this)) Factions.attacked(sp, this);
        }
        return r;
    }

    @Override public void die(DamageSource src) {
        super.die(src);
        if (!level().isClientSide && src.getEntity() instanceof ServerPlayer sp && !raider() && !net.indcomplex.underworld.Gang.is(this)) Factions.killed(sp, this);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResult.sidedSuccess(level().isClientSide);
        String r = role();
        if (raider()) return InteractionResult.PASS;
        if (r.equals("officer")) { Factions.openDiplomacy(sp, nation()); return InteractionResult.CONSUME; }
        if (r.equals("merchant")) { if (!shop.isEmpty()) Factions.openShop(sp, nation(), shop); else Factions.openMarket(sp, nation()); return InteractionResult.CONSUME; }
        Nation n = nationInfo();
        String[] lines = {"Move along, citizen.", "State your business.", "Keep your weapon holstered.", "Quartermaster is in the HQ."};
        if (n != null) sp.sendSystemMessage(Component.literal("<" + getCustomName().getString() + "> " + lines[random.nextInt(lines.length)]).withStyle(n.color()));
        return InteractionResult.CONSUME;
    }

    @Override public void tick() {
        super.tick();
        if (shotCd > 0) shotCd--;
        if (!level().isClientSide && life > 0 && --life == 0) discard();
    }

    // ------------------------------------------------------------------------------ goals
    private final class RifleGoal extends Goal {
        private int seen;
        RifleGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { LivingEntity t = getTarget(); return armed() && t != null && t.isAlive(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { setAggressive(true); seen = 0; }
        @Override public void stop() { setAggressive(false); getNavigation().stop(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() {
            LivingEntity t = getTarget();
            if (t == null) return;
            double d = distanceTo(t);
            boolean los = getSensing().hasLineOfSight(t);
            getLookControl().setLookAt(t, 40, 40);
            if (los) seen++; else seen = 0;
            if (los && d < 24 && d > 9) getNavigation().stop();
            else if (los && d <= 9) { getNavigation().stop(); }
            else getNavigation().moveTo(t, 1.05);
            if (los && d < 36 && shotCd <= 0 && seen > 6) { shoot(t); shotCd = 16 + random.nextInt(14); }
            if (!los && d > 48) setTarget(null);
        }
    }

    private final class RouteGoal extends Goal {
        RouteGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() { return !route.isEmpty() && getTarget() == null; }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { go(); }
        private BlockPos wp() { return route.get(routeIdx % route.size()); }
        private void go() {
            BlockPos w = wp();
            Vec3 to = new Vec3(w.getX() + 0.5 - getX(), 0, w.getZ() + 0.5 - getZ());
            double len = to.length();
            Vec3 step = len > 22 ? to.scale(22 / len) : to;
            int x = (int) Math.floor(getX() + step.x), z = (int) Math.floor(getZ() + step.z);
            int y = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            getNavigation().moveTo(x + 0.5, y, z + 0.5, 0.85);
        }
        @Override public void tick() {
            BlockPos w = wp();
            double dx = w.getX() + 0.5 - getX(), dz = w.getZ() + 0.5 - getZ();
            if (dx * dx + dz * dz < 25) { routeIdx = (routeIdx + 1) % route.size(); go(); }
            else if (getNavigation().isDone() || tickCount % 60 == 0) go();
        }
    }

    // ------------------------------------------------------------------------------ shooting
    void shoot(LivingEntity t) {
        if (!(level() instanceof ServerLevel sl)) return;
        Vec3 look = getViewVector(1f);
        Vec3 side = new Vec3(-look.z, 0, look.x).normalize();
        Vec3 from = getEyePosition().add(look.scale(0.7)).add(side.scale(-0.25)).add(0, -0.3, 0);
        Vec3 aim = t.getEyePosition().subtract(0, t.getBbHeight() * 0.3, 0);
        double dist = from.distanceTo(aim);
        double sig = (0.018 + dist * 0.0011) * (raider() ? 1.7 : 1.0);
        Vec3 dir = aim.subtract(from).normalize().add(random.nextGaussian() * sig, random.nextGaussian() * sig, random.nextGaussian() * sig).normalize();
        Vec3 end = from.add(dir.scale(dist + 3));
        HitResult bh = sl.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 stop = bh.getType() == HitResult.Type.MISS ? end : bh.getLocation();
        AABB box = new AABB(from, stop).inflate(1.0);
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(sl, this, from, stop, box, e -> e.isPickable() && !e.isSpectator() && e != this && !(e instanceof Soldier so && so.nation().equals(nation())));
        boolean hit = false;
        if (eh != null) {
            stop = eh.getLocation();
            hit = eh.getEntity().hurt(net.indcomplex.core.DamageTypes.bullet(sl, this, this), FactionConfig.SOLDIER_DAMAGE_X10.get() / 10f);
        }
        DustParticleOptions tracer = new DustParticleOptions(new Vector3f(1f, 0.86f, 0.35f), 0.55f);
        Vec3 seg = stop.subtract(from);
        int n = (int) Math.max(2, seg.length() / 0.8);
        for (int i = 1; i < n; i++) { Vec3 p = from.add(seg.scale((double) i / n)); sl.sendParticles(tracer, p.x, p.y, p.z, 1, 0, 0, 0, 0); }
        sl.sendParticles(ParticleTypes.SMALL_FLAME, from.x, from.y, from.z, 3, 0.03, 0.03, 0.03, 0.01);
        sl.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 2, 0.04, 0.04, 0.04, 0.005);
        sl.sendParticles(hit ? ParticleTypes.CRIT : ParticleTypes.POOF, stop.x, stop.y, stop.z, hit ? 5 : 2, 0.1, 0.1, 0.1, 0.05);
        sl.playSound(null, getX(), getY(), getZ(), ModSounds.GUN_RIFLE.get(), SoundSource.HOSTILE, 1.4f, 0.95f + random.nextFloat() * 0.12f);
        swing(InteractionHand.MAIN_HAND);
    }

    // ------------------------------------------------------------------------------ save
    @Override public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putString("Shop", shop); t.putString("Nation", nation()); t.putString("Role", role()); t.putLong("Home", home.asLong()); t.putInt("Life", life); t.putInt("RouteIdx", routeIdx);
        int[] r = new int[route.size() * 3];
        for (int i = 0; i < route.size(); i++) { r[i * 3] = route.get(i).getX(); r[i * 3 + 1] = route.get(i).getY(); r[i * 3 + 2] = route.get(i).getZ(); }
        t.put("Route", new IntArrayTag(r));
    }
    @Override public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(NATION, t.getString("Nation").isEmpty() ? "ostrand" : t.getString("Nation")); entityData.set(ROLE, t.getString("Role").isEmpty() ? "trooper" : t.getString("Role"));
        shop = t.getString("Shop"); home = BlockPos.of(t.getLong("Home")); life = t.getInt("Life"); routeIdx = t.getInt("RouteIdx");
        route.clear(); int[] r = t.getIntArray("Route");
        for (int i = 0; i + 2 < r.length; i += 3) route.add(new BlockPos(r[i], r[i + 1], r[i + 2]));
        if (role().equals("guard") || role().equals("officer") || role().equals("merchant")) restrictTo(home, role().equals("guard") ? 6 : 4);
        equipDoctrineWeapon();
    }
    @Override public boolean removeWhenFarAway(double d) { return false; }
}
