/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Ground;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Planned;
import net.indcomplex.factions.MapSites;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.orders.Sites;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class TerrainMend {
    private TerrainMend() { }

    private static final int[][] NEVER = {{95, -34, 128, -5}, {356, -475, 388, -446}, {401, -246, 444, -203}, {-7440, -1424, -7233, -1073}};
    private static final TicketType<ChunkPos> TICKET = TicketType.create("indc_terrain", Comparator.comparingLong(ChunkPos::toLong), 100);
    private static final int FLAGS = 2 | 16, R = 12, MAX_FILL = 10;
    private static final int AIR = 0, SOIL = 1, WATER = 2, PLANT = 3, TREE = 4, BUILT = 5;

    private record Spot(String kind, int x0, int z0, int x1, int z1, int y) { }

    static final class Data extends SavedData {
        boolean run;
        int next;
        static Data get(ServerLevel ow) {
            return ow.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, (t, p) -> { Data d = new Data(); d.run = t.getBoolean("run"); d.next = t.getInt("next"); return d; }), "indc_terrain");
        }
        @Override public CompoundTag save(CompoundTag t, net.minecraft.core.HolderLookup.Provider p) { t.putBoolean("run", run); t.putInt("next", next); return t; }
    }

    // run state (not saved: after a restart the spot in hand is done again, which changes nothing that is already right)
    private static List<Spot> spots;
    private static List<int[]> roads;
    private static Deque<ChunkPos> todo;
    private static int waited, changed, total, claimedN, playerN, builtN, roadN, unsureN, spotsSkipped;

    public static void init() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> reset());
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("indc").then(Commands.literal("terrain")
                .requires(c -> c.hasPermission(2))
                .then(Commands.literal("run").executes(c -> { ServerLevel ow = c.getSource().getServer().overworld(); reset(); Data d = Data.get(ow); d.run = true; d.next = 0; d.setDirty(); c.getSource().sendSuccess(() -> Component.literal("terrain repair: running"), true); return 1; }))
                .then(Commands.literal("stop").executes(c -> { Data d = Data.get(c.getSource().getServer().overworld()); d.run = false; d.setDirty(); c.getSource().sendSuccess(() -> Component.literal("terrain repair: stopped"), true); return 1; }))
                .then(Commands.literal("status").executes(c -> { String s = status(c.getSource().getServer().overworld()); c.getSource().sendSuccess(() -> Component.literal(s), false); return 1; })))));
    }

    private static void reset() { spots = null; roads = null; todo = null; waited = pass = changed = total = claimedN = playerN = builtN = roadN = unsureN = spotsSkipped = 0; }

    private static String status(ServerLevel ow) {
        Data d = Data.get(ow);
        return "terrain repair: spot " + d.next + "/" + (spots == null ? "?" : spots.size()) + ", blocks changed " + total + ", columns left alone: claimed " + claimedN
                + ", player " + playerN + ", built " + builtN + ", road " + roadN + ", unsure " + unsureN + "; spots with something left " + spotsSkipped + (d.run ? "" : ", STOPPED");
    }

    private static List<Spot> load(ServerLevel ow) {
        List<Spot> out = new ArrayList<>();
        Path own = ow.getServer().getWorldPath(LevelResource.ROOT).resolve("indc_terrain_spots.json");
        try (Reader r = Files.exists(own) ? Files.newBufferedReader(own)
                : new InputStreamReader(Objects.requireNonNull(TerrainMend.class.getResourceAsStream("/data/indcomplex/terrain_spots.json")), StandardCharsets.UTF_8)) {
            for (JsonElement e : JsonParser.parseReader(r).getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                var b = o.getAsJsonArray("b");
                out.add(new Spot(o.get("k").getAsString(), b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(), b.get(3).getAsInt(), o.has("y") ? o.get("y").getAsInt() : 0));
            }
        } catch (Exception ex) { IndComplex.LOG.error("terrain: the list of places cannot be read", ex); }
        return out;
    }

    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % 2 != 0) return;
        ServerLevel ow = server.overworld();
        Data d = Data.get(ow);
        if (!d.run || !Lanes.on("terrain")) return;
        try { step(ow, d); }
        catch (Exception ex) { IndComplex.LOG.error("terrain: repair failed, stopped", ex); d.run = false; d.setDirty(); }
    }

    private static int left() { return claimedN + playerN + builtN + roadN + unsureN; }
    private static int spotChanged, spotLeft, pass, passChanged;
    private static int[] before;

    private static void step(ServerLevel ow, Data d) {
        if (spots == null) spots = load(ow);
        if (d.next >= spots.size()) { d.run = false; d.setDirty(); IndComplex.LOG.info("{}, COMPLETE", status(ow)); return; }
        Spot s = spots.get(d.next);
        if (todo == null) {
            todo = new ArrayDeque<>();
            int out = s.kind.equals("wall") ? MAX_FILL : 0;
            for (int cx = (s.x0 - out) >> 4; cx <= (s.x1 + out) >> 4; cx++) for (int cz = (s.z0 - out) >> 4; cz <= (s.z1 + out) >> 4; cz++) todo.add(new ChunkPos(cx, cz));
            if (pass == 0) { spotChanged = total; spotLeft = left(); }
            before = new int[]{claimedN, playerN, builtN, roadN, unsureN};
            passChanged = total; waited = 0;
        }
        ChunkPos c = todo.peekFirst();
        if (c == null) {
            // ground filled in one chunk can carry a slope on in a chunk done earlier: a wall is gone over until nothing changes
            if (s.kind.equals("wall") && total > passChanged && ++pass < 12) {
                claimedN = before[0]; playerN = before[1]; builtN = before[2]; roadN = before[3]; unsureN = before[4];
                todo = null;
                return;
            }
            if (left() > spotLeft) { spotsSkipped++; IndComplex.LOG.info("terrain: {} {},{} changed {}, left {} columns (claimed, player, built, road or unsure)", s.kind, s.x0, s.z0, total - spotChanged, left() - spotLeft); }
            todo = null; pass = 0; d.next++; d.setDirty();
            return;
        }
        ow.getChunkSource().addRegionTicket(TICKET, c, 1, c);
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (ow.getChunkSource().getChunkNow(c.x + a, c.z + b) == null) {
            if (++waited > 600) { IndComplex.LOG.warn("terrain: chunk {} did not load, skipped", c); unsureN++; todo.pollFirst(); waited = 0; }
            return;
        }
        todo.pollFirst(); waited = 0;
        chunk(ow, s, c);
    }

    private static int kind(BlockState s) {
        if (s.isAir()) return AIR;
        if (s.getBlock() instanceof LeavesBlock) return s.getValue(LeavesBlock.PERSISTENT) ? BUILT : PLANT;
        if (!s.getFluidState().isEmpty()) return WATER;
        if (s.is(BlockTags.OVERWORLD_NATURAL_LOGS)) return TREE;
        if (s.is(Blocks.LIGHT)) return BUILT;
        if (Ground.Blend.natural(s) || s.is(Blocks.STONE) || s.is(Blocks.RED_SAND) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)) return SOIL;
        if (s.is(BlockTags.SAPLINGS) || s.is(Blocks.SUGAR_CANE)) return BUILT;   // may be planted (bamboo and cactus: see planted())
        if (s.canBeReplaced() || s.is(BlockTags.FLOWERS) || s.is(Blocks.VINE) || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS) || s.is(Blocks.COCOA) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM)) return PLANT;
        return BUILT;
    }

    /** Bamboo outside a jungle and cactus outside dry country did not grow there by themselves. */
    private static boolean planted(ServerLevel ow, BlockState s, BlockPos p) {
        if (!s.is(Blocks.BAMBOO) && !s.is(Blocks.CACTUS)) return false;
        String b = ow.getBiome(p).unwrapKey().map(k -> k.location().getPath()).orElse("");
        return s.is(Blocks.BAMBOO) ? !b.contains("jungle") : !b.contains("desert") && !b.contains("badlands");
    }

    /** {y of the first ground, water or built block from the top, its kind, 1 if a tree trunk stands over it}. */
    private static int[] floor(ServerLevel ow, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int tree = 0;
        for (int y = ow.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > ow.getMinBuildHeight(); y--) {
            BlockState at = ow.getBlockState(p.set(x, y, z));
            int k = planted(ow, at, p) ? BUILT : kind(at);
            if (k == TREE) tree = 1;
            else if (k != AIR && k != PLANT) return new int[]{y, k, tree};
        }
        return new int[]{ow.getMinBuildHeight(), BUILT, tree};
    }

    private static boolean stony(ServerLevel ow, BlockPos p) {
        String b = ow.getBiome(p).unwrapKey().map(k -> k.location().getPath()).orElse("");
        for (String s : new String[]{"windswept", "stony", "peaks", "slopes", "badlands", "desert", "beach", "ocean", "river", "dripstone"}) if (b.contains(s)) return true;
        return false;
    }

    /** May this column be worked on? Counts the reason when not. */
    private static boolean free(ServerLevel ow, PlayerThings things, List<int[]> near, boolean[] built, int x, int z, int y) {
        for (int[] n : NEVER) if (x >= n[0] && x <= n[2] && z >= n[1] && z <= n[3]) { claimedN++; return false; }
        BoundingBox col = new BoundingBox(x, ow.getMinBuildHeight(), z, x, ow.getMaxBuildHeight() - 1, z);
        if (Hooks.claimed.test(col)) { claimedN++; return false; }
        BlockPos p = new BlockPos(x, y, z);
        if (things.keeps(p)) { playerN++; return false; }
        for (int dy = -3; dy <= MAX_FILL + 1; dy++) if (Sites.placedBy(ow, p.above(dy)) != null) { playerN++; return false; }
        for (int[] r : near) if (Planned.near(r, col)) { roadN++; return false; }
        int a = (x & 15) + 2, b = (z & 15) + 2;
        for (int i = a - 2; i <= a + 2; i++) for (int j = b - 2; j <= b + 2; j++) if (built[i * 20 + j]) { builtN++; return false; }
        return true;
    }

    private static void set(ServerLevel ow, BlockPos p, BlockState s) {
        if (ow.getBlockState(p) != s) { ow.setBlock(p, s, FLAGS); total++; }
    }

    private static void chunk(ServerLevel ow, Spot s, ChunkPos c) {
        int x0 = c.x << 4, z0 = c.z << 4;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        if (s.kind.equals("cocoa")) {
            p.set(s.x0, s.y, s.z0);
            BlockState at = ow.getBlockState(p);
            if (!at.is(Blocks.COCOA) || at.canSurvive(ow, p)) return;
            for (int[] n : NEVER) if (s.x0 >= n[0] && s.x0 <= n[2] && s.z0 >= n[1] && s.z0 <= n[3]) { claimedN++; return; }
            if (Hooks.claimed.test(new BoundingBox(p))) claimedN++;
            else if (Sites.placedBy(ow, p) != null) playerN++;
            else set(ow, p, Blocks.AIR.defaultBlockState());
            return;
        }
        if (roads == null) roads = MapSites.roadFootprints(ow);
        List<int[]> near = new ArrayList<>();
        for (int[] r : roads) if (Planned.near(r, new BoundingBox(x0, -64, z0, x0 + 15, 319, z0 + 15))) near.add(r);
        PlayerThings things = PlayerThings.find(ow, new BoundingBox(x0 - 4, ow.getMinBuildHeight(), z0 - 4, x0 + 19, ow.getMaxBuildHeight() - 1, z0 + 19));
        // every floor round the chunk is read before anything is changed
        int w = 16 + 2 * R;
        int[][] f = new int[w * w][];
        boolean[] built = new boolean[20 * 20];
        for (int i = 0; i < w; i++) for (int j = 0; j < w; j++) f[i * w + j] = floor(ow, x0 - R + i, z0 - R + j);
        for (int i = 0; i < 20; i++) for (int j = 0; j < 20; j++) built[i * 20 + j] = f[(i + R - 2) * w + j + R - 2][1] == BUILT;
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
            int x = x0 + i, z = z0 + j;
            int dx = Math.max(0, Math.max(s.x0 - x, x - s.x1)), dz = Math.max(0, Math.max(s.z0 - z, z - s.z1));
            int out = (int) Math.ceil(Math.hypot(dx, dz));   // blocks outside the spot's rectangle
            if (out > (s.kind.equals("wall") ? MAX_FILL : 0)) continue;
            int[] at = f[(i + R) * w + j + R];
            int y = at[0];
            if (at[1] != SOIL) continue;
            switch (s.kind) {
                case "stone" -> {
                    BlockState top = ow.getBlockState(p.set(x, y, z));
                    if (y < 63 || !(rock(top)) || stony(ow, p) || !free(ow, things, near, built, x, z, y)) continue;
                    set(ow, p.set(x, y, z), Blocks.GRASS_BLOCK.defaultBlockState());
                    for (int k = 1; k <= 2; k++) if (rock(ow.getBlockState(p.set(x, y - k, z)))) set(ow, p, Blocks.DIRT.defaultBlockState());
                    if (ow.getBiome(p.set(x, y + 1, z)).value().coldEnoughToSnow(p) && ow.getBlockState(p).isAir()) set(ow, p, Blocks.SNOW.defaultBlockState());
                }
                case "wall", "dip" -> {
                    int to = y;
                    if (s.kind.equals("dip")) to = Math.max(y, s.y);
                    else for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) {
                        int[] o = f[(i + R + a) * w + j + R + b];
                        // past the rectangle only ground inside it counts, so that the run-out cannot feed itself run after run
                        if (out > 0 && (x + a < s.x0 || x + a > s.x1 || z + b < s.z0 || z + b > s.z1)) continue;
                        if (o[1] == SOIL) to = Math.max(to, o[0] - Math.max(Math.abs(a), Math.abs(b)));
                    }
                    if (to - out <= y) continue;
                    if (at[2] == 1 || to - y > (s.kind.equals("dip") ? 16 : MAX_FILL)) { unsureN++; continue; }
                    to -= out;   // past the rectangle the slope runs out to the old ground, so the fill never ends in a new straight face
                    if (!free(ow, things, near, built, x, z, y)) continue;
                    boolean clear = true;
                    for (int k = y + 1; k <= to && clear; k++) { int q = kind(ow.getBlockState(p.set(x, k, z))); clear = q == AIR || q == PLANT; }
                    if (!clear) { unsureN++; continue; }
                    BlockState old = ow.getBlockState(p.set(x, y, z));
                    boolean sand = old.is(BlockTags.SAND);
                    BlockState skin = sand ? old : Blocks.GRASS_BLOCK.defaultBlockState(), under = sand ? old : Blocks.DIRT.defaultBlockState();
                    if (old.is(Blocks.GRASS_BLOCK)) set(ow, p, Blocks.DIRT.defaultBlockState());
                    for (int k = y + 1; k < to; k++) set(ow, p.set(x, k, z), k >= to - 3 ? under : Blocks.STONE.defaultBlockState());
                    set(ow, p.set(x, to, z), skin);
                    // the upper half of a tall plant that lost its lower half
                    if (ow.getBlockState(p.set(x, to + 1, z)).canBeReplaced() && !ow.getBlockState(p).isAir() && ow.getFluidState(p).isEmpty()) set(ow, p, Blocks.AIR.defaultBlockState());
                }
                default -> { }
            }
        }
    }

    private static boolean rock(BlockState s) {
        return !s.getFluidState().is(FluidTags.WATER) && (s.is(Blocks.STONE) || s.is(Blocks.GRANITE) || s.is(Blocks.DIORITE) || s.is(Blocks.COAL_ORE) || s.is(Blocks.IRON_ORE) || s.is(Blocks.COPPER_ORE));
    }
}
