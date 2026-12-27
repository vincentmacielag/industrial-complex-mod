/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.yard;

import net.indcomplex.IndComplex;
import net.indcomplex.airdef.AirDefBlocks;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Money;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.NavalData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.shipyard.Shipyard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Modular Player Coastal Shipyard & Naval Port Builder:
 *  - Step 1 (Base Shipyard): Floodable Drydock Basin + Caisson Gate + Pump House + Overhead Gantry Crane +
 *    Basic Hull Slipway & Project Board + pre-marked expansion pads for all modular wings & coastal defenses.
 *  - Step 2 (Modular Wings, addable 1-click from Phone/Tablet):
 *    1) Advanced Naval Manufacturing Wing ($1,800,000): Full Hull Fabrication Hall + Weapons, Radar & Missile-Cell Fitting Hall
 *    2) Naval Port & Fleet Harbor Wing ($1,400,000): Deep-water Fleet Pier + Fuel Pumps + Munitions Depot + Harbor Master
 *    3) Naval Station Control Facility ($2,200,000): Dedicated Maritime Fleet Operations & CIC Control Center + Radar Dome
 */
public final class CoastalYardBuilder {
    private CoastalYardBuilder() {}
    private static final int F = 2 | 16;
    private static @Nullable UUID buildOwner;

    public enum Wing {
        MANUFACTURING("manufacturing", "Advanced Naval Manufacturing Wing", 1_800_000L,
                "Builds the onshore Hull Fabrication Hall & Weapons/Radar/Missile-Cell Fitting Hall with predesigned pads for Fitting Bay, Electronics, Optics & Gun Barrel lines."),
        NAVAL_PORT("naval_port", "Naval Port & Fleet Harbor Wing", 1_400_000L,
                "Dredges deep-water fleet berths, builds the Naval Pier, Harbor Master office, fuel pumps & munitions depot for refueling, rearming & 50% owner-cost ship repair."),
        NAVAL_CONTROL("naval_control", "Naval Station Control Facility", 2_200_000L,
                "Dedicated Maritime Operations & Fleet Control Center (distinct from land Command Center) with CIC radar display wall, tactical consoles, bridge & radar dome."),
        NUCLEAR_SUB_HALL("nuclear_sub_hall", "Nuclear Submarine Construction Complex", 14_500_000L,
                "Massive enclosed nuclear submarine complex: Radiation-Shielded Marine Reactor Clean Room & glass gallery, Anechoic Hull Autoclave Bay, Propulsor & Sonar Lab, Briefing Room & perimeter fence. PERMANENTLY locks yard to Western OR Eastern submarines!");

        public final String id, title, desc;
        public final long price;
        Wing(String id, String title, long price, String desc) {
            this.id = id; this.title = title; this.price = price; this.desc = desc;
        }
        public static @Nullable Wing of(String id) {
            for (Wing w : values()) if (w.id.equalsIgnoreCase(id) || w.name().equalsIgnoreCase(id)) return w;
            return null;
        }
        public boolean has(CoastalYardData.Entry e) {
            return switch (this) {
                case MANUFACTURING -> e.wingManufacturing;
                case NAVAL_PORT -> e.wingNavalPort;
                case NAVAL_CONTROL -> e.wingNavalControl;
                case NUCLEAR_SUB_HALL -> e.wingNuclearSub;
            };
        }
    }

    public static final long ALL_WINGS_PRICE = Wing.MANUFACTURING.price + Wing.NAVAL_PORT.price + Wing.NAVAL_CONTROL.price;

    public record BuildOutcome(boolean ok, String message, @Nullable CoastalYardData.Entry entry) {}

    /** Default 4-arg entry point: builds the Base Coastal Shipyard (ready for modular wing upgrades on the Phone). */
    public static BuildOutcome buildForPlayer(ServerPlayer p, CoastalYardSurvey.Result survey, String customName, long shownPrice) {
        return buildForPlayer(p, survey, customName, shownPrice, false);
    }

    /** Charges atomically and builds either the Base Coastal Shipyard or the Base + all 3 modular wings. */
    public static BuildOutcome buildForPlayer(ServerPlayer p, CoastalYardSurvey.Result survey, String customName, long shownPrice, boolean includeAllWings) {
        if (!survey.ok()) return new BuildOutcome(false, survey.reason(), null);
        long price = survey.tier().price + (includeAllWings ? ALL_WINGS_PRICE : 0L);
        if (shownPrice != price) {
            return new BuildOutcome(false, "The price is " + Money.fmt(price) + ". Press again to confirm.", null);
        }
        Account paid = Account.charge(p, price, survey.tier().title + (includeAllWings ? " (Full Complex)" : " (Base)"));
        if (paid == null) {
            return new BuildOutcome(false, "You need " + Money.fmt(price) + " (" + Business.payerName(p) + "). Nothing was charged.", null);
        }
        try {
            String name = (customName == null || customName.isBlank())
                    ? (Business.payerName(p).equals("Your money") ? p.getGameProfile().getName() + "'s Naval Yard" : Business.payerName(p) + " Naval Yard")
                    : customName.trim();
            CoastalYardData.Entry entry = constructBase(p.serverLevel(), survey, name, p.getUUID(), p.getGameProfile().getName(), paid.bizId());
            if (includeAllWings) {
                buildWingBlocks(p.serverLevel(), entry, Wing.MANUFACTURING, p);
                buildWingBlocks(p.serverLevel(), entry, Wing.NAVAL_PORT, p);
                buildWingBlocks(p.serverLevel(), entry, Wing.NAVAL_CONTROL, p);
                CoastalYardData.get(p.serverLevel()).setDirty();
            }
            return new BuildOutcome(true, "Built " + entry.name + " (" + survey.tier().title
                    + (includeAllWings ? " + all 3 wings" : " Base Shipyard") + ") for " + Money.fmt(price)
                    + ". Open Modular Upgrades or Auto-Install Equipment to expand.", entry);
        } catch (Exception ex) {
            IndComplex.LOG.error("coastal_yard: build failed, refunding player", ex);
            paid.refund(p.server, price, survey.tier().title + " refund");
            return new BuildOutcome(false, "Build failed: " + ex.getMessage() + ". Full refund issued.", null);
        }
    }

    /** Adds a modular wing onto its predesigned optimized spot at an existing player Coastal Shipyard. */
    public static BuildOutcome addWingForPlayer(ServerPlayer p, CoastalYardData.Entry e, Wing wing, long shownPrice) {
        return addWingForPlayer(p, e, wing, shownPrice, 0);
    }

    public static BuildOutcome addWingForPlayer(ServerPlayer p, CoastalYardData.Entry e, Wing wing, long shownPrice, int requestedSubBloc) {
        if (e == null || wing == null) return new BuildOutcome(false, "Invalid shipyard or wing.", null);
        if (!CoastalYardOps.canManage(p, e)) return new BuildOutcome(false, "Only the shipyard owner or company member can add upgrades.", e);
        if (wing.has(e)) return new BuildOutcome(false, wing.title + " is already built at " + e.name + ".", e);
        if (shownPrice != wing.price) return new BuildOutcome(false, "The price is " + Money.fmt(wing.price) + ". Press again to confirm.", e);

        DockData dd = DockData.get(p.serverLevel());
        DockData.State ds = dd.st(e.id);
        int existingBloc = e.subBloc != 0 ? e.subBloc : ds.subBloc;
        if (wing == Wing.NUCLEAR_SUB_HALL) {
            if (requestedSubBloc != 1 && requestedSubBloc != -1) {
                return new BuildOutcome(false, "Choose Western (US/NATO) or Eastern (Russia/PLAN) Nuclear Sub Program before building.", e);
            }
            if (existingBloc != 0 && existingBloc != requestedSubBloc) {
                return new BuildOutcome(false, "This shipyard is permanently locked to " + (existingBloc > 0 ? "Western (US/NATO)" : "Eastern (Russia/PLAN)") + " submarines only.", e);
            }
        }

        Account paid = Account.charge(p, wing.price, wing.title + " (" + e.name + ")");
        if (paid == null) return new BuildOutcome(false, "You need " + Money.fmt(wing.price) + " (" + Business.payerName(p) + ").", e);
        int prevEntryBloc = e.subBloc;
        int prevDockBloc = ds.subBloc;
        try {
            if (wing == Wing.NUCLEAR_SUB_HALL) {
                e.subBloc = requestedSubBloc;
                ds.subBloc = requestedSubBloc;
            }
            buildWingBlocks(p.serverLevel(), e, wing, p);
            CoastalYardData.get(p.serverLevel()).setDirty();
            dd.setDirty();
            String extra = wing == Wing.NUCLEAR_SUB_HALL
                    ? " Permanently locked to " + (requestedSubBloc > 0 ? "WESTERN (US/NATO)" : "EASTERN (RUSSIA/PLAN)") + " submarines ONLY."
                    : "";
            return new BuildOutcome(true, "Added " + wing.title + " to " + e.name + " for " + Money.fmt(wing.price) + "." + extra, e);
        } catch (Exception ex) {
            e.subBloc = prevEntryBloc;
            ds.subBloc = prevDockBloc;
            IndComplex.LOG.error("coastal_yard: wing {} failed, refunding", wing.id, ex);
            paid.refund(p.server, wing.price, wing.title + " refund");
            return new BuildOutcome(false, "Upgrade failed: " + ex.getMessage() + ". Full refund issued.", e);
        }
    }

