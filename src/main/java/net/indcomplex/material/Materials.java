/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.material;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.neoforged.neoforge.common.SimpleTier;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Metals: ores, raw, ingots, nuggets, plates, storage blocks, armor and tools. */
public final class Materials {
    private Materials() {}

    public static final Map<Metal, DeferredItem<Item>> INGOT = new EnumMap<>(Metal.class);
    public static final Map<Metal, DeferredItem<Item>> NUGGET = new EnumMap<>(Metal.class);
    public static final Map<Metal, DeferredItem<Item>> PLATE = new EnumMap<>(Metal.class);
    public static final Map<Metal, DeferredItem<Item>> RAW = new EnumMap<>(Metal.class);
    public static final Map<Metal, DeferredBlock<Block>> BLOCK = new EnumMap<>(Metal.class);
    public static final Map<Metal, DeferredBlock<Block>> RAW_BLOCK = new EnumMap<>(Metal.class);
    public static final Map<Metal, DeferredBlock<Block>> ORE = new EnumMap<>(Metal.class);
    public static final Map<Metal, DeferredBlock<Block>> DEEPSLATE_ORE = new EnumMap<>(Metal.class);
    public static final Map<Metal, Map<ArmorItem.Type, DeferredItem<ArmorItem>>> ARMOR = new EnumMap<>(Metal.class);
    public static final Map<Metal, Map<String, DeferredItem<? extends Item>>> TOOLS = new EnumMap<>(Metal.class);
    public static final Map<Metal, Tier> TIER = new EnumMap<>(Metal.class);
    public static DeferredItem<Item> INCONEL_BLEND;

    private static String rawName(Metal m) { return m == Metal.ALUMINUM ? "bauxite" : m.id; }

    public static void init() {
        for (Metal m : Metal.values()) {
            BLOCK.put(m, block(m.id + "_block", BlockBehaviour.Properties.of().mapColor(MapColor.METAL).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .requiresCorrectToolForDrops().strength(5f, 6f).sound(SoundType.METAL), Tab.MATERIALS));
            if (m.hasOre) {
                String r = rawName(m);
                ORE.put(m, Reg.BLOCKS.register(r + "_ore", () -> new DropExperienceBlock(UniformInt.of(0, 2),
                        BlockBehaviour.Properties.of().mapColor(MapColor.STONE).instrument(NoteBlockInstrument.BASEDRUM)
                                .requiresCorrectToolForDrops().strength(3f, 3f))));
                Reg.addToTab(Tab.MATERIALS, Reg.ITEMS.registerSimpleBlockItem(ORE.get(m)));
                DEEPSLATE_ORE.put(m, Reg.BLOCKS.register("deepslate_" + r + "_ore", () -> new DropExperienceBlock(UniformInt.of(0, 2),
                        BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE).instrument(NoteBlockInstrument.BASEDRUM)
                                .requiresCorrectToolForDrops().strength(4.5f, 3f).sound(SoundType.DEEPSLATE))));
                Reg.addToTab(Tab.MATERIALS, Reg.ITEMS.registerSimpleBlockItem(DEEPSLATE_ORE.get(m)));
                RAW.put(m, Reg.item("raw_" + r, Tab.MATERIALS));
                RAW_BLOCK.put(m, block("raw_" + r + "_block", BlockBehaviour.Properties.of().mapColor(MapColor.RAW_IRON)
                        .instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(5f, 6f), Tab.MATERIALS));
            }
            Item.Properties ip = m == Metal.INCONEL ? new Item.Properties().fireResistant() : new Item.Properties();
            INGOT.put(m, Reg.item(m.id + "_ingot", Item::new, ip, Tab.MATERIALS));
            NUGGET.put(m, Reg.item(m.id + "_nugget", Item::new, ip, Tab.MATERIALS));
            if (m.hasPlate) PLATE.put(m, Reg.item(m.id + "_plate", Item::new, ip, Tab.MATERIALS));
        }
        INCONEL_BLEND = Reg.ITEMS.registerSimpleItem("inconel_blend");

