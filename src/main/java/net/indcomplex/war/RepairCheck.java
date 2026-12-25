/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.war;

import net.indcomplex.construct.FortBlocks;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

final class RepairCheck {
    private RepairCheck() {}

    static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        ServerLevel lv = s.overworld();
        UUID who = UUID.nameUUIDFromBytes("indc_check_repair".getBytes());
        BlockPos base = lv.getSharedSpawnPos().atY(280);
        for (int tries = 0; tries < 50 && PropertyData.get(lv).claimAt(base.getX(), base.getZ()) != null; tries++) base = base.offset(48, 0, 0);
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) lv.getChunk((base.getX() >> 4) + a, (base.getZ() >> 4) + b);
        DamageData data = DamageData.get(s);
        WarData war = WarData.get(s);
        EconData money = EconData.get(s);
        List<BlockPos> spots = List.of(base, base.east(), base.east(2), base.east(3));
        try {
            r.check("repair prices: full 4, slab 3, stairs 5, wall 6, fence 4, gate 16, bars 5, chain 4 (at 40%)", WarConfig.repairPercent() != 40 || WarConfig.REPAIR_PER_BLOCK.get() == 0
                    || at40("stone_bricks", 4) && at40("stone_brick_slab", 3) && at40("stone_brick_stairs", 5) && at40("stone_brick_wall", 6)
                    && at40("oak_fence", 4) && at40("oak_fence_gate", 16) && at40("iron_bars", 5) && at40("chain", 4));
            Block wall = FortBlocks.of("stone_bricks");
            for (BlockPos p : spots) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            money.add(who, 1000, "check", 0);
            List<WarData.Entry> broke = new ArrayList<>();
            for (BlockPos p : spots) broke.add(new WarData.Entry(p.asLong(), NbtUtils.writeBlockState(wall.defaultBlockState())));
            List<DamageData.Item> items = Repair.add(s, who, broke, "check", 0, Long.MAX_VALUE);
            DamageData.Owner o = data.of(who);
            long each = items.isEmpty() ? 0 : Repair.price(s, items.get(0));
            r.check("four broken blocks are listed once each", o.items.size() == 4, o.items.size());
            Repair.add(s, who, broke, "check again", 0, Long.MAX_VALUE);
            r.check("a spot broken again is not listed twice", o.items.size() == 4, o.items.size());
            r.check("the four blocks show as lines on the screen", !Repair.groups(s, who).isEmpty());
            long before = money.balance(who);
            String no = Repair.queue(s, who, who, o.items, true);
            r.check("repair all takes the price once", no == null && before - money.balance(who) == 4 * each, no + " " + (before - money.balance(who)));
            Repair.queue(s, who, who, o.items, true);
            r.check("pressing again takes nothing", before - money.balance(who) == 4 * each);
            r.check("builders place a paid block", Repair.build(s, who, o) && o.items.size() == 3);
            DamageData.Item filled = o.items.get(0);
            lv.setBlock(BlockPos.of(filled.pos), Blocks.GOLD_BLOCK.defaultBlockState(), 2 | 16);
            long held = money.balance(who);
            Repair.sweep(s, who);
            r.check("a filled spot is dropped and paid money comes back", o.items.size() == 2 && money.balance(who) - held == each && lv.getBlockState(BlockPos.of(filled.pos)).is(Blocks.GOLD_BLOCK));
            BlockPos near = BlockPos.of(o.items.get(0).pos).north();
            Repair.changed(s, near);
            r.check("changing the part next to damage holds the whole connected part", o.items.stream().allMatch(i -> i.status == DamageData.Status.HELD));
            r.check("held blocks are not built", !Repair.build(s, who, o) && o.items.size() == 2);
            long paid = money.balance(who);
            for (DamageData.Item i : new ArrayList<>(o.items)) Repair.dropEntry(s, who, i);
            r.check("forgetting paid blocks gives the money back", o.items.isEmpty() && money.balance(who) - paid == 2 * each);
            // too little money: nothing is taken
            money.add(who, -money.balance(who), "check", 0);
            for (BlockPos p : spots) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            Repair.add(s, who, broke, "check", 0, Long.MAX_VALUE);
            r.check("not enough money: nothing taken, nothing queued", Repair.queue(s, who, who, o.items, true) != null && money.balance(who) == 0
                    && o.items.stream().allMatch(i -> i.status == DamageData.Status.OPEN));
            // an old unpaid bill moves in once and never grows
            o.items.clear();
            for (BlockPos p : spots) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            WarData.P d = war.of(who);
            d.ledger.clear(); d.ledger.addAll(broke); d.mark = -1; d.repairBill = 2 * each;
            Repair.migrate(s, who);
            Repair.migrate(s, who);
            r.check("an old bill moves to the list once and asks no more than before", o.items.size() == 4 && d.repairBill == 0 && d.ledger.isEmpty()
                    && Repair.cost(s, o.items) <= 2 * each, o.items.size() + " " + Repair.cost(s, o.items));
            money.add(who, 1000, "check", 0);
            Repair.queue(s, who, who, o.items, true);
            Set<BlockPos> two = Set.of(spots.get(0), spots.get(3));
            long owed = o.items.stream().filter(i -> two.contains(BlockPos.of(i.pos))).mapToLong(i -> i.paid).sum(), had = money.balance(who);
            Repair.coveredAt(lv, two);
            r.check("a fort order drops only its own spots, the ones between stay", o.items.size() == 2 && money.balance(who) - had == owed
                    && o.items.stream().noneMatch(i -> two.contains(BlockPos.of(i.pos))), o.items.size() + " back " + (money.balance(who) - had) + " of " + owed);
        } finally {
            for (BlockPos p : spots) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            data.owners.remove(who); data.setDirty();
            war.players.remove(who); war.setDirty();
            money.bal.remove(who); money.setDirty();
        }
        r.done();
    }

    private static boolean at40(String twin, int want) { return (FortBlocks.price(FortBlocks.of(twin)) * 40 + 99) / 100 == want; }
}
