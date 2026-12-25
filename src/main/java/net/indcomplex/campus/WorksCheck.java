/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.campus;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.core.Checks;
import net.indcomplex.estate.EstateData;
import net.indcomplex.land.DriveCheck;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;

/** /indc check siteworks: a made-up square far out; everything it changed is put back. */
public final class WorksCheck {
    private WorksCheck() {}

    private static final int X = 3200, Z = 3200;

    public static void run(Checks.Report r) {
        ServerLevel ow = r.server.overworld();
        for (var c : PropertyData.get(ow).deeds)
            if (c.x1 >= X && c.x0 < X + 96 && c.z1 >= Z && c.z0 < Z + 96) { r.check("the test square is free land", false); r.done(); return; }
        for (int cx = (X >> 4) - 1; cx <= (X + 96 >> 4) + 1; cx++) for (int cz = (Z >> 4) - 1; cz <= (Z + 96 >> 4) + 1; cz++) ow.getChunk(cx, cz);
        int base = ow.getHeight(Heightmap.Types.OCEAN_FLOOR, X + 48, Z + 48);
        Map<BlockPos, BlockState> before = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(X, base - 8, Z, X + 95, base + 26, Z + 95)) before.put(p.immutable(), ow.getBlockState(p));
        try {
            DriveCheck.run(r, ow, X, Z);
            restore(ow, before);
            works(r, ow);
            restore(ow, before);
            yard(r, ow);
        } finally {
            restore(ow, before);
        }
        r.done();
    }

    private static void restore(ServerLevel ow, Map<BlockPos, BlockState> before) {
        before.forEach((p, s) -> { if (ow.getBlockState(p) != s) ow.setBlock(p, s, Work.FLAGS); });
    }

    private static void yard(Checks.Report r, ServerLevel ow) {
        var c = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, -39_001);
        c.x0 = X; c.z0 = Z; c.x1 = X + 95; c.z1 = Z + 95;
        var b = new net.indcomplex.construct.ConstructData.Site();
        b.id = -39_001; b.x0b = X + 38; b.x1b = X + 57; b.z0b = Z + 14; b.z1b = Z + 29; b.done = true;
        b.floorY = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X + 48, Z + 48) - 1;
        var site = new EstateData().create("yard");
        site.claims.add(c.id);
        var spot = Works.yard(ow, site, c, java.util.List.of(b));
        r.check("a parking yard is offered on open ground beside a building with no drive yet",
                spot != null && net.indcomplex.ship.heli.PadBuy.way(ow, c, b).stream().noneMatch(spot.at()::intersects), spot);
    }

    private static void works(Checks.Report r, ServerLevel ow) {
        Order o = new Order();
        o.preset = "works";
        o.x0 = X; o.z0 = Z; o.x1 = X + 31; o.z1 = Z + 31;
        o.gen = new int[32 * 32];
        // a thick made-up ground, so the test world's bedrock is far enough below it
        int top = ow.getHeight(Heightmap.Types.OCEAN_FLOOR, X + 16, Z + 16) + 15;
        for (BlockPos p : BlockPos.betweenClosed(o.x0, top - 15, o.z0, o.x1, top, o.z1))
            ow.setBlock(p, (p.getY() == top ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Work.FLAGS);
        for (int x = o.x0; x <= o.x1; x++) for (int z = o.z0; z <= o.z1; z++) o.gen[Work.index(o, x, z)] = ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
        int g = Work.gen(o, X + 16, Z + 16);
        o.floorY = g;
        Slot level = Campus.ground("level", o.x0, o.z0, o.x1, o.z1);
        level.floorY = g;
        o.slots.add(level);
        BlockPos chest = new BlockPos(X + 10, g + 1, Z + 10), wall = new BlockPos(X + 12, g + 1, Z + 10), water = new BlockPos(X + 14, g, Z + 14),
                lava = new BlockPos(X + 20, g, Z + 20), hole = new BlockPos(X + 24, g, Z + 12);
        ow.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
        ow.setBlock(wall, Blocks.STONE.defaultBlockState(), 2);
        ow.setBlock(water, Blocks.WATER.defaultBlockState(), Work.FLAGS);
        ow.setBlock(lava, Blocks.LAVA.defaultBlockState(), Work.FLAGS);
        for (int y = 0; y < 3; y++) ow.setBlock(hole.below(y), Blocks.AIR.defaultBlockState(), Work.FLAGS);
        BlockPos sapling = new BlockPos(X + 18, g + 1, Z + 8);
        ow.setBlock(sapling, Blocks.OAK_SAPLING.defaultBlockState(), Work.FLAGS);
        LongOpenHashSet logs = new LongOpenHashSet();
        for (BlockPos q : new BlockPos[]{water, lava, hole}) Work.fillHole(ow, o, logs, q.getX(), q.getZ());
        r.check("lava is filled", ow.getBlockState(lava).getFluidState().isEmpty() && !ow.getBlockState(lava).isAir());
        r.check("a hole is filled", !ow.getBlockState(hole).isAir() && !ow.getBlockState(hole.below(2)).isAir());
        BlockPos rock = new BlockPos(X + 6, g, Z + 22);
        ow.setBlock(rock, Blocks.STONE.defaultBlockState(), Work.FLAGS);
        for (int x = o.x0; x <= o.x1; x++) for (int z = o.z0; z <= o.z1; z++) Work.level(ow, o, logs, level, x, z);
        r.check("bare rock gets the cover of the land round it", !ow.getBlockState(rock).is(Blocks.STONE), ow.getBlockState(rock));
        // a wild cow steps aside unhurt; a named one stays
        var cow = net.minecraft.world.entity.EntityType.COW.create(ow);
        var pet = net.minecraft.world.entity.EntityType.COW.create(ow);
        cow.moveTo(X + 6.5, g + 1, Z + 26.5, 0, 0);
        pet.moveTo(X + 26.5, g + 1, Z + 26.5, 0, 0);
        pet.setCustomName(net.minecraft.network.chat.Component.literal("Bess"));
        ow.addFreshEntity(cow);
        ow.addFreshEntity(pet);
        try {
            var spot = new net.minecraft.world.phys.AABB(X + 6, g, Z + 26, X + 7, g + 4, Z + 27);
            var left = Ground.clearWay(ow, spot, false, spot);
            r.check("a wild cow is moved aside unhurt", left != cow && !cow.getBoundingBox().intersects(spot) && cow.isAlive() && cow.getHealth() == cow.getMaxHealth(), cow.blockPosition());
            var other = new net.minecraft.world.phys.AABB(X + 26, g, Z + 26, X + 27, g + 4, Z + 27);
            r.check("a named animal stays where it is", !Ground.wild(pet) && Ground.clearWay(ow, other, false, other) != null && pet.getX() == X + 26.5);
            BlockPos by = cow.blockPosition().east(2);
            BlockState was = ow.getBlockState(by);
            ow.setBlock(by, Blocks.COBBLESTONE_WALL.defaultBlockState(), Work.FLAGS);
            r.check("an animal in a wall pen stays", !Ground.wild(cow));
            ow.setBlock(by, was, Work.FLAGS);
            var bee = net.minecraft.world.entity.EntityType.BEE.create(ow);
            BlockPos room = new BlockPos(X + 16, g + 14, Z + 26);
            bee.moveTo(room.getX() + .5, room.getY(), room.getZ() + .5, 0, 0);
            ow.addFreshEntity(bee);
            ow.setBlock(room.above(3), Blocks.STONE.defaultBlockState(), Work.FLAGS);
            ow.setBlock(room.east(2), Blocks.GLASS_PANE.defaultBlockState(), Work.FLAGS);
            var in = new net.minecraft.world.phys.AABB(room).inflate(1);
            r.check("a wild bee in a half built room does not stop the crew", Ground.clearWay(ow, in, false, in) == null && bee.isAlive() && !bee.getBoundingBox().intersects(in), bee.blockPosition());
            ow.setBlock(room.above(3), Blocks.AIR.defaultBlockState(), Work.FLAGS);
            ow.setBlock(room.east(2), Blocks.AIR.defaultBlockState(), Work.FLAGS);
            bee.discard();
            var truck = net.indcomplex.vehicles.Vehicles.PICKUP.get().create(ow);
            int y = g + 20;
            truck.moveTo(X + 8.5, y, Z + 8.5, 0, 0);
            double front = truck.getBoundingBox().maxX;
            int step = (int) Math.ceil(front + 0.1);
            for (int z = Z + 5; z <= Z + 11; z++) ow.setBlock(new BlockPos(step, y, z), Blocks.STONE_SLAB.defaultBlockState(), Work.FLAGS);
            double dx = step + 0.5 - front;
            truck.setOnGround(false);
            truck.move(net.minecraft.world.entity.MoverType.PLAYER, new net.minecraft.world.phys.Vec3(dx, 0.5 - 1.0E-6, 0));
            r.check("the server takes a driven truck up a half step", Math.abs(truck.getX() - (X + 8.5 + dx)) < 1.0E-3, truck.getX() - X);
            for (int z = Z + 5; z <= Z + 11; z++) ow.setBlock(new BlockPos(step, y, z), Blocks.AIR.defaultBlockState(), Work.FLAGS);
        } finally {
            cow.discard();
            pet.discard();
        }
        r.check("the chest stays", ow.getBlockState(chest).is(Blocks.CHEST));
        r.check("a sapling stays", ow.getBlockState(sapling).is(Blocks.OAK_SAPLING));
        r.check("a plain stone block on top of the ground stays", ow.getBlockState(wall).is(Blocks.STONE));
        r.check("water stays without the tick", ow.getBlockState(water).getFluidState().is(net.minecraft.tags.FluidTags.WATER));
        int skipped = 0;
        for (int x = o.x0; x <= o.x1; x++) for (int z = o.z0; z <= o.z1; z++) if (Work.kept(o, Work.index(o, x, z))) skipped++;
        BlockPos bump = new BlockPos(X + 28, g, Z + 28);
        ow.setBlock(bump, Blocks.AIR.defaultBlockState(), Work.FLAGS);
        var ship = net.indcomplex.ship.ShipData.get(r.server);
        var pad = new net.indcomplex.ship.ShipData.Pad(bump.asLong(), java.util.UUID.randomUUID(), "works-check");
        ship.pads.add(pad);
        var run = new Stepper.Run(ow, true);
        Stepper.column(run, o, Stepper.memory(o), level, new int[]{bump.getX(), bump.getZ()});
        boolean kept = ow.getBlockState(bump).isAir();
        ship.pads.remove(pad);
        Stepper.column(run, o, Stepper.memory(o), level, new int[]{bump.getX(), bump.getZ()});
        r.check("site works leave a helipad alone and do the column without one", kept && !ow.getBlockState(bump).isAir(), kept + " " + ow.getBlockState(bump));
        r.check("the refund is the skipped share", skipped == 4 && Works.share(920, skipped, 1024) == 920L * 4 / 1024 && Works.share(100, 5, 5) == 100, skipped);
        Order lot = new Order();
        lot.x0 = X; lot.z0 = Z; lot.x1 = X + 31; lot.z1 = Z + 31; lot.floorY = g + 5;
        r.check("a building's own strip is flat at its floor to the edge", Work.target(lot, Campus.ground("road", X, Z + 30, X + 31, Z + 31), X + 3, Z + 31) == g + 5);
        o.account = new Account(java.util.UUID.randomUUID(), "");
        Order back = Order.load(o.save());
        r.check("a works order is saved", back.works() && !back.water() && back.hard.cardinality() == o.hard.cardinality() && back.slots.get(0).floorY == g);
        EstateData d = new EstateData();
        d.create("x").bought.add("level:1");
        EstateData e = EstateData.load(d.save(new net.minecraft.nbt.CompoundTag(), ow.registryAccess()), ow.registryAccess());
        r.check("what was bought is saved", e.sites.values().iterator().next().bought.contains("level:1"));
    }
}
