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
import net.indcomplex.world.Canvas;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.SpawnRoads;
import net.indcomplex.world.plan.Plan;
import net.indcomplex.world.plan.PlanBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

public final class LotTrees {
    private LotTrees() {}
    private static final int VERSION = 1;
    private static final int UP = 40, MAX_LOGS = 40000, PER_TICK = 2000, ONE_TREE = 100;
    private static int spentTick, spent;
    /** A chunk that had a player near it for longer than this (ticks) keeps every listed block: somebody may have built there. */
    private static final long PLAYER_TICKS = 1200;
    /** No neighbour updates and no drops: nothing lies around afterwards. What loses its support is taken away by {@link #remove}. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** One plan building that is for sale: its box and how to draw its design. */
    record Design(BoundingBox box, String nation, Plan plan, long seed, int index, int x0, int y, int z0, int size, Rotation rot) {}

    static void register(ServerLevel ow, List<Design> forSale, List<Design> houses) {
        // config/indcomplex-common.toml, [property] cleanOldBuildings. Off: only the tree pass of unsold lots no player spent time at.
        // Nothing of the rest is marked done while off (its own keys), so turning it on later runs it all at the next start.
        boolean clean = net.indcomplex.core.Config.cleanOldBuildings();
        List<Design> designs = new ArrayList<>(forSale);
        designs.addAll(houses);
        PropertyData d = PropertyData.get(ow);
        List<Claim> all = claims(d);
        // town houses that are nobody's and not for sale carried the same trees: swept like an unsold lot
        for (Design g : houses) {
            Claim c = new Claim(Claim.Kind.EXT, -1);
            BoundingBox b = g.box();
            c.x0 = b.minX() + 1; c.z0 = b.minZ() + 1; c.x1 = b.maxX() - 1; c.z1 = b.maxZ() - 1;
            c.y0 = g.y(); c.y1 = b.maxY();
            c.lotKind = "town house"; c.key = "house_" + c.x0 + "_" + c.z0;
            all.add(c);
        }
        // the lots of an estate quarter move when an old quarter is rebuilt: one looked at before that stood somewhere else
        java.util.Set<String> estates = new java.util.HashSet<>();
        for (Claim c : d.exts) if (c.lotKind.equals("factory") && c.key.endsWith("_0")) estates.add(c.key.substring(0, c.key.length() - 2));
        int n = 0;
        for (Claim c : all) {
            if (c.owner != null || c.lotKind.endsWith("_claim")) continue;
            String at = c.key.lastIndexOf('_') > 0 && estates.contains(c.key.substring(0, c.key.lastIndexOf('_'))) ? "@" + c.x0 + "_" + c.z0 : "";
            String key = (clean ? "trees031c:" : "trees031:") + c.kind + ":" + (c.key.isEmpty() ? String.valueOf(c.id) : c.key) + at;
            if (SafeSwap.version(ow, key) >= VERSION) continue;
            int y = c.y0 != 0 || c.y1 != 0 ? c.y0 : Integer.MIN_VALUE;
            n++;
            int[] tick = {Math.floorMod(key.hashCode(), 40)};
            java.util.function.BooleanSupplier[] job = {null};
            SpawnRoads.poll(() -> {
                if (!ow.getServer().isRunning()) return true;
                if (job[0] != null) {   // the removal of one lot runs over as many ticks as it needs
                    try { return job[0].getAsBoolean(); }
                    catch (Exception ex) { IndComplex.LOG.error("lot trees: {} failed, tried again at the next start", key, ex); return true; }
                }
                if (++tick[0] % 40 != 0) return false;
                if (ow.getScoreboard().getObjective("indc_debris_hold") != null) return false;
                for (int cx = (c.x0 - 2) >> 4; cx <= (c.x1 + 2) >> 4; cx++) for (int cz = (c.z0 - 2) >> 4; cz <= (c.z1 + 2) >> 4; cz++)
                    if (ow.getChunkSource().getChunkNow(cx, cz) == null || !ow.areEntitiesLoaded(ChunkPos.asLong(cx, cz))) return false;
                try {
                    if (!clean && visited(ow, c)) return true;   // left as it is, and not marked done
                    if (clean && c.owner == null) soil(ow, c, y, designs);
                    if (c.owner == null) job[0] = sweep(ow, c, y, designs, key);
                    if (job[0] != null) return false;
                    SafeSwap.done(ow, key, VERSION);
                } catch (Exception ex) { IndComplex.LOG.error("lot trees: {} failed, tried again at the next start", key, ex); }
                return true;
            });
        }
        IndComplex.LOG.info("lot trees: {} unsold lots to check for wild trees", n);
        plants(ow, all.stream().filter(c -> !c.lotKind.equals("town house")).toList(), designs, "lot");
        plants(ow, all.stream().filter(c -> c.lotKind.equals("town house")).toList(), designs, "house");
        if (clean) debris(ow, d, designs);
    }

