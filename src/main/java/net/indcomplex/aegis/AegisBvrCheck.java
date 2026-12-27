/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aegis;

import com.mojang.authlib.GameProfile;
import net.indcomplex.aircombat.JetSpec;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.groundpatrol.PatrolData;
import net.indcomplex.groundpatrol.PatrolTick;
import net.indcomplex.naval.FleetData;
import net.indcomplex.naval.WarClass;
import net.indcomplex.turnkey.aegis.AegisAshoreBuilder;
import net.indcomplex.turnkey.aegis.AegisAshoreData;
import net.indcomplex.turnkey.aegis.AegisAshoreModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.UUID;

public final class AegisBvrCheck {
    private AegisBvrCheck() {}

    private static final UUID TEST_OWNER = UUID.nameUUIDFromBytes("aegis-bvr-check-owner".getBytes());
    private static final UUID TEST_FRIEND = UUID.nameUUIDFromBytes("aegis-bvr-check-friend".getBytes());

    public static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        r.limit(2000);
        ServerPlayer sp = FakePlayerFactory.get(lv, new GameProfile(TEST_OWNER, "AegisTester"));

        BlockPos spawn = lv.getSharedSpawnPos();
        BlockPos site = new BlockPos((spawn.getX() & ~15) + 1280, Math.max(lv.getSeaLevel() + 4, 80), (spawn.getZ() & ~15) + 1280);
        int scx = site.getX() >> 4, scz = site.getZ() >> 4;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) lv.setChunkForced(scx + dx, scz + dz, true);

        r.after(20, () -> runLoaded(r, lv, sp, site, scx, scz));
    }

    private static void runLoaded(Checks.Report r, ServerLevel lv, ServerPlayer sp, BlockPos site, int scx, int scz) {
        UUID ffgId = UUID.nameUUIDFromBytes("aegis-check-constellation".getBytes());
        UUID lcsId = UUID.nameUUIDFromBytes("aegis-check-lcs".getBytes());
        AegisNetwork.SyntheticContact distantEnemy = null;
        AegisAshoreData.Station builtStation = null;
        PatrolData.StationedVehicle patTank = null;
        Zombie testRaider = null;

        try {
            // =========================================================================
            // 1. BVR Radar Range Balance & Aegis CEC Datalink (incl. Constellation & LCS!)
            // =========================================================================
            r.check("US Zumwalt CG_W is Aegis CEC & 1200m radar",
                    BvrRadar.isAegisShip(WarClass.CG_W) && BvrRadar.shipRadarRange(WarClass.CG_W) == 1200);
            r.check("US Burke DDG_W is Aegis CEC & 1100m radar",
                    BvrRadar.isAegisShip(WarClass.DDG_W) && BvrRadar.shipRadarRange(WarClass.DDG_W) == 1100);
            r.check("US Constellation FFG_W is Aegis CEC & 900m radar",
                    BvrRadar.isAegisShip(WarClass.FFG_W) && BvrRadar.shipRadarRange(WarClass.FFG_W) == 900);
            r.check("US Freedom LCS_W is Aegis CEC & 750m radar",
                    BvrRadar.isAegisShip(WarClass.LCS_W) && BvrRadar.shipRadarRange(WarClass.LCS_W) == 750
                            && "LCS Freedom".equals(BvrRadar.classifyWarClass(WarClass.LCS_W)));
            r.check("US SPY-6 clearly outranges East CG_E & corvettes",
                    BvrRadar.shipRadarRange(WarClass.CG_W) > BvrRadar.shipRadarRange(WarClass.CG_E)
                            && BvrRadar.shipRadarRange(WarClass.FFG_W) > BvrRadar.shipRadarRange(WarClass.CG_E)
                            && BvrRadar.shipRadarRange(WarClass.CG_E) > BvrRadar.shipRadarRange(WarClass.COR_C));

            // LRASM 55% stealth reduction vs Eastern ASM early detection
            double eastDetectLrasm = BvrRadar.effectiveDetectRange(800, false, BvrRadar.LRASM_STEALTH_REDUCTION, 1.0f, true, false);
            double usDetectEastAsm = BvrRadar.effectiveDetectRange(1100, true, 0.0, 1.0f, true, true);
            r.check("LRASM stealth reduces enemy radar detection by 55%",
                    Math.abs(eastDetectLrasm - 360.0) < 1.0, eastDetectLrasm);
            r.check("US Aegis SPY-6 detects Eastern ASM much earlier than East detects LRASM",
                    usDetectEastAsm > eastDetectLrasm * 3.0, usDetectEastAsm + " vs " + eastDetectLrasm);

            // Register unloaded Constellation FFG_W (at +400, 0) & Freedom LCS_W (at +700, 0) in FleetData
            FleetData fd = FleetData.get(r.server);
            fd.ships.put(ffgId, new FleetData.Row(ffgId, "ffg_w", TEST_OWNER, "", "minecraft:overworld",
                    400, 0, 100, "TF-1", 0, 1, 400, 0, null, 0, 12, 100));
            fd.ships.put(lcsId, new FleetData.Row(lcsId, "lcs_w", TEST_OWNER, "", "minecraft:overworld",
                    700, 0, 100, "TF-1", 0, 1, 700, 0, null, 0, 8, 100));

            // Distant hostile Type 055 cruiser at +1350, 0 (~84 chunks from console at 0,0, within LCS 750m radar!)
            distantEnemy = AegisNetwork.registerSynthetic(BvrRadar.Category.SEA, "CG Type 055", "ostrand", null,
                    1350.0, 64.0, 0.0, 0.0, 1.0f);
            AegisNetwork.refreshSensors(lv);

            List<AegisNetwork.SensorNode> linked = AegisNetwork.linkedSensors(lv, TEST_OWNER, null, 0.0, 0.0);
            boolean hasFfg = linked.stream().anyMatch(s -> ffgId.equals(s.entityUuid()));
            boolean hasLcs = linked.stream().anyMatch(s -> lcsId.equals(s.entityUuid()));
            r.check("Constellation FFG_W & Freedom LCS_W both auto-link into Aegis CEC", hasFfg && hasLcs, linked.size());

            List<AegisNetwork.Track> pic = AegisNetwork.fusedPicture(lv, TEST_OWNER, null, 0.0, 0.0);
            int enemyTid = distantEnemy.trackId;
            AegisNetwork.Track enemyTrack = pic.stream().filter(t -> t.trackId == enemyTid).findFirst().orElse(null);
            r.check("BVR CEC detects distant hostile ship 1350m (84 chunks) away via LCS/FFG link",
                    enemyTrack != null && enemyTrack.iff == BvrRadar.Iff.HOSTILE && enemyTrack.sourceTag.contains("CEC LINK"),
                    enemyTrack == null ? "missing" : enemyTrack.sourceTag);

            // Fire cross-chunk BVR LRASM from Constellation/LCS at the distant hostile without force-loading chunks!
            String fireRes = AegisNetwork.fireAtTrack(lv, sp, distantEnemy.trackId, BvrMissile.Type.LRASM, 0.0, 0.0);
            r.check("1-click CEC BVR LRASM fires at distant track", fireRes.contains("LRASM") && fireRes.contains("AWAY"), fireRes);

            // Step BvrMissile flight to impact (max ~400 ticks)
            for (int i = 0; i < 420 && !BvrMissile.active().isEmpty(); i++) {
                BvrMissile.tick(r.server);
            }
            r.check("BVR LRASM transited across unloaded chunks and damaged distant hostile",
                    distantEnemy.hullPct < 100, "hull=" + distantEnemy.hullPct);

            // Test BVR SM-6 missile-on-missile intercept
            BvrMissile.Flight eastAsm = BvrMissile.launch(lv, BvrMissile.Type.ASM_E, null, "nation:ostrand", "ostrand",
                    "Type 055", new Vec3(1050, 72, 0), 0, null, 0, BvrRadar.Category.SEA, new Vec3(400, 66, 0));
            BvrMissile.Flight sm6 = BvrMissile.launch(lv, BvrMissile.Type.SM_6, TEST_OWNER, "p:" + TEST_OWNER, "player",
                    "DDG Burke", new Vec3(400, 76, 0), 800_000 + eastAsm.id, null, eastAsm.id,
                    BvrRadar.Category.MISSILE, new Vec3(1050, 72, 0));
            for (int i = 0; i < 200 && (!eastAsm.done || !sm6.done); i++) {
                BvrMissile.tick(r.server);
            }
            r.check("BVR SM-6 intercepted incoming hostile Eastern ASM in mid-flight",
                    eastAsm.intercepted && sm6.impacted, eastAsm.outcome);

            // =========================================================================
            // 2. Tactical Radar Console Snapshot
            // =========================================================================
            CompoundTag snap = AegisNetwork.snapshot(lv, sp, 0.0, 0.0, "AEGIS CEC TACTICAL SCOPE");
            r.check("Tactical Radar Console snapshot includes sensors, tracks & ammo",
                    snap.getInt("nShips") >= 2 && !snap.getList("tracks", 10).isEmpty() && snap.getInt("sm6Ammo") > 0);

            // =========================================================================
            // 3. Aircraft Anti-Ship Missiles + US Stealth LRASM / JASSM Compatibility
            // =========================================================================
            r.check("LRASM & JASSM-ER items registered and NEVER_SOLD by shops",
                    BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("indcomplex:lrasm_missile"))
                            && BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("indcomplex:jassm_missile"))
                            && Catalog.markup("ironvale_defense", "indcomplex:lrasm_missile", 1) == 0.0
                            && Catalog.markup("ironvale_defense", "indcomplex:jassm_missile", 1) == 0.0);

            boolean usAllowed = JetSpec.canCarryLrasm("fighter_jet")
                    && JetSpec.canCarryLrasm("jet_light_w")
                    && JetSpec.canCarryLrasm("jet_strike_w")
                    && JetSpec.canCarryLrasm("bomber_fast_w")
                    && JetSpec.canCarryLrasm("bomber_stealth_w")
                    && JetSpec.canCarryLrasm("bomber_heavy_w");
            r.check("US F-15E, F-16C, F-35, B-1B, B-2, B-52 allowed to mount LRASM/JASSM-ER", usAllowed);

            String f22Err = AirStandoff.compatibilityError("stealth_jet", BvrMissile.Type.LRASM);
            r.check("F-22 Raptor strictly rejected for LRASM with clear air-superiority reason",
                    !JetSpec.canCarryLrasm("stealth_jet") && f22Err.toLowerCase().contains("f-22"), f22Err);

            boolean eastOk = JetSpec.canCarryEastAsm("jet_medium_e")
                    && JetSpec.canCarryEastAsm("jet_light_e")
                    && JetSpec.canCarryEastAsm("jet_stealth_e")
                    && JetSpec.canCarryEastAsm("bomber_fast_e")
                    && JetSpec.canCarryEastAsm("bomber_heavy_e")
                    && !JetSpec.canCarryLrasm("jet_stealth_e");
            r.check("Eastern jets/bombers carry Eastern ASM only, not US LRASM", eastOk);

            // =========================================================================
            // 4. Buildable Aegis Ashore Coastal Defense Station
            // =========================================================================
            AegisAshoreModule.ensureValemontAshore(r.server);
            r.check("Valemont US Aegis Ashore station auto-linked to Valemont CEC",
                    AegisAshoreData.get(r.server).stations.containsKey("valemont_ashore_1"));

            builtStation = AegisAshoreBuilder.construct(lv, site, TEST_OWNER, "", "player", 999999, "Check Aegis Ashore");
            AegisAshoreData.get(r.server).add(builtStation);
            AegisNetwork.refreshSensors(lv);
            boolean ashoreBlockPlaced = lv.getBlockState(builtStation.consolePos).is(AegisModule.AEGIS_CONSOLE.get());
            boolean ashoreLinked = AegisNetwork.linkedSensors(lv, TEST_OWNER, null, site.getX(), site.getZ())
                    .stream().anyMatch(s -> s.kind() == BvrRadar.SensorKind.AEGIS_ASHORE);
            r.check("Aegis Ashore builds SPY-6 deckhouse with Aegis Console & links to player CEC",
                    ashoreBlockPlaced && ashoreLinked && AegisAshoreModule.COST == 4_800_000L);

            // =========================================================================
            // 5. Stationed & Patrolling Player Ground Vehicles (Posture, ROE, Wages)
            // =========================================================================
            patTank = PatrolTick.stationVehicle(lv, TEST_OWNER, "", "tank",
                    "ashore:" + builtStation.id, builtStation.name, site.offset(0, 1, -10), 20,
                    PatrolData.Posture.GUARD_POST, PatrolData.Roe.HOLD_FIRE);
            r.check("Ground vehicle stationed & physical entity spawned",
                    patTank != null && PatrolData.get(r.server).vehicles.containsKey(patTank.id) && patTank.entityUuid != null);

            // Test Posture cycling
            patTank.posture = patTank.posture.next();
            boolean postureOk = patTank.posture == PatrolData.Posture.PERIMETER_PATROL
                    && patTank.posture.next() == PatrolData.Posture.QRF_ESCORT;
            r.check("Ground patrol supports GUARD_POST, PERIMETER_PATROL, QRF_ESCORT", postureOk);

            // Test ROE safety: HOLD_FIRE rejects raider; DEFEND_ONLY accepts raider; owner NEVER targeted!
            testRaider = EntityType.ZOMBIE.create(lv);
            if (testRaider != null) {
                testRaider.setPos(site.getX() + 4, site.getY() + 1, site.getZ() - 10);
                testRaider.addTag("indc_raider");
                lv.addFreshEntity(testRaider);
            }
            boolean holdSafe = !PatrolTick.isValidHostileTarget(lv, patTank, testRaider);
            patTank.roe = PatrolData.Roe.DEFEND_ONLY;
            boolean defendHostile = PatrolTick.isValidHostileTarget(lv, patTank, testRaider);
            boolean neverShootsOwner = !PatrolTick.isValidHostileTarget(lv, patTank, sp);
            r.check("Ground patrol ROE obeys HOLD_FIRE / DEFEND_ONLY and never shoots owner",
                    holdSafe && defendHostile && neverShootsOwner);

            // Test daily crew wage pause if unpaid (NEVER deletes vehicle!)
            long curDay = Bank.day(r.server);
            boolean paidWhenBroke = PatrolTick.runDailyWage(r.server, PatrolData.get(r.server), patTank, curDay + 1);
            r.check("Unpaid daily crew wages pause vehicle safely without deleting it",
                    !paidWhenBroke && patTank.paused && PatrolData.get(r.server).vehicles.containsKey(patTank.id));
        } finally {
            // Clean up all test state cleanly
            FleetData fd = FleetData.get(r.server);
            fd.ships.remove(ffgId);
            fd.ships.remove(lcsId);
            if (distantEnemy != null) AegisNetwork.removeSynthetic(distantEnemy.trackId);
            if (testRaider != null) testRaider.discard();
            if (patTank != null) {
                if (patTank.entityUuid != null) {
                    var e = lv.getEntity(patTank.entityUuid);
                    if (e != null) e.discard();
                }
                PatrolData.get(r.server).remove(patTank.id);
            }
            if (builtStation != null) AegisAshoreData.get(r.server).remove(builtStation.id);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) lv.setChunkForced(scx + dx, scz + dz, false);
            BvrMissile.clear();
            AegisNetwork.refreshSensors(lv);
        }

        r.done();
    }
}
