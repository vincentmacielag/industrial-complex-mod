/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;

public final class AirDef {
    private AirDef() {}
    public static final String LANE = "airdef";
    public static final String ARRAY_RADAR = "array_radar", BATTERY = "missile_battery", INTERCEPTOR = "interceptor_missile",
            STOLB_RADAR = "sam_radar_e", STOLB = "sam_long_e",
            STATION = "airdef_station", WALL = "airdef_wall", CHAIR = "ops_chair", CABINET = "ops_cabinet", FILLER = "airdef_filler";
    /** The building whose rooms get the furniture spots and which counts as a control center, in all its looks. */
    public static final String CENTER = "command_center_hall", CENTER_NAME = "Command Center Hall";   // the name the Builders app shows

    public static final int DISH_RANGE = 240, ARRAY_RANGE = 640, ARRAY_HALF_SECTOR = 60;
    public static final int BATTERY_RANGE = 420, BATTERY_MIN = 30, BATTERY_LINK = 192, BATTERY_ROUNDS = 8, BATTERY_COOLDOWN = 60;
    // 043 milbases: Eastern long-range battery (Stolb — S-300/S-400 inspired): cheaper & faster/longer shot, worse radar/stealth/low-alt/lock/reload/decoy
    public static final int STOLB_RADAR_RANGE = 480, STOLB_HALF_SECTOR = 55, STOLB_LOW_ALT = 28;
    public static final double STOLB_LOW_MUL = 0.60, STOLB_STEALTH = 0.18, STOLB_MISS_MUL = 1.5, STOLB_SPEED = 5.2;
    public static final int STOLB_RANGE = 440, STOLB_MIN = 35, STOLB_LINK = 192, STOLB_ROUNDS = 4, STOLB_COOLDOWN = 90, STOLB_MAX_TARGETS = 2;
    public static final int SAM_RANGE = 160, SAM_LINKED_RANGE = 230, SAM_MIN = 22, SAM_LINK = 128, SAM_ROUNDS = 4, SAM_COOLDOWN = 140;
    /** nation SAMs whose base has lost its dish */
    public static final int BASE_BLIND_RANGE = 70;
    public static final int RELOAD_TICKS = 200, SWEEP_TICKS = 20, LOST_TICKS = 200, WARN_TICKS = 200, ENGAGE_ZONE = 240, PLAYER_ZONE = 160;
    public static final int MAX_UNITS = 24, MAX_SHOTS = 24, MAX_CONTACTS = 48, SPOTS = 8;
    public static final double STEALTH = 0.3;
    public static final float BATTERY_DAMAGE = 120f, SAM_DAMAGE = 45f;
    public static final String SAM_ROUND_ITEM = "manpads_missile";

    /** set by the self-check only */
    static boolean testOff;
    public static boolean on() { return !testOff && net.indcomplex.core.Lanes.on(LANE); }
    public static final String OFF_TEXT = "Air defense is switched off on this server right now.";

    /** True while this base still has its dish, or never had one on record. Called by the nation SAM's target search. */
    public static boolean baseSees(ServerLevel lv, BlockPos sam) {
        if (!on() || lv != lv.getServer().overworld()) return true;
        var site = net.indcomplex.military.MilData.get(lv).nearest(sam, 220);
        if (site == null || site.dishes.isEmpty()) return true;
        for (BlockPos p : site.dishes)   // a dish on land that is not loaded still counts as standing
            if (!net.indcomplex.core.ChunkGate.has(lv, p) || lv.getBlockState(p).is(net.indcomplex.military.Mil.RADAR.get())) return true;
        return false;
    }

    // ---- used goods: what a spot or a station sold comes back as an item that no order takes, else buying here and handing over there would be endless money
    private static final String USED = "airdef_used";
    public static net.minecraft.world.item.ItemStack used(net.minecraft.world.item.ItemStack s) {
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, s, t -> t.putBoolean(USED, true));
        s.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(java.util.List.of(net.minecraft.network.chat.Component.literal("Used. Orders do not take it."))));
        return s;
    }
    public static boolean isUsed(net.minecraft.world.item.ItemStack s) {
        var d = s.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        return d != null && d.contains(USED);
    }

    public static void init(IEventBus modBus) {
        AirDefBlocks.init(modBus);
        modBus.addListener(AirDefNet::register);
        AirDefServer.init();
        RadarStation.init();   // 043 radarstation
        AirSpots.init();
        AirMap.init();
    }
}
