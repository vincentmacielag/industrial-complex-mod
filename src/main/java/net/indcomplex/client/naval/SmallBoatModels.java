/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.LifeRaftEntity;
import net.indcomplex.naval.RhibEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;

/** Procedural RenderCtx models for deployable RHIBs and inflatable Life Rafts. */
public final class SmallBoatModels {
    private SmallBoatModels() {}

    public static ShipRenderer<RhibEntity> rhibRenderer(EntityRendererProvider.Context c) {
        return new ShipRenderer<>(c, SmallBoatModels::renderRhib, 6f, 0.035f);
    }

    public static ShipRenderer<LifeRaftEntity> raftRenderer(EntityRendererProvider.Context c) {
        return new ShipRenderer<>(c, SmallBoatModels::renderRaft, 4f, 0.045f);
    }

    private static void renderRhib(RhibEntity b, RenderCtx r, float pt) {
        float prop = Mth.lerp(pt, b.prevPropAngle, b.propAngle);
        float recoil = Mth.lerp(pt, b.prevRecoil, b.recoil);
        float gYaw = Mth.lerp(pt, b.prevGunYaw, b.gunYaw);
        float gPitch = Mth.lerp(pt, b.prevGunPitch, b.gunPitch);
        int hullTint = b.hurtFlash > 0 ? 0xFFFFD8CC : 0xFF545E6A;
        int tubeTint = b.hurtFlash > 0 ? 0xFFFFD8CC : 0xFF2E343C;

        // Rigid V-hull floor & transom
        r.sprite("paint_light").tint(hullTint);
        r.box(-14, 0, -44, 14, 7, 36);
        r.box(-10, 1, 36, 10, 8, 48);
        r.box(-5, 2, 48, 5, 9, 54);
        // Non-slip deck
        r.sprite("concrete").tint(0xFF424A52).box(-13, 7, -42, 13, 8.2f, 36).noTint();
        // Dark inflatable sponson tubes along both sides & curving around bow
        r.sprite("rubber_black").tint(tubeTint);
        r.cylinder(2, -16.5f, 9.5f, -4, 4.8f, 82f, 8);
        r.cylinder(2, 16.5f, 9.5f, -4, 4.8f, 82f, 8);
        r.box(-15, 5.5f, 36, 15, 14, 45);
        r.box(-10, 6.5f, 45, 10, 14.5f, 52);
        r.box(-6, 7.5f, 52, 6, 14.5f, 56);
        // Grab ropes & orange rescue stripe on sponsons
        r.sprite("paint_red").tint(0xFFD96428).box(-21.5f, 10, -28, -21f, 12, 24).box(21f, 10, -28, 21.5f, 12, 24).noTint();
        // Center steering console + windshield
        r.sprite("paint_light").tint(hullTint).box(-7, 8, -14, 7, 23, -2);
        r.sprite("control_screen").glow(true).box(-4.5f, 19, -14.2f, 4.5f, 22, -13.6f).glow(false);
        r.sprite("glass").noTint().box(-6.5f, 23, -4, 6.5f, 29, -2.5f);
        // Aft A-frame radar arch + strobe
        r.sprite("steel_bare").noTint()
                .box(-14, 11, -38, -12, 33, -36).box(12, 11, -38, 14, 33, -36)
                .box(-14, 32, -38, 14, 34, -36);
        r.sprite("paint_yellow").glow(true).box(-1.5f, 34, -38, 1.5f, 36.5f, -35.5f).glow(false);
        // Twin outboard motors with spinning props
        for (int s = -1; s <= 1; s += 2) {
            float x = s * 7.5f;
            r.sprite("paint_dark").noTint().box(x - 2.6f, 6, -50, x + 2.6f, 19, -44);
            r.sprite("carbon").box(x - 1.0f, -3, -48.5f, x + 1.0f, 6, -45.5f);
            r.push().rotate(2, prop * s, x, -2, -49f);
            r.sprite("steel_bare").box(x - 3.8f, -2.5f, -49.4f, x + 3.8f, -1.5f, -48.8f)
                    .box(x - 0.5f, -5.8f, -49.4f, x + 0.5f, 1.8f, -48.8f);
            r.pop();
        }
        // Bow pintle-mounted machine gun
        float gz = 34f, gy = 16f;
        r.sprite("steel_bare").cylinder(1, 0, gy - 4, gz, 1.8f, 8, 6);
        r.push().rotate(1, -gYaw, 0, gy, gz);
        r.push().rotate(0, gPitch, 0, gy + 2, gz);
        r.push().translate(0, 0, -recoil * 2.2f);
        r.sprite("carbon").box(-1.5f, gy, gz - 5, 1.5f, gy + 3.5f, gz + 5);
        r.sprite("steel_bare").cylinder(2, 0, gy + 2, gz + 12, 0.8f, 14, 6);
        r.pop();
        if (recoil > 0.35f) r.sprite("flame").glow(true).box(-1.2f, gy + 0.8f, gz + 19, 1.2f, gy + 3.2f, gz + 24).glow(false);
        r.pop().pop();
        r.noTint().glow(false);
    }

    private static void renderRaft(LifeRaftEntity b, RenderCtx r, float pt) {
        int orange = b.hurtFlash > 0 ? 0xFFFFE0D0 : 0xFFFF6E1A;
        // Buoyant octagonal-style orange inflatable floor & double perimeter tubes
        r.sprite("rubber_black").tint(0xFF282E34).box(-18, 0, -18, 18, 3.5f, 18).noTint();
        r.sprite("paint_red").tint(orange);
        // Perimeter pontoons (lower + upper)
        r.box(-22, 1.5f, -16, -15, 11.5f, 16);
        r.box(15, 1.5f, -16, 22, 11.5f, 16);
        r.box(-16, 1.5f, -22, 16, 11.5f, -15);
        r.box(-16, 1.5f, 15, 16, 11.5f, 22);
        // High-visibility canopy arches + partial roof (open entry on front/back so seated players are visible)
        r.box(-19, 11.5f, -14, -15.5f, 24, 14);
        r.box(15.5f, 11.5f, -14, 19, 24, 14);
        r.box(-17, 23, -15, 17, 26.5f, 15);
        // High-vis reflective white/yellow SOLAS strips on canopy
        r.sprite("paint_white").noTint()
                .box(-17.5f, 26.5f, -11, 17.5f, 27.1f, -8)
                .box(-17.5f, 26.5f, 8, 17.5f, 27.1f, 11);
        // Flashing distress strobe light on top of canopy!
        boolean flash = (b.tickCount % 20) < 6;
        r.sprite("paint_yellow").glow(flash).tint(flash ? 0xFFFFFF88 : 0xFF887733)
                .box(-1.6f, 26.8f, -1.6f, 1.6f, 29.2f, 1.6f).glow(false).noTint();
    }
}
