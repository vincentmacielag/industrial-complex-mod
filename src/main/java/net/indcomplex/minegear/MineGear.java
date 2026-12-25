/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.indcomplex.machine.PartItem;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.Smelters;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.Util;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.SimpleTier;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;
import java.util.function.Supplier;

public final class MineGear {
    private MineGear() {}

    /** One new ore family. */
    public record OreSet(String id, String name, DeferredBlock<Block> ore, DeferredBlock<Block> deep, DeferredItem<Item> raw, DeferredItem<Item> ingot, DeferredItem<Item> crushed) {
        Supplier<List<Item>> rawOrOre() { return () -> List.of(raw.get(), ore.get().asItem(), deep.get().asItem()); }
    }
    public static final Map<String, OreSet> ORES = new LinkedHashMap<>();
    static {
        ore("tungsten", "Tungsten", MapColor.COLOR_GRAY, 5.0f);
        ore("cobalt", "Cobalt", MapColor.COLOR_BLUE, 4.0f);
        ore("lithium", "Lithium", MapColor.COLOR_PINK, 3.0f);
        ore("rare_earth", "Rare Earth", MapColor.COLOR_LIGHT_GREEN, 4.5f);
    }
    private static void ore(String id, String name, MapColor c, float hard) {
        DeferredBlock<Block> o = oreBlock(id + "_ore", c, hard, SoundType.STONE);
        DeferredBlock<Block> d = oreBlock("deepslate_" + id + "_ore", MapColor.DEEPSLATE, hard + 1.5f, SoundType.DEEPSLATE);
        Reg.addToTab(Tab.MATERIALS, Reg.ITEMS.registerSimpleBlockItem(o));
        Reg.addToTab(Tab.MATERIALS, Reg.ITEMS.registerSimpleBlockItem(d));
        ORES.put(id, new OreSet(id, name, o, d, Reg.item("raw_" + id, Tab.MATERIALS), Reg.item(id + "_ingot", Tab.MATERIALS), Reg.item("crushed_" + id, Tab.MATERIALS)));
    }
    private static DeferredBlock<Block> oreBlock(String id, MapColor c, float hard, SoundType snd) {
        return Reg.BLOCKS.register(id, () -> new DropExperienceBlock(UniformInt.of(1, 3),
                BlockBehaviour.Properties.of().mapColor(c).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(hard, 3f).sound(snd)));
    }
    public static Item ingot(String id) { return ORES.get(id).ingot().get(); }

    // ---- parts ----
    public static final DeferredItem<Item> TUNGSTEN_BIT = part("tungsten_carbide_bit", "Tungsten carbide");
    public static final DeferredItem<Item> MAGNET = part("neodymium_magnet", "Neodymium-iron-boron");
    private static DeferredItem<Item> part(String id, String material) {
        DeferredItem<Item> it = Reg.item(id, p -> new PartItem(material, p), new Item.Properties(), Tab.PARTS);
        Parts.ALL.put(id, it);
        return it;
    }

