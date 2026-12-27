/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.core.Reg;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

public final class AirDefBlocks {
    private AirDefBlocks() {}

    private static BlockBehaviour.Properties props(float hard) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(hard, 8f).sound(SoundType.METAL).noOcclusion();
    }
    private static DeferredBlock<AirBigBlock> big(String id, AirBigBlock.What w, float hard, int light) {
        return Reg.BLOCKS.register(id, () -> new AirBigBlock(w, props(hard).lightLevel(s -> light).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    }
    public static final DeferredBlock<AirBigBlock> ARRAY = big(AirDef.ARRAY_RADAR, AirBigBlock.What.ARRAY, 4f, 0),
            BATTERY = big(AirDef.BATTERY, AirBigBlock.What.BATTERY, 4f, 0),
            STOLB_RADAR = big(AirDef.STOLB_RADAR, AirBigBlock.What.STOLB_RADAR, 4f, 0),
            STOLB = big(AirDef.STOLB, AirBigBlock.What.STOLB, 4f, 0),
            STATION = big(AirDef.STATION, AirBigBlock.What.STATION, 2f, 7),
            WALL = big(AirDef.WALL, AirBigBlock.What.WALL, 2f, 7),
            CHAIR = big(AirDef.CHAIR, AirBigBlock.What.CHAIR, 1f, 0),
            CABINET = big(AirDef.CABINET, AirBigBlock.What.CABINET, 2f, 3);
    public static final DeferredBlock<AirFillerBlock> FILLER = Reg.BLOCKS.register(AirDef.FILLER,
            () -> new AirFillerBlock(props(2f).noLootTable().dynamicShape().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));

    static {
        Reg.item(AirDef.ARRAY_RADAR, p -> new BlockItem(ARRAY.get(), p.stacksTo(1)), Reg.Tab.DEFENSE);
        Reg.item(AirDef.BATTERY, p -> new BlockItem(BATTERY.get(), p.stacksTo(1)), Reg.Tab.DEFENSE);
        Reg.item(AirDef.STOLB_RADAR, p -> new BlockItem(STOLB_RADAR.get(), p.stacksTo(1)), Reg.Tab.DEFENSE);
        Reg.item(AirDef.STOLB, p -> new BlockItem(STOLB.get(), p.stacksTo(1)), Reg.Tab.DEFENSE);
        Reg.item(AirDef.STATION, p -> new BlockItem(STATION.get(), p), Reg.Tab.DEFENSE);
        Reg.item(AirDef.WALL, p -> new BlockItem(WALL.get(), p), Reg.Tab.DEFENSE);
        Reg.item(AirDef.CHAIR, p -> new BlockItem(CHAIR.get(), p), Reg.Tab.DEFENSE);
        Reg.item(AirDef.CABINET, p -> new BlockItem(CABINET.get(), p), Reg.Tab.DEFENSE);
    }
    public static final DeferredItem<Item> INTERCEPTOR = Reg.item(AirDef.INTERCEPTOR, p -> new Item(p.stacksTo(8)), Reg.Tab.DEFENSE);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AirUnitBE>> UNIT_BE = Reg.BLOCK_ENTITIES.register("airdef_unit",
            () -> BlockEntityType.Builder.of(AirUnitBE::new, ARRAY.get(), BATTERY.get(), STOLB_RADAR.get(), STOLB.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AirPropBE>> PROP_BE = Reg.BLOCK_ENTITIES.register("airdef_prop",
            () -> BlockEntityType.Builder.of(AirPropBE::new, STATION.get(), CHAIR.get(), CABINET.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WallDisplayBE>> WALL_BE = Reg.BLOCK_ENTITIES.register("airdef_wall",
            () -> BlockEntityType.Builder.of(WallDisplayBE::new, WALL.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AirFillerBlock.BE>> FILLER_BE = Reg.BLOCK_ENTITIES.register("airdef_filler",
            () -> BlockEntityType.Builder.of(AirFillerBlock.BE::new, FILLER.get()).build(null));
    public static final DeferredHolder<EntityType<?>, EntityType<InterceptorEntity>> SHOT = Reg.ENTITIES.register("airdef_interceptor",
            () -> EntityType.Builder.<InterceptorEntity>of(InterceptorEntity::new, MobCategory.MISC).sized(0.5f, 0.5f).clientTrackingRange(16).updateInterval(1).fireImmune().noSave().build("airdef_interceptor"));

    static void init(IEventBus modBus) { AirPartsCheck.init(); AirMake.init(); net.indcomplex.economy.AirMakeCheck.init(); }   // loads this class before the registries fill
}
