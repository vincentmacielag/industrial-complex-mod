/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.construct;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** The outline on the ground while a building or wall is being placed. Right-click confirms, left-click turns, sneak + right-click cancels. */
final class Ghost {
    private Ghost() {}
    private static CompoundTag order;
    private static net.minecraft.world.level.Level startedIn;      // "a", "firm", "what", "tier", "style"
    private static boolean wall;
    private static String label = "";
    private static int w, d, h, rot;       // site footprint
    private static long price, perCell, gate;
    private static BlockPos a, b, gateAt;
    private static long lastClick;

    static void site(CompoundTag t, String name, int width, int depth, int height, long cost) {
        stop(); startedIn = Minecraft.getInstance().level; order = t; wall = false; label = name; w = width; d = depth; h = height; price = cost;
    }
    static void wall(CompoundTag t, String name, int height, long perBlock, long gateCost) {
        stop(); startedIn = Minecraft.getInstance().level; order = t; wall = true; label = name; h = height; perCell = perBlock; gate = gateCost;
    }
    static void stop() { order = null; a = b = gateAt = null; rot = 0; }

    private static BlockPos aim() {
        var p = Minecraft.getInstance().player;
        if (p == null) return null;
        HitResult hit = p.pick(160, 1f, false);
        return hit.getType() == HitResult.Type.BLOCK ? ((BlockHitResult) hit).getBlockPos() : null;
    }

    static void input(InputEvent.InteractionKeyMappingTriggered e) {
        var mc = Minecraft.getInstance();
        if (order == null || mc.player == null || !(e.isUseItem() || e.isAttack())) return;
        e.setCanceled(true); e.setSwingHand(false);
        long now = System.currentTimeMillis();
        if (now - lastClick < 350) return;
        lastClick = now;
        if (e.isUseItem() && mc.player.isShiftKeyDown()) { stop(); mc.player.displayClientMessage(Component.literal("Placement cancelled."), true); return; }
        BlockPos at = aim();
        if (e.isAttack()) {
            if (!wall) rot = (rot + 1) & 3;
            else if (b != null) gateAt = at;
            else a = null;
            return;
        }
        if (at == null) return;
        if (!wall) {
            CompoundTag t = order.copy(); t.putInt("x", at.getX()); t.putInt("z", at.getZ()); t.putInt("rot", rot);
            ConstructClient.send(t); stop();
        } else if (a == null) a = at;
        else if (b == null) b = at;
        else {
            CompoundTag t = order.copy();
            t.putInt("x", a.getX()); t.putInt("z", a.getZ()); t.putInt("x2", b.getX()); t.putInt("z2", b.getZ());
            if (gateAt != null) t.putLong("gate", gateAt.asLong());
            ConstructClient.send(t); stop();
        }
    }

    private static int ground(int x, int z) {
        return Minecraft.getInstance().level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    static void world(RenderLevelStageEvent e) {
        if (order == null || e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var mc = Minecraft.getInstance();
        if (mc.level != startedIn) { stop(); return; }   // the marked spots are in another dimension
        BlockPos at = aim();
        if (mc.level == null || (at == null && b == null)) return;
        PoseStack ps = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        var buf = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buf.getBuffer(RenderType.lines());
        if (!wall) {
            int sx = (rot & 1) == 0 ? w : d, sz = (rot & 1) == 0 ? d : w;
            double x0 = at.getX() - sx / 2, z0 = at.getZ() - sz / 2, y = at.getY() + 1, x1 = x0 + sx, z1 = z0 + sz;
            LevelRenderer.renderLineBox(ps, vc, x0, y, z0, x1, y + h, z1, 0.3f, 0.9f, 1f, 1f);
            // the front of the building in yellow
            switch (rot) {
                case 0 -> LevelRenderer.renderLineBox(ps, vc, x0, y, z1, x1, y + 0.3, z1 + 1, 1f, 0.8f, 0.1f, 1f);
                case 1 -> LevelRenderer.renderLineBox(ps, vc, x0 - 1, y, z0, x0, y + 0.3, z1, 1f, 0.8f, 0.1f, 1f);
                case 2 -> LevelRenderer.renderLineBox(ps, vc, x0, y, z0 - 1, x1, y + 0.3, z0, 1f, 0.8f, 0.1f, 1f);
                default -> LevelRenderer.renderLineBox(ps, vc, x1, y, z0, x1 + 1, y + 0.3, z1, 1f, 0.8f, 0.1f, 1f);
            }
        } else {
            BlockPos from = a, to = b != null ? b : at;
            if (from == null) LevelRenderer.renderLineBox(ps, vc, to.getX(), to.getY() + 1, to.getZ(), to.getX() + 1, to.getY() + 1 + h, to.getZ() + 1, 0.3f, 0.9f, 1f, 1f);
            else {
                run(ps, vc, from.getX(), from.getZ(), to.getX(), from.getZ());
                run(ps, vc, to.getX(), from.getZ(), to.getX(), to.getZ());
                if (gateAt != null) LevelRenderer.renderLineBox(ps, vc, gateAt.getX() - 3, gateAt.getY() + 1, gateAt.getZ() - 3, gateAt.getX() + 4, gateAt.getY() + 1 + h, gateAt.getZ() + 4, 1f, 0.8f, 0.1f, 1f);
            }
        }
        ps.popPose();
        buf.endBatch(RenderType.lines());
    }

    /** One straight run, in pieces of 4 so that it follows the ground. */
    private static void run(PoseStack ps, VertexConsumer vc, int x0, int z0, int x1, int z1) {
        int len = Math.abs(x1 - x0) + Math.abs(z1 - z0);
        if (len == 0 || len > 300) return;
        int dx = Integer.signum(x1 - x0), dz = Integer.signum(z1 - z0);
        for (int i = 0; i <= len; i += 4) {
            int n = Math.min(3, len - i);
            int ax = x0 + dx * i, az = z0 + dz * i, bx = x0 + dx * (i + n), bz = z0 + dz * (i + n);
            int y = ground((ax + bx) / 2, (az + bz) / 2);
            LevelRenderer.renderLineBox(ps, vc, Math.min(ax, bx), y, Math.min(az, bz), Math.max(ax, bx) + 1, y + h, Math.max(az, bz) + 1, 0.3f, 0.9f, 1f, 1f);
        }
    }

    static void hud(RenderGuiEvent.Post e) {
        if (order == null) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null) return;
        String first, second;
        if (!wall) {
            first = label + "  " + ConstructClient.money(price) + "  (" + w + " x " + d + ")";
            second = "Right-click: build here. Left-click: turn. Sneak + right-click: cancel";
        } else {
            BlockPos to = b != null ? b : aim();
            int len = a == null || to == null ? 0 : Math.abs(to.getX() - a.getX()) + Math.abs(to.getZ() - a.getZ()) + 1;
            first = label + (len == 0 ? "  " + ConstructClient.money(perCell) + " per block" : "  " + len + " blocks, " + ConstructClient.money(perCell * len + gate) + " with gate");
            second = a == null ? "Right-click: first end. Sneak + right-click: cancel" : b == null ? "Right-click: other end. Left-click: start over"
                    : "Right-click: build. Left-click: put the gate here. Sneak + right-click: cancel";
        }
        var g = e.getGuiGraphics();
        int cx = g.guiWidth() / 2, y = g.guiHeight() - 70;
        g.drawCenteredString(mc.font, first, cx, y, 0xFFFFFFFF);
        g.drawCenteredString(mc.font, second, cx, y + 11, 0xFFB8C4D6);
    }
}
