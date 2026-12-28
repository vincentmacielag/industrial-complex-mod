/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import com.mojang.authlib.GameProfile;
import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.chips.Chips;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Looks;
import net.indcomplex.construct.Plans;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.datacenter.DataCenter;
import net.indcomplex.datacenter.DcBE;
import net.indcomplex.datacenter.DcData;
import net.indcomplex.datacenter.Hosting;
import net.indcomplex.defense.industry.Bloc;
import net.indcomplex.defense.industry.DefenseContracts;
import net.indcomplex.defense.industry.DefenseOrigin;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Outcome;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.Land;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.licensing.Gate;
import net.indcomplex.licensing.LicData;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.manage.ManageData;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Sites;
import net.indcomplex.pharmalab.CleanZone;
import net.indcomplex.power.Gen;
import net.indcomplex.power.TownPower;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.AutoShip;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.ship.ShipData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.install.Install;
import net.indcomplex.turnkey.install.InstallData;
import net.indcomplex.turnkey.install.Rooms;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * "/indc check all_businesses_e2e": Full player-simulation headless E2E suite for Solo & 2-Player Co-op:
 * - Phase A: Turnkey Spot & Machine Completeness Audit (needed before optional, every Pharma building has gmp_air_unit).
 * - Phase B: Solo real-player Land.buy -> turnkey install -> Places.press("floor:all") -> Manager hire ->
 *   zero infinite re-buying -> Chip Fab production + shipping + payout, Pharma CleanZone, Weapons Plant
 *   (WP_HANDLER porter + Licensing.Gate remote owner check), Jet Engine Plant, Data Center hosting payout,
 *   Power Station (GEN_FUSION fuel quote), and Defense Contract Shipping (Ship.shippable accepts DefenseContracts.ours).
 * - Phase C: 2-Player Co-op (Alice + Bob 60/40 company + StrangerEve blocked): Land.buy + Assign.land ->
 *   Bob sees plot in Places.list -> Bob installs turnkey charged to company bank -> hires crew ->
 *   runs company order using Alice's turnkey chest (Sites.mayUse + OrderManager.hasHands) ->
 *   TownPower visibility for Bob -> StrangerEve blocked -> closing solo company returns land cleanly (c.biz.isEmpty()).
 */
public final class AllBusinessesE2eCheck {
    private static final UUID SOLO_ID = UUID.nameUUIDFromBytes("indc-allbiz-solo".getBytes(StandardCharsets.UTF_8));
    private static final UUID ALICE_ID = UUID.nameUUIDFromBytes("indc-allbiz-alice".getBytes(StandardCharsets.UTF_8));
    private static final UUID BOB_ID = UUID.nameUUIDFromBytes("indc-allbiz-bob".getBytes(StandardCharsets.UTF_8));
    private static final UUID EVE_ID = UUID.nameUUIDFromBytes("indc-allbiz-eve".getBytes(StandardCharsets.UTF_8));

    private static final String SOLO_ACC = "p:" + SOLO_ID;
    private static final int SOLO_CONTRACT_ID = 2_000_000_811;
    private static final int DEF_CONTRACT_ID = 2_000_000_812;
    private static final int FLOOR_Y = 140;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int GONE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private static final String[] KEY_FACILITIES = {
            "estate_jet_a", "chip_fab_shell", "med_works", "pharma_kestrel_works", "factory", "complex"
    };
    private static final String[] PHARMA_BUILDINGS = {
            "med_works", "pharma_calloway_works", "pharma_halvorsen_works", "pharma_kestrel_works",
            "pharma_meridian_works", "pharma_lab_desert", "pharma_lab_distillery", "pharma_lab_garage",
            "pharma_lab_harbor", "pharma_lab_jungle", "pharma_lab_townhouse"
    };

    private final Checks.Report r;
    private final MinecraftServer s;
    private final ServerLevel lv;
    private final ServerPlayer solo, alice, bob, eve;

    private boolean prevPower, prevAero;
    private Hooks.NationAt prevNationAt;
    private final Set<Long> forcedChunks = new HashSet<>();
    private final List<Claim> createdClaims = new ArrayList<>();
    private final List<ConstructData.Site> createdSites = new ArrayList<>();
    private final List<BlockPos> placedBlocks = new ArrayList<>();
    private final List<BlockPos> placedMachines = new ArrayList<>();
    private final List<BlockPos> placedContainers = new ArrayList<>();
    private final List<BlockPos> placedDc = new ArrayList<>();
    private final List<String> createdBizIds = new ArrayList<>();

    // Phase B state
    private Claim soloClaim;
    private ConstructData.Site soloPharmaSite;
    private BlockPos soloChipBrake, soloChipLitho, soloChipChest, soloChipCrate, soloJetStand, soloWeaponLathe;
    private BlockPos soloDcConsole, soloDcRack, soloDcCooler;
    private Order soloChipOrder;
    private long soloBalBeforeContract;

    // Phase C state
    private String coopBizId = "";
    private String soloCloseBizId = "";
    private Claim coopClaim, soloCloseClaim;
    private ConstructData.Site coopWorkshopSite;
    private BlockPos aliceChest, coopPlateMill, coopCrate;
    private Order bobOrder;

    private AllBusinessesE2eCheck(Checks.Report r) {
        this.r = r;
        this.s = r.server;
        this.lv = s.overworld();
        this.solo = FakePlayerFactory.get(lv, new GameProfile(SOLO_ID, "SoloBizE2e"));
        this.alice = FakePlayerFactory.get(lv, new GameProfile(ALICE_ID, "AliceCoopE2e"));
        this.bob = FakePlayerFactory.get(lv, new GameProfile(BOB_ID, "BobCoopE2e"));
        this.eve = FakePlayerFactory.get(lv, new GameProfile(EVE_ID, "StrangerEve"));
    }

    public static void init() {
        Checks.add("all_businesses_e2e", AllBusinessesE2eCheck::run);
    }

    public static void run(Checks.Report r) {
        r.limit(60_000);
        AllBusinessesE2eCheck k = new AllBusinessesE2eCheck(r);
        try {
            k.runPhaseA();
            k.startPhaseB();
        } catch (Throwable ex) {
            r.check("all_businesses_e2e: ran without uncaught error", false, ex.toString());
            k.cleanup();
        }
    }

    // ------------------------------------------------------------------ Phase A: Turnkey Spot & Machine Completeness Audit
    private void runPhaseA() {
        for (String piece : KEY_FACILITIES) {
            List<Integer> looks = Looks.of(piece).isEmpty() ? List.of(0) : Looks.of(piece);
            int style = looks.get(0);
            List<Spot> resolved = Rooms.spots(lv, piece, 0, style);
            List<String> missingNeeded = new ArrayList<>();
            for (Spot sp : resolved) {
                if (sp.needed() && sp.auto()) missingNeeded.add(sp.id() + "(" + sp.item() + ")");
            }
            r.check("Phase A [" + piece + "]: all needed spots resolved (needed placed before optional)",
                    !resolved.isEmpty() && missingNeeded.isEmpty(),
                    missingNeeded.isEmpty() ? "spots=" + resolved.size() : "unplacedNeeded=" + missingNeeded);
        }

        for (String pharma : PHARMA_BUILDINGS) {
            if ("med_works".equals(pharma)) continue; // med_works pre-builds gmp_air_unit inside med_works.nbt (verified in Phase B CleanZone check)
            List<Integer> looks = Looks.of(pharma).isEmpty() ? List.of(0) : Looks.of(pharma);
            int style = looks.get(0);
            List<Spot> raw = Spots.of(pharma, style);
            List<Spot> resolved = Catalogue.piece(pharma) != null ? Rooms.spots(lv, pharma, 0, style) : raw;
            boolean hasAir = resolved.stream().anyMatch(sp -> "indcomplex:gmp_air_unit".equals(sp.item()));
            boolean airResolved = resolved.stream().anyMatch(sp -> "indcomplex:gmp_air_unit".equals(sp.item()) && !sp.auto());
            r.check("Phase A [Pharma " + pharma + "]: has resolved gmp_air_unit spot",
                    hasAir && airResolved,
                    "hasAir=" + hasAir + " airResolved=" + airResolved + " totalSpots=" + resolved.size());
        }
    }

