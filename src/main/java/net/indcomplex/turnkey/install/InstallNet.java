/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.install;

import net.indcomplex.core.Reg;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.property.Claim;
import net.indcomplex.turnkey.Placed;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.Turnkey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

public final class InstallNet {
    private InstallNet() {}

    /** Set by the client at startup. kind "page" or "marks". */
    public static BiConsumer<String, CompoundTag> clientHandler = (k, d) -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("turnkey_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 32); b.writeNbt(v.data); }, b -> new Req(b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Snap(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("turnkey_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.kind, 16); b.writeNbt(v.data); }, b -> new Snap(b.readUtf(16), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.kind(), p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    /** Rights and the switch are checked in Install; refunds work while switched off. */
    static void handle(ServerPlayer p, String action, CompoundTag d) {
        String key = d.getString("key"), say = answer(p, action, d);
        CompoundTag page = page(p, key, !d.contains("gens") || d.getBoolean("gens"));
        page.putString("say", say);
        PacketDistributor.sendToPlayer(p, new Snap("page", page));
    }
    private static final String CHANGED = "The price has changed. Nothing was paid. Look at it and press again.";
    public static String answer(ServerPlayer p, String action, CompoundTag d) {
        String key = d.getString("key"), say = "";
        Install.sweepNow(p.server);   // a building that just finished: before the price is compared, not after
        Install.Target t = Install.targets(p).stream().filter(x -> x.key().equals(key)).findFirst().orElse(null);
        switch (action) {
            case "buy" -> say = t == null ? "That building is not yours." : !d.contains("shown") || d.getLong("shown") != spotPrice(p, t, d.getString("spot")) ? CHANGED : said(Install.buy(p, List.of(t), List.of(d.getString("spot"))), "Bought. It is installed as soon as the building stands.");
            case "pack" -> say = t == null ? "That building is not yours." : !d.contains("shown") || d.getLong("shown") != Install.packageCost(p, t, d.getString("set"), d.getBoolean("gens")) ? CHANGED : said(Install.buyPackage(p, t, d.getString("set"), d.getBoolean("gens")), "Bought. The crew installs it item by item.");
            case "refund" -> say = said(Install.refund(p, d.getInt("line")), "Paid back to the account that paid.");
            default -> {}
        }
        return say;
    }
    private static long spotPrice(ServerPlayer p, Install.Target t, String id) {
        for (Spot s : Rooms.spots(p.server.overworld(), t.piece(), t.tier(), t.style())) if (s.id().equals(id)) return Install.total(s);
        return -1;
    }
    private static String said(String why, String ok) { return why.isEmpty() ? ok : why; }

    public static CompoundTag page(ServerPlayer p, String key, boolean gens) {
        CompoundTag out = new CompoundTag();
        out.putBoolean("on", Turnkey.on());
        ListTag list = new ListTag();
        Install.Target sel = null;
        for (Install.Target t : Install.targets(p)) {
            if (t.key().equals(key) || key.isEmpty() && sel == null) sel = t;
            CompoundTag c = new CompoundTag();
            c.putString("key", t.key()); c.putString("label", t.label()); c.putInt("x", t.x()); c.putInt("z", t.z()); c.putBoolean("built", t.built());
            list.add(c);
        }
        out.put("list", list);
        if (sel == null) {
            if (!key.isEmpty()) { out.putString("asked", key); out.putString("why", "The building you opened is not there any more, is not yours, or has no places for equipment." + (list.isEmpty() ? "" : " Pick one of your buildings on the left.")); }
            return out;
        }
        out.putString("key", sel.key()); out.putString("label", sel.label());
        MinecraftServer s = p.server;
        ServerLevel lv = s.overworld();
        ConstructData.Site site = sel.site() > 0 ? ConstructData.get(lv).sites.get(sel.site()) : null;
        if (site != null) {
            Claim cl = Install.claimAt(s, site.cx, site.cz);
            if (cl != null) out.putString("power", Turnkey.powerLine.of(s, cl));
        }
        Install.reach(s, sel);
        InstallData data = InstallData.get(s);
        List<Spot> spots = Rooms.spots(lv, sel.piece(), sel.tier(), sel.style());
        ListTag rows = new ListTag();
        for (Spot t : spots) {
            long price = Install.price(t);
            if (price <= 0) continue;
            CompoundTag c = new CompoundTag();
            c.putString("id", t.id()); c.putString("name", Install.itemName(t.item())); c.putBoolean("needed", t.needed()); c.putString("set", Install.setName(t.set()));
            c.putBoolean("inset", !t.set().isEmpty());
            c.putLong("price", price); c.putLong("fee", Spots.fee(price));
            InstallData.Line l = Install.line(data, sel, t.id());
            String in = l != null || t.auto() ? "" : Install.blocked(s, sel, t);   // 040 leadfix
            String state = l != null ? "ordered" : Install.filled(s, sel, t) ? "filled" : t.auto() ? "no free place" : in.isEmpty() ? "empty" : "blocked";
            if (state.equals("blocked")) c.putString("why", "Not free: " + in + " stands there. Take it away first.");
            if (state.equals("no free place")) c.putString("why", "Needs a clear floor of " + t.w() + " x " + t.d() + " blocks, " + t.h() + " high, under a roof. This building has none.");   // 043
            c.putString("state", state);
            if (l != null) { c.putInt("line", l.id); c.putString("why", l.why); }
            rows.add(c);
        }
        out.put("spots", rows);
        out.put("packs", packs(s, sel, spots, gens));
        return out;
    }

    /** One entry per package variant; only what can still be bought is counted. */
    static ListTag packs(MinecraftServer s, Install.Target sel, List<Spot> spots, boolean gens) {
        InstallData data = InstallData.get(s);
        ListTag out = new ListTag();
        for (String set : Install.sets(spots)) {
            long list = 0, fee = 0;
            int n = 0, left = 0;
            for (Spot t : Install.pack(spots, set, gens)) {
                if (Install.price(t) <= 0 || Install.line(data, sel, t.id()) != null || Install.filled(s, sel, t)) continue;
                if (t.auto() || !Install.blocked(s, sel, t).isEmpty()) { left++; continue; }   // 040 leadfix: no room for it: not counted, not charged
                list += Install.price(t); fee += Spots.fee(Install.price(t)); n++;
            }
            CompoundTag c = new CompoundTag();
            c.putString("set", set); c.putString("label", Install.setName(set)); c.putInt("n", n); c.putInt("left", left); c.putLong("list", list); c.putLong("fee", fee);
            out.add(c);
        }
        return out;
    }

    // ------------------------------------------------------------------ the planner
    /** What the planner shows before a building is ordered: each variant with its items, list price, fee and generators. */
    public static ListTag offer(ServerLevel lv, String piece) {
        ListTag out = new ListTag();
        if (!Turnkey.on()) return out;
        // only spots that have a place are sold, so only those are counted
        List<Spot> spots = Spots.of(piece, 0).isEmpty() ? List.of() : Rooms.spots(lv, piece, 0, net.indcomplex.construct.Looks.of(piece).stream().findFirst().orElse(0))
                .stream().filter(t -> !t.auto()).toList();
        if (spots.stream().noneMatch(t -> t.needed() && Install.price(t) > 0)) return out;
        for (String set : Install.sets(spots)) {
            CompoundTag c = new CompoundTag();
            c.putString("set", set); c.putString("label", Install.setName(set));
            long list = 0, fee = 0, genList = 0, genFee = 0;
            StringBuilder items = new StringBuilder(), gens = new StringBuilder();
            for (Spot t : Install.pack(spots, set, true)) {
                long price = Install.price(t);
                StringBuilder b = t.generator() ? gens : items;
                b.append(Install.itemName(t.item())).append(" $").append(String.format("%,d", price)).append('\n');
                if (t.generator()) { genList += price; genFee += Spots.fee(price); } else { list += price; fee += Spots.fee(price); }
            }
            c.putString("items", items.toString()); c.putString("genItems", gens.toString());
            c.putLong("list", list); c.putLong("fee", fee); c.putLong("genList", genList); c.putLong("genFee", genFee);
            out.add(c);
        }
        return out;
    }
    public static void withBuilding(ServerPlayer p, ConstructData.Site site, String set, boolean gens) {
        Install.Target t = site == null ? null : Install.target(p.server, site);
        if (t == null) return;
        InstallData data = InstallData.get(p.server);
        int before = data.nextId;
        String why = Install.buyPackage(p, t, set, gens);
        long charged = data.lines.values().stream().filter(l -> l.id >= before).mapToLong(l -> l.paid).sum();
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Construction] " + (why.isEmpty()
                ? "Equipment bought too for $" + String.format("%,d", charged) + ": it is installed when the building stands." : "The building is ordered, but not the equipment: " + why)));
    }

    // ------------------------------------------------------------------ marks on the floor
    private static final int NEAR = 72, MOST = 80;
    private static final Set<UUID> SHOWN = new HashSet<>();
    static void forget() { SHOWN.clear(); }

    static void marks(MinecraftServer s) {
        ServerLevel lv = s.overworld();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            ListTag out = new ListTag();
            if (Turnkey.on() && p.level() == lv) for (ConstructData.Site c : ConstructData.get(lv).sites.values()) {
                if (!c.done || c.wall || Math.abs(c.cx - p.getBlockX()) > NEAR + 64 || Math.abs(c.cz - p.getBlockZ()) > NEAR + 64
                        || Spots.of(c.what, c.style).isEmpty() || !Install.may(p, c)) continue;
                InstallData data = InstallData.get(s);
                for (Spot t : Rooms.spots(lv, c.what, c.tier, c.style)) {
                    Placed at = Install.price(t) <= 0 ? null : Install.at(s, c, t);
                    if (at == null || out.size() >= MOST || !at.min().closerThan(p.blockPosition(), NEAR)
                            || !Install.loaded(lv, at.min(), at.max()) || Spots.filled(lv, at)) continue;
                    boolean ordered = false;
                    for (InstallData.Line l : data.lines.values()) if (l.site == c.id && l.spot.equals(t.id())) ordered = true;
                    CompoundTag m = new CompoundTag();
                    m.putLong("a", at.min().asLong()); m.putLong("b", at.max().asLong());
                    m.putInt("k", ordered ? 2 : t.needed() ? 0 : 1); m.putString("item", t.item());
                    m.putString("key", "s" + c.id); m.putString("spot", t.id()); m.putString("piece", c.what); m.putBoolean("needed", t.needed()); m.putLong("price", Install.total(t));
                    out.add(m);
                }
            }
            if (out.isEmpty() && !SHOWN.remove(p.getUUID())) continue;
            if (!out.isEmpty()) SHOWN.add(p.getUUID());
            CompoundTag t = new CompoundTag();
            t.put("marks", out);
            PacketDistributor.sendToPlayer(p, new Snap("marks", t));
        }
    }
}
