/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.function.Consumer;

public final class MapNet {
    private MapNet() {}

    /** Set by the client at setup (keeps client classes out of this class). */
    public static volatile Consumer<CompoundTag> clientState = t -> {};

    public record Ask(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(Reg.id("map_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Ask::tag, Ask::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Show(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(Reg.id("map_show"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Show> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Show::tag, Show::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** What each player was last sent (layer id -> hash), so unchanged layers travel as one short line. */
    private static final Map<UUID, Map<String, Integer>> SENT = new HashMap<>();
    /** When each player was last answered, and last pressed a button (milliseconds; game ticks stand still while paused). */
    private static final Map<UUID, Long> LAST = new HashMap<>(), PRESSED = new HashMap<>();
    private static final Set<String> OLD = Set.of(MapLayers.PLAYERS, MapLayers.HIDEOUTS, MapLayers.SHIPYARDS);

    static void init(net.neoforged.bus.api.IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            PayloadRegistrar r = e.registrar("1");
            r.playToClient(Show.TYPE, Show.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientState.accept(p.tag())));
            r.playToServer(Ask.TYPE, Ask.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> ask(sp, p.tag())); });
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { SENT.remove(e.getEntity().getUUID()); LAST.remove(e.getEntity().getUUID()); PRESSED.remove(e.getEntity().getUUID()); });
    }

    private static void ask(ServerPlayer p, CompoundTag t) {
        long now = System.currentTimeMillis();
        if (t.contains("press")) {
            if (tooSoon(PRESSED, p.getUUID(), now, 500)) return;
            press(p, t.getString("press"), t.getString("id"));
            return;
        }
        boolean fresh = t.getBoolean("fresh");
        if (fresh) SENT.remove(p.getUUID());   // before the limit: a dropped fresh ask still gets everything with the next one
        if (tooSoon(LAST, p.getUUID(), now, fresh ? 250 : 750)) return;
        Set<String> flip = new HashSet<>();
        ListTag f = t.getList("flip", Tag.TAG_STRING);
        for (int i = 0; i < f.size() && i < 64; i++) flip.add(f.getString(i));
        CompoundTag out = snapshot(p, flip, SENT.computeIfAbsent(p.getUUID(), k -> new HashMap<>()));
        MapRoads.write(p.server, t.getInt("rv"), out);   // maptrue: what is built
        PacketDistributor.sendToPlayer(p, new Show(out));
    }

    private static boolean tooSoon(Map<UUID, Long> when, UUID who, long now, long gap) {
        Long last = when.get(who);
        if (last != null && now - last >= 0 && now - last < gap) return true;
        when.put(who, now);
        return false;
    }

    /** The whole answer: every layer with something behind it, marks only for those switched on and changed. */
    static CompoundTag snapshot(ServerPlayer p, Set<String> flip, Map<String, Integer> sent) {
        CompoundTag out = new CompoundTag();
        ListTag layers = new ListTag();
        boolean off = !Lanes.on("map");
        for (MapLayers.Layer l : MapLayers.layers()) {
            if (off && !OLD.contains(l.id()) || !MapLayers.fed(l.id())) continue;
            CompoundTag c = header(l);
            if (l.onByDefault() ^ flip.contains(l.id())) {
                ListTag marks = write(MapLayers.marks(p, l.id()));
                if (off) for (int i = 0; i < marks.size(); i++) marks.getCompound(i).remove("b");   // no new buttons when off
                int hash = marks.toString().hashCode();
                Integer before = sent.put(l.id(), hash);
                if (before != null && before == hash) c.putBoolean("same", true); else c.put("m", marks);
            } else sent.remove(l.id());
            layers.add(c);
        }
        out.put("layers", layers);
        return out;
    }

    static CompoundTag header(MapLayers.Layer l) {
        CompoundTag c = new CompoundTag();
        c.putString("id", l.id()); c.putString("n", l.name()); c.putString("ic", l.icon().name()); c.putInt("c", l.color()); c.putBoolean("on", l.onByDefault());
        return c;
    }
    static ListTag write(List<MapLayers.Mark> marks) {
        ListTag out = new ListTag();
        for (MapLayers.Mark m : marks) {
            CompoundTag c = new CompoundTag();
            c.putString("id", m.id); c.putString("n", m.name); c.putInt("x", m.x); c.putInt("z", m.z);
            if (m.icon != null) c.putString("ic", m.icon.name());
            if (m.color != 0) c.putInt("c", m.color);
            if (!m.text.isEmpty()) c.putString("t", m.text);
            if (m.route != null) c.putIntArray("r", m.route);
            if (m.width > 0 && m.depth > 0) { c.putInt("w", m.width); c.putInt("d", m.depth); }
            if (!m.button.isEmpty() && m.press != null) c.putString("b", m.button);
            out.add(c);
        }
        return out;
    }

    private static void press(ServerPlayer p, String layer, String id) {
        if (!Lanes.on("map")) return;
        String said = "That is no longer there.";
        for (MapLayers.Mark m : MapLayers.marks(p, layer)) {
            if (!m.id.equals(id) || m.press == null) continue;
            try { said = m.press.apply(p); }
            catch (Throwable ex) { net.indcomplex.IndComplex.LOG.error("map button {} {}", layer, id, ex); said = "That did not work."; }
            break;
        }
        CompoundTag t = new CompoundTag();
        t.putString("said", said == null ? "" : said);
        PacketDistributor.sendToPlayer(p, new Show(t));
    }
}
