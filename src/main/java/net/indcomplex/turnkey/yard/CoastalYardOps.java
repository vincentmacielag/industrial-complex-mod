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
import net.indcomplex.airdef.AirBigBlock;
import net.indcomplex.airdef.AirDefBlocks;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Money;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.naval.CoastalAsmBE;
import net.indcomplex.naval.CoastalAsmBlock;
import net.indcomplex.naval.CoastalDefense;
import net.indcomplex.naval.HeavyNavalRadarBE;
import net.indcomplex.naval.HeavyNavalRadarBlock;
import net.indcomplex.people.People;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.shipyard.Warships;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Turnkey operations on an existing player Coastal Shipyard:
 *  - Step 3: 1-Click Buy & Auto-Install Equipment into predesigned optimized machine pads
 *  - Step 4: 1-Click Buy & Install Defenses onto allocated coastal defense pads
 *  - Step 5: 1-Click Hire Shipyard Crew, Naval Station Operators & Facility Security Guards
 */
public final class CoastalYardOps {
    private CoastalYardOps() {}

    public record OpResult(boolean ok, String message) {}

    public static boolean canManage(ServerPlayer p, CoastalYardData.Entry e) {
        return e != null && (p.getUUID().equals(e.owner) || (!e.biz.isEmpty() && Business.isMember(e.biz, p.getUUID())));
    }

    // ------------------------------------------------------------------ Step 3: Predesigned Equipment Pads

    public enum EquipSlot {
        YARD_GANTRY("yard_gantry", "Heavy Gantry Crane", MachineType.YARD_GANTRY, 850_000L, null,
                "Drydock Apron Pad — required for all warship construction stages"),
        SECTION_LINE("section_line", "Section Welding Line", MachineType.SECTION_LINE, 480_000L, null,
                "Hull Fabrication Bay 1 — welds warship hull sections (required for Stage 2)"),
        WELD_CELL("weld_cell", "Robot Welding Cell", MachineType.WELD_CELL, 65_000L, null,
                "Hull Fabrication Bay 2 — high-speed automated frame & plate welding"),
        FITTING_BAY("fitting_bay", "Weapons & Radar Fitting Bay", MachineType.FITTING_BAY, 1_250_000L, CoastalYardBuilder.Wing.MANUFACTURING,
                "Manufacturing Wing Bay 1 — integrates Aegis radar, VLS cells & deck guns"),
        SMT_LINE("smt_line", "Electronics Assembly Line", MachineType.SMT_LINE, 120_000L, CoastalYardBuilder.Wing.MANUFACTURING,
                "Manufacturing Wing Bay 2 — builds combat computers & radar processors"),
        OPTICS_ROOM("optics_room", "Optics Clean Room", MachineType.OPTICS_CLEAN_ROOM, 160_000L, CoastalYardBuilder.Wing.MANUFACTURING,
                "Manufacturing Wing Bay 3 — builds naval fire-control optics & sensors"),
        GUN_BARREL_LINE("gun_barrel_line", "Gun Barrel Line", MachineType.GUN_BARREL_LINE, 110_000L, CoastalYardBuilder.Wing.MANUFACTURING,
                "Manufacturing Wing Bay 4 — precision barrels for deck guns & CIWS"),
        MARINE_REACTOR_CELL("marine_reactor_cell", "Marine Reactor Assembly Bay", MachineType.MARINE_REACTOR_CELL, 3_200_000L, CoastalYardBuilder.Wing.NUCLEAR_SUB_HALL,
                "Nuclear Sub Reactor Clean Room — builds Naval Pressurized-Water Reactor Cores"),
        ANECHOIC_HULL_BAY("anechoic_hull_bay", "Anechoic Pressure Hull Bay", MachineType.ANECHOIC_HULL_BAY, 2_400_000L, CoastalYardBuilder.Wing.NUCLEAR_SUB_HALL,
                "Nuclear Sub Autoclave Bay — builds HY-100 Pressure Hull Sections & Anechoic Tiles"),
        PROPULSOR_MILL("propulsor_mill", "Pump-Jet Propulsor Mill", MachineType.PROPULSOR_MILL, 1_850_000L, CoastalYardBuilder.Wing.NUCLEAR_SUB_HALL,
                "Nuclear Sub Propulsor & Sonar Lab — builds Pump-Jets, Bow Sonar & SLBM Tubes");

