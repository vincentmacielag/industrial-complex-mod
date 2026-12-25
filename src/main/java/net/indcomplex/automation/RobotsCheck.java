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
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * "/indc check robots": what the robot and worker fixes must keep true, without a player. One laser cutter high above the
 * world spawn, taken away again with everything it dropped. Every point counts the items.
 */
public final class RobotsCheck {
    private RobotsCheck() {}

    public static void init() {
        Checks.add("robots", r -> {
            if (net.indcomplex.core.Lanes.on("robots")) new Run(r).start();
            else { r.check("robots are switched off on this server: nothing to test", true); r.done(); }
        });
    }

    private static final class Run {
        final Checks.Report r;
        final ServerLevel lv;
        final BlockPos at;
        final AABB box;
        final List<ChunkPos> forced = new ArrayList<>();
        final Job job = Jobs.get("fin_set");
        Set<UUID> before;
        Item fin, plate;

        Run(Checks.Report r) {
            this.r = r;
            lv = r.server.overworld();
            BlockPos s = lv.getSharedSpawnPos();
            at = new BlockPos((s.getX() & ~15) + 8, lv.getMaxBuildHeight() - 20, (s.getZ() & ~15) + 8);
            box = new AABB(at.getX() - 24, lv.getMinBuildHeight(), at.getZ() - 24, at.getX() + 24, lv.getMaxBuildHeight() + 8, at.getZ() + 24);
        }

        void start() {
            ChunkPos c = new ChunkPos(at);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                if (lv.setChunkForced(c.x + x, c.z + z, true)) forced.add(new ChunkPos(c.x + x, c.z + z));
            step(60, this::full);
        }

        /** The next step; a step that throws still takes the machine and the items away. */
        void step(int ticks, Runnable next) {
            r.after(ticks, () -> {
                try { next.run(); }
                catch (RuntimeException ex) { end(); throw ex; }
            });
        }

        void end() {
            lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);   // drops what is still inside, swept right after
            sweep();
            // chip orders after the rest, on the same chunks
            net.indcomplex.orders.RobotShareCheck.run(r, lv, at, () ->
            net.indcomplex.orders.ChipOrderCheck.run(r, lv, at, () -> {
                for (ChunkPos c : forced) lv.setChunkForced(c.x, c.z, false);
                r.done();
            }));
        }

        // ---- helpers ----
        List<ItemEntity> loose() { return lv.getEntitiesOfClass(ItemEntity.class, box, e -> e.isAlive() && !before.contains(e.getUUID())); }
        int loose(Item i) { return loose().stream().filter(e -> e.getItem().is(i)).mapToInt(e -> e.getItem().getCount()).sum(); }
        boolean hard(Item i) { return loose().stream().filter(e -> e.getItem().is(i)).allMatch(e -> e.getAge() == -32768 && e.isInvulnerable()); }
        void sweep() { loose().forEach(Entity::discard); }

        ProductionMachineBlockEntity machine() {
            lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
            sweep();
            lv.setBlock(at, Machines.PRODUCTION.get(MachineType.LASER_CUTTER).get().defaultBlockState(), 3);
            return (ProductionMachineBlockEntity) lv.getBlockEntity(at);
        }

        void reload(ProductionMachineBlockEntity pm, CompoundTag tag) { pm.loadWithComponents(tag, lv.registryAccess()); pm.setChanged(); }
        CompoundTag saved(ProductionMachineBlockEntity pm) { return pm.saveWithoutMetadata(lv.registryAccess()); }

        /** A part in work, as a save would have it. */
        void inWork(ProductionMachineBlockEntity pm, int batch, int total, float progress, int cyclesLeft) {
            CompoundTag t = saved(pm);
            t.putString("job", job.id());
            t.putBoolean("running", true); t.putBoolean("inProcess", true); t.putBoolean("repeat", true);
            t.putInt("batch", batch); t.putInt("total", total); t.putFloat("progress", progress); t.putInt("cyclesLeft", cyclesLeft);
            t.putInt("hand", 0);
            reload(pm, t);
        }

