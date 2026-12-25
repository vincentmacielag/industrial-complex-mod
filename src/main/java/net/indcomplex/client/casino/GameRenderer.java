/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.casino;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.casino.GameBE;
import net.indcomplex.casino.GameKind;
import net.indcomplex.casino.Games;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Draws every casino game with animated models: reels, roulette wheel + ball, cards sliding onto felt, tumbling dice. */
public class GameRenderer implements BlockEntityRenderer<GameBE> {
    static final String T = "indcomplex:block/casino/";
    static final int[] WHEEL = {0, 32, 15, 19, 4, 21, 2, 25, 17, 34, 6, 27, 13, 36, 11, 30, 8, 23, 10, 5, 24, 16, 33, 1, 20, 14, 31, 9, 22, 18, 29, 7, 28, 12, 35, 3, 26};
    static final String[] SYM = {"cherry", "lemon", "bell", "bar", "seven", "diamond"};
    static final int FULL = LightTexture.FULL_BRIGHT;

    private final Font font;
    private MultiBufferSource buf;
    private PoseStack ps;
    private int lit;
    /** Cabinets, tables and the wheel from tools/mesh/casino.py; null = draw the boxes. */
    private Mesh mesh;
    private boolean far;

    public GameRenderer(BlockEntityRendererProvider.Context ctx) { this.font = ctx.getFont(); }

    @Override public int getViewDistance() { return 80; }
    @Override public boolean shouldRenderOffScreen(GameBE be) { return false; }
    @Override public AABB getRenderBoundingBox(GameBE be) {
        GameKind k = be.kind();
        BlockPos a = be.getBlockPos(), b = GameKind.cell(a, be.facing(), k.w - 1, k.h, k.d - 1);
        return new AABB(a.getX(), a.getY(), a.getZ(), a.getX() + 1, a.getY() + 1, a.getZ() + 1).minmax(new AABB(b.getX(), b.getY(), b.getZ(), b.getX() + 1, b.getY() + 1, b.getZ() + 1)).inflate(1.5, 2.5, 1.5);
    }

