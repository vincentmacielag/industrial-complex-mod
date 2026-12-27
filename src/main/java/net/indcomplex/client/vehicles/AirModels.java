/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.vehicles;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.vehicles.*;
import net.minecraft.util.Mth;

import static net.indcomplex.client.vehicles.Mdl.*;

/** Fighter jet, helicopter and missile models. */
final class AirModels {
    private AirModels() {}
    private static final int W = 0xFFFFFFFF;

    static void missile(RenderCtx r, boolean flame, float t) {
        if (!AirMesh.store(r, "missile")) missileBoxes(r);
        if (flame) {
            float L = 9 + (float) Math.sin(t * 2.3f) * 2.5f;
            cone(r, FLAME, 0xFFFF9030, 2, 0, 0, -8 - L / 2, 0.2f, 1.2f, L, 8);
            r.glow(true).sprite(FLAME).tint(0xFFFFE090).cone(2, 0, 0, -8 - L * 0.3f, 0.1f, 0.8f, L * 0.6f, 6);
            r.glow(false).noTint();
        }
    }
    private static void missileBoxes(RenderCtx r) {
        cyl(r, PANEL, 0xFFE0E4EA, 2, 0, 0, 0, 1.3f, 16, 8);
        cone(r, PAINT, 0xFFB03028, 2, 0, 0, 10.5f, 1.3f, 0.2f, 5, 8);
        cyl(r, DARK, W, 2, 0, 0, 3f, 1.35f, 1.2f, 8);
        for (int i = 0; i < 4; i++) {
            r.push().rotate(2, i * 90, 0, 0, 0);
            box(r, PAINT, 0xFF6A727E, -0.2f, 1.2f, -8.5f, 0.2f, 3.6f, -3.5f);
            box(r, PAINT, 0xFF6A727E, -0.2f, 1.2f, 1, 0.2f, 2.3f, 4);
            r.pop();
        }
    }

