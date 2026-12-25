/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Big {
    private Big() {}

    public static final String ANVIL = "anvil", ARGOSY = "argosy";
    public static final String METHANE = "indcomplex:liquid_methane";
    public static final long METHANE_PRICE = 80;
    public static final String TOWER = "tower_section", ARM = "catch_arm";
    public static final long TOWER_PRICE = 3_000, ARM_PRICE = 12_000;
    /** Flight plans. ASCENT: launch, hot staging, booster catch, ship to orbit, deploy. RETURN: the ship comes home. */
    public static final String ASCENT = "big_ascent", RETURN = "argosy_return";
    /** Models: body 0/1/2 of the ascent are stack, booster, ship; body 0 of the return is the ship. */
    public static final String MODEL_STACK = "anvil_stack", MODEL_BOOSTER = "anvil_booster", MODEL_SHIP = "argosy_ship";

    /** Event names. ignition, liftoff, max_q, meco, separation, deploy, landing_burn, abort, ascent_fail, booster_lost and done keep their Heron meaning. */
    public static final String HOT_STAGING = "hot_staging", BOOSTBACK = "boostback", ARMS_OPEN = "arms_open", ARMS_CLOSE = "arms_close",
            CATCH = "catch", IN_ORBIT = "in_orbit", ENTRY = "entry", FLIP = "flip", SHIP_LOST = "ship_lost";

    /** Government "Heavy deploy". Pay = fee + 1.1 x propellant; no part is used up (SPLIT.md has the numbers). */
    public static final String HEAVY = "heavy";
    public static final long HEAVY_FEE = 1_000_000;

    public static final int STACK_OXYGEN = 36, STACK_METHANE = 10;
    public static final int BUILD_TICKS_ANVIL = 20 * 60 * 10, BUILD_TICKS_ARGOSY = 20 * 60 * 6;

    private static Map<String, Integer> m(Object... kv) {
        Map<String, Integer> o = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) o.put("indcomplex:" + kv[i], (Integer) kv[i + 1]);
        return java.util.Collections.unmodifiableMap(o);
    }
    public static final Map<String, Integer> ANVIL_KIT = m("rocket_engine", 11, "hv_turbopump", 11, "welded_hull_section", 16,
            "titanium_plate", 32, "servo_pack", 8, "avionics_bay", 2);
    public static final Map<String, Integer> ARGOSY_KIT = m("rocket_engine", 2, "regen_nozzle", 2, "welded_hull_section", 10,
            "heat_shield_panel", 24, "servo_pack", 4, "avionics_bay", 2);
    /** Parts Atlas also sells into a big rocket's record (never as items). */
    public static final List<String> ATLAS = List.of("indcomplex:hv_turbopump", "indcomplex:regen_nozzle");

    public static boolean isBig(String type) { return ANVIL.equals(type) || ARGOSY.equals(type); }
    public static boolean isShip(Vehicle v) { return ARGOSY.equals(v.type); }
    public static boolean isProfile(String profile) { return ASCENT.equals(profile) || RETURN.equals(profile); }

    /** The stack's propellant sits with the Anvil. Kerosene 0 is listed because older code reads that key. */
    public static Map<String, Integer> propellant(String type) {
        Map<String, Integer> o = new LinkedHashMap<>();
        o.put(Kits.OXYGEN, ANVIL.equals(type) ? STACK_OXYGEN : 0);
        o.put(METHANE, ANVIL.equals(type) ? STACK_METHANE : 0);
        o.put(Kits.KEROSENE, 0);
        return o;
    }
    public static int methane(Vehicle v) { return v.extra.getInt("methane"); }
    public static void setMethane(Vehicle v, int n) { v.extra.putInt("methane", Math.max(0, n)); }

    public static boolean inOrbit(Vehicle ship) { return ship.state == Vehicle.State.FLYING && ship.extra.getBoolean("orbit"); }
    public static void setInOrbit(Vehicle ship, boolean orbit) {
        if (orbit) { ship.state = Vehicle.State.FLYING; ship.restPos = null; ship.extra.putBoolean("orbit", true); }
        else ship.extra.remove("orbit");     // the caller sets the next state
    }

    /** The owner's ship homed on this mount (in orbit or not), or null. Changes nothing. */
    public static Vehicle ship(SpaceData d, BlockPos mount, String owner) {
        for (Vehicle v : d.vehicles.values()) if (isShip(v) && v.owner.equals(owner) && v.mountPos.equals(mount)) return v;
        return null;
    }

    // ------------------------------------------------------------------ switch and start
    /** Off = no new builds, deliveries, launches or offers for big rockets; records stay and running flights finish. */
    public static boolean on() { return Space.enabled() && Lanes.on("big"); }
    public static final String OFF = "The big rockets are switched off on this server. Everything you own stays where it is.";

    public static DeferredItem<Item> LIQUID_METHANE;

    public static void init() {
        LIQUID_METHANE = Reg.item("liquid_methane", Reg.Tab.MATERIALS);
        Shops.price(METHANE, METHANE_PRICE, Shops.MATERIAL);   // sold by Bedrock Builders through the MATERIAL rule
        net.indcomplex.space.flight.big.BigInit.init();
    }
}
