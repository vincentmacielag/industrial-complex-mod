/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.core;

import net.indcomplex.IndComplex;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.core.component.DataComponentType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;

/** Shared registers. Every module registers through these so one call wires everything. */
public final class Reg {
    private Reg() {}
    public static final String MODID = IndComplex.MODID;

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);
    public static final DeferredRegister<ArmorMaterial> ARMOR_MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, MODID);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);
    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(MODID);
    public static final DeferredRegister<net.minecraft.world.level.levelgen.structure.StructureType<?>> STRUCTURE_TYPES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, MODID);
    public static final DeferredRegister<net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType> STRUCTURE_PIECES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, MODID);

    /** Creative tab groups. Items are listed in registration order inside each tab. */
    public enum Tab { MATERIALS, GEAR, MACHINES, PARTS, DEFENSE, ECONOMY }
    private static final Map<Tab, List<Supplier<? extends Item>>> TAB_ITEMS = new EnumMap<>(Tab.class);

    public static <I extends Item> DeferredItem<I> item(String name, Function<Item.Properties, I> factory, Item.Properties props, Tab tab) {
        DeferredItem<I> it = ITEMS.registerItem(name, factory, props);
        if (tab != null) TAB_ITEMS.computeIfAbsent(tab, t -> new ArrayList<>()).add(it);   // null: retired, only old worlds have it
        return it;
    }
    public static DeferredItem<Item> item(String name, Tab tab) { return item(name, Item::new, new Item.Properties(), tab); }
    public static <I extends Item> DeferredItem<I> item(String name, Function<Item.Properties, I> factory, Tab tab) {
        return item(name, factory, new Item.Properties(), tab);
    }
    public static void addToTab(Tab tab, Supplier<? extends Item> item) {
        TAB_ITEMS.computeIfAbsent(tab, t -> new ArrayList<>()).add(item);
    }

    public static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(MODID, name)));
    }

    /** Obsolete legacy items and non-placeable placeholder variants kept registered for save safety, hidden from Creative tabs. */
    private static final Set<String> HIDDEN_CREATIVE = Set.of(
            "gunboat", "radar_dish_e", "aa_gun_e"
    );

    private static int defenseOrder(String path) {
        if (path.equals("stealth_jet") || path.equals("jet_strike_w") || path.equals("fighter_jet") || path.equals("jet_light_w")) return 10;
        if (path.startsWith("jet_") || path.startsWith("bomber_")) return 15;
        if (path.contains("heli")) return 20;
        if (path.equals("tank") || path.equals("apc") || path.equals("ifv_w") || path.equals("mrap_w") || path.equals("shorad_w") || path.equals("laser_w")) return 30;
        if (path.equals("tank_e") || path.equals("carrier_e") || path.equals("ifv_e") || path.equals("mrap_e") || path.equals("shorad_e")) return 35;
        if (path.equals("aegis_console") || path.equals("tactical_radar_console") || path.equals("coastal_asm_launcher") || path.equals("coastal_asm_launcher_e") || path.equals("heavy_naval_radar")) return 40;
        if (path.equals("lrasm_missile") || path.equals("jassm_missile") || path.equals("cruise_missile") || path.contains("missile") || path.startsWith("sam_") || path.contains("radar")) return 45;
        return 100;
    }

    private static DeferredHolder<CreativeModeTab, CreativeModeTab> tab(Tab tab, String title, Supplier<ItemStack> icon) {
        return TABS.register(tab.name().toLowerCase(Locale.ROOT), () -> CreativeModeTab.builder()
                .title(Component.literal(title))
                .icon(icon)
                .displayItems((params, out) -> {
                    List<Item> list = new ArrayList<>();
                    for (Supplier<? extends Item> s : TAB_ITEMS.getOrDefault(tab, List.of())) {
                        Item it = s.get();
                        if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(it) < 0) continue;
                        String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).getPath();
                        if (HIDDEN_CREATIVE.contains(path)) continue;
                        list.add(it);
                    }
                    if (tab == Tab.DEFENSE) {
                        list.sort(Comparator.comparingInt(it -> defenseOrder(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).getPath())));
                    }
                    for (Item it : list) out.accept(it);
                })
                .build());
    }

    private static Supplier<ItemStack> firstOf(Tab tab, Item fallback) {
        return () -> {
            List<Supplier<? extends Item>> l = TAB_ITEMS.get(tab);
            return l == null || l.isEmpty() ? new ItemStack(fallback) : new ItemStack(l.get(0).get());
        };
    }

    public static void init(IEventBus bus) {
        tab(Tab.MATERIALS, "Industrial Complex: Materials", firstOf(Tab.MATERIALS, Items.IRON_INGOT));
        tab(Tab.GEAR, "Industrial Complex: Armor & Tools", firstOf(Tab.GEAR, Items.IRON_CHESTPLATE));
        tab(Tab.MACHINES, "Industrial Complex: Machines", firstOf(Tab.MACHINES, Items.ANVIL));
        tab(Tab.PARTS, "Industrial Complex: Parts", firstOf(Tab.PARTS, Items.IRON_NUGGET));
        tab(Tab.DEFENSE, "Industrial Complex: Defense & Aerospace", firstOf(Tab.DEFENSE, Items.FIREWORK_ROCKET));
        tab(Tab.ECONOMY, "Industrial Complex: Market", firstOf(Tab.ECONOMY, Items.EMERALD));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        MENUS.register(bus);
        ENTITIES.register(bus);
        ARMOR_MATERIALS.register(bus);
        SOUNDS.register(bus);
        TABS.register(bus);
        COMPONENTS.register(bus);
        STRUCTURE_TYPES.register(bus);
        STRUCTURE_PIECES.register(bus);
    }

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(MODID, path); }
}
