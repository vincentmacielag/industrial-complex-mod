/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;

public final class Oil {
    private Oil() {}

    private static BlockBehaviour.Properties drumProps() { return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2f, 6f).sound(SoundType.METAL).noOcclusion(); }
    private static DeferredBlock<DrumBlock> drum(String id) {
        DeferredBlock<DrumBlock> b = Reg.BLOCKS.register(id, () -> new DrumBlock(drumProps()));
        return b;
    }
    public static final DeferredBlock<DrumBlock> CRUDE_BLOCK = drum("crude_oil_barrel");
    public static final DeferredBlock<DrumBlock> FUEL_BLOCK = drum("fuel_barrel");
    public static final DeferredBlock<DrumBlock> JET_BLOCK = drum("jet_fuel_barrel");
    public static final DeferredItem<BlockItem> CRUDE_ITEM = Reg.item("crude_oil_barrel", p -> new BlockItem(CRUDE_BLOCK.get(), p), new Item.Properties().stacksTo(16), Reg.Tab.ECONOMY);
    public static final DeferredItem<BlockItem> FUEL_ITEM = Reg.item("fuel_barrel", p -> new BlockItem(FUEL_BLOCK.get(), p), new Item.Properties().stacksTo(16), Reg.Tab.ECONOMY);
    public static final DeferredItem<BlockItem> JET_ITEM = Reg.item("jet_fuel_barrel", p -> new BlockItem(JET_BLOCK.get(), p), new Item.Properties().stacksTo(16), Reg.Tab.ECONOMY);
    public static final DeferredBlock<DrumBlock> REFINED_BLOCK = drum("refined_oil_barrel");
    public static final DeferredBlock<DrumBlock> DIESEL_BLOCK = drum("diesel_barrel");
    public static final DeferredItem<BlockItem> REFINED_ITEM = Reg.item("refined_oil_barrel", p -> new BlockItem(REFINED_BLOCK.get(), p), new Item.Properties().stacksTo(16), Reg.Tab.ECONOMY);
    public static final DeferredItem<BlockItem> DIESEL_ITEM = Reg.item("diesel_barrel", p -> new BlockItem(DIESEL_BLOCK.get(), p), new Item.Properties().stacksTo(16), Reg.Tab.ECONOMY);

    public static final DeferredBlock<StorageTankBlock> TANK = Reg.BLOCKS.register("storage_tank",
            () -> new StorageTankBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4f, 12f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> TANK_ITEM = Reg.item("storage_tank", p -> new BlockItem(TANK.get(), p), Reg.Tab.MACHINES);
    public static final DeferredItem<SurveyKitItem> SURVEY_KIT = Reg.item("oil_survey_kit", SurveyKitItem::new, new Item.Properties().stacksTo(1), Reg.Tab.GEAR);

    public static final DeferredBlock<PumpjackBlock> PUMPJACK = Machines.registerMultiblock(MachineType.PUMPJACK, PumpjackBlock::new, Reg.Tab.MACHINES);
    public static final DeferredBlock<RefineryBlock> REFINERY = Machines.registerMultiblock(MachineType.REFINERY, RefineryBlock::new, Reg.Tab.MACHINES);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StorageTankBlockEntity>> TANK_BE =
            Reg.BLOCK_ENTITIES.register("storage_tank", () -> BlockEntityType.Builder.of(StorageTankBlockEntity::new, TANK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PumpjackBlockEntity>> PUMP_BE =
            Reg.BLOCK_ENTITIES.register("oil_pumpjack", () -> BlockEntityType.Builder.of(PumpjackBlockEntity::new, PUMPJACK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RefineryBlockEntity>> REF_BE =
            Reg.BLOCK_ENTITIES.register("refinery", () -> BlockEntityType.Builder.of(RefineryBlockEntity::new, REFINERY.get()).build(null));

    public static final DeferredHolder<SoundEvent, SoundEvent> PUMPJACK_LOOP = Reg.sound("pumpjack_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> REFINERY_LOOP = Reg.sound("refinery_loop");

    public static void init(IEventBus modBus) {
        modBus.addListener(Oil::caps);
        NeoForge.EVENT_BUS.register(Oil.class);
        Companies.register("pioneer_petroleum", "Pioneer Petroleum", Companies.Kind.TRADER, "trader_oilman", "buys crude oil, fuel and jet fuel at the live market price");
        Companies.register("ridgeway_fuel", "Ridgeway Fuel Co.", Companies.Kind.TRADER, "salesperson", "gas stations: jerrycans, gasoline barrels, snacks, maps");
        Shops.IN_PERSON_ONLY.add("ridgeway_fuel");
        // Pioneer buys online at the live price (a bit under the pump price); Ridgeway sells at a margin and only in person
        Shops.BUYERS.put("pioneer_petroleum", (id, day) -> switch (id) {
            case "indcomplex:crude_oil_barrel" -> 1.0;
            case "indcomplex:fuel_barrel" -> 0.92 * FuelPrice.barrelAtDay(day) / FuelPrice.BASE_BARREL;
            case "indcomplex:jet_fuel_barrel" -> 0.92 * FuelPrice.barrelAtDay(day) / FuelPrice.BASE_BARREL;
            case "indcomplex:refined_oil_barrel", "indcomplex:diesel_barrel" -> 0.92 * FuelPrice.barrelAtDay(day) / FuelPrice.BASE_BARREL;
            default -> 0;
        });
        Shops.SELLERS.put("ridgeway_fuel", (id, day) -> switch (id) {
            case "indcomplex:fuel_barrel" -> 1.1 * FuelPrice.barrelAtDay(day) / FuelPrice.BASE_BARREL;
            case "indcomplex:jerrycan" -> 1.0;
            case "minecraft:map", "minecraft:bread", "minecraft:cooked_beef", "minecraft:apple", "minecraft:cookie", "minecraft:sweet_berries" -> 1.5;
            default -> 0;
        });
        Shops.BUYERS.put("ridgeway_fuel", (id, day) -> id.equals("indcomplex:fuel_barrel") ? 0.85 * FuelPrice.barrelAtDay(day) / FuelPrice.BASE_BARREL : 0);
        Shops.price("indcomplex:crude_oil_barrel", 42, Shops.MATERIAL);
        Shops.price("indcomplex:fuel_barrel", FuelPrice.BASE_BARREL, Shops.MATERIAL);
        Shops.price("indcomplex:jet_fuel_barrel", 135, Shops.MATERIAL);
        Shops.price("indcomplex:jerrycan", 18, Shops.GEAR);
        Shops.price("minecraft:map", 12, Shops.GEAR);
        Shops.price("minecraft:bread", 4, Shops.FOOD);
        Shops.price("minecraft:cooked_beef", 8, Shops.FOOD);
        Shops.price("minecraft:apple", 3, Shops.FOOD);
        Shops.price("minecraft:cookie", 3, Shops.FOOD);
        Shops.price("minecraft:sweet_berries", 3, Shops.FOOD);
        Hooks.nationBuys.put("fuel_barrel", 1.15);
        Hooks.nationBuys.put("crude_oil_barrel", 1.1);
        Hooks.nationBuys.put("jet_fuel_barrel", 1.2);
        Shops.price("indcomplex:refined_oil_barrel", net.indcomplex.oil.site.Product.REFINED.list, Shops.MATERIAL);
        Shops.price("indcomplex:diesel_barrel", net.indcomplex.oil.site.Product.DIESEL.list, Shops.MATERIAL);
        // the units for a marked spot are sold like machines (also set up ready by the refinery screen)
        for (var u : net.indcomplex.oil.site.UnitKind.values()) if (u.item != null) Shops.price("indcomplex:" + u.item, u.price, net.indcomplex.economy.Prices.MACHINE);
        Hooks.nationBuys.put("refined_oil_barrel", 1.1);
        Hooks.nationBuys.put("diesel_barrel", 1.15);
        Hooks.settlementBuilt.add(OilBuild::onSettlement);
        Hooks.rumorSources.add(Oil::rumors);
        net.indcomplex.kits.Kits.init();
        net.indcomplex.oil.site.OilSiteModule.init();
        net.indcomplex.oil.site.OilPlant.init();
    }

    static void caps(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TANK_BE.get(), (be, side) -> be.handler);
    }

    /** "Old-timers say there's a rich oil field ..." when a real deposit lies within 600 blocks. */
    static List<Hooks.Rumor> rumors(ServerLevel lv, BlockPos near, ServerPlayer pl) {
        List<Hooks.Rumor> out = new ArrayList<>();
        OilField.Deposit d = OilField.nearest(lv, near, 600);
        if (d != null && d.peak() >= 0.45) {
            int dist = (int) Math.hypot(d.x() - near.getX(), d.z() - near.getZ());
            out.add(new Hooks.Rumor("They say the ground is soaked with oil about " + dist + " blocks out, a " + OilField.label(d.peak()) + " field. A pumpjack would pay for itself.",
                    new BlockPos(d.x(), lv.getSeaLevel(), d.z()), 150));
        }
        return out;
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post e) {
        var s = e.getServer();
        FuelPrice.tick(s.overworld());
        OilBuild.pendingTick(s);
        OilBuild.tick(s);
        OilBuild.signTick(s);
    }
    @SubscribeEvent
    public static void onStarted(ServerStartedEvent e) { OilField.clearCache(); OilBuild.reclaim(e.getServer()); }
    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) { OilField.clearCache(); OilBuild.Q.clear(); OilBuild.PENDING.clear(); OilBuild.claimed.clear(); }

    // ------------------------------------------------------------------ /indc oil ...
    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        var oil = Commands.literal("oil")
                .then(Commands.literal("deposit").executes(c -> {
                    var s = c.getSource(); ServerLevel lv = s.getLevel(); BlockPos p = BlockPos.containing(s.getPosition());
                    OilData.get(s.getServer()).addForced(new OilField.Deposit(p.getX(), p.getZ(), 30, 1.0));
                    OilField.clearCache();
                    s.sendSuccess(() -> Component.literal("Rich oil deposit (r=30) at " + p.getX() + "," + p.getZ()), true);
                    return 1; }))
                .then(Commands.literal("richness").executes(c -> {
                    var s = c.getSource(); BlockPos p = BlockPos.containing(s.getPosition());
                    double r = OilField.richnessAt(s.getLevel(), p.getX(), p.getZ());
                    var n = OilField.nearest(s.getLevel(), p, 700);
                    s.sendSuccess(() -> Component.literal(String.format("richness %.2f (%s); nearest deposit: %s", r, OilField.label(r), n == null ? "none within 700" : n.x() + "," + n.z() + " peak " + String.format("%.2f", n.peak()))), false);
                    return 1; }))
                .then(Commands.literal("price").executes(c -> {
                    var s = c.getSource(); ServerLevel lv = s.getLevel();
                    s.sendSuccess(() -> Component.literal("Fuel " + FuelPrice.perLitreText(lv) + " cr/L, barrel " + FuelPrice.perBarrel(lv) + " cr, crude " + FuelPrice.crudeBarrel(lv) + ", jet " + FuelPrice.jetBarrel(lv) + " (" + FuelPrice.situation(lv) + ")"), false);
                    return 1; }))
                .then(Commands.literal("station").executes(c -> buildHere(c.getSource(), BlockPos.containing(c.getSource().getPosition()), Stations.STATION))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> buildHere(c.getSource(), BlockPosArgument.getBlockPos(c, "pos"), Stations.STATION))))
                .then(Commands.literal("field").executes(c -> buildHere(c.getSource(), BlockPos.containing(c.getSource().getPosition()), Fields.FIELD))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> buildHere(c.getSource(), BlockPosArgument.getBlockPos(c, "pos"), Fields.FIELD))))
                .then(Commands.literal("pumpjack").executes(c -> devMachine(c.getSource(), BlockPos.containing(c.getSource().getPosition()), 0))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> devMachine(c.getSource(), BlockPosArgument.getBlockPos(c, "pos"), 0))))
                .then(Commands.literal("refinery").executes(c -> devMachine(c.getSource(), BlockPos.containing(c.getSource().getPosition()), 1))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> devMachine(c.getSource(), BlockPosArgument.getBlockPos(c, "pos"), 1))))
                .then(Commands.literal("tank").executes(c -> devMachine(c.getSource(), BlockPos.containing(c.getSource().getPosition()), 2))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> devMachine(c.getSource(), BlockPosArgument.getBlockPos(c, "pos"), 2))))
                .then(Commands.literal("info").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    var src = c.getSource(); BlockPos p = BlockPosArgument.getBlockPos(c, "pos"); var be = src.getLevel().getBlockEntity(p);
                    String txt = be instanceof PumpjackBlockEntity pj ? "pumpjack buf=" + pj.buf + " running=" + pj.running + " npc=" + pj.npc + String.format(" rich=%.2f", pj.rich)
                            : be instanceof RefineryBlockEntity rf ? "refinery crude=" + rf.crude + " fuel=" + rf.fuel + " jet=" + rf.jetOut + " running=" + rf.running
                            : be instanceof StorageTankBlockEntity t ? "tank " + t.kind + " x" + t.amount : "nothing at " + p.toShortString();
                    src.sendSuccess(() -> Component.literal("INFO " + txt), false);
                    return 1; })))
                .then(Commands.literal("shock").executes(c -> { FuelPrice.forceShock(c.getSource().getLevel()); return 1; }));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(oil));
    }

    /** Build a station / field with its min corner (rotated footprint) at pos, front facing south; skips the lot search (dev use). */
    static int buildHere(net.minecraft.commands.CommandSourceStack s, BlockPos p, Plan d) {
        ServerLevel lv = s.getLevel();
        OilBuild.queue(lv, d, p.getX(), p.getY(), p.getZ(), Direction.SOUTH, "dev", d.title() + " (dev)", d.id() + ":dev:" + p.getX() + "," + p.getZ());
        s.sendSuccess(() -> Component.literal("Queued " + d.title() + " at " + p.getX() + "," + p.getY() + "," + p.getZ() + " (floor y = " + p.getY() + "; builds slice by slice)"), true);
        return 1;
    }

    /** Dev: place a working pumpjack (on a forced deposit), a refinery with crude loaded, or a storage tank with fuel. */
    static int devMachine(net.minecraft.commands.CommandSourceStack s, BlockPos p, int what) {
        ServerLevel lv = s.getLevel();
        if (what == 0) {
            OilData.get(s.getServer()).addForced(new OilField.Deposit(p.getX(), p.getZ(), 30, 1.0)); OilField.clearCache();
            OilBuild.placeMachine(lv, PUMPJACK.get(), p, Direction.SOUTH, MachineType.PUMPJACK, false);
            if (lv.getBlockEntity(p) instanceof PumpjackBlockEntity be) { be.refreshRich(); be.running = true; be.sync(); }
        } else if (what == 1) {
            OilBuild.placeMachine(lv, REFINERY.get(), p, Direction.SOUTH, MachineType.REFINERY, false);
            if (lv.getBlockEntity(p) instanceof RefineryBlockEntity be) { be.crude = RefineryBlockEntity.IN_CAP; be.sync(); }
        } else {
            lv.setBlock(p, TANK.get().defaultBlockState(), 3);
            if (lv.getBlockEntity(p) instanceof StorageTankBlockEntity t) t.insert(Barrels.Kind.FUEL, 40);
        }
        s.sendSuccess(() -> Component.literal("Placed at " + p.toShortString()), true);
        return 1;
    }
}
