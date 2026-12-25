/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.scene;

import net.indcomplex.space.Flight;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Pose;
import net.indcomplex.space.console.Director;
import net.minecraft.core.BlockPos;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Where each webcast camera stands and what it looks at. Worked out from the flight plan only. */
public final class Cameras {
    private Cameras() {}

    /** fov: vertical, degrees. height and altM: see Scenes.Frame. body: the one being followed (the HUD reads it). */
    public record Cam(double x, double y, double z, Vector3f look, Vector3f up, float fov, double height, double altM, int body) {}

    static double tall(String model) {
        return switch (model) {
            case "anvil_stack" -> 70;
            case "anvil_booster" -> 40;
            case "argosy_ship" -> 30;
            case "cricket" -> 10;
            case "heron_stack" -> 40;
            case "heron_booster" -> 27;
            case "heron_upper" -> 13;
            case "fairing_left", "fairing_right" -> 7;
            default -> 20;
        };
    }
    private static boolean big(String model) { return net.indcomplex.client.space.render.big.BigModel.is(model); }
    private static double radius(String model) { return big(model) ? 2.6 : model.equals("cricket") ? 0.75 : 1.1; }

    public static int body(MissionProfile p, Flight f, double t, boolean booster) {
        int n = Math.max(1, p.bodies(f)), first = -1, upper = -1;
        for (int i = 0; i < n; i++) {
            if (!p.poseAt(f, i, t).visible()) continue;
            String m = p.model(f, i);
            if (booster && m.contains("booster")) return i;
            if (m.contains("upper") || m.contains("stack") || m.contains("ship")) upper = i;
            if (first < 0) first = i;
        }
        if (!booster && upper >= 0) return upper;
        return Math.max(0, first);
    }

    /** Higher than this the cameras on the ground have only empty sky to show. */
    static final double GROUND_SIGHT_M = 70_000;

    static boolean padBooster(MissionProfile p, Flight f, double t, int camera, boolean booster) {
        if (camera != Director.PAD || booster) return false;
        Pose ship = p.poseAt(f, body(p, f, t, false), t);
        if (!ship.visible() || ship.altM() <= GROUND_SIGHT_M) return false;
        int b = body(p, f, t, true);
        Pose q = p.poseAt(f, b, t);
        return p.model(f, b).contains("booster") && q.visible() && q.altM() <= GROUND_SIGHT_M;
    }

    public static boolean outOfSight(MissionProfile p, Flight f, double t, int camera, boolean booster) {
        if (camera != Director.PAD && camera != Director.TRACK) return false;
        Pose q = p.poseAt(f, body(p, f, t, booster || padBooster(p, f, t, camera, booster)), t);
        return q.visible() && q.altM() > GROUND_SIGHT_M;
    }

