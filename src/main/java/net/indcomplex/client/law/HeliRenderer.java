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
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.vehicles.AirMesh;
import net.indcomplex.law.PoliceHeli;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Police helicopter: dark blue/white airframe, spinning rotors, skids, nose searchlight whose beam really points at the target. */
public class HeliRenderer extends EntityRenderer<PoliceHeli> {
    public HeliRenderer(EntityRendererProvider.Context c) { super(c); this.shadowRadius = 0f; }
    @Override public ResourceLocation getTextureLocation(PoliceHeli e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
    @Override public boolean shouldRender(PoliceHeli e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return net.indcomplex.client.Cull.visible(e, f, x, y, z, 10, 320); }

    @Override
    public void render(PoliceHeli e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(e, yaw, pt, ps, buf, light);
        ps.pushPose();
        ps.translate(0, 1.0, 0);
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        float tilt = Mth.lerp(pt, e.tiltO, e.tilt);
        ps.mulPose(Axis.XP.rotationDegrees(tilt));
        RenderCtx r = new RenderCtx(ps, buf, light);
        Mesh m = AirMesh.get("air_heli_civil");
        if (m != null) mesh(e, r, pt, m); else boxes(e, r, pt);
        ps.popPose();

        if (e.beamOn()) {
            // the beam is in world space: from the lamp to the lit spot (pointing is computed from the entity position, not the model frame)
            double dx = e.beamX - Mth.lerp(pt, e.xo, e.getX()), dy = e.beamY - (Mth.lerp(pt, e.yo, e.getY()) + 0.3), dz = e.beamZ - Mth.lerp(pt, e.zo, e.getZ());
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len > 2 && len < 80) {
                ps.pushPose();
                ps.translate(0, 0.3, 0);
                ps.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(dx, dz))));
                ps.mulPose(Axis.XP.rotationDegrees((float) -Math.toDegrees(Math.asin(dy / len))));
                RenderCtx b = new RenderCtx(ps, buf, light);
                b.sprite("glass").tint(0x55FFF4C0).glow(true);
                float L = (float) len * 16f;
                for (int i = 0; i < 3; i++) b.cone(2, 0, 0, L / 2, 1.2f + i * 1.4f, (L * 0.11f) * (0.5f + i * 0.28f), L, 12);
                b.glow(false);
                ps.popPose();
            }
        }
    }

    /** The light helicopter in police colours, 18 px lower so the skids and the rotor sit where the old ones did. */
    private static void mesh(PoliceHeli e, RenderCtx r, float pt, Mesh m) {
        boolean far = AirMesh.far(e, 10);
        float rot = Mth.lerp(pt, e.rotorO, e.rotor);
        r.push().translate(0, -18, 0);
        AirMesh.part(r, m, far, "body");
        AirMesh.part(r, m, far, "skin", 0xFF1E2B4E, false);
        AirMesh.part(r, m, far, "trim", 0xFFF2F5FA, false);
        AirMesh.crew(r, 6.6f, 9.1f, 17); AirMesh.crew(r, -6.6f, 9.1f, 17);
        AirMesh.badge(r, 11.9f, 6.4f, -7, 0.9f, 0xFF2050C0);
        AirMesh.tail(r, m, far, rot * 0.65f, 2.3f, 31, -62, 8);
        AirMesh.rotor(r, m, far, -rot, 1, 45.6f, -4, 4, 58, 4.4f, false);
        // framed under-belly red/blue police strobe pod
        boolean f = (e.tickCount / 5) % 2 == 0;
        CarRenderer.box(r, "paint_dark", 0xFF1A1E24, -5.6f, 3.6f, 9.6f, 5.6f, 4.3f, 13.4f);
        CarRenderer.box(r, "paint_dark", 0xFF1A1E24, -0.5f, 2.7f, 9.8f, 0.5f, 3.8f, 13.2f);
        CarRenderer.lamp(r, f ? 0xFFFF2020 : 0xFF501010, -5.2f, 2.8f, 10.0f, -0.6f, 3.8f, 13.0f);
        CarRenderer.lamp(r, f ? 0xFF101850 : 0xFF2050FF, 0.6f, 2.8f, 10.0f, 5.2f, 3.8f, 13.0f);
        // tail fin anti-collision beacon housing + strobe
        CarRenderer.box(r, "paint_dark", 0xFF242830, -0.8f, 40.3f, -70.4f, 0.8f, 41.1f, -67.6f);
        CarRenderer.lamp(r, 0xFFE82020, -0.55f, 41.1f, -70.0f, 0.55f, 42.1f, -68.0f);
        // chin Nightsun searchlight pod with gimbal bracket, cooling bezel, and lens
        CarRenderer.box(r, "paint_dark", 0xFF22262E, -2.5f, 3.8f, 18.8f, 2.5f, 5.0f, 22.8f);
        r.sprite("steel_bare").tint(0xFF424852).cylinder(2, 0, 2.7f, 21.0f, 2.0f, 4.8f, 10);
        r.sprite("paint_dark").tint(0xFF1C2026).cylinder(2, 0, 2.7f, 23.5f, 2.2f, 0.8f, 10);
        r.sprite("paint_white").tint(e.beamOn() ? 0xFFFFFFE8 : 0xFF686E74).glow(e.beamOn()).cylinder(2, 0, 2.7f, 23.85f, 1.7f, 0.3f, 10).glow(false);
        // nose-mounted FLIR / EO gimbal camera turret under the chin
        CarRenderer.box(r, "paint_dark", 0xFF1D2128, -2.0f, 4.4f, 25.0f, 2.0f, 5.6f, 27.4f);
        CarRenderer.box(r, "steel_bare", 0xFF3A4048, -2.1f, 2.4f, 25.6f, -1.4f, 4.6f, 26.8f);
        CarRenderer.box(r, "steel_bare", 0xFF3A4048, 1.4f, 2.4f, 25.6f, 2.1f, 4.6f, 26.8f);
        r.sprite("paint_dark").tint(0xFF232830).cylinder(0, 0, 2.6f, 26.2f, 1.65f, 2.8f, 10);
        r.sprite("glass").tint(0xE0182430).box(-1.0f, 1.9f, 27.6f, 1.0f, 3.3f, 27.95f);
        r.sprite("control_screen").tint(0xFF4A7898).box(-0.7f, 2.2f, 27.85f, 0.2f, 3.0f, 28.05f);
        r.noTint();
        AirMesh.part(r, m, far, "glass");
        r.pop();
    }

    private static void boxes(PoliceHeli e, RenderCtx r, float pt) {
        int NAVY = 0xFF1B2540, WHT = 0xFFE8EAEE;
        CarRenderer.box(r, "paint_dark", NAVY, -11, -8, -12, 11, 14, 22);                 // cabin pod
        CarRenderer.box(r, "paint_dark", NAVY, -9, -8, 22, 9, 8, 30);                     // nose cone
        CarRenderer.box(r, "paint_dark", NAVY, -6, -6, 30, 6, 4, 33);
        CarRenderer.box(r, CarRenderer.P, WHT, -11.1f, 2, -10, 11.1f, 5, 20);             // white band
        CarRenderer.glass(r, 0xB0304858, -9.5f, 3, 20, 9.5f, 13, 31);                      // canopy
        CarRenderer.glass(r, 0xB0304858, -11.2f, 4, 2, 11.2f, 13, 18);                     // side windows
        CarRenderer.box(r, "paint_dark", NAVY, -8, 14, -10, 8, 18, 16);                    // roof / engine cowl
        CarRenderer.box(r, "paint_dark", NAVY, -5, 18, -4, 5, 21, 6);                      // rotor mast housing
        // tail boom, tapering
        for (int i = 0; i < 8; i++) { float z0 = -12 - i * 9, z1 = z0 - 9.2f, w = 4.5f - i * 0.35f, h = 6.5f - i * 0.5f; CarRenderer.box(r, "paint_dark", NAVY, -w, 4 - h / 2, z1, w, 4 + h / 2, z0); }
        CarRenderer.box(r, CarRenderer.P, WHT, -1, 3, -86, 1, 17, -76);                    // fin
        CarRenderer.box(r, "paint_dark", NAVY, -9, 9, -80, 9, 10, -75);                    // stabilizer
        // skids
        for (int s = -1; s <= 1; s += 2) {
            CarRenderer.box(r, "steel_bare", 0xFF2A2D33, 9 * s - 0.8f, -18, -16, 9 * s + 0.8f, -17, 26);
            CarRenderer.box(r, "steel_bare", 0xFF2A2D33, 9 * s - 0.7f, -17, 10, 9 * s + 0.7f, -8, 11.5f);
            CarRenderer.box(r, "steel_bare", 0xFF2A2D33, 9 * s - 0.7f, -17, -8, 9 * s + 0.7f, -8, -6.5f);
        }
        // main rotor + tail rotor
        float rot = Mth.lerp(pt, e.rotorO, e.rotor);
        r.push().rotate(1, rot, 0, 21.5f, 0);
        for (int b = 0; b < 4; b++) { r.push().rotate(1, b * 90f, 0, 21.5f, 0); CarRenderer.box(r, "paint_dark", 0xFF14161A, -1.4f, 21, 2, 1.4f, 21.8f, 74); r.pop(); }
        r.pop();
        r.push().rotate(0, rot * 1.7f, 2.5f, 12, -84);
        for (int b = 0; b < 2; b++) { r.push().rotate(0, b * 90f, 2.5f, 12, -84); CarRenderer.box(r, "paint_dark", 0xFF14161A, 2.6f, 11.2f, -85, 3.2f, 12.8f, -75.5f - 0); CarRenderer.box(r, "paint_dark", 0xFF14161A, 2.6f, 7, -84.4f, 3.2f, 17, -83.6f); r.pop(); }
        r.pop();
        // position lights + flashing red/blue
        long t = e.level().getGameTime();
        boolean f = (t / 5) % 2 == 0;
        CarRenderer.lamp(r, f ? 0xFFFF2020 : 0xFF501010, -11.6f, 9, -2, -10.9f, 11, 2);
        CarRenderer.lamp(r, f ? 0xFF101850 : 0xFF2050FF, 10.9f, 9, -2, 11.6f, 11, 2);
        CarRenderer.lamp(r, 0xFFE02020, -1, 17, -86.5f, 1, 19, -85.5f);
        // searchlight lamp under the nose
        CarRenderer.box(r, "steel_bare", 0xFF50565E, -2.5f, -11, 18, 2.5f, -8, 24);
        CarRenderer.lamp(r, e.beamOn() ? 0xFFFFFFE0 : 0xFF707060, -2, -11.6f, 19, 2, -11, 23);
    }
}
