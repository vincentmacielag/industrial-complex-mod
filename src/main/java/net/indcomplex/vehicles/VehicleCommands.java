/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Hooks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Ops/dev commands: /vehicles spawn <type> [pos], /vehicles drive <fwd> <steer> [pitch], /vehicles fill, /vehicles convoy */
public final class VehicleCommands {
    private VehicleCommands() {}

    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("vehicles").requires(s -> s.hasPermission(2))
                .then(Commands.literal("spawn").then(Commands.argument("type", StringArgumentType.word())
                        .executes(c -> spawn(c.getSource(), StringArgumentType.getString(c, "type"), BlockPos.containing(c.getSource().getPosition()), 0))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> spawn(c.getSource(), StringArgumentType.getString(c, "type"), BlockPosArgument.getLoadedBlockPos(c, "pos"), 0))
                                .then(Commands.argument("yaw", FloatArgumentType.floatArg())
                                        .executes(c -> spawn(c.getSource(), StringArgumentType.getString(c, "type"), BlockPosArgument.getLoadedBlockPos(c, "pos"), FloatArgumentType.getFloat(c, "yaw")))))))
                .then(Commands.literal("drive").then(Commands.argument("fwd", FloatArgumentType.floatArg(-1, 2))
                        .then(Commands.argument("steer", FloatArgumentType.floatArg(-1, 1))
                                .executes(c -> drive(c.getSource(), FloatArgumentType.getFloat(c, "fwd"), FloatArgumentType.getFloat(c, "steer"), 0))
                                .then(Commands.argument("pitch", FloatArgumentType.floatArg(-90, 90))
                                        .executes(c -> drive(c.getSource(), FloatArgumentType.getFloat(c, "fwd"), FloatArgumentType.getFloat(c, "steer"), FloatArgumentType.getFloat(c, "pitch")))))))
                .then(Commands.literal("dump").executes(c -> dump(c.getSource())))
                .then(Commands.literal("forkdemo").executes(c -> {
                    int n = 0;
                    for (Forklift f : c.getSource().getLevel().getEntitiesOfClass(Forklift.class, new AABB(c.getSource().getPosition(), c.getSource().getPosition()).inflate(300))) {
                        f.devSet(0.6f, net.minecraft.world.level.block.Blocks.CRAFTING_TABLE.defaultBlockState()); n++;
                    }
                    return n; }))
                .then(Commands.literal("missile").then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("yaw", FloatArgumentType.floatArg()).executes(c -> {
                    BlockPos p = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    float yaw = FloatArgumentType.getFloat(c, "yaw");
                    JetMissile m = Vehicles.JET_MISSILE.get().create(c.getSource().getLevel());
                    if (m == null) return 0;
                    m.moveTo(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, yaw, 0);
                    m.shoot(Vec3.directionFromRotation(0, yaw), 0.35);
                    c.getSource().getLevel().addFreshEntity(m);
                    return 1; }))))
                .then(Commands.literal("faction").then(Commands.argument("type", StringArgumentType.word()).then(Commands.argument("faction", StringArgumentType.word())
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> factionSpawn(c, false))
                                .then(Commands.literal("patrol").executes(c -> factionSpawn(c, true)))))))
                .then(Commands.literal("hotwire").executes(c -> {
                    var p = c.getSource().getPlayerOrException();
                    for (VehicleBase v : c.getSource().getLevel().getEntitiesOfClass(VehicleBase.class, p.getBoundingBox().inflate(8))) if (v.isLocked()) { v.devHotwire(p); return 1; }
                    return 0; }))
                .then(Commands.literal("doors").executes(c -> { int n = 0;
                    for (VehicleBase v : c.getSource().getLevel().getEntitiesOfClass(VehicleBase.class, new AABB(c.getSource().getPosition(), c.getSource().getPosition()).inflate(300))) { v.setFlag(VehicleBase.F_DOORS, !v.flag(VehicleBase.F_DOORS)); n++; }
                    return n; }))
                .then(Commands.literal("sling").executes(c -> { int n = 0;
                    for (HeavyLift h : c.getSource().getLevel().getEntitiesOfClass(HeavyLift.class, new AABB(c.getSource().getPosition(), c.getSource().getPosition()).inflate(300))) { h.devSling(); n++; }
                    return n; }))
                .then(Commands.literal("fire").executes(c -> { int n = 0;
                    for (VehicleBase v : c.getSource().getLevel().getEntitiesOfClass(VehicleBase.class, new AABB(c.getSource().getPosition(), c.getSource().getPosition()).inflate(300))) { v.devFire(); n++; }
                    return n; }))
                .then(Commands.literal("fill").executes(c -> fill(c.getSource())))
                .then(Commands.literal("convoy").executes(c -> convoy(c.getSource()))));
    }

    private static int spawn(CommandSourceStack src, String type, BlockPos pos, float yaw) {
        ServerLevel level = src.getLevel();
        VehicleBase v = switch (type) {
            case "pickup", "pickup_truck" -> Vehicles.PICKUP.get().create(level);
            case "forklift" -> Vehicles.FORKLIFT.get().create(level);
            case "cash", "armored_truck", "cash_truck" -> Vehicles.CASH_TRUCK.get().create(level);
            case "apc" -> Vehicles.APC.get().create(level);
            case "jet", "fighter_jet" -> Vehicles.JET.get().create(level);
            case "heli", "helicopter" -> Vehicles.HELI.get().create(level);
            case "attack_heli", "attack_helicopter" -> Vehicles.ATTACK_HELI.get().create(level);
            case "transport_heli", "transport_helicopter" -> Vehicles.TRANSPORT_HELI.get().create(level);
            case "heavy_heli", "heavy_lift_helicopter" -> Vehicles.HEAVY_HELI.get().create(level);
            case "stealth", "stealth_jet" -> Vehicles.STEALTH.get().create(level);
            default -> null;
        };
        if (v == null) { src.sendFailure(Component.literal("types: pickup forklift cash apc jet stealth heli attack_heli transport_heli heavy_heli")); return 0; }
        v.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0);
        if (v instanceof CashTruck t) t.fillLoot(level.random);
        level.addFreshEntity(v);
        return 1;
    }

    private static int factionSpawn(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, boolean patrol) {
        String type = StringArgumentType.getString(c, "type");
        var sp = Hooks.vehicleTypes.get(type);
        if (sp == null) { c.getSource().sendFailure(Component.literal("unknown vehicle type " + type)); return 0; }
        try { return sp.spawn(c.getSource().getLevel(), BlockPosArgument.getLoadedBlockPos(c, "pos"), type, StringArgumentType.getString(c, "faction"), patrol) != null ? 1 : 0; }
        catch (Exception ex) { return 0; }
    }

    private static int drive(CommandSourceStack src, float fwd, float steer, float pitch) {
        int n = 0;
        for (VehicleBase v : src.getLevel().getEntitiesOfClass(VehicleBase.class, new AABB(src.getPosition(), src.getPosition()).inflate(300))) {
            if (v instanceof CashTruck t && !t.route.isEmpty()) continue;
            v.aiFwd = fwd; v.aiSteer = steer; v.aiPitch = pitch; n++;
        }
        return n;
    }

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static int dump(CommandSourceStack src) {
        int n = 0;
        for (VehicleBase v : src.getLevel().getEntitiesOfClass(VehicleBase.class, new AABB(src.getPosition(), src.getPosition()).inflate(600))) {
            LOG.info("VEHDUMP {} pos=({}, {}, {}) yaw={} pitch={} v=({}, {}, {}) hp={}", v.getType().builtInRegistryHolder().key().location().getPath(),
                    String.format("%.1f", v.getX()), String.format("%.1f", v.getY()), String.format("%.1f", v.getZ()), String.format("%.0f", v.getYRot()), String.format("%.0f", v.getXRot()),
                    String.format("%.2f", v.getDeltaMovement().x), String.format("%.2f", v.getDeltaMovement().y), String.format("%.2f", v.getDeltaMovement().z), String.format("%.0f", v.health()));
            n++;
        }
        return n;
    }

    private static int fill(CommandSourceStack src) {
        int n = 0;
        for (VehicleBase v : src.getLevel().getEntitiesOfClass(VehicleBase.class, new AABB(src.getPosition(), src.getPosition()).inflate(100))) {
            if (v instanceof Pickup p) {
                ItemStack[] stuff = {new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.COPPER_INGOT, 64), new ItemStack(Items.OAK_LOG, 32), new ItemStack(Items.COAL, 48), new ItemStack(Items.GOLD_INGOT, 16), new ItemStack(Items.REDSTONE, 64), new ItemStack(Items.IRON_BLOCK, 12)};
                for (int i = 0; i < stuff.length; i++) p.bed.setItem(i * 2, stuff[i]);
                n++;
            }
        }
        return n;
    }

    private static int convoy(CommandSourceStack src) {
        BlockPos at = BlockPos.containing(src.getPosition());
        Vec3 look = src.getRotation() != null ? Vec3.directionFromRotation(0, src.getRotation().y) : new Vec3(0, 0, 1);
        CashTruck t = Convoys.spawn(src.getLevel(), at.offset((int) (look.x * 6), 0, (int) (look.z * 6)), new Vec3(at.getX() + look.x * 160, 0, at.getZ() + look.z * 160));
        return t == null ? 0 : 1;
    }
}
