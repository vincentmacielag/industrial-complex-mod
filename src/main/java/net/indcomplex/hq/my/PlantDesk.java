/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import net.indcomplex.business.BizData;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.chips.FabRole.Plant;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.economy.Saturation;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.DeskData.Desk;
import net.indcomplex.hq.my.DeskData.Keep;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.manage.AwayCap;
import net.indcomplex.company.CompanyOrders;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.managerbuy.PartsNow;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.*;

public final class PlantDesk {
    private PlantDesk() {}

    private static final int EVERY = 100;
    private static final int[] TIMES = {1, 2, 4, 8, 16, 32};
    private static final long[] BUDGETS = {0, 5_000, 25_000, 100_000, 500_000};

    public static boolean on() { return Lanes.on("plantdesk") && Floor.on(); }

    // ------------------------------------------------------------------ which desk
    private static Claim claim(MinecraftServer s, Desk d) {
        BlockPos at = BlockPos.of(d.at);
        Claim c = PropertyData.get(s.overworld()).claimAt(at.getX(), at.getZ());
        return c == null || c.owner == null || !c.owner.equals(d.owner) ? null : c;
    }

    private static String account(Claim c) { return Places.accountOf(c.biz, c.owner); }

    static List<Plant> plants(ServerPlayer p, Places.Place q) {
        List<Plant> out = new ArrayList<>();
        if (!on() || q.claim == null || q.shop != null) return out;
        Set<Plant> crews = EnumSet.noneOf(Plant.class);   // looked up once: the list of facilities asks this for every place
        for (CompoundTag t : ShopRegistry.get(p.server).crews.values()) { FabRole r = FabRole.of(t.getString("role")); if (r != null) crews.add(r.plant); }
        for (Plant x : Plant.values()) if (!Floor.machines(p, q, x).isEmpty() || crews.contains(x) && !Floor.team(p, q, x).isEmpty()) out.add(x);
        return out;
    }

    static Desk peek(MinecraftServer s, Places.Place q) {
        if (q.claim == null) return null;
        for (Desk d : DeskData.get(s).desks) {
            BlockPos at = BlockPos.of(d.at);
            if (q.in(at.getX(), at.getZ()) && q.claim.owner != null && q.claim.owner.equals(d.owner)) return d;
        }
        return null;
    }

    /** The desk of this place, made when there is a machine or a crate to stand by; null = nothing to run here. */
    static Desk open(ServerPlayer p, Places.Place q) {
        if (!on() || q.claim == null || q.shop != null || !q.plot.isEmpty()) return null;
        DeskData data = DeskData.get(p.server);
        Desk d = peek(p.server, q);
        if (d == null) {
            BlockPos at = null;
            for (ShopRegistry.Rec r : ShopRegistry.get(p.server).recs.values())
                if ("minecraft:overworld".equals(r.dim) && q.in(r.pos.getX(), r.pos.getZ())) { at = r.pos; break; }
            if (at == null) for (ShopRegistry.Rec r : Floor.machines(p, q, Plant.INGOT)) { at = r.pos; break; }   // 040 parity2: furnaces only
            if (at == null) return null;
            d = new Desk();
            d.at = at.asLong();
            d.owner = q.claim.owner;
            data.desks.add(d);
        }
        // two facilities that grew together have one desk
        for (Iterator<Desk> it = data.desks.iterator(); it.hasNext(); ) {
            Desk e = it.next();
            BlockPos at = BlockPos.of(e.at);
            if (e == d || !d.owner.equals(e.owner) || !q.in(at.getX(), at.getZ())) continue;
            e.keep.forEach(d.keep::putIfAbsent);
            d.tick.addAll(e.tick); d.orders.addAll(e.orders); 
            if (d.paused && e.paused) d.contracts |= e.contracts;
            if (d.paused) d.held.addAll(e.held);
            else for (int id : e.held) OrderManager.get(p.server).setPaused(id, false);   // nobody could start them again from here
            d.bought += e.bought; d.sold += e.sold; d.spent += e.spent;
            it.remove();
        }
        d.box = Floor.land(p, q);
        scan(p.server, d);
        data.setDirty();
        return d;
    }

    static boolean boss(ServerPlayer p, Places.Place q) { return Crew.role(p.server, q.account, p.getUUID()) >= BizData.PARTNER; }

    /** An order made from a facility page: its parts are paid by the facility. */
    static void made(ServerPlayer p, Places.Place q, Order o) {
        if (o == null || !boss(p, q)) return;
        Desk d = open(p, q);
        if (d != null) { d.orders.add(o.id); DeskData.get(p.server).setDirty(); }
    }

    /** The account that pays the parts of an order made on a facility page, null = not one of those. */
    public static String accountOf(MinecraftServer s, Order o) {
        if (!on()) return null;
        for (Desk d : DeskData.get(s).desks) {
            if (!d.orders.contains(o.id)) continue;
            Claim c = claim(s, d);
            return c != null && Crew.role(s, account(c), o.owner) >= BizData.PARTNER ? account(c) : null;
        }
        return null;
    }

    /** 040 leadfix: where a manual order of a facility goes: into its own Shipping Crate. null = where the planner found one. */
    public static BlockPos crateOf(MinecraftServer s, Order o, BlockPos found) {
        BlockPos chain = o.kind == Order.MANUAL ? net.indcomplex.chain.ChainData.crateOf(s, o.id) : null;   // 043 chain
        if (chain != null) return chain.equals(found) ? null : chain;
        if (o.kind != Order.MANUAL || !on()) return null;
        for (Desk d : DeskData.get(s).desks) {
            if (!d.orders.contains(o.id) || claim(s, d) == null) continue;
            long bound = o.skip >= 0 && d.crates.containsKey(o.skipAt) ? o.skipAt : -1;   // a begun order stays with its crate
            if (found != null && (found.asLong() == bound || bound == -1 && d.crates.containsKey(found.asLong()))) return null;
            BlockPos at = DeskCrate.near(s, d, o.owner, bound);
            return at == null || at.equals(found) ? null : at;
        }
        return null;
    }

    static Claim home(MinecraftServer s, Desk d) { return claim(s, d); }

    // ------------------------------------------------------------------ what lies there
    private static boolean product(Item i) { return Jobs.producing(i).isPresent(); }

    /** 040 parity2: an ingot is a finished good where an ingot mill crew makes them, else it is material. */
    private static boolean melts(MinecraftServer s, Desk d) { return Ingots.on() && hired(s, d, r -> r.plant == Plant.INGOT, null); }

