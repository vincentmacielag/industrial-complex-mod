/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharmalab;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * "/indc check pharma", from the console with no player. Prices and job locks, then one pill lot on real machines high in the air
 * near the world spawn: refused without a clean zone, made, packed, released by the QC lab. Everything it placed is taken away.
 * A cycle is finished with the machine's op test call instead of being waited out.
 */
final class LabCheck {
    private LabCheck() {}

    private static Item item(String path) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", path)); }

    static void run(Checks.Report r) {
        if (!PharmaLab.on()) { r.check("pharma labs are switched off on this server: nothing else is checked", true); r.done(); return; }
        paper(r);
        command(r);
        money(r);
        new Floor(r).start();
    }

    private static void paper(Checks.Report r) {
        for (Map.Entry<String, String> e : PharmaLabJobs.MACHINE_OF.entrySet()) {
            Job j = Jobs.get(e.getKey());
            if (!r.check("job registered " + e.getKey(), j != null)) continue;
            r.check("output priced " + e.getKey(), Prices.base(Prices.idOf(j.output().get())) > 0);
            for (Job.Input in : j.inputs()) {
                ItemStack[] of = in.ingredient().getItems();
                r.check("input exists and is priced " + e.getKey(), of.length > 0 && !of[0].isEmpty() && Prices.base(Prices.idOf(of[0].getItem())) > 0);
            }
            for (MachineType t : MachineType.values())
                if (t.canRun(j) != t.id.equals(e.getValue())) r.check("only " + e.getValue() + " runs " + e.getKey(), false, t.id);
        }
        for (Job j : Jobs.all())
            if (!j.id().startsWith("lab_"))
                for (MachineType t : MachineType.values())
                    if (t.kind == MachineType.Kind.PHARMALAB && t.canRun(j)) r.check("a lab machine runs no older job", false, t.id + " " + j.id());
        r.check("Medicine Works building is in the builders' catalogue", net.indcomplex.construct.Catalogue.piece("med_works") != null);
        r.check("Medicine Works template has blocks", net.indcomplex.world.arch.Tpl.filled("neutral", "landmark", "med_works") > 4000);
        for (String p : PharmaLab.PRODUCTS) {
            ItemStack s = new ItemStack(item(p));
            s.set(Machines.GRADE.get(), 1);
            r.check("an unreleased " + p + " is refused by orders", !Contracts.matches(s, "indcomplex:" + p, 1));
            s.set(Machines.INSPECTED.get(), true);
            r.check("a released grade B " + p + " is taken", Contracts.matches(s, "indcomplex:" + p, 1));
            s.set(Machines.GRADE.get(), 2);
            r.check("a grade C " + p + " is refused", !Contracts.matches(s, "indcomplex:" + p, 1));
        }
    }

    /** A player without op must be able to use the lab commands. */
    private static void command(Checks.Report r) {
        var node = r.server.getCommands().getDispatcher().getRoot().getChild("pharmalab");
        var player = r.server.createCommandSourceStack().withPermission(0);
        r.check("a player without op can run /pharmalab records and audit", node != null && node.canUse(player)
                && node.getChild("records") != null && node.getChild("records").canUse(player)
                && node.getChild("audit") != null && node.getChild("audit").canUse(player));
    }

