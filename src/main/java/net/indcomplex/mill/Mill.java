/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mill;

import net.indcomplex.automation.Links;
import net.indcomplex.business.BizData;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.PriceRules;
import net.indcomplex.economy.Prices;
import net.indcomplex.mining.OreApi;
import net.indcomplex.orders.Sites;
import net.indcomplex.progress.Research;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.WorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.*;

/**
 * The ingot mill. API for other pages (the Mines page): {@link #quote}, {@link #send}, {@link #sendSection}, {@link #status}.
 * Money is in dollars, values and credit in cents. The mill never pays money out, so it cannot be a source of money.
 */
public final class Mill {
    private Mill() {}

    public static final String SAME = "";
    /** What the mill credits for an input when trading: below every everyday buyer (Skyline's 50% on its worst day). */
    public static final double LOW = 0.46;
    public static final int FEE_PERCENT = 3;
    public static final int DELIVERY_BASE = 15, DELIVERY_STACK_KM = 1;
    public static final int BASE_TICKS = 2400, KM_TICKS = 600, INGOT_TICKS = 2, MAX_INGOT_TICKS = 12000;

    public static boolean on() { return Lanes.on("millserv"); }

    // ------------------------------------------------------------------ what goes in
    /** One accepted item: the ingot it becomes, units per item, yield num/den, the raw form that sets its value. */
    public record Spec(String ingot, int units, int num, int den, String raw, boolean crushed) {}

    private static Map<String, Spec> specs;

