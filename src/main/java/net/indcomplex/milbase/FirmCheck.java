/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.business.BizData;
import net.indcomplex.company.CompanyData;
import net.indcomplex.company.CompanyOps;
import net.indcomplex.company.CompanyTypes;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Days;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.EconData;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.garrison.Tier;
import net.indcomplex.hq.my.Line;
import net.indcomplex.hq.my.Lines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** "indc check milfirm": founding a security company, its two contracts to the dollar, and its page in My Company. */
final class FirmCheck {
    private FirmCheck() {}
    private static final UUID ME = new UUID(0x3117F12AL, 1), OTHER = new UUID(0x3117F12AL, 2);

    static void register() { Checks.add("milfirm", FirmCheck::run); }

    private static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        ServerLevel ow = s.overworld();
        if (!r.check("the lane is on", MilBase.on())) { r.done(); return; }
        ServerPlayer p = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(ME, "FirmCheck"));
        BizData bd = BizData.get(s);
        CompanyData cd = CompanyData.get(s);
        EconData ed = EconData.get(s);
        BaseData d = BaseData.get(s);
        long had = Hooks.balance.balance(p), day = Days.of(ow);
        List<HiredGuard> guards = new ArrayList<>();
        List<String> made = new ArrayList<>();
        List<String> posts = new ArrayList<>();
        BlockPos at = new BlockPos(8, ow.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 8, 8), 8);
        BlockPos stood = p.blockPosition();
        try {
            Hooks.deposit.deposit(p, 10_000, "check");
            r.check("the kind is in the list and has no goods orders", CompanyTypes.exists(MilCompany.TYPE) && CompanyTypes.byId(MilCompany.TYPE).items().isEmpty());
            r.check("no security company, no contract, and he is told where to found one", Contracts.accept(p, "", "s:x:1").say().contains("Found your security company"));
            String no = CompanyOps.register(ed, bd, cd, ME, "FirmCheck", "Check Guard One", 0, MilCompany.TYPE, day);
            if (!r.check("founded with a name of his own", no == null && Contracts.firms(s, ME).size() == 1, no)) return;
            BizData.Biz a = Contracts.firms(s, ME).get(0);
            made.add(a.id);
            CompanyOps.register(ed, bd, cd, ME, "FirmCheck", "Check Guard Two", 0, MilCompany.TYPE, day);
            BizData.Biz b = Contracts.firms(s, ME).stream().filter(x -> x != a).findFirst().orElseThrow();
            made.add(b.id);
            Line line = Lines.get("base");
            r.check("Bases is in My Company for this company only", line != null && line.runs(p, "b:" + a.id) && !line.runs(p, "p:" + ME));

            List<Contracts.Offer> offers = Contracts.offers(p);
            r.check("offers hold still for the day, 1 to 6 guards", offers.equals(Contracts.offers(p)) && offers.stream().anyMatch(o -> o.kind().equals("standby"))
                    && offers.stream().allMatch(o -> o.guards() >= 1 && o.guards() <= Contracts.MAX_GUARDS), offers.stream().map(Contracts.Offer::id).toList());
            Contracts.Offer two = offers.stream().filter(o -> o.kind().equals("standby") && o.guards() == 2).findFirst().orElse(null);
            if (!r.check("a nation asks for two guards", two != null)) return;
            r.check("an offer nobody made is refused", !Contracts.accept(p, a.id, "s:nobody:6").ok());
            r.check("accepted", Contracts.accept(p, a.id, two.id()).ok() && Contracts.standby(s, a.id).getInt("n") == 2);
            r.check("one standby contract per company", !Contracts.accept(p, a.id, two.id()).ok());
            r.check("a second company may have its own", Contracts.accept(p, b.id, two.id()).ok());

            int[] tiers = {Tier.ROOKIE.ordinal(), Tier.TRAINED.ordinal(), Tier.TRAINED.ordinal(), Tier.ELITE.ordinal(), Tier.TRAINED.ordinal()};
            for (int i = 0; i < tiers.length; i++) {
                HiredGuard g = HiredGuard.create(ow, at.offset(i * 2, 0, 0), i == 4 ? OTHER : ME, tiers[i], null);
                if (g == null) continue;
                guards.add(g);
                GarrisonData.get(ow).note(g.getUUID(), g);
                BaseData.Post x = new BaseData.Post();
                x.staff = g.getUUID(); x.owner = g.ownerId(); x.at = g.blockPosition(); x.facing = Direction.SOUTH;
                String key = "b:check@" + i + ",0/guard";
                posts.add(key);
                d.posts.put(key, x);
            }
            if (!r.check("five test guards stand", guards.size() == 5)) return;
            d.posts.get(posts.get(3)).at = at.offset(200, 0, 0);
            Contracts.stand(s, a.id, day); Contracts.stand(s, a.id, day); Contracts.stand(s, b.id, day);
            CompoundTag seenA = Contracts.standby(s, a.id).getCompound("seen"), seenB = Contracts.standby(s, b.id).getCompound("seen");
            r.check("a rookie, a stranger's guard and one away from his post do not count", seenA.size() == 2 && seenA.contains(guards.get(1).getUUID().toString()) && seenA.contains(guards.get(2).getUUID().toString()), seenA);
            r.check("one guard is never counted for two companies", seenB.isEmpty(), seenB);
            d.posts.get(posts.get(3)).at = guards.get(3).blockPosition();
            guards.get(3).addOwedDays(1);
            Contracts.stand(s, b.id, day);
            r.check("an unpaid guard does not count", Contracts.standby(s, b.id).getCompound("seen").isEmpty());
            long was = a.balance;
            Contracts.stand(s, a.id, day);
            r.check("nothing is paid before the day is over", a.balance == was);
            Contracts.stand(s, a.id, day + 1);
            long wages = 2L * Tier.TRAINED.wage, paid = a.balance - was;
            r.check("70% of two trained wages, to the company, below the wages", paid == wages * 70 / 100 && paid == 420 && paid < wages, "paid $" + paid + " of $" + wages);
            Contracts.stand(s, a.id, day + 1);
            r.check("the same day is not paid twice", a.balance - was == paid);
            HolderLookup.Provider reg = ow.registryAccess();
            BaseData back = BaseData.load(d.save(new CompoundTag(), reg), reg);
            r.check("the contract survives a save", back.contracts.get(a.id).getCompound("standby").getInt("left") == 2 && back.contracts.get(a.id).getLong("earned") == paid);
            Contracts.stand(s, a.id, day + 2); Contracts.stand(s, a.id, day + 3);
            r.check("three days, then it is over", Contracts.standby(s, a.id).isEmpty() && Contracts.earned(s, a.id) == a.balance - was && a.balance - was == 3 * paid, "$" + (a.balance - was));
            long bWas = b.balance;
            Contracts.stand(s, b.id, day + 1);
            r.check("a day nobody stood ready pays nothing", b.balance == bWas && Contracts.standby(s, b.id).getInt("left") == 2);
            r.check("given up", Contracts.drop(p, b.id, "standby").ok() && Contracts.standby(s, b.id).isEmpty() && !Contracts.drop(p, b.id, "standby").ok());

            // patrol, from the first place on
            CompoundTag run = new CompoundTag(), mine = new CompoundTag();
            run.putString("firm", a.id); run.putString("name", "Test town"); run.putInt("next", 0); run.putLong("until", ow.getGameTime() + 1000);
            run.putLongArray("pts", Contracts.places(at).stream().mapToLong(BlockPos::asLong).toArray());
            mine.put("run", run);
            d.contracts.put("p:" + ME, mine);
            p.moveTo(at.getX(), at.getY(), at.getZ());
            guards.get(1).orderFollow();
            r.check("only his own guards on Follow count", Contracts.following(ow, p) == 1, Contracts.following(ow, p));
            Contracts.reached(p, 1);
            r.check("one guard is not enough", Contracts.patrol(s, ME).getInt("next") == 0);
            guards.get(2).orderFollow();
            r.check("two follow", Contracts.following(ow, p) == 2, Contracts.following(ow, p));
            was = a.balance;
            Contracts.reached(p, 2); Contracts.reached(p, 2);
            r.check("two places done, not paid yet", Contracts.patrol(s, ME).getInt("next") == 2 && a.balance == was);
            Contracts.reached(p, 2); Contracts.reached(p, 2);
            r.check("the third place pays once", a.balance - was == Contracts.PATROL_PAY && Contracts.patrol(s, ME).isEmpty() && Contracts.patrolledToday(s, ME), "$" + (a.balance - was));
            r.check("no second patrol today for the other company either", Contracts.cards(p, b.id).stream().noneMatch(c -> c.kind().equals("patrol") && c.state().equals("offer")));

            for (Line.Page page : Line.Page.values()) { var rows = line.rows(p, "b:" + a.id, page); r.check("My Company page " + page.label + " has rows", page == Line.Page.NEEDS || !rows.isEmpty(), rows.size() + " rows"); }
            r.check("an outsider gets nothing", line.rows(FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(OTHER, "FirmCheck2")), "b:" + a.id, Line.Page.STAFF).isEmpty());
            Contracts.closed(d, a.id);
            r.check("a closed company leaves no contract behind", !d.contracts.containsKey(a.id));
        } finally {
            for (String k : posts) d.posts.remove(k);
            for (HiredGuard g : guards) g.dismiss();
            for (String id : made) { d.contracts.remove(id); bd.memberOf.values().removeIf(id::equals); bd.biz.remove(id); cd.forget(id); }
            d.contracts.remove("p:" + ME);
            d.setDirty(); bd.setDirty();
            p.moveTo(stood.getX(), stood.getY(), stood.getZ());
            long now = Hooks.balance.balance(p);
            if (now > had) Hooks.charge.charge(p, now - had, "check"); else if (now < had) Hooks.deposit.deposit(p, had - now, "check");
            r.done();
        }
    }
}
