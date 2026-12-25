/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;

/** Shipping screen payloads: the server sends a full snapshot (jobs with every option priced), the client sends small actions. */
public final class ShipNet {
    private ShipNet() {}

    public record Snapshot(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(Reg.id("ship_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Snapshot::tag, Snapshot::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, CompoundTag args) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("ship_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.COMPOUND_TAG, Act::args, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snapshot.TYPE, Snapshot.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.ship.ShipClient.snapshot(p.tag())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.args())); });
    }

    public static void open(ServerPlayer p) { send(p, true, "", true); }

    static void send(ServerPlayer p, boolean open, String msg, boolean ok) {
        CompoundTag t = snapshot(p);
        t.putBoolean("open", open); t.putString("msg", msg); t.putBoolean("ok", ok);
        PacketDistributor.sendToPlayer(p, new Snapshot(t));
    }

    static void act(ServerPlayer p, String action, CompoundTag a) {
        String msg = ""; boolean ok = true;
        switch (action) {
            case "send" -> {
                String key = a.getString("key"), opt = a.getString("opt");
                String err;
                try {
                    if (key.startsWith("s")) {
                        ShipData.Shipment s = ShipData.get(p.server).find(Integer.parseInt(key.substring(1)));
                        err = s == null || !Ship.canUse(p, s.owner) || s.stage != ShipData.HELD ? "that order is gone" : Ship.bookPurchase(p, s, opt);
                    } else err = Ship.bookContract(p, Integer.parseInt(key.substring(1)), opt, null);
                } catch (NumberFormatException ex) { err = "bad request"; }
                ok = err == null; msg = ok ? "Done. See the In transit list." : "Could not ship: " + err + ".";
            }
            case "auto" -> {
                String m = a.getString("m");
                ShipData d = ShipData.get(p.server);
                if (m.isEmpty()) d.auto.remove(p.getUUID()); else d.auto.put(p.getUUID(), m);
                d.setDirty();
                msg = m.isEmpty() ? "Big orders will wait for you to choose." : "Big orders will ship by default: " + label(m) + ".";
            }
            case "open" -> { send(p, true, "", true); return; }
            default -> { }
        }
        send(p, false, msg, ok);
    }

    static String label(String key) {
        if (key.equals("truck_u")) return "Truck, uninsured";
        Method m = Method.of(key); return m == null ? key : m.label;
    }

    static CompoundTag snapshot(ServerPlayer p) {
        MinecraftServer sv = p.server;
        CompoundTag t = new CompoundTag();
        t.putLong("bal", Hooks.balance.balance(p));
        t.putString("auto", ShipData.get(sv).auto.getOrDefault(p.getUUID(), ""));
        t.putBoolean("pad", Ship.padFor(p) != null);
        ShipData d = ShipData.get(sv);
        long now = Bank.now(sv);
        ListTag jobs = new ListTag(), transit = new ListTag();
        for (ShipData.Shipment s : d.list) {
            if (!Ship.canUse(p, s.owner)) continue;
            if (s.stage == ShipData.HELD) {
                CompoundTag j = new CompoundTag();
                j.putString("key", "s" + s.id); j.putString("title", s.title); j.putString("sub", "Paid " + Money.fmt(s.value) + ", from " + s.originName);
                j.putInt("n", s.count()); j.putInt("kind", 0); j.putBoolean("can", true);
                j.put("opts", opts(Ship.options(p, s.count(), Ship.purchaseRoute(p, s), Long.MAX_VALUE), 0));
                jobs.add(j);
            } else {
                CompoundTag x = new CompoundTag();
                x.putString("title", s.title); x.putString("method", Method.of(s.method) == null ? s.method : Method.of(s.method).label + (s.insured ? "" : " (uninsured)"));
                x.putInt("stage", s.stage); x.putLong("left", Math.max(0, (s.eta - now) / 20));
                BlockPos dp = s.destPos();
                x.putString("dest", s.stage == ShipData.CARRY ? (s.kind == 1 ? "carry " + s.secs + " crate(s) to " : "pick up at ") + s.destName + (s.destPos() == null ? "" : " " + s.destPos().getX() + ", " + s.destPos().getZ()) : s.kind == 1 ? "to " + s.from : dp == null ? "" : s.destName + " " + dp.getX() + ", " + dp.getZ());
                x.putString("route", s.originName.isEmpty() ? "" : s.originName + " > " + (s.kind == 1 ? s.from : s.destName));
                transit.add(x);
            }
        }
        ContractBoard b = ContractBoard.get(sv);
        for (ContractBoard.Contract c : b.contracts) {
            if (!Ship.shippable(c, p) || Ship.inTransit(sv, c.id)) continue;
            int have = Ship.haveFor(p, c);
            Ship.Route route = Ship.contractRoute(p, c);
            CompoundTag j = new CompoundTag();
            j.putString("key", "c" + c.id);
            j.putString("title", "Contract #" + c.id + ": " + c.qty + "x " + Prices.nice(c.item));
            j.putString("sub", "Pays " + Money.fmt(c.winBid) + ", " + Math.max(0, (c.deliverBy - now) / 1200) + " min left" + (have < c.qty ? "  |  you have " + have + "/" + c.qty : ""));
            j.putInt("n", c.qty); j.putInt("kind", 1); j.putBoolean("can", have >= c.qty);
            j.putLong("pay", c.winBid);
            j.put("opts", opts(Ship.options(p, c.qty, route, c.deliverBy - now), c.winBid));
            jobs.add(j);
        }
        t.put("jobs", jobs); t.put("transit", transit);
        return t;
    }

    private static ListTag opts(List<Ship.Opt> l, long pay) {
        ListTag out = new ListTag();
        for (Ship.Opt o : l) {
            CompoundTag c = new CompoundTag();
            c.putString("k", o.key()); c.putString("label", o.label()); c.putLong("fee", o.fee()); c.putInt("secs", o.secs());
            c.putInt("bonus", (int) Math.round(o.bonus() * 100)); c.putBoolean("ok", o.ok()); c.putString("why", o.why()); c.putString("note", o.note());
            long bonusAmt = pay > 0 && o.bonus() > 0 ? o.fee() + Math.round(pay * o.bonus()) : 0;
            c.putLong("bonusAmt", bonusAmt);
            c.putLong("net", pay > 0 ? pay + bonusAmt - o.fee() : -o.fee());
            out.add(c);
        }
        return out;
    }
}