    public static synchronized Map<String, Spec> specs() {
        if (specs != null) return specs;
        Map<String, Spec> m = new LinkedHashMap<>();
        for (String v : new String[]{"iron", "copper", "gold"}) {
            String ing = "minecraft:" + v + "_ingot", raw = "minecraft:raw_" + v;
            for (String id : new String[]{raw, "minecraft:" + v + "_ore", "minecraft:deepslate_" + v + "_ore"}) m.put(id, new Spec(ing, 1, 1, 1, raw, false));
            m.put("minecraft:raw_" + v + "_block", new Spec(ing, 9, 1, 1, raw, false));
        }
        m.put("minecraft:nether_gold_ore", new Spec("minecraft:gold_ingot", 1, 1, 1, "minecraft:raw_gold", false));
        for (String[] a : new String[][]{{"bauxite", "aluminum"}, {"nickel", "nickel"}, {"titanium", "titanium"}, {"chromite", "chromium"}}) {
            String ing = "indcomplex:" + a[1] + "_ingot", raw = "indcomplex:raw_" + a[0];
            for (String id : new String[]{raw, "indcomplex:" + a[0] + "_ore", "indcomplex:deepslate_" + a[0] + "_ore"}) m.put(id, new Spec(ing, 1, 1, 1, raw, false));
            m.put("indcomplex:raw_" + a[0] + "_block", new Spec(ing, 9, 1, 1, raw, false));
        }
        m.put("indcomplex:red_bauxite", new Spec("indcomplex:aluminum_ingot", 1, 1, 1, "indcomplex:red_bauxite", false));
        // the yields of the arc (tungsten, cobalt, lithium) and vacuum furnace (rare earth)
        for (String o : new String[]{"tungsten", "cobalt", "lithium", "rare_earth"}) {
            String ing = "indcomplex:" + o + "_ingot", raw = "indcomplex:raw_" + o;
            boolean rare = o.equals("rare_earth");
            int num = rare ? 2 : 3, den = rare ? 3 : 4;
            for (String id : new String[]{raw, "indcomplex:" + o + "_ore", "indcomplex:deepslate_" + o + "_ore"}) m.put(id, new Spec(ing, 1, num, den, raw, false));
            m.put("indcomplex:crushed_" + o, new Spec(ing, 1, rare ? 1 : 3, rare ? 1 : 4, raw, true));
        }
        m.keySet().removeIf(id -> !BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)));
        return specs = m;
    }

    public static Spec spec(ItemStack s) {
        if (s.isEmpty() || !s.getComponentsPatch().isEmpty()) return null;   // a named or special stack is left alone
        String id = Prices.idOf(s.getItem());
        return Lanes.hidden(id) ? null : specs().get(id);
    }

    // ------------------------------------------------------------------ what comes out
    private static final List<String> INGOTS = List.of("minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:gold_ingot",
            "indcomplex:steel_ingot", "indcomplex:aluminum_ingot", "indcomplex:titanium_ingot", "indcomplex:nickel_ingot", "indcomplex:inconel_ingot",
            "indcomplex:chromium_ingot", "indcomplex:tungsten_ingot", "indcomplex:cobalt_ingot", "indcomplex:lithium_ingot", "indcomplex:rare_earth_ingot",
            "indcomplex:al_li_ingot", "indcomplex:maraging_steel_ingot", "indcomplex:liner_alloy_ingot", "indcomplex:blade_alloy_ingot");

    public static List<String> ingots(MinecraftServer s, UUID actor) {
        List<String> l = new ArrayList<>();
        for (String id : INGOTS) {
            ResourceLocation r = ResourceLocation.parse(id);
            if (!BuiltInRegistries.ITEM.containsKey(r) || Lanes.hidden(id)) continue;
            if (r.getNamespace().equals("indcomplex") && !Research.mayMelt(s, actor, r.getPath())) continue;
            l.add(id);
        }
        return l;
    }

    public static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }
    public static String nice(String id) { return new ItemStack(item(id)).getHoverName().getString(); }

    /** Full shop price of one ingot today, in cents: the list price, or the cheapest shop if that is dearer. */
    public static long listCents(MinecraftServer s, String ingot) {
        return 100 * Math.max(Math.max(1, Prices.base(ingot)), PriceRules.cheapest(ingot, s.overworld().getDayTime() / 24000));
    }

    /** Crushed ore counts two thirds: the press makes 3 of it from 2 raw, so crushing first must not add trade value. */
    public static long creditCentsPerItem(Spec sp) { return (long) Math.floor(100 * LOW * Prices.base(sp.raw()) * sp.units() * (sp.crushed() ? 2 / 3.0 : 1)); }

    // ------------------------------------------------------------------ the mills
    private record Works(String company, String site) {}

    private static Works works(String ingot) {
        String p = ResourceLocation.parse(ingot).getPath();
        return switch (p) {
            case "steel_ingot", "iron_ingot" -> new Works("keystone_steel", "steel_mill");
            case "aluminum_ingot" -> new Works("bauxite_bay", "aluminum_smelter");
            case "titanium_ingot" -> new Works("northfield_titanium", "titanium_works");
            case "copper_ingot", "gold_ingot", "lithium_ingot", "rare_earth_ingot" -> new Works("skyline_metals", "industrial_exchange");
            default -> new Works("apex_superalloys", "superalloy_foundry");
        };
    }

    /** The mill's site on the map if the world has placed it, else the Exchange in town. */
    public static BlockPos millPos(MinecraftServer s, String site) {
        WorldData d = WorldData.get(s.overworld());
        for (WorldData.Entry e : d.structures) if (e.id().equals(site)) return new BlockPos(e.x(), 64, e.z());
        return d.townBuilt ? d.townCenter : s.overworld().getSharedSpawnPos();
    }

    private static double flat(BlockPos a, BlockPos b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }

    // ------------------------------------------------------------------ destination
    public record Dest(boolean toMe, String dim, BlockPos pos) {
        public static Dest me() { return new Dest(true, "minecraft:overworld", BlockPos.ZERO); }
        public static Dest chest(Level lv, BlockPos p) { return new Dest(false, lv.dimension().location().toString(), p.immutable()); }
    }

    static ServerLevel level(MinecraftServer s, String dim) { return s.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim))); }

    public static int role(MinecraftServer s, String account, UUID u) { return new Env(s, CargoData.get(s)).role(account, u); }

    static Claim claim(ServerLevel lv, BlockPos p) {
        if (lv.dimension() != Level.OVERWORLD) return null;
        Claim c = PropertyData.get(lv).claimAt(p.getX(), p.getZ());
        return c == null || c.owner == null ? null : c;
    }

    /** Shipping crates and export docks sell what is put in them: the mill never touches them. */
    static boolean sellsContents(ServerLevel lv, BlockPos p) {
        String id = BuiltInRegistries.BLOCK.getKey(lv.getBlockState(p).getBlock()).getPath();
        return id.contains("ship_crate") || id.contains("shipping_crate") || id.contains("export_dock");
    }

    /** May the mill use this container for this player. The chunk must be loaded. */
    public static boolean mayUse(ServerLevel lv, UUID actor, BlockPos p) {
        if (Links.handler(lv, p) == null || sellsContents(lv, p)) return false;
        return maySee(lv, actor, p);
    }

    /** The ownership half of {@link #mayUse}: works without the chunk. */
    static boolean maySee(ServerLevel lv, UUID actor, BlockPos p) {
        Claim c = claim(lv, p);
        UUID by = Sites.placedBy(lv, p);
        if (c == null) return actor.equals(by);
        if (!c.isMember(actor) && !(c.company() && role(lv.getServer(), "biz:" + c.biz, actor) >= 0)) return false;
        if (!ChunkGate.has(lv, p) || Sites.mayUse(lv, actor, p)) return true;
        return c.company() && by == null;
    }

    public static String sourceAccount(ServerLevel lv, UUID actor, BlockPos p) {
        Claim c = claim(lv, p);
        if (c == null || !c.company()) return actor.toString();
        return role(lv.getServer(), "biz:" + c.biz, actor) >= BizData.PARTNER ? "biz:" + c.biz : null;
    }

    // ------------------------------------------------------------------ quote
    public static final class Quote {
        public String why;                                               // null = can be sent
        public String company = "";
        public final Map<String, Integer> take = new LinkedHashMap<>();   // item id -> count taken
        public final Map<String, Integer> out = new LinkedHashMap<>();    // ingot id -> count delivered
        public final Map<String, Integer> left = new LinkedHashMap<>();   // item id -> count that stays
        public int withheld, ticks;
        public long fee, delivery, cash, creditBefore, creditAfter;
        public double km;
        /** Changes whenever anything the player agreed to changes. */
        public long stamp() { return Objects.hash(company, take, out, withheld, fee, delivery, cash, creditAfter) & 0xFFFFFFFFL; }
    }

    private static void add(Map<String, Integer> m, String k, int n) { if (n > 0) m.merge(k, n, Integer::sum); }

    /**
     * @param choice "" = same metal, else an ingot id.
     * @param from where the goods are now (sets the delivery distance).
     * Nothing is changed.
     */
    public static Quote quote(MinecraftServer s, String account, UUID actor, List<ItemStack> offered, String choice, Dest dest, BlockPos from, boolean feeInGoods) {
        Quote q = new Quote();
        Map<String, Integer> in = new LinkedHashMap<>();
        for (ItemStack st : offered) {
            if (st.isEmpty()) continue;
            add(spec(st) != null ? in : q.left, Prices.idOf(st.getItem()), st.getCount());
        }
        q.creditBefore = MillData.get(s).credit.getOrDefault(account, 0L);
        q.creditAfter = q.creditBefore;
        if (!on()) { q.why = "The mill is closed on this server."; return q; }
        if (role(s, account, actor) < BizData.PARTNER) { q.why = "Only owners and partners can send company goods."; return q; }
        if (in.isEmpty()) { q.why = "No ore or raw metal here."; return q; }
        boolean same = choice == null || choice.isEmpty();
        if (!same && !ingots(s, actor).contains(choice)) { q.why = "The mill does not make that."; return q; }
        if (!dest.toMe) {
            ServerLevel lv = level(s, dest.dim);
            if (lv == null || !maySee(lv, actor, dest.pos) || ChunkGate.has(lv, dest.pos) && !mayUse(lv, actor, dest.pos)) { q.why = "You cannot deliver there."; return q; }
        }

        long value = 0, gross = 0;   // cents
        Map<String, Integer> made = new LinkedHashMap<>();
        if (same) {
            Map<String, List<String>> groups = new LinkedHashMap<>();   // same ingot and same yield are summed first
            for (String id : in.keySet()) { Spec sp = specs().get(id); groups.computeIfAbsent(sp.ingot() + " " + sp.num() + " " + sp.den(), k -> new ArrayList<>()).add(id); }
            for (List<String> ids : groups.values()) {
                Spec g = specs().get(ids.get(0));
                long units = 0;
                for (String id : ids) units += (long) in.get(id) * specs().get(id).units();
                int ing = (int) (units * g.num() / g.den());
                long need = ((long) ing * g.den() + g.num() - 1) / g.num();
                for (String id : ids) {   // only what turns into whole ingots is taken
                    int u = specs().get(id).units(), n = (int) Math.min(in.get(id), (need + u - 1) / u);
                    need -= (long) n * u;
                    add(q.take, id, n);
                    add(q.left, id, in.get(id) - n);
                }
                add(made, g.ingot(), ing);
            }
            for (var e : made.entrySet()) gross += e.getValue() * listCents(s, e.getKey());
        } else {
            for (var e : in.entrySet()) { value += creditCentsPerItem(specs().get(e.getKey())) * e.getValue(); q.take.put(e.getKey(), e.getValue()); }
            long unit = listCents(s, choice);
            gross = (value + q.creditBefore) / unit * unit;
        }
        if (gross <= 0) { q.why = "Too little for even one ingot."; return q; }

        String main = same ? made.entrySet().stream().max(Comparator.comparingLong(e -> e.getValue() * listCents(s, e.getKey()))).get().getKey() : choice;
        Works w = works(main);
        q.company = w.company();
        BlockPos mill = millPos(s, w.site()), to = dest.toMe ? from : dest.pos;
        q.km = Math.max(1, Math.ceil((flat(from, mill) + flat(mill, to)) / 100.0)) / 10.0;
        int stacks = (q.take.values().stream().mapToInt(Integer::intValue).sum() + 63) / 64;
        q.fee = (gross * FEE_PERCENT + 9999) / 10000;
        q.delivery = DELIVERY_BASE + Math.round(DELIVERY_STACK_KM * stacks * q.km);
        long total = (q.fee + q.delivery) * 100;
        long fromCredit = Math.min(q.creditBefore / 100 * 100, total);

        if (same) {
            q.out.putAll(made);
            q.creditAfter = q.creditBefore;
            if (!feeInGoods) {
                q.cash = (total - fromCredit) / 100;
                q.creditAfter -= fromCredit;
            } else {
                long owed = total - Math.min(q.creditBefore, total);
                q.creditAfter -= Math.min(q.creditBefore, total);
                List<String> order = new ArrayList<>(made.keySet());
                order.sort(Comparator.comparingLong(k -> -made.get(k) * listCents(s, k)));
                for (String k : order) {
                    if (owed <= 0) break;
                    long each = Math.max(1, (long) Math.floor(LOW * listCents(s, k)));
                    int n = (int) Math.min(q.out.get(k), (owed + each - 1) / each);
                    q.out.merge(k, -n, Integer::sum);
                    q.withheld += n;
                    owed -= n * each;
                }
                if (owed < 0) q.creditAfter -= owed;   // the rest of the last ingot stays as credit
                else if (owed > 0) q.why = "The fee is more than these ingots are worth.";
                q.out.values().removeIf(n -> n <= 0);
            }
        } else {
            long unit = listCents(s, choice);
            long pool = value + q.creditBefore - (feeInGoods ? total : fromCredit);
            q.cash = feeInGoods ? 0 : (total - fromCredit) / 100;
            long n = Math.max(0, pool) / unit;
            if (n > 0) q.out.put(choice, (int) n);
            if (feeInGoods) q.withheld = (int) Math.max(0, (value + q.creditBefore) / unit - n);
            q.creditAfter = Math.max(0, pool) - n * unit;
        }
        int ingotCount = q.out.values().stream().mapToInt(Integer::intValue).sum();
        if (ingotCount <= 0 && q.why == null) q.why = feeInGoods ? "The fee would take every ingot." : "Too little for even one ingot.";
        q.ticks = BASE_TICKS + (int) Math.round(q.km * KM_TICKS) + Math.min(ingotCount * INGOT_TICKS, MAX_INGOT_TICKS);
        return q;
    }

    // ------------------------------------------------------------------ send
    public record Result(int order, String why) { public boolean ok() { return why == null; } }

    /** Charges and books the order. The caller then removes exactly q.take from the source, in the same tick. */
    static Result book(MinecraftServer s, String account, UUID actor, Quote q, Dest dest) {
        if (q.why != null) return new Result(0, q.why);
        String why = new Env(s, CargoData.get(s)).debit(account, actor, q.cash, "Mill: fee and delivery");
        if (why != null) return new Result(0, why);
        MillData d = MillData.get(s);
        MillData.Order o = new MillData.Order();
        o.id = d.nextId++;
        o.account = account; o.actor = actor; o.company = q.company; o.fee = q.fee; o.delivery = q.delivery;
        o.destKind = dest.toMe ? "me" : "chest"; o.destDim = dest.dim; o.destPos = dest.pos.asLong();
        o.arrive = Bank.now(s) + q.ticks;
        o.out.putAll(q.out);
        d.orders.put(o.id, o);
        d.credit.put(account, q.creditAfter);
        d.setDirty();
        return new Result(o.id, null);
    }

    /** Takes from live stacks (they shrink). Items the mill does not take are left as they are. stamp -1 = no price check. */
    public static Result send(MinecraftServer s, String account, UUID actor, List<ItemStack> live, String choice, Dest dest, BlockPos from, boolean feeInGoods, long stamp) {
        Quote q = quote(s, account, actor, live, choice, dest, from, feeInGoods);
        if (q.why == null && stamp >= 0 && stamp != q.stamp()) return new Result(0, "Prices changed. Check the new numbers.");
        Result r = book(s, account, actor, q, dest);
        if (!r.ok()) return r;
        Map<String, Integer> need = new HashMap<>(q.take);
        for (ItemStack st : live) {
            if (st.isEmpty() || spec(st) == null) continue;
            String id = Prices.idOf(st.getItem());
            int n = Math.min(st.getCount(), need.getOrDefault(id, 0));
            if (n > 0) { st.shrink(n); need.merge(id, -n, Integer::sum); }
        }
        return r;
    }

    /** A mine or quarry warehouse section of the account: the one-call form for the Mines page. */
    public static Result sendSection(MinecraftServer s, String account, UUID actor, String siteId, String choice, Dest dest, boolean feeInGoods) {
        CargoData d = CargoData.get(s);
        net.indcomplex.mining.MineSites.Site site = net.indcomplex.mining.MineSites.byId(siteId);
        if (site == null || !OreApi.hasAccess(s, account, siteId)) return new Result(0, "No warehouse section there.");
        Result r = send(s, account, actor, d.store(account, OreApi.key(siteId)), choice, dest, new BlockPos(site.x, site.y, site.z), feeInGoods, -1);
        if (r.ok()) d.setDirty();
        return r;
    }

    // ------------------------------------------------------------------ status
    public record Status(int id, String text, String state, int secondsLeft) {}

    public static String text(Map<String, Integer> m) {
        StringJoiner j = new StringJoiner(", ");
        m.forEach((k, v) -> j.add(v + " " + nice(k)));
        return j.toString();
    }

    public static List<Status> status(MinecraftServer s, String account) {
        List<Status> l = new ArrayList<>();
        long now = Bank.now(s);
        for (MillData.Order o : MillData.get(s).orders.values()) {
            if (!o.account.equals(account)) continue;
            int left = (int) Math.max(0, (o.arrive - now + 19) / 20);
            String state = left > 0 ? "on the way" : !o.note.isEmpty() ? o.note : o.destKind.equals("me") ? "waiting for you" : "arriving";
            l.add(new Status(o.id, text(o.out), state, left));
        }
        return l;
    }

    /** Point a waiting or running order somewhere else. */
    public static String redirect(MinecraftServer s, UUID actor, int id, Dest dest) {
        MillData d = MillData.get(s);
        MillData.Order o = d.orders.get(id);
        if (o == null || role(s, o.account, actor) < BizData.PARTNER) return "That is not your order.";
        if (!dest.toMe) {
            ServerLevel lv = level(s, dest.dim);
            if (lv == null || !maySee(lv, actor, dest.pos)) return "You cannot deliver there.";
        }
        o.actor = actor;
        o.destKind = dest.toMe ? "me" : "chest"; o.destDim = dest.dim; o.destPos = dest.pos.asLong();
        o.told = false; o.retry = 0; o.note = "";
        d.setDirty();
        return null;
    }

    // ------------------------------------------------------------------ arrivals
    private static List<ItemStack> stacks(Item it, int n) {
        List<ItemStack> l = new ArrayList<>();
        for (int left = n; left > 0; ) { int k = Math.min(left, new ItemStack(it).getMaxStackSize()); l.add(new ItemStack(it, k)); left -= k; }
        return l;
    }

    /** Delivers what is due. What cannot go in waits in the order, with one message. */
    static void arrive(MinecraftServer s, long now) {
        MillData d = MillData.get(s);
        for (var it = d.orders.values().iterator(); it.hasNext(); ) {
            MillData.Order o = it.next();
            if (o.arrive > now || now < o.retry) continue;
            if (o.out.keySet().stream().anyMatch(k -> item(k) == Items.AIR)) continue;   // a switched-off or missing item: keep it
            if (o.destKind.equals("me")) {
                ServerPlayer p = s.getPlayerList().getPlayer(o.actor);
                if (p == null || !p.isAlive()) continue;   // a dead player's inventory is lost on respawn
                List<ItemStack> l = new ArrayList<>();
                o.out.forEach((k, v) -> l.addAll(stacks(item(k), v)));
                it.remove();
                d.setDirty();
                Hooks.deliver.deliver(p, l, "the mill");
                Bank.tell(s, o.actor, "[Mill] Order " + o.id + " delivered.", true);
                continue;
            }
            ServerLevel lv = level(s, o.destDim);
            BlockPos at = BlockPos.of(o.destPos);
            if (lv == null) continue;
            if (!ChunkGate.ready(lv, at.getX(), at.getZ(), at.getX(), at.getZ())) continue;   // loads it: works with nobody nearby
            String where = at.getX() + " " + at.getY() + " " + at.getZ();
            if (!mayUse(lv, o.actor, at)) { waits(s, d, o, now, "target gone", "The container at " + where + " is gone. Order " + o.id + " waits: pick another place on the Mill page."); continue; }
            IItemHandler h = Links.handler(lv, at);
            for (var e : new ArrayList<>(o.out.entrySet())) {
                int left = e.getValue();
                for (ItemStack st : stacks(item(e.getKey()), left)) {
                    ItemStack rest = ItemHandlerHelper.insertItemStacked(h, st, false);
                    left -= st.getCount() - rest.getCount();
                }
                if (left != e.getValue()) d.setDirty();
                if (left <= 0) o.out.remove(e.getKey()); else o.out.put(e.getKey(), left);
            }
            if (o.out.isEmpty()) { it.remove(); d.setDirty(); Bank.tell(s, o.actor, "[Mill] Order " + o.id + " delivered to " + where + ".", true); }
            else waits(s, d, o, now, "target full", "The container at " + where + " is full. The rest of order " + o.id + " waits: make room.");
        }
    }

    private static void waits(MinecraftServer s, MillData d, MillData.Order o, long now, String note, String msg) {
        o.retry = now + 200;
        if (!o.note.equals(note)) { o.note = note; d.setDirty(); }
        if (!o.told) { o.told = true; d.setDirty(); Bank.tell(s, o.actor, "[Mill] " + msg, false); }
    }
}