    public static Cam of(MissionProfile p, Flight f, double t, int camera, boolean booster) {
        booster |= padBooster(p, f, t, camera, booster);
        boolean waiting = false;                                    // the pad camera, its target long gone
        if (outOfSight(p, f, t, camera, booster)) {
            waiting = camera == Director.PAD;
            if (!waiting) camera = Director.CHASE;                  // tracking: the ship relays its own view
        }
        int body = body(p, f, t, booster || camera == Director.BOOSTER);
        String model = p.model(f, waiting ? 0 : body);              // waiting: body 0 only places the camera
        Pose q = waiting ? Pose.HIDDEN : p.poseAt(f, body, t);
        BlockPos mount = f.mountPos, pad = f.padPos;
        if (!q.visible()) q = Pose.standing(mount.getX() + 0.5, mount.getY() + 5, mount.getZ() + 0.5, 0);
        double h = tall(model);
        Quaternionf turn = new Quaternionf().rotateY((float) Math.toRadians(-q.yaw())).rotateX((float) Math.toRadians(q.pitch()))
                .rotateY((float) Math.toRadians(q.roll()));
        Vector3f mid = turn.transform(new Vector3f(0, (float) h / 2, 0));
        double mx = q.x() + mid.x, my = q.y() + mid.y, mz = q.z() + mid.z;
        double base = Math.min(mount.getY(), pad.getY()) + 1;

        // the line from mount to pad, and the side the ground cameras stand on
        double ax = pad.getX() - mount.getX(), az = pad.getZ() - mount.getZ(), len = Math.hypot(ax, az);
        if (len < 1) { ax = 1; az = 0; } else { ax /= len; az /= len; }
        double sx = -az, sz = ax;

        boolean huge = big(model);
        if (camera == BigShots.TOWER) {
            double armY = net.indcomplex.space.flight.big.CatchRules.armY(f, t);
            double ex = mount.getX() + 0.5 + sx * 24 - ax * 9, ez = mount.getZ() + 0.5 + sz * 24 - az * 9, ey = armY + 7;
            Vector3f look = new Vector3f((float) (mount.getX() + 0.5 - ex), (float) (Math.max(armY - 16, Math.min(armY + 6, my)) - ey), (float) (mount.getZ() + 0.5 - ez)).normalize();
            return new Cam(ex, ey, ez, look, new Vector3f(0, 1, 0), 62, ey - base, 0, body);
        }

        if (camera >= BigShots.SLOT && camera <= BigShots.WIDE) {       // satellite deployment, in the ship's own frame (-z = slot side)
            float[] c = camera == BigShots.SLOT ? new float[] {8.5f, 13, -9, 0, 18.3f, -3.6f, 44}
                    : camera == BigShots.ROW ? new float[] {22, 7, -21, 0, 17, -8, 54}
                    : new float[] {48, 30, -38, 0, 11, -12, 50};
            Vector3f eye = turn.transform(new Vector3f(c[0], c[1], c[2]));
            Vector3f look = turn.transform(new Vector3f(c[3] - c[0], c[4] - c[1], c[5] - c[2])).normalize();
            double y = q.y() + eye.y;
            return new Cam(q.x() + eye.x, y, q.z() + eye.z, look, turn.transform(new Vector3f(0, 0, -1)), c[6], height(y - base, q.altM()), q.altM(), body);
        }
        if (camera == Director.BOOSTER) {
            Vector3f eye = turn.transform(new Vector3f((float) radius(model) + 1.6f, (float) h * 0.93f, 0));
            Vector3f look = turn.transform(new Vector3f(0.3f, -1f, 0)).normalize();
            Vector3f up = turn.transform(new Vector3f(1f, 0.3f, 0)).normalize();
            double y = Math.max(base + 1, q.y() + eye.y);
            return new Cam(q.x() + eye.x, y, q.z() + eye.z, look, up, 78, height(y - base, q.altM()), q.altM(), body);
        }
        if (camera == Director.CHASE) {
            double dist = h * 1.5 + 8, turnAround = Math.atan2(sz, sx) + 0.5 + t * 0.0015;
            double ex = mx + Math.cos(turnAround) * dist, ez = mz + Math.sin(turnAround) * dist, ey = Math.max(base + 2, my - h * 0.12);
            ey += (my + dist * 0.22 - ey) * EarthScene.away(q.altM());      // high up: look down, so the planet is in the picture
            Vector3f look = new Vector3f((float) (mx - ex), (float) (my - ey), (float) (mz - ez)).normalize();
            return new Cam(ex, ey, ez, look, new Vector3f(0, 1, 0), 52, height(ey - base, q.altM()), q.altM(), body);
        }
        boolean atPad = !huge && Math.hypot(mx - pad.getX(), mz - pad.getZ()) < Math.hypot(mx - mount.getX(), mz - mount.getZ());
        BlockPos site = atPad ? pad : mount;
        double ex, ey, ez, frame, min, max;
        if (camera == Director.PAD) {
            double d = huge ? 24 + h * 1.55 : 22 + h * 0.8;
            ex = site.getX() + 0.5 + sx * d; ez = site.getZ() + 0.5 + sz * d; ey = base + 3;
            frame = 0.95; min = 9; max = 66;
        } else {
            ex = mount.getX() + 0.5 - sx * 190 + ax * 70; ez = mount.getZ() + 0.5 - sz * 190 + az * 70; ey = base + 14;
            frame = 1.5; min = 1.0; max = 36;
        }
        Vector3f look = new Vector3f((float) (mx - ex), (float) (my - ey), (float) (mz - ez));
        double dist = look.length();
        look.normalize();
        if (camera == Director.PAD && q.lit() != 0 && t < 160) {      // the ground shakes at liftoff
            look.add((float) (0.004 * Math.sin(t * 2.9)), (float) (0.004 * Math.sin(t * 3.7)), 0).normalize();
        }
        float fov = (float) Math.max(min, Math.min(max, Math.toDegrees(2 * Math.atan(h * frame / Math.max(1, dist)))));
        return new Cam(ex, ey, ez, look, new Vector3f(0, 1, 0), fov, ey - base, 0, body);
    }

    /** How high an airborne camera seems to be: true block height near the ground, the flown altitude high up. */
    private static double height(double blocks, double altM) {
        double seen = EarthScene.RADIUS * altM / 1_200_000.0;
        return Math.max(2, Math.max(Math.min(blocks, 150), seen));
    }
}
