/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.regions;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.regions.Pumpjack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RegionsClient {
    private RegionsClient() {}

    public static void openAtlas(CompoundTag t) { Minecraft.getInstance().setScreen(new AtlasScreen(t)); }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Pumpjack.BE.get(), PumpjackRenderer::new);
    }

    /** Animated pumpjack. Model authored facing SOUTH (+z = horse head), pixel units, origin = block corner. */
    static final class PumpjackRenderer implements BlockEntityRenderer<Pumpjack.PumpBE> {
        PumpjackRenderer(BlockEntityRendererProvider.Context c) {}
        @Override public int getViewDistance() { return 128; }
        @Override public boolean shouldRenderOffScreen(Pumpjack.PumpBE be) { return true; }
        @Override public AABB getRenderBoundingBox(Pumpjack.PumpBE be) { return new AABB(be.getBlockPos()).inflate(4, 0, 4).expandTowards(0, 7, 0); }

        @Override
        public void render(Pumpjack.PumpBE be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
            if (be.getLevel() == null) return;
            var dir = be.getBlockState().getValue(Pumpjack.FACING);
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-dir.toYRot()));
            pose.translate(-0.5, 0, -0.5);
            RenderCtx r = new RenderCtx(pose, buf, light);
            long h = be.getBlockPos().asLong() * 0x9E3779B97F4A7C15L;
            double phase = ((be.getLevel().getGameTime() + pt) / 72.0 + ((h >>> 20) & 255) / 255.0) * Math.PI * 2;
            draw(r, phase);
            pose.popPose();
        }

        static void draw(RenderCtx r, double theta) {
            // skid + gearbox + motor
            r.sprite("paint_dark").box(-6, 0, -50, 22, 4, 38);
            r.sprite("cast_iron").box(2, 4, -40, 14, 20, -18);          // gearbox
            r.sprite("paint_dark").box(18, 4, -44, 30, 12, -30);        // motor
            r.sprite("paint_red").box(19, 12, -42, 29, 17, -32);
            r.sprite("chrome").box(14, 8, -40, 18, 9, -36);             // belt
            // samson post: two A-frame legs (tilted) with cross brace
            for (int side = 0; side < 2; side++) {
                float x = side == 0 ? 0 : 13;
                r.push().rotate(0, 17, x, 4, -4).sprite("paint_navy").box(x, 4, -5, x + 3, 98, -2).pop();
                r.push().rotate(0, -17, x, 4, 4).sprite("paint_navy").box(x, 4, 2, x + 3, 98, 5).pop();
                r.sprite("paint_navy").box(x - 0.5f, 40, -7, x + 3.5f, 43, 7);
            }
            r.sprite("paint_navy").box(-1, 40, -7, 17, 43, -4).box(-1, 40, 4, 17, 43, 7);
            // saddle bearing
            r.sprite("cast_iron").box(-2, 94, -3, 18, 100, 3);
            // walking beam
            double A = 0.20 * Math.sin(theta);   // radians, + lowers the horse head
            float deg = (float) Math.toDegrees(A);
            r.push().rotate(0, deg, 8, 100, 0);
            r.sprite("paint_yellow").box(5, 99, -46, 11, 107, 40);
            r.sprite("paint_navy").box(4, 107, -46, 12, 108, 40);
            // horse head: stepped arc
            r.sprite("paint_yellow");
            r.box(5, 96, 40, 11, 107, 44).box(5, 90, 44, 11, 101, 47).box(5, 83, 46, 11, 94, 49).box(5, 76, 47, 11, 87, 50);
            r.sprite("chrome").box(7, 70, 47.5f, 9, 78, 49.5f);
            // bridle cables
            r.sprite("chrome").box(7.4f, 6, 48, 8.6f, 70, 49.2f);
            r.pop();
            // tail pivot (rotates with beam) -> pitman arm to crank pin
            double sa = Math.sin(A), ca = Math.cos(A);
            double ty = 100 + 0 * ca + (-1) * 0, tz = -44;
            // tail point (y=0,z=-44) relative to pivot rotated by A about x
            double tailY = 100 + (0 * ca - (-44) * sa), tailZ = 0 + (0 * sa + (-44) * ca);
            // crank
            float cy = 16, cz = -29, cr = 8;
            double py = cy + cr * Math.sin(theta), pz = cz + cr * Math.cos(theta);
            r.push().rotate(0, (float) -Math.toDegrees(theta), 8, cy, cz);
            r.sprite("cast_iron").box(14, cy - 2, cz - 2, 17, cy + 2, cz + 2);
            r.sprite("paint_yellow").box(15, cy - 3, cz - 3, 19, cy + 3, cz + 3);
            r.pop();
            // crank arm + counterweight (opposite pin)
            r.push().rotate(0, (float) -Math.toDegrees(theta), 8, cy, cz);
            r.sprite("paint_yellow").box(16, cy + 4, cz - 10, 21, cy + 17, cz + 10).box(16, cy - 15, cz - 7, 21, cy - 3, cz + 7);
            r.pop();
            // pitman rod from crank pin to tail
            double dy = tailY - py, dz = tailZ - pz, len = Math.sqrt(dy * dy + dz * dz);
            float ang = (float) Math.toDegrees(Math.atan2(-dy, dz));
            r.push().translate(0, (float) py, (float) pz).rotate(0, ang, 0, 0, 0);
            r.sprite("chrome").box(6.5f, -1, 0, 9.5f, 1, (float) len);
            r.pop();
            // wellhead (christmas tree)
            r.sprite("cast_iron").box(5, 4, 44, 11, 10, 50).box(6.5f, 10, 45.5f, 9.5f, 16, 48.5f);
            r.sprite("paint_red").box(4, 12, 46, 12, 14, 48);
            // flowline
            r.sprite("paint_dark").box(7, 6, 50, 9, 8, 80);
        }
    }
}
