/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.fort;

import net.indcomplex.core.Checks;

import java.util.*;

public final class FortCheck {
    private FortCheck() {}

    private static void payer(Checks.Report r) {
        var ow = r.server.overworld();
        var bd = net.indcomplex.business.BizData.get(r.server);
        var firm = new net.indcomplex.business.BizData.Biz();
        firm.id = "fortpayer-check"; firm.name = "Fort Payer Check";
        bd.biz.put(firm.id, firm);
        FortData d = new FortData();
        FortData.Order o = new FortData.Order();
        o.id = 1; o.owner = new UUID(0x0402L, 3); o.price = 1000; o.payer = firm.id;
        FortData.Item it = new FortData.Item();
        it.price = 1000;
        o.items.add(it);
        d.orders.put(1, o);
        FortData back = FortData.load(d.save(new net.minecraft.nbt.CompoundTag(), ow.registryAccess()), ow.registryAccess());
        long paid = FortOrders.stop(ow, back, back.orders.get(1), "check");
        r.check("a stopped defense order pays the company back, also after a restart", paid == 1000 && firm.balance == 1000, paid + " / " + firm.balance);
        bd.biz.remove(firm.id);
        bd.setDirty();
    }

    public static void init() {
        Checks.add("fort", r -> {
            int[][] sizes = {{96, 44}, {192, 92}, {304, 148}};
            for (int[] s : sizes) {
                var rings = FortGrid.rings(FortGrid.cells(0, 0, s[0] - 1, s[0] - 1), 0);
                r.check("ring of a " + s[0] + " parcel has " + s[1] + " spots", rings.size() == 1 && rings.get(0).size() == s[1]);
            }
            Set<FortGrid.Cell> hole = new LinkedHashSet<>(FortGrid.cells(0, 0, 159, 159));
            hole.removeAll(FortGrid.cells(64, 64, 95, 95));
            payer(r);
            r.check("land with a hole has two rings", FortGrid.rings(hole, 0).size() == 2);
            var blocks = r.server.overworld().holderLookup(net.minecraft.core.registries.Registries.BLOCK);
            for (String wall : new String[]{"fence", "twall", "hesco"}) for (int tier = 0; tier < 3; tier++) {
                List<FortPieces.RingSpot> ring = new ArrayList<>();
                for (FortGrid.Spot sp : FortGrid.rings(FortGrid.cells(0, 0, 23, 23), 0).get(0))
                    ring.add(new FortPieces.RingSpot(sp, sp.cell().equals(new FortGrid.Cell(1, 2)) ? FortGrid.Choice.VEHICLE_GATE
                            : sp.cell().equals(new FortGrid.Cell(0, 0)) ? FortGrid.Choice.CORNER_TOWER : FortGrid.Choice.WALL, wall, tier, 64));
                boolean known = true, clear = true;
                Set<net.minecraft.core.BlockPos> leaves = new HashSet<>();
                var plan = FortPieces.plan(List.of(ring), List.of(), (x, z) -> 64);
                for (var b : plan) leaves.addAll(b.gate);
                for (var b : plan) for (var e : b.blocks.entrySet()) {
                    try { net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(blocks, e.getValue(), false); }
                    catch (Exception ex) { known = false; }
                    var q = e.getKey();
                    if (q.getX() >= 9 && q.getX() <= 14 && q.getZ() >= 16 && q.getY() > 64 && q.getY() <= 68 && !e.getValue().equals(FortPieces.AIR) && !leaves.contains(q)) clear = false;
                }
                r.check(wall + " height " + (tier + 1) + ": every block of the plan exists", known);
                r.check(wall + " height " + (tier + 1) + ": gate has leaves and a clear lane 4 high", leaves.size() >= 24 && clear);
                r.check(wall + " height " + (tier + 1) + ": the gate costs more than the wall", FortOrders.price(FortGrid.Choice.VEHICLE_GATE, wall, tier, true) > FortOrders.price(FortGrid.Choice.WALL, wall, tier, true));
            }
            var inside = FortPieces.plan(List.of(), List.of(new FortPieces.Inside(new FortGrid.Cell(0, 0), FortGrid.Choice.COMMAND_POST, 0, 64, 2)), (x, z) -> 64);
            r.check("command post plan places the command post and the barracks", inside.get(0).blocks.containsValue("indcomplex:command_post") && inside.get(0).blocks.containsValue("indcomplex:barracks"));
            FortData d = FortData.get(r.server.overworld());
            r.check("saved orders load", d.orders.values().stream().allMatch(o -> o.owner != null));
            // paid blocks a running order has still to place keep other builders off
            var lv = r.server.overworld();
            var a = new net.minecraft.core.BlockPos(800_000, 100, 800_000);
            FortData.Order o = new FortData.Order();
            o.owner = java.util.UUID.nameUUIDFromBytes("indc_check_fort".getBytes());
            o.palette.add(net.minecraft.nbt.NbtUtils.writeBlockState(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            o.palette.add(net.minecraft.nbt.NbtUtils.writeBlockState(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()));
            FortData.Item it = new FortData.Item();
            it.cellX = a.getX() >> 3; it.cellZ = a.getZ() >> 3;
            it.pos = new long[]{a.asLong(), a.east().asLong(), a.east(2).asLong()};
            it.state = new int[]{1, 1, 0};
            it.placed = 1;
            o.items.add(it);
            d.add(o);
            try {
                var open = FortOrders.pending(lv, a.getX(), a.getZ(), a.getX() + 2, a.getZ());
                r.check("only the unplaced solid blocks of a running order count", open.equals(Set.of(a.east())), open);
                o.state = FortData.State.CANCELLED;
                r.check("a cancelled order holds no ground", FortOrders.pending(lv, a.getX(), a.getZ(), a.getX() + 2, a.getZ()).isEmpty());
            } finally { d.orders.remove(o.id); d.setDirty(); }
            r.done();
        });
    }
}
