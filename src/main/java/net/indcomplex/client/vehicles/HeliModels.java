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

/** The four helicopter designs: civilian, attack, transport and heavy-lift (tandem rotor). */
final class HeliModels {
    private HeliModels() {}
    private static final int W = 0xFFFFFFFF;

    static void render(Helicopter v, RenderCtx r, float pt) {
        switch (v.variant()) {
            case 1 -> attack((AttackHeli) v, r, pt);
            case 2 -> transport((TransportHeli) v, r, pt);
            case 3 -> heavy((HeavyLift) v, r, pt);
            default -> civil(v, r, pt);
        }
        if (v.level().isNight() && v.flag(VehicleBase.F_ENGINE)) beam(r, 0, 8, v.variant() == 3 ? 80 : 34, 70, 14);
    }

    private static boolean crewed(Helicopter v) { return v.isLocked() && v.getPassengers().isEmpty(); }

    // ================================================================= civilian
    static void civil(Helicopter v, RenderCtx r, float pt) {
        Mesh m = AirMesh.get("air_heli_civil");
        if (m != null) { civilMesh(v, r, pt, m, AirMesh.far(v, v.cullRadius())); return; }
        float rot = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        int body = 0xFFE8EAEE, accent = mk(v, 0xFF2F6DB5), glassT = 0xFF4A7A98;
        float time = v.tickCount + pt;
        // skids with cross tubes
        for (int s = -1; s <= 1; s += 2) {
            box(r, STEEL, 0xFF30343A, 13 * s, 0, -18, 14.6f * s, 1.7f, 28);
            r.push().rotate(0, 22 * s * 0, 0, 0, 0).pop();
            box(r, STEEL, 0xFF30343A, 13 * s, 0, 28, 14.6f * s, 3.4f, 31);
            box(r, STEEL, 0xFF30343A, 13 * s, 1.7f, 28.5f, 14.6f * s, 2.8f, 31);
            r.push().rotate(2, 9 * s, 12.5f * s, 4, 12);
            box(r, DARK, W, 11.8f * s, 1.7f, 11, 13.4f * s, 6, 13);
            r.pop();
            r.push().rotate(2, 9 * s, 12.5f * s, 4, -9);
            box(r, DARK, W, 11.8f * s, 1.7f, -10, 13.4f * s, 6, -8);
            r.pop();
        }
        // smooth fuselage
        Prof hw = t -> t < 0.42f ? lerp(7f, 11.4f, (float) Math.sin(t / 0.42f * 1.5708f)) : lerp(11.4f, 5.5f, (float) Math.pow((t - 0.42f) / 0.58f, 1.7f));
        Prof top = t -> t < 0.78f ? 15.5f : lerp(15.5f, 11f, (t - 0.78f) / 0.22f);
        Prof bot = t -> lerp(5f, 4f, t * 3f) + (t > 0.8f ? (t - 0.8f) * 14f : 0);
        fuselage(r, PAINT, body, -18, 34, 18, hw, top, bot, 2.6f);
        box(r, PAINT, accent, -11.5f, 8, -16, 11.5f, 9.6f, 18);
        fuselage(r, PAINT, body, -17, 10, 6, t -> lerp(8f, 10.6f, (float) Math.sin(t * 1.5708f)), t -> 29.5f + (t > 0.5f ? 1.5f : 0.6f * (1 - t * 2f)), t -> 28.4f, 2f);
        lamp(r, 0xFFFFF4C8, -3, 7, 33.2f, 3, 9.4f, 34f);
        // greenhouse + pillars
        glass(r, glassT, 2, -11.4f, 14, -2, -11.2f, 28.6f, 25);
        glass(r, glassT, 2, 11.2f, 14, -2, 11.4f, 28.6f, 25);
        r.push().rotate(0, -32, 0, 14, 27);
        glass(r, glassT, 2, -10.4f, 14, 27, 10.4f, 29, 27.8f);
        r.pop();
        glass(r, glassT, 1, -9, 28.6f, 10, 9, 29.2f, 27);
        for (int s = -1; s <= 1; s += 2) {
            box(r, PAINT, body, 10.4f * s, 14, 23, 11.6f * s, 29, 25);
            box(r, PAINT, body, 10.4f * s, 14, -3.5f, 11.6f * s, 29, -1.5f);
            box(r, PAINT, body, 10.4f * s, 14, 9.5f, 11.6f * s, 29, 10.5f);
            box(r, PAINT, body, 11.1f * s, 4, -16, 11.6f * s, 14, -2);
            box(r, CHROME, W, 11.5f * s, 11, 10.8f, 11.9f * s, 12.2f, 13.6f);
            float sx = 6.7f * s;
            box(r, SEAT, W, sx - 3.5f, 6, 14.5f, sx + 3.5f, 9, 21.5f);
            box(r, SEAT, W, sx - 3.5f, 9, 12.5f, sx + 3.5f, 19, 14.5f);
            box(r, SEAT, W, sx - 3.5f, 6, -8.5f, sx + 3.5f, 9, -2.5f);
            box(r, SEAT, W, sx - 3.5f, 9, -10.5f, sx + 3.5f, 18, -8.5f);
        }
        box(r, DARK, W, -10, 14, 22, 10, 18, 24);
        box(r, DARK, W, -10, 5.4f, -16, 10, 6, 24);
        box(r, PAINT, body, -11, 4, -17, 11, 29, -16);
        cyl(r, STEEL, 0xFF404348, 0, 0, 20.5f, 19, 0.6f, 1.5f, 5);
        box(r, DARK, W, -0.5f, 6, 16.6f, 0.5f, 14.5f, 17.4f);
        if (crewed(v)) { pilot(r, 6.7f, 9, 14.5f, 0xFF505A66); pilot(r, -6.7f, 9, 14.5f, 0xFF505A66); }
        // engine cowl, exhausts, mast
        fuselage(r, PAINT, body, -14, 4, 5, t -> lerp(6f, 8.6f, (float) Math.sin(t * 3.14f)), t -> 38, t -> 31, 2f);
        box(r, PAINT, accent, -8.6f, 34, -14, 8.6f, 35.2f, 4);
        cyl(r, STEEL, 0xFF30343A, 2, -4, 36, 5, 1.8f, 3, 8); cyl(r, STEEL, 0xFF30343A, 2, 4, 36, 5, 1.8f, 3, 8);
        cyl(r, STEEL, 0xFF8A9098, 1, 0, 42.5f, -4, 1.7f, 5, 8);
        // tail boom + fin + stabiliser
        cone(r, PAINT, body, 2, 0, 24, -41, 2.3f, 5.4f, 52, 10);
        box(r, PAINT, accent, -0.8f, 21, -66, 0.8f, 40, -56);
        r.push().rotate(0, -35, 0, 21, -56); box(r, PAINT, accent, -0.8f, 21, -70, 0.8f, 33, -56); r.pop();
        box(r, PAINT, accent, -0.8f, 39, -62, 0.8f, 41, -58);
        box(r, PAINT, body, -11, 24, -52, 11, 25.2f, -46);
        markNumber(r, v, 5.5f, 25, -30, 1.2f);
        lamp(r, 0xFFFF2020, -0.9f, 40, -62.4f, 0.9f, 41.3f, -61.6f);
        tailRotor(r, rot, 2.3f, 31, -62, 8);
        navLights(r, v, time, 12.2f, 12, -6, 42, -4);
        rotor(r, rot, Mth.clamp(v.rotorSpeed / 50f, 0, 1), 45.6f, -4, 4, 58, 4.4f, 0, false);
    }

