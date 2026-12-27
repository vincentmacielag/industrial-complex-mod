/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aircombat;

import net.indcomplex.core.Reg;
import net.indcomplex.vehicles.Fighter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.Consumer;

/** Packets of the air fight: two keys up, the seeker and warning picture and the cannon tracers down. */
public final class AirNet {
    private AirNet() {}
    public static final int FLARES = 0, NEXT = 1, BVR_FIRE = 2;

    public record Key(int what) implements CustomPacketPayload {
        public static final Type<Key> TYPE = new Type<>(Reg.id("jet_key"));
        public static final StreamCodec<FriendlyByteBuf, Key> CODEC = StreamCodec.of((b, v) -> b.writeByte(v.what), b -> new Key(b.readByte()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** target -1 = nothing in the circle; warn as in Threats.level; near = distance of the nearest missile or -1 */
    public record State(int target, int ticks, int need, boolean stealth, Vec3 at, float size, String name, int warn, float near) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("jet_state"));
        public static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.of((b, v) -> {
            b.writeVarInt(v.target + 1); b.writeByte(v.warn); b.writeFloat(v.near);
            if (v.target >= 0) { b.writeVarInt(v.ticks); b.writeVarInt(v.need); b.writeBoolean(v.stealth); b.writeVec3(v.at); b.writeFloat(v.size); b.writeUtf(v.name, 64); }
        }, b -> {
            int t = b.readVarInt() - 1, w = b.readByte(); float n = b.readFloat();
            return t < 0 ? new State(-1, 0, 1, false, Vec3.ZERO, 0, "", w, n) : new State(t, b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readVec3(), b.readFloat(), b.readUtf(64), w, n);
        });
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Shot(int jet, Vec3 from, Vec3 to, boolean hit) implements CustomPacketPayload {
        public static final Type<Shot> TYPE = new Type<>(Reg.id("jet_shot"));
        public static final StreamCodec<FriendlyByteBuf, Shot> CODEC = StreamCodec.of((b, v) -> { b.writeVarInt(v.jet); b.writeVec3(v.from); b.writeVec3(v.to); b.writeBoolean(v.hit); },
                b -> new Shot(b.readVarInt(), b.readVec3(), b.readVec3(), b.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** set by the client */
    public static Consumer<State> onState = s -> {};
    public static Consumer<Shot> onShot = s -> {};

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToServer(Key.TYPE, Key.CODEC, (k, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player().getVehicle() instanceof Fighter f && f.getControllingPassenger() == ctx.player()) {
                if (k.what == FLARES) f.dropFlares();
                else if (k.what == NEXT) f.lock.next();
                else if (k.what == BVR_FIRE && ctx.player() instanceof net.minecraft.server.level.ServerPlayer sp) {
                    net.indcomplex.aegis.AirStandoff.fireFromJet(sp.server.overworld(), sp, 0);
                }
            }
        }));
        r.playToClient(State.TYPE, State.CODEC, (s, ctx) -> ctx.enqueueWork(() -> onState.accept(s)));
        r.playToClient(Shot.TYPE, Shot.CODEC, (s, ctx) -> ctx.enqueueWork(() -> onShot.accept(s)));
    }
}
