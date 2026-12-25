/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.mesh;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.core.Lanes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Draws mesh parts through a RenderCtx, so its pose (push / translate / rotate) moves them like boxes. */
public final class MeshDraw {
    private MeshDraw() {}

    /** Beyond this many blocks from the camera the far version is drawn. */
    private static final double FAR = 28;
    private static final int WHITE = 0xFFFFFFFF;

    public static Mesh pick(String name) { return Lanes.on("mesh") && !MeshDebug.old ? Meshes.get(name) : null; }

    public static boolean far(BlockPos pos) {
        if (Minecraft.getInstance() == null) return false;   // headless pictures (look.py)
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return eye.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > FAR * FAR;
    }

    public static void part(RenderCtx r, Mesh mesh, boolean far, String name) { part(r, mesh, far, name, WHITE, false); }

    /** colour multiplies the material's own tint (status lamps, wafers); glow draws it full bright. A part with no far version draws the near one. */
    public static void part(RenderCtx r, Mesh mesh, boolean far, String name, int colour, boolean glow) {
        Mesh.Group[] groups = mesh.part(name, far);
        if (groups == null) return;
        PoseStack.Pose pose = r.pose.last();
        Matrix4f m = pose.pose();
        Vector3f at = new Vector3f(), n = new Vector3f();
        for (Mesh.Group g : groups) {
            Mesh.Material mat = g.mat();
            boolean lit = glow || (mat.flags() & Mesh.GLOW) != 0;
            r.sprite(mat.sprite());
            // brand paint only on plain white-tinted paint: never on lamps or parts the model colours itself
            int c = colour == WHITE && !lit && mat.tint() == WHITE ? r.tint(WHITE).color() : multiply(mat.tint(), colour);
            int light = lit ? LightTexture.FULL_BRIGHT : r.light();
            var s = r.current();
            float u0 = s.getU(0), du = s.getU(1) - u0, v0 = s.getV(0), dv = s.getV(1) - v0;   // getU/getV only: look.py stubs the sprite
            VertexConsumer vc = r.buffers().getBuffer((mat.flags() & Mesh.CLEAR) != 0
                    ? RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS) : RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS));
            float[] v = g.v();
            for (int i = 0; i < v.length; i += Mesh.STRIDE) {
                m.transformPosition(v[i], v[i + 1], v[i + 2], at);
                pose.transformNormal(v[i + 3], v[i + 4], v[i + 5], n);
                vc.addVertex(at.x, at.y, at.z, c, u0 + du * v[i + 6], v0 + dv * v[i + 7], OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
            }
            MeshDebug.vertices += v.length / Mesh.STRIDE;
        }
        r.noTint();
    }

    /** The stack light of a mesh (tools/mesh: parts lamp_green / lamp_yellow): green lit while running, else amber. */
    public static void lamps(RenderCtx r, Mesh mesh, boolean far, boolean on) {
        part(r, mesh, far, "lamp_green", on ? 0xFF55FF55 : 0xFF335533, on);
        part(r, mesh, far, "lamp_yellow", on ? 0xFF665010 : 0xFFFFC020, !on);
    }

    /** A moving part turned by deg about the axis (0 x, 1 y, 2 z) through (px, py, pz), model pixels. */
    public static void spun(RenderCtx r, Mesh mesh, boolean far, String name, int axis, float deg, float px, float py, float pz) {
        r.push().rotate(axis, deg, px, py, pz);
        part(r, mesh, far, name);
        r.pop();
    }

    /** A moving part shifted by (x, y, z) model pixels. */
    public static void moved(RenderCtx r, Mesh mesh, boolean far, String name, float x, float y, float z) {
        r.push().translate(x, y, z);
        part(r, mesh, far, name);
        r.pop();
    }

    private static int multiply(int a, int b) {
        return (a >>> 24) * (b >>> 24) / 255 << 24 | (a >> 16 & 255) * (b >> 16 & 255) / 255 << 16
                | (a >> 8 & 255) * (b >> 8 & 255) / 255 << 8 | (a & 255) * (b & 255) / 255;
    }
}
