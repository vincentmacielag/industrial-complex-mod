/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.Ground;
import net.indcomplex.campus.Works;
import net.indcomplex.construct.ConstructData.Site;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.land.PlotLand;
import net.indcomplex.land.PlotRoads;
import net.indcomplex.living.road.LivingRoads;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.Tags;

import java.util.*;

public final class GroundWork {
    private GroundWork() {}

    static final int STRIP = 3, DOOR = 6, RANGE = 16, DEEP = 12, UNDER = 16;
    private static final int FLAGS = 2 | 16;
    private static final int FOREIGN = Integer.MIN_VALUE, KEPT = FOREIGN + 1, WATER = FOREIGN + 2;
    private static final Map<Site, Run> RUNS = new WeakHashMap<>();
    private static final Set<Site> READY = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Site, List<int[]>> GATES = new WeakHashMap<>();
    /** only for the self-check: the height nature gave a made-up hill */
    public static java.util.function.IntBinaryOperator trial;
    /** only for the self-check: jobs run as they did before there was ground work */
    static boolean off;

    /** Nature's own solid ground at this column. */
    public static int gen(ServerLevel lv, int x, int z) { return trial != null ? trial.applyAsInt(x, z) : Ground.gen(lv, x, z); }

    // ------------------------------------------------------------------ when
    /** A new job: true once the ground round it is ready and the walls may start. */
    static boolean prepared(ServerLevel lv, Site s) {
        if (off || READY.contains(s)) return true;
        Run r = RUNS.computeIfAbsent(s, k -> new Run(lv, s, true));
        if (!r.step(60, System.nanoTime() + 1_500_000L)) return false;
        RUNS.remove(s);
        READY.add(s);
        return true;
    }

    /** At once, for orders that are built at once. */
    static void now(ServerLevel lv, Site s, boolean before) {
        Run r = new Run(lv, s, before);
        r.sync = true;
        r.step(Integer.MAX_VALUE, Long.MAX_VALUE);
        if (!before) { s.cleaning = 0; s.tidied = true; }
    }

    /** A finished building with ground work to do. */
    static void tick(ServerLevel lv, ConstructData d, Site s) {
        if (orderOpen(lv, s)) return;   // the site builders are still at work on this land
        Run r = RUNS.computeIfAbsent(s, k -> new Run(lv, s, false));
        if (!r.step(Math.max(8, r.total() / 200), System.nanoTime() + 1_500_000L)) return;
        RUNS.remove(s);
        boolean asked = s.cleaning == 2;
        s.cleaning = 0;
        s.tidied = true;
        d.setDirty();
        PlotRoads.again(lv.getServer(), s.id);
        if (!asked) return;
        Jobs.cleanup(lv, s);
        ServerPlayer o = lv.getServer().getPlayerList().getPlayer(s.owner);
        if (o != null) o.sendSystemMessage(Component.literal("[Construction] The ground at " + s.cx + ", " + s.cz + " is clean: " + (r.moved == 0 ? "nothing had to be moved." : r.moved + " blocks changed.")
                + (r.first == null ? "" : " " + r.left + (r.left == 1 ? " spot stays" : " spots stay") + " as before (" + r.why + "), the first at " + r.first.getX() + ", " + r.first.getZ() + ".")).withStyle(ChatFormatting.GREEN));
    }

    private static boolean orderOpen(ServerLevel lv, Site s) {
        Claim c = PropertyData.get(lv).claimAt((s.x0b + s.x1b) / 2, (s.z0b + s.z1b) / 2);
        return c != null && Campus.orderOn(lv.getServer(), c.kind, c.id) != null;
    }

    /** "" or why the crew cannot clean up here, for the greyed button. */
    static String cannot(ServerLevel lv, Site s) {
        if (s.wall) return "A wall follows the ground. There is nothing to clean up.";
        if (!s.done) return "The crew is still building. It levels the ground as part of the work.";
        if (s.cleaning != 0) return "The crew is already working on the ground here.";
        if (!Jobs.ownsColumn(lv, (s.x0b + s.x1b) / 2, (s.z0b + s.z1b) / 2, s.owner)) return "This building does not stand on your own land.";
        if (orderOpen(lv, s)) return "The site builders still work on this land. Wait until they are done.";
        return "";
    }

