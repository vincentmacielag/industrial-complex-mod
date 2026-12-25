/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import net.indcomplex.core.Hooks;
import net.indcomplex.security.Loot;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.indcomplex.townlife.TownData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.List;
import java.util.Random;

/** Insurgent camps of "The Dust Reckoning": the 64x64 camp (tents, sandbag wall, watchtower, trucks, loot chest), guard respawn timers, desert spot finder. */
public final class Camp {
    private Camp() {}
    public static final int SIZE = 64, SLOTS = 6;
    /** guard posts relative to the camp centre (x, z) */
    static final int[][] POSTS = {{-9, 5}, {9, 5}, {0, -11}, {15, -3}, {-15, -3}, {19, 19}};
    private static long nextFind;

    public static void init() {
        Hooks.siteSizes.put("insurgent_camp", SIZE);
        Hooks.siteBuilders.put("insurgent_camp", (lv, centre, rot, nation, name) -> build(lv, centre, name));
    }

    /** The camp drawn around its centre, not built (underworld/KeepOut takes down what matches). */
    public static Plot drawing(ServerLevel lv, BlockPos centre) {
        Plot p = new Plot(lv, centre.getX() - 32, centre.getY(), centre.getZ() - 32, 0, centre.asLong());
        layout(p, centre);
        return p;
    }

    // ------------------------------------------------------------------ build
    public static void build(ServerLevel lv, BlockPos centre, String name) {
        CrimeData d = CrimeData.get(lv.getServer());
        if (d.campAt(centre) != null) return;
        BoundingBox box = new BoundingBox(centre.getX() - 32, centre.getY() - 4, centre.getZ() - 32, centre.getX() + 31, centre.getY() + 30, centre.getZ() + 31);
        if (net.indcomplex.underworld.KeepOut.near(lv, box)) return;
        if (Hooks.claimed.test(box)) { net.indcomplex.IndComplex.LOG.info("crime: camp at {} not built, a player's land claim is there", centre.toShortString()); return; }
        Hooks.reservedAreas.add(box);
        CrimeData.Camp rec = new CrimeData.Camp(); rec.centre = centre.asLong(); rec.name = name == null || name.isEmpty() ? "Dust Reckoning camp" : name;
        d.camps.add(rec); d.setDirty();
        Plot p = new Plot(lv, centre.getX() - 32, centre.getY(), centre.getZ() - 32, 0, centre.asLong());
        layout(p, centre);
        p.then(() -> { for (int i = 0; i < SLOTS; i++) spawnSlot(lv, rec, i); net.indcomplex.IndComplex.LOG.info("crime: insurgent camp built at {}", centre.toShortString()); });
        Builder.submit(lv, p, box);
    }

