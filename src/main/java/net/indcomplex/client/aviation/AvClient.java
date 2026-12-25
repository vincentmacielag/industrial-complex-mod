/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.aviation;

import net.indcomplex.IndComplex;
import net.indcomplex.aviation.AirCraft;
import net.indcomplex.aviation.CivilPlane;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.vehicles.AirMesh;
import net.indcomplex.client.vehicles.VehicleRenderer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Renderers and pixel models of the civil aircraft (pixels; x left+, y up, z forward+, y = 0 is the ground). */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AvClient {
    private AvClient() {}

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(AirCraft.SMALL.get(), c -> new VehicleRenderer<CivilPlane.Small>(c, AvClient::small, 10f, VehicleRenderer.Tilt.FIGHTER));
        e.registerEntityRenderer(AirCraft.BIZ.get(), c -> new VehicleRenderer<CivilPlane.Biz>(c, AvClient::biz, 12f, VehicleRenderer.Tilt.FIGHTER));
        e.registerEntityRenderer(AirCraft.LINER.get(), c -> new VehicleRenderer<CivilPlane.Liner>(c, AvClient::liner, 14f, VehicleRenderer.Tilt.FIGHTER));
    }

    static final String PANEL = "indcomplex:block/vehicle/panel_light", TIRE = "indcomplex:block/vehicle/tire", GLASS = "glass", DARK = "paint_dark", CHROME = "chrome", FLAME = "flame";
    static final int WHITE = 0xFFF1F3F6, GREY = 0xFFB5BCC6, BLUE = 0xFF1F5FA8, RED = 0xFFB8302A, BLACK = 0xFF23262B, WIN = 0xFF1A2A3E;

    static void box(RenderCtx r, String s, int c, float x0, float y0, float z0, float x1, float y1, float z1) { r.sprite(s).tint(c).box(x0, y0, z0, x1, y1, z1); }
    static void boxM(RenderCtx r, String s, int c, float x0, float y0, float z0, float x1, float y1, float z1) { box(r, s, c, x0, y0, z0, x1, y1, z1); box(r, s, c, -x1, y0, z0, -x0, y1, z1); }
    static void cyl(RenderCtx r, String s, int c, int axis, float cx, float cy, float cz, float rad, float len, int sides) { r.sprite(s).tint(c).cylinder(axis, cx, cy, cz, rad, len, sides); }
    static void cone(RenderCtx r, String s, int c, int axis, float cx, float cy, float cz, float r0, float r1, float len, int sides) { r.sprite(s).tint(c).cone(axis, cx, cy, cz, r0, r1, len, sides); }
    static void wheel(RenderCtx r, float x, float y, float z, float rad, float w, float spin) {
        r.push().translate(x, y, z).rotate(0, spin, 0, 0, 0);
        r.noTint().sprite(TIRE).tint(0xFF3A3C40).cylinder(0, 0, 0, 0, rad, w, 10);
        r.pop();
        r.noTint();
    }

    // ------------------------------------------------------------------------------------------------ small plane (about 64 px long)
    static void small(CivilPlane v, RenderCtx r, float pt) {
        Mesh m = AirMesh.get("air_plane_small");
        if (m != null) { smallMesh(v, r, pt, m); return; }
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        float prop = v.power() > 0.05f ? (v.tickCount + pt) * 90f : 0;
        cyl(r, PANEL, WHITE, 2, 0, 13, -2, 6.5f, 44, 10);
        cone(r, PANEL, WHITE, 2, 0, 13, 26, 6.5f, 4.5f, 12, 10);
        cone(r, PANEL, GREY, 2, 0, 13.5f, -30, 1.5f, 6.5f, 16, 8);
        boxM(r, PANEL, RED, 6.4f, 11, -20, 6.9f, 13, 24);                          // side stripe
        box(r, GLASS, WIN, -5.6f, 15, -2, 5.6f, 19.5f, 15);                         // cabin
        box(r, PANEL, WHITE, -5.6f, 19, 2, 5.6f, 19.6f, 14);
        boxM(r, PANEL, WHITE, 5, 19.6f, -2, 46, 20.8f, 12);                         // high wing
        boxM(r, PANEL, GREY, 12, 12, 4, 13, 20, 5.5f);                              // strut
        box(r, PANEL, RED, -1, 17, -34, 1, 34, -22);                                // fin
        boxM(r, PANEL, WHITE, 0.5f, 18, -33, 15, 19, -24);                          // tail plane
        r.push().rotate(2, prop + spin, 0, 13, 32.5f);
        box(r, DARK, BLACK, -1, 4, 32, 1, 22, 33); box(r, DARK, BLACK, -10, 12, 32, 10, 14, 33);
        r.pop();
        cyl(r, CHROME, 0xFFCFD4DA, 2, 0, 13, 32, 1.6f, 3, 6);
        float dn = (1 - gp) * 6;
        boxM(r, PANEL, GREY, 4, 5 + dn, 6, 5, 11, 7); wheel(r, 5.5f, 3.2f + dn, 6.5f, 3.2f, 2, spin); wheel(r, -5.5f, 3.2f + dn, 6.5f, 3.2f, 2, spin);
        box(r, PANEL, GREY, -0.5f, 5 + dn, 20, 0.5f, 11, 21); wheel(r, 0, 2.6f + dn, 20.5f, 2.6f, 1.6f, spin);
    }

    // ------------------------------------------------------------------------------------------------ business jet (about 100 px long)
    static void biz(CivilPlane v, RenderCtx r, float pt) {
        Mesh m = AirMesh.get("air_plane_biz");
        if (m != null) { bizMesh(v, r, pt, m); return; }
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        float power = v.power();
        cyl(r, PANEL, WHITE, 2, 0, 15, -4, 7.5f, 80, 12);
        cone(r, PANEL, WHITE, 2, 0, 15, 46, 7.5f, 2.5f, 20, 12);
        cone(r, PANEL, GREY, 2, 0, 16, -52, 2, 7.5f, 24, 10);
        boxM(r, PANEL, BLUE, 7.4f, 13, -36, 7.9f, 14.6f, 36);
        box(r, GLASS, WIN, -4.6f, 18.5f, 44, 4.6f, 22, 49);                         // windscreen
        for (int i = 0; i < 6; i++) boxM(r, GLASS, WIN, 7.45f, 16, -28 + i * 11, 7.9f, 19, -24 + i * 11);
        for (int i = 0; i < 5; i++) {                                               // swept low wing
            float x0 = 6 + i * 8, zf = 14 - i * 8, zb = -10 - i * 6;
            boxM(r, PANEL, WHITE, x0, 11, zb, x0 + 8, 12.8f, zf);
        }
        boxM(r, PANEL, BLUE, 44, 12, -34, 46, 18, -26);                             // winglets
        boxM(r, PANEL, GREY, 9.5f, 12, -40, 16, 22, -32);                            // engine pylons
        for (int s = -1; s <= 1; s += 2) {
            cyl(r, PANEL, GREY, 2, s * 15.5f, 17, -34, 4.4f, 22, 10);
            cyl(r, DARK, BLACK, 2, s * 15.5f, 17, -22.5f, 3.4f, 1, 10);
            if (power > 0.15f) cyl(r, FLAME, 0xFFFFB060, 2, s * 15.5f, 17, -48, 2.2f, 4 + power * 6, 6);
        }
        box(r, PANEL, BLUE, -1.2f, 20, -56, 1.2f, 46, -40);                         // T-tail
        box(r, PANEL, BLUE, -1.2f, 36, -56, 1.2f, 46, -48);
        boxM(r, PANEL, WHITE, 0.5f, 44, -56, 18, 45.6f, -46);
        float dn = (1 - gp) * 8;
        for (int s = -1; s <= 1; s += 2) { box(r, PANEL, GREY, s * 6.5f - 0.5f, 6 + dn, -6, s * 6.5f + 0.5f, 12, -5); wheel(r, s * 7, 3.6f + dn, -5.5f, 3.6f, 2.4f, spin); }
        box(r, PANEL, GREY, -0.5f, 6 + dn, 34, 0.5f, 12, 35); wheel(r, 0, 3f + dn, 34.5f, 3f, 2f, spin);
    }

    // ------------------------------------------------------------------------------------------------ airliner (about 170 px long)
    static void liner(CivilPlane v, RenderCtx r, float pt) {
        Mesh m = AirMesh.get("air_plane_liner");
        if (m != null) { linerMesh(v, r, pt, m); return; }
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        float power = v.power();
        cyl(r, PANEL, WHITE, 2, 0, 17, -4, 9.5f, 140, 14);
        cone(r, PANEL, WHITE, 2, 0, 17, 78, 9.5f, 4.5f, 18, 14);
        cone(r, PANEL, GREY, 2, 0, 19, -88, 2.5f, 9.5f, 20, 12);
        boxM(r, PANEL, BLUE, 9.4f, 14, -70, 9.9f, 15.4f, 66);                       // cheat line
        boxM(r, PANEL, BLUE, 9.3f, 12, -72, 9.8f, 13.4f, 66);
        box(r, GLASS, WIN, -6, 21, 78, 6, 25, 84);                                  // windscreen
        for (int i = 0; i < 16; i++) boxM(r, GLASS, WIN, 9.5f, 18.5f, -62 + i * 7.4f, 9.9f, 21.5f, -59 + i * 7.4f);
        boxM(r, GLASS, WIN, 9.5f, 17, 70, 9.9f, 21, 74);                            // cockpit side windows
        for (int i = 0; i < 6; i++) {                                               // swept wing
            float x0 = 8 + i * 11, zf = 22 - i * 10, zb = -12 - i * 8;
            boxM(r, PANEL, GREY, x0, 12.5f, zb, x0 + 11.5f, 14.7f, zf);
        }
        boxM(r, PANEL, BLUE, 73, 14, -64, 74.6f, 22, -52);                           // winglets
        for (int s = -1; s <= 1; s += 2) {
            boxM(r, PANEL, GREY, 26, 10, 4, 27, 14, 16);
            cyl(r, PANEL, GREY, 2, s * 26.5f, 8, 14, 6.4f, 26, 12);
            cyl(r, DARK, BLACK, 2, s * 26.5f, 8, 27.3f, 5, 1, 12);
            if (power > 0.15f) cyl(r, FLAME, 0xFFFFB060, 2, s * 26.5f, 8, -1.5f, 3.4f, 2 + power * 6, 8);
        }
        box(r, PANEL, BLUE, -1.6f, 25, -92, 1.6f, 40, -66);                         // fin
        box(r, PANEL, BLUE, -1.6f, 40, -92, 1.6f, 56, -80);
        for (int i = 0; i < 3; i++) { float x0 = 3 + i * 9; boxM(r, PANEL, GREY, x0, 21, -92 + i * 3, x0 + 9.5f, 22.8f, -78 + i * 3); }
        float dn = (1 - gp) * 10;
        for (int s = -1; s <= 1; s += 2) {                                          // main gear: two wheels per leg
            box(r, PANEL, GREY, s * 12f - 0.8f, 7 + dn, -6, s * 12f + 0.8f, 14, -4.4f);
            wheel(r, s * 12, 3.8f + dn, -8.5f, 3.8f, 2.4f, spin); wheel(r, s * 12, 3.8f + dn, -1.8f, 3.8f, 2.4f, spin);
        }
        box(r, PANEL, GREY, -0.6f, 7 + dn, 62, 0.6f, 14, 63.4f); wheel(r, -1.8f, 3.4f + dn, 63, 3.4f, 2f, spin); wheel(r, 1.8f, 3.4f + dn, 63, 3.4f, 2f, spin);
    }

    // ------------------------------------------------------------------------------------------------ mesh drawings (tools/mesh/aircraft.py)
    /** Body, livery, flaps (down with the wheels), ailerons, elevators and rudder; hinge lines run from (x0, y0, z0) to (x1, y1, z1). */
    private static void airframe(CivilPlane v, RenderCtx r, Mesh m, boolean far, float gp, int livery, float[] flap, float[] ail, float ey, float ez, float ry, float rz, float rl) {
        float elev = Mth.clamp((v.xRotO - v.getXRot()) * 0.8f, -14, 14), roll = Mth.clamp(v.tailRoll * 0.4f, -12, 12), rud = Mth.clamp((v.yRotO - v.getYRot()) * 2f, -16, 16);
        AirMesh.part(r, m, far, "body");
        AirMesh.part(r, m, far, "mark", livery, false);
        for (int s = -1; s <= 1; s += 2) {
            AirMesh.surface(r, m, far, "flap_l", "flap_r", s, -gp * 14, flap[0], flap[1], flap[2], flap[3], flap[4], flap[5]);
            AirMesh.surface(r, m, far, "ail_l", "ail_r", s, -roll * s, ail[0], ail[1], ail[2], ail[3], ail[4], ail[5]);
            AirMesh.turn(r, m, far, s > 0 ? "elev_l" : "elev_r", elev, 0, ey, ez, 1, 0, 0);
        }
        r.push().translate(0, ry, rz).rotate(0, -rl, 0, 0, 0).rotate(1, rud, 0, 0, 0).rotate(0, rl, 0, 0, 0).translate(0, -ry, -rz);   // rl = lean of the rudder hinge
        AirMesh.part(r, m, far, "rud", livery, false);
        r.pop();
    }
    private static void fans(CivilPlane v, RenderCtx r, float pt, Mesh m, boolean far, float x, float y, float z) {
        float turn = v.power() > 0.02f ? (v.tickCount % 360 + pt) * (20 + v.power() * 50) : 0;
        AirMesh.part(r, m, far, "burn", v.power() > 0.15f ? 0xFFFFA050 : 0xFF2A2420, v.power() > 0.15f);
        for (int s = -1; s <= 1; s += 2) { r.push().translate(x * s, y, z).rotate(2, turn, 0, 0, 0); AirMesh.part(r, m, far, "fan"); r.pop(); }
    }
    private static final float[] F_S = {7.2f, 25.1f, -1.25f, 24, 25.5f, -1.2f}, A_S = {24.3f, 25.5f, -1.2f, 42.8f, 25.9f, -0.6f},
            F_B = {8.2f, 9.9f, -7.6f, 25, 11, -14.4f}, A_B = {25.3f, 11, -14.6f, 42.8f, 12.2f, -29.4f},
            F_L = {10.3f, 10.9f, -8.2f, 44, 14.2f, -20.6f}, A_L = {44.4f, 14.2f, -20.9f, 68.6f, 16.5f, -42};

    private static void smallMesh(CivilPlane v, RenderCtx r, float pt, Mesh m) {
        boolean far = AirMesh.far(v, v.cullRadius());
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        airframe(v, r, m, far, gp, RED, F_S, A_S, 17.4f, -32, 18, -30.3f, 28);
        r.push().translate(0, 13, 32.5f).rotate(2, v.power() > 0.05f ? (v.tickCount % 360 + pt) * 90f + spin : spin, 0, 0, 0);
        AirMesh.part(r, m, far, "prop");
        r.pop();
        r.push().translate(0, (1 - gp) * 6, 0);
        for (int s = -1; s <= 1; s += 2) { AirMesh.part(r, m, far, s > 0 ? "gear_l" : "gear_r"); AirMesh.wheel(r, far, 8.4f * s, 3.2f, 6.5f, 3.2f, spin); }
        AirMesh.part(r, m, far, "nose_gear"); AirMesh.wheel(r, far, 0, 2.6f, 20.5f, 2.6f, spin);
        r.pop();
        AirMesh.nav(r, v, v.tickCount + pt, 46.2f, 26, 4, 34.4f, -36);
        AirMesh.part(r, m, far, "glass");
        if (v.power() > 0.3f) { r.sprite(GLASS).tint(0x3020242C).cylinder(2, 0, 13, 32.6f, 10.4f, 0.2f, 20); r.noTint(); }
    }

    private static void bizMesh(CivilPlane v, RenderCtx r, float pt, Mesh m) {
        boolean far = AirMesh.far(v, v.cullRadius());
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        airframe(v, r, m, far, gp, BLUE, F_B, A_B, 45.3f, -58, 21, -48.6f, 18);
        fans(v, r, pt, m, far, 14.6f, 18.4f, -24.2f);
        if (gp > 0.02f) {
            for (int s = -1; s <= 1; s += 2) {
                r.push().rotate(2, -s * (1 - gp) * 88, 6.6f * s, 10.4f, 0);
                AirMesh.part(r, m, far, s > 0 ? "gear_l" : "gear_r"); AirMesh.wheel(r, far, 7.8f * s, 3.6f, -5.5f, 3.6f, spin);
                r.pop();
            }
            r.push().rotate(0, -(1 - gp) * 90, 0, 9, 34.5f);
            AirMesh.part(r, m, far, "nose_gear"); AirMesh.wheel(r, far, 0, 3, 34.5f, 3, spin);
            r.pop();
        }
        AirMesh.nav(r, v, v.tickCount + pt, 46.4f, 12.6f, -25.6f, 22.6f, -10);
    }

    private static void linerMesh(CivilPlane v, RenderCtx r, float pt, Mesh m) {
        boolean far = AirMesh.far(v, v.cullRadius());
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        airframe(v, r, m, far, gp, BLUE, F_L, A_L, 24.4f, -92, 25.4f, -83, 24);
        fans(v, r, pt, m, far, 26.5f, 7.6f, 23.6f);
        if (gp > 0.02f) {
            for (int s = -1; s <= 1; s += 2) {
                r.push().rotate(2, -s * (1 - gp) * 88, 12 * s, 12.4f, 0);
                AirMesh.part(r, m, far, s > 0 ? "gear_l" : "gear_r");
                for (int i = 0; i < 4; i++) AirMesh.wheel(r, far, (i < 2 ? 10.2f : 13.8f) * s, 3.8f, i % 2 == 0 ? -8.5f : -1.8f, 3.8f, spin);
                r.pop();
            }
            r.push().rotate(0, -(1 - gp) * 90, 0, 9, 63);
            AirMesh.part(r, m, far, "nose_gear"); AirMesh.wheel(r, far, -1.8f, 3.4f, 63, 3.4f, spin); AirMesh.wheel(r, far, 1.8f, 3.4f, 63, 3.4f, spin);
            r.pop();
        }
        AirMesh.nav(r, v, v.tickCount + pt, 74.6f, 17.2f, -39, 26.6f, -4);
    }
}
