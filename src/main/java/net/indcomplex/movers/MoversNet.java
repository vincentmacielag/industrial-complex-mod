/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.movers;

import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.property.Claim;
import net.indcomplex.property.ParkLayout;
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

import java.util.*;
import java.util.function.Consumer;

public final class MoversNet {
    private MoversNet() {}

    public record Act(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("movers_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = ByteBufCodecs.COMPOUND_TAG.map(Act::new, Act::tag).cast();
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record View(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(Reg.id("movers_view"));
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = ByteBufCodecs.COMPOUND_TAG.map(View::new, View::tag).cast();
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Set by the client. */
    public static Consumer<CompoundTag> client = t -> {};

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.tag()); });
        r.playToClient(View.TYPE, View.CODEC, (p, ctx) -> client.accept(p.tag()));
    }

    static String name(Claim c) {
        if (c.kind == Claim.Kind.LOT) return ParkLayout.lot(c.id).name();
        if (c.kind == Claim.Kind.EXT) return (c.business.isEmpty() ? "Building" : c.business) + " at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2;
        return "Land at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2;
    }

    private static void handle(ServerPlayer p, CompoundTag t) {
        MinecraftServer s = p.server;
        String op = t.getString("op"), msg = "";
        Claim at = Survey.claim(s, t.getString("at"));
        if (!Lanes.on("tools") || at == null || !Survey.may(s, p.getUUID(), at)) {
            CompoundTag v = new CompoundTag();
            v.putString("msg", !Lanes.on("tools") ? "Movers are switched off on this server." : "Only the owner can hire movers (for company property, the company's Owner).");
            PacketDistributor.sendToPlayer(p, new View(v));
            return;
        }
        switch (op) {
            case "confirm" -> {
                Set<String> ticked = new HashSet<>();
                for (var k : t.getList("ticked", 8)) ticked.add(k.getAsString());
                Claim to = Survey.claim(s, t.getString("to"));
                String why = to == null ? "Pick where to move to." : Moves.hire(s, p.getUUID(), at, to, ticked);
                msg = why == null ? "Movers booked." : why;
            }
            case "cancel" -> {
                CompoundTag j = Moves.job(Store.state(s), t.getInt("id"));
                msg = j != null && j.getUUID("hirer").equals(p.getUUID()) && Moves.cancel(s, t.getInt("id")) ? "Cancelled. You have your money back." : "Too late to cancel.";
            }
            case "deliver" -> {
                Set<Integer> jobs = new LinkedHashSet<>();
                for (var u : Store.truck(Store.state(s))) if (((CompoundTag) u).getString("ownerKey").equals(Survey.ownerKey(at))) jobs.add(((CompoundTag) u).getInt("job"));
                int n = 0;
                boolean later = false;
                for (int j : jobs) { int r = Moves.deliver(s, p.getUUID(), j, at, null); if (r < 0) later = true; else n += r; }
                msg = later && n == 0 ? "Checking... try again in a moment." : n == 0 ? "Nothing fits here. It stays on the truck." : "Delivered " + n + ".";
            }
            case "setdown" -> {
                String why = Moves.setDown(s, p.getUUID(), t.getInt("uid"), p.blockPosition(), p.getDirection());
                msg = why == null ? "Set down." : why;
            }
            default -> { }
        }
        PacketDistributor.sendToPlayer(p, new View(view(p, at, t.getString("to"), msg)));
    }

    static CompoundTag view(ServerPlayer p, Claim at, String toRef, String msg) {
        MinecraftServer s = p.server;
        CompoundTag v = new CompoundTag(), state = Store.state(s);
        v.putString("at", Survey.claimRef(at));
        v.putString("atName", name(at));
        v.putString("msg", msg);
        ListTag targets = new ListTag();
        Claim to = null;
        for (Claim c : Survey.claimsOf(s, p.getUUID())) {
            if (c == at || c.kind == Claim.Kind.DEED || Survey.notReady(c) != null || !Survey.ownerKey(c).equals(Survey.ownerKey(at))) continue;
            CompoundTag e = new CompoundTag();
            e.putString("ref", Survey.claimRef(c));
            e.putString("name", name(c));
            targets.add(e);
            if (to == null || Survey.claimRef(c).equals(toRef)) to = c;
        }
        v.put("targets", targets);
        if (to != null) v.putString("to", Survey.claimRef(to));
        for (var t : Store.jobs(state)) {
            CompoundTag j = (CompoundTag) t;
            if (!j.getUUID("hirer").equals(p.getUUID())) continue;
            v.putInt("job", j.getInt("id"));
            v.putLong("due", Math.max(0, j.getLong("readyAt") - s.overworld().getGameTime()) / 20);
        }
        ListTag truck = new ListTag();
        for (var t : Store.truck(state)) {
            CompoundTag u = (CompoundTag) t;
            if (!u.getString("ownerKey").equals(Survey.ownerKey(at))) continue;
            CompoundTag e = new CompoundTag();
            e.putInt("uid", u.getInt("uid"));
            e.putString("label", u.getString("label") + (u.getInt("items") > 0 ? " (" + u.getInt("items") + " items)" : ""));
            truck.add(e);
        }
        v.put("truck", truck);
        ListTag rows = new ListTag();
        if (Survey.ready(s.overworld(), at) && (to == null || Survey.ready(s.overworld(), to))) {
            List<Survey.Found> found = Survey.scan(s, at, p.getUUID());
            List<CompoundTag> all = new ArrayList<>();
            for (Survey.Found f : found) {
                CompoundTag e = new CompoundTag();
                e.putString("key", f.key());
                e.putString("label", f.unit.getString("label") + (f.unit.getInt("items") > 0 ? " (" + f.unit.getInt("items") + " items)" : ""));
                e.putString("type", f.unit.getString("type"));
                e.putString("stay", f.stay == null ? "" : f.stay);
                e.putInt("group", f.group);
                rows.add(e);
            }
            if (to != null) v.putDouble("dist", Math.sqrt(at.center(0).distSqr(to.center(0))));
        } else v.putBoolean("wait", true);
        v.put("rows", rows);
        v.putLong("bal", Tx.balance(s, Survey.ownerKey(at)));
        return v;
    }

    /** The fee and seconds for the ticked rows of a view: the same sum the server charges. */
    public static long[] quote(CompoundTag view, Set<String> ticked) {
        List<CompoundTag> units = new ArrayList<>();
        for (var t : view.getList("rows", 10)) if (ticked.contains(((CompoundTag) t).getString("key"))) units.add((CompoundTag) t);
        return Survey.price(units, view.getDouble("dist"));
    }
}
