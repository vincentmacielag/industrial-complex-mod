/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.indcomplex.IndComplex;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.SpawnRoads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class DoorSteps {
    private DoorSteps() {}
    private static final int VERSION = 1;

    private record Step(BlockPos at, Block stair, String facing, BlockPos door) {}

    static void register(ServerLevel ow) {
        ironDoors(ow);
        Map<Long, List<Step>> byChunk = new LinkedHashMap<>();
        try (java.io.InputStream in = DoorSteps.class.getResourceAsStream("/data/indcomplex/doorsteps031.txt")) {
            if (in == null) return;
            for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                String[] a = line.replaceFirst("#.*", "").trim().split("\\s+");
                if (a.length != 7) continue;
                BlockPos at = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
                byChunk.computeIfAbsent(ChunkPos.asLong(at), k -> new ArrayList<>()).add(new Step(at, BuiltInRegistries.BLOCK.get(ResourceLocation.parse(a[3])), a[4],
                        new BlockPos(Integer.parseInt(a[5]), at.getY(), Integer.parseInt(a[6]))));
            }
        } catch (Exception ex) { IndComplex.LOG.error("door steps: the list could not be read", ex); return; }
        int[] n = {0};
        byChunk.forEach((chunk, steps) -> {
            String key = "doorsteps031:" + chunk;
            if (SafeSwap.version(ow, key) >= VERSION) return;
            n[0] += steps.size();
            ChunkPos cp = new ChunkPos(chunk);
            int[] tick = {Math.floorMod(key.hashCode(), 40)};
            SpawnRoads.poll(() -> {
                if (!ow.getServer().isRunning()) return true;
                if (++tick[0] % 40 != 0) return false;
                if (ow.getChunkSource().getChunkNow(cp.x, cp.z) == null) return false;
                try {
                    clear(ow, steps);
                    SafeSwap.done(ow, key, VERSION);
                } catch (Exception ex) { IndComplex.LOG.error("door steps: chunk {} failed, tried again at the next start", cp, ex); }
                return true;
            });
        });
        IndComplex.LOG.info("door steps: {} doorways to check", n[0]);
    }

    /** data/indcomplex/doors031.txt: iron doors with no button on public buildings become the nation's wooden door. Same rules as the steps. */
    private static void ironDoors(ServerLevel ow) {
        Map<Long, List<String[]>> byChunk = new LinkedHashMap<>();
        try (java.io.InputStream in = DoorSteps.class.getResourceAsStream("/data/indcomplex/doors031.txt")) {
            if (in == null) return;
            for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                String[] a = line.replaceFirst("#.*", "").trim().split("\\s+");
                if (a.length == 6) byChunk.computeIfAbsent(ChunkPos.asLong(Integer.parseInt(a[0]) >> 4, Integer.parseInt(a[2]) >> 4), k -> new ArrayList<>()).add(a);
            }
        } catch (Exception ex) { IndComplex.LOG.error("iron doors: the list could not be read", ex); return; }
        int[] n = {0};
        byChunk.forEach((chunk, doors) -> {
            String key = "irondoors031:" + chunk;
            if (SafeSwap.version(ow, key) >= VERSION) return;
            n[0] += doors.size();
            ChunkPos cp = new ChunkPos(chunk);
            int[] tick = {Math.floorMod(key.hashCode(), 40)};
            SpawnRoads.poll(() -> {
                if (!ow.getServer().isRunning()) return true;
                if (++tick[0] % 40 != 0) return false;
                if (ow.getChunkSource().getChunkNow(cp.x, cp.z) == null) return false;
                try {
                    PropertyData d = PropertyData.get(ow);
                    List<Claim> claims = new ArrayList<>(d.lots.values()); claims.addAll(d.exts);
                    for (String[] a : doors) swapDoor(ow, a, claims);
                    SafeSwap.done(ow, key, VERSION);
                } catch (Exception ex) { IndComplex.LOG.error("iron doors: chunk {} failed, tried again at the next start", cp, ex); }
                return true;
            });
        });
        IndComplex.LOG.info("iron doors: {} doors to check", n[0]);
    }

    private static void swapDoor(ServerLevel lv, String[] a, List<Claim> claims) {
        BlockPos at = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
        BlockState low = lv.getBlockState(at), up = lv.getBlockState(at.above());
        boolean ours = low.is(net.minecraft.world.level.block.Blocks.IRON_DOOR) && up.is(net.minecraft.world.level.block.Blocks.IRON_DOOR)
                && low.getValue(net.minecraft.world.level.block.DoorBlock.FACING).getSerializedName().equals(a[4])
                && low.getValue(net.minecraft.world.level.block.DoorBlock.HINGE).getSerializedName().equals(a[5]);
        for (Claim c : claims) if (c.owner != null && at.getX() >= c.x0 && at.getX() <= c.x1 && at.getZ() >= c.z0 && at.getZ() <= c.z1) {
            IndComplex.LOG.info("iron doors: {} left (sold lot)", at.toShortString()); return;
        }
        if (!ours) { IndComplex.LOG.info("iron doors: {} left (not our door)", at.toShortString()); return; }
        Block wood = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(a[3]));
        int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        for (int i = 0; i < 2; i++) {
            BlockState was = i == 0 ? low : up;
            lv.setBlock(at.above(i), wood.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.DoorBlock.FACING, was.getValue(net.minecraft.world.level.block.DoorBlock.FACING))
                    .setValue(net.minecraft.world.level.block.DoorBlock.HINGE, was.getValue(net.minecraft.world.level.block.DoorBlock.HINGE))
                    .setValue(net.minecraft.world.level.block.DoorBlock.HALF, was.getValue(net.minecraft.world.level.block.DoorBlock.HALF)), quiet);
        }
        IndComplex.LOG.info("iron doors: {} is now {}", at.toShortString(), a[3]);
    }

    private static void clear(ServerLevel lv, List<Step> steps) {
        PropertyData d = PropertyData.get(lv);
        List<Claim> claims = new ArrayList<>(d.lots.values()); claims.addAll(d.exts);
        for (Step t : steps) {
            BlockState s = lv.getBlockState(t.at());
            boolean ours = s.is(t.stair()) && s.getBlock() instanceof StairBlock && s.getValue(StairBlock.FACING).getSerializedName().equals(t.facing())
                    && s.getValue(StairBlock.HALF) == net.minecraft.world.level.block.state.properties.Half.BOTTOM && lv.getBlockState(t.door()).getBlock() instanceof DoorBlock;
            boolean sold = false;
            for (Claim c : claims) if (c.owner != null && t.at().getX() >= c.x0 && t.at().getX() <= c.x1 && t.at().getZ() >= c.z0 && t.at().getZ() <= c.z1) sold = true;
            if (ours && !sold) lv.setBlock(t.at(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            IndComplex.LOG.info("door steps: {} {}", t.at().toShortString(), sold ? "left (sold lot)" : ours ? "step removed" : "left (not our step)");
        }
    }
}
