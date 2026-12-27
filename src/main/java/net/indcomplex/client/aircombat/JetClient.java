/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.aircombat;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.indcomplex.IndComplex;
import net.indcomplex.aircombat.AirCombat;
import net.indcomplex.aircombat.AirNet;
import net.indcomplex.aircombat.FlareEntity;
import net.indcomplex.client.vehicles.VehicleClient;
import net.indcomplex.core.Reg;
import net.indcomplex.vehicles.Fighter;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/** The pilot's side of the air fight: keys, seeker circle, lock box, tones, warnings, tracers and flares. */
public final class JetClient {
    private JetClient() {}
    public static final KeyMapping FLARES = new KeyMapping("key.indcomplex.jet_flares", InputConstants.KEY_F, VehicleClient.CAT);
    public static final KeyMapping NEXT = new KeyMapping("key.indcomplex.jet_target", InputConstants.KEY_R, VehicleClient.CAT);

    private static final class Tracer { Vec3 at, dir; double left; int age; }
    private static final List<Tracer> TRACERS = new ArrayList<>();
    private static AirNet.State state;
    private static Vec3 atO = Vec3.ZERO, at = Vec3.ZERO;
    private static int age, clock, hitTicks;
    private static final Matrix4f VIEW = new Matrix4f(), PROJ = new Matrix4f();
    private static Vec3 cam = Vec3.ZERO;

