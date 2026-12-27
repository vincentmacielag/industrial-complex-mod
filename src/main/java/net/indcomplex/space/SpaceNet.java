/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * All space packets. Server handlers check nothing for you: each must check distance and membership itself.
 * Client handlers are set by client code and stay no-ops on a dedicated server.
 */
public final class SpaceNet {
    private SpaceNet() {}

    public interface Act { void handle(ServerPlayer p, BlockPos pos, String act, CompoundTag data); }
    public static volatile Act mountHandler = (p, pos, a, d) -> {};            // SITE
    public static volatile BiConsumer<ServerPlayer, ConsoleReq> consoleReqHandler = (p, r) -> {};   // FEED
    public static volatile Act consoleActHandler = (p, pos, a, d) -> {};       // FEED
    public static volatile BiConsumer<ServerPlayer, UUID> replayHandler = (p, id) -> {};            // FEED

    // set by the client
    public static volatile Consumer<CompoundTag> onSites = t -> {}, onFlights = t -> {};            // foundation (SpaceClient)
    public static volatile BiConsumer<BlockPos, CompoundTag> onMount = (p, t) -> {};                // SITE
    public static volatile BiConsumer<BlockPos, CompoundTag> onConsole = (p, t) -> {};              // FEED
    public static volatile Consumer<CompoundTag> onFeed = t -> {};                                  // FEED: a flight's public tag to watch or replay

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String n) { return new CustomPacketPayload.Type<>(Reg.id(n)); }
    private static CompoundTag nn(CompoundTag t) { return t == null ? new CompoundTag() : t; }

    /** {pieces:[{p,id,f,o}], vehicles:[Vehicle public: id,owner,type,name,state,mount,rest,flights,goodLandings]} */
    public record SiteSync(CompoundTag data) implements CustomPacketPayload {
        public static final Type<SiteSync> TYPE = SpaceNet.type("space_sites");
        public static final StreamCodec<FriendlyByteBuf, SiteSync> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new SiteSync(b.readNbt()));
        @Override public Type<SiteSync> type() { return TYPE; }
    }
    /** {flights:[Flight.publicTag()]} */
    public record FlightSync(CompoundTag data) implements CustomPacketPayload {
        public static final Type<FlightSync> TYPE = SpaceNet.type("space_flights");
        public static final StreamCodec<FriendlyByteBuf, FlightSync> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new FlightSync(b.readNbt()));
        @Override public Type<FlightSync> type() { return TYPE; }
    }
    /** Open or refresh the mount screen. */
    public record MountState(BlockPos pos, CompoundTag data) implements CustomPacketPayload {
        public static final Type<MountState> TYPE = SpaceNet.type("space_mount");
        public static final StreamCodec<FriendlyByteBuf, MountState> CODEC = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); b.writeNbt(v.data); }, b -> new MountState(b.readBlockPos(), b.readNbt()));
        @Override public Type<MountState> type() { return TYPE; }
    }
    public record ConsoleState(BlockPos pos, CompoundTag data) implements CustomPacketPayload {
        public static final Type<ConsoleState> TYPE = SpaceNet.type("space_console");
        public static final StreamCodec<FriendlyByteBuf, ConsoleState> CODEC = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); b.writeNbt(v.data); }, b -> new ConsoleState(b.readBlockPos(), b.readNbt()));
        @Override public Type<ConsoleState> type() { return TYPE; }
    }
    public record FeedOpen(CompoundTag data) implements CustomPacketPayload {
        public static final Type<FeedOpen> TYPE = SpaceNet.type("space_feed");
        public static final StreamCodec<FriendlyByteBuf, FeedOpen> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new FeedOpen(b.readNbt()));
        @Override public Type<FeedOpen> type() { return TYPE; }
    }
    public record MountAct(BlockPos pos, String act, CompoundTag data) implements CustomPacketPayload {
        public static final Type<MountAct> TYPE = SpaceNet.type("space_mount_act");
        public static final StreamCodec<FriendlyByteBuf, MountAct> CODEC = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); b.writeUtf(v.act, 32); b.writeNbt(v.data); },
                b -> new MountAct(b.readBlockPos(), b.readUtf(32), b.readNbt()));
        @Override public Type<MountAct> type() { return TYPE; }
    }
    public record ConsoleReq(BlockPos pos, String tab) implements CustomPacketPayload {
        public static final Type<ConsoleReq> TYPE = SpaceNet.type("space_console_req");
        public static final StreamCodec<FriendlyByteBuf, ConsoleReq> CODEC = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); b.writeUtf(v.tab, 32); },
                b -> new ConsoleReq(b.readBlockPos(), b.readUtf(32)));
        @Override public Type<ConsoleReq> type() { return TYPE; }
    }
    /** act for a tab is "tab/act", e.g. "contracts/accept" with data {id}. */
    public record ConsoleAct(BlockPos pos, String act, CompoundTag data) implements CustomPacketPayload {
        public static final Type<ConsoleAct> TYPE = SpaceNet.type("space_console_act");
        public static final StreamCodec<FriendlyByteBuf, ConsoleAct> CODEC = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); b.writeUtf(v.act, 64); b.writeNbt(v.data); },
                b -> new ConsoleAct(b.readBlockPos(), b.readUtf(64), b.readNbt()));
        @Override public Type<ConsoleAct> type() { return TYPE; }
    }
    public record ReplayReq(UUID flight) implements CustomPacketPayload {
        public static final Type<ReplayReq> TYPE = SpaceNet.type("space_replay");
        public static final StreamCodec<FriendlyByteBuf, ReplayReq> CODEC = StreamCodec.of((b, v) -> b.writeUUID(v.flight), b -> new ReplayReq(b.readUUID()));
        @Override public Type<ReplayReq> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(SiteSync.TYPE, SiteSync.CODEC, (p, c) -> onSites.accept(nn(p.data())));
        r.playToClient(FlightSync.TYPE, FlightSync.CODEC, (p, c) -> onFlights.accept(nn(p.data())));
        r.playToClient(MountState.TYPE, MountState.CODEC, (p, c) -> onMount.accept(p.pos(), nn(p.data())));
        r.playToClient(ConsoleState.TYPE, ConsoleState.CODEC, (p, c) -> onConsole.accept(p.pos(), nn(p.data())));
        r.playToClient(FeedOpen.TYPE, FeedOpen.CODEC, (p, c) -> onFeed.accept(nn(p.data())));
        r.playToServer(MountAct.TYPE, MountAct.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s && !theirs(s, p.pos())) mountHandler.handle(s, p.pos(), p.act(), nn(p.data())); });
        r.playToServer(ConsoleReq.TYPE, ConsoleReq.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s && !theirs(s, p.pos())) consoleReqHandler.accept(s, p); });
        r.playToServer(ConsoleAct.TYPE, ConsoleAct.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s && !theirs(s, p.pos())) consoleActHandler.handle(s, p.pos(), p.act(), nn(p.data())); });
        r.playToServer(ReplayReq.TYPE, ReplayReq.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) replayHandler.accept(s, p.flight()); });
    }

    /** An NPC company's equipment takes no orders (a packet can name any block). */
    private static boolean theirs(ServerPlayer p, BlockPos pos) { return p.level().isLoaded(pos) && net.indcomplex.npclaunch.Company.at(p.level(), pos); }

    /** Sends only if this player's client knows the packet. */
    public static void send(ServerPlayer p, CustomPacketPayload m) {
        if (!(p instanceof net.neoforged.neoforge.common.util.FakePlayer) && p.connection.hasChannel(m.type())) PacketDistributor.sendToPlayer(p, m);
    }

    static SiteSync sites(SpaceData d) {
        CompoundTag t = new CompoundTag();
        ListTag pl = new ListTag(), vl = new ListTag();
        for (SiteRec r : d.pieces()) {
            CompoundTag e = new CompoundTag();
            e.putLong("p", r.pos().asLong()); e.putString("id", r.piece()); e.putInt("f", r.facing().get3DDataValue()); e.putString("o", r.owner());
            pl.add(e);
        }
        for (Vehicle v : d.vehicles.values()) {
            CompoundTag e = v.save();
            for (String k : new String[] {"delivered", "upper", "bought", "upperBought", "engineGrades", "extra"}) e.remove(k);
            e.putBoolean("upperOn", v.state == Vehicle.State.READY && Kits.HERON.equals(v.type) && Kits.HERON_UPPER.entrySet().stream().allMatch(need ->
                    v.upperBought.getInt(need.getKey()) + v.upper.stream().map(x -> (CompoundTag) x).filter(c -> c.getString("id").equals(need.getKey()))
                            .mapToInt(c -> Math.max(1, c.getInt("count"))).sum() >= need.getValue()));
            var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null && Kits.HERON.equals(v.type) && net.indcomplex.moon2.Capsules.on(server, v.mountPos, v.owner)) e.putBoolean("capsule", true);
            vl.add(e);
        }
        net.indcomplex.npclaunch.NpcSites.addSites(net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer(), pl, vl);
        t.put("pieces", pl); t.put("vehicles", vl);
        t.put("bent", net.indcomplex.space.site.TowerDamage.marks(d));
        return new SiteSync(t);
    }
    static FlightSync flights(SpaceData d) {
        CompoundTag t = new CompoundTag();
        ListTag l = new ListTag();
        for (Flight f : d.flights.values()) if (f.active()) l.add(f.publicTag());
        net.indcomplex.npclaunch.NpcSites.addFlights(l);
        t.put("flights", l);
        return new FlightSync(t);
    }
    static void syncAll(MinecraftServer s, SpaceData d) {
        SiteSync a = sites(d);
        FlightSync b = flights(d);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) { send(p, a); send(p, b); }
    }
}
