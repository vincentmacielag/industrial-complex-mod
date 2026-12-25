/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** "/indc check break": a machine broken in the middle of a job gives back every item, never one twice. Empty air high up, cleared again. */
public final class BreakCheck {
    private BreakCheck() {}

    public static void register() { Checks.add("break", BreakCheck::run); }

    private static final String[] CASES = {"broken mid job", "broken after the cycle finished", "saved and loaded mid job",
            "quality lab with a stack inside", "explosion", "broken at a part block", "save from before the list"};

    private static BlockPos at(int i) { return new BlockPos(3000 + i * 16, 250, 3000); }

    private static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        for (int i = 0; i < CASES.length + 6; i++) { BlockPos p = at(i); lv.setChunkForced(p.getX() >> 4, p.getZ() >> 4, true); }
        r.after(40, () -> next(r, lv, 0));
    }

    private static void next(Checks.Report r, ServerLevel lv, int i) {
        if (i >= CASES.length) {
            furnace(r, lv, at(CASES.length), () -> cnc(r, lv, at(CASES.length + 1), () ->
                    net.indcomplex.rules.TownBreakCheck.run(r, lv, at(CASES.length + 3), () -> {
                        for (int k = 0; k < CASES.length + 6; k++) { BlockPos p = at(k); lv.setChunkForced(p.getX() >> 4, p.getZ() >> 4, false); }
                        r.done();
                    })));
            return;
        }
        BlockPos o = at(i);
        boolean lab = i == 3;
        MachineType t = lab ? MachineType.QUALITY_LAB : MachineType.MANUAL_LATHE;
        clear(lv, o);
        if (!DevCommands.place(lv, o, Direction.SOUTH, t) || !(lv.getBlockEntity(o) instanceof ProductionMachineBlockEntity be)) {
            r.check("a machine can be placed: " + CASES[i], false);
            next(r, lv, i + 1);
            return;
        }
        DevCommands.load(be, "");
        // a name on every stack: what comes back must be the same stacks, not new ones of the same item
        for (int s : ProductionMachineBlockEntity.STOCK) {
            ItemStack st = be.inv.getStackInSlot(s);
            if (!st.isEmpty()) st.set(DataComponents.CUSTOM_NAME, Component.literal("stock " + s));
        }
        be.toggleRepeat();
        Map<String, Integer> loaded = count(be);
        r.after(5, () -> {
            boolean finish = i == 1;
            if (finish) be.devFinish();
            r.after(finish ? 3 : 1, () -> {
                r.check("in the right state: " + CASES[i], be.inProcess() != finish, "in process " + be.inProcess() + " " + be.status());
                Map<String, Integer> want = loaded;
                if (finish) {
                    want = count(be);
                    boolean out = false;
                    for (int s = ProductionMachineBlockEntity.OUT0; s < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; s++) out |= !be.inv.getStackInSlot(s).isEmpty();
                    r.check("the part was made", out);
                } else {
                    r.check("the job took its material out of the slots: " + CASES[i], !count(be).equals(loaded), count(be));
                }
                if (i == 2 || i == 6) {
                    CompoundTag tag = be.saveWithoutMetadata(lv.registryAccess());
                    if (i == 6) { tag.remove("used"); want = count(be); }   // an old save: only the slots, nothing guessed
                    be.takeContents();
                    be.loadWithComponents(tag, lv.registryAccess());
                }
                if (i == 4) lv.explode(null, o.getX() + .5, o.getY() + .5, o.getZ() - .7, 6f, Level.ExplosionInteraction.TNT);
                else if (i == 5) lv.destroyBlock(partOf(lv, o, t), false);
                else lv.removeBlock(o, false);
                r.check("the machine is gone: " + CASES[i], !(lv.getBlockEntity(o) instanceof ProductionMachineBlockEntity));
                Map<String, Integer> got = drops(lv, o);
                r.check("every item counted the same: " + CASES[i], got.equals(want), "before " + want + " after " + got);
                r.check("a second break gives nothing: " + CASES[i], be.takeContents().isEmpty());
                clear(lv, o);
                next(r, lv, i + 1);
            });
        });
    }

    /** A crucible furnace broken while it melts: the ore comes back with the fuel that was not burnt yet. */
    private static void furnace(Checks.Report r, ServerLevel lv, BlockPos o, Runnable then) {
        clear(lv, o);
        for (BlockPos p : Multiblock.cells(o, Direction.SOUTH, MachineType.CRUCIBLE)) lv.removeBlock(p, false);
        var st = net.indcomplex.metals.Metals.CRUCIBLE.get().defaultBlockState().setValue(MultiblockControllerBlock.FACING, Direction.SOUTH);
        lv.setBlock(o, st, 3);
        net.indcomplex.metals.Metals.CRUCIBLE.get().setPlacedBy(lv, o, st, null, ItemStack.EMPTY);
        if (!(lv.getBlockEntity(o) instanceof net.indcomplex.metals.SmelterBlockEntity be)) { r.check("a furnace can be placed", false); then.run(); return; }
        ItemStack ore = new ItemStack(Items.IRON_INGOT, 32);
        ore.set(DataComponents.CUSTOM_NAME, Component.literal("ore"));
        be.items.setStackInSlot(0, ore.copy());
        be.items.setStackInSlot(net.indcomplex.metals.SmelterBlockEntity.FUEL, new ItemStack(Items.COAL, 32));
        r.after(30, () -> {
            r.check("the furnace is melting and took its input", be.units > 0 && be.items.getStackInSlot(0).getCount() < 32, be.units);
            Map<String, Integer> want = new TreeMap<>();
            want.put(key(ore), 32);
            ItemStack fuel = be.items.getStackInSlot(net.indcomplex.metals.SmelterBlockEntity.FUEL);
            if (!fuel.isEmpty()) want.put(key(fuel), fuel.getCount());
            var tag = be.saveWithoutMetadata(lv.registryAccess());
            be.takeContents();
            be.loadWithComponents(tag, lv.registryAccess());
            lv.removeBlock(o, false);
            Map<String, Integer> got = drops(lv, o);
            r.check("every item counted the same: furnace broken while melting, after a save and a load", got.equals(want), "before " + want + " after " + got);
            clear(lv, o);
            then.run();
        });
    }

    /** A Desktop CNC broken while it cuts, and one that is stopped: the stock comes back either way. */
    private static void cnc(Checks.Report r, ServerLevel lv, BlockPos o, Runnable then) {
        BlockPos o2 = o.east(16);
        ItemStack stock = new ItemStack(Items.IRON_INGOT, 5);
        stock.set(DataComponents.CUSTOM_NAME, Component.literal("bar"));
        List<net.indcomplex.cnc.DesktopCncBlockEntity> both = new ArrayList<>();
        for (BlockPos p : new BlockPos[]{o, o2}) {
            clear(lv, p);
            lv.setBlock(p, net.indcomplex.cnc.Cnc.LATHE.get().defaultBlockState(), 3);
            if (!(lv.getBlockEntity(p) instanceof net.indcomplex.cnc.DesktopCncBlockEntity be)) { r.check("a Desktop CNC can be placed", false); then.run(); return; }
            be.inv.setStackInSlot(net.indcomplex.cnc.DesktopCncBlockEntity.STOCK, stock.copy());
            String why = be.start(net.indcomplex.cnc.CncSamples.defaultProgram(be.kind()), "check");
            r.check("the Desktop CNC starts and takes one stock", why == null && be.inv.getStackInSlot(0).getCount() == 4, why);
            both.add(be);
        }
        r.after(5, () -> {
            Map<String, Integer> want = Map.of(key(stock), 5);
            var be = both.get(0);
            var tag = be.saveWithoutMetadata(lv.registryAccess());
            be.takeContents();
            be.loadWithComponents(tag, lv.registryAccess());
            lv.removeBlock(o, false);
            Map<String, Integer> got = drops(lv, o);
            r.check("every item counted the same: Desktop CNC broken while cutting, after a save and a load", got.equals(want), "before " + want + " after " + got);
            clear(lv, o);
            both.get(1).stop();
            r.check("a stopped program gives its stock back", both.get(1).inv.getStackInSlot(0).getCount() == 5, both.get(1).inv.getStackInSlot(0));
            lv.removeBlock(o2, false);
            got = drops(lv, o2);
            r.check("every item counted the same: Desktop CNC stopped, then broken", got.equals(want), "before " + want + " after " + got);
            clear(lv, o2);
            then.run();
        });
    }

    private static BlockPos partOf(ServerLevel lv, BlockPos o, MachineType t) {
        for (BlockPos p : Multiblock.cells(o, Direction.SOUTH, t)) if (!p.equals(o)) return p;
        return o;
    }

    public static String key(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath() + s.getComponentsPatch(); }

    private static Map<String, Integer> count(ProductionMachineBlockEntity be) {
        Map<String, Integer> m = new TreeMap<>();
        for (int s = 0; s < be.inv.getSlots(); s++) { ItemStack st = be.inv.getStackInSlot(s); if (!st.isEmpty()) m.merge(key(st), st.getCount(), Integer::sum); }
        return m;
    }

    private static List<ItemEntity> lying(ServerLevel lv, BlockPos o) { return lv.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(7, 12, 7)); }

    public static Map<String, Integer> drops(ServerLevel lv, BlockPos o) {
        Map<String, Integer> m = new TreeMap<>();
        for (ItemEntity e : lying(lv, o)) {
            ItemStack st = e.getItem();
            if (st.getItem() instanceof MultiblockItem) continue;   // the machine itself
            m.merge(key(st), st.getCount(), Integer::sum);
        }
        return m;
    }

    public static void clear(ServerLevel lv, BlockPos o) { lying(lv, o).forEach(ItemEntity::discard); }
}
