/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Jobs;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** /indc check moonbase. Works on a record of its own in memory and on blocks high in the air, then cleans up. */
final class MoonbaseCheck {
    private MoonbaseCheck() {}

    static void run(Checks.Report r) {
        for (String id : Moonbase.SOLD) {
            r.check(id + " has a job", Jobs.get(id) != null);
            r.check(id + " has a buyer", Shops.BUYERS.get(Moonbase.BUYER).of("indcomplex:" + id, 0) > 0 || !Moonbase.on());
            r.check(id + " ingredients exist", Jobs.get(id) != null && Jobs.get(id).inputs().stream().allMatch(i -> {
                ItemStack[] s = i.ingredient().getItems();
                return s.length > 0 && !s[0].is(Items.BARRIER) && !s[0].isEmpty();
            }));
        }
        for (ModulePlans.Type t : ModulePlans.TYPES) r.check(t.id() + " has a kit", Moonbase.KITS.contains(ModulePlans.kit(t)));

        // cargo lands into kits, robots and the store; nothing is lost
        var server = r.server;
        CompoundTag b = new CompoundTag();
        ListTag cargo = new ListTag();
        for (ItemStack st : new ItemStack[]{new ItemStack(Moonbase.item("hab_kit"), 2), new ItemStack(Moonbase.item("power_kit")),
                new ItemStack(Moonbase.BUILDER.get(), 3), new ItemStack(Items.BREAD, 5)}) cargo.add(st.save(server.registryAccess()));
        Base.land(b, cargo, server);
        r.check("kits arrive", Base.kits(b).getInt("hab_kit") == 2 && Base.kits(b).getInt("power_kit") == 1);
        r.check("two robots work, the third is stored", b.getInt("robots") == 2 && Base.list(b, "store").size() == 2);

        Base.build(b, "power");
        Base.build(b, "hab");
        r.check("building uses the kit", Base.kits(b).getInt("hab_kit") == 1 && Base.list(b, "modules").size() == 2);
        Base.build(b, "hab");
        Base.cancel(b, 2);
        r.check("cancel returns the kit", Base.kits(b).getInt("hab_kit") == 1 && Base.list(b, "modules").size() == 2);
        r.check("no third habitat without a kit or spot", Base.list(b, "modules").size() == 2 && !Base.powered(b));
        for (int i = 0; i < 200; i++) {
            Base.work(b, 2, 1);
            for (Tag m : Base.list(b, "modules")) if (((CompoundTag) m).getInt("stall") > 0) ((CompoundTag) m).putInt("stall", 0);
        }
        r.check("two builders finish both", !Base.pending(b) && Base.powered(b));

        // a habitat goes up high in the air and never replaces what a player put there
        ServerLevel lv = server.overworld();
        BlockPos o = new BlockPos(2000, 220, 2000);
        ModulePlans.Type hab = ModulePlans.type("hab");
        lv.getChunk(o);
        lv.getChunk(o.offset(8, 0, 8));
        lv.getChunk(o.offset(-8, 0, -8));
        BlockPos mine = o.offset(4, 1, 0);
        lv.setBlock(mine, Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
        CompoundTag m = new CompoundTag();
        m.putString("type", "hab");
        m.putInt("ticks", Base.MODULE_TICKS / 2);
        Base.place(lv, hab, o, m, "check/hab");
        r.check("half built: floor yes, roof no", lv.getBlockState(o.offset(2, 0, 2)).is(Moonbase.SHELL.get()) && lv.getBlockState(o.offset(0, 4, 0)).isAir());
        m.putInt("ticks", Base.MODULE_TICKS);
        Base.place(lv, hab, o, m, "check/hab2");
        r.check("finished: roof, airlock and console", lv.getBlockState(o.offset(0, 4, 0)).is(Moonbase.SHELL.get())
                && lv.getBlockState(o.offset(0, 1, 4)).is(Moonbase.AIRLOCK.get()) && lv.getBlockState(o.offset(0, 1, -3)).is(Moonbase.CONSOLE.get()));
        r.check("the player's block stays", lv.getBlockState(mine).is(Blocks.DIAMOND_BLOCK));
        // 040 moonsci: a module of an older version gets the new parts; what a player put there and the tube doors stay, and a second pass changes nothing
        lv.setBlock(o.offset(-4, 2, 1), Moonbase.WINDOW.get().defaultBlockState(), 2);
        lv.setBlock(o.offset(1, 1, 1), Moonbase.HULL.get().defaultBlockState(), 2);
        lv.setBlock(o.offset(-4, 1, 0), Moonbase.AIRLOCK.get().defaultBlockState(), 2);
        Base.place(lv, hab, o, m, "check/hab3");
        r.check("an old module is brought up to date", lv.getBlockState(o.offset(-4, 2, 1)).is(Moonbase.SHELL.get()) && lv.getBlockState(o.offset(1, 1, 1)).isAir()
                && lv.getBlockState(o.offset(-4, 1, 0)).is(Moonbase.AIRLOCK.get()) && lv.getBlockState(mine).is(Blocks.DIAMOND_BLOCK));
        for (ModulePlans.Type t : ModulePlans.TYPES) r.check(t.id() + " has a layout", ModulePlans.pieces(t, o).size() > 80);
        for (var box = ModulePlans.outer(hab, o); ; ) {
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 4, box.maxZ()))
                lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            break;
        }
        // a station module goes up in free space only, and packs back exactly once
        BlockPos so = new BlockPos(2040, 220, 2000);
        lv.getChunk(so);
        lv.getChunk(so.offset(0, 0, 9));
        lv.getChunk(so.offset(-6, 0, 0));
        net.minecraft.core.Direction f = net.minecraft.core.Direction.SOUTH;
        java.util.UUID who = java.util.UUID.randomUUID();
        lv.setBlock(so.offset(0, 4, 4), Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
        r.check("no station through a player's block", StationItem.setUp(lv, so, f, who) != null && lv.getBlockState(so).isAir());
        lv.setBlock(so.offset(0, 4, 4), Blocks.AIR.defaultBlockState(), 3);
        r.check("station module goes up", StationItem.setUp(lv, so, f, who) == null && lv.getBlockState(StationItem.core(so, f)).is(Moonbase.STATION_CORE.get()));
        r.check("inside it is a room", StationItem.inside(lv, so.offset(0, 2, 3)) && !StationItem.inside(lv, so.offset(0, 6, 3)));
        r.check("packs up once", StationItem.packUp(lv, StationItem.core(so, f), null) && !StationItem.packUp(lv, StationItem.core(so, f), null)
                && lv.getBlockState(so).isAir());

        // the rover: seats, cargo and nothing to run out of
        Rover rover = Moonbase.ROVER.get().create(lv);
        r.check("rover", rover != null && rover.maxSeats() == 2 && rover.hold.getContainerSize() == 27 && !rover.needsFuel());
        if (rover != null) {
            rover.hold.setItem(3, new ItemStack(Items.BREAD, 7));
            CompoundTag saved = rover.saveWithoutId(new CompoundTag());
            Rover again = Moonbase.ROVER.get().create(lv);
            again.load(saved);
            r.check("rover cargo survives a save", again.hold.countItem(Items.BREAD) == 7);
        }
        lv.getChunk(o);
        r.check("the telescope reports", !TelescopeBlock.report(lv, so).isEmpty());
        r.done();
    }
}
