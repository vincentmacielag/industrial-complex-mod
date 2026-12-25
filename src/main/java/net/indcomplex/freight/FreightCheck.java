/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.freight;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.EconData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.ShipData;
import net.indcomplex.traffic.TrafficVehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * "/indc check freight": no player needed. It lays a small stone yard high in the air over empty ground far from spawn, runs real
 * shows there and takes everything away again. A shipment and a full chest must come out of it exactly as they went in.
 */
final class FreightCheck {
    private static final int Y = 220, W = 80, D = 28;

    private final Checks.Report r;
    private final ServerLevel lv;
    private int x0, z0;
    private final List<int[]> forced = new ArrayList<>();
    private BlockPos crate;
    private final UUID owner = UUID.nameUUIDFromBytes("indc_freight_check".getBytes());
    private ShipData.Shipment shipment;
    private String shipmentBefore = "";
    private Show show;
    private boolean sawTruck, sawDriver, sawBox, sawStop, hitTried, boarded;
    private float truckHp;
    private int ticks, visit;
    private Map<UUID, Long> money;
    private static final long PURSE = 12_345L;

    private FreightCheck(Checks.Report r) { this.r = r; this.lv = r.server.overworld(); }

    static void run(Checks.Report r) {
        if (!Freight.SHOWS.isEmpty()) { r.check("no show is running when the check starts (run it again in two minutes)", false); r.done(); return; }
        if (!Lanes.on("freight")) { r.check("delivery trucks are switched off on this server, nothing to run", true); r.done(); return; }
        new FreightCheck(r).begin();
    }

    private void begin() {
        BlockPos spawn = lv.getSharedSpawnPos();
        PropertyData pd = PropertyData.get(lv);
        x0 = spawn.getX() + 1500; z0 = spawn.getZ() + 1500;
        for (int tries = 0; tries < 8; tries++) {
            boolean free = true;
            for (int x = x0 - 8; free && x < x0 + W + 8; x += 4) for (int z = z0 - 8; free && z < z0 + D + 8; z += 4) free = pd.claimAt(x, z) == null;
            if (free) break;
            x0 += 400;
        }
        for (int cx = (x0 - 32) >> 4; cx <= (x0 + W + 32) >> 4; cx++)
            for (int cz = (z0 - 32) >> 4; cz <= (z0 + D + 32) >> 4; cz++) if (lv.setChunkForced(cx, cz, true)) forced.add(new int[]{cx, cz});
        waitForChunks(0);
    }

    private void waitForChunks(int n) {
        boolean ready = true;
        for (int x = x0; x <= x0 + W; x += 16) for (int z = z0; z <= z0 + D; z += 14) ready &= lv.isPositionEntityTicking(new BlockPos(x, Y, z));
        if (ready) { build(); return; }
        if (n > 120) { r.check("the test ground loaded", false); finish(); return; }
        r.after(10, () -> waitForChunks(n + 1));
    }

    private void set(int x, int y, int z, BlockState s) { lv.setBlock(new BlockPos(x0 + x, y, z0 + z), s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); }

    private boolean built;

