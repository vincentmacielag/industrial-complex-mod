/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.vehicles2;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.core.Hooks;
import net.indcomplex.vehicles2.FuelPumpBlock;
import net.indcomplex.vehicles2.FuelPumpBlockEntity;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;

/** Pump drawn from boxes: body, price + litre display, lamp, holster, a sagging hose and a nozzle that swings out to the vehicle while filling. */
public class PumpRenderer implements BlockEntityRenderer<FuelPumpBlockEntity> {
    private final BlockEntityRendererProvider.Context ctx;
    public PumpRenderer(BlockEntityRendererProvider.Context c) { ctx = c; }
    private static final String B = "indcomplex:block/vehicles2/";

    @Override public AABB getRenderBoundingBox(FuelPumpBlockEntity be) { return new AABB(be.getBlockPos()).inflate(3, 2, 3); }

    @Override
    public void render(FuelPumpBlockEntity be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        var lv = be.getLevel();
        if (lv == null) return;
        boolean av = be.getBlockState().getValue(FuelPumpBlock.AVIATION);
        float face = be.getBlockState().getValue(HorizontalDirectionalBlock.FACING).toYRot();   // south = 0
        boolean night = Hooks.townNight.test(lv);
        long now = lv.getGameTime();
        float since = now - be.lastPump + pt;
        boolean pumping = since < 8;
        float ext = pumping ? 1f : Mth.clamp(1f - (since - 8) / 14f, 0f, 1f);   // nozzle returns to the holster after a short delay
        RenderCtx c = new RenderCtx(ps, buf, light);
        ps.pushPose();
        c.rotate(1, 180 - face, 8, 0, 8);   // model front = north (-z)
        String body = av ? B + "pump_blue" : B + "pump_red";
        Mesh mm = MeshDraw.pick("robots");
        boolean far = mm != null && MeshDraw.far(be.getBlockPos());
        if (mm != null) body(c, mm, far, av, night); else {
        // base + body
        c.sprite(B + "pump_steel").box(2, 0, 3, 14, 2, 13);
        c.sprite(B + "hazard").box(2, 0.1f, 2.9f, 14, 1.9f, 3.05f, 4);
        c.sprite(body).box(2.5f, 2, 4, 13.5f, 22, 12);
        c.sprite(B + "pump_dark").box(2.2f, 2, 3.7f, 2.8f, 22, 12.3f).box(13.2f, 2, 3.7f, 13.8f, 22, 12.3f).box(2.2f, 8, 3.7f, 13.8f, 9, 12.3f);   // corner trim + belt
        c.sprite(B + "white_panel").box(2.8f, 10, 3.75f, 13.2f, 14, 4, 4);                                         // price band
        c.sprite(B + "pump_dark").box(3.8f, 14.2f, 3.55f, 12.2f, 20.8f, 4, 4);                              // display bezel
        c.sprite(B + "pump_dark").box(2f, 22, 3.4f, 14f, 22.8f, 12.6f);
        c.sprite(night ? B + "lamp_on" : B + "white_panel").glow(night).box(2.4f, 22.8f, 3.6f, 13.6f, 24.8f, 12.4f).glow(false);   // header light box
        c.sprite(B + "pump_dark").box(2f, 24.8f, 3.4f, 14f, 25.4f, 12.6f);
        c.sprite(B + "pump_steel").box(3.5f, 2.2f, 3.8f, 12.5f, 4, 4.05f, 4);                             // lower access panel
        // holster on the right-hand side (x+)
        c.sprite(B + "pump_dark").box(13, 7, 5.5f, 15, 14, 10.5f).box(13, 12, 5.5f, 15.2f, 14, 6.5f);
        }
        // nozzle: swings out toward the vehicle
        float yawLocal = Mth.wrapDegrees(be.aimYaw + 180 - face);   // world -> model local (front = north)
        double yr = Math.toRadians(yawLocal);
        float reach = be.aimDist * 16f * ext;
        float hx0 = 14.5f, hy0 = 9.5f, hz0 = 8f;                       // hose outlet at the holster
        float nx = hx0 + (float) (-Math.sin(yr) * reach) * 1f, nz = hz0 + (float) (Math.cos(yr) * reach);
        // when idle the nozzle hangs in the holster
        if (ext <= 0.001f) { nx = 14.2f; nz = 8f; }
        float ny = Mth.lerp(ext, 10.5f, 13f);
        // hose: sagging curve from the pump side to the nozzle
        float sx = 13.2f, sy = 8f, sz = 8f;
        int n = 26;
        if (mm != null) {
            int k = far ? 6 : 14;
            float ax = 0, ay = 0, az = 0;
            for (int i = 0; i <= k; i++) {
                float f = i / (float) k, bx = Mth.lerp(f, sx, nx) + (float) (Math.sin(f * Math.PI * 2) * 0.8f * ext), bz = Mth.lerp(f, sz, nz);
                float by = Math.max(0.7f, Mth.lerp(f, sy, ny - 1) - (float) Math.sin(f * Math.PI) * (2f + 9f * ext));
                if (i > 0) hose(c, mm, far, ax, ay, az, bx, by, bz);
                ax = bx; ay = by; az = bz;
            }
            c.push().translate(nx, ny, nz).rotate(1, -(float) Math.toDegrees(yr) * ext, 0, 0, 0);
            if (ext <= 0.001f) c.rotate(0, 55, 0, 0, 0);
            MeshDraw.part(c, mm, far, "fp_noz");
            c.pop();
            drawTexts(be, c, ps, buf, av, night, pumping, since);
            ps.popPose();
            return;
        }
        c.sprite(B + "hose_black");
        for (int i = 0; i <= n; i++) {
            float f = i / (float) n;
            float px = Mth.lerp(f, sx, nx), pz = Mth.lerp(f, sz, nz);
            float sag = (float) (Math.sin(f * Math.PI)) * (2f + 9f * ext);
            float py = Mth.lerp(f, sy, ny + 1.5f) - sag;
            float side = (float) (Math.sin(f * Math.PI * 2) * 0.8f * ext);
            py = Math.max(py, 0.7f);
            c.box(px - 0.7f + side, py - 0.7f, pz - 0.7f, px + 0.7f + side, py + 0.7f, pz + 0.7f);
        }
        // nozzle body + spout
        c.push().rotate(1, -(float) Math.toDegrees(yr) * ext, nx, ny, nz);
        c.sprite(B + "pump_steel").box(nx - 0.9f, ny - 1.6f, nz - 1.6f, nx + 0.9f, ny + 1.0f, nz + 1.6f);
        c.sprite(B + "pump_dark").box(nx - 0.6f, ny - 3.6f, nz - 1.0f, nx + 0.6f, ny - 1.6f, nz + 0.2f);
        c.sprite(body).box(nx - 0.5f, ny - 0.2f, nz + 1.6f, nx + 0.5f, ny + 0.6f, nz + 5.2f);
        c.sprite(B + "pump_steel").box(nx - 0.35f, ny - 0.1f, nz + 5.2f, nx + 0.35f, ny + 0.4f, nz + 8.5f);
        c.pop();
        // display texts
        drawTexts(be, c, ps, buf, av, night, pumping, since);
        ps.popPose();
    }

