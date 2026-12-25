/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fortify;

import io.netty.buffer.ByteBuf;
import net.indcomplex.core.Reg;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The ammo screen: server says "open it for entity id", the client sends button presses back. */
public final class FortifyNet {
    private FortifyNet() {}
    public static final int LOAD = 0, MAN = 1, AUTO = 2, PICK_UP = 3;

    public record Open(int entity) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(Reg.id("emplace_open"));
        public static final StreamCodec<ByteBuf, Open> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Open::entity, Open::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Action(int entity, int action) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(Reg.id("emplace_action"));
        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Action::entity, ByteBufCodecs.VAR_INT, Action::action, Action::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Open.TYPE, Open.CODEC, (p, c) -> net.indcomplex.client.fortify.FortifyClient.open(p.entity()));
        r.playToServer(Action.TYPE, Action.CODEC, (p, c) -> c.enqueueWork(() -> {
            if (!(c.player() instanceof ServerPlayer sp) || !(sp.level().getEntity(p.entity()) instanceof Emplaced g)) return;
            if (sp.distanceToSqr(g) > 64 || !g.mayUse(sp)) return;
            switch (p.action()) {
                case LOAD -> g.loadFrom(sp);
                case MAN -> g.man(sp);
                case AUTO -> g.toggleAuto();
                case PICK_UP -> g.pickUp(sp);
                default -> {}
            }
        }));
    }
}
