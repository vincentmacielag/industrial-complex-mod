/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.site;

import net.indcomplex.core.Checks;
import net.indcomplex.space.SiteRec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** "/indc check rocket": building and flying a rocket from the player's side: clicks, steps, crew, pay. */
final class RocketCheck {
    private RocketCheck() {}

    static void init() { Checks.add("rocket", RocketCheck::run); }

    private static void run(Checks.Report r) {
        clicks(r);
        r.limit(20 * 60 * 15);
        new Site(r).start();
    }

    /** The mount is looked at from ten sides at arm's length: how many of those clicks reach its block, how many its drawn hull. */
    private static void clicks(Checks.Report r) {
        BlockPos at = new BlockPos(0, 100, 0);
        for (String piece : new String[]{"launch_mount", "propellant_tank", "flight_console", "flame_deflector", "tracking_dish"}) {
            int block = 0, hull = 0;
            for (Direction f : Direction.Plane.HORIZONTAL) {
                var parts = PieceHull.parts(new SiteRec(at, piece, f, "x"), 0, null, 0, null);
                double half = piece.equals("launch_mount") ? 4.75 : piece.equals("flame_deflector") ? 2.5 : 1.5, y = piece.equals("launch_mount") ? 2.6 : 0.8;
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    Vec3 eye = new Vec3(0.5 + Math.sin(a) * (half * 1.42 + 2), 100 + y, 0.5 + Math.cos(a) * (half * 1.42 + 2));
                    Vec3 end = eye.add(new Vec3(0.5, 100 + y, 0.5).subtract(eye).normalize().scale(4.5));
                    if (PieceHull.hit(parts, eye, end, 1e6, false) >= 0) hull++;
                    if (PieceShapes.of(piece, f).clip(eye, end, at) != null) block++;
                }
                if (piece.equals("launch_mount")) {
                    Vec3 below = new Vec3(3.5, 101.6, 3), above = new Vec3(3.5, 106, 3);
                    if (PieceHull.hit(parts, below, below.add(0, 4.5, 0), 1e6, false) >= 0) hull++;
                    if (PieceHull.hit(parts, above, above.add(0, -4.5, 0), 1e6, false) >= 0) hull++;
                }
            }
            int all = piece.equals("launch_mount") ? 40 : 32;
            r.check(piece + ": a click from every side counts (" + hull + " of " + all + "; on the bare block it was " + block + ")", hull == all);
        }
        var parts = PieceHull.parts(new SiteRec(at, "launch_mount", Direction.NORTH, "x"), 0, null, 0, null);
        r.check("a chest standing in the open bay of the mount still gets its own click",
                PieceHull.hit(parts, new Vec3(0.5, 101.6, 8), new Vec3(0.5, 101, 2), 4, false) < 0);
        var desk = PieceHull.parts(new SiteRec(at, "flight_console", Direction.NORTH, "x"), 0, null, 0, null);
        Vec3 eye = new Vec3(1.2, 101.62, -2), chest = new Vec3(2.5, 100.875, 0.5), ground = new Vec3(2.3, 100, 0.2);
        double c = chest.distanceTo(eye), n = ground.distanceTo(eye);
        r.check("a chest or the ground beside a console keeps its own click", PieceHull.hit(desk, eye, end(eye, chest), 1e6, false) >= 0 && PieceHull.hit(desk, eye, end(eye, chest), c, false) < 0 && PieceHull.hit(desk, eye, end(eye, ground), n, true) < 0);
        Vec3 out = new Vec3(0.5, 101.62, 7.5), under = new Vec3(0.5, 100, 4.2);
        double u = under.distanceTo(out);
        r.check("ground between the mount's legs opens the mount for empty hands only", PieceHull.hit(parts, out, end(out, under), u, true) >= 0 && PieceHull.hit(parts, out, end(out, under), u, false) < 0);
        r.check("nobody walks through a leg or the deck", PieceHull.solids(parts, new net.minecraft.world.phys.AABB(3.7, 100, 3.7, 4, 101.8, 4)).size() > 0
                && PieceHull.solids(parts, new net.minecraft.world.phys.AABB(3, 103.5, 0, 3.4, 105, 0.4)).size() > 0);
        r.check("the open bay can be walked into", PieceHull.solids(parts, new net.minecraft.world.phys.AABB(0.2, 100.1, 3.2, 0.8, 101.9, 3.8)).isEmpty());
        r.check("the rocket on the mount takes a click", PieceHull.hit(PieceHull.parts(new SiteRec(at, "launch_mount", Direction.NORTH, "x"), 0, PieceHull.rocket("heron", true), 0, null),
                new Vec3(0.5, 120, 4), new Vec3(0.5, 120, 0), 1e6, false) >= 0);
    }

    private static Vec3 end(Vec3 eye, Vec3 at) { return eye.add(at.subtract(eye).normalize().scale(4.5)); }

    /** A real site in the test world, worked by a test player from an empty mount to a paid crew flight, and a second flight that fails. */
    private static final class Site {
        private static final java.util.UUID ID = new java.util.UUID(0x043L, 0x0c4e41L);
        private static final BlockPos M = new BlockPos(30048, -59, 30048);
        private final Checks.Report r;
        private final net.minecraft.server.level.ServerLevel lv;
        private final net.indcomplex.space.SpaceData d;
        private final net.minecraft.server.level.ServerPlayer p;
        private final String owner = "p:" + ID;
        private final net.indcomplex.property.Claim deed = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, -4043);
        private final BlockPos g = M.offset(0, 0, 14);

        Site(Checks.Report r) {
            this.r = r;
            lv = r.server.overworld();
            d = net.indcomplex.space.SpaceData.get(r.server);
            p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "RocketCheck"));
        }

        private void force(boolean on) { for (int x = -4; x <= 5; x++) for (int z = -4; z <= 5; z++) { if (on) lv.getChunk((M.getX() >> 4) + x, (M.getZ() >> 4) + z); lv.setChunkForced((M.getX() >> 4) + x, (M.getZ() >> 4) + z, on); } }
        private void put(BlockPos at, String id) { lv.setBlock(at, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("indcomplex:" + id)).defaultBlockState(), 3); }
        private net.minecraft.nbt.CompoundTag state() {
            var v = Assembly.find(d, M, owner);
            return MountMenu.state(p, d, M, owner, v == null ? Mission.type(d, M, owner) : v.type, "", true);
        }
        private String act(String act, net.minecraft.nbt.CompoundTag t) { MountMenu.handle(p, M, act, t); return ""; }
        private static net.minecraft.nbt.CompoundTag tag(String k, String v) { var t = new net.minecraft.nbt.CompoundTag(); t.putString(k, v); return t; }
        private long money() { return net.indcomplex.economy.Bank.balance(p); }
        private void give(String id, int n) { while (n > 0) { var s = new net.minecraft.world.item.ItemStack(Assembly.item(id)); int k = Math.min(n, s.getMaxStackSize()); s.setCount(k); p.getInventory().add(s); n -= k; } }

        private net.minecraft.nbt.CompoundTag drive(StringBuilder path) {
            for (int i = 0; i < 40; i++) {
                var t = state();
                String next = t.getString("nextAct");
                path.append(t.getInt("step")).append(next.isEmpty() ? "-" : next).append(' ');
                if (next.equals("go")) return t;
                if (!next.isEmpty()) {
                    var a = new net.minecraft.nbt.CompoundTag();
                    a.putLong("total", t.getLong("nextMoney"));
                    long before = money();
                    act(next, a);
                    if (next.equals("buyall")) r.check("rocket: Buy all takes exactly the price on the button", before - money() == t.getLong("nextMoney"), before - money());
                    continue;
                }
                var v = Assembly.find(d, M, owner);
                if (v != null && v.readyAt > 0) { v.readyAt = 1; Assembly.finishDue(d, lv.getGameTime()); continue; }
                boolean gave = false;
                for (var x : t.getList("kit", 10)) {
                    var k = (net.minecraft.nbt.CompoundTag) x;
                    int n = k.getInt("need") - k.getInt("have") - k.getInt("carry");
                    if (n > 0 && k.getLong("price") == 0) { give(k.getString("id"), n); gave = true; }
                }
                if (!gave) return t;
            }
            return state();
        }

        void start() {
            try { go(); } catch (Exception e) { net.indcomplex.IndComplex.LOG.error("rocket check", e); r.check("rocket: ran without an error", false, e); end(); }
        }
        private void go() {
            force(true);
            deed.x0 = M.getX() - 60; deed.z0 = M.getZ() - 60; deed.x1 = M.getX() + 60; deed.z1 = M.getZ() + 60; deed.owner = ID; deed.ownerName = "RocketCheck";
            net.indcomplex.property.PropertyData.get(lv).deeds.add(deed);
            p.moveTo(M.getX() + 8, M.getY(), M.getZ() + 8);
            p.getInventory().clearContent();
            net.indcomplex.economy.Bank.deposit(p, 90_000_000, "rocket check");
            put(M, "launch_mount");
            var t = state();
            r.check("rocket: an empty mount asks for the rocket first", t.getInt("step") == 1 && t.getString("next").startsWith("Choose the rocket"), t.getString("next"));

            // the Argosy's cabin: three capsules, one price
            put(g, "crew_gantry");
            long cap = net.indcomplex.space.crew.MountCrew.price(), base = net.indcomplex.economy.Prices.base(net.indcomplex.space.crew.MountCrew.CAPSULE);
            double bid = net.indcomplex.economy.Prices.topBid(net.indcomplex.space.crew.MountCrew.CAPSULE, net.indcomplex.economy.Bank.day(r.server));
            r.check("rocket: a bought capsule costs more than anybody pays for one", cap > base * 1.3 && cap > bid * 1.3, cap + " base " + base + " best buyer " + bid);
            act("pick", tag("pick", net.indcomplex.space.Big.ANVIL));
            t = state();
            r.check("rocket: the Argosy asks for three capsules", t.getInt("capsNeed") == 3 && t.getLong("capsPrice") == cap * 3, t.getInt("capsNeed"));
            long before = money();
            var o = tag("s", "crew"); o.putLong("total", cap * 3);
            act("order", o);
            act("order", o);
            r.check("rocket: three capsules are paid once and fitted", before - money() == cap * 3 && state().getInt("caps") == 3, before - money());
            net.indcomplex.space.crew.Trip.gantry(p, g, "unfit");
            r.check("rocket: they come back as three real capsules", p.getInventory().countItem(Assembly.item(net.indcomplex.space.crew.MountCrew.CAPSULE)) == 3 && state().getInt("caps") == 0);
            p.getInventory().clearContent();

            stack(cap);

            // the Heron, for fun first
            act("pick", tag("pick", net.indcomplex.space.Kits.HERON));
            t = state();
            r.check("rocket: missing site pieces come before parts", t.getInt("step") == 1 && t.getString("next").contains("Landing Pad"), t.getString("next"));
            put(M.offset(40, 0, 0), "landing_pad"); put(M.offset(-12, 0, 0), "flight_console"); put(M.offset(-16, 0, 6), "tracking_dish"); put(M.offset(-16, 0, -10), "propellant_tank");
            for (String[] x : new String[][] {{"crew_gantry"}, {"launch_mount"}, {"landing_pad"}, {"flight_console"}, {"tracking_dish"}, {"propellant_tank"}})
                r.check("rocket: the shop named on the screen sells " + x[0], net.indcomplex.economy.Catalog.sells("hartmann_machine_tools", "indcomplex:" + x[0], net.indcomplex.economy.Bank.day(r.server)));
            t = state();
            r.check("rocket: then the mission", t.getInt("step") == 2 && t.getString("nextAct").isEmpty(), t.getString("next"));
            act("mission", tag("m", Mission.FLY));
            StringBuilder path = new StringBuilder();
            t = drive(path);
            r.check("rocket: Just fly leads to LAUNCH without a job", t.getString("nextAct").equals("go"), path + t.getString("next"));
            r.check("rocket: no capsule is drawn before one is fitted", !net.indcomplex.moon2.Capsules.on(r.server, M, owner));
            o.putLong("total", cap);
            act("order", o);
            r.check("rocket: the capsule is on the rocket as soon as it is fitted", net.indcomplex.moon2.Capsules.on(r.server, M, owner) && state().getString("look").contains("on top of the rocket"), state().getString("look"));
            act("crew_board", new net.minecraft.nbt.CompoundTag());
            r.check("rocket: Board on the mount screen takes a seat", state().getBoolean("seated") && state().getList("seats", 8).size() == 1);
            act("crew_board", new net.minecraft.nbt.CompoundTag());

            var sat = net.indcomplex.space.contracts.Payouts.checkJob(d, owner, ID, net.indcomplex.economy.Bank.day(r.server));
            sat.putString("kind", "network");
            var pick = Mission.chosen(d, M, owner);
            r.check("rocket: a job this flight does not carry stays open and the capsule stays on", pick.equals(Mission.FLY) && !Mission.flies(pick, sat) && net.indcomplex.moon2.Capsules.on(r.server, M, owner)
                    && !state().getCompound("job").getBoolean("flies"));
            net.indcomplex.space.contracts.Payouts.checkDrop(d, owner);

            // a job no Heron flies: the mount says what flies it and offers the way on
            for (String[] k : new String[][] {{net.indcomplex.space.Big.HEAVY, "Anvil"}, {net.indcomplex.moon2.Kinds.MOON_CARGO, "Moon Base Console"}}) {
                net.indcomplex.space.contracts.Payouts.checkJob(d, owner, ID, net.indcomplex.economy.Bank.day(r.server)).putString("kind", k[0]);
                boolean told = true;
                for (String m : new String[] {Mission.SAT, Mission.CREW}) {
                    act("mission", tag("m", m));
                    t = state();
                    told &= t.getString("next").contains(k[1]) && t.getString("nextAct").equals("justfly");
                }
                act("justfly", new net.minecraft.nbt.CompoundTag());
                r.check("rocket: a Heron with a " + k[0] + " job says what flies it, and can just fly", told && state().getString("nextAct").equals("go"), t.getString("next") + " / " + state().getString("next"));
                net.indcomplex.space.contracts.Payouts.checkDrop(d, owner);
            }

            // saved and loaded again
            var copy = net.indcomplex.space.SpaceData.load(d.save(new net.minecraft.nbt.CompoundTag(), r.server.registryAccess()), r.server.registryAccess());
            r.check("rocket: the mount's choices survive a restart", Mission.chosen(copy, M, owner).equals(Mission.FLY) && Mission.type(copy, M, owner).equals(net.indcomplex.space.Kits.HERON));

            // people for a government
            act("mission", tag("m", Mission.CREW));
            crewJob("the crew job", true, this::second);
        }

        /** A finished stack with a crew job: cabin, then a seat, only then LAUNCH; and the console's own load and static fire buttons. */
        private void stack(long cap) {
            java.util.List<BlockPos> put = bigSite();
            var a = MountMenu.anvil(null, M, owner);
            var s = MountMenu.argosy(d, M, owner);
            for (var v : new net.indcomplex.space.Vehicle[] {a, s}) { v.state = net.indcomplex.space.Vehicle.State.READY; d.vehicles.put(v.id, v); }
            a.oxygen = net.indcomplex.space.Big.STACK_OXYGEN - 5;
            net.indcomplex.space.Big.setMethane(a, net.indcomplex.space.Big.STACK_METHANE);
            d.changed();
            var c = MountMenu.consoleStep(p, d, M, owner);
            r.check("rocket: the console has Load propellant, grey without any", c.getString("label").equals("Load propellant") && c.getString("act").isEmpty(), c);
            give(net.indcomplex.space.Kits.OXYGEN, 5);
            boolean load = MountMenu.consoleStep(p, d, M, owner).getString("act").equals("load");
            String said = MountMenu.consoleAct(p, d, M, owner, "load");
            c = MountMenu.consoleStep(p, d, M, owner);
            r.check("rocket: the console loads it, then has Static fire", load && a.oxygen == net.indcomplex.space.Big.STACK_OXYGEN && c.getString("act").equals("test"), said + " " + c);
            said = MountMenu.consoleAct(p, d, M, owner, "test");
            var f = d.activeFlightAt(M);
            r.check("rocket: the console starts the static fire", f != null && f.profile.equals(net.indcomplex.space.Profiles.STATIC_FIRE), said);
            if (f != null) d.flights.remove(f.id);
            for (var v : new net.indcomplex.space.Vehicle[] {a, s}) v.state = net.indcomplex.space.Vehicle.State.READY;
            a.staticFired = true;
            r.check("rocket: after a passed one only Launch is left", MountMenu.consoleStep(p, d, M, owner).isEmpty());

            net.indcomplex.space.contracts.Payouts.checkJob(d, owner, ID, net.indcomplex.economy.Bank.day(r.server)).putString("kind", net.indcomplex.moon2.Kinds.CREW_ORBIT);
            var t = state();
            r.check("rocket: a crew job on a stack asks for the cabin", t.getString("nextAct").equals("buyall") && t.getLong("nextMoney") == cap * 3
                    && !net.indcomplex.space.crew.MountCrew.unpaid(p, M, owner, true, "crew_orbit").isEmpty(), t.getString("next") + t.getLong("nextMoney"));
            var b = new net.minecraft.nbt.CompoundTag(); b.putLong("total", t.getLong("nextMoney"));
            act("buyall", b);
            t = state();
            r.check("rocket: then for a player aboard, not for the launch", t.getString("nextAct").equals("crew_board") && t.getString("next").contains("player aboard"), t.getString("next"));
            act("crew_board", new net.minecraft.nbt.CompoundTag());
            t = state();
            r.check("rocket: with a seat taken it leads to LAUNCH", t.getString("nextAct").equals("go"), t.getString("next") + " " + t.getString("poll"));
            p.moveTo(M.getX() + 8, M.getY(), M.getZ() + 80);
            r.check("rocket: a seat whose player walked off does not count", state().getString("nextAct").isEmpty(), state().getString("next"));
            p.moveTo(M.getX() + 8, M.getY(), M.getZ() + 8);

            // a guest in orbit cannot spend the owner's Moon propellant
            var trips = net.indcomplex.space.crew.TripData.get(r.server);
            var away = new net.indcomplex.space.crew.TripData.Away();
            away.gantry = g; away.guest = true;
            trips.away.put(ID, away);
            String no = net.indcomplex.space.crew.Trip.depart(p);
            away.guest = false;
            String member = net.indcomplex.space.crew.Trip.depart(p);
            trips.away.remove(ID);
            r.check("rocket: a guest cannot set off for the Moon, a member gets as far as the lander", no.contains("guest") && member.contains("Moon Lander"), no + " / " + member);

            net.indcomplex.space.contracts.Payouts.checkDrop(d, owner);
            trips.gantries.get(g).seats.clear();
            net.indcomplex.space.crew.Trip.gantry(p, g, "unfit");
            p.getInventory().clearContent();
            d.vehicles.remove(a.id); d.vehicles.remove(s.id);
            for (BlockPos q : put) { lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16); d.removePiece(q); }
            d.changed();
        }

        /** The catch tower and what else a stack needs around the mount. */
        private java.util.List<BlockPos> bigSite() {
            java.util.List<BlockPos> put = new java.util.ArrayList<>();
            for (int y = 0; y < 8; y++) put.add(M.offset(10, y, 0));
            for (BlockPos q : put) put(q, "tower_section");
            for (int x = 9; x <= 11; x += 2) { put(M.offset(x, 7, 0), "catch_arm"); put.add(M.offset(x, 7, 0)); }
            for (int i = 0; i < 4; i++) { put(M.offset(-14, 0, -12 + 6 * i), "propellant_tank"); put.add(M.offset(-14, 0, -12 + 6 * i)); }
            for (int i = 0; i < 2; i++) {
                put(M.offset(-19, 0, 6 * i), "flight_console"); put.add(M.offset(-19, 0, 6 * i));
                put(M.offset(-24, 0, 6 * i), "tracking_dish"); put.add(M.offset(-24, 0, 6 * i));
            }
            return put;
        }

        private void crewJob(String what, boolean good, Runnable then) {
            var t = state();
            int id = -1;
            for (var x : t.getList("offers", 10)) if (((net.minecraft.nbt.CompoundTag) x).getString("kind").equals("Crew to orbit")) id = ((net.minecraft.nbt.CompoundTag) x).getInt("id");
            if (!r.check("rocket: " + what + " is offered on the mount screen", id >= 0 && t.getInt("step") == 2, t.getString("next"))) { end(); return; }
            var a = new net.minecraft.nbt.CompoundTag(); a.putInt("id", id);
            act("accept", a);
            var job = net.indcomplex.space.SpaceApi.money.accepted(r.server, owner);
            long pay = job.getLong("pay"), owed = net.indcomplex.space.contracts.Payouts.waiting(d, owner);
            StringBuilder path = new StringBuilder();
            t = drive(path);
            r.check("rocket: " + what + " leads to LAUNCH", t.getString("nextAct").equals("go") && t.getCompound("job").getBoolean("flies"), path + t.getString("next"));
            act("go", new net.minecraft.nbt.CompoundTag());
            var f = d.activeFlightAt(M);
            if (!r.check("rocket: " + what + " started", f != null && f.offerId == id && f.reveal.getBoolean("capsule"), net.indcomplex.space.SpaceApi.launch.poll(p, M))) { end(); return; }
            var odds = net.indcomplex.space.flight.Outcome.odds(r.server, Assembly.find(d, M, owner));
            if (good) for (long k = 1; k < 5000 && !f.outcome.getString("fail").isEmpty(); k++) { f.seed = k; f.outcome = net.indcomplex.space.flight.Outcome.draw(odds, k); }
            else { long k = 1; while (k < 200_000 && !f.outcome.getString("fail").equals("ascent")) { f.seed = k; f.outcome = net.indcomplex.space.flight.Outcome.draw(odds, k); k++; } }
            f.startTick = lv.getGameTime();   // a test player is not online, so the countdown would stop itself
            wait(f, 0, () -> {
                long got = net.indcomplex.space.contracts.Payouts.waiting(d, owner) - owed;
                r.check("rocket: " + what + (good ? " is paid once" : " failed and pays nothing"), got == (good ? pay : 0) && net.indcomplex.space.SpaceApi.money.accepted(r.server, owner).isEmpty(), got + " of " + pay + ", " + f.outcome.getString("fail"));
                then.run();
            });
        }
        private void wait(net.indcomplex.space.Flight f, int n, Runnable then) {
            if (!f.active() || n > 100) { r.check("rocket: the flight came to its end", !f.active(), f.state); then.run(); return; }
            r.after(100, () -> wait(f, n + 1, then));
        }
        private void second() {
            r.check("rocket: the capsule is still at the gantry after the flight", state().getInt("caps") == 1);
            d.bag(net.indcomplex.space.SpaceData.BAG_OFFERS).getCompound("owners").getCompound(owner).remove("crew_orbitDay");
            crewJob("a second crew job", false, this::satellite);
        }

        // ---- every kind of job once more, from Accept at the console to the pay

        private static final String CREW_ORBIT = net.indcomplex.moon2.Kinds.CREW_ORBIT, CREW_MOON = net.indcomplex.moon2.Kinds.CREW_MOON, CARGO = net.indcomplex.moon2.Kinds.MOON_CARGO,
                ORBIT = net.indcomplex.moon2.Kinds.ARGOSY_ORBIT, MOON = net.indcomplex.moon2.Kinds.ARGOSY_MOON, HEAVY = net.indcomplex.space.Big.HEAVY;
        private final BlockPos desk = M.offset(-12, 0, 0);
        private java.util.List<BlockPos> tower = java.util.List.of();
        private long before;
        private long waiting() { return net.indcomplex.space.contracts.Payouts.waiting(d, owner); }
        private net.indcomplex.space.ConsoleTabs.Source jobs() { return net.indcomplex.space.ConsoleTabs.get("contracts"); }
        private java.util.List<net.minecraft.nbt.CompoundTag> open(String kind) {
            java.util.List<net.minecraft.nbt.CompoundTag> l = new java.util.ArrayList<>();
            for (var x : jobs().state(p, owner, desk).getList("offers", 10)) {
                var o = (net.minecraft.nbt.CompoundTag) x;
                if (kind.equals("sat") ? o.getString("supply").startsWith("They supply the satellite") : o.getString("kind").equals(kind)) l.add(o);
            }
            return l;
        }
        /** A new day for this kind, and one of its offers accepted at the console. Empty = refused. */
        private net.minecraft.nbt.CompoundTag take(String kind) {
            var bag = d.bag(net.indcomplex.space.SpaceData.BAG_OFFERS);
            bag.getCompound("taken").remove(owner);
            var mine = bag.getCompound("owners").getCompound(owner);
            mine.remove(kind.equals("sat") ? "day" : kind + "Day");
            if (!kind.equals("sat")) mine.getList("list", 10).removeIf(x -> ((net.minecraft.nbt.CompoundTag) x).getString("kind").equals(kind));
            var l = open(kind);
            if (l.isEmpty()) { r.check("pay: " + kind + " is offered at the console", false); return new net.minecraft.nbt.CompoundTag(); }
            var o = l.get(0);
            r.check("pay: the " + kind + " row shows pay, cost and what is kept", o.getLong("cost") > 0 && o.getLong("keep") == o.getLong("pay") - o.getLong("cost") && o.getLong("keep") > 0,
                    o.getLong("pay") + " - " + o.getLong("cost") + " = " + o.getLong("keep"));
            var a = new net.minecraft.nbt.CompoundTag(); a.putInt("id", o.getInt("id"));
            String said = jobs().act(p, owner, desk, "accept", a);
            var job = net.indcomplex.space.SpaceApi.money.accepted(r.server, owner);
            r.check("pay: " + kind + " accepted at the pay shown", job.getInt("id") == o.getInt("id") && job.getLong("pay") == o.getLong("pay"), said);
            before = waiting();
            return job;
        }
        private void paid(String what, long pay) {
            r.check("pay: " + what + (pay > 0 ? " pays " + String.format("%,d", pay) + ", once" : " pays nothing"), waiting() - before == pay
                    && (pay == 0 || net.indcomplex.space.SpaceApi.money.accepted(r.server, owner).isEmpty()), waiting() - before);
            before = waiting();
        }
        private void heron() {
            d.vehicles.values().removeIf(v -> v.owner.equals(owner));
            var v = MountMenu.orNew(null, M, owner, net.indcomplex.space.Kits.HERON);
            v.state = net.indcomplex.space.Vehicle.State.READY; v.staticFired = v.serviced = true;
            for (var e : net.indcomplex.space.Kits.HERON_UPPER.entrySet()) v.upperBought.putInt(e.getKey(), e.getValue());
            v.oxygen = net.indcomplex.space.Kits.propellant(v.type).get(net.indcomplex.space.Kits.OXYGEN);
            v.kerosene = net.indcomplex.space.Kits.propellant(v.type).get(net.indcomplex.space.Kits.KEROSENE);
            d.vehicles.put(v.id, v); d.changed();
        }
        private void stackReady() {
            d.vehicles.values().removeIf(v -> v.owner.equals(owner));
            var a = MountMenu.anvil(null, M, owner);
            var s = MountMenu.argosy(d, M, owner);
            for (var v : new net.indcomplex.space.Vehicle[] {a, s}) { v.state = net.indcomplex.space.Vehicle.State.READY; v.serviced = true; d.vehicles.put(v.id, v); }
            a.oxygen = net.indcomplex.space.Big.STACK_OXYGEN; a.staticFired = true;
            net.indcomplex.space.Big.setMethane(a, net.indcomplex.space.Big.STACK_METHANE);
            d.changed();
        }
        /** LAUNCH on the mount, then the whole flight with its clock turned faster. fail = "" or "ascent". */
        private void fly(String what, String fail, Runnable then) {
            act("go", new net.minecraft.nbt.CompoundTag());
            var f = d.activeFlightAt(M);
            if (!r.check("pay: " + what + " lifts off", f != null, net.indcomplex.space.SpaceApi.launch.poll(p, M))) { end(); return; }
            var o = new net.minecraft.nbt.CompoundTag();
            o.putString("fail", fail); o.putInt("failAt", fail.isEmpty() ? 0 : 600); o.putInt("out", -1); o.putInt("outAt", 0);
            f.outcome = o;
            f.startTick = lv.getGameTime();
            Runnable first = ignited;
            ignited = null;
            Runnable go = () -> quick(f, 0, () -> { try { then.run(); } catch (Exception e) { net.indcomplex.IndComplex.LOG.error("rocket check", e); r.check("pay: ran without an error", false, e); end(); } });
            if (first == null) go.run(); else r.after(10, () -> { first.run(); go.run(); });
        }
        private Runnable ignited, risen;
        private void quick(net.indcomplex.space.Flight f, int n, Runnable then) {
            if (!f.active()) { then.run(); return; }
            if (n > 80) { r.check("pay: the flight came to its end", false, f.state); then.run(); return; }
            if (risen != null && trips().away.containsKey(ID)) { risen.run(); risen = null; }
            f.startTick -= 300;
            r.after(5, () -> quick(f, n + 1, then));
        }
        private void sit() { net.indcomplex.space.crew.Trip.standIn = p; if (!state().getBoolean("seated")) act("crew_board", new net.minecraft.nbt.CompoundTag()); }
        private void moonLoad() {
            int[] m = state().getIntArray("moonLoad");
            give(net.indcomplex.space.Kits.OXYGEN, m[1] - m[0]); give(net.indcomplex.space.Big.METHANE, m[3] - m[2]);
            act("crew_fuel", new net.minecraft.nbt.CompoundTag());
        }
        private net.indcomplex.space.crew.TripData trips() { return net.indcomplex.space.crew.TripData.get(r.server); }

        private void satellite() {
            p.getInventory().clearContent();
            r.check("pay: the Jobs tab opens on the Heron at a Heron pad", jobs().state(p, owner, desk).getString("group").equals("heron"));
            for (String k : new String[] {HEAVY, ORBIT, MOON}) {
                var l = open(k);
                var a = new net.minecraft.nbt.CompoundTag(); if (!l.isEmpty()) a.putInt("id", l.get(0).getInt("id"));
                String said = jobs().act(p, owner, desk, "accept", a);
                r.check("pay: two " + k + " jobs a day are shown grey before the rocket is built, and cannot be taken", l.size() == 2 && l.stream().allMatch(o -> o.getString("no").equals("Build an Anvil and an Argosy to take this."))
                        && said.equals("Build an Anvil and an Argosy to take this.") && net.indcomplex.space.SpaceApi.money.accepted(r.server, owner).isEmpty(), l.size() + " " + said);
            }
            heron();
            trips().gantry(g).seats.clear();
            long pay = take("sat").getLong("pay");
            fly("a satellite", "", () -> { paid("a satellite job on the Heron", pay); bare(); });
        }
        /** The capsule comes off between ignition and liftoff. */
        private void bare() {
            heron();
            take(net.indcomplex.moon2.Kinds.CREW_ORBIT);
            boolean[] was = new boolean[2];
            ignited = () -> {
                var f = d.activeFlightAt(M);
                was[0] = f != null && f.reveal.getBoolean("capsule");
                net.indcomplex.space.crew.Trip.gantry(p, g, "unfit");
                was[1] = state().getInt("caps") == 0;
            };
            fly("a Heron crew job", "", () -> {
                r.check("pay: its capsule was taken off after ignition", was[0] && was[1], was[0] + " " + was[1]);
                paid("a Heron whose capsule stayed on the ground", 0);
                net.indcomplex.space.contracts.Payouts.checkDrop(d, owner);
                net.indcomplex.space.crew.Trip.gantry(p, g, "fit_capsule");
                heronMoon();
            });
        }
        private void heronMoon() {
            heron();
            var t = trips().gantry(g);
            t.lander = (net.minecraft.nbt.CompoundTag) new net.minecraft.world.item.ItemStack(Assembly.item(net.indcomplex.space.crew.MountCrew.LANDER)).save(r.server.registryAccess());
            long pay = take(CREW_MOON).getLong("pay");
            r.check("pay: a crew Moon job with a Moon Lander is worth 2,500,000", pay == net.indcomplex.space.SpaceConfig.fee(CREW_MOON), pay);
            moonLoad(); suit(); sit();
            fly("a crew Moon job on the Heron", "", () -> {
                paid("reaching orbit with a Moon job", 0);
                String no = net.indcomplex.space.crew.Trip.depart(p);
                net.indcomplex.space.crew.Trip.toMoon(p);
                r.check("pay: the lander left for the Moon", no.isEmpty(), no);
                paid("a crew Moon job with the Moon Lander", pay);
                net.indcomplex.space.crew.Trip.checkEnd(r.server, ID);
                cargo();
            });
        }
        private void cargo() {
            // a base on record is all the offer asks for; the cargo ship's own flight is the Moon base check's
            var bases = net.indcomplex.moonbase.BaseData.get(r.server);
            bases.base(owner).putInt("slot", 4043);
            long pay = take(CARGO).getLong("pay");
            boolean aboard = net.indcomplex.space.contracts.Payouts.board(r.server, owner), twice = net.indcomplex.space.contracts.Payouts.board(r.server, owner);
            paid("a pod still on its way", 0);
            var gov = new net.minecraft.nbt.CompoundTag(); gov.putBoolean("gov", true); gov.putUUID("by", ID);
            bases.bases().remove(owner);
            // the first cargo landing has its own reward, taken before so that only the job counts here
            net.indcomplex.moon2.Firsts.cargoLanded(r.server, owner, new net.minecraft.nbt.CompoundTag());
            before = waiting();
            net.indcomplex.moon2.Firsts.cargoLanded(r.server, owner, gov);
            net.indcomplex.moon2.Firsts.cargoLanded(r.server, owner, gov);
            r.check("pay: the pod goes aboard once", aboard && !twice);
            paid("a Moon cargo job", pay);
            // the big rocket
            var t = trips().gantry(g);
            t.capsule = new net.minecraft.nbt.CompoundTag(); t.lander = new net.minecraft.nbt.CompoundTag(); t.seats.clear(); t.oxygen = t.methane = 0;
            d.vehicles.values().removeIf(v -> v.owner.equals(owner));
            tower = bigSite();
            r.check("pay: the Jobs tab opens on the big rocket at a catch tower", jobs().state(p, owner, desk).getString("group").equals("big"));
            r.check("pay: a Heron is told that it cannot fly the big rocket's jobs", net.indcomplex.space.crew.MountCrew.unpaid(p, M, owner, false, MOON).contains("Anvil with an Argosy")
                    && net.indcomplex.space.crew.MountCrew.unpaid(p, M, owner, false, ORBIT).contains("Anvil with an Argosy"));
            stackReady();
            staff();
            r.check("pay: with the stack built its jobs can be taken", open(HEAVY).stream().noneMatch(o -> o.contains("no")) && open(MOON).stream().noneMatch(o -> o.contains("no")));
            long h = take(HEAVY).getLong("pay");
            fly("a heavy job", "", () -> { paid("a heavy job", h); empty(); });
        }
        /** Offers count the hired crew's share before the job is taken, and only where the crew flies it. */
        private void staff() {
            var hired = net.indcomplex.manage.ManageData.get(r.server).of(owner).staff;
            long free = open(HEAVY).get(0).getLong("keep");
            for (var role : new net.indcomplex.hq.my.StaffRole[] {net.indcomplex.hq.my.StaffRole.PAD_CREW, net.indcomplex.hq.my.StaffRole.PAD_CREW, net.indcomplex.hq.my.StaffRole.FLIGHT_CONTROLLER}) {
                var h = new net.indcomplex.manage.ManageData.Hire(); h.role = role.name(); hired.add(h);
            }
            var o = open(HEAVY).get(0);
            long mine = open(MOON).get(0).getLong("staff");
            net.indcomplex.manage.ManageData.get(r.server).accounts.remove(owner);
            r.check("pay: a heavy offer counts the hired crew's 20 percent, a job you fly yourself does not", o.getLong("staff") == o.getLong("fee") / 5 && o.getLong("staff") > 0
                    && o.getLong("keep") == free - o.getLong("staff") && o.getLong("keep") == o.getLong("pay") - o.getLong("cost") && mine == 0, o.getLong("staff") + " " + mine);
        }
        private void empty() {
            stackReady();
            for (int i = 0; i < 3; i++) trips().gantry(g).deck.add((net.minecraft.nbt.CompoundTag) new net.minecraft.world.item.ItemStack(Assembly.item(net.indcomplex.space.crew.MountCrew.CAPSULE)).save(r.server.registryAccess()));
            take(ORBIT);
            r.check("pay: the mount screen shows pay, cost and what is kept of the job", state().getCompound("job").getLong("keep") > 0 && state().getCompound("job").getBoolean("flies"));
            fly("an Argosy with empty seats", "", () -> {
                paid("an Argosy crew job without anybody aboard", 0);
                stackReady(); sit();
                act("go", new net.minecraft.nbt.CompoundTag());
                String no = net.indcomplex.space.SpaceApi.launch.abort(p, M);
                r.check("pay: a stopped countdown", no.isEmpty() && d.activeFlightAt(M) == null, no);
                paid("a stopped countdown", 0);
                fly("an Argosy that breaks up", "ascent", () -> { paid("a failed Argosy crew flight", 0); away(); });
            });
        }
        /** The same break-up, but the player logs off on the way up. */
        private void away() {
            trips().away.remove(ID);
            stackReady(); sit();
            risen = () -> net.indcomplex.space.crew.Trip.checkLogOff(r.server, ID);
            fly("an Argosy whose crew logs off", "ascent", () -> {
                var a = trips().away.get(ID);
                r.check("pay: he had logged off on the way up and never counts as in orbit", risen == null && a != null && a.ship == null && a.phase == net.indcomplex.space.crew.TripData.Phase.ASCENT, a == null ? "no record" : a.phase);
                paid("a failed Argosy crew flight with the crew logged off", 0);
                r.check("pay: its job is still open", !net.indcomplex.space.SpaceApi.money.accepted(r.server, owner).isEmpty());
                orbit();
            });
        }
        private void orbit() {
            trips().away.remove(ID);
            stackReady(); sit();
            // the same job, still open after the failed flight
            long pay = net.indcomplex.space.SpaceApi.money.accepted(r.server, owner).getLong("pay");
            r.check("pay: an Argosy crew orbit job is worth 3,000,000 and its costs", pay > net.indcomplex.space.SpaceConfig.fee(ORBIT), pay);
            fly("an Argosy crew to orbit", "", () -> {
                var away = trips().away.get(ID);
                r.check("pay: the player went up with the Argosy", away != null && away.phase == net.indcomplex.space.crew.TripData.Phase.ORBIT && away.ship != null);
                paid("an Argosy crew orbit job", pay);
                // a Moon job taken now is not for the flight that is already up there
                take(MOON);
                moonLoad(); suit();
                String no = net.indcomplex.space.crew.Trip.depart(p);
                net.indcomplex.space.crew.Trip.toMoon(p);
                r.check("pay: the Argosy left for the Moon", no.isEmpty(), no);
                r.check("pay: a Moon job taken after liftoff is not earned by that flight", !net.indcomplex.space.SpaceApi.money.accepted(r.server, owner).isEmpty() && waiting() - before <= net.indcomplex.moon2.Firsts.CREW_REWARD, waiting() - before);
                net.indcomplex.space.crew.Trip.checkEnd(r.server, ID);
                String said = jobs().act(p, owner, desk, "drop", new net.minecraft.nbt.CompoundTag());
                before = waiting();
                r.check("pay: a job given up pays nothing and does not come back today", open(MOON).size() == 1 && net.indcomplex.space.SpaceApi.money.accepted(r.server, owner).isEmpty(), said + open(MOON).size());
                paid("giving a job up", 0);
                moon();
            });
        }
        private void moon() {
            stackReady();
            // nobody has landed yet as far as the first-crew bonus knows: the paid landing must not add it
            for (String k : new String[] {owner, "person:" + ID}) d.bag(net.indcomplex.space.SpaceData.BAG_FIRSTS).getCompound(k).remove("moon_crew");
            long pay = take(MOON).getLong("pay");
            r.check("pay: an Argosy crew Moon job is worth 6,000,000 and its costs", pay > net.indcomplex.space.SpaceConfig.fee(MOON), pay);
            var again = net.indcomplex.space.SpaceData.load(d.save(new net.minecraft.nbt.CompoundTag(), r.server.registryAccess()), r.server.registryAccess());
            r.check("pay: an accepted job keeps its pay over a restart", net.indcomplex.space.contracts.Payouts.acceptedJob(again, owner).getLong("pay") == pay);
            moonLoad(); suit(); sit();
            fly("an Argosy crew to the Moon", "", () -> {
                paid("an Argosy in orbit with a Moon job", 0);
                String no = net.indcomplex.space.crew.Trip.depart(p);
                net.indcomplex.space.crew.Trip.toMoon(p);
                r.check("pay: the Argosy left for the Moon", no.isEmpty(), no);
                paid("an Argosy crew Moon job, with no first-crew bonus on top,", pay);
                var saved = net.indcomplex.space.SpaceData.load(d.save(new net.minecraft.nbt.CompoundTag(), r.server.registryAccess()), r.server.registryAccess());
                r.check("pay: after a restart the money is still there and the job is gone", net.indcomplex.space.contracts.Payouts.waiting(saved, owner) == waiting() && net.indcomplex.space.contracts.Payouts.acceptedJob(saved, owner) == null);
                net.indcomplex.space.crew.Trip.toMoon(p);
                paid("standing on the Moon", 0);
                net.indcomplex.space.crew.Trip.checkEnd(r.server, ID);
                end();
            });
        }
        private void suit() {
            var M2 = new net.minecraft.world.item.ItemStack[] {new net.minecraft.world.item.ItemStack(net.indcomplex.moonbase.Moonbase.HELMET.get()), new net.minecraft.world.item.ItemStack(net.indcomplex.moonbase.Moonbase.TORSO.get()),
                    new net.minecraft.world.item.ItemStack(net.indcomplex.moonbase.Moonbase.LEGS.get()), new net.minecraft.world.item.ItemStack(net.indcomplex.moonbase.Moonbase.BOOTS.get())};
            for (int i = 0; i < 4; i++) p.getInventory().armor.set(3 - i, M2[i]);
        }
        /** The test player's footprint, firsts and trip go again. */
        private void forget() {
            net.indcomplex.space.crew.Trip.standIn = null;
            net.indcomplex.space.crew.Trip.checkEnd(r.server, ID);
            p.getInventory().clearContent();
            for (BlockPos q : tower) { lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16); d.removePiece(q); }
            d.bag(net.indcomplex.space.SpaceData.BAG_FIRSTS).remove(owner);
            d.bag(net.indcomplex.space.SpaceData.BAG_FIRSTS).remove("person:" + ID);
            d.bag(net.indcomplex.space.SpaceData.BAG_OFFERS).getCompound("taken").remove(owner);
            var feet = net.indcomplex.moon2.Moon2Data.get(r.server);
            var moon = r.server.getLevel(net.indcomplex.space.moon.MoonTravel.MOON);
            for (String k : new java.util.ArrayList<>(feet.bag("feet").getAllKeys())) {
                if (!feet.bag("feet").getCompound(k).getString("who").equals("RocketCheck")) continue;
                if (moon != null) moon.removeBlock(BlockPos.of(Long.parseLong(k.substring(k.indexOf('|') + 1))), false);
                feet.bag("feet").remove(k);
            }
            feet.bag("footOf").remove(owner);
            feet.setDirty();
        }

        private void end() {
            forget();
            for (int x = -20; x <= 44; x++) for (int z = -14; z <= 18; z++) if (!lv.getBlockState(M.offset(x, 0, z)).isAir()) lv.setBlock(M.offset(x, 0, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            net.indcomplex.space.crew.TripData.get(r.server).gantries.remove(g);
            d.vehicles.values().removeIf(v -> v.owner.equals(owner));
            d.flights.values().removeIf(f -> f.owner.equals(owner));
            for (int x : new int[] {0, 40, -12, -16}) for (int z : new int[] {0, 6, -10}) d.removePiece(M.offset(x, 0, z));
            net.indcomplex.space.contracts.Payouts.checkDrop(d, owner);
            d.bag(net.indcomplex.space.SpaceData.BAG_OWED).remove(owner);
            d.bag("mountplan").remove(Long.toString(M.asLong()));
            d.changed();
            net.indcomplex.property.PropertyData.get(lv).deeds.remove(deed);
            force(false);
            r.done();
        }
    }
}
