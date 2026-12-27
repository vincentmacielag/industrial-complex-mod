/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;

/** "/indc check yard": a warship from order to pay with bought parts, every refusal, giving up, save and load in the middle, and the money table. Flat test world only. */
public final class YardCheck {
    private YardCheck() {}
    private static final String ID = "yard_check", SHIP = "ffg_w";
    private static final DockStaff PAGE = new DockStaff();

    private static CompoundTag tag(Object... kv) {
        CompoundTag t = new CompoundTag();
        for (int i = 0; i < kv.length; i += 2) { if (kv[i + 1] instanceof Integer n) t.putInt((String) kv[i], n); else if (kv[i + 1] instanceof Long n) t.putLong((String) kv[i], n); else t.putString((String) kv[i], (String) kv[i + 1]); }
        return t;
    }
    private static long cash(ServerPlayer p) { return Crew.balance(p.server, "p:" + p.getUUID()); }
    private static void setCash(ServerPlayer p, long n) { EconData.get(p.server).add(p.getUUID(), n - cash(p), "check", Bank.day(p.server)); }
    private static String acc(ServerPlayer p) { return "p:" + p.getUUID(); }
    private static Outcome press(ServerPlayer p, String action, Object... kv) { return PAGE.press(p, acc(p), action, tag(kv)); }
    private static List<Row> rows(ServerPlayer p) { List<Row> l = new ArrayList<>(); PAGE.jobs(p, acc(p), l); PAGE.staff(p, acc(p), l); PAGE.needs(p, acc(p), l); return l; }
    private static boolean has(ServerPlayer p, String action) { return rows(p).stream().anyMatch(r -> r.actions().stream().anyMatch(a -> a.id().equals(action))); }
    /** the price the page shows on "Buy all" */
    private static long buyAll(ServerPlayer p) {
        long before = cash(p);
        for (Row r : rows(p)) for (var a : r.actions()) if (a.id().equals("buyall")) { PAGE.press(p, acc(p), "buyall", a.args()); return before - cash(p); }
        return 0;
    }

    public static void run(Checks.Report r) {
        money(r);
        if (net.indcomplex.map.NationMap.mapMode) { r.check("the building part runs in the flat test world only", true); r.done(); return; }
        ServerLevel lv = r.server.overworld();
        ServerPlayer p = FakePlayerFactory.getMinecraft(lv);
        BlockPos sp = lv.getSharedSpawnPos();
        DockDef d = new DockDef(ID, ID, "valemont", "Check Yard", "medium", sp.getX() + 400, sp.getZ() + 400, Direction.SOUTH, false, 1);
        DockDef.list();
        DockDef.ALL.put(ID, d);
        int[] b = d.bounds();
        for (int x = b[0] >> 4; x <= b[2] >> 4; x++) for (int z = b[1] >> 4; z <= b[3] >> 4; z++) lv.setChunkForced(x, z, true);
        DockData data = DockData.get(lv);
        DockData.State st = new DockData.State(); st.built = true; st.owner = p.getUUID().toString(); st.phase = DockData.DRY;
        data.docks.put(ID, st);
        long had = cash(p);
        Integer rep = EconData.get(r.server).rep.get(p.getUUID());
        Welders.checkOwner = p;
        Runnable clean = () -> {
            Welders.checkOwner = null; YardHook.fleet = null;
            DockData.get(lv).docks.remove(ID); DockData.get(lv).debts.remove(p.getUUID().toString()); DockDef.ALL.remove(ID);
            ContractBoard.get(r.server).contracts.removeIf(c -> YardDeals.ours(c) && p.getUUID().equals(c.winner));
            setCash(p, had); if (rep == null) EconData.get(r.server).rep.remove(p.getUUID()); else EconData.get(r.server).rep.put(p.getUUID(), rep);
            for (int x = b[0] >> 4; x <= b[2] >> 4; x++) for (int z = b[1] >> 4; z <= b[3] >> 4; z++) lv.setChunkForced(x, z, false);
        };
        r.after(100, () -> {
            try { first(r, lv, p, d); } catch (RuntimeException e) { clean.run(); throw e; }
        });
        r.after(200, () -> {
            try { if (DockData.get(lv).docks.containsKey(ID)) build(r, lv, p, d); } finally { clean.run(); }
        });
        r.after(220, r::done);
    }

