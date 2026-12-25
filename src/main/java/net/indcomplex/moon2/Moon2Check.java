/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Jobs;
import net.indcomplex.moonbase.Base;
import net.indcomplex.moonbase.Moonbase;
import net.indcomplex.moonbase.Tubes;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

/** /indc check moon2. Records in memory, blocks high in the moon sky, cleaned up after. */
final class Moon2Check {
    private Moon2Check() {}

    /** Load and take back with a stand-in player at a made-up gantry: the record has to reach the disk within two seconds. */
    private static void station(Checks.Report r) {
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(r.server.overworld(),
                new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("indc-station".getBytes()), "indc_station"));
        BlockPos g = new BlockPos(29_000_000, -2000, 29_000_000);
        String key = Long.toString(g.asLong());
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(Moonbase.STATION.get()));
        String said = Station.act(p, g, "p:indc-check", "station_load");
        r.check("station module loads and leaves the pockets", Station.loaded(r.server, g) && p.getInventory().isEmpty(), said);
        r.after(60, () -> {
            r.check("station load is on disk without an autosave", onDisk(r, key));
            for (int i = 0; i < 36; i++) p.getInventory().items.set(i, new ItemStack(Items.COBBLESTONE, 64));
            Station.act(p, g, "p:indc-check", "station_back");
            r.check("a full inventory keeps the module on the gantry", Station.loaded(r.server, g));
            p.getInventory().clearContent();
            Station.act(p, g, "p:indc-check", "station_back");
            r.check("station module comes back once", !Station.loaded(r.server, g) && p.getInventory().countItem(Moonbase.STATION.get().asItem()) == 1);
            r.after(60, () -> {
                r.check("station take back is on disk without an autosave", !onDisk(r, key));
                p.getInventory().clearContent();
                r.done();
            });
        });
    }

    private static boolean onDisk(Checks.Report r, String key) {
        var file = r.server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data").resolve("indcomplex_moon2.dat");
        try {
            return java.nio.file.Files.exists(file) && net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap())
                    .getCompound("data").toString().contains(key);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void run(Checks.Report r) {
        for (String id : Moon2.MADE) {
            r.check(id + " has a job with real inputs", Jobs.get(id) != null && Jobs.get(id).inputs().stream().allMatch(i -> {
                ItemStack[] s = i.ingredient().getItems();
                return s.length > 0 && !s[0].isEmpty() && !s[0].is(Items.BARRIER);
            }));
        }
        for (String id : new String[] {"moon_oxygen_plant", "lunar_lab", "rover_charger", "company_flag", "sample_kit", "lunar_ice", "lunar_sample", "sample_report"})
            r.check(id + " has a buyer", !Moon2.on() || Shops.BUYERS.get("atlas_aerospace").of("indcomplex:" + id, 0) > 0);

        for (String id : new String[] {"indcomplex:lunar_ice", "indcomplex:lunar_sample", "indcomplex:sample_report"})
            r.check("no supplier sells " + id, net.indcomplex.economy.Catalog.suppliers().stream().noneMatch(s -> net.indcomplex.economy.Catalog.sells(s, id, 0)));
        CompoundTag plant = new CompoundTag();
        plant.putInt("ice", 10);
        Work.cook(plant, 100, true);
        Work.cook(plant, 100 + 5L * Work.PLANT_TICKS, true);
        r.check("10 ice make 2 oxygen and keep 2 ice", plant.getInt("oxygen") == 2 && plant.getInt("ice") == 2);
        plant.putInt("ice", 8);
        Work.cook(plant, 100000, false);
        r.check("no power makes nothing", plant.getInt("oxygen") == 2 && plant.getInt("ice") == 8);

        CompoundTag firsts = new CompoundTag();
        UUID a = UUID.randomUUID();
        r.check("a first pays once", Firsts.take(firsts, "p:" + a, a, "moon_crew") && !Firsts.take(firsts, "p:" + a, a, "moon_crew"));
        r.check("a new company of the same person earns nothing again", !Firsts.take(firsts, "b:99", a, "moon_crew"));

        r.check("weapons and cars are refused, the rover is not", Guards.banned(new ItemStack(Moon2.item("frag_grenade")))
                && !Guards.banned(new ItemStack(Moonbase.ROVER_ITEM.get())) && !Guards.banned(new ItemStack(Items.BREAD)));

        // two habitats get a tube with air in it, and the lander gets its solid insides, high above the ground
        var moon = r.server.getLevel(MoonTravel.MOON);
        r.check("moon dimension is there", moon != null);
        if (moon == null) { r.done(); return; }
        Tubes.check(r, moon);
        BlockPos c = new BlockPos(3000, 200, 3000);
        moon.getChunk(c);
        Visuals.shell(moon, c, 4);
        r.check("ship shell is solid", moon.getBlockState(c.above(2)).is(Moon2.SHELL.get()));
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-2, 0, -2), c.offset(2, 3, 2))) moon.removeBlock(q, false);
        station(r);
    }
}
