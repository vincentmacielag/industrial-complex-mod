/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/** The foundation's part of /indc check space. Reads only; touches no real record. */
final class SpaceCheck {
    private SpaceCheck() {}

    static void run(Checks.Report r) {
        r.check("space data could be read", !SpaceData.get(r.server).broken());
        for (Map<String, Integer> kit : java.util.List.of(Kits.CRICKET_KIT, Kits.HERON_BOOSTER, Kits.HERON_UPPER, Kits.SERVICE, Kits.propellant(Kits.CRICKET)))
            for (String id : kit.keySet()) {
                r.check("item exists " + id, BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)));
                r.check("price of " + id, Prices.base(id) > 0);
            }
        r.check("liquid oxygen costs $40", Prices.base(Kits.OXYGEN) == Space.OXYGEN_PRICE, Prices.base(Kits.OXYGEN));

        SpaceData a = new SpaceData();
        Vehicle v = new Vehicle();
        v.owner = "p:00000000-0000-0000-0000-000000000001"; v.flights = 3; v.mountPos = new BlockPos(1, 2, 3); v.bought.putInt(Kits.ENGINE, 9);
        a.vehicles.put(v.id, v);
        Flight f = new Flight();
        f.owner = v.owner; f.vehicleIds.add(v.id); f.paid = true; f.seed = 7; f.outcome.putString("x", "y"); f.fired = 2;
        a.flights.put(f.id, f);
        a.addPiece(new BlockPos(4, 5, 6), "launch_mount", Direction.NORTH, v.owner);
        a.bag(SpaceData.BAG_OWED).putLong(v.owner, 123);
        net.minecraft.nbt.CompoundTag saved = a.save(new net.minecraft.nbt.CompoundTag(), r.server.registryAccess());
        net.minecraft.nbt.CompoundTag junk = new net.minecraft.nbt.CompoundTag();
        junk.putString("state", "NOT_A_STATE");
        saved.getList("vehicles", 10).add(junk);
        saved.putString("moonThing", "kept");
        SpaceData b = SpaceData.load(saved, r.server.registryAccess());
        Flight g = b.flights.get(f.id);
        r.check("records survive a save", !b.broken() && b.vehicles.containsKey(v.id) && b.vehicles.get(v.id).bought.getInt(Kits.ENGINE) == 9
                && g != null && g.paid && g.fired == 2 && g.seed == 7 && b.piece(new BlockPos(4, 5, 6)) != null && b.bag(SpaceData.BAG_OWED).getLong(v.owner) == 123);
        net.minecraft.nbt.CompoundTag again = b.save(new net.minecraft.nbt.CompoundTag(), r.server.registryAccess());
        r.check("an unreadable entry and an unknown key are written back", again.getList("vehicles", 10).size() == 2 && again.getString("moonThing").equals("kept"));
        r.check("clients get no seed or outcome", !f.publicTag().contains("seed") && !f.publicTag().contains("outcome"));
    }
}
