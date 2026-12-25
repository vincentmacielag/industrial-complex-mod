/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.rail;

import net.indcomplex.IndComplex;
import net.indcomplex.rail.Rail;
import net.indcomplex.rail.RailSide;
import net.indcomplex.rail.TrainEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Set;
import java.util.WeakHashMap;

public final class RailClient {
    private RailClient() {}

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(Rail.TRAIN.get(), TrainRenderer::new);
            e.registerEntityRenderer(Rail.BANDIT.get(), BanditRenderer::new);
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT)
    public static final class Events {
        static final Set<TrainEntity> WITH_SOUND = java.util.Collections.newSetFromMap(new WeakHashMap<>());
        @SubscribeEvent public static void tick(EntityTickEvent.Post e) {
            if (e.getEntity() instanceof TrainEntity t && t.level().isClientSide && WITH_SOUND.add(t)) Minecraft.getInstance().getSoundManager().play(new EngineSound(t));
        }
    }

    /** low diesel rumble that follows the nearest loco end of the consist; louder with speed */
    static final class EngineSound extends AbstractTickableSoundInstance {
        final TrainEntity t;
        EngineSound(TrainEntity t) { super(Rail.ENGINE.get(), SoundSource.NEUTRAL, RandomSource.create()); this.t = t; this.looping = true; this.delay = 0; this.volume = 0.5f; this.relative = false; this.attenuation = Attenuation.LINEAR; this.x = t.getX(); this.y = t.getY(); this.z = t.getZ(); }
        @Override public void tick() {
            if (t.isRemoved() || t.track == null) { stop(); return; }
            var p = Minecraft.getInstance().player;
            // follow the closer end of the train so the sound passes by
            double bx = t.getX(), by = t.getY(), bz = t.getZ(), bd = 1e18;
            if (p != null && t.pose.length > 0) for (var c : t.pose) { double d = (c.x - p.getX()) * (c.x - p.getX()) + (c.z - p.getZ()) * (c.z - p.getZ()); if (d < bd && (c.type.startsWith("LOCO"))) { bd = d; bx = c.x; by = c.y; bz = c.z; } }
            this.x = bx; this.y = by + 2; this.z = bz;
            float v = (float) Math.min(1.0, Math.abs(t.cv) / 24.0);
            this.volume = (t.flags() & 1) != 0 ? 0f : 0.6f + v * 0.9f;
            this.pitch = 0.7f + v * 0.5f;
        }
    }
}