    // ------------------------------------------------------------------ the shape of the ground
    /** How far the ground at (x, z) may lie above or below the floor: 0 in the strip, then one more for each block away. Outside the outline only. */
    private static int room(Site s, List<int[]> gates, int x, int z) {
        int dx = Math.max(0, Math.max(s.x0b - x, x - s.x1b)), dz = Math.max(0, Math.max(s.z0b - z, z - s.z1b));
        int k = Math.max(dx, dz) - STRIP;
        for (int[] g : gates) k = Math.min(k, Math.max(Math.abs(x - g[0]), Math.abs(z - g[1])) - DOOR);
        return Math.max(0, k);
    }

    private static int family(BlockState b) {
        return b.is(BlockTags.DIRT) ? 1 : b.is(BlockTags.BASE_STONE_OVERWORLD) || b.is(Tags.Blocks.ORES) ? 2 : b.is(BlockTags.SAND) || b.is(Blocks.SANDSTONE) || b.is(Blocks.RED_SANDSTONE) ? 3
                : b.is(BlockTags.TERRACOTTA) ? 4 : b.is(BlockTags.ICE) || b.is(BlockTags.SNOW) ? 5 : b.is(Tags.Blocks.GRAVELS) || b.is(Blocks.CLAY) ? 6 : 0;
    }
    /** One layer of stone, sand or gravel on another ground: a path, not nature's (or not surely). */
    static boolean laid(BlockState top, BlockState under) { int f = family(top); return f != 1 && (f == 0 || f != family(under)); }
    private static boolean plain(BlockState b, BlockState surface) {
        int f = family(b);
        return !b.hasBlockEntity() && (b.is(Blocks.BEDROCK) || f == 1 || f == 2 || f == 3 || f == 6 || f != 0 && f == family(surface));
    }

    /** The highest level this building's ground work filled a column to; MIN_VALUE where it did none. */
    public static int filled(Site s, int x, int z) {
        if (!s.tidied || s.wall || x < s.x0b - RANGE || x > s.x1b + RANGE || z < s.z0b - RANGE || z > s.z1b + RANGE) return Integer.MIN_VALUE;
        if (x >= s.x0b && x <= s.x1b && z >= s.z0b && z <= s.z1b) return Integer.MIN_VALUE;
        return Math.max(s.floorY - room(s, gates(s), x, z), s.evened.getOrDefault(BlockPos.asLong(x, 0, z), Integer.MIN_VALUE));
    }

    private static boolean door(BlockState b) {
        return b.getBlock() instanceof DoorBlock || b.getBlock() instanceof FenceGateBlock || truckDoor(b);
    }
    /** A door a truck drives through. */
    public static boolean truckDoor(BlockState b) {
        String n = BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath();
        return n.startsWith("garage_door_") && !n.endsWith("button") || n.startsWith("loading_bay_shutter");
    }

