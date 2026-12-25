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
import com.mojang.math.Axis;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.security.VaultDoorBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;

/**
 * Bank vault door, drawn in pixel units. Local frame: controller cell is x 0..16, y 0..16; the door opening is 3x3 cells
 * centred on (8,24). Front (the side with the wheel) is +z. Leaf is a 42 px disc hinged at x = -14.
 */
public class VaultDoorRenderer implements BlockEntityRenderer<VaultDoorBlockEntity> {
    private static final String S = "indcomplex:block/security/";
    private static final float CX = 8, CY = 24;

    public VaultDoorRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(VaultDoorBlockEntity be, float pt, PoseStack ps, MultiBufferSource b, int light, int overlay) {
        var f = be.facing();
        int lit = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(f));
        lit = Math.max(lit & 0xFFFF, be.getLevel().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, be.getBlockPos().relative(f)) << 4) | (lit & 0xFFFF0000);
        float anim = be.prevAnim + (be.anim - be.prevAnim) * pt;
        float spin = be.prevSpin + (be.spin - be.prevSpin) * pt;
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-f.toYRot()));
        ps.translate(-0.5, 0, -0.5);
        RenderCtx c = new RenderCtx(ps, b, lit);

        Mesh m = MeshDraw.pick("casino");         // vault_* parts live in the casino file (tools/mesh/casino.py)
        boolean far = MeshDraw.far(c, 28);
        if (m == null) frame(c);
        else MeshDraw.part(c, m, far, "vault_frame");
        // inside of the vault behind the door when open: dark backing plate so you do not see through the wall seams
        float boltT = Math.min(1f, anim / 0.3f);
        float swing = Math.max(0f, Math.min(1f, (anim - 0.3f) / 0.7f));
        swing = swing * swing * (3 - 2 * swing);
        c.push();
        if (swing > 0) c.rotate(1, -105f * swing, -14, 0, 8.5f);
        if (m == null) leaf(c, boltT, spin, be.progress01(), be.drilling);
        else leafMesh(c, m, far, boltT, spin);
        c.pop();
        if (be.drilling && !be.isOpen() && anim < 0.05f) rig(c, be, pt);
        ps.popPose();
    }

    /** Same hinge, bolt travel, dial and wheel turns as leaf(). */
    private void leafMesh(RenderCtx c, Mesh m, boolean far, float boltT, float spin) {
        MeshDraw.part(c, m, far, "vault_leaf");
        for (int i = 0; i < 8; i++) {
            c.push().rotate(2, i * 45f + 22.5f, CX, CY, 0);
            MeshDraw.moved(c, m, far, "vault_bolt", 0, -4.2f * boltT, 0);
            c.pop();
        }
        MeshDraw.spun(c, m, far, "vault_dial", 2, spin * 0.5f, 1, 17.5f, 0);
        MeshDraw.spun(c, m, far, "vault_wheel", 2, spin, 9, 23, 0);
    }

    // ---------------------------------------------------------------- frame
    private void frame(RenderCtx c) {
        // stepped infill between the round opening (r 24) and the square 3x3 cells
        c.sprite(S + "crate_steel");
        for (int x = -16; x < 32; x += 2) {
            float dx = (x + 1) - CX;
            float h = (float) Math.sqrt(Math.max(0, 24.4f * 24.4f - dx * dx));
            float yb = CY - h, yt = CY + h;
            if (yb > 0) c.box(x, 0, 0, x + 2, yb, 15);
            if (yt < 48) c.box(x, yt, 0, x + 2, 48, 15);
        }
        // thick rolled-steel ring around the opening (inner r 21.6, outer r 25.5), 36 segments
        c.sprite(S + "steel_light");
        for (int i = 0; i < 36; i++) {
            c.push().rotate(2, i * 10f, CX, CY, 0);
            c.box(CX - 2.3f, CY + 21.6f, 0, CX + 2.3f, CY + 25.8f, 16, 0b101110);
            c.pop();
        }
        // dark recess liner inside the opening (what you see past the open door)
        c.sprite(S + "cam_dark");
        for (int i = 0; i < 36; i++) {
            c.push().rotate(2, i * 10f, CX, CY, 0);
            c.box(CX - 2.3f, CY + 21.1f, 14, CX + 2.3f, CY + 21.7f, 16, 0b101110);
            c.pop();
        }
        // inner lining (tunnel the door sits in) so edge-on views are solid
        c.sprite(S + "crate_steel");
        for (int i = 0; i < 36; i++) {
            c.push().rotate(2, i * 10f, CX, CY, 0);
            c.box(CX - 2.3f, CY + 21.4f, 1, CX + 2.3f, CY + 21.7f, 15, 0b101110);
            c.pop();
        }
        // face rivets + hazard strip on the front rim
        c.sprite(S + "hazard");
        for (int i = 0; i < 36; i += 2) {
            c.push().rotate(2, i * 10f, CX, CY, 0);
            c.box(CX - 1.8f, CY + 24.1f, 15.5f, CX + 1.8f, CY + 25.2f, 16.05f);
            c.pop();
        }
        c.sprite(S + "crate_steel");
        for (int i = 0; i < 36; i++) {
            c.push().rotate(2, i * 10f + 5f, CX, CY, 0);
            c.box(CX - .7f, CY + 22.4f, 16, CX + .7f, CY + 23.4f, 16.5f);
            c.pop();
        }
        // hinge barrel pins on the left
        c.sprite("chrome");
        for (float y : new float[]{14, 24, 34}) c.cylinder(1, -14, y, 12, 1.6f, 7, 8);
    }

    // ---------------------------------------------------------------- leaf (the door itself)
    private void leaf(RenderCtx c, float boltT, float spin, float prog, boolean drilling) {
        // bolts: 8 steel pins that slide into the frame; retracted as boltT -> 1
        c.sprite("chrome");
        for (int i = 0; i < 8; i++) {
            c.push().rotate(2, i * 45f + 22.5f, CX, CY, 0);
            float out = 25.2f - 4.2f * boltT;
            c.box(CX - 1.5f, CY + 19, 6.2f, CX + 1.5f, CY + out, 9.8f);
            c.pop();
        }
        // main slab
        c.sprite(S + "crate_steel");
        c.cylinder(2, CX, CY, 8.5f, 21.2f, 9, 36);
        // rim band (lighter, slightly proud)
        c.sprite(S + "steel_light");
        c.cylinder(2, CX, CY, 6.2f, 21.6f, 4.4f, 36);
        c.cylinder(2, CX, CY, 11.5f, 20.4f, 3.2f, 36);
        // front face plate: chrome with concentric rings
        c.sprite("chrome");
        c.cylinder(2, CX, CY, 13.3f, 19.2f, 1.2f, 36);
        c.sprite(S + "hazard");
        c.cylinder(2, CX, CY, 13.8f, 17.2f, 0.6f, 36);
        c.sprite("chrome");
        c.cylinder(2, CX, CY, 14.1f, 15.4f, 0.7f, 36);
        c.sprite(S + "crate_steel");
        c.cylinder(2, CX, CY, 14.6f, 12.4f, 0.5f, 36);
        // radial ribs between hazard ring and hub
        c.sprite(S + "steel_light");
        for (int i = 0; i < 12; i++) {
            c.push().rotate(2, i * 30f, CX, CY, 0);
            c.box(CX - .7f, CY + 6.5f, 14.7f, CX + .7f, CY + 12.2f, 15.4f);
            c.pop();
        }
        // outer rivets
        c.sprite("chrome");
        for (int i = 0; i < 24; i++) {
            c.push().rotate(2, i * 15f, CX, CY, 0);
            c.box(CX - .8f, CY + 19.7f, 13, CX + .8f, CY + 20.7f, 14.1f);
            c.pop();
        }
        // timelock display + dial (upper left / lower left of the plate)
        c.sprite("control_panel");
        c.box(CX - 11.5f, CY + 3.5f, 14.6f, CX - 2.5f, CY + 10.5f, 15.4f);
        c.sprite("control_screen").glow(true);
        c.box(CX - 10.5f, CY + 5, 15.4f, CX - 3.5f, CY + 9, 15.7f);
        c.glow(false);
        c.sprite("cast_iron");
        c.cylinder(2, CX - 7, CY - 6.5f, 15.2f, 3.5f, 1.2f, 16);
        c.sprite("chrome");
        c.cylinder(2, CX - 7, CY - 6.5f, 16.0f, 2.4f, 0.8f, 16);
        c.push().rotate(2, spin * 0.5f, CX - 7, CY - 6.5f, 0);
        c.sprite("red_button");
        c.box(CX - 7.4f, CY - 6.5f, 16.3f, CX - 6.6f, CY - 3.6f, 16.8f);
        c.pop();
        // hub + 3-spoke wheel
        c.sprite("cast_iron");
        c.cylinder(2, CX + 1, CY - 1, 15.5f, 6.4f, 2.4f, 20);
        c.sprite("chrome");
        c.cylinder(2, CX + 1, CY - 1, 17.1f, 4.2f, 1.6f, 20);
        c.push().rotate(2, spin, CX + 1, CY - 1, 0);
        c.sprite("chrome");
        for (int i = 0; i < 3; i++) {
            c.push().rotate(2, i * 120f, CX + 1, CY - 1, 0);
            c.box(CX + 1 - 1.1f, CY - 1, 17.2f, CX + 1 + 1.1f, CY - 1 + 11.5f, 18.4f);
            c.sprite("cast_iron").box(CX + 1 - 1.7f, CY - 1 + 10.3f, 17.0f, CX + 1 + 1.7f, CY - 1 + 13, 19.2f).sprite("chrome");
            c.pop();
        }
        c.pop();
        c.sprite("cast_iron");
        c.cylinder(2, CX + 1, CY - 1, 19.0f, 1.6f, 1.2f, 12);
    }

    // ---------------------------------------------------------------- thermal drill rig (in front of the door)
    private void rig(RenderCtx c, VaultDoorBlockEntity be, float pt) {
        float spin = be.prevDrillSpin + (be.drillSpin - be.prevDrillSpin) * pt;
        float p = be.progress01();
        float RX = 22, RY = 29;
        Mesh m = MeshDraw.pick("props");
        if (m != null) MeshDraw.part(c, m, MeshDraw.far(c, 24), "rig");
        else {
        // magnetic feet + posts
        c.sprite("cast_iron");
        for (float[] o : new float[][]{{-5, -5}, {5, -5}, {-5, 5}, {5, 5}}) {
            c.box(RX + o[0] - 1.6f, RY + o[1] - 1.6f, 14.5f, RX + o[0] + 1.6f, RY + o[1] + 1.6f, 17);
            c.sprite("chrome").box(RX + o[0] - .7f, RY + o[1] - .7f, 17, RX + o[0] + .7f, RY + o[1] + .7f, 21).sprite("cast_iron");
        }
        // carriage
        c.sprite("paint_yellow");
        c.box(RX - 7, RY - 7, 21, RX + 7, RY + 7, 24);
        c.sprite("steel_bare");
        c.box(RX - 6, RY - 6, 24, RX + 6, RY + 6, 25);
        // motor housing (red) with cooling vents
        c.sprite("paint_red");
        c.box(RX - 4.5f, RY - 4.5f, 25, RX + 4.5f, RY + 4.5f, 34);
        c.sprite("vent_grille");
        c.box(RX - 4.8f, RY - 3, 27, RX + 4.8f, RY + 3, 32, 0b110000);
        c.box(RX - 3, RY + 4.5f, 27, RX + 3, RY + 4.8f, 32, 0b000010);
        c.sprite("steel_bare");
        c.box(RX - 3.5f, RY - 3.5f, 34, RX + 3.5f, RY + 3.5f, 36);
        // gearbox + chuck + bit
        c.sprite("cast_iron");
        c.cylinder(2, RX, RY, 22.6f, 3.2f, 3.2f, 12);
        c.sprite("chrome");
        c.cylinder(2, RX, RY, 19.6f, 2.0f, 3.2f, 12);
        }
        c.push().rotate(2, spin, RX, RY, 0);
        c.sprite("carbon");
        c.cylinder(2, RX, RY, 16.8f, 1.1f, 5.6f, 8);
        c.sprite("steel_bare");
        c.box(RX - 1.6f, RY - 0.35f, 14.2f, RX + 1.6f, RY + 0.35f, 19);
        c.box(RX - 0.35f, RY - 1.6f, 14.2f, RX + 0.35f, RY + 1.6f, 19);
        c.pop();
        // glowing contact point
        c.sprite("flame").glow(true);
        float g = 1.0f + 0.4f * (float) Math.sin((be.getLevel().getGameTime() + pt) * 1.7f);
        c.box(RX - g, RY - g, 13.9f, RX + g, RY + g, 14.7f);
        c.glow(false);
        // battery pack on the floor + cables
        c.sprite("paint_yellow");
        c.box(RX + 11, 0, 17, RX + 22, 7, 31);
        c.sprite("rubber_black");
        c.box(RX + 11, 7, 17, RX + 22, 8, 31);
        c.sprite("red_button");
        c.box(RX + 14, 8, 22, RX + 16, 9.5f, 24);
        c.sprite("rubber_black");
        c.box(RX + 11, 7.5f, 24, RX + 3, 8.8f, 25.2f);
        c.box(RX + 3, 7.5f, 24, RX + 4.3f, RY - 4, 25.2f);
        c.box(RX + 3, RY - 4, 24, RX + 4.5f, RY - 2.7f, 29);
        // progress bar above the rig
        c.sprite("rubber_black");
        c.box(RX - 8, RY + 9.5f, 20.5f, RX + 8, RY + 12, 22.5f);
        int col = p < 0.5f ? 0xFFE8B020 : (p < 0.85f ? 0xFFE87020 : 0xFFE03020);
        c.sprite("paint_white").tint(col).glow(true);
        c.box(RX - 7.2f, RY + 10.2f, 22.5f, RX - 7.2f + 14.4f * Math.max(0.02f, p), RY + 11.3f, 23);
        c.noTint().glow(false);
    }

    @Override public boolean shouldRenderOffScreen(VaultDoorBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 128; }
    @Override public AABB getRenderBoundingBox(VaultDoorBlockEntity be) { return new AABB(be.getBlockPos()).inflate(4, 4, 4); }
}
