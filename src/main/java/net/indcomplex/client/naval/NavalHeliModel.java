/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.ShipHangar;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class NavalHeliModel {
    private NavalHeliModel() {}

    private static final class Elem {
        String id, part, group;
        int parent = -1;
        float[] at, axis, from;
        float yaw, lo, hi, rest, parked, folded;
        boolean hasParked, hasFolded, glass;
        float[][] keys;
    }

    private static final class Rig {
        final String mesh;
        final List<String> fixed = new ArrayList<>();
        final List<String> glass = new ArrayList<>();
        final List<Elem> rig = new ArrayList<>();
        Rig(String mesh) { this.mesh = mesh; }
    }

    private static Map<String, Rig> rigs;

    private static Rig rig(String meshName) {
        if (rigs == null) rigs = load();
        return rigs.get(meshName);
    }

    private static Map<String, Rig> load() {
        Map<String, Rig> map = new HashMap<>();
        try (var in = NavalHeliModel.class.getResourceAsStream("/assets/indcomplex/navy/navy_heli.json")) {
            if (in == null) return map;
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String key : root.keySet()) {
                JsonObject o = root.getAsJsonObject(key);
                Rig r = new Rig(key);
                if (o.has("fixed")) for (JsonElement e : o.getAsJsonArray("fixed")) r.fixed.add(e.getAsString());
                if (o.has("glass")) for (JsonElement e : o.getAsJsonArray("glass")) r.glass.add(e.getAsString());
                List<JsonObject> raw = new ArrayList<>();
                List<String> ids = new ArrayList<>();
                if (o.has("rig")) {
                    for (JsonElement e : o.getAsJsonArray("rig")) {
                        JsonObject ro = e.getAsJsonObject();
                        raw.add(ro);
                        ids.add(ro.get("id").getAsString());
                    }
                }
                for (int i = 0; i < raw.size(); i++) {
                    JsonObject ro = raw.get(i);
                    Elem el = new Elem();
                    el.id = ids.get(i);
                    el.part = ro.get("part").getAsString();
                    el.group = ro.has("group") ? ro.get("group").getAsString() : "";
                    el.at = ro.has("at") ? row(ro.get("at")) : new float[]{0, 0, 0};
                    el.axis = ro.has("axis") ? row(ro.get("axis")) : new float[]{0, 1, 0};
                    el.from = ro.has("from") ? row(ro.get("from")) : new float[]{0, 0, 0};
                    el.yaw = f(ro, "yaw");
                    el.lo = f(ro, "lo");
                    el.hi = f(ro, "hi");
                    el.rest = f(ro, "rest");
                    if (ro.has("parked")) { el.hasParked = true; el.parked = ro.get("parked").getAsFloat(); }
                    if (ro.has("folded")) { el.hasFolded = true; el.folded = ro.get("folded").getAsFloat(); }
                    el.glass = ro.has("glass") && ro.get("glass").getAsBoolean();
                    if (ro.has("keys")) el.keys = rows(ro.get("keys"));
                    if (ro.has("parent")) el.parent = ids.indexOf(ro.get("parent").getAsString());
                    r.rig.add(el);
                }
                map.put(key, r);
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    private static float f(JsonObject o, String k) { return o.has(k) ? o.get(k).getAsFloat() : 0f; }
    private static float[] row(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        float[] r = new float[a.size()];
        for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsFloat();
        return r;
    }
    private static float[][] rows(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        float[][] r = new float[a.size()][];
        for (int i = 0; i < r.length; i++) r[i] = row(a.get(i));
        return r;
    }

    /**
     * Draw a naval helicopter in block units (mesh unit is 16 px = 1 block, so no extra scale factor needed).
     * @param kindIdx   0 = West Petrel, 1 = Europe Skua, 2 = East Iron Tern
     * @param fold      0 = unfolded / flight ready, 1 = fully folded for hangar stowage
     * @param rotorDeg  main rotor spin angle (degrees)
     * @param doorOpen  0..1 sliding cabin door opening
     * @param ballYaw   nose sensor turret yaw (degrees)
     */
    public static void render(RenderCtx r, int kindIdx, float fold, float rotorDeg, float doorOpen, float ballYaw, boolean far, int tint) {
        String meshName = ShipHangar.HeliKind.byIndex(kindIdx).mesh;
        Mesh m = Meshes.get(meshName);
        Rig rig = rig(meshName);
        if (m == null || rig == null) {
            fallbackBox(r, tint);
            return;
        }
        fold = Mth.clamp(fold, 0f, 1f);
        // Staged fold animation: blades fold first (0..0.55), stabs (0.35..0.75), tail boom folds last (0.5..1.0)
        float fBlades = Mth.clamp(fold / 0.55f, 0f, 1f);
        float fStab = Mth.clamp((fold - 0.35f) / 0.40f, 0f, 1f);
        float fTail = Mth.clamp((fold - 0.50f) / 0.50f, 0f, 1f);

        for (String p : rig.fixed) MeshDraw.part(r, m, far, p, tint, false);
        if (!far) for (String p : rig.glass) MeshDraw.part(r, m, false, p, tint, false);

        int n = rig.rig.size();
        Matrix4f[] mats = new Matrix4f[n];
        for (int i = 0; i < n; i++) {
            Elem e = rig.rig.get(i);
            float val = value(e, fold, fBlades, fStab, fTail, rotorDeg, doorOpen, ballYaw);
            mats[i] = place(e, e.parent < 0 ? null : mats[e.parent], val);
            if (far && e.glass) continue;
            r.push();
            r.pose.mulPose(mats[i]);
            if (e.from[0] != 0 || e.from[1] != 0 || e.from[2] != 0) r.pose.translate(-e.from[0], -e.from[1], -e.from[2]);
            MeshDraw.part(r, m, far, e.part, tint, false);
            r.pop();
        }
    }

    private static float value(Elem e, float fold, float fBlades, float fStab, float fTail, float rotorDeg, float doorOpen, float ballYaw) {
        if ("fold_blades".equals(e.group)) return (e.hasFolded ? e.folded : e.hi) * fBlades;
        if ("fold_stab".equals(e.group)) return (e.hasFolded ? e.folded : e.hi) * fStab;
        if ("fold_tail".equals(e.group)) return (e.hasFolded ? e.folded : e.hi) * fTail;
        if ("door".equals(e.group)) return Mth.clamp(doorOpen, 0f, 1f);
        if ("rotor".equals(e.id)) return fold > 0.02f && e.hasParked ? e.parked : rotorDeg;
        if ("tailrotor".equals(e.id)) return fold > 0.02f && e.hasParked ? e.parked : (rotorDeg * 3.2f) % 360f;
        if ("ball".equals(e.id)) return Mth.clamp(ballYaw, e.lo, e.hi);
        return e.rest;
    }

    private static Matrix4f place(Elem e, Matrix4f parent, float v) {
        Matrix4f m = parent == null ? new Matrix4f() : new Matrix4f(parent);
        Vector3f ax = new Vector3f(e.axis[0], e.axis[1], e.axis[2]);
        if (ax.lengthSquared() < 1e-6f) ax.set(0, 1, 0);
        else ax.normalize();
        if (e.keys != null && e.keys.length > 0) {
            float[] a = e.keys[0], b = a;
            for (float[] k : e.keys) { b = k; if (k[0] >= v) break; a = k; }
            float t = b[0] > a[0] ? Mth.clamp((v - a[0]) / (b[0] - a[0]), 0f, 1f) : 0f;
            m.translate(Mth.lerp(t, a[1], b[1]), Mth.lerp(t, a[2], b[2]), Mth.lerp(t, a[3], b[3]))
                    .rotate(Mth.lerp(t, a[4], b[4]) * Mth.DEG_TO_RAD, ax);
        } else {
            m.translate(e.at[0], e.at[1], e.at[2]).rotateY(e.yaw * Mth.DEG_TO_RAD).rotate(v * Mth.DEG_TO_RAD, ax);
        }
        return m;
    }

    private static void fallbackBox(RenderCtx r, int tint) {
        r.sprite("paint_light").tint(tint).box(-16, 4, -40, 16, 28, 36).noTint();
    }
}
