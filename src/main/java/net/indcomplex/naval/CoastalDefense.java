/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.Reg;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/**
 * High-tier coastal anti-ship missile launchers (Western LRASM/JASSM & Eastern equivalent)
 * and Heavy Phased-Array Naval Radar with 250-block maritime target datalink.
 */
public final class CoastalDefense {
    private CoastalDefense() {}

    public static final long WEST_ASM_PRICE = 680_000L;
    public static final long EAST_ASM_PRICE = 490_000L;
    public static final long HEAVY_RADAR_PRICE = 540_000L;

    public static DeferredBlock<CoastalAsmBlock> COASTAL_ASM_LAUNCHER;
    public static DeferredBlock<CoastalAsmBlock> COASTAL_ASM_LAUNCHER_E;
    public static DeferredBlock<HeavyNavalRadarBlock> HEAVY_NAVAL_RADAR;
    public static DeferredBlock<CoastalDefPart> COASTAL_DEF_PART;

    public static DeferredItem<BlockItem> COASTAL_ASM_ITEM;
    public static DeferredItem<BlockItem> COASTAL_ASM_E_ITEM;
    public static DeferredItem<BlockItem> HEAVY_RADAR_ITEM;

    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<CoastalAsmBE>> COASTAL_ASM_BE;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<HeavyNavalRadarBE>> HEAVY_RADAR_BE;

    public static void init(IEventBus modBus) {
        COASTAL_ASM_LAUNCHER = Reg.BLOCKS.register("coastal_asm_launcher",
                () -> new CoastalAsmBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(6f, 24f).sound(SoundType.METAL).noOcclusion(), false));
        COASTAL_ASM_LAUNCHER_E = Reg.BLOCKS.register("coastal_asm_launcher_e",
                () -> new CoastalAsmBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(6f, 24f).sound(SoundType.METAL).noOcclusion(), true));
        HEAVY_NAVAL_RADAR = Reg.BLOCKS.register("heavy_naval_radar",
                () -> new HeavyNavalRadarBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(6f, 24f).sound(SoundType.METAL).noOcclusion()));
        COASTAL_DEF_PART = Reg.BLOCKS.register("coastal_def_part",
                () -> new CoastalDefPart(BlockBehaviour.Properties.of().strength(6f, 24f).sound(SoundType.METAL).noOcclusion()));

        COASTAL_ASM_BE = Reg.BLOCK_ENTITIES.register("coastal_asm_launcher",
                () -> BlockEntityType.Builder.of(CoastalAsmBE::new, COASTAL_ASM_LAUNCHER.get(), COASTAL_ASM_LAUNCHER_E.get()).build(null));
        HEAVY_RADAR_BE = Reg.BLOCK_ENTITIES.register("heavy_naval_radar",
                () -> BlockEntityType.Builder.of(HeavyNavalRadarBE::new, HEAVY_NAVAL_RADAR.get()).build(null));

        COASTAL_ASM_ITEM = Reg.item("coastal_asm_launcher",
                p -> new TipBlockItem(COASTAL_ASM_LAUNCHER.get(), p.stacksTo(1), List.of(
                        Component.literal("Western LRASM / JASSM Coastal Anti-Ship Battery").withStyle(ChatFormatting.AQUA),
                        Component.literal("Range: 380m standalone | 520m OTH with Heavy Naval Radar").withStyle(ChatFormatting.GREEN),
                        Component.literal("Stealth missiles (fast, hard to intercept). Magazine: 8 Anti-Ship Missiles.").withStyle(ChatFormatting.GRAY),
                        Component.literal("Place at player shipyards, naval ports, or military bases.").withStyle(ChatFormatting.DARK_GRAY))),
                Reg.Tab.DEFENSE);

        COASTAL_ASM_E_ITEM = Reg.item("coastal_asm_launcher_e",
                p -> new TipBlockItem(COASTAL_ASM_LAUNCHER_E.get(), p.stacksTo(1), List.of(
                        Component.literal("Eastern Coastal Anti-Ship Missile Launcher").withStyle(ChatFormatting.GOLD),
                        Component.literal("Range: 290m standalone | 400m with Heavy Naval Radar").withStyle(ChatFormatting.YELLOW),
                        Component.literal("Heavier warhead hit, slower & easier to intercept. Magazine: 6.").withStyle(ChatFormatting.GRAY),
                        Component.literal("Place at player shipyards, naval ports, or military bases.").withStyle(ChatFormatting.DARK_GRAY))),
                Reg.Tab.DEFENSE);

        HEAVY_RADAR_ITEM = Reg.item("heavy_naval_radar",
                p -> new TipBlockItem(HEAVY_NAVAL_RADAR.get(), p.stacksTo(1), List.of(
                        Component.literal("Heavy Phased-Array Maritime & Sea-Skimming Radar").withStyle(ChatFormatting.AQUA),
                        Component.literal("Detection: 520m maritime/sea-skimming | Datalink: 250m").withStyle(ChatFormatting.GREEN),
                        Component.literal("Auto-links to friendly Coastal ASM Launchers, Shore Batteries & Warships.").withStyle(ChatFormatting.GRAY),
                        Component.literal("Place at player shipyards, naval ports, or military bases.").withStyle(ChatFormatting.DARK_GRAY))),
                Reg.Tab.DEFENSE);

        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> HeavyNavalRadarBE.clearAll());
    }

    private static final class TipBlockItem extends BlockItem {
        private final List<Component> tips;
        TipBlockItem(Block b, Properties p, List<Component> tips) { super(b, p); this.tips = tips; }
        @Override public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> out, TooltipFlag flag) {
            super.appendHoverText(stack, ctx, out, flag);
            out.addAll(tips);
        }
    }
}
