/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.military;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.military.Gear;
import net.indcomplex.military.Mil;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Renderers for the air-defence kit. Real scale: a radar dish ~12 m across, AA gun ~6 m, SAM launcher truck 12 x 3 x 3.6 m with a ~13 m missile when erect. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MilClient {
    private MilClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Mil.RADAR_BE.get(), RadarR::new);
        e.registerBlockEntityRenderer(Mil.TURRET_BE.get(), TurretR::new);
        e.registerEntityRenderer(Mil.SAM_MISSILE.get(), MissileR::new);
    }

    // ---------------------------------------------------------------- radar: lattice dish, turning
    static final class RadarR implements BlockEntityRenderer<Gear.RadarBE> {
        RadarR(BlockEntityRendererProvider.Context c) {}
        @Override public void render(Gear.RadarBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int ov) {
            if (be.getLevel() == null) return;
            float t = be.getLevel().getGameTime() + pt;
            RenderCtx c = new RenderCtx(ps, buf, light);
            ps.pushPose();
            c.translate(8, 0, 8);
            var mesh = MeshDraw.pick("radar_dish");
            if (mesh != null) {
                boolean far = MeshDraw.far(c, 40), blink = (long) t % 40 < 6;
                MeshDraw.part(c, mesh, far, "base");
                c.rotate(1, t % 60f * 6f, 0, 0, 0);
                MeshDraw.part(c, mesh, far, "head");
                MeshDraw.part(c, mesh, far, "lamp", blink ? 0xFFFF4030 : 0xFF5A2020, blink);
                ps.popPose();
                return;
            }
            c.sprite("cast_iron").cylinder(1, 0, 6, 0, 14, 12, 12);                // drive housing
            c.sprite("paint_dark").cylinder(1, 0, 14, 0, 9, 6, 12);
            c.push().rotate(1, t * 6f, 0, 0, 0);                                    // 1 rev per 3 s
            c.sprite("steel_bare").box(-6, 17, -4, 6, 40, 4);                       // pedestal arm
            // big parabolic cut-off reflector (a stack of bars) facing +z, 12 m wide x 4 m tall
            c.sprite("paint_light");
            for (int i = -9; i <= 9; i++) {
                float h = 14f + (float) (Math.abs(i) * 0.9f);
                c.box(i * 10 - 4, 40 + 0, 14 + Math.abs(i) * 1.1f, i * 10 + 4, 40 + 54, 18 + Math.abs(i) * 1.1f);
            }
            c.sprite("steel_bare").box(-100, 40, 10, 100, 44, 22).box(-100, 90, 10, 100, 94, 22);
            c.sprite("paint_red").box(-4, 70, 18, 4, 76, 70).box(-2, 68, 66, 2, 78, 80); // feed horn on a boom
            c.sprite("steel_bare").box(-70, 44, 4, -66, 90, 12).box(66, 44, 4, 70, 90, 12);
            c.pop();
            ps.popPose();
        }
        @Override public AABB getRenderBoundingBox(Gear.RadarBE be) { return new AABB(be.getBlockPos()).inflate(8, 8, 8); }
        @Override public boolean shouldRenderOffScreen(Gear.RadarBE be) { return true; }
        @Override public int getViewDistance() { return 128; }
    }

    // ---------------------------------------------------------------- AA gun + SAM launcher
    static final class TurretR implements BlockEntityRenderer<Gear.TurretBE> {
        TurretR(BlockEntityRendererProvider.Context c) {}
        @Override public void render(Gear.TurretBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int ov) {
            boolean sam = be.getBlockState().getBlock() == Mil.SAM.get();
            // smooth the aim client-side
            be.yaw = lerpAngle(be.yaw, be.aimYaw, 0.15f);
            float idleP = sam ? -50f : -25f;
            be.pitch = Mth.lerp(0.15f, be.pitch, be.aimPitch == 0 || sam && be.aimPitch > 0 ? idleP : be.aimPitch);
            RenderCtx c = new RenderCtx(ps, buf, light);
            ps.pushPose(); c.translate(8, 0, 8);
            if (sam) sam(c, be); else aa(c, be);
            ps.popPose();
        }
        static float lerpAngle(float a, float b, float k) { float d = ((b - a + 540f) % 360f) - 180f; return a + d * k; }

        /** Twin 35 mm AA gun on a round pedestal: 6 m long barrels, radar disc, ammo drums. */
        void aa(RenderCtx c, Gear.TurretBE be) {
            c.sprite("paint_olive").cylinder(1, 0, 6, 0, 30, 12, 14);               // pedestal
            c.sprite("cast_iron").cylinder(1, 0, 14, 0, 22, 4, 14);
            c.push().rotate(1, -be.yaw, 0, 0, 0);                                   // traverse
            c.sprite("paint_olive").box(-30, 16, -34, 30, 40, 30);                   // turret body
            c.sprite("paint_dark").box(-26, 40, -26, 26, 46, 24);
            c.sprite("steel_bare").box(-34, 20, -20, -30, 36, 14).box(30, 20, -20, 34, 36, 14);  // cheek armour
            c.sprite("paint_dark").cylinder(2, -34, 30, -30, 9, 18, 8).cylinder(2, 34, 30, -30, 9, 18, 8); // ammo drums
            c.sprite("paint_light").cylinder(1, 0, 54, -12, 22, 3, 14).box(-2, 46, -12, 2, 54, -10); // search radar disc
            c.push().rotate(0, be.pitch, 0, 30, 4);                                  // elevate
            float rec = be.recoil > 0 ? be.recoil * 1.5f : 0;
            for (int s : new int[]{-1, 1}) {
                float bx = s * 14;
                c.sprite("steel_bare").box(bx - 4, 26, 4 + rec, bx + 4, 34, 60 + rec);
                c.sprite("cast_iron").box(bx - 3, 27, 60 + rec, bx + 3, 33, 100 + rec);
                c.sprite("paint_dark").box(bx - 4.5f, 25.5f, 100 + rec, bx + 4.5f, 34.5f, 108 + rec);   // muzzle brake
                c.sprite("chrome").box(bx - 5, 24, 8, bx + 5, 36, 18);                                     // cradle
            }
            c.pop();
            c.pop();
            // sandbag-style skirt is in the world build; add a steel base plate
            c.sprite("steel_bare").box(-40, 0, -40, 40, 3, 40);
        }

        /** SAM launcher truck: 12 x 3 m chassis (8 wheels), cab, turntable and four canisters; erects to ~13 m. Mesh sam_truck (tools/mesh/sam_truck.py), else boxes. */
        void sam(RenderCtx c, Gear.TurretBE be) {
            var mesh = MeshDraw.pick("sam_truck");
            if (mesh != null) { samMesh(c, be, mesh, MeshDraw.far(c, 40)); return; }
            c.sprite("paint_olive").box(-96, 18, -22, 70, 30, 22);                    // chassis frame (12 m with cab)
            c.sprite("rubber_black").box(-92, 14, -20, 66, 18, 20);
            for (int a = 0; a < 4; a++) {                                              // 8 wheels
                float wx = -78 + a * 34 + (a >= 2 ? 6 : 0);
                c.sprite("rubber_black").cylinder(2, wx, 12, -22, 12, 9, 10).cylinder(2, wx, 12, 22, 12, 9, 10);
                c.sprite("steel_bare").cylinder(2, wx, 12, -22, 5, 11, 8).cylinder(2, wx, 12, 22, 5, 11, 8);
            }
            c.sprite("paint_olive").box(70, 18, -24, 108, 54, 24);                    // cab
            c.sprite("glass").box(104, 34, -20, 108.5f, 50, 20);
            c.sprite("paint_dark").box(72, 30, -25, 106, 34, 25);
            c.sprite("chrome").box(106, 20, -18, 110, 26, -10).box(106, 20, 10, 110, 26, 18);   // headlamps
            c.sprite("steel_bare").box(-100, 20, -26, -96, 28, 26);                   // rear stabiliser plate
            c.sprite("cast_iron").box(-100, 8, -22, -88, 18, -18).box(-100, 8, 18, -88, 18, 22);
            // turntable at the rear
            c.sprite("cast_iron").cylinder(1, -30, 33, 0, 22, 6, 14);
            c.push().rotate(1, -be.yaw, -30, 0, 0);
            c.sprite("paint_dark").box(-46, 36, -18, -14, 52, 18);                    // elevation housing
            c.sprite("steel_bare").box(-40, 52, -22, -36, 60, 22);
            c.push().rotate(0, be.pitch, -30, 56, 0);
            float rec = be.recoil > 0 ? be.recoil * 2f : 0;
            for (int ix = -1; ix <= 1; ix += 2) for (int iy = 0; iy < 2; iy++) {
                if (be.rounds >= 0 && iy * 2 + (ix > 0 ? 1 : 0) >= be.rounds) continue;
                float cx = ix * 12, cy = 62 + iy * 24;
                c.sprite("paint_light").cylinder(2, -30 + cx, cy, 70 + rec, 10, 150, 10);   // canister, 9 m
                c.sprite("paint_dark").cylinder(2, -30 + cx, cy, 148 + rec, 10.5f, 4, 10);  // end ring
            }
            c.sprite("steel_bare").box(-42, 58, -4, -18, 62, 150);                    // launch rail frame
            c.pop();
            c.pop();
        }
        private static final String[] TUBES = {"tube_1", "tube_2", "tube_3", "tube_4"};
        /** Turning centre x = -30, tilt axis y = 56, as in the box drawing; the rams reach from the turntable (43, 20) to the frame (50.5, 60). */
        static void samMesh(RenderCtx c, Gear.TurretBE be, Mesh mesh, boolean far) {
            MeshDraw.part(c, mesh, far, "base");
            MeshDraw.part(c, mesh, far, "lamp", be.rounds < 0 ? 0xFF6A7060 : be.rounds > 0 ? 0xFF40FF60 : 0xFFFF3020, be.rounds >= 0);
            c.push().translate(-30, 0, 0).rotate(1, -be.yaw, 0, 0, 0);
            MeshDraw.part(c, mesh, far, "turret");
            float pitch = Mth.clamp(be.pitch, -90f, -5f), a = pitch * Mth.DEG_TO_RAD;   // lower, and the canisters would lie in the truck
            float y = 56 - 5.5f * Mth.cos(a) - 60 * Mth.sin(a) - 43, z = -5.5f * Mth.sin(a) + 60 * Mth.cos(a) - 20;
            float reach = Mth.sqrt(y * y + z * z), tilt = -(float) Math.atan2(y, z) * Mth.RAD_TO_DEG;
            for (float x = -7.5f; x < 8; x += 15) {
                c.push().translate(x, 43, 20).rotate(0, tilt, 0, 0, 0);
                MeshDraw.part(c, mesh, far, "ram_body");
                MeshDraw.moved(c, mesh, far, "ram_mid", 0, 0, (reach - 36) / 2);
                MeshDraw.moved(c, mesh, far, "ram_rod", 0, 0, reach - 36);
                c.pop();
            }
            c.rotate(0, pitch, 0, 56, 0);
            MeshDraw.part(c, mesh, far, "frame");
            c.translate(0, 0, be.recoil > 0 ? be.recoil * 2f : 0);
            MeshDraw.part(c, mesh, far, "pack");
            for (int i = 0; i < 4; i++) if (be.rounds < 0 || i < be.rounds) MeshDraw.part(c, mesh, far, TUBES[i]);   // a fired tube is gone
            c.pop();
        }
        @Override public AABB getRenderBoundingBox(Gear.TurretBE be) { return new AABB(be.getBlockPos()).inflate(14, 14, 14); }
        @Override public boolean shouldRenderOffScreen(Gear.TurretBE be) { return true; }
        @Override public int getViewDistance() { return 128; }
    }

    // ---------------------------------------------------------------- SAM missile (6 m)
    static final class MissileR extends EntityRenderer<Gear.SamMissile> {
        MissileR(EntityRendererProvider.Context c) { super(c); }
        @Override public ResourceLocation getTextureLocation(Gear.SamMissile e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
        @Override public boolean shouldRender(Gear.SamMissile e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return true; }
        @Override public void render(Gear.SamMissile e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
            Vec3 v = e.getDeltaMovement();
            if (v.lengthSqr() < 1e-6) v = new Vec3(0, 1, 0);
            float yRot = (float) (Math.atan2(-v.x, v.z) * 57.2958), xRot = (float) -(Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z)) * 57.2958);
            ps.pushPose();
            ps.translate(0, 0.2, 0);
            ps.mulPose(Axis.YP.rotationDegrees(-yRot)); ps.mulPose(Axis.XP.rotationDegrees(xRot));
            RenderCtx c = new RenderCtx(ps, buf, 0xF000F0);
            var mesh = MeshDraw.pick("sam_missile");
            if (mesh != null) {
                MeshDraw.part(c, mesh, MeshDraw.far(c, 40), "body");
                float f = 1f + 0.25f * Mth.sin((e.tickCount + pt) * 2.3f), l = e.tickCount < 12 ? 1.6f : 1f;
                c.glow(true).sprite("flame").noTint();
                c.box(-2f, -0.4f, -40 - 18 * f * l, 2f, 0.4f, -39.5f).box(-0.4f, -2f, -40 - 18 * f * l, 0.4f, 2f, -39.5f).box(-1.2f, -1.2f, -40 - 10 * f * l, 1.2f, 1.2f, -39.4f);
                c.glow(false);
                ps.popPose();
                return;
            }
            c.sprite("paint_white").cylinder(2, 0, 0, 0, 2.6f, 80, 8);
            c.sprite("paint_red").cone(2, 0, 0, 48, 2.6f, 0.4f, 20, 8);
            c.sprite("steel_bare").box(-0.6f, -9, -36, 0.6f, 9, -24).box(-9, -0.6f, -36, 9, 0.6f, -24);
            c.glow(true).sprite("paint_yellow").cone(2, 0, 0, -48, 0.3f, 3.2f, 16, 8);
            ps.popPose();
        }
    }
}
