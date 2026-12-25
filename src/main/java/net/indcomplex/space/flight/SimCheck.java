/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight;

import net.indcomplex.core.Checks;
import net.indcomplex.machine.Machines;
import net.indcomplex.space.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/**
 * SIM's part of /indc check space. Synchronous; does not call r.done(). Works on a scratch SpaceData that is never saved
 * to the world and never tells the listeners, so no real record, item or dollar is touched.
 */
public final class SimCheck {
    private SimCheck() {}
    private static final BlockPos MOUNT = new BlockPos(0, 70, 0), PAD = new BlockPos(40, 70, 0);

    public static void run(Checks.Report r) {
        profiles(r);
        records(r, r.server);
    }

    private static Flight bare(String profile) {
        Flight f = new Flight();
        f.profile = profile; f.mountPos = MOUNT; f.padPos = PAD;
        return f;
    }

    private static void profiles(Checks.Report r) {
        MissionProfile hop = Profiles.get(Profiles.HOP), heron = Profiles.get(Profiles.ORBIT), test = Profiles.get(Profiles.STATIC_FIRE);
        if (!r.check("hop, Heron and static fire plans are registered", hop != null && heron != null && test != null)) return;
        Flight f = bare(Profiles.HOP);
        Pose a = hop.poseAt(f, 0, -20), top = hop.poseAt(f, 0, HopperProfile.SLIDE), b = hop.poseAt(f, 0, hop.durationTicks(f));
        r.check("the hop starts on the mount", Math.abs(a.x() - 0.5) < 0.01 && Math.abs(a.y() - 75) < 0.01, a);
        r.check("the hop goes up 60 blocks", top.y() > 130, top);
        r.check("the hop lands on the pad with legs out", Math.abs(b.x() - 40.5) < 0.01 && Math.abs(b.y() - 70.125) < 0.01 && b.legs() > 0.99, b);

        Flight h = bare(Profiles.ORBIT);
        List<MissionProfile.Event> ev = heron.events(h);
        boolean sorted = true;
        for (int i = 1; i < ev.size(); i++) sorted &= ev.get(i).tick() >= ev.get(i - 1).tick();
        String names = String.join(" ", ev.stream().map(MissionProfile.Event::name).toList());
        r.check("Heron events are in order and end with done", sorted && ev.get(ev.size() - 1).name().equals("done"), names);
        for (String n : new String[] {"liftoff", "max_q", "meco", "separation", "upper_ignition", "fairing", "flip", "boostback", "grid_fins",
                "entry_burn", "landing_burn", "legs", "touchdown", "booster_down", "seco", "deploy"})
            r.check("Heron has the phase " + n, names.contains(n), names);

        int end = heron.durationTicks(h);
        double worst = 0, worstSpeed = 0;
        boolean finite = true;
        for (int body = 0; body < heron.bodies(h); body++) {
            Pose last = heron.poseAt(h, body, -1);
            for (int t = 0; t <= end; t++) {
                Pose p = heron.poseAt(h, body, t);
                finite &= Double.isFinite(p.x()) && Double.isFinite(p.y()) && Double.isFinite(p.pitch()) && Double.isFinite(p.speedMs());
                worst = Math.max(worst, Math.sqrt(sq(p.x() - last.x()) + sq(p.y() - last.y()) + sq(p.z() - last.z())));
                worstSpeed = Math.max(worstSpeed, Math.abs(p.speedMs() - last.speedMs()));
                last = p;
            }
        }
        r.check("no Heron body jumps", finite && worst < 16 && worstSpeed < 60, worst + " blocks, " + worstSpeed + " m/s in one tick");
        HeronPath path = HeronPath.get();
        Pose cut = heron.poseAt(h, 0, path.mecoTick), orbit = heron.poseAt(h, 2, end), down = heron.poseAt(h, 1, end), start = heron.poseAt(h, 0, -20);
        r.check("main cutoff near 2.3 km/s and 65 to 80 km", cut.speedMs() > 2100 && cut.speedMs() < 2500 && cut.altM() > 65_000 && cut.altM() < 80_000, cut);
        r.check("the upper stage reaches 7.7 km/s at 200 km", orbit.speedMs() > 7700 && orbit.speedMs() < 7900 && orbit.altM() > 195_000, orbit);
        r.check("Heron starts on the mount", Math.abs(start.x() - 0.5) < 0.01 && Math.abs(start.y() - 75) < 0.01, start);
        r.check("the booster ends upright on the pad with legs out", Math.abs(down.x() - 40.5) < 0.05 && Math.abs(down.y() - 70.125) < 0.05
                && Math.abs(down.pitch()) < 0.5 && down.legs() > 0.99, down);
        r.check("both stages have propellant left", path.boosterPropLeft > 0 && path.upperPropLeft > 0, path.boosterPropLeft + " / " + path.upperPropLeft);

        Outcome.Odds good = new Outcome.Odds(true, 0, true, true, false, 0), poor = new Outcome.Odds(true, 2, false, false, true, 0);
        r.check("a perfect Heron lands 97 times in 100", Math.abs(good.landing() - 0.97) < 1e-9 && good.engineFailure() == 0);
        r.check("a neglected Heron lands 54 times in 100", Math.abs(poor.landing() - 0.54) < 1e-9 && Math.abs(poor.engineFailure() - 0.10) < 1e-9, poor.landing());
        r.check("the Cricket always lands", new Outcome.Odds(false, 2, false, false, true, 0).landing() == 1);
        int lost = 0, early = 0, again = 0;
        java.util.Random seeds = new java.util.Random(35);
        for (int i = 0; i < 4000; i++) {
            long seed = seeds.nextLong();
            CompoundTag o = Outcome.draw(good, seed);
            if (!o.getString("fail").isEmpty()) lost++;
            if (o.equals(Outcome.draw(good, seed))) again++;
            String x = Outcome.draw(poor, seed).getString("fail");
            if (x.equals("abort") || x.equals("ascent")) early++;
        }
        r.check("the same seed gives the same result", again == 4000, again);
        r.check("results match the shown odds", lost > 60 && lost < 190 && early > 320 && early < 480, lost + " and " + early + " of 4000");
    }
    private static double sq(double v) { return v * v; }

