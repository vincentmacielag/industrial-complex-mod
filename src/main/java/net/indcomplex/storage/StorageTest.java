/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.storage;

import com.mojang.authlib.GameProfile;
import net.indcomplex.IndComplex;
import net.indcomplex.automation.Automation;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Economy;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.UUID;

/** Dev checks (/storagetest setup|count|break|menu, op only): item counts through hoppers and robots, breaking, two menus, the export dock. */
final class StorageTest {
    private StorageTest() {}
    private static final BlockPos O = new BlockPos(1000, 200, 1000);
    private static final UUID TESTER = UUID.fromString("5f0e7b1a-2222-4444-8888-0123456789ab");

    static void commands(RegisterCommandsEvent e) {
        if (net.neoforged.fml.loading.FMLEnvironment.production) return;
        e.getDispatcher().register(Commands.literal("storagetest").requires(s -> s.hasPermission(2))
                .then(Commands.literal("setup").executes(c -> { setup(c.getSource().getServer().overworld()); return 1; }))
                .then(Commands.literal("count").executes(c -> { count(c.getSource().getServer().overworld()); return 1; }))
                .then(Commands.literal("break").executes(c -> { breaking(c.getSource().getServer().overworld()); return 1; }))
                .then(Commands.literal("show").executes(c -> { show(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("unload").executes(c -> { force(c.getSource().getServer().overworld(), false); return 1; }))
                .then(Commands.literal("reload").executes(c -> { force(c.getSource().getServer().overworld(), true); return 1; }))
                .then(Commands.literal("olddock").executes(c -> { oldDock(c.getSource().getServer().overworld()); return 1; }))
                .then(Commands.literal("oldcheck").executes(c -> { oldCheck(c.getSource().getServer().overworld()); return 1; }))
                .then(Commands.literal("menu").executes(c -> { menus(c.getSource().getServer().overworld()); return 1; })));
    }

    private static void log(String s) { IndComplex.LOG.info("STORAGETEST {}", s); }
    private static BlockPos at(int x, int y, int z) { return O.offset(x, y, z); }

    private static void build(ServerLevel l, StorageBlock b, BlockPos o, Direction f) {
        for (int k = 0; k < b.cells(); k++) l.setBlock(b.cell(o, f, k), b.cellState(f, k), 3);
    }

    private static IItemHandler handler(ServerLevel l, BlockPos p, Direction side) { return l.getCapability(Capabilities.ItemHandler.BLOCK, p, side); }

    private static void put(ServerLevel l, BlockPos p, Item item, int n) {
        IItemHandler h = handler(l, p, null);
        if (h == null) { log("FAIL no handler at " + p.toShortString()); return; }
        while (n > 0) {
            int t = Math.min(n, item.getDefaultMaxStackSize());
            ItemStack left = ItemHandlerHelper.insertItemStacked(h, new ItemStack(item, t), false);
            if (!left.isEmpty()) { log("FAIL could not insert " + left); return; }
            n -= t;
        }
    }

    private static int in(ServerLevel l, BlockPos p, Item item) {
        IItemHandler h = handler(l, p, null);
        if (h == null) return -999;
        int n = 0;
        for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).is(item)) n += h.getStackInSlot(i).getCount();
        return n;
    }

    private static int loose(ServerLevel l, Item item, BlockPos c, int r) {
        int n = 0;
        for (ItemEntity e : l.getEntitiesOfClass(ItemEntity.class, new AABB(c).inflate(r))) if (e.getItem().is(item)) n += e.getItem().getCount();
        return n;
    }

    private static void sweep(ServerLevel l, BlockPos c, int r) {
        l.getEntitiesOfClass(ItemEntity.class, new AABB(c).inflate(r)).forEach(ItemEntity::discard);
    }

    private static void hopper(ServerLevel l, BlockPos p, Direction to) { l.setBlock(p, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, to), 3); }

