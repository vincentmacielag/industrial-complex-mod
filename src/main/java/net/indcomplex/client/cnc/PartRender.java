/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.cnc.Cnc;
import net.indcomplex.gcode.LatheProfile;
import net.indcomplex.gcode.MillHeightfield;
import net.indcomplex.gcode.SimResult;
import net.minecraft.client.renderer.MultiBufferSource;

/** Draws a finished machined piece (stand, item in hand/inventory). */
final class PartRender {
    private PartRender() {}

    /**
     * Draws the piece with its base centre at the current pose origin (units: pixels = 1/16 block via the caller's pose).
     * fit = largest size in pixels. spin about the vertical axis; tilt leans a milled plate toward +z.
     */
    static void drawPiece(PoseStack ps, MultiBufferSource buf, int light, SimResult res, String material, float fit, float spinDeg, float tiltDeg) {
        if (res == null) return;
        int rgb = Cnc.materialColor(material);
        ps.pushPose();
        if (res instanceof LatheProfile pr) {
            double len = Math.max(0.5, pr.pieceLengthMm());
            double maxR = 0.5;
            int n = pr.pieceSlices();
            for (int i = 0; i < n; i++) if (pr.hasMaterial(i)) maxR = Math.max(maxR, pr.outerRadius[i]);
            float s = (float) Math.min(fit / len, fit * 0.78 / (2 * maxR));
            ps.mulPose(Axis.YP.rotationDegrees(spinDeg));
            ps.translate(0, len * s / 16.0, 0);
            ps.mulPose(Axis.ZP.rotationDegrees(-90));
            PartMesh.lathe(new Painter(buf, ps, light), pr, s, rgb, true, 0, false);
        } else if (res instanceof MillHeightfield h) {
            float s = (float) Math.min(fit / h.sizeXMm, fit * 0.72 / h.sizeYMm);
            float zs = Math.max(s, (float) (2.4 / h.sizeZMm));
            if (h.sizeZMm * zs > fit * 0.45f) zs = (float) (fit * 0.45f / h.sizeZMm);
            float w = (float) (h.sizeXMm * s), d = (float) (h.sizeYMm * s);
            float lift = (float) (d / 2 * Math.sin(Math.toRadians(tiltDeg)) + 0.2);
            ps.mulPose(Axis.YP.rotationDegrees(spinDeg));
            ps.translate(0, lift / 16.0, 0);
            ps.mulPose(Axis.XP.rotationDegrees(tiltDeg));
            ps.translate(-w / 2 / 16.0, 0, d / 2 / 16.0);
            PartMesh.mill(new Painter(buf, ps, light), h, s, zs, rgb);
        }
        ps.popPose();
    }
}
