/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

public final class CampusCheck {
    private CampusCheck() {}
    private static final int SIDE = 48, FLOOR = 224, FLAGS = 2 | 16;

    // ---- 042 ground: for GroundCheck
    /** An order that waits for a yes, over this ground. */
    public static Order waiting(int id, int claim, UUID who, int x0, int z0, int x1, int z1) {
        Order o = new Order();
        o.id = id; o.claimId = claim; o.account = new Account(who, ""); o.state = Order.State.REVIEW;
        o.x0 = x0; o.z0 = z0; o.x1 = x1; o.z1 = z1;
        return o;
    }
    public static void order(net.minecraft.server.MinecraftServer s, Order o, boolean there) {
        if (there) CampusData.get(s).orders.put(o.id, o); else CampusData.get(s).orders.remove(o.id);
    }
    /** A running order may replace its own green from before roofs had a deck, and only that. */
    public static boolean oldGreen(ServerLevel lv, Order o, BlockPos q) {
        BlockState now = lv.getBlockState(q), deck = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        var logs = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        return Work.blocked(lv, o, logs, new Work.Cell(q, deck, false)) && !Work.blocked(lv, o, logs, new Work.Cell(q, deck, false, now));
    }

    public static String reserve(net.minecraft.server.level.ServerPlayer p, int claim, String piece, String firm, int x, int z, long[] price) {
        CampusData d = CampusData.get(p.server);
        var had = new HashSet<>(d.orders.keySet());
        var out = Campus.surveySingle(p, net.indcomplex.property.Claim.Kind.DEED, claim, piece, firm, x, z, 1);
        for (int id : new ArrayList<>(d.orders.keySet())) if (!had.contains(id)) { price[0] = d.orders.get(id).slots.stream().filter(s -> s.kind.equals("building") || s.kind.equals("foundation")).mapToLong(s -> s.price).sum(); price[1] = d.orders.get(id).over; d.orders.remove(id); }
        return out.ok() ? "" : out.say();
    }

    public static void run(Checks.Report r) {
        r.check("builders: the headquarters site preset is read", Presets.get("headquarters_site") != null);
        for (String id : new String[]{"industrial_park", "pharma_campus", "port"}) r.check("builders: preset " + id + " is read", Presets.get(id) != null);
        for (String id : CampusView.SINGLES) r.check("builders: plans for " + id, Catalogue.piece(id) != null);
        for (Preset pre : Presets.all()) {
            int inside = 0;
            String out = "", absent = "", missing = "";
            for (Preset.Part part : pre.pieces()) {
                Catalogue.Piece piece = Catalogue.piece(part.piece());
                if (piece == null) {
                    if (Campus.isBlock(part.piece()) ? Campus.blockPrice(part.piece()) == null : part.piece().equals("med_works")) absent += part.piece() + " ";
                    else if (!Campus.isBlock(part.piece())) missing += part.piece() + " ";
                    continue;
                }
                inside++;
                int[] size = piece.sizes()[Math.min(part.tier(), piece.sizes().length - 1)];
                int w = size[(part.rot() & 1)], d = size[1 - (part.rot() & 1)];
                int ax = part.x() - w / 2, az = part.z() - d / 2;
                if (ax <= CrewRates.SLOPE || az <= CrewRates.SLOPE || ax + w >= pre.w() - CrewRates.SLOPE || az + d >= pre.d() - CrewRates.SLOPE) out += part.piece() + " ";
            }
            r.check("builders: layout " + pre.id() + " has its buildings and they fit inside the fence", inside > 0 && out.isEmpty() && missing.isEmpty(),
                    inside + " pieces, outside: " + out + ", missing: " + missing + ", left out (other lanes): " + absent);
        }
        ServerLevel lv = r.server.overworld();
        BlockPos spawn = lv.getSharedSpawnPos();
        int x0 = spawn.getX() - SIDE / 2, z0 = spawn.getZ() - SIDE / 2;
        for (int x = x0; x < x0 + SIDE; x++) for (int z = z0; z < z0 + SIDE; z++) {
            lv.getChunk(x >> 4, z >> 4);
            for (int y = FLOOR - 16; y < FLOOR + 30; y++) if (!lv.getBlockState(new BlockPos(x, y, z)).isAir()) { r.check("builders: room for the test ground in the air at spawn", false, x + " " + y + " " + z); return; }
        }
        if (Campus.buildingAt(lv, x0, z0, x0 + SIDE, z0 + SIDE)) { r.check("builders: no real order at spawn", false); return; }
        money(r, lv, x0, z0);
        try {
            paidBack(r, lv, x0, z0);
            Result a = order(r, lv, x0, z0, false);
            Result b = order(r, lv, x0, z0, true);
            if (a == null || b == null) return;
            int differ = 0;
            String first = "";
            for (var e : a.blocks.entrySet()) if (b.blocks.get(e.getKey()) != e.getValue() && differ++ == 0) first = e.getKey().toShortString() + " " + e.getValue() + " / " + b.blocks.get(e.getKey());
            r.check("builders: saved and loaded after every step gives the same blocks", differ == 0, differ + " differ " + first);
        } finally {
            clear(lv, x0, z0);
        }
    }

