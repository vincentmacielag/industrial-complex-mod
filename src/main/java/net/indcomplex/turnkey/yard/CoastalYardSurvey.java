/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.yard;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shipyard.DockDef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Validates ANY owned coastline for building a Player Coastal Shipyard & Naval Port Complex:
 *  - Player must own (or be a member of) the coastline claim; refuses unowned/foreign/protected land.
 *  - Finds the shoreline edge and verifies open deep water seaward (rejects inland sites & shallow ponds).
 *  - Verifies buildable onshore ground without steep cliffs or overlap with existing shipyards/foreign claims.
 */
public final class CoastalYardSurvey {
    private CoastalYardSurvey() {}

    public enum Tier {
        SMALL("small", "Small Patrol Yard & Naval Pier", 2_500_000L,
                "Builds Patrol Boats, Gunboats, Harbor Tugs & Coasters + Naval Fleet Pier"),
        MEDIUM("medium", "Destroyer / Frigate Naval Shipyard", 8_500_000L,
                "Builds Warden Frigates, Freighters, Ferries & Supply Vessels + Hull/Weapons Halls & Port"),
        LARGE("large", "Fleet Drydock & Naval Port Complex", 16_000_000L,
                "Builds Alessandri Destroyers, Frigates, Corvettes & Tankers + Full Naval Base Complex");

        public final String size;
        public final String title;
        public final long price;
        public final String summary;

        Tier(String size, String title, long price, String summary) {
            this.size = size; this.title = title; this.price = price; this.summary = summary;
        }

        public static Tier of(String id) {
            for (Tier t : values()) if (t.size.equalsIgnoreCase(id) || t.name().equalsIgnoreCase(id)) return t;
            return SMALL;
        }

        public int basinLen() { return DockDef.SIZES.get(size)[0]; }
        public int basinHalfW() { return DockDef.SIZES.get(size)[1]; }
        public int hallLen() { return DockDef.SIZES.get(size)[2]; }
        public int hallW() { return DockDef.SIZES.get(size)[3]; }
        public int maxWelders() { return DockDef.SIZES.get(size)[4]; }
    }

    public record Result(
            boolean ok,
            String reason,
            Tier tier,
            int gateX,
            int gateZ,
            Direction seaDir,
            boolean mirror,
            int seaY,
            int deckY,
            int claimId,
            int waterPct,
            int avgDepth,
            int landPct
    ) {
        public static Result fail(Tier tier, String reason) {
            return new Result(false, reason, tier, 0, 0, Direction.SOUTH, false, 63, 65, 0, 0, 0, 0);
        }
    }

    /** Survey the coastline around standPos (preferredSeaDir == null auto-detects best seaward cardinal direction). */
    public static Result survey(ServerLevel lv, ServerPlayer player, BlockPos standPos,
                                @Nullable Direction preferredSeaDir, Tier tier, boolean mirror) {
        return survey(lv, player.getUUID(), standPos, preferredSeaDir, tier, mirror);
    }

    public static Result survey(ServerLevel lv, UUID playerId, BlockPos standPos,
                                @Nullable Direction preferredSeaDir, Tier tier, boolean mirror) {
        if (lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return Result.fail(tier, "Coastal shipyards can only be built in the Overworld.");
        }
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        Claim standClaim = pd.claimAt(standPos.getX(), standPos.getZ());
        if (standClaim == null || !standClaim.isMember(playerId)) {
            return Result.fail(tier, "You must stand on coastline you own (buy a coastal land deed first).");
        }
        if (Hooks.protectedArea.is(lv, standPos) || pd.inPark(standPos.getX(), standPos.getZ())) {
            return Result.fail(tier, "This coastline is inside a protected town or industrial park.");
        }

        Direction[] dirs = preferredSeaDir != null && preferredSeaDir.getAxis().isHorizontal()
                ? new Direction[]{preferredSeaDir}
                : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

        Result bestFail = null;
        Result bestOk = null;
        for (Direction dir : dirs) {
            Result r = evaluateDirection(lv, pd, playerId, standClaim, standPos, dir, tier, mirror);
            if (r.ok()) {
                if (bestOk == null || r.waterPct() + r.avgDepth() * 4 > bestOk.waterPct() + bestOk.avgDepth() * 4) {
                    bestOk = r;
                }
            } else if (bestFail == null) {
                bestFail = r;
            }
        }
        return bestOk != null ? bestOk : (bestFail != null ? bestFail : Result.fail(tier, "No valid coastline found here."));
    }

