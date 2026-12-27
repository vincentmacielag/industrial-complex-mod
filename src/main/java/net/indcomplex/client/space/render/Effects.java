/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.render;

import net.indcomplex.client.space.SceneLayers;
import net.indcomplex.client.space.render.big.BigFx;
import net.indcomplex.client.space.render.big.BigModel;
import net.indcomplex.client.space.render.big.BigPlume;
import net.indcomplex.space.*;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Flames, smoke, dust, flashes and gas jets. All of it is worked out from the flight record and the time, so it looks
 * the same live, late and in a replay. About 200 puffs at the very most.
 */
final class Effects {
    private Effects() {}

    static void draw(SceneLayers.View v) {
        for (Flight f : SpaceScene.flights(v)) {
            MissionProfile p = Profiles.get(f.profile);
            if (p == null) continue;
            double t = SpaceScene.time(v, f);
            if (new Vec3(f.mountPos.getX(), f.mountPos.getY(), f.mountPos.getZ()).distanceTo(v.camera()) > 2 * Draw.GIVE_UP) continue;
            float day = Draw.daylight(v.partial());
            boolean big = net.indcomplex.space.Big.isProfile(f.profile);
            // the ship first: the shared buffers keep block-textured models back until the very end, and a hull drawn over the
            // entry heat wipes it off the tiles (and was itself missing wherever the heat had written depth)
            if (big && BigFx.plasmaPower(f, p, t) > 0.01 && v.buffers() instanceof net.minecraft.client.renderer.MultiBufferSource.BufferSource all)
                all.endBatch(net.minecraft.client.renderer.RenderType.entityCutout(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
            if (big) BigFx.draw((where, size, argb) -> Draw.puff(v, where, size, argb), f, p, t, day);
            for (int i = 0; big && i < p.bodies(f); i++) {
                Pose on = p.poseAt(f, i, t);
                if (!on.visible()) continue;
                SpaceScene.toBody(v, on);
                BigFx.onBody(Draw.flames(v), f, p, i, t);
                BigFx.plasma(Draw.heat(v), f, p, i, t, new org.joml.Matrix4f(v.pose().last().pose()).invertAffine().getTranslation(new org.joml.Vector3f()));
                v.pose().popPose();
            }
            if (t < 0) { venting(v, f, t, day); continue; }
            int bodies = p.bodies(f);
            for (int i = 0; i < bodies; i++) body(v, f, p, i, t, day);
            ground(v, f, p, t, day, false);
            if (!big && !f.padPos.equals(f.mountPos)) ground(v, f, p, t, day, true);
            failure(v, f, p, t, day);
        }
    }

    private static void body(SceneLayers.View v, Flight f, MissionProfile p, int i, double t, float day) {
        Pose at = p.poseAt(f, i, t);
        String model = p.model(f, i);
        boolean cricket = model.equals("cricket");
        if (i == 0 || model.equals("heron_booster") || BigModel.is(model)) trail(v, f, p, i, t, day);
        if (!at.visible()) return;
        Vec3 base = new Vec3(at.x(), at.y(), at.z());
        boolean big = BigModel.is(model);
        if (at.lit() != 0 && big) {
            float thin = clamp((float) ((at.altM() - 8000) / 55000)), power = 1;
            for (int back : new int[] {2, 6, 12, 20, 30}) if (p.poseAt(f, i, t - back).lit() == 0) { power = back / 30f; break; }
            SpaceScene.toBody(v, at);
            BigPlume.draw(Draw.flames(v), BigModel.engines(model), at.lit(), thin, power, (float) (t / 20),
                    at.pitch() % 360 > -60 && at.pitch() % 360 < 60 ? SpaceScene.room(f, at) : 999);
            v.pose().popPose();
            Draw.puff(v, base.add(0, -2.5, 0), (model.equals("argosy_ship") ? 4 : 6) * power * (1 + thin), argb(75 - 45 * thin, 0xFFA868));
        } else if (at.lit() != 0) {
            float thin = clamp((float) ((at.altM() - (cricket ? 0 : 8000)) / (cricket ? 220 : 55000)));
            float power = 1;
            boolean relit = false;
            for (int back : new int[] {2, 6, 12, 20, 30}) {
                if (p.poseAt(f, i, t - back).lit() == 0) { power = back / 30f; relit = back <= 6; break; }
            }
            float[][] engines = VehicleModel.engines(model);
            SpaceScene.toBody(v, at);
            v.pose().translate(0, VehicleModel.engineY(model), 0);
            float vac = cricket ? 0 : clamp((thin - 0.45f) / 0.4f);
            Plume.Quads all = Draw.flames(v);
            if (vac < 1) Plume.draw((xyz, argb, add) -> {
                for (int k = 0; k < 4; k++) argb[k] = (int) ((argb[k] >>> 24) * (1 - vac)) << 24 | argb[k] & 0xFFFFFF;
                all.quad(xyz, argb.clone(), add);
            }, engines, at.lit(), thin, power, (float) (t / 20), at.pitch() % 360 > -60 && at.pitch() % 360 < 60 ? SpaceScene.room(f, at) : 999);
            Plume.vacuum(all, engines, at.lit(), vac, power, (float) (t / 20));
            v.pose().popPose();
            // ignition flash, and a smaller one for every relight
            if (relit && !model.equals("heron_upper")) Draw.puff(v, base.add(0, -0.5, 0), cricket ? 2.5 : 4.5, argb(210 * (1 - power * 3), 0xFFF2C8));
            // the glow of the engines
            if (!model.equals("heron_upper")) Draw.puff(v, base.add(0, -1.2, 0), (cricket ? 2.2 : 3.5) * power * (1 + 2 * thin), argb(70 - 40 * thin, 0xFF9C38));
            // re-entry: the booster fires into its own wind. Only a booster really coming down through the air: the upper
            // stage burns on at 200 km and its place in the picture can sink while it climbs.
            Pose before = p.poseAt(f, i, t - 1);
            if (model.equals("heron_booster") && at.speedMs() > 700 && at.altM() > 15000 && at.altM() < 60000 && at.altM() < before.altM()) {
                SpaceScene.toBody(v, at);
                v.pose().translate(0, VehicleModel.engineY(model), 0);
                Plume.sheath(Draw.flames(v), power, (float) (t / 20));
                v.pose().popPose();
                Draw.puff(v, base.add(0, -1.5, 0), 2.6, argb(150, 0xFFD890));
            }
        } else {
            // cold gas jets while it swings round
            Pose before = p.poseAt(f, i, t - 4);
            if (at.altM() > 1000 && Math.abs(at.pitch() - before.pitch()) > 0.6f) {
                double top = VehicleModel.height(model) - (big ? 7 : 3), yaw = Math.toRadians(-at.yaw()), tilt = Math.toRadians(at.pitch());
                Vec3 up = new Vec3(Math.sin(tilt) * Math.sin(yaw), Math.cos(tilt), Math.sin(tilt) * Math.cos(yaw));
                Vec3 side = new Vec3(Math.cos(yaw), 0, -Math.sin(yaw));
                Vec3 nose = base.add(up.scale(top));
                double burst = (t % 6) / 6.0;
                for (int k = 1; k <= 4; k++) Draw.puff(v, nose.add(side.scale((big ? 2.6 : 1) + k * 0.8 + burst)), 0.35 + k * (big ? 0.35 : 0.22), argb(150 - 28 * k, 0xF4F8FF));
            }
        }
    }

    /** The exhaust left hanging in the air. */
    private static void trail(SceneLayers.View v, Flight f, MissionProfile p, int i, double t, float day) {
        int step = 4, n = 0;
        long first = (long) Math.floor(t / step) * step;
        Vec3[] spot = new Vec3[56];
        double[] wide = new double[56], alpha = new double[56];
        int colour = grey(0xD8D4CE, day);
        for (int k = 55; k >= 0; k--) {
            double born = k == 0 ? t : first - (long) k * step;
            Pose at = born < 0 ? null : p.poseAt(f, i, born);
            float thin = at == null ? 1 : clamp((float) ((at.altM() - 20000) / 40000));
            if (at == null || !at.visible() || at.lit() == 0 || thin >= 1) {
                ribbon(v, spot, wide, alpha, n, colour);
                n = 0;
                continue;
            }
            double age = t - born, away = 3 + Math.min(age, 40) * 0.12;
            double room = SpaceScene.room(f, at);
            double y = room < 8 ? at.y() - Math.min(away, room) : at.y() - away;
            long m = (long) born / step + i * 31L;
            spot[n] = new Vec3(at.x() + (hash(m) - 0.5) * age * 0.012 + age * 0.012, y + age * 0.006, at.z() + (hash(m + 7) - 0.5) * age * 0.012);
            wide[n] = (f.profile.equals(Profiles.HOP) ? 0.8 : net.indcomplex.space.Big.isProfile(f.profile) ? 3.6 : 1.6) + age * 0.028;
            alpha[n] = 120 * (1 - age / 224) * (1 - thin) * Math.min(1, age / 8);
            n++;
        }
        ribbon(v, spot, wide, alpha, n, colour);
    }

    private static void ribbon(SceneLayers.View v, Vec3[] spot, double[] wide, double[] alpha, int n, int colour) {
        if (n < 2) return;
        Plume.Quads q = Draw.flames(v);
        Vec3[] rel = new Vec3[n], side = new Vec3[n];
        int[] mid = new int[n];
        for (int i = 0; i < n; i++) {
            double s = Draw.pull(v, spot[i]);
            rel[i] = spot[i].subtract(v.camera()).scale(s);
            Vec3 along = spot[Math.min(n - 1, i + 1)].subtract(spot[Math.max(0, i - 1)]);
            side[i] = along.cross(rel[i]);
            side[i] = side[i].lengthSqr() < 1e-6 ? Vec3.ZERO : side[i].normalize().scale(wide[i] * s);
            // thins out before it would fill the lens; by the nearest of the two pieces that meet here, not the point alone
            double near = Math.min(distance(v.camera(), spot[Math.max(0, i - 1)], spot[i]), distance(v.camera(), spot[i], spot[Math.min(n - 1, i + 1)]));
            double close = Math.max(0, Math.min(1, (near - wide[i] * 3) / (wide[i] * 6)));
            mid[i] = argb(alpha[i] * close * 0.8, colour);
        }
        double[] across = {-1, -0.5, 0, 0.5, 1}, part = {0, 0.7, 1, 0.7, 0};
        for (int i = 0; i + 1 < n; i++) {
            for (int c = 0; c < 4; c++) {
                Vec3 a = rel[i].add(side[i].scale(across[c])), b = rel[i].add(side[i].scale(across[c + 1]));
                Vec3 d = rel[i + 1].add(side[i + 1].scale(across[c + 1])), e = rel[i + 1].add(side[i + 1].scale(across[c]));
                q.quad(new float[] {(float) a.x, (float) a.y, (float) a.z, (float) b.x, (float) b.y, (float) b.z,
                        (float) d.x, (float) d.y, (float) d.z, (float) e.x, (float) e.y, (float) e.z},
                        new int[] {fade(mid[i], part[c]), fade(mid[i], part[c + 1]), fade(mid[i + 1], part[c + 1]), fade(mid[i + 1], part[c])}, false);
            }
            if (spot[i].distanceTo(spot[i + 1]) < wide[i] * 1.2) Draw.puff(v, spot[i], wide[i] * 1.15, fade(mid[i], 0.35));
        }
    }

    private static double distance(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double k = ab.lengthSqr() < 1e-9 ? 0 : Math.max(0, Math.min(1, p.subtract(a).dot(ab) / ab.lengthSqr()));
        return p.distanceTo(a.add(ab.scale(k)));
    }

    private static int fade(int argb, double k) { return (int) ((argb >>> 24) * k) << 24 | argb & 0xFFFFFF; }

    private static final Map<String, double[]> SPANS = new HashMap<>();

    /** Newest and oldest moment before "now" (a quarter second step) when a flame was close to this spot; {-1,-1} if not lately. */
    private static double[] span(Flight f, MissionProfile p, double gx, double gy, double gz, long now, boolean pad) {
        if (SPANS.size() > 64) SPANS.clear();
        return SPANS.computeIfAbsent(f.id + " " + pad + " " + now, key -> {
            double newest = -1, oldest = -1;
            for (long b = now; b >= Math.max(0, now - 500); b -= 5) {
                boolean close = false;
                for (int i = 0; i < p.bodies(f) && !close; i++) {
                    Pose q = p.poseAt(f, i, b);
                    close = q.visible() && q.lit() != 0 && Math.hypot(q.x() - gx, q.z() - gz) < 9 && q.y() - gy < 22;
                }
                if (close) { if (newest < 0) newest = b; oldest = b; } else if (newest >= 0) break;
            }
            return new double[] {newest, oldest};
        });
    }

    /** The cloud that rolls out over the mount or the pad, and hangs for 15 seconds after the flame has left. */
    private static void ground(SceneLayers.View v, Flight f, MissionProfile p, double t, float day, boolean pad) {
        var at = pad ? f.padPos : f.mountPos;
        double gx = at.getX() + 0.5, gz = at.getZ() + 0.5, gy = pad ? net.indcomplex.space.flight.HopperProfile.padY(f) : at.getY() + 0.5;
        double[] span = span(f, p, gx, gy, gz, (long) (t / 5) * 5, pad);
        double newest = span[0], oldest = span[1];
        if (newest < 0 || t - newest > 300) return;
        double since = t - oldest;
        float fade = (float) Math.min(1, 1 - (t - newest) / 300);
        boolean small = f.profile.equals(Profiles.HOP);
        boolean active = t - newest < 14;
        int count = small ? 60 : 160;                    // rich overlapping water-deluge steam & smoke billows off the flame deflector
        for (int k = 0; k < count; k++) {
            double a = hash(k) * Math.PI * 2, speed = 0.55 + hash(k + 100) * 1.1;
            double wave = (since * 0.022 + hash(k + 200)) % 1.0;
            if (since < 40 && wave > since / 40) continue;
            double out = 2.0 + Math.sqrt(wave) * speed * (small ? 10 : 19);
            // the mount sends it blasting out of the front and back of the flame trench
            double sx = Math.cos(a), sz = Math.sin(a) * (pad ? 1 : 1.9);
            Vec3 where = new Vec3(gx + sx * out, gy + 0.4 + wave * wave * (small ? 3.5 : 8.5) * hash(k + 300), gz + sz * out);
            int baseCol = pad ? grey(0xBDB3A2, day) : grey(0xEFECE8, day);       // dust on landing, bright deluge steam at the mount
            // warm golden-orange under-lit fire glow inside the trench mouth while the engines are actively firing
            int colour = (!pad && active && wave < 0.28) ? VehicleModel.mix(0xFFAA44, baseCol, (float) (wave / 0.28)) : baseCol;
            Draw.puff(v, where, (small ? 1.4 : 2.8) + wave * (small ? 3.4 : 6.4), argb(100 * fade * (1 - wave) + 12 * fade, colour));
        }
    }

    /** Tank and vehicle vents while it is being filled. */
    private static void venting(SceneLayers.View v, Flight f, double t, float day) {
        double x = f.mountPos.getX() + 0.5, y = f.mountPos.getY() + 5, z = f.mountPos.getZ() + 0.5;
        boolean big = net.indcomplex.space.Big.isProfile(f.profile);
        double top = big ? 38 : f.profile.equals(Profiles.HOP) ? 5.5 : 20, r = big ? 2.6 : f.profile.equals(Profiles.HOP) ? 0.9 : 1.2;
        for (int k = 0; k < 10; k++) {
            double life = ((t + 4000) * 0.03 + hash(k)) % 1.0;
            Vec3 where = new Vec3(x + r + life * 2.6, y + top - life * life * 3 + hash(k + 5), z + (hash(k + 9) - 0.5) * life * 2);
            Draw.puff(v, where, 0.25 + life * 1.1, argb(120 * (1 - life), grey(0xF2F6FA, day)));
        }
    }

    /** A lost booster or a broken stack: a fireball and smoke. Only a picture; nothing in the world is touched. */
    private static void failure(SceneLayers.View v, Flight f, MissionProfile p, double t, float day) {
        for (MissionProfile.Event e : p.events(f)) {
            if (!e.name().equals("booster_lost") && !e.name().equals("ascent_fail") && !e.name().equals("ship_lost")) continue;
            double age = t - e.tick();
            if (age < 0 || age > 300) continue;
            Pose at = p.poseAt(f, 0, e.tick() - 1);
            for (int i = 1; i < p.bodies(f) && e.name().equals("booster_lost"); i++)
                if (p.model(f, i).equals("heron_booster") || p.model(f, i).equals("anvil_booster")) at = p.poseAt(f, i, e.tick() - 1);
            Vec3 c = new Vec3(at.x(), at.y() + 2, at.z());
            for (int k = 0; k < 26; k++) {
                Vec3 dir = new Vec3(hash(k) - 0.5, hash(k + 40) - 0.2, hash(k + 80) - 0.5).normalize();
                double out = Math.sqrt(Math.min(1, age / 30)) * (3 + 9 * hash(k + 120)) * (net.indcomplex.space.Big.isProfile(f.profile) ? 2.2 : 1);
                Vec3 where = c.add(dir.scale(out)).add(0, age * 0.04 * hash(k + 160), 0);
                if (age < 60) Draw.puff(v, where, (net.indcomplex.space.Big.isProfile(f.profile) ? 5 : 2) + age * 0.06, argb(230 * (1 - age / 60), k % 3 == 0 ? 0xFFE080 : 0xFF6A10));
                Draw.puff(v, where.add(0, 1, 0), 1.5 + age * 0.025, argb(150 * Math.min(1, age / 20) * (1 - age / 300), grey(0x4A4540, day)));
            }
        }
    }

    private static int argb(double a, int rgb) { return (int) Math.max(0, Math.min(255, a)) << 24 | rgb; }
    private static int grey(int rgb, float day) { return VehicleModel.mix(0, rgb, day); }
    private static float clamp(float x) { return Math.max(0, Math.min(1, x)); }
    /** A steady "random" number 0..1 for n. */
    private static double hash(long n) {
        long h = n * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h >>> 11) * 0x1.0p-53;
    }
    private static double jitter(int k, double t) { return (hash(k + (long) t) - 0.5) * 1.5; }
}
