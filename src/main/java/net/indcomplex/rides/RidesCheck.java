/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.rides;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Prices;
import net.indcomplex.karts.Karts;
import net.indcomplex.karts.LapTimer;
import net.indcomplex.karts.TrackData;
import net.indcomplex.machine.Jobs;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** /indc check rides: no player needed. Builds a test floor high above spawn and removes it again. */
final class RidesCheck {
    private RidesCheck() {}

    static void run(Checks.Report r) {
        ServerLevel level = r.server.overworld();
        if (!Rides.on()) {
            r.check("rides are switched off on this server, nothing to check", true);
            r.done();
            return;
        }
        BlockPos spawn = level.getSharedSpawnPos();
        BlockPos base = new BlockPos(spawn.getX(), level.getMaxBuildHeight() - 24, spawn.getZ());
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (BlockPos q : BlockPos.betweenClosed(base.offset(-6, -2, -3), base.offset(6, 8, 40))) {   // -2: the bottom of the push pool (RidesMoreCheck)
            level.getChunkAt(q);
            before.put(q.immutable(), level.getBlockState(q));
        }
        try {
            prices(r, level.getDayTime() / 24000);
            floor(level, before.keySet(), base);
            vehicle(r, level, base, Rides.MOTORCYCLE.get(), 0.9);
            vehicle(r, level, base, Rides.DIRT_BIKE.get(), 0.6);
            floor(level, before.keySet(), base);
            vehicle(r, level, base, Rides.RACE_CAR.get(), 1.0);
            floor(level, before.keySet(), base);
            laps(r, level, base);
            floor(level, before.keySet(), base);
            water(r, level, base);
            floor(level, before.keySet(), base);
            coaster(r, level, base);
            floor(level, before.keySet(), base);
            RidesMoreCheck.run(r, level, base);
        } finally {
            for (var e : before.entrySet()) level.setBlock(e.getKey(), e.getValue(), 2);
        }
        r.done();
    }

    /** two timing rows 10 blocks apart and a lap of about 0.8 seconds: quick enough for the race car, impossible for a kart */
    private static void laps(Checks.Report r, ServerLevel level, BlockPos base) {
        TrackData data = TrackData.get(level.getServer());
        BlockPos board = base.offset(-4, 0, 0);
        TrackData.Track t = data.make(level, board);
        try {
            for (int z : new int[]{4, 14}) {
                level.setBlock(base.offset(0, 0, z), Karts.STRIP.get().defaultBlockState(), 2);
                t.gates.add(new long[]{base.offset(0, 0, z).asLong()});
            }
            data.changedLayout();
            double[][] at = {{0, 2}, {0, 6}, {0, 12}, {0, 16}, {3, 16}, {3, 8}, {3, 2}, {0, 2}, {0, 6}};
            long[] ms = {0, 100, 300, 400, 450, 600, 700, 800, 900};
            List<Vec3> path = new ArrayList<>();
            for (double[] p : at) path.add(new Vec3(base.getX() + 0.5 + p[0], base.getY(), base.getZ() + 0.5 + p[1]));
            long car = LapTimer.testLap(level, path, ms, "indcomplex:race_car", Rides.RACE_CAR.get().create(level).topSpeed());
            r.check("the timing strips time a race car lap", car > 600 && car < 1000, car + " ms");
            r.check("the board keeps the race car lap under its own name", t.bestOf("indcomplex:race_car") == car && car > 0);
            long kart = LapTimer.testLap(level, path, ms, "indcomplex:go_kart", 0.55);
            r.check("the same time is refused as too fast for a kart", kart == 0 && t.bestOf("indcomplex:go_kart") == 0, kart + " ms");
        } finally {
            data.forget(TrackData.key(level, board));
        }
    }

