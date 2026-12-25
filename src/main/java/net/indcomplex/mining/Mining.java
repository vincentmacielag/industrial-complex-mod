/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mining;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.automation.Info;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

/** Mines and quarries: ten mines (one near every capital) and six quarries, claims you can buy, hired miners and mining robots, ore that grows back. */
public final class Mining {
    private Mining() {}

    public static final DeferredBlock<MineDeskBlock> DESK = Reg.BLOCKS.register("mine_desk",
            () -> new MineDeskBlock(BlockBehaviour.Properties.of().strength(-1f, 3600000f).noOcclusion().sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MineDeskBE>> DESK_BE = Reg.BLOCK_ENTITIES.register("mine_desk",
            () -> BlockEntityType.Builder.of(MineDeskBE::new, DESK.get()).build(null));
    public static final DeferredBlock<OreCounterBlock> COUNTER = Reg.BLOCKS.register("ore_counter",
            () -> new OreCounterBlock(BlockBehaviour.Properties.of().strength(-1f, 3600000f).sound(SoundType.METAL).noOcclusion().noLootTable()));
    public static final DeferredItem<Item> ROBOT = Reg.item("mining_robot", p -> new Info.InfoItem("mining_robot", p.stacksTo(8)), Reg.Tab.MACHINES);

    public static void init(IEventBus bus) {
        OreCheck.register();
        MineBalCheck.register();
        MineShed.init();
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { MineShow.clear(); MineShed.clear(); OreWork.clear(); });
        bus.addListener((RegisterCapabilitiesEvent e) -> e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, DESK_BE.get(), (be, side) -> new InvWrapper(be)));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            MinecraftServer s = e.getServer();
            if (!net.indcomplex.map.NationMap.mapMode) return;
            if (s.getTickCount() == 220 || s.getTickCount() % 12000 == 220) registerClaims(s);
            MineBuilder.tick(s);
            MineRegrow.tick(s);
            MineShed.tick(s);
            OreWork.tick(s);
            MineShow.tick(s);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (BlockEvent.BreakEvent e) -> {
            if (!e.isCanceled() && e.getLevel() instanceof ServerLevel sl) MineRegrow.record(sl, e.getPos(), e.getState());
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ExplosionEvent.Detonate e) -> {
            if (e.getLevel() instanceof ServerLevel sl) for (BlockPos p : e.getAffectedBlocks()) MineRegrow.record(sl, p, sl.getBlockState(p));
        });
        NeoForge.EVENT_BUS.addListener(Mining::commands);
        MineMap.init();
    }

    /** Output multiplier of a tool in the claim desk's rack (data: mine_sites.json "tools"; unknown tools count 1.0). */
    public static double toolMult(String id) {
        Double d = MineSites.TOOLS.get(id);
        return d != null ? d : 1.0;
    }

    public static String rockItem(String rock) {
        return switch (rock) { case "granite" -> "minecraft:granite"; case "sandstone" -> "minecraft:sandstone"; case "basalt" -> "minecraft:basalt"; case "gneiss" -> "minecraft:cobbled_deepslate"; default -> "minecraft:calcite"; };
    }

    /** Idempotent: makes the claim pads buyable (Tablet > Property) and refreshes prices. */
    static void registerClaims(MinecraftServer server) {
        try {
            ServerLevel ow = server.overworld();
            int n = 0;
            for (MineSites.Site s : MineSites.all()) for (MineSites.Pad p : s.pads()) {
                PropertyExt.register(ow, p.id(), new BlockPos(p.x0(), p.y() - 6, p.z0()), new BlockPos(p.x1(), p.y() + 40, p.z1()), s.quarry() ? "quarry_claim" : "mine_claim", s.claimPrice(), s.nation);
                MineSale.follow(ow, s, p);
                n++;
            }
            IndComplex.LOG.info("mining: {} claims registered at {} sites", n, MineSites.all().size());
        } catch (Exception e) { IndComplex.LOG.warn("mining: claim registration failed", e); }
    }

    private static int tell(ServerPlayer p, String message) {
        if (message != null) OreWork.say(p, message);
        return 1;
    }

    /** an order given at a claim desk: the player must stand next to it */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> atDesk(String name,
            java.util.function.BiFunction<ServerPlayer, Claim, String> order) {
        return Commands.literal(name).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            BlockPos pos = BlockPosArgument.getBlockPos(c, "pos");
            if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 100) return tell(p, "Stand next to the claim desk.");
            if (!(p.serverLevel().getBlockEntity(pos) instanceof MineDeskBE be) || be.claim() == null || be.claim().owner == null) return tell(p, "There is no claim desk of yours there.");
            if (OreApi.on()) be.migrate(OreWork.record(p.server, be.claim()));
            return tell(p, order.apply(p, be.claim()));
        }));
    }

    private static void commands(RegisterCommandsEvent e) {
        com.mojang.brigadier.suggestion.SuggestionProvider<net.minecraft.commands.CommandSourceStack> ids = (c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(MineSites.all().stream().map(s -> s.id).toList(), b);
        e.getDispatcher().register(Commands.literal("indmine")
                .then(Commands.literal("list").executes(c -> {
                    for (MineSites.Site s : MineSites.all()) c.getSource().sendSystemMessage(Component.literal(s.id + ": " + s.name + " (" + s.x + ", " + s.z + ")"));
                    return MineSites.all().size();
                }))
                .then(atDesk("hire", OreWork::hire))
                .then(atDesk("dismiss", OreWork::dismiss))
                .then(atDesk("robot", OreWork::takeRobot))
                .then(Commands.literal("store").then(Commands.argument("site", StringArgumentType.word()).suggests(ids)
                        .executes(c -> tell(c.getSource().getPlayerOrException(), OreWork.store(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "site"), false)))
                        .then(Commands.literal("company").executes(c -> tell(c.getSource().getPlayerOrException(), OreWork.store(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "site"), true))))))
                .then(Commands.literal("access").then(Commands.argument("site", StringArgumentType.word()).suggests(ids)
                        .executes(c -> { MineSites.Site s = MineSites.byId(StringArgumentType.getString(c, "site")); if (s != null) OreWork.offer(c.getSource().getPlayerOrException(), s); return 1; })
                        .then(Commands.argument("look", IntegerArgumentType.integer(0, 3))
                                .executes(c -> tell(c.getSource().getPlayerOrException(), OreWork.buyAccess(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "site"), IntegerArgumentType.getInteger(c, "look"), false)))
                                .then(Commands.literal("company").executes(c -> tell(c.getSource().getPlayerOrException(), OreWork.buyAccess(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "site"), IntegerArgumentType.getInteger(c, "look"), true)))))))
                .then(Commands.literal("rent").then(Commands.argument("plot", StringArgumentType.word())
                        .executes(c -> tell(c.getSource().getPlayerOrException(), OreWork.rentPlot(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "plot"), false)))
                        .then(Commands.literal("company").executes(c -> tell(c.getSource().getPlayerOrException(), OreWork.rentPlot(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "plot"), true))))))
                .then(Commands.literal("stop").then(Commands.argument("plot", StringArgumentType.word())
                        .executes(c -> tell(c.getSource().getPlayerOrException(), OreWork.stopRent(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "plot"))))))
                .then(Commands.literal("tp").requires(s -> s.hasPermission(2)).then(Commands.argument("site", StringArgumentType.word()).suggests(ids).executes(c -> {
                    MineSites.Site s = MineSites.byId(StringArgumentType.getString(c, "site"));
                    if (s == null) return 0;
                    int[] w = s.w(s.quarry() ? s.a + 12 : -10, s.quarry() ? 0 : 0);
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    p.teleportTo(p.serverLevel(), w[0] + 0.5, (s.quarry() ? s.rim : s.y) + 3, w[1] + 0.5, p.getYRot(), p.getXRot());
                    return 1;
                })))
                .then(Commands.literal("build").requires(s -> s.hasPermission(2)).then(Commands.argument("site", StringArgumentType.word()).suggests(ids).executes(c -> {
                    MineSites.Site s = MineSites.byId(StringArgumentType.getString(c, "site"));
                    if (s == null) return 0;
                    int n = MineBuilder.forceBuild(c.getSource().getLevel(), s);
                    c.getSource().sendSystemMessage(Component.literal("built " + n + " loaded chunks of " + s.name));
                    return n;
                })))
                .then(Commands.literal("own").requires(s -> s.hasPermission(2)).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); BlockPos pos = BlockPosArgument.getBlockPos(c, "pos");
                    PropertyData d = PropertyData.get(p.serverLevel().getServer().overworld()); Claim cl = d.claimAt(pos.getX(), pos.getZ());
                    if (cl == null) { p.sendSystemMessage(Component.literal("no claim here")); return 0; }
                    cl.owner = p.getUUID(); cl.ownerName = p.getGameProfile().getName(); d.setDirty();
                    p.sendSystemMessage(Component.literal("claim " + cl.key + " is yours (test command)"));
                    return 1;
                })))
                .then(Commands.literal("dig").requires(s -> s.hasPermission(2)).then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("n", IntegerArgumentType.integer(1, 64)).executes(c -> {
                    ServerLevel sl = c.getSource().getLevel(); BlockPos p0 = BlockPosArgument.getBlockPos(c, "pos"); int n = IntegerArgumentType.getInteger(c, "n"), done = 0;
                    for (int i = 0; i < n; i++) { BlockPos q = p0.offset(0, 0, i); var st = sl.getBlockState(q); if (st.isAir()) continue; MineRegrow.record(sl, q, st); sl.setBlock(q, Blocks.AIR.defaultBlockState(), 3); done++; }
                    c.getSource().sendSystemMessage(Component.literal("dug " + done + " recorded blocks"));
                    return done;
                }))))
                .then(Commands.literal("age").requires(s -> s.hasPermission(2)).then(Commands.argument("ticks", IntegerArgumentType.integer(0)).executes(c -> {
                    int n = MineRegrow.age(c.getSource().getLevel().getServer().overworld(), IntegerArgumentType.getInteger(c, "ticks"));
                    c.getSource().sendSystemMessage(Component.literal(n + " mined cells waiting"));
                    return n;
                }))));
    }
}
