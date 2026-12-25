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
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.cnc.Cnc;
import net.indcomplex.cnc.DesktopCncBlock;
import net.indcomplex.cnc.DesktopCncBlockEntity;
import net.indcomplex.cnc.DesktopCncBlockEntity.State;
import net.indcomplex.gcode.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

import java.util.Locale;

/**
 * Benchtop CNC machines. The workpiece is drawn from the client's live Simulator, so the stock visibly changes shape as
 * the tool moves. Coordinates below are pixels (16 per block) in the machine's local frame: front = +z, left = -x.
 */
public class DesktopCncRenderer implements BlockEntityRenderer<DesktopCncBlockEntity> {
    private final Font font;
    public DesktopCncRenderer(BlockEntityRendererProvider.Context ctx) { this.font = ctx.getFont(); }

    // lathe layout
    static final float CHUCK_X = 6.6f, AXIS_Y = 8f, AXIS_Z = 8f, LATHE_END = 14.6f;
    // mill layout
    static final float TABLE_Y = 3.4f, MILL_X0 = 2.6f, MILL_X1 = 13.4f, MILL_Z0 = 4.2f, MILL_Z1 = 12.6f;

    // ------------------------------------------------------------------ scales shared with the particle code
    static float latheScale(LatheProfile pr) {
        return (float) Math.min(0.45, Math.min((LATHE_END - CHUCK_X) / pr.stockLengthMm, 4.3 / (pr.stockDiameterMm / 2)));
    }
    static float millScale(MillHeightfield h) {
        return (float) Math.min(0.45, Math.min((MILL_X1 - MILL_X0) / h.sizeXMm, (MILL_Z1 - MILL_Z0) / h.sizeYMm));
    }
    static float millZScale(MillHeightfield h, float s) {
        float zs = Math.max(s, (float) (2.4 / h.sizeZMm));
        if (h.sizeZMm * zs > 6.2f) zs = (float) (6.2 / h.sizeZMm);
        return zs;
    }

    /** Tool tip in machine-local pixels, or null when there is nothing to show. */
    static float[] toolTip(DesktopCncBlockEntity be) {
        if (be.csim == null || be.state != State.RUNNING) return null;
        ToolState t = be.csim.tool();
        if (be.kind() == MachineKind.LATHE) {
            LatheProfile pr = be.csim.latheProfile();
            float s = latheScale(pr);
            float xFace = CHUCK_X + (float) pr.stockLengthMm * s;
            float x = clamp(xFace + (float) t.z * s, 2.2f, 15f);
            float y = clamp(AXIS_Y + (float) t.x * s, AXIS_Y, 12.2f);
            return new float[]{x, y, AXIS_Z};
        }
        MillHeightfield h = be.csim.millHeightfield();
        float s = millScale(h), zs = millZScale(h, s);
        float w = (float) h.sizeXMm * s, d = (float) h.sizeYMm * s;
        float xs = (MILL_X0 + MILL_X1) / 2 - w / 2, zFront = (MILL_Z0 + MILL_Z1) / 2 + d / 2;
        float x = clamp(xs + (float) t.x * s, 1.8f, 14.2f);
        float z = clamp(zFront - (float) t.y * s, 2.4f, 13.6f);
        float y = clamp(TABLE_Y + ((float) h.sizeZMm + (float) t.z) * zs, TABLE_Y, 10.6f);
        return new float[]{x, y, z};
    }
    private static float clamp(float v, float a, float b) { return v < a ? a : Math.min(v, b); }

