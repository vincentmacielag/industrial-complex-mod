/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.site.PieceBE;
import net.indcomplex.space.site.PieceBlock;
import net.indcomplex.space.site.PieceReg;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Near pieces: the big shape is drawn by the block itself. Far or unloaded ones are drawn by SpaceScene. */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PieceRenderers {
    private PieceRenderers() {}

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(PieceReg.BE.get(), ctx -> new Near());
    }

    private static final class Near implements BlockEntityRenderer<PieceBE> {
        @Override public void render(PieceBE be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
            if (!Draw.on() || be.getLevel() == null || be.getLevel().dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
            var pos = be.getBlockPos();
            if (!Draw.blockDraws(pos) || !(be.getBlockState().getBlock() instanceof PieceBlock b)) return;
            SiteRec r = SpaceClient.PIECES.get(pos);
            // the block's own cell may be dark inside, so take the light a little higher up
            int lit = Draw.light(pos.above(2).getCenter(), 0);
            PieceDraw.draw(pose, buffers, lit, pos, b.piece, be.getBlockState().getValue(PieceBlock.FACING), r == null ? "" : r.owner(), null, 0, partial);
        }
        @Override public boolean shouldRenderOffScreen(PieceBE be) { return true; }
        @Override public int getViewDistance() { return 1024; }
        @Override public AABB getRenderBoundingBox(PieceBE be) {
            var p = be.getBlockPos();
            if (be.getBlockState().getBlock() instanceof PieceBlock b && b.piece.equals(net.indcomplex.space.Big.TOWER))
                return new AABB(p.getX() - 24, p.getY(), p.getZ() - 24, p.getX() + 25, p.getY() + 95, p.getZ() + 25);
            return new AABB(p.getX() - 6, p.getY(), p.getZ() - 6, p.getX() + 7, p.getY() + 20, p.getZ() + 7);
        }
    }
}
