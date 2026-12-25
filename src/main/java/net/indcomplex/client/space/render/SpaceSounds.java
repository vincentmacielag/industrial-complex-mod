/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.render;

import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.core.ModSounds;
import net.indcomplex.space.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Countdown tones, the roar, clamps, touchdown and sonic booms. Sound takes its time: what you hear left the rocket
 * distance / 343 seconds ago (1 block = 1 m).
 */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT)
public final class SpaceSounds {
    private SpaceSounds() {}
    private static final double BLOCKS_PER_TICK = 343.0 / 20, FAR = 640;

    private static final class Ear {
        double[] last = new double[8];
        SoundInstance[] roar = new SoundInstance[8];
        int[] roared = new int[8];
        boolean[] boomed = new boolean[8];
        Ear() { java.util.Arrays.fill(last, Double.NaN); }
    }
    private static final Map<UUID, Ear> EARS = new HashMap<>();
    private static int clock, boomAgain = -1;
    private static Vec3 boomAt;
    private static float boomVolume;
    private static float shake;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        shake = 0;
        if (mc.level == null) { EARS.clear(); return; }
        if (mc.isPaused() || !Draw.on()) return;
        clock++;
        if (boomAgain >= 0 && clock >= boomAgain) { play(ModSounds.EXPLOSION_BIG.get(), boomVolume, 1.6f, boomAt); boomAgain = -1; }
        if (mc.level.dimension() != Level.OVERWORLD || mc.player == null) return;
        Vec3 ears = mc.gameRenderer.getMainCamera().getPosition();
        EARS.entrySet().removeIf(en -> {
            if (SpaceClient.FLIGHTS.containsKey(en.getKey())) return false;
            for (SoundInstance s : en.getValue().roar) if (s != null) mc.getSoundManager().stop(s);
            return true;
        });
        for (Flight f : SpaceClient.FLIGHTS.values()) {
            double t = SpaceClient.time(f, 0);
            hear(f, t, ears);
            MissionProfile p = Profiles.get(f.profile);
            if (p == null) continue;
            for (int i = 0; i < p.bodies(f); i++) {
                Pose at = p.poseAt(f, i, t);
                if (!at.visible() || at.lit() == 0) continue;
                double d = ears.distanceTo(new Vec3(at.x(), at.y(), at.z()));
                if (d < 64) shake = Math.max(shake, (float) (1 - d / 64) * (f.profile.equals(Profiles.HOP) ? 0.6f : 1.2f));
                if (net.indcomplex.space.Big.isProfile(f.profile) && d < 160) shake = Math.max(shake, (float) (1 - d / 160) * 2.2f);
            }
        }
    }

    private static void hear(Flight f, double t, Vec3 ears) {
        MissionProfile p = Profiles.get(f.profile);
        if (p == null) return;
        Ear ear = EARS.computeIfAbsent(f.id, k -> new Ear());
        Vec3 mount = f.mountPos.getCenter();
        double toMount = ears.distanceTo(mount);
        for (int i = 0; i < Math.min(8, p.bodies(f)); i++) {
            Pose now = p.poseAt(f, i, t);
            Vec3 where = new Vec3(now.x(), now.y(), now.z());
            double d = now.visible() ? ears.distanceTo(where) : toMount;
            double heard = t - d / BLOCKS_PER_TICK, before = ear.last[i];
            ear.last[i] = heard;
            if (Double.isNaN(before) || heard <= before || heard - before > 40) continue;    // joined late or jumped
            Pose then = p.poseAt(f, i, heard), prior = p.poseAt(f, i, heard - 2);
            boolean big = net.indcomplex.space.Big.isProfile(f.profile);
            float near = (float) Math.max(0, 1 - d / (big ? 1400 : FAR));
            boolean cricket = p.model(f, i).equals("cricket");
            // the roar
            boolean burning = then.visible() && then.lit() != 0 && near > 0;
            if (burning && (ear.roar[i] == null || clock - ear.roared[i] >= 140)) {
                float volume = Math.min(1, near * (0.55f + 0.06f * Long.bitCount(then.lit())));
                ear.roar[i] = play(ModSounds.ROCKET_LAUNCH.get(), volume, cricket ? 1.3f : big ? 0.62f : 0.85f, where);
                ear.roared[i] = clock;
            } else if (!burning && ear.roar[i] != null) {
                Minecraft.getInstance().getSoundManager().stop(ear.roar[i]);
                ear.roar[i] = null;
            }
            // sonic boom: a falling booster drops through the speed of sound close to the ground
            Pose earlier = p.poseAt(f, i, heard - 1);
            if (!ear.boomed[i] && !cricket && then.y() < earlier.y() && then.altM() < 20000 && then.speedMs() < 343 && prior.speedMs() >= 343) {
                ear.boomed[i] = true;
                boomVolume = (float) Math.max(0.25, 1 - d / 2000);
                boomAt = where;
                boomAgain = clock + 6;
                play(ModSounds.EXPLOSION_BIG.get(), boomVolume, 1.6f, where);
                if (big) { play(big("big_boom"), boomVolume, 1, where); boomAgain = -1; }
            }
            if (i != 0) continue;
            // countdown tones, clamps, touchdown, failure
            if (toMount < 96) {
                int left = (int) Math.ceil(-heard / 20), was = (int) Math.ceil(-before / 20);
                if (was > left && left >= 0 && was <= 10) play(SoundEvents.NOTE_BLOCK_PLING.value(), 0.6f, left == 0 ? 2f : 1f, mount);
                if (was > left && left > 0) play(SoundEvents.FIRE_EXTINGUISH, 0.12f, 0.6f, mount);        // tanks venting
            }
            if (before < 0 && heard >= 0 && toMount < 96) play(SoundEvents.BUCKET_EMPTY, (float) (1 - toMount / 96), 0.6f, mount);  // water deluge
            if (before < -190 && heard >= -190) for (SiteRec r : SpaceClient.PIECES.values()) {          // the dish starts to move
                if (!r.piece().equals("tracking_dish") || !r.owner().equals(f.owner)) continue;
                Vec3 dish = r.pos().getCenter();
                if (ears.distanceTo(dish) < 32) play(SoundEvents.PISTON_EXTEND, (float) (0.4 * (1 - ears.distanceTo(dish) / 32)), 0.5f, dish);
            }
            if (before < 10 && heard >= 10 && toMount < 128) play(SoundEvents.ANVIL_LAND, (float) (1 - toMount / 128), 0.5f, mount);
            for (MissionProfile.Event ev : p.events(f)) {
                if (before >= ev.tick() || heard < ev.tick()) continue;
                Pose a = p.poseAt(f, 0, ev.tick());
                Vec3 spot = a.visible() ? new Vec3(a.x(), a.y(), a.z()) : f.padPos.getCenter();
                if (ev.name().equals("touchdown")) play(SoundEvents.ANVIL_LAND, near * 0.6f, 0.6f, spot);
                if (big) {
                    if (ev.name().equals(net.indcomplex.space.Big.CATCH)) play(big("big_catch"), Math.max(0.3f, near), 1, spot);
                    if (ev.name().equals(net.indcomplex.space.Big.ARMS_CLOSE) || ev.name().equals(net.indcomplex.space.Big.ARMS_OPEN))
                        play(big("big_arms"), near * 0.7f, 0.9f, f.padPos.getCenter().add(0, 70, 0).distanceTo(ears) < d ? f.padPos.getCenter().add(0, 70, 0) : mount);
                    if (ev.name().equals(net.indcomplex.space.Big.ENTRY)) play(big("big_plasma"), 0.5f, 1, spot);
                    if (ev.name().equals("ignition") && toMount < 320 && net.indcomplex.space.Big.ASCENT.equals(f.profile))
                        play(big("big_deluge"), (float) (1 - toMount / 320), 1, mount);
                    if (ev.name().equals(net.indcomplex.space.Big.HOT_STAGING)) play(ModSounds.EXPLOSION_BIG.get(), near * 0.5f, 1.3f, spot);
                    if (ev.name().equals(net.indcomplex.space.Big.SHIP_LOST)) play(ModSounds.EXPLOSION_BIG.get(), Math.max(0.2f, near), 0.7f, spot);
                }
                if (ev.name().equals("booster_lost") || ev.name().equals("ascent_fail")) play(ModSounds.EXPLOSION_BIG.get(), Math.max(0.2f, near), 0.8f, spot);
            }
        }
    }

    private static SoundEvent big(String name) { return SoundEvent.createVariableRangeEvent(net.indcomplex.core.Reg.id(name)); }

    /** The volume is already worked out from the distance; the position only steers left and right. */
    private static SoundInstance play(SoundEvent s, float volume, float pitch, Vec3 at) {
        if (volume <= 0.01f || at == null) return null;
        SoundInstance in = new SimpleSoundInstance(s.getLocation(), SoundSource.BLOCKS, volume, pitch, SoundInstance.createUnseededRandom(),
                false, 0, SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false);
        Minecraft.getInstance().getSoundManager().play(in);
        return in;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (shake <= 0) return;
        double t = (clock + e.getPartialTick()) * 1.0;
        e.setRoll(e.getRoll() + (float) (Math.sin(t * 2.9) * 0.45) * shake);
        e.setPitch(e.getPitch() + (float) (Math.sin(t * 3.7) * 0.35) * shake);
    }
}
