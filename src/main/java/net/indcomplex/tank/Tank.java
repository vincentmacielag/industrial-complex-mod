/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tank;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.indcomplex.vehicles.VehicleItem;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/** Late-game main battle tank (fictional design): 2 seats, turret, main gun + coax MG, NPC faction tanks. */
public final class Tank {
    private Tank() {}

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue BLOCK_DAMAGE;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("tank");
        BLOCK_DAMAGE = b.comment("Player tank shells break blocks (never inside the protected town, never on property you can't build on). NPC shells never do.")
                .define("tankShellBlockDamage", true);
        b.pop();
        SPEC = b.build();
    }
    public static boolean blockDamage() { return SPEC.isLoaded() ? BLOCK_DAMAGE.get() : true; }

    public static final DeferredHolder<EntityType<?>, EntityType<TankEntity>> TANK = Reg.ENTITIES.register("tank",
            () -> EntityType.Builder.<TankEntity>of(TankEntity::new, MobCategory.MISC).sized(3.7f, 2.5f).clientTrackingRange(24).updateInterval(2).fireImmune().build("tank"));
    public static final DeferredHolder<EntityType<?>, EntityType<TankShell>> SHELL = Reg.ENTITIES.register("tank_shell",
            () -> EntityType.Builder.<TankShell>of(TankShell::new, MobCategory.MISC).sized(0.4f, 0.4f).clientTrackingRange(16).updateInterval(1).fireImmune().build("tank_shell"));

    public static final DeferredItem<VehicleItem> TANK_ITEM = Reg.item("tank", p -> new VehicleItem(TANK, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> TANK_SHELL = Reg.item("tank_shell", Reg.Tab.DEFENSE);

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, SPEC, "indcomplex-tank.toml");
        modBus.addListener(TankNet::register);
        NeoForge.EVENT_BUS.addListener(TankCommand::register);

        Shops.price("indcomplex:tank_shell", 120, Shops.ARMS);
        Shops.price("indcomplex:tank", 90000, Shops.ARMS);

        // NPC tanks: Hooks.spawnVehicle(level, pos, "tank", faction, patrol)
        Hooks.vehicleTypes.put("tank", Tank::spawn);

        // Assembly Bay job (tier 4)
        var ti = Materials.PLATE.get(Metal.TITANIUM);
        var st = Materials.PLATE.get(Metal.STEEL);
        Jobs.register(new Job("tank", TANK_ITEM, 1, MachineType.Kind.ASSEMBLY, 4, List.of(
                Job.in(ti, 24), Job.in(st, 32), Job.in(Vehicles.VEHICLE_ENGINE, 2),
                Job.in(() -> Parts.CIRCUIT_BOARD.get(), 6), Job.in(() -> Parts.WIRING_HARNESS.get(), 4),
                lazy("indcomplex:composite_armor_plate", 4)), 240 * 20, null, false));
        // Shell: turning job, tier 3
        Jobs.register(new Job("tank_shell", TANK_SHELL, 1, MachineType.Kind.TURNING, 3, List.of(
                Job.in(st, 2), Job.in(() -> Parts.PROPELLANT_CHARGE.get(), 1), Job.in(() -> Parts.EXPLOSIVE_CHARGE.get(), 1)), 12 * 20, Metal.STEEL, false));
    }

    private static Job.Input lazy(String id, int n) {
        return new Job.Input(() -> {
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
            return it == null || it == net.minecraft.world.item.Items.AIR ? Ingredient.of(net.minecraft.world.item.Items.BARRIER) : Ingredient.of(it);
        }, n);
    }

    private static Entity spawn(ServerLevel level, BlockPos pos, String type, String faction, boolean patrol) {
        TankEntity t = TANK.get().create(level);
        if (t == null) return null;
        t.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.random.nextFloat() * 360f, 0);
        t.makeNpc(faction, patrol, pos);
        level.addFreshEntity(t);
        return t;
    }
}
