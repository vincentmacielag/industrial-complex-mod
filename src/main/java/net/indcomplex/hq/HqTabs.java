/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizNet;
import net.indcomplex.business.BizOps;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.Slot;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.landsale.Land;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.power.TownPower;
import net.indcomplex.property.Claim;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.shop.ShopServer;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * The headquarters tabs this branch can fill from its own systems. Rows are read from saved data (and entities that are
 * already loaded), so opening a tab loads no chunk. Every action checks the player's rights here or in the system it calls.
 */
final class HqTabs {
    private HqTabs() {}

    static void register() {
        add("companies", Tab.COMPANIES, HqTabs::companies, HqTabs::companyAct);
        add("money", Tab.MONEY, HqTabs::money, (p, a, d) -> Outcome.no("Nothing to do here."));
        add("orders", Tab.ORDERS, HqTabs::orders, HqTabs::orderAct);
        add("production", Tab.PRODUCTION, HqTabs::machines, HqTabs::machineAct);
        Hq.register(new Provider() {
            @Override public String id() { return "robots"; }
            @Override public Tab tab() { return Tab.ROBOTS; }
            @Override public List<Row> rows(ServerPlayer p) { return crew(p); }
            @Override public Outcome act(ServerPlayer p, String action, CompoundTag args) { return crewAct(p, action, args); }
            @Override public boolean ready(ServerPlayer p, String action, CompoundTag args) { return crewReady(p, action, args); }
        });
        add("power", Tab.POWER, HqTabs::power, HqTabs::powerAct);
        add("land", Tab.LAND, HqTabs::land, HqTabs::landAct);
        LaneTabs.register();
    }

    private interface Act { Outcome run(ServerPlayer p, String action, CompoundTag args); }

    private static void add(String id, Tab tab, Function<ServerPlayer, List<Row>> rows, Act act) {
        Hq.register(new Provider() {
            @Override public String id() { return id; }
            @Override public Tab tab() { return tab; }
            @Override public List<Row> rows(ServerPlayer p) { return rows.apply(p); }
            @Override public Outcome act(ServerPlayer p, String action, CompoundTag args) { return act.run(p, action, args); }
        });
    }

    // ------------------------------------------------------------------ helpers
    private static Row row(String key, String title, String detail, String alert, Action... actions) {
        return new Row("", key, title, detail, alert, List.of(actions));
    }
    private static Action act(String id, String label, CompoundTag args) { return new Action(id, label, args, false); }
    private static Action sure(String id, String label, CompoundTag args) { return new Action(id, label, args, true); }
    private static CompoundTag str(String key, String value) { CompoundTag t = new CompoundTag(); t.putString(key, value); return t; }
    private static CompoundTag num(String key, long value) { CompoundTag t = new CompoundTag(); t.putLong(key, value); return t; }
    private static CompoundTag with(CompoundTag t, String key, long value) { CompoundTag c = t.copy(); c.putLong(key, value); return c; }
    /** A sentence from another system, shown as it is: null means it worked. */
    private static Outcome from(String error, String done) { return error == null ? Outcome.yes(done) : Outcome.no(error); }

