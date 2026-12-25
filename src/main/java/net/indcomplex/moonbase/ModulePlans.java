/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moonbase;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/** The base modules as box lists. y = 0 is the floor, level with the top ground block. Lists are sorted bottom up. */
public final class ModulePlans {
    private ModulePlans() {}

    public record Piece(BlockPos at, BlockState state) {}
    /** offset from the site, half width (x and z), height above the floor, how many one base may have, pressurised */
    public record Type(String id, String name, int[][] spots, int half, int height, boolean air) {}

    public static final List<Type> TYPES = List.of(
            new Type("hab", "Habitat", new int[][]{{0, 0}, {12, 0}}, 4, 4, true),
            new Type("power", "Solar array", new int[][]{{0, -20}, {12, -20}}, 4, 2, false),
            new Type("pad", "Landing pad", new int[][]{{35, 0}}, 6, 1, false),
            new Type("greenhouse", "Greenhouse", new int[][]{{-12, 0}}, 4, 4, true),
            new Type("garage", "Rover garage", new int[][]{{24, 0}}, 4, 4, false));

    public static Type type(String id) {
        for (Type t : TYPES) if (t.id.equals(id)) return t;
        return null;
    }
    public static String kit(Type t) { return t.id + "_kit"; }

    /** the inside of a pressurised module at origin o (the floor centre) */
    public static BoundingBox air(Type t, BlockPos o) {
        return new BoundingBox(o.getX() - t.half + 1, o.getY() + 1, o.getZ() - t.half + 1, o.getX() + t.half - 1, o.getY() + t.height - 1, o.getZ() + t.half - 1);
    }
    public static BoundingBox outer(Type t, BlockPos o) {
        return new BoundingBox(o.getX() - t.half, o.getY(), o.getZ() - t.half, o.getX() + t.half, o.getY() + t.height, o.getZ() + t.half);
    }