    private void build() {
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) for (int y = Y; y <= Y + 7; y++)
            if (!lv.getBlockState(new BlockPos(x0 + x, y, z0 + z)).isAir()) { r.check("the test place is empty air", false, (x0 + x) + " " + y + " " + (z0 + z)); finish(); return; }
        built = true;
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) set(x, Y, z, Blocks.STONE.defaultBlockState());
        crate = new BlockPos(x0 + 40, Y + 1, z0 + 6);
        lv.setBlock(crate, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        if (lv.getBlockEntity(crate) instanceof ChestBlockEntity c) c.setItem(0, new ItemStack(Items.IRON_INGOT, 10));
        r.after(20, this::paths);
    }

    private void paths() {
        Path p = new Path(lv, (x, z) -> false);
        r.check("open yard: the truck can stand", p.ok(x0 + 40, Y + 1, z0 + 16));
        set(20, Y + 6, 16, Blocks.STONE.defaultBlockState());
        r.check("under a roof: the truck can not stand", !new Path(lv, (x, z) -> false).ok(x0 + 20, Y + 1, z0 + 16));
        set(20, Y + 6, 16, Blocks.AIR.defaultBlockState());
        int shutX = x0 + 10;
        r.check("a closed column (another player's claim) keeps the truck out", !new Path(lv, (x, z) -> x == shutX).ok(shutX + 1, Y + 1, z0 + 16));
        for (int z = 12; z < 20; z++) for (int x = 60; x < 68; x++) set(x, Y + 1, z, Blocks.STONE.defaultBlockState());
        r.check("a step of one block is climbed", new Path(lv, (x, z) -> false).stand(x0 + 63, Y + 1, z0 + 16) == Y + 2);
        for (int z = 12; z < 20; z++) for (int x = 60; x < 68; x++) set(x, Y + 2, z, Blocks.STONE.defaultBlockState());
        r.check("a step of two blocks is not climbed", new Path(lv, (x, z) -> false).stand(x0 + 63, Y + 1, z0 + 16) == Integer.MIN_VALUE);
        for (int z = 12; z < 20; z++) for (int x = 60; x < 68; x++) { set(x, Y + 1, z, Blocks.AIR.defaultBlockState()); set(x, Y + 2, z, Blocks.AIR.defaultBlockState()); }

        Claim owned = null;
        PropertyData pd = PropertyData.get(lv);
        for (Claim c : pd.lots.values()) if (c.owner != null) { owned = c; break; }
        if (owned == null) for (Claim c : pd.deeds) if (c.owner != null) { owned = c; break; }
        if (owned != null) {
            r.check("an owned lot is closed to a stranger's truck", Freight.foreign(lv, owner, owned.x0, owned.z0));
            r.check("an owned lot is open to its owner's truck", !Freight.foreign(lv, owned.owner, owned.x0, owned.z0));
        }

        // a shipment of the kind nothing moves on its own (waiting at the depot), to see that the shows leave it alone
        ShipData d = ShipData.get(r.server);
        shipment = new ShipData.Shipment();
        shipment.id = d.nextId++; shipment.stage = ShipData.HELD; shipment.owner = owner; shipment.ownerName = "freight check";
        shipment.method = "truck"; shipment.title = "freight check"; shipment.eta = 12345; shipment.fee = 77; shipment.value = 999;
        shipment.items.add(new ItemStack(Items.IRON_INGOT, 64));
        d.list.add(shipment); d.setDirty();
        shipmentBefore = shipmentText();

        // every account that exists now, and one for the made-up owner: the shows must not move a cent
        EconData econ = EconData.get(r.server);
        econ.bal.put(owner, PURSE); econ.setDirty();
        money = new HashMap<>(econ.bal);
        hooks();

        visit = 1;
        show = Freight.request(lv, owner, crate, 1, false, true);
        Show again = Freight.request(lv, owner, crate.east(3), 2, false, true);
        r.check("a second shipment at the same spot joins the same show", show != null && show == again && Freight.SHOWS.size() == 1 && show.boxes == 3, Freight.SHOWS.size());
        if (show == null) { finish(); return; }
        ticks = 0;
        watch();
    }

    /** the two calls shipping really makes, without the player who would have to stand near */
    private void hooks() {
        Freight.noPlayerNeeded = true;
        try {
            for (String m : new String[]{"truck", "train", "ship"}) {
                Freight.leaving(lv, null, m, 130, crate);
                r.check("goods leaving by " + m + " bring a truck with 3 boxes", Freight.SHOWS.size() == 1 && !Freight.SHOWS.get(0).delivery && Freight.SHOWS.get(0).boxes == 3, Freight.SHOWS.size());
                Freight.clear();
                Freight.arrived(lv, null, m, 1, crate);
                r.check("a delivery by " + m + " brings a truck with 1 box", Freight.SHOWS.size() == 1 && Freight.SHOWS.get(0).delivery && Freight.SHOWS.get(0).boxes == 1, Freight.SHOWS.size());
                Freight.clear();
            }
            Freight.leaving(lv, null, "drone", 64, crate);
            Freight.arrived(lv, null, "heli", 64, crate);
            r.check("a drone or helicopter shipment brings no truck", Freight.SHOWS.isEmpty(), Freight.SHOWS.size());
        } finally {
            Freight.noPlayerNeeded = false;
            Freight.clear();
        }
    }

    private String shipmentText() {
        ShipData d = ShipData.get(r.server);
        CompoundTag all = d.save(new CompoundTag(), lv.registryAccess());
        for (Tag t : all.getList("list", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getInt("id") == shipment.id) return t.toString();
        return "gone";
    }

    private void watch() {
        ticks += 2;
        Show s = show;
        if (s.truck != null) {
            sawTruck |= s.truck.isAlive() && s.truck.getId() != 0;
            if (s.phase == Show.UNLOAD) {
                sawStop |= s.truck.position().distanceTo(s.spot()) < 1.5;
                if (!hitTried) {
                    hitTried = true;
                    truckHp = s.truck.health();
                    s.truck.hurt(lv.damageSources().generic(), 500f);
                    r.check("the show truck takes no damage", s.truck.isAlive() && s.truck.health() == truckHp);
                    boarded = !s.truck.getPassengers().isEmpty();
                }
            }
        }
        if (s.driver != null) {
            if (!sawDriver) {
                s.driver.hurt(lv.damageSources().generic(), 500f);
                r.check("the driver takes no damage", s.driver.isAlive() && s.driver.getHealth() == s.driver.getMaxHealth());
            }
            sawDriver = true;
        }
        if (s.box != null) sawBox |= s.box.isAlive() && lv.getEntity(s.box.getUUID()) != null;
        if (s.phase != Show.DONE && ticks < Show.DEADLINE + 40) { r.after(2, this::watch); return; }
        r.check("the truck drove in", sawTruck, s.why);
        r.check("it stopped at its parking place", sawStop, s.why);
        r.check("the driver got out", sawDriver, s.why);
        r.check("a box was carried and could be seen", sawBox, s.why);
        r.check("nobody sits in the truck", !boarded);
        r.check("it drove off and finished by itself", s.phase == Show.DONE && s.why.isEmpty(), s.phase + " " + s.why);
        r.check("the whole visit took under 75 seconds", ticks < 20 * 75, ticks / 20 + " s");
        r.after(5, this::second);
    }

    private void second() {
        r.check("nothing of the show is left", leftovers() == 0, leftovers());
        visit = 2;
        show = Freight.request(lv, owner, crate, 2, true, true);
        if (show == null) { r.check("a delivery show starts", false); finish(); return; }
        ticks = 0;
        awaitDriver();
    }

    private void awaitDriver() {
        ticks += 2;
        if (show.driver != null && show.truck != null) {
            show.truck.discard();   // as "/traffic clear" would
            r.after(10, () -> {
                r.check("truck removed mid-show: driver, boxes and the slot are cleared", leftovers() == 0 && Freight.SHOWS.isEmpty(), leftovers() + " entities, " + Freight.SHOWS.size() + " shows");
                walled();
            });
            return;
        }
        if (show.phase == Show.DONE || ticks > 20 * 60) { r.check("a delivery show reaches the unloading", false, show.why); walled(); return; }
        r.after(2, this::awaitDriver);
    }

    private void walled() {
        // a yard too small to drive in from 22 blocks away
        for (int x = 30; x <= 50; x++) for (int z = 0; z <= 18; z++) if (x == 30 || x == 50 || z == 18) for (int y = 1; y <= 2; y++) set(x, Y + y, z, Blocks.STONE_BRICKS.defaultBlockState());
        visit = 3;
        show = Freight.request(lv, owner, crate, 1, false, true);
        if (show == null) { finish(); return; }
        ticks = 0;
        awaitNoWay();
    }

    private void awaitNoWay() {
        ticks += 2;
        if (show.truck == null && show.phase != Show.DONE && ticks < 20 * 60) { r.after(2, this::awaitNoWay); return; }
        r.check("walled in: no truck comes", show.truck == null && show.phase == Show.DONE && show.why.startsWith("no "), show.phase + " " + show.why);
        show.end("check");
        r.check("a full export dock lifts a crate", DockShow.start(lv, crate) && DockShow.running() == 1);
        r.after(120, () -> {
            r.check("the lifted crate is gone again", DockShow.running() == 0 && leftovers() == 0, leftovers());
            finish();
        });
    }

    private int leftovers() {
        int n = 0;
        for (Entity e : lv.getEntities((Entity) null, new AABB(x0 - 16, Y - 8, z0 - 16, x0 + W + 16, Y + 16, z0 + D + 16),
                e -> e.getTags().contains(Freight.TAG) || e instanceof TrafficVehicle || e instanceof ItemEntity)) if (!e.isRemoved()) n++;
        return n;
    }

    private void finish() {
        try {
            if (visit > 0) {
                Entity stale = net.minecraft.world.entity.EntityType.ARMOR_STAND.create(lv);
                stale.addTag(Freight.TAG);
                stale.moveTo(Vec3.atBottomCenterOf(crate.above(2)));
                r.check("a prop left over from a crash is not let back in", !lv.addFreshEntity(stale));
                r.check("the shipment is exactly as before (items, fee, arrival time)", shipmentBefore.equals(shipmentText()), shipmentText());
                r.check("the chest beside the truck still holds its 10 iron ingots", lv.getBlockEntity(crate) instanceof ChestBlockEntity c
                        && c.getItem(0).is(Items.IRON_INGOT) && c.getItem(0).getCount() == 10 && c.countItem(Items.IRON_INGOT) == 10);
                Map<UUID, Long> now = EconData.get(r.server).bal;
                r.check("no account gained or lost money", money.entrySet().stream().allMatch(e -> e.getValue().equals(now.get(e.getKey()))));
                r.check("no items on the floor and no show entity left", leftovers() == 0, leftovers());
            }
        } finally {
            Freight.clear();
            if (money != null) { EconData econ = EconData.get(r.server); econ.bal.remove(owner); econ.setDirty(); }
            if (shipment != null) { ShipData d = ShipData.get(r.server); d.list.remove(shipment); d.setDirty(); }
            if (built) {
                if (lv.getBlockEntity(crate) instanceof ChestBlockEntity c) c.clearContent();
                for (int y = Y + 7; y >= Y; y--) for (int x = 0; x < W; x++) for (int z = 0; z < D; z++)
                    if (!lv.getBlockState(new BlockPos(x0 + x, y, z0 + z)).isAir()) set(x, y, z, Blocks.AIR.defaultBlockState());
            }
            for (int[] c : forced) lv.setChunkForced(c[0], c[1], false);
            r.done();
        }
    }
}
