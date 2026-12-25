/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.doors;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class DoorNet {
    private DoorNet() {}

    /** Server to clients: a door starts to move; 0 = closed, 1 = open. */
    public record Anim(BlockPos origin, int facing, int w, int h, float from, float to, int ticks) implements CustomPacketPayload {
        public static final Type<Anim> TYPE = new Type<>(Reg.id("door_anim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Anim> CODEC = StreamCodec.of(
                (b, a) -> { b.writeBlockPos(a.origin); b.writeVarInt(a.facing); b.writeVarInt(a.w); b.writeVarInt(a.h); b.writeFloat(a.from); b.writeFloat(a.to); b.writeVarInt(a.ticks); },
                b -> new Anim(b.readBlockPos(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readFloat(), b.readFloat(), b.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** Server to client: show the keypad. set = the owner choosing a code. */
    public record Keypad(BlockPos pos, boolean set, String code) implements CustomPacketPayload {
        public static final Type<Keypad> TYPE = new Type<>(Reg.id("door_keypad"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Keypad> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Keypad::pos,
                ByteBufCodecs.BOOL, Keypad::set, ByteBufCodecs.STRING_UTF8, Keypad::code, Keypad::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** Client to server: a code typed in. */
    public record Code(BlockPos pos, boolean set, String code) implements CustomPacketPayload {
        public static final Type<Code> TYPE = new Type<>(Reg.id("door_code"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Code> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Code::pos,
                ByteBufCodecs.BOOL, Code::set, ByteBufCodecs.stringUtf8(8), Code::code, Code::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** Client to server: remote pressed in a vehicle seat (where the use key otherwise belongs to the vehicle). */
    public record Remote() implements CustomPacketPayload {
        public static final Type<Remote> TYPE = new Type<>(Reg.id("door_remote"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Remote> CODEC = StreamCodec.unit(new Remote());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Set by the client. */
    public static volatile Consumer<Anim> clientAnim = a -> {};
    public static volatile Consumer<Keypad> clientKeypad = k -> {};

    private static final Map<UUID, long[]> TRIES = new HashMap<>();   // {wrong in a row, locked until}

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();   // old clients get VersionGate's own message, not NeoForge's list
        r.playToClient(Anim.TYPE, Anim.CODEC, (m, c) -> c.enqueueWork(() -> clientAnim.accept(m)));
        r.playToClient(Keypad.TYPE, Keypad.CODEC, (m, c) -> c.enqueueWork(() -> clientKeypad.accept(m)));
        r.playToServer(Code.TYPE, Code.CODEC, (m, c) -> c.enqueueWork(() -> { if (c.player() instanceof ServerPlayer p) code(p, m); }));
        r.playToServer(Remote.TYPE, Remote.CODEC, (m, c) -> c.enqueueWork(() -> {
            if (c.player() instanceof ServerPlayer p && (p.getMainHandItem().is(GarageDoors.REMOTE.get()) || p.getOffhandItem().is(GarageDoors.REMOTE.get()))) DoorControl.remote(p);
        }));
    }

    private static void code(ServerPlayer p, Code m) {
        var lv = p.serverLevel();
        if (p.distanceToSqr(m.pos().getX() + 0.5, m.pos().getY() + 0.5, m.pos().getZ() + 0.5) > 64 || !lv.isLoaded(m.pos())
                || !(lv.getBlockState(m.pos()).getBlock() instanceof DoorKeypadBlock) || !m.code().matches("[0-9]{3,8}")) return;
        Door d = DoorControl.near(lv, m.pos());
        if (d == null) return;
        DoorData data = DoorData.get(lv);
        if (m.set()) {
            if (!DoorControl.mayUse(p, d)) return;
            data.codes.put(m.pos().asLong(), new DoorData.Code(m.code(), p.getUUID()));
            data.setDirty();
            p.displayClientMessage(Component.literal("Door code set. Sneak + right-click the keypad to change it."), true);
            return;
        }
        long[] t = TRIES.computeIfAbsent(p.getUUID(), u -> new long[2]);
        long now = lv.getGameTime();
        if (now < t[1]) { p.displayClientMessage(Component.literal("Keypad locked for a moment."), true); return; }
        DoorData.Code c = data.codes.get(m.pos().asLong());
        if (c == null || !c.code().equals(m.code()) || !DoorControl.mayUse(lv, d, c.by(), false)) {
            if (++t[0] >= 5) { t[0] = 0; t[1] = now + 600; }
            p.displayClientMessage(Component.literal("Wrong code."), true);
            return;
        }
        t[0] = 0;
        Component why = DoorControl.toggle(lv, d);
        p.displayClientMessage(why != null ? why : Component.literal("Code accepted."), true);
    }
}
