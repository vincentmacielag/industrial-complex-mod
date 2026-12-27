/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.core.Reg;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.Prices;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;
import java.util.Map;

public final class AirMake {
    private AirMake() {}

    /** Made on the way: truck, antenna face, computer, tube, turning ring. */
    public static final String CHASSIS = "heavy_truck_chassis", ANTENNA = "antenna_panel", PROCESSOR = "radar_processor", CANISTER = "launch_canister", TURNTABLE = "launcher_turntable";
    public static final List<String> PARTS = List.of(CHASSIS, ANTENNA, PROCESSOR, CANISTER, TURNTABLE);
    /** The big orders with places of their own on the board. */
    public static final List<String> UNITS = List.of("radar_dish", "sam_launcher", AirDef.BATTERY, AirDef.ARRAY_RADAR, AirDef.INTERCEPTOR);
    /** Control room things: ordinary orders, and customers come back for them. */
    public static final List<String> ROOM = List.of(AirDef.STATION, AirDef.WALL, AirDef.CHAIR, AirDef.CABINET);

    public static final DeferredItem<Item> CHASSIS_ITEM = part(CHASSIS, 1), ANTENNA_ITEM = part(ANTENNA, 64), PROCESSOR_ITEM = part(PROCESSOR, 64),
            CANISTER_ITEM = part(CANISTER, 16), TURNTABLE_ITEM = part(TURNTABLE, 16);
    private static DeferredItem<Item> part(String id, int stack) { return Reg.item(id, p -> new Item(p.stacksTo(stack)), Reg.Tab.PARTS); }

    /** What one costs ready-made: delivered and set up, a missile loaded. Buyers of the item pay far less. */
    static final Map<String, Long> ASK = Map.of("radar_dish", 45_000L, "sam_launcher", 75_000L, AirDef.BATTERY, 550_000L, AirDef.ARRAY_RADAR, 750_000L, AirDef.STOLB, 250_000L, AirDef.STOLB_RADAR, 190_000L, AirDef.INTERCEPTOR, 28_000L, "interceptor_e", 24_000L);
    /** An order offers this share of the ready-made price (low and high roll), never more than MOST, whatever the market does. */
    public static final double LOW = 0.68, HIGH = 0.80, MOST = 0.82;

    /** The ready-made price of one, 0 = not an air defense thing. */
    public static long readyMade(String id) {
        if (!id.startsWith("indcomplex:")) return 0;
        String path = id.substring(11);
        return ROOM.contains(path) ? Prices.base(id) * AirSpots.ROOM_FACTOR : ASK.getOrDefault(path, 0L);
    }

    /** What an order for this many offers, 0 = not ours. roll 0..1 = where it falls between LOW and HIGH; more = a market event on top. */
    public static long budget(String id, int qty, double roll, double more) {
        long ask = readyMade(id);
        if (ask <= 0) return 0;
        double share = Math.min(MOST, (LOW + (HIGH - LOW) * Math.max(0, Math.min(1, roll))) * more), pay = ask * share * qty;
        long step = pay > 5000 ? 100 : 5;
        return Math.max(step, (long) Math.floor(pay / step) * step);
    }

    static void init() {
        net.indcomplex.economy.ProductLine.airdefRoom();
        Contracts.addPool(AirDef.BATTERY, 1, 1, "fdpa", 4, -1);
        Contracts.addPool(AirDef.ARRAY_RADAR, 1, 1, "ironvale_defense", 4, -1);
        Contracts.addPool(AirDef.INTERCEPTOR, 4, 8, "ironvale_defense", 3, -1);
        Contracts.addPool(AirDef.WALL, 1, 2, "fdpa", 2, -1);
        Contracts.addPool(AirDef.STATION, 2, 6, "fdpa", 2, -1);
        Contracts.addPool(AirDef.CABINET, 2, 6, "ironvale_defense", 1, -1);
        Contracts.addPool(AirDef.CHAIR, 4, 12, "ironvale_defense", 1, -1);
    }
}
