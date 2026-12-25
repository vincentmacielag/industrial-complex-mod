/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class Tubes {
    private Tubes() {}

    /** west module type and number, east module type and number */
    private static final Object[][] PAIRS = {{"hab", 0, "hab", 1}, {"greenhouse", 0, "hab", 0}, {"quarters", 0, "lab", 0}};

    private static boolean finished(CompoundTag b, String type, int n) {
        for (Tag x : Base.list(b, "modules")) {
            CompoundTag m = (CompoundTag) x;
            if (m.getString("type").equals(type) && m.getInt("n") == n && Base.done(m)) return true;
        }
        return false;
    }

    /** the walls of the two doorways, west then east, at floor height; null when a module is not finished */
    private static BlockPos[] ends(CompoundTag b, Object[] pair) {
        if (!b.contains("y") || !finished(b, (String) pair[0], (int) pair[1]) || !finished(b, (String) pair[2], (int) pair[3])) return null;
        ModulePlans.Type w = ModulePlans.type((String) pair[0]), e = ModulePlans.type((String) pair[2]);
        return new BlockPos[] {Base.origin(b, w, (int) pair[1]).offset(w.half(), 0, 0), Base.origin(b, e, (int) pair[3]).offset(-e.half(), 0, 0)};
    }

    private static boolean ours(BlockState s) {
        return ModulePlans.ours(s) || s.is(Moonbase.AIRLOCK.get());
    }

    private static BlockState DOOR() { return Moonbase.AIRLOCK.get().defaultBlockState().setValue(PartBlock.Airlock.AXIS, net.minecraft.core.Direction.Axis.X); }
    /** 040 moonsci: the part at one place of the cross-section */
    private static BlockState part(int dz, int y, boolean lamp) {
        var out = dz < 0 ? net.minecraft.core.Direction.NORTH : net.minecraft.core.Direction.SOUTH;
        BlockState shell = Moonbase.SHELL.get().defaultBlockState().setValue(PartBlock.FACING, out), frame = Moonbase.FRAME.get().defaultBlockState().setValue(PartBlock.FACING, out);
        if (dz == 0) return shell.setValue(PartBlock.Shell.PART, y == 0 ? PartBlock.Shell.Part.FLOOR : lamp ? PartBlock.Shell.Part.CEILING_LAMP : PartBlock.Shell.Part.CEILING);
        return switch (y) {
            case 0 -> shell;
            case 1 -> shell.setValue(PartBlock.Shell.PART, PartBlock.Shell.Part.WALL_LOW);
            case 2 -> frame.setValue(PartBlock.Frame.PART, PartBlock.Frame.Part.PORT);
            default -> frame.setValue(PartBlock.Frame.PART, PartBlock.Frame.Part.EDGE);
        };
    }

    /** Puts up any tube that is due. Only air and moon ground are replaced; in the two walls only our own shell. */
    public static void ensure(ServerLevel lv, CompoundTag b) {
        for (Object[] pair : PAIRS) {
            BlockPos[] at = ends(b, pair);
            if (at == null || !lv.hasChunkAt(at[0]) || !lv.hasChunkAt(at[1])) continue;
            if (lv.getBlockState(at[0].above()) == DOOR() && lv.getBlockState(at[1].above()) == DOOR()) continue;   // a tube of an older version has its doors the other way round: it is done over
            boolean clear = true;   // something of a player's in the way: no doors yet, tried again later
            for (int x = at[0].getX() + 1; x < at[1].getX(); x++) for (int y = 1; y <= 2; y++) {
                BlockState s = lv.getBlockState(new BlockPos(x, at[0].getY() + y, at[0].getZ()));
                if (!(ours(s) || Base.free(lv, new BlockPos(x, at[0].getY() + y, at[0].getZ())))) clear = false;
            }
            if (!clear) continue;
            for (int x = at[0].getX() + 1; x < at[1].getX(); x++) for (int dz = -1; dz <= 1; dz++) for (int y = 0; y <= 3; y++) {
                BlockPos p = new BlockPos(x, at[0].getY() + y, at[0].getZ() + dz);
                boolean inside = dz == 0 && (y == 1 || y == 2);
                if (inside) { if (!lv.getBlockState(p).isAir() && Base.free(lv, p)) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2); continue; }
                BlockState s = part(dz, y, x == at[0].getX() + 2);
                if (Base.free(lv, p) || Base.swap(lv.getBlockState(p), s)) lv.setBlock(p, s, 2);
            }
            for (BlockPos end : at) for (int y = 1; y <= 2; y++)
                if (ours(lv.getBlockState(end.above(y)))) lv.setBlock(end.above(y), DOOR(), 2);
        }
    }

    /** 041 moon2: a whole tube between two doorways, for the outposts out on the Moon (their builder has looked at the ground) */
    public static void join(ServerLevel lv, BlockPos west, BlockPos east) {
        for (int x = west.getX() + 1; x < east.getX(); x++) for (int dz = -1; dz <= 1; dz++) for (int y = 0; y <= 3; y++)
            lv.setBlock(new BlockPos(x, west.getY() + y, west.getZ() + dz), dz == 0 && (y == 1 || y == 2) ? Blocks.AIR.defaultBlockState() : part(dz, y, x == west.getX() + 2), 2);
        for (BlockPos end : new BlockPos[] {west, east}) for (int y = 1; y <= 2; y++) lv.setBlock(end.above(y), DOOR(), 2);
    }

    /** inside a tube of a base */
    static boolean inside(CompoundTag b, BlockPos pos) {
        for (Object[] pair : PAIRS) {
            BlockPos[] at = ends(b, pair);
            if (at != null && new BoundingBox(at[0].getX(), at[0].getY() + 1, at[0].getZ(), at[1].getX(), at[0].getY() + 2, at[0].getZ()).isInside(pos)) return true;
        }
        return false;
    }

    /** part of /indc check moon2: two finished habitats high in the sky */
    public static void check(Checks.Report r, ServerLevel moon) {
        CompoundTag b = new CompoundTag();
        b.putInt("slot", 0);
        b.putInt("y", 220);
        for (int n = 0; n < 2; n++) {
            CompoundTag m = new CompoundTag();
            m.putString("type", "hab");
            m.putInt("n", n);
            m.putInt("ticks", Base.MODULE_TICKS);
            Base.list(b, "modules").add(m);
        }
        ModulePlans.Type hab = ModulePlans.type("hab");
        BlockPos a = Base.origin(b, hab, 0), c = Base.origin(b, hab, 1);
        moon.getChunk(a);
        moon.getChunk(c);
        for (int n = 0; n < 2; n++) for (ModulePlans.Piece pc : ModulePlans.pieces(hab, Base.origin(b, hab, n))) moon.setBlock(pc.at(), pc.state(), 2);
        ensure(moon, b);
        r.check("tube joins the two habitats", moon.getBlockState(a.offset(4, 1, 0)).is(Moonbase.AIRLOCK.get())
                && moon.getBlockState(a.offset(6, 0, 0)).is(Moonbase.SHELL.get()) && moon.getBlockState(a.offset(6, 1, 0)).isAir()
                && moon.getBlockState(a.offset(6, 2, 1)).is(Moonbase.FRAME.get()));
        r.check("tube counts as inside", inside(b, a.offset(6, 1, 0)) && !inside(b, a.offset(6, 1, 3)));
        for (BlockPos q : BlockPos.betweenClosed(a.offset(-4, 0, -4), c.offset(4, 8, 4))) moon.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
    }
}