    private static void robot(ServerLevel l, BlockPos stand, BlockPos from, BlockPos to) {
        AutomatonEntity r = Automation.SHOP_ROBOT.get().create(l);
        r.moveTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5, 0, 0);
        r.configure(null, from, true);
        r.configure(null, to, false);
        r.setMode(AutomatonEntity.Mode.HAUL);
        r.addTag("storagetest");
        l.addFreshEntity(r);
        log("robot links a=" + r.posA.subtract(O).toShortString() + " b=" + r.posB.subtract(O).toShortString());
    }

    // ------------------------------------------------------------------ transfers
    /** Save + reload inside one run: let go of the test chunks (the player must be far away), later take them back and count again. */
    private static void force(ServerLevel l, boolean on) {
        log((on ? "reload" : "unload") + ": test chunk loaded before = " + l.hasChunk(O.getX() >> 4, O.getZ() >> 4) + ", second = " + l.hasChunk((O.getX() + 32) >> 4, O.getZ() >> 4));
        for (int x = -2; x <= 46; x += 16) l.setChunkForced((O.getX() + x) >> 4, O.getZ() >> 4, on);
        if (!on) l.save(null, true, false);
    }

    private static void setup(ServerLevel l) {
        for (int x = -2; x <= 46; x += 16) l.setChunkForced((O.getX() + x) >> 4, O.getZ() >> 4, true);
        for (int x = -2; x <= 40; x++) for (int z = -5; z <= 8; z++) {
            for (int y = 0; y <= 8; y++) l.setBlock(at(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            l.setBlock(at(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        }
        sweep(l, at(20, 0, 0), 40);
        l.getEntitiesOfClass(AutomatonEntity.class, new AABB(at(20, 0, 0)).inflate(40)).forEach(AutomatonEntity::discard);
        Direction f = Direction.NORTH;   // front faces -z, the viewer's right is -x
        // 1: robot chest -> pallet rack (linked by an upper cell)
        build(l, Storage.PALLET_RACK.get(), at(4, 0, 0), f);
        l.setBlock(at(6, 0, -2), Blocks.CHEST.defaultBlockState(), 3);
        put(l, at(6, 0, -2), Items.IRON_INGOT, 300);
        robot(l, at(4, 0, -3), at(6, 0, -2), at(3, 3, 0));
        // 2: robot shelving -> chest
        build(l, Storage.STEEL_SHELVING.get(), at(12, 0, 0), f);
        put(l, at(11, 1, 0), Items.REDSTONE, 200);
        l.setBlock(at(14, 0, -2), Blocks.CHEST.defaultBlockState(), 3);
        robot(l, at(12, 0, -3), at(11, 1, 0), at(14, 0, -2));
        // 3: hopper into the top of a pallet rack (top right cell)
        build(l, Storage.PALLET_RACK.get(), at(20, 0, 0), f);
        hopper(l, at(18, 4, 0), Direction.DOWN);
        put(l, at(18, 4, 0), Items.GOLD_INGOT, 64);
        // 4: hopper under a raised shelving (second column) pulls into a chest
        l.setBlock(at(25, 0, 0), Blocks.CHEST.defaultBlockState(), 3);
        build(l, Storage.STEEL_SHELVING.get(), at(26, 2, 0), f);
        put(l, at(26, 2, 0), Items.LAPIS_LAZULI, 40);
        hopper(l, at(25, 1, 0), Direction.DOWN);
        // 5: export dock, placed by the tester, fed by a hopper: 70 steel plates for a 50 plate contract, and dirt that must stay
        var plate = BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id("steel_plate"));
        BlockPos dock = at(32, 0, 0);
        l.setBlock(dock, Economy.EXPORT_DOCK.get().defaultBlockState(), 3);
        ((ExportDockBE) l.getBlockEntity(dock)).placedBy(TESTER);
        ContractBoard b = ContractBoard.get(l.getServer());
        b.contracts.removeIf(c -> c.id == 990001);
        var c = new ContractBoard.Contract();
        c.id = 990001; c.kind = ContractBoard.EXPORT; c.issuer = "bayside_shipyard"; c.item = "indcomplex:steel_plate"; c.qty = 50; c.winner = TESTER; c.winnerName = "tester";
        c.state = ContractBoard.S_AWARDED; c.winBid = 1000; c.deliverBy = Bank.now(l.getServer()) + 500000; c.closeAt = c.deliverBy;
        b.contracts.add(c); b.setDirty();
        hopper(l, at(32, 1, 0), Direction.DOWN);
        put(l, at(32, 1, 0), Items.DIRT, 5);
        put(l, at(32, 1, 0), plate, 64);
        log("setup done");
    }

    private static void count(ServerLevel l) {
        int carryIron = 0, carryRed = 0;
        for (AutomatonEntity r : l.getEntitiesOfClass(AutomatonEntity.class, new AABB(at(20, 0, 0)).inflate(40))) {
            ItemStack s = r.carried();
            var tag = new net.minecraft.nbt.CompoundTag();
            r.addAdditionalSaveData(tag);
            var list = net.minecraft.core.NonNullList.withSize(r.carrySlots(), ItemStack.EMPTY);
            net.minecraft.world.ContainerHelper.loadAllItems(tag, list, l.registryAccess());
            for (ItemStack x : list) { if (x.is(Items.IRON_INGOT)) carryIron += x.getCount(); if (x.is(Items.REDSTONE)) carryRed += x.getCount(); }
            log("robot at " + r.blockPosition().subtract(O).toShortString() + " carries " + s + " : " + r.statusText());
        }
        int a = in(l, at(6, 0, -2), Items.IRON_INGOT), ar = in(l, at(4, 0, 0), Items.IRON_INGOT);
        log("T1 robot->rack iron: chest " + a + " + rack " + ar + " + robot " + carryIron + " = " + (a + ar + carryIron) + " (start 300), fill=" + fill(l, at(4, 0, 0)) + "/" + fill(l, at(2, 3, 0)));
        int br = in(l, at(12, 0, 0), Items.REDSTONE), bc = in(l, at(14, 0, -2), Items.REDSTONE);
        log("T2 robot shelving->chest redstone: shelving " + br + " + chest " + bc + " + robot " + carryRed + " = " + (br + bc + carryRed) + " (start 200)");
        log("T3 hopper->rack gold: hopper " + in(l, at(18, 4, 0), Items.GOLD_INGOT) + " + rack " + in(l, at(20, 0, 0), Items.GOLD_INGOT) + " (start 64) fill=" + fill(l, at(20, 0, 0)));
        int s4 = in(l, at(26, 2, 0), Items.LAPIS_LAZULI), h4 = in(l, at(25, 1, 0), Items.LAPIS_LAZULI), c4 = in(l, at(25, 0, 0), Items.LAPIS_LAZULI);
        log("T4 shelving->hopper->chest lapis: " + s4 + " + " + h4 + " + " + c4 + " = " + (s4 + h4 + c4) + " (start 40)");
        var plate = BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id("steel_plate"));
        for (var c : ContractBoard.get(l.getServer()).contracts)
            if (c.id == 990001) log("T5 dock: delivered " + c.delivered + "/" + c.qty + " state " + c.state + ", hopper plates " + in(l, at(32, 1, 0), plate) + " (start 64) dirt " + in(l, at(32, 1, 0), Items.DIRT) + " (start 5), extractable slot " + handler(l, at(32, 0, 0), null).getStackInSlot(0));
    }

    private static void oldDock(ServerLevel l) {
        BlockPos dock = at(32, 0, 0);
        ContractBoard b = ContractBoard.get(l.getServer());
        b.contracts.removeIf(c -> c.id == 990002 || c.id == 990003);
        for (int id = 990002; id <= 990003; id++) {
            var c = new ContractBoard.Contract();
            c.id = id; c.kind = ContractBoard.EXPORT; c.issuer = "bayside_shipyard"; c.item = "indcomplex:steel_plate"; c.qty = 50; c.winner = TESTER; c.winnerName = "tester";
            c.winBid = 1000; c.dock = dock.asLong(); c.deliverBy = Bank.now(l.getServer()) + 500000; c.closeAt = c.deliverBy;
            c.state = id == 990002 ? ContractBoard.S_LOADED : ContractBoard.S_AWARDED;
            c.delivered = id == 990002 ? 50 : 20;
            b.contracts.add(c);
        }
        b.setDirty();
        oldCheck(l);
        hopper(l, dock.above(), Direction.DOWN);
        put(l, dock.above(), BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id("steel_plate")), 64);
    }

    private static void oldCheck(ServerLevel l) {
        BlockPos dock = at(32, 0, 0);
        var st = l.getBlockState(dock);
        var plate = BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id("steel_plate"));
        StringBuilder sb = new StringBuilder("old dock: " + st + " be " + (l.getBlockEntity(dock) instanceof ExportDockBE));
        for (var c : ContractBoard.get(l.getServer()).contracts)
            if (c.id == 990002 || c.id == 990003) sb.append(" | #").append(c.id).append(" state ").append(c.state).append(' ').append(c.delivered).append('/').append(c.qty)
                    .append(c.dock == dock.asLong() ? " bound here" : " NOT bound here");
        if (l.getBlockState(dock.above()).is(Blocks.HOPPER)) sb.append(" | hopper plates ").append(in(l, dock.above(), plate));
        log(sb.toString());
    }

    private static int fill(ServerLevel l, BlockPos p) { var s = l.getBlockState(p); return s.hasProperty(StorageBlock.FILL) ? s.getValue(StorageBlock.FILL) : -1; }

    /** A row of every unit, filled, 5 blocks in front of a player looking south (+z). */
    private static void show(net.minecraft.server.level.ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        BlockPos o = p.blockPosition().offset(0, 0, 5);
        for (int x = -14; x <= 9; x++) for (int z = -7; z <= 2; z++) {
            for (int y = 0; y <= 6; y++) l.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            l.setBlock(o.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        }
        for (int x = -13; x <= 8; x++) for (int y = 0; y <= 4; y++) l.setBlock(o.offset(x, y, 1), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(), 2);
        Item[] goods = {Items.IRON_INGOT, Items.COPPER_INGOT, Items.GOLD_INGOT, Items.REDSTONE, Items.LAPIS_LAZULI, Items.COAL, Items.OAK_PLANKS, Items.STONE, Items.DIAMOND, Items.BRICK, Items.PAPER, Items.STRING};
        Object[][] row = {{Storage.WALL_SHELF, 6, 1, 0.8f}, {Storage.TOOL_CABINET, 4, 0, 0.5f}, {Storage.STEEL_SHELVING, 2, 0, 0.9f},
                {Storage.BAR_STOCK_RACK, -1, 0, 0.7f}, {Storage.WORKBENCH, -5, 0, 0.3f}, {Storage.PALLET_RACK, -8, 0, 0.95f}};
        for (Object[] r : row) {
            var b = (StorageBlock) ((net.neoforged.neoforge.registries.DeferredBlock<?>) r[0]).get();
            BlockPos at = o.offset((int) r[1], (int) r[2], 0);
            build(l, b, at, Direction.NORTH);
            var be = (StorageBE) l.getBlockEntity(at);
            int n = (int) (be.getContainerSize() * (float) r[3]);
            for (int i = 0; i < n; i++) be.setItem(i, new ItemStack(goods[i % goods.length], 1 + i % 64));
        }
        l.setBlock(o.offset(-12, 0, 0), Economy.EXPORT_DOCK.get().defaultBlockState(), 3);
        p.teleportTo(p.getX(), p.getY(), p.getZ());
    }

    // ------------------------------------------------------------------ placing and breaking
    private static FakePlayer player(ServerLevel l, String name) { return FakePlayerFactory.get(l, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name)); }

    private static void breaking(ServerLevel l) {
        String[] how = {"survival", "explosion", "creative", "command", "drop-all"};
        BlockPos o = at(8, 0, 5);
        for (String way : how) {
            sweep(l, o, 14);
            FakePlayer p = player(l, "storage_breaker");
            p.setGameMode(GameType.SURVIVAL);
            p.moveTo(o.getX() + .5, o.getY(), o.getZ() - 2.5, 0, 30);   // yaw 0 looks +z, so the front faces -z (north)
            ItemStack item = new ItemStack(Storage.PALLET_RACK.get());
            p.setItemInHand(InteractionHand.MAIN_HAND, item);
            var res = item.useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(o.below()).add(0, .5, 0), Direction.UP, o.below(), false)));
            int cells = 0;
            var b = (StorageBlock) Storage.PALLET_RACK.get();
            for (int k = 0; k < b.cells(); k++) if (l.getBlockState(b.cell(o, Direction.NORTH, k)).is(b)) cells++;
            var be = (StorageBE) l.getBlockEntity(o);
            if (be == null) { log("FAIL place " + res + " cells " + cells); continue; }
            for (int i = 0; i < be.getContainerSize(); i++) be.setItem(i, new ItemStack(Items.COAL, 64));
            int want = be.getContainerSize() * 64;
            int comparator = l.getBlockState(o.above(2)).getAnalogOutputSignal(l, o.above(2));
            BlockPos hit = o.above(2).relative(Direction.WEST);
            int fillHit = fill(l, hit);
            switch (way) {
                case "survival" -> l.destroyBlock(hit, true);
                case "explosion" -> l.explode(null, hit.getX() + .5, hit.getY() + .5, hit.getZ() - .5, 4f, Level.ExplosionInteraction.TNT);
                case "creative" -> { p.setGameMode(GameType.CREATIVE); p.gameMode.destroyBlock(hit); }
                case "command" -> l.setBlock(hit, Blocks.AIR.defaultBlockState(), 3);
                default -> l.destroyBlock(o, true);
            }
            int left = 0;
            for (int k = 0; k < b.cells(); k++) if (l.getBlockState(b.cell(o, Direction.NORTH, k)).is(b)) left++;
            // explosions may burn some drops: count what is left lying around
            log("break " + way + ": placed " + cells + "/12 (fill " + fillHit + ", comparator " + comparator + "), after " + left + " cells, coal " + loose(l, Items.COAL, o, 14) + "/" + want
                    + ", rack items " + loose(l, b.asItem(), o, 14));
            for (int k = 0; k < b.cells(); k++) l.setBlock(b.cell(o, Direction.NORTH, k), Blocks.AIR.defaultBlockState(), 2);
            l.setBlock(o.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        }
        // blocked space
        l.setBlock(o.above(3).relative(Direction.WEST, 2), Blocks.STONE.defaultBlockState(), 3);
        FakePlayer p = player(l, "storage_breaker");
        p.setGameMode(GameType.SURVIVAL);
        ItemStack item = new ItemStack(Storage.PALLET_RACK.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, item);
        var res = item.useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(o.below()).add(0, .5, 0), Direction.UP, o.below(), false)));
        log("blocked placement: " + res + ", base " + l.getBlockState(o).getBlock().getDescriptionId() + ", item left " + item.getCount());
        sweep(l, o, 14);
    }

    // ------------------------------------------------------------------ two players, workbench crafting
    private static void menus(ServerLevel l) {
        BlockPos o = at(8, 0, 2);
        var wb = (StorageBlock) Storage.WORKBENCH.get();
        build(l, wb, o, Direction.NORTH);
        var be = (StorageBE) l.getBlockEntity(o);
        be.clearContent();
        be.setItem(0, new ItemStack(Items.OAK_PLANKS, 10));
        be.setItem(50, new ItemStack(Items.DIAMOND, 5));
        FakePlayer a = player(l, "storage_a"), b = player(l, "storage_b");
        for (FakePlayer p : new FakePlayer[]{a, b}) { p.getInventory().clearContent(); p.moveTo(o.getX(), o.getY(), o.getZ() - 1.5); }
        var ma = new StorageMenu(1, a.getInventory(), be, true);
        var mb = new StorageMenu(2, b.getInventory(), be, true);
        ma.quickMoveStack(a, 50);
        mb.quickMoveStack(b, 50);
        log("two menus: a has " + a.getInventory().countItem(Items.DIAMOND) + " diamonds, b has " + b.getInventory().countItem(Items.DIAMOND) + ", bench " + in(l, o, Items.DIAMOND) + " (start 5), b sees " + mb.slots.get(50).getItem());
        // two sticks recipe: a plank in grid cells 1 and 4, refilled from the bench
        int r = be.getContainerSize() + 36;
        ma.setCarried(new ItemStack(Items.OAK_PLANKS, 1));
        ma.clicked(r + 1 + 1, 0, ClickType.PICKUP, a);
        ma.setCarried(new ItemStack(Items.OAK_PLANKS, 1));
        ma.clicked(r + 1 + 4, 0, ClickType.PICKUP, a);
        log("craft: result " + ma.slots.get(r).getItem() + ", stored planks " + in(l, o, Items.OAK_PLANKS));
        ma.clicked(r, 0, ClickType.QUICK_MOVE, a);
        int grid = 0;
        for (int i = 1; i <= 9; i++) if (ma.slots.get(r + i).getItem().is(Items.OAK_PLANKS)) grid += ma.slots.get(r + i).getItem().getCount();
        int sticks = a.getInventory().countItem(Items.STICK), stored = in(l, o, Items.OAK_PLANKS);
        log("craft shift: sticks " + sticks + ", grid planks " + grid + ", stored " + stored + " -> planks used " + (12 - grid - stored) + " (expect sticks/2)");
        ma.removed(a);
        log("after close: planks on a " + a.getInventory().countItem(Items.OAK_PLANKS) + " + stored " + in(l, o, Items.OAK_PLANKS));
    }
}