    /**
     * The money table: list price, supplies bought at today's cheapest, and what the best buyer pays. Nothing bought may sell for
     * more without work, and nothing from the middle of a chain may sell at all.
     */
    private static void money(Checks.Report r) {
        long day = r.server.overworld().getGameTime() / 24000L;
        for (String id : List.of("formula_drum", "culture_media", "vial_pack", "pack_stock", "gmp_air_unit")) {
            double buy = cheapest("indcomplex:" + id, day), sell = Prices.topBid("indcomplex:" + id, day);
            r.check("money loop: buying and selling back " + id + " loses", buy > 0 && sell < buy, "buy " + buy + ", best bid " + sell);
        }
        for (Map.Entry<String, String> e : PharmaLabJobs.MACHINE_OF.entrySet()) {
            Job j = Jobs.get(e.getKey());
            if (j == null) continue;
            String id = Prices.idOf(j.output().get());
            double bid = Prices.topBid(id, day), inputs = 0;
            for (Job.Input in : j.inputs()) {
                ItemStack[] of = in.ingredient().getItems();
                if (of.length == 0) continue;
                String from = Prices.idOf(of[0].getItem());
                double shop = cheapest(from, day);
                inputs += (shop > 0 ? shop : Prices.base(from)) * in.count();
            }
            net.indcomplex.IndComplex.LOG.info("CHECK pharma money {}: list {} each x {}, inputs {}, best buyer {} each", e.getKey(), Prices.base(id), j.outCount(),
                    Math.round(inputs), Math.round(bid));
            if (PharmaLabPay.noBuyer(id)) r.check("money loop: no buyer takes " + id, bid == 0 && Prices.bids(id, day, ItemStack.EMPTY, "").isEmpty(), bid);
            r.check("money loop: no shop sells " + id, cheapest(id, day) == 0);
        }
    }

    private static double cheapest(String id, long day) {
        double best = 0;
        for (String sup : Catalog.suppliers()) {
            long u = Catalog.unit(sup, id, day, 64);
            if (u > 0 && (best == 0 || u < best)) best = u;
        }
        return best;
    }

    /** The three real machines and their clean-up. */
    private static final class Floor {
        private final Checks.Report r;
        private final ServerLevel lv;
        private final List<BlockPos> placed = new ArrayList<>();
        private final List<ChunkPos> forced = new ArrayList<>();
        private BlockPos at;
        private int firstLot;

        Floor(Checks.Report r) { this.r = r; this.lv = r.server.overworld(); }

        void start() {
            BlockPos spawn = lv.getSharedSpawnPos();
            at = new BlockPos(spawn.getX() & ~15, lv.getMaxBuildHeight() - 40, spawn.getZ() & ~15).offset(2, 0, 2);
            for (int cx = (at.getX() - 4) >> 4; cx <= (at.getX() + 28) >> 4; cx++)
                for (int cz = (at.getZ() - 12) >> 4; cz <= (at.getZ() + 8) >> 4; cz++)
                    if (lv.setChunkForced(cx, cz, true)) forced.add(new ChunkPos(cx, cz));
            r.after(60, this::noZone);
        }

