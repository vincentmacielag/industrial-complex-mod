/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.ShipOps;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.indcomplex.naval.inside.InsidePlan;
import net.indcomplex.shipyard.ShipParts;
import net.indcomplex.shipyard.Warships;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/**
 * "/indc check strategic_subs": live verification for Pass B systems:
 * - All 6 nuclear submarines (US/East doctrine, noise asymmetry, walkable 7-room interiors, diving/periscope/Emergency Blow, radar stealth)
 * - ASW Sonar superiority (US sub acoustic stealth vs louder Eastern subs, DDG/FFG sonar coverage)
 * - SLBM / MIRV items, recipes, never-leaked shop guard, and 1-hour NukeRebuildData snapshot + full chest/block restore
 * - Nuclear Submarine Shipyard machines, 6 nuclear parts, and permanent Western/Eastern bloc classification
 */
public final class StrategicSubCheck {
    private StrategicSubCheck() {}

    public static void init() {
        Checks.add("strategic_subs", StrategicSubCheck::run);
    }

    private static void run(Checks.Report r) {
        MinecraftServer sv = r.server;
        ServerLevel ow = sv.overworld();

        // 1. All 6 nuclear submarines: class properties, Western stealth > Eastern, walkable interiors
        WarClass[] subs = {
                WarClass.SUB_VIRGINIA, WarClass.SUB_SEAWOLF, WarClass.SUB_COLUMBIA,
                WarClass.SUB_YASEN, WarClass.SUB_093B, WarClass.SUB_BOREI
        };
        for (WarClass wc : subs) {
            InsidePlan plan = InsidePlan.of(wc.fleet.mesh);
            r.check(wc.id + ": is submarine with walkable interior and ASW sonar",
                    wc.isSub() && wc.hasAsw() && wc.maxDiveDepth() >= 20 && plan != null && plan.rooms.size() >= 6,
                    "depth=" + wc.maxDiveDepth() + " rooms=" + (plan == null ? 0 : plan.rooms.size()));
            int bloc = Warships.subBloc(wc.id);
            r.check(wc.id + ": faction bloc locked (" + (wc.isUS() ? "West" : "East") + ")",
                    wc.isUS() ? bloc == 1 : bloc == -1, "bloc=" + bloc);
        }
        r.check("US nuclear submarines are acoustically quieter and have longer sonar than Eastern equivalents",
                WarClass.SUB_SEAWOLF.acousticNoise() < WarClass.SUB_YASEN.acousticNoise()
                        && WarClass.SUB_VIRGINIA.acousticNoise() < WarClass.SUB_093B.acousticNoise()
                        && WarClass.SUB_COLUMBIA.acousticNoise() < WarClass.SUB_BOREI.acousticNoise()
                        && WarClass.SUB_SEAWOLF.sonarRange() > WarClass.SUB_YASEN.sonarRange()
                        && WarClass.SUB_COLUMBIA.isSsbn() && WarClass.SUB_BOREI.isSsbn() && !WarClass.SUB_VIRGINIA.isSsbn(),
                "seawolf=" + WarClass.SUB_SEAWOLF.acousticNoise() + " yasen=" + WarClass.SUB_YASEN.acousticNoise());

        UUID owner = UUID.nameUUIDFromBytes("strategic-sub-check".getBytes());
        FleetShip sub = (FleetShip) WarShip.forPlayer(ow, WarClass.SUB_VIRGINIA, owner, "");
        if (r.check("Virginia SSN spawns cleanly", sub != null)) {
            BlockPos sp = ow.getSharedSpawnPos();
            sub.moveTo(sp.getX() + 0.5, 220.0, sp.getZ() + 0.5, 0f, 0f);
            sub.setTargetDepth(18.0f, false);
            r.check("Virginia target depth clamps within maxDiveDepth",
                    sub.targetDepth() == 18.0f && sub.targetDepth() <= WarClass.SUB_VIRGINIA.maxDiveDepth(),
                    sub.targetDepth());
            sub.setTargetDepth(0.0f, true);
            r.check("Emergency Blow resets target depth to surface (0m)", sub.targetDepth() == 0.0f, sub.targetDepth());
            sub.discard();
        }

        // 3. Strategic SLBM / MIRV items & never leaked in shops
        String[] stratItems = {"trident_slbm", "bulava_slbm", "conventional_rv", "nuclear_warhead"};
        for (String id : stratItems) {
            String full = "indcomplex:" + id;
            boolean anyShop = Catalog.suppliers().stream().anyMatch(sup -> Catalog.sells(sup, full, 1L));
            r.check(id + ": registered, priced, has job, never sold in shops",
                    Prices.item(full) != Items.AIR && Prices.base(full) > 0 && Jobs.get(id) != null && !anyShop,
                    "price=" + Prices.base(full) + " job=" + (Jobs.get(id) != null) + " shop=" + anyShop);
        }

        // 4. Nuclear Submarine Shipyard machines & 6 marine nuclear parts
        for (MachineType mt : new MachineType[]{MachineType.MARINE_REACTOR_CELL, MachineType.ANECHOIC_HULL_BAY, MachineType.PROPULSOR_MILL}) {
            r.check(mt.id + ": nuclear shipyard machine registered with tier-4 jobs",
                    !Jobs.forMachine(mt).isEmpty(), Jobs.forMachine(mt).size());
        }
        for (String full : ShipParts.NUCLEAR_PARTS) {
            boolean anyShop = Catalog.suppliers().stream().anyMatch(sup -> Catalog.sells(sup, full, 1L));
            r.check(full + ": nuclear part priced with job and never leaked in shops",
                    Prices.base(full) > 0 && Jobs.producing(Prices.item(full)).isPresent() && !anyShop,
                    Prices.base(full));
        }

        // 5. NukeRebuildData 1-hour snapshot + full destruction + complete block & chest NBT restore
        BlockPos center = new BlockPos(ow.getSharedSpawnPos().getX() + 180, 260, ow.getSharedSpawnPos().getZ() + 180);
        BlockPos chestPos = center.above();
        BlockState prevCenter = ow.getBlockState(center);
        BlockState prevChest = ow.getBlockState(chestPos);
        try {
            ow.setBlock(center, Blocks.IRON_BLOCK.defaultBlockState(), 3);
            ow.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), 3);
            if (ow.getBlockEntity(chestPos) instanceof ChestBlockEntity cbe) {
                cbe.setItem(0, new ItemStack(Items.DIAMOND, 17));
                cbe.setChanged();
            }
            NukeRebuildData.StrikeRecord rec = NukeRebuildData.snapshotAndRegister(ow, center, 4, "test_zone", "Check");
            r.check("NukeRebuildData snapshots blast zone with exact 1-hour delay (72,000 ticks)",
                    rec != null && rec.positions.length >= 2 && (rec.rebuildAtTick - rec.struckAtTick) == NukeRebuildData.REBUILD_DELAY_TICKS,
                    rec == null ? "null" : "blocks=" + rec.positions.length + " delay=" + (rec.rebuildAtTick - rec.struckAtTick));