    static boolean ours(MinecraftServer s, ShipCrateBE crate, Claim c) {
        return crate.owner != null && (c.company() ? Crew.role(s, account(c), crate.owner) >= BizData.EMPLOYEE : crate.owner.equals(c.owner));
    }

    private static Map<String, Integer> count(Container k, boolean products) { return count(k, products, false); }
    private static Map<String, Integer> count(Container k, boolean products, boolean ingots) {
        Map<String, Integer> out = new TreeMap<>();
        for (int i = 0; i < k.getContainerSize(); i++) {
            ItemStack s = k.getItem(i);
            if (!s.isEmpty() && (!products || product(s.getItem()) || ingots && Ingots.makes(s.getItem()))) out.merge(Prices.idOf(s.getItem()), s.getCount(), Integer::sum);
        }
        return out;
    }

    /** Looks at the loaded part of the land; what is not loaded stays as it was last seen. Loads nothing. */
    static void scan(MinecraftServer s, Desk d) {
        Claim home = claim(s, d);
        if (home == null) return;
        ServerLevel ow = s.overworld();
        List<Claim> land = new ArrayList<>();
        PropertyData pd = PropertyData.get(ow);
        for (Collection<Claim> all : List.of(pd.lots.values(), pd.deeds, pd.exts))
            for (Claim c : all) if (Objects.equals(c.owner, home.owner) && Objects.equals(c.biz, home.biz)
                    && c.x0 <= d.box[2] && c.x1 >= d.box[0] && c.z0 <= d.box[3] && c.z1 >= d.box[1]) land.add(c);
        int cx0 = d.box[0] >> 4, cz0 = d.box[1] >> 4, cx1 = Math.min(d.box[2] >> 4, cx0 + 15), cz1 = Math.min(d.box[3] >> 4, cz0 + 15);
        boolean any = false, ingots = melts(s, d);
        d.crates.keySet().removeIf(k -> land.stream().noneMatch(c -> c.contains(BlockPos.of(k).getX(), BlockPos.of(k).getZ())));   // land that was sold
        for (int x = cx0; x <= cx1; x++) for (int z = cz0; z <= cz1; z++) {
            LevelChunk chunk = ow.getChunkSource().getChunkNow(x, z);
            if (chunk == null) continue;
            any = true;
            int fx = x, fz = z;
            d.crates.keySet().removeIf(k -> BlockPos.of(k).getX() >> 4 == fx && BlockPos.of(k).getZ() >> 4 == fz);
            Map<String, Integer> stock = new TreeMap<>();
            for (BlockEntity be : List.copyOf(chunk.getBlockEntities().values())) {
                BlockPos at = be.getBlockPos();
                if (!(be instanceof Container k) || be instanceof ProductionMachineBlockEntity
                        || be instanceof RandomizableContainerBlockEntity loot && loot.getLootTable() != null
                        || land.stream().noneMatch(c -> c.contains(at.getX(), at.getZ()))) continue;
                if (be instanceof ShipCrateBE crate) { if (ours(s, crate, home)) d.crates.put(at.asLong(), count(crate, true, ingots)); }
                else if (stock.size() < 60) count(k, false).forEach((id, n) -> stock.merge(id, n, Integer::sum));
            }
            long key = ChunkPos.asLong(x, z);
            if (stock.isEmpty()) d.chunks.remove(key); else d.chunks.put(key, stock);
        }
        if (any) d.seen = Bank.now(s);
        DeskData.get(s).setDirty();
    }

    private static int promised(MinecraftServer s, Claim c, String item) {
        int n = 0;
        for (ContractBoard.Contract k : ContractBoard.get(s).contracts)
            if (k.state == ContractBoard.S_AWARDED && k.item.equals(item) && k.winner != null && Crew.role(s, account(c), k.winner) >= BizData.EMPLOYEE) n += Math.max(0, k.qty - k.delivered);
        // a batch made for an order of a company waits in the crate until it is handed in
        BizData bd = BizData.get(s);
        for (String key : ManageData.get(s).made.keySet()) {
            String[] k = key.split("\\|");
            BizData.Biz b = bd.biz.get(k[0]);
            if (k.length != 3 || b == null || !account(c).equals("b:" + k[0]) && b.role(c.owner) < 0) continue;
            for (var f : CompanyOrders.open(s, k[0])) if (!f.done && k[1].equals(String.valueOf(f.day)) && k[2].equals(String.valueOf(f.n)) && Prices.item(f.item) == Prices.item(item)) n += f.qty;
        }
        return n;
    }

    /** What the Market would pay now for n of them in good shape. */
    private static long worth(MinecraftServer s, String id, int n) {
        Item i = Prices.item(id);
        return i == null || n <= 0 ? 0 : EconNet.worth(new ItemStack(i), n, Bank.day(s));
    }

    record Sale(int n, long money, String kept) {}

    /**
     * Sells finished goods out of the crates at the Market's own price, slipping as more is sold. only = these items, null = all.
     * What an open order or a won contract needs stays. press = a player's press, which may load the crates' chunks.
     */
    static Sale sell(MinecraftServer s, Desk d, Set<String> only, boolean press) {
        Claim c = claim(s, d);
        if (c == null) return new Sale(0, 0, "This land has changed hands.");
        String account = account(c), kept = "";
        if (account.startsWith("b:") && !BizData.get(s).biz.containsKey(Crew.bizId(account))) return new Sale(0, 0, "That company is closed.");
        ServerLevel ow = s.overworld();
        OrderManager om = OrderManager.get(s);
        PropertyData pd = PropertyData.get(ow);
        long day = Bank.day(s), total = 0;
        int sold = 0;
        boolean ingots = melts(s, d);
        boolean away = !press && Roster.api.boss(s, account) == null;
        for (long key : List.copyOf(d.crates.keySet())) {
            BlockPos at = BlockPos.of(key);
            Claim under = pd.claimAt(at.getX(), at.getZ());
            if (under == null || !c.owner.equals(under.owner) || !Objects.equals(c.biz, under.biz)) continue;   // that piece of land was sold
            if (press) ow.getChunk(at); else if (!ow.isLoaded(at)) continue;
            if (!(ow.getBlockEntity(at) instanceof ShipCrateBE crate) || !ours(s, crate, c)) continue;
            for (var e : count(crate, true, ingots).entrySet()) {
                String id = e.getKey();
                if (only != null && !only.contains(id)) continue;
                Item item = Prices.item(id);
                int free = Math.min(om.loose(at, item, e.getValue()), e.getValue() - promised(s, c, id));
                if (free <= 0) { kept = "The " + Prices.nice(id) + " in the crate are for an open order or contract."; continue; }
                for (int i = 0; i < crate.getContainerSize() && free > 0; i++) {
                    ItemStack st = crate.getItem(i);
                    if (!st.is(item)) continue;
                    int n = Math.min(free, st.getCount());
                    long pay = EconNet.worth(st, n, day);
                    if (pay < 1) { if (kept.isEmpty()) kept = "Nobody is buying " + Prices.nice(id) + " today."; break; }
                    if (away && total + pay > AwayCap.room(s, account)) break;
                    ItemStack left = st.copy();
                    left.shrink(n);
                    crate.setItem(i, left);
                    Saturation.record(id, day, n);
                    om.took(at, item, n);
                    total += pay; sold += n; free -= n;
                }
            }
            crate.setChanged();
        }
        if (total > 0) {
            Crew.credit(s, account, total, "Sold " + sold + " finished goods");
            PlaceBook.take(s, "desk:" + d.at, total);
            d.sold += total;
        }
        scan(s, d);
        return new Sale(sold, total, kept);
    }

