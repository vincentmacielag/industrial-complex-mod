/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.vehicles;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.tank.TankEntity;
import net.indcomplex.vehicles.Apc;
import net.indcomplex.vehicles.LandVehicle;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles2.V2;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

/**
 * Ground-vehicle gunner optics & combat HUD:
 * - Military gunner reticle (center dot, stadia range ticks, turret bore indicator, rangefinder)
 * - Smooth optics zoom toggle (1x / 3x / 6x) via Optics Zoom key (Z) or Middle-Click, with sensitivity scaling & sight vignette
 * - ATGM / SAM lock-on 3D target bracket, audio cue, weapon/ammo & missile pod/cooldown status
 */
public final class GroundOpticsHud {
    private GroundOpticsHud() {}

    private static final float[] ZOOM_LEVELS = {1.0f, 3.0f, 6.0f};
    private static int zoomIdx;
    private static float curZoom = 1.0f, prevZoom = 1.0f;
    private static CameraType camBeforeZoom;
    private static boolean prevMmb;

    private static int rangeMeters = -1;
    private static int rangeTick;
    private static boolean wasLocked;
    private static int toneTick;

    private static final Matrix4f VIEW = new Matrix4f(), PROJ = new Matrix4f();
    private static Vec3 camPos = Vec3.ZERO;

    /** Non-null when the player is driving/gunning an armed ground vehicle (APC, IFV, SHORAD, Tank, etc.). */
    public static LandVehicle armedGround(Entity player) {
        if (player == null || !(player.getVehicle() instanceof LandVehicle lv)) return null;
        if (lv instanceof TankEntity t) return !t.isWrecked() && t.isGunnerSeat(player) ? lv : null;
        int seat = lv.getPassengers().indexOf(player);
        return seat >= 0 && lv.gunnerSeat(seat) ? lv : null;
    }

    /** True while optics zoom (3x or 6x) is active; used by VehicleRenderer to hide the cockpit frame. */
    public static boolean isZoomed() {
        return zoomIdx > 0 || curZoom > 1.08f;
    }

    public static int zoomMultiplier() {
        return Math.round(ZOOM_LEVELS[Mth.clamp(zoomIdx, 0, ZOOM_LEVELS.length - 1)]);
    }

