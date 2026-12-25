/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.oil;

import net.indcomplex.IndComplex;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.machine.MachineType;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.RefineryBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class OilClient {
    private OilClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MachineModels.register(MachineType.PUMPJACK, new PumpjackModel());
            MachineModels.register(MachineType.REFINERY, new RefineryModel());
        });
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Oil.PUMP_BE.get(), OilRenderer::new);
        e.registerBlockEntityRenderer(Oil.REF_BE.get(), OilRenderer::new);
        e.registerBlockEntityRenderer(Oil.TANK_BE.get(), TankRenderer::new);
    }

    /** Smoke from the heater stack, steam over the column, and the flare's flame and soot. Only near the player (the particle engine culls the rest). */
    public static void refineryFx(Level level, RefineryBlockEntity be) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        BlockPos o = be.getBlockPos();
        if (o.distSqr(mc.player.blockPosition()) > 90 * 90) return;
        long t = be.clientTicks;
        boolean on = be.speed > 0.3f;
        var rnd = level.random;
        var f = be.facing();
        // model px -> world: use the shared helper
        if (t % 3 == 0) {
            var fl = net.indcomplex.client.machine.MachineModels.toWorld(o, f, MachineType.REFINERY, 8, 200, 9);
            level.addParticle(ParticleTypes.FLAME, fl.x + (rnd.nextDouble() - 0.5) * 0.3, fl.y, fl.z + (rnd.nextDouble() - 0.5) * 0.3, 0, 0.05, 0);
            if (t % 6 == 0) level.addParticle(ParticleTypes.LARGE_SMOKE, fl.x, fl.y + 0.6, fl.z, (rnd.nextDouble() - 0.5) * 0.02, 0.06, (rnd.nextDouble() - 0.5) * 0.02);
        }
        if (on && t % 5 == 0) {
            var st = net.indcomplex.client.machine.MachineModels.toWorld(o, f, MachineType.REFINERY, 94, 140, 28);
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, st.x, st.y, st.z, 0.0, 0.07, 0.0);
            var cl = net.indcomplex.client.machine.MachineModels.toWorld(o, f, MachineType.REFINERY, 28, 172, 32);
            level.addParticle(ParticleTypes.CLOUD, cl.x, cl.y, cl.z, 0.0, 0.04, 0.0);
        }
    }
}