        public final String id, title, note;
        public final MachineType machine;
        public final long price;
        public final @Nullable CoastalYardBuilder.Wing requiredWing;
        public final boolean needsManufacturingWing;

        EquipSlot(String id, String title, MachineType machine, long price, @Nullable CoastalYardBuilder.Wing requiredWing, String note) {
            this.id = id; this.title = title; this.machine = machine; this.price = price;
            this.requiredWing = requiredWing;
            this.needsManufacturingWing = requiredWing == CoastalYardBuilder.Wing.MANUFACTURING;
            this.note = note;
        }

        public boolean unlocked(CoastalYardData.Entry e) {
            return requiredWing == null || requiredWing.has(e);
        }

        public String lockLabel() {
            if (requiredWing == null) return "";
            return requiredWing == CoastalYardBuilder.Wing.NUCLEAR_SUB_HALL ? "Needs Sub Complex" : "Needs Mfg Wing";
        }

        public static @Nullable EquipSlot of(String id) {
            for (EquipSlot s : values()) if (s.id.equalsIgnoreCase(id) || s.name().equalsIgnoreCase(id)) return s;
            return null;
        }

        /** Local {uMin, uMax, vMin, vMax} bounding pad strictly inside the shipyard apron or hall. */
        public int[] padBoxUV(DockDef d) {
            int hu0 = d.hallU0(), hv0 = d.hallV0();
            int[] wb = CoastalYardBuilder.weaponsHallBounds(d);
            int wu0 = wb[0], wv0 = wb[2];
            int[] nb = CoastalYardBuilder.nuclearSubHallBounds(d);
            int nu0 = nb[0], nv0 = nb[2];
            return switch (this) {
                case YARD_GANTRY -> new int[]{-46, -34, d.hw + 3, d.hw + 12};
                case SECTION_LINE -> new int[]{hu0 + 3, hu0 + 13, hv0 + 5, hv0 + 12};
                case WELD_CELL -> new int[]{hu0 + 16, hu0 + 23, hv0 + 5, hv0 + 11};
                case FITTING_BAY -> new int[]{wu0 + 3, wu0 + 11, wv0 + 4, wv0 + 10};
                case SMT_LINE -> new int[]{wu0 + 3, wu0 + 11, wv0 + 14, wv0 + 19};
                case OPTICS_ROOM -> new int[]{wu0 + 14, wu0 + 22, wv0 + 4, wv0 + 10};
                case GUN_BARREL_LINE -> new int[]{wu0 + 14, wu0 + 24, wv0 + 14, wv0 + 19};
                case MARINE_REACTOR_CELL -> new int[]{nu0 + 4, nu0 + 12, nv0 + 16, nv0 + 24};
                case ANECHOIC_HULL_BAY -> new int[]{nu0 + 20, nu0 + 28, nv0 + 16, nv0 + 24};
                case PROPULSOR_MILL -> new int[]{nu0 + 36, nu0 + 43, nv0 + 16, nv0 + 24};
            };
        }
    }