    // ------------------------------------------------------------------ companies
    private static List<Row> companies(ServerPlayer p) {
        BizData bd = BizData.get(p.server);
        UUID u = p.getUUID();
        List<Row> out = new ArrayList<>();
        String paying = Business.payerOf(p);
        out.add(row("own", "You, " + p.getGameProfile().getName(), "Your own money: " + Money.fmt(Bank.balance(p)) + (paying.isEmpty() ? ". You are paying with it." : "."), "",
                paying.isEmpty() ? new Action[0] : new Action[]{act("payown", "Pay with my own", new CompoundTag())}));
        var flows = net.indcomplex.chain.ChainNet.activeFlow(p.server, u);
        for (BizData.Biz b : bd.biz.values()) {
            int role = b.role(u);
            if (role < 0) continue;
            String acc = "b:" + b.id;
            String who = role >= BizData.OWNER ? "Owner" : role >= BizData.PARTNER ? "Partner" : "Employee";
            var ma = net.indcomplex.manage.ManageData.get(p.server).peek(acc);
            boolean hasMgr = net.indcomplex.hq.my.Roster.api.count(p.server, acc, net.indcomplex.hq.my.StaffRole.MANAGER) > 0;
            long sup = net.indcomplex.hq.my.MyState.suppliesBudget(p, acc);
            var fl = flows.get(acc);
            List<Action> a = new ArrayList<>();
            a.add(act("client:my", "My Company", str("account", acc)));
            if (!b.id.equals(paying)) a.add(act("payas", "Pay with this", str("biz", b.id)));
            if (b.id.equals(bd.memberOf.get(u))) {
                a.add(sure("deposit", "Deposit $1,000", with(str("biz", b.id), "amt", 1000)));
                if (role >= BizData.PARTNER) a.add(sure("withdraw", "Take $1,000", with(str("biz", b.id), "amt", 1000)));
            }
            a.add(act("openbiz", "Bank", new CompoundTag()));
            String ops = (hasMgr ? "Manager + " + Math.max(0, ma.staff.size() - 1) + " staff" : ma.staff.size() + " staff (no Manager)")
                    + " | Auto: " + (ma.auto ? "ON" : "OFF")
                    + (hasMgr ? " | Auto-Buy: " + (sup > 0 ? Money.fmt(sup) + "/d" : "OFF") : "")
                    + (fl != null && !fl.link().isEmpty() ? " | Supply " + fl.link() : "");
            out.add(new Row("", "biz:" + b.id, b.name + " (" + who + " - " + Money.fmt(b.balance) + ")",
                    ops + (fl != null && !fl.work().isEmpty() ? ". " + fl.work() + "." : "")
                    + (b.id.equals(paying) ? " [Active Payer]" : ""), "", a));
        }
        for (String id : bd.invites.getOrDefault(u, List.of())) {
            BizData.Biz b = bd.biz.get(id);
            if (b != null) out.add(row("invite:" + id, b.name, "Invitation to join.", b.name + " invited you to join.",
                    act("accept", "Join", str("biz", id)), act("decline", "Decline", str("biz", id))));
        }
        for (BizData.Draft d : bd.drafts.values()) {
            BizData.Draft.Part part = d.part(u);
            if (part != null && !part.signed) out.add(row("paper:" + d.id, d.name, "Partnership paper.", "A partnership paper for " + d.name + " waits for your signature.",
                    act("papers", "Read the paper", new CompoundTag())));
        }
        return out;
    }

    private static Outcome companyAct(ServerPlayer p, String action, CompoundTag d) {
        BizData bd = BizData.get(p.server);
        UUID u = p.getUUID();
        String id = d.getString("biz");
        BizData.Biz b = bd.biz.get(id);
        switch (action) {
            case "payown" -> { bd.payAs.remove(u); bd.setDirty(); return Outcome.yes("You now pay with your own money."); }
            case "openbiz" -> { BizNet.openBiz(p); return Outcome.yes(""); }
            case "papers" -> { BizNet.openPapers(p); return Outcome.yes(""); }
            case "decline" -> { return from(BizOps.decline(bd, u, id), "Invitation declined."); }
            case "accept" -> { return from(BizOps.accept(bd, u, id, p.getGameProfile().getName(), Bank.day(p.server)), "You joined."); }
            default -> { }
        }
        if (b == null || b.role(u) < 0) return Outcome.no("You are not a member of that company.");
        if (action.equals("payas")) { bd.payAs.put(u, id); bd.setDirty(); return Outcome.yes("You now pay as " + b.name + "."); }
        if (!id.equals(bd.memberOf.get(u))) return Outcome.no("That is not the company you belong to.");
        long amt = d.getLong("amt");
        if (amt <= 0) return Outcome.no("Enter an amount.");
        if (action.equals("deposit")) return from(BizOps.deposit(EconData.get(p.server), bd, u, amt, Bank.day(p.server)), "Paid " + Money.fmt(amt) + " into " + b.name + ".");
        if (action.equals("withdraw")) return from(BizOps.withdraw(EconData.get(p.server), bd, u, amt, Bank.day(p.server)), "Took " + Money.fmt(amt) + " from " + b.name + ".");
        return Outcome.no("That button does nothing any more. Open the tab again.");
    }

