/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SlbmEntity extends Entity {
    public static final int VARIANT_TRIDENT = 0;
    public static final int VARIANT_BULAVA = 1;

    private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(SlbmEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> NUCLEAR = SynchedEntityData.defineId(SlbmEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> IGNITED = SynchedEntityData.defineId(SlbmEntity.class, EntityDataSerializers.BOOLEAN);

    private static final DustParticleOptions PLUME_ORANGE = new DustParticleOptions(new Vector3f(1.0f, 0.55f, 0.12f), 3.2f);
    private static final DustParticleOptions PLUME_SMOKE = new DustParticleOptions(new Vector3f(0.86f, 0.86f, 0.88f), 3.6f);

    private static final double APOGEE_Y = 368.0;

    private UUID launcherUuid;
    private String launcherName = "Unknown";
    private final List<int[]> targets = new ArrayList<>();
    private double launchX, launchY, launchZ;
    private double aimDirX = 0.0, aimDirZ = 1.0;
    private int age;
    private boolean separated;

    public SlbmEntity(EntityType<? extends SlbmEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void configure(int variant, boolean nuclear, UUID launcherUuid, String launcherName, Vec3 startPos, List<int[]> mirvTargets) {
        entityData.set(VARIANT, variant);
        entityData.set(NUCLEAR, nuclear);
        entityData.set(IGNITED, false);
        this.launcherUuid = launcherUuid;
        this.launcherName = launcherName == null ? "Unknown" : launcherName;
        this.targets.clear();
        for (int[] t : mirvTargets) this.targets.add(new int[]{t[0], t[1]});
        this.launchX = startPos.x;
        this.launchY = startPos.y;
        this.launchZ = startPos.z;

        // Compute horizontal direction toward centroid of MIRV targets
        double sumX = 0, sumZ = 0;
        for (int[] t : targets) {
            sumX += t[0] - startPos.x;
            sumZ += t[1] - startPos.z;
        }
        double len = Math.hypot(sumX, sumZ);
        if (len > 1.0) {
            aimDirX = sumX / len;
            aimDirZ = sumZ / len;
        } else {
            aimDirX = 0.0;
            aimDirZ = 1.0;
        }

        setPos(startPos.x, startPos.y, startPos.z);
        faceVector(new Vec3(0.0, 0.85, 0.0));
        yRotO = getYRot();
        xRotO = getXRot();
    }

    public int variant() { return entityData.get(VARIANT); }
    public boolean isNuclear() { return entityData.get(NUCLEAR); }
    public boolean isIgnited() { return entityData.get(IGNITED); }

    public double cepMeters() {
        return variant() == VARIANT_TRIDENT ? 4.0 : 14.0;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(VARIANT, VARIANT_TRIDENT)
                .define(NUCLEAR, false)
                .define(IGNITED, false);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
        t.putInt("Variant", variant());
        t.putBoolean("Nuclear", isNuclear());
        t.putBoolean("Ignited", isIgnited());
        if (launcherUuid != null) t.putUUID("Launcher", launcherUuid);
        t.putString("LauncherName", launcherName);
        t.putDouble("Lx", launchX);
        t.putDouble("Ly", launchY);
        t.putDouble("Lz", launchZ);
        t.putDouble("Ax", aimDirX);
        t.putDouble("Az", aimDirZ);
        t.putInt("Age", age);
        t.putBoolean("Sep", separated);
        ListTag tl = new ListTag();
        for (int[] p : targets) tl.add(new IntArrayTag(new int[]{p[0], p[1]}));
        t.put("Targets", tl);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        entityData.set(VARIANT, t.getInt("Variant"));
        entityData.set(NUCLEAR, t.getBoolean("Nuclear"));
        entityData.set(IGNITED, t.getBoolean("Ignited"));
        if (t.hasUUID("Launcher")) launcherUuid = t.getUUID("Launcher");
        launcherName = t.getString("LauncherName");
        launchX = t.getDouble("Lx");
        launchY = t.getDouble("Ly");
        launchZ = t.getDouble("Lz");
        aimDirX = t.getDouble("Ax");
        aimDirZ = t.getDouble("Az");
        age = t.getInt("Age");
        separated = t.getBoolean("Sep");
        targets.clear();
        ListTag tl = t.getList("Targets", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < tl.size(); i++) {
            int[] arr = tl.getIntArray(i);
            if (arr.length >= 2) targets.add(new int[]{arr[0], arr[1]});
        }
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double distSqr) { return distSqr < 2400.0 * 2400.0; }

    private void faceVector(Vec3 v) {
        setDeltaMovement(v);
        if (v.horizontalDistanceSqr() > 1e-6) {
            setYRot((float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG));
        }
        setXRot((float) (Mth.atan2(-v.y, Math.max(1e-4, v.horizontalDistance())) * Mth.RAD_TO_DEG));
    }

    @Override
    public void tick() {
        super.tick();
        age++;

        if (level().isClientSide) {
            spawnClientTrail();
            setPos(getX() + getDeltaMovement().x, getY() + getDeltaMovement().y, getZ() + getDeltaMovement().z);
            return;
        }

        if (!(level() instanceof ServerLevel sl) || separated) return;

        // Keep launch/flight chunk loaded while boosting
        if (age % 10 == 1) {
            ChunkGate.loadBriefly(sl, blockPosition());
        }

        boolean inWaterNow = sl.getFluidState(blockPosition()).is(FluidTags.WATER)
                || sl.getFluidState(blockPosition().above()).is(FluidTags.WATER);

        if (!isIgnited()) {
            // Underwater cold-launch breach phase: gas generator pushes SLBM straight up through ocean
            Vec3 vel = new Vec3(0.0, 0.95, 0.0);
            faceVector(vel);
            setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);

            sendFar(sl, ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() - 1.0, getZ(), 14, 1.2, 1.2, 1.2, 0.15);
            sendFar(sl, ParticleTypes.SPLASH, getX(), getY() + 0.5, getZ(), 24, 2.0, 0.8, 2.0, 0.35);
            sendFar(sl, ParticleTypes.CLOUD, getX(), getY(), getZ(), 6, 1.4, 0.8, 1.4, 0.08);
            if (age == 1) {
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 5.0f, 0.6f);
            }

            // Ignite booster once missile clears the water surface (or after 12 ticks if surfaced)
            if (!inWaterNow && age >= 6) {
                entityData.set(IGNITED, true);
                sl.playSound(null, getX(), getY(), getZ(), ModSounds.ROCKET_LAUNCH.get(), SoundSource.NEUTRAL, 10.0f, 0.72f);
                sl.playSound(null, getX(), getY(), getZ(), ModSounds.MISSILE_LAUNCH.get(), SoundSource.NEUTRAL, 8.0f, 0.65f);
                sendFar(sl, ParticleTypes.EXPLOSION_EMITTER, getX(), getY() - 2.0, getZ(), 2, 1.2, 0.6, 1.2, 0.0);
                sendFar(sl, ParticleTypes.SPLASH, getX(), getY() - 2.0, getZ(), 45, 3.8, 1.2, 3.8, 0.55);
            }
            return;
        }

        // Powered boost phase: smooth ballistic pitchover accelerating smoothly up to APOGEE_Y (368+)
        int boostTicks = Math.max(1, age - 6);
        double progress = Mth.clamp((getY() - launchY) / Math.max(60.0, APOGEE_Y - launchY), 0.0, 1.0);
        double speed = Mth.lerp(Math.min(1.0, boostTicks / 45.0), 1.4, 4.6);

        // Smooth gravity-turn pitchover: vertical at liftoff, curving toward target heading as altitude climbs
        double horizWeight = Math.min(0.68, progress * progress * 0.75);
        double vertWeight = Math.sqrt(Math.max(0.05, 1.0 - horizWeight * horizWeight));

        Vec3 vel = new Vec3(aimDirX * horizWeight * speed, vertWeight * speed, aimDirZ * horizWeight * speed);
        faceVector(vel);
        setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);

        // Towering long-distance flame + smoke exhaust plume
        Vec3 tail = position().subtract(vel.normalize().scale(3.4));
        sendFar(sl, ParticleTypes.FLAME, tail.x, tail.y, tail.z, 10, 0.55, 0.55, 0.55, 0.08);
        sendFar(sl, PLUME_ORANGE, tail.x, tail.y, tail.z, 6, 0.85, 0.85, 0.85, 0.02);
        sendFar(sl, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, tail.x, tail.y - 1.5, tail.z, 5, 1.1, 1.1, 1.1, 0.04);
        if (age % 2 == 0) {
            sendFar(sl, PLUME_SMOKE, tail.x, tail.y - 2.5, tail.z, 4, 1.6, 1.6, 1.6, 0.01);
        }
        if (age % 18 == 0) {
            sl.playSound(null, getX(), getY(), getZ(), ModSounds.ROCKET_LAUNCH.get(), SoundSource.NEUTRAL, 6.0f, 0.85f);
        }

        // Pre-warm target chunks briefly just before apogee separation
        if (getY() >= APOGEE_Y - 55.0 && age % 12 == 0) {
            for (int[] t : targets) {
                ChunkGate.loadBriefly(sl, new BlockPos(t[0], 80, t[1]));
            }
        }

        // Stage separation & MIRV bus deployment at apogee
        if (getY() >= APOGEE_Y || age >= 145) {
            deployMirvs(sl);
        }
    }

    private void deployMirvs(ServerLevel sl) {
        separated = true;
        sendFar(sl, ParticleTypes.FLASH, getX(), getY(), getZ(), 2, 0.5, 0.5, 0.5, 0.0);
        sendFar(sl, ParticleTypes.EXPLOSION_EMITTER, getX(), getY(), getZ(), 1, 0.5, 0.5, 0.5, 0.0);
        sendFar(sl, ParticleTypes.END_ROD, getX(), getY(), getZ(), 24, 2.5, 2.5, 2.5, 0.25);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.NEUTRAL, 8.0f, 0.7f);

        double cep = cepMeters();
        int idx = 1;
        for (int[] t : targets) {
            // Apply realistic CEP circular scatter (4m Trident II, 14m Bulava)
            double angle = sl.random.nextDouble() * Math.PI * 2.0;
            double dist = sl.random.nextDouble() * cep;
            double tx = t[0] + 0.5 + Math.cos(angle) * dist;
            double tz = t[1] + 0.5 + Math.sin(angle) * dist;

            ChunkGate.loadBriefly(sl, new BlockPos(Mth.floor(tx), 80, Mth.floor(tz)));
            int groundY = ChunkGate.height(sl, Heightmap.Types.WORLD_SURFACE_WG, Mth.floor(tx), Mth.floor(tz));

            MirvEntity rv = StrategicModule.MIRV.get().create(sl);
            if (rv != null) {
                rv.configureLaunch(
                        variant(),
                        isNuclear(),
                        idx,
                        launcherUuid,
                        launcherName,
                        launchX, launchZ,
                        tx, groundY, tz);
                sl.addFreshEntity(rv);
            }
            idx++;
        }

        if (launcherUuid != null) {
            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(launcherUuid);
            if (sp != null) {
                String mode = isNuclear() ? "THERMONUCLEAR" : "CONVENTIONAL";
                sp.sendSystemMessage(Component.literal("[SLBM TELEMETRY] Apogee reached (Y=" + (int) getY() + "). MIRV bus separated: "
                        + targets.size() + "x " + mode + " reentry vehicle(s) inbound to assigned coordinates.")
                        .withStyle(isNuclear() ? ChatFormatting.RED : ChatFormatting.AQUA));
            }
        }

        discard();
    }

    private void spawnClientTrail() {
        Vec3 v = getDeltaMovement();
        Vec3 dir = v.lengthSqr() > 1e-6 ? v.normalize() : new Vec3(0, 1, 0);
        if (!isIgnited()) {
            for (int i = 0; i < 4; i++) {
                level().addParticle(ParticleTypes.BUBBLE_POP, true,
                        getX() + (random.nextDouble() - 0.5) * 1.4,
                        getY() - 1.0,
                        getZ() + (random.nextDouble() - 0.5) * 1.4,
                        0, 0.08, 0);
            }
        } else {
            Vec3 tail = position().subtract(dir.scale(3.0));
            for (int i = 0; i < 3; i++) {
                level().addParticle(ParticleTypes.FLAME, true,
                        tail.x + (random.nextDouble() - 0.5) * 0.6,
                        tail.y + (random.nextDouble() - 0.5) * 0.6,
                        tail.z + (random.nextDouble() - 0.5) * 0.6,
                        -dir.x * 0.2, -dir.y * 0.2, -dir.z * 0.2);
                level().addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true,
                        tail.x - dir.x * (1.2 + i * 0.8),
                        tail.y - dir.y * (1.2 + i * 0.8),
                        tail.z - dir.z * (1.2 + i * 0.8),
                        0, 0.02, 0);
            }
        }
    }

    private static void sendFar(ServerLevel sl, ParticleOptions p, double x, double y, double z,
                                int count, double dx, double dy, double dz, double speed) {
        for (ServerPlayer sp : sl.players()) {
            if (sp.distanceToSqr(x, y, z) <= 800.0 * 800.0) {
                sl.sendParticles(sp, p, true, x, y, z, count, dx, dy, dz, speed);
            }
        }
    }
}
