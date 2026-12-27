/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.satellite;

import com.mojang.authlib.GameProfile;
import net.indcomplex.IndComplex;
import net.indcomplex.chips.Chips;
import net.indcomplex.core.Checks;
import net.indcomplex.defense.DefItems;
import net.indcomplex.defense.Defense;
import net.indcomplex.defense.LaunchPadBlockEntity;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MakesIndex;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.turnkey.install.Rooms;
import net.indcomplex.vehicles.Forklift;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** /indc check satellite: build all three, set down, carry, break, hand in, and the old rocket counted before and after. */
final class SatelliteCheck {
    private SatelliteCheck() {}
    private static final BlockPos O = new BlockPos(3200, 250, 3000);

    static void register() {
        Checks.add("satellite", SatelliteCheck::run);
        if (!net.neoforged.fml.loading.FMLEnvironment.production) Checks.add("satellite_show", SatelliteCheck::show);
    }

    /** Test pictures, development games only: three stations (empty, half built, done) on a real generator, one without power, and the three satellites. */
    private static void show(Checks.Report r) {
        ServerLevel l = r.server.overworld();
        final int X = 2400;   // clear of the spawn town
        int y = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, X, X);
        var econ = net.indcomplex.economy.EconData.get(r.server);
        for (ServerPlayer p : r.server.getPlayerList().getPlayers()) { econ.rep.put(p.getUUID(), 200); econ.setDirty(); Bank.deposit(p, 500_000, "test pictures"); }
        BlockPos gen = new BlockPos(X - 40, y, X + 20);
        net.indcomplex.power.Power.place(l, gen, Direction.SOUTH, net.indcomplex.power.Gen.GAS);
        if (l.getBlockEntity(gen) instanceof net.indcomplex.power.GeneratorBE g) { g.fuel = g.cap(); g.setChanged(); }
        for (int i = 0; i < 4; i++) {
            BlockPos o = new BlockPos(i == 3 ? X + 140 : X + i * 20, y, X);
            DevCommands.place(l, o, Direction.SOUTH, MachineType.SATELLITE_STATION);
            if (i == 3 && l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) DevCommands.load(be, "gps_satellite");
            if ((i == 1 || i == 2) && l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) {
                DevCommands.load(be, i == 1 ? "comms_satellite" : "gps_satellite");
                if (i == 1) {
                    CompoundTag t = be.saveWithFullMetadata(l.registryAccess());
                    t.putFloat("progress", 2100); t.putInt("total", 3600); t.putBoolean("inProcess", true); t.putInt("status", ProductionMachineBlockEntity.Status.WORKING.ordinal());
                    be.loadWithComponents(t, l.registryAccess());
                } else r.after(60, () -> { be.devFinish(); be.remoteStop(); });
            }
            if (i == 3) continue;
            SatelliteBlock b = (SatelliteBlock) net.minecraft.world.level.block.Block.byItem(item(Satellites.IDS.get(i)));
            BlockPos at = new BlockPos(X + i * 20, y, X + 60);
            l.setBlock(at, b.defaultBlockState(), 3);
            b.setPlacedBy(l, at, b.defaultBlockState(), null, new ItemStack(b));
        }
        r.after(80, () -> { r.check("placed", true); r.done(); });
    }

    private static Item item(String path) { return Prices.item(Prices.ind(path)); }
    private static void chunks(ServerLevel l, boolean on) { for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) l.setChunkForced((O.getX() >> 4) + x, (O.getZ() >> 4) + z, on); }

    private static void run(Checks.Report r) {
        ServerLevel l = r.server.overworld();
        ServerPlayer p = FakePlayerFactory.get(l, new GameProfile(UUID.nameUUIDFromBytes("sat_check".getBytes()), "sat_check"));
        p.setGameMode(GameType.SURVIVAL);
        p.getInventory().clearContent();
        chunks(l, true);
        only(r);
        board(r);
        rooms(r, l);
        r.after(20, () -> { try { placing(r, l, p); station(r, l, p); border(r, l, p); net.indcomplex.space.contracts.OwnSatCheck.run(r, p); forks(r, l, p); oldRocket(r, l, p); handIn(r, p); } catch (Exception ex) { IndComplex.LOG.error("satellite check", ex); r.check("no error", false, ex); } });
        int step = 40;
        for (String id : Satellites.IDS) { build(r, l, id, step); step += 80; }
        r.after(step, () -> {
            for (BlockPos q : BlockPos.betweenClosed(O.offset(-20, -2, -20), O.offset(20, 8, 20))) if (!l.isEmptyBlock(q)) l.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            for (ItemEntity e : l.getEntitiesOfClass(ItemEntity.class, new AABB(O).inflate(30))) e.discard();
            p.getInventory().clearContent();
            chunks(l, false);
            r.done();
        });
    }

    private static void only(Checks.Report r) {
        for (String id : Satellites.IDS) r.check(id + " is built on the station and nowhere else", MakesIndex.machinesFor(item(id)).equals(List.of(MachineType.SATELLITE_STATION)), MakesIndex.machinesFor(item(id)));
        r.check("the old rocket has no job, only its price", Jobs.get("orbital_rocket") == null && Jobs.retired("orbital_rocket") != null && Prices.base(Retired.ROCKET) > 1000, Prices.base(Retired.ROCKET));
        List<String> sold = new ArrayList<>();
        long day = Bank.now(r.server) / ContractBoard.DAY;
        for (String sup : Catalog.suppliers()) for (long d = day; d < day + 20; d++) for (String it : new String[]{Retired.ROCKET, Retired.PAD}) if (Catalog.sells(sup, it, d)) sold.add(sup + " " + it);
        r.check("no shop sells the old rocket or pad", sold.isEmpty(), sold);
        boolean station = false;
        for (String sup : Catalog.suppliers()) for (long d = day; d < day + 20; d++) if (Catalog.sells(sup, "indcomplex:satellite_assembly_station", d)) station = true;
        r.check("a shop sells the station", station);
    }

    private static void board(Checks.Report r) {
        long day = Bank.now(r.server) / ContractBoard.DAY;
        int old = 0, own = 0; long low = Long.MAX_VALUE, high = 0; double worst = 1e9;
        for (int i = 0; i < 40; i++) {
            ContractBoard b = Contracts.scratch(r.server, day + i, 900_000 + i * 1000);
            for (var c : b.contracts) {
                if (Retired.is(c.item)) old++;
                if (!SatOrders.is(c.issuer)) continue;
                own++;
                long each = c.budget / c.qty;
                low = Math.min(low, c.budget); high = Math.max(high, c.budget);
                worst = Math.min(worst, 0.72 * each / parts(Prices.path(c.item)));
                if (c.kind != ContractBoard.BID) own = -9999;
            }
        }
        r.check("no order asks for the old rocket", old == 0, old);
        r.check("one hand-in order from each of the four customers", own == 40 * SatOrders.WANT, own);
        r.check("even the lowest winning bid is over 5 times the parts", worst > 5, String.format("budgets %d to %d, lowest bid / parts %.1f", low, high, worst));
    }
    /** Shop value of what one satellite takes. */
    private static long parts(String id) {
        long v = 0;
        for (Job.Input in : Jobs.get(id).inputs()) v += Prices.base(Prices.idOf(in.ingredient().getItems()[0].getItem())) * in.count();
        return v;
    }

    private static void rooms(Checks.Report r, ServerLevel l) {
        StringBuilder t = new StringBuilder();
        int n = 0;
        for (String piece : new String[]{"aerospace_works", "factory", "complex", "hangar", "warehouse", "launch_heron", "launch_control"})
            for (int style : net.indcomplex.construct.Looks.of(piece).isEmpty() ? List.of(0) : net.indcomplex.construct.Looks.of(piece)) for (var s : Rooms.spots(l, piece, piece.startsWith("launch") ? 0 : 1, style)) if (s.item().endsWith(":satellite_assembly_station")) { t.append(piece).append(" look ").append(style).append(s.auto() ? " no room; " : " at " + s.u() + "," + s.v() + "; "); if (!s.auto()) n++; }
        IndComplex.LOG.info("satellite station places: {}", t);
        int open = 0;
        StringBuilder where = new StringBuilder();
        var hall = net.indcomplex.construct.Catalogue.piece("launch_control");
        for (int style : net.indcomplex.construct.Looks.of("launch_control")) {
            var plan = net.indcomplex.construct.Plans.piece(l, hall, 0, style, 0, 0, 0, 0);
            BlockPos z = net.indcomplex.construct.Plans.world(hall, 0, style, 0, 0, 0, 0, 0, 0, 0);
            for (var s : Rooms.spots(l, "launch_control", 0, style)) if (!s.auto()) for (int x = 0; x < s.w(); x++) for (int d = 0; d < s.d(); d++) {
                boolean roof = false;
                for (int y = s.y() + s.h(); y < 320 && !roof; y++) { var b = plan.blocks.get(z.offset(s.u() + x, y, s.v() + d)); roof = b != null && !b.isAir() && !b.is(Blocks.LIGHT); }
                if (!roof) { open++; where.append(style).append(":").append(s.u() + x).append(",").append(s.v() + d).append(" "); }
            }
        }
        r.check("all of that place is under the roof", open == 0, where);
        r.check("fit out has a place for the station in some buildings", n > 0, t);
        r.check("fit out has a place for it in every look of the launch site's assembly building", !t.toString().replaceAll("(?s)^(.*?)(?=launch_control)", "").contains("no room") && t.indexOf("launch_control") >= 0, t);
    }

    private static int count(ServerPlayer p, String id) { return p.getInventory().countItem(item(id)); }
    private static ItemStack drop(ServerLevel l, String id) {
        ItemStack got = ItemStack.EMPTY; int n = 0;
        for (ItemEntity e : l.getEntitiesOfClass(ItemEntity.class, new AABB(O).inflate(30))) { if (e.getItem().is(item(id))) { got = e.getItem().copy(); n += got.getCount(); } e.discard(); }
        got.setCount(n);
        return got;
    }

    private static void placing(Checks.Report r, ServerLevel l, ServerPlayer p) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) l.setBlock(O.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
        p.moveTo(O.getX() + 0.5, O.getY(), O.getZ() + 3.5, 180, 0);
        for (String id : Satellites.IDS) {
            ItemStack mine = new ItemStack(item(id));
            mine.set(DataComponents.CUSTOM_NAME, Component.literal("No. 7"));
            p.setItemInHand(InteractionHand.MAIN_HAND, mine.copy());
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(O.below()).add(0, 0.5, 0), Direction.UP, O.below(), false);
            p.getMainHandItem().useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, hit));
            boolean stands = SatelliteBlock.base(l, O.above()).equals(O) && l.getBlockState(O).is(l.getBlockState(O.above()).getBlock()) && l.getBlockEntity(O) instanceof SatelliteBlockEntity;
            r.check(id + " stands two blocks tall and left the hand", stands && p.getMainHandItem().isEmpty(), l.getBlockState(O));
            p.setShiftKeyDown(true);
            l.getBlockState(O.above()).useWithoutItem(l, p, new BlockHitResult(Vec3.atCenterOf(O.above()), Direction.SOUTH, O.above(), false));
            p.setShiftKeyDown(false);
            boolean same = false;
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (ItemStack.isSameItemSameComponents(p.getInventory().getItem(i), mine)) same = true;
            r.check(id + " picked up by hand, the same item", same && count(p, id) == 1 && l.isEmptyBlock(O) && l.isEmptyBlock(O.above()));
            p.getInventory().clearContent();
            for (int half = 0; half < 2; half++) {
                SatelliteBlock b = (SatelliteBlock) net.minecraft.world.level.block.Block.byItem(mine.getItem());
                l.setBlock(O, b.defaultBlockState(), 3); b.setPlacedBy(l, O, b.defaultBlockState(), p, mine);
                l.destroyBlock(O.above(half), true, p);
                ItemStack got = drop(l, id);
                r.check(id + " broken at its " + (half == 0 ? "lower" : "upper") + " half drops exactly itself", ItemStack.matches(got, mine) && l.isEmptyBlock(O) && l.isEmptyBlock(O.above()), got);
            }
        }
    }

    private static void station(Checks.Report r, ServerLevel l, ServerPlayer p) throws Exception {
        String id = "indcomplex:satellite_assembly_station", shop = null;
        long day = Bank.day(r.server);
        for (String sup : Catalog.suppliers()) if (shop == null && Catalog.sells(sup, id, day)) shop = sup;
        var d = net.indcomplex.economy.EconData.get(r.server);
        d.rep.put(p.getUUID(), 100);
        if (shop != null) d.meet(p.getUUID(), shop);
        Bank.deposit(p, 500_000, "check");
        long had = Bank.balance(p);
        CompoundTag a = new CompoundTag();
        a.putString("item", id); a.putString("sup", shop == null ? "" : shop); a.putInt("qty", 1);
        var deliver = net.indcomplex.core.Hooks.deliver;
        List<ItemStack> came = new ArrayList<>();
        net.indcomplex.core.Hooks.deliver = (who, stacks, from) -> came.addAll(stacks);
        try {
            var buy = EconNet.class.getDeclaredMethod("doBuy", ServerPlayer.class, CompoundTag.class); buy.setAccessible(true);
            Object res = buy.invoke(null, p, a);
            r.check("the station bought from " + shop, came.size() == 1 && Prices.idOf(came.get(0).getItem()).equals(id) && had - Bank.balance(p) >= 100_000, res + " paid " + (had - Bank.balance(p)));
        } finally { net.indcomplex.core.Hooks.deliver = deliver; }
        if (came.isEmpty()) return;
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) l.setBlock(O.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
        BlockPos post = O.offset(0, 0, -2);
        p.moveTo(O.getX() + 0.5, O.getY(), O.getZ() + 4.5, 180, 0);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(O.below()).add(0, 0.5, 0), Direction.UP, O.below(), false);
        for (boolean room : new boolean[]{false, true}) {
            l.setBlock(post, room ? Blocks.AIR.defaultBlockState() : Blocks.BRICKS.defaultBlockState(), 2);
            p.setItemInHand(InteractionHand.MAIN_HAND, came.get(0).copy());
            p.getMainHandItem().useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, hit));
            boolean up = l.getBlockEntity(O) instanceof ProductionMachineBlockEntity be && be.machineType() == MachineType.SATELLITE_STATION;
            r.check(room ? "with room it stands and left the hand" : "a wall in the way: not placed, wall and station kept", up == room && p.getMainHandItem().isEmpty() == room && (room || l.getBlockState(post).is(Blocks.BRICKS)), l.getBlockState(O).getBlock());
        }
        l.destroyBlock(O, true, p);
        r.check("taken down again: one station back", drop(l, "satellite_assembly_station").getCount() == 1 && l.isEmptyBlock(O.offset(1, 1, -1)));
        p.getInventory().clearContent();
    }

    private static void forks(Checks.Report r, ServerLevel l, ServerPlayer p) throws Exception {
        Forklift f = null;
        for (var t : BuiltInRegistries.ENTITY_TYPE) if (BuiltInRegistries.ENTITY_TYPE.getKey(t).toString().equals("indcomplex:forklift")) f = (Forklift) t.create(l);
        f.setPos(O.getX() + 0.5, O.getY(), O.getZ() + 0.5);
        l.addFreshEntity(f);
        var cell = Forklift.class.getDeclaredMethod("cargoCell"); cell.setAccessible(true);
        var up = Forklift.class.getDeclaredMethod("pickUp", ServerPlayer.class); up.setAccessible(true);
        var down = Forklift.class.getDeclaredMethod("drop", ServerPlayer.class); down.setAccessible(true);
        BlockPos at = (BlockPos) cell.invoke(f);
        ItemStack mine = new ItemStack(DefItems.GPS_SAT.get());
        mine.set(DataComponents.CUSTOM_NAME, Component.literal("No. 9"));
        SatelliteBlock b = (SatelliteBlock) net.minecraft.world.level.block.Block.byItem(mine.getItem());
        l.setBlock(at, b.defaultBlockState(), 3); b.setPlacedBy(l, at, b.defaultBlockState(), p, mine);
        up.invoke(f, p);
        r.check("a forklift lifts a satellite whole", !f.cargo().isAir() && l.isEmptyBlock(at) && l.isEmptyBlock(at.above()) && drop(l, "gps_satellite").isEmpty(), f.cargo());
        l.setBlock(at.above(), Blocks.STONE.defaultBlockState(), 2);
        down.invoke(f, p);
        r.check("it is not set down where the top does not fit", !f.cargo().isAir() && l.isEmptyBlock(at));
        l.setBlock(at.above(), Blocks.AIR.defaultBlockState(), 2);
        down.invoke(f, p);
        r.check("it is set down again with everything", f.cargo().isAir() && l.getBlockEntity(at) instanceof SatelliteBlockEntity be && ItemStack.matches(be.shown(), mine) && SatelliteBlock.base(l, at.above()).equals(at));
        f.discard();
        if (l.getBlockEntity(at) instanceof SatelliteBlockEntity be) be.clearContent();
        l.removeBlock(at, false);
    }

    private static void oldRocket(Checks.Report r, ServerLevel l, ServerPlayer p) {
        var s = r.server;
        long rocket = Retired.value(s, Retired.ROCKET), pad = Retired.value(s, Retired.PAD);
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(DefItems.ORBITAL_ROCKET.get(), 2));
        p.getInventory().add(new ItemStack(Defense.PAD_BLOCK.get()));
        long had = Bank.balance(p);
        Retired.bag(p); Retired.bag(p);
        r.check("two rockets and a pad in the bag are paid once in full", Bank.balance(p) - had == 2 * rocket + pad && p.getInventory().isEmpty(), (Bank.balance(p) - had) + " of " + (2 * rocket + pad));

        ContractBoard b = ContractBoard.get(s);
        var li = new ContractBoard.Listing();
        li.id = b.nextListing++; li.seller = p.getUUID(); li.sellerName = "sat_check"; li.stack = new ItemStack(DefItems.ORBITAL_ROCKET.get()); li.price = 5;
        b.listings.add(li);
        ContractBoard.Contract won = order(b, p, ContractBoard.S_AWARDED), open = order(b, p, ContractBoard.S_BIDDING);
        Order robot = OrderManager.get(s).create(p.getUUID(), Order.MANUAL, -1, Retired.ROCKET, 1);
        had = Bank.balance(p);
        Retired.sweep(s); Retired.sweep(s);
        r.check("a rocket on the market is paid once in full", Bank.balance(p) - had == rocket && !b.listings.contains(li), Bank.balance(p) - had);
        r.check("a won and an open rocket order ask for a satellite, same pay, no penalty", won.item.equals(Retired.INSTEAD) && won.winBid == 90_000 && won.excused.contains(p.getUUID())
                && open.item.equals(Retired.INSTEAD) && open.bids.get(p.getUUID()) == 90_000 && won.deliverBy > Bank.now(s) + 2 * ContractBoard.DAY);
        r.check("the robot order for a rocket stopped", robot == null || robot.state.over(), robot == null ? "none" : robot.state);
        Retired.bag(p);
        r.check("the free satellite waited for him and came once", count(p, "comms_satellite") == 1, count(p, "comms_satellite"));
        had = Bank.balance(p);
        String no = EconNet.checkDeliver(p, won.id), twice = EconNet.checkDeliver(p, won.id);
        r.check("handed in, the won order pays what the rocket would have", no == null && twice != null && Bank.balance(p) - had >= 90_000 && Bank.balance(p) - had < 180_000 && count(p, "comms_satellite") == 0, no + " " + (Bank.balance(p) - had));
        b.contracts.remove(open); b.contracts.remove(won);

        // a rocket already on its way to a customer is paid as agreed
        ContractBoard.Contract sent = order(b, p, ContractBoard.S_AWARDED);
        var ships = net.indcomplex.ship.ShipData.get(s);
        var box = new net.indcomplex.ship.ShipData.Shipment(); box.kind = 1; box.contractId = sent.id; box.owner = p.getUUID();
        ships.list.add(box);
        Retired.board(s);
        boolean kept = sent.item.equals(Retired.ROCKET);
        ships.list.remove(box);
        Retired.board(s); Retired.bag(p);
        r.check("a rocket order in transit is left alone; no longer in transit it changes", kept && sent.item.equals(Retired.INSTEAD) && count(p, "comms_satellite") == 1);
        b.contracts.remove(sent);
        p.getInventory().clearContent();

        // launch orders taken before the update
        var data = Retired.Data.get(s);
        ContractBoard.Contract fly = order(b, p, ContractBoard.S_AWARDED), later = order(b, p, ContractBoard.S_AWARDED);
        for (var c : List.of(fly, later)) { c.kind = ContractBoard.ORBITAL; c.item = Prices.ind("gps_satellite"); }
        later.state = ContractBoard.S_BIDDING; later.winner = null;
        data.began = false;
        Retired.board(s);
        p.getInventory().add(new ItemStack(DefItems.GPS_SAT.get()));
        had = Bank.balance(p);
        boolean free = fly.excused.contains(p.getUUID()) && later.excused.contains(p.getUUID()) && later.kind == ContractBoard.ORBITAL;
        no = EconNet.checkDeliver(p, fly.id);
        r.check("a launch order won before the update can be handed in for its pay, nobody loses reputation", free && no == null && Bank.balance(p) - had >= 90_000 && count(p, "gps_satellite") == 0, no + " " + (Bank.balance(p) - had));
        ContractBoard.Contract fresh = order(b, p, ContractBoard.S_AWARDED); fresh.kind = ContractBoard.ORBITAL; fresh.item = Prices.ind("gps_satellite");
        Retired.board(s);
        r.check("one won later still has to fly", fresh.kind == ContractBoard.ORBITAL && EconNet.checkDeliver(p, fresh.id) != null);
        b.contracts.removeAll(List.of(fly, later, fresh));

        pads(r, l, p, pad, rocket);
        BlockPos at = O.offset(0, 0, -14);
        var st = Defense.PAD_BLOCK.get().defaultBlockState().setValue(MultiblockControllerBlock.FACING, Direction.SOUTH);
        l.setBlock(at, st, 3); Defense.PAD_BLOCK.get().setPlacedBy(l, at, st, null, ItemStack.EMPTY);
        if (l.getBlockEntity(at) instanceof LaunchPadBlockEntity be) {
            be.inv.setStackInSlot(0, new ItemStack(DefItems.ORBITAL_ROCKET.get()));
            be.inv.setStackInSlot(1, new ItemStack(DefItems.RECON_SAT.get()));
            CompoundTag t = be.saveWithFullMetadata(l.registryAccess());
            t.putUUID("starter", p.getUUID());
            be.loadWithComponents(t, l.registryAccess());
            had = Bank.balance(p);
            Retired.pad(l, be);
            Retired.bag(p);
            int left = 0;
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-16, 0, -16), at.offset(16, 1, 13))) if (!l.isEmptyBlock(q)) left++;
            r.check("a loaded old pad: pad and rocket paid, satellite back, nothing left standing", Bank.balance(p) - had == pad + rocket && count(p, "recon_satellite") == 1 && left == 0 && drop(l, "orbital_rocket").isEmpty(),
                    (Bank.balance(p) - had) + " left " + left);
        } else r.check("old pad placed", false);
        p.getInventory().clearContent();
    }
    private static LaunchPadBlockEntity oldPad(ServerLevel l, BlockPos at, UUID starter) {
        var st = Defense.PAD_BLOCK.get().defaultBlockState().setValue(MultiblockControllerBlock.FACING, Direction.SOUTH);
        l.setBlock(at, st, 3); Defense.PAD_BLOCK.get().setPlacedBy(l, at, st, null, ItemStack.EMPTY);
        LaunchPadBlockEntity be = (LaunchPadBlockEntity) l.getBlockEntity(at);
        if (starter != null) {
            CompoundTag t = be.saveWithFullMetadata(l.registryAccess());
            t.putUUID("starter", starter);
            be.loadWithComponents(t, l.registryAccess());
        }
        return be;
    }
    /** Whose pad it is: nobody known, a second one on the same spot, a partner's, the landowner's. */
    private static void pads(Checks.Report r, ServerLevel l, ServerPlayer p, long pad, long rocket) {
        BlockPos at = O.offset(4, 0, -18);
        p.getInventory().clearContent();
        LaunchPadBlockEntity be = oldPad(l, at, null);
        be.inv.setStackInSlot(0, new ItemStack(DefItems.ORBITAL_ROCKET.get()));
        be.inv.setStackInSlot(1, new ItemStack(DefItems.RECON_SAT.get()));
        long had = Bank.balance(p);
        Retired.pad(l, be);
        r.check("a pad nobody is known for stays, with all that is on it", l.getBlockEntity(at) == be && !be.inv.getStackInSlot(0).isEmpty() && !be.inv.getStackInSlot(1).isEmpty() && Bank.balance(p) == had && drop(l, "launch_pad").isEmpty());
        l.getBlockState(at).useWithoutItem(l, p, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        Retired.bag(p);
        r.check("a click by someone who may build there pays it, once", Bank.balance(p) - had == pad + rocket && count(p, "recon_satellite") == 1 && l.isEmptyBlock(at), Bank.balance(p) - had);

        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) l.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 3.5, 180, 0);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Defense.PAD_BLOCK.get()));
        p.getMainHandItem().useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at.below()).add(0, 0.5, 0), Direction.UP, at.below(), false)));
        boolean stood = l.getBlockEntity(at) instanceof LaunchPadBlockEntity;
        had = Bank.balance(p);
        l.getBlockState(at).useWithoutItem(l, p, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        r.check("a second pad set down on a spot that was paid is paid too", stood && Bank.balance(p) - had == pad && l.isEmptyBlock(at), stood + " " + (Bank.balance(p) - had));

        UUID owner = UUID.nameUUIDFromBytes("sat_check_owner".getBytes());
        var land = net.indcomplex.property.PropertyData.get(l);
        var c = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, -9643);
        c.x0 = at.getX() - 2; c.z0 = at.getZ() - 2; c.x1 = at.getX() + 2; c.z1 = at.getZ() + 2; c.owner = owner; c.ownerName = "owner";
        c.partners.put(p.getUUID(), "sat_check");
        land.deeds.add(c);
        var econ = net.indcomplex.economy.EconData.get(r.server);
        try {
            for (boolean partner : new boolean[]{true, false}) {
                net.indcomplex.satellite.Retired.Data.get(r.server).pads.clear();
                be = oldPad(l, at, partner ? p.getUUID() : null);
                had = Bank.balance(p); long his = econ.balance(owner);
                Retired.pad(l, be);
                long mine = Bank.balance(p) - had, theirs = econ.balance(owner) - his;
                r.check(partner ? "a partner's pad pays the partner, not the landowner" : "a pad on owned land with no launch pays the owner, also offline", mine == (partner ? pad : 0) && theirs == (partner ? 0 : pad), mine + " / " + theirs);
            }
        } finally { land.deeds.remove(c); }
        p.getInventory().clearContent();
    }

    /** No part of a big machine on a neighbour's land. */
    private static void border(Checks.Report r, ServerLevel l, ServerPlayer p) {
        var land = net.indcomplex.property.PropertyData.get(l);
        var c = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, -9644);
        c.x0 = O.getX() + 3; c.z0 = O.getZ() - 8; c.x1 = O.getX() + 9; c.z1 = O.getZ() + 8; c.owner = UUID.nameUUIDFromBytes("sat_check_owner".getBytes()); c.ownerName = "owner";
        land.deeds.add(c);
        try {
            p.moveTo(O.getX() + 0.5, O.getY(), O.getZ() + 4.5, 180, 0);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("satellite_assembly_station")));
            p.getMainHandItem().useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(O.below()).add(0, 0.5, 0), Direction.UP, O.below(), false)));
            r.check("a station that would reach over the border is not placed and stays in the hand", l.isEmptyBlock(O) && l.isEmptyBlock(O.offset(3, 0, 0)) && p.getMainHandItem().getCount() == 1, l.getBlockState(O).getBlock());
        } finally { land.deeds.remove(c); }
        p.getInventory().clearContent();
    }

    private static ContractBoard.Contract order(ContractBoard b, ServerPlayer p, int state) {
        var c = new ContractBoard.Contract();
        c.id = b.nextId++; c.kind = ContractBoard.BID; c.qty = 1; c.minGrade = -1; c.tier = 4; c.state = state; c.issuer = "orbital_launch_services"; c.item = Retired.ROCKET;
        c.budget = 100_000; c.closeAt = Bank.now(p.server) + ContractBoard.DAY; c.deliverBy = Bank.now(p.server) + 10;
        c.bids.put(p.getUUID(), 90_000L);
        if (state == ContractBoard.S_AWARDED) { c.winner = p.getUUID(); c.winnerName = "sat_check"; c.winBid = 90_000; }
        b.contracts.add(c);
        return c;
    }

    private static void handIn(Checks.Report r, ServerPlayer p) {
        ContractBoard b = ContractBoard.get(r.server);
        var c = new ContractBoard.Contract();
        c.id = b.nextId++; c.kind = ContractBoard.BID; c.qty = 2; c.minGrade = -1; c.tier = 3; c.issuer = "lumen_relay"; c.item = Retired.INSTEAD; c.budget = 50_000;
        c.closeAt = Bank.now(r.server) + ContractBoard.DAY; c.deliverBy = c.closeAt + ContractBoard.DAY;
        String need = SatOrders.need(r.server, p, c);
        r.check("without the station the order says what it needs", need.contains("Satellite Assembly Station") && need.contains("120,000"), need);
        c.state = ContractBoard.S_AWARDED; c.winner = p.getUUID(); c.winnerName = "sat_check"; c.winBid = 40_000;
        b.contracts.add(c);
        p.getInventory().add(new ItemStack(DefItems.COMMS_SAT.get()));
        long had = Bank.balance(p);
        String one = EconNet.checkDeliver(p, c.id);
        r.check("one of two is not enough and nothing is taken", one != null && count(p, "comms_satellite") == 1 && Bank.balance(p) == had, one);
        p.getInventory().add(new ItemStack(DefItems.COMMS_SAT.get()));
        String two = EconNet.checkDeliver(p, c.id), again = EconNet.checkDeliver(p, c.id);
        r.check("two satellites handed in, paid once", two == null && again != null && count(p, "comms_satellite") == 0 && Bank.balance(p) - had >= 40_000 && Bank.balance(p) - had < 80_000, two + " " + (Bank.balance(p) - had));
        b.contracts.remove(c);
        b.setDirty();
    }

    private static void build(Checks.Report r, ServerLevel l, String id, int step) {
        BlockPos o = O.offset(0, 0, 10);
        Job j = Jobs.get(id);
        boolean[] was = new boolean[1];
        r.after(step, () -> {
            r.check(id + ": no power line, no start", Satellites.held(l, o, MachineType.SATELLITE_STATION) == ProductionMachineBlockEntity.Status.NO_POWER);
            was[0] = Chips.powerForCheck(true);
            r.check(id + ": the station stands", DevCommands.place(l, o, Direction.SOUTH, MachineType.SATELLITE_STATION));
            if (l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) {
                DevCommands.load(be, id);
                for (int i : ProductionMachineBlockEntity.STOCK) be.inv.setStackInSlot(i, ItemStack.EMPTY);
                int n = 0;
                for (Job.Input in : j.inputs()) for (int left = in.count(); left > 0; n++) {
                    ItemStack st = in.ingredient().getItems()[0].copyWithCount(1);
                    st.setCount(Math.min(left, st.getMaxStackSize())); left -= st.getCount();
                    be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[n], st);
                }
            }
        });
        r.after(step + 8, () -> {   // a restart in the middle: the machine as it is saved, taken away and put back
            if (!(l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be)) return;
            float before = be.progressTicks();
            r.check(id + ": building", be.status() == ProductionMachineBlockEntity.Status.WORKING && before > 0, be.status() + " " + before);
            CompoundTag t = be.saveWithFullMetadata(l.registryAccess());
            for (int i = 0; i < be.inv.getSlots(); i++) be.inv.setStackInSlot(i, ItemStack.EMPTY);
            DevCommands.place(l, o, Direction.SOUTH, MachineType.SATELLITE_STATION);
            if (l.getBlockEntity(o) instanceof ProductionMachineBlockEntity next) {
                next.loadWithComponents(t, l.registryAccess());
                r.check(id + ": after a restart it is as far as before", next.progressTicks() == before, next.progressTicks());
            }
        });
        r.after(step + 9, () -> Chips.powerForCheck(false));
        float[] at = new float[1];
        r.after(step + 30, () -> {
            if (!(l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be)) return;
            at[0] = be.progressTicks();
            r.check(id + ": power gone in the middle, it says so", be.status() == ProductionMachineBlockEntity.Status.NO_POWER, be.status());
        });
        r.after(step + 38, () -> {
            if (l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) r.check(id + ": it waits where it was", at[0] > 0 && be.progressTicks() == at[0], at[0] + " " + be.progressTicks());
            Chips.powerForCheck(true);
        });
        r.after(step + 64, () -> { if (l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) r.check(id + ": power back, it goes on", be.progressTicks() > at[0] && be.status() == ProductionMachineBlockEntity.Status.WORKING, be.status()); });
        r.after(step + 66, () -> { if (l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) be.devFinish(); });
        r.after(step + 72, () -> {
            Chips.powerForCheck(was[0]);
            if (!(l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be)) { r.check(id + ": station still there", false); return; }
            int made = 0, rest = 0;
            for (int i = 0; i < ProductionMachineBlockEntity.SLOTS; i++) {
                ItemStack st = be.inv.getStackInSlot(i);
                if (st.is(item(id))) made += st.getCount(); else if (java.util.stream.IntStream.of(ProductionMachineBlockEntity.STOCK).anyMatch(k -> be.inv.getStackInSlot(k) == st && !st.isEmpty())) rest += st.getCount();
            }
            r.check(id + ": one satellite, every part used", made == 1 && rest == 0, made + " made, " + rest + " parts left, " + be.status() + ", parts worth " + parts(id) + ", price " + Prices.base(Prices.ind(id)));
            be.remoteStop();
            for (int i = 0; i < ProductionMachineBlockEntity.SLOTS; i++) be.inv.setStackInSlot(i, ItemStack.EMPTY);
            l.removeBlock(o, false);
        });
    }
}
