/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.yard;

import com.mojang.authlib.GameProfile;
import net.indcomplex.airdef.AirDefBlocks;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.ShoreBattery;
import net.indcomplex.factions.ShoreBatteryBE;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.naval.CoastalAsmBE;
import net.indcomplex.naval.CoastalAsmBlock;
import net.indcomplex.naval.CoastalDefPart;
import net.indcomplex.naval.CoastalDefense;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.HeavyNavalRadarBE;
import net.indcomplex.naval.HeavyNavalRadarBlock;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.NavalData;
import net.indcomplex.naval.NavalWar;
import net.indcomplex.naval.ShipMissileEntity;
import net.indcomplex.naval.ShipOps;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryBE;
import net.indcomplex.shipyard.DockBuilder;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.shipyard.DockOps;
import net.indcomplex.shipyard.ShipModel;
import net.indcomplex.shipyard.ShipTypes;
import net.indcomplex.shipyard.Shipyard;
import net.indcomplex.shipyard.Warships;
import net.indcomplex.shipyard.Welders;
import net.indcomplex.shipyard.YardHook;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class CoastalYardCheck {
    private CoastalYardCheck() {}

    private static final int OX = 31400, OZ = 31400;
    private static final int SEA_Y = 63, DECK_Y = 65;
    private static final int CLAIM_ID = 994388;

    static void run(Checks.Report r) {
        MinecraftServer sv = r.server;
        ServerLevel ow = sv.overworld();
        PropertyData pd = PropertyData.get(ow);
        GameProfile gp = new GameProfile(UUID.nameUUIDFromBytes("coastal-yard-check".getBytes()), "coastal_yard");
        ServerPlayer player = new ServerPlayer(sv, ow, gp, net.minecraft.server.level.ClientInformation.createDefault());
        player.connection = FakePlayerFactory.get(ow, gp).connection;

        long bank0 = EconData.get(sv).balance(player.getUUID());
        YardHook.Fleet prevHook = YardHook.fleet;
        List<WarShip> spawnedShips = new ArrayList<>();
        List<ShipMissileEntity> spawnedMissiles = new ArrayList<>();
        CoastalYardData.Entry builtEntry = null;
        BlockPos westAsmPos = null, eastAsmPos = null, radarPos = null, shoreBatPos = null;

        int minX = OX - 104, maxX = OX + 104;
        int minZ = OZ - 192, maxZ = OZ + 72;

        Claim claim = new Claim(Claim.Kind.DEED, CLAIM_ID);
        claim.x0 = minX; claim.z0 = minZ; claim.x1 = maxX; claim.z1 = OZ + 4;
        claim.owner = player.getUUID(); claim.ownerName = "coastal_yard";

        try {
            // 0. Load chunks & sculpt synthetic coastline (flat owned shore + 7m-deep ocean seaward)
            for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
                for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                    ow.setChunkForced(cx, cz, true);
                }
            }
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (z <= OZ) {
                        ow.setBlock(mp.set(x, DECK_Y - 1, z), Blocks.DIRT.defaultBlockState(), 2 | 16);
                        ow.setBlock(mp.set(x, DECK_Y, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
                    } else {
                        ow.setBlock(mp.set(x, SEA_Y - 7, z), Blocks.SAND.defaultBlockState(), 2 | 16);
                        for (int y = SEA_Y - 6; y <= SEA_Y - 1; y++) ow.setBlock(mp.set(x, y, z), Blocks.WATER.defaultBlockState(), 2 | 16);
                    }
                }
            }

            // ---------------- 1. Coastline Survey Validation ----------------
            CoastalYardSurvey.Result unowned = CoastalYardSurvey.survey(ow, player, new BlockPos(OX, DECK_Y + 1, OZ - 4), Direction.SOUTH, CoastalYardSurvey.Tier.MEDIUM, false);
            r.check("survey rejects unowned coastline", !unowned.ok() && unowned.reason().toLowerCase().contains("own"), unowned.reason());

            pd.deeds.add(claim);

            CoastalYardSurvey.Result inland = CoastalYardSurvey.survey(ow, player, new BlockPos(OX, DECK_Y + 1, OZ - 110), Direction.SOUTH, CoastalYardSurvey.Tier.MEDIUM, false);
            r.check("survey rejects inland site without open water", !inland.ok(), inland.reason());

            CoastalYardSurvey.Result valid = CoastalYardSurvey.survey(ow, player, new BlockPos(OX, DECK_Y + 1, OZ - 4), Direction.SOUTH, CoastalYardSurvey.Tier.MEDIUM, false);
            r.check("survey accepts valid owned coastline with open deep water",
                    valid.ok() && valid.seaDir() == Direction.SOUTH && valid.avgDepth() >= 4 && valid.waterPct() >= 70,
                    valid.reason() + " depth=" + valid.avgDepth() + " water=" + valid.waterPct());

            // ---------------- 2. Step 1: Build Base Coastal Shipyard ----------------
            EconData.get(sv).add(player.getUUID(), 85_000_000L, "check fund", Bank.day(sv));
            long preBuildBal = EconData.get(sv).balance(player.getUUID());
            CoastalYardBuilder.BuildOutcome built = CoastalYardBuilder.buildForPlayer(player, valid, "Check Naval Yard", CoastalYardSurvey.Tier.MEDIUM.price);
            builtEntry = built.entry();
            r.check("Step 1: Base Coastal Shipyard builds cleanly and charges exact $8.5M tier price",
                    built.ok() && builtEntry != null && !builtEntry.wingManufacturing && !builtEntry.wingNavalPort && !builtEntry.wingNavalControl
                            && preBuildBal - EconData.get(sv).balance(player.getUUID()) == CoastalYardSurvey.Tier.MEDIUM.price,
                    built.message());

            if (builtEntry != null) {
                DockDef dock = DockDef.get(builtEntry.id);
                DockData.State st = DockData.get(ow).docks.get(builtEntry.id);
                Claim dockClaim = DockBuilder.claimOf(ow, dock);
                boolean hasBoard = ow.getBlockState(builtEntry.boardPos).is(Shipyard.BOARD.get());
                boolean hasGantry = !ow.getBlockState(dock.at(-(int) (dock.L * 0.28), 0, builtEntry.deckY + 21)).isAir();
                r.check("Base Shipyard registers dynamic drydock, owned claim, Project Board & Gantry Crane",
                        dock != null && dock.dynamic && st != null && st.built && dockClaim != null && dockClaim.isMember(player.getUUID()) && hasBoard && hasGantry,
                        "board=" + hasBoard + " gantry=" + hasGantry);

                // Prerequisite gates work before wings are added
                CoastalYardOps.OpResult blockedFit = CoastalYardOps.installEquipment(player, builtEntry, CoastalYardOps.EquipSlot.FITTING_BAY, CoastalYardOps.EquipSlot.FITTING_BAY.price);
                CoastalYardOps.OpResult blockedHarbor = CoastalYardOps.hireStaff(player, builtEntry, CoastalYardOps.StaffRole.HARBOR_CREW, CoastalYardOps.StaffRole.HARBOR_CREW.fee);
                CoastalYardOps.OpResult blockedCtrlOp = CoastalYardOps.hireStaff(player, builtEntry, CoastalYardOps.StaffRole.CONTROL_OP, CoastalYardOps.StaffRole.CONTROL_OP.fee);
                r.check("prerequisite gates block locked equipment & staff until modular wings are added",
                        !blockedFit.ok() && !blockedHarbor.ok() && !blockedCtrlOp.ok(),
                        blockedFit.message() + " | " + blockedHarbor.message());

                // ---------------- 3. Step 2: Add All 4 Modular Wings (including Western Nuclear Sub Complex) ----------------
                CoastalYardBuilder.BuildOutcome mfg = CoastalYardBuilder.addWingForPlayer(player, builtEntry, CoastalYardBuilder.Wing.MANUFACTURING, CoastalYardBuilder.Wing.MANUFACTURING.price);
                CoastalYardBuilder.BuildOutcome port = CoastalYardBuilder.addWingForPlayer(player, builtEntry, CoastalYardBuilder.Wing.NAVAL_PORT, CoastalYardBuilder.Wing.NAVAL_PORT.price);
                CoastalYardBuilder.BuildOutcome ctrl = CoastalYardBuilder.addWingForPlayer(player, builtEntry, CoastalYardBuilder.Wing.NAVAL_CONTROL, CoastalYardBuilder.Wing.NAVAL_CONTROL.price);
                CoastalYardBuilder.BuildOutcome nuc = CoastalYardBuilder.addWingForPlayer(player, builtEntry, CoastalYardBuilder.Wing.NUCLEAR_SUB_HALL, CoastalYardBuilder.Wing.NUCLEAR_SUB_HALL.price, 1);

                NavalData.Port navPort = NavalData.get(ow).nearest(builtEntry.harborPos, 4);
                boolean hasHarbor = ow.getBlockState(builtEntry.harborPos).is(Naval.HARBOR_MASTER.get());
                boolean hasPier = !ow.getBlockState(builtEntry.pierPos.below()).isAir();
                boolean hasWeaponsFloor = !ow.getBlockState(builtEntry.weaponsHallPos.below()).isAir();
                int[] cb = CoastalYardBuilder.controlBounds(dock);
                boolean hasControlConsole = ow.getBlockState(dock.at(cb[0] + 4, (cb[2] + cb[3]) / 2 - 2, builtEntry.deckY + 1)).is(AirDefBlocks.STATION.get());
                boolean hasRadarDome = !ow.getBlockState(dock.at((cb[0] + cb[1]) / 2, (cb[2] + cb[3]) / 2, builtEntry.deckY + 18)).isAir();

                r.check("Step 2: All 4 modular wings build cleanly (Manufacturing, Naval Port, Naval Control, Nuclear Sub Complex)",
                        mfg.ok() && port.ok() && ctrl.ok() && nuc.ok()
                                && builtEntry.wingManufacturing && builtEntry.wingNavalPort && builtEntry.wingNavalControl && builtEntry.wingNuclearSub && builtEntry.subBloc == 1
                                && hasHarbor && hasPier && hasWeaponsFloor && hasControlConsole && hasRadarDome
                                && navPort != null && navPort.playerPort && navPort.isOwnerOrMember(player.getUUID()),
                        "mfg=" + mfg.ok() + " port=" + port.ok() + " ctrl=" + ctrl.ok() + " nuc=" + nuc.ok() + " console=" + hasControlConsole + " dome=" + hasRadarDome);

                // ---------------- 4. Step 3: 1-Click Buy & Auto-Install Equipment ----------------
                int eqOk = 0;
                for (CoastalYardOps.EquipSlot slot : CoastalYardOps.EquipSlot.values()) {
                    CoastalYardOps.OpResult res = CoastalYardOps.installEquipment(player, builtEntry, slot, slot.price);
                    BlockPos origin = CoastalYardOps.equipOrigin(dock, builtEntry.deckY, slot);
                    if (res.ok() && ow.getBlockEntity(origin) instanceof ProductionMachineBlockEntity) eqOk++;
                }
                r.check("Step 3: 1-click auto-install places all 7 shipyard & manufacturing machines onto predesigned pads",
                        eqOk == CoastalYardOps.EquipSlot.values().length && builtEntry.installedEquip.size() == CoastalYardOps.EquipSlot.values().length,
                        "installed=" + eqOk + "/" + CoastalYardOps.EquipSlot.values().length);

                // ---------------- 5. End-to-End Warship Build using Auto-Installed Equipment ----------------
                int[] launchedCount = {0};
                YardHook.fleet = new YardHook.Fleet() {
                    @Override public boolean exists(String id) { return "ffg_w".equals(id) || "ddg_w".equals(id); }
                    @Override public boolean deliver(ServerLevel lv, BlockPos at, float yaw, String id, UUID owner) {
                        if (player.getUUID().equals(owner) && "ffg_w".equals(id)) { launchedCount[0]++; return true; }
                        return false;
                    }
                };
                Welders.setCheckOwner(player);
                String startErr = DockOps.start(ow, dock, st, "ffg_w", player);
                if (startErr == null) {
                    st.owner = player.getUUID().toString();
                    st.welders = dock.maxWelders;
                    for (Warships.Trade tr : Warships.Trade.values()) st.crew.put(tr.id, 2);
                    ShipTypes.Type wt = ShipTypes.get("ffg_w");
                    for (int stage = 0; stage < ShipTypes.STAGES; stage++) {
                        st.delivered.putAll(wt.stages().get(stage).need());
                        int cells = ShipModel.cells(wt, stage, st.shape).size();
                        int guard = 0;
                        while (st.stage == stage && guard++ < 5000) {
                            st.placed = cells;
                            DockOps.progress(ow, dock, DockData.get(ow), st);
                        }
                    }
                }
                boolean builtAll5 = startErr == null && st.stage == ShipTypes.STAGES;
                String launchErr = builtAll5 ? DockOps.launch(ow, dock, st, "keep") : "not finished";
                int ticks = 0;
                while (launchErr == null && !st.ship.isEmpty() && ticks++ < 3000) {
                    DockOps.phaseTick(ow, dock, DockData.get(ow), st);
                }
                r.check("warship (ffg_w) builds through 5 stages using auto-installed equipment and floats out into open water",
                        builtAll5 && launchErr == null && launchedCount[0] == 1 && st.ship.isEmpty(),
                        "start=" + startErr + " stage=" + st.stage + " launch=" + launchErr + " delivered=" + launchedCount[0]);
                YardHook.fleet = prevHook;
                Welders.setCheckOwner(null);

                // ---------------- 6. Player Naval Port Repair & Rearm Service ----------------
                FleetShip ownShip = (FleetShip) WarShip.forPlayer(ow, WarClass.FFG_W, player.getUUID(), "");
                if (ownShip != null) {
                    BlockPos berthWater = dock.at(20, -(dock.hw + 10), SEA_Y);
                    ownShip.moveTo(berthWater.getX() + 0.5, SEA_Y - WarClass.FFG_W.draft, berthWater.getZ() + 0.5, 0f, 0f);
                    ow.addFreshEntity(ownShip);
                    spawnedShips.add(ownShip);

                    ownShip.setHealth(ownShip.maxHealth() - 100f);
                    ownShip.setMissiles(0);
                    BlockPos ammoChest = dock.at(-4, -(dock.hw + 22) - 3, builtEntry.deckY + 1);
                    if (ow.getBlockEntity(ammoChest) instanceof ChestBlockEntity cbe) {
                        cbe.setItem(0, new ItemStack(Naval.ANTI_SHIP_MISSILE.get(), 4));
                        cbe.setChanged();
                    }

                    long ownerCost = ownShip.ops.repairCost();
                    long balBefore = EconData.get(sv).balance(player.getUUID());
                    String svcMsg = ownShip.ops.serviceAtPlayerPort(player, true);
                    long paid = balBefore - EconData.get(sv).balance(player.getUUID());
                    r.check("Player Naval Port repairs damaged warship at 50% owner cost ($40/HP) and rearms from pier chest",
                            ownShip.ops.atOwnPort() && ownerCost == 4000L && paid == 4000L
                                    && ownShip.health() >= ownShip.maxHealth() - 0.1f && ownShip.missiles() == 4,
                            "cost=" + ownerCost + " paid=" + paid + " hp=" + ownShip.health() + " asm=" + ownShip.missiles() + " msg=" + svcMsg);
                } else {
                    r.check("spawned player FleetShip for port service test", false);
                }

                // ---------------- 7. Step 4: 1-Click Deploy Defenses onto Allocated Coastal Pads ----------------
                int defOk = 0;
                for (CoastalYardOps.DefenseSlot dSlot : CoastalYardOps.DefenseSlot.values()) {
                    CoastalYardOps.OpResult dr = CoastalYardOps.installDefense(player, builtEntry, dSlot, dSlot.price);
                    if (dr.ok()) defOk++;
                }
                BlockPos deployedLrasm = CoastalYardOps.defenseOrigin(dock, builtEntry.deckY, CoastalYardOps.DefenseSlot.LRASM_WEST);
                BlockPos deployedRadar = CoastalYardOps.defenseOrigin(dock, builtEntry.deckY, CoastalYardOps.DefenseSlot.NAVAL_RADAR);
                BlockPos deployedPatriot = CoastalYardOps.defenseOrigin(dock, builtEntry.deckY, CoastalYardOps.DefenseSlot.PATRIOT);
                BlockPos deployedCram = CoastalYardOps.defenseOrigin(dock, builtEntry.deckY, CoastalYardOps.DefenseSlot.CRAM_PIER);
                if (ow.getBlockEntity(deployedRadar) instanceof HeavyNavalRadarBE drBe) {
                    HeavyNavalRadarBE.serverTick(ow, deployedRadar, ow.getBlockState(deployedRadar), drBe);
                }
                CoastalAsmBE deployedAsmBe = ow.getBlockEntity(deployedLrasm) instanceof CoastalAsmBE b ? b : null;
                if (deployedAsmBe != null) deployedAsmBe.refreshLinks(ow);
                r.check("Step 4: 1-click defense deployment places LRASM (linked 520m), Naval Radar, Patriot, Air Radar & CRAM on allocated pads",
                        defOk == CoastalYardOps.DefenseSlot.values().length
                                && deployedAsmBe != null && deployedAsmBe.hasRadar && deployedAsmBe.effectiveRange() == 520
                                && ow.getBlockState(deployedPatriot).is(AirDefBlocks.BATTERY.get())
                                && ow.getBlockState(deployedCram).is(Sentry.CRAM.get())
                                && ow.getBlockEntity(deployedCram) instanceof SentryBE,
                        "defOk=" + defOk + " lrasmRange=" + (deployedAsmBe == null ? -1 : deployedAsmBe.effectiveRange()));

                // Remove deployed pad radar before standalone range test so standalone LRASM/East ASM test sees no radar initially
                if (ow.getBlockEntity(deployedRadar) instanceof HeavyNavalRadarBE drBe) drBe.noDrop = true;
                ow.removeBlock(deployedRadar, false);
                HeavyNavalRadarBlock.clearParts(ow, deployedRadar);

                // ---------------- 8. Step 5: 1-Click Hire Staff & Facility Security ----------------
                int staffOk = 0;
                for (CoastalYardOps.StaffRole role : CoastalYardOps.StaffRole.values()) {
                    if (role == CoastalYardOps.StaffRole.SHIP_WELDER) st.welders = 0; // reset after stage build to test hiring
                    CoastalYardOps.OpResult hr = CoastalYardOps.hireStaff(player, builtEntry, role, role.fee);
                    if (hr.ok()) staffOk++;
                }
                String guardTag = "indc_yard_guard_" + builtEntry.id;
                List<HiredGuard> yardGuards = ow.getEntitiesOfClass(HiredGuard.class, new AABB(minX, 0, minZ, maxX, 200, maxZ),
                        g -> g.getTags().contains(guardTag));
                r.check("Step 5: 1-click staff & security hiring recruits crew, harbor sailors, CIC operators & armed security guards",
                        staffOk == CoastalYardOps.StaffRole.values().length && builtEntry.harborCrew == 1
                                && builtEntry.controlOperators == 1 && builtEntry.securityGuards == 1 && !yardGuards.isEmpty(),
                        "staffOk=" + staffOk + " guards=" + yardGuards.size());

                // ---------------- 9. Persistence Round-Trip ----------------
                CompoundTag saved = CoastalYardData.get(ow).save(new CompoundTag(), sv.registryAccess());
                CoastalYardData reloaded = CoastalYardData.load(saved, sv.registryAccess());
                CoastalYardData.Entry re = reloaded.yards.get(builtEntry.id);
                r.check("CoastalYardData save/load preserves modular wings, installed equipment, deployed defenses & hired staff",
                        re != null && re.wingManufacturing && re.wingNavalPort && re.wingNavalControl
                                && re.installedEquip.size() == CoastalYardOps.EquipSlot.values().length
                                && re.installedDefenses.size() == CoastalYardOps.DefenseSlot.values().length
                                && re.harborCrew == 1 && re.controlOperators == 1 && re.securityGuards == 1);

                // ---------------- 10. Standalone Coastal ASM & Heavy Naval Radar Combat Tests ----------------
                westAsmPos = dock.at(-14, -(dock.hw + 8), builtEntry.deckY + 1);
                eastAsmPos = dock.at(-22, -(dock.hw + 8), builtEntry.deckY + 1);
                radarPos = dock.at(-14, -(dock.hw + 24), builtEntry.deckY + 1);
                shoreBatPos = dock.at(-22, -(dock.hw + 24), builtEntry.deckY + 1);

                for (BlockPos base : List.of(westAsmPos, eastAsmPos, radarPos, shoreBatPos)) {
                    for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                        ow.setBlock(base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 2);
                        for (int dy = 0; dy <= 4; dy++) ow.setBlock(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 2);
                    }
                }

                r.check("Coastal ASM & Heavy Naval Radar placement checks pass on flat owned ground",
                        CoastalAsmBlock.whyCannotPlace(ow, westAsmPos, Direction.SOUTH, player.getUUID()).isEmpty()
                                && CoastalAsmBlock.whyCannotPlace(ow, eastAsmPos, Direction.SOUTH, player.getUUID()).isEmpty()
                                && HeavyNavalRadarBlock.whyCannotPlace(ow, radarPos, player.getUUID()).isEmpty());

                ow.setBlock(westAsmPos, CoastalDefense.COASTAL_ASM_LAUNCHER.get().defaultBlockState().setValue(CoastalAsmBlock.FACING, Direction.SOUTH), 3);
                CoastalAsmBlock.fillParts(ow, westAsmPos, Direction.SOUTH);
                ow.setBlock(eastAsmPos, CoastalDefense.COASTAL_ASM_LAUNCHER_E.get().defaultBlockState().setValue(CoastalAsmBlock.FACING, Direction.SOUTH), 3);
                CoastalAsmBlock.fillParts(ow, eastAsmPos, Direction.SOUTH);

                CoastalAsmBE westBe = ow.getBlockEntity(westAsmPos) instanceof CoastalAsmBE b ? b : null;
                CoastalAsmBE eastBe = ow.getBlockEntity(eastAsmPos) instanceof CoastalAsmBE b ? b : null;
                if (westBe != null && eastBe != null) {
                    westBe.owner = player.getUUID(); eastBe.owner = player.getUUID();
                    westBe.refreshLinks(ow); eastBe.refreshLinks(ow);
                    r.check("standalone Coastal ASM ranges: Western 380m vs Eastern 290m",
                            !westBe.hasRadar && westBe.effectiveRange() == 380 && !eastBe.hasRadar && eastBe.effectiveRange() == 290,
                            "W=" + westBe.effectiveRange() + " E=" + eastBe.effectiveRange());

                    int wLoad = westBe.addAmmo(Naval.ANTI_SHIP_MISSILE.get(), 8);
                    int eLoad = eastBe.addAmmo(Naval.ANTI_SHIP_MISSILE.get(), 8);
                    r.check("Coastal ASM magazines accept Anti-Ship Missiles (Western 8, Eastern 6)",
                            wLoad == 8 && westBe.ammo == 8 && eLoad == 6 && eastBe.ammo == 6,
                            "W=" + wLoad + " E=" + eLoad);

                    ow.setBlock(radarPos, CoastalDefense.HEAVY_NAVAL_RADAR.get().defaultBlockState().setValue(HeavyNavalRadarBlock.FACING, Direction.SOUTH), 3);
                    HeavyNavalRadarBlock.fillParts(ow, radarPos);
                    HeavyNavalRadarBE radBe = ow.getBlockEntity(radarPos) instanceof HeavyNavalRadarBE b ? b : null;
                    if (radBe != null) {
                        radBe.owner = player.getUUID();
                        HeavyNavalRadarBE.serverTick(ow, radarPos, ow.getBlockState(radarPos), radBe);
                    }

                    westBe.refreshLinks(ow); eastBe.refreshLinks(ow);
                    r.check("Heavy Naval Radar upgrades Western LRASM 380->520m and Eastern 290->400m",
                            westBe.hasRadar && westBe.effectiveRange() == 520 && eastBe.hasRadar && eastBe.effectiveRange() == 400,
                            "W=" + westBe.effectiveRange() + " E=" + eastBe.effectiveRange());

                    ow.setBlock(shoreBatPos, Factions.BATTERY.get().defaultBlockState().setValue(ShoreBattery.FACING, Direction.SOUTH).setValue(ShoreBattery.BIG, true), 3);
                    ShoreBatteryBE sbBe = ow.getBlockEntity(shoreBatPos) instanceof ShoreBatteryBE b ? b : null;
                    if (sbBe != null) {
                        sbBe.owner = player.getUUID();
                        sbBe.refreshLinks(ow);
                    }
                    r.check("Heavy Naval Radar links to friendly Shore Battery (320m)",
                            sbBe != null && sbBe.hasRadar && sbBe.effectiveRange() == ShoreBatteryBE.RADAR_RANGE);

                    WarShip neutralShip = NavalWar.spawn(ow, OX + 24, SEA_Y, OZ + 42, "valemont", WarClass.FRIGATE, 0f);
                    if (neutralShip != null) spawnedShips.add(neutralShip);
                    WarShip hostileShip = NavalWar.spawn(ow, OX - 6, SEA_Y, OZ + 48, ShipOps.RAIDER, WarClass.CORVETTE, 0f);
                    if (hostileShip != null) spawnedShips.add(hostileShip);

                    boolean ignoresFriendly = ownShip == null || (!westBe.isHostileShip(ow, ownShip) && !eastBe.isHostileShip(ow, ownShip));
                    boolean ignoresNeutral = neutralShip == null || (!westBe.isHostileShip(ow, neutralShip) && !eastBe.isHostileShip(ow, neutralShip));
                    boolean targetsHostile = hostileShip != null && westBe.isHostileShip(ow, hostileShip) && eastBe.isHostileShip(ow, hostileShip);
                    r.check("Coastal ASM launchers ignore friendly & neutral warships and target hostile raiders",
                            ignoresFriendly && ignoresNeutral && targetsHostile,
                            "fr=" + ignoresFriendly + " neu=" + ignoresNeutral + " hos=" + targetsHostile);

                    ShipMissileEntity wMis = hostileShip != null ? westBe.fireAt(ow, hostileShip) : null;
                    ShipMissileEntity eMis = hostileShip != null ? eastBe.fireAt(ow, hostileShip) : null;
                    if (wMis != null) spawnedMissiles.add(wMis);
                    if (eMis != null) spawnedMissiles.add(eMis);
                    r.check("Western LRASM fires stealth missile & Eastern launcher fires non-stealth missile",
                            wMis != null && wMis.getTags().contains("indcomplex_stealth") && wMis.evadeMul() < 0.6f
                                    && eMis != null && !eMis.getTags().contains("indcomplex_stealth") && eMis.evadeMul() > 1.0f
                                    && westBe.ammo == 7 && eastBe.ammo == 5,
                            "wMis=" + (wMis != null) + " eMis=" + (eMis != null));

                    boolean datalinked = ownShip != null && hostileShip != null
                            && HeavyNavalRadarBE.datalinkContacts(ow, ownShip).contains(hostileShip);
                    r.check("Heavy Naval Radar datalinks hostile maritime contacts to friendly FleetShip within 250m", datalinked);

                    westBe.noDrop = true; eastBe.noDrop = true;
                    if (radBe != null) radBe.noDrop = true;
                    if (sbBe != null) sbBe.noDrop = true;
                    ow.removeBlock(westAsmPos, false);
                    ow.removeBlock(eastAsmPos, false);
                    ow.removeBlock(radarPos, false);
                    ow.removeBlock(shoreBatPos, false);
                    int leftover = 0;
                    for (BlockPos base : List.of(westAsmPos, eastAsmPos, radarPos)) {
                        for (BlockPos q : BlockPos.betweenClosed(base.offset(-2, 0, -2), base.offset(2, 3, 2))) {
                            if (ow.getBlockState(q).getBlock() instanceof CoastalDefPart) leftover++;
                        }
                    }
                    r.check("removing Coastal ASM & Heavy Naval Radar clears all filler cells", leftover == 0, leftover);
                } else {
                    r.check("CoastalAsmBE exists on placed launchers", false);
                }

                long day = Bank.day(sv);
                long wAsk = Catalog.unit("ironvale_defense", "indcomplex:coastal_asm_launcher", day, 1);
                long eAsk = Catalog.unit("ironvale_defense", "indcomplex:coastal_asm_launcher_e", day, 1);
                long rAsk = Catalog.unit("ironvale_defense", "indcomplex:heavy_naval_radar", day, 1);
                r.check("all 3 coastal defense systems have Vehicle Assembly jobs & Ironvale Defense dealer pricing with no arbitrage",
                        Jobs.get("coastal_asm_launcher") != null && Jobs.get("coastal_asm_launcher_e") != null && Jobs.get("heavy_naval_radar") != null
                                && wAsk == 680_000L && eAsk == 490_000L && rAsk == 540_000L
                                && Prices.topAny("indcomplex:coastal_asm_launcher", day) < wAsk
                                && Prices.topAny("indcomplex:coastal_asm_launcher_e", day) < eAsk
                                && Prices.topAny("indcomplex:heavy_naval_radar", day) < rAsk,
                        "ask=" + wAsk + "/" + eAsk + "/" + rAsk);
            }
        } catch (Exception ex) {
            r.check("coastal_yard ran without exception", false, ex);
        } finally {
            YardHook.fleet = prevHook;
            Welders.setCheckOwner(null);
            for (ShipMissileEntity m : spawnedMissiles) if (!m.isRemoved()) m.discard();
            for (WarShip s : spawnedShips) if (!s.isRemoved()) s.discard();
            if (westAsmPos != null) { ow.removeBlock(westAsmPos, false); CoastalAsmBlock.clearParts(ow, westAsmPos, Direction.SOUTH); }
            if (eastAsmPos != null) { ow.removeBlock(eastAsmPos, false); CoastalAsmBlock.clearParts(ow, eastAsmPos, Direction.SOUTH); }
            if (radarPos != null) { ow.removeBlock(radarPos, false); HeavyNavalRadarBlock.clearParts(ow, radarPos); }
            if (shoreBatPos != null) ow.removeBlock(shoreBatPos, false);
            if (builtEntry != null) {
                DockDef oldDock = DockDef.get(builtEntry.id);
                if (oldDock != null) {
                    for (CoastalYardOps.EquipSlot slot : CoastalYardOps.EquipSlot.values()) {
                        BlockPos orig = CoastalYardOps.equipOrigin(oldDock, builtEntry.deckY, slot);
                        ShopRegistry.removed(ow, orig);
                        ow.removeBlock(orig, false);
                    }
                    for (CoastalYardOps.DefenseSlot ds : CoastalYardOps.DefenseSlot.values()) {
                        BlockPos orig = CoastalYardOps.defenseOrigin(oldDock, builtEntry.deckY, ds);
                        if (ow.getBlockEntity(orig) instanceof CoastalAsmBE b) b.noDrop = true;
                        if (ow.getBlockEntity(orig) instanceof HeavyNavalRadarBE b) b.noDrop = true;
                        if (ow.getBlockEntity(orig) instanceof SentryBE b) b.noDrop = true;
                        ow.removeBlock(orig, false);
                    }
                }
                CoastalYardData.get(ow).yards.remove(builtEntry.id);
                CoastalYardData.get(ow).setDirty();
                DockDef.unregisterDynamic(builtEntry.id);
                DockData.get(ow).docks.remove(builtEntry.id);
                DockData.get(ow).setDirty();
                NavalData.get(ow).ports.remove(builtEntry.harborPos.asLong());
                NavalData.get(ow).setDirty();
                String bid = builtEntry.id;
                pd.exts.removeIf(c -> bid.equals(c.key));
                for (Mob mob : ow.getEntitiesOfClass(Mob.class, new AABB(minX, 0, minZ, maxX, 200, maxZ))) {
                    if (mob.getTags().stream().anyMatch(t -> t.endsWith("_" + bid))) mob.discard();
                }
            }
            ContractBoard.get(sv).contracts.removeIf(c -> player.getUUID().equals(c.winner));
            pd.deeds.removeIf(c -> c.id == CLAIM_ID);
            pd.setDirty();
            long curBal = EconData.get(sv).balance(player.getUUID());
            if (curBal != bank0) EconData.get(sv).add(player.getUUID(), bank0 - curBal, "coastal_yard check cleanup", Bank.day(sv));
            for (var e : ow.getEntitiesOfClass(ShipMissileEntity.class, new AABB(minX, 0, minZ, maxX, 200, maxZ))) e.discard();
            for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
                for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                    ow.setChunkForced(cx, cz, false);
                }
            }
            r.done();
        }
    }
}
