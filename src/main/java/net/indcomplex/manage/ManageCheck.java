/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage;

import net.indcomplex.arms.Runs;
import net.indcomplex.automation.Automation;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.cargo.Cargo;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.CargoEngine;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.datacenter.DcBlock;
import net.indcomplex.datacenter.DcData;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.haul.HaulData;
import net.indcomplex.hq.my.Line;
import net.indcomplex.hq.my.Lines;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.indcomplex.mining.OreData;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.shipyard.ShipTypes;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.staff.SpaceShares;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.UUID;

final class ManageCheck {
    private ManageCheck() {}

    private static final UUID ID = UUID.nameUUIDFromBytes("indc-manage-check".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final String ACC = "p:" + ID;
    private static final int CONTRACT = 2_000_000_000;
    private static final long FUNDS = 50_000_000L;

    private static final class Made {
        AutomatonEntity robot;
        ContractBoard.Contract contract;
        Claim claim;
        final BlockPos rack = new BlockPos(1_000_000, 200, 1_000_000), console = rack.east();
        String plot, dock;
        boolean dockWasThere;
    }

    static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        if (!Crew.on()) { r.check("manage: switched off, nothing to check", true); r.done(); return; }
        Made m = new Made();
        FakePlayer p = FakePlayerFactory.get(s.overworld(), new com.mojang.authlib.GameProfile(ID, "IndcCheckManage"));
        clean(s, m);
        try {
            EconData.get(s).add(ID, FUNDS, "check", Bank.day(s));
            ManageData.get(s).of(ACC).limit = 0;
            office(r, s, p);
            shop(r, s, p, m);
            cargo(r, s, p);
            haul(r, s, p);
            courier(r, s, p);
            mines(r, s, p, m);
            data(r, s, p, m);
            shipyard(r, s, p, m);
            space(r, s);
        } catch (Exception e) {
            net.indcomplex.IndComplex.LOG.error("CHECK manage", e);
            r.check("manage: no error", false, e);
        } finally {
            clean(s, m);
        }
        r.done();
    }

    private static long bal(MinecraftServer s) { return Crew.balance(s, ACC); }

    private static StaffLine line(String id) {
        Line l = Lines.get(id);
        return l instanceof StaffLine x && x.on() ? x : null;
    }

    private static void office(Checks.Report r, MinecraftServer s, FakePlayer p) {
        long before = bal(s), wages = 0;
        boolean all = true;
        for (StaffRole role : StaffRole.values()) { all &= Roster.api.hire(p, ACC, role) == null; wages += role.wage; }
        r.check("office: every job can be hired and the first day is paid once", all && before - bal(s) == wages);
        long now = bal(s);
        Crew.wages(s, ACC);
        r.check("office: no second wage on the same day", bal(s) == now);
        for (ManageData.Hire h : ManageData.get(s).of(ACC).staff) h.lastDay--;
        Crew.wages(s, ACC);
        Crew.wages(s, ACC);
        r.check("office: the next day's wages are taken once", now - bal(s) == wages);
        ManageData.Run run = new ManageData.Run();
        run.kind = "haul"; run.key = ID.toString(); run.pay = 1000; run.deposit = 100; run.left = 500;
        ManageData.get(s).of(ACC).runs.add(run);
        var crew = new java.util.ArrayList<>(ManageData.get(s).of(ACC).staff);
        ManageData.get(s).of(ACC).staff.removeIf(h -> h.role.equals(StaffRole.MANAGER.name()));
        long held = bal(s);
        ManageModule.step(s, ACC);
        ManageData.get(s).of(ACC).staff.clear();
        ManageData.get(s).of(ACC).staff.addAll(crew);
        r.check("owner offline: no job moves and no money moves", bal(s) == held && run.left == 500 && Roster.api.boss(s, ACC) == null);
        ManageData.get(s).of(ACC).runs.clear();
    }

