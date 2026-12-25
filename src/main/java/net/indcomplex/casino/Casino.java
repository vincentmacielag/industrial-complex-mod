/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import com.mojang.brigadier.arguments.LongArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Golden Spindle Casino: chips, animated games, the resort building west of the spawn town. */
public final class Casino {
    private Casino() {}

    public static final Map<Integer, DeferredItem<Item>> CHIPS = new TreeMap<>();
    public static DeferredBlock<GameBlock> SLOT, ROULETTE, BLACKJACK, CRAPS, POKER, CASHIER;
    public static DeferredBlock<SignBlock> SIGN, JACKPOT_DISPLAY;
    public static DeferredBlock<VipGateBlock> VIP_GATE;
    public static DeferredBlock<FillerBlock> FILLER;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<GameBE>> GAME_BE;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<SignBE>> SIGN_BE;
    /** Offset of the casino's front-facade centre from the town centre (building spans 60 back, parking 45 forward). */
    public static final int OFFSET_X = -205;
    private static long lastJackpot = -1;

    private static BlockBehaviour.Properties props(int light) {
        return BlockBehaviour.Properties.of().strength(2.0f, 6.0f).noOcclusion().sound(SoundType.METAL).lightLevel(s -> light);
    }
    private static DeferredBlock<GameBlock> game(String id, GameKind k, int light) {
        DeferredBlock<GameBlock> b = Reg.BLOCKS.register(id, () -> new GameBlock(props(light), k));
        Reg.item(id, p -> new BlockItem(b.get(), p), Reg.Tab.ECONOMY);
        return b;
    }

    public static void init(IEventBus modBus) {
        CasinoCrime.init();
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, CasinoConfig.SPEC, "indcomplex-casino.toml");
        Companies.register("golden_spindle", "Golden Spindle Casino", Companies.Kind.SERVICE, "banker", "casino chips, slots, roulette, blackjack, craps, VIP room");

        for (int v : Chips.DENOMS) CHIPS.put(v, Reg.item("casino_chip_" + v, p -> new Chips.ChipItem(v, p), Reg.Tab.ECONOMY));
        SLOT = game("slot_machine", GameKind.SLOT, 9);
        ROULETTE = game("roulette_table", GameKind.ROULETTE, 5);
        BLACKJACK = game("blackjack_table", GameKind.BLACKJACK, 5);
        CRAPS = game("craps_table", GameKind.CRAPS, 5);
        POKER = game("backroom_card_table", GameKind.POKER, 5);
        CASHIER = game("cashier_window", GameKind.CASHIER, 8);
        SIGN = Reg.BLOCKS.register("casino_sign", () -> new SignBlock(props(15), false));
        Reg.item("casino_sign", p -> new BlockItem(SIGN.get(), p), Reg.Tab.ECONOMY);
        JACKPOT_DISPLAY = Reg.BLOCKS.register("jackpot_display", () -> new SignBlock(props(15), true));
        Reg.item("jackpot_display", p -> new BlockItem(JACKPOT_DISPLAY.get(), p), Reg.Tab.ECONOMY);
        VIP_GATE = Reg.BLOCKS.register("vip_gate", () -> new VipGateBlock(BlockBehaviour.Properties.of().strength(3.0f, 12.0f).noOcclusion().sound(SoundType.METAL).lightLevel(s -> 6)));
        Reg.item("vip_gate", p -> new BlockItem(VIP_GATE.get(), p), Reg.Tab.ECONOMY);
        FILLER = Reg.BLOCKS.register("casino_filler", () -> new FillerBlock(BlockBehaviour.Properties.of().strength(2.0f, 6.0f).noOcclusion().sound(SoundType.METAL).noLootTable()));

        GAME_BE = Reg.BLOCK_ENTITIES.register("casino_game", () -> BlockEntityType.Builder.of(GameBE::new,
                SLOT.get(), ROULETTE.get(), BLACKJACK.get(), CRAPS.get(), POKER.get(), CASHIER.get()).build(null));
        SIGN_BE = Reg.BLOCK_ENTITIES.register("casino_sign", () -> BlockEntityType.Builder.of(SignBE::new, SIGN.get(), JACKPOT_DISPLAY.get()).build(null));

        Hooks.services.put("golden_spindle", Casino::openCashier);
        Hooks.structureFinders.add((level, from, radius) -> {
            CasinoData d = CasinoData.get(level.getServer());
            if (!d.built) return List.of();
            double dx = d.bx - from.getX(), dz = d.bz - from.getZ();
            return dx * dx + dz * dz <= (double) radius * radius ? List.of("Golden Spindle Casino at " + d.bx + ", " + d.bz) : List.of();
        });

