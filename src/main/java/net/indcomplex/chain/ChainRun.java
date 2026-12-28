/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chain;

import net.indcomplex.business.BizData;
import net.indcomplex.cargo.Cargo;
import net.indcomplex.cargo.Carrier;
import net.indcomplex.chain.ChainData.Line;
import net.indcomplex.chain.ChainData.Load;
import net.indcomplex.chain.ChainData.Plan;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.group.GroupOps;
import net.indcomplex.group.GroupOrders;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MachineType;
import net.indcomplex.manage.Crew;
import net.indcomplex.managerbuy.PartsNow;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Share;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shipyard.YardChain;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 043 chain: one look at the supply chain of one contract. For every part: what is there, what lies in another facility of the player, who can
 * make it, what has to be bought. act = also send orders, move and buy goods; else it only counts, for the page.
 * Every piece is counted in one place at a time (at the dock, landed, under way, in an open order, finished in a crate), and all of that is
 * saved, so a restart orders nothing twice.
 */
public final class ChainRun {
    static final int EVERY = 60, CARRY = 40, STACKS = 18, ORDERS = 10, DEPTH = 6, RETRY = 200;
    /** The self check has no shops and no staff of its own: it sets these. */
    static long lead = Supplies.LEAD;
    static boolean noCrewNeeded;

    private static final TicketType<ChunkPos> TICKET = TicketType.create("indc_chain", Comparator.comparingLong(ChunkPos::toLong), 260);

    /** All land of one account that lies together: goods are carried inside it. */
    static final class Site {
        String key = "", account = "", name = "";
        int yard;
        BlockPos at;
        final List<Claim> claims = new ArrayList<>();
        final Map<BlockPos, MachineType> machines = new LinkedHashMap<>();
        boolean loaded = true, crew;
        List<BlockEntity> boxes;
    }
    private record Maker(Job job, Site site) {}

    final MinecraftServer s;
    final ServerLevel lv;
    final ServerPlayer p;
    final Plan plan;
    final boolean act;
    final ContractBoard.Contract c;
    final ChainData data;
    final OrderManager om;
    final long now;
    final Map<String, Site> sites = new TreeMap<>();
    final List<CompoundTag> rows = new ArrayList<>();
    final Set<String> used = new HashSet<>();
    private final Map<String, Supplies.Quote> quotes = new HashMap<>();
    private final Map<String, Integer> virtual = new HashMap<>();   // the page: stock it already counted for another line
    long todo;       // money still to spend
    int stuck;
    int doneRows, makingRows, buyingRows, shippingRows, choiceCount, makeChoiceCount;
    final Set<String> choiceItems = new java.util.LinkedHashSet<>();
    final Set<String> activeAccounts = new HashSet<>();

    ChainRun(ServerPlayer p, Plan plan, boolean act) {
        this.p = p; this.plan = plan; this.act = act;
        s = p.server; lv = s.overworld(); data = ChainData.get(s); om = OrderManager.get(s); now = Bank.now(s);
        c = ContractBoard.get(s).find(plan.cid);
        survey();
    }

    static void tick(MinecraftServer s) {
        if (s.getTickCount() % EVERY != 37) return;
        ChainData d = ChainData.get(s);
        ContractBoard cb = ContractBoard.get(s);
        if (!d.released.isEmpty() && d.released.removeIf(cid -> {
            ContractBoard.Contract c = cb.find(cid);
            return c == null || c.state != ContractBoard.S_AWARDED;
        })) d.setDirty();
        if (!d.cancelled.isEmpty() && d.cancelled.removeIf(cid -> {
            ContractBoard.Contract c = cb.find(cid);
            return c == null || c.state != ContractBoard.S_AWARDED;
        })) d.setDirty();
        for (Plan plan : List.copyOf(d.plans.values())) {
            if (!noCrewNeeded && plan.begun && !plan.manual && plan.mode.isEmpty()) {
                ContractBoard.Contract c = cb.find(plan.cid);
                if (c != null && c.state == ContractBoard.S_AWARDED && tryHealSingleSite(s, plan, c, d)) continue;
            }
            ServerPlayer p = s.getPlayerList().getPlayer(plan.owner);
            if (p == null && plan.root != null && plan.root.startsWith("b:")) p = net.indcomplex.hq.my.Roster.api.boss(s, plan.root);
            if (p != null) round(p, plan);
        }
    }

    /** Offline manager round: runs active supply chains for this account using the away stand-in player. */
    public static void tickAway(MinecraftServer s, ServerPlayer stand, String account) {
        for (Plan plan : List.copyOf(ChainData.get(s).plans.values())) {
            if (account.equals(plan.root) && plan.owner.equals(stand.getUUID())) round(stand, plan);
        }
    }

    static void round(ServerPlayer p, Plan plan) {
        ContractBoard.Contract c = ContractBoard.get(p.server).find(plan.cid);
        ChainData d = ChainData.get(p.server);
        boolean over = c == null || c.state != ContractBoard.S_AWARDED || Crew.role(p.server, plan.root, plan.owner) < BizData.PARTNER;
        if (!ChainNet.on()) plan.on = false;   // switched off: goods on the way still arrive
        if (!plan.begun) { if (over) { d.plans.remove(plan.cid); d.setDirty(); } return; }
        if (!over && tryHealSingleSite(p.server, plan, c, d)) return;
        if (!plan.on && !over && plan.loads.isEmpty()) return;
        try {
            ChainRun r = new ChainRun(p, plan, true);
            if (over) r.close(); else r.run();
        } catch (RuntimeException ex) {
            plan.on = false;   // never the same mistake every few seconds
            net.indcomplex.IndComplex.LOG.error("[chain] contract {} stopped", plan.cid, ex);
        }
        d.setDirty();
    }

    /** Heals all auto-started single-site supply chain plans for this player immediately (e.g. when opening Production). */
    public static void healFor(ServerPlayer p) {
        if (p == null || noCrewNeeded || !ChainNet.on()) return;
        ChainData d = ChainData.get(p.server);
        ContractBoard cb = ContractBoard.get(p.server);
        for (Plan plan : List.copyOf(d.plans.values())) {
            boolean coOp = plan.root != null && plan.root.startsWith("b:") && Crew.role(p.server, plan.root, p.getUUID()) >= BizData.PARTNER;
            if (!p.getUUID().equals(plan.owner) && !coOp || !plan.begun) continue;
            ContractBoard.Contract c = cb.find(plan.cid);
            if (c == null || c.state != ContractBoard.S_AWARDED) continue;
            if (Crew.role(p.server, plan.root, plan.owner) < BizData.PARTNER) continue;
            tryHealSingleSite(p.server, plan, c, d);
        }
    }

    /** Stops any supply chain plan and suppresses auto-respawn when the player explicitly cancels a contract's order. */
    public static void cancelContractOrder(MinecraftServer s, int contractId) {
        if (s == null || contractId < 0) return;
        ChainData d = ChainData.get(s);
        d.cancelled.add(contractId);
        Plan plan = d.plans.get(contractId);
        if (plan != null) {
            plan.on = false;
            OrderManager om = OrderManager.get(s);
            for (Line l : plan.lines.values()) {
                if (l.order < 0) continue;
                int id = l.order;
                l.order = -1; l.qty = 0; l.inputs = 0; l.account = "";
                Order sub = om.order(id);
                if (sub != null && !sub.state.over()) om.cancel(id);
            }
            if (plan.loads.isEmpty()) d.plans.remove(contractId);
        }
        d.setDirty();
    }

    /** Releases a contract's supply chain hold when the player explicitly clicks Resume on its production order. */
    public static void releaseContract(MinecraftServer s, int contractId) {
        if (s == null || contractId < 0) return;
        ChainData d = ChainData.get(s);
        boolean changed = d.released.add(contractId);
        Plan plan = d.plans.get(contractId);
        if (plan != null) {
            plan.released = true;
            changed = true;
            if (!plan.manual && plan.mode.isEmpty() && plan.loads.isEmpty()) {
                OrderManager om = OrderManager.get(s);
                for (Line l : plan.lines.values()) {
                    if (l.order < 0) continue;
                    Order sub = om.order(l.order);
                    if (sub != null && !sub.state.over() && sub.kind == Order.MANUAL && sub.contractId != contractId) om.cancel(sub.id);
                }
                d.plans.remove(contractId);
            }
        }
        if (changed) d.setDirty();
    }