    private static void cycleZoom(Minecraft mc) {
        int prev = zoomIdx;
        zoomIdx = (zoomIdx + 1) % ZOOM_LEVELS.length;
        if (prev == 0 && zoomIdx > 0) {
            camBeforeZoom = mc.options.getCameraType();
            if (!camBeforeZoom.isFirstPerson()) mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SPYGLASS_USE, 1.35f, 0.45f));
        } else if (zoomIdx == 0) {
            if (camBeforeZoom != null && mc.options.getCameraType().isFirstPerson() && !camBeforeZoom.isFirstPerson()) {
                mc.options.setCameraType(camBeforeZoom);
            }
            camBeforeZoom = null;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SPYGLASS_STOP_USING, 1.2f, 0.4f));
        } else {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SPYGLASS_USE, 1.65f, 0.45f));
        }
    }

    private static void reset() {
        zoomIdx = 0;
        curZoom = 1.0f;
        prevZoom = 1.0f;
        camBeforeZoom = null;
        rangeMeters = -1;
        wasLocked = false;
        toneTick = 0;
    }

    private static void updateRangefinder(Minecraft mc, LandVehicle v) {
        if (mc.player == null || mc.level == null) { rangeMeters = -1; return; }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getLookAngle().normalize();
        double maxDist = 180.0;
        Vec3 to = eye.add(look.scale(maxDist));
        BlockHitResult bh = mc.level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(mc.player, eye, end, new AABB(eye, end).inflate(1.2),
                e -> e.isPickable() && !e.isSpectator() && e != mc.player && e != v && e.getRootVehicle() != v, maxDist * maxDist);
        if (eh != null) {
            rangeMeters = (int) Math.round(eh.getLocation().distanceTo(eye));
        } else if (bh.getType() != HitResult.Type.MISS) {
            rangeMeters = (int) Math.round(bh.getLocation().distanceTo(eye));
        } else {
            rangeMeters = -1;
        }
    }

    private static float[] project(Vec3 w, int sw, int sh) {
        Vector4f v = new Vector4f((float) (w.x - camPos.x), (float) (w.y - camPos.y), (float) (w.z - camPos.z), 1f);
        VIEW.transform(v);
        PROJ.transform(v);
        return v.w <= 0.05f ? null : new float[]{(v.x / v.w + 1f) * 0.5f * sw, (1f - v.y / v.w) * 0.5f * sh};
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void gui(RegisterGuiLayersEvent e) {
            e.registerAboveAll(Reg.id("ground_vehicle_reticle"), GroundOpticsHud::hud);
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent public static void preTick(ClientTickEvent.Pre e) {
            Minecraft mc = Minecraft.getInstance();
            long win = mc.getWindow().getWindow();
            boolean mmb = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS;
            boolean mmbEdge = mmb && !prevMmb;
            prevMmb = mmb;
            LandVehicle v = armedGround(mc.player);
            if (v != null && mc.screen == null) {
                while (VehicleClient.OPTICS_ZOOM.consumeClick()) cycleZoom(mc);
                if (mmbEdge) {
                    while (mc.options.keyPickItem.consumeClick()) {}
                    cycleZoom(mc);
                }
            } else {
                while (VehicleClient.OPTICS_ZOOM.consumeClick()) {}
            }
        }

        @SubscribeEvent public static void postTick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            LandVehicle v = armedGround(mc.player);
            if (v == null || mc.level == null) {
                if (zoomIdx != 0 || curZoom > 1.001f || wasLocked) reset();
                return;
            }
            prevZoom = curZoom;
            float target = ZOOM_LEVELS[zoomIdx];
            curZoom += (target - curZoom) * 0.38f;
            if (Math.abs(target - curZoom) < 0.01f) curZoom = target;

            if (++rangeTick % 2 == 0) updateRangefinder(mc, v);

            // ATGM / SAM audio lock cue
            if (v instanceof Apc apc && apc.hasMissiles()) {
                int tid = apc.lockTargetId();
                boolean locked = apc.isTargetLocked();
                if (locked && !wasLocked) {
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), 1.85f, 0.30f));
                } else if (tid >= 0 && !locked && (++toneTick % 6 == 0)) {
                    float frac = apc.lockProgress() / (float) Apc.LOCK_NEED;
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), 0.85f + 0.75f * frac, 0.16f));
                }
                wasLocked = locked;
            } else {
                wasLocked = false;
            }
        }

        @SubscribeEvent(priority = EventPriority.LOW)
        public static void fov(ViewportEvent.ComputeFov e) {
            if (!e.usedConfiguredFov()) return;
            Minecraft mc = Minecraft.getInstance();
            if (armedGround(mc.player) == null) return;
            float z = Mth.lerp((float) e.getPartialTick(), prevZoom, curZoom);
            if (z <= 1.01f) return;
            double rad = Math.toRadians(e.getFOV());
            e.setFOV(Math.toDegrees(2.0 * Math.atan(Math.tan(rad * 0.5) / z)));
        }

        @SubscribeEvent
        public static void turn(CalculatePlayerTurnEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (armedGround(mc.player) == null || curZoom <= 1.05f) return;
            double raw = e.getMouseSensitivity();
            double d0 = raw * 0.6 + 0.2;
            double d1 = d0 / Math.cbrt(curZoom);
            e.setMouseSensitivity((d1 - 0.2) / 0.6);
        }

        @SubscribeEvent
        public static void hand(RenderHandEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (armedGround(mc.player) != null && isZoomed()) e.setCanceled(true);
        }

        @SubscribeEvent
        public static void crosshair(RenderGuiLayerEvent.Pre e) {
            Minecraft mc = Minecraft.getInstance();
            if (e.getName().equals(VanillaGuiLayers.CROSSHAIR) && armedGround(mc.player) != null) {
                e.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void worldMatrices(RenderLevelStageEvent e) {
            if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
            VIEW.set(e.getModelViewMatrix());
            PROJ.set(e.getProjectionMatrix());
            camPos = e.getCamera().getPosition();
        }
    }

    // ------------------------------------------------------------------ HUD drawing helpers
    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0x80000000);
        g.fill(x0, y0, x1, y1, col);
    }

    private static void cornerBracket(GuiGraphics g, int x, int y, int len, int thick, int dx, int dy, int col) {
        int hx0 = Math.min(x, x + dx * len), hx1 = Math.max(x, x + dx * len);
        int hy0 = Math.min(y, y + dy * thick), hy1 = Math.max(y, y + dy * thick);
        int vx0 = Math.min(x, x + dx * thick), vx1 = Math.max(x, x + dx * thick);
        int vy0 = Math.min(y, y + dy * len), vy1 = Math.max(y, y + dy * len);
        g.fill(hx0, hy0, hx1, hy1, col);
        g.fill(vx0, vy0, vx1, vy1, col);
    }

    private static void drawVignette(GuiGraphics g, int w, int h, float alpha, boolean highMag) {
        int aEdge = Mth.clamp((int) (alpha * 185), 0, 220);
        int aInner = Mth.clamp((int) (alpha * 95), 0, 140);
        int aCorner = Mth.clamp((int) (alpha * 235), 0, 245);
        int edgeCol = (aEdge << 24) | 0x05080A;
        int innerCol = (aInner << 24) | 0x05080A;
        int cornerCol = (aCorner << 24) | 0x030507;

        // Subtle green gunner-sight glass tint at 6x
        if (highMag) {
            int tintA = Mth.clamp((int) (alpha * 18), 0, 24);
            g.fill(0, 0, w, h, (tintA << 24) | 0x18FF50);
        }

        // Top / bottom / left / right soft optics housing bands
        int bh = Math.max(12, h / 12);
        int bw = Math.max(16, w / 10);
        g.fill(0, 0, w, bh / 2, edgeCol);
        g.fill(0, bh / 2, w, bh, innerCol);
        g.fill(0, h - bh / 2, w, h, edgeCol);
        g.fill(0, h - bh, w, h - bh / 2, innerCol);
        g.fill(0, bh, bw / 2, h - bh, edgeCol);
        g.fill(bw / 2, bh, bw, h - bh, innerCol);
        g.fill(w - bw / 2, bh, w, h - bh, edgeCol);
        g.fill(w - bw, bh, w - bw / 2, h - bh, innerCol);

        // Stepped binocular / gunner-sight corner masks
        int cs = Math.min(w, h) / 4;
        int steps = 8;
        for (int i = 0; i < steps; i++) {
            int spanX = cs * (steps - i) / steps;
            int y0 = cs * i / steps;
            int y1 = cs * (i + 1) / steps;
            g.fill(0, y0, spanX, y1, cornerCol);
            g.fill(w - spanX, y0, w, y1, cornerCol);
            g.fill(0, h - y1, spanX, h - y0, cornerCol);
            g.fill(w - spanX, h - y1, w, h - y0, cornerCol);
        }

        // Crisp inner sight aperture corner brackets
        int padX = Math.max(bw + 10, w / 6);
        int padY = Math.max(bh + 8, h / 7);
        int bCol = (Mth.clamp((int) (alpha * 190), 0, 210) << 24) | 0x58FF7A;
        cornerBracket(g, padX, padY, 22, 2, 1, 1, bCol);
        cornerBracket(g, w - padX, padY, 22, 2, -1, 1, bCol);
        cornerBracket(g, padX, h - padY, 22, 2, 1, -1, bCol);
        cornerBracket(g, w - padX, h - padY, 22, 2, -1, -1, bCol);
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null) return;
        LandVehicle v = armedGround(mc.player);
        if (v == null) return;

        int w = g.guiWidth(), h = g.guiHeight();
        int cx = w / 2, cy = h / 2;
        Font font = mc.font;
        float pt = dt.getGameTimeDeltaPartialTick(false);
        float zLerp = Mth.lerp(pt, prevZoom, curZoom);
        float zoomAlpha = Mth.clamp((zLerp - 1.0f) / 2.0f, 0f, 1f);
        boolean zoomed = zoomAlpha > 0.05f;

        // 1. Subtle binocular/gunner-sight vignette when zoomed (3x / 6x)
        if (zoomed) {
            drawVignette(g, w, h, zoomAlpha, zLerp > 4.2f);
        }

        // 2. Reticle color & geometry
        boolean isLaser = v instanceof Apc a && a.isLaser();
        boolean isApcLocked = v instanceof Apc a && a.isTargetLocked();
        boolean firing = v.flag(VehicleBase.F_FIRE) || (v instanceof TankEntity t && t.gunRec > 0.65f);
        int col = isLaser ? 0xEB48F0FF : (isApcLocked ? 0xF0FF5840 : (firing ? 0xF0FFD858 : 0xEB5AFF7A));

        int arm = zoomed ? 66 : 44;
        int gap = zoomed ? 7 : 6;
        int topArm = zoomed ? 30 : 20;
        int botArm = zoomed ? 60 : 40;

        // Center aiming dot
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xA0000000);
        g.fill(cx, cy, cx + 1, cy + 1, col);

        // Horizontal mil-dot arms + windage stadia ticks
        line(g, cx - arm, cy, cx - gap, cy + 1, col);
        line(g, cx + gap + 1, cy, cx + arm + 1, cy + 1, col);
        int tickStep = zoomed ? 14 : 11;
        for (int i = 1; i <= 3; i++) {
            int dx = gap + i * tickStep;
            int halfH = (i == 2) ? 4 : 2;
            line(g, cx - dx, cy - halfH, cx - dx + 1, cy + halfH + 1, col);
            line(g, cx + dx, cy - halfH, cx + dx + 1, cy + halfH + 1, col);
        }

        // Upper vertical post
        line(g, cx, cy - topArm, cx + 1, cy - gap, col);

        // Lower ballistic drop stadia ladder
        line(g, cx, cy + gap + 1, cx + 1, cy + botArm + 1, col);
        int[] dropY = zoomed ? new int[]{16, 29, 43, 56} : new int[]{12, 22, 32};
        int[] dropW = zoomed ? new int[]{12, 9, 6, 4} : new int[]{9, 6, 4};
        for (int i = 0; i < dropY.length; i++) {
            int ty = cy + dropY[i];
            int hw = dropW[i];
            line(g, cx - hw, ty, cx + hw + 1, ty + 1, col);
        }

        // Tank turret slew bore indicator (shows where the 120mm/125mm barrel is currently pointed vs crosshair)
        boolean tankAligned = true;
        if (v instanceof TankEntity tank) {
            float wantYaw = mc.player.getYRot();
            float wantPitch = Mth.clamp(-mc.player.getXRot(), TankEntity.GUN_MIN, TankEntity.GUN_MAX);
            float yawErr = Mth.wrapDegrees(tank.syncedTurretYaw() - wantYaw);
            float pitchErr = tank.syncedGunPitch() - wantPitch;
            tankAligned = Math.abs(yawErr) < 2.5f && Math.abs(pitchErr) < 2.5f;
            if (!tankAligned) {
                int bx = cx + Mth.clamp(Math.round(yawErr * 2.2f), -90, 90);
                int by = cy + Mth.clamp(Math.round(-pitchErr * 2.2f), -60, 60);
                int bc = 0xE8FFB840;
                g.fill(bx - 4, by - 4, bx + 5, by - 3, bc);
                g.fill(bx - 4, by + 4, bx + 5, by + 5, bc);
                g.fill(bx - 4, by - 3, bx - 3, by + 4, bc);
                g.fill(bx + 4, by - 3, bx + 5, by + 4, bc);
            }
        }

        // 3. Top optics header bar when zoomed
        String rangeStr = rangeMeters >= 0 ? (rangeMeters + "m") : "---";
        int mag = zoomMultiplier();
        if (zoomed) {
            String opticsTitle = v instanceof TankEntity
                    ? "GPS GUNNER OPTICS"
                    : (v instanceof Apc a && a.isIfv() ? "IBAS GUNNER OPTICS"
                    : (v instanceof Apc a && a.isShorad() ? "SHORAD FCS OPTICS" : "TURRET OPTICS"));
            String hdr = opticsTitle + "   |   " + mag + "x MAG   |   LRF " + rangeStr;
            int hw = font.width(hdr) / 2 + 8;
            int hy = 12;
            g.fill(cx - hw, hy - 3, cx + hw, hy + 11, 0xB8060C0E);
            g.fill(cx - hw, hy - 3, cx + hw, hy - 2, col);
            g.drawCenteredString(font, hdr, cx, hy, col);
        }

        // 4. Compact Zoom + Rangefinder badge right of reticle
        String zr = mag + "x  " + rangeStr;
        int zrx = cx + arm + 8;
        int zry = cy - 4;
        if (zrx + font.width(zr) + 6 < w) {
            g.fill(zrx - 3, zry - 2, zrx + font.width(zr) + 3, zry + 10, 0x90060A0D);
            g.drawString(font, zr, zrx, zry, zoomed ? 0xFF70FF90 : 0xFFC8E0D0, false);
        }

        // 5. 3D Target Lock-on Bracket for ATGM / SAM equipped vehicles
        String lockBanner = null;
        int lockBannerCol = 0xFFA8C0B4;
        if (v instanceof Apc apc && apc.hasMissiles()) {
            int tid = apc.lockTargetId();
            Entity target = tid >= 0 ? mc.level.getEntity(tid) : null;
            if (target != null && target.isAlive()) {
                boolean locked = apc.isTargetLocked();
                int dist = (int) Math.round(target.position().distanceTo(v.position()));
                String tName = target.getDisplayName().getString();
                if (tName.length() > 20) tName = tName.substring(0, 20);
                int pct = Mth.clamp(apc.lockProgress() * 100 / Apc.LOCK_NEED, 0, 100);
                lockBanner = locked
                        ? ("LOCKED: " + tName + "  " + dist + "m")
                        : ("TRACKING: " + tName + "  " + pct + "%");
                lockBannerCol = locked ? 0xFFFF4838 : 0xFFFFD048;

                // Project target center to 2D screen box
                Vec3 tp = target.getPosition(pt).add(0, target.getBbHeight() * 0.5, 0);
                float[] sp = project(tp, w, h);
                if (sp != null) {
                    int sx = Math.round(sp[0]), sy = Math.round(sp[1]);
                    double camDist = Math.max(4.0, tp.distanceTo(camPos));
                    int boxR = Mth.clamp((int) (Math.max(1.2, target.getBbWidth()) * 1.4 / camDist * h * 0.6), 10, 52);
                    boolean pulse = (System.currentTimeMillis() / 160) % 2 == 0;
                    int bCol = locked ? (pulse ? 0xFFFF3830 : 0xFFFF9040) : 0xFFFFD040;
                    int cLen = Math.max(5, boxR / 2);
                    cornerBracket(g, sx - boxR, sy - boxR, cLen, 2, 1, 1, bCol);
                    cornerBracket(g, sx + boxR, sy - boxR, cLen, 2, -1, 1, bCol);
                    cornerBracket(g, sx - boxR, sy + boxR, cLen, 2, 1, -1, bCol);
                    cornerBracket(g, sx + boxR, sy + boxR, cLen, 2, -1, -1, bCol);

                    String tag = (locked ? "LOCK " : "TRK ") + tName + " " + dist + "m";
                    int tw = font.width(tag);
                    int ty = sy - boxR - 12;
                    if (ty < 26) ty = sy + boxR + 4;
                    g.fill(sx - tw / 2 - 3, ty - 1, sx + tw / 2 + 3, ty + 9, 0xB0080C10);
                    g.drawString(font, tag, sx - tw / 2, ty, bCol, false);

                    if (!locked) {
                        int barW = boxR * 2;
                        int fillW = barW * apc.lockProgress() / Apc.LOCK_NEED;
                        g.fill(sx - boxR, sy + boxR + 2, sx + boxR, sy + boxR + 4, 0x90000000);
                        g.fill(sx - boxR, sy + boxR + 2, sx - boxR + fillW, sy + boxR + 4, 0xFFFFD040);
                    }
                }
            } else {
                lockBanner = apc.isAtgmEquipped() ? "WIRE-GUIDED (SACLOS)" : "SEARCHING";
                lockBannerCol = 0xFF88D8A0;
            }
        }

        // 6. Compact Weapon / Ammo / Missile Cooldown status strip under the reticle
        boolean free = mc.player.getAbilities().instabuild;
        String line1;
        int line1Col = 0xFFE6F4EC;
        String zoomKey = VehicleClient.OPTICS_ZOOM.getTranslatedKeyMessage().getString();
        String mslKey = VehicleClient.MISSILE.getTranslatedKeyMessage().getString();
        String line2;
        int line2Col = 0xFFA4B8B0;

        if (v instanceof TankEntity tank) {
            String mainName = "tank_e".equals(tank.modelId()) ? "125MM HE" : "120MM HE";
            String shells = free ? "INF" : (tank.ammo2() + "/" + V2.maxAmmo2(tank));
            String coax = free ? "INF" : String.valueOf(tank.ammo());
            String slew = tankAligned ? "READY" : "SLEWING";
            line1 = mainName + ": " + shells + "  [" + slew + "]   |   COAX: " + coax;
            line1Col = !tankAligned ? 0xFFFFD050 : (tank.ammo2() <= 2 && !free ? 0xFFFF6050 : 0xFF70FF90);
            line2 = "LMB: Main Gun   RMB: Coax   [" + zoomKey + "/MMB] Zoom (" + mag + "x)";
        } else if (v instanceof Apc apc) {
            String pri = apc.primaryWeaponName() + ": " + (apc.isLaser() || free ? "INF" : apc.ammo());
            if (apc.hasMissiles()) {
                int pod = apc.missilePod(), maxPod = apc.maxMissilePod();
                int cd = apc.missileCd(), rel = apc.missileReloadTicks();
                String mStatus;
                if (free) {
                    mStatus = cd > 0 ? String.format(java.util.Locale.ROOT, "CYCLE %.1fs", cd / 20f) : "READY";
                } else if (pod <= 0) {
                    mStatus = String.format(java.util.Locale.ROOT, "RELOAD %.1fs", rel / 20f);
                } else if (cd > 0) {
                    mStatus = String.format(java.util.Locale.ROOT, "[%d/%d] %.1fs", pod, maxPod, cd / 20f);
                } else {
                    mStatus = "[" + pod + "/" + maxPod + "] READY";
                }
                line1 = pri + "   |   " + apc.missileWeaponName() + ": " + mStatus;
                line1Col = (!free && pod <= 0) ? 0xFFFFB040 : (cd > 0 ? 0xFFE8E070 : 0xFF70FF90);
                line2 = (lockBanner != null ? lockBanner + "   |   " : "") + "[" + mslKey + "/R] Missile   [" + zoomKey + "/MMB] Zoom";
                line2Col = lockBannerCol;
            } else {
                line1 = pri;
                line1Col = (!apc.isLaser() && !free && apc.ammo() <= 30) ? 0xFFFF6050 : 0xFF70FF90;
                line2 = "LMB/RMB: Fire   |   [" + zoomKey + "/MMB] Zoom (" + mag + "x)";
            }
        } else {
            line1 = V2.ammoLabel(v) + ": " + (free ? "INF" : v.ammo());
            line2 = "[" + zoomKey + "/MMB] Zoom (" + mag + "x)";
        }

        int plateW = Math.max(font.width(line1), font.width(line2)) + 14;
        int plateY = Math.min(cy + botArm + 10, h - 72);
        int px0 = cx - plateW / 2;
        g.fill(px0, plateY, px0 + plateW, plateY + 25, 0xA8060B0E);
        g.fill(px0, plateY, px0 + plateW, plateY + 1, col);
        g.drawCenteredString(font, line1, cx, plateY + 4, line1Col);
        g.drawCenteredString(font, line2, cx, plateY + 14, line2Col);

        // Mini reload progress bar underneath the plate while missile pod is reloading
        if (v instanceof Apc apc && apc.hasMissiles() && !free && apc.missilePod() < apc.maxMissilePod() && apc.missileReloadTicks() > 0) {
            float prog = 1f - (apc.missileReloadTicks() / (float) Apc.POD_RELOAD_TICKS);
            int bw = Math.min(plateW - 8, 120);
            int bx = cx - bw / 2;
            int by = plateY + 26;
            g.fill(bx, by, bx + bw, by + 3, 0xA0000000);
            g.fill(bx, by, bx + Math.round(bw * Mth.clamp(prog, 0f, 1f)), by + 3, 0xFFFFC040);
        }
    }
}