    static void layout(Plot p, BlockPos c) {
        Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
        // ground: packed sand and coarse dirt, a darker trodden yard
        p.fill(2, 0, 2, 61, 0, 61, Blocks.SAND);
        p.fill(7, 0, 7, 56, 0, 56, Blocks.PACKED_MUD);                        // one trodden yard inside the wall
        p.fill(7, 0, 7, 56, 0, 7, Blocks.SMOOTH_SANDSTONE); p.fill(7, 0, 56, 56, 0, 56, Blocks.SMOOTH_SANDSTONE);
        p.fill(7, 0, 7, 7, 0, 56, Blocks.SMOOTH_SANDSTONE); p.fill(56, 0, 7, 56, 0, 56, Blocks.SMOOTH_SANDSTONE);
        p.fill(29, 0, 2, 35, 0, 20, Blocks.SMOOTH_SANDSTONE);                 // approach road to the gate
        // sandbag wall (ring 6..57) with a gate gap on the south side (z = 6), watch posts at the corners
        for (int x = 6; x <= 57; x++) for (int z : new int[]{6, 57}) { if (z == 6 && x >= 28 && x <= 36) continue; p.set(x, 1, z, Blocks.SANDSTONE_WALL); p.set(x, 2, z, x % 3 == 0 ? Blocks.SANDSTONE_SLAB : Blocks.AIR); }
        for (int z = 7; z <= 56; z++) for (int x : new int[]{6, 57}) { p.set(x, 1, z, Blocks.SANDSTONE_WALL); p.set(x, 2, z, z % 3 == 0 ? Blocks.SANDSTONE_SLAB : Blocks.AIR); }
        for (int[] q : new int[][]{{6, 6}, {57, 6}, {6, 57}, {57, 57}}) { p.pillar(q[0], 1, 3, q[1], Blocks.OAK_FENCE); p.lantern(q[0], 4, q[1], false); }
        // entrance: sign, gate posts, torches
        for (int x : new int[]{27, 37}) { p.pillar(x, 1, 3, 6, Blocks.DARK_OAK_FENCE); p.lantern(x, 4, 6, false); }
        p.fill(27, 4, 6, 37, 4, 6, Blocks.DARK_OAK_PLANKS);
        p.wallSign(30, 4, 5, N, Blocks.DARK_OAK_WALL_SIGN, "THE DUST", "RECKONING", "", "KEEP OUT");
        p.wallSign(34, 4, 5, N, Blocks.DARK_OAK_WALL_SIGN, "NO TRESPASS", "ARMED CAMP", "", "");
        // tents (local x 0..6 across, z 0..6 along): orange/brown wool A-frames, open at both ends
        int[][] tents = {{12, 12}, {12, 26}, {12, 40}, {45, 12}, {45, 40}};
        Block[] cols = {Blocks.BROWN_WOOL, Blocks.ORANGE_TERRACOTTA, Blocks.GRAY_WOOL, Blocks.BROWN_WOOL, Blocks.YELLOW_TERRACOTTA};
        for (int i = 0; i < tents.length; i++) tent(p, tents[i][0], tents[i][1], cols[i], i);
        // central fire pit with log seats
        for (int x = 29; x <= 34; x++) for (int z = 29; z <= 34; z++) if (Math.hypot(x - 31.5, z - 31.5) < 3.4) p.set(x, 0, z, Blocks.COBBLESTONE);
        p.set(31, 1, 31, Blocks.CAMPFIRE); p.set(32, 1, 32, Blocks.CAMPFIRE); p.set(31, 1, 32, Blocks.CAMPFIRE); p.set(32, 1, 31, Blocks.CAMPFIRE);
        p.log(27, 1, 31, Blocks.OAK_LOG, Direction.Axis.Z); p.log(36, 1, 32, Blocks.OAK_LOG, Direction.Axis.Z); p.log(31, 1, 27, Blocks.OAK_LOG, Direction.Axis.X); p.log(32, 1, 36, Blocks.OAK_LOG, Direction.Axis.X);
        // loot chest tent in the north-east: supply chest + barrels + crates
        p.fill(40, 1, 24, 48, 1, 24, Blocks.SANDSTONE_WALL); p.fill(40, 1, 32, 48, 1, 32, Blocks.SANDSTONE_WALL);
        p.fill(40, 1, 25, 40, 1, 31, Blocks.SANDSTONE_WALL); p.fill(48, 1, 25, 48, 1, 31, Blocks.SANDSTONE_WALL);
        p.air(44, 1, 24);
        p.fill(40, 2, 24, 48, 2, 32, Blocks.AIR);
        p.fill(40, 3, 24, 48, 3, 32, Blocks.RED_TERRACOTTA);  // flat canvas roof
        for (int x = 40; x <= 48; x += 4) for (int z : new int[]{24, 32}) if (x != 44 || z != 24) p.set(x, 2, z, Blocks.OAK_FENCE);   // combbuild: posts, the canvas floated
        for (int x : new int[]{40, 48}) p.set(x, 2, 28, Blocks.OAK_FENCE);
        p.lantern(44, 2, 28, true);
        p.set(46, 1, 30, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, W), lv -> fillLoot(lv, p.wp(46, 1, 30)));
        p.set(46, 1, 28, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, W), lv -> fillLoot(lv, p.wp(46, 1, 28)));
        p.barrel(42, 1, 30, N); p.barrel(42, 1, 28, N); p.barrel(43, 1, 30, N);
        p.set(41, 1, 26, Blocks.HAY_BLOCK); p.set(42, 1, 26, Blocks.HAY_BLOCK);
        // watchtower (NE corner of the yard): 4 legs, platform, rail, roof, ladder
        int tx = 50, tz = 50;
        for (int[] q : new int[][]{{tx, tz}, {tx + 4, tz}, {tx, tz + 4}, {tx + 4, tz + 4}}) p.pillar(q[0], 1, 10, q[1], Blocks.DARK_OAK_LOG);
        p.fill(tx, 10, tz, tx + 4, 10, tz + 4, Blocks.DARK_OAK_PLANKS);
        for (int i = 0; i <= 4; i++) { p.set(tx + i, 11, tz, Blocks.DARK_OAK_FENCE); p.set(tx + i, 11, tz + 4, Blocks.DARK_OAK_FENCE); p.set(tx, 11, tz + i, Blocks.DARK_OAK_FENCE); p.set(tx + 4, 11, tz + i, Blocks.DARK_OAK_FENCE); }
        for (int y = 1; y <= 10; y++) p.set(tx + 2, y, tz - 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, S));
        p.air(tx + 2, 10, tz - 1); p.set(tx + 2, 10, tz - 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, S));
        p.air(tx + 2, 10, tz);   // hatch
        for (int[] q : new int[][]{{tx, tz}, {tx + 4, tz}, {tx, tz + 4}, {tx + 4, tz + 4}}) p.pillar(q[0], 11, 13, q[1], Blocks.DARK_OAK_FENCE);
        p.fill(tx - 1, 14, tz - 1, tx + 5, 14, tz + 5, Blocks.DARK_OAK_SLAB);
        p.lantern(tx + 2, 13, tz + 2, true);
        // sandbag nests with a barrel
        for (int[] q : new int[][]{{20, 8}, {42, 8}}) { p.fill(q[0], 1, q[1], q[0] + 3, 1, q[1], Blocks.SANDSTONE_WALL); p.set(q[0], 1, q[1] + 1, Blocks.SANDSTONE_WALL); p.set(q[0] + 3, 1, q[1] + 1, Blocks.SANDSTONE_WALL); p.barrel(q[0] + 1, 1, q[1] + 2, N); }
        // parked wreck-trucks beside the gate (block hulls: black body, glass cab)
        truck(p, 10, 50, Blocks.BLACK_CONCRETE, Blocks.RED_TERRACOTTA);
        truck(p, 22, 50, Blocks.GRAY_CONCRETE, Blocks.BROWN_TERRACOTTA);
        // lamp posts on the path from the gate to the fire
        for (int z = 10; z <= 26; z += 8) { p.pillar(26, 1, 3, z, Blocks.OAK_FENCE); p.lantern(26, 4, z, false); p.pillar(38, 1, 3, z, Blocks.OAK_FENCE); p.lantern(38, 4, z, false); }
    }

    static void tent(Plot p, int x0, int z0, Block wool, int i) {
        int[] h = {1, 2, 3, 4, 3, 2, 1};
        for (int dx = 0; dx < 7; dx++) for (int dz = 0; dz < 7; dz++) {
            int top = h[dx];
            for (int y = 1; y <= top; y++) {
                boolean shell = (y == top) || dx == 0 || dx == 6;
                int inner = dx <= 3 ? dx : 6 - dx;                  // interior carved below the roof line
                shell = y == top;
                p.set(x0 + dx, y, z0 + dz, shell ? wool.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
        }
        for (int dx = 1; dx <= 5; dx++) for (int dz = 0; dz < 7; dz++) for (int y = 1; y < h[dx]; y++) p.air(x0 + dx, y, z0 + dz);
        p.lantern(x0 + 3, 3, z0 + 3, true);
        p.bed(x0 + 1, 1, z0 + 5, Direction.SOUTH, net.minecraft.world.item.DyeColor.RED);
        p.barrel(x0 + 5, 1, z0 + 1, Direction.UP);
        p.set(x0 + 5, 1, z0 + 4, Blocks.HAY_BLOCK);
        p.set(x0 + 3, 1, z0 + 1, Blocks.RED_CARPET);
    }

    static void truck(Plot p, int x0, int z0, Block body, Block cab) {
        p.fill(x0, 1, z0, x0 + 3, 2, z0 + 6, body);                 // cargo box
        p.fill(x0, 1, z0 + 7, x0 + 3, 2, z0 + 9, cab);              // cab
        p.fill(x0 + 1, 2, z0 + 9, x0 + 2, 2, z0 + 9, Blocks.GLASS_PANE);
        p.fill(x0 + 1, 3, z0 + 7, x0 + 2, 3, z0 + 8, cab);
        for (int z : new int[]{z0 + 1, z0 + 8}) for (int x : new int[]{x0 - 1, x0 + 4}) p.set(x, 0, z, Blocks.BLACK_CONCRETE);
        p.set(x0, 1, z0 + 10, Blocks.REDSTONE_LAMP); p.set(x0 + 3, 1, z0 + 10, Blocks.REDSTONE_LAMP);
        p.air(x0 + 1, 1, z0 + 6); p.air(x0 + 2, 1, z0 + 6); p.air(x0 + 1, 2, z0 + 6); p.air(x0 + 2, 2, z0 + 6);
        p.fill(x0 + 1, 1, z0 + 1, x0 + 2, 1, z0 + 5, Blocks.AIR); p.fill(x0 + 1, 2, z0 + 1, x0 + 2, 2, z0 + 5, Blocks.AIR);
        p.barrel(x0 + 1, 1, z0 + 2, Direction.UP); p.barrel(x0 + 2, 1, z0 + 4, Direction.UP);
        p.lantern(x0 + 1, 2, z0 + 3, true);
    }

    static void fillLoot(ServerLevel lv, BlockPos pos) {
        if (!(lv.getBlockEntity(pos) instanceof ChestBlockEntity ch)) return;
        Random r = new Random(pos.asLong());
        int slot = 0;
        for (ItemStack s : Loot.cargo(lv.random)) if (slot < 26) ch.setItem(slot++ , s);
        for (int i = 0; i < 3; i++) if (slot < 27) ch.setItem(slot++, net.indcomplex.security.SecItems.cash(400 + r.nextInt(900)));
        if (slot < 27) ch.setItem(slot++, Jewelry.stolen(Jewelry.WATCH.get(), 1 + r.nextInt(2)));
        if (slot < 27) ch.setItem(slot, Jewelry.stolen(Jewelry.NECKLACE.get(), 1));
        ch.setChanged();
    }

    // ------------------------------------------------------------------ guards: 6 posts, a dead guard comes back after the config time
    public static void died(ServerLevel l, long centre, int slot) {
        CrimeData d = CrimeData.get(l.getServer());
        CrimeData.Camp c = d.campAt(BlockPos.of(centre));
        if (c == null || slot < 0 || slot >= SLOTS) return;
        c.slotDue[slot] = l.getGameTime() + CrimeConfig.guardRespawnTicks(); d.setDirty();
    }

    static void spawnSlot(ServerLevel lv, CrimeData.Camp c, int slot) {
        BlockPos ctr = BlockPos.of(c.centre);
        int x = ctr.getX() + POSTS[slot][0], z = ctr.getZ() + POSTS[slot][1];
        int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        Insurgent e = CrimeEntities.INSURGENT.get().create(lv);
        if (e == null) return;
        e.moveTo(x + 0.5, y, z + 0.5, lv.random.nextFloat() * 360f, 0);
        e.campCentre = c.centre; e.campSlot = slot;
        e.setup(Insurgent.DUST, "raider", new BlockPos(x, y, z));
        e.setPersistenceRequired();
        e.finalizeSpawn(lv, lv.getCurrentDifficultyAt(e.blockPosition()), MobSpawnType.STRUCTURE, null);
        lv.addFreshEntity(e);
    }

    /** Every 5 s: replace guards whose timer ran out (only while a player is near), and now and then look for a desert spot. */
    static void tick(MinecraftServer s) { tick(s, false); }
    static void tick(MinecraftServer s, boolean ignoreNear) {
        ServerLevel ow = s.overworld();
        long gt = ow.getGameTime();
        CrimeData d = CrimeData.get(s);
        for (CrimeData.Camp c : d.camps) {
            BlockPos ctr = BlockPos.of(c.centre);
            boolean near = false;
            for (ServerPlayer p : ow.players()) if (p.blockPosition().distSqr(ctr) < 110 * 110) { near = true; break; }
            if ((!near && !ignoreNear) || !net.indcomplex.core.ChunkGate.has(ow, ctr)) continue;
            var alive = ow.getEntitiesOfClass(Insurgent.class, new net.minecraft.world.phys.AABB(ctr).inflate(40, 30, 40), e -> e.campCentre == c.centre);
            for (int i = 0; i < SLOTS; i++) {
                if (c.slotDue[i] > gt) continue;
                final int slot = i;
                if (alive.stream().noneMatch(e -> e.campSlot == slot)) spawnSlot(ow, c, i);
            }
        }
        if (CrimeConfig.camps() && gt >= nextFind && d.camps.size() < 3 && !ow.players().isEmpty()) {
            nextFind = gt + 600;
            for (ServerPlayer p : ow.players()) if (findAndBuild(ow, p)) break;
        }
    }

    static boolean desert(ServerLevel lv, BlockPos p) {
        var b = lv.getBiome(p);
        return b.is(Biomes.DESERT) || b.is(BiomeTags.IS_BADLANDS);
    }

    /** A desert spot 60-120 blocks from a player standing in or near a desert, far from every other structure. */
    static boolean findAndBuild(ServerLevel lv, ServerPlayer pl) {
        CrimeData d = CrimeData.get(lv.getServer());
        Random r = new Random(lv.getGameTime() ^ pl.getUUID().hashCode());
        for (int tries = 0; tries < 10; tries++) {
            double a = r.nextDouble() * Math.PI * 2; int dist = 60 + r.nextInt(70);
            int x = pl.getBlockX() + (int) (Math.cos(a) * dist), z = pl.getBlockZ() + (int) (Math.sin(a) * dist);
            boolean loaded = true;
            for (int dx = -32; dx <= 32 && loaded; dx += 32) for (int dz = -32; dz <= 32; dz += 32) if (lv.getChunkSource().getChunkNow((x + dx) >> 4, (z + dz) >> 4) == null) { loaded = false; break; }
            if (!loaded) continue;
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE; boolean ok = true; int[] ys = new int[9]; int k = 0;
            for (int dx = -30; dx <= 30 && ok; dx += 30) for (int dz = -30; dz <= 30; dz += 30) {
                int g = Builder.ground(lv, x + dx, z + dz);
                if (g == Integer.MIN_VALUE) { ok = false; break; }
                lo = Math.min(lo, g); hi = Math.max(hi, g); ys[k++] = g;
            }
            if (!ok || hi - lo > 6) continue;
            BlockPos ctr = new BlockPos(x, ys[4], z);
            if (!desert(lv, ctr)) continue;
            BoundingBox box = new BoundingBox(x - 40, -64, z - 40, x + 40, 320, z + 40);
            if (Hooks.reserved(box) || TownData.get(lv).overlaps(box) || net.indcomplex.core.Planned.taken(lv, box) || net.indcomplex.underworld.KeepOut.near(lv, box)) continue;
            boolean far = true;
            for (CrimeData.Camp c : d.camps) if (BlockPos.of(c.centre).distSqr(ctr) < 300 * 300) far = false;
            if (!far) continue;
            try { if (!Hooks.findStructures.nearby(lv, ctr, 220).isEmpty()) continue; } catch (Exception ignored) { }
            BlockPos tc = Hooks.townCenter.get(lv);
            if (tc != null && tc.distSqr(ctr) < 300 * 300) continue;
            build(lv, ctr, "Dust Reckoning camp");
            return true;
        }
        return false;
    }
}