    // ------------------------------------------------------------------ Base Shipyard Construction

    /** Constructs the Base Coastal Shipyard (drydock + gantry + slipway + Project Board + reserved upgrade & defense pads). */
    public static CoastalYardData.Entry constructBase(ServerLevel lv, CoastalYardSurvey.Result survey,
                                                      String name, UUID owner, String ownerName, String bizId) {
        CoastalYardData cyd = CoastalYardData.get(lv);
        String id = cyd.allocateId();
        String nat = Hooks.nationAt.at(lv, new BlockPos(survey.gateX(), survey.deckY(), survey.gateZ()));
        if (nat == null) nat = "";

        CoastalYardData.Entry e = new CoastalYardData.Entry();
        e.id = id;
        e.name = name;
        e.size = survey.tier().size;
        e.nation = nat;
        e.owner = owner;
        e.ownerName = ownerName == null ? "" : ownerName;
        e.biz = bizId == null ? "" : bizId;
        e.gateX = survey.gateX();
        e.gateZ = survey.gateZ();
        e.deckY = survey.deckY();
        e.seaDir = survey.seaDir();
        e.mirror = survey.mirror();
        e.price = survey.tier().price;

        DockDef d = e.toDockDef();
        loadComplexChunks(lv, d);
        UUID prevOwner = buildOwner;
        buildOwner = owner;
        try {

        int deckY = d.deckY(lv);
        int seaY = d.seaY(lv);
        int floorY = deckY - DockDef.DEPTH;
        int waterTop = seaY - 1;
        int L = d.L, hw = d.hw;

        BlockState STONE = Blocks.STONE.defaultBlockState();
        BlockState LGC = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        BlockState GC = Blocks.GRAY_CONCRETE.defaultBlockState();
        BlockState YEL = Blocks.YELLOW_CONCRETE.defaultBlockState();
        BlockState WHITE = Blocks.WHITE_CONCRETE.defaultBlockState();
        BlockState BLUE = Blocks.BLUE_CONCRETE.defaultBlockState();
        BlockState SMOOTH = Blocks.SMOOTH_STONE.defaultBlockState();
        BlockState ROAD = Blocks.BLACK_CONCRETE.defaultBlockState();
        BlockState FLOOR = Blocks.POLISHED_ANDESITE.defaultBlockState();
        BlockState WATER = Blocks.WATER.defaultBlockState();
        BlockState STEEL = steel();
        BlockState RAIL = Blocks.RAIL.defaultBlockState().setValue(BlockStateProperties.RAIL_SHAPE,
                d.dir.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH);

        int hu0 = d.hallU0(), hu1 = d.hallU1(), hv0 = d.hallV0(), hv1 = d.hallV1();
        int[] wb = weaponsHallBounds(d);
        int wu0 = wb[0], wu1 = wb[1], wv0 = wb[2], wv1 = wb[3];
        int portV0 = -(hw + 32), portV1 = -(hw + 8);
        int[] cb = controlBounds(d);

        // ---- 1. Ground apron, drydock basin, and reserved upgrade & defense foundations
        int uStart = Math.min(Math.min(d.u0(), wu0 - 2), cb[0] - 2);
        for (int u = uStart; u <= 0; u++) {
            for (int v = portV0; v <= d.v1(); v++) {
                BlockPos p = d.at(u, v, 0);
                int x = p.getX(), z = p.getZ();
                int floorBase = Math.max(lv.getMinBuildHeight() + 2, deckY - DockDef.DEPTH - 4);
                int base = Math.max(floorBase, Math.min(deckY - 1, lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 2));
                boolean inBasin = u >= -(L + 2) && u <= -3 && Math.abs(v) <= hw;
                boolean inPortQuay = u >= -44 && u <= 0 && v >= portV0 && v <= portV1;
                boolean inMainQuay = u >= d.u0() && v >= d.v0();
                boolean inWeaponsFootprint = u >= wu0 - 2 && u <= wu1 + 2 && v >= wv0 - 2 && v <= wv1 + 2;
                if (!inMainQuay && !inPortQuay && !inWeaponsFootprint) continue;

                clearCol(lv, x, z, deckY + 1, deckY + 26);

                if (inBasin) {
                    fillCol(lv, x, z, Math.min(base, floorY - 1), floorY - 1, STONE);
                    setAbs(lv, x, floorY, z, FLOOR);
                    clearCol(lv, x, z, floorY + 1, deckY);
                } else {
                    fillCol(lv, x, z, base, deckY - 1, STONE);
                    BlockState top;
                    boolean inHullPad = u >= hu0 && u <= hu1 && v >= hv0 && v <= hv1;
                    boolean inWeapPad = u >= wu0 && u <= wu1 && v >= wv0 && v <= wv1;
                    boolean inCtrlPad = u >= cb[0] && u <= cb[1] && v >= cb[2] && v <= cb[3];
                    if (inHullPad) top = SMOOTH;
                    else if (inWeapPad) top = (u == wu0 || u == wu1 || v == wv0 || v == wv1) ? BLUE : FLOOR;
                    else if (inCtrlPad) top = (u == cb[0] || u == cb[1] || v == cb[2] || v == cb[3]) ? BLUE : GC;
                    else if (Math.abs(v) == hw + 1 && u >= -(L + 5) && u <= -1) top = YEL;
                    else if (inPortQuay && u == -1) top = YEL;
                    else if (v >= hw + 5 && v <= hw + 8) top = (v == hw + 6 && Math.floorMod(u, 6) == 0) ? WHITE : ROAD;
                    else top = (Math.floorMod(u, 12) == 0 || Math.floorMod(v, 12) == 0) ? GC : LGC;
                    setAbs(lv, x, deckY, z, top);
                }
            }
        }

        // ---- 2. Dredge deep-water drydock launch channel (u = 1..46)
        int minBed = Math.max(lv.getMinBuildHeight() + 2, seaY - 8);
        for (int u = 1; u <= 46; u++) {
            for (int v = -(hw + 6); v <= hw + 4; v++) {
                BlockPos p = d.at(u, v, 0);
                int x = p.getX(), z = p.getZ();
                clearCol(lv, x, z, seaY, deckY + 18);
                int y0 = u > 38 ? Math.max(minBed, seaY - 6) : Math.max(minBed, seaY - 8);
                fillCol(lv, x, z, y0, waterTop, WATER);
            }
        }

        // ---- 3. Drydock basin concrete walls, stepped altars, caisson gate, pump house & overhead gantry crane(s)
        buildBasinAndGate(lv, d, deckY, STEEL, YEL, GC, LGC, FLOOR);
        buildGantryCranes(lv, d, deckY, STEEL, YEL, RAIL);
        buildPumpHouse(lv, d, deckY, STEEL, GC, LGC);

        // ---- 4. Base Hull Slipway Apron + Shipyard Project Board Shelter (open slab ready for Section Welding Line & upgrade to enclosed Hall!)
        BlockPos boardPos = buildBaseSlipwayOffice(lv, d, deckY, hu0, hu1, hv0, hv1, STEEL, YEL, GC, LGC);
        e.boardPos = boardPos;
        e.hullHallPos = d.at((hu0 + hu1) / 2, (hv0 + hv1) / 2, deckY + 1);
        e.weaponsHallPos = d.at((wu0 + wu1) / 2, (wv0 + wv1) / 2, deckY + 1);
        e.harborPos = d.at(-14, -(hw + 18), deckY + 1);
        e.pierPos = d.at(18, -(hw + 18), deckY + 1);
        e.controlFacilityPos = d.at((cb[0] + cb[1]) / 2, (cb[2] + cb[3]) / 2, deckY + 1);

        // ---- 5. Mark the 6 predesigned coastal defense pads with yellow/grey concrete aprons
        markDefensePads(lv, d, deckY, GC, YEL);

        // ---- 6. Yard floodlights
        for (int u : new int[]{-(L + 4), -4}) {
            for (int s : new int[]{-1, 1}) {
                int v = s * (hw + 5);
                fillLocal(lv, d, deckY, u, v, 1, u, v, 16, STEEL);
                fillLocal(lv, d, deckY, u - 1, v - 1, 17, u + 1, v + 1, 17, Blocks.SEA_LANTERN.defaultBlockState());
            }
        }

        // ---- 7. Register everywhere: CoastalYardData, DockDef, DockData, PropertyData!
        cyd.yards.put(id, e);
        cyd.setDirty();

        DockDef.registerDynamic(d);
        DockData dd = DockData.get(lv);
        DockData.State st = dd.st(id);
        st.built = true;
        st.registered = true;
        st.checked = true;
        st.skipped = false;
        st.board = boardPos.asLong();
        st.phase = DockData.DRY;
        st.owner = owner.toString();
        dd.setDirty();

        // Owned EXT drydock claim so DockStaff, ProjectBoardBlock, YardDeals & My Company work immediately
        int[] bb = CoastalYardSurvey.fullBounds(d);
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        Claim ext = null;
        for (Claim c : pd.exts) if (id.equals(c.key)) { ext = c; break; }
        if (ext == null) {
            ext = new Claim(Claim.Kind.EXT, pd.nextDeed++);
            pd.exts.add(ext);
        }
        ext.key = id;
        ext.lotKind = "drydock";
        ext.region = nat;
        ext.x0 = bb[0]; ext.z0 = bb[1]; ext.x1 = bb[2]; ext.z1 = bb[3];
        ext.y0 = deckY - DockDef.DEPTH - 2; ext.y1 = deckY + 42;
        ext.owner = owner;
        ext.ownerName = e.ownerName;
        ext.biz = e.biz;
        ext.price = e.price;
        ext.paid = e.price;
        ext.built = true;
        pd.setDirty();

        IndComplex.LOG.info("coastal_yard: built BASE {} ({}) at {},{} facing {} deckY={} owner={}", id, e.size, e.gateX, e.gateZ, e.seaDir, deckY, e.ownerName);
        return e;
        } finally {
            buildOwner = prevOwner;
        }
    }

