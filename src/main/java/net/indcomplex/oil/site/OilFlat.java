/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.oil.Oil;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Oil LAND, second crew: after the trees, the pumpjack field of a sold plot becomes one flat area at one saved height, once per sale.
 * Natural ground above it goes, holes and water under it are filled down to solid ground, the edges slope (outside the plot over wild
 * ground, else inside), a generated hideout on the field is taken down. Anything a player could have placed stays standing on its base.
 * Rounds: 0 ground, 1 pumpjacks set to the level, 2 ground again. Loaded chunks only, 3 ms a tick, no drops, no neighbour updates.
 */
public final class OilFlat {
    private OilFlat() {}

    private static final long BUDGET_NANOS = 3_000_000L;
    /** width of the slope, outside the plot or inside it */
    private static final int SLOPE = 8;
    /** how far out loose leaves are tidied in the last round */
    private static final int TIDY = 14;
    /** the refinery floor is used while the field's middle height is this close to it */
    private static final int NEAR_FLOOR = 20;
    private static final int FILL_MOST = 48, FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final ResourceLocation HIDEOUT = ResourceLocation.fromNamespaceAndPath("indcomplex", "fence_hideout");

    static void tick(ServerTickEvent.Post e) {
        if (!Lanes.on("oil")) return;
        MinecraftServer server = e.getServer();
        ServerLevel ow = server.overworld();
        Flats flats = Flats.get(server);
        if (server.getTickCount() % 20 == 11) sales(server, ow, flats);
        long deadline = System.nanoTime() + BUDGET_NANOS;
        for (Map.Entry<String, Flat> x : flats.plots.entrySet()) {
            Flat f = x.getValue();
            OilPlots.Plot plot = OilPlots.plot(x.getKey());
            RefinerySite site = OilSites.get(server).sites.get(x.getKey());
            if (plot == null || site == null || f.round > 2 || server.getTickCount() < f.retry) continue;
            Claim deed = OilLand.claim(ow, plot);     // sold back, or sold again: the old crew stops at once
            if (deed == null || deed.id != f.claim) continue;
            if (!OilClear.done(server, x.getKey(), f.claim)) { f.retry = server.getTickCount() + 40; continue; }
            if (f.level == NONE) {
                f.level = decide(ow, plot);
                if (f.level == NONE) { f.retry = server.getTickCount() + 40; continue; }
                f.top = surface(ow, plot.field(), f.level);
                flats.setDirty();
                net.indcomplex.IndComplex.LOG.info("oil flat {}: field {} goes to y {}", x.getKey(), plot.field(), f.level);
            }
            if (!work(server, ow, plot, site, f, deadline, flats)) f.retry = server.getTickCount() + 20;
            if (System.nanoTime() >= deadline) break;
        }
    }

    private static void sales(MinecraftServer server, ServerLevel ow, Flats flats) {
        for (RefinerySite s : OilSites.get(server).sites.values()) {
            OilPlots.Plot plot = OilPlots.plot(s.plot);
            Claim c = plot == null ? null : OilLand.claim(ow, plot);
            if (c == null) continue;
            Flat f = flats.plots.get(s.plot);
            if (f == null || f.claim != c.id) {
                flats.plots.put(s.plot, f = new Flat(c.id));
                flats.setDirty();
            }
            boolean done = f.round > 2;
            if (done ? f.saidDone : f.told || f.level == NONE) continue;
            boolean heard = false;
            for (ServerPlayer pl : server.getPlayerList().getPlayers()) {
                if (!OilStaff.member(pl, s)) continue;
                pl.sendSystemMessage(Component.literal(done ? "[Oil plot] Your field is flat and open."
                        : "[Oil plot] A crew is levelling your field. Stay near and it goes on."));
                heard = true;
            }
            if (!heard) continue;
            if (done) f.saidDone = true;
            f.told = true;
            flats.setDirty();
        }
    }

    static final int NONE = Integer.MIN_VALUE;

    /** The saved field height of a plot, or null. The refinery builders use it for a pad ordered later. */
    static Integer level(MinecraftServer server, String plot) {
        Flat f = Flats.get(server).plots.get(plot);
        return f == null || f.level == NONE ? null : f.level;
    }

    /** The crew still has work on this field. */
    static boolean busy(MinecraftServer server, String plot) {
        Flat f = Flats.get(server).plots.get(plot);
        return f != null && f.round <= 2;
    }

    static BlockState top(MinecraftServer server, String plot) {
        Flat f = Flats.get(server).plots.get(plot);
        return f == null ? Blocks.GRASS_BLOCK.defaultBlockState() : f.top;
    }