    // ------------------------------------------------------------------ money
    private static List<Row> money(ServerPlayer p) {
        List<Row> out = new ArrayList<>();
        BizData bd = BizData.get(p.server);
        out.add(Row.of("bal", "Your own money", Money.fmt(Bank.balance(p))));
        for (BizData.Biz b : bd.biz.values()) if (b.role(p.getUUID()) >= 0) out.add(Row.of("bal:" + b.id, b.name, Money.fmt(b.balance)));
        int i = 0;
        for (String line : EconData.get(p.server).hist.getOrDefault(p.getUUID(), List.of())) out.add(Row.of("h" + i++, "You", line));
        for (BizData.Biz b : bd.biz.values()) {
            if (b.role(p.getUUID()) < 0) continue;
            int n = 0;
            for (String line : b.log) { out.add(Row.of("l" + b.id + n, b.name, line)); if (++n >= 15) break; }
        }
        return out;
    }

    // ------------------------------------------------------------------ orders
    private static List<Row> orders(ServerPlayer p) {
        Set<UUID> owners = new LinkedHashSet<>();
        owners.add(p.getUUID());
        for (BizData.Biz b : BizData.get(p.server).biz.values()) if (b.role(p.getUUID()) >= 0) owners.addAll(b.members.keySet());
        List<Row> out = new ArrayList<>();
        OrderManager om = OrderManager.get(p.server);
        Set<Integer> seenContracts = new LinkedHashSet<>();
        for (UUID owner : owners) {
            if (!Business.canUse(p, owner)) continue;
            for (Order o : om.orders(owner)) {
                if (o.state.over()) continue;
                if (o.contractId >= 0) seenContracts.add(o.contractId);
                CompoundTag id = num("order", o.id);
                String state = o.paused ? "paused" : o.state.name().toLowerCase();
                String alert = o.state == Order.State.BLOCKED && !o.paused ? "Order " + o.id + " waits: " + (o.note.isEmpty() ? "open it at a computer to see why." : o.note) : "";
                List<Action> acts = new ArrayList<>();
                if (o.contractId >= 0) acts.addAll(net.indcomplex.chain.ChainNet.button(p, net.indcomplex.economy.ContractBoard.get(p.server).find(o.contractId)));
                acts.add(o.paused ? act("resume", "Resume", id) : act("pause", "Pause", id));
                acts.add(net.indcomplex.managerbuy.PartsNow.on() ? act("buy", net.indcomplex.managerbuy.PartsNow.label(p, o.id), id) : act(o.buyMissing ? "nobuy" : "buy", o.buyMissing ? "Stop buying parts" : "Buy missing parts", id));
                acts.add(sure("cancel", "Cancel order", id));
                out.add(new Row("", "o" + o.id, "#" + o.id + "  " + o.qty + " x " + Prices.nice(o.item), state + (o.note.isEmpty() ? "" : ": " + o.note), alert, acts));
            }
        }
        // Also list active awarded contracts (shipyards, defense, etc.) that can run via Supply Chain
        for (var c : net.indcomplex.economy.ContractBoard.get(p.server).contracts) {
            if (c.state != net.indcomplex.economy.ContractBoard.S_AWARDED || seenContracts.contains(c.id)) continue;
            if (!net.indcomplex.chain.ChainNet.canOpen(p, c)) continue;
            CompoundTag sum = net.indcomplex.chain.ChainNet.summary(p, c);
            if (sum == null) continue;
            boolean running = sum.getBoolean("on");
            int stuck = sum.getInt("stuck");
            String detail = "Pays " + Money.fmt(c.winBid) + ". Supply chain: " + (stuck > 0 ? stuck + " action needed" : running ? "running across your companies" : "ready to start") + ".";
            out.add(new Row("", "ch" + c.id, "Contract #" + c.id + ": " + sum.getString("title"), detail, stuck > 0 ? stuck + " supply line(s) need attention." : "",
                    net.indcomplex.chain.ChainNet.button(p, c)));
        }
        return out;
    }

