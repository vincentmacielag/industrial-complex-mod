/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.haul;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Money;
import net.indcomplex.map.NationMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;

/** Hauling packets: the server sends the screen ready-made (texts and numbers) and the on-screen line; the client sends small actions. */
public final class HaulNet {
    private HaulNet() {}

    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("haul_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Hud(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Hud> TYPE = new Type<>(Reg.id("haul_hud"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Hud> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Hud::tag, Hud::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, int id) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("haul_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.VAR_INT, Act::id, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.haul.HaulClient.state(p.tag())));
        r.playToClient(Hud.TYPE, Hud.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.haul.HaulClient.hud(p.tag())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.id())); });
    }

    static void act(ServerPlayer p, String action, int id) {
        String why = null, done = "";
        switch (action) {
            case "accept" -> { why = Haul.accept(p, id); done = "Accepted. Directions are in the chat."; }
            case "load" -> { why = Haul.start(p, false); done = "Loading takes 10 seconds. Stay stopped."; }
            case "unload" -> { why = Haul.start(p, true); done = "Unloading takes 10 seconds. Stay stopped."; }
            case "reclaim" -> { why = Haul.reclaim(p); done = "The cargo is back at the pickup yard."; }
            case "abandon" -> { why = Haul.abandon(p); done = "Load abandoned."; }
            case "open" -> { open(p, "", true, true); return; }
            case "refresh" -> { open(p, "", true, false); return; }
            default -> done = "";
        }
        if (why != null && why.isEmpty()) why = "That could not be done; the chat says why.";
        open(p, why == null ? done : why, why == null, false);
    }

    static void open(ServerPlayer p, String msg, boolean ok, boolean open) {
        CompoundTag t = snapshot(p);
        t.putString("msg", msg); t.putBoolean("ok", ok); t.putBoolean("open", open);
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    /** "/haul" typed in chat: the screen has no Home button */
    static void command(ServerPlayer p) {
        CompoundTag t = snapshot(p);
        t.putString("msg", ""); t.putBoolean("open", true); t.putBoolean("cmd", true);
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    static void hud(ServerPlayer p, String line, int x, int z) {
        CompoundTag t = new CompoundTag();
        if (line != null) { t.putString("line", line); t.putInt("x", x); t.putInt("z", z); }
        PacketDistributor.sendToPlayer(p, new Hud(t));
    }

    private static ListTag lines(String... s) {
        ListTag l = new ListTag();
        for (String x : s) if (x != null) l.add(net.minecraft.nbt.StringTag.valueOf(x));
        return l;
    }

    static CompoundTag snapshot(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.putLong("bal", Hooks.balance.balance(p));
        NationMap m = NationMap.of(p.server.overworld());
        HaulData d = HaulData.get(p.server);
        HaulData.Job j = Haul.jobFor(p);
        if (j != null && Haul.on()) {
            boolean loaded = j.state == HaulData.LOADED;
            CompoundTag c = new CompoundTag();
            c.putString("title", j.tonnes + " t " + j.goods + " for " + Firms.firmName(j.firm) + (j.cls == HaulPay.FRAGILE ? " (fragile: damage counts double)" : j.cls == HaulPay.RUSH ? " (rush)" : ""));
            c.put("lines", lines(
                    (loaded ? "Picked up at the " : "1. Load at the ") + j.fromName + ", x " + j.fromX + " z " + j.fromZ + (loaded ? "" : ": " + Firms.way(p.getX(), p.getZ(), j.fromX, j.fromZ)),
                    (loaded ? "Deliver to the " : "2. Deliver to the ") + j.toName + ", x " + j.toX + " z " + j.toZ + (loaded ? ": " + Firms.way(p.getX(), p.getZ(), j.toX, j.toZ) : "") + " (" + Firms.firmName(j.toFirm) + ")",
                    "Pay " + Money.fmt(loaded ? Haul.payNow(j) : j.pay) + (loaded && Haul.payNow(j) < j.pay ? " of " + Money.fmt(j.pay) : "") + ", deposit " + Money.fmt(j.deposit) + " comes back"
                            + (j.bizId.isEmpty() ? "" : ", paid to the company"),
                    j.started ? "Time left for full pay " + Haul.clock(Math.max(0, j.deadline - j.ticks)) + ", damage " + Math.round(j.damage * 100) + "%" + (j.lost ? ", truck lost once: pay is three quarters" : "") + (j.airlifted ? ", airlifted: half pay" : "")
                            : "Time for full pay " + Haul.clock(j.deadline) + ", counted from loading. Needs a " + Haul.need(j.tonnes) + "."));
            c.putBoolean("loaded", loaded);
            c.putBoolean("mine", j.owner.equals(p.getUUID()));
            t.put("job", c);
        }
        ListTag offers = new ListTag();
        String note = "";
        if (!Haul.on()) note = Haul.OFF;
        else if (m == null) note = "This world has no nations map, so there are no firms to haul for.";
        else {
            List<HaulData.Job> b = Haul.board(p);
            boolean shipping = net.indcomplex.core.CompanyKind.is(net.indcomplex.business.Business.payerOf(p), "shipping");
            List<HaulData.Job> sorted = new ArrayList<>(b);
            sorted.sort(Comparator.comparingInt(o -> Firms.dist(p.getX(), p.getZ(), o.fromX, o.fromZ)));
            for (HaulData.Job o : sorted) {
                long pay = shipping ? HaulPay.shipping(o.pay) : o.pay;
                CompoundTag c = new CompoundTag();
                c.putInt("id", o.id);
                c.putString("title", o.tonnes + " t " + o.goods + "  " + Money.fmt(pay) + "  (deposit " + Money.fmt(HaulPay.deposit(pay)) + ")");
                c.putString("from", "From " + o.fromName + ", " + Firms.way(p.getX(), p.getZ(), o.fromX, o.fromZ) + " of you");
                c.putString("to", "To " + o.toName + ", " + String.format(Locale.US, "%,d", o.distance()) + " blocks, " + Haul.clock(o.deadline) + ", needs a " + Haul.need(o.tonnes));
                offers.add(c);
            }
            if (b.isEmpty()) note = "No firm has a yard on this land to haul from. Try the mainland.";
            else if (shipping) note = "Shipping company: 12 offers and 10% more pay.";
        }
        t.put("offers", offers);
        t.putString("note", note);
        t.putString("last", d.last.getOrDefault(p.getUUID(), ""));
        return t;
    }
}
