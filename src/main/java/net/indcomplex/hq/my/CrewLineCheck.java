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
import net.indcomplex.chips.FabCrew;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/**
 * "/indc check crew_computer|crew_pharma|crew_jet|crew_rocket": the hired crew of that factory finishes one order from raw supplies
 * in empty air far from spawn, through a restart, with every item counted; also the roster while a man is not loaded.
 */
final class CrewLineCheck {
    private final Checks.Report r;
    private final ServerLevel ow;
    private final FabRole.Plant plant;
    private final String product, tag;
    private final BlockPos o, crate;
    private final ServerPlayer p;
    private final Claim c;
    private final Map<BlockPos, MachineType> machines = new LinkedHashMap<>();
    private final List<BlockPos> chests = new ArrayList<>();
    private final Map<Item, Integer> raw = new LinkedHashMap<>(), spare = new LinkedHashMap<>(), made = new LinkedHashMap<>();
    private final Set<MachineType> types = new LinkedHashSet<>();
    private long had;
    private int qty;
    private boolean restarted, power, lots;
    private Order order;
    private Claim far;
    private BlockPos other;
    private boolean main;

    private static final int R = 36;

    private CrewLineCheck(Checks.Report r, FabRole.Plant plant, String product) {
        this.r = r; this.ow = r.server.overworld(); this.plant = plant; this.product = product;
        tag = plant.name().toLowerCase(Locale.ROOT);
        BlockPos s = ow.getSharedSpawnPos();
        o = new BlockPos(s.getX() + 3000 + 300 * plant.ordinal(), 200, s.getZ() - 3000);
        crate = o.offset(4, 0, 0);
        p = FakePlayerFactory.get(ow, new GameProfile(UUID.nameUUIDFromBytes(("crew_" + tag).getBytes()), "crew_" + tag));
        c = new Claim(Claim.Kind.DEED, PropertyData.get(ow).nextDeed++);
    }

    static void start(Checks.Report r, FabRole.Plant plant, String product) {
        if (!Floor.on() || !net.indcomplex.core.Lanes.on("robots")) { r.check("switched off on this server, not run", true); r.done(); return; }
        CrewLineCheck f = new CrewLineCheck(r, plant, product);
        r.limit(700_000);
        f.chunks(true);
        f.step(100, f::build);
    }