    private static void shop(Checks.Report r, MinecraftServer s, FakePlayer p, Made m) {
        StaffLine shop = line("shop");
        if (!r.check("shop: the line is there", shop != null)) return;
        long now = Bank.now(s);
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = CONTRACT; c.kind = ContractBoard.QUICK; c.state = ContractBoard.S_BIDDING; c.item = "indcomplex:bracket"; c.issuer = "meridian_motors";
        c.qty = 4; c.budget = 900_000_000L; c.closeAt = now + ContractBoard.DAY; c.deliverBy = c.closeAt;
        ContractBoard.get(s).contracts.add(c);
        m.contract = c;
        ManageData d = ManageData.get(s);
        r.check("shop, no robot: the manager takes nothing", OrderManager.get(s).hasRobot(ID) || !shop.work(p, ACC));
        ServerLevel lv = s.overworld();
        AutomatonEntity a = Automation.SHOP_ROBOT.get().create(lv);
        a.owner = ID;
        BlockPos at = lv.getSharedSpawnPos().above(3);
        a.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        lv.addFreshEntity(a);
        a.setMode(AutomatonEntity.Mode.TEND);
        m.robot = a;
        r.check("shop, no machine that makes it: the manager takes nothing", !shop.work(p, ACC));
        var shops = net.indcomplex.shop.ShopRegistry.get(s);
        var rec = new net.indcomplex.shop.ShopRegistry.Rec();
        rec.owner = ID; rec.pos = m.rack;
        for (var type : net.indcomplex.machine.MachineType.values())
            if (net.indcomplex.machine.MakesIndex.itemsFor(type).contains(Prices.item(c.item))) { rec.snap.putString("typeId", type.id); break; }
        shops.recs.put("indc-manage-check", rec);
        var ready = net.indcomplex.manage.line.OrderLine.ready;
        net.indcomplex.manage.line.OrderLine.ready = (who, con) -> who == p && con.id == CONTRACT;
        boolean took = shop.work(p, ACC);
        net.indcomplex.manage.line.OrderLine.ready = ready;
        shops.recs.remove("indc-manage-check");
        r.check("shop: the manager takes one order for the robot", took && ACC.equals(d.contracts.get(c.id)));
        // the delivery itself: the same payment hook Contracts.complete calls
        long before = bal(s), pay = 10_000;
        c.state = ContractBoard.S_DONE;
        Crew.contractPaid(p, c.id, pay, () -> Bank.deposit(p, pay, "check"));
        r.check("shop: paid once, the manager's tenth taken once", bal(s) - before == pay - pay / 10 && !d.contracts.containsKey(c.id));
        d.contracts.put(c.id, ACC);
        d.own.add(c.id);
        before = bal(s);
        Crew.contractPaid(p, c.id, pay, () -> Bank.deposit(p, pay, "check"));
        r.check("shop: an order the player took himself pays no manager's part", bal(s) - before == pay && d.own.isEmpty());
    }

    private static void cargo(Checks.Report r, MinecraftServer s, FakePlayer p) {
        StaffLine cargo = line("cargo");
        if (cargo == null) { r.check("cargo: switched off", true); return; }
        var bought = Cargo.engine(s).buy(Crew.cargoId(ACC), ID, "semi", 0, 0);
        if (!bought.ok()) { r.check("cargo: no truck can be bought in this world, trip not checked", true, bought.message()); return; }
        ManageData d = ManageData.get(s);
        CargoData c = CargoData.get(s);
        cargo.work(p, ACC);   // hires the driver
        boolean crew = c.crew.values().stream().anyMatch(x -> x.account.equals(Crew.cargoId(ACC)));
        r.check("cargo: the manager hires the crew", crew);
        r.check("cargo, staff limit 0: nothing is booked", !cargo.work(p, ACC));
        d.of(ACC).limit = FUNDS / 2;
        if (!cargo.work(p, ACC)) { r.check("cargo: no load on the board today, trip not checked", true); d.of(ACC).limit = 0; return; }
        d.of(ACC).limit = 0;
        Integer job = d.trips.entrySet().stream().filter(e -> e.getValue().startsWith(ACC + "|")).map(java.util.Map.Entry::getKey).findFirst().orElse(null);
        if (!r.check("cargo: the manager books one trip", job != null)) return;
        long booked = bal(s);
        for (int i = 0; i < 30 && c.jobs.containsKey(job); i++) {
            CargoEngine g = Cargo.engine(s);
            c.jobs.get(job).stepEnd = g.env.now() - 1;
            g.tick();
        }
        r.check("cargo: the trip finishes and is paid", !c.jobs.containsKey(job) && bal(s) > booked);
        long paid = bal(s);
        Cargo.engine(s).tick();
        r.check("cargo: not paid a second time", bal(s) == paid);
        cargo.timers(p, ACC, 200);
        long shared = bal(s);
        cargo.timers(p, ACC, 200);
        r.check("cargo: the manager's part is taken once", shared <= paid && bal(s) == shared);
        r.check("cargo: the truck is still there", c.vehicles.values().stream().anyMatch(v -> v.account.equals(Crew.cargoId(ACC))));
    }

