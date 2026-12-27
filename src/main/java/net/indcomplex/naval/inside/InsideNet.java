/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import net.indcomplex.core.Reg;
import net.indcomplex.naval.FleetShip;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The packets of the ship rooms: lying on a bed (S2C) and clicking an interior door/station/hatch (C2S). */
public final class InsideNet {
    private InsideNet() {}
    record Lie(int ship, float x, float y, float z, boolean down) implements CustomPacketPayload {
        static final Type<Lie> TYPE = new Type<>(Reg.id("ship_bed"));
        static final StreamCodec<FriendlyByteBuf, Lie> CODEC = StreamCodec.of((b, v) -> { b.writeVarInt(v.ship); b.writeFloat(v.x); b.writeFloat(v.y); b.writeFloat(v.z); b.writeBoolean(v.down); },
                b -> new Lie(b.readVarInt(), b.readFloat(), b.readFloat(), b.readFloat(), b.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** Direct C2S click on a ship's door, hatch, station, roller door, or VLS cell — bypasses fragile ShipPart raycasts and world blocks behind walls. */
    public record Click(int ship) implements CustomPacketPayload {
        public static final Type<Click> TYPE = new Type<>(Reg.id("ship_click"));
        public static final StreamCodec<FriendlyByteBuf, Click> CODEC = StreamCodec.of(
                (b, v) -> b.writeVarInt(v.ship),
                b -> new Click(b.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToClient(Lie.TYPE, Lie.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player().level().getEntity(m.ship) instanceof net.indcomplex.naval.ShipBase s) || s.inside() == null) return;
            if (!m.down) s.inside().stations.rise(ctx.player());
            else s.inside().stations.hold(ctx.player(), new Vec3(m.x, m.y, m.z), net.indcomplex.naval.DeckPhysics.local(s, ctx.player().position()));
        }));
        r.playToServer(Click.TYPE, Click.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof net.minecraft.server.level.ServerPlayer sp)) return;
            if (!(sp.level().getEntity(m.ship) instanceof net.indcomplex.naval.ShipBase s) || s.inside() == null || s.isRemoved() || s.sinking()) return;
            double maxD = s.insideLength() * 0.5 + 14.0;
            if (sp.distanceToSqr(s) > maxD * maxD) return;
            s.interact(sp, net.minecraft.world.InteractionHand.MAIN_HAND);
        }));
    }
}