    @Override
    public void render(GameBE be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        GameKind k = be.kind();
        BlockPos top = GameKind.cell(be.getBlockPos(), be.facing(), k.w / 2, k.h - 1, k.d / 2).above();
        int l2 = LevelRenderer.getLightColor(be.getLevel(), top);
        lit = LightTexture.pack(Math.max(LightTexture.block(light), LightTexture.block(l2)), Math.max(LightTexture.sky(light), LightTexture.sky(l2)));
        buf = buffers; ps = pose;
        float now = be.getLevel().getGameTime() + pt;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-be.facing().toYRot()));
        pose.translate(-0.5, 0, -0.5);
        RenderCtx c = new RenderCtx(pose, buffers, lit);
        mesh = MeshDraw.pick("casino");
        far = MeshDraw.far(c, 24);
        switch (k) {
            case SLOT -> slot(c, be, now);
            case ROULETTE -> roulette(c, be, now);
            case BLACKJACK -> blackjack(c, be, now);
            case CRAPS -> craps(c, be, now);
            case POKER -> poker(c, be, now);
            case CASHIER -> cashier(c, be, now);
        }
        pose.popPose();
    }

    // ------------------------------------------------------------------ helpers
    static float clamp01(float x) { return x < 0 ? 0 : Math.min(x, 1); }
    static float wrap(float a) { a %= 360f; if (a > 180) a -= 360; if (a < -180) a += 360; return a; }

    /** Text standing up on a face (readable from +z). Coordinates in px. */
    void text(String s, float cx, float cy, float z, float size, int color, boolean glow) {
        ps.pushPose();
        ps.translate(cx / 16f, cy / 16f, z / 16f);
        float sc = size / 9f / 16f;
        ps.scale(sc, -sc, sc);
        font.drawInBatch(s, -font.width(s) / 2f, -4.5f, color, false, ps.last().pose(), buf, Font.DisplayMode.POLYGON_OFFSET, 0, glow ? FULL : lit);
        ps.popPose();
    }
    /** Text lying flat on a tabletop, top of the text towards -z (away from the player). */
    void flat(String s, float cx, float y, float cz, float size, int color, boolean glow) {
        ps.pushPose();
        ps.translate(cx / 16f, y / 16f, cz / 16f);
        ps.mulPose(Axis.XP.rotationDegrees(-90));
        float sc = size / 9f / 16f;
        ps.scale(sc, -sc, sc);
        font.drawInBatch(s, -font.width(s) / 2f, -4.5f, color, false, ps.last().pose(), buf, Font.DisplayMode.POLYGON_OFFSET, 0, glow ? FULL : lit);
        ps.popPose();
    }

    static void bulbRow(RenderCtx c, float x0, float x1, float y, float z, int n, long tick, boolean fast, int tintA, int tintB) {
        for (int i = 0; i < n; i++) {
            float x = x0 + (x1 - x0) * (n == 1 ? 0.5f : i / (float) (n - 1));
            boolean on = ((i - tick / (fast ? 2 : 4)) & 3) < 2;
            c.sprite(T + "bulb").tint(on ? tintA : tintB).glow(on).box(x - 0.5f, y - 0.5f, z - 0.5f, x + 0.5f, y + 0.5f, z + 0.5f);
        }
        c.glow(false).noTint();
    }

    void chipStack(RenderCtx c, float cx, float y, float cz, int value, int n) {
        String s = value >= 1000 ? "chip_1000" : value >= 100 ? "chip_100" : value >= 25 ? "chip_25" : value >= 5 ? "chip_5" : "chip_1";
        c.sprite(T + s);
        for (int i = 0; i < n; i++) c.cylinder(1, cx, y + 0.45f + i * 0.9f, cz, 1.7f, 0.8f, 10);
    }

    // ------------------------------------------------------------------ SLOT MACHINE (16 x 32 x 16 px)
    void slot(RenderCtx c, GameBE be, float now) {
        long gt = (long) now;
        float t = now - be.t0;
        boolean spinning = t >= 0 && t < GameBE.SLOT_DUR;
        // body
        if (mesh != null) {
            MeshDraw.part(c, mesh, far, "slot_body");
        } else {
        c.sprite(T + "black_gloss").box(1, 0, 1, 15, 4, 15);
            c.sprite(T + "gold_trim").box(0.5f, 4, 0.5f, 15.5f, 5, 15.5f);
            c.sprite(T + "cherrywood").tint(0xFFB0102A).box(2, 5, 3, 14, 13, 14);        // red lacquer lower cabinet
            c.noTint().sprite(T + "gold_trim").box(1.5f, 5, 2.5f, 2, 13, 14.5f).box(14, 5, 2.5f, 14.5f, 13, 14.5f);
            // control deck
            c.sprite(T + "black_gloss").box(1.5f, 11, 11, 14.5f, 14, 16);
            c.sprite(T + "gold_trim").box(1.5f, 13.5f, 11, 14.5f, 14, 16);
        }
        // buttons
        for (int i = 0; i < 4; i++) {
            boolean on = ((gt / 6 + i) & 3) == 0 || spinning;
            c.sprite(T + (i == 3 ? "led_red" : "led_amber")).glow(on);
            if (mesh != null) c.box(3 + i * 3, 14.2f, 14.2f, 5 + i * 3, 14.8f, 15.6f);
            else c.box(3 + i * 3, 11.8f, 14.2f, 5 + i * 3, 13.3f, 15.7f);
        }
        c.glow(false);
        text("BET $" + be.bet, 8, 12.4f, 16.05f, 1.6f, 0xFFFFD24A, true);
        // coin tray
        if (mesh != null) {
            // tray and window are part of the body
        } else {
        c.sprite(T + "chrome_mirror").box(4, 5.5f, 12, 12, 7.5f, 16);
            c.sprite(T + "black_gloss").box(5, 6.5f, 12.5f, 11, 7.6f, 15.5f);
            // reel window + frame
            c.sprite(T + "gold_trim").box(2, 14, 3, 14, 15.5f, 14).box(2, 25.5f, 3, 14, 27, 14).box(2, 14, 3, 3, 27, 14).box(13, 14, 3, 14, 27, 14);
            c.sprite(T + "black_gloss").box(3, 15.5f, 3, 13, 25.5f, 11.2f);
        }
        float reelCy = 20.5f, reelCz = 8.5f, R = 3.4f, ap = R * 0.866f, faceH = R;
        for (int i = 0; i < 3; i++) {
            float cx = 4.8f + i * 3.2f;
            float stop = 28 + i * 14;
            int sym = be.v[i];
            if (be.t0 < 0) sym = (Math.abs(be.getBlockPos().hashCode()) + i * 2) % 6;
            float aTarget = -sym * 60f;
            float a;
            if (t >= 0 && t < stop) { float p = t / stop; a = aTarget - 360f * (3 + i) * (1 - p) * (1 - p); }
            else a = aTarget;
            boolean moving = t >= 0 && t < stop;
            float len = 3.1f;
            c.sprite(T + "black_gloss").cylinder(0, cx, reelCy, reelCz, 0.6f, len + 0.2f, 6);
            for (int f = 0; f < 6; f++) {
                float phi = a + f * 60f;
                float cs = (float) Math.cos(Math.toRadians(phi));
                if (cs < 0.05f) continue;
                c.push();
                c.rotate(0, phi, cx, reelCy, reelCz);
                c.translate(cx, reelCy, reelCz + ap);
                c.pose.scale(len / 16f, faceH / 16f, 1f);
                int shade = (int) (255 * (0.45f + 0.55f * cs));
                c.tint(0xFF000000 | shade << 16 | shade << 8 | shade);
                c.sprite(T + "cream").box(-8, -8, -0.02f, 8, 8, 0, 8);
                c.sprite(T + "sym_" + SYM[f]).tint(0xFF000000 | shade << 16 | shade << 8 | shade).glow(!moving && cs > 0.9f);
                c.box(-7.4f, -7.4f, 0, 7.4f, 7.4f, 0.03f, 8);
                c.pop();
            }
            c.noTint().glow(false);
            if (moving) { // motion blur streak
                c.sprite(T + "cream").tint(0x30FFFFFF).box(cx - len / 2, reelCy - 4, reelCz + ap + 0.05f, cx + len / 2, reelCy + 4, reelCz + ap + 0.07f, 8).noTint();
            }
        }
        // payline + glass
        c.sprite(T + "led_red").glow(true).box(2.5f, 20.4f, 13.5f, 13.5f, 20.7f, 13.6f, 8).glow(false);
        if (mesh != null) {
            // window lips and crown are part of the body
        } else {
        c.sprite(T + "black_gloss").box(3, 15.5f, 12.4f, 13, 16.9f, 13.4f).box(3, 24.1f, 12.4f, 13, 25.5f, 13.4f);
            // header + lights
            c.sprite(T + "gold_trim").box(1, 27, 2, 15, 32, 14);
            c.sprite(T + "black_gloss").box(2, 28, 11.8f, 14, 31, 14.1f);
        }
        text("JACKPOT", 8, 30.2f, 14.15f, 1.7f, 0xFFFF3030, true);
        text("$" + Chips(CasinoClient.jackpot), 8, 28.8f, 14.15f, 1.9f, ((gt / 5) & 1) == 0 ? 0xFFFFE066 : 0xFFFFFFFF, true);
        bulbRow(c, 2.5f, 13.5f, 31.6f, 14.2f, 6, gt, true, 0xFFFFE070, 0xFF553300);
        float bz = mesh != null ? 1.3f : 0;
        for (int y = 16; y <= 25; y += 3) { c.sprite(T + "bulb").tint(((y / 3 + gt / 4) & 1) == 0 ? 0xFFFFD060 : 0xFF553300).glow(((y / 3 + gt / 4) & 1) == 0).box(1.6f, y, 12.5f + bz, 2.4f, y + 1, 13.3f + bz).box(13.6f, y, 12.5f + bz, 14.4f, y + 1, 13.3f + bz); }
        c.glow(false).noTint();
        // win flash
        if (be.t0 >= 0 && t >= GameBE.SLOT_DUR && t < GameBE.SLOT_DUR + 80 && be.v[3] > 0) {
            boolean on = ((gt / 3) & 1) == 0;
            c.sprite(T + "bulb").tint(on ? 0xFFFFFFFF : 0xFFFFD040).glow(true).box(2, 32, 2, 14, 33, 14).glow(false).noTint();
            text(be.v[3] == 2 ? "JACKPOT!" : "WINNER!", 8, 22, 11.65f, 2.2f, on ? 0xFFFFFFFF : 0xFFFFD040, true);
        }
        // lever
        float pull = 0;
        if (t >= 0 && t < 14) pull = (float) Math.sin(Math.PI * t / 14f) * 70f;
        c.push();
        if (mesh == null) c.sprite(T + "chrome_mirror").box(14.5f, 12.5f, 7, 16, 15, 9);
        c.rotate(0, -pull + 20f, 15.4f, 14f, 8f);
        if (mesh != null) {
            MeshDraw.part(c, mesh, far, "slot_lever");
            MeshDraw.part(c, mesh, far, "slot_ball");
        } else {
            c.sprite(T + "chrome_mirror").box(15.1f, 14f, 7.5f, 15.7f, 25, 8.5f);
            c.sprite(T + "led_red").glow(true).cylinder(1, 15.4f, 26f, 8f, 1.7f, 3.4f, 8).glow(false);
        }
        c.pop();
    }
    static String Chips(long v) { return net.indcomplex.casino.Chips.fmt(v); }

    // ------------------------------------------------------------------ ROULETTE (64 x 16 x 32 px)
    void roulette(RenderCtx c, GameBE be, float now) {
        float t = now - be.t0;
        // cabinet + felt
        if (mesh != null) {
            MeshDraw.part(c, mesh, far, "roul_table");
            MeshDraw.part(c, mesh, far, "roul_led", 0xFFFFB43C, true);
        } else {
        c.sprite(T + "wood_dark").box(1, 0, 1, 63, 11, 31);
            c.sprite(T + "gold_trim").box(0.5f, 8, 0.5f, 63.5f, 9, 31.5f);
            c.sprite(T + "rail_leather").box(0, 11, 0, 64, 13, 3).box(0, 11, 29, 64, 13, 32).box(0, 11, 3, 3, 13, 29).box(61, 11, 3, 64, 13, 29);
            c.sprite(T + "gold_trim").box(0, 13, 0, 64, 13.4f, 3).box(0, 13, 29, 64, 13.4f, 32);
            c.sprite(T + "felt_green").box(3, 11, 3, 61, 12, 29);
            c.sprite(T + "wood_dark").box(25.5f, 11.5f, 3, 27, 12.2f, 29);
        }
        // wheel assembly
        float cx = 14.5f, cz = 16f, y0 = 12f;
        if (mesh != null) {
            // the bowl is part of the table
        } else {
        c.sprite(T + "wood_dark").cylinder(1, cx, y0 + 0.9f, cz, 13.6f, 1.8f, 28);
            c.sprite(T + "gold_trim").cylinder(1, cx, y0 + 1.9f, cz, 12.6f, 0.4f, 28);
            c.sprite(T + "black_gloss").cylinder(1, cx, y0 + 2.3f, cz, 11.7f, 0.5f, 28);
        }
        float wheelA = wheelAngle(be, now);
        if (mesh != null) {
            c.push().translate(cx, 0, cz).rotate(1, wheelA, 0, 0, 0);
            MeshDraw.part(c, mesh, far, "roul_rotor");
            c.pop();
        } else {
        for (int i = 0; i < 37; i++) {
                int n = WHEEL[i];
                c.push();
                c.rotate(1, wheelA + i * 360f / 37f, cx, 0, cz);
                c.sprite(T + (n == 0 ? "wheel_green" : Games.isRed(n) ? "wheel_red" : "wheel_black"));
                c.box(cx - 0.85f, y0 + 2.4f, cz + 6.2f, cx + 0.85f, y0 + 2.9f, cz + 10.9f);
                c.sprite(T + "gold_trim").box(cx - 0.12f, y0 + 2.4f, cz + 6.2f, cx + 0.12f, y0 + 3.1f, cz + 11.1f);
                c.pop();
            }
            c.sprite(T + "black_gloss").cylinder(1, cx, y0 + 2.6f, cz, 6.0f, 0.5f, 24);
            c.push();
            c.rotate(1, wheelA, cx, 0, cz);
            c.sprite(T + "gold_trim").cone(1, cx, y0 + 4.2f, cz, 3.2f, 0.6f, 3.4f, 12);
            c.sprite(T + "brass").box(cx - 5.5f, y0 + 3.2f, cz - 0.4f, cx + 5.5f, y0 + 3.7f, cz + 0.4f).box(cx - 0.4f, y0 + 3.2f, cz - 5.5f, cx + 0.4f, y0 + 3.7f, cz + 5.5f);
            c.pop();
            c.sprite(T + "chrome_mirror").cylinder(1, cx, y0 + 6.0f, cz, 0.6f, 4f, 8);
        }
        // ball
        float ba = 0, br = 10.6f, by = y0 + 3.1f;
        boolean played = be.t0 >= 0;
        int pocket = 0;
        for (int i = 0; i < 37; i++) if (WHEEL[i] == be.v[0]) pocket = i;
        if (!played) { ba = wheelA + pocket * 360f / 37f; br = 8.5f; }
        else {
            float p = clamp01(t / GameBE.ROUL_DUR);
            float free = be.v[1] * 0.36f - 1500f * (1 - (1 - p) * (1 - p)) * 1.0f;
            float seat = wheelAngle(be, now) + pocket * 360f / 37f;
            float q = clamp01((p - 0.48f) / 0.3f);
            q = q * q * (3 - 2 * q);
            ba = free + wrap(seat - free) * q;
            br = 11.2f - 2.7f * q;
            by = y0 + 3.1f + (q < 1 && p > 0.5f ? (float) Math.abs(Math.sin(t * 0.9f)) * 1.4f * (1 - q) : 0);
        }
        double rad = Math.toRadians(ba);
        float bx = cx + (float) Math.sin(rad) * br, bz = cz + (float) Math.cos(rad) * br;
        c.sprite(T + "white").glow(true).box(bx - 0.55f, by, bz - 0.55f, bx + 0.55f, by + 1.1f, bz + 0.55f).glow(false);
        // result board on the leather rail
        if (played && t > GameBE.ROUL_DUR * 0.8f) {
            int n = be.v[0];
            int col = n == 0 ? 0xFF40E060 : Games.isRed(n) ? 0xFFFF4040 : 0xFFFFFFFF;
            flat(String.valueOf(n), 21.5f, 13.5f, 30.6f, 2.2f, col, true);
        }
        // betting layout: 0 + 3 rows x 12 columns
        float gx0 = 30, gz0 = 7, cw = mesh != null ? 2.55f : 2.7f, ch = mesh != null ? 4.6f : 5.2f;   // the rounded rail is a little wider
        c.sprite(T + "wheel_green").box(gx0 - 2.7f, 12.05f, gz0, gx0, 12.2f, gz0 + 3 * ch);
        flat("0", gx0 - 1.35f, 12.3f, gz0 + 1.5f * ch, 2.4f, 0xFFFFFFFF, false);
        for (int col = 0; col < 12; col++) for (int row = 0; row < 3; row++) {
            int n = col * 3 + (3 - row);
            boolean red = Games.isRed(n);
            boolean hit = played && t > GameBE.ROUL_DUR * 0.85f && n == be.v[0];
            c.sprite(T + (red ? "wheel_red" : "wheel_black"));
            if (hit) c.glow(true);
            c.box(gx0 + col * cw + 0.1f, 12.05f, gz0 + row * ch + 0.1f, gx0 + (col + 1) * cw - 0.1f, 12.2f, gz0 + (row + 1) * ch - 0.1f);
            c.glow(false);
            flat(String.valueOf(n), gx0 + col * cw + cw / 2, 12.3f, gz0 + row * ch + ch / 2 + 0.2f, 1.9f, 0xFFFFFFFF, hit);
        }
        String[] outs = {"1st 12", "2nd 12", "3rd 12"};
        for (int i = 0; i < 3; i++) { c.sprite(T + "felt_green").box(gx0 + i * 4 * cw, 12.05f, gz0 + 3 * ch + 0.3f, gx0 + (i + 1) * 4 * cw - 0.2f, 12.15f, gz0 + 3 * ch + 4); flat(outs[i], gx0 + i * 4 * cw + 2 * cw, 12.3f, gz0 + 3 * ch + 2.6f, 1.8f, 0xFFF0E0A0, false); }
        String[] o2 = {"1-18", "EVEN", "RED", "BLACK", "ODD", "19-36"};
        for (int i = 0; i < 6; i++) {
            c.sprite(T + (i == 2 ? "wheel_red" : i == 3 ? "wheel_black" : "felt_green")).box(gx0 + i * 2 * cw, 12.05f, gz0 + 3 * ch + 4.3f, gx0 + (i + 1) * 2 * cw - 0.2f, 12.15f, gz0 + 3 * ch + 8);
            flat(o2[i], gx0 + i * 2 * cw + cw, 12.3f, gz0 + 3 * ch + 6.4f, 1.6f, 0xFFF0E0A0, false);
        }
        // chips on the layout + history
        chipStack(c, gx0 + 5 * cw, 12.2f, gz0 + 1.5f * ch, 25, 3);
        chipStack(c, gx0 + 9 * cw, 12.2f, gz0 + 2.5f * ch, 5, 2);
        chipStack(c, gx0 + 2 * cw, 12.2f, gz0 + 3 * ch + 6.4f, 100, 4);
        if (mesh == null) c.sprite(T + "black_gloss").box(50, 12.1f, 3.5f, 61, 12.9f, 6.2f);
        StringBuilder h = new StringBuilder();
        for (int i = Math.max(0, be.hist.length - 6); i < be.hist.length; i++) h.append(be.hist[i]).append(' ');
        flat(h.toString().trim(), 55.5f, 13f, 5f, 1.8f, 0xFFFFD24A, true);
        // dealer rake
        if (mesh == null) c.sprite(T + "brass").box(40, 12.2f, 4.2f, 46, 12.5f, 4.6f);
        // table-edge glow strip
        if (mesh == null) c.sprite(T + "led_amber").glow(true).box(1, 6, 31.05f, 63, 6.6f, 31.2f, 8).glow(false);
    }

    float wheelAngle(GameBE be, float now) {
        float t = now - be.t0;
        float base = (be.t0 < 0 ? 0 : be.t0) * 0.5f;
        if (be.t0 < 0) return now * 0.5f;
        if (t < GameBE.ROUL_DUR) { float p = t / GameBE.ROUL_DUR; return base + 1080f * (1 - (1 - p) * (1 - p)); }
        return base + 1080f + (t - GameBE.ROUL_DUR) * 0.5f;
    }

    // ------------------------------------------------------------------ cards
    void cardOnFelt(RenderCtx c, int card, boolean down, float x, float y, float z, float rot, float lift, boolean glow) {
        c.push();
        c.rotate(1, rot, x, y, z);
        c.sprite(T + (down ? "card_back" : "cream")).glow(glow).box(x - 2.6f, y + lift, z - 3.6f, x + 2.6f, y + lift + 0.35f, z + 3.6f);
        c.glow(false);
        if (down) { c.sprite(T + "gold_trim").box(x - 1.6f, y + lift + 0.35f, z - 2.6f, x + 1.6f, y + lift + 0.4f, z + 2.6f, 2); }
        c.pop();
        if (!down) {
            ps.pushPose();
            ps.translate(x / 16f, (y + lift + 0.5f) / 16f, z / 16f);
            ps.mulPose(Axis.YP.rotationDegrees(rot));
            ps.translate(-x / 16f, -(y + lift + 0.5f) / 16f, -z / 16f);
            boolean red = card / 13 == 1 || card / 13 == 2;
            int col = red ? 0xFFD01020 : 0xFF101018;
            flat(Games.RANKS[card % 13], x - 1.2f, y + lift + 0.5f, z - 1.9f, 2.6f, col, false);
            flat(Games.SUITS[card / 13], x, y + lift + 0.5f, z + 0.9f, 4.2f, col, false);
            ps.popPose();
        }
    }
    /** Card on the felt with its deal-slide animation. */
    void dealt(RenderCtx c, int card, boolean down, long dealT, float now, float x, float y, float z, float fromX, float fromZ) {
        float p = (now - dealT) / 10f;
        if (p < 0) return;
        p = clamp01(p);
        float e = 1 - (1 - p) * (1 - p);
        float px = fromX + (x - fromX) * e, pz = fromZ + (z - fromZ) * e;
        cardOnFelt(c, card, down, px, y, pz, (1 - e) * 220f, (float) Math.sin(Math.PI * p) * 4f, false);
    }

    // ------------------------------------------------------------------ BLACKJACK (48 x 16 x 32 px)
    void blackjack(RenderCtx c, GameBE be, float now) {
        if (mesh != null) {
            MeshDraw.part(c, mesh, far, "bj_table");
            MeshDraw.part(c, mesh, far, "bj_led", 0xFFFFB43C, true);
        } else {
        c.sprite(T + "wood_dark").box(2, 0, 1, 46, 11, 30);
            c.sprite(T + "gold_trim").box(1.5f, 8, 0.5f, 46.5f, 9, 30.5f);
            c.sprite(T + "rail_leather").box(0, 11, 0, 48, 13, 2.5f).box(0, 11, 29.5f, 48, 13, 32).box(0, 11, 2.5f, 3, 13, 29.5f).box(45, 11, 2.5f, 48, 13, 29.5f);
            c.sprite(T + "gold_trim").box(0, 13, 29.5f, 48, 13.4f, 32);
            c.sprite(T + "felt_green").box(3, 11, 2.5f, 45, 12, 29.5f);
            // betting circle + insurance arc
            c.sprite(T + "gold_trim").cylinder(1, 24, 12.05f, 22.5f, 3.9f, 0.2f, 16);
            c.sprite(T + "felt_green").cylinder(1, 24, 12.1f, 22.5f, 3.4f, 0.2f, 16);
        }
        flat("BLACKJACK PAYS 6 TO 5", 24, 12.35f, 15.5f, 1.7f, 0xFFF4D060, false);
        flat("DEALER STANDS ON ALL 17s", 24, 12.35f, 27.3f, 1.4f, 0xFFF4D060, false);
        // shoe + discard tray
        if (mesh != null) {
            // shoe, discard tray and chip rack are part of the table
        } else {
        c.sprite(T + "black_gloss").box(38, 12, 3.5f, 45, 15, 8.5f);
            c.sprite(T + "white").box(39, 14.8f, 4.5f, 44, 15.1f, 7.5f);
            c.sprite(T + "chrome_mirror").box(5, 12, 4, 10, 12.8f, 11);
        }
        // cards
        float shx = 41, shz = 6;
        for (int i = 0; i < be.dc.length; i++) {
            boolean down = be.hole && i == 1;
            dealt(c, be.dc[i], down, be.dct[i], now, 21 + (i - (be.dc.length - 1) / 2f) * 6.2f, 12, 8.5f, shx, shz);
        }
        for (int i = 0; i < be.pc.length; i++) dealt(c, be.pc[i], false, be.pct[i], now, 24 + (i - (be.pc.length - 1) / 2f) * 6.2f, 12.1f + i * 0.12f, 18.5f + (i % 2) * 0.5f, shx, shz);
        // totals
        if (be.pc.length > 0 && now >= be.pct[be.pc.length - 1] + 8) flat("YOU " + Games.bjTotal(be.pc), 24, 12.4f, 26.2f, 2.2f, 0xFFFFFFFF, true);
        if (be.dc.length > 0 && now >= be.dct[be.dc.length - 1] + 8) {
            int dtot = be.hole ? Games.bjTotal(new int[]{be.dc[0]}) : Games.bjTotal(be.dc);
            if (mesh != null) flat("DEALER " + dtot, 24, 13.6f, 1.5f, 1.8f, 0xFFFFE070, false);
            else flat("DEALER " + dtot, 24, 12.4f, 2.2f + 0.3f, 1.8f, 0xFFFFE070, false);
        }
        if (be.phase > 0 || be.pc.length > 0) { int n = Math.max(1, Math.min(6, be.bet >= 1000 ? 5 : be.bet >= 100 ? 4 : be.bet >= 25 ? 3 : 2)); chipStack(c, 24, 12.2f, 22.5f - 6.2f, be.bet, n); }
        if (mesh == null) c.sprite(T + "led_amber").glow(true).box(2, 6, 30.05f, 46, 6.6f, 30.2f, 8).glow(false);
    }

    // ------------------------------------------------------------------ CRAPS (48 x 16 x 32 px)
    static final int[][] PIPS = {{}, {4}, {0, 8}, {0, 4, 8}, {0, 2, 6, 8}, {0, 2, 4, 6, 8}, {0, 2, 3, 5, 6, 8}};
    void craps(RenderCtx c, GameBE be, float now) {
        float t = now - be.t0;
        if (mesh != null) {
            MeshDraw.part(c, mesh, far, "craps_table");
            MeshDraw.part(c, mesh, far, "craps_led", 0xFFFFB43C, true);
        } else {
        c.sprite(T + "wood_dark").box(1, 0, 1, 47, 10, 31);
            c.sprite(T + "gold_trim").box(0.5f, 7, 0.5f, 47.5f, 8, 31.5f);
            c.sprite(T + "rail_leather").box(0, 10, 0, 48, 16, 3).box(0, 10, 29, 48, 12.5f, 32).box(0, 10, 3, 3, 16, 29).box(45, 10, 3, 48, 16, 29);
            c.sprite(T + "gold_trim").box(0, 16, 0, 48, 16.4f, 3).box(0, 16, 3, 3, 16.4f, 29).box(45, 16, 3, 48, 16.4f, 29);
            c.sprite(T + "felt_green").box(3, 10, 3, 45, 11, 29);
            // foam pyramids on the back wall
            for (int i = 0; i < 12; i++) c.sprite(T + "black_gloss").box(4 + i * 3.4f, 11, 3, 4 + i * 3.4f + 1.4f, 14.5f, 4.4f);
            c.sprite(T + "gold_trim").box(3, 11, 2.9f, 45, 11.2f, 3.2f);
            // layout
            c.sprite(T + "felt_red").box(6, 11, 8, 42, 11.1f, 13);
        }
        flat("FIELD  2 3 4 9 10 11 12", 24, 11.3f, 10.8f, 2.0f, 0xFFFFFFFF, false);
        flat("PASS LINE", 24, 11.3f, 22.5f, 3.0f, 0xFFF4D060, false);
        if (mesh == null) c.sprite(T + "gold_trim").box(6, 11.05f, 16.2f, 42, 11.15f, 16.6f).box(6, 11.05f, 26.8f, 42, 11.15f, 27.2f);
        flat("ANY SEVEN  PAYS 4 TO 1", 24, 11.3f, 14.7f, 1.6f, 0xFFFF9090, false);
        // puck: ON at the point, OFF otherwise
        int point = be.v[2];
        float puckX = point == 0 ? 8 : (point - 2) * 3.6f + 8.5f;
        c.sprite(T + (point == 0 ? "black_gloss" : "white")).cylinder(1, puckX, 11.4f, point == 0 ? 20 : 6, 1.9f, 0.7f, 12);
        flat(point == 0 ? "OFF" : "ON", puckX, 11.8f, point == 0 ? 20 : 6, 1.1f, point == 0 ? 0xFFFFFFFF : 0xFF101010, false);
        if (point != 0) flat("POINT " + point, 40, 11.3f, 5.3f, 1.8f, 0xFFFFE070, true);
        // dice
        float[][] land = {{21.5f, 18.2f}, {26.5f, 20.6f}};
        float fall = clamp01(t / (GameBE.CRAPS_DUR * 0.75f));
        boolean rolled = be.t0 >= 0;
        for (int d = 0; d < 2; d++) {
            int v = Math.max(1, Math.min(6, be.v[d] == 0 ? d + 3 : be.v[d]));
            float lx = land[d][0], lz = land[d][1], hs = 1.75f;
            float x, y, z, rx = 0, rz = 0, ry = be.v[3] * 0.36f + d * 70f;
            if (!rolled || fall >= 1) { x = lx; z = lz; y = 11f + hs; }
            else {
                float p = fall;
                x = 24 + (lx - 24) * (1 - (1 - p) * (1 - p) * 0.2f) * 1f;
                float ex = 24 + d * 3 - 3;
                x = ex + (lx - ex) * p;
                z = 28 + (lz - 28) * (1 - (1 - p) * (1 - p));
                y = 11f + hs + (float) Math.abs(Math.sin(p * Math.PI * 3.2f)) * 9f * (1 - p);
                rx = 360f * (2 + d) * (1 - p) * (1 - p);
                rz = 360f * (3 - d) * (1 - p) * (1 - p);
            }
            c.push();
            c.rotate(1, ry, x, y, z);
            c.rotate(0, rx, x, y, z);
            c.rotate(2, rz, x, y, z);
            die(c, x, y, z, hs, v);
            c.pop();
        }
        if (rolled && t >= GameBE.CRAPS_DUR * 0.8f) flat(String.valueOf(be.v[0] + be.v[1]), 24, 11.3f, 24.5f, 2.6f, 0xFFFFFFFF, true);
        if (mesh == null) c.sprite(T + "led_amber").glow(true).box(2, 4, 31.05f, 46, 4.6f, 31.2f, 8).glow(false);
    }

    void die(RenderCtx c, float x, float y, float z, float hs, int v) {
        c.sprite(T + "die_face").box(x - hs, y - hs, z - hs, x + hs, y + hs, z + hs);
        // faces: +y = v, -y = 7-v, +z = a', -z = 7-a', +x = b', -x = 7-b'
        int[] pairs = new int[2], tmp = {1, 2, 3};
        int k = 0;
        for (int p : tmp) if (p != Math.min(v, 7 - v)) pairs[k++] = p;
        faceAt(c, 0, v, x, y, z, hs); faceAt(c, 1, 7 - v, x, y, z, hs);
        faceAt(c, 2, pairs[0], x, y, z, hs); faceAt(c, 3, 7 - pairs[0], x, y, z, hs);
        faceAt(c, 4, pairs[1], x, y, z, hs); faceAt(c, 5, 7 - pairs[1], x, y, z, hs);
    }
    void faceAt(RenderCtx c, int dir, int n, float x, float y, float z, float hs) {
        float s = hs * 2 / 3f, e = 0.02f;
        for (int p : PIPS[n]) {
            float u = (p % 3 - 1) * s * 0.85f, w = (p / 3 - 1) * s * 0.85f, r = 0.32f;
            c.sprite(T + "pip");
            switch (dir) {
                case 0 -> c.box(x + u - r, y + hs, z + w - r, x + u + r, y + hs + e, z + w + r, 2);
                case 1 -> c.box(x + u - r, y - hs - e, z + w - r, x + u + r, y - hs, z + w + r, 1);
                case 2 -> c.box(x + u - r, y + w - r, z + hs, x + u + r, y + w + r, z + hs + e, 8);
                case 3 -> c.box(x + u - r, y + w - r, z - hs - e, x + u + r, y + w + r, z - hs, 4);
                case 4 -> c.box(x + hs, y + w - r, z + u - r, x + hs + e, y + w + r, z + u + r, 32);
                default -> c.box(x - hs - e, y + w - r, z + u - r, x - hs, y + w + r, z + u + r, 16);
            }
        }
    }

    // ------------------------------------------------------------------ POKER (32 x 16 x 32 px)
    void poker(RenderCtx c, GameBE be, float now) {
        if (mesh != null) {
            MeshDraw.part(c, mesh, far, "poker_table");
            MeshDraw.part(c, mesh, far, "poker_led", 0xFFFFB43C, true);
        } else {
        c.sprite(T + "wood_dark").cylinder(1, 16, 5.5f, 16, 5.5f, 11, 14);
            c.sprite(T + "wood_dark").cylinder(1, 16, 0.5f, 16, 9f, 1, 14);
            c.sprite(T + "gold_trim").cylinder(1, 16, 9.2f, 16, 14.8f, 0.8f, 20);
            c.sprite(T + "rail_leather").cylinder(1, 16, 11.4f, 16, 15.5f, 2.4f, 20);
            c.sprite(T + "felt_red").cylinder(1, 16, 11.9f, 16, 13.4f, 1.2f, 20);
            c.sprite(T + "gold_trim").cylinder(1, 16, 12.55f, 16, 7.2f, 0.1f, 18);
            c.sprite(T + "felt_red").cylinder(1, 16, 12.62f, 16, 6.9f, 0.1f, 18);
        }
        flat("5 CARD DRAW", 16, 12.8f, 11.2f, 2.0f, 0xFFF4D060, false);
        flat("JACKS OR BETTER", 16, 12.8f, 13.4f, 1.5f, 0xFFF4D060, false);
        for (int i = 0; i < be.pc.length; i++) {
            boolean held = (be.holdMask & (1 << i)) != 0 && be.phase == 1;
            dealt(c, be.pc[i], false, be.pct[i], now, 16 + (i - 2) * 5.9f, 12.9f, 21.5f - (held ? 2.2f : 0), 16, 6);
            if (held) flat("HELD", 16 + (i - 2) * 5.9f, 12.9f, 26.8f, 1.2f, 0xFFFFE070, true);
        }
        if (be.pc.length == 5 && be.phase == 0) {
            int r = Games.pokerRank(be.pc);
            if (r > 0) flat(Games.pokerNames()[r].toUpperCase(), 16, 12.9f, 28.6f, 1.8f, 0xFFFFFFFF, true);
        }
        if (mesh == null) c.sprite(T + "led_amber").glow(true).cylinder(1, 16, 6.5f, 16, 12.0f, 0.5f, 20).glow(false);
        chipStack(c, 25.5f, 12.8f, 8, 25, 3);
        chipStack(c, 6.5f, 12.8f, 9, 5, 2);
    }

    // ------------------------------------------------------------------ CASHIER cage window (16 x 32 x 16 px)
    void cashier(RenderCtx c, GameBE be, float now) {
        long gt = (long) now;
        if (mesh != null) {
            MeshDraw.part(c, mesh, far, "cage");
        } else {
        c.sprite(T + "black_gloss").box(0, 0, 4, 16, 11, 16);
            c.sprite(T + "gold_trim").box(0, 10, 3, 16, 12, 16);
            c.sprite(T + "gold_trim").box(0, 3, 15.8f, 16, 4, 16.1f);
            c.sprite(T + "chrome_mirror").box(2, 12, 9, 14, 12.4f, 14);
        }
        chipStack(c, 5, 12.4f, 11, 100, 4);
        chipStack(c, 9, 12.4f, 11.5f, 25, 3);
        chipStack(c, 13, 12.4f, 10.5f, 1000, 2);
        if (mesh != null) {
            // bars and sign are part of the cage
        } else {
        for (int i = 0; i <= 8; i++) c.sprite(T + "gold_trim").box(0.5f + i * 1.8f, 12.4f, 4.5f, 1.1f + i * 1.8f, 28, 5.1f);
            c.sprite(T + "gold_trim").box(0, 26, 4, 16, 28, 6.5f);
            c.sprite(T + "black_gloss").box(0, 28, 3, 16, 32, 8);
        }
        text("CASHIER", 8, 30.2f, 8.1f, 2.4f, 0xFFFFD24A, true);
        text("CHIPS IN  /  OUT", 8, 28.6f, 8.1f, 1.1f, 0xFFFFFFFF, true);
        bulbRow(c, 1, 15, 31.4f, 8.2f, 8, gt, false, 0xFFFFE070, 0xFF553300);
        c.sprite(T + "led_red").glow(true).box(13, 9.2f, 15.5f, 14.8f, 10, 16.3f).glow(false);
    }
}
