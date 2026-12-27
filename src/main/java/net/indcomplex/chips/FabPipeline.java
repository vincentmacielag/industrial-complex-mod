/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chips;

import net.indcomplex.machine.MachineType;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Triggers;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class FabPipeline {
    private FabPipeline() {}

    public static CompoundTag snapshot(MinecraftServer server, UUID player, String bizId) {
        CompoundTag out = new CompoundTag();
        PropertyData pd = PropertyData.get(server.overworld());
        OrderManager om = OrderManager.get(server);

        int waferMachines = 0, lithoMachines = 0, euvMachines = 0, filmMachines = 0;
        int packMachines = 0, labMachines = 0, smtMachines = 0, pcMachines = 0, burnMachines = 0;

        Map<String, MachineType> byId = new HashMap<>();
        for (MachineType t : MachineType.values()) byId.put(t.id, t);

        for (ShopRegistry.Rec r : ShopRegistry.get(server).recs.values()) {
            if (!"minecraft:overworld".equals(r.dim)) continue;
            Claim c = pd.claimAt(r.pos.getX(), r.pos.getZ());
            if (!belongs(c, player, bizId)) continue;
            MachineType t = byId.get(r.snap.getString("typeId"));
            if (t == null) continue;
            switch (t.kind) {
                case CRYSTAL, WAFER, SLICE -> waferMachines++;
                case LITHO -> lithoMachines++;
                case EUV -> euvMachines++;
                case THINFILM -> filmMachines++;
                case PACK -> packMachines++;
                case ELECTRONICS -> smtMachines++;
                case PCLINE -> pcMachines++;
                case BURNIN -> burnMachines++;
                default -> { if (t == MachineType.QUALITY_LAB) labMachines++; }
            }
        }

        int fabCrew = 0, pcCrew = 0;
        boolean hasCrystal = false, hasLitho = false, hasFilm = false, hasTest = false;
        boolean hasBoard = false, hasAssembler = false, hasBurnIn = false;
        for (IndustrialNpc npc : Triggers.hired(server)) {
            if (!player.equals(npc.owner())) continue;
            FabRole role = FabRole.of(npc.role());
            if (role == null) continue;
            if (role.plant == FabRole.Plant.CHIP) {
                fabCrew++;
                if (role == FabRole.CRYSTAL) hasCrystal = true;
                else if (role == FabRole.LITHO) hasLitho = true;
                else if (role == FabRole.FILM) hasFilm = true;
                else if (role == FabRole.TEST) hasTest = true;
            } else if (role.plant == FabRole.Plant.COMPUTER) {
                pcCrew++;
                if (role == FabRole.PC_BOARD) hasBoard = true;
                else if (role == FabRole.PC_ASSEMBLER) hasAssembler = true;
                else if (role == FabRole.PC_BURNIN) hasBurnIn = true;
            }
        }

        int s1Machines = waferMachines;
        int s2Machines = lithoMachines + euvMachines + filmMachines;
        int s3Machines = packMachines + labMachines;
        int s4Machines = smtMachines + pcMachines + burnMachines;

        // Status per stage: 0 = missing, 1 = partial/needs crew or lab, 2 = ready
        int s1 = s1Machines == 0 ? 0 : (hasCrystal ? 2 : 1);
        int s2 = (lithoMachines + euvMachines) == 0 ? 0 : (filmMachines == 0 && euvMachines == 0 ? 1 : (hasLitho && (hasFilm || euvMachines > 0) ? 2 : 1));
        int s3 = packMachines == 0 ? 0 : (labMachines == 0 ? 1 : (hasTest ? 2 : 1));
        int s4 = s4Machines == 0 ? 0 : ((hasBoard || hasAssembler || hasBurnIn) ? 2 : 1);

        String bottleneck;
        if (s1Machines == 0 && s2Machines == 0 && s3Machines == 0 && s4Machines == 0) {
            bottleneck = "No Chip Fab or Computer Plant machines placed yet. Place a Chip Fab or Electronics Line to begin.";
        } else if (s1Machines > 0 && !hasCrystal) {
            bottleneck = "Stage 1 (Wafer): Hire a Crystal Grower in My Company > Staff to run wafer production.";
        } else if (s2Machines > 0 && lithoMachines == 0 && euvMachines == 0) {
            bottleneck = "Stage 2 (Litho): Add a Lithography Cell or Lumarc EUV Scanner to print circuits onto wafers.";
        } else if (s2Machines > 0 && !hasLitho) {
            bottleneck = "Stage 2 (Litho): Hire a Lithography Engineer to automate mask & wafer printing.";
        } else if (packMachines > 0 && labMachines == 0) {
            bottleneck = "Stage 3 (Test): Add a CMM Quality Lab — finished wafers must pass inspection before dicing.";
        } else if (s3Machines > 0 && !hasTest) {
            bottleneck = "Stage 3 (Package): Hire a Test Technician to inspect wafers and package finished chips.";
        } else if (s4Machines > 0 && !hasBoard && !hasAssembler && !hasBurnIn) {
            bottleneck = "Stage 4 (PC/Server): Hire an Electronics Technician or Systems Assembler to build boards, servers & mission computers.";
        } else if (s1 == 2 && s2 == 2 && s3 == 2 && s4 == 2) {
            bottleneck = "Full Silicon-to-Server pipeline ready! Auto-feeds Data Centers, Avionics, Tanks, Jets & Warships via Supply Chains.";
        } else if (s4 == 2) {
            bottleneck = "Computer & Server Line ready (Stage 4). Add a Chip Fab (Stages 1-3) to produce your own chips in-house.";
        } else {
            bottleneck = "Chip Fab active! Add an Electronics Line + Computer Line (Stage 4) to assemble Servers & Mission Computers.";
        }

        out.putInt("s1M", s1Machines); out.putInt("s1St", s1);
        out.putInt("s2M", s2Machines); out.putInt("s2St", s2); out.putBoolean("euv", euvMachines > 0);
        out.putInt("s3M", s3Machines); out.putInt("s3St", s3); out.putBoolean("lab", labMachines > 0);
        out.putInt("s4M", s4Machines); out.putInt("s4St", s4);
        out.putInt("fabCrew", fabCrew);
        out.putInt("pcCrew", pcCrew);
        out.putInt("openOrders", (int) om.openOrders().stream().filter(o -> player.equals(o.owner)).count());
        out.putString("bottleneck", bottleneck);
        return out;
    }

    private static boolean belongs(Claim c, UUID player, String bizId) {
        if (c == null || c.owner == null) return false;
        if (bizId != null && !bizId.isEmpty()) return bizId.equals(c.biz);
        return player.equals(c.owner) || c.isMember(player);
    }
}
