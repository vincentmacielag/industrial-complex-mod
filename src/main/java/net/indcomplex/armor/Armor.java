/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.armor;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Reg;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.Util;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Armor module: ballistic armor tiers (steel / titanium tactical / nickel EOD / inconel POWER ARMOR), power cell,
 * charging station, night-vision toggle. Items: {ballistic,tactical,eod,exo}_{helmet,...}, power_cell, charging_station.
 * Cross-module: other modules (automation charging dock, gunsmith camo bench) read/write the components through
 * Armor.energy/setEnergy and Armor.camo/setCamo.
 */
public final class Armor {
    private Armor() {}

    public static final int MAX_ENERGY = 12000;
    public static final String[] CAMOS = {"black", "tan", "woodland", "desert", "arctic"};

    public static DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ENERGY;
    public static DeferredHolder<DataComponentType<?>, DataComponentType<String>> CAMO;
    public static DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> NVG;
    public static final Map<ArmorTier, Map<ArmorItem.Type, DeferredItem<ArmorItem>>> SETS = new EnumMap<>(ArmorTier.class);
    public static DeferredItem<Item> POWER_CELL;
    public static DeferredBlock<ChargingStationBlock> STATION;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<ChargingStationBlockEntity>> STATION_BE;

    private static final String[][] NAMES = {
            {"ballistic_helmet", "ballistic_vest", "ballistic_pants", "ballistic_boots"},
            {"tactical_helmet", "tactical_carrier", "tactical_pants", "tactical_boots"},
            {"eod_helmet", "eod_chestplate", "eod_leggings", "eod_boots"},
            {"exo_helmet", "exo_chestplate", "exo_leggings", "exo_boots"}};
    private static final ArmorItem.Type[] TYPES = {ArmorItem.Type.HELMET, ArmorItem.Type.CHESTPLATE, ArmorItem.Type.LEGGINGS, ArmorItem.Type.BOOTS};