    /**
     * Wild plants an old build left standing in rooms (dead bushes, vines, grass, flowers): once per building that is nobody's. A plant goes only
     * where the design has air (no earlier design puts a plant there either), inside the design's walls and under its roof. A building a player
     * may have used is left alone and not marked done: a chunk of it was inhabited longer than {@link #PLAYER_TICKS}, a container in it holds
     * items, or it holds a block entity the design does not place. Vines that spread in again later stay: this is not a repeating cleaner.
     */
    private static void plants(ServerLevel ow, List<Claim> buildings, List<Design> designs, String what) {
        int n = 0;
        for (Claim c : buildings) {
            if (c.owner != null || c.lotKind.endsWith("_claim") || c.y0 == 0 && c.y1 == 0) continue;
            String key = "plants031" + what + ":" + c.kind + ":" + name(c);
            if (SafeSwap.version(ow, key) >= VERSION) continue;
            n++;
            int[] tick = {Math.floorMod(key.hashCode(), 40)};
            SpawnRoads.poll(() -> {
                if (!ow.getServer().isRunning()) return true;
                if (++tick[0] % 40 != 0) return false;
                if (ow.getScoreboard().getObjective("indc_debris_hold") != null) return false;
                for (int cx = (c.x0 - 2) >> 4; cx <= (c.x1 + 2) >> 4; cx++) for (int cz = (c.z0 - 2) >> 4; cz <= (c.z1 + 2) >> 4; cz++)
                    if (ow.getChunkSource().getChunkNow(cx, cz) == null) return false;
                try { if (weed(ow, c, designs)) SafeSwap.done(ow, key, VERSION); }
                catch (Exception ex) { IndComplex.LOG.error("{} plants: {} failed, tried again at the next start", what, key, ex); }
                return true;
            });
        }
        IndComplex.LOG.info("{} plants: {} buildings to check for wild plants", what, n);
    }