    // ---- gear ----
    public static final DeferredItem<DynamiteItem> DYNAMITE = Reg.item("dynamite_stick", DynamiteItem::new, Tab.GEAR);
    public static final DeferredBlock<BlastChargeBlock> BLAST_CHARGE = Reg.BLOCKS.register("blasting_charge", () -> new BlastChargeBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(0.6f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<Item> DETONATOR = Reg.item("remote_detonator", RemoteDetonatorItem::new, Tab.GEAR);
    public static final DeferredItem<Item> SCANNER = Reg.item("ore_scanner", OreScannerItem::new, Tab.GEAR);
    public static final DeferredItem<Item> JACKHAMMER = Reg.item("jackhammer", p -> new JackhammerItem(
            new SimpleTier(BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 2200, 13.0f, 2.0f, 8, () -> Ingredient.of(ingot("tungsten"))),
            p.component(net.indcomplex.armor.Armor.ENERGY.get(), JackhammerItem.BUFFER / 2).attributes(DiggerItem.createAttributes(
                    new SimpleTier(BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 2200, 13.0f, 2.0f, 8, () -> Ingredient.of(ingot("tungsten"))), 2.0f, -3.2f)).stacksTo(1)), Tab.GEAR);

    public static final DeferredBlock<DrillRigBlock> DRILL_RIG = Reg.BLOCKS.register("drill_rig", () -> new DrillRigBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(4f, 6f).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(DrillRigBlock.WORKING) ? 7 : 0)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DrillRigBlockEntity>> DRILL_RIG_BE =
            Reg.BLOCK_ENTITIES.register("drill_rig", () -> BlockEntityType.Builder.of(DrillRigBlockEntity::new, DRILL_RIG.get()).build(null));

    public static final DeferredHolder<EntityType<?>, EntityType<DynamiteEntity>> DYNAMITE_ENTITY =
            Reg.ENTITIES.register("dynamite", () -> EntityType.Builder.<DynamiteEntity>of(DynamiteEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).clientTrackingRange(8).updateInterval(2).noSave().build("dynamite"));

    public static final DeferredHolder<ArmorMaterial, ArmorMaterial> HAT_MATERIAL = Reg.ARMOR_MATERIALS.register("hard_hat", () -> new ArmorMaterial(
            Util.make(new EnumMap<>(ArmorItem.Type.class), m -> { m.put(ArmorItem.Type.BOOTS, 1); m.put(ArmorItem.Type.LEGGINGS, 2); m.put(ArmorItem.Type.CHESTPLATE, 3);
                m.put(ArmorItem.Type.HELMET, 2); m.put(ArmorItem.Type.BODY, 3); }),
            9, SoundEvents.ARMOR_EQUIP_IRON, () -> Ingredient.of(Materials.PLATE.get(Metal.ALUMINUM).get()),
            List.of(new ArmorMaterial.Layer(Reg.id("hard_hat"))), 0f, 0f));
    public static final DeferredItem<ArmorItem> HARD_HAT = Reg.item("hard_hat", p -> new ArmorItem(HAT_MATERIAL, ArmorItem.Type.HELMET, p) {
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<net.minecraft.network.chat.Component> tip, TooltipFlag f) {
            tip.add(net.minecraft.network.chat.Component.literal("Lamp: turns on by itself where it is dark.").withStyle(net.minecraft.ChatFormatting.YELLOW));
        }
    }, new Item.Properties().durability(ArmorItem.Type.HELMET.getDurability(15)), Tab.GEAR);

    public static void init(IEventBus modBus) {
        Reg.addToTab(Tab.MACHINES, Reg.ITEMS.registerSimpleBlockItem(BLAST_CHARGE));
        Reg.addToTab(Tab.MACHINES, Reg.ITEMS.registerSimpleBlockItem(DRILL_RIG));
        jobs();
        smelting();
        prices();
        NeoForge.EVENT_BUS.addListener(MineGear::lamp);
        JackveinCheck.init();
    }

    // ------------------------------------------------------------------ jobs (what the machines in the shop make)
    private static Job.Input vanilla(Supplier<net.minecraft.world.level.ItemLike> s, int n) { return Job.in(s, n); }
    private static Job.Input part(String id, int n) { return new Job.Input(() -> Ingredient.of(Parts.get(id).get()), n); }
    private static Job.Input mine(Supplier<? extends Item> s, int n) { return new Job.Input(() -> Ingredient.of(s.get()), n); }
    private static Job.Input plate(Metal m, int n) { return new Job.Input(Parts.Ingr.plate(m), n); }
    private static Job.Input ing(String ore, int n) { return mine(() -> ingot(ore), n); }

    private static void job(String id, Supplier<? extends Item> out, int n, MachineType.Kind kind, int tier, float secs, Metal metal, boolean graded, Job.Input... in) {
        Jobs.register(new Job(id, out, n, kind, tier, List.of(in), Math.round(secs * 20), metal, graded));
    }

    private static void jobs() {
        // lathe / mill parts (graded: a CMM lab can inspect them)
        job("tungsten_carbide_bit", TUNGSTEN_BIT, 2, MachineType.Kind.TURNING, 2, 16, Metal.TITANIUM, true, ing("tungsten", 1), ing("cobalt", 1));
        job("neodymium_magnet", MAGNET, 4, MachineType.Kind.MILLING, 2, 12, Metal.STEEL, true, ing("rare_earth", 1), plate(Metal.STEEL, 1));
        // crusher step: the forging press crushes raw ore, crushed ore smelts at a better yield
        for (OreSet o : ORES.values())
            job("crush_" + o.id(), () -> o.crushed().get(), 3, MachineType.Kind.FORGE, 1, 8, null, false, mine(() -> o.raw().get(), 2));
        // the battery pack finally has a source
        job("battery_pack_line", () -> Parts.BATTERY_PACK.get(), 2, MachineType.Kind.ASSEMBLY, 1, 10, null, false,
                ing("lithium", 2), ing("cobalt", 1), plate(Metal.ALUMINUM, 1), part("wiring_harness", 1));
        // blasting
        job("dynamite_stick", () -> DYNAMITE.get(), 4, MachineType.Kind.ASSEMBLY, 1, 6, null, false,
                vanilla(() -> net.minecraft.world.item.Items.GUNPOWDER, 3), vanilla(() -> net.minecraft.world.item.Items.PAPER, 1), vanilla(() -> net.minecraft.world.item.Items.STRING, 1));
        job("blasting_charge", () -> BLAST_CHARGE.get().asItem(), 1, MachineType.Kind.ASSEMBLY, 1, 10, null, false,
                mine(() -> DYNAMITE.get(), 8), plate(Metal.STEEL, 2), part("wiring_harness", 1));
        job("remote_detonator", () -> DETONATOR.get(), 1, MachineType.Kind.ASSEMBLY, 1, 12, null, false,
                part("circuit_board", 1), part("battery_pack", 1), part("bracket", 1), part("wiring_harness", 1));
        // tools and equipment
        job("jackhammer", () -> JACKHAMMER.get(), 1, MachineType.Kind.ASSEMBLY, 1, 18, null, true,
                part("motor_casing", 1), part("tungsten_carbide_bit", 1), part("gear", 2), part("spring_kit", 1), part("battery_pack", 1), part("wiring_harness", 1));
        job("drill_rig", () -> DRILL_RIG.get().asItem(), 1, MachineType.Kind.ASSEMBLY, 1, 30, null, true,
                part("frame_rail", 4), part("gearbox_housing", 1), part("gear", 4), part("shaft", 2), part("tungsten_carbide_bit", 2),
                part("neodymium_magnet", 4), part("battery_pack", 1), part("wiring_harness", 2));
        job("hard_hat", () -> HARD_HAT.get(), 1, MachineType.Kind.ASSEMBLY, 1, 8, null, false,
                plate(Metal.ALUMINUM, 2), part("wiring_harness", 1), vanilla(() -> net.minecraft.world.item.Items.GLOWSTONE_DUST, 2));
        job("ore_scanner", () -> SCANNER.get(), 1, MachineType.Kind.ASSEMBLY, 1, 16, null, true,
                part("circuit_board", 2), part("battery_pack", 1), part("neodymium_magnet", 2), part("guidance_housing", 1));
    }

    // ------------------------------------------------------------------ smelting
    private static void smelt(String id, Smelters.Kind k, Supplier<List<Item>> in, int inN, Supplier<? extends Item> out, int outN, int ticks) {
        Smelters.ALL.add(new SmeltRecipe(id, k, List.of(new SmeltRecipe.In(in, inN)), out, outN, ticks));
    }
    private static void smelting() {
        for (OreSet o : ORES.values()) {
            Supplier<List<Item>> crushed = () -> List.of(o.crushed().get());
            switch (o.id()) {
                case "tungsten", "cobalt" -> {
                    smelt(o.id() + "_arc", Smelters.Kind.ARC, o.rawOrOre(), 4, o.ingot(), 3, 620);
                    smelt(o.id() + "_crushed_arc", Smelters.Kind.ARC, crushed, 4, o.ingot(), 3, 460);
                }
                case "lithium" -> {
                    smelt("lithium_crucible", Smelters.Kind.CRUCIBLE, o.rawOrOre(), 2, o.ingot(), 1, 900);
                    smelt("lithium_arc", Smelters.Kind.ARC, o.rawOrOre(), 4, o.ingot(), 3, 480);
                    smelt("lithium_crushed_arc", Smelters.Kind.ARC, crushed, 4, o.ingot(), 3, 360);
                }
                default -> {   // rare earth: vacuum furnace only
                    smelt("rare_earth_vacuum", Smelters.Kind.VACUUM, o.rawOrOre(), 3, o.ingot(), 2, 900);
                    smelt("rare_earth_crushed_vacuum", Smelters.Kind.VACUUM, crushed, 3, o.ingot(), 3, 700);
                }
            }
        }
    }

    // ------------------------------------------------------------------ market
    private static void prices() {
        int[][] p = {{28, 24, 66}, {22, 20, 52}, {16, 14, 38}, {36, 30, 80}};   // raw, crushed(unused), ingot per ore, in ORES order
        int i = 0;
        for (OreSet o : ORES.values()) {
            Shops.price("indcomplex:raw_" + o.id(), p[i][0], "METAL");
            Shops.price("indcomplex:crushed_" + o.id(), Math.round(p[i][0] * 1.4f), "METAL");
            Shops.price("indcomplex:" + o.id() + "_ingot", p[i][2], "METAL");
            Shops.price("indcomplex:" + o.id() + "_ore", p[i][0] + 3, "METAL");
            Shops.price("indcomplex:deepslate_" + o.id() + "_ore", p[i][0] + 3, "METAL");
            i++;
        }
        Shops.price("indcomplex:tungsten_carbide_bit", 260, "TOOLING");
        Shops.price("indcomplex:neodymium_magnet", 48, "PART");
        Shops.price("indcomplex:dynamite_stick", 16, "TOOLING");
        Shops.price("indcomplex:blasting_charge", 190, "TOOLING");
        Shops.price("indcomplex:remote_detonator", 420, "TOOLING");
        Shops.price("indcomplex:jackhammer", 2600, "TOOLING");
        Shops.price("indcomplex:drill_rig", 16500, "MACHINE");
        Shops.price("indcomplex:hard_hat", 190, "GEAR");
        Shops.price("indcomplex:ore_scanner", 1500, "TOOLING");
    }

    // ------------------------------------------------------------------ hard hat lamp
    private static void lamp(PlayerTickEvent.Post e) {
        Player p = e.getEntity();
        if (p.level().isClientSide || p.tickCount % 20 != 0) return;
        if (!p.getItemBySlot(EquipmentSlot.HEAD).is(HARD_HAT.get())) return;
        if (p.level().getMaxLocalRawBrightness(p.blockPosition()) > 7) return;
        p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 260, 0, true, false, false));
    }
}
