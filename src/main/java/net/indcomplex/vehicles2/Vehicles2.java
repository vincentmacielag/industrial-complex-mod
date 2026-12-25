/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles2;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.indcomplex.core.Shops;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.Comparator;
import java.util.List;

public final class Vehicles2 {
    private Vehicles2() {}

    public static final DeferredBlock<FuelPumpBlock> FUEL_PUMP = Reg.BLOCKS.register("fuel_pump",
            () -> new FuelPumpBlock(Properties.of().strength(3f, 8f).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 5)));
    public static final DeferredBlock<AmmoCrateBlock> AMMO_CRATE = Reg.BLOCKS.register("ammo_crate",
            () -> new AmmoCrateBlock(Properties.of().strength(2f, 6f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FuelPumpBlockEntity>> PUMP_BE = Reg.BLOCK_ENTITIES.register("fuel_pump",
            () -> BlockEntityType.Builder.of(FuelPumpBlockEntity::new, FUEL_PUMP.get()).build(null));

    /** places the aviation (blue) variant */
    static class AviationPumpItem extends BlockItem {
        AviationPumpItem(Properties p) { super(FUEL_PUMP.get(), p); }
        @Override protected net.minecraft.world.level.block.state.BlockState getPlacementState(net.minecraft.world.item.context.BlockPlaceContext c) {
            var s = super.getPlacementState(c); return s == null ? null : s.setValue(FuelPumpBlock.AVIATION, true);
        }
    }

    public static void init(IEventBus bus) {
        Reg.item("fuel_pump", p -> new BlockItem(FUEL_PUMP.get(), p), Tab.MACHINES);
        Reg.item("aviation_fuel_pump", AviationPumpItem::new, Tab.MACHINES);
        Reg.item("ammo_crate", p -> new BlockItem(AMMO_CRATE.get(), p), Tab.DEFENSE);
        Reg.item("jerrycan", JerrycanItem::new, Tab.MACHINES);
        Reg.item("wrench", WrenchItem::new, Tab.GEAR);
        Shops.price("indcomplex:wrench", 120, Shops.GEAR);
        Shops.price("indcomplex:ammo_crate", 450, Shops.ARMS);
        Shops.price("indcomplex:fuel_pump", 900, Shops.BLOCK);
        NeoForge.EVENT_BUS.addListener(Vehicles2::commands);
    }

    // ------------------------------------------------------------------ /indc vehicle ...
    static VehicleBase target(CommandSourceStack src) {
        Entity e = src.getEntity();
        if (e == null) return null;
        if (e.getVehicle() instanceof VehicleBase v) return v;
        List<VehicleBase> l = e.level().getEntitiesOfClass(VehicleBase.class, new AABB(e.blockPosition()).inflate(12), v -> !v.isRemoved());
        return l.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(e))).orElse(null);
    }
    private static int say(CommandSourceStack s, String m) { s.sendSuccess(() -> Component.literal(m), false); return 1; }
    private static int none(CommandSourceStack s) { s.sendFailure(Component.literal("No vehicle: ride one or stand within 12 blocks")); return 0; }

    static void commands(RegisterCommandsEvent e) {
        var veh = Commands.literal("vehicle").requires(s -> s.hasPermission(2))
                .then(Commands.literal("fuel").then(Commands.argument("percent", FloatArgumentType.floatArg(0, 100)).executes(c -> {
                    VehicleBase v = target(c.getSource()); if (v == null) return none(c.getSource());
                    float p = FloatArgumentType.getFloat(c, "percent");
                    v.setFuel(v.fuelCap() * p / 100f); return say(c.getSource(), "Fuel " + (int) v.fuel() + "/" + (int) v.fuelCap() + " L");
                })))
                .then(Commands.literal("health").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
                    VehicleBase v = target(c.getSource()); if (v == null) return none(c.getSource());
                    v.setHealth(v.maxHealth() * IntegerArgumentType.getInteger(c, "percent") / 100f); return say(c.getSource(), "Health " + (int) v.health() + "/" + (int) v.maxHealth());
                })))
                .then(Commands.literal("ammo").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
                    VehicleBase v = target(c.getSource()); if (v == null) return none(c.getSource());
                    int p = IntegerArgumentType.getInteger(c, "percent");
                    v.setAmmo(V2.maxAmmo(v) * p / 100); v.setAmmo2(V2.maxAmmo2(v) * p / 100); return say(c.getSource(), "Ammo " + v.ammo() + " / " + v.ammo2());
                })))
                .then(Commands.literal("repair").executes(c -> {
                    VehicleBase v = target(c.getSource()); if (v == null) return none(c.getSource());
                    v.setDmg(0); v.setHealth(v.maxHealth()); return say(c.getSource(), "Repaired");
                }))
                .then(Commands.literal("damage").then(Commands.argument("component", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("engine", "engine_out", "track_l", "track_r", "tail", "rotor", "all"), b))
                        .executes(c -> {
                            VehicleBase v = target(c.getSource()); if (v == null) return none(c.getSource());
                            String n = StringArgumentType.getString(c, "component");
                            int bit = switch (n) { case "engine" -> V2.ENG; case "engine_out" -> V2.ENG | V2.ENG_DEAD; case "track_l" -> V2.TRK_L; case "track_r" -> V2.TRK_R;
                                case "tail" -> V2.TAIL; case "rotor" -> V2.ROTOR; case "all" -> V2.possible(v) | V2.ENG_DEAD; default -> 0; };
                            bit &= (V2.possible(v) | V2.ENG_DEAD);
                            if (bit == 0) { c.getSource().sendFailure(Component.literal("This vehicle cannot take '" + n + "' damage")); return 0; }
                            v.setDmg(v.dmg() | bit); return say(c.getSource(), "Damaged: " + n);
                        })))
                .then(Commands.literal("burn").executes(c -> {
                    VehicleBase v = target(c.getSource()); if (v == null) return none(c.getSource());
                    v.setHealth(1); v.hurt(v.damageSources().generic(), 999f); return say(c.getSource(), "Burning");
                }));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(veh));
    }
}