        int slots(ProductionMachineBlockEntity pm) {
            int n = 0;
            for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++)
                if (pm.inv.getStackInSlot(i).is(fin)) n += pm.inv.getStackInSlot(i).getCount();
            return n;
        }
        static int waiting(ProductionMachineBlockEntity pm) { return pm.waitingParts().stream().mapToInt(ItemStack::getCount).sum(); }

        // ---- 1: a full output ----
        void full() {
            before = lv.getEntitiesOfClass(ItemEntity.class, box).stream().map(Entity::getUUID).collect(Collectors.toSet());
            if (!r.check("free spot for the test machine", lv.getBlockState(at).isAir(), at.toShortString())) { r.done(); return; }
            if (!r.check("the test job exists", job != null)) { end(); return; }
            fin = job.result().getItem();
            plate = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "aluminum_plate"));
            ProductionMachineBlockEntity pm = machine();
            int made = 500 * job.outCount(), had = pm.partsMade;   // more than six slots hold
            inWork(pm, 500, 10, 100000f, -1);
            step(5, () -> {
                r.check("full output: every part is counted once", pm.partsMade - had == made && slots(pm) + waiting(pm) == made, made + " made, " + slots(pm) + " in the slots, " + waiting(pm) + " waiting");
                r.check("full output: the rest waits inside, nothing on the floor", waiting(pm) > 0 && loose(fin) == 0, waiting(pm) + " waiting, " + loose(fin) + " loose");
                int inside = waiting(pm);
                reload(pm, saved(pm));
                r.check("full output: the waiting parts are saved", waiting(pm) == inside, inside + " before, " + waiting(pm) + " after");
                for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) pm.inv.setStackInSlot(i, ItemStack.EMPTY);
                step(3, () -> {
                    r.check("full output: with room again they move into the slots", slots(pm) > 0 && slots(pm) + waiting(pm) == inside, inside + " waited, " + slots(pm) + " in the slots, " + waiting(pm) + " waiting");
                    broken();
                });
            });
        }

        void broken() {
            ProductionMachineBlockEntity pm = machine();
            inWork(pm, 500, 10, 100000f, -1);
            step(5, () -> {
                int inside = slots(pm) + waiting(pm);
                lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                step(2, () -> {
                    r.check("broken machine: every part comes out once", inside > 0 && loose(fin) == inside, inside + " inside, " + loose(fin) + " loose");
                    stop();
                });
            });
        }

        // ---- 2: a player's stop sticks ----
        void stop() {
            ProductionMachineBlockEntity pm = machine();
            pm.remoteRun(job.id(), -1);
            pm.stoppedByPlayer(false);
            r.check("stop: a run nobody works on is not marked", !pm.offForOrders());
            pm.hold();   // as a working robot does
            pm.stoppedByPlayer(false);
            pm.remoteStop();
            r.check("stop: a player's stop of a robot's run is marked", pm.offForOrders());
            reload(pm, saved(pm));
            r.check("stop: the mark is saved", pm.offForOrders());
            pm.allowOrders();
            r.check("stop: resume takes the mark away", !pm.offForOrders());
            pm.remoteRun(job.id(), -1);
            pm.startedByPlayer();
            pm.stoppedByPlayer(true);
            r.check("stop: a player's own run is never marked", !pm.offForOrders());
            robot();
        }

        // ---- 3: a robot that goes away mid-part ----
        void robot() {
            ProductionMachineBlockEntity pm = machine();
            int had = pm.partsMade;
            inWork(pm, 1, 40, 0f, 5);
            AutomatonEntity e = Automation.SHOP_ROBOT.get().create(lv);
            e.moveTo(at.getX() + 3.5, at.getY(), at.getZ() + .5, 0, 0);
            CompoundTag t = e.saveWithoutId(new CompoundTag()), o = new CompoundTag();
            o.putString("key", "check"); o.putInt("order", -1); o.putString("job", job.id()); o.putLong("pos", at.asLong()); o.putInt("base", had); o.putBoolean("started", true);
            t.put("orderJob", o);
            e.load(t);
            e.owner = UUID.randomUUID();
            e.addCarry(new ItemStack(plate, 5));
            Item body = e.dropItem();
            e.kill();
            r.check("robot lost mid-part: what it carried and the robot itself are on the floor once", loose(plate) == 5 && loose(body) == 1 && hard(plate) && hard(body), loose(plate) + " plates, " + loose(body) + " robot");
            r.check("robot lost mid-part: the machine goes on with that part", pm.running() && pm.inProcess(), "running " + pm.running() + ", part in work " + pm.inProcess());
            step(60, () -> {
                r.check("robot lost mid-part: the part is finished, then the machine is free", !pm.running() && !pm.inProcess(), "running " + pm.running() + ", part in work " + pm.inProcess());
                r.check("robot lost mid-part: that one part, once", pm.partsMade - had == job.outCount() && slots(pm) == job.outCount() && loose(fin) == 0,
                        (pm.partsMade - had) + " made, " + slots(pm) + " in the slots, " + loose(fin) + " loose");
                drone();
            });
        }

        // ---- 4: drone cargo ----
        CargoDroneEntity loaded(BlockPos pad) {
            CargoDroneEntity d = Automation.DRONE.get().create(lv);
            d.pad = pad;
            d.cargo.add(new ItemStack(fin, 5));
            d.setPos(at.getX() + .5, at.getY() + 2, at.getZ() + 3.5);
            return d;
        }

        void drone() {
            machine();   // clears the floor
            CargoDroneEntity d = loaded(at);
            d.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            r.check("drone: unloading drops nothing and keeps the cargo", loose(fin) == 0 && d.cargo.size() == 1, loose(fin) + " loose");
            d = loaded(at);
            d.kill();
            d.discard();
            r.check("drone shot down: the cargo is there once", loose(fin) == 5 && d.cargo.isEmpty(), loose(fin) + " of 5");
            r.check("drone shot down: the cargo cannot time out or burn", hard(fin));
            sweep();
            loaded(null).discard();
            r.check("drone without its pad: the cargo is there once", loose(fin) == 5 && hard(fin), loose(fin) + " of 5");
            sweep();
            rules();
        }

        // ---- 5: whose robot, what it costs, where to stand ----
        void rules() {
            AutomatonEntity e = Automation.SHOP_ROBOT.get().create(lv);
            e.moveTo(at.getX() + .5, at.getY(), at.getZ() + 3.5, 0, 0);
            e.owner = UUID.randomUUID();
            float health = e.getHealth();
            e.hurt(lv.damageSources().explosion(null, null), 100);
            e.hurt(lv.damageSources().inFire(), 100);
            r.check("protection: nobody but the owner damages a robot", e.getHealth() == health, health + " before, " + e.getHealth() + " after");
            r.check("protection: settings and battery stay on the item", !ItemStack.isSameItemSameComponents(e.asItem(), new ItemStack(e.dropItem())));

            long day = net.indcomplex.economy.Bank.day(r.server);
            int sellers = 0;
            boolean fixed = true;
            for (String sup : net.indcomplex.economy.Catalog.suppliers())
                for (int qty : new int[]{1, 64}) {
                    long cart = net.indcomplex.economy.Catalog.unit(sup, "indcomplex:agv_robot", day, qty), shop = net.indcomplex.economy.Catalog.unit(sup, "indcomplex:shop_robot", day, qty);
                    if (cart > 0 || shop > 0) sellers++;
                    fixed &= (cart == 0 || cart == 19000) && (shop == 0 || shop == 50000);
                }
            r.check("prices: cart 19,000 and shop robot 50,000 in every shop and quantity", fixed && sellers > 0);
            r.check("prices: the base that pays contracts is unchanged", net.indcomplex.economy.Prices.base("indcomplex:agv_robot") == 4500 && net.indcomplex.economy.Prices.base("indcomplex:shop_robot") == 6000);
            String bad = "";
            for (String id : net.indcomplex.core.Shops.SELLERS.keySet()) {
                var c = net.indcomplex.core.Companies.get(id);
                if (c == null) continue;
                String t = net.indcomplex.orders.Where.seller(c);
                if (t.length() > 60 || t.matches(".*\\.\\s+\\p{Lu}.*")) bad = t;
            }
            r.check("seller names on a blocked order are names, not descriptions", bad.isEmpty(), bad);

            lv.setBlock(at, Machines.PRODUCTION.get(MachineType.HMC).get().defaultBlockState(), 3);
            floor(Blocks.STONE_BRICKS);
            var cells = Walker.footprint(lv, at);
            var stands = Walker.stands(lv, at);
            int minX = cells.stream().mapToInt(BlockPos::getX).min().orElse(0), maxX = cells.stream().mapToInt(BlockPos::getX).max().orElse(0);
            int minZ = cells.stream().mapToInt(BlockPos::getZ).min().orElse(0), maxZ = cells.stream().mapToInt(BlockPos::getZ).max().orElse(0);
            boolean around = stands.stream().anyMatch(q -> q.getX() < minX) && stands.stream().anyMatch(q -> q.getX() > maxX)
                    && stands.stream().anyMatch(q -> q.getZ() < minZ) && stands.stream().anyMatch(q -> q.getZ() > maxZ);
            r.check("walking: a 5 by 3 machine can be worked from all four sides", around && stands.size() == 2 * (maxX - minX + 1 + maxZ - minZ + 1), stands.size() + " places");
            lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
            net.indcomplex.orders.RuleCheck.oldChests(r, lv, at.offset(0, 0, 12));
            playersRun();
            haul();
        }

        /** A player's own run: a robot that had this machine's task goes away and must not cut it short. */
        void playersRun() {
            ProductionMachineBlockEntity pm = machine();
            inWork(pm, 1, 40, 0f, 5);
            pm.startedByPlayer();
            AutomatonEntity e = Automation.SHOP_ROBOT.get().create(lv);
            e.moveTo(at.getX() + 3.5, at.getY(), at.getZ() + .5, 0, 0);
            CompoundTag t = e.saveWithoutId(new CompoundTag()), o = new CompoundTag();
            o.putString("key", "check"); o.putInt("order", -1); o.putString("job", job.id()); o.putLong("pos", at.asLong()); o.putInt("base", pm.partsMade); o.putBoolean("started", true);
            t.put("orderJob", o);
            e.load(t);
            e.owner = UUID.randomUUID();
            e.kill();
            r.check("player's run: a robot going away leaves all 5 cycles", pm.running() && saved(pm).getInt("cyclesLeft") == 5, "running " + pm.running() + ", cycles left " + saved(pm).getInt("cyclesLeft"));
            lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
            sweep();
        }

        void floor(net.minecraft.world.level.block.Block b) {
            for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) lv.setBlock(at.offset(x, -1, z), b.defaultBlockState(), 3);
        }

        Container chest(BlockPos p) { return (Container) lv.getBlockEntity(p); }
        static int count(Container c, Item i) {
            int n = 0;
            for (int s = 0; s < c.getContainerSize(); s++) if (c.getItem(s).is(i)) n += c.getItem(s).getCount();
            return n;
        }

        // ---- 6: a robot really walks: round a wall, through doors, and says so when it cannot (RobotWalkCheck)
        void haul() { RobotWalkCheck.run(r, lv, at, this::end); }
    }
}
