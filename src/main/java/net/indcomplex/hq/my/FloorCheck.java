/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import com.mojang.authlib.GameProfile;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.hq.Row;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** "/indc check fabstaff": a chip fab in empty air over spawn, hired for, fired, saved and loaded; then cleared again. */
public final class FloorCheck {
    private FloorCheck() {}

    private static ServerPlayer fake(ServerLevel lv, String name) {
        return FakePlayerFactory.get(lv, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
    }

    private static void money(ServerPlayer p, long to) {
        long now = Bank.balance(p);
        if (now > to) Bank.charge(p, now - to, "check");
        else if (now < to) Bank.deposit(p, to - now, "check");
    }

    private static ConstructData.Site site(ServerPlayer p, int id, String what, int x, int z, long paid, boolean done) {
        ConstructData.Site s = new ConstructData.Site();
        s.id = id; s.owner = p.getUUID(); s.what = what; s.cx = x; s.cz = z; s.paid = paid; s.done = done;
        return s;
    }

    private static List<String> ids(ServerPlayer p, Places.Place q) {
        List<String> out = new ArrayList<>();
        for (Row r : Floor.rows(p, q)) for (var a : r.actions()) out.add(a.id());
        return out;
    }

    private static CompoundTag args(ServerPlayer p, Places.Place q, String id, int nth) {
        for (Row r : java.util.stream.Stream.concat(Floor.rows(p, q).stream(), Floor.orders(p, q).stream()).toList()) for (var a : r.actions()) if (a.id().equals(id) && nth-- == 0) return a.args();
        return new CompoundTag();
    }

    private static void paying(Checks.Report r, ServerPlayer p, Places.Place mine, Claim c, long total) {
        var bd = net.indcomplex.business.BizData.get(r.server);
        var co = new net.indcomplex.business.BizData.Biz();
        co.id = "chk_pay"; co.name = "Check Computer Works"; co.members.put(p.getUUID(), net.indcomplex.business.BizData.OWNER);
        var other = new net.indcomplex.business.BizData.Biz();
        other.id = "chk_pay2"; other.name = "Check Aeroworks"; other.members.put(p.getUUID(), net.indcomplex.business.BizData.OWNER);
        bd.biz.put(co.id, co);
        bd.biz.put(other.id, other);
        ShopRegistry reg = ShopRegistry.get(r.server);
        String hadPay = bd.payAs.get(p.getUUID());
        try {
            c.biz = co.id;
            Places.Place q = Places.find(p, mine.key);
            money(p, total);
            co.balance = 1;
            String buttons = Places.state(p, q, "STAFF", "", true).toString();
            r.check("company land: the hire button is grey when the company is short, whatever he has", !buttons.contains("floor:hire"));
            CompoundTag all = new CompoundTag();
            all.putLong("shown", total);
            r.check("company short: hire all takes nothing from either", !Places.press(p, q, "floor:all", all).ok() && co.balance == 1 && Bank.balance(p) == total && Floor.crew(p, q).isEmpty());
            co.balance = total;
            r.check("the button names the company", Places.state(p, q, "STAFF", "", true).toString().contains("- Check Computer Works"));
            co.members.put(p.getUUID(), net.indcomplex.business.BizData.EMPLOYEE);
            co.empLimit = 0;
            r.check("an employee over his limit hires nobody", !Places.press(p, q, "floor:all", all).ok() && co.balance == total && Floor.crew(p, q).isEmpty());
            co.members.put(p.getUUID(), net.indcomplex.business.BizData.OWNER);
            CompoundTag one = new CompoundTag();
            one.putString("role", FabRole.CRYSTAL.id);
            one.putLong("shown", FabRole.CRYSTAL.wage);
            r.check("a hire is paid by the company, not by him", Places.press(p, q, "floor:hire", one).ok() && co.balance == total - FabRole.CRYSTAL.wage && Bank.balance(p) == total);
            r.check("Pay with is as before after the press", java.util.Objects.equals(hadPay, bd.payAs.get(p.getUUID())));
            IndustrialNpc n = Floor.crew(p, q).get(FabRole.CRYSTAL);
            r.check("his wages come from the company", n != null && ("b:" + co.id).equals(Payer.wageAccount(r.server, n)), n == null ? "nobody" : Payer.wageAccount(r.server, n));
            c.biz = other.id;
            r.check("land moved: the new company pays his wages", n != null && ("b:" + other.id).equals(Payer.wageAccount(r.server, n)));
            c.biz = "";
            r.check("land back to him: he pays himself", n != null && ("p:" + p.getUUID()).equals(Payer.wageAccount(r.server, n)));
            c.biz = co.id;
            long had = co.balance, own = Bank.balance(p);
            var paid = Payer.on(p, q, Payer.of(p, q.account), () -> net.indcomplex.campus.Account.charge(p, 40, "check"));
            boolean took = paid != null && paid.bizId().equals(co.id) && co.balance == had - 40;
            if (paid != null) paid.refund(r.server, 40, "check");
            r.check("a purchase there records the company, and the refund goes back to it", took && co.balance == had && Bank.balance(p) == own);
            long was = other.balance;
            r.check("Move money: more than it has takes nothing", !CompanyPage.money(p, "b:" + co.id, other.id, co.balance + 1).ok() && co.balance == had && other.balance == was);
            r.check("Move money moves it once", CompanyPage.money(p, "b:" + co.id, other.id, 25).ok() && co.balance == had - 25 && other.balance == was + 25);
            var money = CompanyPage.groups(p, "b:" + co.id, "MONEY").toString();
            r.check("039: Company bank from a company's page opens on that company", money.contains("cid:\"" + co.id + "\""), money.length() > 300 ? money.substring(money.length() - 300) : money);
            co.members.put(p.getUUID(), net.indcomplex.business.BizData.PARTNER);
            r.check("only an owner can move money out", !CompanyPage.money(p, "b:" + co.id, other.id, 1).ok() && co.balance == had - 25);
            var pages = CompanyPage.groups(p, "b:" + co.id, "STAFF").toString();
            r.check("the company Staff tab lists the facility's crew", pages.contains(q.name) && pages.contains("1 of 5"), pages.length() > 300 ? pages.substring(0, 300) : pages);
            c.biz = "";
            UUID his = c.owner;
            r.check("his land still: the man stays", n != null && !Payer.lost(r.server, n));
            c.owner = new UUID(39, 39);
            r.check("land gone to someone else: he leaves and is not charged to the employer", n != null && Payer.lost(r.server, n));
            c.owner = his;
            if (n != null) {
                FabCrew.note(n);
                reg.crews.get(n.getStringUUID()).putBoolean("gone", true);
                r.check("let go while away: not listed", Floor.crew(p, q).isEmpty() && !Floor.team(p, q, FabRole.Plant.CHIP).containsKey(FabRole.CRYSTAL));
                r.check("and gone before a wage is asked", FabCrew.letGo(n) && n.isRemoved() && !reg.crews.containsKey(n.getStringUUID()));
            }
        } finally {
            for (IndustrialNpc n : Floor.crew(p, mine).values()) { reg.crews.remove(n.getStringUUID()); n.discard(); }
            var seen = reg.last.get(p.getUUID());
            if (seen != null) seen.clear();
            reg.setDirty();
            c.biz = "";
            bd.biz.remove(co.id);
            bd.biz.remove(other.id);
            if (hadPay == null) bd.payAs.remove(p.getUUID()); else bd.payAs.put(p.getUUID(), hadPay);
            bd.setDirty();
        }
    }

    static void register() {
        Checks.add("fabline", FabLineCheck::start);
        // the same line from an empty chest and one press of Buy missing parts: plain material, the crew makes the supplies ...
        Map<String, Integer> chips = new LinkedHashMap<>();
        chips.put("logic", 64); chips.put("power", 32); chips.put("memory", 48); chips.put("processor", 16); chips.put("ai", 8);
        chips.forEach((chip, n) -> {
            Checks.add("fabbuy" + (chip.equals("logic") ? "" : "_" + chip), r -> FabLineCheck.start(r, chip, n, true));
            Checks.add("fabbought_" + chip, r -> FabLineCheck.start(r, chip, n, false));   // ... or the finished supplies, where no crew can make them
        });
        Checks.add("share_line", TwinCheck::start);   // 043 share
        Checks.add("crew_chip", r -> CrewLineCheck.start(r, net.indcomplex.chips.FabRole.Plant.CHIP, "memory_chip"));
        Checks.add("crew_computer", r -> CrewLineCheck.start(r, net.indcomplex.chips.FabRole.Plant.COMPUTER, "laptop"));
        Checks.add("crew_pharma", r -> CrewLineCheck.start(r, net.indcomplex.chips.FabRole.Plant.PHARMA, "vaccine_vials"));
        Checks.add("crew_jet", r -> CrewLineCheck.start(r, net.indcomplex.chips.FabRole.Plant.JET, "turbofan_ti_engine"));
        Checks.add("crew_rocket", r -> CrewLineCheck.start(r, net.indcomplex.chips.FabRole.Plant.ROCKET, "heavy_rocket_engine"));
        Checks.add("crew_sat", r -> CrewLineCheck.start(r, net.indcomplex.chips.FabRole.Plant.SATELLITE, "comms_satellite"));   // 043
        Checks.add("fabstaff", r -> {
            if (!Floor.on()) { r.check("switched off on this server, not run", true); r.done(); return; }
            ServerLevel ow = r.server.overworld();
            BlockPos s = ow.getSharedSpawnPos();
            BlockPos o = new BlockPos(s.getX(), 200, s.getZ());
            ow.getChunk(o.getX() >> 4, o.getZ() >> 4);
            r.after(100, () -> run(r, ow, o));
        });
    }

    private static void run(Checks.Report r, ServerLevel ow, BlockPos o) {
        ServerPlayer p = fake(ow, "floor_owner"), partner = fake(ow, "floor_partner"), stranger = fake(ow, "floor_stranger");
        PropertyData pd = PropertyData.get(ow);
        ConstructData cd = ConstructData.get(ow);
        ShopRegistry reg = ShopRegistry.get(r.server);
        Claim c = new Claim(Claim.Kind.DEED, pd.nextDeed++);
        c.x0 = o.getX() - 24; c.z0 = o.getZ() - 24; c.x1 = o.getX() + 24; c.z1 = o.getZ() + 24;
        c.owner = p.getUUID(); c.ownerName = "floor_owner";
        List<BlockPos> at = List.of(o.offset(-12, 0, 0), o, o.offset(12, 0, 0));
        List<MachineType> types = List.of(MachineType.LITHOGRAPHY_CELL, MachineType.QUALITY_LAB, MachineType.ASSEMBLY_TEST_LINE);
        AABB box = new AABB(o).inflate(30, 8, 30);
        Claim next = new Claim(Claim.Kind.DEED, pd.nextDeed++);
        long hadP = Bank.balance(p), hadQ = Bank.balance(partner);
        try {
            if (!r.check("the air over spawn is empty", BlockPos.betweenClosedStream(o.offset(-18, -1, -8), o.offset(18, 6, 8)).allMatch(ow::isEmptyBlock))) return;
            for (BlockPos b : BlockPos.betweenClosed(o.offset(-18, -1, -8), o.offset(18, -1, 8))) ow.setBlock(b, Blocks.STONE_BRICKS.defaultBlockState(), 2);
            pd.deeds.add(0, c);
            for (int i = 0; i < 3; i++) {
                r.check("placed " + types.get(i).id, DevCommands.place(ow, at.get(i), Direction.SOUTH, types.get(i)));
                if (ow.getBlockEntity(at.get(i)) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
            }
            cd.sites.put(990100, site(p, 990100, "chip_fab_shell", o.getX(), o.getZ(), 225_000, true));
            Places.Place q = Places.find(p, "c:DEED:" + c.id);
            if (!r.check("the place is named after the building", q != null && (q.name.startsWith("Chip Fab at ") || q.name.startsWith("Chip Fab \u00b7 ")) && q.auto && q.kind.equals("Factory"), q == null ? "none" : q.name)) return;
            Places.Place fq = q;
            r.check("039: a fab is listed where one of its machines stands", at.stream().anyMatch(b -> b.getX() == fq.x && b.getZ() == fq.z), q.name);
            cd.sites.put(990101, site(p, 990101, "chip_fab_shell", o.getX() + 4, o.getZ() + 4, 500_000, false));
            q = Places.find(p, q.key);
            r.check("two buildings: the finished one first, + 1 more", (q.name.startsWith("Chip Fab + 1 more at ") || q.name.startsWith("Chip Fab + 1 more \u00b7 ")) && q.buildings.size() == 2 && q.buildings.get(1).endsWith("(under construction)"), q.name);
            cd.sites.get(990100).done = false;
            q = Places.find(p, q.key);
            r.check("nothing finished: it says under construction", q.name.endsWith("(under construction)"), q.name);
            c.business = "My Own Name";
            r.check("a name the player gave stays", Places.find(p, q.key).name.equals("My Own Name"));
            c.business = "";
            cd.sites.remove(990101);
            cd.sites.get(990100).done = true;
            q = Places.find(p, q.key);

            long total = 0;
            for (FabRole role : FabRole.Plant.CHIP.roles()) total += role.wage;
            r.check("five jobs open, the Overview says so", Floor.crew(p, q).isEmpty() && Places.state(p, q, "JOBS", "", true).toString().contains("0 of 5 hired"));
            paying(r, p, q, c, total);
            money(p, 0);
            r.check("no money: every hire button is grey", !ids(p, q).contains("floor:hire") && !ids(p, q).contains("floor:all") && ids(p, q).contains("client:why"), ids(p, q));
            CompoundTag all = new CompoundTag();
            all.putLong("shown", total);
            money(p, total - 1);
            r.check("one dollar short: hire all takes nothing", !Places.press(p, q, "floor:all", all).ok() && Bank.balance(p) == total - 1 && Floor.crew(p, q).isEmpty());

            int wage = FabRole.CRYSTAL.wage;
            money(p, wage);
            CompoundTag one = args(p, q, "floor:hire", 0);
            r.check("one hire pays one day", Places.press(p, q, "floor:hire", one).ok() && Bank.balance(p) == 0 && Floor.crew(p, q).size() == 1);
            money(p, wage);
            r.check("one of each: a second press takes nothing", !Places.press(p, q, "floor:hire", one).ok() && Bank.balance(p) == wage);

            c.partners.put(partner.getUUID(), "floor_partner");
            Places.Place theirs = Places.find(partner, q.key);
            CompoundTag fire = args(p, q, "floor:fire", 0);
            r.check("a partner cannot let the owner's man go", theirs != null && !ids(partner, theirs).contains("floor:fire")
                    && !Places.press(partner, theirs, "floor:fire", fire).ok() && Floor.crew(p, q).size() == 1);
            money(stranger, total);
            r.check("a stranger can neither see, hire nor fire", Places.find(stranger, q.key) == null && !Places.press(stranger, q, "floor:all", all).ok()
                    && !Places.press(stranger, q, "floor:fire", fire).ok() && Bank.balance(stranger) == total && Floor.crew(p, q).size() == 1);
            money(stranger, 0);

            money(p, total - wage + 7);
            CompoundTag rest = args(p, q, "floor:all", 0);
            r.check("hire all pays exactly the other four", Places.press(p, q, "floor:all", rest).ok() && Bank.balance(p) == 7 && Floor.crew(p, q).size() == 5);
            r.check("pressed again it takes nothing", !Places.press(p, q, "floor:all", rest).ok() && Bank.balance(p) == 7);
            IndustrialNpc litho = Floor.crew(p, q).get(FabRole.LITHO), test = Floor.crew(p, q).get(FabRole.TEST);
            r.check("the engineer has the litho cell, the technician the lab and the test line", litho.stations().equals(List.of(at.get(0))) && test.stations().size() == 2,
                    litho.stations() + " / " + test.stations());

            List<IndustrialNpc> five = new ArrayList<>(Floor.crew(p, q).values());
            r.check("no two of the crew stand in one spot", five.stream().allMatch(x -> five.stream().allMatch(y -> x == y || x.distanceToSqr(y) > 1)),
                    five.stream().map(x -> x.blockPosition().toShortString()).toList());
            r.check("no order button for a partner, and the press is refused", !Floor.orders(partner, theirs).toString().contains("floor:make")
                    && !Places.press(partner, theirs, "floor:make", args(p, q, "floor:make", 0)).ok());
            IndustrialNpc handler = Floor.crew(p, q).get(FabRole.HANDLER);
            handler.assign(at.get(0), ow);
            r.check("a clipboard click leaves the Material Handler carrying", handler.carriesForOrders());

            // land bought next to the fab afterwards: the same crew, nobody hired twice
            next.x0 = c.x1 + 1; next.x1 = c.x1 + 16; next.z0 = c.z0; next.z1 = c.z1; next.owner = c.owner; next.ownerName = c.ownerName;
            pd.deeds.add(1, next);
            Places.Place beside = Places.find(p, "c:DEED:" + next.id);
            money(p, total + 7);
            r.check("land bought next to it shows the same crew and takes nothing", beside != null && Floor.crew(p, beside).size() == 5
                    && !Places.press(p, beside, "floor:all", all).ok() && Bank.balance(p) == total + 7 && FabCrew.worksAt(handler, c.x1 + 10, c.z0, c.x1 + 12, c.z1));
            pd.deeds.remove(next);
            money(p, 7);

            // a saved task of a machine that is not loaded (after a restart) is kept
            ShopRegistry.Rec away = new ShopRegistry.Rec();
            away.pos = o.offset(20000, 0, 0); away.owner = p.getUUID();
            IndustrialNpc film = Floor.crew(p, q).get(FabRole.FILM);
            reg.recs.put(away.key(), away);
            FabCrew.site(film, c.x0, c.z0, away.pos.getX(), c.z1);
            CompoundTag jobs = new CompoundTag(), one1 = new CompoundTag();
            one1.putString("OrderRan", "x"); one1.putString("OrderPrev", "y");
            jobs.put(Long.toString(away.pos.asLong()), one1);
            film.getPersistentData().put("FabJobs", jobs);
            FabCrew.work(film, ow);
            r.check("the saved task of an unloaded machine is kept", !ow.hasChunkAt(away.pos)
                    && film.getPersistentData().getCompound("FabJobs").getCompound(Long.toString(away.pos.asLong())).getString("OrderPrev").equals("y"),
                    film.getPersistentData().getCompound("FabJobs"));
            film.getPersistentData().remove("FabJobs");
            reg.recs.remove(away.key());
            FabCrew.site(film, c.x0, c.z0, c.x1, c.z1);

            CompoundTag make = args(p, q, "floor:make", 0);
            r.check("a chip can be ordered from the page", Places.press(p, q, "floor:make", make).ok()
                    && OrderManager.get(r.server).orders(p.getUUID()).stream().anyMatch(x -> !x.state.over()));
            r.check("the Overview shows it", Places.state(p, q, "JOBS", "", true).toString().contains("Waiting: Order"));
            for (var x : OrderManager.get(r.server).orders(p.getUUID())) if (!x.state.over()) OrderManager.get(r.server).cancel(x.id);
            StringBuilder prices = new StringBuilder();
            for (String id : List.of("logic_chip", "power_chip", "memory_chip", "processor_chip", "ai_chip"))
                prices.append(id).append(" $").append(net.indcomplex.economy.Prices.base(net.indcomplex.economy.Prices.ind(id))).append(", ");
            r.check("chip list prices: " + prices + "crew $" + total + " a day", true);

            CompoundTag saved = new CompoundTag();
            test.saveWithoutId(saved);
            IndustrialNpc again = net.indcomplex.world.World.NPC.get().create(ow);
            again.load(saved);
            r.check("saved and loaded: role, boss and fab stay", again.role().equals("fab_test") && again.owner().equals(p.getUUID()) && FabCrew.worksAt(again, c.x0, c.z0, c.x1, c.z1));

            money(p, 0);
            r.check("the owner lets one go", Places.press(p, q, "floor:fire", fire).ok() && Floor.crew(p, q).size() == 4);

            for (BlockPos b : at) reg.recs.remove(ow.dimension().location() + "|" + b.asLong());
            IndustrialNpc left = Floor.crew(p, q).get(FabRole.TEST);
            Places.Place bare = Places.find(p, q.key);
            r.check("machines gone: no wage is due and the crew can still be let go", !FabCrew.hasMachine(left) && ids(p, bare).contains("floor:fire")
                    && Places.press(p, bare, "floor:fire", args(p, bare, "floor:fire", 0)).ok() && Floor.crew(p, bare).size() == 3, ids(p, bare));
        } finally {
            for (IndustrialNpc n : ow.getEntitiesOfClass(IndustrialNpc.class, box)) n.discard();
            for (BlockPos b : BlockPos.betweenClosed(o.offset(-18, -1, -8), o.offset(18, 6, 8))) if (!ow.isEmptyBlock(b)) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
            for (BlockPos b : at) reg.recs.remove(ow.dimension().location() + "|" + b.asLong());
            reg.setDirty();
            cd.sites.remove(990100);
            cd.sites.remove(990101);
            pd.deeds.remove(c);
            pd.deeds.remove(next);
            money(p, hadP);
            money(partner, hadQ);
            r.done();
        }
    }
}
