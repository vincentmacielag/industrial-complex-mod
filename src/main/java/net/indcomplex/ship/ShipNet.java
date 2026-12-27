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
                err = book(p, key, opt);
                ok = err == null; msg = ok ? "Done. See the In transit list." : "Could not ship: " + err + ".";
            }
            case "all" -> {
                msg = shipAll(p);
                ok = msg.startsWith("Shipped ") && !msg.startsWith("Shipped 0 ");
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

    /** One waiting order or won contract, sent by one method: the same checks and fee whether it goes alone or with the rest. null = sent. */
    private static String book(ServerPlayer p, String key, String opt) {
        try {
            if (!key.startsWith("s")) return Ship.bookContract(p, Integer.parseInt(key.substring(1)), opt, null);
            ShipData.Shipment s = ShipData.get(p.server).find(Integer.parseInt(key.substring(1)));
            return s == null || !Ship.canUse(p, s.owner) || s.stage != ShipData.HELD ? "that order is gone" : Ship.bookPurchase(p, s, opt);
        } catch (NumberFormatException ex) { return "bad request"; }
    }

    /** Every waiting job by the player's default way. Each order is checked and charged as if sent alone; the answer says what went. */
    static String shipAll(ServerPlayer p) {
        String way = ShipData.get(p.server).auto.getOrDefault(p.getUUID(), "");
        if (way.isEmpty()) return "Set a default first.";
        ShipData d = ShipData.get(p.server);
        long fees = 0;
        int sent = 0, all = 0;
        String left = "";
        ListTag jobs = snapshot(p).getList("jobs", 10);
        for (int i = 0; i < jobs.size(); i++) {
            CompoundTag j = jobs.getCompound(i);
            // a company member's order goes to where the presser stands but only its buyer can collect it: never with the rest
            if (j.getBoolean("others")) continue;
            all++;
            String key = j.getString("key");
            ShipData.Shipment held = key.startsWith("s") ? d.find(Integer.parseInt(key.substring(1))) : null;
            int first = d.nextId;
            String err = j.getBoolean("can") ? book(p, key, way) : "you do not have the goods";
            if (err == null) {
                sent++;
                // the fee of what was booked, whoever pays it and whenever
                if (held != null) fees += held.fee;
                else for (ShipData.Shipment s : d.list) if (s.id >= first) fees += s.fee;
            } else if (left.isEmpty()) left = " Not sent: " + j.getString("title") + " (" + err + ").";
        }
        return "Shipped " + sent + " of " + all + (fees > 0 ? ", fees " + Money.fmt(fees) : "") + "." + left;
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
                boolean others = !s.owner.equals(p.getUUID());
                j.putString("key", "s" + s.id); j.putString("title", s.title); j.putBoolean("others", others);
                j.putString("sub", (others ? s.ownerName + "'s order" : "Paid " + Money.fmt(s.value)) + ", from " + s.originName);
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
        var om = net.indcomplex.orders.OrderManager.get(sv);
        List<ShipCrateBE> cachedCrates = null;
        for (ContractBoard.Contract c : b.contracts) {
            if (!Ship.shippable(c, p) || Ship.inTransit(sv, c.id)) continue;
            if (cachedCrates == null) cachedCrates = Ship.cratesFor(p);
            int have = Ship.haveFor(p, c, cachedCrates);
            Ship.Route route = Ship.contractRoute(p, c);
            CompoundTag j = new CompoundTag();
            j.putString("key", "c" + c.id); j.putString("item", c.item);
            j.putString("title", "Contract #" + c.id + ": " + c.qty + "x " + Prices.nice(c.item));
            String where = "", state = "", issue = "";
            if (c.winner != null) {
                for (var o : om.orders(c.winner)) {
                    if (o.contractId == c.id && !o.state.over()) {
                        where = om.whereParts(o);
                        state = o.paused ? "PAUSED" : o.state.name();
                        issue = !o.shipProblem.isEmpty() ? o.shipProblem : !o.noWay.isEmpty() ? o.noWay : o.state == net.indcomplex.orders.Order.State.BLOCKED ? o.note : "";
                        break;
                    }
                }
            }
            String extra = "";
            if (have < c.qty) {
                extra = "  |  you have " + have + "/" + c.qty;
                if (!issue.isEmpty()) extra += " (" + issue + ")";
                else if (!where.isEmpty()) extra += " (" + where + ")";
                else if ("PAUSED".equals(state)) extra += " (paused)";
            } else if (!issue.isEmpty()) {
                extra = "  |  " + issue;
            }
            j.putString("sub", "Pays " + Money.fmt(c.winBid) + ", " + Math.max(0, (c.deliverBy - now) / 1200) + " min left" + extra);
            j.putString("where", where);
            j.putString("loc", where);
            j.putString("state", state);
            j.putString("status", state);
            j.putString("issue", issue);
            j.putString("blocker", issue);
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
