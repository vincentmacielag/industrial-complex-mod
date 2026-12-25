/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.npclaunch;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Swaps the dummy blocks of a company site for the mod's real equipment. A block is only removed when it is the one the
 * site builder itself puts at that very spot, and equipment only goes where nothing but such blocks stood: whatever a
 * player put there stays, and nothing inside any claim is touched.
 */
final class Equip {
    private Equip() {}

    /** A sign the builder writes, used to find how an existing site lies. */
    record Mark(int x, int y, int z, String text) {}
    /** Local box to empty. */
    record Clear(int x1, int y1, int z1, int x2, int y2, int z2) {}
    /** One company piece (one block) with a model of radius r and height h around it. */
    record Piece(String id, int x, int y, int z, Direction face, int r, int h) {}
    /** One company machine; x, z = lowest local corner of its footprint. */
    record Machine(String id, int x, int y, int z, Direction face) {}
    record Plan(String company, List<Mark> marks, List<Clear> clears, List<Piece> pieces, List<Machine> machines) {}
    /** How a site lies: the same numbers its Canvas was built with. */
    record Lie(int x0, int baseY, int z0, Rotation rot) {}

    private static final int[] POTS = {12, 28, 44, 60, 76};
    static final Map<String, Plan> PLANS = Map.of(
        "launch_facility", new Plan("Orbital Launch Services",
            List.of(new Mark(31, 28, 17, "ORBITAL"), new Mark(54, 5, 93, "ORBITAL LAUNCH")),
            List.of(new Clear(9, 1, 56, 23, 30, 70),        // the block rocket, its plinth and sign
                    new Clear(64, 1, 65, 78, 6, 80),        // the three painted fuel "tanks"
                    new Clear(88, 8, 32, 101, 18, 49),      // the radome and mast on the bunker roof
                    new Clear(86, 1, 34, 87, 2, 46)),       // the desks in the control room
            List.of(new Piece("launch_mount", 54, 1, 40, Direction.SOUTH, 4, 6),
                    new Piece("landing_pad", 16, 1, 63, Direction.SOUTH, 4, 2),
                    new Piece("propellant_tank", 67, 1, 68, Direction.WEST, 1, 5),
                    new Piece("propellant_tank", 73, 1, 68, Direction.WEST, 1, 5),
                    new Piece("propellant_tank", 67, 1, 75, Direction.WEST, 1, 5),
                    new Piece("propellant_tank", 73, 1, 75, Direction.WEST, 1, 5),
                    new Piece("tracking_dish", 94, 8, 40, Direction.WEST, 2, 6),
                    new Piece("flight_console", 86, 1, 34, Direction.EAST, 0, 1),
                    new Piece("flight_console", 86, 1, 42, Direction.EAST, 0, 1)),
            List.of()),
        "steel_mill", new Plan("Keystone Steel Works",
            List.of(new Mark(52, 5, 81, "KEYSTONE")),
            List.of(new Clear(20, 1, 42, 74, 6, 53)),       // the dummy roll stands and slab line
            List.of(),
            List.of(new Machine("electric_arc_furnace", 71, 1, 44, Direction.SOUTH),
                    new Machine("electric_arc_furnace", 24, 1, 44, Direction.SOUTH),
                    new Machine("forging_press", 32, 1, 44, Direction.SOUTH),
                    new Machine("heat_treat_oven", 40, 1, 45, Direction.SOUTH),
                    new Machine("band_saw", 46, 1, 46, Direction.SOUTH),
                    new Machine("forging_press", 56, 1, 44, Direction.SOUTH),
                    new Machine("electric_arc_furnace", 65, 1, 44, Direction.SOUTH))),
        "aluminum_smelter", new Plan("Bauxite Bay Aluminum",
            List.of(new Mark(48, 5, 73, "BAUXITE BAY")),
            potClears(), List.of(), pots()));

    private static List<Clear> potClears() {
        List<Clear> out = new ArrayList<>();
        for (int zr : new int[] {30, 41}) for (int x : POTS) out.add(new Clear(x - 1, 1, zr - 1, x + 3, 5, zr + 4));
        return out;
    }
    private static List<Machine> pots() {
        List<Machine> out = new ArrayList<>();
        for (int zr : new int[] {30, 41}) for (int x : POTS) out.add(new Machine("electric_arc_furnace", x, 1, zr, zr == 30 ? Direction.SOUTH : Direction.NORTH));
        return out;
    }

