/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.plants;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.ListPaid;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.power.Gen;
import net.indcomplex.turnkey.power.SiteKw;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** /indc check plants */
public final class PlantsCheck {
    private PlantsCheck() {}

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        // every new good has a way to be made and a price
        for (var i : Plants.ITEMS) {
            String id = BuiltInRegistries.ITEM.getKey(i.get()).toString();
            r.check(id + " is made by a job and priced", Prices.base(id) > 0 && Jobs.forPricing().stream().anyMatch(j -> j.output().get() == i.get()), Prices.base(id));
        }
        for (String id : new String[]{"indcomplex:humanoid_robot", "indcomplex:machine_build_bench"}) r.check(id + " is priced", Prices.base(id) > 0, Prices.base(id));

        // the bench: fit every part of the best toolroom lathe, save and load, assemble
        BlockPos base = lv.getSharedSpawnPos().atY(200);
        lv.getChunk(base.getX() >> 4, base.getZ() >> 4);
        lv.setBlock(base, Plants.BENCH.get().defaultBlockState(), 3);
        if (!r.check("the bench has its block entity", lv.getBlockEntity(base) instanceof Build.BenchBE)) { r.done(); return; }
        Build.BenchBE bench = (Build.BenchBE) lv.getBlockEntity(base);
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(lv);
        p.getInventory().clearContent();
        String[] ids = {"cast_machine_base", "linear_rail_set", "ground_ball_screw_set", "highspeed_spindle", "servo_drive_kit", "control_cabinet", "machine_enclosure"};
        r.check("an empty bench assembles nothing", bench.assemble().isEmpty());
        for (String id : ids) {
            p.getInventory().add(new ItemStack(Build.item(id), 2));
            bench.fit(p, id);
        }
        int left = 0;
        for (String id : ids) left += p.getInventory().countItem(Build.item(id));
        r.check("fitting takes exactly the parts of the class", left == ids.length, left);
        var tag = bench.saveWithoutMetadata(lv.registryAccess());
        bench.loadWithComponents(tag, lv.registryAccess());
        r.check("fitted parts survive a save and load", bench.complete() && bench.spec().split(",").length == 7, bench.spec());
        String spec = bench.spec();
        ItemStack built = bench.assemble();
        long dealer = Prices.base("indcomplex:" + MachineType.TOOLROOM_LATHE.id), parts = Build.partsValue(MachineType.TOOLROOM_LATHE, spec);
        r.check("assembly gives one machine that remembers its parts", built.getCount() == 1 && spec.equals(built.get(Plants.BUILD.get())) && bench.fitted.isEmpty());
        r.check("a built machine resells for no more than its parts or the dealer price", ListPaid.base(built, dealer) == Math.min(dealer, parts) && ListPaid.covers(built), ListPaid.base(built, dealer) + " parts " + parts + " dealer " + dealer);
        String cheap = "welded_machine_base,linear_rail_set,rolled_ball_screw_set,belt_spindle,stepper_drive_kit,hobby_control_kit";
        r.check("a cheap build is worth less than a dealer machine", Build.partsValue(MachineType.TOOLROOM_LATHE, cheap) < dealer, Build.partsValue(MachineType.TOOLROOM_LATHE, cheap) + " / " + dealer);
        r.check("the choices change speed and grade odds", Build.speed(spec) > 1.1f && Build.speed(cheap) < 1f && Build.worse(cheap) > 0 && Build.better(spec) > 0.1f);

        // placed: keeps the spec through the block and back to the item
        BlockPos at = base.offset(4, 0, 0);
        net.indcomplex.dev.DevCommands.place(lv, at, net.minecraft.core.Direction.SOUTH, MachineType.TOOLROOM_LATHE);
        if (r.check("a toolroom lathe stands", lv.getBlockEntity(at) instanceof ProductionMachineBlockEntity)) {
            var m = (ProductionMachineBlockEntity) lv.getBlockEntity(at);
            m.applyComponentsFromItemStack(built);
            var saved = m.saveWithoutMetadata(lv.registryAccess());
            m.loadWithComponents(saved, lv.registryAccess());
            var out = new ItemStack(Machines.MACHINE_ITEMS.get(MachineType.TOOLROOM_LATHE).get());
            out.applyComponents(m.collectComponents());
            r.check("the parts stay with the machine through save, load and pick-up", spec.equals(m.build()) && spec.equals(out.get(Plants.BUILD.get())), m.build());
            lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        }
        lv.setBlock(base, Blocks.AIR.defaultBlockState(), 3);