    static void jet(Fighter v, RenderCtx r, float pt) {
        String fid = v.modelId().isEmpty() ? null : v.modelId();
        if (fid == null) for (String tag : v.getTags()) if (tag.startsWith("indc_air:")) { fid = tag.substring(9); break; }
        if (fid == null) fid = net.indcomplex.factions.Sides.bloc(v.faction()) < 0 ? "jet_medium_e" : "fighter_jet";
        boolean far = AirMesh.far(v, v.cullRadius());
        float gp0 = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin0 = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle), power0 = v.power(), time0 = v.tickCount + pt;
        float elev0 = Mth.clamp((v.xRotO - v.getXRot()) * 0.8f, -14, 14), ail0 = Mth.clamp(v.tailRoll * 0.5f, -14, 14), rud0 = Mth.clamp((v.yRotO - v.getYRot()) * 2f, -16, 16);
        int accent0 = mk(v, 0);
        var pose = new net.indcomplex.client.aircombat.FleetModels.Pose(gp0, 0f, 0f, elev0, ail0, rud0, spin0, (time0 * 28f) % 360f, power0, v.missiles() + v.shipMissiles(), v.flag(VehicleBase.F_ENGINE));
        r.push().scale(1f / v.modelScale());
        boolean drew = net.indcomplex.client.aircombat.FleetModels.draw(r, fid, far, pose, accent0);
        if (drew) {
            var craft = net.indcomplex.client.aircombat.FleetPoints.ALL.get(fid);
            if (craft != null && power0 > 0.05f) for (var p : craft.points()) if ("nozzle".equals(p.kind()))
                AirMesh.flame(r, p.ax(), p.ay(), p.az(), p.r() * 0.55f, power0, v.burnerVis(pt), time0);
            r.pop();
            return;
        }
        r.pop();
        Mesh m = AirMesh.get("air_jet");
        if (m != null) { jetMesh(v, r, pt, m); return; }
        int body = 0xFF98A2B2, belly = 0xFF7E8898, accent = 0xFFB03028;
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg);
        float wheelSpin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        float power = v.power();
        boolean ab = v.afterburner();
        float time = v.tickCount + pt;
        // fuselage
        cyl(r, PANEL, body, 2, 0, 12, -6, 8, 56, 12);
        cone(r, PANEL, body, 2, 0, 12, 33, 8, 4.2f, 22, 12);
        cone(r, PAINT, 0xFF30343C, 2, 0, 12, 50, 4.2f, 0.8f, 12, 12);
        cyl(r, STEEL, 0xFF202226, 2, 0, 12, 59, 0.4f, 8, 5);
        box(r, PANEL, belly, -6, 3.5f, -30, 6, 8, 12);
        // spine + canopy fairing
        box(r, PANEL, body, -3.4f, 17, -36, 3.4f, 24, 8);
        box(r, PAINT, accent, -0.6f, 24, -30, 0.6f, 25, 6);
        // side intakes
        for (int s = -1; s <= 1; s += 2) {
            box(r, PANEL, belly, 6.5f * s, 6.5f, -8, 11.5f * s, 17, 17);
            box(r, DARK, W, 7f * s, 8, 17, 11f * s, 16, 17.6f);
            box(r, GRILLE, W, 7.4f * s, 8.4f, 17.5f, 10.6f * s, 15.6f, 17.9f);
            // tail booms + nozzles
            cone(r, PANEL, belly, 2, 4.2f * s, 12, -38, 4.6f, 3.9f, 10, 10);
            cone(r, STEEL, 0xFF3A3E44, 2, 4.2f * s, 12, -44.5f, 4.0f, 3.5f, 4, 10);
            cyl(r, FLAME, AirMesh.burn(power, v.burnerVis(pt)), 2, 4.2f * s, 12, -43.2f, 3.0f, 1, 10);
            AirMesh.flame(r, 4.2f * s, 12, -44f, 3.0f, power, v.burnerVis(pt), time);
            // wings: swept delta from slices
            for (int i = 0; i < 8; i++) {
                float x0 = 7 + i * 3.9f, x1 = x0 + 3.9f;
                float le = 16 - (x0 - 7) * 0.72f, te = -21 - (x0 - 7) * 0.08f;
                float th = 1.3f - i * 0.1f;
                box(r, PANEL, i >= 6 ? accent : body, x0 * s, 11.2f - th * 0.4f, te, x1 * s, 11.2f + th, le);
            }
            // wing fences / wingtip pods
            box(r, PANEL, belly, 38.4f * s, 10.4f, -22, 40.4f * s, 12.4f, -6);
            lamp(r, s > 0 ? 0xFFFF3030 : 0xFF30FF50, 38.4f * s, 10.6f, -22.6f, 40.4f * s, 12.2f, -22f);
            // tailplanes
            for (int i = 0; i < 4; i++) {
                float x0 = 7 + i * 3.6f, x1 = x0 + 3.6f;
                box(r, PANEL, body, x0 * s, 11.4f, -38 - (x0 - 7) * 0.2f, x1 * s, 12.3f, -24 - (x0 - 7) * 0.55f);
            }
            // canted fins
            r.push().rotate(2, -14 * s, 5.8f * s, 16, 0);
            for (int j = 0; j < 6; j++) {
                float y0 = 16 + j * 3.4f;
                box(r, PANEL, j == 5 ? accent : body, 5 * s, y0, -42 - j * 0.7f, 6.7f * s, y0 + 3.4f, -22 - j * 2.2f);
            }
            r.pop();
            // landing gear
            float retract = 1 - gp;
            r.push().rotate(2, -s * retract * 88, 9 * s, 6, -6);
            box(r, STEEL, 0xFF9AA0A8, 8.6f * s, 3, -6.6f, 9.6f * s, 7, -5.4f);
            box(r, DARK, W, 8.6f * s, 4, -8.2f, 9.6f * s, 6.5f, -7.6f);
            wheel(r, 9.8f * s, 3.4f, -6, 3.4f, 2.4f, wheelSpin, 0, s, 0xFFB0B4BA);
            r.pop();
            // under-wing missiles
            if (v.missiles() > (s > 0 ? 0 : 1)) {
                r.push().translate(24 * s, 8.4f, -4);
                missile(r, false, 0);
                r.pop();
                box(r, DARK, W, 23.5f * s, 9.6f, -6, 24.5f * s, 11, 0);
            }
            net.indcomplex.client.naval.ShipMissileModel.onWing(r, v, s);
        }
        // nose gear (z forward)
        r.push().rotate(0, (1 - gp) * 90, 0, 8, 33);
        box(r, STEEL, 0xFF9AA0A8, -0.6f, 3, 32.4f, 0.6f, 8, 33.6f);
        wheel(r, 0, 2.6f, 33, 2.6f, 2.2f, wheelSpin, 0, 1, 0xFFB0B4BA);
        r.pop();
        // cockpit: seat, canopy glass + frame
        box(r, SEAT, W, -3.2f, 12, 14, 3.2f, 15.5f, 22);
        box(r, SEAT, W, -3.2f, 15.5f, 12, 3.2f, 25, 14);
        box(r, DARK, W, -4.2f, 15, 22, 4.2f, 19, 25);
        int gl = 0xFFB4DCF0;
        glass(r, gl, 2, -4.4f, 20, 10, 4.4f, 28, 26);
        r.sprite(GLASS).tint(gl).cylinder(2, 0, 28, 18, 4.4f, 16, 10);
        r.sprite(GLASS).tint(gl).cone(2, 0, 23, 29.5f, 4.4f, 1.6f, 7, 10);
        box(r, STEEL, 0xFF404348, -4.6f, 19.5f, 9.4f, 4.6f, 21, 10.4f);
        box(r, STEEL, 0xFF404348, -4.6f, 19.5f, 25.6f, 4.6f, 21, 26.6f);
        for (int s = -1; s <= 1; s += 2) {
            box(r, STEEL, 0xFF404348, 4.3f * s, 20, 9.8f, 4.9f * s, 28, 10.6f);
            box(r, STEEL, 0xFF404348, 4.3f * s, 20, 17.6f, 4.9f * s, 28, 18.2f);
            box(r, STEEL, 0xFF404348, 4.3f * s, 20, 25.4f, 4.9f * s, 27, 26.2f);
        }
    }

    private static void jetMesh(Fighter v, RenderCtx r, float pt, Mesh m) {
        boolean far = AirMesh.far(v, v.cullRadius());
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle), power = v.power(), time = v.tickCount + pt;
        float elev = Mth.clamp((v.xRotO - v.getXRot()) * 0.8f, -14, 14), ail = Mth.clamp(v.tailRoll * 0.5f, -14, 14), rud = Mth.clamp((v.yRotO - v.getYRot()) * 2f, -16, 16);
        int accent = mk(v, 0xFFB03028);
        AirMesh.part(r, m, far, "body");
        AirMesh.part(r, m, far, "mark", accent, false);
        AirMesh.strips(r, m, far, v);
        AirMesh.part(r, m, far, "burn", AirMesh.burn(power, v.burnerVis(pt)), power > 0.05f);
        for (int s = -1; s <= 1; s += 2) {
            AirMesh.surface(r, m, far, "flap_l", "flap_r", s, -gp * 16, 9.6f, 11.96f, -12.9f, 22.8f, 11.8f, -16.15f);
            AirMesh.surface(r, m, far, "ail_l", "ail_r", s, -ail * s * 0.8f, 23.2f, 11.8f, -16.2f, 36.8f, 11.62f, -19.6f);
            AirMesh.turn(r, m, far, s > 0 ? "stab_l" : "stab_r", elev - ail * s * 0.3f, 0, 11.9f, -36, 1, 0, 0);
            AirMesh.turn(r, m, far, s > 0 ? "rud_l" : "rud_r", rud, 6.2f * s, 16.5f, -34.2f, 5.1f * s, 20.3f, -7.1f);
            AirMesh.flame(r, 4.5f * s, 11.8f, -47.3f, 3.1f, power, v.burnerVis(pt), time);
            if (gp > 0.02f) {
                r.push().rotate(2, -s * (1 - gp) * 88, 9 * s, 6, -6);
                AirMesh.part(r, m, far, s > 0 ? "gear_l" : "gear_r");
                AirMesh.wheel(r, far, 9.9f * s, 3.4f, -6, 3.4f, spin);
                r.pop();
            }
            AirMesh.turn(r, m, far, s > 0 ? "door_l" : "door_r", s * gp * 74, 7.6f * s, 4.4f, 0, 0, 0, 1);
            if (v.missiles() > (s > 0 ? 0 : 1)) { r.push().translate(24 * s, 8.4f, -4); missile(r, false, 0); r.pop(); }
            net.indcomplex.client.naval.ShipMissileModel.onWing(r, v, s);
        }
        if (gp > 0.02f) {
            r.push().rotate(0, (1 - gp) * 90, 0, 8, 33);
            AirMesh.part(r, m, far, "nose_gear");
            AirMesh.wheel(r, far, 0, 2.6f, 33, 2.6f, spin);
            r.pop();
        }
        AirMesh.turn(r, m, far, "nose_door", gp * 86, 1.9f, 5.4f, 0, 0, 0, 1);
        AirMesh.nav(r, v, time, 39.6f, 11.6f, -5, 23.9f, -10);
        AirMesh.badge(r, 12.95f, 10.6f, -2.5f, 0.85f, accent);
        markNumber(r, v, 12.7f, 15, 13, 0.9f);
        AirMesh.part(r, m, far, "glass");
    }

    static void heli(Helicopter v, RenderCtx r, float pt) {
        float rot = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        int body = 0xFFE4E6EA, accent = 0xFF2F6DB5, glassT = 0xFF3A6A88;
        float time = v.tickCount + pt;
        // skids
        for (int s = -1; s <= 1; s += 2) {
            box(r, STEEL, 0xFF30343A, 13 * s, 0, -18, 14.6f * s, 1.7f, 28);
            box(r, STEEL, 0xFF30343A, 13 * s, 0, 28, 14.6f * s, 3.4f, 31);
            box(r, STEEL, 0xFF30343A, 13 * s, 1.7f, 28.5f, 14.6f * s, 2.8f, 31);
            r.push().rotate(2, 9 * s, 12.5f * s, 4, 12);
            box(r, DARK, W, 11.8f * s, 1.7f, 11, 13.4f * s, 6, 13);
            r.pop();
            r.push().rotate(2, 9 * s, 12.5f * s, 4, -9);
            box(r, DARK, W, 11.8f * s, 1.7f, -10, 13.4f * s, 6, -8);
            r.pop();
        }
        // cabin tub + nose
        box(r, PAINT, body, -11, 4, -16, 11, 14, 24);
        box(r, PAINT, accent, -11.1f, 7, -16, 11.1f, 9, 24);
        box(r, PAINT, body, -9, 4, 24, 9, 12.5f, 29);
        box(r, PAINT, body, -7, 4.5f, 29, 7, 11, 32);
        lamp(r, 0xFFFFF4C8, -3, 7, 32, 3, 9.4f, 32.6f);
        box(r, PAINT, body, -10.6f, 28.5f, -16, 10.6f, 31, 10);          // roof
        box(r, PAINT, body, -10, 14, 24, 10, 16, 28);                     // dash fairing
        // greenhouse: side + nose glass, pillars
        glass(r, glassT, 2, -11.4f, 14, -2, -11.2f, 28.6f, 25);
        glass(r, glassT, 2, 11.2f, 14, -2, 11.4f, 28.6f, 25);
        r.push().rotate(0, -32, 0, 14, 27);
        glass(r, glassT, 2, -10.6f, 14, 27, 10.6f, 29, 27.8f);
        r.pop();
        glass(r, glassT, 1, -9, 28.6f, 10, 9, 29.2f, 27);
        for (int s = -1; s <= 1; s += 2) {
            box(r, PAINT, body, 10.4f * s, 14, 23, 11.6f * s, 29, 25);
            box(r, PAINT, body, 10.4f * s, 14, -3.5f, 11.6f * s, 29, -1.5f);
            box(r, PAINT, body, 10.4f * s, 14, 9.5f, 11.6f * s, 29, 10.5f);
            box(r, PAINT, body, 11.1f * s, 4, -16, 11.6f * s, 14, -2);   // aft panel
            box(r, CHROME, W, 11.5f * s, 11, 10.8f, 11.9f * s, 12.2f, 13.6f);
            // seats
            float sx = 6.7f * s;
            box(r, SEAT, W, sx - 3.5f, 6, 14.5f, sx + 3.5f, 9, 21.5f);
            box(r, SEAT, W, sx - 3.5f, 9, 12.5f, sx + 3.5f, 19, 14.5f);
            box(r, SEAT, W, sx - 3.5f, 6, -8.5f, sx + 3.5f, 9, -2.5f);
            box(r, SEAT, W, sx - 3.5f, 9, -10.5f, sx + 3.5f, 18, -8.5f);
        }
        box(r, DARK, W, -10, 14, 22, 10, 18, 24);                         // instrument panel
        box(r, DARK, W, -10, 5.4f, -16, 10, 6, 24);                       // floor
        box(r, PAINT, body, -11, 4, -17, 11, 29, -16);                    // rear bulkhead
        cyl(r, STEEL, 0xFF404348, 0, 0, 20.5f, 19, 0.6f, 1.5f, 5);        // cyclic stub
        box(r, DARK, W, -0.5f, 6, 16.6f, 0.5f, 14.5f, 17.4f);
        // engine cowl + exhausts + mast
        box(r, PAINT, body, -8.5f, 31, -14, 8.5f, 38, 4);
        box(r, PAINT, accent, -8.6f, 34, -14, 8.6f, 35.2f, 4);
        box(r, PAINT, body, -6.5f, 38, -11, 6.5f, 40, 1);
        cyl(r, STEEL, 0xFF30343A, 2, -4, 36, 5, 1.8f, 3, 8); cyl(r, STEEL, 0xFF30343A, 2, 4, 36, 5, 1.8f, 3, 8);
        cyl(r, STEEL, 0xFF8A9098, 1, 0, 42.5f, -4, 1.7f, 5, 8);
        // tail boom + fin + stabiliser
        cone(r, PAINT, body, 2, 0, 24, -41, 2.3f, 5.4f, 52, 10);
        box(r, PAINT, accent, -0.8f, 21, -66, 0.8f, 40, -56);
        box(r, PAINT, accent, -0.8f, 39, -62, 0.8f, 41, -58);
        box(r, PAINT, body, -11, 24, -52, 11, 25.2f, -46);
        lamp(r, 0xFFFF2020, -0.9f, 40, -62.4f, 0.9f, 41.3f, -61.6f);
        // tail rotor (spins on x axis)
        r.push().translate(2.3f, 31, -62).rotate(0, rot * 2.6f, 0, 0, 0);
        cyl(r, STEEL, 0xFF404348, 0, 0, 0, 0, 1.1f, 1.5f, 6);
        for (int i = 0; i < 2; i++) { r.push().rotate(0, i * 90f, 0, 0, 0); box(r, DARK, W, -0.4f, -0.6f, -8, 0.4f, 0.6f, 8); r.pop(); }
        r.pop();
        // main rotor: hub + 4 blades, blur disc when spooled
        float spool = Mth.clamp(v.rotorSpeed / 50f, 0, 1);
        r.push().translate(0, 45.6f, -4).rotate(1, -rot, 0, 0, 0);
        cyl(r, STEEL, 0xFF404348, 1, 0, 0, 0, 2.6f, 2.4f, 8);
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, i * 90f, 0, 0, 0);
            box(r, DARK, W, 2, -0.5f, -2.2f, 58, 0.5f, 2.2f);
            box(r, YELLOW, W, 52, -0.55f, -2.25f, 58, 0.55f, 2.25f);
            r.pop();
        }
        r.pop();
        if (spool > 0.5f) {
            r.sprite(GLASS).tint(((int) (Mth.clamp((spool - 0.5f) * 2f, 0, 1) * 70) << 24) | 0x20242C).cylinder(1, 0, 45.2f, -4, 58, 0.3f, 28);
            r.noTint();
        }
        if (v.level().isNight() && v.flag(VehicleBase.F_ENGINE)) beam(r, 0, 8, 33, 70, 14);
    }
}
