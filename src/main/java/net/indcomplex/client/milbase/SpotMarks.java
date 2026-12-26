/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.milbase;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** The spots' numbers in the world: free and troubled ones within 48 blocks, while the Base page is open and for a minute after "Show in world". */
final class SpotMarks {
    private SpotMarks() {}
    private static final double FAR = 48;
    static long until;

    static void show() { until = System.currentTimeMillis() + 60_000; }

    static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.level.dimension() != Level.OVERWORLD) return;
        if (!(mc.screen instanceof BaseScreen) && System.currentTimeMillis() > until) return;
        ListTag spots = BaseClient.last.getList("spots", Tag.TAG_COMPOUND);
        if (spots.isEmpty()) return;
        PoseStack ps = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        var buf = mc.renderBuffers().bufferSource();
        for (int i = 0; i < spots.size(); i++) {
            CompoundTag s = spots.getCompound(i);
            double x = s.getInt("x") + 0.5, y = s.getInt("y"), z = s.getInt("z") + 0.5;
            if (cam.distanceToSqr(x, y, z) > FAR * FAR) continue;
            int look = BaseScreen.look(s);
            boolean aimed = mc.screen == null && aimed(mc, x, y + 0.7, z);
            if (look == BaseScreen.GREEN && !aimed) continue;
            ps.pushPose();
            ps.translate(x - cam.x, y - cam.y, z - cam.z);
            LevelRenderer.renderLineBox(ps, buf.getBuffer(RenderType.lines()), -0.45, 0.02, -0.45, 0.45, 0.12, 0.45, (look >> 16 & 255) / 255f, (look >> 8 & 255) / 255f, (look & 255) / 255f, 1f);
            ps.translate(0, 1.5, 0);
            ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            float k = (float) Math.max(0.03, Math.min(0.09, 0.0045 * Math.sqrt(cam.distanceToSqr(x, y, z))));
            ps.scale(k, -k, k);
            String text = (i + 1) + (aimed ? "  " + s.getString("label") : "");
            mc.font.drawInBatch(text, -mc.font.width(text) / 2f, 0, look, false, ps.last().pose(), buf, Font.DisplayMode.SEE_THROUGH, 0xA0000000, 0xF000F0);
            ps.popPose();
        }
        buf.endBatch();
    }
    private static boolean aimed(Minecraft mc, double x, double y, double z) {
        Vec3 to = new Vec3(x, y, z).subtract(mc.player.getEyePosition());
        return to.normalize().dot(mc.player.getViewVector(1f)) > 0.995;
    }
}