    private static void haul(Checks.Report r, MinecraftServer s, FakePlayer p) {
        StaffLine haul = line("haul");
        if (haul == null) { r.check("haul: switched off", true); return; }
        ManageData d = ManageData.get(s);
        boolean truck = CargoData.get(s).vehicles.values().stream().anyMatch(v -> v.account.equals(Crew.cargoId(ACC)));
        long before = bal(s);
        if (!truck) r.check("haul, no truck: the driver takes nothing", !haul.work(p, ACC) && bal(s) == before);
        boolean took = truck && haul.work(p, ACC);
        if (!took) {   // no nations map or no truck: a load put on the road by hand, so that paying and firing are still checked
            ManageData.Run run = new ManageData.Run();
            run.kind = "haul"; run.key = ID.toString(); run.pay = 5000; run.deposit = 500; run.left = 1000; run.title = "check";
            run.hire = d.of(ACC).staff.stream().filter(h -> h.role.equals(StaffRole.DRIVER.name())).mapToInt(h -> h.id).findFirst().orElse(0);
            Crew.debit(s, ACC, run.deposit, "check");
            d.of(ACC).runs.add(run);
        }
        ManageData.Run run = d.of(ACC).runs.stream().filter(x -> x.kind.equals("haul")).findFirst().orElse(null);
        if (!r.check("haul: a load is on the road" + (took ? "" : " (put there by the check)"), run != null)) return;
        r.check("haul: fire the driver mid-job", Roster.api.fire(p, ACC, StaffRole.DRIVER) == null);
        long out = bal(s);
        haul.timers(p, ACC, run.left + 1);
        haul.timers(p, ACC, 100_000);
        r.check("haul: still finished, deposit and pay come back once", bal(s) - out == run.deposit + run.pay);
    }

    private static void courier(Checks.Report r, MinecraftServer s, FakePlayer p) {
        StaffLine arms = line("defense");
        if (arms == null) { r.check("courier: switched off", true); return; }
        var offers = Runs.offers(s.overworld(), net.indcomplex.core.Days.of(s.overworld()));
        if (offers.isEmpty()) { r.check("courier: no nations at war, no run to check", true); return; }
        CompoundTag t = new CompoundTag();
        t.putString("key", offers.get(0).key());
        r.check("courier without the goods: not sent", !arms.act(p, ACC, "accept", t).ok());
        for (String g : offers.get(0).goods()) {
            String[] a = g.split("\\|");
            int left = Integer.parseInt(a[1]);
            while (left > 0) {
                ItemStack stack = new ItemStack(Prices.item(a[0]));
                stack.setCount(Math.min(left, stack.getMaxStackSize()));
                left -= stack.getCount();
                p.getInventory().add(stack);
            }
        }
        r.check("courier: sent on one run", arms.act(p, ACC, "accept", t).ok());
        r.check("courier: the same run cannot be sent twice", !arms.act(p, ACC, "accept", t).ok());
        long before = bal(s), pay = offers.get(0).ownReward();
        arms.timers(p, ACC, 100_000_000L);
        arms.timers(p, ACC, 100_000_000L);
        long got = bal(s) - before;
        r.check("courier: over once, paid once or caught", (got == pay || got == 0) && ManageData.get(s).peek(ACC).runs.stream().noneMatch(x -> x.kind.equals("courier")), got);
    }

