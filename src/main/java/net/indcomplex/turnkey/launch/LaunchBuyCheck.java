/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.launch;

import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.oil.site.OilPlots;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.install.Install;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

/** 043: /indc check launch_buy. Which land is offered, and that money moves once, at the price shown, and comes back whole. */
final class LaunchBuyCheck {
    private LaunchBuyCheck() {}
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-00000043c001");
    private static final long GIVEN = 500_000_000L;
    private static final int X = 6000, Z = -9000;

    private static Claim claim(int id, int x0, int z0, int x1, int z1) {
        Claim c = new Claim(Claim.Kind.DEED, id);
        c.owner = ID; c.x0 = x0; c.z0 = z0; c.x1 = x1; c.z1 = z1;
        return c;
    }
    private static CompoundTag ask(String land, String... flips) {
        CompoundTag d = new CompoundTag();
        d.putString("land", land);
        ListTag f = new ListTag();
        for (String s : flips) f.add(StringTag.valueOf(s));
        d.put("flips", f);
        return d;
    }

    static void init() {
        addon();
        Checks.add("launch_buy", r -> {
            ServerLevel lv = r.server.overworld();
            ServerPlayer p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "LaunchBuyer"));
            PropertyData props = PropertyData.get(lv);
            ConstructData cd = ConstructData.get(lv);
            CampusData cam = CampusData.get(r.server);
            long had = Bank.balance(p);
            Bank.pay(r.server, ID, GIVEN, "Self check");
            if (!r.check("there are oil plots to try", !OilPlots.all().isEmpty())) { r.done(); return; }
            OilPlots.Rect o = OilPlots.all().get(0).box();
            int side = LandSize.M.side;
            Claim oil = claim(-4301, o.x0(), o.z0(), o.x1(), o.z1()), good = claim(-4302, X, Z, X + side - 1, Z + side - 1),
                    built = claim(-4303, X + 1000, Z, X + 999 + side, Z + side - 1), small = claim(-4304, X, Z + 1000, X + 95, Z + 1095);
            List<Claim> mine = List.of(oil, good, built, small);
            props.deeds.addAll(mine);
            ConstructData.Site s = new ConstructData.Site();
            s.id = cd.nextId++; s.owner = ID; s.what = "warehouse"; s.done = true; s.cx = X + 1020; s.cz = Z + 20;
            s.x0b = X + 1010; s.z0b = Z + 10; s.x1b = X + 1030; s.z1b = Z + 30;
            cd.sites.put(s.id, s);
            LaunchLand.forget();
            Runnable end = () -> {
                for (Order x : List.copyOf(cam.orders.values())) if (ID.equals(x.account.player())) { cam.orders.remove(x.id); LaunchData.get(r.server).plans.remove(x.id); }
                cam.setDirty();
                props.deeds.removeIf(c -> ID.equals(c.owner));
                cd.sites.remove(s.id); cd.setDirty();
                LaunchLand.forget();
                long extra = Bank.balance(p) - had;
                if (extra > 0) EconData.get(r.server).add(ID, -extra, "Self check", Bank.day(r.server));
                r.done();
            };
            r.check("the old rule did offer the oil plot (so this check can see the fault)", oil.x1 - oil.x0 + 1 >= side && oil.z1 - oil.z0 + 1 >= side && Campus.orderOn(r.server, oil.kind, oil.id) == null);
            r.check("an oil plot is refused", LaunchLand.why(lv, oil).equals(LaunchLand.OIL), LaunchLand.why(lv, oil));
            r.check("land with a building is refused", LaunchLand.why(lv, built).equals(LaunchLand.BUILT), LaunchLand.why(lv, built));
            r.check("small land is refused", LaunchLand.why(lv, small).equals(LaunchLand.SMALL), LaunchLand.why(lv, small));
            LaunchLand.choice(p);
            net.indcomplex.landsale.Land.quote(p, LandSize.M, good.x0 + 2500, good.z0 + 2500);   // starts the look at the ground
            LaunchLand.things(lv, net.indcomplex.landsale.Land.quote(p, LandSize.M, good.x0 + 2500, good.z0 + 2500).area(), q -> false, false);
            r.after(200, () -> {
                try { run(r, p, lv, cam, oil, good); } catch (Throwable e) { net.indcomplex.IndComplex.LOG.error("[launch] self check", e); r.check("no error", false, e); }
                end.run();
            });
        });
    }

    /** /indc check launch_addon: the Anvil pad on ground the builders reserved and painted. It was paid and then never built. */
    static void addon() {
        Checks.add("launch_addon", r -> {
            r.limit(60_000);
            ServerLevel lv = r.server.overworld();
            ServerPlayer p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "LaunchBuyer"));
            ConstructData cd = ConstructData.get(lv);
            CampusData cam = CampusData.get(r.server);
            Claim c = claim(-4305, X, Z + 3000, X + LandSize.M.side - 1, Z + 2999 + LandSize.M.side);
            int cx = c.x0 + 130, cz = c.z0 + 60, floor = lv.getChunk(cx >> 4, cz >> 4).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, cx & 15, cz & 15);
            var plan = net.indcomplex.campus.Builds.piece(lv, "launch_ground", 0, 0, 0, cx, cz, floor);
            if (!r.check("the reserved ground can be planned", plan != null)) { r.done(); return; }
            long had = Bank.balance(p);
            Bank.pay(r.server, ID, GIVEN, "Self check");
            PropertyData.get(lv).deeds.add(c);
            ConstructData.Site s = new ConstructData.Site();
            s.id = cd.nextId++; s.owner = ID; s.what = "launch_ground"; s.done = true; s.cx = cx; s.cz = cz; s.floorY = floor;
            s.x0b = plan.x0; s.z0b = plan.z0; s.x1b = plan.x1; s.z1b = plan.z1;
            plan.blocks.forEach((q, b) -> { lv.setBlock(q, b, 2); if (!b.isAir()) { s.pos.add(q.immutable()); s.state.add(b); } });
            cd.sites.put(s.id, s);
            long paint = s.state.stream().filter(b -> b.getBlock().getDescriptionId().endsWith("_concrete")).count();
            r.check("the ground is painted (so this check can see the fault)", paint > 100, paint);
            CompoundTag d = new CompoundTag();
            d.putInt("site", s.id);
            String say = LaunchOrder.act(p, "anvil", d);
            Order o = Campus.orderOn(r.server, c.kind, c.id);
            Runnable end = () -> {
                if (o != null) { cam.orders.remove(o.id); LaunchData.get(r.server).plans.remove(o.id); Install.sweepNow(r.server); }
                cam.setDirty();
                PropertyData.get(lv).deeds.remove(c);
                cd.sites.values().removeIf(x -> ID.equals(x.owner)); cd.setDirty();
                long extra = Bank.balance(p) - had;
                if (extra > 0) EconData.get(r.server).add(ID, -extra, "Self check", Bank.day(r.server));
                r.done();
            };
            if (!r.check("the survey starts", o != null, say)) { end.run(); return; }
            r.server.tickRateManager().requestGameToSprint(40_000);
            addonStep(r, p, lv, o, s, end, 0);
        });
    }
    private static void addonStep(Checks.Report r, ServerPlayer p, ServerLevel lv, Order o, ConstructData.Site g, Runnable end, int n) {
        r.after(100, () -> {
            if (o.state == Order.State.REVIEW) {
                CompoundTag pay = new CompoundTag();
                pay.putInt("order", o.id); pay.putBoolean("tall", true); pay.putString("tab", "mine"); pay.putString("sel", "o" + o.id);
                CompoundTag seen = LaunchOrder.state(p, "refresh", pay).getCompound("site");
                pay.putLong("shown", seen.getLong("total") + seen.getLong("equipment"));
                // a hut put up after the measuring: over 24 blocks where the pad goes
                long had = Bank.balance(p);
                List<net.minecraft.core.BlockPos> hut = new java.util.ArrayList<>();
                for (var sl : o.slots) {
                    var pl = !sl.kind.equals("building") ? null : net.indcomplex.campus.Builds.piece(lv, sl.piece, sl.tier, sl.style, sl.rot, sl.cx, sl.cz, sl.floorY);
                    if (pl != null) for (var e : pl.blocks.entrySet())
                        if (hut.size() < 30 && e.getKey().getY() > pl.floorY && !e.getValue().isAir() && lv.getBlockState(e.getKey()).isAir()) hut.add(e.getKey().immutable());
                }
                for (var q : hut) lv.setBlock(q, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(), 2);
                String no = LaunchOrder.act(p, "pay", pay);
                r.check("a hut where the pad goes: nothing is paid, and it says where", hut.size() == 30 && Bank.balance(p) == had && o.state == Order.State.REVIEW && no.contains("30 blocks are in the way"), no);
                for (var q : hut) lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                int own = 0;
                while (!g.state.get(own).getBlock().getDescriptionId().endsWith("_concrete")) own++;
                lv.setBlock(g.pos.get(own), net.minecraft.world.level.block.Blocks.RED_CONCRETE.defaultBlockState(), 2);
                String paid = LaunchOrder.act(p, "pay", pay);
                boolean his = lv.getBlockState(g.pos.get(own)).is(net.minecraft.world.level.block.Blocks.RED_CONCRETE);
                r.check("the pad is paid", o.state == Order.State.ACTIVE, paid);
                r.check("a block he changed himself is left alone", his);
                lv.setBlock(g.pos.get(own), g.state.get(own), 2);   // one more left for the heal of an order that is stuck already
            }
            boolean built = ConstructData.get(lv).sites.values().stream().anyMatch(x -> ID.equals(x.owner) && x.what.equals("launch_anvil") && x.done);
            boolean stuck = o.waiting.contains("in the way");
            if (built || stuck || n > 380 || o.state == Order.State.CANCELLED) {
                r.check("the Anvil pad gets built on it", built, o.state + ", " + o.stage + ": " + o.waiting);
                end.run();
            } else addonStep(r, p, lv, o, g, end, n + 1);
        });
    }

    /** A plain house: planks, a door and a bed, no chest and no machine. */
    private static void house(Checks.Report r, ServerPlayer p, ServerLevel lv, Claim good) {
        int x = good.x0 + 40, z = good.z0 + 40, y = lv.getChunk(x >> 4, z >> 4).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1;
        List<net.minecraft.core.BlockPos> put = new java.util.ArrayList<>();
        for (int i = 0; i < 27; i++) put.add(new net.minecraft.core.BlockPos(x + i % 3, y + i / 9, z + i / 3 % 3));
        for (var q : put) lv.setBlock(q, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(), 2);
        r.check("the old look did not see the house (so this check can see the fault)", net.indcomplex.landsale.ChunkLook.forSale(lv, LaunchLand.square(good), q -> false, false).hits().isEmpty());
        LaunchLand.forget();
        String why = LaunchLand.things(lv, good, true);
        r.check("a plain house on it: refused, with the place", why.contains("27 blocks") && why.contains("Oak Planks"), why);
        LaunchLand.Choice ch = LaunchLand.choice(p);
        r.check("and the land is not offered or chosen", !ch.ok().contains(good) && LaunchLand.standing(p, ch) == null, ch.hidden() + " / " + LaunchLand.underHim(p, ch));
        String say = LaunchOrder.act(p, "survey", ask("own:" + good.id));
        r.check("sent by hand it is refused too", say.contains("27 blocks"), say);
        var chunk = lv.getChunk(x >> 4, z >> 4);
        var file = LaunchLook.saved(net.minecraft.world.level.chunk.storage.ChunkSerializer.write(lv, chunk));
        r.check("the same house is read from a saved chunk", file.size() > 0 && file.equals(LaunchLook.loaded(chunk)), file.size());
        for (var q : put) lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        LaunchLand.forget();
        why = LaunchLand.things(lv, good, true);
        r.check("house gone: the land is free again", why.isEmpty() || why.equals(LaunchLand.WAIT), why);
        LaunchLand.forget();
    }
    /** The Equipment page: nothing is bought without the price that was on the screen. */
    private static void equipment(Checks.Report r, ServerPlayer p, ServerLevel lv, Order o) {
        var t = Install.targets(p).stream().filter(x -> x.order() == o.id && x.piece().equals("launch_heron")).findFirst().orElse(null);
        if (!r.check("the ordered building is on the Equipment page", t != null)) return;
        CompoundTag pack = net.indcomplex.turnkey.install.InstallNet.page(p, t.key(), true).getList("packs", 10).getCompound(0);
        long before = Bank.balance(p), price = pack.getLong("list") + pack.getLong("fee");
        CompoundTag d = new CompoundTag();
        d.putString("key", t.key()); d.putString("set", pack.getString("set")); d.putBoolean("gens", true);
        String a = net.indcomplex.turnkey.install.InstallNet.answer(p, "pack", d);
        d.putLong("shown", price - 1);
        String b = net.indcomplex.turnkey.install.InstallNet.answer(p, "pack", d);
        r.check("Buy all with no price or another price: nothing is paid", price > 0 && Bank.balance(p) == before && a.contains("changed") && b.contains("changed"), a + " / " + b);
        CompoundTag spot = new CompoundTag();
        spot.putString("key", t.key());
        for (var s : net.indcomplex.turnkey.install.InstallNet.page(p, t.key(), true).getList("spots", 10)) if (((CompoundTag) s).getString("state").equals("empty")) spot.putString("spot", ((CompoundTag) s).getString("id"));
        a = net.indcomplex.turnkey.install.InstallNet.answer(p, "buy", spot);
        r.check("Buy with no price: nothing is paid", spot.contains("spot") && Bank.balance(p) == before && a.contains("changed"), a);
        d.putLong("shown", price);
        a = net.indcomplex.turnkey.install.InstallNet.answer(p, "pack", d);
        r.check("Buy all takes exactly the price on the page", before - Bank.balance(p) == price, a + " " + (before - Bank.balance(p)) + " of " + price);
        for (var s : net.indcomplex.turnkey.install.InstallNet.page(p, t.key(), true).getList("spots", 10)) {
            CompoundTag c = (CompoundTag) s, back = new CompoundTag();
            if (!c.getString("state").equals("ordered")) continue;
            back.putInt("line", c.getInt("line"));
            net.indcomplex.turnkey.install.InstallNet.answer(p, "refund", back);
        }
        r.check("and comes back in full", Bank.balance(p) == before, before - Bank.balance(p));
    }
    /** Somebody pays with a company's money and may only spend so much at a time. */
    private static Order company(Checks.Report r, ServerPlayer p, CampusData cam, Order o, CompoundTag pay, long cost) {
        var bd = net.indcomplex.business.BizData.get(r.server);
        var b = new net.indcomplex.business.BizData.Biz();
        b.id = "launch_check"; b.name = "Launch Check"; b.balance = 2 * cost;
        b.members.put(ID, net.indcomplex.business.BizData.PARTNER);
        String was = bd.payAs.get(ID);
        bd.biz.put(b.id, b); bd.payAs.put(ID, b.id);
        long own = Bank.balance(p);
        Order twin = Order.load(o.save());
        try {
            b.members.put(ID, net.indcomplex.business.BizData.PARTNER); b.limit.put(ID, cost - 1);
            String say = LaunchOrder.act(p, "pay", pay);
            r.check("a partner one dollar over his limit: nothing is paid", b.balance == 2 * cost && o.state == Order.State.REVIEW && say.contains("Nothing was paid"), say);
            b.members.put(ID, net.indcomplex.business.BizData.EMPLOYEE);
            say = LaunchOrder.act(p, "pay", pay);
            r.check("an employee over his limit: nothing is paid", b.balance == 2 * cost && o.state == Order.State.REVIEW, say);
            // the same order again, inside the limit: a copy, so the check below still has an unpaid one
            var plan = LaunchData.get(r.server).plans.get(o.id);
            b.members.put(ID, net.indcomplex.business.BizData.PARTNER); b.limit.put(ID, cost);
            say = LaunchOrder.act(p, "pay", pay);
            r.check("inside the limit: the company pays the whole price once", b.balance == cost && o.state == Order.State.ACTIVE && Campus.stillNeeded(o) == 0, say + " " + b.balance);
            Campus.cancel(p, o.id);
            Install.sweepNow(r.server);
            r.check("cancelled: all of it is back with the company", b.balance == 2 * cost && Bank.balance(p) == own, b.balance + " of " + 2 * cost);
            cam.orders.put(twin.id, twin);
            LaunchData.get(r.server).plans.put(twin.id, plan);
            return twin;
        } finally {
            bd.biz.remove(b.id);
            if (was == null) bd.payAs.remove(ID); else bd.payAs.put(ID, was);
            bd.setDirty();
        }
    }
    /** Another player asks to drop this order. */
    private static void drop(Checks.Report r, ServerLevel lv, Order o) {
        ServerPlayer other = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(UUID.fromString("00000000-0000-0000-0000-00000043c002"), "LaunchOther"));
        CompoundTag d = new CompoundTag();
        d.putInt("order", o.id);
        String say = LaunchOrder.act(other, "drop", d);
        r.check("somebody else cannot drop the order or its equipment list", LaunchData.get(r.server).plans.containsKey(o.id) && CampusData.get(r.server).orders.containsKey(o.id), say);
    }

    private static void run(Checks.Report r, ServerPlayer p, ServerLevel lv, CampusData cam, Claim oil, Claim good) {
        p.setPos(good.x0 - 500, 80, good.z0);
        LaunchLand.Choice ch = LaunchLand.choice(p);
        r.check("only the free plot is offered", ch.ok().equals(List.of(good)) && ch.checking().isEmpty(), ch.ok().size() + " offered, " + ch.checking().size() + " unread, " + ch.hidden());
        r.check("standing on none of them, none is chosen", LaunchLand.standing(p, ch) == null);
        p.setPos((oil.x0 + oil.x1) / 2.0, 80, (oil.z0 + oil.z1) / 2.0);
        r.check("standing on the oil plot, none is chosen", LaunchLand.standing(p, LaunchLand.choice(p)) == null);
        p.setPos(good.x0 + 50, 80, good.z0 + 50);
        r.check("standing on the free plot, it is chosen", LaunchLand.standing(p, LaunchLand.choice(p)) == good);

        house(r, p, lv, good);
        long before = Bank.balance(p);
        int orders = cam.orders.size();
        String a = LaunchOrder.act(p, "survey", ask("")), b = LaunchOrder.act(p, "survey", ask("own:" + oil.id));
        r.check("no land picked: nothing is ordered", a.equals("Pick your land first."), a);
        r.check("the oil plot sent by hand is refused", b.contains("oil plot"), b);
        CompoundTag buy = ask("here");
        int lx = good.x0 + 2500, lz = good.z0 + 2500;
        buy.putInt("lx", lx); buy.putInt("lz", lz);
        var q = net.indcomplex.landsale.Land.quote(p, LandSize.M, lx, lz);
        if (r.check("free land can be bought here", q.ok(), q.ok() ? "" : q.refusals().get(0).say())) {
            buy.putLong("shown", q.price() + 1);
            LaunchOrder.act(p, "survey", buy);
            r.check("another price than shown: no land is bought", Bank.balance(p) == before);
            buy.putLong("shown", q.price());
            String say = LaunchOrder.act(p, "survey", buy);
            r.check("buying land takes its price and nothing else", before - Bank.balance(p) == q.price(), say + " " + (before - Bank.balance(p)) + " of " + q.price());
            before = Bank.balance(p);
        }
        orders = cam.orders.size();
        // an own plot, no engine test area, with the optional second tank
        String say = LaunchOrder.act(p, "survey", ask("own:" + good.id, "launch_test", "launch_heron/propellant_tank+"));
        Order o = Campus.orderOn(r.server, good.kind, good.id);
        if (!r.check("own land: the survey starts", o != null && cam.orders.size() == orders + 1, say)) return;
        r.check("the survey costs nothing", Bank.balance(p) == before);
        r.check("what he did not tick is not in the order", o.slots.stream().noneMatch(x -> x.piece.equals("launch_test")) && o.slots.stream().anyMatch(x -> x.piece.equals("launch_heron")));
        r.check("the total is the sum of the parts", o.total == o.slots.stream().mapToLong(x -> x.price).sum() && o.total > 0, o.total);
        CompoundTag pay = new CompoundTag();
        pay.putInt("order", o.id); pay.putBoolean("tall", true); pay.putString("tab", "mine"); pay.putString("sel", "o" + o.id);
        o.state = Order.State.REVIEW;   // the crew's measuring is not part of this check
        CompoundTag seen = LaunchOrder.state(p, "refresh", pay).getCompound("site");
        long cost = seen.getLong("total") + seen.getLong("equipment");
        r.check("the page shows buildings and equipment", seen.getLong("total") == o.total && seen.getLong("equipment") > 0, cost);
        pay.putLong("shown", cost - 1);
        LaunchOrder.act(p, "pay", pay);
        r.check("another price than shown: nothing is paid", Bank.balance(p) == before && o.state == Order.State.REVIEW);
        equipment(r, p, lv, o);
        pay.putLong("shown", cost);
        o = company(r, p, cam, o, pay, cost);
        drop(r, lv, o);
        EconData.get(r.server).add(ID, -(before - cost + 1), "Self check", Bank.day(r.server));
        String poor = LaunchOrder.act(p, "pay", pay);
        r.check("one dollar short: nothing is paid", Bank.balance(p) == cost - 1 && o.state == Order.State.REVIEW, poor);
        Bank.pay(r.server, ID, before - cost + 1, "Self check");
        r.check("the test money is right again", Bank.balance(p) == before);
        String paid = LaunchOrder.act(p, "pay", pay);
        r.check("one payment takes exactly the price shown", before - Bank.balance(p) == cost && o.state == Order.State.ACTIVE, paid + " " + (before - Bank.balance(p)) + " of " + cost);
        r.check("nothing more is needed for the buildings", Campus.stillNeeded(o) == 0 && o.siteAccount == o.total, Campus.stillNeeded(o));
        r.check("the equipment waits for its buildings", Install.waiting(r.server, o) == 7, Install.waiting(r.server, o));
        LaunchOrder.act(p, "pay", pay);
        r.check("pressing again pays nothing", before - Bank.balance(p) == cost);
        Campus.cancel(p, o.id);
        Install.sweepNow(r.server);
        r.check("cancelling gives everything back", Bank.balance(p) == before, before - Bank.balance(p));
        r.check("no equipment is left waiting", Install.waiting(r.server, o) == 0);
    }
}
