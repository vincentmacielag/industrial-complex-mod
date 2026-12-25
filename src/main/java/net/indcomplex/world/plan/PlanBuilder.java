/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.plan;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Canvas;
import net.indcomplex.world.Arch;
import net.indcomplex.world.Lamps;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.*;

/** Draws a Plan onto a (deferred) factions.Canvas and puts the game functions into it. Runs on the BuildSlices worker thread: no world access except through Canvas/BuildSlices. */
public final class PlanBuilder {
    private PlanBuilder() {}
    /** Dev command can force a variant ("a".."h"); null = chosen by the site seed. */
    static volatile String forced;
    private static final Set<String> LOGGED = new HashSet<>();
    private static final Map<String, BlockState> STATES = new java.util.concurrent.ConcurrentHashMap<>();
    /** doors of the last plan built: world BlockPos of the street cell in front of each, per function (for /indcplan check). */
    static final List<Door> DOORS = Collections.synchronizedList(new ArrayList<>());
    static final List<BlockPos> GATES = Collections.synchronizedList(new ArrayList<>());
    static final List<String> FUNCS = Collections.synchronizedList(new ArrayList<>());
    record Door(String name, String func, BlockPos door, Direction front) {}

    public static List<Plan.Gate> mapGates(int cx, int cz) {
        try {
            Class<?> k = Class.forName("net.indcomplex.map.NationMap");
            if (!k.getField("mapMode").getBoolean(null)) return null;
            Object nm = k.getMethod("get").invoke(null);
            Object site = k.getMethod("siteAt", int.class, int.class, int.class).invoke(nm, cx, cz, 2);
            if (site == null) return null;
            String id = (String) site.getClass().getMethod("id").invoke(site);
            List<?> gs = (List<?>) k.getMethod("gates", String.class).invoke(nm, id);
            List<Plan.Gate> out = new ArrayList<>();
            for (Object g : gs) { Class<?> gc = g.getClass(); out.add(new Plan.Gate((String) gc.getMethod("side").invoke(g), (Integer) gc.getMethod("at").invoke(g), (Integer) gc.getMethod("w").invoke(g))); }
            return out;
        } catch (Throwable t) { return null; }
    }

    /** true when the map entry of the site at (cx,cz) has a harbour. */
    public static boolean mapHarbour(int cx, int cz) {
        try {
            Class<?> k = Class.forName("net.indcomplex.map.NationMap");
            if (!k.getField("mapMode").getBoolean(null)) return false;
            Object site = k.getMethod("siteAt", int.class, int.class, int.class).invoke(k.getMethod("get").invoke(null), cx, cz, 2);
            return site != null && site.getClass().getMethod("harbour").invoke(site) != null;
        } catch (Throwable t) { return false; }
    }

