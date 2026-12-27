/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.contracts;

import net.indcomplex.core.Checks;
import net.indcomplex.defense.DefItems;
import net.indcomplex.defense.Perks;
import net.indcomplex.space.Flight;
import net.indcomplex.space.Kits;
import net.indcomplex.space.Profiles;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** Part of /indc check satellite: a satellite item stacked on a Heron flies, and its bonus arrives once in orbit. */
public final class OwnSatCheck {
    private OwnSatCheck() {}

    public static void run(Checks.Report r, ServerPlayer p) {
        SpaceData d = SpaceData.get(r.server);
        String owner = "p:" + p.getUUID();
        CompoundTag bag = d.bag(SpaceData.BAG_OFFERS), was = d.save(new CompoundTag(), r.server.registryAccess()).copy();
        for (String sat : Offers.SATS) {
            Perks.get(r.server).clear(p.getUUID());
            Vehicle v = new Vehicle();
            v.owner = owner; v.type = Kits.HERON;
            v.upper.add(new net.minecraft.world.item.ItemStack(net.indcomplex.economy.Prices.item(sat)).save(r.server.registryAccess()));
            d.vehicles.put(v.id, v);
            Flight f = new Flight();
            f.owner = owner; f.launcher = p.getUUID(); f.profile = Profiles.ORBIT; f.offerId = 990_001; f.vehicleIds.add(v.id);
            CompoundTag o = new CompoundTag();
            o.putInt("id", f.offerId); o.putString("kind", Offers.OWN); o.putString("state", Offers.ACCEPTED); o.putString("sat", sat); o.putString("customer", "Your own satellite");
            Offers.list(bag, owner).add(o);
            Payouts.event(r.server, f, "ignition");
            boolean seen = sat.endsWith(":" + f.reveal.getString("sat"));
            v.upper.clear();   // the upper stage leaves the rocket
            String perk = Perks.perkFor(net.indcomplex.economy.Prices.item(sat));
            boolean before = Perks.get(r.server).has(p.getUUID(), perk);
            Payouts.event(r.server, f, "deploy");
            r.check(sat + " flown on a Heron: seen flying, bonus " + perk + " only once in orbit", seen && !before && Perks.get(r.server).has(p.getUUID(), perk) && Offers.find(bag, owner, f.offerId) == null);
            d.vehicles.remove(v.id);
        }
        Perks.get(r.server).clear(p.getUUID());
        d.changed();
    }
}
