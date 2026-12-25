/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class StaffBlocks {
    private StaffBlocks() {}

    /** A fixture of the refinery: the builders put it on areas.desk of the plan (facing south at rot 0). No item, cannot be broken. */
    /** a hinged steel personnel door: opens by hand and by redstone like a wooden one */
    public static final DeferredBlock<net.minecraft.world.level.block.DoorBlock> STEEL_DOOR = Reg.BLOCKS.register("steel_door",
            () -> new net.minecraft.world.level.block.DoorBlock(net.minecraft.world.level.block.state.properties.BlockSetType.COPPER,
                    net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().strength(3f, 6f).noOcclusion()
                            .sound(net.minecraft.world.level.block.SoundType.METAL).pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    static {
        Reg.item("steel_door", pr -> new net.minecraft.world.item.DoubleHighBlockItem(STEEL_DOOR.get(), pr), Reg.Tab.ECONOMY);
    }
    public static final DeferredBlock<OilDeskBlock> DESK = Reg.BLOCKS.register("oil_desk",
            () -> new OilDeskBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).noOcclusion().noLootTable()));

    public static final DeferredHolder<EntityType<?>, EntityType<OilWorker>> WORKER = Reg.ENTITIES.register("oil_worker",
            () -> EntityType.Builder.<OilWorker>of(OilWorker::new, MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f)
                    .clientTrackingRange(10).updateInterval(3).noSave().noSummon().build("oil_worker"));

    @SubscribeEvent
    static void attributes(EntityAttributeCreationEvent e) { e.put(WORKER.get(), IndustrialNpc.attributes().build()); }

    @SubscribeEvent
    static void payloads(RegisterPayloadHandlersEvent e) { DeskNet.register(e); }
}
