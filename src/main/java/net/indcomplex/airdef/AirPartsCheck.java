/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Jobs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class AirPartsCheck {
    private AirPartsCheck() {}
    private static final List<String> ITEMS = List.of(AirDef.ARRAY_RADAR, AirDef.BATTERY, AirDef.INTERCEPTOR, AirDef.STATION, AirDef.WALL, AirDef.CHAIR, AirDef.CABINET);

    static void init() { Checks.add("airparts", AirPartsCheck::run); }

    private static void put(ServerLevel lv, BlockPos o, AirBigBlock b, Direction f) {
        BlockState s = b.defaultBlockState().setValue(AirBigBlock.FACING, f);
        lv.setBlock(o, s, 3);
        b.setPlacedBy(lv, o, s, null, ItemStack.EMPTY);
    }
    /** How many of this item lie around o; takes them away. Anything else counts 1000. */
    private static int drops(ServerLevel lv, BlockPos o, Block b) {
        int n = 0;
        for (ItemEntity e : lv.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(16))) { n += e.getItem().is(b.asItem()) ? e.getItem().getCount() : 1000; e.discard(); }
        return n;
    }

    private static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        BlockPos sp = lv.getSharedSpawnPos(), o = new BlockPos(sp.getX() & ~15, 250, sp.getZ() & ~15);
        for (int x = -1; x < 2; x++) for (int z = -1; z < 2; z++) lv.getChunk((o.getX() >> 4) + x, (o.getZ() >> 4) + z);
        drops(lv, o, Blocks.AIR);
        for (var h : List.of(AirDefBlocks.ARRAY, AirDefBlocks.BATTERY, AirDefBlocks.STATION, AirDefBlocks.WALL, AirDefBlocks.CHAIR, AirDefBlocks.CABINET)) {
            AirBigBlock b = h.get();
            List<String> bad = new ArrayList<>();
            for (Direction f : Direction.Plane.HORIZONTAL) {
                List<BlockPos> cells = b.cells(o, f);
                if (cells.size() != b.w() * b.h() * b.d()) bad.add(f + " has " + cells.size() + " cells");
                String why = b.blocked(lv, o, f);
                if (!why.isEmpty()) { bad.add(f + " blocked: " + why); continue; }
                put(lv, o, b, f);
                int solid = 0;
                for (BlockPos c : cells) {
                    if (!c.equals(o) && !(lv.getBlockEntity(c) instanceof AirFillerBlock.BE q && o.equals(q.controller()))) bad.add(f + " no filler at " + c.subtract(o));
                    if (!lv.getBlockState(c).getCollisionShape(lv, c).isEmpty()) solid++;
                }
                if (solid == 0) bad.add(f + " has nothing solid");
                if (b.blocked(lv, o, f).isEmpty()) bad.add(f + " could be placed twice");
                BlockPos hit = f == Direction.EAST ? o : cells.get(cells.size() - 1);     // the origin once, the far corner otherwise
                lv.destroyBlock(hit, true);
                for (BlockPos c : cells) if (!lv.getBlockState(c).isAir()) { bad.add(f + " left " + lv.getBlockState(c)); lv.setBlock(c, Blocks.AIR.defaultBlockState(), 3); }
                int n = drops(lv, o, b);
                if (n != 1) bad.add(f + " dropped " + n);
            }
            r.check(b.what + ": all four ways placed, solid, broken as a whole, one drop", bad.isEmpty(), bad);
        }

        AirBigBlock st = AirDefBlocks.STATION.get();
        BlockPos way = st.cells(o, Direction.SOUTH).get(3);
        lv.setBlock(way, Blocks.CHEST.defaultBlockState(), 3);
        boolean told = !st.blocked(lv, o, Direction.SOUTH).isEmpty();
        put(lv, o, st, Direction.SOUTH);
        r.check("a chest in the way is named and never replaced", told && lv.getBlockState(way).is(Blocks.CHEST));
        lv.destroyBlock(o, false); lv.setBlock(way, Blocks.AIR.defaultBlockState(), 3);

        List<String> seats = new ArrayList<>();
        for (Direction f : Direction.Plane.HORIZONTAL) {
            put(lv, o, st, f);
            Vec3 open = AirBigBlock.seat(lv, o);
            BlockPos ch = st.cells(o, f).get(1).relative(f);     // in front of the second cell on the ground
            put(lv, ch, AirDefBlocks.CHAIR.get(), f.getOpposite());
            Vec3 s = AirBigBlock.seat(lv, o);
            if (open == null || lv.getBlockState(BlockPos.containing(open)).is(AirDefBlocks.FILLER) || s == null || !BlockPos.containing(s).equals(ch)) seats.add(f + " " + open + " " + s);
            if (AirBigBlock.seatYaw(lv.getBlockState(o)) != f.getOpposite().toYRot()) seats.add(f + " looks the wrong way");
            lv.destroyBlock(ch, false); lv.destroyBlock(o, false);
        }
        r.check("a station names its seat: the chair in front, looking at the screens", seats.isEmpty(), seats);
        drops(lv, o, Blocks.AIR);

        List<String> files = new ArrayList<>();
        for (String m : List.of("airdef_battery", "airdef_radar", "airdef_round", "airdef_station", "airdef_chair", "airdef_cabinet", "airdef_wall", "sam_truck", "radar_dish"))
            if (AirPartsCheck.class.getResource("/assets/indcomplex/mesh/" + m + ".icm") == null) files.add(m + ".icm");
        for (String i : ITEMS) {
            if (AirPartsCheck.class.getResource("/assets/indcomplex/textures/item/" + i + ".png") == null) files.add(i + ".png");
            if (!Language.getInstance().has("item.indcomplex." + i)) files.add(i + " has no name");
        }
        r.check("every mesh, icon and name is there", files.isEmpty(), files);

        List<String> money = new ArrayList<>(), jobs = new ArrayList<>(), list = new ArrayList<>();
        long today = Bank.day(r.server);
        for (String i : ITEMS) {
            String id = Prices.ind(i);
            if (Jobs.get(i) == null) jobs.add(i);
            list.add(i + " $" + Prices.base(id));
            for (long d = today; d < today + 30; d++) if (Prices.base(id) <= 0 || Prices.topAny(id, d) >= Prices.base(id) * 1.1) { money.add(i + " day " + d + ": " + Prices.topAny(id, d) + " against " + Prices.base(id)); break; }
        }
        r.check("each of the seven has a job", jobs.isEmpty(), jobs);
        r.check("nobody pays more than list price + 10% for one of the seven on 30 days", money.isEmpty(), money.isEmpty() ? list : money);
        List<String> old = new ArrayList<>(), loss = new ArrayList<>();
        for (String i : List.of("sam_launcher", "radar_dish", AirDef.SAM_ROUND_ITEM)) {
            String id = Prices.ind(i); double top = 0;
            for (long d = today; d < today + 60; d++) top = Math.max(top, Prices.topAny(id, d));
            String line = i + " list " + Prices.base(id) + ", best buyer " + Math.round(top) + ", spot price " + Prices.spotPrice(id, today);
            old.add(line);
            if (top >= Prices.spotPrice(id, today)) loss.add(line);
        }
        r.check("the old launcher, dish and round: Prices.spotPrice is above what anybody pays (list + 10% is not)", loss.isEmpty(), old);
        List<String> cheap = new ArrayList<>();
        for (String i : List.of("sam_launcher", "radar_dish", AirDef.BATTERY, AirDef.ARRAY_RADAR, AirDef.STATION, AirDef.WALL, AirDef.CHAIR, AirDef.CABINET))
            for (String sup : net.indcomplex.core.Companies.ALL.keySet())
                for (long d = today; d < today + 30; d++) if (net.indcomplex.economy.Catalog.sells(sup, Prices.ind(i), d)
                        && (!AirSpots.ITEMS.contains(i) || net.indcomplex.economy.Catalog.unit(sup, Prices.ind(i), d, 64) * 0.87 < AirSpots.price(i))) { cheap.add(i + " at " + sup); break; }   // 0.87 = citizen and in-person discount
        r.check("no supplier sells these cheaper than the air defense spots", cheap.isEmpty(), cheap);
        r.done();
    }
}