    /** The refinery floor if the field lies near it, else the middle ground height (it moves the least). NONE while too little is loaded. */
    private static int decide(ServerLevel lv, OilPlots.Plot plot) {
        OilPlots.Rect r = plot.field();
        int floor = OilPlantData.get(lv.getServer()).plant(plot.id()).floor;
        Integer ordered = Facility.orderedFloor(lv.getServer(), plot.id());
        if (floor == OilPlantData.NONE && ordered != null) floor = ordered;
        List<Integer> heights = new ArrayList<>();
        int asked = 0;
        for (int x = r.x0() + 3; x <= r.x1(); x += 6)
            for (int z = r.z0() + 3; z <= r.z1(); z += 6) {
                asked++;
                if (ChunkGate.hasBlock(lv, x, z)) heights.add(ground(lv, x, z));
            }
        if (heights.size() * 2 < asked) return NONE;
        heights.sort(null);
        int mid = Math.max(heights.get(heights.size() / 2), ChunkGate.sea(lv));
        return floor != OilPlantData.NONE && Math.abs(floor - mid) <= NEAR_FLOOR ? floor : mid;
    }

    /** The highest ground block of a column, under trees and plants; water counts as not ground. */
    private static int ground(ServerLevel lv, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
        while (at.getY() > lv.getMinBuildHeight() && loose(lv.getBlockState(at))) at.move(0, -1, 0);
        return at.getY();
    }

    private static boolean loose(BlockState s) {
        return s.isAir() || s.canBeReplaced() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || OilClear.plant(s);
    }

    private static BlockState surface(ServerLevel lv, OilPlots.Rect r, int level) {
        Map<Block, Integer> seen = new HashMap<>();
        for (int x = r.x0() - 4; x <= r.x1() + 4; x += 12)
            for (int z = r.z0(); z <= r.z1() + 4; z += 12) {
                if (!ChunkGate.hasBlock(lv, x, z)) continue;
                BlockState s = lv.getBlockState(new BlockPos(x, ground(lv, x, z), z));
                if (s.is(Blocks.GRASS_BLOCK) || s.is(BlockTags.SAND)) seen.merge(s.getBlock(), 1, Integer::sum);
            }
        return seen.entrySet().stream().max(Map.Entry.comparingByValue()).map(en -> en.getKey().defaultBlockState())
                .orElse(Blocks.GRASS_BLOCK.defaultBlockState());
    }

    // ------------------------------------------------------------------ the rounds

    /** False when nothing loaded could be worked on. */
    private static boolean work(MinecraftServer server, ServerLevel lv, OilPlots.Plot plot, RefinerySite site, Flat f, long deadline, Flats flats) {
        if (f.round == 1) {
            if (!pumpjacks(server, lv, plot, site, f.level)) return false;
            f.round = 2;
            f.chunks.clear();
            flats.setDirty();
            return true;
        }
        OilPlots.Rect r = plot.field();
        int out = f.round == 2 ? TIDY : SLOPE;
        int cx0 = (r.x0() - out) >> 4, cz0 = (r.z0() - out) >> 4, nx = ((r.x1() + out) >> 4) - cx0 + 1, nz = ((r.z1() + out) >> 4) - cz0 + 1;
        Crew crew = new Crew(lv, plot, f.level, f.top, OilClear.own(lv, plot.box()), f.claim);
        if (f.round == 0) crew.movers.addAll(movers(lv, plot, site, f.level));
        boolean did = false;
        // go on where the last tick stopped: a chunk that must be tried again does not hold up the others
        for (int k = 0, n = nx * nz, start = f.step >= 0 ? f.step : f.next; k < n; k++) {
            int i = (start + k) % n;
            if (f.chunks.get(i)) continue;
            int cx = cx0 + i % nx, cz = cz0 + i / nx;
            if (!ChunkGate.around(lv, new BlockPos((cx << 4) + 8, 0, (cz << 4) + 8))) continue;
            if (f.step != i) { f.step = i; f.column = 0; f.missed = false; }
            did = true;
            crew.chunk(cx, cz);
            while (f.column < 256) {
                if (System.nanoTime() >= deadline) {
                    crew.entities(cx, cz);
                    return true;
                }
                int x = (cx << 4) + (f.column & 15), z = (cz << 4) + (f.column >> 4);
                f.column++;
                if (r.has(x, z)) f.missed |= !crew.field(x, z);
                else if (!plot.box().has(x, z)) {      // the rest of the plot is the refinery pad: left to its builders
                    int d = Math.max(Math.max(r.x0() - x, x - r.x1()), Math.max(r.z0() - z, z - r.z1()));
                    if (d <= SLOPE) crew.slope(x, z, d);
                    if (f.round == 2 && d <= TIDY) OilClear.fringe(lv, plot.box(), x, z);
                }
            }
            crew.entities(cx, cz);
            f.step = -1;
            f.next = i + 1;
            if (!f.missed) { f.chunks.set(i); flats.setDirty(); }
        }
        boolean all = true;
        for (int i = 0; i < nx * nz; i++) all &= f.chunks.get(i);
        if (all) {
            f.round++;
            f.chunks.clear();
            flats.setDirty();
        }
        return did;
    }

