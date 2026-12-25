/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.render.big;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.space.*;
import net.indcomplex.space.flight.big.BigPath;
import net.indcomplex.space.flight.big.CatchRules;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** The tower and where big rockets stand, worked out from the pieces and records the client already has. */
public final class BigRig {
    private BigRig() {}

    // the site's own limits (space/site/Tower), repeated here because that class needs server data
    private static final int SECTIONS = 8, MIN = 7, MAX = 16, LEVEL = 6;

    private static boolean is(BlockPos p, String piece, String owner) {
        SiteRec r = SpaceClient.PIECES.get(p);
        return r != null && r.piece().equals(piece) && r.owner().equals(owner);
    }

    private static int height(BlockPos low, String owner) {
        int n = 1;
        while (n < SECTIONS && is(low.above(n), Big.TOWER, owner)) n++;
        return n;
    }

    private static boolean inRange(BlockPos low, BlockPos mount) {
        double d = Math.hypot(low.getX() - mount.getX(), low.getZ() - mount.getZ());
        return d >= MIN && d <= MAX && Math.abs(low.getY() - mount.getY()) <= LEVEL;
    }

    /** The owner's launch mount this column can serve (nearest), or null. */
    private static BlockPos mountFor(BlockPos low, String owner) {
        BlockPos best = null;
        for (SiteRec r : SpaceClient.PIECES.values()) {
            if (!r.piece().equals("launch_mount") || !r.owner().equals(owner) || !inRange(low, r.pos())) continue;
            if (best == null || r.pos().distSqr(low) < best.distSqr(low)) best = r.pos();
        }
        return best;
    }

    private static int arms(BlockPos low, int sections, String owner) {
        int n = 0;
        if (sections >= SECTIONS)
            for (Direction side : Direction.Plane.HORIZONTAL)
                if (is(low.above(SECTIONS - 1).relative(side), Big.ARM, owner)) n++;
        return n;
    }

    /** The running big flight of this owner whose tower starts at this block, or null. */
    private static Flight flyingFrom(BlockPos low, String owner) {
        for (Flight f : SpaceClient.FLIGHTS.values())
            if (Big.isProfile(f.profile) && f.owner.equals(owner) && f.padPos.equals(low)) return f;
        return null;
    }

    /**
     * The lowest block of the owner's tower beside this mount, or null: the one a running flight uses, else picked as the
     * server picks it (space/site/Tower: sections, then arms, then nearest, then position).
     */
    public static BlockPos towerBase(BlockPos mount, String owner) {
        for (Flight f : SpaceClient.FLIGHTS.values())
            if (Big.isProfile(f.profile) && f.owner.equals(owner) && f.mountPos.equals(mount) && is(f.padPos, Big.TOWER, owner)) return f.padPos;
        BlockPos best = null;
        int bestN = 0, bestArms = 0;
        for (SiteRec r : SpaceClient.PIECES.values()) {
            BlockPos p = r.pos();
            if (!r.piece().equals(Big.TOWER) || !r.owner().equals(owner) || is(p.below(), Big.TOWER, owner) || !inRange(p, mount)) continue;
            int n = height(p, owner), a = arms(p, n, owner);
            boolean better = best == null || n > bestN || n == bestN && a > bestArms;
            if (!better && n == bestN && a == bestArms) {
                double da = p.distSqr(mount), db = best.distSqr(mount);
                better = da < db || da == db && p.asLong() < best.asLong();
            }
            if (better) { best = p; bestN = n; bestArms = a; }
        }
        return best;
    }

    /** Pose yaw of a rocket standing on this mount: its catch pins across the arms, the ship's tiles away from the tower. */
    public static float standYaw(BlockPos mount, String owner) {
        BlockPos t = towerBase(mount, owner);
        if (t == null) return 0;
        return (float) Math.toDegrees(Math.atan2(-(mount.getX() - t.getX()), mount.getZ() - t.getZ()));
    }

    /** Height a standing ship is raised by: it sits on the booster when its own Anvil stands on the same mount. */
    public static double shipLift(Vehicle ship) {
        for (Vehicle v : SpaceClient.VEHICLES.values())
            if (Big.ANVIL.equals(v.type) && v.owner.equals(ship.owner) && v.mountPos.equals(ship.mountPos) && !SpaceClient.flying(v.id)
                    && (v.state != Vehicle.State.BUILDING || v.readyAt > 0 || v.flights > 0)) return BigPath.BOOSTER_LEN;
        return 0;
    }

    /** True when this piece is the block the whole tower is drawn from. */
    public static boolean drawsTower(BlockPos pos, String owner) {
        if (is(pos.below(), Big.TOWER, owner)) return false;
        if (flyingFrom(pos, owner) != null) return true;
        BlockPos mount = mountFor(pos, owner);
        return mount != null && pos.equals(towerBase(mount, owner));
    }

    /** Draws the whole tower; the pose stack is at the base block's lowest corner. replay: a replayed flight or null. */
    public static void tower(PoseStack pose, MultiBufferSource buffers, int light, BlockPos base, String owner,
                             Flight replay, double replayT, float partial, float time) {
        if (!drawsTower(base, owner)) return;
        Flight using = flyingFrom(base, owner);
        BlockPos mount = using != null ? using.mountPos : mountFor(base, owner);
        int sections = height(base, owner), arms = arms(base, sections, owner);
        double cy = CatchRules.parkedY(mount, base);
        float angle = CatchRules.OPEN_DEG;
        Flight mine = null;
        double t = 0;
        if (replay != null && Big.isProfile(replay.profile) && replay.mountPos.equals(mount) && replay.padPos.equals(base)) {
            mine = replay;
            t = replayT;
        } else for (Flight f : SpaceClient.FLIGHTS.values())
            if (Big.isProfile(f.profile) && f.mountPos.equals(mount) && f.padPos.equals(base)) { mine = f; t = SpaceClient.time(f, partial); }
        if (mine != null) { cy = CatchRules.armY(mine, t); angle = CatchRules.armDeg(mine, t); }
        double dx = mount.getX() - base.getX(), dz = mount.getZ() - base.getZ();
        float reach = (float) Math.hypot(dx, dz) * 16, drawn = Math.max(reach, TowerModel.MIN_REACH);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(dx, dz))));
        pose.translate(0, 0, (reach - drawn) / 16);       // built very close: stand it back so it clears the rocket
        TowerModel.draw(new RenderCtx(pose, buffers, light), new TowerModel.State(sections, arms,
                (float) (cy - base.getY()) * 16, angle, drawn, CatchRules.CLOSED_DEG, time,
                mine == null && net.indcomplex.space.site.TowerDamage.marked(SpaceClient.BENT, base, owner)));
        pose.popPose();
    }
}
