/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.landsale;

import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.hq.HqConfig;
import net.indcomplex.hq.Outcome;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public final class LandNet {
    private LandNet() {}

    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static BiConsumer<String, CompoundTag> clientHandler = (k, d) -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("land_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 64); b.writeNbt(v.data); }, b -> new Req(b.readUtf(64), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("land_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.kind, 32); b.writeNbt(v.data); }, b -> new Snap(b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.kind(), p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    public static void send(ServerPlayer p, String kind, CompoundTag data) { PacketDistributor.sendToPlayer(p, new Snap(kind, data)); }

    /** Every action checks the switch and the player's rights on the server. */
    static void handle(ServerPlayer p, String action, CompoundTag d) {
        ServerLevel ow = p.server.overworld();
        LandSize size = LandSize.S;
        for (LandSize v : LandSize.values()) if (v.name().equals(d.getString("size"))) size = v;
        int x = Math.max(-30000000, Math.min(30000000, d.getInt("x"))), z = Math.max(-30000000, Math.min(30000000, d.getInt("z")));
        if (!Land.on()) { CompoundTag t = state(p); t.putString("say", HqConfig.OFF); send(p, action.equals("open") ? "open" : "said", t); return; }
        switch (action) {
            case "open" -> send(p, "open", state(p));
            case "quote" -> send(p, "quote", quoted(p, size, x, z));
            case "buy" -> {
                Outcome o = Land.buy(p, size, x, z, d.getLong("price"), false);
                String say = o.say();
                if (o.ok() && d.getBoolean("flat")) {
                    var deeds = net.indcomplex.property.PropertyData.get(p.server.overworld()).deeds;
                    var c = deeds.get(deeds.size() - 1);
                    String no = net.indcomplex.campus.Flat.order(p.server.overworld(), c, p.getUUID());
                    say += no.isEmpty() ? " The builders make it flat and fill it in now, that takes about " + net.indcomplex.campus.Flat.minutes(c) + " minutes. You hear when it is done." : " It is not made flat: " + no;
                }
                CompoundTag t = state(p);
                t.putString("say", say); t.putBoolean("ok", o.ok());
                send(p, "said", t);
                send(p, "quote", quoted(p, size, x, z));
            }
            case "find", "dock", "mine" -> {
                boolean dock = action.equals("dock"), mine = action.equals("mine");
                Land.Found f = mine ? Land.nextToLand(p, size) : dock ? Land.nextToDock(p, size) : Land.findFree(p, size, new BlockPos(x, 0, z));
                List<Area> found = f.spots();
                CompoundTag t = new CompoundTag();
                ListTag l = new ListTag();
                for (Area a : found) l.add(a.toTag());
                t.put("spots", l);
                t.putBoolean("wait", f.waiting());
                if (mine && Land.parcelsOf(p).isEmpty() && found.isEmpty()) { t.putString("say", "You own no land yet. Buy a first plot, then this shows what is free beside it."); send(p, "spots", t); return; }
                boolean owns = !dock || PropertyData.get(ow).exts.stream().anyMatch(c -> "drydock".equals(c.lotKind) && c.owner != null && c.isMember(p.getUUID()));
                t.putString("say", !owns ? "You own no dock yet." : f.waiting() ? "Still checking the ground, one moment."
                        : !found.isEmpty() ? "Press a number to look at that square." + (f.poor() ? " You cannot pay for all of these yet." : "")
                                + (f.unseen() ? " Some are on land nobody has visited: what stands there is only known once you go." : "")
                        : f.why() != null ? f.why()
                        : mine ? "No free square of this size touches your land. Try another size, or pay the way that land was paid."
                        : dock ? "There is no free land of this size beside your dock. A headquarters can stand on the dock lot itself."
                        : "No free square found near the middle of the map view. Move the view and press Find again.");
                send(p, "spots", t);
            }
            case "edges" -> {
                Area a = size.at(x, z);
                LandEdges.show(p, a);
                CompoundTag t = state(p);
                t.putString("say", "The edges are marked for five minutes. Walk to " + a.cx() + ", " + a.cz() + " to see them.");
                t.putBoolean("ok", true);
                send(p, "said", t);
            }
            case "bigland" -> {
                CompoundTag t = state(p);
                ListTag l = new ListTag();
                var full = new java.util.ArrayList<String>();
                boolean open = net.indcomplex.area.BigLand.on();
                if (open) for (Area a : net.indcomplex.area.BigLand.spots(p.server.overworld(), size, p.getUUID(), p.getBlockX(), p.getBlockZ(), full)) l.add(a.toTag());
                t.put("spots", l);
                t.putString("say", !open ? "Huge land is not for sale right now."
                        : l.isEmpty() ? "All ten huge lands are full for this size."
                        : "Free squares, nearest first. Press a number, or fly there from a main airport." + (full.isEmpty() ? "" : " Full: " + String.join(", ", full) + "."));
                send(p, "spots", t);
            }
            case "parks" -> send(p, "parks", net.indcomplex.area.Parks.state(p));
            case "park_buy" -> {
                String say = net.indcomplex.area.Parks.buy(p, d.getString("area"), d.getString("plot"), d.getLong("price"));
                CompoundTag t = net.indcomplex.area.Parks.state(p);
                t.putString("say", say);
                send(p, "parks", t);
            }
            default -> { }
        }
    }

    private static CompoundTag state(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.putInt("px", p.getBlockX()); t.putInt("pz", p.getBlockZ());
        t.putBoolean("nomap", !net.indcomplex.map.NationMap.mapMode);
        t.putString("paying", Business.payerName(p));
        t.putInt("held", Land.held(p.server.overworld(), p.getUUID(), Business.payerOf(p)));
        ListTag l = new ListTag();
        for (Claim c : Land.parcelsOf(p)) l.add(Area.of(c).toTag());
        t.put("mine", l);
        return t;
    }

    /** package-visible for the check: what the screen gets for a quote */
    static CompoundTag quoted(ServerPlayer p, LandSize size, int x, int z) {
        ServerLevel ow = p.server.overworld();
        LandQuote q = Land.quote(p, size, x, z);
        CompoundTag t = state(p);
        Area a = q.area();
        t.putInt("most", Land.most(a));
        t.putInt("held", Land.held(ow, p.getUUID(), Business.payerOf(p), net.indcomplex.area.BigLand.inBlock(a)));
        t.put("area", a.toTag());
        t.putString("size", size.name());
        t.putString("country", q.nation().isEmpty() ? "No country (Land Registry)" : net.indcomplex.factions.Nation.shortName(q.nation()));
        t.putBoolean("coast", q.coast());
        t.putLong("price", q.price()); t.putLong("sell", q.sellBack()); t.putLong("fee", q.powerFee());
        BlockPos town = Hooks.townCenter.get(ow);
        t.putInt("far", (int) Math.hypot(a.cx() - town.getX(), a.cz() - town.getZ()));
        if (net.indcomplex.estate.Estate.on()) net.indcomplex.estate.LandGrow.describe(ow, size, a, t);
        else {
            String launch = Land.launchRefusal(ow, a);
            t.putString("launch", launch == null ? "Far enough from towns for a launch pad." : launch);
        }
        ListTag no = new ListTag();
        boolean wait = false;
        for (Refusal r : q.refusals()) { if (r.code().equals("wait")) wait = true; no.add(StringTag.valueOf(r.say())); }
        t.put("no", no);
        t.putBoolean("wait", wait);
        t.putBoolean("own", q.refusals().stream().anyMatch(r -> r.code().equals("own")));
        ListTag near = new ListTag();
        Area view = a.grow(1500);
        PropertyData d = PropertyData.get(ow);
        List<Claim> all = new ArrayList<>(d.lots.values()); all.addAll(d.exts); all.addAll(d.deeds);
        for (Claim c : all) {
            if (near.size() >= 400 || !view.intersects(Area.of(c)) || c.isMember(p.getUUID())) continue;
            near.add(Area.of(c).toTag());
        }
        t.putString("joins", net.indcomplex.campus.SiteLand.joins(ow, p.getUUID(), Business.payerOf(p), a));   // 042 milsite
        t.put("near", near);
        return t;
    }
}
