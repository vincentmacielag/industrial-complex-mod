/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.aircombat;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.vehicles.AirMesh;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Map;

public final class FleetModels {
    private FleetModels() {}
    private static final Quaternionf Q = new Quaternionf();   // render thread only

    /** gear, bay, sweep, power 0..1; elev, ail, rud in degrees; spin = wheels, prop = propellers (degrees); stores = how many hang outside; lights = lamps lit. */
    public record Pose(float gear, float bay, float sweep, float elev, float ail, float rud, float spin, float prop, float power, int stores, boolean lights) {
        public static final Pose PARKED = new Pose(1, 0, 0, 0, 0, 0, 0, 0, 0, 99, false);
    }

    /** The place of a named point (nozzle_l, hard_1_l, pilot ...) in model pixels, or null. */
    public static FleetPoints.P point(String id, String name) {
        FleetPoints.Craft c = FleetPoints.ALL.get(id);
        if (c != null) for (FleetPoints.P p : c.points()) if (p.part().equals(name)) return p;
        return null;
    }

    /** mark = colour of the faction band, 0 = the colour of the type. False when the mesh is missing. */
    public static boolean draw(RenderCtx r, String id, boolean far, Pose o, int mark) {
        FleetPoints.Craft c = FleetPoints.ALL.get(id);
        Mesh m = AirMesh.get("fleet_" + id), stores = AirMesh.get("fleet_stores");
        if (c == null || m == null) return false;
        int band = mark != 0 ? mark : c.mark();
        AirMesh.part(r, m, far, "body");
        AirMesh.part(r, m, far, "mark", band, false);
        AirMesh.part(r, m, far, "form", o.lights() ? 0xFFC8F080 : 0xFFA8B498, o.lights());
        AirMesh.part(r, m, far, "burn", o.power() > 0.05f ? 0xFFFFA050 : 0xFF2A2420, o.power() > 0.05f);
        int hung = 0;
        for (FleetPoints.P p : c.points()) {
            switch (p.kind()) {
                case "wheel" -> {
                    if (o.gear() <= 0.02f) continue;
                    r.push();
                    FleetPoints.P leg = LEGS.computeIfAbsent(id + p.part(), k -> fold(c, p.part()));
                    if (leg != null) turn(r, leg, angle(leg, o));
                    AirMesh.wheel(r, far, p.ax(), p.ay(), p.az(), p.r(), o.spin());
                    r.pop();
                }
                case "hard" -> {
                    AirMesh.part(r, m, far, p.part().replace("hard", "pylon"));
                    if (stores == null || p.store().isEmpty() || hung++ >= o.stores()) continue;
                    r.push().translate(p.ax(), p.ay() - drop(p.store()), p.az());
                    AirMesh.part(r, stores, far, p.store());
                    r.pop();
                }
                case "nav" -> {
                    boolean left = p.part().startsWith("nav_l");
                    int col = left ? (o.lights() ? 0xFFFF2020 : 0xFF7A2020) : o.lights() ? 0xFF20FF50 : 0xFF207A38;
                    r.push();
                    root(r, c, p.part(), o);
                    AirMesh.part(r, m, far, p.part(), col, o.lights());
                    r.pop();
                }
                case "turn", "fold", "bay", "sweep", "prop" -> {
                    if (p.kind().equals("fold") && o.gear() <= 0.02f) continue;
                    r.push();
                    root(r, c, p.part(), o);
                    turn(r, p, angle(p, o));
                    AirMesh.part(r, m, far, p.part());
                    AirMesh.part(r, m, far, p.part() + "#mark", band, false);
                    r.pop();
                }
                default -> { }
            }
        }
        AirMesh.part(r, m, far, "glass");
        return true;
    }

    private static final Map<String, FleetPoints.P> LEGS = new HashMap<>();
    private static FleetPoints.P fold(FleetPoints.Craft c, String leg) {
        for (FleetPoints.P p : c.points()) if (p.kind().equals("fold") && p.part().equals(leg)) return p;
        return null;
    }

    /** A flap named flap_l@wing_l rides on the swinging wing. */
    private static void root(RenderCtx r, FleetPoints.Craft c, String part, Pose o) {
        int at = part.indexOf('@');
        if (at < 0) return;
        String wing = part.substring(at + 1);
        for (FleetPoints.P p : c.points()) if (p.kind().equals("sweep") && p.part().equals(wing)) { turn(r, p, angle(p, o)); return; }
    }

    private static float angle(FleetPoints.P p, Pose o) {
        int at = p.part().indexOf('@');
        String n = at < 0 ? p.part() : p.part().substring(0, at);
        int s = n.endsWith("_r") ? -1 : 1;
        return switch (p.kind()) {
            case "fold" -> p.bx() != 0 ? (1 - o.gear()) * 90 : (o.gear() - 1) * 88;
            case "bay" -> -o.bay() * 86;
            case "sweep" -> o.sweep() * p.r();
            case "prop" -> o.prop() * p.r();
            default -> n.startsWith("flap") ? -o.gear() * 14 : n.startsWith("ail") ? -o.ail() * s : n.startsWith("rud") ? o.rud() * s
                    : n.startsWith("canard") || n.startsWith("vane") ? -o.elev() : o.elev() - o.ail() * s * 0.3f;
        };
    }

    private static void turn(RenderCtx r, FleetPoints.P p, float deg) {
        if (deg == 0) return;
        float k = Mth.invSqrt(p.bx() * p.bx() + p.by() * p.by() + p.bz() * p.bz());
        r.translate(p.ax(), p.ay(), p.az());
        r.pose.mulPose(Q.rotationAxis(deg * Mth.DEG_TO_RAD, p.bx() * k, p.by() * k, p.bz() * k));
        r.translate(-p.ax(), -p.ay(), -p.az());
    }

    private static float drop(String store) {
        return switch (store) { case "missile_short" -> 1.05f; case "missile_long" -> 1.45f; case "bomb" -> 2.3f; default -> 2.7f; };
    }
}
