/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.underworld.Fac;
import net.indcomplex.underworld.Hot;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class Pharma {
    private Pharma() {}
    public static final String PHARMACY = "citycare_pharmacy", DEALERS = "street_dealers";

    public static void init(IEventBus modBus) {
        Meds.init();
        PharmaBlocks.items();
        hotGoods();
        // companies
        Companies.register(PHARMACY, "CityCare Pharmacy", Companies.Kind.SUPPLIER, "chemist", "medications: painkillers, antidotes, quick heals, shots, trauma kits");
        Companies.register(DEALERS, "Street Dealer", Companies.Kind.TRADER, "trader_smuggler", "street-grade stims and adrenaline (illegal)");
        Companies.register("halvorsen_biologics", "Halvorsen Biologics", Companies.Kind.ISSUER, "exec", "bioreactors, chromatography columns, vessel shells");
        Companies.register("meridian_pharma", "Meridian Pharma", Companies.Kind.ISSUER, "exec", "tablet presses, blister packers, medication batches");
        Companies.register("calloway_therapeutics", "Calloway Therapeutics", Companies.Kind.ISSUER, "exec", "lyophilizers, sterile filling lines, sanitary valves");
        Companies.register("kestrel_biosciences", "Kestrel Biosciences", Companies.Kind.ISSUER, "exec", "cleanroom air handlers, centrifuges, HEPA banks, control cabinets");
        Shops.IN_PERSON_ONLY.add(PHARMACY); Shops.IN_PERSON_ONLY.add(DEALERS);
        Shops.SELLERS.put(PHARMACY, (id, day) -> id.startsWith("indcomplex:") && Meds.LEGAL.contains(id.substring(11)) ? 1.0 : 0);
        Shops.SELLERS.put(DEALERS, (id, day) -> id.startsWith("indcomplex:") && Meds.STREET.contains(id.substring(11)) ? 1.0 : 0);
        // equipment, jobs, contracts
        PharmaJobs.load();
        PharmaJobs.meds();
        PharmaJobs.economy();
        PharmaTick.init();
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> PharmaCommands.register(e));
    }

    /** Stolen pharma goods: only crime fences buy them. */
    private static void hotGoods() {
        hot("rx_stock", "hot_rx_stock", "Diverted prescription stock", 1800);
        hot("pharma", "hot_pharma", "Stolen pharmaceuticals", 4800);
        hot("pharma_data", "hot_pharma_data", "Research data drives", 9000);
        hot("prototype", "hot_prototype", "Prototype compound", 14000);
        for (Fac f : Fac.ALL.values()) {
            double m = switch (f.id()) { case "sol_negro" -> 1.4; case "black_ledger" -> 1.3; case "iron_street" -> 1.2; case "tidewater" -> 1.25; case "dust_reckoning" -> 1.1; default -> 0.9; };
            f.wants().put("rx_stock", m); f.wants().put("pharma", m); f.wants().put("pharma_data", m * 0.95); f.wants().put("prototype", m);
        }
    }
    private static void hot(String key, String id, String label, long value) {
        Hot.VALUE.put(key, value); Hot.LABEL.put(key, label);
        Hot.ITEMS.put(key, Reg.item(id, p -> new Hot.Goods(p, key, value), new Item.Properties().stacksTo(16), Reg.Tab.ECONOMY));
    }
}
