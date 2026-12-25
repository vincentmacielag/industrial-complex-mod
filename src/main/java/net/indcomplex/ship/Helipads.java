/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.indcomplex.property.Claim;
import net.indcomplex.property.ParkLayout;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.Tier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 13 x 13 marked, lit helipads: the Helipad Kit builds one on the ground, factories and industrial complexes get one on the roof. */
public final class Helipads {
    private Helipads() {}
    private static final BlockState GRAY = Blocks.GRAY_CONCRETE.defaultBlockState(), WHITE = Blocks.WHITE_CONCRETE.defaultBlockState(),
            YELLOW = Blocks.YELLOW_CONCRETE.defaultBlockState(), LAMP = Blocks.SEA_LANTERN.defaultBlockState(),
            EDGE = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState(), BLACK = Blocks.BLACK_CONCRETE.defaultBlockState();

    /** Builds the pad with its deck at base (13 x 13, base = centre block). Returns the landing spot (one above the deck). */
    public static BlockPos build(ServerLevel lv, BlockPos base, UUID owner, String ownerName) { return build(lv, base, owner, ownerName, true); }

    static BlockPos build(ServerLevel lv, BlockPos base, UUID owner, String ownerName, boolean support) {
        int y = base.getY();
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
            int x = base.getX() + dx, z = base.getZ() + dz;
            if (support) {
                for (int k = 1; k <= 12; k++) {
                    BlockPos b = new BlockPos(x, y - k, z);
                    if (lv.getBlockState(b).isSolid() && !lv.getBlockState(b).is(Blocks.SNOW)) break;
                    lv.setBlock(b, k == 1 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
                }
            }
            for (int k = 1; k <= 8; k++) { BlockPos a = new BlockPos(x, y + k, z); if (!lv.getBlockState(a).isAir()) lv.setBlock(a, AIR, 2); }
            lv.setBlock(new BlockPos(x, y, z), deck(dx, dz), 2);
        }
        return register(lv, base, owner, ownerName);
    }

    /** puts a laid deck on the list of pads; changes no block */
    public static BlockPos register(ServerLevel lv, BlockPos base, UUID owner, String ownerName) {
        BlockPos landing = base.above();
        ShipData d = ShipData.get(lv.getServer());
        d.pads.removeIf(p -> BlockPos.of(p.pos()).distSqr(landing) < 36);
        d.pads.add(new ShipData.Pad(landing.asLong(), owner, ownerName));
        d.setDirty();
        return landing;
    }

    /** the deck block dx, dz (each -6..6) from the centre */
    public static BlockState deck(int dx, int dz) {
        if (Math.abs(dx) == 6 || Math.abs(dz) == 6) {
            boolean light = (Math.abs(dx) == 6 && dz % 3 == 0) || (Math.abs(dz) == 6 && dx % 3 == 0);
            return light ? LAMP : ((dx + dz) & 1) == 0 ? EDGE : BLACK;
        }
        double r = Math.hypot(dx, dz);
        if (r >= 4.4 && r <= 5.3) return YELLOW;
        return (Math.abs(dx) == 2 && Math.abs(dz) <= 3) || (dz == 0 && Math.abs(dx) <= 2) ? WHITE : GRAY;
    }

    static List<BlockPos> lotPads(MinecraftServer sv, UUID owner) {
        List<BlockPos> out = new ArrayList<>();
        ShipData d = ShipData.get(sv);
        if (d.lotPads.isEmpty()) return out;
        PropertyData pd = PropertyData.get(sv.overworld());
        for (Claim c : pd.lots.values()) {
            if (!c.built || !c.isMember(owner)) continue;
            Long p = d.lotPads.get(c.id);
            if (p != null) out.add(BlockPos.of(p));
        }
        return out;
    }

