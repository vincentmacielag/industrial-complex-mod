/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import com.mojang.authlib.GameProfile;
import net.indcomplex.aircombat.JetSpec;
import net.indcomplex.airdef.AirDef;
import net.indcomplex.airdef.AirDefBlocks;
import net.indcomplex.airdef.AirDefData;
import net.indcomplex.airdef.AirDefServer;
import net.indcomplex.aviation.AtcService;
import net.indcomplex.aviation.AtcTower;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.FactionDoctrine;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.Sides;
import net.indcomplex.military.Mil;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryBE;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.StealthJet;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.nio.charset.StandardCharsets;
import java.util.*;

final class AtcNavalBasesCheck {
    private AtcNavalBasesCheck() {}

    // Safe test coordinates far from spawn and far from all 6 off-limits zones
    private static final int BASE_X = 28200, BASE_Z = 28200, BASE_Y = 72;
    private static final int CLAIM_ID = 994388;

    static void run(Checks.Report r) {
        MinecraftServer sv = r.server;
        ServerLevel ow = sv.overworld();
        PropertyData pd = PropertyData.get(ow);
        FactionData fd = FactionData.get(ow);

        GameProfile gp = new GameProfile(UUID.nameUUIDFromBytes("atc-naval-bases-check".getBytes(StandardCharsets.UTF_8)), "atc_naval_chk");
        ServerPlayer player = new ServerPlayer(sv, ow, gp, net.minecraft.server.level.ClientInformation.createDefault());
        player.connection = FakePlayerFactory.get(ow, gp).connection;
        long bankBefore = EconData.get(sv).balance(player.getUUID());

        List<BlockPos> forcedChunks = new ArrayList<>();
        List<Entity> spawnedEntities = new ArrayList<>();
        List<BlockPos> cleanBoxes = new ArrayList<>(); // pairs of min, max
        List<Long> addedNavalPorts = new ArrayList<>();
        Claim testClaim = null;

        try {
            // Force chunks around our test areas (ATC tower, Valemont NB, Ostrand NB, protected claim)
            int[] areaCenters = {BASE_X, BASE_Z, BASE_X + 140, BASE_Z, BASE_X + 300, BASE_Z, BASE_X, BASE_Z + 120};
            for (int i = 0; i < areaCenters.length; i += 2) {
                int ax = areaCenters[i], az = areaCenters[i + 1];
                for (int cx = (ax - 40) >> 4; cx <= (ax + 40) >> 4; cx++) {
                    for (int cz = (az - 40) >> 4; cz <= (az + 40) >> 4; cz++) {
                        ow.setChunkForced(cx, cz, true);
                        forcedChunks.add(new BlockPos(cx, 0, cz));
                    }
                }
            }

            // Prepare flat test pads
            fillPad(ow, BASE_X - 16, BASE_Z - 16, BASE_X + 16, BASE_Z + 16, BASE_Y);
            cleanBoxes.add(new BlockPos(BASE_X - 16, BASE_Y - 4, BASE_Z - 16));
            cleanBoxes.add(new BlockPos(BASE_X + 16, BASE_Y + 34, BASE_Z + 16));

            // ---------------- 1. Furnished Multi-Story ATC Control Tower ----------------
            BlockPos towerBase = new BlockPos(BASE_X, BASE_Y, BASE_Z);
            AtcTower.Built tower = AtcTower.build(ow, towerBase, Direction.SOUTH, "valemont", "Valemont Intl", false);
            r.check("ATC tower builds cleanly on unclaimed pad", tower != null);
            if (tower != null) {
                r.check("ATC tower rooftop has rotating Mil.RADAR beacon", ow.getBlockState(tower.radarPos()).is(Mil.RADAR.get()));
                int glassCount = 0, consoleCount = 0, ladderCount = 0;
                for (int x = BASE_X - 5; x <= BASE_X + 5; x++) {
                    for (int z = BASE_Z - 5; z <= BASE_Z + 5; z++) {
                        for (int y = BASE_Y; y <= BASE_Y + 30; y++) {
                            var st = ow.getBlockState(new BlockPos(x, y, z));
                            if (st.is(Blocks.LIGHT_BLUE_STAINED_GLASS) || st.is(Blocks.TINTED_GLASS)) glassCount++;
                            if (st.is(AirDefBlocks.CABINET.get()) || st.is(AirDefBlocks.CHAIR.get()) || st.is(Blocks.LECTERN) || st.is(Blocks.COMPARATOR)) consoleCount++;
                            if (st.is(Blocks.LADDER)) ladderCount++;
                        }
                    }
                }
                r.check("ATC tower has panoramic glass cab", glassCount >= 24, glassCount);
                r.check("ATC tower has illuminated radar & flight-strip consoles", consoleCount >= 6, consoleCount);
                r.check("ATC tower has continuous ladder shaft", ladderCount >= 18, ladderCount);

                Entity ctrl = tower.controllerId() == null ? null : ow.getEntity(tower.controllerId());
                r.check("ATC Controller NPC spawned inside tower cab", ctrl != null && ctrl.getTags().contains(AtcTower.CONTROLLER_TAG));
                boolean hasHeadset = false;
                if (ctrl instanceof LivingEntity le) {
                    ItemStack head = le.getItemBySlot(EquipmentSlot.HEAD);
                    hasHeadset = !head.isEmpty() && head.getHoverName().getString().contains("Headset");
                }
                r.check("ATC Controller wears comms headset", hasHeadset);
                if (ctrl != null) spawnedEntities.add(ctrl);
            }

            // ---------------- 2. Live ATC Radio Clearances & Hostile Airspace Warning ----------------
            fd.setStanding(player.getUUID(), "valemont", 20);
            fd.setStanding(player.getUUID(), "ostrand", -60);
            player.moveTo(BASE_X + 0.5, BASE_Y + 1, BASE_Z + 0.5);

            AtcService.Facility valAir = new AtcService.Facility("air:val_test", "Valemont Intl", "valemont", towerBase, AtcService.Kind.AIRPORT, "Runway 09", "Helipad 1", 320);
            AtcService.ClearanceResult takeoff = AtcService.requestClearanceAt(player, valAir, "TAKEOFF");
            r.check("ATC issues takeoff clearance with runway & squawk", takeoff.cleared() && !takeoff.hostileWarning()
                    && takeoff.message().contains("Cleared for takeoff") && takeoff.message().contains("Runway 09") && takeoff.message().contains("squawk"), takeoff.message());
            r.check("ATC grants runway priority on takeoff", AtcService.hasPriority(player, valAir.id()));

            AtcService.Facility navPad = new AtcService.Facility("nav:val_test", "Naval Station Valemont", "valemont", towerBase, AtcService.Kind.NAVALBASE, "Helipad 1", "Helipad 1", 280);
            AtcService.ClearanceResult landing = AtcService.requestClearanceAt(player, navPad, "LANDING");
            r.check("ATC issues landing clearance for naval helipad", landing.cleared() && landing.message().contains("Cleared to land Helipad 1"), landing.message());

            AtcService.Facility ostMil = new AtcService.Facility("mil:ost_test", "Ostrand Air Base", "ostrand", towerBase, AtcService.Kind.MILBASE, "Runway 09", "Helipad 1", 340);
            AtcService.ClearanceResult hostileWarn = AtcService.requestClearanceAt(player, ostMil, "LANDING");
            r.check("ATC denies clearance and warns in hostile airspace", !hostileWarn.cleared() && hostileWarn.hostileWarning()
                    && hostileWarn.message().contains("hostile airspace") && hostileWarn.clearance() != null && hostileWarn.clearance().squawk() == 7700, hostileWarn.message());

            String[] valFrames = FactionDoctrine.airframes("valemont");
            String[] ostFrames = FactionDoctrine.airframes("ostrand");
            r.check("Valemont airbase fields US F-22/F-35/F-15/F-16 lineup",
                    Arrays.asList(valFrames).containsAll(List.of("stealth_jet", "jet_strike_w", "fighter_jet", "jet_light_w")), Arrays.toString(valFrames));
            r.check("Ostrand airbase fields Eastern J-20/Su-27/MiG-29 lineup",
                    Arrays.asList(ostFrames).containsAll(List.of("jet_stealth_e", "jet_medium_e", "jet_light_e")), Arrays.toString(ostFrames));
            r.check("US F-22 outperforms Eastern J-20 in stealth, speed & lock range",
                    JetSpec.byId("stealth_jet").stealth() > JetSpec.byId("jet_stealth_e").stealth()
                            && JetSpec.byId("stealth_jet").burner() > JetSpec.byId("jet_stealth_e").burner()
                            && JetSpec.byId("stealth_jet").lockRange() > JetSpec.byId("jet_stealth_e").lockRange());
            r.check("Valemont uses Patriot + Laser Sentry; East uses Stolb + strictly ZERO lasers",
                    AirDef.BATTERY.equals(FactionDoctrine.longRangeBattery("valemont"))
                            && FactionDoctrine.usesLaserSentry("valemont")
                            && AirDef.STOLB.equals(FactionDoctrine.longRangeBattery("ostrand"))
                            && !FactionDoctrine.allowsLasers("ostrand")
                            && !FactionDoctrine.allowsLasers("ironhaven")
                            && !FactionDoctrine.allowsLasers("kaldera"));

            BlockPos eastSentryPos = new BlockPos(BASE_X + 10, BASE_Y + 1, BASE_Z + 10);
            ow.setBlock(eastSentryPos, Sentry.CRAM.get().defaultBlockState(), 3);
            if (ow.getBlockEntity(eastSentryPos) instanceof SentryBE eastBe) {
                eastBe.installNation("ostrand", Direction.NORTH, true);
                r.check("SentryBE enforces ZERO lasers on Eastern nation", !eastBe.laser);
            } else {
                r.check("SentryBE enforces ZERO lasers on Eastern nation", false, "missing BE");
            }
            ow.setBlock(eastSentryPos, Blocks.AIR.defaultBlockState(), 3);

            StealthJet f22 = Vehicles.STEALTH.get().create(ow);
            Fighter su27 = Vehicles.JET.get().create(ow);
            if (f22 != null && su27 != null) {
                f22.addTag("indc_air:stealth_jet");
                su27.addTag("indc_air:jet_medium_e");
                r.check("Tagged 0.4.3 jets load authentic JetSpec (F-22 > Su-27)",
                        f22.spec().lockRange() > su27.spec().lockRange() && f22.spec().stealth() > su27.spec().stealth());
                f22.discard(); su27.discard();
            }

            // ---------------- 4. Faction Naval Base Counts & Defense Matrix ----------------
            List<NavalBases.Site> allNb = NavalBases.allSites(ow);
            long valLarge = allNb.stream().filter(s -> s.nation().equals("valemont") && s.tier() == NavalBases.Tier.LARGE).count();
            long valPatrol = allNb.stream().filter(s -> s.nation().equals("valemont") && s.tier() == NavalBases.Tier.PATROL).count();
            boolean allValHeavy = allNb.stream().filter(s -> s.nation().equals("valemont"))
                    .allMatch(s -> s.hasLrasm() && s.hasCoastalAsm() && s.radarRange() == 500 && s.style() == NavalBases.Style.WESTERN);
            r.check("Valemont has 5 Large + 3 Patrol naval bases", valLarge == 5 && valPatrol == 3, valLarge + "L+" + valPatrol + "P");
            r.check("EVERY Valemont naval base has LRASM/JASSM & 500m phased-array radar", allValHeavy);

            boolean eastCountsOk = true, eastZeroLasers = true;
            for (String en : List.of("ostrand", "ironhaven", "kaldera")) {
                long l = allNb.stream().filter(s -> s.nation().equals(en) && s.tier() == NavalBases.Tier.LARGE).count();
                long p = allNb.stream().filter(s -> s.nation().equals(en) && s.tier() == NavalBases.Tier.PATROL).count();
                if (l < 2 || l > 4 || p < 1) eastCountsOk = false;
                if (allNb.stream().filter(s -> s.nation().equals(en)).anyMatch(NavalBases.Site::hasLaserDefense)) eastZeroLasers = false;
            }
            r.check("Eastern countries have 2-4 Large naval bases + patrol stations each", eastCountsOk);
            r.check("Eastern naval bases have strictly ZERO lasers", eastZeroLasers);

            boolean othersOk = true, selectiveAsmOk = true;
            for (String on : List.of("sunreach", "verdant", "red_mesa", "saltmarsh", "tarnfell", "brinehold")) {
                long l = allNb.stream().filter(s -> s.nation().equals(on) && s.tier() == NavalBases.Tier.LARGE).count();
                long p = allNb.stream().filter(s -> s.nation().equals(on) && s.tier() == NavalBases.Tier.PATROL).count();
                if (l < 2 || l > 3 || p < 1) othersOk = false;
                // Non-US countries: Large primary bases get coastal ASM; minor Patrol stations do NOT
                boolean lAsm = allNb.stream().filter(s -> s.nation().equals(on) && s.tier() == NavalBases.Tier.LARGE).allMatch(NavalBases.Site::hasCoastalAsm);
                boolean pNoAsm = allNb.stream().filter(s -> s.nation().equals(on) && s.tier() == NavalBases.Tier.PATROL).noneMatch(NavalBases.Site::hasCoastalAsm);
                if (!lAsm || !pNoAsm) selectiveAsmOk = false;
            }
            r.check("All other countries have 2-3 Large naval bases + patrol stations each", othersOk);
            r.check("Non-US coastal ASM is selective (primary Large bases only, not minor patrol stations)", selectiveAsmOk);

            // ---------------- 5. Build Valemont & Ostrand Large Naval Bases + Live Logistics ----------------
            NavalBases.Site valSite = NavalBases.makeSite("chk_val_nb", "Test NSB Valemont", "valemont",
                    NavalBases.Tier.LARGE, NavalBases.Style.WESTERN, BASE_X + 140, BASE_Z, Direction.SOUTH, BASE_Y);
            cleanBoxes.add(new BlockPos(BASE_X + 140 - 34, BASE_Y - 8, BASE_Z - 36));
            cleanBoxes.add(new BlockPos(BASE_X + 140 + 34, BASE_Y + 30, BASE_Z + 36));
            boolean valBuilt = NavalBaseBuilder.build(ow, valSite);
            r.check("Valemont Large Naval Base builds cleanly", valBuilt);
            addedNavalPorts.add(valSite.pierPos().asLong());

            NavalData.Port valPort = NavalData.get(ow).nearest(valSite.pierPos(), 24);
            r.check("Naval Base deep-water pier auto-registered in NavalData", valPort != null && valPort.hasLayout(), valPort == null ? "null" : valPort.name);

            int valPatriot = 0, valLaser = 0, valShore = 0, valRadar = 0;
            for (int x = BASE_X + 140 - 30; x <= BASE_X + 140 + 30; x++) {
                for (int z = BASE_Z - 32; z <= BASE_Z + 32; z++) {
                    for (int y = BASE_Y; y <= BASE_Y + 26; y++) {
                        BlockPos bp = new BlockPos(x, y, z);
                        var st = ow.getBlockState(bp);
                        if (st.is(AirDefBlocks.BATTERY.get())) valPatriot++;
                        if (st.is(Factions.BATTERY.get())) valShore++;
                        if (st.is(Mil.RADAR.get())) valRadar++;
                        if (ow.getBlockEntity(bp) instanceof SentryBE sb && sb.laser) valLaser++;
                    }
                }
            }
            r.check("Valemont Naval Base has Patriot + LRASM ShoreBattery + Radar + Laser Sentry",
                    valPatriot >= 1 && valShore >= 1 && valRadar >= 1 && valLaser >= 1,
                    "patriot=" + valPatriot + " shore=" + valShore + " radar=" + valRadar + " laser=" + valLaser);

            List<Entity> sailors = ow.getEntities((Entity) null, new AABB(valSite.origin()).inflate(35),
                    e -> e.isAlive() && e.getTags().contains(NavalBaseBuilder.LOGISTICS_TAG));
            r.check("Naval Logistics Sailor NPCs staffed at repair pier & munitions depot", sailors.size() >= 2, sailors.size());
            spawnedEntities.addAll(sailors);
            spawnedEntities.addAll(ow.getEntities((Entity) null, new AABB(valSite.origin()).inflate(35),
                    e -> e.isAlive() && e.getTags().contains(AtcTower.CONTROLLER_TAG)));

            // Build Ostrand Large Naval Base and verify Stolb + ZERO lasers
            NavalBases.Site ostSite = NavalBases.makeSite("chk_ost_nb", "Test Ostrand Fleet Base", "ostrand",
                    NavalBases.Tier.LARGE, NavalBases.Style.EASTERN, BASE_X + 300, BASE_Z, Direction.SOUTH, BASE_Y);
            cleanBoxes.add(new BlockPos(BASE_X + 300 - 34, BASE_Y - 8, BASE_Z - 36));
            cleanBoxes.add(new BlockPos(BASE_X + 300 + 34, BASE_Y + 30, BASE_Z + 36));
            boolean ostBuilt = NavalBaseBuilder.build(ow, ostSite);
            r.check("Ostrand Large Naval Base builds cleanly", ostBuilt);
            addedNavalPorts.add(ostSite.pierPos().asLong());
            int ostStolb = 0, ostLasers = 0;
            for (int x = BASE_X + 300 - 30; x <= BASE_X + 300 + 30; x++) {
                for (int z = BASE_Z - 32; z <= BASE_Z + 32; z++) {
                    for (int y = BASE_Y; y <= BASE_Y + 26; y++) {
                        BlockPos bp = new BlockPos(x, y, z);
                        if (ow.getBlockState(bp).is(AirDefBlocks.STOLB.get())) ostStolb++;
                        if (ow.getBlockEntity(bp) instanceof SentryBE sb && sb.laser) ostLasers++;
                    }
                }
            }
            r.check("Ostrand Naval Base deploys Stolb SAM and strictly ZERO lasers", ostStolb >= 1 && ostLasers == 0,
                    "stolb=" + ostStolb + " lasers=" + ostLasers);
            spawnedEntities.addAll(ow.getEntities((Entity) null, new AABB(ostSite.origin()).inflate(35),
                    e -> e.isAlive() && (e.getTags().contains(NavalBaseBuilder.LOGISTICS_TAG) || e.getTags().contains(AtcTower.CONTROLLER_TAG))));

            // NPC Warship automatic restock & repair
            WarShip npcShip = Naval.WARSHIP.get().create(ow);
            if (npcShip != null) {
                npcShip.init(WarClass.FRIGATE, "valemont");
                npcShip.moveTo(valSite.pierPos().getX() + 8.5, BASE_Y - 0.5, valSite.pierPos().getZ() + 4.5, 0, 0);
                npcShip.setHealth(npcShip.maxHealth() * 0.4f);
                npcShip.setMissiles(0);
                ow.addFreshEntity(npcShip);
                spawnedEntities.add(npcShip);
                boolean serviced = NavalBaseLogistics.serviceNpcWarship(ow, npcShip, valSite);
                r.check("NPC friendly warship auto-repaired & restocked at naval base",
                        serviced && npcShip.health() >= npcShip.maxHealth() - 0.1f && npcShip.missiles() == ShipMissiles.stock(WarClass.FRIGATE),
                        "hp=" + npcShip.health() + "/" + npcShip.maxHealth() + " msl=" + npcShip.missiles());
            }

            // Player fleet restock & repair (2 ships: FleetShip + Gunboat) with standing discount & hostile refusal
            EconData.get(sv).add(player.getUUID(), 5_000_000L, "test funding", 0);
            player.moveTo(valSite.pierPos().getX() + 0.5, BASE_Y + 1, valSite.pierPos().getZ() + 0.5);
            FleetShip pFrigate = (FleetShip) WarShip.forPlayer(ow, WarClass.FFG_W, player.getUUID(), "");
            WarShip pGunboat = WarShip.forPlayer(ow, WarClass.GUNBOAT, player.getUUID(), "");
            if (pFrigate != null && pGunboat != null) {
                pFrigate.moveTo(valSite.pierPos().getX() - 10.5, BASE_Y - 0.5, valSite.pierPos().getZ() + 6.5, 0, 0);
                pGunboat.moveTo(valSite.pierPos().getX() + 10.5, BASE_Y - 0.5, valSite.pierPos().getZ() + 6.5, 0, 0);
                ow.addFreshEntity(pFrigate);
                ow.addFreshEntity(pGunboat);
                spawnedEntities.add(pFrigate);
                spawnedEntities.add(pGunboat);

                // A) Neutral standing (0 -> 1.00x)
                fd.setStanding(player.getUUID(), "valemont", 0);
                pFrigate.setHealth(pFrigate.maxHealth() * 0.5f);
                pFrigate.setMissiles(0);
                pGunboat.setHealth(pGunboat.maxHealth() * 0.5f);
                pGunboat.setMissiles(0);
                NavalBaseLogistics.ServiceResult neutralRes = NavalBaseLogistics.servicePlayerFleet(player, valSite);
                r.check("Player 2-ship fleet repaired & restocked at neutral standing",
                        neutralRes.ok() && neutralRes.shipsServiced() == 2 && neutralRes.costCharged() > 0
                                && pFrigate.health() >= pFrigate.maxHealth() - 0.1f
                                && pGunboat.health() >= pGunboat.maxHealth() - 0.1f
                                && pFrigate.missiles() == ShipMissiles.tubes(WarClass.FFG_W)
                                && pGunboat.missiles() == ShipMissiles.tubes(WarClass.GUNBOAT),
                        neutralRes.message());

                // B) Allied standing (+60 -> 0.70x discount)
                fd.setStanding(player.getUUID(), "valemont", 60);
                pFrigate.setHealth(pFrigate.maxHealth() * 0.5f);
                pFrigate.setMissiles(0);
                for (int w = 0; w < ShipOps.WEAPONS; w++) pFrigate.ops.mag[w] = 0;
                pGunboat.setHealth(pGunboat.maxHealth() * 0.5f);
                pGunboat.setMissiles(0);
                NavalBaseLogistics.ServiceResult allyRes = NavalBaseLogistics.servicePlayerFleet(player, valSite);
                r.check("Allied standing grants cheaper fleet service discount (0.70x)",
                        allyRes.ok() && allyRes.priceMultiplier() <= 0.71 && allyRes.costCharged() < neutralRes.costCharged(),
                        "ally=" + allyRes.costCharged() + " vs neutral=" + neutralRes.costCharged());

                // C) Hostile standing (-60 -> refused, $0 charged, ships untouched)
                fd.setStanding(player.getUUID(), "valemont", -60);
                pFrigate.setHealth(pFrigate.maxHealth() * 0.4f);
                long balPreHostile = EconData.get(sv).balance(player.getUUID());
                NavalBaseLogistics.ServiceResult hostRes = NavalBaseLogistics.servicePlayerFleet(player, valSite);
                r.check("Hostile nation refuses fleet service with $0 charged",
                        !hostRes.ok() && hostRes.refusedHostile() && hostRes.costCharged() == 0
                                && EconData.get(sv).balance(player.getUUID()) == balPreHostile
                                && pFrigate.health() < pFrigate.maxHealth() * 0.5f,
                        hostRes.message());
            }

            // ---------------- 6. Zero Damage to Player Claims ----------------
            int claimX = BASE_X, claimZ = BASE_Z + 120;
            BlockPos markerPos = new BlockPos(claimX, BASE_Y + 1, claimZ);
            ow.setBlock(markerPos.below(), Blocks.STONE.defaultBlockState(), 2);
            ow.setBlock(markerPos, Blocks.DIAMOND_BLOCK.defaultBlockState(), 2);
            cleanBoxes.add(new BlockPos(claimX - 4, BASE_Y - 2, claimZ - 4));
            cleanBoxes.add(new BlockPos(claimX + 4, BASE_Y + 4, claimZ + 4));

            testClaim = new Claim(Claim.Kind.DEED, CLAIM_ID);
            testClaim.x0 = claimX - 12; testClaim.z0 = claimZ - 12;
            testClaim.x1 = claimX + 12; testClaim.z1 = claimZ + 12;
            testClaim.owner = player.getUUID(); testClaim.ownerName = "atc_naval_chk";
            pd.deeds.add(testClaim);

            AtcTower.Built blockedTower = AtcTower.build(ow, new BlockPos(claimX, BASE_Y, claimZ), Direction.SOUTH, "valemont", "Blocked Tower", true);
            NavalBases.Site blockedNb = NavalBases.makeSite("chk_blocked_nb", "Blocked NB", "valemont",
                    NavalBases.Tier.PATROL, NavalBases.Style.WESTERN, claimX, claimZ, Direction.SOUTH, BASE_Y);
            boolean blockedNbBuilt = NavalBaseBuilder.build(ow, blockedNb);
            r.check("ATC Tower & Naval Base refuse to overwrite player-owned claims",
                    blockedTower == null && !blockedNbBuilt && ow.getBlockState(markerPos).is(Blocks.DIAMOND_BLOCK));
        } finally {
            if (testClaim != null) pd.deeds.remove(testClaim);
            for (Entity e : spawnedEntities) if (e != null && !e.isRemoved()) e.discard();
            for (int i = 0; i < cleanBoxes.size(); i += 2) {
                BlockPos lo = cleanBoxes.get(i), hi = cleanBoxes.get(i + 1);
                // Clean any AirDefData records inside test boxes
                AirDefData ad = AirDefData.get(sv);
                for (long k : List.copyOf(ad.units.keySet())) {
                    BlockPos bp = BlockPos.of(k);
                    if (bp.getX() >= lo.getX() && bp.getX() <= hi.getX() && bp.getZ() >= lo.getZ() && bp.getZ() <= hi.getZ()) {
                        AirDefServer.removed(ow, bp);
                    }
                }
                BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
                for (int x = lo.getX(); x <= hi.getX(); x++) {
                    for (int z = lo.getZ(); z <= hi.getZ(); z++) {
                        for (int y = lo.getY(); y <= hi.getY(); y++) {
                            ow.setBlock(mp.set(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                        }
                    }
                }
            }
            NavalData nd = NavalData.get(ow);
            for (long key : addedNavalPorts) nd.ports.remove(key);
            nd.setDirty();
            fd.standing.remove(player.getUUID()); fd.setDirty();
            long diff = EconData.get(sv).balance(player.getUUID()) - bankBefore;
            if (diff != 0) EconData.get(sv).add(player.getUUID(), -diff, "check cleanup", 0);
            for (BlockPos c : forcedChunks) ow.setChunkForced(c.getX(), c.getZ(), false);
            r.done();
        }
    }

    private static void fillPad(ServerLevel lv, int x0, int z0, int x1, int z1, int y) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                lv.setBlock(mp.set(x, y, z), Blocks.STONE.defaultBlockState(), 2);
                for (int yy = y + 1; yy <= y + 32; yy++) lv.setBlock(mp.set(x, yy, z), Blocks.AIR.defaultBlockState(), 2);
            }
        }
    }
}
