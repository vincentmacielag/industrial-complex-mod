/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.chips.Chips;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.storage.StorageBE;
import net.indcomplex.storage.StorageBlock;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * "/indc check crewfetch": the real Chip Fab with the real Computer Factory next door, four crew, a second workshop 8,000 blocks away.
 * Every case is one reason why a crew stood idle although everything it needs lay there. All items counted before and after.
 * Only the machine time is shortened; every walk is walked.
 */
final class FetchCheck {
    private static final String[] LOOKS = {"", "campus", "highbay", "shed", "mill", "tiltup"};
    private static final int W = 122, D = 56, H = 20;
    private static final Map<String, Integer> SET = new LinkedHashMap<>();   // for 4 device wafers
    static { SET.put("mask_blank", 1); SET.put("fab_chemicals", 4); SET.put("silicon_wafer", 4); SET.put("photoresist", 4); SET.put("process_gas", 4); }

    private final Checks.Report r;
    private final ServerLevel lv;
    private final BlockPos o, far;
    private final UUID owner = UUID.randomUUID();
    private final Claim fab = new Claim(Claim.Kind.DEED, -91), pc = new Claim(Claim.Kind.DEED, -92), old = new Claim(Claim.Kind.DEED, -93);
    private final List<IndustrialNpc> crew = new ArrayList<>();
    private final List<BlockPos> boxes = new ArrayList<>(), placed = new ArrayList<>();
    private final Map<String, BlockPos> m = new LinkedHashMap<>();
    private final Deque<Runnable> todo = new ArrayDeque<>();
    private final Map<BlockPos, BlockState> hall = new HashMap<>();
    private Order order;
    private BlockPos crate;
    private boolean power;
    private String busy = "";

    private FetchCheck(Checks.Report r) {
        this.r = r;
        lv = r.server.overworld();
        BlockPos s = lv.getSharedSpawnPos();
        o = new BlockPos((s.getX() & ~15) + 4000, 200, (s.getZ() & ~15) - 4000);
        far = o.offset(-8000, 0, 0);
    }

    static void init() {
        Checks.add("crewfetch", r -> {
            if (!net.indcomplex.core.Lanes.on("robots") || !FabCrew.on()) { r.check("switched off on this server, not run", true); r.done(); return; }
            new FetchCheck(r).start();
        });
    }

