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
import net.indcomplex.machine.BreakCheck;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.RefineryBlockEntity;
import net.indcomplex.power.Gen;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.power.Power;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.TreeMap;

/** The generator and refinery points of "/indc check dockback": broken by hand, by an explosion, and taken for a town repair. */
public final class FuelKeepCheck {
    private FuelKeepCheck() {}

    private static final String[] HOW = {"broken", "exploded", "taken for a town repair"};

    public static void run(Checks.Report r, BlockPos o, Runnable done) {
        ServerLevel lv = r.server.overworld();
        for (int i = 0; i < 6; i++) { BlockPos p = o.east(i * 16); lv.setChunkForced(p.getX() >> 4, p.getZ() >> 4, true); }
        r.after(40, () -> next(r, lv, o, 0, () -> {
            for (int i = 0; i < 6; i++) { BlockPos p = o.east(i * 16); lv.setChunkForced(p.getX() >> 4, p.getZ() >> 4, false); }
            done.run();
        }));
    }

    private static void place(ServerLevel lv, BlockPos o, MultiblockControllerBlock b) {
        var s = b.defaultBlockState().setValue(MultiblockControllerBlock.FACING, Direction.SOUTH);
        lv.setBlock(o, s, 3);
        b.setPlacedBy(lv, o, s, null, ItemStack.EMPTY);
    }

    private static void next(Checks.Report r, ServerLevel lv, BlockPos base, int i, Runnable then) {
        if (i >= 6) { then.run(); return; }
        BlockPos o = base.east(i * 16);
        boolean gen = i < 3;
        int how = i % 3;
        String name = (gen ? "generator " : "refinery ") + HOW[how];
        BreakCheck.clear(lv, o);
        place(lv, o, gen ? Power.GENS.get(Gen.DIESEL).get() : Oil.REFINERY.get());
        Map<String, Integer> want = new TreeMap<>();
        if (gen && lv.getBlockEntity(o) instanceof GeneratorBE g) {
            g.enabled = false;
            // one barrel, 5 L from a jerrycan, nothing else: the barrel is whole and comes back, the litres do not
            ItemStack barrel = new ItemStack(Oil.FUEL_ITEM.get(), 1);
            r.check("the tank takes a barrel and litres: " + name, g.addFuel(barrel, false) == 1 && g.addLitres(5) == 5, g.fuel);
            want.put(BreakCheck.key(barrel), 1);
        } else if (!gen && lv.getBlockEntity(o) instanceof RefineryBlockEntity b) {
            b.crude = 0; b.fuel = 40; b.jetOut = 3;
            want.put(BreakCheck.key(new ItemStack(Oil.FUEL_ITEM.get())), 40);
            want.put(BreakCheck.key(new ItemStack(Oil.JET_ITEM.get())), 3);
        } else {
            r.check("it can be placed: " + name, false);
            next(r, lv, base, i + 1, then);
            return;
        }
        r.after(3, () -> {
            if (gen && lv.getBlockEntity(o) instanceof GeneratorBE g) {   // through a save and a load
                var tag = g.saveWithoutMetadata(lv.registryAccess());
                g.takeContents();
                g.loadWithComponents(tag, lv.registryAccess());
            }
            if (how == 0) lv.removeBlock(o, false);
            else if (how == 1) lv.explode(null, o.getX() + .5, o.getY() + .5, o.getZ() - .7, 6f, Level.ExplosionInteraction.TNT);
            else {
                r.check("the repair list took it: " + name, Rebuild.capture(lv, RulesData.get(lv), o));
                Rebuild.silentRemove(lv, o);
            }
            Map<String, Integer> got = BreakCheck.drops(lv, o);
            got.keySet().removeIf(k -> k.startsWith("dirt") || k.startsWith(BreakCheck.key(new ItemStack(Items.COBBLESTONE))));
            BreakCheck.clear(lv, o);
            if (how == 2) Rebuild.makeAllDue(lv.getServer());
            r.after(how == 2 ? 60 : 2, () -> {
                BreakCheck.drops(lv, o).forEach((k, v) -> got.merge(k, v, Integer::sum));
                if (how == 2) {
                    r.check("it is back: " + name, gen ? lv.getBlockEntity(o) instanceof GeneratorBE : lv.getBlockEntity(o) instanceof RefineryBlockEntity);
                    if (lv.getBlockEntity(o) instanceof RefineryBlockEntity b) r.check("the repaired refinery is empty", b.crude == 0 && b.fuel == 0 && b.jetOut == 0, b.fuel + " " + b.jetOut);
                    if (lv.getBlockEntity(o) instanceof GeneratorBE g) {
                        r.check("the repaired generator keeps only the litres", g.fuel == 5 * Gen.DIESEL.litreTicks() && g.takeContents().isEmpty(), g.fuel);
                    }
                }
                r.check("every item counted the same: " + name, got.equals(want), "want " + want + " got " + got);
                for (BlockPos p : Multiblock.cells(o, Direction.SOUTH, gen ? Gen.DIESEL.type : net.indcomplex.machine.MachineType.REFINERY)) {
                    if (lv.getBlockEntity(p) instanceof net.indcomplex.machine.KeepsMaterial k) k.takeContents();
                    lv.removeBlock(p, false);
                }
                BreakCheck.clear(lv, o);
                next(r, lv, base, i + 1, then);
            });
        });
    }
}
