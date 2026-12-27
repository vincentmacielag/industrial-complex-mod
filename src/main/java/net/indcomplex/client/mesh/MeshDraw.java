/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.mesh;

import com.mojang.blaze3d.systems.RenderSystem;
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
    /** A part smaller than this on the screen is not drawn: its reach over its distance, for a view without zoom. */
    private static final float TINY = 0.0017f;
    /** Walking and hurt shaking move the real eye this far off the origin, in blocks. */
    private static final float EYE_SLACK = 0.15f;
    // render thread only, so that drawing makes no garbage
    private static final Matrix4f BACK = new Matrix4f();
    private static final Vector3f N = new Vector3f();
    private static float zoom = 1;

    /** True for the normal view, where the camera is the origin. Menus and shader shadows look along parallel lines: nothing is left out there. */
    private static boolean perspective() {
        Matrix4f p = RenderSystem.getProjectionMatrix();
        zoom = Math.abs(p.m11());
        return p.m23() != 0 && Math.abs(p.m33()) < 0.5f;
    }

    public static Mesh pick(String name) { return Lanes.on("mesh") && !MeshDebug.old ? Meshes.get(name) : null; }

    public static boolean far(BlockPos pos) {
        if (Minecraft.getInstance() == null) return false;   // headless pictures (look.py)
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return eye.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > FAR * FAR;
    }

    /** The same for things that move: how far the drawing's own origin is from the camera. */
    public static boolean far(RenderCtx r, float blocks) {
        Matrix4f m = r.pose.last().pose();
        return m.m30() * m.m30() + m.m31() * m.m31() + m.m32() * m.m32() > blocks * blocks;
    }

    public static void part(RenderCtx r, Mesh mesh, boolean far, String name) { part(r, mesh, far, name, WHITE, false); }

    /** colour multiplies the material's own tint (status lamps, wafers); glow draws it full bright. A part with no far version draws the near one. */
    public static void part(RenderCtx r, Mesh mesh, boolean far, String name, int colour, boolean glow) {
        Mesh.Part part = mesh.part(name, far);
        if (part == null) return;
        PoseStack.Pose pose = r.pose.last();
        Matrix4f m = pose.pose();
        boolean cull = perspective();
        float margin = 0, bend = 0;
        if (cull) {
            float x2 = m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02(), y2 = m.m10() * m.m10() + m.m11() * m.m11() + m.m12() * m.m12(),
                    z2 = m.m20() * m.m20() + m.m21() * m.m21() + m.m22() * m.m22();
            float away = (float) Math.sqrt(m.m30() * m.m30() + m.m31() * m.m31() + m.m32() * m.m32()), big = (float) Math.sqrt(Math.max(x2, Math.max(y2, z2)));
            if (part.reach() * big * zoom < away * TINY) return;   // under about two pixels wide on the screen
            float small = (float) Math.sqrt(Math.min(x2, Math.min(y2, z2)));
            cull = small > 1e-4f && m.determinant3x3() > 0;   // a mirrored drawing shows its other sides
            if (cull) {
                m.invertAffine(BACK);   // the camera is the origin of every drawing in the world: where is it in the model?
                margin = EYE_SLACK / small;
                bend = (float) Math.sqrt(BACK.m30() * BACK.m30() + BACK.m31() * BACK.m31() + BACK.m32() * BACK.m32()) + part.reach();
            }
        }
        int last = -1;
        float nx = 0, ny = 1, nz = 0, ax = m.m00(), ay = m.m01(), az = m.m02(), bx = m.m10(), by = m.m11(), bz = m.m12(), cx = m.m20(), cy = m.m21(), cz = m.m22(), dx = m.m30(), dy = m.m31(), dz = m.m32();
        float ex = BACK.m30(), ey = BACK.m31(), ez = BACK.m32(), step = mesh.step;
        boolean skins = Skin.on();
        boolean shaded = MeshDebug.shade && Lanes.on("meshshade");
        for (Mesh.Group g : part.groups()) {
            Mesh.Material mat = g.mat();
            boolean lit = glow || (mat.flags() & Mesh.GLOW) != 0;
            boolean clear = (mat.flags() & Mesh.CLEAR) != 0;
            if (clear && net.indcomplex.client.graphics.PackDraw.shadowPass()) continue;
            RenderType painted = skins && g.skin() != null && !lit ? g.skin().type() : null;   // null = no own picture, or it is still loading
            short[] t = painted == null ? null : g.uv();
            r.sprite(mat.sprite());
            // brand paint only on plain white-tinted paint: never on lamps or parts the model colours itself
            int c = colour == WHITE && !lit && mat.tint() == WHITE ? r.tint(WHITE).color() : multiply(mat.tint(), colour);
            if (t != null) c = colour;   // the picture has the material's own colour in it
            int light = lit ? LightTexture.FULL_BRIGHT : r.light();
            var s = r.current();
            float u0 = s.getU(0), du = (s.getU(1) - u0) / 65535f, v0 = s.getV(0), dv = (s.getV(1) - v0) / 65535f;
            int shadeWeight = shaded && painted == null && !lit && !clear ? Mesh.FULL_SHADE : 0;
            int[] tones = g.tones(c, shadeWeight);
            VertexConsumer vc = r.buffers().getBuffer(painted != null ? painted : clear
                    ? RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS) : RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS));
            short[] v = g.v();
            float[] p = g.planes();
            for (int q = 0, f = 0; q < v.length; q += Mesh.STRIDE * 4, f += Mesh.PLANE) {
                // turned away from the camera: the graphics card would throw it away, but only after all the work was done
                if (cull && p[f] * ex + p[f + 1] * ey + p[f + 2] * ez - p[f + 3] < -margin - p[f + 4] * bend) continue;
                for (int i = q; i < q + Mesh.STRIDE * 4; i += Mesh.STRIDE) {
                    float x = v[i] * step, y = v[i + 1] * step, z = v[i + 2] * step;
                    int n0 = v[i + 3], normal = (n0 & 255) << 16 | (v[i + 4] & 255) << 8 | v[i + 5] & 255;
                    if (normal != last) {
                        if (normal == 0) { nx = 0; ny = 1; nz = 0; }
                        else { pose.transformNormal((byte) n0 / 127f, v[i + 4] / 127f, v[i + 5] / 127f, N); nx = N.x; ny = N.y; nz = N.z; }
                        last = normal;   // flat faces: once, not four times
                    }
                    float u = t == null ? u0 + du * (v[i + 6] & 0xFFFF) : (t[i / 4] & 0xFFFF) / 65535f;
                    float w = t == null ? v0 + dv * (v[i + 7] & 0xFFFF) : (t[i / 4 + 1] & 0xFFFF) / 65535f;
                    vc.addVertex(ax * x + bx * y + cx * z + dx, ay * x + by * y + cy * z + dy, az * x + bz * y + cz * z + dz, tones[n0 >> 8 & 255], u, w, OverlayTexture.NO_OVERLAY, light, nx, ny, nz);
                }
                MeshDebug.vertices += 4;
            }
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