    // ------------------------------------------------------------------ Phase B: Solo Real-Player Full Lifecycle
    private void startPhaseB() {
        prevPower = Chips.powerForCheck(true);
        prevAero = net.indcomplex.aero.AeroGate.bypass;
        net.indcomplex.aero.AeroGate.bypass = true;
        prevNationAt = Hooks.nationAt;
        net.indcomplex.manage.line.OrderLine.noJobsFor = SOLO_ID;

        fund(SOLO_ID, 50_000_000L);
        fund(ALICE_ID, 25_000_000L);
        fund(BOB_ID, 25_000_000L);
        fund(EVE_ID, 2_000_000L);

        // 1. Real Land.buy for Solo (LandSize.M = 128x128 so med_works + Chip + Jet + Weapons + DC all fit strictly inside claim!)
        BlockPos sp = lv.getSharedSpawnPos();
        int[] soloLoc = findBuyableSpot(solo, LandSize.M, ((sp.getX() >> 4) << 4) + 3200, ((sp.getZ() >> 4) << 4) - 3200);
        if (!r.check("Phase B: found free LandSize.M parcel for Solo", soloLoc != null)) {
            cleanup();
            return;
        }
        soloClaim = buyLandAndRecord(solo, LandSize.M, soloLoc[0], soloLoc[1]);
        if (!r.check("Phase B: Solo Land.buy succeeded & created parcel claim",
                soloClaim != null && SOLO_ID.equals(soloClaim.owner) && Land.isParcel(lv, soloClaim))) {
            cleanup();
            return;
        }
        forceClaim(soloClaim);

        // 2. Stamp med_works on west side of Solo's parcel and buy turnkey equipment via real Install.buyPackage
        Catalogue.Piece medPiece = Catalogue.piece("med_works");
        int medCx = soloClaim.x0 + 24;
        int medCz = soloClaim.z0 + 24;
        soloPharmaSite = stampFinishedBuilding(SOLO_ID, medPiece, 0, medCx, medCz, FLOOR_Y);
        if (!r.check("Phase B: med_works stamped cleanly on Solo's parcel", soloPharmaSite != null)) {
            cleanup();
            return;
        }
        Install.Target medTarget = Install.targets(solo).stream()
                .filter(t -> t.site() == soloPharmaSite.id)
                .findFirst().orElse(null);
        String buyMedErr = medTarget == null ? "no target" : Install.buyPackage(solo, medTarget, "", false);
        r.check("Phase B: Solo bought med_works turnkey package via Install.buyPackage",
                medTarget != null && buyMedErr.isEmpty(), buyMedErr);

        // 3. Build an open floor pad on the east side of Solo's parcel for Chip Fab, Jet Engine Plant, Weapons Plant & Data Center
        BlockPos padBase = new BlockPos(soloClaim.x0 + 54, FLOOR_Y, soloClaim.z0 + 8);
        for (int dx = -2; dx <= 38; dx++) {
            for (int dz = -2; dz <= 60; dz++) {
                setTestBlock(padBase.offset(dx, 0, dz), Blocks.STONE_BRICKS.defaultBlockState());
                for (int dy = 1; dy <= 7; dy++) {
                    setTestBlock(padBase.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }

        // Chip Fab machines + chest + shipping crate
        soloChipBrake = padBase.offset(2, 1, 2);
        soloChipLitho = padBase.offset(12, 1, 2);
        soloChipChest = padBase.offset(6, 1, 10);
        soloChipCrate = padBase.offset(10, 1, 10);
        placeMachine(soloChipBrake, MachineType.PRESS_BRAKE, SOLO_ID);
        placeMachine(soloChipLitho, MachineType.LITHOGRAPHY_CELL, SOLO_ID);
        placeChest(soloChipChest, SOLO_ID);
        placeCrate(soloChipCrate, SOLO_ID);

        // Jet Engine Plant machine
        soloJetStand = padBase.offset(24, 1, 20);
        placeMachine(soloJetStand, MachineType.JET_ENGINE_ASSEMBLY_STAND, SOLO_ID);

        // Weapons Plant: WP_HANDLER porter check + Licensing.Gate remote owner check!
        FabRole wpPorter = FabRole.of("wp_handler");
        boolean hasWpPorter = (wpPorter != null && wpPorter.porter)
                || FabRole.Plant.WEAPONS.roles().stream().anyMatch(x -> x.porter);
        r.check("Phase B [Weapons Plant]: WP_HANDLER porter role registered on Plant.WEAPONS",
                hasWpPorter, "roles=" + FabRole.Plant.WEAPONS.roles());

        soloWeaponLathe = padBase.offset(2, 1, 26);
        placeMachine(soloWeaponLathe, MachineType.CNC_LATHE, SOLO_ID);
        testRemoteWeaponLicensing();

        // Power Station: GEN_FUSION fuel quote via Supplies.quote
        Item fusionFuel = Prices.item("indcomplex:fusion_fuel_cell");
        int burnTicks = fusionFuel == Items.AIR ? 0 : Gen.FUSION.burnTicks(new ItemStack(fusionFuel));
        Supplies.Quote fusionQuote = fusionFuel == Items.AIR ? null : Supplies.quote(solo, SOLO_ID, fusionFuel, 4);
        r.check("Phase B [Power Station]: GEN_FUSION fusion_fuel_cell burns & is quotable via Supplies.quote",
                fusionFuel != Items.AIR && burnTicks > 0 && fusionQuote != null && fusionQuote.price() > 0,
                "burn=" + burnTicks + " quote=" + fusionQuote);

        // Data Center hosting payout on Solo's claim (place diesel generator well clear of DC blocks so multiblock fillers never collide)
        BlockPos dcGenPos = padBase.offset(10, 1, 44);
        net.indcomplex.power.Power.place(lv, dcGenPos, Direction.SOUTH, Gen.DIESEL);
        if (lv.getBlockEntity(dcGenPos) instanceof net.indcomplex.power.GeneratorBE gbe) {
            gbe.fuel = Gen.DIESEL.cap;
            gbe.water = Gen.DIESEL.cap;
            gbe.charge = gbe.cap();
            gbe.running = true;
            gbe.enabled = true;
            gbe.sync();
            net.indcomplex.power.PowerGrid.addGen(lv, gbe);
        }
        placedBlocks.add(dcGenPos.immutable());
        soloDcConsole = padBase.offset(18, 1, 36);
        soloDcRack = padBase.offset(20, 1, 36);
        soloDcCooler = padBase.offset(22, 1, 36);
        testDataCenterHostingPayout();

        // Hire Auto Manager with $50k/day budget on Solo's personal account (also enables Away.standInFor for AutoShip)
        hireManager(solo, SOLO_ACC, 50_000L);

        // Defense Contract Shipping: Ship.shippable accepts DefenseContracts.ours
        testDefenseContractShipping(padBase.offset(2, 1, 36));

        // Wait for real InstallModule ticks to finish placing all med_works turnkey machines (up to 400 ticks)
        pollSoloTurnkeyInstall(0);
    }

    private void testRemoteWeaponLicensing() {
        Job barrelJob = Jobs.get("pistol_barrel");
        ProductionMachineBlockEntity be = lv.getBlockEntity(soloWeaponLathe) instanceof ProductionMachineBlockEntity pm ? pm : null;
        if (!r.check("Phase B [Weapons Plant]: pistol_barrel job & CNC_LATHE ready for Gate test", barrelJob != null && be != null)) return;

        // Teleport Solo > 250 blocks away so proximity check (48 blocks) CANNOT pass; only remote owner check can!
        solo.teleportTo(soloWeaponLathe.getX() + 280.5, FLOOR_Y + 2.0, soloWeaponLathe.getZ() + 280.5);
        Hooks.nationAt = (level, pos) -> pos.equals(soloWeaponLathe) ? "valemont" : prevNationAt.at(level, pos);
        LicData lic = LicData.get(s);
        String holderKey = lv.dimension().location() + "|" + soloWeaponLathe.getX() + "," + soloWeaponLathe.getY() + "," + soloWeaponLathe.getZ();
        lic.holders.remove(holderKey);
        lic.revoke(SOLO_ID, Gate.FIREARMS, "valemont");
        try {
            boolean deniedWithoutLic = !Gate.allowed(be, barrelJob);
            lic.give(SOLO_ID, Gate.FIREARMS, "valemont");
            boolean allowedRemoteOwner = Gate.allowed(be, barrelJob);
            r.check("Phase B [Weapons Plant]: Licensing.Gate blocks unlicensed machine and allows licensed REMOTE owner",
                    deniedWithoutLic && allowedRemoteOwner,
                    "deniedWithout=" + deniedWithoutLic + " allowedRemote=" + allowedRemoteOwner);
        } finally {
            Hooks.nationAt = prevNationAt;
            lic.revoke(SOLO_ID, Gate.FIREARMS, "valemont");
            lic.holders.remove(holderKey);
            lic.setDirty();
        }
    }

    private void testDefenseContractShipping(BlockPos cratePos) {
        placeCrate(cratePos, SOLO_ID);
        ShipCrateBE crateBe = lv.getBlockEntity(cratePos) instanceof ShipCrateBE sc ? sc : null;
        String itemPath = Bloc.pick(Bloc.Role.IFV, "valemont");
        if (itemPath == null) itemPath = "ifv_w";
        String fullId = Prices.ind(itemPath);
        Item item = Prices.item(fullId);

        ContractBoard board = ContractBoard.get(s);
        board.contracts.removeIf(x -> x.id == DEF_CONTRACT_ID);
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = DEF_CONTRACT_ID;
        c.kind = ContractBoard.BID;
        c.tier = 3;
        c.item = fullId;
        c.qty = 1;
        c.minGrade = -1;
        c.budget = c.winBid = 250_000L;
        c.winner = SOLO_ID;
        c.winnerName = "SoloBizE2e";
        c.state = ContractBoard.S_AWARDED;
        c.deliverBy = Bank.now(s) + 48_000L;
        c.issuer = DefenseContracts.issuer("valemont");
        board.contracts.add(c);
        board.setDirty();

        boolean ours = DefenseContracts.ours(c);
        if (crateBe != null && item != Items.AIR) {
            ItemStack built = DefenseOrigin.stamp(new ItemStack(item, 1), SOLO_ACC);
            crateBe.setItem(0, built);
            crateBe.setChanged();
        }

        Order defOrder = new Order();
        defOrder.id = -9812;
        defOrder.owner = SOLO_ID;
        defOrder.kind = Order.BID;
        defOrder.contractId = DEF_CONTRACT_ID;
        defOrder.item = fullId;
        defOrder.qty = 1;

        String err = crateBe == null ? "no crate" : AutoShip.book(s, defOrder, crateBe);
        boolean booked = err == null && Ship.inTransit(s, DEF_CONTRACT_ID);
        r.check("Phase B [Defense Shipping]: Ship.shippable accepts DefenseContracts.ours via AutoShip.book",
                ours && booked,
                "ours=" + ours + " err=" + err + " inTransit=" + Ship.inTransit(s, DEF_CONTRACT_ID));

        // Immediately clean up defense shipment & contract so it doesn't interfere with later steps
        ShipData.get(s).list.removeIf(sh -> sh.contractId == DEF_CONTRACT_ID);
        ShipData.get(s).setDirty();
        board.contracts.removeIf(x -> x.id == DEF_CONTRACT_ID);
        board.setDirty();
        if (crateBe != null) crateBe.clearContent();
    }

    private void testDataCenterHostingPayout() {
        lv.setBlock(soloDcConsole, DataCenter.CONSOLE.get().defaultBlockState(), Block.UPDATE_ALL);
        lv.setBlock(soloDcRack, DataCenter.RACK.get().defaultBlockState(), Block.UPDATE_ALL);
        lv.setBlock(soloDcCooler, DataCenter.COOLER.get().defaultBlockState(), Block.UPDATE_ALL);
        placedBlocks.add(soloDcConsole.immutable());
        placedBlocks.add(soloDcRack.immutable());
        placedBlocks.add(soloDcCooler.immutable());
        placedDc.add(soloDcConsole);
        placedDc.add(soloDcRack);
        placedDc.add(soloDcCooler);

        if (lv.getBlockEntity(soloDcConsole) instanceof DcBE con) {
            con.onLoad();
            con.insert(solo, new ItemStack(DataCenter.ITEMS.get("fiber_cable").get(), DcBE.CABLES_NEEDED));
        }
        if (lv.getBlockEntity(soloDcRack) instanceof DcBE rack) {
            rack.onLoad();
            for (int i = 0; i < DcBE.SERVERS; i++) {
                rack.insert(solo, new ItemStack(DataCenter.ITEMS.get("compute_server").get(), 1));
            }
            rack.insert(solo, new ItemStack(DataCenter.ITEMS.get("network_switch").get(), 1));
        }
        if (lv.getBlockEntity(soloDcCooler) instanceof DcBE col) {
            col.onLoad();
        }

        List<Hosting.Site> dcSites = Hosting.sites(s).getOrDefault(SOLO_ID, List.of());
        Hosting.Site dc = dcSites.isEmpty() ? null : dcSites.get(0);
        boolean dcLive = dc != null && dc.power && dc.cooled == DcBE.SERVERS && dc.net() > 0;

        // Run Hosting.run to verify real hosting payout lands in Solo's bank
        DcData dd = DcData.get(s);
        if (dcLive) {
            dd.due.merge(SOLO_ID, Math.max(10.0, dc.net() * 100.0 / 72_000.0), Double::sum);
        }
        long balBefore = Bank.balance(solo);
        Hosting.run(s, true);
        long balAfter = Bank.balance(solo);
        r.check("Phase B [Data Center]: live cooled Data Center earns & pays hosting income into bank",
                dcLive && balAfter > balBefore,
                "dcLive=" + dcLive + " before=" + balBefore + " after=" + balAfter
                        + (dc == null ? " site=null" : " comp=" + dc.compute + " coolers=" + dc.coolers + " cooled=" + dc.cooled
                        + " power=" + dc.power + " rating=" + dc.rating + " load=" + dc.load + " away=" + dc.away + " net=" + dc.net()));
    }

    private void pollSoloTurnkeyInstall(int ticks) {
        try {
            long remaining = InstallData.get(s).lines.values().stream()
                    .filter(l -> l.site == soloPharmaSite.id).count();
            if (remaining == 0 || ticks >= 400) {
                r.check("Phase B [Pharma Turnkey]: all med_works turnkey machines installed cleanly",
                        remaining == 0, "remaining=" + remaining + " ticks=" + ticks);

                // Verify CleanZone is NOT blocked on installed pharma_reactor (proves roof + turnkey gmp_air_unit!)
                ProductionMachineBlockEntity pharmaReactor = findMachineInBox(
                        soloPharmaSite.x0b, soloPharmaSite.z0b, soloPharmaSite.x1b, soloPharmaSite.z1b,
                        MachineType.PHARMA_REACTOR);
                boolean cleanOk = pharmaReactor != null && !CleanZone.blocked(pharmaReactor);
                r.check("Phase B [Pharma CleanZone]: installed pharma_reactor has roof + turnkey gmp_air_unit (CleanZone clear)",
                        cleanOk, pharmaReactor == null ? "no pharma_reactor found" : "blocked=" + CleanZone.blocked(pharmaReactor));

                hireSoloCrewsAndRunContract();
                return;
            }
            r.after(4, () -> pollSoloTurnkeyInstall(ticks + 4));
        } catch (Throwable ex) {
            r.check("Phase B turnkey poll ran without error", false, ex.toString());
            cleanup();
        }
    }

    private void hireSoloCrewsAndRunContract() {
        try {
            List<Places.Place> places = Places.list(solo);
            Places.Place chipPlace = places.stream()
                    .filter(q -> q.claims.contains(soloClaim) && q.plant == FabRole.Plant.CHIP)
                    .findFirst().orElse(null);
            Places.Place pharmaPlace = places.stream()
                    .filter(q -> q.claims.contains(soloClaim) && q.plant == FabRole.Plant.PHARMA)
                    .findFirst().orElse(null);
            Places.Place jetPlace = places.stream()
                    .filter(q -> q.claims.contains(soloClaim) && q.plant == FabRole.Plant.JET)
                    .findFirst().orElse(null);

            r.check("Phase B [Places]: Solo's multi-plant plot exposes Chip Fab, Pharma Plant & Jet Engine Plant cards",
                    chipPlace != null && pharmaPlace != null && jetPlace != null,
                    places.stream().map(q -> q.key + ":" + q.plant).toList());

            // Hire crews via REAL Places.press("floor:all")
            boolean chipHired = chipPlace != null && hireAllCrew(solo, chipPlace, FabRole.Plant.CHIP);
            boolean pharmaHired = pharmaPlace != null && hireAllCrew(solo, pharmaPlace, FabRole.Plant.PHARMA);
            boolean jetHired = jetPlace != null && hireAllCrew(solo, jetPlace, FabRole.Plant.JET);
            r.check("Phase B [Crew Hire]: Places.press(\"floor:all\") hired Chip, Pharma & Jet crews",
                    chipHired && pharmaHired && jetHired,
                    "chip=" + chipHired + " pharma=" + pharmaHired + " jet=" + jetHired);

            // Create real awarded Chip Fab contract (lead_frame x8) and test Manager Auto-Buy + ZERO infinite re-buying!
            ContractBoard board = ContractBoard.get(s);
            board.contracts.removeIf(x -> x.id == SOLO_CONTRACT_ID);
            ContractBoard.Contract c = new ContractBoard.Contract();
            c.id = SOLO_CONTRACT_ID;
            c.kind = ContractBoard.BID;
            c.item = "indcomplex:lead_frame";
            c.qty = 8;
            c.minGrade = -1;
            c.winBid = 15_000L;
            c.winner = SOLO_ID;
            c.winnerName = "SoloBizE2e";
            c.state = ContractBoard.S_AWARDED;
            c.deliverBy = Bank.now(s) + 48_000L;
            c.issuer = "Valemont";
            board.contracts.add(c);
            board.setDirty();
            ManageData.get(s).own.add(SOLO_CONTRACT_ID);
            ManageData.get(s).setDirty();

            OrderManager om = OrderManager.get(s);
            om.forgetStores();
            soloChipOrder = om.create(SOLO_ID, Order.BID, SOLO_CONTRACT_ID, "indcomplex:lead_frame", 8);
            r.check("Phase B [Order]: Solo awarded lead_frame contract order created cleanly", soloChipOrder != null);
            if (soloChipOrder == null) {
                startPhaseC();
                return;
            }
            soloBalBeforeContract = EconData.get(s).balance(SOLO_ID);

            r.after(50, () -> {
                try {
                    int comingBefore = Supplies.coming(s, SOLO_ID).getOrDefault(Items.COPPER_INGOT, 0);
                    long firstBought = Supplies.round(solo, SOLO_ACC);
                    int comingAfterFirst = Supplies.coming(s, SOLO_ID).getOrDefault(Items.COPPER_INGOT, 0);
                    long secondBought = Supplies.round(solo, SOLO_ACC);
                    int comingAfterSecond = Supplies.coming(s, SOLO_ID).getOrDefault(Items.COPPER_INGOT, 0);

                    r.check("Phase B [Manager Auto-Buy]: missing copper auto-bought & immediate second round buys $0 (no infinite re-buy)",
                            (comingBefore > 0 || firstBought > 0) && comingAfterFirst > 0 && secondBought == 0 && comingAfterSecond == comingAfterFirst,
                            "before=" + comingBefore + " first=$" + firstBought + " second=$" + secondBought
                                    + " coming1=" + comingAfterFirst + " coming2=" + comingAfterSecond);

                    s.tickRateManager().requestGameToSprint(300_000);
                    watchSoloProduction(0, false);
                } catch (Throwable ex) {
                    r.check("Phase B auto-buy check ran without error", false, ex.toString());
                    cleanup();
                }
            });
        } catch (Throwable ex) {
            r.check("Phase B crew/contract setup ran without error", false, ex.toString());
            cleanup();
        }
    }

    private void watchSoloProduction(int ticks, boolean sawShipping) {
        try {
            ContractBoard.Contract c = ContractBoard.get(s).find(SOLO_CONTRACT_ID);
            boolean shipping = sawShipping || Ship.inTransit(s, SOLO_CONTRACT_ID) || soloChipOrder.state == Order.State.SHIPPING;
            boolean done = c != null && c.state == ContractBoard.S_DONE && soloChipOrder.state.over();
            if (done) {
                s.tickRateManager().stopSprinting();
                long balAfter = EconData.get(s).balance(SOLO_ID);
                r.check("Phase B [Production -> Shipping -> Payout]: Solo contract produced, auto-shipped & paid into bank",
                        shipping && soloChipOrder.state == Order.State.DONE && balAfter > soloBalBeforeContract,
                        "ticks=" + ticks + " state=" + soloChipOrder.state + " balBefore=" + soloBalBeforeContract + " balAfter=" + balAfter);
                startPhaseC();
                return;
            }
            if (ticks >= 40_000) {
                s.tickRateManager().stopSprinting();
                r.check("Phase B [Production -> Shipping -> Payout]: Solo contract completed within timeout",
                        false,
                        "state=" + soloChipOrder.state + " note=" + soloChipOrder.note + " shipProblem=" + soloChipOrder.shipProblem);
                startPhaseC();
                return;
            }
            r.after(20, () -> watchSoloProduction(ticks + 20, shipping));
        } catch (Throwable ex) {
            s.tickRateManager().stopSprinting();
            r.check("Phase B production watch ran without error", false, ex.toString());
            cleanup();
        }
    }

    // ------------------------------------------------------------------ Phase C: 2-Player Co-op Company (Alice + Bob + StrangerEve)
    private void startPhaseC() {
        try {
            EconData ed = EconData.get(s);
            BizData bd = BizData.get(s);
            long day = Bank.day(s);

            // 1. Alice & Bob form a 60/40 company via BizOps.draft + BizOps.sign
            String bizName = "AllBiz Coop 6040";
            String draftErr = BizOps.draft(bd, ALICE_ID, bizName, 0x2288EE, false, List.of(
                    new BizOps.PartIn(ALICE_ID, "AliceCoopE2e", 60, 5_000_000L, 0L),
                    new BizOps.PartIn(BOB_ID, "BobCoopE2e", 40, 3_000_000L, 0L)
            ), day);
            String draftId = bd.drafts.values().stream()
                    .filter(d -> bizName.equals(d.name))
                    .map(d -> d.id).findFirst().orElse(null);

            String signAlice = draftId == null ? "no draft" : BizOps.sign(ed, bd, ALICE_ID, draftId, day);
            String signBob = draftId == null ? "no draft" : BizOps.sign(ed, bd, BOB_ID, draftId, day);
            coopBizId = BizOps.lastOpenedId;
            if (!coopBizId.isEmpty()) createdBizIds.add(coopBizId);
            BizData.Biz coopBiz = bd.biz.get(coopBizId);

            r.check("Phase C [Co-op Formation]: Alice & Bob formed 60/40 company via BizOps.draft + BizOps.sign",
                    draftErr == null && signAlice == null && signBob == null && coopBiz != null
                            && coopBiz.balance == 8_000_000L
                            && Integer.valueOf(60).equals(coopBiz.share.get(ALICE_ID))
                            && Integer.valueOf(40).equals(coopBiz.share.get(BOB_ID))
                            && coopBiz.role(ALICE_ID) == BizData.OWNER
                            && coopBiz.role(BOB_ID) == BizData.PARTNER,
                    "draft=" + draftErr + " sA=" + signAlice + " sB=" + signBob + " biz=" + coopBizId);

            if (coopBiz == null) { cleanup(); return; }

            // 2. Alice buys land & moves it to the company
            int[] coopLoc = findBuyableSpot(alice, LandSize.S, soloClaim.x0 + 420, soloClaim.z0);
            if (!r.check("Phase C: found free LandSize.S parcel for Alice", coopLoc != null)) {
                cleanup();
                return;
            }
            coopClaim = buyLandAndRecord(alice, LandSize.S, coopLoc[0], coopLoc[1]);
            String moveErr = coopClaim == null ? "no claim" : Assign.land(s, ALICE_ID, List.of(coopClaim), "b:" + coopBizId);
            r.check("Phase C [Land -> Company]: Alice bought parcel & moved it to company",
                    coopClaim != null && moveErr == null && coopBizId.equals(coopClaim.biz),
                    moveErr);
            if (coopClaim == null) { cleanup(); return; }
            forceClaim(coopClaim);

            // 3. Bob (partner!) sees the plot in Places.list(bob), StrangerEve does NOT
            Places.Place bobPlot = Places.list(bob).stream()
                    .filter(q -> q.claims.contains(coopClaim)).findFirst().orElse(null);
            boolean eveBlockedPlaces = Places.list(eve).stream().noneMatch(q -> q.claims.contains(coopClaim));
            r.check("Phase C [Visibility]: Bob (partner) sees company plot in Places.list & StrangerEve does not",
                    bobPlot != null && ("b:" + coopBizId).equals(bobPlot.account) && eveBlockedPlaces,
                    "bobPlot=" + (bobPlot == null ? "null" : bobPlot.account) + " eveBlocked=" + eveBlockedPlaces);

            // 4. TownPower visibility for Bob (partner) vs StrangerEve blocked
            String claimKey = TownPower.key(coopClaim);
            boolean bobSeesPower = snapshotHasKey(TownPower.snapshot(bob), claimKey);
            boolean eveBlockedPower = !snapshotHasKey(TownPower.snapshot(eve), claimKey);
            r.check("Phase C [TownPower]: Bob (partner) sees company plot in TownPower.snapshot & StrangerEve is blocked",
                    bobSeesPower && eveBlockedPower,
                    "bobSees=" + bobSeesPower + " eveBlocked=" + eveBlockedPower);

            // 5. Stamp workshop on company plot + Alice places turnkey chest; Bob installs turnkey machines charged to company bank
            Catalogue.Piece wsPiece = Catalogue.piece("workshop");
            coopWorkshopSite = stampFinishedBuilding(ALICE_ID, wsPiece, 0, coopClaim.x0 + 24, coopClaim.z0 + 24, FLOOR_Y);
            if (!r.check("Phase C: workshop stamped on company parcel", coopWorkshopSite != null)) {
                cleanup();
                return;
            }

            // Build open floor pad on east side of company parcel for Alice's chest, Plate Mill & Shipping Crate
            BlockPos coopPad = new BlockPos(coopClaim.x0 + 54, FLOOR_Y, coopClaim.z0 + 16);
            for (int dx = -2; dx <= 24; dx++) {
                for (int dz = -2; dz <= 24; dz++) {
                    setTestBlock(coopPad.offset(dx, 0, dz), Blocks.STONE_BRICKS.defaultBlockState());
                    for (int dy = 1; dy <= 6; dy++) setTestBlock(coopPad.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
            aliceChest = coopPad.offset(4, 1, 8);
            coopPlateMill = coopPad.offset(10, 1, 4);
            coopCrate = coopPad.offset(10, 1, 12);
            placeChest(aliceChest, ALICE_ID);
            placeMachine(coopPlateMill, MachineType.PLATE_MILL, ALICE_ID);
            placeCrate(coopCrate, ALICE_ID);

            // Sites.mayUse: Bob (partner) MAY use Alice's chest on company land; StrangerEve is BLOCKED!
            boolean bobMayUseChest = Sites.mayUse(lv, BOB_ID, aliceChest);
            boolean eveBlockedChest = !Sites.mayUse(lv, EVE_ID, aliceChest);
            r.check("Phase C [Sites.mayUse]: Bob (partner) may use Alice's turnkey chest & StrangerEve is blocked",
                    bobMayUseChest && eveBlockedChest,
                    "bob=" + bobMayUseChest + " eveBlocked=" + eveBlockedChest);

            // Bob switches Pay As -> company and installs turnkey machines charged to company bank (NOT Bob's personal bank!)
            bd.memberOf.put(BOB_ID, coopBizId);
            bd.payAs.put(BOB_ID, coopBizId);
            bd.setDirty();
            Install.Target bobTarget = Install.targets(bob).stream()
                    .filter(t -> t.site() == coopWorkshopSite.id).findFirst().orElse(null);
            long bobPersonalBefore = ed.balance(BOB_ID);
            long coopBankBefore = coopBiz.balance;
            String bobInstallErr = bobTarget == null ? "no target" : Install.buyPackage(bob, bobTarget, "machining", false);
            long bobPersonalAfter = ed.balance(BOB_ID);
            long coopBankAfter = coopBiz.balance;

            // StrangerEve trying to buy/install on company building MUST be blocked
            String eveInstallErr = bobTarget == null ? "blocked" : Install.buyPackage(eve, bobTarget, "machining", false);
            boolean eveBlockedInstall = !eveInstallErr.isEmpty();

            r.check("Phase C [Co-op Turnkey]: Bob installed turnkey package charged to company bank (personal untouched) & StrangerEve blocked",
                    bobTarget != null && bobInstallErr.isEmpty()
                            && coopBankAfter < coopBankBefore
                            && bobPersonalAfter == bobPersonalBefore
                            && eveBlockedInstall,
                    "err=" + bobInstallErr + " coopDelta=" + (coopBankBefore - coopBankAfter)
                            + " bobDelta=" + (bobPersonalBefore - bobPersonalAfter) + " eveErr=" + eveInstallErr);

            // Wait for Bob's turnkey workshop install lines to finish
            pollCoopTurnkeyInstall(0, coopBiz);
        } catch (Throwable ex) {
            r.check("Phase C setup ran without error", false, ex.toString());
            cleanup();
        }
    }

    private void pollCoopTurnkeyInstall(int ticks, BizData.Biz coopBiz) {
        try {
            long remaining = InstallData.get(s).lines.values().stream()
                    .filter(l -> l.site == coopWorkshopSite.id).count();
            if (remaining == 0 || ticks >= 400) {
                r.check("Phase C [Co-op Turnkey]: all workshop turnkey machines installed cleanly",
                        remaining == 0, "remaining=" + remaining + " ticks=" + ticks);

                runBobCoopOrderAndSoloClose(coopBiz);
                return;
            }
            r.after(4, () -> pollCoopTurnkeyInstall(ticks + 4, coopBiz));
        } catch (Throwable ex) {
            r.check("Phase C turnkey poll ran without error", false, ex.toString());
            cleanup();
        }
    }

    private void runBobCoopOrderAndSoloClose(BizData.Biz coopBiz) {
        try {
            // Bob hires Plate Mill crew on the company plot charged to company bank
            Places.Place bobMillPlace = Places.list(bob).stream()
                    .filter(q -> q.claims.contains(coopClaim) && (q.plant == null || q.plant == FabRole.Plant.MILL))
                    .findFirst().orElse(null);
            long coopBeforeHire = coopBiz.balance;
            long bobPersonalBeforeHire = EconData.get(s).balance(BOB_ID);
            boolean bobHiredCrew = bobMillPlace != null && hireAllCrew(bob, bobMillPlace, FabRole.Plant.MILL);
            r.check("Phase C [Co-op Crew]: Bob hired Plate Mill crew on company plot charged to company bank",
                    bobHiredCrew && coopBiz.balance < coopBeforeHire && EconData.get(s).balance(BOB_ID) == bobPersonalBeforeHire,
                    "hired=" + bobHiredCrew + " coopSpent=" + (coopBeforeHire - coopBiz.balance)
                            + " bobPersonalSpent=" + (bobPersonalBeforeHire - EconData.get(s).balance(BOB_ID)));

            // Check OrderManager.hasHands(bob) and stock Alice's chest with steel ingots for Bob's order
            OrderManager om = OrderManager.get(s);
            om.forgetStores();
            boolean bobHasHands = om.hasHands(BOB_ID);
            r.check("Phase C [Co-op Hands]: OrderManager.hasHands(bob) is true", bobHasHands);

            // Stock Alice's chest with Steel Ingots so Bob's manual company order runs using Alice's chest!
            Item steelIngot = Prices.item("indcomplex:steel_ingot");
            if (lv.getBlockEntity(aliceChest) instanceof Container c && steelIngot != Items.AIR) {
                c.setItem(0, new ItemStack(steelIngot, 16));
                c.setChanged();
            }

            bobOrder = om.create(BOB_ID, Order.MANUAL, -1, "indcomplex:steel_plate", 4);
            r.check("Phase C [Co-op Order]: Bob created steel_plate order using company facility & Alice's chest", bobOrder != null);

            // Also verify closing a solo company cleanly returns land to personal ownership (c.biz.isEmpty())!
            verifySoloCompanyCloseReturnsLand();

            if (bobOrder == null) {
                cleanup();
                return;
            }
            s.tickRateManager().requestGameToSprint(200_000);
            watchBobCoopOrder(0);
        } catch (Throwable ex) {
            r.check("Phase C co-op order setup ran without error", false, ex.toString());
            cleanup();
        }
    }

    private void watchBobCoopOrder(int ticks) {
        try {
            if (bobOrder.state == Order.State.DONE) {
                s.tickRateManager().stopSprinting();
                int inCrate = 0;
                Item plate = Prices.item("indcomplex:steel_plate");
                if (lv.getBlockEntity(coopCrate) instanceof Container c && plate != Items.AIR) {
                    for (int i = 0; i < c.getContainerSize(); i++) {
                        if (c.getItem(i).is(plate)) inCrate += c.getItem(i).getCount();
                    }
                }
                r.check("Phase C [Co-op Order Complete]: Bob's crew used Alice's chest and delivered steel_plate into crate",
                        inCrate >= 4, "ticks=" + ticks + " inCrate=" + inCrate + " note=" + bobOrder.note);
                cleanup();
                return;
            }
            if (ticks >= 24_000) {
                s.tickRateManager().stopSprinting();
                r.check("Phase C [Co-op Order Complete]: Bob's order completed within timeout",
                        false, "state=" + bobOrder.state + " note=" + bobOrder.note);
                cleanup();
                return;
            }
            r.after(20, () -> watchBobCoopOrder(ticks + 20));
        } catch (Throwable ex) {
            s.tickRateManager().stopSprinting();
            r.check("Phase C co-op order watch ran without error", false, ex.toString());
            cleanup();
        }
    }

    private void verifySoloCompanyCloseReturnsLand() {
        EconData ed = EconData.get(s);
        BizData bd = BizData.get(s);
        long day = Bank.day(s);

        String createErr = BizOps.create(ed, bd, ALICE_ID, "AliceCoopE2e", "Alice Solo Close LLC", 0x44AA44, day);
        soloCloseBizId = BizOps.lastOpenedId;
        if (!soloCloseBizId.isEmpty()) createdBizIds.add(soloCloseBizId);

        PropertyData pd = PropertyData.get(lv);
        soloCloseClaim = new Claim(Claim.Kind.DEED, -9813);
        soloCloseClaim.x0 = coopClaim.x0 + 360;
        soloCloseClaim.z0 = coopClaim.z0;
        soloCloseClaim.x1 = soloCloseClaim.x0 + 31;
        soloCloseClaim.z1 = soloCloseClaim.z0 + 31;
        soloCloseClaim.owner = ALICE_ID;
        soloCloseClaim.ownerName = "AliceCoopE2e";
        pd.deeds.add(soloCloseClaim);
        pd.setDirty();
        createdClaims.add(soloCloseClaim);

        String moveErr = Assign.land(s, ALICE_ID, List.of(soloCloseClaim), "b:" + soloCloseBizId);
        BizOps.select(bd, ALICE_ID, soloCloseBizId);
        String closeErr = BizOps.close(ed, bd, ALICE_ID, day);

        r.check("Phase C [Solo Company Close]: closing solo company cleanly returns land to personal ownership (c.biz.isEmpty())",
                createErr == null && moveErr == null && closeErr == null
                        && soloCloseClaim.biz.isEmpty()
                        && soloCloseClaim.heirs.isEmpty()
                        && ALICE_ID.equals(soloCloseClaim.owner),
                "create=" + createErr + " move=" + moveErr + " close=" + closeErr
                        + " biz='" + soloCloseClaim.biz + "' heirs=" + soloCloseClaim.heirs.size());
    }

    // ------------------------------------------------------------------ Helpers
    private void fund(UUID id, long targetBal) {
        EconData econ = EconData.get(s);
        long delta = targetBal - econ.balance(id);
        if (delta != 0) econ.add(id, delta, "all_businesses_e2e", Bank.day(s));
    }

    private int[] findBuyableSpot(ServerPlayer p, LandSize size, int startX, int startZ) {
        int[][] candidates = {
                {startX, startZ}, {startX + 256, startZ}, {startX, startZ + 256},
                {startX - 256, startZ}, {startX + 512, startZ + 256}, {startX + 768, startZ - 256}
        };
        for (int[] cand : candidates) {
            if (Land.quote(p, size, cand[0], cand[1]).ok()) return cand;
        }
        Land.Found found = Land.findFree(p, size, new BlockPos(startX, 64, startZ));
        if (!found.spots().isEmpty()) {
            Area a = found.spots().get(0);
            return new int[]{a.cx(), a.cz()};
        }
        return null;
    }

    private Claim buyLandAndRecord(ServerPlayer p, LandSize size, int x, int z) {
        PropertyData pd = PropertyData.get(lv);
        int before = pd.deeds.size();
        Outcome out = Land.buy(p, size, x, z);
        if (!out.ok() || pd.deeds.size() <= before) return null;
        Claim c = pd.deeds.get(pd.deeds.size() - 1);
        createdClaims.add(c);
        return c;
    }

    private void forceClaim(Claim c) {
        for (int cx = (c.x0 - 16) >> 4; cx <= (c.x1 + 16) >> 4; cx++) {
            for (int cz = (c.z0 - 16) >> 4; cz <= (c.z1 + 16) >> 4; cz++) {
                long k = ChunkPos.asLong(cx, cz);
                if (forcedChunks.add(k)) {
                    lv.getChunk(cx, cz);
                    lv.setChunkForced(cx, cz, true);
                }
            }
        }
    }

    private ConstructData.Site stampFinishedBuilding(UUID owner, Catalogue.Piece piece, int style, int cx, int cz, int floorY) {
        if (piece == null) return null;
        Plans.Plan plan = Plans.piece(lv, piece, 0, style, 0, cx, cz, floorY);
        if (plan == null) return null;
        for (int x = plan.x0; x <= plan.x1; x++) {
            for (int z = plan.z0; z <= plan.z1; z++) {
                BlockPos f = new BlockPos(x, floorY, z);
                setTestBlock(f, Blocks.STONE.defaultBlockState());
                for (int y = floorY + 1; y <= floorY + 24; y++) {
                    BlockPos a = new BlockPos(x, y, z);
                    if (!lv.getBlockState(a).isAir()) setTestBlock(a, Blocks.AIR.defaultBlockState());
                }
            }
        }
        for (var e : plan.blocks.entrySet()) {
            if (!e.getValue().isAir()) setTestBlock(e.getKey(), e.getValue());
        }
        ConstructData cd = ConstructData.get(lv);
        ConstructData.Site site = new ConstructData.Site();
        site.id = cd.nextId++;
        site.owner = owner;
        site.what = piece.id();
        site.style = style;
        site.rot = 0;
        site.cx = cx;
        site.cz = cz;
        site.floorY = floorY;
        site.done = true;
        site.x0b = plan.x0;
        site.z0b = plan.z0;
        site.x1b = plan.x1;
        site.z1b = plan.z1;
        cd.sites.put(site.id, site);
        cd.setDirty();
        createdSites.add(site);
        return site;
    }

    private void setTestBlock(BlockPos pos, BlockState state) {
        BlockPos imm = pos.immutable();
        lv.setBlock(imm, state, FLAGS);
        placedBlocks.add(imm);
    }

    private void placeMachine(BlockPos at, MachineType t, UUID owner) {
        DevCommands.place(lv, at, Direction.SOUTH, t);
        if (lv.getBlockEntity(at) instanceof ProductionMachineBlockEntity pm) ShopRegistry.touchNow(pm);
        ShopRegistry.Rec rec = ShopRegistry.get(s).recs.get(lv.dimension().location() + "|" + at.asLong());
        if (rec != null) {
            rec.owner = owner;
            ShopRegistry.get(s).setDirty();
        }
        placedMachines.add(at.immutable());
    }

    private void placeChest(BlockPos at, UUID owner) {
        lv.setBlock(at, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        Sites.put(lv, at, owner);
        placedContainers.add(at.immutable());
        placedBlocks.add(at.immutable());
    }

    private void placeCrate(BlockPos at, UUID owner) {
        lv.setBlock(at, Ship.CRATE.get().defaultBlockState(), Block.UPDATE_ALL);
        if (lv.getBlockEntity(at) instanceof ShipCrateBE sc) {
            sc.owner = owner;
            sc.setChanged();
        }
        placedContainers.add(at.immutable());
        placedBlocks.add(at.immutable());
    }

    private ProductionMachineBlockEntity findMachineInBox(int x0, int z0, int x1, int z1, MachineType wanted) {
        for (ShopRegistry.Rec rec : ShopRegistry.get(s).recs.values()) {
            if (!"minecraft:overworld".equals(rec.dim)) continue;
            BlockPos pos = rec.pos;
            if (pos.getX() < x0 - 4 || pos.getX() > x1 + 4 || pos.getZ() < z0 - 4 || pos.getZ() > z1 + 4) continue;
            if (lv.getBlockEntity(pos) instanceof ProductionMachineBlockEntity pm && pm.machineType() == wanted) return pm;
        }
        return null;
    }

    private boolean hireAllCrew(ServerPlayer p, Places.Place place, FabRole.Plant plant) {
        long shown = plant.roles().stream().mapToLong(role -> role.wage).sum();
        CompoundTag args = new CompoundTag();
        args.putString("plant", plant.name());
        args.putLong("shown", shown);
        Outcome out = Places.press(p, place, "floor:all", args);
        return out.ok() && Floor.team(p, place, plant).size() == plant.roles().size();
    }

    private void hireManager(ServerPlayer p, String account, long budget) {
        ManageData md = ManageData.get(s);
        ManageData.Account ma = md.accounts.computeIfAbsent(account, k -> new ManageData.Account());
        ma.auto = true;
        ma.staff.clear();
        ManageData.Hire mgr = new ManageData.Hire();
        mgr.id = md.nextId++;
        mgr.role = StaffRole.MANAGER.name();
        mgr.name = "AllBiz Mgr";
        mgr.lastDay = Bank.day(s);
        ma.staff.add(mgr);
        md.setDirty();

        CompoundTag bud = new CompoundTag();
        bud.putLong("value", budget);
        Supplies.press(p, account, "sup_budget", bud);
        CompoundTag keep = new CompoundTag();
        keep.putLong("value", 0L);
        Supplies.press(p, account, "sup_keep", keep);
    }

    private static boolean snapshotHasKey(CompoundTag snap, String key) {
        ListTag props = snap.getList("props", Tag.TAG_COMPOUND);
        for (int i = 0; i < props.size(); i++) {
            if (key.equals(props.getCompound(i).getString("key"))) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ Full Cleanup
    private void cleanup() {
        try {
            s.tickRateManager().stopSprinting();
            net.indcomplex.manage.line.OrderLine.noJobsFor = null;
            if (prevNationAt != null) Hooks.nationAt = prevNationAt;

            // Cancel all test orders
            OrderManager om = OrderManager.get(s);
            for (UUID u : new UUID[]{SOLO_ID, ALICE_ID, BOB_ID, EVE_ID}) {
                for (Order o : new ArrayList<>(om.orders(u))) om.cancel(o.id);
            }

            // Clean ContractBoard, ShipData, Supplies, ManageData
            ContractBoard board = ContractBoard.get(s);
            board.contracts.removeIf(x -> x.id == SOLO_CONTRACT_ID || x.id == DEF_CONTRACT_ID);
            board.setDirty();

            ShipData.get(s).list.removeIf(sh -> SOLO_ID.equals(sh.owner) || ALICE_ID.equals(sh.owner) || BOB_ID.equals(sh.owner));
            ShipData.get(s).setDirty();

            Supplies.forget(s, SOLO_ID, SOLO_ACC);
            if (!coopBizId.isEmpty()) Supplies.forget(s, BOB_ID, "b:" + coopBizId);

            ManageData md = ManageData.get(s);
            md.accounts.remove(SOLO_ACC);
            if (!coopBizId.isEmpty()) md.accounts.remove("b:" + coopBizId);
            md.own.remove(SOLO_CONTRACT_ID);
            md.setDirty();

            // Discard all test hired NPCs
            Set<UUID> testOwners = Set.of(SOLO_ID, ALICE_ID, BOB_ID, EVE_ID);
            for (IndustrialNpc n : new ArrayList<>(net.indcomplex.orders.Triggers.hired(s))) {
                if (testOwners.contains(n.owner())) {
                    FabCrew.forget(n);
                    n.discard();
                }
            }

            // Clean InstallData lines for our test players/sites
            InstallData idata = InstallData.get(s);
            Set<Integer> siteIds = new HashSet<>();
            for (ConstructData.Site cs : createdSites) siteIds.add(cs.id);
            idata.lines.values().removeIf(l -> siteIds.contains(l.site)
                    || (l.account != null && testOwners.contains(l.account.player())));
            idata.setDirty();

            // Clean Data Center nodes & due
            DcData dd = DcData.get(s);
            for (BlockPos p : placedDc) {
                if (lv.getBlockEntity(p) instanceof DcBE be) {
                    for (int i = 0; i < be.getContainerSize(); i++) be.setItem(i, ItemStack.EMPTY);
                }
                lv.setBlock(p, Blocks.AIR.defaultBlockState(), GONE);
                dd.remove(lv, p);
            }
            dd.due.remove(SOLO_ID);
            dd.setDirty();

            // Clean containers & Sites records
            for (BlockPos p : placedContainers) {
                if (lv.getBlockEntity(p) instanceof Container c) c.clearContent();
                Sites.put(lv, p, null);
                lv.setBlock(p, Blocks.AIR.defaultBlockState(), GONE);
            }

            // Clean ShopRegistry for machines on our claims
            ShopRegistry reg = ShopRegistry.get(s);
            for (BlockPos p : placedMachines) {
                if (lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity pm) {
                    for (int i = 0; i < pm.inv.getSlots(); i++) pm.inv.setStackInSlot(i, ItemStack.EMPTY);
                }
                reg.recs.remove(lv.dimension().location() + "|" + p.asLong());
            }
            reg.recs.values().removeIf(rec -> testOwners.contains(rec.owner));
            reg.crews.values().removeIf(tag -> tag.hasUUID("own") && testOwners.contains(tag.getUUID("own")));
            reg.setDirty();

            // Clear all blocks & dropped items inside created claims above FLOOR_Y - 1
            for (Claim c : createdClaims) {
                if (c.x1 - c.x0 <= 128 && c.z1 - c.z0 <= 128) {
                    for (int x = c.x0; x <= c.x1; x++) {
                        for (int z = c.z0; z <= c.z1; z++) {
                            for (int y = FLOOR_Y; y <= FLOOR_Y + 30; y++) {
                                BlockPos q = new BlockPos(x, y, z);
                                if (!lv.getBlockState(q).isAir()) {
                                    if (lv.getBlockEntity(q) instanceof Container cont) cont.clearContent();
                                    lv.setBlock(q, Blocks.AIR.defaultBlockState(), GONE);
                                }
                            }
                        }
                    }
                    for (ItemEntity ie : lv.getEntitiesOfClass(ItemEntity.class,
                            new AABB(c.x0, FLOOR_Y - 4, c.z0, c.x1 + 1, FLOOR_Y + 40, c.z1 + 1))) {
                        ie.discard();
                    }
                }
            }
            for (BlockPos p : placedBlocks) {
                if (!lv.getBlockState(p).isAir()) lv.setBlock(p, Blocks.AIR.defaultBlockState(), GONE);
            }

            // Clean ConstructData sites
            ConstructData cd = ConstructData.get(lv);
            for (ConstructData.Site cs : createdSites) cd.sites.remove(cs.id);
            cd.setDirty();

            // Clean Claims & LandData
            PropertyData pd = PropertyData.get(lv);
            for (Claim c : createdClaims) {
                Land.sold(lv, c);
                pd.deeds.remove(c);
            }
            pd.setDirty();

            // Clean BizData
            BizData bd = BizData.get(s);
            for (String bid : createdBizIds) bd.biz.remove(bid);
            bd.drafts.values().removeIf(d -> testOwners.contains(d.proposer));
            for (UUID u : testOwners) {
                bd.memberOf.remove(u);
                bd.payAs.remove(u);
                bd.invites.remove(u);
                bd.owed.remove(u);
            }
            bd.setDirty();

            // Clean LicData
            LicData lic = LicData.get(s);
            for (UUID u : testOwners) lic.owned.remove(u);
            lic.holders.values().removeIf(testOwners::contains);
            lic.setDirty();

            Chips.powerForCheck(prevPower);
            net.indcomplex.aero.AeroGate.bypass = prevAero;
        } finally {
            for (long k : forcedChunks) {
                lv.setChunkForced(ChunkPos.getX(k), ChunkPos.getZ(k), false);
            }
            forcedChunks.clear();
            r.done();
        }
    }
}
