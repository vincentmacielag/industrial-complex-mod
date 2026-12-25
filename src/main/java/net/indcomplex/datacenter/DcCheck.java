/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.datacenter;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.minecraft.commands.CommandSourceStack;
import net.indcomplex.business.BizData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyNet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Items;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;

/** /indc check data: PASS or FAIL per point, leaves nothing behind. */
public final class DcCheck {
    private DcCheck() {}

    public static void run(Checks.Report r) {
        CommandSourceStack src = r.server.createCommandSourceStack();
        loss(r, src);
        wear(r, src);
        backup(r, src);
        deals(r, src);
        handover(r, src);
        company(r, src);
        switchedOff(r, src);
        for (String id : DataCenter.ITEMS.keySet()) {
            Job j = Jobs.get(id);
            StringBuilder missing = new StringBuilder();
            for (Job.Input in : j.inputs()) {
                ItemStack[] it = in.ingredient().getItems();
                if (it.length == 0 || it[0].isEmpty() || Prices.base("" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it[0].getItem())) <= 0)
                    missing.append(" input ").append(j.inputs().indexOf(in));
            }
            r.check("job " + id + ": a machine can make it", java.util.Arrays.stream(net.indcomplex.machine.MachineType.values())
                    .anyMatch(t -> t.kind == j.kind() && t.tier >= j.minTier() && net.indcomplex.machine.brand.Sizing.fits(t, j)));
            long price = Prices.base("indcomplex:" + id);
            r.check("job " + id + ": price " + price + (missing.length() == 0 ? "" : ", no item or price for" + missing), missing.length() == 0 && price > 0);
        }
        Hosting.Site a = Hosting.work(6, 0, 0, 1, 0, true, 24, 8), b = Hosting.work(6, 0, 0, 0, 0, true, 24, 8), c = Hosting.work(40, 0, 0, 4, 0, true, 24, 8),
                g = Hosting.work(6, 0, 0, 1, 10, false, 24, 8), dark = Hosting.work(6, 0, 0, 1, 0, false, 24, 8),
                ai = Hosting.work(0, 0, 12, 10, 0, true, 24, 8);
        r.check("12 AI servers, only 8 count: " + ai.cooled, ai.cooled == 8);
        r.check("6 compute, 1 cooler, town power: gross " + a.gross + " bill " + a.bill, a.gross == 6 * Hosting.COMPUTE_PAY && a.bill == 540);
        for (String id : DataCenter.ITEMS.keySet()) r.check("name in the language file: " + id, net.minecraft.locale.Language.getInstance().has("item.indcomplex." + id));
        r.check("no cooler, nothing earned: " + b.gross, b.gross == 0);
        r.check("40 servers, only 24 count: " + c.cooled, c.cooled == 24);
        r.check("own generator that carries the load: no bill", g.bill == 0 && g.gross == a.gross);
        r.check("no power, nothing earned", dark.gross == 0);
        r.check("very many full sites are capped at " + Hosting.MAX_PER_HOUR, Hosting.perHour(java.util.Collections.nCopies(10, c)) == Hosting.MAX_PER_HOUR);

