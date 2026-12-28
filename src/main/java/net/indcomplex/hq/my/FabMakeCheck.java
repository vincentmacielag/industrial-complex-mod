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
import net.indcomplex.chips.ChipJobs;
import net.indcomplex.chips.Chips;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.chips.FabSite;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.turnkey.Placed;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/**
 * "/indc check fabmake": a standing Chip Fab building with its machines in their places, the Quality Lab bought on its page, the hired crew, and only plain material in the chests
 * (what the orders themselves say is missing): 32 power, 64 logic, 48 memory, 16 processor and 8 AI chips from start to end.
 */
public final class FabMakeCheck {
    private static final int RX = 30, RZ = 20;
    private static final String[] CHIPS = {"power_chip", "logic_chip", "memory_chip", "processor_chip", "ai_chip"};

    private final Checks.Report r;
    private final ServerLevel ow;
    private final BlockPos o, crate;
    private final List<BlockPos> chests = new ArrayList<>();
    private final ServerPlayer p;
    private final Claim c;
    private final Map<BlockPos, MachineType> machines = new LinkedHashMap<>();
    private final Map<String, Integer> qty = new LinkedHashMap<>();
    private final Map<Item, Integer> given = new LinkedHashMap<>();
    private final Set<String> ran = new TreeSet<>();
    private final List<Order> orders = new ArrayList<>();
    private boolean power, lots;
    private long had;
    private BlockPos lab;
    private static final int SITE = 990_143;

    private FabMakeCheck(Checks.Report r, ServerLevel ow) {
        this.r = r; this.ow = ow;
        BlockPos s = ow.getSharedSpawnPos();
        o = new BlockPos(s.getX() + 3000, 200, s.getZ() - 3000);
        crate = o.offset(3, 0, 0);
        p = FakePlayerFactory.get(ow, new GameProfile(UUID.nameUUIDFromBytes("fabmake".getBytes()), "fabmake"));
        c = new Claim(Claim.Kind.DEED, PropertyData.get(ow).nextDeed++);
    }

