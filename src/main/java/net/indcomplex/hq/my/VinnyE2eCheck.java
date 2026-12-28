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
import net.indcomplex.chips.Chips;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.manage.ManageData;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Sites;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.World;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.nio.charset.StandardCharsets;
import java.util.*;

public final class VinnyE2eCheck {
    private static final UUID ID = UUID.nameUUIDFromBytes("indc-vinny-e2e-check".getBytes(StandardCharsets.UTF_8));
    private static final String ACC = "p:" + ID;
    private static final int CONTRACT_ID = 2_000_000_777;

    private final Checks.Report r;
    private final MinecraftServer s;
    private final ServerLevel lv;
    private final ServerPlayer p;
    private final BlockPos base;
    private final Claim claim = new Claim(Claim.Kind.DEED, -977);
    private final List<BlockPos> placed = new ArrayList<>();
    private final List<IndustrialNpc> npcs = new ArrayList<>();
    private BlockPos litho, jetStand, brake, laser, chest1, chest2, crate;
    private boolean prevPower, prevAero;
    private long balBeforeContract;
    private Order activeOrder;

    private VinnyE2eCheck(Checks.Report r) {
        this.r = r;
        this.s = r.server;
        this.lv = s.overworld();
        BlockPos sp = lv.getSharedSpawnPos();
        this.base = new BlockPos((sp.getX() >> 4 << 4) + 2400, 120, (sp.getZ() >> 4 << 4) - 2400);
        this.p = FakePlayerFactory.get(lv, new GameProfile(ID, "VinnyE2e"));
    }

    public static void init() {
        AllBusinessesE2eCheck.init();
    }

    public static void run(Checks.Report r) {
        VinnyE2eCheck k = new VinnyE2eCheck(r);
        try {
            k.staticChecks();
            k.setupWorld();
            r.after(100, k::verifyDualPlotAndStartContract);
        } catch (RuntimeException ex) {
            k.cleanup();
            throw ex;
        }
    }

    private void staticChecks() {
        Set<String> chipChain = FabCrew.chain(FabRole.Plant.CHIP);
        r.check("vinny_e2e: FabCrew.chain(CHIP) covers crypto_chip, rad_processor_chip, processor_chip, signal_chip & support jobs",
                chipChain.contains("crypto_chip") && chipChain.contains("rad_processor_chip")
                        && chipChain.contains("processor_chip") && chipChain.contains("signal_chip")
                        && chipChain.contains("quartz_crucible") && chipChain.contains("sputter_target")
                        && chipChain.contains("lead_frame") && chipChain.contains("package_substrate"),
                "size=" + chipChain.size());

        Job fadec = Jobs.get("fadec_controller");
        r.check("vinny_e2e: fadec_controller runnable on ASSEMBLY_BAY (tier 1)",
                fadec != null && MachineType.ASSEMBLY_BAY.canRun(fadec),
                fadec == null ? "null" : "tier=" + fadec.minTier());

        List<Spot> spots = Spots.of("estate_jet_a", 0);
        Set<String> needed = new HashSet<>();
        for (Spot sp : spots) if (sp.needed()) needed.add(sp.item());
        r.check("vinny_e2e: estate_jet_a needed spots include big_bore_lathe, cylindrical_grinder, forging_press, metal_3d_printer, robotic_assembly_line, press_brake, aerostructure_hall, composite_layup_cell, autoclave",
                needed.contains("indcomplex:big_bore_lathe") && needed.contains("indcomplex:cylindrical_grinder")
                        && needed.contains("indcomplex:forging_press") && needed.contains("indcomplex:metal_3d_printer")
                        && needed.contains("indcomplex:robotic_assembly_line") && needed.contains("indcomplex:press_brake")
                        && needed.contains("indcomplex:aerostructure_hall") && needed.contains("indcomplex:composite_layup_cell")
                        && needed.contains("indcomplex:autoclave"),
                needed);
    }