    public static void init(IEventBus modBus) {
        ENERGY = Reg.COMPONENTS.registerComponentType("energy", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
        CAMO = Reg.COMPONENTS.registerComponentType("camo", b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));
        NVG = Reg.COMPONENTS.registerComponentType("nvg", b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

        for (ArmorTier tier : ArmorTier.values()) {
            Supplier<Ingredient> repair = () -> Ingredient.of(Materials.INGOT.get(switch (tier) {
                case BALLISTIC -> Metal.STEEL; case TACTICAL -> Metal.TITANIUM; case EOD -> Metal.NICKEL; case EXO -> Metal.INCONEL; }).get());
            DeferredHolder<ArmorMaterial, ArmorMaterial> mat = Reg.ARMOR_MATERIALS.register(tier.id, () -> new ArmorMaterial(
                    Util.make(new EnumMap<>(ArmorItem.Type.class), map -> {
                        map.put(ArmorItem.Type.BOOTS, tier.defense[0]);
                        map.put(ArmorItem.Type.LEGGINGS, tier.defense[1]);
                        map.put(ArmorItem.Type.CHESTPLATE, tier.defense[2]);
                        map.put(ArmorItem.Type.HELMET, tier.defense[3]);
                        map.put(ArmorItem.Type.BODY, tier.defense[4]);
                    }), 12, tier.equipSound(), repair, List.of(new ArmorMaterial.Layer(Reg.id(tier.id))), tier.toughness, tier.knockback));
            Map<ArmorItem.Type, DeferredItem<ArmorItem>> set = new EnumMap<>(ArmorItem.Type.class);
            for (int i = 0; i < 4; i++) {
                ArmorItem.Type t = TYPES[i];
                Item.Properties p = new Item.Properties().durability(t.getDurability(tier.durability));
                if (tier == ArmorTier.EXO || tier == ArmorTier.EOD) p.fireResistant();
                final boolean exoChest = tier == ArmorTier.EXO && t == ArmorItem.Type.CHESTPLATE;
                set.put(t, Reg.item(NAMES[tier.ordinal()][i], pr -> exoChest ? new ExoChestItem(mat, pr.component(ENERGY.get(), MAX_ENERGY / 2)) : new BallisticArmorItem(mat, t, pr, tier), p, Reg.Tab.GEAR));
            }
            SETS.put(tier, set);
        }
        POWER_CELL = Reg.item("power_cell", p -> new PowerCellItem(p.component(ENERGY.get(), MAX_ENERGY)), Reg.Tab.GEAR);

        STATION = Reg.BLOCKS.register("charging_station", () -> new ChargingStationBlock(BlockBehaviour.Properties.of()
                .strength(3.0f, 8.0f).noOcclusion().sound(net.minecraft.world.level.block.SoundType.METAL)
                .lightLevel(s -> s.getValue(ChargingStationBlock.CELL) == 2 ? 10 : 0)));
        Reg.item("charging_station", p -> new BlockItem(STATION.get(), p), Reg.Tab.GEAR);
        STATION_BE = Reg.BLOCK_ENTITIES.register("charging_station", () -> BlockEntityType.Builder.of(ChargingStationBlockEntity::new, STATION.get()).build(null));

        registerJobs();
        modBus.addListener(Armor::registerPayloads);
        ArmorEvents.register(NeoForge.EVENT_BUS);
        SuitAbilities.init(modBus);
    }

    // ------------------------------------------------------------------ assembly bay jobs (power armor + cell)
    private static void registerJobs() {
        Supplier<Item> plate = () -> Materials.PLATE.get(Metal.INCONEL).get();
        Supplier<Item> gear = () -> Parts.get("gear").get();
        job("exo_helmet", 1, 40, Job.in(plate, 6), Job.in(Parts.CIRCUIT_BOARD, 1), Job.in(Parts.WIRING_HARNESS, 1), Job.in(Parts.SPRING_KIT, 1));
        job("exo_chestplate", 1, 90, Job.in(plate, 14), Job.in(Parts.SPRING_KIT, 2), Job.in(Parts.CIRCUIT_BOARD, 2), Job.in(Parts.WIRING_HARNESS, 2),
                Job.in(Parts.BATTERY_PACK, 1), Job.in(gear, 4));
        job("exo_leggings", 1, 70, Job.in(plate, 10), Job.in(Parts.SPRING_KIT, 4), Job.in(Parts.WIRING_HARNESS, 2), Job.in(gear, 4));
        job("exo_boots", 1, 45, Job.in(plate, 6), Job.in(Parts.SPRING_KIT, 2), Job.in(Parts.WIRING_HARNESS, 1), Job.in(gear, 2));
        job("power_cell", 1, 20, Job.in(Parts.BATTERY_PACK, 1), Job.in(plate, 2), Job.in(Parts.CIRCUIT_BOARD, 1));
    }
    private static void job(String id, int tier, int seconds, Job.Input... in) {
        Supplier<Item> out = id.equals("power_cell") ? () -> POWER_CELL.get() : () -> SETS.get(ArmorTier.EXO).get(typeOf(id)).get();
        Jobs.register(new Job(id, out, 1, MachineType.Kind.ASSEMBLY, tier, List.of(in), seconds * 20, null, false));
    }
    private static ArmorItem.Type typeOf(String id) {
        return id.endsWith("helmet") ? ArmorItem.Type.HELMET : id.endsWith("chestplate") ? ArmorItem.Type.CHESTPLATE
                : id.endsWith("leggings") ? ArmorItem.Type.LEGGINGS : ArmorItem.Type.BOOTS;
    }

    // ------------------------------------------------------------------ night vision toggle packet
    public record ToggleNvg() implements CustomPacketPayload {
        public static final Type<ToggleNvg> TYPE = new Type<>(Reg.id("toggle_nvg"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ToggleNvg> CODEC = StreamCodec.unit(new ToggleNvg());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    private static void registerPayloads(RegisterPayloadHandlersEvent e) {
        e.registrar("1").optional().playToServer(ToggleNvg.TYPE, ToggleNvg.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> ArmorEvents.toggleNvg(sp));
        });
    }

    // ------------------------------------------------------------------ helpers shared with other modules
    public static int energy(ItemStack s) { return s.getOrDefault(ENERGY.get(), 0); }
    public static void setEnergy(ItemStack s, int v) { s.set(ENERGY.get(), Math.max(0, Math.min(MAX_ENERGY, v))); }
    public static String camo(ItemStack s) {
        String c = s.getOrDefault(CAMO.get(), "black");
        for (String k : CAMOS) if (k.equals(c)) return c;
        return "black";
    }
    public static void setCamo(ItemStack s, String camo) { s.set(CAMO.get(), camo); }
    public static String camoName(ItemStack s) { String c = camo(s); return Character.toUpperCase(c.charAt(0)) + c.substring(1); }
    public static boolean nvgOn(ItemStack helmet) { return helmet.getOrDefault(NVG.get(), false); }
    public static ArmorTier tierOf(ItemStack s) { return s.getItem() instanceof BallisticArmorItem b ? b.tier : null; }
    public static ItemStack chest(net.minecraft.world.entity.LivingEntity e) { return e.getItemBySlot(EquipmentSlot.CHEST); }
}