    /** false = a player may have used the building: nothing was touched. */
    private static boolean weed(ServerLevel lv, Claim c, List<Design> designs) {
        BlockPos mid = new BlockPos((c.x0 + c.x1) / 2, c.y0 + 1, (c.z0 + c.z1) / 2);
        Design g = designs.stream().filter(x -> x.box().isInside(mid)).findFirst().orElse(null);
        if (g == null) return true;
        List<Claim> claims = claims(PropertyData.get(lv));
        int top = Math.min(c.y0 + 16, g.box().maxY());
        List<BlockPos> found = new ArrayList<>();
        for (int y = top; y > c.y0; y--) for (int x = c.x0 + 1; x < c.x1; x++) for (int z = c.z0 + 1; z < c.z1; z++) {
            BlockPos p = new BlockPos(x, y, z);
            if (wildPlant(lv.getBlockState(p)) && !sold(claims, p)) found.add(p);
        }
        if (found.isEmpty()) return true;
        if (visited(lv, c)) { IndComplex.LOG.info("plants: {} keeps {} plants, a player spent time there", name(c), found.size()); return false; }
        Map<BlockPos, BlockState> now = states(lv, g);
        for (BlockPos p : BlockPos.betweenClosed(c.x0, c.y0 + 1, c.z0, c.x1, top, c.z1)) {
            net.minecraft.world.level.block.entity.BlockEntity be = lv.getBlockEntity(p);
            if (be == null || be instanceof ForSaleSignBE) continue;
            boolean items = !be.saveWithoutMetadata(lv.registryAccess()).getList("Items", 10).isEmpty();
            if (items || !lv.getBlockState(p).is(now.getOrDefault(p, Blocks.AIR.defaultBlockState()).getBlock())) {
                IndComplex.LOG.info("plants: {} keeps {} plants, {} at {}", name(c), found.size(), items ? "items stored" : "a block the design does not place", p.toShortString());
                return false;
            }
        }
        List<Map<BlockPos, BlockState>> drawn = new ArrayList<>(List.of(now));
        for (String folder : new String[]{"arch_old030", "arch_old030r"}) {
            Map<BlockPos, BlockState> m = new HashMap<>();
            canvas(lv, g, folder).filter((p, s) -> { m.put(p.immutable(), s); return true; });
            drawn.add(m);
        }
        int gone = 0;
        for (BlockPos p : found) {
            BlockState is = lv.getBlockState(p);
            if (!wildPlant(is) || drawn.stream().anyMatch(m -> wildPlant(m.getOrDefault(p, Blocks.AIR.defaultBlockState())))) continue;
            if (!now.getOrDefault(p, Blocks.AIR.defaultBlockState()).isAir() || !indoors(now, g.box(), p)) continue;
            BlockState bed = now.getOrDefault(p.below(), Blocks.AIR.defaultBlockState());
            if (isSoil(bed) || bed.is(Blocks.MOSS_BLOCK)) continue;   // a bed of the design: somebody may plant there
            remove(lv, p, Blocks.AIR.defaultBlockState(), claims);
            gone++;
        }
        if (gone > 0) IndComplex.LOG.info("plants: {} ({}) lost {} wild plants", name(c), c.lotKind, gone);
        return true;
    }

    private static String name(Claim c) { return c.key.isEmpty() ? c.kind + " " + c.id : c.key; }

