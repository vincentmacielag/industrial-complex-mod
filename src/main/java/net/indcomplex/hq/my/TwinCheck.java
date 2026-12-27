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
import net.indcomplex.IndComplex;
import net.indcomplex.chips.Chips;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/**
 * "/indc check share_line": a Chip Fab and a Computer Plant on two touching plots, each with its own crew, no Manager. All five computer
 * products from raw material only, through a restart, with a sixth order cancelled half way; then every item is counted.
 */
final class TwinCheck {
    private static final int R = 36, GAP = 2 * R + 1;
    private static final List<String> GOODS = List.of("graphics_card", "laptop", "gaming_desktop", "workstation", "loaded_server_rack");
    private static final List<FabRole.Plant> PLANTS = List.of(FabRole.Plant.CHIP, FabRole.Plant.COMPUTER);
    private final Checks.Report r;
    private final ServerLevel ow;
    private final ServerPlayer p;
    private final BlockPos o, crate;
    private final Claim[] land = new Claim[2];
    private final Map<BlockPos, MachineType> machines = new LinkedHashMap<>();
    private final List<List<BlockPos>> chests = List.of(new ArrayList<>(), new ArrayList<>());
    private final Map<Item, Integer> given = new LinkedHashMap<>();
    private final Map<Integer, Integer> done = new LinkedHashMap<>();
    private final List<Order> orders = new ArrayList<>();
    private final Set<String> notes = new LinkedHashSet<>();
    private final Set<Item> wrong = new LinkedHashSet<>();
    private Order extra;
    private BlockPos furnace;
    private boolean power, lots, restarted;
    private long had;
    private int turn, supplies;

    private TwinCheck(Checks.Report r) {
        this.r = r; ow = r.server.overworld();
        BlockPos s = ow.getSharedSpawnPos();
        o = new BlockPos(s.getX() - 3000, 200, s.getZ() - 3000);
        crate = o.offset(GAP + 4, 0, 0);
        p = FakePlayerFactory.get(ow, new GameProfile(UUID.nameUUIDFromBytes("share_line".getBytes()), "share_line"));
    }

    static void start(Checks.Report r) {
        if (!Floor.on() || !net.indcomplex.core.Lanes.on("robots") || !net.indcomplex.orders.Share.on()) { r.check("switched off on this server, not run", true); r.done(); return; }
        TwinCheck t = new TwinCheck(r);
        r.limit(3_100_000);
        t.chunks(true);
        t.step(100, t::build);
    }

