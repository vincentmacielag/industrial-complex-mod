/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.indcomplex.business.Business;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Jobs;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What starts orders: the 2 s look and the /robots commands. */
public final class Triggers {
    private Triggers() {}
    /** Robots that are in the world right now (kept by join and leave, so nothing ever searches the world for them). */
    private static final Set<AutomatonEntity> ROBOTS = new LinkedHashSet<>();
    private static final Set<IndustrialNpc> WORKERS = new LinkedHashSet<>();

    public static List<IndustrialNpc> hired(MinecraftServer s) {
        List<IndustrialNpc> out = new ArrayList<>();
        for (IndustrialNpc n : WORKERS) if (n.getServer() == s && !n.isRemoved() && n.isHired()) out.add(n);
        return out;
    }
    public static List<AutomatonEntity> robotsNow(MinecraftServer s, UUID owner) {
        List<AutomatonEntity> out = new ArrayList<>();
        for (AutomatonEntity a : ROBOTS) if (a.getServer() == s && !a.isRemoved() && owner.equals(a.owner)) out.add(a);
        return out;
    }
    static boolean holdsStation(MinecraftServer s, UUID id) {
        for (IndustrialNpc n : WORKERS) if (n.getServer() == s && !n.isRemoved() && n.stationIds().contains(id)) return true;
        return false;
    }

    /** Hired workers who work on open orders: the owner's own first, then co-op business mates'. */
    static List<IndustrialNpc> workersOf(MinecraftServer s, UUID owner) {
        List<IndustrialNpc> own = new ArrayList<>(), mates = new ArrayList<>();
        for (IndustrialNpc n : WORKERS) {
            if (n.getServer() != s || !n.takesOrders() || n.owner() == null) continue;
            if (n.owner().equals(owner)) own.add(n);
            else if (Business.canUse(n.owner(), owner)) mates.add(n);
        }
        own.addAll(mates);
        return own;
    }
    static java.util.Set<BlockPos> pausedMachines(MinecraftServer s, UUID owner) {
        java.util.Set<BlockPos> out = new java.util.HashSet<>();
        for (IndustrialNpc n : WORKERS) if (n.getServer() == s && !n.isRemoved() && n.isPaused() && n.owner() != null && Business.canUse(n.owner(), owner)) out.addAll(n.stations());
        return out;
    }
    /** A hired operator stands at this machine. */
    public static boolean attended(ServerLevel lv, BlockPos p) {
        for (IndustrialNpc n : WORKERS) if (!n.isRemoved() && n.level() == lv && n.stations().contains(p)) return true;
        return false;
    }

    static void join(EntityJoinLevelEvent e) { if (!e.getLevel().isClientSide() && e.getEntity() instanceof AutomatonEntity a) ROBOTS.add(a); if (!e.getLevel().isClientSide() && e.getEntity() instanceof IndustrialNpc n) WORKERS.add(n); }
    static void leave(EntityLeaveLevelEvent e) { if (!e.getLevel().isClientSide() && e.getEntity() instanceof AutomatonEntity a && ROBOTS.remove(a)) RobotList.left(a); if (!e.getLevel().isClientSide() && e.getEntity() instanceof IndustrialNpc n) WORKERS.remove(n); }
    static void stopped(ServerStoppedEvent e) { RobotList.stop(); ROBOTS.clear(); WORKERS.clear(); OrderManager.forget(); }
    /** Every robot in the world right now. A destroyed one still falling over is none: it must not be handed an order. */
    public static List<AutomatonEntity> every(MinecraftServer s) {
        List<AutomatonEntity> out = new ArrayList<>();
        for (AutomatonEntity a : ROBOTS) if (a.isAlive() && a.getServer() == s) out.add(a);
        return out;
    }

    static void tick(ServerTickEvent.Post e) { net.indcomplex.automation.Delivery.flush(e.getServer()); Route.tick(); RobotList.tick(e.getServer()); if (e.getServer().getTickCount() % 40 == 13) OrderManager.get(e.getServer()).poll(); }

