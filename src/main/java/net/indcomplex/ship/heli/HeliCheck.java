/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship.heli;

import com.mojang.authlib.GameProfile;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.EconData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Helipads;
import net.indcomplex.ship.ShipData;
import net.indcomplex.vehicles.Helicopter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** /indc check heli: builds two test plots far out, buys, flies and cancels with a stand-in player, then removes everything. */
final class HeliCheck {
    private HeliCheck() {}
    private static final int X = 24000, Z = 24000, Y = 120, B = 400;

    static void run(Checks.Report r) { new Run(r).start(); }

    private static final class Run {
        final Checks.Report r;
        final MinecraftServer sv;
        final ServerLevel ow;
        final PropertyData pd;
        final ServerPlayer p;
        final UUID id;
        final Claim a, b;
        final long[] paid = {0};
        Hooks.Money was;
        long bank0;
        int ticks, fare0;
        boolean boarded, arrived;
        HeliTrips.Trip trip;

        Run(Checks.Report r) {
            this.r = r;
            sv = r.server; ow = sv.overworld(); pd = PropertyData.get(ow);
            GameProfile who = new GameProfile(UUID.nameUUIDFromBytes("heli-check".getBytes()), "heli-check");
            p = new ServerPlayer(sv, ow, who, net.minecraft.server.level.ClientInformation.createDefault());
            p.connection = FakePlayerFactory.get(ow, who).connection;
            id = p.getUUID();
            a = deed(990001, X, Z, id); b = deed(990002, X + B, Z, id);
        }

        ServerPlayer stranger(String name) {
            GameProfile who = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name);
            ServerPlayer s = new ServerPlayer(sv, ow, who, net.minecraft.server.level.ClientInformation.createDefault());
            s.connection = FakePlayerFactory.get(ow, who).connection;
            s.moveTo(a.x0 + 4.5, Y + 1, a.z0 + 4.5);
            return s;
        }

        static Claim deed(int n, int x, int z, UUID owner) {
            Claim c = new Claim(Claim.Kind.DEED, n);
            c.x0 = x; c.z0 = z; c.x1 = x + 63; c.z1 = z + 63; c.owner = owner; c.ownerName = "heli-check";
            return c;
        }

        void force(boolean on) {
            for (int cx = (X - 160) >> 4; cx <= (X + B + 224) >> 4; cx++)
                for (int cz = (Z - 112) >> 4; cz <= (Z + 176) >> 4; cz++) ow.setChunkForced(cx, cz, on);
        }

