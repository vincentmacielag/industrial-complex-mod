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
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.shop.Crew;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** "/indc check crewfix": one robot per order, parked orders, nothing lost, one chat line per new trouble. */
final class CrewCheck {
    private CrewCheck() {}

    static void init() {
        Checks.add("crewfix", r -> {
            if (Crew.on()) new Run(r).start();
            else { r.check("crewfix is switched off on this server: nothing to test", true); r.done(); }
        });
    }

    private static final class Run {
        final Checks.Report r;
        final ServerLevel lv;
        final BlockPos at, chest, crate;
        final UUID owner = UUID.randomUUID();
        final Job fin = Jobs.get("fin_set"), body = Jobs.get("body_panel"), rail = Jobs.get("frame_rail");
        final List<BlockPos> m = new ArrayList<>();
        final List<AutomatonEntity> bots = new ArrayList<>();
        final List<Order> orders = new ArrayList<>();
        final List<ChunkPos> forced = new ArrayList<>();
        final Map<Integer, Set<UUID>> did = new HashMap<>();

        Run(Checks.Report r) {
            this.r = r;
            lv = r.server.overworld();
            BlockPos s = lv.getSharedSpawnPos();
            at = new BlockPos((s.getX() & ~15) + 72, lv.getMaxBuildHeight() - 20, (s.getZ() & ~15) + 8);
            chest = at.offset(-2, 0, 4);
            crate = at.offset(2, 0, 4);
        }

        OrderManager om() { return OrderManager.get(r.server); }
        Container box() { return (Container) lv.getBlockEntity(chest); }

        void start() {
            ChunkPos c = new ChunkPos(at);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
                if (lv.setChunkForced(c.x + x, c.z + z, true)) forced.add(new ChunkPos(c.x + x, c.z + z));
            step(60, this::one);
        }

        void step(int ticks, Runnable next) {
            r.after(ticks, () -> {
                try { next.run(); }
                catch (RuntimeException ex) { end(); throw ex; }
            });
        }

        /** Looks every 5 ticks until true or out of time. */
        void until(int ticks, java.util.function.BooleanSupplier done, Runnable then) {
            step(5, () -> {
                for (AutomatonEntity a : bots) { Task t = om().taskOf(a.getUUID()); if (t != null) did.computeIfAbsent(t.order(), k -> new HashSet<>()).add(a.getUUID()); }
                if (done.getAsBoolean() || ticks <= 0) then.run(); else until(ticks - 5, done, then);
            });
        }

        void clean() {
            for (Order o : orders) om().cancel(o.id);
            orders.clear();
            bots.forEach(a -> { om().unassign(a.getUUID()); a.discard(); });
            bots.clear();
            for (BlockPos p : m) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            m.clear();
            for (BlockPos p : new BlockPos[]{chest, crate}) {
                if (lv.getBlockEntity(p) instanceof Container c) c.clearContent();
                lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
            lv.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(40)).forEach(ItemEntity::discard);
        }

        void end() {
            clean();
            for (int x = -18; x <= 18; x++) for (int z = -20; z <= 8; z++) lv.setBlock(at.offset(x, -1, z), Blocks.AIR.defaultBlockState(), 3);
            for (ChunkPos c : forced) lv.setChunkForced(c.x, c.z, false);
            r.done();
        }

        /** Floor, chest of plates, crate, this many laser cutters. */
        void shop(int machines) {
            for (int x = -18; x <= 18; x++) for (int z = -20; z <= 8; z++) lv.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 3);
            for (int i = 0; i < machines; i++) {
                BlockPos p = machines <= 5 ? at.offset(-6 + 3 * i, 0, -3) : at.offset(-14 + 3 * (i % 10), 0, -3 - 3 * (i / 10));
                lv.setBlock(p, Machines.PRODUCTION.get(MachineType.LASER_CUTTER).get().defaultBlockState(), 3);
                ShopRegistry.touchNow((ProductionMachineBlockEntity) lv.getBlockEntity(p));
                ShopRegistry.get(r.server).recs.get(lv.dimension().location() + "|" + p.asLong()).owner = owner;
                m.add(p);
            }
            lv.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
            lv.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
            if (lv.getBlockEntity(crate) instanceof ShipCrateBE c) c.owner = owner;
        }

