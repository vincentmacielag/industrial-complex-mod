/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq.my;

import com.mojang.authlib.GameProfile;
import net.indcomplex.chips.Chips;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.manage.AwayChunks;
import net.indcomplex.manage.ManageData;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/**
 * "/indc check fabline": the hired crew makes 64 logic chips from raw supplies on a whole line in empty air far from spawn, through a
 * restart of the crew, a power cut and a broken machine, with every item counted; then the Manager's part in time away.
 */
final class FabLineCheck {
    private final Checks.Report r;
    private final ServerLevel ow;
    private final BlockPos o, supply, crate;
    private final ServerPlayer p;
    private final Claim c, c2;
    private final Map<BlockPos, MachineType> machines = new LinkedHashMap<>();
    private final Map<Item, Integer> raw = new LinkedHashMap<>();
    private long had;
    private int faults;
    private Order order;
    private boolean power;

    private static final int RX = 34, RZ = 20;

    private FabLineCheck(Checks.Report r, ServerLevel ow) {
        this.r = r; this.ow = ow;
        BlockPos s = ow.getSharedSpawnPos();
        o = new BlockPos(s.getX() + 3000, 200, s.getZ() + 3000);   // away from spawn: town power would keep the line alive through the cut
        supply = o.offset(-3, 0, 0); crate = o.offset(3, 0, 0);
        p = FakePlayerFactory.get(ow, new GameProfile(UUID.nameUUIDFromBytes("fabline".getBytes()), "fabline"));
        c = new Claim(Claim.Kind.DEED, PropertyData.get(ow).nextDeed++);
        c2 = new Claim(Claim.Kind.DEED, PropertyData.get(ow).nextDeed++);
    }

    static void start(Checks.Report r) {
        if (!Floor.on() || !net.indcomplex.core.Lanes.on("robots") || !net.indcomplex.core.Lanes.on("chips")) { r.check("switched off on this server, not run", true); r.done(); return; }
        FabLineCheck f = new FabLineCheck(r, r.server.overworld());
        r.limit(44_000);
        f.chunks(true);
        f.step(100, f::build);
    }

