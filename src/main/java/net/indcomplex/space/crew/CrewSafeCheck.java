/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.crew;

import java.util.UUID;
import net.indcomplex.core.Checks;
import net.indcomplex.space.Big;
import net.indcomplex.space.Flight;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.indcomplex.space.flight.LaunchControl;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

final class CrewSafeCheck {
    private CrewSafeCheck() {}

    static void run(Checks.Report r) {
        var s = r.server;
        TripData d = TripData.get(s);
        UUID one = UUID.randomUUID(), two = UUID.randomUUID(), ship = UUID.randomUUID();
        BlockPos g = new BlockPos(12, -2000, 12);        // below any world: never a real gantry

        // restarted() clears every record it is given: only ever a throwaway here, the live ones may be flying
        TripData thrown = new TripData();
        thrown.away.put(one, record(g, ship, TripData.Phase.ORBIT));
        d.away.put(two, record(g, ship, TripData.Phase.ORBIT));
        Trip.restarted(thrown);
        r.check("after a server start nobody holds a ship up there", thrown.away.get(one).ship == null);
        r.check("the check leaves crew who are up now on their ship", Trip.crewAboard(s, ship));
        d.away.remove(two);
        d.away.put(one, record(g, null, TripData.Phase.ORBIT));
        d.away.get(one).leaving = true;
        TripData copy = TripData.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        r.check("a pending way home survives a save", copy.away.containsKey(one) && copy.away.get(one).leaving);
        d.away.remove(one);

        TripData.Gantry gan = d.gantry(g);
        for (UUID u : new UUID[] {one, two}) {
            TripData.Away a = record(g, null, TripData.Phase.TRANSIT);
            a.leaving = true;
            d.away.put(u, a);
        }
        Trip.end(s, one);
        Trip.end(s, two);
        r.check("two going home at once get the propellant back once", gan.oxygen == Trip.MOON_OXYGEN && gan.methane == Trip.MOON_METHANE, gan.oxygen + " " + gan.methane);
        Trip.end(s, two);
        r.check("ending a trip twice hands nothing back", gan.oxygen == Trip.MOON_OXYGEN, gan.oxygen);
        d.gantries.remove(g);
        d.setDirty();

        departures(r, g, ship);
        spots(r);

        SpaceData space = SpaceData.get(s);
        if (r.check("space records can be read", !space.broken())) {
            Vehicle booster = vehicle(space, Big.ANVIL), up = vehicle(space, Big.ARGOSY);
            Flight f = new Flight();
            f.owner = "p:check"; f.profile = Big.ASCENT;
            f.startTick = s.overworld().getGameTime() + Flight.COUNTDOWN_TICKS;
            f.vehicleIds.add(booster.id); f.vehicleIds.add(up.id);
            f.extra.putString("before", Vehicle.State.NEEDS_SERVICE.name());
            LaunchControl.standDownCrew(s, space, f);
            r.check("a stopped countdown leaves the ship ready and the booster as it was",
                    up.state == Vehicle.State.READY && booster.state == Vehicle.State.NEEDS_SERVICE, booster.state + " " + up.state);
            space.vehicles.remove(booster.id);
            space.vehicles.remove(up.id);
            space.changed();
        }
        r.done();
    }