        r.done();
    }

    private static ItemStack of(String id, int n) { return new ItemStack(DataCenter.ITEMS.get(id).get(), n); }

    /** What lies on the ground around the spot, by item, and takes it away. */
    private static int pick(ServerLevel lv, BlockPos at, String id) {
        int n = 0;
        for (ItemEntity e : lv.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4)))
            if (!e.isRemoved() && e.getItem().is(DataCenter.ITEMS.get(id).get())) { n += e.getItem().getCount(); e.discard(); }
        return n;
    }

    /** Wear never takes a server away; a broken one stops earning; a part or a kit mends it and is used up exactly once. */
    private static void wear(Checks.Report r, CommandSourceStack src) {
        ServerLevel lv = src.getServer().overworld();
        BlockPos at = BlockPos.containing(src.getPosition()).atY(lv.getMaxBuildHeight() - 6).east(20);
        lv.getChunk(at);
        if (!r.check("the spot for the wear test is free", lv.getBlockState(at).isAir())) return;
        ItemStack old = of("compute_server", 1);
        Wear.work(old, 500, lv.random);
        r.check("wear: after 500 days the server is still one server, broken or worn", old.getCount() == 1 && Wear.broken(old) && Wear.condition(old) < Wear.FAILS_BELOW);
        var p = FakePlayerFactory.getMinecraft(lv);
        p.getInventory().clearContent();
        lv.setBlock(at, DataCenter.RACK.get().defaultBlockState(), 3);
        DcBE be = (DcBE) lv.getBlockEntity(at);
        be.insert(p, old.copy());
        be.insert(p, of("compute_server", 1));
        r.check("wear: a broken server does not count as working (" + be.working("compute_server") + " of " + be.count("compute_server") + ")",
                be.working("compute_server") == 1 && be.count("compute_server") == 2);
        DcData.Node only = new DcData.Node(DcBlock.Kind.RACK, 0, 0, 0, 1, 0, false, false);
        r.check("wear: a rack with only a broken server still counts as filled", only.racked() == 1);
        DcData data = DcData.get(src.getServer()), again = DcData.load(data.save(new CompoundTag(), lv.registryAccess()), lv.registryAccess());
        r.check("wear: the books keep the broken count over save and load", again.nodes.equals(data.nodes) && data.nodes.get(at.asLong()).down() == 1);
        ItemStack psu = of("power_supply", 3), kit = of("server_service_kit", 2);
        be.insert(p, psu);
        r.check("wear: one power supply mends it (" + psu.getCount() + " left)", psu.getCount() == 2 && be.working("compute_server") == 2);
        be.insert(p, psu);
        r.check("wear: with nothing broken no part is used", psu.getCount() == 2);
        be.insert(p, kit);
        r.check("wear: a service kit is used on the worn server", kit.getCount() == 1);
        lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        int back = pick(lv, at, "compute_server");
        r.check("wear: both servers come back out (" + back + ")", back == 2);
    }

    /** UPS and chiller count, and the battery level survives save and load. */
    private static void backup(Checks.Report r, CommandSourceStack src) {
        ServerLevel lv = src.getServer().overworld();
        DcData d = new DcData();
        d.put(lv, BlockPos.ZERO, DcBlock.Kind.UPS, 0, 0, 0, 0, 0, false, false);
        d.charge.put(0L, 9000);
        d.nodes.put(0L, new DcData.Node(DcBlock.Kind.CONSOLE, 0, 0, 0, 0, 0, false, true));
        DcData again = DcData.load(d.save(new CompoundTag(), lv.registryAccess()), lv.registryAccess());
        r.check("backup: the battery level is the same after save and load", again.charge.getOrDefault(0L, 0) == 9000);
        Hosting.Site big = Hosting.work(24, 0, 0, Hosting.CHILLER_COOLERS, 0, true, 24, 8);
        r.check("chiller: one cools 24 compute servers (" + big.cooled + ")", big.cooled == 24);
    }

    /** Contracts: pay only for days with servers up, half for a bad day, gone after three, kept over save and load. */
    private static void deals(Checks.Report r, CommandSourceStack src) {
        Hosting.Site up = Hosting.work(4, 0, 0, 1, 0, true, 24, 8);
        up.power = true;
        java.util.List<Deals.Deal> list = new java.util.ArrayList<>(java.util.List.of(new Deals.Deal(Deals.OFFERS.get(0))));
        double pay = Deals.step(list, java.util.List.of(up), Wear.DAY, 40_000, 72_000);
        double full = Deals.OFFERS.get(0).perHour() * Wear.DAY / 72_000;
        r.check("contract: a good day pays the bonus (" + pay + ")", Math.abs(pay - full) < 0.01 && list.get(0).days == 4);
        DcData d = new DcData();
        java.util.UUID who = new java.util.UUID(1, 2);
        list.get(0).pot = 123;
        d.deals.put(who, list);
        var reg = src.getServer().overworld().registryAccess();
        DcData again = DcData.load(d.save(new CompoundTag(), reg), reg);
        r.check("contract: the same after save and load", again.deals.get(who).size() == 1 && again.deals.get(who).get(0).days == 4 && again.deals.get(who).get(0).pot == 123);
        list.get(0).pot = 0;
        for (int i = 0; i < 3; i++) pay = Deals.step(list, java.util.List.of(), Wear.DAY, 40_000, 72_000);
        r.check("contract: no servers pays nothing and three such days end it", pay == 0 && list.isEmpty());
        list.add(new Deals.Deal(Deals.OFFERS.get(0)));
        r.check("contract: at the hourly cap the bonus is nothing", Deals.step(list, java.util.List.of(up), Wear.DAY, 0, 72_000) == 0);
    }

    /** Land with a filled rack cannot be sold; emptied, it can. */
    private static void handover(Checks.Report r, CommandSourceStack src) {
        ServerLevel lv = src.getServer().overworld();
        BlockPos at = BlockPos.containing(src.getPosition()).atY(lv.getMaxBuildHeight() - 6).west(20);
        lv.getChunk(at);
        if (!r.check("the spot for the sale test is free", lv.getBlockState(at).isAir())) return;
        var p = FakePlayerFactory.getMinecraft(lv);
        p.getInventory().clearContent();
        PropertyData pd = PropertyData.get(lv);
        Claim c = new Claim(Claim.Kind.DEED, -77);   // cost nothing, so selling it pays nothing
        c.x0 = c.x1 = at.getX(); c.z0 = c.z1 = at.getZ(); c.y0 = at.getY(); c.y1 = at.getY() + 1; c.owner = p.getUUID(); c.ownerName = "check";
        pd.deeds.add(0, c);
        lv.setBlock(at, DataCenter.RACK.get().defaultBlockState(), 3);
        DcBE be = (DcBE) lv.getBlockEntity(at);
        be.insert(p, of("compute_server", 1));
        String no = PropertyNet.sell(p, lv, pd, c);
        r.check("sale: refused while a server is racked (" + no + ")", no.startsWith("Take the servers") && pd.deeds.contains(c) && be.count("compute_server") == 1);
        be.takeOut(p);
        PropertyNet.sell(p, lv, pd, c);
        r.check("sale: goes through once the rack is empty, the server is with the player", !pd.deeds.contains(c)
                && p.getInventory().countItem(DataCenter.ITEMS.get("compute_server").get()) == 1);
        pd.deeds.remove(c);
        pd.setDirty();
        lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        p.getInventory().clearContent();
    }

    /** Company land: one account and one set of limits for all members, and the money goes to the company. */
    private static void company(Checks.Report r, CommandSourceStack src) {
        var server = src.getServer();
        var p = FakePlayerFactory.getMinecraft(server.overworld());
        BizData bd = BizData.get(server);
        BizData.Biz b = new BizData.Biz();
        b.id = "dc_check"; b.name = "Data check";
        b.members.put(p.getUUID(), BizData.OWNER);
        bd.biz.put(b.id, b);
        try {
            Claim one = new Claim(Claim.Kind.DEED, -78), two = new Claim(Claim.Kind.DEED, -79);
            one.owner = new java.util.UUID(1, 1); two.owner = new java.util.UUID(2, 2);
            one.biz = two.biz = b.id;
            r.check("company: two members' lots share one account and one limit", Hosting.key(one).equals(Hosting.key(two)) && !Hosting.key(one).equals(one.owner));
            r.check("company: the pay lands in the company account", Hosting.payCompany(p, b.id, 250) && b.balance == 250);
        } finally {
            bd.biz.remove(b.id);
            bd.setDirty();
        }
    }

    /** Switched off: data jobs wait, other jobs run on, and owed money is neither paid nor lost. */
    private static void switchedOff(Checks.Report r, CommandSourceStack src) {
        var server = src.getServer();
        DcData d = DcData.get(server);
        java.util.UUID who = new java.util.UUID(7, 7);
        d.due.put(who, 100.0);
        DataCenter.offForCheck = true;
        try {
            Hosting.run(server, true);
            r.check("off: owed money stays owed", d.due.get(who) == 100.0);
            r.check("off: data jobs wait, others do not", DataCenter.held("pc_fan") && DataCenter.held("compute_server") && !DataCenter.held("shaft"));
        } finally {
            DataCenter.offForCheck = false;
            d.due.remove(who);
            d.setDirty();
        }
    }

    /** First of all: nothing put into a rack or console is ever lost or doubled, and the saved form keeps it. */
    private static void loss(Checks.Report r, CommandSourceStack src) {
        ServerLevel lv = src.getServer().overworld();
        BlockPos at = BlockPos.containing(src.getPosition()).atY(lv.getMaxBuildHeight() - 6), at2 = at.east(10);
        lv.getChunk(at);
        lv.getChunk(at2);
        if (!r.check("the spot for the loss test is free", lv.getBlockState(at).isAir() && lv.getBlockState(at2).isAir())) return;
        var p = FakePlayerFactory.getMinecraft(lv);
        var inv = p.getInventory();
        inv.clearContent();
        p.setPos(at2.getX() + 0.5, at2.getY() + 1, at2.getZ() + 0.5);
        lv.setBlock(at, DataCenter.RACK.get().defaultBlockState(), 3);
        DcBE be = (DcBE) lv.getBlockEntity(at);
        ItemStack servers = of("compute_server", 8), sw = of("network_switch", 2);
        for (int i = 0; i < 8; i++) be.insert(p, servers);
        be.insert(p, sw);
        be.insert(p, sw);
        r.check("loss: rack took 6 of 8 servers and 1 of 2 switches, the rest stays in hand (" + be.count("compute_server") + " in, " + servers.getCount() + " left)",
                be.count("compute_server") == 6 && servers.getCount() == 2 && be.count("network_switch") == 1 && sw.getCount() == 1);

        DcBE copy = new DcBE(at, be.getBlockState());
        copy.loadWithComponents(be.saveWithoutMetadata(lv.registryAccess()), lv.registryAccess());
        r.check("loss: a lot sale sees the rack as holding something, and it has no slots to pull from",
                !((net.minecraft.world.Container) be).isEmpty() && ((net.minecraft.world.Container) be).getContainerSize() == 0);
        r.check("loss: saved and loaded again, the rack still holds 6 servers and the switch",
                copy.count("compute_server") == 6 && copy.count("network_switch") == 1);
        DcData data = DcData.get(src.getServer()), again = DcData.load(data.save(new CompoundTag(), lv.registryAccess()), lv.registryAccess());
        data.companies.put(new java.util.UUID(3, 4), "x|" + new java.util.UUID(5, 6));
        data.gens.put(1L, 2L);
        DcData co = DcData.load(data.save(new CompoundTag(), lv.registryAccess()), lv.registryAccess());
        r.check("loss: company pay and generator notes are kept over save and load", co.companies.equals(data.companies) && co.gens.equals(data.gens));
        data.companies.remove(new java.util.UUID(3, 4));
        data.gens.remove(1L);
        Hosting.Site over = Hosting.work(40, 0, 0, 4, 0, true, 24, 8);
        r.check("loss: servers over the limit are not billed (" + over.bill + ")", over.load == 24 && !over.hot);
        r.check("loss: the data center books are the same after save and load", again.nodes.equals(data.nodes) && again.due.equals(data.due));

        be.takeOut(p);
        r.check("loss: take out moves one server to the inventory, none doubled", be.count("compute_server") == 5
                && inv.countItem(DataCenter.ITEMS.get("compute_server").get()) == 1);
        lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        int s = pick(lv, at, "compute_server"), n = pick(lv, at, "network_switch");
        r.check("loss: breaking the rack drops the other 5 servers and the switch (" + s + ", " + n + ")", s == 5 && n == 1);
        r.check("loss: a broken rack is off the books", !data.nodes.containsKey(at.asLong()));

        inv.clearContent();
        lv.setBlock(at2, DataCenter.CONSOLE.get().defaultBlockState(), 3);
        DcBE con = (DcBE) lv.getBlockEntity(at2);
        ItemStack cable = of("fiber_cable", 12);
        con.insert(p, cable);
        r.check("loss: the console takes 8 of 12 fiber cables", con.count("fiber_cable") == 8 && cable.getCount() == 4);
        for (int i = 0; i < inv.items.size(); i++) inv.items.set(i, new ItemStack(Items.STONE, 64));
        inv.items.set(0, of("fiber_cable", 60));   // room for only 4 of the 8 coming back
        con.takeOut(p);
        int held = inv.countItem(DataCenter.ITEMS.get("fiber_cable").get()), dropped = pick(lv, at2, "fiber_cable");
        r.check("loss: cables that do not fit the inventory are dropped, not lost (" + held + " held, " + dropped + " dropped)", held + dropped == 68);
        inv.clearContent();
        lv.setBlock(at2, Blocks.AIR.defaultBlockState(), 3);
    }
}
