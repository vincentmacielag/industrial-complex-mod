/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.goods;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineItems.Upgrade;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** "/indc check goods": no player and no blocks needed. */
final class GoodsCheck {
    private GoodsCheck() {}

    private static ProductionMachineBlockEntity machine(MachineType t, Upgrade... ups) {
        var be = new ProductionMachineBlockEntity(BlockPos.ZERO, Machines.PRODUCTION.get(t).get().defaultBlockState());
        for (int i = 0; i < ups.length; i++) be.inv.setStackInSlot(ProductionMachineBlockEntity.UP0 + i, new ItemStack(Machines.UPGRADES.get(ups[i]).get()));
        return be;
    }

    private static void workholding(Checks.Report r) {
        var mill = machine(MachineType.CNC_MILL, Upgrade.VISE, Upgrade.END_MILL);
        r.check("vise and end mills speed a mill up", Math.abs(Goods.speed(mill) - 1.38f) < 0.001f, Goods.speed(mill));
        r.check("a chuck does nothing on a mill", Goods.speed(machine(MachineType.CNC_MILL, Upgrade.CHUCK)) == 1f);
        r.check("a chuck speeds a lathe up", Math.abs(Goods.speed(machine(MachineType.CNC_LATHE, Upgrade.CHUCK)) - 1.2f) < 0.001f);
        r.check("a collet sometimes raises the grade", Goods.betterGrade(machine(MachineType.CNC_LATHE, Upgrade.COLLET), 0.1f)
                && !Goods.betterGrade(machine(MachineType.CNC_LATHE, Upgrade.COLLET), 0.9f) && !Goods.betterGrade(machine(MachineType.CNC_LATHE), 0.1f));
        Goods.wear(mill);
        ItemStack set = mill.inv.getStackInSlot(ProductionMachineBlockEntity.UP0 + 1);
        r.check("end mills wear by one a cycle", set.getDamageValue() == 1, set.getDamageValue());
        set.setDamageValue(set.getMaxDamage() - 1);
        Goods.wear(mill);
        r.check("a worn out set is gone, the vise stays", mill.inv.getStackInSlot(ProductionMachineBlockEntity.UP0 + 1).isEmpty()
                && !mill.inv.getStackInSlot(ProductionMachineBlockEntity.UP0).isEmpty());
    }

    static void run(Checks.Report r) {
        for (String id : Goods.JOBS) {
            Job j = Jobs.get(id);
            if (!r.check("job is registered: " + id, j != null)) continue;
            r.check("output exists: " + id, j.result().getItem() != Items.AIR && BuiltInRegistries.ITEM.getKey(j.result().getItem()).getPath().equals(id), j.result());
            boolean ins = true;
            for (Job.Input in : j.inputs()) for (ItemStack s : in.ingredient().getItems()) ins &= !s.is(Items.BARRIER);
            r.check("every input exists: " + id, ins);
            r.check("has a price: " + id, Prices.priced("indcomplex:" + id), Prices.base("indcomplex:" + id));
            r.check("a machine makes it: " + id, !net.indcomplex.machine.MakesIndex.machinesFor(j.result().getItem()).isEmpty());
        }
        for (String id : Goods.BUYERS) {
            var c = net.indcomplex.clients.Customers.ALL.get(id);
            r.check("customer buys all its goods: " + id, c != null && net.indcomplex.clients.Customers.goods(id).size() == c.goods().size(), net.indcomplex.clients.Customers.goods(id));
        }
        workholding(r);
        var mri = MriBlock.shape(net.minecraft.core.Direction.NORTH).bounds();
        r.check("the whole scanner is solid: both sides, the top and the bed", mri.minX == -0.5 && mri.maxX == 1.5 && mri.maxY > 1.9 && mri.minZ < -0.9, mri);
        var bed = MriBlock.shape(net.minecraft.core.Direction.EAST).bounds();
        r.check("its shape turns with it", bed.maxX > 1.9 && bed.minZ == -0.5 && bed.maxZ == 1.5, bed);
        var lv = r.server.overworld();
        var spot = new net.minecraft.core.BlockPos(lv.getSharedSpawnPos().getX(), lv.getMaxBuildHeight() - 12, lv.getSharedSpawnPos().getZ());
        var before = lv.getBlockState(spot);
        lv.setBlock(spot, Goods.MRI_SCANNER.get().defaultBlockState(), 2);
        r.check("you cannot walk into the bed in the next block",
                !lv.noBlockCollision(null, new net.minecraft.world.phys.AABB(spot.getX() + 0.4, spot.getY() + 0.1, spot.getZ() - 0.7, spot.getX() + 0.6, spot.getY() + 0.5, spot.getZ() - 0.5)));
        lv.setBlock(spot, before, 2);
        for (String id : new String[]{"hip_implant", "prosthetic_hand"})
            r.check("a hospital buys " + id, net.indcomplex.core.Shops.BUYERS.get("civic_health").of("indcomplex:" + id, 0) > 0);
        r.check("27 goods items have a tooltip", GoodsTips.TIPS.size() == 27
                && GoodsTips.TIPS.keySet().stream().allMatch(k -> BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", k))), GoodsTips.TIPS.size());
        r.check("a shop coffee is worth less than the beans in it",
                Prices.base("indcomplex:coffee") < Goods.BEANS_PER_CUP * Prices.base("minecraft:cocoa_beans"), Prices.base("minecraft:cocoa_beans"));
        r.done();
    }
}