    /** Two departures from one gantry, who sets off, who arrives, and the pay: all on throwaway records. */
    private static void departures(Checks.Report r, BlockPos g, UUID ship) {
        TripData d = new TripData();
        TripData.Away left = transit(g, 100), later = transit(g, 200), stale = transit(g, 50);
        left.leaving = true;
        d.away.put(UUID.randomUUID(), left);
        Trip.spend(d, later);
        r.check("a landing does not burn the load of an earlier departure going home", left.oxygen == Trip.MOON_OXYGEN, left.oxygen);
        d.away.put(UUID.randomUUID(), stale);
        d.away.remove(d.away.keySet().iterator().next());
        Trip.refund(d, left);
        r.check("a stale record of another departure does not block the refund", d.gantry(g).oxygen == Trip.MOON_OXYGEN, d.gantry(g).oxygen);
        TripData.Away mate = transit(g, 200);
        mate.leaving = true;
        Trip.spend(d, later);
        d.away.put(UUID.randomUUID(), mate);
        Trip.spend(d, later);
        r.check("a load that landed is not handed back to a crew mate going home", mate.oxygen == 0, mate.oxygen);

        TripData.Away lead = record(g, null, TripData.Phase.ORBIT), other = record(g, null, TripData.Phase.ORBIT);
        r.check("somebody logged off in orbit is not taken to the Moon", !Trip.goes(other, lead, false) && Trip.goes(other, lead, true));

        TripData.Away up = record(g, ship, TripData.Phase.ASCENT);
        up.leaving = true;
        r.check("crew going home are not announced in orbit", !Trip.ascending(up, up.flight));

        TripData.Away guest = record(g, ship, TripData.Phase.ORBIT);
        boolean crew = Trip.mayHold(guest, g);
        guest.guest = true;
        r.check("a guest cannot open the Argosy's hold on the Moon, its crew can", crew && !Trip.mayHold(guest, g));
        d.away.clear();
        d.away.put(new UUID(1, 2), guest);
        TripData again = TripData.load(d.save(new net.minecraft.nbt.CompoundTag(), r.server.registryAccess()), r.server.registryAccess());
        r.check("he is still a guest after a restart", again.away.get(new UUID(1, 2)) != null && again.away.get(new UUID(1, 2)).guest);

        UUID who = UUID.randomUUID();
        d.away.clear();
        d.away.put(who, record(g, ship, TripData.Phase.ASCENT));
        Flight f = new Flight();
        Trip.aboard(f, who);
        Trip.restarted(d);
        r.check("an Argosy crew is still paid after a restart on the way up, once", Trip.crewFlew(f) && !Trip.crewFlew(f));
        Trip.aboard(f, who);
        Trip.stepOff(f, who);
        r.check("a crew that left the ship on the way up is not paid for", !Trip.crewFlew(f));
        Trip.aboard(f, who);
        Trip.restarted(d);
        Trip.lost(f);
        r.check("a crew that was logged off when the rocket broke up is not paid for", !Trip.crewFlew(f));
    }

    /** The safe-spot rule on a made-up column: no world is read or written. */
    private static void spots(Checks.Report r) {
        BlockPos at = new BlockPos(0, 10, 0);
        r.check("a floor is a safe spot", Places.safe(column(Blocks.STONE), at));
        r.check("lava is not", !Places.safe(column(Blocks.LAVA), at) && Places.near(column(Blocks.LAVA), at) == null);
        r.check("thin air is not", !Places.safe(column(Blocks.AIR), at));
    }

    /** Air everywhere but one flat layer at y 9. */
    private static BlockGetter column(Block floor) {
        return new BlockGetter() {
            @Override public BlockState getBlockState(BlockPos p) { return (p.getY() == 9 ? floor : Blocks.AIR).defaultBlockState(); }
            @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
            @Override public BlockEntity getBlockEntity(BlockPos p) { return null; }
            @Override public int getHeight() { return 384; }
            @Override public int getMinBuildHeight() { return -64; }
        };
    }

    private static TripData.Away transit(BlockPos gantry, long arrive) {
        TripData.Away a = record(gantry, null, TripData.Phase.TRANSIT);
        a.arriveAt = arrive;
        return a;
    }

    private static TripData.Away record(BlockPos gantry, UUID ship, TripData.Phase phase) {
        TripData.Away a = new TripData.Away();
        a.phase = phase; a.gantry = gantry; a.home = gantry; a.ship = ship; a.arriveAt = Long.MAX_VALUE;
        return a;
    }

    private static Vehicle vehicle(SpaceData d, String type) {
        Vehicle v = new Vehicle();
        v.owner = "p:check"; v.type = type; v.state = Vehicle.State.FLYING; v.mountPos = new BlockPos(0, -60, 40);
        d.vehicles.put(v.id, v);
        return v;
    }
}
