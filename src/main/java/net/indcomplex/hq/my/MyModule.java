/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import net.indcomplex.core.Checks;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Row;
import net.neoforged.bus.api.IEventBus;

import java.util.List;

public final class MyModule {
    private MyModule() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(MyNet::register);
        PlacesCheck.register();
        AssignCheck.register();
        FloorCheck.register();
        PlantDeskCheck.register();
        Parity2Check.register();   // 040 parity2
        net.indcomplex.chips.FabCrew.ingot = Ingots::status;   // 040 parity2
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> PlantDesk.tick(e.getServer()));
        Checks.add("manage_screens", r -> {
            Row offer = row("", Action.of("accept", "Accept")), idle = row("", Action.of("staff", "Staff")),
                    run = row("", Action.of("fire", "Fire")), bad = row("No money.");
            r.check("a row with an alert turns the light red", MyState.light(List.of(run, bad), List.of()).light() == MyState.RED);
            r.check("an accepted job with nobody on it is amber", MyState.light(List.of(idle), List.of(run)).light() == MyState.AMBER);
            r.check("hired staff and nothing running is grey and says so", MyState.light(List.of(), List.of(run)).light() == MyState.GREY
                    && MyState.light(List.of(), List.of(run)).text().equals("Staff hired, nothing running"));
            r.check("a running job is green", MyState.light(List.of(idle.asGoing(true)), List.of()).light() == MyState.GREEN);
            r.check("offers alone are grey and say so", MyState.light(List.of(offer), List.of()).light() == MyState.GREY
                    && MyState.light(List.of(offer), List.of()).text().equals("1 job you can accept"));
            r.check("nothing at all is grey", MyState.light(List.of(), List.of()).text().equals("Nothing running"));
            r.done();
        });
    }

    private static Row row(String alert, Action... a) { return new Row("", "k", "t", "d", alert, List.of(a)); }
}
