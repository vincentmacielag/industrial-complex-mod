/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mill;

import net.indcomplex.business.BizData;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Prices;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.indcomplex.orders.Sites;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.function.Consumer;

/** The Mill page's two packets. The client only names keys out of the lists the server sent; every list is rebuilt and checked here. */
public final class MillNet {
    private MillNet() {}

    public static Consumer<CompoundTag> clientHandler = t -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("mill_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 16); b.writeNbt(v.data); }, b -> new Req(b.readUtf(16), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("mill_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new Snap(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    private record Source(String key, String label, String account, BlockPos from, List<ItemStack> goods, ServerLevel level, BlockPos chest, String site) {}
    private record Place(String key, String label, ServerLevel level, BlockPos pos) {}

    private static String key(ServerLevel lv, BlockPos p) { return "c:" + lv.dimension().location() + ":" + p.asLong(); }

    private static List<Place> containers(ServerPlayer p) {
        MinecraftServer s = p.server;
        ServerLevel ow = s.overworld();
        LinkedHashSet<BlockPos> at = new LinkedHashSet<>();
        List<Place> out = new ArrayList<>();
        HitResult hit = p.pick(5, 1f, false);
        ServerLevel here = p.serverLevel();
        BlockPos looked = hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK ? b.getBlockPos() : null;
        if (looked != null && Mill.mayUse(here, p.getUUID(), looked)) out.add(new Place(key(here, looked), "Looking at: " + label(here, looked), here, looked));
        boolean mates = BizData.get(s).biz.values().stream().anyMatch(b -> b.role(p.getUUID()) >= 0);
        at.addAll(Sites.placed(ow, (pos, by) -> {
            if (by.equals(p.getUUID())) return true;
            if (!mates) return false;
            Claim c = Mill.claim(ow, pos);
            return c != null && c.company() && Mill.role(s, "biz:" + c.biz, p.getUUID()) >= 0;
        }));
        List<BlockPos> sorted = new ArrayList<>(at);
        sorted.sort(Comparator.comparingDouble(b -> b.distSqr(p.blockPosition())));
        for (BlockPos b : sorted) {
            if (out.size() >= 40) break;
            if (b.equals(looked) && here == ow) continue;
            if (ChunkGate.has(ow, b) ? !Mill.mayUse(ow, p.getUUID(), b) : !Mill.maySee(ow, p.getUUID(), b)) continue;
            out.add(new Place(key(ow, b), label(ow, b), ow, b));
        }
        return out;
    }

    private static String label(ServerLevel lv, BlockPos p) {
        Claim c = Mill.claim(lv, p);
        String site = c == null ? "Open land" : !c.business.isEmpty() ? c.business : c.ownerName + "'s lot";
        String what = ChunkGate.has(lv, p) ? lv.getBlockState(p).getBlock().getName().getString() : "Container";
        return what + " " + p.getX() + " " + p.getY() + " " + p.getZ() + ", " + site;
    }

    private static List<String> accounts(ServerPlayer p) {
        List<String> l = new ArrayList<>();
        l.add(p.getUUID().toString());
        for (var e : BizData.get(p.server).biz.entrySet()) if (e.getValue().role(p.getUUID()) >= BizData.PARTNER) l.add("biz:" + e.getKey());
        return l;
    }

    private static List<Source> sources(ServerPlayer p, List<Place> boxes) {
        MinecraftServer s = p.server;
        List<Source> out = new ArrayList<>();
        String me = p.getUUID().toString();
        out.add(new Source("inv", "My inventory", me, p.blockPosition(), p.getInventory().items, null, null, null));
        for (String acc : accounts(p)) for (String id : OreApi.sites(s, acc)) {
            MineSites.Site m = MineSites.byId(id);
            if (m == null) continue;
            BizData.Biz b = acc.startsWith("biz:") ? BizData.get(s).biz.get(acc.substring(4)) : null;
            out.add(new Source("m:" + acc + "|" + id, m.name + (b == null ? " warehouse" : " (" + b.name + ")"), acc, new BlockPos(m.x, m.y, m.z), CargoData.get(s).store(acc, OreApi.key(id)), null, null, id));
        }
        for (Place x : boxes) {
            String acc = Mill.sourceAccount(x.level, p.getUUID(), x.pos);
            if (acc != null) out.add(new Source(x.key, x.label, acc, x.pos, null, x.level, x.pos, null));
        }
        return out;
    }

    /** What can come out of a container right now (copies). null = its chunk is still loading. */
    private static List<ItemStack> contents(ServerPlayer p, Source src) {
        if (src.chest == null) return src.goods;
        if (!ChunkGate.ready(src.level, src.chest.getX(), src.chest.getZ(), src.chest.getX(), src.chest.getZ())) return null;
        List<ItemStack> l = new ArrayList<>();
        if (!Mill.mayUse(src.level, p.getUUID(), src.chest)) return l;
        IItemHandler h = net.indcomplex.automation.Links.handler(src.level, src.chest);
        for (int i = 0; i < h.getSlots(); i++) {
            ItemStack st = h.getStackInSlot(i);
            if (st.isEmpty()) continue;
            ItemStack can = h.extractItem(i, st.getCount(), true);
            if (!can.isEmpty()) l.add(can.copy());
        }
        return l;
    }

    private static String money(long v) { return "$" + String.format(Locale.US, "%,d", v); }
    private static String clock(int sec) { return sec / 60 + ":" + String.format("%02d", sec % 60); }

    private static void rows(CompoundTag t, String name, List<String[]> rows) {
        ListTag l = new ListTag();
        for (String[] r : rows) { CompoundTag c = new CompoundTag(); c.putString("k", r[0]); c.putString("n", r[1]); l.add(c); }
        t.put(name, l);
    }

    public static void handle(ServerPlayer p, String action, CompoundTag d) {
        MinecraftServer s = p.server;
        if (!Mill.on() && action.equals("open")) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal("The mill is closed on this server.")); }
        List<Place> boxes = containers(p);
        List<Source> srcs = sources(p, boxes);
        Source src = srcs.stream().filter(x -> x.key.equals(d.getString("src"))).findFirst().orElse(srcs.get(0));
        Place dp = boxes.stream().filter(x -> x.key.equals(d.getString("dest"))).findFirst().orElse(null);
        Mill.Dest dest = dp == null ? Mill.Dest.me() : Mill.Dest.chest(dp.level, dp.pos);
        List<String> ingots = Mill.ingots(s, p.getUUID());
        String choice = ingots.contains(d.getString("choice")) ? d.getString("choice") : Mill.SAME;
        boolean feeIn = d.getBoolean("fee");
        Set<String> off = new HashSet<>();
        for (Tag x : d.getList("off", Tag.TAG_STRING)) { if (off.size() > 200) break; off.add(x.getAsString()); }
        String msg = "";
        boolean unknown = dp == null && !d.getString("dest").isEmpty() && !d.getString("dest").equals("me")
                || !d.getString("src").isEmpty() && !src.key.equals(d.getString("src"));
        if (unknown && (action.equals("send") || action.equals("here"))) { msg = "That place is gone. Pick another."; action = "view"; }

        if (action.equals("me") || action.equals("here")) {
            String why = Mill.redirect(s, p.getUUID(), d.getInt("order"), action.equals("me") ? Mill.Dest.me() : dest);
            msg = why != null ? why : "Order " + d.getInt("order") + " now goes to " + (action.equals("me") || dp == null ? "you." : dp.label + ".");
        }

        List<ItemStack> all = contents(p, src);
        boolean loading = all == null;
        if (loading) all = List.of();
        List<ItemStack> offered = new ArrayList<>();
        Map<String, Integer> metal = new LinkedHashMap<>(), other = new LinkedHashMap<>();
        for (ItemStack st : all) {
            if (st.isEmpty()) continue;
            String id = Prices.idOf(st.getItem());
            if (Mill.spec(st) != null) { metal.merge(id, st.getCount(), Integer::sum); if (!off.contains(id)) offered.add(st); }
            else other.merge(st.getHoverName().getString(), st.getCount(), Integer::sum);
        }

        if (action.equals("send") && !loading) {
            long stamp = d.getLong("stamp");
            Mill.Result r;
            if (src.chest == null) {
                List<ItemStack> live = new ArrayList<>();
                for (ItemStack st : src.goods) if (Mill.spec(st) != null && !off.contains(Prices.idOf(st.getItem()))) live.add(st);
                r = Mill.send(s, src.account, p.getUUID(), live, choice, dest, src.from, feeIn, Math.max(0, stamp));
                if (r.ok()) { if (src.site != null) CargoData.get(s).setDirty(); else p.getInventory().setChanged(); }
            } else {
                Mill.Quote q = Mill.quote(s, src.account, p.getUUID(), offered, choice, dest, src.from, feeIn);
                if (q.why == null && q.stamp() != stamp) r = new Mill.Result(0, "Prices changed. Check the new numbers.");
                else r = Mill.book(s, src.account, p.getUUID(), q, dest);
                if (r.ok()) take(src, q.take);
            }
            msg = r.ok() ? "Sent. Order " + r.order() + " is on its way." : r.why();
            if (r.ok()) { handle(p, "view", keep(d, msg)); return; }
        }
        if (msg.isEmpty()) msg = d.getString("say");

        Mill.Quote q = Mill.quote(s, src.account, p.getUUID(), offered, choice, dest, src.from, feeIn);
        CompoundTag t = new CompoundTag();
        t.putBoolean("open", action.equals("open"));
        t.putString("src", src.key);
        t.putString("srcName", src.label);
        t.putString("dest", dp == null ? "me" : dp.key);
        t.putString("destName", dp == null ? "Me" : dp.label);
        t.putString("choice", choice);
        t.putString("choiceName", choice.isEmpty() ? "Same metal" : Mill.nice(choice));
        t.putBoolean("fee", feeIn);
        rows(t, "sources", srcs.stream().map(x -> new String[]{x.key, x.label}).toList());
        List<String[]> dests = new ArrayList<>();
        dests.add(new String[]{"me", "Me (my pad or my inventory)"});
        for (Place x : boxes) dests.add(new String[]{x.key, x.label});
        rows(t, "dests", dests);
        List<String[]> ing = new ArrayList<>();
        ing.add(new String[]{"", "Same metal"});
        for (String id : ingots) ing.add(new String[]{id, Mill.nice(id).replace(" Ingot", "")});
        rows(t, "ingots", ing);
        ListTag items = new ListTag();
        metal.forEach((id, n) -> {
            CompoundTag c = new CompoundTag();
            c.putString("k", id); c.putString("n", n + " " + Mill.nice(id)); c.putBoolean("on", !off.contains(id));
            items.add(c);
        });
        t.put("items", items);
        StringJoiner rest = new StringJoiner(", ");
        other.forEach((k, v) -> rest.add(v + " " + k));
        t.putString("other", rest.toString());
        t.putString("in", loading ? "" : Mill.text(q.take));
        t.putString("out", q.why == null ? Mill.text(q.out) : "");
        t.putString("why", loading ? "Loading that container. Press it again." : q.why == null ? "" : q.why);
        if (q.why == null && !loading) {
            String co = net.indcomplex.core.Companies.get(q.company).name();
            t.putString("price", "Mill fee " + money(q.fee) + "   Delivery " + money(q.delivery) + "   Total " + money(q.fee + q.delivery));
            t.putString("pay", (feeIn ? "Paid from the goods" + (q.withheld > 0 ? ": " + q.withheld + " ingots kept" : "") : (src.account.startsWith("biz:") ? "The company pays " : "You pay ") + money(q.cash))
                    + "   Arrives in " + clock(q.ticks / 20)
                    + (q.creditAfter > 0 ? "   Credit after " + String.format(Locale.US, "$%,.2f", q.creditAfter / 100.0) : ""));
            t.putString("who", co);
            t.putLong("stamp", q.stamp());
        }
        t.putString("money", money(Hooks.balance.balance(p)));
        t.putString("say", msg);
        ListTag orders = new ListTag();
        for (String acc : accounts(p)) for (Mill.Status st : Mill.status(s, acc)) {
            if (orders.size() >= 60) break;
            CompoundTag c = new CompoundTag();
            c.putInt("id", st.id()); c.putString("t", st.text()); c.putString("s", st.secondsLeft() > 0 ? "arrives " + clock(st.secondsLeft()) : st.state());
            c.putBoolean("stuck", st.secondsLeft() == 0);
            orders.add(c);
        }
        t.put("orders", orders);
        PacketDistributor.sendToPlayer(p, new Snap(t));
    }

    private static CompoundTag keep(CompoundTag d, String say) {
        CompoundTag t = d.copy();
        t.putString("say", say);
        return t;
    }

    private static void take(Source src, Map<String, Integer> want) {
        IItemHandler h = net.indcomplex.automation.Links.handler(src.level, src.chest);
        Map<String, Integer> need = new HashMap<>(want);
        for (int i = 0; i < h.getSlots(); i++) {
            ItemStack st = h.getStackInSlot(i);
            if (Mill.spec(st) == null) continue;
            String id = Prices.idOf(st.getItem());
            int n = Math.min(st.getCount(), need.getOrDefault(id, 0));
            if (n > 0) need.merge(id, -h.extractItem(i, n, false).getCount(), Integer::sum);
        }
    }
}