    // ------------------------------------------------------------------ Modular Wing Construction

    /** Builds a modular wing onto its reserved pad and updates persistent state + hooks. */
    public static void buildWingBlocks(ServerLevel lv, CoastalYardData.Entry e, Wing wing, @Nullable ServerPlayer builder) {
        DockDef d = DockDef.get(e.id);
        if (d == null) {
            d = e.toDockDef();
            DockDef.registerDynamic(d);
        }
        loadComplexChunks(lv, d);
        UUID prevOwner = buildOwner;
        buildOwner = e.owner;
        try {
        int deckY = d.deckY(lv);
        int seaY = d.seaY(lv);
        BlockState STEEL = steel();
        BlockState YEL = Blocks.YELLOW_CONCRETE.defaultBlockState();
        BlockState WHITE = Blocks.WHITE_CONCRETE.defaultBlockState();
        BlockState BLUE = Blocks.BLUE_CONCRETE.defaultBlockState();
        BlockState GC = Blocks.GRAY_CONCRETE.defaultBlockState();
        BlockState LGC = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();

        switch (wing) {
            case MANUFACTURING -> {
                int hu0 = d.hallU0(), hu1 = d.hallU1(), hv0 = d.hallV0(), hv1 = d.hallV1();
                buildHullFabricationHallShell(lv, d, deckY, hu0, hu1, hv0, hv1, STEEL, YEL, GC, LGC);
                int[] wb = weaponsHallBounds(d);
                buildWeaponsFittingHall(lv, d, deckY, wb[0], wb[1], wb[2], wb[3], STEEL, BLUE, WHITE, GC, LGC);
                e.weaponsHallPos = d.at((wb[0] + wb[1]) / 2, (wb[2] + wb[3]) / 2, deckY + 1);
                e.wingManufacturing = true;
            }
            case NAVAL_PORT -> {
                int hw = d.hw;
                int portV0 = -(hw + 76), portV1 = -(hw + 8), pierCenterV = -(hw + 22);
                // Dredge large deep-water fleet harbor basin (>= 9m deep, room for multiple destroyers/cruisers)
                int minBed = Math.max(lv.getMinBuildHeight() + 2, seaY - 9);
                int waterTop = seaY - 1;
                BlockState WATER = Blocks.WATER.defaultBlockState();
                for (int u = 1; u <= 92; u++) {
                    for (int v = -(hw + 82); v <= -(hw + 4); v++) {
                        BlockPos p = d.at(u, v, 0);
                        int x = p.getX(), z = p.getZ();
                        clearCol(lv, x, z, seaY, deckY + 18);
                        int y0 = u > 82 ? Math.max(minBed, seaY - 7) : Math.max(minBed, seaY - 9);
                        fillCol(lv, x, z, y0, waterTop, WATER);
                    }
                }
                BlockPos harborPos = buildNavalPort(lv, d, deckY, seaY, portV0, portV1, pierCenterV, STEEL, BLUE, WHITE, YEL, GC);
                e.harborPos = harborPos;
                e.pierPos = d.at(36, pierCenterV, deckY + 1);
                e.wingNavalPort = true;
                // Register owned Player Naval Port in NavalData for FleetShip docking, refuel, rearm & 50% owner-cost repair
                NavalData.get(lv).registerPlayerPort(harborPos, d.dir, deckY, e.name + " Naval Port", e.owner, e.biz, e.id);
            }
            case NAVAL_CONTROL -> {
                int[] cb = controlBounds(d);
                BlockPos ctrlPos = buildNavalStationControlFacility(lv, d, deckY, cb[0], cb[1], cb[2], cb[3], STEEL, BLUE, WHITE, GC, builder);
                e.controlFacilityPos = ctrlPos;
                e.wingNavalControl = true;
            }
            case NUCLEAR_SUB_HALL -> {
                int[] nb = nuclearSubHallBounds(d);
                int bloc = e.subBloc != 0 ? e.subBloc : 1;
                BlockPos nucPos = buildNuclearSubmarineComplex(lv, d, deckY, nb[0], nb[1], nb[2], nb[3], bloc, STEEL, YEL, WHITE, GC, LGC, builder);
                e.nuclearSubHallPos = nucPos;
                e.wingNuclearSub = true;
                expandClaimForNuclearSubHall(lv, e, d, nb);
            }
        }
        IndComplex.LOG.info("coastal_yard: added wing {} to {} ({})", wing.id, e.id, e.name);
        } finally {
            buildOwner = prevOwner;
        }
    }

    // ------------------------------------------------------------------ Layout Helpers (shared with CoastalYardOps)

    /** Weapons, Radar & Missile-Cell Fitting Hall bounds {wu0, wu1, wv0, wv1} (guaranteed 27x27 interior). */
    public static int[] weaponsHallBounds(DockDef d) {
        int wu1 = d.hallU0() - 4;
        int wu0 = wu1 - 26;
        int wv0 = d.hallV0();
        int wv1 = wv0 + 26;
        return new int[]{wu0, wu1, wv0, wv1};
    }

    /** Naval Station Control Facility bounds {cu0, cu1, cv0, cv1} (17x17 footprint beside Naval Port & Drydock). */
    public static int[] controlBounds(DockDef d) {
        int cu1 = -24, cu0 = -40;
        int cv0 = -(d.hw + 30), cv1 = -(d.hw + 14);
        return new int[]{cu0, cu1, cv0, cv1};
    }

    /** Nuclear Submarine Construction Complex bounds {nu0, nu1, nv0, nv1} (48x34 enclosed complex beyond the Hull Hall on +v). */
    public static int[] nuclearSubHallBounds(DockDef d) {
        int nu1 = d.hallU1() - 10;
        int nu0 = nu1 - 47;
        int nv0 = d.hallV1() + 4;
        int nv1 = nv0 + 33;
        return new int[]{nu0, nu1, nv0, nv1};
    }

    public static void loadComplexChunks(ServerLevel lv, DockDef d) {
        int[] bb = CoastalYardSurvey.fullBounds(d);
        int x0 = bb[0], z0 = bb[1], x1 = bb[2], z1 = bb[3];
        int[] nb = nuclearSubHallBounds(d);
        for (int u : new int[]{nb[0] - 4, nb[1] + 4}) {
            for (int v : new int[]{nb[2] - 4, nb[3] + 4}) {
                BlockPos p = d.at(u, v, 0);
                if (p.getX() < x0) x0 = p.getX();
                if (p.getX() > x1) x1 = p.getX();
                if (p.getZ() < z0) z0 = p.getZ();
                if (p.getZ() > z1) z1 = p.getZ();
            }
        }
        for (int cx = (x0 - 16) >> 4; cx <= (x1 + 16) >> 4; cx++) {
            for (int cz = (z0 - 16) >> 4; cz <= (z1 + 16) >> 4; cz++) {
                lv.getChunk(cx, cz);
            }
        }
    }

    /** Expands the shipyard EXT claim to cover the newly built Nuclear Submarine Construction Complex so ChainRun & YardDeals find its machines. */
    private static void expandClaimForNuclearSubHall(ServerLevel lv, CoastalYardData.Entry e, DockDef d, int[] nb) {
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (Claim c : pd.exts) {
            if (!e.id.equals(c.key)) continue;
            for (int u : new int[]{nb[0] - 4, nb[1] + 4}) {
                for (int v : new int[]{nb[2] - 4, nb[3] + 4}) {
                    BlockPos p = d.at(u, v, 0);
                    if (p.getX() < c.x0) c.x0 = p.getX();
                    if (p.getX() > c.x1) c.x1 = p.getX();
                    if (p.getZ() < c.z0) c.z0 = p.getZ();
                    if (p.getZ() > c.z1) c.z1 = p.getZ();
                }
            }
            pd.setDirty();
            break;
        }
    }

    private static void markDefensePads(ServerLevel lv, DockDef d, int deckY, BlockState GC, BlockState YEL) {
        BlockState STONE = Blocks.STONE.defaultBlockState();
        int floorBase = Math.max(lv.getMinBuildHeight() + 2, deckY - DockDef.DEPTH - 4);
        for (CoastalYardOps.DefenseSlot slot : CoastalYardOps.DefenseSlot.values()) {
            int[] uv = slot.padCenterUV(d);
            int rad = slot.padRadius;
            for (int du = -rad; du <= rad; du++) {
                for (int dv = -rad; dv <= rad; dv++) {
                    BlockPos p = d.at(uv[0] + du, uv[1] + dv, 0);
                    int x = p.getX(), z = p.getZ();
                    int base = Math.max(floorBase, Math.min(deckY - 1, lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 2));
                    fillCol(lv, x, z, base, deckY - 1, STONE);
                    boolean border = Math.abs(du) == rad || Math.abs(dv) == rad;
                    setAbs(lv, x, deckY, z, border ? YEL : GC);
                    clearCol(lv, x, z, deckY + 1, deckY + 12);
                }
            }
        }
    }

