/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.power;

import net.indcomplex.core.Companies;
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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class Power {
    private Power() {}

    public static final Map<Gen, DeferredBlock<GeneratorBlock>> GENS = new EnumMap<>(Gen.class);
    static {
        for (Gen g : Gen.values()) GENS.put(g, Machines.registerMultiblock(g.type, p -> new GeneratorBlock(g.type, p), Reg.Tab.MACHINES));
    }
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GeneratorBE>> GEN_BE = Reg.BLOCK_ENTITIES.register("generator",
            () -> BlockEntityType.Builder.of(GeneratorBE::new, GENS.values().stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));

    private static BlockBehaviour.Properties lightProps() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(0.6f).sound(SoundType.METAL).noOcclusion();
    }
    public static final Map<LightBlock.Kind, DeferredBlock<LightBlock>> LIGHTS = new EnumMap<>(LightBlock.Kind.class);
    public static final List<DeferredItem<BlockItem>> LIGHT_ITEMS = new ArrayList<>();
    static {
        for (LightBlock.Kind k : LightBlock.Kind.values()) {
            DeferredBlock<LightBlock> b = Reg.BLOCKS.register(k.id, () -> new LightBlock(lightProps(), k));
            LIGHTS.put(k, b);
            LIGHT_ITEMS.add(Reg.item(k.id, p -> new BlockItem(b.get(), p), Reg.Tab.MACHINES));
        }
    }
    public static final DeferredBlock<SwitchBlock> LIGHT_SWITCH = Reg.BLOCKS.register("light_switch", () -> new SwitchBlock(lightProps()));
    public static final DeferredItem<BlockItem> LIGHT_SWITCH_ITEM = Reg.item("light_switch", p -> new BlockItem(LIGHT_SWITCH.get(), p), Reg.Tab.MACHINES);
    public static final DeferredBlock<StreetLightBlock> STREET_LIGHT = Reg.BLOCKS.register("street_light", () -> new StreetLightBlock(lightProps().strength(1.5f)));
    public static final DeferredItem<BlockItem> STREET_LIGHT_ITEM = Reg.item("street_light", p -> new BlockItem(STREET_LIGHT.get(), p), Reg.Tab.MACHINES);
    public static final DeferredBlock<Block> BATTERY_BANK = Reg.BLOCKS.register("battery_bank",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2f).noOcclusion().sound(SoundType.METAL)));
    public static final DeferredItem<BlockItem> BATTERY_BANK_ITEM = Reg.item("battery_bank", p -> new BlockItem(BATTERY_BANK.get(), p), Reg.Tab.MACHINES);

    public static final DeferredBlock<SubstationPanelBlock> SUBSTATION_PANEL = Reg.BLOCKS.register("substation_panel",
            () -> new SubstationPanelBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(4f, 40f).noOcclusion().sound(SoundType.METAL).lightLevel(s -> 5)));
    public static final DeferredItem<BlockItem> SUBSTATION_PANEL_ITEM = Reg.item("substation_panel", p -> new BlockItem(SUBSTATION_PANEL.get(), p), Reg.Tab.MACHINES);

    public static final DeferredHolder<SoundEvent, SoundEvent> GEN_LOOP = Reg.sound("generator_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> TURBINE_LOOP = Reg.sound("turbine_loop");

    /** id -> price, for the Voltline shop and the item prices. */
    static final Map<String, Integer> PRICES = new java.util.LinkedHashMap<>();
    static {
        for (Gen g : Gen.values()) PRICES.put(g.type.id, g.type.price);
        PRICES.put("light_panel", 45); PRICES.put("light_tube", 30); PRICES.put("light_highbay", 140); PRICES.put("light_wall", 35);
        PRICES.put("light_flood", 90); PRICES.put("light_neon", 60); PRICES.put("street_light", 180); PRICES.put("light_switch", 15); PRICES.put("battery_bank", 450);
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(PowerNet::register);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> PowerBiz.tick(e.getServer()));   // 040 parity2
        NeoForge.EVENT_BUS.register(Power.class);
        Substation.register();
        TurbinePumpCheck.register();
        Companies.register("voltline_power", "Voltline Power & Light", Companies.Kind.SUPPLIER, "electronics_rep", "generators, lights, street lights, switches, battery banks");
        Shops.SELLERS.put("voltline_power", (id, day) -> id.startsWith("indcomplex:") && PRICES.containsKey(id.substring(11)) ? 1.0 : 0);
        for (var e : PRICES.entrySet()) Shops.price("indcomplex:" + e.getKey(), e.getValue(), e.getKey().startsWith("gen_") ? "MACHINE" : Shops.GEAR);
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post e) {
        var s = e.getServer();
        PowerGrid.tick(s);
        if (s.getTickCount() % 100 == 7) TownPower.tick(s);
        if (s.getTickCount() % 40 == 11) TownGrid.tick(s);
    }
    /** Lamps that came with a freshly generated chunk (builders) are the town's own; every lamp in a loading chunk gets checked once. */
    @SubscribeEvent
    public static void onChunkLoad(net.neoforged.neoforge.event.level.ChunkEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || !(e.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk ch)) return;
        LightData d = null;
        var secs = ch.getSections();
        for (int i = 0; i < secs.length; i++) {
            var sec = secs[i];
            if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(st -> st.getBlock() instanceof LightBlock || st.getBlock() instanceof StreetLightBlock)) continue;
            if (d == null) d = LightData.get(sl);
            int y0 = ch.getMinSection() * 16 + i * 16;
            for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                BlockState st = sec.getBlockState(x, y, z);
                boolean light = st.getBlock() instanceof LightBlock, street = st.getBlock() instanceof StreetLightBlock && st.getValue(StreetLightBlock.PART) == StreetLightBlock.Part.HEAD;
                if (!light && !street) continue;
                BlockPos p = new BlockPos(ch.getPos().getMinBlockX() + x, y0 + y, ch.getPos().getMinBlockZ() + z);
                d.add(p);
                if (e.isNewChunk() && st.getValue(LightBlock.LIT)) d.addCivic(p);
                sl.getServer().execute(() -> { if (net.indcomplex.core.ChunkGate.has(sl, p)) sl.scheduleTick(p, st.getBlock(), 5); });
            }
        }
    }
    /** An explosion at a substation cuts the town's power. */
    @SubscribeEvent
    public static void onExplosion(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel sl)) return;
        var c = e.getExplosion().center();
        for (TownGrid.Sub s : TownGrid.get(sl).subs())
            if (s.panel.distToCenterSqr(c.x, c.y, c.z) < 36) TownGrid.blackout(sl, s.panel, "the substation was blown up");
    }
    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) { PowerGrid.reset(); }

    /** Public hook: true on the server when pos is inside a running generator's range or on property with paid town power. */
    public static java.util.function.BiPredicate<net.minecraft.server.level.ServerLevel, String> nationHasPower = (level, nation) -> true;

    /** Hospital/bank/station builders: call with the building's footprint; in a blackout about every second lamp inside keeps burning. */
    public static void addEmergencyZone(net.minecraft.server.level.ServerLevel l, BlockPos a, BlockPos b) { TownGrid.addEmergencyZone(l, a, b); }

    public static boolean gridPowered(net.minecraft.world.level.Level level, BlockPos pos) {
        return level instanceof ServerLevel sl && PowerGrid.powered(sl, pos);
    }

    /** Place a whole generator with its filler cells (dev command and builders). */
    public static boolean place(ServerLevel l, BlockPos pos, Direction f, Gen g) {
        Block b = GENS.get(g).get();
        for (BlockPos p : net.indcomplex.machine.Multiblock.cells(pos, f, g.type)) l.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        l.setBlock(pos, b.defaultBlockState().setValue(net.indcomplex.machine.MultiblockControllerBlock.FACING, f), 3);
        for (BlockPos p : net.indcomplex.machine.Multiblock.cells(pos, f, g.type)) {
            if (p.equals(pos)) continue;
            l.setBlock(p, Machines.PART_BLOCK.get().defaultBlockState(), 3);
            if (l.getBlockEntity(p) instanceof net.indcomplex.machine.MachinePartBlockEntity part) part.setController(pos);
        }
        return true;
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        var power = Commands.literal("power")
                .then(Commands.literal("gen").then(Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            var s = c.getSource(); String k = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "kind");
                            BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                            for (Gen g : Gen.values()) if (g.type.id.equals("gen_" + k) || g.name().equalsIgnoreCase(k)) {
                                place(s.getLevel(), p, Direction.SOUTH, g);
                                if (s.getLevel().getBlockEntity(p) instanceof GeneratorBE be) { be.fuel = g.cap; be.water = g.cap; be.charge = be.cap(); be.sync(); }
                                s.sendSuccess(() -> Component.literal("Placed " + g.type.display + " at " + p.toShortString() + " (full tank)"), true);
                                return 1;
                            }
                            s.sendFailure(Component.literal("kinds: portable diesel solar wind steam gas"));
                            return 0; }))))
                .then(Commands.literal("lamps").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    // builds a test hall through net.indcomplex.net.indcomplex.world.Lamps, exactly like the town builders do (lit = true, placed bare)
                    ServerLevel l = c.getSource().getLevel(); BlockPos o = BlockPosArgument.getBlockPos(c, "pos");
                    for (int x = 0; x < 15; x++) for (int z = 0; z < 15; z++) for (int y = 0; y < 6; y++) {
                        boolean edge = x == 0 || z == 0 || x == 14 || z == 14, roof = y == 5, floor = y == 0;
                        l.setBlock(o.offset(x, y, z), edge || roof || floor ? net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState() : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    }
                    var set = (java.util.function.BiConsumer<BlockPos, BlockState>) (p, st) -> l.setBlock(p, st, 3);
                    set.accept(o.offset(3, 4, 3), net.indcomplex.world.Lamps.ceiling()); set.accept(o.offset(7, 4, 3), net.indcomplex.world.Lamps.tube(true)); set.accept(o.offset(11, 4, 3), net.indcomplex.world.Lamps.highbay());
                    set.accept(o.offset(3, 4, 11), net.indcomplex.world.Lamps.tube(false)); set.accept(o.offset(7, 4, 11), net.indcomplex.world.Lamps.neon(Direction.DOWN, true));
                    set.accept(o.offset(1, 3, 7), net.indcomplex.world.Lamps.wall(Direction.EAST)); set.accept(o.offset(13, 3, 7), net.indcomplex.world.Lamps.wall(Direction.WEST));
                    set.accept(o.offset(7, 3, 1), net.indcomplex.world.Lamps.flood(Direction.SOUTH)); set.accept(o.offset(11, 4, 11), net.indcomplex.world.Lamps.flood(Direction.DOWN));
                    net.indcomplex.world.Lamps.street(set, o.offset(17, 0, 7), Direction.WEST);
                    c.getSource().sendSuccess(() -> Component.literal("Lamp test hall built at " + o.toShortString()), true);
                    return 1; })))
                .then(Commands.literal("substation").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    Substation.build(c.getSource().getLevel(), BlockPosArgument.getBlockPos(c, "pos"), net.minecraft.world.level.block.Rotation.NONE, "test", "Substation");
                    c.getSource().sendSuccess(() -> Component.literal("Substation built"), true); return 1; })))
                .then(Commands.literal("blackout").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    TownGrid.blackout(c.getSource().getLevel(), BlockPosArgument.getBlockPos(c, "pos"), "test blackout"); return 1; })))
                .then(Commands.literal("restore").executes(c -> {
                    for (ServerLevel l : c.getSource().getServer().getAllLevels()) { var g = TownGrid.get(l); for (var sb : g.subs()) if (sb.until > 0) { sb.until = 1; } }
                    return 1; }))
                .then(Commands.literal("stress").then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 2000)).executes(c -> {
                    ServerLevel l = c.getSource().getLevel(); BlockPos o = BlockPosArgument.getBlockPos(c, "pos"); int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n");
                    for (int i = 0; i < n; i++) { BlockPos p = o.offset((i % 40) * 4, 0, (i / 40) * 4); l.setBlock(p.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
                        l.setBlock(p, net.indcomplex.world.Lamps.wall(Direction.UP), 3); net.indcomplex.world.Lamps.street((q, st) -> l.setBlock(q, st, 3), p.offset(2, 0, 0), Direction.NORTH); }
                    c.getSource().sendSuccess(() -> Component.literal("Placed " + n + " lamp spots"), true); return 1; }))))
                .then(Commands.literal("lightat").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    ServerLevel l = c.getSource().getLevel(); BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                    int b = l.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p);
                    net.indcomplex.IndComplex.LOG.info("power: LIGHTAT {} block light {}", p.toShortString(), b);
                    c.getSource().sendSuccess(() -> Component.literal("block light " + b + " at " + p.toShortString()), false); return b; })))
                .then(Commands.literal("fakenation").then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                    String n = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name");
                    net.indcomplex.core.Hooks.nationAt = n.equals("none") ? (l, p) -> null : (l, p) -> n; TownGrid.clearCache(); TownGrid.version++; return 1; })))
                .then(Commands.literal("fakeplant").then(Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
                    boolean v = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "on"); nationHasPower = (l, n) -> v; TownGrid.version++; return 1; })))
                .then(Commands.literal("emergency").then(Commands.argument("a", BlockPosArgument.blockPos()).then(Commands.argument("b", BlockPosArgument.blockPos()).executes(c -> {
                    TownGrid.addEmergencyZone(c.getSource().getLevel(), BlockPosArgument.getBlockPos(c, "a"), BlockPosArgument.getBlockPos(c, "b")); return 1; }))))
                .then(Commands.literal("street").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    ServerLevel l = c.getSource().getLevel();
                    net.indcomplex.world.Lamps.street((q, st) -> l.setBlock(q, st, 3), BlockPosArgument.getBlockPos(c, "pos"), net.minecraft.core.Direction.NORTH); return 1; })))
                .then(Commands.literal("lampstate").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    ServerLevel l = c.getSource().getLevel(); BlockPos o = BlockPosArgument.getBlockPos(c, "pos"); int n = 0;
                    String nat = TownGrid.nationOf(l, o);
                    net.indcomplex.IndComplex.LOG.info("power: LAMPSTATE nation='{}' plant={} night={}", nat, nationHasPower.test(l, nat), net.indcomplex.core.Hooks.townNight.test(l));
                    for (BlockPos q : BlockPos.betweenClosed(o.offset(-8, -8, -8), o.offset(8, 8, 8))) {
                        BlockState st = l.getBlockState(q);
                        if (st.getBlock() instanceof LightBlock || st.getBlock() instanceof StreetLightBlock) { if (n++ < 6) net.indcomplex.IndComplex.LOG.info("power: LAMPSTATE {} {} civic={} wants={} gen={}", q.toShortString(), st, LightData.get(l).isCivic(q), PowerGrid.wants(l, q, st), PowerGrid.generatorFor(l, q) != null); }
                    }
                    net.indcomplex.IndComplex.LOG.info("power: LAMPSTATE count {}", n); return n; })))
                .then(Commands.literal("perf").executes(c -> {
                    long t = Math.max(1, PowerGrid.perfTicks);
                    net.indcomplex.IndComplex.LOG.info("power: PERF avg {} us per tick over {} ticks, {} light checks, lights={}", PowerGrid.perfNanos / t / 1000, t, PowerGrid.perfLights, LightData.get(c.getSource().getLevel()).size());
                    c.getSource().sendSuccess(() -> Component.literal("PERF avg " + (PowerGrid.perfNanos / t / 1000) + " us per tick over " + t + " ticks, " + PowerGrid.perfLights + " light checks, lights=" + LightData.get(c.getSource().getLevel()).size()), false);
                    net.indcomplex.IndComplex.LOG.info("power: PERFMAX worst tick {} us", PowerGrid.perfMax / 1000); PowerGrid.perfMax = 0; PowerGrid.perfNanos = 0; PowerGrid.perfTicks = 0; PowerGrid.perfLights = 0; return 1; }))
                .then(Commands.literal("skipdays").then(Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 400)).executes(c -> {
                    TownPower.SHIFT += (long) com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n") * TownPower.DAY;
                    for (ServerLevel l : c.getSource().getServer().getAllLevels()) PowerGrid.refreshAround(l, BlockPos.ZERO, 1 << 24);
                    c.getSource().sendSuccess(() -> Component.literal("Pretending " + TownPower.SHIFT / TownPower.DAY + " more days have passed."), true);
                    return 1; })))
                .then(Commands.literal("info").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    var s = c.getSource(); BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                    boolean pw = PowerGrid.powered(s.getLevel(), p);
                    s.sendSuccess(() -> Component.literal("INFO powered=" + pw + " gens=" + PowerGrid.gensOf(s.getLevel()).size() + " lights=" + LightData.get(s.getLevel()).size()
                            + (s.getLevel().getBlockEntity(p) instanceof GeneratorBE be ? " gen running=" + be.running + " fuel=" + be.fuel + " charge=" + be.charge + " bat=" + be.batteries : "")), false);
                    return 1; })));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(power));
    }
}
