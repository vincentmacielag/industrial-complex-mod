/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.company;

import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.UUID;

/** The kinds of company. A kind never locks anything: it adds a label, a logo line, type orders and a hook for other modules. */
public final class CompanyTypes {
    private CompanyTypes() {}

    /** id "" is a general company (every company from before this version). items: what type orders ask for. */
    public record Type(String id, String label, List<String> items) {}

    public static final List<Type> ALL = List.of(
            new Type("", "General", List.of()),
            new Type("machining", "Machine shop", List.of()),
            new Type("pharma", "Pharmaceutical", List.of("painkillers", "antidote", "trauma_kit", "knee_implant", "titanium_fixation_pin",
                    "allergy_tablets", "rehydration_salts", "saline_vials", "vaccine_vials", "injector_pens")),
            new Type("space", "Space", List.of("nose_cone", "fin_set", "airframe_tube_set", "solar_panel_frame", "titanium_lattice_bracket")),
            new Type("shipping", "Shipping", List.of()),
            new Type("aerospace", "Aircraft", List.of("wing_spar_assembly", "wing_skin_panel", "compressor_blade_set", "nacelle_cowling", "cabin_interior_kit")),
            new Type("chip", "Tech company", List.of("connector_set", "electronics_enclosure", "camera_module", "sensor_suite", "flight_controller",
                    "graphics_card", "boxed_cpu", "ram_kit", "laptop", "gaming_desktop", "workstation", "desktop_computer", "compute_server")),
            new Type("energy", "Energy", List.of("power_cell", "generator_set_m", "gas_blade_set_m", "nozzle_ring_m")),
            new Type("marine", "Shipbuilding", List.of("welded_hull_section", "propeller", "hull_plate", "marine_engine")),
            new Type("auto", "Automotive", List.of("brake_rotor", "flywheel", "gearbox_housing", "roll_cage_tubes", "vehicle_fender")),
            new Type("retail", "Retail", List.of("gear_fidget", "desk_dragon", "rocket_model")),
            new Type("security", "Private security", List.of()));   // 042 milbase: works through its bases and contracts

    public static Type byId(String id) {
        if ("holding".equals(id)) return new Type("holding", "Parent company", List.of());
        for (Type t : ALL) if (t.id.equals(id)) return t;
        return ALL.get(0);
    }
    /** The kinds a player can pick now. */
    public static List<Type> offered() { return net.indcomplex.core.Lanes.on("milbase") ? ALL : ALL.stream().filter(t -> !t.id.equals("security")).toList(); }
    public static boolean exists(String id) { for (Type t : ALL) if (t.id.equals(id)) return true; return false; }

    /** The kind of one company ("" = general). */
    public static String typeOf(MinecraftServer s, String bizId) { return CompanyData.get(s).type(bizId); }
    /** Does the player belong to any company of this kind? */
    public static boolean has(MinecraftServer s, UUID player, String type) {
        CompanyData cd = CompanyData.get(s);
        for (var b : net.indcomplex.business.BizData.get(s).of(player)) if (cd.type(b.id).equals(type)) return true;
        return false;
    }
}
