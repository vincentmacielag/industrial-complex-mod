/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.energy.PlantLink;
import net.indcomplex.energy.PlantLink.Plant;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;
import java.util.function.Consumer;

/** Messages of the Tablet app "Power Plants": the client asks ("open" or "plant <key>"), the server answers with the state of all plants and the chosen plant's price list and contracts. */
public final class EnergyNet {
    private EnergyNet() {}
    public record Req(String action, String arg) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("energy_req"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Req> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Req::action, ByteBufCodecs.STRING_UTF8, Req::arg, Req::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("energy_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** The client sets this (the tablet screen); the server never touches it. */
    public static volatile Consumer<CompoundTag> clientState = t -> {};

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientState.accept(p.tag())));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> answer(sp, p.arg())); });
    }

    /** Built plants plus the ones on the world map nobody has walked up to yet (they are built when you get close), nearest first. */
    static List<Plant> withMap(ServerLevel level, ServerPlayer p, List<Plant> built) {
        List<Plant> out = new java.util.ArrayList<>(built);
        var map = net.indcomplex.map.NationMap.of(level);
        if (map != null) for (var s : map.sites) {
            if (!s.kind().equals("plant")) continue;
            var type = net.indcomplex.energy.PlantType.of(s.variant()); if (type == null) continue;
            boolean have = false;
            for (Plant b : built) if (b.nation().equals(s.nation()) && b.type() == type) have = true;
            var c = new net.minecraft.core.BlockPos(s.x(), s.y(), s.z());
            if (!have) out.add(new Plant("map:" + s.id(), s.nation(), type, c, c));
        }
        out.sort(java.util.Comparator.comparingDouble(x -> x.center().distSqr(p.blockPosition())));
        return out;
    }

    static void answer(ServerPlayer p, String sel) {
        ServerLevel level = p.serverLevel(); long now = Bank.now(p.server);
        List<Plant> plants = withMap(level, p, EnergyParts.plants(level));
        PlantMarket m = PlantMarket.get(p.server);
        CompoundTag t = new CompoundTag(); ListTag pl = new ListTag();
        Plant chosen = null, near = EnergyParts.nearest(level, p);
        for (Plant x : plants) {
            CompoundTag c = new CompoundTag();
            c.putString("key", x.key()); c.putString("nation", PlantMarket.nationName(x.nation())); c.putString("type", x.type().id); c.putString("title", x.type().title);
            c.putInt("x", x.center().getX()); c.putInt("z", x.center().getZ()); c.putBoolean("run", PlantLink.running(level, x)); c.putInt("scale", PlantMarket.scaleOf(x));
            ListTag br = new ListTag(); for (String s : PlantLink.broken(level, x)) br.add(StringTag.valueOf(s)); c.put("urgent", br);
            int open = 0; for (PlantMarket.Order o : m.orders) if (o.plant.equals(x.key())) open++;
            c.putInt("orders", open); pl.add(c);
            if (x.key().equals(sel)) chosen = x;
        }
        if (chosen == null) chosen = near != null ? near : plants.isEmpty() ? null : plants.get(0);
        t.put("plants", pl); t.putInt("px", p.getBlockX()); t.putInt("pz", p.getBlockZ());
        if (chosen != null) t.put("detail", detail(level, m, chosen, now));
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    static CompoundTag detail(ServerLevel level, PlantMarket m, Plant x, long now) {
        CompoundTag d = new CompoundTag();
        d.putString("key", x.key()); d.putBoolean("cert", x.type().certifiedOnly);
        ListTag buys = new ListTag();
        for (String fam : PlantMarket.families(x.type().id)) {
            PartData.Family f = PartData.FAMILY.get(fam); if (f == null) continue;
            CompoundTag b = new CompoundTag(); b.putString("t", f.title()); b.putString("f", fam); b.putString("g", f.group());
            boolean urg = PlantMarket.urgent(level, x, fam); b.putBoolean("u", urg);
            long[] pr = new long[3]; int[] dm = new int[3];
            for (int s = 0; s < 3; s++) { String path = fam + "_" + "sml".charAt(s); pr[s] = m.unitPrice(level, x, path, 1.0, urg, now); dm[s] = (int) Math.round(100 * m.demandMult(x, path, now)); }
            b.putLongArray("p", pr); b.putIntArray("d", dm); buys.add(b);
        }
        d.put("buys", buys);
        ListTag os = new ListTag();
        for (PlantMarket.Order o : m.orders) {
            if (!o.plant.equals(x.key())) continue;
            CompoundTag c = new CompoundTag(); c.putInt("id", o.id); c.putInt("scale", o.scale); c.putLong("pay", o.total() + o.bonus());
            c.putInt("days", (int) Math.max(0, (o.expires - now + ContractBoard.DAY - 1) / ContractBoard.DAY));
            ListTag ls = new ListTag();
            for (int i = 0; i < o.item.size(); i++) {
                PartData.Size sz = PartData.SIZE.get(o.item.get(i)); CompoundTag l = new CompoundTag();
                l.putString("n", sz == null ? o.item.get(i) : PartData.FAMILY.get(sz.family()).title() + " (" + PartData.SIZE_NAME[sz.size()] + ")");
                l.putInt("q", o.qty.get(i)); l.putInt("d", o.done.get(i)); l.putLong("u", o.unit.get(i)); ls.add(l);
            }
            c.put("lines", ls); os.add(c);
        }
        d.put("orders", os);
        return d;
    }
}