    /** Computes a rotation-safe controller origin so every Multiblock cell lies strictly inside [uMin..uMax] x [vMin..vMax]. */
    public static BlockPos equipOrigin(DockDef d, int deckY, EquipSlot slot) {
        int[] uv = slot.padBoxUV(d);
        Direction facing = d.w(0, -1); // face toward drydock apron
        List<BlockPos> rel = Multiblock.cells(BlockPos.ZERO, facing, slot.machine);
        int minU = Integer.MAX_VALUE, minV = Integer.MAX_VALUE;
        for (BlockPos p : rel) {
            int pu = p.getX() * d.dir.getStepX() + p.getZ() * d.dir.getStepZ();
            int pv = p.getX() * d.vdir.getStepX() + p.getZ() * d.vdir.getStepZ();
            if (pu < minU) minU = pu;
            if (pv < minV) minV = pv;
        }
        int u0 = uv[0] - minU;
        int v0 = uv[2] - minV;
        return d.at(u0, v0, deckY + 1);
    }

    public static OpResult installEquipment(ServerPlayer p, CoastalYardData.Entry e, EquipSlot slot, long shownPrice) {
        if (e == null || slot == null) return new OpResult(false, "Unknown shipyard or machine.");
        if (!canManage(p, e)) return new OpResult(false, "Only the shipyard owner or company member can install equipment.");
        if (!slot.unlocked(e)) {
            return new OpResult(false, slot.title + " requires the " + (slot.requiredWing != null ? slot.requiredWing.title : "required wing") + " first.");
        }
        if (e.installedEquip.contains(slot.id)) {
            return new OpResult(false, slot.title + " is already installed in its designated bay.");
        }
        if (shownPrice != slot.price) {
            return new OpResult(false, "The price is " + Money.fmt(slot.price) + ". Press again to confirm.");
        }
        Account paid = Account.charge(p, slot.price, "Install " + slot.title + " (" + e.name + ")");
        if (paid == null) return new OpResult(false, "You need " + Money.fmt(slot.price) + " (" + Business.payerName(p) + ").");

        ServerLevel lv = p.server.overworld();
        DockDef d = DockDef.get(e.id);
        if (d == null) { d = e.toDockDef(); DockDef.registerDynamic(d); }
        CoastalYardBuilder.loadComplexChunks(lv, d);

        try {
            Direction facing = d.w(0, -1);
            BlockPos origin = equipOrigin(d, d.deckY(lv), slot);
            boolean ok = DevCommands.place(lv, origin, facing, slot.machine);
            if (!ok) throw new IllegalStateException("Machine block not registered: " + slot.machine);
            if (lv.getBlockEntity(origin) instanceof ProductionMachineBlockEntity pmbe) {
                ShopRegistry.owner(lv, origin, p.getUUID());
                ShopRegistry.touchNow(pmbe);
            }
            e.installedEquip.add(slot.id);
            CoastalYardData.get(lv).setDirty();
            return new OpResult(true, "Installed " + slot.title + " at " + origin.toShortString() + " (" + Money.fmt(slot.price) + ").");
        } catch (Exception ex) {
            IndComplex.LOG.error("coastal_yard: installEquipment {} failed, refunding", slot.id, ex);
            paid.refund(p.server, slot.price, slot.title + " refund");
            return new OpResult(false, "Install failed: " + ex.getMessage() + ". Full refund issued.");
        }
    }

    // ------------------------------------------------------------------ Step 4: Allocated Coastal Defense Pads

    public enum DefenseSlot {
        LRASM_WEST("def_lrasm_w", "Western LRASM Anti-Ship Battery", CoastalDefense.WEST_ASM_PRICE, 4,
                "Seaward Battery Pad — 380m standalone / 520m radar-linked stealth anti-ship missiles"),
        NAVAL_RADAR("def_naval_radar", "Heavy Phased-Array Naval Radar", CoastalDefense.HEAVY_RADAR_PRICE, 4,
                "Coastal Radar Plinth — 520m sea-skimming detection & 250m datalink to launchers/ships"),
        PATRIOT("def_patriot", "Patriot Air Defense Battery", 1_300_000L, 6,
                "Perimeter SAM Pad 1 — 420m long-range air & missile defense battery"),
        ARRAY_RADAR("def_array_radar", "Phased-Array Air Defense Radar", 480_000L, 6,
                "Perimeter SAM Pad 2 — 640m long-range air search radar for Patriot battery"),
        CRAM_PIER("def_cram_pier", "CRAM Point-Defense Sentry (Pier)", 95_000L, 2,
                "Seaward Quay Mount — rapid-fire 20mm CIWS/point-defense covering harbor pier"),
        CRAM_GATE("def_cram_gate", "CRAM Point-Defense Sentry (Gate)", 95_000L, 2,
                "Landward Gate Mount — rapid-fire 20mm point-defense covering yard approach");

