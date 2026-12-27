/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.sentry;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;

/**
 * 043: what a gun shot looks like: flash, a round ball of smoke that drifts and stays dense for a moment and is gone in under 4 seconds, the shell on its way, an empty case thrown out in front.
 * Knows no block: anything that has a muzzle calls {@link #shot}. Looks only: no items, no damage. Capped, however many guns fire.
 */
public final class GunFx {
    private GunFx() {}
    /** most smoke puffs and most cases in the world at once */
    static final int MAX_SMOKE = 240, MAX_CASES = 24, SMOKE_TICKS = 75, CASE_TICKS = 240;
    private static final ArrayDeque<Particle> SMOKE = new ArrayDeque<>(), CASES = new ArrayDeque<>();

    /** big = 5-inch. muzzle = end of the barrel, dir = where it points, far = how far the shell flies, speed = its blocks per tick, barrel = muzzle to breech in blocks. */
    public static void shot(boolean big, Vec3 muzzle, Vec3 dir, double far, double speed, double barrel) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel lv = mc.level;
        if (lv == null) return;
        RandomSource r = lv.random;
        SMOKE.removeIf(p -> !p.isAlive());
        CASES.removeIf(p -> !p.isAlive());
        Vec3 mid = muzzle.add(dir.scale(big ? 1.7 : 0.5));
        // smoke hides what is behind it: the big gun's fire is set a little nearer to the viewer, so it shows in front of the ball
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition().subtract(mid);
        double gap = Math.max(eye.length(), .1), pull = big ? Math.min(2.8, gap * .5) : 0;
        Vec3 near = eye.scale(pull / gap);
        float fit = (float) (1 - pull / gap);
        mc.particleEngine.add(new Fire(lv, near.add(muzzle).add(dir.scale(big ? 1.2 : .35)), Vec3.ZERO, "flash", big ? 3.4f * fit : .9f, big ? 4 : 2, .75f));
        // the ball
        int n = Math.min(big ? 48 : 3, MAX_SMOKE - SMOKE.size());
        for (int i = 0; i < n; i++) {
            Vec3 o = ball(r, big ? 1.5 : .3);
            float g = .46f + r.nextFloat() * .24f;
            Vec3 v = o.scale(.012).add(dir.scale(.012)).add(.012, .004, .006);
            Particle p = puff(mc, lv, mid.add(o), v, big ? 2.8f : .55f, big ? SMOKE_TICKS : 14, g * 1.05f, g * .97f, g * .86f);
            if (p != null) SMOKE.add(p);
        }
        // orange heart of the ball
        for (int i = 0; i < (big ? 12 : 4); i++) {
            Vec3 o = ball(r, big ? 1.2 : .25);
            mc.particleEngine.add(new Fire(lv, near.add(mid).add(o), o.scale(.02).add(dir.scale(.05)), "big_smoke_" + r.nextInt(4), big ? (.6f + r.nextFloat() * .4f) * fit : .22f, big ? 5 + r.nextInt(5) : 3, 1f));
        }
        mc.particleEngine.add(new Shell(lv, muzzle, dir, speed, Math.max(1, (int) (far / speed)), big));
        if (!big) return;
        while (CASES.size() >= MAX_CASES) { Particle old = CASES.poll(); if (old != null) old.remove(); }
        Vec3 flat = new Vec3(dir.x, 0, dir.z).normalize(), out = muzzle.subtract(dir.scale(barrel)).add(flat.scale(2.3)).subtract(0, 1.1, 0);
        Case c = new Case(lv, out, flat.scale(.2 + r.nextDouble() * .1).add(flat.z * (r.nextDouble() - .5) * .2, .08, -flat.x * (r.nextDouble() - .5) * .2));
        CASES.add(c);
        mc.particleEngine.add(c);
    }
    private static Vec3 ball(RandomSource r, double size) {
        Vec3 v = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian());
        return v.normalize().scale(size * Math.cbrt(r.nextDouble()));
    }
    private static Particle puff(Minecraft mc, ClientLevel lv, Vec3 at, Vec3 v, float size, int ticks, float r, float g, float b) {
        Particle p = mc.particleEngine.createParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y, at.z, v.x, v.y, v.z);   // fades over its last 60 ticks by itself
        if (p == null) return null;
        p.setColor(r, g, b);
        p.scale(size);
        p.setLifetime(ticks);
        return p;
    }

    /** a glowing puff: burns at full brightness, darkens from yellow to red and is gone in a few ticks */
    private static final class Fire extends net.minecraft.client.particle.TextureSheetParticle {
        final float full;
        Fire(ClientLevel l, Vec3 at, Vec3 v, String sprite, float size, int life, float full) {
            super(l, at.x, at.y, at.z);
            xd = v.x; yd = v.y; zd = v.z; quadSize = size; lifetime = life; hasPhysics = false; this.full = full;
            setSprite(((net.minecraft.client.renderer.texture.TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_PARTICLES))
                    .getSprite(net.minecraft.resources.ResourceLocation.withDefaultNamespace(sprite)));
            glow();
        }
        private void glow() { float k = (float) age / lifetime; setColor(1f, .74f - .42f * k, .26f - .2f * k); alpha = full * (1 - k * k * .7f); }
        @Override public void tick() { super.tick(); glow(); }
        @Override protected int getLightColor(float pt) { return 0xF000F0; }
        @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
    }

    private abstract static class Solid extends Particle {
        float yaw, pitch, oYaw, oPitch;
        Solid(ClientLevel l, Vec3 at) { super(l, at.x, at.y, at.z); xd = yd = zd = 0; }
        @Override public ParticleRenderType getRenderType() { return ParticleRenderType.CUSTOM; }
        @Override public AABB getRenderBoundingBox(float pt) { return getBoundingBox().inflate(3); }
        abstract void draw(RenderCtx c);
        @Override public void render(VertexConsumer none, Camera cam, float pt) {
            MultiBufferSource.BufferSource buf = Minecraft.getInstance().renderBuffers().bufferSource();
            PoseStack ps = new PoseStack();
            Vec3 c = cam.getPosition();
            ps.translate(Mth.lerp(pt, xo, x) - c.x, Mth.lerp(pt, yo, y) - c.y, Mth.lerp(pt, zo, z) - c.z);
            ps.mulPose(Axis.YP.rotationDegrees(-Mth.lerp(pt, oYaw, yaw)));
            ps.mulPose(Axis.XP.rotationDegrees(Mth.lerp(pt, oPitch, pitch)));
            draw(new RenderCtx(ps, buf, getLightColor(pt)));
            buf.endBatch();
        }
    }
    private static final class Shell extends Solid {
        final boolean big;
        Shell(ClientLevel l, Vec3 at, Vec3 dir, double speed, int life, boolean big) {
            super(l, at);
            this.big = big; lifetime = life; hasPhysics = false;
            xd = dir.x * speed; yd = dir.y * speed; zd = dir.z * speed;
            yaw = oYaw = (float) (Math.atan2(-dir.x, dir.z) * 57.2958); pitch = oPitch = (float) -(Math.asin(Mth.clamp(dir.y, -1, 1)) * 57.2958);
        }
        @Override public void tick() { xo = x; yo = y; zo = z; if (age++ >= lifetime) remove(); else setPos(x + xd, y + yd, z + zd); }
        @Override void draw(RenderCtx c) {
            float r = big ? 2.2f : .9f, l = big ? 9 : 4;
            SentryModels.iron(c); SentryModels.tube(c, 2, 0, 0, 0, r, l, 10); SentryModels.tube(c, 2, 0, 0, l * .85f, r, r * .15f, l * .7f, 10);
            c.noTint().glow(true).sprite("paint_yellow").tint(0xFFFFB040); SentryModels.tube(c, 2, 0, 0, -l * .7f, r * .3f, r * .7f, l * .4f, 8);
            c.glow(false).noTint();
        }
    }
    private static final class Case extends Solid {
        Case(ClientLevel l, Vec3 at, Vec3 v) {
            super(l, at);
            xd = v.x; yd = v.y; zd = v.z; gravity = 1f; lifetime = CASE_TICKS; setSize(.3f, .22f);
            yaw = oYaw = random.nextFloat() * 360; pitch = oPitch = 20;
        }
        @Override public void tick() {
            oYaw = yaw; oPitch = pitch;
            super.tick();
            if (onGround) { pitch = 0; xd *= .85; zd *= .85; yaw += (float) Math.sqrt(xd * xd + zd * zd) * 60; } else { pitch += 23; yaw += 7; }
        }
        @Override void draw(RenderCtx c) {
            c.translate(0, 1.7f, 0);
            SentryModels.m(c, "pipe_yellow", 0xFFC9A25A); SentryModels.tube(c, 2, 0, 0, 0, 1.7f, 1.5f, 13, 8);
            SentryModels.tube(c, 2, 0, 0, -6.3f, 1.95f, .8f, 8); SentryModels.bore(c, 0, 6.5f, 1.2f);
        }
    }
}
