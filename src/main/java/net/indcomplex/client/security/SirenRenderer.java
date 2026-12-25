/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.security;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.security.AlarmSirenBlock;
import net.indcomplex.security.AlarmSirenBlockEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** Spinning beacon + glare inside the siren dome while it is active. */
public class SirenRenderer implements BlockEntityRenderer<AlarmSirenBlockEntity> {
    public SirenRenderer(BlockEntityRendererProvider.Context c) {}
    @Override
    public void render(AlarmSirenBlockEntity be, float pt, PoseStack ps, MultiBufferSource b, int light, int overlay) {
        if (!be.getBlockState().getValue(AlarmSirenBlock.ACTIVE)) return;
        float t = (be.getLevel().getGameTime() + pt) * 14f;
        boolean on = ((int) (t / 90f)) % 2 == 0 || true;
        RenderCtx c = new RenderCtx(ps, b, light);
        c.sprite("indcomplex:block/security/siren_red").glow(true);
        c.push().rotate(1, t, 8, 0, 8);
        c.box(7.4f, 6, 4.2f, 8.6f, 10, 11.8f);   // reflector paddle
        c.box(4.2f, 6, 7.4f, 11.8f, 10, 8.6f);
        c.pop();
        c.sprite("indcomplex:block/security/led_red").glow(true);
        c.box(6.5f, 7, 6.5f, 9.5f, 9.5f, 9.5f);
    }
    @Override public boolean shouldRenderOffScreen(AlarmSirenBlockEntity be) { return false; }
}