    // ------------------------------------------------------------------ by itself
    static boolean hired(MinecraftServer s, Desk d, java.util.function.Predicate<FabRole> role, UUID who) {
        for (CompoundTag t : ShopRegistry.get(s).crews.values()) {
            FabRole r = FabRole.of(t.getString("role"));
            int[] b = t.getIntArray("site");
            if (r != null && role.test(r) && !t.getBoolean("gone") && (who == null || who.equals(t.getUUID("own")))
                    && b.length == 4 && b[0] <= d.box[2] && b[2] >= d.box[0] && b[1] <= d.box[3] && b[3] >= d.box[1]) return true;
        }
        return false;
    }

    public static boolean rolls(MinecraftServer s, UUID who) {
        for (CompoundTag t : ShopRegistry.get(s).crews.values()) if (FabRole.ML_ROLL.id.equals(t.getString("role")) && !t.getBoolean("gone") && who.equals(t.getUUID("own"))) return true;
        return false;
    }

    private static Plant plantOf(String item) {
        for (Plant x : Plant.values()) for (Job j : Floor.products(x)) if (Prices.idOf(j.output().get()).equals(item)) return x;
        Item i = Prices.item(item);
        return i != null && Ingots.makes(i) ? Plant.INGOT : null;
    }

    private static int lot(Plant x, String item) { return x == Plant.INGOT ? Ingots.LOT : Jobs.producing(Prices.item(item)).map(Job::outCount).orElse(1) * x.batch; }

    // 040 parity2: below - a pause that knows about contracts
    /** The won contract with a deadline this order is for, null = none. */
    private static ContractBoard.Contract contract(MinecraftServer s, Order o) {
        ContractBoard.Contract c = o.contractId < 0 ? null : ContractBoard.get(s).find(o.contractId);
        return c != null && c.state == ContractBoard.S_AWARDED && c.kind != ContractBoard.QUICK ? c : null;
    }

    private static boolean urgent(MinecraftServer s, Order o) {
        return !o.state.over() && (contract(s, o) != null || ManageData.get(s).made.containsValue(o.id));   // made = an order a company has promised to another
    }

    /** The open orders the crews of this place work on; another facility's own orders are not among them. */
    private static List<Order> work(ServerPlayer p, Places.Place q, Desk d) {
        MinecraftServer s = p.server;
        OrderManager om = OrderManager.get(s);
        Map<Integer, Order> out = new LinkedHashMap<>();
        for (Plant x : plants(p, q)) {
            Set<UUID> whose = new HashSet<>(List.of(p.getUUID()));
            Floor.team(p, q, x).values().forEach(m -> { if (Crew.role(s, q.account, m.owner()) >= BizData.EMPLOYEE) whose.add(m.owner()); });
            for (UUID u : whose) for (Order o : om.orders(u))
                if (Floor.plantOrder(o, x) && DeskData.get(s).desks.stream().noneMatch(e -> e != d && e.orders.contains(o.id))) out.put(o.id, o);
        }
        return new ArrayList<>(out.values());
    }

    private static String named(MinecraftServer s, List<Order> orders) {
        Order o = orders.stream().min(Comparator.comparingLong(x -> contract(s, x) == null ? Long.MAX_VALUE : contract(s, x).deliverBy)).orElseThrow();
        ContractBoard.Contract c = contract(s, o);
        return "the contract for " + (c == null ? o.qty : c.qty) + " " + Prices.nice(o.item) + (c == null ? "" : " (" + Math.max(0, (c.deliverBy - Bank.now(s)) / 1200) + " min left)")
                + (orders.size() > 1 ? " and " + (orders.size() - 1) + " more" : "");
    }

    /** The orders the pause holds although a contract waits for them. */
    private static List<Order> heldUrgent(MinecraftServer s, Desk d) {
        OrderManager om = OrderManager.get(s);
        return d.held.stream().map(om::order).filter(o -> o != null && urgent(s, o)).toList();
    }

    private static List<Action> pauseButtons(ServerPlayer p, Places.Place q, Desk d) {
        List<Action> out = new ArrayList<>();
        if (d.paused) {
            if (!heldUrgent(p.server, d).isEmpty()) out.add(act("desk:contracts", "Let contracts go on", "", ""));
            out.add(act("desk:pause", "Start again", "", ""));
            return out;
        }
        List<Order> u = work(p, q, d).stream().filter(o -> !o.paused && urgent(p.server, o)).toList();
        if (u.isEmpty()) return List.of(act("desk:pause", "Pause this facility", "", ""));
        CompoundTag all = new CompoundTag();
        all.putString("how", "all");
        all.putString("ask", "This also stops " + named(p.server, u) + ". Pause everything?");
        return List.of(act("desk:pause", "Pause, contracts go on", "how", "keep"), new Action("desk:pause", "Pause everything", all, true));
    }

