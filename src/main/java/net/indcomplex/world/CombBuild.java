/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.factions.BuildSlices;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.map.NationMap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public final class CombBuild {
    private CombBuild() {}

    static final long BUDGET_NS = 8_000_000L;
    private static final String FILE = "/data/indcomplex/combbuild/patch.txt";
    private static final int[][] NEVER = {{95, -34, 128, -5}, {356, -475, 388, -446}, {401, -246, 444, -203}};

    record Cell(BlockPos pos, int old, int now) {}
    record Piece(String id, List<Cell> cells, BoundingBox box) {}
    record Patch(List<String> states, List<Piece> pieces) {}
    public enum Result { DONE, ALREADY, UNLOADED, KEPT, CHANGED }

    private static Patch patch;
    private static final Set<String> told = new TreeSet<>();
    private static String why = "";   // why the last piece was left
    private static BlockState[] states;
    private static int cursor, pause, written, finished;

    public static void init() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> tick(e.getServer()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { states = null; cursor = pause = written = finished = 0; told.clear(); });
        Checks.add("combbuild", CombBuild::check);
    }

    static final class Data extends SavedData {
        final Set<String> done = new TreeSet<>();
        static Data get(ServerLevel ow) {
            return ow.getDataStorage().computeIfAbsent(new Factory<>(Data::new, (t, p) -> {
                Data d = new Data();
                d.done.addAll(t.getCompound("done").getAllKeys());
                return d;
            }, null), "indc_combbuild");
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            CompoundTag c = new CompoundTag();
            for (String id : done) c.putBoolean(id, true);
            t.put("done", c);
            return t;
        }
    }

    static Patch read() {
        List<String> st = new ArrayList<>(); List<Piece> pieces = new ArrayList<>();
        try (InputStream in = CombBuild.class.getResourceAsStream(FILE)) {
            if (in == null) return new Patch(st, pieces);
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String id = null; List<Cell> cells = new ArrayList<>();
            for (String l = r.readLine(); ; l = r.readLine()) {
                if (l == null || l.startsWith("P ")) {
                    if (id != null) pieces.add(piece(id, cells));
                    if (l == null) break;
                    id = l.substring(2); cells = new ArrayList<>();
                } else if (l.startsWith("S ")) st.add(l.substring(2));
                else if (l.startsWith("C ")) {
                    String[] a = l.split(" ");
                    cells.add(new Cell(new BlockPos(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3])), Integer.parseInt(a[4]), Integer.parseInt(a[5])));
                }
            }
        } catch (Exception ex) { IndComplex.LOG.error("combbuild: the repair list could not be read", ex); pieces.clear(); }
        return new Patch(st, pieces);
    }

    static Piece piece(String id, List<Cell> cells) {
        BoundingBox b = new BoundingBox(cells.get(0).pos());
        for (Cell c : cells) b.encapsulate(c.pos());
        return new Piece(id, cells, b);
    }

    /** null for a state this build does not know (that piece is then never written). */
    static BlockState parse(ServerLevel lv, String s) {
        try { return BlockStateParser.parseForBlock(lv.registryAccess().lookupOrThrow(Registries.BLOCK), s, false).blockState(); }
        catch (Exception ex) { IndComplex.LOG.warn("combbuild: unknown block state {}", s); return null; }
    }

    static void tick(MinecraftServer server) {
        if (!Lanes.on("combbuild") || !NationMap.mapMode || server.getTickCount() < 200 || BuildSlices.busy()) return;
        if (pause > 0) { pause--; return; }
        long end = System.nanoTime() + BUDGET_NS;
        ServerLevel ow = server.overworld();
        try {
            if (patch == null) patch = read();
            if (states == null) states = patch.states().stream().map(s -> parse(ow, s)).toArray(BlockState[]::new);
            Data d = Data.get(ow);
            while (cursor < patch.pieces().size() && System.nanoTime() < end) {
                Piece p = patch.pieces().get(cursor++);
                if (d.done.contains(p.id())) continue;
                Result res = apply(ow, p, states);
                if (res == Result.DONE || res == Result.ALREADY) {
                    d.done.add(p.id()); d.setDirty();
                    if (res == Result.DONE) { written++; IndComplex.LOG.info("combbuild: repaired {}", p.id()); }
                    finished++;
                    if (written > 0 && d.done.size() == patch.pieces().size()) IndComplex.LOG.info("combbuild: every piece is done");
                }
                if ((res == Result.KEPT || res == Result.CHANGED) && told.add(p.id())) IndComplex.LOG.info("combbuild: {} left as it is ({}): {}", p.id(), res, why);
                if (res == Result.DONE) break;   // one written piece a tick
            }
            if (cursor >= patch.pieces().size()) { cursor = 0; pause = 200; }
        } catch (Exception ex) { IndComplex.LOG.error("combbuild: the repair failed", ex); pause = 1200; }
    }

    private static Block plain(BlockState s) {
        if (s.isAir() || s.is(Blocks.LIGHT)) return Blocks.AIR;
        return net.indcomplex.routines.Switcher.plain(s.getBlock());
    }

    static Result apply(ServerLevel lv, Piece p, BlockState[] st) {
        BoundingBox b = p.box();
        for (int cx = b.minX() >> 4; cx <= b.maxX() >> 4; cx++)
            for (int cz = b.minZ() >> 4; cz <= b.maxZ() >> 4; cz++)
                if (lv.getChunkSource().getChunkNow(cx, cz) == null || !lv.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(cx, cz))) return Result.UNLOADED;
        List<Cell> todo = new ArrayList<>();
        for (Cell c : p.cells()) {
            BlockState was = st[c.old()], now = st[c.now()];
            if (was == null || now == null) { why = "unknown block"; return Result.CHANGED; }
            Block cur = plain(lv.getBlockState(c.pos()));
            if (cur == plain(now)) continue;
            // a tuft or flower that grew (or CombRoad planted) where the list expects air does not block the piece
            if (cur != plain(was) && !(plain(was) == Blocks.AIR && (cur == Blocks.SHORT_GRASS || cur == Blocks.DANDELION || cur == Blocks.OXEYE_DAISY))) { why = cur + " at " + c.pos().toShortString(); return Result.CHANGED; }
            // the upper half of a plant only goes when nothing holds it
            if (was.getBlock() instanceof DoublePlantBlock && was.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER && lv.getBlockState(c.pos().below()).is(was.getBlock()) && p.cells().stream().noneMatch(o -> o.pos().equals(c.pos().below()))) { why = "the plant still stands at " + c.pos().toShortString(); return Result.CHANGED; }   // both halves in the piece: they go together
            todo.add(c);
        }
        if (todo.isEmpty()) return Result.ALREADY;
        PlayerThings things = PlayerThings.find(lv, b);
        boolean claimed = Hooks.claimed.test(b);
        List<AABB> standing = new ArrayList<>(), living = new ArrayList<>();
        for (Entity e : lv.getEntities((Entity) null, AABB.of(b).inflate(2), e -> !(e instanceof ItemEntity || e instanceof ExperienceOrb)))
            (e instanceof Mob || e instanceof Player || e instanceof LivingEntity && e.isAlive() ? living : standing).add(e.getBoundingBox());
        for (Cell c : todo) {
            BlockPos q = c.pos();
            why = "claim, player thing, container or something standing at " + q.toShortString();
            if (things.keeps(q) || claimed && Hooks.claimed.test(new BoundingBox(q))) return Result.KEPT;
            for (int[] n : NEVER) if (q.getX() >= n[0] && q.getX() <= n[2] && q.getZ() >= n[1] && q.getZ() <= n[3]) return Result.KEPT;
            if (lv.getBlockEntity(q) instanceof Container box && !box.isEmpty()) return Result.KEPT;
            AABB cell = new AABB(q);
            for (AABB a : standing) if (a.inflate(1).intersects(cell)) return Result.KEPT;
            if (!st[c.now()].getCollisionShape(lv, q).isEmpty()) for (AABB a : living) if (a.intersects(cell)) return Result.KEPT;
        }
        for (Cell c : todo) lv.setBlock(c.pos(), st[c.now()], Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        return Result.DONE;
    }

    // ---------------------------------------------------------------- /indc check combbuild

    private static void check(Checks.Report r) {
        ServerLevel ow = r.server.overworld();
        Patch p = read();
        r.check("the repair list is read (" + p.pieces().size() + " pieces)", !p.pieces().isEmpty());
        long bad = p.states().stream().filter(s -> parse(ow, s) == null).count();
        r.check("every block in it exists (" + bad + " unknown)", bad == 0);
        r.check("lane combbuild is on", Lanes.on("combbuild"));
        for (String n : new String[]{"tarnfell", "valemont", "ostrand", "sunreach", "kaldera", "verdant", "ironhaven", "brinehold", "saltmarsh", "red_mesa", "dust_reckoning", "spawn"}) {
            int open = net.indcomplex.world.arch.House.openRoofCells(n);
            r.check("flat roofed houses of " + n + " close over (" + open + " cells open)", open == 0);
        }
        // a scratch piece high in the air at spawn
        BlockPos o = new BlockPos(8, 250, 8);
        ow.getChunk(o);
        BlockState[] st = {Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.GLASS.defaultBlockState()};
        ow.setBlock(o, st[1], 18);
        Piece good = piece("check", List.of(new Cell(o, 1, 2), new Cell(o.above(), 0, 1)));
        Piece off = piece("check2", List.of(new Cell(o.east(), 0, 1), new Cell(o.east(2), 1, 2)));
        r.after(100, () -> {
            Result first = apply(ow, good, st), again = apply(ow, good, st), half = apply(ow, off, st);
            r.check("a whole piece is written (" + first + ")", first == Result.DONE && ow.getBlockState(o).is(Blocks.GLASS) && ow.getBlockState(o.above()).is(Blocks.STONE));
            r.check("a second run changes nothing (" + again + ")", again == Result.ALREADY);
            r.check("a piece with a changed block is left whole (" + half + ")", half == Result.CHANGED && ow.getBlockState(o.east()).isAir());
            ow.setBlock(o, st[0], 18); ow.setBlock(o.above(), st[0], 18);
            r.done();
        });
    }
}