    /** The cells of the pumpjacks the next round will set to the level: the ground under them may go now. */
    private static List<Long> movers(ServerLevel lv, OilPlots.Plot plot, RefinerySite site, int level) {
        List<Long> out = new ArrayList<>();
        for (long key : site.pumpjacks) {
            BlockPos at = BlockPos.of(key);
            if (!plot.field().has(at.getX(), at.getZ()) || at.getY() == level + 1 || !ChunkGate.around(lv, at)) continue;
            BlockState st = lv.getBlockState(at);
            if (!st.is(Oil.PUMPJACK.get())) continue;
            for (BlockPos q : Multiblock.cells(at, st.getValue(MultiblockControllerBlock.FACING), Oil.PUMPJACK.get().type)) out.add(q.asLong());
        }
        return out;
    }

    /** Stays wherever it is found: anything built, and what looks wild but is also what a player farms, builds or stores with. */
    static boolean theirs(BlockState s) {
        if (OilClear.built(s)) return true;
        Block b = s.getBlock();
        if (b instanceof CropBlock || b instanceof StemBlock || b instanceof AttachedStemBlock || b instanceof FarmBlock) return true;
        if (b instanceof SaplingBlock && !s.is(Blocks.MANGROVE_PROPAGULE)) return true;
        // after the clearing crew a log that still stands was left on purpose (a stack, a cabin, a tree beside something built)
        if (s.is(BlockTags.OVERWORLD_NATURAL_LOGS) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.AMETHYST_BLOCK)) return true;
        String id = BuiltInRegistries.BLOCK.getKey(b).getPath();
        return id.startsWith("raw_") && id.endsWith("_block");
    }

    /** Sets every pumpjack of the site on the field to the level, with all it holds. False while one of them is not loaded. */
    private static boolean pumpjacks(MinecraftServer server, ServerLevel lv, OilPlots.Plot plot, RefinerySite site, int level) {
        boolean all = true;
        for (long key : new ArrayList<>(site.pumpjacks)) {
            BlockPos at = BlockPos.of(key);
            if (!plot.field().has(at.getX(), at.getZ()) || at.getY() == level + 1) continue;
            if (!ChunkGate.around(lv, at)) { all = false; continue; }
            BlockState st = lv.getBlockState(at);
            if (!st.is(Oil.PUMPJACK.get())) continue;
            if (move(lv, at, st, at.atY(level + 1))) {
                if (site.pumpjacks.remove(key)) site.pumpjacks.add(at.atY(level + 1).asLong());
                OilSites.get(server).setDirty();
            } else if (at.getY() > level + 1) {
                // something stands where it would go: it stays, on a neat solid base
                for (BlockPos q : Multiblock.cells(at, st.getValue(MultiblockControllerBlock.FACING), Oil.PUMPJACK.get().type)) {
                    if (q.getY() != at.getY()) continue;
                    for (BlockPos b = q.below(); b.getY() > level && loose(lv.getBlockState(b)) && !theirs(lv.getBlockState(b)); b = b.below()) lv.setBlock(b, Blocks.DIRT.defaultBlockState(), FLAGS);
                }
            }
        }
        return all;
    }

    /** Takes a pumpjack down without it noticing and stands the same one up again: block entity, facing and owner go with it. */
    static boolean move(ServerLevel lv, BlockPos from, BlockState st, BlockPos to) {
        if (!(lv.getBlockEntity(from) instanceof MultiblockBlockEntity be) || !(st.getBlock() instanceof MultiblockControllerBlock block)) return false;
        var facing = st.getValue(MultiblockControllerBlock.FACING);
        List<BlockPos> old = Multiblock.cells(from, facing, block.type);
        for (BlockPos q : Multiblock.cells(to, facing, block.type)) {
            if (!ChunkGate.around(lv, q) || q.getY() >= lv.getMaxBuildHeight()) return false;
            if (old.contains(q)) continue;
            BlockState s = lv.getBlockState(q);
            if (!s.isAir() && !(s.canBeReplaced() || loose(s) && !theirs(s))) return false;
        }
        CompoundTag tag = be.saveWithFullMetadata(lv.registryAccess());
        ShopRegistry shops = ShopRegistry.get(lv.getServer());
        var rec = shops.recs.get(lv.dimension().location() + "|" + from.asLong());
        lv.removeBlockEntity(from);            // no block entity = nothing is dropped, refunded or struck from the site
        lv.setBlock(from, Blocks.AIR.defaultBlockState(), FLAGS);
        for (BlockPos q : old)
            if (!q.equals(from) && lv.getBlockEntity(q) instanceof MachinePartBlockEntity p && from.equals(p.controller())) {
                lv.removeBlockEntity(q);
                lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
            }
        ShopRegistry.removed(lv, from);
        lv.setBlock(to, st, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        block.setPlacedBy(lv, to, st, null, new ItemStack(block));
        if (lv.getBlockEntity(to) instanceof MultiblockBlockEntity now) {
            now.loadWithComponents(tag, lv.registryAccess());
            now.sync();
        }
        if (rec != null) {
            rec.pos = to.immutable();
            shops.recs.put(lv.dimension().location() + "|" + to.asLong(), rec);
            shops.setDirty();
        }
        PumpMove.changed(lv, from, to);
        return true;
    }

    /** One tick's work on the ground. */
    static final class Crew {
        private final ServerLevel lv;
        private final OilPlots.Plot plot;
        private final int level, claim;
        private final BlockState top;
        private final BiPredicate<BlockPos, BlockState> ours;
        private final Map<Long, Integer> kept = new HashMap<>();
        private final Map<Long, Boolean> shut = new HashMap<>();
        /** cells of pumpjacks that are about to be moved */
        private final Set<Long> movers = new HashSet<>();
        private final List<BoundingBox> hideouts = new ArrayList<>();
        private final List<BlockPos> things = new ArrayList<>();

        Crew(ServerLevel lv, OilPlots.Plot plot, int level, BlockState top, BiPredicate<BlockPos, BlockState> ours, int claim) {
            this.lv = lv;
            this.plot = plot;
            this.level = level;
            this.top = top;
            this.ours = ours;
            this.claim = claim;
        }

        /** Looks up the hideout and the standing entities around a chunk before its columns are worked. */
        void chunk(int cx, int cz) {
            var structure = lv.registryAccess().registryOrThrow(Registries.STRUCTURE).get(HIDEOUT);
            if (structure != null)
                for (StructureStart s : lv.structureManager().startsForStructure(new ChunkPos(cx, cz), x -> x == structure)) {
                    BoundingBox b = s.getBoundingBox();
                    hideouts.add(new BoundingBox(b.minX() - 2, b.minY() - 2, b.minZ() - 2, b.maxX() + 2, b.maxY() + 6, b.maxZ() + 2));
                }
            things.clear();
            for (Entity e : lv.getEntities((Entity) null, around(cx, cz, 1), e -> standing(e) && !hideout(e.blockPosition())))
                things.add(e.blockPosition());
        }

        private AABB around(int cx, int cz, int out) {
            return new AABB((cx << 4) - out, lv.getMinBuildHeight(), (cz << 4) - out, (cx << 4) + 16 + out, lv.getMaxBuildHeight(), (cz << 4) + 16 + out);
        }

        /** A vehicle, stand or picture: somebody's, it keeps its ground. */
        private static boolean standing(Entity e) {
            return !(e instanceof Player || e instanceof Mob || e instanceof ItemEntity || e instanceof ExperienceOrb
                    || e instanceof Projectile || e instanceof Display);
        }

        private boolean hideout(BlockPos p) {
            for (BoundingBox b : hideouts) if (b.isInside(p) && plot.box().has(p.getX(), p.getZ())) return true;
            return false;
        }

        /** Somebody's block that has to stay. */
        private boolean built(BlockPos p, BlockState s) {
            if (!theirs(s) || s.is(Blocks.BEE_NEST) || ours.test(p, s)) return false;
            if (!hideout(p)) return true;
            // inside the generated hideout only an owned machine counts
            if (s.getBlock() instanceof MultiblockControllerBlock || lv.getBlockEntity(p) instanceof MachinePartBlockEntity) return true;
            var rec = s.hasBlockEntity() ? ShopRegistry.get(lv.getServer()).recs.get(lv.dimension().location() + "|" + p.asLong()) : null;
            return rec != null && rec.owner != null;
        }

        /** The lowest built thing above the level in this column. */
        private int kept(int x, int z) {
            return kept.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> {
                int low = Integer.MAX_VALUE;
                if (!ChunkGate.hasBlock(lv, x, z)) return low;
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > level; y--) {
                    BlockState s = lv.getBlockState(at.set(x, y, z));
                    // a pumpjack or unit that stays where it is keeps its ground too
                    if (built(at, s) || plot.field().has(x, z) && !movers.contains(at.asLong()) && ours.test(at, s)) low = y;
                }
                for (BlockPos t : things) if (t.getX() == x && t.getZ() == z && t.getY() > level) low = Math.min(low, t.getY());
                return low;
            });
        }

        /** A column of the field. False when something there has to be tried again. */
        boolean field(int x, int z) {
            int target = level;
            // the inside slope, only where the ground beyond the edge may not be shaped
            OilPlots.Rect r = plot.field();
            for (int[] edge : new int[][]{{x - r.x0() + 1, r.x0() - 1, z}, {r.x1() - x + 1, r.x1() + 1, z}, {z - r.z0() + 1, x, r.z0() - 1},
                    {r.z1() - z + 1, x, r.z1() + 1}}) {
                int k = edge[0];
                if (k > SLOPE || !ChunkGate.hasBlock(lv, edge[1], edge[2])) continue;
                // the refinery pad beside the field stands at its own floor; no step unless that floor is far off
                Integer pad = plot.box().has(edge[1], edge[2]) ? Facility.orderedFloor(lv.getServer(), plot.id()) : null;
                if (pad == null && plot.box().has(edge[1], edge[2])) continue;
                int g = pad != null ? pad : ground(lv, edge[1], edge[2]);
                if (Math.abs(g - level) <= k || Math.abs(g - level) > 64 || pad == null && !keepOut(edge[1], edge[2], g)) continue;
                target = Math.max(g - k, Math.min(g + k, target));
            }
            int base = Integer.MAX_VALUE;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) base = Math.min(base, kept(x + dx, z + dz));
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            boolean ok = true;
            for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > target; y--) {
                BlockState s = lv.getBlockState(at.set(x, y, z));
                if (s.isAir() || ours.test(at, s) || built(at, s)) continue;
                // under somebody's thing the ground stays as its base
                if (base != Integer.MAX_VALUE && y < base && !loose(s) && s.getFluidState().isEmpty() && !hideout(at)) continue;
                ok &= remove(at.immutable(), s, Blocks.AIR.defaultBlockState());
            }
            ok &= fill(x, z, target);
            return ok;
        }

        /** The level itself: surface block on top, solid ground all the way under it. */
        private boolean fill(int x, int z, int target) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, target, z);
            BlockState s = lv.getBlockState(at);
            boolean ok = true;
            if (ours.test(at, s)) return true;
            if (!loose(s) && s.getFluidState().isEmpty()) {
                if (built(at, s)) return true;
                if (!s.is(top.getBlock())) ok = remove(at.immutable(), s, top);
                return ok;
            }
            for (int y = target; y > target - FILL_MOST && y > lv.getMinBuildHeight(); y--) {
                s = lv.getBlockState(at.set(x, y, z));
                if (!loose(s) && s.getFluidState().isEmpty()) {
                    if (!hideout(at) || y < target - 12) break;
                }
                if (ours.test(at, s) || built(at, s)) break;
                ok &= remove(at.immutable(), s, y == target ? top : Blocks.DIRT.defaultBlockState());
            }
            return ok;
        }

        /** Ground beyond the plot that is not to be shaped: another's claim, or water, a road or anything built here or two blocks off. */
        private boolean keepOut(int x, int z, int ground) {
            Claim c = PropertyData.get(lv).claimAt(x, z);
            if (c != null && (c.kind != Claim.Kind.DEED || c.id != claim)) return true;
            // roads are part gravel and coarse dirt: the margin keeps those columns with their cobble and brick neighbours
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++)
                    if (blocked(x + dx, z + dz, Math.min(ground, level) - 2, dx == 0 && dz == 0)) return true;
            return false;
        }

        /** own = the column to be changed itself: there a log or water counts as well. */
        private boolean blocked(int x, int z, int down, boolean own) {
            if (!ChunkGate.hasBlock(lv, x, z)) return true;
            long key = BlockPos.asLong(x, own ? 1 : 0, z);
            Boolean seen = shut.get(key);
            if (seen != null) return seen;
            boolean no = false;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y >= down && !no; y--) {
                BlockState s = lv.getBlockState(at.set(x, y, z));
                if (own) no = !s.getFluidState().isEmpty() || s.is(Blocks.DIRT_PATH) || theirs(s) && !ours.test(at, s);
                else no = s.is(Blocks.DIRT_PATH) || OilClear.built(s) && !s.is(BlockTags.LOGS) && !ours.test(at, s);
            }
            shut.put(key, no);
            return no;
        }

        /** A column outside the plot, d blocks from the field: natural ground steeper than one in one is cut or filled to it. */
        void slope(int x, int z, int d) {
            if (plot.box().has(x, z)) return;
            int g = ground(lv, x, z);
            if (Math.abs(g - level) <= d || keepOut(x, z, g)) return;
            BlockState surface = lv.getBlockState(new BlockPos(x, g, z));
            BlockState cover = surface.is(BlockTags.SAND) || surface.is(Blocks.GRASS_BLOCK) ? surface : top;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            if (g > level + d) {
                for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > level + d; y--) {
                    BlockState s = lv.getBlockState(at.set(x, y, z));
                    if (!s.isAir()) remove(at.immutable(), s, Blocks.AIR.defaultBlockState());
                }
                remove(new BlockPos(x, level + d, z), lv.getBlockState(new BlockPos(x, level + d, z)), cover);
            } else {
                for (int y = level - d; y > g; y--) {
                    BlockState s = lv.getBlockState(at.set(x, y, z));
                    remove(at.immutable(), s, y == level - d ? cover : Blocks.DIRT.defaultBlockState());
                }
            }
        }

        /** Changes one block with no drops. A generated container's contents go to a barrel first; false when they cannot yet. */
        private boolean remove(BlockPos at, BlockState was, BlockState to) {
            if (was == to) return true;
            if (was.hasBlockEntity()) {
                BlockEntity be = lv.getBlockEntity(at);
                if (be != null) {
                    if (!save(be)) return false;
                    lv.removeBlockEntity(at);
                }
            }
            lv.setBlock(at, to, FLAGS);
            return true;
        }

        private boolean save(BlockEntity be) {
            if (be instanceof RandomizableContainer r && r.getLootTable() != null) {
                r.setLootTable(null);
                return true;
            }
            if (be instanceof Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    if (c.getItem(i).isEmpty()) continue;
                    if (!stow(c.getItem(i).copy())) return false;
                    c.setItem(i, ItemStack.EMPTY);
                }
                return true;
            }
            IItemHandler h = lv.getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, null);
            for (int i = 0; h != null && i < h.getSlots(); i++)
                while (!h.getStackInSlot(i).isEmpty()) {
                    ItemStack got = h.extractItem(i, h.getStackInSlot(i).getCount(), true);
                    if (got.isEmpty() || !stow(got.copy())) return false;
                    h.extractItem(i, got.getCount(), false);
                }
            return true;
        }

        /** Into a barrel along the far edge of the field. */
        private boolean stow(ItemStack stack) {
            OilPlots.Rect r = plot.field();
            for (int x = r.x0() + 2; x <= r.x1() - 2; x += 2) {
                BlockPos at = new BlockPos(x, level + 1, r.z1() - 1);
                if (!ChunkGate.around(lv, at)) return false;
                BlockState s = lv.getBlockState(at);
                if (!s.is(Blocks.BARREL)) {
                    if (ours.test(at, s) || built(at, s)) continue;
                    lv.setBlock(at, Blocks.BARREL.defaultBlockState(), FLAGS);
                }
                if (hideout(at) || !(lv.getBlockEntity(at) instanceof BarrelBlockEntity barrel)) continue;
                for (int i = 0; i < barrel.getContainerSize(); i++)
                    if (barrel.getItem(i).isEmpty()) {
                        barrel.setItem(i, stack);
                        return true;
                    }
            }
            return false;
        }

        /** The hideout's people and lettering leave; anyone where the ground changed stands on top of it. */
        void entities(int cx, int cz) {
            OilPlots.Rect r = plot.field();
            for (Entity e : lv.getEntities((Entity) null, around(cx, cz, 0), e -> true)) {
                BlockPos p = e.blockPosition();
                if ((p.getX() >> 4) != cx || (p.getZ() >> 4) != cz) continue;
                if (hideout(p) && (e instanceof SecurityGuard g && g.getOwnerId() == null || e instanceof IndustrialNpc || e instanceof Display)) {
                    e.discard();
                    continue;
                }
                if (!(e instanceof LivingEntity living) || !(e instanceof Player || e instanceof Mob) || e.isPassenger() || e.isSpectator()) continue;
                if (e instanceof Player pl && pl.getAbilities().flying && lv.noCollision(e)) continue;
                if (!r.has(p.getX(), p.getZ()) || kept(p.getX(), p.getZ()) != Integer.MAX_VALUE) continue;
                // buried, or the ground went from under it
                if (!lv.noCollision(e) || e.getY() > level + 1.5 && lv.getBlockState(p.below()).isAir()) {
                    living.teleportTo(e.getX(), Math.max(level, ground(lv, p.getX(), p.getZ())) + 1, e.getZ());
                    living.resetFallDistance();
                }
            }
        }
    }

    // ------------------------------------------------------------------ saved

    static final class Flat {
        final int claim;
        int level = NONE, round;
        BlockState top = Blocks.GRASS_BLOCK.defaultBlockState();
        /** chunks of the present round that are finished */
        final BitSet chunks = new BitSet();
        boolean told, saidDone;
        /** not saved */
        private int step = -1, next, column, retry;
        private boolean missed;

        Flat(int claim) { this.claim = claim; }

        CompoundTag save() {
            CompoundTag c = new CompoundTag();
            c.putInt("claim", claim);
            c.putInt("level", level);
            c.putInt("round", round);
            c.putBoolean("sand", top.is(BlockTags.SAND));
            c.putLongArray("chunks", chunks.toLongArray());
            c.putBoolean("told", told);
            c.putBoolean("saidDone", saidDone);
            return c;
        }

        static Flat load(CompoundTag c) {
            Flat f = new Flat(c.getInt("claim"));
            f.level = c.getInt("level");
            f.round = c.getInt("round");
            if (c.getBoolean("sand")) f.top = Blocks.SAND.defaultBlockState();
            f.chunks.or(BitSet.valueOf(c.getLongArray("chunks")));
            f.told = c.getBoolean("told");
            f.saidDone = c.getBoolean("saidDone");
            return f;
        }
    }

    /** overworld saved data "indc_oil_flat": plot -> its height and how far the crew is */
    private static final class Flats extends SavedData {
        final Map<String, Flat> plots = new LinkedHashMap<>();

        static Flats get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Flats::new, Flats::load, null), "indc_oil_flat");
        }

        static Flats load(CompoundTag t, HolderLookup.Provider reg) {
            Flats d = new Flats();
            for (String plot : t.getAllKeys()) d.plots.put(plot, Flat.load(t.getCompound(plot)));
            return d;
        }

        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            plots.forEach((plot, f) -> t.put(plot, f.save()));
            return t;
        }
    }

    // ------------------------------------------------------------------ /indc check oil

    /** A small field high above spawn, levelled by the same code, then taken away again. */
    static void check(Checks.Report r) {
        Flat saved = new Flat(7);
        saved.level = 71;
        saved.round = 2;
        saved.chunks.set(9);
        Flat back = Flat.load(saved.save());
        r.check("flat: progress and height are saved", back.claim == 7 && back.level == 71 && back.round == 2 && back.chunks.equals(saved.chunks));
        ServerLevel lv = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld();
        BlockPos spawn = lv.getSharedSpawnPos();
        int x = (spawn.getX() >> 4) << 4, z = (spawn.getZ() >> 4) << 4, y = 260;
        boolean free = ChunkGate.around(lv, new BlockPos(x + 8, y, z + 8));
        for (BlockPos q : BlockPos.betweenClosed(x - 1, y - 6, z - 1, x + 16, y + 8, z + 16)) free = free && lv.getBlockState(q).isAir();
        r.check("flat: room for the trial above spawn", free);
        if (!free) return;
        try {
            OilPlots.Rect rect = new OilPlots.Rect(x, z, x + 15, z + 15);
            OilPlots.Plot plot = new OilPlots.Plot("check", "", 0, rect, rect, rect, "");
            for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) lv.setBlock(new BlockPos(x + dx, y - 4, z + dz), Blocks.STONE.defaultBlockState(), FLAGS);
            BlockPos hill = new BlockPos(x + 3, y, z + 3), water = new BlockPos(x + 8, y, z + 8), chest = new BlockPos(x + 12, y + 3, z + 4);
            for (int h = 1; h <= 4; h++) lv.setBlock(hill.above(h), Blocks.DIRT.defaultBlockState(), FLAGS);
            lv.setBlock(hill.above(5), Blocks.JUNGLE_LEAVES.defaultBlockState(), FLAGS);
            lv.setBlock(water, Blocks.WATER.defaultBlockState(), FLAGS);
            for (int h = 0; h < 3; h++) lv.setBlock(chest.below(3 - h), Blocks.DIRT.defaultBlockState(), FLAGS);
            lv.setBlock(chest, Blocks.CHEST.defaultBlockState(), FLAGS);
            if (lv.getBlockEntity(chest) instanceof Container c) c.setItem(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 5));
            Crew crew = new Crew(lv, plot, y, Blocks.GRASS_BLOCK.defaultBlockState(), (q, s) -> false, 0);
            for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) crew.field(x + dx, z + dz);
            boolean flat = true;
            for (int dx = 0; dx < 16; dx++)
                for (int dz = 0; dz < 16; dz++) {
                    if (Math.abs(x + dx - chest.getX()) <= 1 && Math.abs(z + dz - chest.getZ()) <= 1) continue;
                    flat &= lv.getBlockState(new BlockPos(x + dx, y, z + dz)).is(Blocks.GRASS_BLOCK)
                            && lv.getHeight(Heightmap.Types.WORLD_SURFACE, x + dx, z + dz) == y + 1;
                }
            r.check("flat: hill, leaves, water and holes give one level", flat);
            r.check("flat: filled down to solid ground", lv.getBlockState(water.below(3)).is(Blocks.DIRT));
            r.check("flat: a chest keeps its items and stands on a base", lv.getBlockEntity(chest) instanceof Container c && c.getItem(0).getCount() == 5
                    && lv.getBlockState(chest.below()).is(Blocks.DIRT) && lv.getBlockState(chest.below(2)).is(Blocks.DIRT));
            // what a player farms, stacks or stores with stays, though it looks wild
            BlockPos farm = new BlockPos(x + 9, y + 1, z + 1), stack = farm.east(2), raw = farm.east(4);
            lv.setBlock(farm, Blocks.FARMLAND.defaultBlockState(), FLAGS);
            lv.setBlock(farm.above(), Blocks.WHEAT.defaultBlockState(), FLAGS);
            lv.setBlock(stack, Blocks.OAK_LOG.defaultBlockState(), FLAGS);
            lv.setBlock(raw, Blocks.RAW_IRON_BLOCK.defaultBlockState(), FLAGS);
            Crew careful = new Crew(lv, plot, y, Blocks.GRASS_BLOCK.defaultBlockState(), (q, s) -> false, 0);
            for (BlockPos q : new BlockPos[]{farm, stack, raw}) careful.field(q.getX(), q.getZ());
            r.check("flat: a crop on farmland, a log and a raw iron block stay", lv.getBlockState(farm).is(Blocks.FARMLAND)
                    && lv.getBlockState(farm.above()).is(Blocks.WHEAT) && lv.getBlockState(stack).is(Blocks.OAK_LOG) && lv.getBlockState(raw).is(Blocks.RAW_IRON_BLOCK));
            // a stand-in for the generated hideout: its walls go, what a container of it holds is carried to the edge
            BlockPos wall = new BlockPos(x + 13, y + 1, z + 11), box = wall.above();
            lv.setBlock(wall, Blocks.OAK_PLANKS.defaultBlockState(), FLAGS);
            lv.setBlock(box, Blocks.CHEST.defaultBlockState(), FLAGS);
            if (lv.getBlockEntity(box) instanceof Container c) c.setItem(3, new ItemStack(net.minecraft.world.item.Items.EMERALD, 9));
            Crew raid = new Crew(lv, plot, y, Blocks.GRASS_BLOCK.defaultBlockState(), (q, s) -> false, 0);
            raid.hideouts.add(new BoundingBox(wall.getX() - 1, y - 2, wall.getZ() - 1, wall.getX() + 1, y + 4, wall.getZ() + 1));
            raid.field(wall.getX(), wall.getZ());
            r.check("flat: the hideout's blocks go and its chest's items are kept in a barrel", lv.getBlockState(wall).isAir() && lv.getBlockState(box).isAir()
                    && lv.getBlockEntity(new BlockPos(x + 2, y + 1, z + 14)) instanceof Container barrel && barrel.getItem(0).getCount() == 9);
            var block = Oil.PUMPJACK.get();
            BlockState st = block.defaultBlockState().setValue(MultiblockControllerBlock.FACING, net.minecraft.core.Direction.SOUTH);
            BlockPos high = new BlockPos(x + 5, y + 5, z + 9);
            lv.setBlock(high, st, 3);
            block.setPlacedBy(lv, high, st, null, new ItemStack(block));
            if (lv.getBlockEntity(high) instanceof net.indcomplex.oil.PumpjackBlockEntity pj) { pj.buf = 7; pj.setListPaid(1234); }
            ShopRegistry shops = ShopRegistry.get(lv.getServer());
            UUID who = UUID.randomUUID();
            ShopRegistry.owner(lv, high, who);
            var rec = shops.recs.get(lv.dimension().location() + "|" + high.asLong());
            rec.paused = true;
            boolean moved = move(lv, high, st, high.atY(y + 1));
            var now = shops.recs.get(lv.dimension().location() + "|" + high.atY(y + 1).asLong());
            r.check("flat: a moved pumpjack keeps its shop record", now == rec && now.owner.equals(who) && now.paused && now.pos.equals(high.atY(y + 1)));
            r.check("flat: a pumpjack moves down with what it holds", moved && lv.getBlockEntity(high.atY(y + 1)) instanceof net.indcomplex.oil.PumpjackBlockEntity pj
                    && pj.buf == 7 && pj.listPaid() == 1234 && !lv.getBlockState(high).is(block)
                    && Multiblock.cells(high.atY(y + 1), net.minecraft.core.Direction.SOUTH, block.type).stream().noneMatch(q -> lv.getBlockState(q).isAir()));
        } finally {
            BlockPos a = new BlockPos(x - 1, y - 6, z - 1), b = new BlockPos(x + 16, y + 8, z + 16);
            for (BlockPos q : BlockPos.betweenClosed(a, b)) {
                if (lv.getBlockState(q).isAir()) continue;
                BlockPos at = q.immutable();
                lv.removeBlockEntity(at);
                lv.setBlock(at, Blocks.AIR.defaultBlockState(), FLAGS);
                ShopRegistry.removed(lv, at);
            }
            for (ItemEntity it : lv.getEntitiesOfClass(ItemEntity.class, new AABB(a).minmax(new AABB(b)))) it.discard();
        }
    }
}