    private static void buildBasinAndGate(ServerLevel lv, DockDef d, int deckY, BlockState STEEL, BlockState YEL, BlockState GC, BlockState LGC, BlockState FLOOR) {
        int L = d.L, hw = d.hw;
        for (int s : new int[]{-1, 1}) {
            fillLocal(lv, d, deckY, -(L + 3), s * (hw + 1), -DockDef.DEPTH, -1, s * (hw + 1), -1, GC);
            for (int u = -(L + 2); u <= -3; u++) {
                for (int y = -9; y <= -8; y++) {
                    setLocal(lv, d, deckY, u, s * hw, y, LGC);
                    setLocal(lv, d, deckY, u, s * (hw - 1), y, LGC);
                }
                for (int y = -7; y <= -5; y++) setLocal(lv, d, deckY, u, s * hw, y, LGC);
                if (Math.floorMod(u, 10) == 0) fillLocal(lv, d, deckY, u, s * (hw + 1), -9, u, s * (hw + 1), -1, STEEL);
            }
        }
        fillLocal(lv, d, deckY, -(L + 3), -(hw + 1), -DockDef.DEPTH, -(L + 3), hw + 1, -1, GC);
        for (int u = -(L + 2); u <= -3; u += 2) setLocal(lv, d, deckY, u, 0, -DockDef.DEPTH, FLOOR);
        for (int u = -(L + 1); u <= -4; u += 8) for (int s : new int[]{-1, 1}) setLocal(lv, d, deckY, u, s * (hw + 3), 1, Blocks.ANDESITE_WALL.defaultBlockState());
        for (int i = 0; i < 9; i++) setLocal(lv, d, deckY, -(L / 2) + 8 + i, hw, -9 + i, Blocks.STONE_BRICKS.defaultBlockState());

        // Caisson gate (u = -2..0)
        for (int v = -hw; v <= hw; v++) {
            for (int y = -DockDef.DEPTH; y <= 0; y++) {
                for (int u = -2; u <= 0; u++) {
                    BlockState gs = (u == 0 && y <= -6) ? Blocks.RED_CONCRETE.defaultBlockState()
                            : (y == 0) ? YEL
                            : (u == 0 && Math.floorMod(v, 4) == 0) ? STEEL
                            : (y == -1 && (u == 0 || u == -2)) ? STEEL : GC;
                    setLocal(lv, d, deckY, u, v, y, gs);
                }
            }
        }
        for (int s : new int[]{-1, 1}) {
            fillLocal(lv, d, deckY, -3, s * (hw + 1), 1, -1, s * (hw + 3), 3, LGC);
            setLocal(lv, d, deckY, -2, s * (hw + 2), 4, STEEL);
        }
    }