    private static Fighter jet() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getVehicle() instanceof Fighter f && f.gunnerSeat(f.getPassengers().indexOf(mc.player)) && f.maxMissiles() > 0 ? f : null;
    }
    private static boolean live() { return state != null && age < 12; }

    private static void onState(AirNet.State s) {
        atO = state != null && state.target() == s.target() && age < 12 ? at : s.at();
        at = s.at(); state = s; age = 0;
    }
    private static void onShot(AirNet.Shot s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity e = mc.level.getEntity(s.jet());
        Vec3 from = s.from();
        if (e instanceof Fighter f) from = f.position().add(0, 0.55, 0).add(f.nose().scale(8));   // the jet is further along here than on the server
        Tracer t = new Tracer();
        t.dir = s.to().subtract(from); t.left = t.dir.length(); t.at = from;
        if (t.left > 4) { t.dir = t.dir.normalize(); if (TRACERS.size() < 200) TRACERS.add(t); }
        if (s.hit() && mc.player != null && mc.player.getVehicle() == e && e != null) { hitTicks = 6; play(SoundEvents.ARROW_HIT_PLAYER, 1.4f, 0.35f); }
    }
    private static void play(SoundEvent s, float pitch, float vol) { Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, vol)); }
    private static void play(Holder<SoundEvent> s, float pitch, float vol) { play(s.value(), pitch, vol); }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(AirCombat.FLARE.get(), FlareRenderer::new);
            AirNet.onState = JetClient::onState; AirNet.onShot = JetClient::onShot;
        }
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e) { e.register(FLARES); e.register(NEXT); }
        @SubscribeEvent public static void gui(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("jet_sight"), JetClient::hud); }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        /** The flare key sits on the swap-hands key by default: in a jet it only drops flares. */
        @SubscribeEvent public static void pre(ClientTickEvent.Pre e) {
            Fighter f = jet();
            boolean flare = false, next = false;
            while (FLARES.consumeClick()) flare = true;
            while (NEXT.consumeClick()) next = true;
            if (f == null) return;
            if (FLARES.same(Minecraft.getInstance().options.keySwapOffhand)) while (Minecraft.getInstance().options.keySwapOffhand.consumeClick()) { }
            if (flare) PacketDistributor.sendToServer(new AirNet.Key(AirNet.FLARES));
            if (next) PacketDistributor.sendToServer(new AirNet.Key(AirNet.NEXT));
        }
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) { TRACERS.clear(); state = null; return; }
            if (mc.isPaused()) return;
            age++; clock++;
            if (hitTicks > 0) hitTicks--;
            TRACERS.removeIf(t -> { t.at = t.at.add(t.dir.scale(16)); t.left -= 16; return ++t.age > 12 || t.left <= 0; });
            if (!live() || mc.player == null || !mc.player.isPassenger()) return;
            if (state.target() >= 0) {   // the tone climbs while the lock builds and stands still when it is there
                boolean locked = state.ticks() >= state.need();
                float k = state.ticks() / (float) state.need();
                if (locked) { if (clock % 3 == 0) play(SoundEvents.NOTE_BLOCK_BIT, 1.85f, 0.22f); }
                else if (clock % Math.max(3, 9 - (int) (k * 6)) == 0) play(SoundEvents.NOTE_BLOCK_BIT, 0.7f + 0.9f * k, 0.25f);
            }
            if (state.warn() == 3) { if (clock % 4 == 0) play(SoundEvents.NOTE_BLOCK_PLING, clock % 8 == 0 ? 2f : 1.5f, 0.6f); }
            else if (state.warn() == 2) { if (clock % 8 == 0) play(SoundEvents.NOTE_BLOCK_PLING, 1.2f, 0.4f); }
            else if (state.warn() == 1 && clock % 20 == 0) play(SoundEvents.NOTE_BLOCK_PLING, 0.9f, 0.35f);
        }
        @SubscribeEvent public static void world(RenderLevelStageEvent e) {
            if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
            VIEW.set(e.getModelViewMatrix()); PROJ.set(e.getProjectionMatrix()); cam = e.getCamera().getPosition();
            Minecraft mc = Minecraft.getInstance();
            var bufs = mc.renderBuffers().bufferSource();
            Glow.draw(bufs);
            if (mc.level == null) return;
            float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
            VertexConsumer q = null;
            for (Tracer t : TRACERS) {
                if (q == null) q = net.indcomplex.client.graphics.PackDraw.glow(bufs, Glow.ADD);
                Vec3 head = t.at.add(t.dir.scale(Math.min(t.left, 16 * pt))), tail = head.subtract(t.dir.scale(Math.min(11, t.age * 16 + 16 * pt)));
                Glow.streak(q, tail.subtract(cam), head.subtract(cam), 0.10 + head.distanceTo(cam) * 0.0016, 0xFFB040, 230);
            }
            if (!FlareRenderer.SEEN.isEmpty()) {   // a solid bright heart, so that they show against the day sky too
                VertexConsumer s = net.indcomplex.client.graphics.PackDraw.glow(bufs, Glow.SOFT);
                for (Vec3[] f : FlareRenderer.SEEN) {
                    Glow.puff(s, f[0].subtract(cam), 1.5 * f[1].x, 0xFF8A2A, (int) (190 * f[1].y));
                    Glow.puff(s, f[0].subtract(cam), 0.6 * f[1].x, 0xFFF6D8, (int) (255 * f[1].y));
                }
                bufs.endBatch(Glow.SOFT);
            }
            for (Vec3[] f : FlareRenderer.SEEN) {
                if (q == null) q = net.indcomplex.client.graphics.PackDraw.glow(bufs, Glow.ADD);
                Vec3 rel = f[0].subtract(cam);
                Glow.puff(q, rel, 2.6 * f[1].x, 0xFF7A3A, (int) (120 * f[1].y));
                Glow.puff(q, rel, 0.75 * f[1].x, 0xFFF4DC, (int) (255 * f[1].y));
            }
            FlareRenderer.SEEN.clear();
            if (q != null) bufs.endBatch(Glow.ADD);
        }
    }

    public static final class FlareRenderer extends EntityRenderer<FlareEntity> {
        static final List<Vec3[]> SEEN = new ArrayList<>();
        public FlareRenderer(EntityRendererProvider.Context c) { super(c); }
        @Override public ResourceLocation getTextureLocation(FlareEntity e) { return InventoryMenu.BLOCK_ATLAS; }
        @Override public void render(FlareEntity e, float yaw, float pt, com.mojang.blaze3d.vertex.PoseStack p, MultiBufferSource b, int light) {
            float t = e.tickCount + pt, fade = Mth.clamp((FlareEntity.LIFE - t) / 20f, 0, 1);
            if (!net.indcomplex.client.graphics.PackDraw.shadowPass()) SEEN.add(new Vec3[]{e.getPosition(pt), new Vec3(0.85 + 0.15 * Math.sin(t * 2.7 + e.getId()), fade, 0)});
        }
    }

    // ------------------------------------------------------------------ sight
    /** Screen place of a world point, or null when it is behind the camera. */
    private static float[] screen(Vec3 w, int sw, int sh) {
        Vector4f v = new Vector4f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z), 1);
        VIEW.transform(v); PROJ.transform(v);
        return v.w <= 0.05f ? null : new float[]{(v.x / v.w + 1) / 2 * sw, (1 - v.y / v.w) / 2 * sh};
    }
    /** Dots of 2 pixels on a dark edge: they show against sky and ground. */
    private static void ring(GuiGraphics g, float x, float y, float r, int col, float part) {
        dots(g, x, y, r, 0x90000000, part, 1); dots(g, x, y, r, col, part, 0);
    }
    /** Two lines on a dark plate, y = its top. */
    private static void plate(GuiGraphics g, net.minecraft.client.gui.Font f, int x, int y, String a, int ca, String b) {
        int half = Math.max(f.width(a), f.width(b)) / 2 + 5;
        g.fill(x - half, y, x + half, y + 24, 0xF0101418); g.fill(x - half, y, x + half, y + 1, ca);
        g.drawCenteredString(f, a, x, y + 4, ca); g.drawCenteredString(f, b, x, y + 14, 0xFFF0F0F0);
    }
    private static void dots(GuiGraphics g, float x, float y, float r, int col, float part, int edge) {
        int n = Mth.clamp((int) (r * 1.05f), 24, 160);
        for (int i = 0; i < n * part; i++) {
            double a = Math.PI * 2 * i / n - Math.PI / 2;
            int px = Math.round(x + (float) Math.cos(a) * r), py = Math.round(y + (float) Math.sin(a) * r);
            g.fill(px - edge, py - edge, px + 2 + edge, py + 2 + edge, col);
        }
    }
    private static void corner(GuiGraphics g, int x, int y, int len, int col, int dx, int dy) {
        g.fill(Math.min(x, x + dx * len), Math.min(y, y + dy * 2), Math.max(x, x + dx * len), Math.max(y, y + dy * 2), col);
        g.fill(Math.min(x, x + dx * 2), Math.min(y, y + dy * len), Math.max(x, x + dx * 2), Math.max(y, y + dy * len), col);
    }
    private static void box(GuiGraphics g, int x, int y, int half, int col) {
        int c = Math.max(4, half / 2);
        corner(g, x - half, y - half, c, col, 1, 1); corner(g, x + half, y - half, c, col, -1, 1);
        corner(g, x - half, y + half, c, col, 1, -1); corner(g, x + half, y + half, c, col, -1, -1);
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !mc.player.isPassenger()) return;
        int w = g.guiWidth(), h = g.guiHeight();
        float pt = dt.getGameTimeDeltaPartialTick(false);
        Fighter f = jet();
        if (f != null) {
            float yaw = f.getViewYRot(pt), pitch = f.getViewXRot(pt);
            Vec3 pos = f.getPosition(pt).add(0, 0.55, 0);
            float[] c = screen(pos.add(Vec3.directionFromRotation(pitch, yaw).scale(Fighter.REACH)), w, h);
            if (c != null) {
                int x = Math.round(c[0]), y = Math.round(c[1]), col = hitTicks > 0 ? 0xFFFF4030 : 0xFF60FF70;
                g.fill(x - 9, y, x - 3, y + 1, col); g.fill(x + 4, y, x + 10, y + 1, col); g.fill(x, y - 9, x + 1, y - 3, col); g.fill(x, y + 4, x + 1, y + 10, col); g.fill(x, y, x + 1, y + 1, col);
                if (hitTicks > 0) for (int i = 4; i < 9; i++) for (int s = 0; s < 4; s++) { int px = x + (s < 2 ? i : -i), py = y + (s % 2 == 0 ? i : -i); g.fill(px, py, px + 1, py + 1, 0xFFFFFFFF); }
                float[] rim = screen(pos.add(Vec3.directionFromRotation(pitch - 14, yaw).scale(Fighter.REACH)), w, h);
                boolean busy = live() && state.target() >= 0;
                if (rim != null && (f.missiles() > 0 || mc.player.getAbilities().instabuild)) ring(g, c[0], c[1], (float) Math.hypot(rim[0] - c[0], rim[1] - c[1]), busy ? 0xE0FFD040 : 0xD070FF80, 1);
            }
            if (live() && state.target() >= 0) {
                Entity t = mc.level == null ? null : mc.level.getEntity(state.target());
                Vec3 p = t != null ? t.getPosition(pt).add(0, t.getBbHeight() / 2, 0) : atO.lerp(at, Math.min(1.5, (age + pt) / 2));
                float[] s = screen(p, w, h);
                if (s != null) {
                    boolean locked = state.ticks() >= state.need();
                    double far = p.distanceTo(cam);
                    int half = (int) Mth.clamp(state.size() * 1.3 / far * h, 9, 70), x = Math.round(s[0]), y = Math.round(s[1]), col = locked ? 0xFFFF3030 : 0xFFFFD040;
                    box(g, x, y, half, col);
                    if (locked) ring(g, x, y, half * 1.5f, col, 1); else { ring(g, x, y, half * 1.5f, col, state.ticks() / (float) state.need()); }
                    int top = y - (int) (half * 1.5f) - 30;   // above the box: below it is the own jet
                    plate(g, mc.font, x, top < 52 ? y + (int) (half * 1.5f) + 6 : top, locked ? "LOCKED   " + net.indcomplex.client.vehicles.VehicleClient.MISSILE.getTranslatedKeyMessage().getString() + " = fire missile"
                            : state.stealth() ? "LOCKING (stealth)   keep it in the circle" : "LOCKING   keep it in the circle", col, state.name() + "  " + (int) p.distanceTo(f.position()) + " m");
                }
            }
        }
        if (live() && state.warn() > 0) {
            int lv = state.warn();
            boolean on = clock / (lv == 3 ? 3 : 7) % 2 == 0;
            String s = lv == 3 ? "MISSILE  " + (int) state.near() + " m" : lv == 2 ? "LOCKED BY AN ENEMY" : "SOMEBODY IS LOCKING YOU";
            if (lv == 3 && f != null) s += "   " + FLARES.getTranslatedKeyMessage().getString() + " = flares";
            int half = mc.font.width(s) / 2 + 10, y = 34, col = lv == 3 ? 0xFFE02020 : lv == 2 ? 0xFFD06018 : 0xFFB09020;
            g.fill(w / 2 - half, y - 5, w / 2 + half, y + 13, on ? col : 0xC0101014);
            g.fill(w / 2 - half, y - 6, w / 2 + half, y - 5, col); g.fill(w / 2 - half, y + 13, w / 2 + half, y + 14, col);
            g.drawCenteredString(mc.font, s, w / 2, y, on ? 0xFFFFFFFF : col);
        }
    }
}
