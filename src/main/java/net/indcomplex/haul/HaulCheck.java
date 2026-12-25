/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.haul;

import com.mojang.authlib.GameProfile;
import net.indcomplex.IndComplex;
import net.indcomplex.business.BizData;
import net.indcomplex.cars.CarKind;
import net.indcomplex.cars.Cars;
import net.indcomplex.cars.CivilianCar;
import net.indcomplex.core.Checks;
import net.indcomplex.core.CompanyKind;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.map.NationMap;
import net.indcomplex.security.Wanted;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * "/indc check haul": the pay table, the yards, saving, and every way a load can end, with a stand-in player and real
 * trucks near the world spawn. Removes its trucks, jobs, money records and test company again.
 */
final class HaulCheck {
    private HaulCheck() {}

    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-0000000035a1"), OTHER = UUID.fromString("00000000-0000-0000-0000-0000000035a2");
    private static final String BIZ = "haulcheck";

    private static final class Bot extends FakePlayer {
        Bot(ServerLevel lv) { super(lv, new GameProfile(ID, "HaulBot")); }
        @Override public void sendSystemMessage(Component c) { IndComplex.LOG.info("[haulbot<-] {}", c.getString()); }
        @Override public void displayClientMessage(Component c, boolean bar) { IndComplex.LOG.info("[haulbot<-] {}", c.getString()); }
    }

    private static final class Run {
        final Checks.Report r;
        final MinecraftServer s;
        final ServerLevel lv;
        final HaulData d;
        Bot bot;
        CivilianCar box, pickup, sits;
        final List<int[]> forced = new ArrayList<>();
        int delivered, x, z;
        final Function<ServerPlayer, Entity> oldSeat = Haul.seat;
        final Function<String, String> oldKind = CompanyKind.lookup;
        final List<BiConsumer<ServerPlayer, HaulData.Job>> oldHooks = new ArrayList<>(Haul.onDelivered);

        Run(Checks.Report r) { this.r = r; s = r.server; lv = s.overworld(); d = HaulData.get(s); }

        void later(int ticks, Runnable next) {
            r.after(ticks, () -> {
                try { next.run(); }
                catch (RuntimeException | Error e) { clean(); throw e; }
            });
        }

        long money() { return EconData.get(s).balance(ID); }

        void forget() {
            d.active.remove(ID); d.active.remove(OTHER);
            d.boards.keySet().removeIf(k -> k.startsWith(ID + "|"));
            d.widened.removeIf(k -> k.startsWith(ID + "|"));
            d.credit.remove(ID); d.last.remove(ID); d.last.remove(OTHER);
            d.setDirty();
        }

        void clean() {
            forget();
            for (CivilianCar c : new CivilianCar[]{box, pickup}) if (c != null && !c.isRemoved()) c.discard();
            for (int[] c : forced) lv.setChunkForced(c[0], c[1], false);
            forced.clear();
            EconData e = EconData.get(s);
            e.bal.remove(ID); e.hist.remove(ID); e.inbox.remove(ID); e.names.remove(ID); e.rep.remove(ID); e.known.remove(ID); e.setDirty();
            BizData bd = BizData.get(s);
            bd.biz.remove(BIZ); bd.memberOf.remove(ID); bd.payAs.remove(ID); bd.setDirty();
            Haul.seat = oldSeat; Haul.bot = null;
            CompanyKind.lookup = oldKind;
            Haul.onDelivered.clear(); Haul.onDelivered.addAll(oldHooks);
        }
    }

    static void run(Checks.Report r) {
        FreightCheck.run(r, () -> loads(r));
    }

    private static void loads(Checks.Report r) {
        rules(r);
        yards(r);
        r.check("the /haul command is there", r.server.getCommands().getDispatcher().getRoot().getChild("haul") != null);
        if (!Haul.on()) { r.check("hauling is switched off in the config, so the load tests are skipped", true); r.done(); return; }
        Run t = new Run(r);
        BlockPos spawn = t.lv.getSharedSpawnPos();
        t.x = spawn.getX(); t.z = spawn.getZ();
        for (int cx = (t.x >> 4) - 1; cx <= (t.x >> 4) + 3; cx++) for (int cz = (t.z >> 4) - 1; cz <= (t.z >> 4) + 1; cz++)
            if (t.lv.setChunkForced(cx, cz, true)) t.forced.add(new int[]{cx, cz});
        t.later(60, () -> begin(t));
    }