    private static Outcome orderAct(ServerPlayer p, String action, CompoundTag d) {
        if (action.equals("chain")) return net.indcomplex.chain.ChainNet.open(p, d.getInt("cid"));
        OrderManager om = OrderManager.get(p.server);
        Order o = om.order((int) d.getLong("order"));
        if (o == null || o.state.over()) return Outcome.no("That order is already finished.");
        if (!Business.canUse(p, o.owner)) return Outcome.no("That order is not yours.");
        switch (action) {
            case "pause" -> { om.setPaused(o.id, true); return Outcome.yes("Order " + o.id + " paused."); }
            case "resume" -> { if (o.contractId >= 0) net.indcomplex.chain.ChainRun.releaseContract(p.server, o.contractId); om.setPaused(o.id, false); return Outcome.yes("Order " + o.id + " running again."); }
            case "buy" -> { String none = o.contractId < 0 ? "" : OrderManager.get(p.server).cannotMake(o.owner, o.item); if (!none.isEmpty()) return Outcome.no(none + ". Nothing was bought."); if (net.indcomplex.managerbuy.PartsNow.on()) { var said = net.indcomplex.managerbuy.PartsNow.press(p, o); return said.ok() ? Outcome.yes(said.text()) : Outcome.no(said.text()); } om.setBuyMissing(o.id, true); return Outcome.yes("Missing parts will be bought."); }
            case "nobuy" -> { om.setBuyMissing(o.id, false); return Outcome.yes("Missing parts will not be bought."); }
            case "cancel" -> { om.cancel(o.id); return Outcome.yes("Order " + o.id + " cancelled."); }
            default -> { return Outcome.no("That button does nothing any more. Open the tab again."); }
        }
    }

    // ------------------------------------------------------------------ production
    private static List<Row> machines(ServerPlayer p) {
        ShopRegistry reg = ShopRegistry.get(p.server);
        List<Row> out = new ArrayList<>();
        for (ShopRegistry.Rec r : reg.mine(p.server, p)) {
            var be = reg.loaded(p.server, r);                    // null when its chunk is not loaded
            if (be == null && !reg.recs.containsKey(r.key())) continue;
            CompoundTag s = be != null ? ShopRegistry.snapshot(be) : r.snap;
            String name = s.getString("type") + " at " + r.pos.getX() + " " + r.pos.getY() + " " + r.pos.getZ();
            String job = s.getString("job");
            String detail = (be == null ? "Far away, last seen: " : "") + (r.paused ? "stopped" : s.getBoolean("run") ? "making " + job : job.isEmpty() ? "no part picked" : "idle, last part " + job)
                    + (r.queue.isEmpty() ? "" : ". " + r.queue.size() + " queued") + ".";
            String problem = be == null ? "" : ShopRegistry.problem(be);
            String alert = !problem.isEmpty() && !r.paused ? name + " waits: " + problem + "."
                    : r.paused && !r.queue.isEmpty() ? name + " is stopped with " + r.queue.size() + " parts queued." : "";
            CompoundTag key = str("key", r.key());
            List<Action> a = new ArrayList<>();
            boolean remote = ShopServer.remoteAllowed(p, r);             // else every remote button would only be refused
            if (!remote) detail += " Needs an operator here: use Automate at the machine.";
            if (!remote || !alert.isEmpty()) {
                CompoundTag at = num("x", r.pos.getX());
                at.putLong("y", r.pos.getY()); at.putLong("z", r.pos.getZ());
                a.add(act("client:shop", "Open Automate", at));
            }
            if (remote) { if (r.paused) a.add(act("resume", "Resume", key)); else a.add(act("stop", "Stop", key)); }
            if (remote && !s.getString("jobId").isEmpty()) {
                CompoundTag q = str("key", r.key());
                q.putString("job", s.getString("jobId"));
                q.putInt("cycles", 10);
                a.add(act("queue", "Queue 10 more", q));
            }
            if (remote && !r.queue.isEmpty()) a.add(sure("qclear", "Clear queue", key));
            out.add(new Row("", r.key(), name, detail, alert, a));
        }
        return out;
    }