    /** Cells of the outline's edge that people and trucks go through: the open cells of the front, and those beside a door. */
    private static List<int[]> gates(Site s) {
        return GATES.computeIfAbsent(s, k -> {
            var of = blocks(s);
            LongOpenHashSet shut = new LongOpenHashSet();
            List<int[]> out = new ArrayList<>();
            of.forEach((q, b) -> {
                int y = q.getY() - s.floorY;
                if (y != 1 && y != 2) return;
                boolean door = door(b);
                if (!door && b.blocksMotion()) shut.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
                if (!door || y != 1) return;
                int w = q.getX() - s.x0b, e = s.x1b - q.getX(), n = q.getZ() - s.z0b, u = s.z1b - q.getZ(), m = Math.min(Math.min(w, e), Math.min(n, u));
                if (m > 3) return;
                out.add(m == w ? new int[]{s.x0b, q.getZ()} : m == e ? new int[]{s.x1b, q.getZ()} : m == n ? new int[]{q.getX(), s.z0b} : new int[]{q.getX(), s.z1b});
            });
            int side = s.rot & 3;
            boolean alongX = side == 0 || side == 2;
            for (int i = alongX ? s.x0b : s.z0b; i <= (alongX ? s.x1b : s.z1b); i++) {
                int x = alongX ? i : side == 1 ? s.x0b : s.x1b, z = alongX ? side == 0 ? s.z1b : s.z0b : i;
                if (!shut.contains(BlockPos.asLong(x, 0, z))) out.add(new int[]{x, z});
            }
            return out;
        });
    }

    /** What stands, or will stand, of this building. */
    private static Map<BlockPos, BlockState> blocks(Site s) {
        Map<BlockPos, BlockState> m = new HashMap<>();
        if (s.record != null) for (var e : s.record) m.put(e.getKey(), e.getValue());
        else for (int i = 0; i < s.pos.size(); i++) if (!s.state.get(i).isAir()) m.put(s.pos.get(i), s.state.get(i));
        if (s.carry != null) for (int i = 0; i < s.carry.pos.size(); i++) m.putIfAbsent(s.carry.pos.get(i), s.carry.state.get(i));
        return m;
    }

    // ------------------------------------------------------------------ the work
    static final class Run {
        private final ServerLevel lv;
        private final Site s;
        private final boolean before;
        boolean sync;
        private final Map<BlockPos, BlockState> own;
        private final List<int[]> gates;
        private final List<Site> others = new ArrayList<>();
        private final LongOpenHashSet taken = new LongOpenHashSet(), rim = new LongOpenHashSet(), felled = new LongOpenHashSet();
        private final Map<Long, Claim> claims = new HashMap<>();
        private final List<Claim> under = new ArrayList<>();
        private final int roof;
        private final Plans.Plan plan;   // finished buildings: the design as it is now
        private final int x0, z0, w, d;
        private final int[] h;
        private int[] goal;
        private int phase, at;
        private BlockState cover;
        int moved, left;
        BlockPos first;
        String why = "";

        Run(ServerLevel lv, Site s, boolean before) {
            this.lv = lv; this.s = s; this.before = before;
            own = blocks(s);
            gates = gates(s);
            roof = own.keySet().stream().mapToInt(BlockPos::getY).max().orElse(s.floorY);
            Catalogue.Piece p = before ? null : Catalogue.piece(s.what);
            plan = p == null ? null : Plans.piece(lv, p, s.tier, s.style, s.rot, s.cx, s.cz, s.floorY);
            for (Claim c : PropertyData.get(lv).deeds) if (c.x0 <= s.x1b && c.x1 >= s.x0b && c.z0 <= s.z1b && c.z1 >= s.z0b) under.add(c);
            x0 = s.x0b - RANGE; z0 = s.z0b - RANGE; w = s.x1b - s.x0b + 1 + 2 * RANGE; d = s.z1b - s.z0b + 1 + 2 * RANGE;
            h = new int[w * d];
            int x1 = x0 + w - 1, z1 = z0 + d - 1;
            for (Site o : ConstructData.get(lv).sites.values()) {
                if (o == s || o == s.carry || o.x1b < x0 || o.x0b > x1 || o.z1b < z0 || o.z0b > z1) continue;
                if (o.wall) for (BlockPos q : o.pos) taken.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
                else others.add(o);
            }
            for (BlockPos q : net.indcomplex.fort.FortOrders.standing(lv, x0, z0, x1, z1)) taken.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
            for (BlockPos q : net.indcomplex.fort.FortOrders.pending(lv, x0, z0, x1, z1)) taken.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
        }

        int total() { return h.length * 2; }

