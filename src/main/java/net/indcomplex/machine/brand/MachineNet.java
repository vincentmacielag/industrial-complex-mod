/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine.brand;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.machine.MachineType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;

public final class MachineNet {
    private MachineNet() {}

    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(net.indcomplex.core.Reg.id("machine_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, CompoundTag args) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(net.indcomplex.core.Reg.id("machine_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.COMPOUND_TAG, Act::args, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        net.indcomplex.IndComplex.LOG.info("machine payloads registered: machine_state (to client), machine_act (to server)");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.machine.store.StoreClient.state(p.tag())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.args()));
        });
    }

    /** Opens the catalog on the player's screen (Tablet app, or a dealer NPC through Hooks.services). */
    public static void open(ServerPlayer p) { send(p, "", true, true); }

    static void send(ServerPlayer p, String msg, boolean ok, boolean open) {
        CompoundTag t = new CompoundTag();
        t.putLong("bal", Bank.balance(p));
        t.putString("msg", msg);
        t.putBoolean("ok", ok);
        t.putBoolean("open", open);
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    static void act(ServerPlayer p, String action, CompoundTag a) {
        switch (action) {
            case "sync" -> send(p, "", true, false);
            case "buy" -> buy(p, a.getString("machine"), a.getString("brand"));
            default -> { }
        }
    }

    private static void buy(ServerPlayer p, String machine, String brand) {
        MachineType t = null;
        for (MachineType m : Specs.catalog()) if (m.id.equals(machine)) t = m;
        if (t == null || !net.indcomplex.machine.Machines.MACHINE_ITEMS.containsKey(t)) { send(p, "Unknown machine.", false, false); return; }
        Brand b = Brand.of(brand);
        if (Hooks.isWanted.is(p)) { send(p, "Wanted: the dealer refuses to deal with you.", false, false); return; }
        long total = Brands.price(t, b);
        if (!Bank.charge(p, total, "Bought " + Brands.name(t, b).getString())) { send(p, "Not enough money: need " + Money.fmt(total) + ".", false, false); return; }
        ItemStack s = net.indcomplex.machine.ListPaid.stamp(Brands.stack(t, b));
        Hooks.deliver.deliver(p, List.of(s), "Hartmann Machine Tools");
        Bank.cash(p);
        send(p, "Bought " + Brands.name(t, b).getString() + " for " + Money.fmt(total) + ". It is in your inventory.", true, false);
    }
}