    private static void buildGantryCranes(ServerLevel lv, DockDef d, int deckY, BlockState STEEL, BlockState YEL, BlockState RAIL) {
        int L = d.L, hw = d.hw;
        for (int s : new int[]{-1, 1}) for (int u = -(L + 2); u <= -4; u++) setLocal(lv, d, deckY, u, s * (hw + 2), 1, RAIL);
        int[] ugs = d.size.equals("small") ? new int[]{-(int) (L * 0.45)} : new int[]{-(int) (L * 0.28), -(int) (L * 0.70)};
        for (int ug : ugs) {
            int top = 20;
            for (int s : new int[]{-1, 1}) {
                for (int du = 0; du <= 1; du++) for (int dv = 0; dv <= 1; dv++) {
                    int v = s > 0 ? hw + 2 + dv : -(hw + 2 + dv);
                    fillLocal(lv, d, deckY, ug + du, v, 1, ug + du, v, top, (du == 0 && dv == 0) ? YEL : STEEL);
                }
                fillLocal(lv, d, deckY, ug, s * (hw + 2), 4, ug + 1, s * (hw + 3), 5, STEEL);
            }
            fillLocal(lv, d, deckY, ug, -(hw + 3), top + 1, ug + 1, hw + 3, top + 2, STEEL);
            fillLocal(lv, d, deckY, ug - 1, -(hw + 3), top + 3, ug + 2, hw + 3, top + 3, Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
            fillLocal(lv, d, deckY, ug, -1, top - 1, ug + 1, 1, top, YEL);
            fillLocal(lv, d, deckY, ug, 0, top - 8, ug, 0, top - 2, Blocks.CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            setLocal(lv, d, deckY, ug, 0, top - 9, Blocks.HOPPER.defaultBlockState());
        }
    }

    private static void buildPumpHouse(ServerLevel lv, DockDef d, int deckY, BlockState STEEL, BlockState GC, BlockState LGC) {
        int L = d.L;
        int a = -(L + 17), z = -(L + 6);
        BlockState GLASS = Blocks.GRAY_STAINED_GLASS.defaultBlockState();
        for (int u = a; u <= z; u++) for (int v = -8; v <= 8; v++) {
            boolean edge = u == a || u == z || v == -8 || v == 8;
            if (edge) {
                boolean corner = (u == a || u == z) && Math.abs(v) == 8;
                for (int y = 1; y <= 9; y++) {
                    setLocal(lv, d, deckY, u, v, y, corner ? STEEL : (y <= 2 ? GC : (y >= 5 && y <= 6 && Math.floorMod(u + v, 3) != 0 ? GLASS : LGC)));
                }
            }
            setLocal(lv, d, deckY, u, v, 10, GC);
        }
        fillLocal(lv, d, deckY, (a + z) / 2 - 1, 8, 1, (a + z) / 2 + 1, 8, 4, Blocks.AIR.defaultBlockState());
    }

    /** Base Shipyard open slipway floor + compact Project Board shelter (keeps floor clear for Section Welding Line). */
    private static BlockPos buildBaseSlipwayOffice(ServerLevel lv, DockDef d, int deckY, int hu0, int hu1, int hv0, int hv1,
                                                   BlockState STEEL, BlockState YEL, BlockState GC, BlockState LGC) {
        // Yellow perimeter markings on the open hull assembly slab
        for (int u = hu0; u <= hu1; u++) {
            setLocal(lv, d, deckY, u, hv0, 0, YEL);
            setLocal(lv, d, deckY, u, hv1, 0, YEL);
        }
        for (int v = hv0; v <= hv1; v++) {
            setLocal(lv, d, deckY, hu0, v, 0, YEL);
            setLocal(lv, d, deckY, hu1, v, 0, YEL);
        }
        // Small canopy behind the Project Board at (hu1 - 2, hv0 + 1)
        fillLocal(lv, d, deckY, hu1 - 3, hv0 + 2, 1, hu1 - 1, hv0 + 2, 3, GC);
        fillLocal(lv, d, deckY, hu1 - 3, hv0 + 1, 4, hu1 - 1, hv0 + 2, 4, STEEL);
        setLocal(lv, d, deckY, hu1 - 2, hv0 + 2, 3, Blocks.SEA_LANTERN.defaultBlockState());

        BlockPos boardPos = d.at(hu1 - 2, hv0 + 1, deckY + 1);
        setAbs(lv, boardPos.getX(), boardPos.getY(), boardPos.getZ(),
                Shipyard.BOARD.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, d.w(0, -1)));
        return boardPos;
    }

    /** Upgrade 1A: Encloses the Hull Fabrication & Welding Hall around the slipway slab (preserving any installed machines!). */
    private static void buildHullFabricationHallShell(ServerLevel lv, DockDef d, int deckY, int hu0, int hu1, int hv0, int hv1,
                                                      BlockState STEEL, BlockState YEL, BlockState GC, BlockState LGC) {
        int HH = 16;
        BlockState GLASS = Blocks.GRAY_STAINED_GLASS.defaultBlockState();
        BlockState AIR = Blocks.AIR.defaultBlockState();
        int midU = (hu0 + hu1) / 2;

        for (int u = hu0; u <= hu1; u++) for (int v = hv0; v <= hv1; v++) {
            boolean wallU = u == hu0 || u == hu1, wallV = v == hv0 || v == hv1;
            if (wallU || wallV) {
                boolean pil = (wallU && wallV) || (wallV ? Math.floorMod(u - hu0, 8) == 0 : Math.floorMod(v - hv0, 8) == 0);
                for (int y = 1; y <= HH; y++) {
                    setLocal(lv, d, deckY, u, v, y, pil ? STEEL : y <= 3 ? GC : (y >= 12 && y <= 14) ? GLASS : LGC);
                }
            }
            setLocal(lv, d, deckY, u, v, HH + 1, (Math.floorMod(u - hu0, 12) >= 5 && Math.floorMod(u - hu0, 12) <= 7 && v > hv0 + 4 && v < hv1 - 4)
                    ? GLASS : Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
        }
        int[] doorCenters = {hu0 + (hu1 - hu0) / 3, hu0 + 2 * (hu1 - hu0) / 3};
        for (int dc : doorCenters) {
            fillLocal(lv, d, deckY, dc - 4, hv0, 1, dc + 4, hv0, 10, AIR);
            fillLocal(lv, d, deckY, dc - 5, hv0, 1, dc - 5, hv0, 10, YEL);
            fillLocal(lv, d, deckY, dc + 5, hv0, 1, dc + 5, hv0, 10, YEL);
            fillLocal(lv, d, deckY, dc - 5, hv0, 11, dc + 5, hv0, 11, STEEL);
        }
        fillLocal(lv, d, deckY, midU, hv0 + 1, 14, midU + 1, hv1 - 1, 15, YEL);
        for (int u = hu0 + 8; u <= hu1 - 6; u += 10) {
            for (int v = hv0 + 8; v <= hv1 - 6; v += 12) {
                setLocal(lv, d, deckY, u, v, 14, Blocks.SEA_LANTERN.defaultBlockState());
            }
        }
        for (int u = hu0 + 4; u <= hu1 - 6; u += 12) {
            setLocal(lv, d, deckY, u, hv1 - 2, 1, Blocks.BLAST_FURNACE.defaultBlockState());
            setLocal(lv, d, deckY, u + 2, hv1 - 2, 1, Blocks.ANVIL.defaultBlockState());
            setLocal(lv, d, deckY, u + 4, hv1 - 2, 1, Blocks.CHEST.defaultBlockState());
        }
    }

    /** Upgrade 1B: Onshore Weapons, Radar & Missile-Cell Fitting Hall (27x27 clean high-bay with 4 predesigned machine bays). */
    private static void buildWeaponsFittingHall(ServerLevel lv, DockDef d, int deckY, int wu0, int wu1, int wv0, int wv1,
                                                BlockState STEEL, BlockState BLUE, BlockState WHITE, BlockState GC, BlockState LGC) {
        int HH = 12;
        BlockState GLASS = Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
        BlockState AIR = Blocks.AIR.defaultBlockState();
        int midU = (wu0 + wu1) / 2;

        for (int u = wu0; u <= wu1; u++) for (int v = wv0; v <= wv1; v++) {
            boolean wallU = u == wu0 || u == wu1, wallV = v == wv0 || v == wv1;
            if (wallU || wallV) {
                boolean pil = (wallU && wallV) || (wallV ? Math.floorMod(u - wu0, 6) == 0 : Math.floorMod(v - wv0, 6) == 0);
                for (int y = 1; y <= HH; y++) {
                    setLocal(lv, d, deckY, u, v, y, pil ? STEEL : y <= 2 ? GC : y == 3 ? BLUE : (y >= 8 && y <= 10) ? GLASS : WHITE);
                }
            }
            setLocal(lv, d, deckY, u, v, HH + 1, GC);
        }
        fillLocal(lv, d, deckY, midU - 3, wv0, 1, midU + 3, wv0, 7, AIR);
        fillLocal(lv, d, deckY, midU - 4, wv0, 1, midU - 4, wv0, 7, BLUE);
        fillLocal(lv, d, deckY, midU + 4, wv0, 1, midU + 4, wv0, 7, BLUE);
        fillLocal(lv, d, deckY, midU - 4, wv0, 8, midU + 4, wv0, 8, STEEL);

        for (int u = wu0 + 5; u <= wu1 - 5; u += 7) {
            for (int v = wv0 + 5; v <= wv1 - 5; v += 8) {
                setLocal(lv, d, deckY, u, v, HH, Blocks.SEA_LANTERN.defaultBlockState());
            }
        }
        // Floor-marked predesigned pads for Fitting Bay, Electronics Line, Optics Clean Room & Gun Barrel Line
        for (int u = wu0 + 3; u <= wu0 + 11; u++) {
            setLocal(lv, d, deckY, u, wv0 + 3, 0, BLUE);
            setLocal(lv, d, deckY, u, wv0 + 12, 0, BLUE);
        }
        for (int u = wu0 + 13; u <= wu0 + 23; u++) {
            setLocal(lv, d, deckY, u, wv0 + 3, 0, BLUE);
            setLocal(lv, d, deckY, u, wv0 + 12, 0, BLUE);
        }
        for (int u = wu0 + 3; u <= wu1 - 3; u += 4) {
            setLocal(lv, d, deckY, u, wv1 - 2, 1, Blocks.CHEST.defaultBlockState());
            setLocal(lv, d, deckY, u + 1, wv1 - 2, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
        }
        fillLocal(lv, d, deckY, midU, wv0 + 1, HH - 1, midU, wv1 - 1, HH - 1, STEEL);
    }

    /** Upgrade 2: Large Multi-Berth Player Naval Port & Fleet Harbor (wide quay + two 84m warship piers, cranes, Harbor Master, fuel & munitions). */
    private static BlockPos buildNavalPort(ServerLevel lv, DockDef d, int deckY, int seaY, int portV0, int portV1, int pierV,
                                           BlockState STEEL, BlockState BLUE, BlockState WHITE, BlockState YEL, BlockState GC) {
        BlockState PIER_DECK = Blocks.STONE_BRICKS.defaultBlockState();
        BlockState PIER_EDGE = Blocks.POLISHED_ANDESITE.defaultBlockState();
        BlockState PILING = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
        BlockState BOLLARD = Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState();

        // Wide concrete naval quay apron connecting both warship piers along the shoreline (u = -12..0, v = portV0..portV1)
        for (int u = -12; u <= 0; u++) {
            for (int v = portV0; v <= portV1; v++) {
                boolean seaEdge = u == 0;
                setLocal(lv, d, deckY, u, v, 0, seaEdge ? YEL : (u == -1 ? PIER_EDGE : GC));
                clearLocal(lv, d, deckY, u, v, 1, 8);
                for (int y = -1; y >= -8; y--) {
                    BlockPos bp = d.at(u, v, deckY + y);
                    if (bp.getY() <= lv.getMinBuildHeight() + 1) break;
                    if (seaEdge || u == -12 || v == portV0 || v == portV1) setAbs(lv, bp.getX(), bp.getY(), bp.getZ(), PIER_EDGE);
                }
            }
        }

        // Two massive 84-block-long, 11-block-wide deepwater warship piers (40 blocks open basin between them for Destroyers/Cruisers)
        int[] piers = {pierV, pierV - 40};
        for (int pv : piers) {
            for (int u = 1; u <= 84; u++) {
                for (int dv = -5; dv <= 5; dv++) {
                    int v = pv + dv;
                    boolean edge = Math.abs(dv) == 5 || u == 84;
                    setLocal(lv, d, deckY, u, v, 0, edge ? PIER_EDGE : (Math.abs(dv) == 4 ? YEL : PIER_DECK));
                    clearLocal(lv, d, deckY, u, v, 1, 10);
                }
                if (u % 8 == 0 || u == 84) {
                    for (int dv : new int[]{-5, 0, 5}) {
                        for (int y = -1; y >= -11; y--) {
                            BlockPos bp = d.at(u, pv + dv, deckY + y);
                            if (bp.getY() <= lv.getMinBuildHeight() + 1) break;
                            setAbs(lv, bp.getX(), bp.getY(), bp.getZ(), PILING);
                        }
                    }
                    setLocal(lv, d, deckY, u, pv - 5, 1, BOLLARD);
                    setLocal(lv, d, deckY, u, pv + 5, 1, BOLLARD);
                }
                if (u % 16 == 8) {
                    fillLocal(lv, d, deckY, u, pv, 1, u, pv, 6, Blocks.IRON_BARS.defaultBlockState());
                    setLocal(lv, d, deckY, u, pv, 7, Blocks.SEA_LANTERN.defaultBlockState());
                }
            }
            // Dockside munitions/replenishment crane at mid-pier (u = 42)
            fillLocal(lv, d, deckY, 41, pv - 1, 1, 43, pv + 1, 2, STEEL);
            fillLocal(lv, d, deckY, 42, pv, 3, 42, pv, 9, YEL);
            fillLocal(lv, d, deckY, 42, pv - 5, 9, 42, pv + 5, 9, YEL);
            setLocal(lv, d, deckY, 42, pv - 5, 8, Blocks.CHAIN.defaultBlockState());
            setLocal(lv, d, deckY, 42, pv + 5, 8, Blocks.CHAIN.defaultBlockState());
        }

        // Naval Port Harbor Office (u = -20..-12, v = pierV - 4 .. pierV + 4): realistic naval grey concrete, dark steel pilasters, tinted glass & roof antenna
        BlockState NAVAL_WALL = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        BlockState DARK_TRIM = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState TINT_PANE = Blocks.GRAY_STAINED_GLASS_PANE.defaultBlockState();
        int ou0 = -20, ou1 = -12, ov0 = pierV - 4, ov1 = pierV + 4;
        for (int u = ou0; u <= ou1; u++) for (int v = ov0; v <= ov1; v++) {
            boolean wall = u == ou0 || u == ou1 || v == ov0 || v == ov1;
            boolean pilaster = (u == ou0 || u == ou1 || u == (ou0 + ou1) / 2) && (v == ov0 || v == ov1 || v == pierV);
            if (wall) {
                for (int y = 1; y <= 5; y++) {
                    setLocal(lv, d, deckY, u, v, y, (y == 1 || pilaster) ? DARK_TRIM : y == 5 ? STEEL : y == 2 ? NAVAL_WALL : TINT_PANE);
                }
            }
            setLocal(lv, d, deckY, u, v, 6, wall ? DARK_TRIM : GC);
            if (wall) setLocal(lv, d, deckY, u, v, 7, Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState()); // roof parapet
        }
        // Entrance overhang canopy & roof comms mast
        for (int v = pierV - 2; v <= pierV + 2; v++) setLocal(lv, d, deckY, ou1 + 1, v, 4, DARK_TRIM);
        fillLocal(lv, d, deckY, ou0 + 2, pierV, 7, ou0 + 2, pierV, 11, Blocks.IRON_BARS.defaultBlockState());
        setLocal(lv, d, deckY, ou0 + 2, pierV, 12, Blocks.REDSTONE_LAMP.defaultBlockState());
        fillLocal(lv, d, deckY, ou1, pierV - 1, 1, ou1, pierV + 1, 3, Blocks.AIR.defaultBlockState());
        setLocal(lv, d, deckY, (ou0 + ou1) / 2, pierV, 5, Blocks.SEA_LANTERN.defaultBlockState());

        BlockPos harborPos = d.at(ou1 - 2, pierV, deckY + 1);
        setAbs(lv, harborPos.getX(), harborPos.getY(), harborPos.getZ(),
                Naval.HARBOR_MASTER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, d.dir));

        // Pier Munitions Storage Depot & Fueling Stations across both piers
        for (int pv : piers) {
            for (int dv : new int[]{-3, -2, 2, 3}) {
                setLocal(lv, d, deckY, -4, pv + dv, 1, Blocks.CHEST.defaultBlockState());
                setLocal(lv, d, deckY, -5, pv + dv, 1, Blocks.BARREL.defaultBlockState());
            }
            placeById(lv, d.at(-3, pv - 5, deckY + 1), "indcomplex:fuel_pump", d.dir);
            placeById(lv, d.at(-3, pv + 5, deckY + 1), "indcomplex:fuel_pump", d.dir);
        }
        return harborPos;
    }

    /**
     * Upgrade 3: Dedicated Naval Station Control Facility (distinct from land Command Center):
     *  - Floor 1: Maritime CIC Operations Room with AirDef tactical radar consoles, server racks, and naval chart table
     *  - Floor 2: Wrap-around panoramic Fleet & Harbor Observation Bridge overlooking drydock and pier
     *  - Roof: White geodesic Maritime Radar Dome + comms mast & navigation lights
     */
    private static BlockPos buildNavalStationControlFacility(ServerLevel lv, DockDef d, int deckY,
                                                             int cu0, int cu1, int cv0, int cv1,
                                                             BlockState STEEL, BlockState BLUE, BlockState WHITE, BlockState GC,
                                                             @Nullable ServerPlayer builder) {
        BlockState NAVY = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        BlockState CYAN = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState GLASS = Blocks.GRAY_STAINED_GLASS.defaultBlockState();
        BlockState FLOOR = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState AIR = Blocks.AIR.defaultBlockState();
        int midU = (cu0 + cu1) / 2;
        int midV = (cv0 + cv1) / 2;

        // Clear envelope up to roof dome
        for (int u = cu0; u <= cu1; u++) for (int v = cv0; v <= cv1; v++) {
            clearLocal(lv, d, deckY, u, v, 1, 22);
            setLocal(lv, d, deckY, u, v, 0, FLOOR);
        }

        // Floor 1 (y = 1..5): Hardened Maritime CIC Operations Center
        for (int u = cu0; u <= cu1; u++) for (int v = cv0; v <= cv1; v++) {
            boolean wall = u == cu0 || u == cu1 || v == cv0 || v == cv1;
            boolean corner = (u == cu0 || u == cu1) && (v == cv0 || v == cv1);
            if (wall) {
                for (int y = 1; y <= 5; y++) {
                    setLocal(lv, d, deckY, u, v, y, corner ? STEEL : y == 1 ? GC : y == 5 ? CYAN : NAVY);
                }
            }
            setLocal(lv, d, deckY, u, v, 6, FLOOR); // Floor 2 deck
        }
        // Seaward blast doorway (+u face) & drydock-side access door (+v face)
        fillLocal(lv, d, deckY, cu1, midV - 1, 1, cu1, midV + 1, 3, AIR);
        fillLocal(lv, d, deckY, midU - 1, cv1, 1, midU + 1, cv1, 3, AIR);

        // Floor 2 (y = 7..11): Panoramic Fleet & Harbor Observation Bridge
        for (int u = cu0 + 1; u <= cu1 - 1; u++) for (int v = cv0 + 1; v <= cv1 - 1; v++) {
            boolean wall = u == cu0 + 1 || u == cu1 - 1 || v == cv0 + 1 || v == cv1 - 1;
            boolean corner = (u == cu0 + 1 || u == cu1 - 1) && (v == cv0 + 1 || v == cv1 - 1);
            if (wall) {
                for (int y = 7; y <= 11; y++) {
                    setLocal(lv, d, deckY, u, v, y, corner ? STEEL : y == 7 ? WHITE : y == 11 ? BLUE : GLASS);
                }
            }
            setLocal(lv, d, deckY, u, v, 12, WHITE); // Roof deck
        }
        // Exterior catwalk railing around bridge
        for (int u = cu0; u <= cu1; u++) for (int v = cv0; v <= cv1; v++) {
            if (u == cu0 || u == cu1 || v == cv0 || v == cv1) {
                setLocal(lv, d, deckY, u, v, 7, Blocks.IRON_BARS.defaultBlockState());
            }
        }
        // Interior ladder stairwell connecting CIC to Bridge
        for (int y = 1; y <= 6; y++) {
            setLocal(lv, d, deckY, cu0 + 2, cv0 + 2, y, Blocks.LADDER.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, d.dir));
        }
        setLocal(lv, d, deckY, cu0 + 2, cv0 + 2, 6, AIR);

        // Rooftop Geodesic Maritime Radar Dome (centered at midU, midV, y = 13..18)
        for (int du = -4; du <= 4; du++) for (int dv = -4; dv <= 4; dv++) for (int dy = 0; dy <= 5; dy++) {
            double r2 = du * du + dv * dv + (dy - 1.2) * (dy - 1.2) * 1.15;
            if (r2 <= 17.5 && r2 >= 10.5) {
                setLocal(lv, d, deckY, midU + du, midV + dv, 13 + dy, dy == 0 ? STEEL : WHITE);
            }
        }
        // Naval antenna mast & navigation lights on roof
        fillLocal(lv, d, deckY, cu1 - 2, cv1 - 2, 13, cu1 - 2, cv1 - 2, 20, Blocks.IRON_BARS.defaultBlockState());
        setLocal(lv, d, deckY, cu1 - 2, cv1 - 2, 21, Blocks.REDSTONE_LAMP.defaultBlockState());
        setLocal(lv, d, deckY, cu1 - 2, cv0 + 2, 13, Blocks.SEA_LANTERN.defaultBlockState());

        // Interior lighting (CIC & Bridge)
        for (int du : new int[]{-4, 4}) for (int dv : new int[]{-4, 4}) {
            setLocal(lv, d, deckY, midU + du, midV + dv, 5, Blocks.SEA_LANTERN.defaultBlockState());
            setLocal(lv, d, deckY, midU + du, midV + dv, 11, Blocks.SEA_LANTERN.defaultBlockState());
        }

        // CIC Maritime Tactical Chart Table (center of Floor 1)
        fillLocal(lv, d, deckY, midU - 1, midV - 1, 1, midU + 1, midV + 1, 1, Blocks.DARK_PRISMARINE.defaultBlockState());
        setLocal(lv, d, deckY, midU, midV, 2, Blocks.LECTERN.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, d.dir));

        // Working Operations Consoles & Server Cabinets inside the CIC (AirDefBlocks.STATION + CABINET)
        BlockPos station1 = d.at(cu0 + 4, midV - 2, deckY + 1);
        BlockPos station2 = d.at(cu0 + 4, midV + 2, deckY + 1);
        placeAirProp(lv, station1, AirDefBlocks.STATION.get(), d.dir, builder);
        placeAirProp(lv, station2, AirDefBlocks.STATION.get(), d.dir, builder);
        placeAirProp(lv, d.at(cu0 + 2, midV - 4, deckY + 1), AirDefBlocks.CABINET.get(), d.dir, builder);
        placeAirProp(lv, d.at(cu0 + 2, midV + 4, deckY + 1), AirDefBlocks.CABINET.get(), d.dir, builder);

        // Bridge command console on Floor 2 overlooking drydock & harbor
        placeAirProp(lv, d.at(cu1 - 4, midV, deckY + 7), AirDefBlocks.STATION.get(), d.dir.getOpposite(), builder);

        return d.at(midU, midV, deckY + 1);
    }