    /** The real buttons with a stand-in player on a test deed: survey, confirm, top up, skip, cancel. No block is changed. */
    private static void money(Checks.Report r, ServerLevel lv, int x0, int z0) {
        if (!Campus.on()) return;
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000035b002");
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(id, "HqBuilder"));
        var server = lv.getServer();
        var land = net.indcomplex.property.PropertyData.get(lv);
        var deed = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, -3502);
        deed.owner = id; deed.x0 = x0; deed.z0 = z0; deed.x1 = x0 + SIDE - 1; deed.z1 = z0 + SIDE - 1;
        land.deeds.add(deed);
        CampusData d = CampusData.get(server);
        long had = net.indcomplex.economy.Bank.balance(p), given = 5_000_000;
        net.indcomplex.economy.Bank.pay(server, id, given, "Self check");
        Order o = null;
        try {
            var out = Campus.surveySingle(p, deed.kind, deed.id, "hq_small", Campus.firms().get(0).id(), x0 + SIDE / 2, z0 + SIDE / 2, 0);
            o = Campus.orderOn(server, deed.kind, deed.id);
            r.check("builders: a survey can be ordered and takes no money", out.ok() && o != null && net.indcomplex.economy.Bank.balance(p) == had + given, out.say());
            if (o == null) return;
            for (int i = 0; i < 400 && o.state == Order.State.SURVEY; i++) Survey.step(new Stepper.Run(lv, true), o);
            r.check("builders: not confirmed before the list was shown", !Campus.confirm(p, o.id, false).ok());
            o.seen = true;
            out = Campus.confirm(p, o.id, false);
            r.check("builders: confirm takes the deposit", out.ok() && net.indcomplex.economy.Bank.balance(p) == had + given - o.siteAccount && o.siteAccount > 0, out.say());
            out = Campus.topUp(p, o.id, -1);
            r.check("builders: paying all leaves the whole price in the site account", out.ok() && o.siteAccount == o.total, out.say());
            out = Campus.skip(p, o.id, o.slots.size() - 1);
            r.check("builders: a building can be skipped", out.ok(), out.say());
            out = Campus.cancel(p, o.id);
            r.check("builders: cancel gives every dollar back", out.ok() && net.indcomplex.economy.Bank.balance(p) == had + given, out.say() + " " + net.indcomplex.economy.Bank.balance(p));
            r.check("builders: nothing is left of a cancelled order on the land", Campus.orderOn(server, deed.kind, deed.id) == null && o.gen.length == 0);
        } catch (Exception e) {
            net.indcomplex.IndComplex.LOG.error("[campus] self check", e);
            r.check("builders: money check has no error", false, e.toString());
        } finally {
            if (o != null) d.orders.remove(o.id);
            d.setDirty();
            land.deeds.remove(deed);
            long extra = net.indcomplex.economy.Bank.balance(p) - had;
            if (extra > 0) net.indcomplex.economy.EconData.get(server).add(id, -extra, "Self check", net.indcomplex.economy.Bank.day(server));
        }
    }

    private static void paidBack(Checks.Report r, ServerLevel lv, int x0, int z0) {
        if (!Campus.on()) return;
        var server = lv.getServer();
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000035b003");
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(id, "HqPayer"));
        var land = net.indcomplex.property.PropertyData.get(lv);
        var deed = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, -3503);
        deed.owner = id; deed.x0 = x0; deed.z0 = z0; deed.x1 = x0 + SIDE - 1; deed.z1 = z0 + SIDE - 1;
        land.deeds.add(deed);
        var bd = net.indcomplex.business.BizData.get(server);
        var biz = new net.indcomplex.business.BizData.Biz();
        biz.id = "selfcheck039"; biz.name = "Self check 039"; biz.balance = 100_000_000L;
        biz.members.put(id, net.indcomplex.business.BizData.OWNER); biz.names.put(id, "HqPayer");
        bd.biz.put(biz.id, biz);
        var ed = net.indcomplex.economy.EconData.get(server);
        CampusData d = CampusData.get(server);
        long own = ed.balance(id);
        Order o = null;
        try {
            for (boolean skip : new boolean[]{true, false}) {
                String run = skip ? "builders: skip of a started building" : "builders: cancel of a started order";
                clear(lv, x0, z0);
                scene(lv, x0, z0);
                bd.payAs.put(id, biz.id);
                long had = biz.balance;
                var out = Campus.surveySingle(p, deed.kind, deed.id, "hq_small", Campus.firms().get(0).id(), x0 + SIDE / 2, z0 + SIDE / 2, 0);
                o = Campus.orderOn(server, deed.kind, deed.id);
                if (o == null) { r.check(run + ": ordered", false, out.say()); return; }
                // the floor is the test platform, not the generator's ground far below it
                o.gen = new int[(o.x1 - o.x0 + 1) * (o.z1 - o.z0 + 1)];
                for (int i = 0; i < o.gen.length; i++) {
                    int w = o.x1 - o.x0 + 1;
                    o.gen[i] = skip ? FLOOR - 1 : hill(o.x0 + i % w - x0, o.z0 + i / w - z0) ? FLOOR + 2 : FLOOR;
                }
                Survey.setFloor(new Stepper.Run(lv, true), o, FLOOR);
                o.cursor = o.gen.length;
                for (int i = 0; i < 50 && o.state == Order.State.SURVEY; i++) Survey.step(new Stepper.Run(lv, true), o);
                o.seen = true;
                if (skip) {
                    out = Campus.confirm(p, o.id, false);
                    r.check("builders: confirm without the tick is refused before any money when the tick is needed",
                            !out.ok() && o.state == Order.State.REVIEW && biz.balance == had, out.say());
                }
                Campus.confirm(p, o.id, skip);
                Campus.topUp(p, o.id, -1);
                Slot base = null;
                for (Slot s : o.slots) if (s.kind.equals("foundation")) base = s;
                for (int i = 0; i < 500 && base.cursor == 0 && o.state == Order.State.ACTIVE; i++) {
                    Stepper.memory(o).sleep = 0;
                    var step = new Stepper.Run(lv, true);
                    step.blocks = 50;
                    Stepper.step(step, o);
                }
                bd.payAs.remove(id);   // the money still goes back where it came from
                long paid = had - biz.balance, spent = o.spent;
                boolean started = base.cursor > 0 && base.state == Slot.State.BUILDING && paid == o.total;
                if (skip) {
                    long back = 0;
                    for (Slot s : o.slots) if (s.kind.equals("building") || s.kind.equals("foundation")) back += Campus.undone(s);
                    out = Campus.skip(p, o.id, o.slots.indexOf(base));
                    boolean now = out.ok() && back > 0 && had - biz.balance == paid - back && o.spent == spent - back;
                    for (int i = 0; i < 50 && o.state == Order.State.ACTIVE; i++) { Stepper.memory(o).sleep = 0; Stepper.step(new Stepper.Run(lv, true), o); }
                    r.check(run + " pays the company back once", started && now && o.state == Order.State.DONE && o.siteAccount == 0
                            && had - biz.balance == o.spent && ed.balance(id) == own, out.say() + " net " + (had - biz.balance) + " spent " + o.spent + " " + o.state);
                } else {
                    long back = Campus.refundable(o);
                    out = Campus.cancel(p, o.id);
                    boolean twice = Campus.cancel(p, o.id).ok();
                    r.check(run + " pays the company back once", started && out.ok() && !twice && back > 0 && had - biz.balance == paid - back
                            && had - biz.balance == o.spent && ed.balance(id) == own, out.say() + " net " + (had - biz.balance) + " spent " + o.spent);
                }
                d.orders.remove(o.id);
                ConstructData cd = ConstructData.get(lv);
                cd.sites.values().removeIf(c -> c.owner.equals(id));
                cd.setDirty();
            }
            clear(lv, x0, z0);
            scene(lv, x0, z0);
            for (int x = x0 + 18; x <= x0 + 30; x++) for (int z = z0 + 18; z <= z0 + 30; z++) for (int y = FLOOR + 1; y <= FLOOR + 2; y++) set(lv, x, y, z, Blocks.STONE);
            bd.payAs.put(id, biz.id);
            long had = biz.balance;
            Campus.surveySingle(p, deed.kind, deed.id, "hq_small", Campus.firms().get(0).id(), x0 + SIDE / 2, z0 + SIDE / 2, 0);
            o = Campus.orderOn(server, deed.kind, deed.id);
            if (o == null) { r.check("builders: an order stopped by natural ground: ordered", false); return; }
            o.gen = new int[(o.x1 - o.x0 + 1) * (o.z1 - o.z0 + 1)];
            java.util.Arrays.fill(o.gen, FLOOR);
            Survey.setFloor(new Stepper.Run(lv, true), o, FLOOR);
            o.cursor = o.gen.length;
            for (int i = 0; i < 50 && o.state == Order.State.SURVEY; i++) Survey.step(new Stepper.Run(lv, true), o);
            o.seen = true;
            Campus.confirm(p, o.id, true);
            o.removeTall = false;
            Campus.topUp(p, o.id, -1);
            run(lv, o);
            String first = o.state + " " + o.waiting;
            var out = Campus.confirm(p, o.id, true);
            run(lv, o);
            r.check("builders: an order stopped by natural ground finishes after the tick, paid once", first.startsWith("ACTIVE " + Stepper.NEEDS_TICK)
                    && out.ok() && o.state == Order.State.DONE && had - biz.balance == o.spent && ed.balance(id) == own, first + " / " + out.say() + " " + o.state);
            d.orders.remove(o.id);
            ConstructData.get(lv).sites.values().removeIf(c -> c.owner.equals(id));
            ConstructData.get(lv).setDirty();
        } finally {
            if (o != null) d.orders.remove(o.id);
            d.setDirty();
            land.deeds.remove(deed);
            bd.biz.remove(biz.id);
            bd.payAs.remove(id);
            bd.setDirty();
            clear(lv, x0, z0);
        }
    }

    private static void run(ServerLevel lv, Order o) {
        for (int i = 0; i < 200 && o.state == Order.State.ACTIVE; i++) {
            Stepper.memory(o).sleep = 0; Stepper.memory(o).retry.clear();
            Stepper.step(new Stepper.Run(lv, true), o);
        }
    }

    private record Result(Map<BlockPos, BlockState> blocks) {}

    private static Map<BlockPos, BlockState> scene(ServerLevel lv, int x0, int z0) {
        for (int x = x0; x < x0 + SIDE; x++) for (int z = z0; z < z0 + SIDE; z++) {
            for (int y = FLOOR - 3; y < FLOOR; y++) set(lv, x, y, z, y == FLOOR - 3 ? Blocks.BEDROCK : Blocks.STONE);
            set(lv, x, FLOOR, z, Blocks.GRASS_BLOCK);
            if (hill(x - x0, z - z0)) for (int y = FLOOR + 1; y <= FLOOR + 2; y++) set(lv, x, y, z, Blocks.STONE);
        }
        // a wild tree
        for (int y = 1; y <= 4; y++) set(lv, x0 + 40, FLOOR + y, z0 + 10, Blocks.OAK_LOG);
        BlockState leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) lv.setBlock(new BlockPos(x0 + 40 + dx, FLOOR + 5, z0 + 10 + dz), leaf, FLAGS);
        List<BlockPos> his = new ArrayList<>();
        for (int x = 6; x <= 15; x++) for (int y = 1; y <= 3; y++) {
            his.add(set(lv, x0 + x, FLOOR + y, z0 + 36, Blocks.OAK_LOG));
            his.add(set(lv, x0 + x, FLOOR + y, z0 + 40, Blocks.DIRT));
        }
        his.add(set(lv, x0 + 40, FLOOR + 1, z0 + 36, Blocks.CHEST));
        his.add(set(lv, x0 + 40, FLOOR + 1, z0 + 40, Blocks.FURNACE));
        his.add(set(lv, x0 + 19, FLOOR + 1, z0 + 17, Blocks.BRICKS));
        if (lv.getBlockEntity(new BlockPos(x0 + 40, FLOOR + 1, z0 + 36)) instanceof Container c) c.setItem(0, new ItemStack(Items.DIAMOND, 7));
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (BlockPos q : his) out.put(q, lv.getBlockState(q));
        return out;
    }
    private static boolean hill(int x, int z) { return x >= 36 && x <= 45 && z >= 18 && z <= 26; }
    private static BlockPos set(ServerLevel lv, int x, int y, int z, net.minecraft.world.level.block.Block b) {
        BlockPos q = new BlockPos(x, y, z);
        lv.setBlock(q, b.defaultBlockState(), FLAGS);
        return q;
    }
    private static void clear(ServerLevel lv, int x0, int z0) {
        for (int y = FLOOR + 29; y >= FLOOR - 16; y--) for (int x = x0; x < x0 + SIDE; x++) for (int z = z0; z < z0 + SIDE; z++) {
            BlockPos q = new BlockPos(x, y, z);
            BlockEntity be = lv.getBlockEntity(q);
            if (be instanceof Container c) c.clearContent();
            if (!lv.getBlockState(q).isAir()) lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
        }
    }

    private static Result order(Checks.Report r, ServerLevel lv, int x0, int z0, boolean reload) {
        String run = reload ? "builders (reloaded): " : "builders: ";
        clear(lv, x0, z0);
        Map<BlockPos, BlockState> his = scene(lv, x0, z0);
        Boat boat = EntityType.BOAT.create(lv);
        boat.moveTo(x0 + 33.5, FLOOR + 1, z0 + 34.5, 0, 0);
        boat.setNoGravity(true);
        lv.addFreshEntity(boat);
        Order o = new Order();
        try {
            Catalogue.Firm f = Campus.firms().get(0);
            o.id = -1; o.firm = f.id(); o.account = new Account(UUID.randomUUID(), "");
            o.x0 = x0; o.z0 = z0; o.x1 = x0 + SIDE - 1; o.z1 = z0 + SIDE - 1;
            o.slots.add(Campus.ground("clear", o.x0, o.z0, o.x1, o.z1));
            o.slots.add(Campus.ground("level", o.x0, o.z0, o.x1, o.z1));
            o.slots.add(Campus.ground("road", x0 + 22, z0 + 29, x0 + 25, z0 + 47));
            o.slots.add(Campus.ground("parking", x0 + 28, z0 + 30, x0 + 37, z0 + 40));
            o.slots.addAll(Campus.building(lv, f, "hq_small", x0 + 24, z0 + 20, 0));
            o.slots.add(Campus.ground("fence", x0 + 2, z0 + 2, x0 + 45, z0 + 45));
            Campus.priceGround(o, f);
            o.gen = new int[SIDE * SIDE];
            for (int i = 0; i < o.gen.length; i++) o.gen[i] = hill(i % SIDE, i / SIDE) ? FLOOR + 2 : FLOOR;
            Survey.setFloor(new Stepper.Run(lv, true), o, FLOOR);
            o.cursor = SIDE * SIDE;
            o.state = Order.State.SURVEY;
            for (int i = 0; i < 50 && o.state == Order.State.SURVEY; i++) {
                Survey.step(new Stepper.Run(lv, true), o);
                if (reload) o = Order.load(o.save());
            }
            r.check(run + "survey finishes and lists what goes", o.state == Order.State.REVIEW && o.removals.containsKey("minecraft:oak_log"), o.state + " " + o.removals);
            long total = o.total;
            r.check(run + "before work all money can come back", total > 0 && total == o.slots.stream().mapToLong(s -> s.price).sum());
            o.state = Order.State.ACTIVE;

            // no money: it says what it waits for and changes nothing
            Stepper.step(new Stepper.Run(lv, true), o);
            r.check(run + "without money it waits and says for what", o.waiting.startsWith("Waiting: stage 1") && o.spent == 0, o.waiting);
            o.siteAccount = total;
            Stepper.memory(o).sleep = 0;

            boolean money = true, chestWaits = false, placed = false, boatWaits = false;
            Set<Stage> seen = EnumSet.noneOf(Stage.class);
            BlockPos inWay = null;   // a cell of the building itself, not of its foundation
            for (int i = 0; i < 3000 && o.state == Order.State.ACTIVE; i++) {
                if (reload) o = Order.load(o.save());
                Stepper.memory(o).sleep = 0;
                Stepper.step(new Stepper.Run(lv, true), o);
                if (o.state != Order.State.ACTIVE) break;
                seen.add(o.stage);
                // the parked boat holds the ground work up and is not touched; then its owner drives it off
                if (!boatWaits && o.slots.stream().anyMatch(w -> w.state == Slot.State.WAITING && w.waiting.contains("in the way of"))) {
                    boatWaits = boat.isAlive() && lv.getBlockState(boat.blockPosition().below()).is(Blocks.GRASS_BLOCK);
                    boat.discard();
                    for (var w : o.slots) if (w.state == Slot.State.WAITING) w.state = Slot.State.PLANNED;
                    o = Order.load(o.save());
                }
                long back = Campus.refundable(o);
                money &= o.spent + o.siteAccount + o.refunded == total && back >= o.siteAccount && back <= total;
                // once the ground is level, a chest is put where the building goes: that piece waits, the fence goes on
                if (!placed && o.slots.get(1).state == Slot.State.DONE) {
                    Slot base = o.slots.get(4), house = o.slots.get(5);
                    Set<BlockPos> under = new HashSet<>();
                    for (var w : Work.cells(Builds.piece(lv, base.piece, base.tier, base.style, base.rot, base.cx, base.cz, base.floorY), true, false)) under.add(w.pos());
                    for (var w : Work.cells(Builds.piece(lv, house.piece, house.tier, house.style, house.rot, house.cx, house.cz, house.floorY), false, false))
                        if (inWay == null && w.pos().getY() == FLOOR + 1 && !w.want().isAir() && !under.contains(w.pos())) inWay = w.pos();
                    lv.setBlock(inWay, Blocks.CHEST.defaultBlockState(), FLAGS);
                    placed = true;
                }
                if (placed && !chestWaits && o.slots.get(6).state == Slot.State.DONE && o.slots.get(5).state == Slot.State.WAITING) {
                    chestWaits = lv.getBlockState(inWay).is(Blocks.CHEST) && o.slots.get(5).waiting.startsWith("Waiting:") && o.slots.get(5).paid == 0
                            && CampusView.order(o).contains("stuck") && o.slots.get(CampusView.order(o).getInt("stuck")).state == Slot.State.WAITING;
                    lv.setBlock(inWay, Blocks.AIR.defaultBlockState(), FLAGS);
                    for (var w : o.slots) if (w.state == Slot.State.WAITING) w.state = Slot.State.PLANNED;
                    o = Order.load(o.save());
                }
            }
            r.check(run + "the order finishes with nobody near", o.state == Order.State.DONE, o.state + " " + o.waiting);
            r.check(run + "every stage was passed", seen.size() >= 5, seen.toString());
            r.check(run + "a chest on the plot makes only that piece wait", chestWaits, "placed " + placed + ", at the spot now " + lv.getBlockState(inWay) + ", building " + o.slots.get(5).state + " " + o.slots.get(5).waiting);
            r.check(run + "every dollar is counted", money && o.spent == total && o.siteAccount == 0 && o.refunded == 0 && Campus.refundable(o) == 0,
                    "spent " + o.spent + " of " + total + " account " + o.siteAccount);
            int lost = 0;
            for (var e : his.entrySet()) if (lv.getBlockState(e.getKey()) != e.getValue()) lost++;
            r.check(run + "log wall, dirt wall, chest, machine and his block still stand", lost == 0, lost + " changed");
            r.check(run + "the chest keeps its items", lv.getBlockEntity(new BlockPos(x0 + 40, FLOOR + 1, z0 + 36)) instanceof Container c && c.getItem(0).getCount() == 7);
            r.check(run + "a parked boat makes the ground work wait and is not touched", boatWaits);
            r.check(run + "the wild tree and the hill are gone", lv.getBlockState(new BlockPos(x0 + 40, FLOOR + 2, z0 + 10)).isAir() && lv.getBlockState(new BlockPos(x0 + 38, FLOOR + 2, z0 + 22)).isAir());
            Slot built = o.slots.get(5);
            r.check(run + "the finished building is a construction record", built.state == Slot.State.DONE && ConstructData.get(lv).sites.containsKey(built.siteId));
            Map<BlockPos, BlockState> blocks = new HashMap<>();
            for (int x = x0; x < x0 + SIDE; x++) for (int z = z0; z < z0 + SIDE; z++) for (int y = FLOOR - 4; y < FLOOR + 14; y++)
                blocks.put(new BlockPos(x, y, z), lv.getBlockState(new BlockPos(x, y, z)));
            return new Result(blocks);
        } catch (Exception e) {
            net.indcomplex.IndComplex.LOG.error("[campus] self check", e);
            r.check(run + "no error", false, e.toString());
            return null;
        } finally {
            ConstructData d = ConstructData.get(lv);
            UUID owner = o.account.player();
            d.sites.values().removeIf(c -> c.owner.equals(owner));
            d.setDirty();
            boat.discard();
        }
    }
}
