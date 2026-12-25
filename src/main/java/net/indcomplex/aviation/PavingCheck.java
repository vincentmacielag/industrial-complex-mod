/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aviation;

import net.indcomplex.core.Checks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 040 leadfix: /indc check airpaving. Loose plants on the paving of an airport go, owned land and planted things stay. */
final class PavingCheck {
    private PavingCheck() {}

    static void init() {
        Checks.add("airpaving", r -> {
            ServerLevel lv = r.server.overworld();
            BlockPos s = lv.getSharedSpawnPos();
            Ap a = new Ap();
            a.id = "check_air"; a.name = "Check"; a.town = "Check"; a.nation = ""; a.type = "strip"; a.site = "";
            a.ox = (s.getX() + 1200) & ~15; a.oz = (s.getZ() + 1200) & ~15; a.y = 201;
            a.fp = new int[]{a.ox, a.oz, a.ox + 63, a.oz + 63};
            AirLayout lay = new AirLayout(a);
            lay.blds.clear(); lay.lotBlds.clear();   // the test ground has no buildings
            lay.blds.add(new AirLayout.Bld("", "check", a.ox + 12, a.oz + 12, a.dv(), 3, 3, null));
            int cx = a.ox >> 4, cz = a.oz >> 4;
            lv.getChunk(cx, cz);
            BlockPos o = new BlockPos(a.ox, a.g(), a.oz);
            PropertyData pd = PropertyData.get(lv);
            Claim c = new Claim(Claim.Kind.DEED, pd.nextDeed++);
            c.owner = UUID.nameUUIDFromBytes("paving".getBytes()); c.ownerName = "paving";
            c.x0 = o.getX() + 8; c.z0 = o.getZ(); c.x1 = c.x0 + 2; c.z1 = c.z0 + 2;
            Map<BlockPos, BlockState> gone = new HashMap<>(), stay = new HashMap<>();
            BlockState upper = Blocks.TALL_GRASS.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), lower = Blocks.TALL_GRASS.defaultBlockState(), grass = Blocks.SHORT_GRASS.defaultBlockState();
            if (!r.check("the air is empty", BlockPos.betweenClosedStream(o, o.offset(15, 4, 15)).allMatch(lv::isEmptyBlock))) { r.done(); return; }
            pd.deeds.add(0, c);
            try {
                for (BlockPos b : BlockPos.betweenClosed(o, o.offset(15, 0, 15))) lv.setBlock(b, Blocks.GRAY_CONCRETE.defaultBlockState(), 18);
                gone.put(o.offset(2, 2, 2), upper);                                        // as found at Valemont: the lower half is gone
                gone.put(o.offset(4, 1, 2), lower); gone.put(o.offset(4, 2, 2), upper);
                gone.put(o.offset(6, 1, 2), grass);
                stay.put(o.offset(9, 2, 1), upper);                                        // owned land
                stay.put(o.offset(2, 1, 6), Blocks.GRASS_BLOCK.defaultBlockState()); stay.put(o.offset(2, 2, 6), grass);   // a planted bed
                stay.put(o.offset(4, 1, 6), Blocks.GRASS_BLOCK.defaultBlockState()); stay.put(o.offset(4, 2, 6), lower); stay.put(o.offset(4, 3, 6), upper);
                stay.put(o.offset(6, 1, 6), Blocks.POTTED_FERN.defaultBlockState());
                stay.put(o.offset(13, 1, 6), Blocks.FARMLAND.defaultBlockState()); stay.put(o.offset(13, 2, 6), Blocks.WHEAT.defaultBlockState());   // a field
                stay.put(o.offset(13, 2, 13), upper);                                      // inside a building
                gone.forEach((b, st) -> lv.setBlock(b, st, 18));
                stay.forEach((b, st) -> lv.setBlock(b, st, 18));
                int n = Airports.sweep(lv, a, lay, cx, cz);
                r.check("loose plants on the paving are taken away", n == gone.size() && gone.keySet().stream().allMatch(lv::isEmptyBlock), n);
                r.check("owned land, beds, pots and buildings stay as they are", stay.entrySet().stream().allMatch(e -> lv.getBlockState(e.getKey()) == e.getValue()));
                r.check("the paving stays", BlockPos.betweenClosedStream(o, o.offset(15, 0, 15)).allMatch(b -> lv.getBlockState(b).is(Blocks.GRAY_CONCRETE)));
                r.check("a second look finds nothing", Airports.sweep(lv, a, lay, cx, cz) == 0);
                AirData d = new AirData();
                d.of("check_air").add(7L);
                CompoundTag old = d.save(new CompoundTag(), r.server.registryAccess());
                old.remove("swept");
                r.check("an old save loads, its chunks are still to be looked over", AirData.load(old, r.server.registryAccess()).swept.isEmpty() && AirData.load(old, r.server.registryAccess()).of("check_air").contains(7L));
                d.swept.put("check_air", new it.unimi.dsi.fastutil.longs.LongOpenHashSet(new long[]{7L}));
                r.check("a chunk that was looked over is remembered", AirData.load(d.save(new CompoundTag(), r.server.registryAccess()), r.server.registryAccess()).swept.get("check_air").contains(7L));
            } finally {
                for (BlockPos b : BlockPos.betweenClosed(o.offset(0, 0, 0), o.offset(15, 4, 15))) lv.setBlock(b, Blocks.AIR.defaultBlockState(), 18);
                pd.deeds.remove(c);
                pd.setDirty();
            }
            r.done();
        });
    }
}
