/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metrology;

import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.function.Consumer;

public final class MetroNet {
    private MetroNet() {}

    public record Act(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("metrology_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = ByteBufCodecs.COMPOUND_TAG.map(Act::new, Act::tag).cast();
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record View(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(Reg.id("metrology_view"));
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = ByteBufCodecs.COMPOUND_TAG.map(View::new, View::tag).cast();
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static Consumer<CompoundTag> client = t -> {};

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.tag()); });
        r.playToClient(View.TYPE, View.CODEC, (p, ctx) -> client.accept(p.tag()));
    }

    private static final Map<UUID, Setup> OPEN = new HashMap<>();

    static void open(ServerPlayer p, ProductionMachineBlockEntity be) {
        boolean lathe = net.indcomplex.machine.brand.Specs.family(be.machineType()) == net.indcomplex.machine.brand.Specs.Family.LATHE;
        Setup s = new Setup(be.getBlockPos(), be.jobId(), lathe, p.getRandom().nextLong());
        OPEN.put(p.getUUID(), s);
        be.holdForSetup();
        send(p, s);
    }

    private static void send(ServerPlayer p, Setup s) {
        CompoundTag t = new CompoundTag();
        t.putString("op", "setup");
        t.putBoolean("lathe", s.lathe);
        t.putInt("x", s.x);
        t.putInt("y", s.y);
        t.putBoolean("ok", s.within());
        PacketDistributor.sendToPlayer(p, new View(t));
    }

    private static void handle(ServerPlayer p, CompoundTag t) {
        Setup s = OPEN.get(p.getUUID());
        if (s == null) return;
        String op = t.getString("op");
        if (op.equals("close")) { OPEN.remove(p.getUUID()); return; }
        // the machine still there, close by, on the same job
        if (!Lanes.on("tools") || !p.serverLevel().isLoaded(s.pos) || !(p.serverLevel().getBlockEntity(s.pos) instanceof ProductionMachineBlockEntity be)
                || p.distanceToSqr(s.pos.getCenter()) > 64 || !be.jobId().equals(s.job)) {
            OPEN.remove(p.getUUID());
            CompoundTag v = new CompoundTag();
            v.putString("op", "gone");
            PacketDistributor.sendToPlayer(p, new View(v));
            return;
        }
        be.holdForSetup();   // nobody indicates a turning spindle: it waits while the screen is open
        if (op.equals("adjust")) { s.adjust(t.getInt("jaw"), t.getInt("step")); send(p, s); }
        else if (op.equals("lock") && s.within() && Metrology.carries(p, Metrology.INDICATOR.get()) && Metrology.carries(p, Metrology.BASE.get())) {
            be.setIndicated(2);
            OPEN.remove(p.getUUID());
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.2f);
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("Indicated. It holds until the job changes or the machine moves."), true);
            CompoundTag v = new CompoundTag();
            v.putString("op", "gone");
            PacketDistributor.sendToPlayer(p, new View(v));
        }
    }
}
