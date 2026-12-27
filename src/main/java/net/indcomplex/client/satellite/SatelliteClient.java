/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.satellite;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.defense.DefItems;
import net.indcomplex.machine.MachineType;
import net.indcomplex.satellite.SatelliteBlock;
import net.indcomplex.satellite.SatelliteBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** Draws satellites that stand in the world, and the same model in hand, on the ground and in slots. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SatelliteClient {
    private SatelliteClient() {}
    private static BlockEntityWithoutLevelRenderer held;

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(DefItems.SATELLITE_BE.get(), c -> new Standing());
        MachineModels.register(MachineType.SATELLITE_STATION, new SatelliteStationModel());
    }

    @SubscribeEvent
    public static void items(RegisterClientExtensionsEvent e) {
        e.registerItem(new IClientItemExtensions() {
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (held == null) held = new Held();
                return held;
            }
        }, DefItems.COMMS_SAT.get(), DefItems.GPS_SAT.get(), DefItems.RECON_SAT.get());
    }

    private static final class Standing implements BlockEntityRenderer<SatelliteBlockEntity> {
        @Override public void render(SatelliteBlockEntity be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
            var st = be.getBlockState();
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-st.getValue(SatelliteBlock.FACING).toYRot()));
            int up = be.getLevel() == null ? light : LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above());
            SatelliteModels.draw(new RenderCtx(pose, buf, Math.max(light, up)), BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath(), 5, 0, true);
            pose.popPose();
        }
        @Override public AABB getRenderBoundingBox(SatelliteBlockEntity be) { return new AABB(be.getBlockPos()).expandTowards(0, 1, 0).inflate(0.3); }
    }

    private static final class Held extends BlockEntityWithoutLevelRenderer {
        Held() { super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels()); }
        @Override public void renderByItem(ItemStack s, ItemDisplayContext c, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            SatelliteModels.draw(new RenderCtx(pose, buf, light), BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(), 5, 0, true);
            pose.popPose();
        }
    }
}
