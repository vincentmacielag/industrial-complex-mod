/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.property.Blueprint;
import net.indcomplex.property.Buildings;
import net.indcomplex.world.Arch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.*;

public final class Plans {
    private Plans() {}

    public static final class Plan {
        public final LinkedHashMap<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        /** cells that are opened and closed as a gate */
        public final List<BlockPos> gate = new ArrayList<>();
        /** mark kind (ammo_dump, command_post, barracks) -> spot for that mod block */
        public final Map<String, BlockPos> marks = new LinkedHashMap<>();
        public int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        public int floorY;
        public final Map<BlockPos, BlockState> was = new HashMap<>();
        /** wall runs: ground height under each column of the centre line, kept so an upgrade does not measure its own wall */
        public final Map<Long, Integer> grounds = new HashMap<>();
        void put(BlockPos p, BlockState s) {
            blocks.put(p, s);
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        public boolean isEmpty() { return blocks.isEmpty(); }
    }

    /** A part in its own frame: front = south, y 0 = ground block. */
    static final class Local {
        final LinkedHashMap<BlockPos, BlockState> b = new LinkedHashMap<>();
        final List<BlockPos> gate = new ArrayList<>();
        final Map<String, BlockPos> marks = new LinkedHashMap<>();
        final Map<BlockPos, BlockState> was = new HashMap<>();
        int w, d;
        void set(int x, int y, int z, BlockState s) { b.put(new BlockPos(x, y, z), s); }
        void set(int x, int y, int z, String fort) { set(x, y, z, FortBlocks.of(fort).defaultBlockState()); }
        void fill(int ax, int ay, int az, int bx, int by, int bz, String fort) {
            for (int y = ay; y <= by; y++) for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) set(x, y, z, fort);
        }
        void clear(int ax, int ay, int az, int bx, int by, int bz) {
            for (int y = ay; y <= by; y++) for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) set(x, y, z, Blocks.AIR.defaultBlockState());
        }
    }

    public static int ground(ServerLevel lv, int x, int z) {
        lv.getChunk(x >> 4, z >> 4);
        return lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
    }

    /**
     * Saved as the style of an order or a standing building: its blocks come from construct/fort2_*.json (tools/fort/gen_fort2.py).
     * A fort piece saved with any other style is from before and keeps the first plans for good. A later generation gets a new number.
     */
    public static final int FORT2 = 4202;
    /** The style a NEW order of this piece is saved with. */
    public static int styleNow(Catalogue.Piece p, int style) { return p != null && p.fort() ? FORT2 : style; }
    /** A second generation plan: its places for guards and weapons are {id, label, kind, x, y, z, raised, outside}. */
    private record Fort2(Local plan, List<net.indcomplex.milbase.SpotTable.Local> spots) {}
    private static final Map<String, Optional<Fort2>> FORT2S = new java.util.concurrent.ConcurrentHashMap<>();
    private static Fort2 fort2(String id, int tier) {
        return FORT2S.computeIfAbsent(id + "_t" + (tier + 1), n -> {
            try (InputStream in = Plans.class.getClassLoader().getResourceAsStream("data/indcomplex/construct/fort2_" + n + ".json")) {
                if (in == null) return Optional.empty();   // this piece has no second generation
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                List<BlockState> states = new ArrayList<>();
                for (JsonElement e : o.getAsJsonArray("palette"))
                    states.add(FortBlocks.map(net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), e.getAsString(), false).blockState()));
                Local l = new Local();
                l.w = o.get("w").getAsInt(); l.d = o.get("d").getAsInt();
                JsonArray b = o.getAsJsonArray("blocks");
                for (int i = 0; i < b.size(); i += 4) l.set(b.get(i).getAsInt(), b.get(i + 1).getAsInt(), b.get(i + 2).getAsInt(), states.get(b.get(i + 3).getAsInt()));
                for (var e : o.getAsJsonObject("marks").entrySet()) l.marks.put(e.getKey(), pos(e.getValue().getAsJsonArray(), 0));
                List<net.indcomplex.milbase.SpotTable.Local> spots = new ArrayList<>();
                for (JsonElement e : o.getAsJsonArray("spots")) {
                    JsonArray a = e.getAsJsonArray();
                    spots.add(new net.indcomplex.milbase.SpotTable.Local(a.get(0).getAsString(), a.get(1).getAsString(), net.indcomplex.milbase.SpotKind.valueOf(a.get(2).getAsString()),
                            new BlockPos(a.get(3).getAsInt(), a.get(4).getAsInt(), a.get(5).getAsInt()), Direction.SOUTH, a.get(6).getAsBoolean(), a.get(7).getAsBoolean()));
                }
                return Optional.of(new Fort2(l, List.copyOf(spots)));
            } catch (Exception ex) {
                IndComplex.LOG.error("[construct] bad fort plan {}", n, ex);
                return Optional.empty();
            }
        }).orElse(null);
    }
    /** The places of a piece saved with this style, or null when they are the ones of the first plans. */
    public static List<net.indcomplex.milbase.SpotTable.Local> spots(String id, int tier, int style) {
        Fort2 f = style == FORT2 ? fort2(id, Math.max(0, Math.min(2, tier))) : null;
        return f == null ? null : f.spots;
    }

    // ------------------------------------------------------------------ pieces
    /** A facility or fort piece centred on (cx, cz), turned by rot quarter turns. Returns null when there is nothing to build. */
    public static Plan piece(ServerLevel lv, Catalogue.Piece p, int tier, int style, int rot, int cx, int cz, Integer floorY) {
        Local l = local(p, tier, style);
        if (l == null || l.b.isEmpty()) return null;
        Rotation r = Rotation.values()[rot & 3];
        int ax = Integer.MAX_VALUE, az = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, bz = Integer.MIN_VALUE;
        for (BlockPos q : l.b.keySet()) {
            BlockPos t = q.rotate(r);
            ax = Math.min(ax, t.getX()); az = Math.min(az, t.getZ()); bx = Math.max(bx, t.getX()); bz = Math.max(bz, t.getZ());
        }
        int dx = cx - (bx - ax + 1) / 2 - ax, dz = cz - (bz - az + 1) / 2 - az;
        List<Integer> hs = new ArrayList<>();
        if (floorY == null) for (int x = ax; x <= bx; x += 3) for (int z = az; z <= bz; z += 3) hs.add(ground(lv, x + dx, z + dz));
        Collections.sort(hs);
        Plan out = new Plan();
        out.floorY = floorY != null ? floorY : hs.get(hs.size() / 2);
        BlockPos off = new BlockPos(dx, out.floorY, dz);
        for (var e : l.b.entrySet()) out.put(e.getKey().rotate(r).offset(off), e.getValue().rotate(r));
        for (BlockPos q : l.gate) out.gate.add(q.rotate(r).offset(off));
        l.was.forEach((q, b) -> out.was.put(q.rotate(r).offset(off), b == null ? null : b.rotate(r)));
        l.marks.forEach((k, q) -> out.marks.put(k, q.rotate(r).offset(off)));
        return out;
    }

    /** The world position of a cell of the plan's own frame (front = south, y 0 = ground block) for a building placed as by {@link #piece}; null without a plan. */
    public static BlockPos world(Catalogue.Piece p, int tier, int style, int rot, int cx, int cz, int floorY, int u, int y, int v) {
        Rotation r = Rotation.values()[rot & 3];
        String key = p.id() + "|" + tier + "|" + style + "|" + (rot & 3);
        int[] shift = SHIFT.get(key);
        if (shift == null) {
            Local l = local(p, tier, style);
            if (l == null || l.b.isEmpty()) return null;
            int ax = Integer.MAX_VALUE, az = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, bz = Integer.MIN_VALUE;
            for (BlockPos q : l.b.keySet()) {
                BlockPos t = q.rotate(r);
                ax = Math.min(ax, t.getX()); az = Math.min(az, t.getZ()); bx = Math.max(bx, t.getX()); bz = Math.max(bz, t.getZ());
            }
            SHIFT.put(key, shift = new int[]{(bx - ax + 1) / 2 + ax, (bz - az + 1) / 2 + az});
        }
        return new BlockPos(u, y, v).rotate(r).offset(cx - shift[0], floorY, cz - shift[1]);
    }
    private static final java.util.Map<String, int[]> SHIFT = new java.util.concurrent.ConcurrentHashMap<>();

    static Local local(Catalogue.Piece p, int tier, int style) {
        Local l = drawn(p, tier, style);
        if (l != null) decked(l);
        return l;
    }

    static boolean green(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.MUD);
    }
    /** Can this cell be looked through from below? */
    static boolean seen(BlockState under) {
        return under == null || under.isAir() || !(under.getBlock() instanceof SlabBlock || under.getBlock() instanceof StairBlock) && !under.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    private static void decked(Local l) {
        List<BlockPos> bare = new ArrayList<>();
        l.b.forEach((q, s) -> { if (q.getY() > 0 && green(s) && seen(l.b.get(q.below()))) bare.add(q); });
        if (bare.isEmpty()) return;
        Map<Integer, Map<BlockState, Integer>> rows = new HashMap<>();
        for (BlockPos q : bare) rows.putIfAbsent(q.getY(), new HashMap<>());
        l.b.forEach((q, s) -> {
            var row = rows.get(q.getY());
            if (row != null && !green(s) && s.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) row.merge(s, 1, Integer::sum);
        });
        for (BlockPos q : bare) {
            BlockState deck = rows.get(q.getY()).entrySet().stream().max(Map.Entry.<BlockState, Integer>comparingByValue().thenComparing(e -> e.getKey().toString())).map(Map.Entry::getKey).orElse(Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
            BlockState old = l.b.put(q, deck);
            l.was.put(q, old);
            BlockState over = l.b.get(q.above());
            if (over != null && !over.isAir() && !(over.getBlock() instanceof BushBlock)) continue;
            l.was.put(q.above(), over);
            l.b.put(q.above(), Blocks.MOSS_CARPET.defaultBlockState());
        }
    }

    private static Local drawn(Catalogue.Piece p, int tier, int style) {
        tier = Math.max(0, Math.min(tier, p.tiers() - 1));
        Local look = Looks.local(p.id(), style);
        if (look != null) return look;
        if (Halls.is(p.id())) return Halls.local(p.id());
        if (p.fort()) {
            Fort2 now = style == FORT2 ? fort2(p.id(), tier) : null;
            if (now != null) {   // callers may change their copy
                Local l = new Local();
                l.b.putAll(now.plan.b); l.marks.putAll(now.plan.marks); l.w = now.plan.w; l.d = now.plan.d;
                return l;
            }
            String id = p.id().equals("gate") ? new String[]{"fence_gate", "twall_gate", "hesco_gate"}[tier] : p.id();
            Local t = template(id, tier);
            if (t == null) t = p.id().equals("gate") ? gateFallback(new String[]{"fence", "twall", "hesco"}[tier], tier) : fallback(p.id(), tier);
            if ((p.id().equals("ammo_dump") || p.id().equals("command_post")) && !t.marks.containsKey(p.id())) {
                BlockPos m = new BlockPos(t.w / 2, 1, t.d / 2);
                t.marks.put(p.id(), m); t.b.remove(m);
            }
            return t;
        }
        Local l = new Local();
        if (p.tpl().startsWith("space:")) net.indcomplex.space.civil.SpacePlans.build(p.tpl().substring(6), (x, y, z, b) -> l.set(x, y, z, net.indcomplex.space.civil.SpaceStates.of(b)));
        else
        if (!p.tier().isEmpty()) {
            net.indcomplex.property.Tier t = net.indcomplex.property.Tier.byId(p.tier());
            Blueprint bp = Buildings.build(t, BlockPos.ZERO, Direction.SOUTH);
            // the blueprint turns SOUTH lots itself; posOfIndex gives positions relative to BlockPos.ZERO
            for (int i = 0; i < bp.total(); i++) if (bp.stateAt(i) != null) l.b.put(bp.posOfIndex(i), bp.stateAt(i));
        } else {
            if (p.styles().isEmpty()) return null;
            String nation = p.styles().get(Math.floorMod(style, p.styles().size()));
            for (Arch.Choice c : Arch.choices(nation, "landmark")) if (c.name().equals(p.tpl())) {
                Arch.place((x, y, z, s) -> l.set(x, y, z, s), nation, c, 0, 0, 0, Direction.SOUTH, 1234L, null);
                break;
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ walls
    /** gateAt value for a run without a gate (operator demo). */
    public static final BlockPos NO_GATE = new BlockPos(0, -2000, 0);
    /** Straight runs along x, then along z. gateAt = point the gate is put nearest to (null = middle of the longer run). */
    public static Plan wall(ServerLevel lv, Catalogue.Wall w, int tier, int x1, int z1, int x2, int z2, BlockPos gateAt, Map<Long, Integer> known) {
        Plan out = new Plan();
        Local seg = template(w.id() + "_segment", tier), gate = template(w.id() + "_gate", tier), end = template(w.id() + "_end", tier), corner = template(w.id() + "_corner", tier);
        if (seg == null) seg = wallFallback(w.id(), tier, w.heights()[tier]);
        if (gate == null) gate = gateFallback(w.id(), tier);
        List<int[]> runs = new ArrayList<>();   // {sx, sz, stepX, stepZ, length}
        int lx = Math.abs(x2 - x1) + 1, lz = Math.abs(z2 - z1) + 1;
        if (lx > 1) runs.add(new int[]{x1, z1, Integer.signum(x2 - x1), 0, lx});
        if (lz > 1) runs.add(new int[]{x2, z1, 0, Integer.signum(z2 - z1), lz});
        if (runs.isEmpty()) return out;
        boolean bent = runs.size() > 1;
        int gr = 0, gi;
        if (bent && runs.get(1)[4] > runs.get(0)[4]) gr = 1;
        if (NO_GATE.equals(gateAt)) gi = 0;
        else if (gateAt != null) {
            double best = Double.MAX_VALUE; int bi = 0;
            for (int k = 0; k < runs.size(); k++) { int[] q = runs.get(k); for (int i = 0; i < q[4]; i++) {
                double dd = gateAt.distSqr(new BlockPos(q[0] + q[2] * i, gateAt.getY(), q[1] + q[3] * i));
                if (dd < best) { best = dd; gr = k; bi = i; } } }
            gi = bi - gate.w / 2;
        } else gi = (runs.get(gr)[4] - gate.w) / 2;
        int half = seg.d / 2;
        boolean gateFits = !NO_GATE.equals(gateAt) && runs.get(gr)[4] >= gate.w + (bent ? half + 1 : 0);
        int lo = bent && gr == 1 ? half + 1 : 0, hi = runs.get(gr)[4] - gate.w - (bent && gr == 0 ? half + 1 : 0);
        gi = Math.max(lo, Math.min(gi, hi));
        out.floorY = at(lv, out, known, x1, z1);
        for (int k = 0; k < runs.size(); k++) {
            int[] q = runs.get(k);
            boolean here = gateFits && k == gr;
            // on a bent wall the outside of each run faces away from the other run
            boolean flipZ = bent && (k == 0 ? Integer.signum(z2 - z1) > 0 : Integer.signum(x2 - x1) > 0);
            boolean back = q[2] + q[3] < 0;
            boolean freeStart = !bent || k == 0, freeEnd = !bent || k == 1;
            for (int i = 0; i < q[4]; i++) {
                if (here && i >= gi && i < gi + gate.w) continue;
                if (bent && corner != null && (k == 0 ? i >= q[4] - 1 - corner.w / 2 : i <= corner.w / 2)) continue;   // the corner piece goes there
                int g = at(lv, out, known, q[0] + q[2] * i, q[1] + q[3] * i);
                if (end != null && freeEnd && i >= q[4] - end.w && !(here && q[4] - end.w < gi + gate.w)) column(out, q, i, end, i - (q[4] - end.w), back, flipZ, g);
                else if (end != null && freeStart && i < end.w && !(here && gi < end.w)) column(out, q, i, end, end.w - 1 - i, !back, flipZ, g);
                else column(out, q, i, seg, Math.floorMod(i, seg.w), back, flipZ, g);
            }
            if (here) {
                int g = at(lv, out, known, q[0] + q[2] * (gi + gate.w / 2), q[1] + q[3] * (gi + gate.w / 2));
                for (int i = 0; i < gate.w; i++) column(out, q, gi + i, gate, i, back, flipZ, g);
            }
        }
        if (bent) {
            int g = at(lv, out, known, x2, z1);
            if (corner != null) {
                // the template joins runs from the west and the north; turn it to meet ours
                Direction a = x2 > x1 ? Direction.WEST : Direction.EAST, b = z2 > z1 ? Direction.SOUTH : Direction.NORTH;
                Rotation turn = Rotation.NONE;
                for (Rotation r : Rotation.values()) { Direction p = r.rotate(Direction.WEST), q = r.rotate(Direction.NORTH); if ((p == a && q == b) || (p == b && q == a)) turn = r; }
                BlockPos mid = new BlockPos(corner.w / 2, 0, corner.d / 2).rotate(turn);
                BlockPos off = new BlockPos(x2 - mid.getX(), g, z1 - mid.getZ());
                for (var e : corner.b.entrySet()) out.put(e.getKey().rotate(turn).offset(off), e.getValue().rotate(turn));
            } else {
                int[] a = runs.get(0);
                for (int i = a[4]; i < a[4] + half; i++) column(out, a, i, seg, Math.floorMod(i, seg.w), a[2] < 0, false, g);
            }
        }
        return out;
    }

    private static int at(ServerLevel lv, Plan out, Map<Long, Integer> known, int x, int z) {
        long k = BlockPos.asLong(x, 0, z);
        Integer g = known == null ? null : known.get(k);
        if (g == null) g = ground(lv, x, z);
        out.grounds.put(k, g);
        return g;
    }

    /** Copies the template column tx onto position i of a run. flipX/flipZ mirror the template along / across the run. */
    private static void column(Plan out, int[] q, int i, Local t, int tx, boolean flipX, boolean flipZ, int g) {
        int x = q[0] + q[2] * i, z = q[1] + q[3] * i;
        boolean alongX = q[2] != 0;
        for (int dz = 0; dz < t.d; dz++) {
            int off = (flipZ ? t.d - 1 - dz : dz) - t.d / 2;
            for (int y = -4; y <= 16; y++) {
                BlockState s = t.b.get(new BlockPos(tx, y, dz));
                BlockPos at = new BlockPos(alongX ? x : x - off, g + y, alongX ? z + off : z);
                if (s != null && !(s.isAir() && out.blocks.containsKey(at))) {
                    if (flipX) s = s.mirror(Mirror.FRONT_BACK);
                    if (flipZ) s = s.mirror(Mirror.LEFT_RIGHT);
                    out.put(at, alongX ? s : s.rotate(Rotation.CLOCKWISE_90));
                }
                if (t.gate.contains(new BlockPos(tx, y, dz))) out.gate.add(at);
            }
        }
    }

    /** A fort template (already mapped to fort_ blocks) in its own frame: x along the wall, z across with front (outward) = south. */
    public record FortTemplate(Map<BlockPos, BlockState> blocks, List<BlockPos> gate, Map<String, BlockPos> marks, int w, int d) {}
    /** tier 0..2; null when there is no such template. */
    public static FortTemplate fortTemplate(String id, int tier) {
        Local l = template(id, tier);
        return l == null ? null : new FortTemplate(l.b, l.gate, l.marks, l.w, l.d);
    }

    // ------------------------------------------------------------------ templates
    private static final Map<String, Optional<Local>> CACHE = new HashMap<>();
    private static JsonObject sizes;
    public static void reset() { CACHE.clear(); FORT2S.clear(); SHIFT.clear(); sizes = null; }

    static Local template(String id, int tier) {
        if (id.equals("barracks")) return barracks(tier);
        String name = id + "_t" + (tier + 1);
        Local c = CACHE.computeIfAbsent(name, Plans::read).orElse(null);
        if (c == null) return null;
        Local l = new Local();   // callers may change their copy
        l.b.putAll(c.b); l.gate.addAll(c.gate); l.marks.putAll(c.marks); l.w = c.w; l.d = c.d;
        return l;
    }

    private static Optional<Local> read(String name) {
        String dir = "data/indcomplex/structure/fort/";
        ClassLoader cl = Plans.class.getClassLoader();
        try (InputStream in = cl.getResourceAsStream(dir + name + ".nbt")) {
            if (in == null) return Optional.empty();
            CompoundTag root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            if (sizes == null) try (InputStream s = cl.getResourceAsStream(dir + "sizes.json")) {
                sizes = s == null ? new JsonObject() : JsonParser.parseReader(new InputStreamReader(s)).getAsJsonObject();
            }
            JsonObject meta = sizes.has(name) ? sizes.getAsJsonObject(name) : new JsonObject();
            int anchor = meta.has("anchor") ? meta.get("anchor").getAsInt() : meta.has("anchor_y") ? meta.get("anchor_y").getAsInt() : 0;
            Local l = new Local();
            ListTag size = root.getList("size", Tag.TAG_INT); l.w = size.getInt(0); l.d = size.getInt(2);
            ListTag pal = root.getList("palette", Tag.TAG_COMPOUND);
            List<BlockState> states = new ArrayList<>();
            for (int i = 0; i < pal.size(); i++) states.add(FortBlocks.map(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), pal.getCompound(i))));
            for (Tag t : root.getList("blocks", Tag.TAG_COMPOUND)) {
                CompoundTag b = (CompoundTag) t; ListTag pos = b.getList("pos", Tag.TAG_INT);
                BlockState s = states.get(b.getInt("state"));
                if (s.is(Blocks.STRUCTURE_VOID) || s.is(Blocks.JIGSAW)) continue;
                l.set(pos.getInt(0), pos.getInt(1) - anchor, pos.getInt(2), s);
            }
            if (meta.has("gate")) for (JsonElement e : meta.getAsJsonArray("gate")) l.gate.add(pos(e.getAsJsonArray(), anchor));
            if (meta.has("marks") && meta.get("marks").isJsonObject()) for (var e : meta.getAsJsonObject("marks").entrySet())
                l.marks.put(e.getKey(), pos(e.getValue().getAsJsonArray(), anchor));
            return Optional.of(l);
        } catch (Exception ex) {
            IndComplex.LOG.error("[construct] bad fort template {}", name, ex);
            return Optional.empty();
        }
    }
    private static BlockPos pos(JsonArray a, int anchor) { return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt() - anchor, a.get(2).getAsInt()); }

    /**
     * The barracks, 11 x 9 in every tier (front = south): a bunk room with two double bunks, four lockers, a mess table,
     * hanging lamps, a porch and the Barracks block on the back wall. The mark stays air in the plan, so the ground there
     * is cleared and the real block goes in by the mark.
     */
    static Local barracks(int tier) {
        tier = Math.max(0, Math.min(tier, 2));
        Local l = new Local();
        l.w = 11; l.d = 9;
        String[] wall = {"spruce_planks", "bricks", "gray_concrete"}, post = {"spruce_log", "stone_bricks", "deepslate_bricks"},
                base = {"cobblestone", "stone_bricks", "polished_andesite"}, roof = {"dark_oak_planks", "polished_andesite", "deepslate_bricks"};
        l.clear(0, 1, 0, 10, 7, 8);
        l.fill(0, 0, 0, 10, 0, 8, "smooth_stone");
        l.fill(1, 0, 1, 9, 0, 6, tier == 0 ? "spruce_planks" : "polished_andesite");
        for (int x = 0; x <= 10; x++) for (int z = 0; z <= 7; z++) {
            if (x > 0 && x < 10 && z > 0 && z < 7) continue;
            l.set(x, 1, z, base[tier]);
            l.fill(x, 2, z, x, 4, z, wall[tier]);
            l.set(x, 5, z, post[tier]);
        }
        for (int x : new int[]{0, 10}) for (int z : new int[]{0, 7}) l.fill(x, 1, z, x, 5, z, post[tier]);
        for (int x : new int[]{5}) l.fill(x, 1, 0, x, 4, 0, post[tier]);
        // windows: wide in the timber hut, high slits in the hardened one
        BlockState pane = FortBlocks.map(Blocks.GLASS_PANE.defaultBlockState());
        int sill = tier == 2 ? 4 : 3;
        for (int x : new int[]{2, 3, 7, 8}) { l.set(x, sill, 7, pane.setValue(IronBarsBlock.EAST, true).setValue(IronBarsBlock.WEST, true));
            l.set(x, sill, 0, pane.setValue(IronBarsBlock.EAST, true).setValue(IronBarsBlock.WEST, true)); }
        for (int z : new int[]{3, 4}) for (int x : new int[]{0, 10}) l.set(x, sill, z, pane.setValue(IronBarsBlock.NORTH, true).setValue(IronBarsBlock.SOUTH, true));
        // roof with a parapet and two vents
        l.fill(0, 5, 0, 10, 5, 7, roof[tier]);
        l.fill(1, 6, 1, 9, 6, 6, roof[tier]);
        l.set(3, 7, 3, "iron_bars"); l.set(7, 7, 3, "iron_bars");
        // door, porch posts and awning, lamps outside
        Block door = tier == 0 ? Blocks.SPRUCE_DOOR : tier == 1 ? Blocks.DARK_OAK_DOOR : Blocks.IRON_DOOR;
        BlockState leaf = door.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        l.set(5, 1, 7, leaf); l.set(5, 2, 7, leaf.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        if (tier == 2) l.set(6, 2, 8, Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, Direction.SOUTH));
        for (int x : new int[]{3, 7}) l.fill(x, 1, 8, x, 3, 8, tier == 0 ? "spruce_fence" : "iron_bars");
        l.fill(3, 4, 8, 7, 4, 8, tier == 0 ? "spruce_slab" : "smooth_stone_slab");
        l.set(4, 3, 8, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        if (tier == 2) l.set(6, 2, 8, Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, Direction.SOUTH));
        // inside the door too, or the iron door only opens from the street
        if (tier == 2) l.set(6, 2, 6, Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, Direction.NORTH));
        // two double bunks, heads to the back wall, a post between the pairs
        Block bed = tier == 0 ? Blocks.BROWN_BED : tier == 1 ? Blocks.GREEN_BED : Blocks.GRAY_BED;
        BlockState foot = bed.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.FOOT);
        for (int x : new int[]{1, 3}) for (int y : new int[]{1, 3}) {
            l.set(x, y, 2, foot);
            l.set(x, y, 1, foot.setValue(BedBlock.PART, BedPart.HEAD));
        }
        for (int x : new int[]{2, 4}) l.fill(x, 1, 2, x, 3, 2, tier == 0 ? "spruce_fence" : "iron_bars");
        // lockers on the east wall
        BlockState locker = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        for (int z = 1; z <= 4; z++) { l.set(9, 1, z, locker); l.set(9, 2, z, locker.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)); }
        // mess table with two seats a side
        for (int x = 6; x <= 7; x++) {
            l.set(x, 1, 4, "spruce_fence");
            l.set(x, 2, 4, Blocks.SPRUCE_PRESSURE_PLATE.defaultBlockState());
            l.set(x, 1, 3, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
            l.set(x, 1, 5, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        }
        if (tier > 0) { l.set(1, 1, 6, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP)); l.set(2, 1, 6, Blocks.CRAFTING_TABLE.defaultBlockState()); }
        for (int x : new int[]{3, 7}) l.set(x, 4, 4, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        l.set(7, 4, 1, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        l.marks.put("barracks", new BlockPos(6, 1, 1));
        return l;
    }

    // ------------------------------------------------------------------ coded stand-ins (used while a template is missing)
    static Local fallback(String id, int tier) {
        Local l = new Local();
        switch (id) {
            case "watchtower" -> {
                String leg = new String[]{"spruce_log", "iron_block", "stone_bricks"}[tier], floor = tier == 0 ? "spruce_planks" : "stone_bricks";
                int h = 5 + tier;
                l.w = l.d = 5;
                l.clear(0, 1, 0, 4, h + 4, 4);
                for (int x : new int[]{0, 4}) for (int z : new int[]{0, 4}) { l.fill(x, 1, z, x, h, z, leg); l.fill(x, h + 2, z, x, h + 3, z, leg); }
                l.fill(2, 1, 2, 2, h, 2, leg);
                l.fill(0, h, 0, 4, h, 4, floor);
                for (int i = 1; i < 4; i++) for (BlockPos q : new BlockPos[]{new BlockPos(i, h + 1, 0), new BlockPos(i, h + 1, 4), new BlockPos(0, h + 1, i), new BlockPos(4, h + 1, i)}) l.set(q.getX(), q.getY(), q.getZ(), floor);
                for (int x : new int[]{0, 4}) for (int z : new int[]{0, 4}) l.set(x, h + 1, z, leg);
                l.fill(0, h + 4, 0, 4, h + 4, 4, floor);
                for (int y = 1; y <= h; y++) l.set(2, y, 3, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
                l.set(2, h, 3, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
            }
            case "pit_sandbag", "pit_concrete" -> {
                String m = id.equals("pit_sandbag") ? "sandstone" : "gray_concrete";
                l.w = l.d = 5;
                l.clear(0, 1, 0, 4, 3, 4);
                l.fill(0, 0, 0, 4, 0, 4, m);
                for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
                    boolean edge = x == 0 || x == 4 || z == 0 || z == 4;
                    if (edge && !(x == 2 && z == 4)) l.fill(x, 1, z, x, tier == 2 ? 2 : 1, z, m);
                }
                if (tier == 1) for (int x : new int[]{0, 4}) for (int z : new int[]{0, 4}) l.set(x, 2, z, m);
            }
            case "ammo_dump" -> {
                String m = new String[]{"sandstone", "mud_bricks", "deepslate_bricks"}[tier];
                l.w = 15; l.d = 13;
                l.clear(0, 1, 0, 14, 5, 12);
                l.fill(0, 0, 0, 14, 0, 12, "cobblestone");
                for (int x = 0; x < 15; x++) for (int z = 0; z < 13; z++)
                    if ((x < 2 || x > 12 || z < 2 || z > 10) && !(z > 10 && x >= 5 && x <= 9)) l.fill(x, 1, z, x, 2 + (tier > 0 ? 1 : 0), z, m);
                for (int x : new int[]{4, 10}) for (int z : new int[]{3, 8}) l.fill(x, 1, z, x, 3, z, "spruce_log");
                l.fill(4, 4, 3, 10, 4, 8, tier == 0 ? "spruce_planks" : "gray_concrete");
                l.marks.put("ammo_dump", new BlockPos(7, 1, 5));
            }
            default -> {   // bunker, command_post
                boolean cp = id.equals("command_post");
                String m = new String[]{"sandstone", "bricks", "gray_concrete"}[tier];
                l.w = cp ? 11 : 9; l.d = cp ? 9 : 7;
                int w = l.w - 1, d = l.d - 1;
                l.clear(0, 1, 0, w, 5, d);
                l.fill(0, 0, 0, w, 0, d, "smooth_stone");
                for (int x = 0; x <= w; x++) for (int z = 0; z <= d; z++) if (x == 0 || x == w || z == 0 || z == d) l.fill(x, 1, z, x, 3, z, m);
                for (int x = 2; x <= w - 2; x += 2) { l.clear(x, 2, 0, x, 2, 0); l.clear(x, 2, d, x, 2, d); }
                l.clear(w / 2, 1, d, w / 2, 2, d);
                l.fill(0, 4, 0, w, 4, d, m);
                if (cp) l.marks.put("command_post", new BlockPos(w / 2, 1, d / 2));
                l.set(1, 1, 1, Blocks.LANTERN.defaultBlockState());
                l.set(w - 1, 1, 1, Blocks.LANTERN.defaultBlockState());
            }
        }
        return l;
    }

    static Local wallFallback(String kind, int tier, int h) {
        Local l = new Local();
        l.w = 8; l.d = 1;
        for (int x = 0; x < 8; x++) switch (kind) {
            case "fence" -> {
                if (x == 0) l.fill(x, 1, 0, x, h, 0, tier == 2 ? "stone_brick_wall" : "spruce_fence");
                else l.fill(x, 1, 0, x, h, 0, "iron_bars");
                if (tier == 2) l.set(x, 0, 0, "stone_bricks");
            }
            case "twall" -> {
                l.fill(x, 1, 0, x, h - 1, 0, "light_gray_concrete");
                l.set(x, h, 0, tier == 0 ? "light_gray_concrete" : tier == 1 ? "bricks" : "iron_block");
            }
            default -> {
                l.d = 2;
                l.fill(x, 1, 0, x, h, 1, tier == 2 ? "deepslate_bricks" : x % 4 == 3 ? "mud_bricks" : "sandstone");
            }
        }
        return l;
    }

    static Local gateFallback(String kind, int tier) {
        Local l = new Local();
        l.w = 7; l.d = 1;
        String post = kind.equals("fence") ? "spruce_log" : kind.equals("twall") ? "gray_concrete" : "deepslate_bricks";
        for (int x : new int[]{0, 6}) l.fill(x, 1, 0, x, 4, 0, post);
        for (int x = 1; x <= 5; x++) for (int y = 1; y <= 3; y++) { l.set(x, y, 0, "iron_bars"); l.gate.add(new BlockPos(x, y, 0)); }
        l.fill(1, 4, 0, 5, 4, 0, post);
        // connect the bars sideways
        BlockState bars = FortBlocks.of("iron_bars").defaultBlockState().setValue(IronBarsBlock.EAST, true).setValue(IronBarsBlock.WEST, true);
        for (BlockPos q : l.gate) l.b.put(q, bars);
        return l;
    }
}
