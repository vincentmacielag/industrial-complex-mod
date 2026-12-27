/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.airdef;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.airdef.AirBigBlock;
import net.indcomplex.airdef.AirDefBlocks;
import net.indcomplex.airdef.AirPropBE;
import net.indcomplex.airdef.AirTypes;
import net.indcomplex.airdef.AirUnitBE;
import net.indcomplex.airdef.InterceptorEntity;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Map;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AirDefModels {
    private AirDefModels() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(AirDefBlocks.UNIT_BE.get(), UnitR::new);
        e.registerBlockEntityRenderer(AirDefBlocks.PROP_BE.get(), PropR::new);
        e.registerEntityRenderer(AirDefBlocks.SHOT.get(), ShotR::new);
        if (!outline) { outline = true; NeoForge.EVENT_BUS.addListener(AirDefModels::outline); }
    }
    private static boolean outline;

    /** From the corner of the origin cell to the middle of all cells on the ground, front (+z of the model) turned to the block's facing. */
    public static void toFront(RenderCtx c, BlockState s) {
        AirBigBlock b = (AirBigBlock) s.getBlock();
        Direction f = s.getValue(AirBigBlock.FACING);
        boolean ns = f.getAxis() == Direction.Axis.Z;
        c.translate((ns ? b.w() : b.d()) * 8f, 0, (ns ? b.d() : b.w()) * 8f).rotate(1, -f.toYRot(), 0, 0, 0);
    }

    // ------------------------------------------------------------------ for the wall display's renderer (SCREENS)
    /** The mesh is 8 x 4 blocks and drawn at 13 x 6. */
    private static final float WALL_SX = 13 / 8f, WALL_SY = 6 / 4f;
    /** Picture area of the wall display in pixels of the mesh after {@link #toFront}: x from -61.6 (left when you look at it) to 61.6, y 3 to 61.4, on z = -1.8.
     *  A bar at x 15.6 to 16.4 stands between the scope (5 blocks) and the list (3 blocks). */
    public static final float WALL_X = 61.6f, WALL_Y0 = 3f, WALL_Y1 = 61.4f, WALL_Z = -1.8f, WALL_BAR0 = 15.6f, WALL_BAR1 = 16.4f;
    /** Frame and black glass; call after toFront. The two small lamps are green with power, else dark. */
    public static void wallFrame(RenderCtx c, boolean power) {
        Mesh m = MeshDraw.pick("airdef_wall");
        c.push().scale(WALL_SX, WALL_SY, 1);
        wall(c, m, power);
        c.pop();
    }
    private static void wall(RenderCtx c, Mesh m, boolean power) {
        if (m == null) {
            c.sprite("paint_dark").box(-64, 0, -8, 64, 3, 0).box(-64, 61.4f, -8, 64, 64, 0).box(-64, 3, -8, -61.6f, 61.4f, 0).box(61.6f, 3, -8, 64, 61.4f, 0);
            c.sprite("rubber_black").box(-61.6f, 3, -8, 61.6f, 61.4f, -2);
            return;
        }
        boolean far = MeshDraw.far(c, 40);
        MeshDraw.part(c, m, far, "body");
        MeshDraw.part(c, m, far, "lamp", power ? 0xFF40FF60 : 0xFF2A332A, power);
    }

    // ------------------------------------------------------------------ trucks
    static final float B_AXIS = -34, R_AXIS = -30, B_STOW = -4, R_UP = -25, R_FOLD = -86;
    private static final float[] CX = {-17.1f, -5.7f, 5.7f, 17.1f}, CY = {48.2f, 59.6f};

    /** What is drawn now; eases toward what the server says. Client only. */
    static final class Pose { float yaw, tilt; double time = -1; int ticked = -1, before = -1, tube = 0; }
    private static final Map<AirUnitBE, Pose> POSES = new WeakHashMap<>();

    static final class UnitR implements BlockEntityRenderer<AirUnitBE> {
        UnitR(BlockEntityRendererProvider.Context c) {}
        @Override public void render(AirUnitBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int ov) {
            Level lv = be.getLevel();
            BlockState s = be.getBlockState();
            if (lv == null || !(s.getBlock() instanceof AirBigBlock b)) return;
            boolean battery = b.what == AirBigBlock.What.BATTERY || b.what == AirBigBlock.What.STOLB;
            boolean eastern = b.what == AirBigBlock.What.STOLB || b.what == AirBigBlock.What.STOLB_RADAR;
            float front = s.getValue(AirBigBlock.FACING).toYRot();
            Pose p = POSES.computeIfAbsent(be, k -> new Pose());
            ease(be, p, battery, eastern, front, lv.getGameTime() + pt);
            RenderCtx c = new RenderCtx(ps, buf, light);
            ps.pushPose();
            toFront(c, s);
            c.rotate(1, -90, 0, 0, 0);            // the truck meshes drive toward +x
            float local = 90 + front - p.yaw;     // the turning tops look along +z
            if (b.what == AirBigBlock.What.STOLB) stolb(c, p.tilt, be.canisters, be.state, lv.getGameTime(), be.since < 5 ? p.tube : -1, be.since + pt);
            else if (b.what == AirBigBlock.What.STOLB_RADAR) stolbRadar(c, local, p.tilt, be.state, lv.getGameTime());
            else if (battery) battery(c, local, p.tilt, be.canisters, be.state, lv.getGameTime(), be.since < 5 ? p.tube : -1, be.since + pt);
            else radar(c, local, p.tilt, be.state, lv.getGameTime());
            ps.popPose();
            if (battery && be.since != p.ticked) {
                p.ticked = be.since;
                if (be.since < 40 && !Minecraft.getInstance().isPaused()) smoke(lv, be.getBlockPos(), s, p, be.since);
            }
        }
        @Override public AABB getRenderBoundingBox(AirUnitBE be) { return new AABB(be.getBlockPos()).inflate(14, 12, 14); }
        @Override public boolean shouldRenderOffScreen(AirUnitBE be) { return true; }
        @Override public int getViewDistance() { return 160; }
    }

    static void ease(AirUnitBE be, Pose p, boolean battery, boolean eastern, float front, double now) {
        // stowed along the truck while it is switched off or takes new canisters
        boolean stow = be.state == AirTypes.State.OFF || battery && be.state == AirTypes.State.RELOADING;
        float yaw = stow || (battery && eastern) ? front : be.aimYaw;
        float up = battery ? (eastern ? -90f : be.aimPitch == 0 ? -50 : Mth.clamp(be.aimPitch, -65, -20)) : R_UP;
        int tubes = eastern ? 4 : 8;
        if (p.before >= 0 && be.canisters != p.before) for (int i = 0; i < tubes; i++) if ((p.before & ~be.canisters & 1 << i) != 0) p.tube = i;
        p.before = be.canisters;
        if (p.time < 0 || now - p.time > 200 || now < p.time) { p.yaw = yaw; p.tilt = stow ? battery ? B_STOW : R_FOLD : up; p.time = now; return; }
        float dt = (float) (now - p.time);
        p.time = now;
        float d = Mth.wrapDegrees(yaw - p.yaw), step = dt * (battery ? 3f : eastern ? 0.75f : 1.2f);
        // lies down only when it points along the truck, turns only when it is up
        float tilt = stow && Math.abs(d) < 3 ? battery ? B_STOW : R_FOLD : up;
        if (p.tilt < (battery ? B_STOW - 15 : -90) || !battery && p.tilt > R_UP - 6 || Math.abs(d) < 3) p.yaw += Mth.clamp(d * Math.min(1, dt * 0.25f), -step, step);
        p.tilt += Mth.clamp((tilt - p.tilt) * Math.min(1, dt * 0.2f), -dt * 1.5f, dt * 1.5f);
    }

    /** Truck along +x, turning centre at x = 0. local = yaw of the box against the truck, pitch below 0 = up, tube = the canister that just fired (-1 none). */
    static void battery(RenderCtx c, float local, float pitch, int canisters, AirTypes.State st, long time, int tube, float since) {
        Mesh m = MeshDraw.pick("airdef_battery");
        boolean far = m != null && MeshDraw.far(c, 40);
        boolean slow = time % 20 < 10;
        int lamp = switch (st) { case READY, COOLING -> 0xFF40FF60; case RELOADING -> slow ? 0xFFFFB030 : 0xFF5A4420; case EMPTY, NO_RADAR, NO_POWER, NO_CREW -> 0xFFFF3020; default -> 0xFF6A6A60; };
        boolean lit = st != AirTypes.State.OFF && st != AirTypes.State.ASLEEP && (st != AirTypes.State.RELOADING || slow);
        if (m == null) truckBoxes(c, 88, 34, 54);
        else { MeshDraw.part(c, m, far, "base"); MeshDraw.part(c, m, far, "lamp", lamp, lit); }
        c.push().translate(B_AXIS, 0, 0).rotate(1, local, 0, 0, 0);
        if (m == null) c.sprite("paint_dark").box(-16, 28, -40, 16, 36, 18);
        else { MeshDraw.part(c, m, far, "turntable"); rams(c, m, far, 7.5f, 37, 16, 40, -34, 0, 32, pitch, 21); }
        c.rotate(0, pitch, 0, 40, -34);
        if (m == null) c.sprite("paint_light").box(-22.5f, 42, -44, 22.5f, 65, 64);
        else { MeshDraw.part(c, m, far, "frame"); MeshDraw.part(c, m, far, "box"); }
        for (int i = 0; i < 8; i++) {
            float x = CX[i % 4], y = CY[i / 4];
            if ((canisters >> i & 1) != 0) {
                if (m == null) c.sprite("paint_white").box(x - 5, y - 5, 64, x + 5, y + 5, 65); else MeshDraw.moved(c, m, far, "lid", x, y, 64);
            }
            if (i != tube) continue;      // flash at both ends of the tube
            float f = Math.max(0.1f, 1 - since / 5f);
            c.glow(true).sprite("flame").noTint();
            c.box(x - 5 * f, y - 5 * f, 50, x + 5 * f, y + 5 * f, 64 + 34 * f).box(x - 2.5f, y - 2.5f, 64, x + 2.5f, y + 2.5f, 64 + 60 * f).box(x - 4 * f, y - 4 * f, -44 - 30 * f, x + 4 * f, y + 4 * f, -44);
            c.glow(false);
        }
        c.pop();
    }

    static void radar(RenderCtx c, float local, float lean, AirTypes.State st, long time) {
        Mesh m = MeshDraw.pick("airdef_radar");
        boolean far = m != null && MeshDraw.far(c, 40), on = st == AirTypes.State.READY && time % 40 < 8;
        if (m == null) truckBoxes(c, 80, 9, 50);
        else { MeshDraw.part(c, m, far, "base"); MeshDraw.part(c, m, far, "lamp", on ? 0xFFFF4030 : 0xFF5A2020, on); }
        c.push().translate(R_AXIS, 0, 0).rotate(1, local, 0, 0, 0);
        if (m == null) c.sprite("paint_dark").box(-20, 28, -10, 20, 36, 12);
        else { MeshDraw.part(c, m, far, "mount"); rams(c, m, far, 11, 33, -15.6f, 41, 0, 29, -7, lean, 14.5f); }
        c.rotate(0, lean, 0, 41, 0);
        if (m == null) { c.sprite("paint_light").box(-21.6f, 36, -5.4f, 21.6f, 94, 5); c.sprite("vent_grille").box(-18, 54, 5, 18, 91, 5.6f); }
        else MeshDraw.part(c, m, far, "face");
        c.pop();
    }

    /** Two three-stage rams from (y0, z0) to the point (dy, dz) off the tilt axis (py, pz) of a part tilted by deg; len = length of one stage. */
    private static void rams(RenderCtx c, Mesh m, boolean far, float x, float y0, float z0, float py, float pz, float dy, float dz, float deg, float len) {
        float a = deg * Mth.DEG_TO_RAD, y = py + dy * Mth.cos(a) - dz * Mth.sin(a) - y0, z = pz + dy * Mth.sin(a) + dz * Mth.cos(a) - z0;
        float reach = Mth.sqrt(y * y + z * z), tilt = -(float) Math.atan2(y, z) * Mth.RAD_TO_DEG;
        for (int s = -1; s < 2; s += 2) {
            c.push().translate(s * x, y0, z0).rotate(0, tilt, 0, 0, 0);
            MeshDraw.part(c, m, far, "ram_body");
            MeshDraw.moved(c, m, far, "ram_mid", 0, 0, (reach - len) / 2);
            MeshDraw.moved(c, m, far, "ram_rod", 0, 0, reach - len);
            c.pop();
        }
    }
    private static void truckBoxes(RenderCtx c, float half, float cabin, float top) {
        c.sprite("paint_light").box(-half + 4, 24, -21, half - 34, 28, 21).box(half - 34, 11, -21, half, 57, 21).box(cabin, 28, -20, half - 36, top, 20);
        c.sprite("glass").box(half - 26, 38, -21.3f, half - 8, 51, 21.3f).box(half - 1, 38, -19, half + 0.4f, 53, 19);
        c.sprite("rubber_black");
        for (float x : new float[]{half - 18, half - 46, -half + 21, -half + 46}) c.cylinder(2, x, 11.6f, -17, 11.6f, 8, 10).cylinder(2, x, 11.6f, 17, 11.6f, 8, 10);
    }

    /** 043 milbases: Eastern 8x8 olive-drab Stolb TEL truck with 4 upright cylindrical cold-launch tubes. */
    private static void easternTruck(RenderCtx c, float half, float cabin, float top) {
        int olive = 0xFF556347, darkOlive = 0xFF3C4733, steel = 0xFF4A4E52;
        // Heavy 8x8 chassis & split eastern armored twin-window cab
        c.sprite("paint_white").tint(olive)
                .box(-half + 2, 22, -22, half - 30, 28, 22)
                .box(half - 30, 12, -22, half + 2, 54, 22)
                .box(cabin, 28, -20, half - 32, top, 20);
        // Outrigger hydraulic stabilizer legs at rear & mid
        c.sprite("paint_white").tint(darkOlive)
                .box(-half + 4, 2, -27, -half + 14, 24, -21).box(-half + 4, 2, 21, -half + 14, 24, 27)
                .box(half - 42, 2, -26, half - 34, 24, -21).box(half - 42, 2, 21, half - 34, 24, 26);
        c.sprite("paint_white").tint(steel)
                .box(-half + 2, 0, -29, -half + 16, 3, -20).box(-half + 2, 0, 20, -half + 16, 3, 29);
        // Split flat windshield & side cab windows
        c.sprite("glass").noTint()
                .box(half + 1.5f, 36, -18, half + 2.5f, 49, -2)
                .box(half + 1.5f, 36, 2, half + 2.5f, 49, 18)
                .box(half - 24, 36, -22.4f, half - 8, 49, 22.4f);
        // Heavy 8x8 tires (4 axles)
        c.sprite("rubber_black").noTint();
        for (float x : new float[]{half - 16, half - 46, -half + 48, -half + 18}) {
            c.cylinder(2, x, 11.5f, -18, 12.2f, 8.5f, 12).cylinder(2, x, 11.5f, 18, 12.2f, 8.5f, 12);
        }
    }

    private static final float[] STOLB_AX = {50f, 26f, -19f, -43f};

    private static void stolbChassis(RenderCtx c, Mesh m, boolean far, boolean deployed) {
        MeshDraw.part(c, m, far, "body");
        for (float z : STOLB_AX) {
            c.push().translate(18f, 11.9f, z);
            MeshDraw.part(c, m, far, "wheel");
            c.pop();
            c.push().translate(-18f, 11.9f, z).rotate(1, 180f, 0, 0, 0);
            MeshDraw.part(c, m, far, "wheel");
            c.pop();
        }
        for (float s : new float[]{1f, -1f}) {
            c.push().translate(s * 20f, 19f, 12.4f).rotate(0, deployed ? 0f : -90f, 0, 0, 0);
            MeshDraw.part(c, m, far, "foot");
            c.pop();
            c.push().translate(s * 20f, 19f, -59.6f).rotate(0, deployed ? 0f : -180f, 0, 0, 0);
            MeshDraw.part(c, m, far, "foot");
            c.pop();
        }
    }

    static void stolb(RenderCtx c, float pitch, int canisters, AirTypes.State st, long time, int tube, float since) {
        Mesh m = MeshDraw.pick("fleet_sam_long_e");
        if (m != null) {
            boolean far = MeshDraw.far(c, 55);
            boolean deployed = st != AirTypes.State.OFF && st != AirTypes.State.RELOADING;
            float elev = Mth.clamp(-pitch, 0f, 90f);
            float rad = elev * Mth.DEG_TO_RAD;
            c.push().rotate(1, 90f, 0, 0, 0);
            stolbChassis(c, m, far, deployed);
            // Erector cradle + 4-tube cold-launch pack pivoting at (0, 29, -59) (-elev raises +Z upward into +Y)
            c.push().translate(0f, 29f, -59f).rotate(0, -elev, 0, 0, 0);
            MeshDraw.part(c, m, far, "gun");
            c.push().translate(0f, 0f, -3.8f * (elev / 90f));
            MeshDraw.part(c, m, far, "pack");
            if (tube >= 0 && tube < 4) {
                float f = Math.max(0.1f, 1f - since / 5f);
                float[] cx = {-7.5f, 7.5f, -7.5f, 7.5f};
                float[] cy = {12.3f, 12.3f, 27.3f, 27.3f};
                float fx = cx[tube], fy = cy[tube];
                c.glow(true).sprite("flame").noTint()
                        .box(fx - 5 * f, fy - 5 * f, 80, fx + 5 * f, fy + 5 * f, 86 + 44 * f)
                        .box(fx - 4 * f, fy - 4 * f, -26 - 20 * f, fx + 4 * f, fy + 4 * f, -22);
                c.glow(false);
            }
            c.pop();
            c.pop();
            // Hydraulic erector ram from (0, 29.6, 14.4) to cradle pin (0.6, 25)
            float pinY = 29f + 0.6f * Mth.cos(rad) + 25f * Mth.sin(rad);
            float pinZ = -59f + 25f * Mth.cos(rad) - 0.6f * Mth.sin(rad);
            float dy = pinY - 29.6f, dz = 14.4f - pinZ;
            float ramDeg = (float) (Math.atan2(dy, dz) * Mth.RAD_TO_DEG);
            float reach = Mth.sqrt(dy * dy + dz * dz);
            c.push().translate(0f, 29.6f, 14.4f).rotate(0, ramDeg, 0, 0, 0);
            MeshDraw.part(c, m, far, "ram");
            c.push().translate(0f, 0f, 44f - reach);
            MeshDraw.part(c, m, far, "rod");
            c.pop();
            c.pop();
            c.pop();
            return;
        }
        int olive = 0xFF556347, tubeCol = 0xFF49573D, bandCol = 0xFF2D3428;
        boolean slow = time % 20 < 10;
        int lamp = switch (st) { case READY, COOLING -> 0xFF40FF60; case RELOADING -> slow ? 0xFFFFB030 : 0xFF5A4420; case EMPTY, NO_RADAR, NO_POWER -> 0xFFFF3020; default -> 0xFF6A6A60; };
        boolean lit = st != AirTypes.State.OFF && st != AirTypes.State.ASLEEP && (st != AirTypes.State.RELOADING || slow);
        easternTruck(c, 88, 36, 52);
        c.sprite("paint_white").tint(lamp).glow(lit).box(58, 54, -4, 62, 57, 4).glow(false).noTint();
        c.push().translate(-68, 28, 0).rotate(2, -(pitch + 90), 0, 0, 0);
        c.sprite("paint_white").tint(bandCol).box(-12, 0, -22, 12, 14, 22);
        float[] tz = {-15.5f, -5.2f, 5.2f, 15.5f};
        for (int i = 0; i < 4; i++) {
            float z = tz[i];
            c.sprite("paint_white").tint(tubeCol).cylinder(1, 0, 58, z, 4.8f, 106, 12);
            c.sprite("paint_white").tint(bandCol)
                    .cylinder(1, 0, 18, z, 5.4f, 4, 12)
                    .cylinder(1, 0, 58, z, 5.4f, 4, 12)
                    .cylinder(1, 0, 96, z, 5.4f, 4, 12);
            if ((canisters >> i & 1) != 0) c.sprite("paint_white").tint(0xFFB5B9A8).cylinder(1, 0, 111.5f, z, 4.4f, 2, 12);
        }
        c.noTint().pop();
    }

    static void stolbRadar(RenderCtx c, float local, float lean, AirTypes.State st, long time) {
        Mesh m = MeshDraw.pick("fleet_sam_radar_e");
        if (m != null) {
            boolean far = MeshDraw.far(c, 55);
            boolean deployed = st != AirTypes.State.OFF;
            c.push().rotate(1, 90f, 0, 0, 0);
            stolbChassis(c, m, far, deployed);
            c.push().translate(0f, 32f, -29f).rotate(1, local - 90f, 0, 0, 0);
            MeshDraw.part(c, m, far, "radar");
            c.pop();
            c.pop();
            return;
        }
        int olive = 0xFF556347, darkOlive = 0xFF3C4733, dishCol = 0xFF637056;
        boolean on = st == AirTypes.State.READY && time % 40 < 10;
        easternTruck(c, 80, 8, 50);
        c.sprite("paint_white").tint(on ? 0xFFFF4030 : 0xFF5A2020).glow(on).box(46, 54, -4, 50, 57, 4).glow(false).noTint();
        c.push().translate(R_AXIS, 0, 0).rotate(1, local, 0, 0, 0);
        c.sprite("paint_white").tint(darkOlive).box(-14, 28, -14, 14, 42, 14).box(-8, 42, -8, 8, 72, 8);
        c.rotate(0, lean, 0, 72, 0);
        c.sprite("paint_white").tint(dishCol).box(-26, 60, -6, 26, 106, 4);
        c.noTint().pop();
    }

    /** Back-blast behind the box, rolling along the ground, and smoke from the mouth. Once a tick, on the client only. */
    private static void smoke(Level lv, BlockPos o, BlockState s, Pose p, int since) {
        AirBigBlock b = (AirBigBlock) s.getBlock();
        Direction f = s.getValue(AirBigBlock.FACING);
        boolean ns = f.getAxis() == Direction.Axis.Z;
        double yaw = p.yaw * Mth.DEG_TO_RAD, a = p.tilt * Mth.DEG_TO_RAD, lx = -Math.sin(yaw), lz = Math.cos(yaw);
        double cx = o.getX() + (ns ? b.w() : b.d()) / 2.0 + f.getStepX() * B_AXIS / 16, cz = o.getZ() + (ns ? b.d() : b.w()) / 2.0 + f.getStepZ() * B_AXIS / 16;
        double dy = CY[p.tube / 4] - 40, side = CX[p.tube % 4] / 16;      // across: +x of the turned box
        RandomSource r = lv.random;
        if (since < 14) {
            double z = (-34 + dy * Math.sin(a) - 12 * Math.cos(a)) / 16, y = o.getY() + (40 + dy * Math.cos(a) + 12 * Math.sin(a)) / 16;
            double x = cx + lx * z + lz * side, zz = cz + lz * z - lx * side;
            for (int i = since < 4 ? 14 : 5; i > 0; i--) {
                double v = 0.12 + r.nextDouble() * 0.35, w = (r.nextDouble() - 0.5) * 0.35;
                lv.addAlwaysVisibleParticle(i % 3 == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.LARGE_SMOKE, true, x, Math.max(o.getY() + 0.3, y - r.nextDouble()), zz, -lx * v + lz * w, 0.02 + r.nextDouble() * 0.05, -lz * v - lx * w);
            }
            if (since < 3) for (int i = 0; i < 6; i++) lv.addParticle(ParticleTypes.FLAME, x, y, zz, -lx * 0.25 + (r.nextDouble() - 0.5) * 0.1, 0.02, -lz * 0.25 + (r.nextDouble() - 0.5) * 0.1);
        }
        double z = (-34 + dy * Math.sin(a) + 100 * Math.cos(a)) / 16, y = o.getY() + (40 + dy * Math.cos(a) - 100 * Math.sin(a)) / 16;
        if (since < 10 || since % 4 == 0) lv.addParticle(since < 6 ? ParticleTypes.CLOUD : ParticleTypes.SMOKE, cx + lx * z + lz * side, y, cz + lz * z - lx * side, 0, 0.04, 0);
    }

    // ------------------------------------------------------------------ furniture
    static final class PropR implements BlockEntityRenderer<AirPropBE> {
        PropR(BlockEntityRendererProvider.Context c) {}
        @Override public void render(AirPropBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int ov) {
            BlockState s = be.getBlockState();
            if (be.getLevel() == null || !(s.getBlock() instanceof AirBigBlock b)) return;
            RenderCtx c = new RenderCtx(ps, buf, light);
            ps.pushPose();
            toFront(c, s);
            long at = be.getLevel().getGameTime() + Math.floorMod(be.getBlockPos().hashCode(), 97);
            switch (b.what) {
                case STATION -> station(c, be.lit, (at % 80 + pt) * 4.5f);
                case CHAIR -> chair(c);
                case CABINET -> cabinet(c, at);
                default -> {}
            }
            ps.popPose();
        }
        @Override public AABB getRenderBoundingBox(AirPropBE be) { return new AABB(be.getBlockPos()).inflate(1.5, 2, 1.5); }
        @Override public int getViewDistance() { return 64; }
    }
    static void station(RenderCtx c, boolean lit, float sweep) {
        Mesh m = MeshDraw.pick("airdef_station");
        if (m == null) {
            c.sprite("paint_dark").box(-16, 11, -8, 16, 12.5f, 8).box(-16, 0, -7, -14, 11, 6).box(7, 0, -7, 16, 11, 6).box(-15, 12.5f, -7.4f, 15, 16, -2).box(-16, 17, -5, 16, 26, -4);
            c.sprite(lit ? "control_screen" : "rubber_black").glow(lit).box(-15, 17.6f, -4, -5.4f, 25.4f, -3.8f).box(-4.8f, 17.6f, -4, 4.8f, 25.4f, -3.8f).box(5.4f, 17.6f, -4, 15, 25.4f, -3.8f).glow(false);
            return;
        }
        boolean far = MeshDraw.far(c, 16);
        MeshDraw.part(c, m, far, "body");
        if (!lit) return;
        MeshDraw.part(c, m, far, "lit");
        if (far) return;
        c.push().translate(0, 21.8f, -4.9f).rotate(0, -8, 0, 0, 0).translate(0, 0, 0.16f).rotate(2, -sweep, 0, 0, 0);
        MeshDraw.part(c, m, false, "sweep");
        c.pop();
    }
    static void chair(RenderCtx c) {
        Mesh m = MeshDraw.pick("airdef_chair");
        if (m != null) { MeshDraw.part(c, m, MeshDraw.far(c, 14), "body"); return; }
        c.sprite("rubber_black").box(-5, 7, -5, 5, 9, 5).box(-4.4f, 9.6f, -6, 4.4f, 17, -4.4f);
        c.sprite("steel_bare").box(-1, 1, -1, 1, 7, 1).box(-5, 0.6f, -0.6f, 5, 1.6f, 0.6f).box(-0.6f, 0.6f, -5, 0.6f, 1.6f, 5);
    }
    static void cabinet(RenderCtx c, long time) {
        Mesh m = MeshDraw.pick("airdef_cabinet");
        if (m == null) {
            c.sprite("paint_dark").box(-7.8f, 0, -7.8f, 7.8f, 31.6f, 7);
            c.sprite("vent_grille").box(-6, 3, 7, 6, 29, 7.2f);
            return;
        }
        boolean far = MeshDraw.far(c, 16);
        MeshDraw.part(c, m, far, "body");
        if (far) return;
        if (time % 23 < 17) MeshDraw.part(c, m, false, "lamp_a");
        if (time % 14 < 9 || time % 5 == 0) MeshDraw.part(c, m, false, "lamp_b");
    }

    // ------------------------------------------------------------------ the round in the air
    static final class ShotR extends EntityRenderer<InterceptorEntity> {
        private static final class Fly { Vec3 dir = new Vec3(0, 1, 0); int tick = -1; }
        private final Map<InterceptorEntity, Fly> fly = new WeakHashMap<>();
        ShotR(EntityRendererProvider.Context c) { super(c); }
        @Override public ResourceLocation getTextureLocation(InterceptorEntity e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
        @Override public boolean shouldRender(InterceptorEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return true; }
        @Override public void render(InterceptorEntity e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
            Fly f = fly.computeIfAbsent(e, k -> new Fly());
            // nose along the way it really flew; the server may move it without a speed
            Vec3 way = e.position().subtract(e.xOld, e.yOld, e.zOld);
            if (way.lengthSqr() < 1e-4) way = e.getDeltaMovement();
            if (way.lengthSqr() > 1e-4) f.dir = way.normalize();
            Vec3 v = f.dir;
            ps.pushPose();
            ps.translate(0, 0.25, 0);
            ps.mulPose(Axis.YP.rotationDegrees((float) (Math.atan2(v.x, v.z) * Mth.RAD_TO_DEG)));
            ps.mulPose(Axis.XP.rotationDegrees((float) -(Math.asin(Mth.clamp(v.y, -1, 1)) * Mth.RAD_TO_DEG)));
            round(new RenderCtx(ps, buf, light), e.tickCount + pt);
            ps.popPose();
            if (e.tickCount == f.tick || Minecraft.getInstance().isPaused()) return;
            f.tick = e.tickCount;
            Level lv = e.level();
            double back = 2.6;
            for (int i = 0; i < 4; i++) {
                double q = back + i * 0.65;
                lv.addAlwaysVisibleParticle(i == 0 ? ParticleTypes.FLAME : i == 2 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.CLOUD, true, e.getX() - v.x * q, e.getY() + 0.25 - v.y * q, e.getZ() - v.z * q, 0, 0.005, 0);
            }
        }
    }
    /** 043: rear end of this canister as it is drawn now, and the way it points; null = not drawn yet. In the world. */
    public static Vec3[] rear(AirUnitBE be, int i) {
        Pose p = POSES.get(be);
        if (p == null || !(be.getBlockState().getBlock() instanceof AirBigBlock)) return null;
        PoseStack ps = new PoseStack();
        RenderCtx c = new RenderCtx(ps, null, 0);
        float front = be.getBlockState().getValue(AirBigBlock.FACING).toYRot();
        toFront(c, be.getBlockState());
        c.rotate(1, -90, 0, 0, 0).translate(B_AXIS, 0, 0).rotate(1, 90 + front - p.yaw, 0, 0, 0).rotate(0, p.tilt, 0, 40, -34);
        return ends(ps, be.getBlockPos(), CX[i & 3], CY[i >> 2 & 1], -44);
    }
    public static Vec3[] ends(PoseStack ps, BlockPos o, float x, float y, float z) {
        var m = ps.last().pose();
        var a = m.transformPosition(x / 16f, y / 16f, z / 16f, new org.joml.Vector3f());
        var d = m.transformDirection(0, 0, 1, new org.joml.Vector3f()).normalize();
        return new Vec3[]{new Vec3(o.getX() + a.x, o.getY() + a.y, o.getZ() + a.z), new Vec3(d.x, d.y, d.z)};
    }
    /** 043: a missile lying still, on the loader's cart; nose to +z, 80 long. */
    public static void cargo(RenderCtx c) {
        Mesh m = MeshDraw.pick("airdef_round");
        if (m != null) MeshDraw.part(c, m, MeshDraw.far(c, 40), "body");
        else c.sprite("paint_white").cylinder(2, 0, 0, 0, 3.5f, 80, 10);
    }
    static void round(RenderCtx c, float age) {
        Mesh m = MeshDraw.pick("airdef_round");
        if (m != null) MeshDraw.part(c, m, MeshDraw.far(c, 40), "body");
        else c.sprite("paint_white").cylinder(2, 0, 0, 0, 3.5f, 80, 10);
        float l = (1 + 0.25f * Mth.sin(age * 2.3f)) * (age < 12 ? 1.6f : 1);
        c.glow(true).sprite("flame").noTint();
        c.box(-2.4f, -0.5f, -40 - 24 * l, 2.4f, 0.5f, -39.5f).box(-0.5f, -2.4f, -40 - 24 * l, 0.5f, 2.4f, -39.5f).box(-1.4f, -1.4f, -40 - 13 * l, 1.4f, 1.4f, -39.4f);
        c.glow(false);
    }

    // ------------------------------------------------------------------ outline of the thing in the hand
    private static void outline(RenderHighlightEvent.Block e) {
        var pl = Minecraft.getInstance().player;
        if (pl == null) return;
        ItemStack st = pl.getMainHandItem();
        if (!(st.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof AirBigBlock b)) return;
        BlockPlaceContext x = new BlockPlaceContext(pl, InteractionHand.MAIN_HAND, st, e.getTarget());
        if (!x.canPlace()) return;
        BlockPos o = x.getClickedPos();
        Direction f = x.getHorizontalDirection().getOpposite();
        boolean ns = f.getAxis() == Direction.Axis.Z, free = b.blocked(pl.level(), o, f).isEmpty();
        int nx = ns ? b.w() : b.d(), nz = ns ? b.d() : b.w();
        Vec3 cam = e.getCamera().getPosition();
        AABB box = new AABB(o.getX(), o.getY(), o.getZ(), o.getX() + nx, o.getY() + b.h(), o.getZ() + nz).inflate(-0.01).move(-cam.x, -cam.y, -cam.z);
        var vc = e.getMultiBufferSource().getBuffer(RenderType.lines());
        float r = free ? 0.3f : 1f, g = free ? 1f : 0.3f;
        LevelRenderer.renderLineBox(e.getPoseStack(), vc, box, r, g, 0.3f, 0.9f);
        // a second, thin box marks the front
        double fx = f.getStepX(), fz = f.getStepZ(), mx = (box.minX + box.maxX) / 2, mz = (box.minZ + box.maxZ) / 2, hx = nx / 2.0, hz = nz / 2.0;
        AABB nose = new AABB(mx + fx * hx - (fx == 0 ? hx : 0), box.minY, mz + fz * hz - (fz == 0 ? hz : 0), mx + fx * (hx + 0.25) + (fx == 0 ? hx : 0), box.minY + 0.25, mz + fz * (hz + 0.25) + (fz == 0 ? hz : 0));
        LevelRenderer.renderLineBox(e.getPoseStack(), vc, nose, 1f, 0.8f, 0.2f, 0.9f);
    }
}
