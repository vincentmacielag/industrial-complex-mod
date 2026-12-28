/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.aegis;

import net.indcomplex.aegis.AegisConsoleBlock;
import net.indcomplex.aegis.AegisModule;
import net.indcomplex.aegis.AegisNetwork;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.UUID;

/**
 * Turnkey Aegis Ashore Coastal Defense Station Builder ($4,800,000).
 * Constructs:
 *  - Iconic octagonal SPY-6 Aegis Ashore Deckhouse (1,150-block sea & air SPY-6 phased-array radar + Aegis Console inside!)
 *  - Anti-Air Battery Concrete Pad (Mk 41 VLS Ashore SM-6 / Patriot cells)
 *  - Anti-Ship Battery Concrete Pad (LRASM / JASSM-ER coastal canister launchers)
 *  - Ground Defense Positions (CRAM / 50mm / Laser Sentry + armored ground vehicle guard pads)
 *  - Fortified Perimeter Wall & Main Gate
 * Automatically links into the owner's Aegis CEC Network!
 */
public final class AegisAshoreBuilder {
    private AegisAshoreBuilder() {}

    public static final int HALF = 20; // 41x41 compound footprint

    /** True if the claim borders coastal water (water block inside or within 48 blocks of the claim edges). */
    public static boolean isCoastal(ServerLevel lv, Claim c) {
        if (c == null) return false;
        int step = 8;
        for (int x = c.x0 - 48; x <= c.x1 + 48; x += step) {
            for (int z = c.z0 - 48; z <= c.z1 + 48; z += step) {
                if (!ChunkGate.hasBlock(lv, x, z)) continue;
                int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                BlockPos p = new BlockPos(x, Math.max(lv.getMinBuildHeight() + 1, y), z);
                if (lv.getFluidState(p).is(FluidTags.WATER) || lv.getFluidState(p.above()).is(FluidTags.WATER)) return true;
                if (lv.getFluidState(new BlockPos(x, lv.getSeaLevel() - 1, z)).is(FluidTags.WATER)) return true;
            }
        }
        return false;
    }

    /** Build an Aegis Ashore station on the owned deed the player is currently standing on. */
    public static String buildAtStandingClaim(ServerLevel lv, ServerPlayer sp, boolean requireCoastal) {
        Claim standing = null;
        for (Claim c : PropertyData.get(lv).deeds) {
            if (c.isMember(sp.getUUID()) && c.contains(sp.getBlockX(), sp.getBlockZ())) { standing = c; break; }
        }
        if (standing == null) {
            return "Stand on an owned coastal land deed (at least 48x48) to build an Aegis Ashore Station.";
        }
        return buildOnClaim(lv, sp, standing, requireCoastal, true);
    }

    /** Build an Aegis Ashore station on a specific owned Claim. */
    public static String buildOnClaim(ServerLevel lv, ServerPlayer sp, Claim claim, boolean requireCoastal, boolean chargeFunds) {
        if (claim == null || !claim.isMember(sp.getUUID())) return "You do not own that land claim.";
        int w = claim.x1 - claim.x0 + 1, d = claim.z1 - claim.z0 + 1;
        if (w < HALF * 2 + 2 || d < HALF * 2 + 2) {
            return "Land plot is too small (" + w + "x" + d + "). Aegis Ashore needs at least 42x42 blocks.";
        }
        if (requireCoastal && !isCoastal(lv, claim)) {
            return "Aegis Ashore must be built on coastal land (water within 48 blocks of your claim).";
        }
        AegisAshoreData data = AegisAshoreData.get(lv.getServer());
        if (data.byClaim(claim.id) != null) {
            return "This land already has an Aegis Ashore Coastal Defense Station.";
        }

        int cx = (claim.x0 + claim.x1) / 2;
        int cz = (claim.z0 + claim.z1) / 2;
        loadFootprint(lv, cx, cz);
        if (!ChunkGate.hasBlock(lv, cx, cz)) {
            return "Move closer to the center of your coastal plot so the land is loaded.";
        }
        int baseY = Math.max(lv.getSeaLevel() + 1, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz));
        String blocked = obstruction(lv, claim, cx, baseY, cz);
        if (blocked != null) return blocked;
        BlockPos origin = new BlockPos(cx, baseY, cz);

        String company = Business.payerOf(sp);
        if (chargeFunds) {
            Account paid = Account.charge(sp, AegisAshoreModule.COST, "Aegis Ashore Coastal Defense Station");
            if (paid == null) {
                return "Not enough funds. Aegis Ashore costs " + Money.fmt(AegisAshoreModule.COST) + ".";
            }
            company = paid.bizId();
        }

