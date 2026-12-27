/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.machine;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.*;
import net.indcomplex.material.Metal;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.Map;

/** Models for every machine, built from textured boxes. */
public final class MachineModels {
    private MachineModels() {}
    public static final Map<MachineType, MachineModel> MODELS = new EnumMap<>(MachineType.class);
    public static void register(MachineType t, MachineModel m) { MODELS.put(t, m); }

    /** Model-space pixel point -> world position. */
    public static Vec3 toWorld(BlockPos pos, Direction facing, MachineType t, float x, float y, float z) {
        double lx = x / 16.0 - 0.5, lz = (z + 16 - 16 * t.d) / 16.0 - 0.5;
        double th = Math.toRadians(-facing.toYRot());
        double wx = lx * Math.cos(th) + lz * Math.sin(th), wz = -lx * Math.sin(th) + lz * Math.cos(th);
        return new Vec3(pos.getX() + 0.5 + wx, pos.getY() + y / 16.0, pos.getZ() + 0.5 + wz);
    }

    static String metalSprite(Metal m) {
        return m == null ? "minecraft:block/copper_block" : "indcomplex:block/" + m.id + "_block";
    }
    static float spin(MultiblockBlockEntity be, float pt, float rpmDeg) { return be.animActive() ? be.animTime(pt) * rpmDeg % 360 : 0; }

