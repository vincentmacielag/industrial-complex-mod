/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.datacenter;

import net.indcomplex.business.BizData;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabPipeline;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class DcChipsCheck {
    private DcChipsCheck() {}

    public static void run(Checks.Report r) {
        MinecraftServer server = r.server;
        ServerLevel lv = server.overworld();
        var p = FakePlayerFactory.getMinecraft(lv);

        // 1. Data center site detection: racks, switches, servers, cooling kW, power
        Hosting.Site healthy = Hosting.work(6, 2, 0, 2, 20, false, 24, 8);
        healthy.power = true;
        int[] cap = Hosting.cooledBreakdown(List.of(healthy));
        r.check("dc: detects 6 compute + 2 storage cooled with own generator (0 bill)",
                cap[0] == 6 && cap[1] == 2 && cap[5] == 8 && healthy.generator && healthy.bill == 0,
                "c=" + cap[0] + " s=" + cap[1] + " cooled=" + cap[5] + " bill=" + healthy.bill);

        // 2. Sign NPC Company contract (2 compute) + Country contract (4 compute), prevent over-allocation
        UUID testOwner = UUID.nameUUIDFromBytes("indc_check_dc_chips_owner".getBytes());
        DcData data = DcData.get(server);
        data.rentals.remove(testOwner);
        try {
            String err1 = Rentals.sign(p, testOwner, List.of(healthy), "meridian_erp");
            r.check("rental: sign NPC Company contract (Meridian Cloud ERP, 2 compute)", err1 == null, err1);

            String err2 = Rentals.sign(p, testOwner, List.of(healthy), "verdant_commerce");
            r.check("rental: sign Country contract (Verdant Commerce Mesh, 4 compute)", err2 == null, err2);

            List<Rentals.Rental> mine = data.rentals.getOrDefault(testOwner, List.of());
            int[] alloc = Rentals.allocated(mine);
            r.check("rental: allocated 6 of 6 compute servers across 2 tenants",
                    mine.size() == 2 && alloc[0] == 6 && alloc[3] == 6,
                    "tenants=" + mine.size() + " allocC=" + alloc[0]);

            // Over-allocation check: 0 compute left, so Bluewater (needs 2 compute + 2 storage) MUST be rejected!
            String errOver = Rentals.sign(p, testOwner, List.of(healthy), "bluewater_logistics");
            r.check("rental: prevents over-allocating beyond free cooled servers",
                    errOver != null && errOver.contains("free cooled Compute"), errOver);

            // 3. Payout on full game day (24,000 ticks) when cooled & powered -> company account
            double dayPay = Rentals.step(mine, List.of(healthy), Wear.DAY);
            long expected = Rentals.offer("meridian_erp").dailyPay() + Rentals.effectiveDailyPay(Rentals.offer("verdant_commerce"), Rentals.standing(p, Rentals.offer("verdant_commerce")));
            r.check("rental: pays exact daily income per game day when cooled & powered (" + Math.round(dayPay) + ")",
                    Math.abs(dayPay - expected) < 0.01, "got=" + dayPay + " want=" + expected);

            // Verify deposit into company account
            BizData bd = BizData.get(server);
            BizData.Biz biz = new BizData.Biz();
            biz.id = "dc_chips_check_co";
            biz.name = "DC Chips Check Co";
            biz.members.put(p.getUUID(), BizData.OWNER);
            bd.biz.put(biz.id, biz);
            try {
                boolean paid = Hosting.payCompany(p, biz.id, Math.round(dayPay));
                r.check("rental: daily payout deposits cleanly into company account",
                        paid && biz.balance == Math.round(dayPay), "bal=" + biz.balance);
            } finally {
                bd.biz.remove(biz.id);
                bd.setDirty();
            }

            // 4. Cooling failure pauses payout ($0) cleanly without deleting servers
            Hosting.Site uncooled = Hosting.work(6, 2, 0, 0, 20, false, 24, 8);
            uncooled.power = true;
            double coldPay = Rentals.step(mine, List.of(uncooled), Wear.DAY);
            r.check("rental: cooling failure pauses payout ($0) and flags fault without deleting servers",
                    coldPay == 0.0 && mine.size() == 2 && mine.get(0).faulted && mine.get(0).misses == 1 && uncooled.compute == 6,
                    "pay=" + coldPay + " fault=" + mine.get(0).faulted + " misses=" + mine.get(0).misses);

            // 5. Save/load persistence through NBT
            mine.get(0).dayTicks = 6000;
            mine.get(0).upTicks = 6000;
            CompoundTag saved = data.save(new CompoundTag(), lv.registryAccess());
            DcData reloaded = DcData.load(saved, lv.registryAccess());
            List<Rentals.Rental> rel = reloaded.rentals.get(testOwner);
            r.check("rental: persists cleanly through save and load",
                    rel != null && rel.size() == 2
                            && rel.get(0).offer.id().equals("meridian_erp")
                            && rel.get(0).lockedDailyPay == mine.get(0).lockedDailyPay
                            && rel.get(0).dayTicks == 6000 && rel.get(0).upTicks == 6000
                            && rel.get(0).totalEarned == mine.get(0).totalEarned,
                    rel == null ? "null" : "size=" + rel.size());
        } finally {
            data.rentals.remove(testOwner);
            data.setDirty();
        }

        // 6. Chip Fab -> Electronics / Computer Line -> Downstream Supply Chain linkage
        BlockPos base = new BlockPos(2600, 250, 2600);
        BlockPos smtPos = base;
        BlockPos pcPos = base.east(20);
        BlockPos packPos = base.east(40);
        for (BlockPos bp : List.of(smtPos, pcPos, packPos)) lv.setChunkForced(bp.getX() >> 4, bp.getZ() >> 4, true);
        try {
            boolean okSmt = DevCommands.place(lv, smtPos, Direction.SOUTH, MachineType.SMT_LINE);
            boolean okPc = DevCommands.place(lv, pcPos, Direction.SOUTH, MachineType.COMPUTER_LINE);
            boolean okPack = DevCommands.place(lv, packPos, Direction.SOUTH, MachineType.ASSEMBLY_TEST_LINE);
            ProductionMachineBlockEntity smt = lv.getBlockEntity(smtPos) instanceof ProductionMachineBlockEntity b ? b : null;
            ProductionMachineBlockEntity pc = lv.getBlockEntity(pcPos) instanceof ProductionMachineBlockEntity b ? b : null;
            ProductionMachineBlockEntity pack = lv.getBlockEntity(packPos) instanceof ProductionMachineBlockEntity b ? b : null;

            Set<String> smtTakes = smt != null ? FabCrew.takes(FabRole.PC_BOARD, smt) : null;
            Set<String> pcTakes = pc != null ? FabCrew.takes(FabRole.PC_ASSEMBLER, pc) : null;
            Set<String> packTakes = pack != null ? FabCrew.takes(FabRole.TEST, pack) : null;

            Job missionJob = Jobs.get("mission_computer");
            Job serverJob = Jobs.get("compute_server");
            Job aiServerJob = Jobs.get("ai_server");
            Job procChipJob = Jobs.get("processor_chip");

            r.check("chain: Electronics Line (PC_BOARD) runs servers & boards for downstream contracts",
                    okSmt && smtTakes != null && smtTakes.isEmpty() && serverJob != null && smt.jobs().contains(serverJob)
                            && (!DataCenter.CHIPS || (aiServerJob != null && smt.jobs().contains(aiServerJob))),
                    "smtTakes=" + smtTakes);
            r.check("chain: Computer Assembly Line (PC_ASSEMBLER) runs mission_computer for defense/shipyard contracts",
                    okPc && pcTakes != null && pcTakes.isEmpty() && missionJob != null && pc.jobs().contains(missionJob),
                    "pcTakes=" + pcTakes);
            r.check("chain: Chip Fab (TEST) produces processor_chip/ai_chip feeding Computer & Defense lines",
                    okPack && packTakes != null && packTakes.isEmpty() && procChipJob != null && pack.jobs().contains(procChipJob),
                    "packTakes=" + packTakes);

            CompoundTag pipe = FabPipeline.snapshot(server, p.getUUID(), "");
            r.check("pipeline: FabPipeline snapshot builds cleanly with plain-English status",
                    pipe.contains("bottleneck") && !pipe.getString("bottleneck").isEmpty() && pipe.contains("s1St") && pipe.contains("s4St"),
                    pipe.getString("bottleneck"));
        } finally {
            for (BlockPos bp : Multiblock.cells(smtPos, Direction.SOUTH, MachineType.SMT_LINE)) lv.setBlock(bp, Blocks.AIR.defaultBlockState(), 3);
            for (BlockPos bp : Multiblock.cells(pcPos, Direction.SOUTH, MachineType.COMPUTER_LINE)) lv.setBlock(bp, Blocks.AIR.defaultBlockState(), 3);
            for (BlockPos bp : Multiblock.cells(packPos, Direction.SOUTH, MachineType.ASSEMBLY_TEST_LINE)) lv.setBlock(bp, Blocks.AIR.defaultBlockState(), 3);
            for (BlockPos bp : List.of(smtPos, pcPos, packPos)) lv.setChunkForced(bp.getX() >> 4, bp.getZ() >> 4, false);
        }

        // 7. Live DcNet snapshot test on temporary console + rack + cooler
        BlockPos dcBase = new BlockPos(2700, 250, 2700);
        lv.setChunkForced(dcBase.getX() >> 4, dcBase.getZ() >> 4, true);
        PropertyData pd = PropertyData.get(lv);
        Claim claim = new Claim(Claim.Kind.DEED, -912);
        claim.x0 = dcBase.getX() - 4; claim.x1 = dcBase.getX() + 4;
        claim.z0 = dcBase.getZ() - 4; claim.z1 = dcBase.getZ() + 4;
        claim.y0 = dcBase.getY() - 2; claim.y1 = dcBase.getY() + 4;
        claim.owner = p.getUUID();
        claim.ownerName = "dc_chips_check";
        pd.deeds.add(0, claim);
        try {
            lv.setBlock(dcBase, DataCenter.CONSOLE.get().defaultBlockState(), 3);
            lv.setBlock(dcBase.east(1), DataCenter.RACK.get().defaultBlockState(), 3);
            lv.setBlock(dcBase.east(2), DataCenter.COOLER.get().defaultBlockState(), 3);
            DcBE con = (DcBE) lv.getBlockEntity(dcBase);
            DcBE rack = (DcBE) lv.getBlockEntity(dcBase.east(1));
            DcBE cooler = (DcBE) lv.getBlockEntity(dcBase.east(2));
            if (cooler != null) cooler.changed();
            con.insert(p, new ItemStack(DataCenter.ITEMS.get("fiber_cable").get(), 8));
            rack.insert(p, new ItemStack(DataCenter.ITEMS.get("network_switch").get(), 1));
            rack.insert(p, new ItemStack(DataCenter.ITEMS.get("compute_server").get(), 1));
            rack.insert(p, new ItemStack(DataCenter.ITEMS.get("compute_server").get(), 1));
            CompoundTag snap = DcNet.snapshot(p, dcBase, "", true);
            r.check("console: DcNet snapshot reports racks, fiber uplink, servers, cooling kW, and offers",
                    snap.getInt("racks") >= 1 && snap.getInt("fiber") == 8 && snap.getInt("inst") >= 2
                            && snap.getDouble("coolKw") >= 10.0 && !snap.getList("offers", 10).isEmpty(),
                    "racks=" + snap.getInt("racks") + " inst=" + snap.getInt("inst") + " coolKw=" + snap.getDouble("coolKw"));
        } finally {
            lv.setBlock(dcBase, Blocks.AIR.defaultBlockState(), 3);
            lv.setBlock(dcBase.east(1), Blocks.AIR.defaultBlockState(), 3);
            lv.setBlock(dcBase.east(2), Blocks.AIR.defaultBlockState(), 3);
            pd.deeds.remove(claim);
            pd.setDirty();
            lv.setChunkForced(dcBase.getX() >> 4, dcBase.getZ() >> 4, false);
        }

        r.done();
    }
}