    private static Result evaluateDirection(ServerLevel lv, PropertyData pd, UUID playerId, Claim standClaim,
                                            BlockPos standPos, Direction seaDir, Tier tier, boolean mirror) {
        Direction c = seaDir.getClockWise();
        Direction vdir = mirror ? c.getOpposite() : c;

        // 1. Walk along seaDir to find the natural shoreline edge (land -> water transition)
        int gx = standPos.getX(), gz = standPos.getZ();
        int seaY = Integer.MIN_VALUE;
        boolean foundShore = false;
        for (int step = -16; step <= 48; step += 2) {
            int x = standPos.getX() + seaDir.getStepX() * step;
            int z = standPos.getZ() + seaDir.getStepZ() * step;
            int wy = waterSurfaceY(lv, x, z);
            if (wy != Integer.MIN_VALUE) {
                // Step back 2 blocks to land side of shoreline for quay gate
                gx = x - seaDir.getStepX() * 2;
                gz = z - seaDir.getStepZ() * 2;
                seaY = wy;
                foundShore = true;
                break;
            }
        }
        if (!foundShore) {
            return Result.fail(tier, "No open coastline water found seaward (" + seaDir.getName() + "). Move closer to the ocean shore.");
        }
        int deckY = seaY + 2;

        // Verify the shoreline gate itself sits on owned/valid land (never foreign/protected)
        Claim gateClaim = pd.claimAt(gx, gz);
        if (gateClaim == null || !gateClaim.isMember(playerId)) {
            return Result.fail(tier, "The shoreline quay at " + gx + ", " + gz + " is outside your owned land.");
        }

        int L = tier.basinLen();
        int hw = tier.basinHalfW();
        int HW = tier.hallW();
        // Full complex local bounds: onshore u in [-(L+22)..0], seaward u in [1..46], lateral v in [-(hw+34)..(hw+HW+14)]
        int uMin = -(L + 22);
        int vMin = -(hw + 34);
        int vMax = hw + HW + 14;

        // 2. Check seaward open deep water (u = 6..44 across drydock channel + naval pier)
        int seaTotal = 0, seaWet = 0, depthSum = 0, deepSamples = 0;
        for (int u = 6; u <= 44; u += 6) {
            for (int v = -(hw + 24); v <= hw + 4; v += 6) {
                int x = gx + seaDir.getStepX() * u + vdir.getStepX() * v;
                int z = gz + seaDir.getStepZ() * u + vdir.getStepZ() * v;
                if (!ChunkGate.hasBlock(lv, x, z)) continue;
                seaTotal++;
                int wy = waterSurfaceY(lv, x, z);
                if (wy != Integer.MIN_VALUE && Math.abs(wy - seaY) <= 2) {
                    seaWet++;
                    int dep = waterDepth(lv, x, wy, z);
                    if (u >= 16) { depthSum += dep; deepSamples++; }
                }
            }
        }
        if (seaTotal == 0) {
            return Result.fail(tier, "Seaward chunks are not loaded yet. Stand closer to the shoreline and survey again.");
        }
        int waterPct = (seaWet * 100) / seaTotal;
        int avgDepth = deepSamples == 0 ? 0 : depthSum / deepSamples;
        if (waterPct < 70 || avgDepth < 4) {
            return Result.fail(tier, "Insufficient open deep water seaward (" + waterPct + "% water, avg depth " + avgDepth + "m; needs >=70% open water and >=4m depth).");
        }

        // 3. Check onshore footprint: owned land (no foreign claims, no protected area, no existing drydock overlap, flat/buildable)
        int landTotal = 0, landDry = 0, ownedSamples = 0;
        int minH = Integer.MAX_VALUE, maxH = Integer.MIN_VALUE;
        for (int u = -4; u >= uMin; u -= 10) {
            for (int v = vMin + 6; v <= vMax - 6; v += 10) {
                int x = gx + seaDir.getStepX() * u + vdir.getStepX() * v;
                int z = gz + seaDir.getStepZ() * u + vdir.getStepZ() * v;
                Claim cl = pd.claimAt(x, z);
                if (cl != null && !cl.isMember(playerId)) {
                    return Result.fail(tier, "Onshore footprint crosses onto land owned by " + cl.ownerLabel() + " at " + x + ", " + z + ".");
                }
                if (pd.inPark(x, z) || Hooks.protectedArea.is(lv, new BlockPos(x, deckY, z))) {
                    return Result.fail(tier, "Onshore footprint overlaps a protected area at " + x + ", " + z + ".");
                }
                if (cl != null && cl.isMember(playerId)) ownedSamples++;
                landTotal++;
                if (ChunkGate.hasBlock(lv, x, z)) {
                    int wy = waterSurfaceY(lv, x, z);
                    if (wy == Integer.MIN_VALUE) {
                        landDry++;
                        int h = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                        if (h < minH) minH = h;
                        if (h > maxH) maxH = h;
                    }
                }
            }
        }
        int landPct = landTotal == 0 ? 0 : (landDry * 100) / landTotal;
        if (landPct < 55) {
            return Result.fail(tier, "Onshore footprint has too little dry land (" + landPct + "% dry; needs >=55% onshore ground).");
        }
        if (landTotal > 0 && ownedSamples * 100 / landTotal < 40) {
            return Result.fail(tier, "Your owned coastal land claim is too small for a " + tier.title + ". Claim more shoreline plots first.");
        }
        if (minH != Integer.MAX_VALUE && (maxH - minH) > 18) {
            return Result.fail(tier, "Coastline terrain is too steep/mountainous (" + (maxH - minH) + " blocks elevation change; max 18).");
        }

        // 4. Reject overlap with any existing drydock (prebuilt or player-built)
        DockDef candidate = new DockDef("_survey_", "_survey_", "", tier.title, tier.size, gx, gz, seaDir, mirror, tier.price);
        int[] cb = fullBounds(candidate);
        for (DockDef other : DockDef.list()) {
            int[] ob = other.bounds();
            if (cb[0] <= ob[2] + 8 && cb[2] >= ob[0] - 8 && cb[1] <= ob[3] + 8 && cb[3] >= ob[1] - 8) {
                return Result.fail(tier, "Too close to existing shipyard (" + other.name + ").");
            }
        }

        return new Result(true, "Coastline validated: open deep water (" + waterPct + "%, " + avgDepth + "m deep) and flat owned onshore ground.",
                tier, gx, gz, seaDir, mirror, seaY, deckY, standClaim.id, waterPct, avgDepth, landPct);
    }