    static void tick(MinecraftServer s) {
        if (s.getTickCount() % EVERY != 41 || !on()) return;
        long turn = s.getTickCount() / EVERY;
        DeskData data = DeskData.get(s);
        int i = 0;
        for (Desk d : List.copyOf(data.desks)) {
            i++;
            Claim c = claim(s, d);
            if (c == null) {
                for (int id : d.held) OrderManager.get(s).setPaused(id, false);
                data.desks.remove(d);
                data.setDirty();
                continue;
            }   // sold: the new owner starts with a clean page
            if (!s.overworld().isLoaded(BlockPos.of(d.at))) continue;
            if ((turn + i) % 6 == 0) scan(s, d);
            OrderManager om = OrderManager.get(s);
            if (d.orders.removeIf(id -> om.order(id) == null || om.order(id).state.over() && d.keep.values().stream().noneMatch(k -> k.order == id))) data.setDirty();
            if (d.paused) {
                if (d.contracts && d.budget > 0 && (turn + i) % 6 == 3) buy(s, d, c, om);   // 040 parity2: what goes on also gets its parts
                continue;
            }
            again(s, d, om);
            if (hired(s, d, r -> r.plant == Plant.INGOT, null)) Ingots.work(s, d, c, (turn + i) % 6 == 0);   // 040 parity2
            if (d.handler && (turn + i) % 12 == 0 && !d.tick.isEmpty() && hired(s, d, r -> r.porter, null)
                    && (Roster.api.boss(s, account(c)) != null || net.indcomplex.manage.Away.onShift(s, account(c)))) sell(s, d, d.tick, false);
            if (d.budget > 0 && (turn + i) % 6 == 3) buy(s, d, c, om);
        }
    }

    /** The next lot of every product that is kept in stock. */
    static void again(MinecraftServer s, Desk d, OrderManager om) {
        d.stop = "";
        for (Keep k : List.copyOf(d.keep.values())) {
            Order o = k.order < 0 ? null : om.order(k.order);
            if (o != null && !o.state.over()) continue;
            if (k.order >= 0) {
                boolean cancelled = o != null && o.state == Order.State.CANCELLED;
                k.order = -1;
                DeskData.get(s).setDirty();
                if (cancelled) { d.keep.remove(k.item); continue; }   // cancelled anywhere: that also stops the next one
                scan(s, d);
            }
            Plant x = plantOf(k.item);
            if (x == Plant.INGOT) continue;   // 040 parity2: furnaces have no orders
            Claim c = claim(s, d);
            if (x == null || c == null || Crew.role(s, account(c), k.who) < BizData.PARTNER || !hired(s, d, r -> r.plant == x, k.who)) continue;
            int have = d.goods().getOrDefault(k.item, 0);
            if (have >= k.limit) continue;
            // finished goods that go into a crate not counted here would be made without end
            BlockPos to = om.crateOf(k.who);
            if (to != null && !d.crates.containsKey(to.asLong()) && DeskCrate.near(s, d, k.who, -1) == null) {
                d.stop = "Finished goods go into the crate at " + to.getX() + ", " + to.getZ() + " on other land, too far from here. A Shipping Crate beside these machines keeps them here.";
                continue;
            }
            int lot = Jobs.producing(Prices.item(k.item)).map(Job::outCount).orElse(1) * x.batch;
            Order made = om.create(k.who, Order.MANUAL, -1, k.item, Math.min(640, Math.min(lot, Math.max(1, k.limit - have))));
            if (made == null) { d.why = "The next order for " + Prices.nice(k.item) + " could not be made."; continue; }
            d.why = "";
            k.order = made.id;
            d.orders.add(made.id);
            DeskData.get(s).setDirty();
        }
    }

    /** One order's missing parts, within the day's budget. Only while an owner or partner is online; away it is the Manager's job. */
    private static void buy(MinecraftServer s, Desk d, Claim c, OrderManager om) {
        ServerPlayer boss = Roster.api.boss(s, account(c));
        if (boss == null || !PartsNow.on()) return;
        long day = Bank.day(s);
        if (d.spentDay != day) { d.spentDay = day; d.spent = 0; }
        List<String> why = new ArrayList<>();   // of every order: one that cannot go on does not stop or hide the others
        boolean looked = false;
        for (int id : d.orders) {
            Order o = om.order(id);
            if (o == null || o.state.over() || o.paused || o.awaiting() || o.state != Order.State.BLOCKED && !o.note.contains(Order.THEN)) continue;
            PartsNow.Auto a = PartsNow.auto(boss, o, d.budget - d.spent);
            looked = true;
            if (!a.why().isEmpty()) why.add((a.why().contains("#" + id) ? "" : "Order #" + id + ": ") + a.why());
            if (a.paid() <= 0) continue;
            d.spent += a.paid();
            d.bought += a.paid();
            DeskData.get(s).setDirty();
        }
        if (looked) d.why = String.join(" ", why);
    }

    // ------------------------------------------------------------------ the page
    private static Row row(String key, String title, String detail, Action... a) { return new Row(Places.BUY, key, title, detail, "", List.of(a)); }

    private static Action act(String id, String label, String k, String v) {
        CompoundTag t = new CompoundTag();
        if (!k.isEmpty()) t.putString(k, v);
        return new Action(id, label, t, false);
    }

    static Action page(String page, String label) { return act("client:page", label, "page", page); }

    private static String ago(MinecraftServer s, Desk d) {
        if (d.seen == 0) return "Not looked at yet: go there once.";
        long min = Math.max(0, Bank.now(s) - d.seen) / 1200;
        return min < 1 ? "" : "As seen " + min + " min ago.";
    }

