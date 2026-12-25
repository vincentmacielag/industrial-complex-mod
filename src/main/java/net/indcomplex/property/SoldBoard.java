/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/**
 * A sold building's SOLD board stands by its entrance, not on its roof ("highest block" put it there). Only our own board block is taken away,
 * and only once a free spot for it is known; boards chosen by a layout (presetSign) and boards an owner removed are left as they are.
 */
final class SoldBoard {
    private SoldBoard() {}
    /** Higher than this above the lot's floor = not at the entrance. */
    private static final int HIGH = 3;
    private static final java.util.Set<String> NONE = new java.util.HashSet<>();

    static void tick(ServerLevel ow, PropertyData d, Claim c) {
        if (c.owner == null || c.presetSign || PropertyExt.land(c) || NONE.contains(c.key)) return;
        BlockPos old = c.signPlaced ? BlockPos.of(c.signPos) : null;
        BlockPos now = old != null ? old : ChunkGate.has(ow, new BlockPos((c.x0 + c.x1) / 2, c.y0, c.z0 + 1)) ? PropertyExt.signAt(ow, c) : null;
        if (now == null || now.getY() <= c.y0 + HIGH) return;
        if (old != null && (!ChunkGate.has(ow, old) || !ow.getBlockState(old).is(Property.FOR_SALE_SIGN.get()))) return;
        OwnerSign.Front f = byEntrance(ow, c);
        if (f == null) return;
        boolean[] loaded = {false};
        BlockPos p = BoardSpot.find(ow, d, c, f.at(), f.out(), loaded, true);
        if (!loaded[0]) return;
        if (p == null || p.getY() > c.y0 + HIGH) {
            NONE.add(c.key);
            IndComplex.LOG.info("sold board: {} no free spot by the entrance, stays at {}", c.key, now.toShortString());
            return;
        }
        if (old != null) ow.setBlock(old, Blocks.AIR.defaultBlockState(), 3);
        ow.setBlock(p, Property.FOR_SALE_SIGN.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, f.out()), 3);
        c.signPos = p.asLong(); c.signPlaced = true; d.setDirty();
        PropertyExt.refresh(ow, c);
        IndComplex.LOG.info("sold board: {} moved from {} to {} facing {}", c.key, now.toShortString(), p.toShortString(), f.out().getName());
    }

    /** key -> nation and how a sold lot's name would be read: "panel", "board" (at the entrance only) or "NONE". Kept until restart. */
    private static final java.util.Map<String, String[]> SEEN = new java.util.TreeMap<>();

    /** Dev, changes nothing: looks at every building lot that is loaded now as if `name` had bought it, and logs the totals per nation so far. */
    static String census(ServerLevel ow, PropertyData d, String name) {
        for (Claim c : d.exts) {
            if (PropertyExt.land(c) || !OwnerSign.loaded(ow, c)) continue;
            boolean panel = "workshop".equals(c.lotKind) && c.signs.size() == 2
                    || OwnerSign.find(ow, c, name, new net.minecraft.world.phys.AABB(c.x0 - 3, c.y0 - 2, c.z0 - 3, c.x1 + 4, c.y0 + 48, c.z1 + 4), true) != null;
            BlockPos b = c.presetSign || c.signPlaced ? BlockPos.of(c.signPos) : PropertyExt.signAt(ow, c);
            boolean low = b.getY() <= c.y0 + HIGH;
            if (!low && !c.presetSign) {
                OwnerSign.Front f = byEntrance(ow, c);
                boolean[] loaded = {false};
                BlockPos p = f == null ? null : BoardSpot.find(ow, d, c, f.at(), f.out(), loaded, true);
                if (f != null && !loaded[0]) continue;
                low = p != null && p.getY() <= c.y0 + HIGH;
            }
            String how = panel ? "panel" : low ? "board" : "NONE";
            if (SEEN.put(c.key, new String[]{c.region, how}) == null && how.equals("NONE"))
                IndComplex.LOG.info("sign census: {} {} has no readable name (board at {}, floor {})", c.region, c.key, b.toShortString(), c.y0);
        }
        java.util.Map<String, int[]> per = new java.util.TreeMap<>();
        for (String[] v : SEEN.values()) per.computeIfAbsent(v[0], k -> new int[3])[v[1].equals("panel") ? 0 : v[1].equals("board") ? 1 : 2]++;
        per.forEach((n, k) -> IndComplex.LOG.info("sign census: {} panel {} board only {} no readable name {}", n, k[0], k[1], k[2]));
        return SEEN.size() + " lots looked at";
    }

    /** at: the cell just outside the lot before the entrance (the spot search starts there). */
    private static OwnerSign.Front byEntrance(ServerLevel ow, Claim c) {
        OwnerSign.Front f = OwnerSign.front(ow, c);
        if (f == null) return null;
        BlockPos at = f.at();
        Direction out = f.out();
        int dist = out == Direction.NORTH ? at.getZ() - c.z0 : out == Direction.SOUTH ? c.z1 - at.getZ() : out == Direction.WEST ? at.getX() - c.x0 : c.x1 - at.getX();
        return new OwnerSign.Front(at.relative(out, dist + 1), out);
    }
}