        // Armor + tools
        gear(Metal.ALUMINUM, new SimpleTier(BlockTags.INCORRECT_FOR_IRON_TOOL, 220, 7.5f, 1.5f, 20, () -> Ingredient.of(INGOT.get(Metal.ALUMINUM).get())),
                new int[]{2, 4, 5, 2, 5}, 20, 0f, 0f, 12, SoundEvents.ARMOR_EQUIP_IRON);
        gear(Metal.STEEL, new SimpleTier(BlockTags.INCORRECT_FOR_IRON_TOOL, 600, 6.8f, 2.5f, 12, () -> Ingredient.of(INGOT.get(Metal.STEEL).get())),
                new int[]{2, 6, 7, 2, 7}, 10, 1f, 0f, 22, SoundEvents.ARMOR_EQUIP_IRON);
        gear(Metal.TITANIUM, new SimpleTier(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1300, 8.5f, 3.0f, 16, () -> Ingredient.of(INGOT.get(Metal.TITANIUM).get())),
                new int[]{3, 6, 8, 3, 11}, 16, 2f, 0f, 30, SoundEvents.ARMOR_EQUIP_DIAMOND);
        gear(Metal.INCONEL, new SimpleTier(BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 2400, 9.0f, 4.0f, 14, () -> Ingredient.of(INGOT.get(Metal.INCONEL).get())),
                new int[]{3, 6, 8, 3, 11}, 14, 3.5f, 0.1f, 40, SoundEvents.ARMOR_EQUIP_NETHERITE);
    }

    private static DeferredBlock<Block> block(String name, BlockBehaviour.Properties props, Tab tab) {
        DeferredBlock<Block> b = Reg.BLOCKS.registerSimpleBlock(name, props);
        Reg.addToTab(tab, Reg.ITEMS.registerSimpleBlockItem(b));
        return b;
    }

    /** defense = boots, leggings, chestplate, helmet, body */
    private static void gear(Metal m, Tier tier, int[] defense, int ench, float toughness, float kb, int durMult,
                             Holder<net.minecraft.sounds.SoundEvent> equip) {
        TIER.put(m, tier);
        boolean fire = m == Metal.INCONEL;
        Map<ArmorItem.Type, DeferredItem<ArmorItem>> armor = new EnumMap<>(ArmorItem.Type.class);
        // Titanium + Inconel armor now come from the armor module (tactical plate carrier, exo power armor); their tools stay here.
        if (m != Metal.TITANIUM && m != Metal.INCONEL) {
            DeferredHolder<ArmorMaterial, ArmorMaterial> mat = Reg.ARMOR_MATERIALS.register(m.id, () -> new ArmorMaterial(
                    Util.make(new EnumMap<>(ArmorItem.Type.class), map -> {
                        map.put(ArmorItem.Type.BOOTS, defense[0]);
                        map.put(ArmorItem.Type.LEGGINGS, defense[1]);
                        map.put(ArmorItem.Type.CHESTPLATE, defense[2]);
                        map.put(ArmorItem.Type.HELMET, defense[3]);
                        map.put(ArmorItem.Type.BODY, defense[4]);
                    }), ench, equip, () -> Ingredient.of(INGOT.get(m).get()),
                    List.of(new ArmorMaterial.Layer(Reg.id(m.id))), toughness, kb));
            for (ArmorItem.Type t : new ArmorItem.Type[]{ArmorItem.Type.HELMET, ArmorItem.Type.CHESTPLATE, ArmorItem.Type.LEGGINGS, ArmorItem.Type.BOOTS}) {
                Item.Properties p = new Item.Properties().durability(t.getDurability(durMult));
                if (fire) p.fireResistant();
                armor.put(t, Reg.item(m.id + "_" + t.getName(), props -> new ArmorItem(mat, t, props), p, Tab.GEAR));
            }
        }
        ARMOR.put(m, armor);
        Map<String, DeferredItem<? extends Item>> tools = new java.util.LinkedHashMap<>();
        tools.put("sword", Reg.item(m.id + "_sword", p -> new SwordItem(tier, p), props(fire).attributes(SwordItem.createAttributes(tier, 3, -2.4f)), Tab.GEAR));
        tools.put("pickaxe", Reg.item(m.id + "_pickaxe", p -> new PickaxeItem(tier, p), props(fire).attributes(DiggerItem.createAttributes(tier, 1.0f, -2.8f)), Tab.GEAR));
        tools.put("axe", Reg.item(m.id + "_axe", p -> new AxeItem(tier, p), props(fire).attributes(DiggerItem.createAttributes(tier, 5.5f, -3.05f)), Tab.GEAR));
        tools.put("shovel", Reg.item(m.id + "_shovel", p -> new ShovelItem(tier, p), props(fire).attributes(DiggerItem.createAttributes(tier, 1.5f, -3.0f)), Tab.GEAR));
        tools.put("hoe", Reg.item(m.id + "_hoe", p -> new HoeItem(tier, p), props(fire).attributes(DiggerItem.createAttributes(tier, -2.0f, -1.0f)), Tab.GEAR));
        TOOLS.put(m, tools);
    }

    private static Item.Properties props(boolean fire) {
        Item.Properties p = new Item.Properties();
        return fire ? p.fireResistant() : p;
    }
}
