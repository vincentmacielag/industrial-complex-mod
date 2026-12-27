/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.business.Business;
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
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class SonobuoyEntity extends Entity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(SonobuoyEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> FACTION = SynchedEntityData.defineId(SonobuoyEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> CONTACTS = SynchedEntityData.defineId(SonobuoyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DEPLOYED = SynchedEntityData.defineId(SonobuoyEntity.class, EntityDataSerializers.BOOLEAN);

    public static final int MAX_LIFE = 6000;
    public static final int LISTEN_RANGE = 440;
    public static final int SURFACE_LISTEN_RANGE = 240;

    private String company = "";
    private int age;
    private boolean splashed;

    public SonobuoyEntity(EntityType<? extends SonobuoyEntity> type, Level level) {
        super(type, level);
    }

    public void configure(@Nullable UUID owner, String company, String faction) {
        this.company = company == null ? "" : company;
        if (owner != null) entityData.set(OWNER, Optional.of(owner));
        entityData.set(FACTION, faction == null ? "" : faction);
    }

    @Nullable public UUID owner() { return entityData.get(OWNER).orElse(null); }
    public String company() { return company; }
    public String faction() { return entityData.get(FACTION); }
    public int contactCount() { return entityData.get(CONTACTS); }
    public boolean deployed() { return entityData.get(DEPLOYED); }
    public int remainingSeconds() { return Math.max(0, (MAX_LIFE - age) / 20); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(OWNER, Optional.empty()).define(FACTION, "").define(CONTACTS, 0).define(DEPLOYED, false);
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        if (owner() != null) t.putUUID("Owner", owner());
        if (!company.isEmpty()) t.putString("Co", company);
        if (!faction().isEmpty()) t.putString("Fac", faction());
        t.putInt("Age", age);
        t.putBoolean("Dep", deployed());
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) {
        if (t.hasUUID("Owner")) entityData.set(OWNER, Optional.of(t.getUUID("Owner")));
        company = t.getString("Co");
        entityData.set(FACTION, t.getString("Fac"));
        age = Mth.clamp(t.getInt("Age"), 0, MAX_LIFE);
        boolean dep = t.getBoolean("Dep");
        entityData.set(DEPLOYED, dep);
        splashed = dep;
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 320 * 320; }

    /** True if this sonobuoy relays acoustic contacts to the given FleetShip. */
    public boolean isFriendlyTo(ServerLevel lv, FleetShip ship) {
        if (ship == null || ship.isRemoved()) return false;
        return isFriendlyTo(lv, ship.owner(), ship.company(), ship.faction());
    }

    public boolean isFriendlyTo(ServerLevel lv, @Nullable UUID otherOwner, String otherCompany, String otherFaction) {
        UUID o = owner();
        if (o != null && otherOwner != null) {
            if (o.equals(otherOwner)) return true;
            if (!company.isEmpty() && (company.equals(otherCompany) || Business.isMember(company, otherOwner))) return true;
            if (NavyRules.friend(lv.getServer(), o, otherOwner)) return true;
        }
        String f = faction();
        return !f.isEmpty() && f.equals(otherFaction);
    }

    /** Returns all vessels heard by this deployed sonobuoy (submarines up to 440m ignoring thermal layer, surface up to 240m). */
    public List<ShipBase> listen(ServerLevel lv) {
        if (!deployed() || isRemoved()) return List.of();
        List<ShipBase> out = new ArrayList<>();
        AABB box = new AABB(position(), position()).inflate(LISTEN_RANGE, 120, LISTEN_RANGE);
        for (ShipBase sb : lv.getEntitiesOfClass(ShipBase.class, box, x -> !x.isRemoved() && ShipMissiles.afloat(x))) {
            double d = Math.hypot(sb.getX() - getX(), sb.getZ() - getZ());
            boolean isSub = sb instanceof WarShip w && w.cls().isSub();
            if (isSub && d <= LISTEN_RANGE) {
                out.add(sb);
            } else if (!isSub && d <= SURFACE_LISTEN_RANGE) {
                out.add(sb);
            }
        }
        return out;
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) {
            // Subtle water ripple ring while floating
            if (deployed() && tickCount % 16 == 0) {
                level().addParticle(ParticleTypes.BUBBLE_POP, getX() + (random.nextDouble() - 0.5) * 0.4, getY() + 0.05, getZ() + (random.nextDouble() - 0.5) * 0.4, 0, 0.01, 0);
            }
            return;
        }
        ServerLevel lv = (ServerLevel) level();
        if (++age >= MAX_LIFE) {
            NavalWar.fx(lv, ParticleTypes.BUBBLE_POP, getX(), getY() + 0.2, getZ(), 8, 0.3, 0.2, 0.3, 0.02);
            discard();
            return;
        }
        double surf = waterSurface(lv, getX(), getZ());
        if (!Double.isNaN(surf)) {
            if (!splashed && getY() <= surf + 0.4) {
                splashed = true;
                entityData.set(DEPLOYED, true);
                setPos(getX(), surf - 0.25, getZ());
                setDeltaMovement(Vec3.ZERO);
                lv.playSound(null, getX(), surf, getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 1.3f, 1.1f);
                NavalWar.fx(lv, ParticleTypes.SPLASH, getX(), surf + 0.15, getZ(), 14, 0.45, 0.2, 0.45, 0.12);
            } else if (splashed) {
                double bob = Math.sin((tickCount + getId() * 7) * 0.09) * 0.05;
                setPos(getX(), Mth.lerp(0.25, getY(), surf - 0.25 + bob), getZ());
                setDeltaMovement(Vec3.ZERO);
            } else {
                // Falling from helicopter into ocean
                Vec3 v = getDeltaMovement();
                setDeltaMovement(v.x * 0.94, Math.max(-0.65, v.y - 0.04), v.z * 0.94);
                move(MoverType.SELF, getDeltaMovement());
            }
        } else {
            // Dropped over land or out of water: fall gently and self-expire sooner
            Vec3 v = getDeltaMovement();
            if (!onGround()) {
                setDeltaMovement(v.x * 0.9, Math.max(-0.5, v.y - 0.04), v.z * 0.9);
                move(MoverType.SELF, getDeltaMovement());
            } else {
                setDeltaMovement(Vec3.ZERO);
                if (age > 200) discard();
            }
        }
        if (deployed() && tickCount % 20 == 0) {
            int subCount = 0;
            for (ShipBase sb : listen(lv)) {
                if (sb instanceof FleetShip fs && fs.cls().isSub() && !isFriendlyTo(lv, fs)) subCount++;
            }
            if (subCount != contactCount()) entityData.set(CONTACTS, subCount);
        }
    }

    private double waterSurface(ServerLevel lv, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (lv.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return Double.NaN;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(bx, Mth.floor(getY()) + 2, bz);
        for (int i = 0; i < 48 && p.getY() > lv.getMinBuildHeight(); i++) {
            var fs = lv.getFluidState(p);
            if (fs.is(FluidTags.WATER)) {
                int guard = 0;
                while (guard++ < 16 && lv.getFluidState(p.above()).is(FluidTags.WATER)) p.move(0, 1, 0);
                return p.getY() + lv.getFluidState(p).getHeight(lv, p);
            }
            if (lv.getBlockState(p).blocksMotion()) return Double.NaN;
            p.move(0, -1, 0);
        }
        return Double.NaN;
    }

    /** Deployable Sonobuoy item: right-click over water or while flying a NavalHeli to drop a passive ASW listening buoy. */
    public static final class BuoyItem extends Item {
        public BuoyItem(Properties props) { super(props); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (level.isClientSide) return InteractionResultHolder.sidedSuccess(stack, true);
            if (!(level instanceof ServerLevel lv) || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.pass(stack);
            if (sp.getVehicle() instanceof NavalHeli heli) {
                heli.dropSonobuoy(sp);
                return InteractionResultHolder.consume(stack);
            }
            Vec3 look = sp.getLookAngle();
            Vec3 at = sp.getEyePosition().add(look.x * 3.0, -0.4, look.z * 3.0);
            SonobuoyEntity buoy = Naval.SONOBUOY.get().create(lv);
            if (buoy == null) return InteractionResultHolder.fail(stack);
            buoy.moveTo(at.x, at.y, at.z, sp.getYRot(), 0f);
            buoy.setDeltaMovement(look.x * 0.25, -0.1, look.z * 0.25);
            String co = sp.getVehicle() instanceof ShipBase sb ? sb.company() : "";
            buoy.configure(sp.getUUID(), co, "player");
            if (!lv.addFreshEntity(buoy)) return InteractionResultHolder.fail(stack);
            if (!sp.getAbilities().instabuild) stack.shrink(1);
            sp.getCooldowns().addCooldown(this, 20);
            lv.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.0f, 1.15f);
            sp.displayClientMessage(Component.literal("Sonobuoy deployed (440m passive ASW array, 5 min)."), true);
            return InteractionResultHolder.consume(stack);
        }
    }
}
