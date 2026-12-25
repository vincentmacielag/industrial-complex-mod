/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.indcomplex.core.Reg;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Two tiny payloads: server tells the client to open the task screen, client sends back the chosen action. */
public final class AutomationNet {
    private AutomationNet() {}

    public record OpenTask(CompoundTag data) implements CustomPacketPayload {
        public static final Type<OpenTask> TYPE = new Type<>(Reg.id("open_task"));
        public static final StreamCodec<FriendlyByteBuf, OpenTask> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new OpenTask(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SetTask(int entityId, int action) implements CustomPacketPayload {
        public static final Type<SetTask> TYPE = new Type<>(Reg.id("set_task"));
        public static final StreamCodec<FriendlyByteBuf, SetTask> CODEC = StreamCodec.of(
                (b, v) -> { b.writeVarInt(v.entityId); b.writeVarInt(v.action); }, b -> new SetTask(b.readVarInt(), b.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(OpenTask.TYPE, OpenTask.CODEC, (p, ctx) -> net.indcomplex.client.automation.ClientBridge.open(p.data()));
        r.playToServer(SetTask.TYPE, SetTask.CODEC, (p, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            Entity en = sp.level().getEntity(p.entityId());
            if (en instanceof AutomatonEntity a && a.distanceTo(sp) < 40 && a.mayControl(sp)) {
                if (p.action() == 6) sp.displayClientMessage(net.minecraft.network.chat.Component.literal(net.indcomplex.shop.Crew.on() ? net.indcomplex.shop.AutoAssign.toggle(sp, a) : net.indcomplex.shop.AutoAssign.run(sp, a)), false);
                else if (p.action() == 10 || p.action() == 11) sp.displayClientMessage(net.minecraft.network.chat.Component.literal(net.indcomplex.shop.AutoAssign.all(sp, p.action() == 10 ? "allauto" : "alloff")), false);
                else a.applyAction(p.action());
                openScreen(sp, a);
            }
        });
    }

    public static void openScreen(ServerPlayer p, AutomatonEntity a) {
        PacketDistributor.sendToPlayer(p, new OpenTask(a.screenData()));
    }
}
