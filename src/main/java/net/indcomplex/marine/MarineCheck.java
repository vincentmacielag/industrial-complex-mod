/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.marine;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.ContractSections;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MakesIndex;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.shipyard.ShipCheck;

/** /indc check ships: the shipyard points (items and money first), then the ship parts and the Marine Outfit Shop. */
final class MarineCheck {
    private MarineCheck() {}

    static void register() {
        Checks.add("ships", r -> { ShipCheck.run(r); parts(r); r.done(); });
    }

    private static void parts(Checks.Report r) {
        r.check("fifteen ship parts", MarineParts.ITEMS.size() == 15, MarineParts.ITEMS.size());
        for (var e : MarineParts.ITEMS.entrySet()) {
            String id = e.getKey(), full = "indcomplex:" + id;
            Job j = Jobs.get(id);
            if (!r.check(id + ": has a job", j != null)) continue;
            StringBuilder bad = new StringBuilder();
            for (Job.Input in : j.inputs()) {
                var items = in.ingredient().getItems();
                if (items.length == 0 || !Prices.priced(Prices.idOf(items[0].getItem()))) bad.append(items.length == 0 ? "nothing " : Prices.idOf(items[0].getItem()) + " ");
            }
            r.check(id + ": every input has a price", bad.length() == 0, bad);
            long price = Prices.base(full);
            IndComplex.LOG.info("CHECK ships info: {} price {}", id, price);
            r.check(id + ": has a price", price > 0);
            var made = MakesIndex.machinesFor(e.getValue().get());
            // small machines of the kind list the job and refuse it by size, so one that is big enough is what counts
            r.check(id + ": a machine of the right kind takes it", made.stream().anyMatch(t -> t.kind == j.kind() && t.tier >= j.minTier() && Sizing.fits(t, j))
                    && made.stream().allMatch(t -> t.kind == j.kind()), made);
            if (j.kind() == MachineType.Kind.MARINE) r.check(id + ": made in the Marine Outfit Shop", made.contains(MachineType.MARINE_SHOP), made);
            r.check(id + ": the port authority buys it", bid("port_authority", full) > 0);
            r.check(id + ": listed under ships", "ships".equals(ContractSections.of(full)), ContractSections.of(full));
        }
        for (String s : new String[]{"keel_section", "hull_module", "propeller_shaft", "superstructure_module", "outfitting_kit"}) {
            double at = bid("port_authority", "indcomplex:" + s);
            r.check(s + ": bought back by the port authority at half or better", at >= 0.5, at);
        }
    }

    private static double bid(String company, String item) {
        var f = Shops.BUYERS.get(company);
        return f == null ? 0 : f.of(item, 0);
    }
}
