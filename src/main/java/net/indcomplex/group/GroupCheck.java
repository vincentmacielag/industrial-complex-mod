/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.group;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizData.Biz;
import net.indcomplex.business.BizOps;
import net.indcomplex.company.CompanyData;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/** "/indc check group". Everything runs on scratch data that is never saved, so there is nothing to clean up. */
final class GroupCheck {
    private GroupCheck() {}

    private static final UUID A = new UUID(0x1DC035B6L, 1), B = new UUID(0x1DC035B6L, 2), C = new UUID(0x1DC035B6L, 3), X = new UUID(0x1DC035B6L, 4);

    private static Biz company(BizData bd, String id, String name, long balance, UUID owner) {
        Biz b = new Biz();
        b.id = id; b.name = name; b.balance = balance;
        b.members.put(owner, BizData.OWNER); b.names.put(owner, "Ann");
        bd.biz.put(id, b);
        bd.memberOf.putIfAbsent(owner, id);
        return b;
    }

    static void run(Checks.Report r) {
        HolderLookup.Provider reg = r.server.registryAccess();
        BizData bd = new BizData();
        EconData ed = new EconData();
        CompanyData cd = new CompanyData();
        GroupData g = new GroupData();
        Biz one = company(bd, "g1", "Check Mill", 100_000, A);
        Biz two = company(bd, "g2", "Check Works", 50_000, A);
        ed.bal.put(A, 400_000L);
        long start = BizOps.total(ed, bd);

        // founding
        two.members.put(A, BizData.PARTNER);
        r.check("founding: refused with only one company of his own", GroupOps.found(ed, bd, cd, A, "Ann", "Check Holding", 0, 1) != null);
        two.members.put(A, BizData.OWNER);
        ed.bal.put(A, 1_000L);
        r.check("founding: refused without the fee", GroupOps.found(ed, bd, cd, A, "Ann", "Check Holding", 0, 1) != null && ed.balance(A) == 1_000);
        ed.bal.put(A, 400_000L);
        r.check("founding: the parent is founded and the fee is paid once", GroupOps.found(ed, bd, cd, A, "Ann", "Check Holding", 0, 1) == null
                && ed.balance(A) == 400_000 - GroupOps.FOUND_FEE && BizOps.total(ed, bd) + bd.sunk == start);
        start = BizOps.total(ed, bd);   // the fee has left the economy
        Biz top = GroupOps.holdingOf(bd, A);
        if (!r.check("founding: the parent is found again for its owner", top != null)) { r.done(); return; }
        r.check("founding: only one per player", GroupOps.found(ed, bd, cd, A, "Ann", "Check Holding Two", 0, 1) != null);
        for (int i = 3; i <= BizData.MAX_PER_PLAYER - 1; i++) company(bd, "g" + i, "Check Extra " + i, 0, A);
        r.check("founding: the parent does not count against the company limit", !bd.full(A));
        for (int i = 3; i <= BizData.MAX_PER_PLAYER - 1; i++) bd.biz.remove("g" + i);

        Biz second = company(bd, "h2", "Check Other", 0, B);
        second.holding = true;
        top.members.put(B, BizData.PARTNER); bd.memberOf.put(A, top.id);
        r.check("founding: an owner of a parent cannot be made owner of a second one", BizOps.setRole(bd, A, B, BizData.OWNER, 1) != null
                && BizOps.transfer(bd, A, B, 1) != null && top.role(B) == BizData.PARTNER && top.role(A) == BizData.OWNER);
        top.members.remove(B); bd.biz.remove("h2"); bd.memberOf.remove(B); bd.memberOf.put(A, "g1");

        // rights: stranger, partner, employee
        r.check("rights: a stranger cannot put a company under the parent", GroupOps.join(bd, cd, g, X, "g1", 1) != null);
        one.members.put(C, BizData.EMPLOYEE);
        r.check("rights: an employee cannot either", GroupOps.join(bd, cd, g, C, "g1", 1) != null);
        r.check("joining: the owner puts his company under it", GroupOps.join(bd, cd, g, A, "g1", 1) == null && top.id.equals(cd.look("g1").parent));
        two.members.put(B, BizData.PARTNER); two.names.put(B, "Bo"); two.share.put(A, 60); two.share.put(B, 40);
        r.check("joining: a partner's yes is needed first", GroupOps.join(bd, cd, g, A, "g2", 1) != null && cd.look("g2").parent == null && g.requests.containsKey("g2"));
        r.check("joining: a stranger cannot answer for the partner", GroupOps.answer(bd, g, X, "g2", top.id, true, 1) != null
                && GroupOps.answer(bd, g, B, "g2", "other", true, 1) != null);
        r.check("joining: after the partner's yes it goes under", GroupOps.answer(bd, g, B, "g2", top.id, true, 1) == null && GroupOps.join(bd, cd, g, A, "g2", 1) == null);
        r.check("rights: the partner gets nothing in the parent or the other company", top.role(B) < 0 && one.role(B) < 0 && two.role(B) == BizData.PARTNER && two.share.get(B) == 40);
        r.check("leaving: a stranger cannot take a company out", GroupOps.leave(bd, cd, g, X, "g1", 1) != null && GroupOps.leave(bd, cd, g, B, "g2", 1) != null);

        // money, both ways
        long t = top.balance, m = one.balance;
        r.check("money: daughter to parent", GroupMoney.move(ed, bd, cd, A, "g1", top.id, 10_000, 2) == null && one.balance == m - 10_000 && top.balance == t + 10_000);
        r.check("money: parent to daughter", GroupMoney.move(ed, bd, cd, A, top.id, "g1", 4_000, 2) == null && one.balance == m - 6_000 && top.balance == t + 6_000);
        r.check("money: both companies keep books", !one.books.isEmpty() && !top.books.isEmpty() && BizOps.total(ed, bd) == start);
        r.check("money: moving is not a day's earnings", one.today == 0 && top.today == 0);
        r.check("money: not more than the account holds", GroupMoney.move(ed, bd, cd, A, "g1", top.id, one.balance + 1, 2) != null);
        r.check("money: a stranger and an employee cannot move any", GroupMoney.move(ed, bd, cd, X, "g1", top.id, 1, 2) != null && GroupMoney.move(ed, bd, cd, C, "g1", top.id, 1, 2) != null);
        r.check("money: the Companies app cannot send a shared company's money one-sided", GroupMoney.blockOneSided(bd, cd, A, "g2", top.id) != null);
        long bo = ed.balance(B), had = top.balance, shared = two.balance;
        r.check("money: from a shared company it is a payout by shares", GroupMoney.move(ed, bd, cd, A, "g2", top.id, 10_000, 2) == null
                && two.balance == shared - 10_000 && top.balance == had + 6_000 && ed.balance(B) == bo + 4_000 && BizOps.total(ed, bd) == start);
        r.check("money: without the players' accounts that payout is refused", GroupMoney.move(null, bd, cd, A, "g2", top.id, 1_000, 2) != null);

        // a daughter with another shareholder cannot trade at cost
        Item item = null;
        for (Job j : Jobs.forPricing()) if (GroupOrders.unitCost(Prices.idOf(j.output().get())) > 0) { item = j.output().get(); break; }
        if (!r.check("order: some machine-made item has a cost", item != null)) { r.done(); return; }
        String id = Prices.idOf(item);
        int qty = Math.min(4, new ItemStack(item).getMaxStackSize());
        long price = GroupOrders.price(id, qty);
        one.balance += price; start += price;   // whatever the item costs, the buyer can pay for it
        r.check("order: refused between companies when one has another shareholder", GroupOrders.place(bd, cd, g, A, "g2", "g1", id, qty) != null);
        two.members.remove(B); two.share.clear();
        r.check("order: refused for a stranger", GroupOrders.place(bd, cd, g, X, "g1", "g2", id, qty) != null);

        r.check("order: the parent makes nothing", GroupOrders.place(bd, cd, g, A, "g1", top.id, id, qty) != null);

        // hand-over, with a save at every point
        r.check("order: placed, nothing paid yet", GroupOrders.place(bd, cd, g, A, "g1", "g2", id, qty) == null && BizOps.total(ed, bd) == start && g.deals.size() == 1);
        g = GroupData.load(g.save(new CompoundTag(), reg), reg);
        int deal = g.deals.keySet().iterator().next();
        SimpleContainer box = new SimpleContainer(9);
        long mine = one.balance, maker = two.balance;
        r.check("order: without the goods nothing is taken and nothing paid", GroupOrders.handOver(bd, cd, g, A, deal, List.of(box), 2) != null && one.balance == mine && two.balance == maker);
        box.setItem(0, new ItemStack(item, qty));
        one.balance = price - 1;
        r.check("order: without the money nothing is taken", GroupOrders.handOver(bd, cd, g, A, deal, List.of(box), 2) != null && box.getItem(0).getCount() == qty);
        one.balance = mine;
        r.check("order: handed over, goods taken and price paid together", GroupOrders.handOver(bd, cd, g, A, deal, List.of(box), 2) == null
                && box.getItem(0).isEmpty() && one.balance == mine - price && two.balance == maker + price && BizOps.total(ed, bd) == start);
        r.check("order: it is no earnings for the maker", two.today == 0);
        r.check("order: it cannot be handed over or cancelled twice", GroupOrders.handOver(bd, cd, g, A, deal, List.of(box), 2) != null && GroupOrders.cancel(bd, g, A, deal) != null && one.balance == mine - price);
        g = GroupData.load(g.save(new CompoundTag(), reg), reg);
        r.check("order: the paid goods survive a save", g.deals.get(deal) != null && g.deals.get(deal).paid && g.deals.get(deal).held.stream().mapToInt(ItemStack::getCount).sum() == qty);
        r.check("order: a full inventory loses nothing", GroupOrders.collect(g, A, deal, s -> s) == 0 && g.deals.containsKey(deal));
        r.check("order: a stranger cannot collect", GroupOrders.collect(g, X, deal, s -> ItemStack.EMPTY) == 0 && g.deals.containsKey(deal));
        int[] got = {0};
        r.check("order: collected once, then the order is gone", GroupOrders.collect(g, A, deal, s -> { got[0] += s.getCount(); return ItemStack.EMPTY; }) == qty
                && got[0] == qty && g.deals.isEmpty() && GroupOrders.collect(g, A, deal, s -> ItemStack.EMPTY) == 0);

        // sale, closing, saving, the off switch
        r.check("sale: a parent with companies under it cannot be sold", GroupOps.saleBlock(bd, cd, top, B) != null && GroupOps.saleBlock(bd, cd, one, B) == null);
        CompoundTag bt = bd.save(new CompoundTag(), reg);
        BizData bd2 = BizData.load(bt, reg);
        CompanyData cd2 = CompanyData.load(cd.save(new CompoundTag(), reg), reg);
        r.check("save and load: the parent, its companies and the money are the same", GroupOps.holdingOf(bd2, A) != null
                && GroupOps.daughters(bd2, cd2, top.id).size() == 2 && BizOps.total(ed, bd2) == start);
        r.check("leaving: the owner takes a company out and its money stays", GroupOps.leave(bd, cd, g, A, "g1", 3) == null && cd.look("g1").parent == null && BizOps.total(ed, bd) == start);
        r.check("orders between companies end when one is out of the group", GroupOrders.place(bd, cd, g, A, "g1", "g2", id, qty) != null);
        GroupOrders.place(bd, cd, g, A, top.id, "g2", id, qty);
        GroupOps.closed(cd, g, top.id);
        bd.biz.remove(top.id);
        r.check("closing the parent frees its companies and drops unpaid orders", cd.look("g2").parent == null && g.deals.isEmpty() && g.requests.isEmpty() && two.balance > 0);

        GroupOps.testOff = true;
        try {
            r.check("off switch: no founding, joining, ordering or group money", GroupOps.found(ed, bd, cd, A, "Ann", "Check Holding", 0, 4) != null
                    && GroupOps.join(bd, cd, g, A, "g1", 4) != null && GroupOrders.place(bd, cd, g, A, "g1", "g2", id, qty) != null
                    && GroupMoney.move(ed, bd, cd, A, "g1", "g2", 1, 4) != null);
        } finally {
            GroupOps.testOff = false;
        }
        r.check("the OfficeLinks connection is made when office computers exist", GroupOfficeLink.ok());
        r.done();
    }
}
