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
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.Smelters;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.storage.ExportDockBE;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Supplies {
    private Supplies() {}

    /** Ticks from buying to the goods being in the chest. */
    public static final long LEAD = 300;
    private static final long[] STEPS = {0, 1_000, 5_000, 10_000, 25_000, 50_000, 100_000, 250_000, 500_000, 1_000_000, 2_500_000};
    private static final Map<UUID, String> LAST_SKIP = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<UUID, Long> SKIP_LOGGED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Concise diagnostic reason if the last Supplies.round skipped buying for owner (e.g. unloaded facility chunks), else "". */
    public static String lastSkip(UUID owner) { return owner == null ? "" : LAST_SKIP.getOrDefault(owner, ""); }

    /** Held reason ("h|..." or "n|...") recorded in SupplyData for this account and order, else "". */
    public static String heldReason(MinecraftServer s, String account, int orderId) {
        if (s == null || account == null || account.isEmpty()) return "";
        return SupplyData.get(s).peek(account).held.getOrDefault(orderId, "");
    }

    private static String formatEta(long ticks) {
        if (ticks < 1200) return Math.max(1, (ticks + 19) / 20) + " s.";
        return ((ticks + 1199) / 1200) + " min.";
    }

    public static boolean on() { return Lanes.on("managerbuy") && Crew.on(); }

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 40 == 13) arrive(e.getServer(), Bank.now(e.getServer()));
        });
        // an imported block that was put down and broken again would be a fresh one
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> {
            if (!(e.getItemStack().getItem() instanceof net.minecraft.world.item.BlockItem) || !isImport(e.getItemStack())) return;
            e.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
            if (!e.getLevel().isClientSide) e.getEntity().displayClientMessage(Component.literal("Imported parts are for building things, they can't be placed."), true);
        });
        net.indcomplex.core.Checks.add("managerbuy", SupplyCheck::run);
        net.indcomplex.core.Checks.add("crateroom", SupplyCheck::crateroom);
        net.indcomplex.core.Checks.add("partsbuy", PartsCheck::run);
    }

    // ------------------------------------------------------------------ shops
    record Offer(String sup, String shop, long price) {}

    /** Materials, parts and tooling only: never a machine, a vehicle or a weapon. */
    public static boolean allowed(Item item) {
        String id = Prices.idOf(item), cat = Prices.cat(id), path = Prices.path(id);
        return Prices.priced(id) && !cat.isEmpty() && !cat.equals(Prices.MACHINE) && !cat.equals("ARMS") && (!cat.equals(Prices.BOUGHT) || !(item instanceof net.minecraft.world.item.BlockItem) && input(item))   // robots and planes stay out, what a job takes (photoresist, wiring) is material
                && !path.matches(NEVER) && usable(item);
    }

    private static final Map<Item, Boolean> USABLE = new HashMap<>();
    /** 0421: does every job that lists it take the piece as it is delivered? A finished wafer comes without a grade and without the Quality Lab's stamp, so it is never sold: the order names the machine that makes it. */
    public static boolean usable(Item item) {
        return USABLE.computeIfAbsent(item, i -> {
            ItemStack bought = goods(i, 1, true);
            for (Job j : Jobs.all()) for (Job.Input in : j.inputs()) if (items(in.ingredient()).contains(i) && !in.ingredient().test(bought)) return false;
            return true;
        });
    }
    private static final String NEVER = "car_.*|.*_truck|.*_robot|.*_drone|.*_plane|.*_sword|manpads.*";

    /** The day the shops' goods and prices are read for: today, or the day a self-check picked (some goods are only on sale on some days). */
    static long testDay = -1;
    static long marketDay(MinecraftServer s) { return testDay >= 0 ? testDay : Bank.day(s); }

    /** A plain supply shop on the Market: buying here works without having met it. Traders have to be met first. */
    private static boolean ordinary(String sup) {
        return !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup) && Companies.get(sup) != null && Companies.get(sup).kind() == Companies.Kind.SUPPLIER;
    }

    static Offer offer(ServerPlayer boss, UUID owner, Item item, int n) {
        if (!allowed(item)) return null;
        MinecraftServer s = boss.server;
        EconData d = EconData.get(s);
        String id = Prices.idOf(item);
        long day = marketDay(s);
        double factor = (Hooks.hasPerk.has(boss, "comms") ? 1.0 : 1.10) + (MarketEvents.has(day, MarketEvents.Type.PORT_CLOSURE) ? 0.15 : 0);
        Offer best = null;
        if (!noShops) for (String sup : Catalog.suppliers()) {
            if (net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup) || !ordinary(sup) && !d.isKnown(owner, sup) && !d.isKnown(boss.getUUID(), sup)) continue;
            if (d.tier(boss.getUUID()) < Catalog.tierReq(sup)) continue;
            long u = Catalog.unit(sup, id, day, n);
            if (u <= 0) continue;
            if (Prices.cat(id).equals(Prices.BOUGHT)) u = Math.max(u, (long) Math.ceil(Prices.topAny(id, day) * 1.06));   // no trader anywhere pays more for it than it costs here
            long price = Math.round(u * (double) n * factor);
            if (best == null || price < best.price) best = new Offer(sup, Companies.get(sup).name(), price);
        }
        if (best == null) {   // 040 parity2: base metals never run out for the supply buyer, only the price is higher
            double each = wholesale(id, day);
            if (each > 0) best = new Offer(WHOLESALE, id.equals(EPOXY) ? "Resin wholesaler" : "Metal wholesaler", (long) Math.ceil(each * n * factor));
        }
        if (best == null) {
            double each = imported(s, item, day);
            if (each > 0) best = new Offer(IMPORT, "Import", (long) Math.ceil(each * n * factor));
        }
        return best;
    }

    static final String IMPORT = "import";
    static final String PARTS_DESK = "parts_desk";
    private static final String MARK = "indc_import";

    /** Bought as an import: jobs take it, orders do not (they would pay their fee for no work). */
    public static boolean isImport(ItemStack x) {
        var d = x.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        return d != null && d.contains(MARK);
    }

    /** n of a bought item, an import with its mark. Vanilla things need none: no order asks for them. */
    static ItemStack goods(Item item, int n, boolean imported) {
        ItemStack x = new ItemStack(item, n);
        if (imported && Prices.idOf(item).startsWith("indcomplex:")) mark(x, true);
        return x;
    }
    /** Puts the import mark on a stack, or takes it off a copy that is only compared. */
    public static void mark(ItemStack x, boolean imported) {
        if (!imported) {
            if (isImport(x)) { x.remove(net.minecraft.core.component.DataComponents.CUSTOM_DATA); x.set(net.minecraft.core.component.DataComponents.LORE, net.minecraft.world.item.component.ItemLore.EMPTY); }   // the item has empty lore by itself: "removed" would keep it from stacking
            return;
        }
        CompoundTag t = new CompoundTag();
        t.putBoolean(MARK, true);
        x.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(t));
        x.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("Imported: for building things, orders do not take it"))));
    }

    /** 043 chain: n pieces as a shop delivers them, in full stacks. */
    public static List<ItemStack> parcel(Item item, int n, String shop) {
        List<ItemStack> out = new ArrayList<>();
        boolean imp = "Import".equals(shop) || net.indcomplex.defense.industry.PartsDesk.SHOP_NAME.equals(shop);
        for (int max = new ItemStack(item).getMaxStackSize(); n > 0; n -= max) out.add(goods(item, Math.min(n, max), imp));
        return out;
    }

    public static ItemStack importsForCheck(Item item, int n) { return goods(item, n, true); }

    public static boolean sold(MinecraftServer s, UUID owner, Item item) {
        ServerPlayer p = s.getPlayerList().getPlayer(owner);
        if (p != null) return offer(p, owner, item, 1) != null;
        String id = Prices.idOf(item);
        long day = marketDay(s);
        return imported(s, item, day) > 0 || allowed(item) && (wholesale(id, day) > 0
                || Catalog.suppliers().stream().anyMatch(x -> !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(x) && ordinary(x) && Catalog.tierReq(x) <= 0 && Catalog.unit(x, id, day, 1) > 0));
    }
    private static Offer cost(MinecraftServer s, UUID owner, Item item, int n) {
        ServerPlayer p = s.getPlayerList().getPlayer(owner);
        if (p != null) return offer(p, owner, item, n);
        String id = Prices.idOf(item);
        long day = marketDay(s);
        double best = 0;
        if (allowed(item)) {
            if (!noShops) for (String x : Catalog.suppliers()) {
                if (net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(x) || !ordinary(x) || Catalog.tierReq(x) > 0) continue;
                double u = Catalog.unit(x, id, day, n);
                if (u > 0 && (best == 0 || u < best)) best = u;
            }
            if (best == 0) best = wholesale(id, day);
        }
        String from = best > 0 ? "" : IMPORT;
        if (best == 0) best = imported(s, item, day);
        return best <= 0 ? null : new Offer(from, "", (long) Math.ceil(best * n));
    }

    public static long importCost(MinecraftServer s, UUID owner, Item item, int n) {
        Offer f = cost(s, owner, item, n);
        return f != null && f.sup.equals(IMPORT) ? f.price : 0;
    }

    /** 0421: would the material of this job for n pieces cost less than so much? */
    public static boolean cheaper(MinecraftServer s, UUID owner, Job j, int n, long than) {
        long all = 0;
        for (Job.Input in : j.inputs()) {
            long low = Long.MAX_VALUE;
            for (Item i : items(in.ingredient())) {
                Offer f = cost(s, owner, i, in.count() * ((n + j.outCount() - 1) / j.outCount()));
                if (f != null && f.price < low) low = f.price;
            }
            if (low == Long.MAX_VALUE) return false;
            all += low;
        }
        return all < than;
    }
    /** Self-check: as on a day no shop has anything. */
    static boolean noShops;

    /** One way to use a part up: a job, a furnace or a recipe, with every input and how many of it. */
    record Use(String name, Item out, int n, List<Map.Entry<List<Item>, Integer>> in) {
        /** The share of what is made that one x stands for, by the list prices of all inputs. */
        double share(Item x) {
            double all = 0;
            for (var e : in) all += e.getValue() * (e.getKey().contains(x) ? worth(x) : e.getKey().stream().mapToDouble(Supplies::worth).min().orElse(0));
            return all <= 0 ? 0 : n * worth(x) / all;
        }
    }
    private static Map<Item, List<Use>> uses = Map.of();
    private static Object usesOf;
    private static final Map<Item, Double> IMPORTS = new HashMap<>();
    private static long importDay = Long.MIN_VALUE;

    static Map<Item, List<Use>> uses(MinecraftServer s) {
        if (usesOf == s.getRecipeManager()) return uses;
        List<Use> all = new ArrayList<>();
        for (Job j : Jobs.all()) all.add(new Use(j.id(), j.output().get().asItem(), j.outCount(), j.inputs().stream().map(x -> Map.entry(items(x.ingredient()), x.count())).toList()));
        for (SmeltRecipe r : Smelters.ALL) all.add(new Use(r.id(), r.output().get(), r.outCount(), r.inputs().stream().map(x -> Map.entry(x.items(), x.count)).toList()));
        for (var h : s.getRecipeManager().getRecipes()) {
            ItemStack out = h.value().getResultItem(s.registryAccess());
            if (!out.isEmpty()) all.add(new Use("craft " + h.id(), out.getItem(), out.getCount(), h.value().getIngredients().stream().filter(x -> !x.isEmpty()).map(x -> Map.entry(items(x), 1)).toList()));
        }
        Map<Item, List<Use>> by = new HashMap<>();
        for (Use u : all) {
            Set<Item> in = new LinkedHashSet<>();
            u.in.forEach(e -> in.addAll(e.getKey()));
            for (Item i : in) by.computeIfAbsent(i, k -> new ArrayList<>()).add(u);
        }
        uses = by; usesOf = s.getRecipeManager();
        USABLE.clear();
        IMPORTS.clear();
        return by;
    }

    private static List<Item> items(net.minecraft.world.item.crafting.Ingredient i) { return java.util.Arrays.stream(i.getItems()).map(ItemStack::getItem).toList(); }

    static double worth(Item i) { String id = Prices.idOf(i); return Math.max(Prices.base(id), Prices.vanillaValue(id)); }

    /** The most anybody pays for one: a buyer, or somebody at a counter at list price. */
    static double pays(Item i, long day) { return Math.max(worth(i), Prices.topAny(Prices.idOf(i), day)); }

    /** Never a finished weapon, vehicle or robot, a machine, or anything no job takes (except fusion_fuel_cell for fusion power refueling). */
    static boolean importable(Item item) {
        String id = Prices.idOf(item), cat = Prices.cat(id);
        return (input(item) || item instanceof MachineItems.InsertItem || id.equals("indcomplex:fusion_fuel_cell")) && worth(item) > 0 && !cat.equals(Prices.MACHINE) && !cat.equals("ARMS")
                && !(cat.equals(Prices.BOUGHT) && item instanceof net.minecraft.world.item.BlockItem) && !Prices.path(id).matches(NEVER) && !Prices.path(id).matches(ARMED) && usable(item);
    }
    private static final String ARMED = ".*(warhead|missile|torpedo|bomb|rifle|carbine|pistol|shotgun|minigun|grenade|ammo|_shells|rail_slug|artillery|mortar|_jet|airliner|helicopter|spacecraft|satellite|orbital_rocket).*";

    /** One imported piece: half above list price, and a fifth above what anybody pays for it or for its share of anything made of it. 0 = not imported. */
    static double imported(MinecraftServer s, Item item, long day) {
        if (!on() || !importable(item)) return 0;
        List<Use> in = uses(s).getOrDefault(item, List.of());
        if (importDay != day) { IMPORTS.clear(); importDay = day; }
        return IMPORTS.computeIfAbsent(item, i -> {
            double top = pays(i, day);
            for (Use u : in) {
                String outId = Prices.idOf(u.out);
                if (net.indcomplex.shipyard.NavalParts.listed(outId) || net.indcomplex.shipyard.ShipParts.isNuclearPart(outId)) continue;
                top = Math.max(top, u.share(i) * pays(u.out, day));
            }
            return Math.max(worth(i) * 1.5, top * 1.2);
        });
    }

    // 040 parity2: below
    private static final String WHOLESALE = "metal_wholesaler", EPOXY = "indcomplex:epoxy_resin";
    /** Metal -> what it is melted or packed into, "id:how many of the metal one takes": nobody may pay more for that than the metal costs. */
    private static final Map<String, List<String>> METALS = Map.ofEntries(
            Map.entry("minecraft:coal", List.of()),   // every furnace burns it
            Map.entry(EPOXY, List.of()),   // every chip takes it, and its only shop is in person with 12 a day: at an import's price no chip would pay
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
    private static final Set<String> GEN_DIESEL_ORDERS = Set.of(
            "indcomplex:heavy_naval_radar", "indcomplex:array_radar", "indcomplex:sam_radar_e");

    private static boolean orderAllowsGenDiesel(String orderItem, Item item) {
        if (orderItem == null || item == null || !"indcomplex:gen_diesel".equals(Prices.idOf(item))) return false;
        if (GEN_DIESEL_ORDERS.contains(orderItem)) return true;
        Item out = Prices.item(orderItem);
        if (out == null) return false;
        for (Job j : OrderManager.jobs(out)) {
            for (Job.Input in : j.inputs()) {
                for (ItemStack s : in.ingredient().getItems()) if (s.is(item)) return true;
            }
        }
        return false;
    }

    private static Offer offerGenDiesel(ServerPlayer boss, UUID owner, Item item, int n) {
        if (boss == null || item == null || n <= 0) return null;
        MinecraftServer s = boss.server;
        EconData d = EconData.get(s);
        String id = Prices.idOf(item);
        long day = marketDay(s);
        double factor = (Hooks.hasPerk.has(boss, "comms") ? 1.0 : 1.10) + (MarketEvents.has(day, MarketEvents.Type.PORT_CLOSURE) ? 0.15 : 0);
        Offer best = null;
        if (!noShops) for (String sup : Catalog.suppliers()) {
            if (net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup) || !ordinary(sup) && !d.isKnown(owner, sup) && !d.isKnown(boss.getUUID(), sup)) continue;
            if (d.tier(boss.getUUID()) < Catalog.tierReq(sup)) continue;
            long u = Catalog.unit(sup, id, day, n);
            if (u <= 0) continue;
            long price = Math.round(u * (double) n * factor);
            if (best == null || price < best.price) best = new Offer(sup, Companies.get(sup).name(), price);
        }
        if (best == null) {
            double w = worth(item);
            if (w > 0) best = new Offer(IMPORT, "Import", (long) Math.ceil(w * 1.5 * n * factor));
        }
        return best;
    }

    /** 043 defense_industry: quote with contract-scoped Parts Desk fallback for signed country defense contracts. */
    public static Quote quoteForContract(ServerPlayer boss, UUID owner, int contractId, Item item, int n) {
        Quote base = quote(boss, owner, item, n);
        if (contractId >= 0 && boss != null) {
            ContractBoard.Contract c = ContractBoard.get(boss.server).find(contractId);
            if (base == null && c != null && orderAllowsGenDiesel(c.item, item)) {
                Offer gd = offerGenDiesel(boss, owner, item, n);
                if (gd != null) base = new Quote(gd.price, gd.shop);
            }
            if (c != null && net.indcomplex.defense.industry.DefenseContracts.ours(c)) {
                Quote desk = net.indcomplex.defense.industry.PartsDesk.quote(boss.server, c, item, n);
                if (desk != null && (base == null || desk.price() < base.price())) return desk;
            }
        }
        return base;
    }
    /** Order-aware offer: checks regular Market shops plus contract-scoped Defense Parts Desk when applicable. */
    static Offer offerFor(ServerPlayer boss, UUID owner, Order o, Item item, int n) {
        Offer base = offer(boss, owner, item, n);
        if (base == null && o != null && orderAllowsGenDiesel(o.item, item)) {
            base = offerGenDiesel(boss, owner, item, n);
        }
        if (o != null && o.contractId >= 0 && boss != null) {
            ContractBoard.Contract c = ContractBoard.get(boss.server).find(o.contractId);
            if (c != null && net.indcomplex.defense.industry.DefenseContracts.ours(c)) {
                Quote desk = net.indcomplex.defense.industry.PartsDesk.quote(boss.server, c, item, n);
                if (desk != null && (base == null || desk.price() < base.price())) return new Offer(PARTS_DESK, desk.shop(), desk.price());
            }
        }
        return base;
    }
    /** Why quote() has nothing. */
    public static String why(MinecraftServer s, Item item) { return source(s, item); }

    static final String SILICON = "indcomplex:metallurgical_silicon";

    record Needs(OrderManager.Shortage sh, Map<Integer, Integer> melts, String lacks) {
        /** What stays to be done by hand for this order, "" = nothing. */
        String todo(OrderManager.Lack l) {
            String out = melts.containsKey(l.order()) && !lacks.isEmpty() ? "To melt the Metallurgical Silicon: " + lacks + "." : "";
            return l.idle().isEmpty() ? out : (out.isEmpty() ? "" : out + " ") + "Nobody works at the " + l.idle() + ": hire a worker for it or send a robot.";
        }
    }

    /** {@link OrderManager#shortage}, with the raw material of what no shop sells and the fab crew melts (silicon) in place of the part. null = nothing can be seen.
     *  self = bought without asking: silicon whose material is there is then not imported for a mere power cut. */
    static Needs needs(ServerPlayer boss, UUID owner, Map<Item, Integer> coming, boolean self) {
        return needs(boss, owner, coming, self, o -> true);
    }

    static Needs needs(ServerPlayer boss, UUID owner, Map<Item, Integer> coming, boolean self, java.util.function.Predicate<Order> buyable) {
        OrderManager.Shortage sh = OrderManager.get(boss.server).shortage(owner, coming, i -> offer(boss, owner, i, 1) != null, buyable);
        if (sh == null) return null;
        Item mg = item(SILICON);
        Map<Integer, Integer> melts = new HashMap<>();
        if (!net.indcomplex.chips.FabCrew.on() || sh.orders().stream().noneMatch(l -> l.missing().containsKey(mg))) return new Needs(sh, melts, "");
        var melt = net.indcomplex.chips.FabCrew.melt(boss.server, owner);
        Offer shop = offer(boss, owner, mg, 1);
        if (shop != null && !shop.sup.equals(IMPORT)) return new Needs(sh, melts, "");
        boolean cut = self && melt.lacks().startsWith("give ");   // only the power is off
        boolean can = melt.lacks().isEmpty() || cut;
        int made = melt.made() + (cut ? melt.cold() : 0);
        Map<Item, Integer> globalLeft = new HashMap<>(sh.left());
        List<SmeltRecipe> ways = Smelters.ALL.stream().filter(r -> r.output().get() == mg).toList();
        Set<Item> smeltInputs = new java.util.HashSet<>();
        for (SmeltRecipe r : ways) for (SmeltRecipe.In in : r.inputs()) smeltInputs.addAll(in.items());
        // Track local-yard smelt inputs per Chip Fab yard so distant-yard Quartz/Coal never suppresses buying Quartz/Coal for the Chip Fab's yard
        Map<String, Map<Item, Integer>> localLeftByYard = new HashMap<>();
        for (OrderManager.Lack l : sh.orders()) {
            if (!l.blockers().isEmpty() || !l.missing().containsKey(mg)) continue;
            BlockPos ref = l.chest() != null ? l.chest() : sh.chest();
            Map<Item, Integer> left;
            if (ref != null && sh.level() != null && !smeltInputs.isEmpty()) {
                ServerLevel lv = sh.level();
                int y = net.indcomplex.orders.Share.yard(lv, owner, ref);
                String yKey = y >= 0 ? "y:" + y : "p:" + ref.asLong();
                left = localLeftByYard.computeIfAbsent(yKey, k -> {
                    Map<Item, Integer> loc = new HashMap<>();
                    OrderManager om = OrderManager.get(boss.server);
                    Set<BlockPos> seen = new java.util.HashSet<>();
                    for (BlockPos q : om.spare(owner, lv, ref)) {
                        if (!seen.add(q) || !ChunkGate.has(lv, q) || outbox(lv, q)) continue;
                        if (!(Sites.same(lv, ref, q) || net.indcomplex.orders.Share.walk(lv, owner, ref, q) || net.indcomplex.chips.FabCrew.together(boss.server, owner, ref, q))) continue;
                        IItemHandler h = om.supply(lv, q);
                        if (h == null) continue;
                        for (int slot = 0; slot < h.getSlots(); slot++) {
                            ItemStack st = h.getStackInSlot(slot);
                            if (!st.isEmpty() && smeltInputs.contains(st.getItem())) loc.merge(st.getItem(), st.getCount(), Integer::sum);
                        }
                    }
                    Map<Item, Integer> farParcels = new HashMap<>();
                    for (SupplyData.Parcel p : SupplyData.get(boss.server).parcels) {
                        if (!owner.equals(p.owner)) continue;
                        Item pi = item(p.item);
                        if (!smeltInputs.contains(pi)) continue;
                        BlockPos pp = BlockPos.of(p.pos);
                        if (!(Sites.same(lv, ref, pp) || net.indcomplex.orders.Share.walk(lv, owner, ref, pp) || net.indcomplex.chips.FabCrew.together(boss.server, owner, ref, pp)))
                            farParcels.merge(pi, p.count, Integer::sum);
                    }
                    for (Item si : smeltInputs) {
                        int localComing = Math.max(0, coming.getOrDefault(si, 0) - farParcels.getOrDefault(si, 0));
                        int cap = loc.getOrDefault(si, 0) + localComing;
                        int avail = Math.min(globalLeft.getOrDefault(si, 0), cap);
                        if (avail > 0) loc.put(si, avail); else loc.remove(si);
                    }
                    return loc;
                });
            } else {
                left = globalLeft;
            }
            int n = l.missing().get(mg);
            melts.put(l.order(), n);
            int ready = Math.min(n, made);
            made -= ready; n -= ready;
            if (!can) {   // nobody or nothing to melt it, whatever lies there: the silicon itself is imported
                melts.remove(l.order());
                if (n > 0) l.missing().put(mg, n); else l.missing().remove(mg);
                continue;
            }
            for (SmeltRecipe r : ways) {   // material that lies there or is on the way
                int units = (n + r.outCount() - 1) / r.outCount();
                for (SmeltRecipe.In in : r.inputs()) units = Math.min(units, in.items().stream().mapToInt(i -> left.getOrDefault(i, 0)).max().orElse(0) / in.count);
                if (units <= 0) continue;
                for (SmeltRecipe.In in : r.inputs()) {
                    Item most = in.items().stream().max(Comparator.comparingInt(i -> left.getOrDefault(i, 0))).orElseThrow();
                    left.merge(most, -in.count * units, Integer::sum);
                    if (left != globalLeft) globalLeft.merge(most, -in.count * units, Integer::sum);
                }
                n -= units * r.outCount();
            }
            if (n <= 0) { l.missing().remove(mg); continue; }
            if (cut) {   // its material is not all there either: the rest is imported
                if (n == l.missing().put(mg, n)) melts.remove(l.order());
                continue;
            }
            Map<Item, Integer> best = null;
            long price = Long.MAX_VALUE;
            for (SmeltRecipe r : ways) {
                Map<Item, Integer> buy = new LinkedHashMap<>();
                long cost = 0;
                for (SmeltRecipe.In in : r.inputs()) {
                    int want = in.count * ((n + r.outCount() - 1) / r.outCount());
                    Item kind = null;
                    long low = Long.MAX_VALUE;
                    for (Item i : in.items()) {
                        int lack = Math.max(0, want - left.getOrDefault(i, 0));
                        Offer f = lack == 0 ? null : offer(boss, owner, i, lack);
                        long c = lack == 0 ? 0 : f == null ? Long.MAX_VALUE : f.price;
                        if (c < low) { low = c; kind = i; }
                    }
                    if (kind == null) { buy = null; break; }
                    buy.put(kind, want);
                    cost += low;
                }
                if (buy != null && cost < price) { best = buy; price = cost; }
            }
            if (best == null) { melts.remove(l.order()); l.missing().put(mg, n); continue; }   // its material cannot be had: imported
            l.missing().remove(mg);
            best.forEach((i, want) -> {
                int have = Math.min(want, left.getOrDefault(i, 0));
                left.merge(i, -have, Integer::sum);
                if (left != globalLeft && have > 0) globalLeft.merge(i, -have, Integer::sum);
                if (want > have) l.missing().merge(i, want - have, Integer::sum);
            });
        }
        return new Needs(sh, melts, melt.lacks());
    }

    static Item insert(ServerPlayer boss, UUID owner, int level) {
        Item best = null;
        long price = Long.MAX_VALUE;
        for (Item i : List.of(item("indcomplex:carbide_insert"), item("indcomplex:ceramic_insert"), item("indcomplex:cbn_insert"))) {
            Offer f = i instanceof MachineItems.InsertItem ins && ins.level >= level ? offer(boss, owner, i, 1) : null;
            if (f != null && f.price < price) { best = i; price = f.price; }
        }
        return best;
    }

    /** Why nothing can be bought of it, and where else it comes from. Only true reasons. */
    static String source(MinecraftServer s, Item item) {
        String name = Prices.nice(Prices.idOf(item)), id = Prices.idOf(item);
        long day = marketDay(s);
        String shop = "", meet = "", person = "";
        for (String sup : Catalog.suppliers()) {
            if (!Catalog.sells(sup, id, day)) continue;
            String who = Companies.get(sup).name();
            if (net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup)) person = who;
            else if (Catalog.tierReq(sup) > 0) shop = who + " sells it only to a " + EconData.TIER_NAMES[Catalog.tierReq(sup)] + " or better. Do more orders to raise your reputation.";
            else if (!ordinary(sup)) meet = who;
            else shop = who + " sells it.";
        }
        if (!allowed(item) && !shop.isEmpty()) return name + " is not bought for an order (no machines, robots, vehicles or weapons). Buy it yourself on the Market: " + shop;
        if (!shop.isEmpty()) return name + ": " + shop;
        if (!meet.isEmpty()) return name + ": meet " + meet + " in person first, or bring it yourself.";
        Set<String> by = new LinkedHashSet<>();
        for (MachineType t : MachineType.values())
            if (by.size() < 2 && Jobs.forMachine(t).stream().anyMatch(j -> j.output().get() == item)) by.add(t.display);
        String no = "No shop on the Market sells " + name + ": ";
        Set<String> melt = new LinkedHashSet<>();
        for (SmeltRecipe r : Smelters.ALL) if (melt.size() < 2 && r.output().get() == item)
            melt.add("in the " + r.furnace().display + " from " + String.join(" and ", r.inputs().stream().map(in -> Prices.nice(Prices.idOf(in.items().get(0)))).toList()));
        // 0421: silicon has both, a chip fab's own furnace and the arc furnace
        if (!by.isEmpty()) return no + "make it on a " + String.join(" or ", by) + (melt.isEmpty() ? "" : ", or melt it " + String.join(", or ", melt)) + ".";
        if (!melt.isEmpty()) return no + "melt it " + String.join(", or ", melt) + ".";
        if (!person.isEmpty()) return no + "buy it in person at " + person + ".";
        if (Prices.path(id).matches("raw_.*|.*_ore|crushed_.*")) return no + "it comes out of a mine.";
        if (id.equals("indcomplex:crude_oil_barrel")) return no + "it comes out of an oil well.";
        if (crafted(s, item)) return no + "craft it yourself.";
        return no + (id.startsWith("minecraft:") ? "gather it yourself." : "you have to bring it yourself.");
    }

    /** Has it a recipe at a crafting table, a vanilla furnace or a stonecutter? */
    static boolean crafted(MinecraftServer s, Item item) {
        return s.getRecipeManager().getRecipes().stream().anyMatch(r -> r.value().getResultItem(s.registryAccess()).is(item));
    }

    /** For the self-check: how many lines the manager's shopping list of bought things has. */
    public static int boughtLines(MinecraftServer s, String account) { return SupplyData.get(s).of(account).bought.size(); }
    public static int insertsOfARound(ServerPlayer p, Order o) {
        MinecraftServer s = p.server;
        ManageData m = ManageData.get(s);
        SupplyData data = SupplyData.get(s);
        String account = accountOf(m, data, o);
        ManageData.Hire h = new ManageData.Hire();
        h.id = m.nextId++; h.role = StaffRole.MANAGER.name(); h.name = "Check";
        m.of(account).staff.add(h);
        data.of(account).budget = 1_000_000;
        try {
            round(p, account);
            return data.parcels.stream().filter(x -> x.owner.equals(o.owner) && item(x.item) instanceof MachineItems.InsertItem).mapToInt(x -> x.count).sum();
        } finally {
            m.of(account).staff.remove(h);
            m.setDirty();
            forget(s, o.owner, account);
        }
    }
    /** For the self-check: forgets this made-up owner's buying. */
    public static void forget(MinecraftServer s, UUID owner, String account) {
        SupplyData data = SupplyData.get(s);
        data.accounts.remove(account);
        data.parcels.removeIf(x -> x.owner.equals(owner));
        data.setDirty();
    }

    public static String deliveryLine(MinecraftServer s, Order o, Map<Item, Integer> missing, java.util.Collection<String> problems) {
        if (missing.isEmpty() && problems.isEmpty()) return "";
        long now = Bank.now(s), arrive = 0;
        Map<Item, Integer> allComing = comingForDisplay(s, o.owner);
        int comingInsertLevel = allComing.entrySet().stream()
                .filter(e -> e.getValue() > 0 && e.getKey() instanceof MachineItems.InsertItem)
                .mapToInt(e -> ((MachineItems.InsertItem) e.getKey()).level).max().orElse(0);
        boolean hasInsertComing = false;
        for (String prob : problems) {
            int need = OrderManager.insertLevel(prob);
            if (need > 0 && need <= comingInsertLevel) hasInsertComing = true;
            else return "";
        }
        Map<Item, Integer> coming = new HashMap<>();
        Set<Item> kinds = new java.util.HashSet<>();
        for (SupplyData.Parcel p : SupplyData.get(s).parcels) {
            Item i = item(p.item);
            if (!p.owner.equals(o.owner)) continue;
            if (missing.containsKey(i)) { coming.merge(i, p.count, Integer::sum); arrive = Math.max(arrive, p.arrive); kinds.add(i); }
            else if (hasInsertComing && i instanceof MachineItems.InsertItem) { arrive = Math.max(arrive, p.arrive); kinds.add(i); }
        }
        final boolean insertComing = hasInsertComing;
        net.indcomplex.chain.ChainNet.comingLoads(s, o.owner).forEach((i, n) -> {
            if (missing.containsKey(i)) { coming.merge(i, n, Integer::sum); kinds.add(i); }
            else if (insertComing && i instanceof MachineItems.InsertItem) kinds.add(i);
        });
        net.indcomplex.orders.Share.haulsComing(s, o.owner).forEach((i, n) -> {
            if (missing.containsKey(i)) { coming.merge(i, n, Integer::sum); kinds.add(i); }
            else if (insertComing && i instanceof MachineItems.InsertItem) kinds.add(i);
        });
        if (!kinds.isEmpty()) {
            arrive = Math.max(arrive, net.indcomplex.chain.ChainNet.latestLoadArrival(s, o.owner, kinds));
            arrive = Math.max(arrive, net.indcomplex.orders.Share.latestHaulArrival(s, o.owner, kinds));
        }
        boolean managerBuying = stopLine(s, o).startsWith("Your manager orders");
        List<String> here = new ArrayList<>(), later = new ArrayList<>();
        if (hasInsertComing) here.add("a cutting insert");
        String melted = "";
        for (var e : missing.entrySet()) {
            if (Prices.idOf(e.getKey()).equals(SILICON) && coming.getOrDefault(e.getKey(), 0) < e.getValue()
                    && net.indcomplex.chips.FabCrew.on() && net.indcomplex.chips.FabCrew.melt(s, o.owner).lacks().isEmpty()) {   // its quartz and coal are bought, the crew melts it
                melted = " Your Crystal Grower melts " + e.getValue() + "x Metallurgical Silicon.";
                continue;
            }
            String name = Prices.nice(Prices.idOf(e.getKey()));
            int n = Math.min(e.getValue(), coming.getOrDefault(e.getKey(), 0));
            if (n > 0) here.add(n + "x " + name);
            if (n >= e.getValue()) continue;
            if (!orderAllowsGenDiesel(o.item, e.getKey()) && imported(s, e.getKey(), marketDay(s)) <= 0 && (!allowed(e.getKey()) || Catalog.suppliers().stream().noneMatch(sup -> !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup)
                    && Catalog.unit(sup, Prices.idOf(e.getKey()), marketDay(s), 1) > 0) && wholesale(Prices.idOf(e.getKey()), marketDay(s)) <= 0)) return "";
            if (managerBuying) later.add((e.getValue() - n) + "x " + name);
        }
        if (here.isEmpty() && (!managerBuying || melted.isEmpty())) return "";
        String out = Order.WAITING + ":";
        if (!here.isEmpty()) out += " " + String.join(", ", here) + (arrive > now ? ", here in about " + formatEta(arrive - now) : ", arrived, waiting for room in a chest.");
        if (!later.isEmpty()) out += " Your manager still has to order " + String.join(", ", later) + ".";
        return out + melted;
    }

    /** What has been paid for and is not in a chest yet, for all this owner's orders together (unified with non-dock Supply Chain loads; Share hauls are already in OrderManager's base coming ledger). */
    public static Map<Item, Integer> coming(MinecraftServer s, UUID owner) {
        Map<Item, Integer> out = new HashMap<>();
        for (SupplyData.Parcel p : SupplyData.get(s).parcels) if (p.owner.equals(owner)) out.merge(item(p.item), p.count, Integer::sum);
        net.indcomplex.chain.ChainNet.comingLoads(s, owner).forEach((i, n) -> out.merge(i, n, Integer::sum));
        return out;
    }

    /** Like {@link #coming}, plus inter-yard Share hauls, for order status display (onTheWay / deliveryLine) without double-counting in shortage(). */
    public static Map<Item, Integer> comingForDisplay(MinecraftServer s, UUID owner) {
        Map<Item, Integer> out = coming(s, owner);
        net.indcomplex.orders.Share.haulsComing(s, owner).forEach((i, n) -> out.merge(i, n, Integer::sum));
        return out;
    }

    /** What the arc furnaces and the material for silicon still give, over all orders of one look. */
    public static final class Pot {
        private net.indcomplex.chips.FabCrew.Melt melt;
        private int made;
        private final Map<Item, Integer> used = new HashMap<>();
        private int lies(Map<Item, Integer> stock, Item i) { return Math.max(0, stock.getOrDefault(i, 0) - used.getOrDefault(i, 0)); }
    }

    /**
     * "On the way: 8x Mask Blank, about 2 min." Takes what is coming off lacks and off coming, so the next order does not count it again. "" = nothing for this one.
     * With a pot also the silicon the crew melts, from what is in the furnace, in stock and on the way (as {@link #needs} counts it).
     */
    public static String onTheWay(MinecraftServer s, UUID owner, Map<Item, Integer> lacks, java.util.Collection<String> problems, Map<Item, Integer> coming, Map<Item, Integer> stock, Pot pot) {
        Item mg = item(SILICON);
        if (coming.isEmpty() && (pot == null || !lacks.containsKey(mg))) return "";
        List<String> here = new ArrayList<>();
        Set<Item> kinds = new java.util.HashSet<>();
        for (var it = lacks.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            int n = Math.min(e.getValue(), coming.getOrDefault(e.getKey(), 0));
            if (n <= 0) continue;
            here.add(n + "x " + Prices.nice(Prices.idOf(e.getKey())));
            kinds.add(e.getKey());
            coming.merge(e.getKey(), -n, Integer::sum);
            if (n == e.getValue()) it.remove(); else e.setValue(e.getValue() - n);
        }
        String melts = "";
        if (pot != null && lacks.containsKey(mg)) {
            if (pot.melt == null) {
                pot.melt = net.indcomplex.chips.FabCrew.on() ? net.indcomplex.chips.FabCrew.melt(s, owner) : new net.indcomplex.chips.FabCrew.Melt(0, "switched off", 0);
                pot.made = pot.melt.made();
            }
            int all = lacks.get(mg), n = Math.max(0, all - pot.made);
            pot.made -= all - n;
            int bare = n;   // without the melting
            for (SmeltRecipe r : Smelters.ALL) {
                if (r.output().get() != mg || n <= 0) continue;
                int units = (n + r.outCount() - 1) / r.outCount();
                for (SmeltRecipe.In in : r.inputs()) units = Math.min(units, in.items().stream().mapToInt(i -> pot.lies(stock, i) + coming.getOrDefault(i, 0)).max().orElse(0) / in.count);
                if (units <= 0) continue;
                for (SmeltRecipe.In in : r.inputs()) {
                    Item i = in.items().stream().max(Comparator.comparingInt(x -> pot.lies(stock, x) + coming.getOrDefault(x, 0))).orElseThrow();
                    int want = in.count * units, lies = Math.min(want, pot.lies(stock, i));
                    pot.used.merge(i, lies, Integer::sum);
                    if (want == lies) continue;
                    here.add((want - lies) + "x " + Prices.nice(Prices.idOf(i)) + " to melt into silicon");
                    kinds.add(i);
                    coming.merge(i, lies - want, Integer::sum);
                }
                n -= units * r.outCount();
            }
            int rest = pot.melt.lacks().isEmpty() ? Math.max(0, n) : bare;
            if (rest > 0) lacks.put(mg, rest); else lacks.remove(mg);
            if (all > rest) melts = "Your Crystal Grower melts the " + (all - rest) + " Metallurgical Silicon.";
        }
        int level = coming.entrySet().stream().filter(e -> e.getValue() > 0 && e.getKey() instanceof MachineItems.InsertItem).mapToInt(e -> ((MachineItems.InsertItem) e.getKey()).level).max().orElse(0);
        for (var it = problems.iterator(); it.hasNext(); ) {   // one insert serves every order
            int need = OrderManager.insertLevel(it.next());
            if (need == 0 || need > level) continue;
            it.remove();
            here.add("a cutting insert");
            coming.keySet().stream().filter(i -> i instanceof MachineItems.InsertItem).forEach(kinds::add);
        }
        if (here.isEmpty()) return melts;
        long now = Bank.now(s), arrive = 0;
        for (SupplyData.Parcel p : SupplyData.get(s).parcels) if (p.owner.equals(owner) && kinds.contains(item(p.item))) arrive = Math.max(arrive, p.arrive);
        arrive = Math.max(arrive, net.indcomplex.chain.ChainNet.latestLoadArrival(s, owner, kinds));
        arrive = Math.max(arrive, net.indcomplex.orders.Share.latestHaulArrival(s, owner, kinds));
        return "On the way: " + String.join(", ", here) + (arrive > now ? ", about " + formatEta(arrive - now) : ", arrived, waiting for room in a chest.") + (melts.isEmpty() ? "" : " " + melts);
    }

    static int fits(ServerPlayer boss, UUID owner, Item item, int n, long room) {
        return fitsFor(boss, owner, null, item, n, room);
    }

    static int fitsFor(ServerPlayer boss, UUID owner, Order o, Item item, int n, long room) {
        int lo = 0, hi = n;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            Offer f = offerFor(boss, owner, o, item, mid);
            if (f != null && f.price <= room) lo = mid; else hi = mid - 1;
        }
        return lo;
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
        String skip = lastSkip(o.owner);
        if (!skip.isEmpty()) return "Your manager paused: " + skip + ".";
        return "Your manager orders what the shops sell.";
    }

    // ------------------------------------------------------------------ whose order
    /** The account an order belongs to: the company offer it was made for, the account its contract was taken for, else the person. */
    static String accountOf(ManageData m, SupplyData data, Order o) {
        String offer = offerOf(m, data, o);
        if (offer != null) return "b:" + offer.substring(0, offer.indexOf('|'));
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        String chain = server == null ? null : net.indcomplex.chain.ChainData.accountOf(server, o.id);   // 043 chain
        if (chain != null) return chain;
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
            if (c == null) return 0;
            long base = c.kind == ContractBoard.QUICK ? c.budget : c.winBid;
            return base + net.indcomplex.clients.ClientOrders.extra(s, c);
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
    private record Want(Order order, OrderManager.Lack lack, ServerLevel level, BlockPos chest, long pay, String todo) {}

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
            boolean any = false, active = false;
            for (Order o : om.orders(owner)) if (!o.state.over() && accountOf(m, data, o).equals(account)) {
                open.add(o.id);
                any = true;
                if (!o.paused && o.state != Order.State.SHIPPING && o.noWay.isEmpty()) active = true;
            }
            if (!any) continue;
            tidy(s, owner);
            if (a.budget <= 0 || !active) continue;
            Map<Item, Integer> coming = coming(s, owner);
            java.util.function.Predicate<Order> buyable = o -> accountOf(m, data, o).equals(account) && !a.held.containsKey(o.id);
            Needs needs = needs(boss, owner, coming, true, buyable);
            if (needs == null) {
                LAST_SKIP.put(owner, "Facility chunks not all loaded");
                Long lastLog = SKIP_LOGGED.get(owner);
                if (lastLog == null || now - lastLog >= 1200) {
                    SKIP_LOGGED.put(owner, now);
                    net.indcomplex.IndComplex.LOG.info("[Manager] Skipped supply round for {} (account {}): facility chunks not all loaded.", owner, account);
                }
                continue;
            }
            LAST_SKIP.remove(owner);
            OrderManager.Shortage sh = needs.sh;
            for (Order o : om.orders(owner)) looked.add(o.id);
            for (OrderManager.Lack l : sh.orders()) {
                Order o = om.order(l.order());
                if (o != null && accountOf(m, data, o).equals(account)) wants.add(new Want(o, l, sh.level(), l.chest(), pay(s, m, data, o), needs.todo(l)));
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
        Map<UUID, Integer> tips = new HashMap<>();   // the best cutting insert bought in this round: one serves all orders of its owner
        for (Want w : wants) {
            Order o = w.order;
            Map<Item, Integer> list = new LinkedHashMap<>();
            List<String> cannot = new ArrayList<>();
            for (var e : w.lack.missing().entrySet()) {
                if (Prices.idOf(e.getKey()).equals(o.item)) continue;   // never what the order is to deliver
                if (offerFor(boss, o.owner, o, e.getKey(), e.getValue()) == null) cannot.add(source(s, e.getKey()));
                else list.put(e.getKey(), e.getValue());
            }
            if (w.lack.insert() > tips.getOrDefault(o.owner, 0)) {
                Item best = insert(boss, o.owner, w.lack.insert());
                if (best == null) cannot.add("No shop sells you the cutting insert the order needs.");
                else list.merge(best, 1, Integer::sum);
            }
            if (!w.todo.isEmpty()) cannot.add(w.todo);
            if (!w.lack.blockers().isEmpty()) {   // cannot be made: nothing is bought for it
                String why = w.lack.blockers().get(0);
                if (why.startsWith("No machine of yours")) why += ". Nothing is bought for this order.";
                hold(said, heldNew, a, o, "n|" + why, true);
                continue;
            }
            if (list.isEmpty()) {
                if (cannot.isEmpty()) a.held.remove(o.id); else hold(said, heldNew, a, o, "n|" + String.join(" ", cannot), true);
                continue;
            }
            if (w.chest == null) { hold(said, heldNew, a, o, "n|Put a chest next to the machines, so the supplies have somewhere to go.", true); continue; }
            long cost = 0;
            for (var e : list.entrySet()) {
                Offer fo = offerFor(boss, o.owner, o, e.getKey(), e.getValue());
                if (fo != null) cost += fo.price;
            }
            if (!a.approved.contains(o.id)) {
                long sofar = a.paid.getOrDefault(o.id, 0L);
                if (w.pay == 0 && offerOf(m, data, o) != null) { hold(said, heldNew, a, o, "h|The company offer this order was for has ended.", true); continue; }
                if (w.pay > 0 && sofar + cost > w.pay) { hold(said, heldNew, a, o, "h|Supplies cost " + Money.fmt(sofar + cost) + " and the order pays " + Money.fmt(w.pay) + ".", true); continue; }
                if (o.deadline > 0 && now + LEAD > o.deadline) { hold(said, heldNew, a, o, "h|Supplies (" + Money.fmt(cost) + ") would arrive after the deadline.", true); continue; }
            }
            if (cannot.isEmpty()) a.held.remove(o.id); else hold(said, heldNew, a, o, "n|" + String.join(" ", cannot), true);
            ContractBoard.Contract contract = o.contractId >= 0 ? ContractBoard.get(s).find(o.contractId) : null;
            for (var e : list.entrySet()) {
                int n = e.getValue();
                long room = Math.max(0, Math.min(a.budget - a.spent, Crew.balance(s, account) - a.reserve));
                Offer f = offerFor(boss, o.owner, o, e.getKey(), n);
                if (f == null) continue;
                if (f.price > room) {   // as many as fit
                    int lo = 0, hi = n - 1;
                    while (lo < hi) {
                        int mid = (lo + hi + 1) / 2;
                        Offer fm = offerFor(boss, o.owner, o, e.getKey(), mid);
                        if (fm != null && fm.price <= room) lo = mid; else hi = mid - 1;
                    }
                    Offer part = lo > 0 ? offerFor(boss, o.owner, o, e.getKey(), lo) : null;
                    over += f.price - (part == null || part.price > room ? 0 : part.price);
                    if (part == null || part.price > room) continue;
                    f = part;
                    n = lo;
                }
                String id = Prices.idOf(e.getKey());
                boolean desk = f.sup.equals(PARTS_DESK);
                if (desk && (contract == null || net.indcomplex.defense.industry.PartsDesk.remaining(s, contract, id) < n)) continue;
                if (!Crew.debit(s, account, f.price, "Supplies: " + n + "x " + Prices.nice(id) + " from " + f.shop)) continue;
                if (desk) net.indcomplex.defense.industry.PartsDesk.consume(s, contract, id, n);
                a.spent += f.price;
                a.paid.merge(o.id, f.price, Long::sum);
                SupplyData.Parcel p = new SupplyData.Parcel();
                p.account = account; p.owner = o.owner; p.item = id; p.count = n; p.arrive = now + LEAD;
                p.pos = w.chest.asLong(); p.dim = w.level.dimension().location().toString();
                p.imported = f.sup.equals(IMPORT) || desk;
                data.parcels.add(p);
                SupplyData.Bought b = new SupplyData.Bought();
                b.item = id; b.shop = f.shop; b.count = n; b.order = o.id; b.price = f.price; b.arrive = p.arrive;
                SupplyData.add(a, b);
                data.setDirty();
                total += f.price;
                served.add(o.id);
                if (e.getKey() instanceof MachineItems.InsertItem ins) tips.merge(o.owner, ins.level, Math::max);
            }
        }
        data.setDirty();
        if (!heldNew.isEmpty()) {
            net.indcomplex.IndComplex.LOG.info("[Manager] {} held orders {}: {}", account, heldNew, String.join(" | ", said));
        }
        if (heldNew.size() > 3) {
            List<String> top = new ArrayList<>(said.subList(0, Math.min(3, said.size())));
            top.add("(+" + (heldNew.size() - 3) + " more: see My Company, Staff page.)");
            said.clear();
            said.addAll(top);
        }
        if (total > 0) {
            String line = "Bought supplies for " + served.size() + (served.size() == 1 ? " order: " : " orders: ") + Money.fmt(total)
                    + ". Budget left today: " + Money.fmt(Math.max(0, a.budget - a.spent)) + ".";
            said.add(0, line);
            m.log(account, line);
            net.indcomplex.IndComplex.LOG.info("[Manager] {} ({}): {}", account, boss.getGameProfile().getName(), line);
        }
        if (over > 0) {
            net.indcomplex.IndComplex.LOG.info("[Manager] {} budget/reserve cap: needed {} more (budget {}, spent {}, bal {}, reserve {})",
                    account, Money.fmt(over), Money.fmt(a.budget), Money.fmt(a.spent), Money.fmt(Crew.balance(s, account)), Money.fmt(a.reserve));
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
            if (lv == null) continue;
            if (!ChunkGate.has(lv, at)) {
                if (now > p.arrive + 100) ChunkGate.loadBriefly(lv, at);
                if (!ChunkGate.has(lv, at)) continue;
            }
            Item item = Prices.item(p.item);
            if (item == null) { it.remove(); data.setDirty(); continue; }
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
                left = put(lv, to, item, left, p.imported);
            }
            if (left > 0) {
                // Sibling racks/chests may sit just across an adjacent unloaded chunk border: load 3x3 chunks around at once and retry
                for (int dx = -16; dx <= 16; dx += 16) for (int dz = -16; dz <= 16; dz += 16) {
                    BlockPos nb = at.offset(dx, 0, dz);
                    if (!ChunkGate.has(lv, nb)) ChunkGate.loadBriefly(lv, nb);
                }
                List<BlockPos> retryInto = rooms ? stores(s, p.owner, lv, at) : targets(s, p.owner, lv, at);
                for (BlockPos to : retryInto) {
                    if (left <= 0) break;
                    left = put(lv, to, item, left, p.imported);
                }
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

    /** The owner's other storage containers on the site or walkable yard of {@code at}, nearest first, at most 64. */
    public static List<BlockPos> stores(MinecraftServer s, UUID owner, ServerLevel lv, BlockPos at) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos q : OrderManager.get(s).spare(owner, lv, at)) {
            if (q.equals(at) || !ChunkGate.has(lv, q) || outbox(lv, q)) continue;
            var be = lv.getBlockEntity(q);
            if (OrderManager.keepsSupplies(be) && net.indcomplex.automation.Links.handler(lv, q) != null
                    && Sites.mayUse(lv, owner, q) && (Sites.same(lv, at, q) || net.indcomplex.orders.Share.walk(lv, owner, at, q))) out.add(q);
        }
        out.sort(Comparator.comparingDouble(q -> q.distSqr(at)));
        return out.size() > 64 ? new ArrayList<>(out.subList(0, 64)) : out;
    }

    private static Set<Item> inputs;

    /** Raw material or a sub-part: some machine job or furnace takes it. */
    public static boolean input(Item item) {
        if (inputs == null) {
            Set<Item> all = new java.util.HashSet<>();
            for (MachineType t : MachineType.values()) for (Job j : Jobs.forMachine(t)) for (Job.Input in : j.inputs()) for (ItemStack x : in.ingredient().getItems()) all.add(x.getItem());
            for (SmeltRecipe r : Smelters.ALL) for (SmeltRecipe.In in : r.inputs()) all.addAll(in.items());
            inputs = all;
        }
        return inputs.contains(item);
    }

    /** What somebody may still hand over out of a crate: any order's item, won contracts, unpaid group orders, open company orders. */
    public static Set<String> promised(MinecraftServer s) {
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
        if (om.crateOf(owner) != null) crates.add(om.crateOf(owner));
        if (om.settings(owner).crate != null) crates.add(om.settings(owner).crate);
        for (Order o : om.orders(owner)) {
            if (!o.state.over() && o.kind != Order.EXPORT && om.target(o) != null) crates.add(om.target(o));
        }
        BlockPos anchor = crates.isEmpty() ? null : crates.iterator().next();
        if (anchor != null) {
            for (BlockPos q : om.spare(owner, lv, anchor)) {
                if (ChunkGate.has(lv, q) && lv.getBlockEntity(q) instanceof ShipCrateBE) crates.add(q);
            }
        }
        // Also scan loaded chunks of all claims owned by or shared with this owner so every loaded Shipping Crate is tidied
        net.indcomplex.property.PropertyData pd = net.indcomplex.property.PropertyData.get(lv);
        Set<Long> scannedChunks = new java.util.HashSet<>();
        for (java.util.Collection<net.indcomplex.property.Claim> col : List.of(pd.lots.values(), pd.deeds, pd.exts)) {
            for (net.indcomplex.property.Claim k : col) {
                if (k.owner == null || (!owner.equals(k.owner) && !k.isMember(owner))) continue;
                for (int cx = k.x0 >> 4; cx <= k.x1 >> 4; cx++) {
                    for (int cz = k.z0 >> 4; cz <= k.z1 >> 4; cz++) {
                        long ck = net.minecraft.world.level.ChunkPos.asLong(cx, cz);
                        if (!scannedChunks.add(ck)) continue;
                        var ch = lv.getChunkSource().getChunkNow(cx, cz);
                        if (ch == null) continue;
                        for (var be : ch.getBlockEntities().values()) {
                            if (be instanceof ShipCrateBE crate && (crate.owner == null || owner.equals(crate.owner))) crates.add(be.getBlockPos());
                        }
                    }
                }
            }
        }
        Set<String> keep = null;
        for (BlockPos at : crates) {
            if (!ChunkGate.has(lv, at) || !(lv.getBlockEntity(at) instanceof ShipCrateBE crate) || crate.owner != null && !owner.equals(crate.owner)) continue;
            IItemHandler h = net.indcomplex.automation.Links.handler(lv, at);
            List<BlockPos> to = rooms ? stores(s, owner, lv, at) : targets(s, owner, lv, at);
            if (h == null || to.isEmpty()) continue;
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack in = h.getStackInSlot(i);
                // custom-named player treasures stay untouched; imported/graded overflow can move out of full shipping crates
                if (in.isEmpty() || in.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) || !allowed(in.getItem()) || rooms && !input(in.getItem())) continue;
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
        for (int left = p.count; left > 0; ) { int n = Math.min(left, new ItemStack(item).getMaxStackSize()); out.add(goods(item, n, p.imported)); left -= n; }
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
    static int put(ServerLevel lv, BlockPos at, Item item, int n) { return put(lv, at, item, n, false); }
    private static int put(ServerLevel lv, BlockPos at, Item item, int n, boolean imported) {
        IItemHandler h = net.indcomplex.automation.Links.handler(lv, at);
        while (h != null && n > 0) {
            int give = Math.min(n, new ItemStack(item).getMaxStackSize());
            int left = ItemHandlerHelper.insertItemStacked(h, goods(item, give, imported), false).getCount();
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
            if (b.arrive <= now && !stuck) continue;
            String when = b.arrive > now ? "Arrives in " + formatEta(b.arrive - now) : "Waiting for room in the supply chest.";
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