    private static void mines(Checks.Report r, MinecraftServer s, FakePlayer p, Made m) {
        StaffLine mines = line("mines");
        if (mines == null || MineSites.all().isEmpty()) { r.check("mines: switched off or no sites", true); return; }
        OreData.Plot x = new OreData.Plot();
        x.pad = "indc-manage-check"; x.site = MineSites.all().get(0).id; x.account = Crew.cargoId(ACC); x.status = "warehouse full";
        OreData.get(s).plots.put(x.pad, x);
        m.plot = x.pad;
        var store = CargoData.get(s).store(x.account, OreApi.key(x.site));
        store.add(new ItemStack(Items.IRON_INGOT, 64));
        if (Prices.base(Prices.idOf(Items.IRON_INGOT)) <= 0) { r.check("mines: test ore has no price, sale not checked", true); return; }
        long before = bal(s);
        r.check("mines: the manager empties a full warehouse", mines.work(p, ACC) && store.isEmpty() && bal(s) > before);
        long after = bal(s);
        r.check("mines: nothing left, nothing paid again", !mines.work(p, ACC) && bal(s) == after);
    }

    private static void data(Checks.Report r, MinecraftServer s, FakePlayer p, Made m) {
        StaffLine data = line("data");
        if (data == null) { r.check("data: switched off", true); return; }
        r.check("data, no racks: no deal is taken", !data.work(p, ACC));
        Claim c = new Claim(Claim.Kind.DEED, -35_035);
        c.owner = ID; c.x0 = m.rack.getX() - 4; c.x1 = m.rack.getX() + 4; c.z0 = m.rack.getZ() - 4; c.z1 = m.rack.getZ() + 4;
        PropertyData.get(s.overworld()).deeds.add(c);
        m.claim = c;
        DcData dc = DcData.get(s);
        dc.nodes.put(m.rack.asLong(), new DcData.Node(DcBlock.Kind.RACK, 4, 0, 0, 0, 0, true, false));
        dc.nodes.put(m.console.asLong(), new DcData.Node(DcBlock.Kind.CONSOLE, 0, 0, 0, 0, 0, false, true));
        boolean took = data.work(p, ACC);
        var deals = dc.deals.get(ID);
        r.check("data: the manager takes one deal the racks carry", took && deals != null && deals.size() == 1);
        r.check("data: the same servers are not sold twice", !data.work(p, ACC));
    }

    private static void shipyard(Checks.Report r, MinecraftServer s, FakePlayer p, Made m) {
        StaffLine yard = line("shipyard");
        if (yard == null) { r.check("shipyard: switched off", true); return; }
        ServerLevel lv = s.overworld();
        DockData docks = DockData.get(lv);
        DockDef free = null;
        for (DockDef d : DockDef.list()) {
            DockData.State st = docks.docks.get(d.id);
            if (st == null || st.owner.isEmpty() && st.ship.isEmpty() && st.welders == 0) { free = d; break; }
        }
        if (free == null) { r.check("shipyard: no free dock, not checked", true); return; }
        m.dock = free.id;
        m.dockWasThere = docks.docks.containsKey(free.id);
        DockData.State st = docks.st(free.id);
        st.owner = ID.toString(); st.ship = "patrol_boat"; st.stage = 0; st.welders = 1;
        ShipTypes.Type t = ShipTypes.get(st.ship);
        long cost = 0;
        for (var e : t.stages().get(0).need().entrySet()) cost += Prices.base(e.getKey().indexOf(':') < 0 ? "indcomplex:" + e.getKey() : e.getKey()) * e.getValue();
        long before = bal(s);
        r.check("shipyard, staff limit 0: no part is bought", !yard.work(p, ACC) && bal(s) == before && st.delivered.isEmpty());
        ManageData.get(s).of(ACC).limit = FUNDS;
        r.check("shipyard, no order for this ship: nothing is bought", !yard.work(p, ACC) && bal(s) == before);
        ContractBoard.Contract ship = new ContractBoard.Contract();
        ship.id = CONTRACT - 1; ship.kind = ContractBoard.BID; ship.state = ContractBoard.S_AWARDED; ship.launchOnly = true; ship.winner = ID;
        ship.item = "indcomplex:patrol_boat"; ship.issuer = "bayside_shipyard"; ship.qty = 1; ship.deliverBy = Bank.now(s) + ContractBoard.DAY;
        ContractBoard.get(s).contracts.add(ship);
        for (int i = 0; i < 10 && yard.work(p, ACC); i++) {}
        r.check("shipyard: the missing parts are bought once, at list price", before - bal(s) == cost, (before - bal(s)) + " of " + cost);
        ManageData.get(s).of(ACC).limit = 0;
    }