    /** Full world XZ bounds including drydock, onshore Hull & Weapons halls, and the Naval Port pier on -v. */
    public static int[] fullBounds(DockDef d) {
        int u0 = d.u0(), u1 = 46, v0 = -(d.hw + 34), v1 = d.v1();
        int[][] corners = {{u0, v0}, {u0, v1}, {u1, v0}, {u1, v1}};
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (int[] q : corners) {
            BlockPos p = d.at(q[0], q[1], 0);
            x0 = Math.min(x0, p.getX()); x1 = Math.max(x1, p.getX());
            z0 = Math.min(z0, p.getZ()); z1 = Math.max(z1, p.getZ());
        }
        return new int[]{x0, z0, x1, z1};
    }

    /** Returns the water surface Y (top water block + 1, matching ChunkGate.sea convention), or Integer.MIN_VALUE if dry. */
    public static int waterSurfaceY(ServerLevel lv, int x, int z) {
        if (!ChunkGate.hasBlock(lv, x, z)) return Integer.MIN_VALUE;
        int topY = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= 3; dy++) {
            int y = topY - 1 - dy;
            if (y < lv.getMinBuildHeight()) break;
            if (lv.getFluidState(mp.set(x, y, z)).is(FluidTags.WATER)) {
                BlockState above = lv.getBlockState(mp.set(x, y + 1, z));
                if (above.isAir() || above.canBeReplaced()) return y + 1;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static int waterDepth(ServerLevel lv, int x, int seaY, int z) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int depth = 0;
        for (int y = seaY - 1; y >= Math.max(lv.getMinBuildHeight(), seaY - 24); y--) {
            if (lv.getFluidState(mp.set(x, y, z)).is(FluidTags.WATER)) depth++;
            else break;
        }
        return depth;
    }
}