    private static Outcome machineAct(ServerPlayer p, String action, CompoundTag d) {
        if (!Set.of("stop", "resume", "queue", "qclear").contains(action)) return Outcome.no("That button does nothing any more. Open the tab again.");
        ShopRegistry reg = ShopRegistry.get(p.server);
        ShopRegistry.Rec r = reg.recs.get(d.getString("key"));
        if (r == null || !ShopRegistry.mayUse(p.server, p, r)) return Outcome.no("That machine is not yours.");
        String say = ShopServer.act(p, action, d);
        boolean ok = say.startsWith("Stopped") || say.startsWith("Queue cleared") || say.startsWith("Queue running") || say.startsWith("Queued");
        return new Outcome(ok, say);
    }

    // ------------------------------------------------------------------ robots and workers
    private static Entity find(ServerPlayer p, UUID id) {
        for (ServerLevel lv : p.server.getAllLevels()) { Entity e = lv.getEntity(id); if (e != null) return e; }
        return null;
    }
    private static CompoundTag cached(ServerPlayer p, String id) {
        var m = ShopRegistry.get(p.server).last.get(p.getUUID());
        return m == null ? null : m.get(id);
    }

    private static List<Row> crew(ServerPlayer p) {
        List<Row> out = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (ServerLevel lv : p.server.getAllLevels()) {
            for (IndustrialNpc n : lv.getEntities(EntityTypeTest.forClass(IndustrialNpc.class), n -> p.getUUID().equals(n.owner()) && !n.isRemoved())) {
                seen.add(n.getUUID().toString());
                CompoundTag id = str("id", n.getUUID().toString());
                out.add(row(n.getUUID().toString(), n.npcName() + ", " + net.indcomplex.chips.FabRole.title(n.role()), (n.isPaused() ? "Paused" : "Working") + ". " + Money.fmt(n.wage()) + " a day.",
                        n.isPaused() ? n.npcName() + " is paused." : "",
                        n.isPaused() ? act("resume", "Back to work", id) : act("pause", "Pause", id), sure("fire", "Let go", id)));
            }
            for (AutomatonEntity b : lv.getEntities(EntityTypeTest.forClass(AutomatonEntity.class), b -> b.mayControl(p) && !b.isRemoved())) {
                CompoundTag id = num("bot", b.getId());
                int bat = Math.round(b.batteryFrac() * 100);
                out.add(row("bot" + b.getId(), b.label(), b.statusText() + "  Battery " + bat + "%.", bat < 15 ? b.label() + " has almost no battery left." : "",
                        act("haul", "Haul", id), act("tend", "Tend", id), act("dock", "Go charge", id), act("stop", "Stop", id)));
            }
        }
        for (var f : net.indcomplex.orders.RobotList.far(p.server, r -> net.indcomplex.business.Business.canUse(p.getUUID(), r.owner))) {   // robotsany
            CompoundTag id = str("uid", "u:" + f.id);
            out.add(row("bot" + f.id, f.name, f.farText(p.server.overworld().getGameTime()) + "  Battery " + f.battery + "%.", "",
                    act("haul", "Haul", id), act("tend", "Tend", id), act("dock", "Go charge", id), act("stop", "Stop", id)));
        }
        var cache = ShopRegistry.get(p.server).last.get(p.getUUID());
        if (cache != null) for (var e : cache.entrySet()) {
            if (seen.contains(e.getKey())) continue;
            CompoundTag c = e.getValue(), id = str("id", e.getKey());
            out.add(row(e.getKey(), c.getString("name") + ", " + net.indcomplex.chips.FabRole.title(c.getString("role")), "Far away near " + c.getInt("px") + " " + c.getInt("pz") + ". A change here is queued.", "",
                    act("pause", "Pause", id), act("resume", "Back to work", id), sure("fire", "Let go", id)));
        }
        return out;
    }

    private static boolean crewReady(ServerPlayer p, String action, CompoundTag d) {
        if (!action.equals("fire") && !action.equals("pause") && !action.equals("resume")) return true;
        if (cached(p, d.getString("id")) == null) return true;
        try { return find(p, UUID.fromString(d.getString("id"))) != null; }
        catch (IllegalArgumentException e) { return true; }
    }