    private OrderManager om() { return OrderManager.get(r.server); }
    private static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }
    private static Block block(String id) { return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }

    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> { try { next.run(); } catch (RuntimeException ex) { end(); throw ex; } });
    }
    private void next() {
        if (todo.isEmpty()) { end(); return; }
        step(5, () -> {
            for (String k : m.keySet()) if (pm(k) != null) for (int i = 0; i < pm(k).inv.getSlots(); i++) pm(k).inv.setStackInSlot(i, ItemStack.EMPTY);   // the part that was in work at the end of the last case
            todo.poll().run();
        });
    }

    private void force(boolean on) {
        for (int x = (o.getX() - 8) >> 4; x <= (o.getX() + W) >> 4; x++) for (int z = (o.getZ() - 8) >> 4; z <= (o.getZ() + D) >> 4; z++) lv.setChunkForced(x, z, on);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) lv.setChunkForced((far.getX() >> 4) + x, (far.getZ() >> 4) + z, on);
    }

    private void start() {
        r.limit(700_000);
        power = Chips.powerForCheck(true);
        net.indcomplex.economy.EconData.get(r.server).rep.put(owner, 100000);
        force(true);
        claim(fab, o.getX() - 4, o.getZ() - 4, o.getX() + 52, o.getZ() + 44);
        claim(pc, o.getX() + 53, o.getZ() - 4, o.getX() + 112, o.getZ() + 44);
        claim(old, far.getX() - 12, far.getZ() - 12, far.getX() + 12, far.getZ() + 12);
        for (int i = 1; i < LOOKS.length; i++) { int k = i; todo.add(() -> { build(LOOKS[k]); paths(LOOKS[k]); next(); }); }
        todo.add(() -> { build(""); paths("standard"); next(); });
        todo.add(this::alone);
        todo.add(this::handler);
        todo.add(this::imported);
        todo.add(this::kinds);
        todo.add(this::targets);
        todo.add(this::byHand);
        todo.add(this::twoWorkshops);
        todo.add(this::nextDoor);
        todo.add(this::unmarked);
        todo.add(this::firstInLine);
        todo.add(this::walled);
        todo.add(this::carrying);
        todo.add(() -> plant("mill", FabRole.Plant.MILL, MachineType.PLATE_MILL, "ml_roll"));
        todo.add(() -> plant("pharma", FabRole.Plant.PHARMA, MachineType.PHARMA_REACTOR, "ph_chemist"));
        todo.add(() -> plant("smt", FabRole.Plant.COMPUTER, null, "pc_board"));
        todo.add(this::twoOrders);
        todo.add(this::farRobot);
        todo.add(this::fullByHand);
        todo.add(this::nobodyThere);
        todo.add(this::noRoom);
        todo.add(this::notHis);
        todo.add(this::busyMachine);
        todo.add(this::lastPlace);
        todo.add(this::cannotMake);
        todo.add(this::twenty);
        step(80, () -> { r.server.tickRateManager().requestGameToSprint(1_500_000); next(); });
    }

    private void claim(Claim c, int x0, int z0, int x1, int z1) {
        c.x0 = x0; c.z0 = z0; c.x1 = x1; c.z1 = z1; c.owner = owner; c.ownerName = "crewfetch";
        PropertyData.get(lv).deeds.add(0, c);
    }

    private void end() {
        noRobots();
        clear();
        wipe();
        for (Claim c : List.of(fab, pc, old)) PropertyData.get(lv).deeds.remove(c);
        PropertyData.get(lv).setDirty();
        net.indcomplex.economy.EconData.get(r.server).rep.remove(owner);
        Chips.powerForCheck(power);
        force(false);
        r.server.tickRateManager().stopSprinting();   // the next checks run at normal speed
        r.done();
    }

    // ------------------------------------------------------------------ the buildings
    private AABB area() { return new AABB(o.getX() - 8, o.getY() - 6, o.getZ() - 8, o.getX() + W, o.getY() + H, o.getZ() + D); }

    private void wipe() {
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-6, -2, -6), o.offset(114, H, 46))) if (!lv.getBlockState(p).isAir()) {
            if (lv.getBlockEntity(p) instanceof Container c) c.clearContent();
            lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
        }
        for (BlockPos p : BlockPos.betweenClosed(far.offset(-12, -1, -12), far.offset(12, 5, 12))) if (!lv.getBlockState(p).isAir()) {
            if (lv.getBlockEntity(p) instanceof Container c) c.clearContent();
            lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
        }
        lv.getEntitiesOfClass(ItemEntity.class, area()).forEach(Entity::discard);
        hall.clear(); m.clear();
    }

    private void build(String look) {
        wipe();
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-6, 0, -6), o.offset(114, 0, 46))) lv.setBlock(p, Blocks.STONE.defaultBlockState(), 2 | 16);
        for (String id : new String[]{"chip_fab_shell", "computer_factory"}) {
            String name = look.isEmpty() || look.equals("shed") && id.startsWith("comp") || look.equals("mill") && id.startsWith("chip") ? id : id + "__" + look;
            Map<BlockPos, BlockState> b = net.indcomplex.construct.Halls.blocks(name);
            if (!r.check(name + " is there", b != null)) continue;
            BlockPos at = id.startsWith("chip") ? o : o.offset(57, 0, 0);
            b.entrySet().stream().sorted(java.util.Comparator.comparingInt(e -> e.getKey().getY())).forEach(e -> { lv.setBlock(at.offset(e.getKey()), e.getValue(), 2 | 16); hall.put(at.offset(e.getKey()), e.getValue()); });
        }
        machine("litho", o.offset(17, 1, 7), MachineType.LITHOGRAPHY_CELL);
        machine("film", o.offset(29, 1, 8), MachineType.PROCESS_CLUSTER);
        machine("pack", o.offset(28, 1, 16), MachineType.ASSEMBLY_TEST_LINE);
        machine("crystal", o.offset(3, 1, 5), MachineType.CRYSTAL_PULLER);
        machine("wafer", o.offset(4, 1, 11), MachineType.WAFER_LINE);
        machine("smt", o.offset(61, 1, 5), MachineType.SMT_LINE);
        machine("pcline", o.offset(73, 1, 5), MachineType.COMPUTER_LINE);
    }

    private void machine(String name, BlockPos at, MachineType t) {
        for (BlockPos p : Multiblock.cells(at, Direction.SOUTH, t)) if (!lv.getBlockState(p).isAir()) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        if (!DevCommands.place(lv, at, Direction.SOUTH, t)) { r.check("placed " + name, false); return; }
        ShopRegistry.touchNow((ProductionMachineBlockEntity) lv.getBlockEntity(at));
        var rec = ShopRegistry.get(r.server).recs.get(lv.dimension().location() + "|" + at.asLong());
        if (rec != null) rec.owner = owner;
        m.put(name, at);
    }
    private ProductionMachineBlockEntity pm(String name) { return m.containsKey(name) && lv.getBlockEntity(m.get(name)) instanceof ProductionMachineBlockEntity b ? b : null; }

    private boolean clear(BlockPos p) { return lv.getBlockState(p).getCollisionShape(lv, p).isEmpty(); }
    /** A free floor cell nearest to this place of the plan. */
    private BlockPos spot(int x, int z) { return spot(o.offset(x, 1, z)); }
    private BlockPos spot(BlockPos want) {
        for (int k = 0; k < 9; k++) for (BlockPos q : BlockPos.betweenClosed(want.offset(-k, 0, -k), want.offset(k, 0, k)))
            if (lv.getBlockState(q).isAir() && lv.getBlockState(q.above()).isAir() && !clear(q.below())) return q.immutable();
        return want;
    }

    // ------------------------------------------------------------------ walking to every shelf of the buildings
    private long worst;
    private void paths(String look) {
        List<BlockPos> all = new ArrayList<>();
        for (int x = (o.getX() - 6) >> 4; x <= (o.getX() + 114) >> 4; x++) for (int z = (o.getZ() - 6) >> 4; z <= (o.getZ() + 46) >> 4; z++)
            for (var be : lv.getChunk(x, z).getBlockEntities().values()) if (be instanceof StorageBE) all.add(be.getBlockPos().immutable());
        IndustrialNpc n = worker("fab_handler", spot(o.offset(20, 1, 9)));
        for (String from : new String[]{"litho", "smt"}) {
            BlockPos f = spot(front(m.get(from)));
            n.moveTo(f.getX() + .5, f.getY(), f.getZ() + .5, 0, 0);
            n.setOnGround(true);
            int ok = 0;
            List<String> bad = new ArrayList<>();
            for (BlockPos p : all) {
                long t0 = System.nanoTime();
                boolean got = WorkerJob.wayTo(n, p);
                worst = Math.max(worst, System.nanoTime() - t0);
                if (got) ok++;
                else bad.add(BuiltInRegistries.BLOCK.getKey(lv.getBlockState(p).getBlock()).getPath() + " " + p.subtract(o).toShortString() + (WorkerJob.standsAt(lv, p).isEmpty() ? " no floor beside" : " no path"));
            }
            r.check(look + ": a path from the " + from + " to every shelf of both buildings (" + ok + " of " + all.size() + ", longest look " + worst / 1000 + " us)", bad.isEmpty(), bad);
            worst = 0;
        }
        clear();
    }
    private BlockPos front(BlockPos at) {
        ProductionMachineBlockEntity b = (ProductionMachineBlockEntity) lv.getBlockEntity(at);
        return Multiblock.cell(at, b.facing(), b.machineType().w / 2, 0, -1);
    }

    // ------------------------------------------------------------------ people, stock, counting
    private IndustrialNpc worker(String role, BlockPos p) {
        IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(lv);
        n.moveTo(p.getX() + .5, p.getY(), p.getZ() + .5, 0, 0);
        CompoundTag t = n.saveWithoutId(new CompoundTag());
        t.putString("Role", role); t.putString("NpcName", role); t.putUUID("Owner", owner); t.putLong("Home", p.asLong()); t.putLong("HiredAt", p.asLong());
        t.putLong("LastPay", net.indcomplex.core.Days.of(lv));
        n.load(t);
        if (FabRole.of(role) != null) { Claim c = FabRole.of(role).plant == FabRole.Plant.COMPUTER ? pc : fab; FabCrew.site(n, c.x0, c.z0, c.x1, c.z1); }
        lv.addFreshEntity(n);
        crew.add(n);
        return n;
    }
    private void four() {
        worker("fab_litho", spot(20, 10)); worker("fab_film", spot(32, 11)); worker("fab_test", spot(31, 19)); worker("fab_crystal", spot(8, 13));
    }
    private BlockPos box(Block b, BlockPos at) {
        BlockState s = b instanceof StorageBlock sb ? sb.cellState(Direction.SOUTH, 0) : b.defaultBlockState();
        lv.setBlock(at, s, 3);
        if (b instanceof StorageBlock) b.setPlacedBy(lv, at, s, null, ItemStack.EMPTY);
        if (b instanceof StorageBlock sb) for (int k = 0; k < sb.cells(); k++) placed.add(sb.cell(at, Direction.SOUTH, k));
        placed.add(at); boxes.add(at);
        Sites.put(lv, at, owner);
        return at;
    }
    private void fill(BlockPos at, Map<String, Integer> what) {
        Container c = (Container) lv.getBlockEntity(at);
        what.forEach((id, n) -> { for (int left = n; left > 0; ) { int k = Math.min(left, item(id).getDefaultMaxStackSize()); for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) { c.setItem(i, new ItemStack(item(id), k)); break; } left -= k; } });
    }
    private int count(String id) {
        Item i = item(id);
        int n = lv.getEntitiesOfClass(ItemEntity.class, area(), e -> e.isAlive() && e.getItem().is(i)).stream().mapToInt(e -> e.getItem().getCount()).sum();
        for (BlockPos b : boxes) if (lv.getBlockEntity(b) instanceof Container c) n += c.countItem(i);
        for (BlockPos b : m.values()) if (lv.getBlockEntity(b) instanceof ProductionMachineBlockEntity x) {
            for (int s = 0; s < x.inv.getSlots(); s++) if (x.inv.getStackInSlot(s).is(i)) n += x.inv.getStackInSlot(s).getCount();
            for (ItemStack s : x.waitingParts()) if (s.is(i)) n += s.getCount();
        }
        for (IndustrialNpc w : crew) if (!w.isRemoved() && w.getMainHandItem().is(i)) n += w.getMainHandItem().getCount();
        return n;
    }
    private void crate() {
        crate = spot(24, 24);
        lv.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (lv.getBlockEntity(crate) instanceof ShipCrateBE c) c.owner = owner;
        placed.add(crate); boxes.add(crate);
    }
    private void order(String id, int n) { order = om().create(owner, Order.MANUAL, -1, "indcomplex:" + id, n); }

    private void clear() {
        for (Order x : om().orders(owner)) if (!x.state.over()) om().cancel(x.id);
        order = null;
        for (IndustrialNpc n : crew) if (!n.isRemoved()) n.discard();
        crew.clear();
        for (BlockPos b : boxes) { if (lv.getBlockEntity(b) instanceof Container c) c.clearContent(); Sites.put(lv, b, null); }
        for (BlockPos b : placed) lv.setBlock(b, hall.getOrDefault(b, Blocks.AIR.defaultBlockState()), 2 | 16);
        boxes.clear(); placed.clear();
        for (String k : m.keySet()) if (pm(k) != null) {
            pm(k).allowOrders();
            if (pm(k).inProcess()) { pm(k).remoteRun(pm(k).jobId(), 1); pm(k).devFinish(); } else pm(k).remoteStop();   // a part in work comes out before the next case
            for (int i = 0; i < pm(k).inv.getSlots(); i++) pm(k).inv.setStackInSlot(i, ItemStack.EMPTY);
        }
        lv.getEntitiesOfClass(ItemEntity.class, area()).forEach(Entity::discard);
        om().forgetStores();
    }

    private String say() {
        StringBuilder b = new StringBuilder(order == null ? "no order" : order.state + ": " + cut(order.note, 160));
        for (IndustrialNpc n : crew) if (!n.isRemoved()) b.append(" | ").append(n.role()).append(' ').append(n.blockPosition().subtract(o).toShortString()).append(": ").append(cut(FabCrew.status(n), 170));
        return b.toString();
    }
    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + ".."; }

    /** Machine time is shortened: a part in work is finished every 2 s. */
    private void until(int ticks, BooleanSupplier done, Runnable then) {
        step(10, () -> {
            if (ticks % 40 == 0) for (String k : m.keySet()) if (pm(k) != null) pm(k).devFinish();
            for (String k : m.keySet()) if (pm(k) != null && pm(k).inProcess() && !busy.contains(k)) busy += k + " ";
            if (done.getAsBoolean() || ticks <= 0) then.run(); else until(ticks - 10, done, then);
        });
    }
    /** Runs until the order is over, then counts: 4 device wafers and nothing of the raw goods gone beyond the recipe. */
    private void finish(String name, int ticks, int sets, Runnable more) {
        Map<String, Integer> had = new LinkedHashMap<>();
        SET.keySet().forEach(k -> had.put(k, count(k)));
        int left0 = ticks;
        int[] used = {0};
        busy = "";
        until(ticks, () -> { used[0] += 10; return order == null || order.state.over(); }, () -> {
            boolean ok = order != null && order.state == Order.State.DONE;
            r.check(name + ": the crew makes the order", ok, (ok ? "in " + used[0] + " ticks" : "machines that worked: " + (busy.isEmpty() ? "none" : busy) + "| " + say()));
            if (ok) {
                StringBuilder off = new StringBuilder();
                for (var e : SET.entrySet()) { int gone = had.get(e.getKey()) - count(e.getKey()), max = e.getValue() * sets; if (gone < 1 || gone > max) off.append(e.getKey()).append(" used ").append(gone).append(", "); }
                int made = count("logic_device_wafer");
                r.check(name + ": every item counted before and after", off.isEmpty() && made == 4 * sets && count("logic_patterned_wafer") == 0, made + " wafers, before " + had + " " + off);
            }
            more.run();
            clear();
            next();
        });
    }

    // ------------------------------------------------------------------ the cases
    private void alone() { crate(); fill(box(Blocks.CHEST, spot(24, 21)), SET); four(); order("logic_device_wafer", 4); finish("no Material Handler, one chest in the room", 9000, 1, () -> {}); }
    private void imported() {
        crate();
        BlockPos c = box(Blocks.CHEST, spot(24, 21));
        fill(c, SET);
        net.minecraft.world.Container in = (net.minecraft.world.Container) lv.getBlockEntity(c);
        for (int i = 0; i < in.getContainerSize(); i++) if (!in.getItem(i).isEmpty()) in.setItem(i, net.indcomplex.managerbuy.Supplies.importsForCheck(in.getItem(i).getItem(), in.getItem(i).getCount()));
        four(); order("logic_device_wafer", 4);
        finish("no Material Handler, bought (marked) goods in the room", 9000, 1, () -> {});
    }
    private void handler() { crate(); fill(box(Blocks.CHEST, spot(24, 21)), SET); four(); worker("fab_handler", spot(24, 19)); order("logic_device_wafer", 4); finish("with a Material Handler", 9000, 1, () -> {}); }

    /** One raw good in each kind of storage: single, wide and tall ones, in a row against a wall, one on top of another. */
    private void kinds() {
        crate();
        String[] ids = {"pallet_rack", "steel_shelving", "bar_stock_rack", "tool_cabinet", "part_bin"};
        List<String> goods = new ArrayList<>(SET.keySet());
        int x = 0;
        BlockPos row = o.offset(4, 1, 30);
        clearRow(row);
        for (int i = 0; i < ids.length; i++) {
            Block b = block(ids[i]);
            fill(box(b, row.offset(x, 0, 0)), Map.of(goods.get(i), SET.get(goods.get(i))));
            x += b instanceof StorageBlock s ? s.width() : 1;
        }
        four(); order("logic_device_wafer", 4);
        finish("goods in a pallet rack, shelving, bar rack, tool cabinet and part bin in one row", 12000, 1, () -> {});
    }
    private void clearRow(BlockPos row) {
        for (BlockPos p : BlockPos.betweenClosed(row.offset(-1, 0, -1), row.offset(13, 4, 2))) { lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32); hall.remove(p); }
        for (BlockPos p : BlockPos.betweenClosed(row.offset(-1, 0, -1), row.offset(13, 4, -1))) lv.setBlock(p, Blocks.STONE.defaultBlockState(), 2 | 16);
        for (BlockPos p : BlockPos.betweenClosed(row.offset(-1, -1, -1), row.offset(13, -1, 2))) if (clear(p)) lv.setBlock(p, Blocks.STONE.defaultBlockState(), 2 | 16);
    }

    /** Each kind alone as the only room for a stack in the hand; and shelving standing on shelving. */
    private void targets() {
        BlockPos row = o.offset(4, 1, 30);
        clearRow(row);
        Deque<String> kinds = new ArrayDeque<>(List.of("pallet_rack", "steel_shelving", "bar_stock_rack", "tool_cabinet", "wall_shelf", "storage_workbench", "part_bin", "stacked"));
        target(kinds, row);
    }
    private void target(Deque<String> kinds, BlockPos row) {
        if (kinds.isEmpty()) { next(); return; }
        String k = kinds.poll();
        crate();
        BlockPos at = row.offset(4, 0, 0);
        if (k.equals("stacked")) { box(block("steel_shelving"), at); Container low = (Container) lv.getBlockEntity(at); for (int i = 0; i < low.getContainerSize(); i++) low.setItem(i, new ItemStack(Blocks.STONE, 64)); at = at.above(2); }
        BlockPos to = box(block(k.equals("stacked") ? "steel_shelving" : k), at);
        IndustrialNpc n = worker("fab_handler", spot(24, 19));
        order("logic_device_wafer", 4);
        n.orderCarry(new ItemStack(item("solder_reel"), 16), null);
        int[] t = {0};
        until(2400, () -> { t[0] += 10; return n.getMainHandItem().isEmpty(); }, () -> {
            int in = lv.getBlockEntity(to) instanceof Container c ? c.countItem(item("solder_reel")) : 0;
            r.check("puts goods away into: " + k, in == 16 && count("solder_reel") == 16, in + " of 16 in " + t[0] + " ticks, " + say());
            clear();
            target(kinds, row);
        });
    }

    private String said = "";
    private void byHand() {
        crate(); fill(box(Blocks.CHEST, spot(24, 21)), SET); four(); worker("fab_handler", spot(24, 19));
        pm("litho").inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[0], new ItemStack(item("solder_reel"), 2));   // a foreign item left in it
        pm("litho").remoteRun("memory_mask_set", -1); pm("litho").startedByPlayer();
        order("logic_device_wafer", 4);
        said = "";
        for (int t = 1200; t < 2400; t += 20) r.after(t, () -> { if (pm("litho") != null && pm("litho").crewNote().startsWith("Your run")) said = pm("litho").crewNote(); });
        finish("a run started by hand waits for stock at the Lithography Cell", 9000, 1, () -> {
            r.check("the foreign goods in that machine are still there", count("solder_reel") == 2, count("solder_reel"));
            r.check("the machine screen says the crew took over", said.startsWith("Your run had no stock"), said);
        });
    }

    private boolean strayed;
    private void twoWorkshops() {
        for (BlockPos p : BlockPos.betweenClosed(far.offset(-10, -1, -10), far.offset(10, -1, 10))) lv.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        machine("far", far, MachineType.LITHOGRAPHY_CELL);
        pm("far").inv.setStackInSlot(ProductionMachineBlockEntity.OUT0, new ItemStack(item("logic_mask_set"), 1));
        crate();
        fill(box(Blocks.CHEST, spot(24, 21)), SET);
        fill(box(block("part_bin"), far.offset(0, 0, 5)), SET);
        four();
        IndustrialNpc h = worker("fab_handler", spot(24, 19)), op = worker("machinist", far.offset(3, 0, 3));
        CompoundTag t = op.saveWithoutId(new CompoundTag()); t.putLong("Machine", far.asLong()); op.load(t);
        order("logic_device_wafer", 4);
        strayed = false;
        int[] ticks = {0};
        Map<String, Integer> there = new LinkedHashMap<>();
        SET.keySet().forEach(k -> there.put(k, ((Container) lv.getBlockEntity(far.offset(0, 0, 5))).countItem(item(k))));
        String[] note = {""};
        until(12000, () -> { ticks[0] += 10; strayed |= h.order.walk() != null && h.order.walk().getX() < o.getX() - 100; return order.state.over(); }, () -> {
            r.check("a second workshop 8,000 blocks away: the carrier is never sent there", !strayed, say());
            r.check("a second workshop 8,000 blocks away: the crew makes the order", order.state == Order.State.DONE, order.state == Order.State.DONE ? "in " + ticks[0] + " ticks" : say());
            r.check("a second workshop 8,000 blocks away: 4 wafers, every item counted", count("logic_device_wafer") == 4, count("logic_device_wafer"));
            // the goods here are used up: a second order needs what lies only at the other place
            order("logic_device_wafer", 4);
            until(200, () -> false, () -> {
                note[0] = order.note;
                r.check("goods only at the other place: the order says where they are", note[0].contains("at your place at") && order.state == Order.State.BLOCKED, order.state + " " + cut(note[0], 400));
            clear();
            m.remove("far");
            for (BlockPos p : BlockPos.betweenClosed(far.offset(-10, -1, -10), far.offset(10, 5, 10))) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            next();
            });
        });
    }

    private void nextDoor() { crate(); fill(box(block("steel_shelving"), spot(o.offset(57 + 12, 1, 20))), SET); four(); worker("fab_handler", spot(24, 19)); order("logic_device_wafer", 4); finish("goods in the Computer Factory next door", 12000, 1, () -> {}); }

    private void unmarked() {
        crate();
        BlockPos c = box(Blocks.CHEST, spot(24, 21));
        fill(c, SET); Sites.put(lv, c, null);
        fab.partners.put(UUID.randomUUID(), "partner");
        four(); order("logic_device_wafer", 4);
        until(400, () -> false, () -> {
            String s = FabCrew.status(crew.get(0));
            r.check("shared land, a chest nobody is on record for: nothing is taken and the worker says what to do", s.contains("/robots mine") && ((Container) lv.getBlockEntity(c)).countItem(item("silicon_wafer")) == 4, s);
            step(45, () -> {
                String over = crew.get(0).getEntityData().get(IndustrialNpc.WAITS), screen = pm("litho").crewNote();
                r.check("the same in one line over his head and on the machine screen", over.contains("/robots mine") && over.equals(screen), over + " / " + screen);
                fab.partners.clear();
                clear(); next();
            });
        });
    }

    private void firstInLine() {
        crate(); fill(box(Blocks.CHEST, spot(24, 21)), SET); four();
        om().create(owner, Order.MANUAL, -1, "indcomplex:logic_chip", 64);
        order("logic_device_wafer", 4);
        busy = "";
        until(3000, () -> busy.contains("litho"), () -> { r.check("an order first in line that lacks parts: the crew still works", busy.contains("litho"), say()); clear(); next(); });
    }

    /** The chest stands behind glass, no way to it. */
    private void walled() {
        crate();
        BlockPos c = box(Blocks.CHEST, spot(24, 21));
        fill(c, SET);
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, 0, -1), c.offset(1, 2, 1))) if (lv.getBlockState(p).isAir()) { lv.setBlock(p, Blocks.GLASS.defaultBlockState(), 3); placed.add(p.immutable()); }
        four(); worker("fab_handler", spot(24, 17)); order("logic_device_wafer", 4);
        finish("a chest walled in", 14000, 1, () -> {});
    }

    private void carrying() { crate(); fill(box(Blocks.CHEST, spot(24, 21)), SET); four(); order("logic_device_wafer", 4); lose(new ArrayDeque<>(List.of("let go", "killed", "unloaded", "restarted", "paused"))); }
    private IndustrialNpc loaded() { return crew.stream().filter(n -> !n.isRemoved() && !n.getMainHandItem().isEmpty()).findFirst().orElse(null); }
    private Map<String, Integer> all() { Map<String, Integer> out = new LinkedHashMap<>(); for (String k : SET.keySet()) out.put(k, count(k)); for (String k : List.of("logic_mask_set", "logic_patterned_wafer", "logic_device_wafer")) out.put(k, count(k)); return out; }
    private void lose(Deque<String> how) {
        if (how.isEmpty()) { finishLost(); return; }
        String k = how.poll();
        until(6000, () -> loaded() != null, () -> {
            IndustrialNpc n = loaded();
            if (!r.check("caught with goods in the hands: " + k, n != null, say())) { clear(); next(); return; }
            Map<String, Integer> before = all();
            String role = n.role();
            switch (k) {
                case "let go" -> n.fire(null);
                case "killed" -> n.kill();
                case "paused" -> { n.setPaused(true); }
                default -> { CompoundTag t = new CompoundTag(); n.saveWithoutId(t); n.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK); IndustrialNpc b = net.indcomplex.world.World.NPC.get().create(lv); b.load(t); lv.addFreshEntity(b); crew.add(b); }
            }
            Map<String, Integer> after = all();
            r.check(k + " with goods in the hands: nothing lost or doubled", before.equals(after), "before " + before + " after " + after);
            if (k.equals("paused")) n.setPaused(false);
            if (k.equals("let go") || k.equals("killed")) worker(role, spot(24, 26));
            // what fell on the floor goes back into the chest, as a player would
            Container c = (Container) lv.getBlockEntity(boxes.get(1));
            for (ItemEntity e : lv.getEntitiesOfClass(ItemEntity.class, area(), Entity::isAlive)) for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) { c.setItem(i, e.getItem().copy()); e.discard(); break; }
            step(60, () -> lose(how));
        });
    }
    private void finishLost() {
        until(9000, () -> order.state.over(), () -> {
            r.check("after all that the order is still finished with exactly 4 wafers", order.state == Order.State.DONE && count("logic_device_wafer") == 4, say());
            clear(); next();
        });
    }

    /** The crews of the other plants: one of them alone, one machine, one chest away from it. */
    private void plant(String name, FabRole.Plant plant, MachineType t, String role) {
        if (t != null) machine(name, o.offset(name.equals("mill") ? 5 : 20, 1, 42), t);
        ProductionMachineBlockEntity be = pm(name);
        if (plant == FabRole.Plant.PHARMA) {   // a clean room: roof and air unit
            for (int x = -1; x <= 4; x++) for (int z = -4; z <= 4; z++) lv.setBlock(be.getBlockPos().offset(x, 5, z), Blocks.GLASS.defaultBlockState(), 2);
            lv.setBlock(be.getBlockPos().offset(-3, 0, 3), BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "gmp_air_unit")).defaultBlockState(), 3);
        }
        Job job = be.jobs().stream().filter(j -> FabCrew.chain(plant).contains(j.id()) && j.insertLevel() == 0 && !j.inputs().isEmpty()
                && Planner.jobsFor(j.result().getItem()).get(0) == j).findFirst().orElse(null);
        if (!r.check(name + ": a job to test with", job != null)) { next(); return; }
        crate();
        BlockPos in = spot(be.getBlockPos().offset(12, 0, name.equals("smt") ? 9 : -2)), chest = box(Blocks.CHEST, in);
        Container c = (Container) lv.getBlockEntity(chest);
        int k = 0;
        for (Job.Input i : job.inputs()) { ItemStack s = i.ingredient().getItems()[0].copy(); for (int left = i.count(); left > 0; left -= s.getMaxStackSize()) c.setItem(k++, s.copyWithCount(Math.min(left, s.getMaxStackSize()))); }
        worker(role, spot(in.offset(2, 0, 0)));
        String out = BuiltInRegistries.ITEM.getKey(job.output().get().asItem()).getPath();
        order(out, job.outCount());
        int[] ticks = {0};
        until(5000, () -> { ticks[0] += 10; return order.state.over(); }, () -> {
            int left = 0;
            for (BlockPos b : List.of(chest, be.getBlockPos())) if (b.equals(chest)) for (int i = 0; i < c.getContainerSize(); i++) left += c.getItem(i).getCount();
            r.check(plant + " crew, no carrier: makes " + job.outCount() + " " + out + " from a chest away from the machine", order.state == Order.State.DONE && count(out) == job.outCount() && left == 0,
                    "in " + ticks[0] + " ticks, there are " + count(out) + ", left in the chest " + left + ", " + say());
            clear();
            next();
        });
    }

    private Planner.Spot spotFor(BlockPos at, String job, Map<Item, Integer> stock) {
        Planner.Spot s = new Planner.Spot();
        s.pos = at; s.type = MachineType.LITHOGRAPHY_CELL; s.reachable = true; s.baseGrade = 1; s.jobs.add(job); s.stock.putAll(stock);
        return s;
    }
    private Order made(int id, String item) { Order x = new Order(); x.id = id; x.owner = owner; x.item = "indcomplex:" + item; x.qty = 1; return x; }
    /** Only the counting: an order at the other place takes goods there, the next order here still has all of its own; and the other way round. */
    private void twoOrders() {
        String a = "memory_mask_set", c = "logic_mask_set";
        BlockPos here = m.get("litho");
        for (boolean farFirst : new boolean[]{true, false}) {
            Map<Item, Integer> one = new HashMap<>(), both = new HashMap<>();
            for (String j : List.of(a, c)) for (Job.Input i : net.indcomplex.machine.Jobs.get(j).inputs()) one.merge(i.ingredient().getItems()[0].getItem(), i.count(), Math::max);
            one.forEach((i, n) -> both.put(i, 2 * n));
            List<Planner.Spot> spots = List.of(spotFor(far, a, one), spotFor(here, c, one));
            Planner.Ledger all = new Planner.Ledger();
            all.stock.putAll(both);
            Yards.Look g = new Yards.Look(om(), lv, owner, spots, null, null, true);
            java.util.Set<BlockPos> used = new java.util.HashSet<>();
            StringBuilder said = new StringBuilder();
            int tasks = 0;
            for (String item : farFirst ? List.of(a, c) : List.of(c, a)) {
                Order x = made(farFirst ? -5 : -6, item);
                g.begin(x, item(item), null, spots);
                Planner.Result p = g.plan(x, item(item), 1, all, spots, used);
                tasks += p.tasks.size();
                said.append(item).append(' ').append(p.tasks.size()).append(' ').append(p.note()).append("; ");
            }
            r.check("two orders, two places, goods for one at each, " + (farFirst ? "the far one" : "this one") + " first: both can be made", tasks == 2, said);
        }
        Item part = item(c);
        List<Planner.Spot> spots = List.of(spotFor(far, a, Map.of(part, 3)), spotFor(here, c, Map.of(part, 1)));
        Yards.Look g = new Yards.Look(om(), lv, owner, spots, null, null, true);
        g.begin(made(-7, c), part, null, spots);
        int n = g.loose(part, -1);
        r.check("finished parts: 1 here and 3 at the other place count as 1 here", n == 1, n);
        next();
    }

    private final List<net.indcomplex.automation.AutomatonEntity> robots = new ArrayList<>();
    private net.indcomplex.automation.AutomatonEntity robot(BlockPos p, BlockPos chest) {
        var a = net.indcomplex.automation.Automation.SHOP_ROBOT.get().create(lv);
        a.moveTo(p.getX() + .5, p.getY(), p.getZ() + .5, 0, 0);
        a.owner = owner; a.posA = chest; a.posB = chest;
        lv.addFreshEntity(a);
        a.startAuto();
        robots.add(a);
        return a;
    }
    private void noRobots() { for (var a : robots) a.discard(); robots.clear(); }

    /** The same second workshop, but a robot on Auto works there, and an old save gave it this order. */
    private void farRobot() {
        for (BlockPos p : BlockPos.betweenClosed(far.offset(-10, -1, -10), far.offset(10, -1, 10))) lv.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        machine("far", far, MachineType.LITHOGRAPHY_CELL);
        crate(); fill(box(Blocks.CHEST, spot(24, 21)), SET);
        BlockPos bin = box(block("part_bin"), far.offset(0, 0, 5));
        fill(bin, SET);
        four();
        var a = robot(far.offset(3, 0, 3), bin);
        order("logic_device_wafer", 4);
        order.bot = a.getUUID();
        boolean[] had = {false};
        int[] t = {0};
        until(12000, () -> { t[0] += 10; had[0] |= t[0] > 200 && a.getUUID().equals(order.bot); return order.state.over(); }, () -> {
            Container c = (Container) lv.getBlockEntity(bin);
            boolean left = SET.entrySet().stream().allMatch(e -> c.countItem(item(e.getKey())) == e.getValue());
            r.check("a robot on Auto at the other place: the order it had is given back and it takes none of here", !had[0], say());
            r.check("a robot on Auto at the other place: the crew here makes the order", order.state == Order.State.DONE, order.state == Order.State.DONE ? "in " + t[0] + " ticks" : say());
            r.check("a robot on Auto at the other place: nothing taken there, 4 wafers here", left && count("logic_device_wafer") == 4, SET.keySet().stream().map(k -> k + " " + c.countItem(item(k))).toList() + " wafers " + count("logic_device_wafer"));
            noRobots(); clear(); m.remove("far");
            for (BlockPos p : BlockPos.betweenClosed(far.offset(-10, -1, -10), far.offset(10, 5, 10))) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            next();
        });
    }

    private void stock(ProductionMachineBlockEntity b, String job) {
        int k = 0;
        for (Job.Input i : net.indcomplex.machine.Jobs.get(job).inputs()) b.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[k++], i.ingredient().getItems()[0].copyWithCount(i.count()));
    }
    private void stuffed(ProductionMachineBlockEntity b) {
        for (int i = 0; i < ProductionMachineBlockEntity.OUT_N; i++) b.inv.setStackInSlot(ProductionMachineBlockEntity.OUT0 + i, new ItemStack(item("solder_reel"), item("solder_reel").getDefaultMaxStackSize()));
    }
    /** A full machine started by hand is needed; one that waits for stock is not. */
    private void fullByHand() {
        crate(); fill(box(Blocks.CHEST, spot(24, 21)), SET); box(Blocks.CHEST, spot(26, 21)); four(); worker("fab_handler", spot(24, 19));
        stuffed(pm("litho"));
        int reels = count("solder_reel");
        stock(pm("litho"), "memory_mask_set");
        pm("litho").remoteRun("memory_mask_set", -1); pm("litho").startedByPlayer();
        pm("pack").remoteRun(pm("pack").jobs().get(0).id(), -1); pm("pack").startedByPlayer();
        order("logic_device_wafer", 4);
        int[] t = {0};
        until(9000, () -> { t[0] += 10; return order.state.over(); }, () -> {
            r.check("a run started by hand with a full output gives the machine to the order", order.state == Order.State.DONE, order.state == Order.State.DONE ? "in " + t[0] + " ticks" : pm("litho").status() + " " + say());
            r.check("what was in that machine is all still there", count("solder_reel") == reels, count("solder_reel") + " of " + reels);
            r.check("a run on a machine no order needs is left alone", pm("pack").playersRun(true) && !pm("pack").crewNote().startsWith("Your run"), pm("pack").crewNote());
            clear(); next();
        });
    }

    /** A robot on Auto, no worker at the machine, a full run started by hand on it. */
    private void nobodyThere() {
        crate();
        BlockPos chest = box(Blocks.CHEST, spot(24, 13));
        fill(chest, SET); box(Blocks.CHEST, spot(26, 13));
        robot(spot(22, 12), chest);
        stuffed(pm("litho"));
        stock(pm("litho"), "memory_mask_set");
        pm("litho").remoteRun("memory_mask_set", -1); pm("litho").startedByPlayer();
        order("logic_mask_set", 1);
        String[] note = {""};
        int[] t = {0};
        until(9000, () -> { t[0] += 10; if (t[0] == 600) note[0] = order.note; return order.state.over(); }, () -> {
            r.check("the order says whose run is on the machine and what it stands still on", note[0].contains("your own run") && note[0].contains("ull"), note[0]);
            r.check("a machine without a worker of its own, full, started by hand: the robot gets it", order.state == Order.State.DONE, order.state == Order.State.DONE ? "in " + t[0] + " ticks" : pm("litho").status() + " " + pm("litho").crewNote() + " | " + say());
            noRobots(); clear(); next();
        });
    }

    private void noRoom() {
        crate();
        BlockPos chest = box(Blocks.CHEST, spot(24, 21));
        fill(chest, SET);
        Container c = (Container) lv.getBlockEntity(chest);
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) c.setItem(i, new ItemStack(Blocks.STONE, 64));
        four();
        IndustrialNpc h = worker("fab_handler", spot(24, 19));
        h.orderCarry(new ItemStack(item("solder_reel"), 16), null);
        order("logic_device_wafer", 4);
        finish("the handler's hands are full and there is no room", 12000, 1, () -> r.check("the goods in his hands are still there", count("solder_reel") == 16, count("solder_reel")));
    }

    private void notHis() {
        crate(); box(Blocks.CHEST, spot(24, 21));
        IndustrialNpc n = worker("fab_litho", spot(20, 10));
        order("steel_plate", 4);
        until(200, () -> false, () -> {
            String s = FabCrew.status(n), note = pm("litho").crewNote();
            r.check("an order of another plant is not what he waits for", !s.contains("order #" + order.id) && !note.contains("order #") && note.contains("No open order"), s + " / " + note);
            n.fire(null);
            step(20, () -> {
                r.check("let go: the line on the machine screen is gone", pm("litho").crewNote().isEmpty(), pm("litho").crewNote());
                IndustrialNpc b = worker("fab_litho", spot(20, 10));
                step(120, () -> {
                    boolean said = !pm("litho").crewNote().isEmpty();
                    b.discard();
                    step(260, () -> { r.check("a worker gone without a word: the line goes away by itself", said && pm("litho").crewNote().isEmpty(), said + " " + pm("litho").crewNote()); clear(); next(); });
                });
            });
        });
    }

    private void busyMachine() {
        crate(); fill(box(Blocks.CHEST, spot(24, 21)), Map.of("mask_blank", 128, "fab_chemicals", 640)); worker("fab_litho", spot(20, 10));
        order("logic_mask_set", 20);
        Order first = order;
        until(6000, () -> pm("litho").inProcess(), () -> {
            order("memory_mask_set", 2);
            step(200, () -> {
                r.check("waiting for a machine: the order says which order has it and how long", order.note.contains("order #" + first.id + " uses it") && order.note.contains("min more"), order.note);
                clear(); next();
            });
        });
    }

    /** The machine is full of odd stacks of one part, its last free place is kept for another: the handler brings that one, not the first again and again. */
    private void lastPlace() {
        crate();
        BlockPos chest = box(Blocks.CHEST, spot(24, 21));
        fill(chest, Map.of("logic_mask_set", 8, "photoresist", 64));
        ItemStack odd = new ItemStack(item("silicon_wafer"), 32);
        odd.set(net.indcomplex.machine.Machines.GRADE.get(), 2);
        Container c = (Container) lv.getBlockEntity(chest);
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) { c.setItem(i, odd); break; }
        for (int i = 0, k = 0; k < 10; k++) {
            ItemStack w = new ItemStack(item("silicon_wafer"));
            w.set(net.indcomplex.machine.Machines.GRADE.get(), 1);
            pm("litho").inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[i++], w);
        }
        worker("fab_litho", spot(20, 10)); worker("fab_handler", spot(24, 19));
        order("logic_patterned_wafer", 32);
        until(12000, () -> order.state.over(), () -> {
            r.check("a machine with one free place left gets the part it lacks, and the order is made", order.state == Order.State.DONE, say());
            r.check("the wafers in it and in the chest are used once", count("silicon_wafer") == 10, count("silicon_wafer"));
            clear(); next();
        });
    }

    private void cannotMake() {
        crate(); four();
        var board = net.indcomplex.economy.ContractBoard.get(r.server);
        var c = new net.indcomplex.economy.ContractBoard.Contract();
        c.id = 990043; c.kind = net.indcomplex.economy.ContractBoard.BID; c.state = net.indcomplex.economy.ContractBoard.S_AWARDED; c.item = "indcomplex:sam_launcher"; c.qty = 2; c.issuer = "check";
        c.winner = owner; c.winBid = 1000; c.deliverBy = net.indcomplex.economy.Bank.now(r.server) + 100000;
        board.contracts.add(c);
        String why = om().cannotMake(owner, c.item), can = om().cannotMake(owner, "indcomplex:logic_device_wafer");
        step(60, () -> {
            r.check("a contract nobody of his can make is not taken as an order, and it says what to buy", om().orders(owner).stream().noneMatch(x -> x.contractId == c.id && !x.state.over())
                    && om().create(owner, Order.BID, c.id, c.item, 2) == null && why.contains("Buy the") && can.isEmpty(), why + " / " + can);
            Item part = net.indcomplex.economy.Prices.item(c.item);
            BlockPos shelf = box(Blocks.CHEST, spot(24, 21));
            net.minecraft.world.Container chest = (net.minecraft.world.Container) lv.getBlockEntity(shelf);
            chest.setItem(0, net.indcomplex.managerbuy.Supplies.importsForCheck(part, 2));
            boolean bought = om().cannotMake(owner, c).isEmpty();
            chest.setItem(0, new ItemStack(part, 1)); chest.setItem(1, new ItemStack(part, 1));
            om().forgetStores();
            String ready = om().cannotMake(owner, c);
            Order ship = om().create(owner, Order.BID, c.id, c.item, 2);
            r.check("with its finished parts lying ready the contract is taken and only shipped, bought ones do not count", !bought && ready.isEmpty() && ship != null, bought + " / " + ready + " / " + ship);
            if (ship != null) om().cancel(ship.id);
            chest.clearContent();
            int rep = net.indcomplex.economy.EconData.get(r.server).rep(owner), pen = net.indcomplex.economy.Contracts.penalty(c);
            String other = net.indcomplex.economy.Contracts.drop(r.server, UUID.randomUUID(), c.id), no = net.indcomplex.economy.Contracts.drop(r.server, owner, c.id), twice = net.indcomplex.economy.Contracts.drop(r.server, owner, c.id);
            int now = net.indcomplex.economy.EconData.get(r.server).rep(owner);
            r.check("drop it: only its winner, once, for the same reputation as too late", !other.isEmpty() && no.isEmpty() && !twice.isEmpty() && pen > 0 && now == rep - pen, other + " " + no + " " + rep + " -> " + now);
            board.contracts.remove(c); board.setDirty();
            clear(); next();
        });
    }

    /** Twenty workers who all want goods behind glass: what one tick of the server costs. */
    private void twenty() {
        crate();
        BlockPos c = box(Blocks.CHEST, spot(24, 21));
        for (int i = 0; i < 12; i++) fill(c, Map.of("mask_blank", 64));
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, 0, -1), c.offset(1, 2, 1))) if (lv.getBlockState(p).isAir()) { lv.setBlock(p, Blocks.GLASS.defaultBlockState(), 3); placed.add(p.immutable()); }
        until(200, () -> false, () -> {
            double quiet = r.server.getAverageTickTimeNanos() / 1e6;
            four();
            for (int i = 0; i < 16; i++) worker("hauler", spot(8 + i * 2, 24));
            order("logic_mask_set", 40);
            until(600, () -> false, () -> {
                double ms = r.server.getAverageTickTimeNanos() / 1e6;
                r.check("20 workers and no way to the chest: under 5 ms more a tick", ms - quiet < 5, String.format(java.util.Locale.ROOT, "%.2f ms, without them %.2f ms", ms, quiet));
                clear(); next();
            });
        });
    }
}
