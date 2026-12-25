/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.staff;

import net.indcomplex.core.Checks;
import net.indcomplex.space.*;
import net.indcomplex.space.site.Assembly;
import net.indcomplex.space.site.CrewDoor;
import net.indcomplex.space.site.Hands;
import net.minecraft.core.BlockPos;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

final class SpaceStaffCheck {
    private SpaceStaffCheck() {}

    static void run(Checks.Report r) {
        r.check("full crew and manager take 30 percent of a Heavy fee", SpaceShares.cut(Big.HEAVY_FEE, true, true) == 300_000);
        r.check("a job flown yourself pays no staff share", SpaceShares.cut(Big.HEAVY_FEE, false, false) == 0);
        long due = 36_000, waiting = 200_000, taken = 0;
        while (waiting > 0) {
            long amount = Math.min(70_000, waiting);
            waiting -= amount;
            long now = SpaceShares.part(due, amount, waiting);
            due -= now;
            taken += now;
        }
        r.check("a share paid out in parts adds up to the share", due == 0 && taken == 36_000);
        r.check("a countdown stops without a boss, a controller, the site, in thunder or switched off",
                SpaceCrew.mustStop(true, false, true, false, true) && SpaceCrew.mustStop(true, true, false, false, true)
                        && SpaceCrew.mustStop(true, true, true, true, true) && SpaceCrew.mustStop(true, true, true, false, false)
                        && SpaceCrew.mustStop(false, true, true, false, true) && !SpaceCrew.mustStop(true, true, true, false, true));

        SpaceData d = new SpaceData();
        String owner = "p:00000000-0000-0000-0000-000000000001";
        BlockPos mount = new BlockPos(0, 64, 0);
        SimpleContainer a = new SimpleContainer(3), b = new SimpleContainer(3);
        a.setItem(0, new ItemStack(Assembly.item(Kits.ENGINE), 4));
        b.setItem(2, new ItemStack(Assembly.item(Kits.ENGINE), 6));
        SiteStock stock = new SiteStock();
        stock.add(a);
        stock.add(b);
        Vehicle v = new Vehicle();
        v.type = Kits.HERON;
        v.owner = owner;
        v.mountPos = mount;
        int n = Assembly.deliver(stock, v.delivered, v.bought, java.util.Map.of(Kits.ENGINE, 9), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().registryAccess());
        int left = stock.countItem(Assembly.item(Kits.ENGINE));
        r.check("parts leave the chests once and are on the record", n == 9 && left == 1 && Assembly.have(v.delivered, v.bought, Kits.ENGINE) == 9);

        var missing = SpaceCrew.missingParts(null, d, mount, owner, Kits.HERON, null);
        r.check("an empty mount is missing the whole Heron", missing.stream().filter(w -> w.id().equals(Kits.ENGINE)).mapToInt(SpaceCrew.Want::n).sum() == 10);
        var fuel = SpaceCrew.missingFuel(v);
        Hands broke = new Hands(net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer(), stock, (amount, why) -> false);
        String said = SpaceCrew.buyFuel(broke, d, v, fuel);
        r.check("over the limit nothing is bought", !said.isEmpty() && v.oxygen == 0 && v.kerosene == 0 && d.vehicles.isEmpty());
        Hands rich = new Hands(broke.server, stock, (amount, why) -> true);
        SpaceCrew.buyFuel(rich, d, v, fuel);
        r.check("bought propellant fills the tanks exactly", SpaceCrew.missingFuel(v).isEmpty() && CrewDoor.charge(rich, 1, "check"));
        SpaceCrew.hold(d, mount, true);
        r.check("a held mount is not offered work", !SpaceCrew.canFly(broke.server, d, mount, owner, new net.minecraft.nbt.CompoundTag(), stock).isEmpty());
        r.check("a mount's refusal is told apart from its success", !SpaceCrew.refusal("There is nothing to build here.").isEmpty()
                && SpaceCrew.refusal("Assembly started.").isEmpty());
        r.done();
    }
}
