/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.law;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.VehicleMeshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.law.PoliceCar;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Police sedan (1:1, ~4.8 m) and SWAT van with a flashing red/blue light bar, working wheels, night headlight beams. */
public class CarRenderer extends EntityRenderer<PoliceCar> {
    static final String P = "paint_white", GLASS = "glass";
    static final String TIRE = "indcomplex:block/vehicle/tire";
    public CarRenderer(EntityRendererProvider.Context c) { super(c); this.shadowRadius = 1.0f; }
    @Override public ResourceLocation getTextureLocation(PoliceCar e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
    @Override public boolean shouldRender(PoliceCar e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return net.indcomplex.client.Cull.visible(e, f, x, y, z, 6, 160); }

    @Override
    public void render(PoliceCar e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(e, yaw, pt, ps, buf, light);
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        RenderCtx r = new RenderCtx(ps, buf, light);
        float spin = Mth.lerp(pt, e.prevWheel, e.wheelRotation()), steer = Mth.lerp(pt, e.prevSteer, e.steerAngle());
        long t = e.level().getGameTime();
        boolean flash = e.siren();
        int phase = (int) ((t + (e.getId() * 3)) % 12);
        boolean redOn = flash && (phase < 2 || (phase >= 4 && phase < 6)), blueOn = flash && ((phase >= 6 && phase < 8) || (phase >= 10));
        boolean night = e.level().isNight() || e.level().getRainLevel(pt) > 0.5f;
        if (e.isVan()) van(e, r, spin, steer, redOn, blueOn, night); else sedan(e, r, spin, steer, redOn, blueOn, night);
        if (e.hp() < 40) { /* damage smoke is done by particles on the entity */ }
        ps.popPose();
    }

    static void box(RenderCtx r, String s, int c, float x0, float y0, float z0, float x1, float y1, float z1) { r.sprite(s).tint(c).box(x0, y0, z0, x1, y1, z1); }
    static void lamp(RenderCtx r, int c, float x0, float y0, float z0, float x1, float y1, float z1) { r.sprite(P).tint(c).glow(true).box(x0, y0, z0, x1, y1, z1); r.glow(false); }
    static void glass(RenderCtx r, int c, float x0, float y0, float z0, float x1, float y1, float z1) { r.sprite(GLASS).tint(c).box(x0, y0, z0, x1, y1, z1); }
    static void wheel(RenderCtx r, float x, float y, float z, float rad, float w, float spin, float steer) {
        if (VehicleMeshes.wheel(r, rad > 6 ? "wheel_truck" : "wheel_car", rad > 6 ? 8.4f : 5.4f, x, y, z, rad, spin, steer, x < 0 ? -1 : 1, false)) return;
        r.push().translate(x, y, z);
        r.rotate(1, steer, 0, 0, 0);
        r.rotate(0, spin, 0, 0, 0);
        r.noTint().sprite(TIRE).cylinder(0, 0, 0, 0, rad, w, 14);
        for (int i = 0; i < 14; i++) { r.push().rotate(0, i * (360f / 14), 0, 0, 0); r.sprite(TIRE).tint(0xFFB0B0B8).box(-w / 2 - .05f, rad - .25f, -rad * .14f, w / 2 + .05f, rad + .5f, rad * .14f); r.pop(); }
        r.sprite("chrome").tint(0xFFB8BEC8).cylinder(0, Math.signum(x) * (w / 2 + 0.1f) * .6f, 0, 0, rad * .58f, w * .9f, 10);
        for (int i = 0; i < 5; i++) { r.push().rotate(0, i * 72f, 0, 0, 0); r.sprite("steel_bare").tint(0xFF50565E).box(Math.signum(x) * (w / 2 + .1f) - .4f, rad * .32f, -.5f, Math.signum(x) * (w / 2 + .1f) + .4f, rad * .45f, .5f); r.pop(); }
        r.pop(); r.noTint();
    }
    static void beam(RenderCtx r, float x, float y, float z, float len, float spread) {
        r.push().sprite(GLASS).tint(0xFFFFF0B0).glow(true);
        for (int i = 0; i < 3; i++) r.cone(2, x, y, z + len / 2, 0.8f + i * 0.5f, spread * (0.45f + i * 0.28f), len, 10);
        r.glow(false).pop().noTint();
    }
    static void lightBar(RenderCtx r, float y, float z0, float z1, float hw, boolean red, boolean blue, int id) {
        box(r, "paint_dark", 0xFF202226, -hw - 1, y, z0, hw + 1, y + 1.2f, z1);
        int rc = red ? 0xFFFF2020 : 0xFF5A0A0A, bc = blue ? 0xFF2050FF : 0xFF0A1448;
        r.sprite(P).tint(rc).glow(red).box(-hw, y + 1.2f, z0 + 0.5f, 0, y + 3.6f, z1 - 0.5f); r.glow(false);
        r.sprite(P).tint(bc).glow(blue).box(0, y + 1.2f, z0 + 0.5f, hw, y + 3.6f, z1 - 0.5f); r.glow(false);
        box(r, "paint_dark", 0xFF202226, -hw - .5f, y + 3.6f, z0 + .3f, hw + .5f, y + 4.2f, z1 - .3f);
        if (red || blue) {                                               // light glow halo
            r.sprite(GLASS).tint(red ? 0x70FF2020 : 0x702050FF).glow(true);
            float cx = red ? -hw / 2 : hw / 2;
            r.box(cx - hw * 0.9f, y - 1, z0 - 3, cx + hw * 0.9f, y + 6, z1 + 3); r.glow(false).noTint();
        }
    }

    void sedan(PoliceCar e, RenderCtx r, float spin, float steer, boolean red, boolean blue, boolean night) {
        int BLK = 0xFF15171B, WHT = 0xFFE8EAEE, GRY = 0xFF9AA0A8;
        Mesh m = VehicleMeshes.cars();
        if (m != null) {
            boolean far = VehicleMeshes.far(r);
            VehicleMeshes.body(r, m, "sedan", 0xFF22252B, night || red || blue, false);
            MeshDraw.part(r, m, far, "cop_doors", WHT, false);
            MeshDraw.part(r, m, far, "cop_stripe", 0xFF1A3C9A, false);
            MeshDraw.part(r, m, far, "cop_bar");
            for (int s = -1; s <= 1; s += 2) { wheel(r, 12.3f * s, 5.4f, 24, 5.4f, 5, spin, steer); wheel(r, 12.3f * s, 5.4f, -23, 5.4f, 5, spin, 0); }
            if (red || blue) { lamp(r, red ? 0xFFFF2020 : 0xFF2050FF, -5, 12.4f, 37.4f, -2, 13.4f, 38.2f); lamp(r, blue ? 0xFF2050FF : 0xFFFF2020, 2, 12.4f, 37.4f, 5, 13.4f, 38.2f); }
            lightBar(r, 24.7f, -2, 4, 10, red, blue, e.getId());
            VehicleMeshes.glass(r, m, "sedan");
            if (night || e.siren()) { beam(r, -10, 11.6f, 39, 70, 13); beam(r, 10, 11.6f, 39, 70, 13); }
            return;
        }
        // lower body + sills
        box(r, "paint_dark", BLK, -15, 5.5f, -38, 15, 14, 38);
        box(r, P, WHT, -15.2f, 7, -17, 15.2f, 14, 17);                       // white doors
        box(r, P, WHT, -15.1f, 14, -17, 15.1f, 15, 17);
        box(r, "paint_dark", BLK, -13.5f, 14, 17, 13.5f, 17, 38);          // hood
        box(r, "paint_dark", BLK, -13, 14, -38, 13, 17, -22);              // trunk
        // cabin
        glass(r, 0xB0203038, -12.6f, 15, -19, 12.6f, 26, 17);
        box(r, P, WHT, -13, 26, -21, 13, 27.6f, 15);                        // roof
        for (int s = -1; s <= 1; s += 2) { box(r, "paint_dark", BLK, 12.4f * s - .6f, 15, 14, 12.4f * s + .6f, 26.2f, 17); box(r, "paint_dark", BLK, 12.4f * s - .6f, 15, -21, 12.4f * s + .6f, 26.2f, -18); box(r, "paint_dark", BLK, 12.4f * s - .5f, 15, -1.5f, 12.4f * s + .5f, 26, 0f); }
        box(r, "paint_dark", BLK, -11, 15, 17, 11, 16, 20);
        // police text-ish stripe and gold badge block
        box(r, "paint_dark", 0xFF1A3C9A, -15.3f, 10, -12, 15.3f, 11.2f, 12);
        for (int s = -1; s <= 1; s += 2) box(r, P, 0xFFD0A028, 15.35f * s - (s < 0 ? .1f : 0), 8.3f, -3, 15.35f * s + (s > 0 ? .1f : 0), 9.6f, 3);
        // bumpers + push bar
        box(r, "paint_dark", 0xFF2A2D33, -14.5f, 5, 37, 14.5f, 9, 39.5f); box(r, "paint_dark", 0xFF2A2D33, -14.5f, 5, -39.5f, 14.5f, 9, -37);
        box(r, "steel_bare", 0xFF40454C, -9, 5.5f, 39.5f, 9, 11, 41);
        // lamps
        lamp(r, 0xFFFFF4C8, -13, 10.5f, 38, -8, 13.5f, 38.8f); lamp(r, 0xFFFFF4C8, 8, 10.5f, 38, 13, 13.5f, 38.8f);
        lamp(r, 0xFFE02020, -14, 11, -38.8f, -8, 13.5f, -38); lamp(r, 0xFFE02020, 8, 11, -38.8f, 14, 13.5f, -38);
        box(r, "vent_grille", 0xFF30343A, -6, 8, 38, 6, 11, 38.4f);
        // mirrors
        for (int s = -1; s <= 1; s += 2) box(r, "paint_dark", BLK, 15 * s - 1.2f, 18.5f, 11, 15 * s + 1.2f, 21, 13.5f);
        // wing: flashing wig-wag lamps in grille + under mirrors + rear deck lights
        if (red || blue) { lamp(r, red ? 0xFFFF2020 : 0xFF2050FF, -12, 13.5f, 37.8f, -9, 14.6f, 38.6f); lamp(r, blue ? 0xFF2050FF : 0xFFFF2020, 9, 13.5f, 37.8f, 12, 14.6f, 38.6f); }
        lightBar(r, 27.6f, -2, 6, 10, red, blue, e.getId());
        // wheels
        for (int s = -1; s <= 1; s += 2) { wheel(r, 14f * s, 5.6f, 24, 5.6f, 4.5f, spin, steer); wheel(r, 14f * s, 5.6f, -24, 5.6f, 4.5f, spin, 0); }
        if (night || e.siren()) { beam(r, -10, 12, 39, 70, 13); beam(r, 10, 12, 39, 70, 13); }
    }

    void van(PoliceCar e, RenderCtx r, float spin, float steer, boolean red, boolean blue, boolean night) {
        int BLK = 0xFF16181C, NAVY = 0xFF1C2230, GRY = 0xFF9AA0A8;
        if (VehicleMeshes.cars() != null) {
            VehicleMeshes.body(r, VehicleMeshes.cars(), "copvan", 0xFF2A3348, night || red || blue, false);
            for (int s = -1; s <= 1; s += 2) {
                box(r, P, 0xFFE8EAEE, 15.9f * s, 14.4f, -40, 16.1f * s, 17, 2);
                box(r, "paint_dark", 0xFF1A3C9A, 15.9f * s, 18, -40, 16.1f * s, 19, 2);
                wheel(r, 13.2f * s, 6f, 26, 6f, 5.4f, spin, steer); wheel(r, 13.2f * s, 6f, -26, 6f, 5.4f, spin, 0);
            }
            lightBar(r, 35.6f, 0, 6, 11, red, blue, e.getId());
            lightBar(r, 42.8f, -38, -32, 12, blue, red, e.getId());
            if (night || e.siren()) { beam(r, -11, 13.8f, 43, 72, 14); beam(r, 11, 13.8f, 43, 72, 14); }
            return;
        }
        box(r, "paint_dark", NAVY, -16, 6, -44, 16, 20, 44);
        box(r, "paint_dark", NAVY, -15, 20, -44, 15, 43, -6);               // box body
        box(r, "paint_dark", NAVY, -14, 20, -6, 14, 29, 18);                // cab roof line
        box(r, "paint_dark", NAVY, -14.5f, 14, 18, 14.5f, 22, 44);          // hood
        glass(r, 0xB0203038, -13.5f, 22, 17, 13.5f, 33, 21);               // windshield
        glass(r, 0xB0203038, -14.2f, 24, 2, 14.2f, 32, 17);                // cab side glass
        box(r, "paint_dark", NAVY, -14, 33, -6, 14, 34.2f, 20);
        box(r, P, 0xFFE8EAEE, -16.1f, 14, -30, 16.1f, 20.5f, -8);           // white stripe
        box(r, "paint_dark", 0xFF1A3C9A, -16.2f, 21, -42, 16.2f, 23, -8);
        box(r, "steel_bare", 0xFF40454C, -9, 6, 44, 9, 13, 46); box(r, "paint_dark", 0xFF2A2D33, -15.5f, 5.5f, 43, 15.5f, 9.5f, 45.5f);
        box(r, "steel_bare", 0xFF3A3F46, -10, 24, -44.5f, 10, 41, -43.5f);   // rear doors
        box(r, "paint_dark", BLK, -0.3f, 24, -45, 0.3f, 41, -43.8f);
        lamp(r, 0xFFFFF4C8, -14, 14, 44, -9, 17, 44.8f); lamp(r, 0xFFFFF4C8, 9, 14, 44, 14, 17, 44.8f);
        lamp(r, 0xFFE02020, -14.5f, 14, -44.8f, -11, 20, -44); lamp(r, 0xFFE02020, 11, 14, -44.8f, 14.5f, 20, -44);
        for (int s = -1; s <= 1; s += 2) { box(r, "paint_dark", BLK, 16 * s - 1.2f, 25, 19, 16 * s + 1.2f, 30, 22); box(r, P, 0xFFD0A028, 16.1f * s - (s < 0 ? .1f : 0), 14.5f, -4, 16.1f * s + (s > 0 ? .1f : 0), 18, 4); }
        lightBar(r, 34.2f, 6, 14, 11, red, blue, e.getId());
        lightBar(r, 43f, -34, -28, 12, blue, red, e.getId());
        for (int s = -1; s <= 1; s += 2) { wheel(r, 15.5f * s, 6.6f, 28, 6.6f, 5.5f, spin, steer); wheel(r, 15.5f * s, 6.6f, -26, 6.6f, 5.5f, spin, 0); }
        if (night || e.siren()) { beam(r, -11, 15.5f, 45, 72, 14); beam(r, 11, 15.5f, 45, 72, 14); }
    }
}
