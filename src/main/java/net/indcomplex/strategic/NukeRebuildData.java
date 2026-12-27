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
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Overworld SavedData ("indcomplex_nuke_rebuild") that:
 * 1) Snapshots every non-air block (and BlockEntity NBT) inside a nuclear blast zone BEFORE destruction.
 * 2) Automatically rebuilds each nuclear blast zone after 1 real-time hour (72,000 ticks) at 400 blocks/tick bottom-to-top.
 * 3) Drives persistent 30-second towering Mushroom Cloud particle & sound animations.
 * 4) Tracks global nuclear escalation & rare retaliatory strike timers persistently across restarts.
 */
public final class NukeRebuildData extends SavedData {
    public static final String DATA_ID = "indcomplex_nuke_rebuild";
    public static final long REBUILD_DELAY_TICKS = 72_000L;       // Exact 1 real-time hour at 20 TPS
    public static final int BLOCKS_PER_TICK = 400;
    public static final int CLOUD_DURATION_TICKS = 600;           // 30 seconds of mushroom cloud animation
    public static final long RETALIATION_COOLDOWN_TICKS = 144_000L; // Max 1 AI nuclear retaliation per 2 real hours

    private static final DustParticleOptions DUST_WHITE = new DustParticleOptions(new Vector3f(1.0f, 0.97f, 0.88f), 4.0f);
    private static final DustParticleOptions DUST_FIRE = new DustParticleOptions(new Vector3f(1.0f, 0.42f, 0.08f), 4.0f);
    private static final DustParticleOptions DUST_ASH = new DustParticleOptions(new Vector3f(0.24f, 0.22f, 0.20f), 4.0f);
    private static final DustParticleOptions DUST_FALLOUT = new DustParticleOptions(new Vector3f(0.62f, 0.88f, 0.22f), 3.0f);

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

    public int nextId = 1;
    public final List<StrikeRecord> records = new ArrayList<>();
    public boolean nuclearTabooBroken;
    public long lastRetaliationTick = -RETALIATION_COOLDOWN_TICKS;
    public PendingRetaliation pendingRetaliation;

    /** Runtime-only animated mushroom clouds (up to 30 seconds each). */
    private static final List<ActiveCloud> CLOUDS = new ArrayList<>();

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

    /** Spawns a persistent 30-second animated Mushroom Cloud at the impact site. */
    public static void spawnCloud(ServerLevel sl, BlockPos center) {
        CLOUDS.add(new ActiveCloud(center.immutable()));
    }

    public static void clearRuntime() {
        CLOUDS.clear();
    }

    /** ServerTickEvent.Post handler: animates mushroom clouds and runs 1-hour auto-rebuild jobs. */
    public static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        long now = ow.getGameTime();

        tickClouds(ow);

        NukeRebuildData data = get(ow);
        if (data.records.isEmpty()) return;

