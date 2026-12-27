/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Economy module: bank, banknotes, market terminal + tablet, quotes, selling, contracts, exchange. */
public final class Economy {
    private Economy() {}

    public static final Map<Integer, DeferredItem<Item>> BANKNOTES = new TreeMap<>();
    public static DeferredBlock<MarketTerminalBlock> TERMINAL;
    public static DeferredItem<Item> TABLET;
    public static DeferredBlock<ExportDockBlock> EXPORT_DOCK;

    public static void init(IEventBus modBus) {
        PriceRulesCheck.init();
        for (int v : new int[]{10, 100, 1000}) BANKNOTES.put(v, Reg.item("banknote_" + v, p -> new BanknoteItem(v, p), Reg.Tab.ECONOMY));
        TERMINAL = Reg.BLOCKS.register("market_terminal", () -> new MarketTerminalBlock(BlockBehaviour.Properties.of()
                .strength(2.0f, 6.0f).noOcclusion().sound(net.minecraft.world.level.block.SoundType.METAL)));
        Reg.item("market_terminal", p -> new BlockItem(TERMINAL.get(), p), Reg.Tab.ECONOMY);
        EXPORT_DOCK = Reg.BLOCKS.register("export_dock", () -> new ExportDockBlock(BlockBehaviour.Properties.of()
                .strength(2.5f, 6.0f).sound(net.minecraft.world.level.block.SoundType.WOOD)));
        Reg.item("export_dock", p -> new BlockItem(EXPORT_DOCK.get(), p), Reg.Tab.ECONOMY);
        TABLET = Reg.item("tablet", p -> new TabletItem(p.stacksTo(1)), Reg.Tab.ECONOMY);

        net.indcomplex.core.Companies.register("greenfield_farms", "Greenfield Farm Supply", net.indcomplex.core.Companies.Kind.SUPPLIER, "salesperson", "crops, seeds, meat, baked goods, farm supplies");
        net.indcomplex.core.Companies.register(Prices.MINERS, "Miners' Exchange", net.indcomplex.core.Companies.Kind.SUPPLIER, "salesperson", "buys anything you dig, chop, farm or loot in the wild");
        Hooks.openMarket = (p, company, inPerson) -> EconNet.open(p, "", company, inPerson);
        Hooks.charge = Bank::charge;
        Hooks.deposit = Bank::deposit;
        Hooks.balance = Bank::balance;
        Hooks.payloadOrbited = Contracts::orbited;
        Hooks.shipDeparted.add((level, dock) -> Contracts.shipDeparted(level.getServer(), dock));

        modBus.addListener(EconNet::register);
        NeoForge.EVENT_BUS.addListener(Economy::commands);
        NeoForge.EVENT_BUS.addListener(Economy::login);
        NeoForge.EVENT_BUS.addListener(Economy::tick);
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        EconData d = EconData.get(p.server);
        d.name(p);
        if (!d.hasAccount(p.getUUID())) {
            d.bal.put(p.getUUID(), EconData.START_BALANCE);
            d.log(p.getUUID(), "D" + Bank.day(p.server) + "  +$1,000  Welcome bonus");
            ItemStack tablet = new ItemStack(TABLET.get());
            if (!p.getInventory().add(tablet)) p.drop(tablet, false);
            List<RecipeHolder<?>> recipes = new ArrayList<>();
            for (String r : new String[]{"tablet", "market_terminal"})
                p.server.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, r)).ifPresent(recipes::add);
            int unlocked = p.awardRecipes(recipes);
            IndComplex.LOG.info("starter kit for {}: tablet + {} recipes unlocked", p.getGameProfile().getName(), unlocked);
        }
        var inbox = d.inbox.remove(p.getUUID());
        if (inbox != null) for (String m : inbox) p.sendSystemMessage(Component.literal(Bank.from(m)));
        d.setDirty();
    }

    private static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 40 == 0) Contracts.tick(e.getServer()); else Contracts.fill(e.getServer());
    }

    // ------------------------------------------------------------------ commands

    private static void commands(RegisterCommandsEvent e) {
        var money = Commands.literal("money")
                .then(Commands.literal("get").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    long b = Bank.balance(p);
                    c.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " has " + Money.fmt(b)), false);
                    return (int) Math.min(b, Integer.MAX_VALUE);
                })))
                .then(Commands.literal("give").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("amount", LongArgumentType.longArg(1)).executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            long a = LongArgumentType.getLong(c, "amount");
                            Bank.deposit(p, a, "Admin grant");
                            c.getSource().sendSuccess(() -> Component.literal("Gave " + Money.fmt(a) + " to " + p.getGameProfile().getName()), true);
                            return 1;
                        }))))
                .then(Commands.literal("set").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("amount", LongArgumentType.longArg(0)).executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            long a = LongArgumentType.getLong(c, "amount");
                            EconData d = EconData.get(p.server);
                            d.bal.put(p.getUUID(), a);
                            d.log(p.getUUID(), "D" + Bank.day(p.server) + "  =" + Money.fmt(a) + "  Admin set");
                            d.setDirty();
                            c.getSource().sendSuccess(() -> Component.literal("Set " + p.getGameProfile().getName() + " to " + Money.fmt(a)), true);
                            return 1;
                        }))));
        var open = Commands.literal("econ_open").then(Commands.argument("tab", StringArgumentType.word())
                .executes(c -> { EconNet.open(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "tab"), "", false); return 1; })
                .then(Commands.argument("company", StringArgumentType.word()).executes(c -> {
                    EconNet.open(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "tab"), StringArgumentType.getString(c, "company"), true);
                    return 1;
                })));
        var meet = Commands.literal("econ_meet").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            EconData d = EconData.get(p.server);
            for (String s : Catalog.suppliers()) d.meet(p.getUUID(), s);
            c.getSource().sendSuccess(() -> Component.literal("You now know every supplier."), false);
            return 1;
        });
        Giveback.register(e);
        var rep = Commands.literal("econ_rep").then(Commands.argument("points", LongArgumentType.longArg(0, 500)).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            EconData d = EconData.get(p.server);
            d.rep.put(p.getUUID(), (int) LongArgumentType.getLong(c, "points")); d.setDirty();
            return 1;
        }));
        // dev helpers for tests: run a market action from the console, close all bidding windows now
        var actCmd = Commands.literal("econ_act").then(Commands.argument("action", StringArgumentType.word())
                .then(Commands.argument("args", net.minecraft.commands.arguments.CompoundTagArgument.compoundTag()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    EconNet.act(p, StringArgumentType.getString(c, "action"), net.minecraft.commands.arguments.CompoundTagArgument.getCompoundTag(c, "args"));
                    return 1;
                })));
        var closeCmd = Commands.literal("econ_close").executes(c -> {
            ContractBoard b = ContractBoard.get(c.getSource().getServer());
            long now = Bank.now(c.getSource().getServer());
            for (var k : b.contracts) if (k.state == ContractBoard.S_BIDDING && k.kind != ContractBoard.QUICK) k.closeAt = now - 1;
            b.setDirty();
            return 1;
        });
        var fillCmd = Commands.literal("econ_fill").then(Commands.argument("cid", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1)).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            var k = ContractBoard.get(p.server).find(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "cid"));
            if (k == null) return 0;
            ItemStack s = new ItemStack(Prices.item(k.item), k.qty);
            if (k.minGrade >= 0) { s.set(net.indcomplex.machine.Machines.GRADE.get(), k.minGrade); s.set(net.indcomplex.machine.Machines.INSPECTED.get(), true); }
            Bank.give(p, s);
            return 1;
        }));
        var bidAll = Commands.literal("econ_bidall").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            ContractBoard b = ContractBoard.get(p.server);
            for (var k : b.contracts) if (k.state == ContractBoard.S_BIDDING && k.kind != ContractBoard.QUICK) { k.bids.put(p.getUUID(), 1L); k.bidderNames.put(p.getUUID(), p.getGameProfile().getName()); }
            b.setDirty();
            return 1;
        });
        var fillX = Commands.literal("econ_fillx").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            for (var k : ContractBoard.get(p.server).contracts) if (k.kind == ContractBoard.EXPORT && k.state == ContractBoard.S_AWARDED && p.getUUID().equals(k.winner)) {
                int left = k.qty - k.delivered; Item it = Prices.item(k.item);
                while (left > 0) { int n = Math.min(left, new ItemStack(it).getMaxStackSize()); Bank.give(p, new ItemStack(it, n)); left -= n; }
                c.getSource().sendSuccess(() -> Component.literal("Gave " + k.qty + "x " + k.item + " for export #" + k.id), false);
                return 1;
            }
            return 0;
        });
        var dockCmd = Commands.literal("econ_dock").executes(c -> { ExportDockBlock.interact(c.getSource().getPlayerOrException(), net.minecraft.core.BlockPos.containing(c.getSource().getPosition())); return 1; });
        var shipCmd = Commands.literal("econ_ship").executes(c -> { Contracts.shipDeparted(c.getSource().getServer(), net.minecraft.core.BlockPos.containing(c.getSource().getPosition())); return 1; });
        var traderCmd = Commands.literal("econ_testtrader").executes(c -> {
            net.indcomplex.core.Companies.register("test_bazaar", "Dune Bazaar (test)", net.indcomplex.core.Companies.Kind.TRADER, "salesperson", "regional goods");
            net.indcomplex.core.Shops.IN_PERSON_ONLY.add("test_bazaar");
            net.indcomplex.core.Shops.SELLERS.put("test_bazaar", (id, day) -> id.matches("minecraft:(diamond|quartz_block|gold_ingot|terracotta|sandstone|red_sandstone|emerald)|indcomplex:steel_ingot") ? 0.7 : 0);
            net.indcomplex.core.Shops.BUYERS.put("test_bazaar", (id, day) -> id.matches("minecraft:(gunpowder|string|leather|coal)|indcomplex:steel_plate") ? 1.4 : 0);
            return 1;
        });
        var divCmd = Commands.literal("econ_div").executes(c -> { var sv = c.getSource().getServer(); Stocks.dividends(sv, StockData.get(sv), 1); return 1; });
        var fbCmd = Commands.literal("econ_fallback").executes(c -> {
            var sv = c.getSource().getServer(); long now = Bank.now(sv);
            for (var k : ContractBoard.get(sv).contracts) if (k.state == ContractBoard.S_LOADED) k.closeAt = now - 1;
            return 1;
        });
        var stocksCmd = Commands.literal("econ_stocks").then(Commands.argument("days", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 40)).executes(c -> {
            var sv = c.getSource().getServer(); StockData sd = StockData.get(sv);
            int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "days");
            for (int i = 0; i < n; i++) sd.newDay(sv, Math.max(sd.lastDay, 0) + 1, new java.util.HashMap<>(Contracts.AWARDS));
            return 1;
        }));
        var extendCmd = Commands.literal("econ_extend")
                .then(Commands.argument("who", StringArgumentType.word())
                .then(Commands.argument("minutes", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 1440)).executes(c -> {
                    var sv = c.getSource().getServer();
                    String who = StringArgumentType.getString(c, "who");
                    int mins = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "minutes");
                    long addTicks = mins * 1200L;
                    java.util.UUID target = null;
                    if (!who.equalsIgnoreCase("all")) {
                        ServerPlayer online = sv.getPlayerList().getPlayerByName(who);
                        if (online != null) target = online.getUUID();
                        else {
                            var prof = sv.getProfileCache() == null ? java.util.Optional.<com.mojang.authlib.GameProfile>empty() : sv.getProfileCache().get(who);
                            if (prof.isPresent()) target = prof.get().getId();
                            else {
                                c.getSource().sendFailure(Component.literal("Unknown player: " + who));
                                return 0;
                            }
                        }
                    }
                    ContractBoard b = ContractBoard.get(sv);
                    var om = net.indcomplex.orders.OrderManager.get(sv);
                    long now = Bank.now(sv);
                    int count = 0;
                    for (var k : b.contracts) {
                        if (k.state != ContractBoard.S_AWARDED) continue;
                        if (target != null && !target.equals(k.winner)) continue;
                        k.deliverBy = Math.max(k.deliverBy, now) + addTicks;
                        if (k.kind == ContractBoard.QUICK) k.closeAt = Math.max(k.closeAt, now) + addTicks;
                        om.deadlineMoved(k.id, k.kind == ContractBoard.QUICK ? k.closeAt : k.deliverBy);
                        count++;
                    }
                    b.setDirty();
                    final int n = count;
                    c.getSource().sendSuccess(() -> Component.literal("Extended " + n + " active contract(s) by " + mins + " min."), true);
                    return n;
                })));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(money).then(open).then(meet).then(rep).then(actCmd).then(closeCmd).then(fillCmd).then(bidAll).then(fillX).then(dockCmd).then(shipCmd).then(stocksCmd).then(divCmd).then(traderCmd).then(fbCmd).then(extendCmd));
    }

    // ------------------------------------------------------------------ items

    public static final class BanknoteItem extends Item {
        public final int value;
        public BanknoteItem(int value, Properties p) { super(p); this.value = value; }
        @Override public InteractionResultHolder<ItemStack> use(Level level, net.minecraft.world.entity.player.Player pl, InteractionHand hand) {
            ItemStack s = pl.getItemInHand(hand);
            if (!level.isClientSide && pl instanceof ServerPlayer sp) {
                int n = s.getCount();
                long total = (long) n * value;
                s.shrink(n);
                Bank.deposit(sp, total, "Deposited " + n + "x $" + value);
                Bank.cash(sp);
                sp.sendSystemMessage(Component.literal("[Bank] Deposited " + Money.fmt(total) + ". Balance " + Money.fmt(Bank.balance(sp))).withStyle(ChatFormatting.GREEN));
            }
            return InteractionResultHolder.sidedSuccess(s, level.isClientSide);
        }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
            t.add(Component.literal("Right-click to deposit into your account").withStyle(ChatFormatting.GRAY));
        }
    }

    public static final class TabletItem extends Item {
        public TabletItem(Properties p) { super(p); }
        @Override public InteractionResultHolder<ItemStack> use(Level level, net.minecraft.world.entity.player.Player pl, InteractionHand hand) {
            ItemStack s = pl.getItemInHand(hand);
            if (!level.isClientSide && pl instanceof ServerPlayer sp) net.indcomplex.news.News.openTablet(sp);
            return InteractionResultHolder.sidedSuccess(s, level.isClientSide);
        }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
            t.add(Component.literal("Right-click: open the tablet (market, news, wanted list)").withStyle(ChatFormatting.GRAY));
            t.add(Component.literal("Online orders cost +10% shipping").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
