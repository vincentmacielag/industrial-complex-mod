/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.lab;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Jobs;
import net.indcomplex.moonbase.Base;
import net.indcomplex.moonbase.Moonbase;
import net.indcomplex.space.moon.terrain.MoonTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** /indc check moonsci: machines high above the Moon ground, a rover and a base record in memory; cleans up. */
final class LabCheck {
    private LabCheck() {}
    private static LabBE set(ServerLevel lv, BlockPos p, LabKind k) {
        lv.setBlock(p, Lab.BLOCKS.get(k).get().defaultBlockState(), 2);
        return (LabBE) lv.getBlockEntity(p);
    }
    private static int out(LabBE be, Item i) { int n = 0; for (int k = LabBE.IN; k < LabBE.SLOTS; k++) if (be.items.getStackInSlot(k).is(i)) n += be.items.getStackInSlot(k).getCount(); return n; }

    static void run(Checks.Report r) {
        for (String id : Lab.MADE) r.check(id + " can be made and sold", Jobs.get(id) != null && Jobs.get(id).inputs().stream().allMatch(i -> {
            ItemStack[] s = i.ingredient().getItems();
            return s.length > 0 && !s[0].is(Items.BARRIER) && !s[0].isEmpty();
        }) && (!Lab.on() || Shops.BUYERS.get(Moonbase.BUYER).of("indcomplex:" + id, 0) > 0));
        for (String id : Lab.SAMPLES) if (Lab.find(id) == null) net.indcomplex.IndComplex.LOG.info("CHECK moonsci note: no sample {} in this build", id);
        ServerLevel moon = r.server.getLevel(Moonbase.MOON);
        r.check("moon is there", moon != null);
        if (moon == null) { r.done(); return; }
        BlockPos o = new BlockPos(3100, 200, 3100);
        moon.getChunk(o);
        LabData data = LabData.get(r.server);
        String cell = LabData.cell(o.getX(), o.getZ(), LabBE.CELL);
        data.bag("drilled").remove(cell);
        for (LabKind k : LabKind.values()) r.check(k.id + " has a machine behind it", set(moon, o, k) != null && moon.getBlockEntity(o) instanceof LabBE b && b.kind() == k);
        moon.setBlock(o, Blocks.AIR.defaultBlockState(), 2);

        LabBE ice = set(moon, o, LabKind.ELECTRO);
        ice.put(new ItemStack(net.indcomplex.moon2.Moon2.ICE.get(), 8), false);
        ice.step(moon, 20, false);
        r.check("no power, no work, nothing eaten", ice.left == 0 && ice.count(net.indcomplex.moon2.Moon2.ICE.get().asItem()) == 8);
        for (int i = 0; i < 81; i++) ice.step(moon, 20, true);
        Item ox = Lab.find("liquid_oxygen");
        r.check("8 ice make 4 water and 2 oxygen", out(ice, Lab.WATER.get()) == 4 && out(ice, ox) == 2, out(ice, Lab.WATER.get()) + "/" + out(ice, ox));
        ice.put(new ItemStack(net.indcomplex.moon2.Moon2.ICE.get(), 4), false);
        ice.put(new ItemStack(Items.COAL), false);
        for (int i = 0; i < 60; i++) ice.step(moon, 20, true);
        r.check("coal and ice make methane", out(ice, Lab.find("liquid_methane")) == 1 && ice.count(Items.COAL) == 0);
        ice.put(new ItemStack(net.indcomplex.moon2.Moon2.ICE.get(), 4), false);
        ice.step(moon, 20, true);
        CompoundTag saved = ice.saveWithoutMetadata(r.server.registryAccess());
        LabBE again = new LabBE(o, ice.getBlockState());
        again.loadWithComponents(saved, r.server.registryAccess());
        r.check("a running machine survives a save", again.left == ice.left && again.left > 0 && out(again, ox) == out(ice, ox));
        int back = 0;
        for (ItemStack st : ice.empty()) if (st.is(net.indcomplex.moon2.Moon2.ICE.get().asItem())) back += st.getCount();
        r.check("breaking it half way gives the ice back", back == 4, back);
        moon.setBlock(o, Blocks.AIR.defaultBlockState(), 2);

        // 041: the core matches the ground
        int[] land = {0, 0, 0};
        boolean fits = true;
        int sx = net.indcomplex.space.moon.MoonTravel.SITE.getX(), sz = net.indcomplex.space.moon.MoonTravel.SITE.getZ();
        for (int x = sx - 1400; x < sx + 1400; x += 100) for (int z = sz - 1400; z < sz + 1400; z += 100) {
            var reg = net.indcomplex.space.science.MoonRegions.of(x, z);
            ItemStack got = LabBE.core(x, z);
            land[reg.ordinal()]++;
            fits &= got.is(Lab.find("basalt_core")) == (reg == net.indcomplex.space.science.MoonRegions.Region.MARIA) && got.is(Lab.find("polar_ice_core")) == (reg == net.indcomplex.space.science.MoonRegions.Region.POLAR) && !got.isEmpty();
        }
        r.check("basalt only on the dark plains, ice only in the polar shade", fits && land[0] > 0 && land[1] > 0 && land[2] > 0, java.util.Arrays.toString(land));
        ItemStack here = LabBE.core(o.getX(), o.getZ());
        Item basalt = here.getItem();
        moon.setBlock(o.below(), MoonTerrain.REGOLITH.get().defaultBlockState(), 2);
        LabBE drill = set(moon, o, LabKind.DRILL);
        drill.put(new ItemStack(Lab.TUBE.get(), 8), false);
        for (int i = 0; i < 180 * 5; i++) drill.step(moon, 20, true);
        if (basalt == null) r.check("without cores in this build the drill says so", !drill.why.isEmpty() && drill.count(Lab.TUBE.get()) == 8, drill.why);
        else r.check("three cores from one patch, no more", out(drill, basalt) == 3 * here.getCount() && drill.count(Lab.TUBE.get()) == 5, drill.why);
        data.bag("drilled").remove(cell);
        data.setDirty();
        drill.items.setSize(LabBE.SLOTS);
        // 041: loose samples tell less and less in a day, better ones never stop counting
        String tester = "00000000-0000-4000-8000-00000000c041";
        data.bag("soil").remove("p:" + tester);
        LabBE soil = set(moon, o, LabKind.ANALYSER);
        soil.by = tester;
        Item rock = Lab.find("moon_rock");
        int used = 0, results = 0;
        for (int turn = 0; turn < 20; turn++) {
            for (int i = 0; i < LabBE.IN; i++) soil.items.setStackInSlot(i, ItemStack.EMPTY);
            soil.items.setStackInSlot(0, new ItemStack(rock, 64));
            soil.items.setStackInSlot(1, new ItemStack(Lab.CARTRIDGE.get(), 1));
            for (int i = 0; i < 241; i++) soil.step(moon, 20, true);
            used += 64 - soil.count(rock);
            results += out(soil, Lab.DATA.get());
            for (int i = LabBE.IN; i < LabBE.SLOTS; i++) soil.items.setStackInSlot(i, ItemStack.EMPTY);
        }
        r.check("12 results a day out of loose rock, 112 rocks for them", results == 12 && used == 112, results + " results, " + used + " rocks, " + soil.why);
        soil.items.setStackInSlot(0, new ItemStack(Lab.find("polar_ice_core"), 1));
        soil.items.setStackInSlot(1, new ItemStack(Lab.CARTRIDGE.get(), 1));
        for (int i = 0; i < 241; i++) soil.step(moon, 20, true);
        r.check("an ice core still gives 3 that day", out(soil, Lab.DATA.get()) == 3, out(soil, Lab.DATA.get()));
        CompoundTag kept = soil.saveWithoutMetadata(r.server.registryAccess());
        LabBE loaded = new LabBE(o, soil.getBlockState());
        loaded.loadWithComponents(kept, r.server.registryAccess());
        CompoundTag file = data.save(new CompoundTag(), r.server.registryAccess());
        r.check("the count and who set it down are saved", loaded.by.equals(tester) && file.getCompound("root").getCompound("soil").getCompound("p:" + tester).getInt("n") == 12);
        data.bag("soil").getCompound("p:" + tester).putLong("day", net.indcomplex.economy.Bank.day(r.server) - 1);
        r.check("a new day starts at 4 again", Soil.need(r.server, "p:" + tester, new ItemStack(rock)) == 4);
        data.bag("soil").remove("p:" + tester);
        data.setDirty();
        soil.empty();
        moon.setBlock(o, Blocks.AIR.defaultBlockState(), 2);
        LabBE bake = set(moon, o, LabKind.EXTRACTOR);
        for (int i = 0; i < 90; i++) bake.step(moon, 20, true);
        r.check("dust under it becomes oxygen", out(bake, ox) == 1);
        bake.items.setSize(LabBE.SLOTS);

        LabBE look = set(moon, o, LabKind.ANALYSER), cold = set(moon, o.east(2), LabKind.FREEZER);
        Item sample = Lab.find("lunar_sample"), core = Lab.find("polar_ice_core");
        look.put(new ItemStack(Lab.CARTRIDGE.get(), 3), false);
        look.put(new ItemStack(sample), false);
        for (int i = 0; i < 240; i++) look.step(moon, 20, true);
        r.check("a sample and a cartridge make 2 data", out(look, Lab.DATA.get()) == 2 && look.count(Lab.CARTRIDGE.get()) == 2);
        LabBE.LOADED.add(cold);
        cold.put(new ItemStack(core == null ? sample : core), false);
        for (int i = 0; i < 240; i++) look.step(moon, 20, true);
        r.check("it helps itself from the freezer", out(look, Lab.DATA.get()) == (core == null ? 4 : 6) && cold.count(core == null ? sample : core) == 0);
        LabBE mast = set(moon, o.west(2), LabKind.MAST);
        LabBE.LOADED.add(mast);
        r.check("a mast gives power", look.powered());
        look.items.setSize(LabBE.SLOTS);
        look.put(new ItemStack(Lab.CARTRIDGE.get(), 64), false);
        look.put(new ItemStack(Lab.CARTRIDGE.get(), 64), false);
        look.step(moon, 20, true);
        r.check("two stacks of cartridges are not taken for samples", look.left == 0 && look.count(Lab.CARTRIDGE.get()) == 128, look.count(Lab.CARTRIDGE.get()));
        look.items.setSize(LabBE.SLOTS);
        for (int i = 0; i < LabBE.IN; i++) look.pipes.insertItem(i, new ItemStack(sample, 64), false);
        r.check("a pipe leaves room for cartridges", look.count(sample) == 128 && look.pipes.insertItem(2, new ItemStack(Lab.CARTRIDGE.get()), false).isEmpty(), look.count(sample));
        look.items.setSize(LabBE.SLOTS);
        net.minecraft.world.level.block.Block dark = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.indcomplex.core.Reg.id("moon_basalt"));
        if (dark != Blocks.AIR) {
            moon.setBlock(o.below(), dark.defaultBlockState(), 2);
            LabBE plains = set(moon, o, LabKind.EXTRACTOR);
            plains.step(moon, 20, true);
            r.check("machines work on basalt too", plains.left > 0, plains.why);
        }
        LabBE print = set(moon, o, LabKind.PRINTER);
        print.put(new ItemStack(Lab.WATER.get(), 2), false);
        for (int i = 0; i < 80; i++) print.step(moon, 20, true);
        r.check("water and dust make 16 bricks", out(print, Lab.BRICK.get().asItem()) == 16);
        print.items.setSize(LabBE.SLOTS);
        for (BlockPos p : new BlockPos[]{o, o.east(2), o.west(2), o.below()}) moon.setBlock(p, Blocks.AIR.defaultBlockState(), 2);