    /** The launch crew's own check is manage_space; here only that the hired crew's share of a fee leaves the account once. */
    private static void space(Checks.Report r, MinecraftServer s) {
        SpaceData d = new SpaceData();
        CompoundTag job = new CompoundTag();
        job.putLong("fee", 100_000);
        job.putBoolean("crewed", true);
        job.putBoolean("mgr", true);
        SpaceShares.book(d, ACC, job);
        long before = bal(s);
        SpaceShares.release(s, d, ACC, 100_000, 0);
        SpaceShares.release(s, d, ACC, 100_000, 0);
        r.check("space: crew and manager share taken once", before - bal(s) == 30_000);
    }

    private static void clean(MinecraftServer s, Made m) {
        ServerLevel lv = s.overworld();
        ManageData d = ManageData.get(s);
        d.accounts.remove(ACC);
        d.contracts.values().removeIf(ACC::equals);
        d.own.retainAll(d.contracts.keySet());
        d.trips.values().removeIf(v -> v.startsWith(ACC + "|"));
        d.setDirty();
        OrderManager orders = OrderManager.get(s);
        for (var o : new java.util.ArrayList<>(orders.orders(ID))) orders.cancel(o.id);
        ContractBoard.get(s).contracts.removeIf(c -> c.id == CONTRACT || c.id == CONTRACT - 1);
        net.indcomplex.shop.ShopRegistry.get(s).recs.remove("indc-manage-check");
        if (m.robot != null) m.robot.discard();
        CargoData c = CargoData.get(s);
        String id = Crew.cargoId(ACC);
        c.jobs.values().removeIf(j -> j.account.equals(id));
        c.vehicles.values().removeIf(v -> v.account.equals(id));
        c.crew.values().removeIf(x -> x.account.equals(id));
        if (m.plot != null) {
            OreData.Plot x = OreData.get(s).plots.remove(m.plot);
            if (x != null) c.store(id, OreApi.key(x.site)).clear();
            OreData.get(s).setDirty();
        }
        c.setDirty();
        HaulData h = HaulData.get(s);
        h.boards.keySet().removeIf(k -> k.startsWith(ID.toString()));
        h.setDirty();
        if (m.claim != null) PropertyData.get(lv).deeds.remove(m.claim);
        DcData dc = DcData.get(s);
        dc.nodes.remove(m.rack.asLong());
        dc.nodes.remove(m.console.asLong());
        dc.deals.remove(ID);
        dc.setDirty();
        if (m.dock != null) {
            DockData docks = DockData.get(lv);
            if (m.dockWasThere) { DockData.State st = docks.st(m.dock); st.owner = ""; st.ship = ""; st.welders = 0; st.delivered.clear(); }
            else docks.docks.remove(m.dock);
            docks.setDirty();
        }
        net.indcomplex.arms.ArmsData arms = net.indcomplex.arms.ArmsData.get(s);
        arms.players.remove(ID);
        arms.setDirty();
        EconData e = EconData.get(s);
        e.bal.remove(ID);
        e.hist.remove(ID);
        e.setDirty();
    }
}
