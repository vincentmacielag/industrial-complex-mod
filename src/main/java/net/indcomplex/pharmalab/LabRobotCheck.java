/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharmalab;

import com.mojang.authlib.GameProfile;
import net.indcomplex.automation.Automation;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.automation.ShopRobotEntity;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.OrderSlots;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The second half of "/indc check pharma": the order lock, then one vaccine order run by two shop robots from the supply chest
 * through every machine and QC release to the output chest, first without an air unit. Running cycles are finished with the op
 * test call. The owner is a made-up id; everything placed is taken away.
 */
final class LabRobotCheck {
    private static final MachineType[] LINE = {MachineType.PHARMA_BIOREACTOR, MachineType.PHARMA_CHROMATOGRAPHY, MachineType.PHARMA_FILL_LINE,
            MachineType.PHARMA_FREEZE_DRYER, MachineType.PHARMA_STABILITY_CHAMBER, MachineType.PHARMA_BLISTER_LINE, MachineType.PHARMA_QC_LAB};
    private static final int[][] SPOT = {{0, 0}, {8, 0}, {16, 0}, {26, 0}, {0, 14}, {10, 14}, {20, 14}};
    private static final int X0 = -8, X1 = 36, Z0 = -8, Z1 = 22, ROOF = 6, LIMIT = 3600;

    private final Checks.Report r;
    private final ServerLevel lv;
    private final UUID owner = UUID.nameUUIDFromBytes("indc-check-pharma".getBytes());
    private final List<ChunkPos> forced = new ArrayList<>();
    private final Map<MachineType, ProductionMachineBlockEntity> line = new LinkedHashMap<>();
    private final List<ShopRobotEntity> robots = new ArrayList<>();
    private BlockPos at, supply, shelf;
    private int orderId = -1, waited;
    private boolean built, cleanSeen, reasonSeen;

    LabRobotCheck(Checks.Report r) { this.r = r; this.lv = r.server.overworld(); }

    void start() {
        BlockPos spawn = lv.getSharedSpawnPos();
        at = new BlockPos(spawn.getX() & ~15, lv.getMaxBuildHeight() - 40, spawn.getZ() & ~15).offset(8, 0, 8);
        for (int cx = (at.getX() + X0) >> 4; cx <= (at.getX() + X1) >> 4; cx++)
            for (int cz = (at.getZ() + Z0) >> 4; cz <= (at.getZ() + Z1) >> 4; cz++)
                if (lv.setChunkForced(cx, cz, true)) forced.add(new ChunkPos(cx, cz));
        r.after(60, this::build);
    }

    private void step(String point, Runnable run) {
        try { run.run(); }
        catch (RuntimeException e) {
            net.indcomplex.IndComplex.LOG.error("check pharma", e);
            r.check(point, false, e);
            end();
        }
    }

