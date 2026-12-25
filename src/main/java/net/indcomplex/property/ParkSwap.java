/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.property;

import java.util.HashSet;
import net.minecraft.world.phys.AABB;
import net.indcomplex.doors.GarageDoors;
import net.indcomplex.doors.DoorPanelBlock;
import net.indcomplex.IndComplex;
import net.indcomplex.routines.Switcher;
import net.indcomplex.world.SafeSwap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

public final class ParkSwap {
    private ParkSwap() {}
    static final int VERSION = 1;

    static void arm(ServerLevel lv, PropertyData d) {
        BlockPos gate = new BlockPos(d.ox - 28, d.groundY, d.oz - 6);
        BlockPos off = new BlockPos(d.ox + ParkLayout.OFF_X0, d.groundY, d.oz + ParkLayout.OFF_Z0);
        swap(lv, "park_office", new BoundingBox(off.getX() - 1, off.getY(), off.getZ() - 1, off.getX() + ParkLayout.OFF_W, off.getY() + 9, off.getZ() + ParkLayout.OFF_D + 2),
                () -> Buildings.office(off, Property.REALTY_DESK.get()), () -> ParkOld.office(off, Property.REALTY_DESK.get()));
        swap(lv, "park_gate", new BoundingBox(gate.getX() - 1, gate.getY(), gate.getZ(), gate.getX() + 3, gate.getY() + 12, gate.getZ() + 12),
                () -> Buildings.gate(gate), () -> ParkOld.gate(gate));
    }

    /** A new park draws the current layout itself. */
    static void drawnNew(ServerLevel lv) { SafeSwap.done(lv, "park_office", VERSION); SafeSwap.done(lv, "park_gate", VERSION); }

    private interface Draw { Blueprint get(); }

    private static void swap(ServerLevel lv, String key, BoundingBox box, Draw now, Draw old) {
        if (SafeSwap.version(lv, key) >= VERSION) return;
        SafeSwap.add(lv, key, VERSION, box, SafeSwap.plan(null, c -> paint(c, box, now.get()), c -> paint(c, box, old.get())));
    }

    private static void paint(net.indcomplex.world.Canvas c, BoundingBox box, Blueprint bp) {
        Set<BlockPos> signs = new HashSet<>();   // the lettered signs stay as they stand
        for (long[] s : bp.signs) signs.add(new BlockPos((int) s[0], (int) s[1], (int) s[2]));
        for (int i = 0; i < bp.total(); i++) {
            BlockState s = bp.stateAt(i); BlockPos p = bp.posOfIndex(i);
            if (s != null && !signs.contains(p)) c.set(p.getX() - box.minX(), p.getY() - box.minY(), p.getZ() - box.minZ(), s);
        }
    }

    // ---------------------------------------------------------------- street lamps out of the garage doors
    /** Parks drawn before: a street lamp in front of a garage or dock door moves along the kerb. Once per lamp; only the lamp's own blocks, only into free cells. */
    static void moveLamps(ServerLevel lv, PropertyData d) {
        for (int rz : new int[]{-4, 4, 53}) for (int rx = -28; rx <= 285; rx++) {
            int dir = ParkLayout.nominalLamp(rx, rz), to = dir == 0 ? rx : ParkLayout.lampColumn(rx, rz);
            if (to == rx) continue;
            String key = "parklamp:" + rx + "," + rz;
            if (SafeSwap.version(lv, key) >= VERSION) continue;
            int x = d.ox + rx, nx = d.ox + to, z = d.oz + rz, gy = d.groundY;
            int owned = ownedInFront(d, rx, to, rz);
            if (owned != 0) {   // nothing changes in front of a lot somebody owns, now or later
                IndComplex.LOG.info("park lamp at {} {} {}: left, lot {} is owned", x, gy + 1, z, owned);
                SafeSwap.done(lv, key, VERSION);
                continue;
            }
            boolean ready = true;
            for (int cx : new int[]{x, nx}) for (int cz : new int[]{z, z + dir}) ready &= lv.getChunkSource().getChunkNow(cx >> 4, cz >> 4) != null;
            if (!ready) continue;
            BlockPos[] old = lampCells(x, gy, z, dir), now = lampCells(nx, gy, z, dir);
            boolean whole = true, free = true;
            for (int i = 0; i < old.length; i++) {
                BlockState s = lv.getBlockState(old[i]);
                whole &= i < 5 ? s.is(Blocks.POLISHED_BLACKSTONE_WALL) : i < 7 ? s.is(Blocks.POLISHED_BLACKSTONE_SLAB) : s.is(Blocks.LANTERN);
                BlockState t = lv.getBlockState(now[i]);
                free &= t.isAir() || t.canBeReplaced() && t.getFluidState().isEmpty();
            }
            if (whole && free) {
                int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
                BlockState[] copy = new BlockState[old.length];
                for (int i = 0; i < old.length; i++) copy[i] = lv.getBlockState(old[i]);
                for (int i = old.length - 1; i >= 0; i--) lv.setBlock(old[i], Blocks.AIR.defaultBlockState(), flags);
                for (int i = 0; i < old.length; i++) lv.setBlock(now[i], copy[i], flags);
            }
            IndComplex.LOG.info("park lamp at {} {} {}: {}", x, gy + 1, z, whole && free ? "moved to " + nx + " " + (gy + 1) + " " + z
                    : whole ? "left, something stands at " + nx + " " + (gy + 1) + " " + z : "left, not the lamp as built");
            SafeSwap.done(lv, key, VERSION);
        }
    }
    /** The owned lot on that street whose front the old or the new lamp column lies before; 0 = none. */
    private static int ownedInFront(PropertyData d, int from, int to, int rz) {
        for (Claim c : d.lots.values()) {
            ParkLayout.LotSpec l = c.owner == null ? null : ParkLayout.lot(c.id);
            if (l != null && ParkLayout.faces(l, rz) && (l.contains(from, l.pz0) || l.contains(to, l.pz0))) return c.id;
        }
        return 0;
    }
    /** Pole 1..5, its cap, the arm's cap, the hanging lantern. */
    private static BlockPos[] lampCells(int x, int gy, int z, int dir) {
        return new BlockPos[]{new BlockPos(x, gy + 1, z), new BlockPos(x, gy + 2, z), new BlockPos(x, gy + 3, z), new BlockPos(x, gy + 4, z), new BlockPos(x, gy + 5, z),
                new BlockPos(x, gy + 6, z), new BlockPos(x, gy + 6, z + dir), new BlockPos(x, gy + 5, z + dir)};
    }

