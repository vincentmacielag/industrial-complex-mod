/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.estate;

import java.util.List;
import net.indcomplex.core.Checks;
import net.indcomplex.landsale.Area;

public final class EstateCheck {
    private EstateCheck() {}

    static void run(Checks.Report r) {
        int[] sides = {96, 192, 304, 448, 608};
        int last = 0;
        for (int side : sides) {
            List<Area> land = List.of(new Area(0, 0, side - 1, side - 1));
            int n = Fit.count(land, List.of()).total();
            r.check("fit_" + side + "_holds_more", n > last);
            last = n;
        }
        for (Facility f : Facility.values()) r.check("fits_on_xl_" + f.name().toLowerCase(java.util.Locale.ROOT), Fit.fits(List.of(new Area(0, 0, 447, 447)), List.of(), f));
        LandGrow.check(r);
        Buildings.check(r);
        Sorters.check(r);
        Hangars.check(r);
        r.check("sites_line_in_my_businesses", net.indcomplex.hq.my.Lines.get("sites") instanceof SortLine);
        r.check("chip_fab_has_looks_for_the_build_screen", !net.indcomplex.construct.Looks.of("chip_fab_shell").isEmpty());
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        var who = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(server.overworld());
        var line = new SortLine();
        var args = new net.minecraft.nbt.CompoundTag();
        args.putString("who", new java.util.UUID(1, 2).toString());
        r.check("sites_company_page_cannot_hire", !line.act(who, "b:none", "hire", args).ok());
        r.check("sites_stranger_cannot_fire", !line.act(who, "p:" + who.getUUID(), "fire", args).ok());
        r.done();
    }
}