    public static List<Piece> pieces(Type t, BlockPos o) {
        List<Piece> out = new ArrayList<>();
        int h = t.half, top = t.height;
        switch (t.id) {
            case "power" -> {
                for (int x = -h; x <= h; x++) for (int z = -h; z <= h; z++) out.add(at(o, x, 0, z, Moonbase.PAD.get().defaultBlockState()));
                for (int z = -3; z <= 3; z += 3) {
                    for (int x : new int[]{-3, 0, 3}) out.add(at(o, x, 1, z, Moonbase.HULL.get().defaultBlockState()));
                    for (int x = -h; x <= h; x++) for (int dz = -1; dz <= 0; dz++) out.add(at(o, x, 2, z + dz, Moonbase.SOLAR.get().defaultBlockState()));
                }
            }
            case "pad" -> {
                for (int x = -h; x <= h; x++) for (int z = -h; z <= h; z++) {
                    int r = x * x + z * z;
                    boolean mark = r >= 16 && r <= 24 || x == 0 && Math.abs(z) <= 2 || z == 0 && Math.abs(x) <= 2;
                    out.add(at(o, x, 0, z, (mark ? Moonbase.HULL : Moonbase.PAD).get().defaultBlockState()));
                }
                for (int x : new int[]{-h, h}) for (int z : new int[]{-h, h}) out.add(at(o, x, 1, z, Moonbase.LAMP.get().defaultBlockState()));
            }
            case "garage" -> {
                for (int x = -h; x <= h; x++) for (int z = -h; z <= h; z++) out.add(at(o, x, 0, z, Moonbase.PAD.get().defaultBlockState()));
                for (int y = 1; y < top; y++) for (int x : new int[]{-h, h}) for (int z : new int[]{-h, 0, h}) out.add(at(o, x, y, z, Moonbase.HULL.get().defaultBlockState()));
                for (int x = -h; x <= h; x++) for (int z = -h; z <= h; z++)
                    out.add(at(o, x, top, z, (x % 3 == 0 && z % 3 == 0 ? Moonbase.LAMP : Moonbase.HULL).get().defaultBlockState()));
                out.add(at(o, -h + 1, 1, -h + 1, Moonbase.CONSOLE.get().defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH)));
            }
            default -> {   // habitat and greenhouse: a sealed box with windows, lamps in the roof and a doorway in the south wall
                boolean green = t.id.equals("greenhouse");
                for (int y = 0; y <= top; y++) for (int x = -h; x <= h; x++) for (int z = -h; z <= h; z++) {
                    boolean wx = Math.abs(x) == h, wz = Math.abs(z) == h, floor = y == 0, roof = y == top;
                    if (!wx && !wz && !floor && !roof) continue;
                    BlockState s = Moonbase.HULL.get().defaultBlockState();
                    if (z == h && Math.abs(x) <= 0 && (y == 1 || y == 2)) s = Moonbase.AIRLOCK.get().defaultBlockState();
                    else if (!floor && !roof && (y == 2 || green && y > 1) && !(wx && wz) && Math.abs(wx ? z : x) <= 2 && !(z == h && Math.abs(x) <= 1))
                        s = Moonbase.WINDOW.get().defaultBlockState();
                    else if (roof && Math.abs(x) == 2 && Math.abs(z) == 2) s = Moonbase.LAMP.get().defaultBlockState();
                    else if (roof && green && Math.abs(x) <= 2 && Math.abs(z) <= 2) s = Moonbase.WINDOW.get().defaultBlockState();
                    out.add(at(o, x, y, z, s));
                }
                if (green) {
                    for (int x = -3; x <= 3; x++) for (int z = -3; z <= 2; z++) {
                        if (x == 0) continue;
                        boolean water = Math.abs(x) == 2;
                        out.add(at(o, x, 0, z, water ? Blocks.WATER.defaultBlockState() : Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7)));
                    }
                    out.removeIf(p -> p.at.getY() == o.getY() && p.state.is(Moonbase.HULL.get()) && Math.abs(p.at.getX() - o.getX()) < h
                            && Math.abs(p.at.getX() - o.getX()) > 0 && p.at.getZ() - o.getZ() >= -3 && p.at.getZ() - o.getZ() <= 2);
                }
                out.add(at(o, 0, 1, -h + 1, Moonbase.CONSOLE.get().defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH)));
            }
        }
        if (net.indcomplex.core.Lanes.on("nvisual")) furnish(t, o, out);
        out.sort(java.util.Comparator.comparingInt((Piece p) -> p.at.getY()));
        return out;
    }
    /** n_visual: furniture along the walls; the way from the airlock to the console stays clear. A finished module gets it on its repair pass. */
    private static void furnish(Type t, BlockPos o, List<Piece> out) {
        switch (t.id) {
            case "hab" -> {
                for (int z = -2; z <= 1; z++) if (z != -1) out.add(fit(o, -3, z, FittingBlock.Kind.BUNK));
                for (int z = -2; z <= -1; z++) out.add(fit(o, 3, z, FittingBlock.Kind.LOCKER));
                out.add(fit(o, 2, 1, FittingBlock.Kind.TABLE));
                out.add(fit(o, -3, -3, FittingBlock.Kind.LOCKER));
            }
            case "greenhouse" -> {
                for (int x : new int[]{-3, 3}) out.add(fit(o, x, 3, FittingBlock.Kind.LOCKER));
                out.add(fit(o, -2, -3, FittingBlock.Kind.TABLE));
            }
            case "garage" -> {
                for (int x : new int[]{-3, 3}) { out.add(fit(o, x, -3, FittingBlock.Kind.LOCKER)); out.add(fit(o, x, -2, FittingBlock.Kind.TABLE)); }
            }
            default -> { }
        }
    }
    private static Piece fit(BlockPos o, int x, int z, FittingBlock.Kind kind) { return at(o, x, 1, z, Moonbase.FITTING.get().defaultBlockState().setValue(FittingBlock.KIND, kind)); }
    private static Piece at(BlockPos o, int x, int y, int z, BlockState s) { return new Piece(o.offset(x, y, z), s); }
}