    /** Draw an item (3D) at model point, scaled. */
    static void item(RenderCtx r, ItemStack stack, float x, float y, float z, float scale, float yRot, MultiblockBlockEntity be, int light) {
        if (stack.isEmpty()) return;
        r.push().translate(x, y, z);
        r.pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(yRot));
        r.pose.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, r.pose, r.buffers(), be.getLevel(), 0);
        r.pop();
    }

    static void lightStack(RenderCtx r, MultiblockBlockEntity be, float x, float y, float z) {
        boolean on = be.animActive();
        r.sprite("paint_dark").box(x, y, z, x + 2, y + 1, z + 2);
        r.sprite("paint_green").glow(on).tint(on ? 0xFF55FF55 : 0xFF335533).box(x + .25f, y + 1, z + .25f, x + 1.75f, y + 2.5f, z + 1.75f);
        r.sprite("paint_yellow").glow(false).tint(0xFF886600).box(x + .25f, y + 2.5f, z + .25f, x + 1.75f, y + 4f, z + 1.75f);
        r.sprite("paint_red").glow(!on).tint(!on ? 0xFFFF4444 : 0xFF552222).box(x + .25f, y + 4f, z + .25f, x + 1.75f, y + 5.5f, z + 1.75f);
        r.noTint().glow(false);
    }

    static void screen(RenderCtx r, MultiblockBlockEntity be, float x0, float y0, float x1, float y1, float z) {
        r.sprite("control_screen").glow(true).box(x0, y0, z, x1, y1, z + 0.2f, 8);
        r.glow(false);
    }

    public static void init() {
        register(MachineType.MANUAL_LATHE, new ManualLathe());
        register(MachineType.CNC_LATHE, new CncLathe());
        register(MachineType.MANUAL_MILL, new ManualMill());
        register(MachineType.CNC_MILL, new CncMill(false));
        register(MachineType.FIVE_AXIS_MILL, new CncMill(true));
        register(MachineType.LASER_CUTTER, new Laser());
        register(MachineType.ASSEMBLY_BAY, new AssemblyBay());
        register(MachineType.QUALITY_LAB, new QualityLab());
        MachineModels.register(MachineType.PLATE_MILL, new PlateMillModel());
        YardModels.init();   // 043 yard
        DefenseMachineModels.init();   // 043 defense_industry
        BigMachineModels.init();
        FamilyModels.init();
    }

    // ------------------------------------------------------------------ tool paths
    /** Lathe roughing: {pass index, along 0..1 while cutting, retract 0..1 (0 while cutting)}. */
    static float[] lathePass(float p, int passes) {
        float f = Math.min(p, 0.9999f) * passes; int k = (int) f; float w = f - k;
        return w < 0.85f ? new float[]{k, w / 0.85f, 0} : new float[]{k, 1, (w - 0.85f) / 0.15f};
    }
    /** Turned stock between chuck face xs and end xe; tool x and current tool radius. */
    static final class Turn {
        float toolX, toolR, cutR, prevR, splitX; boolean retract;
        Turn(MultiblockBlockEntity be, float pt, float xs, float xe, float r0, float rf, int passes) {
            this(be.animActive(), be.animActive() ? be.animProgress(pt) : 0, xs, xe, r0, rf, passes);
        }
        Turn(boolean active, float p, float xs, float xe, float r0, float rf, int passes) {
            if (!active) { toolX = xe + 2; toolR = r0 + 1.5f; cutR = prevR = r0; splitX = xe; return; }
            float[] lp = lathePass(p, passes);
            int k = (int) lp[0];
            float dr = (r0 - rf) / passes;
            cutR = r0 - (k + 1) * dr; prevR = r0 - k * dr;
            float span = xe - xs - 1;
            if (lp[2] == 0) { toolX = xe - lp[1] * span; toolR = cutR; splitX = toolX; }
            else { retract = true; toolX = xs + 1 + lp[2] * span; toolR = cutR + 1.2f; splitX = xs + 1; prevR = cutR; }
        }
        void drawStock(RenderCtx r, float xs, float xe, float r0, float ay, float az) {
            if (splitX > xs) r.cylinder(0, (xs + splitX) / 2, ay, az, retract ? r0 : prevR, splitX - xs, 10);
            if (xe > splitX) r.cylinder(0, (splitX + xe) / 2, ay, az, cutR, xe - splitX, 10);
        }
    }

    // ------------------------------------------------------------------ lathes
    static final class ManualLathe implements MachineModel {
        static final float AXIS_Y = 24, AXIS_Z = 7.5f, XS = 13, XE = 23.5f, R0 = 2.1f, RF = 1.2f;
        Turn turn(MultiblockBlockEntity be, float pt) { return new Turn(be, pt, XS, XE, R0, RF, 3); }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                Turn q = turn(be, pt);
                MeshDraw.part(r, mm, far, "ml");
                r.push().translate(0, AXIS_Y, AXIS_Z).rotate(0, spin(be, pt, 900), 0, 0, 0);
                MeshDraw.part(r, mm, far, "ml_chuck");
                r.sprite(metalSprite(be.animMetal()));
                q.drawStock(r, XS, XE, R0, 0, 0);
                r.noTint().pop();
                MeshDraw.moved(r, mm, far, "ml_car", q.toolX, 0, 0);
                MeshDraw.moved(r, mm, far, "ml_post", q.toolX, 0, AXIS_Z + q.toolR);
                return;
            }
            int green = 0xFF7FA08A;
            Turn tn = turn(be, pt);
            // pedestals
            r.sprite("paint_green").tint(green).box(1, 0, 2, 10, 14, 14).box(22, 0, 2, 31, 14, 14);
            r.noTint().sprite("rubber_black").box(0.5f, 0, 1.5f, 10.5f, 1, 14.5f).box(21.5f, 0, 1.5f, 31.5f, 1, 14.5f);
            r.sprite("steel_bare").box(1, 14, 1, 31, 15, 15); // chip tray
            r.sprite("cast_iron").box(2, 15, 4, 30, 19, 11);    // bed
            r.sprite("chrome").box(2, 19, 4.5f, 30, 19.6f, 5.5f).box(2, 19, 9.5f, 30, 19.6f, 10.5f); // ways
            r.sprite("chrome").cylinder(0, 16, 17, 12, 0.35f, 26, 6);
            r.sprite("paint_green").tint(green).box(2, 19, 3, 10, 29, 12);
            r.noTint().sprite("steel_bare").box(3, 26, 12, 6, 28, 12.6f, 8);
            r.sprite("red_button").box(7, 25.5f, 12, 9, 27.5f, 12.5f);
            r.sprite("chrome").box(4, 21, 12, 4.8f, 24, 14).cylinder(0, 4.4f, 24.3f, 14, 0.6f, 1.2f, 6); // lever
            // spindle + chuck + stock (spinning)
            float a = spin(be, pt, 900);
            r.push().rotate(0, a, 0, AXIS_Y, AXIS_Z);
            r.sprite("chrome").cylinder(0, 11.5f, AXIS_Y, AXIS_Z, 3.6f, 3, 10);
            r.sprite("paint_dark");
            for (int i = 0; i < 3; i++) { r.push().rotate(0, i * 120, 0, AXIS_Y, AXIS_Z); r.box(12.6f, AXIS_Y + 1.8f, AXIS_Z - .6f, 13.8f, AXIS_Y + 3.4f, AXIS_Z + .6f); r.pop(); }
            r.sprite(metalSprite(be.animMetal()));
            tn.drawStock(r, XS, XE, R0, AXIS_Y, AXIS_Z);
            r.pop();
            // tailstock (live center)
            r.sprite("paint_green").tint(green).box(25, 19, 4, 30, 26, 11);
            r.noTint().sprite("chrome").cylinder(0, 24.5f, AXIS_Y, AXIS_Z, 0.9f, 1.6f, 6);
            r.sprite("steel_bare").cylinder(0, 30.6f, AXIS_Y - 1, AXIS_Z, 2.2f, 0.6f, 8);
            // carriage follows the tool
            float cx = tn.toolX;
            float toolZ = AXIS_Z + tn.toolR;
            r.sprite("paint_green").tint(green).box(cx - 3, 19, 3, cx + 3, 21, 12);
            r.box(cx - 3.5f, 13, 11, cx + 3.5f, 21, 13); // apron
            r.noTint().sprite("steel_bare").cylinder(2, cx - 1.5f, 16.5f, 13.6f, 1.6f, 0.6f, 8);
            r.sprite("cast_iron").box(cx - 2, 21, toolZ - 3, cx + 2, 22.5f, toolZ + 4);   // cross slide follows depth
            r.sprite("paint_dark").box(cx - 1.5f, 22.5f, toolZ + 0.8f, cx + 1.5f, 25.5f, toolZ + 3.5f);  // tool post
            r.sprite("steel_bare").box(cx - .6f, AXIS_Y - .4f, toolZ, cx + .6f, AXIS_Y + .4f, toolZ + 1.5f);  // tool
            // motor at back
            r.sprite("paint_dark").cylinder(0, 6, 8, 1.5f, 3.5f, 7, 10);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            Turn tn = turn(be, pt);
            return tn.retract ? null : new float[]{tn.toolX, AXIS_Y, AXIS_Z + tn.toolR};
        }
    }

    static final class CncLathe implements MachineModel {
        static final float AY = 21, AZ = 15, XS = 15, XE = 28, R0 = 2.6f, RF = 1.4f;
        Turn turn(MultiblockBlockEntity be, float pt) { return new Turn(be, pt, XS, XE, R0, RF, 4); }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            int light = 0xFFE4E8EC, blue = 0xFF3A6FB0;
            Turn tn = turn(be, pt);
            Mesh m = MeshDraw.pick("cnc_lathe");
            if (m != null) { mesh(be, r, m, tn, pt); return; }
            r.sprite("rubber_black").box(0, 0, 2, 40, 1, 31);
            r.sprite("paint_light").tint(light).box(0, 1, 2, 40, 13, 31);
            r.sprite("paint_blue").tint(blue).box(0, 12, 30.9f, 40, 13, 31.2f, 8);
            // enclosure walls
            r.sprite("paint_light").tint(light).box(0, 13, 2, 40, 31, 4).box(0, 13, 4, 2, 31, 30).box(38, 13, 4, 40, 31, 30)
                    .box(0, 29, 4, 40, 31, 30).box(2, 13, 28, 38, 16, 30).box(2, 27, 28, 38, 29, 30).box(26, 16, 28, 38, 27, 30);
            r.sprite("vent_grille").noTint().box(38, 18, 8, 40.05f, 26, 20, 32);
            r.sprite("paint_blue").tint(blue).box(0, 29, 29.8f, 40, 30, 30.2f, 8);
            r.sprite("paint_dark").noTint().box(2, 16, 28.5f, 3, 27, 29.5f).box(25, 16, 28.5f, 26, 27, 29.5f);
            r.sprite("chrome").box(23, 19, 29.5f, 24, 24, 30.5f);
            // interior: slant bed, headstock, chuck, stock
            r.sprite("steel_bare").box(2, 13, 4, 38, 14, 28);
            r.sprite("cast_iron").box(3, 14, 6, 37, 17, 26);
            r.sprite("paint_dark").box(3, 14, 6, 12, 27, 22);
            float a = spin(be, pt, 1600);
            r.push().rotate(0, a, 0, AY, AZ);
            r.sprite("chrome").cylinder(0, 13.5f, AY, AZ, 4.5f, 3, 12);
            r.sprite("paint_dark");
            for (int i = 0; i < 3; i++) { r.push().rotate(0, i * 120, 0, AY, AZ); r.box(15, AY + 2.4f, AZ - .7f, 16.5f, AY + 4.4f, AZ + .7f); r.pop(); }
            r.sprite(metalSprite(be.animMetal()));
            tn.drawStock(r, XS, XE, R0, AY, AZ);
            r.pop();
            // turret on cross slide: follows tool X and radius
            float tx = tn.toolX, tz = AZ + tn.toolR;
            r.sprite("cast_iron").box(tx - 4, 17, 18, tx + 4, 18.5f, 27);
            r.sprite("paint_dark").box(tx - 3, 18.5f, tz + 4, tx + 3, AY - 2, tz + 10);
            float index = be.animActive() ? 0 : 22.5f;
            r.push().rotate(2, index, tx, AY, tz + 7);
            r.sprite("paint_light").tint(light).cylinder(2, tx, AY, tz + 7, 4.5f, 4, 8);
            r.noTint().sprite("steel_bare");
            for (int i = 0; i < 8; i++) { r.push().rotate(2, i * 45, tx, AY, tz + 7); r.box(tx - 1, AY + 4, tz + 5.5f, tx + 1, AY + 5.5f, tz + 8.5f); r.pop(); }
            r.pop();
            r.sprite("steel_bare").box(tx - .5f, AY - .5f, tz, tx + .5f, AY + .5f, tz + 5);
            // coolant nozzle
            r.sprite("paint_blue").tint(blue).cylinder(0, tx + 2, AY + 3, tz + 1, 0.35f, 3, 6);
            r.noTint();
            // pendant
            r.sprite("paint_light").tint(light).box(40, 1, 22, 47.5f, 30, 29);
            r.noTint();
            screen(r, be, 41, 21, 46.5f, 28, 29);
            r.sprite("control_panel").box(41, 13, 29, 46.5f, 20, 29.2f, 8);
            r.sprite("red_button").box(42.5f, 8, 29, 45, 10.5f, 29.4f);
            // chip conveyor
            r.sprite("paint_dark").box(40, 1, 4, 47, 9, 14).box(42, 9, 4, 47, 16, 9);
            lightStack(r, be, 35, 31, 26);
            r.sprite("glass").box(3, 16, 28.8f, 25, 27, 29.2f);
            r.noTint();
        }
        /** tools/mesh/enclosures.py "cnc_lathe"; the turned stock stays drawn here. */
        private void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, Turn tn, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float a = MeshDebug.demo ? 34 : spin(be, pt, 1600);
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            r.push().rotate(0, a, 0, AY, AZ);
            MeshDraw.part(r, m, far, "chuck");
            r.sprite(metalSprite(be.animMetal())).noTint();
            tn.drawStock(r, XS, XE, R0, AY, AZ);
            r.pop();
            float dx = tn.toolX - XE;
            MeshDraw.moved(r, m, far, "saddle", dx, 0, 0);
            r.push().translate(dx, 0, tn.toolR - R0);
            MeshDraw.part(r, m, far, "turret");
            MeshDraw.spun(r, m, far, "disc", 2, on ? 0 : 22.5f, XE, AY, AZ + R0 + 6);
            r.pop();
            screen(r, be, 41, 21, 46.5f, 28, 29);
            MeshDraw.part(r, m, far, "glass");
            r.noTint();
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            Turn tn = turn(be, pt);
            return tn.retract ? null : new float[]{tn.toolX, AY, AZ + tn.toolR};
        }
    }

    // ------------------------------------------------------------------ mills
    /** Pocketing: {x frac 0..1, z frac 0..1, depth of current layer 0..1}. */
    static float[] pocket(float p, int layers, int rows) {
        float f = Math.min(p, 0.9999f) * layers; int L = (int) f; float w = f - L;
        float g = w * rows; int row = Math.min(rows - 1, (int) g); float u = g - row;
        if (row % 2 == 1) u = 1 - u;
        return new float[]{u, rows == 1 ? 0.5f : row / (float) (rows - 1), (L + 1) / (float) layers};
    }
    /** Block of stock [x0,x1]x[y0,y1]x[z0,z1] with a pocket inset by `wall`, depth d. */
    static void pocketStock(RenderCtx r, float x0, float y0, float z0, float x1, float y1, float z1, float wall, float d) {
        if (d <= 0.01f) { r.box(x0, y0, z0, x1, y1, z1); return; }
        float fy = y1 - d;
        r.box(x0, y0, z0, x1, fy, z1);
        r.box(x0, fy, z0, x0 + wall, y1, z1).box(x1 - wall, fy, z0, x1, y1, z1)
                .box(x0 + wall, fy, z0, x1 - wall, y1, z0 + wall).box(x0 + wall, fy, z1 - wall, x1 - wall, y1, z1);
    }

    static final class ManualMill implements MachineModel {
        // stock (table-local, table offset 0): x 12..20, z 17.5..22.5, top y 20.5; pocket inset 1, max depth 1.6
        static final float SX0 = 12, SX1 = 20, SZ0 = 17.5f, SZ1 = 22.5f, STOP = 20.5f, TOOL_X = 16, TOOL_Z = 20, DEPTH = 1.6f;
        float[] state(MultiblockBlockEntity be, float pt) { // {tableX, tableZ, depth}
            if (!be.animActive()) return new float[]{0, 0, 0};
            float[] pk = pocket(be.animProgress(pt), 3, 3);
            float px = SX0 + 1.8f + pk[0] * (SX1 - SX0 - 3.6f), pz = SZ0 + 1.8f + pk[1] * (SZ1 - SZ0 - 3.6f);
            return new float[]{TOOL_X - px, TOOL_Z - pz, pk[2] * DEPTH};
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                float[] st = state(be, pt);
                MeshDraw.part(r, mm, far, "mm");
                r.push().translate(0, 0, st[1]);
                MeshDraw.part(r, mm, far, "mm_saddle");
                r.push().translate(st[0], 0, 0);
                MeshDraw.part(r, mm, far, "mm_table");
                r.sprite(metalSprite(be.animMetal()));
                pocketStock(r, SX0 + .5f, 17.5f, SZ0, SX1 - .5f, STOP, SZ1, 1, st[2]);
                r.pop(); r.pop();
                float tip = STOP - st[2];
                r.noTint().push().rotate(1, spin(be, pt, 1200), 16, 0, 20);
                r.sprite("chrome").cylinder(1, 16, tip + 3, 20, 1.2f, 1.2f, 12).cylinder(1, 16, 22.4f + (tip + 3.2f - 22.4f) / 2, 20, 1.0f, Math.max(0.1f, 22.4f - (tip + 3.2f)), 10);
                r.sprite("steel_bare").cylinder(1, 16, tip + 1.2f, 20, 0.6f, 2.4f, 8);
                r.pop();
                return;
            }
            int green = 0xFF7FA08A;
            float[] st = state(be, pt);
            r.sprite("paint_green").tint(green).box(6, 0, 3, 26, 3, 29); // base
            r.box(10, 3, 3, 22, 26, 12);   // column
            r.box(9, 7, 12, 23, 13, 27);   // knee
            r.noTint().sprite("chrome").box(14, 3, 14, 18, 7, 22); // elevating screw cover
            r.sprite("steel_bare").cylinder(2, 16, 10, 27.6f, 1.6f, 0.6f, 8); // knee crank
            // saddle moves in z
            r.push().translate(0, 0, st[1]);
            r.sprite("cast_iron").box(10, 13, 15, 22, 14.5f, 25);
            r.sprite("steel_bare").cylinder(2, 16, 13.7f, 25.6f, 1.3f, 0.6f, 8);
            // table moves in x
            r.push().translate(st[0], 0, 0);
            r.sprite("cast_iron").box(1, 14.5f, 16.5f, 31, 16, 23.5f);
            r.sprite("paint_dark").box(1, 15.8f, 18, 31, 16.05f, 18.6f, 2).box(1, 15.8f, 21.4f, 31, 16.05f, 22, 2);
            r.sprite("steel_bare").cylinder(0, 0, 15.2f, 20, 2, 0.6f, 8).cylinder(0, 32, 15.2f, 20, 2, 0.6f, 8);
            r.sprite("paint_dark").box(11, 16, 17, 21, 17.5f, 23).box(11, 17.5f, 17, 12, 20, 23).box(20, 17.5f, 17, 21, 20, 23);
            r.sprite(metalSprite(be.animMetal()));
            pocketStock(r, SX0 + .5f, 17.5f, SZ0, SX1 - .5f, STOP, SZ1, 1, st[2]);
            r.pop(); r.pop();
            // ram + head
            r.sprite("paint_green").tint(green).box(12, 26, 3, 20, 30, 17);
            r.cylinder(1, 16, 24.5f, 18.5f, 3.6f, 5, 10);  // head body
            r.box(13, 22.5f, 16, 19, 27, 21);
            r.noTint().sprite("paint_dark").cylinder(1, 16, 30, 18.5f, 3, 4, 10); // motor
            r.sprite("chrome").cylinder(0, 20.5f, 24.5f, 18.5f, 0.4f, 3, 6); // quill handle
            float tip = STOP - st[2];
            float a = spin(be, pt, 1200);
            r.push().rotate(1, a, 16, 0, 20);
            r.sprite("chrome").cylinder(1, 16, tip + 2.6f + .4f, 20, 1.2f, 1.2f, 8);
            r.sprite("steel_bare").cylinder(1, 16, tip + 1.2f, 20, 0.6f, 2.4f, 6);
            r.sprite("chrome").cylinder(1, 16, 22.2f + (tip + 3.2f - 22.2f) / 2, 20, 1.0f, Math.max(0.1f, 22.2f - (tip + 3.2f)), 8); // quill
            r.pop();
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            float[] st = state(be, pt);
            return new float[]{TOOL_X, STOP - st[2], TOOL_Z};
        }
    }

    static final class CncMill implements MachineModel {
        final boolean five;
        CncMill(boolean five) { this.five = five; }
        /** {tableX, tableZ, depth} following a pocketing path under a fixed spindle. */
        float[] state(MultiblockBlockEntity be, float pt) {
            if (!be.animActive() || five) return new float[]{0, 0, 0};
            float[] pk = pocket(be.animProgress(pt), 4, 4);
            return new float[]{-(pk[0] - 0.5f) * 3.6f, -(pk[1] - 0.5f) * 2.6f, pk[2] * 1.8f};
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            int body = five ? 0xFFF0F2F4 : 0xFFE4E8EC, accent = five ? 0xFF2B3E66 : 0xFF3A6FB0;
            float W = five ? 40 : 38, D = five ? 46 : 31, H = 46;
            float front = D, zBack = 2;
            Mesh mesh = MeshDraw.pick(five ? "five_axis" : "cnc_mill");
            if (mesh != null) { if (five) mesh(be, r, mesh, pt); else small(be, r, mesh, pt); return; }
            r.sprite("rubber_black").box(0, 0, zBack, W, 1, front);
            r.sprite("paint_light").tint(body).box(0, 1, zBack, W, 10, front);
            r.sprite("paint_blue").tint(accent).box(0, 9, front - .1f, W, 10, front + .2f, 8);
            // walls
            r.sprite("paint_light").tint(body).box(0, 10, zBack, W, H, zBack + 2).box(0, 10, zBack + 2, 2, H, front - 2)
                    .box(W - 2, 10, zBack + 2, W, H, front - 2).box(0, H - 2, zBack + 2, W, H, front - 2)
                    .box(2, 10, front - 2, W - 2, 13, front).box(2, 38, front - 2, W - 2, H - 2, front);
            r.sprite("paint_blue").tint(accent).box(0, H - 2, front - .2f, W, H - 1, front + .2f, 8);
            r.noTint().sprite("vent_grille").box(-0.05f, 24, zBack + 6, 0, 34, zBack + 18, 16);
            r.sprite("paint_dark").box(2, 13, front - 1.5f, 3, 38, front - .5f).box(W - 3, 13, front - 1.5f, W - 2, 38, front - .5f)
                    .box(W / 2 - .5f, 13, front - 1.5f, W / 2 + .5f, 38, front - .5f);
            r.sprite("chrome").box(W / 2 - 3, 22, front - .5f, W / 2 - 2, 30, front + .5f).box(W / 2 + 2, 22, front - .5f, W / 2 + 3, 30, front + .5f);
            // interior floor
            r.sprite("steel_bare").box(2, 10, zBack + 2, W - 2, 11, front - 2);
            float cx = W / 2, cz = five ? 22 : 17;
            float[] st = state(be, pt);
            float tx = st[0], tz = st[1];
            if (!five) {
                r.sprite("cast_iron").box(cx - 9, 11, cz - 7, cx + 9, 13, cz + 7);
                r.push().translate(0, 0, tz);
                r.sprite("cast_iron").box(cx - 8, 13, cz - 6, cx + 8, 14, cz + 6);
                r.push().translate(tx, 0, 0);
                r.sprite("cast_iron").box(cx - 11, 14, cz - 5, cx + 11, 15.5f, cz + 5);
                r.sprite("paint_dark").box(cx - 4, 15.5f, cz - 3.5f, cx + 4, 17, cz + 3.5f);
                r.sprite(metalSprite(be.animMetal()));
                pocketStock(r, cx - 3.5f, 17, cz - 3, cx + 3.5f, 19.5f, cz + 3, 0.8f, st[2]);
                r.pop(); r.pop();
            } else {
                // trunnion: two uprights + tilting cradle + rotary platter
                r.sprite("cast_iron").box(cx - 13, 11, cz - 7, cx + 13, 13, cz + 7);
                r.sprite("paint_light").tint(0xFF2B3E66).box(cx - 13, 13, cz - 5, cx - 9, 24, cz + 5).box(cx + 9, 13, cz - 5, cx + 13, 24, cz + 5);
                float tilt = be.animActive() ? Mth.sin(be.animTime(pt) * 0.8f) * 30 : 0;
                r.push().rotate(0, tilt, 0, 20, cz);
                r.noTint().sprite("cast_iron").box(cx - 9, 16, cz - 5, cx + 9, 18, cz + 5);
                float c = be.animActive() ? be.animTime(pt) * 40 % 360 : 0;
                r.push().rotate(1, c, cx, 0, cz);
                r.sprite("chrome").cylinder(1, cx, 19, cz, 4.5f, 2, 12);
                r.sprite(metalSprite(be.animMetal())).cylinder(1, cx, 21.5f, cz, 3, 3, 10);
                r.pop(); r.pop();
            }
            // spindle head on column
            r.sprite("paint_dark").noTint().box(cx - 5, 14, zBack + 2, cx + 5, H - 2, zBack + 8);
            float hy = five ? (be.animActive() ? 30 + Mth.sin(be.animTime(pt) * 2) * 0.6f : 31.5f) : (be.animActive() ? 24.5f - st[2] : 27.5f);
            r.sprite("paint_light").tint(body).box(cx - 4, hy, zBack + 6, cx + 4, hy + 12, cz + 3);
            r.noTint();
            float a = spin(be, pt, 2400);
            r.push().rotate(1, a, cx, 0, cz);
            r.sprite("chrome").cylinder(1, cx, hy - 1, cz, 2, 2, 10);
            r.sprite("steel_bare").cylinder(1, cx, hy - 3.5f, cz, 0.7f, 3, 6);
            r.pop();
            // tool carousel
            r.sprite("paint_light").tint(body).cylinder(2, 6, H - 10, zBack + 10, 4, 6, 12);
            r.noTint();
            // pendant
            r.sprite("paint_light").tint(body).box(W, 6, front - 9, W + 7.5f, H - 6, front - 1);
            r.noTint();
            screen(r, be, W + 1, H - 16, W + 6.5f, H - 8, front - 1);
            r.sprite("control_panel").box(W + 1, H - 26, front - 1, W + 6.5f, H - 18, front - .8f, 8);
            r.sprite("red_button").box(W + 2.5f, H - 31, front - 1, W + 5, H - 28.5f, front - .6f);
            lightStack(r, be, W - 4, H, front - 4);
            r.sprite("glass").box(3, 13, front - 1.2f, W - 3, 38, front - .8f);
            r.noTint();
        }
        /** tools/mesh/machining.py "five_axis". */
        private void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : be.animTime(pt);
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            r.push().rotate(0, on ? Mth.sin(t * 0.8f) * 30 : 0, 0, 20, 22);
            MeshDraw.part(r, m, far, "cradle");
            r.push().rotate(1, on ? t * 40 % 360 : 0, 20, 0, 22);
            MeshDraw.part(r, m, far, "platter");
            r.sprite(metalSprite(be.animMetal())).noTint().cylinder(1, 20, 21.9f, 22, 2.6f, 3, 14);
            r.pop().pop();
            r.push().translate(0, on ? Mth.sin(t * 2) * 0.6f : 1.5f, 0);
            MeshDraw.part(r, m, far, "head");
            MeshDraw.spun(r, m, far, "spindle", 1, on ? t * 2400 % 360 : 0, 20, 0, 22);
            r.pop();
            MeshDraw.spun(r, m, far, "drum", 2, on ? t * 14 % 360 : 0, 7.5f, 35, 12);
            screen(r, be, 41.3f, 33.8f, 46.3f, 40.2f, 45);
            MeshDraw.part(r, m, far, "glass");
            r.noTint();
            MeshDebug.drawn(start);
        }
        /** tools/mesh/enclosures.py "cnc_mill"; the pocketed stock stays drawn here. */
        private void small(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : be.animTime(pt);
            float[] st = state(be, pt);
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            MeshDraw.moved(r, m, far, "saddle", 0, 0, st[1]);
            r.push().translate(st[0], 0, st[1]);
            MeshDraw.part(r, m, far, "table");
            r.sprite(metalSprite(be.animMetal())).noTint();
            pocketStock(r, 15.5f, 17, 14, 22.5f, 19.5f, 20, 0.8f, st[2]);
            r.pop();
            r.push().translate(0, be.animActive() ? -3 - st[2] : 0, 0);
            MeshDraw.part(r, m, far, "head");
            MeshDraw.spun(r, m, far, "spindle", 1, on ? t * 2400 % 360 : 0, 19, 0, 17);
            r.pop();
            MeshDraw.spun(r, m, far, "drum", 2, on ? t * 14 % 360 : 0, 7, 33, 12);
            screen(r, be, 39, 30, 44.5f, 38, 30);
            MeshDraw.part(r, m, far, "glass");
            r.noTint();
            MeshDebug.drawn(start);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
            float W = five ? 40 : 38, cz = five ? 22 : 17;
            if (five) return new float[]{W / 2, 24.5f, cz};
            return new float[]{W / 2, 19.5f - state(be, pt)[2], cz};
        }
    }

    // ------------------------------------------------------------------ laser
    static final class Laser implements MachineModel {
        // Nested sheet: two brackets, each = 2 pierced holes + rounded outer contour. Rapids between features (beam off).
        static final float[] PX, PZ, PS; static final boolean[] PCUT; static final float PL;
        static {
            java.util.List<float[]> pts = new java.util.ArrayList<>(); // x, z, cut(0/1)
            pts.add(new float[]{8, 16, 0});
            for (float ox : new float[]{9, 27}) {
                for (float[] hole : new float[][]{{ox + 4, 11.5f}, {ox + 10, 20.5f}}) {
                    for (int i = 0; i <= 16; i++) {
                        float a = i / 16f * Mth.TWO_PI;
                        pts.add(new float[]{hole[0] + Mth.cos(a) * 1.6f, hole[1] + Mth.sin(a) * 1.6f, i == 0 ? 0 : 1});
                    }
                }
                float x0 = ox, x1 = ox + 14, z0 = 7.5f, z1 = 24.5f, rr = 2.5f;
                float[][] corners = {{x1 - rr, z0 + rr, -90}, {x1 - rr, z1 - rr, 0}, {x0 + rr, z1 - rr, 90}, {x0 + rr, z0 + rr, 180}};
                boolean first = true;
                for (float[] c : corners) for (int i = 0; i <= 4; i++) {
                    float a = (c[2] + i * 22.5f) * Mth.DEG_TO_RAD;
                    pts.add(new float[]{c[0] + Mth.cos(a) * rr, c[1] + Mth.sin(a) * rr, first ? 0 : 1}); first = false;
                }
                pts.add(new float[]{x1 - rr, z0, 1});
            }
            pts.add(new float[]{8, 16, 0});
            int n = pts.size(); PX = new float[n]; PZ = new float[n]; PS = new float[n]; PCUT = new boolean[n];
            float acc = 0;
            for (int i = 0; i < n; i++) {
                float[] q = pts.get(i); PX[i] = q[0]; PZ[i] = q[1]; PCUT[i] = q[2] > 0;
                if (i > 0) acc += Mth.sqrt((PX[i] - PX[i - 1]) * (PX[i] - PX[i - 1]) + (PZ[i] - PZ[i - 1]) * (PZ[i] - PZ[i - 1])) * (PCUT[i] ? 1f : 0.25f);
                PS[i] = acc;
            }
            PL = acc;
        }
        /** {x, z, beamOn(0/1)} at fraction u of the program. */
        static float[] at(float u) {
            float t = Mth.clamp(u, 0, 1) * PL;
            for (int i = 1; i < PX.length; i++) if (PS[i] >= t) {
                float f = (t - PS[i - 1]) / Math.max(1e-4f, PS[i] - PS[i - 1]);
                return new float[]{Mth.lerp(f, PX[i - 1], PX[i]), Mth.lerp(f, PZ[i - 1], PZ[i]), PCUT[i] ? 1 : 0};
            }
            return new float[]{PX[0], PZ[0], 0};
        }
        /** Draw the kerf cut so far at program fraction u; path point (x,z) maps to (x*s+ox, z*s+oz). */
        static void kerf(RenderCtx r, float u, float y, float s, float ox, float oz) {
            float tNow = Mth.clamp(u, 0, 1) * PL;
            r.sprite("rubber_black").tint(0xFF1A1A1A);
            for (int i = 1; i < PX.length && PS[i - 1] < tNow; i++) {
                if (!PCUT[i]) continue;
                float segT = Math.min(1, (tNow - PS[i - 1]) / Math.max(1e-4f, PS[i] - PS[i - 1]));
                float dx = PX[i] - PX[i - 1], dz = PZ[i] - PZ[i - 1], len = Mth.sqrt(dx * dx + dz * dz) * segT * s;
                int steps = Math.max(1, (int) (len / 0.5f));
                for (int k = 0; k <= steps; k++) {
                    float f = segT * k / steps, x = (PX[i - 1] + dx * f) * s + ox, z = (PZ[i - 1] + dz * f) * s + oz;
                    r.box(x - .3f, y, z - .3f, x + .3f, y + .06f, z + .3f, 2);
                }
            }
        }
        float[] head(MultiblockBlockEntity be, float pt) {
            if (!be.animActive()) return new float[]{8, 16, 0};
            return at(be.animProgress(pt));
        }
        static int sheetTint(net.indcomplex.material.Metal m) {
            if (m == null) return 0xFFD08A5C;
            return switch (m.id) { case "aluminum" -> 0xFFE2E6EA; case "titanium" -> 0xFFB4AEA4; case "inconel" -> 0xFFA6A894; default -> 0xFFC2C8D0; };
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                float[] h = head(be, pt);
                boolean cut = be.animActive() && h[2] > 0 && (be.clientTicks / 2) % 7 != 0;
                MeshDraw.part(r, mm, far, "lc");
                r.sprite("steel_bare").tint(sheetTint(be.animMetal())).box(6, 12.6f, 5, 44, 13.1f, 27);
                if (be.animActive()) kerf(r, be.animProgress(pt), 13.1f, 1, 0, 0);
                r.noTint();
                MeshDraw.moved(r, mm, far, "lc_gan", h[0], 0, 0);
                MeshDraw.moved(r, mm, far, "lc_head", h[0], 0, h[1]);
                if (cut) r.sprite("paint_red").tint(0xFFFF5030).glow(true).box(h[0] - .25f, 13.1f, h[1] - .25f, h[0] + .25f, 13.4f, h[1] + .25f);
                r.noTint().glow(false);
                screen(r, be, 52.5f, 16, 62.5f, 24, 29);
                lightStack(r, be, 60, 26.4f, 25);
                return;
            }
            int yellow = 0xFFF2C230, light = 0xFFE4E8EC;
            r.sprite("paint_dark").box(0, 0, 0, 2, 11, 2).box(48, 0, 0, 50, 11, 2).box(0, 0, 30, 2, 11, 32).box(48, 0, 30, 50, 11, 32);
            r.box(0, 8, 0, 50, 12, 32);
            r.sprite("laser_bed").box(2, 12, 2, 48, 12.6f, 30, 2);
            r.sprite("paint_light").tint(light).box(0, 12, 0, 50, 14, 2).box(0, 12, 30, 50, 14, 32);
            r.sprite("paint_yellow").tint(yellow).box(1, 14, 0.5f, 49, 15, 1.5f).box(1, 14, 30.5f, 49, 15, 31.5f);
            r.sprite("steel_bare").tint(sheetTint(be.animMetal())).box(6, 12.6f, 5, 44, 13.1f, 27);
            float[] h = head(be, pt);
            // kerf: everything cut so far this cycle
            if (be.animActive()) kerf(r, be.animProgress(pt), 13.1f, 1, 0, 0);
            r.noTint();
            float gx = h[0], hz = h[1];
            r.sprite("paint_yellow").tint(yellow).box(gx - 3, 15, -0.5f, gx + 3, 20, 32.5f);
            r.box(gx - 3.5f, 12, -1, gx + 3.5f, 16, 1).box(gx - 3.5f, 12, 31, gx + 3.5f, 16, 33);
            r.noTint().sprite("paint_dark").box(gx - 2, 14.5f, hz - 2, gx + 2, 21, hz + 2);
            r.sprite("chrome").cylinder(1, gx, 14, hz, 0.8f, 1.2f, 6);
            if (be.animActive() && h[2] > 0 && (be.clientTicks / 2) % 7 != 0)
                r.sprite("paint_red").tint(0xFFFF5030).glow(true).box(gx - .25f, 13.1f, hz - .25f, gx + .25f, 13.4f, hz + .25f);
            r.noTint().glow(false);
            // cabinet + chiller
            r.sprite("paint_light").tint(light).box(51, 0, 3, 64, 26, 29);
            r.noTint();
            screen(r, be, 52.5f, 16, 62.5f, 24, 29);
            r.sprite("control_panel").box(52.5f, 8, 29, 62.5f, 14, 29.2f, 8);
            r.sprite("vent_grille").box(64, 4, 6, 64.05f, 20, 26, 32);
            r.sprite("paint_dark").cylinder(1, 57, 30, 8, 2, 8, 8);
            lightStack(r, be, 60, 26, 25);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { float[] h = head(be, pt); return h[2] > 0 ? new float[]{h[0], 13.2f, h[1]} : null; }
        @Override public int effect() { return 1; }
    }

    // ------------------------------------------------------------------ assembly bay
    static final class AssemblyBay implements MachineModel {
        /** the mesh robot at (7, 0, 24) */
        private static void arm(RenderCtx r, Mesh m, boolean far, float yaw, float sh, float el) {
            r.push().translate(7, 0, 24).rotate(1, yaw, 0, 0, 0);
            MeshDraw.part(r, m, far, "ab_turn");
            r.push().translate(0, 8, 0).rotate(2, sh, 0, 0, 0);
            MeshDraw.part(r, m, far, "ab_upper");
            r.push().translate(0, 10, 0).rotate(2, el, 0, 0, 0);
            MeshDraw.part(r, m, far, "ab_fore");
            r.pop(); r.pop(); r.pop();
        }
        void arm(RenderCtx r, float bx, float bz, float yaw, float sh, float el) {
            int yellow = 0xFFF2B21E;
            r.sprite("paint_dark").noTint().cylinder(1, bx, 3, bz, 3, 2, 10);
            r.push().rotate(1, yaw, bx, 0, bz);
            r.sprite("paint_yellow").tint(yellow).cylinder(1, bx, 6, bz, 2.2f, 4, 10);
            r.push().rotate(2, sh, bx, 8, bz);
            r.box(bx - 1.2f, 8, bz - 1.2f, bx + 1.2f, 18, bz + 1.2f);
            r.push().rotate(2, el, bx, 18, bz);
            r.noTint().sprite("paint_dark").cylinder(2, bx, 18, bz, 1.6f, 3, 8);
            r.sprite("paint_yellow").tint(yellow).box(bx - 1, 18, bz - 1, bx + 9, 20, bz + 1);
            r.noTint().sprite("steel_bare").box(bx + 9, 17, bz - 1.5f, bx + 10, 21, bz + 1.5f);
            r.pop(); r.pop(); r.pop();
            r.noTint();
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                float t = be.animTime(pt), on = be.animActive() ? 1 : 0;
                MeshDraw.part(r, mm, far, "ab");
                arm(r, mm, far, on * Mth.sin(t * 1.3f) * 35, -40 + on * Mth.sin(t * 2.1f) * 15, 70 + on * Mth.cos(t * 1.7f) * 20);
                r.push().rotate(1, 180, 24, 0, 24);
                arm(r, mm, far, on * Mth.sin(t * 1.1f + 1) * 35, -40 + on * Mth.sin(t * 1.8f + 2) * 15, 70 + on * Mth.cos(t * 1.5f + 1) * 20);
                r.pop();
                if (be instanceof ProductionMachineBlockEntity m && m.job() != null && (m.animActive() || m.running()))
                    item(r, m.job().result(), 24, 15, 24, 0.9f, be.animActive() ? t * 20 : 0, be, r.light());
                screen(r, be, 39, 9, 45, 13.5f, 46);
                lightStack(r, be, 43.9f, 14.6f, 43);
                return;
            }
            r.sprite("concrete").box(0, 0, 0, 48, 1, 48, 0b111110);
            r.sprite("warning_stripes").box(0, 1, 0, 48, 1.1f, 2, 2).box(0, 1, 46, 48, 1.1f, 48, 2).box(0, 1, 2, 2, 1.1f, 46, 2).box(46, 1, 2, 48, 1.1f, 46, 2);
            // bench
            r.sprite("paint_dark").box(15, 1, 17, 17, 10, 19).box(31, 1, 17, 33, 10, 19).box(15, 1, 29, 17, 10, 31).box(31, 1, 29, 33, 10, 31);
            r.sprite("steel_bare").box(14, 10, 16, 34, 12, 32);
            // rack
            r.sprite("paint_dark").box(4, 1, 3, 5, 28, 9).box(43, 1, 3, 44, 28, 9);
            r.sprite("steel_bare");
            for (int i = 0; i < 4; i++) r.box(4, 6 + i * 7, 3, 44, 7 + i * 7, 9);
            r.sprite("paint_blue").tint(0xFF3A6FB0).box(7, 7, 4, 13, 11, 8).box(30, 14, 4, 36, 18, 8);
            r.sprite("paint_red").tint(0xFFB03030).box(18, 7, 4, 24, 10, 8).box(10, 21, 4, 16, 25, 8);
            r.sprite("paint_olive").tint(0xFF6B7A3A).box(26, 21, 4, 34, 24, 8).box(36, 7, 4, 41, 10, 8);
            r.noTint();
            float t = be.animTime(pt), on = be.animActive() ? 1 : 0;
            arm(r, 7, 24, 0 + on * Mth.sin(t * 1.3f) * 35, -40 + on * Mth.sin(t * 2.1f) * 15, 70 + on * Mth.cos(t * 1.7f) * 20);
            r.push().rotate(1, 180, 24, 0, 24);
            arm(r, 7, 24, on * Mth.sin(t * 1.1f + 1) * 35, -40 + on * Mth.sin(t * 1.8f + 2) * 15, 70 + on * Mth.cos(t * 1.5f + 1) * 20);
            r.pop();
            // product on bench
            if (be instanceof ProductionMachineBlockEntity m && m.job() != null && (m.animActive() || m.running()))
                item(r, m.job().result(), 24, 15, 24, 0.9f, be.animActive() ? t * 20 : 0, be, r.light());
            // control station
            r.sprite("paint_light").tint(0xFFE4E8EC).box(38, 1, 38, 46, 14, 46);
            r.noTint();
            screen(r, be, 39, 9, 45, 13.5f, 46);
            lightStack(r, be, 44, 14, 44);
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{24, 13, 24}; }
        @Override public int effect() { return 1; }
    }

    // ------------------------------------------------------------------ CMM
    static final class QualityLab implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            int white = 0xFFF2F2F2;
            Mesh mesh = MeshDraw.pick("quality_lab");
            if (mesh != null) { mesh(be, r, mesh, pt); return; }
            r.sprite("paint_white").tint(white).box(2, 0, 3, 30, 13, 29);
            r.noTint().sprite("cast_iron").tint(0xFF3C3C40).box(1, 13, 2, 31, 17, 30);
            float t = be.animTime(pt), on = be.animActive() ? 1 : 0;
            float bz = 16 + on * Mth.sin(t * 0.9f) * 8, px = 16 + on * Mth.sin(t * 1.4f) * 9, py = 21 + on * (Mth.sin(t * 2.3f) * 1.5f);
            r.sprite("paint_white").tint(white).box(3, 17, bz - 2, 6, 30, bz + 2).box(26, 17, bz - 2, 29, 30, bz + 2).box(3, 27, bz - 2.5f, 29, 31, bz + 2.5f);
            r.box(px - 2, 24, bz - 3, px + 2, 31.5f, bz + 3);
            r.noTint().sprite("chrome").box(px - .5f, py, bz - .5f, px + .5f, 24, bz + .5f);
            r.sprite("paint_red").tint(0xFFFF3030).glow(true).box(px - .7f, py - 1.2f, bz - .7f, px + .7f, py, bz + .7f);
            r.noTint().glow(false);
            if (be instanceof ProductionMachineBlockEntity m) item(r, m.displayStock(), 16, 19, 16, 0.6f, 0, be, r.light());
            r.sprite("paint_dark").box(24, 17, 25, 30, 18, 29).box(26.5f, 18, 27, 27.5f, 21, 28).box(23, 21, 27, 31, 26, 28);
            screen(r, be, 23.5f, 21.5f, 30.5f, 25.5f, 28);
            lightStack(r, be, 2, 17, 2);
        }
        /** tools/mesh/enclosures.py "quality_lab". */
        private void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, float pt) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), on = be.animActive() || MeshDebug.demo;
            float t = MeshDebug.demo ? 12.34f : be.animTime(pt), k = on ? 1 : 0;
            float dz = k * Mth.sin(t * 0.9f) * 8, dx = k * Mth.sin(t * 1.4f) * 9, dy = k * Mth.sin(t * 2.3f) * 1.5f;
            MeshDraw.part(r, m, far, "body");
            MeshDraw.lamps(r, m, far, on);
            MeshDraw.moved(r, m, far, "bridge", 0, 0, dz);
            MeshDraw.moved(r, m, far, "carriage", dx, 0, dz);
            MeshDraw.moved(r, m, far, "probe", dx, dy, dz);
            if (be instanceof ProductionMachineBlockEntity p) item(r, p.displayStock(), 16, 19, 16, 0.6f, 0, be, r.light());
            screen(r, be, 23.5f, 21.5f, 30.5f, 25.5f, 28);
            r.noTint();
            MeshDebug.drawn(start);
        }
        @Override public int effect() { return 2; }
    }
}