        public final String id, title, note;
        public final long price;
        public final int padRadius;

        DefenseSlot(String id, String title, long price, int padRadius, String note) {
            this.id = id; this.title = title; this.price = price; this.padRadius = padRadius; this.note = note;
        }

        public static @Nullable DefenseSlot of(String id) {
            for (DefenseSlot s : values()) if (s.id.equalsIgnoreCase(id) || s.name().equalsIgnoreCase(id)) return s;
            return null;
        }

        /** Center {u, v} of each allocated coastal defense pad around the yard perimeter (zero overlap for all sizes). */
        public int[] padCenterUV(DockDef d) {
            int hw = d.hw;
            return switch (this) {
                case LRASM_WEST -> new int[]{-84, -(hw + 20)};
                case NAVAL_RADAR -> new int[]{-8, -(hw + 28)};
                case PATRIOT -> new int[]{-50, -(hw + 20)};
                case ARRAY_RADAR -> new int[]{-68, -(hw + 20)};
                case CRAM_PIER -> new int[]{-4, -(hw + 9)};
                case CRAM_GATE -> new int[]{-4, hw + 18};
            };
        }
    }

    public static BlockPos defenseOrigin(DockDef d, int deckY, DefenseSlot slot) {
        int[] uv = slot.padCenterUV(d);
        BlockPos center = d.at(uv[0], uv[1], deckY + 1);
        if (slot == DefenseSlot.PATRIOT || slot == DefenseSlot.ARRAY_RADAR) {
            AirBigBlock blk = slot == DefenseSlot.PATRIOT ? AirDefBlocks.BATTERY.get() : AirDefBlocks.ARRAY.get();
            boolean ns = d.dir.getAxis() == Direction.Axis.Z;
            int nx = ns ? blk.w() : blk.d();
            int nz = ns ? blk.d() : blk.w();
            return center.offset(-nx / 2, 0, -nz / 2);
        }
        return center;
    }

