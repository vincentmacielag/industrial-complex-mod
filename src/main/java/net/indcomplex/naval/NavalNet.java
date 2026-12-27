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
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client -> server ship actions: fire the mounted gun, sound the horn. */
public final class NavalNet {
    private NavalNet() {}
    public static final int FIRE = 1, HORN = 2, MISSILE = 3;

    public record ShipAction(int action) implements CustomPacketPayload {
        public static final Type<ShipAction> TYPE = new Type<>(Reg.id("ship_action"));
        public static final StreamCodec<FriendlyByteBuf, ShipAction> CODEC =
                StreamCodec.of((buf, v) -> buf.writeByte(v.action), buf -> new ShipAction(buf.readByte()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client -> server naval helicopter vertical input and fire trigger. */
    public record HeliInput(float up, boolean fire) implements CustomPacketPayload {
        public static final Type<HeliInput> TYPE = new Type<>(Reg.id("naval_heli_in"));
        public static final StreamCodec<FriendlyByteBuf, HeliInput> CODEC =
                StreamCodec.of((buf, v) -> { buf.writeFloat(v.up); buf.writeBoolean(v.fire); }, buf -> new HeliInput(buf.readFloat(), buf.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToServer(ShipAction.TYPE, ShipAction.CODEC, NavalNet::handle);
        r.optional().playToServer(HeliInput.TYPE, HeliInput.CODEC, NavalNet::handleHeli);
    }

    private static void handleHeli(HeliInput in, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p) || !(p.getVehicle() instanceof NavalHeli h)) return;
            if (!Float.isFinite(in.up)) return;
            h.setPilotInput(in.up);
            if (in.fire) h.firePlayer(p);
        });
    }

    private static void handle(ShipAction a, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p) || !(p.getVehicle() instanceof ShipBase ship)) return;
            if (a.action() != HORN && !NavyRules.allowed(ship, p)) return;
            if (a.action() == FIRE && ship instanceof PatrolBoat pb) pb.fire(p);
            else if (a.action() == FIRE && ship instanceof RhibEntity rhib) rhib.fire(p);
            else if (a.action() == FIRE && ship instanceof WarShip ws) ws.fireDeckGun(p);
            else if (a.action() == MISSILE && ship instanceof WarShip ws) ShipMissiles.key(ws, p);
            else if (a.action() == HORN) ship.horn(p);
        });
    }
}