    public static void start(Checks.Report r) {
        if (!Floor.on() || !FabSite.on() || !net.indcomplex.core.Lanes.on("robots")) { r.check("switched off on this server, not run", true); r.done(); return; }
        FabMakeCheck f = new FabMakeCheck(r, r.server.overworld());
        r.limit(260_000);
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
        if (!r.check("the air is empty", BlockPos.betweenClosedStream(o.offset(-RX, -1, -RZ), o.offset(RX, 7, RZ)).allMatch(ow::isEmptyBlock))) { chunks(false); r.done(); return; }
        power = Chips.powerForCheck(true);
        lots = net.indcomplex.aero.AeroGate.bypass;
        net.indcomplex.aero.AeroGate.bypass = true;   // the lot size rule is not what is tested here
        had = Bank.balance(p);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RX, -1, -RZ), o.offset(RX, -1, RZ))) ow.setBlock(b, Blocks.STONE_BRICKS.defaultBlockState(), 2);
        c.x0 = o.getX() - RX; c.z0 = o.getZ() - RZ; c.x1 = o.getX() + RX; c.z1 = o.getZ() + RZ;
        c.owner = p.getUUID(); c.ownerName = "fabmake";
        PropertyData.get(ow).deeds.add(0, c);
        // a standing Chip Fab as an older save has it: every machine it was sold with is in its place, and no lab
        ConstructData.Site fab = new ConstructData.Site();
        fab.id = SITE; fab.owner = p.getUUID(); fab.what = "chip_fab_shell"; fab.cx = o.getX(); fab.cz = o.getZ(); fab.floorY = o.getY() - 1; fab.done = true;
        ConstructData.get(ow).sites.put(SITE, fab);
        for (Placed at : Spots.placed(fab)) {
            if (!at.spot().needed() || at.spot().generator()) continue;
            MachineType t = Arrays.stream(MachineType.values()).filter(m -> at.spot().item().equals("indcomplex:" + m.id)).findFirst().orElse(null);
            if (t == null) continue;
            int x = 0, z = 0;
            for (BlockPos q : Multiblock.cells(BlockPos.ZERO, at.facing(), t)) { x = Math.min(x, q.getX()); z = Math.min(z, q.getZ()); }
            BlockPos origin = at.min().offset(-x, 0, -z);
            machines.put(origin, t);
            if (t == MachineType.QUALITY_LAB) { lab = origin; continue; }
            DevCommands.place(ow, origin, at.facing(), t);
            if (ow.getBlockEntity(origin) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
        }
        for (int k = 0; k < 8; k++) {
            BlockPos at = o.offset(-3 - 2 * k, 0, 0);
            chests.add(at);
            ow.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        }
        ow.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (ow.getBlockEntity(crate) instanceof ShipCrateBE sc) sc.owner = p.getUUID();
        EconData.get(r.server).rep.put(p.getUUID(), 100000);
        Bank.deposit(p, 500_000, "check");
        if (!r.check("the building has a place for the lab, on the floor", lab != null && lab.getY() == o.getY(), lab)) { end(); return; }
        step(20, this::buyLab);
    }

    /** The owner of an older fab buys the lab on the place's own page; the building's crew puts it in. */
    private void buyLab() {
        CompoundTag one = null;
        for (var t : Places.state(p, here(), "MACHINES", "", true).getList("rows", net.minecraft.nbt.Tag.TAG_COMPOUND)) for (var a : net.indcomplex.hq.Row.fromTag((CompoundTag) t).actions())
            if (a.id().equals("one") && a.args().getString("spot").equals("lab")) one = a.args();
        if (!r.check("the page of a standing fab sells the missing lab", one != null)) { end(); return; }
        long before = Bank.balance(p);
        var said = Places.press(p, here(), "one", one);
        if (!r.check("the lab is bought at the price shown", said.ok() && before - Bank.balance(p) == one.getLong("shown"), said + ", paid " + (before - Bank.balance(p)) + " of " + one.getLong("shown"))) { end(); return; }
        step(100, () -> {
            boolean in = ow.getBlockEntity(lab) instanceof ProductionMachineBlockEntity be && be.isLab();
            if (!r.check("the lab stands in its place", in, ow.getBlockState(lab))) { end(); return; }
            hire();
        });
    }

    private Places.Place here() { return Places.find(p, "c:DEED:" + c.id); }

    private void hire() {
        CompoundTag all = new CompoundTag();
        all.putString("plant", FabRole.Plant.CHIP.name());
        all.putLong("shown", FabRole.Plant.CHIP.roles().stream().mapToLong(x -> x.wage).sum());
        var said = Places.press(p, here(), "floor:all", all);
        if (!r.check("the crew is hired", said.ok(), said)) { end(); return; }
        step(20, () -> {
            for (String chip : CHIPS) {
                int n = Jobs.get(chip).outCount() * FabRole.Plant.CHIP.batch;
                qty.put(chip, n);
                CompoundTag make = new CompoundTag();
                make.putString("plant", FabRole.Plant.CHIP.name());
                make.putString("item", "indcomplex:" + chip);
                make.putInt("qty", n);
                var ok = Places.press(p, here(), "floor:make", make);
                r.check("ordered from the page: " + n + " " + chip, ok.ok(), ok);
            }
            orders.addAll(OrderManager.get(r.server).orders(p.getUUID()).stream().filter(x -> !x.state.over()).toList());
            if (!r.check("five orders are open", orders.size() == CHIPS.length, orders.size())) { end(); return; }
            step(40, () -> {
                if (!supply(true)) { end(); return; }
                r.server.tickRateManager().requestGameToSprint(3_000_000);
                watch(0);
            });
        });
    }

    /** As a player would: what the orders say is missing goes into the chests. It has to be plain material, all of it for sale. */
    private boolean supply(boolean first) {
        var sh = OrderManager.get(r.server).shortage(p.getUUID(), Map.of(), i -> false);
        if (sh == null) return !first || r.check("the orders say what is missing", false);
        Map<Item, Integer> lack = new LinkedHashMap<>();
        List<String> blocked = new ArrayList<>();
        for (var l : sh.orders()) { l.missing().forEach((i, n) -> lack.merge(i, n, Integer::sum)); blocked.addAll(l.blockers()); }
        if (first) {
            net.indcomplex.IndComplex.LOG.info("fabmake missing {}", lack);
            r.check("no machine is missing for any of the five", blocked.isEmpty(), blocked);
        }
        List<Item> odd = lack.keySet().stream().filter(i -> ChipJobs.ITEMS.containsKey(net.indcomplex.economy.Prices.path(net.indcomplex.economy.Prices.idOf(i)))
                || Jobs.producing(i).isPresent() || !FabSite.raw(i, Bank.day(r.server))).toList();
        if ((first || !odd.isEmpty()) && !r.check("only plain material that is for sale is missing", odd.isEmpty() && !(first && lack.isEmpty()), odd)) return false;
        for (var e : lack.entrySet()) {
            int left = e.getValue(), max = e.getKey().getDefaultMaxStackSize();
            for (BlockPos at : chests) {
                Container k = (Container) ow.getBlockEntity(at);
                for (int s = 0; s < k.getContainerSize() && left > 0; s++) if (k.getItem(s).isEmpty()) { int n = Math.min(left, max); k.setItem(s, new ItemStack(e.getKey(), n)); left -= n; }
            }
            given.merge(e.getKey(), e.getValue() - left, Integer::sum);
        }
        return true;
    }

    private AABB box() { return new AABB(o).inflate(RX + 2, 12, RZ + 2); }
    private List<IndustrialNpc> people() { return ow.getEntitiesOfClass(IndustrialNpc.class, box(), Entity::isAlive); }

    private int inCrate(String chip) {
        int n = 0;
        if (ow.getBlockEntity(crate) instanceof Container k) for (int s = 0; s < k.getContainerSize(); s++)
            if (k.getItem(s).is(Jobs.get(chip).output().get())) n += k.getItem(s).getCount();
        return n;
    }

    private String where() {
        StringBuilder b = new StringBuilder();
        for (Order x : orders) b.append(" | ").append(x.item.substring(11)).append(' ').append(x.state).append(": ").append(x.note);
        for (IndustrialNpc n : people()) b.append(" | ").append(n.role()).append(": ").append(FabCrew.status(n));
        return b.toString();
    }

    private void watch(int ticks) {
        for (BlockPos b : machines.keySet())
            if (ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m && m.inProcess() && Jobs.SITE.contains(m.jobId())) ran.add(m.jobId());
        if (orders.stream().allMatch(x -> x.state.over())) { net.indcomplex.IndComplex.LOG.info("fabmake: all five finished after {} game ticks", ticks); finish(); return; }
        if (ticks >= 240_000) { r.check("the crew finishes the five orders", false, where()); finish(); return; }
        if (ticks % 5000 == 0) net.indcomplex.IndComplex.LOG.info("fabmake at {} ticks{}", ticks, where());
        if (ticks % 1000 == 0 && ticks > 0 && !supply(false)) { end(); return; }
        step(10, () -> watch(ticks + 10));
    }

    private void finish() {
        for (var e : qty.entrySet()) r.check("only plain material in, " + e.getValue() + " " + e.getKey() + " in the crate", inCrate(e.getKey()) == e.getValue(), inCrate(e.getKey()));
        for (String s : ChipJobs.SUPPLIES) {
            if (s.endsWith(":tin_cartridge")) continue;   // only the EUV Scanner takes it
            r.check("the crew made it on site: " + s, ran.stream().map(Jobs::get).anyMatch(j -> net.indcomplex.economy.Prices.idOf(j.output().get()).equals(s)), ran);
        }
        net.indcomplex.IndComplex.LOG.info("fabmake used {} jobs {}", given, ran);
        end();
    }

    private void end() {
        r.server.tickRateManager().stopSprinting();
        for (Order x : orders) if (!x.state.over()) OrderManager.get(r.server).cancel(x.id);
        for (IndustrialNpc n : people()) { FabCrew.forget(n); n.discard(); }
        for (BlockPos b : chests) if (ow.getBlockEntity(b) instanceof Container k) k.clearContent();
        if (ow.getBlockEntity(crate) instanceof Container k) k.clearContent();
        ShopRegistry reg = ShopRegistry.get(r.server);
        for (BlockPos b : machines.keySet()) if (ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m) for (int s = 0; s < m.inv.getSlots(); s++) m.inv.setStackInSlot(s, ItemStack.EMPTY);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RX, 0, -RZ), o.offset(RX, 7, RZ))) if (!ow.isEmptyBlock(b)) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RX, -1, -RZ), o.offset(RX, -1, RZ))) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, box(), Entity::isAlive)) e.discard();
        for (BlockPos b : machines.keySet()) reg.recs.remove(ow.dimension().location() + "|" + b.asLong());
        reg.setDirty();
        ConstructData.get(ow).sites.remove(SITE);
        var paid = net.indcomplex.turnkey.install.InstallData.get(r.server);
        if (paid.lines.values().removeIf(l -> l.site == SITE)) paid.setDirty();
        if (PropertyData.get(ow).deeds.remove(c)) PropertyData.get(ow).setDirty();
        long now = Bank.balance(p);
        if (now > had) Bank.charge(p, now - had, "check"); else if (now < had) Bank.deposit(p, had - now, "check");
        Chips.powerForCheck(power);
        net.indcomplex.aero.AeroGate.bypass = lots;
        chunks(false);
        r.done();
    }
}