    /**
     * Upgrade 4: Massive Enclosed Nuclear Submarine Construction Complex (48x34 high-bay + perimeter security):
     *  - Radiation-Shielded Marine Reactor Assembly Clean Room (left bay) with yellow/black hazard stripes & 2nd-floor glass viewing gallery
     *  - Anechoic Pressure Hull Autoclave Bay (center bay) with acoustic dark flooring & pressure gantry
     *  - Precision Propulsor & Sonar Array Lab (right bay) with clean calibration bay
     *  - Submariner Command Briefing Room (front-left) with faction-colored accent stripe (Western cyan/blue vs Eastern crimson) & tactical consoles
     *  - Overhead yellow/black bridge crane spanning the full 48-block hall, glowing high-bay sea lanterns, and perimeter iron-bar security fence
     */
    private static BlockPos buildNuclearSubmarineComplex(ServerLevel lv, DockDef d, int deckY,
                                                         int nu0, int nu1, int nv0, int nv1, int bloc,
                                                         BlockState STEEL, BlockState YEL, BlockState WHITE,
                                                         BlockState GC, BlockState LGC, @Nullable ServerPlayer builder) {
        int HH = 18;
        BlockState STONE = Blocks.STONE.defaultBlockState();
        BlockState BLK = Blocks.BLACK_CONCRETE.defaultBlockState();
        BlockState DARK = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState FLOOR = Blocks.POLISHED_ANDESITE.defaultBlockState();
        BlockState GLASS = Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
        BlockState TINT = Blocks.GRAY_STAINED_GLASS.defaultBlockState();
        BlockState BARS = Blocks.IRON_BARS.defaultBlockState();
        BlockState LANTERN = Blocks.SEA_LANTERN.defaultBlockState();
        BlockState AIR = Blocks.AIR.defaultBlockState();
        BlockState ACCENT = bloc >= 0 ? Blocks.CYAN_CONCRETE.defaultBlockState() : Blocks.RED_CONCRETE.defaultBlockState();
        BlockState ACCENT_DEEP = bloc >= 0 ? Blocks.BLUE_CONCRETE.defaultBlockState() : Blocks.RED_NETHER_BRICKS.defaultBlockState();
        int midU = (nu0 + nu1) / 2;
        int div1 = nu0 + 16; // Reactor Clean Room | Anechoic Bay
        int div2 = nu0 + 32; // Anechoic Bay | Propulsor & Sonar Lab
        int corrV = nv0 + 9; // Corridor / Bay partition line

        // 1. Concrete foundation & cleared high-bay envelope including 2-block perimeter security apron
        int floorBase = Math.max(lv.getMinBuildHeight() + 2, deckY - DockDef.DEPTH - 4);
        for (int u = nu0 - 3; u <= nu1 + 3; u++) {
            for (int v = nv0 - 3; v <= nv1 + 3; v++) {
                BlockPos p = d.at(u, v, 0);
                int x = p.getX(), z = p.getZ();
                int base = Math.max(floorBase, Math.min(deckY - 1, lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 2));
                fillCol(lv, x, z, base, deckY - 1, STONE);
                clearCol(lv, x, z, deckY + 1, deckY + HH + 6);
                boolean inHall = u >= nu0 && u <= nu1 && v >= nv0 && v <= nv1;
                BlockState top;
                if (!inHall) {
                    top = (v < nv0 && Math.abs(u - midU) <= 5) ? BLK : GC;
                } else if (v >= corrV && u < div1) {
                    boolean hazard = u == nu0 + 1 || u == div1 - 1 || v == corrV + 1 || v == nv1 - 1;
                    top = hazard ? (((u + v) & 1) == 0 ? YEL : BLK) : WHITE;
                } else if (v >= corrV && u < div2) {
                    top = (u == div1 + 1 || u == div2 - 1 || v == nv1 - 1) ? ACCENT : DARK;
                } else if (v >= corrV) {
                    top = (u == div2 + 1 || u == nu1 - 1 || v == nv1 - 1) ? ACCENT : FLOOR;
                } else if (u < div1) {
                    top = ACCENT_DEEP; // Submariner Command Briefing Room floor
                } else {
                    top = (v == nv0 + 4 && Math.floorMod(u, 4) == 0) ? YEL : FLOOR;
                }
                setAbs(lv, x, deckY, z, top);
            }
        }

        // 2. Outer steel-truss high-bay shell, clerestory glass & roof trusses
        for (int u = nu0; u <= nu1; u++) {
            for (int v = nv0; v <= nv1; v++) {
                boolean wallU = u == nu0 || u == nu1, wallV = v == nv0 || v == nv1;
                if (wallU || wallV) {
                    boolean pil = (wallU && wallV) || (wallV ? Math.floorMod(u - nu0, 6) == 0 : Math.floorMod(v - nv0, 6) == 0);
                    for (int y = 1; y <= HH; y++) {
                        BlockState bs = pil ? STEEL
                                : y <= 2 ? DARK
                                : y == 3 ? ACCENT
                                : (y >= 13 && y <= 15) ? TINT
                                : (y == HH ? STEEL : LGC);
                        setLocal(lv, d, deckY, u, v, y, bs);
                    }
                }
                boolean skylight = Math.floorMod(u - nu0, 12) >= 4 && Math.floorMod(u - nu0, 12) <= 7 && v >= nv0 + 6 && v <= nv1 - 6;
                setLocal(lv, d, deckY, u, v, HH + 1, skylight ? TINT : (Math.floorMod(u - nu0, 6) == 0 ? STEEL : GC));
            }
        }
        // Main heavy blast doorway facing the shipyard apron / Hull Hall (v = nv0)
        fillLocal(lv, d, deckY, midU - 4, nv0, 1, midU + 4, nv0, 9, AIR);
        for (int y = 1; y <= 9; y++) {
            BlockState hz = (y & 1) == 0 ? YEL : BLK;
            setLocal(lv, d, deckY, midU - 5, nv0, y, hz);
            setLocal(lv, d, deckY, midU + 5, nv0, y, hz);
        }
        fillLocal(lv, d, deckY, midU - 5, nv0, 10, midU + 5, nv0, 10, STEEL);

        // 3. Overhead Steel Roof Trusses, Glowing High-Bay Lighting & Full-Span Bridge Crane
        for (int u = nu0 + 6; u <= nu1 - 6; u += 6) {
            fillLocal(lv, d, deckY, u, nv0 + 1, HH, u, nv1 - 1, HH, STEEL);
        }
        for (int u = nu0 + 5; u <= nu1 - 5; u += 8) {
            for (int v = nv0 + 5; v <= nv1 - 5; v += 8) {
                setLocal(lv, d, deckY, u, v, HH - 1, LANTERN);
            }
        }
        // Overhead bridge crane spanning the full hall at u = midU - 1..midU + 1, y = 15..16
        fillLocal(lv, d, deckY, nu0 + 1, nv0 + 1, 14, nu1 - 1, nv0 + 1, 14, STEEL);
        fillLocal(lv, d, deckY, nu0 + 1, nv1 - 1, 14, nu1 - 1, nv1 - 1, 14, STEEL);
        fillLocal(lv, d, deckY, midU - 1, nv0 + 1, 15, midU + 1, nv1 - 1, 16, YEL);
        fillLocal(lv, d, deckY, midU - 1, nv0 + 18, 13, midU + 1, nv0 + 20, 14, BLK);
        fillLocal(lv, d, deckY, midU, nv0 + 19, 10, midU, nv0 + 19, 12, Blocks.CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        setLocal(lv, d, deckY, midU, nv0 + 19, 9, Blocks.HOPPER.defaultBlockState());

        // 4. Internal Room Partitions (3 Specialized Nuclear Bays)
        // Front corridor wall (v = corrV)
        for (int u = nu0 + 1; u <= nu1 - 1; u++) {
            for (int y = 1; y <= 11; y++) {
                boolean isReactorSide = u < div1;
                BlockState w = y <= 2 ? (isReactorSide ? ((u & 1) == 0 ? YEL : BLK) : DARK)
                        : (y >= 4 && y <= 7) ? GLASS
                        : (y == 11 ? STEEL : (isReactorSide ? WHITE : LGC));
                setLocal(lv, d, deckY, u, corrV, y, w);
            }
        }
        // Dividing walls between Reactor Clean Room | Anechoic Bay | Propulsor Lab
        for (int divU : new int[]{div1, div2}) {
            for (int v = corrV; v <= nv1 - 1; v++) {
                for (int y = 1; y <= 11; y++) {
                    BlockState w = y <= 2 ? (divU == div1 ? (((v + y) & 1) == 0 ? YEL : BLK) : DARK)
                            : (y >= 5 && y <= 8 && v > corrV + 3 && v < nv1 - 3) ? GLASS
                            : (y == 11 ? STEEL : (divU == div1 ? WHITE : GC));
                    setLocal(lv, d, deckY, divU, v, y, w);
                }
            }
        }
        // Wide doorways into each of the 3 specialized machine bays
        fillLocal(lv, d, deckY, nu0 + 6, corrV, 1, nu0 + 10, corrV, 6, AIR);   // Reactor Clean Room airlock
        fillLocal(lv, d, deckY, nu0 + 22, corrV, 1, nu0 + 26, corrV, 6, AIR);  // Anechoic Autoclave Bay
        fillLocal(lv, d, deckY, nu0 + 38, corrV, 1, nu0 + 42, corrV, 6, AIR);  // Propulsor & Sonar Lab

        // 5. Radiation-Shielded Reactor Clean Room: 2nd-Floor Glass Viewing Gallery (y = 7..11, v = corrV+1..corrV+4)
        for (int u = nu0 + 1; u <= div1 - 1; u++) {
            for (int v = corrV + 1; v <= corrV + 4; v++) {
                setLocal(lv, d, deckY, u, v, 7, DARK);
                if (v == corrV + 4) {
                    setLocal(lv, d, deckY, u, v, 8, WHITE);
                    setLocal(lv, d, deckY, u, v, 9, GLASS);
                    setLocal(lv, d, deckY, u, v, 10, GLASS);
                }
            }
        }
        // Ladder access up to viewing gallery
        for (int y = 1; y <= 7; y++) {
            setLocal(lv, d, deckY, nu0 + 2, corrV + 1, y, Blocks.LADDER.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, d.w(0, 1)));
        }
        setLocal(lv, d, deckY, nu0 + 2, corrV + 1, 7, AIR);
        setLocal(lv, d, deckY, nu0 + 8, corrV + 2, 8, Blocks.LECTERN.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, d.w(0, 1)));
        setLocal(lv, d, deckY, nu0 + 5, corrV + 2, 10, LANTERN);
        setLocal(lv, d, deckY, nu0 + 11, corrV + 2, 10, LANTERN);

