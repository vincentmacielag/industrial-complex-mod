/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;

public final class DefNet {
    private DefNet() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> mkType(String id) { return new CustomPacketPayload.Type<>(Reg.id(id)); }
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<String>> STRINGS = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());

    public record Kick(float pitch, float yaw) implements CustomPacketPayload {
        public static final Type<Kick> TYPE = mkType("gun_kick");
        public static final StreamCodec<RegistryFriendlyByteBuf, Kick> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Kick::pitch, ByteBufCodecs.FLOAT, Kick::yaw, Kick::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Reload() implements CustomPacketPayload {
        public static final Type<Reload> TYPE = mkType("gun_reload");
        public static final StreamCodec<RegistryFriendlyByteBuf, Reload> CODEC = StreamCodec.unit(new Reload());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record HoldFire() implements CustomPacketPayload {
        public static final Type<HoldFire> TYPE = mkType("gun_hold");
        public static final StreamCodec<RegistryFriendlyByteBuf, HoldFire> CODEC = StreamCodec.unit(new HoldFire());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record LauncherCmd(BlockPos pos, int x, int z, boolean fire) implements CustomPacketPayload {
        public static final Type<LauncherCmd> TYPE = mkType("launcher_cmd");
        public static final StreamCodec<RegistryFriendlyByteBuf, LauncherCmd> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, LauncherCmd::pos,
                ByteBufCodecs.INT, LauncherCmd::x, ByteBufCodecs.INT, LauncherCmd::z, ByteBufCodecs.BOOL, LauncherCmd::fire, LauncherCmd::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** action 0 = start countdown, 1 = abort */
    public record PadCmd(BlockPos pos, int action) implements CustomPacketPayload {
        public static final Type<PadCmd> TYPE = mkType("pad_cmd");
        public static final StreamCodec<RegistryFriendlyByteBuf, PadCmd> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, PadCmd::pos,
                ByteBufCodecs.INT, PadCmd::action, PadCmd::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record PerkSync(List<String> perks) implements CustomPacketPayload {
        public static final Type<PerkSync> TYPE = mkType("perk_sync");
        public static final StreamCodec<RegistryFriendlyByteBuf, PerkSync> CODEC = StreamCodec.composite(STRINGS, PerkSync::perks, PerkSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record StandCmd(BlockPos pos) implements CustomPacketPayload {
        public static final Type<StandCmd> TYPE = mkType("stand_cmd");
        public static final StreamCodec<RegistryFriendlyByteBuf, StandCmd> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, StandCmd::pos, StandCmd::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Gps(String label, int x, int z, boolean valid) implements CustomPacketPayload {
        public static final Type<Gps> TYPE = mkType("gps_info");
        public static final StreamCodec<RegistryFriendlyByteBuf, Gps> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Gps::label,
                ByteBufCodecs.INT, Gps::x, ByteBufCodecs.INT, Gps::z, ByteBufCodecs.BOOL, Gps::valid, Gps::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ReconList(List<String> lines) implements CustomPacketPayload {
        public static final Type<ReconList> TYPE = mkType("recon_list");
        public static final StreamCodec<RegistryFriendlyByteBuf, ReconList> CODEC = StreamCodec.composite(STRINGS, ReconList::lines, ReconList::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Kick.TYPE, Kick.CODEC, (p, c) -> net.indcomplex.client.defense.DefenseClient.onKick(p));
        r.playToClient(PerkSync.TYPE, PerkSync.CODEC, (p, c) -> net.indcomplex.client.defense.DefenseClient.onPerks(p));
        r.playToClient(Gps.TYPE, Gps.CODEC, (p, c) -> net.indcomplex.client.defense.DefenseClient.onGps(p));
        r.playToClient(ReconList.TYPE, ReconList.CODEC, (p, c) -> net.indcomplex.client.defense.DefenseClient.onRecon(p));
        r.playToServer(Reload.TYPE, Reload.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer sp) Gunplay.startReload(sp); });
        r.playToServer(HoldFire.TYPE, HoldFire.CODEC, (p, c) -> {
            if (c.player() instanceof ServerPlayer sp && sp.getMainHandItem().getItem() instanceof GunItem gi && gi.gun.auto) Gunplay.tryFire(sp, sp.getMainHandItem());
        });
        r.playToServer(LauncherCmd.TYPE, LauncherCmd.CODEC, (p, c) -> {
            if (c.player() instanceof ServerPlayer sp && sp.containerMenu instanceof LauncherMenu m && m.pos.equals(p.pos())
                    && sp.level().getBlockEntity(p.pos()) instanceof MissileLauncherBlockEntity be) {
                be.setTarget(p.x(), p.z());
                if (p.fire()) be.requestFire(sp);
            }
        });
        r.playToServer(StandCmd.TYPE, StandCmd.CODEC, (p, c) -> {
            if (c.player() instanceof ServerPlayer sp && sp.containerMenu instanceof StandMenu m && m.pos.equals(p.pos())
                    && sp.level().getBlockEntity(p.pos()) instanceof EngineStandBlockEntity be) be.startFire(sp);
        });
        r.playToServer(PadCmd.TYPE, PadCmd.CODEC, (p, c) -> {
            if (c.player() instanceof ServerPlayer sp && sp.containerMenu instanceof PadMenu m && m.pos.equals(p.pos())
                    && sp.level().getBlockEntity(p.pos()) instanceof LaunchPadBlockEntity be) {
                if (p.action() == 0) be.startCountdown(sp); else be.abort(sp);
            }
        });
    }
}
