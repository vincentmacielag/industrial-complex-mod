/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.construct.Plans;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

final class Work {
    private Work() {}
    static final int FLAGS = 2 | 16;

    // ------------------------------------------------------------------ ground
    static int index(Order o, int x, int z) { return (z - o.z0) * (o.x1 - o.x0 + 1) + (x - o.x0); }
    static boolean inBox(Order o, int x, int z) { return x >= o.x0 && x <= o.x1 && z >= o.z0 && z <= o.z1; }
    static boolean kept(Order o, int i) { return o.hard.get(i) || (!o.removeTall && o.tall.get(i)); }
    static int gen(Order o, int x, int z) { return inBox(o, x, z) && o.gen.length > 0 ? o.gen[index(o, x, z)] : o.floorY; }

    /** The height the ground is brought to: the floor, sloping back to the generator's ground over the outer blocks. */
    static int target(Order o, int x, int z) {
        if (o.works()) return o.floorY;
        int band = o.preset.isEmpty() ? 3 : CrewRates.SLOPE;
        int d = Math.min(Math.min(x - o.x0, o.x1 - x), Math.min(z - o.z0, o.z1 - z));
        if (d >= band) return o.floorY;
        double t = Math.max(0, d) / (double) band;
        return (int) Math.round(gen(o, x, z) * (1 - t) + o.floorY * t);
    }

    static int target(Order o, Slot s, int x, int z) {
        if (o.flat()) return Flat.target(o, x, z);
        if (!o.works()) return o.preset.isEmpty() && net.indcomplex.core.Lanes.on("siteworks") && (s.kind.equals("road") || s.kind.equals("parking")) ? o.floorY : target(o, x, z);
        int d = Math.min(Math.min(x - s.x0, s.x1 - x), Math.min(z - s.z0, s.z1 - z));
        if (s.kind.equals("parking") || d >= CrewRates.SLOPE) return s.floorY;
        double t = Math.max(0, d) / (double) CrewRates.SLOPE;
        return (int) Math.round(gen(o, x, z) * (1 - t) + s.floorY * t);
    }

    /** Is something in this column that is not the crew's to remove? Marks it, so the column is left alone from then on. */
    static boolean theirs(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z, int from, boolean markOursAtTarget) {
        return theirs(lv, o, logs, x, z, from, markOursAtTarget, target(o, x, z));
    }