    // ---------------------------------------------------------------- owned lots: the garage door only
    private static final Set<Integer> DOOR_LOTS = Set.of(1, 12);

    static void ownedDoors(ServerLevel lv, PropertyData d) {
        for (Claim c : d.lots.values()) {
            if (c.owner == null || !c.built || c.clearing || !DOOR_LOTS.contains(c.id)) continue;
            String key = "ownerdoor:lot" + c.id;
            if (SafeSwap.version(lv, key) >= VERSION || !loaded(lv, d, c)) continue;
            String why = door(lv, d, c);
            IndComplex.LOG.info("owned door: lot {}: {}", c.id, why == null ? "garage door put in the front wall" : "skipped, " + why);
            SafeSwap.done(lv, key, VERSION);
        }
    }

    private static boolean loaded(ServerLevel lv, PropertyData d, Claim c) {
        for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++)
            if (lv.getChunkSource().getChunkNow(cx, cz) == null || !lv.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(cx, cz))) return false;
        return true;
    }

    private static String door(ServerLevel lv, PropertyData d, Claim c) {
        ParkLayout.LotSpec spec = ParkLayout.lot(c.id);
        boolean garage = spec.tier == Tier.GARAGE;
        if (!garage && spec.tier != Tier.WORKSHOP) return "not a garage or workshop";
        int x0 = garage ? 3 : 10, wide = garage ? 6 : 8, high = garage ? 3 : 4;
        Blueprint frame = new Blueprint(spec.tier.w, spec.tier.d, spec.tier.wh + 13, Tier.MARGIN, new BlockPos(d.ox + spec.bx0, d.groundY, d.oz + spec.bz0), spec.front);
        Direction out = frame.dir(Direction.NORTH);   // local north = out of the front
        Set<BlockPos> wall = new HashSet<>(), oldShutter = new HashSet<>();
        for (int x = x0; x < x0 + wide; x++) {
            for (int y = 1; y <= high; y++) for (int z = -3; z <= 3; z++) {
                BlockPos p = frame.world(x, y, z);
                BlockState s = lv.getBlockState(p);
                // row 3 of the garage opening was the bottom of the old raised door (white / light gray concrete)
                boolean stripe = z == 0 && garage && y == 3 && (s.is(Blocks.WHITE_CONCRETE) || s.is(Blocks.LIGHT_GRAY_CONCRETE));
                // the old raised workshop door: iron bars inside and an iron trapdoor outside, top row; they stay
                boolean shutter = !garage && y == 4 && (z == 1 && s.is(Blocks.IRON_BARS) || z == -1 && s.is(Blocks.IRON_TRAPDOOR));
                if (stripe) wall.add(p);
                if (shutter) oldShutter.add(p);
                if (!s.isAir() && !s.is(Blocks.LIGHT) && !stripe && !shutter)
                    return "changed by the owner at " + p.toShortString() + " (" + s.getBlock().getDescriptionId() + ")";
            }
        }
        AABB around = AABB.encapsulatingFullBlocks(frame.world(x0, 1, -3), frame.world(x0 + wide - 1, high, 3));
        if (!lv.getEntitiesOfClass(net.minecraft.world.entity.decoration.HangingEntity.class, around.inflate(1)).isEmpty()) return "a frame or painting is by the door";
        BlockPos a = frame.world(x0, 1, 0), b = frame.world(x0 + wide - 1, 1, 0);
        BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), a.getY(), a.getZ());
        // with a player, worker or machine crew on the lot the door goes in rolled up, so nobody is shut in or out
        boolean open = !lv.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(c.x0, d.groundY, c.z0, c.x1 + 1, d.groundY + 12, c.z1 + 1)).isEmpty();
        GarageDoors.Cells cells = GarageDoors.cells((x, y, z, s) -> {
            BlockPos p = new BlockPos(x, y, z);
            if (open && s.hasProperty(DoorPanelBlock.LIFT)) s = s.setValue(DoorPanelBlock.LIFT, 4);
            lv.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }, (x, y, z) -> {
            BlockPos p = new BlockPos(x, y, z);
            return oldShutter.contains(p) || lv.getBlockState(p).is(Blocks.LIGHT) ? Blocks.AIR.defaultBlockState() : lv.getBlockState(p);
        });
        boolean put = GarageDoors.place(cells, min.getX(), min.getY(), min.getZ(), wide, high, out, garage ? "white" : "steel", true,
                s -> s.isAir() || s.is(Blocks.WHITE_CONCRETE) || s.is(Blocks.LIGHT_GRAY_CONCRETE));
        return put ? null : "the door module refused it";
    }

}