    /** Probes whether fulfilling contract c genuinely spans >1 distinct owned account across the player's facilities. */
    static boolean isMultiCompany(ServerPlayer p, ContractBoard.Contract c, String rootAccount) {
        if (p == null || c == null) return false;
        Plan tmp = new Plan();
        tmp.cid = c.id;
        tmp.owner = p.getUUID();
        tmp.root = rootAccount == null ? "" : rootAccount;
        ChainRun probe = new ChainRun(p, tmp, false);
        probe.run();
        return probe.activeAccounts.size() > 1;
    }

    private static boolean planMultiCompany(MinecraftServer s, Plan plan, ContractBoard.Contract c) {
        Set<String> accs = new HashSet<>();
        if (plan.root != null && !plan.root.isEmpty()) accs.add(plan.root);
        Set<String> siteKeys = new HashSet<>();
        for (Line l : plan.lines.values()) {
            if (!l.account.isEmpty()) accs.add(l.account);
            if (!l.maker.isEmpty()) siteKeys.add(l.maker);
            if (!l.site.isEmpty()) siteKeys.add(l.site);
        }
        if (accs.size() > 1) return true;
        if (!siteKeys.isEmpty()) {
            PropertyData pd = PropertyData.get(s.overworld());
            for (List<Claim> all : List.of(new ArrayList<>(pd.lots.values()), pd.deeds, pd.exts)) {
                for (Claim k : all) {
                    if (k.owner == null) continue;
                    String key = "c:" + k.kind.name() + ":" + k.id;
                    if (siteKeys.contains(key)) {
                        accs.add(k.company() ? "b:" + k.biz : "p:" + k.owner);
                        if (accs.size() > 1) return true;
                    }
                }
            }
        }
        if (plan.lines.isEmpty()) {
            ServerPlayer op = s.getPlayerList().getPlayer(plan.owner);
            return op == null || isMultiCompany(op, c, plan.root);
        }
        return false;
    }

    /**
     * Self-heals previously auto-started single-company non-ship, non-defense ChainData plans
     * so paused assembly orders unpause immediately and run directly in OrderManager without Shipping Crate sub-order detours.
     * Respects manually started/configured plans, shipyard hulls, country defense contracts (PartsDesk), and multi-company chains (>1 distinct account).
     */
    private static boolean tryHealSingleSite(MinecraftServer s, Plan plan, ContractBoard.Contract c, ChainData d) {
        if (noCrewNeeded || c == null || !plan.begun || plan.manual || !plan.mode.isEmpty()
                || YardChain.ship(c) || net.indcomplex.defense.industry.DefenseContracts.ours(c)) return false;
        if (planMultiCompany(s, plan, c)) return false;
        if (!plan.on && !plan.loads.isEmpty()) return false;
        OrderManager om = OrderManager.get(s);
        for (Line l : plan.lines.values()) {
            if (l.order < 0) continue;
            Order o = om.order(l.order);
            if (o == null || o.state.over()) continue;
            if (l.item.equals(c.item) && o.contractId == c.id) {
                om.setPaused(o.id, false);
                om.setBuyMissing(o.id, true);
            } else if (o.kind == Order.MANUAL) {
                om.cancel(o.id);
            }
        }
        boolean hasRoot = false;
        for (Order o : om.orders(plan.owner)) {
            if (o.contractId == c.id && !o.state.over()) {
                hasRoot = true;
                if (o.paused) om.setPaused(o.id, false);
                om.setBuyMissing(o.id, true);
            }
        }
        if (!hasRoot) {
            int kind = c.kind == ContractBoard.QUICK ? Order.QUICK : Order.BID;
            Order created = om.create(plan.owner, kind, c.id, c.item, c.qty);
            if (created != null) om.setBuyMissing(created.id, true);
        }
        d.plans.remove(plan.cid);
        d.setDirty();
        return true;
    }

