/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval.inside;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.indcomplex.client.graphics.PackDraw;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.people.PeopleClient;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.inside.Inside;
import net.indcomplex.naval.inside.InsideAir;
import net.indcomplex.naval.inside.InsidePlan;
import net.indcomplex.naval.inside.InsideSolids;
import net.indcomplex.people.People;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public final class InsideDraw {
    private InsideDraw() {}
    private static final int BLUE = 0xFFA8BEFF, RED = 0xFFFF7A6A;
    private static final double NEAR = 48;

    public static void draw(ShipBase s, RenderCtx r, float pt) {
        Inside in = s.inside();
        if (in == null) return;
        InsideSolids g = in.solids();
        if (g == null || s.sinking()) return;
        InsidePlan p = g.plan;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = InsideSight.local(s, mc.gameRenderer.getMainCamera().getPosition(), pt);
        double half = s.insideLength() / 2;
        if (Math.abs(cam.z) > half + NEAR || Math.abs(cam.x) > 10 + NEAR || cam.y > s.insideHeight() + NEAR) return;
        int[] steps = new int[p.rooms.size()];
        int here = InsideSight.look(s, p, cam, pt, steps);
        Mesh m = Meshes.get(p.mesh), dm = Meshes.get("navy_doors");
        long day = mc.level.getDayTime() % 24000;
        boolean night = day > 13000 && day < 23000, alarm = s.burning();
        for (InsidePlan.Room o : p.rooms) {
            if (steps[o.index] == 0) continue;
            int tint = tint(o.kind, night, alarm);
            RenderCtx c = new RenderCtx(r.pose, r.buffers(), light(s, p, o, r.light(), night, alarm));
            if (m == null) { boxes(g, o, c, tint); continue; }
            c.push().scale(2);
            MeshDraw.part(c, m, false, "room_" + o.id, tint, false);
            MeshDraw.part(c, m, false, "room_" + o.id + "_glow", 0xFFFFFFFF, true);
            for (int i = 0; i < 12; i++) MeshDraw.part(c, m, false, "chair_" + o.id + "_" + i, tint, false);
            c.pop();
        }
        for (InsidePlan.Ladder l : p.ladders) if (steps[l.a()] != 0 || l.b() >= 0 && steps[l.b()] != 0) ladder(new RenderCtx(r.pose, r.buffers(), LightTexture.pack(12, 0)), dm, l);
        for (InsidePlan.Door d : p.closing) {
            boolean a = steps[d.a()] != 0, b = d.b() >= 0 ? steps[d.b()] != 0 : InsideSight.dist(d.hole(), cam) < 32;
            if (!a && !b || InsideSight.dist(d.hole(), cam) > 32) continue;
            boolean out = d.b() < 0 && here < 0;
            InsidePlan.Room o = p.rooms.get(!a && d.b() >= 0 ? d.b() : d.a());
            door(new RenderCtx(r.pose, r.buffers(), out ? r.light() : light(s, p, o, r.light(), night, alarm)), dm, p, d, Mth.lerp(pt, in.swingO[d.bit()], in.swing[d.bit()]), out ? 0xFFFFFFFF : tint(o.kind, night, alarm));
        }
        if (s instanceof FleetShip fs) crew(fs, r, p, g, steps);
        // Skip translucent glass panes on bridge/wing rooms: shader packs (Iris/Photon) render entityTranslucentCull on LOCATION_BLOCKS opaque, blocking the view out the bridge windows.
        if (m != null) for (InsidePlan.Room o : p.rooms) if (steps[o.index] != 0 && !o.kind.equals("bridge") && !o.kind.equals("wing")) {
            RenderCtx c = new RenderCtx(r.pose, r.buffers(), light(s, p, o, r.light(), night, alarm));
            c.push().scale(2);
            MeshDraw.part(c, m, false, "room_" + o.id + "_clear", 0xFFFFFFFF, false);
            c.pop();
        }
        // When looking down an open surfaced submarine hatch from exterior deck, mask out the ocean water plane inside the hatch opening.
        if (here < 0 && !PackDraw.shadowPass() && s instanceof FleetShip fs && fs.cls().isSub() && !fs.submerged()) {
            VertexConsumer mask = null;
            PoseStack.Pose pose = r.pose.last();
            for (InsidePlan.Door d : p.closing) {
                if (!d.type().equals("hatch") || d.b() >= 0 || !InsideSight.ajar(s, d)) continue;
                float[] h = d.hole();
                float y = h[4] - 0.02f;
                if (mask == null) mask = r.buffers().getBuffer(RenderType.waterMask());
                mask.addVertex(pose, h[0], y, h[5]);
                mask.addVertex(pose, h[3], y, h[5]);
                mask.addVertex(pose, h[3], y, h[2]);
                mask.addVertex(pose, h[0], y, h[2]);
            }
        }
        // 2D HUD prompt is drawn via hudPrompt() in NavalClient so Iris/Photon shaders never draw an opaque black bar across doors
    }

    private static int tint(String kind, boolean night, boolean alarm) {
        if (alarm && (kind.equals("passage") || kind.equals("lobby") || kind.equals("bridge") || kind.equals("wing"))) return RED;
        return switch (kind) { case "cic", "radio" -> BLUE; case "bridge", "wing" -> night ? RED : 0xFFFFFFFF; default -> 0xFFFFFFFF; };
    }
    private static int light(ShipBase s, InsidePlan p, InsidePlan.Room o, int outside, boolean night, boolean alarm) {
        int l = InsideAir.light(o.kind);
        if (o.kind.equals("bridge") || o.kind.equals("wing")) l = night || alarm ? 5 : l; else if (alarm && (o.kind.equals("passage") || o.kind.equals("lobby"))) l = 8;
        if (o.kind.equals("hangar") || o.kind.equals("boat")) for (InsidePlan.Door d : p.doors) if (d.a() == o.index && d.type().equals("big") && s.inside().open(d)) return LightTexture.pack(Math.max(l, LightTexture.block(outside)), LightTexture.sky(outside));
        return LightTexture.pack(l, 0);
    }

    /** Without the mesh: walls and furniture as plain boxes. */
    private static void boxes(InsideSolids g, InsidePlan.Room o, RenderCtx c, int tint) {
        c.sprite("paint_white").tint(0xFFD9DEE0 & tint);
        for (float[] b : g.walls.get(o.index)) c.box(b[0] * 16, b[1] * 16, b[2] * 16, b[3] * 16, b[4] * 16, b[5] * 16);
        c.sprite("steel_bare");
        for (float[] b : o.platforms) c.box(b[0] * 16, b[1] * 16, b[2] * 16, b[3] * 16, b[4] * 16, b[5] * 16);
        for (InsidePlan.Fit f : o.fits) {
            if (f.name().equals("helicopter") || f.name().equals("boat")) continue;
            float[] b = f.box();
            c.sprite("paint_white").tint(0xFF000000 | 0x606060 + (f.name().hashCode() & 0x5F5F5F)).box(b[0] * 16, b[1] * 16, b[2] * 16, b[3] * 16, b[4] * 16, b[5] * 16);
        }
        c.glow(true).sprite("paint_white").noTint();
        for (float[] l : o.lamps) c.box(l[0] * 16 - 6, l[1] * 16 - 1, l[2] * 16 - 2, l[0] * 16 + 6, l[1] * 16, l[2] * 16 + 2);
        c.glow(false);
    }

    /** Doors in blocks, origin at the hinge edge. The wheel turns first, then the leaf swings. t = 0 shut .. 1 open. */
    private static void door(RenderCtx c, Mesh m, InsidePlan p, InsidePlan.Door d, float t, int tint) {
        float[] h = d.hole();
        boolean wt = d.watertight();
        float turn = wt ? Math.min(1, t / 0.3f) : 1, swing = wt ? Math.max(0, (t - 0.3f) / 0.7f) : t;
        swing = swing * swing * (3 - 2 * swing) * 100;
        c.push();
        if (d.type().equals("hatch")) {
            c.pose.translate(d.at()[0], h[4], (h[2] + h[5]) / 2);
            if (d.hinge() < 0) c.pose.mulPose(Axis.YP.rotationDegrees(180));
            c.pose.translate(0, 0, 0.45f);
            if (m != null) { c.push().scale(2); MeshDraw.part(c, m, false, "hatch_ring", tint, false); c.pop(); }
            c.pose.translate(0, 0.12f, 0);
            c.pose.mulPose(Axis.XP.rotationDegrees(swing));
            c.pose.translate(0, -0.12f, 0);
            if (m != null) { c.scale(2); MeshDraw.part(c, m, false, "hatch_lid", tint, false); }
            else c.sprite("steel_bare").tint(0xFF7A838A).box(-d.w() * 8, 1.8f, -(h[5] - h[2]) * 16, d.w() * 8, 2.8f, 0.5f);
            c.pop();
            return;
        }
        int s = d.swing() == d.a() ? -d.side() : d.side();
        float cx = 0, cz = 0, ox = 0, oz = 0;
        if (d.alongX()) { c.pose.translate((h[0] + h[3]) / 2, h[1], d.hinge() < 0 ? h[2] : h[5]); cz = -Math.signum(d.hinge()); ox = s; }
        else { c.pose.translate(d.hinge() < 0 ? h[0] : h[3], h[1], (h[2] + h[5]) / 2); cx = -Math.signum(d.hinge()); oz = s; }
        String kind = wt ? "wt_" : "joiner_";
        if (m != null) { c.push(); c.pose.mulPose(Axis.YP.rotation((float) Mth.atan2(-cz, cx))); c.scale(2 * d.w() / 0.85f, 2, 2); MeshDraw.part(c, m, false, kind + "frame", tint, false); c.pop(); }
        double a = swing * Mth.DEG_TO_RAD, dx = cx * Math.cos(a) + ox * Math.sin(a), dz = cz * Math.cos(a) + oz * Math.sin(a);
        c.pose.translate(ox * 0.06, 0, oz * 0.06);   // the leaf hangs a little on the side it swings to
        c.pose.mulPose(Axis.YP.rotation((float) Mth.atan2(-dz, dx)));
        if (m != null) {
            c.push().scale(2 * d.w() / 0.85f, 2, 2); MeshDraw.part(c, m, false, kind + "leaf", tint, false); c.pop();
            if (wt) { c.pose.translate(d.w() / 2 + 0.005, 0.95, 0); c.pose.mulPose(Axis.ZP.rotationDegrees(turn * 270)); c.scale(2); MeshDraw.part(c, m, false, "wt_wheel", tint, false); }
        } else {
            float w = d.w() * 16, y = (h[4] - h[1]) * 16;
            c.sprite("paint_white").tint(wt ? 0xFF9AA5AC : 0xFFC8BFA8).box(0.3f, 0, -0.7f, w - 0.3f, y, 0.7f);
            if (wt) { c.pose.translate(d.w() / 2, 0.95, 0); c.pose.mulPose(Axis.ZP.rotationDegrees(turn * 270)); c.sprite("steel_bare").noTint().box(-3, -0.4f, -1.8f, 3, 0.4f, 1.8f).box(-0.4f, -3, -1.8f, 0.4f, 3, 1.8f); }
            else c.sprite("steel_bare").noTint().box(w - 3, 14.5f, -1.4f, w - 1.2f, 15.5f, 1.4f);
        }
        c.pop();
    }

    private static void ladder(RenderCtx c, Mesh m, InsidePlan.Ladder l) {
        float dy = l.y1() - l.y0(), dz = l.z1() - l.z0();
        if (!l.hatch() && m != null) {
            c.push();
            c.pose.translate(l.x(), l.y0(), l.z0());
            if (dz < 0) c.pose.mulPose(Axis.YP.rotationDegrees(180));
            c.scale(2 * l.w() / 0.85f, 2 * dy, 2 * Math.abs(dz));
            MeshDraw.part(c, m, false, Math.abs(dy) < 1.2f ? "ladder_steps" : "ladder_steep", 0xFFFFFFFF, false);
            c.pop();
            return;
        }
        c.sprite("steel_bare").tint(0xFF8E979C);
        float w = l.w() * 8;
        if (l.hatch()) {
            float z = (l.dir() < 0 ? l.well()[3] - 0.08f : l.well()[1] + 0.08f) * 16, x = l.x() * 16;
            for (int k = -1; k <= 1; k += 2) c.box(x + k * 5 - 0.6f, l.y0() * 16, z - 0.6f, x + k * 5 + 0.6f, l.y1() * 16, z + 0.6f);
            for (float y = l.y0() * 16 + 4; y < l.y1() * 16 - 2; y += 5) c.box(x - 5, y, z - 0.4f, x + 5, y + 0.8f, z + 0.4f);
            return;
        }
        int n = Math.max(2, Math.round(dy / 0.23f));
        for (int i = 1; i <= n; i++) {
            float y = (l.y0() + dy * i / n) * 16, z = (l.z0() + dz * (i - 0.5f) / n) * 16;
            c.box(l.x() * 16 - w, y - 0.8f, z - 1.8f, l.x() * 16 + w, y, z + 1.8f);
        }
    }

    // ---------------------------------------------------------------- the crew at their places
    private static PlayerModel<LivingEntity> body;
    private static final String[] USE = {"helm", "combat", "radar", "engine", "pilot", "med", "flightops"};
    private static final String[] OUTFIT = {"navy_officer", "navy_cic", "navy_radar", "navy_engineer", "navy_pilot", "navy_medic", "navy_flightops"};
    private static void crew(FleetShip s, RenderCtx r, InsidePlan p, InsideSolids g, int[] steps) {
        int bits = s.crewVis();
        if (bits == 0) bits = (int) (s.inDoors() >>> InsidePlan.CREW) & 15;
        if (bits == 0) return;
        for (int i = 0; i < USE.length; i++) {
            float[] at = (bits >> i & 1) == 0 ? null : g.crewPlace(USE[i], i);
            if (at == null || steps[(int) at[4]] == 0) continue;
            if (body == null) body = new PlayerModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
            float t = (s.tickCount + i * 37) * 0.05f;
            body.young = false;
            body.head.xRot = 0.25f + Mth.sin(t * 0.7f) * 0.05f; body.head.yRot = Mth.sin(t * 0.31f) * 0.35f;
            body.rightArm.xRot = -0.9f + Mth.sin(t) * 0.05f; body.leftArm.xRot = -0.75f + Mth.cos(t * 0.8f) * 0.05f; body.rightArm.yRot = -0.15f; body.leftArm.yRot = 0.15f;
            body.leftPants.copyFrom(body.leftLeg); body.rightPants.copyFrom(body.rightLeg); body.leftSleeve.copyFrom(body.leftArm); body.rightSleeve.copyFrom(body.rightArm); body.jacket.copyFrom(body.body); body.hat.copyFrom(body.head);
            UUID who = new UUID(s.getUUID().getMostSignificantBits(), i * 7919L + 3);
            String[] k = People.pick(who, "spawn", "civilian");
            r.push();
            r.pose.translate(at[0], at[1], at[2]);
            r.pose.mulPose(Axis.YP.rotationDegrees(180 - at[3]));
            r.pose.scale(-0.9375f, -0.9375f, 0.9375f);
            r.pose.translate(0, -1.501f, 0);
            body.renderToBuffer(r.pose, r.buffers().getBuffer(RenderType.entityCutoutNoCull(PeopleClient.get(k[0], k[1], OUTFIT[i]))), LightTexture.pack(InsideAir.light(p.rooms.get((int) at[4]).kind), 0), OverlayTexture.NO_OVERLAY);
            r.pop();
        }
    }

    /** Crisp 2D HUD prompt right below the crosshair for ship doors, hatches, and stations (shader-safe, never draws a black 3D bar). */
    public static void hudPrompt(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.isPassenger() || mc.options.hideGui || mc.screen != null) return;
        for (ShipBase s : mc.level.getEntitiesOfClass(ShipBase.class, mc.player.getBoundingBox().inflate(120))) {
            Inside in = s.inside();
            if (in == null || s.sinking()) continue;
            InsidePlan p = in.plan();
            if (p == null) continue;
            int at = in.looks(mc.player);
            if (at == Inside.PASS || at == Inside.NOTHING) continue;
            String label;
            if (at <= Inside.STATION) {
                InsidePlan.Station q = p.stations.get(Inside.STATION - at);
                label = "[RMB] " + net.indcomplex.naval.inside.InsideStations.label(s, q.use());
            } else if (at <= Inside.DOOR) {
                int bit = Inside.DOOR - at;
                if (bit < 0 || bit >= p.closing.length) continue;
                InsidePlan.Door d = p.closing[bit];
                String action = in.open(d) ? "Close" : "Open";
                int curRoom = in.roomOf(mc.player);
                int other = d.a() == curRoom ? d.b() : d.a();
                String dest = other >= 0 && other < p.rooms.size() ? p.rooms.get(other).name : "Deck";
                label = "[RMB] " + action + " — " + dest;
            } else {
                continue;
            }
            int tw = mc.font.width(label);
            int x = (g.guiWidth() - tw) / 2;
            int y = g.guiHeight() / 2 + 16;
            g.fill(x - 5, y - 3, x + tw + 5, y + 11, 0xB8101620);
            g.renderOutline(x - 5, y - 3, tw + 10, 14, 0x8094A3B8);
            g.drawString(mc.font, label, x, y, 0xFFF8FAFC, true);
            return;
        }
    }
}
