/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import io.netty.buffer.ByteBuf;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Law payloads and the little menu protocol (desk officer, cell intercom). */
public final class LawNet {
    private LawNet() {}

    public record Entry(String id, String label, boolean enabled) {
        public static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Entry::id, ByteBufCodecs.STRING_UTF8, Entry::label,
                ByteBufCodecs.BOOL, Entry::enabled, Entry::new);
    }
    public record Poster(UUID id, String name, int stars, int reward) {
        public static final StreamCodec<ByteBuf, Poster> CODEC = StreamCodec.composite(net.minecraft.core.UUIDUtil.STREAM_CODEC, Poster::id, ByteBufCodecs.STRING_UTF8, Poster::name,
                ByteBufCodecs.VAR_INT, Poster::stars, ByteBufCodecs.VAR_INT, Poster::reward, Poster::new);
    }
    public record Busted(int stars, int secs, int bail, String station) implements CustomPacketPayload {
        public static final Type<Busted> TYPE = new Type<>(Reg.id("law_busted"));
        public static final StreamCodec<ByteBuf, Busted> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Busted::stars, ByteBufCodecs.VAR_INT, Busted::secs,
                ByteBufCodecs.VAR_INT, Busted::bail, ByteBufCodecs.STRING_UTF8, Busted::station, Busted::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** secs < 0: free. */
    public record JailSync(int secs, int bail) implements CustomPacketPayload {
        public static final Type<JailSync> TYPE = new Type<>(Reg.id("law_jail"));
        public static final StreamCodec<ByteBuf, JailSync> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, JailSync::secs, ByteBufCodecs.VAR_INT, JailSync::bail, JailSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Posters(List<Poster> list) implements CustomPacketPayload {
        public static final Type<Posters> TYPE = new Type<>(Reg.id("law_posters"));
        public static final StreamCodec<ByteBuf, Posters> CODEC = StreamCodec.composite(Poster.CODEC.apply(ByteBufCodecs.list(12)), Posters::list, Posters::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record OpenMenu(String title, String subtitle, List<Entry> entries, BlockPos ctx) implements CustomPacketPayload {
        public static final Type<OpenMenu> TYPE = new Type<>(Reg.id("law_menu"));
        public static final StreamCodec<ByteBuf, OpenMenu> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, OpenMenu::title, ByteBufCodecs.STRING_UTF8, OpenMenu::subtitle,
                Entry.CODEC.apply(ByteBufCodecs.list(16)), OpenMenu::entries, BlockPos.STREAM_CODEC, OpenMenu::ctx, OpenMenu::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record MenuAct(String id, BlockPos ctx) implements CustomPacketPayload {
        public static final Type<MenuAct> TYPE = new Type<>(Reg.id("law_menu_act"));
        public static final StreamCodec<ByteBuf, MenuAct> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, MenuAct::id, BlockPos.STREAM_CODEC, MenuAct::ctx, MenuAct::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record OpenPick(BlockPos door) implements CustomPacketPayload {
        public static final Type<OpenPick> TYPE = new Type<>(Reg.id("law_open_pick"));
        public static final StreamCodec<ByteBuf, OpenPick> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, OpenPick::door, OpenPick::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record PickDone(BlockPos door, boolean ok) implements CustomPacketPayload {
        public static final Type<PickDone> TYPE = new Type<>(Reg.id("law_pick_done"));
        public static final StreamCodec<ByteBuf, PickDone> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, PickDone::door, ByteBufCodecs.BOOL, PickDone::ok, PickDone::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Busted.TYPE, Busted.CODEC, (p, c) -> c.enqueueWork(() -> net.indcomplex.client.law.ClientLaw.busted(p.stars(), p.secs(), p.bail(), p.station())));
        r.playToClient(JailSync.TYPE, JailSync.CODEC, (p, c) -> c.enqueueWork(() -> net.indcomplex.client.law.ClientLaw.jail(p.secs(), p.bail())));
        r.playToClient(Posters.TYPE, Posters.CODEC, (p, c) -> c.enqueueWork(() -> net.indcomplex.client.law.ClientLaw.posters(p.list())));
        r.playToClient(OpenMenu.TYPE, OpenMenu.CODEC, (p, c) -> c.enqueueWork(() -> net.indcomplex.client.law.ClientLaw.openMenu(p)));
        r.playToClient(OpenPick.TYPE, OpenPick.CODEC, (p, c) -> c.enqueueWork(() -> net.indcomplex.client.law.ClientLaw.openPick(p.door())));
        r.playToServer(MenuAct.TYPE, MenuAct.CODEC, (p, c) -> c.enqueueWork(() -> { if (c.player() instanceof ServerPlayer sp) menuAct(sp, p.id(), p.ctx()); }));
        r.playToServer(PickDone.TYPE, PickDone.CODEC, (p, c) -> c.enqueueWork(() -> { if (c.player() instanceof ServerPlayer sp) Arrest.pickDone(sp, p.door(), p.ok()); }));
    }

    public static void send(ServerPlayer p, CustomPacketPayload pl) { PacketDistributor.sendToPlayer(p, pl); }

    // ------------------------------------------------------------------ menus
    /** Front desk officer. */
    public static void openDesk(ServerPlayer p, PoliceOfficer o) {
        int stars = net.indcomplex.security.Wanted.level(p);
        LawData d = LawData.get(p.server);
        List<Entry> es = new ArrayList<>();
        long bal = Hooks.balance.balance(p);
        int fine = LawConfig.fine(Math.max(1, stars));
        if (stars >= 1 && stars <= 2) es.add(new Entry("fine", "Pay your fine  $" + fine + "  (clears " + stars + " star" + (stars > 1 ? "s" : "") + ")", bal >= fine));
        else if (stars >= 3) es.add(new Entry("none", "You are wanted for " + stars + " stars. The officer reaches for a radio.", false));
        else es.add(new Entry("none", "No outstanding warrants. Thank you for stopping by.", false));
        for (var e : d.jailed.entrySet()) {
            ServerPlayer q = p.server.getPlayerList().getPlayer(e.getKey());
            if (q == null) continue;
            int price = 2500 + 1000 * e.getValue().stars;
            es.add(new Entry("bribe:" + e.getKey(), "Bribe the officer to unlock " + q.getGameProfile().getName() + "'s cell  $" + price, bal >= price));
        }
        send(p, new OpenMenu("Front Desk", "Balance $" + bal, es, o.blockPosition()));
    }
    public static void openIntercom(ServerPlayer p) {
        LawData d = LawData.get(p.server);
        List<Entry> es = new ArrayList<>();
        long bal = Hooks.balance.balance(p);
        LawData.Jail self = d.jailed.get(p.getUUID());
        if (self != null) {
            int bail = LawConfig.bail(self.stars);
            es.add(new Entry("bail:" + p.getUUID(), "Pay bail  $" + bail, bal >= bail));
        } else {
            for (var e : d.jailed.entrySet()) {
                ServerPlayer q = p.server.getPlayerList().getPlayer(e.getKey());
                if (q == null) continue;
                int bail = LawConfig.bail(e.getValue().stars);
                es.add(new Entry("bail:" + e.getKey(), "Post bail for " + q.getGameProfile().getName() + "  $" + bail, bal >= bail));
            }
            if (es.isEmpty()) es.add(new Entry("none", "Nobody is being held.", false));
        }
        send(p, new OpenMenu("Cell Intercom", "Balance $" + bal, es, p.blockPosition()));
    }

    static void menuAct(ServerPlayer p, String id, BlockPos ctx) {
        if (p.blockPosition().distSqr(ctx) > 14 * 14) return;
        LawData d = LawData.get(p.server);
        if (id.equals("fine")) {
            int stars = net.indcomplex.security.Wanted.level(p);
            if (stars < 1 || stars > 2) return;
            int fine = LawConfig.fine(stars);
            if (!Hooks.charge.charge(p, fine, "Police fine")) { p.displayClientMessage(net.minecraft.network.chat.Component.literal("Not enough money for the fine."), true); return; }
            net.indcomplex.security.Wanted.clear(p);
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("Fine paid. Your record is clean."), false);
        } else if (id.startsWith("bail:")) {
            UUID u; try { u = UUID.fromString(id.substring(5)); } catch (Exception ex) { return; }
            LawData.Jail j = d.jailed.get(u);
            if (j == null) return;
            int bail = LawConfig.bail(j.stars);
            if (!Hooks.charge.charge(p, bail, "Bail")) { p.displayClientMessage(net.minecraft.network.chat.Component.literal("Not enough money for bail."), true); return; }
            ServerPlayer q = p.server.getPlayerList().getPlayer(u);
            if (q != null) Arrest.release(q, true);
        } else if (id.startsWith("bribe:")) {
            UUID u; try { u = UUID.fromString(id.substring(6)); } catch (Exception ex) { return; }
            LawData.Jail j = d.jailed.get(u);
            if (j == null) return;
            int price = 2500 + 1000 * j.stars;
            if (!Hooks.charge.charge(p, price, "Bribe")) { p.displayClientMessage(net.minecraft.network.chat.Component.literal("Not enough money."), true); return; }
            ServerPlayer q = p.server.getPlayerList().getPlayer(u);
            if (q != null) Arrest.breakout(q, p, "a bribed desk officer");
        }
    }
}
