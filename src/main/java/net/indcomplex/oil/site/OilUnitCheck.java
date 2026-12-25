/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.Checks;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.UUID;

final class OilUnitCheck {
    private OilUnitCheck() {}

    private static final long MB = RefinerySite.MB;

    private static long total(RefinerySite s) {
        long n = 0;
        for (Product p : Product.values()) n += s.amount(p) + (s.atFiller[p.ordinal()] + s.depot[p.ordinal()]) * MB;
        return n;
    }

    static void run(Checks.Report r) {
        RefinerySite s = new RefinerySite("check", new UUID(0, 3), "");
        s.units.put("cdu1", UnitKind.CRUDE_UNIT);
        s.add(Product.CRUDE, 100 * MB);
        OilPlantData.Plant pl = new OilPlantData.Plant();
        OilUnits.step(s, pl, 1000, OilSiteModule.EVERY);
        r.check("with nobody hired a unit makes nothing", s.amount(Product.REFINED) == 0 && pl.state.get("cdu1") == OilUnits.State.NO_OPERATOR.ordinal());
        s.handRun.put("cdu1", 2000L);
        OilUnits.step(s, pl, 1000, OilSiteModule.EVERY);
        r.check("a hand-started unit makes its rate", s.amount(Product.REFINED) == 12 * MB, s.amount(Product.REFINED));
        s.staff.add(Role.REFINERY_OPERATOR);
        pl.off.add("cdu1");
        OilUnits.step(s, pl, 1000, OilSiteModule.EVERY);
        r.check("a switched off unit makes nothing", s.amount(Product.REFINED) == 12 * MB && pl.state.get("cdu1") == OilUnits.State.OFF.ordinal());
        pl.off.clear();
        s.units.remove("cdu1");

        s.units.put("gas1", UnitKind.CRACKER);
        s.units.put("dsl1", UnitKind.HYDRO);
        s.take(Product.REFINED, 6 * MB);
        long before = total(s);
        OilUnits.step(s, pl, 1000, OilSiteModule.EVERY);
        r.check("short refined oil is shared by gasoline and diesel", s.amount(Product.GASOLINE) == 3 * MB && s.amount(Product.DIESEL) == 3 * MB,
                s.amount(Product.GASOLINE) + " and " + s.amount(Product.DIESEL));
        s.units.put("jet1", UnitKind.JET_UNIT);
        s.add(Product.REFINED, 100 * MB);
        before = total(s);
        long diesel = s.amount(Product.DIESEL);
        OilUnits.step(s, pl, 1000, OilSiteModule.EVERY);
        r.check("jet takes half of the new diesel", s.amount(Product.JET) == 4500 && s.amount(Product.DIESEL) == diesel + 9 * MB - 4500,
                s.amount(Product.JET) + " and " + s.amount(Product.DIESEL));
        r.check("all products run at once without loss", total(s) == before && s.amount(Product.GASOLINE) == 6 * MB, total(s));

        pl.limit[Product.GASOLINE.ordinal()] = 0;
        long gas = s.amount(Product.GASOLINE);
        OilUnits.step(s, pl, 1000, OilSiteModule.EVERY);
        r.check("a product set to stop is not made", s.amount(Product.GASOLINE) == gas && pl.state.get("gas1") == OilUnits.State.LIMIT.ordinal());

        s.units.clear();
        s.units.put("filler1", UnitKind.FILLER);
        s.staff.add(Role.BARREL_FILLER);
        before = total(s);
        long jet = s.amount(Product.JET) / MB;
        OilUnits.step(s, pl, 1000, OilSiteModule.EVERY);
        r.check("the filler barrels the best paying first", jet > 0 && s.atFiller[Product.JET.ordinal()] == jet, s.atFiller[Product.JET.ordinal()]);
        r.check("barrels are filled without loss", total(s) == before, total(s));

        RefinerySite all = new RefinerySite("check", new UUID(0, 4), "");
        for (String[] u : new String[][]{{"cdu1", "CRUDE_UNIT"}, {"gas1", "CRACKER"}, {"dsl1", "HYDRO"}, {"jet1", "JET_UNIT"}, {"filler1", "FILLER"}})
            all.units.put(u[0], UnitKind.valueOf(u[1]));
        all.staff.add(Role.REFINERY_OPERATOR);
        all.staff.add(Role.BARREL_FILLER);
        all.add(Product.CRUDE, 100 * MB);
        OilPlantData.Plant fresh = new OilPlantData.Plant();
        for (int i = 0; i < 12; i++) {
            all.add(Product.CRUDE, 7 * MB);
            OilUnits.step(all, fresh, 1000, OilSiteModule.EVERY);
            OilStaff.load(all);
        }
        for (Product p : Product.values()) if (p != Product.CRUDE)
            r.check("with every unit running " + OilStaff.name(p) + " reaches the depot", all.depot[p.ordinal()] > 0, all.depot[p.ordinal()]);

        pl.floor = 71; pl.off.add("gas2"); pl.limit[3] = 500; pl.barrel = 5;
        OilPlantData.Plant back = OilPlantData.read(OilPlantData.write(pl));
        r.check("the machine settings save and load", back.floor == 71 && back.off.contains("gas2") && back.limit[3] == 500 && back.barrel == 5 && back.state.equals(pl.state));

        for (OilPlots.Spot spot : OilPlots.spots()) {
            boolean in = true;
            for (int[] c : OilShapes.cells(spot.kind())) in &= c[0] >= 0 && c[0] < spot.w() && c[2] >= 0 && c[2] < spot.d() && c[1] >= 0 && c[1] < spot.h() + 9;
            r.check("the body of " + spot.id() + " fits its spot", in);
        }
        for (UnitKind k : UnitKind.values()) {
            if (k.item == null) continue;
            var item = BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id(k.item));
            r.check("the " + k.title + " is an item with a shop price", item != net.minecraft.world.item.Items.AIR
                    && net.indcomplex.core.Shops.EXTRA.containsKey("indcomplex:" + k.item));
        }
    }
}
