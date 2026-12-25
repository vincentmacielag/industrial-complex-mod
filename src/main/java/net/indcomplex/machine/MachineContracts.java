/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Prices;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.SmelterMenu;
import net.indcomplex.metals.Smelters;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.function.BiConsumer;

public final class MachineContracts {
    private MachineContracts() {}

    /** Contract goods this display never names. */
    private static final Set<String> HIDDEN = Set.of("indcomplex:manpads_missile", "indcomplex:manpads", "indcomplex:sam_launcher", "indcomplex:radar_dish");
    private static final int MAX_LINES = 64, DEPTH = 6;

    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static BiConsumer<BlockPos, CompoundTag> clientHandler = (p, d) -> {};

    public record Ask(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(Reg.id("machine_contracts_ask"));
        public static final StreamCodec<FriendlyByteBuf, Ask> CODEC = StreamCodec.of((b, v) -> b.writeBlockPos(v.pos), b -> new Ask(b.readBlockPos()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Answer(BlockPos pos, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(Reg.id("machine_contracts"));
        public static final StreamCodec<FriendlyByteBuf, Answer> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.pos); b.writeNbt(v.data); }, b -> new Answer(b.readBlockPos(), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void init(IEventBus modBus) { modBus.addListener(MachineContracts::register); }

    private static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Answer.TYPE, Answer.CODEC, (p, ctx) -> clientHandler.accept(p.pos(), p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Ask.TYPE, Ask.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) answer(sp, p.pos()); });
    }

    /** Only for the machine whose screen this player has open. */
    private static void answer(ServerPlayer sp, BlockPos pos) {
        Set<Item> makes = new HashSet<>();
        if (sp.containerMenu instanceof MachineMenu m && m.pos.equals(pos)) {
            for (Job j : Jobs.forMachine(m.type)) if (net.indcomplex.machine.brand.Sizing.fits(m.type, j)) makes.add(j.output().get());
        } else if (sp.containerMenu instanceof SmelterMenu s && s.pos.equals(pos)) {
            for (SmeltRecipe r : Smelters.forKind(s.kind)) makes.add(r.icon().getItem());
        } else return;
        if (!sp.connection.hasChannel(Answer.TYPE)) return;
        PacketDistributor.sendToPlayer(sp, new Answer(pos, lines(sp, makes)));
    }

    private static CompoundTag lines(ServerPlayer sp, Set<Item> makes) {
        long now = Bank.now(sp.server);
        List<ContractBoard.Contract> mine = new ArrayList<>();
        for (ContractBoard.Contract c : ContractBoard.get(sp.server).contracts)
            if (c.state == ContractBoard.S_AWARDED && c.winner != null && !HIDDEN.contains(c.item)
                    && net.indcomplex.business.Business.canUse(sp, c.winner)) mine.add(c);
        mine.sort(Comparator.comparingLong(c -> c.deliverBy));
        ListTag direct = new ListTag(), parts = new ListTag();
        int contracts = 0;
        for (ContractBoard.Contract c : mine) {
            ResourceLocation id = ResourceLocation.tryParse(c.item);
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) continue;
            Item item = BuiltInRegistries.ITEM.get(id);
            int before = direct.size() + parts.size();
            if (makes.contains(item)) direct.add(line(c, now, ""));
            else for (Item part : partsFor(item, makes)) parts.add(line(c, now, Prices.idOf(part)));
            if (direct.size() + parts.size() > before) contracts++;
        }
        direct.addAll(parts);
        while (direct.size() > MAX_LINES) direct.remove(direct.size() - 1);
        CompoundTag d = new CompoundTag();
        d.putInt("n", contracts);
        d.put("l", direct);
        return d;
    }

    private static CompoundTag line(ContractBoard.Contract c, long now, String part) {
        CompoundTag t = new CompoundTag();
        t.putString("item", c.item); t.putString("part", part);
        t.putInt("done", c.delivered); t.putInt("qty", c.qty); t.putInt("g", c.minGrade);
        t.putLong("left", c.deliverBy - now); t.putLong("pay", c.winBid);
        return t;
    }

    /** Parts on the way to this item that are in {@code makes}, the nearest step first. */
    private static List<Item> partsFor(Item item, Set<Item> makes) {
        List<Item> found = new ArrayList<>(), step = List.of(item);
        Set<Item> seen = new HashSet<>(step);
        for (int depth = 0; depth < DEPTH && !step.isEmpty(); depth++) {
            List<Item> next = new ArrayList<>();
            for (Item out : step)
                for (Job j : Jobs.all()) {
                    if (j.output().get() != out) continue;
                    for (Job.Input in : j.inputs())
                        for (ItemStack s : in.ingredient().getItems()) {
                            Item i = s.getItem();
                            if (HIDDEN.contains(Prices.idOf(i)) || !seen.add(i)) continue;
                            next.add(i);
                            if (makes.contains(i)) found.add(i);
                        }
                }
            step = next;
        }
        return found;
    }
}