    static void rows(ServerPlayer p, Places.Place q, Map<String, List<Row>> out) {
        Desk d = open(p, q);
        if (d == null) return;
        MinecraftServer s = p.server;
        boolean boss = boss(p, q);
        List<Plant> plants = plants(p, q);
        List<Row> now = new ArrayList<>(), make = new ArrayList<>(), sell = new ArrayList<>(), parts = new ArrayList<>();
        Map<String, Integer> goods = d.goods();
        String who = Payer.name(s, q.account);

        if (!plants.isEmpty()) now.add(row("deskpause", d.paused ? "Paused" : "Running", d.paused ? "Nothing new is made or sold here. Wages go on: let people go on the Staff tab to save them."
                : "The crew works on what you pick below.", boss ? pauseButtons(p, q, d).toArray(new Action[0]) : new Action[0]));
        if (d.paused && d.contracts) now.add(row("deskgoon", "Orders for contracts go on", "Only what is needed for them is made" + (d.budget > 0 ? " and bought." : ".")));

        if (!d.stop.isEmpty() && !d.keep.isEmpty()) make.add(row("deskstop", "Nothing new is made", d.stop, boss ? new Action[]{DeskCrate.button(q, d, s)} : new Action[0]));
        for (Plant x : plants) {
            var crew = Floor.team(p, q, x);
            boolean mine = Floor.mine(p, crew);
            if (x == Plant.INGOT && !d.melt.isEmpty() && !crew.isEmpty()) make.add(row("deskmelt", "The furnaces now", d.melt + "."));   // 040 parity2
            List<String> ids = x == Plant.INGOT ? Ingots.products(Floor.machines(p, q, x)) : Floor.products(x).stream().map(j -> Prices.idOf(j.output().get())).toList();
            for (String id : ids) {
                int lot = lot(x, id), have = goods.getOrDefault(id, 0);
                Keep k = d.keep.get(id);
                List<Action> a = new ArrayList<>();
                if (boss && mine) {
                    if (k == null) a.add(act("desk:keep", "Keep making", "item", id));
                    else {
                        a.add(act("desk:stop", "Stop", "item", id));
                        if (k.limit > lot) a.add(act("desk:less", "Fewer", "item", id));
                        if (k.limit < Math.min(640, lot * TIMES[TIMES.length - 1])) a.add(act("desk:more", "More", "item", id));
                    }
                    if (x == Plant.INGOT) { if (k != null) ore(p, d, claim(s, d), id, a); }
                    else {
                    CompoundTag once = new CompoundTag();
                    once.putString("item", id); once.putInt("qty", lot); once.putString("plant", x.name());
                    a.add(new Action("floor:make", "Make " + lot + " once", once, false));
                    }
                }
                String each = worth(s, id, 1) > 0 ? "One sells for " + Money.fmt(worth(s, id, 1)) + " today." : "No market buyer today: made for contracts.";
                make.add(row("deskmake" + id, (k != null ? "[ON]  " : "") + Prices.nice(id) + (have > 0 ? ": " + have + " in the crate" : ""),
                        (k != null ? "Made again until " + k.limit + (x == Plant.INGOT ? " lie in the crate and chests. " : " lie in the crate. ") : "") + each, a.toArray(new Action[0])));
            }
            if (crew.isEmpty()) make.add(0, row("deskcrew" + x, "Hire the " + x.title.toLowerCase(Locale.ROOT) + " crew first", "Then pick here what they make.", page("STAFF", "Open Staff")));
            else if (!mine) make.add(0, row("deskcrew" + x, "The crew works for the player who hired it", "Only that player picks what is made.", new Action[0]));
        }

        boolean porter = hired(s, d, r -> r.porter, null);
        if (!plants.isEmpty()) sell.add(row("deskwho", "Who sells: " + (d.handler ? "the stores clerk, by himself" : "you, with the buttons here"),
                d.handler ? !porter ? "Nobody is hired to carry and sell: hire the clerk or handler on the Staff tab." : d.tick.isEmpty() ? "Tick the goods he may sell." : "Every minute he sells the ticked goods from the crate at the Market price."
                        : "Finished goods wait in the shipping crate. For a contract, book the pickup in Parcels.",
                !boss ? new Action[0] : new Action[]{act("desk:who", d.handler ? "I sell myself" : "Let the clerk sell", "", ""), act("client:app", "Parcels", "app", "shipping")}));
        long all = 0, ticked = 0;
        int n = 0, tn = 0;
        List<Row> list = new ArrayList<>();
        for (var e : goods.entrySet()) {
            long w = worth(s, e.getKey(), e.getValue());
            boolean on = d.tick.contains(e.getKey());
            all += w; n += w > 0 ? e.getValue() : 0;
            if (on) { ticked += w; tn += w > 0 ? e.getValue() : 0; }
            list.add(row("deskgood" + e.getKey(), (on ? "[x]  " : "[  ]  ") + e.getValue() + " x " + Prices.nice(e.getKey()), w > 0 ? "About " + Money.fmt(w) + " for all." : "Nobody is buying these today.",
                    boss ? new Action[]{act("desk:tick", on ? "Untick" : "Tick", "item", e.getKey())} : new Action[0]));
        }
        for (String id : d.tick) if (!goods.containsKey(id)) list.add(row("deskgood" + id, "[x]  " + Prices.nice(id), "None in the crate now.", boss ? new Action[]{act("desk:tick", "Untick", "item", id)} : new Action[0]));
        if (d.crates.isEmpty()) sell.add(row("desknocrate", "No Shipping Crate of yours seen on this land", "Put one within 32 blocks of the machines. Finished goods go into it, and are sold or shipped from it.",
                boss ? new Action[]{DeskCrate.button(q, d, s), act("client:app", "Machines", "app", "machines")} : new Action[]{act("client:app", "Machines", "app", "machines")}));
        else if (goods.isEmpty()) sell.add(row("deskempty", "The shipping crate holds no finished goods", ago(s, d)));
        else if (boss) sell.add(row("deskall", n + " finished goods, about " + Money.fmt(all), "Paid to " + (q.account.equals("p:" + p.getUUID()) ? "you" : who) + ". Prices slip as more is sold. Goods for open orders stay. " + ago(s, d),
                tn > 0 ? new Action[]{ask("desk:sellticked", "Sell ticked: " + tn + " for about " + Money.fmt(ticked), tn, ticked), ask("desk:sellall", "Sell everything", n, all)}
                        : n > 0 ? new Action[]{ask("desk:sellall", "Sell everything", n, all)} : new Action[0]));
        sell.addAll(list);

        if (!plants.isEmpty()) {
            List<Action> a = new ArrayList<>();
            if (boss) for (long b : BUDGETS) if (b != d.budget) a.add(act("desk:budget", b == 0 ? "Off" : "Up to " + Money.fmt(b), "to", String.valueOf(b)));
            boolean manager = Roster.api.count(s, q.account, StaffRole.MANAGER) > 0;
            parts.add(row("deskparts", "Buying missing parts: " + (d.budget == 0 ? "off" : "up to " + Money.fmt(d.budget) + " a game day"),
                    d.budget == 0 ? plants.equals(List.of(Plant.INGOT)) ? "You bring ore and coal, or press Buy material at an ingot. With an amount here the Ore and Fuel Buyer does it." : "You bring the material, or press Buy missing parts at an order." : "Bought from the shops for orders made here, paid by " + who + ". Used today: " + Money.fmt(d.spentDay == Bank.day(s) ? d.spent : 0) + ". "
                            + (manager ? "Your Manager buys while you are away." : "Works while you are online; hire a Manager for when you are away.") + (d.why.isEmpty() ? "" : " Last try: " + d.why), a.toArray(new Action[0])));
            for (Order o : OrderManager.get(s).orders(p.getUUID())) if (!o.state.over() && plants.stream().anyMatch(x -> Floor.plantOrder(o, x))) parts.add(order(p, o));
        }
        if (!now.isEmpty()) out.put("This facility", now);
        if (!make.isEmpty()) out.put("What to make", make);
        out.put("Finished goods", sell);
        if (!parts.isEmpty()) out.put("Parts and open orders", parts);
    }

