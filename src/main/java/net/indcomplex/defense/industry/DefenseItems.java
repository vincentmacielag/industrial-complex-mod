/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense.industry;

import net.indcomplex.core.Reg;
import net.indcomplex.tank.Tank;
import net.indcomplex.vehicles.VehicleItem;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 043 defense_industry: registers the 15 shared intermediate defense components, the missing armored_truck item,
 * and the Eastern & new Western defense hardware items (zero duplicate ids).
 */
public final class DefenseItems {
    private DefenseItems() {}

    /** The 15 shared intermediate defense components (Section 1a). */
    public static final List<String> COMPONENT_IDS = List.of(
            "heavy_engine_pack", "track_set", "wheel_drive_set", "rotor_gearbox",
            "armored_hull", "armored_turret", "heavy_gun", "autocannon",
            "fire_control_set", "seeker_head", "laser_unit", "compact_radar",
            "mission_computer", "weapon_station_set", "cockpit_set"
    );

    public static final Map<String, DeferredItem<Item>> COMPONENTS = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<Item>> UNITS = new LinkedHashMap<>();

    static {
        for (String id : COMPONENT_IDS) {
            int maxStack = (id.equals("armored_hull") || id.equals("armored_turret") || id.equals("cockpit_set") || id.equals("laser_unit")) ? 8 : 16;
            COMPONENTS.put(id, Reg.item(id, p -> new DefensePartItem(p.stacksTo(maxStack)), Reg.Tab.PARTS));
        }
    }

    // Missing item for existing CashTruck entity ("armored_truck")
    public static final DeferredItem<VehicleItem> ARMORED_TRUCK = Reg.item("armored_truck", p -> new VehicleItem(Vehicles.CASH_TRUCK, p), Reg.Tab.DEFENSE);

    // Eastern tank & carrier (placeable via VehicleItem using Tank/APC entities) + new Western/Eastern ground units
    public static final DeferredItem<VehicleItem> TANK_E = Reg.item("tank_e", p -> new VehicleItem(Tank.TANK, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<VehicleItem> CARRIER_E = Reg.item("carrier_e", p -> new VehicleItem(Vehicles.APC, p), Reg.Tab.DEFENSE);

    public static final DeferredItem<Item> IFV_W = unit("ifv_w", 1, "Western tracked fighting vehicle (Catamount)");
    public static final DeferredItem<Item> IFV_E = unit("ifv_e", 1, "Eastern tracked fighting vehicle (Dornik)");
    public static final DeferredItem<Item> MRAP_W = unit("mrap_w", 1, "Western armored patrol truck (Anvil)");
    public static final DeferredItem<Item> MRAP_E = unit("mrap_e", 1, "Eastern armored patrol truck (Kamen)");
    public static final DeferredItem<Item> SHORAD_W = unit("shorad_w", 1, "Western mobile air defense vehicle (Kingbird)");
    public static final DeferredItem<Item> SHORAD_E = unit("shorad_e", 1, "Eastern tracked air defense vehicle (Strazhar)");
    public static final DeferredItem<Item> LASER_W = unit("laser_w", 1, "Western directed-energy air defense vehicle (Lantern)");

    // Eastern air defense, missiles, shoulder launcher, and heavy mount
    public static final DeferredItem<Item> INTERCEPTOR_E = unit("interceptor_e", 8, "Eastern long-range air defense interceptor");
    public static final DeferredItem<Item> SHORT_MISSILE_E = unit("short_missile_e", 8, "Eastern short-range infrared missile");
    public static final DeferredItem<Item> AIR_MISSILE_E = unit("air_missile_e", 8, "Eastern air-to-air missile");
    public static final DeferredItem<Item> ANTI_SHIP_MISSILE_E = unit("anti_ship_missile_e", 4, "Eastern anti-ship missile");
    public static final DeferredItem<Item> ATGM_MISSILE_E = unit("atgm_missile_e", 8, "Eastern Zherlo guided anti-armor missile");
    public static final DeferredItem<Item> MANPADS_E = unit("manpads_e", 1, "Eastern shoulder-fired missile launcher");
    public static final DeferredItem<Item> HEAVY_MG_E = unit("heavy_mg_e", 1, "Eastern 12.7 mm heavy machine gun");
    public static final DeferredItem<Item> RADAR_DISH_E = unit("radar_dish_e", 1, "Eastern early-warning radar dish");
    public static final DeferredItem<Item> AA_GUN_E = unit("aa_gun_e", 1, "Eastern twin-barrel anti-aircraft gun");

    // Western & Eastern aircraft items (Section 2d)
    public static final DeferredItem<Item> JET_LIGHT_W = unit("jet_light_w", 1, "Western light multirole fighter (Redtail)");
    public static final DeferredItem<Item> JET_LIGHT_E = unit("jet_light_e", 1, "Eastern light interceptor fighter (Vetra)");
    public static final DeferredItem<Item> JET_MEDIUM_E = unit("jet_medium_e", 1, "Eastern twin-engine heavy fighter (Grozna)");
    public static final DeferredItem<Item> JET_STRIKE_W = unit("jet_strike_w", 1, "Western stealth strike fighter (Halberd)");
    public static final DeferredItem<Item> JET_STEALTH_E = unit("jet_stealth_e", 1, "Eastern stealth interceptor (Cernik)");
    public static final DeferredItem<Item> HELI_ATTACK_E = unit("heli_attack_e", 1, "Eastern armored attack helicopter");
    public static final DeferredItem<Item> HELI_TRANSPORT_E = unit("heli_transport_e", 1, "Eastern heavy transport helicopter");

    private static DeferredItem<Item> unit(String id, int stack, String desc) {
        DeferredItem<Item> it = Reg.item(id, p -> new DefenseUnitItem(desc, p.stacksTo(stack)), Reg.Tab.DEFENSE);
        UNITS.put(id, it);
        return it;
    }

    /** Ensures class static fields register items during module init. */
    static void init() {}

    public static final class DefensePartItem extends Item {
        DefensePartItem(Properties p) { super(p); }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
            tip.add(Component.literal("Defense industry assembly component").withStyle(ChatFormatting.GRAY));
        }
    }

    public static final class DefenseUnitItem extends Item {
        private final String desc;
        DefenseUnitItem(String desc, Properties p) { super(p); this.desc = desc; }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
            tip.add(Component.literal(desc).withStyle(ChatFormatting.GRAY));
        }
    }
}
