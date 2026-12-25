/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.managerbuy;

import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.company.CompanyData;
import net.indcomplex.company.CompanyOrders;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.core.Companies;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.MarketEvents;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.MachineType;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import net.indcomplex.group.GroupData;
import net.indcomplex.machine.Job;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.storage.ExportDockBE;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Supplies {
    private Supplies() {}

    /** Ticks from buying to the goods being in the chest. */
    static final long LEAD = 2400;
    private static final long[] STEPS = {0, 1_000, 5_000, 10_000, 25_000, 50_000, 100_000, 250_000, 500_000, 1_000_000, 2_500_000};

    public static boolean on() { return Lanes.on("managerbuy") && Crew.on(); }

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 40 == 13) arrive(e.getServer(), Bank.now(e.getServer()));
        });
        net.indcomplex.core.Checks.add("managerbuy", SupplyCheck::run);
        net.indcomplex.core.Checks.add("crateroom", SupplyCheck::crateroom);
    }

    // ------------------------------------------------------------------ shops
    record Offer(String sup, String shop, long price) {}

    /** Materials, parts and tooling only: never a machine, a vehicle or a weapon. */
    static boolean allowed(Item item) {
        String id = Prices.idOf(item), cat = Prices.cat(id), path = Prices.path(id);
        return Prices.priced(id) && !cat.isEmpty() && !cat.equals(Prices.MACHINE) && !cat.equals("ARMS") && !cat.equals("BOUGHT")   // robots and planes
                && !path.matches("car_.*|.*_truck|.*_robot|.*_drone|.*_plane|.*_sword|manpads.*");
    }

    /** The day the shops' goods and prices are read for: today, or the day a self-check picked (some goods are only on sale on some days). */
    static long testDay = -1;
    static long marketDay(MinecraftServer s) { return testDay >= 0 ? testDay : Bank.day(s); }

    static Offer offer(ServerPlayer boss, UUID owner, Item item, int n) {
        if (!allowed(item)) return null;
        MinecraftServer s = boss.server;
        EconData d = EconData.get(s);
        String id = Prices.idOf(item);
        long day = marketDay(s);
        double factor = (Hooks.hasPerk.has(boss, "comms") ? 1.0 : 1.10) + (MarketEvents.has(day, MarketEvents.Type.PORT_CLOSURE) ? 0.15 : 0);
        Offer best = null;
        for (String sup : Catalog.suppliers()) {
            if (net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup) || !d.isKnown(owner, sup) && !d.isKnown(boss.getUUID(), sup)) continue;
            if (d.tier(boss.getUUID()) < Catalog.tierReq(sup)) continue;
            long u = Catalog.unit(sup, id, day, n);
            if (u <= 0) continue;
            long price = Math.round(u * (double) n * factor);
            if (best == null || price < best.price) best = new Offer(sup, Companies.get(sup).name(), price);
        }
        if (best == null) {   // 040 parity2: base metals never run out for the supply buyer, only the price is higher
            double each = wholesale(id, day);
            if (each > 0) best = new Offer(WHOLESALE, "Metal wholesaler", (long) Math.ceil(each * n * factor));
        }
        return best;
    }

    // 040 parity2: below
    private static final String WHOLESALE = "metal_wholesaler";
    /** Metal -> what it is melted or packed into, "id:how many of the metal one takes": nobody may pay more for that than the metal costs. */
    private static final Map<String, List<String>> METALS = Map.ofEntries(
            Map.entry("minecraft:coal", List.of()),   // every furnace burns it
            Map.entry("minecraft:iron_ingot", List.of("minecraft:iron_block:9", "indcomplex:steel_ingot:1")), Map.entry("minecraft:copper_ingot", List.of("minecraft:copper_block:9")),
            Map.entry("minecraft:gold_ingot", List.of("minecraft:gold_block:9")), Map.entry("indcomplex:steel_ingot", List.of("indcomplex:steel_block:9")),
            Map.entry("indcomplex:aluminum_ingot", List.of("indcomplex:aluminum_block:9")), Map.entry("indcomplex:titanium_ingot", List.of("indcomplex:titanium_block:9")),
            Map.entry("indcomplex:nickel_ingot", List.of("indcomplex:nickel_block:9")), Map.entry("indcomplex:chromium_ingot", List.of("indcomplex:chromium_block:9")),
            Map.entry("indcomplex:raw_bauxite", List.of("indcomplex:aluminum_ingot:0.88")), Map.entry("indcomplex:raw_nickel", List.of("indcomplex:nickel_ingot:0.88")),
            Map.entry("indcomplex:raw_titanium", List.of("indcomplex:titanium_ingot:1")), Map.entry("indcomplex:raw_chromite", List.of("indcomplex:chromium_ingot:1")));

    /** One piece of a base metal when no shop has it: half above list price, and a fifth above what any buyer pays for it or what it is made into. 0 = not such a metal. */
    public static double wholesale(String id, long day) {
        List<String> into = METALS.get(id);
        if (into == null || !Lanes.on("parity2")) return 0;
        double top = Prices.topAny(id, day), base = Prices.base(id);
        if (base <= 0) base = Prices.vanillaValue(id);
        if (base <= 0) return 0;
        for (String x : into) {
            int at = x.lastIndexOf(':');
            top = Math.max(top, Prices.topAny(x.substring(0, at), day) / Double.parseDouble(x.substring(at + 1)));
        }
        return Math.max(base * 1.5, top * 1.2);
    }

    public record Quote(long price, String shop) {}
    public static Quote quote(ServerPlayer boss, UUID owner, Item item, int n) {
        Offer f = n <= 0 ? null : offer(boss, owner, item, n);
        return f == null ? null : new Quote(f.price, f.shop);
    }
    /** Why quote() has nothing. */
    public static String why(MinecraftServer s, Item item) { return source(s, item); }

    /** Why nothing can be bought of it, and where else it comes from. */
    static String source(MinecraftServer s, Item item) {
        String name = Prices.nice(Prices.idOf(item)), id = Prices.idOf(item);
        for (String sup : Catalog.suppliers())
            if (allowed(item) && !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup) && Catalog.sells(sup, id, marketDay(s)))
                return name + ": meet " + Companies.get(sup).name() + " in town first, or bring it yourself.";
        Set<String> by = new LinkedHashSet<>();
        for (MachineType t : MachineType.values())
            if (by.size() < 2 && Jobs.forMachine(t).stream().anyMatch(j -> j.output().get() == item)) by.add(t.display);
        return "No shop on the Market sells " + name + (by.isEmpty() ? ": it comes from your mine, well or an in-person trader." : ": make it on a " + String.join(" or ", by) + ".");
    }

    /** For the self-check: how many lines the manager's shopping list of bought things has. */
    public static int boughtLines(MinecraftServer s, String account) { return SupplyData.get(s).of(account).bought.size(); }
    /** For the self-check: forgets this made-up owner's buying. */
    public static void forget(MinecraftServer s, UUID owner, String account) {
        SupplyData data = SupplyData.get(s);
        data.accounts.remove(account);
        data.parcels.removeIf(x -> x.owner.equals(owner));
        data.setDirty();
    }

    public static String deliveryLine(MinecraftServer s, Order o, Map<Item, Integer> missing, java.util.Collection<String> problems) {
        if (missing.isEmpty() || !problems.isEmpty() || !stopLine(s, o).startsWith("Your manager orders")) return "";
        long now = Bank.now(s), arrive = 0;
        Map<Item, Integer> coming = new HashMap<>();
        for (SupplyData.Parcel p : SupplyData.get(s).parcels) {
            Item i = item(p.item);
            if (!p.owner.equals(o.owner) || !missing.containsKey(i)) continue;
            coming.merge(i, p.count, Integer::sum);
            arrive = Math.max(arrive, p.arrive);
        }
        List<String> here = new ArrayList<>(), later = new ArrayList<>();
        for (var e : missing.entrySet()) {
            String name = Prices.nice(Prices.idOf(e.getKey()));
            int n = Math.min(e.getValue(), coming.getOrDefault(e.getKey(), 0));
            if (n > 0) here.add(n + "x " + name);
            if (n >= e.getValue()) continue;
            if (!allowed(e.getKey()) || Catalog.suppliers().stream().noneMatch(sup -> !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup)
                    && Catalog.unit(sup, Prices.idOf(e.getKey()), marketDay(s), 1) > 0) && wholesale(Prices.idOf(e.getKey()), marketDay(s)) <= 0) return "";
            later.add((e.getValue() - n) + "x " + name);
        }
        String out = Order.WAITING + ":";
        if (!here.isEmpty()) out += " " + String.join(", ", here) + (arrive > now ? ", here in about " + ((arrive - now + 1199) / 1200) + " min." : ", arrived, waiting for room in a chest.");
        if (!later.isEmpty()) out += " Your manager still has to order " + String.join(", ", later) + ".";
        return out;
    }

    public static String stopLine(MinecraftServer s, Order o) {
        if (!on() || !Lanes.on("robotsany")) return "";
        SupplyData data = SupplyData.get(s);
        ManageData m = ManageData.get(s);
        String account = accountOf(m, data, o);
        if (Roster.api.count(s, account, StaffRole.MANAGER) == 0) return "No manager is hired, so nothing is bought for you.";
        ManageData.Account hired = m.accounts.get(account);
        SupplyData.Account a = data.of(account);
        if (hired == null || !hired.auto) return "Your manager is not on automatic, so he buys nothing.";
        if (a.budget <= 0) return "Your manager buys nothing: his supply budget is $0.";
        String held = a.held.get(o.id);
        if (held != null) return "Your manager cannot buy it: " + held.substring(2);
        if (a.spent >= a.budget) return "Your manager has used today's supply budget of " + Money.fmt(a.budget) + ".";
        if (Crew.balance(s, account) <= a.reserve) return "Your manager cannot buy: no money above the " + Money.fmt(a.reserve) + " he keeps.";
        return "Your manager orders what the shops sell.";
    }

    // ------------------------------------------------------------------ whose order
    /** The account an order belongs to: the company offer it was made for, the account its contract was taken for, else the person. */
    static String accountOf(ManageData m, SupplyData data, Order o) {
        String offer = offerOf(m, data, o);
        if (offer != null) return "b:" + offer.substring(0, offer.indexOf('|'));
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        String here = server == null ? null : net.indcomplex.hq.my.PlantDesk.accountOf(server, o);   // 040 parity: made on a facility page
        if (here != null) return here;
        String a = o.contractId < 0 ? null : m.contracts.get(o.contractId);
        return a != null ? a : "p:" + o.owner;
    }

    /** The company offer the order was made for, also after the company's manager has crossed it off. null = none. */
    static String offerOf(ManageData m, SupplyData data, Order o) {
        for (var e : m.made.entrySet()) if (e.getValue() == o.id) return e.getKey();
        return data.offers.get(o.id);
    }

    static long pay(MinecraftServer s, ManageData m, SupplyData data, Order o) {
        if (o.contractId >= 0) {
            ContractBoard.Contract c = ContractBoard.get(s).find(o.contractId);
            return c == null ? 0 : c.kind == ContractBoard.QUICK ? c.budget : c.winBid;
        }
        String offer = offerOf(m, data, o);
        if (offer != null) {
            String[] k = offer.split("\\|");
            for (CompanyOrders.Offer f : CompanyOrders.open(s, k[0])) if (!f.done && String.valueOf(f.day).equals(k[1]) && String.valueOf(f.n).equals(k[2])) return f.pay;
        }
        return 0;
    }

    private static List<UUID> owners(ServerPlayer boss, String account) {
        UUID self = Crew.person(account);
        if (self != null) return List.of(self);
        List<UUID> out = new ArrayList<>();
        BizData.Biz b = BizData.get(boss.server).biz.get(Crew.bizId(account));
        if (b != null) for (UUID u : b.members.keySet()) if (Business.canUse(boss, u)) out.add(u);
        return out;
    }

    // ------------------------------------------------------------------ the round
    private record Want(Order order, OrderManager.Lack lack, ServerLevel level, BlockPos chest, long pay) {}

    /** One look at the account's orders and one lot of buying. boss is online. Returns what was spent. */
    public static long round(ServerPlayer boss, String account) {
        if (!on() || Roster.api.count(boss.server, account, StaffRole.MANAGER) == 0) return 0;
        MinecraftServer s = boss.server;
        SupplyData data = SupplyData.get(s);
        SupplyData.Account a = data.of(account);
        ManageData m = ManageData.get(s);
        OrderManager om = OrderManager.get(s);
        long now = Bank.now(s), day = Bank.day(s);
        if (a.spentDay != day) { a.spentDay = day; a.spent = 0; data.setDirty(); }

        // remembered before the company's manager crosses an ended offer off: its order stays the company's
        m.made.forEach((key, id) -> { if (!key.equals(data.offers.put(id, key))) data.setDirty(); });
        data.offers.keySet().removeIf(id -> { Order o = om.order(id); return o == null || o.state.over(); });

        List<String> said = new ArrayList<>();
        List<Integer> heldNew = new ArrayList<>();
        List<Want> wants = new ArrayList<>();
        Set<Integer> open = new LinkedHashSet<>(), looked = new LinkedHashSet<>();
        for (UUID owner : owners(boss, account)) {
            boolean any = false;
            for (Order o : om.orders(owner)) if (!o.state.over() && accountOf(m, data, o).equals(account)) { open.add(o.id); any = true; }
            if (!any) continue;
            tidy(s, owner);
            if (a.budget <= 0) continue;
            Map<Item, Integer> coming = new HashMap<>();
            for (SupplyData.Parcel p : data.parcels) if (p.owner.equals(owner)) coming.merge(item(p.item), p.count, Integer::sum);
            OrderManager.Shortage sh = om.shortage(owner, coming, i -> offer(boss, owner, i, 1) != null);
            if (sh == null) continue;
            for (Order o : om.orders(owner)) looked.add(o.id);
            for (OrderManager.Lack l : sh.orders()) {
                Order o = om.order(l.order());
                if (o != null && accountOf(m, data, o).equals(account)) wants.add(new Want(o, l, sh.level(), l.chest(), pay(s, m, data, o)));
            }
        }
        // finished and cancelled orders are forgotten
        a.approved.retainAll(open);
        a.paid.keySet().retainAll(open);
        a.held.keySet().retainAll(open);
        // an order that lacks nothing any more waits for nothing
        a.held.keySet().removeIf(id -> looked.contains(id) && wants.stream().noneMatch(w -> w.order.id == id));
        wants.sort(Comparator.comparingLong((Want w) -> w.order.deadline <= 0 ? Long.MAX_VALUE : w.order.deadline).thenComparingInt(w -> w.order.id));

        long total = 0, over = 0;
        Set<Integer> served = new LinkedHashSet<>();
        for (Want w : wants) {
            Order o = w.order;
            Map<Item, Integer> list = new LinkedHashMap<>();
            List<String> cannot = new ArrayList<>();
            for (var e : w.lack.missing().entrySet()) {
                if (Prices.idOf(e.getKey()).equals(o.item)) continue;   // never what the order is to deliver
                if (offer(boss, o.owner, e.getKey(), e.getValue()) == null) cannot.add(source(s, e.getKey()));
                else list.put(e.getKey(), e.getValue());
            }
            if (w.lack.insert() > 0) {
                Item best = null;
                long price = Long.MAX_VALUE;
                for (Item i : List.of(item("indcomplex:carbide_insert"), item("indcomplex:ceramic_insert"), item("indcomplex:cbn_insert"))) {
                    Offer f = i instanceof MachineItems.InsertItem ins && ins.level >= w.lack.insert() ? offer(boss, o.owner, i, 1) : null;
                    if (f != null && f.price < price) { best = i; price = f.price; }
                }
                if (best == null) cannot.add("No shop sells you the cutting insert the order needs.");
                else list.merge(best, 1, Integer::sum);
            }
            if (!w.lack.blockers().isEmpty()) {   // cannot be made: nothing is bought for it
                String why = w.lack.blockers().get(0);
                if (why.startsWith("No machine of yours")) why += ". Nothing is bought for this order.";
                hold(said, heldNew, a, o, "n|" + why, why.startsWith("No machine of yours"));
                continue;
            }
            if (list.isEmpty()) {
                if (cannot.isEmpty()) a.held.remove(o.id); else hold(said, heldNew, a, o, "n|" + cannot.get(0), true);
                continue;
            }
            if (w.chest == null) { hold(said, heldNew, a, o, "n|Put a chest next to the machines, so the supplies have somewhere to go.", true); continue; }
            long cost = 0;
            for (var e : list.entrySet()) cost += offer(boss, o.owner, e.getKey(), e.getValue()).price;
            if (!a.approved.contains(o.id)) {
                long sofar = a.paid.getOrDefault(o.id, 0L);
                if (w.pay == 0 && offerOf(m, data, o) != null) { hold(said, heldNew, a, o, "h|The company offer this order was for has ended.", true); continue; }
                if (w.pay > 0 && sofar + cost > w.pay) { hold(said, heldNew, a, o, "h|Supplies cost " + Money.fmt(sofar + cost) + " and the order pays " + Money.fmt(w.pay) + ".", true); continue; }
                if (o.deadline > 0 && now + LEAD > o.deadline) { hold(said, heldNew, a, o, "h|Supplies (" + Money.fmt(cost) + ") would arrive after the deadline.", true); continue; }
            }
            if (cannot.isEmpty()) a.held.remove(o.id); else hold(said, heldNew, a, o, "n|" + cannot.get(0), true);
            for (var e : list.entrySet()) {
                int n = e.getValue();
                long room = Math.max(0, Math.min(a.budget - a.spent, Crew.balance(s, account) - a.reserve));
                Offer f = offer(boss, o.owner, e.getKey(), n);
                if (f.price > room) {   // as many as fit
                    int lo = 0, hi = n - 1;
                    while (lo < hi) {
                        int mid = (lo + hi + 1) / 2;
                        if (offer(boss, o.owner, e.getKey(), mid).price <= room) lo = mid; else hi = mid - 1;
                    }
                    Offer part = lo > 0 ? offer(boss, o.owner, e.getKey(), lo) : null;
                    over += f.price - (part == null || part.price > room ? 0 : part.price);
                    if (part == null || part.price > room) continue;
                    f = part;
                    n = lo;
                }
                String id = Prices.idOf(e.getKey());
                if (!Crew.debit(s, account, f.price, "Supplies: " + n + "x " + Prices.nice(id) + " from " + f.shop)) continue;
                a.spent += f.price;
                a.paid.merge(o.id, f.price, Long::sum);
                SupplyData.Parcel p = new SupplyData.Parcel();
                p.account = account; p.owner = o.owner; p.item = id; p.count = n; p.arrive = now + LEAD;
                p.pos = w.chest.asLong(); p.dim = w.level.dimension().location().toString();
                data.parcels.add(p);
                SupplyData.Bought b = new SupplyData.Bought();
                b.item = id; b.shop = f.shop; b.count = n; b.order = o.id; b.price = f.price; b.arrive = p.arrive;
                SupplyData.add(a, b);
                data.setDirty();
                total += f.price;
                served.add(o.id);
            }
        }
        data.setDirty();
        if (heldNew.size() > 1) {
            said.clear();
            said.add("Nothing bought yet for orders " + String.join(", ", heldNew.stream().map(x -> "#" + x).toList()) + ": see My Company, Staff page.");
        }
        if (total > 0) {
            String line = "Bought supplies for " + served.size() + (served.size() == 1 ? " order: " : " orders: ") + Money.fmt(total)
                    + ". Budget left today: " + Money.fmt(Math.max(0, a.budget - a.spent)) + ".";
            said.add(0, line);
            m.log(account, line);
        }
        if (over > 0 && a.shortDay != day) {
            a.shortDay = day;
            boolean reserve = Crew.balance(s, account) - a.reserve < a.budget - a.spent;
            said.add(Money.fmt(over) + " more is needed for supplies than "
                    + (reserve ? "the account may spend (it keeps " + Money.fmt(a.reserve) + ")." : "today's budget of " + Money.fmt(a.budget) + " allows."));
        }
        if (!said.isEmpty()) boss.sendSystemMessage(Component.literal("[Manager] " + String.join(" ", said)));
        return total;
    }

    /** Notes why nothing is bought; the first time it goes into the round's one chat line. */
    private static void hold(List<String> said, List<Integer> heldNew, SupplyData.Account a, Order o, String why, boolean say) {
        String before = a.held.put(o.id, why);
        // the amounts in the words may move from day to day: once per order and kind of reason
        if (say && (before == null || before.charAt(0) != why.charAt(0))) {
            heldNew.add(o.id);
            said.add("Order #" + o.id + ": " + why.substring(2) + (why.startsWith("h|") ? " Not bought. Approve it in My Company, Staff page." : ""));
        }
    }

    private static Item item(String id) {
        Item i = Prices.item(id);
        return i != null ? i : net.minecraft.world.item.Items.AIR;
    }

    // ------------------------------------------------------------------ arrivals
    /** Puts goods that are due into their chest; what does not fit or cannot be reached waits, paid for and still counted as on the way. */
    static void arrive(MinecraftServer s, long now) {
        SupplyData data = SupplyData.get(s);
        Map<UUID, String> full = new LinkedHashMap<>();
        for (var it = data.parcels.iterator(); it.hasNext(); ) {
            SupplyData.Parcel p = it.next();
            if (p.arrive > now) continue;
            ServerLevel lv = s.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(p.dim)));
            BlockPos at = BlockPos.of(p.pos);
            if (lv == null || !ChunkGate.has(lv, at)) continue;
            Item item = Prices.item(p.item);
            if (item == null) continue;
            IItemHandler h = net.indcomplex.automation.Links.handler(lv, at);
            if (h == null || !Sites.mayUse(lv, p.owner, at)) {
                ServerPlayer who = s.getPlayerList().getPlayer(p.owner);
                if (now < p.retry) continue;
                p.retry = now + 600;
                OrderManager om = OrderManager.get(s);
                if (om.orders(p.owner).stream().allMatch(o -> o.state.over())) { if (who != null) { dropped(data, p, who); it.remove(); } continue; }
                // to where the robots take material from now. No chest: it waits, so that it is not bought a second time
                OrderManager.Shortage sh = om.shortage(p.owner, Map.of(), i -> false);
                BlockPos to = sh == null ? null : sh.orders().stream().filter(l -> l.chest() != null && l.missing().containsKey(item)).map(OrderManager.Lack::chest).findFirst().orElse(sh.chest());
                if (to != null) { p.pos = to.asLong(); p.dim = sh.level().dimension().location().toString(); p.retry = 0; data.setDirty(); }
                continue;
            }
            // crateroom: the chosen chest first, then the site's other containers; never the shipping crate or a dock.
            // robotsany alone: the same order over any container of the site.
            boolean rooms = Lanes.on("crateroom");
            List<BlockPos> into;
            if (rooms) {
                into = new ArrayList<>();
                if (!outbox(lv, at)) into.add(at);
                into.addAll(stores(s, p.owner, lv, at));
            } else into = targets(s, p.owner, lv, at);
            int left = p.count;
            for (BlockPos to : into) {
                if (left <= 0) break;
                left = put(lv, to, item, left);
            }
            if (left != p.count) toldFull.remove(p.owner);
            if (left != p.count) { p.count = left; data.setDirty(); }
            if (left <= 0) it.remove();
            else if (!p.told) {
                p.told = true; data.setDirty();
                if (!rooms || toldFull.add(p.owner)) full.put(p.owner, (into.isEmpty() ? "there is no chest on the site (the shipping crate does not count). Place one. "
                        : "every container on the site is full. ") + left + " " + Prices.nice(p.item));
            }
        }
        full.forEach((owner, where) -> {
            ServerPlayer who = s.getPlayerList().getPlayer(owner);
            if (who != null) who.sendSystemMessage(Component.literal("[Manager] No room for supplies: " + where + " wait and come in as there is room."));
        });
    }

    // ------------------------------------------------------------------ crateroom: room in the shipping crate
    private static final Set<UUID> toldFull = new java.util.HashSet<>();   // told once until something goes in again; not saved

    /** A shipping crate or an export dock: finished goods leave through it, robots take no material from it. */
    private static boolean outbox(ServerLevel lv, BlockPos p) {
        return lv.getBlockEntity(p) instanceof ShipCrateBE || lv.getBlockEntity(p) instanceof ExportDockBE;
    }

    /** The owner's other storage containers on the site of {@code at}, at most 64. */
    static List<BlockPos> stores(MinecraftServer s, UUID owner, ServerLevel lv, BlockPos at) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos q : OrderManager.get(s).spare(owner, lv, at)) {
            if (q.equals(at) || out.size() >= 64 || !ChunkGate.has(lv, q) || outbox(lv, q)) continue;
            var be = lv.getBlockEntity(q);
            if (OrderManager.keepsSupplies(be) && net.indcomplex.automation.Links.handler(lv, q) != null
                    && Sites.mayUse(lv, owner, q) && Sites.same(lv, at, q)) out.add(q);
        }
        return out;
    }

    private static Set<Item> inputs;

    /** Raw material or a sub-part: some machine job takes it. */
    private static boolean input(Item item) {
        if (inputs == null) {
            Set<Item> all = new java.util.HashSet<>();
            for (MachineType t : MachineType.values()) for (Job j : Jobs.forMachine(t)) for (Job.Input in : j.inputs()) for (ItemStack x : in.ingredient().getItems()) all.add(x.getItem());
            inputs = all;
        }
        return inputs.contains(item);
    }

    /** What somebody may still hand over out of a crate: any order's item, won contracts, unpaid group orders, open company orders. */
    private static Set<String> promised(MinecraftServer s) {
        Set<String> keep = OrderManager.get(s).ordered();
        for (ContractBoard.Contract c : ContractBoard.get(s).contracts)
            if (c.winner != null && (c.state == ContractBoard.S_AWARDED || c.state == ContractBoard.S_LOADED)) keep.add(c.item);
        for (GroupData.Deal d : GroupData.get(s).deals.values()) if (!d.paid) keep.add(d.item);
        for (String biz : BizData.get(s).biz.keySet()) for (CompanyOrders.Offer o : CompanyOrders.open(s, biz)) keep.add(o.item);
        return keep;
    }

    /** For the self-checks: nobody is to hand this material over, so a crate full of it is emptied. */
    public static boolean loose(MinecraftServer s, Item item) { return allowed(item) && input(item) && !promised(s).contains(Prices.idOf(item)); }

    static void tidy(MinecraftServer s, UUID owner) {
        boolean rooms = Lanes.on("crateroom"), any = Lanes.on("robotsany");
        if (!rooms && !any) return;
        OrderManager om = OrderManager.get(s);
        ServerLevel lv = s.overworld();
        LinkedHashSet<BlockPos> crates = new LinkedHashSet<>();
        if (rooms && om.crateOf(owner) != null) crates.add(om.crateOf(owner));
        if (any) om.orders(owner).stream().filter(o -> !o.state.over() && o.kind != Order.EXPORT && om.target(o) != null).findFirst().ifPresent(o -> crates.add(om.target(o)));
        Set<String> keep = null;
        for (BlockPos at : crates) {
            if (!ChunkGate.has(lv, at) || !(lv.getBlockEntity(at) instanceof ShipCrateBE crate) || crate.owner != null && !owner.equals(crate.owner)) continue;
            IItemHandler h = net.indcomplex.automation.Links.handler(lv, at);
            List<BlockPos> to = rooms ? stores(s, owner, lv, at) : targets(s, owner, lv, at);
            if (h == null || to.isEmpty()) continue;
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack in = h.getStackInSlot(i);
                // anything named, marked or otherwise changed was not bought like this: it stays
                if (in.isEmpty() || !in.getComponentsPatch().isEmpty() || !allowed(in.getItem()) || rooms && !input(in.getItem())) continue;
                if (keep == null) keep = promised(s);
                if (keep.contains(Prices.idOf(in.getItem()))) continue;
                for (BlockPos q : to) {
                    IItemHandler box = net.indcomplex.automation.Links.handler(lv, q);
                    ItemStack can = h.extractItem(i, 64, true);
                    if (can.isEmpty()) break;
                    if (box == null) continue;
                    int move = can.getCount() - ItemHandlerHelper.insertItemStacked(box, can.copy(), true).getCount();
                    if (move <= 0) continue;
                    ItemStack rest = ItemHandlerHelper.insertItemStacked(box, h.extractItem(i, move, false), false);
                    if (!rest.isEmpty()) rest = h.insertItem(i, rest, false);
                    if (!rest.isEmpty()) net.minecraft.world.level.block.Block.popResource(lv, at.above(), rest);
                }
            }
        }
    }

    /** No open order and no chest any more: the owner gets the goods by the usual purchase delivery. */
    private static void dropped(SupplyData data, SupplyData.Parcel p, ServerPlayer who) {
        List<ItemStack> out = new ArrayList<>();
        Item item = item(p.item);
        for (int left = p.count; left > 0; ) { int n = Math.min(left, new ItemStack(item).getMaxStackSize()); out.add(new ItemStack(item, n)); left -= n; }
        p.count = 0;
        data.setDirty();
        Hooks.deliver.deliver(who, out, "your manager");
    }

    private static List<BlockPos> targets(MinecraftServer s, UUID owner, ServerLevel lv, BlockPos at) {
        if (!Lanes.on("robotsany")) return List.of(at);
        OrderManager om = OrderManager.get(s);
        LinkedHashSet<BlockPos> all = new LinkedHashSet<>();
        all.add(at);
        all.addAll(om.spare(owner, lv, at));
        Set<BlockPos> docks = new java.util.HashSet<>();
        for (Order o : om.orders(owner)) if (o.kind == Order.EXPORT && om.target(o) != null) docks.add(om.target(o));
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos q : all)
            if (!docks.contains(q) && ChunkGate.has(lv, q) && !(lv.getBlockEntity(q) instanceof ShipCrateBE)
                    && net.indcomplex.automation.Links.handler(lv, q) != null && Sites.mayUse(lv, owner, q)) out.add(q);
        return out;
    }

    /** Puts up to n of the item in the container; returns what did not go in. */
    static int put(ServerLevel lv, BlockPos at, Item item, int n) {
        IItemHandler h = net.indcomplex.automation.Links.handler(lv, at);
        while (h != null && n > 0) {
            int give = Math.min(n, new ItemStack(item).getMaxStackSize());
            int left = ItemHandlerHelper.insertItemStacked(h, new ItemStack(item, give), false).getCount();
            n -= give - left;
            if (left > 0) break;
        }
        return n;
    }

    // ------------------------------------------------------------------ My businesses
    private static Action act(String id, String label, String key, long value) {
        CompoundTag t = new CompoundTag();
        t.putLong(key, value);
        return new Action(id, label, t, false);
    }

    private static List<Action> amountButtons(String id) {
        CompoundTag t = new CompoundTag();
        t.putString("do", id);
        return List.of(act(id, "Less", "step", -1), act(id, "More", "step", 1), new Action("client:type", "Type amount", t, false));
    }

    private static Row row(String key, String title, String detail, String alert, List<Action> a) { return new Row("office", key, title, detail, alert, a); }

    /** Under the manager's row on the Staff page. */
    public static void rows(ServerPlayer p, String account, List<Row> out) {
        if (!on() || Roster.api.count(p.server, account, StaffRole.MANAGER) == 0) return;
        SupplyData.Account a = SupplyData.get(p.server).peek(account);
        long spent = a.spentDay == Bank.day(p.server) ? a.spent : 0, left = Math.max(0, a.budget - spent);
        for (int i = 0; i < out.size(); i++) {
            Row r = out.get(i);
            if (r.key().equals("staff:" + StaffRole.MANAGER.name()))
                out.set(i, row(r.key(), r.title(), r.detail() + ". Supplies left today: " + Money.fmt(left) + " of " + Money.fmt(a.budget) + ".", r.alert(), r.actions()));
        }
        boolean auto = ManageData.get(p.server).peek(account).auto;
        out.add(row("sup", "Supplies budget: " + Money.fmt(a.budget) + " a game day", a.budget <= 0 ? "He buys nothing." : "Spent today " + Money.fmt(spent) + ", left "
                + Money.fmt(left) + (auto ? "." : ". Automatic is off: nothing is bought."), "", amountButtons("sup_budget")));
        out.add(row("supkeep", "Keep at least " + Money.fmt(a.reserve) + " in the account", "Only for order materials: separate from the staff spending limit.", "", amountButtons("sup_keep")));
        waiting(p, account, out);
        long now = Bank.now(p.server);
        for (int i = 0; i < a.bought.size(); i++) {
            SupplyData.Bought b = a.bought.get(i);
            boolean stuck = b.arrive <= now && SupplyData.get(p.server).parcels.stream()
                    .anyMatch(x -> x.account.equals(account) && x.arrive == b.arrive && x.item.equals(b.item));
            String when = b.arrive > now ? "Arrives in " + ((b.arrive - now + 1199) / 1200) + " min." : stuck ? "Waiting for room in the supply chest." : "Delivered.";
            out.add(row("supb" + i, b.count + "x " + Prices.nice(b.item) + " for order #" + b.order, Money.fmt(b.price) + " from " + b.shop + ". " + when,
                    stuck ? when : "", List.of()));
        }
    }

    public static void waiting(ServerPlayer p, String account, List<Row> out) {
        if (!on() || Roster.api.count(p.server, account, StaffRole.MANAGER) == 0) return;
        SupplyData.get(p.server).peek(account).held.forEach((order, why) -> {
            Order o = OrderManager.get(p.server).order(order);
            if (o == null || o.state.over()) return;
            boolean ask = why.startsWith("h|");
            out.add(row("suph" + order, "Order #" + order + ": supplies not bought", why.substring(2), why.substring(2),
                    ask ? List.of(act("sup_ok", "Buy anyway", "order", order)) : List.of()));
        });
    }

    /** Rights (owner or partner) are checked by the caller, StaffLine.act. */
    public static Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        if (!on()) return Outcome.no("Supply buying is switched off on this server.");
        SupplyData d = SupplyData.get(p.server);
        SupplyData.Account a = d.of(account);
        if (action.equals("sup_ok")) {
            int order = args.getInt("order");
            if (!a.held.getOrDefault(order, "").startsWith("h|")) return Outcome.no("That order no longer waits for you.");
            a.approved.add(order);
            a.held.remove(order);
            d.setDirty();
            return Outcome.yes("Approved. He buys for order #" + order + " on his next round, within the budget.");
        }
        boolean keep = action.equals("sup_keep");
        if (!keep && !action.equals("sup_budget")) return Outcome.no("That button does nothing here.");
        long v = keep ? a.reserve : a.budget;
        if (args.contains("value")) v = Math.max(0, Math.min(999_999_999L, args.getLong("value")));
        else if (args.getLong("step") > 0) { for (long x : STEPS) if (x > v) { v = x; break; } }
        else { for (int i = STEPS.length - 1; i >= 0; i--) if (STEPS[i] < v) { v = STEPS[i]; break; } }
        if (keep) a.reserve = v; else a.budget = v;
        a.shortDay = -1;
        d.setDirty();
        return Outcome.yes(keep ? "He keeps at least " + Money.fmt(v) + " in the account." : v == 0 ? "He buys no supplies now." : "Supplies budget: " + Money.fmt(v) + " a game day.");
    }
}