    private static void money(Checks.Report r) {
        for (YardMoney.Line l : YardMoney.table(r.server)) {
            net.indcomplex.IndComplex.LOG.info("YARDMONEY {}", l.text());
            r.check(l.ship() + ", " + YardMoney.LEVELS[l.level()] + ": within 5 points of " + YardMoney.GOAL[l.level()] + "%", Math.abs(l.pct() - YardMoney.GOAL[l.level()]) <= 5, l.text());
        }
        long day = Bank.now(r.server) / ContractBoard.DAY;
        for (String s : NavalParts.ITEMS.keySet()) {
            String id = "indcomplex:" + s;
            var j = Jobs.producing(ShipParts.item(id)).orElse(null);
            double top = 0; for (long k = day; k < day + 60; k++) top = Math.max(top, Prices.topAny(id, k));
            double cost = j == null ? 0 : YardMoney.made(id, java.util.Set.of(s), 0);
            net.indcomplex.IndComplex.LOG.info("YARDPART {} list {} inputs {} best buyer {} dock price {}", s, Math.round(Prices.base(id)), Math.round(cost), Math.round(top), YardDeals.partPrice(r.server, SHIP, id));
            if (j != null) { StringBuilder in = new StringBuilder(); for (var i : j.inputs()) { var st = i.ingredient().getItems(); if (st.length > 0) { String k = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st[0].getItem()).toString(); in.append(i.count()).append(" x ").append(k.substring(k.indexOf(':') + 1)).append(" at ").append(Math.round(Prices.base(k))).append(", "); } } net.indcomplex.IndComplex.LOG.info("YARDIN {}: {}", s, in); }
            r.check(s + ": has a job and a buyer, and never sells for what it costs to buy", j != null && top > 0 && top < Prices.base(id) && top < YardDeals.partPrice(r.server, SHIP, id), top);
            r.check(s + ": making it costs less than buying it, and selling it brings no more than 1.5 times the materials", cost > 0 && cost < Prices.base(id) && top < cost * 1.5, cost + " of " + Prices.base(id));
        }
        for (Warships.Ship w : Warships.ALL.values()) {
            boolean ok = true; String bad = "";
            for (var g : ShipTypes.get(w.id()).stages()) for (String id : g.need().keySet()) if (YardDeals.partPrice(r.server, w.id(), id) <= 0) { ok = false; bad += id + " "; }
            r.check(w.id() + ": every part can be bought into the dock", ok, bad);
        }
    }

    private static void first(Checks.Report r, ServerLevel lv, ServerPlayer p, DockDef d) {
        YardHook.Fleet prevFleet = YardHook.fleet;
        YardHook.fleet = null;
        try {
            firstBody(r, lv, p, d);
        } finally {
            YardHook.fleet = prevFleet;
        }
    }

    private static void firstBody(Checks.Report r, ServerLevel lv, ServerPlayer p, DockDef d) {
        var s = r.server; DockData.State st = DockData.get(lv).st(ID);
        setCash(p, 30_000_000);
        r.check("no order: the keel is refused", String.valueOf(DockOps.start(lv, d, st, SHIP, p)).contains("ordered") && st.ship.isEmpty());
        List<YardDeals.Offer> of = YardDeals.offers(s, acc(p));
        r.check("countries order both ships", of.stream().anyMatch(o -> o.ship().id().equals("ffg_w")) && of.stream().anyMatch(o -> o.ship().id().equals("ddg_w")), of.size());
        r.check("Valemont pays half more", of.stream().anyMatch(o -> o.nation().equals("valemont") && o.pay() == 13_500_000L));
        r.check("the page offers the order", has(p, "sign"));
        r.check("the big ship is refused at a medium dock", !press(p, "sign", "ship", "ddg_w", "nation", "valemont").ok());
        var old = Hooks.standing;
        Hooks.Standing low = (Hooks.Standing) java.lang.reflect.Proxy.newProxyInstance(Hooks.Standing.class.getClassLoader(), new Class<?>[]{Hooks.Standing.class}, (o, m, a) -> m.getReturnType() == int.class ? -4 : m.invoke(old, a));
        Hooks.standing = low;
        Outcome no = press(p, "sign", "ship", SHIP, "nation", "valemont");
        r.check("bad standing: refused with the true number", !no.ok() && no.say().contains("-4") && ContractBoard.get(s).contracts.stream().noneMatch(YardDeals::ours), no.say());
        Hooks.standing = old;
        // signing, giving up
        long c0 = cash(p);
        Outcome yes = press(p, "sign", "ship", SHIP, "nation", "valemont");
        ContractBoard.Contract c = YardDeals.open(s, acc(p)).stream().findFirst().orElse(null);
        r.check("signed: 10% paid at once", yes.ok() && c != null && cash(p) - c0 == 1_350_000 && c.advanced == 1_350_000, yes.say());
        if (c == null) return;
        r.check("one dock, one order", !press(p, "sign", "ship", SHIP, "nation", "verdant").ok() && cash(p) - c0 == 1_350_000);
        r.check("no gantry crane: the keel is refused", String.valueOf(DockOps.start(lv, d, st, SHIP, p)).contains("Gantry"));
        r.check("the page sells the missing machines", has(p, "gear"));
        EconData.get(s).rep.put(p.getUUID(), 20);
        r.check("giving up pays the advance back and costs reputation", press(p, "giveup", "cid", c.id).ok() && cash(p) == c0 && EconData.get(s).rep(p.getUUID()) == 14 && YardDeals.owed(s, p.getUUID()) == 0, cash(p) - c0);
        r.check("a second press changes nothing", !press(p, "giveup", "cid", c.id).ok() && cash(p) == c0);
        // giving up with empty pockets leaves a debt, no gift
        ContractBoard.get(s).contracts.removeIf(YardDeals::ours);
        press(p, "sign", "ship", SHIP, "nation", "valemont");
        c = YardDeals.open(s, acc(p)).get(0);
        setCash(p, 350_000); c.deliverBy = 0;
        Contracts.tick(s);
        r.check("too late with little money: the rest stays a debt", c.state == ContractBoard.S_FAILED && cash(p) == 0 && YardDeals.owed(s, p.getUUID()) == 1_000_000, cash(p) + " " + YardDeals.owed(s, p.getUUID()));
        DockData back = DockData.load(DockData.get(lv).save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        r.check("the debt survives a save", back.debts.getOrDefault(p.getUUID().toString(), 0L) == 1_000_000);
        ContractBoard.get(s).contracts.removeIf(YardDeals::ours);
        r.check("with a debt nothing new is signed", !press(p, "sign", "ship", SHIP, "nation", "valemont").ok());
        setCash(p, 40_000_000);
        r.check("the page offers a button to pay the debt", has(p, "paydebt"));
        r.check("the debt is paid once via the page", press(p, "paydebt").ok() && cash(p) == 39_000_000 && YardDeals.owed(s, p.getUUID()) == 0 && YardDeals.payDebt(s, p.getUUID(), Long.MAX_VALUE) == 0);
        // gear purchase and small-dock check
        long beforeGear = cash(p);
        r.check("buying yard gear debits once and gives the machine", press(p, "gear", "dock", ID, "gear", "section_welding_line").ok() && beforeGear - cash(p) == MachineType.SECTION_LINE.price && DockOps.count(p, ShipParts.item("indcomplex:section_welding_line")) == 1);
        p.getInventory().clearContent(); setCash(p, 39_000_000);
        String smallId = ID + "_small";
        DockDef.ALL.put(smallId, new DockDef(smallId, smallId, "valemont", "Small Check", "small", d.x + 250, d.z, Direction.SOUTH, false, 1));
        DockData.State smallSt = new DockData.State(); smallSt.built = true; smallSt.owner = p.getUUID().toString();
        DockData.get(lv).docks.put(smallId, smallSt);
        List<Row> smallNeeds = new ArrayList<>(); PAGE.needs(p, acc(p), smallNeeds);
        r.check("small dock is never offered warship machines", smallNeeds.stream().noneMatch(row -> row.key().startsWith(smallId) && row.actions().stream().anyMatch(a -> a.id().equals("gear"))));
        DockData.get(lv).docks.remove(smallId); DockDef.ALL.remove(smallId);
        // company-owned dock: partner cannot sign, advances & refunds stay on the company account
        var bd = net.indcomplex.business.BizData.get(s);
        String bizId = "yard_check_biz";
        var firm = new net.indcomplex.business.BizData.Biz();
        firm.id = bizId; firm.name = "Yard Check Co"; firm.balance = firm.startTotal = 2_000_000;
        var partner = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("yardpartner".getBytes()), "yardpartner"));
        firm.members.put(p.getUUID(), net.indcomplex.business.BizData.OWNER);
        firm.members.put(partner.getUUID(), net.indcomplex.business.BizData.PARTNER);
        bd.biz.put(bizId, firm);
        var bizClaim = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, net.indcomplex.property.PropertyData.get(lv).nextDeed++);
        bizClaim.lotKind = "drydock"; bizClaim.key = ID; bizClaim.owner = p.getUUID(); bizClaim.biz = bizId;
        net.indcomplex.property.PropertyData.get(lv).exts.add(bizClaim);
        try {
            String bAcc = "b:" + bizId;
            r.check("partner cannot sign a company warship contract", !PAGE.press(partner, bAcc, "sign", tag("ship", SHIP, "nation", "valemont")).ok() && firm.balance == 2_000_000);
            long pBefore = cash(p);
            Outcome bSign = PAGE.press(p, bAcc, "sign", tag("ship", SHIP, "nation", "valemont"));
            ContractBoard.Contract bc = YardDeals.open(s, bAcc).stream().findFirst().orElse(null);
            r.check("company dock: advance goes to company, not personal", bSign.ok() && bc != null && firm.balance == 3_350_000 && cash(p) == pBefore, firm.balance);
            if (bc != null) {
                Outcome bGive = PAGE.press(p, bAcc, "giveup", tag("cid", bc.id));
                YardDeals.failed(s, bc);   // second call must be a no-op
                r.check("company dock: giving up takes advance back from company with no debt", bGive.ok() && firm.balance == 2_000_000 && cash(p) == pBefore && YardDeals.owed(s, p.getUUID()) == 0, firm.balance);
            }
        } finally {
            net.indcomplex.property.PropertyData.get(lv).exts.remove(bizClaim);
            bd.biz.remove(bizId);
            ContractBoard.get(s).contracts.removeIf(YardDeals::ours);
        }
        // the yard's machines
        int y = net.indcomplex.core.ChunkGate.sea(lv) + 30, k = 0;
        for (MachineType t : Warships.GEAR) DevCommands.place(lv, new BlockPos(d.at(-40 - 16 * k++, d.hw + 4, y)), Direction.SOUTH, t);
        // sales yard of the country
        r.check("without the ship class nothing is sold whole and nothing can be kept", YardDeals.sold("valemont").isEmpty() && YardDeals.buy(lv, d, p, SHIP) != null && cash(p) == 39_000_000);
        boolean[] room = {false}; int[] out = {0};
        YardHook.fleet = new YardHook.Fleet() {
            @Override public boolean exists(String id) { return true; }
            @Override public boolean deliver(ServerLevel l, BlockPos at, float yaw, String id, java.util.UUID owner) { if (room[0]) out[0]++; return room[0]; }
        };
        r.check("each country sells only its own types", YardDeals.sold("valemont").size() >= 3 && YardDeals.sold("valemont").stream().allMatch(w -> w.maker().equals("valemont"))
                && YardDeals.sold("verdant").stream().allMatch(w -> w.maker().equals("verdant")) && YardDeals.sold("brinehold").isEmpty());
        lv.getChunk(d.at(14 + ShipTypes.get(SHIP).len() / 2, 0, 0));
        String full = YardDeals.buy(lv, d, p, SHIP);
        r.check("no room for the ship: the money comes back", full != null && cash(p) == 39_000_000, full);
        room[0] = true;
        String got = YardDeals.buy(lv, d, p, SHIP);
        r.check("Valemont's yard sells a Warden for 9.0 M", got == null && out[0] == 1 && cash(p) == 30_000_000, got + " " + cash(p));
        lv.getChunk(d.at(14 + ShipTypes.get("ddg_w").len() / 2, 0, 0));
        String gotDdg = YardDeals.buy(lv, d, p, "ddg_w");
        r.check("Valemont's yard sells an Alessandri for 14.0 M", gotDdg == null && out[0] == 2 && cash(p) == 16_000_000, gotDdg + " " + cash(p));
        Hooks.standing = low;
        r.check("bad standing: no sale", String.valueOf(YardDeals.buy(lv, d, p, SHIP)).contains("-4") && cash(p) == 16_000_000);
        Hooks.standing = old; setCash(p, 100);
        r.check("no money: no sale", YardDeals.buy(lv, d, p, SHIP) != null && cash(p) == 100 && out[0] == 2);
        YardHook.fleet = null;
    }

    private static void build(Checks.Report r, ServerLevel lv, ServerPlayer p, DockDef d) {
        var s = r.server; DockData data = DockData.get(lv); DockData.State st = data.st(ID);
        r.check("the three machines count for this dock", YardDeals.gear(lv, d).size() == 3, YardDeals.gear(lv, d));
        setCash(p, 20_000_000);
        long start = cash(p), spent = 0;
        press(p, "sign", "ship", SHIP, "nation", "valemont");
        ContractBoard.Contract c = YardDeals.open(s, acc(p)).get(0);
        r.check("the page starts her", has(p, "build") && press(p, "build", "dock", ID, "cid", c.id).ok() && st.deal == c.id && st.ship.equals(SHIP));
        r.check("the same order starts no second hull", !press(p, "build", "dock", ID, "cid", c.id).ok());
        for (int i = 0; i < 6; i++) { press(p, "welder", "dock", ID); spent += DockOps.HIRE; }
        long parts = 0; int cid = c.id;
        for (int stage = 0; stage < ShipTypes.STAGES; stage++) {
            Warships.Trade t = Warships.trade(stage);
            parts += buyAll(p);
            if (st.crew.getOrDefault(t.id, 0) == 0) {
                DockOps.progress(lv, d, data, st);
                if (st.work != 0) r.check("stage " + (stage + 1) + " waits for its trade", false, st.work);
                press(p, "tradehire", "dock", ID, "trade", t.id); press(p, "tradehire", "dock", ID, "trade", t.id); spent += 2 * Warships.TRADE_HIRE;
            }
            int n = 0;
            // the flat world is too low for a basin: the hull blocks count as set, all the rest is the real thing
            int cells = ShipModel.cells(ShipTypes.get(SHIP), stage, st.shape).size();
            while (st.stage == stage && n++ < 4000) { st.placed = cells; DockOps.progress(lv, d, data, st); }
            long due = Math.round(c.winBid * Warships.STEPS[stage + 1]);
            r.check("stage " + (stage + 1) + " done in " + n + " s and paid", st.stage == stage + 1 && c.advanced == due && cash(p) == start + due - parts - spent, st.stage + " paid " + c.advanced + " cash " + (cash(p) - start));
            if (st.stage != stage + 1) return;
            if (stage == 1) {
                // restart in the middle: both files written and read again
                buyAll(p); parts = start + due - spent - cash(p);
                DockData nd = DockData.load(data.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
                CompoundTag bt = ContractBoard.get(s).save(new CompoundTag(), s.registryAccess());
                ContractBoard nb = ContractBoard.load(bt, s.registryAccess());
                DockData.State ns = nd.docks.get(ID); ContractBoard.Contract nc = nb.find(cid);
                r.check("save and load: hull, crew, parts, order and what was paid stay", ns.deal == cid && ns.stage == 2 && ns.crew.equals(st.crew) && ns.paid.equals(st.paid) && ns.delivered.equals(st.delivered)
                        && nc != null && nc.advanced == c.advanced && nc.launchOnly && nc.winBid == c.winBid);
                data.docks.put(ID, ns); st = ns;
                var list = ContractBoard.get(s).contracts; list.set(list.indexOf(c), nc); c = nc;
                r.check("no step is paid twice after it", YardDeals.pay(s, c, Warships.STEPS[2], "") == 0);
            }
        }
        r.check("she is not kept without the class", DockOps.launch(lv, d, st, "keep") != null);
        r.check("the page hands her over", has(p, "launch") && press(p, "launch", "dock", ID).ok());
        r.check("while she leaves nothing is given up", !press(p, "giveup", "cid", cid).ok());
        int n = 0;
        while (!st.ship.isEmpty() && n++ < 3000) DockOps.phaseTick(lv, d, data, st);
        long end = cash(p) - start;
        r.check("handed over: paid in full, once", c.state == ContractBoard.S_DONE && c.advanced == c.winBid && end == c.winBid - parts - spent && st.ship.isEmpty() && st.deal == 0, end + " after " + n);
        net.indcomplex.IndComplex.LOG.info("YARDBUILD {} pay {} parts {} hiring {} kept {}", SHIP, c.winBid, parts, spent, end);
        for (int i = 0; i < 100; i++) DockOps.phaseTick(lv, d, data, st);
        r.check("nothing more is paid later", cash(p) - start == end && !YardDeals.handOver(lv, d, st));
        r.check("the same country waits a day", YardDeals.offers(s, acc(p)).stream().noneMatch(o -> o.nation().equals("valemont") && o.ship().id().equals(SHIP)));
        // scrapping: every part bought comes back, the order stays open
        st.phase = DockData.DRY;
        press(p, "sign", "ship", SHIP, "nation", YardDeals.offers(s, acc(p)).stream().filter(o -> o.ship().id().equals(SHIP)).findFirst().map(YardDeals.Offer::nation).orElse("verdant"));
        var c2 = YardDeals.open(s, acc(p)).stream().findFirst().orElse(null);
        r.check("a second order at the plain price", c2 != null && c2.winBid == 9_000_000L);
        if (c2 == null) return;
        press(p, "build", "dock", ID, "cid", c2.id); buyAll(p);
        int want = ShipTypes.get(SHIP).stages().get(0).need().get(ShipTypes.BLOCK);
        DockOps.cancel(lv, d, st, p);
        int bag = DockOps.count(p, ShipParts.item(ShipTypes.BLOCK)) + st.back.values().stream().mapToInt(m -> m.getOrDefault(ShipTypes.BLOCK, 0)).sum();
        r.check("scrapped: the bought parts come back, the order stays", bag == want && st.ship.isEmpty() && c2.state == ContractBoard.S_AWARDED && !YardDeals.taken(lv, c2.id), bag);
        p.getInventory().clearContent();
        // building a warship for yourself (keep) through YardHook, and signing Alessandri on a large dock
        int[] kept = {0};
        YardHook.fleet = new YardHook.Fleet() {
            @Override public boolean exists(String id) { return true; }
            @Override public boolean deliver(ServerLevel l, BlockPos at, float yaw, String id, java.util.UUID owner) { if (p.getUUID().equals(owner) && SHIP.equals(id)) kept[0]++; return true; }
        };
        ContractBoard.get(s).contracts.removeIf(YardDeals::ours);
        st.phase = DockData.DRY;
        String ownStart = DockOps.start(lv, d, st, SHIP, p);
        st.stage = ShipTypes.STAGES;
        String ownLaunch = DockOps.launch(lv, d, st, "keep");
        int kn = 0; while (!st.ship.isEmpty() && kn++ < 3000) DockOps.phaseTick(lv, d, data, st);
        r.check("building a warship for yourself launches through YardHook", ownStart == null && ownLaunch == null && kept[0] == 1 && st.ship.isEmpty(), ownStart + " / " + ownLaunch + " / " + kept[0]);
        YardHook.fleet = null;
        String largeId = ID + "_large";
        DockDef.ALL.put(largeId, new DockDef(largeId, largeId, "valemont", "Large Check", "large", d.x + 400, d.z, Direction.SOUTH, false, 1));
        DockData.State lst = new DockData.State(); lst.built = true; lst.owner = p.getUUID().toString(); lst.phase = DockData.DRY;
        data.docks.put(largeId, lst);
        r.check("Alessandri fits and signs on a large dock", press(p, "sign", "ship", "ddg_w", "nation", "valemont").ok());
        data.docks.remove(largeId); DockDef.ALL.remove(largeId);
        for (var row : rows(p)) if (row.title().length() > 90 || row.detail().length() > 220) r.check("page text fits", false, row.title() + " / " + row.detail());
    }
}
