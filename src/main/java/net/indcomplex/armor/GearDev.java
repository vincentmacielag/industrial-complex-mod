/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.armor;

import net.indcomplex.IndComplex;
import net.minecraft.commands.Commands;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class GearDev {
    private GearDev() {}
    private static final String[] IDS = {"ballistic_helmet", "ballistic_vest", "ballistic_pants", "ballistic_boots", "tactical_helmet", "tactical_carrier", "tactical_pants", "tactical_boots",
            "eod_helmet", "eod_chestplate", "eod_leggings", "eod_boots", "exo_helmet", "exo_chestplate", "exo_leggings", "exo_boots", "power_cell", "charging_station",
            "service_pistol", "heavy_revolver", "smg", "carbine", "assault_rifle", "battle_rifle", "marksman_rifle", "bolt_sniper", "shotgun", "light_machine_gun", "rail_rifle", "bullpup_rifle", "anti_materiel_rifle", "grenade_launcher", "combat_shotgun", "minigun", "manpads", "heavy_mg_50cal", "rpg_launcher",
            "pistol_ammo", "magnum_ammo", "rifle_ammo", "sniper_ammo", "shotgun_shells", "rail_slug", "red_dot_sight", "holo_sight", "scope_4x", "scope_8x", "suppressor", "compensator",
            "vertical_grip", "laser_module", "extended_mag"};

    @SubscribeEvent
    public static void cmds(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("gearprices").requires(s -> s.hasPermission(2)).executes(c -> {
            for (String id : IDS) {
                String full = "indcomplex:" + id;
                var ex = net.indcomplex.core.Shops.EXTRA.get(full);
                IndComplex.LOG.info("GEARPRICE {} base={} cat={} shopsExtra={} exists={}", id, net.indcomplex.economy.Prices.base(full), net.indcomplex.economy.Prices.cat(full),
                        ex == null ? "-" : ex.toString(), net.indcomplex.economy.Prices.exists(full));
            }
            return 1;
        }));
    }
}