    private static Outcome crewAct(ServerPlayer p, String action, CompoundTag d) {
        if (d.getString("uid").startsWith("u:")) {   // robotsany: not loaded
            if (!Set.of("haul", "tend", "dock", "stop").contains(action)) return Outcome.no("That button does nothing any more. Open the tab again.");
            String say = ShopServer.farRobot(p, d.getString("uid").substring(2), action);
            return new Outcome(!say.startsWith("That robot"), say);
        }
        if (d.contains("bot")) {
            if (!Set.of("haul", "tend", "dock", "stop").contains(action)) return Outcome.no("That button does nothing any more. Open the tab again.");
            CompoundTag t = str("act", action);
            t.putInt("id", (int) d.getLong("bot"));
            String say = ShopServer.act(p, "robot", t);
            return new Outcome(!say.startsWith("That robot"), say);
        }
        if (!Set.of("fire", "pause", "resume").contains(action)) return Outcome.no("That button does nothing any more. Open the tab again.");
        Entity e;
        try { e = find(p, UUID.fromString(d.getString("id"))); }
        catch (IllegalArgumentException x) { return Outcome.no("That worker isn't yours."); }
        if (!(e instanceof IndustrialNpc n) || !p.getUUID().equals(n.owner())) return Outcome.no("That worker isn't yours.");
        if (action.equals("fire")) return Outcome.yes(ShopServer.act(p, "fire", d));
        boolean want = action.equals("pause");
        if (n.isPaused() == want) return Outcome.yes(n.npcName() + (want ? " is already paused." : " is already working."));
        return Outcome.yes(ShopServer.act(p, "pause", d));
    }

