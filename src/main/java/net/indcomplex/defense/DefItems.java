/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense;

import net.indcomplex.core.Reg;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.indcomplex.material.Metal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Defense items (guns, ammo, missile/rocket assemblies, satellites) and the Assembly Bay jobs that make them. */
public final class DefItems {
    private DefItems() {}
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();

    private static DeferredItem<Item> plain(String id) {
        DeferredItem<Item> it = Reg.item(id, Reg.Tab.DEFENSE);
        ITEMS.put(id, it);
        return it;
    }
    private static <I extends Item> DeferredItem<I> special(String id, java.util.function.Function<Item.Properties, I> f) {
        return Reg.item(id, f, Reg.Tab.DEFENSE);
    }

    // ---- guns + ammo ----
    public static final Map<GunType, DeferredItem<GunItem>> GUNS = new java.util.EnumMap<>(GunType.class);
    static {
        for (GunType g : GunType.values()) GUNS.put(g, special(g.id, p -> new GunItem(g, p)));
        for (String a : new String[]{"pistol_ammo", "rifle_ammo", "shotgun_shells", "rail_slug", "bmg_ammo", "grenade_40mm", "ammo_belt"}    ) plain(a);
    }
    // ---- missile chain ----
    public static final DeferredItem<Item> SOLID_ROCKET_MOTOR = plain("solid_rocket_motor"), GUIDANCE_UNIT = plain("guidance_unit"), WARHEAD = plain("warhead");
    public static final DeferredItem<Item> RPG_ROCKET = plain("rpg_rocket");
    public static final DeferredItem<Item> SAM_MISSILE = plain("manpads_missile"), AMMO_CAN_50 = plain("ammo_can_50");
    public static final DeferredItem<net.indcomplex.heavy.SamLauncherItem> SAM_LAUNCHER = special("manpads", net.indcomplex.heavy.SamLauncherItem::new);
    public static final DeferredItem<net.indcomplex.heavy.HeavyMgItem> HEAVY_MG = special("heavy_mg_50cal", net.indcomplex.heavy.HeavyMgItem::new);
    public static final DeferredItem<RpgLauncherItem> RPG_LAUNCHER = special("rpg_launcher", RpgLauncherItem::new);
    public static final DeferredItem<FragGrenadeItem> FRAG_GRENADE = special("frag_grenade", FragGrenadeItem::new);
    public static final DeferredItem<TacticalMissileItem> TACTICAL_MISSILE = special("tactical_missile", TacticalMissileItem::new);
    // ---- rocket chain ----
    public static final DeferredItem<Item> ROCKET_ENGINE = plain("rocket_engine"), FUEL_TANK = plain("fuel_tank"), AVIONICS_BAY = plain("avionics_bay"),
            PAYLOAD_FAIRING = plain("payload_fairing");
    // 043: satellites stand in the world
    public static final Map<String, net.neoforged.neoforge.registries.DeferredBlock<net.indcomplex.satellite.SatelliteBlock>> SATELLITE_BLOCKS = new LinkedHashMap<>();
    private static DeferredItem<Item> satellite(String id) {
        var b = Reg.BLOCKS.register(id, () -> new net.indcomplex.satellite.SatelliteBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                .mapColor(net.minecraft.world.level.material.MapColor.METAL).strength(1.5f, 6f).sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion().noLootTable()
                .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
        SATELLITE_BLOCKS.put(id, b);
        DeferredItem<Item> it = Reg.item(id, p -> new net.minecraft.world.item.BlockItem(b.get(), p.stacksTo(1)), Reg.Tab.DEFENSE);
        ITEMS.put(id, it);
        return it;
    }
    public static final DeferredItem<Item> RECON_SAT = satellite("recon_satellite"), COMMS_SAT = satellite("comms_satellite"), GPS_SAT = satellite("gps_satellite");
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<net.indcomplex.satellite.SatelliteBlockEntity>> SATELLITE_BE =
            Reg.BLOCK_ENTITIES.register("satellite", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(net.indcomplex.satellite.SatelliteBlockEntity::new,
                    SATELLITE_BLOCKS.values().stream().map(net.neoforged.neoforge.registries.DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));
    /** 043: retired, in no tab, made nowhere (satellite.Retired pays for old ones). */
    public static final DeferredItem<Item> ORBITAL_ROCKET = Reg.item("orbital_rocket", net.indcomplex.satellite.RetiredItem::new, null);
    // ---- gadgets ----
    public static final DeferredItem<TargetDesignatorItem> DESIGNATOR = special("target_designator", TargetDesignatorItem::new);
    public static final DeferredItem<SatelliteUplinkItem> UPLINK = special("satellite_uplink", SatelliteUplinkItem::new);

    private static Job.Input part(String id, int n) { return new Job.Input(() -> net.minecraft.world.item.crafting.Ingredient.of(Parts.get(id).get()), n); }
    private static Job.Input mine(String id, int n) { return new Job.Input(() -> net.minecraft.world.item.crafting.Ingredient.of(ITEMS.get(id).get()), n); }
    private static Job.Input vanilla(Supplier<net.minecraft.world.level.ItemLike> s, int n) { return Job.in(s, n); }
    private static Job.Input plate(Metal m, int n) { return new Job.Input(Parts.Ingr.plate(m), n); }

    private static void job(String id, Supplier<? extends Item> out, int outCount, float seconds, Job.Input... in) {
        Jobs.register(new Job(id, out, outCount, MachineType.Kind.ASSEMBLY, 1, List.of(in), Math.round(seconds * 20), null, false));
    }
    private static void job(String id, MachineType.Kind kind, Supplier<? extends Item> out, int outCount, float seconds, Job.Input... in) {
        Jobs.register(new Job(id, out, outCount, kind, 1, List.of(in), Math.round(seconds * 20), null, false));
    }
    private static void gradedJob(String id, MachineType.Kind kind, Supplier<? extends Item> out, int outCount, float seconds, Job.Input... in) {
        Jobs.register(new Job(id, out, outCount, kind, 1, List.of(in), Math.round(seconds * 20), null, true));
    }
    private static void gradedJob(String id, Supplier<? extends Item> out, int outCount, float seconds, Job.Input... in) {
        Jobs.register(new Job(id, out, outCount, MachineType.Kind.ASSEMBLY, 1, List.of(in), Math.round(seconds * 20), null, true));
    }

    /** Called from Defense.init (after Parts.init) to declare the assembly jobs. */
    public static void registerJobs() {
        // guns
        job("service_pistol", () -> GUNS.get(GunType.PISTOL).get(), 1, 8, part("pistol_barrel", 1), part("pistol_slide", 1), part("trigger_group", 1), part("spring_kit", 1));
        job("carbine", () -> GUNS.get(GunType.CARBINE).get(), 1, 10, part("rifle_barrel", 1), part("receiver", 1), part("trigger_group", 1), part("bracket", 1), part("spring_kit", 1));
        job("battle_rifle", () -> GUNS.get(GunType.RIFLE).get(), 1, 14, part("rifle_barrel", 1), part("receiver", 2), part("trigger_group", 1), part("bracket", 1), part("spring_kit", 1), part("gear", 1));
        job("shotgun", () -> GUNS.get(GunType.SHOTGUN).get(), 1, 12, part("pistol_barrel", 2), part("receiver", 1), part("trigger_group", 1), part("spring_kit", 1));
        job("rail_rifle", () -> GUNS.get(GunType.RAIL).get(), 1, 20, part("rifle_barrel", 1), part("receiver", 1), part("circuit_board", 2), part("battery_pack", 1),
                vanilla(() -> Items.COPPER_INGOT, 6), part("trigger_group", 1));
        job("bullpup_rifle", () -> GUNS.get(GunType.BULLPUP).get(), 1, 14, part("rifle_barrel", 1), part("receiver", 2), part("trigger_group", 1), part("bracket", 1), part("spring_kit", 1));
        gradedJob("anti_materiel_rifle", () -> GUNS.get(GunType.AMR).get(), 1, 26, part("rifle_barrel", 2), part("receiver", 2), part("trigger_group", 1), part("bracket", 2), part("spring_kit", 1), part("gear", 2));
        job("grenade_launcher", () -> GUNS.get(GunType.GRENADE).get(), 1, 16, part("pistol_barrel", 2), part("receiver", 1), part("trigger_group", 1), part("spring_kit", 1), part("bracket", 1));
        job("combat_shotgun", () -> GUNS.get(GunType.COMBAT_SHOTGUN).get(), 1, 16, part("pistol_barrel", 2), part("receiver", 2), part("trigger_group", 1), part("spring_kit", 2), part("bracket", 1));
        gradedJob("minigun", () -> GUNS.get(GunType.MINIGUN).get(), 1, 30, part("rifle_barrel", 3), part("motor_casing", 1), part("gear", 3), part("battery_pack", 1), part("receiver", 1), part("bracket", 2), part("spring_kit", 1));
        gradedJob("manpads", () -> SAM_LAUNCHER.get(), 1, 22, part("rifle_barrel", 1), part("receiver", 1), part("circuit_board", 2), part("bracket", 2), part("battery_pack", 1), part("trigger_group", 1));
        job("manpads_missile", () -> SAM_MISSILE.get(), 1, 18, mine("solid_rocket_motor", 1), mine("guidance_unit", 1), mine("warhead", 1), part("fin_set", 1));
        gradedJob("heavy_mg_50cal", () -> HEAVY_MG.get(), 1, 30, part("rifle_barrel", 2), part("receiver", 3), part("trigger_group", 1), part("frame_rail", 3), part("gear", 2), part("spring_kit", 2), part("shaft", 1));
        job("bmg_ammo", () -> ITEMS.get("bmg_ammo").get(), 6, 9, part("cartridge_case", 3), vanilla(() -> Items.GUNPOWDER, 3), vanilla(() -> Items.IRON_NUGGET, 6));
        job("grenade_40mm", MachineType.Kind.MUNITIONS, () -> ITEMS.get("grenade_40mm").get(), 4, 9, part("cartridge_case", 2), vanilla(() -> Items.GUNPOWDER, 2), mine("warhead", 1));
        job("ammo_belt", () -> ITEMS.get("ammo_belt").get(), 50, 12, part("cartridge_case", 4), vanilla(() -> Items.GUNPOWDER, 5), vanilla(() -> Items.IRON_NUGGET, 10), part("bracket", 1));
        job("ammo_can_50", () -> AMMO_CAN_50.get(), 1, 10, mine("bmg_ammo", 12), plate(Metal.STEEL, 1));
        // ammo
        job("pistol_ammo", () -> ITEMS.get("pistol_ammo").get(), 16, 6, part("cartridge_case", 2), vanilla(() -> Items.GUNPOWDER, 1));
        job("rifle_ammo", () -> ITEMS.get("rifle_ammo").get(), 12, 7, part("cartridge_case", 2), vanilla(() -> Items.GUNPOWDER, 2), vanilla(() -> Items.IRON_NUGGET, 3));
        job("shotgun_shells", () -> ITEMS.get("shotgun_shells").get(), 8, 7, part("cartridge_case", 1), vanilla(() -> Items.GUNPOWDER, 2), vanilla(() -> Items.IRON_NUGGET, 4));
        job("rail_slug", () -> ITEMS.get("rail_slug").get(), 4, 9, plate(Metal.STEEL, 1), vanilla(() -> Items.REDSTONE, 2), vanilla(() -> Items.COPPER_INGOT, 1));
        // missile chain
        job("solid_rocket_motor", MachineType.Kind.MUNITIONS, () -> SOLID_ROCKET_MOTOR.get(), 1, 12, part("motor_casing", 1), part("propellant_charge", 2), part("nozzle", 1));
        job("guidance_unit", MachineType.Kind.MUNITIONS, () -> GUIDANCE_UNIT.get(), 1, 12, part("guidance_housing", 1), part("circuit_board", 1), part("wiring_harness", 1));
        job("warhead", MachineType.Kind.MUNITIONS, () -> WARHEAD.get(), 1, 10, part("explosive_charge", 2), part("nose_cone", 1));
        job("rpg_launcher", () -> RPG_LAUNCHER.get(), 1, 14, part("rifle_barrel", 1), part("receiver", 1), part("trigger_group", 1), part("bracket", 1));
        job("rpg_rocket", MachineType.Kind.MUNITIONS, () -> RPG_ROCKET.get(), 2, 10, mine("solid_rocket_motor", 1), mine("warhead", 1), part("fin_set", 1));
        job("frag_grenade", MachineType.Kind.MUNITIONS, () -> FRAG_GRENADE.get(), 4, 6, part("spring_kit", 1), mine("warhead", 1));
        job("tactical_missile", MachineType.Kind.MUNITIONS, () -> TACTICAL_MISSILE.get(), 1, 20, mine("solid_rocket_motor", 1), mine("guidance_unit", 1), mine("warhead", 1), part("fin_set", 1));
        // here and not in Naval: a price only counts the parts whose jobs come before it
        job("anti_ship_missile", MachineType.Kind.MUNITIONS, () -> net.indcomplex.naval.Naval.ANTI_SHIP_MISSILE.get(), 1, 26, mine("solid_rocket_motor", 2), mine("guidance_unit", 1), mine("warhead", 2), part("fin_set", 2));
        job("cruise_missile", MachineType.Kind.MUNITIONS, () -> net.indcomplex.naval.Naval.CRUISE_MISSILE.get(), 1, 40, mine("solid_rocket_motor", 2), mine("guidance_unit", 2), mine("warhead", 2), part("fin_set", 1), part("circuit_board", 1));   // 043 navy
        // rocket chain
        gradedJob("rocket_engine", MachineType.Kind.ROCKASM, () -> ROCKET_ENGINE.get(), 1, 24, part("combustion_chamber", 1), part("nozzle", 1), part("turbopump_housing", 1), part("injector_plate", 1),
                part("impeller", 1), part("turbine_disk", 1));
        job("fuel_tank", MachineType.Kind.AEROFAB, () -> FUEL_TANK.get(), 1, 14, part("body_panel", 4), part("frame_rail", 1));
        job("avionics_bay", () -> AVIONICS_BAY.get(), 1, 14, part("circuit_board", 2), part("wiring_harness", 2), part("battery_pack", 1), part("bracket", 2));
        job("payload_fairing", MachineType.Kind.AEROFAB, () -> PAYLOAD_FAIRING.get(), 1, 12, part("body_panel", 2), part("heat_shield_panel", 2));
        // 043: only the Satellite Assembly Station builds them
        job("recon_satellite", MachineType.Kind.SATELLITE, () -> RECON_SAT.get(), 1, net.indcomplex.satellite.Satellites.SECONDS, part("solar_panel_frame", 2), part("solar_cell", 6), part("circuit_board", 6), mine("avionics_bay", 1), part("battery_pack", 2), mine("fuel_tank", 1), plate(Metal.ALUMINUM, 4), part("guidance_housing", 2));
        job("comms_satellite", MachineType.Kind.SATELLITE, () -> COMMS_SAT.get(), 1, net.indcomplex.satellite.Satellites.SECONDS, part("solar_panel_frame", 2), part("solar_cell", 6), part("circuit_board", 4), mine("avionics_bay", 1), part("battery_pack", 2), mine("fuel_tank", 1), plate(Metal.ALUMINUM, 4), part("wiring_harness", 2));
        job("gps_satellite", MachineType.Kind.SATELLITE, () -> GPS_SAT.get(), 1, net.indcomplex.satellite.Satellites.SECONDS, part("solar_panel_frame", 2), part("solar_cell", 6), part("circuit_board", 5), mine("avionics_bay", 1), part("battery_pack", 2), mine("fuel_tank", 1), plate(Metal.ALUMINUM, 4), part("gear", 2));
        Jobs.retire(new Job("orbital_rocket", () -> ORBITAL_ROCKET.get(), 1, MachineType.Kind.ROCKASM, 1, List.of(mine("rocket_engine", 2), mine("fuel_tank", 3), mine("avionics_bay", 1), mine("payload_fairing", 1)), 800, null, false));   // 043: a cell that is on one finishes it; keeps its price
    }
}
