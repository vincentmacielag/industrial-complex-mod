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
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.space.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** What a facility piece is doing right now, and drawing it. Used by the block renderer and by the far / feed pass. */
final class PieceDraw {
    private PieceDraw() {}

    /** The pose stack must be at the block's lowest corner. flight/t: a replayed flight, or null for the live ones. */
    static void draw(PoseStack pose, MultiBufferSource buffers, int light, BlockPos pos, String piece, Direction facing,
                     String owner, Flight replay, double replayT, float partial) {
        var lv = Minecraft.getInstance().level;
        float time = lv == null ? 0 : (lv.getGameTime() % 24000 + partial) / 20f;
        if (net.indcomplex.space.Big.ARM.equals(piece)) return;           // the block model; the swinging arms come with the tower
        if (net.indcomplex.space.Big.TOWER.equals(piece)) {
            net.indcomplex.client.space.render.big.BigRig.tower(pose, buffers, light, pos, owner, replay, replayT, partial, time);
            return;
        }
        PieceModel.State s = state(pos, piece, owner, replay, replayT, partial, time);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        // a pad set flush into the ground has its ring painted on the surrounding ground, not buried under it
        if ("landing_pad".equals(piece) && lv != null && lv.hasChunkAt(pos) && net.indcomplex.space.site.SiteNumbers.padTop(lv, pos) == 1)
            pose.translate(0, 1, 0);
        if (!"tracking_dish".equals(piece)) pose.mulPose(Axis.YP.rotationDegrees(turn(facing)));
        pose.translate(-0.5, 0, -0.5);
        RenderCtx rc = new RenderCtx(pose, buffers, light);
        if (!PieceMesh.draw(rc, piece, s, net.indcomplex.client.mesh.MeshDraw.far(pos))) PieceModel.draw(rc, piece, s);
        if ("flight_console".equals(piece)) clock(pose, buffers, owner, replay, replayT, partial);
        pose.popPose();
    }

    private static float turn(Direction d) {
        return switch (d) { case EAST -> -90; case SOUTH -> 180; case WEST -> 90; default -> 0; };
    }

    /** The flight to show for a spot: the replayed one, else the first running one of this owner. */
    private static Flight of(String owner, Flight replay) {
        if (replay != null) return replay;
        for (Flight f : SpaceClient.FLIGHTS.values()) if (f.owner.equals(owner)) return f;
        return null;
    }

    private static PieceModel.State state(BlockPos pos, String piece, String owner, Flight replay, double replayT, float partial, float time) {
        float clamp = 1, holds = 0, yaw = time * 3 % 360, pitch = 35;
        int lamp = PieceModel.GREEN;
        boolean venting = false, busy = false;
        Flight mine = of(owner, replay);
        double mt = mine == null ? 0 : replay != null ? replayT : SpaceClient.time(mine, partial);
        switch (piece) {
            case "launch_mount" -> {
                Flight here = null;
                if (replay != null && replay.mountPos.equals(pos)) here = replay;
                else for (Flight f : SpaceClient.FLIGHTS.values()) if (f.mountPos.equals(pos)) here = f;
                if (here != null) {
                    double t = here == replay ? replayT : SpaceClient.time(here, partial);
                    clamp = (float) Math.max(0, Math.min(1, (t - 10) / 8));
                    holds = here.profile.equals(Profiles.HOP) ? 12 : 17;
                    if (net.indcomplex.space.Big.isProfile(here.profile)) {
                        holds = 40;
                        boolean ascent = here.profile.equals(net.indcomplex.space.Big.ASCENT);
                        clamp = ascent ? (float) Math.max(0, Math.min(1, (t - net.indcomplex.space.flight.big.BigPath.LIFTOFF + 10) / 8))
                                : here.reveal.getBoolean("onBooster") ? 0 : 1;
                        if (ascent && t >= net.indcomplex.space.flight.big.BigPath.LOWERED) clamp = 0;     // the booster is back
                    }
                } else for (Vehicle v : SpaceClient.VEHICLES.values()) {
                    if (v.restPos == null && v.mountPos.equals(pos) && SpaceScene.standing(v)) { clamp = 0; holds = Kits.HERON.equals(v.type) ? 17 : 12; }
                    if (v.restPos == null && v.mountPos.equals(pos) && SpaceScene.standing(v) && net.indcomplex.space.Big.isBig(v.type)) { holds = 40; break; }
                }
            }
            case "landing_pad" -> {
                for (Flight f : SpaceClient.FLIGHTS.values()) if (f.padPos.equals(pos) && !f.padPos.equals(f.mountPos)) lamp = PieceModel.AMBER;
                if (replay != null && replay.padPos.equals(pos)) lamp = PieceModel.AMBER;
                for (Vehicle v : SpaceClient.VEHICLES.values())
                    if (pos.equals(v.restPos) && !SpaceClient.flying(v.id)) lamp = PieceModel.RED;
            }
            case "tracking_dish" -> {
                if (mine != null) {
                    MissionProfile p = Profiles.get(mine.profile);
                    if (p != null) {
                        Pose at = p.poseAt(mine, 0, mt);
                        Vec3 d = new Vec3(at.x(), at.y() + 4, at.z()).subtract(pos.getX() + 0.5, pos.getY() + 4.2, pos.getZ() + 0.5);
                        yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
                        pitch = (float) Math.max(5, Math.min(88, Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)))));
                        busy = true;
                    }
                }
            }
            case "propellant_tank" -> venting = mine != null && mt < 0;
            default -> busy = mine != null;
        }
        return new PieceModel.State(clamp, holds, lamp, yaw, pitch, venting, busy, time);
    }

    /** The count on the middle screen: T-7, T+42. */
    private static void clock(PoseStack pose, MultiBufferSource buffers, String owner, Flight replay, double replayT, float partial) {
        Flight f = of(owner, replay);
        if (f == null) return;
        double t = replay != null ? replayT : SpaceClient.time(f, partial);
        String s = t < 0 ? "T-" + (int) Math.ceil(-t / 20) : "T+" + (int) (t / 20);
        Font font = Minecraft.getInstance().font;
        pose.pushPose();
        pose.translate(0.5, 26.5 / 16, 11.45 / 16);
        float k = 0.028f;
        pose.scale(-k, -k, k);
        font.drawInBatch(s, -font.width(s) / 2f, 0, 0xFFFFE070, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