    /** 040 parity2: the button that buys the material for one load of this ingot. */
    private static void ore(ServerPlayer p, Desk d, Claim home, String item, List<Action> out) {
        Ingots.Buy b = home == null ? null : Ingots.ask(p, d, home, item);
        if (b == null || b.why().isEmpty() && b.items().isEmpty()) return;
        if (!b.why().isEmpty()) { out.add(act("client:why", "Buy material", "why", b.why())); return; }
        List<String> what = new ArrayList<>();
        b.items().forEach((i, n) -> what.add(n + " " + Prices.nice(Prices.idOf(i))));
        CompoundTag t = new CompoundTag();
        t.putString("item", item); t.putLong("shown", b.price());
        t.putString("ask", "Buy " + String.join(", ", what) + " for " + Money.fmt(b.price()) + "? It goes into the chests by the furnace.");
        out.add(new Action("desk:ore", "Buy material: " + Money.fmt(b.price()), t, true));
    }

    private static Action ask(String id, String label, int n, long money) {
        CompoundTag t = new CompoundTag();
        t.putString("ask", "Sell " + n + " finished goods for about " + Money.fmt(money) + "? Goods for open orders stay.");
        return new Action(id, label, t, true);
    }

    private static Row order(ServerPlayer p, Order o) {
        CompoundTag t = new CompoundTag();
        t.putInt("order", o.id);
        CompoundTag cancel = t.copy();
        cancel.putString("ask", "Cancel order #" + o.id + ": " + o.qty + " " + Prices.nice(o.item) + "? It is then no longer made again by itself.");
        for (Plant x : Plant.values()) if (Floor.plantOrder(o, x)) { cancel.putString("plant", x.name()); break; }
        List<Action> a = new ArrayList<>();
        if (PartsNow.on() && (o.state == Order.State.BLOCKED || o.note.contains(Order.THEN))) a.add(new Action("desk:parts", PartsNow.label(p, o.id), t, false));
        a.add(new Action("floor:cancel", "Cancel", cancel, true));
        return row("deskorder" + o.id, "Order #" + o.id + ": " + o.qty + " " + Prices.nice(o.item) + (o.paused ? " (paused)" : ""), o.note.isEmpty() ? "Being planned." : brief(o.note), a.toArray(new Action[0]));
    }

    private static final java.util.regex.Pattern NEEDS = java.util.regex.Pattern.compile("You need an? ([^:.]+?) for order #");

    /** An order's note on a card: which machines, what is missing. The long version stays in the Orders app. */
    static String brief(String note) {
        if (note.length() <= 170) return note;
        java.util.Set<String> machines = new java.util.LinkedHashSet<>();
        java.util.regex.Matcher m = NEEDS.matcher(note);
        while (m.find()) machines.add(m.group(1));
        StringBuilder out = new StringBuilder();
        if (!machines.isEmpty()) out.append("Machines to get first (Machines tab or Hartmann Machine Tools): ").append(String.join(", ", machines)).append(". ");
        int from = note.indexOf("Missing: "), to = from < 0 ? -1 : note.indexOf(". ", from);
        if (from >= 0) {
            String[] parts = note.substring(from + 9, to < 0 ? note.length() : to).split(", ");
            out.append("Missing: ").append(String.join(", ", java.util.Arrays.copyOf(parts, Math.min(5, parts.length))));
            if (parts.length > 5) out.append(" and ").append(parts.length - 5).append(" more");
            out.append(". ");
        }
        int way = note.indexOf("On the way: "), end = way < 0 ? -1 : note.indexOf(". ", way);   // 042 parts
        if (way >= 0) out.append(end < 0 ? note.substring(way) : note.substring(way, end + 1)).append(' ');
        int melt = note.indexOf("Your Crystal Grower melts"), stop = melt < 0 ? -1 : note.indexOf(". ", melt);
        if (melt >= 0) out.append(stop < 0 ? note.substring(melt) : note.substring(melt, stop + 1)).append(' ');
        if (from >= 0 && note.contains("Press Buy missing parts")) out.append("Press Buy missing parts. ");
        // 043 share: where the parts come from, before what is missing
        List<String> told = net.indcomplex.orders.Share.told(note);
        if (!told.isEmpty()) {
            String parts1 = String.join(" ", told.subList(0, Math.min(4, told.size())));
            if (out.length() > 0) return parts1 + " " + out.toString().trim();
            int first = note.indexOf(". ");
            return (first > 0 && first < 120 && !told.contains(note.substring(0, first + 1)) ? note.substring(0, first + 1) + " " : "") + parts1;
        }
        if (out.length() > 0) return out.toString().trim();
        int cut = note.indexOf(". ", 90);
        return cut < 0 || cut > 220 ? note.substring(0, 167) + "..." : note.substring(0, cut + 1);
    }

