/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.naval;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The port of Puerto Esmeral (capital of Verdant): one {@link PortBuilder} port plus a truck gate and a container yard behind it.
 * Built once, a chunk at a time, when a player is near and the chunk is loaded; nothing is force loaded. Only on a map whose data has
 * land there. A chunk with anything of a player's (or any block world generation does not make) is left and tried again later.
 */
public final class CapitalPort {
    private CapitalPort() {}

    public static final String NAME = "Puerto Esmeral Harbor";
    public static final int X = -5448, Z = -1580;
    public static final Direction DIR = Direction.EAST;
    /** whole footprint (port, gate and yard) */
    static final int X0 = -5496, X1 = -5414, Z0 = -1650, Z1 = -1510;
    /** the yard behind the port */
    private static final int YX0 = -5496, YX1 = -5452, YZ0 = -1620, YZ1 = -1540;
    private static final int NEAR = 224, RETRY = 600;

    private static final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap LATER = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();

    public static void init() {
        NeoForge.EVENT_BUS.addListener(CapitalPort::tick);
        net.indcomplex.core.Checks.add("capport", CapitalPort::check);
    }

    /** Which chunks are built. */
    public static final class Done extends SavedData {
        final LongOpenHashSet chunks = new LongOpenHashSet();
        static Done get(ServerLevel lv) {
            return lv.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Done::new, Done::load), "indcomplex_capital_port");
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) { t.putLongArray("chunks", chunks.toLongArray()); return t; }
        static Done load(CompoundTag t, HolderLookup.Provider reg) {
            Done d = new Done();
            for (long k : t.getLongArray("chunks")) d.chunks.add(k);
            return d;
        }
    }

    private static int total() { return ((X1 >> 4) - (X0 >> 4) + 1) * ((Z1 >> 4) - (Z0 >> 4) + 1); }

    private static void tick(ServerTickEvent.Post e) {
        var server = e.getServer();
        if (server.getTickCount() % 4 != 1) return;
        ServerLevel lv = server.overworld();
        if (lv.players().isEmpty() || !Lanes.on("capport") || !mapHasLand(lv)) return;
        Done done = Done.get(lv);
        if (done.chunks.size() >= total()) return;
        long now = lv.getGameTime();
        for (ServerPlayer p : lv.players()) {
            if (p.getX() < X0 - NEAR || p.getX() > X1 + NEAR || p.getZ() < Z0 - NEAR || p.getZ() > Z1 + NEAR) continue;
            ChunkPos best = null; double bd = Double.MAX_VALUE;
            for (int cx = X0 >> 4; cx <= X1 >> 4; cx++)
                for (int cz = Z0 >> 4; cz <= Z1 >> 4; cz++) {
                    long k = ChunkPos.asLong(cx, cz);
                    if (done.chunks.contains(k) || LATER.getOrDefault(k, 0L) > now) continue;
                    double dx = cx * 16 + 8 - p.getX(), dz = cz * 16 + 8 - p.getZ(), d = dx * dx + dz * dz;
                    if (d >= bd || !lv.isPositionEntityTicking(new BlockPos(cx * 16 + 8, lv.getSeaLevel(), cz * 16 + 8))
                            || !ChunkGate.around(lv, new BlockPos(cx * 16 + 8, lv.getSeaLevel(), cz * 16 + 8))) continue;
                    best = new ChunkPos(cx, cz); bd = d;
                }
            if (best == null) continue;
            String why = build(lv, best.x, best.z);
            if (why != null) {
                if (!LATER.containsKey(best.toLong())) net.indcomplex.IndComplex.LOG.info("capital port: chunk {} left for later: {}", best, why);
                LATER.put(best.toLong(), now + RETRY);
            }
            return;   // one chunk per step
        }
    }

    /** An older map has open sea here: then there is no shore to build on. */
    static boolean mapHasLand(ServerLevel lv) {
        NationMap m = NationMap.of(lv);
        return m != null && m.heightAt(X - 22, Z) >= ChunkGate.sea(lv) - 0.5;
    }

    /** Draws one chunk of the port. Null when done; else why it was left alone. */
    static String build(ServerLevel lv, int cx, int cz) {
        int deck = ChunkGate.sea(lv);
        BoundingBox chunk = new BoundingBox(cx << 4, deck - 40, cz << 4, (cx << 4) + 15, deck + 42, (cz << 4) + 15);
        int x0 = Math.max(X0, chunk.minX()), x1 = Math.min(X1, chunk.maxX()), z0 = Math.max(Z0, chunk.minZ()), z1 = Math.min(Z1, chunk.maxZ());
        BoundingBox area = new BoundingBox(x0, deck - 8, z0, x1, deck + 42, z1);
        if (PlayerThings.find(lv, area).land()) return "a player owns land here";
        if (!lv.getEntitiesOfClass(Entity.class, AABB.of(area), en -> !(en instanceof LivingEntity || en instanceof ItemEntity
                || en instanceof NpcShip || en instanceof CraneRig || en instanceof net.minecraft.world.entity.projectile.Projectile
                || en instanceof net.minecraft.world.entity.ExperienceOrb)).isEmpty()) return "a vehicle or other thing stands there";
        if (!lv.getEntitiesOfClass(ServerPlayer.class, AABB.of(area)).isEmpty()) return "a player stands there";
        // what is there already: only world generation's blocks may go. The road's mouth at the gate is built round, not waited for.
        LongOpenHashSet keep = new LongOpenHashSet();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = area.minY(); y <= area.maxY(); y++) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (PlayerThings.natural(s) || net.indcomplex.world.Natural.natural(s) || wild(s)) continue;
            if (x <= X0 + 10 && Math.abs(z - Z) <= 8) keep.add(m.asLong());
            else return s.getBlock().getDescriptionId() + " at " + m.toShortString();
        }
        BlockPos origin = new BlockPos(X, deck, Z);
        PortBuilder.blendLand(lv, chunk, origin, DIR, deck);
        new PortBuilder(lv, chunk, origin, DIR, deck).build((kind, pos) -> PortBuilder.spawnNpc(lv, kind, pos));
        new Yard(lv, chunk, deck, keep).draw();
        join(lv, chunk, keep);
        Done done = Done.get(lv);
        done.chunks.add(ChunkPos.asLong(cx, cz));
        done.setDirty();
        if (cx == X >> 4 && cz == Z >> 4) register(lv, origin, deck);
        if (done.chunks.contains(ChunkPos.asLong(-343, -99)) && done.chunks.contains(ChunkPos.asLong(-343, -98)))
            net.indcomplex.ship.Travel.addStop(lv, new BlockPos(X - 28, deck + 1, Z + 15), NAME, "", "harbour");
        return null;
    }

    /** jungle growth that PlayerThings.natural does not list */
    private static boolean wild(BlockState s) {
        return s.is(Blocks.COCOA) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.BEE_NEST) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.SEAGRASS);
    }

    /** The naval port record: ferry stop, freight jobs and the export dock hang off it. */
    static void register(ServerLevel lv, BlockPos origin, int deck) {
        NavalData data = NavalData.get(lv);
        NavalData.Port have = data.nearest(origin, 40);
        if (have == null || !NAME.equals(have.name)) {
            if (have != null) data.ports.values().remove(have);   // a nameless record a harbor desk made before this one
            data.ports.put(origin.asLong(), new NavalData.Port(origin, NAME));
        }
        data.registerPort(origin, DIR, deck);
    }

    /** Panes, bars, fences and walls were set without neighbour updates: join them up, including across the chunk edge. */
    private static void join(ServerLevel lv, BoundingBox chunk, LongOpenHashSet keep) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int deck = ChunkGate.sea(lv);
        for (int x = Math.max(X0, chunk.minX() - 1); x <= Math.min(X1, chunk.maxX() + 1); x++)
            for (int z = Math.max(Z0, chunk.minZ() - 1); z <= Math.min(Z1, chunk.maxZ() + 1); z++) {
                if (!ChunkGate.hasBlock(lv, x, z)) continue;
                for (int y = deck + 1; y <= deck + 42; y++) {
                    BlockState s = lv.getBlockState(m.set(x, y, z));
                    Block b = s.getBlock();
                    if (!(b instanceof IronBarsBlock || b instanceof FenceBlock || b instanceof WallBlock) || keep.contains(m.asLong())) continue;
                    BlockState n = Block.updateFromNeighbourShapes(s, lv, m);
                    if (n != s && !n.isAir()) lv.setBlock(m, n, 2 | 16);
                }
            }
    }

    // ------------------------------------------------------------------ /indc check capport (test worlds only: it loads and builds the whole port)
    private static void check(net.indcomplex.core.Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        if (NationMap.of(lv) == null) { r.check("not a nations world: nothing is built here", !mapHasLand(lv)); r.done(); return; }
        if (!r.check("the map has land at the port", mapHasLand(lv))) { r.done(); return; }
        java.util.List<ChunkPos> forced = new java.util.ArrayList<>();
        for (int cx = (X0 >> 4) - 2; cx <= (X1 >> 4) + 7; cx++)
            for (int cz = (Z0 >> 4) - 2; cz <= (Z1 >> 4) + 2; cz++)
                if (lv.setChunkForced(cx, cz, true)) forced.add(new ChunkPos(cx, cz));
        r.after(400, () -> {
            inspect(r, lv);
            r.after(100, () -> { for (ChunkPos c : forced) lv.setChunkForced(c.x, c.z, false); r.done(); });
        });
    }

    private static void inspect(net.indcomplex.core.Checks.Report r, ServerLevel lv) {
        int deck = ChunkGate.sea(lv);
        BlockPos origin = new BlockPos(X, deck, Z);
        net.indcomplex.IndComplex.LOG.info("capport: deck {} level sea {} ground at yard {} at gate {}", deck, lv.getSeaLevel(),
                lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, X - 40, Z + 30) - 1,
                lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, X0 - 3, Z) - 1);
        // a loose block of somebody's: the chunk waits, and goes ahead once it is gone
        BlockPos loose = new BlockPos(X - 30, deck + 2, Z + 30);
        boolean fresh = Done.get(lv).chunks.size() == 0 && lv.getBlockState(loose).isAir();   // never on a port that already stands
        if (fresh) {
            lv.setBlock(loose, Blocks.OAK_PLANKS.defaultBlockState(), 3);
            r.check("a loose block leaves its chunk alone", build(lv, loose.getX() >> 4, loose.getZ() >> 4) != null && lv.getBlockState(loose).is(Blocks.OAK_PLANKS));
            lv.setBlock(loose, Blocks.AIR.defaultBlockState(), 3);
        }
        StringBuilder why = new StringBuilder();
        for (int cx = X0 >> 4; cx <= X1 >> 4; cx++)
            for (int cz = Z0 >> 4; cz <= Z1 >> 4; cz++) {
                String w = Done.get(lv).chunks.contains(ChunkPos.asLong(cx, cz)) ? null : build(lv, cx, cz);
                if (w != null) why.append(cx).append(',').append(cz).append(": ").append(w).append("; ");
            }
        r.check("every chunk builds", why.isEmpty(), why);
        NavalData data = NavalData.get(lv);
        NavalData.Port port = data.nearest(origin, 3);
        if (!r.check("the port is registered with its layout and name", port != null && port.hasLayout() && NAME.equals(port.name), port == null ? "none" : port.name)) return;
        NavalData.Port back = NavalData.load(data.save(new CompoundTag(), lv.registryAccess()), lv.registryAccess()).nearest(origin, 3);
        r.check("it is still there after a save and load", back != null && back.hasLayout() && NAME.equals(back.name));
        r.check("the yard crane's arm and the shed roof are still there", lv.getBlockState(PortBuilder.worldPos(origin, DIR, -8, PortBuilder.CRANE_A, PortBuilder.BOOM_H - 1, deck)).is(Blocks.RED_CONCRETE)
                && lv.getBlockState(PortBuilder.worldPos(origin, DIR, -8, -18, 6, deck)).is(Blocks.SPRUCE_SLAB));
        r.check("export dock stands at the dock spot", id(lv, port.dockBlock()).equals("indcomplex:export_dock"), id(lv, port.dockBlock()));
        r.check("harbor master desk in the office", lv.getBlockState(PortBuilder.worldPos(origin, DIR, -15, -10, 1, deck)).is(Naval.HARBOR_MASTER.get()));
        for (int cv : new int[]{PortBuilder.CRANE_A, PortBuilder.CRANE_B})
            r.check("crane at " + cv, lv.getBlockState(PortBuilder.worldPos(origin, DIR, 5, cv + 4, 12, deck)).is(Blocks.YELLOW_CONCRETE)
                    && lv.getBlockState(PortBuilder.worldPos(origin, DIR, 24, cv, PortBuilder.BOOM_H, deck)).is(Blocks.YELLOW_CONCRETE));
        String blocked = "";
        for (int x = X0; x <= X - 3 && blocked.isEmpty(); x++)
            for (int z = Z - 3; z <= Z + 2; z++) {
                BlockPos f = new BlockPos(x, deck, z);
                if (lv.getBlockState(f).getCollisionShape(lv, f).isEmpty()) blocked = "hole " + f.toShortString();
                for (int h = 1; h <= 4; h++) if (!lv.getBlockState(f.above(h)).getCollisionShape(lv, f.above(h)).isEmpty()) blocked = id(lv, f.above(h)) + " " + f.above(h).toShortString();
            }
        r.check("a truck lane runs from the road's end to the quay", blocked.isEmpty(), blocked);
        var ground = net.indcomplex.cargo.show.Spots.of(lv);
        net.indcomplex.cargo.show.Spots.Height height = (x, z) -> lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        for (int[] size : new int[][]{{28, 8}, {50, 13}, {102, 18}}) {
            var b = net.indcomplex.cargo.show.Spots.berth(ground, height, -5432, -1580, lv.getSeaLevel(), size[0], size[1]);
            r.check("berth with quay and shed for a ship " + size[0], b != null && b.quay() != null && b.shed() != null && Math.abs(b.x() + 5432) < 24, b);
        }
        String dry = "";
        for (int x = -5438; x <= -5300 && dry.isEmpty(); x++)
            for (int z = Z - 9; z <= Z + 9; z++) {
                BlockPos p = new BlockPos(x, deck - 1, z);
                if (lv.getFluidState(p).isEmpty() || lv.getFluidState(p.below(2)).isEmpty() || !lv.getBlockState(p.above()).isAir()) { dry = p.toShortString() + " " + id(lv, p); break; }
            }
        r.check("open water from the sea to the berth", dry.isEmpty(), dry);
        NpcShip ship = ShipSchedule.dispatch(lv, port, true);
        r.check("a ship lies at the berth", ship != null || !lv.getEntitiesOfClass(NpcShip.class, new AABB(origin).inflate(220)).isEmpty());   // one may lie there already
        if (ship != null) ship.discard();
        r.check("port staff are there", !lv.getEntitiesOfClass(LivingEntity.class, new AABB(origin).inflate(30, 10, 20)).isEmpty());
    }
    private static String id(ServerLevel lv, BlockPos p) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(lv.getBlockState(p).getBlock()).toString();
    }

    // ------------------------------------------------------------------ gate and yard (world coordinates; h above the deck)
    private static final class Yard {
        private final ServerLevel lv;
        private final BoundingBox clip;
        private final int deck;
        private final LongOpenHashSet keep;
        private final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        Yard(ServerLevel lv, BoundingBox clip, int deck, LongOpenHashSet keep) { this.lv = lv; this.clip = clip; this.deck = deck; this.keep = keep; }

        private void set(int x, int h, int z, BlockState s) {
            if (clip.isInside(m.set(x, deck + h, z)) && !keep.contains(m.asLong())) lv.setBlock(m, s, 2 | 16);
        }
        private void set(int x, int h, int z, Block b) { set(x, h, z, b.defaultBlockState()); }
        private void box(int x0, int x1, int h0, int h1, int z0, int z1, Block b) {
            for (int x = x0; x <= x1; x++) for (int h = h0; h <= h1; h++) for (int z = z0; z <= z1; z++) set(x, h, z, b);
        }
        /** PortBuilder's own apron: the yard only paints its road there */
        private static boolean apron(int x, int z) { return x >= X - 22 && z >= Z - 16 && z <= Z + 16; }

        void draw() {
            ground();
            road();
            fence();
            gate();
            gatehouse();
            // north block of boxes, south block under a yard crane
            int[][] north = {{3, 2, 1}, {2, 3, 2}, {1, 2, 3}};
            for (int row = 0; row < 3; row++) for (int k = 0; k < 3; k++) container(-5488 + k * 10, -1616 + row * 5, north[row][k], row * 2 + k);
            int[][] south = {{2, 1, 3}, {3, 2, 2}, {1, 3, 1}};
            for (int row = 0; row < 3; row++) for (int k = 0; k < 3; k++) container(-5488 + k * 10, -1559 + row * 5, south[row][k], row + k * 2 + 1);
            yardCrane(-5466);
            for (int x : new int[]{-5493, -5454}) for (int z : new int[]{-1618, -1542}) mast(x, z);
            // parking bays for waiting trucks
            for (int x = -5490; x <= -5474; x += 4) for (int z = -1597; z <= -1590; z++) set(x, 0, z, Blocks.WHITE_CONCRETE);
            // loose freight by the gatehouse
            for (int[] b : new int[][]{{-5484, -1593, 1}, {-5483, -1593, 1}, {-5484, -1592, 1}, {-5484, -1593, 2}}) set(b[0], b[2], b[1], Blocks.BARREL);
        }

        private void ground() {
            for (int x = YX0; x <= YX1; x++) for (int z = YZ0; z <= YZ1; z++) {
                if (!clip.isInside(m.set(x, deck, z))) continue;
                if (apron(x, z)) { canopy(x, z); continue; }
                growth(x, z);
                boolean rim = x == YX0 || z == YZ0 || z == YZ1;
                set(x, 0, z, rim ? Blocks.STONE_BRICKS : Blocks.GRAY_CONCRETE);
                for (int h = -1; h >= -28; h--) {
                    BlockState s = lv.getBlockState(m.set(x, deck + h, z));
                    if (!(s.isAir() || !s.getFluidState().isEmpty() || s.canBeReplaced())) break;
                    set(x, h, z, Blocks.STONE_BRICKS);
                }
            }
            // the strip between the yard and the quay: paved, but the cranes' rails and legs stand in it
            for (int z = YZ0; z <= YZ1; z++) {
                if (apron(X - 3, z) || !clip.isInside(m.set(X - 3, deck, z))) continue;
                growth(X - 3, z);
                if (PlayerThings.natural(lv.getBlockState(m.set(X - 3, deck, z)))) set(X - 3, 0, z, Blocks.GRAY_CONCRETE);
            }
        }

        /** over the apron only trees go: what else stands there is PortBuilder's */
        private void canopy(int x, int z) {
            for (int h = 1; h <= 40; h++) {
                BlockState s = lv.getBlockState(m.set(x, deck + h, z));
                if (s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.OVERWORLD_NATURAL_LOGS) || s.is(Blocks.VINE) || s.is(Blocks.COCOA)) set(x, h, z, Blocks.AIR);
            }
        }

        /** trees and plants over the yard go; the port's own roofs and crane arms reach over it and stay */
        private void growth(int x, int z) {
            for (int h = 1; h <= 40; h++) {
                BlockState s = lv.getBlockState(m.set(x, deck + h, z));
                if (!s.isAir() && (PlayerThings.natural(s) || wild(s))) set(x, h, z, Blocks.AIR);
            }
        }

        private void road() {
            box(X - 9, X - 3, 1, 6, Z - 5, Z + 4, Blocks.AIR);
            for (int x = YX0; x <= YX1; x++) {
                for (int z = Z - 4; z <= Z + 4; z++) set(x, 0, z, Blocks.GRAY_CONCRETE);
                set(x, 0, Z - 5, Blocks.YELLOW_CONCRETE); set(x, 0, Z + 4, Blocks.YELLOW_CONCRETE);
                if (Math.floorMod(x, 5) < 2) set(x, 0, Z, Blocks.WHITE_CONCRETE);
            }
        }

        private void post(int x, int z) {
            set(x, 1, z, Blocks.STONE_BRICK_WALL); set(x, 2, z, Blocks.STONE_BRICK_WALL); set(x, 3, z, Blocks.STONE_BRICK_SLAB);
        }
        private void fence() {
            for (int x = YX0; x <= YX1; x++) for (int z : new int[]{YZ0, YZ1}) {
                if (Math.floorMod(x - YX0, 6) == 0 || x == YX1) post(x, z);
                else { set(x, 1, z, Blocks.IRON_BARS); set(x, 2, z, Blocks.IRON_BARS); }
            }
            for (int z = YZ0; z <= YZ1; z++) {
                if (Math.abs(z - Z) <= 7) continue;
                if (Math.floorMod(z - YZ0, 6) == 0 || Math.abs(z - Z) == 8) post(YX0, z);
                else { set(YX0, 1, z, Blocks.IRON_BARS); set(YX0, 2, z, Blocks.IRON_BARS); }
            }
        }

        private void gate() {
            int x = YX0 + 2;
            for (int side : new int[]{-1, 1}) {
                int a = Z + side * 7, b = Z + side * 8;
                box(x, x + 1, 1, 6, Math.min(a, b), Math.max(a, b), Blocks.STONE_BRICKS);
                box(x, x + 1, 1, 1, Math.min(a, b), Math.max(a, b), Blocks.POLISHED_BLACKSTONE);
                box(x, x + 1, 8, 8, Math.min(a, b), Math.max(a, b), Blocks.SMOOTH_STONE_SLAB);
                set(x - 1, 4, a, Blocks.REDSTONE_LAMP);
            }
            box(x, x + 1, 6, 7, Z - 8, Z + 8, Blocks.BLUE_CONCRETE);
            box(x, x, 7, 7, Z - 6, Z + 6, Blocks.WHITE_CONCRETE);
            for (int z = Z - 4; z <= Z + 4; z += 4) set(x, 5, z, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
            sign(x - 1, 6, Z, Direction.WEST, "PUERTO ESMERAL", "HARBOR", "Cargo gate");
            sign(x + 2, 6, Z, Direction.EAST, "PUERTO ESMERAL", "Drive safely", "");
            set(x + 3, 1, Z - 6, Blocks.RED_CONCRETE);
            for (int h = 2; h <= 4; h++) set(x + 3, h, Z - 6, Blocks.END_ROD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        }

        private void sign(int x, int h, int z, Direction face, String a, String b, String c) {
            set(x, h, z, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, face));
            if (!clip.isInside(m.set(x, deck + h, z)) || !(lv.getBlockEntity(m) instanceof SignBlockEntity s)) return;
            s.updateText(t -> t.setMessage(0, Component.literal(a)).setMessage(1, Component.literal(b)).setMessage(2, Component.literal(c)), true);
        }

        private void gatehouse() {
            int x0 = -5491, x1 = -5486, z0 = Z - 13, z1 = Z - 8;
            box(x0, x1, 1, 3, z0, z1, Blocks.WHITE_CONCRETE);
            box(x0 + 1, x1 - 1, 1, 3, z0 + 1, z1 - 1, Blocks.AIR);
            box(x0 + 1, x1 - 1, 2, 2, z0, z0, Blocks.GLASS_PANE);
            box(x0 + 1, x0 + 2, 2, 2, z1, z1, Blocks.GLASS_PANE);
            box(x0, x0, 2, 2, z0 + 1, z1 - 1, Blocks.GLASS_PANE);
            box(x1, x1, 2, 2, z0 + 1, z1 - 1, Blocks.GLASS_PANE);
            box(x1 - 2, x1 - 1, 1, 2, z1, z1, Blocks.AIR);
            box(x0 - 1, x1 + 1, 4, 4, z0 - 1, z1 + 1, Blocks.BLUE_CONCRETE);
            box(x0, x1, 4, 4, z0, z1, Blocks.SMOOTH_STONE);
            set(x0 + 1, 1, z0 + 1, Blocks.BARREL); set(x0 + 2, 1, z0 + 1, Blocks.LECTERN);
            set(x0 + 2, 3, z0 + 2, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
        }

        private static final Block[][] PAINT = {
                {Blocks.RED_CONCRETE, Blocks.RED_TERRACOTTA}, {Blocks.BLUE_CONCRETE, Blocks.BLUE_WOOL}, {Blocks.ORANGE_CONCRETE, Blocks.TERRACOTTA},
                {Blocks.CYAN_CONCRETE, Blocks.CYAN_WOOL}, {Blocks.GREEN_CONCRETE, Blocks.GREEN_WOOL}, {Blocks.LIGHT_GRAY_CONCRETE, Blocks.STONE}};

        /** a stack of 9 x 3 x 3 freight boxes: ribbed sides, dark corner posts, door bars on the end */
        private void container(int x0, int z0, int levels, int colour) {
            for (int lv0 = 0; lv0 < levels; lv0++) {
                Block[] c = PAINT[Math.floorMod(colour + lv0 * 2, PAINT.length)];
                int h = 1 + lv0 * 3;
                for (int x = x0; x <= x0 + 8; x++) box(x, x, h, h + 2, z0, z0 + 2, (x - x0) % 2 == 0 && x != x0 && x != x0 + 8 ? c[1] : c[0]);
                for (int x : new int[]{x0, x0 + 8}) for (int z : new int[]{z0, z0 + 2}) box(x, x, h, h + 2, z, z, Blocks.POLISHED_BLACKSTONE);
                for (int k = 0; k < 3; k++) set(x0 - 1, h + k, z0 + 1, Blocks.IRON_BARS);
            }
        }

        /** a yellow travelling crane straddling the south block, one box on its hook */
        private void yardCrane(int x) {
            int za = -1563, zb = -1545, top = 13;
            for (int dx : new int[]{-3, 3}) for (int z : new int[]{za, zb}) {
                set(x + dx, 1, z, Blocks.POLISHED_BLACKSTONE);
                box(x + dx, x + dx, 2, top, z, z, Blocks.YELLOW_CONCRETE);
            }
            for (int z : new int[]{za, zb}) { box(x - 3, x + 3, top, top, z, z, Blocks.YELLOW_CONCRETE); box(x - 2, x + 2, 1, 1, z, z, Blocks.POLISHED_BLACKSTONE_SLAB); }
            for (int dx : new int[]{-1, 1}) box(x + dx, x + dx, top, top, za, zb, Blocks.YELLOW_CONCRETE);
            int z = -1553;
            box(x - 1, x + 1, top + 1, top + 1, z - 1, z + 1, Blocks.GRAY_CONCRETE);
            box(x, x, 12, top, z, z, Blocks.CHAIN);
            box(x - 1, x + 1, 11, 11, z, z, Blocks.POLISHED_BLACKSTONE);
            set(x + 3, top + 1, za, Blocks.REDSTONE_LAMP);
        }

        private void mast(int x, int z) {
            set(x, 1, z, Blocks.POLISHED_BLACKSTONE);
            box(x, x, 2, 10, z, z, Blocks.IRON_BARS);
            set(x, 11, z, Blocks.SEA_LANTERN);
            set(x, 12, z, Blocks.SMOOTH_STONE_SLAB);
        }
    }
}
