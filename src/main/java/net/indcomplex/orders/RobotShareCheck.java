/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.orders;

import net.indcomplex.automation.Automation;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.JobGate;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.*;

/**
 * Part of "/indc check robots": four robots all assigned to the same machine, three orders for three different machines.
 * Every machine must be worked, one robot at a time each, every order finished and every item counted.
 */
public final class RobotShareCheck {
    private static final MachineType[] TYPES = {MachineType.LASER_CUTTER, MachineType.INJECTION_MOLDER, MachineType.FIVE_AXIS_MILL};

    private final Checks.Report r;
    private final ServerLevel lv;
    private final BlockPos mid, supply, crate;
    private final BlockPos[] at = new BlockPos[3];
    private final Job[] jobs = new Job[3];
    private final Order[] orders = new Order[3];
    private final Runnable then;
    private final UUID owner = UUID.randomUUID();
    private final List<AutomatonEntity> robots = new ArrayList<>();
    private final Claim claim = new Claim(Claim.Kind.DEED, -79);
    private final Set<BlockPos> worked = new HashSet<>();
    private boolean doubled;
    private int most;

    private RobotShareCheck(Checks.Report r, ServerLevel lv, BlockPos p, Runnable then) {
        this.r = r; this.lv = lv; this.then = then; mid = p;
        for (int i = 0; i < 3; i++) at[i] = p.offset((i - 1) * 9, 0, 0);
        supply = p.offset(-4, 0, 6); crate = p.offset(4, 0, -6);
    }

    /** {@code at}: free air high up, chunks forced by the caller. */
    public static void run(Checks.Report r, ServerLevel lv, BlockPos at, Runnable then) { new RobotShareCheck(r, lv, at, then).start(); }