    // ================================================================= attack
    static void attack(AttackHeli v, RenderCtx r, float pt) {
        Mesh m = AirMesh.get("air_heli_attack");
        if (m != null) { attackMesh(v, r, pt, m, AirMesh.far(v, v.cullRadius())); return; }
        float rot = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        float time = v.tickCount + pt;
        int hull = 0xFFB8C0B0, dark = 0xFF2C3038, accent = mk(v, 0xFFB03028), glassT = 0xFF6A9AAE;
        String C = CAMO_GRAY;
        // wheels: main under the stub wings, tail wheel
        for (int s = -1; s <= 1; s += 2) {
            box(r, STEEL, 0xFF30343A, 7 * s - 0.6f, 4, 4, 7 * s + 0.6f, 12, 5.4f);
            wheel(r, 8.6f * s, 4, 4.7f, 4, 2.4f, 0, 0, s, 0xFF9AA0A8);
        }
        box(r, STEEL, 0xFF30343A, -0.5f, 3, -58, 0.5f, 12, -57);
        wheel(r, 0, 3, -57.5f, 3, 1.8f, 0, 0, 1, 0xFF9AA0A8);
        // narrow fuselage
        Prof hw = t -> t < 0.5f ? lerp(5f, 8.2f, (float) Math.sin(t / 0.5f * 1.5708f)) : lerp(8.2f, 3f, (float) Math.pow((t - 0.5f) / 0.5f, 1.6f));
        Prof top = t -> { float z = -30 + 74 * t; return z < -8 ? lerp(14, 19, (z + 30) / 22) : z < 14 ? 19 : z < 34 ? 15 : lerp(15, 10, (z - 34) / 10); };
        Prof bot = t -> 7 + (t > 0.85f ? (t - 0.85f) * 12f : 0);
        fuselage(r, C, hull, -30, 44, 20, hw, top, bot, 2.6f);
        box(r, C, hull, -9.4f, 11, -12, 9.4f, 14, 12);                    // armored side sponsons
        for (int s = -1; s <= 1; s += 2) {
            box(r, ARMOR, W, 8.6f * s, 10.6f, -10, 9.8f * s, 14.4f, 11);
            box(r, PAINT, accent, 8.2f * s, 15.5f, -26, 8.4f * s, 17f, -20);
        }
        // sensor nose
        cone(r, PAINT, dark, 2, 0, 11, 45, 3f, 2f, 5, 8);
        box(r, GLASS, 0xFF303A48, -2.2f, 8.6f, 45.2f, 2.2f, 12, 48);
        // tandem canopy: rear (pilot, raised) and front (gunner)
        for (int s = -1; s <= 1; s += 2) {
            glass(r, glassT, 2, 7.4f * s, 19, -8, 7.6f * s, 36, 12);
            glass(r, glassT, 2, 5.9f * s, 15, 14, 6.1f * s, 30, 34);
            box(r, ARMOR, W, 7.1f * s, 19, -8.5f, 8f * s, 37, -7.4f);
            box(r, ARMOR, W, 7.1f * s, 19, 11.5f, 8f * s, 37, 12.6f);
            box(r, ARMOR, W, 5.6f * s, 15, 33.4f, 6.4f * s, 30.4f, 34.6f);
        }
        glass(r, glassT, 2, -7.4f, 36, -8, 7.4f, 36.2f, 12);
        glass(r, glassT, 2, -6, 30, 14, 6, 30.2f, 34);
        r.push().rotate(0, -48, 0, 30, 34); glass(r, glassT, 2, -5.9f, 15, 34, 5.9f, 30.5f, 34.4f); r.pop();    // sloped windscreen
        box(r, ARMOR, W, -7.6f, 36, -8.4f, 7.6f, 37.4f, -7.2f);
        box(r, ARMOR, W, -7.6f, 36, 11.4f, 7.6f, 37.4f, 12.6f);
        box(r, ARMOR, W, -0.5f, 36, -8, 0.5f, 37.2f, 12);
        // cockpit interior
        box(r, SEAT, W, -3, 14, -4, 3, 17, 4); box(r, SEAT, W, -3, 17, -6.5f, 3, 29, -4);
        box(r, SEAT, W, -3, 8, 18, 3, 11.5f, 26); box(r, SEAT, W, -3, 11.5f, 16, 3, 24, 18);
        box(r, DARK, W, -5, 19, 12.4f, 5, 22, 14); box(r, DARK, W, -4.5f, 15, 33, 4.5f, 18, 33.8f);
        if (crewed(v)) { pilot(r, 0, 17, -2, 0xFF3C4450); pilot(r, 0, 11.5f, 19, 0xFF3C4450); }
        // engine nacelles + exhausts
        for (int s = -1; s <= 1; s += 2) {
            cyl(r, C, hull, 2, 7.6f * s, 20, -18, 4.6f, 26, 10);
            cone(r, STEEL, 0xFF30343A, 2, 7.6f * s, 20, -33, 3.4f, 4.4f, 6, 10);
            box(r, PAINT, accent, 7.2f * s - 0.4f, 24, -26, 7.2f * s + 0.4f, 24.8f, -10);
            lamp(r, 0xFF402010, 7.6f * s - 2, 18.5f, -36.2f, 7.6f * s + 2, 21.5f, -35.8f);
        }
        // mast + gearbox
        fuselage(r, C, hull, -14, 6, 5, t -> lerp(6, 7.2f, t), t -> 33, t -> 26, 2f);
        cyl(r, STEEL, 0xFF8A9098, 1, 0, 36, -4, 1.7f, 6, 8);
        // tail boom, fin, stabilisers, tail rotor
        cone(r, C, hull, 2, 0, 18, -56, 1.6f, 4.8f, 52, 10);
        r.push().rotate(0, -28, 0, 20, -76); box(r, C, hull, -0.8f, 15, -86, 0.8f, 46, -70); r.pop();
        box(r, PAINT, accent, -0.9f, 36, -88f, 0.9f, 38, -80);
        box(r, C, hull, -12, 19, -76, 12, 20.2f, -68);
        markNumber(r, v, 5.0f, 22, -52, 1.0f);
        tailRotor(r, rot, 2.2f, 32, -84, 7);
        // stub wings: pylons + rocket pods + guided missiles
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 6; i++) { float x0 = 8 + i * 4.2f; box(r, C, hull, x0 * s, 13.2f, -4 + i * 0.3f, (x0 + 4.2f) * s, 14.6f, 10 - i * 0.5f); }
            box(r, PAINT, accent, 31 * s, 13.2f, -3, 33.2f * s, 14.6f, 6);
            lamp(r, s > 0 ? 0xFFFF3030 : 0xFF30FF50, 32.8f * s, 13.4f, -3.5f, 33.2f * s, 14.4f, -3.1f);
            // pod
            box(r, DARK, W, 18.8f * s, 11.2f, 0, 19.4f * s, 13.2f, 4);
            cyl(r, ARMOR, W, 2, 19 * s, 9.2f, 4, 2.6f, 20, 10);
            cyl(r, DARK, W, 2, 19 * s, 9.2f, 14.1f, 2.0f, 0.4f, 10);
            for (int i = 0; i < 6; i++) { double a = i * Math.PI / 3; cyl(r, STEEL, 0xFF7A808A, 2, 19 * s + (float) Math.cos(a) * 1.1f, 9.2f + (float) Math.sin(a) * 1.1f, 14.3f, 0.45f, 0.4f, 6); }
            cone(r, PAINT, 0xFF50565E, 2, 19 * s, 9.2f, 15, 2.6f, 0.4f, 3, 10);
            // guided missile on the wingtip rail
            if (v.missiles() > (s > 0 ? 0 : 1)) {
                box(r, DARK, W, 29.8f * s, 12.4f, -2, 30.6f * s, 13.2f, 6);
                r.push().translate(30.2f * s, 11, 2); missileMini(r); r.pop();
            }
        }
        // chin turret follows the gunner's look
        float ty = Mth.rotLerp(pt, v.prevTurretYaw, v.turretYaw), gp = Mth.lerp(pt, v.prevGunPitch, v.gunPitch);
        float rc = Mth.lerp(pt, v.prevRecoil, v.recoil);
        box(r, DARK, W, -2.5f, 6, 36, 2.5f, 8.4f, 41);
        r.push().translate(0, 5.2f, 38.5f).rotate(1, -ty, 0, 0, 0);
        cyl(r, ARMOR, W, 1, 0, 0, 0, 3.4f, 3.4f, 10);
        box(r, ARMOR, W, -2.2f, -1.7f, 0, 2.2f, 1.8f, 3.8f);
        r.push().rotate(0, gp, 0, 0, 1.2f);
        cyl(r, STEEL, 0xFF30343A, 2, 0, 0, 7.5f - rc * 1.6f, 0.9f, 8, 8);
        cyl(r, STEEL, 0xFF50565E, 2, 0, 0, 12f - rc * 1.6f, 1.3f, 1.2f, 8);
        if (v.flag(VehicleBase.F_FIRE) && rc > 0.2f) {
            r.glow(true); cone(r, FLAME, 0xFFFFD060, 2, 0, 0, 14.5f, 0.2f, 1.5f, 4, 6); r.glow(false).noTint();
        }
        r.pop(); r.pop();
        navLights(r, v, time, 33f, 12, -1.5f, 38, -2);
        rotor(r, rot, Mth.clamp(v.rotorSpeed / 50f, 0, 1), 41.6f, -4, 4, 64, 4.2f, 0, false);
    }

    /** compact guided missile for the pylons (z forward, ~14 px) */
    static void missileMini(RenderCtx r) {
        if (AirMesh.store(r, "missile_s")) return;
        cyl(r, PANEL, 0xFFE0E4EA, 2, 0, 0, 0, 1.1f, 12, 8);
        cone(r, PAINT, 0xFFB03028, 2, 0, 0, 7.5f, 1.1f, 0.2f, 3.5f, 8);
        for (int i = 0; i < 4; i++) { r.push().rotate(2, i * 90 + 45, 0, 0, 0); box(r, PAINT, 0xFF6A727E, -0.2f, 1, -5.5f, 0.2f, 2.6f, -2.5f); r.pop(); }
    }

    // ================================================================= transport
    static void transport(TransportHeli v, RenderCtx r, float pt) {
        Mesh m = AirMesh.get("air_heli_transport");
        if (m != null) { transportMesh(v, r, pt, m, AirMesh.far(v, v.cullRadius())); return; }
        float rot = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        float time = v.tickCount + pt;
        float door = Mth.lerp(pt, v.prevDoorProg, v.doorProg);
        int hull = 0xFFB4BCAA, accent = mk(v, 0xFF38403A), glassT = 0xFF6A98AA;
        String C = CAMO;
        // gear: main wheels on sponson struts, tail wheel
        for (int s = -1; s <= 1; s += 2) {
            box(r, STEEL, 0xFF30343A, 11 * s - 0.7f, 5, -6, 11 * s + 0.7f, 13, -4.6f);
            wheel(r, 12.8f * s, 4.4f, -5.3f, 4.4f, 2.6f, 0, 0, s, 0xFF9AA0A8);
            box(r, STEEL, 0xFF30343A, 6 * s - 0.6f, 5, 38, 6 * s + 0.6f, 11, 39.2f);
            wheel(r, 7.2f * s, 3.4f, 38.6f, 3.4f, 2, 0, 0, s, 0xFF9AA0A8);
        }
        // fuselage: cabin + sloped cockpit nose
        Prof hw = t -> t < 0.15f ? lerp(7, 14, (float) Math.sin(t / 0.15f * 1.5708f)) : t < 0.8f ? 14 : lerp(14, 8.5f, (float) Math.pow((t - 0.8f) / 0.2f, 1.5f));
        Prof top = t -> t < 0.15f ? lerp(24, 33, t / 0.15f) : t < 0.7f ? 33 : lerp(33, 22, (float) Math.pow((t - 0.7f) / 0.3f, 1.4f));
        Prof bot = t -> t < 0.9f ? 6 : lerp(6, 9, (t - 0.9f) * 10);
        fuselage(r, C, hull, -44, 44, 26, hw, top, bot, 3f);
        // cabin floor + roof lining, benches, interior wall
        box(r, DARK, W, -13, 6.2f, -42, 13, 7, 22);
        for (int s = -1; s <= 1; s += 2) {
            box(r, SEAT, W, 8.2f * s - 3, 7, -40, 8.2f * s + 3, 9.4f, -3);        // bench cushions
            box(r, SEAT, W, 12f * s - 1, 9.4f, -40, 13f * s + 0f, 20, -3);        // backs against the walls
            box(r, PAINT, accent, 14.2f * s - 0.3f, 24, -40, 14.2f * s + 0.3f, 26.5f, 28);
            // sliding door: slides aft along the outside of the fuselage
            float dz = -door * 26;
            box(r, C, hull, 14.4f * s - 0.4f, 9, -14 + dz, 14.4f * s + 0.4f, 27.5f, 12 + dz);
            glass(r, glassT, 1, 14.9f * s - 0.1f, 17, -9 + dz, 14.9f * s + 0.1f, 25.5f, 7 + dz);
            box(r, STEEL, 0xFF6A7078, 14.8f * s - 0.4f, 17.5f, 8 + dz, 15.4f * s + 0.4f, 19, 10.5f + dz);   // handle
            box(r, DARK, W, 14.0f * s - 0.4f, 8.6f, -14, 14.6f * s + 0.4f, 9.4f, 12);                       // door rail
            // door gunner pintle MG in the opening
            box(r, STEEL, 0xFF404348, 11.4f * s - 0.5f, 7, 7.2f, 11.4f * s + 0.5f, 19, 8.2f);
            r.push().translate(11.6f * s, 20.5f, 8).rotate(1, s * 38f, 0, 0, 0);
            box(r, DARK, W, -1, -1.4f, -2, 1, 1.4f, 3);
            cyl(r, STEEL, 0xFF30343A, 2, 0, 0.2f, 9, 0.7f, 12, 6);
            box(r, STEEL, 0xFF404348, -0.5f, -2.4f, -1, 0.5f, -1.4f, 2);
            r.pop();
            // side wall panels / windows forward of the door
            glass(r, glassT, 2, 14.2f * s - 0.1f, 18, 16, 14.2f * s + 0.1f, 28, 29);
            glass(r, glassT, 2, 14.2f * s - 0.1f, 18, -36, 14.2f * s + 0.1f, 28, -18);
        }
        if (crewed(v)) { pilot(r, 8, 17, 30, 0xFF4A5240); pilot(r, -8, 17, 30, 0xFF4A5240); }
        // cockpit: windshield + roof glass + seats + panel
        r.push().rotate(0, -42, 0, 30, 34); glass(r, glassT, 2, -12, 24, 33.5f, 12, 36, 34f); r.pop();
        glass(r, glassT, 2, -9, 33.2f, 14, 9, 33.5f, 34);
        for (int s = -1; s <= 1; s += 2) {
            box(r, SEAT, W, 8 * s - 3.5f, 14, 28, 8 * s + 3.5f, 17, 34);
            box(r, SEAT, W, 8 * s - 3.5f, 17, 26, 8 * s + 3.5f, 28, 28);
            glass(r, glassT, 2, 13.6f * s - 0.1f, 18, 29, 13.6f * s + 0.1f, 31, 38);
            box(r, ARMOR, W, 8.5f * s - 0.4f, 33.4f, 16, 9.2f * s + 0.4f, 34, 36);
        }
        box(r, DARK, W, -10, 18, 36, 10, 21, 37.4f);
        // engine pods + rotor head
        for (int s = -1; s <= 1; s += 2) {
            cyl(r, C, hull, 2, 6.5f * s, 36, -10, 4.4f, 24, 10);
            cone(r, STEEL, 0xFF30343A, 2, 6.5f * s, 36, -24, 3.3f, 4.2f, 5, 10);
            lamp(r, 0xFF402010, 6.5f * s - 2, 34.5f, -26.4f, 6.5f * s + 2, 37.5f, -26f);
        }
        box(r, C, hull, -5, 36, -8, 5, 40.5f, 12);
        cyl(r, STEEL, 0xFF8A9098, 1, 0, 43, 2, 2f, 5, 8);
        // tail boom, canted fin, stabilator
        cone(r, C, hull, 2, 0, 28, -64, 3f, 8f, 40, 12);
        r.push().rotate(0, -20, 0, 28, -78); box(r, C, hull, -0.9f, 22, -94, 0.9f, 52, -76); r.pop();
        box(r, PAINT, accent, -1f, 49, -92, 1f, 51.5f, -80);
        box(r, C, hull, -12, 30, -88, 12, 31.4f, -80);
        markNumber(r, v, 8f, 28, -60, 1.3f);
        lamp(r, 0xFFFF2020, -0.9f, 50, -94.4f, 0.9f, 51.4f, -93.6f);
        tailRotor(r, rot, 2.6f, 42, -90, 9.5f);
        navLights(r, v, time, 14.6f, 31, 36, 40.8f, -6);
        rotor(r, rot, Mth.clamp(v.rotorSpeed / 50f, 0, 1), 44.4f, 2, 4, 73, 4.4f, 0, false);
    }

    // ================================================================= heavy lift (tandem rotor)
    static void heavy(HeavyLift v, RenderCtx r, float pt) {
        Mesh m = AirMesh.get("air_heli_heavy");
        if (m != null) { heavyMesh(v, r, pt, m, AirMesh.far(v, v.cullRadius())); return; }
        float rot = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        float time = v.tickCount + pt;
        float ramp = Mth.lerp(pt, v.prevDoorProg, v.doorProg);
        int hull = 0xFFAEB6A4, accent = mk(v, 0xFF38403A), glassT = 0xFF6A98AA;
        String C = CAMO;
        // fuselage: long rounded box, upswept tail
        Prof hw = t -> t < 0.06f ? lerp(12, 21, (float) Math.sin(t / 0.06f * 1.5708f)) : t < 0.86f ? 21 : lerp(21, 14, (t - 0.86f) / 0.14f);
        Prof top = t -> t < 0.88f ? 46 : lerp(46, 42, (t - 0.88f) / 0.12f);
        Prof bot = t -> t < 0.06f ? lerp(12, 4, t / 0.06f) : t > 0.9f ? lerp(4, 12, (t - 0.9f) / 0.1f) : 4;
        fuselage(r, C, hull, -80, 78, 30, hw, top, bot, 5f);
        // cockpit hump with glass (front, raised)
        box(r, C, hull, -14, 46, 58, 14, 50, 78);
        r.push().rotate(0, -34, 0, 48, 76); glass(r, glassT, 2, -13.5f, 44, 76, 13.5f, 55, 77); r.pop();
        for (int s = -1; s <= 1; s += 2) {
            glass(r, glassT, 2, 13.6f * s - 0.1f, 40, 52, 13.6f * s + 0.1f, 51, 74);
            glass(r, glassT, 2, 21.1f * s - 0.1f, 26, 56, 21.1f * s + 0.1f, 44, 72);
            box(r, ARMOR, W, 20.8f * s - 0.4f, 26, 63, 21.6f * s + 0.4f, 44.4f, 64.4f);
            // cabin windows
            for (int i = 0; i < 6; i++) glass(r, glassT, 2, 21.1f * s - 0.1f, 28, 40 - i * 17, 21.1f * s + 0.1f, 38, 48 - i * 17 - 3);
            // landing gear: front pair, rear pair
            box(r, STEEL, 0xFF30343A, 17 * s - 1, 5, 30, 17 * s + 1, 16, 32);
            wheel(r, 19 * s, 5, 31, 5, 3, 0, 0, s, 0xFF9AA0A8);
            box(r, STEEL, 0xFF30343A, 17 * s - 1, 5, -48, 17 * s + 1, 16, -46);
            wheel(r, 19 * s, 5, -47, 5, 3, 0, 0, s, 0xFF9AA0A8);
            // fuel sponsons
            fuselage(r, C, hull, 0 + 0, 22, 4, t -> 3f, t -> 20, t -> 8, 1.2f);
            box(r, PAINT, accent, 21.2f * s - 0.3f, 18, -70, 21.2f * s + 0.3f, 20, 60);
            navLights(r, v, time, 0, 0, 0, 0, 0);
        }
        // pilots (raised cockpit)
        for (int s = -1; s <= 1; s += 2) {
            box(r, SEAT, W, 8 * s - 3.5f, 22, 67, 8 * s + 3.5f, 25.5f, 74);
            box(r, SEAT, W, 8 * s - 3.5f, 25.5f, 65, 8 * s + 3.5f, 38, 67);
        }
        box(r, DARK, W, -12, 40, 74.6f, 12, 44, 76);
        box(r, DARK, W, -13, 20, 58, 13, 21.4f, 76);
        if (crewed(v)) { pilot(r, 8, 21, 68, 0xFF4A5240); pilot(r, -8, 21, 68, 0xFF4A5240); }
        // cabin: floor, benches, ramp bay
        box(r, DARK, W, -20, 4.2f, -76, 20, 5, 55);
        for (int s = -1; s <= 1; s += 2) {
            box(r, SEAT, W, 13.4f * s - 4f, 5, -40, 13.4f * s + 4f, 9.4f, 38);
            box(r, SEAT, W, 17f * s - 1.2f, 9.4f, -40, 18.4f * s + 0.2f, 24, 38);
        }
        // winch housing in the belly
        box(r, ARMOR, W, -5, 2, -6, 5, 4.4f, 6);
        // pylons
        box(r, C, hull, -7, 46, 46, 7, 55, 60);                       // front pylon
        fuselage(r, C, hull, -76, -46, 8, t -> lerp(11, 8, t), t -> lerp(46, 64, t), t -> 44, 2f);
        cyl(r, STEEL, 0xFF8A9098, 1, 0, 56f, 54, 1.9f, 4, 8);
        cyl(r, STEEL, 0xFF8A9098, 1, 0, 65f, -62, 1.9f, 4, 8);
        for (int s = -1; s <= 1; s += 2) {
            box(r, C, hull, 6 * s - 0.4f, 46, -76, 6 * s + 0.4f, 64, -46);
        }
        // rear ramp hinged at the floor end
        float ang = Mth.lerp(ramp, 68f, -22f);
        r.push().rotate(0, ang, 0, 5, -80);
        box(r, ARMOR, W, -16, 4.6f, -80 - 34, 16, 6.4f, -80);
        box(r, DARK, W, -14, 6.4f, -80 - 34, 14, 6.6f, -80);
        r.pop();
        markNumber(r, v, 18.5f, 40, -20, 1.5f);
        // rotors (counter-rotating, blades interleaved 60 deg apart)
        float spool = Mth.clamp(v.rotorSpeed / 50f, 0, 1);
        rotor(r, rot, spool, 57.6f, 54, 3, 96, 5f, 0, false);
        rotor(r, rot + 60f, spool, 66.6f, -62, 3, 96, 5f, 0, true);
        cable(v, r);
        navLights(r, v, time, 21.6f, 30, 20, 47, 20);
        lamp(r, v.flag(VehicleBase.F_ENGINE) ? 0xFFFF2020 : 0xFF5A1010, -1, 64, -78, 1, 66, -76);
    }

    private static void cable(HeavyLift v, RenderCtx r) {
        // winch cable + hook
        int id = v.hookedId();
        float cable = 16 * (float) HeavyLift.CABLE;
        if (id >= 0) {
            net.minecraft.world.entity.Entity e = v.level().getEntity(id);
            if (e != null) cable = (float) ((v.getY() - (e.getY() + e.getBbHeight())) * 16) - 3;
        }
        box(r, STEEL, 0xFF30343A, -0.6f, 2 - cable, -0.6f, 0.6f, 2, 0.6f);
        box(r, STEEL, 0xFF9AA0A8, -2f, -cable - 1.5f, -1.5f, 2f, 2 - cable, 1.5f);
        box(r, STEEL, 0xFF9AA0A8, 1.2f, -cable - 5f, -1f, 2f, -cable - 1.5f, 1f);
        box(r, STEEL, 0xFF9AA0A8, -2f, -cable - 5f, -1f, 2f, -cable - 4.2f, 1f);
        if (id >= 0) for (int s = -1; s <= 1; s += 2) { r.push().rotate(2, s * 25f, 0, -cable - 2, 0); box(r, STEEL, 0xFF404348, 0, -cable - 1 - 24, -0.4f, 0.8f * s, -cable - 2, 0.4f); r.pop(); }
    }

    // ================================================================= mesh drawings (tools/mesh/aircraft.py); same places for rotors, guns, doors and crew
    private static float spool(Helicopter v) { return Mth.clamp(v.rotorSpeed / 50f, 0, 1); }

    private static void civilMesh(Helicopter v, RenderCtx r, float pt, Mesh m, boolean far) {
        float rot = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        int accent = mk(v, 0xFF2F6DB5);
        AirMesh.part(r, m, far, "body");
        AirMesh.part(r, m, far, "skin", 0xFFF0F2F6, false);
        AirMesh.part(r, m, far, "trim", accent, false);
        if (crewed(v)) { pilot(r, 6.6f, 9.1f, 17, 0xFF505A66); pilot(r, -6.6f, 9.1f, 17, 0xFF505A66); }
        AirMesh.tail(r, m, far, rot, 2.3f, 31, -62, 8);
        AirMesh.nav(r, v, v.tickCount + pt, 12.1f, 30.4f, -50, 40.9f, -68);
        markNumber(r, v, 4.1f, 27.4f, -28, 1.0f);
        AirMesh.rotor(r, m, far, rot, spool(v), 45.6f, -4, 4, 58, 4.4f, false);
        AirMesh.part(r, m, far, "glass");
        AirMesh.disc(r, spool(v), 45.6f, -4, 58);
    }

    private static void attackMesh(AttackHeli v, RenderCtx r, float pt, Mesh m, boolean far) {
        float rot = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        boolean east = v.modelId().endsWith("_e");
        int accent = mk(v, east ? 0xFFC02820 : 0xFFB03028);
        if (east) AirMesh.part(r, m, far, "body", 0xFF8C9A7C, false);
        else AirMesh.part(r, m, far, "body");
        AirMesh.part(r, m, far, "mark", accent, false);
        if (crewed(v)) { pilot(r, 0, 17, 0, 0xFF3C4450); pilot(r, 0, 13, 21, 0xFF3C4450); }
        for (int s = -1; s <= 1; s += 2) {
            AirMesh.wheel(r, far, 8.8f * s, 4, 4.7f, 4, 0);
            if (v.missiles() > (s > 0 ? 0 : 1)) { r.push().translate(30.2f * s, 11, 2); missileMini(r); r.pop(); }
        }
        AirMesh.wheel(r, far, 0, 3, -57.5f, 3, 0);
        AirMesh.tail(r, m, far, rot, 2.2f, 32, -84, 7);
        float ty = Mth.rotLerp(pt, v.prevTurretYaw, v.turretYaw), gp = Mth.lerp(pt, v.prevGunPitch, v.gunPitch), rc = Mth.lerp(pt, v.prevRecoil, v.recoil);
        r.push().translate(0, 5.2f, 38.5f).rotate(1, -ty, 0, 0, 0);
        AirMesh.part(r, m, far, "turret");
        r.push().rotate(0, gp, 0, 0, 1.2f).translate(0, 0, -rc * 1.6f);
        AirMesh.part(r, m, far, "gun");
        if (v.flag(VehicleBase.F_FIRE) && rc > 0.2f) { r.glow(true); cone(r, FLAME, 0xFFFFD060, 2, 0, 0, 16.2f, 0.2f, 1.5f, 4, 6); r.glow(false).noTint(); }
        r.pop().pop();
        AirMesh.nav(r, v, v.tickCount + pt, 33.2f, 13.6f, 2, 37.6f, -8);
        AirMesh.badge(r, 9.7f, 10.3f, 15, 0.6f, accent);
        markNumber(r, v, 3.2f, 20, -44, 0.8f);
        AirMesh.rotor(r, m, far, rot, spool(v), 41.6f, -4, 4, 64, 4.2f, false);
        AirMesh.part(r, m, far, "glass");
        AirMesh.disc(r, spool(v), 41.6f, -4, 64);
    }

    private static void transportMesh(TransportHeli v, RenderCtx r, float pt, Mesh m, boolean far) {
        float rot = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle), dz = -26 * Mth.lerp(pt, v.prevDoorProg, v.doorProg);
        boolean east = v.modelId().endsWith("_e");
        int accent = mk(v, east ? 0xFFB82820 : 0xFF38403A);
        if (east) AirMesh.part(r, m, far, "body", 0xFF88967A, false);
        else AirMesh.part(r, m, far, "body");
        AirMesh.part(r, m, far, "mark", accent, false);
        for (int s = -1; s <= 1; s += 2) {
            AirMesh.wheel(r, far, 13.4f * s, 4.4f, -5.3f, 4.4f, 0);
            AirMesh.wheel(r, far, 7.6f * s, 3.4f, 38.6f, 3.4f, 0);
            r.push().translate(0, 0, dz);
            AirMesh.part(r, m, far, s > 0 ? "door_l" : "door_r");
            r.pop();
        }
        if (crewed(v)) { pilot(r, 8, 17, 30.2f, 0xFF4A5240); pilot(r, -8, 17, 30.2f, 0xFF4A5240); }
        AirMesh.tail(r, m, far, rot, 2.6f, 42, -90, 9.5f);
        AirMesh.nav(r, v, v.tickCount + pt, 14.3f, 31.4f, -86, 52, -92);
        AirMesh.badge(r, 14.9f, 18, 21.5f, 0.8f, accent);
        markNumber(r, v, 6.2f, 30, -52, 1.1f);
        AirMesh.rotor(r, m, far, rot, spool(v), 44.4f, 2, 4, 73, 4.4f, false);
        AirMesh.part(r, m, far, "glass");
        r.push().translate(0, 0, dz);
        AirMesh.part(r, m, far, "door_glass_l"); AirMesh.part(r, m, far, "door_glass_r");
        r.pop();
        AirMesh.disc(r, spool(v), 44.4f, 2, 73);
    }

    private static void heavyMesh(HeavyLift v, RenderCtx r, float pt, Mesh m, boolean far) {
        float rot = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        int accent = mk(v, 0xFF38403A);
        AirMesh.part(r, m, far, "body");
        AirMesh.part(r, m, far, "mark", accent, false);
        for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 2; i++) AirMesh.wheel(r, far, 20.4f * s, 5, i == 0 ? 31 : -47, 5, 0);
        if (crewed(v)) { pilot(r, 8, 25.5f, 68, 0xFF4A5240); pilot(r, -8, 25.5f, 68, 0xFF4A5240); }
        r.push().rotate(0, Mth.lerp(Mth.lerp(pt, v.prevDoorProg, v.doorProg), 68f, -8f), 0, 5, -80);   // foot on the ground, not below it
        AirMesh.part(r, m, far, "ramp");
        r.pop();
        AirMesh.badge(r, 21.3f, 36, 47, 1.1f, accent);
        markNumber(r, v, 21.2f, 43.6f, -44, 1.3f);
        cable(v, r);
        AirMesh.nav(r, v, v.tickCount + pt, 21.4f, 42, 50, 64.4f, -74);
        AirMesh.rotor(r, m, far, rot, spool(v), 57.6f, 54, 3, 96, 5, false);
        AirMesh.rotor(r, m, far, rot + 60f, spool(v), 66.6f, -62, 3, 96, 5, true);
        AirMesh.part(r, m, far, "glass");
        AirMesh.disc(r, spool(v), 57.6f, 54, 96);
        AirMesh.disc(r, spool(v), 66.6f, -62, 96);
    }
}