        modBus.addListener(CasinoNet::register);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Casino::started);   // after the town exists (layout 2), so the roads and station get built
        NeoForge.EVENT_BUS.addListener(Casino::tick);
        NeoForge.EVENT_BUS.addListener(Casino::login);
        NeoForge.EVENT_BUS.addListener(Casino::commands);
    }

    /** Company NPC / service hook: open the cashier screen at the nearest cashier window. */
    static void openCashier(ServerPlayer p) {
        BlockPos c = p.blockPosition();
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, -3, -10), c.offset(10, 3, 10)))
            if (p.level().getBlockEntity(q) instanceof GameBE be && be.kind() == GameKind.CASHIER) { CasinoNet.open(p, be); return; }
        p.sendSystemMessage(Component.literal("Please use a cashier window to buy chips or cash out.").withStyle(ChatFormatting.GOLD));
    }

    private static void started(ServerStartedEvent e) {
        ServerLevel level = e.getServer().overworld();
        CasinoData d = CasinoData.get(e.getServer());
        if (d.built) return;
        net.indcomplex.world.WorldData wd = net.indcomplex.world.WorldData.get(level);
        if (!wd.townBuilt && net.indcomplex.world.WorldConfig.BUILD_TOWN.get()) { IndComplex.LOG.warn("casino: town not built yet, waiting"); pendingCasino = true; return; }
        buildCasino(e.getServer(), level, d);
    }
    private static boolean pendingCasino;
    private static void waitChunks(ServerLevel level, BlockPos o, int tries) {
        int m = net.indcomplex.core.Ground.MARGIN + 6;
        if (!net.indcomplex.core.ChunkGate.ready(level, o.getX() - 64 - m, o.getZ() - 48 - m, o.getX() + 52 + m, o.getZ() + 48 + m) && tries < 4000) {
            net.indcomplex.world.SpawnRoads.later(() -> waitChunks(level, o, tries + 1)); return; }
        java.util.List<Runnable> st = CasinoBuilder.steps(level, o);
        for (int i = st.size() - 1; i >= 0; i--) net.indcomplex.world.SpawnRoads.front(st.get(i));
    }
    private static void buildCasino(net.minecraft.server.MinecraftServer srv, ServerLevel level, CasinoData d) {
        pendingCasino = false;
        try {
            BlockPos town = Hooks.townCenter.get(level);
            int x = town.getX() + OFFSET_X, z = town.getZ();
            level.getChunk(x >> 4, z >> 4);
            int floor = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            BlockPos origin = new BlockPos(x, floor, z);
            d.built = true; d.bx = x; d.by = floor; d.bz = z; d.setDirty();
            waitChunks(level, origin, 0);
            net.indcomplex.world.SpawnRoads.later(() -> {
                try { IndComplex.LOG.info("casino: {} lamps added in dark corners", net.indcomplex.world.AutoLight.run(level, x - 62, z - 46, x + 50, z + 46, floor, false)); } catch (Exception ex) { IndComplex.LOG.warn("casino lighting", ex); }
                IndComplex.LOG.info("Golden Spindle Casino built at {} {} {}", x, floor, z);
                net.indcomplex.world.SpawnRoads.build(level, origin);
            });
        } catch (Exception ex) { IndComplex.LOG.error("casino build failed", ex); }
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) PacketDistributor.sendToPlayer(p, new CasinoNet.JackpotPayload(CasinoData.get(p.server).jackpot));
    }

    private static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 20 != 0) return;
        if (pendingCasino) { ServerLevel ow = e.getServer().overworld(); CasinoData cd = CasinoData.get(e.getServer()); if (!cd.built && net.indcomplex.world.WorldData.get(ow).townBuilt) buildCasino(e.getServer(), ow, cd); else if (cd.built) pendingCasino = false; }
        long j = CasinoData.get(e.getServer()).jackpot;
        if (j != lastJackpot) { lastJackpot = j; PacketDistributor.sendToAllPlayers(new CasinoNet.JackpotPayload(j)); }
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indccasino").requires(s -> s.hasPermission(2))
                .then(Commands.literal("build").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                    ServerLevel l = c.getSource().getLevel();
                    CasinoBuilder.build(l, p);
                    CasinoData d = CasinoData.get(c.getSource().getServer());
                    if (!d.built) { d.built = true; d.bx = p.getX(); d.by = p.getY(); d.bz = p.getZ(); d.setDirty(); }
                    c.getSource().sendSuccess(() -> Component.literal("Golden Spindle Casino built (front facade centre " + p.toShortString() + ", faces east)"), true);
                    return 1;
                })))
                .then(Commands.literal("chips").then(Commands.argument("amount", LongArgumentType.longArg(1)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Chips.give(p, LongArgumentType.getLong(c, "amount"));
                    return 1;
                })))
                .then(Commands.literal("wager").then(Commands.argument("amount", LongArgumentType.longArg(0)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    CasinoData d = CasinoData.get(p.server);
                    d.wagered.put(p.getUUID(), LongArgumentType.getLong(c, "amount")); d.setDirty();
                    return 1;
                })))
                .then(Commands.literal("jackpot").then(Commands.argument("amount", LongArgumentType.longArg(0)).executes(c -> {
                    CasinoData d = CasinoData.get(c.getSource().getServer());
                    d.jackpot = LongArgumentType.getLong(c, "amount"); d.setDirty();
                    return 1;
                })))
                .then(Commands.literal("demoall").then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("r", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 24)).executes(c -> {
                    BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                    int r = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "r"), n = 0;
                    for (BlockPos q : BlockPos.betweenClosed(p.offset(-r, -r, -r), p.offset(r, r, r)))
                        if (c.getSource().getLevel().getBlockEntity(q) instanceof GameBE be) { Games.demo(be); n++; }
                    return n;
                }))))
                .then(Commands.literal("demo").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                    if (c.getSource().getLevel().getBlockEntity(p) instanceof GameBE be) { Games.demo(be); return 1; }
                    return 0;
                }))));
    }
}