        /** Works on at most this many columns, until the deadline. True when all is done; false also while a part of the land is not loaded. */
        boolean step(int most, long deadline) {
            for (int n = 0; phase < 2; n++) {
                if (at >= h.length) { at = 0; if (phase++ == 0) level(); continue; }
                if (n >= most || (n & 7) == 7 && System.nanoTime() > deadline) return false;
                int x = x0 + at % w, z = z0 + at / w;
                if (sync) lv.getChunk(x >> 4, z >> 4);
                if (phase == 0) {
                    if (!mine(x, z)) h[at] = FOREIGN;
                    else if (!ChunkGate.hasChunk(lv, x >> 4, z >> 4)) return false;
                    else {
                        if (before && (inside(x, z) || room(s, gates, x, z) == 0)) lava(x, z);
                        h[at] = height(x, z);
                    }
                } else if (h[at] != FOREIGN) {
                    if (!ChunkGate.hasChunk(lv, x >> 4, z >> 4)) return false;
                    if (inside(x, z)) clear(x, z); else ring(x, z);
                }
                at++;
            }
            if (!before && phase == 2) { ceiling(); phase++; }
            return true;
        }

        private boolean inside(int x, int z) { return x >= s.x0b && x <= s.x1b && z >= s.z0b && z <= s.z1b; }

        private boolean mine(int x, int z) {
            long k = BlockPos.asLong(x >> 2, 0, z >> 2);   // claims are far larger than 4 blocks, but may start anywhere
            Claim c = claims.get(k);
            if (c == null || !c.contains(x, z)) claims.put(k, c = PropertyData.get(lv).claimAt(x, z));
            if (c == null || c.kind != Claim.Kind.DEED && c.kind != Claim.Kind.LOT || !c.isMember(s.owner)) return false;
            if (under.contains(c) || inside(x, z)) return true;
            if (!c.company()) return s.owner.equals(c.owner);
            for (Claim u : under) if (u.company() && u.biz.equals(c.biz)) return true;
            return false;
        }

        /** Ground that is not this building's to change: roads, pads, forts, other buildings and their strips. */
        private boolean keep(int x, int z) {
            if (PlotLand.never(x, z) || LivingRoads.covers(x, z) || PlotRoads.onRoad(lv, x, z) || net.indcomplex.ship.heli.PadBuy.keep(lv.getServer(), x, z)) return true;
            if (taken.contains(BlockPos.asLong(x, 0, z))) return true;
            int mine = away(s, x, z);
            for (Site o : others) { int a = away(o, x, z); if (a == 0 || a < mine || a == mine && o.id < s.id) return true; }
            return false;
        }

        /** Before the walls: a pool of lava or water in the outline or the strip becomes earth. */
        private void lava(int x, int z) {
            int y = Ground.top(lv, x, z);
            if (!wet(new BlockPos(x, y, z))) return;
            if (!inside(x, z) && (y > gen(lv, x, z) || keep(x, z) || Campus.covers(lv.getServer(), x, z))) return;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) rim.add(BlockPos.asLong(x + dx, 0, z + dz));   // the pool's stone edge is nature's, not a path
            for (int v = y; v > y - UNDER && wet(new BlockPos(x, v, z)); v--) set(new BlockPos(x, v, z), Blocks.DIRT.defaultBlockState());
        }
        private boolean wet(BlockPos q) {
            BlockState b = lv.getBlockState(q);
            return !b.getFluidState().isEmpty() && (b.canBeReplaced() || b.is(Blocks.KELP) || b.is(Blocks.KELP_PLANT));
        }

        /** The top of nature's ground, plants and wild trees aside; KEPT where something else stands on it. */
        private int height(int x, int z) {
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            for (int y = Ground.top(lv, x, z); y > lv.getMinBuildHeight(); y--) {
                BlockState b = lv.getBlockState(q.set(x, y, z));
                if (b.isAir()) continue;
                if (!b.getFluidState().isEmpty()) return WATER;
                if (b.hasBlockEntity()) return KEPT;
                if (Ground.soft(b) || b.is(BlockTags.OVERWORLD_NATURAL_LOGS)) continue;
                return Ground.earth(b) ? y : KEPT;
            }
            return KEPT;
        }

