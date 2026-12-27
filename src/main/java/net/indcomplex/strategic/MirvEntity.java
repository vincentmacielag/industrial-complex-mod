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
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.factions.Nation;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.WarShip;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

/**
 * Independent hypersonic MIRV Reentry Vehicle (Conventional Heavy Bunker-Buster or Strategic Thermonuclear).
 * Streaks down from high altitude along a steep ballistic glide path with blazing orange/white reentry plasma.
 * For nuclear strikes, ALWAYS calls NukeRebuildData.snapshotAndRegister(...) BEFORE modifying any block!
 */
public class MirvEntity extends Entity {
    private static final EntityDataAccessor<Boolean> NUCLEAR = SynchedEntityData.defineId(MirvEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(MirvEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> WARHEAD_IDX = SynchedEntityData.defineId(MirvEntity.class, EntityDataSerializers.INT);

    private static final DustParticleOptions PLASMA_WHITE = new DustParticleOptions(new Vector3f(1.0f, 0.96f, 0.85f), 2.8f);
    private static final DustParticleOptions PLASMA_ORANGE = new DustParticleOptions(new Vector3f(1.0f, 0.45f, 0.06f), 3.4f);

    private static final int CONV_CRATER_RADIUS = 14;
    private static final double CONV_DAMAGE_RADIUS = 34.0;
    private static final float CONV_MAX_DAMAGE = 1200.0f;

    private static final int NUKE_CRATER_RADIUS = 38;
    private static final int NUKE_SCORCH_RADIUS = 54;
    private static final double NUKE_DAMAGE_RADIUS = 72.0;
    private static final float NUKE_MAX_DAMAGE = 3500.0f;

    private double targetX, targetY, targetZ;
    private UUID launcherUuid;
    private String launcherName = "Unknown";
    private boolean retaliatory;
    private String retaliatingNation = "";
    private int age;
    private boolean detonated;

    public MirvEntity(EntityType<? extends MirvEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** Configures an incoming MIRV spawned from an SLBM at apogee. */
    public void configureLaunch(int variant, boolean nuclear, int warheadIdx, UUID launcherUuid, String launcherName,
                                double originX, double originZ, double tx, double ty, double tz) {
        entityData.set(VARIANT, variant);
        entityData.set(NUCLEAR, nuclear);
        entityData.set(WARHEAD_IDX, warheadIdx);
        this.launcherUuid = launcherUuid;
        this.launcherName = launcherName == null ? "Unknown" : launcherName;
        this.targetX = tx;
        this.targetY = ty;
        this.targetZ = tz;
        this.retaliatory = false;

        // Place RV high above & slightly uprange along launch-to-target vector for dramatic ~3s hypersonic reentry
        double dx = tx - originX;
        double dz = tz - originZ;
        double len = Math.hypot(dx, dz);
        double ux = len > 1.0 ? dx / len : 0.0;
        double uz = len > 1.0 ? dz / len : 1.0;

        // Small lateral offset per warhead index so simultaneous MIRVs fan out visually in the sky
        double spreadAngle = (warheadIdx - 1) * 1.1;
        double startX = tx - ux * 155.0 + Math.cos(spreadAngle) * (warheadIdx - 1) * 9.0;
        double startZ = tz - uz * 155.0 + Math.sin(spreadAngle) * (warheadIdx - 1) * 9.0;
        double startY = Math.max(ty + 240.0, 340.0) + (warheadIdx - 1) * 18.0;

        setPos(startX, startY, startZ);
        aimAtTarget(6.4);
        yRotO = getYRot();
        xRotO = getXRot();
    }

    /** Configures an ultra-rare AI nation retaliatory nuclear reentry vehicle. */
    public void configureRetaliation(double tx, double ty, double tz, String nationName) {
        entityData.set(VARIANT, SlbmEntity.VARIANT_BULAVA);
        entityData.set(NUCLEAR, true);
        entityData.set(WARHEAD_IDX, 1);
        this.launcherUuid = null;
        this.launcherName = nationName;
        this.retaliatory = true;
        this.retaliatingNation = nationName == null ? "Rival Nuclear Power" : nationName;
        this.targetX = tx;
        this.targetY = ty;
        this.targetZ = tz;

        setPos(tx - 160.0, Math.max(ty + 250.0, 350.0), tz - 120.0);
        aimAtTarget(6.0);
        yRotO = getYRot();
        xRotO = getXRot();
    }

    public boolean isNuclear() { return entityData.get(NUCLEAR); }
    public int variant() { return entityData.get(VARIANT); }
    public int warheadIndex() { return entityData.get(WARHEAD_IDX); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(NUCLEAR, false)
                .define(VARIANT, SlbmEntity.VARIANT_TRIDENT)
                .define(WARHEAD_IDX, 1);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
        t.putBoolean("Nuclear", isNuclear());
        t.putInt("Variant", variant());
        t.putInt("WIdx", warheadIndex());
        t.putDouble("Tx", targetX);
        t.putDouble("Ty", targetY);
        t.putDouble("Tz", targetZ);
        if (launcherUuid != null) t.putUUID("Launcher", launcherUuid);
        t.putString("LauncherName", launcherName);
        t.putBoolean("Retal", retaliatory);
        t.putString("RetalNat", retaliatingNation);
        t.putInt("Age", age);
        t.putBoolean("Det", detonated);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        entityData.set(NUCLEAR, t.getBoolean("Nuclear"));
        entityData.set(VARIANT, t.getInt("Variant"));
        entityData.set(WARHEAD_IDX, t.getInt("WIdx"));
        targetX = t.getDouble("Tx");
        targetY = t.getDouble("Ty");
        targetZ = t.getDouble("Tz");
        if (t.hasUUID("Launcher")) launcherUuid = t.getUUID("Launcher");
        launcherName = t.getString("LauncherName");
        retaliatory = t.getBoolean("Retal");
        retaliatingNation = t.getString("RetalNat");
        age = t.getInt("Age");
        detonated = t.getBoolean("Det");
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double distSqr) { return distSqr < 2400.0 * 2400.0; }

    private void aimAtTarget(double speed) {
        Vec3 to = new Vec3(targetX - getX(), targetY - getY(), targetZ - getZ());
        double len = to.length();
        Vec3 vel = len > 1e-4 ? to.scale(speed / len) : new Vec3(0, -speed, 0);
        setDeltaMovement(vel);
        if (vel.horizontalDistanceSqr() > 1e-6) {
            setYRot((float) (Mth.atan2(-vel.x, vel.z) * Mth.RAD_TO_DEG));
        }
        setXRot((float) (Mth.atan2(-vel.y, Math.max(1e-4, vel.horizontalDistance())) * Mth.RAD_TO_DEG));
    }

    @Override
    public void tick() {
        super.tick();
        age++;

        if (level().isClientSide) {
            spawnClientPlasma();
            setPos(getX() + getDeltaMovement().x, getY() + getDeltaMovement().y, getZ() + getDeltaMovement().z);
            return;
        }

        if (!(level() instanceof ServerLevel sl) || detonated) return;

        // Keep impact area chunks loaded during reentry
        if (age % 5 == 1) {
            ChunkGate.loadBriefly(sl, new BlockPos(Mth.floor(targetX), Mth.floor(targetY), Mth.floor(targetZ)));
            ChunkGate.loadBriefly(sl, blockPosition());
        }

        // Refine exact surface height once chunk is loaded
        if (ChunkGate.hasBlock(sl, Mth.floor(targetX), Mth.floor(targetZ))) {
            int liveY = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(targetX), Mth.floor(targetZ));
            targetY = Math.max(sl.getMinBuildHeight() + 8, liveY);
        }

        double speed = isNuclear() ? 6.8 : 6.4;
        aimAtTarget(speed);
        Vec3 pos = position();
        Vec3 vel = getDeltaMovement();
        Vec3 next = pos.add(vel);

        // Blazing hypersonic plasma streak visible across the sky
        sendFar(sl, PLASMA_WHITE, pos.x, pos.y, pos.z, 4, 0.35, 0.35, 0.35, 0.01);
        sendFar(sl, PLASMA_ORANGE, pos.x - vel.x * 0.4, pos.y - vel.y * 0.4, pos.z - vel.z * 0.4, 6, 0.65, 0.65, 0.65, 0.02);
        sendFar(sl, ParticleTypes.FLAME, pos.x - vel.x * 0.2, pos.y - vel.y * 0.2, pos.z - vel.z * 0.2, 8, 0.4, 0.4, 0.4, 0.05);
        sendFar(sl, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, pos.x - vel.x * 0.8, pos.y - vel.y * 0.8, pos.z - vel.z * 0.8, 3, 0.8, 0.8, 0.8, 0.02);

        double distToTarget = pos.distanceTo(new Vec3(targetX, targetY, targetZ));
        boolean solidHit = ChunkGate.hasBlock(sl, Mth.floor(next.x), Mth.floor(next.z))
                && next.y <= sl.getMaxBuildHeight() - 1
                && next.y >= sl.getMinBuildHeight() + 2
                && !sl.getBlockState(BlockPos.containing(next)).isAir()
                && !sl.getBlockState(BlockPos.containing(next)).liquid();

        if (distToTarget <= speed + 2.0 || next.y <= targetY + 1.0 || solidHit || age > 160) {
            BlockPos impactPos = new BlockPos(Mth.floor(targetX), Mth.clamp(Mth.floor(targetY), sl.getMinBuildHeight() + 6, sl.getMaxBuildHeight() - 8), Mth.floor(targetZ));
            detonate(sl, impactPos);
            return;
        }

        setPos(next.x, next.y, next.z);
    }

    private void detonate(ServerLevel sl, BlockPos impactPos) {
        detonated = true;
        if (isNuclear()) {
            detonateNuclear(sl, impactPos);
        } else {
            detonateConventional(sl, impactPos);
        }
        discard();
    }

    // ------------------------------------------------------------------ Conventional Heavy Bunker-Buster MIRV
    private void detonateConventional(ServerLevel sl, BlockPos center) {
        ensureChunks(sl, center, CONV_CRATER_RADIUS + 4);

        boolean protectedZone = false;
        try {
            protectedZone = Hooks.protectedArea.is(sl, center);
        } catch (Exception ignored) {}

        if (!protectedZone) {
            int r = CONV_CRATER_RADIUS;
            int rSq = r * r;
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            int minY = Math.max(sl.getMinBuildHeight() + 2, center.getY() - r);
            int maxY = Math.min(sl.getMaxBuildHeight() - 2, center.getY() + r);

            for (int y = maxY; y >= minY; y--) {
                int dy = y - center.getY();
                int dySq = dy * dy;
                int maxH = (int) Math.floor(Math.sqrt(Math.max(0, rSq - dySq)));
                for (int dx = -maxH; dx <= maxH; dx++) {
                    int maxDz = (int) Math.floor(Math.sqrt(Math.max(0, rSq - dySq - dx * dx)));
                    for (int dz = -maxDz; dz <= maxDz; dz++) {
                        int dSq = dx * dx + dySq + dz * dz;
                        mp.set(center.getX() + dx, y, center.getZ() + dz);
                        BlockState st = sl.getBlockState(mp);
                        if (st.isAir()) continue;
                        if (st.getDestroySpeed(sl, mp) < 0f) continue;

                        if (dSq <= (r - 2) * (r - 2)) {
                            sl.setBlock(mp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        } else if (sl.random.nextFloat() < 0.72f) {
                            sl.setBlock(mp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        } else if (st.is(BlockTags.LEAVES) || st.is(BlockTags.FLOWERS)) {
                            sl.setBlock(mp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        } else if (sl.random.nextFloat() < 0.25f) {
                            sl.setBlock(mp, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
            // Scatter fiery debris on crater bottom
            for (int i = 0; i < 24; i++) {
                int ox = sl.random.nextInt(r * 2 + 1) - r;
                int oz = sl.random.nextInt(r * 2 + 1) - r;
                if (ox * ox + oz * oz > rSq) continue;
                int sy = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, center.getX() + ox, center.getZ() + oz);
                BlockPos fp = new BlockPos(center.getX() + ox, sy, center.getZ() + oz);
                if (sl.getBlockState(fp).isAir() && sl.getBlockState(fp.below()).isSolid()) {
                    sl.setBlock(fp, Blocks.FIRE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }

        // Heavy shockwave damage to entities, vehicles & warships within 24 blocks
        dealBlastDamage(sl, center, CONV_DAMAGE_RADIUS, CONV_MAX_DAMAGE, false);

        // Shockwave particles + big explosion sound
        double cx = center.getX() + 0.5, cy = center.getY() + 1.0, cz = center.getZ() + 0.5;
        sendFar(sl, ParticleTypes.EXPLOSION_EMITTER, cx, cy + 2.0, cz, 8, 6.0, 4.0, 6.0, 0.0);
        sendFar(sl, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, cx, cy + 4.0, cz, 45, 7.0, 6.0, 7.0, 0.08);
        sendFar(sl, ParticleTypes.FLAME, cx, cy + 2.0, cz, 50, 8.0, 4.0, 8.0, 0.2);
        sendFar(sl, ParticleTypes.POOF, cx, cy + 1.0, cz, 40, 10.0, 2.0, 10.0, 0.25);
        sl.playSound(null, cx, cy, cz, ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 10.0f, 0.72f);

        StrategicDiplomacy.onConventionalImpact(sl, center, launcherUuid, launcherName);
    }

    // ------------------------------------------------------------------ Strategic Thermonuclear MIRV
    private void detonateNuclear(ServerLevel sl, BlockPos center) {
        ensureChunks(sl, center, NUKE_SCORCH_RADIUS + 4);

        String nationId = StrategicDiplomacy.resolveNationAt(sl, center);
        Nation struckNat = nationId == null ? null : Nation.get(nationId);
        String nationLabel = struckNat != null ? struckNat.name() : "";

        // FIRST AND MANDATORY: Snapshot every block & BlockEntity inside 54-block radius BEFORE modifying any block!
        NukeRebuildData.snapshotAndRegister(sl, center, NUKE_SCORCH_RADIUS, nationLabel, launcherName);

        int rCrater = NUKE_CRATER_RADIUS;
        int rScorch = NUKE_SCORCH_RADIUS;
        int rCraterSq = rCrater * rCrater;
        int rScorchSq = rScorch * rScorch;

        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int minY = Math.max(sl.getMinBuildHeight() + 2, center.getY() - rScorch);
        int maxY = Math.min(sl.getMaxBuildHeight() - 2, center.getY() + rScorch);

        // Vaporize 38-block sphere & scorch/char 38..54 block outer ring
        for (int y = maxY; y >= minY; y--) {
            int dy = y - center.getY();
            int dySq = dy * dy;
            int maxHorizSq = rScorchSq - dySq;
            if (maxHorizSq < 0) continue;
            int maxHoriz = (int) Math.floor(Math.sqrt(maxHorizSq));

            for (int dx = -maxHoriz; dx <= maxHoriz; dx++) {
                int remSq = maxHorizSq - dx * dx;
                int maxDz = (int) Math.floor(Math.sqrt(remSq));
                for (int dz = -maxDz; dz <= maxDz; dz++) {
                    int dSq = dx * dx + dySq + dz * dz;
                    mp.set(center.getX() + dx, y, center.getZ() + dz);
                    BlockState st = sl.getBlockState(mp);
                    if (st.isAir()) continue;
                    // Never break bedrock or unbreakable blocks
                    if (st.getDestroySpeed(sl, mp) < 0f) continue;

                    if (dSq <= rCraterSq) {
                        // Glassed/molten floor at the very bottom shell of the vaporized crater
                        if (dSq >= (rCrater - 2) * (rCrater - 2) && dy < -6 && !st.liquid()) {
                            float roll = sl.random.nextFloat();
                            BlockState floor = roll < 0.45f ? Blocks.BLACKSTONE.defaultBlockState()
                                    : roll < 0.72f ? Blocks.BASALT.defaultBlockState()
                                    : roll < 0.88f ? Blocks.MAGMA_BLOCK.defaultBlockState()
                                    : Blocks.OBSIDIAN.defaultBlockState();
                            sl.setBlock(mp, floor, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        } else {
                            sl.setBlock(mp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        }
                    } else {
                        // Outer scorched ring (38..54 blocks): clear foliage/wood/glass/snow and char terrain
                        if (st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS) || st.is(BlockTags.FLOWERS)
                                || st.is(BlockTags.SAPLINGS) || st.is(BlockTags.CROPS) || st.is(BlockTags.SNOW)
                                || st.is(Blocks.TALL_GRASS) || st.is(Blocks.SHORT_GRASS) || st.is(Blocks.FERN)
                                || st.is(Blocks.VINE) || st.is(Blocks.GLASS) || st.is(Blocks.GLASS_PANE)
                                || st.is(Blocks.ICE) || st.is(Blocks.PACKED_ICE)) {
                            sl.setBlock(mp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        } else if (!st.liquid()) {
                            float scorchProb = 1.0f - (float) (Math.sqrt(dSq) - rCrater) / (rScorch - rCrater);
                            if (sl.random.nextFloat() < scorchProb * 0.85f) {
                                BlockState charred;
                                if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT) || st.is(Blocks.PODZOL) || st.is(Blocks.MYCELIUM)) {
                                    charred = sl.random.nextFloat() < 0.55f ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.BASALT.defaultBlockState();
                                } else if (st.is(Blocks.SAND) || st.is(Blocks.RED_SAND)) {
                                    charred = Blocks.BLACKSTONE.defaultBlockState();
                                } else {
                                    charred = sl.random.nextFloat() < 0.6f ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState();
                                }
                                sl.setBlock(mp, charred, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                            }
                        }
                    }
                }
            }
        }

        // Ignite scattered firestorms across the scorched rim
        for (int i = 0; i < 90; i++) {
            double ang = sl.random.nextDouble() * Math.PI * 2.0;
            double dist = 12.0 + sl.random.nextDouble() * (rScorch - 14.0);
            int fx = center.getX() + (int) Math.round(Math.cos(ang) * dist);
            int fz = center.getZ() + (int) Math.round(Math.sin(ang) * dist);
            int fy = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, fx, fz);
            BlockPos fp = new BlockPos(fx, fy, fz);
            if (sl.getBlockState(fp).isAir() && sl.getBlockState(fp.below()).isSolid()) {
                sl.setBlock(fp, Blocks.FIRE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }

        // Lethal blast damage across 65 blocks
        dealBlastDamage(sl, center, NUKE_DAMAGE_RADIUS, NUKE_MAX_DAMAGE, true);

        // Spawn persistent 30-second towering animated Mushroom Cloud
        NukeRebuildData.spawnCloud(sl, center);

        // Immediate detonation flash & roar
        double cx = center.getX() + 0.5, cy = center.getY() + 2.0, cz = center.getZ() + 0.5;
        sendFar(sl, ParticleTypes.FLASH, cx, cy + 16.0, cz, 4, 8.0, 8.0, 8.0, 0.0);
        sendFar(sl, ParticleTypes.EXPLOSION_EMITTER, cx, cy + 10.0, cz, 12, 16.0, 12.0, 16.0, 0.0);
        sl.playSound(null, cx, cy, cz, ModSounds.EXPLOSION_BIG.get(), SoundSource.WEATHER, 16.0f, 0.45f);
        sl.playSound(null, cx, cy, cz, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 16.0f, 0.5f);

        if (retaliatory) {
            Component msg = Component.literal("[RETALIATORY STRIKE IMPACT] " + retaliatingNation
                    + " thermonuclear warhead detonated at (" + center.getX() + ", " + center.getZ()
                    + "). Automatic 1-hour area reconstruction scheduled.")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
            for (ServerPlayer sp : sl.getServer().getPlayerList().getPlayers()) sp.sendSystemMessage(msg);
        } else {
            StrategicDiplomacy.onNuclearImpact(sl, center, launcherUuid, launcherName);
        }
    }

    private void dealBlastDamage(ServerLevel sl, BlockPos center, double radius, float maxDmg, boolean nuclear) {
        Vec3 c = Vec3.atCenterOf(center);
        double shipSearch = radius + 65.0;
        AABB box = new AABB(c.x - shipSearch, c.y - radius - 20.0, c.z - shipSearch, c.x + shipSearch, c.y + radius + 25.0, c.z + shipSearch);
        ServerPlayer shooter = launcherUuid == null ? null : sl.getServer().getPlayerList().getPlayer(launcherUuid);
        DamageSource src = sl.damageSources().explosion(this, shooter);

        List<Entity> hits = sl.getEntities(this, box, e -> !e.isRemoved() && e.isAlive());
        for (Entity e : hits) {
            double d = e.position().distanceTo(c);
            double effDist = e instanceof WarShip ws ? Math.max(0.0, Math.hypot(e.getX() - c.x, e.getZ() - c.z) - ws.cls().len * 0.45) : d;
            if (effDist > radius) continue;
            double falloff = Math.max(0.25, 1.0 - (effDist / radius));
            float dmg = (float) (maxDmg * falloff + (nuclear ? 250.0 * falloff : 120.0 * falloff));

            if (e instanceof FleetShip fs) {
                fs.takeHitAt(dmg, c, "player", launcherUuid);
            } else if (e instanceof WarShip ws) {
                ws.takeShellHit(dmg, "player", launcherUuid);
            } else if (e instanceof VehicleBase vb) {
                vb.hurt(src, dmg);
            } else if (e instanceof LivingEntity le) {
                float livingDmg = (float) (maxDmg * falloff * falloff + (nuclear ? 60.0 * falloff : 30.0 * falloff));
                le.hurt(src, livingDmg);
                Vec3 push = e.position().subtract(c);
                double pl = Math.max(0.5, push.length());
                le.push((push.x / pl) * (nuclear ? 3.5 : 1.8) * falloff, (nuclear ? 1.8 : 0.9) * falloff, (push.z / pl) * (nuclear ? 3.5 : 1.8) * falloff);
                if (nuclear && le.isAlive()) {
                    le.addEffect(new MobEffectInstance(MobEffects.WITHER, 240, 1));
                    le.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0));
                }
            }
        }
    }

    private static void ensureChunks(ServerLevel sl, BlockPos center, int radius) {
        for (int bx = center.getX() - radius; bx <= center.getX() + radius + 16; bx += 16) {
            for (int bz = center.getZ() - radius; bz <= center.getZ() + radius + 16; bz += 16) {
                ChunkGate.loadBriefly(sl, new BlockPos(bx, center.getY(), bz));
            }
        }
    }

    private void spawnClientPlasma() {
        Vec3 v = getDeltaMovement();
        Vec3 dir = v.lengthSqr() > 1e-6 ? v.normalize() : new Vec3(0, -1, 0);
        for (int i = 0; i < 4; i++) {
            double back = i * 0.85;
            level().addParticle(i == 0 ? ParticleTypes.END_ROD : ParticleTypes.FLAME, true,
                    getX() - dir.x * back, getY() - dir.y * back, getZ() - dir.z * back,
                    0, 0, 0);
        }
        level().addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true,
                getX() - dir.x * 2.5, getY() - dir.y * 2.5, getZ() - dir.z * 2.5, 0, 0.02, 0);
    }

    private static void sendFar(ServerLevel sl, ParticleOptions p, double x, double y, double z,
                                int count, double dx, double dy, double dz, double speed) {
        for (ServerPlayer sp : sl.players()) {
            if (sp.distanceToSqr(x, y, z) <= 640.0 * 640.0) {
                sl.sendParticles(sp, p, true, x, y, z, count, dx, dy, dz, speed);
            }
        }
    }
}
