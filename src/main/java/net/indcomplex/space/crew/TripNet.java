/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.crew;

import net.indcomplex.core.Reg;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.BiConsumer;

public final class TripNet {
    private TripNet() {}

    public static volatile BiConsumer<BlockPos, CompoundTag> onShow = (p, t) -> {};

    /** {title, lines:[..], acts:[..], labels:[..]} */
    public record Show(BlockPos pos, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(Reg.id("moontrip_show"));
        public static final StreamCodec<FriendlyByteBuf, Show> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.pos); b.writeNbt(v.data); }, b -> new Show(b.readBlockPos(), b.readNbt()));
        @Override public Type<Show> type() { return TYPE; }
    }

    public record Act(BlockPos pos, String act) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("moontrip_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.pos); b.writeUtf(v.act, 32); }, b -> new Act(b.readBlockPos(), b.readUtf(32)));
        @Override public Type<Act> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Show.TYPE, Show.CODEC, (p, c) -> onShow.accept(p.pos(), p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Act.TYPE, Act.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) act(s, p.pos(), p.act()); });
    }

    private static boolean near(ServerPlayer p, BlockPos pos) {
        return p.isAlive() && p.distanceToSqr(pos.getCenter()) <= 64 && p.level().isLoaded(pos) && p.level().getBlockState(pos).getBlock() instanceof TripBlock;
    }

    static void act(ServerPlayer p, BlockPos pos, String act) {
        if (!near(p, pos)) return;
        BlockState s = p.level().getBlockState(pos);
        if (s.is(CrewInit.GANTRY.get())) {
            if (MoonTravel.where(p) == MoonTravel.Where.EARTH) {
                String said = !act.startsWith("station_") ? Trip.gantry(p, pos, act)
                        : !Trip.on() || !Trip.may(p, pos).isEmpty() ? Trip.may(p, pos)
                        : net.indcomplex.moon2.Station.act(p, pos, net.indcomplex.space.OwnerKey.of(p.server.overworld(), pos), act);
                net.indcomplex.space.SpaceData.get(p.server).changed();   // the capsule on the pad is drawn from this
                if (!act.equals("hold") || !said.isEmpty()) show(p, pos, said);   // the hold is its own screen
            }
        } else if (MoonTravel.where(p) != MoonTravel.Where.EARTH) {
            if (act.equals("home")) Trip.returnHome(p, "Heat shield, parachutes, and you are down beside the pad.");
            else if (act.equals("hold")) {
                TripData.Away a = TripData.get(p.server).away.get(p.getUUID());
                if (a != null && a.guest) show(p, pos, Trip.GUEST);
                else if (a != null && a.ship != null) Trip.openHold(p, a.gantry);
            }
            else if (act.equals("moon")) show(p, pos, Trip.depart(p));
        }
    }

    private static void line(ListTag l, String s) { l.add(StringTag.valueOf(s)); }

    /** What the screen says; also what the server self-check reads. */
    static CompoundTag state(ServerPlayer p, BlockPos pos, String msg) {
        CompoundTag t = new CompoundTag();
        ListTag lines = new ListTag(), acts = new ListTag(), labels = new ListTag();
        if (!msg.isEmpty()) line(lines, msg);
        TripData d = TripData.get(p.server);
        BlockState s = p.level().getBlockState(pos);
        if (s.is(CrewInit.GANTRY.get())) {
            t.putString("title", "Crew Gantry");
            String no = !Trip.on() ? "Crewed flights are switched off on this server." : Trip.may(p, pos);
            if (!no.isEmpty()) line(lines, no);
            else if (Trip.argosy(p.server, pos) != null) {
                TripData.Gantry g = d.gantry(pos);
                line(lines, Trip.fitted(g) ? "Argosy crew cabin fitted. Seats taken: " + g.seats.size() + " of " + Trip.ARGOSY_SEATS + "."
                        : "Argosy crew cabin: " + g.deck.size() + " of " + Trip.ARGOSY_CAPSULES + " Crew Capsules fitted.");
                line(lines, "The ship lands on the Moon itself: no Moon Lander. " + Trip.holdLine(g));
                line(lines, "Moon propellant: liquid oxygen " + g.oxygen + " of " + Trip.oxygenNeed(p.server, p.getUUID()) * Trip.ARGOSY_FUEL
                        + ", liquid methane " + g.methane + " of " + Trip.methaneNeed(p.server, p.getUUID()) * Trip.ARGOSY_FUEL + ".");
                line(lines, "To fly: take a seat here, then launch the stack from the Launch Mount as usual.");
                String[][] b = {{"fit_deck", "Fit crew cabin"}, {"board", g.seats.contains(p.getUUID()) ? "Leave seat" : "Board"},
                        {"fuel", "Load propellant"}, {"hold", "Cargo hold"}, {"unfit", "Take everything back"}};
                for (String[] x : b) { line(acts, x[0]); line(labels, x[1]); }
                if (net.indcomplex.moon2.Moon2.on() && net.indcomplex.moon2.Station.loaded(p.server, pos)) { line(acts, "station_back"); line(labels, "Take station module back"); }
            } else {
                TripData.Gantry g = d.gantry(pos);
                line(lines, g.capsule.isEmpty() ? "No Crew Capsule fitted." : "Crew Capsule fitted. Seats taken: " + g.seats.size() + " of " + Trip.SEATS + ".");
                line(lines, g.lander.isEmpty() ? "No Moon Lander fitted (only needed for the Moon)." : "Moon Lander fitted.");
                line(lines, "Moon propellant: liquid oxygen " + g.oxygen + " of " + Trip.oxygenNeed(p.server, p.getUUID()) + ", liquid methane " + g.methane + " of " + Trip.methaneNeed(p.server, p.getUUID()) + " (there and back).");
                line(lines, "To fly: take a seat here, then launch a Heron from the Launch Mount as usual.");
                String[][] b = {{"fit_capsule", "Fit capsule"}, {"board", g.seats.contains(p.getUUID()) ? "Leave seat" : "Board"},
                        {"fit_lander", "Fit Moon Lander"}, {"fuel", "Load propellant"}, {"unfit", "Take everything back"}};
                for (String[] x : b) { line(acts, x[0]); line(labels, x[1]); }
                if (net.indcomplex.moon2.Moon2.on()) {
                    line(lines, net.indcomplex.moon2.Station.status(p.server, pos, net.indcomplex.space.OwnerKey.of(p.server.overworld(), pos)));
                    boolean loaded = net.indcomplex.moon2.Station.loaded(p.server, pos);
                    line(acts, loaded ? "station_back" : "station_load");
                    line(labels, loaded ? "Take station module back" : "Load station module");
                }
            }
        } else {
            TripData.Away a = d.away.get(p.getUUID());
            boolean orbit = MoonTravel.where(p) == MoonTravel.Where.ORBIT;
            boolean argosy = a != null && a.ship != null;
            t.putString("title", orbit ? (argosy ? "Argosy cabin panel" : "Capsule panel") : argosy ? "Argosy hatch" : "Moon Lander");
            line(lines, orbit ? "Coming home is free: " + (argosy ? "the crew cabin" : "the capsule") + " brings you down beside the pad." : "Your return propellant is aboard.");
            if (argosy) line(lines, "When the last of the crew goes home, the Argosy comes back to its tower.");
            boolean guest = a != null && a.guest;
            if (guest) line(lines, Trip.GUEST);
            if (argosy && !guest && !orbit && d.gantries.containsKey(a.gantry)) {
                line(lines, Trip.holdLine(d.gantries.get(a.gantry)));
                line(acts, "hold"); line(labels, "Cargo hold");
            }
            if (orbit && a != null && !guest && a.phase == TripData.Phase.ORBIT) { line(acts, "moon"); line(labels, "Fly to the Moon"); }
            line(acts, "home"); line(labels, "Return home");
        }
        t.put("lines", lines); t.put("acts", acts); t.put("labels", labels);
        return t;
    }

    static void show(ServerPlayer p, BlockPos pos, String msg) {
        if (!(p instanceof net.neoforged.neoforge.common.util.FakePlayer) && p.connection.hasChannel(Show.TYPE)) PacketDistributor.sendToPlayer(p, new Show(pos, state(p, pos, msg)));
    }
}