        net.minecraft.world.item.Item plate(Job j) { return j.inputs().get(0).ingredient().getItems()[0].getItem(); }
        void stock(Job j) {
            Container c = box();
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) { c.setItem(i, new ItemStack(plate(j), 64)); return; }
        }

        AutomatonEntity robot(int i, boolean auto, boolean ai) {
            AutomatonEntity a = Automation.SHOP_ROBOT.get().create(lv);
            a.moveTo(at.getX() - 8 + (i % 17) + .5, at.getY(), at.getZ() + 1.5 + (i / 17), 0, 0);
            a.owner = owner;
            a.setNoAi(!ai);
            lv.addFreshEntity(a);
            if (auto) a.startAuto(); else a.setMode(AutomatonEntity.Mode.TEND);
            a.posA = chest; a.posB = chest;
            bots.add(a);
            return a;
        }

        Order order(Job j, int qty) {
            Order o = om().create(owner, Order.MANUAL, -1, "indcomplex:" + j.id(), qty);
            if (o != null) orders.add(o);
            return o;
        }

        String state() { return orders.stream().map(o -> o.state + " " + o.note + " by " + did.getOrDefault(o.id, Set.of()).size()).toList().toString(); }

        // ---- 1: three robots, three orders, the same machines
        void one() {
            shop(3);
            stock(fin); stock(rail);
            for (int i = 0; i < 3; i++) robot(i * 3, true, true);
            if (!r.check("three orders are taken", order(fin, 2) != null & order(body, 2) != null & order(rail, 2) != null)) { end(); return; }
            until(2400, () -> orders.stream().allMatch(o -> o.state.over()), () -> {
                r.check("three robots, three orders: all finished", orders.stream().allMatch(o -> o.state == Order.State.DONE), state());
                r.check("each order was worked by exactly one robot to the end", orders.stream().allMatch(o -> did.getOrDefault(o.id, Set.of()).size() == 1), state());
                Set<UUID> who = new HashSet<>();
                orders.forEach(o -> who.addAll(did.getOrDefault(o.id, Set.of())));
                r.check("three different robots did them", who.size() == 3, who.size());
                clean();
                step(10, this::park);
            });
        }

        // ---- 2: a stuck order is parked, another is done, and it is taken up again
        void park() {
            shop(3);
            stock(rail);
            AutomatonEntity a = robot(3, true, true);
            Order stuck = order(body, 2);
            until(200, () -> a.getUUID().equals(stuck.bot) && stuck.state == Order.State.BLOCKED, () -> {
                r.check("a lone robot takes the order although material is missing", a.getUUID().equals(stuck.bot), state());
                box().clearContent(); stock(fin);
                // body panels and frame rails take different plates: only the rails can be made
                box().clearContent(); stock(rail);
                boolean same = plate(body) == plate(rail);
                Order other = order(same ? fin : rail, 2);
                if (same) r.check("body panel and frame rail take the same plate: parked order not testable", false);
                until(1600, () -> other.state.over(), () -> {
                    r.check("the other order is done while the stuck one stays this robot's", other.state == Order.State.DONE && a.getUUID().equals(stuck.bot) && !stuck.state.over(), state());
                    stock(body);
                    until(1600, () -> stuck.state.over(), () -> {
                        r.check("the parked order is taken up again and finished by the same robot", stuck.state == Order.State.DONE && did.getOrDefault(stuck.id, Set.of()).equals(Set.of(a.getUUID())), state());
                        clean();
                        step(10, this::lost);
                    });
                });
            });
        }

        /** Every plate anywhere: chest, machines, hands, floor. */
        int plates() {
            net.minecraft.world.item.Item it = plate(fin);
            int n = box().countItem(it);
            for (BlockPos p : m) if (lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity be)
                for (int i = 0; i < be.inv.getSlots(); i++) if (be.inv.getStackInSlot(i).is(it)) n += be.inv.getStackInSlot(i).getCount();
            for (AutomatonEntity a : bots) if (!a.isRemoved()) for (ItemStack s : a.carriedAll()) if (s.is(it)) n += s.getCount();
            for (ItemEntity e : lv.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(40))) if (e.isAlive() && e.getItem().is(it)) n += e.getItem().getCount();
            return n;
        }
        static boolean holds(AutomatonEntity a) { return a.carriedAll().stream().anyMatch(s -> !s.isEmpty()); }

        // ---- 3: cleared and destroyed mid-order with items in hand
        void lost() {
            shop(3);
            stock(fin);
            AutomatonEntity a = robot(3, true, true);
            Order o = order(fin, 24);
            until(600, () -> holds(a), () -> {
                int before = plates();
                r.check("the robot has material in its hands", holds(a) && a.getUUID().equals(o.bot), state());
                a.clear();
                r.check("Clear: nothing lost or doubled", plates() == before && !holds(a), before + " then " + plates());
                r.check("Clear: no machines, chests or order, Manual", a.machines.isEmpty() && a.posA == null && a.posB == null && o.bot == null && !a.isAuto() && om().taskOf(a.getUUID()) == null);
                a.startAuto(); a.posA = chest; a.posB = chest;
                AutomatonEntity b = robot(9, false, true);
                b.setMode(AutomatonEntity.Mode.IDLE);
                until(800, () -> holds(a), () -> {
                    int held = plates();
                    r.check("in hand again", holds(a), state());
                    a.kill();
                    r.check("destroyed with items in hand and a loaded machine: every plate still there", plates() == held, held + " then " + plates());
                    r.check("the order is back in the queue", o.bot == null && !o.state.over(), o.bot);
                    r.check("a destroyed robot can be handed nothing", !a.isRemoved() && !Triggers.every(r.server).contains(a));
                    om().poll();   // while it still lies dying in the world
                    r.check("a dying robot is given no order", o.bot == null, o.bot);
                    b.startAuto(); b.posA = chest; b.posB = chest;
                    until(400, () -> om().taskOf(b.getUUID()) != null, () -> {
                        r.check("another robot takes it over", b.getUUID().equals(o.bot), state() + " bot=" + o.bot + " a=" + a.getUUID() + " b=" + b.getUUID() + " bTask=" + om().taskOf(b.getUUID()) + " aRemoved=" + a.isRemoved() + " aAuto=" + a.isAuto());
                        b.applyAction(4);
                        r.check("Stop: Manual, the order back in the queue", !b.isAuto() && o.bot == null && om().taskOf(b.getUUID()) == null);
                        clean();
                        step(10, this::rest);
                    });
                });
            });
        }

        // ---- 4: manual robot, five machines, save and reload, chat, cost
        void rest() {
            shop(5);
            stock(fin); stock(fin); stock(fin); stock(rail); stock(rail);   // enough for all five orders
            AutomatonEntity hand = robot(0, false, false);
            hand.configure(null, m.get(0), false);
            for (int i = 1; i <= 5; i++) robot(i * 2, true, false);
            for (int i = 0; i < 5; i++) order(i % 2 == 0 ? fin : rail, 32);
            step(100, () -> {
                Set<BlockPos> got = new HashSet<>();
                for (AutomatonEntity a : bots) if (a.isAuto()) { Task t = om().claim(a, Set.of(), x -> true); if (t != null) got.add(t.machine()); }
                r.check("five robots on Auto reach all five machines, more than the three one could tend", got.size() == 5 && m.stream().allMatch(p -> bots.get(1).covers(p)), got.size() + " " + state());
                r.check("a manual robot keeps its machine, is not on Auto and gets no order", hand.machines.equals(List.of(m.get(0))) && !hand.isAuto() && orders.stream().noneMatch(o -> hand.getUUID().equals(o.bot)));
                r.check("a manual robot takes no task of a claimed order", om().claim(hand, Set.of(m.get(0)), x -> true) == null);

                AutomatonEntity a = bots.get(1);
                CompoundTag saved = new CompoundTag(), old = new CompoundTag();
                a.addAdditionalSaveData(saved);
                hand.addAdditionalSaveData(old);
                AutomatonEntity copy = Automation.SHOP_ROBOT.get().create(lv);
                copy.readAdditionalSaveData(saved);
                boolean on = copy.isAuto() && a.autoAt.equals(copy.autoAt);
                copy.readAdditionalSaveData(old);
                r.check("save and reload: Auto stays; a manual robot (and an old save) stays manual", on && !copy.isAuto());
                om().setChat(owner, OrderManager.CHAT_OFF);
                OrderData data = OrderData.load(OrderData.get(r.server).save(new CompoundTag(), lv.registryAccess()), lv.registryAccess());
                r.check("save and reload: each order keeps its robot", orders.stream().allMatch(o -> Objects.equals(data.orders.get(o.id).bot, o.bot)) && orders.stream().anyMatch(o -> o.bot != null));
                r.check("save and reload: the chat setting is kept, the default is few", data.chat.getOrDefault(owner, 0) == OrderManager.CHAT_OFF && om().chat(UUID.randomUUID()) == OrderManager.CHAT_FEW);
                om().setChat(owner, OrderManager.CHAT_FEW);
                box().clearContent();
                for (AutomatonEntity x : bots) om().release(x);   // nothing in hand, nothing in the chest
                step(100, () -> {
                    Set<String> t = om().troubles(owner, System.currentTimeMillis());
                    r.check("orders without material are troubles of the kind material", t.stream().anyMatch(k -> k.endsWith(":material")), t + " " + state());
                    chat();
                    clean();
                    step(10, this::cost);
                });
            });
        }

        // ---- 5: what 30 robots, 60 machines and 20 orders cost
        void cost() {
            shop(60);
            stock(fin); stock(rail);
            for (int i = 0; i < 30; i++) robot(i, true, false);
            for (int i = 0; i < 20; i++) order(i % 2 == 0 ? fin : rail, 64);
            step(100, () -> {
                long worst = 0, sum = 0;
                for (int i = 0; i < 10; i++) {
                    for (AutomatonEntity a : bots) om().release(a);   // every look plans and hands out afresh
                    long t0 = System.nanoTime();
                    om().poll();
                    for (AutomatonEntity a : bots) om().claim(a, Set.of(), x -> true);
                    long t = System.nanoTime() - t0;
                    sum += t; worst = Math.max(worst, t);
                }
                double perTick = sum / 10 / 40 / 1e6;
                r.check("30 robots, 60 machines, 20 orders: under 2 ms per tick", perTick < 2, String.format(Locale.ROOT, "%.3f ms per tick on average, worst look %.1f ms (one look every 40 ticks)", perTick, worst / 1e6));
                net.indcomplex.IndComplex.LOG.info("crewfix cost: {} ms per tick, worst look {} ms", String.format(Locale.ROOT, "%.3f", perTick), String.format(Locale.ROOT, "%.1f", worst / 1e6));
                clean();
                step(10, this::reach);
            });
        }

        /** A robot with a chosen place and id (the lower id is served first), not moving. */
        AutomatonEntity still(int id, BlockPos pos) {
            AutomatonEntity a = Automation.SHOP_ROBOT.get().create(lv);
            a.setUUID(new UUID(7, id));
            a.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 0, 0);
            a.owner = owner;
            a.setNoAi(true);
            lv.addFreshEntity(a);
            a.posA = chest; a.posB = chest;
            bots.add(a);
            return a;
        }

        // ---- 6: an order never stays with a robot that cannot get to its machines
        void reach() {
            shop(3);
            stock(fin);
            AutomatonEntity far = still(1, at.offset(0, 0, 38));
            far.startAuto(); far.posA = chest; far.posB = chest;
            Order o = order(fin, 2);
            step(50, () -> {
                r.check("out of reach of every machine: the order says so, not 'press Auto-assign'", far.getUUID().equals(o.bot) && o.state == Order.State.BLOCKED && !o.note.contains("Auto-assign"), state());
                AutomatonEntity near = still(2, at.offset(0, 0, 2));
                near.startAuto(); near.posA = chest; near.posB = chest;
                step(100, () -> {
                    r.check("an order goes from a robot that cannot reach its machines to one that can", near.getUUID().equals(o.bot), o.bot + " " + state());
                    clean();
                    step(10, this::waits);
                });
            });
        }

        // ---- 7: waiting for a busy machine, hand-set robots, the switches
        void waits() {
            shop(1);
            stock(fin);
            AutomatonEntity x = still(1, at.offset(-2, 0, 2)), y = still(2, at.offset(2, 0, 2));
            x.startAuto(); x.posA = chest; x.posB = chest;
            Order first = order(fin, 8);
            step(50, () -> {
                r.check("the first robot holds the machine", om().claim(x, Set.of(), t -> true) != null && x.getUUID().equals(first.bot), state());
                y.startAuto(); y.posA = chest; y.posB = chest;
                Order second = order(fin, 8);
                step(50, () -> {
                    r.check("the second order waits for the machine with the second robot", y.getUUID().equals(second.bot) && !om().active(y, second), state());
                    box().setItem(20, new ItemStack(body.output().get(), 2));
                    Order third = order(body, 2);
                    step(50, () -> {
                        r.check("a robot waiting for a busy machine takes another order it can do", y.getUUID().equals(third.bot) && y.getUUID().equals(second.bot), state());
                        r.check("its row names the order it works on", om().robotOrder(y).startsWith("Order #" + third.id), om().robotOrder(y));
                        Order loose = order(rail, 2);
                        r.check("a busy robot picks up no second order by carrying for it", !om().mayWork(x, loose));
                        r.check("all off: only robots on Auto are counted and stopped", net.indcomplex.shop.AutoAssign.allOff(bots, owner) == 2 && !x.isAuto() && first.bot == null);
                        clean();
                        step(10, this::gap);
                    });
                });
            });
        }

        void gap() {
            shop(3);
            stock(fin); stock(rail);
            AutomatonEntity x = still(1, at.offset(-2, 0, 2));
            x.startAuto(); x.posA = chest; x.posB = chest;
            Order first = order(fin, 8);
            step(50, () -> {
                om().claim(x, Set.of(), t -> true);
                Order second = order(rail, 2);
                step(50, () -> {
                    om().release(x);   // a step is done, the next one is not planned yet
                    Task early = om().claim(x, Set.of(), t -> true);
                    r.check("between two steps a robot takes no second order", x.getUUID().equals(first.bot) && second.bot == null
                            && (early == null || early.order() == first.id) && !om().mayWork(x, second), state());
                    step(50, () -> {
                        Task next = om().claim(x, Set.of(), t -> true);
                        r.check("it goes on with its own order", next != null && next.order() == first.id && second.bot == null, state());
                        clean();
                        step(10, this::hand);
                    });
                });
            });
        }

        void hand() {
            shop(3);
            stock(fin);
            AutomatonEntity h = still(1, at.offset(-2, 0, 2)), a = still(2, at.offset(2, 0, 2));
            h.configure(null, m.get(0), false);
            h.setMode(AutomatonEntity.Mode.TEND);
            a.setMode(AutomatonEntity.Mode.IDLE);
            Order o = order(fin, 8);
            step(50, () -> {
                r.check("a hand-set robot takes a task of an unclaimed order", om().claim(h, Set.of(m.get(0)), t -> true) != null && o.bot == null, state());
                a.startAuto(); a.posA = chest; a.posB = chest;
                step(50, () -> {
                    r.check("an order in a hand-set robot's grip gets no second robot", o.bot == null && om().taskOf(a.getUUID()) == null, o.bot);
                    a.applyAction(8);
                    r.check("keep a part running ends Auto", !a.isAuto() && o.bot == null);
                    r.check("a robot with no machine is not told to press Auto-assign", !a.statusText().contains("Auto-assign"), a.statusText());
                    end();
                });
            });
        }

        void chat() {
            Notices n = new Notices();
            long t0 = 1_000_000_000L;
            List<String> said = new ArrayList<>();
            // one blocked order whose words flip between three missing things, looked at every 2 s for 9 minutes
            for (long t = t0; t < t0 + 540_000; t += 2000) {
                String s = n.step(Set.of("o:28:material"), t);
                if (s != null) said.add(s);
            }
            r.check("a note flipping between missing items gives one chat line", said.size() == 1 && said.get(0).contains("1 order needs something"), said);
            long first = t0 + 6000;
            r.check("no reminder before ten minutes", n.step(Set.of("o:28:material"), first + Notices.AGAIN - 2000) == null);
            r.check("one reminder after ten minutes", n.step(Set.of("o:28:material"), first + Notices.AGAIN) != null && n.step(Set.of("o:28:material"), first + Notices.AGAIN + 2000) == null);
            Notices many = new Notices();
            Set<String> three = Set.of("o:1:material", "o:2:machine", "o:3:material", "o:3:machine");
            for (int i = 0; i < 3; i++) many.added("x", t0 + i * 2000);
            String early = many.step(three, t0 + 4000), line = many.step(three, t0 + 4000 + Notices.SETTLE);
            r.check("several orders at once: one line", early == null && line != null && line.contains("3 orders added") && line.contains("3 orders need something")
                    && many.step(three, t0 + 20_000) == null, line);
        }

    }
}
