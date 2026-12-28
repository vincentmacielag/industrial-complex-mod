/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.strategic;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.indcomplex.IndComplex;
import net.indcomplex.client.graphics.PackDraw;
import net.indcomplex.core.ModSounds;
import net.indcomplex.core.Reg;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Cinema-grade War Thunder / real-life thermonuclear detonation VFX:
 * 1) Blinding full-screen white-out thermal double-flash that smoothly fades through warm peach/amber glare.
 * 2) Speed-of-sound delayed Mach-stem shockwave boom & violent multi-axis camera shake.
 * 3) Colossal 65-second animated volumetric 3D mushroom cloud rendered via PackDraw (100% Iris/Photon/Complementary shader safe):
 *    - Blinding incandescent plasma fireball lifting off ground zero
 *    - Pearly-white Wilson condensation vapor dome flashing outward & dissipating
 *    - Ground-hugging Mach-stem pressure wall & rolling base surge dust skirt
 *    - Fluted ascending suction stem with continuously rising turbulent billows & glowing throat
 *    - 3 horizontal condensation collar / pileus vapor rings around the stem
 *    - Towering rolling toroidal cauliflower mushroom cap (260+ blocks tall, 210+ blocks wide) with live toroidal vortex motion,
 *      directional sunlit-top / shadowed-fold / glowing-ember-underside shading, and back-to-front depth sorting.
 */
public final class NukeVfxClient {
    private NukeVfxClient() {}

    private static final ResourceLocation TEX_PUFF = Reg.id("textures/vfx/nuke_puff.png");
    private static final ResourceLocation TEX_FIRE = Reg.id("textures/vfx/nuke_fire.png");
    private static final ResourceLocation TEX_RING = Reg.id("textures/vfx/nuke_ring.png");

    // Routed automatically through PackDraw.SCENE when a shader pack is active:
    // - NUKE_CLOUD & NUKE_VAPOR & NUKE_RING: non-additive translucent pass (after shader lighting & sky, depth-tested against world!)
    // - NUKE_GLOW: additive glow pass on top (name contains "indcomplex_glow")
    private static final RenderType NUKE_CLOUD = Types.textured("indcomplex_nuke_cloud", TEX_PUFF, false);
    private static final RenderType NUKE_RING = Types.textured("indcomplex_nuke_ring", TEX_RING, false);
    private static final RenderType NUKE_GLOW = Types.textured("indcomplex_glow_nuke", TEX_FIRE, true);
    private static final RenderType NUKE_VAPOR = Types.vapor("indcomplex_nuke_vapor");

    private static final class Types extends RenderType {
        private Types() { super("", DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {}); }

        static RenderType textured(String name, ResourceLocation tex, boolean additive) {
            return create(name, DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 65536, false, false,
                    CompositeState.builder()
                            .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                            .setTextureState(new RenderStateShard.TextureStateShard(tex, true, false))
                            .setTransparencyState(additive ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                            .setCullState(NO_CULL)
                            .setWriteMaskState(COLOR_WRITE)
                            .createCompositeState(false));
        }

        static RenderType vapor(String name) {
            return create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 32768, false, false,
                    CompositeState.builder()
                            .setShaderState(POSITION_COLOR_SHADER)
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setCullState(NO_CULL)
                            .setWriteMaskState(COLOR_WRITE)
                            .createCompositeState(false));
        }
    }

    private static final int KIND_SURGE = 0;
    private static final int KIND_STEM = 1;
    private static final int KIND_CAP_TORUS = 2;
    private static final int KIND_CAP_CROWN = 3;
    private static final int KIND_FIREBALL = 4;

    private static final class PuffSpec {
        final int kind;
        final float a, b, c, d;
        final float sizeScale;
        final float spinInit, spinRate;
        final float toneBias;

        PuffSpec(int kind, float a, float b, float c, float d, float sizeScale, float spinInit, float spinRate, float toneBias) {
            this.kind = kind;
            this.a = a;
            this.b = b;
            this.c = c;
            this.d = d;
            this.sizeScale = sizeScale;
            this.spinInit = spinInit;
            this.spinRate = spinRate;
            this.toneBias = toneBias;
        }
    }

    private static final class DrawPuff {
        double wx, wy, wz;
        double distSq;
        float radius;
        float rot;
        int r, g, b, a;
        boolean glow;
    }

    private static final class ActiveNuke {
        final double x, y, z;
        final float scale;
        final int durationTicks;
        final PuffSpec[] cloudSpecs;
        final PuffSpec[] glowSpecs;
        int ageTicks;
        boolean shockSoundPlayed;
        float initialDist;
        float shockArrivalSec;

        ActiveNuke(double x, double y, double z, int blastRadius, int durationTicks, double playerDist) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.scale = Mth.clamp(blastRadius / 165.0f, 0.65f, 1.45f);
            this.durationTicks = Math.max(400, durationTicks);
            this.initialDist = (float) playerDist;
            this.shockArrivalSec = Mth.clamp((float) (playerDist / 165.0), 0.16f, 6.8f);