    private OrderManager om() { return OrderManager.get(r.server); }

    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> {
            try { next.run(); }
            catch (RuntimeException ex) { clear(); throw ex; }
        });
    }

    private void start() {
        String one = "Your Mill at 1 2 3 isn't assigned to your robot. Press Auto-assign on the robot.";
        String two = "Your Mill at 1 2 3 isn't assigned to your robot. Click the robot with the Task Tablet, press Clear, set its chests again, then click the machine.";
        r.check("share: the two wordings of one problem count as one", OrderManager.problem(one).equals(OrderManager.problem(two)) && !OrderManager.problem(one).equals(OrderManager.problem("Need 3 more Steel Plate.")));
        Set<Item> used = new HashSet<>();
        for (int i = 0; i < 3; i++) {
            MachineType t = TYPES[i];
            jobs[i] = Jobs.forMachine(t).stream().filter(j -> Sizing.fits(t, j) && !j.inputs().isEmpty() && JobGate.repFor(j.output().get()) == 0
                            && Planner.makeable(j.output().get()) && !used.contains(j.output().get())
                            && j.inputs().stream().allMatch(in -> used.stream().noneMatch(u -> in.ingredient().test(new ItemStack(u)))))
                    .min(Comparator.comparingInt(Job::ticks)).orElse(null);
            if (!r.check("share: a test part for the " + t.display, jobs[i] != null)) { then.run(); return; }
            used.add(jobs[i].output().get());
        }
        clear();
        claim.x0 = mid.getX() - 15; claim.z0 = mid.getZ() - 10; claim.x1 = mid.getX() + 15; claim.z1 = mid.getZ() + 10;
        claim.owner = owner;
        PropertyData.get(lv).deeds.add(0, claim);
        for (int x = -15; x <= 15; x++) for (int z = -10; z <= 10; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        for (int i = 0; i < 3; i++) lv.setBlock(at[i], Machines.PRODUCTION.get(TYPES[i]).get().defaultBlockState(), 3);
        lv.setBlock(supply, Blocks.CHEST.defaultBlockState(), 3);
        lv.setBlock(crate, net.indcomplex.ship.Ship.CRATE.get().defaultBlockState(), 3);
        if (lv.getBlockEntity(crate) instanceof net.indcomplex.ship.ShipCrateBE sc) sc.owner = owner;
        Container c = (Container) lv.getBlockEntity(supply);
        int slot = 0;
        for (Job j : jobs) {
            for (Job.Input in : j.inputs()) c.setItem(slot++, new ItemStack(in.ingredient().getItems()[0].getItem(), in.count() * 2));
            if (j.insertLevel() > 0) c.setItem(slot++, new ItemStack(Machines.CBN_INSERT.get(), 4));
        }
        for (int i = 0; i < 4; i++) {
            AutomatonEntity a = Automation.SHOP_ROBOT.get().create(lv);
            a.moveTo(mid.getX() - 3 + 2 * i + .5, mid.getY(), mid.getZ() + 3.5, 0, 0);
            a.owner = owner;
            a.posA = supply; a.posB = supply;
            a.machines.add(at[0]);
            lv.addFreshEntity(a);
            a.setMode(AutomatonEntity.Mode.TEND);
            robots.add(a);
        }
        step(60, () -> {
            boolean all = true;
            for (int i = 0; i < 3; i++) {
                String item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(jobs[i].output().get()).toString();
                orders[i] = om().create(owner, Order.MANUAL, -1, item, 2 * jobs[i].outCount());
                all &= orders[i] != null;
            }
            if (!r.check("share: three orders are taken", all)) { finish(); return; }
            watch(0);
        });
    }

    private void watch(int ticks) {
        Set<BlockPos> now = new HashSet<>();
        int n = 0;
        for (AutomatonEntity a : robots) {
            Task t = om().taskOf(a.getUUID());
            if (t == null) continue;
            n++;
            doubled |= !now.add(t.machine());
        }
        most = Math.max(most, n);
        worked.addAll(now);
        boolean done = Arrays.stream(orders).allMatch(o -> o.state == Order.State.DONE);
        if (!done && ticks < 4800) { step(2, () -> watch(ticks + 2)); return; }
        step(100, this::results);
    }

    private int count(Item i) {
        int n = 0;
        for (ItemEntity e : lv.getEntitiesOfClass(ItemEntity.class, new AABB(mid).inflate(16, 6, 12), x -> x.isAlive())) if (e.getItem().is(i)) n += e.getItem().getCount();
        for (BlockPos p : new BlockPos[]{supply, crate})
            if (lv.getBlockEntity(p) instanceof Container c) for (int s = 0; s < c.getContainerSize(); s++) if (c.getItem(s).is(i)) n += c.getItem(s).getCount();
        for (BlockPos p : at) if (lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity m) {
            for (int s = 0; s < m.inv.getSlots(); s++) if (m.inv.getStackInSlot(s).is(i)) n += m.inv.getStackInSlot(s).getCount();
            for (ItemStack s : m.waitingParts()) if (s.is(i)) n += s.getCount();
        }
        for (AutomatonEntity a : robots) for (ItemStack s : a.carriedAll()) if (s.is(i)) n += s.getCount();
        return n;
    }

    private void results() {
        r.check("share: all three machines were worked, two of them on no robot's list", worked.containsAll(Arrays.asList(at)), worked.size() + " of 3");
        r.check("share: never two robots on one machine", !doubled);
        r.check("share: robots work at the same time", most >= 2, "most at once " + most);
        for (int i = 0; i < 3; i++) {
            Job j = jobs[i];
            Item out = j.output().get();
            r.check("share: the order on the " + TYPES[i].display + " is finished", orders[i].state == Order.State.DONE, orders[i].state + " " + orders[i].note);
            r.check("share: " + j.id() + ", every part once", count(out) == 2 * j.outCount(), count(out) + " of " + 2 * j.outCount());
            for (Job.Input in : j.inputs()) {
                Item used = in.ingredient().getItems()[0].getItem();
                r.check("share: " + j.id() + ", material used up exactly", count(used) == 0, count(used) + " left");
            }
        }
        String item = orders[0].item;
        Order ship = om().create(owner, Order.MANUAL, -1, item, orders[0].qty + 64), stuck = om().create(owner, Order.MANUAL, -1, item, orders[0].qty + 64);
        step(100, () -> {
            om().booked(ship);
            String a = robots.get(1).statusText();
            // with crewfix an idle robot says one reason and never an order's blocked text (that is in /robots check)
            boolean crew = net.indcomplex.shop.Crew.on();
            String quiet = "Idle, nothing to do: nothing to carry or make yet";
            if (crew) r.check("share: an idle robot does not repeat a stuck order's text", stuck.state == Order.State.BLOCKED && a.equals(quiet), a);
            else r.check("share: an idle robot shows the blocked order, not the one being shipped", a.startsWith("Order #" + stuck.id + ":"), a);
            om().booked(stuck);
            String b = robots.get(1).statusText();
            r.check("share: nothing blocked, an idle robot waits for an order", b.equals(crew ? quiet : "Waiting for an order"), b);
            finish();
        });
    }

    private void finish() {
        for (Order o : om().orders(owner)) om().cancel(o.id);
        clear();
        if (!alone) step(40, this::alone);
        else then.run();
    }

    // ---- a robot nobody set up: no machine assigned, no chest set; a part made in two steps ----
    private boolean alone;

    private void alone() {
        alone = true;
        MachineType[] types = new MachineType[2];
        Job first = null, second = null;
        for (MachineType t2 : MachineType.values()) for (Job b : Jobs.forMachine(t2)) {
            if (b.inputs().size() != 1 || b.insertLevel() > 0 || !plain(t2, b)) continue;
            for (MachineType t1 : MachineType.values()) for (Job a : Jobs.forMachine(t1)) {
                if (t1 == t2 || a.insertLevel() > 0 || a.inputs().isEmpty() || !plain(t1, a) || !b.inputs().get(0).ingredient().test(new ItemStack(a.output().get()))) continue;
                if (a.inputs().stream().anyMatch(in -> in.ingredient().test(new ItemStack(b.output().get())))) continue;
                if (first == null || a.ticks() + b.ticks() < first.ticks() + second.ticks()) { first = a; second = b; types[0] = t1; types[1] = t2; }
            }
        }
        if (!r.check("alone: a two step test part", first != null)) { then.run(); return; }
        Job a = first, b = second;
        int need = b.inputs().get(0).count(), sets = (need + a.outCount() - 1) / a.outCount();
        claim.owner = owner;
        PropertyData.get(lv).deeds.add(0, claim);
        for (int x = -15; x <= 15; x++) for (int z = -10; z <= 10; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        for (int i = 0; i < 2; i++) lv.setBlock(at[i], Machines.PRODUCTION.get(types[i]).get().defaultBlockState(), 3);
        lv.setBlock(supply, Blocks.CHEST.defaultBlockState(), 3);
        lv.setBlock(crate, net.indcomplex.ship.Ship.CRATE.get().defaultBlockState(), 3);
        if (lv.getBlockEntity(crate) instanceof net.indcomplex.ship.ShipCrateBE sc) sc.owner = owner;
        Container c = (Container) lv.getBlockEntity(supply);
        int slot = 0;
        for (Job.Input in : a.inputs()) c.setItem(slot++, new ItemStack(in.ingredient().getItems()[0].getItem(), in.count() * sets));
        AutomatonEntity robot = Automation.SHOP_ROBOT.get().create(lv);
        robot.moveTo(mid.getX() + .5, mid.getY(), mid.getZ() + 3.5, 0, 0);
        robot.owner = owner;
        lv.addFreshEntity(robot);
        robot.setMode(AutomatonEntity.Mode.TEND);
        robots.add(robot);
        step(60, () -> {
            Order o = om().create(owner, Order.MANUAL, -1, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(b.output().get()).toString(), b.outCount());
            if (!r.check("alone: the order is taken", o != null)) { done(); return; }
            wait(o, 0, () -> {
                r.check("alone: " + a.id() + " then " + b.id() + " finished with no machine assigned and no chest set", o.state == Order.State.DONE, o.state + " " + o.note);
                r.check("alone: the ordered parts once, in the crate", count(b.output().get()) == b.outCount(), count(b.output().get()) + " of " + b.outCount());
                for (Job.Input in : a.inputs()) {
                    Item used = in.ingredient().getItems()[0].getItem();
                    r.check("alone: material used up exactly", count(used) == 0, count(used) + " left");
                }
                int left = sets * a.outCount() - need;
                r.check("alone: parts left over from the first step are kept", count(a.output().get()) == left, count(a.output().get()) + " of " + left);
                done();
            });
        });
    }

    private void wait(Order o, int ticks, Runnable next) {
        if (o.state != Order.State.DONE && ticks < 4800) step(5, () -> wait(o, ticks + 5, next));
        else step(100, next);
    }

    private void done() {
        for (Order o : om().orders(owner)) om().cancel(o.id);
        clear();
        then.run();
    }

    private static boolean plain(MachineType t, Job j) {
        return Sizing.fits(t, j) && JobGate.repFor(j.output().get()) == 0 && Planner.makeable(j.output().get());
    }

    private void clear() {
        robots.forEach(AutomatonEntity::discard);
        robots.clear();
        for (BlockPos p : new BlockPos[]{supply, crate}) if (lv.getBlockEntity(p) instanceof Container c) c.clearContent();
        for (BlockPos p : at) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        lv.setBlock(supply, Blocks.AIR.defaultBlockState(), 3);
        lv.setBlock(crate, Blocks.AIR.defaultBlockState(), 3);
        for (int x = -15; x <= 15; x++) for (int z = -10; z <= 10; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.AIR.defaultBlockState(), 3);
        lv.getEntitiesOfClass(ItemEntity.class, new AABB(mid).inflate(16, 6, 12), x -> true).forEach(ItemEntity::discard);
        PropertyData.get(lv).deeds.remove(claim);
    }
}
