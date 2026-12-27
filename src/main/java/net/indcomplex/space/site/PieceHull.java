/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.site;

import net.indcomplex.space.Big;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SiteRec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a space piece really fills. The block itself is small, the drawn thing is up to ten blocks wide: these boxes follow the drawing
 * (client/space/render/PieceModel and tools/mesh/pads.py), so a click on any part of it counts and nobody walks through it. No blocks are
 * placed for this. Sizes in sixteenths from the middle of the block, open side = +z, turned the way the drawing is.
 */
public final class PieceHull {
    private PieceHull() {}

    /** whole = the outline around everything, gaps included: it takes a click that hits nothing nearer inside, and never blocks a walk. */
    public record Part(AABB box, boolean solid, boolean whole) {}

    private static final double[][] MOUNT = {
            {-61, 0, -61, -47, 52, -47}, {47, 0, -61, 61, 52, -47}, {-61, 0, 47, -47, 52, 61}, {47, 0, 47, 61, 52, 61},      // legs
            {-48, 4, -56, 48, 50, -52}, {52, 4, -48, 56, 50, 48}, {-56, 4, -48, -52, 50, 48},                                 // braces
            {-72, 52, -72, 72, 64, -24}, {-72, 52, 24, 72, 64, 72}, {-72, 52, -24, -24, 64, 24}, {24, 52, -24, 72, 64, 24},   // deck
            {-69, 64, -69, 69, 78, -67.5}, {-69, 64, 67.5, 60, 78, 69}, {-69, 64, -69, -67.5, 78, 69}, {67.5, 64, -69, 69, 78, 40},
            {-7, 64, 27, 7, 106, 39}, {-7, 64, -39, 7, 106, -27}, {27, 64, -7, 39, 106, 7}, {-39, 64, -7, -27, 106, 7},       // clamps
            {61, 64, 61, 71, 268, 71}, {-74, 64, -74, -62, 98, -62}, {62, 64, -74, 74, 98, -62}, {-74, 64, 62, -62, 98, 74},  // mast, lights
            {-76, 1, -9, -55, 58, 11}, {-20, 0, -25, 20, 5, 25}, {-10, 0, -25, 13, 13, 25}, {-1, 0, -25, 9, 21, 25}};         // pipes, wedge
    private static final double[][] DISH = {{-14, 0, -14, 14, 16, 14}, {-9, 16, -9, 9, 66, 9}};
    private static final double[][] TANK = {{-23, 0, -26, 23, 145, 23}};
    private static final double[][] CONSOLE = {{-24, 0, -12, 24, 14, 11}, {-22, 14, -1, 22, 29, 3}, {-8, 0, -24, 8, 22, -14}};
    private static final double[][] DEFLECTOR = {{-30, 0, -40, -18, 32, 40}, {18, 0, -40, 30, 32, 40}, {-18, 0, -20, 18, 12, 20}};