    // ------------------------------------------------------------------ numbers
    private static void rules(Checks.Report r) {
        int[] d = {500, 1500, 3000, 8000};
        long[][] want = {{720, 1580, 2850, 4340}, {850, 1950, 3600, 5520}, {1350, 3450, 6600, 10280}};
        int[] tonnes = {1, 2, 6};
        for (int a = 0; a < 3; a++) for (int b = 0; b < 4; b++) {
            long got = HaulPay.list(d[b], tonnes[a], HaulPay.GENERAL);
            r.check("pay for " + d[b] + " blocks with " + tonnes[a] + " t", got == want[a][b], got + " instead of " + want[a][b]);
        }
        r.check("full pay in time, half at twice the time, nothing after", HaulPay.timeFactor(100, 100) == 1.0 && HaulPay.timeFactor(200, 100) == 0.5 && HaulPay.timeFactor(201, 100) == 0);
        r.check("deposit is 15% of pay", HaulPay.deposit(2000) == 300);
        r.check("shipping companies get 10% more", HaulPay.shipping(2000) == 2200);
        r.check("lost truck, damage and sling each lower pay", HaulPay.payout(1000, 0, 100, 0.2, false, false) == 800 && HaulPay.payout(1000, 0, 100, 0, true, false) == 750 && HaulPay.payout(1000, 0, 100, 0, false, true) == 500);
        double[] x = new double[16], z = new double[16];
        for (int i = 1; i <= 15; i++) x[i] = x[i - 1] + (i <= 5 ? 0.6 : 0.0);
        r.check("a sudden stop counts as a jolt", Haul.jolt(x, z));
        double v = 0.62;
        for (int i = 1; i <= 15; i++) { x[i] = x[i - 1] + v; v *= 0.8; }
        r.check("braking does not count as a jolt", !Haul.jolt(x, z));
        for (int i = 1; i <= 15; i++) x[i] = i <= 5 || i > 10 ? i * 0.6 : 3.0;
        x[11] = 6.6;
        r.check("a short stall that catches up is not a jolt", !Haul.jolt(x, z));
    }

    private static void yards(Checks.Report r) {
        NationMap m = NationMap.get();
        List<Firms.Yard> all = Firms.yards(m);
        r.check("the map has loading yards", all.size() >= 10, all.size());
        int land = m.mainLandmass();
        r.check("the mainland can haul", Firms.canHaul(all, land));
        Set<String> spots = new HashSet<>();
        for (Firms.Yard y : all) spots.add(y.x() + "," + y.z());
        r.check("no two yards share a spot", spots.size() == all.size());
        Firms.Yard here = all.stream().filter(y -> y.land() == land).findFirst().orElse(null);
        if (here == null) return;
        List<HaulData.Job> board = new ArrayList<>();
        Random rnd = new Random(7);
        for (int i = 0; i < 12; i++) Firms.addOffer(all, board, land, here.x(), here.z(), rnd);
        r.check("12 offers can be made", board.size() == 12, board.size());
        r.check("every offer goes at least 300 blocks on the same land", board.stream().allMatch(j -> j.distance() >= Firms.MIN_DISTANCE && j.land == land));
        r.check("heavy loads need the box truck", board.stream().allMatch(j -> (j.cls == HaulPay.HEAVY) == (j.tonnes >= 4)));
        long near = board.stream().filter(j -> Firms.dist(here.x(), here.z(), j.fromX, j.fromZ) <= Firms.NEAR).count();
        r.check("at least 4 offers start close by", near >= 4 || all.stream().filter(y -> y.land() == land && Firms.dist(here.x(), here.z(), y.x(), y.z()) <= Firms.NEAR).count() < 3, near);
        List<HaulData.Job> small = new ArrayList<>(board.subList(0, 8));
        for (int t : new int[]{1, 6, 4}) {
            small.removeIf(j -> j.tonnes == t);
            Firms.addOffer(all, small, land, here.x(), here.z(), rnd);
            r.check("after the " + t + " t offers are taken a " + t + " t offer comes back", small.get(small.size() - 1).tonnes == t, small.get(small.size() - 1).tonnes);
        }
        r.check("directions read plainly", Firms.way(0, 0, 0, -1240).equals("1,240 blocks north"), Firms.way(0, 0, 0, -1240));
    }

    // ------------------------------------------------------------------ with a player and trucks
    private static CivilianCar truck(Run t, CarKind kind, int x, int z) {
        CivilianCar c = CivilianCar.create(Cars.TYPES.get(kind).get(), t.lv, kind);
        c.setPos(x + 0.5, t.lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 0.2, z + 0.5);
        c.setOwner(t.bot);
        t.lv.addFreshEntity(c);
        return c;
    }

