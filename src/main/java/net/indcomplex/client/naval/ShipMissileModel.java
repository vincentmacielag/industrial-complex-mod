/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.ShipMissileEntity;
import net.indcomplex.naval.ShipMissiles;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public final class ShipMissileModel {
    private ShipMissileModel() {}

    /** Called inside the ship drawing (model pixels, already scaled by the class); a red lid = a loaded tube. */
    static void racks(WarShip s, RenderCtx r, float deck) {
        WarClass c = s.cls();
        ShipMissiles.Rack[] racks = ShipMissiles.racks(c);
        if (racks.length == 0) return;
        var mesh = MeshDraw.pick("ship_rack");
        boolean far = ShipRenderer.far(s, 25);
        int loaded = s.missiles();
        for (int q = 0; q < racks.length; q++) {
            var k = racks[q];
            r.push().translate(k.x(), deck, k.z()).scale(k.size() / c.k).rotate(1, -k.yaw(), 0, 0, 0);
            if (mesh != null) MeshDraw.part(r, mesh, far, "base");
            else r.sprite("paint_dark").noTint().box(-12, 0, -34, 12, 5, 34);
            r.rotate(0, -ShipMissiles.TILT, 0, ShipMissiles.PIVOT_Y, ShipMissiles.PIVOT_Z);
            if (mesh != null) MeshDraw.part(r, mesh, far, k.rows() == 2 ? "quad" : "twin");
            else r.sprite("paint_light").noTint().box(-12, 8, -42, 12, 8 + 12.5f * k.rows(), 42);
            for (int i = q; i < loaded; i += racks.length) {
                int slot = ShipMissiles.slotOf(c, i);
                float x = (slot % 2 * 2 - 1) * ShipMissiles.TUBE_GAP / 2, y = ShipMissiles.TUBE_Y + slot / 2 * ShipMissiles.TUBE_GAP;
                r.push().translate(x, y, 0);
                if (mesh != null) MeshDraw.part(r, mesh, far, "lid"); else r.sprite("paint_red").noTint().box(-4.5f, -4.5f, 42, 4.5f, 4.5f, 43);
                r.pop();
            }
            r.pop();
        }
        r.noTint().glow(false);
    }

    /** middle at the origin, nose +z */
    static void missile(RenderCtx r, boolean far) {
        var mesh = MeshDraw.pick("ship_missile");
        if (mesh != null) { MeshDraw.part(r, mesh, far, "body"); return; }
        r.sprite("paint_light").noTint().box(-3, -3, -33, 3, 3, 20).sprite("paint_white").box(-2, -2, 20, 2, 2, 32);
        r.sprite("paint_dark").box(-9, -0.3f, -32, 9, 0.3f, -25).box(-0.3f, -9, -32, 0.3f, 9, -25);
    }

    /** Under the wing of a jet, between the wheels and the normal missiles. */
    public static void onWing(RenderCtx r, net.indcomplex.vehicles.Fighter v, int side) {
        if (v.shipMissiles() <= (side > 0 ? 0 : 1)) return;
        r.push().translate(17 * side, 6.4f, -3).scale(0.5f);
        missile(r, false);
        r.pop();
        r.sprite("paint_dark").noTint().box(17 * side - 0.4f, 7.6f, -8, 17 * side + 0.4f, 11, 2);
    }

    /** On the erector of the Missile Launcher: tail at the hinge. */
    public static void onTruck(RenderCtx r) {
        r.push().translate(0, 4, 74).scale(1.7f);
        missile(r, false);
        r.pop();
        r.sprite("steel_bare").noTint();
        for (float z : new float[]{30, 62, 94}) r.cylinder(2, 0, 4, z, 5.5f, 1.6f, 14);
    }

    public static final class Renderer extends EntityRenderer<ShipMissileEntity> {
        public Renderer(EntityRendererProvider.Context c) { super(c); }
        @Override public ResourceLocation getTextureLocation(ShipMissileEntity e) { return TextureAtlas.LOCATION_BLOCKS; }
        @Override public void render(ShipMissileEntity e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
            ps.pushPose();
            ps.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot())));
            ps.mulPose(Axis.XP.rotationDegrees(Mth.lerp(pt, e.xRotO, e.getXRot())));
            if (e.fromTruck()) {   // the big one of the Missile Launcher truck, middle on the entity
                ps.pushPose();
                ps.translate(0, 0, -5.5);
                boolean done = net.indcomplex.client.defense.BallisticModel.fly(new RenderCtx(ps, buf, light), true, (e.tickCount + pt) / 20f);
                ps.popPose();
                if (done) { ps.popPose(); return; }
            }
            RenderCtx r = new RenderCtx(ps, buf, light);
            r.scale(1.2f);
            missile(r, MeshDraw.far(r, 40));
            float f = 1f + 0.25f * Mth.sin((e.tickCount + pt) * 2.3f), l = e.tickCount < 12 ? 1.7f : 1f;
            r.glow(true).sprite("flame").noTint();
            r.box(-2.2f, -0.4f, -35 - 15 * f * l, 2.2f, 0.4f, -35).box(-0.4f, -2.2f, -35 - 15 * f * l, 0.4f, 2.2f, -35).box(-1.3f, -1.3f, -35 - 9 * f * l, 1.3f, 1.3f, -34.8f);
            r.glow(false);
            ps.popPose();
        }
    }
}