            Random rng = new Random(Double.doubleToLongBits(x) ^ (Double.doubleToLongBits(z) * 31L) ^ System.nanoTime());
            this.cloudSpecs = buildCloudSpecs(rng);
            this.glowSpecs = buildGlowSpecs(rng);
        }
    }

    private static final List<ActiveNuke> ACTIVE = new ArrayList<>();
    private static final DrawPuff[] DRAW_POOL = new DrawPuff[512];
    static {
        for (int i = 0; i < DRAW_POOL.length; i++) DRAW_POOL[i] = new DrawPuff();
    }

    private static PuffSpec[] buildCloudSpecs(Random rng) {
        List<PuffSpec> list = new ArrayList<>(340);

        // 1. Base Surge rolling ground dust wall (56 puffs around perimeter)
        for (int i = 0; i < 56; i++) {
            float ang = (float) (Math.PI * 2.0 * i / 56.0) + (rng.nextFloat() - 0.5f) * 0.14f;
            float radFrac = 0.72f + rng.nextFloat() * 0.34f;
            float yFrac = rng.nextFloat();
            float curlPhase = rng.nextFloat() * Mth.TWO_PI;
            list.add(new PuffSpec(KIND_SURGE, ang, radFrac, yFrac, curlPhase,
                    0.85f + rng.nextFloat() * 0.55f, rng.nextFloat() * Mth.TWO_PI,
                    (rng.nextFloat() - 0.5f) * 0.35f, (rng.nextFloat() - 0.5f) * 0.16f));
        }

        // 2. Fluted ascending suction stem (88 puffs continuously climbing into cap throat)
        for (int i = 0; i < 88; i++) {
            float ang = rng.nextFloat() * Mth.TWO_PI;
            float uInit = i / 88.0f;
            float radFrac = 0.55f + rng.nextFloat() * 0.52f;
            float speed = 0.085f + rng.nextFloat() * 0.045f;
            list.add(new PuffSpec(KIND_STEM, ang, uInit, radFrac, speed,
                    0.82f + rng.nextFloat() * 0.52f, rng.nextFloat() * Mth.TWO_PI,
                    (rng.nextFloat() - 0.5f) * 0.45f, (rng.nextFloat() - 0.5f) * 0.16f));
        }

        // 3. Rolling toroidal mushroom cap vortex (128 large cauliflower billows)
        for (int i = 0; i < 128; i++) {
            float theta = (float) (Math.PI * 2.0 * (i % 32) / 32.0) + (rng.nextFloat() - 0.5f) * 0.22f;
            float phiInit = (float) (Math.PI * 2.0 * (i / 32) / 4.0) + rng.nextFloat() * 1.4f;
            float radJitter = 0.82f + rng.nextFloat() * 0.36f;
            float rollSpeed = 0.14f + rng.nextFloat() * 0.07f;
            list.add(new PuffSpec(KIND_CAP_TORUS, theta, phiInit, radJitter, rollSpeed,
                    0.92f + rng.nextFloat() * 0.56f, rng.nextFloat() * Mth.TWO_PI,
                    (rng.nextFloat() - 0.5f) * 0.28f, (rng.nextFloat() - 0.5f) * 0.18f));
        }

        // 4. Boiling domed cauliflower anvil crown (56 massive top billows)
        for (int i = 0; i < 56; i++) {
            float theta = rng.nextFloat() * Mth.TWO_PI;
            float ring = (float) Math.sqrt(rng.nextFloat()); // uniform disc distribution
            float lift = 0.55f + (1.0f - ring * ring) * 0.65f + rng.nextFloat() * 0.20f;
            float pulse = rng.nextFloat() * Mth.TWO_PI;
            list.add(new PuffSpec(KIND_CAP_CROWN, theta, ring, lift, pulse,
                    0.95f + rng.nextFloat() * 0.55f, rng.nextFloat() * Mth.TWO_PI,
                    (rng.nextFloat() - 0.5f) * 0.22f, (rng.nextFloat() - 0.5f) * 0.14f));
        }

        // 5. Initial boiling fireball surface lobes (28 puffs — hottest in first 10s, blending into cap)
        for (int i = 0; i < 28; i++) {
            float theta = rng.nextFloat() * Mth.TWO_PI;
            float elev = -0.15f + rng.nextFloat() * 1.15f;
            float rad = 0.55f + rng.nextFloat() * 0.45f;
            list.add(new PuffSpec(KIND_FIREBALL, theta, elev, rad, rng.nextFloat() * Mth.TWO_PI,
                    0.90f + rng.nextFloat() * 0.50f, rng.nextFloat() * Mth.TWO_PI,
                    (rng.nextFloat() - 0.5f) * 0.55f, 0f));
        }
        return list.toArray(new PuffSpec[0]);
    }

    private static PuffSpec[] buildGlowSpecs(Random rng) {
        List<PuffSpec> list = new ArrayList<>(54);
        // Incandescent fireball core & glowing underside plasma crevices
        for (int i = 0; i < 20; i++) {
            list.add(new PuffSpec(KIND_FIREBALL, rng.nextFloat() * Mth.TWO_PI, -0.1f + rng.nextFloat() * 1.1f,
                    0.30f + rng.nextFloat() * 0.58f, rng.nextFloat() * Mth.TWO_PI,
                    0.85f + rng.nextFloat() * 0.55f, rng.nextFloat() * Mth.TWO_PI, (rng.nextFloat() - 0.5f) * 0.7f, 0f));
        }
        for (int i = 0; i < 20; i++) {
            float theta = (float) (Math.PI * 2.0 * i / 20.0) + (rng.nextFloat() - 0.5f) * 0.25f;
            float phiInit = Mth.PI * 1.15f + rng.nextFloat() * 0.9f; // underside/inner throat of cap
            list.add(new PuffSpec(KIND_CAP_TORUS, theta, phiInit, 0.78f + rng.nextFloat() * 0.25f, 0.14f,
                    0.85f + rng.nextFloat() * 0.45f, rng.nextFloat() * Mth.TWO_PI, (rng.nextFloat() - 0.5f) * 0.4f, 0f));
        }
        for (int i = 0; i < 14; i++) {
            list.add(new PuffSpec(KIND_STEM, rng.nextFloat() * Mth.TWO_PI, i / 14.0f, 0.35f + rng.nextFloat() * 0.35f,
                    0.11f + rng.nextFloat() * 0.04f, 0.75f + rng.nextFloat() * 0.45f, rng.nextFloat() * Mth.TWO_PI,
                    (rng.nextFloat() - 0.5f) * 0.5f, 0f));
        }
        return list.toArray(new PuffSpec[0]);
    }

    /** Called by SlbmNet when a thermonuclear detonation packet arrives from the server. */
    public static void onDetonation(double x, double y, double z, int blastRadius, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        double dist = mc.player != null ? mc.player.position().distanceTo(new Vec3(x, y, z)) : 200.0;
        if (ACTIVE.size() >= 6) ACTIVE.remove(0);
        ACTIVE.add(new ActiveNuke(x, y, z, blastRadius, durationTicks, dist));

        // Immediate crisp flash crack / distant electromagnetic pop for close observers
        if (dist < 1400.0) {
            float vol = (float) Mth.clamp(1.15 - dist / 1400.0, 0.20, 1.0);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LIGHTNING_BOLT_IMPACT, 0.55f, vol * 0.65f));
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent
        public static void registerGui(RegisterGuiLayersEvent e) {
            e.registerAboveAll(Reg.id("nuke_flash"), NukeVfxClient::renderFlashOverlay);
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                ACTIVE.clear();
                return;
            }
            if (mc.isPaused()) return;

            Iterator<ActiveNuke> it = ACTIVE.iterator();
            while (it.hasNext()) {
                ActiveNuke n = it.next();
                n.ageTicks++;
                float sec = n.ageTicks / 20.0f;
                // Distance-delayed War Thunder Mach-stem shockwave slam audio!
                if (!n.shockSoundPlayed && sec >= n.shockArrivalSec) {
                    n.shockSoundPlayed = true;
                    double curDist = mc.player != null ? mc.player.position().distanceTo(new Vec3(n.x, n.y, n.z)) : n.initialDist;
                    if (curDist < 1800.0) {
                        float vol = (float) Mth.clamp(1.35 - curDist / 1600.0, 0.25, 1.0);
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.EXPLOSION_BIG.get(), 0.36f, vol));
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.42f, vol * 0.95f));
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.GENERIC_EXPLODE.value(), 0.44f, vol * 0.85f));
                    }
                }
                if (n.ageTicks >= n.durationTicks) {
                    it.remove();
                }
            }
        }

        @SubscribeEvent
        public static void cameraShake(ViewportEvent.ComputeCameraAngles e) {
            if (ACTIVE.isEmpty()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) return;
            float pt = (float) e.getPartialTick();
            Vec3 cam = mc.player.getEyePosition(pt);

            float totalPitch = 0f, totalYaw = 0f, totalRoll = 0f;
            for (ActiveNuke n : ACTIVE) {
                float t = (n.ageTicks + pt) / 20.0f;
                double dist = cam.distanceTo(new Vec3(n.x, n.y, n.z));
                float prox = (float) Mth.clamp(1.0 - Math.max(0.0, dist - 140.0) / 1100.0, 0.0, 1.0);
                if (prox <= 0.01f) continue;

                // Initial flash jolt + violent speed-of-sound shockwave arrival slam
                float amp = 0f;
                if (t < 0.45f) {
                    amp += (1.0f - t / 0.45f) * 1.4f * prox;
                }
                float dtWave = t - n.shockArrivalSec;
                if (dtWave >= 0f && dtWave < 4.2f) {
                    float attack = Mth.clamp(dtWave / 0.14f, 0f, 1f);
                    float decay = (float) Math.exp(-dtWave * 0.92);
                    amp += attack * decay * 7.8f * prox;
                }
                if (amp > 0.01f) {
                    float w = t * 34.0f;
                    totalPitch += amp * (0.62f * Mth.sin(w * 1.13f) + 0.38f * Mth.cos(w * 2.41f));
                    totalYaw += amp * (0.58f * Mth.cos(w * 0.97f) + 0.42f * Mth.sin(w * 2.17f));
                    totalRoll += amp * 0.85f * (0.65f * Mth.sin(w * 0.83f) + 0.35f * Mth.cos(w * 1.91f));
                }
            }
            if (Math.abs(totalPitch) > 1e-4f || Math.abs(totalYaw) > 1e-4f || Math.abs(totalRoll) > 1e-4f) {
                e.setPitch(e.getPitch() + totalPitch);
                e.setYaw(e.getYaw() + totalYaw);
                e.setRoll(e.getRoll() + totalRoll);
            }
        }

        @SubscribeEvent
        public static void renderWorld(RenderLevelStageEvent e) {
            if (ACTIVE.isEmpty() || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
            if (PackDraw.shadowPass()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return;

            Vec3 cam = e.getCamera().getPosition();
            float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
            MultiBufferSource.BufferSource bufs = mc.renderBuffers().bufferSource();

            // Camera basis vectors for crisp camera-aligned volumetric puffs
            Vec3 look = new Vec3(e.getCamera().getLookVector());
            Vec3 upVec = new Vec3(e.getCamera().getUpVector());
            Vec3 rightVec = look.cross(upVec);
            if (rightVec.lengthSqr() < 1e-6) rightVec = new Vec3(1, 0, 0);
            else rightVec = rightVec.normalize();
            Vec3 camUp = rightVec.cross(look).normalize();

            float skyBright = Mth.clamp(1.0f - mc.level.getSkyDarken(pt) * 0.72f, 0.26f, 1.0f);

            int cloudCount = 0;
            int glowCount = 0;
            boolean drewVapor = false;
            boolean drewRing = false;

            VertexConsumer vaporVc = null;
            VertexConsumer ringVc = null;

            for (ActiveNuke n : ACTIVE) {
                float t = (n.ageTicks + pt) / 20.0f;
                float dur = n.durationTicks / 20.0f;
                float fadeOut = Mth.clamp((dur - t) / 14.0f, 0.0f, 1.0f);
                fadeOut = fadeOut * fadeOut * (3.0f - 2.0f * fadeOut);
                if (fadeOut <= 0.004f) continue;

                float s = n.scale;
                // Thermal heat cools from blinding white-gold (1.0) -> incandescent orange -> deep glowing embers -> ash
                float heat = (float) Math.exp(-t / 13.5);
                float fireballFade = Mth.clamp(1.0f - Math.max(0f, t - 2.8f) / 6.2f, 0f, 1f);

                // Smooth nuclear growth curves (fast explosive early surge, monumental buoyant climb)
                float climbT = (float) (1.0 - Math.exp(-t / 13.5));
                float slowDrift = Math.min(1.0f, t / 65.0f);
                float capY = (20.0f + 195.0f * climbT + 38.0f * slowDrift) * s;
                float capMajorR = (16.0f + 62.0f * (float) Math.pow(Mth.clamp(t / 30.0f, 0f, 1f), 0.62) + 22.0f * slowDrift) * s;
                float capMinorR = (15.0f + 33.0f * (float) Math.pow(Mth.clamp(t / 24.0f, 0f, 1f), 0.58) + 8.0f * slowDrift) * s;
                float stemTopY = Math.max(12.0f * s, capY - capMinorR * 0.42f);
                float stemR = (16.0f + 11.0f * Mth.clamp(t / 35.0f, 0f, 1f)) * s;
                float surgeR = (22.0f + 178.0f * (float) (1.0 - Math.exp(-t / 5.2))) * s;
                float fireballR = (14.0f + 48.0f * (float) (1.0 - Math.exp(-t / 1.35))) * s;
                float fireballY = (fireballR * 0.58f + t * 9.5f * s);

                // 1) Wilson Condensation Dome (0.10s..4.3s) + Ground Mach-Stem Shockwave Wall (0.04s..4.5s)
                if (t > 0.04f && t < 4.6f) {
                    if (vaporVc == null) vaporVc = PackDraw.glow(bufs, NUKE_VAPOR);
                    drewVapor = true;
                    drawWilsonDomeAndShock(vaporVc, n, cam, t, s);
                }

                // 2) Three iconic horizontal condensation collar / pileus vapor rings around the stem (1.8s..36s)
                if (t > 1.8f && t < 36.0f) {
                    if (ringVc == null) ringVc = PackDraw.glow(bufs, NUKE_RING);
                    drewRing = true;
                    drawCondensationCollars(ringVc, n, cam, t, s, stemTopY, stemR, fadeOut, skyBright);
                }

                // 3) Populate volumetric cloud billows (back-to-front sorted across all active nukes)
                for (PuffSpec p : n.cloudSpecs) {
                    if (cloudCount >= DRAW_POOL.length - 64) break;
                    DrawPuff d = DRAW_POOL[cloudCount];
                    if (evalCloudPuff(d, p, n, cam, t, s, heat, fireballFade, fadeOut, skyBright,
                            capY, capMajorR, capMinorR, stemTopY, stemR, surgeR, fireballR, fireballY)) {
                        cloudCount++;
                    }
                }

                // 4) Populate additive incandescent plasma core & fiery underside crevice billows
                if (heat > 0.035f) {
                    for (PuffSpec p : n.glowSpecs) {
                        if (cloudCount + glowCount >= DRAW_POOL.length) break;
                        DrawPuff d = DRAW_POOL[DRAW_POOL.length - 1 - glowCount];
                        if (evalGlowPuff(d, p, n, cam, t, s, heat, fireballFade, fadeOut,
                                capY, capMajorR, capMinorR, stemTopY, stemR, fireballR, fireballY)) {
                            glowCount++;
                        }
                    }
                }
            }

            if (drewVapor) bufs.endBatch(NUKE_VAPOR);
            if (drewRing) bufs.endBatch(NUKE_RING);

            // Sort cloud billows strictly back-to-front by camera distance for seamless volumetric depth
            if (cloudCount > 0) {
                Arrays.sort(DRAW_POOL, 0, cloudCount, (a, b) -> Double.compare(b.distSq, a.distSq));
                VertexConsumer cloudVc = PackDraw.glow(bufs, NUKE_CLOUD);
                for (int i = 0; i < cloudCount; i++) {
                    emitBillboard(cloudVc, DRAW_POOL[i], rightVec, camUp);
                }
                bufs.endBatch(NUKE_CLOUD);
            }

            // Additive incandescent fireball plasma & glowing crevices on top
            if (glowCount > 0) {
                VertexConsumer glowVc = PackDraw.glow(bufs, NUKE_GLOW);
                for (int i = 0; i < glowCount; i++) {
                    emitBillboard(glowVc, DRAW_POOL[DRAW_POOL.length - 1 - i], rightVec, camUp);
                }
                bufs.endBatch(NUKE_GLOW);
            }
        }
    }

    // ------------------------------------------------------------------ Volumetric Cloud & Glow Evaluators
    private static boolean evalCloudPuff(DrawPuff out, PuffSpec p, ActiveNuke n, Vec3 cam,
                                         float t, float s, float heat, float fireballFade, float fadeOut, float skyBright,
                                         float capY, float capMajorR, float capMinorR, float stemTopY,
                                         float stemR, float surgeR, float fireballR, float fireballY) {
        double lx = 0, ly = 0, lz = 0;
        float rad = 20f;
        float alpha = 0f;
        float nx = 0f, ny = 0.3f, nz = 0f;
        float fireFactor = 0f;
        float dustTint = 0f;

        switch (p.kind) {
            case KIND_SURGE -> {
                if (t < 0.25f) return false;
                float appear = Mth.clamp((t - 0.25f) / 1.1f, 0f, 1f);
                float ang = p.a + t * 0.015f;
                float r = surgeR * p.b;
                // Outer lip curls upward like a real base surge dust wall
                float edgeCurl = Mth.clamp((p.b - 0.78f) / 0.26f, 0f, 1f);
                float h = (7.0f + p.c * 24.0f + edgeCurl * 16.0f * Mth.sin(t * 0.4f + p.d)) * s * Mth.clamp(t / 4.5f, 0.35f, 1.15f);
                lx = Math.cos(ang) * r;
                ly = Math.max(4.0f * s, h);
                lz = Math.sin(ang) * r;
                rad = (20.0f + 22.0f * Mth.clamp(t / 12.0f, 0f, 1f)) * p.sizeScale * s;
                nx = (float) Math.cos(ang) * 0.7f;
                ny = 0.25f + p.c * 0.55f;
                nz = (float) Math.sin(ang) * 0.7f;
                fireFactor = heat * 0.45f * Mth.clamp(1.2f - p.b, 0f, 1f);
                dustTint = 0.78f; // warm brownish-gray ground debris & kicked-up soil
                alpha = appear * fadeOut * Mth.clamp(1.0f - t / 72.0f, 0.22f, 0.88f) * 0.86f;
            }
            case KIND_STEM -> {
                if (t < 0.9f) return false;
                float appear = Mth.clamp((t - 0.9f) / 1.8f, 0f, 1f);
                // Continuously rising updraft along the stem!
                float u = (p.b + t * p.d) % 1.0f;
                float h = u * stemTopY + 5.0f * s;
                // Trumpet flare at the base skirt + slight pinch mid-stem + flare into cap throat
                float baseFlare = (float) Math.exp(-u * 5.5) * 2.15f;
                float topFlare = (float) Math.pow(u, 4.0) * 0.65f;
                float r = stemR * (0.72f + baseFlare + topFlare) * p.c;
                float ang = p.a + u * 1.4f + t * 0.05f;
                lx = Math.cos(ang) * r;
                ly = h;
                lz = Math.sin(ang) * r;
                rad = (15.5f + 13.0f * (0.5f + 0.5f * u) + baseFlare * 10.0f) * p.sizeScale * s;
                nx = (float) Math.cos(ang);
                ny = 0.15f + 0.25f * u;
                nz = (float) Math.sin(ang);
                fireFactor = heat * (0.85f - 0.35f * u);
                dustTint = (1.0f - u) * 0.55f;
                // Smooth fade at bottom spawn and top absorption into cap
                float endFade = Mth.clamp(u / 0.10f, 0f, 1f) * Mth.clamp((1.0f - u) / 0.12f, 0f, 1f);
                alpha = appear * endFade * fadeOut * 0.90f;
            }
            case KIND_CAP_TORUS -> {
                if (t < 0.8f) return false;
                float appear = Mth.clamp((t - 0.8f) / 1.6f, 0f, 1f);
                float theta = p.a + t * 0.012f;
                // Real toroidal vortex roll: climbs up inner throat, rolls over top, curls down outer rim!
                float phi = p.b - t * p.d;
                float cPhi = Mth.cos(phi);
                float sPhi = Mth.sin(phi);
                float ringR = (capMajorR + capMinorR * 0.92f * cPhi) * p.c;
                float dy = capMinorR * 0.78f * sPhi;
                lx = Math.cos(theta) * ringR;
                ly = capY + dy;
                lz = Math.sin(theta) * ringR;
                rad = (20.0f + capMinorR * 0.64f) * p.sizeScale;
                nx = (float) Math.cos(theta) * cPhi;
                ny = sPhi;
                nz = (float) Math.sin(theta) * cPhi;
                // Underside & inner throat glow intensely from the hot fireball core
                float under = Mth.clamp(0.42f - sPhi * 0.65f - cPhi * 0.25f, 0f, 1f);
                fireFactor = heat * (0.35f + 0.95f * under);
                dustTint = 0.16f;
                alpha = appear * fadeOut * 0.94f;
            }
            case KIND_CAP_CROWN -> {
                if (t < 1.1f) return false;
                float appear = Mth.clamp((t - 1.1f) / 2.2f, 0f, 1f);
                float theta = p.a + t * 0.008f;
                float ringR = capMajorR * 0.92f * p.b;
                float boil = 1.0f + 0.06f * Mth.sin(t * 0.65f + p.d);
                float dy = capMinorR * (0.45f + p.c * 0.92f) * boil;
                lx = Math.cos(theta) * ringR;
                ly = capY + dy;
                lz = Math.sin(theta) * ringR;
                rad = (22.0f + capMinorR * 0.68f) * p.sizeScale;
                nx = (float) Math.cos(theta) * p.b * 0.7f;
                ny = 0.75f + 0.25f * (1.0f - p.b);
                nz = (float) Math.sin(theta) * p.b * 0.7f;
                fireFactor = heat * 0.55f * (1.0f - p.b * 0.45f);
                dustTint = 0.05f;
                alpha = appear * fadeOut * 0.95f;
            }
            case KIND_FIREBALL -> {
                if (fireballFade <= 0.01f) return false;
                float theta = p.a + t * 0.18f;
                float ce = Mth.cos(p.b * 1.25f);
                float se = Mth.sin(p.b * 1.25f);
                float r = fireballR * p.c;
                lx = Math.cos(theta) * ce * r;
                ly = Math.max(5.0f * s, fireballY + se * r * 0.82f);
                lz = Math.sin(theta) * ce * r;
                rad = fireballR * 0.66f * p.sizeScale;
                nx = (float) (Math.cos(theta) * ce);
                ny = se;
                nz = (float) (Math.sin(theta) * ce);
                fireFactor = Mth.clamp(heat * 1.45f, 0.35f, 1.0f);
                alpha = fireballFade * 0.96f;
            }
            default -> {
                return false;
            }
        }

        double wx = n.x + lx - cam.x;
        double wy = n.y + ly - cam.y;
        double wz = n.z + lz - cam.z;
        double distSq = wx * wx + wy * wy + wz * wz;

        // Physically-inspired 3D sunlit + ambient-occlusion + incandescent-fireball lighting
        // Sun direction upper-west-south so every cauliflower lobe has dramatic light & shadow contrast
        float sunDot = Mth.clamp(nx * 0.42f + ny * 0.80f + nz * 0.32f, -1f, 1f);
        float lit = Mth.clamp(0.46f + 0.54f * sunDot + p.toneBias, 0.14f, 1.0f);

        // Cold smoke palette: bright sunlit ivory-cream crown -> rich volumetric slate-charcoal shadows
        float coldR = Mth.lerp(lit, 0.17f, 0.95f) * skyBright;
        float coldG = Mth.lerp(lit, 0.16f, 0.92f) * skyBright;
        float coldB = Mth.lerp(lit, 0.18f, 0.89f) * skyBright;

        // Warm earthy dust tint for base surge & lower stem
        if (dustTint > 0.01f) {
            float dR = Mth.lerp(lit, 0.24f, 0.78f) * skyBright;
            float dG = Mth.lerp(lit, 0.20f, 0.69f) * skyBright;
            float dB = Mth.lerp(lit, 0.17f, 0.58f) * skyBright;
            coldR = Mth.lerp(dustTint, coldR, dR);
            coldG = Mth.lerp(dustTint, coldG, dG);
            coldB = Mth.lerp(dustTint, coldB, dB);
        }

        // Blackbody thermal radiance (white-hot -> bright golden yellow -> scorching orange -> deep glowing ember)
        float f = Mth.clamp(fireFactor, 0f, 1f);
        float hotR = 1.0f;
        float hotG = Mth.clamp(0.24f + f * 0.78f, 0f, 1f);
        float hotB = Mth.clamp((f - 0.55f) * 2.15f, 0f, 1f);

        float blend = Mth.clamp(f * 1.15f, 0f, 1f);
        float fr = Mth.lerp(blend, coldR, hotR);
        float fg = Mth.lerp(blend, coldG, hotG);
        float fb = Mth.lerp(blend, coldB, hotB);

        out.wx = wx;
        out.wy = wy;
        out.wz = wz;
        out.distSq = distSq;
        out.radius = rad;
        out.rot = p.spinInit + p.spinRate * t;
        out.r = (int) (Mth.clamp(fr, 0f, 1f) * 255f);
        out.g = (int) (Mth.clamp(fg, 0f, 1f) * 255f);
        out.b = (int) (Mth.clamp(fb, 0f, 1f) * 255f);
        out.a = (int) (Mth.clamp(alpha, 0f, 1f) * 255f);
        out.glow = false;
        return out.a > 3;
    }

    private static boolean evalGlowPuff(DrawPuff out, PuffSpec p, ActiveNuke n, Vec3 cam,
                                        float t, float s, float heat, float fireballFade, float fadeOut,
                                        float capY, float capMajorR, float capMinorR, float stemTopY,
                                        float stemR, float fireballR, float fireballY) {
        double lx, ly, lz;
        float rad;
        float intensity;

        switch (p.kind) {
            case KIND_FIREBALL -> {
                if (fireballFade <= 0.01f) return false;
                float theta = p.a + t * 0.25f;
                float ce = Mth.cos(p.b * 1.2f);
                float se = Mth.sin(p.b * 1.2f);
                float r = fireballR * p.c * 0.85f;
                lx = Math.cos(theta) * ce * r;
                ly = Math.max(6.0f * s, fireballY + se * r * 0.78f);
                lz = Math.sin(theta) * ce * r;
                rad = fireballR * 0.78f * p.sizeScale;
                intensity = fireballFade * (0.65f + 0.35f * heat);
            }
            case KIND_CAP_TORUS -> {
                if (t < 1.2f) return false;
                float appear = Mth.clamp((t - 1.2f) / 1.8f, 0f, 1f);
                float theta = p.a + t * 0.02f;
                float phi = p.b - t * p.d;
                float ringR = (capMajorR * 0.85f + capMinorR * 0.62f * Mth.cos(phi)) * p.c;
                lx = Math.cos(theta) * ringR;
                ly = capY + capMinorR * 0.45f * Mth.sin(phi) - capMinorR * 0.18f;
                lz = Math.sin(theta) * ringR;
                rad = (16.0f + capMinorR * 0.56f) * p.sizeScale;
                intensity = appear * heat * fadeOut * 0.68f;
            }
            case KIND_STEM -> {
                if (t < 1.0f || t > 26.0f) return false;
                float u = (p.b + t * p.d) % 1.0f;
                float r = stemR * 0.48f * p.c;
                float ang = p.a + u * 2.0f + t * 0.1f;
                lx = Math.cos(ang) * r;
                ly = u * stemTopY + 8.0f * s;
                lz = Math.sin(ang) * r;
                rad = (14.0f + 10.0f * u) * p.sizeScale * s;
                intensity = heat * Mth.clamp(1.0f - t / 26.0f, 0f, 1f) * 0.55f;
            }
            default -> {
                return false;
            }
        }

        if (intensity <= 0.02f) return false;
        double wx = n.x + lx - cam.x;
        double wy = n.y + ly - cam.y;
        double wz = n.z + lz - cam.z;

        out.wx = wx;
        out.wy = wy;
        out.wz = wz;
        out.distSq = wx * wx + wy * wy + wz * wz;
        out.radius = rad;
        out.rot = p.spinInit + p.spinRate * t;
        // Additive plasma tint (blazing white-gold early, deep orange-red embers later)
        out.r = 255;
        out.g = (int) Mth.clamp(120f + 135f * heat, 90f, 255f);
        out.b = (int) Mth.clamp(220f * heat * heat, 18f, 240f);
        out.a = (int) (Mth.clamp(intensity, 0f, 1f) * 215f);
        out.glow = true;
        return out.a > 2;
    }

    private static void emitBillboard(VertexConsumer vc, DrawPuff d, Vec3 right, Vec3 up) {
        float cr = Mth.cos(d.rot) * d.radius;
        float sr = Mth.sin(d.rot) * d.radius;
        double rx = right.x * cr - up.x * sr;
        double ry = right.y * cr - up.y * sr;
        double rz = right.z * cr - up.z * sr;
        double ux = right.x * sr + up.x * cr;
        double uy = right.y * sr + up.y * cr;
        double uz = right.z * sr + up.z * cr;

        float x0 = (float) (d.wx - rx - ux), y0 = (float) (d.wy - ry - uy), z0 = (float) (d.wz - rz - uz);
        float x1 = (float) (d.wx + rx - ux), y1 = (float) (d.wy + ry - uy), z1 = (float) (d.wz + rz - uz);
        float x2 = (float) (d.wx + rx + ux), y2 = (float) (d.wy + ry + uy), z2 = (float) (d.wz + rz + uz);
        float x3 = (float) (d.wx - rx + ux), y3 = (float) (d.wy - ry + uy), z3 = (float) (d.wz - rz + uz);

        vc.addVertex(x0, y0, z0).setUv(0f, 1f).setColor(d.r, d.g, d.b, d.a);
        vc.addVertex(x1, y1, z1).setUv(1f, 1f).setColor(d.r, d.g, d.b, d.a);
        vc.addVertex(x2, y2, z2).setUv(1f, 0f).setColor(d.r, d.g, d.b, d.a);
        vc.addVertex(x3, y3, z3).setUv(0f, 0f).setColor(d.r, d.g, d.b, d.a);
    }

    // ------------------------------------------------------------------ 3D Wilson Condensation Dome & Mach-Stem Shockwave
    private static void drawWilsonDomeAndShock(VertexConsumer vc, ActiveNuke n, Vec3 cam, float t, float s) {
        double ox = n.x - cam.x;
        double oy = n.y - cam.y;
        double oz = n.z - cam.z;

        // A. Iconic War Thunder pearly-white spherical Wilson condensation dome (0.12s..4.1s)
        if (t > 0.12f && t < 4.1f) {
            float wt = (t - 0.12f) / 3.98f;
            float domeR = (26.0f + 160.0f * (float) Math.pow(wt, 0.58)) * s;
            float domeAlpha = Mth.clamp(wt / 0.12f, 0f, 1f) * (float) Math.pow(Math.max(0f, 1.0f - wt), 1.45) * 0.52f;
            if (domeAlpha > 0.01f) {
                int segs = 32;
                int rings = 10;
                for (int r = 0; r < rings; r++) {
                    float e0 = (float) (Math.PI * 0.5 * r / rings);
                    float e1 = (float) (Math.PI * 0.5 * (r + 1) / rings);
                    float y0 = Mth.sin(e0) * domeR * 0.86f;
                    float y1 = Mth.sin(e1) * domeR * 0.86f;
                    float rad0 = Mth.cos(e0) * domeR;
                    float rad1 = Mth.cos(e1) * domeR;
                    // Wispy rim-enhanced translucency (brightest along middle condensation band, soft at base & zenith)
                    int a0 = (int) (domeAlpha * (0.45f + 0.55f * Mth.sin(e0 * 2.0f)) * 255f);
                    int a1 = (int) (domeAlpha * (0.45f + 0.55f * Mth.sin(e1 * 2.0f)) * 255f);
                    for (int i = 0; i < segs; i++) {
                        float th0 = Mth.TWO_PI * i / segs;
                        float th1 = Mth.TWO_PI * (i + 1) / segs;
                        float c0 = Mth.cos(th0), s0 = Mth.sin(th0), c1 = Mth.cos(th1), s1 = Mth.sin(th1);
                        vc.addVertex((float) (ox + c0 * rad0), (float) (oy + y0), (float) (oz + s0 * rad0)).setColor(246, 249, 255, a0);
                        vc.addVertex((float) (ox + c1 * rad0), (float) (oy + y0), (float) (oz + s1 * rad0)).setColor(246, 249, 255, a0);
                        vc.addVertex((float) (ox + c1 * rad1), (float) (oy + y1), (float) (oz + s1 * rad1)).setColor(246, 249, 255, a1);
                        vc.addVertex((float) (ox + c0 * rad1), (float) (oy + y1), (float) (oz + s0 * rad1)).setColor(246, 249, 255, a1);
                    }
                }
            }
        }

        // B. Ground-hugging Mach-stem pressure shockwave wall racing across the airport (0.04s..4.5s)
        if (t > 0.04f && t < 4.5f) {
            float st = t / 4.5f;
            float shockR = (18.0f + 205.0f * (float) Math.pow(st, 0.72)) * s;
            float wallH = (16.0f + 26.0f * st) * s;
            float sa = Mth.clamp(t / 0.2f, 0f, 1f) * (1.0f - st) * (1.0f - st * 0.4f) * 0.62f;
            int aBase = (int) (sa * 255f);
            int aMid = (int) (sa * 175f);
            if (aBase > 2) {
                int segs = 40;
                int cr = 255;
                int cg = (int) Mth.lerp(st, 244, 224);
                int cb = (int) Mth.lerp(st, 220, 200);
                for (int i = 0; i < segs; i++) {
                    float th0 = Mth.TWO_PI * i / segs;
                    float th1 = Mth.TWO_PI * (i + 1) / segs;
                    float c0 = Mth.cos(th0), s0 = Mth.sin(th0), c1 = Mth.cos(th1), s1 = Mth.sin(th1);
                    float rTop = shockR * 0.94f;
                    // Lower dense Mach-stem band
                    vc.addVertex((float) (ox + c0 * shockR), (float) (oy + 0.5), (float) (oz + s0 * shockR)).setColor(cr, cg, cb, aBase);
                    vc.addVertex((float) (ox + c1 * shockR), (float) (oy + 0.5), (float) (oz + s1 * shockR)).setColor(cr, cg, cb, aBase);
                    vc.addVertex((float) (ox + c1 * rTop), (float) (oy + wallH * 0.55f), (float) (oz + s1 * rTop)).setColor(cr, cg, cb, aMid);
                    vc.addVertex((float) (ox + c0 * rTop), (float) (oy + wallH * 0.55f), (float) (oz + s0 * rTop)).setColor(cr, cg, cb, aMid);
                    // Feathered upper edge fading to 0
                    vc.addVertex((float) (ox + c0 * rTop), (float) (oy + wallH * 0.55f), (float) (oz + s0 * rTop)).setColor(cr, cg, cb, aMid);
                    vc.addVertex((float) (ox + c1 * rTop), (float) (oy + wallH * 0.55f), (float) (oz + s1 * rTop)).setColor(cr, cg, cb, aMid);
                    vc.addVertex((float) (ox + c1 * rTop * 0.96f), (float) (oy + wallH), (float) (oz + s1 * rTop * 0.96f)).setColor(cr, cg, cb, 0);
                    vc.addVertex((float) (ox + c0 * rTop * 0.96f), (float) (oy + wallH), (float) (oz + s0 * rTop * 0.96f)).setColor(cr, cg, cb, 0);
                }
            }
        }
    }

    // ------------------------------------------------------------------ 3 Horizontal Condensation Collar / Skirt Rings
    private static void drawCondensationCollars(VertexConsumer vc, ActiveNuke n, Vec3 cam,
                                                float t, float s, float stemTopY, float stemR, float fadeOut, float skyBright) {
        double ox = n.x - cam.x;
        double oy = n.y - cam.y;
        double oz = n.z - cam.z;

        // 3 distinct crisp white horizontal condensation discs around the stem (classic thermonuclear collar rings)
        float[] hFracs = {0.34f, 0.58f, 0.80f};
        float[] startSec = {2.0f, 3.2f, 4.6f};
        float[] radMults = {2.55f, 3.15f, 3.65f};

        int c = (int) (Mth.clamp(0.92f * skyBright + 0.08f, 0.35f, 1.0f) * 255f);
        for (int k = 0; k < 3; k++) {
            float lt = t - startSec[k];
            if (lt <= 0f || lt > 30.0f) continue;
            float life = lt / 30.0f;
            float alpha = Mth.clamp(lt / 1.8f, 0f, 1f) * (1.0f - life * life) * fadeOut * 0.72f;
            int a = (int) (alpha * 255f);
            if (a <= 3) continue;

            float ringY = Math.max(18.0f * s, stemTopY * hFracs[k]);
            float ringR = (stemR * radMults[k] + lt * 1.45f * s);
            float spin = lt * (0.04f - k * 0.01f) + k * 1.9f;
            float cs = Mth.cos(spin), sn = Mth.sin(spin);

            // Draw two slightly stacked horizontal discs (3m apart) so the collar has subtle thickness from eye level
            for (int layer = 0; layer < 2; layer++) {
                float y = (float) (oy + ringY + (layer == 0 ? 0f : 2.6f * s));
                float r = ringR * (layer == 0 ? 1.0f : 0.90f);
                int la = layer == 0 ? a : (int) (a * 0.62f);

                float x0 = (float) (ox + (-r * cs + r * sn)), z0 = (float) (oz + (-r * sn - r * cs));
                float x1 = (float) (ox + (r * cs + r * sn)), z1 = (float) (oz + (r * sn - r * cs));
                float x2 = (float) (ox + (r * cs - r * sn)), z2 = (float) (oz + (r * sn + r * cs));
                float x3 = (float) (ox + (-r * cs - r * sn)), z3 = (float) (oz + (-r * sn + r * cs));

                vc.addVertex(x0, y, z0).setUv(0f, 0f).setColor(c, c, Math.min(255, c + 6), la);
                vc.addVertex(x1, y, z1).setUv(1f, 0f).setColor(c, c, Math.min(255, c + 6), la);
                vc.addVertex(x2, y, z2).setUv(1f, 1f).setColor(c, c, Math.min(255, c + 6), la);
                vc.addVertex(x3, y, z3).setUv(0f, 1f).setColor(c, c, Math.min(255, c + 6), la);
            }
        }
    }

    // ------------------------------------------------------------------ Full-Screen Blinding White Thermal Flash Overlay
    private static void renderFlashOverlay(GuiGraphics g, DeltaTracker dt) {
        if (ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        float pt = dt.getGameTimeDeltaPartialTick(false);
        Vec3 eye = mc.player.getEyePosition(pt);
        Vec3 look = mc.player.getViewVector(pt);

        float maxFlash = 0f;
        float warmTint = 0f;

        for (ActiveNuke n : ACTIVE) {
            float t = (n.ageTicks + pt) / 20.0f;
            if (t > 10.0f) continue;

            Vec3 toBlast = new Vec3(n.x - eye.x, (n.y + 35.0) - eye.y, n.z - eye.z);
            double dist = toBlast.length();
            if (dist > 1650.0) continue;

            // Full blinding whiteout anywhere near the airport / blast zone (< 280m), smoothly scaling out to 1,650m
            float prox = (float) Mth.clamp(1.0 - Math.max(0.0, dist - 260.0) / 1390.0, 0.0, 1.0);
            float facing = dist > 1.0 ? (float) Mth.clamp(look.dot(toBlast.scale(1.0 / dist)), -1.0, 1.0) : 1.0f;
            // Inside 360m atmospheric bounce blinds the whole sky even facing away; beyond 360m facing amplifies flash
            float closeOverride = (float) Mth.clamp(1.0 - Math.max(0.0, dist - 240.0) / 220.0, 0.0, 1.0);
            float dirFactor = Mth.lerp(closeOverride, 0.55f + 0.45f * Math.max(0f, facing), 1.0f);
            float strength = prox * dirFactor;

            // Authentic War Thunder / real-life nuclear double-flash envelope:
            // 0.00..0.07s: snap to blinding white | 0.07..0.24s: micro double-pulse | 0.24..1.15s: sustained whiteout | 1.15..4.6s: smooth fade
            float env = 0f;
            float warm = 0f;
            if (t < 0.07f) {
                env = Mth.clamp(t / 0.055f, 0.35f, 1.0f);
            } else if (t < 0.26f) {
                float u = (t - 0.07f) / 0.19f;
                env = 1.0f - 0.11f * Mth.sin(u * Mth.PI);
            } else if (t < 1.15f) {
                env = 1.0f;
            } else if (t < 4.8f) {
                float u = (t - 1.15f) / 3.65f;
                env = (float) Math.pow(1.0 - u, 1.85);
                warm = Mth.clamp(u * 1.15f, 0f, 1f);
            } else if (t < 9.5f && facing > 0.2f) {
                // Subtle warm thermal sky-glare when looking right into the rising fireball
                float u = (t - 4.8f) / 4.7f;
                env = (1.0f - u) * 0.15f * facing;
                warm = 1.0f;
            }

            float f = env * strength;
            if (f > maxFlash) {
                maxFlash = f;
                warmTint = warm;
            }
        }

        if (maxFlash > 0.004f) {
            int w = g.guiWidth();
            int h = g.guiHeight();
            int alpha = (int) (Mth.clamp(maxFlash, 0f, 1f) * 255f);
            int r = 255;
            int gr = (int) Mth.lerp(warmTint, 255f, 224f);
            int b = (int) Mth.lerp(warmTint, 255f, 170f);
            int argb = (alpha << 24) | (r << 16) | (gr << 8) | b;
            g.fill(0, 0, w, h, argb);
        }
    }
}