    /** put an offer on the bot's board that starts where the truck stands */
    private static HaulData.Job offer(Run t, int tonnes) {
        HaulData.Job j = new HaulData.Job();
        j.id = t.d.nextId++; j.tonnes = tonnes; j.firm = "keystone_steel"; j.toFirm = "volt_wire"; j.goods = "Steel stock";
        j.fromName = "test yard"; j.toName = "test drop";
        j.fromX = t.x; j.fromZ = t.z; j.toX = t.x + 32; j.toZ = t.z;
        j.pay = 1000; j.deadline = 20 * 600;
        t.d.boards.computeIfAbsent(ID + "|0", k -> new ArrayList<>()).add(j);
        return j;
    }
    private static HaulData.Job take(Run t, int tonnes) {
        HaulData.Job j = offer(t, tonnes);
        String why = Haul.accept(t.bot, j.id);
        t.r.check("a load can be accepted", why == null && t.d.active.get(ID) == j, why);
        return j;
    }
    private static void park(CivilianCar c, int x, int z) {
        c.setPos(x + 0.5, c.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 0.2, z + 0.5);
        c.setDeltaMovement(0, 0, 0);
    }

    private static void begin(Run t) {
        Checks.Report r = t.r;
        t.forget();
        t.bot = new Bot(t.lv);
        t.bot.setPos(t.x + 0.5, t.lv.getSharedSpawnPos().getY(), t.z + 0.5);
        Haul.bot = t.bot;
        Haul.seat = p -> p == t.bot ? t.sits : t.oldSeat.apply(p);
        CompanyKind.lookup = id -> BIZ.equals(id) ? "shipping" : t.oldKind.apply(id);
        Haul.onDelivered.clear();
        Haul.onDelivered.add((p, j) -> t.delivered++);
        t.box = truck(t, CarKind.BOX, t.x, t.z);
        t.pickup = truck(t, CarKind.PICKUP, t.x, t.z + 8);
        t.later(40, () -> {
            r.check("test trucks stand at spawn", !t.box.isRemoved() && !t.pickup.isRemoved());
            r.check("pickup 1 t, box truck 6 t", Haul.capacity(t.pickup) == 1 && Haul.capacity(t.box) == 6);
            long start = t.money();
            HaulData.Job broke = offer(t, 6);
            r.check("no money, no load", Haul.accept(t.bot, broke.id) != null && !t.d.active.containsKey(ID));
            Bank.pay(t.s, ID, 100_000, "haul check");
            start = t.money();
            try { Wanted.raise(t.bot, 1, 1); } catch (RuntimeException e) { IndComplex.LOG.info("haul check: wanted sync skipped for the stand-in"); }
            r.check("no load while wanted", Haul.accept(t.bot, broke.id) != null && t.money() == start);
            try { Wanted.clear(t.bot); } catch (RuntimeException e) { IndComplex.LOG.info("haul check: wanted sync skipped for the stand-in"); }

            HaulData.Job j = take(t, 6);
            r.check("the deposit is taken once", t.money() == start - j.deposit && j.deposit == 150, start - t.money());
            r.check("one load at a time", Haul.accept(t.bot, offer(t, 1).id) != null);
            t.sits = null;
            r.check("no loading without sitting in a truck", Haul.start(t.bot, false) != null);
            t.sits = t.pickup;
            r.check("a pickup cannot take 6 t", Haul.start(t.bot, false) != null);
            t.sits = t.box;
            park(t.box, t.x + 40, t.z);
            r.check("no loading away from the yard", Haul.start(t.bot, false) != null);
            park(t.box, t.x, t.z);
            HaulData.Job other = new HaulData.Job();
            other.owner = OTHER; other.state = HaulData.LOADED; other.vehicle = t.box.getUUID(); other.id = t.d.nextId++;
            t.d.active.put(OTHER, other);
            r.check("one load per truck", "This truck already has a load.".equals(Haul.start(t.bot, false)));
            t.d.active.remove(OTHER);
            String why = Haul.start(t.bot, false);
            r.check("loading starts at the yard", why == null, why);
            t.later(230, () -> loadedStep(t, j, t.money()));
        });
    }

    private static void loadedStep(Run t, HaulData.Job j, long before) {
        Checks.Report r = t.r;
        r.check("the load is on the truck after 10 seconds", j.state == HaulData.LOADED && t.box.getUUID().equals(j.vehicle), j.state);
        long clock = j.ticks;
        Haul.jobTick(t.s, j, true);
        r.check("the clock runs", j.ticks == clock + 20);
        r.check("screen data builds", HaulNet.snapshot(t.bot).getCompound("job").getBoolean("loaded"));
        CompoundTag saved = t.d.save(new CompoundTag(), t.s.registryAccess());
        HaulData.Job back = HaulData.load(saved, t.s.registryAccess()).active.get(ID);
        r.check("a load survives saving and a restart", back != null && back.state == j.state && j.vehicle.equals(back.vehicle) && back.pay == j.pay && back.deposit == j.deposit && back.ticks == j.ticks);
        park(t.box, t.x + 32, t.z);
        String why = Haul.start(t.bot, true);
        r.check("unloading starts at the drop yard", why == null, why);
        t.later(230, () -> {
            r.check("delivered and paid once, deposit back", !t.d.active.containsKey(ID) && t.money() == before + j.deposit + j.pay, t.money() - before);
            long after = t.money();
            Haul.deliver(t.bot, j, t.box);
            r.check("a delivered load cannot be paid again", t.money() == after && t.delivered == 1, t.delivered);
            endings(t);
        });
    }