    // ------------------------------------------------------------------ render
    @Override
    public void render(DesktopCncBlockEntity be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        if (be.getLevel() == null) return;
        be.clientAdvance(pt);
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-be.getBlockState().getValue(DesktopCncBlock.FACING).toYRot()));
        ps.translate(-0.5, 0, -0.5);
        RenderCtx c = new RenderCtx(ps, buf, light);
        SimResult res = be.displayResult();
        boolean running = be.state == State.RUNNING && be.csim != null;
        ToolState tool = running ? be.csim.tool() : null;
        boolean spinning = running && tool.spindleOn;
        float anim = be.clientTicks + pt;
        if (be.kind() == MachineKind.LATHE) lathe(be, c, ps, buf, light, res, tool, spinning, anim);
        else mill(be, c, ps, buf, light, res, tool, spinning, anim);
        screen(be, ps, buf, running);
        ps.popPose();
    }

    private void lathe(DesktopCncBlockEntity be, RenderCtx c, PoseStack ps, MultiBufferSource buf, int light,
                       SimResult res, ToolState tool, boolean spinning, float anim) {
        Mesh mm = MeshDraw.pick("robots");
        boolean far = mm != null && MeshDraw.far(be.getBlockPos());
        if (mm != null) {
            MeshDraw.part(c, mm, far, "dl");
            MeshDraw.spun(c, mm, far, "dl_chuck", 0, spinning ? anim * 55f : 20f, CHUCK_X, AXIS_Y, AXIS_Z);
        } else {
        // base, bed, ways
        c.sprite("paint_dark").box(0, 0, 0, 16, 2, 16);
        c.sprite("cast_iron").box(1, 2, 3, 15, 4, 13);
        c.sprite("chrome").box(1, 4, 5.4f, 15, 4.7f, 6.4f).box(1, 4, 9.6f, 15, 4.7f, 10.6f);
        // enclosure walls, hood frame
        c.sprite("paint_light").box(0, 2, 0, 16, 15, 1).box(0, 2, 1, 1, 15, 16).box(15, 2, 1, 16, 15, 16);
        c.sprite("paint_blue").box(0, 14.4f, 0, 16, 15.2f, 16);
        // headstock + motor
        c.sprite("paint_blue").box(1, 4, 4.5f, 4.6f, 12, 11.5f);
        c.sprite("cast_iron").box(1, 4, 11.5f, 4.2f, 9, 14);
        c.sprite("paint_dark").box(1.4f, 12, 5.5f, 4.2f, 13.2f, 10.5f);
        // chuck with rotating jaws
        c.sprite("chrome").cylinder(0, 5.5f, AXIS_Y, AXIS_Z, 3.1f, 2.0f, 14);
        c.sprite("steel_bare").cylinder(0, 4.6f, AXIS_Y, AXIS_Z, 1.2f, 0.8f, 10);
        float jaw = spinning ? anim * 55f : 20f;
        for (int k = 0; k < 3; k++) {
            c.push().rotate(0, jaw + k * 120f, CHUCK_X, AXIS_Y, AXIS_Z);
            c.sprite("cast_iron").box(CHUCK_X - 0.1f, AXIS_Y + 1.7f, AXIS_Z - 0.55f, CHUCK_X + 0.7f, AXIS_Y + 3.0f, AXIS_Z + 0.55f);
            c.pop();
        }
        }
        // workpiece
        if (res instanceof LatheProfile pr) {
            float s = latheScale(pr);
            float xFace = CHUCK_X + (float) pr.stockLengthMm * s;
            ps.pushPose();
            ps.translate(xFace / 16.0, AXIS_Y / 16.0, AXIS_Z / 16.0);
            ps.mulPose(Axis.YP.rotationDegrees(180));
            PartMesh.lathe(new Painter(buf, ps, light), pr, s, Cnc.materialColor(be.material), false, spinning ? anim * 28f : 0, spinning);
            ps.popPose();
        }
        // tool post + tool
        float tx, ty;
        if (tool != null && be.csim != null) {
            float[] tp = toolTip(be);
            tx = tp[0]; ty = tp[1];
        } else { tx = 13.0f; ty = 11.6f; }
        if (mm != null) {
            MeshDraw.moved(c, mm, far, "dl_car", tx, 0, AXIS_Z);
            MeshDraw.moved(c, mm, far, "dl_tool", tx, ty, AXIS_Z);
            c.sprite("steel_bare").box(tx + 0.9f, ty + 1, 7.4f, tx + 2.1f, 12.3f, 8.6f);
            MeshDraw.part(c, mm, far, "dc_glass");
            return;
        }
        c.sprite("steel_bare").box(CHUCK_X + 1, 13.1f, 6.6f, 15, 13.9f, 9.4f);  // cross rail
        c.sprite("paint_light").box(tx - 1.0f, 12.2f, 6.9f, tx + 2.8f, 13.9f, 9.1f);  // carriage
        c.sprite("steel_bare").box(tx + 0.9f, ty, 7.4f, tx + 2.1f, 12.3f, 8.6f);       // tool shank
        c.sprite("steel_bare").box(tx, ty - 0.1f, 7.4f, tx + 2.1f, ty + 1.0f, 8.6f);   // holder
        c.sprite("paint_dark").box(tx - 0.25f, ty - 0.2f, 7.55f, tx + 0.5f, ty + 0.5f, 8.45f); // carbide insert
        // front glass + control box
        c.sprite("paint_dark").box(8.6f, 0, 14.0f, 15.6f, 3.4f, 16);
        c.sprite("control_panel").box(8.6f, 3.4f, 14.0f, 15.6f, 3.9f, 16, 2);
        glass(c);
    }

    private void mill(DesktopCncBlockEntity be, RenderCtx c, PoseStack ps, MultiBufferSource buf, int light,
                      SimResult res, ToolState tool, boolean spinning, float anim) {
        Mesh mm = MeshDraw.pick("robots");
        boolean far = mm != null && MeshDraw.far(be.getBlockPos());
        if (mm != null) MeshDraw.part(c, mm, far, "dm"); else {
        c.sprite("paint_dark").box(0, 0, 0, 16, 2.5f, 16);
        c.sprite("steel_bare").box(2, 2.5f, 3, 14, TABLE_Y, 14);
        c.sprite("cast_iron");
        for (int k = 0; k < 3; k++) c.box(2, TABLE_Y, 3.8f + k * 4.2f, 14, TABLE_Y + 0.12f, 4.2f + k * 4.2f);
        c.sprite("paint_light").box(0, 2.5f, 0, 16, 15, 1).box(0, 2.5f, 1, 1, 15, 16).box(15, 2.5f, 1, 16, 15, 16);
        c.sprite("paint_blue").box(0, 14.4f, 0, 16, 15.2f, 16);
        // gantry rails on the side walls
        c.sprite("chrome").box(1, 12.0f, 1.4f, 2.0f, 12.6f, 14.4f).box(14, 12.0f, 1.4f, 15, 12.6f, 14.4f);
        }
        float[] tp = toolTip(be);
        float tx = tp != null ? tp[0] : 8, ty = tp != null ? tp[1] : 10.6f, tz = tp != null ? tp[2] : 8;
        // beam (moves in Y = z), carriage (moves in X), spindle
        if (mm != null) {
            MeshDraw.moved(c, mm, far, "dm_beam", 0, 0, tz);
            MeshDraw.moved(c, mm, far, "dm_head", tx, 0, tz);
        } else {
        c.sprite("paint_blue").box(1, 12.3f, tz - 1.1f, 15, 13.9f, tz + 1.1f);
        c.sprite("paint_light").box(tx - 1.8f, 10.0f, tz - 1.5f, tx + 1.8f, 14.0f, tz + 1.5f);
        c.sprite("paint_dark").box(tx - 1.0f, 11.0f, tz - 1.7f, tx + 1.0f, 12.0f, tz - 1.4f);
        }
        float toolR = 0.3f;
        if (tool != null && be.csim != null) {
            ToolTable.Tool tt = be.csim.toolTable().get(tool.tool);
            if (tt != null) toolR = Math.max(0.22f, (float) tt.effectiveRadius() * millScale(be.csim.millHeightfield()));
        }
        float sp0 = ty + 1.8f;
        if (sp0 < 12.2f) c.sprite("cast_iron").cylinder(1, tx, (sp0 + 12.2f) / 2, tz, 0.95f, 12.2f - sp0, 10);
        c.sprite("chrome").cylinder(1, tx, ty + 1.4f, tz, 0.6f, 0.8f, 8);
        c.sprite("chrome").cylinder(1, tx, ty + 0.5f, tz, toolR, 1.0f, 8);
        // workpiece
        if (res instanceof MillHeightfield h) {
            float s = millScale(h), zs = millZScale(h, s);
            float w = (float) h.sizeXMm * s, d = (float) h.sizeYMm * s;
            float xs = (MILL_X0 + MILL_X1) / 2 - w / 2, zFront = (MILL_Z0 + MILL_Z1) / 2 + d / 2;
            ps.pushPose();
            ps.translate(xs / 16.0, TABLE_Y / 16.0, zFront / 16.0);
            PartMesh.mill(new Painter(buf, ps, light), h, s, zs, Cnc.materialColor(be.material));
            ps.popPose();
        }
        if (mm != null) { MeshDraw.part(c, mm, far, "dc_glass"); return; }
        c.sprite("paint_dark").box(8.6f, 0, 14.0f, 15.6f, 3.4f, 16);
        c.sprite("control_panel").box(8.6f, 3.4f, 14.0f, 15.6f, 3.9f, 16, 2);
        glass(c);
    }

    private static void glass(RenderCtx c) {
        c.sprite("glass").box(1, 4.0f, 15.2f, 15, 14.4f, 15.5f, 8 | 4).box(1, 14.2f, 1, 15, 14.45f, 15.5f, 2 | 1);
        c.sprite("paint_light");
    }

    /** Little status screen on the front-right: line number and progress. */
    private void screen(DesktopCncBlockEntity be, PoseStack ps, MultiBufferSource buf, boolean running) {
        RenderCtx c = new RenderCtx(ps, buf, LightTexture.FULL_BRIGHT);
        c.sprite("control_screen").glow(true).box(9.3f, 0.7f, 16.0f, 14.9f, 2.9f, 16.02f, 8);
        String l1, l2;
        if (running) { l1 = String.format(Locale.ROOT, "LINE %d", be.csim != null ? be.csim.currentLine() : 0); l2 = String.format(Locale.ROOT, "%d%%", (int) Math.round(be.csim != null ? be.csim.progress() * 100 : 0)); }
        else if (be.state == State.DONE) { l1 = "DONE"; l2 = "SIM"; }
        else { l1 = "READY"; l2 = "SIM"; }
        float scale = 0.0043f;
        ps.pushPose();
        ps.translate(9.6 / 16.0, 2.55 / 16.0, 16.05 / 16.0);
        ps.scale(scale, -scale, scale);
        font.drawInBatch(l1, 0, 0, 0xB0FFC8, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        font.drawInBatch(l2, 0, 10, 0x70D0F0, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }
}