    private void chunks(boolean on) {
        for (int x = (o.getX() - RX) >> 4; x <= (o.getX() + RX) >> 4; x++)
            for (int z = (o.getZ() - RZ) >> 4; z <= (o.getZ() + RZ) >> 4; z++) ow.setChunkForced(x, z, on);
    }

    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> {
            try { next.run(); }
            catch (RuntimeException ex) { end(); throw ex; }
        });
    }

    private void build() {
        if (!r.check("line: the air over spawn is empty", BlockPos.betweenClosedStream(o.offset(-RX, -1, -RZ), o.offset(RX, 7, RZ)).allMatch(ow::isEmptyBlock))) { chunks(false); r.done(); return; }
        power = Chips.powerForCheck(true);
        had = Bank.balance(p);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RX, -1, -RZ), o.offset(RX, -1, RZ))) ow.setBlock(b, Blocks.STONE_BRICKS.defaultBlockState(), 2);
        c.x0 = o.getX() - RX; c.z0 = o.getZ() - RZ; c.x1 = o.getX() + RX; c.z1 = o.getZ() + RZ;
        c.owner = p.getUUID(); c.ownerName = "fabline";
        // two claims side by side, the machines over both: one crew has to run them all
        c2.x0 = o.getX() + 1; c2.z0 = c.z0; c2.x1 = c.x1; c2.z1 = c.z1; c2.owner = c.owner; c2.ownerName = c.ownerName; c.x1 = o.getX();
        PropertyData.get(ow).deeds.add(0, c);
        PropertyData.get(ow).deeds.add(1, c2);
        MachineType[] types = {MachineType.HEAT_OVEN, MachineType.CNC_LATHE, MachineType.PRESS_BRAKE, MachineType.CRYSTAL_PULLER, MachineType.WAFER_SAW,
                MachineType.WAFER_LINE, MachineType.LITHOGRAPHY_CELL, MachineType.PROCESS_CLUSTER, MachineType.QUALITY_LAB, MachineType.ASSEMBLY_TEST_LINE};
        for (int i = 0; i < types.length; i++) {
            BlockPos at = o.offset(-24 + 12 * (i % 5), 0, i < 5 ? -10 : 10);
            machines.put(at, types[i]);
            place(at, types[i]);
        }
        ow.setBlock(supply, Blocks.CHEST.defaultBlockState(), 3);
        ow.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (ow.getBlockEntity(crate) instanceof ShipCrateBE sc) sc.owner = p.getUUID();
        // the raw supplies of 64 logic chips, from the recipes themselves: what no job here makes is bought
        Map<String, Integer> runs = new LinkedHashMap<>();
        for (String id : List.of("quartz_crucible", "silicon_ingot", "sawn_wafer", "silicon_wafer", "logic_mask_set", "logic_patterned_wafer",
                "logic_device_wafer", "sputter_target", "logic_wafer", "logic_die_tray")) runs.put(id, 1);
        runs.put("polysilicon_rod", 2); runs.put("lead_frame", 4); runs.put("logic_chip", 4);
        Set<Item> made = new HashSet<>();
        for (String id : runs.keySet()) made.add(Jobs.get(id).output().get());
        for (var e : runs.entrySet()) for (Job.Input in : Jobs.get(e.getKey()).inputs()) {
            Item item = in.ingredient().getItems()[0].getItem();
            if (!made.contains(item)) raw.merge(item, in.count() * e.getValue(), Integer::sum);
        }
        Container chest = (Container) ow.getBlockEntity(supply);
        int slot = 0;
        for (var e : raw.entrySet())
            for (int left = e.getValue(); left > 0; left -= e.getKey().getDefaultMaxStackSize())
                chest.setItem(slot++, new ItemStack(e.getKey(), Math.min(left, e.getKey().getDefaultMaxStackSize())));
        chest.setItem(slot++, new ItemStack(Machines.CARBIDE_INSERT.get(), 4));
        EconData.get(r.server).rep.put(p.getUUID(), 100000);
        Bank.deposit(p, 10_000, "check");
        step(20, this::hire);
    }

    private void place(BlockPos at, MachineType t) {
        DevCommands.place(ow, at, Direction.SOUTH, t);
        if (ow.getBlockEntity(at) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
    }

    private Places.Place here() { return Places.find(p, "c:DEED:" + c.id); }

    private void hire() {
        CompoundTag all = new CompoundTag();
        all.putLong("shown", FabRole.Plant.CHIP.roles().stream().mapToLong(x -> x.wage).sum());
        if (!r.check("line: the crew is hired", Places.press(p, here(), "floor:all", all).ok() && Floor.crew(p, here()).size() == 5)) { end(); return; }
        step(20, () -> {
            CompoundTag make = new CompoundTag();
            make.putString("item", "indcomplex:logic_chip");
            make.putInt("qty", 64);
            boolean ok = Places.press(p, here(), "floor:make", make).ok();
            order = OrderManager.get(r.server).orders(p.getUUID()).stream().filter(x -> !x.state.over()).findFirst().orElse(null);
            if (!r.check("line: 64 logic chips are ordered from the page", ok && order != null)) { end(); return; }
            away();
            // the line takes some 20 minutes of game time: run the ticks as fast as they go (every tick is still played), end() stops it
            r.server.tickRateManager().requestGameToSprint(1_500_000);
            step(5, () -> watch(0));
        });
    }

    private void away() {
        ManageData d = ManageData.get(r.server);
        String account = net.indcomplex.manage.Away.of(p.getUUID(), "");
        Long crateHad = d.crates.get(account);
        d.crates.put(account, crate.asLong());
        ChunkPos at = new ChunkPos(crate);
        r.check("away: without a manager nothing of the fab is kept loaded", !AwayChunks.planForCheck(r.server).contains(at));
        ManageData.Account a = d.of(account);
        ManageData.Hire h = new ManageData.Hire();
        h.id = d.nextId++; h.role = StaffRole.MANAGER.name(); h.name = "Check"; h.lastDay = net.indcomplex.core.Days.of(ow);
        a.staff.add(h);
        a.auto = false;
        Set<ChunkPos> held = AwayChunks.planForCheck(r.server);
        long in = machines.keySet().stream().filter(b -> held.contains(new ChunkPos(b))).count();
        r.check("away: with a manager the crate and " + in + " of " + machines.size() + " machines are kept loaded", held.contains(at) && in > 0, held.size() + " chunks");
        d.accounts.remove(account);
        if (crateHad == null) d.crates.remove(account); else d.crates.put(account, crateHad);
        d.setDirty();
    }

    private AABB box() { return new AABB(o).inflate(RX + 2, 12, RZ + 2); }

    private List<IndustrialNpc> people() { return ow.getEntitiesOfClass(IndustrialNpc.class, box(), Entity::isAlive); }

    private int count(Item i) {
        int n = ow.getEntitiesOfClass(ItemEntity.class, box(), e -> e.isAlive() && e.getItem().is(i)).stream().mapToInt(e -> e.getItem().getCount()).sum();
        for (BlockPos b : new BlockPos[]{supply, crate})
            if (ow.getBlockEntity(b) instanceof Container k) for (int s = 0; s < k.getContainerSize(); s++) if (k.getItem(s).is(i)) n += k.getItem(s).getCount();
        for (BlockPos b : machines.keySet()) {
            if (!(ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m)) continue;
            for (int s = 0; s < m.inv.getSlots(); s++) if (m.inv.getStackInSlot(s).is(i)) n += m.inv.getStackInSlot(s).getCount();
            for (ItemStack s : m.waitingParts()) if (s.is(i)) n += s.getCount();
            if (m.inspecting().is(i)) n += m.inspecting().getCount();
        }
        for (IndustrialNpc w : people()) if (w.getMainHandItem().is(i)) n += w.getMainHandItem().getCount();
        return n;
    }

    private BlockPos running(MachineType t) {
        for (var e : machines.entrySet())
            if (e.getValue() == t && ow.getBlockEntity(e.getKey()) instanceof ProductionMachineBlockEntity m && m.status() == ProductionMachineBlockEntity.Status.WORKING && m.progressTicks() > 0) return e.getKey();
        return null;
    }

    private String where() {
        StringBuilder b = new StringBuilder("order " + order.state + ": " + order.note + " | chips " + count(chip()) + " | left:");
        for (Item i : raw.keySet()) { int n = count(i); if (n != 0) b.append(' ').append(n).append(' ').append(i); }
        for (IndustrialNpc n : people()) b.append(" | ").append(n.role()).append(": ").append(net.indcomplex.chips.FabCrew.status(n));
        return b.toString();
    }

    private Item chip() { return Jobs.get("logic_chip").output().get(); }

    private void watch(int ticks) {
        if (order.state.over() && count(chip()) >= 64) { net.indcomplex.IndComplex.LOG.info("fabline: order finished after {} game ticks", ticks); finish(); return; }
        if (ticks >= 40000) { r.check("line: the crew finishes the order", false, where()); finish(); return; }
        if ((faults & 1) == 0 && running(MachineType.CRYSTAL_PULLER) != null) { faults |= 1; restart(ticks); return; }
        if ((faults & 2) == 0 && running(MachineType.LITHOGRAPHY_CELL) != null) { faults |= 2; cut(ticks); return; }
        if ((faults & 4) == 0 && running(MachineType.PROCESS_CLUSTER) != null) { faults |= 4; broke(ticks); return; }
        if (ticks % 1000 == 0) net.indcomplex.IndComplex.LOG.info("fabline at {} ticks, {}", ticks, where());
        step(5, () -> watch(ticks + 5));
    }

    /** As over a server restart: the five are saved, unloaded and read back. */
    private void restart(int ticks) {
        List<CompoundTag> saved = new ArrayList<>();
        for (IndustrialNpc n : people()) {
            CompoundTag t = new CompoundTag();
            n.saveWithoutId(t);
            t.putLong("LastPay", t.getLong("LastPay") - 10);
            saved.add(t);
            n.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        }
        step(10, () -> {
            for (CompoundTag t : saved) {
                IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(ow);
                n.load(t);
                ow.addFreshEntity(n);
            }
            step(50, () -> {
                List<IndustrialNpc> back = people();
                r.check("line: the crew is back after a restart", back.size() == 5 && Floor.crew(p, here()).size() == 5, back.size());
                r.check("line: ten days out of the world cost one day's wage, not ten", back.stream().allMatch(n -> {
                    CompoundTag t = new CompoundTag(); n.saveWithoutId(t); return t.getInt("Owed") <= 1; }));
                watch(ticks + 60);
            });
        });
    }

    private void cut(int ticks) {
        Chips.powerForCheck(false);
        List<Runnable> back = new ArrayList<>();
        for (BlockPos b : machines.keySet()) back.add(0, net.indcomplex.power.TownPower.cutForCheck(ow, b));   // restored in reverse
        step(200, () -> {
            r.check("line: without power nothing is made and the order says why", !order.state.over() && count(chip()) == 0
                    && (order.note + where()).toLowerCase(Locale.ROOT).contains("power"), where());
            back.forEach(Runnable::run);
            Chips.powerForCheck(true);
            watch(ticks + 200);
        });
    }

    private void broke(int ticks) {
        BlockPos at = running(MachineType.PROCESS_CLUSTER);
        ow.destroyBlock(at, false);
        step(200, () -> {
            r.check("line: a broken machine stops the order, which says why", !order.state.over() && !order.note.isEmpty(), where());
            Container chest = (Container) ow.getBlockEntity(supply);
            for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, box(), Entity::isAlive)) {
                ItemStack rest = e.getItem().copy();
                for (int i = 0; i < chest.getContainerSize() && !rest.isEmpty(); i++)
                    if (chest.getItem(i).isEmpty()) { chest.setItem(i, rest); rest = ItemStack.EMPTY; }
                if (rest.isEmpty()) e.discard();
            }
            place(at, MachineType.PROCESS_CLUSTER);
            watch(ticks + 200);
        });
    }

    private void finish() {
        r.check("line: restart, power cut and broken machine all happened on the way", faults == 7, faults);
        StringBuilder left = new StringBuilder();
        boolean none = true;
        for (Item i : raw.keySet()) { int n = count(i); if (n != 0) { none = false; left.append(' ').append(n).append(' ').append(i); } }
        int chips = count(chip()), wafers = count(Jobs.get("silicon_wafer").output().get()), targets = count(Jobs.get("sputter_target").output().get());
        r.check("line: from raw supplies to 64 chips by the crew alone", order.state.over() && chips == 64, where());
        r.check("line: every item counted once (64 chips, 4 spare wafers, 1 spare target, no raw left)", chips == 64 && wafers == 4 && targets == 1 && none,
                "chips " + chips + ", wafers " + wafers + ", targets " + targets + ", left:" + left);
        end();
    }

    private void end() {
        r.server.tickRateManager().stopSprinting();
        if (order != null && !order.state.over()) OrderManager.get(r.server).cancel(order.id);
        for (IndustrialNpc n : people()) n.discard();
        for (BlockPos b : new BlockPos[]{supply, crate}) if (ow.getBlockEntity(b) instanceof Container k) k.clearContent();
        ShopRegistry reg = ShopRegistry.get(r.server);
        for (BlockPos b : machines.keySet()) if (ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m) for (int s = 0; s < m.inv.getSlots(); s++) m.inv.setStackInSlot(s, ItemStack.EMPTY);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RX, 0, -RZ), o.offset(RX, 7, RZ))) if (!ow.isEmptyBlock(b)) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RX, -1, -RZ), o.offset(RX, -1, RZ))) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, box(), Entity::isAlive)) e.discard();
        for (BlockPos b : machines.keySet()) reg.recs.remove(ow.dimension().location() + "|" + b.asLong());
        reg.setDirty();
        if (PropertyData.get(ow).deeds.remove(c) | PropertyData.get(ow).deeds.remove(c2)) PropertyData.get(ow).setDirty();
        long now = Bank.balance(p);
        if (now > had) Bank.charge(p, now - had, "check"); else if (now < had) Bank.deposit(p, had - now, "check");
        Chips.powerForCheck(power);
        chunks(false);
        r.done();
    }
}