    /** every 10 s: owners/partners of a built factory or complex standing near it get the roof helipad (built once, then saved) */
    static void scan(MinecraftServer sv) {
        ServerLevel ow = sv.overworld();
        PropertyData pd = PropertyData.get(ow);
        if (pd.parkState == PropertyData.STATE_NONE) return;
        ShipData d = ShipData.get(sv);
        for (ServerPlayer p : sv.getPlayerList().getPlayers()) {
            if (p.level() != ow) continue;
            for (Claim c : pd.lots.values()) {
                if (!c.built || !c.isMember(p.getUUID()) || d.lotPads.containsKey(c.id)) continue;
                ParkLayout.LotSpec spec = ParkLayout.lot(c.id);
                if (spec == null || (spec.tier != Tier.FACTORY && spec.tier != Tier.COMPLEX)) continue;
                int cx = (c.x0 + c.x1) / 2, cz = (c.z0 + c.z1) / 2;
                if (Math.hypot(p.getX() - cx, p.getZ() - cz) > 90) continue;
                if (!net.indcomplex.core.ChunkGate.hasChunk(ow, cx >> 4, cz >> 4) || !net.indcomplex.core.ChunkGate.hasChunk(ow, (cx - 14) >> 4, (cz - 14) >> 4) || !net.indcomplex.core.ChunkGate.hasChunk(ow, (cx + 14) >> 4, (cz + 14) >> 4)
                        || !net.indcomplex.core.ChunkGate.hasChunk(ow, (cx - 14) >> 4, (cz + 14) >> 4) || !net.indcomplex.core.ChunkGate.hasChunk(ow, (cx + 14) >> 4, (cz - 14) >> 4)) continue;
                try { roofPad(ow, pd, d, c, spec, cx, cz); } catch (Exception ex) { net.indcomplex.IndComplex.LOG.error("[ship] roof pad failed", ex); d.lotPads.put(c.id, BlockPos.containing(cx, pd.groundY + 14, cz).asLong()); d.setDirty(); }
                return;   // one per scan
            }
        }
    }

    private static void roofPad(ServerLevel ow, PropertyData pd, ShipData d, Claim c, ParkLayout.LotSpec spec, int cx, int cz) {
        if (spec.tier == Tier.COMPLEX) {
            // the complex blueprint already has a pad on hall A's roof: find it, else build one on the roof centre
            boolean rot = spec.front == net.minecraft.core.Direction.SOUTH;
            int gx = pd.ox + spec.bx0 + (rot ? 63 - 14 : 14), gz = pd.oz + spec.bz0 + (rot ? 47 - 30 : 30);
            for (int y = pd.groundY + 11; y <= pd.groundY + 15; y++) {
                BlockState s = ow.getBlockState(new BlockPos(gx, y, gz));
                if (s.is(Blocks.GRAY_CONCRETE) || s.is(Blocks.WHITE_CONCRETE) || s.is(Blocks.YELLOW_CONCRETE)) {
                    d.lotPads.put(c.id, new BlockPos(gx, y + 1, gz).asLong()); d.setDirty();
                    net.indcomplex.IndComplex.LOG.info("[ship] complex #{} roof helipad found at {} {} {}", c.id, gx, y + 1, gz);
                    return;
                }
            }
        }
        int roofY = Integer.MIN_VALUE;
        for (int[] o : new int[][]{{14, 0}, {-14, 0}, {0, 14}, {0, -14}}) roofY = Math.max(roofY, ow.getHeight(Heightmap.Types.MOTION_BLOCKING, cx + o[0], cz + o[1]) - 1);
        // deck 23 x 23 over the skylight monitor, then the 13 x 13 pad on top of it
        for (int dx = -11; dx <= 11; dx++) for (int dz = -11; dz <= 11; dz++) {
            for (int k = 1; k <= 6; k++) { BlockPos a = new BlockPos(cx + dx, roofY + k, cz + dz); if (!ow.getBlockState(a).isAir()) ow.setBlock(a, AIR, 2); }
            boolean rim = Math.abs(dx) == 11 || Math.abs(dz) == 11;
            ow.setBlock(new BlockPos(cx + dx, roofY, cz + dz), rim ? EDGE : GRAY, 2);
        }
        BlockPos landing = build(ow, new BlockPos(cx, roofY, cz), c.owner == null ? new UUID(0, 0) : c.owner, c.ownerLabel(), false);
        d.pads.removeIf(p -> p.pos() == landing.asLong());   // roof pads belong to the lot, not to one player
        d.lotPads.put(c.id, landing.asLong()); d.setDirty();
        net.indcomplex.IndComplex.LOG.info("[ship] roof helipad built for lot #{} at {} {} {}", c.id, landing.getX(), landing.getY(), landing.getZ());
    }
}
