/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.Reg;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Packets of the ship stations: one order from the player, one picture of the ship back. */
public final class ShipOpsNet {
    private ShipOpsNet() {}
    public static final int OPEN = 0, CLOSE = 1, ORDER = 2, STEER = 3, WAY = 4, WAY_DEL = 5, COURSE = 6, TARGET = 7, WARN = 8, ENGAGE = 9, MODE = 10, SHOOT = 11, AIM = 12, FIRE = 13, HIRE = 14, LOAD = 15, BUY = 16, PUTOUT = 17, REPAIR = 18, TAKE = 19,
            DC_SEAL = 20, DC_SUPPRESS = 21, DC_PUMP = 22, DC_REPAIR = 23, DC_AUTO = 24,
            HELI_DOOR = 25, HELI_ROLL = 26, HELI_LAUNCH = 27, HELI_ORDER = 28, HELI_STOW = 29, HELI_FLY = 30, HELI_KIND = 31,
            RHIB_DEPLOY = 32, RHIB_RECOVER = 33, RHIB_LOAD = 34, ABANDON = 35,
            FLEET_ORDER = 36, FLEET_ROE = 37, FLEET_GROUP = 38,
            HELI_CHARTER = 39,
            OP_SUB_DEPTH = 40, OP_ACTIVE_SONAR = 41, OP_SONAR_TARGET = 42,
            OP_TORPEDO = 43, OP_SONOBUOY = 44, HELI_SONOBUOY = 45;

    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("ship_station_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Op(int op, int a, int b, double x, double z, float yaw, float pitch) implements CustomPacketPayload {
        public static final Type<Op> TYPE = new Type<>(Reg.id("ship_station_op"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Op> CODEC = StreamCodec.of((f, o) -> { f.writeByte(o.op); f.writeVarInt(o.a); f.writeVarInt(o.b); f.writeDouble(o.x); f.writeDouble(o.z); f.writeFloat(o.yaw); f.writeFloat(o.pitch); },
                f -> new Op(f.readByte(), f.readVarInt(), f.readVarInt(), f.readDouble(), f.readDouble(), f.readFloat(), f.readFloat()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
        boolean sane() { return Double.isFinite(x) && Double.isFinite(z) && Float.isFinite(yaw) && Float.isFinite(pitch); }
    }
    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.naval.StationScreen.state(p.tag())));
        r.playToServer(Op.TYPE, Op.CODEC, (o, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> {
                if (!o.sane()) return;
                if (sp.getVehicle() instanceof FleetShip f) f.ops.op(sp, o);
                else if (o.op() == HELI_SONOBUOY && sp.getVehicle() instanceof NavalHeli h) h.dropSonobuoy(sp);
            });
        });
    }
}
