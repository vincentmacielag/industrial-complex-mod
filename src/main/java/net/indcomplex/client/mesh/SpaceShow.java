/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.mesh;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.moon2.ShipModel;
import net.indcomplex.client.moonbase.RoverModel;
import net.indcomplex.client.space.render.VehicleModel;
import net.indcomplex.client.space.render.big.BigModel;
import net.indcomplex.client.space.render.big.TowerModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Test pictures only (autotest line "spaceshow MODEL X Y Z", "spaceshow clear"): one space model standing in the world. */
public final class SpaceShow {
    private SpaceShow() {}

    private static String model, name = "", parts = "*";
    private static float size = 1;
    private static Vec3 at;
    private static boolean hooked;
    private static MultiBufferSource.BufferSource buffers;

    public static void step(String arg) {
        String[] a = arg.trim().split("\\s+");
        model = a[0].equals("clear") ? null : a[0];
        if (model != null) at = new Vec3(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]));
        if (a.length > 5) { name = a[4]; parts = a[5]; size = a.length > 6 ? Float.parseFloat(a[6]) : 1; }
        if (!hooked) NeoForge.EVENT_BUS.addListener(SpaceShow::level);
        hooked = true;
    }

    private static void level(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || model == null || mc.level == null) return;
        if (buffers == null) buffers = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 20));
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        RenderCtx r = new RenderCtx(pose, buffers, LevelRenderer.getLightColor(mc.level, BlockPos.containing(at.add(0, 3, 0))));
        switch (model) {
            case "tower" -> TowerModel.draw(r, new TowerModel.State(8, 2, 420, 34, 128, 6, 0.2f));
            case "lander" -> ShipModel.lander(r);
            case "cargo" -> ShipModel.cargo(r, false, 0);
            case "station" -> ShipModel.station(r, 3, 0);
            case "rover" -> RoverModel.still(r);
            case "gun" -> gun(r);
            case "separation" -> {
                BigModel.draw(r, "anvil_booster", new BigModel.Art(0.6f, 1, 0, 0.5f, 2, -1));
                r.push().translate(0, BigModel.BOOSTER * 16 + 120, 0);
                BigModel.draw(r, "argosy_ship", new BigModel.Art(0, 0.4f, 63, 0, 0, -1));
                r.pop();
            }
            case "mesh" -> {   // spaceshow mesh X Y Z NAME PART,PART...|PREFIX* [SCALE] : the parts as the file has them
                Mesh m = Meshes.get(name);
                if (m != null) {
                    long start = System.nanoTime();
                    r.push().scale(size);
                    for (String p : m.names()) {
                        if (parts.endsWith("*") ? p.startsWith(parts.substring(0, parts.length() - 1)) : ("," + parts + ",").contains("," + p + ",")) {
                            MeshDraw.part(r, m, false, p);
                        }
                    }
                    r.pop();
                    MeshDebug.drawn(start);
                }
            }
            default -> VehicleModel.draw(r, model, new VehicleModel.Art(1, 0, 0, 0, model.startsWith("heron") ? 3 : 0, true, 0));
        }
        pose.popPose();
        buffers.endBatch();
    }

    /** The eastern 130 mm gun alone (skin sample), turned a little, on its ring. */
    private static void gun(RenderCtx r) {
        Mesh m = Meshes.get("navy_gun130_e");
        if (m == null) return;
        r.push().scale(2);
        MeshDraw.part(r, m, false, "body");
        r.translate(0, 0.48f, 0).rotate(1, 25, 0, 0, 0);
        MeshDraw.part(r, m, false, "e_gun130");
        r.translate(0, 14.4f, 0.96f).rotate(0, -6, 0, 0, 0);
        MeshDraw.part(r, m, false, "e_gun130b");
        r.pop();
    }
}