    private void chunks(boolean on) {
        for (int x = (o.getX() - R) >> 4; x <= (o.getX() + R + 10) >> 4; x++)
            for (int z = (o.getZ() - R) >> 4; z <= (o.getZ() + R) >> 4; z++) ow.setChunkForced(x, z, on);
    }

    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> {
            try { next.run(); }
            catch (RuntimeException ex) { end(); throw ex; }
        });
    }

    /** A machine type the crew covers that runs this job, the smallest. */
    private MachineType machineFor(Job j) {
        MachineType best = null;
        for (MachineType t : MachineType.values())
            if (t.canRun(j) && net.indcomplex.machine.brand.Sizing.fits(t, j) && plant.roles().stream().anyMatch(x -> !x.porter && (x.owns(t) || x.helps(t.kind)))
                    && (best == null || t.w * t.d < best.w * best.d)) best = t;
        return best;
    }

    /** What n of this item takes: what no crew machine makes is bought (raw). */
    private void need(Item item, int n, Set<Item> above) {
        int from = Math.min(n, spare.getOrDefault(item, 0));
        if (from > 0) { spare.merge(item, -from, Integer::sum); n -= from; }
        if (n == 0) return;
        String path = BuiltInRegistries.ITEM.getKey(item).getPath();
        Set<String> chain = FabCrew.chain(plant);
        if (!path.endsWith("_ingot") && !above.contains(item))
            for (Job j : Jobs.all()) {
                if (j.output().get().asItem() != item || !chain.contains(j.id())) continue;
                MachineType t = machineFor(j);
                if (t == null) continue;
                int runs = (n + j.outCount() - 1) / j.outCount();
                types.add(t);
                made.put(item, 0);
                above.add(item);
                for (Job.Input in : j.inputs()) need(in.ingredient().getItems()[0].getItem(), in.count() * runs, above);
                above.remove(item);
                spare.merge(item, runs * j.outCount() - n, Integer::sum);
                return;
            }
        raw.merge(item, n, Integer::sum);
    }

    private Item product() { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", product)); }

    private void build() {
        if (!r.check(tag + ": the air over spawn is empty", BlockPos.betweenClosedStream(o.offset(-R, -1, -R), o.offset(R, 11, R)).allMatch(ow::isEmptyBlock))) { chunks(false); r.done(); return; }
        power = Chips.powerForCheck(true);
        lots = net.indcomplex.aero.AeroGate.bypass;
        net.indcomplex.aero.AeroGate.bypass = true;   // the lot size rule is not what is tested here
        had = Bank.balance(p);
        Job last = Jobs.producing(product()).orElse(null);
        if (!r.check(tag + ": " + product + " has a job", last != null)) { end(); return; }
        qty = last.outCount() * plant.batch;
        if (plant == FabRole.Plant.CHIP) {   // from quartz to chips; every chip role gets the smallest machine of its step, and the wafers need the lab
            made.put(product(), 0);
            for (FabRole role : plant.roles()) if (!role.porter)
                for (MachineType t : MachineType.values()) if (role.kinds.contains(t.kind) && types.stream().noneMatch(x -> x.kind == t.kind)) types.add(t);
            types.add(MachineType.QUALITY_LAB);
        } else {
            need(product(), qty, new HashSet<>());
            // every role needs a machine of its own to stand at
            for (FabRole role : plant.roles()) if (!role.porter && types.stream().noneMatch(role::owns))
                for (MachineType t : MachineType.values()) if (role.owns(t)) { types.add(t); break; }
        }
        r.check(tag + ": the plan fits the test floor", types.size() <= 24, types);
        net.indcomplex.IndComplex.LOG.info("crew {} plan: machines {} raw {} spare {}", tag, types, raw, spare);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-R, -1, -R), o.offset(R, -1, R))) ow.setBlock(b, Blocks.STONE_BRICKS.defaultBlockState(), 2);
        c.x0 = o.getX() - R; c.z0 = o.getZ() - R; c.x1 = o.getX() + R; c.z1 = o.getZ() + R;
        c.owner = p.getUUID(); c.ownerName = "crew_" + tag;
        PropertyData.get(ow).deeds.add(0, c);
        int i = 0;
        for (MachineType t : types) {
            if (i >= 24) break;
            int col = i % 6, row = i / 6;
            BlockPos at = o.offset(-27 + 11 * col, 0, new int[]{-24, -12, 12, 24}[row]);
            machines.put(at, t);
            place(at, t);
            if (t.kind == MachineType.Kind.PHARMALAB) {   // a clean room: roof and air unit
                ow.setBlock(at.above(t.h + 1), Blocks.GLASS.defaultBlockState(), 2);
                ow.setBlock(at.offset(-3, 0, 3), BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "gmp_air_unit")).defaultBlockState(), 3);
            }
            i++;
        }
        if (plant == FabRole.Plant.JET) for (var e : machines.entrySet()) if (ow.getBlockEntity(e.getKey()) instanceof ProductionMachineBlockEntity pm) {
            pm.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, new ItemStack(Machines.CARBIDE_INSERT.get()));
            Job hard = Jobs.get("blade_machined");
            if (e.getValue() != MachineType.FIVE_AXIS_SMALL || hard == null) continue;
            var box = new net.neoforged.neoforge.items.ItemStackHandler(1);
            box.setStackInSlot(0, new ItemStack(Machines.CBN_INSERT.get()));
            pm.freshInsert(hard, box);
            r.check(tag + ": a weak insert is exchanged for a strong one, none is lost", pm.cuts(hard) && box.getStackInSlot(0).is(Machines.CARBIDE_INSERT.get()));
            pm.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, new ItemStack(Machines.CARBIDE_INSERT.get()));
        }
        ow.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (ow.getBlockEntity(crate) instanceof ShipCrateBE sc) sc.owner = p.getUUID();
        for (int k = 0; k < 14; k++) {
            BlockPos at = o.offset(-3 - 2 * k, 0, 0);
            chests.add(at);
            ow.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        }
        for (Item insert : new Item[]{Machines.CARBIDE_INSERT.get(), Machines.CERAMIC_INSERT.get(), Machines.CBN_INSERT.get()})
            for (int k = 0; k < 12; k++) put(new ItemStack(insert));
        if (plant == FabRole.Plant.CHIP) {   // silicon is not sold: an arc furnace, and only quartz and coal beside it
            BlockPos furnace = o.offset(20, 0, 0), beside = o.offset(20, 0, 3);
            var st = net.indcomplex.metals.Metals.ARC.get().defaultBlockState().setValue(net.indcomplex.machine.MultiblockControllerBlock.FACING, Direction.SOUTH);
            ow.setBlock(furnace, st, 3);
            net.indcomplex.metals.Metals.ARC.get().setPlacedBy(ow, furnace, st, null, ItemStack.EMPTY);
            if (ow.getBlockEntity(furnace) instanceof net.indcomplex.metals.SmelterBlockEntity f) f.items.setStackInSlot(net.indcomplex.metals.SmelterBlockEntity.FUEL, new ItemStack(Items.COAL, 64));
            ow.setBlock(beside, Blocks.CHEST.defaultBlockState(), 3);
            chests.add(0, beside);
            for (Item i2 : new Item[]{Items.QUARTZ, Items.COAL}) { put(new ItemStack(i2, 64)); raw.merge(i2, 64, Integer::sum); }
        }
        EconData.get(r.server).rep.put(p.getUUID(), 100000);
        Bank.deposit(p, 100_000, "check");
        step(20, this::hire);
    }

    private void put(ItemStack stack) {
        for (BlockPos at : chests) {
            Container chest = (Container) ow.getBlockEntity(at);
            for (int s = 0; s < chest.getContainerSize(); s++) if (chest.getItem(s).isEmpty()) { chest.setItem(s, stack); return; }
        }
        r.check(tag + ": the chests are big enough", false, stack);
    }

    /** As a player would: exactly what the order says it is short of, and only things no crew machine makes. */
    /** As a player would: what the order says it is short of, and only things no crew machine makes. Later again when it says so. */
    private void supply(boolean first) {
        var sh = OrderManager.get(r.server).shortage(p.getUUID(), Map.of(), i -> plant != FabRole.Plant.CHIP ? !made.containsKey(i)
                : java.util.Set.of("epoxy_resin", "sputter_target", "package_substrate", "lead_frame", "quartz_crucible").contains(BuiltInRegistries.ITEM.getKey(i).getPath()));
        if (first && !r.check(tag + ": the order says what to bring", sh != null)) return;
        if (sh == null) return;
        Map<Item, Integer> lack = new LinkedHashMap<>();
        for (var l : sh.orders()) l.missing().forEach((i, n) -> lack.merge(i, n, Integer::sum));
        if (first) r.check(tag + ": what is short is raw supplies only", !lack.isEmpty() && lack.keySet().stream().noneMatch(made::containsKey), lack);
        lack.keySet().removeIf(made::containsKey);
        if (plant == FabRole.Plant.CHIP) lack.remove(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "metallurgical_silicon")));   // the furnace's job, never handed over
        if (lack.isEmpty()) return;
        for (var e : lack.entrySet()) {
            raw.merge(e.getKey(), e.getValue(), Integer::sum);
            for (int left = e.getValue(); left > 0; left -= e.getKey().getDefaultMaxStackSize())
                put(new ItemStack(e.getKey(), Math.min(left, e.getKey().getDefaultMaxStackSize())));
        }
        net.indcomplex.IndComplex.LOG.info("crew {} supplied {}", tag, lack);
    }

    private void place(BlockPos at, MachineType t) {
        DevCommands.place(ow, at, Direction.SOUTH, t);
        if (ow.getBlockEntity(at) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
    }

    private Places.Place here() { return Places.find(p, "c:DEED:" + c.id); }

    private CompoundTag args() {
        CompoundTag a = new CompoundTag();
        a.putString("plant", plant.name());
        a.putLong("shown", plant.roles().stream().mapToLong(x -> x.wage).sum());
        return a;
    }

    private void hire() {
        Places.Place q = here();
        r.check(tag + ": the place is named " + plant.title, q != null && q.label.equals(plant.title), q == null ? "none" : q.name);
        int n = plant.roles().size();
        var hired = Places.press(p, q, "floor:all", args());
        if (!r.check(tag + ": " + n + " hired", hired.ok() && Floor.team(p, q, plant).size() == n, hired + " " + Floor.team(p, q, plant).keySet())) { end(); return; }
        step(20, () -> {
            CompoundTag make = args();
            make.putString("item", "indcomplex:" + product);
            make.putInt("qty", qty);
            var said = Places.press(p, here(), "floor:make", make);
            order = OrderManager.get(r.server).orders(p.getUUID()).stream().filter(x -> !x.state.over()).findFirst().orElse(null);
            if (!r.check(tag + ": " + qty + " " + product + " ordered from the page", said.ok() && order != null, said)) { end(); return; }
            step(40, () -> { supply(true); r.server.tickRateManager().requestGameToSprint(1_500_000); watch(0); });
        });
    }

    private AABB box() { return new AABB(o).inflate(R + 2, 14, R + 2); }

    private List<IndustrialNpc> people() { return ow.getEntitiesOfClass(IndustrialNpc.class, box(), Entity::isAlive); }

    private int count(Item i) {
        int n = ow.getEntitiesOfClass(ItemEntity.class, box(), e -> e.isAlive() && e.getItem().is(i)).stream().mapToInt(e -> e.getItem().getCount()).sum();
        List<BlockPos> boxes = new ArrayList<>(chests);
        boxes.add(crate);
        for (BlockPos b : boxes)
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

    private String where() {
        StringBuilder b = new StringBuilder("order " + order.state + ": " + order.note + " | made " + count(product()));
        for (BlockPos m : machines.keySet())
            if (ow.getBlockEntity(m) instanceof ProductionMachineBlockEntity pm && pm.status() != ProductionMachineBlockEntity.Status.IDLE) b.append(" | ").append(machines.get(m).id).append(' ').append(pm.status());
        for (IndustrialNpc n : people()) {
            b.append(" | ").append(n.role()).append(" at ").append(n.blockPosition().subtract(o).toShortString()).append(": ").append(FabCrew.status(n)).append(" [");
            for (BlockPos at : n.fab.keySet()) b.append(machines.containsKey(at) ? machines.get(at).id : "?").append(' ');
            b.append(']');
            n.fab.forEach((at, w) -> { if (!w.status().isEmpty() && !w.status().startsWith("No open")) b.append(" <").append(machines.containsKey(at) ? machines.get(at).id : "?").append(": ").append(w.status()).append('>'); });
        }
        for (var m : machines.entrySet()) if (ow.getBlockEntity(m.getKey()) instanceof ProductionMachineBlockEntity pm) {
            StringBuilder q = new StringBuilder();
            for (int i = 0; i < pm.inv.getSlots(); i++) if (!pm.inv.getStackInSlot(i).isEmpty()) q.append(' ').append(i).append('=').append(pm.inv.getStackInSlot(i));
            if (q.length() > 0) b.append(" ~").append(m.getValue().id).append(" job ").append(pm.job() == null ? "-" : pm.job().id()).append(':').append(q).append('~');
        }
        for (Item i : raw.keySet()) b.append(" ^").append(i).append('=').append(count(i)).append('^');
        return b.toString();
    }

    private void watch(int ticks) {
        if (order.state.over() && count(product()) >= qty) { finish(); return; }
        if (ticks >= 600000) { r.check(tag + ": the crew finishes the order", false, where()); finish(); return; }
        if (!restarted && machines.keySet().stream().anyMatch(b -> ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m && m.status() == ProductionMachineBlockEntity.Status.WORKING && m.progressTicks() > 0)) {
            restarted = true;
            restart(ticks);
            return;
        }
        if (ticks % 20000 == 0) net.indcomplex.IndComplex.LOG.info("crew {} at {} ticks, {}", tag, ticks, where());
        if (ticks > 0 && ticks % 1000 == 0) supply(false);
        step(5, () -> watch(ticks + 5));
    }

    /** As over a server restart: the whole crew is saved, unloaded and read back. While gone they are still counted. */
    private void restart(int ticks) {
        List<CompoundTag> saved = new ArrayList<>();
        for (IndustrialNpc n : people()) {
            CompoundTag t = new CompoundTag();
            n.saveWithoutId(t);
            saved.add(t);
            n.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        }
        step(10, () -> {
            int size = plant.roles().size();
            long money = Bank.balance(p);
            r.check(tag + ": a crew that is not loaded is still counted, nobody is hired twice",
                    Floor.team(p, here(), plant).size() == size && !Places.press(p, here(), "floor:all", args()).ok() && Bank.balance(p) == money, Floor.team(p, here(), plant).size());
            for (CompoundTag t : saved) {
                IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(ow);
                n.load(t);
                ow.addFreshEntity(n);
            }
            step(50, () -> {
                r.check(tag + ": the crew is back after a restart", people().size() == size && Floor.crew(p, here(), plant).size() == size, people().size());
                watch(ticks + 60);
            });
        });
    }

    private void finish() {
        r.check(tag + ": a restart happened on the way", restarted);
        r.check(tag + ": from raw supplies to " + qty + " " + product + " by the crew alone", order.state.over() && count(product()) == qty, where());
        StringBuilder off = new StringBuilder();
        for (Item i : raw.keySet()) if (count(i) > raw.get(i)) off.append(' ').append(count(i)).append(' ').append(i).append(" left");
        for (Item i : made.keySet()) {   // exactly the order of the product; of a part at most one spare run (a machine stopped between parts), never more
            int run = Jobs.all().stream().filter(j -> j.output().get().asItem() == i).mapToInt(Job::outCount).max().orElse(1);
            int n = count(i) - (i == product() ? qty : 0);
            if (n < 0 || n > (i == product() ? 0 : run)) off.append(' ').append(i).append(' ').append(count(i));
        }
        r.check(tag + ": every item counted once", off.length() == 0, off);
        if (plant == FabRole.Plant.CHIP) r.check(tag + ": the Crystal Grower made the silicon from quartz", count(Items.QUARTZ) < 64, count(Items.QUARTZ));
        if (plant == FabRole.Plant.MILL && PlantDesk.on()) { again(); return; }   // 040 parity
        leave();
    }

    /** 040 parity: "Keep making" with bought material: two lots more by themselves, parts paid once, full stock stops, a sale starts it again. */
    private void again() {
        far = new Claim(Claim.Kind.DEED, PropertyData.get(ow).nextDeed++);
        far.x0 = o.getX() + R + 2; far.z0 = o.getZ() - 4; far.x1 = far.x0 + 7; far.z1 = o.getZ() + 4;
        far.owner = p.getUUID(); far.ownerName = c.ownerName;
        PropertyData.get(ow).deeds.add(0, far);
        other = o.offset(R + 5, 0, 0);
        ow.setBlock(other, Ship.CRATE.get().defaultBlockState(), 3);
        if (ow.getBlockEntity(other) instanceof ShipCrateBE sc) sc.owner = p.getUUID();
        var set = OrderManager.get(r.server).settings(p.getUUID());
        set.crate = other;
        OrderManager.get(r.server).setSettings(p.getUUID(), set);
        String id = "indcomplex:" + product;
        CompoundTag a = new CompoundTag();
        a.putString("item", id);
        for (Item i : raw.keySet()) for (BlockPos b : chests) if (ow.getBlockEntity(b) instanceof Container k) for (int s = 0; s < k.getContainerSize(); s++)
            if (k.getItem(s).is(i) && !BuiltInRegistries.ITEM.getKey(i).getPath().contains("insert")) k.setItem(s, ItemStack.EMPTY);
        r.check(tag + ": keep making is switched on", Places.press(p, here(), "desk:keep", a).ok() && Places.press(p, here(), "desk:more", a).ok());
        order = OrderManager.get(r.server).orders(p.getUUID()).stream().filter(x -> !x.state.over()).findFirst().orElse(null);
        if (!r.check(tag + ": it makes the next order itself", order != null)) { leave(); return; }
        step(40, () -> loop(0, 0, 0));
    }

    private void loop(int ticks, int bought, int last) {
        OrderManager om = OrderManager.get(r.server);
        Order now = om.orders(p.getUUID()).stream().filter(x -> !x.state.over()).findFirst().orElse(null);
        main |= other.equals(om.crateOf(p.getUUID()));   // only known while an order is open
        int crateHas = ow.getBlockEntity(crate) instanceof Container k ? k.countItem(product()) : 0;
        DeskData.Desk d = PlantDesk.peek(r.server, here());
        if (now != null && now.id != last && now.state == Order.State.BLOCKED) {
            long had = Bank.balance(p);
            var one = net.indcomplex.managerbuy.PartsNow.auto(p, now, 1);
            r.check(tag + ": over the day's amount nothing is bought", one.paid() == 0 && Bank.balance(p) == had, one);
            var buy = net.indcomplex.managerbuy.PartsNow.auto(p, now, 1_000_000);
            if (buy.paid() > 0) {
                r.check(tag + ": missing ingots are bought and paid once", Bank.balance(p) == had - buy.paid() && net.indcomplex.managerbuy.PartsNow.auto(p, now, 1_000_000).paid() == 0 && Bank.balance(p) == had - buy.paid(), buy);
                last = now.id;
                bought++;
            }
        }
        if (now == null && d != null && d.goods().getOrDefault("indcomplex:" + product, 0) >= qty * 4 && crateHas == qty * 4) {
            r.check(tag + ": the crate on other land got nothing, though his other goods go there", main && ow.getBlockEntity(other) instanceof Container k && k.isEmpty(), main);
            r.check(tag + ": made lot after lot until the number lies in the crate, then it stops", bought >= 2, bought + " bought, " + crateHas);
            var sold = Places.press(p, here(), "desk:sellall", new CompoundTag());
            r.check(tag + ": all of it is sold", sold.ok() && count(product()) == 0, sold);
            step(300, () -> {
                r.check(tag + ": after the sale the next order comes by itself", om.orders(p.getUUID()).stream().anyMatch(x -> !x.state.over()));
                leave();
            });
            return;
        }
        if (ticks > 200_000) {
            order = now == null ? order : now;
            r.check(tag + ": made again and again", false, crateHas + " in the crate, " + bought + " bought, " + where());
            leave();
            return;
        }
        int b = bought, l = last;
        step(20, () -> loop(ticks + 20, b, l));
    }

    private void leave() {
        IndustrialNpc porter = people().stream().filter(n -> FabRole.porter(n.role())).findFirst().orElse(null);
        if (porter != null) {
            CompoundTag t = new CompoundTag();
            porter.saveWithoutId(t);
            porter.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            CompoundTag a = args();
            a.putString("role", porter.role());
            step(10, () -> {
                boolean ok = Places.press(p, here(), "floor:fire", a).ok() && Floor.team(p, here(), plant).size() == plant.roles().size() - 1;
                r.check(tag + ": one who is not loaded can be let go", ok, Floor.team(p, here(), plant).keySet());
                IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(ow);
                n.load(t);
                ow.addFreshEntity(n);
                step(50, () -> { r.check(tag + ": he leaves when his chunk is back", !n.isAlive() && people().size() == plant.roles().size() - 1, people().size()); end(); });
            });
            return;
        }
        end();
    }

    private void end() {
        if (far != null) {
            if (ow.getBlockEntity(other) instanceof Container k) k.clearContent();
            ow.setBlock(other, Blocks.AIR.defaultBlockState(), 2 | 16);
            PropertyData.get(ow).deeds.remove(far);
            var set = OrderManager.get(r.server).settings(p.getUUID());
            set.crate = null;
            OrderManager.get(r.server).setSettings(p.getUUID(), set);
        }
        if (order != null && !order.state.over()) OrderManager.get(r.server).cancel(order.id);
        if (DeskData.get(r.server).desks.removeIf(d -> p.getUUID().equals(d.owner))) for (Order x : List.copyOf(OrderManager.get(r.server).orders(p.getUUID()))) if (!x.state.over()) OrderManager.get(r.server).cancel(x.id);
        for (IndustrialNpc n : people()) { FabCrew.forget(n); n.discard(); }
        List<BlockPos> boxes = new ArrayList<>(chests);
        boxes.add(crate);
        for (BlockPos b : boxes) if (ow.getBlockEntity(b) instanceof Container k) k.clearContent();
        ShopRegistry reg = ShopRegistry.get(r.server);
        for (BlockPos b : machines.keySet()) if (ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m) for (int s = 0; s < m.inv.getSlots(); s++) m.inv.setStackInSlot(s, ItemStack.EMPTY);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-R, 0, -R), o.offset(R, 11, R))) if (!ow.isEmptyBlock(b)) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-R, -1, -R), o.offset(R, -1, R))) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, box(), Entity::isAlive)) e.discard();
        for (BlockPos b : machines.keySet()) reg.recs.remove(ow.dimension().location() + "|" + b.asLong());
        reg.setDirty();
        if (PropertyData.get(ow).deeds.remove(c)) PropertyData.get(ow).setDirty();
        long now = Bank.balance(p);
        if (now > had) Bank.charge(p, now - had, "check"); else if (now < had) Bank.deposit(p, had - now, "check");
        r.server.tickRateManager().stopSprinting();
        Chips.powerForCheck(power);
        net.indcomplex.aero.AeroGate.bypass = lots;
        chunks(false);
        r.done();
    }
}
