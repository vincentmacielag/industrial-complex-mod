/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.power;

import net.indcomplex.IndComplex;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.client.machine.MultiblockRenderer;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.power.Power;
import net.indcomplex.power.PowerNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PowerClient {
    private PowerClient() {}
    static PowerScreen app;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MachineModels.register(MachineType.GEN_PORTABLE, new GenModels.Portable());
            MachineModels.register(MachineType.GEN_DIESEL, new GenModels.Diesel());
            MachineModels.register(MachineType.GEN_SOLAR, new GenModels.Solar());
            MachineModels.register(MachineType.GEN_WIND, new GenModels.Wind());
            MachineModels.register(MachineType.GEN_STEAM, new GenModels.Steam());
            MachineModels.register(MachineType.GEN_GAS, new GenModels.Gas());
            TabletApps.add(40, "power", "Town power", 0xFFF59E0B, () -> new ItemStack(Power.LIGHT_ITEMS.get(2).get()), PowerClient::openApp, () -> 0);
        });
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Power.GEN_BE.get(), GenRenderer::new);
    }

    static void openApp() {
        app = new PowerScreen();
        Minecraft.getInstance().setScreen(app);
        PacketDistributor.sendToServer(new PowerNet.Act("town_refresh", new CompoundTag()));
    }

    public static void snapshot(String kind, CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        net.indcomplex.IndComplex.LOG.info("power: client got {}", kind);
        switch (kind) {
            case "gen_open" -> {
                RangeOverlay.show(net.minecraft.core.BlockPos.of(t.getLong("pos")), t.getInt("range"), t.getBoolean("on"));
                mc.setScreen(new GenScreen(t));
            }
            case "gen" -> {
                if (mc.screen instanceof GenScreen gs) gs.apply(t);
                RangeOverlay.update(net.minecraft.core.BlockPos.of(t.getLong("pos")), t.getBoolean("on"));
            }
            case "town" -> { if (mc.screen instanceof PowerScreen ps) ps.apply(t); }
            default -> {}
        }
    }

    /** Wind turbine blades reach far outside the 1x1 footprint. */
    static final class GenRenderer extends MultiblockRenderer<MultiblockBlockEntity> {
        GenRenderer(BlockEntityRendererProvider.Context c) { super(c); }
        @Override public AABB getRenderBoundingBox(MultiblockBlockEntity be) {
            AABB b = super.getRenderBoundingBox(be);
            return be.machineType() == MachineType.GEN_WIND ? b.inflate(6, 0, 6).expandTowards(0, 2, 0) : b.expandTowards(0, 2, 0);
        }
        @Override public int getViewDistance() { return 128; }
    }
}