        private ProductionMachineBlockEntity place(MachineType t, int dx) {
            BlockPos p = at.offset(dx, 0, 0);
            if (!lv.getBlockState(p).isAir()) return null;
            lv.setBlock(p, Machines.PRODUCTION.get(t).get().defaultBlockState().setValue(MultiblockControllerBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
            placed.add(p);
            return lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity be ? be : null;
        }

        private void block(BlockPos p, Block b) {
            if (!lv.getBlockState(p).isAir()) return;
            lv.setBlock(p, b.defaultBlockState(), Block.UPDATE_ALL);
            placed.add(p);
        }

        private static void feed(ProductionMachineBlockEntity be, int slot, String path, int n) {
            be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[slot], new ItemStack(item(path), n));
        }

        private static int in(ProductionMachineBlockEntity be) {
            int n = 0;
            for (int i : ProductionMachineBlockEntity.STOCK) n += be.inv.getStackInSlot(i).getCount();
            return n;
        }

        private static ItemStack out(ProductionMachineBlockEntity be) { return be.inv.getStackInSlot(ProductionMachineBlockEntity.OUT0); }

        private ProductionMachineBlockEntity reactor, packer, qc;

        private void noZone() {
            int lots = BatchData.get(r.server).lots.size();
            firstLot = lots == 0 ? 1 : BatchData.get(r.server).lots.get(lots - 1).number + 1;
            reactor = place(MachineType.PHARMA_REACTOR, 0);
            if (!r.check("a reactor can be placed at the test spot", reactor != null)) { end(); return; }
            CleanZone.forget();
            feed(reactor, 0, "formula_drum", 1);
            reactor.remoteRun("lab_powder_blend", 1);
            r.after(20, () -> {
                r.check("no roof and no air unit: the machine says not a clean zone", reactor.status() == ProductionMachineBlockEntity.Status.NOT_CLEAN, reactor.status());
                r.check("and uses no supplies", in(reactor) == 1 && !reactor.inProcess(), in(reactor));
                zone();
            });
        }

        private void zone() {
            int h = MachineType.PHARMA_REACTOR.h;
            for (int dx = 0; dx <= 20; dx++) block(at.offset(dx, Math.max(h, MachineType.PHARMA_BLISTER_LINE.h) + 1, 0), Blocks.GLASS);
            block(at.offset(4, 0, 4), PharmaLab.AIR_UNIT.get());
            CleanZone.forget();
            r.after(20, () -> {
                if (!r.check("with a roof and an air unit the cycle starts", reactor.inProcess(), reactor.status())) { end(); return; }
                reactor.devFinish();
                r.after(5, this::pack);
            });
        }

        private void pack() {
            r.check("the reactor made 2 powder blend", out(reactor).is(item("powder_blend")) && out(reactor).getCount() == 2, out(reactor));
            packer = place(MachineType.PHARMA_BLISTER_LINE, 8);
            if (!r.check("a packaging line can be placed", packer != null)) { end(); return; }
            CleanZone.forget();
            feed(packer, 0, "powder_blend", 1);
            feed(packer, 1, "pack_stock", 1);
            packer.remoteRun("lab_pack_rehydration_salts", 1);
            r.after(10, () -> {
                if (!r.check("packing starts", packer.inProcess(), packer.status())) { end(); return; }
                packer.devFinish();
                r.after(5, this::release);
            });
        }

        private void release() {
            ItemStack packed = out(packer);
            r.check("8 packets waiting for release", packed.is(item("rehydration_salts_unreleased")) && packed.getCount() == 8, packed);
            qc = place(MachineType.PHARMA_QC_LAB, 16);
            if (!r.check("a QC lab can be placed", qc != null)) { end(); return; }
            feed(qc, 0, "rehydration_salts_unreleased", packed.getCount());
            qc.remoteRun("lab_release_rehydration_salts", 1);
            r.after(10, () -> {
                if (!r.check("the QC lab starts without a clean zone of its own", qc.inProcess(), qc.status())) { end(); return; }
                qc.devFinish();
                r.after(5, () -> {
                    ItemStack done = out(qc);
                    r.check("8 released packets came out", done.is(item("rehydration_salts")) && done.getCount() == 8, done);
                    r.check("orders take them", Contracts.matches(done, "indcomplex:rehydration_salts", 1), done.getComponents());
                    BatchData.Lot last = null;
                    for (BatchData.Lot l : BatchData.get(r.server).lots) if (l.number >= firstLot) last = l;
                    r.check("the lot is on record as released", last != null && last.state == BatchData.RELEASED && last.quantity == 8);
                    end();
                });
            });
        }

        private void end() {
            for (BlockPos p : placed)
                if (lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity be)
                    for (int i = 0; i < be.inv.getSlots(); i++) be.inv.setStackInSlot(i, ItemStack.EMPTY);
            for (int i = placed.size() - 1; i >= 0; i--) lv.setBlock(placed.get(i), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (firstLot > 0) {
                BatchData d = BatchData.get(r.server);
                if (d.lots.removeIf(l -> l.number >= firstLot && l.owner == null)) d.setDirty();
            }
            for (ChunkPos c : forced) lv.setChunkForced(c.x, c.z, false);
            CleanZone.forget();
            r.after(5, () -> new LabRobotCheck(r).start());   // ends the check
        }
    }
}
