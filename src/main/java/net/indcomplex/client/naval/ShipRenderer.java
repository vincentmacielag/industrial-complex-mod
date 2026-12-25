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
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.CargoFreighter;
import net.indcomplex.naval.PatrolBoat;
import net.indcomplex.naval.ShipBase;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws a ship with RenderCtx pixel models, with speed pitch, turn roll and a gentle wave bob. */
public class ShipRenderer<T extends ShipBase> extends EntityRenderer<T> {
    public interface Model<T extends ShipBase> { void render(T ship, RenderCtx r, float pt); }
    private final Model<T> model;
    private final float pivotY, bobAmp;
    private final java.util.function.ToDoubleFunction<T> scaleOf;
    private java.util.function.Function<T, float[]> scale3;
    public ShipRenderer<T> withScale3(java.util.function.Function<T, float[]> f) { this.scale3 = f; return this; }

    public ShipRenderer(EntityRendererProvider.Context ctx, Model<T> model, float pivotY, float bobAmp) { this(ctx, model, pivotY, bobAmp, e -> 1.0); }
    public ShipRenderer(EntityRendererProvider.Context ctx, Model<T> model, float pivotY, float bobAmp, java.util.function.ToDoubleFunction<T> scaleOf) {
        super(ctx);
        this.scaleOf = scaleOf;
        this.model = model; this.pivotY = pivotY; this.bobAmp = bobAmp;
        this.shadowRadius = 0f;
    }

    @Override public ResourceLocation getTextureLocation(T e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
    @Override public boolean shouldRender(T e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return e.hasPassenger(net.minecraft.client.Minecraft.getInstance().player) || net.indcomplex.client.Cull.visible(e, f, x, y, z, 96, 1200); }

    @Override
    public void render(T e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(e, yaw, pt, ps, buf, light);
        ps.pushPose();
        float t = e.waveTime + pt;
        float bob = (float) (Math.sin(t * 0.11 + e.getId()) * bobAmp + Math.sin(t * 0.047 + e.getX() * 0.3 + e.getZ() * 0.2) * bobAmp * 0.6);
        float waveP = (float) Math.sin(t * 0.07 + e.getId() * 1.3) * 1.1f + (float) Math.sin(t * 0.131 + e.getX() * 0.25) * 0.6f;
        float waveR = (float) Math.sin(t * 0.053 + e.getId() * 2.1) * 1.4f;
        float sp = Mth.lerp(pt, e.prevTiltPitch, e.tiltPitch), rl = Mth.lerp(pt, e.prevTiltRoll, e.tiltRoll);
        // walkable decks stay flat: no wave / speed / turn tilt and only a hair of heave, so the model matches the collision deck
        boolean flat = e.walkable();
        if (flat) { bob *= 0.1f; waveP = 0; waveR = 0; sp = 0; rl = 0; }
        ps.translate(0, bob, 0);
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        float k = scale3 != null ? scale3.apply(e)[1] : (float) scaleOf.applyAsDouble(e);
        ps.translate(0, pivotY * k / 16f, 0);
        ps.mulPose(Axis.XP.rotationDegrees(-(sp + waveP + (flat ? 0f : e.extraPitch(pt)))));
        ps.mulPose(Axis.ZP.rotationDegrees(rl + waveR + (flat ? 0f : e.extraRoll(pt))));
        ps.translate(0, -pivotY * k / 16f, 0);
        if (scale3 != null) { float[] q = scale3.apply(e); ps.scale(q[0], q[1], q[2]); } else ps.scale(k, k, k);
        RenderCtx r = new RenderCtx(ps, buf, light);
        model.render(e, r, pt);
        ps.popPose();
        if (flat) overlay(e, ps, buf, light, yaw, bob);
    }

    /** ladders on both flanks and the dock gangway, drawn in metres in the ship frame (the same boxes DeckPhysics collides with) */
    private void overlay(T e, PoseStack ps, MultiBufferSource buf, int light, float yaw, float bob) {
        net.indcomplex.naval.ShipGeo g = e.geo();
        if (g == null) return;
        ps.pushPose();
        ps.translate(0, bob, 0);
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        RenderCtx r = new RenderCtx(ps, buf, light);
        float u = 16f;
        r.sprite("steel_bare").noTint();
        for (float zl : g.ladderZ) for (int sd = -1; sd <= 1; sd += 2) {
            float h = g.halfAt(zl) + 0.1f, top = g.top.at(zl) + net.indcomplex.naval.ShipGeo.RAIL_H + 0.15f, y0 = 0.4f;   // to the local rail, not the raised bow
            for (int q = -1; q <= 1; q += 2) r.box(sd * h * u - 1f, y0 * u, (zl + q * 0.35f) * u - 0.8f, sd * h * u + 1f + sd * 3f, top * u, (zl + q * 0.35f) * u + 0.8f);
            for (float y = y0 + 0.2f; y < top; y += 0.35f) r.box(sd * h * u - 0.6f, y * u, (zl - 0.35f) * u, sd * h * u + sd * 4f, (y + 0.07f) * u, (zl + 0.35f) * u);
        }
        int gs = e.gangSide();
        if (gs != 0) {
            r.sprite("paint_yellow").noTint();
            for (float[] b : g.solidsFor(gs, e.gangTop(), e.quayTop())) if (b[6] == 2) r.box(b[0] * u, (b[4] - 0.12f) * u, b[2] * u, b[3] * u, b[4] * u, b[5] * u);
            r.sprite("steel_bare");
            for (float[] b : g.solidsFor(gs, e.gangTop(), e.quayTop())) if (b[6] == 2) {
                r.box(b[0] * u, b[4] * u, b[2] * u, b[3] * u, (b[4] + 0.9f) * u, (b[2] + 0.06f) * u, 0b111111);
                r.box(b[0] * u, b[4] * u, (b[5] - 0.06f) * u, b[3] * u, (b[4] + 0.9f) * u, b[5] * u, 0b111111);
            }
        }
        ps.popPose();
    }

    /** true when the whole ship is well away: draw the light mesh */
    static boolean far(ShipBase s, double halfLen) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        double d = halfLen + 45;
        return mc != null && mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(s.position()) > d * d;
    }

    public static ShipRenderer<PatrolBoat> patrol(EntityRendererProvider.Context c) { return new ShipRenderer<>(c, PatrolModel::render, 8f, 0.03f, e -> net.indcomplex.naval.PatrolBoat.K); }
    public static ShipRenderer<net.indcomplex.naval.NpcShip> container(EntityRendererProvider.Context c) { return new ShipRenderer<net.indcomplex.naval.NpcShip>(c, ContainerShipModel::render, 17f, 0.01f).withScale3(e -> new float[]{(float) net.indcomplex.naval.NpcShip.KW, (float) net.indcomplex.naval.NpcShip.KW, (float) net.indcomplex.naval.NpcShip.KL}); }
    public static ShipRenderer<net.indcomplex.naval.WarShip> warship(EntityRendererProvider.Context c) { return new ShipRenderer<>(c, WarshipModel::render, 14f, 0.012f, e -> 1.0); }
    public static ShipRenderer<CargoFreighter> freighter(EntityRendererProvider.Context c) { return new ShipRenderer<>(c, FreighterModel::render, 12f, 0.015f, e -> net.indcomplex.naval.CargoFreighter.K); }
}
