/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.flight.big;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.space.*;
import net.indcomplex.space.site.Tower;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.Map;

final class BigCheck {
    private BigCheck() {}

    static void run(Checks.Report r) {
        money(r);
        records(r);
        tower(r);
        net.indcomplex.space.site.SiteCheckBig.run(r);
        BigFlightCheck.run(r::check);
    }

    private static long value(Map<String, Integer> items) {
        long sum = 0;
        for (var e : items.entrySet()) sum += Prices.base(e.getKey()) * e.getValue();
        return sum;
    }
    private static void money(Checks.Report r) {
        for (var kit : java.util.List.of(Big.ANVIL_KIT, Big.ARGOSY_KIT))
            for (String id : kit.keySet()) r.check("big: list price of " + id, Prices.base(id) > 0);
        long pay = SpaceConfig.fee(Big.HEAVY) + Math.round(1.1 * value(Big.propellant(Big.ANVIL)));
        long loss = net.indcomplex.space.site.AssemblyCost.value(Big.ANVIL);
        r.check("big: losing an Anvil still costs more than half of what a heavy job pays", loss * 2 > pay, loss + " against " + pay);
        r.check("big: one heavy job fits under the hourly limit", pay < SpaceConfig.hourCap(), pay);
    }

    private static void records(Checks.Report r) {
        SpaceData d = new SpaceData();
        BlockPos mount = new BlockPos(0, 64, 0);
        Vehicle ship = new Vehicle();
        ship.type = Big.ARGOSY; ship.owner = "p:check"; ship.mountPos = mount;
        Big.setInOrbit(ship, true);
        d.vehicles.put(ship.id, ship);
        Vehicle back = Vehicle.load(ship.save());
        r.check("big: a ship in orbit is still in orbit after saving", Big.inOrbit(back));
        r.check("big: the ship is found through its mount", Big.ship(d, mount, "p:check") == ship);
        r.check("big: the mount's rocket is never the ship", net.indcomplex.space.site.Assembly.find(d, mount, "p:check") == null);
    }

    private static void tower(Checks.Report r) {
        SpaceData d = new SpaceData();
        BlockPos mount = new BlockPos(0, 64, 0), base = mount.east(8);
        for (int i = 0; i < Tower.SECTIONS; i++) d.addPiece(base.above(i), Big.TOWER, Direction.NORTH, "p:check");
        Tower t = Tower.find(d, mount, "p:check");
        r.check("big: 8 stacked sections without arms are not a tower yet", t != null && t.sections() == 8 && !t.complete(), t);
        d.addPiece(base.above(7).west(), Big.ARM, Direction.NORTH, "p:check");
        d.addPiece(base.above(7).north(), Big.ARM, Direction.NORTH, "p:check");
        t = Tower.find(d, mount, "p:check");
        r.check("big: with 2 arms on the 8th section it is complete", t != null && t.complete() && t.base().equals(base), t);
        d.removePiece(base.above(3));
        t = Tower.find(d, mount, "p:check");
        r.check("big: a gap in the column breaks it", t != null && !t.complete(), t);
    }
}
