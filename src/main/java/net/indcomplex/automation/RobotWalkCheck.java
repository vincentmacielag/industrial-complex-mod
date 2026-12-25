/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.World;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

final class RobotWalkCheck {
    private RobotWalkCheck() {}

    static void run(Checks.Report r, ServerLevel lv, BlockPos at, Runnable then) {
        r.check("chests on free land that nobody else placed may be used", net.indcomplex.orders.Sites.mayUse(lv, UUID.randomUUID(), at.offset(-5, 0, 0)));
        wall(r, lv, at, 1, 0, () -> doors(r, lv, at, then));
    }

    private static void doors(Checks.Report r, ServerLevel lv, BlockPos at, Runnable then) {
        if (!Lanes.on("robots")) { then.run(); return; }   // switched off: no door passing, no worker give-up
        door(r, lv, at, "wooden door", Blocks.OAK_DOOR.defaultBlockState(), () ->
            door(r, lv, at, "fence gate", Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.EAST), () ->
                door(r, lv, at, "iron door", Blocks.IRON_DOOR.defaultBlockState(), () -> cart(r, lv, at, () -> worker(r, lv, at, then)))));
    }

    // Stone bricks, not stone: a town built under the platform at the same time smooths the land round it, takes plain stone for a
    // hill and turns the floor into a slope while the robot stands on it.
    /** Ten times round a wall from one chest to the other, the opening at one end and then at the other. */
    private static void wall(Checks.Report r, ServerLevel lv, BlockPos at, int run, int good, Runnable then) {
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) lv.setBlock(at.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        int side = run % 2 == 1 ? 1 : -1;
        for (int k = -7; k <= 4; k++) for (int y = 0; y <= 2; y++) lv.setBlock(at.offset(0, y, k * side), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        AutomatonEntity e = haul(lv, at);
        watch(r, lv, at, e, run, 0, "");
        until(r, 900, () -> count(lv, at.offset(5, 0, 0), plate()) == 24, ticks -> {
            boolean ok = count(lv, at.offset(5, 0, 0), plate()) == 24, counted = total(lv, at, e) == 24;
            if (!ok || !counted) r.check("walking: round a wall, run " + run + " of 10", false, "opening at " + (side > 0 ? "+z" : "-z") + " after " + ticks + " ticks: " + last(lv, at, e));
            done(lv, at, e);
            int now = good + (ok && counted ? 1 : 0);
            if (run < 10) wall(r, lv, at, run + 1, now, then);
            else { r.check("walking: round a wall from one chest to the other, ten times, both sides", now == 10, now + " of 10"); then.run(); }
        });
    }

    private static void watch(Checks.Report r, ServerLevel lv, BlockPos at, AutomatonEntity e, int run, int n, String prev) {
        if (e.isRemoved() || n > 900) return;
        int stones = 0;
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) if (lv.getBlockState(at.offset(x, -1, z)).is(Blocks.STONE_BRICKS)) stones++;
        var p = e.blockPosition();
        String now = String.format("n=%d age=%d gt=%d pos=%.3f %.3f %.3f vel=%s ground=%b noPhys=%b vehicle=%s floor=%d under=%s feet=%s carry=%d state=%d ticking=%b", n, e.tickCount, lv.getGameTime(), e.getX() - at.getX(), e.getY() - at.getY(), e.getZ() - at.getZ(), e.getDeltaMovement(), e.onGround(), e.noPhysics, e.getVehicle(), stones, lv.getBlockState(p.below()).getBlock(), lv.getBlockState(p).getBlock(), total(lv, at, e) - count(lv, at.offset(-5, 0, 0), plate()) - count(lv, at.offset(5, 0, 0), plate()), e.state(), lv.isPositionEntityTicking(p));
        if (e.getY() < at.getY() - 0.9) { net.indcomplex.IndComplex.LOG.info("FALL run {} now [{}] before [{}]", run, now, prev); return; }
        r.after(1, () -> watch(r, lv, at, e, run, n + 1, now));
    }

    private static Item plate() { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "aluminum_plate")); }

    /** Two chests five blocks out on each side, 24 plates in the first, and a shop robot told to carry them over. */
    private static AutomatonEntity haul(ServerLevel lv, BlockPos at) { return haul(lv, at, Automation.SHOP_ROBOT.get().create(lv)); }

    private static AutomatonEntity haul(ServerLevel lv, BlockPos at, AutomatonEntity e) {
        BlockPos from = at.offset(-5, 0, 0), to = at.offset(5, 0, 0);
        lv.setBlock(from, Blocks.CHEST.defaultBlockState(), 3);
        lv.setBlock(to, Blocks.CHEST.defaultBlockState(), 3);
        ((Container) lv.getBlockEntity(from)).setItem(0, new ItemStack(plate(), 24));
        e.moveTo(from.getX() + 1.5, at.getY(), from.getZ() + .5, 0, 0);
        e.owner = UUID.randomUUID();
        e.posA = from; e.posB = to;
        lv.addFreshEntity(e);
        e.setMode(AutomatonEntity.Mode.HAUL);
        return e;
    }

    private static int total(ServerLevel lv, BlockPos at, AutomatonEntity e) {
        int n = count(lv, at.offset(-5, 0, 0), plate()) + count(lv, at.offset(5, 0, 0), plate());
        for (ItemStack s : e.carry) if (s.is(plate())) n += s.getCount();
        return n;
    }

    /** Everything about the robot, for the line of a run that failed. */
    private static String last(ServerLevel lv, BlockPos at, AutomatonEntity e) {
        var p = e.getNavigation().getPath();
        return String.format("%d left, %d there, %d in all, robot at %.2f %.2f %.2f from the middle, state %d, battery %d, on ground %b, removed %b, age %d, path %s, wait '%s'",
                count(lv, at.offset(-5, 0, 0), plate()), count(lv, at.offset(5, 0, 0), plate()), total(lv, at, e),
                e.getX() - at.getX(), e.getY() - at.getY(), e.getZ() - at.getZ(), e.state(), e.battery, e.onGround(), e.isRemoved(), e.tickCount,
                p == null ? "none" : "to " + p.getTarget().subtract(at).toShortString() + " node " + p.getNextNodeIndex() + "/" + p.getNodeCount() + " reaches " + p.canReach(), e.waitReason);
    }

    private static void done(ServerLevel lv, BlockPos at, AutomatonEntity e) {
        e.discard();
        ((Container) lv.getBlockEntity(at.offset(-5, 0, 0))).clearContent();
        ((Container) lv.getBlockEntity(at.offset(5, 0, 0))).clearContent();
        clear(lv, at);
    }

    /** Looks every second until it is true or the time is up. */
    private static void until(Checks.Report r, int max, java.util.function.BooleanSupplier ready, java.util.function.IntConsumer then) { until(r, 0, max, ready, then); }

    private static void until(Checks.Report r, int ticks, int max, java.util.function.BooleanSupplier ready, java.util.function.IntConsumer then) {
        r.after(20, () -> {
            if (ticks + 20 >= max || ready.getAsBoolean()) then.accept(ticks + 20);
            else until(r, ticks + 20, max, ready, then);
        });
    }

    /** Floor, a wall across the middle with one opening, and in it the door. */
    private static void build(ServerLevel lv, BlockPos at, BlockState door) {
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) lv.setBlock(at.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        for (int z = -7; z <= 7; z++) for (int y = 0; y <= 2; y++) if (z != 0) lv.setBlock(at.offset(0, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        if (door.getBlock() instanceof DoorBlock) {
            BlockState d = door.setValue(DoorBlock.FACING, Direction.EAST);
            lv.setBlock(at, d, 2 | 16);
            lv.setBlock(at.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2 | 16);
            lv.setBlock(at.above(2), Blocks.STONE_BRICKS.defaultBlockState(), 2 | 16);
        } else {
            lv.setBlock(at, door, 2 | 16);
        }
    }

    private static void clear(ServerLevel lv, BlockPos at) {
        for (int y = 2; y >= -1; y--) for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) lv.setBlock(at.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        for (ItemEntity i : lv.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(10))) i.discard();
    }

    private static boolean shut(ServerLevel lv, BlockPos p) {
        BlockState s = lv.getBlockState(p);
        if (s.getBlock() instanceof DoorBlock) return !s.getValue(DoorBlock.OPEN);
        return s.getBlock() instanceof FenceGateBlock && !s.getValue(FenceGateBlock.OPEN);
    }

    private static void door(Checks.Report r, ServerLevel lv, BlockPos at, String name, BlockState door, Runnable then) {
        boolean iron = door.is(Blocks.IRON_DOOR);
        build(lv, at, door);
        AutomatonEntity e = haul(lv, at);
        until(r, 900, () -> iron ? e.waitReason.startsWith("Can't walk") : count(lv, at.offset(5, 0, 0), plate()) == 24 && shut(lv, at), ticks -> {
            int there = count(lv, at.offset(5, 0, 0), plate());
            r.check("doors: every item counted once (" + name + ")", total(lv, at, e) == 24, last(lv, at, e));
            if (iron) {
                r.check("doors: an iron door stays shut", there == 0 && shut(lv, at), there + " arrived, door " + lv.getBlockState(at));
                r.check("stuck: the robot says which block it cannot walk to", e.waitReason.startsWith("Can't walk to the "), last(lv, at, e));
            } else {
                r.check("doors: through the " + name, there == 24, last(lv, at, e));
                r.check("doors: the " + name + " is shut behind", shut(lv, at), lv.getBlockState(at) + " " + last(lv, at, e));
            }
            done(lv, at, e);
            then.run();
        });
    }

    private static int count(ServerLevel lv, BlockPos p, Item item) {
        Container c = (Container) lv.getBlockEntity(p);
        int n = 0;
        for (int s = 0; s < c.getContainerSize(); s++) if (c.getItem(s).is(item)) n += c.getItem(s).getCount();
        return n;
    }

    /** The cart is wider than an open door leaves: it names the door and what to use, and nothing is lost. */
    private static void cart(Checks.Report r, ServerLevel lv, BlockPos at, Runnable then) {
        build(lv, at, Blocks.OAK_DOOR.defaultBlockState());
        AutomatonEntity e = haul(lv, at, Automation.AGV.get().create(lv));
        until(r, 900, () -> e.waitReason.startsWith("The cart"), ticks -> {
            r.check("doors: the cart says it is too wide for a wooden door", e.waitReason.startsWith("The cart is too wide for the door at "), last(lv, at, e));
            r.check("doors: every item counted once (cart)", total(lv, at, e) == 24, last(lv, at, e));
            done(lv, at, e);
            then.run();
        });
    }

    /** A machinist whose machine stands behind the iron door gives up, goes back to where it was hired and says why. */
    private static void worker(Checks.Report r, ServerLevel lv, BlockPos at, Runnable then) {
        build(lv, at, Blocks.IRON_DOOR.defaultBlockState());
        BlockPos machine = at.offset(6, 0, 0), hired = at.offset(-5, 0, 0);
        lv.setBlock(machine, Machines.PRODUCTION.get(MachineType.HMC).get().defaultBlockState(), 3);
        IndustrialNpc n = World.NPC.get().create(lv);
        n.moveTo(hired.getX() + 1.5, at.getY(), hired.getZ() + .5, 0, 0);
        n.setup("", "machinist", null, "Check", hired);
        n.hire(machine, UUID.randomUUID(), net.indcomplex.economy.Bank.day(r.server));
        lv.addFreshEntity(n);
        r.after(900, () -> {
            r.check("stuck: a worker who cannot get to the machine says so", n.stuck().startsWith("Waiting: Can't walk to the "), "'" + n.stuck() + "' at " + n.blockPosition().toShortString());
            r.check("stuck: and waits where it was hired", n.blockPosition().closerThan(hired, 3), n.blockPosition().toShortString() + ", hired at " + hired.toShortString());
            n.discard();
            lv.setBlock(machine, Blocks.AIR.defaultBlockState(), 3);
            clear(lv, at);
            then.run();
        });
    }
}