    public static OpResult installDefense(ServerPlayer p, CoastalYardData.Entry e, DefenseSlot slot, long shownPrice) {
        if (e == null || slot == null) return new OpResult(false, "Unknown shipyard or defense system.");
        if (!canManage(p, e)) return new OpResult(false, "Only the shipyard owner or company member can install defenses.");
        if (e.installedDefenses.contains(slot.id)) return new OpResult(false, slot.title + " is already deployed on its allocated pad.");
        if (shownPrice != slot.price) return new OpResult(false, "The price is " + Money.fmt(slot.price) + ". Press again to confirm.");

        Account paid = Account.charge(p, slot.price, "Install " + slot.title + " (" + e.name + ")");
        if (paid == null) return new OpResult(false, "You need " + Money.fmt(slot.price) + " (" + Business.payerName(p) + ").");

        ServerLevel lv = p.server.overworld();
        DockDef d = DockDef.get(e.id);
        if (d == null) { d = e.toDockDef(); DockDef.registerDynamic(d); }
        CoastalYardBuilder.loadComplexChunks(lv, d);

        try {
            int deckY = d.deckY(lv);
            BlockPos origin = defenseOrigin(d, deckY, slot);
            Direction facing = d.dir;

            switch (slot) {
                case LRASM_WEST -> {
                    CoastalAsmBlock blk = CoastalDefense.COASTAL_ASM_LAUNCHER.get();
                    clearBox(lv, origin, 3, 4);
                    BlockState st = blk.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
                    lv.setBlock(origin, st, 3);
                    CoastalAsmBlock.fillParts(lv, origin, facing);
                    if (lv.getBlockEntity(origin) instanceof CoastalAsmBE be) {
                        be.owner = p.getUUID();
                        be.biz = e.biz == null ? "" : e.biz;
                        be.setChanged();
                    }
                }
                case NAVAL_RADAR -> {
                    HeavyNavalRadarBlock blk = CoastalDefense.HEAVY_NAVAL_RADAR.get();
                    clearBox(lv, origin, 3, 5);
                    BlockState st = blk.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
                    lv.setBlock(origin, st, 3);
                    HeavyNavalRadarBlock.fillParts(lv, origin);
                    if (lv.getBlockEntity(origin) instanceof HeavyNavalRadarBE be) {
                        be.owner = p.getUUID();
                        be.biz = e.biz == null ? "" : e.biz;
                        be.setChanged();
                    }
                }
                case PATRIOT, ARRAY_RADAR -> {
                    AirBigBlock blk = slot == DefenseSlot.PATRIOT ? AirDefBlocks.BATTERY.get() : AirDefBlocks.ARRAY.get();
                    for (BlockPos c : blk.cells(origin, facing)) {
                        if (ChunkGate.has(lv, c)) lv.setBlock(c, Blocks.AIR.defaultBlockState(), 2 | 16);
                    }
                    BlockState st = blk.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
                    lv.setBlock(origin, st, 3);
                    blk.setPlacedBy(lv, origin, st, p, ItemStack.EMPTY);
                }
                case CRAM_PIER, CRAM_GATE -> {
                    clearBox(lv, origin, 1, 3);
                    BlockState st = Sentry.CRAM.get().defaultBlockState();
                    lv.setBlock(origin, st, 3);
                    Sentry.CRAM.get().setPlacedBy(lv, origin, st, p, ItemStack.EMPTY);
                }
            }
            e.installedDefenses.add(slot.id);
            CoastalYardData.get(lv).setDirty();
            return new OpResult(true, "Deployed " + slot.title + " on allocated coastal pad at " + origin.toShortString() + ".");
        } catch (Exception ex) {
            IndComplex.LOG.error("coastal_yard: installDefense {} failed, refunding", slot.id, ex);
            paid.refund(p.server, slot.price, slot.title + " refund");
            return new OpResult(false, "Defense deployment failed: " + ex.getMessage() + ". Full refund issued.");
        }
    }

