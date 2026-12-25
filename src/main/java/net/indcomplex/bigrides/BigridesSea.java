/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Contracts;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

/** The submarine, the wrecks and what comes out of them. */
public final class BigridesSea {
    private BigridesSea() {}

    public static final DeferredHolder<net.minecraft.sounds.SoundEvent, net.minecraft.sounds.SoundEvent> SUB_SOUND = Reg.sound("submarine_motor");
    public static final DeferredHolder<EntityType<?>, EntityType<SubEntity>> SUB = Reg.ENTITIES.register("salvage_submarine",
            () -> EntityType.Builder.<SubEntity>of(SubEntity::new, MobCategory.MISC).sized(2.4f, 2.0f).clientTrackingRange(16)
                    .updateInterval(2).fireImmune().build("salvage_submarine"));
    public static final DeferredHolder<EntityType<?>, EntityType<WreckEntity>> WRECK = Reg.ENTITIES.register("sea_wreck",
            () -> EntityType.Builder.<WreckEntity>of(WreckEntity::new, MobCategory.MISC).sized(4f, 2f).clientTrackingRange(10)
                    .updateInterval(40).noSave().noSummon().build("sea_wreck"));
    public static final DeferredItem<SubItem> SUB_ITEM = Reg.item("salvage_submarine", p -> new SubItem(SUB, p), Reg.Tab.MACHINES);
    public static final DeferredItem<Item> CRATE = Reg.item("salvage_crate", p -> new Item(p), Reg.Tab.PARTS);
    public static final DeferredBlock<SextantBlock> SEXTANT = Reg.BLOCKS.register("brass_sextant",
            () -> new SextantBlock(BlockBehaviour.Properties.of().strength(0.5f).noOcclusion().sound(SoundType.METAL)));
    public static final DeferredItem<BlockItem> SEXTANT_ITEM = Reg.item("brass_sextant", p -> new BlockItem(SEXTANT.get(), p), Reg.Tab.MACHINES);

    public static final int CRATE_PRICE = 150, SEXTANT_PRICE = 400;

    static void init() {
        Shops.price("indcomplex:salvage_crate", CRATE_PRICE, "Salvage");
        Shops.price("indcomplex:brass_sextant", SEXTANT_PRICE, "Salvage");
        Contracts.addPool("salvage_crate", 6, 16, Bigrides.BUYER, 1, -1);
        NeoForge.EVENT_BUS.addListener(Wrecks::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { Wrecks.forget(); LocoDrive.forget(); });
    }
}
