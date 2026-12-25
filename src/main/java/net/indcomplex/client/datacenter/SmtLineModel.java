/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.datacenter;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Electronics Assembly Line, 7 x 3 x 3 blocks (112 x 48 x 48 px, front = +z): a board conveyor along x through a paste printer,
 * two pick-and-place heads with part reels, a reflow oven and an inspection camera.
 */
@EventBusSubscriber(modid = "indcomplex", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SmtLineModel implements MachineModel {
    @SubscribeEvent static void setup(FMLClientSetupEvent e) { e.enqueueWork(() -> MachineModels.register(MachineType.SMT_LINE, new SmtLineModel())); }

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float t = on ? be.animTime(pt) : 0;
        if (MeshDebug.demo) { on = true; t = 12.34f; }
        long start = System.nanoTime();
        Mesh mesh = MeshDraw.pick("smtline");
        if (mesh == null) draw(r, on, t);
        else drawFromMesh(r, mesh, MeshDraw.far(be.getBlockPos()), on, t);
        MeshDebug.drawn(start);
    }

    /** The mesh (tools/mesh/smtline.py), moved the same way as the box drawing below. */
    private static void drawFromMesh(RenderCtx r, Mesh m, boolean far, boolean on, float t) {
        MeshDraw.part(r, m, far, "body");
        for (int i = 0; i < 5; i++) {
            r.push().translate((i * 22.4f + t * 0.5f) % 104, 0, 0);
            MeshDraw.part(r, m, far, "pcb");
            r.pop();
        }
        r.push().translate(on ? Mth.sin(t * 0.12f) * 6 : 0, 0, 0);
        MeshDraw.part(r, m, far, "squeegee");
        r.pop();
        for (int c = 0; c < 2; c++) {
            float dx = on ? Mth.sin(t * 0.35f + c * 2) * 6 : 0, dz = on ? Mth.cos(t * 0.27f + c) * 7 : -10;
            r.push().translate(0, 0, dz);
            MeshDraw.part(r, m, far, "bridge_" + c);
            r.translate(dx, 0, 0);
            MeshDraw.part(r, m, far, "head_" + c);
            r.translate(0, -(on ? Math.max(0, Mth.sin(t * 0.8f + c * 3)) * 6 : 0), 0);
            MeshDraw.part(r, m, far, "nozzle_" + c);
            r.pop();
        }
        MeshDraw.part(r, m, far, "window", on ? 0xFFFF8A3A : 0xFF3A2A20, on);
        MeshDraw.part(r, m, far, "monitors", on ? 0xFFFFFFFF : 0xFF808890, on);
    }

    private static void draw(RenderCtx r, boolean on, float t) {
        // floor frame and legs under the conveyor
        r.sprite("paint_dark").noTint().box(1, 0, 8, 111, 2, 40);
        for (int x = 4; x <= 104; x += 20) { r.sprite("steel_bare").box(x, 2, 19, x + 3, 12, 22); r.box(x, 2, 34, x + 3, 12, 37); }
        // conveyor rails, belt and boards moving along it
        r.sprite("steel_bare").box(0, 12, 20, 112, 14, 22).box(0, 12, 34, 112, 14, 36);
        r.sprite("rubber_black").box(0, 12, 22, 112, 13, 34);
        for (int i = 0; i < 5; i++) {
            float x = (i * 22.4f + t * 0.5f) % 104;
            r.sprite("paint_light").tint(0xFF1F7A48).box(x, 13, 24, x + 8, 13.8f, 32);
            r.sprite("paint_dark").noTint().box(x + 2, 13.8f, 26, x + 5, 14.6f, 29);
            r.sprite("paint_yellow").tint(0xFFD9B03A).box(x + 1, 13.8f, 30, x + 7, 14.2f, 31);
            r.noTint();
        }
        // paste printer at the infeed
        r.sprite("paint_light").box(4, 14, 16, 22, 30, 19).box(4, 14, 37, 22, 30, 40).box(4, 26, 19, 22, 30, 37);
        float wipe = on ? Mth.sin(t * 0.12f) * 6 : 0;
        r.sprite("chrome").box(12 + wipe, 18, 23, 14 + wipe, 26, 33);
        // two pick-and-place cells: posts, gantry, head moving over the board, part reels at the front
        for (int c = 0; c < 2; c++) {
            float x0 = 28 + c * 24;
            r.sprite("paint_blue").noTint().box(x0, 2, 8, x0 + 2, 34, 11).box(x0 + 18, 2, 8, x0 + 20, 34, 11);
            r.box(x0, 34, 8, x0 + 20, 37, 40);
            r.sprite("paint_dark").box(x0 + 1, 37, 8, x0 + 19, 39, 12);
            float hx = x0 + 9 + (on ? Mth.sin(t * 0.35f + c * 2) * 6 : 0), hz = 28 + (on ? Mth.cos(t * 0.27f + c) * 7 : -10);
            r.sprite("chrome").box(x0 + 2, 31, hz - 1, x0 + 18, 33, hz + 1);
            r.sprite("paint_light").box(hx - 2.5f, 24, hz - 2.5f, hx + 2.5f, 31, hz + 2.5f);
            float drop = on ? Math.max(0, Mth.sin(t * 0.8f + c * 3)) * 6 : 0;
            r.sprite("steel_bare").box(hx - 0.5f, 22 - drop, hz - 0.5f, hx + 0.5f, 24, hz + 0.5f);
            for (int i = 0; i < 4; i++) {
                r.sprite("paint_dark").cylinder(0, x0 + 3 + i * 4.5f, 12, 43, 4.5f, 1.6f, 10);
                r.sprite("paint_light").tint(0xFFD8D8D8).box(x0 + 2.6f + i * 4.5f, 12, 36, x0 + 3.4f + i * 4.5f, 12.4f, 43);
                r.noTint();
            }
        }
        // reflow oven tunnel with its windows
        r.sprite("paint_light").box(76, 14, 14, 100, 30, 19).box(76, 14, 37, 100, 30, 42).box(76, 22, 19, 100, 30, 37);
        r.sprite("paint_dark").box(78, 30, 16, 98, 32, 40);
        r.sprite("pipe_steel").cylinder(1, 82, 37, 28, 2.5f, 10, 8).cylinder(1, 94, 37, 28, 2.5f, 10, 8);
        for (int x = 79; x <= 93; x += 7) { r.sprite("copper_coil").glow(on).tint(on ? 0xFFFF8A3A : 0xFF3A2A20).box(x, 23, 42, x + 4, 27, 42.3f); }
        r.glow(false).noTint();
        // inspection camera at the outfeed
        r.sprite("paint_dark").box(103, 14, 16, 105, 32, 19).box(103, 30, 16, 110, 32, 30);
        r.sprite("rubber_black").box(105, 26, 25, 110, 30, 30);
        r.sprite("control_screen").glow(on).box(103, 16, 39, 111, 24, 39.3f, 8);
        r.box(6, 20, 40, 16, 27, 40.3f, 8);
        r.glow(false).noTint();
    }
}