        // the base store: nothing lost, nothing doubled
        CompoundTag b = new CompoundTag();
        Base.stash(b, new ItemStack(sample, 70), r.server);
        Base.stash(b, new ItemStack(Lab.CARTRIDGE.get(), 5), r.server);
        r.check("store counts", Base.stored(b, sample) == 70 && Base.stored(b, Lab.CARTRIDGE.get()) == 5);
        r.check("store gives out what it has", Base.draw(b, sample, 66, r.server) == 66 && Base.draw(b, sample, 9, r.server) == 4 && Base.stored(b, sample) == 0 && Base.stored(b, Lab.CARTRIDGE.get()) == 5);
        Scientists.work(r.server, "p:check", b);
        r.check("no scientist, no work", !b.contains("sciGives"));
        for (String type : new String[]{"power", "lab"}) {
            CompoundTag m = new CompoundTag();
            m.putString("type", type);
            m.putInt("ticks", 1 << 20);
            Base.list(b, "modules").add(m);
        }
        b.putInt("sci", 2);
        Base.stash(b, new ItemStack(sample), r.server);
        Scientists.work(r.server, "p:check", b);
        r.check("nobody there to pay: nothing is used up", Base.finished(b, "lab") && Base.powered(b) && !b.contains("sciGives") && Base.stored(b, sample) == 1 && !b.getString("sciWait").isEmpty(), b.getString("sciWait"));
        b.putInt("sciGives", 2);
        b.putInt("sciLeft", 200);
        Scientists.work(r.server, "p:check", b);
        r.check("a paid result ends in the store", Base.stored(b, Lab.DATA.get()) == 2 && !b.contains("sciGives"));

        var rover = Moonbase.ROVER.get().create(moon);
        rover.hold.setItem(0, new ItemStack(Lab.RIG.get()));
        r.check("the rig counts as fitted from the locker", Survey.fitted(rover) == Lab.on());
        r.done();
    }
}