    // ------------------------------------------------------------------ power
    private static List<Row> power(ServerPlayer p) {
        List<Row> out = new ArrayList<>();
        for (Tag x : TownPower.snapshot(p).getList("props", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            CompoundTag key = str("key", t.getString("key"));
            boolean on = t.getBoolean("on"), sub = t.getBoolean("sub");
            if (t.getBoolean("own")) {
                out.add(row(t.getString("key"), t.getString("name"), "Power on, own generators. " + Money.fmt(t.getLong("fee")) + " a day" + (sub ? ", ordered." : "."),
                        "", sub ? sure("off", "Cancel power", key) : act("on", "Order power", key)));
                continue;
            }
            int left = Math.max(t.getInt("free"), t.getInt("paid"));
            out.add(row(t.getString("key"), t.getString("name"), (on ? "Power on, " + left + (left == 1 ? " day left" : " days left") : "Power off") + ". "
                            + Money.fmt(t.getLong("fee")) + " a day" + (sub ? ", ordered." : "."),
                    on ? "" : t.getString("name") + " has no town power.",
                    sub ? sure("off", "Cancel power", key) : act("on", "Order power", key)));
        }
        return out;
    }

    private static Outcome powerAct(ServerPlayer p, String action, CompoundTag d) {
        if (!action.equals("on") && !action.equals("off")) return Outcome.no("That button does nothing any more. Open the tab again.");
        String key = d.getString("key");
        for (Tag x : TownPower.snapshot(p).getList("props", Tag.TAG_COMPOUND)) {
            if (!((CompoundTag) x).getString("key").equals(key)) continue;
            TownPower.setSubscribed(p, key, action.equals("on"));
            return Outcome.yes(action.equals("on") ? "Town power ordered." : "Town power cancelled. It runs until the paid day ends.");
        }
        return Outcome.no("That property is not yours.");
    }

    // ------------------------------------------------------------------ land and building sites
    private static List<Row> land(ServerPlayer p) {
        List<Row> out = new ArrayList<>();
        CompoundTag fresh = new CompoundTag();
        fresh.putBoolean("new", true);
        out.add(row("office", "Buy land", "Buy a parcel from the country it lies in.", "", act("client:land", "Open land office", new CompoundTag()),
                act("client:crew", "Build on my land", fresh)));
        Set<Integer> parcels = new java.util.HashSet<>();
        for (Claim c : Land.parcelsOf(p)) {
            parcels.add(c.id);
            out.add(landRow(p, c, "Parcel " + c.id + " at " + (c.x0 + c.x1) / 2 + " " + (c.z0 + c.z1) / 2));
        }
        var data = net.indcomplex.property.PropertyData.get(p.server.overworld());
        for (List<Claim> list : List.of(data.deeds, data.exts))
            for (Claim c : list)
                if (c.isMember(p.getUUID()) && (c.kind == Claim.Kind.DEED ? !parcels.contains(c.id) : "drydock".equals(c.lotKind)))
                    out.add(landRow(p, c, Campus.landName(c)));
        for (net.indcomplex.campus.Order o : Campus.ordersFor(p)) {
            if (!o.open()) continue;
            CompoundTag id = num("order", o.id);
            int done = 0, all = 0;
            for (Slot s : o.slots) if (s.state != Slot.State.SKIPPED) { all++; if (s.state == Slot.State.DONE) done++; }
            boolean review = o.state == net.indcomplex.campus.Order.State.REVIEW;
            String detail = (review ? "Waits for your yes. Price " + Money.fmt(o.total) : o.stage.label + ". " + done + " of " + all + " pieces built. Money left on site " + Money.fmt(o.siteAccount)) + ".";
            boolean mine = Campus.canManage(p, o);
            String alert = review ? "Building order " + o.id + (mine ? " waits for you: open it, look at the price and confirm." : " on your land is not confirmed. Open it or cancel it.")
                    : o.waiting.isEmpty() ? "" : "Building order " + o.id + ": " + o.waiting;
            List<Action> a = new ArrayList<>();
            a.add(act("client:crew", review && mine ? "See price and confirm" : "Open", num("id", o.id)));
            if (mine && o.state == net.indcomplex.campus.Order.State.ACTIVE) a.add(sure("topup", "Send $5,000", with(id, "amt", 5000)));
            a.add(sure("cancel", "Cancel order", id));
            out.add(new Row("", "site" + o.id, "Building order " + o.id, detail, alert, a));
            for (int i = 0; i < o.slots.size(); i++) {
                Slot s = o.slots.get(i);
                if (s.state != Slot.State.WAITING) continue;
                String name = Campus.slotName(s);
                // ground work cannot be left out, so only buildings get the button (the same rule as Campus.skip)
                boolean skippable = mine && (s.kind.equals("building") || s.kind.equals("foundation") || s.kind.equals("block"));
                out.add(row("site" + o.id + "." + i, "  " + name, s.waiting, "Order " + o.id + ", " + name + ": " + s.waiting,
                        skippable ? new Action[]{sure("skip", "Skip and refund", with(id, "slot", i))} : new Action[0]));
            }
        }
        return out;
    }

    private static Row landRow(ServerPlayer p, Claim c, String title) {
        net.indcomplex.campus.Order order = Campus.orderOn(p.server, c.kind, c.id);
        CompoundTag pick = num("claim", c.id);
        pick.putString("pickKind", c.kind.name());
        return row("land" + c.kind.name() + c.id, title, (c.x1 - c.x0 + 1) + " x " + (c.z1 - c.z0 + 1) + " blocks" + (order == null ? "." : ". It has a building order."), "",
                order == null ? act("client:crew", "Builders", pick) : act("client:crew", "Open the order", num("id", order.id)));
    }

    private static Outcome landAct(ServerPlayer p, String action, CompoundTag d) {
        int id = (int) d.getLong("order");
        boolean mine = Campus.ordersFor(p).stream().anyMatch(o -> o.id == id);
        if (!mine) return Outcome.no("That building order is not yours.");
        return switch (action) {
            case "topup" -> d.getLong("amt") > 0 ? Campus.topUp(p, id, d.getLong("amt")) : Outcome.no("Enter an amount.");
            case "skip" -> Campus.skip(p, id, (int) d.getLong("slot"));
            case "cancel" -> Campus.cancel(p, id);
            default -> Outcome.no("That button does nothing any more. Open the tab again.");
        };
    }
}
