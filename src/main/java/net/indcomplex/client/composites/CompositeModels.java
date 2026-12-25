/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.composites;

import net.indcomplex.IndComplex;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MachineType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Registers the autoclave and layup cell models (client setup) and holds shared drawing helpers. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CompositeModels {
    private CompositeModels() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MachineModels.register(MachineType.AUTOCLAVE, new AutoclaveModel());
            MachineModels.register(MachineType.LAYUP_CELL, new LayupCellModel());
        });
    }

    /** Flat disc at z facing +z (dir>0) or -z (dir<0); avoids the streaky cylinder cap UVs. */
    static void disc(RenderCtx r, float cx, float cy, float z, float radius, int dir, int sides) {
        if (dir > 0) r.cone(2, cx, cy, z, radius, 0.01f, 0.2f, sides); else r.cone(2, cx, cy, z, 0.01f, radius, 0.2f, sides);
    }

    // ---- math
    static float clamp(float v) { return v < 0 ? 0 : Math.min(v, 1); }
    /** smoothstep of x across [a,b] */
    static float sm(float a, float b, float x) { float t = clamp((x - a) / (b - a)); return t * t * (3 - 2 * t); }
    static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    static int lerpColor(int a, int b, float t) {
        int r = (int) lerp(a >> 16 & 255, b >> 16 & 255, t), g = (int) lerp(a >> 8 & 255, b >> 8 & 255, t), bl = (int) lerp(a & 255, b & 255, t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** Ring of n staves around the z axis at (cx,cy), radial rIn..rOut, z0..z1 (arc from a0 to a1 degrees). Sprite/tint set by caller. */
    static void ring(RenderCtx r, float cx, float cy, float rIn, float rOut, float z0, float z1, int n, float a0, float a1) {
        float mid = (rIn + rOut) / 2f;
        float arc = (float) Math.toRadians(a1 - a0);
        float w = Math.max(0.6f, arc * mid / n * 0.5f * 1.08f);
        for (int i = 0; i < n; i++) {
            float ang = a0 + (a1 - a0) * (i + 0.5f) / n;
            r.push().rotate(2, ang, cx, cy, 0).box(cx + rIn, cy - w, z0, cx + rOut, cy + w, z1).pop();
        }
    }
    static void ring(RenderCtx r, float cx, float cy, float rIn, float rOut, float z0, float z1, int n) { ring(r, cx, cy, rIn, rOut, z0, z1, n, 0, 360); }
}
