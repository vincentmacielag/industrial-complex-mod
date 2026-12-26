/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.company;

import com.mojang.authlib.GameProfile;
import net.indcomplex.business.BizData;
import net.indcomplex.business.BizData.Biz;
import net.indcomplex.business.BizOps;
import net.indcomplex.business.Business;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.CostFloor;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.OrderPay;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Machines;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.UUID;

/**
 * "/indc check company". Money and company tests run on scratch data that is never saved. The few tests that need the
 * real lists put two made-up companies in, look, and take them out again within the same tick.
 */
final class CompanyCheck {
    private CompanyCheck() {}

    private static final UUID A = new UUID(0x1DC035B0L, 1), B = new UUID(0x1DC035B0L, 2), C = new UUID(0x1DC035B0L, 3), D = new UUID(0x1DC035B0L, 4);

    static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        oldSave(r, s.registryAccess());
        several(r, s.registryAccess());
        kinds(r, s.registryAccess());
        moving(r, s.registryAccess());
        orders(r, s);
        selling(r, s.registryAccess());
        live(r, s);
        r.done();
    }

    // ------------------------------------------------------------------ a save from before this version

    private static CompoundTag oldTag() {
        CompoundTag t = new CompoundTag();
        t.putInt("next", 8); t.putLong("sunk", 500);
        CompoundTag c = new CompoundTag();
        c.putString("id", "b3"); c.putString("name", "Old Works"); c.putInt("col", 0x16A34A); c.putLong("bal", 1_234_567);
        c.putBoolean("inc", false); c.putLong("lim", 900); c.putBoolean("weekly", true); c.putLong("startTotal", 2000); c.putLong("lastPay", 12);
        ListTag sh = new ListTag();
        sh.add(share(A, 60, 0)); sh.add(share(B, 40, 750));
        c.put("shares", sh);
        ListTag ml = new ListTag();
        ml.add(member(A, BizData.OWNER, "Ann")); ml.add(member(B, BizData.PARTNER, "Bo")); ml.add(member(C, BizData.EMPLOYEE, "Cy"));
        c.put("members", ml);
        ListTag log = new ListTag(); log.add(StringTag.valueOf("D3  Ann founded the business"));
        c.put("log", log);
        ListTag bl = new ListTag(); bl.add(c);
        t.put("biz", bl);
        CompoundTag pa = new CompoundTag(); pa.putUUID("u", A); pa.putString("b", "b3");
        ListTag pl = new ListTag(); pl.add(pa);
        t.put("payAs", pl);
        return t;
    }
    private static CompoundTag share(UUID u, int s, long limit) { CompoundTag c = new CompoundTag(); c.putUUID("u", u); c.putInt("s", s); c.putLong("l", limit); return c; }
    private static CompoundTag member(UUID u, int role, String name) { CompoundTag c = new CompoundTag(); c.putUUID("u", u); c.putInt("r", role); c.putString("n", name); return c; }

    private static boolean unchanged(BizData d) {
        Biz b = d.biz.get("b3");
        return d.biz.size() == 1 && b != null && d.nextId == 8 && d.sunk == 500
                && b.name.equals("Old Works") && b.color == 0x16A34A && b.balance == 1_234_567 && !b.incomeToBiz && b.empLimit == 900
                && b.weekly && b.startTotal == 2000 && b.lastPayDay == 12
                && b.role(A) == BizData.OWNER && b.role(B) == BizData.PARTNER && b.role(C) == BizData.EMPLOYEE && b.members.size() == 3
                && b.nameOf(B).equals("Bo") && b.share.get(A) == 60 && b.share.get(B) == 40 && b.limit.get(B) == 750
                && b.log.equals(List.of("D3  Ann founded the business"))
                && "b3".equals(d.payAs.get(A)) && d.payAs.size() == 1
                && "b3".equals(d.memberOf.get(A)) && "b3".equals(d.memberOf.get(B)) && "b3".equals(d.memberOf.get(C));
    }

    private static void oldSave(Checks.Report r, HolderLookup.Provider reg) {
        BizData d = BizData.load(oldTag(), reg);
        r.check("old save: company, money, partners, shares and pay-with load unchanged", unchanged(d));
        BizData again = BizData.load(d.save(new CompoundTag(), reg), reg);
        BizData twice = BizData.load(again.save(new CompoundTag(), reg), reg);
        r.check("old save: still unchanged after saving and loading twice", unchanged(again) && unchanged(twice));
    }

    // ------------------------------------------------------------------ several companies per player

    private static void several(Checks.Report r, HolderLookup.Provider reg) {
        BizData bd = BizData.load(oldTag(), reg);
        EconData ed = new EconData();
        ed.bal.put(A, 100_000L); ed.bal.put(B, 100_000L); ed.bal.put(C, 100_000L);
        long start = BizOps.total(ed, bd);

        r.check("a second company can be founded", BizOps.create(ed, bd, A, "Ann", "Second Shop", 0x2563EB, 1) == null);
        String second = BizOps.lastOpenedId;
        r.check("the new company is selected", second.equals(bd.memberOf.get(A)) && bd.of(A).size() == 2);
        r.check("who pays did not change", "b3".equals(bd.payAs.get(A)));
        r.check("selecting the first company again works", BizOps.select(bd, A, "b3") == null && "b3".equals(bd.memberOf.get(A)));
        r.check("selecting a company you are not in is refused", BizOps.select(bd, B, second) != null);

        r.check("a partner of the selected company only cannot touch the other one", !bd.inBiz(B, second));
        r.check("invite into the second company", BizOps.select(bd, A, second) == null && BizOps.invite(bd, A, B, "Bo") == null
                && BizOps.accept(bd, B, second, "Bo", 1) == null);
        r.check("two players share while either of their companies holds both", bd.together(A, B) && second.equals(bd.memberOf.get(B)));
        r.check("accepting twice is refused", BizOps.accept(bd, B, second, "Bo", 1) != null);

        BizOps.select(bd, B, "b3");
        List<BizOps.PartIn> parts = List.of(new BizOps.PartIn(B, "Bo", 50, 1000, 0), new BizOps.PartIn(A, "Ann", 50, 1000, 0));
        r.check("agreement between two company owners is accepted", BizOps.draft(bd, B, "Third Forge", 0, false, parts, 2) == null);
        String did = bd.drafts.keySet().iterator().next();
        r.check("both sign", BizOps.sign(ed, bd, B, did, 2) == null && BizOps.sign(ed, bd, A, did, 2) == null);
        String third = BizOps.lastOpenedId;
        r.check("the paper opened the right company", bd.biz.get(third) != null && bd.biz.get(third).name.equals("Third Forge"));
        r.check("last signer has it selected, the other keeps his selection", third.equals(bd.memberOf.get(A)) && "b3".equals(bd.memberOf.get(B)));

        r.check("leaving a company keeps the others and picks a selection", BizOps.leave(ed, bd, A, 3) == null && bd.of(A).size() == 2 && bd.inBiz(A, bd.memberOf.get(A))
                && "b3".equals(bd.payAs.get(A)));
        for (int i = 0; i < 10 && !bd.full(A); i++) BizOps.create(ed, bd, A, "Ann", "Filler " + i, 0, 3);
        r.check("at most " + BizData.MAX_PER_PLAYER + " companies", bd.of(A).size() == BizData.MAX_PER_PLAYER
                && BizOps.create(ed, bd, A, "Ann", "One Too Many", 0, 3) != null);
        BizData saved = BizData.load(bd.save(new CompoundTag(), reg), reg);
        r.check("selection and every company survive a save", saved.memberOf.equals(bd.memberOf) && saved.of(A).size() == bd.of(A).size() && saved.payAs.equals(bd.payAs));

        BizOps.select(bd, A, second);
        r.check("closing one company keeps the rest and pay-with", BizOps.close(ed, bd, A, 4) == null && bd.biz.get(second) == null
                && bd.of(A).size() == BizData.MAX_PER_PLAYER - 1 && bd.inBiz(A, bd.memberOf.get(A)) && "b3".equals(bd.payAs.get(A)));
        // no dollar appeared or vanished: only the founding fees left the system
        long want = start - (bd.sunk - 500);
        r.check("money total is exact", BizOps.total(ed, bd) == want, BizOps.total(ed, bd) + " expected " + want);
    }

    // ------------------------------------------------------------------ kinds and logo

    private static void kinds(Checks.Report r, HolderLookup.Provider reg) {
        BizData bd = BizData.load(oldTag(), reg);
        CompanyData cd = new CompanyData();
        EconData ed = new EconData();
        ed.bal.put(A, 10_000L); ed.bal.put(B, 10_000L);
        r.check("an old company is a general company", cd.type("b3").isEmpty() && cd.info.isEmpty());
        r.check("register with a kind", CompanyOps.register(ed, bd, cd, A, "Ann", "Check Pharma", 0x16A34A, "pharma", 1) == null && "pharma".equals(cd.type(BizOps.lastOpenedId)));
        r.check("an unknown kind is refused and nothing is charged", CompanyOps.register(ed, bd, cd, A, "Ann", "Check Guns", 0, "weapons", 1) != null && ed.balance(A) == 10_000 - BizOps.FEE);
        long had = ed.balance(A);
        r.check("first kind choice on an old company is free", CompanyOps.setType(ed, bd, cd, A, "b3", "space", 1) == null && ed.balance(A) == had);
        r.check("a change costs the fee once", CompanyOps.setType(ed, bd, cd, A, "b3", "energy", 1) == null && ed.balance(A) == had - CompanyOps.TYPE_CHANGE_FEE
                && bd.sunk == 500 + BizOps.FEE + CompanyOps.TYPE_CHANGE_FEE);
        r.check("a partner cannot change kind or logo", CompanyOps.setType(ed, bd, cd, B, "b3", "retail", 1) != null && CompanyOps.setLogo(bd, cd, B, "b3", 1, 2, "gear") != null);
        r.check("logo saves", CompanyOps.setLogo(bd, cd, A, "b3", 0x123456, 0x654321, "bracket") == null && bd.biz.get("b3").color == 0x123456);
        CompanyData again = CompanyData.load(cd.save(new CompoundTag(), reg), reg);
        r.check("kind and logo survive a save", again.type("b3").equals("energy") && again.look("b3").icon.equals("bracket") && again.look("b3").color2 == 0x654321 && again.look("b3").typeSet);
        for (String icon : CompanyOps.ICONS) r.check("logo picture exists: " + icon, BuiltInRegistries.ITEM.containsKey(net.indcomplex.core.Reg.id(icon)));
    }

    // ------------------------------------------------------------------ books, money and land between companies

    private static void moving(Checks.Report r, HolderLookup.Provider reg) {
        BizData bd = new BizData();
        EconData ed = new EconData();
        Biz one = temp(bd, "m1", "Move One", 15_000), two = temp(bd, "m2", "Move Two", 0);
        one.startTotal = 10_000;
        one.members.put(A, BizData.OWNER); two.members.put(A, BizData.OWNER); two.members.put(B, BizData.EMPLOYEE);
        bd.memberOf.put(A, one.id);
        long start = BizOps.total(ed, bd);
        r.check("move money: profit leaves first", CompanyMove.money(bd, A, "m1", "m2", 5_000, 8) == null
                && one.balance == 10_000 && two.balance == 5_000 && one.startTotal == 10_000 && two.startTotal == 5_000);
        r.check("move money: then the partners' own money", CompanyMove.money(bd, A, "m1", "m2", 4_000, 8) == null && one.startTotal == 6_000 && two.startTotal == 9_000);
        r.check("move money: nothing made or lost", BizOps.total(ed, bd) == start);
        // 042: own money goes into the company that is named (m2), also while another one (m1) is selected
        ed.add(A, 3_000, "check", 8);
        long own = ed.balance(A), all = BizOps.total(ed, bd), b1 = one.balance, b2 = two.balance;
        r.check("own money goes into the company on the page, not the selected one", BizOps.deposit(ed, bd, A, "m2", 2_500, 8) == null
                && two.balance == b2 + 2_500 && one.balance == b1 && ed.balance(A) == own - 2_500);
        r.check("and comes out again, nothing made or lost", BizOps.withdraw(ed, bd, A, "m2", 2_500, 8) == null
                && two.balance == b2 && one.balance == b1 && ed.balance(A) == own && BizOps.total(ed, bd) == all);
        r.check("own money: refused for too much, zero, a stranger, and an employee may not take", BizOps.deposit(ed, bd, A, "m2", own + 1, 8) != null
                && BizOps.deposit(ed, bd, A, "m2", 0, 8) != null && BizOps.deposit(ed, bd, C, "m2", 1, 8) != null && BizOps.withdraw(ed, bd, C, "m2", 1, 8) != null
                && BizOps.withdraw(ed, bd, B, "m2", 1, 8) != null && BizOps.withdraw(ed, bd, A, "m2", b2 + 1, 8) != null
                && two.balance == b2 && ed.balance(A) == own);
        r.check("move money: refused for too much, zero, a stranger and a non-owner", CompanyMove.money(bd, A, "m1", "m2", 6_001, 8) != null
                && CompanyMove.money(bd, A, "m1", "m2", 0, 8) != null && CompanyMove.money(bd, C, "m1", "m2", 1, 8) != null
                && CompanyMove.money(bd, B, "m2", "m1", 1, 8) != null && one.balance == 6_000);
        r.check("books: transfers on both sides", one.books.getOrDefault("all|transfers", 0L) == -9_000 && two.books.getOrDefault("1|transfers", 0L) == 9_000);
        BizOps.income(bd, one, A, 100, "Contract #1 Gear", 8);
        BizOps.income(bd, one, A, 40, "Shop: Gear", 8);
        BizOps.spend(bd, one, A, 30, "Steel", 8, new String[1]);
        r.check("books: sales, contracts and spending", one.books.get("all|contracts") == 100 && one.books.get("all|sales") == 40 && one.books.get("all|spending") == 30);
        BizData saved = BizData.load(bd.save(new CompoundTag(), reg), reg);
        r.check("books survive a save", saved.biz.get("m1").books.equals(one.books));
        one.book(7 * 20, "sales", 1);
        r.check("books: old weeks drop, all time stays", !one.books.containsKey("1|sales") && one.books.get("all|sales") == 41);

        Claim land = new Claim(Claim.Kind.LOT, -1); land.owner = B; land.ownerName = "Bo"; land.biz = "m1";
        r.check("move property: refused for a stranger", CompanyMove.claim(bd, land, C, "m2") != null && land.biz.equals("m1"));
        r.check("move property: to the other company, deed to an owner", CompanyMove.claim(bd, land, A, "m2") == null && land.biz.equals("m2") && A.equals(land.owner));
        land.heirs.put(B, "Bo");
        r.check("move property: not for land of a closed company", CompanyMove.claim(bd, land, A, "m1") != null && land.biz.equals("m2"));
    }

    // ------------------------------------------------------------------ type orders

    private static void orders(Checks.Report r, MinecraftServer s) {
        long day = Bank.day(s);
        String kind = "";
        for (CompanyTypes.Type t : CompanyTypes.ALL) {
            List<String> ok = CompanyOrders.items(t.id(), day);
            for (String path : ok) {
                String id = Prices.ind(path);
                r.check("order item cannot be bought or crafted from bought things: " + path, OrderPay.soldBy(id).isEmpty() && CostFloor.of(id, day) == 0);
            }
            if (!t.items().isEmpty()) r.check("orders exist for " + t.label(), !ok.isEmpty(), ok.size() + " of " + t.items().size() + " items");
            if (kind.isEmpty() && !ok.isEmpty()) kind = t.id();
        }
        if (kind.isEmpty()) return;
        BizData bd = new BizData();
        CompanyData cd = new CompanyData();
        Biz b = temp(bd, "o1", "Order One", 0);
        b.members.put(A, BizData.OWNER);
        cd.edit("o1").type = kind;
        List<CompanyOrders.Offer> l = CompanyOrders.offers(cd, 42, "o1", day);
        r.check("orders: made for the open days", !l.isEmpty() && l.size() % CompanyOrders.PER_DAY == 0, l.size() + " offers");
        int size = l.size();
        r.check("orders: asking again adds nothing", CompanyOrders.offers(cd, 42, "o1", day).size() == size);
        r.check("orders: quantity fits the inventory", l.stream().allMatch(o -> o.qty >= 1 && o.qty <= 64 && o.pay > 0));
        ServerPlayer p = FakePlayerFactory.get(s.overworld(), new GameProfile(A, "IndcCheckCompany"));
        p.getInventory().clearContent();
        try {
            CompanyOrders.Offer o = l.get(0);
            r.check("orders: empty hands are refused", CompanyOrders.handIn(bd, cd, p, "o1", o.day, o.n, day) != null && b.balance == 0);
            int filled = 0;
            for (CompanyOrders.Offer x : l) {
                if (filled > CompanyOrders.DONE_PER_PLAYER_PER_DAY) break;
                p.getInventory().clearContent();
                give(p, x.item, x.qty + 1);
                long before = b.balance;
                String said = CompanyOrders.handIn(bd, cd, p, "o1", x.day, x.n, day);
                if (filled < CompanyOrders.DONE_PER_PLAYER_PER_DAY) {
                    r.check("orders: pays once and takes exactly the goods", said == null && b.balance == before + x.pay && CompanyOrders.have(p, x.item) == 1);
                    r.check("orders: the same order cannot be filled twice", CompanyOrders.handIn(bd, cd, p, "o1", x.day, x.n, day) != null && b.balance == before + x.pay);
                } else r.check("orders: daily limit per player", said != null && b.balance == before && CompanyOrders.have(p, x.item) == x.qty + 1);
                filled++;
            }
        } finally {
            p.getInventory().clearContent();
        }
        CompanyData again = CompanyData.load(cd.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        r.check("orders: filled marks and daily count survive a save", again.orders.get("o1").size() == size
                && again.orders.get("o1").stream().filter(o -> o.done).count() == cd.orders.get("o1").stream().filter(o -> o.done).count()
                && CompanyOrders.doneToday(again, A, day) == CompanyOrders.doneToday(cd, A, day));
    }

    private static void give(ServerPlayer p, String item, int n) {
        while (n > 0) {
            ItemStack st = new ItemStack(Prices.item(item));
            int t = Math.min(n, st.getMaxStackSize());
            st.setCount(t);
            st.set(Machines.GRADE.get(), 0);
            st.set(Machines.INSPECTED.get(), true);
            p.getInventory().add(st);
            n -= t;
        }
    }

    // ------------------------------------------------------------------ selling

    private static void selling(Checks.Report r, HolderLookup.Provider reg) {
        BizData bd = new BizData();
        EconData ed = new EconData();
        CompanyData cd = new CompanyData();
        PropertyData land = new PropertyData();
        Biz b = temp(bd, "s1", "Sale One", 3_000);
        b.members.put(A, BizData.OWNER); b.members.put(C, BizData.EMPLOYEE); b.share.put(A, 60); b.share.put(B, 40); b.members.put(B, BizData.PARTNER);
        bd.memberOf.put(A, "s1"); bd.payAs.put(A, "s1");
        ed.bal.put(B, 10_000L);
        r.check("sell: refused while a partner owns a share", CompanySales.offer(bd, cd, land, A, "s1", B, 5_000, 1) != null);
        b.share.clear(); b.share.put(A, 100);
        b.members.put(D, BizData.OWNER);
        r.check("sell: refused while another owner without a share is in it", CompanySales.offer(bd, cd, land, A, "s1", B, 5_000, 1) != null);
        b.members.remove(D);
        Claim c = new Claim(Claim.Kind.DEED, 1); c.owner = A; c.biz = "s1"; land.deeds.add(c);
        r.check("sell: refused while it holds property", CompanySales.offer(bd, cd, land, A, "s1", B, 5_000, 1) != null);
        land.deeds.clear();
        long start = BizOps.total(ed, bd);
        r.check("sell: offer", CompanySales.offer(bd, cd, land, A, "s1", B, 5_000, 1) == null);
        CompanyData saved = CompanyData.load(cd.save(new CompoundTag(), reg), reg);
        r.check("sell: the offer survives a save", saved.sales.get("s1") != null && saved.sales.get("s1").price == 5_000 && B.equals(saved.sales.get("s1").buyer));
        r.check("sell: only the buyer, at the price shown, before it runs out",
                CompanySales.buy(ed, bd, cd, land, C, "Cy", "s1", 5_000, 3_000, 1) != null && CompanySales.buy(ed, bd, cd, land, B, "Bo", "s1", 4_000, 3_000, 1) != null
                        && CompanySales.buy(ed, bd, cd, land, B, "Bo", "s1", 5_000, 3_000, 3) != null);
        b.balance -= 1;
        r.check("sell: refused if the account was emptied", CompanySales.buy(ed, bd, cd, land, B, "Bo", "s1", 5_000, 3_000, 2) != null);
        // offered again after the account was emptied: the new offer's floor is lower, what the buyer saw is not
        r.check("sell: a fresh offer cannot sell an emptied account to an old screen", CompanySales.offer(bd, cd, land, A, "s1", B, 5_000, 2) == null
                && CompanySales.buy(ed, bd, cd, land, B, "Bo", "s1", 5_000, 3_000, 2) != null);
        b.balance += 1;
        r.check("sell: bought", CompanySales.buy(ed, bd, cd, land, B, "Bo", "s1", 5_000, 3_000, 2) == null && b.role(B) == BizData.OWNER && b.role(A) < 0
                && b.role(C) == BizData.EMPLOYEE && b.empLimit == 0 && b.share.get(B) == 100 && b.startTotal == 3_000 && !bd.payAs.containsKey(A) && !bd.memberOf.containsKey(A));
        r.check("sell: the price moved from buyer to seller, nothing made or lost", ed.balance(A) == 5_000 && ed.balance(B) == 5_000 && BizOps.total(ed, bd) == start);
        r.check("sell: cannot be bought twice", CompanySales.buy(ed, bd, cd, land, B, "Bo", "s1", 5_000, 3_000, 2) != null);
    }

    // ------------------------------------------------------------------ everything that asks which company is meant

    private static void live(Checks.Report r, MinecraftServer s) {
        BizData bd = BizData.get(s);
        ServerPlayer p = FakePlayerFactory.get(s.overworld(), new GameProfile(A, "IndcCheckCompany"));
        Biz one = temp(bd, "check_one", "Check One", 10_000), two = temp(bd, "check_two", "Check Two", 20_000);
        try {
            one.members.put(A, BizData.OWNER); two.members.put(A, BizData.OWNER); two.members.put(B, BizData.EMPLOYEE);
            bd.memberOf.put(A, one.id); bd.memberOf.put(B, two.id);
            r.check("live: paying with own money while nothing is chosen", Business.active(p) == null && Business.payerOf(p).isEmpty() && Business.balance(p) == -1);
            bd.payAs.put(A, two.id);
            r.check("live: pay-with stays on its company whatever is selected", two.id.equals(Business.payerOf(p)) && Business.balance(p) == 20_000);
            r.check("live: a purchase comes out of the pay-with company", Business.charge(p, 100, "Check purchase") == 1 && two.balance == 19_900 && one.balance == 10_000);
            r.check("live: property bought that way goes to that company", two.id.equals(Business.takePaid(p)));
            r.check("live: earnings go into the pay-with company", Business.deposit(p, 50, "Check sale") && two.balance == 19_950);
            r.check("live: a company that is not selected still shares with its members", Business.sameBiz(A, B) && Business.canUse(B, A));
            r.check("live: membership and names by company id", Business.isMember(two.id, B) && !Business.isMember(one.id, B) && "Check Two".equals(Business.nameOf(two.id)));
            Claim c = new Claim(Claim.Kind.LOT, -1); c.owner = A; c.ownerName = "Ann"; c.biz = two.id;
            r.check("live: company land belongs to all members of that company", c.isMember(B) && c.company() && "Check Two".equals(c.ownerLabel()));
            r.check("live: a stranger shares nothing", !Business.sameBiz(A, C) && !c.isMember(C));
            Biz solo = temp(bd, "check_solo", "Check Solo", 0);
            solo.members.put(A, BizData.OWNER);
            Claim deed = new Claim(Claim.Kind.DEED, -2); deed.owner = A; deed.biz = solo.id;
            r.check("live: a partner elsewhere gets nothing on a solo company's land claim", deed.isMember(A) && !deed.isMember(B) && !deed.ownerShares(B));
            deed.biz = "";
            r.check("live: a personal land claim is still shared with company mates", deed.isMember(B));
        } finally {
            bd.biz.remove(one.id); bd.biz.remove(two.id); bd.biz.remove("check_solo");
            bd.memberOf.remove(A); bd.memberOf.remove(B); bd.payAs.remove(A);
        }
    }

    private static Biz temp(BizData bd, String id, String name, long money) {
        Biz b = new Biz();
        b.id = id; b.name = name; b.balance = money;
        bd.biz.put(id, b);
        return b;
    }
}