    // ---- records: a full flight, restart, abort, failures, two at once, static fire ----

    private static ItemStack stack(String id, int n) { return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)), n); }

    private static Vehicle heron(MinecraftServer s, SpaceData d, int grade) {
        Vehicle v = new Vehicle();
        v.type = Kits.HERON; v.owner = "p:" + UUID.randomUUID(); v.mountPos = MOUNT; v.state = Vehicle.State.READY;
        ItemStack engines = stack(Kits.ENGINE, 9);
        engines.set(Machines.GRADE.get(), grade);
        v.delivered.add(engines.save(s.registryAccess()));
        Kits.HERON_UPPER.forEach((id, n) -> v.upperBought.putInt(id, n));
        fuel(v);
        d.vehicles.put(v.id, v);
        return v;
    }
    private static void fuel(Vehicle v) {
        v.oxygen = Kits.propellant(v.type).get(Kits.OXYGEN);
        v.kerosene = Kits.propellant(v.type).get(Kits.KEROSENE);
    }
    private static Flight launch(SpaceData d, Vehicle v, String profile, String fail, int failAt) {
        Flight f = bare(profile);
        f.owner = v.owner; f.vehicleIds.add(v.id);
        f.reveal.putString("vehicle", v.type);
        f.outcome.putString("fail", fail); f.outcome.putInt("failAt", failAt); f.outcome.putInt("out", -1);
        f.extra.putString("before", v.state.name());
        v.state = Vehicle.State.FLYING;
        d.flights.put(f.id, f);
        return f;
    }
    private static boolean full(Vehicle v) {
        return v.oxygen == Kits.propellant(v.type).get(Kits.OXYGEN) && !v.upperBought.isEmpty();
    }

    private static void records(Checks.Report r, MinecraftServer s) {
        SpaceData d = new SpaceData();
        HeronPath p = HeronPath.get();
        Vehicle v = heron(s, d, 2);
        r.check("a grade C engine is read from the delivered stacks", Outcome.odds(s, v).grade() == 2, Outcome.odds(s, v));

        String no = LaunchControl.ready(s, d, v);
        r.check("without a mount the reason is said", no.contains("Launch Mount"), no);
        d.addPiece(MOUNT, "launch_mount", Direction.NORTH, v.owner);
        no = LaunchControl.ready(s, d, v);
        r.check("without a pad the reason is said", no.contains("Landing Pad"), no);
        d.addPiece(PAD, "landing_pad", Direction.NORTH, v.owner);
        no = LaunchControl.ready(s, d, v);
        r.check("a Heron asks for console, dish and tank", no.contains("Flight Console"), no);
        d.addPiece(MOUNT.east(2), "flight_console", Direction.NORTH, v.owner);
        d.addPiece(MOUNT.east(4), "tracking_dish", Direction.NORTH, v.owner);
        d.addPiece(MOUNT.east(6), "propellant_tank", Direction.NORTH, v.owner);
        r.check("a complete orbit site is good to go", LaunchControl.ready(s, d, v).isEmpty(), LaunchControl.ready(s, d, v));
        v.oxygen = 0;
        r.check("without propellant the reason is said", LaunchControl.ready(s, d, v).contains("Liquid Oxygen"), LaunchControl.ready(s, d, v));
        fuel(v);

        // abort before ignition
        Flight f = launch(d, v, Profiles.ORBIT, "", 0);
        LaunchControl.standDown(d, f);
        r.check("an abort uses nothing up", f.state == Flight.State.ABORTED && v.state == Vehicle.State.READY && full(v));

        // nobody there during the countdown
        f = launch(d, v, Profiles.ORBIT, "", 0);
        for (int i = 0; i < 150 && f.active(); i++) FlightTick.step(s, d, f, -150 + i, false);
        r.check("a countdown with nobody there stops and uses nothing up", f.state == Flight.State.ABORTED && v.state == Vehicle.State.READY && full(v), f.state);

        // a whole flight with everyone gone, saved and loaded in the middle
        f = launch(d, v, Profiles.ORBIT, "", 0);
        FlightTick.step(s, d, f, HeronPath.LIFTOFF_TICK, false);
        r.check("liftoff takes the propellant and the upper stage", v.oxygen == 0 && v.kerosene == 0 && v.upperBought.isEmpty() && v.upper.isEmpty());
        FlightTick.step(s, d, f, 1500, false);
        int fired = f.fired;
        SpaceData e = SpaceData.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        Flight g = e.flights.get(f.id);
        if (!r.check("a running flight survives a restart", g != null && g.active() && g.fired == fired, fired)) return;
        FlightTick.step(s, e, g, 1500, false);
        r.check("after a restart no event happens twice", g.fired == fired, g.fired);
        FlightTick.step(s, e, g, 100_000, false);
        Vehicle w = e.vehicles.get(v.id);
        r.check("the flight ends once: done, booster on the pad, needs service", g.state == Flight.State.DONE && w != null
                && w.state == Vehicle.State.NEEDS_SERVICE && w.flights == 1 && w.goodLandings == 1 && PAD.equals(w.restPos) && !w.serviced);

        // failures
        Vehicle a = heron(s, d, 0);
        Flight fa = launch(d, a, Profiles.ORBIT, "abort", 20);
        FlightTick.step(s, d, fa, 100_000, false);
        r.check("a pad abort loses nothing", fa.state == Flight.State.ABORTED && a.state == Vehicle.State.READY && full(a) && d.vehicles.containsKey(a.id));
        fa = launch(d, a, Profiles.ORBIT, "ascent", p.maxQTick + 20);
        FlightTick.step(s, d, fa, p.maxQTick, false);
        r.check("a breakup is not known before it happens", !fa.reveal.contains("fail") && !fa.publicTag().getCompound("reveal").contains("fail"));
        FlightTick.step(s, d, fa, 100_000, false);
        r.check("a breakup loses the rocket and says why", fa.state == Flight.State.FAILED && !d.vehicles.containsKey(a.id)
                && !fa.reveal.getList("report", 8).isEmpty());
        for (String kind : new String[] {"hard", "miss"}) {
            Vehicle b = heron(s, d, 0);
            Flight fb = launch(d, b, Profiles.ORBIT, kind, kind.equals("hard") ? p.touchTick : p.landTick);
            FlightTick.step(s, d, fb, 100_000, false);
            String names = String.join(" ", Profiles.get(Profiles.ORBIT).events(fb).stream().map(MissionProfile.Event::name).toList());
            r.check("a " + kind + " landing loses the booster but the satellite still deploys", fb.state == Flight.State.DONE
                    && !d.vehicles.containsKey(b.id) && names.contains("booster_lost") && names.contains("deploy") && !names.contains("booster_down"), names);
        }

        // two at once and a static fire
        Vehicle one = heron(s, d, 0), two = heron(s, d, 0);
        Flight x = launch(d, one, Profiles.ORBIT, "", 0), y = launch(d, two, Profiles.STATIC_FIRE, "", 0);
        for (int t = 0; t <= HeronPath.DONE_TICK; t += 5) {
            if (x.active()) FlightTick.step(s, d, x, t, false);
            if (y.active()) FlightTick.step(s, d, y, t, false);
        }
        r.check("two flights run at once", x.state == Flight.State.DONE && y.state == Flight.State.DONE && one.flights == 1);
        r.check("a static fire clears the check and uses nothing up", two.staticFired && two.flights == 0 && two.state == Vehicle.State.READY && full(two));

        Vehicle bare = heron(s, d, 0);
        bare.state = Vehicle.State.BUILDING;
        Flight z = launch(d, bare, Profiles.STATIC_FIRE, "", 0);
        FlightTick.step(s, d, z, 100_000, false);
        r.check("a test of a booster without its upper stage leaves it unfinished", bare.state == Vehicle.State.BUILDING && bare.staticFired, bare.state);
    }
}
