/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arsenal;

import net.indcomplex.core.Reg;
import net.indcomplex.defense.GunItem;
import net.indcomplex.defense.Gunplay;
import net.indcomplex.defense.RpgLauncherItem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ArsNet {
    private ArsNet() {}
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> mk(String id) { return new CustomPacketPayload.Type<>(Reg.id(id)); }

    /** C2S: left click / held fire. ads = the player is aiming. */
    public record Fire(boolean ads) implements CustomPacketPayload {
        public static final Type<Fire> TYPE = mk("ars_fire");
        public static final StreamCodec<RegistryFriendlyByteBuf, Fire> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Fire::ads, Fire::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** S2C: a shot left the barrel (gun = GunType ordinal, -1 = RPG). empty = dry fire click. */
    public record Shot(int gun, float kick, float yawKick, boolean flag) implements CustomPacketPayload {
        public static final Type<Shot> TYPE = mk("ars_shot");
        public static final StreamCodec<RegistryFriendlyByteBuf, Shot> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shot::gun, ByteBufCodecs.FLOAT, Shot::kick,
                ByteBufCodecs.FLOAT, Shot::yawKick, ByteBufCodecs.BOOL, Shot::flag, Shot::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ReloadFx(int ticks) implements CustomPacketPayload {
        public static final Type<ReloadFx> TYPE = mk("ars_reload_fx");
        public static final StreamCodec<RegistryFriendlyByteBuf, ReloadFx> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, ReloadFx::ticks, ReloadFx::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record HitMark(boolean head, boolean kill) implements CustomPacketPayload {
        public static final Type<HitMark> TYPE = mk("ars_hit");
        public static final StreamCodec<RegistryFriendlyByteBuf, HitMark> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, HitMark::head, ByteBufCodecs.BOOL, HitMark::kill, HitMark::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ForceAds(boolean on) implements CustomPacketPayload {
        public static final Type<ForceAds> TYPE = mk("ars_force_ads");
        public static final StreamCodec<RegistryFriendlyByteBuf, ForceAds> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, ForceAds::on, ForceAds::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record BenchOpen() implements CustomPacketPayload {
        public static final Type<BenchOpen> TYPE = mk("ars_bench_open");
        public static final StreamCodec<RegistryFriendlyByteBuf, BenchOpen> CODEC = StreamCodec.unit(new BenchOpen());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** C2S. cat: 0 optic, 1 muzzle, 2 under, 3 ext mag (value "1"/"0"), 4 camo. value "" removes. */
    public record BenchAction(int cat, String value) implements CustomPacketPayload {
        public static final Type<BenchAction> TYPE = mk("ars_bench_action");
        public static final StreamCodec<RegistryFriendlyByteBuf, BenchAction> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, BenchAction::cat, ByteBufCodecs.STRING_UTF8, BenchAction::value, BenchAction::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToServer(Fire.TYPE, Fire.CODEC, (p, c) -> {
            if (!(c.player() instanceof ServerPlayer sp)) return;
            ItemStack st = sp.getMainHandItem();
            if (sp.getVehicle() instanceof net.indcomplex.fortify.Emplaced mg) { mg.fire(sp); return; }
            if (st.getItem() instanceof GunItem) Gunplay.fire(sp, st, p.ads());
            else if (st.getItem() instanceof RpgLauncherItem rpg) rpg.fire(sp, st);
        });
        r.playToServer(BenchAction.TYPE, BenchAction.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer sp) Bench.apply(sp, p.cat(), p.value()); });
        r.playToClient(Shot.TYPE, Shot.CODEC, (p, c) -> net.indcomplex.client.arsenal.GunClient.onShot(p));
        r.playToClient(ReloadFx.TYPE, ReloadFx.CODEC, (p, c) -> net.indcomplex.client.arsenal.GunClient.onReload(p));
        r.playToClient(HitMark.TYPE, HitMark.CODEC, (p, c) -> net.indcomplex.client.arsenal.GunClient.onHit(p));
        r.playToClient(ForceAds.TYPE, ForceAds.CODEC, (p, c) -> net.indcomplex.client.arsenal.GunClient.forceAds = p.on());
        r.playToClient(BenchOpen.TYPE, BenchOpen.CODEC, (p, c) -> net.indcomplex.client.arsenal.GunClient.openBench());
    }
}
