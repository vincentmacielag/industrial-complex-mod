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
import net.indcomplex.chain.ChainData.Line;
import net.indcomplex.chain.ChainData.Plan;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.shipyard.YardChain;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;
import java.util.function.Consumer;

public final class ChainNet {
    private ChainNet() {}
    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static Consumer<CompoundTag> clientHandler = d -> {};
    public static final String OFF = "Supply chains are switched off on this server.";

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("chain_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 32); b.writeNbt(v.data); }, b -> new Req(b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("chain_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new Snap(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data()));
        });
    }
    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("supplychain").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            for (ContractBoard.Contract k : ContractBoard.get(p.server).contracts) if (refusal(p, k) == null) { open(p, k.id); return 1; }
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(on() ? "You have no contract whose product is built from parts. Sign one first." : OFF), false);
            return 0;
        }));
    }

    public static boolean on() { return Lanes.on("supplychain") && Lanes.on("robots"); }

    static String root(MinecraftServer s, ContractBoard.Contract c) { return ManageData.get(s).contracts.getOrDefault(c.id, "p:" + c.winner); }

    static String refusal(ServerPlayer p, ContractBoard.Contract c) {
        if (!on()) return OFF;
        if (c == null || c.state != ContractBoard.S_AWARDED) return "That contract is not open any more.";
        String acc = root(p.server, c);
        int role = Crew.role(p.server, acc, p.getUUID());
        boolean coOp = acc.startsWith("b:") && role >= BizData.PARTNER;
        if (!p.getUUID().equals(c.winner) && !coOp) return "Only the one who took the contract or a company partner runs its supply chain.";
        if (role < BizData.PARTNER) return "Only an owner or partner of the company runs its supply chain.";
        if (!YardChain.ship(c) && (c.launchOnly || OrderManager.jobs(Prices.item(c.item)).isEmpty())) return "Its product is not built from parts.";
        return null;
    }

    /** Null-safe issuer display name (works for Companies, DefenseContracts, and Shipyard nations). */
    public static String issuerName(ContractBoard.Contract c) {
        if (c == null) return "";
        var co = net.indcomplex.core.Companies.get(c.issuer);
        if (co != null) return co.name();
        if (net.indcomplex.defense.industry.DefenseContracts.ours(c))
            return net.indcomplex.factions.Nation.shortName(net.indcomplex.defense.industry.DefenseContracts.nation(c));
        return c.issuer == null ? "" : c.issuer;
    }

    /** True when this player can open the supply chain screen for this contract. */
    public static boolean canOpen(ServerPlayer p, ContractBoard.Contract c) { return refusal(p, c) == null; }

    /**
     * Automatically starts a contract's supply chain when the contract's company has a hired Manager
     * and Automatic mode is ON, using smart Make-What-You-Can / Buy-What-You-Can't defaults.
     * Never overrides a chain that has already been started or configured by the player.
     */
    public static boolean autoStart(MinecraftServer s, ContractBoard.Contract c) {
        if (s == null || c == null || !on() || c.state != ContractBoard.S_AWARDED || c.winner == null) return false;
        ServerPlayer p = s.getPlayerList().getPlayer(c.winner);
        if (p == null || p instanceof net.neoforged.neoforge.common.util.FakePlayer) return false;
        if (p.getUUID().equals(net.indcomplex.manage.line.OrderLine.noJobsFor)) return false;
        return autoStart(p, c);
    }

    /** Finds an auto-enabled account with a hired Manager that owns this contract (or binds an unbound player-won contract to an owned managed company). */
    private static String managedAccount(ServerPlayer p, ContractBoard.Contract c) {
        MinecraftServer s = p.server;
        ManageData md = ManageData.get(s);
        String explicit = md.contracts.get(c.id);
        if (explicit != null) {
            return md.peek(explicit).auto && net.indcomplex.hq.my.Roster.api.count(s, explicit, net.indcomplex.hq.my.StaffRole.MANAGER) > 0 ? explicit : null;
        }
        String personal = "p:" + c.winner;
        if (md.peek(personal).auto && net.indcomplex.hq.my.Roster.api.count(s, personal, net.indcomplex.hq.my.StaffRole.MANAGER) > 0) return personal;
        String activeBiz = net.indcomplex.business.Business.payerOf(p);
        if (activeBiz != null && !activeBiz.isEmpty()) {
            String acc = "b:" + activeBiz;
            if (Crew.role(s, acc, p.getUUID()) == BizData.OWNER && md.peek(acc).auto
                    && net.indcomplex.hq.my.Roster.api.count(s, acc, net.indcomplex.hq.my.StaffRole.MANAGER) > 0) {
                if (md.contracts.putIfAbsent(c.id, acc) == null) {
                    md.own.add(c.id);
                    md.setDirty();
                }
                return acc;
            }
        }
        for (String acc : List.copyOf(md.accounts.keySet())) {
            if (Crew.role(s, acc, p.getUUID()) == BizData.OWNER && md.peek(acc).auto
                    && net.indcomplex.hq.my.Roster.api.count(s, acc, net.indcomplex.hq.my.StaffRole.MANAGER) > 0) {
                if (md.contracts.putIfAbsent(c.id, acc) == null) {
                    md.own.add(c.id);
                    md.setDirty();
                }
                return acc;
            }
        }
        return null;
    }

    public static boolean autoStart(ServerPlayer p, ContractBoard.Contract c) {
        if (p == null || c == null || !on() || refusal(p, c) != null) return false;
        if (p instanceof net.neoforged.neoforge.common.util.FakePlayer || p.getUUID().equals(net.indcomplex.manage.line.OrderLine.noJobsFor)) return false;
        MinecraftServer s = p.server;
        String acc = managedAccount(p, c);
        boolean ship = YardChain.ship(c);
        OrderManager om = OrderManager.get(s);
        // Even without a hired Manager, if the player has hired factory staff or robots on-site that can build a single-site contract, start it automatically!
        if (acc == null) {
            if (!ship && om.hasHands(p.getUUID()) && om.cannotMake(p.getUUID(), c).isEmpty()) {
                boolean hasOrder = false;
                for (var o : om.orders(p.getUUID())) if (o.contractId == c.id && !o.state.over()) { hasOrder = true; break; }
                if (!hasOrder) {
                    int kind = c.kind == ContractBoard.QUICK ? net.indcomplex.orders.Order.QUICK : net.indcomplex.orders.Order.BID;
                    om.create(p.getUUID(), kind, c.id, c.item, c.qty);
                }
            }
            return false;
        }
        ManageData md = ManageData.get(s);
        ChainData cd = ChainData.get(s);
        if (cd.released.contains(c.id) || cd.cancelled.contains(c.id)) return false;
        Plan existing = cd.plans.get(c.id);
        if (existing != null && existing.begun) return false;
        // Single-company non-ship, non-defense factory contracts run directly inside OrderManager with buyMissing enabled.
        // Shipyard hulls, signed country defense contracts (PartsDesk), and verified multi-company chains (>1 distinct account) auto-start a ChainData plan.
        boolean defense = net.indcomplex.defense.industry.DefenseContracts.ours(c);
        boolean multi = !ship && !defense && ChainRun.isMultiCompany(p, c, acc);
        if (!ship && !defense && !multi) {
            cd.plans.remove(c.id);
            cd.setDirty();
            boolean hasOrder = false;
            for (var o : om.orders(p.getUUID())) if (o.contractId == c.id && !o.state.over()) { hasOrder = true; if (o.paused) om.setPaused(o.id, false); om.setBuyMissing(o.id, true); break; }
            if (!hasOrder) {
                int kind = c.kind == ContractBoard.QUICK ? net.indcomplex.orders.Order.QUICK : net.indcomplex.orders.Order.BID;
                var o = om.create(p.getUUID(), kind, c.id, c.item, c.qty);
                if (o != null) om.setBuyMissing(o.id, true);
            }
            return false;
        }
        Plan x = plan(p, c);
        x.root = acc;
        ChainRun probe = new ChainRun(p, x, false);
        probe.run();
        if (x.limit <= 0) x.limit = Math.min(1_000_000_000L, Math.max(10_000L, round(probe.todo + probe.todo / 5 + 5_000)));
        x.on = true;
        x.begun = true;
        x.wake = 0;
        cd.setDirty();
        String label = ship ? YardChain.name(c) : c.qty + "x " + Prices.nice(c.item);
        md.log(acc, "Manager auto-started supply chain for " + label + " (limit " + Money.fmt(x.limit) + ")");
        if (!(p instanceof net.neoforged.neoforge.common.util.FakePlayer)) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "[Supply Chain] Your Manager started auto-sourcing " + label + " across your companies (limit " + Money.fmt(x.limit) + ")."), false);
        }
        return true;
    }

    /** Called on a company's manager round to auto-start any newly accepted contracts without a plan yet. */
    public static void autoStartPending(ServerPlayer boss, String account) {
        if (boss == null || boss instanceof net.neoforged.neoforge.common.util.FakePlayer || !on()) return;
        if (boss.getUUID().equals(net.indcomplex.manage.line.OrderLine.noJobsFor)) return;
        MinecraftServer s = boss.server;
        ManageData md = ManageData.get(s);
        if (!md.peek(account).auto || net.indcomplex.hq.my.Roster.api.count(s, account, net.indcomplex.hq.my.StaffRole.MANAGER) <= 0) return;
        boolean ownsAccount = Crew.role(s, account, boss.getUUID()) == BizData.OWNER;
        ChainData cd = ChainData.get(s);
        for (ContractBoard.Contract c : ContractBoard.get(s).contracts) {
            if (c.state != ContractBoard.S_AWARDED || !boss.getUUID().equals(c.winner)) continue;
            if (cd.released.contains(c.id) || cd.cancelled.contains(c.id)) continue;
            Plan existing = cd.plans.get(c.id);
            if (existing != null && existing.begun) continue;
            String bound = md.contracts.get(c.id);
            if (bound != null && !bound.equals(account)) continue;
            if (bound == null) {
                if (!ownsAccount) continue;
                if (md.contracts.putIfAbsent(c.id, account) == null) {
                    md.own.add(c.id);
                    md.setDirty();
                }
            }
            if (refusal(boss, c) == null) autoStart(boss, c);
        }
    }

    /** Non-dock supply chain loads currently in transit for this owner (unified with SupplyData.parcels). */
    public static java.util.Map<net.minecraft.world.item.Item, Integer> comingLoads(MinecraftServer s, java.util.UUID owner) {
        java.util.Map<net.minecraft.world.item.Item, Integer> out = new java.util.HashMap<>();
        if (s == null || owner == null) return out;
        for (Plan pl : ChainData.get(s).plans.values()) {
            if (!owner.equals(pl.owner)) continue;
            for (ChainData.Load l : pl.loads) {
                if (!l.dock.isEmpty()) continue;
                net.minecraft.world.item.Item it = Prices.item(l.item);
                int n = l.count();
                if (it != null && it != net.minecraft.world.item.Items.AIR && n > 0) out.merge(it, n, Integer::sum);
            }
        }
        return out;
    }

    /** Latest arrival tick among non-dock supply chain loads matching any item in kinds (0 if none). */
    public static long latestLoadArrival(MinecraftServer s, java.util.UUID owner, java.util.Set<net.minecraft.world.item.Item> kinds) {
        if (s == null || owner == null || kinds == null || kinds.isEmpty()) return 0;
        long arrive = 0;
        for (Plan pl : ChainData.get(s).plans.values()) {
            if (!owner.equals(pl.owner)) continue;
            for (ChainData.Load l : pl.loads) {
                if (!l.dock.isEmpty()) continue;
                net.minecraft.world.item.Item it = Prices.item(l.item);
                if (it != null && kinds.contains(it)) arrive = Math.max(arrive, l.arrive);
            }
        }
        return arrive;
    }

    /** Live inter-company integration summary: for each account, what it is making and which downstream company it feeds. */
    public record FlowInfo(String work, String link) {}

    public static java.util.Map<String, FlowInfo> activeFlow(MinecraftServer s, java.util.UUID owner) {
        java.util.Map<String, FlowInfo> out = new java.util.LinkedHashMap<>();
        if (s == null || owner == null) return out;
        ChainData cd = ChainData.get(s);
        ContractBoard board = ContractBoard.get(s);
        java.util.Map<String, java.util.Set<String>> feeds = new java.util.LinkedHashMap<>();
        java.util.Map<String, java.util.Set<String>> recv = new java.util.LinkedHashMap<>();
        java.util.Map<String, String> work = new java.util.LinkedHashMap<>();
        for (Plan pl : cd.plans.values()) {
            if (!owner.equals(pl.owner) && !(pl.root != null && pl.root.startsWith("b:") && Crew.role(s, pl.root, owner) >= BizData.EMPLOYEE) || !pl.on || pl.over) continue;
            ContractBoard.Contract c = board.find(pl.cid);
            if (c == null || c.state != ContractBoard.S_AWARDED) continue;
            String rootName = ChainRun.nameOf(s, pl.root);
            String target = YardChain.ship(c) ? YardChain.name(c) : c.qty + "x " + Prices.nice(c.item);
            work.putIfAbsent(pl.root, "Fulfilling " + target);
            for (Line l : pl.lines.values()) {
                if (l.account.isEmpty() || l.order < 0) continue;
                String itemLabel = (l.qty > 0 ? l.qty + "x " : "") + Prices.nice(l.item);
                if (!l.account.equals(pl.root)) {
                    feeds.computeIfAbsent(l.account, k -> new java.util.LinkedHashSet<>()).add(rootName);
                    recv.computeIfAbsent(pl.root, k -> new java.util.LinkedHashSet<>()).add(ChainRun.nameOf(s, l.account));
                    work.put(l.account, "Making " + itemLabel + " -> " + rootName);
                } else {
                    work.putIfAbsent(l.account, "Making " + itemLabel);
                }
            }
        }
        java.util.Set<String> all = new java.util.LinkedHashSet<>();
        all.addAll(work.keySet()); all.addAll(feeds.keySet()); all.addAll(recv.keySet());
        for (String acc : all) {
            String w = work.getOrDefault(acc, "");
            String lk = "";
            var f = feeds.get(acc);
            var r = recv.get(acc);
            if (f != null && !f.isEmpty()) lk = "-> " + String.join(", ", f);
            else if (r != null && !r.isEmpty()) lk = "<- " + String.join(", ", r);
            out.put(acc, new FlowInfo(w, lk));
        }
        return out;
    }

    /** Summary of an active chain for My Company overview cards: {cid, title, on, stuck, pct}. */
    public static CompoundTag summary(ServerPlayer p, ContractBoard.Contract c) {
        if (refusal(p, c) != null) return null;
        Plan x = ChainData.get(p.server).plans.get(c.id);
        boolean ship = YardChain.ship(c);
        CompoundTag t = new CompoundTag();
        t.putInt("cid", c.id);
        t.putString("title", (ship ? YardChain.name(c) : c.qty + "x " + Prices.nice(c.item)) + " for " + issuerName(c));
        t.putBoolean("on", x != null && x.on);
        t.putBoolean("begun", x != null && x.begun);
        int stuck = 0;
        if (x != null) for (var e : x.lines.entrySet()) {
            Line l = e.getValue();
            boolean inFlight = x.loads.stream().anyMatch(ld -> ld.path.equals(e.getKey()));
            if ((!l.why.isEmpty() && !inFlight) || l.stopped) stuck++;
        }
        t.putInt("stuck", stuck);
        t.putString("account", root(p.server, c));
        if (ship) t.putInt("pct", YardChain.progressPct(p.server.overworld(), c, p.getUUID()));
        else {
            int pPct = productPct(p.server, c, c.winner != null ? c.winner : p.getUUID(), 0);
            if (pPct > 0) t.putInt("pct", pPct);
        }
        return t;
    }

    private static final java.util.regex.Pattern STEP_PAT = java.util.regex.Pattern.compile("step\\s+(\\d+)\\s+of\\s+(\\d+)");

    private static net.indcomplex.orders.Order activeOrder(MinecraftServer s, java.util.UUID owner, int cid) {
        if (s == null || owner == null || cid < 0) return null;
        for (var o : OrderManager.get(s).openOrders()) if (o.contractId == cid && owner.equals(o.owner)) return o;
        return null;
    }

    /** Computes completion % for a non-ship product order, blending live step X of Y progress so multi-step builds never look stuck at 0%. */
    private static int productPct(MinecraftServer s, ContractBoard.Contract c, java.util.UUID owner, int haveTop) {
        if (c == null || c.qty <= 0) return 100;
        if (haveTop >= c.qty) return 100;
        int base = Math.min(99, (int) Math.round(100.0 * haveTop / c.qty));
        var o = activeOrder(s, owner, c.id);
        if (o != null && o.note != null && !o.note.isEmpty()) {
            var m = STEP_PAT.matcher(o.note);
            if (m.find()) {
                int step = Integer.parseInt(m.group(1));
                int total = Math.max(1, Integer.parseInt(m.group(2)));
                int stepPct = Math.min(99, Math.max(1, (int) Math.round(100.0 * step / total)));
                return Math.max(base, stepPct);
            }
        }
        return base;
    }

    /** The button for a contract's row: empty when there is nothing to show. */
    public static List<Action> button(ServerPlayer p, ContractBoard.Contract c) {
        if (refusal(p, c) != null) return List.of();
        CompoundTag a = new CompoundTag(); a.putInt("cid", c.id);
        return List.of(new Action("chain", "Supply chain", a, false));
    }
    public static Outcome open(ServerPlayer p, int cid) {
        String no = refusal(p, ContractBoard.get(p.server).find(cid));
        if (no != null) return Outcome.no(no);
        CompoundTag t = state(p, cid, "", true);
        t.putBoolean("open", true);
        PacketDistributor.sendToPlayer(p, new Snap(t));
        return Outcome.yes("");
    }

    static Plan plan(ServerPlayer p, ContractBoard.Contract c) {
        ChainData d = ChainData.get(p.server);
        Plan x = d.plans.get(c.id);
        if (x == null) { x = new Plan(); x.cid = c.id; x.owner = c.winner != null ? c.winner : p.getUUID(); x.root = root(p.server, c); d.plans.put(c.id, x); d.setDirty(); }
        return x;
    }
    private static long round(long n) { long k = n < 100_000 ? 1_000 : n < 1_000_000 ? 10_000 : 100_000; return Math.max(1_000, (n + k - 1) / k * k); }

    public static CompoundTag state(ServerPlayer p, int cid, String say, boolean ok) {
        CompoundTag t = new CompoundTag();
        t.putInt("cid", cid); t.putString("say", say); t.putBoolean("ok", ok);
        ContractBoard.Contract c = ContractBoard.get(p.server).find(cid);
        String no = refusal(p, c);
        if (no != null) { t.putString("gone", no); return t; }
        Plan x = plan(p, c);
        ChainRun r = new ChainRun(p, x, false);
        r.run();
        ListTag rows = new ListTag();
        rows.addAll(r.rows.subList(0, Math.min(200, r.rows.size())));
        t.put("rows", rows);
        t.putInt("more", Math.max(0, r.rows.size() - 200));
        boolean ship = YardChain.ship(c);
        t.putString("title", (ship ? YardChain.name(c) : c.qty + "x " + Prices.nice(c.item)) + " for " + issuerName(c));
        t.putString("root", x.root); t.putString("rootName", ChainRun.nameOf(p.server, x.root));
        t.putLong("pay", c.winBid); t.putLong("spent", x.spent); t.putLong("todo", r.todo);
        t.putLong("limit", x.limit > 0 ? x.limit : round(x.spent + r.todo + r.todo / 8));
        var directOrder = ship ? null : activeOrder(p.server, x.owner, c.id);
        boolean directRunning = !x.begun && directOrder != null && !directOrder.paused;
        t.putBoolean("on", x.on || directRunning); t.putBoolean("begun", x.begun || directRunning); t.putInt("stuck", r.stuck);
        t.putString("dock", !ship ? "none" : x.dock.isEmpty() ? "" : YardChain.title(x.dock));
        String stall = ship && !x.dock.isEmpty() ? YardChain.stall(p.server.overworld(), x.dock) : null;
        t.putString("stall", stall == null ? "" : stall);
        // 043 ux: additive progress, breakdown, and quick-dock controls
        int pct;
        if (ship) {
            pct = YardChain.progressPct(p.server.overworld(), c, p.getUUID());
        } else {
            int haveTop = r.rows.isEmpty() ? 0 : r.rows.get(0).getInt("have");
            pct = productPct(p.server, c, x.owner, haveTop);
        }
        t.putInt("pct", pct);
        t.putInt("totalRows", r.rows.size());
        t.putInt("doneRows", r.doneRows);
        t.putInt("makingRows", r.makingRows);
        t.putInt("buyingRows", r.buyingRows);
        t.putInt("shippingRows", r.shippingRows);
        t.putInt("choiceCount", r.choiceCount);
        t.putInt("makeChoiceCount", r.makeChoiceCount);
        t.putLong("rootBal", Crew.balance(p.server, x.root));
        if (ship) {
            String[] free = x.dock.isEmpty() ? YardChain.freeDock(p, x.root, c) : null;
            t.putBoolean("canStartDock", free != null);
            if (free != null) { t.putString("freeDockId", free[0]); t.putString("freeDockName", free[1]); }
            t.putString("dockKey", YardChain.dockPlaceKey(p, x.root, x.dock));
        }
        return t;
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        if (action.equals("open")) {
            Outcome o = open(p, d.getInt("cid"));
            if (!o.ok() && !o.say().isEmpty()) p.displayClientMessage(net.minecraft.network.chat.Component.literal(o.say()), false);
            return;
        }
        Outcome o;
        try { o = action.equals("refresh") ? Outcome.yes("") : press(p, action, d); }
        catch (RuntimeException ex) {
            net.indcomplex.IndComplex.LOG.error("[chain] {} failed", action, ex);
            o = Outcome.no("Something went wrong, nothing was changed.");
        }
        PacketDistributor.sendToPlayer(p, new Snap(state(p, d.getInt("cid"), o.say(), o.ok())));
    }

    static Outcome press(ServerPlayer p, String action, CompoundTag d) {
        MinecraftServer s = p.server;
        ContractBoard.Contract c = ContractBoard.get(s).find(d.getInt("cid"));
        String no = refusal(p, c);
        if (no != null) return Outcome.no(no);
        Plan x = plan(p, c);
        OrderManager om = OrderManager.get(s);
        ChainData.get(s).setDirty();
        switch (action) {
            case "start" -> {
                if (x.on) return Outcome.yes("It is running.");
                ChainData.get(s).released.remove(c.id);
                ChainData.get(s).cancelled.remove(c.id);
                if (x.limit <= 0) x.limit = Math.max(1_000, d.getLong("limit"));
                x.on = true; x.begun = true; x.manual = true; x.wake = 0;
                for (Line l : x.lines.values()) { l.retry = 0; if (l.order >= 0) om.setPaused(l.order, false); }
                return Outcome.yes("Started. At most " + Money.fmt(x.limit) + " are spent. Orders and purchases go out as each line needs them.");
            }
            case "stop" -> {
                boolean wasDirect = !x.begun;
                x.on = false;
                for (Line l : x.lines.values()) if (l.order >= 0) om.setPaused(l.order, true);
                if (!YardChain.ship(c)) {
                    if (wasDirect) {
                        for (var o : om.openOrders()) if (o.contractId == c.id && x.owner.equals(o.owner)) om.setPaused(o.id, true);
                    } else if (!x.released) {
                        for (var o : om.openOrders()) if (o.contractId == c.id) om.setPaused(o.id, false);
                    }
                }
                return Outcome.yes("Stopped. Nothing more is bought, open orders are paused, goods on the way still arrive.");
            }
            case "limit" -> {
                long to = d.getLong("to");
                if (to < 1_000 || to > 1_000_000_000L) return Outcome.no("The limit goes from $1,000 to $1 billion.");
                x.limit = to;
                for (Line l : x.lines.values()) if (l.fix.equals("limit")) l.retry = 0;
                return Outcome.yes("At most " + Money.fmt(to) + " are spent on this contract." + (to < x.spent ? " More than that is spent already, so nothing more is bought." : ""));
            }
            case "mode" -> {
                String item = d.getString("item"), to = d.getString("to");
                if (!to.equals("make") && !to.equals("buy") || Prices.item(item) == null) return Outcome.no("That button does nothing here.");
                x.mode.put(item, to);
                int stopped = 0;
                for (Line l : x.lines.values()) if (l.item.equals(item)) {
                    l.stopped = false; l.retry = 0; l.why = ""; l.fix = "";
                    if (to.equals("buy")) {
                        l.ready = 0;
                        if (l.order >= 0) { int id = l.order; l.order = -1; l.qty = 0; l.inputs = 0; l.account = ""; om.cancel(id); stopped++; }
                    }
                }
                return Outcome.yes(Prices.nice(item) + (to.equals("make") ? " will be made in your own facility." : " will be bought." + (stopped > 0 ? " Its order was stopped, the material stays in the chests." : "")));
            }
            case "again" -> {
                Line l = x.lines.get(d.getString("path"));
                if (l == null) return Outcome.no("That line is gone.");
                l.stopped = false; l.retry = 0;
                return Outcome.yes("It will be ordered again.");
            }
            case "start_dock" -> {
                if (!YardChain.ship(c)) return Outcome.no("This contract is not a shipyard hull.");
                Outcome out = YardChain.startHull(p, x.root, c);
                if (out.ok()) {
                    x.dock = YardChain.dock(p.server.overworld(), c.id);
                    for (Line l : x.lines.values()) if (l.fix.equals("dock")) { l.retry = 0; l.why = ""; l.fix = ""; }
                }
                return out;
            }
            case "all_mode" -> {
                String to = d.getString("to");
                if (!to.equals("make") && !to.equals("buy")) return Outcome.no("That button does nothing here.");
                ChainRun probe = new ChainRun(p, x, false);
                probe.run();
                int changed = 0, stopped = 0;
                for (String item : probe.choiceItems) {
                    x.mode.put(item, to);
                    changed++;
                    for (Line l : x.lines.values()) if (l.item.equals(item)) {
                        l.stopped = false; l.retry = 0; l.why = ""; l.fix = "";
                        if (to.equals("buy")) {
                            l.ready = 0;
                            if (l.order >= 0) { int id = l.order; l.order = -1; l.qty = 0; l.inputs = 0; l.account = ""; om.cancel(id); stopped++; }
                        }
                    }
                }
                if (to.equals("make")) {
                    // also clear any explicit "buy" overrides on sub-items so newly revealed sub-trees make in-house too
                    x.mode.entrySet().removeIf(e -> e.getValue().equals("buy"));
                }
                return Outcome.yes(to.equals("make")
                        ? "Switched all craftable parts (" + changed + ") to in-house manufacturing across your companies."
                        : "Switched " + changed + " craftable part(s) to market buy." + (stopped > 0 ? " Stopped " + stopped + " open order(s)." : ""));
            }
            default -> { return Outcome.no("That button does nothing here."); }
        }
    }
}
