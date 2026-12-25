/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aero;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.machine.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** Op test commands: /indc aero give <set> | finish <pos> | test <machine> [job] | lotbypass. */
final class AeroCommands {
    private AeroCommands() {}

    static void register(RegisterCommandsEvent e) {
        var word = StringArgumentType.word();
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("aero")
                .then(Commands.literal("give").then(Commands.argument("set", word).executes(c -> give(c.getSource(), StringArgumentType.getString(c, "set")))))
                .then(Commands.literal("finish").executes(c -> finish(c.getSource(), BlockPos.containing(c.getSource().getPosition())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> finish(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos")))))
                .then(Commands.literal("test").then(Commands.argument("machine", word).executes(c -> test(c.getSource(), StringArgumentType.getString(c, "machine"), ""))
                        .then(Commands.argument("job", word).executes(c -> test(c.getSource(), StringArgumentType.getString(c, "machine"), StringArgumentType.getString(c, "job"))))))
                .then(Commands.literal("lotbypass").executes(c -> {
                    AeroGate.bypass = !AeroGate.bypass;
                    c.getSource().sendSuccess(() -> Component.literal("Aero lot check " + (AeroGate.bypass ? "OFF (any lot works)" : "ON")), true);
                    return 1;
                }))));
    }

    private static Item item(String id) { return AeroJobs.lookup(id); }
    private static void put(ServerPlayer p, String id, int n) {
        Item it = item(id);
        if (it == null || it == net.minecraft.world.item.Items.AIR) return;
        while (n > 0) { int k = Math.min(n, 64); ItemHandlerHelper.giveItemToPlayer(p, new ItemStack(it, k)); n -= k; }
    }

    static int give(CommandSourceStack src, String set) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        switch (set) {
            case "machines" -> { for (MachineType t : MachineType.values()) if (t.ordinal() >= MachineType.DSX_CASTING_CELL.ordinal()) put(p, t.id, 1); }
            case "robots" -> { put(p, "welding_robot", 2); put(p, "aircraft_assembly_robot", 2); }
            case "materials" -> { for (String m : new String[]{"titanium", "inconel", "aluminum", "nickel", "steel"}) { put(p, m + "_ingot", 64); put(p, m + "_plate", 64); } }
            case "jet" -> { // every part of one turbofan, as parts
                put(p, "turbine_main_shaft", 1); put(p, "jet_turbine_disk", 3); put(p, "sc_turbine_blades", 3); put(p, "engine_bearing_set", 1);
                put(p, "blisk_rotor", 3); put(p, "compressor_blade_set", 2); put(p, "combustor_liner", 1); put(p, "fuel_nozzle_set", 1);
                put(p, "fan_blade_ti", 2); put(p, "fan_blade_cf", 2); put(p, "compressor_case", 2); put(p, "nacelle_cowling", 2); put(p, "fadec_controller", 2); put(p, "jet_fuel_barrel", 8);
            }
            case "rocket" -> {
                put(p, "hv_combustion_chamber", 2); put(p, "hv_injector_plate", 2); put(p, "igniter_unit", 2); put(p, "hv_turbopump", 2); put(p, "gimbal_assembly", 2); put(p, "regen_nozzle", 4); put(p, "fuel_tank", 8);
            }
            case "air" -> {
                put(p, "fuselage_barrel", 6); put(p, "wing_spar_assembly", 3); put(p, "wing_skin_panel", 6); put(p, "empennage_assembly", 3);
                put(p, "landing_gear_assembly", 3); put(p, "avionics_suite", 3); put(p, "cabin_interior_kit", 3); put(p, "prepreg_sheet", 16);
                put(p, "turbofan_cf_engine", 2); put(p, "turbofan_ti_engine", 2); put(p, "turbojet_engine", 2);
            }
            case "untested" -> { put(p, "turbofan_ti_untested", 2); put(p, "turbofan_cf_untested", 2); put(p, "turbojet_untested", 2); put(p, "heavy_rocket_untested", 2); put(p, "vacuum_rocket_untested", 2); put(p, "jet_fuel_barrel", 8); put(p, "fuel_tank", 8); }
            case "all" -> { for (String s : new String[]{"machines", "robots", "materials", "jet", "rocket", "air", "untested"}) give(src, s); }
            default -> { src.sendFailure(Component.literal("Sets: machines, robots, materials, jet, rocket, air, untested, all")); return 0; }
        }
        src.sendSuccess(() -> Component.literal("Gave aero set " + set), false);
        return 1;
    }

    static int finish(CommandSourceStack src, BlockPos pos) {
        var be = src.getLevel().getBlockEntity(pos);
        if (be instanceof MachinePartBlockEntity part && part.controller() != null) be = src.getLevel().getBlockEntity(part.controller());
        if (!(be instanceof ProductionMachineBlockEntity m)) { src.sendFailure(Component.literal("No machine there")); return 0; }
        m.devFinish();
        src.sendSuccess(() -> Component.literal("Finishing the current cycle of the " + m.machineType().display), false);
        return 1;
    }

    /** Place a machine in front of the player, load every input of a job and start it. */
    static int test(CommandSourceStack src, String machine, String job) {
        MachineType t = null;
        for (MachineType x : MachineType.values()) if (x.id.equals(machine) || x.name().equalsIgnoreCase(machine)) t = x;
        if (t == null) { src.sendFailure(Component.literal("Unknown machine " + machine)); return 0; }
        Direction f = src.getEntity() == null ? Direction.SOUTH : src.getEntity().getDirection();
        BlockPos at = BlockPos.containing(src.getPosition()).relative(f, 3);
        if (!DevCommands.place(src.getLevel(), at, f, t)) return 0;
        if (src.getLevel().getBlockEntity(at) instanceof ProductionMachineBlockEntity be) DevCommands.load(be, job);
        src.sendSuccess(() -> Component.literal("Placed and started the " + machine + " at " + at.toShortString()), false);
        return 1;
    }
}
