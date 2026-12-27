/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.automation.Links;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity.Status;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 043 crew: a run somebody started by hand that stands still for a minute gives its machine to an order that needs it, with or without a worker there. */
final class HandRuns {
    private HandRuns() {}
    static final int WAIT = 1200;
    private static final int AGAIN = 200, SAY = 6000;
    private static final Set<Status> STUCK = EnumSet.of(Status.NO_INPUT, Status.NO_INSERT, Status.INSERT_TOO_WEAK, Status.OUTPUT_FULL, Status.NO_POWER, Status.TOO_BIG, Status.NEED_LICENSE);
    private record Taken(String text, long until, int order, boolean worker) {}
    private static final Map<GlobalPos, long[]> SINCE = new HashMap<>();
    private static final Map<GlobalPos, Taken> TAKEN = new HashMap<>();
    static void forget() { SINCE.clear(); TAKEN.clear(); }

    private static GlobalPos key(ProductionMachineBlockEntity pm) { return GlobalPos.of(pm.getLevel().dimension(), pm.getBlockPos()); }
    static boolean still(ProductionMachineBlockEntity pm) { return STUCK.contains(pm.status()); }

    /** Not only between two loads. */
    static boolean longStill(ProductionMachineBlockEntity pm) { long[] t = SINCE.get(key(pm)); return still(pm) && t != null && pm.getLevel().getGameTime() - t[0] >= WAIT / 2; }

    /** What the machine screen says for five minutes after a run was ended here, "" = nothing. */
    static String taken(OrderManager om, ProductionMachineBlockEntity pm) {
        Taken t = TAKEN.get(key(pm));
        if (t == null) return "";
        Order o = om.order(t.order);
        if (pm.getLevel().getGameTime() < t.until && !pm.playersRun(true) && o != null && !o.state.over()) return t.text;
        TAKEN.remove(key(pm));
        return "";
    }

    /** One machine, every 2 s. mine = a player's run, or one nobody minds any more. True = the machine is free now. */
    static boolean look(OrderManager om, UUID owner, ServerLevel lv, ProductionMachineBlockEntity pm, boolean mine, boolean attended) {
        GlobalPos k = key(pm);
        long now = lv.getGameTime();
        Taken was = TAKEN.get(k);
        if (was != null && was.worker && !attended) { TAKEN.remove(k); was = null; }   // its worker is gone
        if (was != null && !attended && !taken(om, pm).isEmpty()) pm.crewNote(taken(om, pm));
        if (!still(pm)) { SINCE.remove(k); return false; }
        long[] t = SINCE.computeIfAbsent(k, x -> new long[]{now, 0, 0});
        if (t[0] > now || t[2] != (mine ? 1 : 0)) { t[0] = now; t[2] = mine ? 1 : 0; }   // another run: its minute starts now
        if (!mine || now - t[0] < WAIT || now < t[1]) return false;
        t[1] = now + AGAIN;
        Order o = om.needs(owner, pm);
        if (o == null) return false;
        String why = pm.status() == Status.NO_INPUT ? "had no stock" : pm.status() == Status.OUTPUT_FULL ? "stood still, its output was full," : pm.status() == Status.NO_POWER ? "had no power" : "stood still (" + pm.status().text() + ")";
        if (pm.status() == Status.OUTPUT_FULL && !attended) empty(lv, owner, pm);
        pm.endAfterCycle();   // a part in work is finished, the goods stay inside
        SINCE.remove(k);
        TAKEN.put(k, new Taken("Your run " + why + " for a minute, so order #" + o.id + " uses this machine now. Nothing is lost.", now + SAY, o.id, attended));
        if (!attended) pm.crewNote(taken(om, pm));
        return true;
    }

    /** Its finished parts into the containers beside it, as far as they fit. */
    private static void empty(ServerLevel lv, UUID owner, ProductionMachineBlockEntity pm) {
        for (BlockPos n : Multiblock.neighbors(pm.getBlockPos(), pm.facing(), pm.machineType())) {
            if (!net.indcomplex.core.ChunkGate.has(lv, n) || !Sites.mayUse(lv, owner, n)) continue;
            var be = lv.getBlockEntity(n);
            if (be == null || !OrderManager.storage(be) || be instanceof net.indcomplex.ship.ShipCrateBE) continue;
            var h = Links.handler(lv, n);
            for (int i = ProductionMachineBlockEntity.OUT0; h != null && i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
                ItemStack s = pm.inv.getStackInSlot(i);
                if (!s.isEmpty()) pm.inv.setStackInSlot(i, ItemHandlerHelper.insertItemStacked(h, s.copy(), false));
            }
        }
    }

    static String run(ProductionMachineBlockEntity pm) { return pm.job() == null ? "a part" : ShopRegistry.jobName(pm.job()); }
    /** What a machine stands still on, short. */
    static String why(ProductionMachineBlockEntity pm) { String w = ShopRegistry.problem(pm); return w.isEmpty() ? pm.status().text() : w; }
}