        // 6. Marked Machine Pads inside the 3 Bays (keep floor clear at y >= 1 for Auto-Install!)
        markSubMachinePad(lv, d, deckY, nu0 + 4, nu0 + 12, nv0 + 16, nv0 + 24, YEL, WHITE);
        markSubMachinePad(lv, d, deckY, nu0 + 20, nu0 + 28, nv0 + 16, nv0 + 24, ACCENT, DARK);
        markSubMachinePad(lv, d, deckY, nu0 + 36, nu0 + 43, nv0 + 16, nv0 + 24, ACCENT, FLOOR);

        // Back-wall workbenches, chests & cleanroom instruments (v = nv1 - 2, well clear of machine pads)
        for (int u : new int[]{nu0 + 4, nu0 + 8, nu0 + 12, nu0 + 20, nu0 + 24, nu0 + 28, nu0 + 36, nu0 + 40, nu0 + 44}) {
            setLocal(lv, d, deckY, u, nv1 - 2, 1, Blocks.CHEST.defaultBlockState());
            setLocal(lv, d, deckY, u + 1, nv1 - 2, 1, Blocks.SMITHING_TABLE.defaultBlockState());
        }

        // 7. Submariner Command Briefing Room (front-left: u = nu0+1..div1-1, v = nv0+1..corrV-1)
        for (int v = nv0 + 1; v <= corrV - 1; v++) {
            for (int y = 1; y <= 6; y++) {
                setLocal(lv, d, deckY, div1, v, y, y <= 2 ? DARK : y <= 4 ? GLASS : STEEL);
            }
        }
        fillLocal(lv, d, deckY, div1, nv0 + 4, 1, div1, nv0 + 6, 3, AIR); // briefing room entry door
        fillLocal(lv, d, deckY, nu0 + 1, nv0 + 1, 6, div1 - 1, corrV - 1, 6, DARK);
        setLocal(lv, d, deckY, nu0 + 5, nv0 + 4, 5, LANTERN);
        setLocal(lv, d, deckY, nu0 + 11, nv0 + 4, 5, LANTERN);
        // Tactical Submarine Plotting Table & Consoles
        fillLocal(lv, d, deckY, nu0 + 6, nv0 + 3, 1, nu0 + 10, nv0 + 5, 1, Blocks.DARK_PRISMARINE.defaultBlockState());
        setLocal(lv, d, deckY, nu0 + 8, nv0 + 4, 2, Blocks.LECTERN.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, d.dir));
        placeAirProp(lv, d.at(nu0 + 3, nv0 + 3, deckY + 1), AirDefBlocks.STATION.get(), d.w(1, 0), builder);
        placeAirProp(lv, d.at(nu0 + 3, nv0 + 6, deckY + 1), AirDefBlocks.CABINET.get(), d.w(1, 0), builder);

        // Front-right Nuclear Logistics & Security Desk (u = div2+2..nu1-1, v = nv0+1..corrV-1)
        for (int u = div2 + 3; u <= nu1 - 3; u += 3) {
            setLocal(lv, d, deckY, u, nv0 + 2, 1, Blocks.CHEST.defaultBlockState());
            setLocal(lv, d, deckY, u + 1, nv0 + 2, 1, Blocks.BARREL.defaultBlockState());
        }

        // 8. Perimeter High-Security Iron-Bar Fence & Corner Floodlight Masts (2 blocks outside walls)
        int fu0 = nu0 - 2, fu1 = nu1 + 2, fv0 = nv0 - 2, fv1 = nv1 + 2;
        for (int u = fu0; u <= fu1; u++) {
            for (int v : new int[]{fv0, fv1}) {
                if (v == fv0 && Math.abs(u - midU) <= 5) continue; // security vehicle entrance gap
                boolean post = u == fu0 || u == fu1 || Math.floorMod(u - fu0, 6) == 0;
                for (int y = 1; y <= 4; y++) setLocal(lv, d, deckY, u, v, y, post ? STEEL : BARS);
            }
        }
        for (int v = fv0 + 1; v <= fv1 - 1; v++) {
            for (int u : new int[]{fu0, fu1}) {
                boolean post = Math.floorMod(v - fv0, 6) == 0;
                for (int y = 1; y <= 4; y++) setLocal(lv, d, deckY, u, v, y, post ? STEEL : BARS);
            }
        }
        for (int u : new int[]{fu0, fu1}) {
            for (int v : new int[]{fv0, fv1}) {
                fillLocal(lv, d, deckY, u, v, 5, u, v, 9, STEEL);
                setLocal(lv, d, deckY, u, v, 10, LANTERN);
            }
        }

        return d.at(midU, nv0 + 5, deckY + 1);
    }

    private static void markSubMachinePad(ServerLevel lv, DockDef d, int deckY, int u0, int u1, int v0, int v1, BlockState border, BlockState fill) {
        for (int u = u0; u <= u1; u++) {
            for (int v = v0; v <= v1; v++) {
                boolean edge = u == u0 || u == u1 || v == v0 || v == v1;
                setLocal(lv, d, deckY, u, v, 0, edge ? border : fill);
            }
        }
    }

    private static void placeAirProp(ServerLevel lv, BlockPos pos, net.indcomplex.airdef.AirBigBlock block, Direction facing, @Nullable ServerPlayer by) {
        if (!ChunkGate.has(lv, pos)) return;
        for (BlockPos c : block.cells(pos, facing)) {
            if (!lv.isOutsideBuildHeight(c) && ChunkGate.has(lv, c)) lv.setBlock(c, Blocks.AIR.defaultBlockState(), F);
        }
        BlockState st = block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
        lv.setBlock(pos, st, 3);
        block.setPlacedBy(lv, pos, st, by, ItemStack.EMPTY);
    }

    private static void placeById(ServerLevel lv, BlockPos pos, String id, Direction facing) {
        var b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id));
        if (b.isEmpty()) return;
        BlockState st = b.get().defaultBlockState();
        if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        setAbs(lv, pos.getX(), pos.getY(), pos.getZ(), st);
    }

    private static BlockState steel() {
        try { return net.indcomplex.material.Materials.BLOCK.get(net.indcomplex.material.Metal.STEEL).get().defaultBlockState(); }
        catch (Throwable t) { return Blocks.IRON_BLOCK.defaultBlockState(); }
    }

    static void setAbs(ServerLevel lv, int x, int y, int z, BlockState st) {
        BlockPos p = new BlockPos(x, y, z);
        if (!lv.isOutsideBuildHeight(p) && ChunkGate.has(lv, p)) {
            lv.setBlock(p, st, F);
            if (buildOwner != null && lv.dimension() == net.minecraft.world.level.Level.OVERWORLD
                    && lv.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity) {
                if (!(st.getBlock() instanceof net.indcomplex.storage.StorageBlock sb) || sb.partOf(st) == 0)
                    net.indcomplex.orders.Sites.put(lv, p, buildOwner);
            }
        }
    }

    static void fillCol(ServerLevel lv, int x, int z, int y0, int y1, BlockState st) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int y = Math.max(lv.getMinBuildHeight(), y0); y <= Math.min(lv.getMaxBuildHeight() - 1, y1); y++) {
            mp.set(x, y, z);
            if (lv.getBlockState(mp) != st) lv.setBlock(mp, st, F);
        }
    }

    static void clearCol(ServerLevel lv, int x, int z, int y0, int y1) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int y = Math.max(lv.getMinBuildHeight(), y0); y <= Math.min(lv.getMaxBuildHeight() - 1, y1); y++) {
            mp.set(x, y, z);
            if (!lv.getBlockState(mp).isAir()) lv.setBlock(mp, Blocks.AIR.defaultBlockState(), F);
        }
    }

    private static void setLocal(ServerLevel lv, DockDef d, int deckY, int u, int v, int y, BlockState st) {
        BlockPos p = d.at(u, v, deckY + y);
        setAbs(lv, p.getX(), p.getY(), p.getZ(), st);
    }

    private static void fillLocal(ServerLevel lv, DockDef d, int deckY, int u0, int v0, int y0, int u1, int v1, int y1, BlockState st) {
        for (int u = Math.min(u0, u1); u <= Math.max(u0, u1); u++)
            for (int v = Math.min(v0, v1); v <= Math.max(v0, v1); v++)
                for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                    setLocal(lv, d, deckY, u, v, y, st);
    }

    private static void clearLocal(ServerLevel lv, DockDef d, int deckY, int u, int v, int y0, int y1) {
        for (int y = y0; y <= y1; y++) setLocal(lv, d, deckY, u, v, y, Blocks.AIR.defaultBlockState());
    }
}