    static Canvas canvas(ServerLevel lv, Sites.Site s, Lie l) {
        int ww = sideways(l.rot) ? s.sz() : s.sx(), wd = sideways(l.rot) ? s.sx() : s.sz();
        BoundingBox clip = new BoundingBox(l.x0 - 1, lv.getMinBuildHeight(), l.z0 - 1, l.x0 + ww, lv.getMaxBuildHeight() - 1, l.z0 + wd);
        return new Canvas(lv, clip, l.x0, l.baseY, l.z0, s.sx(), s.sz(), l.rot, 0L);
    }
    private static boolean sideways(Rotation r) { return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90; }

    static boolean loaded(ServerLevel lv, int x1, int z1, int x2, int z2) {
        for (int cx = x1 >> 4; cx <= x2 >> 4; cx++) for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) if (!ChunkGate.hasChunk(lv, cx, cz)) return false;
        return true;
    }
    static boolean loaded(ServerLevel lv, Sites.Site s, Lie l) {
        int ww = sideways(l.rot) ? s.sz() : s.sx(), wd = sideways(l.rot) ? s.sx() : s.sz();
        return loaded(lv, l.x0 - 17, l.z0 - 17, l.x0 + ww + 16, l.z0 + wd + 16);
    }

    /** How the site recorded at (x, z) lies, found by its sign; null when not loaded or the sign is gone. */
    static Lie find(ServerLevel lv, Sites.Site s, Plan plan, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (Mark m : plan.marks) for (Rotation rot : Rotation.values()) {
            int ww = sideways(rot) ? s.sz() : s.sx(), wd = sideways(rot) ? s.sx() : s.sz();
            for (int x0 : new int[] {x - (ww - 1) / 2, x - ww / 2}) for (int z0 : new int[] {z - (wd - 1) / 2, z - wd / 2}) {
                Canvas c = canvas(lv, s, new Lie(x0, 0, z0, rot));
                int sx = c.wX(m.x, m.z), sz = c.wZ(m.x, m.z);
                if (!ChunkGate.hasChunk(lv, sx >> 4, sz >> 4)) continue;
                for (int y = lv.getMinBuildHeight(); y < lv.getMaxBuildHeight(); y++) {
                    if (!(lv.getBlockEntity(p.set(sx, y, sz)) instanceof SignBlockEntity sign)) continue;
                    if (sign.getFrontText().getMessage(0, false).getString().equals(m.text)) return new Lie(x0, y - m.y, z0, rot);
                }
            }
        }
        return null;
    }

    /** Runs the site builder into memory: what the generator puts where. Call on the server thread or a BuildSlices worker. */
    static Canvas draw(ServerLevel lv, Sites.Site s, Lie l) {
        Canvas c = canvas(lv, s, l).defer();
        c.skin = s.id().equals("launch_facility") ? null : "industry";   // as Sites.build
        return c;
    }

    private static boolean claimed(ServerLevel lv, BlockPos p) { return PropertyData.get(lv).claimAt(p.getX(), p.getZ()) != null; }

    private static boolean generated(Canvas c, BlockPos p, BlockState now) {
        BlockState e = c.recordedState(p);
        return e != null && !e.isAir() && e.getBlock() == now.getBlock();
    }

    private static void air(ServerLevel lv, BlockPos p) { lv.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); }

    /** What was placed: the pieces (for the far view) and where the mount and the pad are. */
    static final class Done {
        final List<BlockPos> at = new ArrayList<>();
        final List<String> ids = new ArrayList<>();
        final List<Direction> faces = new ArrayList<>();
        BlockPos mount, pad;
        int machines, skipped, cleared;
    }

    /**
     * Clears the dummies, then places the equipment, a little at a time. The site's chunks must be loaded at every step.
     * The equipment goes in all at once in the last step, so a swap that is cut off can simply be run again.
     */
    static final class Swap {
        private final ServerLevel lv; private final Plan plan; private final Canvas c;
        private int box, n;
        final Done out = new Done();
        Swap(ServerLevel lv, Plan plan, Canvas c) { this.lv = lv; this.plan = plan; this.c = c; }

        boolean step(long nanos) {
            long t0 = System.nanoTime();
            for (; box < plan.clears.size(); box++, n = 0) {
                Clear b = plan.clears.get(box);
                int w = b.x2 - b.x1 + 1, h = b.y2 - b.y1 + 1, all = w * h * (b.z2 - b.z1 + 1);
                while (n < all) {
                    clear(lv, c, out, c.pos(b.x1 + n % w, b.y1 + n / w % h, b.z1 + n / (w * h)));
                    if ((++n & 15) == 0 && System.nanoTime() - t0 > nanos) return false;
                }
            }
            place(lv, plan, c, out);
            return true;
        }
    }

    private static void clear(ServerLevel lv, Canvas c, Done out, BlockPos p) {
        BlockState now = lv.getBlockState(p);
        if (now.isAir() || Company.owned(now) || !generated(c, p, now) || claimed(lv, p) || !ChunkGate.around(lv, p)) return;
        if (lv.getBlockEntity(p) instanceof Container held && !held.isEmpty()) return;   // somebody keeps things in it
        air(lv, p);
        out.cleared++;
    }

    private static void place(ServerLevel lv, Plan plan, Canvas c, Done out) {
        for (Piece q : plan.pieces) {
            BlockPos p = c.pos(q.x, q.y, q.z);
            Direction face = c.dir(q.face);
            boolean free = lv.getBlockState(p).isAir() && !claimed(lv, p) && ChunkGate.around(lv, p);
            for (int dx = -q.r; free && dx <= q.r; dx++) for (int dz = -q.r; free && dz <= q.r; dz++) for (int dy = 0; free && dy <= q.h; dy++) {
                BlockPos n = p.offset(dx, dy, dz);
                BlockState now = lv.getBlockState(n);
                free = now.isAir() || Company.owned(now) || generated(c, n, now) || plant(now);
            }
            Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, q.id));
            if (!free) { out.skipped++; continue; }
            BlockState s = block.defaultBlockState().setValue(Company.OWNED, true)
                    .setValue(net.indcomplex.space.site.PieceBlock.FACING, face);
            lv.setBlock(p, s, 3);
            out.at.add(p); out.ids.add(q.id); out.faces.add(face);
            if (q.id.equals("launch_mount")) out.mount = p;
            if (q.id.equals("landing_pad")) out.pad = p;
        }
        for (Machine m : plan.machines) {
            Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, m.id));
            if (!(block instanceof MultiblockControllerBlock mb)) { out.skipped++; continue; }
            Direction face = c.dir(m.face);
            BlockPos a = c.pos(m.x, m.y, m.z), b = c.pos(m.x + mb.type.w - 1, m.y, m.z + mb.type.d - 1);
            List<BlockPos> rel = Multiblock.cells(BlockPos.ZERO, face, mb.type);
            BlockPos origin = new BlockPos(Math.min(a.getX(), b.getX()) - rel.stream().mapToInt(BlockPos::getX).min().orElse(0), a.getY(),
                    Math.min(a.getZ(), b.getZ()) - rel.stream().mapToInt(BlockPos::getZ).min().orElse(0));
            BlockPos in = null;
            for (BlockPos p : Multiblock.cells(origin, face, mb.type))
                if (!lv.getBlockState(p).isAir() || claimed(lv, p) || !ChunkGate.around(lv, p)) { in = p; break; }
            if (in != null) {
                IndComplex.LOG.info("company {} not placed: {} stands at {}", m.id, lv.getBlockState(in), in.toShortString());
                out.skipped++;
                continue;
            }
            BlockState s = block.defaultBlockState().setValue(Company.OWNED, true).setValue(MultiblockControllerBlock.FACING, face);
            lv.setBlock(origin, s, 3);
            block.setPlacedBy(lv, origin, s, null, net.minecraft.world.item.ItemStack.EMPTY);
            out.machines++;
        }
    }

    private static final Set<Block> PLANTS = Set.of(Blocks.VINE, Blocks.COCOA, Blocks.MOSS_CARPET, Blocks.GLOW_LICHEN, Blocks.BAMBOO, Blocks.BAMBOO_SAPLING,
            Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.LARGE_FERN, Blocks.HANGING_ROOTS, Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT,
            Blocks.SWEET_BERRY_BUSH);
    private static boolean plant(BlockState s) {
        return PLANTS.contains(s.getBlock()) || s.is(BlockTags.LEAVES) && s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT);
    }

    /** The wild growth over a site, a few milliseconds at a time: call until it returns true. */
    static final class Weeds {
        private final ServerLevel lv; private final Canvas c;
        private final int x1, z1, w, total, y1, y2; private int col;
        int removed;
        Weeds(ServerLevel lv, Sites.Site s, Canvas c, Lie l) {
            this.lv = lv; this.c = c;
            x1 = l.x0; z1 = l.z0; w = c.ww(); total = w * c.wd(); y1 = l.baseY + 1; y2 = l.baseY + s.height();
        }
        boolean step(long nanos) {
            long end = System.nanoTime() + nanos;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            while (col < total) {
                p.set(x1 + col % w, y1, z1 + col / w);
                col++;
                if (!ChunkGate.around(lv, p) || claimed(lv, p)) continue;
                for (int y = y2; y >= y1; y--) {
                    BlockState now = lv.getBlockState(p.setY(y));
                    if (plant(now) && !generated(c, p, now)) { air(lv, p); removed++; }
                }
                if (System.nanoTime() > end) return false;
            }
            return true;
        }
    }
}