    // ------------------------------------------------------------------ presses
    static Outcome press(ServerPlayer p, Places.Place q, String action, CompoundTag a) {
        if (!on()) return Outcome.no("This is switched off on this server.");
        MinecraftServer s = p.server;
        OrderManager om = OrderManager.get(s);
        if (action.equals("desk:parts")) {
            Order o = om.order(a.getInt("order"));
            if (o == null || o.state.over() || !o.owner.equals(p.getUUID())) return Outcome.no("That order is gone.");
            PartsNow.Said said = PartsNow.press(p, o);
            return new Outcome(said.ok(), said.text());
        }
        if (!boss(p, q)) return Outcome.no("Only the owner or a partner can do that.");
        Desk d = open(p, q);
        if (d == null) return Outcome.no("Nothing stands here that could be run.");
        DeskData.get(s).setDirty();
        String item = a.getString("item");
        switch (action) {
            case "desk:pause" -> {
                if (d.paused) {
                    for (int id : d.held) om.setPaused(id, false);
                    d.held.clear();
                    d.paused = d.contracts = false;
                    return Outcome.yes("Running again.");
                }
                List<Order> work = work(p, q, d).stream().filter(o -> !o.paused).toList();
                List<Order> urgent = work.stream().filter(o -> urgent(s, o)).toList();
                boolean keep = a.getString("how").equals("keep") && !urgent.isEmpty();
                if (!urgent.isEmpty() && !keep && !a.getString("how").equals("all"))   // an old page, or a contract that came in since
                    return Outcome.no("That would also stop " + named(s, urgent) + ". Look at the page again and choose.");
                for (Order o : work) if (!keep || !urgent.contains(o)) { om.setPaused(o.id, true); d.held.add(o.id); }
                d.paused = true;
                d.contracts = keep;
                if (keep) return Outcome.yes("Paused. Only " + named(s, urgent) + " goes on.");
                return Outcome.yes("Paused. Work in the machines is finished, nothing new is started.");
            }
            case "desk:contracts" -> {   // 040 parity2
                List<Order> go = heldUrgent(s, d);
                if (!d.paused || go.isEmpty()) return Outcome.no("No contract waits here.");
                for (Order o : go) { om.setPaused(o.id, false); d.held.remove(o.id); }
                d.contracts = true;
                return Outcome.yes("Work goes on for " + named(s, go) + ". The rest stays paused.");
            }
            case "desk:ore" -> {
                Claim home = claim(s, d);
                String why = home == null ? "This land has changed hands." : Ingots.buy(p, d, home, item, a.getLong("shown"));
                return why == null ? Outcome.yes("Bought. It lies in the chests by the furnace.") : Outcome.no(why);
            }
            case "desk:crate" -> {   // 040 leadfix
                String why = DeskCrate.put(p, q, d, a.getLong("shown"));
                scan(s, d);
                if (!why.isEmpty()) return Outcome.no(why);
                d.stop = "";
                if (!d.paused) again(s, d, om);
                BlockPos at = DeskCrate.near(s, d, p.getUUID(), -1);
                return Outcome.yes("The Shipping Crate stands by the machines" + (at == null ? "." : " at " + at.getX() + ", " + at.getZ() + "."));
            }
            case "desk:keep", "desk:more", "desk:less", "desk:stop" -> {
                Plant x = plantOf(item);
                if (x == null || !plants(p, q).contains(x)) return Outcome.no("That is not made here.");
                if (!Floor.mine(p, Floor.team(p, q, x))) return Outcome.no("Hire the crew first. A crew works only for the player who hired it.");
                Keep k = d.keep.get(item);
                if (action.equals("desk:stop")) {
                    if (d.keep.remove(item) == null) return Outcome.no("That is already off.");
                    return Outcome.yes("No more " + Prices.nice(item) + " after the open order.");
                }
                int lot = lot(x, item);
                if (k == null) {
                    if (!action.equals("desk:keep")) return Outcome.no("That is off. Press Keep making first.");
                    k = new Keep();
                    k.item = item; k.who = p.getUUID(); k.limit = lot * 2;
                    d.keep.put(item, k);
                    for (Order o : om.orders(k.who)) if (!o.state.over() && o.item.equals(item) && d.orders.contains(o.id)) k.order = o.id;   // one is still being made
                    if (!d.paused) again(s, d, om);
                } else {
                    if (!hired(s, d, r -> r.plant == x, k.who)) k.who = p.getUUID();   // the one who set it has no crew here any more
                    int i = 0;
                    while (i < TIMES.length - 1 && lot * TIMES[i] < k.limit) i++;
                    i = Math.max(0, Math.min(TIMES.length - 1, i + (action.equals("desk:more") ? 1 : action.equals("desk:less") ? -1 : 0)));
                    k.limit = Math.min(640, lot * TIMES[i]);
                }
                return Outcome.yes(Prices.nice(item) + " are made until " + k.limit + " lie in the crate." + (d.paused ? " The facility is paused." : d.stop.isEmpty() ? "" : " Not yet: " + d.stop));
            }
            case "desk:tick" -> {
                if (!d.tick.remove(item)) {
                    if (Prices.item(item) == null || !product(Prices.item(item)) && !Ingots.makes(Prices.item(item))) return Outcome.no("That is not something made here.");
                    d.tick.add(item);
                }
                return Outcome.yes("");
            }
            case "desk:who" -> {
                d.handler = !d.handler;
                return Outcome.yes(d.handler ? "The clerk sells the ticked goods from now on." : "Nothing is sold until you press Sell.");
            }
            case "desk:budget" -> {
                long to = -1;
                for (long b : BUDGETS) if (String.valueOf(b).equals(a.getString("to"))) to = b;
                if (to < 0) return Outcome.no("No such amount.");
                d.budget = to;
                d.why = "";
                return Outcome.yes(to == 0 ? "Parts are no longer bought by themselves." : "Missing parts are bought for up to " + Money.fmt(to) + " a game day.");
            }
            case "desk:sellall", "desk:sellticked" -> {
                Sale x = sell(s, d, action.equals("desk:sellall") ? null : Set.copyOf(d.tick), true);
                return x.n() > 0 ? Outcome.yes("Sold " + x.n() + " finished goods for " + Money.fmt(x.money()) + "." + (x.kept().isEmpty() ? "" : " " + x.kept()))
                        : Outcome.no(x.kept().isEmpty() ? "There is nothing to sell in the crate." : x.kept());
            }
            default -> { return Outcome.no("That button does nothing here."); }
        }
    }

    // ------------------------------------------------------------------ the one line on top
    record Status(int light, String text, String detail, List<Action> fix) {}

