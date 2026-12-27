/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import net.indcomplex.IndComplex;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.computer.ComputerServer;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Economy;
import net.indcomplex.group.GroupNet;
import net.indcomplex.hq.HqNet;
import net.indcomplex.hq.Outcome;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class MyNet {
    private MyNet() {}

    private static final String OFF = "\"My Company\" is switched off on this server.";

    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static Consumer<CompoundTag> clientHandler = d -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("my_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 32); b.writeNbt(v.data); }, b -> new Req(b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("my_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> b.writeNbt(v.data), b -> new Snap(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    /** The headquarters desk opens the screen. */
    public static void open(ServerPlayer p, BlockPos desk) {
        CompoundTag where = new CompoundTag();
        where.putLong("desk", desk.asLong());
        send(p, MyState.state(p, "", "", "", true), where, true);
    }

    private static void send(ServerPlayer p, CompoundTag state, CompoundTag asked, boolean open) {
        for (String k : new String[]{"desk", "computer"}) if (asked.contains(k)) state.putLong(k, asked.getLong(k));
        state.putBoolean("open", open);
        PacketDistributor.sendToPlayer(p, new Snap(state));
    }

    private static boolean allowed(ServerPlayer p, CompoundTag d) {
        if (p.isSpectator() || !p.isAlive()) return false;
        if (p.getInventory().countItem(Economy.TABLET.get()) > 0) return true;
        if (d.contains("desk") && HqNet.atDesk(p, BlockPos.of(d.getLong("desk")))) return true;
        return d.contains("computer") && ComputerServer.at(p, BlockPos.of(d.getLong("computer")));
    }

    private static void refuse(ServerPlayer p, String why, CompoundTag d) {
        CompoundTag t = new CompoundTag();
        t.putString("no", why);
        send(p, t, d, false);
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        if (!Lanes.on("manage")) { refuse(p, OFF, d); return; }
        if (!allowed(p, d)) { refuse(p, "You need your Tablet, your headquarters desk or your shop computer for this.", d); return; }
        String account = d.getString("account"), page = d.getString("page"), say = "";
        boolean ok = true;
        switch (action) {
            case "list", "open" -> {}
            case "hq" -> {
                if (d.contains("desk") && HqNet.atDesk(p, BlockPos.of(d.getLong("desk")))) HqNet.open(p, BlockPos.of(d.getLong("desk")));
                return;
            }
            case "parent" -> { GroupNet.open(p); return; }
            case "move", "rename" -> {
                Outcome o = action.equals("move") ? Assign.move(p, d.getString("key"), d.getString("to")) : Assign.rename(p, d.getString("key"), d.getString("to"));
                say = o.say();
                ok = o.ok();
            }
            case "paywith" -> {
                String id = d.getString("to").startsWith("b:") ? d.getString("to").substring(2) : "";
                net.indcomplex.business.BizData bd = net.indcomplex.business.BizData.get(p.server);
                net.indcomplex.business.BizData.Biz b = bd.biz.get(id);
                if (b == null || b.role(p.getUUID()) < 0) { say = "You are not in that company."; ok = false; break; }
                bd.payAs.put(p.getUUID(), id);
                bd.setDirty();
                say = "You now pay with " + b.name + ". Company bank changes it back.";
            }
            case "money" -> {
                Outcome o = CompanyPage.money(p, account, d.getString("to"), d.getLong("n"));
                say = o.say();
                ok = o.ok();
            }
            case "toggle_auto" -> {
                if (!MyState.mine(p, account) || net.indcomplex.manage.Crew.role(p.server, account, p.getUUID()) < net.indcomplex.business.BizData.PARTNER) {
                    say = "Only an owner or partner can change autonomous operations."; ok = false; break;
                }
                var md = net.indcomplex.manage.ManageData.get(p.server);
                var acc = md.of(account);
                acc.auto = !acc.auto;
                md.setDirty();
                if (acc.auto) net.indcomplex.chain.ChainNet.autoStartPending(p, account);
                say = acc.auto ? "Autonomous mode ON: hired staff run operations & supply chains automatically."
                        : "Autonomous mode OFF: staff will finish running work but start nothing new.";
            }
            case "hire_manager" -> {
                if (!MyState.mine(p, account) || net.indcomplex.manage.Crew.role(p.server, account, p.getUUID()) < net.indcomplex.business.BizData.PARTNER) {
                    say = "Only an owner or partner can hire a manager."; ok = false; break;
                }
                String why = Roster.api.hire(p, account, StaffRole.MANAGER);
                if (why != null) { say = why; ok = false; break; }
                if (net.indcomplex.managerbuy.Supplies.on() && MyState.suppliesBudget(p, account) <= 0) {
                    CompoundTag b = new CompoundTag(); b.putLong("value", 50_000L);
                    net.indcomplex.managerbuy.Supplies.press(p, account, "sup_budget", b);
                }
                net.indcomplex.chain.ChainNet.autoStartPending(p, account);
                say = "Manager hired! Autonomous operations & $50,000/day auto-buy enabled.";
            }
            case "toggle_autobuy" -> {
                if (!MyState.mine(p, account) || net.indcomplex.manage.Crew.role(p.server, account, p.getUUID()) < net.indcomplex.business.BizData.PARTNER) {
                    say = "Only an owner or partner can change the supplies budget."; ok = false; break;
                }
                if (!net.indcomplex.managerbuy.Supplies.on()) { say = "Supply buying is switched off on this server."; ok = false; break; }
                long cur = MyState.suppliesBudget(p, account);
                CompoundTag b = new CompoundTag();
                if (d.getBoolean("bump")) {
                    long[] steps = {50_000L, 100_000L, 250_000L, 500_000L, 1_000_000L, 2_500_000L};
                    long next = steps[0];
                    for (long st : steps) if (st > cur) { next = st; break; }
                    if (cur >= steps[steps.length - 1]) next = steps[0];
                    b.putLong("value", next);
                } else {
                    b.putLong("value", cur > 0 ? 0L : 50_000L);
                }
                Outcome o = net.indcomplex.managerbuy.Supplies.press(p, account, "sup_budget", b);
                say = o.say();
                ok = o.ok();
            }
            case "order" -> {   // the player's own robots, the same order as the shop computer's "New order"
                String item = d.getString("item");
                int qty = d.getInt("qty");
                if (qty < 1 || qty > ComputerServer.MAX_QTY || !ComputerServer.orderable(item)) { say = "That can't be ordered."; ok = false; break; }
                Order o = OrderManager.get(p.server).create(p.getUUID(), Order.MANUAL, -1, item, qty);
                ok = o != null;
                say = ok ? "Order " + o.id + " added: your robots will make it." : "Not possible: you need a robot, and it must be a part your machines can make.";
            }
            case "act" -> {
                Places.Place place = d.getString("place").isEmpty() ? null : Places.find(p, d.getString("place"));
                if (!d.getString("place").isEmpty()) {
                    if (place == null || !place.account.equals(account)) { say = "That is not yours any more."; ok = false; break; }
                    if (d.getString("line").equals(Places.BUY) || !MyState.mine(p, account)) {
                        Line own = Lines.get(d.getString("line"));
                        Outcome o;
                        try {
                            if (d.getString("line").equals(Places.BUY)) o = Places.press(p, place, d.getString("do"), d.getCompound("args"));
                            else if (own != null && own.on() && (own.id().equals("oil") || own.id().equals("sites"))) {
                                Places.Place on = place;
                                o = Payer.on(p, on, Payer.of(p, on.account), () -> own.act(p, on.account, d.getString("do"), d.getCompound("args")));
                            }
                            else o = Outcome.no("That is not available to you.");
                        } catch (Exception ex) {
                            IndComplex.LOG.error("[places] {} failed", d.getString("do"), ex);
                            o = Outcome.no("Something went wrong.");
                        }
                        say = o.say();
                        ok = o.ok();
                        break;
                    }
                }
                Line line = Lines.get(d.getString("line"));
                if (line == null || !line.on() || !MyState.mine(p, account) || !MyState.runs(line, p, account)) { say = "That is not available any more."; ok = false; break; }
                Outcome o;
                Places.Place on = place;
                try {
                    o = on == null ? line.act(p, d.getString("account"), d.getString("do"), d.getCompound("args"))
                            : Payer.on(p, on, Payer.of(p, on.account), () -> line.act(p, on.account, d.getString("do"), d.getCompound("args")));
                }
                catch (Exception ex) {
                    IndComplex.LOG.error("[manage] {} {} failed", line.id(), d.getString("do"), ex);
                    o = Outcome.no("Something went wrong.");
                }
                say = o.say();
                ok = o.ok();
            }
            default -> { return; }
        }
        if (action.equals("act") || action.equals("money") || action.equals("order") || action.equals("paywith") || action.equals("move") || action.equals("rename")
                || action.equals("toggle_auto") || action.equals("hire_manager") || action.equals("toggle_autobuy")) MyState.changed();
        CompoundTag state = null;
        if (Places.on() && !d.getString("place").isEmpty()) {
            Places.Place q = Places.find(p, d.getString("place"));
            if (q != null) state = Places.state(p, q, page.isEmpty() ? "JOBS" : page, say, ok);
            else if (say.isEmpty()) { say = "That facility is not yours any more."; ok = false; }
            if (state == null) account = "";
        }
        state = state != null ? state : MyState.state(p, account, page, say, ok);
        state.putString("askedPlace", d.getString("place"));
        state.putString("asked", account);
        state.putString("askedPage", page);
        send(p, state, d, false);
    }
}
