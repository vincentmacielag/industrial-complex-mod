/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import net.indcomplex.aviation.AirCraft;
import net.indcomplex.aviation.Airports;
import net.indcomplex.aviation.Ap;
import net.indcomplex.aviation.CivilPlane;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.my.AllBusinessesE2eCheck;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.indcomplex.naval.inside.InsidePlan;
import net.indcomplex.shipyard.ShipParts;
import net.indcomplex.shipyard.Warships;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class StrategicSubCheck {
    private StrategicSubCheck() {}

    public static void init() {
        Checks.add("strategic_subs", StrategicSubCheck::run);
        AllBusinessesE2eCheck.init();
    }

    private static void run(Checks.Report r) {
        r.limit(8000);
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

        // Phases 7 & 8 run asynchronously across real server ticks
        new AsyncPhases(r, owner).startPhase7();
    }

    private static final class AsyncPhases {
        private final Checks.Report r;
        private final MinecraftServer sv;
        private final ServerLevel ow;
        private final UUID owner;

        // Phase 7 state
        private final Set<Long> forcedChunks = new HashSet<>();
        private final Map<BlockPos, BlockState> savedBlocks = new HashMap<>();
        private BlockPos blastCenter, z1Iron, z1Concrete, z1Chest, z2Iron, z2Concrete, z2Chest, z3Glass, z3Leaves, planePos;
        private boolean hasDisplayPlane;
        private CivilPlane displayPlane;
        private LivingEntity zone1Mob;
        private NukeRebuildData.StrikeRecord blastRec;

        // Phase 8 state
        private final Set<Long> slbmChunks = new HashSet<>();
        private final Map<BlockPos, BlockState> slbmSavedBlocks = new HashMap<>();
        private BlockPos slbmLaunchPos;
        private int target1X, target1Z, target2X, target2Z;
        private SlbmEntity slbm;
        private boolean sawBreachIgnited;

        AsyncPhases(Checks.Report r, UUID owner) {
            this.r = r;
            this.sv = r.server;
            this.ow = sv.overworld();
            this.owner = owner;
        }

        private void forceArea(Set<Long> store, BlockPos at, int chunkRadius) {
            int cx0 = at.getX() >> 4, cz0 = at.getZ() >> 4;
            for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
                for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                    long k = ChunkPos.asLong(cx0 + dx, cz0 + dz);
                    if (store.add(k)) {
                        ow.getChunk(cx0 + dx, cz0 + dz);
                        ow.setChunkForced(cx0 + dx, cz0 + dz, true);
                    }
                }
            }
        }

        private void unforceAll(Set<Long> store) {
            for (long k : store) {
                ow.setChunkForced(ChunkPos.getX(k), ChunkPos.getZ(k), false);
            }
            store.clear();
        }

        private void putTestBlock(Map<BlockPos, BlockState> bag, BlockPos pos, BlockState state) {
            BlockPos imm = pos.immutable();
            bag.putIfAbsent(imm, ow.getBlockState(imm));
            ow.setBlock(imm, state, Block.UPDATE_ALL);
        }

        private void buildPad(Map<BlockPos, BlockState> bag, BlockPos centerPad, int radius) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    putTestBlock(bag, centerPad.offset(dx, 0, dz), Blocks.SMOOTH_STONE.defaultBlockState());
                    for (int dy = 1; dy <= 5; dy++) {
                        putTestBlock(bag, centerPad.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }

        // ------------------------------------------------------------------ Phase 7: Full-Airport Progressive Nuke Wave
        void startPhase7() {
            try {
                // Find a real international airport "plane" mark from Airports.all() so CivilPlane.display() == true
                Ap intl = Airports.all().stream().filter(Ap::intl).findFirst().orElse(null);
                BlockPos planeMark = intl != null ? intl.pos(133, 1, 62) : null;
                float planeYaw = intl != null ? intl.dv().toYRot() : 0f;

                int cx, cz;
                if (planeMark != null) {
                    cx = planeMark.getX() - 10;
                    cz = planeMark.getZ();
                } else {
                    BlockPos sp = ow.getSharedSpawnPos();
                    cx = sp.getX() + 900;
                    cz = sp.getZ() + 900;
                }
                forceArea(forcedChunks, new BlockPos(cx, 80, cz), 2);
                int groundY = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz) - 1;
                int baseY = Math.max(groundY, ow.getMinBuildHeight() + 26);
                blastCenter = new BlockPos(cx, baseY, cz);

                // Zone 1 (r=10), Zone 2 (r=100), Zone 3 (r=175 along +X where effDist = 175 + 6.62 = 181.62 in (165, 190])
                BlockPos z1Base = blastCenter.offset(0, 0, 10);
                BlockPos z2Base = blastCenter.offset(100, 0, 0);
                BlockPos z3Base = blastCenter.offset(175, 0, 0);
                planePos = planeMark != null
                        ? new BlockPos(planeMark.getX(), baseY + 1, planeMark.getZ())
                        : blastCenter.offset(10, 1, 0);

                forceArea(forcedChunks, z1Base, 1);
                forceArea(forcedChunks, z2Base, 1);
                forceArea(forcedChunks, z3Base, 1);
                forceArea(forcedChunks, planePos, 1);

                // Build clean pads & test structures across all 3 blast zones
                buildPad(savedBlocks, z1Base, 2);
                buildPad(savedBlocks, z2Base, 2);
                buildPad(savedBlocks, z3Base, 2);
                buildPad(savedBlocks, planePos.below(), 3);

                z1Iron = z1Base.above();
                z1Concrete = z1Iron.west();
                z1Chest = z1Iron.east();
                putTestBlock(savedBlocks, z1Iron, Blocks.IRON_BLOCK.defaultBlockState());
                putTestBlock(savedBlocks, z1Concrete, Blocks.WHITE_CONCRETE.defaultBlockState());
                putTestBlock(savedBlocks, z1Chest, Blocks.CHEST.defaultBlockState());
                if (ow.getBlockEntity(z1Chest) instanceof ChestBlockEntity cbe) {
                    cbe.setItem(0, new ItemStack(Items.DIAMOND, 17));
                    cbe.setChanged();
                }

                z2Iron = z2Base.above();
                z2Concrete = z2Iron.south();
                z2Chest = z2Iron.north();
                putTestBlock(savedBlocks, z2Iron, Blocks.IRON_BLOCK.defaultBlockState());
                putTestBlock(savedBlocks, z2Concrete, Blocks.GRAY_CONCRETE.defaultBlockState());
                putTestBlock(savedBlocks, z2Chest, Blocks.CHEST.defaultBlockState());
                if (ow.getBlockEntity(z2Chest) instanceof ChestBlockEntity cbe) {
                    cbe.setItem(0, new ItemStack(Items.GOLD_INGOT, 9));
                    cbe.setChanged();
                }

                z3Glass = z3Base.above();
                z3Leaves = z3Glass.above();
                putTestBlock(savedBlocks, z3Glass, Blocks.GLASS.defaultBlockState());
                putTestBlock(savedBlocks, z3Leaves, Blocks.OAK_LEAVES.defaultBlockState());

                // Spawn CivilPlane (on real airport plane mark when available) + LivingEntity in Zone 1
                var spawned = AirCraft.spawn("passenger_airliner", ow, planePos, planeYaw);
                displayPlane = spawned instanceof CivilPlane cp ? cp : null;
                hasDisplayPlane = displayPlane != null && displayPlane.display();
                r.check("Phase 7: display CivilPlane spawns on airport plane mark",
                        displayPlane != null && (planeMark == null || hasDisplayPlane),
                        displayPlane == null ? "null" : "display=" + displayPlane.display() + " at=" + planePos);

                zone1Mob = EntityType.COW.create(ow);
                if (zone1Mob != null) {
                    zone1Mob.moveTo(z1Iron.getX() + 0.5, z1Iron.getY() + 1.0, z1Iron.getZ() - 1.5, 0f, 0f);
                    ow.addFreshEntity(zone1Mob);
                }

                // Clear any pre-existing stray item entities near test pads
                clearTestItems();

                // Trigger REAL progressive thermonuclear blast wave
                blastRec = NukeRebuildData.startNuclearBlast(ow, blastCenter, "test_airport", "Check", null);

                // Tick 0 assertions: Zone 1 instantly vaporized, Zone 2 & Zone 3 NOT YET hit (proves progressive wave!)
                boolean z1Hit = ow.getBlockState(z1Iron).isAir() && ow.getBlockState(z1Chest).isAir();
                boolean z2Untouched = ow.getBlockState(z2Iron).is(Blocks.IRON_BLOCK) && ow.getBlockState(z2Chest).is(Blocks.CHEST);
                boolean z3Untouched = ow.getBlockState(z3Glass).is(Blocks.GLASS) && ow.getBlockState(z3Leaves).is(Blocks.OAK_LEAVES);
                boolean planeVaporized = displayPlane == null || displayPlane.isRemoved();
                boolean planeSaved = !hasDisplayPlane || (blastRec != null && !blastRec.savedEntities.isEmpty());
                boolean mobHit = zone1Mob == null || !zone1Mob.isAlive() || zone1Mob.getHealth() < zone1Mob.getMaxHealth();

                r.check("Phase 7 (Tick 0): Zone 1 (r=10) instantly vaporized while Zone 2 (r=100) & Zone 3 (r=175) remain untouched",
                        blastRec != null && z1Hit && z2Untouched && z3Untouched,
                        "z1Hit=" + z1Hit + " z2Untouched=" + z2Untouched + " z3Untouched=" + z3Untouched);
                r.check("Phase 7 (Tick 0): Display CivilPlane vaporized & saved for rebuild, and Zone 1 LivingEntity damaged/killed",
                        planeVaporized && planeSaved && mobHit,
                        "planeRemoved=" + planeVaporized + " savedEntities=" + (blastRec == null ? -1 : blastRec.savedEntities.size()) + " mobHit=" + mobHit);

                if (blastRec == null) {
                    cleanupPhase7();
                    startPhase8();
                    return;
                }

                // Advance wave via real server ticks (~54 ticks for r=42..202 at +3/tick; allow up to 110 ticks)
                pollWave(0, 0, 0);
            } catch (Throwable t) {
                r.check("Phase 7 setup ran without error", false, t.toString());
                cleanupPhase7();
                startPhase8();
            }
        }

        private void pollWave(int elapsed, int lastPosLen, int stablePolls) {
            try {
                boolean z3Done = ow.getBlockState(z3Glass).isAir() && ow.getBlockState(z3Leaves).isAir();
                int posLen = blastRec.positions.length;
                int nextStable = (z3Done && posLen == lastPosLen && elapsed >= 65) ? stablePolls + 1 : 0;

                if (nextStable >= 2 || elapsed >= 110) {
                    // Verify full 3-zone destruction
                    boolean z1Excavated = ow.getBlockState(z1Iron).isAir()
                            && ow.getBlockState(z1Concrete).isAir()
                            && ow.getBlockState(z1Chest).isAir()
                            && ow.getBlockState(z1Iron.below()).isAir();
                    boolean z2Obliterated = ow.getBlockState(z2Iron).isAir()
                            && ow.getBlockState(z2Concrete).isAir()
                            && ow.getBlockState(z2Chest).isAir();
                    boolean z3Shattered = ow.getBlockState(z3Glass).isAir()
                            && ow.getBlockState(z3Leaves).isAir();

                    r.check("Phase 7 (Wave Complete): Zone 1 excavated to crater floor, Zone 2 obliterated, Zone 3 glass & leaves shattered",
                            z1Excavated && z2Obliterated && z3Shattered,
                            "ticks=" + elapsed + " z1=" + z1Excavated + " z2=" + z2Obliterated + " z3=" + z3Shattered);

                    // Assert 0 dropped ItemEntity dupes inside the blast zone (checking test pads & containers)
                    int dupes = countBlastItemDupes();
                    r.check("Phase 7 (Wave Complete): 0 dropped ItemEntity dupes inside blast zone",
                            dupes == 0, "dupes=" + dupes);

                    // Assert NBT save/load round-trip preserves positions, palette, blockEntities, savedEntities
                    CompoundTag savedTag = blastRec.save();
                    NukeRebuildData.StrikeRecord reloaded = NukeRebuildData.StrikeRecord.load(savedTag);
                    boolean nbtOk = reloaded.positions.length == blastRec.positions.length
                            && reloaded.positions.length > 0
                            && reloaded.palette.size() == blastRec.palette.size()
                            && reloaded.blockEntities.size() == blastRec.blockEntities.size()
                            && reloaded.blockEntities.size() >= 2
                            && reloaded.savedEntities.size() == blastRec.savedEntities.size()
                            && (!hasDisplayPlane || !reloaded.savedEntities.isEmpty());
                    r.check("Phase 7 (Wave Complete): StrikeRecord NBT save/load preserves positions, palette, blockEntities & savedEntities",
                            nbtOk,
                            "pos=" + reloaded.positions.length + "/" + blastRec.positions.length
                                    + " pal=" + reloaded.palette.size() + "/" + blastRec.palette.size()
                                    + " bes=" + reloaded.blockEntities.size() + "/" + blastRec.blockEntities.size()
                                    + " ents=" + reloaded.savedEntities.size() + "/" + blastRec.savedEntities.size());

                    // Trigger immediate rebuild & poll until complete
                    int triggered = NukeRebuildData.triggerRebuildNow(sv);
                    r.check("Phase 7 (Rebuild): triggerRebuildNow queued test_airport record", triggered >= 1, triggered);
                    pollRebuild(0);
                    return;
                }
                r.after(5, () -> pollWave(elapsed + 5, posLen, nextStable));
            } catch (Throwable t) {
                r.check("Phase 7 wave poll ran without error", false, t.toString());
                cleanupPhase7();
                startPhase8();
            }
        }

        private void pollRebuild(int elapsed) {
            try {
                boolean stillPending = NukeRebuildData.get(ow).records.contains(blastRec);
                if (!stillPending || elapsed >= 2500) {
                    boolean restored = !stillPending;
                    boolean z1Back = ow.getBlockState(z1Iron).is(Blocks.IRON_BLOCK)
                            && ow.getBlockState(z1Concrete).is(Blocks.WHITE_CONCRETE)
                            && ow.getBlockState(z1Chest).is(Blocks.CHEST);
                    boolean z2Back = ow.getBlockState(z2Iron).is(Blocks.IRON_BLOCK)
                            && ow.getBlockState(z2Concrete).is(Blocks.GRAY_CONCRETE)
                            && ow.getBlockState(z2Chest).is(Blocks.CHEST);
                    boolean z3Back = ow.getBlockState(z3Glass).is(Blocks.GLASS)
                            && ow.getBlockState(z3Leaves).is(Blocks.OAK_LEAVES);

                    int diamonds = ow.getBlockEntity(z1Chest) instanceof ChestBlockEntity cbe
                            && cbe.getItem(0).is(Items.DIAMOND) ? cbe.getItem(0).getCount() : -1;
                    int gold = ow.getBlockEntity(z2Chest) instanceof ChestBlockEntity cbe
                            && cbe.getItem(0).is(Items.GOLD_INGOT) ? cbe.getItem(0).getCount() : -1;

                    List<CivilPlane> restoredPlanes = ow.getEntitiesOfClass(CivilPlane.class,
                            new AABB(planePos).inflate(8.0));
                    boolean planeBack = !hasDisplayPlane || !restoredPlanes.isEmpty();
                    int lingeringFire = countLingeringFire();

                    r.check("Phase 7 (Rebuild Complete): all 3 zones restored (iron, concrete, chests, glass & leaves)",
                            restored && z1Back && z2Back && z3Back,
                            "ticks=" + elapsed + " restored=" + restored + " z1=" + z1Back + " z2=" + z2Back + " z3=" + z3Back);
                    r.check("Phase 7 (Rebuild Complete): both chests restored with exact 17 Diamonds & 9 Gold Ingots",
                            diamonds == 17 && gold == 9,
                            "diamonds=" + diamonds + " gold=" + gold);
                    r.check("Phase 7 (Rebuild Complete): display CivilPlane respawned & 0 lingering fire",
                            planeBack && lingeringFire == 0,
                            "planes=" + restoredPlanes.size() + " fire=" + lingeringFire);

                    cleanupPhase7();
                    startPhase8();
                    return;
                }
                r.after(5, () -> pollRebuild(elapsed + 5));
            } catch (Throwable t) {
                r.check("Phase 7 rebuild poll ran without error", false, t.toString());
                cleanupPhase7();
                startPhase8();
            }
        }

        private void clearTestItems() {
            for (BlockPos p : new BlockPos[]{z1Chest, z2Chest, z3Glass, blastCenter}) {
                if (p == null) continue;
                for (ItemEntity ie : ow.getEntitiesOfClass(ItemEntity.class, new AABB(p).inflate(12.0))) {
                    ie.discard();
                }
            }
        }

        private int countBlastItemDupes() {
            int count = 0;
            for (BlockPos p : new BlockPos[]{z1Chest, z2Chest, z3Glass}) {
                if (p == null) continue;
                for (ItemEntity ie : ow.getEntitiesOfClass(ItemEntity.class, new AABB(p).inflate(14.0))) {
                    if (!ie.isRemoved() && ie.isAlive()) count += ie.getItem().getCount();
                }
            }
            return count;
        }

        private int countLingeringFire() {
            int fire = 0;
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            for (BlockPos p : new BlockPos[]{blastCenter, z1Iron, z2Iron, z3Glass}) {
                if (p == null) continue;
                for (int dx = -8; dx <= 8; dx++) {
                    for (int dz = -8; dz <= 8; dz++) {
                        for (int dy = -6; dy <= 6; dy++) {
                            mp.set(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
                            BlockState st = ow.getBlockState(mp);
                            if (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) fire++;
                        }
                    }
                }
            }
            return fire;
        }

        private void cleanupPhase7() {
            try {
                if (z1Chest != null && ow.getBlockEntity(z1Chest) instanceof ChestBlockEntity cbe) cbe.clearContent();
                if (z2Chest != null && ow.getBlockEntity(z2Chest) instanceof ChestBlockEntity cbe) cbe.clearContent();
                if (displayPlane != null && !displayPlane.isRemoved()) displayPlane.discard();
                if (planePos != null) {
                    for (CivilPlane cp : ow.getEntitiesOfClass(CivilPlane.class, new AABB(planePos).inflate(10.0))) {
                        cp.discard();
                    }
                }
                if (zone1Mob != null && !zone1Mob.isRemoved()) zone1Mob.discard();
                clearTestItems();
                for (Map.Entry<BlockPos, BlockState> e : savedBlocks.entrySet()) {
                    ow.setBlock(e.getKey(), e.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
                savedBlocks.clear();
                NukeRebuildData data = NukeRebuildData.get(ow);
                data.records.removeIf(rec -> "test_airport".equals(rec.nation));
                data.setDirty();
                NukeRebuildData.clearRuntime();
            } finally {
                unforceAll(forcedChunks);
            }
        }

        void startPhase8() {
            try {
                BlockPos sp = ow.getSharedSpawnPos();
                int lx = sp.getX() + 260;
                int lz = sp.getZ() + 260;
                int ly = Math.max(ow.getMinBuildHeight() + 30, 80);
                slbmLaunchPos = new BlockPos(lx, ly, lz);
                target1X = lx + 48;
                target1Z = lz + 32;
                target2X = lx + 64;
                target2Z = lz - 32;

                forceArea(slbmChunks, slbmLaunchPos, 6);
                forceArea(slbmChunks, new BlockPos(target1X, 80, target1Z), 4);
                forceArea(slbmChunks, new BlockPos(target2X, 80, target2Z), 4);

                for (int dy = -2; dy <= 7; dy++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        for (int dz = -2; dz <= 2; dz++) {
                            BlockPos p = slbmLaunchPos.offset(dx, dy, dz);
                            boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2 || dy == -2;
                            BlockState bs = wall ? Blocks.STONE.defaultBlockState()
                                    : dy <= 5 ? Blocks.WATER.defaultBlockState()
                                    : Blocks.AIR.defaultBlockState();
                            putTestBlock(slbmSavedBlocks, p, bs);
                        }
                    }
                }
                // Ensure clear sky column above pool up to Y=110
                for (int dy = 8; dy <= 24; dy++) {
                    BlockPos p = slbmLaunchPos.offset(0, dy, 0);
                    if (!ow.getBlockState(p).isAir()) putTestBlock(slbmSavedBlocks, p, Blocks.AIR.defaultBlockState());
                }

                slbm = StrategicModule.SLBM.get().create(ow);
                if (!r.check("Phase 8: SlbmEntity creates cleanly", slbm != null)) {
                    finishPhase8();
                    return;
                }
                List<int[]> targets = List.of(new int[]{target1X, target1Z}, new int[]{target2X, target2Z});
                slbm.configure(SlbmEntity.VARIANT_TRIDENT, false, owner, "Check",
                        new Vec3(slbmLaunchPos.getX() + 0.5, slbmLaunchPos.getY() + 0.5, slbmLaunchPos.getZ() + 0.5),
                        targets);
                ow.addFreshEntity(slbm);

                r.check("Phase 8: Submerged SLBM starts un-ignited in cold-launch breach phase",
                        !slbm.isIgnited() && !slbm.isNuclear(),
                        "ignited=" + slbm.isIgnited() + " nuclear=" + slbm.isNuclear());

                pollSlbm(0);
            } catch (Throwable t) {
                r.check("Phase 8 setup ran without error", false, t.toString());
                finishPhase8();
            }
        }

        private void pollSlbm(int elapsed) {
            try {
                if (slbm != null && slbm.isIgnited()) {
                    sawBreachIgnited = true;
                }
                if (slbm == null || slbm.isRemoved() || elapsed >= 460) {
                    AABB searchBox = new AABB(
                            slbmLaunchPos.getX() - 260, ow.getMinBuildHeight(), slbmLaunchPos.getZ() - 260,
                            slbmLaunchPos.getX() + 340, ow.getMaxBuildHeight() + 256, slbmLaunchPos.getZ() + 340);
                    List<MirvEntity> mirvs = new ArrayList<>(ow.getEntitiesOfClass(MirvEntity.class, searchBox));
                    boolean twoConv = mirvs.size() == 2
                            && mirvs.stream().noneMatch(MirvEntity::isNuclear)
                            && mirvs.stream().map(MirvEntity::warheadIndex).distinct().count() == 2;

                    r.check("Phase 8: Submerged SLBM breached water, ignited booster, reached apogee & deployed 2x conventional MIRVs",
                            sawBreachIgnited && (slbm == null || slbm.isRemoved()) && twoConv,
                            "ticks=" + elapsed + " ignited=" + sawBreachIgnited + " removed=" + (slbm == null || slbm.isRemoved())
                                    + " mirvs=" + mirvs.size());

                    // Immediately discard MIRVs before impact so test world stays untouched
                    for (MirvEntity m : mirvs) m.discard();
                    finishPhase8();
                    return;
                }
                r.after(2, () -> pollSlbm(elapsed + 2));
            } catch (Throwable t) {
                r.check("Phase 8 SLBM poll ran without error", false, t.toString());
                finishPhase8();
            }
        }

        private void finishPhase8() {
            try {
                if (slbm != null && !slbm.isRemoved()) slbm.discard();
                if (slbmLaunchPos != null) {
                    AABB box = new AABB(
                            slbmLaunchPos.getX() - 300, ow.getMinBuildHeight(), slbmLaunchPos.getZ() - 300,
                            slbmLaunchPos.getX() + 360, ow.getMaxBuildHeight() + 256, slbmLaunchPos.getZ() + 360);
                    for (MirvEntity m : ow.getEntitiesOfClass(MirvEntity.class, box)) m.discard();
                }
                for (Map.Entry<BlockPos, BlockState> e : slbmSavedBlocks.entrySet()) {
                    ow.setBlock(e.getKey(), e.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
                slbmSavedBlocks.clear();
            } finally {
                unforceAll(slbmChunks);
                r.done();
            }
        }
    }
}
