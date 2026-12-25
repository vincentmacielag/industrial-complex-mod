/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fixtures;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Reg;
import net.indcomplex.stores.StoreData;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.*;
import java.util.function.Consumer;

/** The market directory's list: town sellers standing near the board and the street shops of the town. Built only on a right-click. */
public final class Directory {
    private Directory() {}

    /** Set by the client at startup. */
    public static volatile Consumer<CompoundTag> clientList = t -> { };

    public record Listing(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Listing> TYPE = new Type<>(Reg.id("fixtures_directory"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Listing> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Listing::tag, Listing::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        // optional: an older client is turned away by the mod's own version check, not by NeoForge's channel list
        e.registrar("1").optional().playToClient(Listing.TYPE, Listing.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientList.accept(p.tag())));
    }

    private static final Set<String> SELLING = Set.of("dealer", "merchant", "salesperson", "salvage_dealer", "clerk", "banker", "agent", "union", "officer", "exec");

    record Row(String name, String what, BlockPos pos, double dist) {}

    static List<Row> rows(ServerPlayer p, BlockPos from) {
        Map<String, Row> found = new LinkedHashMap<>();
        for (IndustrialNpc n : p.serverLevel().getEntitiesOfClass(IndustrialNpc.class, new AABB(from).inflate(96, 24, 96))) {
            if (n.isHired() || !SELLING.contains(n.role())) continue;
            Companies.Company c = n.companyInfo();
            if (c == null) continue;
            add(found, c.id(), new Row(c.name(), c.sells(), n.blockPosition(), Math.sqrt(n.blockPosition().distSqr(from))));
        }
        for (StoreData.Store s : StoreData.get(p.serverLevel()).stores) {
            BlockPos at = BlockPos.of(s.door);
            double d = Math.sqrt(at.distSqr(from));
            if (d > 192 || p.serverLevel() != p.server.overworld()) continue;
            String[] w = switch (s.kind) {
                case "shop_bakery" -> new String[]{"Bakery", "bread and baked food"};
                case "shop_grocery" -> new String[]{"Grocery", "food and drink"};
                case "shop_guns" -> new String[]{"Gun Shop", "firearms and ammunition (licence needed)"};
                default -> new String[]{"Shop", ""};
            };
            add(found, s.kind, new Row(w[0], w[1], at, d));
        }
        List<Row> out = new ArrayList<>(found.values());
        out.sort(Comparator.comparingDouble(Row::dist));
        return out.size() > 32 ? out.subList(0, 32) : out;
    }
    private static void add(Map<String, Row> m, String key, Row r) {
        Row old = m.get(key);
        if (old == null || r.dist() < old.dist()) m.put(key, r);
    }

    static void send(ServerPlayer p, BlockPos from) {
        ListTag l = new ListTag();
        for (Row r : rows(p, from)) {
            CompoundTag t = new CompoundTag();
            t.putString("name", r.name()); t.putString("what", r.what());
            t.putInt("x", r.pos().getX()); t.putInt("y", r.pos().getY()); t.putInt("z", r.pos().getZ());
            t.putInt("d", (int) Math.round(r.dist()));
            l.add(t);
        }
        CompoundTag t = new CompoundTag();
        t.put("rows", l);
        net.indcomplex.IndComplex.LOG.info("fixtures: directory at {} lists {} shops for {}", from.toShortString(), l.size(), p.getScoreboardName());
        if (p.connection.hasChannel(Listing.TYPE)) PacketDistributor.sendToPlayer(p, new Listing(t));
    }
}
