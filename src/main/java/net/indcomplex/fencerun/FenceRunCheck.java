/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fencerun;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.ManageData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.security.SecItems;
import net.indcomplex.underworld.Fac;
import net.indcomplex.underworld.Fences;
import net.indcomplex.underworld.Hot;
import net.indcomplex.underworld.UwData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** /indc check fencerun: a made-up player, cleaned up afterwards. */
final class FenceRunCheck {
    private FenceRunCheck() {}

    static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        ServerLevel ow = s.overworld();
        UUID u = UUID.nameUUIDFromBytes("fencerun-check".getBytes());
        ServerPlayer p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(u, "FenceCheck"));
        FenceRun.Data d = FenceRun.Data.get(s);
        ManageData md = ManageData.get(s);
        UwData uw = UwData.get(s);
        var inv = p.getInventory();
        BlockPos spawn = ow.getSharedSpawnPos();
        int bx = spawn.getX();   // the test barrel needs land nobody else holds: on a played world spawn is claimed
        for (int i = 0; i < 64 && PropertyData.get(ow).claimAt(bx, spawn.getZ()) != null; i++) bx += 32;
        ow.getChunk(bx >> 4, spawn.getZ() >> 4);
        BlockPos box = new BlockPos(bx, ow.getMaxBuildHeight() - 3, spawn.getZ());
        Claim claim = new Claim(Claim.Kind.DEED, 999999);
        claim.x0 = box.getX(); claim.x1 = box.getX(); claim.z0 = box.getZ(); claim.z1 = box.getZ(); claim.owner = u;
        UwData.Site site = new UwData.Site();
        site.id = 999999; site.faction = "castellan"; site.tier = 1; site.kind = "stash_house";
        try {
            d.trips.removeIf(t -> t.owner.equals(u));
            md.accounts.remove(FenceRun.account(u));
            inv.clearContent();
            inv.setItem(0, Hot.make("art", 2, "black_ledger"));
            inv.setItem(1, SecItems.cash(1001));
            inv.setItem(2, new ItemStack(Items.DIAMOND, 5));
            inv.setItem(3, new ItemStack(net.indcomplex.crime.Jewelry.RING.get()));   // bought clean
            List<FenceRun.Goods> l = FenceRun.list(p);
            r.check("list: the hot goods and the marked cash, nothing else", l.size() == 2);
            r.check("legal goods are refused", l.stream().noneMatch(g -> g.stack.is(Items.DIAMOND) || g.stack.is(net.indcomplex.crime.Jewelry.RING.get())));
            r.check("price: pawn back room with no fence known", l.get(0).sale == Fences.pay(null, 0, inv.getItem(0)) && l.get(0).sale == 11200);
            r.check("price: marked cash at the desk rate, rounded down", l.get(1).sale == 700);
            uw.sites.add(site);
            uw.known(u).add(site.id);
            Fac cas = Fac.get("castellan");
            long best = Fences.pay(cas, net.indcomplex.underworld.Underworld.standing(p, "castellan"), inv.getItem(0));
            r.check("price: a discovered fence that pays more is used", FenceRun.list(p).get(0).sale == best && best > 11200);

            // offline with and without a hired Manager (no such player is on the server)
            FenceRun.Trip far = new FenceRun.Trip();
            far.owner = u; far.left = 1000;
            FenceRun.travelAway(s, far, 20);
            r.check("offline without a Manager the courier waits", far.left == 1000);
            ManageData.Hire boss = new ManageData.Hire();
            boss.id = md.nextId++; boss.role = net.indcomplex.hq.my.StaffRole.MANAGER.name(); boss.name = "Check";
            md.of(FenceRun.account(u)).staff.add(boss);
            boolean shift = net.indcomplex.manage.Away.onShift(s, FenceRun.account(u));
            FenceRun.travelAway(s, far, 20);
            r.check("offline with a Manager he travels on his shifts", net.indcomplex.manage.Away.working(s, FenceRun.account(u)) && far.left == (shift ? 980 : 1000), far.left);
            md.accounts.remove(FenceRun.account(u));

            Set<String> keys = new HashSet<>();
            for (FenceRun.Goods g : FenceRun.list(p)) keys.add(g.key);
            long sale = best + 700, get = sale - FenceRun.cut(sale, FenceRun.RUNNER_CUT);
            r.check("a wrong sum from the screen is refused", !FenceRun.send(p, keys, get + 1).contains("left") && d.trips.stream().noneMatch(t -> t.owner.equals(u)) && inv.getItem(0).getCount() == 2);
            long before = EconData.get(s).balance(u);
            r.check("no courier: a runner goes for 30%", FenceRun.send(p, keys, get).contains("left"));
            r.check("goods taken once", inv.getItem(0).isEmpty() && inv.getItem(1).isEmpty() && inv.getItem(2).getCount() == 5);
            FenceRun.send(p, keys, get);
            r.check("a second press does nothing", d.trips.stream().filter(t -> t.owner.equals(u)).count() == 1);
            FenceRun.advance(p, 20);
            r.check("nothing paid before the end", EconData.get(s).balance(u) == before);
            FenceRun.Data back = FenceRun.Data.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
            var t2 = back.trips.stream().filter(t -> t.owner.equals(u)).findFirst().orElse(null);
            var t1 = d.trips.stream().filter(t -> t.owner.equals(u)).findFirst().orElse(null);
            r.check("save and load in mid trip", t2 != null && t1 != null && t2.left == t1.left && t2.pct == FenceRun.RUNNER_CUT && t2.items.size() == 2
                    && t2.items.get(0).sale == best && ItemStack.matches(t2.items.get(0).stack, t1.items.get(0).stack));
            d.trips.remove(t1);
            d.trips.add(t2);
            FenceRun.advance(p, 100000);
            r.check("paid at the end, sale less the cut", EconData.get(s).balance(u) == before + get);
            FenceRun.advance(p, 100000);
            r.check("paid only once", EconData.get(s).balance(u) == before + get && d.trips.stream().noneMatch(t -> t.owner.equals(u)));

            // hired courier, storage on own land, fired on the way
            if (net.indcomplex.manage.Crew.on()) {
                ManageData.Hire h = new ManageData.Hire();
                h.id = md.nextId++; h.role = StaffRole.COURIER.name(); h.name = "Check";
                md.of(FenceRun.account(u)).staff.add(h);
                PropertyData.get(ow).deeds.add(claim);
                boolean free = ow.getBlockState(box).isAir();
                if (free) ow.setBlock(box, Blocks.BARREL.defaultBlockState(), 2);
                if (free && ow.getBlockEntity(box) instanceof Container c) {
                    c.setItem(0, Hot.make("electronics", 1, ""));
                    var sl = FenceRun.list(p);
                    r.check("list: a storage on own land", sl.size() == 1 && sl.get(0).key.startsWith("c|"));
                    if (sl.size() == 1) {
                        long v = sl.get(0).sale;
                        FenceRun.send(p, Set.of(sl.get(0).key), v - FenceRun.cut(v, FenceRun.COURIER_CUT));
                        r.check("hired courier takes 20% and the barrel is emptied", c.getItem(0).isEmpty() && FenceRun.busy(s, h.id));
                        long now = EconData.get(s).balance(u);
                        md.of(FenceRun.account(u)).staff.clear();
                        FenceRun.advance(p, 100000);
                        r.check("courier fired: goods come back, nothing paid", EconData.get(s).balance(u) == now && inv.countItem(Hot.ITEMS.get("electronics").get()) == 1 && !FenceRun.busy(s, h.id));
                    }
                    c.setItem(0, ItemStack.EMPTY);
                } else r.check("list: a storage on own land (no room to test)", false);
                md.of(FenceRun.account(u)).staff.clear();   // a failed step above must not leave the hired courier behind
                if (free) ow.setBlock(box, Blocks.AIR.defaultBlockState(), 2);
            }

            // fence gone on the way, full inventory
            inv.clearContent();
            inv.setItem(0, Hot.make("art", 1, ""));
            var one = FenceRun.list(p);
            long v = one.get(0).sale, now = EconData.get(s).balance(u);
            FenceRun.send(p, Set.of(one.get(0).key), v - FenceRun.cut(v, FenceRun.RUNNER_CUT));
            uw.sites.remove(site);
            for (int i = 0; i < inv.getContainerSize(); i++) inv.setItem(i, new ItemStack(Items.DIRT, 64));
            p.getAbilities().instabuild = true;   // creative: vanilla add() would delete what does not fit
            FenceRun.advance(p, 100000);
            r.check("fence gone, inventory full: goods wait", EconData.get(s).balance(u) == now && d.trips.stream().anyMatch(t -> t.owner.equals(u) && t.back));
            p.getAbilities().instabuild = false;
            inv.setItem(5, ItemStack.EMPTY);
            FenceRun.advance(p, 20);
            r.check("then they come back once", Hot.is(inv.getItem(5)) && d.trips.stream().noneMatch(t -> t.owner.equals(u)));
        } finally {
            p.getAbilities().instabuild = false;
            inv.clearContent();
            d.trips.removeIf(t -> t.owner.equals(u));
            d.setDirty();
            uw.sites.remove(site);
            uw.known(u).clear();
            for (String f : Fac.ALL.keySet()) { uw.setStored(u, f, 0); uw.setHeat(u, f, 0); }
            PropertyData.get(ow).deeds.remove(claim);
            EconData.get(s).bal.remove(u);
            md.accounts.remove(FenceRun.account(u));
            md.setDirty();
        }
        r.done();
    }
}