        boolean dirty = false;
        Iterator<StrikeRecord> it = data.records.iterator();
        while (it.hasNext()) {
            StrikeRecord rec = it.next();
            if (now < rec.rebuildAtTick) continue;

            if (!rec.rebuilding) {
                rec.rebuilding = true;
                dirty = true;
                String zone = rec.nation.isEmpty()
                        ? "(" + rec.center.getX() + ", " + rec.center.getZ() + ")"
                        : rec.nation + " (" + rec.center.getX() + ", " + rec.center.getZ() + ")";
                broadcast(server, Component.literal("[RECONSTRUCTION] Automatic 1-hour rebuild started for nuclear blast zone #" + rec.id + " at " + zone + " (" + rec.positions.length + " blocks).")
                        .withStyle(ChatFormatting.AQUA));
            }

            // First clean up lingering fire/lava in the center on the very first rebuild step
            if (rec.restoredIndex == 0) {
                clearSurfaceFire(ow, rec.center, rec.radius);
            }

            int end = Math.min(rec.positions.length, rec.restoredIndex + BLOCKS_PER_TICK);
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

    private static void clearSurfaceFire(ServerLevel ow, BlockPos center, int radius) {
        int r = Math.min(radius + 2, 58);
        int minY = Math.max(ow.getMinBuildHeight() + 1, center.getY() - r);
        int maxY = Math.min(ow.getMaxBuildHeight() - 1, center.getY() + r);
        for (int bx = center.getX() - r; bx <= center.getX() + r + 16; bx += 16) {
            for (int bz = center.getZ() - r; bz <= center.getZ() + r + 16; bz += 16) {
                ChunkGate.loadBriefly(ow, new BlockPos(bx, center.getY(), bz));
            }
        }
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int rSq = r * r;
        for (int y = minY; y <= maxY; y++) {
            int dy = y - center.getY();
            int maxH = (int) Math.floor(Math.sqrt(Math.max(0, rSq - dy * dy)));
            for (int dx = -maxH; dx <= maxH; dx++) {
                int maxDz = (int) Math.floor(Math.sqrt(Math.max(0, rSq - dy * dy - dx * dx)));
                for (int dz = -maxDz; dz <= maxDz; dz++) {
                    mp.set(center.getX() + dx, y, center.getZ() + dz);
                    BlockState st = ow.getBlockState(mp);
                    if (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) {
                        ow.setBlock(mp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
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

    // ------------------------------------------------------------------ 30-second towering mushroom cloud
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

            // Phase 1 (0..18 ticks): Blinding flash & incandescent core fireball
            if (age <= 18) {
                double fireR = 8.0 + age * 1.6;
                sendFar(sl, ParticleTypes.FLASH, cx, cy + 12.0, cz, 2, 4.0, 4.0, 4.0, 0.0);
                sendFar(sl, ParticleTypes.EXPLOSION_EMITTER, cx, cy + 6.0 + age * 1.1, cz, 3, fireR * 0.3, 6.0, fireR * 0.3, 0.0);
                for (int i = 0; i < 16; i++) {
                    double a = (Math.PI * 2.0 * i) / 16.0;
                    sendFar(sl, DUST_WHITE, cx + Math.cos(a) * fireR, cy + 10.0 + age * 1.4, cz + Math.sin(a) * fireR, 2, 2.0, 2.0, 2.0, 0.0);
                }
            }

            // Phase 2 (0..110 ticks): Expanding ground shockwave dust ring
            if (age <= 110 && age % 2 == 0) {
                double shockR = 10.0 + age * 0.85;
                int pts = 28;
                for (int i = 0; i < pts; i++) {
                    double a = (Math.PI * 2.0 * i) / pts + age * 0.05;
                    double rx = cx + Math.cos(a) * shockR;
                    double rz = cz + Math.sin(a) * shockR;
                    sendFar(sl, age < 45 ? ParticleTypes.CLOUD : ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, rx, cy + 2.5, rz, 1, 1.8, 1.5, 1.8, 0.02);
                    if (age < 55 && i % 2 == 0) {
                        sendFar(sl, ParticleTypes.FLAME, rx, cy + 1.5, rz, 1, 1.0, 1.0, 1.0, 0.04);
                    }
                }
            }

            // Phase 3 (10..600 ticks): Rising fiery stem towering 130+ blocks high
            if (age >= 10 && age % 3 == 0) {
                double stemTop = Math.min(132.0, 12.0 + age * 1.15);
                double stemR = 9.0 + Math.min(8.0, age * 0.025);
                for (double h = 4.0; h <= stemTop; h += 12.0) {
                    for (int k = 0; k < 6; k++) {
                        double a = (Math.PI * 2.0 * k) / 6.0 + h * 0.07 + age * 0.03;
                        double r = stemR * (0.65 + 0.35 * (h / 135.0));
                        double px = cx + Math.cos(a) * r;
                        double pz = cz + Math.sin(a) * r;
                        ParticleOptions pt = (age < 260 && (k % 2 == 0)) ? DUST_FIRE : ParticleTypes.CAMPFIRE_SIGNAL_SMOKE;
                        sendFar(sl, pt, px, cy + h, pz, 1, 2.2, 2.5, 2.2, 0.03);
                    }
                }
            }

            // Phase 4 (35..600 ticks): Massive billowing radioactive mushroom cap at Y+95..Y+145
            if (age >= 35 && age % 2 == 0) {
                double riseT = Math.min(1.0, (age - 35) / 140.0);
                double capY = cy + 52.0 + riseT * 78.0; // rises to +130 blocks
                double capR = 18.0 + Math.min(36.0, (age - 35) * 0.14);
                int rings = 20;
                for (int i = 0; i < rings; i++) {
                    double a = (Math.PI * 2.0 * i) / rings + age * 0.02;
                    // Outer rolling torus
                    double tx = cx + Math.cos(a) * capR;
                    double tz = cz + Math.sin(a) * capR;
                    sendFar(sl, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, tx, capY + 6.0, tz, 1, 3.5, 4.0, 3.5, 0.015);
                    sendFar(sl, DUST_ASH, tx, capY + 12.0, tz, 1, 4.0, 3.0, 4.0, 0.0);

                    // Fiery glowing underside of the cap
                    if (age < 380 && i % 2 == 0) {
                        double fx = cx + Math.cos(a) * (capR * 0.72);
                        double fz = cz + Math.sin(a) * (capR * 0.72);
                        sendFar(sl, DUST_FIRE, fx, capY - 5.0, fz, 1, 3.0, 2.0, 3.0, 0.0);
                        sendFar(sl, ParticleTypes.FLAME, fx, capY - 7.0, fz, 1, 2.0, 1.5, 2.0, 0.02);
                    }
                    // High dome crown + radioactive shimmer
                    if (i % 3 == 0) {
                        double dx = cx + Math.cos(a) * (capR * 0.45);
                        double dz = cz + Math.sin(a) * (capR * 0.45);
                        sendFar(sl, ParticleTypes.LARGE_SMOKE, dx, capY + 20.0, dz, 1, 4.0, 3.0, 4.0, 0.01);
                        if (age > 90) {
                            sendFar(sl, DUST_FALLOUT, dx, capY - 12.0, dz, 1, 5.0, 4.0, 5.0, 0.0);
                        }
                    }
                }
            }

            // Periodic booming thunder / nuclear rumble
            if (age == 1 || age == 30 || age == 80 || age == 150) {
                sl.playSound(null, cx, cy + 20.0, cz,
                        age == 1 ? ModSounds.EXPLOSION_BIG.get() : SoundEvents.LIGHTNING_BOLT_THUNDER,
                        SoundSource.WEATHER, 12.0f, age == 1 ? 0.55f : 0.65f);
            }
        }
    }

    /** Sends particles with force=true so players up to 512 blocks away witness the mushroom cloud! */
    private static void sendFar(ServerLevel sl, ParticleOptions p, double x, double y, double z,
                                int count, double dx, double dy, double dz, double speed) {
        for (ServerPlayer sp : sl.players()) {
            if (sp.distanceToSqr(x, y, z) <= 520.0 * 520.0) {
                sl.sendParticles(sp, p, true, x, y, z, count, dx, dy, dz, speed);
            }
        }
    }
}