    /** Under the design's own roof, with a block of the design somewhere in all four directions. */
    private static boolean indoors(Map<BlockPos, BlockState> design, BoundingBox box, BlockPos p) {
        boolean roof = false;
        for (int up = p.getY() + 1; up <= box.maxY() && !roof; up++) roof = !design.getOrDefault(new BlockPos(p.getX(), up, p.getZ()), Blocks.AIR.defaultBlockState()).isAir();
        if (!roof) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            boolean wall = false;
            for (BlockPos q = p.relative(side); box.isInside(q) && !wall; q = q.relative(side)) wall = !design.getOrDefault(q, Blocks.AIR.defaultBlockState()).isAir();
            if (!wall) return false;
        }
        return true;
    }

    private static boolean wildPlant(BlockState s) {
        return s.is(Blocks.DEAD_BUSH) || s.is(Blocks.VINE) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN)
                || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.FLOWERS) && !s.is(BlockTags.LEAVES) || s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM);
    }

    /** Has a player spent time in any chunk of this lot? */
    private static boolean visited(ServerLevel lv, Claim c) {
        for (int cx = (c.x0 - 2) >> 4; cx <= (c.x1 + 2) >> 4; cx++) for (int cz = (c.z0 - 2) >> 4; cz <= (c.z1 + 2) >> 4; cz++)
            if (lv.getChunk(cx, cz).getInhabitedTime() > PLAYER_TICKS) return true;
        return false;
    }

    /** Puts the new state without drops; a neighbour that stood only because of the old block (torch, carpet) goes too, also without drops. */
    static void remove(ServerLevel lv, BlockPos p, BlockState back, List<Claim> claims) {
        List<BlockPos> held = new ArrayList<>();
        for (Direction side : Direction.values()) {
            BlockPos q = p.relative(side);
            BlockState s = lv.getBlockState(q);
            if (!s.isAir() && s.canSurvive(lv, q) && lv.getBlockEntity(q) == null && !sold(claims, q)) held.add(q);
        }
        lv.setBlock(p, back, QUIET);
        net.indcomplex.world.Litter.watch(lv, p);
        for (BlockPos q : held) {
            BlockState s = lv.getBlockState(q);
            if (!s.isAir() && !s.canSurvive(lv, q)) remove(lv, q, Blocks.AIR.defaultBlockState(), claims);
        }
    }

    /**
     * data/indcomplex/debris031_A.txt and _B.txt, one cell a line as "x y z block", all in unsold lots. A cell goes only if it still holds exactly
     * that block, has no block entity, touches no block entity the design does not place, lies in no sold claim and in a chunk no player spent time
     * in. What the current design puts there is placed instead.
     */
    private static void debris(ServerLevel ow, PropertyData d, List<Design> designs) {
        debris(ow, d, designs, "A");
        debris(ow, d, designs, "B");
    }

    private static void debris(ServerLevel ow, PropertyData d, List<Design> designs, String list) {
        Map<Long, Map<BlockPos, Block>> byChunk = new HashMap<>();
        try (java.io.InputStream in = LotTrees.class.getResourceAsStream("/data/indcomplex/debris031_" + list + ".txt")) {
            if (in == null) return;
            for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                String[] a = line.replaceFirst("#.*", "").trim().split("\\s+");
                if (a.length != 4) continue;
                BlockPos p = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
                Block b = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(a[3]));
                if (b != Blocks.AIR) byChunk.computeIfAbsent(ChunkPos.asLong(p), k -> new LinkedHashMap<>()).put(p, b);
            }
        } catch (Exception ex) { IndComplex.LOG.error("lot debris {}: the list could not be read", list, ex); return; }
        byChunk.forEach((chunk, cells) -> {
            String key = "debris031" + list + ":" + chunk;
            if (SafeSwap.version(ow, key) >= VERSION) return;
            ChunkPos cp = new ChunkPos(chunk);
            int[] tick = {Math.floorMod(key.hashCode(), 40)};
            Set<ChunkPos> reads = reads(cells, designs, cp);
            SpawnRoads.poll(() -> {
                if (!ow.getServer().isRunning()) return true;
                if (++tick[0] % 40 != 0) return false;
                // an operator can hold the pass back: /scoreboard objectives add indc_debris_hold dummy
                if (ow.getScoreboard().getObjective("indc_debris_hold") != null) return false;
                net.minecraft.world.level.chunk.LevelChunk loaded = ow.getChunkSource().getChunkNow(cp.x, cp.z);
                if (loaded == null || !ow.areEntitiesLoaded(chunk)) return false;
                boolean played = loaded.getInhabitedTime() > PLAYER_TICKS;
                // clearDebris must never wait for a chunk: all it reads is there, or it is tried at the next interval
                if (!played) for (ChunkPos r : reads) if (ow.getChunkSource().getChunkNow(r.x, r.z) == null) return false;
                try {
                    if (played)
                        IndComplex.LOG.info("lot debris {}: chunk {} skipped, a player spent time there ({} cells kept)", list, cp, cells.size());
                    else clearDebris(ow, d, cells, designs, list, cp);
                    SafeSwap.done(ow, key, VERSION);
                } catch (Exception ex) { IndComplex.LOG.error("lot debris {}: chunk {} failed, tried again at the next start", list, cp, ex); }
                return true;
            });
        });
    }

    /** The chunks {@link #clearDebris} reads: the list's own and its neighbours, and those of the box of every design a cell lies in. */
    private static Set<ChunkPos> reads(Map<BlockPos, Block> cells, List<Design> designs, ChunkPos cp) {
        Set<ChunkPos> out = new HashSet<>();
        ChunkPos.rangeClosed(cp, 1).forEach(out::add);
        for (Design g : designs) if (cells.keySet().stream().anyMatch(g.box()::isInside)) {
            BoundingBox b = g.box();
            ChunkPos.rangeClosed(new ChunkPos(b.minX() >> 4, b.minZ() >> 4), new ChunkPos(b.maxX() >> 4, b.maxZ() >> 4)).forEach(out::add);
        }
        return out;
    }

    private static void clearDebris(ServerLevel lv,PropertyData d, Map<BlockPos, Block> cells, List<Design> designs, String list, ChunkPos cp) {
        List<Claim> all = claims(d);
        Map<Design, Map<BlockPos, BlockState>> drawn = new HashMap<>();
        for (BlockPos p : cells.keySet()) for (Design g : designs) if (g.box().isInside(p)) drawn.computeIfAbsent(g, k -> states(lv, k));
        Set<Block> natural = new HashSet<>(cells.values());
        int missing = missing(lv, drawn.values(), cp);
        int gone = 0, differs = 0, entity = 0, owned = 0, beside = 0, outside = 0, design = 0;
        for (Map.Entry<BlockPos, Block> e : cells.entrySet()) {
            BlockPos p = e.getKey();
            BlockState s = lv.getBlockState(p);
            if (!s.is(e.getValue())) { differs++; continue; }
            if (lv.getBlockEntity(p) != null) { entity++; continue; }
            if (sold(all, p)) { owned++; continue; }
            boolean near = false;
            for (Direction side : Direction.values()) {
                BlockPos q = p.relative(side);
                if (lv.getBlockEntity(q) != null && !lv.getBlockState(q).is(wanted(drawn.values(), q).getBlock())) near = true;
            }
            if (near) { beside++; continue; }
            if (list.equals("B") && designs.stream().noneMatch(g -> g.box().inflatedBy(1).isInside(p))) { outside++; continue; }
            BlockState back = wanted(drawn.values(), p);
            if (back.getBlock() == s.getBlock()) { design++; continue; }
            remove(lv, p, back, all);
            gone++;
        }
        int left = 0;
        for (Map<BlockPos, BlockState> m : drawn.values()) for (Map.Entry<BlockPos, BlockState> e : m.entrySet()) {
            BlockPos p = e.getKey();
            if (p.getX() >> 4 == cp.x && p.getZ() >> 4 == cp.z && e.getValue().isAir() && natural.contains(lv.getBlockState(p).getBlock())) left++;
        }
        IndComplex.LOG.info("lot debris {}: chunk {} removed {}, skipped differs {} blockEntity {} sold {} besideBlockEntity {} outside {} design {}; designMissing {} -> {}, naturalLeft {}",
                list, cp, gone, differs, entity, owned, beside, outside, design, missing, missing(lv, drawn.values(), cp), left);
    }

    /** What the designs put at a cell (air where they place nothing). */
    private static BlockState wanted(Collection<Map<BlockPos, BlockState>> drawn, BlockPos p) {
        for (Map<BlockPos, BlockState> m : drawn) {
            BlockState s = m.get(p);
            if (s != null && !s.isAir()) return s;
        }
        return Blocks.AIR.defaultBlockState();
    }

    /** Cells of this chunk where a design places a block and there is none. */
    private static int missing(ServerLevel lv, Collection<Map<BlockPos, BlockState>> drawn, ChunkPos cp) {
        int n = 0;
        for (Map<BlockPos, BlockState> m : drawn) for (Map.Entry<BlockPos, BlockState> e : m.entrySet()) {
            BlockPos p = e.getKey();
            if (p.getX() >> 4 == cp.x && p.getZ() >> 4 == cp.z && !e.getValue().isAir() && lv.getBlockState(p).isAir()) n++;
        }
        return n;
    }

    private static Map<BlockPos, BlockState> states(ServerLevel lv, Design g) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        Canvas c = canvas(lv, g, null);
        c.filter((p, s) -> { out.put(p.immutable(), s); return true; });
        return out;
    }

    private static Canvas canvas(ServerLevel lv, Design g, String folder) {
        Canvas c = new Canvas(lv, g.box(), g.x0(), g.y(), g.z0(), g.size(), g.size(), g.rot(), lv.getSeed()).defer();
        c.autoLight = false; c.blendLand = false; c.skin = g.nation();
        net.indcomplex.world.arch.Tpl.oldFolder = folder;
        try { PlanBuilder.drawBuilding(c::set, g.plan(), g.seed(), g.index()); }
        finally { net.indcomplex.world.arch.Tpl.oldFolder = null; }
        return c;
    }

    /**
     * The same old recorder left dirt and grass standing in rooms that the lists did not reach: inside an unsold lot, under the building's own roof,
     * where the design places no soil, it goes. Never in a chunk a player spent time in, never next to a block entity the design does not place.
     */
    private static void soil(ServerLevel lv, Claim c, int floor, List<Design> designs) {
        if (floor == Integer.MIN_VALUE) return;
        BlockPos mid = new BlockPos((c.x0 + c.x1) / 2, floor + 1, (c.z0 + c.z1) / 2);
        Design g = designs.stream().filter(x -> x.box().isInside(mid)).findFirst().orElse(null);
        if (g == null) return;
        List<Claim> claims = claims(PropertyData.get(lv));
        Map<BlockPos, BlockState> design = null;
        int gone = 0;
        for (int x = c.x0 + 1; x < c.x1; x++) for (int z = c.z0 + 1; z < c.z1; z++) for (int y = floor + 1; y <= floor + 12; y++) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState is = lv.getBlockState(p);   // also a bare trunk left standing with its leaves already gone
            if (!isSoil(is) && !is.is(BlockTags.OVERWORLD_NATURAL_LOGS) || sold(claims, p) || lv.getChunkAt(p).getInhabitedTime() > PLAYER_TICKS) continue;
            if (design == null) design = states(lv, g);
            BlockState want = design.getOrDefault(p, Blocks.AIR.defaultBlockState());
            if (isSoil(want) && isSoil(is) || want.getBlock() == is.getBlock()) continue;
            boolean roof = false;
            for (int up = y + 1; up <= g.box().maxY() && !roof; up++) roof = !design.getOrDefault(new BlockPos(x, up, z), Blocks.AIR.defaultBlockState()).isAir();
            boolean near = false;
            for (Direction side : Direction.values()) {
                BlockPos q = p.relative(side);
                if (lv.getBlockEntity(q) != null && !lv.getBlockState(q).is(design.getOrDefault(q, Blocks.AIR.defaultBlockState()).getBlock())) near = true;
            }
            if (!roof || near) continue;
            remove(lv, p, want, claims);
            gone++;
        }
        if (gone > 0) IndComplex.LOG.info("lot soil: {} ({}) lost {} blocks of old ground and bare trunks", c.key.isEmpty() ? c.kind + " " + c.id : c.key, c.lotKind, gone);
    }

    private static boolean isSoil(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.PODZOL);
    }

    /** Every claim somebody may own: park lots, town lots and land deeds. */
    static List<Claim> claims(PropertyData d) {
        List<Claim> out = new ArrayList<>(d.lots.values());
        out.addAll(d.exts);
        out.addAll(d.deeds);
        return out;
    }

    /** In a sold claim, at any height. */
    static boolean sold(List<Claim> claims, BlockPos p) {
        for (Claim c : claims) if (c.owner != null && p.getX() >= c.x0 && p.getX() <= c.x1 && p.getZ() >= c.z0 && p.getZ() <= c.z1) return true;
        return false;
    }

    /** Finds the wild trees of one lot; returns the job that takes them away (null: there are none). */
    private static java.util.function.BooleanSupplier sweep(ServerLevel lv, Claim c, int floor, List<Design> designs, String key) {
        PropertyData data = PropertyData.get(lv);
        List<Claim> claims = claims(data);
        if (floor == Integer.MIN_VALUE) {   // park lots carry no height: the ground beside the lot
            floor = lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.x0 - 1, c.z0 - 1) - 1;
        }
        BoundingBox box = new BoundingBox(c.x0, floor + 1, c.z0, c.x1, Math.min(floor + UP, lv.getMaxBuildHeight() - 1), c.z1);
        Set<Block> leafKinds = new HashSet<>();
        List<BlockPos> leaves = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState s = lv.getBlockState(p);
            if (wildLeaf(s) && !sold(claims, p)) { leaves.add(p.immutable()); leafKinds.add(s.getBlock()); }
        }
        if (leaves.isEmpty()) return null;   // a timber beam with no wild leaves anywhere near is not a tree
        Map<BlockPos, Set<Block>> design = new HashMap<>();
        boolean found = false;
        for (Design g : designs) if (g.box().intersects(box)) { found = true; draw(lv, g, design); }
        boolean known = found;
        // natural logs joined (also corner to corner) to those leaves
        Set<BlockPos> logs = new HashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>();
        for (BlockPos p : leaves) for (BlockPos q : around(p)) if (!sold(claims, q) && wildLog(lv, q, box, design, leafKinds, known) && logs.add(q)) open.add(q);
        while (!open.isEmpty() && logs.size() < MAX_LOGS) {
            BlockPos p = open.poll();
            for (BlockPos q : around(p)) if (!sold(claims, q) && wildLog(lv, q, box, design, leafKinds, known) && logs.add(q)) open.add(q);
        }
        boolean all = open.isEmpty();
        keepDoubtful(lv, logs, leaves, designs, box, claims);
        // logs first: if the server stops in between, every trunk left still has its leaves and is found again
        List<BlockPos> order = new ArrayList<>(logs);
        if (all) order.addAll(leaves);   // over the limit the leaves stay, so the next start finds the rest
        Map<BlockPos, Set<Block>> own = design;
        String name = c.key.isEmpty() ? c.kind + " " + c.id : c.key;
        int[] next = {0};
        return () -> {
            int now = lv.getServer().getTickCount();
            if (now != spentTick) { spentTick = now; spent = 0; }
            while (next[0] < order.size() && spent < PER_TICK) {
                int i = next[0]++;
                BlockPos p = order.get(i);
                BlockState s = lv.getBlockState(p);
                boolean take = i < logs.size() ? s.is(BlockTags.OVERWORLD_NATURAL_LOGS) : wildLeaf(s) && !own.getOrDefault(p, Set.of()).contains(s.getBlock());
                if (!take) continue;
                List<Claim> sales = claims(PropertyData.get(lv));   // a lot may have been sold since the search
                if (sold(sales, p)) continue;
                remove(lv, p, Blocks.AIR.defaultBlockState(), sales);
                spent++;
            }
            if (next[0] < order.size()) return false;
            int left = 0;
            for (BlockPos p : leaves) if (wildLeaf(lv.getBlockState(p))) left++;
            IndComplex.LOG.info("lot trees: {} ({}) lost {} wild leaves and {} logs, {} leaves left, design {}", name, c.lotKind,
                    (all ? leaves.size() - left : 0), logs.size(), left, known ? "known" : "not known");
            if (all) SafeSwap.done(lv, key, VERSION);
            else IndComplex.LOG.warn("lot trees: {} has more than {} logs, more at the next start", name, MAX_LOGS);
            return true;
        };
    }

    /**
     * Where a player spent time, a connected group of logs goes only if it looks like one tree: at most {@link #ONE_TREE} logs, nothing touching it
     * but nature and the lot's own design, and no lying log away from a leaf crown. Every other group stays (somebody's cabin, log pile or farm).
     */
    private static void keepDoubtful(ServerLevel lv, Set<BlockPos> logs, List<BlockPos> leaves, List<Design> designs, BoundingBox box, List<Claim> claims) {
        boolean every = lv.getScoreboard().getObjective("indc_all_visited") != null;   // test switch, only ever more careful
        Set<BlockPos> crown = new HashSet<>(leaves);
        Set<BlockPos> seen = new HashSet<>(), keep = new HashSet<>();
        Map<Design, Map<BlockPos, BlockState>> drawn = new HashMap<>();
        for (BlockPos start : logs) {
            if (!seen.add(start)) continue;
            List<BlockPos> group = new ArrayList<>(List.of(start));
            for (int i = 0; i < group.size(); i++) for (BlockPos q : around(group.get(i))) if (logs.contains(q) && seen.add(q)) group.add(q);
            boolean visited = every;
            for (BlockPos p : group) if (!visited) visited = lv.getChunkAt(p).getInhabitedTime() > PLAYER_TICKS;
            if (visited && !oneTree(lv, group, logs, crown, designs, drawn)) keep.addAll(group);
        }
        if (keep.isEmpty()) return;
        logs.removeAll(keep);
        IndComplex.LOG.info("lot trees: {} logs near {} stay, a player spent time there and they are not one plain tree", keep.size(), keep.iterator().next().toShortString());
    }

    private static boolean oneTree(ServerLevel lv, List<BlockPos> group, Set<BlockPos> logs, Set<BlockPos> crown, List<Design> designs,
                                   Map<Design, Map<BlockPos, BlockState>> drawn) {
        if (group.size() > ONE_TREE) return false;
        for (BlockPos p : group) {
            BlockState own = lv.getBlockState(p);
            if (own.hasProperty(RotatedPillarBlock.AXIS) && own.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y
                    && BlockPos.betweenClosedStream(p.offset(-2, -2, -2), p.offset(2, 2, 2)).noneMatch(crown::contains)) return false;
            for (BlockPos q : around(p)) {
                if (logs.contains(q)) continue;
                BlockState s = lv.getBlockState(q);
                if (natural(s)) continue;
                boolean designed = false;
                for (Design g : designs) if (g.box().isInside(q)) {
                    BlockState want = drawn.computeIfAbsent(g, k -> states(lv, k)).get(q);
                    if (want != null && want.getBlock() == s.getBlock()) designed = true;
                }
                if (!designed) return false;
            }
        }
        return true;
    }

    /** What nature puts around a tree. Logs are not in here, and leaves only if they are not placed by a player. */
    private static boolean natural(BlockState s) {
        if (s.isAir() || wildLeaf(s)) return true;
        return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(BlockTags.FLOWERS) || s.is(Blocks.SNOW)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.GRAVEL) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN)
                || s.is(Blocks.LARGE_FERN) || s.is(Blocks.DEAD_BUSH) || s.is(Blocks.VINE) || s.is(Blocks.WATER) || s.is(Blocks.BEE_NEST);
    }

    private static boolean wildLeaf(BlockState s) {
        return s.is(BlockTags.LEAVES) && s.hasProperty(BlockStateProperties.PERSISTENT) && !s.getValue(BlockStateProperties.PERSISTENT);
    }

    /** A natural log inside the lot (one block of margin for a trunk in the wall line) that the design does not place itself. */
    private static boolean wildLog(ServerLevel lv, BlockPos p, BoundingBox b, Map<BlockPos, Set<Block>> design, Set<Block> leafKinds, boolean known) {
        if (p.getX() < b.minX() - 1 || p.getX() > b.maxX() + 1 || p.getZ() < b.minZ() - 1 || p.getZ() > b.maxZ() + 1 || p.getY() < b.minY() || p.getY() > b.maxY()) return false;
        BlockState s = lv.getBlockState(p);
        if (!s.is(BlockTags.OVERWORLD_NATURAL_LOGS)) return false;
        if (design.getOrDefault(p, Set.of()).contains(s.getBlock())) return false;
        if (known) return true;
        if (s.hasProperty(RotatedPillarBlock.AXIS) && s.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y) return false;
        String wood = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().replace("_log", "");
        for (Block leaf : leafKinds) if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(leaf).getPath().startsWith(wood)) return true;
        return false;
    }

    private static List<BlockPos> around(BlockPos p) {
        List<BlockPos> out = new ArrayList<>(26);
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) if (!q.equals(p)) out.add(q.immutable());
        return out;
    }

    /** The logs and leaves the lot's design places, drawn into memory only (current and earlier templates). */
    private static void draw(ServerLevel lv, Design g, Map<BlockPos, Set<Block>> out) {
        for (String folder : new String[]{null, "arch_old030", "arch_old030r"}) {
            Canvas c = canvas(lv, g, folder);
            c.filter((p, s) -> {
                if (s.is(BlockTags.OVERWORLD_NATURAL_LOGS) || s.is(BlockTags.LEAVES)) out.computeIfAbsent(p.immutable(), k -> new HashSet<>(2)).add(s.getBlock());
                return true;
            });
        }
    }
}