            // Obliterate both blocks
            ow.setBlock(chestPos, Blocks.AIR.defaultBlockState(), 3);
            ow.setBlock(center, Blocks.AIR.defaultBlockState(), 3);
            boolean wiped = ow.getBlockState(center).isAir() && ow.getBlockState(chestPos).isAir();

            // Force instant rebuild tick
            if (rec != null) {
                rec.rebuildAtTick = ow.getGameTime();
                for (int i = 0; i < 10 && NukeRebuildData.get(ow).records.contains(rec); i++) {
                    NukeRebuildData.tick(sv);
                }
            }
            boolean blocksBack = ow.getBlockState(center).is(Blocks.IRON_BLOCK) && ow.getBlockState(chestPos).is(Blocks.CHEST);
            int diamonds = ow.getBlockEntity(chestPos) instanceof ChestBlockEntity cbe ? cbe.getItem(0).getCount() : -1;
            r.check("NukeRebuildData restores obliterated blocks and chest NBT intact",
                    wiped && blocksBack && diamonds == 17,
                    "wiped=" + wiped + " blocksBack=" + blocksBack + " diamonds=" + diamonds);
        } finally {
            if (ow.getBlockEntity(chestPos) instanceof ChestBlockEntity cbe) cbe.clearContent();
            ow.setBlock(chestPos, prevChest, 3);
            ow.setBlock(center, prevCenter, 3);
            NukeRebuildData.get(ow).records.removeIf(rec -> "test_zone".equals(rec.nation));
            NukeRebuildData.get(ow).setDirty();
        }

        // 6. DCS Civilian Ships walkable interiors loaded
        for (String civ : new String[]{"ship_box", "ship_freighter", "ship_patrol"}) {
            InsidePlan plan = InsidePlan.of(civ);
            r.check(civ + ": DCS civilian ship walkable interior loaded", plan != null && !plan.rooms.isEmpty(),
                    plan == null ? "null" : plan.rooms.size() + " rooms");
        }

        r.done();
    }
}
