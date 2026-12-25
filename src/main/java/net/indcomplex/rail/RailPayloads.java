/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.core.Reg;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server -> client: line centre lines (so the client can draw rails and place trains) and build progress. */
public final class RailPayloads {
    private RailPayloads() {}

    public record LineSync(int id, int builtTo, float[] x, float[] y, float[] z, byte[] kinds) implements CustomPacketPayload {
        public static final Type<LineSync> TYPE = new Type<>(Reg.id("rail_line"));
        public static final StreamCodec<FriendlyByteBuf, LineSync> CODEC = StreamCodec.of((b, v) -> {
            b.writeVarInt(v.id); b.writeVarInt(v.builtTo); b.writeVarInt(v.x.length);
            for (int i = 0; i < v.x.length; i++) { b.writeFloat(v.x[i]); b.writeFloat(v.y[i]); b.writeFloat(v.z[i]); b.writeByte(v.kinds[i]); }
        }, b -> {
            int id = b.readVarInt(), bt = b.readVarInt(), n = b.readVarInt();
            float[] x = new float[n], y = new float[n], z = new float[n]; byte[] t = new byte[n];
            for (int i = 0; i < n; i++) { x[i] = b.readFloat(); y[i] = b.readFloat(); z[i] = b.readFloat(); t[i] = b.readByte(); }
            return new LineSync(id, bt, x, y, z, t);
        });
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Progress(int id, int builtTo) implements CustomPacketPayload {
        public static final Type<Progress> TYPE = new Type<>(Reg.id("rail_progress"));
        public static final StreamCodec<FriendlyByteBuf, Progress> CODEC = StreamCodec.of((b, v) -> { b.writeVarInt(v.id); b.writeVarInt(v.builtTo); }, b -> new Progress(b.readVarInt(), b.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToClient(LineSync.TYPE, LineSync.CODEC, RailPayloads::onLine);
        r.playToClient(Progress.TYPE, Progress.CODEC, RailPayloads::onProgress);
    }

    private static void onLine(LineSync m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { RailSide.LINES.put(m.id(), new Track(m.x(), m.y(), m.z(), m.kinds())); RailSide.BUILT.put(m.id(), m.builtTo()); RailSide.version++; });
    }
    private static void onProgress(Progress m, IPayloadContext ctx) { ctx.enqueueWork(() -> RailSide.BUILT.put(m.id(), m.builtTo())); }
}
