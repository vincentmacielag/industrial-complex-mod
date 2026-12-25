/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.news;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.StockData;
import net.indcomplex.factions.Nation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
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

public final class NewsNet {
    private NewsNet() {}

    public record Snapshot(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(Reg.id("tablet_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Snapshot::tag, Snapshot::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, CompoundTag args) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("tablet_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.COMPOUND_TAG, Act::args, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Breaking(String kind, String headline, int color) implements CustomPacketPayload {
        public static final Type<Breaking> TYPE = new Type<>(Reg.id("news_breaking"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Breaking> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Breaking::kind, ByteBufCodecs.STRING_UTF8, Breaking::headline, ByteBufCodecs.INT, Breaking::color, Breaking::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snapshot.TYPE, Snapshot.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.news.NewsClient.snapshot(p.tag())));
        r.playToClient(Breaking.TYPE, Breaking.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.news.NewsClient.breaking(p.kind(), p.headline(), p.color())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.args()));
        });
    }

    static void open(ServerPlayer p) { PacketDistributor.sendToPlayer(p, new Snapshot(snapshot(p, true))); }

    static void breaking(MinecraftServer s, NewsData.Story st) {
        PacketDistributor.sendToAllPlayers(new Breaking(st.kind, st.headline, st.color));
    }

    static void act(ServerPlayer p, String action, CompoundTag a) {
        switch (action) {
            case "refresh" -> PacketDistributor.sendToPlayer(p, new Snapshot(snapshot(p, false)));
            case "seen" -> {
                NewsData d = NewsData.get(p.server);
                int id = a.getInt("id");
                if (id > d.seen.getOrDefault(p.getUUID(), 0)) { d.seen.put(p.getUUID(), id); d.setDirty(); }
            }
            case "market" -> EconNet.open(p, "", "", false);
            case "contracts" -> EconNet.open(p, "contracts", "", false);
            case "bank" -> EconNet.open(p, "bank", "", false);
            default -> { }
        }
    }

    static CompoundTag snapshot(ServerPlayer p, boolean open) {
        MinecraftServer sv = p.server;
        NewsData d = NewsData.get(sv);
        CompoundTag t = new CompoundTag();
        t.putBoolean("open", open);
        long now = sv.overworld().getGameTime();
        t.putLong("now", now);
        t.putLong("dayTime", sv.overworld().getDayTime());
        t.putLong("day", Bank.day(sv));
        t.putLong("bal", Bank.balance(p));
        t.putString("name", p.getGameProfile().getName());
        int seen = d.seen.getOrDefault(p.getUUID(), 0), unread = 0;
        ListTag stories = new ListTag();
        int sent = 0;
        for (int i = d.stories.size() - 1; i >= 0; i--) {
            NewsData.Story s = d.stories.get(i);
            if (s.id > seen) unread++;
            if (sent >= 120) continue;
            sent++;
            CompoundTag c = new CompoundTag();
            c.putInt("id", s.id); c.putString("kind", s.kind); c.putString("h", s.headline); c.putString("d", s.detail);
            c.putLong("t", s.time); c.putString("nat", s.nation); c.putString("pl", s.players);
            c.putString("natName", News.nationName(s.nation) == null ? "" : News.nationName(s.nation));
            c.putInt("col", s.color); c.putBoolean("big", s.big); c.putLong("amt", s.amount);
            if (s.hasPos) { c.putBoolean("pos", true); c.putInt("x", s.x); c.putInt("y", s.y); c.putInt("z", s.z); }
            stories.add(c);
        }
        t.put("stories", stories);
        t.putInt("unread", unread);
        ListTag wanted = new ListTag();
        for (ServerPlayer o : sv.getPlayerList().getPlayers()) {
            int lvl = net.indcomplex.security.Wanted.level(o);
            if (lvl <= 0) continue;
            CompoundTag c = new CompoundTag();
            c.putString("name", o.getGameProfile().getName()); c.putInt("stars", lvl);
            String nat = null;
            try { nat = Hooks.nationAt.at(o.serverLevel(), o.blockPosition()); } catch (Exception ignored) { }
            String nn = News.nationName(nat);
            c.putString("area", nn != null ? nn + " territory" : "open country");
            c.putBoolean("you", o == p);
            wanted.add(c);
        }
        t.put("wanted", wanted);
        // stock ticker strip
        ListTag ticks = new ListTag();
        StockData sd = StockData.get(sv);
        for (int i = 0; i < StockData.LISTED.length; i++) {
            List<Double> h = sd.hist.get(StockData.LISTED[i]);
            if (h == null || h.size() < 2) continue;
            double now2 = h.get(h.size() - 1), prev = h.get(h.size() - 2);
            ticks.add(StringTag.valueOf(StockData.TICKER[i] + String.format(java.util.Locale.ROOT, " %.2f %+.1f%%", now2, (now2 / prev - 1) * 100)));
        }
        t.put("ticks", ticks);
        return t;
    }
}