    /** A gate given in world sides (north = world -z) turned into this canvas' plan coordinates (the canvas may be rotated toward the sea). */
    static Plan.Gate toLocal(Canvas c, Plan p, Plan.Gate g) {
        Direction ws = dir(g.side());
        int[] xs = {c.wX(0, 0), c.wX(p.w - 1, 0), c.wX(0, p.d - 1), c.wX(p.w - 1, p.d - 1)}, zs = {c.wZ(0, 0), c.wZ(p.w - 1, 0), c.wZ(0, p.d - 1), c.wZ(p.w - 1, p.d - 1)};
        int minX = Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3])), minZ = Math.min(Math.min(zs[0], zs[1]), Math.min(zs[2], zs[3]));
        for (Direction ls : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            if (c.dir(ls) != ws) continue;
            boolean lx = ls.getAxis() == Direction.Axis.Z;   // along local x on a north/south side
            int n = lx ? p.w : p.d;
            for (int t = 0; t < n; t++) {
                int x = lx ? t : (ls == Direction.WEST ? 0 : p.w - 1), z = lx ? (ls == Direction.NORTH ? 0 : p.d - 1) : t;
                int off = ws.getAxis() == Direction.Axis.Z ? c.wX(x, z) - minX : c.wZ(x, z) - minZ;
                if (off == g.at()) return new Plan.Gate(ls.getName(), t, g.w());
            }
            return new Plan.Gate(ls.getName(), Math.min(n - 1, g.at()), g.w());
        }
        return g;
    }

    public static void init() { NeoForge.EVENT_BUS.addListener(PlanBuilder::commands); }

    // ---- lookup
    public static Plan find(String nation, String kind, int size, long seed) { return find(nation, kind, size, seed, false); }
    public static Plan find(String nation, String kind, int size, long seed, boolean harbour) {
        List<Plan> all = Plan.variants(nation, kind);
        Plan pick = null;
        if (forced != null) for (Plan p : all) if (p.variant.equals(forced)) pick = p;
        if (pick == null && !all.isEmpty()) {
            List<Plan> pool = new ArrayList<>();
            for (Plan p : all) if (p.variant.equals("b") == harbour) pool.add(p);
            if (pool.isEmpty()) pool = all;
            pick = pool.get((int) Math.floorMod(seed, (long) pool.size()));
        }
        String key = nation + "/" + kind;
        if (pick == null) { if (LOGGED.add(key)) IndComplex.LOG.info("plans: none for {} - old builder", key); return null; }
        String bad = pick.problem(size);
        if (bad != null) { if (LOGGED.add(key + pick.variant)) IndComplex.LOG.warn("plans: {} {} unusable ({}) - old builder", key, pick.variant, bad); return null; }
        return pick;
    }

    static BlockState state(String s) {
        return STATES.computeIfAbsent(s, k -> {
            try { return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), k, false).blockState(); }
            catch (Exception e) { IndComplex.LOG.warn("plans: bad block state '{}'", k); return Blocks.STONE.defaultBlockState(); }
        });
    }
    static Direction dir(String s) { Direction d = Direction.byName(s == null ? "south" : s.toLowerCase()); return d == null || d.getAxis().isVertical() ? Direction.SOUTH : d; }
    static Rotation rot(Direction f) { return f == Direction.SOUTH ? Rotation.NONE : f == Direction.WEST ? Rotation.CLOCKWISE_90 : f == Direction.NORTH ? Rotation.CLOCKWISE_180 : Rotation.COUNTERCLOCKWISE_90; }

    // ---- function table (type B): company id, roles
    static final Map<String, String[][]> FUNC = Map.ofEntries(
        Map.entry("bank", new String[][]{{"industrial_bank", "banker"}, {"industrial_bank", "clerk"}}),
        Map.entry("police", new String[][]{{"ironclad_security", "officer"}, {"ironclad_security", "guard"}}),
        Map.entry("property_office", new String[][]{{"cornerstone_realty", "agent"}}),
        Map.entry("trade_hall", new String[][]{{"miners_exchange", "salesperson"}}),
        Map.entry("machine_store", new String[][]{{"hartmann_machine_tools", "dealer"}}),
        Map.entry("hiring", new String[][]{{"machinist_union", "union"}, {"machinist_union", "machinist"}}),
        Map.entry("garage", new String[][]{{"rustys_salvage", "fence"}}),
        Map.entry("defense_office", new String[][]{{"fdpa", "officer"}}));

    /** Draw the whole plan. Same thread rules as every Canvas builder. */
    public static void draw(Canvas c, Plan p, long seed) { draw(c, p, seed, null); }
    public static void record(Canvas c, Plan p, long seed) {
        List<Door> doors = new ArrayList<>(DOORS); List<BlockPos> gates = new ArrayList<>(GATES); List<String> funcs = new ArrayList<>(FUNCS);
        try { draw(c, p, seed, null); }
        finally { DOORS.clear(); DOORS.addAll(doors); GATES.clear(); GATES.addAll(gates); FUNCS.clear(); FUNCS.addAll(funcs); }
    }
    /** mapGates = the real road ends from NationMap (null = use the plan's own gates). */
    public static void draw(Canvas c, Plan p, long seed, List<Plan.Gate> mapGates) {
        DOORS.clear(); GATES.clear(); FUNCS.clear();
        String nation = p.nation;
        net.indcomplex.world.Arch.Put put = (x, y, z, st) -> c.set(x, y, z, st);
        // ground
        BlockState[] gp = new BlockState[p.gpal.length]; for (int i = 0; i < gp.length; i++) gp[i] = state(p.gpal[i]);
        c.foundation(0, 0, p.w - 1, p.d - 1, Blocks.DIRT.defaultBlockState(), 26);
        int[][] gi = new int[p.d][p.w];
        for (int z = 0; z < p.d; z++) {
            int x = 0;
            for (String run : p.grows[z].split(",")) {
                run = run.trim(); if (run.isEmpty()) continue;
                int star = run.indexOf('*'); int idx = Integer.parseInt(star < 0 ? run : run.substring(0, star)); int n = star < 0 ? 1 : Integer.parseInt(run.substring(star + 1));
                for (int k = 0; k < n && x < p.w; k++, x++) { c.set(x, 0, z, gp[idx]); gi[z][x] = idx; }
            }
        }
        // free blocks
        BlockState[] bp = new BlockState[p.bpal.length]; for (int i = 0; i < bp.length; i++) bp[i] = state(p.bpal[i]);
        for (int i = 0; i + 3 < p.cells.length; i += 4) c.set(p.cells[i], p.cells[i + 1], p.cells[i + 2], bp[p.cells[i + 3]]);
        for (int i = 0; i + 6 < p.fills.length; i += 7) c.fill(p.fills[i], p.fills[i + 1], p.fills[i + 2], p.fills[i + 3], p.fills[i + 4], p.fills[i + 5], bp[p.fills[i + 6]]);
        // props
        for (Plan.Prop pr : p.props) Arch.prop(put, nation, pr.kind(), pr.x(), 0, pr.z(), dir(pr.front()), seed + pr.x() * 31L + pr.z());
        // buildings
        int idx = 0;
        for (Plan.Bld b : p.buildings) {
            Direction f = dir(b.front()); long s = b.seed() != 0 ? b.seed() : seed + (idx++);
            Arch.Placed pl = null; Arch.Choice ch = null; int by = b.y();
            Arch.Put bput = b.swap().isEmpty() ? put : swapped(put, b.swap());
            if (b.use().equals("landmark")) pl = Arch.landmark(bput, nation, b.name(), b.x(), by, b.z(), f);
            else for (Arch.Choice cc : Arch.choices(nation, b.use())) if (cc.name().equals(b.name())) ch = cc;
            if (ch != null) pl = Arch.place(bput, nation, ch, b.x(), by, b.z(), f, s, b.shop().isEmpty() ? null : b.shop());
            if (pl == null) { int[] wd = sizeOf(nation, b); pl = Arch.placeHouse(bput, nation, b.use(), b.x(), by, b.z(), wd[0], wd[1], 3, f, s, b.shop().isEmpty() ? null : b.shop()); }
            final Arch.Placed fp = pl;
            for (var l : fp.labels()) Sites6Bridge.label(c, l);
            if (fp.door() != null) {
                BlockPos dp = fp.door(); Direction ff = f;
                c.after.add(() -> DOORS.add(new Door(b.name(), b.func(), c.pos(dp.getX(), dp.getY(), dp.getZ()), c.dir(ff))));
            }
            if (!b.func().isEmpty()) function(c, b, fp, f);
            if (b.sale()) { int[] wd = lotSize(nation, b); c.lots.add(new Canvas.LotSpec(b.x(), b.z(), b.x() + wd[0] - 1, b.z() + wd[1] - 1, 8, "house", net.indcomplex.property.LotPrice.of(nation, "house", wd[0] * wd[1], net.indcomplex.property.LotPrice.BUILT))); }
        }
        // lots (type A)
        for (Plan.Lot l : p.lots) lot(c, nation, l);
        // lamps
        for (Plan.Lamp l : p.lamps) { Direction f = dir(l.facing()); Lamps.street((pos, st) -> c.set(pos.getX(), pos.getY(), pos.getZ(), st), new BlockPos(l.x(), l.y(), l.z()), f); }
        // cars
        for (Plan.Car k : p.cars) {
            BlockPos at = c.pos(k.x(), 0, k.z()); float yaw = k.yaw(); String kind = k.kind();
            c.after.add(() -> { try { if (c.lv instanceof ServerLevel lv) net.indcomplex.vehicles.ParkedCars.spot(lv, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, yaw, kind); } catch (Exception e) { IndComplex.LOG.warn("plan car failed", e); } });
        }
        Direction[] stalls = stalls(p);
        java.util.Map<Long, Boolean> green = green(p);
        for (int i = 0; i < p.people.size(); i++) {
            Plan.Person q = p.people.get(i); int x = q.x(), z = q.z(); Direction f = stalls[i];
            if (f != null) { for (long k : tree(green, q, f)) c.set(BlockPos.getX(k), BlockPos.getY(k), BlockPos.getZ(k), Blocks.AIR.defaultBlockState()); net.indcomplex.world.NationStall.draw(c::set, nation, x, q.y(), z, f, i); x += 2 * f.getStepX(); z += 2 * f.getStepZ(); }
            c.npc(x, q.y(), z, nation, switch (q.kind()) { case "guard", "officer" -> "guard"; case "trader" -> "merchant"; default -> "patrol"; });
        }
        List<Plan.Gate> gl = p.gates;
        if (mapGates != null && !mapGates.isEmpty()) { List<Plan.Gate> loc = new ArrayList<>(); for (Plan.Gate g : mapGates) loc.add(toLocal(c, p, g)); gl = loc; for (Plan.Gate g : loc) stub(c, p, gp, gi, g); }
        for (Plan.Gate g : gl) {
            int gx = g.side().equals("west") ? 0 : g.side().equals("east") ? p.w - 1 : g.at(), gz = g.side().equals("north") ? 0 : g.side().equals("south") ? p.d - 1 : g.at();
            c.after.add(() -> GATES.add(c.pos(gx, 0, gz)));
        }
    }

    /** name-only colour variant: block ids replaced, properties that exist on both blocks are kept. */
    static Arch.Put swapped(Arch.Put put, Map<String, String> swap) {
        Map<net.minecraft.world.level.block.Block, net.minecraft.world.level.block.Block> m = new HashMap<>();
        for (var e : swap.entrySet()) {
            net.minecraft.resources.ResourceLocation tl = e.getValue().contains(":") ? net.minecraft.resources.ResourceLocation.parse(e.getValue()) : net.minecraft.resources.ResourceLocation.withDefaultNamespace(e.getValue());
            net.minecraft.resources.ResourceLocation sl = e.getKey().contains(":") ? net.minecraft.resources.ResourceLocation.parse(e.getKey()) : net.minecraft.resources.ResourceLocation.withDefaultNamespace(e.getKey());
            var src = BuiltInRegistries.BLOCK.getOptional(sl); var dst = BuiltInRegistries.BLOCK.getOptional(tl);
            if (src.isPresent() && dst.isPresent()) m.put(src.get(), dst.get());
            else if (LOGGED.add("swap" + e.getKey())) IndComplex.LOG.warn("plans: swap {} -> {} unknown block", e.getKey(), e.getValue());
        }
        return (x, y, z, st) -> {
            var to = m.get(st.getBlock());
            if (to != null) { BlockState n = to.defaultBlockState(); for (var pr : st.getProperties()) if (n.hasProperty(pr)) n = copy(n, st, pr); st = n; }
            put.set(x, y, z, st);
        };
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    static BlockState copy(BlockState n, BlockState from, net.minecraft.world.level.block.state.properties.Property pr) { return n.setValue(pr, from.getValue(pr)); }

    static boolean paved(BlockState st) {
        String n = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
        return n.matches(".*(stone|cobble|brick|andesite|gravel|path|slab|concrete|terracotta|polished|planks|mud_bricks|deepslate|granite|diorite|tuff|sandstone).*") && !n.contains("snow");
    }
    static boolean wet(BlockState st) { String n = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath(); return n.equals("air") || n.contains("water") || n.contains("ice"); }

    /** Road stub from the pad edge to the plan's first paved cell: 5 road + 1 walk each side; deck with low walls over water; fences, lamps and trees in the way are removed. */
    static boolean inBuilding(Plan p, int x, int z) {
        for (Plan.Bld b : p.buildings) {
            int[] wd = sizeOf(p.nation, b);
            boolean ns = b.front().equals("north") || b.front().equals("south");
            if (x >= b.x() && x < b.x() + wd[ns ? 0 : 1] && z >= b.z() && z < b.z() + wd[ns ? 1 : 0]) return true;
        }
        return false;
    }

    static void stub(Canvas c, Plan p, BlockState[] gp, int[][] gi, Plan.Gate g) {
        int[] cnt = new int[gp.length];
        for (int[] row : gi) for (int i : row) cnt[i]++;
        int road = -1, walk = -1;
        for (int i = 0; i < gp.length; i++) if (paved(gp[i]) && (road < 0 || cnt[i] > cnt[road])) road = i;
        for (int i = 0; i < gp.length; i++) if (paved(gp[i]) && i != road && (walk < 0 || cnt[i] > cnt[walk])) walk = i;
        if (road < 0) return;
        if (walk < 0) walk = road;
        boolean alongX = g.side().equals("north") || g.side().equals("south");   // the stub runs along z when the gate is on a north/south side
        int sx = g.side().equals("east") ? -1 : 1, sz = g.side().equals("south") ? -1 : 1;
        int start = alongX ? (g.side().equals("south") ? p.d - 1 : 0) : (g.side().equals("east") ? p.w - 1 : 0);
        for (int step = 0; step < 48; step++) {
            int along = start + (alongX ? sz : sx) * step;
            if (along < 0 || along >= (alongX ? p.d : p.w)) break;
            int cx = alongX ? g.at() : along, cz = alongX ? along : g.at();
            if (step > 0 && cx >= 0 && cz >= 0 && cx < p.w && cz < p.d && paved(gp[gi[cz][cx]]) && step > 2) { if (step > 0) break; }
            for (int o = -3; o <= 3; o++) {
                int x = alongX ? cx + o : cx, z = alongX ? cz : cz + o;
                if (x < 0 || z < 0 || x >= p.w || z >= p.d || inBuilding(p, x, z)) continue;   // combbuild: never through a building
                boolean water = wet(gp[gi[z][x]]);
                c.fill(x, 1, z, x, 8, z, Blocks.AIR.defaultBlockState());
                if (water) {
                    c.fill(x, -1, z, x, -1, z, Blocks.STONE_BRICKS.defaultBlockState());
                    if (Math.abs(o) == 3) c.set(x, 1, z, Blocks.STONE_BRICK_WALL.defaultBlockState());
                }
                c.set(x, 0, z, Math.abs(o) == 3 ? gp[walk] : gp[road]);
            }
        }
    }

    public static Direction[] stalls(Plan p) {
        Direction[] out = new Direction[p.people.size()];
        Set<Long> want = new HashSet<>(), posts = new HashSet<>();
        for (Plan.Person q : p.people) if (q.kind().equals("trader")) for (Direction f : Direction.Plane.HORIZONTAL) for (int[] u : POSTS) want.add(post(q, f, u).asLong());
        boolean[] wood = new boolean[p.bpal.length];
        for (int i = 0; i < wood.length; i++) { String n = p.bpal[i].split("\\[")[0]; wood[i] = n.endsWith("_fence") || n.endsWith("_log") || n.endsWith("_wall"); }
        for (int i = 0; i + 3 < p.cells.length; i += 4) if (wood[p.cells[i + 3]]) { long k = BlockPos.asLong(p.cells[i], p.cells[i + 1], p.cells[i + 2]); if (want.contains(k)) posts.add(k); }
        for (int i = 0; i + 6 < p.fills.length; i += 7) if (wood[p.fills[i + 6]]) for (long k : want) { int x = BlockPos.getX(k), y = BlockPos.getY(k), z = BlockPos.getZ(k);
            if (x >= p.fills[i] && y >= p.fills[i + 1] && z >= p.fills[i + 2] && x <= p.fills[i + 3] && y <= p.fills[i + 4] && z <= p.fills[i + 5]) posts.add(k); }
        for (int i = 0; i < out.length; i++) { Plan.Person q = p.people.get(i); if (!q.kind().equals("trader")) continue;
            for (Direction f : Direction.Plane.HORIZONTAL) { boolean all = true; for (int[] u : POSTS) all &= posts.contains(post(q, f, u).asLong()); if (all) { out[i] = f; break; } } }
        return out;
    }
    private static final int[][] POSTS = {{-2, 1, 0}, {2, 1, 0}, {-2, 3, 0}, {2, 3, 0}, {-2, 1, 1}, {2, 1, 1}, {-2, 3, 1}, {2, 3, 1}};
    private static BlockPos post(Plan.Person q, Direction f, int[] u) {
        Direction r = f.getClockWise();
        return new BlockPos(q.x() + r.getStepX() * u[0] + f.getStepX() * u[1], q.y() + u[2], q.z() + r.getStepZ() * u[0] + f.getStepZ() * u[1]);
    }

    public static void drawOldStall(net.indcomplex.world.Canvas c, Plan p, int who, Direction f, Set<Long> tree) {
        Plan.Person q = p.people.get(who);
        Direction r = f.getClockWise();
        BlockPos a = new BlockPos(q.x() - 2 * r.getStepX() + f.getStepX(), q.y(), q.z() - 2 * r.getStepZ() + f.getStepZ());
        BlockPos b = new BlockPos(q.x() + 2 * r.getStepX() + 3 * f.getStepX(), q.y() + 3, q.z() + 2 * r.getStepZ() + 3 * f.getStepZ());
        net.minecraft.world.level.levelgen.structure.BoundingBox box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(a, b);
        BlockState[] bp = new BlockState[p.bpal.length]; for (int i = 0; i < bp.length; i++) bp[i] = state(p.bpal[i]);
        for (int i = 0; i + 3 < p.cells.length; i += 4) if (box.isInside(p.cells[i], p.cells[i + 1], p.cells[i + 2]) || tree.contains(BlockPos.asLong(p.cells[i], p.cells[i + 1], p.cells[i + 2]))) c.set(p.cells[i], p.cells[i + 1], p.cells[i + 2], bp[p.cells[i + 3]]);
        for (int i = 0; i + 6 < p.fills.length; i += 7)
            for (int x = Math.max(p.fills[i], box.minX()); x <= Math.min(p.fills[i + 3], box.maxX()); x++)
                for (int y = Math.max(p.fills[i + 1], box.minY()); y <= Math.min(p.fills[i + 4], box.maxY()); y++)
                    for (int z = Math.max(p.fills[i + 2], box.minZ()); z <= Math.min(p.fills[i + 5], box.maxZ()); z++) c.set(x, y, z, bp[p.fills[i + 6]]);
        for (long k : tree) for (int i = 0; i + 6 < p.fills.length; i += 7) {
            int x = BlockPos.getX(k), y = BlockPos.getY(k), z = BlockPos.getZ(k);
            if (x >= p.fills[i] && y >= p.fills[i + 1] && z >= p.fills[i + 2] && x <= p.fills[i + 3] && y <= p.fills[i + 4] && z <= p.fills[i + 5]) c.set(x, y, z, bp[p.fills[i + 6]]);
        }
    }

    /** The plan's leaves (true) and logs (false), by cell. */
    public static java.util.Map<Long, Boolean> green(Plan p) {
        Boolean[] kind = new Boolean[p.bpal.length];
        for (int i = 0; i < kind.length; i++) { String n = p.bpal[i].split("\\[")[0]; kind[i] = n.endsWith("_leaves") ? Boolean.TRUE : n.endsWith("_log") ? Boolean.FALSE : null; }
        java.util.Map<Long, Boolean> g = new HashMap<>();
        for (int i = 0; i + 3 < p.cells.length; i += 4) if (kind[p.cells[i + 3]] != null) g.put(BlockPos.asLong(p.cells[i], p.cells[i + 1], p.cells[i + 2]), kind[p.cells[i + 3]]);
        for (int i = 0; i + 6 < p.fills.length; i += 7) if (kind[p.fills[i + 6]] != null)
            for (int x = p.fills[i]; x <= p.fills[i + 3]; x++) for (int y = p.fills[i + 1]; y <= p.fills[i + 4]; y++) for (int z = p.fills[i + 2]; z <= p.fills[i + 5]; z++) g.put(BlockPos.asLong(x, y, z), kind[p.fills[i + 6]]);
        return g;
    }

    /** No tree on a stall: the crown (and trunk) of every tree whose leaves hang within one block of the stall. */
    public static Set<Long> tree(java.util.Map<Long, Boolean> g, Plan.Person q, Direction f) {
        Direction r = f.getClockWise();
        int cx = q.x() + 2 * f.getStepX(), cz = q.z() + 2 * f.getStepZ(), low = q.y() + 2;
        Set<Long> out = new HashSet<>();
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        for (int u = -3; u <= 3; u++) for (int v = 0; v <= 4; v++) for (int y = low; y <= q.y() + 7; y++) {
            BlockPos at = new BlockPos(q.x() + r.getStepX() * u + f.getStepX() * v, y, q.z() + r.getStepZ() * u + f.getStepZ() * v);
            if (Boolean.TRUE.equals(g.get(at.asLong())) && out.add(at.asLong())) todo.add(at);
        }
        while (!todo.isEmpty()) {
            BlockPos at = todo.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = at.offset(dx, dy, dz);
                if (n.getY() >= low && n.getY() <= q.y() + 10 && Math.abs(n.getX() - cx) <= 6 && Math.abs(n.getZ() - cz) <= 6 && Boolean.TRUE.equals(g.get(n.asLong())) && out.add(n.asLong())) todo.add(n);
            }
        }
        for (long k : new ArrayList<>(out)) {                              // trunks: a log column under a leaf that reaches the ground
            BlockPos at = BlockPos.of(k).below(); List<Long> column = new ArrayList<>();
            while (Boolean.FALSE.equals(g.get(at.asLong()))) { column.add(at.asLong()); at = at.below(); }
            if (!column.isEmpty() && at.getY() < q.y()) out.addAll(column);
        }
        return out;
    }

    public static Arch.Placed drawBuilding(Arch.Put out, Plan p, long seed, int index) {
        String nation = p.nation;
        Arch.Put put = (x, y, z, st) -> { if (y >= 0) out.set(x, y, z, st); };
        int idx = 0;
        for (int i = 0; i < p.buildings.size(); i++) {
            Plan.Bld b = p.buildings.get(i);
            long s = b.seed() != 0 ? b.seed() : seed + (idx++);
            if (i != index) continue;
            Arch.Put bput = b.swap().isEmpty() ? put : swapped(put, b.swap());
            for (Arch.Choice cc : Arch.choices(nation, b.use())) if (cc.name().equals(b.name())) {
                return Arch.place(bput, nation, cc, b.x(), b.y(), b.z(), dir(b.front()), s, b.shop().isEmpty() ? null : b.shop());
            }
        }
        return null;
    }

    public static Direction dirOf(String s) { return dir(s); }
    /** Width and depth of this nation's building, seen from its front. */
    public static int[] sizeOf(String nation, Plan.Bld b) {
        for (Arch.Choice cc : Arch.choices(nation, b.use())) if (cc.name().equals(b.name())) return new int[]{cc.w(), cc.d()};
        return new int[]{12, 12};
    }
    /** The same along the plan's x and z: turned for a front that faces east or west. */
    public static int[] lotSize(String nation, Plan.Bld b) {
        int[] wd = sizeOf(nation, b);
        return dir(b.front()).getAxis() == Direction.Axis.Z ? wd : new int[]{wd[1], wd[0]};
    }

    /** Type B: NPCs of the function stand at the building's marks (clerk, banker ...), else two blocks inside the door. */
    static void function(Canvas c, Plan.Bld b, Arch.Placed pl, Direction f) {
        String[][] who = FUNC.get(b.func());
        if (who == null) { FUNCS.add("lot-func " + b.func() + " in building " + b.name() + " (use a lot)"); return; }
        List<BlockPos> clerks = new ArrayList<>();
        for (var m : pl.marks()) if (m.kind().equals("clerk") || m.kind().equals("desk") || m.kind().equals("counter")) clerks.add(m.pos());
        BlockPos in = pl.door() == null ? null : pl.door().relative(f.getOpposite(), 2);
        int n = 0;
        for (String[] w : who) {
            BlockPos at = n < clerks.size() ? clerks.get(n) : in; n++;
            if (at == null) { FUNCS.add("no spot for " + b.func() + " in " + b.name()); continue; }
            final BlockPos fa = at; final String co = w[0], role = w[1];
            c.after.add(() -> { try { if (c.lv instanceof ServerLevel lv) { BlockPos wp = c.pos(fa.getX(), fa.getY() + 1, fa.getZ()); Hooks.spawnNpc.spawn(lv, wp, co, role); } } catch (Exception e) { IndComplex.LOG.warn("plan function npc failed", e); } });
        }
        if (clerks.isEmpty()) FUNCS.add("no clerk mark in " + b.name() + " for " + b.func() + " (NPC stands inside the door)");
    }

    /** Type A: a registered lot builder builds the whole lot. */
    static void lot(Canvas c, String nation, Plan.Lot l) {
        var builder = Hooks.siteBuilders.get(l.kind());
        c.fill(l.x(), 0, l.z(), l.x() + l.w() - 1, 0, l.z() + l.d() - 1, net.indcomplex.world.B.AND_P);
        if (builder == null) { FUNCS.add("lot kind " + l.kind() + " has no builder (paved lot only)"); return; }
        Direction f = dir(l.front());
        BlockPos centre = c.pos(l.x() + l.w() / 2, 0, l.z() + l.d() / 2);
        Rotation r = rot(c.dir(f));
        var nat = net.indcomplex.factions.Nation.get(nation);
        String nm = nat == null ? l.kind() : nat.name();
        c.after.add(() -> { try { if (c.lv instanceof ServerLevel lv) builder.build(lv, centre, r, nation, nm); } catch (Exception e) { IndComplex.LOG.warn("plan lot {} failed", l.kind(), e); } });
    }

    // ---- dev commands
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcplan").requires(s -> s.hasPermission(2))
            .then(Commands.literal("reload").executes(c -> { Plan.reload(); c.getSource().sendSuccess(() -> Component.literal("plans reloaded"), false); return 1; }))
            .then(Commands.literal("check").executes(c -> { PlanCheck.run(c.getSource()); return 1; }))
            .then(Commands.literal("build")
                .then(Commands.argument("nation", StringArgumentType.word())
                    .then(Commands.argument("kind", StringArgumentType.word())
                        .executes(c -> build(c.getSource(), StringArgumentType.getString(c, "nation"), StringArgumentType.getString(c, "kind"), null, null))
                        .then(Commands.argument("variant", StringArgumentType.word())
                            .executes(c -> build(c.getSource(), StringArgumentType.getString(c, "nation"), StringArgumentType.getString(c, "kind"), StringArgumentType.getString(c, "variant"), null))
                            .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> build(c.getSource(), StringArgumentType.getString(c, "nation"), StringArgumentType.getString(c, "kind"), StringArgumentType.getString(c, "variant"), BlockPosArgument.getBlockPos(c, "pos")))))))));
    }

    static int build(net.minecraft.commands.CommandSourceStack src, String nation, String kind, String variant, BlockPos pos) {
        int size = switch (kind) { case "capital" -> 208; case "town" -> 104; case "colony" -> 128; case "hamlet" -> 56; case "outpost" -> 52; default -> 0; };
        if (size == 0 || net.indcomplex.factions.Nation.get(nation) == null) { src.sendFailure(Component.literal("kind = capital|town|colony|hamlet|outpost, nation must exist")); return 0; }
        forced = variant;
        Plan p = find(nation, kind, size, 0);
        if (p == null) { forced = null; src.sendFailure(Component.literal("no usable plan " + nation + "/" + kind + (variant == null ? "" : "_" + variant) + " (see log)")); return 0; }
        BlockPos at0 = pos != null ? pos : BlockPos.containing(src.getPosition());
        src.getLevel().getChunk(at0.getX() >> 4, at0.getZ() >> 4);
        BlockPos at = new BlockPos(at0.getX(), src.getLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, at0.getX(), at0.getZ()), at0.getZ());   // y of the argument is ignored: the pad sits on the ground there
        net.indcomplex.factions.Sites6.buildSite(src.getLevel(), at, Rotation.NONE, nation, p.name, size, kind, size / 2, c -> {});
        src.sendSuccess(() -> Component.literal("Building plan " + nation + "/" + kind + "_" + p.variant + " \"" + p.name + "\" centred at " + at.toShortString() + " (watch the log for 'site placed')"), true);
        return 1;
    }
}