    private void survey() {
        PropertyData pd = PropertyData.get(lv);
        for (List<Claim> all : List.of(new ArrayList<>(pd.lots.values()), pd.deeds, pd.exts)) for (Claim k : all) {
            if (k.owner == null) continue;
            String account = k.company() ? "b:" + k.biz : "p:" + k.owner;
            int role = Crew.role(s, account, plan.owner);
            if (account.equals(plan.root) ? role < BizData.PARTNER : role != BizData.OWNER) continue;
            int yard = Share.yard(lv, plan.owner, k.center(64));
            String key = "c:" + k.kind.name() + ":" + k.id;
            Site site = sites.values().stream().filter(x -> x.yard == yard && yard >= 0 && x.account.equals(account)).findFirst().orElse(null);
            if (site == null) { site = new Site(); site.key = key; site.account = account; site.yard = yard; site.at = k.center(64); sites.put(key, site); }
            site.claims.add(k);
            if (site.name.isEmpty() && k.business != null) site.name = k.business;
        }
        for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) {
            if (!r.dim.equals("minecraft:overworld")) continue;
            Site site = siteAt(r.pos);
            MachineType t = type(r.snap.getString("typeId"));
            if (site == null || t == null) continue;
            if (site.machines.isEmpty()) site.at = r.pos;
            site.machines.put(r.pos, t);
            if (!lv.hasChunkAt(r.pos)) site.loaded = false;
        }
        Set<UUID> handOwners = new HashSet<>();
        handOwners.add(plan.owner);
        if (p != null) handOwners.add(p.getUUID());
        if (plan.root != null && plan.root.startsWith("b:")) {
            BizData.Biz rb = BizData.get(s).biz.get(Crew.bizId(plan.root));
            if (rb != null) handOwners.addAll(rb.members.keySet());
        }
        for (UUID u : handOwners) for (BlockPos h : om.hands(u)) { Site site = siteAt(h); if (site != null) site.crew = true; }
        List<net.indcomplex.hq.my.Places.Place> knownPlaces = p != null && net.indcomplex.hq.my.Places.on() ? net.indcomplex.hq.my.Places.list(p) : List.of();
        for (Site x : sites.values()) {
            if (noCrewNeeded) x.crew = true;
            if (x.name.isEmpty()) x.name = resolveSiteName(x, knownPlaces);
        }
    }
    private String resolveSiteName(Site x, List<net.indcomplex.hq.my.Places.Place> knownPlaces) {
        String region = regionOf(x.at.getX(), x.at.getZ());
        // 1. Try matching Places entries (covers custom names & single-facility labels)
        List<net.indcomplex.hq.my.Places.Place> matched = new ArrayList<>();
        for (var q : knownPlaces) {
            boolean hit = false;
            for (Claim c : x.claims) if (q.claims.contains(c)) { hit = true; break; }
            if (hit) matched.add(q);
        }
        if (matched.size() == 1) {
            var q = matched.get(0);
            if (!q.auto && !q.name.isEmpty()) return q.name;
            if (!q.label.isEmpty()) return region.isEmpty() ? q.label : q.label + " \u00b7 " + region;
        }
        // 2. Try FabCrew plants present on this site
        List<String> plantTitles = new ArrayList<>();
        for (var pl : net.indcomplex.chips.FabRole.Plant.values()) {
            if (pl.metal()) continue;
            if (x.claims.stream().anyMatch(k -> !net.indcomplex.chips.FabCrew.machines(s, pl, k.x0, k.z0, k.x1, k.z1).isEmpty())) {
                plantTitles.add(pl.title);
            }
        }
        if (plantTitles.isEmpty()) {
            for (var pl : net.indcomplex.chips.FabRole.Plant.values()) {
                if (!pl.metal()) continue;
                if (x.claims.stream().anyMatch(k -> !net.indcomplex.chips.FabCrew.machines(s, pl, k.x0, k.z0, k.x1, k.z1).isEmpty())) {
                    plantTitles.add(pl.title);
                }
            }
        }
        if (!plantTitles.isEmpty()) {
            String base = plantTitles.size() == 1 ? plantTitles.get(0) : plantTitles.get(0) + " & " + plantTitles.get(1);
            return region.isEmpty() ? base : base + " \u00b7 " + region;
        }
        // 3. Try ConstructData buildings on this site
        net.indcomplex.construct.ConstructData cd = net.indcomplex.construct.ConstructData.get(lv);
        for (var cs : cd.sites.values()) {
            if (cs.wall) continue;
            if (x.claims.stream().anyMatch(k -> k.contains(cs.cx, cs.cz))) {
                var pc = net.indcomplex.construct.Catalogue.piece(cs.what);
                if (pc != null && !pc.label().isEmpty()) return region.isEmpty() ? pc.label() : pc.label() + " \u00b7 " + region;
            }
        }
        // 4. Company name or Personal Plot fallback
        var b = BizData.get(s).biz.get(Crew.bizId(x.account));
        if (b != null) return region.isEmpty() ? b.name + " (" + x.at.getX() + ", " + x.at.getZ() + ")" : b.name + " \u00b7 " + region;
        return region.isEmpty() ? "Personal Plot (" + x.at.getX() + ", " + x.at.getZ() + ")" : "Personal Plot \u00b7 " + region;
    }
    private String siteLabel(Site x, String item) {
        if (x == null) return "No facility";
        // On a combined site holding multiple plants (e.g. Chip Fab + Jet Engine Plant), name the specific plant making item
        if (x.name.contains(" & ")) {
            String path = Prices.path(item);
            String region = regionOf(x.at.getX(), x.at.getZ());
            for (var pl : net.indcomplex.chips.FabRole.Plant.values()) {
                boolean match = pl == net.indcomplex.chips.FabRole.Plant.CHIP
                        ? path.equals("silicon_wafer") || net.indcomplex.economy.FabMade.CHIPS.contains(path)
                        : pl.products.contains(path);
                if (match && x.claims.stream().anyMatch(k -> !net.indcomplex.chips.FabCrew.machines(s, pl, k.x0, k.z0, k.x1, k.z1).isEmpty())) {
                    return region.isEmpty() ? pl.title : pl.title + " \u00b7 " + region;
                }
            }
        }
        return x.name;
    }
    private static String regionOf(int x, int z) {
        try {
            var nm = net.indcomplex.map.NationMap.get();
            if (nm != null) {
                String nid = nm.nationAt(x, z);
                if (nid != null && !nid.isEmpty()) {
                    var n = net.indcomplex.factions.Nation.get(nid);
                    return n != null && n.name() != null && !n.name().isEmpty() ? n.name() : nid.replace('_', ' ');
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }
    private static final Map<String, MachineType> TYPES = new HashMap<>();
    private static MachineType type(String id) { if (TYPES.isEmpty()) for (MachineType t : MachineType.values()) TYPES.put(t.id, t); return TYPES.get(id); }
    private Site siteAt(BlockPos q) { for (Site x : sites.values()) for (Claim k : x.claims) if (k.contains(q.getX(), q.getZ())) return x; return null; }
    static String nameOf(MinecraftServer s, String account) {
        var b = BizData.get(s).biz.get(Crew.bizId(account));
        return b != null ? b.name : "Personal";
    }

    /** Can goods move from this facility to where they are needed (carried on site, or by truck on the same landmass)? */
    private boolean reachable(Site from, Site sink) {
        if (from == sink) return true;
        BlockPos b = sink != null ? sink.at : YardChain.at(plan.dock);
        if (b == null) return true;
        if (Share.walk(lv, plan.owner, from.at, b)) return true;
        var px = net.indcomplex.cargo.Places.get(net.indcomplex.cargo.Places.bayId(from.at));
        var py = net.indcomplex.cargo.Places.get(net.indcomplex.cargo.Places.bayId(b));
        return px != null && py != null && px.landmass() == py.landmass();
    }

    /** Best machine for it: reachable by land first, then one with a crew, then on the site/account that needs it. */
    private Maker maker(Item item, Site near) {
        Maker best = null; int top = -1;
        String prefAcc = near != null ? near.account : plan.root;
        for (Job j : OrderManager.jobs(item)) for (Site x : sites.values()) {
            if (x.machines.values().stream().noneMatch(t -> t.canRun(j) && net.indcomplex.machine.brand.Sizing.fits(t, j))) continue;
            int v = (reachable(x, near) ? 16 : 0)
                    + (x.crew || !x.loaded ? 8 : 0)
                    + (near != null && x == near ? 4 : 0)
                    + (prefAcc != null && !prefAcc.isEmpty() && prefAcc.equals(x.account) ? 2 : 0);
            if (v > top) { top = v; best = new Maker(j, x); }
        }
        return best;
    }

    private boolean viable(Item it, Site near, int depth) {
        String key = Prices.idOf(it) + "|" + (near == null ? "" : near.key);
        Boolean known = can.get(key);
        if (known != null) return known;
        can.put(key, false);   // a loop ends here
        Maker m = maker(it, near);
        boolean ok = m != null && reachable(m.site, near) && (m.site.crew || !m.site.loaded) && depth <= DEPTH;
        if (ok) for (Job.Input i : m.job.inputs()) {
            ItemStack[] kinds = i.ingredient().getItems();
            if (kinds.length != 1) continue;
            Item child = kinds[0].getItem();
            boolean buyable = Supplies.usable(child) || isDeskPart(Prices.idOf(child));
            if (buyable && quote(child, i.count()) != null || viable(child, m.site, depth + 1)) continue;
            ok = false;
        }
        can.put(key, ok);
        return ok;
    }
    private boolean isDeskPart(String itemId) {
        return c != null && net.indcomplex.defense.industry.DefenseContracts.ours(c) && net.indcomplex.defense.industry.PartsDesk.isDeskItem(itemId);
    }
    private final Map<String, Boolean> can = new HashMap<>();

    // ------------------------------------------------------------------ chests and crates
    private List<BlockEntity> boxes(Site x) {
        if (x.boxes != null) return x.boxes;
        x.boxes = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        java.util.function.BiConsumer<Integer, Integer> scanChunk = (cx, cz) -> {
            long ck = ChunkPos.asLong(cx, cz);
            if (!seen.add(ck)) return;
            var ch = lv.getChunkSource().getChunkNow(cx, cz);
            if (ch == null) return;
            for (BlockEntity be : ch.getBlockEntities().values()) {
                if (!OrderManager.holds(be) || be.isRemoved()) continue;
                BlockPos bp = be.getBlockPos();
                for (Claim k : x.claims) {
                    if (k.contains(bp.getX(), bp.getZ())) { x.boxes.add(be); break; }
                }
            }
        };
        // Prioritize chunks around known machines and site anchor first (critical on large >160-chunk deeds)
        for (BlockPos mp : x.machines.keySet()) {
            int mcx = mp.getX() >> 4, mcz = mp.getZ() >> 4;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) scanChunk.accept(mcx + dx, mcz + dz);
        }
        if (x.at != null) {
            int acx = x.at.getX() >> 4, acz = x.at.getZ() >> 4;
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) scanChunk.accept(acx + dx, acz + dz);
        }
        // Scan all remaining loaded chunks inside this site's claims (getChunkNow never loads chunks)
        for (Claim k : x.claims) {
            for (int cx = k.x0 >> 4; cx <= k.x1 >> 4; cx++)
                for (int cz = k.z0 >> 4; cz <= k.z1 >> 4; cz++)
                    scanChunk.accept(cx, cz);
        }
        return x.boxes;
    }
    private BlockPos crate(Site x) {
        BlockPos best = null, bestOpen = null;
        for (BlockEntity be : boxes(x)) if (be instanceof ShipCrateBE k && (k.owner == null || k.owner.equals(plan.owner) || !Crew.bizId(x.account).isEmpty() && Crew.role(s, x.account, k.owner) >= 0)) {
            BlockPos bp = be.getBlockPos();
            if (best == null || bp.distSqr(x.at) < best.distSqr(x.at)) best = bp;
            boolean open = false;
            for (int i = 0; i < k.getContainerSize(); i++) if (k.getItem(i).isEmpty()) { open = true; break; }
            if (open && (bestOpen == null || bp.distSqr(x.at) < bestOpen.distSqr(x.at))) bestOpen = bp;
        }
        return bestOpen != null ? bestOpen : best;
    }
    private static boolean plain(ItemStack x, Item item) { return x.is(item) && !(x.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA) && x.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).contains("indc_import")); }
    private static int count(Container k, Item item) { int n = 0; for (int i = 0; i < k.getContainerSize(); i++) if (plain(k.getItem(i), item)) n += k.getItem(i).getCount(); return n; }

    /** Pieces in this facility that nobody waits for: not parts of an open order, not already counted for a line. */
    private int free(Site x, Item item) { int[] f = split(x, item); return f[0] + f[1] - virtual.getOrDefault(x.key + Prices.idOf(item), 0); }
    /** The same as {in chests, in crates}: what waits in a chest for an order is never taken in place of a piece in the crate. */
    private int[] split(Site x, Item item) {
        String id = Prices.idOf(item);
        int chests = 0, crates = 0;
        boolean busy = false;
        for (Order o : om.openOrders()) if (o.owner.equals(plan.owner) && ChainData.accountOf(s, o.id) == null && o.contractId != plan.cid)
            for (Job j : OrderManager.jobs(Prices.item(o.item))) for (Job.Input in : j.inputs()) if (in.ingredient().test(new ItemStack(item))) busy = true;
        for (BlockEntity be : boxes(x)) {
            int n = count((Container) be, item);
            if (n == 0) continue;
            if (be instanceof ShipCrateBE) {
                n = Math.min(n, om.loose(be.getBlockPos(), item, n));
                for (Plan q : data.plans.values()) for (Line l : q.lines.values()) if (l.crate == be.getBlockPos().asLong() && l.item.equals(id)) n -= l.ready;
                crates += Math.max(0, n);
            } else if (!busy) chests += n;
        }
        for (Plan q : data.plans.values()) for (Line l : q.lines.values()) {
            if (l.site.equals(x.key) && l.item.equals(id)) chests -= l.got;
            if (l.order >= 0 && l.maker.equals(x.key)) for (Job j : OrderManager.jobs(Prices.item(l.item)).stream().limit(1).toList())
                for (Job.Input in : j.inputs()) if (in.ingredient().test(new ItemStack(item))) chests -= in.count() * l.inputs;
        }
        return new int[]{Math.max(0, chests), crates};
    }

    /** Takes n pieces out: only = that one crate. */
    private List<ItemStack> take(Site x, Item item, int n, long only) {
        List<ItemStack> out = new ArrayList<>();
        int[] may = only != 0 ? new int[]{0, n} : split(x, item);
        for (int pass = 0; pass < 2; pass++) for (BlockEntity be : boxes(x)) {
            boolean crate = be instanceof ShipCrateBE;
            if (n <= 0 || crate != (pass == 1) || only != 0 && be.getBlockPos().asLong() != only) continue;
            Container k = (Container) be;
            int most = Math.min(may[pass], crate && only == 0 ? Math.min(n, om.loose(be.getBlockPos(), item, count(k, item))) : n), got = 0;
            for (int i = 0; i < k.getContainerSize() && got < most; i++) {
                if (!plain(k.getItem(i), item)) continue;
                ItemStack t = k.removeItem(i, Math.min(most - got, k.getItem(i).getCount()));
                if (!t.isEmpty()) { out.add(t); got += t.getCount(); }
            }
            if (got > 0) { k.setChanged(); if (crate) om.took(be.getBlockPos(), item, got); }
            n -= got; may[pass] -= got;
        }
        return out;
    }
    private static int sum(List<ItemStack> l) { int n = 0; for (ItemStack x : l) n += x.getCount(); return n; }

    /** Puts as much of the load as fits into the facility's chests (never its Shipping Crate: what lies there counts as finished), nearest the consuming machine first. */
    private int put(Site x, List<ItemStack> goods, BlockPos anchor) {
        List<BlockEntity> dests = new ArrayList<>(boxes(x));
        if (anchor != null) dests.sort(Comparator.comparingDouble(be -> be.getBlockPos().distSqr(anchor)));
        int done = 0;
        for (ItemStack g : goods) for (int pass = 0; pass < 2; pass++) for (BlockEntity be : dests) {
            if (g.isEmpty() || !OrderManager.keepsSupplies(be)) continue;
            Container k = (Container) be;
            for (int i = 0; i < k.getContainerSize() && !g.isEmpty(); i++) {
                ItemStack in = k.getItem(i);
                if (!k.canPlaceItem(i, g)) continue;
                int max = Math.min(k.getMaxStackSize(), g.getMaxStackSize());
                if (pass == 0 && !in.isEmpty() && ItemStack.isSameItemSameComponents(in, g) && in.getCount() < max) {
                    int n = Math.min(g.getCount(), max - in.getCount());
                    in.grow(n); g.shrink(n); done += n; k.setChanged();
                } else if (pass == 1 && in.isEmpty()) {
                    int n = Math.min(g.getCount(), max);
                    k.setItem(i, g.split(n)); done += n; k.setChanged();
                }
            }
        }
        goods.removeIf(ItemStack::isEmpty);
        return done;
    }

    /** Picks the machine on site x that will actually consume this arriving item (so multi-plant plots deliver to the right building's bins). */
    private BlockPos anchorFor(Site x, String itemId, String path) {
        if (x == null || x.machines.isEmpty()) return x == null ? null : x.at;
        Item it = Prices.item(itemId);
        ItemStack probe = it == null ? ItemStack.EMPTY : new ItemStack(it);
        // 1. Prefer machines on x that build the immediate parent product in path (and accept itemId)
        if (path != null && !path.isEmpty()) {
            int cut = path.lastIndexOf('>');
            if (cut > 0) {
                String before = path.substring(0, cut);
                int prev = before.lastIndexOf('>');
                String parentId = prev >= 0 ? before.substring(prev + 1) : before;
                Item parentItem = Prices.item(parentId);
                if (parentItem != null) {
                    for (Job j : OrderManager.jobs(parentItem)) {
                        for (var e : x.machines.entrySet()) {
                            if (e.getValue().canRun(j) && net.indcomplex.machine.brand.Sizing.fits(e.getValue(), j)) return e.getKey();
                        }
                    }
                }
            }
        }
        // 2. Fallback: any machine on x whose jobs take this item as an input
        if (!probe.isEmpty()) {
            for (var e : x.machines.entrySet()) {
                for (Job j : net.indcomplex.machine.Jobs.forMachine(e.getValue())) {
                    if (!net.indcomplex.machine.brand.Sizing.fits(e.getValue(), j)) continue;
                    for (Job.Input in : j.inputs()) {
                        if (in.ingredient().test(probe)) return e.getKey();
                    }
                }
            }
        }
        return x.at;
    }

    // ------------------------------------------------------------------ money
    private boolean sole(String account) {
        var b = BizData.get(s).biz.get(Crew.bizId(account));
        return b == null || GroupOps.others(b, plan.owner).isEmpty();
    }
    private boolean pay(String from, String to, long n, String what) {
        if (n <= 0 || from.equals(to)) return true;
        if (Crew.balance(s, from) < n) return false;
        long day = Bank.day(s);
        if (!sole(from) || !sole(to)) {
            if (!Crew.debit(s, from, n, what)) return false;
            Crew.credit(s, to, n, what);
            return true;
        }
        BizData bd = BizData.get(s);
        var a = bd.biz.get(Crew.bizId(from)); var b = bd.biz.get(Crew.bizId(to));
        if (a == null) EconData.get(s).add(Crew.person(from), -n, what, day);
        else {
            long profit = Math.max(0, a.balance - a.startTotal);
            a.startTotal = Math.max(0, a.startTotal - Math.max(0, n - profit));
            a.balance -= n; a.book(day, "transfers", -n);
            a.note("D" + day + "  Paid " + Money.fmt(n) + " to " + nameOf(s, to) + ": " + what);
        }
        if (b == null) EconData.get(s).add(Crew.person(to), n, what, day);
        else {
            b.startTotal += n; b.balance += n; b.book(day, "transfers", n);
            b.note("D" + day + "  " + Money.fmt(n) + " from " + nameOf(s, from) + ": " + what);
        }
        bd.setDirty();
        return true;
    }
    /** The account can pay n: what it lacks the contract's company lends it. Null = yes, else the reason. */
    private String fund(String account, long n) {
        long lacks = n - Crew.balance(s, account);
        if (lacks <= 0) return null;
        if (account.equals(plan.root) || !sole(account) || !sole(plan.root)) return nameOf(s, account).replace("Your own land", "Your own account") + " needs " + Money.fmt(n) + " and has " + Money.fmt(Crew.balance(s, account));
        if (!pay(plan.root, account, lacks, "lent for material")) return nameOf(s, plan.root).replace("Your own land", "Your own account") + " would have to lend " + Money.fmt(lacks) + " and has " + Money.fmt(Crew.balance(s, plan.root));
        plan.owes.merge(account, lacks, Long::sum);
        return null;
    }
    private void repay(String account, long most) {
        long n = Math.min(plan.owes.getOrDefault(account, 0L), Math.min(most, Crew.balance(s, account)));
        if (n <= 0 || !pay(account, plan.root, n, "material money back")) return;
        plan.owes.merge(account, -n, Long::sum);
        plan.owes.values().removeIf(v -> v <= 0);
    }
    private long worth(String maker, String user, String item, int n) {
        long cost = GroupOrders.price(item, n), list = Math.max(1, Prices.base(item) * n);
        return sole(maker) && sole(user) ? Math.max(cost > 0 ? cost : list, plan.cost.getOrDefault(maker, 0L)) : list;
    }
    /** An account paid for something this contract needs: it goes on with the goods it makes from it. */
    private void paid(String account, long n) { if (n > 0 && !account.equals(plan.root)) plan.cost.merge(account, n, Long::sum); }

    // ------------------------------------------------------------------ one round
    void run() {
        if (c == null) return;
        if (plan.root != null && !plan.root.isEmpty()) activeAccounts.add(plan.root);
        boolean ship = YardChain.ship(c);
        plan.dock = ship ? YardChain.dock(lv, plan.cid) : "";
        if (act) { arrivals(); hold(); if (!plan.on || asleep()) return; }
        if (ship) {
            if (act && !plan.dock.isEmpty()) YardChain.handIn(lv, plan.dock, plan.owner);
            for (YardChain.Part x : YardChain.parts(lv, c, plan.owner)) line(x.item(), "", x.item(), x.need(), null, 0, x);
        } else product();
        if (act) plan.lines.entrySet().removeIf(e -> !used.contains(e.getKey()) && e.getValue().order < 0 && e.getValue().got == 0 && e.getValue().ready == 0 && plan.loads.stream().noneMatch(l -> l.path.equals(e.getKey())));
        if (act && plan.dock.isEmpty() && ship) return;
        if (act && ship) YardChain.handIn(lv, plan.dock, plan.owner);
    }

    private void close() {
        plan.on = false; plan.over = true;
        arrivals(); hold();
        for (Line l : plan.lines.values()) {
            settle(l);
            if (l.order >= 0) { int id = l.order; l.order = -1; l.account = ""; om.cancel(id); }
            l.got = 0; l.ready = 0;
        }
        plan.owes.clear();   // what is still open lies as material in that company's chests
        if (plan.loads.isEmpty()) {
            data.plans.remove(plan.cid);
            Bank.tell(s, plan.owner, "Supply chain of order " + plan.cid + " closed. " + Money.fmt(plan.spent) + " were spent on parts. Leftover goods stay where they are.", true);
        }
    }

    private int waited(String path) { int n = 0; for (Load l : plan.loads) if (l.path.equals(path)) n += l.count(); return n; }

    private void hold() {
        Set<String> want = new HashSet<>();
        for (Line l : plan.lines.values()) { if (!l.maker.isEmpty()) want.add(l.maker); if (!l.site.isEmpty()) want.add(l.site); }
        for (Load l : plan.loads) want.add(l.site);
        if (plan.on) for (Site x : sites.values()) if (!x.machines.isEmpty() && want.size() < 8) want.add(x.key);
        want.stream().map(sites::get).filter(x -> x != null).limit(8).forEach(x -> {
            Set<ChunkPos> chunks = new java.util.LinkedHashSet<>();
            if (x.at != null) chunks.add(new ChunkPos(x.at));
            for (BlockPos mp : x.machines.keySet()) {
                if (chunks.size() >= 16) break;
                chunks.add(new ChunkPos(mp));
            }
            for (ChunkPos cp : chunks) lv.getChunkSource().addRegionTicket(TICKET, cp, 3, cp);
        });
    }

    /** Facilities that were not loaded: what lies there and who works there is known a moment later. Nothing is bought before that. */
    private boolean asleep() {
        if (plan.wake == 0) plan.wake = now;
        if (sites.values().stream().filter(x -> !x.machines.isEmpty()).limit(8).anyMatch(x -> !x.loaded)) plan.ready = now + EVERY;
        return now < plan.ready && now < plan.wake + 6 * EVERY;
    }

    private void arrivals() {
        for (var it = plan.loads.iterator(); it.hasNext(); ) {
            Load l = it.next();
            if (l.arrive > now) continue;
            Line line = plan.lines.get(l.path);
            if (!l.dock.isEmpty()) {
                if (YardChain.arrive(lv, l.dock, plan.owner, l.item, l.count())) { it.remove(); continue; }
                Hooks.deliver.deliver(p, l.goods, "Supply chain");   // the dock is gone
                it.remove(); continue;
            }
            Site x = sites.get(l.site);
            if (x == null) { Hooks.deliver.deliver(p, l.goods, "Supply chain"); it.remove(); continue; }   // the land was sold on the way
            if (!x.loaded) continue;
            int n = put(x, l.goods, anchorFor(x, l.item, l.path));
            if (line != null && !plan.over) { line.got += n; line.site = x.key; }
            if (l.goods.isEmpty()) it.remove();
            else if (line != null) say(line, "No room in the chests of " + x.name + " for " + l.count() + " pieces that arrived", "place", "Open the facility", x);
        }
    }

    private void say(Line l, String why, String fix, String label, Site x) { l.said = now; l.why = why; l.fix = fix + (x == null ? "" : "|" + x.account + "|" + x.key); l.label = label; }

    /** What became of the line's order since the last look. */
    private void settle(Line l) {
        if (l.order < 0) return;
        Order o = om.order(l.order);
        if (o != null && !o.state.over()) return;
        if (o != null && o.state == Order.State.CANCELLED) l.stopped = true;   // the chain itself forgets an order before it cancels it
        else l.ready += l.qty;
        l.order = -1; l.qty = 0; l.inputs = 0; l.account = "";
    }

    static int in(int a, int b) { return (a + b - 1) / b; }

    /** One part. dockPart = set for the parts of the ship itself. Returns how many are there. */
    private void line(String path, String parent, String item, int need, Site sink, int depth, YardChain.Part dockPart) {
        Item it = Prices.item(item);
        Line l = plan.lines.get(path);
        if (l == null) { l = new Line(); l.item = item; if (act) plan.lines.put(path, l); }
        used.add(path);
        CompoundTag row = new CompoundTag();
        rows.add(row);
        if (act) { settle(l); if (l.retry <= now && l.said < now) { l.why = ""; l.fix = ""; } }
        String user = sink != null ? sink.account : plan.root;
        int here = dockPart != null ? dockPart.waiting() : Math.min(l.got, Math.max(need, l.got));
        int coming = waited(path);
        // own stock that already lies where it is needed
        if (sink != null && need - here - coming - l.qty - l.ready > 0) {
            int f = Math.min(free(sink, it), need - here - coming - l.qty - l.ready);
            int inCrate = f <= 0 ? 0 : Math.max(0, f - chestOnly(sink, it));
            f -= inCrate;
            if (f > 0) {
                here += f;
                if (act) { l.got += f; l.site = sink.key; } else virtual.merge(sink.key + item, f, Integer::sum);
            }
        }
        int rem = need - here - coming - l.qty - l.ready;
        // own stock somewhere else (only on a site trucks or foot can reach)
        int stock = 0; Site store = null;
        if (rem > 0) for (Site x : sites.values()) {
            if (!x.loaded || !reachable(x, sink)) continue;
            int f = free(x, it);
            if (f > 0 && store == null) { store = x; stock = Math.min(f, rem); }
        }
        if (stock > 0) {
            if (act) { if (canLand(l, sink, dockPart)) { int n = move(l, path, store, 0, Math.min(stock, STACKS * it.getDefaultMaxStackSize()), sink, user); coming += n; stock -= n; rem -= n; } }
            else { virtual.merge(store.key + item, stock, Integer::sum); rem -= stock; }
        }
        // finished pieces of its own order
        if (act && l.ready > 0) {
            int want = need - here - coming;
            Site from = sites.get(l.maker);
            if (want <= 0) l.ready = 0;
            else if (from == null) l.ready = 0;
            else if (from.loaded && canLand(l, sink, dockPart)) coming += move(l, path, from, l.crate, Math.min(Math.min(want, l.ready), STACKS * it.getDefaultMaxStackSize()), sink, user);
        }
        rem = Math.max(0, need - here - coming - l.qty - l.ready - (act ? 0 : stock));

        Maker m = depth > DEPTH || (">" + parent + ">").contains(">" + item + ">") ? null : maker(it, sink);
        boolean sold = dockPart != null || Supplies.usable(it) || (c != null && net.indcomplex.defense.industry.DefenseContracts.ours(c) && net.indcomplex.defense.industry.PartsDesk.quote(s, c, it, 1) != null);
        String mode = plan.mode.getOrDefault(item, plan.pick.get(item));
        if (mode == null) {
            mode = viable(it, sink, 0) ? "make" : "buy";
            if (act) plan.pick.put(item, mode);
        }
        if (mode.equals("make") && m == null) mode = "buy";
        if (l.order >= 0) mode = "make";
        long cost = 0;
        String state = "";
        int colour = 0;
        boolean trouble = false;
        if (mode.equals("make") && m != null) {
            if (!m.site.account.isEmpty()) activeAccounts.add(m.site.account);
            if (act && l.order < 0) l.maker = m.site.key;
            int max = it.getDefaultMaxStackSize(), sets = in(rem, m.job.outCount()), lot = Math.min(sets, 640 / Math.max(1, m.job.outCount()));
            int stacks = 0;
            for (Job.Input i : m.job.inputs()) { Item x = i.ingredient().getItems().length == 0 ? Items.AIR : i.ingredient().getItems()[0].getItem(); stacks = Math.max(stacks, i.count() * lot / Math.max(1, x.getDefaultMaxStackSize())); }
            if (act && stacks > STACKS) lot = Math.max(1, lot * STACKS / stacks);
            int plannedSets = act ? lot : sets;
            boolean all = children(m, path, parent.isEmpty() ? item : parent + ">" + item, plannedSets, depth);
            if (act && l.order < 0 && rem > 0 && !l.stopped && l.retry <= now) {
                if (!m.site.crew && m.site.loaded) say(l, "Nobody works at " + m.site.name, "hire", "Hire a crew", m.site);
                else if (all && m.site.loaded && plan.lines.values().stream().filter(x -> x.order >= 0).count() < ORDERS) order(l, path, m, lot);
            }
            Order o = l.order < 0 ? null : om.order(l.order);
            if (act && o != null) material(l, o);
            if (o != null) { state = l.why.isEmpty() ? made(o) : ""; colour = o.state == Order.State.BLOCKED && !o.awaiting() ? 3 : 1; }
            else if (l.stopped) { state = "You cancelled its order."; trouble = true; }
            else if (rem > 0) { state = plan.on ? all ? "Starts in a moment" : "Waits for its parts below" : "Will be made here"; colour = plan.on ? 3 : 0; }
        } else if (rem > 0) {
            int most = dockPart == null ? rem : dockPart.now() - here - coming;
            if (dockPart != null) cost = Math.multiplyExact(YardChain.price(s, c, item), rem);
            else { Supplies.Quote q = sold ? quote(it, rem) : null; if (q != null) cost = q.price(); else { state = "Not for sale: " + Supplies.why(s, it); trouble = true; } }
            if (act && l.retry <= now && !trouble && most > 0) {
                if (dockPart == null) most = Math.min(most, STACKS * it.getDefaultMaxStackSize());
                coming += buy(l, path, it, item, most, sink, dockPart);
            }
            if (state.isEmpty()) {
                state = !plan.on ? "Will be bought" : dockPart != null && plan.dock.isEmpty() ? "Bought when you start building her" : dockPart != null && dockPart.now() <= 0 ? "Bought when stage " + dockPart.stage() + " starts" : "Being bought";
                colour = plan.on ? 3 : 0;
            }
        }
        todo += cost;
        if (need <= here) { state = "All here"; colour = 1; }
        else if (state.isEmpty() || coming > 0 && rem <= 0 && l.order < 0) {
            long first = plan.loads.stream().filter(x -> x.path.equals(path)).mapToLong(x -> x.arrive).min().orElse(0);
            if (coming > 0) { state = coming + " on the way, " + (first <= now ? "arriving" : "here in " + time(first - now)); colour = 1; }
            else if (stock > 0) { state = stock + " lie at " + store.name; colour = plan.on ? 3 : 0; }
            else if (l.ready > 0) { state = l.ready + " finished, waiting to be brought over"; colour = 3; }
        }
        if (act && (coming > 0 || (l.order >= 0 && l.said < now))) { l.why = ""; l.fix = ""; l.label = ""; }
        String fix = "", label = "";
        if (!l.why.isEmpty() && need > here && plan.on && coming == 0) { state = l.why + "."; fix = l.fix; label = l.label; colour = 2; stuck++; }
        else if (trouble && need > here) {
            colour = 2; stuck++;
            if (l.stopped) { fix = "again"; label = "Start it again"; }
            else if (m != null) { fix = "make"; label = "Make it"; }
            else if (!parent.isEmpty()) { String whole = parent.substring(parent.lastIndexOf('>') + 1); fix = "buy|" + whole; label = "Buy the " + Prices.nice(whole); }
        }
        if (need <= 0 && coming == 0 && l.order < 0) { rows.removeIf(q -> q == row); return; }
        boolean choice = m != null && sold;
        if (choice) {
            choiceItems.add(item);
            choiceCount++;
            if (mode.equals("make")) makeChoiceCount++;
            int evalQty = Math.max(1, rem > 0 ? rem : need);
            long bCost = dockPart != null ? Math.multiplyExact(YardChain.price(s, c, item), evalQty) : (quote(it, evalQty) != null ? quote(it, evalQty).price() : 0);
            long mCost = raw(it, evalQty, 0);
            row.putLong("buyCost", bCost);
            row.putLong("makeCost", mCost);
            row.putInt("evalQty", evalQty);
        }
        String tag;
        if (colour == 2) {
            tag = "ACTION";
        } else if (need <= here) {
            tag = "STOCK";
            doneRows++;
        } else if (coming > 0) {
            Load activeLoad = plan.loads.stream().filter(x -> x.path.equals(path)).findFirst().orElse(null);
            if (activeLoad != null && activeLoad.bought) {
                tag = "BUYING";
                buyingRows++;
            } else {
                Site fromSite = activeLoad == null ? null : sites.get(activeLoad.from);
                BlockPos destPos = sink != null ? sink.at : YardChain.at(plan.dock);
                boolean onSite = fromSite != null && (fromSite == sink || (destPos != null && Share.walk(lv, plan.owner, fromSite.at, destPos)));
                tag = onSite ? "ON-SITE" : "SHIPPING";
                shippingRows++;
            }
        } else if (stock > 0 && rem <= 0) {
            Site fromSite = store;
            BlockPos destPos = sink != null ? sink.at : YardChain.at(plan.dock);
            boolean onSite = fromSite != null && (fromSite == sink || (destPos != null && Share.walk(lv, plan.owner, fromSite.at, destPos)));
            tag = !plan.on ? "STOCK" : onSite ? "ON-SITE" : "SHIPPING";
            if (!plan.on) doneRows++; else shippingRows++;
        } else if (mode.equals("make") && m != null) {
            tag = "MAKING";
            makingRows++;
        } else {
            tag = "BUYING";
            buyingRows++;
        }
        row.putString("path", path); row.putString("item", item); row.putInt("depth", depth); row.putInt("need", need); row.putInt("have", Math.min(need, here));
        row.putString("mode", mode); row.putBoolean("choice", choice); row.putLong("cost", cost);
        row.putString("tag", tag);
        Supplies.Quote qShow = dockPart == null && isDeskPart(item) ? quote(it, Math.max(1, rem > 0 ? rem : need)) : null;
        String marketWhere = dockPart != null ? "Ship parts dealer"
                : qShow != null && net.indcomplex.defense.industry.PartsDesk.SHOP_NAME.equals(qShow.shop()) ? "Defense Parts Desk" : "Parts market";
        row.putString("where", mode.equals("make") && m != null ? siteLabel(m.site, item) : stock > 0 && rem <= 0 ? "Own stock" : marketWhere);
        row.putString("state", state); row.putInt("colour", colour); row.putString("fix", fix); row.putString("label", label);
    }

    /** Of what is free in this facility: what lies in chests, not in a crate. */
    private int chestOnly(Site x, Item item) {
        return Math.max(0, free(x, item) - split(x, item)[1]);
    }

    /** The parts of one product. True when enough of each lies where it is made. */
    private boolean children(Maker m, String path, String parents, int sets, int depth) {
        boolean all = true;
        for (Job.Input i : m.job.inputs()) {
            ItemStack[] kinds = i.ingredient().getItems();
            if (kinds.length == 0) continue;
            Item x = kinds[0].getItem();
            String id = Prices.idOf(x);
            int n = i.count() * sets;
            boolean parts = kinds.length == 1 && !OrderManager.jobs(x).isEmpty();
            boolean desk = isDeskPart(id);
            Maker subMaker = parts && !desk ? maker(x, m.site) : null;
            boolean isSiteSupply = subMaker != null && net.indcomplex.machine.Jobs.SITE.contains(subMaker.job.id());
            boolean foldPure = (depth >= 1 || isSiteSupply) && parts && !desk && !"buy".equals(plan.mode.get(id))
                    && subMaker != null && subMaker.site == m.site && sameSiteTree(x, m.site, depth + 1, parents + ">" + id);
            boolean foldRecurse = !foldPure && c != null && !YardChain.ship(c) && parts && !desk && !"buy".equals(plan.mode.get(id))
                    && subMaker != null && subMaker.site == m.site && depth < DEPTH && !(">" + parents + ">").contains(">" + id + ">")
                    && (depth >= 1 || hasDeepSubParts(subMaker));
            if (foldRecurse) {
                if (n > 0) {
                    CompoundTag row = new CompoundTag();
                    row.putString("path", path + ">" + id); row.putString("item", id); row.putInt("depth", depth + 1); row.putInt("need", n); row.putString("mode", "inner");
                    row.putString("tag", "MAKING");
                    row.putString("where", siteLabel(m.site, id)); row.putString("state", "Made in the same order");
                    rows.add(row);
                    makingRows++;
                    int local = Math.min(n, chestOnly(m.site, x));
                    if (!act && local > 0) virtual.merge(m.site.key + id, local, Integer::sum);
                    int remSub = n - local;
                    if (remSub > 0 && !children(subMaker, path + ">" + id, parents + ">" + id, in(remSub, subMaker.job.outCount()), depth + 1)) all = false;
                }
            } else if (parts && !foldPure && (Supplies.usable(x) || desk || (subMaker != null && subMaker.site != m.site))) {
                line(path + ">" + id, parents, id, n, m.site, depth + 1, null);
                Line k = plan.lines.get(path + ">" + id);
                if (k == null || k.got < n) all = false;
            } else {
                todo += raw(x, n, 0);
                if (!parts || n <= 0) continue;
                CompoundTag row = new CompoundTag();   // wafers & same-site sub-parts: made at the same place, as a part of the same order
                row.putString("path", path + ">" + id); row.putString("item", id); row.putInt("depth", depth + 1); row.putInt("need", n); row.putString("mode", "inner");
                row.putString("tag", "MAKING");
                row.putString("where", siteLabel(m.site, id)); row.putString("state", "Made in the same order");
                rows.add(row);
                makingRows++;
            }
        }
        return all;
    }

    /** True when subMaker builds a multi-step sub-assembly (one of its inputs is itself a crafted part, not just a rolled plate or fab supply). */
    private static boolean hasDeepSubParts(Maker subMaker) {
        if (subMaker == null) return false;
        for (Job.Input in : subMaker.job.inputs()) {
            ItemStack[] kinds = in.ingredient().getItems();
            if (kinds.length != 1) continue;
            for (Job j : OrderManager.jobs(kinds[0].getItem())) {
                if (j.kind() != MachineType.Kind.ROLL && !net.indcomplex.machine.Jobs.SITE.contains(j.id())) return true;
            }
        }
        return false;
    }

    /** True when x and all of its craftable sub-parts can be built in-place at site (with plain/unowned buyable inputs), so no separate crate sub-order is needed. */
    private boolean sameSiteTree(Item x, Site site, int depth, String parents) {
        if (depth > DEPTH) return false;
        Maker sub = maker(x, site);
        if (sub == null || sub.site != site) return false;
        for (Job.Input in : sub.job.inputs()) {
            ItemStack[] kinds = in.ingredient().getItems();
            if (kinds.length != 1) continue;
            Item child = kinds[0].getItem();
            String cid = Prices.idOf(child);
            if (OrderManager.jobs(child).isEmpty()) continue;
            if (isDeskPart(cid) || "buy".equals(plan.mode.get(cid)) || (">" + parents + ">").contains(">" + cid + ">")) return false;
            if (!sameSiteTree(child, site, depth + 1, parents + ">" + cid)) return false;
        }
        return true;
    }

    /** What the plain material of n pieces costs, about. */
    private long raw(Item x, int n, int depth) {
        if (n <= 0) return 0;
        Supplies.Quote q = Supplies.usable(x) || depth > 3 ? quote(x, n) : null;
        if (q != null) return q.price();
        var jobs = OrderManager.jobs(x);
        if (jobs.isEmpty() || depth > 3) return 0;
        long sum = 0;
        for (Job.Input i : jobs.get(0).inputs()) if (i.ingredient().getItems().length > 0) sum += raw(i.ingredient().getItems()[0].getItem(), in(n, jobs.get(0).outCount()) * i.count(), depth + 1);
        return sum;
    }
    private Supplies.Quote quote(Item x, int n) {
        return quotes.computeIfAbsent(Prices.idOf(x) + " " + n, k -> {
            Supplies.Quote q = Supplies.quote(p, plan.owner, x, n);
            if (c != null && net.indcomplex.defense.industry.DefenseContracts.ours(c)) {
                Supplies.Quote desk = net.indcomplex.defense.industry.PartsDesk.quote(s, c, x, n);
                if (desk != null && (q == null || desk.price() < q.price())) return desk;
            }
            return q;
        });
    }

    private boolean canLand(Line l, Site sink, YardChain.Part dockPart) {
        if (l.retry > now) return false;
        if (dockPart != null && plan.dock.isEmpty()) { say(l, "Finished pieces wait until you start building the ship", "dock", "Open the shipyard", null); return false; }
        return true;
    }

    /** Own goods go from one facility to where they are needed: carried on the same site, by truck otherwise. */
    private int move(Line l, String path, Site from, long crate, int n, Site sink, String user) {
        if (n <= 0) return 0;
        Item it = Prices.item(l.item);
        BlockPos a = crate != 0 ? BlockPos.of(crate) : from.at, b = sink != null ? sink.at : YardChain.at(plan.dock);
        long fee = 0, time = from == sink ? 20 : CARRY;
        if (from != sink && !Share.walk(lv, plan.owner, a, b)) {
            String x = net.indcomplex.cargo.Places.bayId(a), y = net.indcomplex.cargo.Places.bayId(b);
            var px = net.indcomplex.cargo.Places.get(x); var py = net.indcomplex.cargo.Places.get(y);
            l.retry = now + RETRY;
            if (px == null || py == null || px.landmass() != py.landmass()) { say(l, "Made at " + from.name + ", over water: no truck goes there", "buy", "Buy it instead", null); return 0; }
            long[] way = Cargo.engine(s).carrierPlan(Carrier.HAULIER, x, y, in(n, it.getDefaultMaxStackSize()));
            fee = way[0]; time = 2 * way[1] + way[2];
            if (plan.spent + fee > plan.limit) { say(l, "The truck costs " + Money.fmt(fee) + ", over your limit of " + Money.fmt(plan.limit), "limit", "Raise the limit", null); return 0; }
            l.retry = 0;
        }
        long price = from.account.equals(user) ? 0 : worth(from.account, user, l.item, n);
        String no = fund(user, fee + price);
        if (no != null) { say(l, no, "money", "Move money", null); l.retry = now + RETRY; return 0; }
        List<ItemStack> goods = take(from, it, n, crate);
        int got = sum(goods);
        if (crate != 0) l.ready = got < n ? 0 : l.ready - got;   // somebody took them out of the crate: they are made again
        if (got == 0) return 0;
        if (fee > 0 && Crew.debit(s, user, fee, "Truck for " + got + "x " + Prices.nice(l.item))) { plan.spent += fee; paid(user, fee); }
        if (price > 0) { price = got == n ? price : worth(from.account, user, l.item, got); pay(user, from.account, price, got + "x " + Prices.nice(l.item)); paid(user, price); repay(from.account, price);
            long left = plan.cost.getOrDefault(from.account, 0L) - price;
            if (left > 0) plan.cost.put(from.account, left); else plan.cost.remove(from.account);
        }
        Load x = new Load();
        x.path = path; x.item = l.item; x.from = from.key; x.to = b.asLong(); x.site = sink == null ? "" : sink.key; x.dock = sink == null ? plan.dock : ""; x.arrive = now + time;
        x.goods.addAll(goods);
        plan.loads.add(x);
        l.why = ""; l.fix = ""; l.label = "";
        data.setDirty();
        return got;
    }

    /** Inside the limit and on the account? Else the line says why. */
    private String afford(Line l, String account, long n, String what) {
        String no = null;
        if (plan.spent + n > plan.limit) { no = what + " costs " + Money.fmt(n) + ", over your limit of " + Money.fmt(plan.limit); say(l, no, "limit", "Raise the limit", null); }
        else if ((no = fund(account, n)) != null) say(l, no, "money", "Move money", null);
        if (no != null) l.retry = now + RETRY;
        return no;
    }

    private int buy(Line l, String path, Item it, String item, int n, Site sink, YardChain.Part dockPart) {
        if (dockPart != null && plan.dock.isEmpty()) return 0;
        Supplies.Quote q = dockPart != null ? null : quote(it, n);
        long price = dockPart != null ? Math.multiplyExact(YardChain.price(s, c, item), n) : q == null ? -1 : q.price();
        if (price < 0) { say(l, "Not for sale: " + Supplies.why(s, it), "", "", null); l.retry = now + RETRY; return 0; }
        String account = sink == null ? plan.root : sink.account;
        if (afford(l, account, price, n + "x " + Prices.nice(item)) != null) return 0;
        if (!Crew.debit(s, account, price, "Bought " + n + "x " + Prices.nice(item))) { say(l, "The account cannot pay " + Money.fmt(price) + " now", "money", "Move money", null); l.retry = now + RETRY; return 0; }
        if (q != null && net.indcomplex.defense.industry.PartsDesk.SHOP_NAME.equals(q.shop()) && c != null) {
            net.indcomplex.defense.industry.PartsDesk.consume(s, c, item, n);
        }
        plan.spent += price; paid(account, price);
        Load x = new Load();
        x.path = path; x.item = item; x.bought = true; x.arrive = now + (dockPart != null ? CARRY : lead);
        if (sink == null) x.dock = plan.dock; else { x.site = sink.key; x.to = sink.at.asLong(); }
        x.goods.addAll(Supplies.parcel(it, n, dockPart != null ? "" : q.shop()));
        plan.loads.add(x);
        l.why = ""; l.fix = ""; l.label = "";
        data.setDirty();
        return n;
    }

    /** Sends the order for one lot to the facility. */
    private void order(Line l, String path, Maker m, int sets) {
        BlockPos crate = crate(m.site);
        l.retry = now + RETRY;
        if (crate == null) { say(l, m.site.name + " has no Shipping Crate of yours for the finished pieces", "place", "Open the facility", m.site); return; }
        Order o = om.create(plan.owner, Order.MANUAL, -1, l.item, sets * m.job.outCount());
        if (o == null) { say(l, "Nobody at " + m.site.name + " takes orders", "hire", "Hire a crew", m.site); return; }
        l.retry = 0; l.why = ""; l.fix = ""; l.label = "";
        l.order = o.id; l.qty = o.qty; l.inputs = sets; l.crate = crate.asLong(); l.account = m.site.account; l.maker = m.site.key;
        String under = path + ">";
        plan.lines.forEach((k, x) -> {
            if (!k.startsWith(under) || k.indexOf('>', under.length()) >= 0) return;
            for (Job.Input i : m.job.inputs()) if (i.ingredient().test(new ItemStack(Prices.item(x.item)))) { x.got = Math.max(0, x.got - i.count() * sets); break; }
        });
        data.setDirty();
    }

    /** Buys the plain material an order still lacks, inside the limit. */
    private void material(Line l, Order o) {
        if (o.state != Order.State.BLOCKED || o.paused || o.awaiting() || l.retry > now) return;
        l.retry = now + RETRY;
        PartsNow.Auto cost = PartsNow.cost(p, o);
        Site x = sites.get(l.maker);
        if (cost.paid() <= 0) {
            if (cost.why().startsWith("Your factory crew") || cost.why().toLowerCase(java.util.Locale.ROOT).contains("on the way")) return;
            say(l, o.note.isEmpty() ? cost.why() : o.note, "place", "Open the facility", x);
            return;
        }
        String account = l.account.isEmpty() ? plan.root : l.account;
        if (afford(l, account, cost.paid(), "Material for " + o.qty + "x " + Prices.nice(o.item)) != null) return;
        PartsNow.Auto done = PartsNow.auto(p, o, cost.paid());
        plan.spent += done.paid(); paid(account, done.paid());
        if (done.paid() == 0) say(l, done.why(), "place", "Open the facility", x);
    }

    private String made(Order o) {
        String note = o.note.length() > 90 ? o.note.substring(0, 88) + ".." : o.note;
        return o.paused ? "Order #" + o.id + " is paused" : switch (o.state) {
            case PLANNING -> "Order #" + o.id + " sent";
            case BLOCKED -> o.awaiting() ? "Material is on the way" : "Order #" + o.id + ": " + (note.isEmpty() ? "waits for material" : note);
            default -> "Making " + o.qty + (note.isEmpty() ? "" : ": " + note);
        };
    }

    static String time(long ticks) { return ticks < 1200 ? Math.max(1, ticks / 20) + " s" : (ticks + 1199) / 1200 + " min"; }

    /** A contract that is no ship: its own order makes the product, the chain brings the parts first. */
    private void product() {
        Item it = Prices.item(c.item);
        Line l = plan.lines.get(c.item);
        if (l == null) { l = new Line(); l.item = c.item; if (act) plan.lines.put(c.item, l); }
        used.add(c.item);
        CompoundTag row = new CompoundTag();
        rows.add(row);
        Order o = null;
        for (Order x : om.openOrders()) if (x.contractId == plan.cid && x.owner.equals(plan.owner)) o = x;
        Maker m = maker(it, null);
        if (m != null && !m.site.account.isEmpty()) activeAccounts.add(m.site.account);
        if (act && l.retry <= now && l.said < now) { l.why = ""; l.fix = ""; }
        if (act && o == null && !data.cancelled.contains(plan.cid) && m != null && l.retry <= now && (m.site.crew || !m.site.loaded)) {
            int oKind = c.kind == ContractBoard.EXPORT ? Order.EXPORT : c.kind == ContractBoard.QUICK ? Order.QUICK : Order.BID;
            o = om.create(plan.owner, oKind, c.id, c.item, c.qty);
            if (o == null) { l.retry = now + RETRY; say(l, "Nobody at " + m.site.name + " takes this order", "hire", "Hire a crew", m.site); }
        }
        if (act && m == null) say(l, "None of your facilities has a machine for it", "companies", "Open my facilities", null);
        else if (act && !m.site.crew && m.site.loaded) say(l, "Nobody works at " + m.site.name, "hire", "Hire a crew", m.site);
        if (act && m != null) l.maker = m.site.key;
        boolean all = true;
        int have = o == null ? 0 : Math.min(c.qty, om.found(o)), need = c.qty - have;
        String state = "Will be made here"; int colour = 0;
        if (m != null && !plan.released) all = children(m, c.item, c.item, in(need, m.job.outCount()), 0);
        if (act && o != null && !plan.released) {
            if (!all && !o.paused) om.setPaused(o.id, true);
            if (all) { om.setPaused(o.id, false); plan.released = true; for (Line x : plan.lines.values()) if (x != l) x.got = 0; }
        }
        if (act && o != null && plan.released) material(l, o);
        if (plan.on) {
            if (o == null) { state = have >= c.qty ? "Done" : "Waits for its order"; colour = 3; }
            else if (!plan.released) { state = "Waits for its parts below"; colour = 3; }
            else { state = made(o); colour = o.state == Order.State.BLOCKED && !o.awaiting() ? 3 : 1; }
        } else if (!plan.begun && o != null && !o.paused) {
            state = made(o); colour = o.state == Order.State.BLOCKED && !o.awaiting() ? 3 : 1;
        }
        String fix = "", label = "";
        if (!l.why.isEmpty() && plan.on) { state = l.why + "."; fix = l.fix; label = l.label; colour = 2; stuck++; }
        else if (plan.on && plan.released && m != null && o != null && o.state == Order.State.LOADING && o.note.contains("book shipping")) { fix = "place|" + m.site.account + "|" + m.site.key; label = "Open the facility"; colour = 3; }
        String tag = colour == 2 ? "ACTION" : have >= c.qty ? "STOCK" : "MAKING";
        if (have >= c.qty) doneRows++; else makingRows++;
        row.putString("path", c.item); row.putString("item", c.item); row.putInt("need", c.qty); row.putInt("have", have); row.putString("mode", "make");
        row.putString("tag", tag);
        row.putString("where", m == null ? "No facility" : siteLabel(m.site, c.item)); row.putString("state", state); row.putInt("colour", colour); row.putString("fix", fix); row.putString("label", label);
    }
}