    static void body(RenderCtx c, Mesh m, boolean far, boolean av, boolean night) {
        MeshDraw.part(c, m, far, "fp");
        MeshDraw.part(c, m, far, "fp_skin", av ? 0xFF2F66B0 : 0xFFC23A32, false);
        MeshDraw.part(c, m, far, "fp_lamp", night ? 0xFFFFF2C8 : 0xFFE8E8E4, night);
    }

    /** One piece of hose from a to b. */
    private static void hose(RenderCtx c, Mesh m, boolean far, float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay, dz = bz - az, h = Mth.sqrt(dx * dx + dz * dz), l = Mth.sqrt(h * h + dy * dy);
        if (l < 0.01f) return;
        c.push().translate(ax, ay, az).rotate(1, (float) Math.toDegrees(Math.atan2(dx, dz)), 0, 0, 0).rotate(0, -(float) Math.toDegrees(Math.atan2(dy, h)), 0, 0, 0);
        c.pose.scale(1, 1, l);
        MeshDraw.part(c, m, far, "fp_hose");
        c.pop();
    }

    private void drawTexts(FuelPumpBlockEntity be, RenderCtx c, PoseStack ps, MultiBufferSource buf, boolean av, boolean night, boolean pumping, float since) {
        Font font = ctx.getFont();
        String lit = String.format("%.1f L", be.session);
        String cost = "$" + (long) be.sessionCost;
        String price = String.format("$%.2f/L", be.price() <= 0 ? 1f : be.price());
        int full = LightTexture.FULL_BRIGHT;
        // front face is -z; viewer looks toward +z so the viewer's right is -x: anchor on the left edge (larger x) and write toward -x
        text(ps, buf, font, av ? "JET A-1" : "FUEL", 12.0f, 20.3f, 3.5f, 0.0125f, 0xFFB0FFC8, full);
        text(ps, buf, font, lit, 12.0f, 18.2f, 3.5f, 0.0145f, 0xFF50FF88, full);
        text(ps, buf, font, cost, 12.0f, 16.0f, 3.5f, 0.0145f, 0xFFFFD060, full);
        text(ps, buf, font, price, 11.6f, 13.7f, 3.7f, 0.0135f, 0xFF202020, full);
    }

    private static void text(PoseStack ps, MultiBufferSource buf, Font font, String s, float x, float y, float z, float sc, int col, int light) {
        ps.pushPose();
        ps.translate(x / 16f, y / 16f, z / 16f);
        ps.scale(-sc, -sc, sc);
        font.drawInBatch(s, 0, 0, col, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, light);
        ps.popPose();
    }
}
