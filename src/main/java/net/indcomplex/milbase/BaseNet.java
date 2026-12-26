/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.core.Reg;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.hq.Outcome;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

public final class BaseNet {
    private BaseNet() {}

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("milbase_req"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Req> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(32), Req::action, ByteBufCodecs.COMPOUND_TAG, Req::data, Req::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** {open, say, ok, sites[{key,name}], site, name, box[x0,z0,x1,z1], spots[], staff[], crew{}, firm{}} - filled by the view methods below. */
    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("milbase_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.TRUSTED_COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** Set by the client; the server never touches it. */
    public static volatile Consumer<CompoundTag> clientState = t -> {};

    private static final int PACE = 5;
    private static final Map<ServerPlayer, Integer> LAST = new WeakHashMap<>();

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientState.accept(p.tag())));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> handle(sp, p.action(), p.data())); });
    }

    static void handle(ServerPlayer p, String action, CompoundTag data) {
        Integer last = LAST.get(p);
        int now = p.server.getTickCount();
        if (last != null && now - last < PACE) return;
        LAST.put(p, now);
        boolean ending = action.equals("mount.cancel") || action.equals("crew.dismiss") || action.equals("post.clear");
        if (!MilBase.on() && !ending) { say(p, MilBase.OFF); return; }
        GuardSites.Site site = site(p, data.getString("site"));
        if (site == null) { say(p, "You own no land here. Buy a site first, then come back."); return; }
        if (action.equals("open")) { send(p, site, null, true); return; }
        String group = action.substring(0, Math.max(0, action.indexOf('.')));
        Outcome o = switch (group) {
            case "post" -> Posts.act(p, site, action, data);
            case "crew" -> Crew.act(p, site, action, data);
            case "mount" -> Mounts.act(p, site, action, data);
            case "firm" -> MilCompany.act(p, site, action, data);
            default -> null;
        };
        if (o != null) send(p, site, o, false);
    }

    private static void say(ServerPlayer p, String s) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Base] " + s)); }

    private static GuardSites.Site site(ServerPlayer p, String key) {
        List<GuardSites.Site> all = GuardSites.of(p.server, p.getUUID());
        for (GuardSites.Site s : all) if (key.isEmpty() ? s.contains(p.blockPosition()) : s.key().equals(key)) return s;
        return key.isEmpty() && !all.isEmpty() ? all.get(0) : null;
    }

    public static void send(ServerPlayer p, GuardSites.Site site, Outcome o, boolean open) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("open", open);
        if (o != null) { t.putString("say", o.say()); t.putBoolean("ok", o.ok()); }
        net.minecraft.nbt.ListTag sites = new net.minecraft.nbt.ListTag();
        for (GuardSites.Site s : GuardSites.of(p.server, p.getUUID())) { CompoundTag c = new CompoundTag(); c.putString("key", s.key()); c.putString("name", s.name()); sites.add(c); }
        t.put("sites", sites);
        t.putString("site", site.key());
        if (net.indcomplex.airdef.AirDef.on() && !site.land().isEmpty()) t.putInt("claim", site.land().get(0).id);   // the button Air defense
        t.putString("name", site.name());
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (var c : site.land()) { x0 = Math.min(x0, c.x0); z0 = Math.min(z0, c.z0); x1 = Math.max(x1, c.x1); z1 = Math.max(z1, c.z1); }
        t.putIntArray("box", new int[]{x0, z0, x1, z1});
        List<BaseSpot> spots = BaseSpots.of(p.server, site);
        Posts.view(p, site, spots, t);
        Mounts.view(p, site, spots, t);
        Crew.view(p, site, t);
        MilCompany.view(p, site, t);
        PacketDistributor.sendToPlayer(p, new State(t));
    }
}