        void start() {
            force(true);
            for (Claim c : new Claim[]{a, b}) for (int x = c.x0; x <= c.x1; x++) for (int z = c.z0; z <= c.z1; z++) {
                ow.setBlock(new BlockPos(x, Y, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                for (int y = Y + 1; y <= Y + 12; y++) ow.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
            pd.deeds.add(a); pd.deeds.add(b);
            was = Hooks.charge;
            Hooks.charge = (who, amount, why) -> { paid[0] += amount; return true; };
            HeliTrips.TEST.put(id, p);
            bank0 = bank();
            p.moveTo(a.x0 + 4.5, Y + 1, a.z0 + 4.5);
            // entities join chunks a moment after they are forced
            r.after(40, () -> safe(this::sync));
        }

        /** an error fails the check and still cleans up */
        void safe(Runnable run) {
            try { run.run(); }
            catch (Exception ex) {
                net.indcomplex.IndComplex.LOG.error("[heli check]", ex);
                r.check("the check ran without an error", false, ex);
                finish();
            }
        }

        long bank() { return EconData.get(sv).balance(id); }

        /** why the button is grey, "" = it works, null = there is none */
        String why(HeliMenu.Ctx c, String act) {
            for (var row : HeliMenu.state(p, c, 0).getList("rows", 10)) for (var b : ((net.minecraft.nbt.CompoundTag) row).getList("b", 10)) {
                var t = (net.minecraft.nbt.CompoundTag) b;
                if (t.getString("a").equals(act)) return t.getBoolean("on") ? "" : t.getString("why");
            }
            return null;
        }

        /** clear of the drawn body and stub wings, and on the ground */
        boolean outside(Helicopter e, net.minecraft.world.phys.Vec3 v) {
            var o = v.subtract(e.position()).yRot(e.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
            double s = e.modelScale() / 16, side = Math.abs(o.x) - 0.3, half = (e instanceof net.indcomplex.vehicles.AttackHeli ? 9.8 : 14.6) * s;
            boolean wing = e instanceof net.indcomplex.vehicles.AttackHeli && side < 33.2 * s && o.z - 0.3 < 14 * s;
            return side > half && !wing && Math.abs(o.y) < 1.1;
        }

        void exits(Helicopter e) {
            String bad = "";
            float was = e.getYRot();
            for (int yaw = 0; yaw < 360; yaw += 15) {
                e.setYRot(yaw);
                var v = e.getDismountLocationForPassenger(p);
                if (!outside(e, v)) bad += yaw + ": " + v.subtract(e.position()) + " ";
            }
            e.setYRot(was);
            r.check("getting out of the " + e.getType().toShortString() + " is beside it at every heading", bad.isEmpty(), bad);
        }

        List<Helicopter> helis(Claim c) {
            return ow.getEntitiesOfClass(Helicopter.class, new AABB(c.x0 - 120, Y - 5, c.z0 - 120, c.x1 + 120, Y + 90, c.z1 + 120), e -> !e.isRemoved());
        }

        void sync() {
            r.check("charter price is $600 at the door, capped at $5,000; pilot $200 to $1,500", HeliTrips.charterPrice(0) == 600 && HeliTrips.charterPrice(1000) == 800
                    && HeliTrips.charterPrice(100000) == 5000 && HeliTrips.pilotPrice(0) == 200 && HeliTrips.pilotPrice(100000) == 1500);
            BlockPos base = PadBuy.quote(ow, a, p.blockPosition(), 0).base();
            r.check("an open plot has a pad spot", base != null && base.getY() == Y);
            if (base == null) { r.check("pad spot", false, PadBuy.quote(ow, a, p.blockPosition(), 0).why()); finish(); return; }
            ow.setBlockAndUpdate(base.above(), Blocks.CHEST.defaultBlockState());
            r.check("a chest on the spot refuses it", PadBuy.check(ow, a, base.getX(), base.getZ()).base() == null);
            ow.setBlockAndUpdate(base.above(), Blocks.AIR.defaultBlockState());
            ow.setBlockAndUpdate(base, Blocks.OAK_PLANKS.defaultBlockState());
            r.check("a built floor refuses it", PadBuy.check(ow, a, base.getX(), base.getZ()).base() == null);
            ow.setBlockAndUpdate(base, Blocks.GRASS_BLOCK.defaultBlockState());
            BoundingBox road = new BoundingBox(base.getX(), 0, base.getZ(), base.getX(), 320, base.getZ());
            Hooks.reservedAreas.add(road);
            r.check("planned ground refuses it", PadBuy.check(ow, a, base.getX(), base.getZ()).base() == null);
            Hooks.reservedAreas.remove(road);
            Claim other = deed(990003, base.getX(), base.getZ(), UUID.randomUUID());
            pd.deeds.add(other);
            r.check("another owner's claim refuses it", PadBuy.check(ow, a, base.getX(), base.getZ()).base() == null);
            pd.deeds.remove(other);
            Claim small = deed(990004, a.x0, a.z0, id);
            small.x0 -= 900; small.x1 = small.x0 + 15; small.z1 = small.z0 + 15;
            r.check("a tiny plot is refused", PadBuy.quote(ow, small, p.blockPosition(), 0).base() == null);
            r.check("a spot can be checked again and is the same", base.equals(PadBuy.check(ow, a, base.getX(), base.getZ()).base()));

            paid[0] = 0;
            boolean sold = Heli.buyPad(p, a, base).ok() && paid[0] == Heli.PAD && Heli.padsOn(sv, a).isEmpty() && PadBuy.keep(sv, base.getX(), base.getZ());
            FlightData.Build job = FlightData.get(sv).builds.get(base.asLong());
            if (job != null) PadJob.step(sv, job, 100, false);
            FlightData half = FlightData.load(FlightData.get(sv).save(new net.minecraft.nbt.CompoundTag(), sv.registryAccess()), sv.registryAccess());
            r.check("the crew's job survives a save and load part way", half.builds.get(base.asLong()) != null && half.builds.get(base.asLong()).cursor() == 100);
            PadJob.finishNow(sv);
            r.check("pad bought for $12,000 and laid by the crew, paid once", sold && paid[0] == Heli.PAD && Heli.padsOn(sv, a).size() == 1 && FlightData.get(sv).builds.isEmpty()
                    && ow.getBlockState(base).equals(net.indcomplex.ship.Helipads.deck(0, 0)));
            r.check("a second spot is offered on a large plot", PadBuy.quote(ow, a, p.blockPosition(), 0).base() != null);
            BlockPos pad = base.above();
            var order = new net.indcomplex.campus.Order();
            order.id = -990; order.x0 = a.x0; order.z0 = a.z0; order.x1 = a.x1; order.z1 = a.z1;
            var orders = net.indcomplex.campus.CampusData.get(sv).orders;
            orders.put(order.id, order);
            r.check("an open building order refuses a pad", PadBuy.check(ow, b, b.x0 + 30, b.z0 + 30).base() != null
                    && PadBuy.check(ow, a, a.x0 + 30, a.z0 + 30).why().contains("building order"));
            orders.remove(order.id);
            r.check("a second pad on the same spot is refused without charging", !Heli.buyPad(p, a, base).ok() && paid[0] == Heli.PAD);
            paid[0] = 0;
            r.check("terminal bought for $20,000 beside the pad", Heli.buyTerminal(p, a, pad).ok() && paid[0] == Heli.TERMINAL && Heli.terminalOf(sv, pad) != null);
            r.check("only one terminal per pad", !Heli.buyTerminal(p, a, pad).ok() && paid[0] == Heli.TERMINAL);
            BlockPos base2 = PadBuy.quote(ow, b, b.center(Y), 0).base();
            r.check("second pad bought", base2 != null && Heli.buyPad(p, b, base2).ok());
            PadJob.finishNow(sv);

            FlightData d = FlightData.get(sv);
            var firms = net.indcomplex.business.BizData.get(sv);
            var firm = new net.indcomplex.business.BizData.Biz();
            firm.id = "heli-check"; firm.name = "heli-check"; firm.balance = 100_000; firm.members.put(id, net.indcomplex.business.BizData.OWNER);
            firms.biz.put(firm.id, firm); firms.payAs.put(id, firm.id);
            Heli.removeTerminal(p, Heli.terminalOf(sv, pad));
            var stub = Hooks.charge;
            Hooks.charge = was;
            boolean rebought = Heli.buyTerminal(p, a, pad).ok();
            Hooks.charge = stub;
            firms.biz.remove(firm.id); firms.payAs.remove(id);
            Heli.sweepSites(sv);
            r.check("paid by a company on his own land: it stays", rebought && firm.balance == 100_000 - Heli.TERMINAL
                    && Heli.terminalOf(sv, pad) != null && Heli.padsOn(sv, a).size() == 1);
            UUID owner = a.owner;
            a.owner = UUID.randomUUID();
            FlightData.Site far = new FlightData.Site(new BlockPos(3_000_000, Y, 3_000_000).asLong(), "DEED", 990005, id, "", true);
            d.sites.put(far.pos(), far);
            Heli.sweepSites(sv);
            r.check("sold land loses pad and terminal; an unloaded terminal keeps its record until it can be removed",
                    Heli.terminalOf(sv, pad) == null && Heli.padsOn(sv, a).isEmpty() && d.sites.containsKey(far.pos()));
            d.sites.remove(far.pos());
            a.owner = owner;
            // the old deck is still concrete: put the ground back first
            for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) for (int y = 0; y <= 8; y++)
                ow.setBlock(base.offset(x, y, z), (y == 0 ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), 2);
            boolean again = Heli.buyPad(p, a, base).ok();
            PadJob.finishNow(sv);
            r.check("bought again", again && Heli.buyTerminal(p, a, pad).ok());
            BlockPos term = Heli.terminalOf(sv, pad);
            var facing = ow.getBlockState(term).getValue(FlightTerminalBlock.FACING);
            r.check("the terminal screen faces its pad", term.relative(facing).distSqr(pad) < term.distSqr(pad), facing);
            hills();
            paid[0] = 0;
            int before = d.helis.size();
            r.check("helicopter bought for $180,000", Heli.buy(p, pad).ok() && paid[0] == Heli.HELICOPTER && d.helis.size() == before + 1);
            FlightData.Heli h = d.helis.get(d.nextHeli - 1);
            r.check("taken out once", Heli.takeOut(p, h, pad).ok() && !Heli.takeOut(p, h, pad).ok() && helis(a).size() == 1);
            r.check("a full pad refuses a second purchase", !Heli.buy(p, pad).ok() && paid[0] == Heli.HELICOPTER);
            Helicopter e = Heli.entity(sv, h);
            r.check("it cannot be packed up into an item", e != null && e.getTags().contains(Heli.REG));
            Helicopter stale = Heli.create(ow, pad.east(20));
            stale.addTag(Heli.REG);
            stale.getPersistentData().putInt("indc_heli", h.id);
            stale.getPersistentData().putInt("indc_gen", h.gen - 1);
            ow.addFreshEntity(stale);
            r.check("an old copy is thrown out when it loads", helis(a).size() == 1);
            ServerPlayer stranger = stranger("heli-stranger");
            r.check("a stranger cannot take the parked helicopter", !stranger.startRiding(e, true) && e.getPassengers().isEmpty());
            r.check("its owner can", p.startRiding(e, true));
            r.check("with the owner in front a stranger may ride", stranger.startRiding(e, true));
            p.stopRiding();
            r.check("left alone in it, the stranger does not stop the owner storing it", Heli.store(p, h, pad).ok() && stranger.getVehicle() == null);
            Heli.takeOut(p, h, pad);
            Heli.entity(sv, h).setHealth(0);
            r.check("a dying helicopter cannot be stored or recalled away", !Heli.store(p, h, pad).ok() && !Heli.recall(p, h, pad).ok() && h.state.equals(FlightData.OUT));
            d.pilots.add(Heli.account(h));
            HeliMenu.Ctx here = new HeliMenu.Ctx(Heli.terminalOf(sv, pad), a, pad);
            for (String act : new String[]{"store", "recall", "call", "drop", "mypilot"})
                r.check("while it burns the " + act + " button is grey and says so", "It is on fire.".equals(why(here, act)), why(here, act));
            Heli.entity(sv, h).setHealth(Heli.HULL);
            r.check("not burning: Store and Recall work again", "".equals(why(here, "store")) && "".equals(why(here, "recall")), why(here, "store") + " / " + why(here, "recall"));
            var poor = new net.indcomplex.business.BizData.Biz();
            poor.id = "heli-poor"; poor.name = "Heli Poor"; poor.members.put(id, net.indcomplex.business.BizData.OWNER);
            firms.biz.put(poor.id, poor);
            h.biz = poor.id;
            d.pilots.add(Heli.account(h));
            r.check("a company helicopter's flight button looks at the company's money", why(here, "mypilot") != null && why(here, "mypilot").startsWith("Heli Poor pays"), why(here, "mypilot"));
            d.pilots.remove(Heli.account(h));
            h.biz = "";
            firms.biz.remove(poor.id);
            d.pilots.remove(Heli.account(h));
            Helicopter up = Heli.entity(sv, h);
            exits(up);
            Helicopter war = net.indcomplex.vehicles.Vehicles.ATTACK_HELI.get().create(ow);
            war.moveTo(pad.getX() + .5, pad.getY(), pad.getZ() + .5);
            up.moveTo(pad.getX() + 20.5, pad.getY() + 30, pad.getZ() + .5);
            exits(war);
            up.moveTo(pad.getX() + .5, pad.getY(), pad.getZ() + .5);
            var at = p.position();
            p.moveTo(up.getX(), up.getY(), up.getZ());
            var aside = up.beside(p, up.position(), true);   // the stand-in has no connection, so the move itself is not seen here
            r.check("landing on somebody: there is a spot beside it for him", aside != null && outside(up, aside), aside);
            // a wall close by on every side: nobody comes out behind it
            List<BlockPos> wall = new ArrayList<>();
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 0; y < 4; y++) {
                BlockPos q = pad.offset(x, y, z);
                if (Math.max(Math.abs(x), Math.abs(z)) == 3 && ow.getBlockState(q).isAir()) { wall.add(q); ow.setBlock(q, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 18); }
            }
            var in = up.getDismountLocationForPassenger(p);
            for (BlockPos q : wall) ow.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18);
            r.check("getting out never puts anybody behind a wall", !wall.isEmpty() && Math.abs(in.x - up.getX()) < 3 && Math.abs(in.z - up.getZ()) < 3, in);
            p.moveTo(at);
            up.moveTo(pad.getX() + .5, pad.getY() + 12, pad.getZ() + .5);
            p.startRiding(up, true);
            up.setOnGround(false);
            var no1 = Heli.store(p, h, pad); var no2 = Heli.recall(p, h, pad);
            r.check("in the air with somebody aboard it cannot be stored or recalled, and says why", !no1.ok() && !no2.ok() && no1.say().equals(Heli.ALOFT) && no2.say().equals(Heli.ALOFT) && p.getVehicle() == up);
            p.stopRiding();
            up.moveTo(pad.getX() + .5, pad.getY(), pad.getZ() + .5);
            d.pilots.add(Heli.account(h));
            paid[0] = 0;
            r.check("calling it to the pad it stands on costs nothing", !HeliTrips.pilot(p, h, pad, null, false).ok() && paid[0] == 0);
            d.pilots.remove(Heli.account(h));
            Heli.entity(sv, h).moveTo(pad.getX() + 20.5, pad.getY(), pad.getZ() + .5);
            Heli.watchParked(sv);
            r.check("flown off, its old pad is free", h.home != pad.asLong() && !Heli.padBusy(sv, pad, -1));
            Heli.entity(sv, h).moveTo(pad.getX() + .5, pad.getY(), pad.getZ() + .5);
            Heli.watchParked(sv);

            Helicopter built = Heli.create(ow, pad);
            Heli.store(p, h, pad);
            ow.addFreshEntity(built);
            r.check("a helicopter nobody is known to own is not registered", !Heli.registerBuilt(p, pad).ok());
            built.onPlaced(stranger);
            r.check("someone else's built helicopter is not registered", !Heli.registerBuilt(p, pad).ok() && d.helis.size() == before + 1);
            built.onPlaced(p);
            r.check("the one he set down is registered", Heli.registerBuilt(p, pad).ok() && d.helis.size() == before + 2);
            Heli.unregister(p, d.helis.get(d.nextHeli - 1));
            built.discard();
            Heli.takeOut(p, h, pad);
            r.check("stored again, still one", Heli.store(p, h, pad).ok() && helis(a).isEmpty() && h.state.equals(FlightData.STORED) && d.helis.size() == before + 1);
            Heli.takeOut(p, h, pad);
            Heli.entity(sv, h).discard();
            r.check("destroyed = wrecked", h.state.equals(FlightData.WRECKED) && !Heli.takeOut(p, h, pad).ok());
            paid[0] = 0;
            r.check("recovered for $15,000, one helicopter, quarter hull", Heli.recover(p, h, pad).ok() && paid[0] == Heli.RECOVER && h.health == Heli.HULL / 4 && d.helis.size() == before + 1 && helis(a).isEmpty());
            h.fuel = 100; h.health = Heli.HULL;
            paid[0] = 0;
            r.check("refuel charges the pump price", Heli.refuel(p, h, pad).ok() && h.fuel == Heli.TANK && paid[0] == Heli.fuelCost(ow, 100));

            HeliTrips.Dest to = new HeliTrips.Dest(base2.above().asLong(), "test pad", base2.above(), false);
            Heli.takeOut(p, h, pad);
            d.pilots.add(Heli.account(h));
            long had = bank();
            paid[0] = 0;
            boolean booked = HeliTrips.pilot(p, h, pad, to, false).ok() && paid[0] == HeliTrips.pilotPrice(HeliTrips.dist(pad, to.pos()));
            HeliTrips.Trip own = HeliTrips.booked(id);
            r.check("on its own pad the pilot just climbs in, at the price of the flight", booked && own != null && own.phase == HeliTrips.Phase.BOARD && helis(a).size() == 1);
            if (own != null) HeliTrips.fail(sv, own, "check", false);
            r.check("cancelled before take-off: paid back, it stays on the pad", bank() - had == paid[0] && h.state.equals(FlightData.OUT) && helis(a).size() == 1);
            Heli.store(p, h, pad);
            h.home = to.pos().asLong(); paid[0] = 0;
            long had2 = bank();
            boolean brought = HeliTrips.pilot(p, h, pad, to, false).ok();
            HeliTrips.Trip ft = HeliTrips.booked(id);
            if (ft != null) {
                var fe = ow.getEntity(ft.ent);
                if (fe != null) fe.setPos(pad.getX() + .5, pad.getY(), pad.getZ() + .5);
                ft.phase = HeliTrips.Phase.BOARD;
                HeliTrips.cancel(p);
            }
            r.check("cancel after his pilot brought it over: the call-out is kept", brought && ft != null && d.fares.isEmpty()
                    && bank() - had2 == paid[0] - HeliTrips.pilotPrice(HeliTrips.dist(to.pos(), pad)), (bank() - had2) + " of " + paid[0]);
            Heli.store(p, h, pad);
            long money = bank();
            paid[0] = 0;
            r.check("charter booked and paid", HeliTrips.charter(p, pad, to).ok() && paid[0] == HeliTrips.charterPrice(HeliTrips.dist(pad, to.pos())));
            r.check("a second booking is refused", !HeliTrips.charter(p, pad, to).ok() && paid[0] == HeliTrips.charterPrice(HeliTrips.dist(pad, to.pos())));
            HeliTrips.Trip t = HeliTrips.booked(id);
            int fare = t.fare;
            HeliTrips.fail(sv, t, "check", false);
            HeliTrips.fail(sv, t, "check", false);
            HeliTrips.refund(sv, fare, "check");
            r.check("cancelled: paid back exactly once", bank() - money == paid[0] && d.fares.isEmpty() && helis(a).isEmpty());

            money = bank();
            paid[0] = 0;
            HeliTrips.charter(p, pad, to);
            boolean shown = HeliMenu.state(p, new HeliMenu.Ctx(null, a, pad), 0).toString().contains("Cancel the flight");
            r.check("the screen's cancel button pays the fare back once and takes the helicopter away", shown && HeliMenu.act(p, new HeliMenu.Ctx(null, a, pad), "cancel", new net.minecraft.nbt.CompoundTag()).ok()
                    && !HeliMenu.act(p, new HeliMenu.Ctx(null, a, pad), "cancel", new net.minecraft.nbt.CompoundTag()).ok() && bank() - money == paid[0] && d.fares.isEmpty() && helis(a).isEmpty() && HeliTrips.booked(id) == null);

            money = bank();
            paid[0] = 0;
            HeliTrips.charter(p, pad, to);
            FlightData copy = FlightData.load(d.save(new net.minecraft.nbt.CompoundTag(), sv.registryAccess()), sv.registryAccess());
            r.check("save and load keeps helicopters, pads, terminals and open fares", copy.helis.size() == d.helis.size() && copy.sites.size() == d.sites.size()
                    && copy.fares.size() == 1 && copy.fares.values().iterator().next().amount() == paid[0] && copy.helis.get(h.id).fuel == h.fuel);
            if (d.fares.size() == 1) {   // a restart would end everybody's flights, so only with nothing but our own
                for (HeliTrips.Trip x : new ArrayList<>(HeliTrips.TRIPS)) if (x.booker.equals(id)) { HeliTrips.TRIPS.remove(x); var npc = ow.getEntity(x.pilot); if (npc != null) npc.discard(); var ent = ow.getEntity(x.ent); if (ent != null) ent.discard(); }
                HeliTrips.restore(sv);
                HeliTrips.restore(sv);
                r.check("after a restart the fare is paid back once", bank() - money == paid[0] && d.fares.isEmpty());
            }

            money = bank();
            HeliTrips.charter(p, pad, to);
            paid[0] = HeliTrips.charterPrice(HeliTrips.dist(pad, to.pos()));
            Heli.testOff = true;
            boolean refused = !HeliTrips.charter(p, pad, to).ok() && !Heli.buy(p, pad).ok();
            HeliTrips.tick(sv, HeliTrips.booked(id));
            Heli.testOff = false;
            r.check("switched off: no buying, open flight refunded", refused && bank() - money == paid[0] && HeliTrips.booked(id) == null);

            var stop = new ShipData.Stop(new BlockPos(a.x0 + 30, Y + 1, a.z0 + 90).asLong(), "heli-check harbour", "", "harbour");
            ShipData.get(sv).stops.add(stop);
            p.moveTo(stop.at().getX() + .5, Y + 1, stop.at().getZ() + 4.5);
            money = bank(); paid[0] = 0;
            boolean there = stop.at().equals(HeliMenu.origin(p, new HeliMenu.Ctx(null, null, null))) && HeliTrips.charter(p, stop.at(), to).ok() && paid[0] > 0;
            if (HeliTrips.booked(id) != null) HeliTrips.fail(sv, HeliTrips.booked(id), "check", false);
            BlockPos one = HeliTrips.landing(ow, stop.at(), true, null);
            Helicopter parkedThere = Heli.create(ow, one);
            ow.addFreshEntity(parkedThere);
            BlockPos two = HeliTrips.landing(ow, stop.at(), true, null);
            parkedThere.discard();
            r.check("a charter does not set down on a parked helicopter", Math.hypot(one.getX() - two.getX(), one.getZ() - two.getZ()) >= 8, one.toShortString() + " / " + two.toShortString());
            ShipData.get(sv).stops.remove(stop);
            p.moveTo(a.x0 + 4.5, Y + 1, a.z0 + 4.5);
            r.check("a charter picks him up at a harbour, refunded when cancelled", there && bank() - money == paid[0]);

            // a charter flight for real, far enough to skip the middle
            money = bank();
            paid[0] = 0;
            r.check("charter booked for the real flight", HeliTrips.charter(p, pad, to).ok());
            trip = HeliTrips.booked(id);
            var ride = (Helicopter) ow.getEntity(trip.ent);
            r.check("a stranger cannot get into a booked flight", ride != null && !stranger("heli-stranger").startRiding(ride, true));
            ServerPlayer friend = stranger("heli-friend");
            HeliTrips.TEST.put(friend.getUUID(), friend);
            boolean asked = HeliTrips.invite(p, friend.getUUID()).ok();
            r.check("a friend the booker asked may board, others still not", asked && ride != null && HeliTrips.mayNotBoard(friend, ride) == null && HeliTrips.mayNotBoard(stranger("heli-stranger"), ride) != null);
            HeliTrips.TEST.remove(friend.getUUID());
            watch(to, money, () -> {
                r.check("the charter lands, takes him there and leaves; nothing paid back", !grabbed && boarded && arrived && d.fares.isEmpty() && HeliTrips.booked(id) == null && helis(b).isEmpty() && p.getVehicle() == null);
                pilot(h, pad, to);
            });
        }

        /** uneven ground, land in two pieces, and a job that cannot finish */
        void hills() {
            Claim h = deed(990006, X, Z + 100, id);
            pd.deeds.add(h);
            for (int x = h.x0; x <= h.x1; x++) for (int z = h.z0; z <= h.z1; z++) {
                int up = Math.floorMod(x - h.x0, 16) < 4 ? 4 : 0;   // ridges: no flat room anywhere
                for (int y = 0; y <= 14; y++) ow.setBlock(new BlockPos(x, Y + y, z), (y <= up ? Blocks.DIRT : Blocks.AIR).defaultBlockState(), 2);
            }
            r.check("earth piled above the natural height is not dug away", PadBuy.quote(ow, h, h.center(Y), 0).base() == null);
            PadBuy.testAnyHeight = true;
            PadBuy.Quote q = PadBuy.quote(ow, h, h.center(Y), 0);
            r.check("on uneven ground a spot is offered with a levelling price", q.base() != null && q.work() > 0, q.why() + " " + q.work());
            if (q.base() != null) {
                BlockPos at = q.base();
                long had = bank(); paid[0] = 0;
                r.check("a price that is not the shown one charges nothing", !Heli.buyPad(p, h, at, 1).ok() && paid[0] == 0);
                r.check("levelled pad bought at the shown price", Heli.buyPad(p, h, at, Heli.PAD + q.work()).ok() && paid[0] == Heli.PAD + q.work());
                ow.setBlockAndUpdate(at.offset(7, 8, 7), Blocks.AIR.defaultBlockState());
                BlockPos chest = new BlockPos(at.getX() + 7, PadBuy.ground(ow, at.getX() + 7, at.getZ() + 7) + 1, at.getZ() + 7);
                ow.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
                PadJob.finishNow(sv);
                r.check("something put there stops the crew; paid back once, less the levelling done", bank() - had == paid[0] - q.work() * 270 / 289 && FlightData.get(sv).builds.isEmpty()
                        && Heli.padsOn(sv, h).isEmpty() && ow.getBlockState(chest).is(Blocks.CHEST), bank() - had);
                ow.setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
                // uneven again for the next jobs
                for (int x = h.x0; x <= h.x1; x++) for (int z = h.z0; z <= h.z1; z++) {
                    int up = Math.floorMod(x - h.x0, 16) < 4 ? 4 : 0;
                    for (int y = 0; y <= 14; y++) ow.setBlock(new BlockPos(x, Y + y, z), (y <= up ? Blocks.DIRT : Blocks.AIR).defaultBlockState(), 2);
                }
                q = PadBuy.check(ow, h, at.getX(), at.getZ());
                had = bank(); paid[0] = 0;
                boolean paidFor = q.base() != null && Heli.buyPad(p, h, q.base()).ok();
                BlockPos heap = new BlockPos(at.getX() - 8, PadBuy.ground(ow, at.getX() - 8, at.getZ() - 8) + 1, at.getZ() - 8);
                ow.setBlock(heap, Blocks.DIRT.defaultBlockState(), 2);
                PadJob.finishNow(sv);
                r.check("earth piled after paying is not dug: the crew stops and pays back", paidFor && bank() - had == paid[0] && ow.getBlockState(heap).is(Blocks.DIRT) && Heli.padsOn(sv, h).isEmpty());
                ow.setBlock(heap, Blocks.AIR.defaultBlockState(), 2);
                had = bank(); paid[0] = 0;
                paidFor = Heli.buyPad(p, h, q.base()).ok();
                FlightData.Build going = FlightData.get(sv).builds.get(q.base().asLong());
                if (going != null) PadJob.step(sv, going, 100, false);
                HeliMenu.Ctx here = new HeliMenu.Ctx(null, h, null);
                boolean off = HeliMenu.act(p, here, "padcancel", new net.minecraft.nbt.CompoundTag()).ok() && !HeliMenu.act(p, here, "padcancel", new net.minecraft.nbt.CompoundTag()).ok();
                r.check("calling the crew off pays back once, less the levelling done", paidFor && off && bank() - had == paid[0] - (paid[0] - Heli.PAD) * 100 / 289
                        && FlightData.get(sv).builds.isEmpty(), (bank() - had) + " of " + paid[0]);
                BlockPos foot = new BlockPos(at.getX() + 5, PadBuy.ground(ow, at.getX() + 5, at.getZ() + 4) + 1, at.getZ() + 4);
                for (int y = 0; y < 5; y++) ow.setBlock(foot.above(y), Blocks.OAK_LOG.defaultBlockState(), 2);
                ow.setBlock(foot.above(5), Blocks.OAK_LEAVES.defaultBlockState(), 2);
                q = PadBuy.check(ow, h, at.getX(), at.getZ());
                boolean bought = q.base() != null && Heli.buyPad(p, h, q.base()).ok();
                PadJob.finishNow(sv);
                boolean flat = bought;
                if (bought) for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
                    BlockPos c = q.base().offset(x, 0, z);
                    flat &= !ow.getBlockState(c).isAir() && ow.getBlockState(c.above()).isAir();
                }
                r.check("the ground was levelled and the pad laid", flat && Heli.padsOn(sv, h).size() == 1, q.why());
                boolean felled = true;
                for (int y = 0; y < 5; y++) felled &= !ow.getBlockState(foot.above(y)).is(Blocks.OAK_LOG);
                r.check("a wild tree on the spot is felled", felled);
                long had3 = bank();
                List<BlockPos> mine = Heli.padsOn(sv, h);
                r.check("the owner can remove a pad, with no money moving", mine.size() == 1 && Heli.removePad(p, h, mine.get(0)).ok() && Heli.padsOn(sv, h).isEmpty()
                        && !PadBuy.keep(sv, q.base().getX(), q.base().getZ()) && bank() == had3);
            }
            PadBuy.testAnyHeight = false;
            // two touching pieces of 16 x 32 count as one plot
            Claim l = deed(990007, X, Z - 100, id), m = deed(990008, X + 16, Z - 100, id);
            l.x1 = l.x0 + 15; l.z1 = l.z0 + 31; m.x1 = m.x0 + 15; m.z1 = m.z0 + 31;
            for (int x = l.x0; x <= m.x1; x++) for (int z = l.z0; z <= l.z1; z++) {
                ow.setBlock(new BlockPos(x, Y, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                for (int y = 1; y <= 8; y++) ow.setBlock(new BlockPos(x, Y + y, z), Blocks.AIR.defaultBlockState(), 2);
            }
            pd.deeds.add(l);
            boolean alone = PadBuy.quote(ow, l, l.center(Y), 0).base() == null;
            pd.deeds.add(m);
            r.check("one small piece has no room, two touching ones have", alone && PadBuy.quote(ow, l, l.center(Y), 0).base() != null, PadBuy.quote(ow, l, l.center(Y), 0).why());
            // a pad across both pieces; the other one is sold while the crew works, and again after it is finished
            PadBuy.Quote two = PadBuy.quote(ow, l, l.center(Y), 0);
            UUID his = m.owner;
            if (two.base() != null) {
                long had = bank(); paid[0] = 0;
                boolean got = Heli.buyPad(p, l, two.base()).ok();
                m.owner = UUID.randomUUID();
                PadJob.finishNow(sv);
                r.check("a neighbouring piece sold during the job stops the crew, paid back", got && bank() - had == paid[0] && Heli.padsOn(sv, l).isEmpty()
                        && !ow.getBlockState(two.base()).equals(net.indcomplex.ship.Helipads.deck(0, 0)));
                m.owner = his;
                got = Heli.buyPad(p, l, two.base()).ok();
                FlightData.Build job = FlightData.get(sv).builds.get(two.base().asLong());
                if (job != null) { PadJob.step(sv, job, 1000, false); PadJob.step(sv, FlightData.get(sv).builds.get(two.base().asLong()), 1000, true); }
                BlockPos laid = two.base().offset(-6, 1, 0);
                ow.setBlockAndUpdate(laid, Blocks.CHEST.defaultBlockState());
                PadJob.finishNow(sv);
                r.check("a chest put on a laid row is not erased", got && ow.getBlockState(laid).is(Blocks.CHEST) && !Heli.padsOn(sv, l).isEmpty());
                ow.setBlockAndUpdate(laid, Blocks.AIR.defaultBlockState());
                Heli.sweepSites(sv);
                boolean stays = !Heli.padsOn(sv, l).isEmpty();
                m.owner = UUID.randomUUID();
                Heli.sweepSites(sv);
                r.check("selling a piece the pad reaches onto drops the pad", stays && Heli.padsOn(sv, l).isEmpty() && !PadBuy.keep(sv, two.base().getX(), two.base().getZ()));
            }
            m.owner = UUID.randomUUID();
            r.check("a neighbour's piece does not count", PadBuy.quote(ow, l, l.center(Y), 0).base() == null);
            pd.deeds.remove(l); pd.deeds.remove(m);
        }

        void pilot(FlightData.Heli h, BlockPos pad, HeliTrips.Dest to) {
            safe(() -> {
                FlightData d = FlightData.get(sv);
                d.pilots.add(Heli.account(h));
                p.moveTo(a.x0 + 4.5, Y + 1, a.z0 + 4.5);
                r.check("pilot flight booked", HeliTrips.pilot(p, h, pad, to, false).ok());
                trip = HeliTrips.booked(id);
                boarded = arrived = false; ticks = 0;
                if (trip == null) { finish(); return; }
                watch(to, bank(), () -> {
                    r.check("your own helicopter ends parked on the other pad, one copy", arrived && h.state.equals(FlightData.OUT) && helis(b).size() == 1 && helis(a).isEmpty() && d.fares.isEmpty());
                    r.check("the flight burned fuel", h.fuel < Heli.TANK);
                    Heli.entity(sv, h).discard();
                    finish();
                });
            });
        }

        private boolean grabbed;   // a player could steer the helicopter while the pilot had it

        /** steps the stand-in through one flight until the trip is over */
        void watch(HeliTrips.Dest to, long money, Runnable then) {
            r.after(10, () -> safe(() -> {
                ticks += 10;
                var e = ow.getEntity(trip.ent);
                if (HeliTrips.TRIPS.contains(trip) && trip.phase == HeliTrips.Phase.BOARD && p.getVehicle() == null && e != null && !boarded) {
                    boarded = p.startRiding(e, true);
                }
                if (HeliTrips.TRIPS.contains(trip) && e instanceof Helicopter x && x.controlsByPlayer()) grabbed = true;
                if (HeliTrips.TRIPS.contains(trip) && trip.phase == HeliTrips.Phase.UNLOAD && e != null) arrived = e.position().distanceTo(to.pos().getCenter()) < 3;
                if (HeliTrips.TRIPS.contains(trip) && ticks < 2400) watch(to, money, then);
                else {
                    net.indcomplex.IndComplex.LOG.info("[heli check] flight over after {} ticks, phase {}", ticks, trip.phase);
                    then.run();
                }
            }));
        }

        void finish() {
            Heli.testOff = false;
            if (was != null) Hooks.charge = was;
            for (HeliTrips.Trip t : new ArrayList<>(HeliTrips.TRIPS)) if (t.booker.equals(id)) HeliTrips.fail(sv, t, "check over", false);
            p.stopRiding();
            HeliTrips.TEST.remove(id);
            FlightData d = FlightData.get(sv);
            for (FlightData.Heli h : new ArrayList<>(d.helis.values())) if (h.owner.equals(id)) { Heli.discard(sv, d, h); d.helis.remove(h.id); }
            d.pilots.remove(id.toString());
            for (FlightData.Site s : new ArrayList<>(d.sites.values())) if (s.owner().equals(id)) { if (s.terminal()) ow.removeBlock(BlockPos.of(s.pos()), false); d.sites.remove(s.pos()); }
            ShipData.get(sv).pads.removeIf(x -> x.owner().equals(id));
            ShipData.get(sv).setDirty();
            d.notes.remove(id); d.ground.remove(id); d.setDirty();
            EconData.get(sv).add(id, -bank(), "check over", 0);
            PadBuy.testAnyHeight = false;
            d.builds.values().removeIf(x -> x.payer().equals(id));
            pd.deeds.removeIf(c -> c.id >= 990001 && c.id <= 990008); pd.setDirty();
            force(false);
            r.done();
        }
    }
}