        private int at(int x, int z) { return x < x0 || z < z0 || x >= x0 + w || z >= z0 + d ? FOREIGN : h[(z - z0) * w + x - x0]; }

        private void skip(int x, int z, String reason) {
            left++;
            if (first == null) { first = new BlockPos(x, s.floorY, z); why = reason; }
        }

        private int made(int x, int z) {
            Claim c = PropertyData.get(lv).claimAt(x, z);
            return Works.made(lv, c == null ? new int[0] : new int[]{c.id}, x, z, gen(lv, x, z));
        }

        // -------------------------------------------------------------- round the building
        /** The height every column round the building should get: within reach of the floor, and lone holes and bumps near it evened out. */
        private void level() {
            goal = h.clone();
            int[] n = new int[8];
            for (int round = 0; round < 8; round++) {
                boolean changed = false;
                for (int i = 0; i < goal.length; i++) {
                    int x = x0 + i % w, z = z0 + i / w;
                    if (h[i] <= WATER || inside(x, z)) continue;
                    int k = room(s, gates, x, z), y = goal[i];
                    if (k <= 8) {
                        int c = 0;
                        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) {
                            int u = i % w + dx, v = i / w + dz, o = u < 0 || v < 0 || u >= w || v >= d || inside(x + dx, z + dz) ? FOREIGN : goal[v * w + u];
                            n[c++] = o <= WATER ? y : o;
                        }
                        Arrays.sort(n);
                        y = Math.max(n[2], Math.min(n[5], y));
                    }
                    y = Math.max(s.floorY - k, Math.min(s.floorY + k, y));
                    if (y != goal[i]) { goal[i] = y; changed = true; }
                }
                if (!changed) break;
            }
        }

        private void ring(int x, int z) {
            int y = at(x, z), k = room(s, gates, x, z);
            if (y <= WATER) return;
            int to = goal[(z - z0) * w + x - x0];
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            BlockState was = lv.getBlockState(q.set(x, y, z));
            boolean bare = k == 0 && was.is(Blocks.DIRT);
            int up = Ground.top(lv, x, z);
            boolean over = k == 0 && up > y;   // plants and trees in the strip go as well
            if (to == y && !bare && !over) return;
            if (keep(x, z)) return;
            if (Campus.covers(lv.getServer(), x, z)) { skip(x, z, "a build order in Sites covers it"); return; }
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (at(x + dx, z + dz) == WATER) { if (to != y) skip(x, z, "water or lava"); return; }
            if (Math.abs(to - y) > DEEP) { skip(x, z, "too high or too deep"); return; }
            if (Works.his(lv, x, z, made(x, z))) { skip(x, z, "something of yours"); return; }
            if (to != y && !rim.contains(BlockPos.asLong(x, 0, z)) && laid(was, lv.getBlockState(q.set(x, y - 1, z)))) { skip(x, z, "a path or floor"); return; }
            // a roof or a room under the grass: nothing is dug away over it
            for (int v = y - 1; v >= to - 1 && to < y; v--) if (!plain(lv.getBlockState(q.set(x, v, z)), was)) { skip(x, z, "something under the grass"); return; }
            if (to > y) {
                // whoever stands there steps up onto the new ground; a cart, a boat or a hung thing stops the work
                AABB box = new AABB(x, y + 1, z, x + 1, to + 1, z + 1);
                for (var e : lv.getEntities((net.minecraft.world.entity.Entity) null, box, e -> e.isAlive() && !e.isSpectator())) {
                    if (e instanceof net.minecraft.world.entity.LivingEntity l && !l.isPassenger()) { e.teleportTo(e.getX(), to + 1, e.getZ()); continue; }
                    if (e instanceof net.minecraft.world.entity.item.ItemEntity || e instanceof net.minecraft.world.entity.ExperienceOrb || e instanceof net.minecraft.world.entity.projectile.Projectile) continue;
                    skip(x, z, "something stands there");
                    return;
                }
            }
            for (int v = up; v > y; v--) {
                BlockState b = lv.getBlockState(q.set(x, v, z));
                if (b.is(BlockTags.OVERWORLD_NATURAL_LOGS)) fell(q.immutable());
                else if (!b.isAir() && (v <= to + 3 || !Ground.wildLeaves(b))) set(q, Blocks.AIR.defaultBlockState());
            }
            if (to == y && !bare) return;
            for (int v = y; v > to; v--) set(q.set(x, v, z), Blocks.AIR.defaultBlockState());
            for (int v = y; v < to; v++) if (v > y || was.is(BlockTags.DIRT)) set(q.set(x, v, z), Blocks.DIRT.defaultBlockState());
            if (cover == null) cover = Works.cover(lv, s.x0b, s.z0b, s.x1b, s.z1b);
            set(q.set(x, to, z), cover);
            if (to > s.floorY - k && to > gen(lv, x, z)) s.evened.put(BlockPos.asLong(x, 0, z), to);
        }

        private static int away(Site o, int x, int z) {
            return Math.max(Math.max(0, Math.max(o.x0b - x, x - o.x1b)), Math.max(0, Math.max(o.z0b - z, z - o.z1b)));
        }

        private void set(BlockPos q, BlockState b) {
            if (lv.getBlockState(q) == b) return;
            lv.setBlock(q, b, FLAGS);
            moved++;
        }

        private boolean fell(BlockPos log) {
            Set<BlockPos> tree = Ground.tree(lv, log);
            if (tree.isEmpty()) return false;
            int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
            for (BlockPos q : tree) {
                ax = Math.min(ax, q.getX()); ay = Math.min(ay, q.getY()); az = Math.min(az, q.getZ());
                bx = Math.max(bx, q.getX()); by = Math.max(by, q.getY()); bz = Math.max(bz, q.getZ());
                felled.add(q.asLong());
            }
            for (BlockPos q : tree) if (mine(q.getX(), q.getZ()) && !own.containsKey(q) && !Campus.covers(lv.getServer(), q.getX(), q.getZ())) set(q, Blocks.AIR.defaultBlockState());
            for (BlockPos q : BlockPos.betweenClosed(ax - 4, ay - 2, az - 4, bx + 4, by + 4, bz + 4)) {
                if (!ChunkGate.has(lv, q) || !Ground.wildLeaves(lv.getBlockState(q)) || !mine(q.getX(), q.getZ()) || own.containsKey(q) || Campus.covers(lv.getServer(), q.getX(), q.getZ()) || log(q)) continue;
                set(q.immutable(), Blocks.AIR.defaultBlockState());
            }
            return true;
        }

        /** Does a tree that stays hold these leaves? */
        private boolean log(BlockPos p) {
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, -2, -2), p.offset(2, 2, 2)))
                if (!felled.contains(q.asLong()) && ChunkGate.has(lv, q) && lv.getBlockState(q).is(BlockTags.OVERWORLD_NATURAL_LOGS)) return true;
            return false;
        }

        // -------------------------------------------------------------- inside the outline
        private boolean ours(BlockPos q, BlockState b) {
            BlockState p = own.get(q);
            if (p != null && p.getBlock() == b.getBlock()) return true;
            p = plan == null ? null : plan.was.get(q);
            return p != null && p.getBlock() == b.getBlock();
        }

        /**
         * The building's crew empties the whole outline up to the roof itself, so in a finished building only two things can be nature's: earth on top
         * of the roof, and a bank that still reaches from the floor to the height nature gave it. All else in there was put there since.
         */
        private void clear(int x, int z) {
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            int up = Ground.top(lv, x, z), t = up;
            for (; t > s.floorY; t--) {
                BlockState b = lv.getBlockState(q.set(x, t, z));
                if (!(b.isAir() || !ours(q, b) && (Ground.soft(b) || b.is(BlockTags.OVERWORLD_NATURAL_LOGS) || before && Halls.nest(b)))) break;
            }
            BlockState top = lv.getBlockState(q.set(x, t, z));
            boolean earth = t > s.floorY && Ground.earth(top) && !ours(q, top), bank = false;
            int low = t;
            if (earth) {
                for (; low > s.floorY; low--) { BlockState b = lv.getBlockState(q.set(x, low, z)); if (!Ground.earth(b) || ours(q, b)) break; }
                boolean rests = low <= s.floorY || ours(q.set(x, low, z), lv.getBlockState(q)), dirt = top.is(BlockTags.DIRT);
                if (before && (dirt || top.is(BlockTags.SAND))) bank = true;
                else if (before || rests && (dirt || low >= roof)) {
                    int nature = gen(lv, x, z);
                    bank = before ? t <= nature : t == nature || t == made(x, z);
                }
                if (!bank && !before) skip(x, z, "earth or stone somebody placed");
            }
            for (int y = up; y > t; y--) {
                BlockState b = lv.getBlockState(q.set(x, y, z));
                if (b.isAir() || !b.getFluidState().isEmpty() || ours(q, b)) continue;
                if (b.hasBlockEntity()) { if (before && Halls.nest(b)) set(q, Blocks.AIR.defaultBlockState()); continue; }
                if (b.is(BlockTags.OVERWORLD_NATURAL_LOGS)) { if (before || bank || stump(x, y, z)) fell(q.immutable()); continue; }
                if (Ground.wildLeaves(b)) { if (!log(q)) set(q, Blocks.AIR.defaultBlockState()); continue; }
                if (!before) {
                    if (!bank && (!b.canBeReplaced() || b.is(BlockTags.FLOWERS) || own.containsKey(new BlockPos(x, y - 1, z)) || !Ground.earth(lv.getBlockState(new BlockPos(x, y - 1, z))))) continue;
                    if (Works.planted(lv, q.immutable(), b)) continue;
                }
                set(q, Blocks.AIR.defaultBlockState());
            }
            if (bank) for (int y = t; y > low; y--) set(q.set(x, y, z), Blocks.AIR.defaultBlockState());
        }

        /** The rest of a wild tree whose foot the crew cut away: nothing under its lowest log. */
        private boolean stump(int x, int y, int z) {
            while (lv.getBlockState(new BlockPos(x, y, z)).is(BlockTags.OVERWORLD_NATURAL_LOGS)) y--;
            return y > s.floorY && lv.getBlockState(new BlockPos(x, y, z)).isAir();
        }

        /** A green roof of an older plan gets its deck: only cells that still hold what the plan put there. */
        private void ceiling() {
            if (plan == null || plan.was.isEmpty()) return;
            Map<BlockPos, Integer> index = new HashMap<>();
            for (int i = 0; i < s.pos.size(); i++) index.put(s.pos.get(i), i);
            List<BlockPos> cells = new ArrayList<>(plan.was.keySet());
            cells.sort(Comparator.comparingInt(BlockPos::getY));   // the deck before the layer on it
            for (BlockPos q : cells) {
                BlockState old = plan.was.get(q), then = plan.blocks.get(q), now = lv.getBlockState(q);
                Integer i = index.get(q);
                if (then == null || !mine(q.getX(), q.getZ()) || now.hasBlockEntity()) continue;
                // site builders list only what fits the design of today, so their old green is not in the list
                if (old == null ? i != null || !now.isAir() || index.get(q.below()) == null : now.getBlock() != old.getBlock() || i != null && s.state.get(i).getBlock() != now.getBlock()) continue;
                set(q, then);
                if (i != null) s.state.set(i, then); else { index.put(q, s.pos.size()); s.pos.add(q); s.state.add(then); s.next = s.pos.size(); }
            }
        }
    }
}
