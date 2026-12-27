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

    // Eastern tank & carrier (placeable via DefenseUnitItem with synced modelId) + new Western/Eastern ground units
    public static final DeferredItem<Item> TANK_E = unitAir("tank_e", "Eastern main battle tank (Tverd)", Tank.TANK, "indc_ground:tank_e");
    public static final DeferredItem<Item> CARRIER_E = unitAir("carrier_e", "Eastern armored personnel carrier", Vehicles.APC, "indc_ground:carrier_e");

    public static final DeferredItem<Item> IFV_W = unitAir("ifv_w", "Western tracked fighting vehicle (Catamount IFV)", Vehicles.APC, "indc_ground:ifv_w");
    public static final DeferredItem<Item> IFV_E = unitAir("ifv_e", "Eastern tracked fighting vehicle (Dornik IFV)", Vehicles.APC, "indc_ground:ifv_e");
    public static final DeferredItem<Item> MRAP_W = unitAir("mrap_w", "Western armored patrol truck (Anvil MRAP)", Vehicles.APC, "indc_ground:mrap_w");
    public static final DeferredItem<Item> MRAP_E = unitAir("mrap_e", "Eastern armored patrol truck (Kamen MRAP)", Vehicles.APC, "indc_ground:mrap_e");
    public static final DeferredItem<Item> SHORAD_W = unitAir("shorad_w", "Western mobile air defense vehicle (Kingbird SHORAD)", Vehicles.APC, "indc_ground:shorad_w");
    public static final DeferredItem<Item> SHORAD_E = unitAir("shorad_e", "Eastern tracked air defense vehicle (Strazhar SHORAD)", Vehicles.APC, "indc_ground:shorad_e");
    public static final DeferredItem<Item> LASER_W = unitAir("laser_w", "Western directed-energy air defense vehicle (Lantern DE-SHORAD)", Vehicles.APC, "indc_ground:laser_w");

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

    public static final DeferredItem<Item> JET_LIGHT_W = unitAir("jet_light_w", "Western light multirole fighter (F-16C)", Vehicles.JET, "indc_air:jet_light_w");
    public static final DeferredItem<Item> JET_LIGHT_E = unitAir("jet_light_e", "Eastern light interceptor fighter (MiG-29)", Vehicles.JET, "indc_air:jet_light_e");
    public static final DeferredItem<Item> JET_MEDIUM_E = unitAir("jet_medium_e", "Eastern twin-engine heavy fighter (Su-27)", Vehicles.JET, "indc_air:jet_medium_e");
    public static final DeferredItem<Item> JET_STRIKE_W = unitAir("jet_strike_w", "Western stealth strike fighter (F-35A)", Vehicles.STEALTH, "indc_air:jet_strike_w");
    public static final DeferredItem<Item> JET_STEALTH_E = unitAir("jet_stealth_e", "Eastern stealth interceptor (J-20)", Vehicles.STEALTH, "indc_air:jet_stealth_e");
    public static final DeferredItem<Item> HELI_ATTACK_E = unitAir("heli_attack_e", "Eastern armored attack helicopter", Vehicles.ATTACK_HELI, "indc_air:heli_attack_e");
    public static final DeferredItem<Item> HELI_TRANSPORT_E = unitAir("heli_transport_e", "Eastern heavy transport helicopter", Vehicles.TRANSPORT_HELI, "indc_air:heli_transport_e");

    public static final DeferredItem<Item> BOMBER_STEALTH_W = unitAir("bomber_stealth_w", "Western flying-wing stealth strategic bomber (B-2 Spirit)", Vehicles.STEALTH, "indc_air:bomber_stealth_w");
    public static final DeferredItem<Item> BOMBER_FAST_W = unitAir("bomber_fast_w", "Western variable-sweep supersonic bomber (B-1B Lancer)", Vehicles.JET, "indc_air:bomber_fast_w");
    public static final DeferredItem<Item> BOMBER_HEAVY_W = unitAir("bomber_heavy_w", "Western long-range heavy strategic bomber (B-52H)", Vehicles.JET, "indc_air:bomber_heavy_w");
    public static final DeferredItem<Item> BOMBER_FAST_E = unitAir("bomber_fast_e", "Eastern supersonic heavy bomber (Tu-160)", Vehicles.JET, "indc_air:bomber_fast_e");
    public static final DeferredItem<Item> BOMBER_HEAVY_E = unitAir("bomber_heavy_e", "Eastern turboprop strategic bomber (Tu-95)", Vehicles.JET, "indc_air:bomber_heavy_e");

    private static DeferredItem<Item> unit(String id, int stack, String desc) {
        DeferredItem<Item> it = Reg.item(id, p -> new DefenseUnitItem(desc, null, null, p.stacksTo(stack)), Reg.Tab.DEFENSE);
        UNITS.put(id, it);
        return it;
    }
    private static DeferredItem<Item> unitAir(String id, String desc, java.util.function.Supplier<? extends net.minecraft.world.entity.EntityType<? extends net.indcomplex.vehicles.VehicleBase>> type, String airTag) {
        DeferredItem<Item> it = Reg.item(id, p -> new DefenseUnitItem(desc, type, airTag, p.stacksTo(1)), Reg.Tab.DEFENSE);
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
        private final java.util.function.Supplier<? extends net.minecraft.world.entity.EntityType<? extends net.indcomplex.vehicles.VehicleBase>> spawnType;
        private final String spawnTag;
        DefenseUnitItem(String desc, java.util.function.Supplier<? extends net.minecraft.world.entity.EntityType<? extends net.indcomplex.vehicles.VehicleBase>> spawnType, String spawnTag, Properties p) {
            super(p); this.desc = desc; this.spawnType = spawnType; this.spawnTag = spawnTag;
        }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
            tip.add(Component.literal(desc).withStyle(ChatFormatting.GRAY));
        }
        @Override public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (spawnType == null) return super.use(level, player, hand);
            var hit = getPlayerPOVHitResult(level, player, net.minecraft.world.level.ClipContext.Fluid.NONE);
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return net.minecraft.world.InteractionResultHolder.pass(stack);
            if (!level.isClientSide) {
                var v = spawnType.get().create(level);
                if (v == null) return net.minecraft.world.InteractionResultHolder.fail(stack);
                var p = hit.getLocation();
                v.moveTo(p.x, p.y + 0.05, p.z, player.getYRot(), 0);
                for (int i = 0; i < 4 && !level.noCollision(v, v.getBoundingBox().deflate(0.05)); i++) v.moveTo(p.x, v.getY() + 0.5, p.z, player.getYRot(), 0);
                if (!level.noCollision(v, v.getBoundingBox().deflate(0.05))) return net.minecraft.world.InteractionResultHolder.fail(stack);
                if (spawnTag != null && !spawnTag.isEmpty()) {
                    v.addTag(spawnTag);
                    int col = spawnTag.indexOf(':');
                    v.setModelId(col >= 0 ? spawnTag.substring(col + 1) : spawnTag);
                }
                float h = VehicleItem.storedHealth(stack);
                if (h >= 0) v.setHealth(h);
                var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                if (data != null && data.copyTag().getBoolean("Army")) v.addTag(net.indcomplex.vehicles.VehicleBase.ARMY_TAG);
                v.onPlaced(player);
                v.defenseOrigin = DefenseOrigin.originOf(stack);
                level.addFreshEntity(v);
                level.gameEvent(player, net.minecraft.world.level.gameevent.GameEvent.ENTITY_PLACE, p);
                if (!player.getAbilities().instabuild) stack.shrink(1);
            }
            player.awardStat(net.minecraft.stats.Stats.ITEM_USED.get(this));
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
    }
}