    /** What is in the way here, first thing first; null = not a factory with its own crew. */
    static Status status(ServerPlayer p, Places.Place q) {
        List<Plant> plants = plants(p, q);
        if (plants.isEmpty() || plants.stream().allMatch(x -> x.metal() && Floor.team(p, q, x).isEmpty()) && !Places.onlyMill(p, q)) return null;
        MinecraftServer s = p.server;
        Desk d = peek(s, q);
        List<Order> open = new ArrayList<>();
        for (Order o : OrderManager.get(s).orders(p.getUUID())) if (!o.state.over() && plants.stream().anyMatch(x -> Floor.plantOrder(o, x))) open.add(o);
        int hired = 0, all = 0;
        boolean machine = false, mine = false;
        for (Plant x : plants) {
            var crew = Floor.team(p, q, x);
            boolean at = !Floor.machines(p, q, x).isEmpty();
            machine |= at;
            if (at && crew.isEmpty() && plants.size() > 1) continue;   // a second kind of machine nobody was hired for yet
            hired += crew.size(); all += x.roles().size();
            mine |= Floor.mine(p, crew);
        }
        if (!machine) return new Status(MyState.AMBER, "The crew has no machine here", "Without machines nobody works and nobody is paid.", List.of(page("MACHINES", "Buy machines")));
        if (d != null && d.paused && !heldUrgent(s, d).isEmpty()) return new Status(MyState.RED, "Paused: a contract stands still", "The pause also stops " + named(s, heldUrgent(s, d)) + ".",
                boss(p, q) ? pauseButtons(p, q, d) : List.of());   // 040 parity2
        if (d != null && d.paused && d.contracts) return new Status(MyState.AMBER, "Paused, contracts go on", "Nothing else is made or sold.", boss(p, q) ? List.of(act("desk:pause", "Start again", "", "")) : List.of());
        if (d != null && d.paused) return new Status(MyState.AMBER, "Paused", "Nothing new is made or sold.", boss(p, q) ? List.of(act("desk:pause", "Start again", "", "")) : List.of());
        boolean working = open.stream().anyMatch(o -> o.state == Order.State.MAKING && !o.paused);
        if (hired == 0) return working ? new Status(MyState.GREEN, "Making " + open.size() + " open orders", "Machinists or robots do the work.", List.of(page("MAKE", "Make and sell")))
                : new Status(MyState.AMBER, "Nobody works here", "Hire the crew: they run the machines and carry the goods.", List.of(page("STAFF", "Hire the crew")));
        if (!mine) return new Status(MyState.GREY, "The crew works for the player who hired it", "", List.of());
        Order stuck = open.stream().filter(o -> o.state == Order.State.BLOCKED && !o.paused).findFirst().orElse(null);
        if (stuck != null && !working) {
            List<Action> fix = new ArrayList<>();
            for (Action a : order(p, stuck).actions()) if (a.id().equals("desk:parts")) fix.add(a);
            fix.add(page("MAKE", "See the order"));
            return new Status(MyState.RED, "Order #" + stuck.id + " for " + Prices.nice(stuck.item) + " cannot go on", brief(stuck.note), fix);
        }
        if (hired < all) return new Status(MyState.AMBER, hired + " of " + all + " people hired", (working ? "Work goes on, but some steps stand still. " : "") + "The Staff tab says what each one does.", List.of(page("STAFF", "Hire the others")));
        long worth = 0;
        int n = 0;
        if (d != null) for (var e : d.goods().entrySet()) { long w = worth(s, e.getKey(), e.getValue()); worth += w; if (w > 0) n += e.getValue(); }
        if (open.isEmpty() && d != null && !d.stop.isEmpty() && !d.keep.isEmpty()) return new Status(MyState.AMBER, "Nothing new is made", d.stop,
                boss(p, q) ? List.of(DeskCrate.button(q, d, s), page("MAKE", "Make and sell")) : List.of(page("MAKE", "Make and sell")));
        if (open.isEmpty() && d != null && !d.melt.isEmpty() && Floor.team(p, q, Plant.INGOT).containsKey(FabRole.ING_FURNACE)
                && d.keep.keySet().stream().anyMatch(k -> plantOf(k) == Plant.INGOT)) {   // 040 parity2
            boolean melting = d.melt.startsWith("Melting") || d.melt.startsWith("Loading");
            if (melting || !d.melt.equals("Stock is full")) return new Status(melting ? MyState.GREEN : MyState.AMBER, d.melt, melting ? "" : "The furnaces wait for this.", List.of(page("MAKE", melting ? "Make and sell" : "Fix it")));
        }
        if (open.isEmpty()) return n > 0 && (d == null || !d.handler)
                ? new Status(MyState.AMBER, n + " finished goods wait, about " + Money.fmt(worth), "Sell them, or let the clerk sell by himself.", List.of(page("MAKE", "Sell them")))
                : d != null && !d.keep.isEmpty() ? new Status(MyState.GREEN, "Stock is full", d.why.isEmpty() ? "The crew starts again when goods leave the crate." : d.why, List.of(page("MAKE", "Make and sell")))
                : new Status(MyState.AMBER, "The crew has nothing to make", "Pick products on Make and sell.", List.of(page("MAKE", "Pick products")));
        Order first = open.stream().filter(o -> o.state == Order.State.MAKING && !o.paused).findFirst().orElse(open.get(0));
        return new Status(working ? MyState.GREEN : MyState.AMBER, (working ? "Making " : "Order open: ") + first.qty + " " + Prices.nice(first.item) + (open.size() > 1 ? " and " + (open.size() - 1) + " more orders" : ""),
                first.paused ? "Paused." : first.note, List.of(page("MAKE", "Make and sell")));
    }

    // ------------------------------------------------------------------ money
    /** Sales from the crates of this place today, -1 = it keeps no such record. */
    static long today(MinecraftServer s, Places.Place q) {
        Desk d = on() ? peek(s, q) : null;
        return d == null ? -1 : PlaceBook.get(s).today("desk:" + d.at, Bank.day(s));
    }

    static void money(ServerPlayer p, Places.Place q, List<Row> out) {
        Desk d = on() ? peek(p.server, q) : null;
        if (d == null) return;
        long wages = 0;
        for (Plant x : plants(p, q)) for (FabRole r : Floor.team(p, q, x).keySet()) wages += r.wage;
        out.add(row("deskwages", "Crew wages " + Money.fmt(wages) + " a game day", "Paid each game day by the account that has this land."));
        if (d.budget > 0 || d.bought > 0) out.add(row("deskbought", "Parts bought by themselves: " + Money.fmt(d.bought) + " so far", "Today " + Money.fmt(d.spentDay == Bank.day(p.server) ? d.spent : 0) + " of " + Money.fmt(d.budget) + ".", page("MAKE", "Change")));
        out.add(row("desksold", "Sold from the crate: " + Money.fmt(d.sold) + " so far", "Contracts pay the account that won them and are not in this number.", page("MAKE", "Make and sell")));
    }

    /** What is held here, for the Stock page: true = the containers were seen at least once. */
    static boolean stock(ServerPlayer p, Places.Place q, Map<String, List<Row>> out) {
        Desk d = Crew.role(p.server, q.account, p.getUUID()) >= BizData.EMPLOYEE ? open(p, q) : null;
        if (d == null || d.seen == 0) return false;
        List<Row> crate = new ArrayList<>(), chests = new ArrayList<>();
        String ago = ago(p.server, d);
        d.goods().forEach((id, n) -> crate.add(row("dg" + id, String.format(Locale.US, "%,d", n) + " x " + Prices.nice(id), "")));
        if (!crate.isEmpty()) crate.add(row("dgsell", "Sell or ship them", ago, page("MAKE", "Make and sell")));
        d.stock().entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(60).forEach(e -> chests.add(row("ds" + e.getKey(), String.format(Locale.US, "%,d", e.getValue()) + " x " + Prices.nice(e.getKey()), "")));
        if (chests.isEmpty()) chests.add(row("dsnone", "The chests here are empty", ago));
        if (!crate.isEmpty()) out.put("Finished goods in the shipping crate", crate);
        out.put("In chests and barrels" + (ago.isEmpty() ? "" : " (" + ago.substring(0, ago.length() - 1).toLowerCase(Locale.ROOT) + ")"), chests);
        return true;
    }
}