    /** padTop = SiteNumbers.padTop there; rocket = the blocks a standing rocket rises above its base and its half width, or null;
     *  sections = tower sections stacked here when this is the lowest one, else 0; mount = the mount the tower turns to, or null. */
    public static List<Part> parts(SiteRec r, double padTop, double[] rocket, int sections, BlockPos mount) {
        List<Part> out = new ArrayList<>();
        Direction f = r.facing();
        BlockPos p = r.pos();
        switch (r.piece()) {
            case "launch_mount" -> {
                solid(out, p, f, MOUNT);
                whole(out, p, -76, 0, -76, 76, 78, 76);
                if (rocket != null) {
                    double w = rocket[1], x = p.getX() + 0.5, z = p.getZ() + 0.5, y = p.getY() + 5;
                    out.add(new Part(new AABB(x - w, y, z - w, x + w, y + rocket[0], z + w), true, false));
                }
            }
            case "landing_pad" -> { double y = padTop * 16 % 16 == 0 && padTop >= 1 ? 16 : 0; whole(out, p, -88, y, -88, 88, y + 1.5, 88); }
            case "tracking_dish" -> { solid(out, p, Direction.NORTH, DISH); whole(out, p, -34, 38, -34, 34, 100, 34); }
            case "propellant_tank" -> solid(out, p, f, TANK);
            case "flight_console" -> { solid(out, p, f, CONSOLE); whole(out, p, -24, 0, -24, 24, 29, 24); }
            case "flame_deflector" -> { solid(out, p, f, DEFLECTOR); whole(out, p, -40, 0, -40, 40, 32, 40); }
            case Big.TOWER -> {
                if (sections <= 0) break;
                double h = Math.min(8, sections) * 160, a = mount == null ? 0 : Math.atan2(mount.getX() - p.getX(), mount.getZ() - p.getZ());
                for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
                    double x = sx * 36 * Math.cos(a) + sz * 36 * Math.sin(a), z = -sx * 36 * Math.sin(a) + sz * 36 * Math.cos(a);
                    solid(out, p, Direction.NORTH, new double[][]{{x - 4, 0, z - 4, x + 4, h, z + 4}});
                }
                whole(out, p, -40, 0, -40, 40, h, 40);
            }
            default -> { }
        }
        return out;
    }

    /** The mast of a crew gantry, this many blocks tall as drawn. */
    public static List<Part> gantry(BlockPos p, int height) {
        List<Part> out = new ArrayList<>();
        solid(out, p, Direction.NORTH, new double[][]{{-6, 16, -6, 6, height * 16 + 40, 6}});
        return out;
    }

    /** Height and half width in blocks of what stands on a mount. */
    public static double[] rocket(String type, boolean upper) {
        return Kits.HERON.equals(type) ? new double[]{upper ? 38 : 27, 1.0} : Big.ANVIL.equals(type) ? new double[]{upper ? 120 : 70, 2.5}
                : Big.isBig(type) ? new double[]{50, 2.5} : new double[]{8, 1.0};
    }

    private static void solid(List<Part> out, BlockPos p, Direction f, double[][] boxes) { for (double[] b : boxes) out.add(new Part(turned(p, f, b), true, false)); }
    private static void whole(List<Part> out, BlockPos p, double... b) { out.add(new Part(turned(p, Direction.NORTH, b), false, true)); }
    private static AABB turned(BlockPos p, Direction f, double[] b) {
        double x0 = b[0], z0 = b[2], x1 = b[3], z1 = b[5];
        double[] q = switch (f) {
            case EAST -> new double[]{-z0, x0, -z1, x1};
            case SOUTH -> new double[]{-x0, -z0, -x1, -z1};
            case WEST -> new double[]{z0, -x0, z1, -x1};
            default -> new double[]{x0, z0, x1, z1};
        };
        double x = p.getX() + 0.5, z = p.getZ() + 0.5;
        return new AABB(x + q[0] / 16, p.getY() + b[1] / 16, z + q[1] / 16, x + q[2] / 16, p.getY() + b[4] / 16, z + q[3] / 16);
    }

    /** How far along the look the piece is hit, or -1. block = distance to the real block or creature looked at (large = none),
     *  floor = that block is plain ground under the piece: seen through a gap in the drawing it still counts as the piece.
     *  Any other real block behind an outline keeps its own click. */
    public static double hit(List<Part> parts, Vec3 eye, Vec3 end, double block, boolean floor) {
        double best = -1;
        for (Part q : parts) {
            Optional<Vec3> at = q.box.clip(eye, end);
            double d = at.map(v -> v.distanceTo(eye)).orElse(q.box.contains(eye) && !q.whole ? 0.0 : -1.0);
            if (d < 0 || d > block + 0.02) continue;
            if (q.whole && block < 1000 && !(floor && over(q.box, eye.add(end.subtract(eye).normalize().scale(block))))) continue;
            if (best < 0 || d < best) best = d;
        }
        return best;
    }

    private static boolean over(AABB b, Vec3 v) { return v.x >= b.minX - 0.01 && v.x <= b.maxX + 0.01 && v.z >= b.minZ - 0.01 && v.z <= b.maxZ + 0.01; }

    // ------------------------------------------------------------------ walking
    /** Set by the client: the solid parts near a box. The server follows what the player's own game says, as for every step. */
    public static volatile java.util.function.Function<AABB, List<AABB>> near = b -> List.of();

    public static List<AABB> solids(List<Part> parts, AABB around) {
        List<AABB> out = new ArrayList<>();
        if (!net.indcomplex.core.Lanes.on("rocket")) return out;   // the owner can switch the big shapes off
        for (Part q : parts) if (q.solid && q.box.intersects(around)) out.add(q.box);
        return out;
    }

    /** Server: does this player stand on or beside a drawn part (so it is no flying)? */
    public static boolean holdsUp(net.minecraft.server.level.ServerPlayer p) {
        if (p.serverLevel() != p.server.overworld()) return false;
        var d = net.indcomplex.space.SpaceData.get(p.server);
        AABB feet = p.getBoundingBox().inflate(0.1).expandTowards(0, -0.6, 0);
        for (SiteRec r : d.pieces()) {
            double dx = r.pos().getX() - p.getX(), dz = r.pos().getZ() - p.getZ();
            if (dx * dx + dz * dz > 100 || r.piece().equals("landing_pad")) continue;
            double[] rocket = null;
            if (r.piece().equals("launch_mount")) for (var v : d.vehicles.values())
                if (v.mountPos.equals(r.pos()) && v.restPos == null) rocket = rocket(v.type, true);
            if (!solids(parts(r, 0, rocket, r.piece().equals(Big.TOWER) ? 8 : 0, null), feet).isEmpty()) return true;
        }
        return false;
    }
}