    private void setupWorld() {
        prevPower = Chips.powerForCheck(true);
        prevAero = net.indcomplex.aero.AeroGate.bypass;
        net.indcomplex.aero.AeroGate.bypass = true;
        forceChunks(true);

        claim.x0 = base.getX() - 4; claim.z0 = base.getZ() - 4;
        claim.x1 = base.getX() + 44; claim.z1 = base.getZ() + 34;
        claim.owner = ID; claim.ownerName = "VinnyE2e";
        PropertyData.get(lv).deeds.add(0, claim);

        for (int x = -4; x <= 44; x++) for (int z = -4; z <= 34; z++) {
            BlockPos f = base.offset(x, -1, z);
            lv.setBlock(f, Blocks.STONE_BRICKS.defaultBlockState(), 2 | 16);
            for (int y = 0; y <= 6; y++) lv.setBlock(base.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        }

        // Place Chip Fab + Jet Engine Plant machines on the SAME deed plot
        litho = base.offset(2, 0, 2);
        brake = base.offset(14, 0, 2);
        laser = base.offset(22, 0, 2);
        jetStand = base.offset(30, 0, 14);
        placeMachine(litho, MachineType.LITHOGRAPHY_CELL);
        placeMachine(brake, MachineType.PRESS_BRAKE);
        placeMachine(laser, MachineType.LASER_CUTTER);
        placeMachine(jetStand, MachineType.JET_ENGINE_ASSEMBLY_STAND);

        // Place storage double chest + Shipping Crate
        chest1 = base.offset(16, 0, 10);
        chest2 = chest1.east();
        crate = base.offset(16, 0, 14);
        lv.setBlock(chest1, Blocks.CHEST.defaultBlockState(), 3);
        lv.setBlock(chest2, Blocks.CHEST.defaultBlockState(), 3);
        Sites.put(lv, chest1, ID);
        Sites.put(lv, chest2, ID);
        placed.add(chest1); placed.add(chest2);

        lv.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (lv.getBlockEntity(crate) instanceof ShipCrateBE sc) sc.owner = ID;
        placed.add(crate);

        // Hire Chip Fab (TEST + LITHO + HANDLER) AND Jet Engine Plant (JET_ENGINE) crews on the shared plot
        int[] siteBox = new int[]{claim.x0, claim.z0, claim.x1, claim.z1};
        spawnCrew("fab_test", base.offset(15, 0, 7), siteBox);
        spawnCrew("fab_litho", base.offset(4, 0, 7), siteBox);
        spawnCrew("fab_handler", base.offset(16, 0, 12), siteBox);
        spawnCrew("jet_engine", base.offset(30, 0, 11), siteBox);

        // Hire an Auto Manager with $50k/day supplies budget on personal account
        ManageData md = ManageData.get(s);
        ManageData.Account ma = md.accounts.computeIfAbsent(ACC, k -> new ManageData.Account());
        ma.auto = true;
        ma.staff.clear();
        ManageData.Hire mgr = new ManageData.Hire();
        mgr.id = md.nextId++;
        mgr.role = StaffRole.MANAGER.name();
        mgr.name = "Test Mgr";
        mgr.lastDay = Bank.day(s);
        ma.staff.add(mgr);
        md.setDirty();

        CompoundTag bud = new CompoundTag();
        bud.putLong("value", 50_000L);
        Supplies.press(p, ACC, "sup_budget", bud);
        CompoundTag keep = new CompoundTag();
        keep.putLong("value", 0L);
        Supplies.press(p, ACC, "sup_keep", keep);

        EconData econ = EconData.get(s);
        econ.add(ID, 50_000 - econ.balance(ID), "vinny_e2e", 0);
        net.indcomplex.manage.line.OrderLine.noJobsFor = ID;
        p.teleportTo(base.getX() + 16.5, base.getY(), base.getZ() + 12.5);
    }

    private void placeMachine(BlockPos at, MachineType t) {
        DevCommands.place(lv, at, Direction.SOUTH, t);
        if (lv.getBlockEntity(at) instanceof ProductionMachineBlockEntity pm) ShopRegistry.touch(pm);
        ShopRegistry.Rec rec = ShopRegistry.get(s).recs.get(lv.dimension().location() + "|" + at.asLong());
        if (rec != null) { rec.owner = ID; ShopRegistry.get(s).setDirty(); }
        placed.add(at);
    }

    private IndustrialNpc spawnCrew(String role, BlockPos at, int[] box) {
        IndustrialNpc n = World.NPC.get().create(lv);
        n.setup("machinist_union", role, "steelworker", "E2E " + role, at);
        n.hireWorker(ID, Bank.day(s), at);
        n.getPersistentData().putIntArray("FabSite", box);
        n.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        lv.addFreshEntity(n);
        npcs.add(n);
        return n;
    }

    private void verifyDualPlotAndStartContract() {
        try {
            // 1. Verify TEST holds BOTH PRESS_BRAKE and LASER_CUTTER simultaneously (FabCrew.java:190 fix!)
            IndustrialNpc testNpc = npcs.stream().filter(n -> "fab_test".equals(n.role())).findFirst().orElse(null);
            r.check("vinny_e2e: fab_test holds BOTH press_brake and laser_cutter on dual Chip+Jet plot",
                    testNpc != null && testNpc.fab.containsKey(brake) && testNpc.fab.containsKey(laser),
                    testNpc == null ? "null" : testNpc.fab.keySet());

            // 2. Verify Share.widen with Chip+Jet crews still includes lead_frame & package_substrate
            Set<String> brakeOnly = testNpc != null && testNpc.fab.get(brake) != null ? testNpc.fab.get(brake).only() : Set.of();
            r.check("vinny_e2e: Share.widen with Chip+Jet crews preserves lead_frame & package_substrate",
                    brakeOnly != null && brakeOnly.contains("lead_frame") && brakeOnly.contains("package_substrate"),
                    brakeOnly == null ? "null" : "size=" + brakeOnly.size());

            // 3. Verify Places splits shared plot into separate Chip Fab and Jet Engine Plant cards & independent pause!
            List<Places.Place> list = Places.list(p);
            Places.Place chipPlace = list.stream().filter(q -> q.plant == FabRole.Plant.CHIP && q.claim == claim).findFirst().orElse(null);
            Places.Place jetPlace = list.stream().filter(q -> q.plant == FabRole.Plant.JET && q.claim == claim).findFirst().orElse(null);
            r.check("vinny_e2e: shared plot splits into separate Chip Fab and Jet Engine Plant cards",
                    chipPlace != null && jetPlace != null,
                    list.stream().map(q -> q.key + ":" + q.name).toList());

            if (chipPlace != null && jetPlace != null) {
                Places.press(p, jetPlace, "desk:pause", new CompoundTag());
                CompoundTag chipMake = Places.state(p, chipPlace, "MAKE", "", true);
                CompoundTag chipStaff = Places.state(p, chipPlace, "STAFF", "", true);
                r.check("vinny_e2e: pausing Jet Engine Plant does NOT pause Chip Fab (per-plant Desk isolation)",
                        !PlantDesk.status(p, chipPlace).text().contains("Paused") && PlantDesk.status(p, jetPlace).text().contains("Paused"),
                        "chip=" + PlantDesk.status(p, chipPlace).text() + " | jet=" + PlantDesk.status(p, jetPlace).text());
                r.check("vinny_e2e: facility state exposes Manager Ops Bar metadata & Staff tab drops duplicated What the crew makes",
                        chipMake.getBoolean("hasMgr") && chipMake.getBoolean("auto")
                                && !chipStaff.toString().contains("What the crew makes"),
                        "hasMgr=" + chipMake.getBoolean("hasMgr") + " auto=" + chipMake.getBoolean("auto"));
                Places.press(p, jetPlace, "desk:pause", new CompoundTag());
            }

            // 4. Verify double chest doesn't trigger false Where.others
            if (lv.getBlockEntity(chest1) instanceof Container c) c.setItem(0, new ItemStack(Items.COBBLESTONE, 4));
            OrderManager om = OrderManager.get(s);
            om.forgetStores();
            ContractBoard board = ContractBoard.get(s);
            board.contracts.removeIf(x -> x.id == CONTRACT_ID);
            ContractBoard.Contract c = new ContractBoard.Contract();
            c.id = CONTRACT_ID;
            c.kind = ContractBoard.BID;
            c.item = "indcomplex:lead_frame";
            c.qty = 8;
            c.minGrade = -1;
            c.winBid = 12_000;
            c.winner = ID;
            c.winnerName = "VinnyE2e";
            c.state = ContractBoard.S_AWARDED;
            c.deliverBy = Bank.now(s) + 48_000;
            c.issuer = "Valemont";
            board.contracts.add(c);
            board.setDirty();
            ManageData.get(s).own.add(CONTRACT_ID);
            ManageData.get(s).setDirty();

            // Pre-put half the copper in chest1 (to verify Manager only buys the shortage, not pre-stocked items!)
            Job lfJob = Jobs.get("lead_frame");
            int totalCopperNeed = lfJob != null ? lfJob.inputs().get(0).count() * ((8 + lfJob.outCount() - 1) / lfJob.outCount()) : 8;
            int preStock = Math.max(1, totalCopperNeed / 2);
            if (lv.getBlockEntity(chest1) instanceof Container k) k.setItem(1, new ItemStack(Items.COPPER_INGOT, preStock));

            activeOrder = om.create(ID, Order.BID, CONTRACT_ID, "indcomplex:lead_frame", 8);
            r.check("vinny_e2e: awarded contract order created cleanly", activeOrder != null);
            if (activeOrder == null) { cleanup(); return; }

            balBeforeContract = EconData.get(s).balance(ID);

            r.after(50, () -> {
                try {
                    int unused = om.unusedContainersNear(lv, ID, chest1);
                    r.check("vinny_e2e: double chest second half is NOT falsely flagged by Where.others",
                            unused == 0, "unused=" + unused);

                    long bought = Supplies.round(p, ACC);
                    int boughtCopper = Supplies.coming(s, ID).getOrDefault(Items.COPPER_INGOT, 0);
                    r.check("vinny_e2e: Manager Auto-Buy buys ONLY missing copper (not pre-stocked items)",
                            (bought > 0 || Supplies.boughtLines(s, ACC) > 0) && boughtCopper > 0 && boughtCopper <= totalCopperNeed - preStock,
                            "bought=$" + bought + " lines=" + Supplies.boughtLines(s, ACC) + " copper=" + boughtCopper + " expected<=" + (totalCopperNeed - preStock));

                    if (chipPlace != null) {
                        String makeStr = Places.state(p, chipPlace, "MAKE", "", true).toString();
                        int idxActive = makeStr.indexOf("Order #" + activeOrder.id);
                        int idxWhat = makeStr.indexOf("What to make");
                        r.check("vinny_e2e: Production tab lists Active orders BEFORE What to make",
                                idxActive >= 0 && idxWhat >= 0 && idxActive < idxWhat,
                                "active=" + idxActive + " what=" + idxWhat);
                    }

                    s.tickRateManager().requestGameToSprint(300_000);
                    watchProduction(0, false);
                } catch (RuntimeException ex) {
                    cleanup();
                    throw ex;
                }
            });
        } catch (RuntimeException ex) {
            cleanup();
            throw ex;
        }
    }

    private void watchProduction(int ticks, boolean sawShipping) {
        try {
            ContractBoard.Contract c = ContractBoard.get(s).find(CONTRACT_ID);
            boolean shipping = sawShipping || Ship.inTransit(s, CONTRACT_ID) || activeOrder.state == Order.State.SHIPPING;
            boolean done = c != null && c.state == ContractBoard.S_DONE && activeOrder.state.over();
            if (done) {
                long balAfter = EconData.get(s).balance(ID);
                List<Places.Place> list = Places.list(p);
                Places.Place chipPlace = list.stream().filter(q -> q.plant == FabRole.Plant.CHIP && q.claim == claim).findFirst().orElse(null);
                long today = chipPlace == null ? 0 : PlantDesk.today(s, chipPlace);
                r.check("vinny_e2e: crew produced lead_frame, loaded crate, AutoShip booked & delivered contract",
                        shipping && activeOrder.state == Order.State.DONE,
                        "ticks=" + ticks + " state=" + activeOrder.state + " note=" + activeOrder.note);
                r.check("vinny_e2e: contract paid into bank (net positive over pre-contract balance minus supplies) & Today +$X updated",
                        balAfter > balBeforeContract && today >= 12_000,
                        "balBefore=" + balBeforeContract + " balAfter=" + balAfter + " today=" + today);
                cleanup();
                return;
            }
            if (ticks >= 40_000) {
                r.check("vinny_e2e: end-to-end production -> auto-buy -> auto-ship -> payout completes",
                        false,
                        "state=" + activeOrder.state + " note=" + activeOrder.note + " shipProblem=" + activeOrder.shipProblem + " cState=" + (c == null ? -1 : c.state));
                cleanup();
                return;
            }
            r.after(20, () -> watchProduction(ticks + 20, shipping));
        } catch (RuntimeException ex) {
            cleanup();
            throw ex;
        }
    }

    private void forceChunks(boolean on) {
        for (int cx = (base.getX() - 16) >> 4; cx <= (base.getX() + 48) >> 4; cx++)
            for (int cz = (base.getZ() - 16) >> 4; cz <= (base.getZ() + 40) >> 4; cz++)
                lv.setChunkForced(cx, cz, on);
    }

    private void cleanup() {
        s.tickRateManager().stopSprinting();
        net.indcomplex.manage.line.OrderLine.noJobsFor = null;
        OrderManager om = OrderManager.get(s);
        for (Order o : new ArrayList<>(om.orders(ID))) om.cancel(o.id);
        ContractBoard.get(s).contracts.removeIf(x -> x.id == CONTRACT_ID);
        ContractBoard.get(s).setDirty();
        Supplies.forget(s, ID, ACC);
        ManageData.get(s).accounts.remove(ACC);
        ManageData.get(s).own.remove(CONTRACT_ID);
        ManageData.get(s).setDirty();
        for (IndustrialNpc n : npcs) { FabCrew.forget(n); n.discard(); }
        npcs.clear();
        ShopRegistry reg = ShopRegistry.get(s);
        for (BlockPos pos : placed) {
            if (lv.getBlockEntity(pos) instanceof Container c) c.clearContent();
            if (lv.getBlockEntity(pos) instanceof ProductionMachineBlockEntity pm) {
                for (int i = 0; i < pm.inv.getSlots(); i++) pm.inv.setStackInSlot(i, ItemStack.EMPTY);
            }
            reg.recs.remove(lv.dimension().location() + "|" + pos.asLong());
        }
        reg.setDirty();
        for (int x = -4; x <= 44; x++) for (int z = -4; z <= 34; z++)
            for (int y = -1; y <= 6; y++) lv.setBlock(base.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2 | 16);
        PropertyData.get(lv).deeds.remove(claim);
        PropertyData.get(lv).setDirty();
        Chips.powerForCheck(prevPower);
        net.indcomplex.aero.AeroGate.bypass = prevAero;
        forceChunks(false);
        r.done();
    }
}
