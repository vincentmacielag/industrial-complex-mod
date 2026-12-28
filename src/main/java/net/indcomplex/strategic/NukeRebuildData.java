/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import net.indcomplex.aviation.CivilPlane;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.ModSounds;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.WarShip;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Clearable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Overworld SavedData ("indcomplex_nuke_rebuild") that:
 * 1) Snapshots every modified non-air block, BlockEntity NBT, and destroyed display aircraft BEFORE destruction.
 * 2) Runs progressive expanding nuclear blast waves (up to 190-block scorch / 165-block full airport obliteration) at 20 TPS.
 * 3) Automatically rebuilds each nuclear blast zone after 1 real-time hour (72,000 ticks) bottom-to-top.
 * 4) Drives delayed thunder acoustics & light crater smolder while the client renders the 65-second 3D mushroom cloud.
 * 5) Tracks global nuclear escalation & rare retaliatory strike timers persistently across restarts.
 */
public final class NukeRebuildData extends SavedData {
    public static final String DATA_ID = "indcomplex_nuke_rebuild";
    public static final long REBUILD_DELAY_TICKS = 72_000L;       // Exact 1 real-time hour at 20 TPS
    public static final int BLOCKS_PER_TICK = 400;
    public static final int MAX_BLOCKS_PER_TICK = 2400;
    public static final int CLOUD_DURATION_TICKS = 1300;          // 65 seconds of colossal 3D mushroom cloud
    public static final long RETALIATION_COOLDOWN_TICKS = 144_000L; // Max 1 AI nuclear retaliation per 2 real hours

    public static final int CRATER_RADIUS = 56;
    public static final int OBLITERATE_RADIUS = 165;              // 330m diameter — wipes out an entire international airport
    public static final int SCORCH_RADIUS = 190;                  // 380m outer thermal/glass-shatter perimeter
    public static final double DAMAGE_RADIUS = 200.0;
    public static final float MAX_DAMAGE = 4500.0f;

    public static final class StrikeRecord {
        public int id;
        public BlockPos center;
        public int radius;
        public long struckAtTick;
        public long rebuildAtTick;
        public String nation;
        public String launchedBy;
        public boolean rebuilding;
        public int restoredIndex;
        public final List<BlockState> palette = new ArrayList<>();
        public long[] positions = new long[0];
        public int[] stateIndices = new int[0];
        public final Map<Long, CompoundTag> blockEntities = new HashMap<>();
        /** Saved airport display planes / landmark entities vaporized by the blast, respawned on rebuild. */
        public final List<CompoundTag> savedEntities = new ArrayList<>();

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("id", id);
            t.putInt("cx", center.getX());
            t.putInt("cy", center.getY());
            t.putInt("cz", center.getZ());
            t.putInt("r", radius);
            t.putLong("struck", struckAtTick);
            t.putLong("rebuild", rebuildAtTick);
            t.putString("nation", nation == null ? "" : nation);
            t.putString("by", launchedBy == null ? "" : launchedBy);
            t.putBoolean("rebuilding", rebuilding);
            t.putInt("idx", restoredIndex);

            ListTag pal = new ListTag();
            for (BlockState bs : palette) pal.add(NbtUtils.writeBlockState(bs));
            t.put("pal", pal);
            t.putLongArray("pos", positions);
            t.putIntArray("st", stateIndices);

            ListTag bes = new ListTag();
            for (Map.Entry<Long, CompoundTag> e : blockEntities.entrySet()) {
                CompoundTag entry = new CompoundTag();
                entry.putLong("p", e.getKey());
                entry.put("nbt", e.getValue().copy());
                bes.add(entry);
            }
            t.put("bes", bes);

            if (!savedEntities.isEmpty()) {
                ListTag ents = new ListTag();
                for (CompoundTag et : savedEntities) ents.add(et.copy());
                t.put("ents", ents);
            }
            return t;
        }

