/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Prices;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** /indc check platemill: the mill stands, rolls all four metals, and takes exactly two ingots a plate. */
final class PlateMillCheck {
    private PlateMillCheck() {}

    static void register() { Checks.add("platemill", PlateMillCheck::run); }

    /**
     * Buy the ingots at the day's cheapest shop, roll, sell to whoever pays most (any dealer, or a counter customer). The crafting
     * table has always made the same trade, so this only measures it: a gain here is the price table's, not the mill's.
     */
    private static void money(Checks.Report r) {
        long day = net.indcomplex.economy.Bank.now(r.server) / net.indcomplex.economy.ContractBoard.DAY;
        for (Metal m : PlateMill.METALS) {
            String plate = "indcomplex:" + m.id + "_plate", bar = "indcomplex:" + m.id + "_ingot";
            int gains = 0;
            double worst = -1e9, in = 0, out = 0;
            for (long d = day; d < day + 30; d++) {
                double cost = 2 * net.indcomplex.economy.PriceRules.cheapest(bar, d);
                double pay = Math.max(Prices.topBid(plate, d), Math.min(net.indcomplex.economy.PriceRules.value(plate), net.indcomplex.economy.PriceRules.cap(plate, d)));
                if (cost <= 0) continue;
                if (pay > cost) gains++;
                if (pay - cost > worst) { worst = pay - cost; in = cost; out = pay; }
            }
            long[] ex = net.indcomplex.economy.Contracts.exportSample(r.server, plate);
            net.indcomplex.IndComplex.LOG.info("CHECK platemill money {}: days of 30 with a gain {} | best day: 2 ingots {} plate {} | export order per plate {} ({} orders in 600 boards)",
                    m.id, gains, Math.round(in), Math.round(out), ex[1] > 0 ? ex[2] / ex[1] : 0, ex[0]);
        }
    }

    private static void run(Checks.Report r) {
        ServerLevel l = r.server.overworld();
        BlockPos o = new BlockPos(3000, 250, 3000);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) l.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, true);
        int step = 20;
        for (Metal m : PlateMill.METALS) {
            Job j = Jobs.get(PlateMill.jobId(m));
            r.after(step, () -> {
                r.check("mill placed for " + j.id(), DevCommands.place(l, o, Direction.SOUTH, MachineType.PLATE_MILL));
                if (l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) {
                    DevCommands.load(be, j.id());
                    for (int s : ProductionMachineBlockEntity.STOCK) be.inv.setStackInSlot(s, ItemStack.EMPTY);
                    be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[0], new ItemStack(Materials.INGOT.get(m).get(), 8));   // one cycle of four
                }
            });
            r.after(step + 4, () -> { if (l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) be.devFinish(); });
            r.after(step + 8, () -> {
                if (!(l.getBlockEntity(o) instanceof ProductionMachineBlockEntity be)) { r.check("mill still there", false); return; }
                int plates = 0, ingots = 0;
                for (int s = 0; s < ProductionMachineBlockEntity.SLOTS; s++) {
                    ItemStack st = be.inv.getStackInSlot(s);
                    if (st.is(Materials.PLATE.get(m).get())) plates += st.getCount();
                    if (st.is(Materials.INGOT.get(m).get())) ingots += st.getCount();
                }
                r.check("rolls " + m.id + " plate, 2 ingots each", plates == 4 && ingots == 0, plates + " plates, " + ingots + " ingots left, " + be.status());
                long plate = Prices.base("indcomplex:" + m.id + "_plate"), ingot = Prices.base("indcomplex:" + m.id + "_ingot");
                net.indcomplex.IndComplex.LOG.info("CHECK platemill price {} ingot {} plate {}", m.id, ingot, plate);
                be.remoteStop();
                for (int s = 0; s < ProductionMachineBlockEntity.SLOTS; s++) be.inv.setStackInSlot(s, ItemStack.EMPTY);
            });
            step += 12;
        }
        r.after(step, () -> {
            money(r);
            var chain = net.indcomplex.economy.OrderPay.chainForCheck("indcomplex:steel_plate");
            r.check("order pay does not count the mill for plate", !chain.contains(MachineType.PLATE_MILL), chain);
            r.check("robot order without a mill asks for plate, as before", net.indcomplex.orders.PlateOrderCheck.run(false));
            r.check("robot order with a mill rolls the plate", net.indcomplex.orders.PlateOrderCheck.run(true));
            l.removeBlock(o, false);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) l.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, false);
            r.done();
        });
    }
}
