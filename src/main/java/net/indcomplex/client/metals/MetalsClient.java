/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.metals;

import net.indcomplex.IndComplex;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.client.machine.MultiblockRenderer;
import net.indcomplex.machine.MachineType;
import net.indcomplex.metals.Metals;
import net.indcomplex.metals.SmelterBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MetalsClient {
    private MetalsClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MachineModels.register(MachineType.CRUCIBLE, new SmelterModels.Crucible());
            MachineModels.register(MachineType.ARC_FURNACE, new SmelterModels.Arc());
            MachineModels.register(MachineType.VACUUM_FURNACE, new SmelterModels.Vacuum());
        });
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Metals.SMELTER_BE.get(), MultiblockRenderer::new);
    }

    @SubscribeEvent
    public static void screens(RegisterMenuScreensEvent e) { e.register(Metals.MENU.get(), SmelterScreen::new); }

    /** Smoke from the stack / roof and sparks at the electrodes. Only near the player. */
    public static void fx(Level level, SmelterBlockEntity be) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !be.running) return;
        BlockPos o = be.getBlockPos();
        if (o.distSqr(mc.player.blockPosition()) > 48 * 48) return;
        long t = be.clientTicks;
        var rnd = level.random;
        MachineType mt = be.machineType();
        var f = be.facing();
        if (mt == MachineType.CRUCIBLE) {
            if (t % 4 == 0) { var p = MachineModels.toWorld(o, f, mt, 26, 48, 6); level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.x, p.y, p.z, 0, 0.06, 0); }
            if (t % 7 == 0) { var p = MachineModels.toWorld(o, f, mt, 16, 34, 16); level.addParticle(ParticleTypes.FLAME, p.x + (rnd.nextDouble() - .5) * .5, p.y, p.z + (rnd.nextDouble() - .5) * .5, 0, 0.03, 0); }
        } else if (mt == MachineType.ARC_FURNACE) {
            if (t % 3 == 0) { var p = MachineModels.toWorld(o, f, mt, 24 + (rnd.nextInt(3) - 1) * 9, 36, 22); level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, (rnd.nextDouble() - .5) * .2, 0.12, (rnd.nextDouble() - .5) * .2); }
            if (t % 5 == 0) { var p = MachineModels.toWorld(o, f, mt, 24, 44, 22); level.addParticle(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 0, 0.07, 0); }
        } else {
            if (t % 8 == 0) { var p = MachineModels.toWorld(o, f, mt, 56, 30, 12); level.addParticle(ParticleTypes.WHITE_SMOKE, p.x, p.y, p.z, 0, 0.04, 0); }
        }
    }
}