    private static void clearBox(ServerLevel lv, BlockPos center, int rad, int h) {
        for (int dx = -rad; dx <= rad; dx++) for (int dz = -rad; dz <= rad; dz++) for (int dy = 0; dy <= h; dy++) {
            BlockPos q = center.offset(dx, dy, dz);
            if (!lv.isOutsideBuildHeight(q) && ChunkGate.has(lv, q)) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
    }

    // ------------------------------------------------------------------ Step 5: Staff & Facility Security Hiring

    public enum StaffRole {
        SHIP_WELDER("ship_welder", "Shipyard Welder", 1_500L, 0, "Speeds up hull welding on the drydock slip"),
        NAVAL_WELDER("naval_welder", "Warship Hull Welder", Warships.TRADE_HIRE, Warships.TRADE_MAX, "Required for warship stages 1-2 (keel & hull)"),
        NAVAL_FITTER("naval_fitter", "Weapons & Ordnance Fitter", Warships.TRADE_HIRE, Warships.TRADE_MAX, "Required for warship stages 3 & 5 (fitting & trials)"),
        NAVAL_TECH("naval_technician", "Radar & Combat Systems Tech", Warships.TRADE_HIRE, Warships.TRADE_MAX, "Required for warship stage 4 (radar & combat systems)"),
        NUCLEAR_ENG("nuclear_eng", "Nuclear Reactor Engineer", 5_500L, Warships.TRADE_MAX, "Required for nuclear submarine Stage 3 (PWR reactor & propulsor)"),
        ACOUSTIC_TECH("acoustic_tech", "Acoustic Hull Specialist", 4_000L, Warships.TRADE_MAX, "Required for nuclear submarine Stage 2 (HY-100 hull & anechoic cladding)"),
        HARBOR_CREW("harbor_crew", "Harbor Logistics Sailor", 2_000L, 6, "Staffs the Naval Port Pier for fleet refueling & rearming"),
        CONTROL_OP("control_op", "Naval Station Operator", 3_000L, 4, "Mans the Naval Station Control Facility CIC & bridge"),
        SEC_GUARD("sec_guard", "Facility Security Guard", 4_500L, 8, "Armed security guard patrolling & defending the shipyard");

        public final String id, title, note;
        public final long fee;
        public final int defaultMax;

        StaffRole(String id, String title, long fee, int defaultMax, String note) {
            this.id = id; this.title = title; this.fee = fee; this.defaultMax = defaultMax; this.note = note;
        }

        public static @Nullable StaffRole of(String id) {
            for (StaffRole r : values()) if (r.id.equalsIgnoreCase(id) || r.name().equalsIgnoreCase(id)) return r;
            return null;
        }

        public int cap(DockDef d) {
            return this == SHIP_WELDER ? (d == null ? 6 : d.maxWelders) : defaultMax;
        }

        public int current(CoastalYardData.Entry e, @Nullable DockData.State ds) {
            return switch (this) {
                case SHIP_WELDER -> ds == null ? 0 : ds.welders;
                case NAVAL_WELDER, NAVAL_FITTER, NAVAL_TECH, NUCLEAR_ENG, ACOUSTIC_TECH -> ds == null ? 0 : ds.crew.getOrDefault(id, 0);
                case HARBOR_CREW -> e.harborCrew;
                case CONTROL_OP -> e.controlOperators;
                case SEC_GUARD -> e.securityGuards;
            };
        }
    }

    public static OpResult hireStaff(ServerPlayer p, CoastalYardData.Entry e, StaffRole role, long shownFee) {
        if (e == null || role == null) return new OpResult(false, "Unknown shipyard or staff role.");
        if (!canManage(p, e)) return new OpResult(false, "Only the shipyard owner or company member can hire staff.");
        if (role == StaffRole.HARBOR_CREW && !e.wingNavalPort) {
            return new OpResult(false, "Build the Naval Port & Fleet Harbor Wing first to hire harbor crew.");
        }
        if (role == StaffRole.CONTROL_OP && !e.wingNavalControl) {
            return new OpResult(false, "Build the Naval Station Control Facility first to hire station operators.");
        }
        if ((role == StaffRole.NUCLEAR_ENG || role == StaffRole.ACOUSTIC_TECH) && !e.wingNuclearSub) {
            return new OpResult(false, "Build the Nuclear Submarine Construction Complex first to hire " + role.title + "s.");
        }

        ServerLevel lv = p.server.overworld();
        DockDef d = DockDef.get(e.id);
        if (d == null) { d = e.toDockDef(); DockDef.registerDynamic(d); }
        DockData dd = DockData.get(lv);
        DockData.State ds = dd.st(e.id);

        int have = role.current(e, ds);
        int max = role.cap(d);
        if (have >= max) return new OpResult(false, role.title + " roster is full (" + have + "/" + max + ").");
        if (shownFee != role.fee) return new OpResult(false, "Hiring fee is " + Money.fmt(role.fee) + ". Press again to confirm.");

        Account paid = Account.charge(p, role.fee, "Hire " + role.title + " (" + e.name + ")");
        if (paid == null) return new OpResult(false, "You need " + Money.fmt(role.fee) + " (" + Business.payerName(p) + ").");

        CoastalYardBuilder.loadComplexChunks(lv, d);
        int deckY = d.deckY(lv);

        switch (role) {
            case SHIP_WELDER -> {
                ds.welders++;
                ds.owner = p.getUUID().toString();
                dd.setDirty();
            }
            case NAVAL_WELDER, NAVAL_FITTER, NAVAL_TECH -> {
                ds.crew.merge(role.id, 1, Integer::sum);
                ds.owner = p.getUUID().toString();
                dd.setDirty();
            }
            case NUCLEAR_ENG, ACOUSTIC_TECH -> {
                ds.crew.merge(role.id, 1, Integer::sum);
                ds.owner = p.getUUID().toString();
                dd.setDirty();
                int[] nb = CoastalYardBuilder.nuclearSubHallBounds(d);
                int cnt = ds.crew.getOrDefault(role.id, 1);
                int uOff = role == StaffRole.NUCLEAR_ENG ? 6 + (cnt % 4) * 2 : 20 + (cnt % 4) * 2;
                BlockPos at = d.at(nb[0] + uOff, nb[2] + 12, deckY + 1);
                spawnYardNpc(lv, at, e.nation, role == StaffRole.NUCLEAR_ENG ? "officer" : "worker", "indc_yard_nuc_" + e.id);
            }
            case HARBOR_CREW -> {
                e.harborCrew++;
                BlockPos at = d.at(4 + (e.harborCrew - 1) * 5, -(d.hw + 18), deckY + 1);
                spawnYardNpc(lv, at, e.nation, "worker", "indc_yard_harbor_" + e.id);
                CoastalYardData.get(lv).setDirty();
            }
            case CONTROL_OP -> {
                e.controlOperators++;
                int[] cb = CoastalYardBuilder.controlBounds(d);
                int midU = (cb[0] + cb[1]) / 2, midV = (cb[2] + cb[3]) / 2;
                int dy = e.controlOperators <= 2 ? 1 : 7;
                int dv = (e.controlOperators % 2 == 0) ? 2 : -2;
                BlockPos at = d.at(midU - 2, midV + dv, deckY + dy);
                spawnYardNpc(lv, at, e.nation, "officer", "indc_yard_ctrl_" + e.id);
                CoastalYardData.get(lv).setDirty();
            }
            case SEC_GUARD -> {
                e.securityGuards++;
                int idx = e.securityGuards - 1;
                int[][] posts = {
                        {-6, d.hw + 10}, {-6, -(d.hw + 12)}, {-28, d.hw + 10}, {-28, -(d.hw + 12)},
                        {-48, d.hw + 8}, {-48, -(d.hw + 10)}, {6, -(d.hw + 18)}, {18, -(d.hw + 18)}
                };
                int[] uv = posts[idx % posts.length];
                BlockPos at = d.at(uv[0], uv[1], deckY + 1);
                HiredGuard g = HiredGuard.create(lv, at, p.getUUID(), 1, null);
                if (g != null) {
                    g.addTag("indc_yard_guard_" + e.id);
                    g.order = HiredGuard.O_GUARD;
                }
                CoastalYardData.get(lv).setDirty();
            }
        }
        return new OpResult(true, "Hired " + role.title + " (" + (have + 1) + "/" + max + ") for " + Money.fmt(role.fee) + ".");
    }

    private static void spawnYardNpc(ServerLevel lv, BlockPos pos, String nation, String role, String tag) {
        if (!ChunkGate.has(lv, pos)) return;
        Entity e = Hooks.spawnNpc.spawn(lv, pos, "bayside_shipyard", role);
        if (e instanceof Mob m) {
            m.addTag(tag);
            m.setPersistenceRequired();
            m.setInvulnerable(true);
            People.look(m, nation == null ? "" : nation, role);
        }
    }
}
