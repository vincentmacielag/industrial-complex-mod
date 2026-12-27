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

/** Faceted low-observable jet: flat panels, chined nose, canted twin tails, serrated edges, internal weapons bay. */
final class StealthModel {
    private StealthModel() {}
    private static final int W = 0xFFFFFFFF;
    private static final int SKIN = 0xFF4A4F58, SKIN2 = 0xFF3A3E46, EDGE = 0xFF2A2D33;

    private static void mesh(StealthJet v, RenderCtx r, float pt, Mesh m) {
        boolean far = AirMesh.far(v, v.cullRadius());
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle), bay = Mth.lerp(pt, v.prevDoorProg, v.doorProg);
        float power = v.power(), time = v.tickCount + pt;
        float elev = Mth.clamp((v.xRotO - v.getXRot()) * 0.8f, -14, 14), ail = Mth.clamp(v.tailRoll * 0.5f, -14, 14), rud = Mth.clamp((v.yRotO - v.getYRot()) * 2f, -16, 16);
        int accent = mk(v, 0xFF6E7684);
        AirMesh.part(r, m, far, "body");
        AirMesh.part(r, m, far, "mark", accent, false);
        AirMesh.strips(r, m, far, v);
        AirMesh.part(r, m, far, "burn", AirMesh.burn(power, v.burnerVis(pt)), power > 0.05f);
        for (int s = -1; s <= 1; s += 2) {
            AirMesh.surface(r, m, far, "flap_l", "flap_r", s, -ail * s * 0.5f - elev * 0.4f - gp * 12, 13.3f, 11.5f, -12.7f, 26, 11.3f, -13.9f);
            AirMesh.surface(r, m, far, "ail_l", "ail_r", s, -ail * s * 0.8f, 26.4f, 11.3f, -13.9f, 40.8f, 11.05f, -15.4f);
            AirMesh.turn(r, m, far, s > 0 ? "stab_l" : "stab_r", elev - ail * s * 0.3f, 0, 11.6f, -40, 1, 0, 0);
            AirMesh.turn(r, m, far, s > 0 ? "rud_l" : "rud_r", rud, 8.2f * s, 16.4f, -31, 10.4f * s, 20.1f, -6.1f);
            AirMesh.flame(r, 4.6f * s, 11.8f, -46.8f, 2.1f, power, v.burnerVis(pt), time);
            if (gp > 0.02f) {
                r.push().rotate(2, -s * (1 - gp) * 88, 9 * s, 6, -4);
                AirMesh.part(r, m, far, s > 0 ? "gear_l" : "gear_r");
                AirMesh.wheel(r, far, 9.5f * s, 3.4f, -4.4f, 3.4f, spin);
                r.pop();
            }
            AirMesh.turn(r, m, far, s > 0 ? "bay_l" : "bay_r", s * bay * 86, 4.2f * s, 5.9f, 0, 0, 0, 1);
        }
        if (gp > 0.02f) {
            r.push().rotate(0, (1 - gp) * 90, 0, 8, 40);
            AirMesh.part(r, m, far, "nose_gear");
            AirMesh.wheel(r, far, 0, 2.6f, 40, 2.6f, spin);
            r.pop();
        }
        if (bay > 0.02f) for (int i = 0; i < Math.min(4, v.missiles()); i++) {
            r.push().translate((i % 2 == 0 ? -1 : 1) * 2.1f, 8.6f - bay * 3.4f, i < 2 ? -8 : 2);
            missileMini(r);
            r.pop();
        }
        AirMesh.nav(r, v, time, 43.6f, 11, -9, 19, -20);
        markNumber(r, v, 12.9f, 13.6f, 20, 0.7f);
        AirMesh.part(r, m, far, "glass");
    }

    static void render(StealthJet v, RenderCtx r, float pt) {
        String fid = v.modelId().isEmpty() ? null : v.modelId();
        if (fid == null) for (String tag : v.getTags()) if (tag.startsWith("indc_air:")) { fid = tag.substring(9); break; }
        if (fid == null) fid = net.indcomplex.factions.Sides.bloc(v.faction()) < 0 ? "jet_stealth_e" : "stealth_jet";
        boolean far = AirMesh.far(v, v.cullRadius());
        float gp0 = Mth.lerp(pt, v.prevGearProg, v.gearProg), spin0 = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle), bay0 = Mth.lerp(pt, v.prevDoorProg, v.doorProg);
        float power0 = v.power(), time0 = v.tickCount + pt;
        float elev0 = Mth.clamp((v.xRotO - v.getXRot()) * 0.8f, -14, 14), ail0 = Mth.clamp(v.tailRoll * 0.5f, -14, 14), rud0 = Mth.clamp((v.yRotO - v.getYRot()) * 2f, -16, 16);
        int accent = mk(v, 0);
        var pose = new net.indcomplex.client.aircombat.FleetModels.Pose(gp0, bay0, 0f, elev0, ail0, rud0, spin0, (time0 * 28f) % 360f, power0, v.missiles(), v.flag(VehicleBase.F_ENGINE));
        r.push().scale(1f / v.modelScale());
        boolean drew = net.indcomplex.client.aircombat.FleetModels.draw(r, fid, far, pose, accent);
        if (drew) {
            var craft = net.indcomplex.client.aircombat.FleetPoints.ALL.get(fid);
            if (craft != null && power0 > 0.05f) for (var p : craft.points()) if ("nozzle".equals(p.kind()))
                AirMesh.flame(r, p.ax(), p.ay(), p.az(), p.r() * 0.55f, power0, v.burnerVis(pt), time0);
            r.pop();
            return;
        }
        r.pop();
        Mesh m = AirMesh.get("air_stealth");
        if (m != null) { mesh(v, r, pt, m); return; }
        float gp = Mth.lerp(pt, v.prevGearProg, v.gearProg);
        float spin = Mth.lerp(pt, v.prevRotorAngle, v.rotorAngle);
        float bay = Mth.lerp(pt, v.prevDoorProg, v.doorProg);
        float power = v.power(); boolean ab = v.afterburner();
        float time = v.tickCount + pt;
        float elev = Mth.clamp((v.xRotO - v.getXRot()) * 0.8f, -14, 14);
        float ail = Mth.clamp(v.tailRoll * 0.5f, -14, 14);
        // ---- faceted fuselage: flat top deck, wide flat belly, chined sides
        Prof hw = t -> t < 0.3f ? lerp(0.6f, 8.5f, (float) Math.pow(t / 0.3f, 0.8f)) : t < 0.8f ? 9.5f : lerp(9.5f, 7f, (t - 0.8f) / 0.2f);
        Prof top = t -> t < 0.3f ? lerp(13.4f, 17f, t / 0.3f) : t < 0.55f ? 18.5f : lerp(18.5f, 15f, (t - 0.55f) / 0.45f);
        Prof bot = t -> t < 0.3f ? lerp(11.4f, 7f, t / 0.3f) : 6.5f;
        fuselage(r, PANEL, SKIN, -40, 52, 24, hw, top, bot, 4.2f);
        // chined nose cone (flattened blade)
        box(r, PANEL, SKIN2, -0.9f, 12.2f, 52, 0.9f, 13.6f, 62);
        r.push().rotate(0, 6, 0, 12.5f, 52); box(r, PANEL, EDGE, -0.5f, 12, 58, 0.5f, 13, 66); r.pop();
        // upper chine plates (flat facets)
        for (int s = -1; s <= 1; s += 2) {
            r.push().rotate(2, -s * 18, 0, 16, 10);
            box(r, PANEL, SKIN2, 4 * s, 16.4f, -30, 11 * s, 17.2f, 40);
            r.pop();
        }
        // canopy: flat-faceted dark tinted glass
        int gl = 0xFF1C2630;
        box(r, PANEL, EDGE, -4.4f, 18.4f, 4, 4.4f, 19.6f, 26);
        r.push().rotate(0, -22, 0, 19, 26); glass(r, gl, 2, -4.2f, 19, 26, 4.2f, 25, 27); r.pop();
        for (int s = -1; s <= 1; s += 2) { r.push().rotate(2, -s * 30, 0, 19, 10); glass(r, gl, 2, 3f * s, 19, 6, 4.6f * s, 25, 26); r.pop(); }
        glass(r, gl, 2, -2.6f, 24.2f, 8, 2.6f, 25.4f, 24);
        box(r, SEAT, W, -2.6f, 14, 10, 2.6f, 17, 18);
        // intakes: diamond DSI bumps + serrated lips
        for (int s = -1; s <= 1; s += 2) {
            r.push().rotate(2, -s * 8, 8 * s, 12, 20);
            box(r, PANEL, SKIN, 6.5f * s, 10, 14, 11.5f * s, 17, 36);
            r.pop();
            box(r, DARK, W, 7f * s, 9, 35.5f, 11f * s, 15.5f, 36.2f);
            for (int i = 0; i < 3; i++) box(r, PANEL, EDGE, (7 + i * 1.7f) * s, 8.6f, 35.2f, (7.9f + i * 1.7f) * s, 9.4f, 37.4f);
        }
        // ---- wings: swept trapezoid built from flat slabs, sawtooth trailing edge, elevons
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 9; i++) {
                float x0 = 7 + i * 4.3f, x1 = x0 + 4.4f;
                float le = 30 - (x0 - 7) * 1.35f, te = -22 + ((i % 2) * 2.6f) - (x0 - 7) * 0.12f;
                boolean tipOutboard = i >= 6;
                box(r, PANEL, tipOutboard ? SKIN2 : SKIN, x0 * s, 10.4f, te + 4f, x1 * s, 11.4f, le);
                // elevon (moves with aileron input)
                r.push().rotate(0, -ail * s * 0.8f + (i > 3 ? 0 : -elev * 0.5f), 0, 10.9f, te + 4f);
                box(r, PANEL, EDGE, x0 * s, 10.5f, te, x1 * s, 11.2f, te + 4f);
                r.pop();
            }
            lamp(r, s > 0 ? 0xFFFF3030 : 0xFF30FF50, 44 * s, 10.5f, -4, 45 * s, 11.3f, -3);
            // canted twin tails (outward ~28 deg), with moving rudders
            r.push().rotate(2, -s * 28, 7 * s, 18, 0);
            for (int j = 0; j < 7; j++) {
                float y0 = 18 + j * 3.4f;
                box(r, PANEL, SKIN, 6.6f * s, y0, -40 + j * 1.4f, 7.8f * s, y0 + 3.4f, -18 + j * 1.0f - (j > 4 ? 3 : 0));
            }
            r.pop();
            // all-moving tailplane tips
            r.push().rotate(0, elev, 0, 12, -34);
            box(r, PANEL, SKIN2, 8 * s, 11.4f, -42, 18 * s, 12.2f, -30);
            r.pop();
            // exhaust: rectangular nozzle with sawtooth lip
            float nx = 4.8f * s;
            box(r, STEEL, 0xFF30343A, nx - 3, 9, -44, nx + 3, 15, -40);
            for (int k = 0; k < 4; k++) box(r, STEEL, EDGE, nx - 3 + k * 1.6f, 9, -46, nx - 2 + k * 1.6f, 15, -44);
            lamp(r, AirMesh.burn(power, v.burnerVis(pt)), nx - 2.4f, 9.6f, -44.2f, nx + 2.4f, 14.4f, -43.6f);
            AirMesh.flame(r, nx, 12, -46f, 3.0f, power, v.burnerVis(pt), time);
            // main gear
            r.push().rotate(2, -s * (1 - gp) * 88, 9 * s, 6, -4);
            box(r, STEEL, 0xFF9AA0A8, 8.2f * s, 3, -5f, 9.2f * s, 7, -3.8f);
            wheel(r, 9.4f * s, 3.4f, -4.4f, 3.4f, 2.4f, spin, 0, s, 0xFFB0B4BA);
            r.pop();
        }
        r.push().rotate(0, (1 - gp) * 90, 0, 8, 40);
        box(r, STEEL, 0xFF9AA0A8, -0.6f, 3, 39.4f, 0.6f, 8, 40.6f);
        wheel(r, 0, 2.6f, 40, 2.6f, 2.2f, spin, 0, 1, 0xFFB0B4BA);
        r.pop();
        // ---- internal weapons bay (belly): doors swing outward, 4 missiles on a rack visible when open
        box(r, DARK, W, -4, 6.2f, -14, 4, 7.4f, 8);
        int mm = v.missiles();
        for (int i = 0; i < 4; i++) {
            if (i >= mm) continue;
            float mx = (i % 2 == 0 ? -1 : 1) * (i < 2 ? 2.6f : 2.6f), mz = i < 2 ? -9 : 2;
            r.push().translate(mx, 8.4f - bay * 2.4f, mz);
            r.rotate(0, 90, 0, 0, 0).pop();
            r.push().translate(mx, 8.6f - bay * 2.8f, mz);
            missileMini(r);
            r.pop();
        }
        for (int s = -1; s <= 1; s += 2) {
            r.push().rotate(2, s * bay * 86, 3.6f * s, 6.2f, 0);
            box(r, PANEL, SKIN2, 3.6f * s, 5.4f, -14, 8.4f * s, 6.4f, 8);
            r.pop();
        }
        if (v.faction().isEmpty()) {} else markNumber(r, v, 8f, 20, -20, 1.1f);
    }

    private static void missileMini(RenderCtx r) { HeliModels.missileMini(r); }
}
