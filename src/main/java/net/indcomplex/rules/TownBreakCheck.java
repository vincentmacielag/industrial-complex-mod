/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rules;

import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.machine.*;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.storage.StorageBE;
import net.indcomplex.storage.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

/** The town part of "/indc check break": explosions in a town zone, on free and bought land, and a repair that is dropped. */
public final class TownBreakCheck {
    private TownBreakCheck() {}

    public static void run(Checks.Report r, ServerLevel lv, BlockPos o, Runnable done) {
        free(r, lv, o, false, false, () -> free(r, lv, o.east(16), true, false, () ->
                free(r, lv, o, false, true, () -> free(r, lv, o.east(16), true, true, () -> bought(r, lv, o.east(32), done)))));
    }

    private static void zone(ServerLevel lv, BlockPos o) {
        Rules.registerZone(lv, o, 4);
        Rebuild.zonesAt = -1_000_000;
    }

    private static void unzone(ServerLevel lv, BlockPos o) {
        RulesData d = RulesData.get(lv);
        d.extraZones.rem(o.asLong());
        d.extraHalf.remove(o.asLong());
        d.setDirty();
        Rebuild.zonesAt = -1_000_000;
    }

    private static ProductionMachineBlockEntity lathe(Checks.Report r, ServerLevel lv, BlockPos o) {
        BreakCheck.clear(lv, o);
        if (DevCommands.place(lv, o, Direction.SOUTH, MachineType.MANUAL_LATHE) && lv.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) {
            DevCommands.load(be, "");
            for (int s : ProductionMachineBlockEntity.STOCK) {
                ItemStack st = be.inv.getStackInSlot(s);
                if (!st.isEmpty()) st.set(DataComponents.CUSTOM_NAME, Component.literal("stock " + s));
            }
            be.toggleRepeat();
            return be;
        }
        r.check("a machine can be placed in the town test", false);
        return null;
    }

    private static void add(Map<String, Integer> to, ItemStack s) { if (!s.isEmpty()) to.merge(BreakCheck.key(s), s.getCount(), Integer::sum); }

    private static Map<String, Integer> slots(ProductionMachineBlockEntity be) {
        Map<String, Integer> m = new TreeMap<>();
        for (int i = 0; i < be.inv.getSlots(); i++) add(m, be.inv.getStackInSlot(i));
        return m;
    }

    private static void boom(ServerLevel lv, BlockPos o) { lv.explode(null, o.getX() + .5, o.getY() + .5, o.getZ() - .7, 6f, Level.ExplosionInteraction.TNT); }

    /** A free lot in a town: the explosion drops what the machine holds, the repair brings it back empty, or (built over) not at all. */
    private static void free(Checks.Report r, ServerLevel lv, BlockPos o, boolean builtOver, boolean atController, Runnable then) {
        // an explosion takes the cells in any order; atController takes the machine's own cell first, so the saved repair is what is tested
        String name = (atController ? "taken for repair at its own cell" : "town explosion on a free lot") + (builtOver ? ", gap built over before the repair" : ", then repaired");
        zone(lv, o);
        ProductionMachineBlockEntity be = lathe(r, lv, o);
        if (be == null) { unzone(lv, o); then.run(); return; }
        Map<String, Integer> loaded = slots(be);
        r.after(5, () -> {
            if (atController) {
                r.check("the repair list took the machine: " + name, Rebuild.capture(lv, RulesData.get(lv), o));
                Rebuild.silentRemove(lv, o);
            } else boom(lv, o);
            Map<String, Integer> got = BreakCheck.drops(lv, o);
            BreakCheck.clear(lv, o);
            r.check("the machine is gone: " + name, !(lv.getBlockEntity(o) instanceof ProductionMachineBlockEntity));
            if (builtOver) for (BlockPos p : Multiblock.cells(o, Direction.SOUTH, MachineType.MANUAL_LATHE)) lv.setBlock(p, Blocks.OBSIDIAN.defaultBlockState(), 3);
            Rebuild.makeAllDue(lv.getServer());
            r.after(60, () -> {
                BreakCheck.drops(lv, o).forEach((k, v) -> got.merge(k, v, Integer::sum));
                if (lv.getBlockEntity(o) instanceof ProductionMachineBlockEntity back) slots(back).forEach((k, v) -> got.merge(k, v, Integer::sum));
                if (atController) r.check(builtOver ? "nothing is put back where something was built" : "the machine comes back empty",
                        builtOver ? !(lv.getBlockEntity(o) instanceof ProductionMachineBlockEntity)
                                : lv.getBlockEntity(o) instanceof ProductionMachineBlockEntity e && slots(e).isEmpty() && !e.inProcess());
                r.check("every item counted the same: " + name, got.equals(loaded), "before " + loaded + " after " + got);
                for (BlockPos p : Multiblock.cells(o, Direction.SOUTH, MachineType.MANUAL_LATHE)) {
                    if (lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity m) m.takeContents();
                    lv.removeBlock(p, false);
                }
                BreakCheck.clear(lv, o);
                unzone(lv, o);
                then.run();
            });
        });
    }

    /** A bought lot inside a town zone: a machine mid job and a shelf with items, both still standing with everything after an explosion. */
    private static void bought(Checks.Report r, ServerLevel lv, BlockPos o, Runnable then) {
        String name = "explosion on a bought lot in a town";
        PropertyData pd = PropertyData.get(lv);
        Claim c = new Claim(Claim.Kind.DEED, 987654);
        c.owner = UUID.randomUUID();
        c.x0 = o.getX() - 5; c.x1 = o.getX() + 6; c.z0 = o.getZ() - 5; c.z1 = o.getZ() + 5;
        pd.deeds.add(c);
        zone(lv, o);
        Runnable end = () -> { pd.deeds.remove(c); unzone(lv, o); then.run(); };
        ProductionMachineBlockEntity be = lathe(r, lv, o);
        BlockPos shelf = o.west(2);
        lv.setBlock(shelf, Storage.WALL_SHELF.get().defaultBlockState(), 3);
        if (be == null || !(lv.getBlockEntity(shelf) instanceof StorageBE sb)) { r.check("a machine and a shelf can be placed on the bought lot", false); end.run(); return; }
        ItemStack kept = new ItemStack(Items.DIAMOND, 7);
        sb.setItem(0, kept.copy());
        Map<String, Integer> want = slots(be);
        add(want, kept);
        r.after(5, () -> {
            boom(lv, o);
            Rebuild.makeAllDue(lv.getServer());
            r.after(60, () -> {
                Map<String, Integer> got = BreakCheck.drops(lv, o);
                if (lv.getBlockEntity(o) instanceof ProductionMachineBlockEntity m) {
                    for (ItemStack s : m.takeContents()) add(got, s);
                }
                if (lv.getBlockEntity(shelf) instanceof StorageBE s2) for (int i = 0; i < s2.getContainerSize(); i++) add(got, s2.getItem(i));
                r.check("every item counted the same: " + name, got.equals(want), "before " + want + " after " + got);
                for (BlockPos p : Multiblock.cells(o, Direction.SOUTH, MachineType.MANUAL_LATHE)) lv.removeBlock(p, false);
                if (lv.getBlockEntity(shelf) instanceof StorageBE s3) s3.clearContent();
                lv.removeBlock(shelf, false);
                BreakCheck.clear(lv, o);
                end.run();
            });
        });
    }
}
