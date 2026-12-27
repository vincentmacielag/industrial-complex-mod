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
import net.indcomplex.chips.Chips;
import net.indcomplex.core.Checks;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Part of "/indc check robots": a die tray order from wafers nobody has inspected, once by a shop robot and once by machinists,
 * with the lab saved and loaded in the middle of the inspection, and a lab broken in the middle of one. Every item counted.
 */
public final class ChipOrderCheck {
    private final Checks.Report r;
    private final ServerLevel lv;
    private final BlockPos lab, pack, supply, crate, mid;
    private final AABB box;
    private final Runnable then;
    private final UUID owner = UUID.randomUUID();
    private final List<Entity> crew = new ArrayList<>();
    private final Claim claim = new Claim(Claim.Kind.DEED, -78);
    private boolean power;
    private Item wafer, water, tray;
    private Order order;
    private boolean reloaded, broke;
    private int mode;   // 0 robot, 1 machinists, 2 robot with the lab broken under it, 3 machinists with inspected wafers in the chest

    private ChipOrderCheck(Checks.Report r, ServerLevel lv, BlockPos at, Runnable then) {
        this.r = r; this.lv = lv; this.then = then;
        mid = at;
        lab = at.offset(-7, 0, 0); pack = at.offset(7, 0, 0); supply = at.offset(0, 0, 5); crate = at.offset(0, 0, -5);
        box = new AABB(at.getX() - 14, at.getY() - 3, at.getZ() - 10, at.getX() + 14, at.getY() + 8, at.getZ() + 10);
    }

    /** {@code at}: free air high up, chunks forced by the caller; {@code then} runs when this is over. */
    public static void run(Checks.Report r, ServerLevel lv, BlockPos at, Runnable then) {
        ChipOrderCheck c = new ChipOrderCheck(r, lv, at, then);
        c.power = Chips.powerForCheck(true);
        c.broken();
    }