    /** on a long pool it floats and runs; on the dry floor the same throttle gets it nowhere */
    private static void water(Checks.Report r, ServerLevel level, BlockPos base) {
        VehicleBase dry = Rides.JET_SKI.get().create(level);
        dry.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 1.5, 0, 0);
        dry.setOnGround(true);
        dry.aiFwd = 1;
        for (int i = 0; i < 40; i++) { dry.tickCount++; dry.tick(); }
        r.check("jet ski goes nowhere on land", Math.abs(dry.getZ() - (base.getZ() + 1.5)) < 0.2, "" + (dry.getZ() - base.getZ()));
        dry.discard();
        for (BlockPos q : BlockPos.betweenClosed(base.offset(-3, 0, -2), base.offset(3, 0, 38))) {
            boolean wall = Math.abs(q.getX() - base.getX()) == 3 || q.getZ() == base.getZ() - 2 || q.getZ() == base.getZ() + 38;
            level.setBlock(q, wall ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.WATER.defaultBlockState(), 2);
        }
        vehicle(r, level, base, Rides.JET_SKI.get(), 0.6);
        VehicleBase wet = Rides.JET_SKI.get().create(level);
        wet.moveTo(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 5.5, 0, 0);
        for (int i = 0; i < 40; i++) { wet.tickCount++; wet.tick(); }
        r.check("jet ski floats on the water", wet.getY() > base.getY() + 0.3 && wet.getY() < base.getY() + 0.9, "" + (wet.getY() - base.getY()));
        wet.discard();
    }

    private static void rail(ServerLevel level, BlockPos p, net.minecraft.world.level.block.Block b, RailShape shape) {
        BlockState s = b.defaultBlockState();
        s = b instanceof CoasterPartBlock ? s.setValue(CoasterPartBlock.SHAPE, shape) : s.setValue(RailBlock.SHAPE, shape);
        level.setBlock(p, s, 2);
    }

    private static CoasterCar car(ServerLevel level, BlockPos on) {
        CoasterCar c = Rides.CAR.get().create(level);
        c.setPos(on.getX() + 0.5, on.getY() + 0.0625, on.getZ() + 0.5);
        return c;
    }

    /** a closed loop 2 blocks above the floor, a chain slope, and a station; the cars are ticked by hand */
    private static void coaster(Checks.Report r, ServerLevel level, BlockPos base) {
        BlockPos o = base.offset(0, 2, 0);
        Map<BlockPos, RailShape> loop = new LinkedHashMap<>();
        for (int i = 1; i < 6; i++) { loop.put(o.offset(0, 0, i), RailShape.NORTH_SOUTH); loop.put(o.offset(4, 0, i), RailShape.NORTH_SOUTH); }
        for (int i = 1; i < 4; i++) { loop.put(o.offset(i, 0, 0), RailShape.EAST_WEST); loop.put(o.offset(i, 0, 6), RailShape.EAST_WEST); }
        loop.put(o, RailShape.SOUTH_EAST);
        loop.put(o.offset(4, 0, 0), RailShape.SOUTH_WEST);
        loop.put(o.offset(0, 0, 6), RailShape.NORTH_EAST);
        loop.put(o.offset(4, 0, 6), RailShape.NORTH_WEST);
        for (int pass = 0; pass < 2; pass++)
            loop.forEach((p, s) -> rail(level, p, s == RailShape.NORTH_SOUTH ? Rides.LIFT.get() : Rides.TRACK.get(), s));
        level.updateNeighborsAt(o.offset(0, 0, 3).below(), Blocks.AIR);
        level.updateNeighborsAt(o.offset(2, 0, 0).below(), Blocks.AIR);
        r.check("coaster track stays up with nothing under it", loop.keySet().stream().allMatch(p -> level.getBlockState(p).is(net.minecraft.tags.BlockTags.RAILS)));
        CoasterCar c = car(level, o.offset(0, 0, 2));
        c.setDeltaMovement(0, 0, 0.2);
        Set<BlockPos> seen = new HashSet<>();
        for (int i = 0; i < 300; i++) { c.tickCount++; c.tick(); seen.add(c.blockPosition()); }
        r.check("a coaster car goes all the way round a loop", seen.containsAll(loop.keySet()), seen.stream().filter(loop::containsKey).count() + " of " + loop.size() + " pieces, at " + c.blockPosition().subtract(o));
        c.discard();
        for (BlockPos p : loop.keySet()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);

        // a chain slope three blocks high, from a flat piece to a flat top with a station at the far end
        BlockPos s0 = base.offset(-4, 0, 2);
        rail(level, s0, Rides.LIFT.get(), RailShape.NORTH_SOUTH);
        for (int i = 1; i <= 3; i++) rail(level, s0.offset(0, i - 1, i), Rides.LIFT.get(), RailShape.ASCENDING_SOUTH);
        for (int i = 4; i <= 7; i++) rail(level, s0.offset(0, 3, i), Rides.TRACK.get(), RailShape.NORTH_SOUTH);
        rail(level, s0.offset(0, 3, 8), Rides.STATION.get(), RailShape.NORTH_SOUTH);
        rail(level, s0.offset(0, 3, 9), Rides.STATION.get(), RailShape.NORTH_SOUTH);
        rail(level, s0.offset(0, 3, 10), Rides.TRACK.get(), RailShape.NORTH_SOUTH);
        CoasterCar up = car(level, s0);
        up.setDeltaMovement(0, 0, 0.1);
        for (int i = 0; i < 200; i++) { up.tickCount++; up.tick(); }
        BlockPos end = up.blockPosition().subtract(s0);
        r.check("the chain lift takes a car up and the station stops it", end.getY() == 3 && (end.getZ() == 8 || end.getZ() == 9)
                && up.getDeltaMovement().horizontalDistance() < 0.01, end + " " + up.getDeltaMovement().horizontalDistance());
        up.discard();
    }

    private static void floor(ServerLevel level, Set<BlockPos> area, BlockPos base) {
        for (BlockPos q : area) level.setBlock(q, q.getY() == base.getY() - 1 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
    }

    private static void prices(Checks.Report r, long day) {
        for (String id : Rides.ITEM_IDS) {
            String full = "indcomplex:" + id;
            r.check(id + " is registered", Rides.item(id) != net.minecraft.world.item.Items.AIR);
            r.check(id + " has a machine job", Jobs.all().stream().anyMatch(j -> j.id().equals(id)));
            r.check(id + " has a price", Prices.base(full) > 0, "" + Prices.base(full));
            r.check(id + " is sold by the dealer", Catalog.unit(Karts.DEALER, full, day, 1) > 0);
        }
        for (var j : Jobs.all()) {
            if (!Rides.ITEM_IDS.contains(j.id())) continue;
            for (var in : j.inputs()) {
                var items = in.ingredient().getItems();
                r.check("every input of " + j.id() + " exists", items.length > 0 && !items[0].is(net.minecraft.world.item.Items.AIR)
                        && !items[0].is(net.minecraft.world.item.Items.BARRIER));
            }
        }
        for (String id : Rides.ITEM_IDS) {
            String full = "indcomplex:" + id;
            double list = Prices.base(full), bid = Prices.topBid(full, day);
            r.check("a bought " + id + " cannot be sold back at a profit", bid < list * Karts.DEALER_MARKUP, "list " + list + " bid " + bid);
            var maker = Shops.BUYERS.get(Karts.MAKER);
            r.check("Meridian buys " + id, maker != null && maker.of(full, day) == Karts.MAKER_PAYS);
        }
    }

    /** drives it unmanned along the floor, then saves, loads and packs it */
    private static void vehicle(Checks.Report r, ServerLevel level, BlockPos base, EntityType<? extends VehicleBase> type, double want) {
        String name = EntityType.getKey(type).getPath();
        VehicleBase v = type.create(level);
        v.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0, 0);
        v.setOnGround(true);
        double fastest = 0;
        v.aiFwd = 1;
        for (int i = 0; i < 45 && v.getZ() < base.getZ() + 34; i++) {
            double z = v.getZ();
            v.tickCount++;
            v.tick();
            fastest = Math.max(fastest, v.getZ() - z);
        }
        r.check(name + " drives", fastest >= want, "fastest " + fastest + " blocks per tick");
        v.aiFwd = 0;
        v.setHealth(13);
        v.setFuel(3.5f);
        CompoundTag saved = v.saveWithoutId(new CompoundTag());
        VehicleBase again = type.create(level);
        again.load(saved);
        r.check(name + " keeps health and fuel over a save and load", again.health() == 13 && Math.abs(again.fuel() - 3.5f) < 0.01f);
        ItemStack st = new ItemStack(v.vehicleItem());
        v.stampHealth(st, v.health());
        var cd = st.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        r.check(name + " keeps health and fuel in its item", cd != null && cd.copyTag().getFloat("Health") == 13
                && Math.abs(cd.copyTag().getFloat("Fuel") - 3.5f) < 0.01f);
        r.check(name + " has the tank of its own kind", v.fuelCap() == ((Ride) v).tank());
        v.discard();
    }
}