        public static StrikeRecord load(CompoundTag t) {
            StrikeRecord r = new StrikeRecord();
            r.id = t.getInt("id");
            r.center = new BlockPos(t.getInt("cx"), t.getInt("cy"), t.getInt("cz"));
            r.radius = t.getInt("r");
            r.struckAtTick = t.getLong("struck");
            r.rebuildAtTick = t.getLong("rebuild");
            r.nation = t.getString("nation");
            r.launchedBy = t.getString("by");
            r.rebuilding = t.getBoolean("rebuilding");
            r.restoredIndex = t.getInt("idx");

            var lookup = BuiltInRegistries.BLOCK.asLookup();
            ListTag pal = t.getList("pal", Tag.TAG_COMPOUND);
            for (int i = 0; i < pal.size(); i++) {
                r.palette.add(NbtUtils.readBlockState(lookup, pal.getCompound(i)));
            }
            r.positions = t.getLongArray("pos");
            r.stateIndices = t.getIntArray("st");

            ListTag bes = t.getList("bes", Tag.TAG_COMPOUND);
            for (int i = 0; i < bes.size(); i++) {
                CompoundTag entry = bes.getCompound(i);
                r.blockEntities.put(entry.getLong("p"), entry.getCompound("nbt").copy());
            }
            ListTag ents = t.getList("ents", Tag.TAG_COMPOUND);
            for (int i = 0; i < ents.size(); i++) {
                r.savedEntities.add(ents.getCompound(i).copy());
            }
            return r;
        }
    }

    public static final class PendingRetaliation {
        public String nation = "";
        public String nationName = "";
        public UUID targetPlayerUuid;
        public String targetPlayerName = "";
        public int targetX, targetZ;
        public long launchAtTick;
        public boolean warnedOneMin;
        public boolean warnedTenSec;

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("nation", nation);
            t.putString("nname", nationName);
            if (targetPlayerUuid != null) t.putUUID("uuid", targetPlayerUuid);
            t.putString("pname", targetPlayerName);
            t.putInt("tx", targetX);
            t.putInt("tz", targetZ);
            t.putLong("at", launchAtTick);
            t.putBoolean("w1", warnedOneMin);
            t.putBoolean("w2", warnedTenSec);
            return t;
        }

        public static PendingRetaliation load(CompoundTag t) {
            PendingRetaliation p = new PendingRetaliation();
            p.nation = t.getString("nation");
            p.nationName = t.getString("nname");
            if (t.hasUUID("uuid")) p.targetPlayerUuid = t.getUUID("uuid");
            p.targetPlayerName = t.getString("pname");
            p.targetX = t.getInt("tx");
            p.targetZ = t.getInt("tz");
            p.launchAtTick = t.getLong("at");
            p.warnedOneMin = t.getBoolean("w1");
            p.warnedTenSec = t.getBoolean("w2");
            return p;
        }
    }

    private static final class ActiveCloud {
        final BlockPos center;
        int age;

        ActiveCloud(BlockPos center) {
            this.center = center;
        }
    }

    /** Progressive expanding physical nuclear shockwave (~2.7s) synced to the 3D visual Mach-stem wave. */
    private static final class ActiveWave {
        final ServerLevel level;
        final StrikeRecord rec;
        final UUID launcherUuid;
        final double centerX, centerY, centerZ;
        final Map<BlockState, Integer> paletteMap = new LinkedHashMap<>();
        final List<Long> posList = new ArrayList<>(65536);
        final List<Integer> idxList = new ArrayList<>(65536);
        final Set<Integer> damagedEntities = new HashSet<>();
        double currentR = 0.0;
        boolean flushed = false;

        ActiveWave(ServerLevel level, StrikeRecord rec, UUID launcherUuid) {
            this.level = level;
            this.rec = rec;
            this.launcherUuid = launcherUuid;
            this.centerX = rec.center.getX() + 0.5;
            this.centerY = rec.center.getY() + 0.5;
            this.centerZ = rec.center.getZ() + 0.5;
        }

        void flushToRecord() {
            if (posList.isEmpty()) return;
            int oldLen = rec.positions.length;
            int addLen = posList.size();
            long[] newPos = new long[oldLen + addLen];
            int[] newIdx = new int[oldLen + addLen];
            if (oldLen > 0) {
                System.arraycopy(rec.positions, 0, newPos, 0, oldLen);
                System.arraycopy(rec.stateIndices, 0, newIdx, 0, oldLen);
            }
            for (int i = 0; i < addLen; i++) {
                newPos[oldLen + i] = posList.get(i);
                newIdx[oldLen + i] = idxList.get(i);
            }
            rec.positions = newPos;
            rec.stateIndices = newIdx;
            posList.clear();
            idxList.clear();
            flushed = true;
        }
    }

    public int nextId = 1;
    public final List<StrikeRecord> records = new ArrayList<>();
    public boolean nuclearTabooBroken;
    public long lastRetaliationTick = -RETALIATION_COOLDOWN_TICKS;
    public PendingRetaliation pendingRetaliation;

    /** Runtime-only animated mushroom clouds & expanding shockwaves. */
    private static final List<ActiveCloud> CLOUDS = new ArrayList<>();
    private static final List<ActiveWave> WAVES = new ArrayList<>();

    public static NukeRebuildData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(NukeRebuildData::new, NukeRebuildData::load, null),
                DATA_ID);
    }

    public static NukeRebuildData get(MinecraftServer server) {
        return get(server.overworld());
    }

    public static NukeRebuildData load(CompoundTag t, HolderLookup.Provider reg) {
        NukeRebuildData d = new NukeRebuildData();
        d.nextId = Math.max(1, t.getInt("nextId"));
        d.nuclearTabooBroken = t.getBoolean("taboo");
        if (t.contains("lastRetal")) d.lastRetaliationTick = t.getLong("lastRetal");
        if (t.contains("pendingRetal", Tag.TAG_COMPOUND)) {
            d.pendingRetaliation = PendingRetaliation.load(t.getCompound("pendingRetal"));
        }
        ListTag recs = t.getList("records", Tag.TAG_COMPOUND);
        for (int i = 0; i < recs.size(); i++) {
            d.records.add(StrikeRecord.load(recs.getCompound(i)));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        // Ensure any in-flight progressive blast wave flushes its already-snapshotted blocks before disk save
        for (ActiveWave w : WAVES) w.flushToRecord();
        t.putInt("nextId", nextId);
        t.putBoolean("taboo", nuclearTabooBroken);
        t.putLong("lastRetal", lastRetaliationTick);
        if (pendingRetaliation != null) t.put("pendingRetal", pendingRetaliation.save());
        ListTag recs = new ListTag();
        for (StrikeRecord r : records) recs.add(r.save());
        t.put("records", recs);
        return t;
    }

    /**
     * MUST be called BEFORE a nuclear blast edits any blocks!
     * Captures every non-air (including water/fluid) block inside the sphere in bottom-to-top order,
     * preserving BlockStates and BlockEntity NBT for full automatic reconstruction after 1 real-time hour.
     */
    public static StrikeRecord snapshotAndRegister(ServerLevel sl, BlockPos center, int radius) {
        return snapshotAndRegister(sl, center, radius, "", "Unknown");
    }

    public static StrikeRecord snapshotAndRegister(ServerLevel sl, BlockPos center, int radius, String nation, String launchedBy) {
        ServerLevel ow = sl.getServer().overworld();
        NukeRebuildData data = get(ow);

        // Ensure chunks covering the blast radius are loaded before reading
        for (int bx = center.getX() - radius; bx <= center.getX() + radius + 16; bx += 16) {
            for (int bz = center.getZ() - radius; bz <= center.getZ() + radius + 16; bz += 16) {
                ChunkGate.loadBriefly(sl, new BlockPos(bx, center.getY(), bz));
            }
        }

        StrikeRecord rec = new StrikeRecord();
        rec.id = data.nextId++;
        rec.center = center.immutable();
        rec.radius = radius;
        rec.struckAtTick = ow.getGameTime();
        rec.rebuildAtTick = rec.struckAtTick + REBUILD_DELAY_TICKS;
        rec.nation = nation == null ? "" : nation;
        rec.launchedBy = launchedBy == null ? "Unknown" : launchedBy;

        Map<BlockState, Integer> paletteMap = new LinkedHashMap<>();
        int minY = Math.max(sl.getMinBuildHeight() + 1, center.getY() - radius);
        int maxY = Math.min(sl.getMaxBuildHeight() - 1, center.getY() + radius);
        int rSq = radius * radius;

        // Pre-size lists roughly (hemisphere + ground)
        List<Long> posList = new ArrayList<>(32768);
        List<Integer> idxList = new ArrayList<>(32768);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        // Bottom-to-top iteration so restoration places floors/supports before gravity blocks & doors
        for (int y = minY; y <= maxY; y++) {
            int dy = y - center.getY();
            int dySq = dy * dy;
            int maxHorizSq = rSq - dySq;
            if (maxHorizSq < 0) continue;
            int maxHoriz = (int) Math.floor(Math.sqrt(maxHorizSq));
            for (int dx = -maxHoriz; dx <= maxHoriz; dx++) {
                int remSq = maxHorizSq - dx * dx;
                int maxDz = (int) Math.floor(Math.sqrt(remSq));
                for (int dz = -maxDz; dz <= maxDz; dz++) {
                    cursor.set(center.getX() + dx, y, center.getZ() + dz);
                    BlockState state = sl.getBlockState(cursor);
                    if (state.isAir()) continue;
                    // Skip indestructible bedrock (nuclear blast never modifies it)
                    if (state.getDestroySpeed(sl, cursor) < 0f) continue;

                    Integer palIdx = paletteMap.get(state);
                    if (palIdx == null) {
                        palIdx = rec.palette.size();
                        rec.palette.add(state);
                        paletteMap.put(state, palIdx);
                    }
                    long packed = cursor.asLong();
                    posList.add(packed);
                    idxList.add(palIdx);

                    if (state.hasBlockEntity()) {
                        BlockEntity be = sl.getBlockEntity(cursor);
                        if (be != null) {
                            rec.blockEntities.put(packed, be.saveWithFullMetadata(sl.registryAccess()));
                        }
                    }
                }
            }
        }

        rec.positions = new long[posList.size()];
        rec.stateIndices = new int[idxList.size()];
        for (int i = 0; i < posList.size(); i++) {
            rec.positions[i] = posList.get(i);
            rec.stateIndices[i] = idxList.get(i);
        }

        data.records.add(rec);
        data.setDirty();
        return rec;
    }

    /**
     * Launches a full airport-wiping progressive thermonuclear blast wave at {@code center}.
     * Vaporizes ground zero (r=0..42) immediately inside the white thermal flash, then expands
     * outward ring-by-ring to r=190 (380m diameter) over ~2.7 seconds synced to the 3D shockwave,
     * snapshotting every altered block, BlockEntity, and airport display plane for 1-hour rebuild.
     */
    public static StrikeRecord startNuclearBlast(ServerLevel sl, BlockPos center, String nation, String launchedBy, UUID launcherUuid) {
        ServerLevel ow = sl.getServer().overworld();
        NukeRebuildData data = get(ow);

        StrikeRecord rec = new StrikeRecord();
        rec.id = data.nextId++;
        rec.center = center.immutable();
        rec.radius = SCORCH_RADIUS;
        rec.struckAtTick = ow.getGameTime();
        rec.rebuildAtTick = rec.struckAtTick + REBUILD_DELAY_TICKS;
        rec.nation = nation == null ? "" : nation;
        rec.launchedBy = launchedBy == null ? "Unknown" : launchedBy;
        data.records.add(rec);
        data.setDirty();

        ActiveWave wave = new ActiveWave(sl, rec, launcherUuid);
        // Tick 0: Instant inner fireball core vaporization (0..42 blocks) inside the blinding white flash
        advanceWave(wave, 42.0);
        wave.flushToRecord();
        data.setDirty();
        WAVES.add(wave);

        // Broadcast client-side War Thunder blinding flash + 65s towering 3D mushroom cloud + shockwave
        SlbmNet.sendNukeDetonation(sl, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5,
                OBLITERATE_RADIUS, CLOUD_DURATION_TICKS);
        spawnCloud(sl, center);
        return rec;
    }

    /** Spawns server-side acoustic rumble & crater smolder tracking for a nuclear cloud. */
    public static void spawnCloud(ServerLevel sl, BlockPos center) {
        CLOUDS.add(new ActiveCloud(center.immutable()));
    }

    public static void clearRuntime() {
        for (ActiveWave w : WAVES) w.flushToRecord();
        WAVES.clear();
        CLOUDS.clear();
    }

    /** ServerTickEvent.Post handler: advances expanding blast waves, acoustics, and 1-hour auto-rebuild jobs. */
    public static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        long now = ow.getGameTime();

        tickWaves(ow);
        tickClouds(ow);

        NukeRebuildData data = get(ow);
        if (data.records.isEmpty()) return;

        boolean dirty = false;
        Iterator<StrikeRecord> it = data.records.iterator();
        while (it.hasNext()) {
            StrikeRecord rec = it.next();
            if (now < rec.rebuildAtTick) continue;

            Iterator<ActiveWave> wit = WAVES.iterator();
            while (wit.hasNext()) {
                ActiveWave w = wit.next();
                if (w.rec == rec) {
                    w.flushToRecord();
                    wit.remove();
                }
            }

            if (!rec.rebuilding) {
                rec.rebuilding = true;
                dirty = true;
                String zone = rec.nation.isEmpty()
                        ? "(" + rec.center.getX() + ", " + rec.center.getZ() + ")"
                        : rec.nation + " (" + rec.center.getX() + ", " + rec.center.getZ() + ")";
                broadcast(server, Component.literal("[RECONSTRUCTION] Automatic 1-hour rebuild started for nuclear blast zone #" + rec.id + " at " + zone + " (" + rec.positions.length + " blocks).")
                        .withStyle(ChatFormatting.AQUA));
            }

            // First clean up lingering fire/lava across the full blast zone on the very first rebuild step
            if (rec.restoredIndex == 0) {
                clearSurfaceFire(ow, rec.center, rec.radius);
            }

            int batch = Math.max(BLOCKS_PER_TICK, Math.min(MAX_BLOCKS_PER_TICK, rec.positions.length / 180));
            int end = Math.min(rec.positions.length, rec.restoredIndex + batch);
            int lastChunkX = Integer.MIN_VALUE, lastChunkZ = Integer.MIN_VALUE;
            for (int i = rec.restoredIndex; i < end; i++) {
                BlockPos pos = BlockPos.of(rec.positions[i]);
                int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
                if (cx != lastChunkX || cz != lastChunkZ) {
                    ChunkGate.loadBriefly(ow, pos);
                    lastChunkX = cx;
                    lastChunkZ = cz;
                }
                int palIdx = rec.stateIndices[i];
                if (palIdx < 0 || palIdx >= rec.palette.size()) continue;
                BlockState target = rec.palette.get(palIdx);
                ow.setBlock(pos, target, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);

                CompoundTag beTag = rec.blockEntities.get(rec.positions[i]);
                if (beTag != null) {
                    BlockEntity be = ow.getBlockEntity(pos);
                    if (be != null) {
                        be.loadWithComponents(beTag, ow.registryAccess());
                        be.setChanged();
                    }
                }
            }
            rec.restoredIndex = end;
            dirty = true;

            if (rec.restoredIndex >= rec.positions.length) {
                // Respawn any vaporized airport display planes / landmark entities
                for (CompoundTag entTag : rec.savedEntities) {
                    try {
                        Entity restored = EntityType.loadEntityRecursive(entTag, ow, e -> e);
                        if (restored != null) {
                            ChunkGate.loadBriefly(ow, restored.blockPosition());
                            ow.addFreshEntity(restored);
                        }
                    } catch (Throwable ignored) {}
                }
                String zone = rec.nation.isEmpty()
                        ? "(" + rec.center.getX() + ", " + rec.center.getZ() + ")"
                        : rec.nation + " (" + rec.center.getX() + ", " + rec.center.getZ() + ")";
                broadcast(server, Component.literal("[RECONSTRUCTION] Blast zone #" + rec.id + " at " + zone + " has been 100% rebuilt!")
                        .withStyle(ChatFormatting.GREEN));
                it.remove();
                dirty = true;
            }
        }
        if (dirty) data.setDirty();
    }

    // ------------------------------------------------------------------ Progressive Airport-Wiping Nuclear Shockwave
    private static void tickWaves(ServerLevel ow) {
        if (WAVES.isEmpty()) return;
        NukeRebuildData data = get(ow);
        Iterator<ActiveWave> it = WAVES.iterator();
        while (it.hasNext()) {
            ActiveWave w = it.next();
            double nextR = Math.min(SCORCH_RADIUS + 12.0, w.currentR + 3.0);
            advanceWave(w, nextR);
            if (w.currentR >= SCORCH_RADIUS + 12.0) {
                w.flushToRecord();
                data.setDirty();
                it.remove();
            }
        }
    }

    private static void advanceWave(ActiveWave w, double targetR) {
        ServerLevel sl = w.level;
        BlockPos center = w.rec.center;
        int cx = center.getX(), baseY = center.getY(), cz = center.getZ();
        double r0 = w.currentR;
        double r1 = targetR;
        double r0Sq = r0 * r0;
        double r1Sq = r1 * r1;
        int iR1 = (int) Math.ceil(r1);
        int iR0 = (int) Math.floor(r0);

        // Preload chunks intersecting the annulus
        int cMinX = (cx - iR1) >> 4, cMaxX = (cx + iR1) >> 4;
        int cMinZ = (cz - iR1) >> 4, cMaxZ = (cz + iR1) >> 4;
        for (int chx = cMinX; chx <= cMaxX; chx++) {
            for (int chz = cMinZ; chz <= cMaxZ; chz++) {
                int bx = (chx << 4) + 8 - cx;
                int bz = (chz << 4) + 8 - cz;
                double d = Math.hypot(bx, bz);
                if (d + 14.0 >= r0 && d - 14.0 <= r1) {
                    ChunkGate.loadBriefly(sl, new BlockPos((chx << 4) + 8, baseY, (chz << 4) + 8));
                }
            }
        }

        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int minBuild = sl.getMinBuildHeight() + 2;
        int maxBuild = sl.getMaxBuildHeight() - 2;

        for (int dx = -iR1; dx <= iR1; dx++) {
            int dxSq = dx * dx;
            int maxDz = (int) Math.floor(Math.sqrt(Math.max(0.0, r1Sq - dxSq)));
            int innerDz = (iR0 > 0 && dxSq < r0Sq) ? (int) Math.floor(Math.sqrt(Math.max(0.0, r0Sq - dxSq))) : -1;
            for (int dz = -maxDz; dz <= maxDz; dz++) {
                if (innerDz > 0 && dz > -innerDz && dz < innerDz) {
                    dz = innerDz - 1;
                    continue;
                }
                int dSq = dxSq + dz * dz;
                if (dSq < r0Sq || dSq >= r1Sq) continue;
                double dist = Math.sqrt(dSq);
                double ang = Math.atan2(dz, dx);
                double jitter = Math.sin(ang * 5.0 + 0.7) * 5.5
                        + Math.cos(ang * 9.0 - 1.1) * 3.5
                        + Math.sin(ang * 15.0 + 2.3) * 2.0;
                double effDist = dist + jitter;
                if (effDist > SCORCH_RADIUS) continue;

                int wx = cx + dx;
                int wz = cz + dz;
                int topY = Math.min(maxBuild, sl.getHeight(Heightmap.Types.MOTION_BLOCKING, wx, wz) - 1);
                if (topY < minBuild) continue;

                if (effDist <= CRATER_RADIUS) {
                    // Zone 1: Wide saucer-shaped thermonuclear crater with glassed molten crust
                    double norm = Math.min(1.0, Math.max(0.0, effDist / CRATER_RADIUS));
                    int depth = (int) Math.round(22.0 * Math.pow(Math.max(0.0, 1.0 - norm * norm), 0.78));
                    int craterBottom = Math.max(minBuild + 2, baseY - depth);
                    int snapLow = Math.max(minBuild, craterBottom - 2);
                    int snapHigh = Math.max(topY, craterBottom);

                    for (int y = snapLow; y <= snapHigh; y++) {
                        mp.set(wx, y, wz);
                        BlockState st = sl.getBlockState(mp);
                        if (st.isAir() || st.getDestroySpeed(sl, mp) < 0f) continue;
                        snapshotBlock(w, mp, st);
                        if (y > craterBottom) {
                            clearAndSet(sl, mp, st, Blocks.AIR.defaultBlockState());
                        } else if (!st.liquid()) {
                            float roll = sl.random.nextFloat();
                            BlockState floor;
                            if (effDist < 34.0) {
                                floor = roll < 0.30f ? Blocks.MAGMA_BLOCK.defaultBlockState()
                                        : roll < 0.62f ? Blocks.BLACKSTONE.defaultBlockState()
                                        : roll < 0.84f ? Blocks.BASALT.defaultBlockState()
                                        : Blocks.OBSIDIAN.defaultBlockState();
                            } else {
                                floor = roll < 0.48f ? Blocks.BLACKSTONE.defaultBlockState()
                                        : roll < 0.82f ? Blocks.BASALT.defaultBlockState()
                                        : roll < 0.94f ? Blocks.DEEPSLATE.defaultBlockState()
                                        : Blocks.MAGMA_BLOCK.defaultBlockState();
                            }
                            clearAndSet(sl, mp, st, floor);
                        }
                    }
                    if (effDist > 18.0 && sl.random.nextFloat() < 0.015f) {
                        mp.set(wx, craterBottom + 1, wz);
                        if (sl.getBlockState(mp).isAir() && sl.getBlockState(mp.below()).isSolid()) {
                            sl.setBlock(mp, Blocks.FIRE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                } else if (effDist <= OBLITERATE_RADIUS) {
                    // Zone 2: Full airport annihilation — vaporizes hangars, terminal, ATC tower, runway, apron, trees & lights
                    int floorY;
                    if (topY <= baseY + 54) {
                        int dig = effDist < 88.0 ? 2 : (effDist < 130.0 ? 1 : 0);
                        // Outer jagged ruins at 152..165 so perimeter looks genuinely blasted apart
                        int ruinBump = (effDist > 152.0 && sl.random.nextFloat() < 0.14f) ? (1 + sl.random.nextInt(2)) : 0;
                        floorY = Math.max(minBuild + 1, baseY - dig + ruinBump);
                    } else {
                        // Tall natural hillside: shear off structures/trees and upper blast layer cleanly
                        floorY = Math.max(baseY, topY - 40);
                    }
                    int snapLow = Math.max(minBuild, floorY - 1);
                    int snapHigh = Math.max(topY, floorY);

                    for (int y = snapLow; y <= snapHigh; y++) {
                        mp.set(wx, y, wz);
                        BlockState st = sl.getBlockState(mp);
                        if (st.isAir() || st.getDestroySpeed(sl, mp) < 0f) continue;

                        if (y > floorY) {
                            snapshotBlock(w, mp, st);
                            clearAndSet(sl, mp, st, Blocks.AIR.defaultBlockState());
                        } else if (y == floorY && !st.liquid()) {
                            snapshotBlock(w, mp, st);
                            float roll = sl.random.nextFloat();
                            BlockState scorched;
                            if (effDist < 105.0) {
                                scorched = roll < 0.34f ? Blocks.BLACKSTONE.defaultBlockState()
                                        : roll < 0.64f ? Blocks.BASALT.defaultBlockState()
                                        : roll < 0.84f ? Blocks.COARSE_DIRT.defaultBlockState()
                                        : roll < 0.96f ? Blocks.DEEPSLATE.defaultBlockState()
                                        : Blocks.MAGMA_BLOCK.defaultBlockState();
                            } else {
                                scorched = roll < 0.32f ? Blocks.BASALT.defaultBlockState()
                                        : roll < 0.62f ? Blocks.COARSE_DIRT.defaultBlockState()
                                        : roll < 0.82f ? Blocks.GRAVEL.defaultBlockState()
                                        : roll < 0.93f ? Blocks.DEEPSLATE.defaultBlockState()
                                        : Blocks.COBBLESTONE.defaultBlockState();
                            }
                            clearAndSet(sl, mp, st, scorched);
                        }
                    }

                    // Ignited wreckage fires across the wiped-out airport
                    float fireChance = effDist < 120.0 ? 0.011f : 0.0055f;
                    if (sl.random.nextFloat() < fireChance) {
                        mp.set(wx, floorY + 1, wz);
                        if (sl.getBlockState(mp).isAir() && sl.getBlockState(mp.below()).isSolid()) {
                            sl.setBlock(mp, Blocks.FIRE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                } else {
                    // Zone 3 (165..190): Outer thermal scorch, stripped trees, shattered windows & charred earth
                    int lowY = Math.max(minBuild, Math.min(baseY - 2, topY - 28));
                    float scorchProb = 1.0f - (float) ((effDist - OBLITERATE_RADIUS) / (SCORCH_RADIUS - OBLITERATE_RADIUS));
                    for (int y = lowY; y <= topY; y++) {
                        mp.set(wx, y, wz);
                        BlockState st = sl.getBlockState(mp);
                        if (st.isAir() || st.getDestroySpeed(sl, mp) < 0f) continue;

                        if (isFragileOrFoliage(st)) {
                            snapshotBlock(w, mp, st);
                            clearAndSet(sl, mp, st, Blocks.AIR.defaultBlockState());
                        } else if (y == topY && !st.liquid() && sl.random.nextFloat() < scorchProb * 0.75f) {
                            snapshotBlock(w, mp, st);
                            BlockState charred = (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT) || st.is(Blocks.PODZOL))
                                    ? (sl.random.nextFloat() < 0.6f ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.BASALT.defaultBlockState())
                                    : (sl.random.nextFloat() < 0.5f ? Blocks.BASALT.defaultBlockState() : Blocks.DEEPSLATE.defaultBlockState());
                            clearAndSet(sl, mp, st, charred);
                        }
                    }
                    if (sl.random.nextFloat() < 0.0025f * scorchProb) {
                        int fy = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, wx, wz);
                        mp.set(wx, fy, wz);
                        if (sl.getBlockState(mp).isAir() && sl.getBlockState(mp.below()).isSolid()) {
                            sl.setBlock(mp, Blocks.FIRE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }

        // Sweep entities, vehicles, warships & airport display aircraft inside the expanding blast front
        damageWaveEntities(w, r0, Math.min(DAMAGE_RADIUS, r1 + 12.0));
        w.currentR = r1;
    }

    private static boolean isFragileOrFoliage(BlockState st) {
        return st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS) || st.is(BlockTags.FLOWERS)
                || st.is(BlockTags.SAPLINGS) || st.is(BlockTags.CROPS) || st.is(BlockTags.SNOW)
                || st.is(Blocks.TALL_GRASS) || st.is(Blocks.SHORT_GRASS) || st.is(Blocks.FERN)
                || st.is(Blocks.VINE) || st.is(Blocks.GLASS) || st.is(Blocks.GLASS_PANE)
                || st.is(Blocks.ICE) || st.is(Blocks.PACKED_ICE) || st.is(Blocks.SEA_LANTERN);
    }

    private static void snapshotBlock(ActiveWave w, BlockPos pos, BlockState state) {
        Integer palIdx = w.paletteMap.get(state);
        if (palIdx == null) {
            palIdx = w.rec.palette.size();
            w.rec.palette.add(state);
            w.paletteMap.put(state, palIdx);
        }
        long packed = pos.asLong();
        w.posList.add(packed);
        w.idxList.add(palIdx);
        if (state.hasBlockEntity()) {
            BlockEntity be = w.level.getBlockEntity(pos);
            if (be != null) {
                w.rec.blockEntities.put(packed, be.saveWithFullMetadata(w.level.registryAccess()));
            }
        }
    }

    private static void clearAndSet(ServerLevel sl, BlockPos pos, BlockState prev, BlockState next) {
        // Clear container inventory AFTER snapshot so obliteration never spawns thousands of dropped items or dupes on rebuild
        if (prev.hasBlockEntity() && next.isAir()) {
            BlockEntity be = sl.getBlockEntity(pos);
            if (be instanceof Clearable clr) clr.clearContent();
        }
        sl.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void damageWaveEntities(ActiveWave w, double r0, double r1) {
        ServerLevel sl = w.level;
        double search = r1 + 65.0;
        AABB box = new AABB(w.centerX - search, w.centerY - 80.0, w.centerZ - search,
                w.centerX + search, w.centerY + 140.0, w.centerZ + search);
        ServerPlayer shooter = w.launcherUuid == null ? null : sl.getServer().getPlayerList().getPlayer(w.launcherUuid);
        DamageSource src = sl.damageSources().explosion(null, shooter);
        Vec3 c = new Vec3(w.centerX, w.centerY, w.centerZ);

        for (Entity e : sl.getEntities((Entity) null, box, ent -> !ent.isRemoved() && ent.isAlive())) {
            if (!w.damagedEntities.add(e.getId())) continue;
            double horiz = Math.hypot(e.getX() - w.centerX, e.getZ() - w.centerZ);
            double effDist = e instanceof WarShip ws ? Math.max(0.0, horiz - ws.cls().len * 0.45) : horiz;
            if (effDist > r1) {
                w.damagedEntities.remove(e.getId());
                continue;
            }
            if (effDist > DAMAGE_RADIUS) continue;

            // Airport display airliners are normally invulnerable — nuclear blast vaporizes them & saves them for 1-hour rebuild!
            if (e instanceof CivilPlane cp && cp.display()) {
                CompoundTag tag = new CompoundTag();
                if (cp.save(tag)) {
                    w.rec.savedEntities.add(tag);
                }
                sendFar(sl, ParticleTypes.EXPLOSION_EMITTER, cp.getX(), cp.getY() + 2.0, cp.getZ(), 4, 4.0, 2.0, 4.0, 0.0);
                cp.discard();
                continue;
            }

            double falloff = Math.max(0.20, 1.0 - (effDist / DAMAGE_RADIUS));
            float dmg = (float) (MAX_DAMAGE * falloff + 400.0 * falloff);
            if (e instanceof FleetShip fs) {
                fs.takeHitAt(dmg, c, "player", w.launcherUuid);
            } else if (e instanceof WarShip ws) {
                ws.takeShellHit(dmg, "player", w.launcherUuid);
            } else if (e instanceof VehicleBase vb) {
                vb.hurt(src, dmg);
            } else if (e instanceof LivingEntity le) {
                float livingDmg = (float) (MAX_DAMAGE * falloff * falloff + 80.0 * falloff);
                le.hurt(src, livingDmg);
                Vec3 push = e.position().subtract(c);
                double pl = Math.max(0.5, push.length());
                le.push((push.x / pl) * 4.5 * falloff, 2.2 * falloff, (push.z / pl) * 4.5 * falloff);
                if (le.isAlive()) {
                    le.addEffect(new MobEffectInstance(MobEffects.WITHER, 260, 1));
                    le.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0));
                }
            }
        }
    }

    private static void clearSurfaceFire(ServerLevel ow, BlockPos center, int radius) {
        int r = Math.min(radius + 6, SCORCH_RADIUS + 14);
        for (int bx = center.getX() - r; bx <= center.getX() + r + 16; bx += 16) {
            for (int bz = center.getZ() - r; bz <= center.getZ() + r + 16; bz += 16) {
                ChunkGate.loadBriefly(ow, new BlockPos(bx, center.getY(), bz));
            }
        }
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int rSq = r * r;
        for (int dx = -r; dx <= r; dx++) {
            int maxDz = (int) Math.floor(Math.sqrt(Math.max(0, rSq - dx * dx)));
            for (int dz = -maxDz; dz <= maxDz; dz++) {
                int wx = center.getX() + dx;
                int wz = center.getZ() + dz;
                int sy = ow.getHeight(Heightmap.Types.MOTION_BLOCKING, wx, wz);
                for (int y = Math.max(ow.getMinBuildHeight() + 1, sy - 4); y <= Math.min(ow.getMaxBuildHeight() - 1, sy + 2); y++) {
                    mp.set(wx, y, wz);
                    BlockState st = ow.getBlockState(mp);
                    if (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) {
                        ow.setBlock(mp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    }
                }
            }
        }
    }

    /** Admin/testing command: immediately start rebuilding every pending nuclear blast zone. */
    public static int triggerRebuildNow(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        NukeRebuildData data = get(ow);
        long now = ow.getGameTime();
        int count = 0;
        for (StrikeRecord r : data.records) {
            if (r.rebuildAtTick > now) {
                r.rebuildAtTick = now;
                count++;
            } else if (!r.rebuilding) {
                count++;
            }
        }
        if (count > 0) data.setDirty();
        return count;
    }

    /** Human-readable status summary for /indc nuke status. */
    public static List<String> statusLines(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        NukeRebuildData data = get(ow);
        long now = ow.getGameTime();
        List<String> out = new ArrayList<>();
        if (data.records.isEmpty()) {
            out.add("No pending nuclear blast zones awaiting reconstruction.");
        } else {
            out.add("Pending nuclear reconstruction zones (" + data.records.size() + "):");
            for (StrikeRecord r : data.records) {
                String loc = "(" + r.center.getX() + ", " + r.center.getY() + ", " + r.center.getZ() + ")"
                        + (r.nation.isEmpty() ? "" : " [" + r.nation + "]");
                if (r.rebuilding) {
                    int pct = r.positions.length == 0 ? 100 : (int) Math.round(100.0 * r.restoredIndex / r.positions.length);
                    out.add("  #" + r.id + " @ " + loc + " — REBUILDING NOW (" + pct + "%, " + r.restoredIndex + "/" + r.positions.length + " blocks)");
                } else {
                    long remSec = Math.max(0L, (r.rebuildAtTick - now) / 20L);
                    long mins = remSec / 60L, secs = remSec % 60L;
                    out.add(String.format("  #%d @ %s — rebuild in %02dm %02ds (%d blocks snapshotted)",
                            r.id, loc, mins, secs, r.positions.length));
                }
            }
        }
        if (data.pendingRetaliation != null) {
            long remSec = Math.max(0L, (data.pendingRetaliation.launchAtTick - now) / 20L);
            out.add("ACTIVE DEFCON 1 ALERT: Retaliatory strike from " + data.pendingRetaliation.nationName
                    + " inbound to (" + data.pendingRetaliation.targetX + ", " + data.pendingRetaliation.targetZ + ") in " + remSec + "s!");
        }
        return out;
    }

    private static void broadcast(MinecraftServer server, Component msg) {
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            sp.sendSystemMessage(msg);
        }
    }

    // ------------------------------------------------------------------ Server-side nuclear rumble & crater ash
    // (The colossal volumetric 3D mushroom cloud, Wilson dome, Mach-stem shockwave, white-out flash & camera shake
    //  are rendered client-side by NukeVfxClient via SlbmNet.NukeDetonation!)
    private static void tickClouds(ServerLevel sl) {
        if (CLOUDS.isEmpty()) return;
        Iterator<ActiveCloud> it = CLOUDS.iterator();
        while (it.hasNext()) {
            ActiveCloud c = it.next();
            int age = c.age++;
            if (age >= CLOUD_DURATION_TICKS) {
                it.remove();
                continue;
            }
            double cx = c.center.getX() + 0.5;
            double cy = c.center.getY() + 1.0;
            double cz = c.center.getZ() + 0.5;

            // Subtle drifting ash & glowing embers near the crater floor (never sparse dots in the sky)
            if (age >= 15 && age < 900 && age % 6 == 0) {
                sendFar(sl, ParticleTypes.ASH, cx, cy + 12.0, cz, 24, 55.0, 14.0, 55.0, 0.02);
                if (age < 400) {
                    sendFar(sl, ParticleTypes.LAVA, cx, cy + 4.0, cz, 8, 28.0, 4.0, 28.0, 0.05);
                }
            }

            // Rolling distant thermonuclear thunder rumbles
            if (age == 35 || age == 95 || age == 180 || age == 320) {
                sl.playSound(null, cx, cy + 30.0, cz,
                        SoundEvents.LIGHTNING_BOLT_THUNDER,
                        SoundSource.WEATHER, 24.0f, 0.42f + (age / 1200.0f));
            }
        }
    }

    /** Sends particles with force=true so players up to 520 blocks away see crater embers/ash. */
    private static void sendFar(ServerLevel sl, ParticleOptions p, double x, double y, double z,
                                int count, double dx, double dy, double dz, double speed) {
        for (ServerPlayer sp : sl.players()) {
            if (sp.distanceToSqr(x, y, z) <= 520.0 * 520.0) {
                sl.sendParticles(sp, p, true, x, y, z, count, dx, dy, dz, speed);
            }
        }
    }
}