    private static boolean theirs(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z, int from, boolean markOursAtTarget, int t) {
        int i = index(o, x, z), g = gen(o, x, z);
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = Ground.top(lv, x, z); y >= from; y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (o.works() && !o.water() && y >= Math.min(g, t) - 2 && s.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) { o.hard.set(i); return true; }
            if (o.works() && Works.planted(lv, q, s)) { o.hard.set(i); return true; }
            if (o.flat() && Flat.farmWater(lv, q, s)) { o.hard.set(i); return true; }
            if (Ground.soft(s)) continue;
            if (!s.hasBlockEntity()) {
                if (s.is(BlockTags.LOGS) && logs.contains(q.asLong())) continue;
                if (reserved(lv, o, q, s)) continue;
                if (markOursAtTarget && y == t && Ground.OURS.contains(s.getBlock())) continue;
                if (Ground.earth(s)) {
                    if (y <= g || o.removeTall) continue;
                    o.tall.set(i);
                    return true;
                }
            }
            o.hard.set(i);
            return true;
        }
        return false;
    }

    /** Columns of a ground slot, chunk by chunk. A fence slot only has the columns of its ring. */
    static List<int[]> columns(Slot s) {
        List<int[]> out = new ArrayList<>();
        boolean ring = s.kind.equals("fence");
        for (int cx = s.x0 >> 4; cx <= s.x1 >> 4; cx++) for (int cz = s.z0 >> 4; cz <= s.z1 >> 4; cz++)
            for (int x = Math.max(s.x0, cx << 4); x <= Math.min(s.x1, (cx << 4) + 15); x++)
                for (int z = Math.max(s.z0, cz << 4); z <= Math.min(s.z1, (cz << 4) + 15); z++)
                    if (!ring || x == s.x0 || x == s.x1 || z == s.z0 || z == s.z1) out.add(new int[]{x, z});
        return out;
    }

    /** Trees and plants above the ground go; the ground itself stays. Returns the blocks changed. */
    static int clear(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z) {
        if (kept(o, index(o, x, z)) || theirs(lv, o, logs, x, z, gen(o, x, z) + 1, false)) return 0;
        int n = 0, g = gen(o, x, z);
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = Ground.top(lv, x, z); y > g; y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (s.isAir() || s.hasBlockEntity()) continue;
            lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
            n++;
        }
        return n;
    }

    /** Cuts and fills one column to its target height. */
    static int level(ServerLevel lv, Order o, LongOpenHashSet logs, Slot slot, int x, int z) {
        if (o.flat() && Flat.sea(o, x, z)) return 0;
        return cut(lv, o, logs, x, z, target(o, slot, x, z));
    }

    /** Cuts and fills one column to height t. */
    private static int cut(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z, int t) {
        if (kept(o, index(o, x, z)) || theirs(lv, o, logs, x, z, Math.min(t, gen(o, x, z)) - 12, false, t)) return 0;
        int n = 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = Ground.top(lv, x, z); y > t; y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (s.isAir() || s.hasBlockEntity()) continue;
            lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
            n++;
        }
        n += o.flat() ? Flat.fill(lv, o, x, t, z) : fill(lv, x, t, z);
        BlockState top = lv.getBlockState(q.set(x, t, z)), like = cover(lv, o);
        if (bare(top) && !top.is(like.getBlock())) { lv.setBlock(q, like, FLAGS); n++; }
        return n;
    }

    static void padTop(ServerLevel lv, Order o, Slot s) {
        int h = net.indcomplex.ship.heli.SitePad.HALF;
        for (int x = s.cx - h; x <= s.cx + h; x++) for (int z = s.cz - h; z <= s.cz + h; z++) {
            if (!inBox(o, x, z) || kept(o, index(o, x, z))) continue;
            BlockPos at = new BlockPos(x, Ground.top(lv, x, z), z);
            BlockState was = lv.getBlockState(at);
            if (at.getY() == s.floorY && at.getY() <= gen(o, x, z) && was.getFluidState().isEmpty() && Ground.earth(was) && !bare(was) && !was.is(BlockTags.DIRT)) lv.setBlock(at, cover(lv, o), FLAGS);
        }
    }

    static boolean bare(BlockState s) {
        return s.is(Blocks.DIRT) || s.is(Blocks.GRAVEL) || s.is(BlockTags.BASE_STONE_OVERWORLD);
    }

    private static final Map<Order, BlockState> COVERS = new java.util.WeakHashMap<>();

    private static BlockState cover(ServerLevel lv, Order o) {
        return COVERS.computeIfAbsent(o, k -> Works.cover(lv, o.x0, o.z0, o.x1, o.z1));
    }

    static int fillHole(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z) {
        int g = gen(o, x, z);
        if (kept(o, index(o, x, z)) || theirs(lv, o, logs, x, z, g - 12, false)) return 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int y = Ground.top(lv, x, z);
        boolean lava = lv.getBlockState(q.set(x, y, z)).getFluidState().is(net.minecraft.tags.FluidTags.LAVA);
        // lava that lies above the natural height (a pool on a slope) goes too
        int to = lava ? Math.max(g, y) : g;
        while (y > g - 13 && Ground.soft(lv.getBlockState(q.set(x, y, z)))) y--;
        int n = lava || y <= g - 2 ? fill(lv, x, to, z) : 0;
        if (lava) n += rim(lv, o, logs, x, to, z);
        return n;
    }

    private static int rim(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int t, int z) {
        int n = 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                int px = x + dx, pz = z + dz;
                if (!inBox(o, px, pz) || kept(o, index(o, px, pz))) continue;
                int y = Ground.top(lv, px, pz);
                if (Math.abs(y - t) > 1 || !lv.getBlockState(q.set(px, y, pz)).is(Blocks.STONE) || theirs(lv, o, logs, px, pz, y - 4, false)) continue;
                lv.setBlock(q, Blocks.GRASS_BLOCK.defaultBlockState(), FLAGS);
                n++;
            }
        return n;
    }

    static boolean idle(ServerLevel lv, Order o, String kind, int x, int z) {
        if (!inBox(o, x, z)) return true;
        if (kind.equals("smooth")) return eased(o, x, z, ChunkGate.sea(lv)) == Integer.MIN_VALUE;
        if (!kind.equals("fill")) return false;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int y = Ground.top(lv, x, z), g = gen(o, x, z);
        if (lv.getBlockState(q.set(x, y, z)).getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return false;
        while (y > g - 13 && Ground.soft(lv.getBlockState(q.set(x, y, z)))) y--;
        return y > g - 2;
    }

    static int eased(Order o, int x, int z, int sea) {
        int g = gen(o, x, z), sum = 0, n = 0;
        boolean steep = false;
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            int h = gen(o, Math.max(o.x0, Math.min(o.x1, x + dx)), Math.max(o.z0, Math.min(o.z1, z + dz)));
            sum += h; n++;
            if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && Math.abs(h - g) >= 2) steep = true;
        }
        if (!steep) return Integer.MIN_VALUE;
        int t = Math.max(g - 4, Math.min(g + 4, (int) Math.round(sum / (double) n)));
        return g >= sea ? Math.max(t, sea) : Integer.MIN_VALUE;
    }

    static int smooth(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z) {
        int t = eased(o, x, z, ChunkGate.sea(lv));
        if (t == Integer.MIN_VALUE || kept(o, index(o, x, z))) return 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int y = Ground.top(lv, x, z);
        while (y > lv.getMinBuildHeight() && Ground.soft(lv.getBlockState(q.set(x, y, z)))) y--;
        // only ground that is still as nature made it: a pad or a yard is not touched
        return Math.abs(y - gen(o, x, z)) > 1 ? 0 : cut(lv, o, logs, x, z, t);
    }

    static int lamp(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int y = Ground.top(lv, x, z);
        while (y > lv.getMinBuildHeight() && Ground.soft(lv.getBlockState(q.set(x, y, z)))) y--;
        BlockState under = lv.getBlockState(q.set(x, y, z));
        if (o.works() && Works.planted(lv, q.set(x, y + 1, z), lv.getBlockState(q))) return 0;
        q.set(x, y, z);
        if (under.hasBlockEntity() || !under.blocksMotion() || !(Ground.earth(under) || Ground.OURS.contains(under.getBlock()))) return 0;
        for (int k = 1; k <= 7; k++) {
            BlockState s = lv.getBlockState(q.set(x, y + k, z));
            if (!Ground.soft(s) || !s.getFluidState().isEmpty()) return 0;
        }
        net.indcomplex.world.Lamps.street((p, s) -> lv.setBlock(p, s, FLAGS), new BlockPos(x, y + 1, z), net.minecraft.core.Direction.NORTH);
        return 1;
    }

    static int base(ServerLevel lv, int x, int z) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int y = Ground.top(lv, x, z);
        for (; y > lv.getMinBuildHeight(); y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (Ground.earth(s) && !Ground.soft(s) || Ground.OURS.contains(s.getBlock())) break;
        }
        return y;
    }

    private static int fill(ServerLevel lv, int x, int t, int z) {
        int n = 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = t; y >= t - 12; y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (!(s.isAir() || s.canBeReplaced()) || s.hasBlockEntity()) break;
            lv.setBlock(q, (y == t ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), FLAGS);
            n++;
        }
        return n;
    }

    /** Road, parking, power yard or fence on one column. gate = cells that open and shut, filled for a fence. */
    static int surface(ServerLevel lv, Order o, LongOpenHashSet logs, Slot s, int x, int z) {
        if (!inBox(o, x, z)) return 0;
        boolean loose = o.works() && s.kind.equals("fence");
        // a works fence leaves a gateway where a road or drive goes through
        if (loose && net.indcomplex.land.PlotRoads.onRoad(lv, x, z)) return 0;
        int t = loose ? base(lv, x, z) : target(o, s, x, z);
        if (kept(o, index(o, x, z)) || theirs(lv, o, logs, x, z, t - 4, true, t)) return 0;
        int n = 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        if (!s.kind.equals("fence")) {
            for (int y = Ground.top(lv, x, z); y > t; y--) {
                BlockState was = lv.getBlockState(q.set(x, y, z));
                if (!was.isAir() && !was.hasBlockEntity()) { lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS); n++; }
            }
            n += fill(lv, x, t - 1, z);
        }
        for (var e : pieces(o, s, x, z)) {
            BlockPos at = new BlockPos(x, t + e.getKey(), z);
            BlockState now = lv.getBlockState(at);
            if (now.hasBlockEntity() || now.getBlock() == e.getValue().getBlock()) continue;
            if (e.getKey() > 0 && !Ground.soft(now)) continue;
            lv.setBlock(at, e.getValue(), FLAGS);
            n++;
        }
        return n;
    }

    /** The blocks of a road / parking / power / fence column: height over the target ground -> state. */
    static List<Map.Entry<Integer, BlockState>> pieces(Order o, Slot s, int x, int z) {
        List<Map.Entry<Integer, BlockState>> out = new ArrayList<>(4);
        switch (s.kind) {
            case "road" -> {
                boolean alongZ = s.z1 - s.z0 >= s.x1 - s.x0;
                boolean line = alongZ ? x == (s.x0 + s.x1) / 2 && Math.floorMod(z, 6) < 3 : z == (s.z0 + s.z1) / 2 && Math.floorMod(x, 6) < 3;
                out.add(Map.entry(0, (line ? Blocks.YELLOW_CONCRETE : Blocks.GRAY_CONCRETE).defaultBlockState()));
            }
            case "parking" -> {
                int mid = (s.z0 + s.z1) / 2;
                boolean line = (x - s.x0) % 4 == 0 && Math.abs(z - mid) > 3;
                out.add(Map.entry(0, (line ? Blocks.WHITE_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState()));
            }
            case "power" -> {
                out.add(Map.entry(0, Blocks.SMOOTH_STONE.defaultBlockState()));
                boolean edge = x == s.x0 || x == s.x1 || z == s.z0 || z == s.z1;
                if (edge && !(z == s.z1 && Math.abs(x - (s.x0 + s.x1) / 2) <= 1)) out.add(Map.entry(1, Blocks.IRON_BARS.defaultBlockState()));
            }
            case "fence" -> {
                if (gate(o, s, x, z)) {
                    out.add(Map.entry(1, Blocks.IRON_BARS.defaultBlockState()));
                    out.add(Map.entry(2, Blocks.IRON_BARS.defaultBlockState()));
                } else if (Math.floorMod(x - s.x0 + z - s.z0, 6) == 0) {
                    for (int k = 1; k <= 3; k++) out.add(Map.entry(k, Blocks.ANDESITE_WALL.defaultBlockState()));
                    if (Math.floorMod(x - s.x0 + z - s.z0, 12) == 0) out.add(Map.entry(4, Blocks.LANTERN.defaultBlockState()));
                } else {
                    out.add(Map.entry(1, Blocks.IRON_BARS.defaultBlockState()));
                    out.add(Map.entry(2, Blocks.IRON_BARS.defaultBlockState()));
                }
            }
            default -> {}
        }
        return out;
    }

    /** Gate cells of a fence: where a road crosses the gate side, else its middle. The side is kept in the slot's rot (0 south, then clockwise). */
    static boolean gate(Order o, Slot s, int x, int z) {
        boolean onSide = switch (s.rot) { case 1 -> x == s.x0; case 2 -> z == s.z0; case 3 -> x == s.x1; default -> z == s.z1; };
        if (!onSide) return false;
        boolean alongX = (s.rot & 1) == 0;
        boolean road = false;
        for (Slot r : o.slots) {
            if (!r.kind.equals("road")) continue;
            boolean crosses = alongX ? r.z0 <= z && r.z1 >= z : r.x0 <= x && r.x1 >= x;
            if (!crosses) continue;
            road = true;
            if (alongX ? x >= r.x0 && x <= r.x1 : z >= r.z0 && z <= r.z1) return true;
        }
        int half = o.works() ? 3 : 2;
        return !road && (alongX ? Math.abs(x - (s.x0 + s.x1) / 2) <= half : Math.abs(z - (s.z0 + s.z1) / 2) <= half);
    }

    // ------------------------------------------------------------------ buildings
    /** One cell of a building. footing = dirt under it, placed only where there is nothing. */
    /** was: 042 ground: what the design had here before green roofs got a deck, or null */
    record Cell(BlockPos pos, BlockState want, boolean footing, BlockState was) {
        Cell(BlockPos pos, BlockState want, boolean footing) { this(pos, want, footing, null); }
        /** The builders' own green from before the update. */
        boolean old(BlockState now) { return was != null && was.getBlock() == now.getBlock(); }
    }

    private static int phase(BlockState s) {
        Block b = s.getBlock();
        if (s.isAir()) return 0;
        return b instanceof LadderBlock || b instanceof LanternBlock || b instanceof TorchBlock || b instanceof WallSignBlock || b instanceof CarpetBlock
                || b instanceof DoorBlock || b instanceof ButtonBlock || b instanceof LeverBlock ? 2 : 1;
    }

    static List<Cell> cells(Plans.Plan plan, boolean foundation, boolean dock) {
        List<Cell> out = new ArrayList<>();
        for (var e : plan.blocks.entrySet()) {
            boolean low = e.getKey().getY() <= plan.floorY;
            if (low == foundation && !(foundation && e.getValue().isAir())) out.add(new Cell(e.getKey(), e.getValue(), false, plan.was.get(e.getKey())));
        }
        if (foundation && !dock) {
            Map<BlockPos, Integer> lowest = new HashMap<>();
            for (var e : plan.blocks.entrySet()) if (!e.getValue().isAir()) lowest.merge(e.getKey().atY(0), e.getKey().getY(), Math::min);
            for (int x = plan.x0; x <= plan.x1; x++) for (int z = plan.z0; z <= plan.z1; z++) lowest.merge(new BlockPos(x, 0, z), plan.floorY + 1, Math::min);
            lowest.forEach((col, low) -> {
                if (low > plan.floorY + 1) return;
                for (int y = low - 1; y >= plan.floorY - 5; y--)
                    out.add(new Cell(col.atY(y), (y == plan.floorY ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), true));
            });
        }
        out.sort(Comparator.<Cell>comparingInt(c -> c.pos.getX() >> 4).thenComparingInt(c -> c.pos.getZ() >> 4)
                .thenComparingInt(c -> c.footing ? -1 : phase(c.want))
                .thenComparingInt(c -> c.footing || c.want.isAir() ? -c.pos.getY() : c.pos.getY())
                .thenComparingInt(c -> c.pos.getX()).thenComparingInt(c -> c.pos.getZ()));
        return out;
    }

    /** A number that changes when the building's design changes. */
    static int version(Plans.Plan plan) {
        int h = 0;
        for (var e : plan.blocks.entrySet()) {
            BlockPos q = e.getKey();
            // 042 ground: the deck under a green roof does not count, so orders from before it go on
            BlockState st = plan.was.containsKey(q) ? plan.was.get(q) : e.getValue();
            if (st == null) continue;
            h += (q.getX() * 31 * 31 + (q.getY() - plan.floorY) * 31 + q.getZ()) * 1000003 ^ BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString().hashCode();
        }
        return h == 0 ? 1 : h;
    }

    private static boolean reserved(ServerLevel lv, Order o, BlockPos q, BlockState now) {
        if (o.over <= 0) return false;
        var g = net.indcomplex.construct.ConstructData.get(lv).sites.get(o.over);
        return g != null && net.indcomplex.construct.Jobs.laid(g, q, now);
    }

    /** May the building put something else where this block stands now? */
    static boolean removable(ServerLevel lv, Order o, LongOpenHashSet logs, BlockPos q, BlockState now) {
        if (now.hasBlockEntity()) return false;
        if (Ground.soft(now) || reserved(lv, o, q, now)) return true;
        if (now.is(BlockTags.LOGS)) return logs.contains(q.asLong());
        int x = q.getX(), z = q.getZ();
        if (!inBox(o, x, z)) return false;
        if (o.claimKind == net.indcomplex.property.Claim.Kind.EXT && q.getY() == o.floorY) return Ground.DECK.contains(now.getBlock());
        if (o.hard.get(index(o, x, z))) return false;
        if (Ground.OURS.contains(now.getBlock())) return q.getY() <= o.floorY;
        if (!Ground.earth(now)) return false;
        return o.removeTall || q.getY() <= gen(o, x, z) || (q.getY() <= target(o, x, z) && !o.tall.get(index(o, x, z)));
    }

    static boolean blocked(ServerLevel lv, Order o, LongOpenHashSet logs, Cell c) {
        if (c.footing || !ChunkGate.has(lv, c.pos)) return false;
        BlockState now = lv.getBlockState(c.pos);
        return now.getBlock() != c.want.getBlock() && !(c.want.isAir() && now.isAir()) && !c.old(now) && !removable(lv, o, logs, c.pos, now);
    }

    /** How many cells of a building have something in the way that stays; first[0] = the first of them. */
    static int left(ServerLevel lv, Order o, LongOpenHashSet logs, List<Cell> cells, BlockPos[] first) {
        int n = 0;
        for (Cell c : cells) if (blocked(lv, o, logs, c) && n++ == 0) first[0] = c.pos;
        return n;
    }

    static String kinds(ServerLevel lv, Order o, LongOpenHashSet logs, List<Cell> cells) {
        Map<String, Integer> n = new LinkedHashMap<>();
        for (Cell c : cells) if (blocked(lv, o, logs, c)) n.merge(lv.getBlockState(c.pos).getBlock().getName().getString(), 1, Integer::sum);
        return net.indcomplex.construct.Halls.list(n);
    }

    static boolean needsTick(ServerLevel lv, Order o, LongOpenHashSet logs, List<Cell> cells, int left) {
        if (o.removeTall || left <= CrewRates.LEFT_LIMIT) return false;
        o.removeTall = true;
        int with = left(lv, o, logs, cells, new BlockPos[1]);
        o.removeTall = false;
        return with <= CrewRates.LEFT_LIMIT;
    }

    /** Places one cell. Returns true when a block changed. */
    static boolean place(ServerLevel lv, Order o, LongOpenHashSet logs, Cell c) {
        BlockState now = lv.getBlockState(c.pos);
        if (now.getBlock() == c.want.getBlock() || now.hasBlockEntity()) return false;
        if (c.footing ? !(now.isAir() || now.canBeReplaced()) : !c.old(now) && !removable(lv, o, logs, c.pos, now)) return false;
        if (now.isAir() && c.want.isAir()) return false;
        lv.setBlock(c.pos, c.want, FLAGS);
        if (o.account != null && o.account.player() != null && lv.dimension() == net.minecraft.world.level.Level.OVERWORLD
                && lv.getBlockEntity(c.pos) instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity) {
            if (!(c.want.getBlock() instanceof net.indcomplex.storage.StorageBlock sb) || sb.partOf(c.want) == 0)
                net.indcomplex.orders.Sites.put(lv, c.pos, o.account.player());
        }
        if (lv == lv.getServer().overworld() && c.want.is(net.indcomplex.cargo.CargoBlocks.BAY.get())) {
            net.indcomplex.cargo.CargoBlocks.registerBay(lv, c.pos, o.account != null ? o.account.player() : null, o.account != null ? o.account.bizId() : "");
        }
        return true;
    }

    /** Joins bars, fences and walls once everything stands. */
    static void join(ServerLevel lv, Iterable<BlockPos> at) {
        for (BlockPos q : at) {
            if (!ChunkGate.around(lv, q)) continue;
            BlockState b = lv.getBlockState(q);
            if (!(b.getBlock() instanceof IronBarsBlock || b.getBlock() instanceof FenceBlock || b.getBlock() instanceof WallBlock)) continue;
            BlockState joined = Block.updateFromNeighbourShapes(b, lv, q);
            if (!joined.isAir() && joined != b) lv.setBlock(q, joined, FLAGS);
        }
    }
}