    private void chunks(boolean on) {
        for (int x = (o.getX() - R) >> 4; x <= (o.getX() + GAP + R) >> 4; x++) for (int z = (o.getZ() - R) >> 4; z <= (o.getZ() + R) >> 4; z++) ow.setChunkForced(x, z, on);
    }

    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> { try { next.run(); } catch (RuntimeException ex) { end(); throw ex; } });
    }

    private Item item(String s) { return Prices.item("indcomplex:" + s); }

    /** The smallest machine of the Computer Plant's crew for every job up the line of these goods. */
    private void need(Item i, Set<Item> seen, Set<MachineType> types) {
        if (!seen.add(i)) return;
        Set<String> chain = FabCrew.chain(FabRole.Plant.COMPUTER);
        for (Job j : Jobs.all()) {
            if (j.output().get().asItem() != i || !chain.contains(j.id())) continue;
            MachineType best = null;
            for (MachineType t : MachineType.values())
                if (t.canRun(j) && net.indcomplex.machine.brand.Sizing.fits(t, j) && FabRole.Plant.COMPUTER.roles().stream().anyMatch(x -> !x.porter && (x.owns(t) || x.helps(t.kind)))
                        && (best == null || t.w * t.d < best.w * best.d)) best = t;
            if (best == null) continue;
            types.add(best);
            for (Job.Input in : j.inputs()) need(in.ingredient().getItems()[0].getItem(), seen, types);
            return;
        }
    }

    private void build() {
        if (!r.check("the air there is empty", BlockPos.betweenClosedStream(o.offset(-R, -1, -R), o.offset(GAP + R, 11, R)).allMatch(ow::isEmptyBlock))) { chunks(false); r.done(); return; }
        power = Chips.powerForCheck(true);
        lots = net.indcomplex.aero.AeroGate.bypass;
        net.indcomplex.aero.AeroGate.bypass = true;
        had = Bank.balance(p);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-R, -1, -R), o.offset(GAP + R, -1, R))) ow.setBlock(b, Blocks.STONE_BRICKS.defaultBlockState(), 2);
        for (int k = 0; k < 2; k++) {
            BlockPos at = o.offset(k * GAP, 0, 0);
            Claim c = land[k] = new Claim(Claim.Kind.DEED, PropertyData.get(ow).nextDeed++);
            c.x0 = at.getX() - R; c.z0 = at.getZ() - R; c.x1 = at.getX() + R; c.z1 = at.getZ() + R;
            c.owner = p.getUUID(); c.ownerName = "share_line";
            PropertyData.get(ow).deeds.add(0, c);
            Set<MachineType> types = new LinkedHashSet<>();
            if (k == 1) { Set<Item> seen = new HashSet<>(); for (String s : GOODS) need(item(s), seen, types); }
            for (FabRole role : PLANTS.get(k).roles()) if (!role.porter) for (MachineType t : MachineType.values())
                if (k == 0 ? role.kinds.contains(t.kind) && types.stream().noneMatch(x -> x.kind == t.kind) : types.stream().noneMatch(role::owns) && role.owns(t)) types.add(t);
            if (k == 0) types.add(MachineType.QUALITY_LAB);
            r.check(PLANTS.get(k).title + ": its machines fit the floor", types.size() <= 24, types);
            int i = 0;
            for (MachineType t : types) if (i < 24) {
                BlockPos m = at.offset(-27 + 11 * (i % 6), 0, new int[]{-24, -12, 12, 24}[i / 6]);
                machines.put(m, t);
                DevCommands.place(ow, m, Direction.SOUTH, t);
                if (ow.getBlockEntity(m) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
                i++;
            }
            for (int j = 0; j < 14; j++) { BlockPos b = at.offset(-3 - 2 * j, 0, 0); chests.get(k).add(b); ow.setBlock(b, Blocks.CHEST.defaultBlockState(), 3); }
            for (Item insert : new Item[]{Machines.CARBIDE_INSERT.get(), Machines.CERAMIC_INSERT.get(), Machines.CBN_INSERT.get()}) for (int j = 0; j < 12; j++) put(k, new ItemStack(insert));
        }
        ow.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (ow.getBlockEntity(crate) instanceof ShipCrateBE sc) sc.owner = p.getUUID();
        furnace = o.offset(20, 0, 0);
        BlockPos beside = o.offset(20, 0, 3);
        var st = net.indcomplex.metals.Metals.ARC.get().defaultBlockState().setValue(net.indcomplex.machine.MultiblockControllerBlock.FACING, Direction.SOUTH);
        ow.setBlock(furnace, st, 3);
        net.indcomplex.metals.Metals.ARC.get().setPlacedBy(ow, furnace, st, null, ItemStack.EMPTY);
        if (ow.getBlockEntity(furnace) instanceof net.indcomplex.metals.SmelterBlockEntity f) f.items.setStackInSlot(net.indcomplex.metals.SmelterBlockEntity.FUEL, new ItemStack(Items.COAL, 64));
        ow.setBlock(beside, Blocks.CHEST.defaultBlockState(), 3);
        chests.get(0).add(0, beside);
        for (int k = 0; k < 4; k++) for (Item i : new Item[]{Items.QUARTZ, Items.COAL}) put(0, new ItemStack(i, 64));
        EconData.get(r.server).rep.put(p.getUUID(), 100000);
        Bank.deposit(p, 500_000, "check");
        step(20, this::hire);
    }

    private void put(int side, ItemStack s) {
        given.merge(s.getItem(), s.getCount(), Integer::sum);
        for (BlockPos at : chests.get(side)) {
            Container c = (Container) ow.getBlockEntity(at);
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) { c.setItem(i, s.copy()); return; }
        }
        given.merge(s.getItem(), -s.getCount(), Integer::sum);
        r.check("the chests are big enough", false, s);
    }

    private Places.Place here(FabRole.Plant plant) { return Places.find(p, "c:DEED:" + land[PLANTS.indexOf(plant)].id); }
    private CompoundTag args(FabRole.Plant plant) {
        CompoundTag a = new CompoundTag();
        a.putString("plant", plant.name());
        a.putLong("shown", plant.roles().stream().mapToLong(x -> x.wage).sum());
        return a;
    }
    private OrderManager om() { return OrderManager.get(r.server); }

    private int lot(String s) { return Jobs.producing(item(s)).orElseThrow().outCount() * FabRole.Plant.COMPUTER.batch; }

    private Order make(String s) {
        CompoundTag a = args(FabRole.Plant.COMPUTER);
        a.putString("item", "indcomplex:" + s);
        a.putInt("qty", lot(s));
        Set<Integer> before = new HashSet<>();
        om().orders(p.getUUID()).forEach(x -> before.add(x.id));
        var said = Places.press(p, here(FabRole.Plant.COMPUTER), "floor:make", a);
        Order x = om().orders(p.getUUID()).stream().filter(y -> !before.contains(y.id)).findFirst().orElse(null);
        r.check(s + " ordered from the page", said.ok() && x != null, said);
        return x;
    }

    private void hire() {
        for (FabRole.Plant plant : PLANTS) {
            var hired = Places.press(p, here(plant), "floor:all", args(plant));
            if (!r.check(plant.title + ": " + plant.roles().size() + " hired", hired.ok(), hired)) { end(); return; }
        }
        step(600, () -> {   // the crews look round for their machines first
            for (String s : GOODS) { Order x = make(s); if (x == null) { end(); return; } orders.add(x); }
            extra = make("laptop");
            if (extra == null) { end(); return; }
            step(80, () -> { supply(); r.server.tickRateManager().requestGameToSprint(3_300_000); watch(0); });
        });
    }

    private void supply() {
        var sh = om().shortage(p.getUUID(), Map.of(), i -> true);
        if (sh == null) return;
        Map<Item, Integer> lack = new LinkedHashMap<>();
        for (var l : sh.orders()) l.missing().forEach((i, n) -> lack.merge(i, n, Integer::sum));
        for (var e : lack.entrySet()) {
            boolean ours = Jobs.all().stream().anyMatch(j -> j.output().get().asItem() == e.getKey() && machines.values().stream().anyMatch(t -> t.canRun(j)
                    && net.indcomplex.machine.brand.Sizing.fits(t, j) && (FabCrew.chain(FabRole.Plant.CHIP).contains(j.id()) || FabCrew.chain(FabRole.Plant.COMPUTER).contains(j.id()))));
            String id = Prices.idOf(e.getKey());
            if (ours && !id.endsWith("_ingot")) { if (wrong.add(e.getKey())) IndComplex.LOG.info("share_line wrong: {} in {}", id, sh.orders()); }
            if (id.equals("indcomplex:metallurgical_silicon")) {   // the furnace's job: only its quartz and coal are brought
                for (Item i : new Item[]{Items.QUARTZ, Items.COAL}) if (count().getOrDefault(i, 0) < 128) for (int k = 0; k < 4; k++) put(0, new ItemStack(i, 64));
                if (ow.getBlockEntity(furnace) instanceof net.indcomplex.metals.SmelterBlockEntity f) f.items.setStackInSlot(net.indcomplex.metals.SmelterBlockEntity.FUEL, new ItemStack(Items.COAL, 64));   // no grid here: coal
                continue;
            }
            for (int left = e.getValue(), max = e.getKey().getDefaultMaxStackSize(); left > 0; left -= max) put(turn++ % 2, new ItemStack(e.getKey(), Math.min(left, max)));
        }
        if (supplies++ < 4) IndComplex.LOG.info("share_line supplied {}", lack);
    }

    private AABB box() { return new AABB(o.getX() - R - 2, 190, o.getZ() - R - 2, o.getX() + GAP + R + 2, 216, o.getZ() + R + 2); }
    private List<IndustrialNpc> people() { return ow.getEntitiesOfClass(IndustrialNpc.class, box(), Entity::isAlive); }

    private Map<Item, Integer> count() {
        Map<Item, Integer> n = new LinkedHashMap<>();
        java.util.function.Consumer<ItemStack> add = s -> { if (!s.isEmpty()) n.merge(s.getItem(), s.getCount(), Integer::sum); };
        ow.getEntitiesOfClass(ItemEntity.class, box(), Entity::isAlive).forEach(e -> add.accept(e.getItem()));
        List<BlockPos> all = new ArrayList<>(chests.get(0));
        all.addAll(chests.get(1)); all.add(crate);
        for (BlockPos b : all) if (ow.getBlockEntity(b) instanceof Container k) for (int i = 0; i < k.getContainerSize(); i++) add.accept(k.getItem(i));
        for (BlockPos b : machines.keySet()) if (ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m) {
            for (int i = 0; i < m.inv.getSlots(); i++) add.accept(m.inv.getStackInSlot(i));
            m.waitingParts().forEach(add);
            add.accept(m.inspecting());
        }
        for (IndustrialNpc w : people()) add.accept(w.getMainHandItem());
        return n;
    }

    private String where() {
        StringBuilder b = new StringBuilder();
        for (Order x : orders) if (!x.state.over()) b.append(" #").append(x.item.substring(11)).append(' ').append(x.state).append(": ").append(x.note);
        for (var m : machines.entrySet()) if (ow.getBlockEntity(m.getKey()) instanceof ProductionMachineBlockEntity pm && pm.status() != ProductionMachineBlockEntity.Status.IDLE) b.append(" | ").append(m.getValue().id).append(' ').append(pm.status()).append(' ').append(pm.job() == null ? "" : pm.job().id());
        for (IndustrialNpc n : people()) if (FabRole.porter(n.role()) || n.role().contains("crystal") || FabCrew.status(n).contains("silicon")) b.append(" | ").append(n.role()).append(' ').append(FabCrew.status(n));
        if (ow.getBlockEntity(furnace) instanceof net.indcomplex.metals.SmelterBlockEntity f) {
            b.append(" | arc furnace units ").append(f.units).append(':');
            for (int i = 0; i < f.items.getSlots(); i++) b.append(' ').append(f.items.getStackInSlot(i));
            if (ow.getBlockEntity(chests.get(0).get(0)) instanceof Container k) { int free = 0; for (int i = 0; i < k.getContainerSize(); i++) if (k.getItem(i).isEmpty()) free++; b.append(", its chest: ").append(free).append(" free, quartz ").append(k.countItem(Items.QUARTZ)).append(", coal ").append(k.countItem(Items.COAL)); }
        }
        return b.toString();
    }

    /** What the machines really made and used up, run by run. */
    private final Map<Item, Integer> made = new LinkedHashMap<>(), used = new LinkedHashMap<>();
    private final Map<BlockPos, Integer> parts = new HashMap<>();
    private final Map<BlockPos, Job> jobs = new HashMap<>();
    private void tally() {
        for (BlockPos b : machines.keySet()) if (ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m) {
            int d = m.partsMade - parts.getOrDefault(b, 0);
            Job j = jobs.get(b);
            if (d > 0 && j != null && !m.isLab()) {
                made.merge(j.output().get().asItem(), d, Integer::sum);
                for (Job.Input in : j.inputs()) used.merge(in.ingredient().getItems()[0].getItem(), in.count() * d / j.outCount(), Integer::sum);
            }
            parts.put(b, m.partsMade);
            jobs.put(b, m.job());
        }
    }

    private void watch(int ticks) {
        tally();
        for (Order x : orders) {
            if (x.state.over() && !done.containsKey(x.id)) { done.put(x.id, ticks); IndComplex.LOG.info("share_line {} done at {} ticks", x.item, ticks); }
            for (String s : net.indcomplex.orders.Share.told(x.note)) if (notes.size() < 400) notes.add(s);
        }
        if (done.size() == orders.size()) { step(200, this::finish); return; }
        if (ticks >= 3_000_000) { r.check("the two crews finish all five", false, where()); end(); return; }
        if (!extra.state.over() && ticks > 4000 && orders.stream().anyMatch(x -> x.note.contains("Made "))) om().cancel(extra.id);
        if (!restarted && ticks > 8000) { restarted = true; restart(ticks); return; }
        if (ticks % 50_000 == 0) IndComplex.LOG.info("share_line at {} ticks:{}", ticks, where());
        if (ticks > 0 && ticks % 1000 == 0) { supply(); stuck(); }
        step(5, () -> watch(ticks + 5));
    }

    /** What lies in a machine that waits long for material: written down a few times, to find the reason. */
    private final Map<BlockPos, Integer> waits = new HashMap<>();
    private int said;
    private void stuck() {
        for (var e : machines.entrySet()) if (ow.getBlockEntity(e.getKey()) instanceof ProductionMachineBlockEntity m) {
            if (m.status() != ProductionMachineBlockEntity.Status.NO_INPUT) { waits.remove(e.getKey()); continue; }
            if (waits.merge(e.getKey(), 1, Integer::sum) % 20 != 0 || e.getValue() != MachineType.BURN_IN_RACK || said++ > 30) continue;
            StringBuilder b = new StringBuilder();
            for (int i : ProductionMachineBlockEntity.STOCK) b.append(' ').append(m.inv.getStackInSlot(i).getCount()).append(' ').append(Prices.idOf(m.inv.getStackInSlot(i).getItem())).append(" g").append(m.inv.getStackInSlot(i).get(Machines.GRADE.get())).append(m.inv.getStackInSlot(i).get(Machines.INSPECTED.get()));
            for (IndustrialNpc n : people()) if (n.fab.containsKey(e.getKey())) b.append(" | ").append(n.fab.get(e.getKey()).status());
            Map<Item, Integer> all = count();
            if (m.job() != null) for (Job.Input in : m.job().inputs()) b.append(" / ").append(all.getOrDefault(in.ingredient().getItems()[0].getItem(), 0));
            IndComplex.LOG.info("share_line waits: {} {}:{}", e.getValue().id, m.jobId(), b);
        }
    }

    private void restart(int ticks) {
        List<CompoundTag> saved = new ArrayList<>();
        for (IndustrialNpc n : people()) { CompoundTag t = new CompoundTag(); n.saveWithoutId(t); saved.add(t); n.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK); }
        step(10, () -> {
            for (CompoundTag t : saved) { IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(ow); n.load(t); ow.addFreshEntity(n); }
            step(50, () -> { r.check("both crews are back after a restart", people().size() == saved.size() && saved.size() >= 10, people().size()); watch(ticks + 60); });
        });
    }

    private void finish() {
        Map<Item, Integer> left = count();
        r.check("no part his own machines make was ever called missing", wrong.isEmpty(), wrong);
        r.check("a sixth order was cancelled half way", extra.state == Order.State.CANCELLED, extra.state);
        for (String s : GOODS) r.check(lot(s) + " " + s + " made, from raw material, by the two crews", left.getOrDefault(item(s), 0) == lot(s) || left.getOrDefault(item(s), 0) > lot(s) && Set.of("graphics_card", "laptop").contains(s), left.getOrDefault(item(s), 0));
        r.check("the card said what is made next door in the Chip Fab, and at which step", notes.stream().anyMatch(s -> s.startsWith("Made next door in the Chip Fab: ") && s.contains("(step ")), notes.stream().limit(5).toList());
        for (String s : notes.stream().filter(s -> s.contains("next door")).limit(6).toList()) IndComplex.LOG.info("share_line card: {}", s);
        // every item once: given + made = used + left, run by run of every machine
        Item mg = item("metallurgical_silicon");
        Set<Item> tools = Set.of(Machines.CARBIDE_INSERT.get(), Machines.CERAMIC_INSERT.get(), Machines.CBN_INSERT.get(), Items.QUARTZ, Items.COAL, mg);
        List<String> off = new ArrayList<>();
        Set<Item> all = new LinkedHashSet<>(given.keySet());
        all.addAll(made.keySet()); all.addAll(used.keySet()); all.addAll(left.keySet());
        for (Item i : all) { int d = left.getOrDefault(i, 0) + used.getOrDefault(i, 0) - given.getOrDefault(i, 0) - made.getOrDefault(i, 0); if (d != 0 && !tools.contains(i)) off.add(Prices.idOf(i) + " " + d); }
        r.check("no item came from nothing or was lost: given + made = used + left, " + all.size() + " kinds", off.isEmpty(), off);
        int quartz = given.get(Items.QUARTZ) - left.getOrDefault(Items.QUARTZ, 0) - used.getOrDefault(Items.QUARTZ, 0), si = left.getOrDefault(mg, 0) + used.getOrDefault(mg, 0) - made.getOrDefault(mg, 0);
        if (ow.getBlockEntity(furnace) instanceof net.indcomplex.metals.SmelterBlockEntity f) { quartz -= f.items.getStackInSlot(0).getCount(); si += f.items.getStackInSlot(net.indcomplex.metals.SmelterBlockEntity.OUT).getCount(); }
        r.check("the silicon is what four quartz each gave", quartz == 4 * si, quartz + " quartz, " + si + " silicon");
        IndComplex.LOG.info("share_line done after ticks {}", done.values());
        end();
    }

    private void end() {
        for (Order x : List.copyOf(om().orders(p.getUUID()))) if (!x.state.over()) om().cancel(x.id);
        for (IndustrialNpc n : people()) { FabCrew.forget(n); n.discard(); }
        ShopRegistry reg = ShopRegistry.get(r.server);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-R, -1, -R), o.offset(GAP + R, 11, R))) {
            if (ow.isEmptyBlock(b)) continue;
            if (ow.getBlockEntity(b) instanceof Container k) k.clearContent();
            if (ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m) for (int s = 0; s < m.inv.getSlots(); s++) m.inv.setStackInSlot(s, ItemStack.EMPTY);
            ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, box(), Entity::isAlive)) e.discard();
        for (BlockPos b : machines.keySet()) reg.recs.remove(ow.dimension().location() + "|" + b.asLong());
        reg.setDirty();
        PropertyData.get(ow).deeds.removeAll(Arrays.asList(land));
        PropertyData.get(ow).setDirty();
        long now = Bank.balance(p);
        if (now > had) Bank.charge(p, now - had, "check"); else if (now < had) Bank.deposit(p, had - now, "check");
        r.server.tickRateManager().stopSprinting();
        Chips.powerForCheck(power);
        net.indcomplex.aero.AeroGate.bypass = lots;
        chunks(false);
        r.done();
    }
}
