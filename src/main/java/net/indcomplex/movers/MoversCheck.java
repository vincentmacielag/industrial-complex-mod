/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.movers;

import net.indcomplex.automation.Automation;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.automation.RobotArmBE;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.storage.Storage;
import net.indcomplex.storage.StorageBE;
import net.indcomplex.storage.StorageBlock;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.World;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** /indc check tools, movers part: two test buildings in the sky, a move there and back, cut short on purpose, then cleaned away. */
final class MoversCheck {
    private static final int Y = 200, AX = 4000, BX = 4064, Z = 4000, SIZE = 20;

    private MoversCheck() {}

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        forced(lv, true);
        r.after(100, () -> {
            MinecraftServer s = r.server;
            UUID who = UUID.randomUUID();
            Claim a = claim(who, 900001, AX), b = claim(who, 900002, BX);
            PropertyData d = PropertyData.get(lv);
            try {
                d.exts.add(a); d.exts.add(b);
                EconData.get(s).add(who, 100_000, "movers check", 0);
                floor(lv, a); floor(lv, b);
                test(r, s, lv, who, a, b);
            } finally {
                Tx.testStop = 0;
                clear(lv, a); clear(lv, b);
                d.exts.remove(a); d.exts.remove(b);
                CompoundTag st = Store.state(s);
                Store.jobs(st).removeIf(t -> ((CompoundTag) t).getUUID("hirer").equals(who));
                Store.truck(st).removeIf(t -> ((CompoundTag) t).getUUID("hirer").equals(who));
                try { Store.write(s, Store.root(s)); } catch (java.io.IOException e) { r.check("movers: test cleanup written", false, e); }
                EconData.get(s).add(who, -EconData.get(s).balance(who), "movers check done", 0);
                forced(lv, false);
                net.indcomplex.metrology.MetroCheck.run(r);
                r.done();
            }
        });
    }

    private static void forced(ServerLevel lv, boolean on) {
        for (int x0 : new int[]{AX, BX})
            for (int x = (x0 - 16) >> 4; x <= (x0 + SIZE + 16) >> 4; x++)
                for (int z = (Z - 16) >> 4; z <= (Z + SIZE + 16) >> 4; z++) lv.setChunkForced(x, z, on);
    }

    private static Claim claim(UUID who, int id, int x) {
        Claim c = new Claim(Claim.Kind.EXT, id);
        c.x0 = x; c.x1 = x + SIZE; c.z0 = Z; c.z1 = Z + SIZE; c.y0 = Y - 1; c.y1 = Y + 10;
        c.owner = who; c.ownerName = "check";
        return c;
    }

    private static void floor(ServerLevel lv, Claim c) {
        for (int x = c.x0; x <= c.x1; x++) for (int z = c.z0; z <= c.z1; z++) lv.setBlock(new BlockPos(x, Y - 1, z), Blocks.STONE.defaultBlockState(), 2);
    }

    private static AABB box(Claim c) { return new AABB(c.x0 - 4, Y - 4, c.z0 - 4, c.x1 + 5, Y + 12, c.z1 + 5); }

    private static void clear(ServerLevel lv, Claim c) {
        for (Entity e : lv.getEntities((Entity) null, box(c), e -> true)) { e.getPersistentData().putBoolean(Tx.MOVING, true); e.discard(); }
        List<CompoundTag> cells = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(c.x0, Y - 1, c.z0, c.x1, Y + 6, c.z1)) if (lv.getBlockEntity(p) != null) lv.removeBlockEntity(p);
        for (BlockPos p : BlockPos.betweenClosed(c.x0, Y - 1, c.z0, c.x1, Y + 6, c.z1)) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
    }

    private static <T> List<T> all(ServerLevel lv, Claim c, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(c.x0, Y, c.z0, c.x1, Y + 6, c.z1)) {
            var be = lv.getBlockEntity(p);
            if (type.isInstance(be)) out.add(type.cast(be));
        }
        for (Entity e : lv.getEntities((Entity) null, box(c), e -> e.isAlive() && type.isInstance(e))) out.add(type.cast(e));
        return out;
    }

    private static int items(ChestBlockEntity c) { int n = 0; for (int i = 0; i < c.getContainerSize(); i++) n += c.getItem(i).getCount(); return n; }

    private static void test(Checks.Report r, MinecraftServer s, ServerLevel lv, UUID who, Claim a, Claim b) {
        BlockPos mPos = new BlockPos(AX + 5, Y, Z + 5), chest = new BlockPos(AX + 9, Y, Z + 5), arm = new BlockPos(AX + 8, Y, Z + 5),
                lone = new BlockPos(AX + 14, Y, Z + 14), rack = new BlockPos(AX + 5, Y, Z + 12);
        r.check("movers: a test machine can be put down", DevCommands.place(lv, mPos, Direction.SOUTH, MachineType.MANUAL_LATHE));
        ProductionMachineBlockEntity m = (ProductionMachineBlockEntity) lv.getBlockEntity(mPos);
        m.inv.setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 5));
        ShopRegistry.owner(lv, mPos, who);
        ShopRegistry reg = ShopRegistry.get(s);
        ShopRegistry.Rec rec = reg.recs.get(lv.dimension().location() + "|" + mPos.asLong());
        rec.paused = true;
        rec.queue.add("shaft:3");
        lv.setBlock(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH), 3);
        ((ChestBlockEntity) lv.getBlockEntity(chest)).setItem(3, new ItemStack(Items.GOLD_INGOT, 37));
        lv.setBlock(lone, Blocks.CHEST.defaultBlockState(), 3);
        ((ChestBlockEntity) lv.getBlockEntity(lone)).setItem(0, new ItemStack(Items.DIAMOND, 11));
        StorageBlock unit = Storage.STEEL_SHELVING.get();
        for (int k = 0; k < unit.cells(); k++) lv.setBlock(unit.cell(rack, Direction.SOUTH, k), unit.cellState(Direction.SOUTH, k), 2 | 16);
        ((StorageBE) lv.getBlockEntity(rack)).setItem(1, new ItemStack(Items.COPPER_INGOT, 23));
        BlockPos ship = new BlockPos(AX + 14, Y, Z + 5);
        lv.setBlock(ship, net.indcomplex.ship.Ship.CRATE.get().defaultBlockState(), 3);
        var sc = (net.indcomplex.ship.ShipCrateBE) lv.getBlockEntity(ship);
        sc.owner = who; sc.setItem(2, new ItemStack(Items.EMERALD, 17));
        var om = net.indcomplex.orders.OrderManager.get(s);
        var set = om.settings(who); set.crate = ship; om.setSettings(who, set);
        lv.setBlock(arm, Automation.ROBOT_ARM.get().defaultBlockState(), 3);
        RobotArmBE ab = (RobotArmBE) lv.getBlockEntity(arm);
        ab.src = chest; ab.tgt = mPos; ab.held = new ItemStack(Items.IRON_NUGGET, 2);
        AutomatonEntity bot = Automation.SHOP_ROBOT.get().create(lv);
        bot.moveTo(AX + 6.5, Y, Z + 8.5);
        bot.owner = who; bot.home = bot.blockPosition(); bot.machines.add(mPos);
        lv.addFreshEntity(bot);
        IndustrialNpc man = World.NPC.get().create(lv);
        man.moveTo(AX + 4.5, Y, Z + 8.5);
        man.setup("atlas_aerospace", "machinist", null, "Check Hand", man.blockPosition());
        man.hire(mPos, who, 0);
        lv.addFreshEntity(man);
        UUID botId = bot.getUUID(), manId = man.getUUID();
        CompoundTag oldBot = new CompoundTag();
        bot.saveAsPassenger(oldBot);

        long start = Tx.balance(s, "p:" + who);
        List<Survey.Found> found = Survey.scan(s, a, who);
        r.check("movers: the survey finds the machine, chests, rack, crate, arm, robot and worker, all going", found.size() == 8 && found.stream().allMatch(f -> f.stay == null),
                found.stream().map(f -> f.unit.getString("label") + ":" + f.stay).toList());
        Set<String> ticked = new HashSet<>();
        for (Survey.Found f : found) if (f.unit.getLong("pos") != lone.asLong()) ticked.add(f.key());
        String why = Moves.hire(s, who, a, b, ticked);
        long fee = start - Tx.balance(s, "p:" + who);
        r.check("movers: hired and charged once", why == null && fee >= 750, why + " " + fee);
        r.check("movers: selling is refused while they are booked", net.indcomplex.landsale.Busy.why(a) != null);
        int job = Store.jobs(Store.state(s)).getCompound(0).getInt("id");
        r.check("movers: cancel gives the whole fee back", Moves.cancel(s, job) && Tx.balance(s, "p:" + who) == start && !Moves.cancel(s, job) && Tx.balance(s, "p:" + who) == start);

        r.check("movers: hired again", Moves.hire(s, who, a, b, ticked) == null);
        job = Store.jobs(Store.state(s)).getCompound(0).getInt("id");
        r.check("movers: picked up", Moves.pickup(s, job));
        r.check("movers: the old spots are empty, the unticked chest stays", lv.getBlockState(mPos).isAir() && lv.getBlockState(chest).isAir() && lv.getBlockState(rack).isAir()
                && lv.getBlockState(arm).isAir() && all(lv, a, ChestBlockEntity.class).size() == 1 && all(lv, a, AutomatonEntity.class).isEmpty() && all(lv, a, IndustrialNpc.class).isEmpty());
        r.check("movers: nothing fell on the floor", all(lv, a, ItemEntity.class).isEmpty(), all(lv, a, ItemEntity.class));
        r.check("movers: seven things on the truck", Store.truck(Store.state(s)).size() == 7, Store.truck(Store.state(s)).size());

        Tx.testStop = 1;
        int n = Moves.deliver(s, who, job, b, net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
        Tx.testStop = 0;
        r.check("movers: a cut delivery has placed nothing yet", n == 7 && all(lv, b, ProductionMachineBlockEntity.class).isEmpty(), n);
        Tx.recover(s);
        Tx.recover(s);
        verify(r, lv, s, who, b, Direction.WEST, "after recovery, turned", botId, manId);
        r.check("movers: the truck is empty", Store.truck(Store.state(s)).isEmpty());
        r.check("movers: no charge on delivery", Tx.balance(s, "p:" + who) == start - fee);

        // an old saved copy of the robot turns up later
        CompoundTag copy = oldBot.copy();
        Entity stale = net.minecraft.world.entity.EntityType.create(copy, lv).orElseThrow();
        stale.moveTo(AX + 2.5, Y, Z + 2.5);
        lv.addFreshEntity(stale);
        r.check("movers: an old copy of a moved robot is not let back in", all(lv, a, AutomatonEntity.class).isEmpty() && all(lv, b, AutomatonEntity.class).size() == 1);

        // and back, killed after the world was saved but before the movers file was closed
        Set<String> back = new HashSet<>();
        for (Survey.Found f : Survey.scan(s, b, who)) back.add(f.key());
        r.check("movers: hired to move back", Moves.hire(s, who, b, a, back) == null);
        job = Store.jobs(Store.state(s)).getCompound(0).getInt("id");
        r.check("movers: picked up again", Moves.pickup(s, job));
        Tx.testStop = 2;
        Moves.deliver(s, who, job, a, null);
        Tx.testStop = 0;
        Tx.recover(s);
        verify(r, lv, s, who, a, null, "back, step applied twice", botId, manId);
        r.check("movers: the truck is empty again", Store.truck(Store.state(s)).isEmpty(), Store.truck(Store.state(s)).size());

        // one thing, set down by hand
        ChestBlockEntity alone = null;
        for (ChestBlockEntity c : all(lv, a, ChestBlockEntity.class)) if (items(c) == 11) alone = c;
        r.check("movers: the unticked chest still has its things", alone != null);
        if (alone == null) return;
        r.check("movers: hired for one chest", Moves.hire(s, who, a, b, Set.of("b" + alone.getBlockPos().asLong())) == null);
        job = Store.jobs(Store.state(s)).getCompound(0).getInt("id");
        r.check("movers: chest picked up", Moves.pickup(s, job) && Store.truck(Store.state(s)).size() == 1);
        int uid = Store.truck(Store.state(s)).getCompound(0).getInt("uid");
        BlockPos feet = new BlockPos(BX + 3, Y, Z + 16);
        String no = Moves.setDown(s, who, uid, feet, Direction.EAST);
        BlockPos at = feet.east();
        r.check("movers: set down goes on the block in front", no == null && lv.getBlockEntity(at) instanceof ChestBlockEntity c && items(c) == 11
                && lv.getBlockState(at).getValue(ChestBlock.FACING) == Direction.WEST, no);
        r.check("movers: set down twice is refused", Moves.setDown(s, who, uid, feet, Direction.EAST) != null);
    }

    private static void verify(Checks.Report r, ServerLevel lv, MinecraftServer s, UUID who, Claim c, Direction facing, String when, UUID botId, UUID manId) {
        List<ProductionMachineBlockEntity> ms = all(lv, c, ProductionMachineBlockEntity.class);
        if (!r.check("movers " + when + ": one machine", ms.size() == 1, ms.size())) return;
        ProductionMachineBlockEntity m = ms.get(0);
        BlockPos mp = m.getBlockPos();
        if (facing != null) r.check("movers " + when + ": machine turned", lv.getBlockState(mp).getValue(MultiblockControllerBlock.FACING) == facing, lv.getBlockState(mp));
        r.check("movers " + when + ": machine keeps its stock", m.inv.getStackInSlot(0).getCount() == 5);
        int cells = 0;
        for (var part : all(lv, c, net.indcomplex.machine.MachinePartBlockEntity.class)) if (mp.equals(part.controller())) cells++;
        var t = m.machineType();
        r.check("movers " + when + ": every part points at the machine", cells == net.indcomplex.machine.Multiblock.cells(mp, m.facing(), t).size() - 1, cells);
        ShopRegistry.Rec rec = ShopRegistry.get(s).recs.get(lv.dimension().location() + "|" + mp.asLong());
        r.check("movers " + when + ": keeps owner, pause and queue", rec != null && who.equals(rec.owner) && rec.paused && rec.queue.equals(List.of("shaft:3")), rec == null ? null : rec.queue);
        ChestBlockEntity gold = null;
        for (ChestBlockEntity box : all(lv, c, ChestBlockEntity.class)) if (items(box) == 37) gold = box;
        r.check("movers " + when + ": chest contents", gold != null);
        List<StorageBE> racks = all(lv, c, StorageBE.class);
        r.check("movers " + when + ": rack contents", racks.size() == 1 && racks.get(0).getItem(1).getCount() == 23, racks.size());
        var crates = all(lv, c, net.indcomplex.ship.ShipCrateBE.class);
        r.check("movers " + when + ": shipping crate, its owner, contents and orders", crates.size() == 1 && crates.get(0).getItem(2).getCount() == 17 && who.equals(crates.get(0).owner)
                && crates.get(0).getBlockPos().equals(net.indcomplex.orders.OrderManager.get(s).settings(who).crate), crates.size());
        List<RobotArmBE> arms = all(lv, c, RobotArmBE.class);
        r.check("movers " + when + ": arm still linked and holding", arms.size() == 1 && gold != null && gold.getBlockPos().equals(arms.get(0).src) && mp.equals(arms.get(0).tgt)
                && arms.get(0).held.getCount() == 2);
        List<AutomatonEntity> bots = all(lv, c, AutomatonEntity.class);
        r.check("movers " + when + ": the same robot, on its machine", bots.size() == 1 && bots.get(0).getUUID().equals(botId) && bots.get(0).machines.equals(List.of(mp)) && who.equals(bots.get(0).owner), bots.size());
        List<IndustrialNpc> men = all(lv, c, IndustrialNpc.class);
        r.check("movers " + when + ": the same worker, on his machine", men.size() == 1 && men.get(0).getUUID().equals(manId) && mp.equals(men.get(0).machinePos()) && who.equals(men.get(0).owner()), men.size());
        r.check("movers " + when + ": nothing on the floor", all(lv, c, ItemEntity.class).isEmpty(), all(lv, c, ItemEntity.class));
    }
}
