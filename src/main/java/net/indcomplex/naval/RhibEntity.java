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
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

public class RhibEntity extends ShipBase {
    public static final int MAX_SUPPLIES = 10;
    private UUID parentShip;
    private int repairSupplies;
    private int fireCooldown;
    private int shotsSinceAmmo;

    public float recoil, prevRecoil;
    public float gunYaw, gunPitch, prevGunYaw, prevGunPitch;

    public RhibEntity(EntityType<? extends RhibEntity> type, Level level) { super(type, level); }

    public UUID parentShip() { return parentShip; }
    public void setParentShip(UUID id) { this.parentShip = id; }
    public int supplies() { return repairSupplies; }
    public int addSupplies(int n) { int a = Math.min(n, MAX_SUPPLIES - repairSupplies); repairSupplies += a; return a; }
    public int takeSupplies() { int n = repairSupplies; repairSupplies = 0; return n; }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (parentShip != null) t.putUUID("ParentShip", parentShip);
        t.putInt("Supplies", repairSupplies);
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        parentShip = t.hasUUID("ParentShip") ? t.getUUID("ParentShip") : null;
        repairSupplies = Mth.clamp(t.getInt("Supplies"), 0, MAX_SUPPLIES);
    }

    @Override public float maxHealth() { return 75f; }
    @Override public double maxSpeed() { return 0.85; }
    @Override public double accel() { return 0.038; }
    @Override public double turnRate() { return 5.2; }
    @Override protected double draft() { return 0.35; }
    @Override public int maxSeats() { return 6; }
    @Override protected double halfLength() { return 3.2; }
    @Override public float hornPitch() { return 1.5f; }
    @Override public Item shipItem() { return Naval.PATROL_BOAT_ITEM.get(); }
    @Override protected int wreckPlates() { return 3; }
    @Override protected Component getTypeName() { return Component.translatableWithFallback("entity.indcomplex.rhib", "RHIB"); }

    /** 6 seats: 0 helmsman (console), 1 bow gunner, 2-5 troop benches along port/starboard tubes. */
    @Override protected Vec3 seatOffset(int i) {
        return switch (i) {
            case 0 -> new Vec3(0.0, 0.95, -0.55);
            case 1 -> new Vec3(0.0, 1.0, 1.85);
            case 2 -> new Vec3(0.75, 0.9, 0.65);
            case 3 -> new Vec3(-0.75, 0.9, 0.65);
            case 4 -> new Vec3(0.75, 0.9, -1.45);
            default -> new Vec3(-0.75, 0.9, -1.45);
        };
    }

    public boolean isGunner(Entity e) { return getPassengers().indexOf(e) == 1; }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (!level().isClientSide && hand == InteractionHand.MAIN_HAND && player.isSecondaryUseActive() && level() instanceof ServerLevel lv) {
            if (!NavyRules.allowed(this, player)) return InteractionResult.CONSUME;
            // Sneak + right-click near parent FleetShip -> hoist back onto davit!
            if (parentShip != null && lv.getEntity(parentShip) instanceof FleetShip fs && !fs.sinking() && fs.distanceTo(this) < fs.cls().len * 0.6 + 24.0) {
                String msg = fs.ops.hangar.recoverRhib(player instanceof ServerPlayer sp ? sp : null);
                player.displayClientMessage(Component.literal(msg), true);
                return InteractionResult.CONSUME;
            }
            // Sneak + right-click near ANY friendly FleetShip while carrying repair supplies -> deliver!
            if (repairSupplies > 0) {
                for (FleetShip fs : lv.getEntitiesOfClass(FleetShip.class, getBoundingBox().inflate(24))) {
                    if (!fs.sinking() && NavyRules.mayUse(fs, player)) {
                        int moved = fs.ops.dc.addSupplies(repairSupplies);
                        repairSupplies -= moved;
                        player.displayClientMessage(Component.literal(moved > 0
                                ? "Delivered " + moved + " repair kits to " + fs.getName().getString() + "."
                                : "That ship's repair locker is already full."), true);
                        return InteractionResult.CONSUME;
                    }
                }
            }
        }
        return super.interact(player, hand);
    }

    // ---------------------------------------------------------------- bow pintle gun
    public Vec3 muzzle() {
        double yr = -getYRot() * Mth.DEG_TO_RAD;
        return position().add(new Vec3(0, 1.5, 2.55).yRot((float) yr));
    }

    public void fire(ServerPlayer gunner) {
        if (!ShipOps.on() || fireCooldown > 0 || !isGunner(gunner) || !(level() instanceof ServerLevel sl)) return;
        Item ammo = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", "rifle_ammo")).orElse(null);
        if (ammo != null && !gunner.getAbilities().instabuild) {
            if (shotsSinceAmmo <= 0) {
                int slot = -1;
                for (int i = 0; i < gunner.getInventory().getContainerSize(); i++)
                    if (gunner.getInventory().getItem(i).is(ammo)) { slot = i; break; }
                if (slot < 0) {
                    gunner.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.no_ammo", "Out of rifle ammo"), true);
                    fireCooldown = 10;
                    return;
                }
                gunner.getInventory().getItem(slot).shrink(1);
                shotsSinceAmmo = 4;
            }
            shotsSinceAmmo--;
        }
        fireCooldown = 3;
        Vec3 dir = gunner.getLookAngle();
        Vec3 from = muzzle().add(dir.scale(0.9));
        Vec3 to = from.add(dir.scale(96));
        BlockHitResult bh = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, gunner));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(gunner, from, end, new AABB(from, end).inflate(1.0),
                e -> e.isPickable() && !e.isSpectator() && e != this && !hasPassenger(e) && e != gunner, 96 * 96);
        if (eh != null) {
            end = eh.getLocation();
            Entity t = eh.getEntity();
            if (!(t instanceof Player pl) || NavyRules.fair(sl.getServer(), gunner.getUUID(), pl.getUUID()).isEmpty()) {
                DamageSource src = sl.damageSources().playerAttack(gunner);
                t.hurt(src, net.indcomplex.core.Dmg.gun(5.5f, true));
                if (t instanceof LivingEntity le) le.invulnerableTime = 0;
                sl.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 4, 0.1, 0.1, 0.1, 0.1);
            }
        }
        double len = end.subtract(from).length();
        Vec3 step = end.subtract(from).normalize();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(1f, 0.8f, 0.25f), 0.6f);
        for (double d = 1.0; d < len; d += 1.6) {
            Vec3 p = from.add(step.scale(d));
            sl.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        sl.playSound(null, from.x, from.y, from.z, ModSounds.GUN_RIFLE.get(), SoundSource.NEUTRAL, 1.1f, 1.25f);
        level().broadcastEntityEvent(this, (byte) 9);
    }

    @Override public void handleEntityEvent(byte id) { if (id == 9) recoil = 1f; else super.handleEntityEvent(id); }

    @Override public void tick() {
        if (fireCooldown > 0) fireCooldown--;
        super.tick();
        if (level().isClientSide || !(level() instanceof ServerLevel lv)) return;
        // Utility: pick up floating cargo/items & rescue life raft survivors when occupied
        if (tickCount % 10 == 0 && !getPassengers().isEmpty()) {
            Player driver = getFirstPassenger() instanceof Player p ? p : null;
            if (driver != null) {
                for (ItemEntity ie : lv.getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(4.2, 2.0, 4.2))) {
                    if (ie.isRemoved() || ie.hasPickUpDelay()) continue;
                    if (driver.getInventory().add(ie.getItem().copy())) {
                        ie.discard();
                        lv.playSound(null, getX(), getY(), getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 1.2f);
                    }
                }
            }
            // Pick up players from nearby life rafts
            if (getPassengers().size() < maxSeats()) {
                for (LifeRaftEntity raft : lv.getEntitiesOfClass(LifeRaftEntity.class, getBoundingBox().inflate(5.0, 2.5, 5.0))) {
                    for (Entity occ : List.copyOf(raft.getPassengers())) {
                        if (occ instanceof Player pl && (owner() == null || NavyRules.friend(lv.getServer(), owner(), pl.getUUID()))) {
                            pl.stopRiding();
                            pl.startRiding(this);
                            pl.displayClientMessage(Component.literal("Picked up from life raft by RHIB!"), true);
                            break;
                        }
                    }
                }
            }
            // Deliver repair supplies automatically when pulling right alongside another friendly damaged FleetShip
            if (repairSupplies > 0 && driver != null) {
                for (FleetShip fs : lv.getEntitiesOfClass(FleetShip.class, getBoundingBox().inflate(10.0))) {
                    if (fs.getUUID().equals(parentShip) || fs.sinking() || !NavyRules.mayUse(fs, driver)) continue;
                    int moved = fs.ops.dc.addSupplies(repairSupplies);
                    if (moved > 0) {
                        repairSupplies -= moved;
                        driver.displayClientMessage(Component.literal("Transferred " + moved + " repair kits to friendly ship."), true);
                        break;
                    }
                }
            }
        }
    }

    @Override protected void clientTick() {
        super.clientTick();
        prevRecoil = recoil; recoil = Math.max(0, recoil - 0.18f);
        prevGunYaw = gunYaw; prevGunPitch = gunPitch;
        Entity g = getPassengers().size() > 1 ? getPassengers().get(1) : null;
        if (g != null) {
            gunYaw = Mth.wrapDegrees(g.getYRot() - getYRot());
            gunPitch = Mth.clamp(g.getXRot(), -25f, 40f);
        } else { gunYaw *= 0.9f; gunPitch *= 0.9f; }
        float d = gunYaw - prevGunYaw;
        if (d > 180) prevGunYaw += 360; else if (d < -180) prevGunYaw -= 360;
    }
}