    private static HaulData.Job onTruck(Run t) {
        t.forget();
        park(t.box, t.x, t.z);
        t.sits = t.box;
        HaulData.Job j = take(t, 2);
        Haul.loaded(t.bot, j, t.box);
        return j;
    }

    private static void endings(Run t) {
        Checks.Report r = t.r;
        long before = t.money();
        HaulData.Job j = onTruck(t);
        j.ticks = j.deadline * 3 / 2;
        long due = Haul.payNow(j);
        park(t.box, t.x + 32, t.z);
        Haul.deliver(t.bot, j, t.box);
        r.check("late pays less", due == 750 && t.money() == before + due, due);

        before = t.money();
        j = onTruck(t);
        j.ticks = j.deadline * 2;
        Haul.jobTick(t.s, j, true);
        r.check("twice the time: load fails, only the deposit is lost", !t.d.active.containsKey(ID) && t.money() == before - j.deposit);

        before = t.money();
        take(t, 2);
        long dep = before - t.money();
        r.check("abandon loses only the deposit", Haul.abandon(t.bot) == null && !t.d.active.containsKey(ID) && t.money() == before - dep);

        j = onTruck(t);
        Haul.watch(t.s, j, t.box, false);
        t.box.setHealth(t.box.maxHealth() * 0.8f);
        Haul.watch(t.s, j, t.box, false);
        r.check("damage to the truck lowers the pay", Math.abs(j.damage - 0.2) < 0.01 && Haul.payNow(j) == 800, j.damage);
        t.box.setHealth(t.box.maxHealth());

        j = onTruck(t);
        t.box.slungBy = 1;
        Haul.watch(t.s, j, t.box, true);
        t.box.slungBy = 0;
        r.check("flown under a helicopter pays half", j.airlifted && Haul.payNow(j) == 500);

        j = onTruck(t);
        j.lastX -= 300;
        Haul.watch(t.s, j, t.box, true);
        r.check("a teleported truck leaves the cargo at the yard", j.state == HaulData.TAKEN && j.vehicle == null && Haul.payNow(j) == 750);

        j = onTruck(t);
        r.check("reclaim brings the cargo back", Haul.reclaim(t.bot) == null && j.state == HaulData.TAKEN && j.lost);
        Haul.loaded(t.bot, j, t.box);
        before = t.money();
        t.box.discard();
        r.check("a destroyed truck leaves the cargo at the yard, deposit kept", j.state == HaulData.TAKEN && j.vehicle == null && t.d.active.get(ID) == j && t.money() == before, j.state);
        t.box = truck(t, CarKind.BOX, t.x, t.z);
        t.later(40, () -> company(t));
    }

    private static void company(Run t) {
        Checks.Report r = t.r;
        t.forget();
        t.sits = t.box;
        BizData bd = BizData.get(t.s);
        BizData.Biz b = new BizData.Biz();
        b.id = BIZ; b.name = "Haul check"; b.balance = 50_000;
        b.members.put(ID, BizData.OWNER);
        bd.biz.put(BIZ, b); bd.memberOf.put(ID, BIZ); bd.payAs.put(ID, BIZ);
        long own = t.money();
        HaulData.Job j = take(t, 2);
        r.check("a shipping company gets 10% more", j.pay == 1100 && j.shipping, j.pay);
        r.check("the company pays the deposit", b.balance == 50_000 - j.deposit && t.money() == own, b.balance);
        Haul.loaded(t.bot, j, t.box);
        park(t.box, t.x + 32, t.z);
        Haul.deliver(t.bot, j, t.box);
        r.check("the company gets pay and deposit", b.balance == 50_000 + j.pay && t.money() == own, b.balance);

        NationMap m = NationMap.get();
        List<Firms.Yard> all = Firms.yards(m);
        Firms.Yard y = all.stream().filter(v -> v.land() == m.mainLandmass()).findFirst().orElse(null);
        if (y != null) {
            List<HaulData.Job> board = Haul.board(t.bot, all, y.land());
            r.check("a shipping company sees 12 offers", board.size() == 12, board.size());
            board.clear();
            Haul.returnLoad(t.bot, all, y.x(), y.z(), 2);
            r.check("there is a return load from the drop yard", board.size() == 1 && board.get(0).fromX == y.x() && board.get(0).fromZ == y.z() && board.get(0).tonnes <= 2, board.size());
        }
        t.clean();
        r.check("test trucks and records removed", t.box.isRemoved() && t.pickup.isRemoved() && !t.d.active.containsKey(ID) && !bd.biz.containsKey(BIZ));
        r.done();
    }
}
