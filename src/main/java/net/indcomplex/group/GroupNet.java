/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.group;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizNet;
import net.indcomplex.business.BizOps;
import net.indcomplex.company.CompanyData;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.HqQueue;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;
import java.util.function.BiConsumer;

public final class GroupNet {
    private GroupNet() {}

    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static BiConsumer<String, CompoundTag> clientHandler = (k, d) -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("group_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 64); b.writeNbt(v.data); }, b -> new Req(b.readUtf(64), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Snap(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("group_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.kind, 32); b.writeNbt(v.data); }, b -> new Snap(b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.kind(), p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data()));
        });
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("companies").then(Commands.literal("parent")
                .executes(c -> { open(c.getSource().getPlayerOrException()); return 1; })));
    }

    public static void open(ServerPlayer p) { send(p, "open", state(p, "", true)); }

    private static void send(ServerPlayer p, String kind, CompoundTag t) { PacketDistributor.sendToPlayer(p, new Snap(kind, t)); }

    private static final int MAX_ROWS = 120;

    static CompoundTag state(ServerPlayer p, String say, boolean ok) {
        BizData bd = BizData.get(p.server); CompanyData cd = CompanyData.get(p.server);
        CompoundTag t = new CompoundTag();
        ListTag rows = new ListTag();
        var all = GroupView.rows(p, false);
        for (Row r : all.subList(0, Math.min(MAX_ROWS, all.size()))) rows.add(r.toTag());
        t.put("rows", rows);
        t.putInt("more", Math.max(0, all.size() - MAX_ROWS));
        var mine = GroupOps.holdingOf(bd, p.getUUID());
        t.putString("parent", mine == null ? "" : mine.name);
        t.putLong("own", Bank.balance(p));
        ListTag group = new ListTag();
        if (mine != null) {
            group.add(entry(mine, p.getUUID()));
            for (var b : GroupOps.daughters(bd, cd, mine.id)) if (b.role(p.getUUID()) >= BizData.OWNER) group.add(entry(b, p.getUUID()));
        }
        t.put("group", group);
        t.putString("say", say.isEmpty() && !GroupOps.on() ? GroupOps.OFF : say);
        t.putBoolean("ok", ok && GroupOps.on());
        return t;
    }

    private static CompoundTag entry(BizData.Biz b, UUID u) {
        CompoundTag c = new CompoundTag();
        c.putString("id", b.id); c.putString("name", b.name); c.putBoolean("holding", b.holding);
        GroupMoney.split(b, u, c);
        return c;
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        if (action.equals("refresh")) { send(p, "state", state(p, "", true)); return; }
        if (action.equals("find")) { send(p, "found", GroupOrders.find(p, d)); return; }
        Outcome o;
        try { o = perform(p, action, d); }
        catch (Exception ex) {
            net.indcomplex.IndComplex.LOG.error("[group] {} failed", action, ex);
            o = Outcome.no("Something went wrong, nothing was changed.");
        }
        if (o.ok() && o.say().isEmpty()) return;   // another screen was opened
        send(p, "state", state(p, o.say(), o.ok()));
    }

    private static Outcome from(String error, String done) { return error == null ? Outcome.yes(done) : Outcome.no(error); }

    /** One button, from the screen or from the headquarters tab. */
    static Outcome perform(ServerPlayer p, String action, CompoundTag d) {
        BizData bd = BizData.get(p.server); EconData ed = EconData.get(p.server); CompanyData cd = CompanyData.get(p.server); GroupData g = GroupData.get(p.server);
        UUID u = p.getUUID();
        long day = Bank.day(p.server);
        String id = d.getString("biz");
        BizData.Biz b = bd.biz.get(id);
        switch (action) {
            case "screen" -> { open(p); return Outcome.yes(""); }
            case "openbiz" -> {
                String r = BizOps.select(bd, u, id);
                if (r != null) return Outcome.no(r);
                BizNet.openBiz(p);
                return Outcome.yes("");
            }
            case "companies" -> { p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withSuppressedOutput(), "companies"); return Outcome.yes(""); }
            case "found" -> {
                return from(GroupOps.found(ed, bd, cd, u, p.getGameProfile().getName(), d.getString("name"), 0xE8A428, day),
                        d.getString("name").trim() + " is founded. " + Money.fmt(GroupOps.FOUND_FEE) + " paid. Now put your companies under it.");
            }
            case "join" -> { return from(GroupOps.join(bd, cd, g, u, id, day), b == null ? "" : b.name + " is now under your parent company."); }
            case "leave" -> { return from(GroupOps.leave(bd, cd, g, u, id, day), b == null ? "" : b.name + " left the group. Its money and property stayed with it."); }
            case "yes", "no" -> {
                return from(GroupOps.answer(bd, g, u, id, d.getString("parent"), action.equals("yes"), day),
                        action.equals("yes") ? "You said yes. The owner can now put it under the parent company." : "You said no. Nothing changes.");
            }
            case "money" -> {
                String fromId = d.getString("from"), toId = d.getString("to");
                long amt = d.getLong("amt");
                BizData.Biz f = bd.biz.get(fromId), to = bd.biz.get(toId);
                long reach = f == null ? 0 : GroupMoney.reaches(f, u, Math.max(0, amt));
                String r = GroupMoney.move(ed, bd, cd, u, fromId, toId, amt, day);
                if (r != null) return Outcome.no(r);
                var there = GroupOps.others(to, u);
                return Outcome.yes((reach == amt ? Money.fmt(amt) + " moved from " + f.name + " to " + to.name + "."
                        : f.name + " paid out " + Money.fmt(amt) + " by shares. " + Money.fmt(reach) + " reached " + to.name + ", the rest went to the other shareholders.")
                        + (there.isEmpty() ? "" : " " + to.name + " is shared with " + GroupOps.names(to, there) + ", so part of that account is theirs."));
            }
            case "hq" -> {   // a button of another system, on a row that stands still; only one this screen really shows
                boolean shown = GroupView.rows(p, false).stream().anyMatch(r -> r.actions().stream().anyMatch(a -> a.id().equals("hq") && a.args().equals(d)));
                if (!shown) return Outcome.no("That button is out of date. Look at the screen again.");
                return HqQueue.run(p, d.getString("provider"), d.getString("do"), d.getCompound("args"));
            }
            default -> { return GroupOrders.perform(p, action, d); }
        }
    }
}