    private void build() {
        step("the robot test floor can be built", () -> {
            for (BlockPos p : BlockPos.betweenClosed(at.offset(X0, -1, Z0), at.offset(X1, ROOF, Z1)))
                if (!lv.getBlockState(p).isAir()) { r.check("the robot test spot is empty", false, p); end(); return; }
            built = true;   // from here on the whole box is ours to clear
            for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) {
                lv.setBlock(at.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                lv.setBlock(at.offset(x, ROOF, z), Blocks.GLASS.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            for (int i = 0; i < LINE.length; i++) {
                BlockPos p = at.offset(SPOT[i][0], 0, SPOT[i][1]);
                DevCommands.place(lv, p, Direction.SOUTH, LINE[i]);
                if (!(lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity be)) { r.check("a " + LINE[i].display + " can be placed", false); end(); return; }
                ShopRegistry.touchNow(be);
                line.put(LINE[i], be);
            }
            lock();
            supply = chest(at.offset(4, 0, 7));
            shelf = chest(at.offset(22, 0, 7));
            stock(supply, "culture_media", 16);
            stock(supply, "vial_pack", 8);
            stock(supply, "pack_stock", 24);
            for (int i = 0; i < 2; i++) {
                ShopRobotEntity bot = Automation.SHOP_ROBOT.get().create(lv);
                bot.moveTo(at.getX() + 12.5 + 3 * i, at.getY(), at.getZ() + 7.5, 0, 0);
                bot.owner = owner;
                bot.posA = supply;
                bot.posB = shelf;
                bot.setMode(AutomatonEntity.Mode.TEND);
                lv.addFreshEntity(bot);
                robots.add(bot);
            }
            r.after(40, this::order);
        });
    }

    private void record(MachineType t, UUID who) {
        ShopRegistry reg = ShopRegistry.get(r.server);
        ShopRegistry.Rec rec = reg.recs.get(lv.dimension().location() + "|" + line.get(t).getBlockPos().asLong());
        if (rec != null) { rec.owner = who; reg.setDirty(); }
    }

    /** A player who owns only a QC lab may not take a vaccine order; with the whole line they may. */
    private void lock() {
        var player = FakePlayerFactory.get(lv, new GameProfile(owner, "indc_check"));
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.item = "indcomplex:vaccine_vials";
        record(MachineType.PHARMA_QC_LAB, owner);
        String need = OrderSlots.need(r.server, player, c);
        r.check("with only a QC lab a vaccine order is locked and names the missing machines",
                need.contains(MachineType.PHARMA_BIOREACTOR.display) && need.contains(MachineType.PHARMA_FILL_LINE.display), need);
        for (MachineType t : LINE) record(t, owner);
        need = OrderSlots.need(r.server, player, c);
        r.check("with every machine of the chain the vaccine order is open", need.isEmpty(), need);
    }

    private BlockPos chest(BlockPos p) {
        lv.setBlock(p, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        return p;
    }

    private static ItemStack item(String path, int n) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", path)), n);
    }

    private void stock(BlockPos p, String path, int n) {
        if (!(lv.getBlockEntity(p) instanceof ChestBlockEntity c)) return;
        for (int i = 0; i < c.getContainerSize(); i++)
            if (c.getItem(i).isEmpty()) { c.setItem(i, item(path, n)); return; }
    }

    private void order() {
        step("a robot order for vaccine vials can be given", () -> {
            Order o = OrderManager.get(r.server).create(owner, Order.MANUAL, -1, "indcomplex:vaccine_vials", 6);
            if (!r.check("robots accept an order for 6 vaccine vials", o != null)) { end(); return; }
            orderId = o.id;
            r.after(20, this::watch);
        });
    }

    private void watch() {
        step("the vaccine order runs", () -> {
            waited += 20;
            for (ProductionMachineBlockEntity be : line.values()) {
                if (be.status() == ProductionMachineBlockEntity.Status.NOT_CLEAN) cleanSeen = true;
                if (be.inProcess()) be.devFinish();
            }
            if (!reasonSeen) {
                for (ShopRobotEntity bot : robots) if (bot.statusText().contains("Not a clean zone")) reasonSeen = true;
                if (reasonSeen || waited >= 900) {
                    r.check("without an air unit a lab machine of the order says not a clean zone", cleanSeen);
                    r.check("and a robot shows that as its reason", reasonSeen,
                            robots.get(0).statusText() + " / " + robots.get(1).statusText());
                    lv.setBlock(at.offset(6, 0, 7), PharmaLab.AIR_UNIT.get().defaultBlockState(), Block.UPDATE_ALL);
                    lv.setBlock(at.offset(20, 0, 7), PharmaLab.AIR_UNIT.get().defaultBlockState(), Block.UPDATE_ALL);
                    CleanZone.forget();
                    reasonSeen = true;
                }
            }
            int got = 0;
            if (lv.getBlockEntity(shelf) instanceof ChestBlockEntity c)
                for (int i = 0; i < c.getContainerSize(); i++) {
                    ItemStack s = c.getItem(i);
                    if (s.is(item("vaccine_vials", 1).getItem()) && Boolean.TRUE.equals(s.get(Machines.INSPECTED.get()))) got += s.getCount();
                }
            if (got >= 6) {
                r.check("robots carried the order from the supply chest through QC release to the output chest", true);
                r.check("the lot is on record", BatchData.get(r.server).lots.stream().anyMatch(l -> owner.equals(l.owner) && l.state != BatchData.WAITING));
                end();
            } else if (waited >= LIMIT) {
                Order o = OrderManager.get(r.server).order(orderId);
                r.check("robots carried the order from the supply chest through QC release to the output chest", false,
                        got + " of 6, order: " + (o == null ? "gone" : o.state + " " + o.note) + "; " + robots.get(0).statusText() + " / " + robots.get(1).statusText());
                end();
            } else r.after(20, this::watch);
        });
    }

    private void end() {
        OrderManager om = OrderManager.get(r.server);
        if (orderId >= 0) om.cancel(orderId);
        for (ShopRobotEntity bot : robots) { bot.setMode(AutomatonEntity.Mode.IDLE); bot.discard(); }
        for (ProductionMachineBlockEntity be : line.values())
            for (int i = 0; i < be.inv.getSlots(); i++) be.inv.setStackInSlot(i, ItemStack.EMPTY);
        for (BlockPos p : new BlockPos[]{supply, shelf})
            if (p != null && lv.getBlockEntity(p) instanceof ChestBlockEntity c) c.clearContent();
        if (built) {
            // top down, controllers before their other cells go with them
            for (ProductionMachineBlockEntity be : line.values()) lv.removeBlock(be.getBlockPos(), false);
            for (int y = ROOF; y >= -1; y--) for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) {
                BlockPos p = at.offset(x, y, z);
                if (!lv.getBlockState(p).isAir()) lv.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
        BatchData d = BatchData.get(r.server);
        if (d.lots.removeIf(l -> owner.equals(l.owner))) d.setDirty();
        EconData econ = EconData.get(r.server);
        if (econ.inbox.remove(owner) != null) econ.setDirty();
        for (ChunkPos c : forced) lv.setChunkForced(c.x, c.z, false);
        CleanZone.forget();
        r.done();
    }
}
