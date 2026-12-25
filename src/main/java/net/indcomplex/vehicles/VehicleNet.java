package net.indcomplex.vehicles;

import net.indcomplex.core.Reg;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client -> server: held control bits + throttle of the vehicle the player is riding. */
public final class VehicleNet {
    private VehicleNet() {}

    public record Input(int flags, float throttle) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(Reg.id("vehicle_input"));
        public static final StreamCodec<FriendlyByteBuf, Input> CODEC =
                StreamCodec.of((buf, v) -> { buf.writeByte(v.flags); buf.writeFloat(v.throttle); }, buf -> new Input(buf.readByte() & 255, buf.readFloat()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        e.registrar("1").playToServer(Input.TYPE, Input.CODEC, VehicleNet::handle);
    }

    private static void handle(Input a, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && p.getVehicle() instanceof VehicleBase v) v.applyInput(p, a.flags(), a.throttle());
        });
    }
}