        // reactors
        ItemStack rod = new ItemStack(Plants.item("reactor_fuel_assembly")), cell = new ItemStack(Plants.item("fusion_fuel_cell"));
        r.check("reactors burn only their own fuel", Gen.REACTOR.burnTicks(rod) > 0 && Gen.FUSION.burnTicks(cell) > 0 && Gen.REACTOR.burnTicks(cell) == 0 && Gen.GAS.burnTicks(rod) == 0);
        r.check("reactors supply the site", SiteKw.supply(Gen.REACTOR.ordinal()) == 600 && SiteKw.supply(Gen.FUSION.ordinal()) == 2000 && SiteKw.supply(Gen.GAS.ordinal()) == 150);
        for (Gen g : new Gen[]{Gen.REACTOR, Gen.FUSION}) {
            r.check(g + " is priced", Prices.base("indcomplex:" + g.type.id) == g.type.price, Prices.base("indcomplex:" + g.type.id));
            net.indcomplex.power.Power.place(lv, base, net.minecraft.core.Direction.SOUTH, g);
            if (r.check(g + " places", lv.getBlockEntity(base) instanceof net.indcomplex.power.GeneratorBE be && be.gen == g)) {
                var be = (net.indcomplex.power.GeneratorBE) lv.getBlockEntity(base);
                r.check(g + " takes its fuel", be.addFuel(g == Gen.REACTOR ? rod.copy() : cell.copy(), false) == 1 && be.fuel == 144000, be.fuel);
                be.takeContents();
            }
            lv.setBlock(base, Blocks.AIR.defaultBlockState(), 3);
        }

        // services
        long had = Hooks.balance.balance(p);
        p.getInventory().clearContent();
        r.check("installing nothing costs nothing", Services.install(p).startsWith("You are not carrying") && Hooks.balance.balance(p) == had);
        BlockPos floor = base.offset(0, 0, 20);
        for (int x = -16; x <= 16; x++) for (int z = -4; z <= 12; z++) {
            lv.getChunk((floor.getX() + x) >> 4, (floor.getZ() + z) >> 4);
            lv.setBlock(floor.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        }
        p.moveTo(floor.getX() + .5, floor.getY(), floor.getZ() + .5, 0, 0);
        Hooks.deposit.deposit(p, 1000, "check");
        had = Hooks.balance.balance(p);
        p.getInventory().add(new ItemStack(Machines.MACHINE_ITEMS.get(MachineType.TOOLROOM_LATHE).get()));
        p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.CHEST));
        String said = Services.install(p);
        r.check("the installer places the machine and a chest, takes both and one fee",
                Services.count(p, Services::isMachine) == 0 && p.getInventory().countItem(net.minecraft.world.item.Items.CHEST) == 0 && had - Hooks.balance.balance(p) == Services.MACHINE_FEE,
                said + " paid " + (had - Hooks.balance.balance(p)));
        var due = Services.due(p);
        r.check("the service visit finds the machine", due.size() == 1, due.size());
        if (due.size() == 1) {
            var m = due.get(0);
            Hooks.deposit.deposit(p, Services.SERVICE_FEE, "check");
            long before = Hooks.balance.balance(p);
            Services.service(p);
            r.check("a serviced machine is 8% faster and is not billed twice", Services.boost(m) == Services.BOOST && before - Hooks.balance.balance(p) == Services.SERVICE_FEE && Services.due(p).isEmpty());
        }
        p.setHealth(p.getMaxHealth());
        had = Hooks.balance.balance(p);
        r.check("a healthy player pays no house call", Services.houseCall(p).contains("No charge") && Hooks.balance.balance(p) == had);
        for (int x = -16; x <= 16; x++) for (int z = -4; z <= 12; z++) for (int y = 3; y >= -1; y--) lv.setBlock(floor.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        lv.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(floor).inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
        p.getInventory().clearContent();

        var t = net.indcomplex.construct.Catalogue.piece("hospital");
        r.check("the hospital is in the construction planner", t != null);
        r.check("Civic Health buys the hospital goods", Plants.HOSPITAL_GOODS.stream().allMatch(g -> net.indcomplex.core.Shops.BUYERS.get("civic_health").of("indcomplex:" + g, 0) > 0));
        r.done();
    }
}