    private static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }

    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> {
            try { next.run(); }
            catch (RuntimeException ex) { clear(); Chips.powerForCheck(power); throw ex; }
        });
    }

    private ProductionMachineBlockEntity place(BlockPos p, MachineType t) {
        lv.setBlock(p, Machines.PRODUCTION.get(t).get().defaultBlockState(), 3);
        return (ProductionMachineBlockEntity) lv.getBlockEntity(p);
    }

    private ProductionMachineBlockEntity machine(BlockPos p) { return lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity m ? m : null; }

    private ItemStack raw(int n) {
        ItemStack s = new ItemStack(wafer, n);
        s.set(Machines.GRADE.get(), 0);
        return s;
    }

    private List<ItemEntity> loose() { return lv.getEntitiesOfClass(ItemEntity.class, box, Entity::isAlive); }

    private void clear() {
        crew.forEach(Entity::discard);
        crew.clear();
        for (BlockPos p : new BlockPos[]{supply, crate}) if (lv.getBlockEntity(p) instanceof Container c) c.clearContent();
        for (BlockPos p : new BlockPos[]{lab, pack, supply, crate}) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        for (int x = -13; x <= 13; x++) for (int z = -9; z <= 9; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.AIR.defaultBlockState(), 3);
        loose().forEach(Entity::discard);
        // dirty, or a world saved during the check keeps the test claim over the robot check's platform
        if (PropertyData.get(lv).deeds.remove(claim)) PropertyData.get(lv).setDirty();
    }

    // ---- a lab broken while it measures ----
    private void broken() {
        wafer = item("logic_wafer"); water = item("uhp_water"); tray = item("logic_die_tray");
        loose().forEach(Entity::discard);
        ProductionMachineBlockEntity m = place(lab, MachineType.QUALITY_LAB);
        m.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[0], raw(4));
        m.remoteRun("inspect:indcomplex:logic_wafer", -1);
        step(5, () -> {
            boolean measuring = m.inspecting().getCount() == 4;
            lv.setBlock(lab, Blocks.AIR.defaultBlockState(), 3);
            step(2, () -> {
                int n = loose().stream().filter(e -> e.getItem().is(wafer)).mapToInt(e -> e.getItem().getCount()).sum();
                r.check("chips: a lab broken mid-inspection gives every wafer back once", measuring && n == 4, "measuring " + measuring + ", " + n + " of 4 on the floor");
                loose().forEach(Entity::discard);
                order(0);
            });
        });
    }

    // ---- the order ----
    private int count(Item i) {
        int n = loose().stream().filter(e -> e.getItem().is(i)).mapToInt(e -> e.getItem().getCount()).sum();
        for (BlockPos p : new BlockPos[]{supply, crate})
            if (lv.getBlockEntity(p) instanceof Container c) for (int s = 0; s < c.getContainerSize(); s++) if (c.getItem(s).is(i)) n += c.getItem(s).getCount();
        for (BlockPos p : new BlockPos[]{lab, pack}) {
            ProductionMachineBlockEntity m = machine(p);
            if (m == null) continue;
            for (int s = 0; s < m.inv.getSlots(); s++) if (m.inv.getStackInSlot(s).is(i)) n += m.inv.getStackInSlot(s).getCount();
            for (ItemStack s : m.waitingParts()) if (s.is(i)) n += s.getCount();
            if (m.inspecting().is(i)) n += m.inspecting().getCount();
        }
        for (Entity e : crew) {
            if (e instanceof AutomatonEntity a) for (ItemStack s : a.carriedAll()) { if (s.is(i)) n += s.getCount(); }
            if (e instanceof IndustrialNpc w && w.getMainHandItem().is(i)) n += w.getMainHandItem().getCount();
        }
        return n;
    }

    private void order(int how) {
        mode = how;
        boolean byHand = how == 1 || how == 3 || how == 5;
        broke = false;
        clear();
        claim.x0 = mid.getX() - 13; claim.z0 = mid.getZ() - 9; claim.x1 = mid.getX() + 13; claim.z1 = mid.getZ() + 9;
        claim.owner = owner;
        PropertyData.get(lv).deeds.add(0, claim);
        for (int x = -13; x <= 13; x++) for (int z = -9; z <= 9; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        place(lab, MachineType.QUALITY_LAB);
        place(pack, MachineType.ASSEMBLY_TEST_LINE);
        lv.setBlock(supply, Blocks.CHEST.defaultBlockState(), 3);
        Container c = (Container) lv.getBlockEntity(supply);
        ItemStack w = raw(4);
        if (how == 3) w.set(Machines.INSPECTED.get(), true);
        c.setItem(0, w);
        c.setItem(1, new ItemStack(water, 2));
        lv.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (lv.getBlockEntity(crate) instanceof ShipCrateBE sc) sc.owner = owner;
        reloaded = false;
        if (how == 5) {
            worker("fab_test", mid.offset(-7, 0, 4), null);
            net.indcomplex.chips.FabCrew.site((IndustrialNpc) crew.get(crew.size() - 1), claim.x0, claim.z0, claim.x1, claim.z1);
            worker("fab_handler", mid.offset(0, 0, 2), null);
        } else if (byHand) {
            worker("machinist", mid.offset(-7, 0, 4), lab);
            worker("machinist", mid.offset(7, 0, 6), pack);
            worker("hauler", mid.offset(0, 0, 2), null);
        } else {
            AutomatonEntity a = Automation.SHOP_ROBOT.get().create(lv);
            a.moveTo(mid.getX() + .5, mid.getY(), mid.getZ() + 1.5, 0, 0);
            a.owner = owner;
            a.posA = supply; a.posB = supply;
            a.machines.add(lab); a.machines.add(pack);
            lv.addFreshEntity(a);
            a.setMode(AutomatonEntity.Mode.TEND);
            crew.add(a);
        }
        step(60, () -> {
            order = OrderManager.get(r.server).create(owner, Order.MANUAL, -1, "indcomplex:logic_die_tray", 4);
            if (!r.check(who(byHand) + "a die tray order is taken", order != null)) { finish(byHand); return; }
            watch(byHand, 0);
        });
    }

    private String who(boolean byHand) { return mode == 5 ? "chips, fab crew: " : mode == 3 ? "chips, machinists with inspected wafers in the chest: " : byHand ? "chips, machinists: " : mode == 2 ? "chips, robot after a broken lab: " : "chips, robot: "; }

    private void worker(String role, BlockPos p, BlockPos at) {
        IndustrialNpc n = (IndustrialNpc) BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "industrial_npc")).create(lv);
        n.moveTo(p.getX() + .5, p.getY(), p.getZ() + .5, 0, 0);
        CompoundTag t = n.saveWithoutId(new CompoundTag());
        t.putString("Role", role); t.putString("NpcName", role); t.putUUID("Owner", owner); t.putLong("Home", p.asLong()); t.putLong("LastPay", 0);
        if (at != null) t.putLong("Machine", at.asLong());
        n.load(t);
        n.setPersistenceRequired();
        lv.addFreshEntity(n);
        crew.add(n);
    }

    private void watch(boolean byHand, int ticks) {
        ProductionMachineBlockEntity m = machine(lab);
        if (!reloaded && m != null && !m.inspecting().isEmpty()) {   // as a save and a restart of the machine would have it
            int before = count(wafer);
            m.loadWithComponents(m.saveWithoutMetadata(lv.registryAccess()), lv.registryAccess());
            m.setChanged();
            reloaded = true;
            r.check(who(byHand) + "saved and loaded mid-inspection, the wafers are still counted once", count(wafer) == before && !m.inspecting().isEmpty(), before + " before, " + count(wafer) + " after");
        }
        if (mode == 2 && !broke && m != null && !m.inspecting().isEmpty()) {
            broke = true;
            breakLab(ticks);
            return;
        }
        boolean done = count(tray) >= 4 && order.state.over();
        if (!done && ticks < 3600) { step(5, () -> watch(byHand, ticks + 5)); return; }
        String where = "order " + order.state + ": " + order.note + " | trays " + count(tray) + ", wafers " + count(wafer) + ", water " + count(water)
                + " | lab " + (m == null ? "gone" : m.running() + "/" + m.partsMade) + ", pack " + (machine(pack) == null ? "gone" : machine(pack).running() + " " + machine(pack).jobId())
                + " | " + OrderManager.get(r.server).oldText(owner) + crewSay();
        r.check(who(byHand) + "the order is finished, four trays in the crate", done, where);
        r.check(who(byHand) + (mode == 3 ? "the lab was not needed again" : "the lab was caught at work once"), reloaded == (mode != 3), where);
        r.check(who(byHand) + "every item counted: 4 trays, no wafer or water left over", count(tray) == 4 && count(wafer) == 0 && count(water) == 0, where);
        finish(byHand);
    }

    /** What each worker says, for a failed line. */
    private String crewSay() {
        StringBuilder t = new StringBuilder();
        for (Entity e : crew) if (e instanceof IndustrialNpc n) t.append(" | ").append(n.role()).append(' ').append(n.blockPosition().subtract(mid).toShortString()).append(": ").append(n.order.status())
                .append(n.getMainHandItem().isEmpty() ? "" : " [holds " + n.getMainHandItem() + "]");
        return t.toString();
    }

    private void breakLab(int ticks) {
        lv.setBlock(lab, Blocks.AIR.defaultBlockState(), 3);
        step(2, () -> {
            r.check(who(false) + "broken mid-inspection, every wafer counted once", count(wafer) == 4, count(wafer) + " of 4");
            step(400, () -> {
                r.check(who(false) + "the order waits and says why", !order.state.over() && order.note.contains("Quality Lab") && count(wafer) == 4,
                        "order " + order.state + ": " + order.note + " | wafers " + count(wafer));
                // the lab goes back up and what fell out goes into the chest
                Container c = (Container) lv.getBlockEntity(supply);
                for (ItemEntity e : loose()) {
                    ItemStack rest = e.getItem().copy();
                    for (int i = 0; i < c.getContainerSize() && !rest.isEmpty(); i++)
                        if (c.getItem(i).isEmpty()) { c.setItem(i, rest); rest = ItemStack.EMPTY; }
                    if (rest.isEmpty()) e.discard();
                }
                place(lab, MachineType.QUALITY_LAB);
                for (Entity e : crew) if (e instanceof AutomatonEntity a) { if (!a.machines.contains(lab)) a.machines.add(lab); a.setMode(AutomatonEntity.Mode.TEND); }
                watch(false, ticks);
            });
        });
    }

    /** A finished chip: one robot order on the assembly and test line, from a die tray and the rest of its recipe to the crate. */
    private void chip() {
        mode = 4;
        clear();
        claim.x0 = mid.getX() - 13; claim.z0 = mid.getZ() - 9; claim.x1 = mid.getX() + 13; claim.z1 = mid.getZ() + 9;
        claim.owner = owner;
        PropertyData.get(lv).deeds.add(0, claim);
        for (int x = -13; x <= 13; x++) for (int z = -9; z <= 9; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        place(pack, MachineType.ASSEMBLY_TEST_LINE);
        lv.setBlock(supply, Blocks.CHEST.defaultBlockState(), 3);
        lv.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (lv.getBlockEntity(crate) instanceof ShipCrateBE sc) sc.owner = owner;
        Item made = item("logic_chip");
        List<Job> jobs = Planner.jobsFor(made);
        if (!r.check("chips, finished chip: there is a job for it", !jobs.isEmpty())) { end(); return; }
        Job job = jobs.get(0);
        Container c = (Container) lv.getBlockEntity(supply);
        List<Item> parts = new ArrayList<>();
        for (Job.Input in : job.inputs()) {
            ItemStack s = in.ingredient().getItems()[0].copyWithCount(in.count());
            if (s.is(tray)) s.set(Machines.GRADE.get(), 0);
            c.setItem(parts.size(), s);
            parts.add(s.getItem());
        }
        AutomatonEntity a = Automation.SHOP_ROBOT.get().create(lv);
        a.moveTo(mid.getX() + .5, mid.getY(), mid.getZ() + 1.5, 0, 0);
        a.owner = owner;
        a.posA = supply; a.posB = supply;
        a.machines.add(pack);
        lv.addFreshEntity(a);
        a.setMode(AutomatonEntity.Mode.TEND);
        crew.add(a);
        step(60, () -> {
            order = OrderManager.get(r.server).create(owner, Order.MANUAL, -1, "indcomplex:logic_chip", job.outCount());
            if (!r.check("chips, finished chip: the order is taken", order != null)) { end(); return; }
            watchChip(made, job.outCount(), parts, 0);
        });
    }

    private void watchChip(Item made, int want, List<Item> parts, int ticks) {
        boolean done = count(made) >= want && order.state.over();
        if (!done && ticks < 3600) { step(5, () -> watchChip(made, want, parts, ticks + 5)); return; }
        StringBuilder left = new StringBuilder();
        boolean none = true;
        for (Item p : parts) { int n = count(p); if (n != 0) { none = false; left.append(' ').append(n).append(' ').append(BuiltInRegistries.ITEM.getKey(p).getPath()); } }
        String where = "order " + order.state + ": " + order.note + " | chips " + count(made) + " of " + want + " | left:" + left;
        r.check("chips, finished chip: the robot's order ends with the chips in the crate", done, where);
        r.check("chips, finished chip: every item counted once", count(made) == want && none, where);
        end();
    }

    private void end() {
        if (order != null && !order.state.over()) OrderManager.get(r.server).cancel(order.id);
        order = null;
        clear();
        Chips.powerForCheck(power);
        then.run();
    }

    private void finish(boolean byHand) {
        if (order != null && !order.state.over()) OrderManager.get(r.server).cancel(order.id);
        order = null;
        if (mode < 2) { int next = mode + 1; step(5, () -> order(next)); return; }
        if (mode == 2) { step(5, () -> order(3)); return; }
        if (mode == 3) { step(5, () -> order(5)); return; }
        if (mode == 5) { step(5, this::chip); return; }
        clear();
        Chips.powerForCheck(power);
        then.run();
    }
}