        AegisAshoreData.Station st = construct(lv, origin, sp.getUUID(), company, "player", claim.id,
                "Aegis Ashore #" + (data.stations.size() + 1));
        data.add(st);
        AegisNetwork.refreshSensors(lv);
        return "Built " + st.name + " at " + origin.getX() + ", " + origin.getZ()
                + " (SPY-6 1150m radar + Mk 41 VLS + LRASM/JASSM pads + Ground Defense). Linked to Aegis CEC!";
    }

    /** Loads every chunk intersecting the 41x41 compound footprint so remote/edge builds never slice the station. */
    private static void loadFootprint(ServerLevel lv, int ox, int oz) {
        int y = lv.getSeaLevel();
        for (int cx = (ox - HALF) >> 4; cx <= (ox + HALF) >> 4; cx++) {
            for (int cz = (oz - HALF) >> 4; cz <= (oz + HALF) >> 4; cz++) {
                ChunkGate.loadBriefly(lv, new BlockPos((cx << 4) + 8, y, (cz << 4) + 8));
            }
        }
    }

    /** Refuses to overwrite existing buildings, active orders, machines, chests, or other block entities in the 41x41 footprint. */
    private static String obstruction(ServerLevel lv, Claim claim, int ox, int oy, int oz) {
        int x0 = ox - HALF, x1 = ox + HALF, z0 = oz - HALF, z1 = oz + HALF;
        for (var s : net.indcomplex.construct.ConstructData.get(lv).sites.values()) {
            if (s.x1b >= x0 && s.x0b <= x1 && s.z1b >= z0 && s.z0b <= z1) {
                return "Cannot build Aegis Ashore here: an existing building stands in the 41x41 footprint.";
            }
        }
        String taken = net.indcomplex.campus.Campus.spotTaken(lv, x0, z0, x1, z1);
        if (taken != null) return "Cannot build Aegis Ashore here: " + taken;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                var chunk = lv.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockPos q : chunk.getBlockEntitiesPos()) {
                    if (q.getX() < x0 || q.getX() > x1 || q.getZ() < z0 || q.getZ() > z1) continue;
                    if (q.getY() < oy - 2 || q.getY() > oy + 18) continue;
                    if (claim != null && (claim.signs.contains(q.asLong()) || claim.signPos == q.asLong())) continue;
                    var be = chunk.getBlockEntity(q);
                    if (be == null || be instanceof net.minecraft.world.RandomizableContainer r && r.getLootTable() != null) continue;
                    return "Cannot build Aegis Ashore here: " + be.getBlockState().getBlock().getName().getString()
                            + " stands at " + q.toShortString() + ". Clear the 41x41 center or pick an empty coastal claim.";
                }
            }
        }
        return null;
    }

    /** Physically constructs the Aegis Ashore compound in the world and returns its Station record. */
    public static AegisAshoreData.Station construct(ServerLevel lv, BlockPos origin, UUID owner, String company,
                                                    String faction, int claimId, String name) {
        int ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
        loadFootprint(lv, ox, oz);
        BlockState concrete = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        BlockState darkConc = Blocks.GRAY_CONCRETE.defaultBlockState();
        BlockState tarmac = Blocks.BLACK_CONCRETE.defaultBlockState();
        BlockState wallBlock = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState slabTop = Blocks.STONE_BRICK_SLAB.defaultBlockState();
        BlockState arrayFace = Blocks.DARK_PRISMARINE.defaultBlockState();
        BlockState glow = Blocks.SEA_LANTERN.defaultBlockState();
        BlockState iron = Blocks.IRON_BLOCK.defaultBlockState();
        BlockState bars = Blocks.IRON_BARS.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        // 1. Level concrete foundation pad & clear headspace (41x41)
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int dx = -HALF; dx <= HALF; dx++) {
            for (int dz = -HALF; dz <= HALF; dz++) {
                if (!ChunkGate.hasBlock(lv, ox + dx, oz + dz)) continue;
                boolean edge = Math.abs(dx) == HALF || Math.abs(dz) == HALF;
                lv.setBlock(mp.set(ox + dx, oy - 1, oz + dz), darkConc, 2);
                lv.setBlock(mp.set(ox + dx, oy, oz + dz), edge ? wallBlock : concrete, 2);
                for (int dy = 1; dy <= 16; dy++) {
                    lv.setBlock(mp.set(ox + dx, oy + dy, oz + dz), air, 2);
                }
            }
        }

        // 2. Fortified Perimeter Wall (height 4) + Main North Gate + 4 Corner Guard Towers
        for (int d = -HALF; d <= HALF; d++) {
            for (int dy = 1; dy <= 4; dy++) {
                // North wall with 7-block vehicle gate
                if (Math.abs(d) > 3) setSafe(lv, ox + d, oy + dy, oz - HALF, dy == 4 ? slabTop : wallBlock);
                else if (dy == 4) setSafe(lv, ox + d, oy + dy, oz - HALF, darkConc); // gate lintel
                // South, West, East walls
                setSafe(lv, ox + d, oy + dy, oz + HALF, dy == 4 ? slabTop : wallBlock);
                setSafe(lv, ox - HALF, oy + dy, oz + d, dy == 4 ? slabTop : wallBlock);
                setSafe(lv, ox + HALF, oy + dy, oz + d, dy == 4 ? slabTop : wallBlock);
            }
        }
        // Corner towers
        for (int sx : new int[]{-HALF + 2, HALF - 2}) {
            for (int sz : new int[]{-HALF + 2, HALF - 2}) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 1; dy <= 6; dy++) {
                        boolean shell = Math.abs(dx) == 1 || Math.abs(dz) == 1 || dy == 6;
                        if (shell) setSafe(lv, ox + sx + dx, oy + dy, oz + sz + dz, dy == 5 ? bars : darkConc);
                    }
                }
            }
        }

        // 3. Iconic Octagonal SPY-6 Aegis Ashore Deckhouse (center: radius 6, height 11 + radar mast to +15)
        for (int dy = 1; dy <= 11; dy++) {
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    int manh = Math.abs(dx) + Math.abs(dz);
                    if (manh > 9) continue; // octagonal corners cut off
                    boolean outer = Math.abs(dx) == 6 || Math.abs(dz) == 6 || manh == 9;
                    boolean roof = dy == 11;
                    boolean door = dz == -6 && Math.abs(dx) <= 1 && dy <= 3;
                    if (door) {
                        setSafe(lv, ox + dx, oy + dy, oz + dz, air);
                        continue;
                    }
                    if (roof) {
                        setSafe(lv, ox + dx, oy + dy, oz + dz, darkConc);
                    } else if (outer) {
                        // 4 canted SPY-6 phased-array panels at heights 6..9 on N/S/E/W faces!
                        boolean spyPanel = dy >= 6 && dy <= 9 && (
                                (Math.abs(dz) == 6 && Math.abs(dx) <= 2) || (Math.abs(dx) == 6 && Math.abs(dz) <= 2));
                        BlockState bs = spyPanel ? ((dx + dz + dy) % 2 == 0 ? arrayFace : glow) : concrete;
                        setSafe(lv, ox + dx, oy + dy, oz + dz, bs);
                    } else if (dy == 5) {
                        setSafe(lv, ox + dx, oy + dy, oz + dz, darkConc); // second deck floor
                    }
                }
            }
        }
        // SPY-6 Rooftop mast & comms spire
        for (int dy = 12; dy <= 16; dy++) {
            setSafe(lv, ox, oy + dy, oz, dy == 16 ? glow : iron);
            if (dy == 14) {
                setSafe(lv, ox - 1, oy + dy, oz, bars);
                setSafe(lv, ox + 1, oy + dy, oz, bars);
                setSafe(lv, ox, oy + dy, oz - 1, bars);
                setSafe(lv, ox, oy + dy, oz + 1, bars);
            }
        }
        // Interior CIC room lighting + Aegis Console Block
        setSafe(lv, ox - 2, oy + 4, oz, glow);
        setSafe(lv, ox + 2, oy + 4, oz, glow);
        BlockPos consolePos = new BlockPos(ox, oy + 1, oz + 1);
        setSafe(lv, consolePos.getX(), consolePos.getY(), consolePos.getZ(),
                AegisModule.AEGIS_CONSOLE.get().defaultBlockState().setValue(AegisConsoleBlock.FACING, Direction.NORTH));

        // 4. Anti-Air Battery Concrete Pad (West side: ox - 13, oz) — 16-cell Mk 41 VLS Ashore
        BlockPos aaPad = new BlockPos(ox - 13, oy + 1, oz);
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            setSafe(lv, aaPad.getX() + dx, oy, aaPad.getZ() + dz, tarmac);
            if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) {
                boolean hatch = (dx % 2 == 0) && (dz % 2 == 0);
                setSafe(lv, aaPad.getX() + dx, oy + 1, aaPad.getZ() + dz, hatch ? iron : darkConc);
            }
        }

        // 5. Anti-Ship Battery Concrete Pad (East side: ox + 13, oz) — Coastal LRASM / JASSM Launcher Rails
        BlockPos asmPad = new BlockPos(ox + 13, oy + 1, oz);
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            setSafe(lv, asmPad.getX() + dx, oy, asmPad.getZ() + dz, tarmac);
        }
        for (int lx : new int[]{-2, 2}) {
            setSafe(lv, asmPad.getX() + lx, oy + 1, asmPad.getZ() + 1, darkConc);
            setSafe(lv, asmPad.getX() + lx, oy + 2, asmPad.getZ(), iron);
            setSafe(lv, asmPad.getX() + lx, oy + 3, asmPad.getZ() - 1, iron);
        }

        // 6. Ground Defense Positions (North courtyard near gate: ox, oz - 13) — CRAM / Laser / Armored Vehicle Pad
        BlockPos groundPad = new BlockPos(ox, oy + 1, oz - 13);
        for (int dx = -5; dx <= 5; dx++) for (int dz = -3; dz <= 3; dz++) {
            setSafe(lv, groundPad.getX() + dx, oy, groundPad.getZ() + dz, tarmac);
        }
        // Fortified sandbag/concrete defense bunkers flanking gate
        for (int gx : new int[]{-7, 7}) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                setSafe(lv, ox + gx + dx, oy + 1, oz - 14 + dz, wallBlock);
            }
            setSafe(lv, ox + gx, oy + 2, oz - 14, glow);
        }

        AegisAshoreData.Station st = new AegisAshoreData.Station();
        st.id = "ashore_" + origin.getX() + "_" + origin.getZ();
        st.name = name;
        st.owner = owner;
        st.company = company == null ? "" : company;
        st.faction = faction == null ? "player" : faction;
        st.claimId = claimId;
        st.origin = origin;
        st.deckhousePos = origin;
        st.consolePos = consolePos;
        st.aaPadPos = aaPad;
        st.asmPadPos = asmPad;
        st.groundPadPos = groundPad;
        st.builtDay = Bank.day(lv.getServer());
        return st;
    }

    private static void setSafe(ServerLevel lv, int x, int y, int z, BlockState state) {
        if (ChunkGate.hasBlock(lv, x, z)) lv.setBlock(new BlockPos(x, y, z), state, 2);
    }

    /** Reload Aegis Ashore VLS/LRASM/JASSM magazines (charges per missile or free in creative). */
    public static String reloadStation(ServerLevel lv, ServerPlayer sp, String stationId) {
        AegisAshoreData data = AegisAshoreData.get(lv.getServer());
        AegisAshoreData.Station st = data.stations.get(stationId);
        if (st == null) return "Aegis Ashore station not found.";
        if (st.owner != null && !st.owner.equals(sp.getUUID()) && !Business.isMember(st.company, sp.getUUID())) {
            return "You do not control this Aegis Ashore station.";
        }
        int needSm6 = Math.max(0, AegisAshoreData.MAX_SM6 - st.sm6Ammo);
        int needLrasm = Math.max(0, AegisAshoreData.MAX_LRASM - st.lrasmAmmo);
        int needJassm = Math.max(0, AegisAshoreData.MAX_JASSM - st.jassmAmmo);
        if (needSm6 + needLrasm + needJassm == 0) return st.name + " magazines are already full.";
        long cost = needSm6 * 4_500L + needLrasm * 18_500L + needJassm * 16_500L;
        if (!sp.getAbilities().instabuild && Account.charge(sp, cost, "Aegis Ashore magazine reload") == null) {
            return "Need " + Money.fmt(cost) + " to restock " + st.name + ".";
        }
        st.sm6Ammo = AegisAshoreData.MAX_SM6;
        st.lrasmAmmo = AegisAshoreData.MAX_LRASM;
        st.jassmAmmo = AegisAshoreData.MAX_JASSM;
        data.setDirty();
        AegisNetwork.refreshSensors(lv);
        return "Restocked " + st.name + " (32 SM-6, 16 LRASM, 12 JASSM-ER)" + (sp.getAbilities().instabuild ? "." : " for " + Money.fmt(cost) + ".");
    }
}