    /** Tending robots switched to orders that work for this owner: their own first, then business mates'. */
    static List<AutomatonEntity> robotsOf(MinecraftServer s, UUID owner) {
        List<AutomatonEntity> own = new ArrayList<>(), mates = new ArrayList<>();
        OrderManager m = OrderManager.get(s);
        for (AutomatonEntity a : ROBOTS) {
            if (a.isRemoved() || a.getServer() != s || a.owner == null || a.mode() != AutomatonEntity.Mode.TEND || !m.worksOnOrders(a.getUUID())) continue;
            if (a.owner.equals(owner)) own.add(a);
            else if (Business.canUse(a.owner, owner)) mates.add(a);
        }
        own.addAll(mates);
        return own;
    }

    private static final List<String> SHIP = List.of("auto", "truck", "train", "heli", "drone", "ship");
    private static final String NEEDS_ROBOT = "You need a tending robot or a hired machinist or hauler nearby that can work on orders.";

    static void commands(RegisterCommandsEvent e) {
        var robotsNode = e.getDispatcher().register(Commands.literal("robots")
                .executes(c -> status(c.getSource()))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("mine").executes(c -> mine(c.getSource(), true))
                        .then(Commands.literal("all").executes(c -> mineAll(c.getSource()))))
                .then(Commands.literal("notmine").executes(c -> mine(c.getSource(), false)))
                .then(Commands.literal("check").executes(c -> check(c.getSource())))
                // robotsany: the button in chat
                .then(Commands.literal("auto").executes(c -> { say(c.getSource(), net.indcomplex.shop.AutoAssign.all(c.getSource().getPlayerOrException(), "allauto")); return 1; }))
                .then(Commands.literal("quick").executes(c -> quick(c.getSource())))
                .then(Commands.literal("make").then(Commands.argument("contract", IntegerArgumentType.integer(1))
                        .executes(c -> make(c.getSource(), IntegerArgumentType.getInteger(c, "contract")))))
                .then(Commands.literal("order").then(Commands.argument("part", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Jobs.all().stream().map(j -> j.output().get()).filter(Planner::makeable)
                                .map(i -> Prices.path(Prices.idOf(i))).distinct().sorted(), b))
                        .then(Commands.argument("qty", IntegerArgumentType.integer(1, 640))
                                .executes(c -> order(c.getSource(), StringArgumentType.getString(c, "part"), IntegerArgumentType.getInteger(c, "qty"))))))
                .then(Commands.literal("cancel").then(Commands.argument("n", IntegerArgumentType.integer(1))
                        .executes(c -> change(c.getSource(), IntegerArgumentType.getInteger(c, "n"), "cancel", ""))))
                .then(Commands.literal("pause").then(Commands.argument("n", IntegerArgumentType.integer(1))
                        .executes(c -> change(c.getSource(), IntegerArgumentType.getInteger(c, "n"), "pause", ""))))
                .then(Commands.literal("ship").then(Commands.argument("n", IntegerArgumentType.integer(1)).then(Commands.argument("method", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(SHIP, b))
                        .executes(c -> change(c.getSource(), IntegerArgumentType.getInteger(c, "n"), "ship", StringArgumentType.getString(c, "method"))))))
                .then(Commands.literal("keep").then(Commands.literal("on").executes(c -> keep(c.getSource(), true)))
                        .then(Commands.literal("off").executes(c -> keep(c.getSource(), false))))
                .then(Commands.literal("chat")
                        .then(Commands.literal("all").executes(c -> chat(c.getSource(), OrderManager.CHAT_ALL)))
                        .then(Commands.literal("few").executes(c -> chat(c.getSource(), OrderManager.CHAT_FEW)))
                        .then(Commands.literal("off").executes(c -> chat(c.getSource(), OrderManager.CHAT_OFF)))));
        e.getDispatcher().register(Commands.literal("robot").executes(c -> status(c.getSource())).redirect(robotsNode));
    }

    private static int chat(CommandSourceStack src, int mode) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        OrderManager.get(p.server).setChat(p.getUUID(), mode);
        say(src, mode == OrderManager.CHAT_ALL ? "Robot chat: every message." : mode == OrderManager.CHAT_OFF ? "Robot chat: off. /robots check still shows everything."
                : "Robot chat: one short line when something new gets stuck.");
        return 1;
    }

    private static void say(CommandSourceStack s, String text) { s.sendSuccess(() -> Component.literal(text), false); }
    private static int fail(CommandSourceStack s, String text) { s.sendFailure(Component.literal(text)); return 0; }

    private static int status(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        List<Order> list = OrderManager.get(p.server).orders(p.getUUID());
        if (list.isEmpty()) { say(src, "No robot orders. /robots quick, or /robots order <part> <qty>."); return 0; }
        for (Order o : list) say(src, "#" + o.id + " " + OrderManager.what(o) + ": " + o.state.name().toLowerCase() + (o.note.isEmpty() ? "" : " - " + o.note));
        return list.size();
    }

    private static int mine(CommandSourceStack src, boolean mine) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        if (!net.indcomplex.core.Lanes.on("robots")) return fail(src, "This is switched off on this server right now.");
        if (!(p.pick(6, 1, false) instanceof net.minecraft.world.phys.BlockHitResult hit)) return fail(src, "Look at a chest or shelf first" + (mine ? ", or type /robots mine all." : "."));
        Sites.Mark m = Sites.mark(p.serverLevel(), p.getUUID(), hit.getBlockPos(), mine);
        if (!m.ok()) return fail(src, m.text());
        say(src, m.text());
        return 1;
    }

    private static int mineAll(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        if (!net.indcomplex.core.Lanes.on("robots")) return fail(src, "This is switched off on this server right now.");
        Sites.Mark m = Sites.markLot(p.serverLevel(), p.getUUID(), p.blockPosition());
        if (!m.ok()) return fail(src, m.text());
        say(src, m.text());
        return 1;
    }

    /** One line per robot and per open order: what it does, or the one thing it needs. */
    private static int check(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        if (!net.indcomplex.core.Lanes.on("robots")) return fail(src, "This is switched off on this server right now.");
        var robots = robotsOf(p.server, p.getUUID());
        for (var r : robots) say(src, r.label() + " at " + r.getBlockX() + " " + r.getBlockY() + " " + r.getBlockZ() + ": " + r.statusText());
        List<RobotList.Rec> far = RobotList.far(p.server, r -> r.owner.equals(p.getUUID()));
        for (var r : far) say(src, r.name + ": " + r.farText(p.server.overworld().getGameTime()));
        if (robots.isEmpty() && far.isEmpty()) say(src, "No robot of yours is out.");
        int n = 0;
        for (Order o : OrderManager.get(p.server).orders(p.getUUID())) {
            if (o.state.over()) continue;
            String parts = OrderManager.get(p.server).whereParts(o);
            say(src, "Order #" + o.id + " " + OrderManager.what(o) + ": " + (o.note.isEmpty() ? o.state.name().toLowerCase() : o.note) + (parts.isEmpty() ? "" : " | " + parts) + OrderManager.get(p.server).whoHas(o));
            n++;
        }
        for (String w : OrderManager.get(p.server).walkLines(p.getUUID())) say(src, w);
        if (n == 0) say(src, "No open orders.");
        return n + robots.size();
    }

    private static int quick(CommandSourceStack src) throws CommandSyntaxException {
        src.getPlayerOrException();
        int n = 0;
        for (ContractBoard.Contract c : ContractBoard.get(src.getServer()).contracts) {
            if (c.kind != ContractBoard.QUICK || c.state != ContractBoard.S_BIDDING || c.launchOnly) continue;
            var item = Prices.item(c.item);
            if (item == null || !Planner.makeable(item)) continue;
            Component line = Component.literal("#" + c.id + " " + c.qty + "x " + Prices.nice(c.item) + " " + Money.fmt(c.budget))
                    .append(Component.literal(" [Make it]").withStyle(x -> x.withColor(ChatFormatting.GREEN)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/robots make " + c.id))));
            src.sendSuccess(() -> line, false);
            n++;
        }
        if (n == 0) say(src, "No quick job your robots could make right now.");
        return n;
    }

    private static int make(CommandSourceStack src, int cid) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        ContractBoard.Contract c = ContractBoard.get(p.server).find(cid);
        if (c == null) return fail(src, "No contract #" + cid + ".");
        if (!OrderManager.get(p.server).hasHands(p.getUUID())) return fail(src, NEEDS_ROBOT);
        String need = net.indcomplex.economy.OrderSlots.need(p.server, p, c);
        if (!need.isEmpty()) return fail(src, need + ".");
        int kind = c.kind == ContractBoard.QUICK ? Order.QUICK : c.kind == ContractBoard.EXPORT ? Order.EXPORT : Order.BID;
        Order o = OrderManager.get(p.server).create(p.getUUID(), kind, cid, c.item, c.qty);
        String none = o != null ? "" : OrderManager.get(p.server).cannotMake(p.getUUID(), c);   // 043 crew
        if (!none.isEmpty()) return fail(src, none + ".");
        if (o == null) return fail(src, "Robots can't take that one (not yours, already ordered, or not a part they make).");
        say(src, "Order #" + o.id + ": " + OrderManager.what(o) + ".");
        return 1;
    }

    private static int order(CommandSourceStack src, String part, int qty) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        var item = Prices.item(Prices.ind(part));
        if (item == null || !Planner.makeable(item)) return fail(src, "Robots can't make '" + part + "'.");
        if (!OrderManager.get(p.server).hasHands(p.getUUID())) return fail(src, NEEDS_ROBOT);
        Order o = OrderManager.get(p.server).create(p.getUUID(), Order.MANUAL, -1, Prices.idOf(item), qty);
        if (o == null) return fail(src, "Robots can't take that order.");
        say(src, "Order #" + o.id + ": " + OrderManager.what(o) + ".");
        return 1;
    }

    private static int change(CommandSourceStack src, int n, String what, String arg) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        OrderManager m = OrderManager.get(p.server);
        Order o = m.order(n);
        if (o == null || !Business.canUse(p.getUUID(), o.owner)) return fail(src, "You have no order #" + n + ".");
        switch (what) {
            case "cancel" -> { m.cancel(n); if (o.contractId >= 0) net.indcomplex.chain.ChainRun.cancelContractOrder(src.getServer(), o.contractId); say(src, "Order #" + n + " cancelled."); }
            case "pause" -> { boolean next = !o.paused; if (!next && o.contractId >= 0) net.indcomplex.chain.ChainRun.releaseContract(src.getServer(), o.contractId); m.setPaused(n, next); say(src, "Order #" + n + (o.paused ? " paused." : " goes on.")); }
            default -> {
                if (!SHIP.contains(arg)) return fail(src, "Ship by: " + String.join(", ", SHIP) + ".");
                m.setShip(n, arg.equals("auto") ? "" : arg);
                say(src, "Order #" + n + " ships by " + arg + ".");
            }
        }
        return 1;
    }

    private static int keep(CommandSourceStack src, boolean keep) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        int n = 0, auto = 0;
        for (AutomatonEntity a : ROBOTS) if (!a.isRemoved() && p.getUUID().equals(a.owner)) {
            if (keep && a.isAuto()) { auto++; continue; }
            OrderManager.get(p.server).setWorksOnOrders(a.getUUID(), !keep); n++;
        }
        if (n + auto == 0) return fail(src, "None of your robots is nearby.");
        say(src, (keep ? n + " robot(s) keep their chosen part running (the old way)." : n + " robot(s) work on orders.")
                + (auto > 0 ? " " + auto + " on Auto stay on orders." : ""));
        return n;
    }
}
