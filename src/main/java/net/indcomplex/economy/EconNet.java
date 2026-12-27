/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.machine.Machines;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Payloads + server-authoritative market logic. The client only ever sends actions; the server answers with a full state snapshot. */
public final class EconNet {
    private EconNet() {}

    public record Ctx(String company, boolean inPerson, java.util.Set<String> stall) {}
    private static final Map<UUID, Ctx> CTX = new ConcurrentHashMap<>();

    public record StatePayload(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(net.indcomplex.core.Reg.id("econ_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, StatePayload::tag, StatePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ActPayload(String action, CompoundTag args) implements CustomPacketPayload {
        public static final Type<ActPayload> TYPE = new Type<>(net.indcomplex.core.Reg.id("econ_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActPayload> CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ActPayload::action, ByteBufCodecs.COMPOUND_TAG, ActPayload::args, ActPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(StatePayload.TYPE, StatePayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.economy.EconClient.state(p.tag())));
        r.playToServer(ActPayload.TYPE, ActPayload.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.args()));
        });
    }

    // ------------------------------------------------------------------ opening

    public static void open(ServerPlayer p, String tab, String company, boolean inPerson) {
        ensure(p);
        EconData d = EconData.get(p.server);
        Companies.Company co = Companies.get(company);
        if (co == null) { company = ""; inPerson = false; }
        if (inPerson && Hooks.isWanted.is(p)) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal(co.name() + " refuses to deal with you while you are wanted.").withStyle(net.minecraft.ChatFormatting.RED)); return; }
        if (inPerson) d.meet(p.getUUID(), company);
        java.util.Set<String> stall = inPerson && co != null ? net.indcomplex.stores.StallGoods.kinds(p, company) : java.util.Set.of();
        CTX.put(p.getUUID(), new Ctx(company, inPerson, stall));
        if ((tab == null || tab.isEmpty()) && !stall.isEmpty()) tab = "buy";
        if (tab == null || tab.isEmpty()) {
            tab = "buy";
            if (co != null && co.id().equals(Prices.MINERS)) tab = "sell";
            if (co != null && inPerson) tab = switch (co.kind()) { case ISSUER, RIVAL, FACTION -> "contracts"; case SERVICE -> co.id().equals("ironclad_security") || co.id().equals("industrial_bank") ? "bank" : "bank"; default -> "buy"; };
        }
        CompoundTag args = new CompoundTag();
        if (tab.startsWith("buy_")) { args.putString("chip", tab.substring(4).toUpperCase()); tab = "buy"; }
        args.putString("tab", tab);
        send(p, args, "", true, true);
    }

    private static void ensure(ServerPlayer p) {
        EconData d = EconData.get(p.server);
        d.name(p);
        if (!d.hasAccount(p.getUUID())) { d.bal.put(p.getUUID(), EconData.START_BALANCE); d.log(p.getUUID(), "D0  +$1,000  Welcome bonus"); d.setDirty(); }
    }

    // ------------------------------------------------------------------ actions

    private static final class Res { String msg = ""; boolean ok = true; Res(String m, boolean ok) { msg = m; this.ok = ok; } }
    private static Res bad(String m) { return new Res(m, false); }
    private static Res good(String m) { return new Res(m, true); }

    static void act(ServerPlayer p, String action, CompoundTag a) {
        ensure(p);
        Res r = null;
        if (!action.equals("close") && ctx(p).inPerson() && Hooks.isWanted.is(p)) {
            send(p, a, "Wanted: the shops here refuse to deal with you.", false, false);
            return;
        }
        try {
            switch (action) {
                case "close" -> { CTX.remove(p.getUUID()); return; }
                case "buy" -> r = doBuy(p, a);
                case "sell" -> r = doSell(p, a);
                case "sellall" -> r = doSellAll(p);
                case "bid" -> r = doBid(p, a, true);
                case "client_accept" -> { String e = net.indcomplex.clients.ClientOrders.accept(p.server, p, net.indcomplex.clients.ClientOrders.seller(p), p.getUUID(), p.getGameProfile().getName(), a.getString("customer")); r = e == null ? good("Order accepted. It is in your contracts.") : bad(e); }
                case "client_cancel" -> { String e = net.indcomplex.clients.ClientOrders.cancel(p.server, p.getUUID(), a.getInt("cid")); r = e == null ? good("Order dropped.") : bad(e); }
                case "deliver" -> r = doDeliver(p, a);
                case "list" -> r = doList(p, a);
                case "xbuy" -> r = doXBuy(p, a);
                case "xcancel" -> r = doXCancel(p, a);
                case "withdraw" -> r = doWithdraw(p, a);
                case "sbuy" -> { String e = Stocks.buy(p, a.getString("id"), a.getInt("n")); r = e == null ? good("Bought " + Math.max(1, a.getInt("n")) + " " + StockData.ticker(a.getString("id")) + ".") : bad(e); if (e == null) Bank.cash(p); }
                case "ssell" -> { String e = Stocks.sell(p, a.getString("id"), a.getInt("n")); r = e == null ? good("Sold " + StockData.ticker(a.getString("id")) + " shares.") : bad(e); if (e == null) Bank.cash(p); }
                case "hire" -> r = doHire(p);
                default -> { }
            }
        } catch (Exception ex) { IndComplex.LOG.error("econ action {} failed", action, ex); r = bad("Something went wrong."); }
        send(p, a, r == null ? "" : r.msg, r == null || r.ok, false);
    }

    private static Ctx ctx(ServerPlayer p) { return CTX.getOrDefault(p.getUUID(), new Ctx("", false, java.util.Set.of())); }
    private static boolean offers(Ctx c, String sup, String id) { return c.stall().isEmpty() || net.indcomplex.stores.StallGoods.stocks(c.stall(), sup, id); }
    private static long price(Ctx c, String sup, String id, long day, int qty) {
        long u = Catalog.unit(sup, id, day, qty);
        return c.stall().isEmpty() ? u : Math.max(u, net.indcomplex.stores.StallGoods.floor(id, day));
    }

    /** Price factor: online +10% shipping (free with comms perk), in person -5%. */
    private static double factor(ServerPlayer p, Ctx c) {
        if (c.inPerson()) return 0.95 * net.indcomplex.factions.Embassy.shopMul(p, c.company());
        double closure = MarketEvents.has(Bank.day(p.server), MarketEvents.Type.PORT_CLOSURE) ? 0.15 : 0;
        return (Hooks.hasPerk.has(p, "comms") ? 1.0 : 1.10) + closure;
    }
    private static boolean available(EconData d, ServerPlayer p, Ctx c, String sup) {
        if (c.inPerson()) return sup.equals(c.company()) || !c.stall().isEmpty();
        return !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup) && d.isKnown(p.getUUID(), sup);
    }

    public static String stallTest(ServerPlayer p, String nation) {
        ensure(p);
        var stall = net.indcomplex.stores.StallGoods.kinds(p, nation);
        Ctx c = new Ctx(nation, true, stall);
        CTX.put(p.getUUID(), c);
        long day = Bank.day(p.server);
        double f = 0.95 * 0.92;   // the cheapest anyone pays in person: a citizen
        int items = 0, loops = 0;
        String first = null, shop = null;
        for (String id : Catalog.catalog(day)) for (String sup : Catalog.suppliers()) {
            if (stall.isEmpty() || !Catalog.sells(sup, id, day) || !offers(c, sup, id)) continue;
            items++;
            long pay = Math.round(price(c, sup, id, day, 64) * f);
            for (Companies.Company co : Companies.ALL.values()) for (var b : Prices.bids(id, day, ItemStack.EMPTY, co.id())) if (b.unit() > pay) { loops++; net.indcomplex.IndComplex.LOG.info("stalltest: LOOP {} pay {} sells for {} to {}", id, pay, b.unit(), co.id()); }
            if (first == null) { first = id; shop = sup; }
        }
        String out = nation + " " + stall + ": " + items + " offers, " + loops + " money loops";
        if (first == null) return out;
        Item item = Prices.item(first);
        long before = Bank.balance(p);
        int had = p.getInventory().countItem(item);
        CompoundTag a = new CompoundTag();
        a.putString("item", first); a.putString("sup", shop); a.putInt("qty", 1);
        Res r = doBuy(p, a);
        return out + "; " + r.msg + " money " + before + " -> " + Bank.balance(p) + ", " + first + " in inventory " + had + " -> " + p.getInventory().countItem(item);
    }

    private static Res doBuy(ServerPlayer p, CompoundTag a) {
        EconData d = EconData.get(p.server);
        Ctx c = ctx(p);
        long day = Bank.day(p.server);
        String id = a.getString("item"), sup = a.getString("sup");
        int qty = Math.max(1, Math.min(2304, a.getInt("qty")));
        if (!Prices.priced(id) || Companies.get(sup) == null) return bad("Unknown item.");
        if (!available(d, p, c, sup)) return bad("You haven't met that supplier yet.");
        if (!Catalog.sells(sup, id, day) || !offers(c, sup, id) || price(c, sup, id, day, 1) <= 0) return bad("They don't stock that today.");   // no price (metal nuggets): not for sale
        if (d.tier(p.getUUID()) < Catalog.tierReq(sup)) return bad("Needs " + EconData.TIER_NAMES[Catalog.tierReq(sup)] + " reputation.");
        if (Prices.cat(id).equals(Prices.MACHINE)) qty = Math.min(qty, 4);
        long total = Math.round(price(c, sup, id, day, qty) * (double) qty * factor(p, c));
        Item item = Prices.item(id);
        String name = Prices.nice(id);
        if (!Bank.charge(p, total, "Bought " + qty + "x " + name)) return bad("Not enough money: need " + Money.fmt(total) + ".");
        int left = qty;
        List<ItemStack> out = new ArrayList<>();
        while (left > 0) { int n = Math.min(left, new ItemStack(item).getMaxStackSize()); out.add(net.indcomplex.machine.ListPaid.stamp(new ItemStack(item, n), total / qty)); left -= n; }
        Hooks.deliver.deliver(p, out, Companies.get(sup).name());
        if (total >= 500) Contracts.award(sup, 1);
        Bank.cash(p);
        return good("Bought " + qty + "x " + name + " for " + Money.fmt(total) + " from " + Companies.get(sup).name() + ".");
    }

    public static void sellSlot(ServerPlayer p, int slot) {
        CompoundTag a = new CompoundTag();
        a.putInt("slot", slot); a.putString("item", Prices.idOf(p.getInventory().getItem(slot).getItem())); a.putInt("count", 0);
        doSell(p, a);
    }

    private static List<Prices.Bid> bids(ServerPlayer p, String id, long day, ItemStack s, String company) {
        List<Prices.Bid> l = new ArrayList<>(Prices.bids(id, day, s, company));
        l.removeIf(b -> net.indcomplex.factions.Sides.refuses(p, b.company()));
        return l;
    }

    private static Res doSell(ServerPlayer p, CompoundTag a) {
        Ctx c = ctx(p);
        int slot = a.getInt("slot");
        if (slot < 0 || slot >= 36) return bad("Bad slot.");
        ItemStack s = p.getInventory().getItem(slot);
        String id = a.getString("item");
        if (s.isEmpty() || !Prices.idOf(s.getItem()).equals(id)) return bad("Item moved: try again.");
        var bids = bids(p, id, Bank.day(p.server), s, c.inPerson() ? c.company() : "");
        if (bids.isEmpty()) return bad(c.inPerson() ? "They aren't buying that." : "Nobody is buying that.");
        int n = a.getInt("count") <= 0 ? s.getCount() : Math.min(a.getInt("count"), s.getCount());
        var best = bids.get(0);
        long day = Bank.day(p.server), baseP = satBase(id);
        double cur = Saturation.mult(id, day, baseP);
        long pay = payFor(best, id, day, n);
        if (pay < 1) return bad("That isn't worth a dollar yet: sell a bigger stack.");
        Saturation.record(id, day, n);
        var after = Prices.bids(id, day, s, c.inPerson() ? c.company() : "");
        net.indcomplex.IndComplex.LOG.info("sat-sell {} x{}: best bid before {} after {} (paid {})", id, n, best.unit(), after.isEmpty() ? -1 : after.get(0).unit(), pay);
        String name = Prices.nice(id);
        s.shrink(n);
        Bank.deposit(p, pay, "Sold " + n + "x " + name);
        String land = net.indcomplex.factions.Sides.nationOf(best.company());   // 043 sides
        if (land != null) { if (net.indcomplex.factions.Sides.isArms(id)) net.indcomplex.factions.Sides.arms(p, land, pay, "Arms sold to " + Companies.get(best.company()).name()); else net.indcomplex.factions.Sides.civil(p, land, pay); }
        Bank.cash(p);
        return good("Sold " + n + "x " + name + " to " + Companies.get(best.company()).name() + " for " + Money.fmt(pay) + ".");
    }

    /** 040 parity: what the best everyday buyer pays today for n out of this stack, as a sale from the backpack; 0 = nobody buys. */
    public static long worth(ItemStack s, int n, long day) {
        String id = Prices.idOf(s.getItem());
        var bids = Prices.bids(id, day, s, "");
        return bids.isEmpty() ? 0 : Math.max(0, payFor(bids.get(0), id, day, n));
    }

    private static long satBase(String id) { return id.startsWith("minecraft:") ? Math.max(1, Math.round(Prices.vanillaValue(id))) : Prices.base(id); }
    /** What n units pay at this bid: the day's average as the price slips, whole dollars. */
    private static long payFor(Prices.Bid best, String id, long day, int n) {
        long baseP = satBase(id);
        double v = best.exact() / Saturation.mult(id, day, baseP) * Saturation.batchMult(id, day, baseP, n) * n;
        long pay = id.startsWith("minecraft:") ? (long) Math.floor(v + 1e-6) : Math.round(v);
        return (long) Math.min(pay, Math.floor(PriceRules.cap(id, day) * n + 1e-6));   // rounding never lifts a batch over the shop-price cap
    }
    /** True for the plain stackable Minecraft items the "sell all" button takes (never tools, armor, or anything named or enchanted). */
    private static boolean bulkItem(ItemStack s) {
        return !s.isEmpty() && Prices.idOf(s.getItem()).startsWith("minecraft:") && s.getMaxStackSize() > 1 && !s.isEnchanted() && !s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
    }
    /** Sells every plain Minecraft material in the backpack rows (not the hotbar) to the best buyer. */
    private static Res doSellAll(ServerPlayer p) {
        Ctx c = ctx(p);
        long day = Bank.day(p.server), total = 0; int stacks = 0, units = 0;
        Map<String, Integer> count = new java.util.LinkedHashMap<>();
        for (int i = 9; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (bulkItem(s)) count.merge(Prices.idOf(s.getItem()), s.getCount(), Integer::sum); }
        for (var e : count.entrySet()) {
            String id = e.getKey(); int n = e.getValue();
            var bids = bids(p, id, day, ItemStack.EMPTY, c.inPerson() ? c.company() : "");
            if (bids.isEmpty()) continue;
            long pay = payFor(bids.get(0), id, day, n);
            if (pay < 1) continue;
            Saturation.record(id, day, n);
            for (int i = 9; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (bulkItem(s) && Prices.idOf(s.getItem()).equals(id)) { stacks++; p.getInventory().setItem(i, ItemStack.EMPTY); } }
            total += pay; units += n;
        }
        if (units == 0) return bad("Nothing to sell in your backpack rows (the hotbar is left alone).");
        Bank.deposit(p, total, "Sold " + units + " materials");
        Bank.cash(p);
        net.indcomplex.IndComplex.LOG.info("sell-all {}: {} items in {} stacks for {}", p.getGameProfile().getName(), units, stacks, total);
        return good("Sold " + units + " items (" + stacks + " stacks) for " + Money.fmt(total) + ".");
    }

    private static Res doBid(ServerPlayer p, CompoundTag a, boolean own) {
        EconData d = EconData.get(p.server);
        ContractBoard b = ContractBoard.get(p.server);
        var k = b.find(a.getInt("cid"));
        long now = Bank.now(p.server);
        if (k == null || k.kind == ContractBoard.QUICK || k.state != ContractBoard.S_BIDDING || now >= k.closeAt) return bad("Bidding is closed.");
        if (d.tier(p.getUUID()) < k.tier) return bad("Needs " + EconData.TIER_NAMES[k.tier] + " reputation.");
        if (!OrderPay.offered(p.server, p, k)) return bad("You need the machine that makes " + Prices.nice(k.item) + " before you can bid on it.");
        if (!OrderSlots.need(p.server, p, k).isEmpty()) return bad(OrderSlots.need(p.server, p, k) + ".");
        String locked = net.indcomplex.progress.Certified.refuseBid(p, k);
        if (locked != null) return bad(locked);
        long amt = a.getLong("amount");
        if (amt < 1) return bad("Enter your bid in dollars.");
        if (amt > k.budget) return bad("Bid can't exceed the budget " + Money.fmt(k.budget) + ".");
        k.bids.put(p.getUUID(), amt);
        k.bidderNames.put(p.getUUID(), p.getGameProfile().getName());
        b.setDirty();
        String payerBiz = net.indcomplex.business.Business.payerOf(p);
        if (own && payerBiz != null && !payerBiz.isEmpty()) {
            net.indcomplex.manage.ManageData md = net.indcomplex.manage.ManageData.get(p.server);
            if (md.contracts.putIfAbsent(k.id, "b:" + payerBiz) == null) {
                md.own.add(k.id);
                md.setDirty();
            }
        }
        return good("Sealed bid of " + Money.fmt(amt) + " placed. Lowest bid wins at close.");
    }

    /** The player's own bid button for the manager: null = placed, else why not. */
    public static String staffBid(ServerPlayer p, int cid, long amount) {
        CompoundTag a = new CompoundTag();
        a.putInt("cid", cid);
        a.putLong("amount", amount);
        Res r = doBid(p, a, false);
        return r.ok ? null : r.msg;
    }

    public static String checkDeliver(ServerPlayer p, int cid) {
        CompoundTag a = new CompoundTag();
        a.putInt("cid", cid);
        Res r = doDeliver(p, a);
        return r.ok ? null : r.msg;
    }

    private static Res doDeliver(ServerPlayer p, CompoundTag a) {
        EconData d = EconData.get(p.server);
        ContractBoard b = ContractBoard.get(p.server);
        var k = b.find(a.getInt("cid"));
        if (k == null) return bad("Contract is gone.");
        boolean quick = k.kind == ContractBoard.QUICK && k.state == ContractBoard.S_BIDDING;
        if (quick && !net.indcomplex.factions.Sides.frozen(p, k.issuer).isEmpty()) return bad(net.indcomplex.factions.Sides.frozen(p, k.issuer) + ".");   // 043 sides
        boolean mine = (k.state == ContractBoard.S_AWARDED) && p.getUUID().equals(k.winner);
        if (!quick && !mine) return bad("Nothing to deliver for that contract.");
        if (net.indcomplex.ship.Ship.inTransit(p.server, k.id)) return bad("A shipment for this contract is already on its way.");
        if (k.kind == ContractBoard.EXPORT) return bad("Place an Export Dock (Market: Bayside Shipyard) and right-click it with the goods.");
        if (k.kind == ContractBoard.ORBITAL) return bad("Orbital contract: launch the satellite on a rocket to complete it.");
        if (quick && d.tier(p.getUUID()) < k.tier) return bad("Needs more reputation.");
        if (k.launchOnly) return bad("Build her at your shipyard and launch her there: that delivers the order.");
        // 043 defense_industry: country defense contracts require company-built origin mark & strict bloc match
        if (net.indcomplex.defense.industry.DefenseContracts.ours(k)) {
            var res = net.indcomplex.defense.industry.DefenseContracts.deliver(p, k);
            return res.ok() ? good(res.message()) : bad(res.message());
        }
        if (!k.mark.isEmpty()) {
            int n = net.indcomplex.progress.Certified.count(p, k);
            if (n < k.qty) return bad("You have " + n + " of " + k.qty + " inspected " + Prices.nice(k.item) + " (grade B or better).");
            net.indcomplex.progress.Certified.take(p, k);
            Contracts.complete(p, k);
            b.setDirty();
            return good("Delivered! Paid " + Money.fmt(k.winBid) + ".");
        }
        if (Contracts.onlyUsed(p, k.item, k.minGrade, k.qty)) return bad(Contracts.USED);
        if (FabMade.item(k.item) && k.minGrade >= 0 && Contracts.count(p, k.item, k.minGrade) < k.qty)
            return bad("You have " + Contracts.count(p, k.item, k.minGrade) + " of " + k.qty + " " + Prices.nice(k.item) + " that count. " + FabMade.ONLY_NEW);
        if (PharmaOrders.medicine(k.item) && Contracts.count(p, k.item, k.minGrade) < k.qty)
            return bad("You have " + Contracts.count(p, k.item, k.minGrade) + " of " + k.qty + " " + Prices.nice(k.item) + " that count. " + PharmaOrders.ONLY_NEW);
        if (Contracts.count(p, k.item, k.minGrade) < k.qty) return bad("You need " + k.qty + "x " + Prices.nice(k.item) + (k.minGrade >= 0 ? " (grade " + "ABC".charAt(k.minGrade) + " or better, inspected)" : "") + " in your inventory.");
        k.own = Contracts.take(p, k.item, k.minGrade, k.qty);
        long paid = (k.kind == ContractBoard.QUICK ? k.budget : k.winBid) + net.indcomplex.clients.ClientOrders.extra(p.server, k);
        Contracts.complete(p, k);
        b.setDirty();
        return good("Delivered! Paid " + Money.fmt(paid) + ".");
    }

    private static Res doList(ServerPlayer p, CompoundTag a) {
        ContractBoard b = ContractBoard.get(p.server);
        int slot = a.getInt("slot");
        if (slot < 0 || slot >= 36) return bad("Pick an item first.");
        ItemStack s = p.getInventory().getItem(slot);
        if (s.isEmpty() || !Prices.idOf(s.getItem()).equals(a.getString("item"))) return bad("Item moved: try again.");
        long price = a.getLong("price");
        if (price < 1 || price > 100_000_000L) return bad("Enter a price in dollars.");
        int n = a.getInt("count") <= 0 ? s.getCount() : Math.min(a.getInt("count"), s.getCount());
        int mineCount = 0;
        for (var l : b.listings) if (l.seller.equals(p.getUUID())) mineCount++;
        if (mineCount >= 12) return bad("You already have 12 listings.");
        var l = new ContractBoard.Listing();
        l.id = b.nextListing++; l.seller = p.getUUID(); l.sellerName = p.getGameProfile().getName();
        l.stack = s.copyWithCount(n); l.price = price; l.listedAt = Bank.now(p.server);
        s.shrink(n);
        b.listings.add(l); b.setDirty();
        return good("Listed " + n + "x " + Prices.nice(a.getString("item")) + " for " + Money.fmt(price) + " (5% fee when sold).");
    }

    private static Res doXBuy(ServerPlayer p, CompoundTag a) {
        ContractBoard b = ContractBoard.get(p.server);
        var l = b.findListing(a.getInt("lid"));
        if (l == null) return bad("Already sold.");
        if (l.seller.equals(p.getUUID())) return bad("That's your own listing.");
        String name = Prices.nice(Prices.idOf(l.stack.getItem()));
        if (!Bank.charge(p, l.price, "Exchange: " + l.stack.getCount() + "x " + name)) return bad("Not enough money: need " + Money.fmt(l.price) + ".");
        long net = l.price - Math.round(l.price * 0.05);
        Bank.pay(p.server, l.seller, net, "Exchange sale: " + l.stack.getCount() + "x " + name);
        Bank.tell(p.server, l.seller, p.getGameProfile().getName() + " bought your " + l.stack.getCount() + "x " + name + ": +" + Money.fmt(net) + ".", false);
        Hooks.deliver.deliver(p, List.of(l.stack), l.sellerName);
        b.listings.remove(l); b.setDirty();
        Bank.cash(p);
        return good("Bought " + name + " for " + Money.fmt(l.price) + ".");
    }

    private static Res doXCancel(ServerPlayer p, CompoundTag a) {
        ContractBoard b = ContractBoard.get(p.server);
        var l = b.findListing(a.getInt("lid"));
        if (l == null || !l.seller.equals(p.getUUID())) return bad("Not your listing.");
        Bank.give(p, l.stack);
        b.listings.remove(l); b.setDirty();
        return good("Listing cancelled, item returned.");
    }

    public static final long GUARD_PRICE = 1500;
    private static Res doHire(ServerPlayer p) {
        EconData d = EconData.get(p.server);
        if (d.tier(p.getUUID()) < 1) return bad("Ironclad needs Job Shop reputation to take you on.");
        if (!Bank.charge(p, GUARD_PRICE, "Ironclad guard contract")) return bad("A guard contract costs " + Money.fmt(GUARD_PRICE) + ".");
        var g = Hooks.spawnGuard.spawn(p.serverLevel(), p.blockPosition(), p.getUUID(), "home");
        if (g == null) { Bank.deposit(p, GUARD_PRICE, "Refund: no guard available"); return bad("Ironclad has no guards available here yet (refunded)."); }
        Bank.cash(p);
        return good("A guard now protects you and your property. Contract " + Money.fmt(GUARD_PRICE) + ".");
    }

    private static Res doWithdraw(ServerPlayer p, CompoundTag a) {
        int denom = a.getInt("denom"), n = Math.max(1, Math.min(64, a.getInt("n")));
        var it = Economy.BANKNOTES.get(denom);
        if (it == null) return bad("Bad banknote.");
        long total = (long) denom * n;
        if (!Bank.charge(p, total, "Withdrew " + n + "x $" + denom)) return bad("Not enough money.");
        Bank.give(p, new ItemStack(it.get(), n));
        Bank.cash(p);
        return good("Withdrew " + n + "x " + Money.fmt(denom) + " banknote" + (n > 1 ? "s" : "") + ".");
    }

    // ------------------------------------------------------------------ state snapshot

    static void send(ServerPlayer p, CompoundTag args, String msg, boolean ok, boolean open) {
        PacketDistributor.sendToPlayer(p, new StatePayload(state(p, args, msg, ok, open)));
    }

    private static ListTag list() { return new ListTag(); }

    private static final String STORE = "hartmann_machine_tools";
    private static long walkDay = Long.MIN_VALUE;
    private static final Map<String, String> WALK = new java.util.HashMap<>();   // item -> shops that only sell it over their own counter

    private static ListTag away(EconData d, ServerPlayer p, long day, ListTag buy) {
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (Tag e : buy) listed.add(((CompoundTag) e).getString("id"));
        if (day != walkDay) { walkDay = day; WALK.clear(); }
        ListTag out = list();
        for (String id : Prices.allIds()) {
            if (listed.contains(id)) continue;
            List<String> unmet = Catalog.suppliers().stream().filter(s -> !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(s) && Catalog.sells(s, id, day) && !d.isKnown(p.getUUID(), s)).toList();
            String note;
            boolean walk = unmet.isEmpty();
            if (!walk) note = unmet.contains(STORE) ? "Sold by Hartmann Machine Tools, you haven't met them yet: visit the Hartmann Machine Store in town once."
                    : "Sold by " + names(unmet.stream().map(s -> Companies.get(s).name()).toList()) + ", you haven't met them yet: meet their rep in town.";
            else note = WALK.computeIfAbsent(id, k -> {
                List<String> at = net.indcomplex.core.Shops.IN_PERSON_ONLY.stream().filter(s -> !s.equals("test_bazaar") && Companies.get(s) != null && Catalog.sells(s, k, day)).sorted().map(EconNet::where).distinct().toList();
                return at.isEmpty() ? "" : "Only sold in person: " + names(at) + ".";
            });
            if (note.isEmpty()) continue;
            CompoundTag e = new CompoundTag();
            e.putString("id", id); e.putString("note", note); e.putBoolean("walk", walk);
            out.add(e);
        }
        return out;
    }
    private static String names(List<String> n) { return n.size() == 1 ? n.get(0) : n.get(0) + " or " + n.get(1) + (n.size() > 2 ? " (and others)" : ""); }
    /** A nation shop by its kind and the towns that have it; any other counter by its name. */
    private static String where(String sup) {
        String name = Companies.get(sup).name();
        for (net.indcomplex.factions.Nation n : net.indcomplex.factions.Nation.list()) {
            if (sup.equals(n.id())) return name + " quartermaster";
            if (!sup.startsWith(n.id() + "_")) continue;
            String towns = switch (sup.substring(n.id().length() + 1)) {
                case "general", "food", "builders" -> "market"; case "ore", "tools" -> "mining"; case "fish", "shipping", "chandler" -> "port";
                case "machines", "scrap", "metals" -> "industrial"; case "seeds", "farmstand" -> "farming"; default -> "black market";
            };
            return name.substring(n.adjective().length() + 1) + " in " + towns + " towns";
        }
        return name;
    }

    static CompoundTag state(ServerPlayer p, CompoundTag args, String msg, boolean ok, boolean open) {
        EconData d = EconData.get(p.server);
        ContractBoard board = ContractBoard.get(p.server);
        UUID me = p.getUUID();
        Ctx c = ctx(p);
        long now = Bank.now(p.server), day = now / ContractBoard.DAY;
        CompoundTag t = new CompoundTag();
        t.putBoolean("open", open);
        t.putString("tab", args.getString("tab"));
        t.putString("chip", args.getString("chip"));
        t.putString("msg", msg); t.putBoolean("ok", ok);
        t.putLong("bal", d.balance(me));
        int rep = d.rep(me), tier = d.tier(me);
        t.putInt("rep", rep); t.putInt("tier", tier);
        t.putInt("nextRep", tier + 1 < EconData.TIER_REP.length ? EconData.TIER_REP[tier + 1] : -1);
        t.putInt("curRep", EconData.TIER_REP[tier]);
        t.putLong("day", day);
        t.putString("ctx", c.company()); t.putBoolean("person", c.inPerson());
        double f = factor(p, c);
        t.putInt("shipPct", (int) Math.round((f - 1) * 100));
        ListTag hist = list();
        for (String h : d.hist.getOrDefault(me, List.of())) hist.add(StringTag.valueOf(h));
        t.put("hist", hist);

        // buy list: items at least one available supplier stocks
        ListTag buy = list();
        for (String id : Catalog.catalog(day)) {
            long best = Long.MAX_VALUE; int n = 0;
            for (String sup : Catalog.suppliers()) {
                if (!Catalog.sells(sup, id, day) || !available(d, p, c, sup) || !offers(c, sup, id) || price(c, sup, id, day, 1) <= 0) continue;
                n++; best = Math.min(best, price(c, sup, id, day, 1));
            }
            if (n == 0) continue;
            CompoundTag e = new CompoundTag();
            e.putString("id", id); e.putString("cat", Prices.cat(id)); e.putLong("from", Math.round(best * f)); e.putInt("n", n);
            buy.add(e);
        }
        t.put("buy", buy);
        // machines only a supplier the player has not met sells are left off the list: say how many and where to go
        int more = 0; boolean oneStore = true;
        if (!c.inPerson()) for (String id : Catalog.catalog(day)) {
            if (!Prices.cat(id).equals(Prices.MACHINE)) continue;
            List<String> s = Catalog.suppliers().stream().filter(x -> Catalog.sells(x, id, day) && price(c, x, id, day, 1) > 0 && !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(x) && Companies.get(x).kind() == Companies.Kind.SUPPLIER).toList();
            if (!s.isEmpty() && s.stream().noneMatch(x -> d.isKnown(p.getUUID(), x))) { more++; if (!s.contains(STORE)) oneStore = false; }
        }
        if (more > 0) t.putString("moreMachines", "+" + more + " more machines: " + (oneStore ? "visit the Hartmann Machine Store in town once" : "meet their reps in town"));

        if (!c.inPerson() && args.getBoolean("find")) t.put("away", away(d, p, day, buy));

        // ranked quotes for the selected item
        String qi = args.getString("item");
        if (!qi.isEmpty() && Prices.priced(qi)) {
            int qty = Math.max(1, Math.min(2304, args.getInt("qty")));
            if (Prices.cat(qi).equals(Prices.MACHINE)) qty = Math.min(qty, 4);
            CompoundTag q = new CompoundTag();
            q.putString("id", qi); if (qty != args.getInt("qty")) q.putInt("qty", qty);   // only when clamped: the client writes it back into the box, which undid the +, - and preset buttons
            List<CompoundTag> rows = new ArrayList<>();
            int hidden = 0;
            for (String sup : Catalog.suppliers()) {
                if (!Catalog.sells(sup, qi, day) || !offers(c, sup, qi) || price(c, sup, qi, day, 1) <= 0) continue;
                if (!available(d, p, c, sup)) { if (!c.inPerson() && !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup) && Catalog.suppliers().contains(sup) && Companies.get(sup).kind() == Companies.Kind.SUPPLIER) hidden++; continue; }
                long unit = price(c, sup, qi, day, qty);
                CompoundTag r = new CompoundTag();
                r.putString("sup", sup); r.putString("name", Companies.get(sup).name());
                r.putLong("unit", Math.round(unit * f)); r.putLong("total", Math.round(unit * (double) qty * f));
                r.putInt("tierReq", Catalog.tierReq(sup));
                rows.add(r);
            }
            rows.sort(Comparator.comparingLong(r -> r.getLong("total")));
            ListTag rl = list(); rows.forEach(rl::add);
            q.put("rows", rl); q.putInt("hidden", hidden);
            t.put("quotes", q);
        }

        // inventory (for sell + exchange)
        ListTag inv = list();
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty()) continue;
            String id = Prices.idOf(s.getItem());
            CompoundTag e = new CompoundTag();
            e.putInt("slot", i); e.putString("id", id); e.putInt("count", s.getCount());
            Integer g = s.get(Machines.GRADE.get());
            e.putInt("g", g == null || s.getItem() instanceof net.indcomplex.pharma.MedItem ? -1 : g);
            e.putBoolean("insp", Boolean.TRUE.equals(s.get(Machines.INSPECTED.get())));
            if (Prices.priced(id)) { long mk = Prices.base(id), say = PriceRules.suggested(id, mk, day); if (net.indcomplex.machine.ListPaid.covers(s)) say = Math.min(say, PriceRules.value(s));
                if (say < mk) e.putLong("worth", say); }
            var bids = bids(p, id, day, s, c.inPerson() ? c.company() : "");
            if (!bids.isEmpty()) {
                if (net.indcomplex.factions.Sides.isArms(id)) { String warn = net.indcomplex.factions.Sides.warning(p, net.indcomplex.factions.Sides.nationOf(bids.get(0).company()), payFor(bids.get(0), id, day, s.getCount())); if (!warn.isEmpty()) e.putString("warn", warn); }   // 043 sides
                e.putLong("unit", bids.get(0).unit()); e.putLong("uc", Math.round(bids.get(0).exact() * 100)); e.putBoolean("bulk", i >= 9 && bulkItem(s)); e.putString("buyer", Companies.get(bids.get(0).company()).name());
                if (bids.size() > 1) { e.putLong("unit2", bids.get(1).unit()); e.putString("buyer2", Companies.get(bids.get(1).company()).name()); }
            }
            inv.add(e);
        }
        t.put("inv", inv);

        // contracts
        ListTag cons = list();
        List<ContractBoard.Contract> sorted = new ArrayList<>(board.contracts);
        sorted.removeIf(k -> c.inPerson() && Companies.get(c.company()) != null && Companies.get(c.company()).kind() == Companies.Kind.ISSUER && !k.issuer.equals(c.company()));
        sorted.removeIf(k -> !OrderPay.offered(p.server, p, k));
        sorted.sort(Comparator.comparingInt((ContractBoard.Contract k) -> rank(k, me)).thenComparingInt(k -> k.tier).thenComparingInt(k -> k.id));
        java.util.Set<String> can = CanMake.items(p.server, p);
        for (var k : sorted) {
            CompoundTag e = new CompoundTag();
            e.putInt("cid", k.id); e.putInt("kind", k.kind); e.putInt("state", k.state);
            e.putString("issuer", k.issuer); e.putString("item", k.item); e.putInt("qty", k.qty); e.putInt("minG", k.minGrade);
            e.putLong("budget", k.budget); e.putInt("tier", k.tier);
            e.putString("sec", ContractSections.of(k.item));
            String need = OrderSlots.need(p.server, p, k);
            if (!need.isEmpty()) e.putString("need", need);
            var maker = net.indcomplex.arms.DefCo.get(k.issuer);   // 043 sides: who will be angry, for the same value the delivery counts
            if (maker != null && k.state <= ContractBoard.S_AWARDED) { String warn = net.indcomplex.factions.Sides.warning(p, maker.nation(), Math.min(k.state == ContractBoard.S_AWARDED ? k.winBid : k.budget, Math.round(Prices.base(k.item) * k.qty * 1.6))); if (!warn.isEmpty()) e.putString("warn", warn); }
            if (PharmaOrders.medicine(k.item)) e.putBoolean("med", true);
            if (FabMade.item(k.item) && k.minGrade >= 0) e.putBoolean("fab", true);
            e.putBoolean("can", OrderPay.ship(k.item) != null ? need.isEmpty() : can.contains(k.item));
            e.putLong("closeIn", k.closeAt - now); e.putLong("delIn", k.deliverBy - now);
            e.putLong("my", k.bids.getOrDefault(me, -1L));
            e.putInt("have", Contracts.count(p, k.item, k.minGrade));
            if (Contracts.onlyUsed(p, k.item, k.minGrade, k.qty)) e.putBoolean("used", true);
            e.putString("win", k.winnerName); e.putLong("wbid", k.winBid);
            e.putBoolean("mine", me.equals(k.winner));
            if (net.indcomplex.chain.ChainNet.canOpen(p, k)) e.putBoolean("chain", true);
            e.putInt("rivals", ContractBoard.rivalBids(k).size());
            e.putInt("rep", Contracts.repGain(k));
            e.putInt("deliv", k.delivered); e.putBoolean("rush", k.rush);
            if (k.state == ContractBoard.S_LOADED) e.putLong("shipIn", k.closeAt - now);
            if (!k.mark.isEmpty()) {
                e.putString("mark", net.indcomplex.progress.Certified.markName(k.mark));
                e.putInt("have", net.indcomplex.progress.Certified.count(p, k));
                String no = net.indcomplex.progress.Certified.refuseBid(p, k);
                if (no != null && k.state == ContractBoard.S_BIDDING) e.putString("need", no);
            }
            net.indcomplex.clients.ClientView.row(k, e);
            cons.add(e);
        }
        t.put("contracts", cons);
        t.put("clients", net.indcomplex.clients.ClientView.state(p));
        t.putLong("shipWait", OrderSlots.msToNextSlot(p.server, false));
        t.putLong("airWait", OrderSlots.msToNextSlot(p.server, true));
        t.putLong("airdefWait", OrderSlots.msToNextSlot(p.server, OrderSlots.Group.AIRDEF));   // 042

        // exchange
        ListTag ex = list();
        for (var l : board.listings) {
            CompoundTag e = new CompoundTag();
            e.putInt("lid", l.id); e.putBoolean("mine", l.seller.equals(me)); e.putString("seller", l.sellerName);
            e.putString("id", Prices.idOf(l.stack.getItem())); e.putInt("count", l.stack.getCount()); e.putLong("price", l.price);
            Integer g = l.stack.get(Machines.GRADE.get());
            e.putInt("g", g == null || l.stack.getItem() instanceof net.indcomplex.pharma.MedItem ? -1 : g);
            e.putLong("market", Prices.base(Prices.idOf(l.stack.getItem())) * l.stack.getCount());
            ex.add(e);
        }
        t.put("exch", ex);

        // events + stock market
        ListTag evs = list();
        for (var e : MarketEvents.active(day)) evs.add(StringTag.valueOf(e.title()));
        t.put("events", evs);
        StockData sd = StockData.get(p.server);
        ListTag stocks = list();
        for (String id : StockData.LISTED) {
            CompoundTag e = new CompoundTag();
            e.putString("id", id); e.putString("tk", StockData.ticker(id)); e.putString("name", Companies.get(id).name());
            e.putDouble("px", sd.price(id)); e.putLong("held", sd.shares(me, id));
            ListTag hl = list(); for (double v : sd.hist.get(id)) hl.add(DoubleTag.valueOf(v));
            e.put("h", hl);
            stocks.add(e);
        }
        t.put("stocks", stocks);
        t.putLong("guard", GUARD_PRICE);
        return t;
    }

    private static int rank(ContractBoard.Contract k, UUID me) {
        if ((k.state == ContractBoard.S_AWARDED || k.state == ContractBoard.S_LOADED) && me.equals(k.winner)) return 0;
        if (k.state == ContractBoard.S_BIDDING && k.kind == ContractBoard.QUICK) return 1;
        if (k.state == ContractBoard.S_BIDDING) return 2;
        if (k.state == ContractBoard.S_AWARDED) return 3;
        return 4;
    }
}
